package com.example.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val MaQiRevealEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val RevealFadeMs = 300
private const val BonesFadeOutMs = 190
private const val BurstWindowMs = 180L
private const val BurstStepMs = 32
private const val MaxBurstSteps = 5

@Stable
class MaQiRevealSeenState(initial: Collection<String> = emptyList()) {
    private val seen = LinkedHashSet<String>(initial)
    private var lastBurstAt = 0L
    private var burstStep = 0

    fun hasSeen(key: String): Boolean = key in seen

    fun markSeen(key: String) {
        seen.add(key)
    }

    internal fun nextBurstDelayMs(): Int {
        val now = SystemClock.uptimeMillis()
        if (now - lastBurstAt > BurstWindowMs) {
            burstStep = 0
        } else {
            burstStep = (burstStep + 1).coerceAtMost(MaxBurstSteps)
        }
        lastBurstAt = now
        return burstStep * BurstStepMs
    }

    companion object {
        val Saver: Saver<MaQiRevealSeenState, ArrayList<String>> = Saver(
            save = { ArrayList(it.seen) },
            restore = { MaQiRevealSeenState(it) }
        )
    }
}

@Composable
fun rememberMaQiRevealSeenState(): MaQiRevealSeenState =
    rememberSaveable(saver = MaQiRevealSeenState.Saver) { MaQiRevealSeenState() }

/**
 * Crossfades cleanly from skeleton placeholders to loaded content with a gentle upward lift.
 * Adapted from Mochy-Music's RevealWhenLoaded.
 */
@Composable
fun <T : Any> MaQiRevealWhenLoaded(
    data: T?,
    modifier: Modifier = Modifier,
    slideOffset: Dp = 14.dp,
    skeleton: @Composable () -> Unit,
    content: @Composable (T) -> Unit
) {
    val slidePx = with(LocalDensity.current) { slideOffset.roundToPx() }
    AnimatedContent(
        targetState = data,
        transitionSpec = {
            if (targetState != null) {
                (fadeIn(tween(RevealFadeMs, easing = MaQiRevealEasing)) +
                    slideInVertically(tween(RevealFadeMs, easing = MaQiRevealEasing)) { slidePx })
                    .togetherWith(fadeOut(tween(BonesFadeOutMs)))
                    .using(SizeTransform(clip = false))
            } else {
                fadeIn(tween(BonesFadeOutMs))
                    .togetherWith(fadeOut(tween(BonesFadeOutMs)))
                    .using(SizeTransform(clip = false))
            }
        },
        label = "MaQiRevealWhenLoaded",
        modifier = modifier
    ) { state ->
        if (state == null) skeleton() else content(state)
    }
}

/**
 * Smoothly fades and lifts an item the first time its [key] enters composition.
 * Automatically skips animation when [skipWhileScrolling] is true to prevent fling jank.
 * Adapted from Mochy-Music's revealOnAppear.
 */
fun Modifier.maqiRevealOnAppear(
    key: String,
    seenState: MaQiRevealSeenState? = null,
    slideOffset: Dp = 14.dp,
    skipWhileScrolling: Boolean = false
): Modifier = composed {
    val alreadySeen = remember(key) { seenState?.hasSeen(key) == true }
    val shouldAnimate = !alreadySeen && !skipWhileScrolling
    val alpha = remember(key) { Animatable(if (shouldAnimate) 0f else 1f) }
    val translateY = remember(key) { Animatable(if (shouldAnimate) 1f else 0f) }
    val slidePx = with(LocalDensity.current) { slideOffset.toPx() }

    LaunchedEffect(key) {
        if (!alreadySeen) {
            seenState?.markSeen(key)
        }
        if (shouldAnimate) {
            val delayMs = seenState?.nextBurstDelayMs() ?: 0
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = RevealFadeMs, delayMillis = delayMs, easing = MaQiRevealEasing)
            )
        }
    }
    LaunchedEffect(key) {
        if (shouldAnimate) {
            val delayMs = seenState?.nextBurstDelayMs() ?: 0
            translateY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = RevealFadeMs, delayMillis = delayMs, easing = MaQiRevealEasing)
            )
        }
    }

    graphicsLayer {
        this.alpha = alpha.value
        this.translationY = translateY.value * slidePx
    }
}
