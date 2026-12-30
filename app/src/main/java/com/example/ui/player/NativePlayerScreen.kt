package com.example.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.extractor.ExtractResult
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Format milliseconds into MM:SS or HH:MM:SS format.
 */
private fun formatMillis(millis: Long): String {
    if (millis <= 0) return "00:00"
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun formatMaQiRuntime(positionMs: Long, durationMs: Long, showRemainingTime: Boolean): String =
    if (showRemainingTime) {
        val remainingMs = (durationMs.coerceAtLeast(0L) - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        "−${formatMillis(remainingMs)}"
    } else {
        "${formatMillis(positionMs)} / ${formatMillis(durationMs)}"
    }

data class PlayerEpisodeItem(
    val episodeNumber: Int,
    val title: String = "Episode : $episodeNumber",
    val subtitle: String = "Episode #1.$episodeNumber",
    val thumbnailUrl: String? = null
)

private data class VideoQualityOption(
    val label: String,
    val height: Int = 0,
    val bitrate: Int = 0
)

private data class MediaTrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean
)

private enum class SettingsSubPage {
    SERVERS, QUALITY, SPEED, AUDIO, SUBTITLES, MAIN, SUBTITLE_STYLE, STREAM_SOURCE
}

private val MaQiLoadingEasing = CubicBezierEasing(0.333f, 0f, 0.667f, 1f)

/**
 * MaQi Loading Indicator for Media Player.
 */
@Composable
fun MaQiLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    size: Dp = 42.dp
) {
    val themeColor = LocalThemeColor.current
    val brush = if (color == Color.Unspecified) {
        Brush.linearGradient(listOf(themeColor, PureWhite, themeColor))
    } else {
        SolidColor(color)
    }
    val infiniteTransition = rememberInfiniteTransition(label = "maqi_loading_indicator")
    val frame by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2000, easing = LinearEasing)),
        label = "maqi_loading_frame"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val scale = this.size.minDimension * 0.75f / 350f
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val radius = 150f * scale
                    val topLeft = center - Offset(radius, radius)
                    val arcSize = Size(radius * 2f, radius * 2f)
                    val stroke = Stroke(width = 50f * scale, cap = StrokeCap.Round)
                    onDrawBehind {
                        val currentFrame = frame.coerceIn(0f, 60f)
                        val start = lerp(0f, 99f, MaQiLoadingEasing.transform(((currentFrame - 10f) / 50f).coerceIn(0f, 1f)))
                        val end = lerp(1f, 100f, MaQiLoadingEasing.transform((currentFrame / 50f).coerceIn(0f, 1f)))
                        drawArc(
                            brush = brush,
                            startAngle = -90f + currentFrame / 60f * 363f + start * 3.6f,
                            sweepAngle = (end - start) * 3.6f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke
                        )
                    }
                }
        )
    }
}

/**
 * MaQi Player Opening Overlay:
 * - Clean full-bleed backdrop artwork with 4-stop vertical dark gradient (`0.3f -> 0.6f -> 0.8f -> 0.9f`)
 * - Minimal Close button at Top-End
 * - Centered Movie/Show Logo (or Title) with gentle 1.0f -> 1.04f breathing pulse + MaQiLoadingIndicator + Crossfade message
 */
@Composable
fun MaQiPlayerOpeningOverlay(
    title: String,
    subtitle: String,
    providerName: String = "Auto",
    statusText: String = "",
    backdropUrl: String? = null,
    logoUrl: String? = null,
    isFullscreen: Boolean = false,
    stepIndex: Int = 1,
    totalSteps: Int = 3,
    latencyBadge: String? = null,
    isFallbackSwitching: Boolean = false,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
    bottomServerSwitcher: (@Composable () -> Unit)? = null
) {
    val pulse = rememberInfiniteTransition(label = "openingOverlayContentPulse")
    val contentScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "openingOverlayContentScale"
    )
    var logoLoadError by remember(logoUrl) { mutableStateOf(false) }
    val validLogoUrl = logoUrl?.takeIf { it.isNotBlank() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val logoWidth = minOf(300.dp, maxWidth - 48.dp)
        val logoHeight = minOf(150.dp, maxHeight * 0.36f)
        val titleFontSize = if (maxWidth < 600.dp) 26.sp else 36.sp

        if (!backdropUrl.isNullOrBlank()) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.35f),
                                0.35f to Color.Black.copy(alpha = 0.62f),
                                0.7f to Color.Black.copy(alpha = 0.82f),
                                1f to Color.Black.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
        }

        // Top-End Close Button (NuvioBackButton style)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 16.dp, end = 20.dp)
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(onClick = onCloseClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Close Player",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }

        // Centered Logo / Title + NuvioLoadingIndicator + Subtle Crossfade Message
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (validLogoUrl != null && !logoLoadError) {
                AsyncImage(
                    model = validLogoUrl,
                    contentDescription = title,
                    modifier = Modifier
                        .width(logoWidth)
                        .height(logoHeight)
                        .graphicsLayer {
                            scaleX = contentScale
                            scaleY = contentScale
                        },
                    contentScale = ContentScale.Fit,
                    onError = { logoLoadError = true }
                )
            } else if (title.isNotBlank()) {
                Text(
                    text = title,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    fontSize = titleFontSize,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier.graphicsLayer {
                        scaleX = contentScale
                        scaleY = contentScale
                    }
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            MaQiLoadingIndicator(size = 44.dp)

            Spacer(modifier = Modifier.height(12.dp))

            Crossfade(
                targetState = subtitle.takeIf { it.isNotBlank() } ?: statusText.takeIf { it.isNotBlank() },
                animationSpec = tween(260),
                label = "openingLoadingMessage"
            ) { msg ->
                if (!msg.isNullOrBlank()) {
                    Text(
                        text = msg,
                        color = Color.White.copy(alpha = 0.68f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }

        if (bottomServerSwitcher != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            ) {
                bottomServerSwitcher()
            }
        }
    }
}

/**
 * MaQi Native Video Player Screen (Original Clean Design for Anime Section):
 * - Top Bar:
 *     - Clean back arrow (<)
 *     - Title + Subtitle ("Season 1 • Episode 1")
 *     - [CC] rounded rectangle badge + Tune settings icon
 * - Center Controls:
 *     - Skip Previous (|◀), Large Play/Pause (▶ / ⏸), Skip Next (▶|)
 * - Bottom Bar:
 *     - [ 0:00 ] -------[ | ]------- [ 44:39 ]  [ ◰ ]  [ ⛶ ]
 */
@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NativePlayerScreen(
    result: ExtractResult,
    title: String = "Video Player",
    subtitle: String = "",
    seasonTitle: String = "Season 1",
    currentEpisodeNumber: Int = 1,
    isMovie: Boolean = false,
    episodes: List<PlayerEpisodeItem> = emptyList(),
    defaultThumbnailUrl: String? = null,
    initialProgressSeconds: Int = 0,
    onProgressUpdate: ((currentSeconds: Int, durationSeconds: Int) -> Unit)? = null,
    onSelectEpisode: ((Int) -> Unit)? = null,
    onPreviousEpisode: (() -> Unit)? = null,
    onNextEpisode: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    externalServers: List<String> = emptyList(),
    selectedExternalServer: String = "",
    onSelectExternalServer: ((String) -> Unit)? = null,
    audioDubs: List<com.example.data.moviebox.MovieBoxDubVariant> = emptyList(),
    selectedAudioDubSubjectId: String = "",
    onSelectAudioDub: ((com.example.data.moviebox.MovieBoxDubVariant) -> Unit)? = null,
    onBackClick: () -> Unit,
    onError: (String) -> Unit = {},
    onDownloadClick: (() -> Unit)? = null,
    onRefreshStream: (suspend () -> ExtractResult?)? = null,
    onLoadBackup1080p: (suspend () -> ExtractResult?)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val themeColor = LocalThemeColor.current

    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    // Keep screen awake while playing
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var selectedStreamLinkId by remember(result.url) {
        mutableStateOf(result.streamLinks.firstOrNull { it.url == result.url }?.id ?: result.streamLinks.firstOrNull()?.id)
    }
    val failedStreamLinkIds = remember(result.url) { androidx.compose.runtime.mutableStateListOf<String>() }
    var hasAppliedInitialSeek by remember(result.url) { mutableStateOf(false) }

    val playerScope = rememberCoroutineScope()
    var activeStreamUrl by remember(result.url) { mutableStateOf(result.url) }
    var activeStreamHeaders by remember(result.url) { mutableStateOf(result.headers) }
    var activeStreamLinks by remember(result.url) { mutableStateOf(result.streamLinks) }
    var activeSubtitleTracks by remember(result.url) { mutableStateOf(result.subtitleTracks) }
    var pausedAtMs by remember(result.url) { mutableLongStateOf(0L) }
    var refreshAttemptCount by remember(result.url) { mutableIntStateOf(0) }
    var lastRefreshTimeMs by remember(result.url) { mutableLongStateOf(0L) }
    var isRefreshingStream by remember(result.url) { mutableStateOf(false) }
    var isLoadingBackup1080p by remember(result.url) { mutableStateOf(false) }
    var backup1080pUnavailable by remember(result.url) { mutableStateOf(false) }
    val currentRefreshCallback by rememberUpdatedState(onRefreshStream)
    val currentBackup1080pCallback by rememberUpdatedState(onLoadBackup1080p)

    // HTTP DataSource Factory (fast 6s connect / 8s read timeout for rapid stream failover)
    val httpDataSourceFactory = remember(result.url) {
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(6000)
            .setReadTimeoutMs(8000)
            .setDefaultRequestProperties(result.headers)
    }

    val offlineDashMeta = remember(result.url) {
        if (result.url.startsWith("file://", ignoreCase = true) &&
            result.url.endsWith(com.example.data.downloader.OfflineDashHelper.MARKER_FILE_NAME, ignoreCase = true)
        ) {
            val path = Uri.parse(result.url).path
            if (!path.isNullOrBlank()) com.example.data.downloader.OfflineDashHelper.readDashMeta(path) else null
        } else null
    }

    val offlineDashFactoryPair = remember(offlineDashMeta?.cacheDirPath) {
        offlineDashMeta?.let {
            com.example.data.downloader.OfflineDashHelper.createOfflineMediaSourceFactory(context, it.cacheDirPath)
        }
    }

    DisposableEffect(offlineDashMeta?.cacheDirPath) {
        val cachePath = offlineDashMeta?.cacheDirPath
        onDispose {
            if (!cachePath.isNullOrBlank()) {
                com.example.data.downloader.OfflineDashHelper.releaseCache(cachePath)
            }
        }
    }

    val mediaSourceFactory = remember(httpDataSourceFactory, offlineDashFactoryPair) {
        if (offlineDashFactoryPair != null) {
            offlineDashFactoryPair.first
        } else {
            val cachedHttpDataSourceFactory = MaQiVideoCache.buildDataSourceFactory(context, httpDataSourceFactory)
            val universalDataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, cachedHttpDataSourceFactory)
            DefaultMediaSourceFactory(context)
                .setDataSourceFactory(universalDataSourceFactory)
        }
    }

    val onThemeColor = LocalOnThemeColor.current
    var hasAutoSelectedHindi by remember(result.url) { mutableStateOf(false) }

    val trackSelector = remember {
        DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredAudioLanguages("hi", "hin", "hindi", "in", "ja", "jpn", "en", "eng")
            )
        }
    }

    fun buildConfiguredMediaItem(
        streamUrl: String,
        subTracks: List<com.example.data.extractor.ExtractedSubtitleTrack>,
        streamType: String? = null
    ): MediaItem {
        val isOfflineDash = offlineDashMeta != null &&
            streamUrl.endsWith(com.example.data.downloader.OfflineDashHelper.MARKER_FILE_NAME, ignoreCase = true)
        val effectiveUri = if (isOfflineDash) offlineDashMeta!!.manifestUrl else streamUrl
        val builder = MediaItem.Builder().setUri(effectiveUri)
        val lowerStream = effectiveUri.lowercase()
        val lowerType = streamType?.lowercase().orEmpty()
        when {
            isOfflineDash -> {
                builder.setMimeType(MimeTypes.APPLICATION_MPD)
                if (offlineDashMeta!!.streamKeys.isNotEmpty()) {
                    builder.setStreamKeys(offlineDashMeta.streamKeys)
                }
            }
            lowerType == "dash" || lowerStream.contains(".mpd") -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
            lowerType == "hls" || lowerStream.contains(".m3u8") -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        if (subTracks.isNotEmpty()) {
            val configs = subTracks.mapIndexed { idx, sub ->
                val lowerUrl = sub.url.lowercase()
                val mimeType = when {
                    lowerUrl.contains(".srt") -> MimeTypes.APPLICATION_SUBRIP
                    lowerUrl.contains(".ass") || lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
                    else -> MimeTypes.TEXT_VTT
                }
                val flags = if (sub.isDefault || idx == 0) C.SELECTION_FLAG_DEFAULT else 0
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(mimeType)
                    .setLanguage(sub.lang)
                    .setLabel(sub.lang)
                    .setSelectionFlags(flags)
                    .build()
            }
            builder.setSubtitleConfigurations(configs)
        }
        return builder.build()
    }

    // Integrated Audio Boost state driven directly by the player's vertical volume slider (100%..200%)
    val audioPrefs = remember(context) {
        context.getSharedPreferences(MaQiAudioPrefs.PREFS_NAME, Context.MODE_PRIVATE)
    }
    var audioBoostPercent by remember {
        val savedPct = if (audioPrefs.contains(MaQiAudioPrefs.KEY_AUDIO_BOOST_PERCENT)) {
            audioPrefs.getInt(MaQiAudioPrefs.KEY_AUDIO_BOOST_PERCENT, MaQiAudioPrefs.NORMAL_MAX_PERCENT)
        } else {
            // Migrate any previous boost safely into 100..200% and clear removed Night Mode setting
            val legacyDb = audioPrefs.getInt(MaQiAudioPrefs.KEY_AUDIO_BOOST_DB, 0)
            audioPrefs.edit().remove(MaQiAudioPrefs.KEY_NIGHT_MODE).remove(MaQiAudioPrefs.KEY_AUDIO_BOOST_DB).apply()
            (100 + (legacyDb.coerceIn(0, 6) * 100 / 6))
        }
        mutableIntStateOf(
            savedPct.coerceIn(MaQiAudioPrefs.NORMAL_MAX_PERCENT, MaQiAudioPrefs.MAX_VOLUME_PERCENT)
        )
    }
    val audioBoostRef = remember { java.util.concurrent.atomic.AtomicInteger(audioBoostPercent) }
    audioBoostRef.set(audioBoostPercent)

    val audioEnhanceProcessor = remember {
        MaQiAudioEnhanceProcessor(
            boostPercentProvider = { audioBoostRef.get() }
        )
    }

    // ExoPlayer instance with Instant-Start Buffer (800ms), Audio Boost/Night Mode DSP, Audio Focus + Sidecar Subtitles
    val exoPlayer = remember(result.url) {
        val instantLoadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 12_000,
                /* maxBufferMs = */ 45_000,
                /* bufferForPlaybackMs = */ 800,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = object : androidx.media3.exoplayer.DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                ctx: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                return androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(ctx)
                    .setAudioProcessors(arrayOf(audioEnhanceProcessor))
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }

        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(instantLoadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build()
                setAudioAttributes(audioAttributes, true)
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setPreferredAudioLanguages("hi", "hin", "hindi", "in", "ja", "jpn", "en", "eng")
                    .build()
                playWhenReady = true
                val initialStreamType = result.streamLinks.firstOrNull { it.url == result.url }?.type
                setMediaItem(buildConfiguredMediaItem(result.url, result.subtitleTracks, initialStreamType))
                prepare()
            }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedPositionMs by remember { mutableLongStateOf(0L) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPositionMs by remember { mutableFloatStateOf(0f) }
    var showControls by remember { mutableStateOf(true) }

    // Speed, Lock & Aspect Ratio
    var selectedSpeed by remember { mutableFloatStateOf(1.0f) }
    var isLongPress2x by remember { mutableStateOf(false) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    // Bottom Sheets
    var showSettingsSheet by remember { mutableStateOf(false) }
    var settingsSubPage by remember { mutableStateOf(SettingsSubPage.QUALITY) }
    var showEpisodesDrawer by remember { mutableStateOf(false) }

    // Track selections
    var availableQualities by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var selectedQualityHeight by remember { mutableIntStateOf(0) }
    var pendingQualityLockHeight by remember(result.url) { mutableIntStateOf(0) }
    var activeDetectedHeight by remember { mutableIntStateOf(0) }
    var availableAudioTracks by remember { mutableStateOf<List<MediaTrackOption>>(emptyList()) }
    var selectedAudioTrackId by remember { mutableStateOf<String?>(null) }
    var availableSubtitleTracks by remember { mutableStateOf<List<MediaTrackOption>>(emptyList()) }
    var selectedSubtitleTrackId by remember { mutableStateOf<String?>(if (result.subtitleTracks.isNotEmpty()) "ext_0" else null) }
    var isSubtitleEnabled by remember(result.url) { mutableStateOf(result.subtitleTracks.isNotEmpty()) }

    // Subtitle Style & Sync Customizer State
    var subtitleFontSizeSp by remember { mutableFloatStateOf(18f) }
    var subtitleTextColorArgb by remember { mutableIntStateOf(android.graphics.Color.WHITE) }
    var subtitleBgAlpha by remember { mutableIntStateOf(140) }
    var subtitleOutlineEnabled by remember { mutableStateOf(true) }
    var subtitleDelayMs by remember { mutableLongStateOf(0L) }

    // Stream Info ("Stats for Nerds") Overlay State
    var showStreamStatsOverlay by remember { mutableStateOf(false) }
    var activeVideoResolution by remember { mutableStateOf("1920x1080") }
    var activeVideoFps by remember { mutableStateOf("24 fps") }
    var activeVideoCodec by remember { mutableStateOf("H.264 / AVC") }
    var activeAudioCodec by remember { mutableStateOf("AAC Stereo") }

    // Gestures overlay state
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekStartMs by remember { mutableLongStateOf(0L) }
    var dragSeekOffsetMs by remember { mutableLongStateOf(0L) }

    var isDraggingVolume by remember { mutableStateOf(false) }
    var volumeLevel by remember { mutableFloatStateOf(0.5f) }
    var showVolumeOverlay by remember { mutableStateOf(false) }

    var isDraggingBrightness by remember { mutableStateOf(false) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var showBrightnessOverlay by remember { mutableStateOf(false) }

    var doubleTapRippleSide by remember { mutableStateOf<String?>(null) }
    var doubleTapRippleKey by remember { mutableIntStateOf(0) }
    var autoPlayCancelled by remember(currentEpisodeNumber) { mutableStateOf(false) }

    val effectiveEpisodes = remember(episodes, isMovie) {
        if (isMovie) emptyList() else episodes
    }

    // Immersive mode handling when fullscreen (without unhiding system bars if hosted inside MediaPlayerScreen)
    DisposableEffect(isFullscreen, activity) {
        if (isFullscreen) {
            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
        } else if (onToggleFullscreen != null) {
            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, false)
        }

        onDispose {
            // Only restore system bars if NativePlayerScreen owns the fullscreen toggle (not embedded inside MediaPlayerScreen)
            if (onToggleFullscreen != null) {
                com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, false)
            }
        }
    }

    LaunchedEffect(isFullscreen, showSettingsSheet, showEpisodesDrawer) {
        if (isFullscreen) {
            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
            delay(140L)
            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
        }
    }

    // Player Listener
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = (playbackState == Player.STATE_BUFFERING)
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    if (!hasAppliedInitialSeek && initialProgressSeconds > 5) {
                        hasAppliedInitialSeek = true
                        val targetMs = (initialProgressSeconds * 1000L).coerceAtMost((durationMs - 5000L).coerceAtLeast(0L))
                        if (targetMs > 0L) {
                            exoPlayer.seekTo(targetMs)
                            currentPositionMs = targetMs
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (exoPlayer.duration > 0L) {
                        val endSec = (exoPlayer.duration / 1000L).toInt().coerceAtLeast(1)
                        onProgressUpdate?.invoke(endSec, endSec)
                    }
                    if (!isMovie && !autoPlayCancelled && onNextEpisode != null) {
                        onNextEpisode()
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val qualities = mutableListOf<VideoQualityOption>()
                qualities.add(VideoQualityOption(label = "Auto (Recommended)", height = 0))

                val audioList = mutableListOf<MediaTrackOption>()
                val textList = mutableListOf<MediaTrackOption>()

                for (groupIndex in 0 until tracks.groups.size) {
                    val group = tracks.groups[groupIndex]
                    val trackGroup = group.mediaTrackGroup

                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> {
                            for (i in 0 until trackGroup.length) {
                                val format = trackGroup.getFormat(i)
                                if (group.isTrackSelected(i) && format.width > 0 && format.height > 0) {
                                    activeVideoResolution = "${format.width}x${format.height}"
                                    activeDetectedHeight = format.height
                                    if (format.frameRate > 0f) {
                                        activeVideoFps = String.format(Locale.US, "%.1f fps", format.frameRate)
                                    }
                                    activeVideoCodec = (format.codecs ?: format.sampleMimeType ?: "H.264").uppercase()
                                }
                                if (format.height > 0) {
                                    val height = format.height
                                    val bitrate = format.bitrate.coerceAtLeast(0)
                                    val label = "${height}p"
                                    val existingIdx = qualities.indexOfFirst { it.height == height }
                                    if (existingIdx < 0) {
                                        qualities.add(VideoQualityOption(label = label, height = height, bitrate = bitrate))
                                    } else if (bitrate > qualities[existingIdx].bitrate) {
                                        qualities[existingIdx] = VideoQualityOption(label = label, height = height, bitrate = bitrate)
                                    }
                                }
                            }
                        }
                        C.TRACK_TYPE_AUDIO -> {
                            for (i in 0 until trackGroup.length) {
                                val format = trackGroup.getFormat(i)
                                if (group.isTrackSelected(i)) {
                                    activeAudioCodec = (format.codecs ?: format.sampleMimeType ?: "AAC").uppercase()
                                }
                                val rawLabel = format.label ?: format.language ?: "Und"
                                val normalizedLabel = when {
                                    rawLabel.contains("hindi", ignoreCase = true) ||
                                        rawLabel.equals("hi", ignoreCase = true) ||
                                        rawLabel.equals("hin", ignoreCase = true) ||
                                        format.language?.startsWith("hi", ignoreCase = true) == true -> "Hindi"
                                    rawLabel.contains("english", ignoreCase = true) ||
                                        rawLabel.equals("en", ignoreCase = true) ||
                                        rawLabel.equals("eng", ignoreCase = true) ||
                                        format.language?.startsWith("en", ignoreCase = true) == true -> "English"
                                    rawLabel.contains("japan", ignoreCase = true) ||
                                        rawLabel.equals("ja", ignoreCase = true) ||
                                        rawLabel.equals("jpn", ignoreCase = true) ||
                                        format.language?.startsWith("ja", ignoreCase = true) == true -> "Japanese"
                                    else -> rawLabel.replaceFirstChar { it.uppercase() }
                                }
                                val isSel = group.isTrackSelected(i)
                                val opt = MediaTrackOption(
                                    id = format.id ?: "$groupIndex-$i",
                                    label = normalizedLabel,
                                    language = format.language,
                                    groupIndex = groupIndex,
                                    trackIndex = i,
                                    isSelected = isSel
                                )
                                audioList.add(opt)
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (i in 0 until trackGroup.length) {
                                val format = trackGroup.getFormat(i)
                                val subLabel = (format.label ?: format.language ?: "Track ${i + 1}").ifBlank { "en" }
                                val isSel = group.isTrackSelected(i)
                                textList.add(
                                    MediaTrackOption(
                                        id = format.id ?: "text_$groupIndex-$i",
                                        label = subLabel,
                                        language = format.language ?: subLabel,
                                        groupIndex = groupIndex,
                                        trackIndex = i,
                                        isSelected = isSel
                                    )
                                )
                            }
                        }
                        else -> {}
                    }
                }

                // Sort audio tracks so Hindi is always first by default
                val sortedAudioList = audioList.sortedBy { opt ->
                    when {
                        opt.label.contains("Hindi", ignoreCase = true) || opt.language?.startsWith("hi", ignoreCase = true) == true -> 0
                        opt.label.contains("Japanese", ignoreCase = true) || opt.language?.startsWith("ja", ignoreCase = true) == true -> 1
                        opt.label.contains("English", ignoreCase = true) || opt.language?.startsWith("en", ignoreCase = true) == true -> 2
                        else -> 3
                    }
                }

                // Auto-select Hindi audio track on initial stream load if available
                if (!hasAutoSelectedHindi && sortedAudioList.isNotEmpty()) {
                    val hindiTrack = sortedAudioList.firstOrNull {
                        it.label.contains("Hindi", ignoreCase = true) ||
                            it.language?.startsWith("hi", ignoreCase = true) == true ||
                            it.language?.startsWith("hin", ignoreCase = true) == true
                    }
                    hasAutoSelectedHindi = true
                    if (hindiTrack != null) {
                        selectedAudioTrackId = hindiTrack.id
                        if (!hindiTrack.isSelected && hindiTrack.groupIndex in 0 until tracks.groups.size) {
                            val targetGroup = tracks.groups[hindiTrack.groupIndex].mediaTrackGroup
                            val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                .setOverrideForType(TrackSelectionOverride(targetGroup, listOf(hindiTrack.trackIndex)))
                            if (!hindiTrack.language.isNullOrBlank()) {
                                paramsBuilder.setPreferredAudioLanguage(hindiTrack.language)
                            }
                            exoPlayer.trackSelectionParameters = paramsBuilder.build()
                        }
                    } else {
                        val currentlySelected = sortedAudioList.firstOrNull { it.isSelected } ?: sortedAudioList.first()
                        selectedAudioTrackId = currentlySelected.id
                    }
                } else if (selectedAudioTrackId == null && sortedAudioList.isNotEmpty()) {
                    val currentlySelected = sortedAudioList.firstOrNull { it.isSelected } ?: sortedAudioList.first()
                    selectedAudioTrackId = currentlySelected.id
                }

                val autoOpt = qualities.first()
                val sortedVariants = qualities.drop(1).sortedByDescending { it.height }
                availableQualities = listOf(autoOpt) + sortedVariants

                // Apply exact TrackSelectionOverride once tracks load for a user-selected quality
                // (prevents adaptive DASH/HLS from staying stuck at 480p/720p when 1080p was chosen).
                val lockHeight = pendingQualityLockHeight
                if (lockHeight > 0) {
                    var bestGroup: androidx.media3.common.TrackGroup? = null
                    var bestIndex = -1
                    var bestBitrate = -1
                    for (g in tracks.groups) {
                        if (g.type != C.TRACK_TYPE_VIDEO) continue
                        val mtg = g.mediaTrackGroup
                        for (i in 0 until mtg.length) {
                            val fmt = mtg.getFormat(i)
                            if (fmt.height == lockHeight && g.isTrackSupported(i)) {
                                val br = fmt.bitrate.coerceAtLeast(0)
                                if (br > bestBitrate) {
                                    bestBitrate = br
                                    bestGroup = mtg
                                    bestIndex = i
                                }
                            }
                        }
                    }
                    if (bestGroup != null && bestIndex >= 0) {
                        pendingQualityLockHeight = 0
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            .setOverrideForType(TrackSelectionOverride(bestGroup, listOf(bestIndex)))
                            .setMaxVideoSize(Int.MAX_VALUE, lockHeight)
                            .build()
                    } else if (sortedVariants.isNotEmpty()) {
                        pendingQualityLockHeight = 0
                    }
                }

                availableAudioTracks = sortedAudioList
                availableSubtitleTracks = textList
                if (selectedSubtitleTrackId == null && textList.isNotEmpty()) {
                    selectedSubtitleTrackId = (textList.firstOrNull { it.isSelected } ?: textList.first()).id
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val isLocalFile = activeStreamUrl.startsWith("file://", ignoreCase = true) ||
                    activeStreamUrl.startsWith("content://", ignoreCase = true)
                val httpStatusCode = run {
                    var cause: Throwable? = error.cause
                    var code: Int? = null
                    while (cause != null) {
                        if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                            code = cause.responseCode
                            break
                        }
                        cause = cause.cause
                    }
                    code
                }
                val isAuthExpiredError = httpStatusCode in listOf(401, 403, 410) ||
                    error.message?.let { m ->
                        val lower = m.lowercase()
                        lower.contains("403") || lower.contains("401") || lower.contains("410") ||
                            lower.contains("expired") || lower.contains("forbidden")
                    } == true
                val nowMs = System.currentTimeMillis()
                val canAutoRefresh = !isLocalFile &&
                    currentRefreshCallback != null &&
                    !isRefreshingStream &&
                    refreshAttemptCount < 2 &&
                    (nowMs - lastRefreshTimeMs >= 10_000L)

                fun tryRefreshAndResume(resumePos: Long, onGiveUp: () -> Unit) {
                    val refresher = currentRefreshCallback ?: run { onGiveUp(); return }
                    isRefreshingStream = true
                    refreshAttemptCount += 1
                    lastRefreshTimeMs = System.currentTimeMillis()
                    errorMessage = null
                    isBuffering = true
                    playerScope.launch {
                        val fresh = try {
                            refresher()
                        } catch (_: Exception) {
                            null
                        } finally {
                            isRefreshingStream = false
                        }
                        if (fresh != null && fresh.url.isNotBlank()) {
                            activeStreamUrl = fresh.url
                            activeStreamHeaders = fresh.headers
                            activeStreamLinks = fresh.streamLinks
                            activeSubtitleTracks = fresh.subtitleTracks
                            failedStreamLinkIds.clear()
                            selectedStreamLinkId = fresh.streamLinks.firstOrNull { it.url == fresh.url }?.id
                                ?: fresh.streamLinks.firstOrNull()?.id
                            if (fresh.headers.isNotEmpty()) {
                                httpDataSourceFactory.setDefaultRequestProperties(fresh.headers)
                            }
                            val freshType = fresh.streamLinks.firstOrNull { it.url == fresh.url }?.type
                            exoPlayer.setMediaItem(
                                buildConfiguredMediaItem(fresh.url, fresh.subtitleTracks, freshType),
                                resumePos
                            )
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        } else {
                            onGiveUp()
                        }
                    }
                }

                val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                // Signed URLs/cookies expire together across sibling links -> refresh immediately on 401/403/410
                if (isAuthExpiredError && canAutoRefresh) {
                    tryRefreshAndResume(resumePos) {
                        val msg = error.message ?: "Stream link expired. Please retry."
                        errorMessage = msg
                        isBuffering = false
                        onError(msg)
                    }
                    return
                }

                val currentId = selectedStreamLinkId
                if (currentId != null && !failedStreamLinkIds.contains(currentId)) {
                    failedStreamLinkIds.add(currentId)
                }
                val nextDirectLink = activeStreamLinks.firstOrNull { candidate ->
                    candidate.url.isNotBlank() &&
                        candidate.id != currentId &&
                        !failedStreamLinkIds.contains(candidate.id)
                }
                if (nextDirectLink != null) {
                    selectedStreamLinkId = nextDirectLink.id
                    errorMessage = null
                    activeStreamUrl = nextDirectLink.url
                    activeStreamHeaders = nextDirectLink.headers.ifEmpty { activeStreamHeaders }
                    if (nextDirectLink.headers.isNotEmpty()) {
                        httpDataSourceFactory.setDefaultRequestProperties(nextDirectLink.headers)
                    }
                    val subs = if (nextDirectLink.subtitles.isNotEmpty()) nextDirectLink.subtitles else activeSubtitleTracks
                    exoPlayer.setMediaItem(buildConfiguredMediaItem(nextDirectLink.url, subs, nextDirectLink.type), resumePos)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                } else if (canAutoRefresh) {
                    tryRefreshAndResume(resumePos) {
                        val msg = error.message ?: "Failed to stream media"
                        errorMessage = msg
                        isBuffering = false
                        com.example.data.ops.AppOpsManager.logPlaybackError(
                            title = title,
                            category = "playback",
                            mediaType = if (isMovie) "movie" else "tv",
                            episodeInfo = subtitle,
                            serverName = selectedExternalServer.ifBlank { result.sourceName },
                            errorCode = error.errorCodeName,
                            message = msg
                        )
                        onError(msg)
                    }
                } else {
                    val msg = error.message ?: "Failed to stream media"
                    errorMessage = msg
                    com.example.data.ops.AppOpsManager.logPlaybackError(
                        title = title,
                        category = "playback",
                        mediaType = if (isMovie) "movie" else "tv",
                        episodeInfo = subtitle,
                        serverName = selectedExternalServer.ifBlank { result.sourceName },
                        errorCode = error.errorCodeName,
                        message = msg
                    )
                    onError(msg)
                }
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            com.example.util.PipManager.setVideoPlaying(activity, false)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val isInPipMode by com.example.util.PipManager.isInPipMode.collectAsState()

    LaunchedEffect(isPlaying, activity) {
        com.example.util.PipManager.setVideoPlaying(activity, isPlaying)
    }

    var resumeAfterLifecycle by remember(result.url) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, exoPlayer, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    pausedAtMs = System.currentTimeMillis()
                    val inPip = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity?.isInPictureInPictureMode == true) ||
                        com.example.util.PipManager.isInPipMode.value
                    if (!inPip) {
                        if (exoPlayer.playWhenReady && errorMessage == null && exoPlayer.playbackState != Player.STATE_ENDED) {
                            resumeAfterLifecycle = true
                        }
                        exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (pausedAtMs == 0L) pausedAtMs = System.currentTimeMillis()
                    if (exoPlayer.playWhenReady && errorMessage == null && exoPlayer.playbackState != Player.STATE_ENDED) {
                        resumeAfterLifecycle = true
                    }
                    exoPlayer.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    val shouldResume = resumeAfterLifecycle &&
                        errorMessage == null &&
                        exoPlayer.playbackState != Player.STATE_ENDED
                    resumeAfterLifecycle = false
                    val nowMs = System.currentTimeMillis()
                    val pausedDurationMs = if (pausedAtMs > 0L) nowMs - pausedAtMs else 0L
                    pausedAtMs = 0L
                    val isLocalFile = activeStreamUrl.startsWith("file://", ignoreCase = true) ||
                        activeStreamUrl.startsWith("content://", ignoreCase = true)
                    val expiringSoon = !isLocalFile &&
                        com.example.data.moviebox.StreamUrlExpiry.isExpiringSoon(
                            url = activeStreamUrl,
                            headers = activeStreamHeaders,
                            bufferSeconds = 180L
                        )
                    val longPause = !isLocalFile && pausedDurationMs >= 10L * 60L * 1000L
                    val refresher = currentRefreshCallback
                    if ((expiringSoon || longPause) && refresher != null && !isRefreshingStream && (nowMs - lastRefreshTimeMs >= 15_000L)) {
                        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        isRefreshingStream = true
                        lastRefreshTimeMs = nowMs
                        isBuffering = true
                        playerScope.launch {
                            val fresh = try {
                                refresher()
                            } catch (_: Exception) {
                                null
                            } finally {
                                isRefreshingStream = false
                            }
                            if (fresh != null && fresh.url.isNotBlank()) {
                                activeStreamUrl = fresh.url
                                activeStreamHeaders = fresh.headers
                                activeStreamLinks = fresh.streamLinks
                                activeSubtitleTracks = fresh.subtitleTracks
                                failedStreamLinkIds.clear()
                                selectedStreamLinkId = fresh.streamLinks.firstOrNull { it.url == fresh.url }?.id
                                    ?: fresh.streamLinks.firstOrNull()?.id
                                if (fresh.headers.isNotEmpty()) {
                                    httpDataSourceFactory.setDefaultRequestProperties(fresh.headers)
                                }
                                val freshType = fresh.streamLinks.firstOrNull { it.url == fresh.url }?.type
                                exoPlayer.setMediaItem(
                                    buildConfiguredMediaItem(fresh.url, fresh.subtitleTracks, freshType),
                                    resumePos
                                )
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = shouldResume
                            } else if (shouldResume) {
                                exoPlayer.play()
                            }
                        }
                    } else if (shouldResume) {
                        exoPlayer.play()
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var lastReportedSec by remember { mutableIntStateOf(-1) }
    LaunchedEffect(isPlaying, isSeeking) {
        while (isPlaying && !isSeeking) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            val curSec = (currentPositionMs / 1000L).toInt()
            val durSec = (durationMs / 1000L).toInt().coerceAtLeast(1)
            if (curSec > 0 && abs(curSec - lastReportedSec) >= 3) {
                lastReportedSec = curSec
                onProgressUpdate?.invoke(curSec, durSec)
            }
            delay(250L)
        }
    }

    LaunchedEffect(showControls, isPlaying, isSeeking, isDraggingSeek, isDraggingVolume, isDraggingBrightness) {
        if (showControls && isPlaying && !isSeeking && !isDraggingSeek && !isDraggingVolume && !isDraggingBrightness) {
            delay(3500L)
            showControls = false
        }
    }

    LaunchedEffect(showVolumeOverlay, isDraggingVolume) {
        if (showVolumeOverlay && !isDraggingVolume) {
            delay(1500L)
            showVolumeOverlay = false
        }
    }

    LaunchedEffect(showBrightnessOverlay, isDraggingBrightness) {
        if (showBrightnessOverlay && !isDraggingBrightness) {
            delay(1500L)
            showBrightnessOverlay = false
        }
    }

    LaunchedEffect(doubleTapRippleKey) {
        if (doubleTapRippleSide != null) {
            delay(450L)
            doubleTapRippleSide = null
        }
    }

    BackHandler {
        if (showEpisodesDrawer) {
            showEpisodesDrawer = false
        } else if (showSettingsSheet) {
            showSettingsSheet = false
        } else if (isFullscreen && onToggleFullscreen != null) {
            onToggleFullscreen()
        } else {
            exoPlayer.stop()
            onBackClick()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("native_player_screen")
    ) {
        val boxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val currentResizeMode = resizeMode

        // 1. Embedded PlayerView
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    player = exoPlayer
                    useController = false
                    resizeMode = currentResizeMode
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { pv ->
                if (pv.player != exoPlayer) {
                    pv.player = exoPlayer
                }
                if (pv.resizeMode != resizeMode) {
                    pv.resizeMode = resizeMode
                }
                pv.subtitleView?.let { subView ->
                    subView.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, subtitleFontSizeSp)
                    val bgColor = android.graphics.Color.argb(subtitleBgAlpha, 0, 0, 0)
                    val edgeType = if (subtitleOutlineEnabled) {
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE
                    } else {
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE
                    }
                    subView.setStyle(
                        androidx.media3.ui.CaptionStyleCompat(
                            subtitleTextColorArgb,
                            bgColor,
                            android.graphics.Color.TRANSPARENT,
                            edgeType,
                            android.graphics.Color.BLACK,
                            null
                        )
                    )
                }
            }
        )

        // 2. Gesture Detector Layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isScreenLocked) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (isScreenLocked) return@detectTransformGestures
                        if (zoom > 1.15f && resizeMode != AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else if (zoom < 0.85f && resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }
                }
                .pointerInput(isScreenLocked) {
                    detectTapGestures(
                        onTap = {
                            showControls = !showControls
                        },
                        onDoubleTap = { offset ->
                            if (isScreenLocked) return@detectTapGestures
                            val isLeft = offset.x < (boxWidthPx * 0.45f)
                            val isRight = offset.x > (boxWidthPx * 0.55f)
                            if (isLeft) {
                                val newPos = (exoPlayer.currentPosition - 10000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(newPos)
                                currentPositionMs = newPos
                                doubleTapRippleSide = "left"
                                doubleTapRippleKey++
                            } else if (isRight) {
                                val total = exoPlayer.duration.coerceAtLeast(0L)
                                val newPos = (exoPlayer.currentPosition + 10000L).coerceAtMost(total)
                                exoPlayer.seekTo(newPos)
                                currentPositionMs = newPos
                                doubleTapRippleSide = "right"
                                doubleTapRippleKey++
                            }
                        },
                        onLongPress = {
                            if (isScreenLocked) return@detectTapGestures
                            isLongPress2x = true
                            exoPlayer.setPlaybackSpeed(2.0f)
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (isLongPress2x) {
                                isLongPress2x = false
                                exoPlayer.setPlaybackSpeed(selectedSpeed)
                            }
                        }
                    )
                }
                .pointerInput(isScreenLocked) {
                    if (isScreenLocked) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragType: String? = null
                        var totalDx = 0f
                        var totalDy = 0f
                        val startX = down.position.x

                        val maxVol = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).toFloat()
                        val curVol = (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7).toFloat()
                        val baseVolFraction = (curVol / maxVol).coerceIn(0f, 1f)
                        volumeLevel = if (baseVolFraction >= 0.99f && audioBoostPercent > 100) {
                            1f + ((audioBoostPercent - 100) / 100f).coerceIn(0f, 1f)
                        } else {
                            baseVolFraction
                        }

                        val curBright = activity?.window?.attributes?.screenBrightness ?: 0.5f
                        brightnessLevel = if (curBright < 0f) 0.5f else curBright.coerceIn(0.01f, 1f)

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break

                            val posChange = change.positionChange()
                            totalDx += posChange.x
                            totalDy += posChange.y

                            if (dragType == null) {
                                if (abs(totalDx) > 24f && abs(totalDx) > abs(totalDy) * 1.5f) {
                                    dragType = "seek"
                                    isDraggingSeek = true
                                    dragSeekStartMs = exoPlayer.currentPosition
                                    dragSeekOffsetMs = 0L
                                    change.consume()
                                } else if (abs(totalDy) > 24f && abs(totalDy) > abs(totalDx) * 1.5f) {
                                    if (startX < boxWidthPx * 0.5f) {
                                        dragType = "brightness"
                                        isDraggingBrightness = true
                                        showBrightnessOverlay = true
                                    } else {
                                        dragType = "volume"
                                        isDraggingVolume = true
                                        showVolumeOverlay = true
                                    }
                                    change.consume()
                                }
                            } else {
                                when (dragType) {
                                    "seek" -> {
                                        change.consume()
                                        dragSeekOffsetMs = (totalDx * 150f).toLong()
                                    }
                                    "volume" -> {
                                        change.consume()
                                        val deltaPercent = (-posChange.y / (boxHeightPx * 0.55f)) * 1.4f
                                        volumeLevel = (volumeLevel + deltaPercent).coerceIn(0f, 2f)
                                        if (volumeLevel <= 1f) {
                                            val targetInt = (volumeLevel * maxVol).toInt().coerceIn(0, maxVol.toInt())
                                            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetInt, 0)
                                            if (audioBoostPercent != 100) {
                                                audioBoostPercent = 100
                                                audioBoostRef.set(100)
                                            }
                                        } else {
                                            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol.toInt(), 0)
                                            val boostPct = (volumeLevel * 100f).toInt().coerceIn(100, 200)
                                            audioBoostPercent = boostPct
                                            audioBoostRef.set(boostPct)
                                        }
                                    }
                                    "brightness" -> {
                                        change.consume()
                                        val deltaPercent = -posChange.y / (boxHeightPx * 0.6f)
                                        brightnessLevel = (brightnessLevel + deltaPercent).coerceIn(0.01f, 1f)
                                        activity?.let { act ->
                                            val lp = act.window.attributes
                                            lp.screenBrightness = brightnessLevel
                                            act.window.attributes = lp
                                        }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (dragType == "seek") {
                            val targetPos = (dragSeekStartMs + dragSeekOffsetMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
                            exoPlayer.seekTo(targetPos)
                            currentPositionMs = targetPos
                            isDraggingSeek = false
                        }
                        if (dragType == "volume") {
                            isDraggingVolume = false
                            audioPrefs.edit().putInt(MaQiAudioPrefs.KEY_AUDIO_BOOST_PERCENT, audioBoostPercent).apply()
                        }
                        if (dragType == "brightness") {
                            isDraggingBrightness = false
                        }
                    }
                }
        )

        // 3. Nuvio Top-Center Gesture Indicator (Double-Tap -10s/+10s, Horizontal Drag Seek, or 2X Speed)
        val topGestureText = when {
            isLongPress2x -> "2X Speed"
            isDraggingSeek -> {
                val previewTargetMs = (dragSeekStartMs + dragSeekOffsetMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
                val deltaSeconds = (dragSeekOffsetMs / 1000).toInt()
                val sign = if (deltaSeconds >= 0) "+${deltaSeconds}s" else "${deltaSeconds}s"
                "$sign  •  ${formatMillis(previewTargetMs)}"
            }
            doubleTapRippleSide == "left" -> "-10s"
            doubleTapRippleSide == "right" -> "+10s"
            else -> null
        }

        AnimatedVisibility(
            visible = topGestureText != null,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 24.dp)
        ) {
            Text(
                text = topGestureText.orEmpty(),
                color = PureWhite,
                style = TextStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 2f),
                        blurRadius = 8f
                    )
                )
            )
        }

        // 4. Center Buffering Spinner when controls are hidden (MaQiLoadingIndicator) + slow-stream retry hint
        var showSlowStreamHint by remember(result.url) { mutableStateOf(false) }
        LaunchedEffect(isBuffering, errorMessage, result.url) {
            if (isBuffering && errorMessage == null) {
                delay(6000L)
                showSlowStreamHint = true
            } else {
                showSlowStreamHint = false
            }
        }

        if (isBuffering && !showControls && errorMessage == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                MaQiLoadingIndicator(
                    size = 42.dp,
                    color = PureWhite
                )
                AnimatedVisibility(visible = showSlowStreamHint && !isInPipMode) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xCC13131A),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Slow stream",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontFamily = MazzardFontFamily
                            )
                            TextButton(
                                onClick = {
                                    showSlowStreamHint = false
                                    exoPlayer.prepare()
                                    exoPlayer.playWhenReady = true
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("player_slow_retry_btn")
                            ) {
                                Text("Retry", color = themeColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            if (externalServers.size > 1 && onSelectExternalServer != null) {
                                TextButton(
                                    onClick = {
                                        showSlowStreamHint = false
                                        val idx = externalServers.indexOf(selectedExternalServer)
                                        val next = externalServers.getOrElse((idx + 1) % externalServers.size) { externalServers.first() }
                                        onSelectExternalServer(next)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("player_slow_switch_server_btn")
                                ) {
                                    Text("Switch", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Left Vertical Brightness Overlay (MaQi Gesture Bar)
        AnimatedVisibility(
            visible = showBrightnessOverlay,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 28.dp)
        ) {
            MaQiVerticalGestureBar(
                valueFraction = brightnessLevel,
                accentColor = themeColor
            )
        }

        // 6. Right Vertical Volume Overlay (MaQi Gesture Bar)
        AnimatedVisibility(
            visible = showVolumeOverlay,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 28.dp)
        ) {
            MaQiVerticalGestureBar(
                valueFraction = volumeLevel,
                maxFraction = 2f,
                showPercentSuffix = true,
                accentColor = themeColor
            )
        }

        // 7. Main Nuvio Player Controls Overlay (Hidden in PiP)
        var showRemainingTime by remember { mutableStateOf(false) }
        val activeLinkObj = remember(result.streamLinks, selectedStreamLinkId) {
            result.streamLinks.firstOrNull { it.id == selectedStreamLinkId } ?: result.streamLinks.firstOrNull()
        }

        AnimatedVisibility(
            visible = showControls && !isInPipMode,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            val displayedPosition = if (isSeeking) seekPositionMs.toLong() else currentPositionMs
            val totalDuration = durationMs.coerceAtLeast(0L)

            if (isScreenLocked) {
                // ==========================================
                // NUVIO LOCKED PLAYER OVERLAY
                // Centered 78.dp circle + "Tap to unlock" + Bottom disabled timeline
                // ==========================================
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.56f),
                                    0.22f to Color.Black.copy(alpha = 0.18f),
                                    0.5f to Color.Transparent,
                                    0.74f to Color.Black.copy(alpha = 0.24f),
                                    1.0f to Color.Black.copy(alpha = 0.80f)
                                )
                            )
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(
                            horizontal = if (isFullscreen) 24.dp else 14.dp,
                            vertical = if (isFullscreen) 16.dp else 10.dp
                        )
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                .clickable {
                                    isScreenLocked = false
                                    Toast.makeText(context, "Controls Unlocked", Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Unlock Controls",
                                tint = PureWhite,
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        Text(
                            text = "Tap to unlock",
                            color = PureWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        MaQiPlayerTimeline(
                            currentPositionMs = displayedPosition,
                            durationMs = totalDuration,
                            bufferedPositionMs = bufferedPositionMs,
                            onSeekTo = {},
                            enabled = false,
                            accentColor = themeColor,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            val remainingMs = (totalDuration - displayedPosition).coerceAtLeast(0L)
                            val runtimeLabel = if (showRemainingTime && totalDuration > 0L) {
                                "-${formatMillis(remainingMs)}"
                            } else {
                                "${formatMillis(displayedPosition)} / ${formatMillis(totalDuration)}"
                            }
                            Text(
                                text = runtimeLabel,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            } else {
                // ==========================================
                // CUSTOM SIGNATURE + NUVIO HYBRID PLAYER OVERLAY
                // ==========================================
                val baseSubtitle = if (isMovie) {
                    "Movie"
                } else if (subtitle.isNotBlank() && !subtitle.startsWith("Movie")) {
                    subtitle.replace("·", "•")
                } else {
                    "$seasonTitle • Episode $currentEpisodeNumber"
                }
                val isCompactInline = !isFullscreen && onToggleFullscreen != null
                val rawServerTag = if (selectedExternalServer.isNotBlank()) {
                    selectedExternalServer
                } else {
                    activeLinkObj?.name?.takeIf { it.isNotBlank() } ?: result.sourceName
                }
                val isDefaultMaQiServer = rawServerTag.equals("MaQi HD", ignoreCase = true)
                val shortServerLabel = remember(rawServerTag) {
                    when {
                        rawServerTag.contains("Server 39", ignoreCase = true) -> "Server 39"
                        rawServerTag.contains("Server 31", ignoreCase = true) -> "Server 31"
                        rawServerTag.contains("Server 42", ignoreCase = true) -> "Server 42"
                        rawServerTag.contains("Server 33", ignoreCase = true) -> "Server 33"
                        rawServerTag.contains("Pengu", ignoreCase = true) -> "Pengu"
                        rawServerTag.equals("MaQi HD", ignoreCase = true) -> "Servers"
                        rawServerTag.isNotBlank() -> rawServerTag.substringBefore("•").substringBefore("(").trim().take(16)
                        else -> "Servers"
                    }
                }
                val showCompactServerPill = false

                if (isCompactInline) {
                    // ==========================================
                    // COMPACT 16:9 INLINE PLAYER OVERLAY (ANIME SECTION)
                    // Zero status/nav bar padding, ultra-clean layout with Fullscreen button
                    // ==========================================
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.65f),
                                        0.28f to Color.Black.copy(alpha = 0.12f),
                                        0.72f to Color.Black.copy(alpha = 0.16f),
                                        1.0f to Color.Black.copy(alpha = 0.78f)
                                    )
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        // 1. Compact Top Row: Back + Title/Episode on Left | Optional Server Pill + Audio/Sub + Settings on Right
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        exoPlayer.stop()
                                        onBackClick()
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("player_back_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back",
                                            tint = PureWhite,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title.ifBlank { baseSubtitle },
                                        color = PureWhite,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!isMovie && title.isNotBlank() && baseSubtitle.isNotBlank()) {
                                        Text(
                                            text = baseSubtitle,
                                            color = PureWhite.copy(alpha = 0.72f),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            fontFamily = MazzardFontFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (showCompactServerPill) {
                                    // Compact Server Switcher Pill (only shown when multiple switchable servers exist)
                                    Surface(
                                        onClick = {
                                            settingsSubPage = SettingsSubPage.SERVERS
                                            showSettingsSheet = true
                                        },
                                        shape = RoundedCornerShape(50),
                                        color = Color.Black.copy(alpha = 0.48f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                        modifier = Modifier.testTag("player_servers_list_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_player_source),
                                                contentDescription = "Servers",
                                                tint = themeColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = shortServerLabel,
                                                color = PureWhite,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = MazzardFontFamily,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                // Audio & Sub Icon
                                Surface(
                                    onClick = {
                                        settingsSubPage = SettingsSubPage.AUDIO
                                        showSettingsSheet = true
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_player_subtitles),
                                            contentDescription = "Audio & Subtitles",
                                            tint = PureWhite,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }

                                // Quality & Settings Icon
                                Surface(
                                    onClick = {
                                        settingsSubPage = SettingsSubPage.QUALITY
                                        showSettingsSheet = true
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("player_settings_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Tune,
                                            contentDescription = "Quality & Settings",
                                            tint = PureWhite,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Compact Center Controls (-10s, Play/Pause, +10s)
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(26.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    val newPos = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(newPos)
                                    currentPositionMs = newPos
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.36f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay10,
                                        contentDescription = "Rewind 10 seconds",
                                        tint = PureWhite,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    if (!isBuffering) {
                                        if (isPlaying) {
                                            exoPlayer.pause()
                                        } else {
                                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                                exoPlayer.seekTo(0)
                                            }
                                            exoPlayer.play()
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.48f),
                                border = BorderStroke(1.4.dp, themeColor.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("player_play_pause_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isBuffering && errorMessage == null) {
                                        MaQiLoadingIndicator(
                                            size = 24.dp,
                                            color = PureWhite
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(
                                                id = if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play
                                            ),
                                            contentDescription = if (isPlaying) "Pause" else "Play",
                                            tint = PureWhite,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = {
                                    val total = exoPlayer.duration.coerceAtLeast(0L)
                                    val newPos = (exoPlayer.currentPosition + 10_000L).coerceAtMost(total)
                                    exoPlayer.seekTo(newPos)
                                    currentPositionMs = newPos
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.36f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Forward10,
                                        contentDescription = "Forward 10 seconds",
                                        tint = PureWhite,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // 3. Compact Bottom Bar: Current Time + Timeline + Total Time + Fullscreen Button
                        val remainingMs = (totalDuration - displayedPosition).coerceAtLeast(0L)
                        val rightTimeLabel = if (showRemainingTime && totalDuration > 0L) {
                            "-${formatMillis(remainingMs)}"
                        } else {
                            formatMillis(totalDuration)
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatMillis(displayedPosition),
                                color = PureWhite,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )

                            MaQiPlayerTimeline(
                                currentPositionMs = displayedPosition,
                                durationMs = totalDuration,
                                bufferedPositionMs = bufferedPositionMs,
                                onSeekTo = { newPos ->
                                    exoPlayer.seekTo(newPos)
                                    currentPositionMs = newPos
                                },
                                enabled = true,
                                accentColor = themeColor,
                                modifier = Modifier.weight(1f)
                            )

                            Text(
                                text = rightTimeLabel,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily,
                                modifier = Modifier.clickable { showRemainingTime = !showRemainingTime }
                            )

                            Surface(
                                onClick = { onToggleFullscreen?.invoke() },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.48f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("player_fullscreen_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Fullscreen,
                                        contentDescription = "Enter Fullscreen",
                                        tint = PureWhite,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // ==========================================
                    // FULLSCREEN / STANDALONE LANDSCAPE PLAYER OVERLAY
                    // ==========================================
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.68f),
                                        0.22f to Color.Black.copy(alpha = 0.16f),
                                        0.5f to Color.Transparent,
                                        0.74f to Color.Black.copy(alpha = 0.24f),
                                        1.0f to Color.Black.copy(alpha = 0.84f)
                                    )
                                )
                            )
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 22.dp, vertical = 14.dp)
                    ) {
                        // 1. TOP BAR: Back + Title + Subtitle on Left | Web Switch + Lock on Right
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        if (isFullscreen && onToggleFullscreen != null) {
                                            onToggleFullscreen()
                                        } else {
                                            exoPlayer.stop()
                                            onBackClick()
                                        }
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier
                                        .size(42.dp)
                                        .testTag("player_back_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back",
                                            tint = PureWhite,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = title,
                                        color = PureWhite,
                                        fontSize = 17.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Text(
                                        text = baseSubtitle,
                                        color = Color.White.copy(alpha = 0.74f),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = {
                                        isScreenLocked = true
                                        Toast.makeText(context, "Screen Locked", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("player_lock_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.LockOpen,
                                            contentDescription = "Lock Controls",
                                            tint = PureWhite,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // 2. CENTER CONTROLS
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    val newPos = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(newPos)
                                    currentPositionMs = newPos
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.34f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.size(50.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay10,
                                        contentDescription = "Rewind 10 seconds",
                                        tint = PureWhite,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    if (!isBuffering) {
                                        if (isPlaying) {
                                            exoPlayer.pause()
                                        } else {
                                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                                exoPlayer.seekTo(0)
                                            }
                                            exoPlayer.play()
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.46f),
                                border = BorderStroke(1.4.dp, themeColor.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .size(66.dp)
                                    .testTag("player_play_pause_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isBuffering && errorMessage == null) {
                                        MaQiLoadingIndicator(
                                            size = 34.dp,
                                            color = PureWhite
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(
                                                id = if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play
                                            ),
                                            contentDescription = if (isPlaying) "Pause" else "Play",
                                            tint = PureWhite,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = {
                                    val total = exoPlayer.duration.coerceAtLeast(0L)
                                    val newPos = (exoPlayer.currentPosition + 10_000L).coerceAtMost(total)
                                    exoPlayer.seekTo(newPos)
                                    currentPositionMs = newPos
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.34f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.size(50.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Forward10,
                                        contentDescription = "Forward 10 seconds",
                                        tint = PureWhite,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }

                        // 3. BOTTOM STACK
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            val remainingMs = (totalDuration - displayedPosition).coerceAtLeast(0L)
                            val rightTimeLabel = if (showRemainingTime && totalDuration > 0L) {
                                "-${formatMillis(remainingMs)}"
                            } else {
                                formatMillis(totalDuration)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatMillis(displayedPosition),
                                    color = PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val activeIntroRange = result.introSkip?.takeIf { currentPositionMs in it.first..it.second }
                                    val activeOutroRange = result.outroSkip?.takeIf { currentPositionMs in it.first..it.second }
                                    if (activeIntroRange != null || activeOutroRange != null) {
                                        val skipTarget = (activeIntroRange?.second ?: activeOutroRange?.second ?: 0L)
                                            .coerceAtMost(exoPlayer.duration.coerceAtLeast(0L))
                                        val skipLabel = if (activeIntroRange != null) "Skip Intro" else "Skip Outro"
                                        Surface(
                                            onClick = {
                                                exoPlayer.seekTo(skipTarget)
                                                currentPositionMs = skipTarget
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.72f),
                                            border = BorderStroke(1.dp, themeColor.copy(alpha = 0.65f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = skipLabel,
                                                    color = PureWhite,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                                Icon(
                                                    imageVector = Icons.Filled.FastForward,
                                                    contentDescription = skipLabel,
                                                    tint = themeColor,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = rightTimeLabel,
                                        color = Color.White.copy(alpha = 0.82f),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily,
                                        modifier = Modifier
                                            .clickable { showRemainingTime = !showRemainingTime }
                                            .padding(vertical = 2.dp, horizontal = 2.dp)
                                    )
                                }
                            }

                            MaQiPlayerTimeline(
                                currentPositionMs = displayedPosition,
                                durationMs = totalDuration,
                                bufferedPositionMs = bufferedPositionMs,
                                onSeekTo = { newPos ->
                                    exoPlayer.seekTo(newPos)
                                    currentPositionMs = newPos
                                },
                                enabled = true,
                                accentColor = themeColor,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!isDefaultMaQiServer || externalServers.size > 1 || activeStreamLinks.size > 1) {
                                        Surface(
                                            onClick = {
                                                settingsSubPage = SettingsSubPage.SERVERS
                                                showSettingsSheet = true
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.White.copy(alpha = 0.11f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                            modifier = Modifier.testTag("player_servers_list_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_player_source),
                                                    contentDescription = "Switch Server",
                                                    tint = themeColor,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = shortServerLabel,
                                                    color = PureWhite,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            }
                                        }
                                    }

                                    Surface(
                                        onClick = {
                                            settingsSubPage = SettingsSubPage.AUDIO
                                            showSettingsSheet = true
                                        },
                                        shape = RoundedCornerShape(50),
                                        color = Color.White.copy(alpha = 0.11f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_player_subtitles),
                                                contentDescription = "Audio & Subtitles",
                                                tint = PureWhite,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Audio & Sub",
                                                color = PureWhite,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                    }

                                    if (!isMovie && effectiveEpisodes.isNotEmpty()) {
                                        Surface(
                                            onClick = { showEpisodesDrawer = true },
                                            shape = RoundedCornerShape(50),
                                            color = Color.White.copy(alpha = 0.11f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_player_episodes),
                                                    contentDescription = "Episodes",
                                                    tint = PureWhite,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Episodes",
                                                    color = PureWhite,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (!isMovie && onNextEpisode != null) {
                                        IconButton(
                                            onClick = onNextEpisode,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.SkipNext,
                                                contentDescription = "Next Episode",
                                                tint = PureWhite,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        onClick = {
                                            settingsSubPage = SettingsSubPage.SPEED
                                            showSettingsSheet = true
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Transparent
                                    ) {
                                        Text(
                                            text = "${selectedSpeed}x",
                                            color = if (selectedSpeed != 1.0f) themeColor else PureWhite,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = MazzardFontFamily,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            resizeMode = when (resizeMode) {
                                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> {
                                                    Toast.makeText(context, "Zoom to Fill", Toast.LENGTH_SHORT).show()
                                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                                }
                                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> {
                                                    Toast.makeText(context, "Stretch", Toast.LENGTH_SHORT).show()
                                                    AspectRatioFrameLayout.RESIZE_MODE_FILL
                                                }
                                                else -> {
                                                    Toast.makeText(context, "Fit to Screen", Toast.LENGTH_SHORT).show()
                                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .testTag("player_aspect_ratio_button")
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_player_aspect_ratio),
                                            contentDescription = "Aspect Ratio",
                                            tint = PureWhite,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            settingsSubPage = SettingsSubPage.QUALITY
                                            showSettingsSheet = true
                                        },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .testTag("player_settings_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Tune,
                                            contentDescription = "Quality & Settings",
                                            tint = PureWhite,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    if (onToggleFullscreen != null) {
                                        IconButton(
                                            onClick = onToggleFullscreen,
                                            modifier = Modifier
                                                .size(38.dp)
                                                .testTag("player_fullscreen_exit_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.FullscreenExit,
                                                contentDescription = "Exit Fullscreen",
                                                tint = PureWhite,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 8c. Floating "Up Next" Card (thumbnail, episode title, countdown bar, swipe-right to dismiss)
        val remainingSec = if (durationMs > 0L) ((durationMs - currentPositionMs) / 1000).coerceAtLeast(0L) else 999L
        val nextEpObj = remember(effectiveEpisodes, currentEpisodeNumber) {
            val idx = effectiveEpisodes.indexOfFirst { it.episodeNumber == currentEpisodeNumber }
            if (idx in 0 until effectiveEpisodes.size - 1) effectiveEpisodes[idx + 1] else null
        }
        val nextEpLabel = nextEpObj?.let { "Episode ${it.episodeNumber}" } ?: "Episode ${currentEpisodeNumber + 1}"
        val nextEpThumb = nextEpObj?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: defaultThumbnailUrl
        val nextEpTitle = nextEpObj?.title?.takeIf {
            it.isNotBlank() && !it.equals("Episode : ${nextEpObj.episodeNumber}", ignoreCase = true)
        }
        val countdownWindowSec = 20L

        NextEpisodeFloatingCard(
            visible = !isInPipMode && !autoPlayCancelled && !isMovie && onNextEpisode != null &&
                durationMs > 60_000L && remainingSec in 1L..countdownWindowSec,
            seasonTitle = seasonTitle,
            nextEpisodeLabel = nextEpLabel,
            nextEpisodeTitle = nextEpTitle,
            thumbnailUrl = nextEpThumb,
            remainingSeconds = remainingSec,
            countdownWindowSeconds = countdownWindowSec,
            onPlayNow = { onNextEpisode?.invoke() },
            onDismiss = { autoPlayCancelled = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = if (isFullscreen) 76.dp else 46.dp, end = 14.dp)
        )

        // Mini progress line at bottom when controls are hidden in Portrait
        if (!showControls && !isFullscreen && durationMs > 0L) {
            val progressFraction = (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.BottomCenter)
                    .background(themeColor.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .background(themeColor)
                )
            }
        }

        // ==========================================
        // 9. PLAYBACK SETTINGS BOTTOM SHEET (5-TAB DESIGN: SERVERS | QUALITY | AUDIO | SUBTITLES | SPEED)
        // ==========================================
        if (showSettingsSheet) {
            val activeTab = when (settingsSubPage) {
                SettingsSubPage.MAIN, SettingsSubPage.SERVERS, SettingsSubPage.STREAM_SOURCE -> SettingsSubPage.SERVERS
                SettingsSubPage.QUALITY -> SettingsSubPage.QUALITY
                SettingsSubPage.AUDIO -> SettingsSubPage.AUDIO
                SettingsSubPage.SUBTITLES, SettingsSubPage.SUBTITLE_STYLE -> SettingsSubPage.SUBTITLES
                SettingsSubPage.SPEED -> SettingsSubPage.SPEED
            }

            ModalBottomSheet(
                onDismissRequest = {
                    showSettingsSheet = false
                },
                shape = com.example.ui.theme.MaQiDesign.SheetShape,
                containerColor = com.example.ui.theme.MaQiDesign.Surface,
                scrimColor = com.example.ui.theme.MaQiDesign.Scrim,
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 8.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .background(Color.White.copy(alpha = 0.30f), RoundedCornerShape(2.dp))
                    )
                }
            ) {
                // 5-Tab Horizontal Bar: SERVERS | QUALITY | AUDIO | SUBTITLES | SPEED
                val tabs = listOf(
                    "SERVERS" to SettingsSubPage.SERVERS,
                    "QUALITY" to SettingsSubPage.QUALITY,
                    "AUDIO" to SettingsSubPage.AUDIO,
                    "SUBTITLES" to SettingsSubPage.SUBTITLES,
                    "SPEED" to SettingsSubPage.SPEED
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEach { (tabTitle, page) ->
                            val isSelected = activeTab == page
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { settingsSubPage = page }
                                    .padding(top = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = tabTitle,
                                    color = if (isSelected) PureWhite else Color.White.copy(alpha = 0.45f),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    fontFamily = MazzardFontFamily,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.78f)
                                        .height(2.5.dp)
                                        .background(
                                            if (isSelected) themeColor else Color.Transparent,
                                            RoundedCornerShape(2.dp)
                                        )
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.08f),
                        thickness = 1.dp
                    )
                }

                val triggerBackup1080pLoad: () -> Unit = {
                    val loader = currentBackup1080pCallback
                    if (loader != null && !isLoadingBackup1080p) {
                        isLoadingBackup1080p = true
                        playerScope.launch {
                            try {
                                val upgraded = loader()
                                if (upgraded != null && upgraded.url.isNotBlank()) {
                                    val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                    activeStreamLinks = upgraded.streamLinks
                                    activeStreamUrl = upgraded.url
                                    activeStreamHeaders = upgraded.headers
                                    activeSubtitleTracks = upgraded.subtitleTracks
                                    selectedStreamLinkId = upgraded.streamLinks.firstOrNull { it.url == upgraded.url }?.id
                                        ?: upgraded.streamLinks.firstOrNull()?.id
                                    failedStreamLinkIds.clear()
                                    if (upgraded.headers.isNotEmpty()) {
                                        httpDataSourceFactory.setDefaultRequestProperties(upgraded.headers)
                                    }
                                    val bestLink = upgraded.streamLinks.firstOrNull { it.url == upgraded.url }
                                        ?: upgraded.streamLinks.firstOrNull()
                                    val bestQuality = bestLink?.quality ?: "1080p"
                                    val loadedHeight = when {
                                        bestQuality.contains("2160") || bestQuality.contains("4k", ignoreCase = true) -> 2160
                                        bestQuality.contains("1080") -> 1080
                                        bestQuality.contains("720") -> 720
                                        else -> 0
                                    }
                                    if (loadedHeight > 0) {
                                        selectedQualityHeight = loadedHeight
                                        pendingQualityLockHeight = loadedHeight
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                            .setMaxVideoSize(Int.MAX_VALUE, loadedHeight)
                                            .build()
                                    }
                                    exoPlayer.setMediaItem(
                                        buildConfiguredMediaItem(upgraded.url, upgraded.subtitleTracks, bestLink?.type),
                                        resumePos
                                    )
                                    exoPlayer.prepare()
                                    exoPlayer.playWhenReady = true
                                    Toast.makeText(context, "Loaded $bestQuality via MovieBox", Toast.LENGTH_SHORT).show()
                                    showSettingsSheet = false
                                } else {
                                    backup1080pUnavailable = true
                                    Toast.makeText(context, "No 1080p stream found on MovieBox for this title", Toast.LENGTH_SHORT).show()
                                }
                            } catch (_: Exception) {
                                Toast.makeText(context, "Failed to load MovieBox 1080p", Toast.LENGTH_SHORT).show()
                            } finally {
                                isLoadingBackup1080p = false
                            }
                        }
                    }
                }

                when (activeTab) {
                    SettingsSubPage.SERVERS -> {
                        val serverLinks = remember(activeStreamLinks, activeStreamUrl, activeStreamHeaders, activeSubtitleTracks) {
                            activeStreamLinks.ifEmpty {
                                listOf(
                                    com.example.data.extractor.ExtractedStreamLink(
                                        id = "default_0",
                                        name = result.sourceName?.takeIf { it.isNotBlank() } ?: "Direct HD Stream",
                                        quality = "720p",
                                        url = activeStreamUrl,
                                        type = if (activeStreamUrl.contains(".mp4", ignoreCase = true)) "mp4" else "hls",
                                        audio = "Original",
                                        headers = activeStreamHeaders,
                                        subtitles = activeSubtitleTracks
                                    )
                                )
                            }
                        }
                        val hasFullHd = remember(serverLinks) {
                            serverLinks.any {
                                it.quality.contains("1080") ||
                                    it.quality.contains("2160") ||
                                    it.quality.contains("4k", ignoreCase = true)
                            }
                        }

                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 310.dp)
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .padding(bottom = 20.dp)
                        ) {
                            if (externalServers.isNotEmpty() && onSelectExternalServer != null) {
                                items(externalServers) { srv ->
                                    val isSel = srv == selectedExternalServer
                                    ReferenceCheckRow(
                                        label = srv,
                                        isSelected = isSel,
                                        onClick = {
                                            showSettingsSheet = false
                                            if (!isSel) {
                                                onSelectExternalServer(srv)
                                            }
                                        }
                                    )
                                }
                            } else {
                                items(serverLinks) { link ->
                                    val isSelected = selectedStreamLinkId == link.id ||
                                        (selectedStreamLinkId.isNullOrBlank() && link.url == activeStreamUrl)
                                    val hasFailed = failedStreamLinkIds.contains(link.id)
                                    val displayLabel = buildString {
                                        if (hasFailed) append("⚠️ ") else if (isSelected) append("⚡ ")
                                        append(link.name.ifBlank { "${link.quality} • ${link.audio}" })
                                    }
                                    ReferenceCheckRow(
                                        label = displayLabel,
                                        isSelected = isSelected,
                                        onClick = {
                                            selectedStreamLinkId = link.id
                                            failedStreamLinkIds.remove(link.id)
                                            activeStreamUrl = link.url
                                            if (link.headers.isNotEmpty()) {
                                                activeStreamHeaders = link.headers
                                                httpDataSourceFactory.setDefaultRequestProperties(link.headers)
                                            }
                                            val subs = if (link.subtitles.isNotEmpty()) link.subtitles else activeSubtitleTracks
                                            activeSubtitleTracks = subs
                                            val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                            exoPlayer.setMediaItem(buildConfiguredMediaItem(link.url, subs, link.type), resumePos)
                                            exoPlayer.prepare()
                                            exoPlayer.playWhenReady = true
                                            Toast.makeText(context, "Switched to ${link.name}", Toast.LENGTH_SHORT).show()
                                            showSettingsSheet = false
                                        }
                                    )
                                }
                            }

                            if (currentBackup1080pCallback != null && !hasFullHd && !backup1080pUnavailable) {
                                item(key = "load_backup_1080p_action") {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(themeColor.copy(alpha = 0.16f))
                                            .testTag("load_moviebox_1080p_button")
                                            .clickable(enabled = !isLoadingBackup1080p) { triggerBackup1080pLoad() }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (isLoadingBackup1080p) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = themeColor
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.HighQuality,
                                                contentDescription = null,
                                                tint = themeColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Text(
                                            text = if (isLoadingBackup1080p) "Checking MovieBox for 1080p..." else "Load 1080p (MovieBox)",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsSubPage.QUALITY -> {
                        val qualities = remember(availableQualities, activeStreamLinks) {
                            val mapByHeight = linkedMapOf<Int, VideoQualityOption>()
                            mapByHeight[0] = VideoQualityOption("Auto (Recommended)", 0)
                            for (q in availableQualities) {
                                if (q.height > 0) mapByHeight[q.height] = q
                            }
                            for (link in activeStreamLinks) {
                                val h = when {
                                    link.quality.contains("2160") || link.quality.contains("4k", ignoreCase = true) -> 2160
                                    link.quality.contains("1080") -> 1080
                                    link.quality.contains("720") -> 720
                                    link.quality.contains("480") -> 480
                                    link.quality.contains("360") -> 360
                                    else -> 0
                                }
                                if (h > 0 && !mapByHeight.containsKey(h)) {
                                    mapByHeight[h] = VideoQualityOption("${h}p", h)
                                }
                            }
                            if (mapByHeight.size <= 1) {
                                mapByHeight[1080] = VideoQualityOption("1080p", 1080)
                                mapByHeight[720] = VideoQualityOption("720p", 720)
                                mapByHeight[480] = VideoQualityOption("480p", 480)
                            }
                            listOf(mapByHeight[0]!!) + mapByHeight.values.filter { it.height > 0 }.sortedByDescending { it.height }
                        }

                        val hasFullHdInQualities = qualities.any { it.height >= 1080 }
                        val showQualityBackup1080p = currentBackup1080pCallback != null &&
                            !hasFullHdInQualities &&
                            !backup1080pUnavailable

                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .padding(bottom = 20.dp)
                        ) {
                            if (showQualityBackup1080p) {
                                item(key = "quality_backup_1080p_action") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(themeColor.copy(alpha = 0.16f))
                                            .testTag("quality_moviebox_1080p_button")
                                            .clickable(enabled = !isLoadingBackup1080p) { triggerBackup1080pLoad() }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (isLoadingBackup1080p) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = themeColor
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.HighQuality,
                                                contentDescription = null,
                                                tint = themeColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isLoadingBackup1080p) "Checking Mochi for 1080p..." else "1080p (Mochi HD)",
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "Castle max is 720p • Tap to switch to real Full HD",
                                                color = Color.White.copy(alpha = 0.65f),
                                                fontSize = 11.5.sp
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                            }
                            items(qualities) { q ->
                                val label = when {
                                    q.height == 0 && activeDetectedHeight > 0 -> "Auto (${activeDetectedHeight}p)"
                                    q.height == 0 -> "Auto (Recommended)"
                                    q.bitrate >= 1_000_000 -> "${q.label} • ${String.format(Locale.US, "%.1f Mbps", q.bitrate / 1_000_000.0)}"
                                    q.bitrate >= 100_000 -> "${q.label} • ${q.bitrate / 1000} kbps"
                                    else -> q.label
                                }
                                ReferenceCheckRow(
                                    label = label,
                                    isSelected = selectedQualityHeight == q.height,
                                    onClick = {
                                        selectedQualityHeight = q.height
                                        val params = exoPlayer.trackSelectionParameters.buildUpon()
                                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                        if (q.height == 0) {
                                            pendingQualityLockHeight = 0
                                            params.clearVideoSizeConstraints()
                                            exoPlayer.trackSelectionParameters = params.build()
                                        } else {
                                            // If activeStreamLinks has a dedicated stream for this resolution,
                                            // switch to it seamlessly and lock the exact height once its tracks load.
                                            val matchingLink = activeStreamLinks.firstOrNull {
                                                it.quality.contains(q.height.toString()) && !failedStreamLinkIds.contains(it.id)
                                            }
                                            if (matchingLink != null && matchingLink.id != selectedStreamLinkId) {
                                                pendingQualityLockHeight = q.height
                                                params.setMaxVideoSize(Int.MAX_VALUE, q.height)
                                                exoPlayer.trackSelectionParameters = params.build()
                                                selectedStreamLinkId = matchingLink.id
                                                activeStreamUrl = matchingLink.url
                                                activeStreamHeaders = matchingLink.headers.ifEmpty { activeStreamHeaders }
                                                val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                                if (matchingLink.headers.isNotEmpty()) {
                                                    httpDataSourceFactory.setDefaultRequestProperties(matchingLink.headers)
                                                }
                                                val subs = if (matchingLink.subtitles.isNotEmpty()) matchingLink.subtitles else activeSubtitleTracks
                                                exoPlayer.setMediaItem(buildConfiguredMediaItem(matchingLink.url, subs, matchingLink.type), resumePos)
                                                exoPlayer.prepare()
                                                exoPlayer.playWhenReady = true
                                            } else {
                                                // Lock the highest-bitrate supported track matching q.height in current manifest (DASH/HLS)
                                                var bestGroup: androidx.media3.common.TrackGroup? = null
                                                var bestIndex = -1
                                                var bestBitrate = -1
                                                for (g in exoPlayer.currentTracks.groups) {
                                                    if (g.type != C.TRACK_TYPE_VIDEO) continue
                                                    val mtg = g.mediaTrackGroup
                                                    for (i in 0 until mtg.length) {
                                                        val fmt = mtg.getFormat(i)
                                                        if (fmt.height == q.height && g.isTrackSupported(i)) {
                                                            val br = fmt.bitrate.coerceAtLeast(0)
                                                            if (br > bestBitrate) {
                                                                bestBitrate = br
                                                                bestGroup = mtg
                                                                bestIndex = i
                                                            }
                                                        }
                                                    }
                                                }
                                                if (bestGroup != null && bestIndex >= 0) {
                                                    pendingQualityLockHeight = 0
                                                    params.setOverrideForType(TrackSelectionOverride(bestGroup, listOf(bestIndex)))
                                                } else {
                                                    pendingQualityLockHeight = q.height
                                                }
                                                params.setMaxVideoSize(Int.MAX_VALUE, q.height)
                                                exoPlayer.trackSelectionParameters = params.build()
                                            }
                                        }
                                        showSettingsSheet = false
                                    }
                                )
                            }
                        }
                    }

                    SettingsSubPage.SPEED -> {
                        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .padding(bottom = 20.dp)
                        ) {
                            items(speeds) { spd ->
                                val label = if (spd == 1.0f) "1.0x (Normal)" else "${spd}x"
                                ReferenceCheckRow(
                                    label = label,
                                    isSelected = selectedSpeed == spd,
                                    onClick = {
                                        selectedSpeed = spd
                                        exoPlayer.setPlaybackSpeed(spd)
                                        showSettingsSheet = false
                                    }
                                )
                            }
                        }
                    }

                    SettingsSubPage.AUDIO -> {
                        val activeAudioLabel = result.streamLinks
                            .firstOrNull { it.id == selectedStreamLinkId || it.url == result.url }
                            ?.audio?.takeIf { it.isNotBlank() }
                            ?: "Original Audio"
                        val hasMultipleDubs = audioDubs.size > 1 && onSelectAudioDub != null
                        val audioOptions = if (availableAudioTracks.isNotEmpty()) {
                            availableAudioTracks
                        } else {
                            listOf(
                                MediaTrackOption("default", "$activeAudioLabel (Single Track)", "und", 0, 0, true)
                            )
                        }

                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .padding(bottom = 20.dp)
                        ) {
                            if (hasMultipleDubs) {
                                item(key = "audio_dubs_header") {
                                    Text(
                                        text = "AUDIO LANGUAGE",
                                        color = Color.White.copy(alpha = 0.50f),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily,
                                        letterSpacing = 0.8.sp,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                    )
                                }
                                items(
                                    items = audioDubs,
                                    key = { dub -> "dub_${dub.subjectId}_${dub.language}" }
                                ) { dub ->
                                    val isSel = if (selectedAudioDubSubjectId.isNotBlank()) {
                                        dub.subjectId == selectedAudioDubSubjectId
                                    } else {
                                        activeAudioLabel.contains(dub.language, ignoreCase = true)
                                    }
                                    val dubLabel = dub.language.ifBlank { "Original" }
                                    val safeTag = dubLabel.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                                    ReferenceCheckRow(
                                        label = dubLabel,
                                        isSelected = isSel,
                                        modifier = Modifier.testTag("player_audio_dub_$safeTag"),
                                        onClick = {
                                            showSettingsSheet = false
                                            if (!isSel) {
                                                onProgressUpdate?.invoke(
                                                    (exoPlayer.currentPosition / 1000L).toInt().coerceAtLeast(0),
                                                    (exoPlayer.duration / 1000L).toInt().coerceAtLeast(0)
                                                )
                                                exoPlayer.pause()
                                                onSelectAudioDub?.invoke(dub)
                                            }
                                        }
                                    )
                                }

                                if (availableAudioTracks.size > 1) {
                                    item(key = "embedded_audio_divider") {
                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.08f),
                                            thickness = 1.dp,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                        Text(
                                            text = "STREAM TRACK",
                                            color = Color.White.copy(alpha = 0.50f),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MazzardFontFamily,
                                            letterSpacing = 0.8.sp,
                                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                                        )
                                    }
                                    items(
                                        items = audioOptions,
                                        key = { "emb_${it.id}_${it.groupIndex}_${it.trackIndex}" }
                                    ) { audio ->
                                        val isSel = (selectedAudioTrackId == audio.id) ||
                                            (selectedAudioTrackId == null && audio.isSelected)
                                        ReferenceCheckRow(
                                            label = audio.label,
                                            isSelected = isSel,
                                            onClick = {
                                                selectedAudioTrackId = audio.id
                                                val params = exoPlayer.trackSelectionParameters.buildUpon()
                                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                                val currentGroups = exoPlayer.currentTracks.groups
                                                if (audio.groupIndex in 0 until currentGroups.size) {
                                                    val targetGroup = currentGroups[audio.groupIndex].mediaTrackGroup
                                                    if (audio.trackIndex in 0 until targetGroup.length) {
                                                        params.setOverrideForType(
                                                            TrackSelectionOverride(targetGroup, listOf(audio.trackIndex))
                                                        )
                                                    }
                                                }
                                                if (!audio.language.isNullOrBlank()) {
                                                    params.setPreferredAudioLanguage(audio.language)
                                                }
                                                exoPlayer.trackSelectionParameters = params.build()
                                                showSettingsSheet = false
                                            }
                                        )
                                    }
                                }
                            } else {
                                items(audioOptions) { audio ->
                                    val isSel = (selectedAudioTrackId == audio.id) ||
                                        (selectedAudioTrackId == null && audio.isSelected)
                                    ReferenceCheckRow(
                                        label = audio.label,
                                        isSelected = isSel,
                                        onClick = {
                                            selectedAudioTrackId = audio.id
                                            val params = exoPlayer.trackSelectionParameters.buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                            val currentGroups = exoPlayer.currentTracks.groups
                                            if (audio.groupIndex in 0 until currentGroups.size) {
                                                val targetGroup = currentGroups[audio.groupIndex].mediaTrackGroup
                                                if (audio.trackIndex in 0 until targetGroup.length) {
                                                    params.setOverrideForType(
                                                        TrackSelectionOverride(targetGroup, listOf(audio.trackIndex))
                                                    )
                                                }
                                            }
                                            if (!audio.language.isNullOrBlank()) {
                                                params.setPreferredAudioLanguage(audio.language)
                                            }
                                            exoPlayer.trackSelectionParameters = params.build()

                                            // Also check if another direct stream in result.streamLinks matches this audio language
                                            if (availableAudioTracks.size <= 1) {
                                                val matchingAudioLink = result.streamLinks.firstOrNull {
                                                    it.audio.contains(audio.label, ignoreCase = true) && !failedStreamLinkIds.contains(it.id)
                                                }
                                                if (matchingAudioLink != null && matchingAudioLink.id != selectedStreamLinkId) {
                                                    selectedStreamLinkId = matchingAudioLink.id
                                                    val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                                    if (matchingAudioLink.headers.isNotEmpty()) {
                                                        httpDataSourceFactory.setDefaultRequestProperties(matchingAudioLink.headers)
                                                    }
                                                    val subs = if (matchingAudioLink.subtitles.isNotEmpty()) matchingAudioLink.subtitles else result.subtitleTracks
                                                    exoPlayer.setMediaItem(buildConfiguredMediaItem(matchingAudioLink.url, subs, matchingAudioLink.type), resumePos)
                                                    exoPlayer.prepare()
                                                    exoPlayer.playWhenReady = true
                                                }
                                            }
                                            showSettingsSheet = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    SettingsSubPage.SUBTITLES -> {
                        // Combine ExoPlayer's parsed C.TRACK_TYPE_TEXT tracks with result.subtitleTracks fallback
                        val subOptions = remember(availableSubtitleTracks, result.subtitleTracks) {
                            if (availableSubtitleTracks.isNotEmpty()) {
                                availableSubtitleTracks
                            } else {
                                result.subtitleTracks.mapIndexed { idx, sub ->
                                    MediaTrackOption(
                                        id = "ext_sub_$idx",
                                        label = sub.lang.ifBlank { "Subtitle ${idx + 1}" },
                                        language = sub.lang,
                                        groupIndex = -1,
                                        trackIndex = idx,
                                        isSelected = sub.isDefault || idx == 0
                                    )
                                }
                            }
                        }

                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .padding(bottom = 20.dp)
                        ) {
                            item {
                                val isOffSelected = selectedSubtitleTrackId == "off" ||
                                    (selectedSubtitleTrackId == null && subOptions.none { it.isSelected })
                                ReferenceCheckRow(
                                    label = "Off",
                                    isSelected = isOffSelected,
                                    onClick = {
                                        selectedSubtitleTrackId = "off"
                                        val params = exoPlayer.trackSelectionParameters.buildUpon()
                                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                            .build()
                                        exoPlayer.trackSelectionParameters = params
                                        showSettingsSheet = false
                                    }
                                )
                            }

                            items(subOptions) { sub ->
                                val isSel = (selectedSubtitleTrackId == sub.id) ||
                                    (selectedSubtitleTrackId == null && sub.isSelected)
                                ReferenceCheckRow(
                                    label = sub.language?.ifBlank { sub.label } ?: sub.label,
                                    isSelected = isSel,
                                    onClick = {
                                        selectedSubtitleTrackId = sub.id
                                        val params = exoPlayer.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                        val currentGroups = exoPlayer.currentTracks.groups
                                        if (sub.groupIndex in 0 until currentGroups.size) {
                                            val targetGroup = currentGroups[sub.groupIndex].mediaTrackGroup
                                            if (sub.trackIndex in 0 until targetGroup.length) {
                                                params.setOverrideForType(
                                                    TrackSelectionOverride(targetGroup, listOf(sub.trackIndex))
                                                )
                                            }
                                        } else if (!sub.language.isNullOrBlank()) {
                                            params.setPreferredTextLanguage(sub.language)
                                        }
                                        exoPlayer.trackSelectionParameters = params.build()
                                        showSettingsSheet = false
                                    }
                                )
                            }
                        }
                    }

                    else -> {}
                }
            }
        }

        // ==========================================
        // 10. EPISODES DRAWER (Side Panel in Fullscreen, Bottom Sheet in Portrait)
        // ==========================================
        if (showEpisodesDrawer) {
            if (isFullscreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.50f))
                        .clickable { showEpisodesDrawer = false }
                ) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(320.dp)
                            .clickable(enabled = false) {},
                        color = Color(0xF212141E),
                        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Episodes",
                                        color = PureWhite,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Text(
                                        text = seasonTitle,
                                        color = Color.White.copy(alpha = 0.60f),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                IconButton(onClick = { showEpisodesDrawer = false }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = PureWhite)
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            androidx.compose.foundation.lazy.LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(effectiveEpisodes) { ep ->
                                    val isSelected = ep.episodeNumber == currentEpisodeNumber
                                    EpisodeSideDrawerCard(
                                        episode = ep,
                                        isSelected = isSelected,
                                        defaultThumbnailUrl = defaultThumbnailUrl,
                                        themeColor = themeColor,
                                        onClick = {
                                            showEpisodesDrawer = false
                                            onSelectEpisode?.invoke(ep.episodeNumber)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                ModalBottomSheet(
                    onDismissRequest = { showEpisodesDrawer = false },
                    containerColor = com.example.ui.theme.MaQiDesign.Surface,
                    scrimColor = com.example.ui.theme.MaQiDesign.Scrim,
                    shape = com.example.ui.theme.MaQiDesign.SheetShape,
                    dragHandle = { com.example.ui.theme.MaQiSheetDragHandle() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Episodes",
                                    color = PureWhite,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                                Text(
                                    text = seasonTitle,
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 13.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }

                            IconButton(
                                onClick = { showEpisodesDrawer = false },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(effectiveEpisodes) { ep ->
                                val isSelected = ep.episodeNumber == currentEpisodeNumber
                                EpisodeCardItem(
                                    episode = ep,
                                    isSelected = isSelected,
                                    defaultThumbnailUrl = defaultThumbnailUrl,
                                    onClick = {
                                        showEpisodesDrawer = false
                                        onSelectEpisode?.invoke(ep.episodeNumber)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ==========================================
        // 11. PLAYBACK ERROR CARD
        // ==========================================
        var showBrokenStreamReportDialog by remember { mutableStateOf(false) }
        if (errorMessage != null) {
            val formattedPlaybackError = remember(errorMessage) {
                com.example.ui.components.AppErrorFormatter.fromRawMessage(errorMessage, "playback")
            }
            val accentColor = com.example.ui.components.AppErrorFormatter.accentColorFor(formattedPlaybackError.category)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF151622),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.40f)),
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .align(Alignment.Center)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(accentColor.copy(alpha = 0.16f), CircleShape)
                            .border(1.dp, accentColor.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = com.example.ui.components.AppErrorFormatter.iconFor(formattedPlaybackError.category),
                            contentDescription = formattedPlaybackError.title,
                            tint = accentColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = formattedPlaybackError.title,
                        color = PureWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = formattedPlaybackError.message,
                        color = Color.White.copy(alpha = 0.74f),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = MazzardFontFamily
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = formattedPlaybackError.suggestion,
                        color = Color.White.copy(alpha = 0.50f),
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = MazzardFontFamily
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                isBuffering = true
                                val resumePos = currentPositionMs.takeIf { it > 0L }
                                    ?: exoPlayer.currentPosition.coerceAtLeast(0L)
                                failedStreamLinkIds.clear()
                                selectedStreamLinkId = activeStreamLinks.firstOrNull { it.url == activeStreamUrl }?.id
                                    ?: activeStreamLinks.firstOrNull()?.id
                                if (activeStreamHeaders.isNotEmpty()) {
                                    httpDataSourceFactory.setDefaultRequestProperties(activeStreamHeaders)
                                }
                                val retryType = activeStreamLinks.firstOrNull { it.url == activeStreamUrl }?.type
                                exoPlayer.setMediaItem(
                                    buildConfiguredMediaItem(activeStreamUrl, activeSubtitleTracks, retryType),
                                    resumePos
                                )
                                exoPlayer.prepare()
                                exoPlayer.play()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
                        ) {
                            Text("Retry", color = PureWhite, fontFamily = MazzardFontFamily)
                        }

                        Button(
                            onClick = {
                                errorMessage = null
                                exoPlayer.stop()
                                onBackClick()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))
                        ) {
                            Text("Exit", color = PureWhite, fontWeight = FontWeight.Bold, fontFamily = MazzardFontFamily)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(
                        onClick = { showBrokenStreamReportDialog = true },
                        modifier = Modifier.testTag("player_report_broken_stream_btn")
                    ) {
                        Text(
                            text = "Report Broken Stream",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
        if (showBrokenStreamReportDialog) {
            com.example.ui.components.ReportRequestDialog(
                initialKind = "broken_stream",
                initialTitle = title,
                mediaType = if (isMovie) "movie" else "tv",
                episode = if (!isMovie) currentEpisodeNumber else null,
                serverName = selectedExternalServer.ifBlank { result.sourceName },
                onDismiss = { showBrokenStreamReportDialog = false },
                onSubmitted = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }
}

@Composable
private fun ReferenceSettingsRow(
    icon: ImageVector,
    title: String,
    currentValue: String,
    onClick: () -> Unit
) {
    val themeColor = LocalThemeColor.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = themeColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = title,
                color = PureWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = MazzardFontFamily
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = currentValue,
                color = themeColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.50f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ReferenceCheckRow(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val themeColor = LocalThemeColor.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (isSelected) themeColor else PureWhite,
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontFamily = MazzardFontFamily
        )

        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Selected",
                tint = themeColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EpisodeCardItem(
    episode: PlayerEpisodeItem,
    isSelected: Boolean,
    defaultThumbnailUrl: String?,
    onClick: () -> Unit
) {
    val themeColor = LocalThemeColor.current
    Column(
        modifier = Modifier
            .width(180.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF202028))
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) themeColor else Color.White.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                )
        ) {
            val thumb = episode.thumbnailUrl ?: defaultThumbnailUrl
            if (!thumb.isNullOrBlank()) {
                AsyncImage(
                    model = thumb,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.60f))
                        )
                    )
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = episode.title,
            color = if (isSelected) themeColor else PureWhite,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = episode.subtitle,
            color = Color.White.copy(alpha = 0.60f),
            fontSize = 11.5.sp,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EpisodeSideDrawerCard(
    episode: PlayerEpisodeItem,
    isSelected: Boolean,
    defaultThumbnailUrl: String?,
    themeColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) themeColor.copy(alpha = 0.20f) else Color(0xFF1E202C))
            .border(
                width = 1.dp,
                color = if (isSelected) themeColor else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(88.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF282A38))
        ) {
            val thumb = episode.thumbnailUrl ?: defaultThumbnailUrl
            if (!thumb.isNullOrBlank()) {
                AsyncImage(
                    model = thumb,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.40f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Playing",
                        tint = themeColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.title,
                color = if (isSelected) themeColor else PureWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = episode.subtitle,
                color = Color.White.copy(alpha = 0.60f),
                fontSize = 11.sp,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MaQiVerticalGestureBar(
    valueFraction: Float,
    accentColor: Color = LocalThemeColor.current,
    maxFraction: Float = 1f,
    showPercentSuffix: Boolean = false,
    modifier: Modifier = Modifier
) {
    val safeMax = maxFraction.coerceAtLeast(1f)
    val clampedValue = valueFraction.coerceIn(0f, safeMax)
    val fillRatio = (clampedValue / safeMax).coerceIn(0f, 1f)
    val displayPct = (clampedValue * 100f).toInt()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(
            text = if (showPercentSuffix) "$displayPct%" else "$displayPct",
            color = PureWhite,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.8f),
                    offset = Offset(0f, 2f),
                    blurRadius = 6f
                )
            )
        )

        Box(
            modifier = Modifier
                .width(6.dp)
                .height(104.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.28f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fillRatio)
                    .background(accentColor, RoundedCornerShape(999.dp))
            )
            // Subtle 100% normal-volume marker notch when volume boost range (> 100%) is active
            if (safeMax > 1.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(1.5.dp)
                        .background(Color.Black.copy(alpha = 0.55f))
                )
            }
        }
    }
}

@Composable
private fun MaQiPlayerTimeline(
    currentPositionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    onSeekTo: (Long) -> Unit,
    enabled: Boolean = true,
    accentColor: Color = LocalThemeColor.current,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val currentFraction = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isDragging) dragFraction else currentFraction
    val bufferedFraction = (bufferedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val animatedTrackHeight by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 6.dp,
        animationSpec = tween(durationMillis = 150),
        label = "maqiTimelineThickness"
    )

    val playedGradient = remember(accentColor) {
        Brush.horizontalGradient(
            listOf(
                accentColor,
                accentColor.copy(alpha = 0.85f)
            )
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(safeDuration) {
                            detectTapGestures(
                                onPress = { offset ->
                                    val width = size.width.toFloat()
                                    if (width > 0f) {
                                        val fraction = (offset.x / width).coerceIn(0f, 1f)
                                        isDragging = true
                                        dragFraction = fraction
                                        val released = tryAwaitRelease()
                                        isDragging = false
                                        if (released) {
                                            onSeekTo((fraction * safeDuration).toLong())
                                        }
                                    }
                                }
                            )
                        }
                        .pointerInput(safeDuration) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    val width = size.width.toFloat()
                                    if (width > 0f) {
                                        isDragging = true
                                        dragFraction = (offset.x / width).coerceIn(0f, 1f)
                                    }
                                },
                                onDragEnd = {
                                    isDragging = false
                                    onSeekTo((dragFraction * safeDuration).toLong())
                                },
                                onDragCancel = {
                                    isDragging = false
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val width = size.width.toFloat()
                                    if (width > 0f) {
                                        dragFraction = (change.position.x / width).coerceIn(0f, 1f)
                                    }
                                }
                            )
                        }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val trackHeightPx = animatedTrackHeight.toPx()
            val cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

            // 1. Background inactive pill track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.30f),
                topLeft = Offset(0f, centerY - trackHeightPx / 2f),
                size = Size(size.width, trackHeightPx),
                cornerRadius = cornerRadius
            )

            // 2. Buffered pill track
            val bufferedWidth = (size.width * bufferedFraction).coerceIn(0f, size.width)
            if (bufferedWidth > 0f) {
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.35f),
                    topLeft = Offset(0f, centerY - trackHeightPx / 2f),
                    size = Size(bufferedWidth, trackHeightPx),
                    cornerRadius = cornerRadius
                )
            }

            // 3. Played pill track (Nuvio gradient) + Signature Glowing Thumb Dot
            val playedWidth = (size.width * displayFraction).coerceIn(0f, size.width)
            if (playedWidth > 0f) {
                drawRoundRect(
                    brush = playedGradient,
                    topLeft = Offset(0f, centerY - trackHeightPx / 2f),
                    size = Size(playedWidth, trackHeightPx),
                    cornerRadius = cornerRadius
                )
            }

            if (enabled) {
                val thumbRadius = if (isDragging) 7.dp.toPx() else 5.dp.toPx()
                val thumbX = playedWidth.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                if (isDragging) {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.32f),
                        radius = thumbRadius * 1.75f,
                        center = Offset(thumbX, centerY)
                    )
                }
                drawCircle(
                    color = PureWhite,
                    radius = thumbRadius,
                    center = Offset(thumbX, centerY)
                )
                drawCircle(
                    color = accentColor,
                    radius = thumbRadius * 0.65f,
                    center = Offset(thumbX, centerY)
                )
            }
        }
    }
}

