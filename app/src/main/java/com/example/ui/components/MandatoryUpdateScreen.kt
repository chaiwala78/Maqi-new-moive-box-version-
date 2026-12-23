package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AppUpdateService
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import kotlinx.coroutines.launch

/**
 * Clean, high-fidelity Mandatory Update Screen for MaQi.
 * Renders as a modal card on top of the underlying home screen,
 * displaying version requirements, changelog highlights, and two action buttons:
 * 1. Main Action: UPDATE NOW (In-App APK download/install)
 * 2. Secondary Action: Download from website (https://maqiii.web.app)
 */
@Composable
fun MandatoryUpdateScreen(
    currentVersion: String,
    minimumVersion: String,
    updateUrl: String,
    changelog: String = "",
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

    // Strict back prevention: Mandatory update requires user action
    BackHandler(enabled = true) {
        // Intentionally intercept and consume back navigation
    }

    // Parse bullet points from changelog or use curated fallback highlights
    val bulletList = remember(changelog) {
        val lines = changelog.lines()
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
                "Introducing Scan & Play — easily enjoy content on your TV using MaQi TV.",
                "Improved playback reliability and faster server switching.",
                "Playback options, performance optimizations, and security updates."
            )
        }
    }

    // Darkened translucent scrim that strictly blocks all touch, drag, and scroll events from reaching background UI
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(1000f)
            .background(Color.Black.copy(alpha = 0.80f))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .testTag("mandatory_update_screen"),
        contentAlignment = Alignment.Center
    ) {
        // Centered Update Card
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .wrapContentHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
            border = BorderStroke(1.dp, Color(0xFF242430)),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Warning / Alert Icon Badge
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2C1518)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = "Update Alert",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Title: "Update required"
                Text(
                    text = if (downloadState.isCompleted) "Update Ready to Install" else "Update required",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Version Badge Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF202028),
                    border = BorderStroke(1.dp, Color(0xFF2D2D38))
                ) {
                    Text(
                        text = "v${minimumVersion.removePrefix("v")}",
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Explanatory Requirement Subtitle
                Text(
                    text = "Version ${minimumVersion.removePrefix("v")} is required to continue using MaQi.",
                    color = Color(0xFF94A3B8),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Spacer(modifier = Modifier.height(18.dp))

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
                        // Section Header
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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

                        // Clean Bullet Items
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

                // In-App Download Progress Indicator (if downloading or completed)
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

                // Error Message with retry suggestion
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
                            text = downloadState.errorMessage ?: "Download failed. Please try again or use website download.",
                            color = Color(0xFFFCA5A5),
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // MAIN ACTION BUTTON: "UPDATE NOW" / "Install Update"
                Button(
                    onClick = {
                        if (downloadState.isCompleted && downloadState.downloadedFile?.exists() == true) {
                            AppUpdateService.installApk(context, downloadState.downloadedFile!!)
                        } else {
                            coroutineScope.launch {
                                AppUpdateService.downloadApk(context, updateUrl)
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
                        .testTag("mandatory_update_now_button")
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

                // SECONDARY ACTION BUTTON: "Download from website" -> https://maqiii.web.app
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
                        .testTag("mandatory_download_website_button")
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
            }
        }
    }
}
