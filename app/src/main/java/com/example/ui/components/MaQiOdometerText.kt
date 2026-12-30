package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PlusJakartaSansFontFamily
import kotlin.math.ceil

/**
 * Layout-stable rolling digit counter adapted from Mochy-Music's OdometerText.
 * Digits animate smoothly along vertical reels with soft top/bottom fade masks.
 */
@Composable
fun MaQiOdometerText(
    value: String,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    fontSize: TextUnit = 32.sp,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    fontFamily: FontFamily = PlusJakartaSansFontFamily,
    letterSpacing: TextUnit = (-0.5).sp,
    animationDurationMs: Int = 480
) {
    val density = LocalDensity.current
    // Round up to a whole pixel so digit 9 never drifts relative to digit 0.
    val digitHeightPx = with(density) { ceil(fontSize.toPx() * 1.28f) }
    val digitHeightDp = with(density) { digitHeightPx.toDp() }
    val textStyle = remember(color, fontSize, fontWeight, fontFamily, letterSpacing) {
        TextStyle(
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            fontFeatureSettings = "tnum"
        )
    }

    val fadeBrush = remember {
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.12f to Color.Black,
            0.88f to Color.Black,
            1f to Color.Transparent
        )
    }

    Row(
        modifier = modifier
            .height(digitHeightDp)
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        val len = value.length
        value.forEachIndexed { index, ch ->
            // Key from the right so inserting a leading digit doesn't reset lower place reels.
            val reverseKey = len - index
            if (ch.isDigit()) {
                OdometerDigitReel(
                    targetDigit = ch.digitToInt(),
                    placeKey = reverseKey,
                    digitHeightDp = digitHeightDp,
                    digitHeightPx = digitHeightPx,
                    textStyle = textStyle,
                    durationMs = animationDurationMs
                )
            } else {
                Box(
                    modifier = Modifier.height(digitHeightDp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ch.toString(),
                        style = textStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun OdometerDigitReel(
    targetDigit: Int,
    placeKey: Int,
    digitHeightDp: Dp,
    digitHeightPx: Float,
    textStyle: TextStyle,
    durationMs: Int
) {
    val animatedIndex = remember(placeKey) { Animatable(targetDigit.toFloat()) }

    LaunchedEffect(targetDigit) {
        animatedIndex.animateTo(
            targetValue = targetDigit.toFloat(),
            animationSpec = tween(
                durationMillis = durationMs,
                easing = FastOutSlowInEasing
            )
        )
    }

    Box(
        modifier = Modifier
            .height(digitHeightDp)
            .clipToBounds(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Unbounded height is required so the parent Box doesn't clip digits 1..9 at measure time.
        Column(
            modifier = Modifier
                .wrapContentHeight(align = Alignment.Top, unbounded = true)
                .requiredHeight(digitHeightDp * 10)
                .graphicsLayer {
                    translationY = -animatedIndex.value * digitHeightPx
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            for (d in 0..9) {
                Box(
                    modifier = Modifier.height(digitHeightDp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = d.toString(),
                        style = textStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
