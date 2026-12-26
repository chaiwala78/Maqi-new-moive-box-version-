package com.example.data.castle

import android.content.Context
import android.content.SharedPreferences
import com.example.data.api.DynamicHomeSection
import com.example.data.api.TmdbCast
import com.example.data.api.TmdbEpisode
import com.example.data.api.TmdbSeason
import com.example.data.model.Anime
import com.example.data.model.AnimeTitle
import com.example.data.model.CoverImage
import com.example.data.moviebox.MovieBoxDubVariant
import com.example.data.moviebox.MovieBoxHomeFeedData
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Maps Castle catalog entities into MaQi's existing [Anime], [TmdbSeason], [TmdbEpisode],
 * and [MovieBoxHomeFeedData] models using a disjoint Int ID namespace
 * (`1_900_000_000 .. 2_099_999_999`) so Castle never collides with TMDB or MovieBox IDs.
 */
object CastleCatalogBridge {
    private const val ID_BASE = 1_900_000_000
    private const val ID_RANGE = 199_999_999
    private const val PREFS_NAME = "maqi_castle_subject_index_v1"

    private val subjectRegistry = ConcurrentHashMap<Int, CastleSubject>()
    private val detailRegistry = ConcurrentHashMap<Int, CastleDetail>()
    private val keyToLocalId = ConcurrentHashMap<String, Int>()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun isCastleId(id: Int): Boolean = id in ID_BASE..(ID_BASE + ID_RANGE)

    fun toLocalId(movieId: String, title: String = ""): Int {
        val stableKey = "castle_${movieId.removePrefix("castle_").trim().ifBlank { title.trim() }}"
        keyToLocalId[stableKey]?.let { return it }
        var hash = -0x7ee3623b // FNV-1a 32-bit
        for (ch in stableKey) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        val offset = abs(hash.toLong()) % ID_RANGE.toLong()
        val localId = ID_BASE + offset.toInt()
        keyToLocalId[stableKey] = localId
        return localId
    }

    fun register(subject: CastleSubject): Int {
        val localId = toLocalId(subject.movieId, subject.title)
        val existing = subjectRegistry[localId]
        subjectRegistry[localId] = if (existing == null) subject else existing.copy(
            posterUrl = existing.posterUrl.ifBlank { subject.posterUrl },
            backdropUrl = existing.backdropUrl.ifBlank { subject.backdropUrl },
            year = existing.year.ifBlank { subject.year },
            rating = existing.rating.ifBlank { subject.rating },
            genres = existing.genres.ifEmpty { subject.genres },
            description = existing.description.ifBlank { subject.description }
        )
        return localId
    }

    fun persistSubject(localId: Int, subject: CastleSubject) {
        if (!isCastleId(localId)) return
        subjectRegistry[localId] = subject
        try {
            val json = JSONObject().apply {
                put("mid", subject.movieId)
                put("title", subject.title)
                put("poster", subject.posterUrl)
                put("backdrop", subject.backdropUrl)
                put("year", subject.year)
                put("rating", subject.rating)
                put("type", subject.movieType)
                put("desc", subject.description.take(400))
                put("genres", JSONArray(subject.genres))
            }.toString()
            prefs?.edit()?.putString("c_$localId", json)?.apply()
        } catch (_: Exception) {
        }
    }

    fun resolve(localId: Int): CastleSubject? {
        subjectRegistry[localId]?.let { return it }
        if (!isCastleId(localId)) return null
        val raw = prefs?.getString("c_$localId", null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotBlank()) add(g)
                    }
                }
            }
            CastleSubject(
                movieId = obj.optString("mid"),
                title = obj.optString("title"),
                posterUrl = obj.optString("poster"),
                backdropUrl = obj.optString("backdrop"),
                year = obj.optString("year"),
                rating = obj.optString("rating"),
                genres = genres,
                movieType = obj.optInt("type", 2),
                description = obj.optString("desc")
            ).also {
                if (it.movieId.isNotBlank()) subjectRegistry[localId] = it
            }
        } catch (_: Exception) {
            null
        }
    }

    fun cacheDetail(localId: Int, detail: CastleDetail) {
        if (!isCastleId(localId)) return
        detailRegistry[localId] = detail
        subjectRegistry[localId] = detail.subject
    }

    fun resolveDetail(localId: Int): CastleDetail? = detailRegistry[localId]

    fun registerAllFromCached(items: List<Anime>) {
        items.forEach { anime ->
            if (!isCastleId(anime.id)) return@forEach
            val mid = anime.rawId?.removePrefix("castle_").orEmpty().ifBlank { return@forEach }
            if (!subjectRegistry.containsKey(anime.id)) {
                subjectRegistry[anime.id] = CastleSubject(
                    movieId = mid,
                    title = anime.displayTitle,
                    posterUrl = anime.coverImage.displayImage,
                    backdropUrl = anime.bannerImage.orEmpty(),
                    year = anime.seasonYear?.toString().orEmpty(),
                    rating = anime.averageScore?.let { String.format(java.util.Locale.US, "%.1f", it / 10.0) }.orEmpty(),
                    genres = anime.genres.orEmpty(),
                    movieType = if (anime.status.equals("MOVIE", ignoreCase = true)) 2 else 1,
                    description = anime.description.orEmpty()
                )
            }
        }
    }

    fun CastleSubject.toAnime(): Anime {
        val localId = register(this)
        val scoreInt = rating.toDoubleOrNull()?.let { (it * 10.0).toInt().coerceIn(0, 100) }
        val yearInt = year.take(4).toIntOrNull()
        val typeLabel = if (isTvShow) "SERIES" else "MOVIE"
        return Anime(
            id = localId,
            rawId = "castle_$movieId",
            title = AnimeTitle(english = title, romaji = title, native = title),
            coverImage = CoverImage(
                extraLarge = posterUrl.ifBlank { backdropUrl },
                large = posterUrl.ifBlank { backdropUrl }
            ),
            bannerImage = backdropUrl.ifBlank { posterUrl },
            description = description.ifBlank { null },
            seasonYear = yearInt,
            episodes = null,
            duration = null,
            averageScore = scoreInt,
            genres = genres.ifEmpty { null },
            status = typeLabel,
            type = typeLabel,
            badge = "Castle"
        )
    }

    fun CastleDetail.toDetailedAnime(localId: Int): Anime {
        val base = subject.toAnime().copy(id = localId)
        val mappedSeasons = if (subject.isTvShow) {
            seasons.map { s ->
                TmdbSeason(
                    id = s.seasonNumber,
                    season_number = s.seasonNumber,
                    name = "Season ${s.seasonNumber}",
                    episode_count = s.episodes.size.coerceAtLeast(1),
                    poster_path = subject.posterUrl.ifBlank { null }
                )
            }.ifEmpty {
                listOf(TmdbSeason(id = 1, season_number = 1, name = "Season 1", episode_count = 1, poster_path = subject.posterUrl.ifBlank { null }))
            }
        } else null
        val mappedCast = cast.mapIndexed { idx, c ->
            TmdbCast(
                id = idx + 1,
                name = c.name,
                character = c.role,
                profile_path = c.avatarUrl.ifBlank { null }
            )
        }
        return base.copy(
            seasons = mappedSeasons,
            episodes = mappedSeasons?.firstOrNull()?.episode_count,
            cast = mappedCast.ifEmpty { null },
            description = subject.description.ifBlank { seasonDescription }.ifBlank { null }
        )
    }

    fun toDubVariants(detail: CastleDetail): List<MovieBoxDubVariant> =
        detail.languages.map { lang ->
            MovieBoxDubVariant(
                subjectId = "castle_lang_${lang.languageId}",
                detailPath = detail.subject.movieId,
                language = lang.name
            )
        }

    fun buildSeasonEpisodes(detail: CastleDetail, seasonNumber: Int, episodesOverride: List<CastleEpisode> = emptyList()): List<TmdbEpisode> {
        val eps = episodesOverride.ifEmpty {
            detail.seasons.firstOrNull { it.seasonNumber == seasonNumber }?.episodes.orEmpty()
        }
        val fallbackStill = detail.subject.backdropUrl.ifBlank { detail.subject.posterUrl }.ifBlank { null }
        return eps.map { ep ->
            TmdbEpisode(
                id = (seasonNumber * 10000) + ep.episodeNumber,
                episode_number = ep.episodeNumber,
                name = ep.title.ifBlank { "Episode ${ep.episodeNumber}" },
                overview = "",
                still_path = ep.stillUrl.ifBlank { fallbackStill }
            )
        }
    }

    data class CastleScheduleItem(
        val anime: Anime,
        val seasonLabel: String = "",
        val updatedEpisode: Int = 0,
        val languages: List<String> = emptyList()
    )

    data class CastleScheduleDay(
        val dayLabel: String,
        val items: List<CastleScheduleItem>
    )

    data class CastleAnimeFeedData(
        val heroItems: List<Anime>,
        val tabbedRankings: LinkedHashMap<String, List<Anime>>,
        val categories: LinkedHashMap<String, List<Anime>>,
        val trendingAnime: List<Anime>,
        val popularAnime: List<Anime>,
        val allAnimation: List<Anime>,
        val scheduleTitle: String = "Anime Updated Schedule",
        val scheduleSubtitle: String = "",
        val scheduleDays: List<CastleScheduleDay> = emptyList(),
        val scheduleInsertAfterTitle: String = "",
        val rowIds: Map<String, String> = emptyMap()
    )

    /**
     * Maps the official Castle Anime tab feed (`locationId=1069` from `film-api/v2.1.1/category/home2`)
     * directly into native ordered shelves, hero banners, schedule day tabs, and rowId pagination map.
     */
    fun buildAnimeFeedFromSections(sections: List<CastleSection>): CastleAnimeFeedData {
        val hero = sections.firstOrNull { it.type == "BANNER" }?.items.orEmpty()
            .map { it.toAnime() }
            .distinctBy { it.id }

        val shelves = LinkedHashMap<String, List<Anime>>()
        val rowIds = LinkedHashMap<String, String>()
        val allItems = mutableListOf<Anime>()
        var scheduleTitle = "Anime Updated Schedule"
        var scheduleSubtitle = ""
        var scheduleDays = emptyList<CastleScheduleDay>()
        var scheduleInsertAfterTitle = ""

        sections.filter { it.type != "BANNER" }.forEach { sec ->
            if (sec.type == "ANIME_SCHEDULE" && sec.scheduleMap.isNotEmpty()) {
                scheduleTitle = sec.title.ifBlank { "Anime Updated Schedule" }
                scheduleSubtitle = sec.briefIntroduction
                scheduleInsertAfterTitle = shelves.keys.lastOrNull().orEmpty()
                scheduleDays = sec.scheduleMap.entries.mapNotNull { (dayLabel, subjects) ->
                    val mapped = subjects.map { sub ->
                        val a = sub.toAnime()
                        allItems.add(a)
                        CastleScheduleItem(
                            anime = a,
                            seasonLabel = sub.seasonDescription,
                            updatedEpisode = sub.updateNumber,
                            languages = sub.languages
                        )
                    }.distinctBy { it.anime.id }
                    if (mapped.isNotEmpty()) CastleScheduleDay(dayLabel = dayLabel, items = mapped) else null
                }
                return@forEach
            }

            // Skip single-card spotlight duplicates only if empty; keep normal rows with >= 1 item
            val mapped = sec.items.map { it.toAnime() }.distinctBy { it.id }
            if (mapped.isEmpty()) return@forEach
            if (sec.type == "CASTLE_SPOTLIGHT" && mapped.size < 2) {
                allItems.addAll(mapped)
                return@forEach
            }
            val safeTitle = if (shelves.containsKey(sec.title)) "${sec.title} • Castle" else sec.title
            shelves[safeTitle] = mapped
            if (sec.rowId.isNotBlank()) {
                rowIds[safeTitle] = sec.rowId
            }
            allItems.addAll(mapped)
        }

        val distinctAll = allItems.distinctBy { it.id }
        val trending = shelves.entries.firstOrNull { it.key.contains("Ongoing", ignoreCase = true) }?.value
            ?: shelves.values.firstOrNull().orEmpty()
        val popular = shelves.entries.firstOrNull { it.key.contains("Popular", ignoreCase = true) }?.value
            ?: shelves.entries.elementAtOrNull(1)?.value
            ?: trending
        val effectiveHero = hero.ifEmpty { (trending.take(4) + popular.take(4)).distinctBy { it.id } }.take(8)

        return CastleAnimeFeedData(
            heroItems = effectiveHero,
            tabbedRankings = LinkedHashMap(),
            categories = shelves,
            trendingAnime = trending,
            popularAnime = popular,
            allAnimation = distinctAll,
            scheduleTitle = scheduleTitle,
            scheduleSubtitle = scheduleSubtitle,
            scheduleDays = scheduleDays,
            scheduleInsertAfterTitle = scheduleInsertAfterTitle,
            rowIds = rowIds
        )
    }

    fun buildAnimeFeed(allAnimeSubjects: List<CastleSubject>): CastleAnimeFeedData {
        val allMapped = allAnimeSubjects.map { it.toAnime() }.distinctBy { it.id }
        val topRated = allAnimeSubjects
            .sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            .map { it.toAnime() }
            .distinctBy { it.id }

        fun filterByGenres(vararg keywords: String): List<Anime> =
            allAnimeSubjects.filter { sub ->
                sub.genres.any { g -> keywords.any { kw -> g.contains(kw, ignoreCase = true) } }
            }.map { it.toAnime() }.distinctBy { it.id }

        val action = filterByGenres("action", "adventure")
        val fantasy = filterByGenres("fantasy", "sci-fi", "science fiction", "magic")
        val comedy = filterByGenres("comedy", "slice of life")
        val romance = filterByGenres("romance", "drama")
        val thriller = filterByGenres("thriller", "mystery", "horror", "supernatural")
        val animatedMovies = allMapped.filter { it.isMovie }
        val animeSeries = allMapped.filter { !it.isMovie }

        val rankings = LinkedHashMap<String, List<Anime>>().apply {
            if (allMapped.isNotEmpty()) put("Trending", allMapped.take(18))
            if (topRated.isNotEmpty()) put("Top Rated", topRated.take(18))
            if (action.size >= 3) put("Action", action.take(18))
            if (fantasy.size >= 3) put("Fantasy", fantasy.take(18))
            if (animatedMovies.size >= 3) put("Movies", animatedMovies.take(18))
        }

        val shelves = LinkedHashMap<String, List<Anime>>().apply {
            if (allMapped.isNotEmpty()) put("Trending Anime (Castle)", allMapped.take(24))
            if (topRated.isNotEmpty()) put("Top Rated Anime", topRated.take(24))
            if (action.size >= 3) put("Action & Adventure Anime", action)
            if (fantasy.size >= 3) put("Fantasy & Sci-Fi Anime", fantasy)
            if (comedy.size >= 3) put("Comedy & Slice of Life", comedy)
            if (romance.size >= 3) put("Romance & Drama Anime", romance)
            if (thriller.size >= 3) put("Mystery & Supernatural", thriller)
            if (animatedMovies.size >= 3) put("Animated Movies", animatedMovies)
            if (animeSeries.size >= 3) put("Anime Series", animeSeries)
        }

        val hero = (allMapped.take(5) + topRated.take(5)).distinctBy { it.id }.take(8)
        return CastleAnimeFeedData(
            heroItems = hero,
            tabbedRankings = rankings,
            categories = shelves,
            trendingAnime = allMapped.take(24),
            popularAnime = topRated.ifEmpty { allMapped }.take(24),
            allAnimation = allMapped
        )
    }

    fun buildHomeFeed(
        sections: List<CastleSection>,
        movies: List<CastleSubject>,
        series: List<CastleSubject>,
        animeList: List<CastleSubject>
    ): MovieBoxHomeFeedData {
        val hero = sections.firstOrNull { it.type == "BANNER" }?.items.orEmpty()
            .map { it.toAnime() }
            .distinctBy { it.id }
            .ifEmpty { movies.take(8).map { it.toAnime() } }

        val categories = LinkedHashMap<String, List<Anime>>()
        val dynamicSections = mutableListOf<DynamicHomeSection>()

        val trendingItems = mutableListOf<Anime>()
        sections.filter { it.type != "BANNER" }.forEach { sec ->
            val mapped = sec.items.map { it.toAnime() }.distinctBy { it.id }
            if (mapped.size >= 2) {
                val safeTitle = if (categories.containsKey(sec.title)) "${sec.title} • Castle" else sec.title
                categories[safeTitle] = mapped
                dynamicSections.add(
                    DynamicHomeSection(
                        id = "castle_${safeTitle.hashCode()}",
                        title = safeTitle,
                        endpoint = "castle://section/${safeTitle.hashCode()}",
                        badge = if (safeTitle.contains("Top", ignoreCase = true) || safeTitle.contains("Trending", ignoreCase = true)) "TOP" else "CASTLE",
                        show_crown = safeTitle.contains("Popular", ignoreCase = true) || safeTitle.contains("Trending", ignoreCase = true),
                        card_type = if (safeTitle.contains("Short", ignoreCase = true)) "REEL" else "STANDARD",
                        enabled = true,
                        tab_name = safeTitle.split(" ").take(2).joinToString(" ").take(14),
                        show_in_tabs = true
                    )
                )
                if (trendingItems.size < 30) trendingItems.addAll(mapped.take(12))
            }
        }
        val mappedMovies = movies.map { it.toAnime() }.distinctBy { it.id }
        val mappedSeries = series.map { it.toAnime() }.distinctBy { it.id }
        val mappedAnime = animeList.map { it.toAnime() }.distinctBy { it.id }

        if (mappedMovies.isNotEmpty() && categories.keys.none { it.equals("Popular Movies", ignoreCase = true) }) {
            categories["Popular Movies"] = mappedMovies
        }
        if (mappedSeries.isNotEmpty() && categories.keys.none { it.equals("Popular Series", ignoreCase = true) }) {
            categories["Popular Series"] = mappedSeries
        }
        if (mappedAnime.isNotEmpty() && categories.keys.none { it.contains("Anime", ignoreCase = true) }) {
            categories["Anime"] = mappedAnime
        }

        // Also seed a couple of dynamic sections for the catalog shelves if home rows were sparse
        if (dynamicSections.isEmpty()) {
            listOf("Popular Movies", "Popular Series", "Anime").forEach { key ->
                if (!categories[key].isNullOrEmpty()) {
                    dynamicSections.add(
                        DynamicHomeSection(
                            id = "castle_cat_${key.hashCode()}",
                            title = key,
                            endpoint = "castle://category/$key",
                            badge = "CASTLE",
                            show_crown = true,
                            card_type = "STANDARD",
                            enabled = true,
                            tab_name = key,
                            show_in_tabs = true
                        )
                    )
                }
            }
        }

        return MovieBoxHomeFeedData(
            heroItems = hero,
            trendingHome = trendingItems.distinctBy { it.id }.ifEmpty { mappedMovies.take(20) },
            popularMovies = mappedMovies,
            popularTvShows = mappedSeries,
            sections = dynamicSections,
            categories = categories
        )
    }

    /**
     * Builds Castle-specific sub-tabs for Home's "Top Movies" shelf.
     */
    fun buildMovieSubTabs(
        categories: Map<String, List<Anime>>,
        popularMovies: List<Anime>
    ): LinkedHashMap<String, List<Anime>> {
        fun match(vararg needles: String): List<Anime> =
            needles.firstNotNullOfOrNull { n ->
                categories.entries.firstOrNull { (k, v) -> v.isNotEmpty() && k.contains(n, ignoreCase = true) }?.value
            }.orEmpty()

        return LinkedHashMap<String, List<Anime>>().apply {
            val all = match("Watch Popular Movies", "Popular Movies").ifEmpty { popularMovies }
            if (all.isNotEmpty()) put("Popular", all.take(18))
            val bolly = match("Bollywood")
            if (bolly.isNotEmpty()) put("Bollywood", bolly.take(18))
            val tolly = match("Tollywood", "South")
            if (tolly.isNotEmpty()) put("Tollywood", tolly.take(18))
            val intl = match("International", "Hollywood", "Marvel")
            if (intl.isNotEmpty()) put("Hollywood", intl.take(18))
            val horror = match("Horror", "Thriller")
            if (horror.isNotEmpty()) put("Thriller", horror.take(18))
            val comedy = match("Comedy")
            if (comedy.isNotEmpty()) put("Comedy", comedy.take(18))
            val crime = match("Crime", "Mystery")
            if (crime.isNotEmpty()) put("Crime", crime.take(18))
            if (isEmpty() && popularMovies.isNotEmpty()) {
                put("Popular", popularMovies.take(18))
            }
        }
    }

    /**
     * Builds Castle-specific sub-tabs for Home's "Top Series" shelf.
     */
    fun buildSeriesSubTabs(
        categories: Map<String, List<Anime>>,
        popularSeries: List<Anime>
    ): LinkedHashMap<String, List<Anime>> {
        fun match(vararg needles: String): List<Anime> =
            needles.firstNotNullOfOrNull { n ->
                categories.entries.firstOrNull { (k, v) -> v.isNotEmpty() && k.contains(n, ignoreCase = true) }?.value
            }.orEmpty()

        return LinkedHashMap<String, List<Anime>>().apply {
            val webSeries = match("Popular WebSeries", "Popular Series").ifEmpty { popularSeries }
            if (webSeries.isNotEmpty()) put("Web Series", webSeries.take(18))
            val anime = match("Anime")
            if (anime.isNotEmpty()) put("Anime", anime.take(18))
            val romantic = match("Romantic", "Romance")
            if (romantic.isNotEmpty()) put("Romance", romantic.take(18))
            val fantasy = match("Fantasy", "Adventure")
            if (fantasy.isNotEmpty()) put("Fantasy", fantasy.take(18))
            val reality = match("Reality")
            if (reality.isNotEmpty()) put("Reality", reality.take(18))
            val shortShows = match("Short")
            if (shortShows.isNotEmpty()) put("Shorts", shortShows.take(18))
            if (isEmpty() && popularSeries.isNotEmpty()) {
                put("Web Series", popularSeries.take(18))
            }
        }
    }
}
