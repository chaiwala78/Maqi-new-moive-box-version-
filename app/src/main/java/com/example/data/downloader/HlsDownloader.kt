package com.example.data.downloader

import android.content.Context
import android.os.StatFs
import android.util.Log
import com.example.data.extractor.DirectStreamResolver
import com.example.data.extractor.ExtractResult
import com.example.data.extractor.ExtractedSubtitleTrack
import com.example.data.extractor.CoreOmegaExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Result of an offline episode or movie download (supports both HLS .m3u8 and Direct .mp4).
 */
data class HlsDownloadResult(
    val localM3u8Path: String,
    val localDirPath: String,
    val totalBytes: Long,
    val totalSegments: Int,
    val quality: String,
    val language: String
)

class StorageFullException(message: String) : IOException(message)
class StreamExtractionException(message: String) : IOException(message)
class DownloadPausedException : Exception("Download paused by user")

/**
 * Universal Offline Downloader supporting:
 * - Direct MP4 streams (Way2Movies Server 31, 33, 39, 42) with HTTP Range byte-offset pause & resume
 * - Multi-track HLS (.m3u8) streams (JustAnime, Ravok, Filmsnaps HLS) with per-segment progress.json resume
 * - Offline sidecar subtitles (.vtt / .srt) downloaded into the local folder and indexed via subtitles.json
 * - Request metadata persistence (request_meta.json) so paused downloads resume cleanly across app restarts
 */
class HlsDownloader(private val context: Context) {

    companion object {
        private const val TAG = "DownloadDebug"
        private const val MIN_STORAGE_RESERVE_BYTES = 50L * 1024L * 1024L // 50 MB
        private const val MAX_SEGMENT_RETRIES = 5
        private const val MAX_DIRECT_RECONNECTS = 5
        private const val HLS_PARALLEL_WORKERS = 4 // Prevents CDN 429/503 throttling & socket resets
        private const val PROGRESS_FILE_NAME = "progress.json"
        private const val META_FILE_NAME = "request_meta.json"
        private const val SUBTITLES_FILE_NAME = "subtitles.json"
    }

    private val httpClient = OkHttpClient.Builder()
        .dns(com.example.data.api.ResilientDns)
        .connectionPool(okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /**
     * Downloads a movie or episode according to user-selected quality and language.
     * Automatically detects whether the stream is a Direct MP4 or an HLS (.m3u8) playlist.
     */
    suspend fun downloadEpisode(
        pageUrl: String,
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        targetQuality: String = "720p",
        targetLanguage: String = "Default",
        directStreamUrl: String = "",
        headersJson: String = "",
        subtitlesJson: String = "",
        isPauseRequested: () -> Boolean = { false },
        onProgress: suspend (downloadedSegments: Int, totalSegments: Int, downloadedBytes: Long, totalBytes: Long, speedFormatted: String) -> Unit
    ): HlsDownloadResult = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting offline download for $animeTitle - S${seasonNumber}E${episodeNumber} [$targetQuality, $targetLanguage]")

        val safeTitle = animeTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
        val normalizedQuality = targetQuality.ifBlank { "720p" }
        val dirName = "${safeTitle}_s${seasonNumber}e${episodeNumber}_${normalizedQuality}"
        val downloadDir = File(context.filesDir, "downloads/$dirName").apply { mkdirs() }
        val metaFile = File(downloadDir, META_FILE_NAME)

        // 1. Save or restore request metadata for rock-solid resume after app kills
        var resolvedDirectUrl = directStreamUrl
        var resolvedHeaders = parseHeadersJson(headersJson)
        var resolvedSubtitles = parseSubtitlesJson(subtitlesJson)
        var resolvedPageUrl = pageUrl

        if (resolvedDirectUrl.isNotBlank() || resolvedPageUrl.isNotBlank()) {
            saveRequestMeta(
                metaFile = metaFile,
                pageUrl = resolvedPageUrl,
                directStreamUrl = resolvedDirectUrl,
                headers = resolvedHeaders,
                subtitles = resolvedSubtitles
            )
        } else if (metaFile.exists()) {
            try {
                val metaJson = JSONObject(metaFile.readText())
                resolvedPageUrl = metaJson.optString("pageUrl", "")
                resolvedDirectUrl = metaJson.optString("directStreamUrl", "")
                resolvedHeaders = parseHeadersJson(metaJson.optString("headersJson", ""))
                resolvedSubtitles = parseSubtitlesJson(metaJson.optString("subtitlesJson", ""))
            } catch (_: Exception) {}
        }

        // 2. Obtain ExtractResult (from direct URL, tmdb:// scheme, or RavokExtractor)
        var extractResult: ExtractResult = when {
            resolvedDirectUrl.isNotBlank() -> {
                ExtractResult(
                    url = resolvedDirectUrl,
                    headers = resolvedHeaders.ifEmpty {
                        mapOf(
                            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
                            "Referer" to com.example.data.moviebox.MovieBoxClient.getActiveReferer()
                        )
                    },
                    sourceName = "Direct",
                    subtitleTracks = resolvedSubtitles
                )
            }
            resolvedPageUrl.startsWith("tmdb://", ignoreCase = true) -> {
                resolveFromTmdbUri(resolvedPageUrl, animeTitle, seasonNumber, episodeNumber, targetQuality, targetLanguage)
                    ?: throw StreamExtractionException("Unable to extract direct stream for $animeTitle.")
            }
            resolvedPageUrl.startsWith("http://", ignoreCase = true) || resolvedPageUrl.startsWith("https://", ignoreCase = true) -> {
                val lower = resolvedPageUrl.lowercase()
                if (lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains("hakunaymatata") || lower.contains("netfilm")) {
                    ExtractResult(
                        url = resolvedPageUrl,
                        headers = resolvedHeaders.ifEmpty {
                            mapOf(
                                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
                                "Referer" to com.example.data.moviebox.MovieBoxClient.getActiveReferer()
                            )
                        },
                        sourceName = "Direct",
                        subtitleTracks = resolvedSubtitles
                    )
                } else {
                    val extractor = CoreOmegaExtractor(context)
                    extractor.extract(resolvedPageUrl)
                        ?: throw StreamExtractionException("Failed to extract stream playlist from page URL.")
                }
            }
            else -> throw StreamExtractionException("No valid stream URL available for download.")
        }

        // Download sidecar subtitles (.vtt / .srt) into downloadDir for offline playback
        if (extractResult.subtitleTracks.isNotEmpty()) {
            downloadOfflineSubtitles(downloadDir, extractResult.subtitleTracks, extractResult.headers)
        }

        // 3. Determine whether stream is Direct MP4 or HLS (.m3u8)
        val isHls = isStreamHls(extractResult.url, extractResult.headers)
        if (!isHls) {
            return@withContext try {
                downloadDirectMp4WithResume(
                    streamUrl = extractResult.url,
                    headers = extractResult.headers,
                    downloadDir = downloadDir,
                    qualityTag = normalizedQuality,
                    languageTag = targetLanguage,
                    isPauseRequested = isPauseRequested,
                    onProgress = onProgress
                )
            } catch (e: Exception) {
                if (e is DownloadPausedException || e is kotlinx.coroutines.CancellationException) throw e
                // If pre-extracted direct URL expired or returned 0 bytes, re-extract fresh link from tmdb:// URI
                if (resolvedDirectUrl.isNotBlank() && resolvedPageUrl.startsWith("tmdb://", ignoreCase = true)) {
                    Log.w(TAG, "Direct stream URL failed (${e.message}), re-extracting fresh link from $resolvedPageUrl")
                    val fresh = resolveFromTmdbUri(
                        resolvedPageUrl,
                        animeTitle,
                        seasonNumber,
                        episodeNumber,
                        targetQuality,
                        targetLanguage,
                        excludeUrl = extractResult.url
                    ) ?: throw e
                    extractResult = fresh
                    downloadDirectMp4WithResume(
                        streamUrl = fresh.url,
                        headers = fresh.headers,
                        downloadDir = downloadDir,
                        qualityTag = normalizedQuality,
                        languageTag = targetLanguage,
                        isPauseRequested = isPauseRequested,
                        onProgress = onProgress
                    )
                } else {
                    throw e
                }
            }
        }

        Log.d(TAG, "HLS Stream playlist extracted: ${extractResult.url}")

        // 4. Parse master playlist for audio tracks & quality variants
        val masterInfo = HlsParser.parseMasterPlaylist(extractResult)

        val selectedVariant = masterInfo.videoVariants.firstOrNull {
            it.resolution.contains(targetQuality, ignoreCase = true) || "${it.height}p" == targetQuality
        } ?: masterInfo.videoVariants.firstOrNull()
        ?: throw IOException("No valid video stream variant found in playlist.")

        val selectedAudio = if (masterInfo.audioTracks.isNotEmpty()) {
            masterInfo.audioTracks.firstOrNull {
                it.name.equals(targetLanguage, ignoreCase = true) ||
                    it.language.equals(targetLanguage, ignoreCase = true)
            } ?: masterInfo.audioTracks.firstOrNull {
                it.name.contains("hindi", ignoreCase = true) ||
                    it.name.equals("hi", ignoreCase = true) ||
                    it.name.equals("hin", ignoreCase = true) ||
                    it.language?.startsWith("hi", ignoreCase = true) == true
            } ?: masterInfo.audioTracks.firstOrNull()
        } else {
            null
        }

        val qualityTag = if (selectedVariant.height > 0) "${selectedVariant.height}p" else normalizedQuality
        val languageTag = selectedAudio?.name ?: targetLanguage.ifBlank { "Default" }
        val progressFile = File(downloadDir, PROGRESS_FILE_NAME)

        // 5. Load or initialize progress.json for segment-level resume
        val completedSegmentNames = java.util.Collections.synchronizedSet(loadProgressJson(progressFile))
        Log.d(TAG, "Resuming HLS with ${completedSegmentNames.size} previously downloaded segments.")

        // 6. Download and parse video variant playlist
        val variantContent = fetchString(selectedVariant.uri, extractResult.headers)
        val (videoSegmentUrls, localVideoM3u8) = parseSegmentsAndBuildLocalM3u8(
            variantUrl = selectedVariant.uri,
            content = variantContent,
            filePrefix = "vid"
        )

        // 7. If separate audio playlist exists, parse it as well
        val audioDir = File(downloadDir, "audio").apply { if (selectedAudio?.uri != null) mkdirs() }
        val (audioSegmentUrls, localAudioM3u8) = if (selectedAudio?.uri != null) {
            val audioContent = fetchString(selectedAudio.uri, extractResult.headers)
            parseSegmentsAndBuildLocalM3u8(
                variantUrl = selectedAudio.uri,
                content = audioContent,
                filePrefix = "aud"
            )
        } else {
            Pair(emptyList<String>(), "")
        }

        val totalSegments = (videoSegmentUrls.size + audioSegmentUrls.size).coerceAtLeast(1)
        val completedSegmentsAtomic = java.util.concurrent.atomic.AtomicInteger(0)
        val accumulatedBytesAtomic = java.util.concurrent.atomic.AtomicLong(0L)
        val speedBytesAtomic = java.util.concurrent.atomic.AtomicLong(0L)
        val speedTimerAtomic = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
        val currentSpeedRef = java.util.concurrent.atomic.AtomicReference("0.0 MB/s")
        val lastProgressSaveTime = java.util.concurrent.atomic.AtomicLong(0L)
        val progressMutex = kotlinx.coroutines.sync.Mutex()
        val hlsSemaphore = kotlinx.coroutines.sync.Semaphore(HLS_PARALLEL_WORKERS)

        suspend fun downloadSegmentsParallel(
            urls: List<String>,
            targetDir: File,
            prefix: String
        ) = kotlinx.coroutines.coroutineScope {
            val deferreds = urls.mapIndexed { idx, segUrl ->
                async(Dispatchers.IO) {
                    hlsSemaphore.acquire()
                    try {
                        coroutineContext.ensureActive()
                        if (isPauseRequested()) {
                            throw DownloadPausedException()
                        }

                        val segFileName = String.format(Locale.US, "${prefix}_%04d.ts", idx)
                        val segFile = File(targetDir, segFileName)

                        if (completedSegmentNames.contains(segFileName) && segFile.exists() && segFile.length() > 0L) {
                            val totalBytesNow = accumulatedBytesAtomic.addAndGet(segFile.length())
                            val doneCount = completedSegmentsAtomic.incrementAndGet()
                            val estimatedTotalBytes = if (doneCount > 0) (totalBytesNow * totalSegments) / doneCount else 0L
                            onProgress(doneCount, totalSegments, totalBytesNow, estimatedTotalBytes, currentSpeedRef.get())
                            return@async
                        }

                        checkAvailableStorage()

                        val size = downloadSegmentWithRetry(
                            url = segUrl,
                            destination = segFile,
                            headers = extractResult.headers,
                            retries = MAX_SEGMENT_RETRIES,
                            isPauseRequested = isPauseRequested
                        )

                        val totalBytesNow = accumulatedBytesAtomic.addAndGet(size)
                        val doneCount = completedSegmentsAtomic.incrementAndGet()
                        completedSegmentNames.add(segFileName)

                        val speedAccum = speedBytesAtomic.addAndGet(size)
                        val now = System.currentTimeMillis()
                        val prevTimer = speedTimerAtomic.get()
                        val delta = now - prevTimer
                        if (delta >= 650L && speedTimerAtomic.compareAndSet(prevTimer, now)) {
                            speedBytesAtomic.set(0L)
                            val mbPerSec = ((speedAccum * 1000.0) / delta) / (1024.0 * 1024.0)
                            currentSpeedRef.set(String.format(Locale.US, "%.1f MB/s", mbPerSec))
                        }

                        val prevSave = lastProgressSaveTime.get()
                        if (now - prevSave >= 800L && lastProgressSaveTime.compareAndSet(prevSave, now)) {
                            progressMutex.lock()
                            try {
                                saveProgressJson(progressFile, HashSet(completedSegmentNames))
                            } finally {
                                progressMutex.unlock()
                            }
                        }

                        val estimatedTotalBytes = if (doneCount > 0) (totalBytesNow * totalSegments) / doneCount else 0L
                        onProgress(doneCount, totalSegments, totalBytesNow, estimatedTotalBytes, currentSpeedRef.get())
                    } finally {
                        hlsSemaphore.release()
                    }
                }
            }
            try {
                deferreds.forEach { it.await() }
            } finally {
                saveProgressJson(progressFile, HashSet(completedSegmentNames))
            }
        }

        // 8. Download Video & Audio Segments with Resilient 4x Parallel Engine
        // Auto-refreshes expired anime HLS links once seamlessly using progress.json checkpoint!
        try {
            downloadSegmentsParallel(videoSegmentUrls, downloadDir, "vid")
            if (audioSegmentUrls.isNotEmpty()) {
                downloadSegmentsParallel(audioSegmentUrls, audioDir, "aud")
            }
        } catch (e: Exception) {
            if (e is DownloadPausedException || e is kotlinx.coroutines.CancellationException || e is StorageFullException) {
                throw e
            }
            val msgLower = e.message?.lowercase().orEmpty()
            val canRefreshHlsLink = (msgLower.contains("403") || msgLower.contains("401") || msgLower.contains("410")) &&
                resolvedPageUrl.startsWith("http", ignoreCase = true) &&
                !resolvedPageUrl.contains(".m3u8", ignoreCase = true)
            if (canRefreshHlsLink) {
                Log.w(TAG, "HLS CDN token expired mid-download (${e.message}), re-extracting fresh anime link and resuming from ${completedSegmentNames.size} segments...")
                val refreshed = CoreOmegaExtractor(context).extract(resolvedPageUrl) ?: throw e
                extractResult = refreshed
                saveRequestMeta(metaFile, resolvedPageUrl, refreshed.url, refreshed.headers, refreshed.subtitleTracks)
                val freshMaster = HlsParser.parseMasterPlaylist(refreshed)
                val freshVariant = freshMaster.videoVariants.firstOrNull {
                    it.resolution.contains(targetQuality, ignoreCase = true) || "${it.height}p" == targetQuality
                } ?: freshMaster.videoVariants.firstOrNull() ?: throw e
                val freshVariantContent = fetchString(freshVariant.uri, refreshed.headers)
                val (freshVideoUrls, _) = parseSegmentsAndBuildLocalM3u8(freshVariant.uri, freshVariantContent, "vid")
                accumulatedBytesAtomic.set(0L)
                completedSegmentsAtomic.set(0)
                downloadSegmentsParallel(freshVideoUrls, downloadDir, "vid")
            } else {
                throw e
            }
        }

        val finalAccumulatedBytes = accumulatedBytesAtomic.get()
        if (finalAccumulatedBytes < 256 * 1024L) {
            throw IOException("HLS stream returned insufficient data ($finalAccumulatedBytes bytes)")
        }

        // 10. Write local playlists
        val videoM3u8File = File(downloadDir, "video.m3u8")
        videoM3u8File.writeText(localVideoM3u8)

        val masterM3u8File = File(downloadDir, "master.m3u8")

        if (selectedAudio?.uri != null && localAudioM3u8.isNotBlank()) {
            val audioM3u8File = File(audioDir, "audio.m3u8")
            audioM3u8File.writeText(localAudioM3u8)

            val masterContent = """
                #EXTM3U
                #EXT-X-VERSION:3
                #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="${selectedAudio.name}",DEFAULT=YES,AUTOSELECT=YES,URI="audio/audio.m3u8"
                #EXT-X-STREAM-INF:BANDWIDTH=${selectedVariant.bandwidth},RESOLUTION=${selectedVariant.resolution},AUDIO="audio"
                video.m3u8
            """.trimIndent()
            masterM3u8File.writeText(masterContent)
        } else {
            val singleMaster = """
                #EXTM3U
                #EXT-X-VERSION:3
                #EXT-X-STREAM-INF:BANDWIDTH=${selectedVariant.bandwidth},RESOLUTION=${selectedVariant.resolution}
                video.m3u8
            """.trimIndent()
            masterM3u8File.writeText(singleMaster)
        }

        File(downloadDir, "index.m3u8").writeText(localVideoM3u8)

        HlsDownloadResult(
            localM3u8Path = masterM3u8File.absolutePath,
            localDirPath = downloadDir.absolutePath,
            totalBytes = finalAccumulatedBytes,
            totalSegments = totalSegments,
            quality = qualityTag,
            language = languageTag
        )
    }

    /**
     * Downloads a direct MP4/MKV stream (Way2Movies Server 39/31/42/33, PixelDrain, Cloudflare R2, FSLv2, Pengu) with:
     * - Single-connection HTTP Range byte-offset resume (`Range: bytes=existing-`) with 512 KB buffer (compatible with all signed CDN tokens).
     * - Strict file size validation (>= 512 KB) so 0-byte or error responses are never saved as completed downloads.
     */
    private suspend fun downloadDirectMp4WithResume(
        streamUrl: String,
        headers: Map<String, String>,
        downloadDir: File,
        qualityTag: String,
        languageTag: String,
        isPauseRequested: () -> Boolean,
        onProgress: suspend (downloadedSegments: Int, totalSegments: Int, downloadedBytes: Long, totalBytes: Long, speedFormatted: String) -> Unit
    ): HlsDownloadResult {
        val ext = if (streamUrl.lowercase().contains(".mkv")) "mkv" else "mp4"
        val targetFile = File(downloadDir, "video.$ext")
        val partFile = File(downloadDir, "video.$ext.part")

        if (targetFile.exists() && targetFile.isFile && targetFile.length() >= 512L * 1024L) {
            val len = targetFile.length()
            onProgress(100, 100, len, len, "Completed")
            return HlsDownloadResult(
                localM3u8Path = targetFile.absolutePath,
                localDirPath = downloadDir.absolutePath,
                totalBytes = len,
                totalSegments = 100,
                quality = qualityTag,
                language = languageTag
            )
        } else if (targetFile.exists() && targetFile.length() < 512L * 1024L) {
            targetFile.delete()
        }

        var lastReconnectError: Exception? = null
        var finishedStream = false

        for (reconnectAttempt in 0..MAX_DIRECT_RECONNECTS) {
            coroutineContext.ensureActive()
            if (isPauseRequested()) {
                throw DownloadPausedException()
            }

            var existingBytes = if (partFile.exists() && partFile.isFile) partFile.length() else 0L
            val reqBuilder = Request.Builder().url(streamUrl)
            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
            if (existingBytes > 0L) {
                reqBuilder.addHeader("Range", "bytes=$existingBytes-")
            }

            try {
                httpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        if (response.code == 416 && existingBytes >= 512L * 1024L) {
                            partFile.renameTo(targetFile)
                            val len = targetFile.length()
                            return HlsDownloadResult(
                                localM3u8Path = targetFile.absolutePath,
                                localDirPath = downloadDir.absolutePath,
                                totalBytes = len,
                                totalSegments = 100,
                                quality = qualityTag,
                                language = languageTag
                            )
                        }
                        throw IOException("HTTP ${response.code} downloading direct stream")
                    }

                    val isPartial = response.code == 206
                    if (!isPartial && existingBytes > 0L) {
                        existingBytes = 0L
                        partFile.delete()
                    }

                    val body = response.body ?: throw IOException("Empty stream response body")
                    val contentLength = body.contentLength()
                    val totalExpectedBytes = if (contentLength > 0L) {
                        if (isPartial) existingBytes + contentLength else contentLength
                    } else {
                        -1L
                    }

                    var downloadedBytes = existingBytes
                    var speedTimer = System.currentTimeMillis()
                    var speedBytes = 0L
                    var currentSpeedStr = "0.0 MB/s"
                    var lastProgressEmitTime = 0L

                    RandomAccessFile(partFile, "rw").use { raf ->
                        if (isPartial && existingBytes > 0L) {
                            raf.seek(existingBytes)
                        } else {
                            raf.setLength(0L)
                        }

                        val buffer = ByteArray(256 * 1024)
                        val input = body.byteStream()

                        while (true) {
                            coroutineContext.ensureActive()
                            if (isPauseRequested()) {
                                throw DownloadPausedException()
                            }

                            val read = input.read(buffer)
                            if (read == -1) break

                            raf.write(buffer, 0, read)
                            downloadedBytes += read
                            speedBytes += read

                            val now = System.currentTimeMillis()
                            val delta = now - speedTimer
                            if (delta >= 650L) {
                                val bytesPerSec = (speedBytes * 1000.0) / delta
                                val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
                                currentSpeedStr = String.format(Locale.US, "%.1f MB/s", mbPerSec)
                                speedTimer = now
                                speedBytes = 0L
                            }

                            if (now - lastProgressEmitTime >= 280L) {
                                lastProgressEmitTime = now
                                checkAvailableStorage()
                                val percent = if (totalExpectedBytes > 0L) {
                                    ((downloadedBytes * 100L) / totalExpectedBytes).toInt().coerceIn(1, 99)
                                } else {
                                    ((downloadedBytes * 100L) / (350L * 1024L * 1024L)).toInt().coerceIn(1, 95)
                                }
                                onProgress(
                                    percent,
                                    100,
                                    downloadedBytes,
                                    totalExpectedBytes.coerceAtLeast(0L),
                                    currentSpeedStr
                                )
                            }
                        }
                    }

                    // Verify we received the full expected payload before marking finished
                    if (totalExpectedBytes > 0L && downloadedBytes < totalExpectedBytes) {
                        throw IOException("Connection interrupted at $downloadedBytes / $totalExpectedBytes bytes")
                    }
                    finishedStream = true
                }
                if (finishedStream) break
            } catch (e: Exception) {
                if (e is DownloadPausedException || e is kotlinx.coroutines.CancellationException || e is StorageFullException) {
                    throw e
                }
                lastReconnectError = e
                val msg = e.message?.lowercase().orEmpty()
                // Don't burn retries on hard 401/403/404; let caller re-extract fresh link immediately
                if (msg.contains("http 401") || msg.contains("http 403") || msg.contains("http 404") || reconnectAttempt == MAX_DIRECT_RECONNECTS) {
                    throw e
                }
                Log.w(TAG, "Direct download socket hiccup (attempt ${reconnectAttempt + 1}/$MAX_DIRECT_RECONNECTS): ${e.message}. Auto-resuming from byte ${partFile.length()}...")
                kotlinx.coroutines.delay(1500L * (reconnectAttempt + 1))
            }
        }

        if (!finishedStream && lastReconnectError != null) {
            throw lastReconnectError
        }

        val partLen = if (partFile.exists()) partFile.length() else 0L
        if (partLen < 512L * 1024L) {
            partFile.delete()
            targetFile.delete()
            throw IOException("Stream returned invalid or empty video data ($partLen bytes)")
        }

        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }

        val finalSize = targetFile.length()
        if (finalSize < 512L * 1024L) {
            targetFile.delete()
            throw IOException("Downloaded file is incomplete ($finalSize bytes)")
        }

        onProgress(100, 100, finalSize, finalSize, "Completed")

        return HlsDownloadResult(
            localM3u8Path = targetFile.absolutePath,
            localDirPath = downloadDir.absolutePath,
            totalBytes = finalSize,
            totalSegments = 100,
            quality = qualityTag,
            language = languageTag
        )
    }

    /**
     * Resolves a `tmdb://movie/<id>` or `tmdb://tv/<id>/<season>/<episode>` URI via DirectStreamResolver,
     * prioritizing `downloadLinks` (direct MP4/MKV on PixelDrain, Cloudflare R2, FSLv2) for fast downloading.
     */
    private suspend fun resolveFromTmdbUri(
        tmdbUri: String,
        title: String,
        seasonNumber: Int,
        episodeNumber: Int,
        targetQuality: String,
        targetLanguage: String,
        excludeUrl: String = ""
    ): ExtractResult? {
        val cleaned = tmdbUri.removePrefix("tmdb://")
        val parts = cleaned.split("/")
        val mediaType = parts.getOrNull(0) ?: "movie"
        val tmdbId = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val isMovie = mediaType.equals("movie", ignoreCase = true)
        val isAnime = mediaType.equals("anime", ignoreCase = true)

        val extracted = DirectStreamResolver.resolve(
            context = context,
            tmdbId = tmdbId,
            title = title,
            isMovie = isMovie,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            isAnime = isAnime,
            preferredAudio = if (targetLanguage.contains("en", ignoreCase = true) || targetLanguage.contains("orig", ignoreCase = true)) "en" else "hi"
        ) ?: return null

        val rawPool = (extracted.downloadLinks + extracted.streamLinks).distinctBy { it.url }
        val candidatePool = if (excludeUrl.isNotBlank()) {
            rawPool.filter { it.url != excludeUrl }.ifEmpty { rawPool }
        } else {
            rawPool
        }

        val matchingLink = candidatePool.firstOrNull {
            it.quality.contains(targetQuality, ignoreCase = true) &&
                it.audio.contains(targetLanguage, ignoreCase = true)
        } ?: candidatePool.firstOrNull {
            it.quality.contains(targetQuality, ignoreCase = true)
        } ?: candidatePool.firstOrNull {
            it.audio.contains(targetLanguage, ignoreCase = true)
        } ?: candidatePool.firstOrNull()

        return if (matchingLink != null) {
            extracted.copy(
                url = matchingLink.url,
                headers = matchingLink.headers.ifEmpty { extracted.headers },
                subtitleTracks = matchingLink.subtitles.ifEmpty { extracted.subtitleTracks }
            )
        } else {
            extracted
        }
    }

    private fun isStreamHls(url: String, headers: Map<String, String>): Boolean {
        val lower = url.lowercase()
        // Check explicit HLS indicators FIRST (even if proxied via workers.dev)
        if (lower.contains(".m3u8") || lower.contains("/resolve/cj/")) {
            return true
        }
        if (lower.contains(".mp4") ||
            lower.contains(".mkv") ||
            lower.contains("pixeldrain") ||
            lower.contains("r2.cloudflarestorage") ||
            lower.contains("r2.dev") ||
            lower.contains("workers.dev") ||
            lower.contains("fsl") ||
            lower.contains("polgen") ||
            lower.contains("hakunaymatata")
        ) {
            return false
        }
        if (lower.contains("playlist") || lower.contains("master")) {
            return true
        }
        return try {
            val reqBuilder = Request.Builder().url(url).addHeader("Range", "bytes=0-128")
            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val ct = resp.header("Content-Type")?.lowercase().orEmpty()
                if (ct.contains("mpegurl") || ct.contains("m3u8")) return true
                if (ct.contains("video/") || ct.contains("octet-stream") || ct.contains("matroska")) return false
                val peek = resp.body?.string().orEmpty()
                peek.trimStart().startsWith("#EXTM3U")
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun downloadOfflineSubtitles(
        downloadDir: File,
        subtitles: List<ExtractedSubtitleTrack>,
        headers: Map<String, String>
    ) {
        val savedSubsArray = JSONArray()
        subtitles.take(10).forEachIndexed { idx, sub ->
            try {
                val ext = if (sub.url.lowercase().contains(".srt")) "srt" else "vtt"
                val safeLang = sub.lang.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "sub_$idx" }
                val localSubFile = File(downloadDir, "sub_${idx}_$safeLang.$ext")
                if (!localSubFile.exists() || localSubFile.length() == 0L) {
                    val reqBuilder = Request.Builder().url(sub.url)
                    headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val content = resp.body?.bytes()
                            if (content != null && content.isNotEmpty()) {
                                localSubFile.writeBytes(content)
                            }
                        }
                    }
                }
                if (localSubFile.exists() && localSubFile.length() > 0L) {
                    val obj = JSONObject().apply {
                        put("lang", sub.lang)
                        put("path", localSubFile.absolutePath)
                        put("isDefault", sub.isDefault || idx == 0)
                    }
                    savedSubsArray.put(obj)
                }
            } catch (_: Exception) {}
        }
        if (savedSubsArray.length() > 0) {
            try {
                File(downloadDir, SUBTITLES_FILE_NAME).writeText(savedSubsArray.toString())
            } catch (_: Exception) {}
        }
    }

    private fun saveRequestMeta(
        metaFile: File,
        pageUrl: String,
        directStreamUrl: String,
        headers: Map<String, String>,
        subtitles: List<ExtractedSubtitleTrack>
    ) {
        try {
            val headersObj = JSONObject()
            headers.forEach { (k, v) -> headersObj.put(k, v) }

            val subsArr = JSONArray()
            subtitles.forEach { sub ->
                subsArr.put(
                    JSONObject().apply {
                        put("lang", sub.lang)
                        put("url", sub.url)
                        put("isDefault", sub.isDefault)
                    }
                )
            }

            val root = JSONObject().apply {
                put("pageUrl", pageUrl)
                put("directStreamUrl", directStreamUrl)
                put("headersJson", headersObj.toString())
                put("subtitlesJson", subsArr.toString())
            }
            metaFile.writeText(root.toString())
        } catch (_: Exception) {}
    }

    private fun parseHeadersJson(jsonStr: String): Map<String, String> {
        if (jsonStr.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(jsonStr)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k, "")
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun parseSubtitlesJson(jsonStr: String): List<ExtractedSubtitleTrack> {
        if (jsonStr.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<ExtractedSubtitleTrack>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                if (url.isNotBlank()) {
                    list.add(
                        ExtractedSubtitleTrack(
                            lang = obj.optString("lang", "English"),
                            url = url,
                            isDefault = obj.optBoolean("isDefault", i == 0)
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadProgressJson(file: File): MutableSet<String> {
        if (!file.exists()) return mutableSetOf()
        return try {
            val json = JSONObject(file.readText())
            val set = mutableSetOf<String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (json.optBoolean(key, false)) {
                    set.add(key)
                }
            }
            set
        } catch (_: Exception) {
            mutableSetOf()
        }
    }

    private fun saveProgressJson(file: File, completedNames: Set<String>) {
        try {
            val json = JSONObject()
            for (name in completedNames) {
                json.put(name, true)
            }
            file.writeText(json.toString())
        } catch (_: Exception) {}
    }

    private fun parseSegmentsAndBuildLocalM3u8(
        variantUrl: String,
        content: String,
        filePrefix: String
    ): Pair<List<String>, String> {
        val segmentUrls = mutableListOf<String>()
        val localLines = mutableListOf<String>()
        val baseUri = URI(variantUrl)
        var segmentIndex = 0

        for (line in content.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (trimmed.startsWith("#")) {
                localLines.add(trimmed)
            } else {
                val fullUrl = try {
                    baseUri.resolve(trimmed).toString()
                } catch (_: Exception) {
                    trimmed
                }
                segmentUrls.add(fullUrl)

                val localSegmentName = String.format(Locale.US, "${filePrefix}_%04d.ts", segmentIndex)
                localLines.add(localSegmentName)
                segmentIndex++
            }
        }

        if (!localLines.contains("#EXT-X-ENDLIST")) {
            localLines.add("#EXT-X-ENDLIST")
        }

        return Pair(segmentUrls, localLines.joinToString("\n"))
    }

    private suspend fun downloadSegmentWithRetry(
        url: String,
        destination: File,
        headers: Map<String, String>,
        retries: Int,
        isPauseRequested: () -> Boolean = { false }
    ): Long {
        var lastException: Exception? = null
        val tempFile = File(destination.parentFile, "${destination.name}.tmp")

        for (attempt in 0..retries) {
            coroutineContext.ensureActive()
            if (isPauseRequested()) {
                throw DownloadPausedException()
            }
            try {
                val requestBuilder = Request.Builder().url(url)
                headers.forEach { (key, value) ->
                    requestBuilder.addHeader(key, value)
                }

                httpClient.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP error ${response.code} downloading segment")
                    }
                    val body = response.body ?: throw IOException("Empty response body for segment")

                    FileOutputStream(tempFile).use { output ->
                        body.byteStream().use { input ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                        output.flush()
                    }
                }

                if (tempFile.length() == 0L) {
                    tempFile.delete()
                    throw IOException("Downloaded segment is 0 bytes")
                }

                if (destination.exists()) {
                    destination.delete()
                }
                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }

                return destination.length()
            } catch (e: Exception) {
                if (e is DownloadPausedException || e is kotlinx.coroutines.CancellationException) {
                    tempFile.delete()
                    throw e
                }
                lastException = e
                tempFile.delete()
                val msgLower = e.message?.lowercase().orEmpty()
                // If token expired (401/403/410), fail fast after 1 retry so caller can refresh the HLS link!
                val isAuthExpired = msgLower.contains("401") || msgLower.contains("403") || msgLower.contains("410")
                if (attempt == retries || (isAuthExpired && attempt >= 1)) {
                    throw (lastException ?: e)
                }
                val backoffMs = (1200L * (attempt + 1)).coerceAtMost(8000L)
                kotlinx.coroutines.delay(backoffMs)
            }
        }

        throw (lastException ?: IOException("Failed to download segment after retries"))
    }

    private fun fetchString(url: String, headers: Map<String, String>): String {
        val requestBuilder = Request.Builder().url(url)
        headers.forEach { (key, value) ->
            requestBuilder.addHeader(key, value)
        }
        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} fetching from $url")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun checkAvailableStorage() {
        try {
            val stat = StatFs(context.filesDir.absolutePath)
            val availableBytes = stat.availableBytes
            if (availableBytes < MIN_STORAGE_RESERVE_BYTES) {
                throw StorageFullException("Storage space is critically low (< 50 MB available).")
            }
        } catch (e: StorageFullException) {
            throw e
        } catch (_: Exception) {}
    }
}
