package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MAX_BOUNCE_PX = 130f
private const val RESISTANCE_FACTOR = 0.36f
private const val EDGE_SPRING_STIFFNESS = 175f

/**
 * Smooth vertical rubber-band edge bounce inspired by Mochy-Music's EdgeBounce.
 * Uses NestedScrollConnection so it works cleanly on Compose BOM 2024.09+ without experimental APIs.
 */
fun Modifier.maqiEdgeBounce(
    enabled: Boolean = true,
    maxOffsetPx: Float = MAX_BOUNCE_PX
): Modifier = composed {
    if (!enabled) return@composed this
    val scope = rememberCoroutineScope()
    val offsetY = remember { Animatable(0f) }

    val connection = remember(scope, maxOffsetPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val cur = offsetY.value
                if (source == NestedScrollSource.UserInput && cur != 0f) {
                    val pullingBack = (cur > 0f && available.y < 0f) || (cur < 0f && available.y > 0f)
                    if (pullingBack) {
                        val delta = available.y * RESISTANCE_FACTOR
                        val next = (cur + delta).let {
                            if (cur > 0f) it.coerceAtLeast(0f) else it.coerceAtMost(0f)
                        }
                        scope.launch { offsetY.snapTo(next) }
                        return Offset(0f, available.y)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 0.5f) {
                    val cur = offsetY.value
                    val damping = 1f - (abs(cur) / maxOffsetPx).coerceIn(0f, 0.85f)
                    val next = (cur + available.y * RESISTANCE_FACTOR * damping)
                        .coerceIn(-maxOffsetPx, maxOffsetPx)
                    scope.launch { offsetY.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(available.y) > 180f && offsetY.value == 0f) {
                    val impulse = (available.y * 0.016f).coerceIn(-maxOffsetPx * 0.45f, maxOffsetPx * 0.45f)
                    offsetY.animateTo(
                        targetValue = impulse,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 900f)
                    )
                }
                if (offsetY.value != 0f) {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = EDGE_SPRING_STIFFNESS
                        )
                    )
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .graphicsLayer { translationY = offsetY.value }
}
