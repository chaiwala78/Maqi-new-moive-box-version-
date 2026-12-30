package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.extractor.ExtractResult
import com.example.data.model.Anime
import com.example.ui.player.MaQiPlayerOpeningOverlay
import com.example.ui.player.NativePlayerScreen
import com.example.ui.player.PlayerEpisodeItem
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPlayerScreen(
    title: String,
    episodeInfo: String,
    initialProgressSeconds: Int = 0,
    totalSeconds: Int = 1440,
    onProgressUpdate: (currentSeconds: Int, totalSeconds: Int, currentProvider: String) -> Unit = { _, _, _ -> },
    onClose: () -> Unit,
    anime: Anime? = null,
    recommendations: List<Anime> = emptyList(),
    onEpisodeClick: (Int) -> Unit = {},
    episodeNumber: Int = 1,
    seasonNumber: Int = 1,
    playerType: String = "",
    animeId: Int? = null,
    isCleanMode: Boolean = false,
    movieBoxDubs: List<com.example.data.moviebox.MovieBoxDubVariant> = emptyList(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()

    val BrandRed = MaterialTheme.colorScheme.primary
    val PureWhite = Color(0xFFFFFFFF)
    val PureBlack = Color(0xFF000000)

    val sharedPrefs = remember(context) { context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE) }
    val effectiveAnimeId = animeId ?: anime?.id ?: 0
    val isCastleTarget = com.example.data.castle.CastleCatalogBridge.isCastleId(effectiveAnimeId)
    val isMovieBoxTarget = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(effectiveAnimeId)
    val resolvedMovieBoxSubject = remember(effectiveAnimeId) {
        if (isMovieBoxTarget) com.example.data.moviebox.MovieBoxCatalogBridge.resolve(effectiveAnimeId) else null
    }
    val resolvedCastleSubject = remember(effectiveAnimeId) {
        if (isCastleTarget) com.example.data.castle.CastleCatalogBridge.resolve(effectiveAnimeId) else null
    }
    var availableDubs by remember(effectiveAnimeId, movieBoxDubs) {
        val cachedDubs = when {
            isCastleTarget -> {
                com.example.data.castle.CastleCatalogBridge.resolveDetail(effectiveAnimeId)
                    ?.let { com.example.data.castle.CastleCatalogBridge.toDubVariants(it) }
                    .orEmpty()
            }
            isMovieBoxTarget -> {
                com.example.data.moviebox.MovieBoxCatalogBridge.resolveDetail(effectiveAnimeId)?.dubs.orEmpty()
            }
            else -> emptyList()
        }
        val initial = when {
            cachedDubs.size > 1 -> cachedDubs
            movieBoxDubs.size > 1 -> movieBoxDubs
            cachedDubs.isNotEmpty() -> cachedDubs
            else -> movieBoxDubs
        }
        mutableStateOf(
            if (isCastleTarget) initial else com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(
                initial,
                resolvedMovieBoxSubject?.subjectId.orEmpty()
            )
        )
    }
    var activeDubSubjectId by remember(effectiveAnimeId) {
        mutableStateOf(resolvedMovieBoxSubject?.subjectId.orEmpty())
    }
    var activeDubLanguage by remember(effectiveAnimeId) {
        mutableStateOf<String?>(null)
    }
    val activeProviderTag = when {
        isCastleTarget -> "CASTLE_DIRECT"
        isMovieBoxTarget -> "MOVIEBOX_DIRECT"
        else -> "DIRECT"
    }
    var isPlayingOffline by remember { mutableStateOf(false) }

    // Ensure dub variants are loaded even when player is launched directly from Home / Search / Continue Watching
    LaunchedEffect(effectiveAnimeId, resolvedMovieBoxSubject?.subjectId, resolvedCastleSubject?.movieId) {
        if (isCastleTarget) {
            val castleSubj = resolvedCastleSubject ?: return@LaunchedEffect
            if (availableDubs.isEmpty()) {
                com.example.data.castle.CastleClient.getDetail(castleSubj.movieId).onSuccess { detail ->
                    com.example.data.castle.CastleCatalogBridge.cacheDetail(effectiveAnimeId, detail)
                    val variants = com.example.data.castle.CastleCatalogBridge.toDubVariants(detail)
                    if (variants.isNotEmpty()) availableDubs = variants
                }
            }
            return@LaunchedEffect
        }
        if (!isMovieBoxTarget) return@LaunchedEffect
        val baseSubj = resolvedMovieBoxSubject ?: return@LaunchedEffect
        if (availableDubs.size <= 1) {
            com.example.data.moviebox.MovieBoxClient.fetchDetail(baseSubj).onSuccess { detail ->
                com.example.data.moviebox.MovieBoxCatalogBridge.cacheDetail(effectiveAnimeId, detail)
                val sorted = com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(
                    detail.dubs,
                    activeDubSubjectId.ifBlank { detail.subject.subjectId }
                )
                if (sorted.isNotEmpty()) {
                    availableDubs = sorted
                }
                if (activeDubSubjectId.isBlank()) {
                    activeDubSubjectId = detail.subject.subjectId
                }
            }
        }
    }

    // Track Guest & User Media Play Activity on Edge Telemetry Engine
    LaunchedEffect(title, activeProviderTag, seasonNumber, episodeNumber) {
        if (title.isNotBlank()) {
            val isMovie = anime?.type.equals("Movie", ignoreCase = true) ||
                episodeInfo.contains("Movie", ignoreCase = true)
            val epLabel = if (isMovie) "Movie" else "S${seasonNumber} E${episodeNumber}"
            com.example.data.analytics.DeviceTelemetryManager.trackMediaPlay(
                context = context,
                title = title,
                category = if (isMovie) "Movie" else "Series",
                server = activeProviderTag,
                episodeInfo = epLabel
            )
        }
    }

    var overlayStepIndex by remember { mutableIntStateOf(2) }
    var overlayStatusText by remember { mutableStateOf("⚡ Connecting to Direct HD Stream...") }
    var currentPlaybackSeconds by remember { mutableIntStateOf(initialProgressSeconds) }
    var playbackDurationSeconds by remember { mutableIntStateOf(if (totalSeconds > 0) totalSeconds else 1440) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val activityRef = remember(context) { context.findActivity() }

    // Lock to landscape and strictly hide status bar & navigation bar during playback
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        if (activity != null) {
            val window = activity.window
            val decorView = window.decorView

            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
            val r1 = Runnable {
                if (com.example.ui.theme.AppThemeConfig.isFullscreenPlayerActive.value) {
                    com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
                }
            }
            val r2 = Runnable {
                if (com.example.ui.theme.AppThemeConfig.isFullscreenPlayerActive.value) {
                    com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
                }
            }
            decorView.postDelayed(r1, 120L)
            decorView.postDelayed(r2, 350L)

            @Suppress("DEPRECATION")
            val sysUiListener = android.view.View.OnSystemUiVisibilityChangeListener { visibility ->
                val isFullscreenHidden = (visibility and android.view.View.SYSTEM_UI_FLAG_FULLSCREEN) != 0 &&
                    (visibility and android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) != 0
                if (!isFullscreenHidden && com.example.ui.theme.AppThemeConfig.isFullscreenPlayerActive.value) {
                    decorView.postDelayed({
                        if (com.example.ui.theme.AppThemeConfig.isFullscreenPlayerActive.value) {
                            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
                        }
                    }, 60L)
                }
            }
            @Suppress("DEPRECATION")
            decorView.setOnSystemUiVisibilityChangeListener(sysUiListener)

            val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus && com.example.ui.theme.AppThemeConfig.isFullscreenPlayerActive.value) {
                    com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
                }
            }
            decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

            onDispose {
                decorView.removeCallbacks(r1)
                decorView.removeCallbacks(r2)
                @Suppress("DEPRECATION")
                decorView.setOnSystemUiVisibilityChangeListener(null)
                try {
                    decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                } catch (_: Exception) {}
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                com.example.util.PipManager.setVideoPlaying(activity, false)
                onProgressUpdate(currentPlaybackSeconds, playbackDurationSeconds, if (isPlayingOffline) "OFFLINE" else activeProviderTag)
                com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, false)
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        } else {
            onDispose {
                com.example.ui.theme.AppThemeConfig.isFullscreenPlayerActive.value = false
                com.example.util.PipManager.setVideoPlaying(null, false)
                onProgressUpdate(currentPlaybackSeconds, playbackDurationSeconds, if (isPlayingOffline) "OFFLINE" else activeProviderTag)
            }
        }
    }

    val isMovie = when {
        resolvedCastleSubject != null -> !resolvedCastleSubject.isTvShow
        resolvedMovieBoxSubject != null -> !resolvedMovieBoxSubject.isSeries
        (isMovieBoxTarget || isCastleTarget) && anime != null ->
            anime.status.equals("MOVIE", ignoreCase = true) || anime.type.equals("MOVIE", ignoreCase = true)
        else -> anime?.isMovie ?: (animeId != null && !com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(animeId) && !com.example.data.castle.CastleCatalogBridge.isCastleId(animeId) && animeId >= 10_000_000)
    }
    val tmdbId = when {
        isMovieBoxTarget || isCastleTarget -> effectiveAnimeId
        animeId != null -> if (animeId >= 10_000_000) animeId - 10_000_000 else animeId
        anime != null -> if (anime.id >= 10_000_000) anime.id - 10_000_000 else anime.id
        else -> 100922
    }

    var directExtractResult by remember { mutableStateOf<ExtractResult?>(null) }
    var isDirectExtracting by remember { mutableStateOf(true) }

    // Re-enforce full immersive mode whenever extraction completes or reloads
    LaunchedEffect(directExtractResult, isDirectExtracting) {
        com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activityRef, true)
        delay(150L)
        com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activityRef, true)
        delay(350L)
        com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activityRef, true)
    }

    val animeDao = remember(context) { com.example.data.local.AnimeDatabase.getDatabase(context).animeDao() }
    val allDbDownloadsState by animeDao.getAllDownloads().collectAsState(initial = null)

    // Direct Native Stream Extraction (checks verified offline download on IO BEFORE hitting network)
    LaunchedEffect(effectiveAnimeId, tmdbId, isMovie, seasonNumber, episodeNumber, reloadKey, activeDubSubjectId, allDbDownloadsState != null) {
        val dbDownloads = allDbDownloadsState ?: return@LaunchedEffect
        val rawId = animeId ?: anime?.id ?: 0
        val effSeason = if (isMovie) 1 else seasonNumber
        val effEp = if (isMovie) 1 else episodeNumber
        val effectiveTitle = (anime?.displayTitle?.takeIf { it.isNotBlank() } ?: title).trim()
        val isSwitchedDub = activeDubSubjectId.isNotBlank() &&
            resolvedMovieBoxSubject?.subjectId?.isNotBlank() == true &&
            activeDubSubjectId != resolvedMovieBoxSubject.subjectId

        val matchingOfflineDownload = if (isSwitchedDub) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dbDownloads.firstOrNull { dl ->
                val validFile = com.example.data.downloader.OfflineDashHelper.isValidOfflineDownload(dl)
                if (!validFile) return@firstOrNull false

                val idMatches = (rawId > 0 && dl.animeId == rawId) ||
                    (!isMovieBoxTarget && tmdbId > 0 && (dl.animeId == tmdbId || dl.animeId == tmdbId + 10_000_000)) ||
                    (effectiveTitle.isNotBlank() && dl.animeTitle.equals(effectiveTitle, ignoreCase = true))

                val epMatches = if (isMovie) {
                    dl.episodeTitle.equals("Full Movie", ignoreCase = true) || (dl.seasonNumber == 1 && dl.episodeNumber == 1)
                } else {
                    dl.seasonNumber == effSeason && dl.episodeNumber == effEp
                }
                idMatches && epMatches
            }
        }

        if (matchingOfflineDownload != null) {
            val dl = matchingOfflineDownload
            val localFile = java.io.File(dl.localM3u8Path)
            val localUriStr = android.net.Uri.fromFile(localFile).toString()
            val offlineSubtitles = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val list = mutableListOf<com.example.data.extractor.ExtractedSubtitleTrack>()
                try {
                    val subMetaFile = java.io.File(dl.localDirPath, "subtitles.json")
                    if (subMetaFile.exists()) {
                        val arr = org.json.JSONArray(subMetaFile.readText())
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val path = obj.optString("path", "")
                            val file = java.io.File(path)
                            if (file.exists() && file.length() > 0L) {
                                list.add(
                                    com.example.data.extractor.ExtractedSubtitleTrack(
                                        lang = obj.optString("lang", "English"),
                                        url = android.net.Uri.fromFile(file).toString(),
                                        isDefault = obj.optBoolean("isDefault", i == 0)
                                    )
                                )
                            }
                        }
                    }
                } catch (_: Exception) {}
                list
            }

            val isM3u8 = dl.localM3u8Path.endsWith(".m3u8", ignoreCase = true)
            val offlineType = when {
                com.example.data.downloader.OfflineDashHelper.isDashMarkerPath(dl.localM3u8Path) -> "dash"
                isM3u8 -> "hls"
                else -> "mp4"
            }
            isPlayingOffline = true
            directExtractResult = ExtractResult(
                url = localUriStr,
                headers = emptyMap(),
                sourceName = "Offline (${dl.quality})",
                subtitleTracks = offlineSubtitles,
                streamLinks = listOf(
                    com.example.data.extractor.ExtractedStreamLink(
                        id = "offline_${dl.id}",
                        name = "Offline (${dl.quality})",
                        quality = dl.quality,
                        url = localUriStr,
                        type = offlineType,
                        audio = dl.language,
                        headers = emptyMap(),
                        subtitles = offlineSubtitles
                    )
                )
            )
            isDirectExtracting = false
            return@LaunchedEffect
        }

        isPlayingOffline = false
        isDirectExtracting = true
        directExtractResult = null
        overlayStepIndex = 2
        overlayStatusText = if (!activeDubLanguage.isNullOrBlank()) {
            "Switching audio to $activeDubLanguage..."
        } else {
            "⚡ Connecting to Direct HD Stream..."
        }

        val targetDub = availableDubs.firstOrNull { it.subjectId == activeDubSubjectId && activeDubSubjectId.isNotBlank() }
        val overrideSubj = if (targetDub != null && resolvedMovieBoxSubject != null) {
            resolvedMovieBoxSubject.copy(
                subjectId = targetDub.subjectId,
                detailPath = targetDub.detailPath.ifBlank { resolvedMovieBoxSubject.detailPath }
            )
        } else null

        val extracted: ExtractResult? = com.example.data.castle.CastleStreamBridge.resolveWithAutoBackup(
            localId = effectiveAnimeId,
            anime = anime,
            titleFallback = title,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            overrideMovieBoxSubject = overrideSubj,
            audioLabelOverride = targetDub?.language ?: activeDubLanguage,
            castleLanguageOverride = if (isCastleTarget) activeDubSubjectId.ifBlank { activeDubLanguage } else null,
            onStatusUpdate = { statusMsg -> overlayStatusText = statusMsg }
        )

        isDirectExtracting = false
        if (extracted != null && extracted.url.isNotBlank()) {
            directExtractResult = extracted
            overlayStepIndex = 3
        }
    }

    val handleClose = {
        onProgressUpdate(currentPlaybackSeconds, playbackDurationSeconds, if (isPlayingOffline) "OFFLINE" else activeProviderTag)
        onClose()
    }

    BackHandler {
        handleClose()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .testTag("fullscreen_media_player")
    ) {
        if (isDirectExtracting) {
            val backdropUrl = anime?.bannerImage?.takeIf { it.isNotBlank() } ?: anime?.coverImage?.displayImage
            MaQiPlayerOpeningOverlay(
                title = anime?.displayTitle?.takeIf { it.isNotBlank() } ?: title,
                subtitle = if (isMovie) "Movie • HD" else "Season $seasonNumber • Episode $episodeNumber",
                providerName = "Direct HD Stream",
                statusText = overlayStatusText,
                backdropUrl = backdropUrl,
                logoUrl = anime?.logoUrl,
                isFullscreen = true,
                stepIndex = overlayStepIndex,
                totalSteps = 3,
                latencyBadge = null,
                isFallbackSwitching = false,
                onCloseClick = {
                    haptic()
                    handleClose()
                },
                bottomServerSwitcher = null,
                modifier = Modifier.fillMaxSize()
            )
        } else if (directExtractResult != null) {
            var showInPlayerDownloadSheet by remember { mutableStateOf(false) }
            val activeDirectResult = directExtractResult!!
            val thumbUrl = anime?.bannerImage ?: anime?.coverImage?.displayImage
            val epCount = anime?.seasons?.firstOrNull { it.season_number == seasonNumber }?.episode_count
                ?: anime?.episodes
                ?: 1
            val metaSubjectId = activeDubSubjectId.ifBlank { resolvedMovieBoxSubject?.subjectId.orEmpty() }
            var episodeMetaMap by remember(metaSubjectId, seasonNumber, isMovie) {
                mutableStateOf<Map<Int, com.example.data.moviebox.MovieBoxEpisodeMeta>>(emptyMap())
            }
            LaunchedEffect(metaSubjectId, seasonNumber, isMovie, isPlayingOffline, isCastleTarget) {
                if (!isMovie && !isPlayingOffline && !isCastleTarget && metaSubjectId.isNotBlank() && seasonNumber > 0) {
                    episodeMetaMap = try {
                        com.example.data.moviebox.MovieBoxMobileBff.fetchEpisodeMetadata(metaSubjectId, seasonNumber)
                    } catch (_: Exception) {
                        emptyMap()
                    }
                }
            }
            val playerEpisodes = remember(epCount, thumbUrl, seasonNumber, isMovie, episodeMetaMap) {
                if (isMovie) {
                    emptyList()
                } else {
                    (1..epCount.coerceAtLeast(1)).map { epNum ->
                        val meta = episodeMetaMap[epNum]
                        PlayerEpisodeItem(
                            episodeNumber = epNum,
                            title = meta?.title?.takeIf { it.isNotBlank() } ?: "Episode : $epNum",
                            subtitle = meta?.overview?.takeIf { it.isNotBlank() } ?: "Episode #$seasonNumber.$epNum",
                            thumbnailUrl = meta?.thumbnailUrl?.takeIf { it.startsWith("http") } ?: thumbUrl
                        )
                    }
                }
            }
            val playerSwitchScope = rememberCoroutineScope()
            var isSwitchingServer by remember(effectiveAnimeId, seasonNumber, episodeNumber) { mutableStateOf(false) }
            val activeServerLabel = if (activeDirectResult.sourceName.contains("Castle", ignoreCase = true)) "Kuro" else "Mochi"

            NativePlayerScreen(
                result = activeDirectResult,
                title = anime?.displayTitle?.takeIf { it.isNotBlank() } ?: title,
                subtitle = if (isMovie) "Movie • HD" else "Season $seasonNumber • Episode $episodeNumber",
                seasonTitle = "Season $seasonNumber",
                currentEpisodeNumber = episodeNumber,
                isMovie = isMovie,
                episodes = playerEpisodes,
                defaultThumbnailUrl = thumbUrl,
                initialProgressSeconds = currentPlaybackSeconds,
                onProgressUpdate = { curSec, durSec ->
                    currentPlaybackSeconds = curSec
                    playbackDurationSeconds = durSec
                    onProgressUpdate(curSec, durSec, if (isPlayingOffline) "OFFLINE" else activeProviderTag)
                },
                onSelectEpisode = { nextEp ->
                    onEpisodeClick(nextEp)
                },
                onPreviousEpisode = if (!isMovie && episodeNumber > 1) {
                    { onEpisodeClick(episodeNumber - 1) }
                } else null,
                onNextEpisode = if (!isMovie && episodeNumber < epCount) {
                    { onEpisodeClick(episodeNumber + 1) }
                } else null,
                isFullscreen = true,
                onToggleFullscreen = null,
                externalServers = if (isPlayingOffline) emptyList() else listOf("Mochi", "Kuro"),
                selectedExternalServer = activeServerLabel,
                onSelectExternalServer = if (isPlayingOffline) null else { srv ->
                    if (!isSwitchingServer && srv != activeServerLabel) {
                        isSwitchingServer = true
                        com.example.ui.components.MaQiToaster.info("Switching to $srv...")
                        playerSwitchScope.launch {
                            val switched = try {
                                if (srv == "Kuro") {
                                    com.example.data.castle.CastleStreamBridge.resolveToExtractResult(
                                        localId = if (isCastleTarget) effectiveAnimeId else 0,
                                        anime = if (isCastleTarget) anime else anime?.copy(id = 0, rawId = null),
                                        titleFallback = title,
                                        seasonNumber = seasonNumber,
                                        episodeNumber = episodeNumber,
                                        languageIdOrName = if (isCastleTarget) activeDubSubjectId.ifBlank { activeDubLanguage } else null
                                    )
                                } else {
                                    com.example.data.castle.CastleStreamBridge.resolveMovieBoxBackup(
                                        anime = anime,
                                        titleFallback = title,
                                        seasonNumber = seasonNumber,
                                        episodeNumber = episodeNumber,
                                        audioLabelOverride = activeDubLanguage
                                    )
                                }
                            } catch (_: Exception) {
                                null
                            } finally {
                                isSwitchingServer = false
                            }
                            if (switched != null && switched.url.isNotBlank()) {
                                directExtractResult = switched
                                com.example.ui.components.MaQiToaster.success("Switched to $srv")
                            } else {
                                val reason = if (srv == "Kuro") {
                                    com.example.data.castle.CastleStreamBridge.lastErrorMessage?.takeIf { it.isNotBlank() }
                                        ?: "Unavailable on Kuro for this title"
                                } else {
                                    "Unavailable on Mochi for this title"
                                }
                                com.example.ui.components.MaQiToaster.warning("$srv: $reason")
                            }
                        }
                    }
                },
                audioDubs = availableDubs,
                selectedAudioDubSubjectId = activeDubSubjectId,
                onSelectAudioDub = { dub ->
                    if (dub.subjectId.isNotBlank() && dub.subjectId != activeDubSubjectId) {
                        activeDubLanguage = dub.language
                        activeDubSubjectId = dub.subjectId
                    }
                },
                onBackClick = { handleClose() },
                onError = {},
                onDownloadClick = {
                    showInPlayerDownloadSheet = true
                },
                onRefreshStream = if (isPlayingOffline) null else {
                    {
                        val targetDub = availableDubs.firstOrNull {
                            it.subjectId == activeDubSubjectId && activeDubSubjectId.isNotBlank()
                        }
                        val overrideSubj = if (targetDub != null && resolvedMovieBoxSubject != null) {
                            resolvedMovieBoxSubject.copy(
                                subjectId = targetDub.subjectId,
                                detailPath = targetDub.detailPath.ifBlank { resolvedMovieBoxSubject.detailPath }
                            )
                        } else null
                        com.example.data.castle.CastleStreamBridge.resolveWithAutoBackup(
                            localId = effectiveAnimeId,
                            anime = anime,
                            titleFallback = title,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            overrideMovieBoxSubject = overrideSubj,
                            audioLabelOverride = targetDub?.language ?: activeDubLanguage,
                            castleLanguageOverride = if (isCastleTarget) activeDubSubjectId.ifBlank { activeDubLanguage } else null,
                            onStatusUpdate = {}
                        )
                    }
                },
                onLoadBackup1080p = if (!isPlayingOffline && (isCastleTarget || activeDirectResult.sourceName.contains("Castle", ignoreCase = true))) {
                    {
                        com.example.data.castle.CastleStreamBridge.fetchMovieBoxUpgrade(
                            primary = activeDirectResult,
                            anime = anime,
                            titleFallback = title,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            audioLabelOverride = activeDubLanguage
                        )
                    }
                } else null,
                modifier = Modifier.fillMaxSize()
            )

            if (showInPlayerDownloadSheet) {
                val resolvedId = anime?.id ?: animeId ?: title.hashCode()
                val mediaTypeTag = if (isMovie) "movie" else "tv"
                val playerBulkEpisodes = remember(resolvedId, epCount, seasonNumber, isMovie, mediaTypeTag) {
                    if (isMovie) {
                        emptyList()
                    } else {
                        (1..epCount.coerceAtLeast(1)).map { epNum ->
                            com.example.ui.components.BulkEpisodeItem(
                                episodeNumber = epNum,
                                seasonNumber = seasonNumber,
                                title = "Episode $epNum",
                                pageUrl = "tmdb://$mediaTypeTag/$resolvedId/$seasonNumber/$epNum"
                            )
                        }
                    }
                }
                com.example.ui.components.DownloadOptionsBottomSheet(
                    visible = showInPlayerDownloadSheet,
                    onDismiss = { showInPlayerDownloadSheet = false },
                    animeId = resolvedId,
                    animeTitle = anime?.displayTitle?.takeIf { it.isNotBlank() } ?: title,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = if (isMovie) "Full Movie" else "Episode $episodeNumber",
                    thumbnail = thumbUrl,
                    pageUrl = "tmdb://$mediaTypeTag/$resolvedId/$seasonNumber/$episodeNumber",
                    currentServerName = activeDirectResult.sourceName,
                    isMovie = isMovie,
                    preExtractedResult = activeDirectResult,
                    episodeList = playerBulkEpisodes,
                    audioDubs = availableDubs,
                    activeDubSubjectId = activeDubSubjectId
                )
            }
        } else {
            // Native Direct Stream retry view when extraction returns no links
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PureBlack),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 28.dp)
                ) {
                    val activeMode = com.example.data.castle.ContentSourceManager.mode.value
                    val castleReason = com.example.data.castle.CastleStreamBridge.lastErrorMessage
                    val isCastlePreviewOnly = com.example.data.castle.CastleStreamBridge.lastErrorIsPreviewOnly
                    val castlePreviewResult = com.example.data.castle.CastleStreamBridge.lastPreviewResult
                    val showMovieBoxBackupAction = (activeMode == com.example.data.castle.ContentSourceMode.CASTLE || isCastleTarget)
                    var isTryingMovieBoxBackup by remember { mutableStateOf(false) }
                    var backupErrorNote by remember { mutableStateOf<String?>(null) }
                    val errorScope = rememberCoroutineScope()

                    val errorTitle = when {
                        isCastlePreviewOnly && (activeMode == com.example.data.castle.ContentSourceMode.CASTLE || isCastleTarget) ->
                            "Preview Only on Kuro"
                        activeMode == com.example.data.castle.ContentSourceMode.CASTLE || isCastleTarget ->
                            if (activeMode == com.example.data.castle.ContentSourceMode.AUTO) "Stream Busy or Unavailable" else "Unavailable on Kuro"
                        activeMode == com.example.data.castle.ContentSourceMode.MOVIEBOX -> "Unavailable on Mochi"
                        else -> "Direct Stream Busy or Unavailable"
                    }
                    val errorDesc = when {
                        backupErrorNote != null -> backupErrorNote!!
                        activeMode == com.example.data.castle.ContentSourceMode.CASTLE && isCastlePreviewOnly ->
                            "Preview only. Play full via Mochi."
                        activeMode == com.example.data.castle.ContentSourceMode.CASTLE ->
                            if (!castleReason.isNullOrBlank()) "$castleReason." else "Try Mochi or retry."
                        activeMode == com.example.data.castle.ContentSourceMode.MOVIEBOX ->
                            "Unavailable on Mochi right now."
                        else -> "Stream failed. Tap Retry."
                    }
                    Text(
                        text = errorTitle,
                        color = PureWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorDesc,
                        color = PureWhite.copy(alpha = 0.68f),
                        fontSize = 13.sp,
                        fontFamily = MazzardFontFamily,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    if (showMovieBoxBackupAction) {
                        Button(
                            onClick = {
                                if (isTryingMovieBoxBackup) return@Button
                                haptic()
                                backupErrorNote = null
                                isTryingMovieBoxBackup = true
                                errorScope.launch {
                                    val backupResult = com.example.data.castle.CastleStreamBridge.resolveMovieBoxBackup(
                                        anime = anime,
                                        titleFallback = title,
                                        seasonNumber = seasonNumber,
                                        episodeNumber = episodeNumber,
                                        audioLabelOverride = activeDubLanguage,
                                        onStatusUpdate = { overlayStatusText = it }
                                    )
                                    isTryingMovieBoxBackup = false
                                    if (backupResult != null && backupResult.url.isNotBlank()) {
                                        directExtractResult = backupResult
                                        overlayStepIndex = 3
                                    } else {
                                        backupErrorNote = "Not found on Mochi either. Try retrying or switching audio."
                                    }
                                }
                            },
                            enabled = !isTryingMovieBoxBackup,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandRed,
                                contentColor = LocalOnThemeColor.current
                            ),
                            modifier = Modifier.testTag("play_moviebox_backup_btn")
                        ) {
                            Text(
                                text = when {
                                    isTryingMovieBoxBackup -> "Loading Mochi..."
                                    isMovie -> "Play Full Movie (Mochi)"
                                    else -> "Play on Mochi"
                                },
                                color = LocalOnThemeColor.current,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (isCastlePreviewOnly && castlePreviewResult != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    haptic()
                                    directExtractResult = castlePreviewResult
                                    overlayStepIndex = 3
                                },
                                modifier = Modifier.testTag("watch_castle_preview_btn")
                            ) {
                                Text("Watch Kuro Preview", color = PureWhite, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                haptic()
                                backupErrorNote = null
                                reloadKey++
                            },
                            modifier = Modifier.testTag("retry_direct_stream_btn")
                        ) {
                            Text("Retry Kuro", color = PureWhite.copy(alpha = 0.8f))
                        }
                    } else {
                        Button(
                            onClick = {
                                haptic()
                                reloadKey++
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandRed,
                                contentColor = LocalOnThemeColor.current
                            ),
                            modifier = Modifier.testTag("retry_direct_stream_btn")
                        ) {
                            Text("⚡ Retry Direct Stream", color = LocalOnThemeColor.current, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { handleClose() },
                        modifier = Modifier.testTag("player_error_back_btn")
                    ) {
                        Text("Go Back", color = PureWhite.copy(alpha = 0.65f))
                    }
                }
            }
        }
    }
}
