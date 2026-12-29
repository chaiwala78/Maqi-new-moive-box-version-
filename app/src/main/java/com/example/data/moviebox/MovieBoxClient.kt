package com.example.data.moviebox

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import com.example.BuildConfig
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import android.content.SharedPreferences
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Isolated MovieBox Lab Client supporting both:
 * 1. CUSTOM_FASTAPI (Default pre-configured with faisaljs/Moviebox-API Vercel backend):
 *    - GET /home, /movies, /tv-series, /animation, /catalog
 *    - GET /search?q=...&page=..., GET /search/suggest?q=...
 *    - GET /detail/{slug}, GET /recommendations/because/{slug}
 *    - GET /api/stream/{subject_id}?detail_path={slug}&se={se}&ep={ep}
 *    - GET /api/stream/{subject_id}/captions?detail_path={slug}&se={se}&ep={ep}
 *    - Verified CDN playback header: Referer: https://netfilm.world/ (HTTP 206 video/mp4 on hakunaymatata.com)
 * 2. DIRECT_UPSTREAM: Native Kotlin BFF client with multi-mirror failover and guest session bootstrap.
 */
object MovieBoxClient {
    private const val TAG = "MovieBoxClient"
    private const val PREFS_NAME = "maqi_moviebox_lab_prefs"
    private const val KEY_MODE = "engine_mode"
    private const val KEY_CUSTOM_URL = "custom_fastapi_url"
    private const val KEY_SELECTED_MIRROR = "selected_mirror"
    private const val KEY_REGION_MIGRATION = "region_migration_v"
    private const val KEY_DEVICE_ID = "persisted_device_id"
    private const val KEY_GUEST_TOKEN = "persisted_guest_token"
    private const val KEY_GUEST_UID = "persisted_guest_uid"
    private const val KEY_LAST_BOOTSTRAP_MS = "persisted_last_bootstrap_ms"
    private const val KEY_COOKIES_JSON = "persisted_cookies_json"
    private const val CURRENT_REGION_MIGRATION = 2 // v2: India Jio IP + Direct Upstream default

    val DEFAULT_FASTAPI_URL: String
        get() = AppSecurityUtil.getDefaultMovieBoxFastApiUrl()

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    val MIRROR_HOSTS: List<String>
        get() = currentMirrors()

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @Volatile private var remoteMirrors: List<String> = emptyList()
    @Volatile private var remoteReferer: String = ""
    @Volatile private var remoteH5Origin: String = ""
    @Volatile private var remoteFastApiUrl: String = ""
    @Volatile private var remoteEngineMode: MovieBoxEngineMode? = null

    private fun currentMirrors(): List<String> =
        remoteMirrors.ifEmpty { AppSecurityUtil.getDefaultMovieBoxMirrors() }

    fun getActiveReferer(): String {
        val raw = remoteReferer.ifBlank { AppSecurityUtil.getDefaultMovieBoxReferer() }.trim()
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    private fun primaryRefererHost(): String = getActiveReferer().trimEnd('/')

    private fun primaryWebHost(): String {
        val explicit = remoteH5Origin.trim().trimEnd('/')
        if (explicit.startsWith("http")) return explicit
        val mirrors = currentMirrors()
        return mirrors.firstOrNull { it.contains("h5.", ignoreCase = true) }
            ?: mirrors.getOrElse(1) { mirrors.firstOrNull().orEmpty() }
    }

    private fun primaryH5ApiHost(): String {
        val mirrors = currentMirrors()
        return mirrors.firstOrNull { it.contains("h5-api.", ignoreCase = true) }
            ?: mirrors.firstOrNull().orEmpty()
    }

    private fun primarySsrHost(): String {
        val mirrors = currentMirrors()
        return mirrors.firstOrNull { !it.contains("h5", ignoreCase = true) && !it.equals(primaryRefererHost(), ignoreCase = true) }
            ?: mirrors.lastOrNull().orEmpty()
    }

    private fun parseHostList(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return emptyList()
        val items = if (text.startsWith("[")) {
            runCatching {
                val arr = JSONArray(text)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            }.getOrDefault(emptyList())
        } else {
            text.split(",", "\n", ";").map { it.trim() }
        }
        return items
            .map { it.trimEnd('/') }
            .filter { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            .distinct()
    }

    fun applyRemoteConfig(
        mirrorHostsRaw: String? = null,
        mobileHostsRaw: String? = null,
        referer: String? = null,
        h5Origin: String? = null,
        fastApiUrl: String? = null,
        engineModeRaw: String? = null,
        mobileAppId: String? = null,
        mobileSecretB64: String? = null
    ) {
        val parsedMirrors = parseHostList(mirrorHostsRaw)
        if (parsedMirrors.isNotEmpty()) {
            val prevHost = currentMirrors().getOrNull(activeMirrorIndex)
            remoteMirrors = parsedMirrors
            val newIdx = parsedMirrors.indexOfFirst { it.equals(prevHost, ignoreCase = true) }
            activeMirrorIndex = if (newIdx >= 0) newIdx else 0
        }

        val cleanReferer = referer?.trim()
        if (!cleanReferer.isNullOrBlank() && (cleanReferer.startsWith("https://") || cleanReferer.startsWith("http://"))) {
            remoteReferer = if (cleanReferer.endsWith("/")) cleanReferer else "$cleanReferer/"
        }

        val cleanH5Origin = h5Origin?.trim()?.trimEnd('/')
        if (!cleanH5Origin.isNullOrBlank() && (cleanH5Origin.startsWith("https://") || cleanH5Origin.startsWith("http://"))) {
            remoteH5Origin = cleanH5Origin
        }

        val cleanFastApi = fastApiUrl?.trim()?.trimEnd('/')
        if (!cleanFastApi.isNullOrBlank() && (cleanFastApi.startsWith("https://") || cleanFastApi.startsWith("http://"))) {
            remoteFastApiUrl = cleanFastApi
            if (customFastApiUrl.isBlank() || customFastApiUrl.equals(DEFAULT_FASTAPI_URL, ignoreCase = true)) {
                customFastApiUrl = cleanFastApi
            }
        }

        val parsedMode = engineModeRaw?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { MovieBoxEngineMode.valueOf(raw.uppercase()) }.getOrNull()
        }
        if (parsedMode != null) {
            remoteEngineMode = parsedMode
            engineMode = parsedMode
        }

        val parsedMobileHosts = parseHostList(mobileHostsRaw)
        MovieBoxMobileBff.applyRemoteConfig(
            hosts = parsedMobileHosts.takeIf { it.isNotEmpty() },
            gatewayAppId = mobileAppId,
            gatewaySecretB64 = mobileSecretB64
        )

        _sessionStatus.value = _sessionStatus.value.copy(
            mode = engineMode,
            activeHost = currentBaseHost(),
            customFastApiUrl = customFastApiUrl
        )
    }

    @Volatile private var appCtx: Context? = null
    @Volatile private var appPrefs: SharedPreferences? = null
    @Volatile private var appCacheDir: File? = null
    @Volatile private var deviceId: String = UUID.randomUUID().toString().replace("-", "")

    private val cookieStore = ConcurrentHashMap<String, MutableMap<String, Cookie>>()

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val hostKey = rootDomain(url.host)
            val map = cookieStore.getOrPut(hostKey) { ConcurrentHashMap() }
            var changed = false
            cookies.forEach { cookie ->
                map[cookie.name] = cookie
                changed = true
                if (cookie.name.equals("account", ignoreCase = true) ||
                    cookie.name.contains("token", ignoreCase = true) ||
                    cookie.name.contains("jwt", ignoreCase = true)
                ) {
                    guestJwtOrCookie = cookie.value
                }
            }
            if (changed) persistSessionState()
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val merged = mutableMapOf<String, Cookie>()
            val hostKey = rootDomain(url.host)
            cookieStore[hostKey]?.values?.filter { it.expiresAt >= now }?.forEach {
                merged[it.name] = it
            }
            if (merged.isEmpty()) {
                cookieStore.values.forEach { map ->
                    map.values.filter { it.expiresAt >= now }.forEach { merged.putIfAbsent(it.name, it) }
                }
            }
            return merged.values.toList()
        }
    }

    @Volatile private var isHttpClientInitialized = false

    private val httpClient: OkHttpClient by lazy {
        isHttpClientInitialized = true
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .cookieJar(cookieJar)
            .apply {
                appCacheDir?.let { dir ->
                    cache(Cache(File(dir, "moviebox_http_cache"), 20L * 1024 * 1024))
                }
                AppSecurityUtil.applyReleaseHttpHardening(this)
            }
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun clearHttpCache() {
        try {
            if (isHttpClientInitialized) {
                httpClient.cache?.evictAll()
            } else {
                appCacheDir?.let { dir ->
                    val cacheDir = File(dir, "moviebox_http_cache")
                    if (cacheDir.exists()) cacheDir.deleteRecursively()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed clearing MovieBox HTTP cache: ${t.message}")
        }
    }

    // Dedicated fast client for Search & Session Bootstrap so ISP-blocked mirrors fail fast
    private val fastSearchClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val sessionMutex = Mutex()
    @Volatile private var guestJwtOrCookie: String = ""
    @Volatile private var guestUserId: String = ""
    @Volatile private var lastBootstrapMs: Long = 0L
    @Volatile private var activeMirrorIndex: Int = 0
    @Volatile private var engineMode: MovieBoxEngineMode = MovieBoxEngineMode.DIRECT_UPSTREAM
    @Volatile private var customFastApiUrl: String = ""

    private val _sessionStatus = MutableStateFlow(
        MovieBoxSessionStatus(
            mode = MovieBoxEngineMode.DIRECT_UPSTREAM,
            activeHost = "",
            customFastApiUrl = ""
        )
    )
    val sessionStatus: StateFlow<MovieBoxSessionStatus> = _sessionStatus.asStateFlow()

    fun init(context: Context) {
        val appContext = context.applicationContext
        if (appCtx == null) {
            appCtx = appContext
        }
        if (appCacheDir == null) {
            appCacheDir = appContext.cacheDir
        }
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        appPrefs = prefs

        val savedDeviceId = prefs.getString(KEY_DEVICE_ID, null).orEmpty()
        if (savedDeviceId.isNotBlank()) {
            deviceId = savedDeviceId
        } else {
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }

        if (guestJwtOrCookie.isBlank()) {
            guestJwtOrCookie = prefs.getString(KEY_GUEST_TOKEN, "").orEmpty()
        }
        if (guestUserId.isBlank()) {
            guestUserId = prefs.getString(KEY_GUEST_UID, "").orEmpty()
        }
        if (lastBootstrapMs == 0L) {
            lastBootstrapMs = prefs.getLong(KEY_LAST_BOOTSTRAP_MS, 0L)
        }
        restorePersistedCookies(prefs)

        val effectiveDefaultFastApi = remoteFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
        val savedUrl = prefs.getString(KEY_CUSTOM_URL, effectiveDefaultFastApi)?.trim().orEmpty()
        customFastApiUrl = if (remoteFastApiUrl.isNotBlank() && (savedUrl.isBlank() || savedUrl.equals(DEFAULT_FASTAPI_URL, ignoreCase = true))) {
            remoteFastApiUrl
        } else {
            savedUrl.ifBlank { effectiveDefaultFastApi }.trimEnd('/')
        }

        val migratedVersion = prefs.getInt(KEY_REGION_MIGRATION, 0)
        val savedModeStr = prefs.getString(KEY_MODE, MovieBoxEngineMode.DIRECT_UPSTREAM.name)
        val parsedSavedMode = runCatching { MovieBoxEngineMode.valueOf(savedModeStr ?: "") }
            .getOrDefault(MovieBoxEngineMode.DIRECT_UPSTREAM)

        // Auto-migrate users off the non-India public Vercel default onto India Direct Upstream
        // (while respecting remote overrides or custom user-entered URLs)
        val isPublicVercelDefault = customFastApiUrl.equals(DEFAULT_FASTAPI_URL, ignoreCase = true)
        engineMode = remoteEngineMode ?: if (migratedVersion < CURRENT_REGION_MIGRATION && isPublicVercelDefault) {
            prefs.edit()
                .putString(KEY_MODE, MovieBoxEngineMode.DIRECT_UPSTREAM.name)
                .putInt(KEY_REGION_MIGRATION, CURRENT_REGION_MIGRATION)
                .apply()
            MovieBoxEngineMode.DIRECT_UPSTREAM
        } else {
            if (migratedVersion < CURRENT_REGION_MIGRATION) {
                prefs.edit().putInt(KEY_REGION_MIGRATION, CURRENT_REGION_MIGRATION).apply()
            }
            parsedSavedMode
        }

        val mirrors = currentMirrors()
        val savedMirror = prefs.getString(KEY_SELECTED_MIRROR, mirrors.firstOrNull().orEmpty()).orEmpty()
        val idx = mirrors.indexOfFirst { it.equals(savedMirror, ignoreCase = true) }
        if (idx >= 0) activeMirrorIndex = idx

        _sessionStatus.value = _sessionStatus.value.copy(
            mode = engineMode,
            activeHost = currentBaseHost(),
            customFastApiUrl = customFastApiUrl
        )
    }

    private fun restorePersistedCookies(prefs: SharedPreferences) {
        if (cookieStore.isNotEmpty()) return
        val raw = prefs.getString(KEY_COOKIES_JSON, null) ?: return
        val now = System.currentTimeMillis()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val expiresAt = obj.optLong("exp", 0L)
                if (expiresAt < now) continue
                val hostKey = obj.optString("host").takeIf { it.isNotBlank() } ?: continue
                val domain = obj.optString("dom").takeIf { it.isNotBlank() } ?: hostKey
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                val value = obj.optString("val")
                val cookie = Cookie.Builder()
                    .domain(domain)
                    .path(obj.optString("path", "/"))
                    .name(name)
                    .value(value)
                    .expiresAt(expiresAt)
                    .apply { if (obj.optBoolean("sec", true)) secure() }
                    .build()
                cookieStore.getOrPut(hostKey) { ConcurrentHashMap() }[name] = cookie
            }
        }
    }

    private fun persistSessionState() {
        val prefs = appPrefs ?: return
        runCatching {
            val now = System.currentTimeMillis()
            val arr = JSONArray()
            cookieStore.forEach { (hostKey, map) ->
                map.values.filter { it.expiresAt >= now }.forEach { c ->
                    arr.put(JSONObject().apply {
                        put("host", hostKey)
                        put("dom", c.domain)
                        put("path", c.path)
                        put("name", c.name)
                        put("val", c.value)
                        put("exp", c.expiresAt)
                        put("sec", c.secure)
                    })
                }
            }
            prefs.edit()
                .putString(KEY_GUEST_TOKEN, guestJwtOrCookie)
                .putString(KEY_GUEST_UID, guestUserId)
                .putLong(KEY_LAST_BOOTSTRAP_MS, lastBootstrapMs)
                .putString(KEY_COOKIES_JSON, arr.toString())
                .apply()
        }
    }

    fun updateSettings(
        context: Context,
        mode: MovieBoxEngineMode,
        selectedMirror: String,
        fastApiUrl: String
    ) {
        engineMode = mode
        customFastApiUrl = fastApiUrl.trim().trimEnd('/').ifBlank { DEFAULT_FASTAPI_URL }
        val mirrors = currentMirrors()
        val idx = mirrors.indexOfFirst { it.equals(selectedMirror, ignoreCase = true) }
        if (idx >= 0) activeMirrorIndex = idx

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, mode.name)
            .putString(KEY_CUSTOM_URL, customFastApiUrl)
            .putString(KEY_SELECTED_MIRROR, mirrors.getOrElse(activeMirrorIndex) { "" })
            .apply()

        _sessionStatus.value = _sessionStatus.value.copy(
            mode = engineMode,
            activeHost = currentBaseHost(),
            customFastApiUrl = customFastApiUrl,
            lastError = null
        )
    }

    fun currentBaseHost(): String {
        return if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            customFastApiUrl.ifBlank { remoteFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL } }
        } else {
            val mirrors = currentMirrors()
            if (mirrors.isEmpty()) "" else mirrors[activeMirrorIndex.coerceIn(0, mirrors.lastIndex)]
        }
    }

    suspend fun ensureGuestSession(forceRefresh: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            return@withContext checkCustomFastApiHealth()
        }

        val now = System.currentTimeMillis()
        val hasWarmSession = guestJwtOrCookie.isNotBlank() || cookieStore.isNotEmpty()
        if (!forceRefresh && hasWarmSession && (now - lastBootstrapMs) < 45 * 60 * 1000L) {
            return@withContext true
        }

        sessionMutex.withLock {
            val recheckNow = System.currentTimeMillis()
            val recheckWarm = guestJwtOrCookie.isNotBlank() || cookieStore.isNotEmpty()
            if (!forceRefresh && recheckWarm && (recheckNow - lastBootstrapMs) < 45 * 60 * 1000L) {
                return@withContext true
            }
            if (forceRefresh) {
                guestJwtOrCookie = ""
                guestUserId = ""
                lastBootstrapMs = 0L
                cookieStore.clear()
                persistSessionState()
            }

            // Build dynamic bootstrap URLs from active/remote mirrors (preferring reachable web & h5-api hosts first)
            val mirrors = currentMirrors()
            val webHost = primaryWebHost()
            val h5ApiHost = primaryH5ApiHost()
            val refHost = primaryRefererHost()
            val ssrHost = primarySsrHost()
            val bootstrapUrls = buildList {
                if (webHost.isNotBlank()) add("$webHost/wefeed-h5-bff/web/home")
                if (h5ApiHost.isNotBlank()) add("$h5ApiHost/wefeed-h5api-bff/home")
                if (refHost.isNotBlank()) add("$refHost/wefeed-h5api-bff/home")
                if (ssrHost.isNotBlank()) add("$ssrHost/wefeed-h5-bff/web/home")
                mirrors.forEach { m ->
                    val candidate = "$m/wefeed-h5api-bff/home"
                    if (!contains(candidate)) add(candidate)
                }
            }.distinct()

            for (endpoint in bootstrapUrls) {
                val startMs = System.currentTimeMillis()
                val host = "https://${Uri.parse(endpoint).host}"
                try {
                    val req = buildBffRequest(endpoint, host).get().build()
                    fastSearchClient.newCall(req).execute().use { resp ->
                        val latency = System.currentTimeMillis() - startMs
                        recordLog(endpoint.removePrefix(host), resp.code, latency, "session-bootstrap")
                        if (resp.isSuccessful) {
                            resp.body?.close()
                            lastBootstrapMs = System.currentTimeMillis()
                            persistSessionState()
                            val hostIdx = mirrors.indexOfFirst { it.equals(host, ignoreCase = true) }
                            if (hostIdx >= 0) activeMirrorIndex = hostIdx
                            updateSessionState(
                                host = mirrors.getOrElse(activeMirrorIndex.coerceIn(0, (mirrors.size - 1).coerceAtLeast(0))) { host },
                                hasSession = true,
                                latencyMs = latency,
                                healthy = true,
                                error = null
                            )
                            return@withContext true
                        }
                    }
                } catch (e: Exception) {
                    recordLog(endpoint.removePrefix(host), -1, System.currentTimeMillis() - startMs, e.message ?: "err")
                }
            }

            updateSessionState(
                host = currentBaseHost(),
                hasSession = false,
                latencyMs = 0L,
                healthy = false,
                error = "Direct mirrors unreachable on this network. Switch to Worker / FastAPI mode."
            )
            false
        }
    }

    private fun checkCustomFastApiHealth(): Boolean {
        val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
        val start = System.currentTimeMillis()
        val probes = listOf("$base/health", "$base/api/health", "$base/")
        for (url in probes) {
            try {
                val req = Request.Builder().url(url).get().addHeader("Accept", "application/json").build()
                httpClient.newCall(req).execute().use { resp ->
                    val latency = System.currentTimeMillis() - start
                    recordLog(url.removePrefix(base).ifBlank { "/" }, resp.code, latency, "fastapi-health")
                    if (resp.isSuccessful) {
                        updateSessionState(base, hasSession = true, latencyMs = latency, healthy = true, error = null)
                        return true
                    }
                }
            } catch (e: Exception) {
                recordLog(url.removePrefix(base).ifBlank { "/" }, -1, System.currentTimeMillis() - start, e.message ?: "err")
            }
        }
        updateSessionState(base, hasSession = false, latencyMs = 0L, healthy = false, error = "FastAPI server unreachable at $base")
        return false
    }

    /**
     * Fetches Home Catalog shelves + Trending items.
     */
    suspend fun fetchHomeCatalog(): Result<Pair<List<MovieBoxShelf>, List<MovieBoxSubject>>> = withContext(Dispatchers.IO) {
        ensureGuestSession()

        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            return@withContext fetchHomeFromCustomFastApi()
        }

        val shelves = mutableListOf<MovieBoxShelf>()
        val trending = mutableListOf<MovieBoxSubject>()

        val homeJson = executeWithMirrorFallback(
            paths = listOf("/wefeed-h5api-bff/home", "/wefeed-h5-bff/web/home")
        )
        if (homeJson != null) {
            val dataObj = homeJson.optJSONObject("data") ?: homeJson
            val opList = dataObj.optJSONArray("operatingList")
                ?: dataObj.optJSONArray("sections")
                ?: dataObj.optJSONArray("items")
            if (opList != null) {
                for (i in 0 until opList.length()) {
                    val section = opList.optJSONObject(i) ?: continue
                    val sectionTitle = section.optString("section")
                        .ifBlank { section.optString("title") }
                        .ifBlank { section.optString("name", "Featured") }
                    val sectionType = section.optString("type", "SUBJECTS_MOVIE")
                    val rawItems = section.optJSONArray("subjects")
                        ?: section.optJSONObject("banner")?.optJSONArray("items")
                        ?: section.optJSONObject("customData")?.optJSONArray("items")
                        ?: section.optJSONArray("items")
                        ?: continue
                    val parsed = parseSubjectArray(rawItems, sectionTitle)
                    if (parsed.isNotEmpty()) {
                        shelves.add(MovieBoxShelf(section.optString("id", "shelf_$i"), sectionTitle, sectionType, parsed))
                    }
                }
            }
        }

        fetchTrending(page = 0).getOrNull()?.let { trending.addAll(it) }

        if (shelves.isEmpty() && trending.isEmpty()) {
            Result.failure(Exception(_sessionStatus.value.lastError ?: "Failed to load catalog"))
        } else {
            Result.success(Pair(shelves, trending))
        }
    }

    /**
     * Harvests real Indian stars (name + MovieBox CDN avatarUrl) in parallel from top India subjects.
     * Runs asynchronously in background after Home renders so first-paint speed is unaffected.
     */
    suspend fun fetchIndianStars(
        seedSubjects: List<MovieBoxSubject>,
        maxStars: Int = 14
    ): List<MovieBoxCastMember> = withContext(Dispatchers.IO) {
        if (seedSubjects.isEmpty()) return@withContext emptyList()
        ensureGuestSession()
        val picked = seedSubjects
            .filter { it.subjectId.isNotBlank() }
            .distinctBy { it.subjectId }
            .take(6)

        val collected = coroutineScope {
            picked.map { sub ->
                async {
                    runCatching {
                        fetchDetail(sub).getOrNull()?.cast.orEmpty()
                    }.getOrDefault(emptyList())
                }
            }.awaitAll()
        }.flatten()

        collected
            .filter { it.name.isNotBlank() && it.avatarUrl.startsWith("http", ignoreCase = true) }
            .distinctBy { it.name.trim().lowercase() }
            .take(maxStars)
    }

    /**
     * Fetches paginated Trending / Movies / Series list.
     */
    suspend fun fetchTrending(page: Int = 0, perPage: Int = 24): Result<List<MovieBoxSubject>> = withContext(Dispatchers.IO) {
        ensureGuestSession()

        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
            val apiPage = (page + 1).coerceAtLeast(1)
            val combined = mutableListOf<MovieBoxSubject>()
            executeRawGet("$base/movies?page=$apiPage&per_page=$perPage")?.let {
                combined.addAll(extractSubjectsFromAnyJson(it, defaultSubjectType = 1))
            }
            executeRawGet("$base/tv-series?page=$apiPage&per_page=$perPage")?.let {
                combined.addAll(extractSubjectsFromAnyJson(it, defaultSubjectType = 2))
            }
            if (combined.isNotEmpty()) {
                return@withContext Result.success(combined.distinctBy { it.subjectId.ifBlank { it.detailPath } })
            }
            executeRawGet("$base/catalog?page=$apiPage&per_page=$perPage")?.let {
                val items = extractSubjectsFromAnyJson(it)
                if (items.isNotEmpty()) return@withContext Result.success(items)
            }
            return@withContext Result.failure(Exception("No more items from FastAPI"))
        }

        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/subject/trending?page=$page&perPage=$perPage",
                "/wefeed-h5-bff/web/subject/trending?page=$page&perPage=$perPage"
            )
        )
        if (json != null) {
            return@withContext Result.success(extractSubjectsFromAnyJson(json))
        }
        Result.failure(Exception("Unable to load trending catalog."))
    }

    /**
     * Fetches paginated filtered catalog items via MovieBox POST /wefeed-h5-bff/web/filter.
     * Supports Movies (ch=1), Series (ch=2), Animation/Anime (ch=1006), Short Dramas (ch=7),
     * plus optional country, classify (e.g. "Hindi dub"), genre, and sort ("ForYou", "Latest", "Hottest").
     * Automatically strips music videos (subjectType=6), gameplay clips, and adult-tagged content.
     */
    suspend fun fetchFilteredCatalog(
        channelId: Int,
        page: Int = 1,
        perPage: Int = 24,
        country: String? = null,
        classify: String? = null,
        genre: String? = null,
        sort: String = "ForYou",
        year: String? = null
    ): Result<Pair<List<MovieBoxSubject>, Boolean>> = withContext(Dispatchers.IO) {
        ensureGuestSession()

        val allowShortTv = (channelId == 7)
        val defaultType = when (channelId) {
            1 -> 1
            2, 7 -> 2
            else -> null
        }

        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
            val endpoint = when (channelId) {
                1 -> "$base/movies?page=$page&per_page=$perPage"
                2 -> "$base/tv-series?page=$page&per_page=$perPage"
                1006 -> "$base/animation?page=$page&per_page=$perPage"
                else -> "$base/catalog?page=$page&per_page=$perPage"
            }
            val json = executeRawGet(endpoint)
                ?: return@withContext Result.failure(Exception("Filter catalog request failed on $base"))
            val parsed = extractSubjectsFromAnyJson(json, defaultSubjectType = defaultType, allowShortTv = allowShortTv)
            return@withContext Result.success(Pair(parsed, parsed.size >= (perPage / 2).coerceAtLeast(6)))
        }

        // 1. Prefer Official MovieBox Android Mobile BFF (`POST /wefeed-mobile-bff/subject-api/list`)
        val mobileList = MovieBoxMobileBff.postSubjectList(
            channelId = channelId,
            page = page,
            perPage = perPage,
            country = country,
            classify = classify,
            genre = genre,
            sort = sort,
            year = year
        ).getOrNull()
        if (mobileList != null && mobileList.first.isNotEmpty()) {
            val cleaned = mobileList.first.filter { sub ->
                isCleanPlayableSubject(sub.subjectType, sub.genres, allowShortTv)
            }
            if (cleaned.isNotEmpty()) {
                return@withContext Result.success(Pair(cleaned, mobileList.second))
            }
        }

        // 2. Fallback to India-geolocated H5 BFF filter
        val payload = JSONObject().apply {
            put("channelId", channelId)
            put("page", page.coerceAtLeast(1))
            put("perPage", perPage.coerceIn(6, 48))
            if (!country.isNullOrBlank() && !country.equals("All", ignoreCase = true)) {
                put("country", country)
            }
            if (!classify.isNullOrBlank() && !classify.equals("All", ignoreCase = true)) {
                put("classify", classify)
            }
            if (!genre.isNullOrBlank() && !genre.equals("All", ignoreCase = true)) {
                put("genre", genre)
            }
            if (!year.isNullOrBlank() && !year.equals("All", ignoreCase = true)) {
                put("year", year)
            }
            if (sort.isNotBlank()) {
                put("sort", sort)
            }
        }.toString()

        val json = executePostWithMirrorFallback(
            paths = listOf("/wefeed-h5-bff/web/filter", "/wefeed-h5api-bff/subject/filter"),
            jsonBody = payload
        ) ?: return@withContext Result.failure(Exception("Unable to load filtered catalog."))

        val dataObj = json.optJSONObject("data") ?: json
        val pager = dataObj.optJSONObject("pager")
        val parsed = extractSubjectsFromAnyJson(
            root = json,
            defaultSubjectType = defaultType,
            allowShortTv = allowShortTv
        )
        val hasMore = pager?.optBoolean("hasMore", parsed.isNotEmpty()) ?: (parsed.size >= 8)
        Result.success(Pair(parsed, hasMore))
    }

    /**
     * Fetches the full official MovieBox Android Mobile BFF payload (banners + multi-tab rankings + shelves + stars)
     * directly from api.inmoviebox.com / api6.aoneroom.com via signed x-tr-signature.
     */
    suspend fun fetchMobileTabOperating(tabId: Int): Result<MobileTabOperatingData> {
        return MovieBoxMobileBff.fetchTabOperating(tabId)
    }

    /**
     * Dynamically resolves a region-aware official MovieBox Mobile BFF tab ID (e.g. "Indian")
     * from `/wefeed-mobile-bff/subject-api/home-tab`.
     */
    suspend fun resolveMobileTabId(tabNameOrCode: String): Int? {
        return MovieBoxMobileBff.resolveOfficialTabId(tabNameOrCode)
    }

    /**
     * Fetches MovieBox's official curated shelves & banner for a given tabId
     * (0=Trending, 2=Movie, 5=TV, 7=ShortTV, 8=Anime).
     * Prefers the signed Android Mobile BFF (`wefeed-mobile-bff/tab-operating`) when on an Indian IP,
     * falling back to India-geolocated H5 BFF if Mobile BFF returns an Africa fallback or fails.
     */
    suspend fun fetchTabOperating(tabId: Int): Result<Pair<List<MovieBoxSubject>, List<MovieBoxShelf>>> = withContext(Dispatchers.IO) {
        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            return@withContext Result.failure(Exception("tab-operating requires Direct BFF mode"))
        }

        // 1. Try Official Android Mobile BFF first (exact match to MovieBox Android App: 0=Trending, 2=Movie, 5=TV, 7=ShortTV, 8=Anime, 18=Drama, 23=Kids)
        val mobileRes = MovieBoxMobileBff.fetchTabOperating(tabId).getOrNull()
        val allowMobileGlobal = tabId in setOf(2, 5, 7, 8, 18, 19, 23)
        if (mobileRes != null && (!mobileRes.isAfricaFallback || allowMobileGlobal)) {
            if (mobileRes.banners.isNotEmpty() || mobileRes.shelves.isNotEmpty()) {
                return@withContext Result.success(Pair(mobileRes.banners, mobileRes.shelves))
            }
        }

        // 2. Fallback to India-geolocated H5 BFF
        ensureGuestSession()
        val originHostParam = Uri.parse(primaryWebHost()).host.orEmpty()
        val hostQuery = if (originHostParam.isNotBlank()) "&host=$originHostParam" else ""
        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/tab-operating?tabId=$tabId$hostQuery",
                "/wefeed-h5-bff/web/tab-operating?tabId=$tabId$hostQuery"
            )
        ) ?: return@withContext Result.failure(Exception("Unable to load tab shelves for tabId=$tabId"))

        val dataObj = json.optJSONObject("data") ?: json
        val opList = dataObj.optJSONArray("operatingList")
            ?: dataObj.optJSONArray("sections")
            ?: return@withContext Result.success(Pair(emptyList(), emptyList()))

        val bannerItems = mutableListOf<MovieBoxSubject>()
        val shelves = mutableListOf<MovieBoxShelf>()

        for (i in 0 until opList.length()) {
            val section = opList.optJSONObject(i) ?: continue
            val sectionType = section.optString("type", "")
            val sectionTitle = section.optString("title")
                .ifBlank { section.optString("section") }
                .ifBlank { section.optString("name", "") }
                .trim()

            // Skip empty promos, live sports, adult/18+, or non-playable buckets
            val lower = sectionTitle.lowercase()
            if (sectionType.equals("SPORT_LIVE", ignoreCase = true) ||
                sectionType.equals("FILTER", ignoreCase = true) ||
                lower.contains("18+") || lower.contains("porn") || lower.contains("hentai") ||
                lower.contains("vivamax") || lower.contains("adult") || lower.contains("nollywood")
            ) continue

            if (sectionType.equals("BANNER", ignoreCase = true)) {
                val rawBanner = section.optJSONObject("banner")?.optJSONArray("items")
                    ?: section.optJSONArray("subjects")
                if (rawBanner != null) {
                    bannerItems.addAll(parseSubjectArray(rawBanner, sectionTitle))
                }
                continue
            }

            val rawItems = section.optJSONArray("subjects")
                ?: section.optJSONArray("items")
                ?: continue
            val parsed = parseSubjectArray(rawItems, sectionTitle)
            if (parsed.size >= 3 && sectionTitle.isNotBlank()) {
                val cleanTitle = sectionTitle
                    .replace("💓", "")
                    .replace("🔔", "")
                    .replace("🎄", "")
                    .replace("💭", "")
                    .replace("👑", "")
                    .replace("🏜️", "")
                    .trim()
                shelves.add(
                    MovieBoxShelf(
                        id = section.optString("opId", section.optString("id", "tab_${tabId}_$i")),
                        title = cleanTitle.ifBlank { sectionTitle },
                        type = sectionType,
                        items = parsed
                    )
                )
            }
        }

        Result.success(Pair(bannerItems.distinctBy { it.subjectId }, shelves))
    }

    /**
     * Fetches official OTT platform catalog (Netflix, PrimeVideo, Disney, Zee5, AppleTV, Hoichoi, Hulu, Viu).
     * MovieBox returns monthly buckets inside data.monthList[].subjects; perPage = months (max 5).
     */
    suspend fun fetchPlatformPlaylist(
        platform: String,
        page: Int = 1,
        perPage: Int = 5
    ): Result<Pair<List<MovieBoxSubject>, Boolean>> = withContext(Dispatchers.IO) {
        ensureGuestSession()
        val apiPlatform = mapToMovieBoxPlatformName(platform)
        val encoded = URLEncoder.encode(apiPlatform, "UTF-8")
        val safePerPage = perPage.coerceIn(1, 5)

        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/platform/play-list?page=$page&perPage=$safePerPage&platform=$encoded",
                "/wefeed-h5-bff/web/platform/play-list?page=$page&perPage=$safePerPage&platform=$encoded"
            ),
            validator = { candidate ->
                extractPlatformSubjects(candidate, apiPlatform).isNotEmpty()
            }
        ) ?: return@withContext Result.failure(Exception("Unable to load $platform catalog."))

        val dataObj = json.optJSONObject("data") ?: json
        var combined = extractPlatformSubjects(json, apiPlatform)
        var pager = dataObj.optJSONObject("pager")
        var hasMore = pager?.optBoolean("hasMore", combined.isNotEmpty()) ?: (combined.size >= 8)

        // Sparse platforms like Disney (6) or Zee5 (5) on page 1: auto-fetch page 2 so the grid opens full
        if (page == 1 && combined.size < 14 && hasMore) {
            val page2Json = executeWithMirrorFallback(
                paths = listOf(
                    "/wefeed-h5api-bff/platform/play-list?page=2&perPage=$safePerPage&platform=$encoded",
                    "/wefeed-h5-bff/web/platform/play-list?page=2&perPage=$safePerPage&platform=$encoded"
                ),
                validator = { candidate ->
                    extractPlatformSubjects(candidate, apiPlatform).isNotEmpty()
                }
            )
            if (page2Json != null) {
                combined = combined + extractPlatformSubjects(page2Json, apiPlatform)
                val p2Data = page2Json.optJSONObject("data") ?: page2Json
                pager = p2Data.optJSONObject("pager")
                hasMore = pager?.optBoolean("hasMore", hasMore) ?: hasMore
            }
        }

        val deduped = combined.distinctBy { it.subjectId.ifBlank { it.detailPath } }
        Result.success(Pair(deduped, hasMore))
    }

    private fun extractPlatformSubjects(json: JSONObject, apiPlatform: String): List<MovieBoxSubject> {
        val dataObj = json.optJSONObject("data") ?: json
        val monthList = dataObj.optJSONArray("monthList")
        val collected = mutableListOf<MovieBoxSubject>()
        if (monthList != null) {
            for (m in 0 until monthList.length()) {
                val monthObj = monthList.optJSONObject(m) ?: continue
                val subjs = monthObj.optJSONArray("subjects")
                    ?: monthObj.optJSONArray("subjectList")
                    ?: monthObj.optJSONArray("items")
                    ?: continue
                collected.addAll(parseSubjectArray(subjs, apiPlatform))
            }
        }
        if (collected.isEmpty()) {
            collected.addAll(extractSubjectsFromAnyJson(json))
        }
        return collected
    }

    private fun mapToMovieBoxPlatformName(uiName: String): String {
        val t = uiName.lowercase().trim()
        return when {
            t.contains("netflix") -> "Netflix"
            t.contains("prime") || t.contains("amazon") -> "PrimeVideo"
            t.contains("disney") || t.contains("hotstar") -> "Disney"
            t.contains("apple") -> "AppleTV"
            t.contains("zee") -> "Zee5"
            t.contains("hoichoi") -> "Hoichoi"
            t.contains("hulu") -> "Hulu"
            t.contains("viu") -> "Viu"
            t.contains("showmax") -> "Showmax"
            else -> uiName.trim()
        }
    }

    /**
     * Fetches MovieBox's live Top Searched Movies & Top Searched Series charts.
     */
    suspend fun fetchSearchRank(): Result<Pair<List<MovieBoxSubject>, List<MovieBoxSubject>>> = withContext(Dispatchers.IO) {
        // 1. Prefer Official MovieBox Android Mobile BFF (`GET /wefeed-mobile-bff/subject-api/search-rank`)
        val mobileRank = MovieBoxMobileBff.fetchSearchRank().getOrNull()
        if (mobileRank != null && (mobileRank.first.isNotEmpty() || mobileRank.second.isNotEmpty())) {
            return@withContext Result.success(mobileRank)
        }

        // 2. Fallback to H5 BFF search-rank
        ensureGuestSession()
        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5-bff/web/subject/search-rank",
                "/wefeed-h5api-bff/subject/search-rank"
            )
        ) ?: return@withContext Result.failure(Exception("Unable to load search rankings."))

        val dataObj = json.optJSONObject("data") ?: json
        val movieArr = dataObj.optJSONArray("movie")
        val tvArr = dataObj.optJSONArray("tv")
        val movies = if (movieArr != null) parseSubjectArray(movieArr, "Top Searched Movies") else emptyList()
        val series = if (tvArr != null) parseSubjectArray(tvArr, "Top Searched Series") else emptyList()
        Result.success(Pair(movies, series))
    }

    /**
     * Fetches live "Everyone is Searching" trending keyword chips.
     */
    suspend fun fetchEveryoneSearch(): Result<List<String>> = withContext(Dispatchers.IO) {
        ensureGuestSession()
        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/subject/everyone-search",
                "/wefeed-h5-bff/web/subject/everyone-search"
            )
        ) ?: return@withContext Result.failure(Exception("Unable to load trending search keywords."))

        val dataObj = json.optJSONObject("data") ?: json
        val arr = dataObj.optJSONArray("everyoneSearch") ?: return@withContext Result.success(emptyList())
        val terms = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            val word = obj?.optString("title")?.ifBlank { obj.optString("word") } ?: arr.optString(i)
            if (!word.isNullOrBlank() && !word.equals("null", ignoreCase = true)) {
                terms.add(word.trim())
            }
        }
        Result.success(terms.distinct().take(16))
    }

    /**
     * Fetches an actor/director's filmography via MovieBox staff/subject-list.
     */
    suspend fun fetchStaffSubjects(
        staffId: String,
        page: Int = 1,
        perPage: Int = 24
    ): Result<Pair<List<MovieBoxSubject>, Boolean>> = withContext(Dispatchers.IO) {
        if (staffId.isBlank()) return@withContext Result.success(Pair(emptyList(), false))
        ensureGuestSession()
        val encodedId = URLEncoder.encode(staffId.trim(), "UTF-8")
        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/staff/subject-list?staffId=$encodedId&page=$page&perPage=$perPage",
                "/wefeed-h5-bff/web/staff/subject-list?staffId=$encodedId&page=$page&perPage=$perPage"
            )
        ) ?: return@withContext Result.failure(Exception("Unable to load cast filmography."))

        val dataObj = json.optJSONObject("data") ?: json
        val pager = dataObj.optJSONObject("pager")
        val parsed = extractSubjectsFromAnyJson(json)
        val hasMore = pager?.optBoolean("hasMore", false) ?: false
        Result.success(Pair(parsed, hasMore))
    }

    /**
     * Fetches official MovieBox India ranking list index (`GET /wefeed-h5api-bff/ranking-list`)
     * returning pairs of (rankingId, displayName) such as Cinema, TOP Movies, Bollywood,
     * South Indian, Hollywood, New Bengali, New Punjabi, New Release.
     */
    suspend fun fetchRankingListIndex(): Result<List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        ensureGuestSession()
        val json = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/ranking-list",
                "/wefeed-h5-bff/web/ranking-list"
            )
        ) ?: return@withContext Result.failure(Exception("Unable to load ranking index."))

        val dataObj = json.optJSONObject("data") ?: json
        val arr = dataObj.optJSONArray("rankingList") ?: return@withContext Result.success(emptyList())
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").ifBlank { obj.optString("title") }.trim()
            if (id.isNotBlank() && name.isNotBlank()) {
                out.add(id to name)
            }
        }
        Result.success(out.distinctBy { it.first })
    }

    /**
     * Fetches subjects for a specific MovieBox Ranking / Franchise Collection ID
     * (`categoryType=<id>` from Movie Series / Fan Favorites / Global Hits / Seasonal Anime,
     * or `id=<id>` from `/ranking-list`). Automatically falls back to keyword search using the
     * official collection title when an upstream saga bucket temporarily returns empty items.
     */
    suspend fun fetchRankingListById(
        rankingId: String,
        fallbackTitle: String = "",
        page: Int = 1,
        perPage: Int = 24
    ): Result<Triple<String, List<MovieBoxSubject>, Boolean>> = withContext(Dispatchers.IO) {
        if (rankingId.isBlank()) return@withContext Result.success(Triple(fallbackTitle, emptyList(), false))
        ensureGuestSession()
        val encodedId = URLEncoder.encode(rankingId.trim(), "UTF-8")
        val contentJson = executeWithMirrorFallback(
            paths = listOf(
                "/wefeed-h5api-bff/ranking-list/content?id=$encodedId&page=$page&perPage=$perPage",
                "/wefeed-h5-bff/web/ranking-list/content?id=$encodedId&page=$page&perPage=$perPage"
            )
        )
        var dataObj = contentJson?.optJSONObject("data") ?: contentJson
        var resolvedTitle = dataObj?.optString("title").orEmpty().ifBlank { fallbackTitle }.trim()
        var parsed = contentJson?.let { extractSubjectsFromAnyJson(it) }.orEmpty()
        var hasMore = dataObj?.optJSONObject("pager")?.optBoolean("hasMore", parsed.size >= perPage)
            ?: (parsed.size >= perPage)

        if (parsed.isEmpty() && page == 1) {
            val directJson = executeWithMirrorFallback(
                paths = listOf(
                    "/wefeed-h5api-bff/ranking-list?id=$encodedId",
                    "/wefeed-h5-bff/web/ranking-list?id=$encodedId"
                )
            )
            if (directJson != null) {
                dataObj = directJson.optJSONObject("data") ?: directJson
                val t2 = dataObj?.optString("title").orEmpty().trim()
                if (t2.isNotBlank()) resolvedTitle = t2
                parsed = extractSubjectsFromAnyJson(directJson)
                hasMore = dataObj?.optBoolean("hasMore", false) ?: (parsed.size >= perPage)
            }
        }

        if (parsed.isEmpty() && resolvedTitle.isNotBlank()) {
            parsed = search(keyword = resolvedTitle, subjectType = MovieBoxSubjectType.ALL, page = page, perPage = perPage)
                .getOrDefault(emptyList())
            hasMore = parsed.size >= perPage
        }

        Result.success(Triple(resolvedTitle.ifBlank { fallbackTitle }, parsed, hasMore))
    }

    private data class SearchRaceOutcome(
        val source: String,
        val succeeded: Boolean,
        val items: List<MovieBoxSubject>
    )

    /**
     * Searches MovieBox catalog by keyword & type filter.
     * Primary: Official MovieBox Android Mobile BFF (`POST /wefeed-mobile-bff/subject-api/search/v2`
     * with auto-refreshed `visitor-login` guest token) — works directly on Indian 4G/Wi-Fi in ~1s
     * and returns the exact same catalog (`Loki`, `Naruto: Shippuden`, `[Hindi]` dubs) as the official app.
     * Fallback: Races H5API BFF mirrors against `moviebox.ph` SSR only if Mobile BFF fails.
     */
    suspend fun search(
        keyword: String,
        subjectType: MovieBoxSubjectType = MovieBoxSubjectType.ALL,
        page: Int = 1,
        perPage: Int = 24
    ): Result<List<MovieBoxSubject>> = withContext(Dispatchers.IO) {
        val cleanQuery = keyword.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())

        fun applySubjectTypeFilter(items: List<MovieBoxSubject>): List<MovieBoxSubject> {
            return when (subjectType) {
                MovieBoxSubjectType.ALL -> items
                MovieBoxSubjectType.MOVIE -> items.filter { !it.isSeries }
                MovieBoxSubjectType.SERIES -> items.filter { it.isSeries }
            }
        }

        val queryNorm = normalizeSearchTitle(cleanQuery)
        val rankNorm = normalizeSearchTitle(collapseRepeatedTrailingChars(cleanQuery).ifBlank { cleanQuery })

        fun rankResults(items: List<MovieBoxSubject>): List<MovieBoxSubject> {
            return items
                .mapIndexed { idx, item ->
                    val s = maxOf(scoreSearchMatch(queryNorm, item.title), scoreSearchMatch(rankNorm, item.title))
                    Triple(item, s, idx)
                }
                .sortedWith(compareByDescending<Triple<MovieBoxSubject, Int, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
        }

        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val json = executeRawGet("$base/search?q=$encoded&page=$page")
                ?: return@withContext Result.failure(Exception("Search request failed on $base"))
            val allItems = extractSubjectsFromAnyJson(json)
            return@withContext Result.success(applySubjectTypeFilter(allItems))
        }

        // 1. Primary: Official MovieBox Android Mobile BFF (`search/v2` with guest token)
        val mobileTabId = when (subjectType) {
            MovieBoxSubjectType.ALL -> "MovieTV"
            MovieBoxSubjectType.MOVIE -> "Movie"
            MovieBoxSubjectType.SERIES -> "TV"
        }
        val mobileResult = MovieBoxMobileBff.search(
            keyword = cleanQuery,
            tabId = mobileTabId,
            page = page,
            perPage = perPage.coerceIn(1, 20)
        )
        if (mobileResult.isSuccess) {
            var mobileItems = applySubjectTypeFilter(mobileResult.getOrDefault(emptyList()))
            if (page == 1 && mobileItems.none { maxOf(scoreSearchMatch(queryNorm, it.title), scoreSearchMatch(rankNorm, it.title)) >= 80 }) {
                val collapsed = collapseRepeatedTrailingChars(cleanQuery)
                val retryQuery = if (collapsed.isNotBlank() && !collapsed.equals(cleanQuery, ignoreCase = true) && collapsed.length >= 2) {
                    collapsed
                } else {
                    fetchSearchSuggestions(cleanQuery)
                        .firstOrNull { candidate ->
                            val candNorm = normalizeSearchTitle(candidate)
                            candNorm.isNotBlank() && candNorm != queryNorm &&
                                !candidate.equals(cleanQuery, ignoreCase = true) &&
                                hasTokenOverlap(queryNorm, candNorm)
                        }
                        ?.replace(Regex("""\s*\[[^\]]+\]"""), "")
                        ?.trim()
                }
                if (!retryQuery.isNullOrBlank()) {
                    val fbItems = MovieBoxMobileBff.search(
                        keyword = retryQuery,
                        tabId = mobileTabId,
                        page = 1,
                        perPage = perPage.coerceIn(1, 20)
                    ).getOrNull()?.let { applySubjectTypeFilter(it) }.orEmpty()
                    if (fbItems.isNotEmpty()) {
                        val seen = HashSet<String>()
                        val merged = mutableListOf<MovieBoxSubject>()
                        (fbItems + mobileItems).forEach { item ->
                            val dedupKey = "${item.subjectId}:${normalizeSearchTitle(item.title)}"
                            if (seen.add(dedupKey)) merged.add(item)
                        }
                        mobileItems = merged
                    }
                }
            }
            if (mobileItems.isNotEmpty() || page > 1) {
                return@withContext Result.success(rankResults(mobileItems))
            }
        }

        // 2. Fallback: Race H5API BFF mirrors against `moviebox.ph` SSR
        suspend fun runSearchRace(targetQuery: String): Pair<List<MovieBoxSubject>?, Boolean> {
            val payload = JSONObject().apply {
                put("keyword", targetQuery)
                put("page", page)
                put("perPage", perPage)
                put("subjectType", subjectType.code)
            }.toString()
            val targetNorm = normalizeSearchTitle(targetQuery)

            val outcome = withTimeoutOrNull(10_000L) {
                coroutineScope {
                    val channel = Channel<SearchRaceOutcome>(capacity = 4)

                    // Racer 1: Nuxt SSR search (richest catalog — includes Loki & Naruto: Shippuden series
                    // which h5-api/netfilm BFF omit; auto-cancelled on Jio/Airtel if ISP-blocked)
                    val ssrJob = launch {
                        val res = runCatching {
                            val items = searchDirectViaNuxtSsrCancellable(targetQuery, page)
                            SearchRaceOutcome("ssr", items != null, items.orEmpty())
                        }.getOrElse {
                            SearchRaceOutcome("ssr", false, emptyList())
                        }
                        channel.trySend(res)
                    }

                    // Racer 2: Active Referer mirror H5API BFF (fast on Indian 4G)
                    val netfilmHost = primaryRefererHost()
                    val netfilmJob = launch {
                        val res = runCatching {
                            val items = if (netfilmHost.isNotBlank()) postH5ApiSearchCancellable(netfilmHost, payload) else null
                            SearchRaceOutcome("netfilm", items != null, items.orEmpty())
                        }.getOrElse {
                            SearchRaceOutcome("netfilm", false, emptyList())
                        }
                        channel.trySend(res)
                    }

                    // Racer 3: Primary H5API BFF mirror
                    val h5ApiHost = primaryH5ApiHost()
                    val h5ApiJob = launch {
                        val res = runCatching {
                            val items = if (h5ApiHost.isNotBlank()) postH5ApiSearchCancellable(h5ApiHost, payload) else null
                            SearchRaceOutcome("h5api", items != null, items.orEmpty())
                        }.getOrElse {
                            SearchRaceOutcome("h5api", false, emptyList())
                        }
                        channel.trySend(res)
                    }

                    var ssrDone = false
                    var anySucceeded = false
                    var bestSsr: List<MovieBoxSubject>? = null
                    var bestBff: List<MovieBoxSubject>? = null
                    var received = 0

                    try {
                        while (received < 3) {
                            val next = if (!bestBff.isNullOrEmpty() && !ssrDone) {
                                // Only cut SSR short quickly if BFF already returned an exact title match (score 100).
                                // Otherwise (e.g. only "Project Loki" or "Naruto Shippuden: The Movie"), give SSR up to 4.8s
                                // so exact series omitted by h5-api (Loki, Naruto: Shippuden) arrive cleanly.
                                val bffHasExactMatch = bestBff.any { scoreSearchMatch(targetNorm, it.title) == 100 }
                                val graceMs = if (bffHasExactMatch) 700L else 4800L
                                withTimeoutOrNull(graceMs) { channel.receive() } ?: break
                            } else {
                                channel.receive()
                            }
                            received++
                            if (next.succeeded) anySucceeded = true

                            if (next.source == "ssr") {
                                ssrDone = true
                                if (next.items.isNotEmpty()) {
                                    bestSsr = next.items
                                    break
                                }
                            } else if (next.items.isNotEmpty()) {
                                if (bestBff == null) {
                                    bestBff = next.items
                                }
                                if (ssrDone) {
                                    break
                                }
                            }
                        }
                    } finally {
                        ssrJob.cancel()
                        netfilmJob.cancel()
                        h5ApiJob.cancel()
                        channel.close()
                    }

                    val merged = when {
                        !bestSsr.isNullOrEmpty() -> {
                            val seen = HashSet<String>()
                            val out = mutableListOf<MovieBoxSubject>()
                            (bestSsr + bestBff.orEmpty()).forEach { item ->
                                if (seen.add(item.subjectId)) out.add(item)
                            }
                            out
                        }
                        !bestBff.isNullOrEmpty() -> bestBff
                        else -> null
                    }
                    merged to anySucceeded
                }
            }
            return outcome ?: (null to false)
        }

        val (primaryMerged, primarySucceeded) = runSearchRace(cleanQuery)
        var finalItems = primaryMerged?.let { applySubjectTypeFilter(it) }
        var anySucceeded = primarySucceeded

        // Typo fallback on page 1 (e.g. "lokii" -> "loki"): if results lack any strong match,
        // retry once with collapsed repeated letters or top suggestion and merge ranked matches.
        if (page == 1) {
            val hasStrongHit = !finalItems.isNullOrEmpty() && finalItems.any { scoreSearchMatch(queryNorm, it.title) >= 80 }
            if (!hasStrongHit) {
                val collapsed = collapseRepeatedTrailingChars(cleanQuery)
                val fallbackQuery = if (collapsed.isNotBlank() && !collapsed.equals(cleanQuery, ignoreCase = true) && collapsed.length >= 2) {
                    collapsed
                } else {
                    fetchSearchSuggestions(cleanQuery)
                        .firstOrNull { candidate ->
                            val candNorm = normalizeSearchTitle(candidate)
                            candNorm.isNotBlank() && candNorm != queryNorm &&
                                !candidate.equals(cleanQuery, ignoreCase = true) &&
                                hasTokenOverlap(queryNorm, candNorm)
                        }
                        ?.replace(Regex("""\s*\[[^\]]+\]"""), "")
                        ?.trim()
                }
                if (!fallbackQuery.isNullOrBlank()) {
                    val (fbMerged, fbOk) = runSearchRace(fallbackQuery)
                    if (fbOk) anySucceeded = true
                    if (!fbMerged.isNullOrEmpty()) {
                        val fbFiltered = applySubjectTypeFilter(fbMerged)
                        val seen = HashSet<String>()
                        val combined = mutableListOf<MovieBoxSubject>()
                        (fbFiltered + finalItems.orEmpty()).forEach { item ->
                            if (seen.add(item.subjectId)) combined.add(item)
                        }
                        finalItems = combined
                    }
                }
            }
        }

        when {
            finalItems != null -> Result.success(rankResults(finalItems))
            anySucceeded -> Result.success(emptyList())
            else -> Result.failure(Exception("Search request failed. Please try again."))
        }
    }

    private fun normalizeSearchTitle(raw: String): String {
        val withoutTags = raw.replace(Regex("""\[[^\]]+\]"""), " ")
        val deAccented = java.text.Normalizer.normalize(withoutTags, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return deAccented.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    private fun collapseRepeatedTrailingChars(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length < 3) return trimmed
        // Collapse trailing duplicated letters ("lokii" -> "loki") and 3+ runs ("narutooo" -> "naruto")
        return trimmed
            .replace(Regex("""([a-zA-Z])\1{2,}"""), "$1")
            .replace(Regex("""([a-zA-Z])\1$"""), "$1")
    }

    private fun hasTokenOverlap(queryNorm: String, candidateNorm: String): Boolean {
        val qTokens = queryNorm.split(" ").filter { it.length >= 2 }
        if (qTokens.isEmpty()) return false
        return qTokens.any { qt ->
            candidateNorm.contains(qt) || (qt.length >= 4 && candidateNorm.contains(qt.dropLast(1)))
        }
    }

    private fun scoreSearchMatch(queryNorm: String, rawTitle: String): Int {
        if (queryNorm.isBlank()) return 0
        val titleNoSeason = normalizeSearchTitle(rawTitle)
            .replace(Regex("""\bs\d+\s*(?:s\d+)?$"""), "")
            .trim()
        val titleNorm = normalizeSearchTitle(rawTitle)
        if (titleNorm.isBlank()) return 0

        if (titleNoSeason == queryNorm || titleNorm == queryNorm) return 100
        if (titleNoSeason.startsWith("$queryNorm ") || titleNorm.startsWith("$queryNorm ")) return 92
        val qTokens = queryNorm.split(" ").filter { it.length >= 2 }
        if (qTokens.isNotEmpty()) {
            val tTokens = titleNorm.split(" ").toSet()
            val allExactTokens = qTokens.all { it in tTokens }
            if (allExactTokens) return if (qTokens.size >= 2) 90 else 85
            if (titleNorm.contains(queryNorm)) return 80
            val matched = qTokens.count { it in tTokens || titleNorm.contains(it) }
            if (matched > 0) return 30 + (matched * 20 / qTokens.size)
        }
        return 0
    }

    private suspend fun executeCancellable(client: OkHttpClient, request: Request): Response? {
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        runCatching { response.close() }
                    }
                }
            })
        }
    }

    private suspend fun postH5ApiSearchCancellable(host: String, jsonBody: String): List<MovieBoxSubject>? {
        val path = "/wefeed-h5api-bff/subject/search"
        val url = "$host$path"
        val startMs = System.currentTimeMillis()
        val req = buildBffRequest(url, host)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val resp = executeCancellable(fastSearchClient, req) ?: run {
            recordLog("POST $path", -1, System.currentTimeMillis() - startMs, host.removePrefix("https://"))
            return null
        }
        return resp.use { r ->
            val latency = System.currentTimeMillis() - startMs
            val body = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
            recordLog("POST $path", r.code, latency, host.removePrefix("https://"))
            if (!r.isSuccessful || !body.trimStart().startsWith("{")) return@use null
            val json = runCatching { JSONObject(body) }.getOrNull() ?: return@use null
            if (!isValidBffJson(json)) return@use null
            updateSessionState(host, hasSession = true, latencyMs = latency, healthy = true, error = null)
            extractSubjectsFromAnyJson(json)
        }
    }

    /**
     * Fetches instant autocomplete search suggestions.
     */
    suspend fun fetchSearchSuggestions(keyword: String): List<String> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.length < 2) return@withContext emptyList()

        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
            val encoded = URLEncoder.encode(q, "UTF-8")
            val json = executeRawGet("$base/search/suggest?q=$encoded") ?: return@withContext emptyList()
            val arr = json.optJSONArray("suggestions") ?: json.optJSONArray("items") ?: return@withContext emptyList()
            val results = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val word = obj?.optString("title") ?: obj?.optString("word") ?: arr.optString(i)
                if (!word.isNullOrBlank()) results.add(word)
            }
            return@withContext results.distinct().take(8)
        }

        // 1. Prefer Official MovieBox Android Mobile BFF (`GET /wefeed-mobile-bff/subject-api/search-suggest`)
        val mobileSuggest = MovieBoxMobileBff.fetchSearchSuggestions(q).getOrNull()
        if (!mobileSuggest.isNullOrEmpty()) {
            return@withContext cleanSearchSuggestions(mobileSuggest, q)
        }

        val payload = JSONObject().apply {
            put("keyword", q)
            put("perPage", 12)
            put("per_page", 12)
        }.toString()

        val json = executePostWithMirrorFallback(
            paths = listOf("/wefeed-h5api-bff/subject/search-suggest", "/wefeed-h5-bff/web/subject/search-suggest"),
            jsonBody = payload,
            validator = { candidate ->
                val data = candidate.optJSONObject("data") ?: candidate
                val arr = data.optJSONArray("items") ?: data.optJSONArray("list")
                arr != null && arr.length() > 0
            }
        ) ?: return@withContext emptyList()

        val data = json.optJSONObject("data") ?: json
        val arr = data.optJSONArray("items") ?: data.optJSONArray("list") ?: return@withContext emptyList()
        val results = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            val word = obj?.optString("word")?.ifBlank { obj.optString("title") } ?: arr.optString(i)
            if (!word.isNullOrBlank()) results.add(word)
        }
        cleanSearchSuggestions(results, q)
    }

    private fun cleanSearchSuggestions(raw: List<String>, query: String): List<String> {
        val seen = LinkedHashSet<String>()
        val cleaned = mutableListOf<String>()
        val lowerQ = query.lowercase()
        for (entry in raw) {
            val trimmed = entry.trim().replace(Regex("\\s+"), " ")
            if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true)) continue
            val lower = trimmed.lowercase()
            // Skip unrelated foreign-language suffix spam unless explicitly typed by user
            if ((lower.contains("version française") || lower.contains("vostfr") ||
                    lower.contains("en français") || lower.contains("español") ||
                    lower.contains("português") || lower.contains("sub español")) &&
                !lowerQ.contains("fran") && !lowerQ.contains("espa") && !lowerQ.contains("port")
            ) {
                continue
            }
            val dedupKey = lower.replace(Regex("[^a-z0-9]+"), " ").trim()
            if (dedupKey.isNotBlank() && seen.add(dedupKey)) {
                cleaned.add(trimmed)
            }
            if (cleaned.size >= 10) break
        }
        return cleaned
    }

    /**
     * Fetches complete metadata, seasons/episodes, audio dubs, cast, and recommendations.
     */
    suspend fun fetchDetail(subject: MovieBoxSubject): Result<MovieBoxDetail> = withContext(Dispatchers.IO) {
        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            return@withContext fetchDetailFromCustomFastApi(subject)
        }

        // 1. Primary: Official MovieBox Android Mobile BFF (`subject-api/get` + `season-info` + `detail-rec`)
        //    Works reliably on Indian 4G AND loads [Hindi] dubs (e.g. Loki [Hindi], Naruto: Shippuden [Hindi])
        //    which return HTTP 404 on H5/Web BFF.
        if (subject.subjectId.isNotBlank()) {
            val mobileDetail = MovieBoxMobileBff.fetchDetail(subject).getOrNull()
            if (mobileDetail != null && (mobileDetail.subject.description.isNotBlank() || mobileDetail.seasons.isNotEmpty() || mobileDetail.cast.isNotEmpty())) {
                return@withContext Result.success(mobileDetail)
            }
        }

        ensureGuestSession()

        val encodedPath = URLEncoder.encode(subject.detailPath, "UTF-8")
        val detailPaths = buildList {
            if (subject.detailPath.isNotBlank()) {
                add("/wefeed-h5api-bff/detail?detailPath=$encodedPath")
                add("/wefeed-h5-bff/web/subject/detail?detailPath=$encodedPath")
            }
            if (subject.subjectId.isNotBlank()) {
                add("/wefeed-h5-bff/web/subject/detail?subjectId=${subject.subjectId}")
                add("/wefeed-h5api-bff/subject/detail?subjectId=${subject.subjectId}")
            }
        }

        val json = executeWithMirrorFallback(detailPaths)
            ?: return@withContext Result.failure(Exception("Could not load details for ${subject.title}"))

        val detail = parseDetailJson(json, fallback = subject)

        // Fetch recommendations (request perPage=20 so after filtering sibling dubs of current title, 12+ unique titles remain)
        val rawRecs = mutableListOf<MovieBoxSubject>()
        if (detail.subject.subjectId.isNotBlank()) {
            val recJson = executeWithMirrorFallback(
                paths = listOf(
                    "/wefeed-h5api-bff/subject/detail-rec?subjectId=${detail.subject.subjectId}&page=1&perPage=20",
                    "/wefeed-h5-bff/web/subject/detail-rec?subjectId=${detail.subject.subjectId}&page=1&perPage=20"
                )
            )
            if (recJson != null) rawRecs.addAll(extractSubjectsFromAnyJson(recJson))
        }
        val cleanedRecs = MovieBoxCatalogBridge.filterDetailRecommendations(
            currentSubject = detail.subject,
            dubs = detail.dubs,
            recommendations = rawRecs
        ).take(15)

        Result.success(detail.copy(recommendations = cleanedRecs))
    }

    /**
     * Extracts all direct MP4 / HLS / DASH streams and multi-language captions.
     * Applies verified Referer: https://netfilm.world/ header for hakunaymatata.com CDN streams.
     */
    suspend fun fetchStreamsAndSubtitles(
        subject: MovieBoxSubject,
        season: Int = 0,
        episode: Int = 0,
        preferLegacyWebH5: Boolean = false
    ): MovieBoxStreamBundle = withContext(Dispatchers.IO) {
        if (engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI) {
            return@withContext fetchStreamsFromCustomFastApi(subject, season, episode)
        }

        val se = if (subject.isSeries) season.coerceAtLeast(1) else 0
        val ep = if (subject.isSeries) episode.coerceAtLeast(1) else 0

        val streams = mutableListOf<MovieBoxStream>()
        val subtitles = mutableListOf<MovieBoxSubtitle>()
        val debugLines = mutableListOf<String>()
        var mobileLimited = false

        fun isAllShortMovie(candidates: List<MovieBoxStream>): Boolean {
            if (subject.isSeries) return false
            val realNonRescued = candidates.filterNot { it.id.startsWith("mobdash:") }
            val pool = realNonRescued.ifEmpty { candidates }
            return pool.isNotEmpty() && pool.all {
                MovieBoxMobileBff.isSuspiciouslyShortMovieStream(
                    isSeries = false,
                    streamDurationSec = it.durationSeconds,
                    expectedDurationSec = subject.durationSeconds,
                    streamSizeBytes = it.sizeBytes
                )
            }
        }

        // For playback (non-download), try Official MovieBox Android Mobile BFF (`play-info/v2`) first
        // because [Hindi] dubs often deliver full-length adaptive DASH/MP4 streams (with signed cookies)
        // that return empty on H5/Web BFF. Downloads pass preferLegacyWebH5 = true to keep H5/Web first.
        if (!preferLegacyWebH5 && subject.subjectId.isNotBlank()) {
            val mobileBundle = MovieBoxMobileBff.fetchPlayInfoV2(subject.subjectId, se, ep).getOrNull()
                ?.takeIf { it.streams.isNotEmpty() }
                ?: if (!subject.isSeries || (se == 0 && ep == 0)) {
                    val altSe = if (se == 0 && ep == 0) 1 else 0
                    val altEp = if (se == 0 && ep == 0) 1 else 0
                    MovieBoxMobileBff.fetchPlayInfoV2(subject.subjectId, altSe, altEp).getOrNull()
                } else {
                    null
                }
            if (mobileBundle != null && mobileBundle.streams.isNotEmpty()) {
                val shortOnly = isAllShortMovie(mobileBundle.streams)
                val bestMobile1080 = mobileBundle.streams
                    .filter { it.resolutionInt >= 1080 }
                    .maxByOrNull { it.sizeBytes }
                val isLowBitrateMobile1080 = bestMobile1080 != null &&
                    !subject.isSeries &&
                    bestMobile1080.durationSeconds >= 1800 &&
                    bestMobile1080.sizeBytes > 0L &&
                    (bestMobile1080.sizeBytes / bestMobile1080.durationSeconds.toLong()) < 110_000L
                val hasCrispFullStream = mobileBundle.streams.any {
                    it.resolutionInt >= 1080 && (
                        it.isDash ||
                        it.sizeBytes == 0L ||
                        it.durationSeconds < 1800 ||
                        (it.sizeBytes / it.durationSeconds.toLong()) >= 110_000L
                    )
                }
                if (!mobileBundle.isLimited && !shortOnly && hasCrispFullStream && !isLowBitrateMobile1080) {
                    return@withContext mobileBundle
                }
                // Keep play-info/v2 results as fallback + captions, then hunt higher-bitrate/failover mirrors
                mobileLimited = mobileBundle.isLimited
                streams.addAll(mobileBundle.streams)
                subtitles.addAll(mobileBundle.subtitles)
                debugLines.add(mobileBundle.rawDebugInfo)
                Log.w(TAG, "MovieBox play-info/v2 needs quality/failover check (short=$shortOnly, limited=${mobileBundle.isLimited}, lowBr1080=$isLowBitrateMobile1080); checking mirrors for ${subject.title}")
            }

            // Secondary Mobile BFF mirror lookup (`resource/v2`) when play-info/v2 failed, was limited, or looked short
            if (streams.isEmpty() || mobileLimited || isAllShortMovie(streams)) {
                val resBundle = MovieBoxMobileBff.fetchResourceV2(subject.subjectId, se, ep).getOrNull()
                    ?.takeIf { it.streams.isNotEmpty() }
                    ?: if (!subject.isSeries || (se == 0 && ep == 0)) {
                        val altSe = if (se == 0 && ep == 0) 1 else 0
                        val altEp = if (se == 0 && ep == 0) 1 else 0
                        MovieBoxMobileBff.fetchResourceV2(subject.subjectId, altSe, altEp).getOrNull()
                    } else null
                if (resBundle != null && resBundle.streams.isNotEmpty()) {
                    streams.addAll(resBundle.streams)
                    debugLines.add(resBundle.rawDebugInfo)
                }
            }
        }

        ensureGuestSession()

        val encodedPath = URLEncoder.encode(subject.detailPath, "UTF-8")
        val pathQuery = if (subject.detailPath.isNotBlank()) "&detailPath=$encodedPath" else ""
        val playReferer = buildDetailReferer(subject.detailPath, subject.subjectId)

        fun fetchSingleEndpoint(url: String, host: String): JSONObject? {
            val startMs = System.currentTimeMillis()
            return try {
                val req = buildBffRequest(url, host, playReferer).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val latency = System.currentTimeMillis() - startMs
                    val body = resp.body?.string().orEmpty()
                    recordLog(Uri.parse(url).path ?: "/play", resp.code, latency, host.removePrefix("https://"))
                    if (resp.isSuccessful && body.trimStart().startsWith("{")) {
                        val json = JSONObject(body)
                        if (json.optInt("code", 0) == 0 || json.has("data")) json else null
                    } else null
                }
            } catch (e: Exception) {
                recordLog("/play", -1, System.currentTimeMillis() - startMs, e.message ?: "err")
                null
            }
        }

        fun needsBetterStreams(): Boolean {
            return streams.isEmpty() ||
                streams.none { it.resolutionInt >= 1080 } ||
                isAllShortMovie(streams)
        }

        fun queryStreamsFor(qSe: Int, qEp: Int) {
            // 1. Primary: Web play endpoint (unlocks 360p, 480p, 720p AND 1080p with account cookie!)
            val webHost = primaryWebHost()
            if (webHost.isNotBlank()) {
                val webPlayUrl = "$webHost/wefeed-h5-bff/web/subject/play?subjectId=${subject.subjectId}&se=$qSe&ep=$qEp$pathQuery"
                fetchSingleEndpoint(webPlayUrl, webHost)?.let { webJson ->
                    debugLines.add("web/play(S${qSe}E${qEp}): ${webJson.toString().take(800)}")
                    parseStreamsFromJson(webJson, "Direct CDN", streams)
                    parseSubtitlesFromJson(webJson, subtitles)
                }
            }

            // 2. Supplement/Fallback: h5-api play endpoint (also runs if movie streams look short/preview!)
            if (needsBetterStreams()) {
                val playJson = executeWithMirrorFallback(
                    paths = listOf(
                        "/wefeed-h5api-bff/subject/play?subjectId=${subject.subjectId}&se=$qSe&ep=$qEp$pathQuery",
                        "/wefeed-h5-bff/web/subject/play?subjectId=${subject.subjectId}&se=$qSe&ep=$qEp$pathQuery"
                    ),
                    extraReferer = playReferer
                )
                if (playJson != null) {
                    debugLines.add("play(S${qSe}E${qEp}): ${playJson.toString().take(800)}")
                    parseStreamsFromJson(playJson, "Direct CDN", streams)
                    parseSubtitlesFromJson(playJson, subtitles)
                }
            }

            // 3. Fallback: download endpoint (often exposes full-length MP4 even if play only has a 15m preview or 480p)
            if (needsBetterStreams()) {
                val downloadJson = executeWithMirrorFallback(
                    paths = listOf(
                        "/wefeed-h5api-bff/subject/download?subjectId=${subject.subjectId}&se=$qSe&ep=$qEp$pathQuery",
                        "/wefeed-h5-bff/web/subject/download?subjectId=${subject.subjectId}&se=$qSe&ep=$qEp$pathQuery"
                    ),
                    extraReferer = playReferer
                )
                if (downloadJson != null) {
                    debugLines.add("download(S${qSe}E${qEp}): ${downloadJson.toString().take(800)}")
                    parseStreamsFromJson(downloadJson, "Direct CDN", streams)
                    parseSubtitlesFromJson(downloadJson, subtitles)
                }
            }
        }

        queryStreamsFor(se, ep)
        // Bidirectional movie/series fallback (also check alt se/ep when a movie only returned short clips)
        if (streams.isEmpty() || isAllShortMovie(streams)) {
            val altSe = if (se == 0 && ep == 0) 1 else 0
            val altEp = if (se == 0 && ep == 0) 1 else 0
            queryStreamsFor(altSe, altEp)
        }

        // Fetch verified captions using the extracted stream ID (format=MP4&id={streamId}&subjectId={sid})
        if (subtitles.isEmpty()) {
            val streamNumericId = streams.firstOrNull()?.id?.substringAfterLast(":")?.takeIf { it.all(Char::isDigit) && it.isNotBlank() }
            if (streamNumericId != null) {
                val capJson = executeWithMirrorFallback(
                    paths = listOf(
                        "/wefeed-h5api-bff/subject/caption?format=MP4&id=$streamNumericId&subjectId=${subject.subjectId}"
                    ),
                    extraReferer = getActiveReferer()
                )
                if (capJson != null) {
                    debugLines.add("caption: ${capJson.toString().take(600)}")
                    parseSubtitlesFromJson(capJson, subtitles)
                }
            }
        }

        if ((streams.isEmpty() || isAllShortMovie(streams)) && preferLegacyWebH5 && subject.subjectId.isNotBlank()) {
            val mobileFallback = MovieBoxMobileBff.fetchPlayInfoV2(subject.subjectId, se, ep).getOrNull()
                ?: run {
                    val altSe = if (se == 0 && ep == 0) 1 else 0
                    val altEp = if (se == 0 && ep == 0) 1 else 0
                    MovieBoxMobileBff.fetchPlayInfoV2(subject.subjectId, altSe, altEp).getOrNull()
                }
            if (mobileFallback != null && mobileFallback.streams.isNotEmpty()) {
                streams.addAll(mobileFallback.streams)
                subtitles.addAll(mobileFallback.subtitles)
                debugLines.add(mobileFallback.rawDebugInfo)
                mobileLimited = mobileLimited || mobileFallback.isLimited
            }
            if (streams.isEmpty() || isAllShortMovie(streams)) {
                val resFallback = MovieBoxMobileBff.fetchResourceV2(subject.subjectId, se, ep).getOrNull()
                if (resFallback != null && resFallback.streams.isNotEmpty()) {
                    streams.addAll(resFallback.streams)
                    debugLines.add(resFallback.rawDebugInfo)
                }
            }
        }

        finalizeStreamBundle(
            streams = streams,
            subtitles = subtitles,
            rawDebug = debugLines.joinToString("\n\n"),
            epLabel = "S${se}E${ep}",
            isLimited = mobileLimited,
            preferDashOverShortMovie = !subject.isSeries && !preferLegacyWebH5
        )
    }

    /**
     * Enqueues a direct MP4 download via Android's native DownloadManager with verified CDN headers.
     */
    fun enqueueDirectDownload(
        context: Context,
        stream: MovieBoxStream,
        title: String,
        season: Int = 0,
        episode: Int = 0
    ): Result<Long> {
        return try {
            val safeTitle = title.replace(Regex("[^a-zA-Z0-9._\\- ]"), "").trim().ifBlank { "MaQi_Video" }
            val epTag = if (season > 0 && episode > 0) "_S${season}E${episode}" else ""
            val ext = when {
                stream.url.contains(".m3u8", ignoreCase = true) -> "m3u8"
                stream.url.contains(".mpd", ignoreCase = true) -> "mpd"
                else -> "mp4"
            }
            val fileName = "${safeTitle}${epTag}_${stream.quality}.$ext"

            val request = DownloadManager.Request(Uri.parse(stream.url))
                .setTitle("$title (${stream.quality})")
                .setDescription("MaQi Direct Download")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "MaQi/$fileName")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            stream.headers.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) {
                    request.addRequestHeader(k, v)
                }
            }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = dm.enqueue(request)
            Result.success(downloadId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ==================== faisaljs/Moviebox-API FastAPI Adapters ====================

    private fun fetchHomeFromCustomFastApi(): Result<Pair<List<MovieBoxShelf>, List<MovieBoxSubject>>> {
        val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
        val shelves = mutableListOf<MovieBoxShelf>()
        val trending = mutableListOf<MovieBoxSubject>()

        val homeJson = executeRawGet("$base/home")
        if (homeJson != null) {
            val sections = homeJson.optJSONArray("sections")
                ?: homeJson.optJSONObject("data")?.optJSONArray("operatingList")
            if (sections != null) {
                for (i in 0 until sections.length()) {
                    val sec = sections.optJSONObject(i) ?: continue
                    val sectionTitle = sec.optString("section")
                        .ifBlank { sec.optString("title", "Featured") }
                    val arr = sec.optJSONArray("items") ?: sec.optJSONArray("subjects") ?: continue
                    val parsed = parseSubjectArray(arr, sectionTitle)
                    if (parsed.isNotEmpty()) {
                        shelves.add(MovieBoxShelf("fastapi_$i", sectionTitle, items = parsed))
                    }
                }
            }
        }

        // Populate Trending grid from /movies + /tv-series
        executeRawGet("$base/movies?page=1&per_page=18")?.let {
            trending.addAll(extractSubjectsFromAnyJson(it, defaultSubjectType = 1))
        }
        executeRawGet("$base/tv-series?page=1&per_page=18")?.let {
            trending.addAll(extractSubjectsFromAnyJson(it, defaultSubjectType = 2))
        }

        return if (shelves.isEmpty() && trending.isEmpty()) {
            Result.failure(Exception("No catalog returned from $base"))
        } else {
            Result.success(Pair(shelves, trending.distinctBy { it.subjectId.ifBlank { it.detailPath } }))
        }
    }

    private fun fetchDetailFromCustomFastApi(subject: MovieBoxSubject): Result<MovieBoxDetail> {
        val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }

        // Resolve slug if missing by searching subject title
        var slug = subject.detailPath.trim()
        if (slug.isBlank() && subject.title.isNotBlank()) {
            val encoded = URLEncoder.encode(subject.title, "UTF-8")
            val searchJson = executeRawGet("$base/search?q=$encoded&page=1")
            val candidates = searchJson?.let { extractSubjectsFromAnyJson(it) }.orEmpty()
            val match = candidates.firstOrNull { it.subjectId == subject.subjectId } ?: candidates.firstOrNull()
            if (match != null && match.detailPath.isNotBlank()) {
                slug = match.detailPath
            }
        }

        if (slug.isBlank()) {
            return Result.failure(Exception("Missing detail slug for ${subject.title}"))
        }

        val encodedSlug = URLEncoder.encode(slug, "UTF-8")
        val json = executeRawGet("$base/detail/$encodedSlug")
            ?: return Result.failure(Exception("FastAPI /detail/$slug returned no data."))

        val detail = parseDetailJson(json, fallback = subject.copy(detailPath = slug))

        // Fetch related recommendations from /recommendations/because/{slug}
        val rawRecs = executeRawGet("$base/recommendations/because/$encodedSlug")
            ?.let { extractSubjectsFromAnyJson(it) }
            .orEmpty()
        val cleanedRecs = MovieBoxCatalogBridge.filterDetailRecommendations(
            currentSubject = detail.subject,
            dubs = detail.dubs,
            recommendations = rawRecs
        ).take(15)

        return Result.success(detail.copy(recommendations = cleanedRecs))
    }

    private fun fetchStreamsFromCustomFastApi(
        subject: MovieBoxSubject,
        season: Int,
        episode: Int
    ): MovieBoxStreamBundle {
        val base = customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }
        val se = if (subject.isSeries) season.coerceAtLeast(1) else 0
        val ep = if (subject.isSeries) episode.coerceAtLeast(1) else 0

        // Ensure we have both subjectId and detail_path (slug) — required by faisaljs/Moviebox-API!
        var sid = subject.subjectId.trim()
        var slug = subject.detailPath.trim()

        if ((sid.isBlank() || slug.isBlank()) && subject.title.isNotBlank()) {
            val encodedTitle = URLEncoder.encode(subject.title, "UTF-8")
            val searchJson = executeRawGet("$base/search?q=$encodedTitle&page=1")
            val matches = searchJson?.let { extractSubjectsFromAnyJson(it) }.orEmpty()
            val matched = matches.firstOrNull {
                (sid.isNotBlank() && it.subjectId == sid) ||
                    (slug.isNotBlank() && it.detailPath == slug)
            } ?: matches.firstOrNull()
            if (matched != null) {
                if (sid.isBlank()) sid = matched.subjectId
                if (slug.isBlank()) slug = matched.detailPath
            }
        }

        if (sid.isBlank() || slug.isBlank()) {
            return MovieBoxStreamBundle(
                errorMessage = "Missing subject_id or detail_path slug for ${subject.title}"
            )
        }

        val encodedSlug = URLEncoder.encode(slug, "UTF-8")
        val streams = mutableListOf<MovieBoxStream>()
        val subs = mutableListOf<MovieBoxSubtitle>()
        val debugLines = mutableListOf<String>()

        // 1. Direct Stream Sources: GET /api/stream/{subject_id}?detail_path={slug}&se={se}&ep={ep}
        val streamUrl = "$base/api/stream/$sid?detail_path=$encodedSlug&se=$se&ep=$ep"
        val streamJson = executeRawGet(streamUrl)
        if (streamJson != null) {
            debugLines.add("GET /api/stream/$sid:\n${streamJson.toString(2).take(1400)}")
            parseStreamsFromJson(streamJson, "Direct CDN", streams)
            parseSubtitlesFromJson(streamJson, subs)
        }

        // 2. Fallback: if movie (se=0&ep=0) returned empty try se=1&ep=1, or vice versa
        var effectiveSe = se
        var effectiveEp = ep
        if (streams.isEmpty()) {
            val altSe = if (se == 0 && ep == 0) 1 else 0
            val altEp = if (se == 0 && ep == 0) 1 else 0
            val retryUrl = "$base/api/stream/$sid?detail_path=$encodedSlug&se=$altSe&ep=$altEp"
            val retryJson = executeRawGet(retryUrl)
            if (retryJson != null) {
                debugLines.add("RETRY se=$altSe&ep=$altEp:\n${retryJson.toString(2).take(1000)}")
                parseStreamsFromJson(retryJson, "Direct CDN", streams)
                parseSubtitlesFromJson(retryJson, subs)
                if (streams.isNotEmpty()) {
                    effectiveSe = altSe
                    effectiveEp = altEp
                }
            }
        }

        // 3. Dedicated Captions Endpoint: GET /api/stream/{subject_id}/captions?detail_path={slug}&se={se}&ep={ep}
        val capUrl = "$base/api/stream/$sid/captions?detail_path=$encodedSlug&se=$effectiveSe&ep=$effectiveEp"
        val capJson = executeRawGet(capUrl)
        if (capJson != null) {
            debugLines.add("GET /captions:\n${capJson.toString().take(600)}")
            parseSubtitlesFromJson(capJson, subs)
        }

        // 4. Add FastAPI Proxy Stream fallback if direct CDN sources are empty
        val proxyUrl = "$base/api/stream/$sid/proxy?detail_path=$encodedSlug&se=$effectiveSe&ep=$effectiveEp&res=best"
        if (streams.isEmpty()) {
            streams.add(
                MovieBoxStream(
                    id = "fastapi-proxy-best",
                    url = proxyUrl,
                    quality = "Auto (Proxy)",
                    resolutionInt = 720,
                    format = "MP4",
                    sourceTag = "FastAPI Proxy",
                    headers = mapOf("User-Agent" to DESKTOP_UA)
                )
            )
        }

        return finalizeStreamBundle(streams, subs, debugLines.joinToString("\n\n"), "S${se}E${ep}")
    }

    // ==================== HTTP Execution & Mirror Failover ====================

    private fun orderPathsForHost(host: String, paths: List<String>): List<String> {
        if (paths.size <= 1) return paths
        val isH5ApiHost = host.contains("h5-api.", ignoreCase = true)
        return paths.sortedBy { path ->
            when {
                isH5ApiHost && path.startsWith("/wefeed-h5api-bff") -> 0
                isH5ApiHost -> 1
                !isH5ApiHost && path.startsWith("/wefeed-h5-bff") -> 0
                else -> 1
            }
        }
    }

    private fun isValidBffJson(json: JSONObject): Boolean {
        if (json.has("code")) {
            val code = json.optInt("code", -1)
            if (code != 0) return false
        }
        return !json.isNull("data") || json.has("items") || json.has("streams") || json.has("downloads")
    }

    private fun executeWithMirrorFallback(
        paths: List<String>,
        extraReferer: String? = null,
        validator: ((JSONObject) -> Boolean)? = null
    ): JSONObject? {
        val mirrors = currentMirrors()
        if (mirrors.isEmpty()) return null
        val startIdx = activeMirrorIndex.coerceIn(0, mirrors.lastIndex)
        val orderedIndices = (startIdx until mirrors.size) + (0 until startIdx)
        var firstValidFallback: JSONObject? = null
        for (mirrorIdx in orderedIndices) {
            val host = mirrors[mirrorIdx]
            for (path in orderPathsForHost(host, paths)) {
                val url = "$host$path"
                val startMs = System.currentTimeMillis()
                try {
                    val req = buildBffRequest(url, host, extraReferer).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        val latency = System.currentTimeMillis() - startMs
                        val body = resp.body?.string().orEmpty()
                        recordLog(path.substringBefore("?"), resp.code, latency, host.removePrefix("https://"))
                        if (resp.isSuccessful && body.trimStart().startsWith("{")) {
                            val json = JSONObject(body)
                            if (isValidBffJson(json)) {
                                if (validator == null || validator(json)) {
                                    activeMirrorIndex = mirrorIdx
                                    updateSessionState(host, hasSession = true, latencyMs = latency, healthy = true, error = null)
                                    return json
                                } else if (firstValidFallback == null) {
                                    firstValidFallback = json
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    recordLog(path.substringBefore("?"), -1, System.currentTimeMillis() - startMs, e.message ?: "io-error")
                }
            }
        }
        return firstValidFallback
    }

    private fun executePostWithMirrorFallback(
        paths: List<String>,
        jsonBody: String,
        validator: ((JSONObject) -> Boolean)? = null
    ): JSONObject? {
        val mirrors = currentMirrors()
        if (mirrors.isEmpty()) return null
        val startIdx = activeMirrorIndex.coerceIn(0, mirrors.lastIndex)
        val orderedIndices = (startIdx until mirrors.size) + (0 until startIdx)
        var firstValidFallback: JSONObject? = null
        for (mirrorIdx in orderedIndices) {
            val host = mirrors[mirrorIdx]
            for (path in orderPathsForHost(host, paths)) {
                val url = "$host$path"
                val startMs = System.currentTimeMillis()
                try {
                    val req = buildBffRequest(url, host)
                        .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val latency = System.currentTimeMillis() - startMs
                        val body = resp.body?.string().orEmpty()
                        recordLog("POST $path", resp.code, latency, host.removePrefix("https://"))
                        if (resp.isSuccessful && body.trimStart().startsWith("{")) {
                            val json = JSONObject(body)
                            if (isValidBffJson(json)) {
                                if (validator == null || validator(json)) {
                                    activeMirrorIndex = mirrorIdx
                                    updateSessionState(host, hasSession = true, latencyMs = latency, healthy = true, error = null)
                                    return json
                                } else if (firstValidFallback == null) {
                                    firstValidFallback = json
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    recordLog("POST $path", -1, System.currentTimeMillis() - startMs, e.message ?: "io-error")
                }
            }
        }
        return firstValidFallback
    }

    private fun executeRawGet(url: String): JSONObject? {
        val start = System.currentTimeMillis()
        return try {
            val builder = Request.Builder()
                .url(url)
                .get()
                .addHeader("Accept", "application/json")
            val builtProbe = builder.build()
            if (AppSecurityUtil.isWorkerHost(builtProbe.url.host)) {
                builder.header("User-Agent", "MaQi-Android/${BuildConfig.VERSION_NAME} (OkHttp)")
                AppSecurityUtil.attachSecureWorkerHeaders(builder, builtProbe.url, "GET", appCtx)
            } else {
                builder.header("User-Agent", DESKTOP_UA)
            }
            val req = builder.build()
            httpClient.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty()
                val shortPath = runCatching { Uri.parse(url).path ?: url }.getOrDefault(url)
                recordLog(shortPath, resp.code, latency, "fastapi")
                if (resp.isSuccessful && body.trimStart().startsWith("{")) {
                    updateSessionState(customFastApiUrl.ifBlank { DEFAULT_FASTAPI_URL }, hasSession = true, latencyMs = latency, healthy = true, error = null)
                    JSONObject(body)
                } else null
            }
        } catch (e: Exception) {
            recordLog(url.substringAfter(".app"), -1, System.currentTimeMillis() - start, e.message ?: "err")
            null
        }
    }

    private fun buildBffRequest(url: String, host: String, extraReferer: String? = null): Request.Builder {
        val clientInfo = JSONObject().apply {
            put("timezone", "Asia/Kolkata")
        }.toString()

        // /wefeed-h5api-bff/* endpoints require Origin & Referer matching primary web host
        val isH5ApiPath = url.contains("/wefeed-h5api-bff/")
        val defaultOrigin = if (isH5ApiPath) primaryWebHost().ifBlank { host } else host
        val referer = extraReferer ?: "$defaultOrigin/"
        val origin = if (extraReferer != null && extraReferer.startsWith("https://")) {
            val u = Uri.parse(extraReferer)
            "https://${u.host}"
        } else {
            defaultOrigin
        }
        val spoofIp = AppSecurityUtil.getMovieBoxSpoofIp()

        val builder = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/json, text/plain, */*")
            .addHeader("Accept-Language", "en-IN,hi-IN;q=0.9,en;q=0.8")
            .addHeader("User-Agent", DESKTOP_UA)
            .addHeader("Origin", origin)
            .addHeader("Referer", referer)
            .addHeader("X-Client-Info", clientInfo)
            .addHeader("X-Forwarded-For", spoofIp)
            .addHeader("X-Real-IP", spoofIp)

        val reqHost = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        val isTrustedBffHost = reqHost.contains("aoneroom.com") ||
            reqHost.contains("moviebox") ||
            reqHost.contains("netfilm")
        if (isTrustedBffHost && guestJwtOrCookie.isNotBlank() && guestJwtOrCookie.count { it == '.' } == 2) {
            builder.addHeader("Authorization", "Bearer $guestJwtOrCookie")
        }
        return builder
    }

    private fun buildDetailReferer(detailPath: String, subjectId: String = ""): String {
        val clean = detailPath.trimStart('/')
        val baseHost = primaryRefererHost()
        return if (clean.isNotBlank() && baseHost.isNotBlank()) {
            "$baseHost/spa/videoPlayPage/movies/$clean?id=$subjectId&type=/movie/detail"
        } else {
            getActiveReferer()
        }
    }

    /**
     * Cancellable Nuxt 3 __NUXT_DATA__ SSR search.
     * Immediately cancels the underlying OkHttp call when another mirror wins the race.
     */
    private suspend fun searchDirectViaNuxtSsrCancellable(query: String, page: Int): List<MovieBoxSubject>? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val ssrHost = primarySsrHost()
        if (ssrHost.isBlank()) return null
        val ssrLabel = ssrHost.removePrefix("https://").removePrefix("http://")
        val url = "$ssrHost/web/searchResult?keyword=$encoded&page=$page"
        val start = System.currentTimeMillis()
        val spoofIp = AppSecurityUtil.getMovieBoxSpoofIp()
        val req = Request.Builder()
            .url(url)
            .get()
            .addHeader("User-Agent", DESKTOP_UA)
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .addHeader("Accept-Language", "en-IN,hi-IN;q=0.9,en;q=0.8")
            .addHeader("Referer", "$ssrHost/")
            .addHeader("X-Forwarded-For", spoofIp)
            .addHeader("X-Real-IP", spoofIp)
            .build()

        val resp = executeCancellable(fastSearchClient, req) ?: run {
            recordLog("/web/searchResult", -1, System.currentTimeMillis() - start, ssrLabel)
            return null
        }

        return resp.use { r ->
            val latency = System.currentTimeMillis() - start
            recordLog("/web/searchResult", r.code, latency, ssrLabel)
            if (!r.isSuccessful) return@use null
            val html = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
            val m = Regex("""<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
                .find(html) ?: return@use null
            val arr = runCatching { JSONArray(m.groupValues[1]) }.getOrNull() ?: return@use null

            fun resolveAny(value: Any?, depth: Int): Any? {
                if (depth > 8 || value == null || value === JSONObject.NULL) return null
                if (value is Int && value in 0 until arr.length()) {
                    val raw = arr.opt(value)
                    if (raw is JSONArray && raw.length() == 2 && raw.optString(0) in setOf("ShallowReactive", "Reactive", "Ref")) {
                        return resolveAny(raw.opt(1), depth + 1)
                    }
                    if (raw is JSONObject) {
                        val out = JSONObject()
                        val keys = raw.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val resolved = resolveAny(raw.opt(k), depth + 1)
                            if (resolved != null) out.put(k, resolved)
                        }
                        return out
                    }
                    if (raw is JSONArray) {
                        val out = JSONArray()
                        for (idx in 0 until raw.length().coerceAtMost(40)) {
                            val resolved = resolveAny(raw.opt(idx), depth + 1)
                            if (resolved != null) out.put(resolved)
                        }
                        return out
                    }
                    return raw
                }
                return value
            }

            val results = mutableListOf<MovieBoxSubject>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val node = arr.optJSONObject(i) ?: continue
                if (node.has("subjectId") && node.has("title") && node.has("detailPath")) {
                    val resolved = resolveAny(i, 0) as? JSONObject ?: continue
                    val rawType = resolved.optInt("subjectType", resolved.optInt("subject_type", 0))
                    val parsed = parseSingleSubject(resolved)
                    if (parsed.title.isNotBlank() &&
                        parsed.subjectId.isNotBlank() &&
                        isCleanPlayableSubject(rawType, parsed.genres, allowShortTv = false) &&
                        seen.add(parsed.subjectId)
                    ) {
                        results.add(parsed)
                    }
                }
            }
            results
        }
    }

    private fun buildHeadersForStreamUrl(url: String): Map<String, String> {
        val headers = mutableMapOf("User-Agent" to DESKTOP_UA)
        val lower = url.lowercase()
        val ref = getActiveReferer()
        if (lower.contains(AppSecurityUtil.getHakunaHostKeyword()) ||
            lower.contains("aoneroom.com") ||
            lower.contains("moviebox") ||
            lower.contains(AppSecurityUtil.getNetfilmHostKeyword())
        ) {
            headers["Referer"] = ref
            headers["Origin"] = ref.trimEnd('/')
        }
        return headers
    }

    // ==================== Resilient JSON Parsers ====================

    private fun parseDetailJson(json: JSONObject, fallback: MovieBoxSubject): MovieBoxDetail {
        val dataObj = json.optJSONObject("data") ?: json
        val subjectObj = dataObj.optJSONObject("subject") ?: dataObj
        val parsedSubject = parseSingleSubject(subjectObj, fallback = fallback)

        val seasons = mutableListOf<MovieBoxSeason>()
        val resourceObj = dataObj.optJSONObject("resource") ?: subjectObj.optJSONObject("resource")
        val seasonsArr = resourceObj?.optJSONArray("seasons") ?: dataObj.optJSONArray("seasons")
        if (seasonsArr != null) {
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                val se = sObj.optInt("se", sObj.optInt("season", i + 1))
                val maxEp = sObj.optInt("maxEp", sObj.optInt("allEp", 1)).coerceAtLeast(1)
                val resList = mutableListOf<Int>()
                val resArr = sObj.optJSONArray("resolutions")
                if (resArr != null) {
                    for (r in 0 until resArr.length()) {
                        val rObj = resArr.optJSONObject(r)
                        val rVal = rObj?.optInt("resolution") ?: resArr.optInt(r, 0)
                        if (rVal > 0) resList.add(rVal)
                    }
                }
                val allEpList = sObj.optString("allEp")
                    .split(",")
                    .mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n > 0 } }
                    .distinct()
                    .sorted()
                if (se > 0) {
                    seasons.add(MovieBoxSeason(se, maxEp, resList.distinct().sortedDescending(), allEpList))
                }
            }
        }

        val dubs = mutableListOf<MovieBoxDubVariant>()
        val dubsArr = subjectObj.optJSONArray("dubs") ?: dataObj.optJSONArray("dubs")
        if (dubsArr != null) {
            for (i in 0 until dubsArr.length()) {
                val dObj = dubsArr.optJSONObject(i) ?: continue
                val dId = cleanOptString(dObj, "subjectId").ifBlank { cleanOptString(dObj, "subject_id") }
                val dPath = cleanOptString(dObj, "detailPath").ifBlank { cleanOptString(dObj, "slug") }
                val dLang = cleanOptString(dObj, "lanName")
                    .ifBlank { cleanOptString(dObj, "language") }
                    .ifBlank { cleanOptString(dObj, "lanCode").ifBlank { "Original" } }
                if (dId.isNotBlank()) {
                    dubs.add(MovieBoxDubVariant(subjectId = dId, detailPath = dPath, language = dLang))
                }
            }
        }

        val cast = mutableListOf<MovieBoxCastMember>()
        val crew = mutableListOf<MovieBoxCastMember>()
        val starsArr = dataObj.optJSONArray("stars") ?: subjectObj.optJSONArray("stars")
        if (starsArr != null) {
            val castByKey = LinkedHashMap<String, MovieBoxCastMember>()
            val crewByKey = LinkedHashMap<String, MovieBoxCastMember>()
            for (i in 0 until starsArr.length().coerceAtMost(40)) {
                val cObj = starsArr.optJSONObject(i) ?: continue
                val name = cleanOptString(cObj, "name")
                if (name.isBlank()) continue
                val character = cleanOptString(cObj, "character")
                val avatarUrl = cleanOptString(cObj, "avatarUrl")
                val staffType = cObj.optInt("staffType", 1)
                val normKey = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                    .lowercase()
                    .replace(Regex("[^a-z0-9]+"), " ")
                    .trim()
                if (normKey.isBlank()) continue

                val isDirector = staffType == 2 || character.equals("Director", ignoreCase = true)
                val isWriter = staffType == 3 || character.equals("Writer", ignoreCase = true)

                if (isDirector || isWriter) {
                    val roleLabel = when {
                        character.isNotBlank() -> character
                        isDirector -> "Director"
                        else -> "Writer"
                    }
                    val crewKey = "${normKey}_${roleLabel.lowercase()}"
                    val candidate = MovieBoxCastMember(
                        name = name,
                        character = roleLabel,
                        avatarUrl = avatarUrl,
                        staffType = if (isDirector) 2 else 3
                    )
                    val existing = crewByKey[crewKey]
                    if (existing == null || (existing.avatarUrl.isBlank() && candidate.avatarUrl.isNotBlank())) {
                        crewByKey[crewKey] = candidate
                    }
                } else {
                    val candidate = MovieBoxCastMember(
                        name = name,
                        character = character,
                        avatarUrl = avatarUrl,
                        staffType = 1
                    )
                    val existing = castByKey[normKey]
                    if (existing == null ||
                        (existing.avatarUrl.isBlank() && candidate.avatarUrl.isNotBlank()) ||
                        (existing.character.isBlank() && candidate.character.isNotBlank())
                    ) {
                        castByKey[normKey] = candidate
                    }
                }
            }
            cast.addAll(castByKey.values.take(18))
            crew.addAll(crewByKey.values.take(8))
        }

        val finalSubject = if (seasons.isNotEmpty() && !parsedSubject.isSeries) {
            parsedSubject.copy(subjectType = 2)
        } else {
            parsedSubject
        }

        return MovieBoxDetail(
            subject = finalSubject,
            seasons = seasons.sortedBy { it.seasonNumber },
            dubs = MovieBoxCatalogBridge.sortDubsForIndia(dubs, finalSubject.subjectId),
            cast = cast,
            crew = crew,
            rawJsonSnippet = json.toString(2).take(2200)
        )
    }

    private fun extractTokenFromJson(body: String) {
        if (!body.trimStart().startsWith("{")) return
        runCatching {
            val root = JSONObject(body)
            val data = root.optJSONObject("data") ?: root
            val token = cleanOptString(data, "token")
                .ifBlank { cleanOptString(data, "accessToken") }
                .ifBlank { cleanOptString(data, "jwt") }
                .ifBlank { cleanOptString(data, "account") }
            var changed = false
            if (token.isNotBlank() && token != guestJwtOrCookie) {
                guestJwtOrCookie = token
                changed = true
            }
            val uid = cleanOptString(data, "userId").ifBlank { cleanOptString(data, "uid") }
            if (uid.isNotBlank() && uid != guestUserId) {
                guestUserId = uid
                changed = true
            }
            if (changed) persistSessionState()
        }
    }

    private val BLOCKED_GENRE_TOKENS = setOf(
        "adult", "erotic", "hentai", "18+", "softcore", "nsfw", "anime ost", "hip hop & rap", "music video"
    )

    private fun isCleanPlayableSubject(
        rawSubjectType: Int,
        genres: List<String>,
        allowShortTv: Boolean = false
    ): Boolean {
        // Skip music videos (6), kids songs (5), games/walkthroughs (8), or non-playable promos
        if (rawSubjectType in setOf(4, 5, 6, 8, 9)) return false
        if (rawSubjectType == 7 && !allowShortTv) return false
        if (genres.any { g ->
                val lower = g.trim().lowercase()
                lower in BLOCKED_GENRE_TOKENS || lower.contains("adult") || lower.contains("erotic") || lower.contains("hentai")
            }
        ) {
            return false
        }
        return true
    }

    private fun extractSubjectsFromAnyJson(
        root: JSONObject,
        defaultSubjectType: Int? = null,
        allowShortTv: Boolean = false
    ): List<MovieBoxSubject> {
        val data = root.optJSONObject("data") ?: root
        val arrays = listOfNotNull(
            data.optJSONArray("subjectList"),
            data.optJSONArray("items"),
            data.optJSONArray("list"),
            data.optJSONArray("subjects"),
            data.optJSONArray("results"),
            root.optJSONArray("items"),
            root.optJSONArray("results")
        )
        for (arr in arrays) {
            val parsed = parseSubjectArray(
                arr = arr,
                sectionHint = "",
                defaultSubjectType = defaultSubjectType,
                allowShortTv = allowShortTv
            )
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseSubjectArray(
        arr: JSONArray,
        sectionHint: String = "",
        defaultSubjectType: Int? = null,
        allowShortTv: Boolean = false
    ): List<MovieBoxSubject> {
        val out = mutableListOf<MovieBoxSubject>()
        val hintIsShortTv = allowShortTv || sectionHint.contains("short", ignoreCase = true)
        val hintIsSeries = sectionHint.contains("series", ignoreCase = true) ||
            sectionHint.contains("drama", ignoreCase = true) ||
            sectionHint.contains("shows", ignoreCase = true) ||
            hintIsShortTv
        for (i in 0 until arr.length()) {
            val raw = arr.optJSONObject(i) ?: continue
            val rawImgObj = raw.optJSONObject("image")
            val outerBannerImg = rawImgObj?.let { cleanOptString(it, "url") }
                ?.takeIf { it.startsWith("http") }
                ?: cleanOptString(raw, "image").takeIf { it.startsWith("http") }
            val outerImgW = rawImgObj?.optInt("width", 0) ?: 0
            val outerImgH = rawImgObj?.optInt("height", 0) ?: 0
            val outerImgFormat = rawImgObj?.optString("format").orEmpty()
            val isPopOutCustomArt = !outerBannerImg.isNullOrBlank() &&
                (outerImgFormat.equals("png", ignoreCase = true) || outerBannerImg.endsWith(".png", ignoreCase = true)) &&
                (outerImgH == 0 || outerImgW == 0 || outerImgH >= outerImgW)
            val outerTitle = cleanOptString(raw, "title")
            val obj = raw.optJSONObject("subject") ?: raw
            val rawExplicitType = obj.optInt("subjectType", obj.optInt("subject_type", 0))
            val inferredType = defaultSubjectType ?: if (hintIsSeries) 2 else null
            val parsed = parseSingleSubject(
                obj = obj,
                defaultSubjectType = inferredType,
                backdropOverride = outerBannerImg
            ).let { sub ->
                val withTitle = if (sub.title.isBlank() && outerTitle.isNotBlank()) sub.copy(title = outerTitle) else sub
                if (isPopOutCustomArt && withTitle.customArtworkUrl.isBlank()) {
                    withTitle.copy(customArtworkUrl = outerBannerImg!!)
                } else {
                    withTitle
                }
            }
            // Skip promotional banner ads, music videos, and adult-tagged entries
            if (parsed.title.isNotBlank() &&
                (parsed.subjectId.isNotBlank() || parsed.detailPath.isNotBlank()) &&
                isCleanPlayableSubject(rawExplicitType, parsed.genres, allowShortTv = hintIsShortTv)
            ) {
                out.add(parsed)
            }
        }
        return out
    }

    private fun parseSingleSubject(
        obj: JSONObject,
        fallback: MovieBoxSubject? = null,
        defaultSubjectType: Int? = null,
        backdropOverride: String? = null
    ): MovieBoxSubject {
        val id = cleanOptString(obj, "subjectId")
            .ifBlank { cleanOptString(obj, "subject_id") }
            .ifBlank { cleanOptString(obj, "id") }
            .ifBlank { fallback?.subjectId.orEmpty() }

        val title = cleanOptString(obj, "title")
            .ifBlank { cleanOptString(obj, "name") }
            .ifBlank { fallback?.title.orEmpty() }

        val detailPath = cleanOptString(obj, "detailPath")
            .ifBlank { cleanOptString(obj, "detail_path") }
            .ifBlank { cleanOptString(obj, "slug") }
            .ifBlank { fallback?.detailPath.orEmpty() }

        val coverObj = obj.optJSONObject("cover")
        val posterUrl = coverObj?.let { cleanOptString(it, "url") }?.takeIf { it.isNotBlank() }
            ?: cleanOptString(obj, "poster_url").takeIf { it.isNotBlank() }
            ?: cleanOptString(obj, "poster").takeIf { it.isNotBlank() }
            ?: cleanOptString(obj, "coverUrl").takeIf { it.isNotBlank() }
            ?: cleanOptString(obj, "image").takeIf { it.startsWith("http") }
            ?: backdropOverride?.takeIf { it.isNotBlank() }
            ?: fallback?.posterUrl.orEmpty()

        val trailerObj = obj.optJSONObject("trailer")
        val trailerUrl = trailerObj?.optJSONObject("videoAddress")
            ?.let { cleanOptString(it, "url") }
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: fallback?.trailerUrl.orEmpty()
        val trailerCoverUrl = trailerObj?.optJSONObject("cover")
            ?.let { cleanOptString(it, "url") }
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: fallback?.trailerCoverUrl.orEmpty()

        val stillsObj = obj.optJSONObject("stills")
        val backdropUrl = backdropOverride?.takeIf { it.isNotBlank() }
            ?: stillsObj?.let { cleanOptString(it, "url") }?.takeIf { it.isNotBlank() }
            ?: cleanOptString(obj, "backdrop_url").takeIf { it.isNotBlank() }
            ?: cleanOptString(obj, "backdrop").takeIf { it.isNotBlank() }
            ?: trailerCoverUrl.takeIf { it.isNotBlank() }
            ?: posterUrl.ifBlank { fallback?.backdropUrl.orEmpty() }

        val genreRaw = cleanOptString(obj, "genre")
        val genres = if (genreRaw.isNotBlank()) {
            genreRaw.split(",", "/").map { it.trim() }.filter { it.isNotBlank() }
        } else {
            val gArr = obj.optJSONArray("genres")
            if (gArr != null) {
                (0 until gArr.length()).mapNotNull { idx -> gArr.optString(idx).takeIf { it.isNotBlank() && it != "null" } }
            } else {
                fallback?.genres.orEmpty()
            }
        }

        val ratingVal = cleanOptString(obj, "imdbRatingValue")
            .ifBlank { cleanOptString(obj, "rating") }
            .ifBlank { fallback?.rating.orEmpty() }

        val imdbVoteCount = obj.optInt("imdbRatingCount", fallback?.imdbRatingCount ?: 0)
        val subtitlesText = cleanOptString(obj, "subtitles").ifBlank { fallback?.subtitlesText.orEmpty() }
        val updateInfoObj = obj.optJSONObject("updateInfo")
        val updateMaxEp = updateInfoObj?.optInt("maxEp", fallback?.updateMaxEp ?: 0) ?: (fallback?.updateMaxEp ?: 0)
        val updateMaxSe = updateInfoObj?.optInt("maxSe", fallback?.updateMaxSe ?: 0) ?: (fallback?.updateMaxSe ?: 0)
        val updateEndStatus = if (updateInfoObj != null && updateInfoObj.has("endStatus")) {
            updateInfoObj.optInt("endStatus", -1)
        } else {
            fallback?.updateEndStatus ?: -1
        }

        val explicitType = obj.optInt("subjectType", obj.optInt("subject_type", 0))
        val looksLikeSeries = title.contains(Regex("\\bS\\d+(?:-S\\d+)?\\b", RegexOption.IGNORE_CASE))
        val subjectType = when {
            explicitType in 1..2 -> explicitType
            explicitType == 7 -> 7 // Short TV dramas keep type 7 for Reels player + multi-episode playback
            defaultSubjectType != null -> defaultSubjectType
            looksLikeSeries -> 2
            else -> fallback?.subjectType ?: 1
        }

        val resolvedReleaseDate = cleanOptString(obj, "appointmentDate")
            .ifBlank { cleanOptString(obj, "releaseDate") }
            .ifBlank { cleanOptString(obj, "year") }
            .ifBlank { fallback?.releaseDate.orEmpty() }

        return MovieBoxSubject(
            subjectId = id,
            detailPath = detailPath,
            title = title,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            releaseDate = resolvedReleaseDate,
            rating = ratingVal,
            genres = genres,
            subjectType = subjectType,
            description = cleanOptString(obj, "description")
                .ifBlank { cleanOptString(obj, "overview") }
                .ifBlank { fallback?.description.orEmpty() },
            country = cleanOptString(obj, "countryName").ifBlank { fallback?.country.orEmpty() },
            hasResource = obj.optBoolean("hasResource", obj.optBoolean("has_resource", fallback?.hasResource ?: true)),
            durationSeconds = obj.optInt("duration", fallback?.durationSeconds ?: 0),
            imdbRatingCount = imdbVoteCount,
            subtitlesText = subtitlesText,
            trailerUrl = trailerUrl,
            trailerCoverUrl = trailerCoverUrl,
            updateEndStatus = updateEndStatus,
            updateMaxEp = updateMaxEp,
            updateMaxSe = updateMaxSe
        )
    }

    private fun parseStreamsFromJson(
        root: JSONObject,
        sourceTag: String,
        target: MutableList<MovieBoxStream>
    ) {
        val data = root.optJSONObject("data") ?: root
        val arrayCandidates = listOf(
            data.optJSONArray("sources") to "MP4",
            data.optJSONArray("streams") to "MP4",
            data.optJSONArray("downloads") to "MP4",
            data.optJSONArray("hls") to "HLS",
            data.optJSONArray("dash") to "DASH",
            data.optJSONArray("list") to "MP4",
            root.optJSONArray("sources") to "MP4",
            root.optJSONArray("streams") to "MP4",
            root.optJSONArray("hls") to "HLS",
            root.optJSONArray("dash") to "DASH"
        )

        for ((arr, defaultFormat) in arrayCandidates) {
            if (arr == null) continue
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val url = cleanOptString(s, "url")
                    .ifBlank { cleanOptString(s, "playUrl") }
                    .ifBlank { cleanOptString(s, "downloadUrl") }
                if (url.isBlank() || !url.startsWith("http")) continue

                val resInt = s.optInt("resolutions", 0).takeIf { it > 0 }
                    ?: cleanOptString(s, "resolutions")
                        .split(",")
                        .mapNotNull { it.trim().filter(Char::isDigit).toIntOrNull() }
                        .maxOrNull()
                    ?: cleanOptString(s, "resolution").filter(Char::isDigit).toIntOrNull()
                    ?: s.optInt("resolution", 0).takeIf { it > 0 }
                    ?: cleanOptString(s, "quality").filter(Char::isDigit).toIntOrNull()
                    ?: inferResolutionFromUrl(url)

                val qualityLabel = when {
                    resInt >= 2160 -> "4K (2160p)"
                    resInt > 0 -> "${resInt}p"
                    else -> cleanOptString(s, "resolution").ifBlank { cleanOptString(s, "quality").ifBlank { "HD" } }
                }

                val rawFormat = cleanOptString(s, "format").uppercase()
                val format = when {
                    rawFormat.contains("HLS") || url.contains(".m3u8", ignoreCase = true) -> "HLS"
                    rawFormat.contains("DASH") || url.contains(".mpd", ignoreCase = true) -> "DASH"
                    rawFormat.isNotBlank() -> rawFormat
                    else -> defaultFormat
                }

                val sizeBytes = s.optLong("size", 0L).takeIf { it > 0L }
                    ?: cleanOptString(s, "size").toLongOrNull() ?: 0L
                val durationSec = MovieBoxMobileBff.parseDurationSeconds(s)
                if (MovieBoxMobileBff.isDecoyStream(url, sizeBytes, durationSec)) continue

                val customHeaders = buildHeadersForStreamUrl(url).toMutableMap()
                val signCookie = cleanOptString(s, "signCookie")
                    .replace("\r", "").replace("\n", "").trim()
                if (signCookie.isNotBlank()) customHeaders["Cookie"] = signCookie
                val hdrObj = s.optJSONObject("headers")
                if (hdrObj != null) {
                    hdrObj.keys().forEach { k ->
                        val cleanKey = k.replace("\r", "").replace("\n", "").trim()
                        val lowerKey = cleanKey.lowercase()
                        if (cleanKey.isBlank() || lowerKey == "host" || lowerKey == "content-length") return@forEach
                        val v = cleanOptString(hdrObj, k).replace("\r", "").replace("\n", "").trim()
                        if (v.isNotBlank()) customHeaders[cleanKey] = v
                    }
                }

                target.add(
                    MovieBoxStream(
                        id = "${sourceTag.lowercase()}:$i:${cleanOptString(s, "id").ifBlank { qualityLabel }}",
                        url = url,
                        quality = qualityLabel,
                        resolutionInt = resInt,
                        format = format,
                        sizeBytes = sizeBytes,
                        durationSeconds = durationSec,
                        codec = cleanOptString(s, "codec").ifBlank { cleanOptString(s, "codecName") },
                        sourceTag = sourceTag,
                        headers = customHeaders
                    )
                )
            }
        }
    }

    private fun parseSubtitlesFromJson(root: JSONObject, target: MutableList<MovieBoxSubtitle>) {
        val data = root.optJSONObject("data") ?: root
        val arrays = listOfNotNull(
            data.optJSONArray("captions"),
            data.optJSONArray("subtitles"),
            root.optJSONArray("captions"),
            root.optJSONArray("subtitles")
        )
        for (arr in arrays) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val url = cleanOptString(c, "url").ifBlank { cleanOptString(c, "subUrl") }
                if (url.isBlank() || !url.startsWith("http")) continue
                val lang = cleanOptString(c, "lanName")
                    .ifBlank { cleanOptString(c, "language") }
                    .ifBlank { cleanOptString(c, "lang") }
                    .ifBlank { cleanOptString(c, "lan").ifBlank { "Subtitle" } }
                val code = cleanOptString(c, "lan").ifBlank { cleanOptString(c, "langCode").ifBlank { "en" } }
                val format = when {
                    url.contains(".vtt", ignoreCase = true) -> "vtt"
                    url.contains(".ass", ignoreCase = true) -> "ass"
                    else -> "srt"
                }
                target.add(
                    MovieBoxSubtitle(
                        id = cleanOptString(c, "id").ifBlank { "sub_$i" },
                        language = lang,
                        languageCode = code,
                        url = url,
                        format = format
                    )
                )
            }
        }
    }

    private fun finalizeStreamBundle(
        streams: List<MovieBoxStream>,
        subtitles: List<MovieBoxSubtitle>,
        rawDebug: String,
        epLabel: String,
        isLimited: Boolean = false,
        preferDashOverShortMovie: Boolean = false
    ): MovieBoxStreamBundle {
        val mergedStreams = streams
            .groupBy { it.url }
            .values
            .map { dupes ->
                val base = dupes.maxByOrNull { it.durationSeconds } ?: dupes.first()
                base.copy(
                    sizeBytes = dupes.maxOfOrNull { it.sizeBytes } ?: base.sizeBytes,
                    durationSeconds = dupes.maxOfOrNull { it.durationSeconds } ?: base.durationSeconds,
                    resolutionInt = dupes.maxOfOrNull { it.resolutionInt } ?: base.resolutionInt
                )
            }
        val uniqueStreams = MovieBoxMobileBff.sortStreamsByCompleteness(
            mergedStreams,
            preferDashOverShortMovie = preferDashOverShortMovie
        )

        val uniqueSubs = subtitles
            .distinctBy { it.url }
            .sortedWith(
                compareBy<MovieBoxSubtitle> {
                    when {
                        it.languageCode.equals("en", ignoreCase = true) || it.language.contains("English", ignoreCase = true) -> 0
                        it.languageCode.equals("hi", ignoreCase = true) || it.language.contains("Hindi", ignoreCase = true) -> 1
                        else -> 2
                    }
                }.thenBy { it.language }
            )

        val err = if (uniqueStreams.isEmpty()) {
            "No playable streams returned for $epLabel. Tap the </> icon to inspect raw API output."
        } else null

        return MovieBoxStreamBundle(
            streams = uniqueStreams,
            subtitles = uniqueSubs,
            rawDebugInfo = rawDebug,
            errorMessage = err,
            isLimited = isLimited
        )
    }

    private fun cleanOptString(obj: JSONObject, key: String): String {
        if (obj.isNull(key)) return ""
        val value = obj.optString(key, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    private fun inferResolutionFromUrl(url: String): Int {
        return when {
            url.contains("2160") || url.contains("4k", ignoreCase = true) -> 2160
            url.contains("1080") -> 1080
            url.contains("720") -> 720
            url.contains("480") -> 480
            url.contains("360") -> 360
            else -> 720
        }
    }

    private fun rootDomain(host: String): String {
        val parts = host.split(".")
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts.last()}" else host
    }

    private fun recordLog(endpoint: String, statusCode: Int, latencyMs: Long, note: String) {
        val entry = MovieBoxDiagnosticEntry(
            endpoint = endpoint,
            statusCode = statusCode,
            latencyMs = latencyMs,
            note = note
        )
        val current = _sessionStatus.value
        val updatedLogs = (listOf(entry) + current.recentLogs).take(25)
        _sessionStatus.value = current.copy(recentLogs = updatedLogs)
    }

    private fun updateSessionState(
        host: String,
        hasSession: Boolean,
        latencyMs: Long,
        healthy: Boolean,
        error: String?
    ) {
        val cookieCount = cookieStore.values.sumOf { it.size }
        val preview = when {
            engineMode == MovieBoxEngineMode.CUSTOM_FASTAPI && healthy -> "FastAPI Connected"
            guestJwtOrCookie.length >= 12 -> "JWT/Session: ${guestJwtOrCookie.take(8)}…${guestJwtOrCookie.takeLast(4)}"
            cookieCount > 0 -> "Guest Session Active ($cookieCount cookies)"
            healthy -> "Mirror Ready (Guest)"
            else -> "No Active Session"
        }
        _sessionStatus.value = _sessionStatus.value.copy(
            mode = engineMode,
            activeHost = host,
            customFastApiUrl = customFastApiUrl,
            hasGuestSession = hasSession,
            sessionPreview = preview,
            lastLatencyMs = latencyMs,
            isHealthy = healthy,
            lastError = error
        )
    }
}
