package com.example.data.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CrashlyticsManager
import com.example.data.local.AnimeDatabase
import com.example.data.local.DownloadedEpisodeEntity
import com.example.ui.components.AppErrorFormatter
import com.example.ui.components.MaQiToaster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Foreground Service that manages background HLS & Direct MP4 downloads even when
 * the app is minimized, screen is off, or swiped from Recents (android:stopWithTask="false").
 */
class DownloadService : Service() {

    companion object {
        private const val TAG = "DownloadDebug"
        const val CHANNEL_ID = "maqi_offline_downloads"
        const val CHANNEL_NAME = "Anime Offline Downloads"
        const val NOTIFICATION_ID = 9021

        const val ACTION_START_DOWNLOAD = "com.example.downloader.START"
        const val ACTION_PAUSE_DOWNLOAD = "com.example.downloader.PAUSE"
        const val ACTION_RESUME_DOWNLOAD = "com.example.downloader.RESUME"
        const val ACTION_CANCEL_DOWNLOAD = "com.example.downloader.CANCEL"

        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        const val EXTRA_ANIME_ID = "extra_anime_id"
        const val EXTRA_ANIME_TITLE = "extra_anime_title"
        const val EXTRA_SEASON_NUMBER = "extra_season_number"
        const val EXTRA_EPISODE_NUMBER = "extra_episode_number"
        const val EXTRA_EPISODE_TITLE = "extra_episode_title"
        const val EXTRA_THUMBNAIL = "extra_thumbnail"
        const val EXTRA_PAGE_URL = "extra_page_url"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_LANGUAGE = "extra_language"
        const val EXTRA_DIRECT_STREAM_URL = "extra_direct_stream_url"
        const val EXTRA_HEADERS_JSON = "extra_headers_json"
        const val EXTRA_SUBTITLES_JSON = "extra_subtitles_json"
    }

    // SupervisorJob ensures one failing/paused download NEVER cancels sibling active downloads!
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseFlags = ConcurrentHashMap<String, Boolean>()
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "DownloadService onCreate")
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MaQi:DownloadServiceWakeLock"
            ).apply {
                setReferenceCounted(false)
            }
        } catch (_: Exception) {}

        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiManager?.createWifiLock(lockMode, "MaQi:DownloadWifiLock")?.apply {
                setReferenceCounted(false)
            }
        } catch (_: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null) {
            // Service restarted by Android OS after process kill: restore persisted queue safely
            DownloadManager.restorePersistedDownloads(applicationContext)
            if (activeJobs.isEmpty()) {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val downloadId = intent.getStringExtra(EXTRA_DOWNLOAD_ID) ?: return START_STICKY
        Log.d(TAG, "DownloadService onStartCommand: action=$action, downloadId=$downloadId")

        when (action) {
            ACTION_START_DOWNLOAD, ACTION_RESUME_DOWNLOAD -> {
                // Prevent duplicate jobs for the same downloadId
                if (activeJobs[downloadId]?.isActive == true) {
                    Log.d(TAG, "Download $downloadId already active; ignoring duplicate start")
                    return START_STICKY
                }

                val existing = DownloadManager.activeDownloads.value[downloadId]
                val animeId = intent.getIntExtra(EXTRA_ANIME_ID, existing?.animeId ?: 0)
                val animeTitle = intent.getStringExtra(EXTRA_ANIME_TITLE) ?: existing?.animeTitle ?: "Media Download"
                val seasonNumber = intent.getIntExtra(EXTRA_SEASON_NUMBER, existing?.seasonNumber ?: 1)
                val episodeNumber = intent.getIntExtra(EXTRA_EPISODE_NUMBER, existing?.episodeNumber ?: 1)
                val episodeTitle = intent.getStringExtra(EXTRA_EPISODE_TITLE) ?: existing?.episodeTitle ?: "Episode $episodeNumber"
                val thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL) ?: existing?.thumbnail
                val pageUrl = intent.getStringExtra(EXTRA_PAGE_URL) ?: existing?.pageUrl ?: ""
                val quality = intent.getStringExtra(EXTRA_QUALITY) ?: existing?.quality ?: "720p"
                val language = intent.getStringExtra(EXTRA_LANGUAGE) ?: existing?.language ?: "Default"
                val directStreamUrl = intent.getStringExtra(EXTRA_DIRECT_STREAM_URL) ?: existing?.directStreamUrl ?: ""
                val headersJson = intent.getStringExtra(EXTRA_HEADERS_JSON) ?: existing?.headersJson ?: ""
                val subtitlesJson = intent.getStringExtra(EXTRA_SUBTITLES_JSON) ?: existing?.subtitlesJson ?: ""

                pauseFlags[downloadId] = false
                val startPercent = existing?.progressPercent ?: 0
                startForegroundWithNotification(
                    downloadId = downloadId,
                    animeTitle = animeTitle,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    quality = quality,
                    language = language,
                    percent = startPercent,
                    speedFormatted = if (startPercent > 0) "Resuming..." else "Preparing...",
                    isPaused = false
                )
                startDownloadJob(
                    downloadId = downloadId,
                    animeId = animeId,
                    animeTitle = animeTitle,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = episodeTitle,
                    thumbnail = thumbnail,
                    pageUrl = pageUrl,
                    quality = quality,
                    language = language,
                    directStreamUrl = directStreamUrl,
                    headersJson = headersJson,
                    subtitlesJson = subtitlesJson
                )
            }

            ACTION_PAUSE_DOWNLOAD -> {
                Log.d(TAG, "Pausing download $downloadId")
                pauseFlags[downloadId] = true
                activeJobs.remove(downloadId)?.cancel()

                val current = DownloadManager.activeDownloads.value[downloadId]
                if (current != null) {
                    DownloadManager.updateProgress(downloadId) {
                        it.copy(state = DownloadState.PAUSED, speedFormatted = "Paused")
                    }
                    DownloadManager.persistQueue(applicationContext)

                    if (activeJobs.isEmpty()) {
                        releaseLocks()
                        updateForegroundNotification(
                            downloadId = downloadId,
                            animeTitle = current.animeTitle,
                            seasonNumber = current.seasonNumber,
                            episodeNumber = current.episodeNumber,
                            quality = current.quality,
                            language = current.language,
                            percent = current.progressPercent,
                            speedFormatted = "Paused",
                            isPaused = true
                        )
                        // Demote from foreground when all jobs are paused so Android doesn't hit FGS timeout
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            stopForeground(STOP_FOREGROUND_DETACH)
                        } else {
                            @Suppress("DEPRECATION")
                            stopForeground(false)
                        }
                    }
                }
            }

            ACTION_CANCEL_DOWNLOAD -> {
                Log.d(TAG, "Cancelling download $downloadId")
                pauseFlags[downloadId] = true
                activeJobs.remove(downloadId)?.cancel()

                // notifyService = false avoids recursive onStartCommand loop
                DownloadManager.cancelDownload(applicationContext, downloadId, notifyService = false)

                if (activeJobs.isEmpty()) {
                    releaseLocks()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }

        // START_STICKY keeps background downloads alive across system pressure
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // User swiped MaQi from Recents: DO NOT stop active downloads!
        if (activeJobs.isNotEmpty()) {
            Log.d(TAG, "App task removed from Recents with ${activeJobs.size} active download(s) — keeping foreground service running!")
            DownloadManager.persistQueue(applicationContext)
        } else {
            super.onTaskRemoved(rootIntent)
        }
    }

    private fun startDownloadJob(
        downloadId: String,
        animeId: Int,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String,
        thumbnail: String?,
        pageUrl: String,
        quality: String,
        language: String,
        directStreamUrl: String,
        headersJson: String,
        subtitlesJson: String
    ) {
        acquireLocks()

        val job = serviceScope.launch {
            DownloadManager.updateProgress(downloadId) {
                it.copy(
                    state = DownloadState.EXTRACTING,
                    errorTitle = null,
                    errorMessage = null
                )
            }

            var lastReportedPercent = -1
            var lastPersistPercent = -1
            val db = AnimeDatabase.getDatabase(applicationContext)

            try {
                val downloader = HlsDownloader(applicationContext)
                val result = downloader.downloadEpisode(
                    pageUrl = pageUrl,
                    animeTitle = animeTitle,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    targetQuality = quality,
                    targetLanguage = language,
                    directStreamUrl = directStreamUrl,
                    headersJson = headersJson,
                    subtitlesJson = subtitlesJson,
                    isPauseRequested = { pauseFlags[downloadId] == true },
                    onProgress = { downloadedSegments, totalSegments, bytes, totalBytes, speed ->
                        val percent = if (totalSegments > 0) (downloadedSegments * 100 / totalSegments).coerceIn(0, 99) else 0

                        DownloadManager.updateProgress(downloadId) {
                            it.copy(
                                state = DownloadState.DOWNLOADING,
                                progressPercent = percent,
                                completedSegments = downloadedSegments,
                                totalSegments = totalSegments,
                                downloadedBytes = bytes,
                                totalBytes = if (totalBytes > 0L) totalBytes else it.totalBytes,
                                speedFormatted = speed,
                                errorTitle = null,
                                errorMessage = null
                            )
                        }

                        // Persist progress every 5% so progress survives abrupt OS kills
                        if (percent - lastPersistPercent >= 5) {
                            lastPersistPercent = percent
                            DownloadManager.persistQueue(applicationContext)
                        }

                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            updateForegroundNotification(
                                downloadId = downloadId,
                                animeTitle = animeTitle,
                                seasonNumber = seasonNumber,
                                episodeNumber = episodeNumber,
                                quality = quality,
                                language = language,
                                percent = percent,
                                speedFormatted = speed,
                                isPaused = false
                            )
                        }
                    }
                )

                val localFile = File(result.localM3u8Path)
                if (result.totalBytes < 256 * 1024L || !localFile.exists() || !localFile.isFile || localFile.length() == 0L) {
                    throw java.io.IOException("Downloaded file is empty or incomplete")
                }

                // Persist verified completed download in Room database
                val completedEntity = DownloadedEpisodeEntity(
                    id = downloadId,
                    animeId = animeId,
                    animeTitle = animeTitle,
                    episodeNumber = episodeNumber,
                    seasonNumber = seasonNumber,
                    episodeTitle = episodeTitle,
                    thumbnail = thumbnail,
                    quality = result.quality.ifBlank { quality },
                    language = result.language.ifBlank { language },
                    localM3u8Path = result.localM3u8Path,
                    localDirPath = result.localDirPath,
                    totalBytes = result.totalBytes,
                    totalSegments = result.totalSegments,
                    state = "COMPLETED",
                    downloadedAt = System.currentTimeMillis()
                )
                db.animeDao().insertDownload(completedEntity)

                DownloadManager.updateProgress(downloadId) {
                    it.copy(
                        state = DownloadState.COMPLETED,
                        progressPercent = 100,
                        downloadedBytes = result.totalBytes,
                        totalBytes = result.totalBytes,
                        speedFormatted = "Completed",
                        errorTitle = null,
                        errorMessage = null
                    )
                }
                DownloadManager.persistQueue(applicationContext)

                Log.d(TAG, "Download finished successfully for $downloadId")
                showCompletedNotification(animeTitle, seasonNumber, episodeNumber, quality)
                MaQiToaster.success("Downloaded: $animeTitle Ep $episodeNumber")
            } catch (e: DownloadPausedException) {
                Log.d(TAG, "Download job paused for $downloadId")
                DownloadManager.updateProgress(downloadId) {
                    it.copy(state = DownloadState.PAUSED, speedFormatted = "Paused")
                }
                DownloadManager.persistQueue(applicationContext)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    Log.d(TAG, "Download job cancelled for $downloadId")
                } else {
                    Log.e(TAG, "Download failed for $downloadId: ${e.message}", e)
                    CrashlyticsManager.recordException(e, "download_failed_$downloadId")
                    val friendlyError = AppErrorFormatter.fromThrowable(e, "download")

                    DownloadManager.updateProgress(downloadId) {
                        it.copy(
                            state = DownloadState.FAILED,
                            speedFormatted = friendlyError.title,
                            errorTitle = friendlyError.title,
                            errorMessage = friendlyError.message
                        )
                    }
                    DownloadManager.persistQueue(applicationContext)
                    showFailedNotification(animeTitle, episodeNumber, friendlyError.title, friendlyError.message)
                    MaQiToaster.error("${friendlyError.title}: $animeTitle Ep $episodeNumber")
                }
            } finally {
                activeJobs.remove(downloadId)
                if (activeJobs.isEmpty()) {
                    releaseLocks()
                    val hasPaused = DownloadManager.activeDownloads.value.values.any { it.state == DownloadState.PAUSED }
                    if (!hasPaused) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_DETACH)
                    }
                }
            }
        }

        activeJobs[downloadId] = job
    }

    private fun startForegroundWithNotification(
        downloadId: String,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        quality: String,
        language: String,
        percent: Int,
        speedFormatted: String,
        isPaused: Boolean
    ) {
        val notification = buildDownloadNotification(
            downloadId, animeTitle, seasonNumber, episodeNumber, quality, language, percent, speedFormatted, isPaused
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed: ${e.message}")
            CrashlyticsManager.recordException(e, "download_start_foreground")
        }
    }

    private fun updateForegroundNotification(
        downloadId: String,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        quality: String,
        language: String,
        percent: Int,
        speedFormatted: String,
        isPaused: Boolean
    ) {
        val notification = buildDownloadNotification(
            downloadId, animeTitle, seasonNumber, episodeNumber, quality, language, percent, speedFormatted, isPaused
        )
        try {
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {}
    }

    private fun buildDownloadNotification(
        downloadId: String,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        quality: String,
        language: String,
        percent: Int,
        speedFormatted: String,
        isPaused: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(this, DownloadService::class.java).apply {
            action = if (isPaused) ACTION_RESUME_DOWNLOAD else ACTION_PAUSE_DOWNLOAD
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            (downloadId + "_toggle").hashCode(),
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL_DOWNLOAD
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            (downloadId + "_cancel").hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val activeCount = activeJobs.size.coerceAtLeast(1)
        val titleLine = if (activeCount > 1 && !isPaused) {
            "$animeTitle (+${activeCount - 1} more)"
        } else {
            animeTitle
        }
        val subtext = "S${seasonNumber} E${String.format("%02d", episodeNumber)} • ${quality} • $language"
        val progressText = if (isPaused) "Paused • $percent%" else "$percent% • $speedFormatted"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(titleLine)
            .setContentText("$subtext — $progressText")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentIntent)
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, percent == 0 && !isPaused)
            .addAction(
                if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (isPaused) "Resume" else "Pause",
                togglePendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                cancelPendingIntent
            )
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun showCompletedNotification(animeTitle: String, seasonNumber: Int, episodeNumber: Int, quality: String) {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Download Complete")
            .setContentText("$animeTitle S${seasonNumber} E${String.format("%02d", episodeNumber)} [$quality] is ready offline")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        try {
            notificationManager.notify(System.currentTimeMillis().toInt(), notification)
        } catch (_: Exception) {}
    }

    private fun showFailedNotification(animeTitle: String, episodeNumber: Int, errorTitle: String, errorMsg: String) {
        val contentIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("$errorTitle — $animeTitle Ep $episodeNumber")
            .setContentText(errorMsg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(errorMsg))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        try {
            notificationManager.notify(System.currentTimeMillis().toInt(), notification)
        } catch (_: Exception) {}
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress, speed, and controls for offline downloads"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4 hour safety timeout
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        } catch (_: Exception) {}
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
                Log.d(TAG, "WakeLock released")
            }
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
                Log.d(TAG, "WifiLock released")
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        DownloadManager.persistQueue(applicationContext)
        releaseLocks()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
