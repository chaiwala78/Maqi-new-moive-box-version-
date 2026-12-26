package com.example.data.downloader

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.StreamKey
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.offline.DashDownloader
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.example.data.local.DownloadedEpisodeEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.math.abs

/**
 * Offline MPEG-DASH (.mpd) downloader & playback helper backed by Media3's [DashDownloader]
 * and a per-download [SimpleCache] inside `downloadDir/dash_cache`.
 *
 * Only invoked when a source (e.g. MovieBox `[Hindi]` dubs) provides adaptive DASH without
 * a direct MP4/HLS download mirror. Deleting `downloadDir` removes 100% of cached data cleanly.
 */
@OptIn(UnstableApi::class)
object OfflineDashHelper {

    private const val TAG = "DownloadDebug"
    const val MARKER_FILE_NAME = "dash_offline.json"
    private const val CACHE_DIR_NAME = "dash_cache"
    private const val MIN_VALID_BYTES = 100L * 1024L

    private val cacheLock = Any()
    private val activeCaches = mutableMapOf<String, CacheHolder>()

    private data class CacheHolder(
        val cache: SimpleCache,
        val dbProvider: StandaloneDatabaseProvider,
        var refCount: Int
    )

    data class OfflineDashMeta(
        val manifestUrl: String,
        val cacheDirPath: String,
        val headers: Map<String, String>,
        val streamKeys: List<StreamKey>
    )

    fun isDashMarkerPath(path: String): Boolean =
        path.endsWith(MARKER_FILE_NAME, ignoreCase = true)

    fun isValidOfflineDownload(entity: DownloadedEpisodeEntity): Boolean {
        if (!entity.state.equals("COMPLETED", ignoreCase = true) &&
            !entity.state.equals("DONE", ignoreCase = true)
        ) return false
        if (entity.localM3u8Path.isBlank()) return false
        val f = File(entity.localM3u8Path)
        if (!f.exists() || !f.isFile) return false
        if (isDashMarkerPath(entity.localM3u8Path)) {
            val cacheDir = File(entity.localDirPath, CACHE_DIR_NAME)
            val cacheExists = cacheDir.exists() && cacheDir.isDirectory
            return cacheExists && (entity.totalBytes >= MIN_VALID_BYTES || folderSizeBytes(cacheDir) >= MIN_VALID_BYTES)
        }
        val actualBytes = if (entity.totalBytes > 0L) entity.totalBytes else f.length()
        return actualBytes >= MIN_VALID_BYTES
    }

    fun readDashMeta(markerPath: String): OfflineDashMeta? {
        return try {
            val f = File(markerPath)
            if (!f.exists() || !f.isFile) return null
            val obj = JSONObject(f.readText())
            val manifestUrl = obj.optString("manifestUrl").trim()
            val cacheDirPath = obj.optString("cacheDirPath").trim()
            if (manifestUrl.isBlank() || cacheDirPath.isBlank()) return null

            val headers = mutableMapOf<String, String>()
            val hdrObj = obj.optJSONObject("headers")
            if (hdrObj != null) {
                val keys = hdrObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = hdrObj.optString(k, "")
                    if (k.isNotBlank() && v.isNotBlank()) headers[k] = v
                }
            }

            val streamKeys = mutableListOf<StreamKey>()
            val keysArr = obj.optJSONArray("streamKeys")
            if (keysArr != null) {
                for (i in 0 until keysArr.length()) {
                    val kObj = keysArr.optJSONObject(i) ?: continue
                    streamKeys.add(
                        StreamKey(
                            kObj.optInt("period", 0),
                            kObj.optInt("group", 0),
                            kObj.optInt("stream", 0)
                        )
                    )
                }
            }
            OfflineDashMeta(manifestUrl, cacheDirPath, headers, streamKeys)
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading dash_offline.json: ${e.message}")
            null
        }
    }

    private fun writeDashMeta(markerFile: File, meta: OfflineDashMeta) {
        val hdrObj = JSONObject()
        meta.headers.forEach { (k, v) -> hdrObj.put(k, v) }
        val keysArr = JSONArray()
        meta.streamKeys.forEach { sk ->
            keysArr.put(
                JSONObject().apply {
                    put("period", sk.periodIndex)
                    put("group", sk.groupIndex)
                    put("stream", sk.streamIndex)
                }
            )
        }
        val root = JSONObject().apply {
            put("manifestUrl", meta.manifestUrl)
            put("cacheDirPath", meta.cacheDirPath)
            put("headers", hdrObj)
            put("streamKeys", keysArr)
        }
        markerFile.writeText(root.toString())
    }

    fun acquireCache(context: Context, cacheDirPath: String): SimpleCache {
        val normalized = File(cacheDirPath).absolutePath
        synchronized(cacheLock) {
            val existing = activeCaches[normalized]
            if (existing != null) {
                existing.refCount++
                return existing.cache
            }
            val dir = File(normalized).apply { mkdirs() }
            val dbProvider = StandaloneDatabaseProvider(context.applicationContext)
            val cache = SimpleCache(dir, NoOpCacheEvictor(), dbProvider)
            activeCaches[normalized] = CacheHolder(cache, dbProvider, refCount = 1)
            return cache
        }
    }

    fun releaseCache(cacheDirPath: String) {
        val normalized = File(cacheDirPath).absolutePath
        val toClose: CacheHolder? = synchronized(cacheLock) {
            val holder = activeCaches[normalized] ?: return
            holder.refCount--
            if (holder.refCount <= 0) {
                activeCaches.remove(normalized)
                holder
            } else {
                null
            }
        }
        if (toClose != null) {
            runCatching { toClose.cache.release() }
            runCatching { toClose.dbProvider.close() }
        }
    }

    fun createOfflineMediaSourceFactory(context: Context, cacheDirPath: String): Pair<MediaSource.Factory, SimpleCache> {
        val cache = acquireCache(context, cacheDirPath)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(null)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val universalFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, cacheDataSourceFactory)
        val factory = DefaultMediaSourceFactory(context).setDataSourceFactory(universalFactory)
        return factory to cache
    }

    fun buildOfflineMediaItem(meta: OfflineDashMeta): MediaItem {
        return MediaItem.Builder()
            .setUri(Uri.parse(meta.manifestUrl))
            .setMimeType(MimeTypes.APPLICATION_MPD)
            .setStreamKeys(meta.streamKeys)
            .build()
    }

    suspend fun downloadDash(
        context: Context,
        manifestUrl: String,
        manifestXml: String,
        headers: Map<String, String>,
        downloadDir: File,
        targetQuality: String,
        targetLanguage: String,
        isPauseRequested: () -> Boolean,
        onProgress: suspend (percent: Int, totalSegments: Int, downloadedBytes: Long, totalBytes: Long, speedFormatted: String) -> Unit
    ): HlsDownloadResult = withContext(Dispatchers.IO) {
        val lowerXml = manifestXml.lowercase(Locale.US)
        val hasDrm = lowerXml.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed") || // Widevine
            lowerXml.contains("9a04f079-9840-4286-ab92-e65be0885f95") || // PlayReady
            lowerXml.contains("drmlicense") ||
            lowerXml.contains("cenc:default_kid")
        if (hasDrm) {
            throw StreamExtractionException("This title is DRM-protected and can't be downloaded offline.")
        }

        val manifest = try {
            DashManifestParser().parse(
                Uri.parse(manifestUrl),
                ByteArrayInputStream(manifestXml.toByteArray(Charsets.UTF_8))
            )
        } catch (e: Exception) {
            throw IOException("Failed to parse DASH manifest: ${e.message}", e)
        }

        val targetHeight = targetQuality.filter(Char::isDigit).toIntOrNull() ?: 720
        val (streamKeys, resolvedQuality, resolvedLang) = selectStreamKeys(manifest, targetHeight, targetLanguage)

        val cacheDir = File(downloadDir, CACHE_DIR_NAME).apply { mkdirs() }
        val markerFile = File(downloadDir, MARKER_FILE_NAME)
        val safeHeaders = headers.filterKeys { k ->
            val l = k.lowercase(Locale.US)
            k.isNotBlank() && l != "host" && l != "content-length" && l != "range"
        }

        // Persist marker upfront so resume/debugging knows the exact manifest & selected track keys
        val meta = OfflineDashMeta(
            manifestUrl = manifestUrl,
            cacheDirPath = cacheDir.absolutePath,
            headers = safeHeaders,
            streamKeys = streamKeys
        )
        writeDashMeta(markerFile, meta)

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(manifestUrl))
            .setMimeType(MimeTypes.APPLICATION_MPD)
            .setStreamKeys(streamKeys)
            .build()

        val cache = acquireCache(context, cacheDir.absolutePath)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(35_000)
            .setDefaultRequestProperties(safeHeaders)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setCacheWriteDataSinkFactory(CacheDataSink.Factory().setCache(cache))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val downloader = DashDownloader(mediaItem, cacheDataSourceFactory, Executor { it.run() })
        val job = currentCoroutineContext()[Job]
        val cancelWatcher = job?.invokeOnCompletion {
            runCatching { downloader.cancel() }
        }

        var speedTimer = System.currentTimeMillis()
        var lastSpeedBytes = 0L
        var lastEmitTime = 0L
        var currentSpeed = "0.0 MB/s"
        var lastBytes = 0L

        try {
            downloader.download { contentLength, bytesDownloaded, percentDownloaded ->
                if (isPauseRequested()) {
                    downloader.cancel()
                    throw DownloadPausedException()
                }
                lastBytes = bytesDownloaded
                val now = System.currentTimeMillis()
                val delta = now - speedTimer
                if (delta >= 650L) {
                    val deltaBytes = (bytesDownloaded - lastSpeedBytes).coerceAtLeast(0L)
                    val mbPerSec = ((deltaBytes * 1000.0) / delta) / (1024.0 * 1024.0)
                    currentSpeed = String.format(Locale.US, "%.1f MB/s", mbPerSec)
                    speedTimer = now
                    lastSpeedBytes = bytesDownloaded
                }
                if (now - lastEmitTime >= 280L) {
                    lastEmitTime = now
                    val pct = if (percentDownloaded.isFinite() && percentDownloaded >= 0f) {
                        percentDownloaded.toInt().coerceIn(0, 99)
                    } else if (contentLength > 0L) {
                        ((bytesDownloaded * 100L) / contentLength).toInt().coerceIn(0, 99)
                    } else {
                        0
                    }
                    kotlinx.coroutines.runBlocking {
                        onProgress(pct, 100, bytesDownloaded, contentLength.coerceAtLeast(0L), currentSpeed)
                    }
                }
            }
        } catch (e: DownloadPausedException) {
            throw e
        } catch (e: InterruptedException) {
            if (isPauseRequested()) throw DownloadPausedException()
            throw CancellationException("DASH download interrupted", e)
        } catch (e: Exception) {
            if (isPauseRequested()) throw DownloadPausedException()
            throw e
        } finally {
            cancelWatcher?.dispose()
            releaseCache(cacheDir.absolutePath)
        }

        val finalSize = maxOf(lastBytes, folderSizeBytes(cacheDir))
        if (finalSize < 256 * 1024L) {
            throw IOException("DASH download returned insufficient data ($finalSize bytes)")
        }

        onProgress(100, 100, finalSize, finalSize, "Completed")

        HlsDownloadResult(
            localM3u8Path = markerFile.absolutePath,
            localDirPath = downloadDir.absolutePath,
            totalBytes = finalSize,
            totalSegments = 100,
            quality = resolvedQuality,
            language = resolvedLang
        )
    }

    private data class TrackSelectionResult(
        val keys: List<StreamKey>,
        val qualityLabel: String,
        val languageLabel: String
    )

    private fun selectStreamKeys(
        manifest: DashManifest,
        targetHeight: Int,
        targetLanguage: String
    ): TrackSelectionResult {
        val keys = mutableListOf<StreamKey>()
        var chosenQuality = if (targetHeight > 0) "${targetHeight}p" else "HD"
        var chosenLang = targetLanguage.ifBlank { "Original" }
        val lowerLang = targetLanguage.lowercase(Locale.US)

        for (pIdx in 0 until manifest.periodCount) {
            val period = manifest.getPeriod(pIdx)
            var pickedVideo = false
            var pickedAudio = false

            // 1. Video track closest to requested resolution (prefer <= targetHeight, else closest)
            val videoSets = period.adaptationSets.mapIndexedNotNull { aIdx, set ->
                if (set.type == C.TRACK_TYPE_VIDEO && set.representations.isNotEmpty()) aIdx to set else null
            }
            if (videoSets.isNotEmpty()) {
                data class VideoCand(val aIdx: Int, val rIdx: Int, val height: Int, val bandwidth: Int)
                val cands = videoSets.flatMap { (aIdx, set) ->
                    set.representations.mapIndexed { rIdx, rep ->
                        VideoCand(aIdx, rIdx, rep.format.height.coerceAtLeast(0), rep.format.bitrate.coerceAtLeast(0))
                    }
                }
                val best = cands.filter { it.height in 1..targetHeight }
                    .maxWithOrNull(compareBy<VideoCand> { it.height }.thenBy { it.bandwidth })
                    ?: cands.minByOrNull { abs(it.height - targetHeight) }
                    ?: cands.maxByOrNull { it.bandwidth }
                if (best != null) {
                    keys.add(StreamKey(pIdx, best.aIdx, best.rIdx))
                    if (best.height > 0) chosenQuality = if (best.height >= 2160) "4K" else "${best.height}p"
                    pickedVideo = true
                }
            }

            // 2. Audio track matching requested language (or Hindi/English/first)
            val audioSets = period.adaptationSets.mapIndexedNotNull { aIdx, set ->
                if (set.type == C.TRACK_TYPE_AUDIO && set.representations.isNotEmpty()) aIdx to set else null
            }
            if (audioSets.isNotEmpty()) {
                val chosenSet = audioSets.firstOrNull { (_, set) ->
                    val repLang = set.representations.firstOrNull()?.format?.language?.lowercase(Locale.US).orEmpty()
                    lowerLang.isNotBlank() && repLang.isNotBlank() &&
                        (lowerLang.contains(repLang) || repLang.contains(lowerLang.take(2)))
                } ?: audioSets.firstOrNull { (_, set) ->
                    val repLang = set.representations.firstOrNull()?.format?.language?.lowercase(Locale.US).orEmpty()
                    repLang.startsWith("hi")
                } ?: audioSets.first()
                val bestRepIdx = chosenSet.second.representations.indices
                    .maxByOrNull { chosenSet.second.representations[it].format.bitrate } ?: 0
                keys.add(StreamKey(pIdx, chosenSet.first, bestRepIdx))
                val pickedLang = chosenSet.second.representations[bestRepIdx].format.language
                if (!pickedLang.isNullOrBlank() && chosenLang.equals("Default", ignoreCase = true)) {
                    chosenLang = pickedLang
                }
                pickedAudio = true
            }

            if (!pickedVideo && !pickedAudio) {
                period.adaptationSets.forEachIndexed { aIdx, set ->
                    if (set.representations.isNotEmpty()) {
                        keys.add(StreamKey(pIdx, aIdx, 0))
                    }
                }
            }
        }

        return TrackSelectionResult(keys, chosenQuality, chosenLang)
    }

    private fun folderSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
