package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalThemeAccentGradient
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.LocalThemeGlowColor
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ultra-premium linear progress bar featuring dynamic gradient fills,
 * subtle neon bloom/glow halo, and a luminous leading-edge highlight spark.
 */
@Composable
fun GradientGlowLinearProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 3.5.dp,
    glowRadius: Dp = 3.5.dp,
    trackColor: Color = Color.White.copy(alpha = 0.12f),
    gradientColors: List<Color>? = null,
    glowColor: Color? = null,
    animate: Boolean = true,
    showLeadingSpark: Boolean = true
) {
    val themeColor = LocalThemeColor.current
    val themeGradient = LocalThemeAccentGradient.current
    val defaultGlow = LocalThemeGlowColor.current

    val safeProgress = progress.coerceIn(0f, 1f)

    val currentProgress by if (animate) {
        animateFloatAsState(
            targetValue = safeProgress,
            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
            label = "gradient_glow_linear_progress"
        )
    } else {
        androidx.compose.runtime.rememberUpdatedState(safeProgress)
    }

    val effectiveColors = gradientColors ?: run {
        if (themeGradient.size >= 2) {
            listOf(
                themeGradient.first(),
                themeGradient.last(),
                themeGradient.last().copy(alpha = 0.9f)
            )
        } else {
            listOf(themeColor, themeColor.copy(alpha = 0.85f))
        }
    }

    val effectiveGlow = glowColor ?: defaultGlow

    val totalHeight = height + (glowRadius * 2)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
    ) {
        val width = size.width
        if (width <= 0f) return@Canvas

        val glowRadiusPx = glowRadius.toPx()
        val heightPx = height.toPx()
        val trackTop = glowRadiusPx
        val cornerRadius = CornerRadius(heightPx / 2f, heightPx / 2f)

        // 1. Frosted Obsidian Background Track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, trackTop),
            size = Size(width, heightPx),
            cornerRadius = cornerRadius
        )

        val progressWidth = (width * currentProgress).coerceIn(0f, width)

        if (progressWidth > 1f) {
            val fillBrush = Brush.horizontalGradient(
                colors = effectiveColors,
                startX = 0f,
                endX = progressWidth
            )

            // 2. Ambient Neon Glow Layer (diffused outer bloom)
            val glowBrush = Brush.horizontalGradient(
                colors = listOf(
                    effectiveGlow.copy(alpha = 0.15f),
                    effectiveGlow.copy(alpha = 0.38f),
                    effectiveGlow.copy(alpha = 0.55f)
                ),
                startX = 0f,
                endX = progressWidth
            )

            drawRoundRect(
                brush = glowBrush,
                topLeft = Offset(0f, trackTop - (glowRadiusPx * 0.7f)),
                size = Size(
                    (progressWidth + (glowRadiusPx * 0.5f)).coerceAtMost(width),
                    heightPx + (glowRadiusPx * 1.4f)
                ),
                cornerRadius = CornerRadius(
                    (heightPx + glowRadiusPx * 1.4f) / 2f,
                    (heightPx + glowRadiusPx * 1.4f) / 2f
                )
            )

            // 3. Crisp Foreground Gradient Bar
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset(0f, trackTop),
                size = Size(progressWidth, heightPx),
                cornerRadius = cornerRadius
            )

            // 4. Luminous Leading-Edge Spark / Specular Pip
            if (showLeadingSpark && progressWidth >= heightPx) {
                val sparkCenterX = (progressWidth - (heightPx / 2f)).coerceAtLeast(heightPx / 2f)
                val sparkCenterY = trackTop + (heightPx / 2f)

                // Soft spark aura
                drawCircle(
                    color = Color.White.copy(alpha = 0.45f),
                    radius = heightPx * 0.9f,
                    center = Offset(sparkCenterX, sparkCenterY)
                )

                // Crisp bright core
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = heightPx * 0.45f,
                    center = Offset(sparkCenterX, sparkCenterY)
                )
            }
        }
    }
}

/**
 * Functional overload accepting a lambda progress provider for high-efficiency recomposition.
 */
@Composable
fun GradientGlowLinearProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    height: Dp = 3.5.dp,
    glowRadius: Dp = 3.5.dp,
    trackColor: Color = Color.White.copy(alpha = 0.12f),
    gradientColors: List<Color>? = null,
    glowColor: Color? = null,
    animate: Boolean = false,
    showLeadingSpark: Boolean = true
) {
    GradientGlowLinearProgressBar(
        progress = progress(),
        modifier = modifier,
        height = height,
        glowRadius = glowRadius,
        trackColor = trackColor,
        gradientColors = gradientColors,
        glowColor = glowColor,
        animate = animate,
        showLeadingSpark = showLeadingSpark
    )
}

/**
 * Ultra-premium circular progress indicator featuring sweep gradient and outer neon glow.
 */
@Composable
fun GradientGlowCircularProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.5.dp,
    glowStrokeExtra: Dp = 2.dp,
    trackColor: Color = Color.White.copy(alpha = 0.12f),
    gradientColors: List<Color>? = null,
    glowColor: Color? = null,
    animate: Boolean = true
) {
    val themeColor = LocalThemeColor.current
    val themeGradient = LocalThemeAccentGradient.current
    val defaultGlow = LocalThemeGlowColor.current

    val safeProgress = progress.coerceIn(0f, 1f)

    val currentProgress by if (animate) {
        animateFloatAsState(
            targetValue = safeProgress,
            animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            label = "gradient_glow_circular_progress"
        )
    } else {
        androidx.compose.runtime.rememberUpdatedState(safeProgress)
    }

    val effectiveColors = gradientColors ?: run {
        if (themeGradient.size >= 2) {
            listOf(themeGradient.first(), themeGradient.last(), Color.White.copy(alpha = 0.85f))
        } else {
            listOf(themeColor, themeColor.copy(alpha = 0.85f))
        }
    }

    val effectiveGlow = glowColor ?: defaultGlow

    Canvas(modifier = modifier) {
        val strokePx = strokeWidth.toPx()
        val glowExtraPx = glowStrokeExtra.toPx()

        val diameter = size.minDimension - (strokePx * 2) - (glowExtraPx * 2)
        if (diameter <= 0f) return@Canvas

        val radius = diameter / 2f
        val centerOffset = Offset(size.width / 2f, size.height / 2f)
        val arcTopLeft = Offset(centerOffset.x - radius, centerOffset.y - radius)
        val arcSize = Size(radius * 2, radius * 2)

        // 1. Background Track Ring
        drawCircle(
            color = trackColor,
            radius = radius,
            center = centerOffset,
            style = Stroke(width = strokePx)
        )

        val sweepAngle = currentProgress * 360f

        if (sweepAngle > 0.5f) {
            // 2. Ambient Glow Arc (wider stroke with diffused alpha)
            drawArc(
                color = effectiveGlow.copy(alpha = 0.42f),
                startAngle = -90f,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(
                    width = strokePx + (glowExtraPx * 2),
                    cap = StrokeCap.Round
                )
            )

            // 3. Crisp Foreground Gradient Arc
            val arcBrush = Brush.sweepGradient(
                colors = effectiveColors,
                center = centerOffset
            )

            drawArc(
                brush = arcBrush,
                startAngle = -90f,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round
                )
            )

            // 4. Luminous Tip Glow Point
            val endAngleRad = Math.toRadians((-90.0 + sweepAngle))
            val tipX = centerOffset.x + (radius * cos(endAngleRad)).toFloat()
            val tipY = centerOffset.y + (radius * sin(endAngleRad)).toFloat()

            drawCircle(
                color = Color.White.copy(alpha = 0.75f),
                radius = strokePx * 0.75f,
                center = Offset(tipX, tipY)
            )
        }
    }
}
