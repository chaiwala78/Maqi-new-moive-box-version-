package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalThemeAccentGradient
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.LocalThemeGlowColor
import com.example.ui.theme.PureBlack
import com.example.ui.theme.PureWhite
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.launch

/**
 * Animated Floating Scroll-To-Top button with dynamic circular progress indicator ring.
 * Displays real-time scroll progress around a sleek glassmorphic circular button.
 */
@Composable
fun ScrollToTopProgressButton(
    scrollState: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier,
    thresholdPx: Int = 600,
    size: Dp = 46.dp,
    strokeWidth: Dp = 2.8.dp
) {
    val coroutineScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { scrollState.value > thresholdPx }
    }
    val targetProgress by remember {
        derivedStateOf {
            if (scrollState.maxValue > 0) {
                (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
            } else 0f
        }
    }

    ScrollToTopProgressButtonBase(
        visible = showScrollToTop,
        progress = targetProgress,
        onClick = {
            coroutineScope.launch {
                scrollState.animateScrollTo(
                    0,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                )
            }
        },
        modifier = modifier,
        size = size,
        strokeWidth = strokeWidth
    )
}

@Composable
fun ScrollToTopProgressButton(
    lazyGridState: LazyGridState,
    modifier: Modifier = Modifier,
    thresholdIndex: Int = 6,
    size: Dp = 46.dp,
    strokeWidth: Dp = 2.8.dp
) {
    val coroutineScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { lazyGridState.firstVisibleItemIndex > thresholdIndex }
    }
    val targetProgress by remember {
        derivedStateOf {
            val total = lazyGridState.layoutInfo.totalItemsCount
            if (total > 1) {
                (lazyGridState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
            } else 0f
        }
    }

    ScrollToTopProgressButtonBase(
        visible = showScrollToTop,
        progress = targetProgress,
        onClick = {
            coroutineScope.launch {
                lazyGridState.animateScrollToItem(0)
            }
        },
        modifier = modifier,
        size = size,
        strokeWidth = strokeWidth
    )
}

@Composable
fun ScrollToTopProgressButton(
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
    thresholdIndex: Int = 4,
    size: Dp = 46.dp,
    strokeWidth: Dp = 2.8.dp
) {
    val coroutineScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { lazyListState.firstVisibleItemIndex > thresholdIndex }
    }
    val targetProgress by remember {
        derivedStateOf {
            val total = lazyListState.layoutInfo.totalItemsCount
            if (total > 1) {
                (lazyListState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
            } else 0f
        }
    }

    ScrollToTopProgressButtonBase(
        visible = showScrollToTop,
        progress = targetProgress,
        onClick = {
            coroutineScope.launch {
                lazyListState.animateScrollToItem(0)
            }
        },
        modifier = modifier,
        size = size,
        strokeWidth = strokeWidth
    )
}

@Composable
fun ScrollToTopProgressButtonBase(
    visible: Boolean,
    progress: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    strokeWidth: Dp = 2.8.dp
) {
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val themeGradient = LocalThemeAccentGradient.current
    val glowColor = LocalThemeGlowColor.current

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "scroll_progress_anim"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(220)) +
                scaleIn(
                    initialScale = 0.75f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) +
                slideInVertically(initialOffsetY = { 45 }),
        exit = fadeOut(animationSpec = tween(180)) +
                scaleOut(targetScale = 0.75f) +
                slideOutVertically(targetOffsetY = { 45 }),
        modifier = modifier
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()

        val scaleAnim by animateFloatAsState(
            targetValue = if (isPressed) 0.88f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "fab_pressed_scale"
        )

        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scaleAnim
                    scaleY = scaleAnim
                }
                .shadow(
                    elevation = 12.dp,
                    shape = CircleShape,
                    ambientColor = themeColor.copy(alpha = 0.4f),
                    spotColor = themeColor.copy(alpha = 0.6f)
                )
                .clip(CircleShape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFA202028),
                            Color(0xFA0E0E12)
                        )
                    )
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null
                ) {
                    triggerHaptic()
                    onClick()
                }
                .testTag("scroll_to_top_button"),
            contentAlignment = Alignment.Center
        ) {
            // Circular Progress Indicator Ring with Track
            val trackColor = Color.White.copy(alpha = 0.12f)
            val strokePx = with(androidx.compose.ui.platform.LocalDensity.current) { strokeWidth.toPx() }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
            ) {
                val diameter = size.toPx() - (strokePx * 2) - 6.dp.toPx()
                val radius = diameter / 2f
                val centerOffset = Offset(size.toPx() / 2f, size.toPx() / 2f)

                // 1. Background Track Ring
                drawCircle(
                    color = trackColor,
                    radius = radius,
                    center = centerOffset,
                    style = Stroke(width = strokePx)
                )

                // 2. Animated Progress Arc with Multi-stop Gradient & Neon Glow
                val sweepAngle = animatedProgress * 360f
                if (sweepAngle > 0.5f) {
                    val arcTopLeft = Offset(centerOffset.x - radius, centerOffset.y - radius)
                    val arcSize = Size(radius * 2, radius * 2)

                    // Ambient Neon Glow Arc (diffused aura)
                    drawArc(
                        color = glowColor.copy(alpha = 0.42f),
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(
                            width = strokePx + 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    )

                    // Crisp Dynamic Sweep Gradient Arc
                    val arcBrush = Brush.sweepGradient(
                        colors = listOf(
                            themeGradient.first(),
                            themeGradient.last(),
                            Color.White.copy(alpha = 0.85f)
                        ),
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

                    // Luminous Tip Highlight Spark
                    val endAngleRad = Math.toRadians((-90.0 + sweepAngle))
                    val tipX = centerOffset.x + (radius * kotlin.math.cos(endAngleRad)).toFloat()
                    val tipY = centerOffset.y + (radius * kotlin.math.sin(endAngleRad)).toFloat()
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = strokePx * 0.7f,
                        center = Offset(tipX, tipY)
                    )
                }
            }

            // Arrow Icon in Center
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = "Scroll to top",
                tint = PureWhite,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        translationY = if (isPressed) -2f else 0f
                    }
            )
        }
    }
}
