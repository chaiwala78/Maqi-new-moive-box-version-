package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.StatFs
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.example.data.downloader.DownloadManager
import com.example.data.downloader.DownloadProgress
import com.example.data.downloader.DownloadState
import com.example.data.local.AnimeDatabase
import com.example.data.local.DownloadedEpisodeEntity
import com.example.ui.components.DownloadWatchStatus
import com.example.ui.components.MaQiAshDisintegrationBox
import com.example.ui.components.distinctBySafeKey
import com.example.ui.components.resolveDownloadWatchStatus
import com.example.ui.player.PlayerEpisodeItem
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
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

private fun isValidDownloadedEntity(entity: DownloadedEpisodeEntity): Boolean {
    if (!entity.state.equals("COMPLETED", ignoreCase = true)) return false
    if (entity.localM3u8Path.isBlank()) return false
    val f = File(entity.localM3u8Path)
    if (!f.exists() || !f.isFile) return false
    val actualBytes = if (entity.totalBytes > 0L) entity.totalBytes else f.length()
    return actualBytes >= 100 * 1024L
}

@Composable
fun DownloadsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val themeColor = LocalThemeColor.current
    val animeDao = remember { AnimeDatabase.getDatabase(context).animeDao() }

    val allDbDownloads by animeDao.getAllDownloads().collectAsState(initial = emptyList())
    val continueWatchingList by animeDao.getContinueWatchingList().collectAsState(initial = emptyList())
    val activeDownloadsMap by DownloadManager.activeDownloads.collectAsState()
    val isQueueRestored by DownloadManager.queueRestored.collectAsState()

    // Ensure any paused/interrupted downloads from disk queue are visible immediately
    LaunchedEffect(Unit) {
        DownloadManager.restorePersistedDownloads(context)
    }

    // Automatically purge only broken/0-byte COMPLETED ghost entries after queue restore completes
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

    var playingDownload by remember { mutableStateOf<DownloadedEpisodeEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<DownloadedEpisodeEntity?>(null) }
    var disintegratingDownloadId by remember { mutableStateOf<String?>(null) }
    var selectedFailedDownload by remember { mutableStateOf<DownloadProgress?>(null) }
    var collapsedActiveShows by remember { mutableStateOf(setOf<Int>()) }
    var expandedCompletedSeries by remember { mutableStateOf(setOf<Int>()) }

    val sharedPrefs = remember(context) { context.getSharedPreferences("maqi_settings", Context.MODE_PRIVATE) }
    var autoDeleteWatched by remember {
        mutableStateOf(sharedPrefs.getBoolean("downloads_auto_delete_watched", false))
    }

    val (freeStorageBytes, totalStorageBytes) = remember(downloadedList.size, activeList.size) {
        try {
            val stat = StatFs(context.filesDir.absolutePath)
            Pair(stat.availableBytes.coerceAtLeast(0L), stat.totalBytes.coerceAtLeast(1L))
        } catch (_: Exception) {
            Pair(0L, 1L)
        }
    }

    val maqiUsedBytes = remember(downloadedList, activeList) {
        val completedSum = downloadedList.sumOf { it.totalBytes.coerceAtLeast(0L) }
        val activeSum = activeList.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
        completedSum + activeSum
    }

    BackHandler {
        if (playingDownload != null) {
            playingDownload = null
        } else {
            onBackClick()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(com.example.ui.theme.MaQiDesign.Background)
    ) {
        if (playingDownload == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
            ) {
                // ==========================================
                // 1. CLEAN TOP HEADER BAR
                // ==========================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color(0xFF141520), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column {
                        Text(
                            text = "Downloads",
                            color = PureWhite,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        val subSummary = if (activeList.isNotEmpty()) {
                            "${downloadedList.size} saved • ${activeList.size} downloading"
                        } else {
                            "${downloadedList.size} saved • ${formatBytesSize(maqiUsedBytes)}"
                        }
                        Text(
                            text = subSummary,
                            color = Color(0xFF8E8FA3),
                            fontSize = 12.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                // ==========================================
                // 2. MINIMAL STORAGE + AUTO-DELETE CARD
                // ==========================================
                StorageTelemetryCard(
                    maqiUsedBytes = maqiUsedBytes,
                    freeBytes = freeStorageBytes,
                    totalBytes = totalStorageBytes,
                    autoDeleteWatched = autoDeleteWatched,
                    themeColor = themeColor,
                    onToggleAutoDelete = { checked ->
                        autoDeleteWatched = checked
                        sharedPrefs.edit().putBoolean("downloads_auto_delete_watched", checked).apply()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )

                val groupedActive = remember(activeList) {
                    activeList.groupBy { it.animeId }
                }

                val groupedCompleted = remember(downloadedList) {
                    downloadedList.groupBy { it.animeId }
                }

                if (downloadedList.isEmpty() && activeList.isEmpty()) {
                    // ==========================================
                    // CLEAN EMPTY STATE
                    // ==========================================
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
                                text = "Downloaded movies, series, and anime episodes will appear here for offline viewing.",
                                color = Color(0xFF9E9EA8),
                                fontSize = 13.sp,
                                fontFamily = MazzardFontFamily,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = onBackClick,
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
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // ==========================================
                        // 3. IN PROGRESS SECTION
                        // ==========================================
                        if (activeList.isNotEmpty()) {
                            item {
                                val failedCount = activeList.count { it.state == DownloadState.FAILED }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "DOWNLOADING (${activeList.size})",
                                        color = Color(0xFF9E9FB2),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily,
                                        letterSpacing = 0.6.sp
                                    )
                                    if (failedCount >= 2) {
                                        Surface(
                                            onClick = {
                                                val retried = DownloadManager.retryAllFailedDownloads(context)
                                                if (retried > 0) {
                                                    com.example.ui.components.MaQiToaster.info("Retrying $retried downloads...")
                                                }
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = themeColor.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, themeColor.copy(alpha = 0.45f)),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = "Retry All",
                                                    tint = themeColor,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Retry All ($failedCount)",
                                                    color = themeColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            groupedActive.forEach { (animeId, showDownloads) ->
                                val showTitle = showDownloads.first().animeTitle
                                val showThumbnail = showDownloads.first().thumbnail
                                val isExpanded = !collapsedActiveShows.contains(animeId)

                                if (showDownloads.size > 1) {
                                    item(key = "active_group_$animeId") {
                                        ShowGroupCard(
                                            title = showTitle,
                                            thumbnail = showThumbnail,
                                            downloads = showDownloads,
                                            isExpanded = isExpanded,
                                            onClick = {
                                                collapsedActiveShows = if (isExpanded) {
                                                    collapsedActiveShows + animeId
                                                } else {
                                                    collapsedActiveShows - animeId
                                                }
                                            }
                                        )
                                    }
                                }

                                if (isExpanded || showDownloads.size == 1) {
                                    val uniqueActive = showDownloads.distinctBySafeKey { it.id }
                                    items(uniqueActive, key = { "in_prog_${it.id}" }) { item ->
                                        InProgressEpisodeDetailRow(
                                            progress = item,
                                            showFullTitle = showDownloads.size == 1,
                                            themeColor = themeColor,
                                            onPause = { DownloadManager.pauseDownload(context, item.id) },
                                            onResume = { DownloadManager.resumeDownload(context, item.id) },
                                            onInspectError = { selectedFailedDownload = item },
                                            onCancel = {
                                                DownloadManager.cancelDownload(context, item.id)
                                                com.example.ui.components.MaQiToaster.info("Download removed")
                                            }
                                        )
                                    }
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }

                        // ==========================================
                        // 4. COMPLETED DOWNLOADS SECTION
                        // ==========================================
                        if (downloadedList.isNotEmpty()) {
                            item {
                                Text(
                                    text = "SAVED (${downloadedList.size})",
                                    color = Color(0xFF9E9FB2),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily,
                                    letterSpacing = 0.6.sp
                                )
                            }

                            groupedCompleted.forEach { (animeId, episodesList) ->
                                val sortedEps = episodesList.sortedWith(
                                    compareBy<DownloadedEpisodeEntity> { it.seasonNumber }.thenBy { it.episodeNumber }
                                )
                                val firstItem = sortedEps.first()
                                val isMultiEpisodeSeries = sortedEps.size > 1 &&
                                    !firstItem.episodeTitle.equals("Full Movie", ignoreCase = true)

                                if (isMultiEpisodeSeries) {
                                    val isSeriesExpanded = expandedCompletedSeries.contains(animeId)
                                    item(key = "completed_series_folder_$animeId") {
                                        CompletedSeriesFolderCard(
                                            title = firstItem.animeTitle,
                                            thumbnail = firstItem.thumbnail,
                                            episodes = sortedEps,
                                            isExpanded = isSeriesExpanded,
                                            onToggleExpand = {
                                                expandedCompletedSeries = if (isSeriesExpanded) {
                                                    expandedCompletedSeries - animeId
                                                } else {
                                                    expandedCompletedSeries + animeId
                                                }
                                            },
                                            onPlayLatest = {
                                                val epToPlay = sortedEps.firstOrNull { isValidDownloadedEntity(it) }
                                                if (epToPlay != null) {
                                                    playingDownload = epToPlay
                                                } else {
                                                    com.example.ui.components.MaQiToaster.error("Local file not found on disk")
                                                }
                                            }
                                        )
                                    }

                                    if (isSeriesExpanded) {
                                        val uniqueSeriesEps = sortedEps.distinctBySafeKey { it.id }
                                        items(uniqueSeriesEps, key = { "completed_ep_${it.id}" }) { epItem ->
                                            val watchStatus = remember(epItem.id, epItem.seasonNumber, epItem.episodeNumber, continueWatchingList) {
                                                resolveDownloadWatchStatus(epItem, continueWatchingList)
                                            }
                                            MaQiAshDisintegrationBox(
                                                isDisintegrating = disintegratingDownloadId == epItem.id,
                                                onDisintegrated = {
                                                    DownloadManager.deleteDownload(context, epItem)
                                                    if (disintegratingDownloadId == epItem.id) {
                                                        disintegratingDownloadId = null
                                                    }
                                                    com.example.ui.components.MaQiToaster.info("Download deleted")
                                                },
                                                accentColor = themeColor,
                                                modifier = Modifier.animateItem()
                                            ) {
                                                CompletedDownloadCard(
                                                    item = epItem,
                                                    themeColor = themeColor,
                                                    isIndented = true,
                                                    watchStatus = watchStatus,
                                                    onClick = {
                                                        if (isValidDownloadedEntity(epItem)) {
                                                            playingDownload = epItem
                                                        } else {
                                                            com.example.ui.components.MaQiToaster.error("Local file not found on disk")
                                                        }
                                                    },
                                                    onDelete = { itemToDelete = epItem }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    val uniqueSingles = sortedEps.distinctBySafeKey { it.id }
                                    items(uniqueSingles, key = { "completed_single_${it.id}" }) { item ->
                                        val watchStatus = remember(item.id, item.seasonNumber, item.episodeNumber, continueWatchingList) {
                                            resolveDownloadWatchStatus(item, continueWatchingList)
                                        }
                                        MaQiAshDisintegrationBox(
                                            isDisintegrating = disintegratingDownloadId == item.id,
                                            onDisintegrated = {
                                                DownloadManager.deleteDownload(context, item)
                                                if (disintegratingDownloadId == item.id) {
                                                    disintegratingDownloadId = null
                                                }
                                                com.example.ui.components.MaQiToaster.info("Download deleted")
                                            },
                                            accentColor = themeColor,
                                            modifier = Modifier.animateItem()
                                        ) {
                                            CompletedDownloadCard(
                                                item = item,
                                                themeColor = themeColor,
                                                isIndented = false,
                                                watchStatus = watchStatus,
                                                onClick = {
                                                    if (isValidDownloadedEntity(item)) {
                                                        playingDownload = item
                                                    } else {
                                                        com.example.ui.components.MaQiToaster.error("Local file not found on disk")
                                                    }
                                                },
                                                onDelete = { itemToDelete = item }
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

        // Delete Confirmation Dialog
        if (itemToDelete != null) {
            val item = itemToDelete!!
            AlertDialog(
                onDismissRequest = { itemToDelete = null },
                containerColor = com.example.ui.theme.MaQiDesign.Surface,
                shape = com.example.ui.theme.MaQiDesign.DialogShape,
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
                    val label = if (item.episodeTitle.equals("Full Movie", ignoreCase = true)) {
                        "${item.animeTitle} (${item.quality})"
                    } else {
                        "${item.animeTitle} S${item.seasonNumber} E${item.episodeNumber} (${item.quality})"
                    }
                    Text(
                        text = "Delete $label (${formatBytesSize(item.totalBytes)}) from your device?",
                        color = Color(0xFFB4B6CA),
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
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Delete", color = PureWhite, fontWeight = FontWeight.Bold, fontFamily = MazzardFontFamily)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { itemToDelete = null }) {
                        Text("Cancel", color = Color.White, fontFamily = MazzardFontFamily)
                    }
                }
            )
        }

        // Detailed Download Error Modal with 1-Tap Retry
        if (selectedFailedDownload != null) {
            val failedItem = selectedFailedDownload!!
            val formattedErr = remember(failedItem.errorTitle, failedItem.errorMessage) {
                if (failedItem.errorTitle == "Server Unreachable" && !failedItem.errorMessage.isNullOrBlank()) {
                    com.example.ui.components.AppErrorInfo(
                        title = failedItem.errorTitle,
                        message = failedItem.errorMessage,
                        suggestion = "Tap Retry, or switch between Wi-Fi and mobile data.",
                        category = com.example.ui.components.AppErrorCategory.SERVER_BUSY,
                        badgeText = "UNREACHABLE"
                    )
                } else {
                    com.example.ui.components.AppErrorFormatter.fromRawMessage(
                        failedItem.errorMessage ?: failedItem.errorTitle,
                        "download"
                    )
                }
            }
            com.example.ui.components.MaQiErrorDialog(
                error = formattedErr,
                subtitle = "${failedItem.animeTitle} • S${failedItem.seasonNumber} E${String.format("%02d", failedItem.episodeNumber)} (${failedItem.quality})",
                onRetry = {
                    selectedFailedDownload = null
                    DownloadManager.resumeDownload(context, failedItem.id)
                },
                retryLabel = "Retry Download",
                onDismiss = { selectedFailedDownload = null }
            )
        }

        // Full-Screen Native Player for Offline Playback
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
                onSelectDownload = { nextItem ->
                    playingDownload = nextItem
                },
                onDismiss = {
                    playingDownload = null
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
    }
}

@Composable
private fun StorageTelemetryCard(
    maqiUsedBytes: Long,
    freeBytes: Long,
    totalBytes: Long,
    autoDeleteWatched: Boolean,
    themeColor: Color,
    onToggleAutoDelete: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTotal = totalBytes.coerceAtLeast(1L).toDouble()
    val systemUsedBytes = (totalBytes - freeBytes - maqiUsedBytes).coerceAtLeast(0L)
    val systemFraction = (systemUsedBytes.toDouble() / safeTotal).toFloat().coerceIn(0.05f, 0.92f)
    val maqiFraction = (maqiUsedBytes.toDouble() / safeTotal).toFloat().coerceIn(
        if (maqiUsedBytes > 0L) 0.03f else 0f,
        (1f - systemFraction).coerceAtLeast(0.03f)
    )

    val freeFormatted = remember(freeBytes) {
        String.format(Locale.US, "%.1f GB free", freeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0))
    }

    Card(
        shape = MaQiDesign.ButtonShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(0.8.dp, MaQiDesign.Border),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Used: ${formatBytesSize(maqiUsedBytes)}",
                    color = PureWhite,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )

                Text(
                    text = freeFormatted,
                    color = Color(0xFF8E8FA3),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily
                )
            }

            Spacer(modifier = Modifier.height(7.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF232536))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(systemFraction)
                        .background(Color(0xFF454866))
                )
                if (maqiFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((maqiFraction / (1f - systemFraction).coerceAtLeast(0.01f)).coerceIn(0f, 1f))
                            .background(themeColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Auto-delete watched episodes",
                    color = Color(0xFFB4B6CA),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier.weight(1f)
                )

                Switch(
                    checked = autoDeleteWatched,
                    onCheckedChange = onToggleAutoDelete,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = com.example.ui.theme.LocalOnThemeColor.current,
                        checkedTrackColor = themeColor,
                        uncheckedThumbColor = Color(0xFF9E9EA8),
                        uncheckedTrackColor = Color(0xFF262634)
                    ),
                    modifier = Modifier
                        .scale(0.74f)
                        .height(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ShowGroupCard(
    title: String,
    thumbnail: String?,
    downloads: List<DownloadProgress>,
    isExpanded: Boolean,
    onClick: () -> Unit
) {
    val downloadingCount = downloads.count { it.state == DownloadState.DOWNLOADING || it.state == DownloadState.EXTRACTING }
    val pausedCount = downloads.count { it.state == DownloadState.PAUSED }
    val subText = "${downloads.size} episodes • $downloadingCount active • $pausedCount paused"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141522)),
        border = BorderStroke(1.dp, Color(0xFF25263A))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 64.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF222232))
            ) {
                if (!thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnail,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = PureWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subText,
                    color = Color(0xFFA0A0B4),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily
                )
            }

            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = Color(0xFFB0B0C4),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun InProgressEpisodeDetailRow(
    progress: DownloadProgress,
    showFullTitle: Boolean,
    themeColor: Color,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onInspectError: () -> Unit,
    onCancel: () -> Unit
) {
    val isPaused = progress.state == DownloadState.PAUSED
    val isFailed = progress.state == DownloadState.FAILED
    val isExtracting = progress.state == DownloadState.EXTRACTING
    val animatedProgress by animateFloatAsState(
        targetValue = (progress.progressPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(250),
        label = "inProgressSmoothBar"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (showFullTitle) 0.dp else 10.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isFailed) Color(0xFF1A1218) else Color(0xFF131521)
        ),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isFailed -> Color(0xFFFF5252).copy(alpha = 0.50f)
                isPaused -> Color(0xFFFFB74D).copy(alpha = 0.40f)
                else -> Color.White.copy(alpha = 0.08f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 50.dp, height = 64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF20202E))
                ) {
                    if (!progress.thumbnail.isNullOrBlank()) {
                        AsyncImage(
                            model = progress.thumbnail,
                            contentDescription = progress.animeTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    val primaryTitle = if (showFullTitle) {
                        progress.animeTitle
                    } else {
                        "S${progress.seasonNumber} E${String.format("%02d", progress.episodeNumber)} • ${progress.episodeTitle}"
                    }
                    Text(
                        text = primaryTitle,
                        color = PureWhite,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (showFullTitle) {
                        val subEp = if (progress.episodeTitle.equals("Full Movie", ignoreCase = true)) {
                            "Movie • ${progress.quality} • ${progress.language}"
                        } else {
                            "S${progress.seasonNumber} E${String.format("%02d", progress.episodeNumber)} • ${progress.quality} • ${progress.language}"
                        }
                        Text(
                            text = subEp,
                            color = Color(0xFFA2A4B8),
                            fontSize = 12.sp,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val bytesInfo = if (progress.downloadedBytes > 0L) {
                        if (progress.totalBytes > progress.downloadedBytes) {
                            "${formatBytesSize(progress.downloadedBytes)} / ${formatBytesSize(progress.totalBytes)}"
                        } else {
                            formatBytesSize(progress.downloadedBytes)
                        }
                    } else {
                        progress.quality
                    }

                    val statusLine = when {
                        isFailed -> progress.errorTitle ?: "Download Failed"
                        isPaused -> "Paused (${progress.progressPercent}%) • $bytesInfo"
                        isExtracting -> "Preparing stream..."
                        progress.state == DownloadState.DOWNLOADING -> "${progress.progressPercent}% • $bytesInfo • ${progress.speedFormatted}"
                        else -> "Queued..."
                    }

                    Text(
                        text = statusLine,
                        color = when {
                            isFailed -> Color(0xFFFF6B6B)
                            isPaused -> Color(0xFFFFB74D)
                            else -> themeColor
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (isPaused || isFailed) onResume() else onPause()
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isFailed) Color(0xFFFF5252).copy(alpha = 0.18f) else Color(0xFF1D1F30)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isExtracting) {
                                CircularProgressIndicator(
                                    color = themeColor,
                                    strokeWidth = 2.2.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                            } else if (!isFailed) {
                                CircularProgressIndicator(
                                    progress = { animatedProgress },
                                    color = if (isPaused) Color(0xFFFFB74D) else themeColor,
                                    trackColor = Color.White.copy(alpha = 0.12f),
                                    strokeWidth = 2.4.dp,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            Icon(
                                imageVector = when {
                                    isFailed -> Icons.Filled.Refresh
                                    isPaused -> Icons.Filled.PlayArrow
                                    else -> Icons.Filled.Pause
                                },
                                contentDescription = when {
                                    isFailed -> "Retry"
                                    isPaused -> "Resume"
                                    else -> "Pause"
                                },
                                tint = when {
                                    isFailed -> Color(0xFFFF6B6B)
                                    isPaused -> Color(0xFFFFB74D)
                                    else -> PureWhite
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onCancel
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(Color(0xFF1D1E2B), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cancel Download",
                                tint = Color(0xFFFF5252),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            if (isFailed) {
                Spacer(modifier = Modifier.height(10.dp))
                val friendlyMessage = remember(progress.errorTitle, progress.errorMessage) {
                    if (progress.errorTitle == "Server Unreachable" && !progress.errorMessage.isNullOrBlank()) {
                        progress.errorMessage
                    } else {
                        com.example.ui.components.AppErrorFormatter.sanitizeMessage(progress.errorMessage, "download")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFF5252).copy(alpha = 0.11f))
                        .border(0.8.dp, Color(0xFFFF5252).copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                        .clickable { onInspectError() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = "Download error",
                        tint = Color(0xFFFF6B6B),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = friendlyMessage,
                        color = Color(0xFFFFC2C2),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        fontFamily = MazzardFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        onClick = onResume,
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFFF5252)
                    ) {
                        Text(
                            text = "Retry",
                            color = PureWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            } else {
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

@Composable
private fun CompletedSeriesFolderCard(
    title: String,
    thumbnail: String?,
    episodes: List<DownloadedEpisodeEntity>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayLatest: () -> Unit
) {
    val totalFolderBytes = remember(episodes) { episodes.sumOf { it.totalBytes.coerceAtLeast(0L) } }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleExpand() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141622)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(74.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF222230))
                    .clickable { onPlayLatest() }
            ) {
                if (!thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnail,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = PureWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "${episodes.size} episodes • ${formatBytesSize(totalFolderBytes)}",
                    color = Color(0xFF9E9FB2),
                    fontSize = 12.sp,
                    fontFamily = MazzardFontFamily
                )
            }

            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = PureWhite,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CompletedDownloadCard(
    item: DownloadedEpisodeEntity,
    themeColor: Color,
    isIndented: Boolean = false,
    watchStatus: DownloadWatchStatus? = null,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val actualSizeBytes = remember(item.totalBytes, item.localM3u8Path) {
        if (item.totalBytes > 0L) item.totalBytes else File(item.localM3u8Path).length().coerceAtLeast(0L)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isIndented) 10.dp else 0.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF13141E)),
        border = BorderStroke(1.dp, Color(0xFF222334))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(62.dp)
                    .height(82.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF222230))
            ) {
                if (!item.thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnail,
                        contentDescription = item.animeTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))
                        )
                )

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play Offline",
                        tint = PureWhite,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (watchStatus != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(watchStatus.progressRatio)
                                .height(3.5.dp)
                                .background(if (watchStatus.isWatched) Color(0xFF4ADE80) else themeColor)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(13.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.animeTitle,
                    color = PureWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(3.dp))

                val epSubText = if (item.episodeTitle.equals("Full Movie", ignoreCase = true)) {
                    "Movie"
                } else {
                    "S${item.seasonNumber} E${String.format("%02d", item.episodeNumber)} • ${item.episodeTitle}"
                }
                Text(
                    text = epSubText,
                    color = Color(0xFFB4B6CA),
                    fontSize = 12.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "${item.quality} • ${item.language} • ${formatBytesSize(actualSizeBytes)}",
                    color = Color(0xFF88899E),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = MazzardFontFamily
                )

                if (watchStatus != null) {
                    Spacer(modifier = Modifier.height(5.dp))
                    val badgeColor = if (watchStatus.isWatched) Color(0xFF4ADE80) else themeColor
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = badgeColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, badgeColor.copy(alpha = 0.42f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                        ) {
                            if (watchStatus.isWatched) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Text(
                                text = watchStatus.statusLabel,
                                color = badgeColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(36.dp)
                    .background(Color(0xFF1D1E2C), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete",
                    tint = Color(0xFFFF5252),
                    modifier = Modifier.size(18.dp)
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

        val isM3u8 = download.localM3u8Path.endsWith(".m3u8", ignoreCase = true)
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
                    type = if (isM3u8) "hls" else "mp4",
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
                onBackClick = onDismiss,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
