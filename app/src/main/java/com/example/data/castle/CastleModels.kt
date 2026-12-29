package com.example.data.castle

import com.example.data.extractor.ExtractResult
import com.example.data.extractor.ExtractedStreamLink
import com.example.data.extractor.ExtractedSubtitleTrack

data class CastleSubject(
    val movieId: String,
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val year: String = "",
    val rating: String = "",
    val genres: List<String> = emptyList(),
    val movieType: Int = 2, // 1,3,5 = Series/Anime, 2 = Movie
    val description: String = "",
    val isTvShow: Boolean = movieType in listOf(1, 3, 5),
    val seasonDescription: String = "",
    val updateNumber: Int = 0,
    val languages: List<String> = emptyList()
)

data class CastleSection(
    val title: String,
    val type: String = "CASTLE_SECTION",
    val items: List<CastleSubject> = emptyList(),
    val rowId: String = "",
    val rowType: Int = 1,
    val briefIntroduction: String = "",
    val scheduleMap: LinkedHashMap<String, List<CastleSubject>> = LinkedHashMap()
)

data class CastleCastMember(
    val name: String,
    val role: String = "Actor",
    val avatarUrl: String = ""
)

data class CastleLanguageTrack(
    val languageId: String,
    val name: String,
    val abbreviate: String = ""
)

data class CastleEpisode(
    val episodeId: String,
    val targetMovieId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val stillUrl: String = "",
    val durationLabel: String = "",
    val tracks: List<CastleLanguageTrack> = emptyList()
)

data class CastleSeason(
    val seasonNumber: Int,
    val movieId: String,
    val episodes: List<CastleEpisode> = emptyList()
)

data class CastleDetail(
    val subject: CastleSubject,
    val seasons: List<CastleSeason> = emptyList(),
    val cast: List<CastleCastMember> = emptyList(),
    val languages: List<CastleLanguageTrack> = emptyList(),
    val seasonDescription: String = ""
)

data class CastleStream(
    val quality: String,
    val url: String,
    val resolutionId: Int = 2,
    val headers: Map<String, String> = mapOf("User-Agent" to "okhttp/4.9.0")
) {
    val type: String
        get() = when {
            url.contains(".mpd", ignoreCase = true) -> "dash"
            url.contains(".m3u8", ignoreCase = true) -> "hls"
            else -> "mp4"
        }
}

data class CastleSubtitle(
    val language: String,
    val abbreviate: String = "",
    val url: String
)

data class CastleStreamBundle(
    val streams: List<CastleStream> = emptyList(),
    val subtitles: List<CastleSubtitle> = emptyList(),
    val isPreviewOnly: Boolean = false,
    val permissionDenied: Boolean = false,
    val errorMessage: String? = null
) {
    fun toExtractResult(audioLabel: String = "Original"): ExtractResult? {
        if (permissionDenied || isPreviewOnly) return null
        return buildExtractResult(audioLabel = audioLabel, sourceName = "Castle HD")
    }

    /**
     * Builds a playable [ExtractResult] for a server-returned preview playlist ONLY when
     * explicitly requested by the user. Never returns a stream if `permissionDenied` is true.
     */
    fun toPreviewExtractResult(audioLabel: String = "Original"): ExtractResult? {
        if (permissionDenied || !isPreviewOnly) return null
        return buildExtractResult(audioLabel = audioLabel, sourceName = "Castle Preview")
    }

    private fun buildExtractResult(audioLabel: String, sourceName: String): ExtractResult? {
        val validStreams = streams
            .filter { it.url.startsWith("http") }
            .distinctBy { it.quality }
            .sortedByDescending { stream ->
                when {
                    stream.quality.contains("2160") || stream.quality.contains("4k", ignoreCase = true) -> 2160
                    stream.quality.contains("1080") -> 1080
                    stream.quality.contains("720") -> 720
                    stream.quality.contains("480") -> 480
                    stream.quality.contains("360") -> 360
                    else -> stream.resolutionId * 100
                }
            }
        if (validStreams.isEmpty()) return null

        val preferred = validStreams.first()

        val mappedSubs = subtitles
            .filter { it.url.startsWith("http") }
            .mapIndexed { idx, sub ->
                ExtractedSubtitleTrack(
                    lang = sub.language.ifBlank { sub.abbreviate.uppercase() }.ifBlank { "English" },
                    url = sub.url,
                    isDefault = idx == 0 || sub.abbreviate.equals("en", ignoreCase = true)
                )
            }

        val mappedLinks = validStreams.mapIndexed { idx, stream ->
            val labelPrefix = if (isPreviewOnly) "Castle Preview" else "Castle"
            ExtractedStreamLink(
                id = "castle_${idx}_${stream.quality}",
                name = "$labelPrefix ${stream.quality}",
                quality = stream.quality,
                url = stream.url,
                type = stream.type,
                audio = audioLabel,
                headers = stream.headers
            )
        }

        return ExtractResult(
            url = preferred.url,
            headers = preferred.headers,
            subtitleTracks = mappedSubs,
            streamLinks = mappedLinks,
            downloadLinks = if (isPreviewOnly) emptyList() else mappedLinks,
            sourceName = sourceName
        )
    }
}
