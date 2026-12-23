package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AppUpdateInfo
import com.example.data.AppUpdateService
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import kotlinx.coroutines.launch

/**
 * Clean, modern in-app update dialog for MaQi.
 * Follows the sleek card design language with theme colors and clean typography.
 */
@Composable
fun AppUpdateDialog(
    updateInfo: AppUpdateInfo,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val downloadState by AppUpdateService.downloadState.collectAsState()

    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current

    // Auto-resume APK installation after user grants "Install unknown apps" permission in Settings
    DisposableEffect(lifecycleOwner, downloadState.isCompleted, downloadState.needsInstallPermission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (downloadState.isCompleted &&
                    downloadState.needsInstallPermission &&
                    AppUpdateService.canInstallPackages(context)
                ) {
                    AppUpdateService.installApk(context, downloadState.downloadedFile)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Back handling: do not dismiss if forced or downloading
    BackHandler(enabled = updateInfo.forceUpdate || downloadState.isDownloading) {
        // Intercept back on forced update or active download
    }

    // Parse bullet points from changelog
    val bulletList = remember(updateInfo.changelog) {
        val lines = updateInfo.changelog.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (lines.isNotEmpty()) {
            lines.map { line ->
                when {
                    line.startsWith("•") -> line.substring(1).trim()
                    line.startsWith("-") -> line.substring(1).trim()
                    line.startsWith("*") -> line.substring(1).trim()
                    else -> line
                }
            }
        } else {
            listOf(
                "Faster playback performance and improved stability.",
                "Custom themes, visual enhancements, and smoother animations.",
                "Bug fixes and security updates."
            )
        }
    }

    Dialog(
        onDismissRequest = {
            if (!updateInfo.forceUpdate && !downloadState.isDownloading) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !updateInfo.forceUpdate && !downloadState.isDownloading,
            dismissOnClickOutside = !updateInfo.forceUpdate && !downloadState.isDownloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Card(
            modifier = modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .wrapContentHeight(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
            border = BorderStroke(1.dp, Color(0xFF242430)),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
        ) {
            val dialogScrollState = rememberScrollState()
            val ringScrollProgress = (dialogScrollState.value / 180f).coerceIn(0f, 1f)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 24.dp)
                    .verticalScroll(dialogScrollState),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Mochy-style Spinning Blurred Version Ring reacting to scroll
                MaQiVersionRing(
                    versionLabel = "v${updateInfo.latestVersionName}",
                    accentColor = themeColor,
                    scrollProgress = ringScrollProgress,
                    size = 108.dp
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1E28)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = "Update",
                            tint = themeColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Title
                Text(
                    text = updateInfo.title.ifBlank { "New version available" },
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Version Comparison Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF202028),
                    border = BorderStroke(1.dp, Color(0xFF2D2D38))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "v${updateInfo.currentVersionName.removePrefix("v")}",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "  ➔  ",
                            color = themeColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "v${updateInfo.latestVersionName.removePrefix("v")}",
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // "What's new" Section Container
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D0D12)),
                    border = BorderStroke(1.dp, Color(0xFF1F1F2A))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = themeColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "What’s new",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        bulletList.forEach { bullet ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "•",
                                    color = themeColor.copy(alpha = 0.9f),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = bullet,
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.5.sp
                                )
                            }
                        }
                    }
                }

                // In-App Download Progress (if downloading or completed)
                if (downloadState.isDownloading || downloadState.progress > 0f) {
                    Spacer(modifier = Modifier.height(16.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0D0D12))
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (downloadState.isCompleted) "Download Completed! ✨" else "Downloading Update...",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${(downloadState.progress * 100).toInt()}%",
                                color = themeColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = themeColor,
                            trackColor = Color(0xFF242430),
                            strokeCap = StrokeCap.Round
                        )

                        if (downloadState.totalBytes > 0) {
                            Spacer(modifier = Modifier.height(6.dp))
                            val downloadedMb = downloadState.bytesDownloaded / (1024f * 1024f)
                            val totalMb = downloadState.totalBytes / (1024f * 1024f)
                            Text(
                                text = "%.1f MB / %.1f MB".format(downloadedMb, totalMb),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Error Message if failed
                if (downloadState.errorMessage != null && !downloadState.isDownloading) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF2C1417))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = downloadState.errorMessage ?: "Download failed. Please try again or download from website.",
                            color = Color(0xFFFCA5A5),
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Primary Action Button: "UPDATE NOW" / "Install Update"
                Button(
                    onClick = {
                        if (downloadState.isCompleted && downloadState.downloadedFile?.exists() == true) {
                            AppUpdateService.installApk(context, downloadState.downloadedFile!!)
                        } else {
                            if (updateInfo.apkDownloadUrl.isNotBlank()) {
                                coroutineScope.launch {
                                    AppUpdateService.downloadApk(context, updateInfo.apkDownloadUrl)
                                }
                            } else {
                                AppUpdateService.openInBrowser(context, "https://maqiii.web.app")
                            }
                        }
                    },
                    enabled = !downloadState.isDownloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColor,
                        contentColor = onThemeColor
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("update_now_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (downloadState.isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = onThemeColor,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Downloading (${(downloadState.progress * 100).toInt()}%)...",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        } else {
                            val buttonText = when {
                                downloadState.isCompleted -> "Install Update"
                                downloadState.errorMessage != null -> "Retry Update"
                                else -> "UPDATE NOW"
                            }
                            Text(
                                text = buttonText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Secondary Action: Download from website -> https://maqiii.web.app
                Button(
                    onClick = {
                        AppUpdateService.openInBrowser(context, "https://maqiii.web.app")
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1C1C24),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color(0xFF2C2C3A)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("update_download_website_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = "Website",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Download from website",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                // Dismiss Option if not forced
                if (!updateInfo.forceUpdate && !downloadState.isDownloading) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            AppUpdateService.dismissUpdate()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Remind me later",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
    }
}
