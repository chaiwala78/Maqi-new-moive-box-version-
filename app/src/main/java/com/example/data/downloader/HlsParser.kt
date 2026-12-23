package com.example.data.downloader

import android.util.Log
import com.example.data.extractor.ExtractResult
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AudioTrackInfo(
    val groupId: String,
    val name: String,
    val language: String?,
    val uri: String? // Null if muxed directly with video
)

data class VideoQualityVariant(
    val height: Int,
    val bandwidth: Long,
    val resolution: String,
    val uri: String,
    val estimatedSizeMb: Double,
    val audioGroupId: String?
)

data class MasterPlaylistInfo(
    val masterUrl: String,
    val headers: Map<String, String>,
    val audioTracks: List<AudioTrackInfo>,
    val videoVariants: List<VideoQualityVariant>,
    val isMaster: Boolean
)

/**
 * Parses HLS Master and Media playlists to extract audio tracks (#EXT-X-MEDIA:TYPE=AUDIO)
 * and video quality variants (#EXT-X-STREAM-INF) with estimated file sizes.
 */
object HlsParser {

    private const val TAG = "DownloadDebug"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /**
     * Resolves the master m3u8 playlist and parses available audio tracks and quality variants.
     */
    fun parseMasterPlaylist(extractResult: ExtractResult, estimatedDurationSeconds: Long = 1440L): MasterPlaylistInfo {
        Log.d(TAG, "Parsing playlist from URL: ${extractResult.url}")
        val masterContent = fetchString(extractResult.url, extractResult.headers)
        val baseUri = URI(extractResult.url)

        val audioTracks = mutableListOf<AudioTrackInfo>()
        val videoVariants = mutableListOf<VideoQualityVariant>()

        if (masterContent.contains("#EXT-X-STREAM-INF") || masterContent.contains("#EXT-X-MEDIA:TYPE=AUDIO")) {
            val lines = masterContent.lines()
            var currentStreamInf: String? = null

            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                // Parse Audio tracks: #EXT-X-MEDIA:TYPE=AUDIO,...
                if (trimmed.startsWith("#EXT-X-MEDIA:TYPE=AUDIO")) {
                    val groupId = extractAttribute(trimmed, "GROUP-ID") ?: "audio"
                    val name = extractAttribute(trimmed, "NAME") ?: "Default"
                    val language = extractAttribute(trimmed, "LANGUAGE") ?: name
                    val uriAttr = extractAttribute(trimmed, "URI")
                    val resolvedUri = uriAttr?.let {
                        try { baseUri.resolve(it).toString() } catch (_: Exception) { it }
                    }

                    // Avoid duplicate audio names
                    if (audioTracks.none { it.name.equals(name, ignoreCase = true) }) {
                        audioTracks.add(
                            AudioTrackInfo(
                                groupId = groupId,
                                name = name,
                                language = language,
                                uri = resolvedUri
                            )
                        )
                    }
                }

                // Parse Video stream variants
                if (trimmed.startsWith("#EXT-X-STREAM-INF")) {
                    currentStreamInf = trimmed
                } else if (currentStreamInf != null && !trimmed.startsWith("#")) {
                    val bandwidth = extractLongAttribute(currentStreamInf, "BANDWIDTH") ?: 1_500_000L
                    val resolution = extractAttribute(currentStreamInf, "RESOLUTION") ?: ""
                    val audioGroup = extractAttribute(currentStreamInf, "AUDIO")

                    val height = when {
                        resolution.contains("x") -> {
                            val parts = resolution.split("x")
                            parts.getOrNull(1)?.toIntOrNull() ?: calculateHeightFromBandwidth(bandwidth)
                        }
                        else -> calculateHeightFromBandwidth(bandwidth)
                    }

                    val resolvedVariantUri = try {
                        baseUri.resolve(trimmed).toString()
                    } catch (_: Exception) {
                        trimmed
                    }

                    // Estimate size: bandwidth (bits/sec) * duration (sec) / 8 / 1024 / 1024
                    val estimatedSizeMb = (bandwidth.toDouble() * estimatedDurationSeconds) / (8.0 * 1024.0 * 1024.0)
                    val safeSizeMb = estimatedSizeMb.coerceAtLeast(35.0)

                    videoVariants.add(
                        VideoQualityVariant(
                            height = height,
                            bandwidth = bandwidth,
                            resolution = if (resolution.isNotBlank()) resolution else "${height}p",
                            uri = resolvedVariantUri,
                            estimatedSizeMb = safeSizeMb,
                            audioGroupId = audioGroup
                        )
                    )

                    currentStreamInf = null
                }
            }

            // Sort video variants highest quality first
            videoVariants.sortByDescending { it.height }

            // Sort audio tracks so Hindi is always first by default
            audioTracks.sortBy { track ->
                when {
                    track.name.contains("hindi", ignoreCase = true) ||
                        track.name.equals("hi", ignoreCase = true) ||
                        track.name.equals("hin", ignoreCase = true) ||
                        track.language?.startsWith("hi", ignoreCase = true) == true -> 0
                    track.name.contains("japan", ignoreCase = true) ||
                        track.language?.startsWith("ja", ignoreCase = true) == true -> 1
                    track.name.contains("english", ignoreCase = true) ||
                        track.language?.startsWith("en", ignoreCase = true) == true -> 2
                    else -> 3
                }
            }

            Log.d(TAG, "Parsed master playlist: ${videoVariants.size} video variants, ${audioTracks.size} audio tracks.")
            return MasterPlaylistInfo(
                masterUrl = extractResult.url,
                headers = extractResult.headers,
                audioTracks = audioTracks,
                videoVariants = videoVariants,
                isMaster = true
            )
        } else {
            // Already a direct single-variant media playlist
            Log.d(TAG, "Direct media playlist (single quality, muxed audio)")
            val singleVariant = VideoQualityVariant(
                height = 720,
                bandwidth = 2_000_000L,
                resolution = "720p",
                uri = extractResult.url,
                estimatedSizeMb = 180.0,
                audioGroupId = null
            )
            return MasterPlaylistInfo(
                masterUrl = extractResult.url,
                headers = extractResult.headers,
                audioTracks = emptyList(),
                videoVariants = listOf(singleVariant),
                isMaster = false
            )
        }
    }

    private fun calculateHeightFromBandwidth(bandwidth: Long): Int {
        return when {
            bandwidth >= 4_500_000L -> 1080
            bandwidth >= 2_200_000L -> 720
            bandwidth >= 1_100_000L -> 480
            else -> 360
        }
    }

    private fun extractAttribute(tag: String, attribute: String): String? {
        val regex = Regex("""$attribute="?([^",]+)"?""")
        return regex.find(tag)?.groupValues?.get(1)?.trim()
    }

    private fun extractLongAttribute(tag: String, attribute: String): Long? {
        val regex = Regex("""$attribute=(\d+)""")
        return regex.find(tag)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun fetchString(url: String, headers: Map<String, String>): String {
        val requestBuilder = Request.Builder().url(url)
        headers.forEach { (key, value) ->
            requestBuilder.addHeader(key, value)
        }
        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} fetching playlist from $url")
            }
            return response.body?.string().orEmpty()
        }
    }
}
