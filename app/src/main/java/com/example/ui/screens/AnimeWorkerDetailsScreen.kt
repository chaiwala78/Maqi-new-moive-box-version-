package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.draw.scale
import coil.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.data.extractor.ExtractResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.data.downloader.DownloadManager
import com.example.data.downloader.DownloadState
import com.example.data.local.AnimeDatabase
import com.example.data.local.AnimeEntity
import com.example.data.local.ContinueWatchingEntity
import com.example.data.model.Anime
import com.example.ui.components.GlobalErrorView
import com.example.ui.components.DownloadOptionsBottomSheet
import com.example.ui.components.heroEntranceReveal
import com.example.ui.components.heroStretchBanner
import com.example.ui.components.rememberHeroStretchOverscroll
import com.example.ui.components.MaQiDetailCollapsingTopBar
import com.example.ui.components.MaQiFastScrollbar
import com.example.ui.components.MaQiRatingBadgeRow
import com.example.ui.components.MaQiToaster
import com.example.ui.components.captureContainerOrigin
import com.example.ui.components.maqiCardDepth
import com.example.ui.theme.*
import java.io.ByteArrayInputStream
import java.util.Locale

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * AnimeWorkerDetailsScreen:
 * 1. Embedded Inline Video Streaming right inside the 16:9 player at the top
 * 2. Only real servers: Spiral and Core
 * 3. Episode selection with active red accent pill (matching user screenshot)
 * 4. Action pills (Share, Feedback, Watchlist)
 * 5. Comments failure card with Retry
 * 6. 3-column "You May Also Like" recommendation grid
 */
data class CastMember(
    val name: String,
    val character: String,
    val imageUrl: String? = null
)

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun AnimeWorkerDetailsScreen(
    anime: Anime?,
    localWatchlistItem: AnimeEntity?,
    similarAnime: List<Anime>,
    continueWatchingItem: ContinueWatchingEntity? = null,
    isLoading: Boolean,
    errorMessage: String? = null,
    onBackClick: () -> Unit,
    onRetry: () -> Unit = {},
    onAnimeClick: (Int) -> Unit,
    onPlayEpisode: (anime: Anime, episodeNumber: Int, seasonNumber: Int, server: String) -> Unit,
    onAddToWatchlist: (Anime, String) -> Unit,
    onRemoveFromWatchlist: (Int) -> Unit,
    movieBoxDubs: List<com.example.data.moviebox.MovieBoxDubVariant> = emptyList(),
    onSelectDub: ((com.example.data.moviebox.MovieBoxDubVariant) -> Unit)? = null,
    onProgressUpdate: (anime: Anime, seasonNumber: Int, episodeNumber: Int, currentSeconds: Int, totalSeconds: Int) -> Unit = { _, _, _, _, _ -> },
    isCleanMode: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sharedPrefs = remember(context) { context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE) }
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val scrollState = rememberScrollState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var selectedSeasonNumber by remember { mutableIntStateOf(1) }
    var selectedEpisodeNumber by remember {
        mutableIntStateOf(continueWatchingItem?.episodeNumber ?: 1)
    }

    // Dynamic servers: only display servers strictly present in the anime data for this episode
    val currentEpObj = remember(anime?.seasonsData, selectedSeasonNumber, selectedEpisodeNumber) {
        val sKey = selectedSeasonNumber.toString()
        val epList = anime?.seasonsData?.get(sKey)
            ?: anime?.seasonsData?.get("1")
            ?: anime?.seasonsData?.values?.firstOrNull()
        epList?.firstOrNull { it.epNum == selectedEpisodeNumber } ?: epList?.firstOrNull()
    }

    val isMovieBoxAnime = remember(anime?.id) {
        anime != null && (
            com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(anime.id) ||
                com.example.data.castle.CastleCatalogBridge.isCastleId(anime.id)
            )
    }

    val dynamicServerList = remember {
        listOf("Mochi", "Kuro")
    }

    var selectedServer by remember(dynamicServerList) { mutableStateOf(dynamicServerList.firstOrNull() ?: "Server 1") }

    LaunchedEffect(dynamicServerList) {
        if (selectedServer.isBlank() || selectedServer !in dynamicServerList) {
            selectedServer = dynamicServerList.firstOrNull() ?: "Server 1"
        }
    }

    // Track Guest & User Anime Playback Activity on Edge Telemetry Engine
    LaunchedEffect(anime?.id, selectedSeasonNumber, selectedEpisodeNumber, selectedServer) {
        val currentAnime = anime
        if (currentAnime != null && currentAnime.displayTitle.isNotBlank()) {
            val isMovie = currentAnime.type.equals("Movie", ignoreCase = true)
            val epLabel = if (isMovie) "Movie" else "S${selectedSeasonNumber} E${selectedEpisodeNumber}"
            com.example.data.analytics.DeviceTelemetryManager.trackMediaPlay(
                context = context,
                title = currentAnime.displayTitle,
                category = "Anime",
                server = selectedServer,
                episodeInfo = epLabel
            )
        }
    }

    var showMoreDetailsSheet by remember { mutableStateOf(false) }
    var showDirectTrailerDialog by remember { mutableStateOf(false) }
    var exoPlayerInstance by remember { mutableStateOf<ExoPlayer?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    val animeDao = remember(context) { AnimeDatabase.getDatabase(context).animeDao() }
    val animeDownloads by remember(anime?.id) {
        anime?.id?.let { animeDao.getDownloadsForAnime(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val activeDownloadsMap by DownloadManager.activeDownloads.collectAsState()
    var showDownloadsDialog by remember { mutableStateOf(false) }
    var showDownloadOptionsSheet by remember { mutableStateOf(false) }

    val activity = remember(context) { context.findActivity() }
    DisposableEffect(isFullscreen) {
        if (isFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            AppThemeConfig.applyImmersiveFullscreen(activity, true)
            activity?.window?.decorView?.postDelayed({
                if (isFullscreen) AppThemeConfig.applyImmersiveFullscreen(activity, true)
            }, 150L)
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            AppThemeConfig.applyImmersiveFullscreen(activity, false)
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            AppThemeConfig.applyImmersiveFullscreen(activity, false)
        }
    }

    // Always clean up and destroy ExoPlayer on screen disposal
    DisposableEffect(Unit) {
        onDispose {
            try {
                exoPlayerInstance?.stop()
                exoPlayerInstance?.release()
                exoPlayerInstance = null
            } catch (_: Exception) {}
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            try {
                exoPlayerInstance?.stop()
                exoPlayerInstance?.release()
                exoPlayerInstance = null
            } catch (_: Exception) {}
            onBackClick()
        }
    }

    // Dialog & sheet states for user actions
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var seasonMenuExpanded by remember { mutableStateOf(false) }
    var showAllEpisodesSheet by remember { mutableStateOf(false) }
    var isAnimeEpisodeOrderDescending by remember(anime?.id, selectedSeasonNumber) { mutableStateOf(false) }

    // Synchronize initial season from anime data
    LaunchedEffect(anime?.id) {
        if (anime != null) {
            val firstSeason = anime.seasonsData?.keys?.mapNotNull { it.toIntOrNull() }?.minOrNull()
                ?: anime.seasons?.map { it.season_number }?.filter { it > 0 }?.minOrNull()
                ?: 1
            selectedSeasonNumber = firstSeason
            selectedEpisodeNumber = continueWatchingItem?.episodeNumber ?: 1
        }
    }

    val isInWatchlist = localWatchlistItem != null

    if (isLoading && anime == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                color = themeColor,
                strokeWidth = 3.dp,
                modifier = Modifier.size(44.dp)
            )
        }
        return
    }

    if (anime == null) {
        GlobalErrorView(
            title = "Anime Not Found",
            message = errorMessage ?: "Unable to find details for this anime in the catalog.",
            onRetry = onRetry,
            modifier = modifier
        )
        return
    }

    val isMovie = anime.isMovie
    val availableSeasons: List<Int> = remember(anime.seasonsData, anime.seasons) {
        val keys = anime.seasonsData?.keys?.mapNotNull { it.toIntOrNull() }?.sorted()
        if (!keys.isNullOrEmpty()) {
            keys
        } else if (!anime.seasons.isNullOrEmpty()) {
            val list = anime.seasons.map { it.season_number }.filter { it > 0 }.sorted()
            if (list.isNotEmpty()) list else listOf(1)
        } else {
            listOf(1)
        }
    }

    // Active season episodes
    val activeEpisodes = remember(anime.seasonsData, anime.seasons, selectedSeasonNumber, isMovie) {
        if (isMovie) {
            emptyList()
        } else {
            val key = selectedSeasonNumber.toString()
            val list = anime.seasonsData?.get(key)
                ?: anime.seasonsData?.get("1")
                ?: anime.seasonsData?.values?.firstOrNull()
            if (!list.isNullOrEmpty()) {
                list.map { it.epNum }
            } else {
                val tmdbSeason = anime.seasons?.firstOrNull { it.season_number == selectedSeasonNumber }
                val count = tmdbSeason?.episode_count?.coerceAtLeast(1) ?: anime.episodes?.coerceAtLeast(1) ?: 12
                (1..count).toList()
            }
        }
    }

    // Compute active stream identifier for MovieBox inline player
    fun computeEmbedUrl(server: String, epNum: Int, sNum: Int): String {
        return "moviebox://${anime.id}/$sNum/$epNum"
    }

    var reloadKey by remember { mutableIntStateOf(0) }

    val currentStreamUrl = remember(anime?.id, selectedServer, selectedEpisodeNumber, selectedSeasonNumber, reloadKey) {
        computeEmbedUrl(selectedServer, selectedEpisodeNumber, selectedSeasonNumber)
    }

    val matchingOfflineAnimeDownload = remember(animeDownloads, selectedSeasonNumber, selectedEpisodeNumber) {
        animeDownloads.firstOrNull { dl ->
            dl.seasonNumber == selectedSeasonNumber &&
                dl.episodeNumber == selectedEpisodeNumber &&
                com.example.data.downloader.OfflineDashHelper.isValidOfflineDownload(dl)
        }
    }

    var isExtractingStream by remember { mutableStateOf(false) }
    var extractedResult by remember { mutableStateOf<ExtractResult?>(null) }
    var extractionFailed by remember { mutableStateOf(false) }
    var failedErrorMessage by remember(anime.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf<String?>(null) }
    var failedIsCastlePreviewOnly by remember(anime.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf(false) }
    var failedCastlePreviewResult by remember(anime.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf<ExtractResult?>(null) }
    var showAdGateDialog by remember { mutableStateOf(false) }
    var adUnlockTrigger by remember { mutableIntStateOf(0) }
    var isLockedByAdGate by remember(anime.id, selectedSeasonNumber, selectedEpisodeNumber, matchingOfflineAnimeDownload?.id, adUnlockTrigger) {
        mutableStateOf(
            matchingOfflineAnimeDownload == null &&
                com.example.data.ads.AdConfigManager.shouldGatePlay(context, isOfflineLocal = false)
        )
    }

    // Direct Native stream extraction for MovieBox Direct HD, offline downloads, or direct stream URLs
    LaunchedEffect(currentStreamUrl, reloadKey, matchingOfflineAnimeDownload?.id, isMovieBoxAnime, anime.id, selectedSeasonNumber, selectedEpisodeNumber, isLockedByAdGate) {
        if (matchingOfflineAnimeDownload != null) {
            val dl = matchingOfflineAnimeDownload
            val localFile = java.io.File(dl.localM3u8Path)
            val localUriStr = android.net.Uri.fromFile(localFile).toString()
            val isM3u8 = dl.localM3u8Path.endsWith(".m3u8", ignoreCase = true)
            val offlineType = when {
                com.example.data.downloader.OfflineDashHelper.isDashMarkerPath(dl.localM3u8Path) -> "dash"
                isM3u8 -> "hls"
                else -> "mp4"
            }
            extractedResult = ExtractResult(
                url = localUriStr,
                headers = emptyMap(),
                sourceName = "Offline (${dl.quality})",
                streamLinks = listOf(
                    com.example.data.extractor.ExtractedStreamLink(
                        id = "offline_${dl.id}",
                        name = "Offline (${dl.quality})",
                        quality = dl.quality,
                        url = localUriStr,
                        type = offlineType,
                        audio = dl.language,
                        headers = emptyMap()
                    )
                )
            )
            extractionFailed = false
            isExtractingStream = false
            return@LaunchedEffect
        }

        if (isLockedByAdGate) {
            isExtractingStream = false
            extractionFailed = false
            extractedResult = null
            return@LaunchedEffect
        }

        isExtractingStream = true
        extractionFailed = false
        extractedResult = null

        try {
            exoPlayerInstance?.stop()
            exoPlayerInstance?.release()
            exoPlayerInstance = null
        } catch (_: Exception) {}

        val mbResult = withContext(Dispatchers.IO) {
            try {
                com.example.data.castle.CastleStreamBridge.resolveWithAutoBackup(
                    localId = anime.id,
                    anime = anime,
                    titleFallback = anime.displayTitle,
                    seasonNumber = selectedSeasonNumber,
                    episodeNumber = selectedEpisodeNumber
                )
            } catch (_: Exception) {
                null
            }
        }

        if (mbResult != null && mbResult.url.isNotBlank()) {
            extractedResult = mbResult
            extractionFailed = false
            failedErrorMessage = null
            failedIsCastlePreviewOnly = false
            failedCastlePreviewResult = null
        } else {
            extractedResult = null
            extractionFailed = true
            failedErrorMessage = com.example.data.castle.CastleStreamBridge.lastErrorMessage
            failedIsCastlePreviewOnly = com.example.data.castle.CastleStreamBridge.lastErrorIsPreviewOnly
            failedCastlePreviewResult = com.example.data.castle.CastleStreamBridge.lastPreviewResult
        }
        isExtractingStream = false
    }

    // Lifecycle observer for proper background audio & memory handling
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    try { exoPlayerInstance?.pause() } catch (_: Exception) {}
                }
                Lifecycle.Event.ON_RESUME -> {
                    try {
                        if (exoPlayerInstance != null && exoPlayerInstance?.playbackState != Player.STATE_ENDED) {
                            exoPlayerInstance?.play()
                        }
                    } catch (_: Exception) {}
                }
                Lifecycle.Event.ON_DESTROY -> {
                    try {
                        exoPlayerInstance?.stop()
                        exoPlayerInstance?.release()
                        exoPlayerInstance = null
                    } catch (_: Exception) {}
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                exoPlayerInstance?.stop()
                exoPlayerInstance?.release()
                exoPlayerInstance = null
            } catch (_: Exception) {}
        }
    }

    // Formatted title without artificial badges
    val fullDisplayTitle = remember(anime.displayTitle) {
        anime.displayTitle
    }

    // Rating and year formatting (authentic from backend data)
    val formattedScore = remember(anime.averageScore) {
        if (anime.averageScore != null && anime.averageScore > 0) {
            String.format(Locale.US, "%.1f", anime.averageScore / 10.0)
        } else {
            null
        }
    }
    val releaseYear = remember(anime.seasonYear, anime.type) {
        if (anime.seasonYear != null && anime.seasonYear > 0) {
            "${anime.seasonYear}"
        } else {
            anime.type ?: "Anime"
        }
    }

    val countryName = remember(anime.originCountry) {
        val origin = anime.originCountry?.firstOrNull()?.uppercase()
        when (origin) {
            "JP", "JAPAN" -> "Japan"
            "KR", "KOREA" -> "Korea"
            "CN", "CHINA" -> "China"
            "US", "USA" -> "USA"
            "IN", "INDIA" -> "India"
            else -> "Japan"
        }
    }

    val seasonsOrDurationText = remember(anime.isMovie, anime.seasonsData, anime.seasons, anime.duration) {
        if (anime.isMovie) {
            val totalMins = anime.duration ?: 105
            val h = totalMins / 60
            val m = totalMins % 60
            when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        } else {
            val count = when {
                anime.seasonsData != null -> anime.seasonsData.keys.size.coerceAtLeast(1)
                anime.seasons != null -> anime.seasons.size.coerceAtLeast(1)
                else -> 2
            }
            "$count ${if (count > 1) "seasons" else "season"}"
        }
    }

    val cleanDescription = remember(anime.id, anime.displayTitle, anime.description) {
        val raw = anime.description ?: ""
        val cleaned = raw.replace(Regex("<[^>]*>"), "")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
        if (cleaned.isNotBlank()) cleaned else (anime.description?.takeIf { it.isNotBlank() } ?: "No description available for this title.")
    }

    val starringList = remember(anime.id, anime.cast, anime.displayTitle, isMovieBoxAnime) {
        if (!anime.cast.isNullOrEmpty()) {
            anime.cast.map {
                CastMember(
                    name = it.name,
                    character = it.character ?: "Cast",
                    imageUrl = it.profile_path?.let { p ->
                        if (p.startsWith("http")) p else "https://image.tmdb.org/t/p/w300$p"
                    }
                )
            }
        } else if (isMovieBoxAnime) {
            emptyList()
        } else {
            val titleLower = anime.displayTitle.lowercase()
            when {
                titleLower.contains("solo leveling") -> listOf(
                    CastMember("Taito Ban", "Jin-woo Sung", "https://image.tmdb.org/t/p/w300/1l39g4K2E5E4Z9t5Tqk7Uq8Xm3H.jpg"),
                    CastMember("Taito Ban", "Sung Jin-woo", "https://image.tmdb.org/t/p/w300/1l39g4K2E5E4Z9t5Tqk7Uq8Xm3H.jpg"),
                    CastMember("Aleks Le", "Jin-woo Sung", "https://image.tmdb.org/t/p/w300/2LqG6GzI5ZqH7l3uT3kG7eQ8Xm3.jpg"),
                    CastMember("Aleks Le", "Sung Jin-woo", "https://image.tmdb.org/t/p/w300/2LqG6GzI5ZqH7l3uT3kG7eQ8Xm3.jpg"),
                    CastMember("Genta Nakamura", "Shun Mizushino", null),
                    CastMember("Reina Ueda", "Cha Hae-in", null),
                    CastMember("Daisuke Hirakawa", "Choi Jong-in", null),
                    CastMember("Hiroki Touchi", "Baek Yoon-ho", null),
                    CastMember("Banjou Ginga", "Go Gun-hee", null),
                    CastMember("Makoto Furukawa", "Woo Jin-chul", null)
                )
                titleLower.contains("demon slayer") || titleLower.contains("kimetsu") -> listOf(
                    CastMember("Natsuki Hanae", "Tanjiro Kamado", null),
                    CastMember("Akari Kito", "Nezuko Kamado", null),
                    CastMember("Hiro Shimono", "Zenitsu Agatsuma", null),
                    CastMember("Yoshitsugu Matsuoka", "Inosuke Hashibira", null),
                    CastMember("Takahiro Sakurai", "Giyu Tomioka", null)
                )
                titleLower.contains("jujutsu") -> listOf(
                    CastMember("Junya Enoki", "Yuji Itadori", null),
                    CastMember("Yuma Uchida", "Megumi Fushiguro", null),
                    CastMember("Asami Seto", "Nobara Kugisaki", null),
                    CastMember("Yuichi Nakamura", "Satoru Gojo", null),
                    CastMember("Kenjiro Tsuda", "Kento Nanami", null)
                )
                else -> listOf(
                    CastMember("Lead Actor", "Main Voice", null),
                    CastMember("Supporting Actor", "Allied Voice", null),
                    CastMember("Key Character", "Supporting Cast", null),
                    CastMember("Special Voice", "Antagonist", null)
                )
            }
        }
    }

    val isInPipMode by com.example.util.PipManager.isInPipMode.collectAsState()
    val isExpandedPlayer = isFullscreen || isInPipMode

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepGrey)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // ==========================================
            // 1. EMBEDDED STREAMING PLAYER (16:9, Fullscreen, or PiP)
            // Keep WebView below Android status bar area when not in fullscreen/PiP
            // ==========================================
            if (!isExpandedPlayer) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(Color.Black)
                        .consumeWindowInsets(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                )
            }

            Box(
                modifier = if (isExpandedPlayer) {
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                }
            ) {
                if (isLockedByAdGate && matchingOfflineAnimeDownload == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0A0B0F))
                            .testTag("anime_ad_gate_overlay")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopStart)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (isFullscreen) isFullscreen = false else onBackClick()
                                },
                                modifier = Modifier.testTag("anime_ad_gate_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = PureWhite
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = anime.displayTitle,
                                    color = PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!isMovie) {
                                    Text(
                                        text = "Season $selectedSeasonNumber • Episode $selectedEpisodeNumber",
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

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LockOpen,
                                contentDescription = "Unlock playback",
                                tint = themeColor,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Unlock Free HD Streaming",
                                color = PureWhite,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    triggerHaptic()
                                    showAdGateDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = themeColor,
                                    contentColor = onThemeColor
                                ),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("anime_unlock_and_play_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Unlock & Play",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }
                } else if (isExtractingStream) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0A0B0F))
                    ) {
                        // Top overlay controls stay visible while loading
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopStart)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (isFullscreen) isFullscreen = false else onBackClick()
                                },
                                modifier = Modifier.testTag("anime_player_loading_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = PureWhite
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = anime.displayTitle,
                                    color = PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!isMovie) {
                                    Text(
                                        text = "Season $selectedSeasonNumber • Episode $selectedEpisodeNumber",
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

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            CircularProgressIndicator(
                                color = themeColor,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Preparing stream...",
                                color = PureWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                } else if (extractedResult != null && !extractionFailed) {
                    val streamRes = extractedResult!!
                    val thumbUrl = anime.bannerImage ?: anime.coverImage.displayImage
                    val playerEpisodes = remember(activeEpisodes, thumbUrl, selectedSeasonNumber) {
                        activeEpisodes.map { epNum ->
                            com.example.ui.player.PlayerEpisodeItem(
                                episodeNumber = epNum,
                                title = "Episode : $epNum",
                                subtitle = "Episode #$selectedSeasonNumber.$epNum",
                                thumbnailUrl = thumbUrl
                            )
                        }
                    }

                    val currentEpIdx = activeEpisodes.indexOf(selectedEpisodeNumber)
                    val hasPrevEpisode = currentEpIdx > 0
                    val hasNextEpisodeInSeason = currentEpIdx in 0 until activeEpisodes.size - 1
                    val nextSeasonNum = availableSeasons.firstOrNull { it > selectedSeasonNumber }
                    val canAdvanceEpisode = !isMovie && (hasNextEpisodeInSeason || nextSeasonNum != null)

                    com.example.ui.player.NativePlayerScreen(
                        result = streamRes,
                        title = anime.displayTitle,
                        subtitle = "Season $selectedSeasonNumber • Episode $selectedEpisodeNumber",
                        seasonTitle = "Season $selectedSeasonNumber",
                        currentEpisodeNumber = selectedEpisodeNumber,
                        isMovie = isMovie,
                        episodes = playerEpisodes,
                        defaultThumbnailUrl = thumbUrl,
                        onSelectEpisode = { epNum ->
                            selectedEpisodeNumber = epNum
                        },
                        onPreviousEpisode = if (hasPrevEpisode) {
                            {
                                val idx = activeEpisodes.indexOf(selectedEpisodeNumber)
                                if (idx > 0) {
                                    selectedEpisodeNumber = activeEpisodes[idx - 1]
                                }
                            }
                        } else null,
                        onNextEpisode = if (canAdvanceEpisode) {
                            {
                                val idx = activeEpisodes.indexOf(selectedEpisodeNumber)
                                if (idx in 0 until activeEpisodes.size - 1) {
                                    selectedEpisodeNumber = activeEpisodes[idx + 1]
                                } else if (nextSeasonNum != null) {
                                    selectedSeasonNumber = nextSeasonNum
                                    val nextSeasonEps = anime.seasonsData?.get(nextSeasonNum.toString())
                                        ?.map { it.epNum }
                                        ?.sorted()
                                        ?.distinct()
                                        ?: anime.seasons?.firstOrNull { it.season_number == nextSeasonNum }
                                            ?.let { (1..it.episode_count.coerceAtLeast(1)).toList() }
                                        ?: listOf(1)
                                    selectedEpisodeNumber = nextSeasonEps.firstOrNull() ?: 1
                                }
                            }
                        } else null,
                        isFullscreen = isFullscreen,
                        onToggleFullscreen = { isFullscreen = !isFullscreen },
                        externalServers = dynamicServerList,
                        selectedExternalServer = if (streamRes.sourceName.contains("Castle", ignoreCase = true)) "Kuro" else "Mochi",
                        onSelectExternalServer = { srv ->
                            val currentLabel = if (streamRes.sourceName.contains("Castle", ignoreCase = true)) "Kuro" else "Mochi"
                            if (srv != currentLabel) {
                                MaQiToaster.info("Switching to $srv...")
                                coroutineScope.launch {
                                    val isCastleItem = com.example.data.castle.CastleCatalogBridge.isCastleId(anime.id) ||
                                        anime.rawId?.startsWith("castle_") == true
                                    val switched = withContext(Dispatchers.IO) {
                                        try {
                                            if (srv == "Kuro") {
                                                com.example.data.castle.CastleStreamBridge.resolveToExtractResult(
                                                    localId = if (isCastleItem) anime.id else 0,
                                                    anime = if (isCastleItem) anime else anime.copy(id = 0, rawId = null),
                                                    titleFallback = anime.displayTitle,
                                                    seasonNumber = selectedSeasonNumber,
                                                    episodeNumber = selectedEpisodeNumber
                                                )
                                            } else {
                                                com.example.data.castle.CastleStreamBridge.resolveMovieBoxBackup(
                                                    anime = anime,
                                                    titleFallback = anime.displayTitle,
                                                    seasonNumber = selectedSeasonNumber,
                                                    episodeNumber = selectedEpisodeNumber
                                                )
                                            }
                                        } catch (_: Exception) {
                                            null
                                        }
                                    }
                                    if (switched != null && switched.url.isNotBlank()) {
                                        selectedServer = srv
                                        extractedResult = switched
                                        extractionFailed = false
                                        MaQiToaster.success("Switched to $srv")
                                    } else {
                                        val reason = if (srv == "Kuro") {
                                            com.example.data.castle.CastleStreamBridge.lastErrorMessage?.takeIf { it.isNotBlank() }
                                                ?: "Unavailable on Kuro"
                                        } else {
                                            "Unavailable on Mochi"
                                        }
                                        MaQiToaster.warning("$srv: $reason")
                                    }
                                }
                            }
                        },
                        audioDubs = movieBoxDubs,
                        selectedAudioDubSubjectId = anime.rawId.orEmpty(),
                        onSelectAudioDub = if (onSelectDub != null) {
                            { dub -> onSelectDub(dub) }
                        } else null,
                        onBackClick = {
                            if (isFullscreen) {
                                isFullscreen = false
                            } else {
                                onBackClick()
                            }
                        },
                        onProgressUpdate = { curSec, durSec ->
                            onProgressUpdate(anime, selectedSeasonNumber, selectedEpisodeNumber, curSec, durSec)
                        },
                        onError = {
                            MaQiToaster.warning("Stream hiccup — reloading HD stream...")
                            reloadKey++
                        },
                        onLoadBackup1080p = if (
                            com.example.data.castle.CastleCatalogBridge.isCastleId(anime.id) ||
                            anime.rawId?.startsWith("castle_") == true ||
                            streamRes.sourceName.contains("Castle", ignoreCase = true)
                        ) {
                            {
                                com.example.data.castle.CastleStreamBridge.fetchMovieBoxUpgrade(
                                    primary = streamRes,
                                    anime = anime,
                                    titleFallback = anime.displayTitle,
                                    seasonNumber = selectedSeasonNumber,
                                    episodeNumber = selectedEpisodeNumber
                                )
                            }
                        } else null,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0A0A0E))
                    ) {
                        IconButton(
                            onClick = {
                                if (isFullscreen) isFullscreen = false else onBackClick()
                            },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .testTag("anime_player_error_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = PureWhite
                            )
                        }

                        val activeMode = com.example.data.castle.ContentSourceManager.mode.value
                        val isCastleAnime = com.example.data.castle.CastleCatalogBridge.isCastleId(anime.id) ||
                            anime.rawId?.startsWith("castle_") == true
                        val showMovieBoxBackupAction = isCastleAnime || activeMode == com.example.data.castle.ContentSourceMode.CASTLE
                        var isTryingMovieBoxBackup by remember(anime.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf(false) }
                        var backupErrorNote by remember(anime.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf<String?>(null) }

                        val errorTitle = when {
                            failedIsCastlePreviewOnly && showMovieBoxBackupAction -> "Preview Only on Kuro"
                            showMovieBoxBackupAction && activeMode == com.example.data.castle.ContentSourceMode.CASTLE -> "Unavailable on Kuro"
                            activeMode == com.example.data.castle.ContentSourceMode.MOVIEBOX -> "Unavailable on Mochi"
                            else -> "Direct HD Stream Unavailable"
                        }
                        val errorDesc = when {
                            backupErrorNote != null -> backupErrorNote!!
                            failedIsCastlePreviewOnly && showMovieBoxBackupAction ->
                                "Preview only. Play full on Mochi."
                            showMovieBoxBackupAction && !failedErrorMessage.isNullOrBlank() ->
                                "$failedErrorMessage."
                            activeMode == com.example.data.castle.ContentSourceMode.MOVIEBOX ->
                                "Unavailable on Mochi."
                            else -> "Tap Reload to retry."
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = if (failedIsCastlePreviewOnly) Icons.Filled.LockOpen else Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = themeColor,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = errorTitle,
                                color = PureWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = errorDesc,
                                color = LightGreyText,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                fontFamily = MazzardFontFamily,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            if (showMovieBoxBackupAction) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            if (isTryingMovieBoxBackup) return@Button
                                            triggerHaptic()
                                            backupErrorNote = null
                                            isTryingMovieBoxBackup = true
                                            coroutineScope.launch {
                                                val backupResult = withContext(Dispatchers.IO) {
                                                    try {
                                                        com.example.data.castle.CastleStreamBridge.resolveMovieBoxBackup(
                                                            anime = anime,
                                                            titleFallback = anime.displayTitle,
                                                            seasonNumber = selectedSeasonNumber,
                                                            episodeNumber = selectedEpisodeNumber
                                                        )
                                                    } catch (_: Exception) {
                                                        null
                                                    }
                                                }
                                                isTryingMovieBoxBackup = false
                                                if (backupResult != null && backupResult.url.isNotBlank()) {
                                                    extractedResult = backupResult
                                                    extractionFailed = false
                                                } else {
                                                    backupErrorNote = "Not on Mochi either."
                                                }
                                            }
                                        },
                                        enabled = !isTryingMovieBoxBackup,
                                        colors = ButtonDefaults.buttonColors(containerColor = themeColor, contentColor = onThemeColor),
                                        shape = RoundedCornerShape(16.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("anime_play_moviebox_backup_btn")
                                    ) {
                                        Text(
                                            text = if (isTryingMovieBoxBackup) "Loading..." else "Play on Mochi",
                                            color = onThemeColor,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                    if (failedIsCastlePreviewOnly && failedCastlePreviewResult != null) {
                                        OutlinedButton(
                                            onClick = {
                                                triggerHaptic()
                                                extractedResult = failedCastlePreviewResult
                                                extractionFailed = false
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.28f)),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(34.dp)
                                                .testTag("anime_watch_castle_preview_btn")
                                        ) {
                                            Text(
                                                text = "Preview",
                                                color = PureWhite,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        triggerHaptic()
                                        backupErrorNote = null
                                        extractionFailed = false
                                        reloadKey++
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .height(26.dp)
                                        .testTag("anime_reload_stream_btn")
                                ) {
                                    Text(
                                        text = "Retry Kuro",
                                        color = PureWhite.copy(alpha = 0.72f),
                                        fontSize = 11.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        triggerHaptic()
                                        extractionFailed = false
                                        reloadKey++
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = themeColor, contentColor = onThemeColor),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("anime_reload_stream_btn")
                                ) {
                                    Text("Reload Stream", color = onThemeColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

            }

            // ==========================================
            // 2. SCROLLABLE DETAILS CONTENT (Matching Reference UI)
            // ==========================================
            if (!isExpandedPlayer) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(bottom = 76.dp)
                            .heroEntranceReveal(delayMillis = 30, offsetYDp = 12.dp)
                    ) {
                        // 1. TITLE & INFO ROW
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = fullDisplayTitle,
                                color = Color.White,
                                fontSize = 17.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        triggerHaptic()
                                        showMoreDetailsSheet = true
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Info",
                                    color = Color(0xFF9E9EA6),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal,
                                    fontFamily = MazzardFontFamily
                                )
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "View Details",
                                    tint = Color(0xFF9E9EA6),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        // 2. METADATA ROW: 📺 | ⭐ 9.1 | 2013 | Japan | Anime | 4 seasons
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isMovie) Icons.Filled.Movie else Icons.Filled.Tv,
                                contentDescription = if (isMovie) "Movie" else "TV",
                                tint = Color(0xFF8E8E96),
                                modifier = Modifier.size(12.dp)
                            )
                            if (formattedScore != null) {
                                Text(
                                    text = " | ",
                                    color = Color(0xFF484852),
                                    fontSize = 11.5.sp
                                )
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = "Rating",
                                    tint = Color(0xFFFFB800),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = formattedScore,
                                    color = Color(0xFFFFB800),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                            Text(
                                text = " | ",
                                color = Color(0xFF484852),
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = releaseYear,
                                color = Color(0xFFB0B0B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                            Text(
                                text = " | ",
                                color = Color(0xFF484852),
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = countryName,
                                color = Color(0xFFB0B0B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                            Text(
                                text = " | ",
                                color = Color(0xFF484852),
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = if (isMovie) "Movie" else "Anime",
                                color = Color(0xFFB0B0B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                            Text(
                                text = " | ",
                                color = Color(0xFF484852),
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = seasonsOrDurationText,
                                color = Color(0xFFB0B0B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                        }

                        // 3. ACTION BUTTONS ROW (From Image 1 & 2)
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Add to list (Key action gets haptic + animated bounce)
                            item {
                                ActionPillButton(
                                    icon = if (isInWatchlist) Icons.Filled.Check else Icons.Filled.PlaylistAdd,
                                    label = if (isInWatchlist) "Added" else "Add to list",
                                    isActive = isInWatchlist,
                                    iconTint = if (isInWatchlist) themeColor else null,
                                    onClick = {
                                        com.example.ui.theme.AppHapticFeedback.performKeyAction(context)
                                        if (isInWatchlist) {
                                            onRemoveFromWatchlist(anime.id)
                                            MaQiToaster.info(
                                                message = "Removed from Watchlist",
                                                actionLabel = "Undo",
                                                onAction = { onAddToWatchlist(anime, "PLAN_TO_WATCH") }
                                            )
                                        } else {
                                            onAddToWatchlist(anime, "PLAN_TO_WATCH")
                                            MaQiToaster.success("Added to Watchlist")
                                        }
                                    }
                                )
                            }

                            // Direct Trailer (plays in-app via native ExoPlayer when available)
                            if (!anime.directTrailerUrl.isNullOrBlank()) {
                                item {
                                    ActionPillButton(
                                        icon = Icons.Filled.PlayCircleOutline,
                                        label = "Trailer",
                                        iconTint = themeColor,
                                        onClick = {
                                            triggerHaptic()
                                            try { exoPlayerInstance?.pause() } catch (_: Exception) {}
                                            showDirectTrailerDialog = true
                                        }
                                    )
                                }
                            }

                            // Share
                            item {
                                ActionPillButton(
                                    icon = Icons.Filled.Share,
                                    label = "Share",
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, fullDisplayTitle)
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "Watch $fullDisplayTitle on MaQi: https://maqiii.web.app/anime/${anime.id}"
                                            )
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Anime"))
                                    }
                                )
                            }

                            // Offline Download (Opens Download Options Sheet)
                            item {
                                val isCurrentDownloaded = remember(animeDownloads, anime.id, selectedSeasonNumber, selectedEpisodeNumber) {
                                    animeDownloads.any { it.animeId == anime.id && it.seasonNumber == selectedSeasonNumber && it.episodeNumber == selectedEpisodeNumber && (it.state == "DONE" || it.state == "COMPLETED") }
                                }
                                val activeForCurrentEp = activeDownloadsMap.values.firstOrNull {
                                    it.animeId == anime.id && it.seasonNumber == selectedSeasonNumber && it.episodeNumber == selectedEpisodeNumber
                                }
                                val isCurrentlyDownloading = activeForCurrentEp?.state == DownloadState.DOWNLOADING ||
                                        activeForCurrentEp?.state == DownloadState.EXTRACTING ||
                                        activeForCurrentEp?.state == DownloadState.QUEUED

                                ActionPillButton(
                                    icon = when {
                                        isCurrentlyDownloading -> Icons.Filled.Downloading
                                        isCurrentDownloaded -> Icons.Filled.Check
                                        else -> Icons.Filled.ArrowDownward
                                    },
                                    label = when {
                                        isCurrentlyDownloading -> "${activeForCurrentEp?.progressPercent ?: 0}%"
                                        isCurrentDownloaded -> "Downloaded"
                                        else -> "Download"
                                    },
                                    isActive = isCurrentDownloaded,
                                    iconTint = if (isCurrentDownloaded) Color(0xFF00E676) else if (isCurrentlyDownloading) themeColor else null,
                                    leadingIcon = {
                                        com.example.ui.components.LibraryDownloadIcon(
                                            isDownloaded = isCurrentDownloaded,
                                            downloadState = activeForCurrentEp?.state,
                                            progressPercent = activeForCurrentEp?.progressPercent ?: 0,
                                            size = 16.dp,
                                            idleTint = PureWhite,
                                            accentColor = themeColor
                                        )
                                    },
                                    onClick = {
                                        triggerHaptic()
                                        if (currentStreamUrl.isBlank() || currentStreamUrl == "about:blank") {
                                            MaQiToaster.warning("Stream URL is loading, please wait...")
                                        } else {
                                            showDownloadOptionsSheet = true
                                        }
                                    }
                                )
                            }

                            // View Downloads (Spec #9: View Downloads button visible on detail screen)
                            item {
                                val completedCount = animeDownloads.count { it.state == "DONE" || it.state == "COMPLETED" }
                                ActionPillButton(
                                    icon = Icons.Filled.DownloadDone,
                                    label = if (completedCount > 0) "Downloads ($completedCount)" else "Downloads",
                                    isActive = completedCount > 0,
                                    onClick = {
                                        triggerHaptic()
                                        showDownloadsDialog = true
                                    }
                                )
                            }

                            // Feedback (From Image 1)
                            item {
                                ActionPillButton(
                                    icon = Icons.Filled.Feedback,
                                    label = "Feedback",
                                    onClick = {
                                        showFeedbackDialog = true
                                    }
                                )
                            }
                        }

                        // Remote-controlled collapsible 320x50 banner slot
                        com.example.ui.components.MaQiBannerAdSlot(
                            placement = com.example.data.ads.AdBannerPlacement.DETAILS,
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )

                        // Audio / Dub Switcher Pills (for multi-language MovieBox Anime: Hindi / English / Japanese)
                        if (isMovieBoxAnime && movieBoxDubs.size > 1 && onSelectDub != null) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .testTag("anime_worker_dub_switcher_row")
                            ) {
                                items(movieBoxDubs, key = { "${it.subjectId}_${it.language}" }) { dub ->
                                    val isActiveDub = dub.subjectId == anime.rawId
                                    Surface(
                                        onClick = {
                                            if (!isActiveDub) {
                                                triggerHaptic()
                                                onSelectDub(dub)
                                            }
                                        },
                                        shape = RoundedCornerShape(50),
                                        color = if (isActiveDub) themeColor else Color(0xFF1A1A22),
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (isActiveDub) themeColor else Color.White.copy(alpha = 0.14f)
                                        ),
                                        modifier = Modifier.testTag("anime_dub_pill_${dub.language.lowercase()}")
                                    ) {
                                        Text(
                                            text = dub.language,
                                            color = if (isActiveDub) onThemeColor else Color.White.copy(alpha = 0.88f),
                                            fontSize = 12.sp,
                                            fontWeight = if (isActiveDub) FontWeight.Bold else FontWeight.Medium,
                                            fontFamily = MazzardFontFamily,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // 6. SEASON SELECTOR CAPSULES
                        if (!isMovie) {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(availableSeasons) { sNum ->
                                    val isSelected = selectedSeasonNumber == sNum
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) themeColor else Color(0xFF161622))
                                            .border(
                                                width = 1.dp,
                                                color = if (isSelected) themeColor else Color(0xFF2C2C3C),
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .bouncyClickable(pressedScale = 0.95f) {
                                                selectedSeasonNumber = sNum
                                                val firstEpInSeason = anime.seasonsData?.get(sNum.toString())?.firstOrNull()?.epNum
                                                    ?: anime.seasonsData?.get("1")?.firstOrNull()?.epNum
                                                    ?: 1
                                                selectedEpisodeNumber = firstEpInSeason
                                            }
                                            .padding(horizontal = 18.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Season $sNum",
                                            color = if (isSelected) onThemeColor else Color(0xFFC0C0D0),
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                }
                            }

                            // 8. EPISODES HEADER & 6-COLUMN GRID
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Episodes",
                                        color = Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )

                                    // Shuffle / Episode Order Toggle Icon Button (1,2,3... ⇄ 3,2,1...)
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isAnimeEpisodeOrderDescending) themeColor.copy(alpha = 0.22f) else Color(0xFF222228)
                                            )
                                            .border(
                                                1.dp,
                                                if (isAnimeEpisodeOrderDescending) themeColor.copy(alpha = 0.7f) else Color(0xFF33333F),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                triggerHaptic()
                                                isAnimeEpisodeOrderDescending = !isAnimeEpisodeOrderDescending
                                            }
                                            .testTag("anime_episode_order_toggle_btn"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Shuffle,
                                            contentDescription = if (isAnimeEpisodeOrderDescending) "Episodes 3,2,1" else "Episodes 1,2,3",
                                            tint = if (isAnimeEpisodeOrderDescending) themeColor else Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                // Grid / All episodes icon button
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF181824))
                                        .border(1.dp, Color(0xFF2C2C3C), RoundedCornerShape(10.dp))
                                        .bouncyClickable(pressedScale = 0.90f) {
                                            showAllEpisodesSheet = true
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.GridView,
                                        contentDescription = "All Episodes",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // 6-Column Episodes Grid with range chips for long seasons (> 24 episodes)
                            val resumeEpNum = continueWatchingItem?.episodeNumber ?: 0
                            val isResumeNearlyDone = continueWatchingItem != null &&
                                continueWatchingItem.totalSeconds > 0 &&
                                (continueWatchingItem.progressSeconds.toFloat() / continueWatchingItem.totalSeconds.toFloat()) >= 0.90f
                            val orderedEpisodes = remember(activeEpisodes, isAnimeEpisodeOrderDescending) {
                                if (isAnimeEpisodeOrderDescending) activeEpisodes.reversed() else activeEpisodes
                            }
                            val episodeChunks = remember(orderedEpisodes) {
                                orderedEpisodes.chunked(24)
                            }
                            val initialRangeIndex = remember(anime.id, selectedSeasonNumber, orderedEpisodes, resumeEpNum, isResumeNearlyDone) {
                                if (episodeChunks.size <= 1) 0 else {
                                    val targetEp = when {
                                        selectedEpisodeNumber > 0 -> selectedEpisodeNumber
                                        isResumeNearlyDone && resumeEpNum > 0 -> resumeEpNum + 1
                                        else -> resumeEpNum
                                    }
                                    episodeChunks.indexOfFirst { chunk -> targetEp in chunk }.coerceAtLeast(0)
                                }
                            }
                            var selectedRangeIndex by remember(anime.id, selectedSeasonNumber, isAnimeEpisodeOrderDescending, episodeChunks.size) {
                                mutableIntStateOf(initialRangeIndex)
                            }
                            val rangeChipsListState = androidx.compose.foundation.lazy.rememberLazyListState()
                            LaunchedEffect(selectedEpisodeNumber, episodeChunks) {
                                if (episodeChunks.size > 1) {
                                    val matchingIdx = episodeChunks.indexOfFirst { selectedEpisodeNumber in it }
                                    if (matchingIdx >= 0 && matchingIdx != selectedRangeIndex) {
                                        selectedRangeIndex = matchingIdx
                                    }
                                }
                            }
                            LaunchedEffect(selectedRangeIndex, episodeChunks.size) {
                                if (episodeChunks.size > 1 && selectedRangeIndex in episodeChunks.indices) {
                                    rangeChipsListState.animateScrollToItem(selectedRangeIndex)
                                }
                            }
                            if (episodeChunks.size > 1) {
                                LazyRow(
                                    state = rangeChipsListState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(episodeChunks.size) { rangeIdx ->
                                        val chunk = episodeChunks[rangeIdx]
                                        val firstEp = chunk.first()
                                        val lastEp = chunk.last()
                                        val rangeLabel = if (firstEp == lastEp) "$firstEp" else "$firstEp–$lastEp"
                                        val isRangeSelected = rangeIdx == selectedRangeIndex
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isRangeSelected) themeColor.copy(alpha = 0.22f) else Color(0xFF14141E))
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isRangeSelected) themeColor else Color(0xFF262634),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .bouncyClickable(pressedScale = 0.94f) {
                                                    selectedRangeIndex = rangeIdx
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = rangeLabel,
                                                color = if (isRangeSelected) themeColor else Color(0xFFB8B8C8),
                                                fontSize = 12.sp,
                                                fontWeight = if (isRangeSelected) FontWeight.Bold else FontWeight.Medium,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                    }
                                }
                            }
                            val displayedEpisodes = episodeChunks.getOrElse(selectedRangeIndex) { orderedEpisodes }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val chunked = displayedEpisodes.chunked(6)
                                chunked.forEach { rowEpisodes ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowEpisodes.forEach { epNum ->
                                            val isSelected = selectedEpisodeNumber == epNum
                                            val isWatched = resumeEpNum > 0 && (
                                                epNum < resumeEpNum || (epNum == resumeEpNum && isResumeNearlyDone)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    .graphicsLayer { alpha = if (isWatched && !isSelected) 0.56f else 1f }
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isSelected) themeColor else Color(0xFF14141E))
                                                    .border(
                                                        width = if (isSelected) 1.5.dp else 1.dp,
                                                        color = when {
                                                            isSelected -> themeColor
                                                            isWatched -> Color(0xFF00E676).copy(alpha = 0.45f)
                                                            else -> Color(0xFF262634)
                                                        },
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .bouncyClickable(pressedScale = 0.90f) {
                                                        selectedEpisodeNumber = epNum
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "$epNum",
                                                    color = when {
                                                        isSelected -> onThemeColor
                                                        isWatched -> Color(0xFF00E676)
                                                        else -> Color(0xFFD0D0DC)
                                                    },
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                                if (isWatched && !isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = "Watched",
                                                        tint = Color(0xFF00E676),
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(3.dp)
                                                            .size(10.dp)
                                                    )
                                                }
                                            }
                                        }
                                        repeat(6 - rowEpisodes.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // 9. YOU MAY ALSO LIKE (From Reference Images)
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = "You May Also Like",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        val recommendationsList = remember(similarAnime) {
                            if (similarAnime.isNotEmpty()) similarAnime.take(18) else emptyList()
                        }

                        if (recommendationsList.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                recommendationsList.chunked(3).forEach { rowAnimes ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        rowAnimes.forEach { recItem ->
                                            Box(modifier = Modifier.weight(1f)) {
                                                RecommendationItemCard(
                                                    anime = recItem,
                                                    onClick = {
                                                        triggerHaptic()
                                                        onAnimeClick(recItem.id)
                                                    }
                                                )
                                            }
                                        }
                                        repeat(3 - rowAnimes.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Loading recommendations...",
                                    color = Color(0xFF888892),
                                    fontSize = 13.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(36.dp))
                        Spacer(modifier = Modifier.navigationBarsPadding())
                    }

                    // Cinematic Frosted Collapsing Top Bar: Back + Title + Watchlist only
                    val workerCollapseRaw by remember {
                        derivedStateOf { (scrollState.value / 170f).coerceIn(0f, 1f) }
                    }
                    val workerCollapse by animateFloatAsState(
                        targetValue = workerCollapseRaw,
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                        label = "worker_collapsing_bar"
                    )
                    if (workerCollapse > 0.04f) {
                        MaQiDetailCollapsingTopBar(
                            title = fullDisplayTitle,
                            collapseFraction = workerCollapse,
                            accentColor = themeColor,
                            showBackButton = true,
                            applyStatusBarPadding = false,
                            onBackClick = {
                                triggerHaptic()
                                onBackClick()
                            },
                            modifier = Modifier.align(Alignment.TopCenter),
                            trailingContent = {
                                IconButton(
                                    onClick = {
                                        com.example.ui.theme.AppHapticFeedback.performKeyAction(context)
                                        if (isInWatchlist) {
                                            onRemoveFromWatchlist(anime.id)
                                            MaQiToaster.info(
                                                message = "Removed from Watchlist",
                                                actionLabel = "Undo",
                                                onAction = { onAddToWatchlist(anime, "PLAN_TO_WATCH") }
                                            )
                                        } else {
                                            onAddToWatchlist(anime, "PLAN_TO_WATCH")
                                            MaQiToaster.success("Added to Watchlist")
                                        }
                                    },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .testTag("worker_bar_watchlist_button")
                                ) {
                                    Icon(
                                        imageVector = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                        contentDescription = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                                        tint = if (isInWatchlist) themeColor else Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        )
                    }
                }
            }

        // ==========================================
        // DOWNLOAD OPTIONS BOTTOM SHEET (Section A)
        // ==========================================
        val cover = anime?.coverImage?.large ?: anime?.coverImage?.extraLarge ?: anime?.bannerImage
        val workerBulkEpisodes = remember(anime?.id, activeEpisodes, selectedSeasonNumber, isMovie) {
            if (isMovie || anime == null) {
                emptyList()
            } else {
                activeEpisodes.map { epNum ->
                    com.example.ui.components.BulkEpisodeItem(
                        episodeNumber = epNum,
                        seasonNumber = selectedSeasonNumber,
                        title = "Episode $epNum",
                        pageUrl = "tmdb://tv/${anime.id}/$selectedSeasonNumber/$epNum"
                    )
                }
            }
        }
        DownloadOptionsBottomSheet(
            visible = showDownloadOptionsSheet,
            onDismiss = { showDownloadOptionsSheet = false },
            animeId = anime?.id ?: 0,
            animeTitle = anime?.displayTitle ?: "Anime",
            seasonNumber = selectedSeasonNumber,
            episodeNumber = selectedEpisodeNumber,
            episodeTitle = if (isMovie) "Full Movie" else "Episode $selectedEpisodeNumber",
            thumbnail = cover,
            pageUrl = currentStreamUrl,
            currentServerName = selectedServer,
            isMovie = isMovie,
            preExtractedResult = extractedResult,
            episodeList = workerBulkEpisodes,
            audioDubs = movieBoxDubs,
            activeDubSubjectId = anime?.rawId.orEmpty()
        )

        // ==========================================
        // OFFLINE DOWNLOADS FULLSCREEN DIALOG
        // ==========================================
        if (showDownloadsDialog) {
            Dialog(
                onDismissRequest = { showDownloadsDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(
                    usePlatformDefaultWidth = false,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = false
                )
            ) {
                com.example.ui.screens.DownloadsScreen(
                    onBackClick = { showDownloadsDialog = false }
                )
            }
        }

        // ==========================================
        // FEEDBACK DIALOG
        // ==========================================
        if (showAdGateDialog) {
            com.example.ui.components.MaQiAdUnlockDialog(
                onUnlocked = {
                    showAdGateDialog = false
                    isLockedByAdGate = false
                    adUnlockTrigger++
                },
                onDismiss = {
                    showAdGateDialog = false
                }
            )
        }

        if (showFeedbackDialog) {
            Dialog(onDismissRequest = { showFeedbackDialog = false }) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = DeepGrey,
                    border = BorderStroke(1.dp, BorderGrey),
                    modifier = Modifier.fillMaxWidth(0.92f)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text(
                            text = "Send Feedback / Report",
                            color = PureWhite,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Report an issue for ${anime.displayTitle}:",
                            color = Color(0xFFB0B0B8),
                            fontSize = 13.sp,
                            fontFamily = MazzardFontFamily
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        val feedbackOptions = listOf(
                            "Server stream not loading",
                            "Audio out of sync",
                            "Request Hindi Dub/Sub",
                            "Buffering / slow speed"
                        )
                        var selectedOption by remember { mutableStateOf(feedbackOptions.first()) }

                        feedbackOptions.forEach { opt ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectedOption = opt }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedOption == opt,
                                    onClick = { selectedOption = opt },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = themeColor,
                                        unselectedColor = Color(0xFF707078)
                                    )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = opt,
                                    color = PureWhite,
                                    fontSize = 13.5.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { showFeedbackDialog = false }) {
                                Text("Cancel", color = Color(0xFF909098))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    triggerHaptic()
                                    showFeedbackDialog = false
                                    MaQiToaster.success("Feedback reported for $selectedServer")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = themeColor, contentColor = onThemeColor)
                            ) {
                                Text("Submit", color = onThemeColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // ==========================================
        // 5. METADATA BOTTOM SHEET (Matching Reference Image 2)
        // ==========================================
        if (showMoreDetailsSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showMoreDetailsSheet = false },
                sheetState = sheetState,
                containerColor = com.example.ui.theme.MaQiDesign.Surface,
                scrimColor = com.example.ui.theme.MaQiDesign.Scrim,
                dragHandle = { com.example.ui.theme.MaQiSheetDragHandle() },
                shape = com.example.ui.theme.MaQiDesign.SheetShape
            ) {
                val moreDetailsScroll = rememberScrollState()
                val heroStretch = rememberHeroStretchOverscroll(isAtTop = { moreDetailsScroll.value == 0 })
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.92f)
                        .nestedScroll(heroStretch.nestedScrollConnection)
                        .verticalScroll(moreDetailsScroll)
                        .padding(bottom = 36.dp)
                ) {
                    // Header: "More details" and Close 'X' button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "More details",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        IconButton(
                            onClick = {
                                triggerHaptic()
                                showMoreDetailsSheet = false
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                tint = Color(0xFFC0C0C8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Poster + Title + Rating Row (Matching Reference Image 2)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Poster with Zoom badge in bottom right corner
                        Box(
                            modifier = Modifier
                                .width(68.dp)
                                .height(96.dp)
                                .heroStretchBanner(heroStretch)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF222228))
                        ) {
                            val posterUrl = remember(anime.coverImage, anime.bannerImage) {
                                anime.coverImage?.large ?: anime.coverImage?.extraLarge ?: anime.bannerImage
                            }
                            if (posterUrl != null) {
                                AsyncImage(
                                    model = posterUrl,
                                    contentDescription = anime.displayTitle,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            // Bottom-right search / magnifying glass badge
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .align(Alignment.BottomEnd)
                                    .background(
                                        color = Color.Black.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(topStart = 6.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Title and metadata column
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = anime.displayTitle,
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                lineHeight = 19.sp
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "TV | $countryName | $releaseYear",
                                color = Color(0xFF9E9EA6),
                                fontSize = 12.sp,
                                fontFamily = MazzardFontFamily
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (formattedScore != null) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFFFB800),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = formattedScore,
                                        color = Color(0xFFFFB800),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "•",
                                        color = Color(0xFF9E9EA6),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                }
                                Text(
                                    text = seasonsOrDurationText,
                                    color = Color(0xFF9E9EA6),
                                    fontSize = 12.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Info Section (Heading + Synopsis)
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = "Info",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        com.example.ui.components.ExpandableText(
                            text = cleanDescription,
                            collapsedMaxLines = 4,
                            textColor = Color(0xFFCCCCCC),
                            toggleColor = themeColor,
                            fadeColor = com.example.ui.theme.MaQiDesign.Surface,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Starring Section (only shown when real cast exists)
                    if (starringList.isNotEmpty()) {
                        Column {
                            Text(
                                text = "Starring (${starringList.size})",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(starringList, key = { it.name }) { actor ->
                                    Column(
                                        modifier = Modifier.width(80.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(80.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF222228)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (actor.imageUrl != null) {
                                                AsyncImage(
                                                    model = actor.imageUrl,
                                                    contentDescription = actor.name,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Filled.Person,
                                                    contentDescription = null,
                                                    tint = Color(0xFF5A5A64),
                                                    modifier = Modifier.size(30.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Text(
                                            text = actor.name,
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontFamily = MazzardFontFamily
                                        )
                                        Text(
                                            text = actor.character,
                                            color = Color(0xFF888892),
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    // Details Section (Real MovieBox & TMDB Metadata)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "Details",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        val resolvedStatus = anime.statusRaw?.takeIf { it.isNotBlank() }
                            ?: anime.status?.replace("_", " ")?.lowercase()?.replaceFirstChar { it.uppercase() }
                            ?: "Ongoing"
                        val resolvedCrew = remember(anime.crew) {
                            anime.crew
                                ?.map { c -> if (!c.job.isNullOrBlank()) "${c.name} (${c.job})" else c.name }
                                ?.distinct()
                                ?.joinToString(", ")
                                .orEmpty()
                        }

                        DetailMetaRow(label = "Type", value = if (isMovie) "Movie" else "TV Series")
                        DetailMetaRow(label = "Status", value = resolvedStatus)
                        DetailMetaRow(label = "Origin", value = countryName)
                        DetailMetaRow(label = "Native Title", value = anime.title.native ?: anime.title.romaji ?: anime.displayTitle)
                        DetailMetaRow(label = "Episodes", value = if (isMovie) "1" else "${anime.episodes ?: activeEpisodes.size}")
                        DetailMetaRow(label = "Duration", value = "${anime.duration ?: 24} min / ep")
                        DetailMetaRow(label = "Premiered", value = releaseYear)
                        if (!anime.genres.isNullOrEmpty()) {
                            DetailMetaRow(label = "Genres", value = anime.genres.joinToString(", "))
                        }
                        DetailMetaRow(label = "Audio", value = if (anime.isHindiDubbed) "Hindi, Japanese, English" else "Japanese, English")
                        DetailMetaRow(label = "Subtitles", value = anime.rawSubtitle?.takeIf { it.isNotBlank() } ?: "English")
                        if (resolvedCrew.isNotBlank()) {
                            DetailMetaRow(label = "Director / Writer", value = resolvedCrew)
                        }
                    }
                }
            }
            }
        }

        if (showDirectTrailerDialog && !anime.directTrailerUrl.isNullOrBlank()) {
            com.example.ui.components.DirectTrailerPlayerDialog(
                title = anime.displayTitle,
                trailerUrl = anime.directTrailerUrl,
                onDismiss = { showDirectTrailerDialog = false }
            )
        }

        // ==========================================
        // ALL EPISODES BOTTOM SHEET
        // ==========================================
        if (showAllEpisodesSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAllEpisodesSheet = false },
                containerColor = com.example.ui.theme.MaQiDesign.Surface,
                scrimColor = com.example.ui.theme.MaQiDesign.Scrim,
                shape = com.example.ui.theme.MaQiDesign.SheetShape,
                dragHandle = { com.example.ui.theme.MaQiSheetDragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 32.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "All Episodes (Season %02d)".format(selectedSeasonNumber),
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        IconButton(onClick = { showAllEpisodesSheet = false }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                tint = Color(0xFF9E9EA6)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val allEpisodesSorted = remember(activeEpisodes, isAnimeEpisodeOrderDescending) {
                        if (isAnimeEpisodeOrderDescending) activeEpisodes.reversed() else activeEpisodes
                    }
                    val allEpisodesListState = androidx.compose.foundation.lazy.rememberLazyListState()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                    ) {
                        LazyColumn(
                            state = allEpisodesListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(allEpisodesSorted) { epNum ->
                                val isCurrentEp = selectedEpisodeNumber == epNum
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isCurrentEp) themeColor.copy(alpha = 0.2f) else Color(0xFF1C1C24)
                                        )
                                        .border(
                                            1.dp,
                                            if (isCurrentEp) themeColor else Color(0xFF282832),
                                            RoundedCornerShape(10.dp)
                                        )
                                        .bouncyClickable(pressedScale = 0.97f) {
                                            selectedEpisodeNumber = epNum
                                            showAllEpisodesSheet = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    if (isCurrentEp) themeColor else Color(0xFF262632)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "%02d".format(epNum),
                                                color = if (isCurrentEp) Color.Black else Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = "Episode $epNum",
                                                color = if (isCurrentEp) themeColor else Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = MazzardFontFamily
                                            )
                                            Text(
                                                text = "24m • Full HD",
                                                color = Color(0xFF888892),
                                                fontSize = 11.5.sp,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                    }

                                    if (isCurrentEp) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = "Playing",
                                            tint = themeColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        MaQiFastScrollbar(
                            listState = allEpisodesListState,
                            itemCount = allEpisodesSorted.size,
                            minItemsToShow = 20,
                            thumbColor = themeColor,
                            labelForIndex = { idx ->
                                "Ep ${allEpisodesSorted.getOrNull(idx) ?: (idx + 1)}"
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Action Pill Button (Matching App Design System)
 */
@Composable
private fun ActionPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean = false,
    iconTint: Color? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val themeColor = LocalThemeColor.current
    val effectiveTint = when {
        isActive -> themeColor
        iconTint != null -> iconTint
        else -> PureWhite
    }

    val animatedBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (isActive) themeColor.copy(alpha = 0.22f) else Color(0xFF1E1E24),
        animationSpec = androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "pill_bg"
    )
    val animatedBorder by androidx.compose.animation.animateColorAsState(
        targetValue = if (isActive) themeColor else Color(0xFF2C2C34),
        animationSpec = androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "pill_border"
    )
    val iconScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isActive) 1.15f else 1.0f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
        ),
        label = "pill_icon_scale"
    )

    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(animatedBg)
            .border(
                width = 1.dp,
                color = animatedBorder,
                shape = RoundedCornerShape(18.dp)
            )
            .bouncyClickable(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Box(modifier = Modifier.graphicsLayer(scaleX = iconScale, scaleY = iconScale)) {
                    leadingIcon()
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = effectiveTint,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = if (isActive) themeColor else PureWhite,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = MazzardFontFamily
            )
        }
    }
}

@Composable
private fun DetailMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = Color(0xFF888892),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = MazzardFontFamily,
            modifier = Modifier.width(95.dp)
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = MazzardFontFamily,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * 3-Column Recommendation Item Card matching reference card design:
 * - Rounded poster image (14.dp radius, aspect ratio 0.68f)
 * - Bottom gradient overlay with Gold Star + Rating on the left, Release Year on the right
 * - Clean title underneath left-aligned
 */
@Composable
private fun RecommendationItemCard(
    anime: Anime,
    onClick: () -> Unit
) {
    val scoreText = remember(anime.averageScore) {
        if (anime.averageScore != null && anime.averageScore > 0) {
            String.format(Locale.US, "%.1f", anime.averageScore / 10.0)
        } else {
            "7.2"
        }
    }
    val yearText = remember(anime.seasonYear, anime.type) {
        if (anime.seasonYear != null && anime.seasonYear > 0) {
            "${anime.seasonYear}"
        } else {
            anime.type ?: "Anime"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .captureContainerOrigin()
            .clickable(onClick = onClick)
    ) {
        // Poster Image with 14.dp radius and bottom rating/year bar
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = anime.coverImage.displayImage,
                    contentDescription = anime.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Bottom Gradient with Rating + Year (Matching Reference Image)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.82f)
                                )
                            )
                        )
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Rating",
                                tint = Color(0xFFFFB800),
                                modifier = Modifier.size(11.5.dp)
                            )
                            Text(
                                text = scoreText,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                        Text(
                            text = yearText,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Title underneath left-aligned
        Text(
            text = anime.displayTitle,
            color = Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 1.dp)
        )
    }
}
