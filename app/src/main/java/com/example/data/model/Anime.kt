package com.example.data.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class TrailerItem(
    val id: String,
    val key: String,
    val name: String,
    val site: String? = "YouTube",
    val type: String? = "Trailer",
    val year: String? = null
)

@JsonClass(generateAdapter = true)
data class Anime(
    val id: Int,
    val title: AnimeTitle,
    val coverImage: CoverImage,
    val bannerImage: String?,
    val description: String?,
    val seasonYear: Int?,
    val episodes: Int?,
    val duration: Int?,
    val averageScore: Int?,
    val genres: List<String>?,
    val status: String?,
    val type: String? = null,
    val seasons: List<com.example.data.api.TmdbSeason>? = null,
    val originalLanguage: String? = null,
    val releaseDate: String? = null,
    val originCountry: List<String>? = null,
    val isAdultContent: Boolean? = null,
    val cast: List<com.example.data.api.TmdbCast>? = null,
    val crew: List<com.example.data.api.TmdbCrew>? = null,
    val tmdbId: Int? = null,
    val rawId: String? = null,
    val rawQuality: String? = null,
    val rawSubtitle: String? = null,
    val rawDubbedBy: String? = null,
    val seasonsData: Map<String, List<com.example.data.model.anime.AnimeRawEpisode>>? = null,
    val trailers: List<TrailerItem>? = null,
    val networks: List<String>? = null,
    val networkCompanies: List<NetworkCompany>? = null,
    val certification: String? = null,
    val statusRaw: String? = null,
    val logoUrl: String? = null,
    val imdbId: String? = null,
    val imdbRating: Double? = null,
    val imdbVoteCount: Int? = null,
    val tmdbRating: Double? = null,
    val malRating: Double? = null,
    val directTrailerUrl: String? = null,
    val trailerThumbUrl: String? = null,
    val isPromo: Boolean = false,
    val promoClickUrl: String? = null,
    val badge: String? = null,
    val customCardImage: String? = null,
    val isShortTv: Boolean = false
) {
    val effectiveTmdbId: Int
        get() {
            if (tmdbId != null && tmdbId > 0) return tmdbId
            if (com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id)) return id
            if (com.example.data.castle.CastleCatalogBridge.isCastleId(id)) return id
            return if (id >= 10_000_000) id - 10_000_000 else id
        }

    val displayTitle: String
        get() = title.english?.takeIf { it.isNotBlank() }
            ?: title.romaji?.takeIf { it.isNotBlank() }
            ?: title.native?.takeIf { it.isNotBlank() }
            ?: "Unknown Title"
    
    val displayStatus: String
        get() = status?.replace("_", " ")?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Unknown"

    val isMovie: Boolean
        get() = when {
            com.example.data.castle.CastleCatalogBridge.isCastleId(id) -> {
                val resolved = com.example.data.castle.CastleCatalogBridge.resolve(id)
                resolved?.let { !it.isTvShow }
                    ?: status.equals("movie", ignoreCase = true)
                    || type.equals("movie", ignoreCase = true)
            }
            com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id) -> {
                val resolved = com.example.data.moviebox.MovieBoxCatalogBridge.resolve(id)
                resolved?.let { !it.isSeries }
                    ?: status.equals("movie", ignoreCase = true)
                    || type.equals("movie", ignoreCase = true)
            }
            !rawId.isNullOrBlank() || seasonsData != null -> status?.lowercase() == "movie"
            else -> status?.lowercase() == "movie" || id >= 10_000_000
        }

    val displayScore: String
        get() = if (averageScore != null) "${averageScore / 10.0}" else "N/A"

    val isHindiDubbed: Boolean
        get() {
            if (originalLanguage?.lowercase() == "hi") return true
            val t = displayTitle.lowercase()
            return t.contains("doraemon") ||
                   t.contains("shin-chan") ||
                   t.contains("shinchan") ||
                   t.contains("ninja hattori") ||
                   t.contains("perman") ||
                   t.contains("kiteretsu") ||
                   t.contains("pokemon") ||
                   t.contains("beyblade") ||
                   t.contains("dragon ball") ||
                   t.contains("naruto") ||
                   t.contains("boruto") ||
                   t.contains("demon slayer") ||
                   t.contains("jujutsu") ||
                   t.contains("my hero academia") ||
                   t.contains("chainsaw") ||
                   t.contains("one piece") ||
                   t.contains("spy x family") ||
                   t.contains("attack on titan") ||
                   t.contains("blue lock") ||
                   t.contains("kaiju") ||
                   t.contains("solo leveling") ||
                   t.contains("death note") ||
                   t.contains("haikyuu") ||
                   t.contains("black clover") ||
                   t.contains("one punch") ||
                   t.contains("hunter x hunter") ||
                   t.contains("mashle") ||
                   t.contains("mob psycho") ||
                   t.contains("hell's paradise") ||
                   t.contains("frieren") ||
                   t.contains("wind breaker")
        }

    fun getCardBadges(): CardBadges {
        val isAnimated = genres?.any { it.equals("Animation", ignoreCase = true) } == true
        val isAdult = genres?.any {
            it.lowercase() in listOf("ecchi", "hentai", "adult", "erotica", "18+")
        } == true || displayTitle.lowercase().contains("overflow")

        val isMovie = status?.lowercase() == "movie"

        val isCartoon = isAnimated && (
            displayTitle.lowercase().contains("doraemon") ||
            displayTitle.lowercase().contains("shin-chan") ||
            displayTitle.lowercase().contains("shinchan") ||
            displayTitle.lowercase().contains("tom & jerry") ||
            displayTitle.lowercase().contains("tom and jerry") ||
            displayTitle.lowercase().contains("mickey") ||
            displayTitle.lowercase().contains("looney tunes") ||
            displayTitle.lowercase().contains("popeye") ||
            displayTitle.lowercase().contains("perman") ||
            displayTitle.lowercase().contains("kiteretsu") ||
            displayTitle.lowercase().contains("ninja hattori") ||
            genres?.any { it.contains("cartoon", ignoreCase = true) } == true
        )

        val contentTypeBadge = when {
            isCartoon -> "CARTOON"
            isAnimated -> {
                if (isMovie) "MOVIE" else "ANIME"
            }
            originalLanguage?.lowercase() == "ko" -> {
                if (isMovie) "K-MOVIE" else "K-DRAMA"
            }
            else -> {
                if (isMovie) {
                    "MOVIE"
                } else {
                    if ((seasonYear ?: 2026) >= 2015) "WEB" else "TV"
                }
            }
        }

        val languageBadge = when {
            originalLanguage?.lowercase() == "ko" -> "KOREAN"
            isHindiDubbed -> "HINDI"
            displayTitle.lowercase().contains("lupin") || displayTitle.lowercase().contains("overflow") || displayTitle.lowercase().contains("sex/life") -> "ENGLISH"
            isAnimated -> "JAP"
            else -> "ENG"
        }

        return CardBadges(
            contentType = contentTypeBadge,
            isAdult = isAdult,
            language = languageBadge
        )
    }
}

@JsonClass(generateAdapter = true)
data class CardBadges(
    val contentType: String,
    val isAdult: Boolean,
    val language: String
)

@JsonClass(generateAdapter = true)
data class AnimeTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null
)

@JsonClass(generateAdapter = true)
data class CoverImage(
    val large: String? = null,
    val extraLarge: String? = null
) {
    val displayImage: String
        get() = extraLarge ?: large ?: ""
}
