package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.StatFs
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Delete
import com.example.ui.components.MaQiSwipeAction
import com.example.ui.components.MaQiSwipeActionsBox
import com.example.ui.components.maqiEdgeBounce
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.example.data.downloader.DownloadManager
import com.example.data.downloader.DownloadProgress
import com.example.data.downloader.DownloadState
import com.example.data.local.AnimeDatabase
import com.example.data.local.ContinueWatchingEntity
import com.example.data.local.DownloadedEpisodeEntity
import com.example.ui.components.AppErrorCategory
import com.example.ui.components.AppErrorFormatter
import com.example.ui.components.AppErrorInfo
import com.example.ui.components.DownloadWatchStatus
import com.example.ui.components.MaQiAdUnlockDialog
import com.example.ui.components.MaQiAshDisintegrationBox
import com.example.ui.components.MaQiErrorDialog
import com.example.ui.components.MaQiToaster
import com.example.ui.components.distinctBySafeKey
import com.example.ui.components.resolveDownloadWatchStatus
import com.example.ui.player.PlayerEpisodeItem
import com.example.ui.theme.LightGreyText
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.pressScaleEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun formatBytesSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

private fun isValidDownloadedEntity(entity: DownloadedEpisodeEntity): Boolean =
    com.example.data.downloader.OfflineDashHelper.isValidOfflineDownload(entity)

private fun isFullMovieTitle(epTitle: String): Boolean =
    epTitle.equals("Full Movie", ignoreCase = true)

private fun formatShortLang(raw: String): String =
    raw.replace(" Dub", "", ignoreCase = true)
        .replace(" Audio", "", ignoreCase = true)
        .trim()
        .ifBlank { "Original" }

private fun formatEpisodeHeading(seasonNumber: Int, episodeNumber: Int, rawTitle: String): String {
    val code = "S$seasonNumber E${String.format(Locale.US, "%02d", episodeNumber)}"
    val trimmed = rawTitle.trim()
    val isGeneric = trimmed.isBlank() ||
        trimmed.equals("Episode $episodeNumber", ignoreCase = true) ||
        trimmed.equals("Episode ${String.format(Locale.US, "%02d", episodeNumber)}", ignoreCase = true) ||
        trimmed.equals("Ep $episodeNumber", ignoreCase = true)
    return if (isGeneric) code else "$code • $trimmed"
}

private sealed class SeriesDetailEntry {
    abstract val idKey: String
    abstract val seasonNumber: Int
    abstract val episodeNumber: Int

    data class Active(val progress: DownloadProgress) : SeriesDetailEntry() {
        override val idKey: String get() = "detail_active_${progress.id}"
        override val seasonNumber: Int get() = progress.seasonNumber
        override val episodeNumber: Int get() = progress.episodeNumber
    }

    data class Completed(val entity: DownloadedEpisodeEntity) : SeriesDetailEntry() {
        override val idKey: String get() = "detail_done_${entity.id}"
        override val seasonNumber: Int get() = entity.seasonNumber
        override val episodeNumber: Int get() = entity.episodeNumber
    }
}

private data class DownloadGroupSummary(
    val animeId: Int,
    val title: String,
    val thumbnail: String?,
    val isMovie: Boolean,
    val activeItems: List<DownloadProgress>,
    val completedItems: List<DownloadedEpisodeEntity>
)

@Composable
fun DownloadsScreen(
    onBackClick: () -> Unit,
    showBackButton: Boolean = true,
    onPlaybackProgress: ((download: DownloadedEpisodeEntity, currentSeconds: Int, totalSeconds: Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val themeColor = LocalThemeColor.current
    val animeDao = remember { AnimeDatabase.getDatabase(context).animeDao() }

    val allDbDownloads by animeDao.getAllDownloads().collectAsState(initial = emptyList())
    val continueWatchingList by animeDao.getContinueWatchingList().collectAsState(initial = emptyList())
    val activeDownloadsMap by DownloadManager.activeDownloads.collectAsState()
    val isQueueRestored by DownloadManager.queueRestored.collectAsState()
    val parallelUnlockUntilMs by DownloadManager.parallelUnlockUntilMs.collectAsState()
    val parallelEnabled by DownloadManager.parallelEnabled.collectAsState()

    LaunchedEffect(Unit) {
        DownloadManager.initParallelPrefs(context)
        DownloadManager.restorePersistedDownloads(context)
    }

    val isParallelUnlocked = parallelUnlockUntilMs > System.currentTimeMillis()
    val isParallelActive = isParallelUnlocked && parallelEnabled
    val parallelHoursLeft = remember(parallelUnlockUntilMs) {
        DownloadManager.remainingParallelUnlockHours(context)
    }

    LaunchedEffect(allDbDownloads, isQueueRestored) {
        if (!isQueueRestored) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val currentActive = DownloadManager.activeDownloads.value
            allDbDownloads.forEach { entity ->
                val isActivelyRunning = currentActive.containsKey(entity.id)
                val isCompleted = entity.state.equals("COMPLETED", ignoreCase = true)
                if (!isActivelyRunning && isCompleted && !isValidDownloadedEntity(entity)) {
                    try {
                        animeDao.deleteDownloadById(entity.id)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    val downloadedList = remember(allDbDownloads) {
        allDbDownloads.filter { isValidDownloadedEntity(it) }
    }

    val activeList = remember(activeDownloadsMap) {
        activeDownloadsMap.values.filter {
            it.state == DownloadState.QUEUED ||
                it.state == DownloadState.EXTRACTING ||
                it.state == DownloadState.DOWNLOADING ||
                it.state == DownloadState.PAUSED ||
                it.state == DownloadState.FAILED
        }.sortedByDescending { it.state == DownloadState.DOWNLOADING }
    }

    // Build per-show groupings cleanly for In Progress & Completed sections
    val inProgressGroups = remember(activeList) {
        activeList.groupBy { it.animeId }.map { (animeId, items) ->
            val first = items.first()
            val isMovie = items.size == 1 && isFullMovieTitle(first.episodeTitle)
            DownloadGroupSummary(
                animeId = animeId,
                title = first.animeTitle,
                thumbnail = first.thumbnail,
                isMovie = isMovie,
                activeItems = items.sortedWith(
                    compareBy<DownloadProgress> { it.seasonNumber }.thenBy { it.episodeNumber }
                ),
                completedItems = emptyList()
            )
        }
    }

    val completedGroups = remember(downloadedList) {
        downloadedList.groupBy { it.animeId }.map { (animeId, items) ->
            val sorted = items.sortedWith(
                compareBy<DownloadedEpisodeEntity> { it.seasonNumber }.thenBy { it.episodeNumber }
            )
            val first = sorted.first()
            val isMovie = sorted.size == 1 && isFullMovieTitle(first.episodeTitle)
            DownloadGroupSummary(
                animeId = animeId,
                title = first.animeTitle,
                thumbnail = first.thumbnail,
                isMovie = isMovie,
                activeItems = emptyList(),
                completedItems = sorted
            )
        }
    }

    var selectedSeriesId by remember { mutableStateOf<Int?>(null) }
    var playingDownload by remember { mutableStateOf<DownloadedEpisodeEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<DownloadedEpisodeEntity?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showManageMenu by remember { mutableStateOf(false) }
    var disintegratingDownloadId by remember { mutableStateOf<String?>(null) }
    var selectedFailedDownload by remember { mutableStateOf<DownloadProgress?>(null) }
    var showParallelAdDialog by remember { mutableStateOf(false) }

    val handleParallelToggle: () -> Unit = {
        if (!DownloadManager.isParallelUnlocked(context)) {
            showParallelAdDialog = true
        } else {
            val nextEnabled = !parallelEnabled
            DownloadManager.setParallelEnabled(context, nextEnabled)
            MaQiToaster.info(
                if (nextEnabled) "3x Parallel Downloads enabled"
                else "Switched to 1x queue"
            )
        }
    }

    // Hoisted LazyListState preserves exact scroll position when returning from Series Details
    val mainListState = rememberLazyListState()

    val sharedPrefs = remember(context) { context.getSharedPreferences("maqi_settings", Context.MODE_PRIVATE) }
    var autoDeleteWatched by remember {
        mutableStateOf(sharedPrefs.getBoolean("downloads_auto_delete_watched", false))
    }

    var selectedStorageKey by remember {
        mutableStateOf(com.example.data.downloader.DownloadStorage.getSelectedLocationKey(context))
    }
    var showStorageLocationDialog by remember { mutableStateOf(false) }

    val selectedStorageOption = remember(context, selectedStorageKey, downloadedList.size, activeList.size) {
        com.example.data.downloader.DownloadStorage.getSelectedOption(context)
    }
    val freeStorageBytes = selectedStorageOption.availableBytes
    val freeStorageLabel = remember(freeStorageBytes, selectedStorageOption.label) {
        String.format(
            Locale.US,
            "%.1f GB free • %s",
            freeStorageBytes.toDouble() / (1024.0 * 1024.0 * 1024.0),
            selectedStorageOption.label
        )
    }

    val totalSavedBytes = remember(downloadedList) {
        downloadedList.sumOf { it.totalBytes.coerceAtLeast(0L) }
    }
    val failedCount = remember(activeList) {
        activeList.count { it.state == DownloadState.FAILED }
    }

    // Auto-close Series Details if its last item was deleted/cancelled
    LaunchedEffect(selectedSeriesId, activeList, downloadedList) {
        val targetId = selectedSeriesId ?: return@LaunchedEffect
        val stillHasActive = activeList.any { it.animeId == targetId }
        val stillHasCompleted = downloadedList.any { it.animeId == targetId }
        if (!stillHasActive && !stillHasCompleted) {
            selectedSeriesId = null
        }
    }

    BackHandler(enabled = playingDownload != null || selectedSeriesId != null || showBackButton) {
        when {
            playingDownload != null -> playingDownload = null
            selectedSeriesId != null -> selectedSeriesId = null
            else -> onBackClick()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaQiDesign.Background)
    ) {
        if (playingDownload == null) {
            AnimatedContent(
                targetState = selectedSeriesId,
                transitionSpec = {
                    if (targetState != null) {
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(200, easing = FastOutLinearInEasing)) { -it / 5 } +
                                fadeOut(tween(150)))
                    } else {
                        (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 5 } +
                            fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) { it / 3 } +
                                fadeOut(tween(160)))
                    }
                },
                label = "downloads_series_transition"
            ) { currentSeriesId ->
                if (currentSeriesId == null) {
                    // ==========================================
                    // MAIN DOWNLOADS SCREEN
                    // ==========================================
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .systemBarsPadding()
                    ) {
                        // Clean Header ("Downloads" + available storage + Manage/Cleanup icon)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showBackButton) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(MaQiDesign.Card)
                                        .border(0.8.dp, MaQiDesign.Border, CircleShape)
                                        .clickable { onBackClick() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = PureWhite,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Downloads",
                                    color = PureWhite,
                                    fontSize = if (showBackButton) 21.sp else 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "$freeStorageLabel  •  Change",
                                    color = LightGreyText.copy(alpha = 0.78f),
                                    fontSize = 12.sp,
                                    fontFamily = MazzardFontFamily,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showStorageLocationDialog = true }
                                        .padding(vertical = 2.dp)
                                )
                            }

                            Box {
                                IconButton(onClick = { showManageMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "Manage downloads",
                                        tint = PureWhite.copy(alpha = 0.88f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = showManageMenu,
                                    onDismissRequest = { showManageMenu = false },
                                    containerColor = MaQiDesign.Surface
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Download location (${selectedStorageOption.label})",
                                                color = PureWhite,
                                                fontSize = 13.5.sp,
                                                fontFamily = MazzardFontFamily
                                            )
                                        },
                                        onClick = {
                                            showManageMenu = false
                                            showStorageLocationDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = "Auto-delete watched",
                                                    color = PureWhite,
                                                    fontSize = 13.5.sp,
                                                    fontFamily = MazzardFontFamily
                                                )
                                                if (autoDeleteWatched) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = themeColor,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            autoDeleteWatched = !autoDeleteWatched
                                            sharedPrefs.edit()
                                                .putBoolean("downloads_auto_delete_watched", autoDeleteWatched)
                                                .apply()
                                            showManageMenu = false
                                        }
                                    )
                                    if (failedCount > 0) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Retry failed ($failedCount)",
                                                    color = themeColor,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            },
                                            onClick = {
                                                showManageMenu = false
                                                val retried = DownloadManager.retryAllFailedDownloads(context)
                                                if (retried > 0) {
                                                    MaQiToaster.info("Retrying $retried downloads...")
                                                }
                                            }
                                        )
                                    }
                                    if (downloadedList.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Clear all (${formatBytesSize(totalSavedBytes)})",
                                                    color = MaQiDesign.Danger,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            },
                                            onClick = {
                                                showManageMenu = false
                                                showClearAllDialog = true
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (inProgressGroups.isEmpty() && completedGroups.isEmpty()) {
                            DownloadsEmptyState(
                                themeColor = themeColor,
                                onExploreClick = onBackClick
                            )
                        } else {
                            LazyColumn(
                                state = mainListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .maqiEdgeBounce(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 8.dp,
                                    bottom = if (showBackButton) 28.dp else 104.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Section 1: In Progress (Active, Paused, Queued, Failed)
                                if (inProgressGroups.isNotEmpty()) {
                                    item(key = "header_in_progress") {
                                        DownloadsSectionHeading(
                                            title = "In Progress",
                                            count = inProgressGroups.size,
                                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                        )
                                    }

                                    items(
                                        items = inProgressGroups.distinctBySafeKey { it.animeId },
                                        key = { "prog_group_${it.animeId}" }
                                    ) { group ->
                                        if (group.isMovie) {
                                            val prog = group.activeItems.first()
                                            val isPaused = prog.state == DownloadState.PAUSED
                                            com.example.ui.components.MaQiSwipeActionsBox(
                                                actions = listOf(
                                                    com.example.ui.components.MaQiSwipeAction(
                                                        label = if (isPaused) "Resume" else "Pause",
                                                        icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                                        backgroundColor = Color(0xFF2563EB),
                                                        onAction = {
                                                            if (isPaused) DownloadManager.resumeDownload(context, prog.id)
                                                            else DownloadManager.pauseDownload(context, prog.id)
                                                        }
                                                    ),
                                                    com.example.ui.components.MaQiSwipeAction(
                                                        label = "Remove",
                                                        icon = Icons.Outlined.Delete,
                                                        backgroundColor = Color(0xFFDC2626),
                                                        onAction = {
                                                            DownloadManager.cancelDownload(context, prog.id)
                                                            MaQiToaster.info("Download removed")
                                                        }
                                                    )
                                                ),
                                                modifier = Modifier.animateItem()
                                            ) {
                                                ActiveMovieDownloadCard(
                                                    progress = prog,
                                                    themeColor = themeColor,
                                                    onPause = { DownloadManager.pauseDownload(context, prog.id) },
                                                    onResume = { DownloadManager.resumeDownload(context, prog.id) },
                                                    onInspectError = { selectedFailedDownload = prog },
                                                    onCancel = {
                                                        DownloadManager.cancelDownload(context, prog.id)
                                                        MaQiToaster.info("Download removed")
                                                    }
                                                )
                                            }
                                        } else {
                                            SeriesDownloadGroupCard(
                                                group = group,
                                                isCompletedSection = false,
                                                themeColor = themeColor,
                                                onClick = { selectedSeriesId = group.animeId },
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                }

                                // Section 2: Completed (Downloaded Movies & Series)
                                if (completedGroups.isNotEmpty()) {
                                    item(key = "header_completed") {
                                        DownloadsSectionHeading(
                                            title = "Completed",
                                            count = completedGroups.size,
                                            modifier = Modifier.padding(
                                                top = if (inProgressGroups.isNotEmpty()) 10.dp else 4.dp,
                                                bottom = 2.dp
                                            )
                                        )
                                    }

                                    items(
                                        items = completedGroups.distinctBySafeKey { it.animeId },
                                        key = { "done_group_${it.animeId}" }
                                    ) { group ->
                                        if (group.isMovie) {
                                            val entity = group.completedItems.first()
                                            val watchStatus = remember(entity.id, entity.seasonNumber, entity.episodeNumber, continueWatchingList) {
                                                resolveDownloadWatchStatus(entity, continueWatchingList)
                                            }
                                            MaQiAshDisintegrationBox(
                                                isDisintegrating = disintegratingDownloadId == entity.id,
                                                onDisintegrated = {
                                                    DownloadManager.deleteDownload(context, entity)
                                                    if (disintegratingDownloadId == entity.id) {
                                                        disintegratingDownloadId = null
                                                    }
                                                    MaQiToaster.info("Download deleted")
                                                },
                                                accentColor = themeColor,
                                                modifier = Modifier.animateItem()
                                            ) {
                                                com.example.ui.components.MaQiSwipeActionsBox(
                                                    actions = listOf(
                                                        com.example.ui.components.MaQiSwipeAction(
                                                            label = "Delete",
                                                            icon = Icons.Outlined.Delete,
                                                            backgroundColor = Color(0xFFDC2626),
                                                            onAction = { itemToDelete = entity }
                                                        )
                                                    )
                                                ) {
                                                    CompletedMovieDownloadCard(
                                                        item = entity,
                                                        themeColor = themeColor,
                                                        watchStatus = watchStatus,
                                                        onPlay = {
                                                            if (isValidDownloadedEntity(entity)) {
                                                                playingDownload = entity
                                                            } else {
                                                                MaQiToaster.error("Local file not found on disk")
                                                            }
                                                        },
                                                        onDelete = { itemToDelete = entity }
                                                    )
                                                }
                                            }
                                        } else {
                                            SeriesDownloadGroupCard(
                                                group = group,
                                                isCompletedSection = true,
                                                themeColor = themeColor,
                                                onClick = { selectedSeriesId = group.animeId },
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // ==========================================
                    // DEDICATED SERIES DOWNLOAD DETAILS SCREEN
                    // ==========================================
                    val seriesActive = remember(activeList, currentSeriesId) {
                        activeList.filter { it.animeId == currentSeriesId }
                    }
                    val seriesCompleted = remember(downloadedList, currentSeriesId) {
                        downloadedList.filter { it.animeId == currentSeriesId }
                    }
                    val seriesTitle = remember(seriesActive, seriesCompleted) {
                        seriesCompleted.firstOrNull()?.animeTitle
                            ?: seriesActive.firstOrNull()?.animeTitle
                            ?: "Downloads"
                    }
                    val seriesThumb = remember(seriesActive, seriesCompleted) {
                        seriesCompleted.firstOrNull { !it.thumbnail.isNullOrBlank() }?.thumbnail
                            ?: seriesActive.firstOrNull { !it.thumbnail.isNullOrBlank() }?.thumbnail
                    }
                    val seasonEntries = remember(seriesActive, seriesCompleted) {
                        val combined = buildList {
                            seriesCompleted.forEach { add(SeriesDetailEntry.Completed(it)) }
                            seriesActive.forEach { add(SeriesDetailEntry.Active(it)) }
                        }
                        combined
                            .groupBy { it.seasonNumber }
                            .toSortedMap()
                            .mapValues { (_, list) ->
                                list.sortedWith(
                                    compareBy<SeriesDetailEntry> { it.episodeNumber }
                                        .thenBy { if (it is SeriesDetailEntry.Active) 0 else 1 }
                                )
                            }
                    }

                    val runningCount = remember(seriesActive) {
                        seriesActive.count {
                            it.state == DownloadState.DOWNLOADING ||
                                it.state == DownloadState.EXTRACTING ||
                                it.state == DownloadState.QUEUED
                        }
                    }
                    val pausedOrFailedCount = remember(seriesActive) {
                        seriesActive.count {
                            it.state == DownloadState.PAUSED || it.state == DownloadState.FAILED
                        }
                    }

                    SeriesDownloadDetailsScreen(
                        title = seriesTitle,
                        posterUrl = seriesThumb,
                        completedCount = seriesCompleted.size,
                        activeCount = seriesActive.size,
                        runningCount = runningCount,
                        pausedOrFailedCount = pausedOrFailedCount,
                        seasonEntries = seasonEntries,
                        continueWatchingList = continueWatchingList,
                        disintegratingDownloadId = disintegratingDownloadId,
                        themeColor = themeColor,
                        bottomPaddingDp = if (showBackButton) 28 else 104,
                        isParallelUnlocked = isParallelUnlocked,
                        isParallelEnabled = isParallelActive,
                        parallelHoursLeft = parallelHoursLeft,
                        onParallelToggle = handleParallelToggle,
                        onPauseAll = {
                            val count = DownloadManager.pauseAllForSeries(context, currentSeriesId)
                            if (count > 0) {
                                MaQiToaster.info("Paused $count ${if (count == 1) "download" else "downloads"}")
                            }
                        },
                        onResumeAll = {
                            val count = DownloadManager.resumeAllForSeries(context, currentSeriesId)
                            if (count > 0) {
                                MaQiToaster.info("Resuming $count ${if (count == 1) "download" else "downloads"}")
                            }
                        },
                        onBack = { selectedSeriesId = null },
                        onPlayCompleted = { entity ->
                            if (isValidDownloadedEntity(entity)) {
                                playingDownload = entity
                            } else {
                                MaQiToaster.error("Local file not found on disk")
                            }
                        },
                        onRequestDeleteCompleted = { entity -> itemToDelete = entity },
                        onConfirmedDeleteCompleted = { entity ->
                            DownloadManager.deleteDownload(context, entity)
                            if (disintegratingDownloadId == entity.id) {
                                disintegratingDownloadId = null
                            }
                            MaQiToaster.info("Download deleted")
                        },
                        onPauseActive = { prog -> DownloadManager.pauseDownload(context, prog.id) },
                        onResumeActive = { prog -> DownloadManager.resumeDownload(context, prog.id) },
                        onInspectError = { prog -> selectedFailedDownload = prog },
                        onCancelActive = { prog ->
                            DownloadManager.cancelDownload(context, prog.id)
                            MaQiToaster.info("Download removed")
                        }
                    )
                }
            }
        }

        // Clear All Saved Downloads Dialog
        if (showClearAllDialog) {
            AlertDialog(
                onDismissRequest = { showClearAllDialog = false },
                containerColor = MaQiDesign.Surface,
                shape = MaQiDesign.DialogShape,
                title = {
                    Text(
                        text = "Clear All Downloads?",
                        color = PureWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                },
                text = {
                    Text(
                        text = "Delete all ${downloadedList.size} saved downloads (${formatBytesSize(totalSavedBytes)}) from your device?",
                        color = LightGreyText,
                        fontSize = 13.5.sp,
                        fontFamily = MazzardFontFamily
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val toDelete = downloadedList.toList()
                            showClearAllDialog = false
                            toDelete.forEach { DownloadManager.deleteDownload(context, it) }
                            MaQiToaster.info("Cleared ${toDelete.size} downloads")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaQiDesign.Danger),
                        shape = MaQiDesign.ControlShape
                    ) {
                        Text("Clear All", color = PureWhite, fontWeight = FontWeight.Bold, fontFamily = MazzardFontFamily)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearAllDialog = false }) {
                        Text("Cancel", color = LightGreyText, fontFamily = MazzardFontFamily)
                    }
                }
            )
        }

        // Single Delete Confirmation Dialog
        if (itemToDelete != null) {
            val item = itemToDelete!!
            AlertDialog(
                onDismissRequest = { itemToDelete = null },
                containerColor = MaQiDesign.Surface,
                shape = MaQiDesign.DialogShape,
                title = {
                    Text(
                        text = "Delete Download?",
                        color = PureWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                },
                text = {
                    val label = if (isFullMovieTitle(item.episodeTitle)) {
                        "${item.animeTitle} (${item.quality})"
                    } else {
                        "${item.animeTitle} S${item.seasonNumber} E${item.episodeNumber} (${item.quality})"
                    }
                    Text(
                        text = "Delete $label (${formatBytesSize(item.totalBytes)}) from your device?",
                        color = LightGreyText,
                        fontSize = 13.5.sp,
                        fontFamily = MazzardFontFamily
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            disintegratingDownloadId = item.id
                            itemToDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaQiDesign.Danger),
                        shape = MaQiDesign.ControlShape
                    ) {
                        Text("Delete", color = PureWhite, fontWeight = FontWeight.Bold, fontFamily = MazzardFontFamily)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { itemToDelete = null }) {
                        Text("Cancel", color = LightGreyText, fontFamily = MazzardFontFamily)
                    }
                }
            )
        }

        // Failed Download Error Modal
        if (selectedFailedDownload != null) {
            val failedItem = selectedFailedDownload!!
            val formattedErr = remember(failedItem.errorTitle, failedItem.errorMessage) {
                if (failedItem.errorTitle == "Server Unreachable" && !failedItem.errorMessage.isNullOrBlank()) {
                    AppErrorInfo(
                        title = failedItem.errorTitle,
                        message = failedItem.errorMessage,
                        suggestion = "Tap Retry, or switch between Wi-Fi and mobile data.",
                        category = AppErrorCategory.SERVER_BUSY,
                        badgeText = "UNREACHABLE"
                    )
                } else {
                    AppErrorFormatter.fromRawMessage(
                        failedItem.errorMessage ?: failedItem.errorTitle,
                        "download"
                    )
                }
            }
            MaQiErrorDialog(
                error = formattedErr,
                subtitle = "${failedItem.animeTitle} • S${failedItem.seasonNumber} E${String.format(Locale.US, "%02d", failedItem.episodeNumber)} (${failedItem.quality})",
                onRetry = {
                    selectedFailedDownload = null
                    DownloadManager.resumeDownload(context, failedItem.id)
                },
                retryLabel = "Retry Download",
                onDismiss = { selectedFailedDownload = null }
            )
        }

        // Full-Screen Offline Video Player Overlay
        if (playingDownload != null) {
            val currentItem = playingDownload!!
            val siblingEpisodes = remember(downloadedList, currentItem.animeId) {
                downloadedList
                    .filter { it.animeId == currentItem.animeId && isValidDownloadedEntity(it) }
                    .sortedWith(compareBy<DownloadedEpisodeEntity> { it.seasonNumber }.thenBy { it.episodeNumber })
            }
            OfflineVideoPlayerOverlay(
                download = currentItem,
                siblingDownloads = siblingEpisodes,
                onSelectDownload = { nextItem -> playingDownload = nextItem },
                onDismiss = { playingDownload = null },
                onProgressUpdate = { curSec, durSec ->
                    onPlaybackProgress?.invoke(currentItem, curSec, durSec)
                },
                onCompletedPlayback = { finishedItem ->
                    if (autoDeleteWatched) {
                        DownloadManager.deleteDownload(context, finishedItem)
                        Toast.makeText(
                            context,
                            "Auto-deleted watched episode: ${finishedItem.animeTitle}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
        }

        if (showStorageLocationDialog) {
            com.example.ui.components.DownloadStorageLocationDialog(
                selectedKey = selectedStorageKey,
                onSelect = { option ->
                    com.example.data.downloader.DownloadStorage.setSelectedLocationKey(context, option.key)
                    selectedStorageKey = option.key
                    MaQiToaster.info("Downloads will save to ${option.label}")
                    showStorageLocationDialog = false
                },
                onDismiss = { showStorageLocationDialog = false }
            )
        }

        // 24h 3x Parallel Downloads Unlock Ad Dialog
        if (showParallelAdDialog) {
            MaQiAdUnlockDialog(
                onUnlocked = {
                    showParallelAdDialog = false
                    DownloadManager.grantParallelUnlock(context)
                    MaQiToaster.success("3x Parallel Downloads unlocked for 24h!")
                },
                onDismiss = { showParallelAdDialog = false },
                titleOverride = "Unlock 3x Parallel Downloads",
                badgeOverride = "24 Hours • Up to 3 at Once",
                messageOverride = "Watch 1 ad to download 3 at once (24h).",
                ctaLabelOverride = "Unlock 3x Downloads",
                subtitleOverride = "Unlocks for 24h",
                grantGlobalPass = false
            )
        }
    }
}

@Composable
private fun DownloadsSectionHeading(
    title: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = PureWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily
        )
        Text(
            text = "$count",
            color = LightGreyText.copy(alpha = 0.65f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = MazzardFontFamily
        )
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeriesDownloadOptionsSheet(
    title: String,
    runningCount: Int,
    pausedOrFailedCount: Int,
    isParallelUnlocked: Boolean,
    isParallelEnabled: Boolean,
    hoursLeft: Int,
    themeColor: Color,
    onDismiss: () -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onParallelToggle: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shouldPause = runningCount > 0
    val actionCount = if (shouldPause) runningCount else pausedOrFailedCount
    val epWord = if (actionCount == 1) "episode" else "episodes"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaQiDesign.Surface,
        scrimColor = MaQiDesign.Scrim,
        dragHandle = { com.example.ui.theme.MaQiSheetDragHandle() },
        shape = MaQiDesign.SheetShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                Text(
                    text = "Download Options",
                    color = PureWhite,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = title,
                    color = LightGreyText.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            // 1. Pause All / Resume All
            if (actionCount > 0) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScaleEffect(0.98f)
                        .clip(MaQiDesign.CardShape)
                        .clickable {
                            onDismiss()
                            if (shouldPause) onPauseAll() else onResumeAll()
                        },
                    shape = MaQiDesign.CardShape,
                    color = MaQiDesign.Card,
                    border = BorderStroke(0.8.dp, MaQiDesign.Border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaQiDesign.CardElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (shouldPause) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = PureWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (shouldPause) "Pause All" else "Resume All",
                                color = PureWhite,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                            Text(
                                text = if (shouldPause) {
                                    "Pause $actionCount active $epWord"
                                } else {
                                    "Resume $actionCount paused $epWord"
                                },
                                color = LightGreyText.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            }

            // 2. Multiple Downloads (3x Parallel • 24h ad unlock)
            val parallelSubtitle = when {
                isParallelUnlocked && isParallelEnabled && hoursLeft > 0 ->
                    "Active • ${hoursLeft}h remaining"
                isParallelUnlocked && isParallelEnabled ->
                    "Active • Up to 3 episodes at once"
                isParallelUnlocked ->
                    "1x queue • Tap to turn on 3x (${hoursLeft}h left)"
                else ->
                    "Watch 1 quick ad to unlock for 24h"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScaleEffect(0.98f)
                    .clip(MaQiDesign.CardShape)
                    .clickable {
                        if (!isParallelUnlocked) {
                            onDismiss()
                        }
                        onParallelToggle()
                    },
                shape = MaQiDesign.CardShape,
                color = if (isParallelUnlocked && isParallelEnabled) {
                    themeColor.copy(alpha = 0.10f)
                } else {
                    MaQiDesign.Card
                },
                border = BorderStroke(
                    0.8.dp,
                    if (isParallelUnlocked && isParallelEnabled) {
                        themeColor.copy(alpha = 0.45f)
                    } else {
                        MaQiDesign.Border
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isParallelUnlocked && isParallelEnabled) {
                                    themeColor.copy(alpha = 0.18f)
                                } else {
                                    MaQiDesign.CardElevated
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isParallelUnlocked) Icons.Filled.Speed else Icons.Filled.Lock,
                            contentDescription = null,
                            tint = if (isParallelUnlocked && isParallelEnabled) themeColor else PureWhite,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Download 3 at once",
                            color = PureWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                        Text(
                            text = parallelSubtitle,
                            color = if (isParallelUnlocked && isParallelEnabled) {
                                themeColor.copy(alpha = 0.9f)
                            } else {
                                LightGreyText.copy(alpha = 0.72f)
                            },
                            fontSize = 12.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                    if (isParallelUnlocked) {
                        Switch(
                            checked = isParallelEnabled,
                            onCheckedChange = { onParallelToggle() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = themeColor,
                                uncheckedThumbColor = LightGreyText,
                                uncheckedTrackColor = MaQiDesign.CardElevated,
                                uncheckedBorderColor = MaQiDesign.BorderStrong
                            )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(themeColor.copy(alpha = 0.14f))
                                .border(0.8.dp, themeColor.copy(alpha = 0.45f), CircleShape)
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "24h",
                                color = themeColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            }

            // 3. Cancel (clean dismiss button matching MaQi style)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScaleEffect(0.98f)
                    .clip(MaQiDesign.ButtonShape)
                    .clickable(onClick = onDismiss),
                shape = MaQiDesign.ButtonShape,
                color = MaQiDesign.CardElevated,
                border = BorderStroke(0.8.dp, MaQiDesign.Border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        color = PureWhite.copy(alpha = 0.9f),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadLandscapeThumb(
    imageUrl: String?,
    contentDescription: String,
    progressRatio: Float? = null,
    progressColor: Color = PureWhite,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(width = 108.dp, height = 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaQiDesign.CardElevated)
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                tint = LightGreyText.copy(alpha = 0.4f),
                modifier = Modifier
                    .size(22.dp)
                    .align(Alignment.Center)
            )
        }

        if (progressRatio != null && progressRatio > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressRatio.coerceIn(0f, 1f))
                        .background(progressColor)
                )
            }
        }
    }
}

@Composable
private fun SeriesDownloadGroupCard(
    group: DownloadGroupSummary,
    isCompletedSection: Boolean,
    themeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDownloading = group.activeItems.count {
        it.state == DownloadState.DOWNLOADING || it.state == DownloadState.EXTRACTING
    }
    val activePaused = group.activeItems.count { it.state == DownloadState.PAUSED }
    val activeFailed = group.activeItems.count { it.state == DownloadState.FAILED }
    val totalCount = if (isCompletedSection) group.completedItems.size else group.activeItems.size
    val epWord = if (totalCount == 1) "episode" else "episodes"

    val statusText = if (isCompletedSection) {
        "$totalCount $epWord • $totalCount downloaded"
    } else {
        buildString {
            append("$totalCount $epWord")
            if (activeDownloading > 0) append(" • $activeDownloading downloading")
            else if (activePaused > 0) append(" • $activePaused paused")
            else if (activeFailed > 0) append(" • $activeFailed failed")
            else append(" • queued")
        }
    }

    val avgProgress = if (!isCompletedSection && group.activeItems.isNotEmpty() && activeDownloading > 0) {
        group.activeItems.map { it.progressPercent / 100f }.average().toFloat().coerceIn(0f, 1f)
    } else null
    val animatedAvg by animateFloatAsState(
        targetValue = avgProgress ?: 0f,
        animationSpec = tween(260),
        label = "seriesGroupProgress"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleEffect(0.98f)
            .clickable(onClick = onClick),
        shape = MaQiDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(0.8.dp, MaQiDesign.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadLandscapeThumb(
                imageUrl = group.thumbnail,
                contentDescription = group.title
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.title,
                    color = PureWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = statusText,
                    color = when {
                        !isCompletedSection && activeFailed > 0 && activeDownloading == 0 -> MaQiDesign.Danger
                        !isCompletedSection && activeDownloading > 0 -> themeColor
                        else -> LightGreyText.copy(alpha = 0.78f)
                    },
                    fontSize = 12.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (avgProgress != null) {
                    Spacer(modifier = Modifier.height(7.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaQiDesign.BorderStrong)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedAvg)
                                .background(themeColor, RoundedCornerShape(50))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open series downloads",
                tint = LightGreyText.copy(alpha = 0.75f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun ActiveMovieDownloadCard(
    progress: DownloadProgress,
    themeColor: Color,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onInspectError: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val isPaused = progress.state == DownloadState.PAUSED
    val isFailed = progress.state == DownloadState.FAILED
    val isExtracting = progress.state == DownloadState.EXTRACTING
    val isDownloading = progress.state == DownloadState.DOWNLOADING
    val animatedProgress by animateFloatAsState(
        targetValue = (progress.progressPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(260),
        label = "activeMovieProgress"
    )

    val shortLang = formatShortLang(progress.language)
    val metaLine = when {
        isFailed -> "${progress.quality} • $shortLang • Failed"
        isPaused -> "${progress.quality} • $shortLang • Paused"
        isExtracting -> "${progress.quality} • $shortLang • Preparing..."
        isDownloading -> {
            val speed = progress.speedFormatted.takeIf { it.isNotBlank() }
            if (speed != null) "${progress.quality} • ${progress.progressPercent}% • $speed"
            else "${progress.quality} • $shortLang • ${progress.progressPercent}%"
        }
        else -> "${progress.quality} • $shortLang • Queued"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleEffect(0.98f)
            .clickable {
                when {
                    isFailed -> onInspectError()
                    isPaused -> onResume()
                    isDownloading -> onPause()
                }
            },
        shape = MaQiDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(
            0.8.dp,
            if (isFailed) MaQiDesign.Danger.copy(alpha = 0.45f) else MaQiDesign.Border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadLandscapeThumb(
                imageUrl = progress.thumbnail,
                contentDescription = progress.animeTitle
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = progress.animeTitle,
                    color = PureWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    color = when {
                        isFailed -> MaQiDesign.Danger
                        isDownloading -> themeColor
                        else -> LightGreyText.copy(alpha = 0.78f)
                    },
                    fontSize = 12.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaQiDesign.BorderStrong)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .background(
                                color = when {
                                    isFailed -> MaQiDesign.Danger
                                    isPaused -> Color.White.copy(alpha = 0.9f)
                                    else -> themeColor
                                },
                                shape = RoundedCornerShape(50)
                            )
                    )
                }
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Download options",
                        tint = PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                ActiveDownloadDropdownMenu(
                    expanded = showMenu,
                    isPaused = isPaused,
                    isFailed = isFailed,
                    onDismiss = { showMenu = false },
                    onPause = onPause,
                    onResume = onResume,
                    onInspectError = onInspectError,
                    onCancel = onCancel
                )
            }
        }
    }
}

@Composable
private fun CompletedMovieDownloadCard(
    item: DownloadedEpisodeEntity,
    themeColor: Color,
    watchStatus: DownloadWatchStatus?,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val sizeBytes = remember(item.totalBytes, item.localM3u8Path) {
        if (item.totalBytes > 0L) item.totalBytes else File(item.localM3u8Path).length().coerceAtLeast(0L)
    }
    val metaLine = "${item.quality} • ${formatShortLang(item.language)} • ${formatBytesSize(sizeBytes)}"

    Card(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleEffect(0.98f)
            .clickable(onClick = onPlay),
        shape = MaQiDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(0.8.dp, MaQiDesign.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadLandscapeThumb(
                imageUrl = item.thumbnail,
                contentDescription = item.animeTitle,
                progressRatio = watchStatus?.progressRatio,
                progressColor = if (watchStatus?.isWatched == true) Color(0xFF4ADE80) else themeColor
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.animeTitle,
                    color = PureWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    color = LightGreyText.copy(alpha = 0.78f),
                    fontSize = 12.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Options",
                        tint = PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                CompletedDownloadDropdownMenu(
                    expanded = showMenu,
                    onDismiss = { showMenu = false },
                    onPlay = onPlay,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun SeriesDownloadDetailsScreen(
    title: String,
    posterUrl: String?,
    completedCount: Int,
    activeCount: Int,
    runningCount: Int,
    pausedOrFailedCount: Int,
    seasonEntries: Map<Int, List<SeriesDetailEntry>>,
    continueWatchingList: List<ContinueWatchingEntity>,
    disintegratingDownloadId: String?,
    themeColor: Color,
    bottomPaddingDp: Int,
    isParallelUnlocked: Boolean,
    isParallelEnabled: Boolean,
    parallelHoursLeft: Int,
    onParallelToggle: () -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onBack: () -> Unit,
    onPlayCompleted: (DownloadedEpisodeEntity) -> Unit,
    onRequestDeleteCompleted: (DownloadedEpisodeEntity) -> Unit,
    onConfirmedDeleteCompleted: (DownloadedEpisodeEntity) -> Unit,
    onPauseActive: (DownloadProgress) -> Unit,
    onResumeActive: (DownloadProgress) -> Unit,
    onInspectError: (DownloadProgress) -> Unit,
    onCancelActive: (DownloadProgress) -> Unit
) {
    var showOptionsSheet by remember { mutableStateOf(false) }

    val detailSubtitle = buildString {
        if (completedCount > 0) {
            append("$completedCount ${if (completedCount == 1) "episode" else "episodes"} on this device")
        }
        if (activeCount > 0) {
            if (isNotEmpty()) append(" • ")
            append("$activeCount in progress")
        }
    }.ifBlank { "No episodes" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        // Clean Details Header (Back + compact poster + Series Title + episode count + Options icon)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = PureWhite,
                    modifier = Modifier.size(22.dp)
                )
            }

            if (!posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 34.dp, height = 46.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaQiDesign.CardElevated)
                )
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = PureWhite,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = detailSubtitle,
                    color = LightGreyText.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (activeCount > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .pressScaleEffect(0.94f)
                        .clip(CircleShape)
                        .background(
                            if (isParallelUnlocked && isParallelEnabled) {
                                themeColor.copy(alpha = 0.14f)
                            } else {
                                MaQiDesign.Card
                            }
                        )
                        .border(
                            0.8.dp,
                            if (isParallelUnlocked && isParallelEnabled) {
                                themeColor.copy(alpha = 0.48f)
                            } else {
                                MaQiDesign.Border
                            },
                            CircleShape
                        )
                        .clickable { showOptionsSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Download options",
                        tint = if (isParallelUnlocked && isParallelEnabled) themeColor else PureWhite.copy(alpha = 0.9f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = bottomPaddingDp.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            seasonEntries.forEach { (seasonNum, entries) ->
                item(key = "season_header_$seasonNum") {
                    Text(
                        text = "Season $seasonNum",
                        color = PureWhite.copy(alpha = 0.92f),
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                }

                items(
                    items = entries.distinctBySafeKey { it.idKey },
                    key = { it.idKey }
                ) { entry ->
                    when (entry) {
                        is SeriesDetailEntry.Completed -> {
                            val entity = entry.entity
                            val watchStatus = remember(entity.id, entity.seasonNumber, entity.episodeNumber, continueWatchingList) {
                                resolveDownloadWatchStatus(entity, continueWatchingList)
                            }
                            MaQiAshDisintegrationBox(
                                isDisintegrating = disintegratingDownloadId == entity.id,
                                onDisintegrated = { onConfirmedDeleteCompleted(entity) },
                                accentColor = themeColor,
                                modifier = Modifier.animateItem()
                            ) {
                                SeriesEpisodeCompletedCard(
                                    item = entity,
                                    themeColor = themeColor,
                                    watchStatus = watchStatus,
                                    onPlay = { onPlayCompleted(entity) },
                                    onDelete = { onRequestDeleteCompleted(entity) }
                                )
                            }
                        }

                        is SeriesDetailEntry.Active -> {
                            val prog = entry.progress
                            SeriesEpisodeActiveCard(
                                progress = prog,
                                themeColor = themeColor,
                                onPause = { onPauseActive(prog) },
                                onResume = { onResumeActive(prog) },
                                onInspectError = { onInspectError(prog) },
                                onCancel = { onCancelActive(prog) },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showOptionsSheet && activeCount > 0) {
        SeriesDownloadOptionsSheet(
            title = title,
            runningCount = runningCount,
            pausedOrFailedCount = pausedOrFailedCount,
            isParallelUnlocked = isParallelUnlocked,
            isParallelEnabled = isParallelEnabled,
            hoursLeft = parallelHoursLeft,
            themeColor = themeColor,
            onDismiss = { showOptionsSheet = false },
            onPauseAll = onPauseAll,
            onResumeAll = onResumeAll,
            onParallelToggle = onParallelToggle
        )
    }
}

@Composable
private fun SeriesEpisodeCompletedCard(
    item: DownloadedEpisodeEntity,
    themeColor: Color,
    watchStatus: DownloadWatchStatus?,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val sizeBytes = remember(item.totalBytes, item.localM3u8Path) {
        if (item.totalBytes > 0L) item.totalBytes else File(item.localM3u8Path).length().coerceAtLeast(0L)
    }
    val heading = formatEpisodeHeading(item.seasonNumber, item.episodeNumber, item.episodeTitle)
    val metaLine = buildString {
        append("${item.quality} • ${formatShortLang(item.language)} • ${formatBytesSize(sizeBytes)}")
        if (watchStatus?.isWatched == true) append(" • Watched")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleEffect(0.98f)
            .clickable(onClick = onPlay),
        shape = MaQiDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(0.8.dp, MaQiDesign.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadLandscapeThumb(
                imageUrl = item.thumbnail,
                contentDescription = heading,
                progressRatio = watchStatus?.progressRatio,
                progressColor = if (watchStatus?.isWatched == true) Color(0xFF4ADE80) else themeColor
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = heading,
                    color = PureWhite,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    color = if (watchStatus?.isWatched == true) Color(0xFF4ADE80).copy(alpha = 0.9f) else LightGreyText.copy(alpha = 0.78f),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Episode options",
                        tint = PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                CompletedDownloadDropdownMenu(
                    expanded = showMenu,
                    onDismiss = { showMenu = false },
                    onPlay = onPlay,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun SeriesEpisodeActiveCard(
    progress: DownloadProgress,
    themeColor: Color,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onInspectError: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val isPaused = progress.state == DownloadState.PAUSED
    val isFailed = progress.state == DownloadState.FAILED
    val isExtracting = progress.state == DownloadState.EXTRACTING
    val isDownloading = progress.state == DownloadState.DOWNLOADING
    val animatedProgress by animateFloatAsState(
        targetValue = (progress.progressPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(260),
        label = "seriesEpProgress"
    )
    val heading = formatEpisodeHeading(progress.seasonNumber, progress.episodeNumber, progress.episodeTitle)
    val shortLang = formatShortLang(progress.language)
    val metaLine = when {
        isFailed -> "${progress.quality} • $shortLang • Failed"
        isPaused -> "${progress.quality} • $shortLang • Paused (${progress.progressPercent}%)"
        isExtracting -> "${progress.quality} • $shortLang • Preparing..."
        isDownloading -> {
            val speed = progress.speedFormatted.takeIf { it.isNotBlank() }
            if (speed != null) "${progress.quality} • ${progress.progressPercent}% • $speed"
            else "${progress.quality} • $shortLang • ${progress.progressPercent}%"
        }
        else -> "${progress.quality} • $shortLang • Queued"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleEffect(0.98f)
            .clickable {
                when {
                    isFailed -> onInspectError()
                    isPaused -> onResume()
                    isDownloading -> onPause()
                }
            },
        shape = MaQiDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(
            0.8.dp,
            if (isFailed) MaQiDesign.Danger.copy(alpha = 0.45f) else MaQiDesign.Border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadLandscapeThumb(
                imageUrl = progress.thumbnail,
                contentDescription = heading
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = heading,
                    color = PureWhite,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    color = when {
                        isFailed -> MaQiDesign.Danger
                        isDownloading -> themeColor
                        else -> LightGreyText.copy(alpha = 0.78f)
                    },
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(7.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaQiDesign.BorderStrong)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .background(
                                color = when {
                                    isFailed -> MaQiDesign.Danger
                                    isPaused -> Color.White.copy(alpha = 0.9f)
                                    else -> themeColor
                                },
                                shape = RoundedCornerShape(50)
                            )
                    )
                }
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Episode options",
                        tint = PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                ActiveDownloadDropdownMenu(
                    expanded = showMenu,
                    isPaused = isPaused,
                    isFailed = isFailed,
                    onDismiss = { showMenu = false },
                    onPause = onPause,
                    onResume = onResume,
                    onInspectError = onInspectError,
                    onCancel = onCancel
                )
            }
        }
    }
}

@Composable
private fun ActiveDownloadDropdownMenu(
    expanded: Boolean,
    isPaused: Boolean,
    isFailed: Boolean,
    onDismiss: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onInspectError: () -> Unit,
    onCancel: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaQiDesign.Surface
    ) {
        if (isFailed) {
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                        Text("Retry", color = PureWhite, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                    }
                },
                onClick = {
                    onDismiss()
                    onResume()
                }
            )
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = LightGreyText, modifier = Modifier.size(16.dp))
                        Text("Error Details", color = LightGreyText, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                    }
                },
                onClick = {
                    onDismiss()
                    onInspectError()
                }
            )
        } else if (isPaused) {
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                        Text("Resume", color = PureWhite, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                    }
                },
                onClick = {
                    onDismiss()
                    onResume()
                }
            )
        } else {
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Pause, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                        Text("Pause", color = PureWhite, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                    }
                },
                onClick = {
                    onDismiss()
                    onPause()
                }
            )
        }
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = MaQiDesign.Danger, modifier = Modifier.size(16.dp))
                    Text("Remove", color = MaQiDesign.Danger, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                }
            },
            onClick = {
                onDismiss()
                onCancel()
            }
        )
    }
}

@Composable
private fun CompletedDownloadDropdownMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaQiDesign.Surface
    ) {
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                    Text("Play Offline", color = PureWhite, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                }
            },
            onClick = {
                onDismiss()
                onPlay()
            }
        )
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaQiDesign.Danger, modifier = Modifier.size(16.dp))
                    Text("Delete", color = MaQiDesign.Danger, fontSize = 13.5.sp, fontFamily = MazzardFontFamily)
                }
            },
            onClick = {
                onDismiss()
                onDelete()
            }
        )
    }
}

@Composable
private fun DownloadsEmptyState(
    themeColor: Color,
    onExploreClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .background(MaQiDesign.Card, CircleShape)
                    .border(0.8.dp, MaQiDesign.BorderStrong, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = themeColor,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "No Downloads Yet",
                color = PureWhite,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MazzardFontFamily
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Your offline downloads appear here.",
                color = LightGreyText.copy(alpha = 0.78f),
                fontSize = 13.sp,
                fontFamily = MazzardFontFamily,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onExploreClick,
                shape = MaQiDesign.ButtonShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeColor,
                    contentColor = Color.Black
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 11.dp)
            ) {
                Text(
                    text = "Explore Trending",
                    fontFamily = MazzardFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                )
            }
        }
    }
}

/**
 * Full-Screen Offline Video Player Overlay: plays downloaded Movie or Episode directly in the
 * Activity window using MaQi NativePlayerScreen with full landscape immersive mode and Episode Drawer.
 */
@OptIn(UnstableApi::class)
@Composable
private fun OfflineVideoPlayerOverlay(
    download: DownloadedEpisodeEntity,
    siblingDownloads: List<DownloadedEpisodeEntity>,
    onSelectDownload: (DownloadedEpisodeEntity) -> Unit,
    onDismiss: () -> Unit,
    onProgressUpdate: (currentSeconds: Int, totalSeconds: Int) -> Unit = { _, _ -> },
    onCompletedPlayback: (DownloadedEpisodeEntity) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    DisposableEffect(activity) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
        activity?.window?.decorView?.postDelayed({
            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, true)
        }, 150L)

        onDispose {
            com.example.util.PipManager.setVideoPlaying(activity, false)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            com.example.ui.theme.AppThemeConfig.applyImmersiveFullscreen(activity, false)
        }
    }

    val offlineExtractResult = remember(download.localM3u8Path, download.localDirPath, download.quality, download.language) {
        val localFile = File(download.localM3u8Path)
        val localUriStr = android.net.Uri.fromFile(localFile).toString()
        val offlineSubtitles = mutableListOf<com.example.data.extractor.ExtractedSubtitleTrack>()

        try {
            val subMetaFile = File(download.localDirPath, "subtitles.json")
            if (subMetaFile.exists()) {
                val arr = org.json.JSONArray(subMetaFile.readText())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("path", "")
                    val file = File(path)
                    if (file.exists() && file.length() > 0L) {
                        offlineSubtitles.add(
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

        val offlineType = when {
            com.example.data.downloader.OfflineDashHelper.isDashMarkerPath(download.localM3u8Path) -> "dash"
            download.localM3u8Path.endsWith(".m3u8", ignoreCase = true) -> "hls"
            else -> "mp4"
        }
        com.example.data.extractor.ExtractResult(
            url = localUriStr,
            headers = emptyMap(),
            sourceName = "Offline (${download.quality})",
            subtitleTracks = offlineSubtitles,
            streamLinks = listOf(
                com.example.data.extractor.ExtractedStreamLink(
                    id = "offline_${download.id}",
                    name = "Offline (${download.quality})",
                    quality = download.quality,
                    url = localUriStr,
                    type = offlineType,
                    audio = download.language,
                    headers = emptyMap(),
                    subtitles = offlineSubtitles
                )
            )
        )
    }

    val isMovieItem = download.episodeTitle.equals("Full Movie", ignoreCase = true)

    val playerEpisodes = remember(siblingDownloads, isMovieItem) {
        if (isMovieItem) {
            emptyList()
        } else {
            siblingDownloads.map { ep ->
                PlayerEpisodeItem(
                    episodeNumber = ep.episodeNumber,
                    title = ep.episodeTitle.ifBlank { "Episode ${ep.episodeNumber}" },
                    subtitle = "S${ep.seasonNumber} E${ep.episodeNumber} • ${ep.quality}",
                    thumbnailUrl = ep.thumbnail
                )
            }
        }
    }

    val nextOfflineEpisode = remember(siblingDownloads, download.id) {
        val idx = siblingDownloads.indexOfFirst { it.id == download.id }
        if (idx in 0 until siblingDownloads.size - 1) siblingDownloads[idx + 1] else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .zIndex(99f)
    ) {
        key(download.id) {
            com.example.ui.player.NativePlayerScreen(
                result = offlineExtractResult,
                title = download.animeTitle,
                subtitle = if (isMovieItem) {
                    "Movie • ${download.quality}"
                } else {
                    "Season ${download.seasonNumber} • Episode ${download.episodeNumber}"
                },
                seasonTitle = "Season ${download.seasonNumber}",
                currentEpisodeNumber = download.episodeNumber,
                isMovie = isMovieItem,
                episodes = playerEpisodes,
                defaultThumbnailUrl = download.thumbnail,
                onSelectEpisode = { epNum ->
                    siblingDownloads.firstOrNull { it.episodeNumber == epNum }?.let { onSelectDownload(it) }
                },
                onNextEpisode = if (nextOfflineEpisode != null) {
                    {
                        onCompletedPlayback(download)
                        onSelectDownload(nextOfflineEpisode)
                    }
                } else {
                    null
                },
                isFullscreen = true,
                onToggleFullscreen = null,
                onProgressUpdate = onProgressUpdate,
                onBackClick = onDismiss,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
