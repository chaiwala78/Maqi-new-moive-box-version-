package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Subtle glass spotlight glow that follows the finger on touch/drag and fades out on release.
 * Uses PointerEventPass.Final without consuming events so clicks and scrolling work untouched.
 * Adapted from Mochy-Music's TouchLight / FingerLamp.
 */
fun Modifier.maqiTouchLight(
    color: Color = Color.White,
    strength: Float = 0.14f,
    reach: Dp = 96.dp
): Modifier = composed {
    if (strength <= 0f) return@composed this
    val scope = rememberCoroutineScope()
    val lit = remember { Animatable(0f) }
    var touchPoint by remember { mutableStateOf(Offset.Zero) }

    this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                touchPoint = down.position
                scope.launch { lit.animateTo(1f, animationSpec = tween(durationMillis = 120)) }
                try {
                    do {
                        val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        val active = event.changes.firstOrNull { it.pressed }
                        if (active != null) {
                            touchPoint = active.position
                        }
                    } while (event.changes.any { it.pressed })
                } finally {
                    scope.launch { lit.animateTo(0f, animationSpec = tween(durationMillis = 280)) }
                }
            }
        }
        .drawWithContent {
            drawContent()
            val alpha = lit.value.coerceIn(0f, 1f)
            if (alpha > 0.004f) {
                val radiusPx = maxOf(reach.toPx(), size.maxDimension * 0.45f)
                drawRect(
                    color = color,
                    alpha = strength * 0.25f * alpha
                )
                drawRect(
                    brush = Brush.radialGradient(
                        0f to color.copy(alpha = strength * alpha),
                        0.4f to color.copy(alpha = strength * 0.5f * alpha),
                        1f to Color.Transparent,
                        center = touchPoint,
                        radius = radiusPx
                    )
                )
            }
        }
}
