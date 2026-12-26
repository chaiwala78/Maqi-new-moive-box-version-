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
import java.util.Locale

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
    private const val DOWNLOAD_PREFS_NAME = "maqi_download_prefs"
    private const val KEY_PARALLEL_UNLOCK_UNTIL = "parallel_unlock_until_ms"
    private const val KEY_PARALLEL_ENABLED = "parallel_enabled"
    const val PARALLEL_UNLOCK_DURATION_MS = 24L * 60L * 60L * 1000L
    const val MAX_PARALLEL_LIMIT = 3

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeDownloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, DownloadProgress>> = _activeDownloads.asStateFlow()

    private val autoPausedByNetworkIds = Collections.synchronizedSet(mutableSetOf<String>())
    private val pendingQueueIds = Collections.synchronizedList(mutableListOf<String>())
    private var networkLossDebounceJob: Job? = null

    data class BatchDownloadRequest(
        val animeId: Int,
        val animeTitle: String,
        val seasonNumber: Int,
        val episodeNumber: Int,
        val episodeTitle: String,
        val thumbnail: String?,
        val pageUrl: String,
        val quality: String = "720p",
        val language: String = "Default",
        val directStreamUrl: String = "",
        val headersJson: String = "",
        val subtitlesJson: String = ""
    )

    @Volatile
    private var isNetworkMonitoringInitialized = false

    @Volatile
    private var isQueueRestored = false

    @Volatile
    private var isParallelPrefsInitialized = false

    private val _queueRestored = MutableStateFlow(false)
    val queueRestored: StateFlow<Boolean> = _queueRestored.asStateFlow()

    private val _parallelUnlockUntilMs = MutableStateFlow(0L)
    val parallelUnlockUntilMs: StateFlow<Long> = _parallelUnlockUntilMs.asStateFlow()

    private val _parallelEnabled = MutableStateFlow(false)
    val parallelEnabled: StateFlow<Boolean> = _parallelEnabled.asStateFlow()

    fun initParallelPrefs(context: Context) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        if (isParallelPrefsInitialized) {
            if (_parallelEnabled.value && now >= _parallelUnlockUntilMs.value) {
                _parallelUnlockUntilMs.value = 0L
                _parallelEnabled.value = false
                appCtx.getSharedPreferences(DOWNLOAD_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_PARALLEL_UNLOCK_UNTIL, 0L)
                    .putBoolean(KEY_PARALLEL_ENABLED, false)
                    .apply()
            }
            return
        }
        synchronized(this) {
            if (isParallelPrefsInitialized) return
            val prefs = appCtx.getSharedPreferences(DOWNLOAD_PREFS_NAME, Context.MODE_PRIVATE)
            val unlockUntil = prefs.getLong(KEY_PARALLEL_UNLOCK_UNTIL, 0L)
            val enabled = prefs.getBoolean(KEY_PARALLEL_ENABLED, false)
            val isStillValid = now < unlockUntil
            _parallelUnlockUntilMs.value = if (isStillValid) unlockUntil else 0L
            _parallelEnabled.value = isStillValid && enabled
            if (!isStillValid && (unlockUntil > 0L || enabled)) {
                prefs.edit()
                    .putLong(KEY_PARALLEL_UNLOCK_UNTIL, 0L)
                    .putBoolean(KEY_PARALLEL_ENABLED, false)
                    .apply()
            }
            isParallelPrefsInitialized = true
        }
    }

    fun isParallelUnlocked(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        initParallelPrefs(context)
        return nowMs < _parallelUnlockUntilMs.value
    }

    fun getMaxConcurrentDownloads(context: Context): Int {
        initParallelPrefs(context)
        return if (System.currentTimeMillis() < _parallelUnlockUntilMs.value && _parallelEnabled.value) {
            MAX_PARALLEL_LIMIT
        } else {
            1
        }
    }

    fun remainingParallelUnlockHours(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        initParallelPrefs(context)
        val remainingMs = (_parallelUnlockUntilMs.value - nowMs).coerceAtLeast(0L)
        if (remainingMs <= 0L) return 0
        return ((remainingMs + 3_599_999L) / 3_600_000L).toInt().coerceAtLeast(1)
    }

    fun grantParallelUnlock(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val appCtx = context.applicationContext
        val unlockUntil = nowMs + PARALLEL_UNLOCK_DURATION_MS
        synchronized(this) {
            isParallelPrefsInitialized = true
            _parallelUnlockUntilMs.value = unlockUntil
            _parallelEnabled.value = true
            appCtx.getSharedPreferences(DOWNLOAD_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_PARALLEL_UNLOCK_UNTIL, unlockUntil)
                .putBoolean(KEY_PARALLEL_ENABLED, true)
                .apply()
        }
        Log.d(TAG, "3x parallel downloads unlocked until $unlockUntil (24h)")
        if (peekQueuedCount() > 0) {
            triggerQueueDispatch(appCtx)
        }
    }

    fun setParallelEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        initParallelPrefs(context)
        val canEnable = enabled && System.currentTimeMillis() < _parallelUnlockUntilMs.value
        _parallelEnabled.value = canEnable
        appCtx.getSharedPreferences(DOWNLOAD_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PARALLEL_ENABLED, canEnable)
            .apply()
        Log.d(TAG, "3x parallel downloads toggled: enabled=$canEnable")
        if (canEnable && peekQueuedCount() > 0) {
            triggerQueueDispatch(appCtx)
        }
    }

    fun generateDownloadId(
        animeId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        quality: String = "default",
        language: String = "default"
    ): String {
        val safeLang = language.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "default" }
        val base = "${animeId}_s${seasonNumber}_e${episodeNumber}_${quality}"
        return if (safeLang == "default") base else "${base}_${safeLang}"
    }

    /**
     * Generates a collision-free local download directory name matching generateDownloadId()'s
     * uniqueness (includes animeId and normalized language).
     */
    fun buildDownloadDirName(
        animeId: Int,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        quality: String,
        language: String = "Default"
    ): String {
        val safeTitle = animeTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
        val normalizedQuality = quality.trim().ifBlank { "720p" }
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val safeLang = language.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "default" }
        val idPrefix = if (animeId > 0) "${animeId}_" else ""
        val base = "${idPrefix}${safeTitle}_s${seasonNumber}e${episodeNumber}_${normalizedQuality}"
        return if (safeLang == "default") base else "${base}_${safeLang}"
    }

    /**
     * Restores persisted in-progress/paused/failed downloads from disk on app launch
     * so closing/reopening the app never loses partial progress.
     */
    fun restorePersistedDownloads(context: Context) {
        val appCtx = context.applicationContext
        initParallelPrefs(appCtx)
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
            } finally {
                _queueRestored.value = true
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
        val appCtx = context.applicationContext
        initParallelPrefs(appCtx)
        if (isNetworkMonitoringInitialized) return
        isNetworkMonitoringInitialized = true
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
                        Log.d(TAG, "Network restored (Wi-Fi/Mobile): auto-resuming ${toResume.size} download(s)")
                        managerScope.launch {
                            delay(800L) // Brief settle delay for DNS/TLS
                            toResume.forEach { id ->
                                val item = _activeDownloads.value[id]
                                if (item != null && (item.state == DownloadState.PAUSED || item.state == DownloadState.FAILED)) {
                                    enqueueExistingForQueue(appCtx, id)
                                }
                            }
                            triggerQueueDispatch(appCtx)
                        }
                    } else if (peekQueuedCount() > 0) {
                        managerScope.launch {
                            delay(600L)
                            triggerQueueDispatch(appCtx)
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
        val downloadId = generateDownloadId(animeId, seasonNumber, episodeNumber, quality, language)
        autoPausedByNetworkIds.remove(downloadId)
        Log.d(TAG, "startDownload() called for $downloadId ($animeTitle S${seasonNumber}E${episodeNumber} $quality $language)")

        val existing = _activeDownloads.value[downloadId]
        val isSameSource = existing != null &&
            (directStreamUrl.isBlank() || existing.directStreamUrl == directStreamUrl)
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
            progressPercent = if (isSameSource) existing?.progressPercent ?: 0 else 0,
            completedSegments = if (isSameSource) existing?.completedSegments ?: 0 else 0,
            totalSegments = if (isSameSource) existing?.totalSegments ?: 0 else 0,
            downloadedBytes = if (isSameSource) existing?.downloadedBytes ?: 0L else 0L,
            totalBytes = if (isSameSource) existing?.totalBytes ?: 0L else 0L,
            state = DownloadState.QUEUED,
            errorTitle = null,
            errorMessage = null,
            pageUrl = pageUrl,
            directStreamUrl = directStreamUrl,
            headersJson = headersJson,
            subtitlesJson = subtitlesJson
        )

        _activeDownloads.value = _activeDownloads.value + (downloadId to item)
        synchronized(pendingQueueIds) {
            if (!pendingQueueIds.contains(downloadId)) {
                pendingQueueIds.add(downloadId)
            }
        }
        persistQueue(appCtx)
        triggerQueueDispatch(appCtx)
    }

    /**
     * Enqueues multiple episodes at once in exact order so they download sequentially
     * one-by-one with zero unnecessary delay and a single foreground service dispatch.
     */
    fun enqueueBatchDownloads(context: Context, requests: List<BatchDownloadRequest>): Int {
        if (requests.isEmpty()) return 0
        val appCtx = context.applicationContext
        initNetworkMonitor(appCtx)

        val currentMap = _activeDownloads.value.toMutableMap()
        var addedCount = 0

        for (req in requests) {
            val downloadId = generateDownloadId(
                animeId = req.animeId,
                seasonNumber = req.seasonNumber,
                episodeNumber = req.episodeNumber,
                quality = req.quality,
                language = req.language
            )
            val existing = currentMap[downloadId]
            if (existing != null && (
                    existing.state == DownloadState.DOWNLOADING ||
                        existing.state == DownloadState.EXTRACTING ||
                        existing.state == DownloadState.QUEUED ||
                        existing.state == DownloadState.COMPLETED
                    )
            ) {
                continue
            }

            autoPausedByNetworkIds.remove(downloadId)
            val isSameSource = existing != null &&
                (req.directStreamUrl.isBlank() || existing.directStreamUrl == req.directStreamUrl)
            currentMap[downloadId] = DownloadProgress(
                id = downloadId,
                animeId = req.animeId,
                animeTitle = req.animeTitle,
                seasonNumber = req.seasonNumber,
                episodeNumber = req.episodeNumber,
                episodeTitle = req.episodeTitle,
                thumbnail = req.thumbnail,
                quality = req.quality,
                language = req.language,
                progressPercent = if (isSameSource) existing?.progressPercent ?: 0 else 0,
                speedFormatted = "Queued",
                completedSegments = if (isSameSource) existing?.completedSegments ?: 0 else 0,
                totalSegments = if (isSameSource) existing?.totalSegments ?: 0 else 0,
                downloadedBytes = if (isSameSource) existing?.downloadedBytes ?: 0L else 0L,
                totalBytes = if (isSameSource) existing?.totalBytes ?: 0L else 0L,
                state = DownloadState.QUEUED,
                errorTitle = null,
                errorMessage = null,
                pageUrl = req.pageUrl,
                directStreamUrl = req.directStreamUrl,
                headersJson = req.headersJson,
                subtitlesJson = req.subtitlesJson
            )
            synchronized(pendingQueueIds) {
                pendingQueueIds.remove(downloadId)
                pendingQueueIds.add(downloadId)
            }
            addedCount++
        }

        if (addedCount > 0) {
            _activeDownloads.value = currentMap
            persistQueue(appCtx)
            triggerQueueDispatch(appCtx)
            Log.d(TAG, "enqueueBatchDownloads() queued $addedCount episode(s) in order")
        }
        return addedCount
    }

    private fun enqueueExistingForQueue(appCtx: Context, downloadId: String) {
        updateProgress(downloadId) {
            it.copy(
                state = DownloadState.QUEUED,
                errorTitle = null,
                errorMessage = null,
                speedFormatted = "Queued"
            )
        }
        synchronized(pendingQueueIds) {
            if (!pendingQueueIds.contains(downloadId)) {
                pendingQueueIds.add(downloadId)
            }
        }
        persistQueue(appCtx)
    }

    internal fun popNextQueuedItem(): DownloadProgress? {
        synchronized(pendingQueueIds) {
            while (pendingQueueIds.isNotEmpty()) {
                val nextId = pendingQueueIds.removeAt(0)
                val item = _activeDownloads.value[nextId]
                if (item != null && item.state == DownloadState.QUEUED) {
                    return item
                }
            }
            // Fallback: pick any QUEUED item in map insertion order
            return _activeDownloads.value.values.firstOrNull { it.state == DownloadState.QUEUED }
        }
    }

    internal fun removeFromPendingQueue(downloadId: String) {
        synchronized(pendingQueueIds) {
            pendingQueueIds.remove(downloadId)
        }
    }

    internal fun peekQueuedCount(): Int {
        return _activeDownloads.value.values.count { it.state == DownloadState.QUEUED }
    }

    internal fun triggerQueueDispatch(context: Context) {
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, DownloadService::class.java).apply {
            action = DownloadService.ACTION_PROCESS_QUEUE
        }
        try {
            ContextCompat.startForegroundService(appCtx, intent)
        } catch (e: Exception) {
            val isBgRestriction = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                e is android.app.ForegroundServiceStartNotAllowedException
            if (isBgRestriction) {
                Log.w(TAG, "Background FGS dispatch blocked by OS; keeping queued items ready")
            } else {
                Log.e(TAG, "Failed to dispatch DownloadService queue: ${e.message}")
            }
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

        removeFromPendingQueue(downloadId)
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

        val shouldRefreshUrl = item.state == DownloadState.FAILED
        updateProgress(downloadId) {
            it.copy(
                state = DownloadState.QUEUED,
                errorTitle = null,
                errorMessage = null,
                speedFormatted = if (shouldRefreshUrl) "Refreshing link..." else "Queued",
                directStreamUrl = if (shouldRefreshUrl) "" else it.directStreamUrl,
                headersJson = if (shouldRefreshUrl) "" else it.headersJson
            )
        }
        synchronized(pendingQueueIds) {
            pendingQueueIds.remove(downloadId)
            pendingQueueIds.add(0, downloadId)
        }
        persistQueue(appCtx)
        triggerQueueDispatch(appCtx)
    }

    /**
     * Pauses every active/queued download belonging to a single series atomically so queued
     * episodes never start while sibling active jobs are being paused.
     */
    fun pauseAllForSeries(context: Context, animeId: Int): Int {
        val appCtx = context.applicationContext
        val targets = _activeDownloads.value.values.filter {
            it.animeId == animeId && (
                it.state == DownloadState.DOWNLOADING ||
                    it.state == DownloadState.EXTRACTING ||
                    it.state == DownloadState.QUEUED
                )
        }
        if (targets.isEmpty()) return 0

        // 1. Pull queued items out FIRST so DownloadService won't dispatch them mid-pause
        val updatedMap = _activeDownloads.value.toMutableMap()
        val runningIds = mutableListOf<String>()
        targets.forEach { item ->
            autoPausedByNetworkIds.remove(item.id)
            removeFromPendingQueue(item.id)
            if (item.state == DownloadState.DOWNLOADING || item.state == DownloadState.EXTRACTING) {
                runningIds.add(item.id)
            }
            updatedMap[item.id] = item.copy(state = DownloadState.PAUSED, speedFormatted = "Paused")
        }
        _activeDownloads.value = updatedMap

        // 2. Signal DownloadService to stop running jobs for this series
        runningIds.forEach { id ->
            val intent = Intent(appCtx, DownloadService::class.java).apply {
                action = DownloadService.ACTION_PAUSE_DOWNLOAD
                putExtra(DownloadService.EXTRA_DOWNLOAD_ID, id)
            }
            try {
                appCtx.startService(intent)
            } catch (_: Exception) {}
        }

        persistQueue(appCtx)
        managerScope.launch {
            val dao = AnimeDatabase.getDatabase(appCtx).animeDao()
            targets.forEach { item ->
                try {
                    dao.updateDownloadState(item.id, "PAUSED")
                } catch (_: Exception) {}
            }
        }
        return targets.size
    }

    /**
     * Re-queues every paused or failed download belonging to a single series in episode order
     * with a single foreground service dispatch.
     */
    fun resumeAllForSeries(context: Context, animeId: Int): Int {
        val appCtx = context.applicationContext
        initNetworkMonitor(appCtx)
        val targets = _activeDownloads.value.values
            .filter {
                it.animeId == animeId && (it.state == DownloadState.PAUSED || it.state == DownloadState.FAILED)
            }
            .sortedWith(compareBy<DownloadProgress> { it.seasonNumber }.thenBy { it.episodeNumber })
        if (targets.isEmpty()) return 0

        val updatedMap = _activeDownloads.value.toMutableMap()
        targets.forEach { item ->
            autoPausedByNetworkIds.remove(item.id)
            val shouldRefreshUrl = item.state == DownloadState.FAILED
            updatedMap[item.id] = item.copy(
                state = DownloadState.QUEUED,
                errorTitle = null,
                errorMessage = null,
                speedFormatted = if (shouldRefreshUrl) "Refreshing link..." else "Queued",
                directStreamUrl = if (shouldRefreshUrl) "" else item.directStreamUrl,
                headersJson = if (shouldRefreshUrl) "" else item.headersJson
            )
            synchronized(pendingQueueIds) {
                pendingQueueIds.remove(item.id)
                pendingQueueIds.add(item.id)
            }
        }
        _activeDownloads.value = updatedMap
        persistQueue(appCtx)
        triggerQueueDispatch(appCtx)
        return targets.size
    }

    /**
     * Re-queues every FAILED download in episode order and dispatches the FIFO queue once.
     */
    fun retryAllFailedDownloads(context: Context): Int {
        val appCtx = context.applicationContext
        initNetworkMonitor(appCtx)
        val failedItems = _activeDownloads.value.values
            .filter { it.state == DownloadState.FAILED }
            .sortedWith(compareBy<DownloadProgress> { it.animeId }.thenBy { it.seasonNumber }.thenBy { it.episodeNumber })
        if (failedItems.isEmpty()) return 0

        val updatedMap = _activeDownloads.value.toMutableMap()
        failedItems.forEach { item ->
            autoPausedByNetworkIds.remove(item.id)
            updatedMap[item.id] = item.copy(
                state = DownloadState.QUEUED,
                errorTitle = null,
                errorMessage = null,
                speedFormatted = "Refreshing link...",
                directStreamUrl = "",
                headersJson = ""
            )
            synchronized(pendingQueueIds) {
                pendingQueueIds.remove(item.id)
                pendingQueueIds.add(item.id)
            }
        }
        _activeDownloads.value = updatedMap
        persistQueue(appCtx)
        triggerQueueDispatch(appCtx)
        return failedItems.size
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

        removeFromPendingQueue(downloadId)
        val item = _activeDownloads.value[downloadId]
        updateProgress(downloadId) {
            it.copy(state = DownloadState.CANCELLED)
        }

        managerScope.launch {
            if (item != null) {
                val dirName = buildDownloadDirName(
                    animeId = item.animeId,
                    animeTitle = item.animeTitle,
                    seasonNumber = item.seasonNumber,
                    episodeNumber = item.episodeNumber,
                    quality = item.quality,
                    language = item.language
                )
                DownloadStorage.getAllExistingDownloadDirs(appCtx, dirName).forEach { dir ->
                    if (dir.exists()) {
                        dir.deleteRecursively()
                        Log.d(TAG, "Deleted partial directory on cancel: ${dir.absolutePath}")
                    }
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
