package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import com.example.R
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite

/**
 * MaQi specular Card Depth lighting effect.
 * Renders a crisp physical glossy sheen on the top edge and surface of cards.
 */
fun Modifier.maqiCardDepth(
    shape: Shape = RoundedCornerShape(12.dp),
    edgeStrength: Float = 0.28f,
    sheenStrength: Float = 0.12f
): Modifier {
    if (!com.example.ui.theme.AppThemeConfig.cardDepthState.value) {
        return this
    }
    val withEdge = this.border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = edgeStrength),
                Color.White.copy(alpha = edgeStrength * 0.4f),
                Color.Transparent
            )
        ),
        shape = shape
    )

    return withEdge.drawWithContent {
        drawContent()
        val sheenHeight = size.height * 0.28f
        if (sheenHeight > 0f) {
            val outline = shape.createOutline(size, layoutDirection, this)
            val shapePath = outline.toPath()
            clipPath(shapePath) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = sheenStrength),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = sheenHeight
                    ),
                    size = Size(size.width, sheenHeight)
                )
            }
        }
    }
}

private fun Outline.toPath(): Path = when (this) {
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Generic -> path
}

/**
 * Authentic Rating Badges (MAL, IMDb, TMDB):
 * Displays ONLY real ratings returned by the APIs — no static fallbacks or duplicated scores.
 */
@Composable
fun MaQiRatingBadgeRow(
    imdbRating: Double? = null,
    tmdbRating: Double? = null,
    malRating: Double? = null,
    modifier: Modifier = Modifier
) {
    val validImdb = imdbRating?.takeIf { it > 0.0 }
    val validTmdb = tmdbRating?.takeIf { it > 0.0 }
    val validMal = malRating?.takeIf { it > 0.0 }

    if (validImdb == null && validTmdb == null && validMal == null) return

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. IMDb Badge (Official SVG + Gold Score)
        if (validImdb != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.rating_imdb),
                    contentDescription = "IMDb",
                    modifier = Modifier.size(width = 30.dp, height = 16.dp)
                )
                Text(
                    text = String.format(java.util.Locale.US, "%.1f", validImdb),
                    color = Color(0xFFF5C518),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            }
        }

        // 2. TMDB Badge (Official Cyan SVG + Cyan Score)
        if (validTmdb != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.rating_tmdb),
                    contentDescription = "TMDB",
                    modifier = Modifier.size(width = 16.dp, height = 16.dp)
                )
                Text(
                    text = String.format(java.util.Locale.US, "%.1f", validTmdb),
                    color = Color(0xFF01B4E4),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            }
        }

        // 3. MyAnimeList (MAL) Badge (Official Blue SVG + Blue Score)
        if (validMal != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.rating_mal),
                    contentDescription = "MyAnimeList",
                    modifier = Modifier.size(width = 16.dp, height = 16.dp)
                )
                Text(
                    text = String.format(java.util.Locale.US, "%.1f", validMal),
                    color = Color(0xFF2E51A2),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            }
        }
    }
}

