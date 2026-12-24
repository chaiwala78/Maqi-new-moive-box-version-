package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.api.TmdbEpisode
import com.example.data.local.AnimeCatalogCache
import com.example.data.model.Anime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Local-cache-only repository for legacy saved Anime IDs.
 * Live Anime catalog, search, hero banners, and playback are served directly by MovieBox.
 */
class AnimeCatalogRepository(private val context: Context) {

    companion object {
        private const val TAG = "AnimeCatalogRepo"

        @Volatile
        private var INSTANCE: AnimeCatalogRepository? = null

        fun getInstance(context: Context): AnimeCatalogRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AnimeCatalogRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val cache = AnimeCatalogCache(context)
    private val fetchMutex = Mutex()

    fun hasCache(): Boolean = cache.hasMemoryCache() || cache.hasDiskCache()

    fun hasMemoryCache(): Boolean = cache.hasMemoryCache()

    fun hasDiskCache(): Boolean = cache.hasDiskCache()

    fun isCacheStale(): Boolean = cache.isCacheStale()

    /**
     * Cache-First Flow:
     * 1. Emits in-memory or persistent disk cached data immediately if present.
     * 2. If cache is missing or stale (or forceRefresh is true), fetches fresh data from Cloudflare Worker in background.
     * 3. Emits updated data on successful network refresh.
     * 4. If refresh fails, preserves existing cache and does not crash.
     */
    fun getAnimeCatalogFlow(forceRefresh: Boolean = false): Flow<List<Anime>> = flow {
        // Step 1: Check memory cache
        if (cache.hasMemoryCache()) {
            emit(cache.getMemoryCatalog())
        } else if (cache.hasDiskCache()) {
            // Step 2: Check persistent disk cache
            val diskData = cache.loadFromDisk()
            if (diskData.isNotEmpty()) {
                emit(diskData)
            }
        }

        // Step 3: Fetch from Cloudflare Worker if cache is missing, stale, or refresh forced
        val needsRefresh = forceRefresh || !cache.hasMemoryCache() || cache.isCacheStale()
        if (needsRefresh) {
            val freshData = refreshFromNetworkInternal()
            if (freshData.isNotEmpty()) {
                emit(freshData)
            }
        }
    }

    /**
     * Synchronous ensure loaded check. Guarantees memory cache is populated
     * from disk or network before UI reads.
     */
    suspend fun ensureCatalogLoaded(): List<Anime> = withContext(Dispatchers.IO) {
        if (cache.hasMemoryCache()) {
            return@withContext cache.getMemoryCatalog()
        }

        if (cache.hasDiskCache()) {
            val diskData = cache.loadFromDisk()
            if (diskData.isNotEmpty()) {
                // If stale (older than 24h), trigger background refresh non-blockingly
                if (cache.isCacheStale()) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            refreshFromNetworkInternal()
                        } catch (e: Exception) {
                            Log.w(TAG, "Background catalog refresh skipped/failed: ${e.message}")
                        }
                    }
                }
                return@withContext diskData
            }
        }

        // First launch: must fetch from network
        return@withContext refreshFromNetworkInternal()
    }

    /**
     * Thread-safe network fetch with duplicate-request protection via Mutex.
     */
    suspend fun refreshFromNetwork(): List<Anime> = withContext(Dispatchers.IO) {
        refreshFromNetworkInternal()
    }

    private suspend fun refreshFromNetworkInternal(): List<Anime> = fetchMutex.withLock {
        // Legacy Cloudflare Anime Worker disconnected: serve existing local cache only, zero network calls.
        if (cache.hasMemoryCache()) {
            return cache.getMemoryCatalog()
        }
        if (cache.hasDiskCache()) {
            return cache.loadFromDisk()
        }
        return emptyList()
    }

    // -------------------------------------------------------------
    // ZERO-NETWORK LOCAL CACHED QUERY APIS
    // -------------------------------------------------------------

    /**
     * Returns trending anime sorted by rating and prominence from local cache.
     * ZERO network call.
     */
    suspend fun getTrendingAnime(limit: Int = 40): List<Anime> {
        ensureCatalogLoaded()
        return cache.getTrending(limit)
    }

    /**
     * Returns popular anime from local cache.
     * ZERO network call.
     */
    suspend fun getPopularAnime(limit: Int = 40): List<Anime> {
        ensureCatalogLoaded()
        return cache.getPopular(limit)
    }

    /**
     * Returns top-rated anime from local cache.
     * ZERO network call.
     */
    suspend fun getTopRatedAnime(limit: Int = 40): List<Anime> {
        ensureCatalogLoaded()
        return cache.getTopRated(limit)
    }

    private val cartoonExclusions = listOf("barbie", "scooby", "cats & dogs", "bad guys", "beyblade", "hoops", "dino girl", "winx", "transformers")

    private fun isCartoonPollution(anime: Anime): Boolean {
        val titleLow = anime.displayTitle.lowercase()
        return cartoonExclusions.any { titleLow.contains(it) }
    }

    /**
     * Returns all anime categorized by shelf sections for the Anime Screen.
     * ZERO network call. ZERO TMDB dependency.
     */
    suspend fun getAnimeCategories(): Map<String, List<Anime>> {
        ensureCatalogLoaded()
        val all = cache.getMemoryCatalog()

        val map = LinkedHashMap<String, List<Anime>>()

        // 1. 🔥 Trending Anime This Season (Hottest ongoing & seasonal priority)
        val trendingList = cache.getTrending(30).filter { !isCartoonPollution(it) }
        if (trendingList.isNotEmpty()) {
            map["🔥 Trending Anime This Season"] = trendingList
            map["trending_anime"] = trendingList
        }

        // 2. 👑 All-Time Highest Rated Anime (Scores 8.5+ & 9.0+)
        val topRatedList = cache.getTopRated(30).filter { !isCartoonPollution(it) }
        if (topRatedList.isNotEmpty()) {
            map["👑 All-Time Highest Rated Anime"] = topRatedList
            map["top_rated_anime"] = topRatedList
        }

        // 3. ⚡ Shonen & Action Battles (Action series)
        val actionList = all.filter { anime ->
            !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                g.equals("action", true) || g.equals("action & adventure", true)
            } == true
        }
        if (actionList.isNotEmpty()) {
            map["⚡ Shonen & Action Battles"] = actionList.take(30)
            map["shonen_action"] = actionList.take(30)
        }

        // 4. ⚔️ Isekai & Fantasy Adventures
        val fantasyList = all.filter { anime ->
            !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                g.equals("fantasy", true) || g.equals("sci-fi & fantasy", true) || g.equals("science fiction", true)
            } == true
        }
        if (fantasyList.isNotEmpty()) {
            map["⚔️ Isekai & Fantasy Adventures"] = fantasyList.take(30)
            map["isekai_fantasy"] = fantasyList.take(30)
        }

        // 5. 🌸 Romance & Slice of Life (STRICT: only genuine romance genre!)
        val romanceList = all.filter { anime ->
            !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                g.equals("romance", true)
            } == true
        }
        if (romanceList.isNotEmpty()) {
            map["🌸 Romance & Slice of Life"] = romanceList.take(30)
            map["romcom_slice_of_life"] = romanceList.take(30)
        }

        // 6. 👻 Supernatural & Thrillers
        val horrorList = all.filter { anime ->
            !isCartoonPollution(anime) && anime.genres?.any { g ->
                g.equals("horror", true) || g.equals("mystery", true) || g.equals("crime", true) || g.equals("thriller", true)
            } == true
        }
        if (horrorList.isNotEmpty()) {
            map["👻 Supernatural & Thrillers"] = horrorList.take(30)
            map["supernatural_thrillers"] = horrorList.take(30)
        }

        // 7. 😂 Comedy & Fun Vibes
        val comedyList = all.filter { anime ->
            !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                g.equals("comedy", true)
            } == true
        }
        if (comedyList.isNotEmpty()) {
            map["😂 Comedy & Fun Vibes"] = comedyList.take(30)
            map["comedy_fun"] = comedyList.take(30)
        }

        return map
    }

    /**
     * Returns all animation catalog items for 3-column endless scroll.
     */
    fun getAllAnimationAnime(): List<Anime> {
        return cache.getMemoryCatalog()
    }

    /**
     * Returns titles belonging to a category (for "See All" screen or pagination).
     * ZERO network call. Strictly sourced from Ani Worker catalog.
     */
    suspend fun getAnimeByCategory(category: String, page: Int = 1, pageSize: Int = 40): List<Anime> {
        val matchingList = getAllAnimeByCategory(category)
        val startIndex = (page - 1) * pageSize
        if (startIndex >= matchingList.size) return emptyList()
        val endIndex = (startIndex + pageSize).coerceAtMost(matchingList.size)
        return matchingList.subList(startIndex, endIndex)
    }

    /**
     * Returns ALL titles belonging to a category from the Ani Worker catalog without page limits.
     * Strictly filters data according to the category/genre without mixing unrelated data.
     */
    suspend fun getAllAnimeByCategory(category: String): List<Anime> {
        ensureCatalogLoaded()
        val all = cache.getMemoryCatalog()
        val c = category.lowercase().trim()

        return when {
            // Studio Masterpieces
            c.contains("masterpieces") -> {
                val studioClean = category.replace("Masterpieces", "", ignoreCase = true).trim()
                com.example.data.model.anime.AnimeCuratedSections.getStudioAnime(studioClean, all)
            }
            // Seasonal Hot Lists
            c.contains("hot list") -> {
                val yearMatch = Regex("\\b(20\\d\\d)\\b").find(category)?.value?.toIntOrNull()
                val seasonName = category.replace("Hot List", "", ignoreCase = true).replace(Regex("\\b20\\d\\d\\b"), "").trim()
                if (yearMatch != null) {
                    com.example.data.model.anime.AnimeCuratedSections.getSeasonalAnime(seasonName, yearMatch, all)
                } else {
                    all.filter { anime ->
                        seasonName.isNotBlank() && (anime.displayTitle.contains(seasonName, true) || anime.description?.contains(seasonName, true) == true)
                    }
                }
            }
            // 👻 Supernatural & Thrillers / 👻 Dark Thrills (Mystery, Horror, Crime, Thriller)
            c.contains("dark thrill") || c.contains("thrill") || c.contains("supernatural") || c.contains("mystery") || c.contains("horror") || c.contains("crime") || c == "supernatural_thrillers" -> {
                all.filter { anime ->
                    !isCartoonPollution(anime) && anime.genres?.any { g ->
                        g.equals("mystery", true) || g.equals("horror", true) || g.equals("crime", true) || g.equals("thriller", true)
                    } == true
                }
            }
            // ⚡ Shonen & Action Battles / ⚡ Action Pulse
            c.contains("action pulse") || c.contains("shonen") || c.contains("action & adventure") || c.contains("action battle") || c == "action" || c.contains("action anime") || c == "shonen_action" || c.contains("battle") -> {
                all.filter { anime ->
                    !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                        g.equals("action", true) || g.equals("action & adventure", true)
                    } == true
                }
            }
            // ⚔️ Isekai & Fantasy Adventures / ⚔️ Fantasy Realm
            c.contains("fantasy realm") || c.contains("isekai") || c.contains("fantasy & magic") || c.contains("sci-fi") || c.contains("science fiction") || c == "isekai_fantasy" || c.contains("fantasy") -> {
                all.filter { anime ->
                    !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                        g.equals("fantasy", true) || g.equals("sci-fi & fantasy", true) || g.equals("science fiction", true)
                    } == true
                }
            }
            // 🌸 Romance & Slice of Life / 🌸 Pure Romance / Sweet Love 💕
            c.contains("pure romance") || c.contains("romance") || c.contains("rom-com") || c.contains("rom com") || c.contains("slice of life") || c.contains("sweet love") || c.contains("harem") || c.contains("love stories") || c == "romance_slice_of_life" || c == "romcom_slice_of_life" -> {
                all.filter { anime ->
                    !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g ->
                        g.equals("romance", true)
                    } == true
                }
            }
            // 😂 Comedy & Fun Vibes / 😂 Comedy Zone
            c.contains("comedy zone") || c.contains("comedy") || c.contains("fun vibes") || c == "comedy_fun" -> {
                all.filter { anime ->
                    !isCartoonPollution(anime) && anime.status != "movie" && anime.genres?.any { g -> g.equals("comedy", true) } == true
                }
            }
            // 🔥 Trending Anime / 🔥 Now Trending
            c.contains("now trending") || c.contains("trending") || c == "trending_anime" -> {
                cache.getTrending(Int.MAX_VALUE).filter { !isCartoonPollution(it) }
            }
            // 👑 All-Time Highest Rated Anime / 👑 Hall of Fame
            c.contains("hall of fame") || c.contains("highest rated") || c.contains("top rated") || c.contains("top 10") || c == "top_rated_anime" -> {
                cache.getTopRated(Int.MAX_VALUE).filter { !isCartoonPollution(it) }
            }
            // Popular / Global Animation
            c.contains("popular") || c.contains("global animation") -> {
                cache.getPopular(Int.MAX_VALUE).filter { !isCartoonPollution(it) }
            }
            // Movies
            c.contains("movie") || c.contains("film") || c.contains("blockbuster") -> {
                all.filter { (it.status == "movie" || it.isMovie) && !isCartoonPollution(it) }
            }
            // Hindi Dubbed
            c.contains("hindi dubbed") || c.contains("hindi") -> {
                all.filter { (it.isHindiDubbed || it.rawDubbedBy?.contains("hindi", true) == true || it.rawSubtitle?.contains("hindi", true) == true || it.originalLanguage == "hi") && !isCartoonPollution(it) }
            }
            // Entire catalog requested explicitly
            c.contains("all animation") || c.contains("explore anime") || c == "all" || c == "all_anime" -> {
                all
            }
            // Other specific genres
            c.contains("drama") -> all.filter { !isCartoonPollution(it) && it.status != "movie" && it.genres?.any { g -> g.equals("drama", true) } == true }
            c.contains("family") || c.contains("kids") -> all.filter { it.status != "movie" && it.genres?.any { g -> g.equals("family", true) || g.equals("kids", true) } == true }
            else -> {
                val clean = category.replace(Regex("[^A-Za-z0-9 ]"), "").trim()
                if (clean.isBlank()) return emptyList()
                val genreFiltered = all.filter { anime ->
                    !isCartoonPollution(anime) && anime.genres?.any { g -> g.equals(clean, true) } == true
                }
                genreFiltered
            }
        }
    }

    /**
     * Returns ranked anime titles or movies filtered by genre keyword or theme keyword strictly from the Ani Worker catalog.
     * ZERO TMDB calls. ZERO Maki calls.
     */
    suspend fun getRankedAnimeMoviesByGenre(genreKeyword: String): List<Anime> {
        val loaded = ensureCatalogLoaded()
        val all = if (loaded.isNotEmpty()) loaded else cache.getMemoryCatalog().ifEmpty { cache.loadFromDisk() }

        val cleanKey = genreKeyword.trim().lowercase()

        // Cartoon/western animation exclusions to ensure 100% genuine anime
        val cartoonPollution = listOf("barbie", "scooby", "cats & dogs", "doraemon", "bad guys", "beyblade", "hoops", "dino girl", "winx", "transformers")

        // Curated Theme & Franchise Keywords (Harem, Romance, Doraemon, Shinchan, Pokemon, Ben 10, Naruto, Beyblade, etc.) search all series & movies
        val franchiseKeys = setOf(
            "doraemon", "shinchan", "shin-chan", "crayon shin",
            "pokemon", "pokémon", "pikachu",
            "ben 10", "ben_10", "ben10",
            "dragon ball", "dragon_ball", "goku",
            "conan", "detective conan",
            "beyblade", "digimon", "scooby", "scooby-doo",
            "naruto", "boruto",
            "one piece", "one_piece", "luffy",
            "jujutsu", "jujutsu kaisen", "gojo",
            "demon slayer", "kimetsu",
            "my hero academia", "mha",
            "hattori", "ninja hattori", "kiteretsu"
        )
        val isThemeOrFranchise = cleanKey in franchiseKeys ||
            cleanKey in setOf("harem", "romance", "love", "school", "waifu", "heartfelt", "dating")

        val basePool = (if (isThemeOrFranchise) {
            all
        } else {
            val moviesOnly = all.filter { anime ->
                (anime.status?.lowercase() == "movie" || anime.isMovie || anime.type?.lowercase() == "movie" || anime.episodes == 1) &&
                        (anime.seasonsData == null || anime.seasonsData.values.sumOf { it.size } <= 1) &&
                        anime.status?.lowercase() != "tv"
            }
            if (moviesOnly.isNotEmpty()) moviesOnly else all
        }).filter { anime ->
            val titleLow = anime.displayTitle.lowercase()
            !cartoonPollution.any { titleLow.contains(it) && !cleanKey.contains(it) }
        }

        val filtered = if (cleanKey.isNotBlank() && cleanKey != "all") {
            when (cleanKey) {
                "harem" -> basePool.filter { anime ->
                    val titleLow = anime.displayTitle.lowercase()
                    if (titleLow.contains("tokyo revengers") || titleLow.contains("kiteretsu") || titleLow.contains("mononoke")) return@filter false

                    val text = "${anime.displayTitle} ${anime.description} ${anime.genres?.joinToString(" ")}".lowercase()
                    
                    val isDirectMatch = text.contains("harem") || text.contains("girlfriend") || text.contains("dating sim") ||
                            text.contains("losing heroines") || text.contains("married couple, but not lovers") ||
                            text.contains("waifu") || text.contains("otome games") || text.contains("rent-a-girlfriend")
                    
                    val isBrideOrFiancee = (text.contains("fiancée") || text.contains("fiancee") || text.contains("bride") || text.contains("heroines")) &&
                            (anime.genres?.any { g -> g.contains("comedy", true) || g.contains("romance", true) || g.contains("drama", true) } == true)
                    
                    val isRomComHit = titleLow.contains("angel next door") || titleLow.contains("alya sometimes hides") ||
                            titleLow.contains("yamada-kun") || titleLow.contains("kamisama kiss") || titleLow.contains("cuckoos")

                    isDirectMatch || isBrideOrFiancee || isRomComHit
                }
                "romance", "love", "heartfelt" -> basePool.filter { anime ->
                    val titleLow = anime.displayTitle.lowercase()
                    if (titleLow.contains("tokyo revengers") || titleLow.contains("kiteretsu") || titleLow.contains("love, death & robots")) return@filter false

                    val hasRomanceGenre = anime.genres?.any { it.contains("romance", ignoreCase = true) } == true
                    val text = "${anime.displayTitle} ${anime.description} ${anime.genres?.joinToString(" ")}".lowercase()
                    val hasRomanceKeywords = text.contains("love story") || text.contains("marriage") || text.contains("couple") ||
                            text.contains("dating") || text.contains("bride") || text.contains("romantic") || text.contains("confession") ||
                            text.contains("first love") || text.contains("girlfriend") || text.contains("sweet agony") ||
                            text.contains("contract marriage") || text.contains("in love") || text.contains("wedding")

                    hasRomanceGenre || hasRomanceKeywords
                }
                "school", "waifu" -> basePool.filter { anime ->
                    val text = "${anime.displayTitle} ${anime.description} ${anime.genres?.joinToString(" ")}".lowercase()
                    val hasSchoolKw = text.contains("high school") || text.contains("academy") || text.contains("classroom of the elite") ||
                            text.contains("akebi") || text.contains("demon school! iruma-kun") || text.contains("school uniform") ||
                            text.contains("gyaru") || text.contains("losing heroines") || text.contains("alya sometimes hides") ||
                            text.contains("angel next door") || text.contains("married couple") || text.contains("girls' frontline") ||
                            text.contains("dress-up darling") || text.contains("bunny girl senpai") || text.contains("fruits basket") ||
                            text.contains("kaguya-sama")
                    hasSchoolKw
                }
                "doraemon" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    val d = anime.description?.lowercase() ?: ""
                    t.contains("doraemon") || t.contains("nobita") || t.contains("stand by me doraemon") || d.contains("doraemon")
                }
                "shinchan", "shin-chan", "crayon shin" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    val d = anime.description?.lowercase() ?: ""
                    t.contains("shinchan") || t.contains("shin-chan") || t.contains("shin chan") || t.contains("nohara") || d.contains("shin-chan") || d.contains("shinchan")
                }
                "pokemon", "pokémon", "pikachu" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    val d = anime.description?.lowercase() ?: ""
                    t.contains("pokemon") || t.contains("pokémon") || t.contains("pikachu") || d.contains("pokémon")
                }
                "ben 10", "ben_10", "ben10" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    val d = anime.description?.lowercase() ?: ""
                    t.contains("ben 10") || t.contains("ben10") || d.contains("omnitrix") || d.contains("ben tennyson")
                }
                "dragon_ball", "dragon ball", "goku" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("dragon ball")
                }
                "conan", "detective conan" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    val d = anime.description?.lowercase() ?: ""
                    t.contains("detective conan") || t.contains("case closed") || (t.contains("conan") && !t.contains("barbarian")) || d.contains("conan edogawa")
                }
                "beyblade" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    val d = anime.description?.lowercase() ?: ""
                    t.contains("beyblade") || d.contains("beyblade")
                }
                "digimon" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("digimon")
                }
                "scooby", "scooby-doo" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("scooby")
                }
                "naruto", "boruto" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("naruto") || t.contains("boruto") || t.contains("shippuden")
                }
                "one_piece", "one piece", "luffy" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("one piece")
                }
                "jujutsu", "jujutsu kaisen", "gojo" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("jujutsu")
                }
                "demon slayer", "kimetsu" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("demon slayer") || t.contains("kimetsu")
                }
                "my hero academia", "mha" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("my hero academia") || t.contains("boku no hero")
                }
                "hattori", "ninja hattori", "kiteretsu" -> all.filter { anime ->
                    val t = anime.displayTitle.lowercase()
                    t.contains("hattori") || t.contains("kiteretsu") || t.contains("perman")
                }
                else -> basePool.filter { anime ->
                    val normalizedKey = when (cleanKey) {
                        "sci-fi", "science fiction", "sci fi" -> "sci"
                        else -> cleanKey
                    }
                    val text = "${anime.displayTitle} ${anime.description}".lowercase()
                    anime.genres?.any { g ->
                        val gl = g.lowercase()
                        gl.contains(normalizedKey) || normalizedKey.contains(gl)
                    } == true || text.contains(normalizedKey)
                }
            }
        } else {
            basePool
        }

        val finalList = if (filtered.isNotEmpty() || cleanKey in franchiseKeys) filtered else basePool
        return finalList.distinctBy { it.id }.sortedWith(
            compareByDescending<Anime> { it.averageScore ?: 0 }
                .thenByDescending { it.seasonYear ?: 0 }
        )
    }

    /**
     * Retrieves details for a specific Anime by numeric ID from local cache.
     * ZERO network call.
     */
    fun isWorkerAnime(id: Int): Boolean {
        return cache.getAnimeById(id) != null
    }

    suspend fun getAnimeDetails(id: Int): Anime? {
        ensureCatalogLoaded()
        return cache.getAnimeById(id)
    }

    /**
     * Retrieves details for a specific Anime by raw string ID (e.g. "anime_1788167253377") from local cache.
     * ZERO network call.
     */
    suspend fun getAnimeByRawId(rawId: String): Anime? {
        ensureCatalogLoaded()
        return cache.getAnimeByRawId(rawId)
    }

    /**
     * Retrieves episode list for a specific season of an Anime from local seasonsData.
     * ZERO network call.
     */
    suspend fun getSeasonEpisodes(animeId: Int, seasonNumber: Int): List<TmdbEpisode> {
        ensureCatalogLoaded()
        val anime = cache.getAnimeById(animeId) ?: return emptyList()

        // If it's purely a movie without multiple episodes, return single movie episode
        if (anime.isMovie && (anime.seasonsData.isNullOrEmpty() || anime.seasonsData.values.all { it.size <= 1 })) {
            return listOf(
                TmdbEpisode(
                    id = 1,
                    name = anime.displayTitle,
                    episode_number = 1,
                    overview = anime.description,
                    still_path = null
                )
            )
        }

        // Look up season in seasonsData
        val sKey = seasonNumber.toString()
        val rawEpList = anime.seasonsData?.get(sKey)
            ?: anime.seasonsData?.get("1")
            ?: anime.seasonsData?.values?.firstOrNull()

        if (!rawEpList.isNullOrEmpty()) {
            return rawEpList.map { rawEp ->
                TmdbEpisode(
                    id = rawEp.epNum,
                    name = "Episode ${rawEp.epNum}",
                    episode_number = rawEp.epNum,
                    overview = null,
                    still_path = null
                )
            }
        }

        // Fallback placeholder episodes if seasonsData key is missing
        val totalEpisodes = anime.episodes ?: 12
        return (1..totalEpisodes).map { num ->
            TmdbEpisode(
                id = num,
                name = "Episode $num",
                episode_number = num,
                overview = null,
                still_path = null
            )
        }
    }

    /**
     * Fast local search query with ZERO network call.
     */
    suspend fun searchAnime(
        query: String,
        genre: String? = null,
        contentType: String = "All"
    ): List<Anime> {
        ensureCatalogLoaded()
        return cache.search(query, genre, contentType)
    }

    /**
     * Finds similar anime recommendations strictly from the Ani Worker / JSON catalog.
     * Matches by shared genres, content type (movie/series), and rating.
     * ZERO external API calls (No TMDB, No AniList).
     */
    suspend fun getSimilarAnime(anime: Anime, limit: Int = 18): List<Anime> {
        ensureCatalogLoaded()
        val all = cache.getMemoryCatalog().ifEmpty {
            try {
                getAnimeCatalogFlow().first()
            } catch (e: Exception) {
                emptyList()
            }
        }
        if (all.isEmpty()) return emptyList()

        val currentId = anime.id
        val currentTitle = anime.displayTitle.lowercase()
        val currentGenres = anime.genres?.map { it.trim().lowercase() } ?: emptyList()
        val isMovie = anime.isMovie || anime.status?.lowercase() == "movie"

        val candidates = all.filter { it.id != currentId && !it.displayTitle.equals(currentTitle, ignoreCase = true) }
        if (candidates.isEmpty()) return emptyList()

        val ranked = candidates.map { candidate ->
            var score = 0
            val candidateGenres = candidate.genres?.map { it.trim().lowercase() } ?: emptyList()
            for (g in currentGenres) {
                if (candidateGenres.any { it == g || it.contains(g) || g.contains(it) }) {
                    score += 3
                }
            }
            val candidateIsMovie = candidate.isMovie || candidate.status?.lowercase() == "movie"
            if (candidateIsMovie == isMovie) {
                score += 2
            }
            if (anime.isHindiDubbed && candidate.isHindiDubbed) {
                score += 1
            }
            score += ((candidate.averageScore ?: 0) / 20)
            Pair(candidate, score)
        }
        .sortedWith(
            compareByDescending<Pair<Anime, Int>> { it.second }
                .thenByDescending { it.first.averageScore ?: 0 }
        )
        .map { it.first }

        return if (ranked.isNotEmpty()) {
            ranked.take(limit)
        } else {
            cache.getTrending(limit).filter { it.id != currentId }
        }
    }
}
