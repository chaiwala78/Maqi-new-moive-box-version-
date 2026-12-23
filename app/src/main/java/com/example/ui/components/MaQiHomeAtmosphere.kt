package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import coil.request.ImageRequest
import com.example.ui.theme.AppleHairlineBorder
import com.example.ui.theme.AppleOledBlack
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.MediumContrastText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.bouncyClickable
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Interactive mood / genre quick-filter options for the Home screen rail.
 */
enum class MaQiHomeMood(
    val id: String,
    val label: String,
    val icon: ImageVector
) {
    ALL("all", "All", Icons.Rounded.AutoAwesome),
    MOVIES("movies", "Movies", Icons.Default.Movie),
    SERIES("series", "Series", Icons.Default.Tv),
    KDRAMA("kdrama", "K-Drama", Icons.Default.Favorite),
    BOLLYWOOD("bollywood", "Bollywood", Icons.Default.LocalFireDepartment),
    ACTION("action", "Action", Icons.Default.TrendingUp),
    THRILLER("thriller", "Thriller", Icons.Default.Visibility)
}

// Lightweight in-memory LRU cache for extracted hero ambient colors
private val maqiAmbientColorCache = linkedMapOf<String, Color>()

/**
 * Extracts a cinematic dominant accent color from the active hero artwork URL
 * on a background dispatcher (downsampled to 48x48 for near-zero memory/CPU overhead)
 * and smoothly crossfades between slide colors.
 */
@Composable
fun rememberAmbientArtworkColor(
    imageUrl: String?,
    fallbackColor: Color = LocalThemeColor.current
): Color {
    val context = LocalContext.current
    val safeFallback = remember(fallbackColor) {
        // Keep pure-white default theme as a refined silver-indigo cinema glow rather than harsh flat white
        if (fallbackColor.red > 0.94f && fallbackColor.green > 0.94f && fallbackColor.blue > 0.94f) {
            Color(0xFF6B7CFF)
        } else {
            fallbackColor
        }
    }

    var targetColor by remember(imageUrl, safeFallback) {
        mutableStateOf(
            if (!imageUrl.isNullOrBlank()) maqiAmbientColorCache[imageUrl] ?: safeFallback
            else safeFallback
        )
    }

    LaunchedEffect(imageUrl, safeFallback, context) {
        if (imageUrl.isNullOrBlank()) {
            targetColor = safeFallback
            return@LaunchedEffect
        }
        val cached = maqiAmbientColorCache[imageUrl]
        if (cached != null) {
            targetColor = cached
            return@LaunchedEffect
        }

        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .size(48)
                    .allowHardware(false)
                    .build()
                val drawable = Coil.imageLoader(context).execute(request).drawable
                    ?: return@runCatching null
                val bitmap = (drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching null
                extractCinematicDominantColor(bitmap)
            }.getOrNull()
        }

        if (extracted != null) {
            synchronized(maqiAmbientColorCache) {
                maqiAmbientColorCache[imageUrl] = extracted
                if (maqiAmbientColorCache.size > 24) {
                    val oldestKey = maqiAmbientColorCache.keys.firstOrNull()
                    if (oldestKey != null) maqiAmbientColorCache.remove(oldestKey)
                }
            }
            targetColor = extracted
        } else {
            targetColor = safeFallback
        }
    }

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "maqi_ambient_artwork_color"
    )
    return animatedColor
}

/**
 * Samples a downscaled hero bitmap in HSV space, prioritizing rich saturated mid-tones
 * that look lush when feathered onto OLED black.
 */
private fun extractCinematicDominantColor(bitmap: Bitmap): Color? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null

    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    val hsv = FloatArray(3)
    var weightedR = 0.0
    var weightedG = 0.0
    var weightedB = 0.0
    var totalWeight = 0.0

    var fallbackR = 0.0
    var fallbackG = 0.0
    var fallbackB = 0.0
    var fallbackCount = 0

    // Stride by 2 for ultra-fast sampling
    var i = 0
    while (i < pixels.size) {
        val px = pixels[i]
        val alpha = (px ushr 24) and 0xFF
        if (alpha >= 180) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF

            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]

            if (value in 0.16f..0.94f) {
                fallbackR += r
                fallbackG += g
                fallbackB += b
                fallbackCount++

                if (sat >= 0.24f) {
                    // Reward vibrant mid-bright cinema hues
                    val weight = (sat * sat * (1f - kotlin.math.abs(value - 0.58f))).toDouble().coerceAtLeast(0.05)
                    weightedR += r * weight
                    weightedG += g * weight
                    weightedB += b * weight
                    totalWeight += weight
                }
            }
        }
        i += 2
    }

    val avgR: Int
    val avgG: Int
    val avgB: Int
    if (totalWeight > 0.0) {
        avgR = (weightedR / totalWeight).toInt().coerceIn(0, 255)
        avgG = (weightedG / totalWeight).toInt().coerceIn(0, 255)
        avgB = (weightedB / totalWeight).toInt().coerceIn(0, 255)
    } else if (fallbackCount > 0) {
        avgR = (fallbackR / fallbackCount).toInt().coerceIn(0, 255)
        avgG = (fallbackG / fallbackCount).toInt().coerceIn(0, 255)
        avgB = (fallbackB / fallbackCount).toInt().coerceIn(0, 255)
    } else {
        return null
    }

    android.graphics.Color.RGBToHSV(avgR, avgG, avgB, hsv)
    // Normalize into a refined OLED cinema glow envelope
    hsv[1] = hsv[1].coerceIn(0.42f, 0.90f)
    hsv[2] = hsv[2].coerceIn(0.56f, 0.88f)
    val refinedArgb = android.graphics.Color.HSVToColor(hsv)
    return Color(refinedArgb)
}

/**
 * Hardware-accelerated multi-stop radial ambient canvas glow anchored behind the Home Hero
 * and mood rail. Dynamically shifts color with the active Hero slide and softly feathers
 * away as the user scrolls deeper into the OLED catalog.
 */
@Composable
fun MaQiAmbientCanvasGlow(
    ambientColor: Color,
    scrollOffsetPx: Int = 0,
    modifier: Modifier = Modifier
) {
    val secondaryGlow = remember(ambientColor) {
        Color(
            red = (ambientColor.red * 0.70f + 0.14f).coerceIn(0f, 1f),
            green = (ambientColor.green * 0.58f + 0.08f).coerceIn(0f, 1f),
            blue = (ambientColor.blue * 0.82f + 0.16f).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(540.dp)
            .graphicsLayer {
                val fade = (1f - (scrollOffsetPx / 760f)).coerceIn(0.10f, 1f)
                alpha = fade
                translationY = -(scrollOffsetPx * 0.22f).coerceIn(0f, 220f)
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxDim = max(size.width, size.height).coerceAtLeast(1f)

            // Primary cinema radial wash directly behind the Hero Carousel
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to ambientColor.copy(alpha = 0.34f),
                        0.22f to ambientColor.copy(alpha = 0.22f),
                        0.45f to ambientColor.copy(alpha = 0.11f),
                        0.68f to secondaryGlow.copy(alpha = 0.045f),
                        0.86f to ambientColor.copy(alpha = 0.012f),
                        1.00f to Color.Transparent
                    ),
                    center = Offset(size.width * 0.50f, size.height * 0.26f),
                    radius = maxDim * 0.85f
                ),
                size = size
            )

            // Secondary subtle off-axis rim glow for depth
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to secondaryGlow.copy(alpha = 0.18f),
                        0.32f to secondaryGlow.copy(alpha = 0.08f),
                        0.68f to ambientColor.copy(alpha = 0.02f),
                        1.00f to Color.Transparent
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.14f),
                    radius = maxDim * 0.62f
                ),
                size = size
            )

            // Bottom seamless OLED black feather so there is never a visible horizontal edge
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.64f to Color.Transparent,
                        0.88f to AppleOledBlack.copy(alpha = 0.75f),
                        1.00f to AppleOledBlack
                    )
                ),
                size = size
            )
        }
    }
}

/**
 * Interactive Horizontal Mood / Genre Filter Rail + "Surprise Me" Fate Pill.
 * Zero extra API calls — filters the already-loaded Home catalog instantly on device.
 */
@Composable
fun MaQiMoodFilterRail(
    selectedMood: MaQiHomeMood,
    onSelectMood: (MaQiHomeMood) -> Unit,
    onSurpriseMeClick: () -> Unit,
    accentColor: Color = LocalThemeColor.current,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val listState = rememberLazyListState()
    val otherMoods = remember { MaQiHomeMood.entries.filter { it != MaQiHomeMood.ALL } }

    // Ensure glowing accent never becomes unreadable on dark glass even for pure white theme
    val effectiveAccent = remember(accentColor) {
        if (accentColor.red > 0.94f && accentColor.green > 0.94f && accentColor.blue > 0.94f) {
            Color(0xFFE50914)
        } else {
            accentColor
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_mood_filter_rail"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. "All" default reset pill
        item(key = "mood_${MaQiHomeMood.ALL.id}") {
            MoodFilterChip(
                mood = MaQiHomeMood.ALL,
                isSelected = selectedMood == MaQiHomeMood.ALL,
                accentColor = effectiveAccent,
                onClick = {
                    triggerHaptic()
                    onSelectMood(MaQiHomeMood.ALL)
                }
            )
        }

        // 2. Signature "Surprise Me" Random Fate Picker Pill
        item(key = "mood_surprise_me") {
            val pillShape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(pillShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                effectiveAccent.copy(alpha = 0.24f),
                                Color(0xFF1A1B24).copy(alpha = 0.92f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                effectiveAccent.copy(alpha = 0.85f),
                                Color.White.copy(alpha = 0.24f)
                            )
                        ),
                        shape = pillShape
                    )
                    .bouncyClickable(pressedScale = 0.92f) {
                        triggerHaptic()
                        onSurpriseMeClick()
                    }
                    .padding(horizontal = 13.dp, vertical = 8.dp)
                    .testTag("home_surprise_me_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Casino,
                    contentDescription = "Surprise Me",
                    tint = PureWhite,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Surprise Me",
                    color = PureWhite,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    letterSpacing = 0.15.sp,
                    maxLines = 1
                )
            }
        }

        // 3. Genre / Mood Filter Pills
        items(
            items = otherMoods,
            key = { "mood_${it.id}" }
        ) { mood ->
            MoodFilterChip(
                mood = mood,
                isSelected = selectedMood == mood,
                accentColor = effectiveAccent,
                onClick = {
                    triggerHaptic()
                    onSelectMood(if (selectedMood == mood) MaQiHomeMood.ALL else mood)
                }
            )
        }
    }
}

@Composable
private fun MoodFilterChip(
    mood: MaQiHomeMood,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(50)

    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            accentColor.copy(alpha = 0.24f)
        } else {
            Color(0xFF13141B).copy(alpha = 0.88f)
        },
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "mood_chip_bg_${mood.id}"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            accentColor.copy(alpha = 0.88f)
        } else {
            AppleHairlineBorder
        },
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "mood_chip_border_${mood.id}"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) PureWhite else MediumContrastText,
        animationSpec = tween(durationMillis = 200),
        label = "mood_chip_content_${mood.id}"
    )

    val selectionScale by animateFloatAsState(
        targetValue = if (isSelected) 1.02f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "mood_chip_scale_${mood.id}"
    )

    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .graphicsLayer {
                scaleX = selectionScale
                scaleY = selectionScale
            }
            .clip(pillShape)
            .background(containerColor)
            .border(width = 1.dp, color = borderColor, shape = pillShape)
            .bouncyClickable(pressedScale = 0.93f) { onClick() }
            .padding(horizontal = 13.dp, vertical = 8.dp)
            .testTag("home_mood_chip_${mood.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = mood.icon,
            contentDescription = null,
            tint = if (isSelected) PureWhite else contentColor.copy(alpha = 0.78f),
            modifier = Modifier.size(14.5.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = mood.label,
            color = contentColor,
            fontSize = 12.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            fontFamily = MazzardFontFamily,
            letterSpacing = 0.15.sp,
            maxLines = 1
        )
    }
}
