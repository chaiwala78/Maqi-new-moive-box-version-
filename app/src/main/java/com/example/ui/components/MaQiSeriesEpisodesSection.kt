package com.example.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.api.TmdbEpisode
import com.example.data.api.TmdbSeason
import com.example.data.downloader.DownloadProgress
import com.example.data.local.ContinueWatchingEntity
import com.example.data.local.DownloadedEpisodeEntity
import com.example.data.model.Anime
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MaQiSheetDragHandle
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.bouncyCombinedClickable
import com.example.ui.theme.hapticClickable
import com.example.ui.theme.pressScaleEffect
import com.example.ui.theme.rememberHapticFeedback
import java.io.File

private const val EPISODE_RANGE_CHUNK = 24
private const val WATCHED_PREFS_NAME = "maqi_watched_items"

/**
 * Clean, spacious series episodes section inspired by modern OTT detail screens:
 * - Uncluttered 16:9 artwork (no center play button clutter)
 * - Season tabs with optional poster thumbs & episode counts
 * - Smooth AnimatedContent slide/fade on season change
 * - Range chips (1–24, 25–48, ...) for long seasons
 * - Auto-scroll to next unwatched / resume episode
 * - Long-press episode quick-action sheet (Play, Download, Mark Watched / Unwatched)
 * - Horizontal wide card mode + spacious vertical list mode + MaQiFastScrollbar
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaQiSeriesEpisodesSection(
    anime: Anime,
    seasonsToDisplay: List<TmdbSeason>,
    selectedSeasonNumber: Int,
    rawEpisodesCount: Int,
    episodesToDisplay: List<TmdbEpisode>,
    isLoadingEpisodes: Boolean,
    isEpisodeListView: Boolean,
    isEpisodeOrderDescending: Boolean,
    showAllVerticalEpisodes: Boolean,
    continueWatching: ContinueWatchingEntity?,
    existingDownloads: List<DownloadedEpisodeEntity>,
    activeDownloadsMap: Map<String, DownloadProgress>,
    selectedPlayerType: String,
    onToggleListView: () -> Unit,
    onToggleOrder: () -> Unit,
    onToggleShowAllVertical: () -> Unit,
    onSeasonSelect: (Int) -> Unit,
    onPlayEpisode: (episodeNumber: Int, seasonNumber: Int, playerType: String) -> Unit,
    onDownloadEpisode: (seasonNumber: Int, episodeNumber: Int, title: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val triggerHaptic = rememberHapticFeedback()

    val watchedPrefs = remember(context) {
        context.getSharedPreferences(WATCHED_PREFS_NAME, Context.MODE_PRIVATE)
    }
    val watchedOverrides = remember(anime.id) { mutableStateMapOf<String, Boolean>() }

    var actionSheetEpisode by remember { mutableStateOf<TmdbEpisode?>(null) }

    val resumeEp = continueWatching?.episodeNumber ?: 1
    val isResumeNearlyDone = continueWatching != null &&
        continueWatching.totalSeconds > 0 &&
        (continueWatching.progressSeconds.toFloat() / continueWatching.totalSeconds.toFloat()) >= 0.90f
    val nextUnwatchedEpNum = remember(continueWatching?.episodeNumber, isResumeNearlyDone) {
        if (continueWatching != null && isResumeNearlyDone) resumeEp + 1 else resumeEp
    }

    fun watchedKey(seasonNum: Int, epNum: Int): String = "watched_${anime.id}_s${seasonNum}_e${epNum}"

    fun isEpisodeWatched(seasonNum: Int, epNum: Int): Boolean {
        val key = watchedKey(seasonNum, epNum)
        watchedOverrides[key]?.let { return it }
        if (watchedPrefs.contains(key)) return watchedPrefs.getBoolean(key, false)
        return continueWatching != null && (
            epNum < resumeEp || (epNum == resumeEp && isResumeNearlyDone)
        )
    }

    fun setEpisodeWatched(seasonNum: Int, epNum: Int, watched: Boolean) {
        val key = watchedKey(seasonNum, epNum)
        watchedOverrides[key] = watched
        watchedPrefs.edit().putBoolean(key, watched).apply()
    }

    fun resolveEpisodeImage(ep: TmdbEpisode): String? {
        val path = ep.still_path
        return when {
            !path.isNullOrBlank() && (path.startsWith("http://") || path.startsWith("https://")) -> path
            !path.isNullOrBlank() -> "https://image.tmdb.org/t/p/w500$path"
            else -> anime.bannerImage ?: anime.coverImage.displayImage
        }
    }

    fun isEpisodeDownloaded(seasonNum: Int, epNum: Int): Boolean =
        existingDownloads.any {
            it.state == "COMPLETED" &&
                it.seasonNumber == seasonNum &&
                it.episodeNumber == epNum &&
                it.localM3u8Path.isNotBlank() &&
                File(it.localM3u8Path).let { f -> f.exists() && f.isFile && f.length() > 100 * 1024L }
        }

    fun activeDownloadFor(seasonNum: Int, epNum: Int): DownloadProgress? =
        activeDownloadsMap.values.firstOrNull {
            it.animeId == anime.id &&
                it.seasonNumber == seasonNum &&
                it.episodeNumber == epNum
        }

    // Range chunk selector for long seasons (> 24 episodes)
    val totalChunks = remember(episodesToDisplay.size) {
        if (episodesToDisplay.size <= EPISODE_RANGE_CHUNK) 1
        else (episodesToDisplay.size + EPISODE_RANGE_CHUNK - 1) / EPISODE_RANGE_CHUNK
    }
    var selectedChunkIndex by remember(anime.id, selectedSeasonNumber, isEpisodeOrderDescending) {
        val idx = episodesToDisplay.indexOfFirst { it.episode_number == nextUnwatchedEpNum }
            .takeIf { it >= 0 } ?: 0
        mutableIntStateOf((idx / EPISODE_RANGE_CHUNK).coerceIn(0, (totalChunks - 1).coerceAtLeast(0)))
    }
    val chunkedEpisodes = remember(episodesToDisplay, selectedChunkIndex, totalChunks, showAllVerticalEpisodes, isEpisodeListView) {
        if (totalChunks <= 1 || (isEpisodeListView && showAllVerticalEpisodes)) {
            episodesToDisplay
        } else {
            val safeChunk = selectedChunkIndex.coerceIn(0, totalChunks - 1)
            val start = safeChunk * EPISODE_RANGE_CHUNK
            val end = (start + EPISODE_RANGE_CHUNK).coerceAtMost(episodesToDisplay.size)
            episodesToDisplay.subList(start, end)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 1. Clean Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Episodes",
                    color = PureWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaQiDesign.CardElevated)
                        .border(0.6.dp, MaQiDesign.Border, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "$rawEpisodesCount",
                        color = Color(0xFFA8A8B6),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isEpisodeListView) themeColor.copy(alpha = 0.16f) else MaQiDesign.Card)
                        .border(
                            0.8.dp,
                            if (isEpisodeListView) themeColor.copy(alpha = 0.55f) else MaQiDesign.BorderStrong,
                            RoundedCornerShape(10.dp)
                        )
                        .hapticClickable {
                            triggerHaptic()
                            onToggleListView()
                        }
                        .testTag("episode_view_mode_toggle_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isEpisodeListView) Icons.Default.ViewCarousel else Icons.Default.ViewList,
                        contentDescription = if (isEpisodeListView) "Card Slider" else "List View",
                        tint = if (isEpisodeListView) themeColor else PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(17.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isEpisodeOrderDescending) themeColor.copy(alpha = 0.16f) else MaQiDesign.Card)
                        .border(
                            0.8.dp,
                            if (isEpisodeOrderDescending) themeColor.copy(alpha = 0.55f) else MaQiDesign.BorderStrong,
                            RoundedCornerShape(10.dp)
                        )
                        .hapticClickable {
                            triggerHaptic()
                            onToggleOrder()
                        }
                        .testTag("episode_order_toggle_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapVert,
                        contentDescription = if (isEpisodeOrderDescending) "Oldest First" else "Newest First",
                        tint = if (isEpisodeOrderDescending) themeColor else PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // 2. Clean Season Selector (sleek rounded pills with episode count)
        if (seasonsToDisplay.size > 1) {
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(seasonsToDisplay, key = { it.season_number }) { ssn ->
                    val isSelected = selectedSeasonNumber == ssn.season_number
                    val label = ssn.name?.takeIf { it.isNotBlank() } ?: "Season ${ssn.season_number}"
                    val epCount = ssn.episode_count.takeIf { it > 0 }
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .pressScaleEffect(0.95f)
                            .clip(CircleShape)
                            .background(if (isSelected) themeColor else MaQiDesign.Card)
                            .border(
                                width = 0.8.dp,
                                color = if (isSelected) themeColor else MaQiDesign.BorderStrong,
                                shape = CircleShape
                            )
                            .hapticClickable {
                                if (!isSelected) {
                                    triggerHaptic()
                                    onSeasonSelect(ssn.season_number)
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) onThemeColor else PureWhite,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1
                        )
                        if (epCount != null) {
                            Text(
                                text = "$epCount",
                                color = if (isSelected) onThemeColor.copy(alpha = 0.72f) else Color(0xFF8A8A98),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            }
        }

        // 3. Episode Range Chips (for seasons > 24 episodes)
        if (totalChunks > 1 && !(isEpisodeListView && showAllVerticalEpisodes)) {
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(totalChunks) { chunkIdx ->
                    val startIdx = chunkIdx * EPISODE_RANGE_CHUNK
                    val endIdx = (startIdx + EPISODE_RANGE_CHUNK - 1).coerceAtMost(episodesToDisplay.lastIndex)
                    val firstNum = episodesToDisplay.getOrNull(startIdx)?.episode_number ?: (startIdx + 1)
                    val lastNum = episodesToDisplay.getOrNull(endIdx)?.episode_number ?: (endIdx + 1)
                    val isSelected = selectedChunkIndex == chunkIdx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) MaQiDesign.CardElevated else Color.Transparent)
                            .border(
                                0.8.dp,
                                if (isSelected) themeColor.copy(alpha = 0.65f) else MaQiDesign.Border,
                                RoundedCornerShape(8.dp)
                            )
                            .hapticClickable {
                                triggerHaptic()
                                selectedChunkIndex = chunkIdx
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "$firstNum–$lastNum",
                            color = if (isSelected) themeColor else Color(0xFF9898A6),
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Smooth AnimatedContent on Season / View Mode change
        AnimatedContent(
            targetState = Triple(selectedSeasonNumber, isEpisodeListView, isLoadingEpisodes && chunkedEpisodes.isEmpty()),
            transitionSpec = {
                val forward = targetState.first >= initialState.first
                (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { if (forward) it / 8 else -it / 8 })
                    .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { if (forward) -it / 10 else it / 10 })
            },
            label = "series_episodes_transition"
        ) { (seasonNum, listView, loading) ->
            val seasonHasRichMetadata = remember(chunkedEpisodes) {
                chunkedEpisodes.any(::hasRichEpisodeMeta)
            }
            if (loading) {
                EpisodeShimmerRow()
            } else if (!listView) {
                // =========================================================
                // MODE A: HORIZONTAL CARDS (Wide Nuvio cards for rich metadata,
                // compact sleek cards for MovieBox-only episodes)
                // =========================================================
                val episodeRowState = rememberLazyListState()
                val uniqueEpisodes = remember(chunkedEpisodes, seasonNum, isEpisodeOrderDescending) {
                    DuplicateSafeLazyKeys.deduplicate(chunkedEpisodes) { it.id }
                }

                LaunchedEffect(anime.id, seasonNum, selectedChunkIndex, isEpisodeOrderDescending, uniqueEpisodes.size, nextUnwatchedEpNum) {
                    if (uniqueEpisodes.isEmpty()) return@LaunchedEffect
                    val targetIdx = uniqueEpisodes.indexOfFirst { it.episode_number == nextUnwatchedEpNum }
                        .takeIf { it >= 0 }
                        ?: uniqueEpisodes.indexOfFirst { it.episode_number == resumeEp }.takeIf { it >= 0 }
                        ?: 0
                    episodeRowState.scrollToItem(targetIdx)
                }

                LazyRow(
                    state = episodeRowState,
                    horizontalArrangement = Arrangement.spacedBy(if (seasonHasRichMetadata) 12.dp else 10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(
                        items = uniqueEpisodes,
                        key = { "h_${seasonNum}_${isEpisodeOrderDescending}_${it.id}" }
                    ) { ep ->
                        val isCurrentResumeEp = continueWatching?.episodeNumber == ep.episode_number
                        val watched = isEpisodeWatched(seasonNum, ep.episode_number)
                        val downloaded = isEpisodeDownloaded(seasonNum, ep.episode_number)
                        val activeDl = activeDownloadFor(seasonNum, ep.episode_number)
                        val progressFraction = if (isCurrentResumeEp && continueWatching.totalSeconds > 0) {
                            (continueWatching.progressSeconds.toFloat() / continueWatching.totalSeconds.toFloat()).coerceIn(0.05f, 1f)
                        } else 0f

                        if (seasonHasRichMetadata) {
                            NuvioWideEpisodeCard(
                                seasonNumber = seasonNum,
                                episode = ep,
                                imageModel = resolveEpisodeImage(ep),
                                isCurrentResume = isCurrentResumeEp,
                                isWatched = watched,
                                isDownloaded = downloaded,
                                activeDownload = activeDl,
                                progressFraction = progressFraction,
                                themeColor = themeColor,
                                onClick = {
                                    triggerHaptic()
                                    onPlayEpisode(
                                        ep.episode_number,
                                        seasonNum,
                                        if (downloaded) "DIRECT" else selectedPlayerType
                                    )
                                },
                                onLongClick = { actionSheetEpisode = ep },
                                onDownloadClick = {
                                    triggerHaptic()
                                    onDownloadEpisode(
                                        seasonNum,
                                        ep.episode_number,
                                        ep.name?.takeIf { it.isNotBlank() } ?: "Episode ${ep.episode_number}"
                                    )
                                }
                            )
                        } else {
                            MovieBoxCompactEpisodeCard(
                                seasonNumber = seasonNum,
                                episodeNumber = ep.episode_number,
                                isCurrentResume = isCurrentResumeEp,
                                isWatched = watched,
                                isDownloaded = downloaded,
                                activeDownload = activeDl,
                                progressFraction = progressFraction,
                                themeColor = themeColor,
                                onClick = {
                                    triggerHaptic()
                                    onPlayEpisode(
                                        ep.episode_number,
                                        seasonNum,
                                        if (downloaded) "DIRECT" else selectedPlayerType
                                    )
                                },
                                onLongClick = { actionSheetEpisode = ep },
                                onDownloadClick = {
                                    triggerHaptic()
                                    onDownloadEpisode(
                                        seasonNum,
                                        ep.episode_number,
                                        "Episode ${ep.episode_number}"
                                    )
                                }
                            )
                        }
                    }
                }
            } else {
                // =========================================================
                // MODE B: VERTICAL LIST (Rich Nuvio rows or clean compact MovieBox rows)
                // =========================================================
                val visibleList = if (showAllVerticalEpisodes || chunkedEpisodes.size <= 12) {
                    chunkedEpisodes
                } else {
                    chunkedEpisodes.take(12)
                }
                val uniqueVisible = remember(visibleList, seasonNum, isEpisodeOrderDescending) {
                    DuplicateSafeLazyKeys.deduplicate(visibleList) { it.id }
                }
                val useFastScroll = showAllVerticalEpisodes && uniqueVisible.size >= 24

                val renderRow: @Composable (TmdbEpisode) -> Unit = { ep ->
                    val isCurrentResumeEp = continueWatching?.episodeNumber == ep.episode_number
                    val watched = isEpisodeWatched(seasonNum, ep.episode_number)
                    val downloaded = isEpisodeDownloaded(seasonNum, ep.episode_number)
                    val activeDl = activeDownloadFor(seasonNum, ep.episode_number)
                    val progressFraction = if (isCurrentResumeEp && continueWatching.totalSeconds > 0) {
                        (continueWatching.progressSeconds.toFloat() / continueWatching.totalSeconds.toFloat()).coerceIn(0.05f, 1f)
                    } else 0f

                    if (seasonHasRichMetadata) {
                        NuvioVerticalEpisodeCard(
                            seasonNumber = seasonNum,
                            episode = ep,
                            imageModel = resolveEpisodeImage(ep),
                            isCurrentResume = isCurrentResumeEp,
                            isWatched = watched,
                            isDownloaded = downloaded,
                            activeDownload = activeDl,
                            progressFraction = progressFraction,
                            themeColor = themeColor,
                            onClick = {
                                triggerHaptic()
                                onPlayEpisode(
                                    ep.episode_number,
                                    seasonNum,
                                    if (downloaded) "DIRECT" else selectedPlayerType
                                )
                            },
                            onLongClick = { actionSheetEpisode = ep },
                            onDownloadClick = {
                                triggerHaptic()
                                onDownloadEpisode(
                                    seasonNum,
                                    ep.episode_number,
                                    ep.name?.takeIf { it.isNotBlank() } ?: "Episode ${ep.episode_number}"
                                )
                            }
                        )
                    } else {
                        MovieBoxCompactEpisodeRow(
                            seasonNumber = seasonNum,
                            episodeNumber = ep.episode_number,
                            isCurrentResume = isCurrentResumeEp,
                            isWatched = watched,
                            isDownloaded = downloaded,
                            activeDownload = activeDl,
                            progressFraction = progressFraction,
                            themeColor = themeColor,
                            onClick = {
                                triggerHaptic()
                                onPlayEpisode(
                                    ep.episode_number,
                                    seasonNum,
                                    if (downloaded) "DIRECT" else selectedPlayerType
                                )
                            },
                            onLongClick = { actionSheetEpisode = ep },
                            onDownloadClick = {
                                triggerHaptic()
                                onDownloadEpisode(
                                    seasonNum,
                                    ep.episode_number,
                                    "Episode ${ep.episode_number}"
                                )
                            }
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (seasonHasRichMetadata) 10.dp else 8.dp)
                ) {
                    if (useFastScroll) {
                        val verticalState = rememberLazyListState()
                        LaunchedEffect(anime.id, seasonNum, isEpisodeOrderDescending, nextUnwatchedEpNum) {
                            val targetIdx = uniqueVisible.indexOfFirst { it.episode_number == nextUnwatchedEpNum }
                                .takeIf { it >= 0 } ?: 0
                            verticalState.scrollToItem(targetIdx)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(500.dp)
                        ) {
                            LazyColumn(
                                state = verticalState,
                                verticalArrangement = Arrangement.spacedBy(if (seasonHasRichMetadata) 10.dp else 8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    items = uniqueVisible,
                                    key = { "v_${seasonNum}_${isEpisodeOrderDescending}_${it.id}" }
                                ) { ep ->
                                    renderRow(ep)
                                }
                            }

                            MaQiFastScrollbar(
                                listState = verticalState,
                                itemCount = uniqueVisible.size,
                                minItemsToShow = 24,
                                thumbColor = themeColor,
                                labelForIndex = { idx ->
                                    "Ep ${uniqueVisible.getOrNull(idx)?.episode_number ?: (idx + 1)}"
                                }
                            )
                        }
                    } else {
                        uniqueVisible.forEach { ep ->
                            renderRow(ep)
                        }
                    }

                    if (chunkedEpisodes.size > 12 || (showAllVerticalEpisodes && episodesToDisplay.size > 12)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(MaQiDesign.ControlShape)
                                .background(MaQiDesign.Card)
                                .border(0.8.dp, MaQiDesign.BorderStrong, MaQiDesign.ControlShape)
                                .hapticClickable {
                                    triggerHaptic()
                                    onToggleShowAllVertical()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (showAllVerticalEpisodes) "Show Less" else "Show All ${episodesToDisplay.size} Episodes",
                                color = PureWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            }
        }
    }

    // 5. Long-Press Episode Action Sheet (MaQiDesign)
    val sheetEp = actionSheetEpisode
    if (sheetEp != null) {
        val watched = isEpisodeWatched(selectedSeasonNumber, sheetEp.episode_number)
        val downloaded = isEpisodeDownloaded(selectedSeasonNumber, sheetEp.episode_number)
        val epTitle = sheetEp.name?.takeIf {
            it.isNotBlank() && !it.equals("Episode ${sheetEp.episode_number}", ignoreCase = true)
        } ?: "Episode ${sheetEp.episode_number}"

        ModalBottomSheet(
            onDismissRequest = { actionSheetEpisode = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaQiDesign.Surface,
            shape = MaQiDesign.SheetShape,
            scrimColor = MaQiDesign.Scrim,
            dragHandle = { MaQiSheetDragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "S${selectedSeasonNumber}E${sheetEp.episode_number} • $epTitle",
                    color = PureWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!sheetEp.overview.isNullOrBlank()) {
                    Text(
                        text = sheetEp.overview,
                        color = Color(0xFF9898A6),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontFamily = MazzardFontFamily,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                EpisodeActionSheetRow(
                    icon = Icons.Default.PlayArrow,
                    label = if (continueWatching?.episodeNumber == sheetEp.episode_number) "Resume Episode" else "Play Episode",
                    accentColor = themeColor,
                    onClick = {
                        actionSheetEpisode = null
                        onPlayEpisode(
                            sheetEp.episode_number,
                            selectedSeasonNumber,
                            if (downloaded) "DIRECT" else selectedPlayerType
                        )
                    }
                )
                EpisodeActionSheetRow(
                    icon = Icons.Default.Download,
                    label = if (downloaded) "Downloaded • Re-download" else "Download Episode",
                    accentColor = if (downloaded) MaQiDesign.Success else PureWhite,
                    onClick = {
                        actionSheetEpisode = null
                        onDownloadEpisode(selectedSeasonNumber, sheetEp.episode_number, epTitle)
                    }
                )
                EpisodeActionSheetRow(
                    icon = Icons.Default.Check,
                    label = if (watched) "Mark as Unwatched" else "Mark as Watched",
                    accentColor = if (watched) Color(0xFF9898A6) else MaQiDesign.Success,
                    onClick = {
                        setEpisodeWatched(selectedSeasonNumber, sheetEp.episode_number, !watched)
                        actionSheetEpisode = null
                    }
                )
            }
        }
    }
}

@Composable
private fun NuvioWideEpisodeCard(
    seasonNumber: Int,
    episode: TmdbEpisode,
    imageModel: String?,
    isCurrentResume: Boolean,
    isWatched: Boolean,
    isDownloaded: Boolean,
    activeDownload: DownloadProgress?,
    progressFraction: Float,
    themeColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    val cleanTitle = episode.name?.takeIf {
        it.isNotBlank() && !it.equals("Episode ${episode.episode_number}", ignoreCase = true)
    } ?: "Episode ${episode.episode_number}"

    Column(
        modifier = Modifier
            .width(252.dp)
            .graphicsLayer { alpha = if (isWatched && !isCurrentResume) 0.62f else 1f }
            .bouncyCombinedClickable(
                pressedScale = 0.96f,
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaQiDesign.Card)
                .border(
                    width = if (isCurrentResume) 1.4.dp else 0.8.dp,
                    color = when {
                        isCurrentResume -> themeColor.copy(alpha = 0.85f)
                        isWatched -> MaQiDesign.Success.copy(alpha = 0.40f)
                        else -> MaQiDesign.Border
                    },
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = cleanTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Subtle bottom depth scrim — keeps artwork completely clean (no center play circle)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.14f),
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.68f)
                        )
                    )
            )

            // Top-left S1·E1 chip (+ Checkmark when watched)
            Row(
                modifier = Modifier
                    .padding(8.dp)
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(
                        0.7.dp,
                        if (isWatched) MaQiDesign.Success.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(7.dp)
                    )
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (isWatched) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Watched",
                        tint = MaQiDesign.Success,
                        modifier = Modifier.size(10.dp)
                    )
                }
                Text(
                    text = "S${seasonNumber} · E${episode.episode_number}",
                    color = when {
                        isCurrentResume -> themeColor
                        isWatched -> MaQiDesign.Success
                        else -> PureWhite
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            }

            // Top-right compact download pill
            Box(
                modifier = Modifier
                    .padding(8.dp)
                    .size(30.dp)
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.68f))
                    .border(
                        0.7.dp,
                        if (isDownloaded) MaQiDesign.Success.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.20f),
                        CircleShape
                    )
                    .hapticClickable { onDownloadClick() },
                contentAlignment = Alignment.Center
            ) {
                LibraryDownloadIcon(
                    isDownloaded = isDownloaded,
                    downloadState = activeDownload?.state,
                    progressPercent = activeDownload?.progressPercent ?: 0,
                    size = 15.dp,
                    idleTint = PureWhite,
                    accentColor = themeColor
                )
            }

            // Slim bottom resume progress bar
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter)
                        .background(Color.White.copy(alpha = 0.20f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction)
                            .background(themeColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(9.dp))

        Text(
            text = "${episode.episode_number}. $cleanTitle",
            color = if (isCurrentResume) themeColor else PureWhite,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(3.dp))

        val overview = episode.overview?.takeIf { it.isNotBlank() }
            ?: "Season $seasonNumber • Episode ${episode.episode_number}"
        Text(
            text = overview,
            color = Color(0xFF9898A6),
            fontSize = 11.5.sp,
            lineHeight = 15.5.sp,
            fontFamily = MazzardFontFamily,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NuvioVerticalEpisodeCard(
    seasonNumber: Int,
    episode: TmdbEpisode,
    imageModel: String?,
    isCurrentResume: Boolean,
    isWatched: Boolean,
    isDownloaded: Boolean,
    activeDownload: DownloadProgress?,
    progressFraction: Float,
    themeColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    val cleanTitle = episode.name?.takeIf {
        it.isNotBlank() && !it.equals("Episode ${episode.episode_number}", ignoreCase = true)
    } ?: "Episode ${episode.episode_number}"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isWatched && !isCurrentResume) 0.62f else 1f }
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrentResume) themeColor.copy(alpha = 0.08f) else MaQiDesign.Card)
            .border(
                0.8.dp,
                when {
                    isCurrentResume -> themeColor.copy(alpha = 0.60f)
                    isWatched -> MaQiDesign.Success.copy(alpha = 0.35f)
                    else -> MaQiDesign.Border
                },
                RoundedCornerShape(14.dp)
            )
            .bouncyCombinedClickable(
                pressedScale = 0.985f,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(132.dp)
                .height(76.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaQiDesign.CardElevated)
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = cleanTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.14f),
                            1f to Color.Black.copy(alpha = 0.56f)
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .padding(5.dp)
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.74f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isWatched) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Watched",
                        tint = MaQiDesign.Success,
                        modifier = Modifier.size(9.dp)
                    )
                }
                Text(
                    text = "S${seasonNumber}E${episode.episode_number}",
                    color = when {
                        isCurrentResume -> themeColor
                        isWatched -> MaQiDesign.Success
                        else -> PureWhite
                    },
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            }
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter)
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction)
                            .background(themeColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${episode.episode_number}. $cleanTitle",
                color = if (isCurrentResume) themeColor else PureWhite,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val overview = episode.overview?.takeIf { it.isNotBlank() }
                ?: "Season $seasonNumber • Episode ${episode.episode_number}"
            Text(
                text = overview,
                color = Color(0xFF9898A6),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                fontFamily = MazzardFontFamily,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (isDownloaded) MaQiDesign.Success.copy(alpha = 0.14f) else MaQiDesign.CardElevated
                )
                .border(
                    0.8.dp,
                    if (isDownloaded) MaQiDesign.Success.copy(alpha = 0.55f) else MaQiDesign.BorderStrong,
                    CircleShape
                )
                .hapticClickable { onDownloadClick() },
            contentAlignment = Alignment.Center
        ) {
            LibraryDownloadIcon(
                isDownloaded = isDownloaded,
                downloadState = activeDownload?.state,
                progressPercent = activeDownload?.progressPercent ?: 0,
                size = 16.dp,
                idleTint = PureWhite,
                accentColor = themeColor
            )
        }
    }
}

@Composable
private fun EpisodeActionSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaQiDesign.ControlShape)
            .background(MaQiDesign.CardElevated)
            .border(0.7.dp, MaQiDesign.Border, MaQiDesign.ControlShape)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = PureWhite,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily
        )
    }
}

@Composable
private fun EpisodeShimmerRow() {
    val brush = rememberMaQiShimmerBrush("episodes_shimmer")
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        userScrollEnabled = false,
        modifier = Modifier.fillMaxWidth()
    ) {
        items(3) {
            Column(modifier = Modifier.width(252.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(142.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(brush)
                )
                Spacer(modifier = Modifier.height(9.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(brush)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(11.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(brush)
                )
            }
        }
    }
}

private fun hasRichEpisodeMeta(ep: TmdbEpisode): Boolean {
    val hasRealName = !ep.name.isNullOrBlank() &&
        !ep.name.trim().equals("Episode ${ep.episode_number}", ignoreCase = true)
    return hasRealName || !ep.overview.isNullOrBlank()
}

/**
 * Clean, zero-fluff horizontal episode card for MovieBox-only series
 * (no duplicate "1. Episode 1" / "Season 1 • Episode 1" text).
 */
@Composable
private fun MovieBoxCompactEpisodeCard(
    seasonNumber: Int,
    episodeNumber: Int,
    isCurrentResume: Boolean,
    isWatched: Boolean,
    isDownloaded: Boolean,
    activeDownload: DownloadProgress?,
    progressFraction: Float,
    themeColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    val statusText = when {
        isCurrentResume && progressFraction > 0f -> "Resume ${(progressFraction * 100).toInt()}%"
        isDownloaded -> "Offline"
        isWatched -> "Watched"
        else -> null
    }
    val statusColor = when {
        isCurrentResume && progressFraction > 0f -> themeColor
        isDownloaded || isWatched -> MaQiDesign.Success
        else -> Color(0xFF9898A6)
    }

    Box(
        modifier = Modifier
            .width(126.dp)
            .height(82.dp)
            .graphicsLayer { alpha = if (isWatched && !isCurrentResume) 0.62f else 1f }
            .clip(RoundedCornerShape(13.dp))
            .background(if (isCurrentResume) themeColor.copy(alpha = 0.12f) else MaQiDesign.Card)
            .border(
                width = if (isCurrentResume) 1.3.dp else 0.8.dp,
                color = when {
                    isCurrentResume -> themeColor.copy(alpha = 0.82f)
                    isWatched -> MaQiDesign.Success.copy(alpha = 0.42f)
                    else -> MaQiDesign.BorderStrong
                },
                shape = RoundedCornerShape(13.dp)
            )
            .bouncyCombinedClickable(
                pressedScale = 0.94f,
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (isWatched && !isCurrentResume) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Watched",
                            tint = MaQiDesign.Success,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Text(
                        text = "S${seasonNumber}·E$episodeNumber",
                        color = if (isCurrentResume) themeColor else Color(0xFF9A9AAA),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily
                    )
                }

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isDownloaded) MaQiDesign.Success.copy(alpha = 0.15f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .hapticClickable { onDownloadClick() },
                    contentAlignment = Alignment.Center
                ) {
                    LibraryDownloadIcon(
                        isDownloaded = isDownloaded,
                        downloadState = activeDownload?.state,
                        progressPercent = activeDownload?.progressPercent ?: 0,
                        size = 13.dp,
                        idleTint = PureWhite.copy(alpha = 0.85f),
                        accentColor = themeColor
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Episode $episodeNumber",
                    color = if (isCurrentResume) themeColor else PureWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1
                )
                if (statusText != null) {
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        if (progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter)
                    .background(Color.White.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .background(themeColor)
                )
            }
        }
    }
}

/**
 * Clean, compact vertical episode row for MovieBox-only series
 * (zero duplicate placeholder titles/descriptions).
 */
@Composable
private fun MovieBoxCompactEpisodeRow(
    seasonNumber: Int,
    episodeNumber: Int,
    isCurrentResume: Boolean,
    isWatched: Boolean,
    isDownloaded: Boolean,
    activeDownload: DownloadProgress?,
    progressFraction: Float,
    themeColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    val statusText = when {
        isCurrentResume && progressFraction > 0f -> "Resume • ${(progressFraction * 100).toInt()}%"
        isDownloaded && isWatched -> "Watched • Offline"
        isDownloaded -> "Available Offline"
        isWatched -> "Watched"
        else -> null
    }
    val statusColor = when {
        isCurrentResume && progressFraction > 0f -> themeColor
        isDownloaded || isWatched -> MaQiDesign.Success
        else -> Color(0xFF9898A6)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isWatched && !isCurrentResume) 0.64f else 1f }
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrentResume) themeColor.copy(alpha = 0.10f) else MaQiDesign.Card)
            .border(
                width = if (isCurrentResume) 1.2.dp else 0.8.dp,
                color = when {
                    isCurrentResume -> themeColor.copy(alpha = 0.72f)
                    isWatched -> MaQiDesign.Success.copy(alpha = 0.36f)
                    else -> MaQiDesign.Border
                },
                shape = RoundedCornerShape(12.dp)
            )
            .bouncyCombinedClickable(
                pressedScale = 0.985f,
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            isCurrentResume -> themeColor.copy(alpha = 0.20f)
                            isWatched -> MaQiDesign.Success.copy(alpha = 0.14f)
                            else -> MaQiDesign.CardElevated
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isWatched && !isCurrentResume) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Watched",
                        tint = MaQiDesign.Success,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text(
                        text = "$episodeNumber",
                        color = if (isCurrentResume) themeColor else PureWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Episode $episodeNumber",
                    color = if (isCurrentResume) themeColor else PureWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1
                )
                Text(
                    text = statusText ?: "Season $seasonNumber",
                    color = statusColor,
                    fontSize = 11.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isDownloaded) MaQiDesign.Success.copy(alpha = 0.14f)
                        else MaQiDesign.CardElevated
                    )
                    .border(
                        0.8.dp,
                        if (isDownloaded) MaQiDesign.Success.copy(alpha = 0.55f)
                        else MaQiDesign.BorderStrong,
                        CircleShape
                    )
                    .hapticClickable { onDownloadClick() },
                contentAlignment = Alignment.Center
            ) {
                LibraryDownloadIcon(
                    isDownloaded = isDownloaded,
                    downloadState = activeDownload?.state,
                    progressPercent = activeDownload?.progressPercent ?: 0,
                    size = 16.dp,
                    idleTint = PureWhite,
                    accentColor = themeColor
                )
            }
        }

        if (progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .background(themeColor)
                )
            }
        }
    }
}

