package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.Anime
import com.example.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.*
import kotlin.random.Random

// =========================================================================
// 1. REAL RK4 / HARMONIC SPRING PHYSICS ENGINE FOR JELLY NAV BAR
// =========================================================================
class MaQiJellySpring(
    var value: Double,
    private val stiffness: Double = 900.0,
    private val dampingRatio: Double = 0.72
) {
    var velocity = 0.0

    fun isAtRest(target: Double): Boolean =
        abs(value - target) < 0.0005 && abs(velocity) < 0.0005

    fun snapTo(target: Double) {
        value = target
        velocity = 0.0
    }

    fun advance(target: Double, seconds: Double) {
        if (isAtRest(target)) {
            snapTo(target)
            return
        }
        val displacement = value - target
        val frequency = sqrt(stiffness)
        if (dampingRatio >= 1.0) {
            val decay = exp(-frequency * seconds)
            val coefficient = velocity + frequency * displacement
            value = target + (displacement + coefficient * seconds) * decay
            velocity = (velocity - frequency * coefficient * seconds) * decay
        } else {
            val damping = dampingRatio * frequency
            val damped = frequency * sqrt(1.0 - dampingRatio * dampingRatio)
            val decay = exp(-damping * seconds)
            val cosine = cos(damped * seconds)
            val sine = sin(damped * seconds)
            val posCoeff = (velocity + damping * displacement) / damped
            val velCoeff = (damping * velocity + stiffness * displacement) / damped
            value = target + decay * (displacement * cosine + posCoeff * sine)
            velocity = decay * (velocity * cosine - velCoeff * sine)
        }
    }
}

@Stable
class MaQiJellyNavState(initialIndex: Int, private val itemCount: Int = 4) {
    private val posSpring = MaQiJellySpring(initialIndex.toDouble(), stiffness = 750.0, dampingRatio = 0.74)
    private val stretchSpring = MaQiJellySpring(1.0, stiffness = 420.0, dampingRatio = 0.58)
    private var targetIndex = initialIndex.toDouble()

    var position by mutableFloatStateOf(initialIndex.toFloat())
        private set
    var pillScaleX by mutableFloatStateOf(1f)
        private set
    var pillScaleY by mutableFloatStateOf(1f)
        private set
    var isRunning by mutableStateOf(false)
        private set

    fun selectTab(index: Int) {
        val clamped = index.coerceIn(0, (itemCount - 1).coerceAtLeast(0)).toDouble()
        val distance = abs(clamped - posSpring.value)
        if (distance > 0.05) {
            // Give an initial stretch impulse proportional to jump distance
            stretchSpring.velocity = (distance * 3.8).coerceAtMost(9.5)
        }
        targetIndex = clamped
        isRunning = true
    }

    fun stepFrame(deltaSeconds: Double) {
        val dt = deltaSeconds.coerceIn(0.0, 0.05)
        posSpring.advance(targetIndex, dt)
        stretchSpring.advance(1.0, dt)

        val speedFactor = (abs(posSpring.velocity) * 0.045).coerceIn(0.0, 0.42)
        val rawStretch = (stretchSpring.value + speedFactor).toFloat()

        position = posSpring.value.toFloat()
        pillScaleX = rawStretch.coerceIn(0.85f, 1.48f)
        pillScaleY = (1f / sqrt(pillScaleX.coerceAtLeast(0.7f))).coerceIn(0.82f, 1.15f)

        isRunning = !posSpring.isAtRest(targetIndex) || !stretchSpring.isAtRest(1.0)
    }
}

// =========================================================================
// 2. THANOS SNAP / ASH DISINTEGRATION PARTICLE EFFECT
// =========================================================================
private class AshParticle(
    val startX: Float,
    val startY: Float,
    val vx: Float,
    val vy: Float,
    val size: Float,
    val color: Color,
    val delayFraction: Float
)

@Composable
fun MaQiAshDisintegrationBox(
    isDisintegrating: Boolean,
    onDisintegrated: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LocalThemeColor.current,
    durationMillis: Int = 680,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    val currentOnDisintegrated by rememberUpdatedState(onDisintegrated)

    val particles = remember(accentColor) {
        val rnd = Random(System.currentTimeMillis())
        List(95) { i ->
            val nx = rnd.nextFloat()
            val ny = rnd.nextFloat()
            val angle = -PI / 4.0 + (rnd.nextFloat() - 0.5f) * 1.4
            val speed = 80f + rnd.nextFloat() * 190f
            val palette = when (i % 4) {
                0 -> accentColor
                1 -> Color.White.copy(alpha = 0.9f)
                2 -> Color(0xFF9EA4B8)
                else -> Color(0xFF282C3A)
            }
            AshParticle(
                startX = nx,
                startY = ny,
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed - 40f).toFloat(),
                size = 2.5f + rnd.nextFloat() * 4.5f,
                color = palette,
                delayFraction = (nx * 0.35f + rnd.nextFloat() * 0.15f).coerceIn(0f, 0.48f)
            )
        }
    }

    LaunchedEffect(isDisintegrating) {
        if (isDisintegrating) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing)
            )
            currentOnDisintegrated()
        }
    }

    val p = progress.value
    Box(
        modifier = modifier
            .graphicsLayer {
                if (isDisintegrating) {
                    val contentFade = (1f - (p * 1.85f)).coerceIn(0f, 1f)
                    alpha = if (p < 0.99f) 1f else 0f
                    scaleX = 1f - p * 0.08f
                    scaleY = 1f - p * 0.08f
                }
            }
            .drawWithContent {
                if (!isDisintegrating || p <= 0f) {
                    drawContent()
                } else {
                    val contentAlpha = (1f - (p * 2.1f)).coerceIn(0f, 1f)
                    if (contentAlpha > 0.02f) {
                        drawContent()
                    }
                    // Draw ash swarm particles drifting away
                    particles.forEach { pt ->
                        val localP = ((p - pt.delayFraction) / (1f - pt.delayFraction)).coerceIn(0f, 1f)
                        if (localP > 0f && localP < 1f) {
                            val curX = pt.startX * size.width + pt.vx * localP
                            val curY = pt.startY * size.height + pt.vy * localP
                            val alpha = (1f - localP).pow(1.4f)
                            drawCircle(
                                color = pt.color.copy(alpha = alpha),
                                radius = pt.size * (1f - localP * 0.4f),
                                center = Offset(curX, curY)
                            )
                        }
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                if (isDisintegrating) {
                    alpha = (1f - p * 2.1f).coerceIn(0f, 1f)
                }
            }
        ) {
            content()
        }
    }
}

// =========================================================================
// 3. ELASTIC HERO STRETCH OVERSCROLL
// =========================================================================
@Stable
class MaQiHeroStretchState(
    private val scope: CoroutineScope,
    private val maxStretchPx: Float,
    private val isAtTop: () -> Boolean
) {
    private val anim = Animatable(0f)
    private var settleJob: Job? = null

    val stretchPx: Float get() = anim.value
    val scaleFactor: Float get() = 1f + (stretchPx / (maxStretchPx * 2.2f)).coerceIn(0f, 0.28f)

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val current = anim.value
            if (available.y < 0f && current > 0f) {
                val consumed = available.y.coerceAtLeast(-current)
                snap(current + consumed)
                return Offset(0f, consumed)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (available.y <= 0f || !isAtTop()) return Offset.Zero
            if (source == NestedScrollSource.UserInput) {
                val current = anim.value
                val resistance = 0.48f * (1f - (current / maxStretchPx).coerceIn(0f, 1f))
                snap((current + available.y * resistance).coerceAtMost(maxStretchPx))
                return Offset(0f, available.y * 0.35f)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (anim.value > 0f) {
                settle()
            }
            return Velocity.Zero
        }
    }

    private fun snap(target: Float) {
        settleJob?.cancel()
        scope.launch {
            anim.snapTo(target.coerceAtLeast(0f))
        }
    }

    private fun settle() {
        settleJob?.cancel()
        settleJob = scope.launch {
            anim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }
}

@Composable
fun rememberMaQiHeroStretchState(
    isAtTop: () -> Boolean,
    maxStretch: Dp = 160.dp
): MaQiHeroStretchState {
    val scope = rememberCoroutineScope()
    val maxPx = with(LocalDensity.current) { maxStretch.toPx() }
    return remember(maxPx) {
        MaQiHeroStretchState(scope, maxPx, isAtTop)
    }
}

// =========================================================================
// 4. ARTWORK BACKDROP 3-PASS BOX BLUR ENGINE
// =========================================================================
private val maqiBackdropCache = linkedMapOf<String, ImageBitmap>()

private val maqiBackdropScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.34f),
    0.55f to Color.Black.copy(alpha = 0.48f),
    1f to Color.Black.copy(alpha = 0.64f)
)

internal fun blurBackdropPixels(pixels: IntArray, width: Int, height: Int) {
    if (width <= 0 || height <= 0 || pixels.size != width * height) return
    val scratch = IntArray(pixels.size)
    val radius = (minOf(width, height) / 12).coerceAtLeast(2)
    repeat(3) {
        blurBackdropPass(pixels, scratch, width, height, radius, horizontal = true)
        blurBackdropPass(scratch, pixels, width, height, radius, horizontal = false)
    }
}

private fun blurBackdropPass(
    source: IntArray,
    target: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
) {
    val length = if (horizontal) width else height
    val lines = if (horizontal) height else width
    val stride = if (horizontal) 1 else width
    val count = radius * 2 + 1

    repeat(lines) { line ->
        val start = if (horizontal) line * width else line
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val pixel = source[start + offset.coerceIn(0, length - 1) * stride]
            alpha += pixel ushr 24
            red += (pixel ushr 16) and 255
            green += (pixel ushr 8) and 255
            blue += pixel and 255
        }
        repeat(length) { position ->
            target[start + position * stride] = ((alpha / count) shl 24) or
                ((red / count) shl 16) or ((green / count) shl 8) or (blue / count)
            val leaving = source[start + (position - radius).coerceAtLeast(0) * stride]
            val entering = source[start + (position + radius + 1).coerceAtMost(length - 1) * stride]
            alpha += (entering ushr 24) - (leaving ushr 24)
            red += ((entering ushr 16) and 255) - ((leaving ushr 16) and 255)
            green += ((entering ushr 8) and 255) - ((leaving ushr 8) and 255)
            blue += (entering and 255) - (leaving and 255)
        }
    }
}

@Composable
fun rememberMaQiArtworkBackdrop(
    imageUrl: String?,
    enabled: Boolean = AppThemeConfig.blurTransparencyState.value
): ImageBitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var image by remember(imageUrl) { mutableStateOf(maqiBackdropCache[imageUrl]) }

    LaunchedEffect(imageUrl, enabled, context) {
        if (!enabled || imageUrl.isNullOrBlank() || image != null) return@LaunchedEffect
        val blurred = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val request = coil.request.ImageRequest.Builder(context)
                    .data(imageUrl)
                    .size(128)
                    .allowHardware(false)
                    .build()
                val drawable = coil.Coil.imageLoader(context).execute(request).drawable
                    ?: return@runCatching null
                val rawBitmap = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    ?: return@runCatching null
                val mutable = rawBitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
                val pixels = IntArray(mutable.width * mutable.height)
                mutable.getPixels(pixels, 0, mutable.width, 0, 0, mutable.width, mutable.height)
                blurBackdropPixels(pixels, mutable.width, mutable.height)
                mutable.setPixels(pixels, 0, mutable.width, 0, 0, mutable.width, mutable.height)
                mutable.asImageBitmap()
            }.getOrNull()
        } ?: return@LaunchedEffect
        maqiBackdropCache[imageUrl] = blurred
        if (maqiBackdropCache.size > 8) {
            maqiBackdropCache.remove(maqiBackdropCache.keys.first())
        }
        image = blurred
    }
    return if (enabled) image else null
}

// =========================================================================
// 5. LONG-PRESS 3D POSTER PEEK & QUICK ACTION OVERLAY (ROOT-LEVEL HOST)
// Blurs the ENTIRE screen (top bar + shelves + bottom nav bar) seamlessly
// edge-to-edge without any Dialog window inset seams.
// =========================================================================
val LocalPosterPeekCallback = staticCompositionLocalOf<((Anime) -> Unit)?> { null }

data class MaQiPosterPeekRequest(
    val ownerId: Any = Any(),
    val anime: Anime,
    val isAnimeSection: Boolean,
    val onDismiss: () -> Unit,
    val onPlayNow: (Anime) -> Unit,
    val onOpenDetails: (Anime) -> Unit,
    val onAddToWatchlist: ((Anime) -> Unit)? = null,
    val onShuffleAgain: (() -> Unit)? = null
)

object MaQiPosterPeekController {
    var activeRequest by mutableStateOf<MaQiPosterPeekRequest?>(null)
}

/**
 * Registers the active poster peek request into [MaQiPosterPeekController]
 * so [MaQiPosterPeekHost] at the root of MainActivity blurs the entire screen
 * (including the top search header and bottom navigation bar) edge-to-edge.
 */
@Composable
fun MaQiPosterPeekDialog(
    anime: Anime?,
    isAnimeSection: Boolean,
    onDismiss: () -> Unit,
    onPlayNow: (Anime) -> Unit,
    onOpenDetails: (Anime) -> Unit,
    onAddToWatchlist: ((Anime) -> Unit)? = null,
    onShuffleAgain: (() -> Unit)? = null
) {
    val ownerId = remember { Any() }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnPlayNow by rememberUpdatedState(onPlayNow)
    val currentOnOpenDetails by rememberUpdatedState(onOpenDetails)
    val currentOnAddToWatchlist by rememberUpdatedState(onAddToWatchlist)
    val currentOnShuffleAgain by rememberUpdatedState(onShuffleAgain)

    LaunchedEffect(anime, isAnimeSection) {
        if (anime != null) {
            MaQiPosterPeekController.activeRequest = MaQiPosterPeekRequest(
                ownerId = ownerId,
                anime = anime,
                isAnimeSection = isAnimeSection,
                onDismiss = { currentOnDismiss() },
                onPlayNow = { currentOnPlayNow(it) },
                onOpenDetails = { currentOnOpenDetails(it) },
                onAddToWatchlist = currentOnAddToWatchlist,
                onShuffleAgain = currentOnShuffleAgain
            )
        } else if (MaQiPosterPeekController.activeRequest?.ownerId === ownerId) {
            MaQiPosterPeekController.activeRequest = null
        }
    }

    DisposableEffect(ownerId) {
        onDispose {
            if (MaQiPosterPeekController.activeRequest?.ownerId === ownerId) {
                MaQiPosterPeekController.activeRequest = null
            }
        }
    }
}

@Composable
fun MaQiPosterPeekHost(
    modifier: Modifier = Modifier
) {
    val request = MaQiPosterPeekController.activeRequest ?: return
    val anime = request.anime
    val isAnimeSection = request.isAnimeSection
    val onDismiss = {
        MaQiPosterPeekController.activeRequest = null
        request.onDismiss()
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val triggerHaptic = rememberHapticFeedback()
    val isBlurEnabled = AppThemeConfig.blurTransparencyState.value

    val database = remember(context) { com.example.data.local.AnimeDatabase.getDatabase(context) }
    val watchedPrefs = remember(context) {
        context.getSharedPreferences("maqi_watched_items", android.content.Context.MODE_PRIVATE)
    }

    var isInLibrary by remember(anime.id) { mutableStateOf(false) }
    var isWatched by remember(anime.id) {
        mutableStateOf(watchedPrefs.getBoolean("watched_${anime.id}", false))
    }
    var isDisintegrating by remember(anime.id) { mutableStateOf(false) }

    LaunchedEffect(anime.id) {
        val existing = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            database.animeDao().getAnimeById(anime.id)
        }
        isInLibrary = existing != null
    }

    var appeared by remember(anime.id) { mutableStateOf(false) }
    LaunchedEffect(anime.id) { appeared = true }

    val progress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 340f
        ),
        label = "poster_zoom_progress"
    )

    val scale = 0.86f + (0.14f * progress)
    val contentAlpha = ((progress - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val posterUrl = anime.coverImage.displayImage.ifBlank { anime.bannerImage ?: "" }
    val yearText = anime.seasonYear?.takeIf { it > 0 }?.toString()

    // 3-Pass Box Blurred Artwork Backdrop
    val blurredArtworkBitmap = rememberMaQiArtworkBackdrop(
        imageUrl = posterUrl,
        enabled = isBlurEnabled
    )

    androidx.activity.compose.BackHandler(enabled = true) {
        if (!isDisintegrating) onDismiss()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(isDisintegrating) {
                detectTapGestures(onTap = {
                    if (!isDisintegrating) onDismiss()
                })
            },
        contentAlignment = Alignment.Center
    ) {
        // Layer 1: Full-screen edge-to-edge Nuvio ArtworkBackdrop + smooth multi-stop dark scrim
        val artworkAlpha by animateFloatAsState(
            targetValue = if (isBlurEnabled && blurredArtworkBitmap != null) 0.42f else 0f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            label = "poster_peek_artwork_alpha"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress }
        ) {
            if (blurredArtworkBitmap != null && artworkAlpha > 0.01f) {
                androidx.compose.foundation.Image(
                    bitmap = blurredArtworkBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = artworkAlpha }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (isBlurEnabled) {
                            Color.Black.copy(alpha = 0.54f)
                        } else {
                            Color.Black.copy(alpha = 0.88f)
                        }
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.48f),
                            0.22f to Color.Black.copy(alpha = 0.30f),
                            0.55f to Color.Black.copy(alpha = 0.44f),
                            0.85f to Color.Black.copy(alpha = 0.62f),
                            1.0f to Color.Black.copy(alpha = 0.76f)
                        )
                    )
            )
        }

        // Layer 2: Centered 2:3 Poster + Title + Year + 280.dp Action Menu
        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = progress
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { /* consume inside content */ })
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MaQiAshDisintegrationBox(
                isDisintegrating = isDisintegrating,
                onDisintegrated = {
                    onDismiss()
                }
            ) {
                Box(
                    modifier = Modifier
                        .width(215.dp)
                        .height(322.dp)
                        .shadow(
                            elevation = 24.dp,
                            shape = RoundedCornerShape(18.dp),
                            ambientColor = Color.Black,
                            spotColor = Color.Black
                        )
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF14161E))
                        .maqiCardDepth(shape = RoundedCornerShape(18.dp))
                        .clickable(enabled = !isDisintegrating) {
                            triggerHaptic()
                            val openDetails = request.onOpenDetails
                            onDismiss()
                            openDetails(anime)
                        }
                ) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = anime.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (isWatched) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(24.dp)
                                .background(Color.Black.copy(alpha = 0.72f), CircleShape)
                                .border(1.dp, Color(0xFF4CAF50).copy(alpha = 0.85f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Watched",
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = contentAlpha
                        translationY = (1f - contentAlpha) * 20f
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = anime.displayTitle,
                    color = PureWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!yearText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = yearText,
                        color = Color(0xFF8E8E93),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = MazzardFontFamily
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier
                        .width(280.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1C1C1E))
                ) {
                    val libraryLabel = if (isInLibrary) "Remove from library" else "Add to library"
                    val libraryColor = if (isInLibrary) Color(0xFFFF6B6B) else PureWhite
                    val libraryIcon = if (isInLibrary) {
                        Icons.Outlined.Delete
                    } else {
                        Icons.Outlined.BookmarkBorder
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isDisintegrating) {
                                triggerHaptic()
                                if (isInLibrary) {
                                    isDisintegrating = true
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        database.animeDao().deleteById(anime.id)
                                        com.example.data.FirestoreUserDataSyncManager.onDeleteWatchlist(anime.id)
                                    }
                                } else {
                                    val customAdd = request.onAddToWatchlist
                                    if (customAdd != null) {
                                        customAdd(anime)
                                    } else {
                                        val isMb = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(anime.id)
                                        val mbResolved = if (isMb) com.example.data.moviebox.MovieBoxCatalogBridge.resolve(anime.id) else null
                                        val resolvedWatchlistType = when {
                                            isAnimeSection -> "anime"
                                            anime.status.equals("movie", ignoreCase = true) ||
                                                anime.type.equals("movie", ignoreCase = true) -> "movie"
                                            mbResolved != null -> if (mbResolved.isSeries) "tv" else "movie"
                                            !isMb && anime.id >= 10_000_000 -> "movie"
                                            else -> "tv"
                                        }
                                        val entity = com.example.data.local.AnimeEntity(
                                            id = anime.id,
                                            title = anime.displayTitle,
                                            coverImage = anime.coverImage.displayImage,
                                            bannerImage = anime.bannerImage,
                                            type = resolvedWatchlistType,
                                            status = "PLAN_TO_WATCH",
                                            episodeProgress = 0,
                                            totalEpisodes = anime.episodes,
                                            score = (anime.averageScore ?: 0) / 10.0
                                        )
                                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            database.animeDao().addToWatchlist(entity)
                                            com.example.data.FirestoreUserDataSyncManager.onSaveWatchlist(entity)
                                        }
                                        com.example.data.analytics.DeviceTelemetryManager.onGuestWatchlistAdded(
                                            context,
                                            anime.displayTitle
                                        )
                                    }
                                    isInLibrary = true
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 15.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = libraryLabel,
                            color = libraryColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = MazzardFontFamily
                        )
                        Icon(
                            imageVector = libraryIcon,
                            contentDescription = libraryLabel,
                            tint = libraryColor,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.08f),
                        thickness = 0.5.dp
                    )

                    val watchedLabel = if (isWatched) "Mark as unwatched" else "Mark as watched"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isDisintegrating) {
                                triggerHaptic()
                                val nextWatched = !isWatched
                                isWatched = nextWatched
                                watchedPrefs.edit().putBoolean("watched_${anime.id}", nextWatched).apply()
                                onDismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 15.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = watchedLabel,
                            color = PureWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = MazzardFontFamily
                        )
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = watchedLabel,
                            tint = PureWhite,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    if (isAnimeSection && request.onShuffleAgain != null) {
                        val themeColor = LocalThemeColor.current
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.08f),
                            thickness = 0.5.dp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isDisintegrating) {
                                    triggerHaptic()
                                    request.onShuffleAgain.invoke()
                                }
                                .padding(horizontal = 20.dp, vertical = 15.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Surprise me again",
                                color = themeColor,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                            Icon(
                                imageVector = Icons.Filled.Casino,
                                contentDescription = "Surprise me again",
                                tint = themeColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 6. ANIMATED AURORA MESH GRADIENT BACKGROUND (PROFILE & MODALS)
// Uses multi-stop silk radial falloff + vertical feathering so Aurora orbs
// blend into OLED black without banding or harsh boundary lines.
// =========================================================================
@Composable
fun MaQiProfileMeshBackground(
    primaryColor: Color = LocalThemeColor.current,
    modifier: Modifier = Modifier
) {
    val isEnabled = AppThemeConfig.auroraMeshState.value
    val meshAlpha by animateFloatAsState(
        targetValue = if (isEnabled) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "aurora_mesh_alpha"
    )
    if (meshAlpha <= 0.005f) return

    val infiniteTransition = rememberInfiniteTransition(label = "maqi_mesh_bg")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mesh_phase"
    )

    val secondaryColor = remember(primaryColor) {
        Color(
            red = (primaryColor.red * 0.62f + 0.22f).coerceIn(0f, 1f),
            green = (primaryColor.green * 0.42f + 0.08f).coerceIn(0f, 1f),
            blue = (primaryColor.blue * 0.72f + 0.26f).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    val tertiaryColor = remember(primaryColor) {
        Color(
            red = (primaryColor.red * 0.45f + 0.08f).coerceIn(0f, 1f),
            green = (primaryColor.green * 0.55f + 0.16f).coerceIn(0f, 1f),
            blue = (primaryColor.blue * 0.80f + 0.18f).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = meshAlpha }
    ) {
        val maxDim = max(size.width, size.height).coerceAtLeast(1f)
        val dx1 = (cos(phase.toDouble()) * size.width * 0.11).toFloat()
        val dy1 = (sin(phase.toDouble()) * size.height * 0.07).toFloat()
        val dx2 = (sin(phase.toDouble() * 0.8) * size.width * 0.09).toFloat()
        val dy2 = (cos(phase.toDouble() * 0.8) * size.height * 0.06).toFloat()

        // 0. Ultra-soft top-to-bottom base ambient wash so there is zero seam between header, tabs, and body
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to primaryColor.copy(alpha = 0.20f),
                    0.14f to primaryColor.copy(alpha = 0.14f),
                    0.30f to secondaryColor.copy(alpha = 0.085f),
                    0.48f to tertiaryColor.copy(alpha = 0.042f),
                    0.68f to primaryColor.copy(alpha = 0.016f),
                    0.85f to Color.Black.copy(alpha = 0.0f),
                    1.00f to Color.Transparent
                )
            ),
            size = size
        )

        // 1. Top-Left Primary Aurora Silk Orb (8-stop cubic falloff to eliminate banding)
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to primaryColor.copy(alpha = 0.22f),
                    0.18f to primaryColor.copy(alpha = 0.16f),
                    0.36f to primaryColor.copy(alpha = 0.10f),
                    0.54f to primaryColor.copy(alpha = 0.055f),
                    0.72f to primaryColor.copy(alpha = 0.022f),
                    0.88f to primaryColor.copy(alpha = 0.006f),
                    1.00f to Color.Transparent
                ),
                center = Offset(size.width * 0.18f + dx1, size.height * 0.10f + dy1),
                radius = maxDim * 0.78f
            ),
            size = size
        )

        // 2. Top-Right Secondary Aurora Silk Orb
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to secondaryColor.copy(alpha = 0.18f),
                    0.22f to secondaryColor.copy(alpha = 0.12f),
                    0.45f to secondaryColor.copy(alpha = 0.065f),
                    0.68f to secondaryColor.copy(alpha = 0.026f),
                    0.86f to secondaryColor.copy(alpha = 0.007f),
                    1.00f to Color.Transparent
                ),
                center = Offset(size.width * 0.84f - dx1, size.height * 0.18f - dy1),
                radius = maxDim * 0.72f
            ),
            size = size
        )

        // 3. Soft Center-Middle Ambient Bridge Orb (blends header -> TabRow -> content seamlessly)
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to primaryColor.copy(alpha = 0.12f),
                    0.30f to tertiaryColor.copy(alpha = 0.07f),
                    0.60f to secondaryColor.copy(alpha = 0.028f),
                    0.84f to primaryColor.copy(alpha = 0.007f),
                    1.00f to Color.Transparent
                ),
                center = Offset(size.width * 0.50f + dx2, size.height * 0.34f + dy2),
                radius = maxDim * 0.68f
            ),
            size = size
        )
    }
}

