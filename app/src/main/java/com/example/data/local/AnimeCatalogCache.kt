package com.example.data.local

import android.content.Context
import android.util.Log
import com.example.data.model.Anime
import com.example.data.model.anime.AnimeRawItem
import com.example.data.model.anime.toDomainAnime
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.*
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Production-ready Multi-Tier Cache Layer for the Anime Catalog:
 * 1. Fast In-Memory Cache with Pre-Computed Index Maps (O(1) lookups & instant category filtering)
 * 2. Persistent Disk Cache (GZIP-compressed JSON in internal filesDir, surviving app restarts)
 * 3. Thread-Safe Mutex to prevent duplicate concurrent disk writes or network requests
 */
class AnimeCatalogCache(private val context: Context) {

    companion object {
        private const val TAG = "AnimeCatalogCache"
        private const val CACHE_FILE_NAME = "anime_catalog_v1.json.gz"
        private const val META_PREFS = "anime_catalog_metadata"
        private const val KEY_LAST_FETCH_TIME = "last_fetch_timestamp"
        private const val KEY_ETAG = "last_etag"
        private const val KEY_COUNT = "last_item_count"

        // Cache considered fresh for 24 hours so Worker is called at most once per day
        const val CACHE_FRESHNESS_DURATION_MS = 24 * 60 * 60 * 1000L // 24 Hours
    }

    private val moshi = Moshi.Builder()
        .build()

    private val listType = Types.newParameterizedType(List::class.java, AnimeRawItem::class.java)
    private val rawListAdapter = moshi.adapter<List<AnimeRawItem>>(listType)

    private val metaPrefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
    private val diskMutex = Mutex()

    // -------------------------------------------------------------
    // In-Memory Cached State & Indices (Volatile for immediate memory visibility)
    // -------------------------------------------------------------
    @Volatile
    private var memoryCatalog: List<Anime> = emptyList()

    @Volatile
    private var memoryRawItems: List<AnimeRawItem> = emptyList()

    @Volatile
    private var idIndex: Map<Int, Anime> = emptyMap()

    @Volatile
    private var rawIdIndex: Map<String, Anime> = emptyMap()

    @Volatile
    private var genreIndex: Map<String, List<Anime>> = emptyMap()

    @Volatile
    private var trendingCache: List<Anime> = emptyList()

    @Volatile
    private var popularCache: List<Anime> = emptyList()

    @Volatile
    private var topRatedCache: List<Anime> = emptyList()

    @Volatile
    private var moviesCache: List<Anime> = emptyList()

    @Volatile
    private var seriesCache: List<Anime> = emptyList()

    init {
        // Do not purge valid cache on startup so offline & fast launches work immediately
    }

    fun purgeLegacyCache() {
        try {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (file.exists()) {
                file.delete()
            }
            metaPrefs.edit().clear().apply()
            memoryCatalog = emptyList()
            memoryRawItems = emptyList()
            idIndex = emptyMap()
            rawIdIndex = emptyMap()
            genreIndex = emptyMap()
            trendingCache = emptyList()
            popularCache = emptyList()
            topRatedCache = emptyList()
            moviesCache = emptyList()
            seriesCache = emptyList()
        } catch (_: Exception) {}
    }

    /**
     * Checks whether in-memory cache is populated
     */
    fun hasMemoryCache(): Boolean = memoryCatalog.isNotEmpty()

    /**
     * Gets immediate in-memory catalog
     */
    fun getMemoryCatalog(): List<Anime> = memoryCatalog

    /**
     * Returns true if local persistent cache file exists on disk
     */
    fun hasDiskCache(): Boolean {
        val file = File(context.filesDir, CACHE_FILE_NAME)
        return file.exists() && file.length() > 1024
    }

    /**
     * Returns true if cache is older than CACHE_FRESHNESS_DURATION_MS (24 Hours)
     */
    fun isCacheStale(): Boolean {
        val lastFetch = metaPrefs.getLong(KEY_LAST_FETCH_TIME, 0L)
        return (System.currentTimeMillis() - lastFetch) > CACHE_FRESHNESS_DURATION_MS
    }

    /**
     * Resets the 24-hour freshness timestamp when ETag 304 Not Modified is received.
     */
    fun markCacheFresh() {
        metaPrefs.edit().putLong(KEY_LAST_FETCH_TIME, System.currentTimeMillis()).apply()
    }

    fun getLastEtag(): String? = metaPrefs.getString(KEY_ETAG, null)

    /**
     * Loads the catalog from local persistent encrypted GZIP disk cache into memory.
     * Operates safely on Dispatchers.IO.
     */
    suspend fun loadFromDisk(): List<Anime> = withContext(Dispatchers.IO) {
        diskMutex.withLock {
            if (memoryCatalog.isNotEmpty()) {
                return@withLock memoryCatalog
            }

            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (!file.exists() || file.length() <= 0) {
                return@withLock emptyList()
            }

            try {
                val startTime = System.currentTimeMillis()
                val rawItems: List<AnimeRawItem> = FileInputStream(file).use { fis ->
                    GZIPInputStream(fis).use { gis ->
                        InputStreamReader(gis, Charsets.UTF_8).use { reader ->
                            val rawStored = reader.readText()
                            val jsonString = com.example.data.security.AppSecurityUtil.decryptFromDiskCache(rawStored)
                            if (jsonString.isNullOrBlank()) {
                                emptyList()
                            } else {
                                rawListAdapter.fromJson(jsonString) ?: emptyList()
                            }
                        }
                    }
                }

                if (rawItems.isNotEmpty()) {
                    populateMemoryState(rawItems)
                    val elapsed = System.currentTimeMillis() - startTime
                    Log.d(TAG, "Loaded ${rawItems.size} anime titles from encrypted persistent disk cache in ${elapsed}ms")
                }

                return@withLock memoryCatalog
            } catch (e: Exception) {
                Log.e(TAG, "Failed reading persistent anime cache from disk", e)
                return@withLock emptyList()
            }
        }
    }

    /**
     * Atomically writes raw items to persistent encrypted GZIP disk cache and updates in-memory indices.
     */
    suspend fun saveToDisk(rawItems: List<AnimeRawItem>, etag: String? = null) = withContext(Dispatchers.IO) {
        if (rawItems.isEmpty()) return@withContext

        diskMutex.withLock {
            try {
                val startTime = System.currentTimeMillis()
                val tempFile = File(context.filesDir, "$CACHE_FILE_NAME.tmp")
                val targetFile = File(context.filesDir, CACHE_FILE_NAME)

                val plainJson = rawListAdapter.toJson(rawItems)
                val encryptedPayload = com.example.data.security.AppSecurityUtil.encryptForDiskCache(plainJson)
                    .ifBlank { plainJson }

                FileOutputStream(tempFile).use { fos ->
                    GZIPOutputStream(fos).use { gzos ->
                        OutputStreamWriter(gzos, Charsets.UTF_8).use { writer ->
                            writer.write(encryptedPayload)
                            writer.flush()
                        }
                    }
                }

                // Atomic rename
                if (tempFile.exists()) {
                    if (targetFile.exists()) targetFile.delete()
                    val renamed = tempFile.renameTo(targetFile)
                    if (!renamed) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                }

                // Save metadata
                metaPrefs.edit()
                    .putLong(KEY_LAST_FETCH_TIME, System.currentTimeMillis())
                    .putInt(KEY_COUNT, rawItems.size)
                    .putString(KEY_ETAG, etag)
                    .apply()

                // Update memory state
                populateMemoryState(rawItems)

                val elapsed = System.currentTimeMillis() - startTime
                Log.d(TAG, "Saved ${rawItems.size} anime items to encrypted disk cache in ${elapsed}ms (file size: ${targetFile.length() / 1024} KB)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write persistent anime disk cache", e)
            }
        }
    }

    /**
     * Builds fast in-memory indexes from raw items
     */
    private fun populateMemoryState(rawItems: List<AnimeRawItem>) {
        memoryRawItems = rawItems
        val domainList = rawItems.map { it.toDomainAnime() }
        memoryCatalog = domainList

        // 1. By ID index
        val idMap = HashMap<Int, Anime>(domainList.size)
        val rawIdMap = HashMap<String, Anime>(domainList.size)
        domainList.forEach { anime ->
            idMap[anime.id] = anime
            anime.rawId?.let { rawIdMap[it] = anime }
        }
        idIndex = idMap
        rawIdIndex = rawIdMap

        // 2. Pre-index by Genres for instant O(1) category lookups
        val gMap = HashMap<String, MutableList<Anime>>()
        domainList.forEach { anime ->
            anime.genres?.forEach { g ->
                val key = g.trim().lowercase()
                gMap.getOrPut(key) { ArrayList() }.add(anime)
            }
        }
        genreIndex = gMap

        // 3. Pre-sort Distinct Trending, Popular & Top Rated
        // Trending: Prioritize hot ongoing & high-velocity franchises
        val trendingKeywords = listOf(
            "solo leveling", "demon slayer", "jujutsu kaisen", "chainsaw man",
            "dragon ball daima", "kaiju no. 8", "wind breaker", "bleach",
            "blue lock", "dandadan", "oshi no ko", "attack on titan",
            "spy x family", "frieren", "baki", "ranma"
        )
        val trendingList = mutableListOf<Anime>()
        val unassignedForTrending = domainList.toMutableList()
        for (kw in trendingKeywords) {
            val matched = unassignedForTrending.filter { it.displayTitle.contains(kw, ignoreCase = true) }
            trendingList.addAll(matched)
            unassignedForTrending.removeAll(matched)
        }
        trendingList.addAll(
            unassignedForTrending.sortedWith(
                compareByDescending<Anime> { it.averageScore ?: 0 }
                    .thenByDescending { it.episodes ?: 0 }
            )
        )
        trendingCache = trendingList.distinctBy { it.id }

        // All-Time Highest Rated: Strictly by score out of 100
        topRatedCache = domainList.sortedWith(
            compareByDescending<Anime> { it.averageScore ?: 0 }
                .thenByDescending { it.episodes ?: 0 }
        )

        // Popular: Long-running classic giants, mass appeal & episode counts
        val popularKeywords = listOf(
            "naruto", "one piece", "dragon ball", "hunter x hunter",
            "death note", "fullmetal alchemist", "my hero academia",
            "fairy tail", "black clover", "haikyu", "tokyo ghoul", "sword art"
        )
        val popularList = mutableListOf<Anime>()
        val unassignedForPopular = domainList.toMutableList()
        for (kw in popularKeywords) {
            val matched = unassignedForPopular.filter { it.displayTitle.contains(kw, ignoreCase = true) }
            popularList.addAll(matched)
            unassignedForPopular.removeAll(matched)
        }
        popularList.addAll(unassignedForPopular.sortedByDescending { it.episodes ?: 0 })
        popularCache = popularList.distinctBy { it.id }

        moviesCache = domainList.filter { it.status == "movie" }
        seriesCache = domainList.filter { it.status != "movie" }
    }

    // -------------------------------------------------------------
    // Fast O(1) In-Memory Lookup APIs
    // -------------------------------------------------------------

    fun getAnimeById(id: Int): Anime? = idIndex[id]

    fun getAnimeByRawId(rawId: String): Anime? = rawIdIndex[rawId]

    fun findAnimeByTitle(title: String): Anime? {
        val clean = title.trim().lowercase()
        if (clean.isBlank()) return null
        return memoryCatalog.firstOrNull { anime ->
            val t = anime.displayTitle.trim().lowercase()
            t == clean || t.contains(clean) || clean.contains(t)
        }
    }

    fun getTrending(limit: Int = 40): List<Anime> = trendingCache.take(limit)

    fun getPopular(limit: Int = 40): List<Anime> = popularCache.take(limit)

    fun getTopRated(limit: Int = 40): List<Anime> = topRatedCache.take(limit)

    fun getMovies(limit: Int = 50): List<Anime> = moviesCache.take(limit)

    fun getSeries(limit: Int = 50): List<Anime> = seriesCache.take(limit)

    fun getAnimeByGenre(genre: String, limit: Int = 50): List<Anime> {
        val key = genre.trim().lowercase()
        return (genreIndex[key] ?: emptyList()).take(limit)
    }

    /**
     * Instant local in-memory search with scoring
     */
    fun search(query: String, genreFilter: String? = null, contentType: String = "All"): List<Anime> {
        val q = query.trim().lowercase()
        val g = genreFilter?.trim()?.lowercase()

        return memoryCatalog.filter { anime ->
            // Filter by contentType
            val matchesType = when (contentType.lowercase()) {
                "movies" -> anime.status == "movie"
                "series" -> anime.status != "movie"
                else -> true
            }
            if (!matchesType) return@filter false

            // Filter by genre
            val matchesGenre = if (!g.isNullOrBlank()) {
                when {
                    g.contains("hindi", ignoreCase = true) -> {
                        anime.isHindiDubbed || !anime.rawDubbedBy.isNullOrBlank() || anime.rawSubtitle?.contains("hindi", ignoreCase = true) == true || anime.originalLanguage == "hi"
                    }
                    g.contains("movie", ignoreCase = true) -> {
                        anime.status == "movie" || anime.isMovie
                    }
                    g.contains("highest rated", ignoreCase = true) -> {
                        (anime.averageScore ?: 0) >= 80
                    }
                    g.contains("rom-com", ignoreCase = true) -> {
                        anime.genres?.any { it.contains("romance", true) || it.contains("comedy", true) } == true
                    }
                    g.contains("slice of life", ignoreCase = true) -> {
                        anime.genres?.any { it.contains("slice of life", true) || it.contains("comedy", true) } == true
                    }
                    else -> {
                        val cleanG = g.replace("-", " ")
                        anime.genres?.any { it.lowercase() == g || it.lowercase().contains(g) || it.lowercase().contains(cleanG) } == true
                    }
                }
            } else true
            if (!matchesGenre) return@filter false

            // Match query against title, synopsis, genres, quality
            if (q.isBlank()) return@filter true

            val isHindiQuery = q.contains("hindi")
            if (isHindiQuery && (anime.isHindiDubbed || !anime.rawDubbedBy.isNullOrBlank() || anime.rawSubtitle?.contains("hindi", ignoreCase = true) == true)) {
                return@filter true
            }

            anime.displayTitle.lowercase().contains(q) ||
                anime.description?.lowercase()?.contains(q) == true ||
                anime.genres?.any { it.lowercase().contains(q) } == true ||
                anime.rawDubbedBy?.lowercase()?.contains(q) == true
        }.sortedWith(
            compareByDescending<Anime> {
                // Exact title start matches score highest
                val t = it.displayTitle.lowercase()
                when {
                    t == q -> 100
                    t.startsWith(q) -> 50
                    t.contains(q) -> 25
                    else -> 0
                }
            }.thenByDescending { it.averageScore ?: 0 }
        )
    }
}
