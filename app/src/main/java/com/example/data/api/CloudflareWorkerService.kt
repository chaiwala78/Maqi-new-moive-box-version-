package com.example.data.api

import android.content.Context
import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class StreamingServerConfig(
    val id: String? = null,
    val name: String? = null,
    val category: String? = null,
    val base_url: String? = null,
    val stream_url: String? = null,
    val movie_template: String? = null,
    val tv_template: String? = null,
    val movie: String? = null,
    val tv: String? = null,
    val badge: String? = null,
    val description: String? = null,
    val priority: Int? = null,
    val timeout_sec: Int? = null,
    val enabled: Boolean = true
)

@JsonClass(generateAdapter = true)
data class CuratedCollectionItem(
    val tmdb_id: Int = 0,
    val subject_id: String? = null,
    val detail_path: String? = null,
    val media_type: String = "tv", // "tv" or "movie"
    val type: String = media_type,
    val title: String? = null,
    val custom_badge: String? = null
)

@JsonClass(generateAdapter = true)
data class CuratedCollection(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val badge: String? = null,
    val banner_image: String? = null,
    val theme_color: String? = "#E50914",
    val type: String? = null,
    val ids: String? = null,
    val items: List<CuratedCollectionItem> = emptyList(),
    val enabled: Boolean = true
) {
    val resolvedItems: List<CuratedCollectionItem>
        get() {
            if (items.isNotEmpty()) return items
            if (!ids.isNullOrBlank()) {
                val defaultType = type ?: "movie"
                return ids.split(",")
                    .map { it.trim() }
                    .mapNotNull { it.toIntOrNull() }
                    .mapIndexed { idx, tmdbId ->
                        CuratedCollectionItem(
                            tmdb_id = tmdbId,
                            media_type = defaultType,
                            type = defaultType,
                            custom_badge = "RANK #${idx + 1}"
                        )
                    }
            }
            return emptyList()
        }
}

@JsonClass(generateAdapter = true)
data class DynamicHomeSection(
    val id: String = "",
    val title: String = "",
    val endpoint: String? = null,
    val badge: String? = null,
    val badge_text: String? = null,
    val tag: String? = null,
    val badge_color: String? = null,
    val color: String? = null,
    val show_crown: Boolean = false,
    val crown: Boolean = false,
    val card_type: String = "STANDARD", // "STANDARD" or "SMALL" or "LANDSCAPE"
    val enabled: Boolean = true,
    val tab_name: String? = null,
    val tab_title: String? = null,
    val short_title: String? = null,
    val tab_label: String? = null,
    val nickname: String? = null,
    val name: String? = null,
    val show_in_tabs: Boolean = true
) {
    val displayBadge: String?
        get() = badge?.takeIf { it.isNotBlank() }
            ?: badge_text?.takeIf { it.isNotBlank() }
            ?: tag?.takeIf { it.isNotBlank() }

    val resolvedBadgeColor: String?
        get() = badge_color?.takeIf { it.isNotBlank() }
            ?: color?.takeIf { it.isNotBlank() }

    val hasCrown: Boolean
        get() = show_crown || crown

    val displayTabName: String
        get() {
            tab_name?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            tab_title?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            short_title?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            tab_label?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            nickname?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            name?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            return cleanDefaultTabTitle(title)
        }
}

fun cleanDefaultTabTitle(rawTitle: String): String {
    if (rawTitle.isBlank()) return ""
    val cleaned = rawTitle
        .replace(Regex("^[\\p{So}\\p{Sk}\\p{Sm}\\p{Sc}\\p{Punct}\\s]+"), "")
        .replace(Regex("[\\p{So}\\p{Sk}\\p{Sm}\\p{Sc}\\p{Punct}\\s]+$"), "")
        .trim()
    return if (cleaned.length > 16 && cleaned.contains(" ")) {
        cleaned.split(" ").take(2).joinToString(" ")
    } else {
        cleaned
    }
}

@JsonClass(generateAdapter = true)
data class RemoteAppNotice(
    val enabled: Boolean = false,
    val id: String? = null,
    val title: String? = null,
    val message: String? = null,
    val is_cancellable: Boolean = true
)

@JsonClass(generateAdapter = true)
data class WorkerHeroItem(
    val type: String = "moviebox", // "moviebox", "tmdb", or "promo"
    val title: String? = null,
    val subtitle: String? = null,
    val subject_id: String? = null,
    val detail_path: String? = null,
    val tmdb_id: Int? = null,
    val media_type: String? = "movie", // "movie", "tv", or "anime"
    val image_url: String? = null,
    val click_url: String? = null,
    val is_active: Boolean = true,
    val order: Int? = null
)

@JsonClass(generateAdapter = true)
data class FranchiseItem(
    val id: String = "",
    val name: String = "",
    val title: String? = null,
    val character_image: String? = null,
    val image_url: String? = null,
    val bg_color: String? = null,
    val accent_color: String? = null,
    val badge: String? = null,
    val search_query: String? = null,
    val query: String? = null,
    val type: String? = "all", // "all", "anime", "tv", "movie", "cartoon"
    val enabled: Boolean = true,
    val order: Int = 0
) {
    val displayTitle: String get() = title?.takeIf { it.isNotBlank() } ?: (name.takeIf { it.isNotBlank() } ?: "FEATURED")
    val displayImage: String get() = character_image?.takeIf { it.isNotBlank() } ?: (image_url ?: "")
    val displayQuery: String get() = search_query?.takeIf { it.isNotBlank() } ?: (query?.takeIf { it.isNotBlank() } ?: displayTitle)
    val displayColor: String get() = accent_color?.takeIf { it.isNotBlank() } ?: (bg_color?.takeIf { it.isNotBlank() } ?: "#FF7A00")
}

@JsonClass(generateAdapter = true)
data class WorkerConfigResponse(
    val streaming_servers: Map<String, StreamingServerConfig>? = null,
    val encrypted_vault: String? = null,
    val vault_ts: String? = null,
    val home_sections: List<DynamicHomeSection>? = null,
    val curated_collections: List<CuratedCollection>? = null,
    val app_notice: RemoteAppNotice? = null,
    val app_config: Map<String, String>? = null,
    val hero_items: List<WorkerHeroItem>? = null,
    val hero_banner: List<WorkerHeroItem>? = null,
    val franchise_items: List<FranchiseItem>? = null,
    val featured_franchises: List<FranchiseItem>? = null,
    val character_spotlights: List<FranchiseItem>? = null
)

data class StreamParams(
    val tmdbId: String,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val isMovie: Boolean = false,
    val animeId: String = "",
    val isAnilistAnime: Boolean = false,
    val server: String = "",
    val preferredAudio: String = "",
    val preferredSubtitle: String = "",
    val autoplay: Boolean = true
)

interface CloudflareWorkerApi {
    @GET("api/config")
    suspend fun getWorkerConfig(): WorkerConfigResponse

    @GET("api/v1/watch")
    suspend fun resolveStream(
        @Query("server") server: String,
        @Query("id") id: String,
        @Query("type") type: String,
        @Query("season") season: Int? = null,
        @Query("episode") episode: Int? = null,
        @Query("audio") audio: String? = null,
        @Query("sub") sub: String? = null
    ): Map<String, Any?>
}

object CloudflareConfigManager {
    // Primary Home Screen Worker (Edge Gateway)
    val WORKER_BASE_URL: String get() = com.example.data.security.AppSecurityUtil.getWorkerBaseUrl()
    val WORKER_TMDB_BASE_URL: String get() = com.example.data.security.AppSecurityUtil.getWorkerTmdbBaseUrl()

    // Retired Anime Edge Gateway Worker (Anime catalog runs directly via MovieBox)
    val ANIME_WORKER_BASE_URL: String get() = ""

    val APP_AUTH_HEADER: String get() = com.example.data.security.AppSecurityUtil.AUTH_HEADER_NAME
    val APP_AUTH_SECRET: String get() = com.example.data.security.AppSecurityUtil.getAuthSecret()
    private const val PREFS_NAME = "maqi_worker_config_prefs_v5"
    private const val KEY_CONFIG_JSON = "cached_worker_config_json"

    @Volatile
    private var appContextRef: Context? = null

    private val moshi: Moshi = Moshi.Builder()
        .build()

    private val adapter = moshi.adapter(WorkerConfigResponse::class.java)
    private val serversMapType = com.squareup.moshi.Types.newParameterizedType(
        Map::class.java,
        String::class.java,
        StreamingServerConfig::class.java
    )
    private val serversMapAdapter = moshi.adapter<Map<String, StreamingServerConfig>>(serversMapType)

    private val workerOkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectionPool(okhttp3.ConnectionPool(4, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(WORKER_BASE_URL)
            .client(workerOkHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }

    val api: CloudflareWorkerApi by lazy { retrofit.create(CloudflareWorkerApi::class.java) }

    val defaultServers: Map<String, StreamingServerConfig> = emptyMap()

    val defaultCuratedCollections: List<CuratedCollection> = emptyList()

    val defaultFranchiseItems: List<FranchiseItem> = emptyList()

    var currentFranchiseItems: List<FranchiseItem> = defaultFranchiseItems
        private set

    val defaultHomeSections: List<DynamicHomeSection> = emptyList()

    val defaultAnimeSections: List<DynamicHomeSection> = listOf(
        DynamicHomeSection(
            id = "trending_anime",
            title = "🔥 Trending Anime This Season",
            tab_name = "Trending",
            endpoint = "/discover/tv?with_genres=16&with_original_language=ja&sort_by=popularity.desc",
            show_crown = true
        ),
        DynamicHomeSection(
            id = "top_rated_anime",
            title = "👑 All-Time Highest Rated Anime",
            tab_name = "Top Rated",
            endpoint = "/discover/tv?with_genres=16&with_original_language=ja&sort_by=vote_average.desc&vote_count.gte=300",
            card_type = "SMALL",
            show_crown = true
        ),
        DynamicHomeSection(
            id = "shonen_action",
            title = "⚡ Shonen & Action Battles",
            tab_name = "Shonen",
            endpoint = "/discover/tv?with_genres=16,10759&with_original_language=ja&sort_by=popularity.desc",
            badge = "Action"
        ),
        DynamicHomeSection(
            id = "isekai_fantasy",
            title = "⚔️ Isekai & Fantasy Adventures",
            tab_name = "Isekai",
            endpoint = "/discover/tv?with_genres=16,10765&with_original_language=ja&sort_by=popularity.desc",
            badge = "Fantasy"
        ),
        DynamicHomeSection(
            id = "romcom_slice_of_life",
            title = "🌸 Romance & Slice of Life",
            tab_name = "Romance",
            endpoint = "/discover/tv?with_genres=16,10749&with_original_language=ja&sort_by=popularity.desc",
            badge = "Romance"
        ),
        DynamicHomeSection(
            id = "supernatural_thrillers",
            title = "👻 Supernatural & Thrillers",
            tab_name = "Supernatural",
            endpoint = "/discover/tv?with_genres=16,9648&with_original_language=ja&sort_by=popularity.desc",
            badge = "Supernatural"
        ),
        DynamicHomeSection(
            id = "comedy_fun",
            title = "😂 Comedy & Fun Vibes",
            tab_name = "Comedy",
            endpoint = "/discover/tv?with_genres=16,35&with_original_language=ja&sort_by=popularity.desc",
            badge = "Comedy"
        )
    )

    // Retired: Anime worker Retrofit client removed after migrating Anime section to MovieBox.

    var currentAnimeSections: List<DynamicHomeSection> = emptyList()
        private set

    var currentAnimeHeroItems: List<WorkerHeroItem> = emptyList()
        private set

    private val _animeServersFlow = MutableStateFlow<Map<String, StreamingServerConfig>>(emptyMap())
    val animeServersFlow: StateFlow<Map<String, StreamingServerConfig>> = _animeServersFlow.asStateFlow()

    var currentAnimeServers: Map<String, StreamingServerConfig>
        get() = _animeServersFlow.value
        private set(value) {
            _animeServersFlow.value = value
        }

    /** Disconnected: App uses MovieBox BFF directly with zero Cloudflare Anime Worker calls. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun syncAnimeWorkerConfig(context: Context) {
        // Intentionally disconnected.
    }

    var currentHomeSections: List<DynamicHomeSection> = defaultHomeSections
        private set

    var currentCuratedCollections: List<CuratedCollection> = defaultCuratedCollections
        private set

    fun updateRuntimeCuratedCollections(collections: List<CuratedCollection>) {
        val sanitized = sanitizeCuratedCollections(collections)
        if (sanitized.isNotEmpty()) {
            currentCuratedCollections = sanitized
        }
    }

    fun sanitizeCuratedCollections(list: List<CuratedCollection>): List<CuratedCollection> {
        return list
            .filter { it.enabled && it.id.isNotBlank() && it.title.isNotBlank() }
            .map { col ->
                if (col.items.isEmpty() && col.resolvedItems.isNotEmpty()) {
                    col.copy(items = col.resolvedItems)
                } else {
                    col
                }
            }
    }

    private val _serversFlow = MutableStateFlow<Map<String, StreamingServerConfig>>(emptyMap())
    val serversFlow: StateFlow<Map<String, StreamingServerConfig>> = _serversFlow.asStateFlow()

    var currentServers: Map<String, StreamingServerConfig>
        get() = _serversFlow.value
        private set(value) {
            _serversFlow.value = value
        }

    fun mergeWithDefaults(backendMap: Map<String, StreamingServerConfig>): Map<String, StreamingServerConfig> {
        val merged = LinkedHashMap<String, StreamingServerConfig>()
        var idx = 1
        for ((key, config) in backendMap) {
            val upperId = (config.id?.ifBlank { null } ?: key).trim().uppercase()
            merged[upperId] = config.copy(
                id = config.id?.ifBlank { null } ?: upperId,
                name = config.name?.ifBlank { null } ?: key,
                category = config.category?.ifBlank { null } ?: "Fast",
                badge = config.badge?.ifBlank { null } ?: config.category?.ifBlank { null } ?: "Fast",
                description = config.description?.ifBlank { null } ?: "Direct Stream",
                base_url = config.base_url?.ifBlank { null },
                stream_url = config.stream_url?.ifBlank { null },
                movie_template = config.movie_template?.ifBlank { null },
                tv_template = config.tv_template?.ifBlank { null },
                priority = config.priority ?: idx,
                timeout_sec = (config.timeout_sec ?: 8).coerceIn(5, 18),
                enabled = config.enabled
            )
            idx++
        }
        return merged
    }

    fun isBackendServer(id: String): Boolean {
        val target = id.trim().uppercase()
        return currentServers.containsKey(target) ||
               currentServers.values.any { it.id?.equals(target, ignoreCase = true) == true }
    }

    /**
     * Reads a Direct Engine node URL (e.g., DIRECT_HDHUB, DIRECT_SPACEDOM, DIRECT_PENGU, DIRECT_CINEMETA,
     * DIRECT_JUSTANIME, DIRECT_WYZIE) decrypted in RAM from the Cloudflare Worker's `encrypted_vault` v2.
     */
    fun getVaultDirectEngineUrl(nodeId: String): String? {
        val key = nodeId.trim().uppercase()
        val entry = currentServers[key] ?: currentServers.values.firstOrNull {
            it.id?.equals(key, ignoreCase = true) == true
        }
        return entry?.base_url?.trim()?.trimEnd('/')?.takeIf { it.startsWith("https://") }
    }

    var currentHeroItems: List<WorkerHeroItem> = emptyList()
        private set

    /**
     * Resolves streaming servers from a WorkerConfigResponse, decrypting `encrypted_vault` in RAM if present.
     */
    private fun extractAndDecryptServers(config: WorkerConfigResponse): Map<String, StreamingServerConfig>? {
        val vault = config.encrypted_vault
        val vaultTs = config.vault_ts
        if (!vault.isNullOrBlank() && !vaultTs.isNullOrBlank()) {
            try {
                val decryptedJson = com.example.data.security.AppSecurityUtil.decryptVaultPayload(vault, vaultTs)
                if (!decryptedJson.isNullOrBlank()) {
                    val parsed = serversMapAdapter.fromJson(decryptedJson)
                    if (!parsed.isNullOrEmpty()) {
                        return mergeWithDefaults(parsed)
                    }
                }
            } catch (e: Exception) {
                Log.w("CloudflareConfig", "Vault decryption warning: ${e.message}")
            }
        }
        val rawServers = config.streaming_servers
        if (!rawServers.isNullOrEmpty()) {
            return mergeWithDefaults(rawServers)
        }
        return null
    }

    /**
     * Initializes config from encrypted local cache and fetches latest config from Cloudflare Worker asynchronously
     */
    /** Disconnected: App uses MovieBox catalog & streaming directly with zero Cloudflare Worker sync calls. */
    suspend fun syncWorkerConfig(context: Context): Boolean {
        appContextRef = context.applicationContext
        return false
    }

    fun getCuratedCollectionById(id: String): CuratedCollection? {
        val target = id.trim()
        if (target.isEmpty()) return currentCuratedCollections.firstOrNull()
        return currentCuratedCollections.firstOrNull {
            it.id.equals(target, ignoreCase = true) ||
            it.title.equals(target, ignoreCase = true) ||
            it.id.contains(target, ignoreCase = true) ||
            it.title.contains(target, ignoreCase = true)
        } ?: currentCuratedCollections.firstOrNull()
    }

    fun getAllServerIds(): List<String> {
        return currentServers.values
            .filter { it.enabled }
            .sortedBy { it.priority ?: 99 }
            .mapNotNull { it.id }
    }

    fun getOrderedServerIds(context: Context? = null): List<String> {
        val baseEnabled = currentServers.values
            .filter { it.enabled && !it.id.isNullOrBlank() }
        if (baseEnabled.isEmpty()) return emptyList()

        val prefs = (context ?: appContextRef)?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastFastServer = prefs?.getString("last_fast_server", null)?.uppercase()

        return baseEnabled.sortedWith(
            compareBy<StreamingServerConfig> { srv ->
                val idUpper = srv.id?.uppercase() ?: ""
                val failPenalty = (prefs?.getInt("srv_fail_$idUpper", 0) ?: 0) * 15
                val successBonus = if (idUpper == lastFastServer) -5 else 0
                (srv.priority ?: 50) + failPenalty + successBonus
            }
        ).mapNotNull { it.id }
    }

    fun getServerDisplayName(serverId: String): String {
        val target = serverId.trim().uppercase()
        val cfg = currentServers[target]
            ?: currentServers.values.firstOrNull { it.id?.equals(target, ignoreCase = true) == true }
        return cfg?.name?.takeIf { it.isNotBlank() } ?: serverId
    }

    fun getServerTimeoutMs(serverId: String): Long {
        val target = serverId.trim().uppercase()
        val cfg = currentServers[target]
            ?: currentServers.values.firstOrNull { it.id?.equals(target, ignoreCase = true) == true }
        val sec = (cfg?.timeout_sec ?: 8).coerceIn(5, 16)
        return sec * 1000L
    }

    fun recordServerSuccess(context: Context?, serverId: String) {
        val idUpper = serverId.trim().uppercase()
        if (idUpper.isBlank()) return
        val prefs = (context ?: appContextRef)?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        prefs.edit()
            .putString("last_fast_server", idUpper)
            .putInt("srv_fail_$idUpper", 0)
            .apply()
    }

    fun recordServerFailure(context: Context?, serverId: String) {
        val idUpper = serverId.trim().uppercase()
        if (idUpper.isBlank()) return
        val prefs = (context ?: appContextRef)?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        val currentFails = prefs.getInt("srv_fail_$idUpper", 0)
        prefs.edit()
            .putInt("srv_fail_$idUpper", (currentFails + 1).coerceAtMost(5))
            .apply()
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun probeFastestServer(candidates: List<String>, params: StreamParams): Pair<String, Long>? = null

    @Suppress("UNUSED_PARAMETER")
    fun buildStreamUrl(serverId: String, params: StreamParams): String = ""
}
