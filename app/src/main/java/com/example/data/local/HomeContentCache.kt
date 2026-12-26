package com.example.data.local

import android.content.Context
import android.util.Log
import com.example.data.model.Anime
import com.example.data.moviebox.MobileCategoryFilterChip
import com.example.data.moviebox.MobileFranchiseShelf
import com.example.data.moviebox.MovieBoxCastMember
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@JsonClass(generateAdapter = true)
data class ChartEntryCache(
    val id: String = "",
    val name: String = ""
)

@JsonClass(generateAdapter = true)
data class RankedShelfCacheEntry(
    val title: String = "",
    val tabs: Map<String, List<Anime>> = emptyMap()
)

/**
 * Full persistent bundle representing the cached Home Screen content:
 * - Hero, Trending, Popular Movies & TV
 * - Dynamic Home Categories & Tabbed Movie/Series Shelves
 * - Franchise Collections, Top Charts, Popular Stars, Endless Grid seed, and Trending Search pills
 */
@JsonClass(generateAdapter = true)
data class HomeCachedData(
    val trendingHome: List<Anime> = emptyList(),
    val popularMovies: List<Anime> = emptyList(),
    val homeCategories: Map<String, List<Anime>> = emptyMap(),
    val heroItems: List<Anime> = emptyList(),
    val popularTvShows: List<Anime> = emptyList(),
    val tabbedMovieShelves: Map<String, List<Anime>> = emptyMap(),
    val tabbedSeriesShelves: Map<String, List<Anime>> = emptyMap(),
    val collectionShelves: List<MobileFranchiseShelf> = emptyList(),
    val rankingCharts: List<ChartEntryCache> = emptyList(),
    val stars: List<MovieBoxCastMember> = emptyList(),
    val mostTrendingGrid: List<Anime> = emptyList(),
    val everyoneSearchTerms: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class AnimeCachedData(
    val heroItems: List<Anime> = emptyList(),
    val tabbedRankings: Map<String, List<Anime>> = emptyMap(),
    val collectionShelves: List<MobileFranchiseShelf> = emptyList(),
    val categories: Map<String, List<Anime>> = emptyMap(),
    val trendingAnime: List<Anime> = emptyList(),
    val popularAnime: List<Anime> = emptyList(),
    val allAnimation: List<Anime> = emptyList(),
    val filterChips: List<com.example.data.moviebox.MobileCategoryFilterChip> = emptyList(),
    val cacheVersion: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class CategoryHubCachedEntry(
    val heroItems: List<Anime> = emptyList(),
    val shelves: Map<String, List<Anime>> = emptyMap(),
    val items: List<Anime> = emptyList(),
    val currentPage: Int = 1,
    val hasMore: Boolean = true,
    val officialFilterChips: List<MobileCategoryFilterChip> = emptyList(),
    val multiTabRankings: List<RankedShelfCacheEntry> = emptyList(),
    val customStars: List<MovieBoxCastMember> = emptyList(),
    val collectionShelves: List<MobileFranchiseShelf> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class CategoryHubsCachedMap(
    val entries: Map<String, CategoryHubCachedEntry> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * High-performance, offline-first persistent disk cache for Home, Anime, and Category Hubs.
 * Stores GZIP-compressed JSON in internal app filesDir so cold starts render in ~15-30ms
 * with Stale-While-Revalidate (SWR) freshness gating.
 */
class HomeContentCache private constructor(private val context: Context) {

    companion object {
        private const val TAG = "HomeContentCache"
        private const val HOME_CACHE_FILE = "home_content_cache_v2.json.gz"
        private const val ANIME_CACHE_FILE = "anime_content_cache_v2.json.gz"
        private const val HUBS_CACHE_FILE = "category_hubs_cache_v2.json.gz"
        private const val PREFS_NAME = "home_content_cache_meta"
        private const val KEY_LAST_FETCH_TIME = "last_home_fetch_time"

        // Freshness TTL: skip redundant startup & tab-switch reloads for 24 hours (Pull-to-Refresh always refreshes live)
        const val CACHE_FRESHNESS_DURATION_MS = 24 * 60 * 60 * 1000L

        @Volatile
        private var INSTANCE: HomeContentCache? = null

        fun getInstance(context: Context): HomeContentCache {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: HomeContentCache(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val moshi = Moshi.Builder()
        .build()

    private val homeAdapter = moshi.adapter(HomeCachedData::class.java)
    private val animeAdapter = moshi.adapter(AnimeCachedData::class.java)
    private val hubsAdapter = moshi.adapter(CategoryHubsCachedMap::class.java)

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val homeMutex = Mutex()
    private val animeMutex = Mutex()
    private val hubsMutex = Mutex()

    @Volatile
    private var memoryCache: HomeCachedData? = null

    @Volatile
    private var animeMemoryCache: AnimeCachedData? = null

    @Volatile
    private var hubsMemoryCache: CategoryHubsCachedMap? = null

    fun hasMemoryCache(): Boolean {
        val cached = memoryCache
        return cached != null && (cached.trendingHome.isNotEmpty() || cached.homeCategories.isNotEmpty())
    }

    fun getMemoryCache(): HomeCachedData? = memoryCache

    fun getAnimeMemoryCache(): AnimeCachedData? = animeMemoryCache

    fun hasDiskCache(): Boolean {
        val file = File(context.filesDir, HOME_CACHE_FILE)
        return file.exists() && file.length() > 50
    }

    fun hasAnimeDiskCache(): Boolean {
        val file = File(context.filesDir, ANIME_CACHE_FILE)
        return file.exists() && file.length() > 50
    }

    fun hasCache(): Boolean = hasMemoryCache() || hasDiskCache()

    fun isCacheStale(): Boolean {
        return !isHomeCacheFresh(memoryCache)
    }

    fun isHomeCacheFresh(cached: HomeCachedData? = memoryCache): Boolean {
        if (cached == null) return false
        val hasCore = cached.trendingHome.isNotEmpty() || cached.homeCategories.isNotEmpty()
        if (!hasCore) return false
        val age = System.currentTimeMillis() - cached.timestamp
        return age in 0 until CACHE_FRESHNESS_DURATION_MS
    }

    fun isAnimeCacheFresh(cached: AnimeCachedData? = animeMemoryCache): Boolean {
        if (cached == null) return false
        val hasCore = cached.trendingAnime.isNotEmpty() || cached.categories.isNotEmpty()
        if (!hasCore) return false
        val age = System.currentTimeMillis() - cached.timestamp
        return age in 0 until CACHE_FRESHNESS_DURATION_MS
    }

    fun isCategoryHubFresh(entry: CategoryHubCachedEntry?): Boolean {
        if (entry == null) return false
        if (entry.shelves.isEmpty() && entry.items.isEmpty()) return false
        val age = System.currentTimeMillis() - entry.timestamp
        return age in 0 until CACHE_FRESHNESS_DURATION_MS
    }

    private fun <T> readGzipJson(file: File, fromJson: (String) -> T?): T? {
        if (!file.exists() || file.length() <= 30) return null
        return try {
            FileInputStream(file).use { fis ->
                GZIPInputStream(fis).use { gis ->
                    InputStreamReader(gis, Charsets.UTF_8).use { reader ->
                        fromJson(reader.readText())
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading ${file.name} from disk", e)
            null
        }
    }

    private fun writeGzipJson(fileName: String, jsonString: String) {
        val tempFile = File(context.filesDir, "$fileName.tmp")
        val targetFile = File(context.filesDir, fileName)
        FileOutputStream(tempFile).use { fos ->
            GZIPOutputStream(fos).use { gzos ->
                OutputStreamWriter(gzos, Charsets.UTF_8).use { writer ->
                    writer.write(jsonString)
                    writer.flush()
                }
            }
        }
        if (tempFile.exists()) {
            if (targetFile.exists()) targetFile.delete()
            val renamed = tempFile.renameTo(targetFile)
            if (!renamed) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        }
    }

    suspend fun loadFromDisk(): HomeCachedData? = withContext(Dispatchers.IO) {
        homeMutex.withLock {
            memoryCache?.let { return@withLock it }
            val startTime = System.currentTimeMillis()
            val file = File(context.filesDir, HOME_CACHE_FILE)
            val cachedData = readGzipJson(file) { homeAdapter.fromJson(it) }
            if (cachedData != null && (cachedData.trendingHome.isNotEmpty() || cachedData.homeCategories.isNotEmpty())) {
                memoryCache = cachedData
                val elapsed = System.currentTimeMillis() - startTime
                Log.d(TAG, "Loaded Home disk cache in ${elapsed}ms (${cachedData.trendingHome.size} trending, ${cachedData.homeCategories.size} categories)")
                return@withLock cachedData
            }
            return@withLock null
        }
    }

    suspend fun saveToDisk(data: HomeCachedData) = withContext(Dispatchers.IO) {
        if (data.trendingHome.isEmpty() && data.homeCategories.isEmpty()) return@withContext
        homeMutex.withLock {
            try {
                val startTime = System.currentTimeMillis()
                val existing = memoryCache ?: readGzipJson(File(context.filesDir, HOME_CACHE_FILE)) {
                    homeAdapter.fromJson(it)
                }
                // Preserve async-enriched fields (stars / search terms / charts) when saving core home feed
                val merged = data.copy(
                    stars = data.stars.ifEmpty { existing?.stars.orEmpty() },
                    rankingCharts = data.rankingCharts.ifEmpty { existing?.rankingCharts.orEmpty() },
                    everyoneSearchTerms = data.everyoneSearchTerms.ifEmpty { existing?.everyoneSearchTerms.orEmpty() }
                )
                memoryCache = merged
                writeGzipJson(HOME_CACHE_FILE, homeAdapter.toJson(merged))
                prefs.edit().putLong(KEY_LAST_FETCH_TIME, merged.timestamp).apply()
                val targetFile = File(context.filesDir, HOME_CACHE_FILE)
                Log.d(TAG, "Persisted Home disk cache in ${System.currentTimeMillis() - startTime}ms (${targetFile.length() / 1024} KB)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist Home cache", e)
            }
        }
    }

    suspend fun updateHomeExtras(
        stars: List<MovieBoxCastMember>? = null,
        rankingCharts: List<ChartEntryCache>? = null,
        everyoneSearchTerms: List<String>? = null
    ) = withContext(Dispatchers.IO) {
        homeMutex.withLock {
            val current = memoryCache ?: readGzipJson(File(context.filesDir, HOME_CACHE_FILE)) {
                homeAdapter.fromJson(it)
            } ?: return@withLock
            val updated = current.copy(
                stars = stars?.takeIf { it.isNotEmpty() } ?: current.stars,
                rankingCharts = rankingCharts?.takeIf { it.isNotEmpty() } ?: current.rankingCharts,
                everyoneSearchTerms = everyoneSearchTerms?.takeIf { it.isNotEmpty() } ?: current.everyoneSearchTerms
            )
            if (updated != current) {
                try {
                    memoryCache = updated
                    writeGzipJson(HOME_CACHE_FILE, homeAdapter.toJson(updated))
                } catch (e: Exception) {
                    Log.e(TAG, "Failed updating Home extras cache", e)
                }
            }
        }
    }

    suspend fun loadAnimeFromDisk(): AnimeCachedData? = withContext(Dispatchers.IO) {
        animeMutex.withLock {
            animeMemoryCache?.let { return@withLock it }
            val startTime = System.currentTimeMillis()
            val file = File(context.filesDir, ANIME_CACHE_FILE)
            val cached = readGzipJson(file) { animeAdapter.fromJson(it) }
            if (cached != null && (cached.trendingAnime.isNotEmpty() || cached.categories.isNotEmpty())) {
                animeMemoryCache = cached
                Log.d(TAG, "Loaded Anime disk cache in ${System.currentTimeMillis() - startTime}ms (${cached.categories.size} shelves)")
                return@withLock cached
            }
            return@withLock null
        }
    }

    suspend fun saveAnimeToDisk(data: AnimeCachedData) = withContext(Dispatchers.IO) {
        if (data.trendingAnime.isEmpty() && data.categories.isEmpty()) return@withContext
        animeMutex.withLock {
            try {
                animeMemoryCache = data
                writeGzipJson(ANIME_CACHE_FILE, animeAdapter.toJson(data))
            } catch (e: Exception) {
                Log.e(TAG, "Failed persisting Anime cache", e)
            }
        }
    }

    suspend fun loadCategoryHubsFromDisk(): Map<String, CategoryHubCachedEntry> = withContext(Dispatchers.IO) {
        hubsMutex.withLock {
            hubsMemoryCache?.let { return@withLock it.entries }
            val file = File(context.filesDir, HUBS_CACHE_FILE)
            val parsed = readGzipJson(file) { hubsAdapter.fromJson(it) }
            if (parsed != null) {
                hubsMemoryCache = parsed
                return@withLock parsed.entries
            }
            return@withLock emptyMap()
        }
    }

    suspend fun upsertCategoryHubToDisk(key: String, entry: CategoryHubCachedEntry) = withContext(Dispatchers.IO) {
        if (entry.items.isEmpty() && entry.shelves.isEmpty()) return@withContext
        hubsMutex.withLock {
            try {
                val existing = hubsMemoryCache ?: readGzipJson(File(context.filesDir, HUBS_CACHE_FILE)) {
                    hubsAdapter.fromJson(it)
                } ?: CategoryHubsCachedMap()
                val updatedMap = existing.entries.toMutableMap()
                updatedMap[key] = entry
                val next = CategoryHubsCachedMap(entries = updatedMap, timestamp = System.currentTimeMillis())
                hubsMemoryCache = next
                writeGzipJson(HUBS_CACHE_FILE, hubsAdapter.toJson(next))
            } catch (e: Exception) {
                Log.e(TAG, "Failed persisting category hub cache [$key]", e)
            }
        }
    }

    fun clearCache() {
        memoryCache = null
        animeMemoryCache = null
        hubsMemoryCache = null
        try {
            listOf(HOME_CACHE_FILE, ANIME_CACHE_FILE, HUBS_CACHE_FILE).forEach { name ->
                val f = File(context.filesDir, name)
                if (f.exists()) f.delete()
            }
            prefs.edit().clear().apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear caches", e)
        }
    }
}
