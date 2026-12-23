package com.example.data.downloader

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.local.AnimeDatabase
import com.example.data.local.DownloadedEpisodeEntity
import com.example.ui.components.AppErrorFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections

enum class DownloadState {
    QUEUED,
    EXTRACTING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class DownloadProgress(
    val id: String,
    val animeId: Int,
    val animeTitle: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val thumbnail: String?,
    val quality: String = "720p",
    val language: String = "Default",
    val progressPercent: Int = 0,
    val speedFormatted: String = "0.0 MB/s",
    val completedSegments: Int = 0,
    val totalSegments: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val state: DownloadState = DownloadState.QUEUED,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val pageUrl: String = "",
    val directStreamUrl: String = "",
    val headersJson: String = "",
    val subtitlesJson: String = ""
)

/**
 * DownloadManager: coordinates offline anime, movie, and TV episode downloads, pause/resume lifecycles,
 * debounced network-loss auto-pause/auto-resume, persistent queue recovery across app kills,
 * and UI state observation.
 */
object DownloadManager {

    private const val TAG = "DownloadDebug"
    private const val QUEUE_FILE_NAME = "active_queue.json"
    private const val NETWORK_LOST_DEBOUNCE_MS = 4000L

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeDownloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, DownloadProgress>> = _activeDownloads.asStateFlow()

    private val autoPausedByNetworkIds = Collections.synchronizedSet(mutableSetOf<String>())
    private var networkLossDebounceJob: Job? = null

    @Volatile
    private var isNetworkMonitoringInitialized = false

    @Volatile
    private var isQueueRestored = false

    fun generateDownloadId(animeId: Int, seasonNumber: Int, episodeNumber: Int, quality: String = "default"): String {
        return "${animeId}_s${seasonNumber}_e${episodeNumber}_${quality}"
    }

    /**
     * Restores persisted in-progress/paused/failed downloads from disk on app launch
     * so closing/reopening the app never loses partial progress.
     */
    fun restorePersistedDownloads(context: Context) {
        val appCtx = context.applicationContext
        initNetworkMonitor(appCtx)
        if (isQueueRestored) return
        isQueueRestored = true

        managerScope.launch {
            try {
                val queueFile = File(appCtx.filesDir, "downloads/$QUEUE_FILE_NAME")
                if (!queueFile.exists() || queueFile.length() == 0L) return@launch

                val arr = JSONArray(queueFile.readText())
                val restored = mutableMapOf<String, DownloadProgress>()
                val currentMap = _activeDownloads.value

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    if (id.isBlank() || currentMap.containsKey(id)) continue

                    val savedStateName = obj.optString("state", DownloadState.PAUSED.name)
                    val parsedState = try {
                        DownloadState.valueOf(savedStateName)
                    } catch (_: Exception) {
                        DownloadState.PAUSED
                    }
                    if (parsedState == DownloadState.COMPLETED || parsedState == DownloadState.CANCELLED) continue

                    // If process died while downloading, show as PAUSED (resumable from exact segment/byte)
                    val restoredState = if (
                        parsedState == DownloadState.DOWNLOADING ||
                        parsedState == DownloadState.EXTRACTING ||
                        parsedState == DownloadState.QUEUED
                    ) {
                        DownloadState.PAUSED
                    } else {
                        parsedState
                    }

                    restored[id] = DownloadProgress(
                        id = id,
                        animeId = obj.optInt("animeId", 0),
                        animeTitle = obj.optString("animeTitle", "Anime"),
                        seasonNumber = obj.optInt("seasonNumber", 1),
                        episodeNumber = obj.optInt("episodeNumber", 1),
                        episodeTitle = obj.optString("episodeTitle", "Episode 1"),
                        thumbnail = obj.optString("thumbnail", "").takeIf { it.isNotBlank() },
                        quality = obj.optString("quality", "720p"),
                        language = obj.optString("language", "Default"),
                        progressPercent = obj.optInt("progressPercent", 0),
                        speedFormatted = if (restoredState == DownloadState.PAUSED) "Paused" else "",
                        completedSegments = obj.optInt("completedSegments", 0),
                        totalSegments = obj.optInt("totalSegments", 0),
                        downloadedBytes = obj.optLong("downloadedBytes", 0L),
                        totalBytes = obj.optLong("totalBytes", 0L),
                        state = restoredState,
                        errorTitle = obj.optString("errorTitle", "").takeIf { it.isNotBlank() },
                        errorMessage = obj.optString("errorMessage", "").takeIf { it.isNotBlank() },
                        pageUrl = obj.optString("pageUrl", ""),
                        directStreamUrl = obj.optString("directStreamUrl", ""),
                        headersJson = obj.optString("headersJson", ""),
                        subtitlesJson = obj.optString("subtitlesJson", "")
                    )
                }

                if (restored.isNotEmpty()) {
                    _activeDownloads.value = restored + _activeDownloads.value
                    Log.d(TAG, "Restored ${restored.size} persisted download(s) from disk queue")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to restore persisted downloads queue: ${e.message}")
            }
        }
    }

    internal fun persistQueue(context: Context) {
        val appCtx = context.applicationContext
        val snapshot = _activeDownloads.value.values.filter {
            it.state == DownloadState.QUEUED ||
                it.state == DownloadState.EXTRACTING ||
                it.state == DownloadState.DOWNLOADING ||
                it.state == DownloadState.PAUSED ||
                it.state == DownloadState.FAILED
        }
        managerScope.launch {
            try {
                val downloadsDir = File(appCtx.filesDir, "downloads").apply { mkdirs() }
                val queueFile = File(downloadsDir, QUEUE_FILE_NAME)
                val arr = JSONArray()
                for (item in snapshot) {
                    arr.put(
                        JSONObject().apply {
                            put("id", item.id)
                            put("animeId", item.animeId)
                            put("animeTitle", item.animeTitle)
                            put("seasonNumber", item.seasonNumber)
                            put("episodeNumber", item.episodeNumber)
                            put("episodeTitle", item.episodeTitle)
                            put("thumbnail", item.thumbnail.orEmpty())
                            put("quality", item.quality)
                            put("language", item.language)
                            put("progressPercent", item.progressPercent)
                            put("completedSegments", item.completedSegments)
                            put("totalSegments", item.totalSegments)
                            put("downloadedBytes", item.downloadedBytes)
                            put("totalBytes", item.totalBytes)
                            put("state", item.state.name)
                            put("errorTitle", item.errorTitle.orEmpty())
                            put("errorMessage", item.errorMessage.orEmpty())
                            put("pageUrl", item.pageUrl)
                            put("directStreamUrl", item.directStreamUrl)
                            put("headersJson", item.headersJson)
                            put("subtitlesJson", item.subtitlesJson)
                        }
                    )
                }
                val tmp = File(downloadsDir, "$QUEUE_FILE_NAME.tmp")
                tmp.writeText(arr.toString())
                if (!tmp.renameTo(queueFile)) {
                    tmp.copyTo(queueFile, overwrite = true)
                    tmp.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist download queue: ${e.message}")
            }
        }
    }

    /**
     * Monitors the default system internet route with debounce:
     * - Ignores brief Wi-Fi/5G handovers or secondary interface drops so downloads don't randomly pause.
     * - Auto-pauses only if internet stays genuinely offline for 4+ seconds.
     * - Automatically resumes network-paused downloads the moment internet comes back!
     */
    fun initNetworkMonitor(context: Context) {
        if (isNetworkMonitoringInitialized) return
        isNetworkMonitoringInitialized = true

        val appCtx = context.applicationContext
        try {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) {
                    networkLossDebounceJob?.cancel()
                    networkLossDebounceJob = managerScope.launch {
                        delay(NETWORK_LOST_DEBOUNCE_MS)
                        val activeNet = cm.activeNetwork
                        val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
                        val stillHasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                        if (stillHasInternet) {
                            Log.d(TAG, "Transient network switch detected; active internet still present — keeping downloads running")
                            return@launch
                        }

                        Log.d(TAG, "Default network lost for >4s: auto-pausing active downloads for auto-resume")
                        _activeDownloads.value.values.forEach { item ->
                            if (item.state == DownloadState.DOWNLOADING || item.state == DownloadState.EXTRACTING) {
                                autoPausedByNetworkIds.add(item.id)
                                pauseDownload(appCtx, item.id, isSystemAutoPause = true)
                            }
                        }
                    }
                }

                override fun onAvailable(network: Network) {
                    networkLossDebounceJob?.cancel()
                    val toResume = synchronized(autoPausedByNetworkIds) {
                        val copy = autoPausedByNetworkIds.toList()
                        autoPausedByNetworkIds.clear()
                        copy
                    }
                    if (toResume.isNotEmpty()) {
                        Log.d(TAG, "Network restored: auto-resuming ${toResume.size} download(s)")
                        managerScope.launch {
                            delay(1200L) // Brief settle delay for DNS/TLS
                            toResume.forEach { id ->
                                val item = _activeDownloads.value[id]
                                if (item != null && (item.state == DownloadState.PAUSED || item.state == DownloadState.FAILED)) {
                                    resumeDownload(appCtx, id)
                                }
                            }
                        }
                    }
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register default network monitor: ${e.message}")
        }
    }

    /**
     * Starts or queues a download for a specific episode or movie and quality.
     */
    fun startDownload(
        context: Context,
        animeId: Int,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String,
        thumbnail: String?,
        pageUrl: String,
        quality: String = "720p",
        language: String = "Default",
        directStreamUrl: String = "",
        headersJson: String = "",
        subtitlesJson: String = ""
    ) {
        val appCtx = context.applicationContext
        initNetworkMonitor(appCtx)
        val downloadId = generateDownloadId(animeId, seasonNumber, episodeNumber, quality)
        autoPausedByNetworkIds.remove(downloadId)
        Log.d(TAG, "startDownload() called for $downloadId ($animeTitle S${seasonNumber}E${episodeNumber} $quality)")

        val existing = _activeDownloads.value[downloadId]
        val item = DownloadProgress(
            id = downloadId,
            animeId = animeId,
            animeTitle = animeTitle,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeTitle = episodeTitle,
            thumbnail = thumbnail,
            quality = quality,
            language = language,
            progressPercent = existing?.progressPercent ?: 0,
            completedSegments = existing?.completedSegments ?: 0,
            totalSegments = existing?.totalSegments ?: 0,
            downloadedBytes = existing?.downloadedBytes ?: 0L,
            totalBytes = existing?.totalBytes ?: 0L,
            state = DownloadState.QUEUED,
            errorTitle = null,
            errorMessage = null,
            pageUrl = pageUrl,
            directStreamUrl = directStreamUrl,
            headersJson = headersJson,
            subtitlesJson = subtitlesJson
        )

        _activeDownloads.value = _activeDownloads.value + (downloadId to item)
        persistQueue(appCtx)

        val intent = Intent(appCtx, DownloadService::class.java).apply {
            action = DownloadService.ACTION_START_DOWNLOAD
            putExtra(DownloadService.EXTRA_DOWNLOAD_ID, downloadId)
            putExtra(DownloadService.EXTRA_ANIME_ID, animeId)
            putExtra(DownloadService.EXTRA_ANIME_TITLE, animeTitle)
            putExtra(DownloadService.EXTRA_SEASON_NUMBER, seasonNumber)
            putExtra(DownloadService.EXTRA_EPISODE_NUMBER, episodeNumber)
            putExtra(DownloadService.EXTRA_EPISODE_TITLE, episodeTitle)
            putExtra(DownloadService.EXTRA_THUMBNAIL, thumbnail)
            putExtra(DownloadService.EXTRA_PAGE_URL, pageUrl)
            putExtra(DownloadService.EXTRA_QUALITY, quality)
            putExtra(DownloadService.EXTRA_LANGUAGE, language)
            putExtra(DownloadService.EXTRA_DIRECT_STREAM_URL, directStreamUrl)
            putExtra(DownloadService.EXTRA_HEADERS_JSON, headersJson)
            putExtra(DownloadService.EXTRA_SUBTITLES_JSON, subtitlesJson)
        }

        try {
            ContextCompat.startForegroundService(appCtx, intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start DownloadService: ${e.message}")
            val formatted = AppErrorFormatter.fromThrowable(e, "download")
            updateProgress(downloadId) {
                it.copy(
                    state = DownloadState.FAILED,
                    errorTitle = formatted.title,
                    errorMessage = formatted.message
                )
            }
            persistQueue(appCtx)
        }
    }

    /**
     * Pauses an active download.
     */
    fun pauseDownload(context: Context, downloadId: String, isSystemAutoPause: Boolean = false) {
        val appCtx = context.applicationContext
        if (!isSystemAutoPause) {
            autoPausedByNetworkIds.remove(downloadId)
        }
        Log.d(TAG, "pauseDownload() called for $downloadId (auto=$isSystemAutoPause)")
        val intent = Intent(appCtx, DownloadService::class.java).apply {
            action = DownloadService.ACTION_PAUSE_DOWNLOAD
            putExtra(DownloadService.EXTRA_DOWNLOAD_ID, downloadId)
        }
        try {
            appCtx.startService(intent)
        } catch (_: Exception) {}

        updateProgress(downloadId) {
            it.copy(
                state = DownloadState.PAUSED,
                speedFormatted = if (isSystemAutoPause) "Waiting for network..." else "Paused"
            )
        }
        persistQueue(appCtx)

        managerScope.launch {
            try {
                AnimeDatabase.getDatabase(appCtx).animeDao().updateDownloadState(downloadId, "PAUSED")
            } catch (_: Exception) {}
        }
    }

    /**
     * Resumes a paused or failed download from its saved segment/byte checkpoint.
     */
    fun resumeDownload(context: Context, downloadId: String) {
        val appCtx = context.applicationContext
        initNetworkMonitor(appCtx)
        autoPausedByNetworkIds.remove(downloadId)
        Log.d(TAG, "resumeDownload() called for $downloadId")
        val item = _activeDownloads.value[downloadId]
        if (item == null) {
            managerScope.launch {
                val dbItem = AnimeDatabase.getDatabase(appCtx).animeDao().getDownloadById(downloadId)
                if (dbItem != null) {
                    startDownload(
                        context = appCtx,
                        animeId = dbItem.animeId,
                        animeTitle = dbItem.animeTitle,
                        seasonNumber = dbItem.seasonNumber,
                        episodeNumber = dbItem.episodeNumber,
                        episodeTitle = dbItem.episodeTitle,
                        thumbnail = dbItem.thumbnail,
                        pageUrl = "",
                        quality = dbItem.quality,
                        language = dbItem.language
                    )
                }
            }
            return
        }

        val intent = Intent(appCtx, DownloadService::class.java).apply {
            action = DownloadService.ACTION_RESUME_DOWNLOAD
            putExtra(DownloadService.EXTRA_DOWNLOAD_ID, downloadId)
            putExtra(DownloadService.EXTRA_ANIME_ID, item.animeId)
            putExtra(DownloadService.EXTRA_ANIME_TITLE, item.animeTitle)
            putExtra(DownloadService.EXTRA_SEASON_NUMBER, item.seasonNumber)
            putExtra(DownloadService.EXTRA_EPISODE_NUMBER, item.episodeNumber)
            putExtra(DownloadService.EXTRA_EPISODE_TITLE, item.episodeTitle)
            putExtra(DownloadService.EXTRA_THUMBNAIL, item.thumbnail)
            putExtra(DownloadService.EXTRA_PAGE_URL, item.pageUrl)
            putExtra(DownloadService.EXTRA_QUALITY, item.quality)
            putExtra(DownloadService.EXTRA_LANGUAGE, item.language)
            putExtra(DownloadService.EXTRA_DIRECT_STREAM_URL, item.directStreamUrl)
            putExtra(DownloadService.EXTRA_HEADERS_JSON, item.headersJson)
            putExtra(DownloadService.EXTRA_SUBTITLES_JSON, item.subtitlesJson)
        }

        updateProgress(downloadId) {
            it.copy(
                state = DownloadState.QUEUED,
                errorTitle = null,
                errorMessage = null,
                speedFormatted = "Resuming..."
            )
        }
        persistQueue(appCtx)

        try {
            ContextCompat.startForegroundService(appCtx, intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start resume service: ${e.message}")
            val formatted = AppErrorFormatter.fromThrowable(e, "download")
            updateProgress(downloadId) {
                it.copy(
                    state = DownloadState.FAILED,
                    errorTitle = formatted.title,
                    errorMessage = formatted.message
                )
            }
            persistQueue(appCtx)
        }
    }

    /**
     * Cancels an ongoing/paused/failed download and cleans up all partial files.
     */
    fun cancelDownload(context: Context, downloadId: String, notifyService: Boolean = true) {
        val appCtx = context.applicationContext
        autoPausedByNetworkIds.remove(downloadId)
        Log.d(TAG, "cancelDownload() called for $downloadId")
        if (notifyService) {
            val intent = Intent(appCtx, DownloadService::class.java).apply {
                action = DownloadService.ACTION_CANCEL_DOWNLOAD
                putExtra(DownloadService.EXTRA_DOWNLOAD_ID, downloadId)
            }
            try {
                appCtx.startService(intent)
            } catch (_: Exception) {}
        }

        val item = _activeDownloads.value[downloadId]
        updateProgress(downloadId) {
            it.copy(state = DownloadState.CANCELLED)
        }

        managerScope.launch {
            if (item != null) {
                val safeTitle = item.animeTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
                val dirName = "${safeTitle}_s${item.seasonNumber}e${item.episodeNumber}_${item.quality}"
                val dir = File(appCtx.filesDir, "downloads/$dirName")
                if (dir.exists()) {
                    dir.deleteRecursively()
                    Log.d(TAG, "Deleted partial directory on cancel: ${dir.absolutePath}")
                }
            }
            try {
                AnimeDatabase.getDatabase(appCtx).animeDao().deleteDownloadById(downloadId)
            } catch (_: Exception) {}
            removeActiveDownload(downloadId)
            persistQueue(appCtx)
        }
    }

    /**
     * Deletes a completed downloaded episode from disk and database.
     */
    fun deleteDownload(
        context: Context,
        download: DownloadedEpisodeEntity,
        scope: CoroutineScope = managerScope
    ) {
        val appCtx = context.applicationContext
        Log.d(TAG, "deleteDownload() called for ${download.id}")
        scope.launch {
            try {
                val dir = File(download.localDirPath)
                if (dir.exists()) {
                    dir.deleteRecursively()
                    Log.d(TAG, "Deleted downloaded files at ${dir.absolutePath}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error deleting local directory: ${e.message}")
            }

            try {
                val db = AnimeDatabase.getDatabase(appCtx)
                db.animeDao().deleteDownloadById(download.id)
            } catch (_: Exception) {}

            removeActiveDownload(download.id)
            persistQueue(appCtx)
        }
    }

    /**
     * Deletes a completed downloaded episode by its unique ID.
     */
    fun deleteDownload(
        context: Context,
        downloadId: String,
        scope: CoroutineScope = managerScope
    ) {
        val appCtx = context.applicationContext
        scope.launch {
            try {
                val db = AnimeDatabase.getDatabase(appCtx)
                val item = db.animeDao().getDownloadById(downloadId)
                if (item != null) {
                    deleteDownload(appCtx, item, this)
                } else {
                    db.animeDao().deleteDownloadById(downloadId)
                    removeActiveDownload(downloadId)
                    persistQueue(appCtx)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in deleteDownload by id: ${e.message}")
            }
        }
    }

    internal fun updateProgress(downloadId: String, transform: (DownloadProgress) -> DownloadProgress) {
        val current = _activeDownloads.value[downloadId] ?: return
        val updated = transform(current)
        if (current.state != updated.state) {
            Log.d(TAG, "Download [$downloadId] state changed: ${current.state} -> ${updated.state}")
        }
        _activeDownloads.value = _activeDownloads.value + (downloadId to updated)
    }

    internal fun removeActiveDownload(downloadId: String) {
        _activeDownloads.value = _activeDownloads.value - downloadId
    }
}
