package com.example.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val PROGRESSIVE_BLUR_AGSL = """
uniform shader content;
uniform float2 size;
uniform float maxRadius;
uniform float direction;

half4 main(float2 coord) {
    float t = direction > 0.5
        ? clamp(coord.y / max(size.y, 1.0), 0.0, 1.0)
        : clamp(1.0 - coord.y / max(size.y, 1.0), 0.0, 1.0);
    float r = t * t * maxRadius;
    if (r < 0.35) {
        return content.eval(coord);
    }
    half4 acc = content.eval(coord) * 0.24;
    float2 dx = float2(r, 0.0);
    float2 dy = float2(0.0, r);
    acc += content.eval(clamp(coord + dx, float2(0.0), size)) * 0.11;
    acc += content.eval(clamp(coord - dx, float2(0.0), size)) * 0.11;
    acc += content.eval(clamp(coord + dy, float2(0.0), size)) * 0.11;
    acc += content.eval(clamp(coord - dy, float2(0.0), size)) * 0.11;
    float2 d1 = float2(r * 0.707, r * 0.707);
    float2 d2 = float2(r * 0.707, -r * 0.707);
    acc += content.eval(clamp(coord + d1, float2(0.0), size)) * 0.08;
    acc += content.eval(clamp(coord - d1, float2(0.0), size)) * 0.08;
    acc += content.eval(clamp(coord + d2, float2(0.0), size)) * 0.08;
    acc += content.eval(clamp(coord - d2, float2(0.0), size)) * 0.08;
    return acc;
}
"""

enum class MaQiBlurEdge {
    TOP,
    BOTTOM
}

/**
 * Applies a soft progressive edge blur on Android 13+ (API 33+) using AGSL RuntimeShader.
 * Safely becomes a no-op on API < 33 so callers can pair it with [MaQiProgressiveScrim].
 * Adapted from Mochy-Music's ProgressiveBlur.
 */
fun Modifier.maqiProgressiveBlur(
    edge: MaQiBlurEdge = MaQiBlurEdge.BOTTOM,
    maxRadiusPx: Float = 22f
): Modifier = composed {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(PROGRESSIVE_BLUR_AGSL) }
        graphicsLayer {
            if (size.width > 0f && size.height > 0f) {
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("maxRadius", maxRadiusPx)
                shader.setFloatUniform("direction", if (edge == MaQiBlurEdge.BOTTOM) 1f else 0f)
                renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                    .asComposeRenderEffect()
            }
        }
    } else {
        this
    }
}

/**
 * Smooth multi-stop gradient scrim for top/bottom floating chrome across all Android versions.
 */
@Composable
fun MaQiProgressiveScrim(
    edge: MaQiBlurEdge,
    height: Dp = 84.dp,
    color: Color = Color.Black,
    maxAlpha: Float = 0.88f,
    modifier: Modifier = Modifier
) {
    val brush = remember(edge, color, maxAlpha) {
        if (edge == MaQiBlurEdge.BOTTOM) {
            Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.35f to color.copy(alpha = maxAlpha * 0.28f),
                0.70f to color.copy(alpha = maxAlpha * 0.72f),
                1.0f to color.copy(alpha = maxAlpha)
            )
        } else {
            Brush.verticalGradient(
                0.0f to color.copy(alpha = maxAlpha),
                0.30f to color.copy(alpha = maxAlpha * 0.72f),
                0.65f to color.copy(alpha = maxAlpha * 0.28f),
                1.0f to Color.Transparent
            )
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(brush)
    )
}
