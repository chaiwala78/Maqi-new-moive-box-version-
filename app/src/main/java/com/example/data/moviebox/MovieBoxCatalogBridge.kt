package com.example.data.moviebox

import android.content.Context
import android.content.SharedPreferences
import com.example.data.api.DynamicHomeSection
import com.example.data.api.TmdbCast
import com.example.data.api.TmdbEpisode
import com.example.data.api.TmdbSeason
import com.example.data.model.Anime
import com.example.data.model.AnimeTitle
import com.example.data.model.CoverImage
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Aggregated MovieBox Home Feed shaped for MaQi's native Home UI
 * (Hero Carousel, Top 10 3D Ranking Row, Category Card Sliders, and Search discovery).
 */
data class MovieBoxHomeFeedData(
    val heroItems: List<Anime>,
    val trendingHome: List<Anime>,
    val popularMovies: List<Anime>,
    val popularTvShows: List<Anime>,
    val sections: List<DynamicHomeSection>,
    val categories: Map<String, List<Anime>>,
    val seedIndiaSubjects: List<MovieBoxSubject> = emptyList()
)

/**
 * Bridges MovieBox catalog entities ([MovieBoxSubject], [MovieBoxShelf], [MovieBoxDetail]) into
 * MaQi's native [Anime] & [DynamicHomeSection] UI models with a deterministic Int ID namespace
 * (`1_000_000_000 .. 1_899_999_999`) so every Hero Banner, Top 10 card, Slider card,
 * See All item, Search result, Watchlist item, and Continue Watching item opens cleanly in
 * MaQi's original AnimeDetailsScreen & NativePlayerScreen with zero TMDB dependency.
 */
object MovieBoxCatalogBridge {

    private const val ID_BASE = 1_000_000_000
    private const val ID_RANGE = 899_999_999
    private const val PREFS_NAME = "maqi_moviebox_subject_index_v1"

    private val subjectRegistry = ConcurrentHashMap<Int, MovieBoxSubject>()
    private val detailRegistry = ConcurrentHashMap<Int, MovieBoxDetail>()
    private val keyToLocalId = ConcurrentHashMap<String, Int>()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun isMovieBoxId(id: Int): Boolean = id in ID_BASE..(ID_BASE + ID_RANGE)

    fun toLocalId(subjectId: String, detailPath: String = "", title: String = ""): Int {
        val stableKey = subjectId.trim().ifBlank { detailPath.trim() }.ifBlank { title.trim() }
        if (stableKey.isBlank()) return ID_BASE + 1
        keyToLocalId[stableKey]?.let { return it }

        // Deterministic FNV-1a 32-bit hash mapped safely inside [ID_BASE, ID_BASE + ID_RANGE]
        var hash = -0x7ee3623b // 0x811c9dc5
        for (ch in stableKey) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        val offset = abs(hash.toLong()) % ID_RANGE.toLong()
        val localId = ID_BASE + offset.toInt()
        keyToLocalId[stableKey] = localId
        return localId
    }

    fun register(subject: MovieBoxSubject): Int {
        val localId = toLocalId(subject.subjectId, subject.detailPath, subject.title)
        val existing = subjectRegistry[localId]
        if (existing == null) {
            subjectRegistry[localId] = subject
        } else {
            // Merge richer fields (e.g. non-blank backdrop, description, detailPath, genres)
            subjectRegistry[localId] = existing.copy(
                detailPath = existing.detailPath.ifBlank { subject.detailPath },
                posterUrl = existing.posterUrl.ifBlank { subject.posterUrl },
                backdropUrl = existing.backdropUrl.ifBlank { subject.backdropUrl },
                releaseDate = existing.releaseDate.ifBlank { subject.releaseDate },
                rating = existing.rating.ifBlank { subject.rating },
                genres = existing.genres.ifEmpty { subject.genres },
                description = existing.description.ifBlank { subject.description },
                country = existing.country.ifBlank { subject.country },
                durationSeconds = if (existing.durationSeconds > 0) existing.durationSeconds else subject.durationSeconds,
                customArtworkUrl = existing.customArtworkUrl.ifBlank { subject.customArtworkUrl }
            )
        }
        return localId
    }

    fun persistSubject(localId: Int, subject: MovieBoxSubject) {
        if (!isMovieBoxId(localId)) return
        subjectRegistry[localId] = subject
        try {
            val json = JSONObject().apply {
                put("sid", subject.subjectId)
                put("path", subject.detailPath)
                put("title", subject.title)
                put("poster", subject.posterUrl)
                put("backdrop", subject.backdropUrl)
                put("date", subject.releaseDate)
                put("rating", subject.rating)
                put("type", subject.subjectType)
                put("desc", subject.description.take(400))
                put("country", subject.country)
                put("dur", subject.durationSeconds)
                put("genres", JSONArray(subject.genres))
            }.toString()
            prefs?.edit()?.putString("s_$localId", json)?.apply()
        } catch (_: Exception) {}
    }

    fun resolve(localId: Int): MovieBoxSubject? {
        subjectRegistry[localId]?.let { return it }
        if (!isMovieBoxId(localId)) return null
        val savedJson = prefs?.getString("s_$localId", null) ?: return null
        return try {
            val obj = JSONObject(savedJson)
            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotBlank()) add(g)
                    }
                }
            }
            MovieBoxSubject(
                subjectId = obj.optString("sid"),
                detailPath = obj.optString("path"),
                title = obj.optString("title"),
                posterUrl = obj.optString("poster"),
                backdropUrl = obj.optString("backdrop"),
                releaseDate = obj.optString("date"),
                rating = obj.optString("rating"),
                genres = genres,
                subjectType = obj.optInt("type", 1),
                description = obj.optString("desc"),
                country = obj.optString("country"),
                durationSeconds = obj.optInt("dur", 0)
            ).also {
                if (it.subjectId.isNotBlank() || it.detailPath.isNotBlank()) {
                    subjectRegistry[localId] = it
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isShortTvId(localId: Int, anime: Anime? = null): Boolean {
        if (anime?.isShortTv == true) return true
        val resolved = resolve(localId)
        return resolved?.subjectType == 7
    }

    fun cacheDetail(localId: Int, detail: MovieBoxDetail) {
        detailRegistry[localId] = detail
        persistSubject(localId, detail.subject)
        detail.recommendations.forEach { register(it) }
        detail.dubs.forEach { dub ->
            if (dub.subjectId.isNotBlank()) {
                register(
                    detail.subject.copy(
                        subjectId = dub.subjectId,
                        detailPath = dub.detailPath.ifBlank { detail.subject.detailPath }
                    )
                )
            }
        }
    }

    fun resolveDetail(localId: Int): MovieBoxDetail? = detailRegistry[localId]

    /**
     * Converts a full [MovieBoxDetail] into MaQi's rich [Anime] model so the original
     * AnimeDetailsScreen renders real MovieBox metadata, cast, seasons, ratings, and recommendations.
     */
    fun MovieBoxDetail.toDetailedAnime(localId: Int): Anime {
        val base = subject.toAnime()
        val mappedCast = cast
            .filter { it.name.isNotBlank() }
            .mapIndexed { idx, member ->
                TmdbCast(
                    id = idx + 1,
                    name = member.name,
                    character = member.character.ifBlank { "Cast" },
                    profile_path = member.avatarUrl.ifBlank { null }
                )
            }

        val mappedCrew = crew
            .filter { it.name.isNotBlank() }
            .mapIndexed { idx, member ->
                com.example.data.api.TmdbCrew(
                    id = 10_000 + idx + 1,
                    name = member.name,
                    job = member.character.ifBlank { if (member.staffType == 2) "Director" else "Writer" },
                    profile_path = member.avatarUrl.ifBlank { null }
                )
            }

        val mappedSeasons = if (subject.isSeries) {
            seasons.sortedBy { it.seasonNumber }.map { se ->
                TmdbSeason(
                    id = se.seasonNumber,
                    name = "Season ${se.seasonNumber}",
                    season_number = se.seasonNumber,
                    episode_count = se.maxEpisodes.coerceAtLeast(1),
                    poster_path = subject.posterUrl.ifBlank { null }
                )
            }.ifEmpty {
                listOf(
                    TmdbSeason(
                        id = 1,
                        name = "Season 1",
                        season_number = 1,
                        episode_count = 12,
                        poster_path = subject.posterUrl.ifBlank { null }
                    )
                )
            }
        } else null

        val firstSeasonEpCount = if (subject.isSeries) {
            mappedSeasons?.firstOrNull()?.episode_count ?: 12
        } else 1

        val normalizedCountry = subject.country
            .split(",", "/")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { null }

        val maxRes = seasons.flatMap { it.resolutions }.maxOrNull()
        val qualityBadge = when {
            maxRes == null || maxRes <= 0 -> null
            maxRes >= 2160 -> "4K"
            maxRes >= 1080 -> "1080p"
            maxRes >= 720 -> "720p"
            else -> "${maxRes}p"
        }

        val resolvedStatusRaw = if (subject.isSeries) {
            val totalSeasons = mappedSeasons?.size ?: 1
            when {
                subject.updateEndStatus == 1 -> "Completed"
                subject.updateEndStatus == 0 && subject.updateMaxEp > 0 -> "Ongoing • Ep ${subject.updateMaxEp}"
                totalSeasons > 1 -> "$totalSeasons Seasons"
                else -> "Series"
            }
        } else {
            "Released"
        }

        val parsedImdbRating = subject.rating.toDoubleOrNull()?.takeIf { it > 0.0 }
        val resolvedBanner = subject.backdropUrl.ifBlank { subject.trailerCoverUrl }.ifBlank { base.bannerImage.orEmpty() }.ifBlank { null }

        return base.copy(
            id = localId,
            bannerImage = resolvedBanner,
            description = subject.description.ifBlank { base.description },
            episodes = firstSeasonEpCount,
            duration = if (subject.durationSeconds > 0) (subject.durationSeconds / 60).coerceAtLeast(1) else base.duration,
            seasons = mappedSeasons,
            cast = mappedCast.ifEmpty { null },
            crew = mappedCrew.ifEmpty { null },
            rawQuality = qualityBadge ?: base.rawQuality,
            rawSubtitle = subject.subtitlesText.ifBlank { base.rawSubtitle.orEmpty() }.ifBlank { null },
            imdbRating = parsedImdbRating ?: base.imdbRating,
            imdbVoteCount = subject.imdbRatingCount.takeIf { it > 0 } ?: base.imdbVoteCount,
            directTrailerUrl = subject.trailerUrl.ifBlank { base.directTrailerUrl.orEmpty() }.ifBlank { null },
            trailerThumbUrl = subject.trailerCoverUrl.ifBlank { base.trailerThumbUrl.orEmpty() }.ifBlank { null },
            originCountry = normalizedCountry ?: base.originCountry,
            certification = if (subject.isSeries) "TV-14" else "PG-13",
            statusRaw = resolvedStatusRaw
        )
    }

    /**
     * Generates the exact episode list (`1..maxEpisodes`) for a MovieBox TV series season,
     * enriching each item with real title, thumbnail, and synopsis when available.
     */
    fun buildSeasonEpisodes(
        detail: MovieBoxDetail,
        seasonNumber: Int,
        episodeMetaOverride: Map<Int, MovieBoxEpisodeMeta> = emptyMap()
    ): List<TmdbEpisode> {
        val season = detail.seasons.firstOrNull { it.seasonNumber == seasonNumber }
            ?: detail.seasons.firstOrNull()
        val fallbackThumb = detail.subject.backdropUrl.ifBlank { detail.subject.posterUrl }.ifBlank { null }
        val epNumbers = if (!season?.availableEpisodes.isNullOrEmpty()) {
            season!!.availableEpisodes.take(600)
        } else {
            val count = (season?.maxEpisodes ?: 1).coerceIn(1, 600)
            (1..count).toList()
        }
        return epNumbers.map { epNum ->
            val meta = episodeMetaOverride[epNum] ?: detail.episodeMeta["${seasonNumber}_$epNum"]
            val realTitle = meta?.title?.takeIf { it.isNotBlank() } ?: "Episode $epNum"
            val realThumb = meta?.thumbnailUrl?.takeIf { it.startsWith("http") } ?: fallbackThumb
            val realOverview = meta?.overview?.takeIf { it.isNotBlank() }
            TmdbEpisode(
                id = (seasonNumber * 1000) + epNum,
                name = realTitle,
                episode_number = epNum,
                overview = realOverview,
                still_path = realThumb
            )
        }
    }

    /**
     * Re-populates the in-memory registry when hydrating MovieBox [Anime] items from disk cache,
     * ensuring instant clicks work even before the background refresh completes.
     */
    fun registerFromCachedAnime(anime: Anime) {
        if (!isMovieBoxId(anime.id)) return
        if (subjectRegistry.containsKey(anime.id)) return
        val sid = anime.rawId?.takeIf { it.isNotBlank() } ?: return
        val slug = anime.title.native?.takeIf { it.isNotBlank() } ?: ""
        val isSeries = anime.status.equals("TV", ignoreCase = true) || anime.type.equals("TV", ignoreCase = true)
        val ratingStr = anime.averageScore?.takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.1f", it / 10.0) } ?: ""
        val subject = MovieBoxSubject(
            subjectId = sid,
            detailPath = slug,
            title = anime.displayTitle,
            posterUrl = anime.coverImage.displayImage,
            backdropUrl = anime.bannerImage.orEmpty(),
            releaseDate = anime.releaseDate ?: anime.seasonYear?.toString().orEmpty(),
            rating = ratingStr,
            genres = anime.genres.orEmpty(),
            subjectType = when {
                anime.isShortTv -> 7
                isSeries -> 2
                else -> 1
            },
            description = anime.description.orEmpty(),
            customArtworkUrl = anime.customCardImage.orEmpty()
        )
        subjectRegistry[anime.id] = subject
    }

    fun registerAllFromCached(items: Collection<Anime>) {
        items.forEach { registerFromCachedAnime(it) }
    }

    fun MovieBoxSubject.toAnime(
        badgeOverride: String? = null,
        shelfHint: String = ""
    ): Anime {
        val localId = register(this)
        val combinedHint = "$title $shelfHint $country ${genres.joinToString(" ")}".lowercase()
        val inferredLang = when {
            combinedHint.contains("hindi") || combinedHint.contains("bollywood") || combinedHint.contains("india") -> "hi"
            combinedHint.contains("k-drama") || combinedHint.contains("kdrama") || combinedHint.contains("korea") -> "ko"
            combinedHint.contains("c-drama") || combinedHint.contains("cdrama") || combinedHint.contains("china") || combinedHint.contains("chinese") -> "zh"
            combinedHint.contains("anime") || combinedHint.contains("japan") -> "ja"
            else -> "en"
        }

        val normalizedGenres = buildList {
            addAll(genres.map { it.trim() }.filter { it.isNotBlank() })
            if (combinedHint.contains("anime") && none { it.equals("Animation", ignoreCase = true) }) {
                add("Animation")
            }
            if (isEmpty()) {
                add(if (isSeries) "Series" else "Movie")
            }
        }

        val scoreInt = rating.toDoubleOrNull()?.let { r ->
            when {
                r <= 0.0 -> null
                r <= 10.0 -> (r * 10.0).toInt().coerceIn(10, 100)
                else -> r.toInt().coerceIn(10, 100)
            }
        }

        val effectivePoster = posterUrl.ifBlank { backdropUrl }
        val effectiveBanner = backdropUrl.ifBlank { trailerCoverUrl }.ifBlank { posterUrl }
        val mediaType = if (isSeries) "TV" else "MOVIE"
        val imdbDouble = rating.toDoubleOrNull()?.takeIf { it > 0.0 }

        return Anime(
            id = localId,
            title = AnimeTitle(
                romaji = title,
                english = title,
                native = detailPath
            ),
            coverImage = CoverImage(
                large = effectivePoster,
                extraLarge = effectivePoster
            ),
            bannerImage = effectiveBanner.ifBlank { null },
            description = description.ifBlank { null },
            seasonYear = year.toIntOrNull(),
            episodes = if (isSeries) null else 1,
            duration = if (durationSeconds > 0) (durationSeconds / 60).coerceAtLeast(1) else null,
            averageScore = scoreInt,
            genres = normalizedGenres,
            status = mediaType,
            type = mediaType,
            originalLanguage = inferredLang,
            releaseDate = releaseDate.ifBlank { null },
            originCountry = country.takeIf { it.isNotBlank() }?.let { listOf(it) },
            rawId = subjectId,
            rawSubtitle = subtitlesText.ifBlank { null },
            imdbRating = imdbDouble,
            imdbVoteCount = imdbRatingCount.takeIf { it > 0 },
            directTrailerUrl = trailerUrl.ifBlank { null },
            trailerThumbUrl = trailerCoverUrl.ifBlank { null },
            badge = badgeOverride,
            customCardImage = customArtworkUrl.ifBlank { null },
            isShortTv = (
                subjectType == 7 ||
                    shelfHint.contains("short", ignoreCase = true) ||
                    shelfHint.contains("reel", ignoreCase = true) ||
                    shelfHint.contains("pocket", ignoreCase = true) ||
                    shelfHint.contains("micro", ignoreCase = true) ||
                    badgeOverride.equals("SHORTS", ignoreCase = true)
                )
        )
    }

    /**
     * Converts raw MovieBox shelves & trending subjects into MaQi's Hero Carousel,
     * Top 10 3D Ranking section, deduplicated Category Card Sliders, and Search pools.
     */
    fun buildHomeFeed(
        shelves: List<MovieBoxShelf>,
        trending: List<MovieBoxSubject>,
        extraGenreShelves: List<MovieBoxShelf> = emptyList()
    ): MovieBoxHomeFeedData {
        // 1. Collect hero banner candidates (prioritize Banner shelf + Cinema + Trending)
        val bannerShelfItems = shelves
            .filter { isBannerShelf(it) }
            .flatMap { it.items }

        val contentShelves = shelves.filterNot { isBannerShelf(it) }

        val featuredCandidates = deduplicateSubjectsByBaseTitle(
            buildList {
                addAll(bannerShelfItems)
                contentShelves
                    .filter {
                        val t = it.title.lowercase()
                        t.contains("popular") || t.contains("new release") || t.contains("trending") || t.contains("hot")
                    }
                    .forEach { addAll(it.items.take(4)) }
                addAll(trending.take(10))
                contentShelves.firstOrNull()?.let { addAll(it.items.take(6)) }
            }.filter { it.title.isNotBlank() && (it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank()) }
        )

        val heroItems = featuredCandidates
            .sortedByDescending { if (it.backdropUrl.isNotBlank()) 1 else 0 }
            .take(8)
            .map { it.toAnime(badgeOverride = if (it.isSeries) "SERIES" else "HD", shelfHint = "Featured") }

        // 2. Preserve MovieBox's authentic India shelves cleanly (skipping only foreign/Nollywood spam)
        val mergedShelves = LinkedHashMap<String, MutableList<MovieBoxSubject>>()
        for (shelf in contentShelves) {
            if (isBannerShelf(shelf) || isBlockedForeignShelf(shelf.title)) continue
            if (shelf.type.equals("APPOINTMENT_LIST", ignoreCase = true) ||
                shelf.title.contains("Coming Soon", ignoreCase = true)
            ) continue
            val cleanTitle = normalizeShelfTitle(shelf.title)
            if (cleanTitle.isBlank()) continue
            val validItems = shelf.items.filter {
                it.title.isNotBlank() && (it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank())
            }
            if (validItems.isEmpty()) continue
            val bucket = mergedShelves.getOrPut(cleanTitle) { mutableListOf() }
            bucket.addAll(validItems)
        }

        val dedupedShelfMap = LinkedHashMap<String, List<MovieBoxSubject>>()
        mergedShelves.entries
            .sortedBy { shelfPriority(it.key) }
            .forEach { (title, list) ->
                val prefLang = detectExplicitLanguage(title)
                val unique = deduplicateSubjectsByBaseTitle(list, preferredLanguage = prefLang)
                if (unique.size >= 3) {
                    dedupedShelfMap[title] = unique
                }
            }

        // 3. Build Trending pool from MovieBox /subject/trending + Trending Now
        val trendingSubjects = deduplicateSubjectsByBaseTitle(
            buildList {
                addAll(trending)
                dedupedShelfMap.entries.firstOrNull {
                    it.key.equals("Most Watched", ignoreCase = true) ||
                        it.key.equals("Trending Now", ignoreCase = true)
                }?.value?.let { addAll(it) }
                dedupedShelfMap.values.firstOrNull()?.let { addAll(it) }
            }.filter { it.title.isNotBlank() && (it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank()) }
        )

        val trendingAnimeList = trendingSubjects.take(24).map { it.toAnime(shelfHint = "Trending") }

        val sections = mutableListOf<DynamicHomeSection>()
        val categories = LinkedHashMap<String, List<Anime>>()

        // 4. Add every authentic MovieBox India live-action shelf (skip Anime/Animation/Kids/Cartoon/Donghua — those live in Anime nav)
        var shelfIndex = 0
        dedupedShelfMap.forEach { (shelfTitle, subjects) ->
            val lowerTitle = shelfTitle.lowercase()
            val isAnimationShelf = lowerTitle.contains("anime") ||
                lowerTitle.contains("animation") ||
                lowerTitle.contains("cartoon") ||
                lowerTitle.contains("donghua") ||
                lowerTitle.contains("kids") ||
                lowerTitle.contains("children")
            if (isAnimationShelf) return@forEach

            val liveActionSubjects = subjects.filter { sub ->
                val hasAnimGenre = sub.genres.any { g ->
                    g.equals("Animation", ignoreCase = true) || g.equals("Anime", ignoreCase = true)
                }
                !hasAnimGenre
            }
            if (liveActionSubjects.size < 3) return@forEach

            val sectionId = "mb_shelf_${shelfIndex}_${lowerTitle.replace(Regex("[^a-z0-9]+"), "_")}"
            val tabLabel = shortTabLabel(shelfTitle)

            sections.add(
                DynamicHomeSection(
                    id = sectionId,
                    title = shelfTitle,
                    endpoint = "moviebox://shelf/$sectionId",
                    badge = badgeForShelf(shelfTitle),
                    show_crown = false,
                    card_type = "STANDARD",
                    enabled = true,
                    tab_name = tabLabel,
                    show_in_tabs = true
                )
            )
            categories[shelfTitle] = liveActionSubjects.map { it.toAnime(shelfHint = shelfTitle) }
            shelfIndex++
        }

        // Fallback if MovieBox returned trending only without shelves
        if (categories.size <= 1 && trendingAnimeList.isNotEmpty()) {
            val moviesOnly = trendingSubjects.filter { !it.isSeries }.map { it.toAnime(shelfHint = "Popular Movies") }
            val seriesOnly = trendingSubjects.filter { it.isSeries }.map { it.toAnime(shelfHint = "Popular Series") }
            if (moviesOnly.isNotEmpty()) {
                sections.add(
                    DynamicHomeSection(
                        id = "mb_popular_movies",
                        title = "Popular Movies",
                        endpoint = "moviebox://movies",
                        badge = "HOT",
                        show_crown = true,
                        card_type = "STANDARD",
                        enabled = true,
                        tab_name = "Movies"
                    )
                )
                categories["Popular Movies"] = moviesOnly
            }
            if (seriesOnly.isNotEmpty()) {
                sections.add(
                    DynamicHomeSection(
                        id = "mb_popular_series",
                        title = "Popular Series",
                        endpoint = "moviebox://series",
                        badge = "SERIES",
                        show_crown = true,
                        card_type = "STANDARD",
                        enabled = true,
                        tab_name = "Series"
                    )
                )
                categories["Popular Series"] = seriesOnly
            }
        }

        // 5. Build SearchScreen discovery pools (Movies & TV Series from MovieBox)
        val allSubjects = deduplicateSubjectsByBaseTitle(
            buildList {
                addAll(trendingSubjects)
                dedupedShelfMap.values.forEach { addAll(it) }
            }
        )

        val popularMovies = allSubjects
            .filter { !it.isSeries }
            .take(24)
            .map { it.toAnime(shelfHint = "Movie") }

        val popularTvShows = allSubjects
            .filter { it.isSeries }
            .take(24)
            .map { it.toAnime(shelfHint = "Series") }

        // 6. Pick top India subjects (Bollywood, South Indian, Cinema, Indian Drama) to harvest real Indian Stars
        val indiaStarSeeds = buildList {
            listOf(
                "Hindi Movies",
                "South Hits",
                "In Theatres",
                "Indian Series",
                "Free in Hindi",
                "Bollywood",
                "South Indian",
                "New in Cinema",
                "Indian Drama",
                "Free Hindi Picks"
            ).forEach { key ->
                dedupedShelfMap.entries
                    .firstOrNull { it.key.contains(key, ignoreCase = true) }
                    ?.value
                    ?.take(3)
                    ?.let { addAll(it) }
            }
            if (isEmpty()) {
                addAll(allSubjects.filter {
                    it.country.contains("India", ignoreCase = true) ||
                        it.title.contains("Hindi", ignoreCase = true)
                }.take(6))
            }
            if (isEmpty()) addAll(allSubjects.take(6))
        }.distinctBy { it.subjectId }.take(8)

        return MovieBoxHomeFeedData(
            heroItems = heroItems.ifEmpty { trendingAnimeList.take(6) },
            trendingHome = trendingAnimeList,
            popularMovies = popularMovies,
            popularTvShows = popularTvShows,
            sections = sections,
            categories = categories,
            seedIndiaSubjects = indiaStarSeeds
        )
    }

    private fun isBannerShelf(shelf: MovieBoxShelf): Boolean {
        val t = shelf.title.trim().lowercase()
        val type = shelf.type.trim().uppercase()
        return type == "BANNER" || t.contains("banner") || t == "hero" || t == "spotlight"
    }

    private fun isBlockedForeignShelf(rawTitle: String): Boolean {
        val t = rawTitle.trim().lowercase()
        return t.contains("nollywood") ||
            t.contains("bet+") ||
            t.contains("african") ||
            t.contains("ghallywood") ||
            t.contains("christmas") ||
            t.contains("bl story")
    }

    private fun shelfPriority(title: String): Int {
        val t = title.lowercase()
        return when {
            t.contains("most watched") || t.contains("trending now") -> 1
            t.contains("trending reels") || t.contains("short") -> 2
            t.contains("in theatres") || t == "cinema" -> 3
            t.contains("hindi movies") || t.contains("bollywood") -> 4
            t.contains("south hits") || t.contains("south indian") -> 5
            t.contains("free in hindi") || t.contains("free now") -> 6
            t.contains("indian series") || t.contains("indian drama") -> 7
            t.contains("korean") || t.contains("k-drama") -> 8
            t.contains("pakistani") -> 9
            t.contains("turkish") -> 10
            t.contains("chinese") || t.contains("c-drama") -> 11
            t.contains("western series") || t.contains("western") -> 12
            t.contains("hollywood") -> 13
            t.contains("anime") -> 14
            else -> 20
        }
    }

    fun rebrandShelfTitle(rawTitle: String): String {
        val stripped = rawTitle
            .replace(Regex("^[\\p{So}\\p{Cn}\\p{Sk}\\uFE0F\\u200D\\s]+"), "")
            .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\u2600-\\u27BF]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (stripped.isBlank()) return ""
        return when (stripped.lowercase()) {
            "cinema", "new in cinema" -> "In Theatres"
            "free now!", "free now", "free hindi picks" -> "Free in Hindi"
            "hot short tv", "short drama", "trending short drama", "short dramas" -> "Trending Reels"
            "trending now" -> "Most Watched"
            "popular movie and tv series", "popular movie & tv series" -> "Top Picks"
            "bollywood" -> "Hindi Movies"
            "south indian" -> "South Hits"
            "indian drama" -> "Indian Series"
            "original k-dramas", "k-drama", "kdrama", "korean drama", "korean dramas" -> "Korean Dramas"
            "original c-dramas", "c-drama", "cdrama", "chinese drama", "chinese dramas" -> "Chinese Dramas"
            "pakistani dramas" -> "Pakistani Shows"
            "turkish dramas" -> "Turkish Series"
            "original western tv" -> "Western Series"
            "hollywood" -> "Hollywood Hits"
            "hollywood in hindi" -> "Hollywood (Hindi)"
            "fresh drops" -> "New Arrivals"
            "popular movie", "popular movies", "hot movie", "hot movies" -> "Popular Movies"
            "popular series", "popular tv", "popular tv series", "hot series" -> "Popular Series"
            "movie series" -> "Movie Franchises"
            "fan favorites" -> "Viewer Favorites"
            "global hits" -> "World Hits"
            "movie rankings", "trending movies" -> "Top Movies"
            "series rankings", "trending tv series" -> "Top Series"
            "classic series" -> "Classic Shows"
            "anime rankings" -> "Top Anime"
            "seasonal anime" -> "Seasonal Picks"
            "classic anime" -> "Anime Classics"
            "must-watch anime", "must watch anime" -> "Must Watch"
            "anime in progress" -> "New Episodes"
            "super power" -> "Shonen & Action"
            "temporal odyssey" -> "Time Travel & Sci-Fi"
            "reincarnation" -> "Reincarnated"
            "isekai" -> "Other World"
            "top anime" -> "Top Rated Anime"
            "anime[english dubbed]", "anime [english dubbed]", "anime (english dubbed)" -> "English Dubbed Anime"
            "classic cartoons" -> "Classic Toons"
            "top kids picks" -> "Kids Favorites"
            "action", "action&thriller", "action & thriller", "action and thriller" -> "Action & Thriller"
            "horror", "horror movie", "horror movies" -> "Horror"
            "comedy", "comedy movies" -> "Comedy"
            "romance", "romantic" -> "Romance"
            "crime", "crime & thriller", "crime & thrillers" -> "Crime & Mystery"
            "sci-fi", "science fiction" -> "Sci-Fi"
            "fantasy" -> "Fantasy"
            "drama" -> "Drama"
            "new arrival", "new arrivals" -> "Latest Reels"
            "most popular" -> "Popular Reels"
            "mini tv in hindi" -> "Hindi Mini Series"
            else -> stripped
        }
    }

    fun rebrandSubTabTitle(rawTab: String): String {
        val clean = rawTab.trim()
        if (clean.isBlank()) return ""
        return when (clean.lowercase()) {
            "cinema" -> "Theatres"
            "top movies", "top_movies" -> "Top Rated"
            "bollywood" -> "Hindi"
            "south indian" -> "South"
            "hollywood" -> "Hollywood"
            "hollywood hindi" -> "Hindi Dub"
            "hindi dub" -> "Dual Audio"
            "top series" -> "Top Shows"
            "indian drama" -> "Indian"
            "k-drama" -> "Korean"
            "c-drama" -> "Chinese"
            "western tv" -> "Western"
            "trending" -> "Hot"
            "top100" -> "Top 100"
            "super power" -> "Action"
            "reincarnation" -> "Fantasy"
            else -> clean
        }
    }

    private fun normalizeShelfTitle(rawTitle: String): String = rebrandShelfTitle(rawTitle)

    private fun badgeForShelf(title: String): String? {
        val t = title.lowercase()
        return when {
            t.contains("in theatres") || t.contains("cinema") -> "IN THEATRES"
            t.contains("hindi movies") || t.contains("bollywood") -> "HINDI"
            t.contains("south hits") || t.contains("south indian") -> "SOUTH"
            t.contains("indian series") || t.contains("indian drama") -> "SERIES"
            t.contains("hollywood") -> "HINDI DUB"
            t.contains("free in hindi") || t.contains("free hindi") -> "FREE"
            t.contains("coming soon") -> "SOON"
            t.contains("2026") || t.contains("new release") || t.contains("new arrivals") -> "NEW"
            t.contains("most watched") || t.contains("trending") || t.contains("popular") || t.contains("top picks") -> "HOT"
            t.contains("korean") || t.contains("k-drama") -> "K-DRAMA"
            t.contains("pakistani") -> "PAK SHOWS"
            t.contains("turkish") -> "TURKISH"
            t.contains("chinese") || t.contains("c-drama") -> "C-DRAMA"
            t.contains("dub") -> "DUB"
            t.contains("anime") || t.contains("animation") -> "ANIME"
            t.contains("reel") || t.contains("short") -> "REELS"
            t.contains("western") -> "SERIES"
            else -> null
        }
    }

    private fun shortTabLabel(title: String): String {
        val t = title.lowercase()
        return when {
            t.contains("most watched") || t.contains("trending now") -> "Trending"
            t.contains("in theatres") || t.contains("cinema") -> "Theatres"
            t.contains("hindi movies") || t.contains("bollywood") -> "Hindi"
            t.contains("south hits") || t.contains("south indian") -> "South"
            t.contains("indian series") || t.contains("indian drama") -> "Indian"
            t.contains("hollywood") -> "Hollywood"
            t.contains("free in hindi") || t.contains("free hindi") -> "Free Hindi"
            t.contains("anime") -> "Anime"
            t.contains("korean") || t.contains("k-drama") -> "Korean"
            t.contains("pakistani") -> "Pakistani"
            t.contains("turkish") -> "Turkish"
            t.contains("chinese") || t.contains("c-drama") -> "Chinese"
            t.contains("western") -> "Western"
            t.contains("reel") || t.contains("short") -> "Reels"
            t.contains("popular series") -> "Series"
            t.contains("popular movie") -> "Movies"
            else -> title.split(" ").take(2).joinToString(" ").take(14)
        }
    }

    // =========================================================================
    // MOVIEBOX-STYLE CANONICAL DUB DEDUPLICATION & INDIA LANGUAGE PRIORITY
    // =========================================================================

    private val BRACKET_ANY_REGEX = Regex("""[\[\(【（]([^\]\)】）]{1,80})[\]\)】）]""")
    private val UNCLOSED_TRAILING_BRACKET_REGEX = Regex("""[\[\(【（]([^\]\)】）]{1,80})$""")
    private val NON_LATIN_SCRIPT_REGEX = Regex(
        """[\u0400-\u04FF\u0600-\u06FF\u0900-\u0D7F\u0E00-\u0E7F\u1000-\u109F\u1780-\u17FF\u3040-\u30FF\u4E00-\u9FFF\uAC00-\uD7AF]"""
    )

    private val DUB_TAG_INDICATOR_REGEX = Regex(
        """(?:(?:^|[\s\-_|/:,])(?:hindi|tamil|telugu|malayalam|kannada|bengali|bangla|punjabi|marathi|gujarati|urdu|bhojpuri|odia|assamese|konkani|nepali|sinhala|pashto|english|japanese|korean|chinese|mandarin|cantonese|indonesian|indo|malay|bahasa|arabic|arabe|árabe|filipino|tagalog|pinoy|french|francais|français|francaise|française|francesa|spanish|espanol|español|espanola|española|castellano|latino|portuguese|portugues|português|portuguesa|portugese|russian|rusa|turkish|thai|vietnamese|viet|german|deutsch|alemana|italian|italiano|italiana|polish|persian|swahili|khmer|burmese|myanmar|hausa|yoruba|igbo|amharic|somali|dual[\s\-]*audio|multi[\s\-]*audio|multi[\s\-]*sub|original|dub|dubbed|dublado|doblado|doblada|doblaje|sub|subbed|subtitulado|subtitulada|subtitulos|subtítulos|subtitulo|subtítulo|legendado|legendada|audio|version|versión|versao|versão|ver|vostfr|vf|eng|hin|esp|por|rus|ara|pt[\s\-]*br|es[\s\-]*la)(?=$|[\s\-_|/:,.])|ترجمة|مدبلج|مترجم|عرب|рус|озвуч|дубляж)""",
        RegexOption.IGNORE_CASE
    )

    private fun isLanguageOrDubTag(content: String): Boolean {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return false
        return DUB_TAG_INDICATOR_REGEX.containsMatchIn(trimmed) ||
            NON_LATIN_SCRIPT_REGEX.containsMatchIn(trimmed)
    }

    private fun stripBracketDubTags(rawTitle: String): String {
        var out = BRACKET_ANY_REGEX.replace(rawTitle) { match ->
            val inner = match.groupValues.getOrNull(1).orEmpty()
            if (isLanguageOrDubTag(inner)) " " else match.value
        }
        val unclosedMatch = UNCLOSED_TRAILING_BRACKET_REGEX.find(out)
        if (unclosedMatch != null) {
            val inner = unclosedMatch.groupValues.getOrNull(1).orEmpty()
            val prefix = out.substring(0, unclosedMatch.range.first).trim()
            if (prefix.isNotEmpty() && isLanguageOrDubTag(inner)) {
                out = prefix
            }
        }
        return out
    }

    private fun hasBracketDubTag(rawTitle: String): Boolean {
        if (BRACKET_ANY_REGEX.findAll(rawTitle).any { match ->
                isLanguageOrDubTag(match.groupValues.getOrNull(1).orEmpty())
            }
        ) return true
        val unclosed = UNCLOSED_TRAILING_BRACKET_REGEX.find(rawTitle) ?: return false
        val prefix = rawTitle.substring(0, unclosed.range.first).trim()
        return prefix.isNotEmpty() && isLanguageOrDubTag(unclosed.groupValues.getOrNull(1).orEmpty())
    }

    private val TRAILING_SEASON_REGEX = Regex(
        """(?:\s*[-:|]\s*|\s+)(?:s\d{1,2}\s*[-–~to]+\s*s?\d{1,2}|s\d{1,2}|season\s*\d{1,2}(?:\s*[-–~to]+\s*\d{1,2})?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_DUB_WORD_REGEX = Regex(
        """(?:(?:\s*[-:|•/]\s*|\s+)(?:(?:hindi|tamil|telugu|malayalam|kannada|bengali|bangla|punjabi|marathi|gujarati|english|urdu|arabic|indonesian|filipino|tagalog|french|francais|français|française|spanish|espanol|español|española|portuguese|portugues|português|portuguesa|russian|german|italian|italiano|italiana|turkish|latino|castellano|dual|multi)\s+(?:dubbed|dub|audio|subbed|sub|version|versión|versao|versão)|dubbed|dublado|doblado|subtitulado|legendado|vostfr|dual\s*audio)|(?:\s*[-:|•/]\s+)(?:hindi|tamil|telugu|malayalam|kannada|bengali|bangla|punjabi|marathi|gujarati|english|urdu|arabic|indonesian|filipino|tagalog|french|francais|français|française|spanish|espanol|español|española|castellano|latino|portuguese|portugues|português|portuguesa|russian|german|italian|italiano|italiana|turkish|khmer|burmese|myanmar|hausa|yoruba))\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val KNOWN_LANGUAGE_KEYWORDS = listOf(
        "hindi", "tamil", "telugu", "malayalam", "kannada", "bengali", "bangla",
        "punjabi", "marathi", "gujarati", "english", "japanese", "korean", "chinese",
        "urdu", "arabic", "indonesian", "filipino", "tagalog", "spanish",
        "french", "portuguese", "russian", "german", "italian", "turkish"
    )

    private fun hasAnyDubIndicator(rawTitle: String): Boolean {
        return hasBracketDubTag(rawTitle) || TRAILING_DUB_WORD_REGEX.containsMatchIn(rawTitle)
    }

    /**
     * Normalizes MovieBox titles so sibling language dubs collapse cleanly to one canonical key:
     * e.g. "Blue Box [Hindi] S1-S2", "Poison Ivy [Versión Española]", "Poison Ivy [ترجمة عربية]" -> same base key.
     * Preserves legitimate sequel numbers like "Pushpa 2", "Stree 2", "KGF Chapter 2".
     */
    fun canonicalBaseTitle(rawTitle: String): String {
        var cleaned = rawTitle.trim()
        if (cleaned.isBlank()) return ""
        repeat(4) {
            val prev = cleaned
            val withoutBrackets = stripBracketDubTags(cleaned)
            if (withoutBrackets.isNotBlank()) cleaned = withoutBrackets
            cleaned = TRAILING_SEASON_REGEX.replace(cleaned, "")
            cleaned = TRAILING_DUB_WORD_REGEX.replace(cleaned, "")
            cleaned = cleaned.trim().trimEnd('-', ':', '|', '•', '/').trim()
            if (cleaned == prev) return@repeat
        }
        return cleaned
            .lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9\\u0900-\\u097F\\u0B80-\\u0BFF\\u0C00-\\u0C7F]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Extracts an explicit language keyword from a user search query, shelf title, or tab label
     * (e.g. "Blue Box Tamil" -> "tamil", "Hindi Dub" -> "hindi", "Blue Box" -> null).
     */
    fun detectExplicitLanguage(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val lower = text.lowercase()
        return KNOWN_LANGUAGE_KEYWORDS.firstOrNull { lang ->
            Regex("""\b${Regex.escape(lang)}\b""").containsMatchIn(lower)
        }
    }

    private fun dubPreferenceScore(title: String, preferredLanguage: String?): Int {
        val lower = title.lowercase()
        val hasAnyDub = hasAnyDubIndicator(title)

        if (!preferredLanguage.isNullOrBlank()) {
            val pref = preferredLanguage.lowercase().trim()
            if (lower.contains("[$pref") || lower.contains("($pref") ||
                Regex("""\b${Regex.escape(pref)}\b""").containsMatchIn(lower)
            ) {
                return 100
            }
        }

        return when {
            lower.contains("[hindi") || lower.contains("(hindi") || lower.contains("hindi dub") -> 55
            !hasAnyDub -> 45
            lower.contains("[english") || lower.contains("(english") || lower.contains("english dub") -> 35
            lower.contains("[tamil") || lower.contains("[telugu") ||
                lower.contains("[malayalam") || lower.contains("[kannada") ||
                lower.contains("[bengali") || lower.contains("[punjabi") ||
                lower.contains("[marathi") -> 20
            else -> 8
        }
    }

    /**
     * Collapses duplicate MovieBox dub variants ([Hindi], [Tamil], [Telugu], [English], etc.)
     * of the same movie/series into a single clean card while preserving original shelf ordering
     * and respecting explicit language preferences (e.g., Tamil/Telugu tabs or "Blue Box Tamil").
     */
    fun deduplicateSubjectsByBaseTitle(
        items: List<MovieBoxSubject>,
        preferredLanguage: String? = null
    ): List<MovieBoxSubject> {
        if (items.size <= 1) return items
        val seenIds = HashSet<String>(items.size)
        val result = ArrayList<MovieBoxSubject>(items.size)
        // Maps canonicalBaseTitle -> list of indices in `result` (to allow distinct years like 1984 vs 2021)
        val titleBuckets = HashMap<String, MutableList<Int>>()

        for (item in items) {
            val idKey = item.subjectId.ifBlank { item.detailPath }
            if (idKey.isNotBlank() && !seenIds.add(idKey)) continue

            val base = canonicalBaseTitle(item.title)
            if (base.isBlank()) {
                result.add(item)
                continue
            }

            val itemYear = item.year.toIntOrNull()
            val itemHasDub = hasAnyDubIndicator(item.title)
            val bucket = titleBuckets[base]
            val matchIdx = bucket?.firstOrNull { idx ->
                val existing = result[idx]
                val existingYear = existing.year.toIntOrNull()
                val existingHasDub = hasAnyDubIndicator(existing.title)
                itemHasDub || existingHasDub || existingYear == null || itemYear == null || abs(existingYear - itemYear) <= 1
            }

            if (matchIdx == null) {
                val newIdx = result.size
                result.add(item)
                titleBuckets.getOrPut(base) { mutableListOf() }.add(newIdx)
            } else {
                val existing = result[matchIdx]
                val existingScore = dubPreferenceScore(existing.title, preferredLanguage)
                val candidateScore = dubPreferenceScore(item.title, preferredLanguage)
                val candidateBetter = candidateScore > existingScore ||
                    (candidateScore == existingScore && existing.posterUrl.isBlank() && item.posterUrl.isNotBlank())
                if (candidateBetter) {
                    result[matchIdx] = item
                }
            }
        }
        return result
    }

    /**
     * Collapses duplicate language-dub [Anime] cards into 1 clean card per canonical title,
     * preserving original list order and respecting explicit language tabs/queries.
     */
    fun deduplicateAnimeByBaseTitle(
        items: List<Anime>,
        preferredLanguage: String? = null,
        excludeBaseTitle: String? = null,
        excludeIds: Set<Int> = emptySet(),
        excludeRawIds: Set<String> = emptySet()
    ): List<Anime> {
        if (items.isEmpty()) return items
        val normalizedExclude = excludeBaseTitle?.let { canonicalBaseTitle(it) }?.takeIf { it.isNotBlank() }
        val seenIds = HashSet<Int>(items.size)
        val result = ArrayList<Anime>(items.size)
        val titleBuckets = HashMap<String, MutableList<Int>>()

        for (item in items) {
            if (item.id in excludeIds) continue
            val rawId = item.rawId?.takeIf { it.isNotBlank() }
            if (rawId != null && rawId in excludeRawIds) continue
            if (!seenIds.add(item.id)) continue

            val base = canonicalBaseTitle(item.displayTitle)
            if (normalizedExclude != null && base.isNotBlank() && base == normalizedExclude) continue

            if (base.isBlank()) {
                result.add(item)
                continue
            }

            val itemYear = item.seasonYear
            val itemHasDub = hasAnyDubIndicator(item.displayTitle)
            val bucket = titleBuckets[base]
            val matchIdx = bucket?.firstOrNull { idx ->
                val existing = result[idx]
                val existingYear = existing.seasonYear
                val existingHasDub = hasAnyDubIndicator(existing.displayTitle)
                itemHasDub || existingHasDub || existingYear == null || itemYear == null || abs(existingYear - itemYear) <= 1
            }

            if (matchIdx == null) {
                val newIdx = result.size
                result.add(item)
                titleBuckets.getOrPut(base) { mutableListOf() }.add(newIdx)
            } else {
                val existing = result[matchIdx]
                val existingScore = dubPreferenceScore(existing.displayTitle, preferredLanguage)
                val candidateScore = dubPreferenceScore(item.displayTitle, preferredLanguage)
                val candidateBetter = candidateScore > existingScore ||
                    (candidateScore == existingScore && existing.coverImage.displayImage.isBlank() && item.coverImage.displayImage.isNotBlank())
                if (candidateBetter) {
                    result[matchIdx] = item
                }
            }
        }
        return result
    }

    /**
     * Official MovieBox-style recommendation filter for "You May Also Like":
     * 1. Removes the currently open subjectId AND all its sibling dub subjectIds (`detail.dubs`).
     * 2. Removes any item matching the currently open title's canonical base title (e.g. Blue Box [Hindi/Tamil/Telugu]).
     * 3. Deduplicates remaining recommendations so every recommended title appears only once.
     */
    fun filterDetailRecommendations(
        currentSubject: MovieBoxSubject,
        dubs: List<MovieBoxDubVariant>,
        recommendations: List<MovieBoxSubject>
    ): List<MovieBoxSubject> {
        if (recommendations.isEmpty()) return emptyList()
        val excludedSubjectIds = buildSet {
            if (currentSubject.subjectId.isNotBlank()) add(currentSubject.subjectId)
            dubs.forEach { if (it.subjectId.isNotBlank()) add(it.subjectId) }
        }
        val currentBase = canonicalBaseTitle(currentSubject.title)
        val currentLang = detectExplicitLanguage(currentSubject.title)

        val filtered = recommendations.filter { rec ->
            if (rec.subjectId.isNotBlank() && rec.subjectId in excludedSubjectIds) return@filter false
            val recBase = canonicalBaseTitle(rec.title)
            if (currentBase.isNotBlank() && recBase == currentBase) return@filter false
            true
        }
        return deduplicateSubjectsByBaseTitle(filtered, preferredLanguage = currentLang)
    }

    /**
     * Sorts MovieBox `dubs` list for Indian users so Hindi, Original Audio, English, Tamil, Telugu,
     * Malayalam, Kannada, Bengali, Punjabi appear first in the Details Audio/Dub switcher.
     */
    fun sortDubsForIndia(
        dubs: List<MovieBoxDubVariant>,
        activeSubjectId: String = ""
    ): List<MovieBoxDubVariant> {
        if (dubs.size <= 1) return dubs
        fun priority(dub: MovieBoxDubVariant): Int {
            val l = dub.language.lowercase().trim()
            val baseRank = when {
                l.startsWith("hindi") -> 1
                l.contains("original") -> 2
                l.startsWith("english") && l.contains("dub") -> 3
                l.startsWith("english") -> 4
                l.startsWith("tamil") -> 5
                l.startsWith("telugu") -> 6
                l.startsWith("malayalam") -> 7
                l.startsWith("kannada") -> 8
                l.startsWith("bengali") || l.startsWith("bangla") -> 9
                l.startsWith("punjabi") -> 10
                l.startsWith("marathi") -> 11
                l.startsWith("japanese") -> 12
                l.startsWith("korean") -> 13
                else -> 50
            }
            // If user opened a non-top international dub directly, bubble active dub to front so it's visible
            return if (activeSubjectId.isNotBlank() && dub.subjectId == activeSubjectId && baseRank >= 50) 0 else baseRank
        }
        return dubs
            .distinctBy { it.subjectId.ifBlank { it.language.lowercase() } }
            .sortedWith(compareBy<MovieBoxDubVariant> { priority(it) }.thenBy { it.language.lowercase() })
    }
}
