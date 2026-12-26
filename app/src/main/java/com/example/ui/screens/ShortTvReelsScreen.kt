package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.extractor.ExtractResult
import com.example.data.extractor.ExtractedSubtitleTrack
import com.example.data.local.AnimeEntity
import com.example.data.model.Anime
import com.example.data.moviebox.MovieBoxCatalogBridge
import com.example.data.moviebox.MovieBoxClient
import com.example.data.moviebox.MovieBoxDetail
import com.example.data.moviebox.MovieBoxStreamBridge
import com.example.data.moviebox.MovieBoxSubject
import com.example.ui.components.MaQiToaster
import com.example.ui.theme.rememberHapticFeedback
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Full-screen vertical Reels / YouTube Shorts player for ShortTV mini-dramas:
 * - VerticalPager swipe up/down across ShortTV titles with background pre-fetching
 * - Instant episodic playback (Ep 1..N) with auto-advance on completion
 * - Interactive bottom scrubber, tap Play/Pause, double-tap +/-5s seek, Episodes grid sheet
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortTvReelsScreen(
    feedItems: List<Anime>,
    initialIndex: Int = 0,
    watchlist: List<AnimeEntity> = emptyList(),
    onToggleWatchlist: (Anime) -> Unit = {},
    onLoadMoreShortTv: () -> Unit = {},
    onProgressSave: (Anime, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val triggerHaptic = rememberHapticFeedback()

    val safeItems = remember(feedItems) { feedItems.distinctBy { it.id } }
    if (safeItems.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val safeInitialIndex = initialIndex.coerceIn(0, (safeItems.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitialIndex,
        pageCount = { safeItems.size }
    )

    BackHandler { onClose() }

    val activity = remember(context) { context.findActivityForReels() }
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val exoPlayer = remember {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8_000, 32_000, 600, 1_200)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true
                )
                playWhenReady = true
            }
    }

    var isMuted by remember { mutableStateOf(false) }
    var isUserPaused by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableFloatStateOf(0f) }

    var centerOverlayIcon by remember { mutableStateOf<ImageVector?>(null) }
    var seekBurstLabel by remember { mutableStateOf<String?>(null) }
    var showEpisodeSheet by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }

    val detailCache = remember { mutableStateMapOf<Int, MovieBoxDetail>() }
    val streamCache = remember { mutableStateMapOf<Pair<Int, Int>, ExtractResult>() }
    val episodeErrors = remember { mutableStateMapOf<Pair<Int, Int>, String>() }
    val currentEpisodeByItem = remember { mutableStateMapOf<Int, Int>() }

    val settledIndex = pagerState.settledPage.coerceIn(0, safeItems.lastIndex)
    val activeAnime = safeItems[settledIndex]
    val activeEp = currentEpisodeByItem[activeAnime.id] ?: 1
    val activeDetail = detailCache[activeAnime.id]
    val maxEpisodes = remember(activeDetail, activeAnime) {
        (activeDetail?.seasons?.firstOrNull()?.maxEpisodes ?: activeAnime.episodes ?: 1).coerceAtLeast(1)
    }

    // Trigger load-more when user approaches end of ShortTV Reels feed
    LaunchedEffect(settledIndex, safeItems.size) {
        if (settledIndex >= safeItems.size - 3) {
            onLoadMoreShortTv()
        }
    }

    // Keep ExoPlayer mute synced
    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    // Pause/resume cleanly with lifecycle (never re-key DisposableEffect on page/episode or it releases exoPlayer!)
    val currentEpisodeKey by rememberUpdatedState(activeAnime.id to activeEp)
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> {
                    if (!isUserPaused &&
                        episodeErrors[currentEpisodeKey] == null &&
                        exoPlayer.playbackState != Player.STATE_ENDED
                    ) {
                        exoPlayer.play()
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                exoPlayer.stop()
                exoPlayer.release()
            } catch (_: Exception) {}
        }
    }

    // Player listener (buffering, completion -> auto-next episode or loop, errors)
    DisposableEffect(exoPlayer, activeAnime.id, activeEp, maxEpisodes) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (activeEp < maxEpisodes) {
                        val nextEp = activeEp + 1
                        currentEpisodeByItem[activeAnime.id] = nextEp
                        MaQiToaster.info("Playing Ep $nextEp / $maxEpisodes")
                    } else {
                        exoPlayer.seekTo(0L)
                        exoPlayer.playWhenReady = true
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                episodeErrors[activeAnime.id to activeEp] = "Unable to stream Episode $activeEp. Tap Retry."
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    // Poll player position smoothly + save watch progress periodically
    LaunchedEffect(exoPlayer, activeAnime.id, activeEp) {
        var tick = 0
        while (true) {
            if (!isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val d = exoPlayer.duration
                if (d > 0L) durationMs = d
            }
            tick++
            if (tick % 10 == 0 && durationMs > 0L) {
                onProgressSave(
                    activeAnime,
                    activeEp,
                    (currentPosMs / 1000L).toInt(),
                    (durationMs / 1000L).toInt()
                )
            }
            delay(300L)
        }
    }

    // Reset pause/scrubber state when switching Reels cards
    LaunchedEffect(activeAnime.id) {
        isUserPaused = false
        currentPosMs = 0L
        durationMs = 0L
    }

    // Fade out center Play/Pause burst & double-tap seek feedback
    LaunchedEffect(centerOverlayIcon) {
        if (centerOverlayIcon != null) {
            delay(650L)
            centerOverlayIcon = null
        }
    }
    LaunchedEffect(seekBurstLabel) {
        if (seekBurstLabel != null) {
            delay(650L)
            seekBurstLabel = null
        }
    }

    // Load active ShortTV detail + stream, AND pre-fetch next card in background
    LaunchedEffect(activeAnime.id, activeEp, retryNonce) {
        val key = activeAnime.id to activeEp
        isBuffering = true
        episodeErrors.remove(key)
        exoPlayer.pause()

        // 1. Ensure detail (for exact maxEpisodes count)
        if (!com.example.data.castle.CastleCatalogBridge.isCastleId(activeAnime.id) &&
            !detailCache.containsKey(activeAnime.id)
        ) {
            launch {
                val subj = MovieBoxCatalogBridge.resolve(activeAnime.id) ?: MovieBoxSubject(
                    subjectId = activeAnime.rawId.orEmpty(),
                    detailPath = activeAnime.title.native.orEmpty(),
                    title = activeAnime.displayTitle,
                    posterUrl = activeAnime.coverImage.displayImage,
                    subjectType = 7
                )
                if (subj.subjectId.isNotBlank() || subj.detailPath.isNotBlank()) {
                    MovieBoxClient.fetchDetail(subj).onSuccess { det ->
                        MovieBoxCatalogBridge.cacheDetail(activeAnime.id, det)
                        detailCache[activeAnime.id] = det
                    }
                }
            }
        }

        // 2. Resolve playable ExtractResult for (activeAnime, activeEp)
        var resolved = streamCache[key]
        if (resolved == null) {
            resolved = withContext(Dispatchers.IO) {
                com.example.data.castle.CastleStreamBridge.resolveWithAutoBackup(
                    localId = activeAnime.id,
                    anime = activeAnime,
                    titleFallback = activeAnime.displayTitle,
                    seasonNumber = 1,
                    episodeNumber = activeEp
                )
            }
            if (resolved != null) {
                streamCache[key] = resolved
            }
        }

        if (resolved != null && resolved.url.isNotBlank()) {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(8_000)
                .setReadTimeoutMs(12_000)
                .setUserAgent(
                    resolved.headers["User-Agent"]
                        ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                .setDefaultRequestProperties(resolved.headers)

            val mediaSourceFactory = DefaultMediaSourceFactory(
                DefaultDataSource.Factory(context, httpFactory)
            )
            val resolvedStreamType = resolved.streamLinks.firstOrNull { it.url == resolved.url }?.type
            val mediaItem = buildReelsMediaItem(resolved.url, resolved.subtitleTracks, resolvedStreamType)
            exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = !isUserPaused
        } else {
            isBuffering = false
            episodeErrors[key] = "Stream unavailable for Episode $activeEp."
        }

        // 3. Background pre-fetch next ShortTV card's Episode 1 for snappy swipe-up
        val nextItem = safeItems.getOrNull(settledIndex + 1)
        if (nextItem != null) {
            val nextEp = currentEpisodeByItem[nextItem.id] ?: 1
            val nextKey = nextItem.id to nextEp
            if (!streamCache.containsKey(nextKey)) {
                launch(Dispatchers.IO) {
                    val pre = com.example.data.castle.CastleStreamBridge.resolveWithAutoBackup(
                        localId = nextItem.id,
                        anime = nextItem,
                        titleFallback = nextItem.displayTitle,
                        seasonNumber = 1,
                        episodeNumber = nextEp
                    )
                    if (pre != null) {
                        streamCache[nextKey] = pre
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("short_tv_reels_screen")
    ) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = safeItems[page]
            val itemEp = currentEpisodeByItem[item.id] ?: 1
            val itemDetail = detailCache[item.id]
            val itemMaxEp = (itemDetail?.seasons?.firstOrNull()?.maxEpisodes ?: item.episodes ?: 1).coerceAtLeast(1)
            val isSettledActive = page == settledIndex
            val itemStream = streamCache[item.id to itemEp]
            val itemError = episodeErrors[item.id to itemEp]
            val isSaved = watchlist.any { it.id == item.id }
            var descExpanded by remember(item.id) { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(isSettledActive) {
                        if (!isSettledActive) return@pointerInput
                        detectTapGestures(
                            onTap = {
                                if (isPlaying) {
                                    isUserPaused = true
                                    exoPlayer.pause()
                                    centerOverlayIcon = Icons.Default.Pause
                                } else {
                                    isUserPaused = false
                                    exoPlayer.play()
                                    centerOverlayIcon = Icons.Default.PlayArrow
                                }
                            },
                            onDoubleTap = { offset ->
                                val total = exoPlayer.duration.coerceAtLeast(0L)
                                if (total > 0L) {
                                    val deltaMs = if (offset.x < size.width / 2f) -5_000L else 5_000L
                                    val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, total)
                                    exoPlayer.seekTo(target)
                                    currentPosMs = target
                                    seekBurstLabel = if (deltaMs > 0) "+5s" else "-5s"
                                }
                            }
                        )
                    }
            ) {
                // Poster backdrop (visible while loading / on adjacent off-screen pages)
                AsyncImage(
                    model = item.coverImage.displayImage,
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )

                // Dim poster slightly before video frames start
                if (!isSettledActive || isBuffering || itemError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = if (isSettledActive && !isBuffering && itemError == null) 0f else 0.35f))
                    )
                }

                // Active ExoPlayer surface ONLY on settled page
                if (isSettledActive && itemError == null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT
                                )
                                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                setKeepContentOnPlayerReset(false)
                            }
                        },
                        update = { view ->
                            if (view.player !== exoPlayer) {
                                view.player = exoPlayer
                            }
                            view.resizeMode = resizeMode
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Top & Bottom readability gradients
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Black.copy(alpha = 0.92f)
                                )
                            )
                        )
                )

                // Buffering spinner or error card
                if (isSettledActive && isBuffering && itemError == null) {
                    CircularProgressIndicator(
                        color = themeColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier
                            .size(40.dp)
                            .align(Alignment.Center)
                    )
                }

                if (isSettledActive && itemError != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xCC12141B),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                        ) {
                            Text(
                                text = itemError,
                                color = PureWhite,
                                fontSize = 13.sp,
                                fontFamily = MazzardFontFamily,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                onClick = {
                                    triggerHaptic()
                                    retryNonce++
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = themeColor
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Retry",
                                        tint = onThemeColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Retry",
                                        color = onThemeColor,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = PlusJakartaSansFontFamily
                                    )
                                }
                            }
                        }
                    }
                }

                // Animated center Play/Pause feedback burst
                if (isSettledActive) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = centerOverlayIcon != null,
                        enter = scaleIn(initialScale = 0.7f, animationSpec = tween(140)) + fadeIn(tween(140)),
                        exit = scaleOut(targetScale = 1.15f, animationSpec = tween(220)) + fadeOut(tween(220)),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.58f))
                        ) {
                            Icon(
                                imageVector = centerOverlayIcon ?: Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = PureWhite,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = seekBurstLabel != null,
                        enter = fadeIn(tween(120)),
                        exit = fadeOut(tween(240)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(bottom = 120.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.68f)
                        ) {
                            Text(
                                text = seekBurstLabel.orEmpty(),
                                color = PureWhite,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PlusJakartaSansFontFamily,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Right-side Reels Action Rail
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 10.dp, bottom = 52.dp)
                ) {
                    ReelsRailButton(
                        icon = Icons.Filled.GridView,
                        label = if (itemMaxEp > 1) "$itemEp/$itemMaxEp" else "Ep $itemEp",
                        contentDescription = "Episodes",
                        onClick = {
                            triggerHaptic()
                            showEpisodeSheet = true
                        }
                    )

                    if (itemMaxEp > 1) {
                        ReelsRailButton(
                            icon = Icons.Default.SkipNext,
                            label = "Next Ep",
                            contentDescription = "Next Episode",
                            onClick = {
                                triggerHaptic()
                                val nextEp = if (itemEp < itemMaxEp) itemEp + 1 else 1
                                currentEpisodeByItem[item.id] = nextEp
                            }
                        )
                    }

                    ReelsRailButton(
                        icon = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        label = if (isSaved) "Saved" else "Save",
                        iconTint = if (isSaved) themeColor else PureWhite,
                        contentDescription = if (isSaved) "Remove from Watchlist" else "Save to Watchlist",
                        onClick = {
                            triggerHaptic()
                            onToggleWatchlist(item)
                        }
                    )

                    ReelsRailButton(
                        icon = Icons.Filled.AspectRatio,
                        label = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) "Fit" else "Fill",
                        contentDescription = "Toggle Fit or Fill",
                        onClick = {
                            triggerHaptic()
                            resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            } else {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        }
                    )
                }

                // Bottom-left Title, Episode pill, Rating/Genre & Synopsis
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 78.dp, bottom = 46.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = {
                                triggerHaptic()
                                showEpisodeSheet = true
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xCC1B1D26),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.18f))
                        ) {
                            Text(
                                text = if (itemMaxEp > 1) "Ep $itemEp of $itemMaxEp ▾" else "Episode 1",
                                color = PureWhite,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PlusJakartaSansFontFamily,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }

                        val ratingVal = item.imdbRating ?: item.averageScore?.let { it / 10.0 }
                        if (ratingVal != null && ratingVal > 0.0) {
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", ratingVal)}",
                                color = Color(0xFFFFD54F),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PlusJakartaSansFontFamily
                            )
                        }

                        val firstGenre = item.genres?.firstOrNull()?.takeIf { it.isNotBlank() }
                        if (firstGenre != null) {
                            Text(
                                text = firstGenre,
                                color = Color(0xFFD0D3DC),
                                fontSize = 11.5.sp,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = item.displayTitle,
                        color = PureWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PlusJakartaSansFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.8f),
                                offset = Offset(0f, 2f),
                                blurRadius = 6f
                            )
                        )
                    )

                    val synopsis = (itemDetail?.subject?.description?.takeIf { it.isNotBlank() }
                        ?: item.description.orEmpty()).trim()
                    if (synopsis.isNotBlank()) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = synopsis,
                            color = Color(0xFFE0E2EC),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            fontFamily = MazzardFontFamily,
                            maxLines = if (descExpanded) 5 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { descExpanded = !descExpanded }
                        )
                    }
                }

                // Bottom YouTube Shorts-style interactive Scrubber & Timestamp
                if (isSettledActive) {
                    val activeTotalMs = durationMs.coerceAtLeast(1L)
                    val displayPosMs = if (isScrubbing) scrubPosMs.toLong() else currentPosMs.coerceIn(0L, activeTotalMs)
                    val progressFraction = (displayPosMs.toFloat() / activeTotalMs.toFloat()).coerceIn(0f, 1f)

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        if (isScrubbing && durationMs > 0L) {
                            Text(
                                text = "${formatReelsTime(displayPosMs)} / ${formatReelsTime(durationMs)}",
                                color = PureWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PlusJakartaSansFontFamily,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(bottom = 2.dp)
                            )
                        }
                        if (durationMs > 0L) {
                            Slider(
                                value = progressFraction,
                                onValueChange = { frac ->
                                    isScrubbing = true
                                    scrubPosMs = frac * durationMs.toFloat()
                                },
                                onValueChangeFinished = {
                                    exoPlayer.seekTo(scrubPosMs.toLong())
                                    currentPosMs = scrubPosMs.toLong()
                                    isScrubbing = false
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = PureWhite,
                                    activeTrackColor = themeColor,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp)
                            )
                        } else if (isBuffering) {
                            LinearProgressIndicator(
                                color = themeColor,
                                trackColor = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                // Top Overlay: Back, ShortTV pill, Quality tag, Mute toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                triggerHaptic()
                                onClose()
                            },
                            modifier = Modifier.testTag("short_tv_reels_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = PureWhite,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0x9912141B),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF00E676))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "ShortTV",
                                    color = PureWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = PlusJakartaSansFontFamily
                                )
                                val qualityLabel = itemStream?.streamLinks?.firstOrNull()?.quality
                                if (!qualityLabel.isNullOrBlank()) {
                                    Text(
                                        text = " • $qualityLabel",
                                        color = Color(0xFFBFC4D0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            triggerHaptic()
                            isMuted = !isMuted
                        },
                        modifier = Modifier.testTag("short_tv_reels_mute")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = PureWhite,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Episodes Picker Modal Bottom Sheet
        if (showEpisodeSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showEpisodeSheet = false },
                sheetState = sheetState,
                containerColor = com.example.ui.theme.MaQiDesign.Surface,
                scrimColor = com.example.ui.theme.MaQiDesign.Scrim,
                shape = com.example.ui.theme.MaQiDesign.SheetShape,
                dragHandle = { com.example.ui.theme.MaQiSheetDragHandle() },
                contentColor = PureWhite
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "${activeAnime.displayTitle} • $maxEpisodes Episodes",
                        color = PureWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlusJakartaSansFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                    ) {
                        items((1..maxEpisodes).toList()) { epNum ->
                            val isSelected = epNum == activeEp
                            Surface(
                                onClick = {
                                    triggerHaptic()
                                    currentEpisodeByItem[activeAnime.id] = epNum
                                    showEpisodeSheet = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) themeColor else Color(0xFF212430),
                                border = if (isSelected) null else BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$epNum",
                                        color = if (isSelected) onThemeColor else PureWhite,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        fontFamily = PlusJakartaSansFontFamily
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

@Composable
private fun ReelsRailButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    iconTint: Color = PureWhite,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0x6612141B))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = PureWhite,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily,
            maxLines = 1
        )
    }
}

private fun buildReelsMediaItem(
    streamUrl: String,
    subTracks: List<ExtractedSubtitleTrack>,
    streamType: String? = null
): MediaItem {
    val builder = MediaItem.Builder().setUri(streamUrl)
    val lowerStream = streamUrl.lowercase()
    val lowerType = streamType?.lowercase().orEmpty()
    when {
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

private fun formatReelsTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

private tailrec fun Context.findActivityForReels(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForReels()
    else -> null
}
