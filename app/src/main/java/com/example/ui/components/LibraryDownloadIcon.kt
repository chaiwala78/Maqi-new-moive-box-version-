package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.downloader.DownloadState
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.PureWhite

private enum class LibraryDownloadVisualState {
    IDLE,
    SPINNING,
    PROGRESS,
    PAUSED,
    FAILED,
    COMPLETED
}

/**
 * Compact animated circular download status icon built with Canvas + slim Material icons.
 * Transitions smoothly between idle arrow, spinning queue arc, determinate progress ring,
 * paused bars, failed ring, and green completed checkmark.
 */
@Composable
fun LibraryDownloadIcon(
    isDownloaded: Boolean,
    downloadState: DownloadState? = null,
    progressPercent: Int = 0,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    idleTint: Color = PureWhite,
    accentColor: Color = LocalThemeColor.current,
    completedColor: Color = Color(0xFF00E676),
    failedColor: Color = Color(0xFFFF5252)
) {
    val visualState = when {
        isDownloaded || downloadState == DownloadState.COMPLETED -> LibraryDownloadVisualState.COMPLETED
        downloadState == DownloadState.DOWNLOADING -> LibraryDownloadVisualState.PROGRESS
        downloadState == DownloadState.QUEUED || downloadState == DownloadState.EXTRACTING -> LibraryDownloadVisualState.SPINNING
        downloadState == DownloadState.PAUSED -> LibraryDownloadVisualState.PAUSED
        downloadState == DownloadState.FAILED -> LibraryDownloadVisualState.FAILED
        else -> LibraryDownloadVisualState.IDLE
    }

    val animatedProgress by animateFloatAsState(
        targetValue = (progressPercent.coerceIn(0, 100)) / 100f,
        animationSpec = tween(durationMillis = 220),
        label = "lib_dl_progress"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = visualState,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.72f, stiffness = 420f), initialScale = 0.75f))
                    .togetherWith(fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.75f))
            },
            label = "lib_dl_icon_state"
        ) { state ->
            when (state) {
                LibraryDownloadVisualState.IDLE -> {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download",
                        tint = idleTint,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                LibraryDownloadVisualState.COMPLETED -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = (this.size.minDimension * 0.11f).coerceAtLeast(1.6f)
                            drawCircle(
                                color = completedColor.copy(alpha = 0.90f),
                                radius = (this.size.minDimension - stroke) / 2f,
                                style = Stroke(width = stroke)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Downloaded",
                            tint = completedColor,
                            modifier = Modifier.size(size * 0.66f)
                        )
                    }
                }

                LibraryDownloadVisualState.SPINNING -> {
                    val infinite = rememberInfiniteTransition(label = "lib_dl_spin")
                    val angle by infinite.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 900, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "lib_dl_spin_angle"
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = (this.size.minDimension * 0.13f).coerceAtLeast(1.8f)
                        val inset = stroke / 2f
                        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                        drawCircle(
                            color = accentColor.copy(alpha = 0.20f),
                            radius = (this.size.minDimension - stroke) / 2f,
                            style = Stroke(width = stroke)
                        )
                        drawArc(
                            color = accentColor,
                            startAngle = angle - 90f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                }

                LibraryDownloadVisualState.PROGRESS -> {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = (this.size.minDimension * 0.13f).coerceAtLeast(1.8f)
                        val inset = stroke / 2f
                        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                        drawCircle(
                            color = accentColor.copy(alpha = 0.22f),
                            radius = (this.size.minDimension - stroke) / 2f,
                            style = Stroke(width = stroke)
                        )
                        drawArc(
                            color = accentColor,
                            startAngle = -90f,
                            sweepAngle = (animatedProgress.coerceAtLeast(0.06f) * 360f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        // Tiny crisp stop square inside ring
                        val sq = this.size.minDimension * 0.28f
                        drawRect(
                            color = accentColor,
                            topLeft = Offset((this.size.width - sq) / 2f, (this.size.height - sq) / 2f),
                            size = Size(sq, sq)
                        )
                    }
                }

                LibraryDownloadVisualState.PAUSED -> {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = (this.size.minDimension * 0.12f).coerceAtLeast(1.6f)
                        val inset = stroke / 2f
                        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.18f),
                            radius = (this.size.minDimension - stroke) / 2f,
                            style = Stroke(width = stroke)
                        )
                        if (animatedProgress > 0f) {
                            drawArc(
                                color = Color.White.copy(alpha = 0.72f),
                                startAngle = -90f,
                                sweepAngle = animatedProgress * 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                        val barW = this.size.minDimension * 0.10f
                        val barH = this.size.minDimension * 0.34f
                        val top = (this.size.height - barH) / 2f
                        val gap = barW * 1.15f
                        drawRect(
                            color = Color.White.copy(alpha = 0.85f),
                            topLeft = Offset(this.size.width / 2f - gap / 2f - barW, top),
                            size = Size(barW, barH)
                        )
                        drawRect(
                            color = Color.White.copy(alpha = 0.85f),
                            topLeft = Offset(this.size.width / 2f + gap / 2f, top),
                            size = Size(barW, barH)
                        )
                    }
                }

                LibraryDownloadVisualState.FAILED -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = (this.size.minDimension * 0.12f).coerceAtLeast(1.6f)
                            drawCircle(
                                color = failedColor.copy(alpha = 0.88f),
                                radius = (this.size.minDimension - stroke) / 2f,
                                style = Stroke(width = stroke)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Retry Download",
                            tint = failedColor,
                            modifier = Modifier.size(size * 0.58f)
                        )
                    }
                }
            }
        }
    }
}
