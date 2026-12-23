package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily

/**
 * Hermite smoothstep interpolation used by ScrollAwayCover blur ramps
 * for silky easing instead of harsh linear blur jumps.
 */
fun maQiSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x < edge0) 0f else 1f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Cinematic Scroll-Away Blur Cover modifier:
 * As the user scrolls down past the hero banner, progressively blurs the artwork (Android 12+),
 * smoothly scales it back slightly into depth, applies gentle parallax, and dims cleanly into obsidian.
 */
fun Modifier.maQiScrollAwayCover(
    scrollPx: Int,
    maxBlurScrollPx: Float = 420f,
    maxBlurDp: Dp = 18.dp,
    stretchScale: Float = 1f,
    stretchOffsetPx: Float = 0f
): Modifier = composed {
    val rawProgress = (scrollPx / maxBlurScrollPx).coerceIn(0f, 1f)
    val eased = maQiSmoothstep(0.06f, 1f, rawProgress)
    val blurRadiusDp = (eased * maxBlurDp.value).dp

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && eased > 0.015f) {
        Modifier.blur(
            radius = blurRadiusDp,
            edgeTreatment = BlurredEdgeTreatment.Unbounded
        )
    } else {
        Modifier
    }

    this
        .then(blurModifier)
        .graphicsLayer {
            val depthScale = (1f - eased * 0.08f) * stretchScale
            scaleX = depthScale
            scaleY = depthScale
            translationY = scrollPx * 0.36f + stretchOffsetPx * 0.25f
            alpha = (1f - eased * 0.84f).coerceIn(0.16f, 1f)
        }
}

/**
 * Clean Frosted Collapsing Top Bar:
 * Smoothly transitions from transparent overlay controls at top of hero to a frosted dark glass bar
 * with ONLY Back button + Title + trailing Watchlist action as the user scrolls down.
 */
@Composable
fun MaQiDetailCollapsingTopBar(
    title: String,
    collapseFraction: Float,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accentColor: Color = LocalThemeColor.current,
    showBackButton: Boolean = true,
    applyStatusBarPadding: Boolean = true,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val easedBar = maQiSmoothstep(0.0f, 1.0f, collapseFraction)

    val glassBackground = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0A0B10).copy(alpha = easedBar * 0.96f),
            Color(0xFF10121A).copy(alpha = easedBar * 0.90f)
        )
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(glassBackground)
            .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = (1f - easedBar) * 0.48f))
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = (1f - easedBar) * 0.16f),
                            shape = CircleShape
                        )
                        .testTag("details_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = if (showBackButton) 10.dp else 4.dp)
                    .graphicsLayer {
                        alpha = easedBar
                        translationY = (1f - easedBar) * 14f
                    },
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = Color(0xFFA0A2B2),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(6.dp))
                trailingContent()
            }
        }

        // Subtle frosted hairline divider along bottom edge when collapsed
        if (easedBar > 0.05f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.04f * easedBar),
                                accentColor.copy(alpha = 0.30f * easedBar),
                                Color.White.copy(alpha = 0.14f * easedBar),
                                Color.White.copy(alpha = 0.04f * easedBar)
                            )
                        )
                    )
            )
        }
    }
}
