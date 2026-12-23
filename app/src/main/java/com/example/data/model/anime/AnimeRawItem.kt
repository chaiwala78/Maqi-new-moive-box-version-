package com.example.data.model.anime

import com.example.data.api.TmdbEpisode
import com.example.data.api.TmdbSeason
import com.example.data.model.Anime
import com.example.data.model.AnimeTitle
import com.example.data.model.CoverImage
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * AnimeRawItem and AnimeRawEpisode models for Anime data.
 * Structured for Worker and dynamic JSON serialization.
 */
@JsonClass(generateAdapter = true)
data class AnimeRawItem(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "type") val type: String? = "Series",
    @Json(name = "img") val img: String? = null,
    @Json(name = "banner") val banner: String? = null,
    @Json(name = "mobileBanner") val mobileBanner: String? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "quality") val quality: String? = null,
    @Json(name = "subtitle") val subtitle: String? = null,
    @Json(name = "dubbedBy") val dubbedBy: String? = null,
    @Json(name = "section") val section: String? = null,
    @Json(name = "inSlider") val inSlider: Boolean? = false,
    @Json(name = "langs") val langs: String? = null,
    @Json(name = "genres") val genres: String? = null,
    @Json(name = "seasonsData") val seasonsData: Map<String, List<AnimeRawEpisode>>? = null
)

@JsonClass(generateAdapter = true)
data class AnimeRawEpisode(
    @Json(name = "epNum") val epNum: Int = 1,
    @Json(name = "server1") val server1: String? = null,
    @Json(name = "server2") val server2: String? = null,
    @Json(name = "server3") val server3: String? = null,
    @Json(name = "server4") val server4: String? = null,
    @Json(name = "server5") val server5: String? = null
) {
    /**
     * Returns the first non-empty streaming server URL available for this episode
     */
    val activeStreamUrl: String?
        get() = server1?.takeIf { it.isNotBlank() }
            ?: server2?.takeIf { it.isNotBlank() }
            ?: server3?.takeIf { it.isNotBlank() }
            ?: server4?.takeIf { it.isNotBlank() }
            ?: server5?.takeIf { it.isNotBlank() }
}

/**
 * Extension mapper to transform AnimeRawItem into the domain Anime model
 * ensuring zero TMDB dependency for Anime.
 */
fun AnimeRawItem.toDomainAnime(): Anime {
    // Generate a stable positive integer ID (< 10_000_000) from the raw String ID (e.g. "anime_1788167253377")
    // Keeping it < 10_000_000 ensures compatibility with legacy TMDB movie ID thresholds (>= 10_000_000)
    val stableIntId = ((id.hashCode() and 0x7FFFFFFF) % 8_000_000) + 100_000

    // Parse score from e.g. "7.92/10" or "8.5/10" to integer out of 100 (e.g. 79, 85)
    val parsedScore = try {
        val scorePart = rating?.substringBefore("/")?.trim()
        val num = scorePart?.toFloatOrNull()
        if (num != null) (num * 10).toInt().coerceIn(10, 100) else null
    } catch (_: Exception) {
        null
    }

    val parsedYear = try {
        val regex = Regex("\\((19\\d\\d|20[0-2][0-9])\\)")
        regex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
    } catch (_: Exception) {
        null
    }

    val isMovie = type?.equals("Movie", ignoreCase = true) == true
    val image = img?.takeIf { it.isNotBlank() } ?: banner ?: ""
    val landscapeBanner = banner?.takeIf { it.isNotBlank() } ?: mobileBanner ?: img

    // Compute total episode count from seasonsData
    val totalEpisodes = if (isMovie) {
        1
    } else {
        val total = seasonsData?.values?.sumOf { it.size } ?: 0
        if (total > 0) total else 12
    }

    // Split genres
    val genreList = genres?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
        ?: listOf("Animation")

    // Map seasonsData to TmdbSeason objects for UI season dropdown compatibility
    val seasonsList = if (isMovie) {
        listOf(
            TmdbSeason(
                id = 1,
                name = "Movie",
                season_number = 1,
                episode_count = 1,
                poster_path = image
            )
        )
    } else if (!seasonsData.isNullOrEmpty()) {
        seasonsData.keys.mapNotNull { sKey ->
            val sNum = sKey.toIntOrNull() ?: 1
            val epCount = seasonsData[sKey]?.size ?: 0
            TmdbSeason(
                id = sNum,
                name = "Season $sNum",
                season_number = sNum,
                episode_count = epCount,
                poster_path = image
            )
        }.sortedBy { it.season_number }
    } else {
        listOf(
            TmdbSeason(
                id = 1,
                name = "Season 1",
                season_number = 1,
                episode_count = totalEpisodes,
                poster_path = image
            )
        )
    }

    return Anime(
        id = stableIntId,
        title = AnimeTitle(
            english = title,
            romaji = title,
            native = title
        ),
        coverImage = CoverImage(
            large = image,
            extraLarge = image
        ),
        bannerImage = landscapeBanner,
        description = synopsis,
        seasonYear = parsedYear,
        episodes = totalEpisodes,
        duration = if (isMovie) 105 else 24,
        averageScore = parsedScore,
        genres = genreList,
        status = if (isMovie) "movie" else "releasing",
        type = type ?: if (isMovie) "Movie" else "Series",
        seasons = seasonsList,
        originalLanguage = if (langs?.contains("Hindi", ignoreCase = true) == true || dubbedBy?.isNotBlank() == true) "hi" else "ja",
        releaseDate = null,
        originCountry = listOf("JP"),
        isAdultContent = false,
        cast = emptyList(),
        crew = emptyList(),
        rawId = id,
        rawQuality = quality,
        rawSubtitle = subtitle,
        rawDubbedBy = dubbedBy,
        seasonsData = seasonsData
    )
}
