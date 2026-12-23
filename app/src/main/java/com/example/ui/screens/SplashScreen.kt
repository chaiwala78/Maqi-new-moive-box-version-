package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.ui.components.MaQiMotion
import com.example.ui.theme.LocalThemeColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Premium cinematic edge-to-edge splash screen playing the MaQi Lottie animation
 * (maqi_splash_final.json), finishing with a Mochy-style Launch Intro Morph exit
 * (expanding orbital aperture ring + smooth zoom-dissolve reveal into Home).
 */
@Composable
fun SplashScreen(
    onSplashFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val accentColor = LocalThemeColor.current
    val morphExitProgress = remember { Animatable(0f) }

    val composition by rememberLottieComposition(
        LottieCompositionSpec.Asset("maqi_splash_final.json")
    )
    val animState = animateLottieCompositionAsState(
        composition = composition,
        iterations = 1,
        speed = 1.0f
    )

    var hasFinished by remember { mutableStateOf(false) }

    fun triggerFinish() {
        if (!hasFinished) {
            hasFinished = true
            scope.launch {
                val exitMs = MaQiMotion.duration(360)
                if (exitMs > 0) {
                    morphExitProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = exitMs, easing = FastOutSlowInEasing)
                    )
                }
                onSplashFinished()
            }
        }
    }

    // Intercept back button during splash so it doesn't accidentally exit immediately
    BackHandler {
        triggerFinish()
    }

    // Trigger completion when Lottie finishes playback
    LaunchedEffect(animState.isAtEnd, animState.progress) {
        if ((animState.isAtEnd || animState.progress >= 0.99f) && composition != null) {
            delay(80)
            triggerFinish()
        }
    }

    // Fallback safety timer: animation is 180 frames @ 60fps = 3.0s
    LaunchedEffect(Unit) {
        delay(3500)
        triggerFinish()
    }

    val exitP = morphExitProgress.value

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (1f - exitP).coerceIn(0f, 1f)
            }
            .background(Color.Black)
            .testTag("splash_screen")
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                // Tapping allows skipping the splash screen with the morph exit
                triggerFinish()
            },
        contentAlignment = Alignment.Center
    ) {
        LottieAnimation(
            composition = composition,
            progress = { animState.progress },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f + (exitP * 0.16f)
                    scaleX = s
                    scaleY = s
                    alpha = (1f - exitP * 1.15f).coerceIn(0f, 1f)
                },
            contentScale = ContentScale.Crop
        )

        // Expanding Orbital Aperture Ring during Launch Intro Morph Exit
        if (exitP > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxR = size.maxDimension * 0.85f
                val r = maxR * exitP
                val ringAlpha = (1f - exitP).coerceIn(0f, 1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.22f * ringAlpha),
                            Color.Transparent
                        ),
                        center = center,
                        radius = r.coerceAtLeast(1f)
                    ),
                    radius = r.coerceAtLeast(1f),
                    center = center
                )
                drawCircle(
                    color = accentColor.copy(alpha = 0.55f * ringAlpha),
                    radius = r.coerceAtLeast(1f),
                    center = center,
                    style = Stroke(width = (3.dp.toPx() * ringAlpha).coerceAtLeast(0.5f))
                )
            }
        }
    }
}
