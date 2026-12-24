package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.downloader.DownloadManager
import com.example.data.downloader.DownloadProgress
import com.example.data.downloader.DownloadState
import com.example.data.downloader.HlsParser
import com.example.data.downloader.MasterPlaylistInfo
import com.example.data.downloader.VideoQualityVariant
import com.example.data.extractor.ExtractResult
import com.example.data.extractor.ExtractedSubtitleTrack
import com.example.data.local.AnimeDatabase
import com.example.data.moviebox.MovieBoxCatalogBridge
import com.example.data.moviebox.MovieBoxDubVariant
import com.example.data.moviebox.MovieBoxStreamBridge
import com.example.data.moviebox.MovieBoxSubject
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class BulkEpisodeItem(
    val episodeNumber: Int,
    val seasonNumber: Int,
    val title: String,
    val pageUrl: String = ""
)

private data class DownloadableQualityItem(
    val key: String,
    val qualityLabel: String,
    val height: Int,
    val estimatedSizeMb: Double,
    val isRealSize: Boolean,
    val directUrl: String,
    val headers: Map<String, String>,
    val subtitles: List<ExtractedSubtitleTrack>,
    val audioLabel: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadOptionsBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    animeId: Int,
    animeTitle: String,
    seasonNumber: Int,
    episodeNumber: Int,
    episodeTitle: String,
    thumbnail: String?,
    pageUrl: String,
    currentServerName: String = "Server 1",
    isMovie: Boolean = false,
    preExtractedResult: ExtractResult? = null,
    episodeList: List<BulkEpisodeItem> = emptyList(),
    audioDubs: List<MovieBoxDubVariant> = emptyList(),
    activeDubSubjectId: String = ""
) {
    if (!visible) return

    val context = LocalContext.current
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val activeDownloadsMap by DownloadManager.activeDownloads.collectAsState()
    val animeDao = remember(context) { AnimeDatabase.getDatabase(context).animeDao() }
    val completedDownloads by animeDao.getAllDownloads().collectAsState(initial = emptyList())

    val sortedDubs = remember(audioDubs, activeDubSubjectId) {
        MovieBoxCatalogBridge.sortDubsForIndia(audioDubs, activeDubSubjectId)
    }
    var selectedDubSubjectId by remember(animeId, activeDubSubjectId, sortedDubs) {
        mutableStateOf(
            activeDubSubjectId.ifBlank { sortedDubs.firstOrNull()?.subjectId.orEmpty() }
        )
    }
    val selectedDub = remember(sortedDubs, selectedDubSubjectId) {
        sortedDubs.firstOrNull { it.subjectId == selectedDubSubjectId }
    }

    var isLoadingInfo by remember { mutableStateOf(true) }
    var extractionError by remember { mutableStateOf<AppErrorInfo?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var extractedResult by remember { mutableStateOf<ExtractResult?>(preExtractedResult) }
    var playlistInfo by remember { mutableStateOf<MasterPlaylistInfo?>(null) }
    var selectedLanguage by remember(animeId, activeDubSubjectId) {
        mutableStateOf(
            sortedDubs.firstOrNull { it.subjectId == activeDubSubjectId }?.language
                ?: sortedDubs.firstOrNull()?.language
                ?: "Hindi Dub"
        )
    }
    var selectedQualityKey by remember(animeId, seasonNumber) { mutableStateOf("") }

    val distinctEpisodes = remember(episodeList, seasonNumber) {
        episodeList
            .distinctBy { "${it.seasonNumber}_${it.episodeNumber}" }
            .sortedBy { it.episodeNumber }
    }
    val isBulkSeriesMode = !isMovie && distinctEpisodes.size > 1
    val effectiveSeason = if (isMovie) 1 else seasonNumber
    val effectiveEpisode = if (isMovie) 1 else episodeNumber

    val selectedEpisodeNumbers = remember(animeId, effectiveSeason, distinctEpisodes.size) {
        val defaultEp = distinctEpisodes.firstOrNull { it.episodeNumber == effectiveEpisode }?.episodeNumber
            ?: distinctEpisodes.firstOrNull()?.episodeNumber
        mutableStateListOf<Int>().apply {
            if (defaultEp != null) add(defaultEp)
        }
    }

    val isUsingInitialDub = selectedDubSubjectId.isBlank() ||
        selectedDubSubjectId == activeDubSubjectId ||
        sortedDubs.size <= 1

    LaunchedEffect(pageUrl, preExtractedResult, selectedDubSubjectId, retryNonce) {
        isLoadingInfo = true
        extractionError = null
        withContext(Dispatchers.IO) {
            try {
                val baseSubject = if (MovieBoxCatalogBridge.isMovieBoxId(animeId)) {
                    MovieBoxCatalogBridge.resolve(animeId)
                } else null
                val targetDub = sortedDubs.firstOrNull {
                    it.subjectId == selectedDubSubjectId && selectedDubSubjectId.isNotBlank()
                }
                val overrideSubject = when {
                    !isUsingInitialDub && targetDub != null && baseSubject != null -> baseSubject.copy(
                        subjectId = targetDub.subjectId,
                        detailPath = targetDub.detailPath.ifBlank { baseSubject.detailPath }
                    )
                    !isUsingInitialDub && targetDub != null -> MovieBoxSubject(
                        subjectId = targetDub.subjectId,
                        detailPath = targetDub.detailPath,
                        title = animeTitle,
                        subjectType = if (isMovie) 1 else 2
                    )
                    else -> null
                }

                val preHasDownloadable = preExtractedResult?.let { pre ->
                    val pool = (pre.downloadLinks + pre.streamLinks)
                    if (pool.isNotEmpty()) {
                        pool.any { !it.type.equals("dash", ignoreCase = true) && !it.url.contains(".mpd", ignoreCase = true) }
                    } else {
                        !pre.url.contains(".mpd", ignoreCase = true)
                    }
                } ?: false
                val result: ExtractResult? = if (isUsingInitialDub && preExtractedResult != null && preHasDownloadable) {
                    preExtractedResult
                } else {
                    MovieBoxStreamBridge.resolveToExtractResult(
                        localId = animeId,
                        titleFallback = animeTitle,
                        seasonNumber = effectiveSeason,
                        episodeNumber = effectiveEpisode,
                        overrideSubject = overrideSubject,
                        audioLabelOverride = targetDub?.language,
                        preferLegacyWebH5 = true
                    )
                }

                extractedResult = result

                if (result != null) {
                    val isDirectMp4 = result.url.lowercase().contains(".mp4") ||
                        result.url.lowercase().contains("hakunaymatata") ||
                        result.streamLinks.any { it.type.equals("mp4", ignoreCase = true) }

                    val isDashStream = result.url.contains(".mpd", ignoreCase = true) ||
                        result.streamLinks.firstOrNull { it.url == result.url }?.type.equals("dash", ignoreCase = true)
                    val parsedHls = if (!isDashStream && (!isDirectMp4 || result.url.contains(".m3u8", ignoreCase = true))) {
                        try {
                            HlsParser.parseMasterPlaylist(result)
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }

                    withContext(Dispatchers.Main) {
                        playlistInfo = parsedHls
                        if (targetDub != null) {
                            selectedLanguage = targetDub.language
                        } else {
                            val mergedPool = (result.downloadLinks + result.streamLinks).distinctBy { it.url }
                            val linkAudios = mergedPool.map { it.audio.ifBlank { "Hindi Dub" } }.distinct()
                            val hlsAudios = parsedHls?.audioTracks?.map { it.name }.orEmpty()
                            val allAudios = (linkAudios + hlsAudios).distinct()
                            if (allAudios.isNotEmpty()) {
                                val hindiMatch = allAudios.firstOrNull {
                                    it.contains("hindi", ignoreCase = true) ||
                                        it.equals("hi", ignoreCase = true) ||
                                        it.equals("hin", ignoreCase = true)
                                }
                                selectedLanguage = hindiMatch ?: allAudios.first()
                            }
                        }
                        extractionError = null
                        isLoadingInfo = false
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        extractionError = AppErrorFormatter.fromRawMessage(
                            "Unable to extract stream for $animeTitle",
                            "download"
                        )
                        isLoadingInfo = false
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    extractionError = AppErrorFormatter.fromThrowable(e, "download")
                    isLoadingInfo = false
                }
            }
        }
    }

    val availableLanguages = remember(extractedResult, playlistInfo) {
        val res = extractedResult
        val pool = if (res != null) (res.downloadLinks + res.streamLinks).distinctBy { it.url } else emptyList()
        val fromLinks = pool
            .map { it.audio.ifBlank { "Hindi Dub" } }
            .distinct()
        val fromHls = playlistInfo?.audioTracks
            ?.map { it.name }
            ?.distinct()
            .orEmpty()
        (fromLinks + fromHls).distinct()
    }

    val qualityItems = remember(extractedResult, playlistInfo, selectedLanguage, selectedDub, isMovie, pageUrl) {
        val list = mutableListOf<DownloadableQualityItem>()
        val res = extractedResult
        val activeAudioLabel = selectedDub?.language ?: selectedLanguage
        val candidatePool = if (res != null) {
            (res.downloadLinks + res.streamLinks).distinctBy { it.url }
        } else {
            emptyList()
        }

        if (res != null && candidatePool.isNotEmpty()) {
            val matchingLinks = candidatePool.filter {
                selectedDub != null ||
                    it.audio.equals(activeAudioLabel, ignoreCase = true) ||
                    (activeAudioLabel.contains("hindi", ignoreCase = true) &&
                        (it.audio.contains("hindi", ignoreCase = true) || it.audio.contains("multi", ignoreCase = true))) ||
                    availableLanguages.size <= 1
            }.ifEmpty { candidatePool }

            val hlsVariants = playlistInfo?.videoVariants.orEmpty()
            val firstLink = matchingLinks.first()

            if (firstLink.type.equals("hls", ignoreCase = true) && hlsVariants.size > 1 && matchingLinks.none { it.type.equals("mp4", ignoreCase = true) }) {
                hlsVariants.forEach { v ->
                    val qLabel = if (v.height >= 2160) "4K" else "${v.height}p"
                    list.add(
                        DownloadableQualityItem(
                            key = "${qLabel}_${activeAudioLabel}",
                            qualityLabel = qLabel,
                            height = v.height,
                            estimatedSizeMb = v.estimatedSizeMb,
                            isRealSize = false,
                            directUrl = res.url,
                            headers = firstLink.headers.ifEmpty { res.headers },
                            subtitles = firstLink.subtitles.ifEmpty { res.subtitleTracks },
                            audioLabel = activeAudioLabel
                        )
                    )
                }
            } else {
                val seenHeights = mutableSetOf<Int>()
                matchingLinks.forEach { link ->
                    val height = when {
                        link.quality.contains("2160") || link.quality.contains("4K", ignoreCase = true) -> 2160
                        link.quality.contains("1080") -> 1080
                        link.quality.contains("720") -> 720
                        link.quality.contains("480") -> 480
                        link.quality.contains("360") -> 360
                        else -> 1080
                    }
                    if (seenHeights.add(height) && list.size < 5) {
                        val isReal = link.sizeBytes > 0L
                        val realMb = if (isReal) {
                            link.sizeBytes.toDouble() / (1024.0 * 1024.0)
                        } else {
                            estimateSizeMb(height, isMovie)
                        }
                        val qLabel = if (height >= 2160) "4K" else "${height}p"
                        list.add(
                            DownloadableQualityItem(
                                key = "${qLabel}_${link.id}",
                                qualityLabel = qLabel,
                                height = height,
                                estimatedSizeMb = realMb,
                                isRealSize = isReal,
                                directUrl = link.url,
                                headers = link.headers.ifEmpty { res.headers },
                                subtitles = link.subtitles.ifEmpty { res.subtitleTracks },
                                audioLabel = selectedDub?.language ?: link.audio.ifBlank { activeAudioLabel }
                            )
                        )
                    }
                }
            }
        } else {
            val variants = playlistInfo?.videoVariants ?: listOf(
                VideoQualityVariant(1080, 3_800_000L, "1080p", pageUrl, estimateSizeMb(1080, isMovie), null),
                VideoQualityVariant(720, 2_200_000L, "720p", pageUrl, estimateSizeMb(720, isMovie), null),
                VideoQualityVariant(480, 1_200_000L, "480p", pageUrl, estimateSizeMb(480, isMovie), null)
            )
            variants.forEach { v ->
                val qLabel = if (v.height >= 2160) "4K" else "${v.height}p"
                list.add(
                    DownloadableQualityItem(
                        key = qLabel,
                        qualityLabel = qLabel,
                        height = v.height,
                        estimatedSizeMb = v.estimatedSizeMb,
                        isRealSize = false,
                        directUrl = res?.url ?: "",
                        headers = res?.headers ?: emptyMap(),
                        subtitles = res?.subtitleTracks ?: emptyList(),
                        audioLabel = activeAudioLabel
                    )
                )
            }
        }
        list.sortedByDescending { it.height }
    }

    val selectedQualityItem = remember(qualityItems, selectedQualityKey) {
        qualityItems.firstOrNull { it.qualityLabel == selectedQualityKey }
            ?: qualityItems.firstOrNull()
    }

    LaunchedEffect(qualityItems) {
        if (qualityItems.isNotEmpty() && qualityItems.none { it.qualityLabel == selectedQualityKey }) {
            selectedQualityKey = qualityItems.first().qualityLabel
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101118),
        scrimColor = Color.Black.copy(alpha = 0.72f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f))
            )
        },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
        ) {
            // 1. HEADER
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 54.dp, height = 70.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1C1D2A))
                ) {
                    if (!thumbnail.isNullOrBlank()) {
                        AsyncImage(
                            model = thumbnail,
                            contentDescription = animeTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isMovie -> animeTitle
                            isBulkSeriesMode -> animeTitle
                            else -> episodeTitle.ifBlank { "Episode $episodeNumber" }
                        },
                        color = PureWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Text(
                        text = when {
                            isMovie -> "Movie"
                            isBulkSeriesMode -> "Season $effectiveSeason • ${distinctEpisodes.size} Episodes"
                            else -> "S$seasonNumber E$episodeNumber • $animeTitle"
                        },
                        color = Color(0xFF9E9EAF),
                        fontSize = 12.sp,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("download_sheet_close_btn")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(Color(0xFF1D1E2C), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 1.dp)

            // 2. AUDIO LANGUAGE SELECTOR (MovieBox dubs take priority when available)
            if (sortedDubs.size > 1) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Audio Language",
                    color = Color(0xFF8E8FA3),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )
                Spacer(modifier = Modifier.height(8.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(sortedDubs, key = { it.subjectId }) { dub ->
                        val isSelected = dub.subjectId == selectedDubSubjectId
                        Surface(
                            onClick = {
                                if (dub.subjectId != selectedDubSubjectId) {
                                    selectedDubSubjectId = dub.subjectId
                                    selectedLanguage = dub.language
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) themeColor else Color(0xFF191A26),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) themeColor else Color.White.copy(alpha = 0.10f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("download_dub_${dub.subjectId}")
                        ) {
                            Text(
                                text = dub.language,
                                color = if (isSelected) onThemeColor else Color(0xFFD0D0E0),
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = MazzardFontFamily,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            } else if (availableLanguages.size > 1) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Audio Language",
                    color = Color(0xFF8E8FA3),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )
                Spacer(modifier = Modifier.height(8.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(availableLanguages) { langName ->
                        val isSelected = selectedLanguage.equals(langName, ignoreCase = true)
                        Surface(
                            onClick = { selectedLanguage = langName },
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) themeColor else Color(0xFF191A26),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) themeColor else Color.White.copy(alpha = 0.10f)
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = langName,
                                color = if (isSelected) onThemeColor else Color(0xFFD0D0E0),
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = MazzardFontFamily,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isLoadingInfo) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = themeColor,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Loading download options...",
                            color = Color(0xFFA0A2B6),
                            fontSize = 12.5.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            } else if (extractionError != null && extractedResult == null) {
                MaQiInlineErrorCard(
                    error = extractionError!!,
                    onRetry = { retryNonce++ },
                    retryLabel = "Retry",
                    secondaryLabel = "Close",
                    onSecondaryClick = onDismiss,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else if (isBulkSeriesMode) {
                // =====================================================
                // BULK EPISODE DOWNLOAD UI (Series with >1 episode)
                // =====================================================
                val activeQuality = selectedQualityItem
                val activeQualityLabel = activeQuality?.qualityLabel ?: "1080p"
                val activeAudioLabel = activeQuality?.audioLabel ?: (selectedDub?.language ?: selectedLanguage)
                val shortAudioLabel = activeAudioLabel.replace(" Dub", "", ignoreCase = true).trim().ifBlank { activeAudioLabel }

                Text(
                    text = "Select Quality",
                    color = Color(0xFF8E8FA3),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )
                Spacer(modifier = Modifier.height(8.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(qualityItems, key = { it.key }) { item ->
                        val isSelected = item.qualityLabel == activeQualityLabel
                        val sizeStr = formatMbSize(item.estimatedSizeMb)
                        val sizeLabel = if (item.isRealSize) sizeStr else "~$sizeStr"
                        Surface(
                            onClick = { selectedQualityKey = item.qualityLabel },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) themeColor else Color(0xFF191A26),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) themeColor else Color.White.copy(alpha = 0.10f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("bulk_quality_${item.qualityLabel}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = item.qualityLabel,
                                    color = if (isSelected) onThemeColor else PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = sizeLabel,
                                    color = if (isSelected) onThemeColor.copy(alpha = 0.8f) else Color(0xFF8E8FA3),
                                    fontSize = 11.5.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val completedEpNumbers = remember(completedDownloads, activeDownloadsMap, animeId, effectiveSeason, activeQualityLabel, activeAudioLabel) {
                    distinctEpisodes.mapNotNull { ep ->
                        val dlId = DownloadManager.generateDownloadId(
                            animeId = animeId,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            quality = activeQualityLabel,
                            language = activeAudioLabel
                        )
                        val inDb = completedDownloads.any {
                            it.id == dlId &&
                                (it.state == "COMPLETED" || it.state == "DONE") &&
                                it.localM3u8Path.isNotBlank() &&
                                File(it.localM3u8Path).let { f -> f.exists() && f.isFile && f.length() > 100 * 1024L }
                        }
                        if (inDb || activeDownloadsMap[dlId]?.state == DownloadState.COMPLETED) ep.episodeNumber else null
                    }.toSet()
                }
                val selectableEpNumbers = remember(distinctEpisodes, completedEpNumbers) {
                    distinctEpisodes.map { it.episodeNumber }.filterNot { it in completedEpNumbers }
                }
                val selectedSelectableCount = selectedEpisodeNumbers.count { it in selectableEpNumbers }
                val allSelectableSelected = selectableEpNumbers.isNotEmpty() && selectedSelectableCount == selectableEpNumbers.size

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Episodes ($selectedSelectableCount/${distinctEpisodes.size})",
                        color = Color(0xFF8E8FA3),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily
                    )

                    Surface(
                        onClick = {
                            selectedEpisodeNumbers.clear()
                            if (!allSelectableSelected) {
                                selectedEpisodeNumbers.addAll(selectableEpNumbers)
                            }
                        },
                        enabled = selectableEpNumbers.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        color = if (allSelectableSelected) themeColor.copy(alpha = 0.16f) else Color(0xFF191A26),
                        border = BorderStroke(
                            1.dp,
                            if (allSelectableSelected) themeColor.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.10f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_select_all_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (allSelectableSelected) Icons.Default.Close else Icons.Default.Check,
                                contentDescription = null,
                                tint = if (allSelectableSelected) themeColor else Color(0xFFD0D0E0),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (allSelectableSelected) "Clear" else "Select All",
                                color = if (allSelectableSelected) themeColor else Color(0xFFD0D0E0),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                ) {
                    items(distinctEpisodes, key = { "${it.seasonNumber}_${it.episodeNumber}" }) { ep ->
                        val dlId = DownloadManager.generateDownloadId(
                            animeId = animeId,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            quality = activeQualityLabel,
                            language = activeAudioLabel
                        )
                        val activeProgress = activeDownloadsMap[dlId]
                        val isCompleted = ep.episodeNumber in completedEpNumbers
                        val isChecked = !isCompleted && selectedEpisodeNumbers.contains(ep.episodeNumber)
                        val sizeStr = activeQuality?.let {
                            val s = formatMbSize(it.estimatedSizeMb)
                            if (it.isRealSize) s else "~$s"
                        } ?: ""

                        BulkEpisodeCheckRow(
                            episode = ep,
                            checked = isChecked,
                            isCompleted = isCompleted,
                            activeProgress = activeProgress,
                            sizeHint = sizeStr,
                            themeColor = themeColor,
                            onThemeColor = onThemeColor,
                            onToggle = {
                                if (!isCompleted) {
                                    if (selectedEpisodeNumbers.contains(ep.episodeNumber)) {
                                        selectedEpisodeNumbers.remove(ep.episodeNumber)
                                    } else {
                                        selectedEpisodeNumbers.add(ep.episodeNumber)
                                    }
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val episodesToDownload = remember(distinctEpisodes, selectedEpisodeNumbers.toList(), completedEpNumbers) {
                    distinctEpisodes
                        .filter { it.episodeNumber in selectedEpisodeNumbers && it.episodeNumber !in completedEpNumbers }
                        .sortedBy { it.episodeNumber }
                }

                Button(
                    onClick = {
                        val qItem = activeQuality ?: return@Button
                        val reqs = episodesToDownload.map { ep ->
                            val isSamePreExtractedEp = isUsingInitialDub &&
                                ep.seasonNumber == effectiveSeason &&
                                ep.episodeNumber == effectiveEpisode &&
                                qItem.directUrl.isNotBlank()
                            val rawUrl = ep.pageUrl.ifBlank {
                                "tmdb://tv/$animeId/${ep.seasonNumber}/${ep.episodeNumber}"
                            }
                            val finalUrl = appendDubQuery(rawUrl, selectedDubSubjectId)
                            DownloadManager.BatchDownloadRequest(
                                animeId = animeId,
                                animeTitle = animeTitle,
                                seasonNumber = ep.seasonNumber,
                                episodeNumber = ep.episodeNumber,
                                episodeTitle = ep.title.ifBlank { "Episode ${ep.episodeNumber}" },
                                thumbnail = thumbnail,
                                pageUrl = finalUrl,
                                quality = qItem.qualityLabel,
                                language = qItem.audioLabel,
                                directStreamUrl = if (isSamePreExtractedEp) qItem.directUrl else "",
                                headersJson = if (isSamePreExtractedEp) encodeHeadersJson(qItem.headers) else "",
                                subtitlesJson = if (isSamePreExtractedEp) encodeSubtitlesJson(qItem.subtitles) else ""
                            )
                        }
                        val added = DownloadManager.enqueueBatchDownloads(context, reqs)
                        if (added > 0) {
                            MaQiToaster.info(
                                if (added == 1) "Queued 1 episode for download"
                                else "Queued $added episodes for download"
                            )
                        } else {
                            MaQiToaster.info("Selected episodes are already queued or saved")
                        }
                        onDismiss()
                    },
                    enabled = episodesToDownload.isNotEmpty() && activeQuality != null,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColor,
                        contentColor = onThemeColor,
                        disabledContainerColor = Color(0xFF232534),
                        disabledContentColor = Color(0xFF707286)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bulk_download_start_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (episodesToDownload.isEmpty()) {
                            "Select Episodes"
                        } else {
                            val epLabel = if (episodesToDownload.size == 1) "1 Episode" else "${episodesToDownload.size} Episodes"
                            "Download $epLabel ($activeQualityLabel • $shortAudioLabel)"
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                // =====================================================
                // SINGLE ITEM DOWNLOAD UI (Movie or 1-episode title)
                // =====================================================
                Text(
                    text = "Select Quality",
                    color = Color(0xFF8E8FA3),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 320.dp)
                ) {
                    items(qualityItems, key = { it.key }) { item ->
                        val downloadId = DownloadManager.generateDownloadId(
                            animeId = animeId,
                            seasonNumber = effectiveSeason,
                            episodeNumber = effectiveEpisode,
                            quality = item.qualityLabel,
                            language = item.audioLabel
                        )
                        val activeProgress = activeDownloadsMap[downloadId]
                        val isCompletedInDb = completedDownloads.any {
                            it.id == downloadId &&
                                (it.state == "COMPLETED" || it.state == "DONE") &&
                                it.localM3u8Path.isNotBlank() &&
                                File(it.localM3u8Path).let { f -> f.exists() && f.isFile && f.length() > 100 * 1024L }
                        }

                        QualityDownloadItemRow(
                            item = item,
                            themeColor = themeColor,
                            onThemeColor = onThemeColor,
                            activeProgress = activeProgress,
                            isCompleted = isCompletedInDb || activeProgress?.state == DownloadState.COMPLETED,
                            onStartDownload = {
                                val headersJson = encodeHeadersJson(item.headers)
                                val subtitlesJson = encodeSubtitlesJson(item.subtitles)
                                val finalPageUrl = appendDubQuery(pageUrl, selectedDubSubjectId)
                                DownloadManager.startDownload(
                                    context = context,
                                    animeId = animeId,
                                    animeTitle = animeTitle,
                                    seasonNumber = effectiveSeason,
                                    episodeNumber = effectiveEpisode,
                                    episodeTitle = if (isMovie) "Full Movie" else episodeTitle,
                                    thumbnail = thumbnail,
                                    pageUrl = finalPageUrl,
                                    quality = item.qualityLabel,
                                    language = item.audioLabel,
                                    directStreamUrl = item.directUrl,
                                    headersJson = headersJson,
                                    subtitlesJson = subtitlesJson
                                )
                                MaQiToaster.info("Downloading ${item.qualityLabel} in background")
                            },
                            onPauseDownload = {
                                DownloadManager.pauseDownload(context, downloadId)
                            },
                            onResumeDownload = {
                                DownloadManager.resumeDownload(context, downloadId)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkEpisodeCheckRow(
    episode: BulkEpisodeItem,
    checked: Boolean,
    isCompleted: Boolean,
    activeProgress: DownloadProgress?,
    sizeHint: String,
    themeColor: Color,
    onThemeColor: Color,
    onToggle: () -> Unit
) {
    val isDownloading = activeProgress != null && (
        activeProgress.state == DownloadState.DOWNLOADING ||
            activeProgress.state == DownloadState.EXTRACTING
        )
    val isQueued = activeProgress?.state == DownloadState.QUEUED
    val isPaused = activeProgress?.state == DownloadState.PAUSED
    val isFailed = activeProgress?.state == DownloadState.FAILED

    val subtitle = when {
        isCompleted -> "Saved • Offline"
        isDownloading -> {
            val pct = activeProgress?.progressPercent ?: 0
            if (activeProgress?.state == DownloadState.EXTRACTING) "Preparing stream..."
            else "Downloading $pct% • ${activeProgress?.speedFormatted.orEmpty()}"
        }
        isQueued -> "Queued"
        isPaused -> "Paused (${activeProgress?.progressPercent ?: 0}%)"
        isFailed -> "Failed • Tap checkbox to retry"
        else -> buildString {
            append("S${episode.seasonNumber} E${episode.episodeNumber}")
            if (sizeHint.isNotBlank()) append(" • $sizeHint")
        }
    }

    val subtitleColor = when {
        isCompleted -> Color(0xFF00E676)
        isDownloading || isQueued -> themeColor
        isPaused -> Color(0xFFFFB74D)
        isFailed -> Color(0xFFFF6B6B)
        else -> Color(0xFF8E8E9F)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (checked) Color(0xFF1A1C2A) else Color(0xFF151621),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isCompleted -> Color(0xFF00E676).copy(alpha = 0.28f)
                checked -> themeColor.copy(alpha = 0.55f)
                isFailed -> Color(0xFFFF5252).copy(alpha = 0.35f)
                else -> Color.White.copy(alpha = 0.06f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isCompleted, onClick = onToggle)
            .testTag("bulk_ep_${episode.episodeNumber}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        when {
                            isCompleted -> Color(0xFF00E676).copy(alpha = 0.16f)
                            checked -> themeColor
                            else -> Color(0xFF232535)
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = when {
                            isCompleted -> Color(0xFF00E676).copy(alpha = 0.55f)
                            checked -> themeColor
                            else -> Color.White.copy(alpha = 0.18f)
                        },
                        shape = RoundedCornerShape(6.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isCompleted) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Saved",
                        tint = Color(0xFF00E676),
                        modifier = Modifier.size(14.dp)
                    )
                } else if (checked) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = onThemeColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.title.ifBlank { "Episode ${episode.episodeNumber}" },
                    color = if (isCompleted) PureWhite.copy(alpha = 0.72f) else PureWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    color = subtitleColor,
                    fontSize = 11.5.sp,
                    fontWeight = if (isCompleted || isDownloading || isQueued || isPaused || isFailed) FontWeight.Medium else FontWeight.Normal,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isCompleted) {
                Text(
                    text = "Saved",
                    color = Color(0xFF00E676),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            } else if (isQueued) {
                Text(
                    text = "Queued",
                    color = themeColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )
            }
        }
    }
}

private fun appendDubQuery(rawUrl: String, dubSubjectId: String): String {
    if (dubSubjectId.isBlank()) return rawUrl
    val normalized = if (rawUrl.startsWith("moviebox://", ignoreCase = true)) {
        "tmdb://tv/${rawUrl.removePrefix("moviebox://")}"
    } else {
        rawUrl
    }
    if (!normalized.startsWith("tmdb://", ignoreCase = true)) return normalized
    if (normalized.contains("dub=", ignoreCase = true)) return normalized
    return if (normalized.contains("?")) "$normalized&dub=$dubSubjectId" else "$normalized?dub=$dubSubjectId"
}

private fun formatMbSize(mb: Double): String = if (mb >= 1024.0) {
    String.format(Locale.US, "%.2f GB", mb / 1024.0)
} else {
    String.format(Locale.US, "%.0f MB", mb)
}

private fun estimateSizeMb(height: Int, isMovie: Boolean): Double {
    val multiplier = if (isMovie) 2.5 else 1.0
    return when {
        height >= 2160 -> 1450.0 * multiplier
        height >= 1080 -> 420.0 * multiplier
        height >= 720 -> 210.0 * multiplier
        height >= 480 -> 115.0 * multiplier
        else -> 75.0 * multiplier
    }
}

private fun encodeHeadersJson(headers: Map<String, String>): String {
    if (headers.isEmpty()) return ""
    return try {
        val obj = JSONObject()
        headers.forEach { (k, v) -> obj.put(k, v) }
        obj.toString()
    } catch (_: Exception) {
        ""
    }
}

private fun encodeSubtitlesJson(subtitles: List<ExtractedSubtitleTrack>): String {
    if (subtitles.isEmpty()) return ""
    return try {
        val arr = JSONArray()
        subtitles.forEach { sub ->
            arr.put(
                JSONObject().apply {
                    put("lang", sub.lang)
                    put("url", sub.url)
                    put("isDefault", sub.isDefault)
                }
            )
        }
        arr.toString()
    } catch (_: Exception) {
        ""
    }
}

@Composable
private fun QualityDownloadItemRow(
    item: DownloadableQualityItem,
    themeColor: Color,
    onThemeColor: Color,
    activeProgress: DownloadProgress?,
    isCompleted: Boolean,
    onStartDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onResumeDownload: () -> Unit
) {
    val isDownloadingOrQueued = activeProgress != null && (
        activeProgress.state == DownloadState.DOWNLOADING ||
            activeProgress.state == DownloadState.EXTRACTING ||
            activeProgress.state == DownloadState.QUEUED
        )
    val isPaused = activeProgress?.state == DownloadState.PAUSED
    val isFailed = activeProgress?.state == DownloadState.FAILED

    val animatedProgress by animateFloatAsState(
        targetValue = ((activeProgress?.progressPercent ?: 0) / 100f).coerceIn(0f, 1f),
        animationSpec = tween(250),
        label = "sheetDownloadProgress"
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isFailed) Color(0xFF1E1319) else Color(0xFF161722)
        ),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isCompleted -> Color(0xFF00E676).copy(alpha = 0.40f)
                isFailed -> Color(0xFFFF5252).copy(alpha = 0.50f)
                isDownloadingOrQueued -> themeColor.copy(alpha = 0.45f)
                isPaused -> Color(0xFFFFB74D).copy(alpha = 0.45f)
                else -> Color.White.copy(alpha = 0.08f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (item.height >= 2160) "4K" else "${item.height}p",
                        color = PureWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    val sizeStr = formatMbSize(item.estimatedSizeMb)
                    val sizePrefix = if (item.isRealSize) sizeStr else "~$sizeStr"

                    val statusSubtitle = when {
                        isDownloadingOrQueued -> {
                            val pct = activeProgress?.progressPercent ?: 0
                            val spd = activeProgress?.speedFormatted.orEmpty()
                            when (activeProgress?.state) {
                                DownloadState.EXTRACTING -> "Preparing stream..."
                                DownloadState.QUEUED -> "Queued..."
                                else -> "$pct% • $spd"
                            }
                        }
                        isPaused -> "Paused (${activeProgress?.progressPercent ?: 0}%)"
                        isFailed -> activeProgress?.errorTitle ?: "Download Failed"
                        isCompleted -> "Downloaded • $sizePrefix"
                        else -> "$sizePrefix • ${item.audioLabel}"
                    }

                    Text(
                        text = statusSubtitle,
                        color = when {
                            isDownloadingOrQueued -> themeColor
                            isPaused -> Color(0xFFFFB74D)
                            isFailed -> Color(0xFFFF6B6B)
                            isCompleted -> Color(0xFF00E676)
                            else -> Color(0xFF8E8E9F)
                        },
                        fontSize = 12.sp,
                        fontWeight = if (isDownloadingOrQueued || isPaused || isFailed || isCompleted) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                when {
                    isCompleted -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0xFF00E676).copy(alpha = 0.14f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF00E676),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Saved",
                                    color = Color(0xFF00E676),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }

                    isDownloadingOrQueued -> {
                        Surface(
                            onClick = onPauseDownload,
                            shape = RoundedCornerShape(50),
                            color = themeColor.copy(alpha = 0.16f),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Pause,
                                    contentDescription = "Pause",
                                    tint = themeColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${activeProgress?.progressPercent ?: 0}%",
                                    color = PureWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }

                    isPaused -> {
                        Surface(
                            onClick = onResumeDownload,
                            shape = RoundedCornerShape(50),
                            color = Color(0xFFFFB74D).copy(alpha = 0.16f),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Resume",
                                    tint = Color(0xFFFFB74D),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Resume",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }

                    isFailed -> {
                        Surface(
                            onClick = onResumeDownload,
                            shape = RoundedCornerShape(50),
                            color = Color(0xFFFF5252).copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.45f)),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Retry",
                                    tint = Color(0xFFFF6B6B),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Retry",
                                    color = Color(0xFFFF8A8A),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }

                    else -> {
                        Surface(
                            onClick = onStartDownload,
                            shape = RoundedCornerShape(50),
                            color = themeColor,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Download",
                                    tint = onThemeColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Download",
                                    color = onThemeColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }
                }
            }

            if (isFailed && !activeProgress?.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFF5252).copy(alpha = 0.10f))
                        .border(0.8.dp, Color(0xFFFF5252).copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFFF7A7A),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = AppErrorFormatter.sanitizeMessage(activeProgress?.errorMessage, "download"),
                        color = Color(0xFFFFB4B4),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        fontFamily = MazzardFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isDownloadingOrQueued || isPaused) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF222436))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedProgress)
                            .fillMaxHeight()
                            .background(
                                color = if (isPaused) Color(0xFFFFB74D) else themeColor,
                                shape = RoundedCornerShape(50)
                            )
                    )
                }
            }
        }
    }
}
