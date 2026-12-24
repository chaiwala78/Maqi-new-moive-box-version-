package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.downloader.StorageFullException
import com.example.data.downloader.StreamExtractionException
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import java.io.EOFException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class AppErrorCategory {
    OFFLINE,
    TIMEOUT,
    STORAGE_FULL,
    LINK_EXPIRED,
    SERVER_BUSY,
    STREAM_UNAVAILABLE,
    GENERIC
}

data class AppErrorInfo(
    val title: String,
    val message: String,
    val suggestion: String,
    val category: AppErrorCategory,
    val badgeText: String
)

/**
 * Converts raw Java/OkHttp/ExoPlayer/HLS exceptions or ugly HTTP strings into
 * clean, user-friendly MaQi error messages so technical stack text never leaks to UI.
 */
object AppErrorFormatter {

    fun fromThrowable(throwable: Throwable?, fallbackContext: String = "request"): AppErrorInfo {
        if (throwable == null) {
            return fromRawMessage(null, fallbackContext)
        }
        val rootCause = generateSequence(throwable) { it.cause }
            .take(4)
            .firstOrNull {
                it is StorageFullException ||
                    it is UnknownHostException ||
                    it is SocketTimeoutException ||
                    it is ConnectException ||
                    it is SocketException ||
                    it is EOFException ||
                    it is SSLException ||
                    it is StreamExtractionException
            } ?: throwable
        return when (rootCause) {
            is StorageFullException -> AppErrorInfo(
                title = "Storage Almost Full",
                message = "Your device has less than 50 MB of free space left to save this download.",
                suggestion = "Free up some storage space or delete watched downloads, then tap Retry.",
                category = AppErrorCategory.STORAGE_FULL,
                badgeText = "LOW STORAGE"
            )
            is UnknownHostException -> AppErrorInfo(
                title = "No Internet Connection",
                message = "Unable to reach the server. Your internet connection appears offline or unstable.",
                suggestion = "Check your Wi-Fi or mobile data and tap Retry.",
                category = AppErrorCategory.OFFLINE,
                badgeText = "NO INTERNET"
            )
            is SocketTimeoutException -> AppErrorInfo(
                title = "Connection Timed Out",
                message = "The server took too long to respond while loading this $fallbackContext.",
                suggestion = "Your network may be slow or the server is busy. Tap Retry to resume right where it left off.",
                category = AppErrorCategory.TIMEOUT,
                badgeText = "TIMED OUT"
            )
            is ConnectException, is SocketException, is EOFException, is SSLException -> AppErrorInfo(
                title = "Connection Interrupted",
                message = "The network connection dropped before the $fallbackContext could finish.",
                suggestion = "Your progress is saved. Tap Retry once your connection stabilizes.",
                category = AppErrorCategory.OFFLINE,
                badgeText = "INTERRUPTED"
            )
            is StreamExtractionException -> fromRawMessage(rootCause.message, "stream")
            else -> fromRawMessage(throwable.localizedMessage ?: throwable.message, fallbackContext)
        }
    }

    fun fromRawMessage(raw: String?, fallbackContext: String = "request"): AppErrorInfo {
        val text = raw?.trim().orEmpty()
        val lower = text.lowercase()

        return when {
            lower.contains("storage") || lower.contains("enospc") || lower.contains("no space") -> AppErrorInfo(
                title = "Storage Almost Full",
                message = "Not enough free storage space left on your device to save this file.",
                suggestion = "Delete old downloads or free up space, then tap Retry.",
                category = AppErrorCategory.STORAGE_FULL,
                badgeText = "LOW STORAGE"
            )
            lower.contains("unknownhost") || lower.contains("unable to resolve host") ||
                lower.contains("no address associated") || lower.contains("network is unreachable") ||
                lower.contains("offline") -> AppErrorInfo(
                title = "No Internet Connection",
                message = "You appear to be offline. Please check your Wi-Fi or mobile data connection.",
                suggestion = "Reconnect to the internet and tap Retry.",
                category = AppErrorCategory.OFFLINE,
                badgeText = "OFFLINE"
            )
            lower.contains("timeout") || lower.contains("timed out") -> AppErrorInfo(
                title = "Connection Timed Out",
                message = "The streaming server responded too slowly.",
                suggestion = "Tap Retry to reconnect automatically without losing progress.",
                category = AppErrorCategory.TIMEOUT,
                badgeText = "TIMED OUT"
            )
            lower.contains("403") || lower.contains("401") || lower.contains("410") || lower.contains("expired") -> AppErrorInfo(
                title = "Stream Link Expired",
                message = "The temporary download link from this server expired.",
                suggestion = "Tap Retry to fetch a fresh stream link automatically.",
                category = AppErrorCategory.LINK_EXPIRED,
                badgeText = "LINK EXPIRED"
            )
            lower.contains("429") || lower.contains("500") || lower.contains("502") ||
                lower.contains("503") || lower.contains("504") || lower.contains("rate limit") -> AppErrorInfo(
                title = "Server Temporarily Busy",
                message = "The media server is experiencing heavy traffic right now.",
                suggestion = "Wait a few seconds and tap Retry, or try switching to another server.",
                category = AppErrorCategory.SERVER_BUSY,
                badgeText = "SERVER BUSY"
            )
            lower.contains("404") || lower.contains("not found") || lower.contains("empty") ||
                lower.contains("insufficient data") || lower.contains("no valid") ||
                lower.contains("failed to extract") || lower.contains("unable to extract") -> AppErrorInfo(
                title = "Stream Unavailable",
                message = "This episode's source file isn't available on the selected server right now.",
                suggestion = "Tap Retry or switch to another server / quality option.",
                category = AppErrorCategory.STREAM_UNAVAILABLE,
                badgeText = "UNAVAILABLE"
            )
            lower.contains("socket") || lower.contains("connection reset") ||
                lower.contains("eof") || lower.contains("broken pipe") ||
                lower.contains("stream was reset") || lower.contains("abort") ||
                lower.contains("ssl") -> AppErrorInfo(
                title = "Connection Interrupted",
                message = "Your internet connection briefly dropped during the $fallbackContext.",
                suggestion = "Tap Retry to resume from where it stopped.",
                category = AppErrorCategory.OFFLINE,
                badgeText = "INTERRUPTED"
            )
            lower.contains("foreground") || lower.contains("startforeground") -> AppErrorInfo(
                title = "Background Permission Needed",
                message = "Android restricted background downloads for MaQi right now.",
                suggestion = "Open MaQi and tap Retry, or allow notifications & unrestricted battery for MaQi.",
                category = AppErrorCategory.GENERIC,
                badgeText = "RESTRICTED"
            )
            text.isNotBlank() && !looksTechnical(text) -> AppErrorInfo(
                title = "Something Went Wrong",
                message = text,
                suggestion = "Tap Retry to try again.",
                category = AppErrorCategory.GENERIC,
                badgeText = "ERROR"
            )
            else -> AppErrorInfo(
                title = "Couldn't Complete ${fallbackContext.replaceFirstChar { it.uppercase() }}",
                message = "An unexpected error occurred while connecting to the server.",
                suggestion = "Check your connection and tap Retry.",
                category = AppErrorCategory.GENERIC,
                badgeText = "ERROR"
            )
        }
    }

    /**
     * Sanitizes any raw error string for banners, toasts, and player cards so
     * Java exceptions, stack traces, or raw URLs are never shown to users.
     */
    fun sanitizeMessage(raw: String?, fallbackContext: String = "request"): String {
        if (raw.isNullOrBlank()) return "Something went wrong. Please try again."
        return if (looksTechnical(raw)) {
            fromRawMessage(raw, fallbackContext).message
        } else {
            raw.trim()
        }
    }

    private fun looksTechnical(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("exception") ||
            lower.contains("java.") ||
            lower.contains("javax.") ||
            lower.contains("okhttp") ||
            lower.contains("retrofit") ||
            lower.contains("http://") ||
            lower.contains("https://") ||
            lower.contains("http error ") ||
            lower.contains("http 4") ||
            lower.contains("http 5") ||
            lower.contains("errno") ||
            lower.contains("econn") ||
            lower.contains("stacktrace") ||
            lower.contains("exoplayer") ||
            lower.contains("source_error") ||
            lower.contains("bytes)")
    }

    fun iconFor(category: AppErrorCategory): ImageVector = when (category) {
        AppErrorCategory.OFFLINE -> Icons.Rounded.WifiOff
        AppErrorCategory.TIMEOUT -> Icons.Filled.CloudOff
        AppErrorCategory.STORAGE_FULL -> Icons.Filled.Warning
        AppErrorCategory.SERVER_BUSY -> Icons.Filled.Dns
        else -> Icons.Filled.ErrorOutline
    }

    fun accentColorFor(category: AppErrorCategory): Color = when (category) {
        AppErrorCategory.OFFLINE, AppErrorCategory.TIMEOUT -> Color(0xFFFFB74D)
        AppErrorCategory.STORAGE_FULL -> Color(0xFFFF8A65)
        else -> Color(0xFFFF5252)
    }
}

/**
 * Compact, polished inline error card for bottom sheets, download cards, and content sections.
 */
@Composable
fun MaQiInlineErrorCard(
    error: AppErrorInfo,
    onRetry: (() -> Unit)? = null,
    retryLabel: String = "Try Again",
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = AppErrorFormatter.accentColorFor(error.category)
    val icon = AppErrorFormatter.iconFor(error.category)
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF151622),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("maqi_inline_error_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.09f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.15f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = error.title,
                    tint = accent,
                    modifier = Modifier.size(23.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(50),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, accent.copy(alpha = 0.35f))
            ) {
                Text(
                    text = error.badgeText,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = error.title,
                color = PureWhite,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MazzardFontFamily,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = error.message,
                color = Color(0xFFB4B6CA),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                fontFamily = MazzardFontFamily,
                textAlign = TextAlign.Center
            )

            if (error.suggestion.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = error.suggestion,
                    color = Color(0xFF8C8EA6),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontFamily = MazzardFontFamily,
                    textAlign = TextAlign.Center
                )
            }

            if (onRetry != null || (secondaryLabel != null && onSecondaryClick != null)) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (secondaryLabel != null && onSecondaryClick != null) {
                        OutlinedButton(
                            onClick = onSecondaryClick,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = secondaryLabel,
                                color = PureWhite,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (onRetry != null) {
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeColor,
                                contentColor = onThemeColor
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("maqi_inline_error_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = retryLabel,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = retryLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean dark-glass error dialog for download or playback failure details with 1-tap Retry.
 */
@Composable
fun MaQiErrorDialog(
    error: AppErrorInfo,
    subtitle: String? = null,
    onRetry: (() -> Unit)? = null,
    retryLabel: String = "Retry",
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF13141F),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = Color(0xFF9A9CB2),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                MaQiInlineErrorCard(
                    error = error,
                    onRetry = onRetry,
                    retryLabel = retryLabel,
                    secondaryLabel = "Close",
                    onSecondaryClick = onDismiss
                )
            }
        }
    }
}
