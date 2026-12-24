package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppThemeConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Pull-down elastic hero overscroll state for details screens.
 * Reuses damped spring physics and keeps all values read-only inside graphicsLayer
 * so scrolling stays locked at 60/120fps without triggering recomposition.
 */
@Stable
class HeroStretchOverscrollState internal constructor(
    private val scope: CoroutineScope,
    private val maxStretchPx: Float,
    private val isAtTop: () -> Boolean
) {
    private val stretchAnim = Animatable(0f)
    private var settleJob: Job? = null

    val stretchPx: Float
        get() = stretchAnim.value

    val zoomScale: Float
        get() = 1f + (stretchAnim.value / maxStretchPx.coerceAtLeast(1f)) * 0.22f

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (source == NestedScrollSource.UserInput && available.y > 0f && isAtTop()) {
                val resistance = 1f / (1f + stretchAnim.value / (maxStretchPx * 0.9f))
                val next = (stretchAnim.value + available.y * 0.55f * resistance)
                    .coerceIn(0f, maxStretchPx)
                snapTo(next)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y < 0f && stretchAnim.value > 0f) {
                val next = (stretchAnim.value + available.y).coerceAtLeast(0f)
                val consumed = next - stretchAnim.value
                snapTo(next)
                return Offset(0f, consumed)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (stretchAnim.value > 0f || abs(available.y) > 0f) {
                release()
            }
            return Velocity.Zero
        }
    }

    private fun snapTo(target: Float) {
        settleJob?.cancel()
        scope.launch { stretchAnim.snapTo(target) }
    }

    private fun release() {
        settleJob?.cancel()
        settleJob = scope.launch {
            stretchAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }
}

@Composable
fun rememberHeroStretchOverscroll(
    isAtTop: () -> Boolean,
    maxStretch: Dp = 150.dp
): HeroStretchOverscrollState {
    val scope = rememberCoroutineScope()
    val maxPx = with(LocalDensity.current) { maxStretch.toPx() }
    return remember(maxPx) {
        HeroStretchOverscrollState(scope, maxPx, isAtTop)
    }
}

/**
 * Applies pull-down stretch zoom anchored at top-center for hero posters or banners.
 */
fun Modifier.heroStretchBanner(state: HeroStretchOverscrollState): Modifier =
    this.graphicsLayer {
        val scale = state.zoomScale
        scaleX = scale
        scaleY = scale
        translationY = state.stretchPx * 0.28f
        transformOrigin = TransformOrigin(0.5f, 0f)
    }

/**
 * Smooth entrance reveal used when opening detail screens or secondary content panes.
 * Automatically respects MaQi's Animation Speed setting in [AppThemeConfig].
 */
fun Modifier.heroEntranceReveal(
    delayMillis: Int = 0,
    offsetYDp: Dp = 14.dp,
    startScale: Float = 0.975f
): Modifier = composed {
    val animDisabled = AppThemeConfig.animSpeedState.value == "off"
    if (animDisabled) return@composed this

    val progress = remember { Animatable(0f) }
    val durationMs = AppThemeConfig.getAnimationDuration(320)
    val scaledDelay = AppThemeConfig.getAnimationDuration(delayMillis)

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = durationMs,
                delayMillis = scaledDelay,
                easing = MaQiMotion.ExpressiveEase
            )
        )
    }

    val offsetPx = with(LocalDensity.current) { offsetYDp.toPx() }
    this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * offsetPx
        val s = startScale + (1f - startScale) * p
        scaleX = s
        scaleY = s
        transformOrigin = MaQiContainerOriginTracker.currentTransformOrigin()
    }
}

/**
 * Tactile micro-lift feedback for poster cards using an existing [MutableInteractionSource].
 */
fun Modifier.posterLift(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || AppThemeConfig.animSpeedState.value == "off") return@composed this
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = 440f
        ),
        label = "poster_lift_scale"
    )
    val elevationShiftPx = with(LocalDensity.current) { if (isPressed) 2.dp.toPx() else 0f }
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationY = elevationShiftPx
    }
}
