package com.example.data.moviebox

import com.example.data.extractor.ExtractResult
import com.example.data.extractor.ExtractedStreamLink
import com.example.data.extractor.ExtractedSubtitleTrack
import com.squareup.moshi.JsonClass

/**
 * Engine mode for the isolated MovieBox Lab section.
 * - DIRECT_UPSTREAM: Native Kotlin BFF client directly communicating with MovieBox mirrors (zero server cost).
 * - CUSTOM_FASTAPI: Optional self-hosted faisaljs/Moviebox-API FastAPI server URL for side-by-side testing.
 */
enum class MovieBoxEngineMode(val label: String) {
    DIRECT_UPSTREAM("Direct BFF (No Server)"),
    CUSTOM_FASTAPI("Custom FastAPI Server")
}

/**
 * Filter type for MovieBox search & catalog queries.
 */
enum class MovieBoxSubjectType(val code: Int, val label: String) {
    ALL(0, "All"),
    MOVIE(1, "Movies"),
    SERIES(2, "Series")
}

data class MovieBoxSubject(
    val subjectId: String,
    val detailPath: String = "",
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val releaseDate: String = "",
    val rating: String = "",
    val genres: List<String> = emptyList(),
    val subjectType: Int = 1, // 1 = Movie, 2 = TV Series
    val description: String = "",
    val country: String = "",
    val hasResource: Boolean = true,
    val durationSeconds: Int = 0,
    val imdbRatingCount: Int = 0,
    val subtitlesText: String = "",
    val trailerUrl: String = "",
    val trailerCoverUrl: String = "",
    val updateEndStatus: Int = -1, // 1 = Completed, 0 = Ongoing (when updateMaxEp > 0), -1 = Unknown
    val updateMaxEp: Int = 0,
    val updateMaxSe: Int = 0,
    val customArtworkUrl: String = ""
) {
    val isSeries: Boolean get() = subjectType == 2 || subjectType == 7
    val isShortTv: Boolean get() = subjectType == 7
    val year: String get() = releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) } ?: ""
}

data class MovieBoxShelf(
    val id: String,
    val title: String,
    val type: String = "SUBJECTS_MOVIE",
    val items: List<MovieBoxSubject> = emptyList()
)

data class MovieBoxSeason(
    val seasonNumber: Int,
    val maxEpisodes: Int,
    val resolutions: List<Int> = emptyList(),
    val availableEpisodes: List<Int> = emptyList()
)

data class MovieBoxEpisodeMeta(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String = "",
    val thumbnailUrl: String = "",
    val overview: String = ""
)

data class MovieBoxDubVariant(
    val subjectId: String,
    val detailPath: String,
    val language: String
)

@JsonClass(generateAdapter = true)
data class MovieBoxCastMember(
    val name: String,
    val character: String = "",
    val avatarUrl: String = "",
    val staffType: Int = 1, // 1 = Cast/Actor, 2 = Director, 3 = Writer
    val staffId: String = ""
)

data class MovieBoxDetail(
    val subject: MovieBoxSubject,
    val seasons: List<MovieBoxSeason> = emptyList(),
    val dubs: List<MovieBoxDubVariant> = emptyList(),
    val cast: List<MovieBoxCastMember> = emptyList(),
    val crew: List<MovieBoxCastMember> = emptyList(),
    val recommendations: List<MovieBoxSubject> = emptyList(),
    val rawJsonSnippet: String = "",
    val episodeMeta: Map<String, MovieBoxEpisodeMeta> = emptyMap()
)

data class MovieBoxStream(
    val id: String,
    val url: String,
    val quality: String,
    val resolutionInt: Int = 720,
    val format: String = "MP4", // MP4, HLS, DASH
    val sizeBytes: Long = 0L,
    val durationSeconds: Int = 0,
    val codec: String = "",
    val sourceTag: String = "MovieBox",
    val headers: Map<String, String> = emptyMap()
) {
    val isHls: Boolean
        get() = format.equals("HLS", ignoreCase = true) || url.contains(".m3u8", ignoreCase = true)

    val isDash: Boolean
        get() = format.equals("DASH", ignoreCase = true) || url.contains(".mpd", ignoreCase = true)

    val formattedSize: String
        get() = when {
            sizeBytes <= 0L -> ""
            sizeBytes >= 1_073_741_824L -> String.format(java.util.Locale.US, "%.2f GB", sizeBytes / 1_073_741_824.0)
            sizeBytes >= 1_048_576L -> String.format(java.util.Locale.US, "%.0f MB", sizeBytes / 1_048_576.0)
            else -> "${sizeBytes / 1024L} KB"
        }
}

data class MovieBoxSubtitle(
    val id: String,
    val language: String,
    val languageCode: String = "en",
    val url: String,
    val format: String = "srt"
)

data class MovieBoxStreamBundle(
    val streams: List<MovieBoxStream> = emptyList(),
    val subtitles: List<MovieBoxSubtitle> = emptyList(),
    val rawDebugInfo: String = "",
    val errorMessage: String? = null,
    val isLimited: Boolean = false
) {
    /**
     * Converts this bundle into MaQi's standard [ExtractResult] so NativePlayerScreen
     * and DownloadOptionsBottomSheet immediately play/download with all quality variants and subtitles.
     */
    fun toExtractResult(
        selectedStream: MovieBoxStream,
        audioLabel: String = "Hindi / Original",
        isSeries: Boolean = false,
        expectedDurationSeconds: Int = 0
    ): ExtractResult {
        val defaultHeaders = selectedStream.headers.ifEmpty {
            mapOf("Referer" to MovieBoxClient.getActiveReferer())
        }
        val mappedSubs = subtitles.mapIndexed { idx, sub ->
            ExtractedSubtitleTrack(
                lang = sub.language.ifBlank { sub.languageCode.uppercase() },
                url = sub.url,
                isDefault = idx == 0 || sub.languageCode.equals("en", ignoreCase = true)
            )
        }
        fun clipSuffix(stream: MovieBoxStream): String {
            val short = MovieBoxMobileBff.isSuspiciouslyShortMovieStream(
                isSeries = isSeries,
                streamDurationSec = stream.durationSeconds,
                expectedDurationSec = expectedDurationSeconds,
                streamSizeBytes = stream.sizeBytes
            )
            return if (short && stream.durationSeconds >= 60) {
                " • ${stream.durationSeconds / 60}m clip"
            } else if (short) {
                " • preview"
            } else ""
        }
        val mappedAll = streams.map { stream ->
            val streamHeaders = stream.headers.ifEmpty { defaultHeaders }
            val sizePart = if (stream.formattedSize.isNotBlank()) " (${stream.formattedSize})" else ""
            ExtractedStreamLink(
                id = stream.id.ifBlank { "mb_${stream.quality}_${stream.url.hashCode()}" },
                name = "${stream.sourceTag} ${stream.quality}$sizePart${clipSuffix(stream)}",
                quality = stream.quality,
                url = stream.url,
                type = when {
                    stream.isHls -> "hls"
                    stream.isDash -> "dash"
                    else -> "mp4"
                },
                audio = audioLabel,
                headers = streamHeaders,
                subtitles = mappedSubs,
                sizeBytes = stream.sizeBytes,
                sizeLabel = stream.formattedSize,
                codec = stream.codec,
                cdnHost = "MaQi CDN",
                isDownloadOnly = false
            )
        }
        val selectedClipTag = clipSuffix(selectedStream).replace(" • ", ", ")
        val downloadableOnly = mappedAll.filter {
            !it.type.equals("dash", ignoreCase = true) && !it.url.contains(".mpd", ignoreCase = true)
        }
        return ExtractResult(
            url = selectedStream.url,
            headers = defaultHeaders,
            subtitles = mappedSubs.map { it.url },
            subtitleTracks = mappedSubs,
            streamLinks = mappedAll,
            downloadLinks = downloadableOnly.ifEmpty { mappedAll },
            sourceName = "Direct HD (${selectedStream.quality}$selectedClipTag)"
        )
    }
}

data class MovieBoxDiagnosticEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val endpoint: String,
    val statusCode: Int,
    val latencyMs: Long,
    val note: String = ""
)

data class MovieBoxSessionStatus(
    val mode: MovieBoxEngineMode = MovieBoxEngineMode.DIRECT_UPSTREAM,
    val activeHost: String = "",
    val customFastApiUrl: String = "",
    val hasGuestSession: Boolean = false,
    val sessionPreview: String = "Acquiring guest session...",
    val lastLatencyMs: Long = 0L,
    val isHealthy: Boolean = false,
    val lastError: String? = null,
    val recentLogs: List<MovieBoxDiagnosticEntry> = emptyList()
)
