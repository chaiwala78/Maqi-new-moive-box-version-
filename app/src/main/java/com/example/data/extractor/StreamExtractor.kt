package com.example.data.extractor

/**
 * Subtitle track extracted from a direct stream provider (e.g., PenguPlay/MovieBox, Way2Movies, JustAnime).
 */
data class ExtractedSubtitleTrack(
    val lang: String,
    val url: String,
    val isDefault: Boolean = false
)

/**
 * Multi-quality or multi-audio direct stream link option extracted from a provider.
 */
data class ExtractedStreamLink(
    val id: String,
    val name: String,
    val quality: String,
    val url: String,
    val type: String = "hls",
    val audio: String = "Hindi",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<ExtractedSubtitleTrack> = emptyList(),
    val sizeBytes: Long = 0L,
    val sizeLabel: String = "",
    val codec: String = "",
    val cdnHost: String = "",
    val isDownloadOnly: Boolean = false
)

/**
 * Result data model containing the extracted streaming URL, request headers,
 * optional sidecar subtitle tracks, multi-quality/multi-audio stream variants,
 * dedicated fast-download direct file links, and optional intro/outro skip intervals.
 */
data class ExtractResult(
    val url: String,
    val headers: Map<String, String>,
    val subtitles: List<String> = emptyList(),
    val subtitleTracks: List<ExtractedSubtitleTrack> = emptyList(),
    val streamLinks: List<ExtractedStreamLink> = emptyList(),
    val downloadLinks: List<ExtractedStreamLink> = emptyList(),
    val introSkip: Pair<Long, Long>? = null,
    val outroSkip: Pair<Long, Long>? = null,
    val sourceName: String = "Direct"
)

/**
 * Common interface for video streaming extractors.
 */
interface StreamExtractor {
    /**
     * Extracts direct media stream URL and necessary HTTP request headers from a given page URL.
     *
     * @param pageUrl The target web page containing the video player.
     * @return [ExtractResult] with direct stream URL and headers, or null on failure/timeout.
     */
    suspend fun extract(pageUrl: String): ExtractResult?
}
