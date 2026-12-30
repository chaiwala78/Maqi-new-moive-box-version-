package com.example.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Soft alpha fading edges for horizontal/vertical scrollable lists so cards dissolve gently
 * instead of clipping abruptly at the screen border.
 * Adapted from Mochy-Music's FadingEdge.
 */
fun Modifier.maqiFadingEdge(
    left: Dp = 0.dp,
    top: Dp = 0.dp,
    right: Dp = 0.dp,
    bottom: Dp = 0.dp
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (left > 0.dp) {
            val w = left.toPx().coerceAtMost(size.width / 2f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startX = 0f,
                    endX = w
                ),
                blendMode = BlendMode.DstIn
            )
        }
        if (right > 0.dp) {
            val w = right.toPx().coerceAtMost(size.width / 2f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startX = size.width - w,
                    endX = size.width
                ),
                blendMode = BlendMode.DstIn
            )
        }
        if (top > 0.dp) {
            val h = top.toPx().coerceAtMost(size.height / 2f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = h
                ),
                blendMode = BlendMode.DstIn
            )
        }
        if (bottom > 0.dp) {
            val h = bottom.toPx().coerceAtMost(size.height / 2f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = size.height - h,
                    endY = size.height
                ),
                blendMode = BlendMode.DstIn
            )
        }
    }
