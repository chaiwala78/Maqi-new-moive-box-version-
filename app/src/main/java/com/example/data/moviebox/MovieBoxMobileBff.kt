package com.example.data.moviebox

import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Multi-tab ranked shelf returned natively by MovieBox Android app's
 * `RANKING_LIST_MULTI_TAB` sections (e.g., Movie Rankings / Trending Movies,
 * Series Rankings / Trending TV Series, Anime Rankings).
 */
data class MobileMultiTabRanking(
    val title: String,
    val tabs: Map<String, List<MovieBoxSubject>>
)

/**
 * Top-level Home tab descriptor returned natively by MovieBox Android app's
 * `GET /wefeed-mobile-bff/subject-api/home-tab`.
 */
data class MobileHomeTabInfo(
    val tabId: Int,
    val name: String,
    val tabCode: String,
    val type: String
)

/**
 * Category filter tile returned inside a `FILTER` section of `tab-operating`
 * (e.g. Crime, Romance, Action, Comedy, Thriller, Drama with official artwork).
 */
@JsonClass(generateAdapter = true)
data class MobileCategoryFilterChip(
    val title: String,
    val imageUrl: String = "",
    val filterUrl: String = ""
)

/**
 * Curated franchise/collection card inside MovieBox CUSTOM sections whose deepLink points to
 * `categoryType=<id>` (e.g. Movie Series 315x402 pop-out PNGs, Fan Favorites, Global Hits, Seasonal Anime).
 */
@JsonClass(generateAdapter = true)
data class MobileFranchiseCollection(
    val id: String,
    val title: String,
    val imageUrl: String,
    val isPortrait: Boolean = true
)

@JsonClass(generateAdapter = true)
data class MobileFranchiseShelf(
    val title: String,
    val isPortraitPopOut: Boolean = true,
    val items: List<MobileFranchiseCollection> = emptyList()
)

/**
 * Complete parsed payload from official MovieBox Android Mobile BFF
 * (`GET /wefeed-mobile-bff/tab-operating?tabId=...`).
 */
data class MobileTabOperatingData(
    val tabId: Int,
    val banners: List<MovieBoxSubject>,
    val rankings: List<MobileMultiTabRanking>,
    val shelves: List<MovieBoxShelf>,
    val customStars: List<MovieBoxCastMember>,
    val isAfricaFallback: Boolean,
    val filterChips: List<MobileCategoryFilterChip> = emptyList(),
    val collectionShelves: List<MobileFranchiseShelf> = emptyList()
)

/**
 * Official MovieBox Android Mobile BFF client (`com.community.mbox.in` / `api.inmoviebox.com`).
 *
 * Uses the exact `x-tr-signature` HMAC-MD5 gateway signing protocol so devices on Indian
 * networks receive the 100% identical live catalog as the official MovieBox India Android app
 * (`tabId=0` Trending, `tabId=2` Movie, `tabId=5` TV, `tabId=7` ShortTV, `tabId=8` Anime).
 */
object MovieBoxMobileBff {
    private const val TAG = "MovieBoxMobileBff"
    private const val VERSION_NAME = "3.0.15.0513.03"
    private const val VERSION_CODE = 50020126

    @Volatile private var remoteMobileHosts: List<String> = emptyList()
    @Volatile private var activeMobileHostIndex: Int = 0
    @Volatile private var remoteGatewayAppId: String = ""
    @Volatile private var remoteGatewaySecretB64: String = ""
    @Volatile private var cachedSecretB64Key: String = ""
    @Volatile private var cachedSecretKeyBytes: ByteArray? = null

    private val deviceId: String = UUID.randomUUID().toString().replace("-", "")
    private val gaid: String = UUID.randomUUID().toString()

    private fun currentGatewayAppId(): String =
        remoteGatewayAppId.ifBlank { AppSecurityUtil.getMovieBoxGatewayAppId() }

    private fun currentCertSha256(): String =
        AppSecurityUtil.getMovieBoxCertSha256()

    private fun currentIndiaPackage(): String =
        AppSecurityUtil.getMovieBoxIndiaPackage()

    private fun currentSecretKeyBytes(): ByteArray {
        val activeB64 = remoteGatewaySecretB64.ifBlank { AppSecurityUtil.getMovieBoxGatewaySecretB64() }
        val cached = cachedSecretKeyBytes
        if (cached != null && cachedSecretB64Key == activeB64) return cached
        val decoded = Base64.decode(activeB64, Base64.DEFAULT)
        cachedSecretB64Key = activeB64
        cachedSecretKeyBytes = decoded
        return decoded
    }

    private fun activeMobileHosts(): List<String> {
        val custom = remoteMobileHosts
        return if (custom.isNotEmpty()) custom else AppSecurityUtil.getDefaultMovieBoxMobileHosts()
    }

    private fun orderedMobileHosts(): List<String> {
        val hosts = activeMobileHosts()
        if (hosts.size <= 1) return hosts
        val start = activeMobileHostIndex.coerceIn(0, hosts.lastIndex)
        return (start until hosts.size).map { hosts[it] } + (0 until start).map { hosts[it] }
    }

    private fun markMobileHostHealthy(host: String) {
        val hosts = activeMobileHosts()
        val idx = hosts.indexOfFirst { it.equals(host, ignoreCase = true) }
        if (idx >= 0) activeMobileHostIndex = idx
    }

    fun applyRemoteConfig(
        hosts: List<String>? = null,
        gatewayAppId: String? = null,
        gatewaySecretB64: String? = null
    ) {
        if (!hosts.isNullOrEmpty()) {
            val cleaned = hosts.map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") || it.startsWith("http://") }
            if (cleaned.isNotEmpty()) {
                remoteMobileHosts = cleaned
                activeMobileHostIndex = 0
            }
        }
        if (!gatewayAppId.isNullOrBlank()) {
            remoteGatewayAppId = gatewayAppId.trim()
        }
        if (!gatewaySecretB64.isNullOrBlank()) {
            remoteGatewaySecretB64 = gatewaySecretB64.trim()
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .apply { AppSecurityUtil.applyReleaseHttpHardening(this) }
        .build()

    @Volatile private var cachedHomeTabs: List<MobileHomeTabInfo> = emptyList()
    @Volatile private var cachedHomeTabsAtMs: Long = 0L

    private val visitorTokenMutex = Mutex()
    @Volatile private var cachedVisitorToken: String = ""
    @Volatile private var cachedVisitorTokenExpMs: Long = 0L

    /**
     * Obtains a guest/visitor JWT token from the official MovieBox Android gateway
     * (`POST /wefeed-mobile-bff/user-api/visitor-login` with `{}`) required by `subject-api/search/v2`.
     * Tokens last ~90 days; cached in RAM and auto-refreshed before expiry or on 401/441.
     */
    private suspend fun ensureVisitorToken(
        forceRefresh: Boolean = false,
        failedToken: String? = null
    ): String? {
        val now = System.currentTimeMillis()
        val current = cachedVisitorToken
        if (current.isNotBlank() && now < cachedVisitorTokenExpMs) {
            if (!forceRefresh || (failedToken != null && current != failedToken)) {
                return current
            }
        }
        return visitorTokenMutex.withLock {
            val recheckNow = System.currentTimeMillis()
            val recheckTok = cachedVisitorToken
            if (recheckTok.isNotBlank() && recheckNow < cachedVisitorTokenExpMs) {
                if (!forceRefresh || (failedToken != null && recheckTok != failedToken)) {
                    return@withLock recheckTok
                }
            }
            val path = "/wefeed-mobile-bff/user-api/visitor-login"
            for (host in orderedMobileHosts()) {
                val fullUrl = "$host$path"
                try {
                    val req = buildSignedPostRequest(fullUrl, host, "{}")
                    client.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        val headerToken = extractTokenFromXUserHeader(resp.header("x-user"))
                        var token = ""
                        if (resp.isSuccessful && body.isNotBlank()) {
                            val root = runCatching { JSONObject(body) }.getOrNull()
                            if (root != null && root.optInt("code", -1) == 0) {
                                token = root.optJSONObject("data")?.optString("token").orEmpty().trim()
                            }
                        }
                        if (token.isBlank()) token = headerToken
                        if (token.isNotBlank()) {
                            cachedVisitorToken = token
                            cachedVisitorTokenExpMs = resolveJwtExpiryMs(token, recheckNow)
                            markMobileHostHealthy(host)
                            return@withLock token
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Mobile visitor-login error on $host: ${e.message}")
                }
            }
            null
        }
    }

    private fun extractTokenFromXUserHeader(xUser: String?): String {
        val raw = xUser?.trim().orEmpty()
        if (raw.isBlank()) return ""
        return runCatching { JSONObject(raw).optString("token").trim() }.getOrDefault("")
    }

    private fun resolveJwtExpiryMs(jwt: String, nowMs: Long): Long {
        val fallback = nowMs + 24L * 60L * 60L * 1000L
        return try {
            val parts = jwt.split(".")
            if (parts.size < 2) return fallback
            val payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val expSec = JSONObject(String(payloadBytes, Charsets.UTF_8)).optLong("exp", 0L)
            if (expSec <= 0L) return fallback
            val safetyMarginMs = 60L * 60L * 1000L
            (expSec * 1000L - safetyMarginMs).coerceAtLeast(nowMs + 5L * 60L * 1000L)
        } catch (_: Exception) {
            fallback
        }
    }

    /**
     * Fetches the official region-aware top Home tab list from MovieBox Android Mobile BFF
     * (`GET /wefeed-mobile-bff/subject-api/home-tab`). On Indian IPs this includes the official
     * "Indian" tab with its exact live `tabId`.
     */
    suspend fun fetchHomeTabs(forceRefresh: Boolean = false): Result<List<MobileHomeTabInfo>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedHomeTabs.isNotEmpty() && (now - cachedHomeTabsAtMs) < 30 * 60 * 1000L) {
            return@withContext Result.success(cachedHomeTabs)
        }
        val path = "/wefeed-mobile-bff/subject-api/home-tab"
        var lastErr = "Mobile home-tab unreachable"
        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                val req = buildSignedGetRequest(fullUrl, host)
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful || body.isBlank()) {
                        lastErr = "HTTP ${resp.code} on $host"
                        return@use
                    }
                    val root = JSONObject(body)
                    if (root.optInt("code", -1) != 0) {
                        lastErr = "code=${root.optInt("code")}"
                        return@use
                    }
                    val tabsArr = root.optJSONObject("data")?.optJSONArray("tabs") ?: return@use
                    val parsed = mutableListOf<MobileHomeTabInfo>()
                    for (i in 0 until tabsArr.length()) {
                        val obj = tabsArr.optJSONObject(i) ?: continue
                        val id = obj.optInt("tabId", -1)
                        val name = obj.optString("name", "").trim()
                        val code = obj.optString("tabCode", "").trim()
                        val type = obj.optString("type", "").trim()
                        if (id >= 0 && (name.isNotBlank() || code.isNotBlank())) {
                            parsed.add(MobileHomeTabInfo(tabId = id, name = name, tabCode = code, type = type))
                        }
                    }
                    if (parsed.isNotEmpty()) {
                        markMobileHostHealthy(host)
                        cachedHomeTabs = parsed
                        cachedHomeTabsAtMs = System.currentTimeMillis()
                        return@withContext Result.success(parsed)
                    }
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "err"
                Log.w(TAG, "Mobile home-tab error on $host: $lastErr")
            }
        }
        Result.failure(Exception(lastErr))
    }

    /**
     * Dynamically resolves an official MovieBox Home tab ID by name or tabCode
     * (e.g. "Indian", "Movie", "TV", "ShortTV").
     */
    suspend fun resolveOfficialTabId(tabNameOrCode: String): Int? {
        val target = tabNameOrCode.trim().lowercase()
        if (target.isBlank()) return null
        val tabs = fetchHomeTabs().getOrNull().orEmpty()
        if (tabs.isEmpty()) return null
        val exact = tabs.firstOrNull {
            it.name.equals(target, ignoreCase = true) || it.tabCode.equals(target, ignoreCase = true)
        }
        if (exact != null) return exact.tabId
        return tabs.firstOrNull {
            it.name.lowercase().contains(target) ||
                it.tabCode.lowercase().contains(target) ||
                (target == "indian" && (it.name.contains("india", ignoreCase = true) || it.tabCode.contains("india", ignoreCase = true)))
        }?.tabId
    }

    suspend fun fetchTabOperating(tabId: Int): Result<MobileTabOperatingData> = withContext(Dispatchers.IO) {
        val path = "/wefeed-mobile-bff/tab-operating?tabId=$tabId"
        var lastErr = "Mobile BFF unreachable"

        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                val req = buildSignedGetRequest(fullUrl, host)
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful || body.isBlank()) {
                        lastErr = "HTTP ${resp.code} on $host"
                        return@use
                    }
                    val root = JSONObject(body)
                    val code = root.optInt("code", -1)
                    if (code != 0) {
                        lastErr = "code=$code msg=${root.optString("message")}"
                        return@use
                    }
                    val dataObj = root.optJSONObject("data") ?: return@use
                    val parsed = parseTabOperating(tabId, dataObj)
                    if (parsed.banners.isNotEmpty() || parsed.shelves.isNotEmpty() || parsed.rankings.isNotEmpty() || parsed.collectionShelves.isNotEmpty()) {
                        markMobileHostHealthy(host)
                        return@withContext Result.success(parsed)
                    }
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "err"
                Log.w(TAG, "Mobile BFF error on $host (tabId=$tabId): $lastErr")
            }
        }
        Result.failure(Exception(lastErr))
    }

    /**
     * Official MovieBox Android Mobile BFF paginated catalog/filter endpoint:
     * `POST /wefeed-mobile-bff/subject-api/list`
     */
    suspend fun postSubjectList(
        channelId: Int,
        page: Int = 1,
        perPage: Int = 24,
        country: String? = null,
        classify: String? = null,
        genre: String? = null,
        sort: String = "ForYou",
        year: String? = null
    ): Result<Pair<List<MovieBoxSubject>, Boolean>> = withContext(Dispatchers.IO) {
        val path = "/wefeed-mobile-bff/subject-api/list"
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

        var lastErr = "Mobile subject-api/list unreachable"
        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                val req = buildSignedPostRequest(fullUrl, host, payload)
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful || body.isBlank()) {
                        lastErr = "HTTP ${resp.code} on $host"
                        return@use
                    }
                    val root = JSONObject(body)
                    if (root.optInt("code", -1) != 0) {
                        lastErr = "code=${root.optInt("code")} msg=${root.optString("message")}"
                        return@use
                    }
                    val dataObj = root.optJSONObject("data") ?: return@use
                    val itemsArr = dataObj.optJSONArray("items") ?: JSONArray()
                    val parsed = parseSubjects(itemsArr)

                    // Guard: if unfiltered global/movie/TV call returned predominantly Nigeria/Nollywood on non-India VPN/cloud IP, allow caller to fall back to India-geolocated H5
                    val isUnfiltered = country.isNullOrBlank() && classify.isNullOrBlank() && (channelId == 1 || channelId == 2)
                    if (isUnfiltered && parsed.size >= 4) {
                        val nigeriaCount = parsed.count { it.country.contains("Nigeria", ignoreCase = true) }
                        if (nigeriaCount * 100 / parsed.size >= 40) {
                            return@withContext Result.failure(Exception("Non-India fallback detected"))
                        }
                    }

                    markMobileHostHealthy(host)
                    val pager = dataObj.optJSONObject("pager")
                    val hasMore = pager?.optBoolean("hasMore", parsed.isNotEmpty()) ?: (parsed.size >= 8)
                    return@withContext Result.success(Pair(parsed, hasMore))
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "err"
                Log.w(TAG, "Mobile subject-api/list error on $host: $lastErr")
            }
        }
        Result.failure(Exception(lastErr))
    }

    /**
     * Official MovieBox Android Mobile BFF live Search Rank endpoint:
     * `GET /wefeed-mobile-bff/subject-api/search-rank`
     */
    suspend fun fetchSearchRank(): Result<Pair<List<MovieBoxSubject>, List<MovieBoxSubject>>> = withContext(Dispatchers.IO) {
        val path = "/wefeed-mobile-bff/subject-api/search-rank"
        var lastErr = "Mobile search-rank unreachable"
        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                val req = buildSignedGetRequest(fullUrl, host)
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful || body.isBlank()) {
                        lastErr = "HTTP ${resp.code} on $host"
                        return@use
                    }
                    val root = JSONObject(body)
                    if (root.optInt("code", -1) != 0) {
                        lastErr = "code=${root.optInt("code")}"
                        return@use
                    }
                    val dataObj = root.optJSONObject("data") ?: return@use
                    val movies = dataObj.optJSONArray("movie")?.let { parseSubjects(it) }.orEmpty()
                    val series = dataObj.optJSONArray("tv")?.let { parseSubjects(it) }.orEmpty()
                    if (movies.isNotEmpty() || series.isNotEmpty()) {
                        markMobileHostHealthy(host)
                        return@withContext Result.success(Pair(movies, series))
                    }
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "err"
                Log.w(TAG, "Mobile search-rank error on $host: $lastErr")
            }
        }
        Result.failure(Exception(lastErr))
    }

    /**
     * Official MovieBox Android Mobile BFF live Search Suggestions endpoint:
     * `GET /wefeed-mobile-bff/subject-api/search-suggest?keyword=...`
     */
    suspend fun fetchSearchSuggestions(keyword: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.length < 2) return@withContext Result.success(emptyList())
        val encoded = URLEncoder.encode(q, "UTF-8")
        val path = "/wefeed-mobile-bff/subject-api/search-suggest?keyword=$encoded"
        var lastErr = "Mobile search-suggest unreachable"
        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                val req = buildSignedGetRequest(fullUrl, host)
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful || body.isBlank()) {
                        lastErr = "HTTP ${resp.code} on $host"
                        return@use
                    }
                    val root = JSONObject(body)
                    if (root.optInt("code", -1) != 0) {
                        lastErr = "code=${root.optInt("code")}"
                        return@use
                    }
                    val dataObj = root.optJSONObject("data") ?: return@use
                    val arr = dataObj.optJSONArray("items") ?: return@use
                    val words = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i)
                        val w = obj?.optString("word")?.ifBlank { obj.optString("title") }
                            ?: arr.optString(i)
                        if (!w.isNullOrBlank() && !w.equals("null", ignoreCase = true)) {
                            words.add(w.trim())
                        }
                    }
                    if (words.isNotEmpty()) {
                        markMobileHostHealthy(host)
                        return@withContext Result.success(words.distinct().take(8))
                    }
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "err"
            }
        }
        Result.failure(Exception(lastErr))
    }

    /**
     * Official MovieBox Android Mobile BFF search endpoint:
     * `POST /wefeed-mobile-bff/subject-api/search/v2`
     *
     * Requires a guest/visitor JWT token from `/wefeed-mobile-bff/user-api/visitor-login`
     * and `perPage <= 20` (gateway returns HTTP 400 LIMIT_EXCEED otherwise).
     * Returns the exact same catalog as the official MovieBox Android app (including
     * `Loki S1/S2`, `Naruto: Shippuden`, and India geo-localized `[Hindi]` dubs).
     */
    suspend fun search(
        keyword: String,
        tabId: String = "MovieTV",
        page: Int = 1,
        perPage: Int = 20
    ): Result<List<MovieBoxSubject>> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.isBlank()) return@withContext Result.success(emptyList())

        var token = ensureVisitorToken(forceRefresh = false)
            ?: return@withContext Result.failure(Exception("Unable to initialize MovieBox search session"))

        val path = "/wefeed-mobile-bff/subject-api/search/v2"
        val payload = JSONObject().apply {
            put("keyword", q)
            put("page", page.coerceAtLeast(1))
            // Gateway hard limit: "Up to 20" (400 LIMIT_EXCEED if > 20)
            put("perPage", perPage.coerceIn(1, 20))
            put("tabId", tabId.ifBlank { "MovieTV" })
            put("subjectType", 0)
        }.toString()

        var refreshedToken = false
        var lastErr = "Mobile search/v2 unreachable"

        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                var req = buildSignedPostRequest(fullUrl, host, payload, bearerToken = token)
                var retryWithFreshToken = false
                var parsedResult: Result<List<MovieBoxSubject>>? = null

                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 441) {
                        lastErr = "HTTP ${resp.code} on $host"
                        retryWithFreshToken = !refreshedToken
                        return@use
                    }
                    if (!resp.isSuccessful || body.isBlank()) {
                        lastErr = "HTTP ${resp.code} on $host"
                        return@use
                    }
                    val root = JSONObject(body)
                    val code = root.optInt("code", -1)
                    if (code == 401 || code == 441) {
                        lastErr = "code=$code on $host"
                        retryWithFreshToken = !refreshedToken
                        return@use
                    }
                    if (code != 0) {
                        lastErr = "code=$code msg=${root.optString("message")}"
                        return@use
                    }
                    val dataObj = root.optJSONObject("data") ?: return@use
                    val parsed = parseSearchV2Subjects(dataObj)
                    markMobileHostHealthy(host)
                    parsedResult = Result.success(parsed)
                }

                if (retryWithFreshToken) {
                    refreshedToken = true
                    val fresh = ensureVisitorToken(forceRefresh = true)
                    if (!fresh.isNullOrBlank()) {
                        token = fresh
                        req = buildSignedPostRequest(fullUrl, host, payload, bearerToken = token)
                        client.newCall(req).execute().use { retryResp ->
                            val retryBody = retryResp.body?.string().orEmpty()
                            if (retryResp.isSuccessful && retryBody.isNotBlank()) {
                                val retryRoot = JSONObject(retryBody)
                                if (retryRoot.optInt("code", -1) == 0) {
                                    val dataObj = retryRoot.optJSONObject("data")
                                    if (dataObj != null) {
                                        markMobileHostHealthy(host)
                                        return@withContext Result.success(parseSearchV2Subjects(dataObj))
                                    }
                                }
                            }
                            lastErr = "HTTP ${retryResp.code} after token refresh on $host"
                        }
                    }
                }

                parsedResult?.let { return@withContext it }
            } catch (e: Exception) {
                lastErr = e.message ?: "err"
                Log.w(TAG, "Mobile search/v2 error on $host: $lastErr")
            }
        }
        Result.failure(Exception(lastErr))
    }

    private fun parseSearchV2Subjects(dataObj: JSONObject): List<MovieBoxSubject> {
        val out = mutableListOf<MovieBoxSubject>()
        val resultsArr = dataObj.optJSONArray("results")
        if (resultsArr != null) {
            for (i in 0 until resultsArr.length()) {
                val group = resultsArr.optJSONObject(i) ?: continue
                val groupTitle = group.optString("title", "").lowercase()
                if (groupTitle.contains("fightzone") || groupTitle.contains("music")) continue
                val subs = group.optJSONArray("subjects") ?: continue
                out.addAll(parseSubjects(subs))
            }
        }
        if (out.isEmpty()) {
            dataObj.optJSONArray("items")?.let { out.addAll(parseSubjects(it)) }
        }
        // Keep only playable movie/series/short-tv entries (drop music=6, misc/gaming=8, fightzone=9)
        return out.filter { it.subjectType != 6 && it.subjectType != 8 && it.subjectType != 9 }
    }

    /**
     * Executes an authenticated Mobile BFF GET or POST request, auto-refreshing the visitor token
     * once if the gateway responds with HTTP/code 401 or 441.
     */
    private suspend fun executeAuthedJson(
        method: String,
        path: String,
        jsonBody: String = ""
    ): JSONObject? {
        var token = ensureVisitorToken(forceRefresh = false) ?: return null
        var refreshed = false

        for (host in orderedMobileHosts()) {
            val fullUrl = "$host$path"
            try {
                var needsRefresh = false
                var okJson: JSONObject? = null
                val req = buildSignedRequest(method, fullUrl, host, jsonBody, bearerToken = token)
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 441) {
                        needsRefresh = !refreshed
                        return@use
                    }
                    if (!resp.isSuccessful || body.isBlank()) return@use
                    val root = JSONObject(body)
                    val code = root.optInt("code", -1)
                    if (code == 401 || code == 441) {
                        needsRefresh = !refreshed
                        return@use
                    }
                    if (code == 0) {
                        markMobileHostHealthy(host)
                        okJson = root
                    }
                }
                if (okJson != null) return okJson
                if (needsRefresh) {
                    refreshed = true
                    val fresh = ensureVisitorToken(forceRefresh = true, failedToken = token) ?: continue
                    token = fresh
                    val retryReq = buildSignedRequest(method, fullUrl, host, jsonBody, bearerToken = token)
                    client.newCall(retryReq).execute().use { retryResp ->
                        val retryBody = retryResp.body?.string().orEmpty()
                        if (retryResp.isSuccessful && retryBody.isNotBlank()) {
                            val retryRoot = JSONObject(retryBody)
                            if (retryRoot.optInt("code", -1) == 0) {
                                markMobileHostHealthy(host)
                                return retryRoot
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Mobile authed $method $path error on $host: ${e.message}")
            }
        }
        return null
    }

    data class MovieBoxPushItem(
        val messageId: String,
        val subjectId: String,
        val title: String,
        val desc: String,
        val posterUrl: String,
        val subjectType: Int = 1
    )

    /**
     * Fetches MovieBox's live local push & notify-bar release items using our existing
     * authed Mobile BFF client (visitor-token auto-refresh + host failover).
     */
    suspend fun fetchPushNotifications(): List<MovieBoxPushItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<MovieBoxPushItem>()
        val seenSubjects = mutableSetOf<String>()
        val deeplinkIdRegex = Regex("""[?&]id=(\d+)""")

        fun extractSubjectId(item: JSONObject): String {
            val direct = item.optString("subjectId", "").trim()
            if (direct.isNotEmpty()) return direct
            val deeplink = item.optString("deeplink", "")
            return deeplinkIdRegex.find(deeplink)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }

        fun extractPoster(item: JSONObject, preferImageListFirst: Boolean): String {
            val keys = if (preferImageListFirst) listOf("imageList", "image", "cover") else listOf("image", "imageList", "cover")
            for (k in keys) {
                val arr = item.optJSONArray(k)
                if (arr != null && arr.length() > 0) {
                    val first = arr.optString(0, "").trim()
                    if (first.startsWith("http")) return first
                    val firstObj = arr.optJSONObject(0)
                    val objUrl = firstObj?.optString("url", "")?.trim().orEmpty()
                    if (objUrl.startsWith("http")) return objUrl
                }
                val str = item.optString(k, "").trim()
                if (str.startsWith("http")) return str
            }
            return ""
        }

        fun appendFromRoot(root: JSONObject?, preferImageListFirst: Boolean) {
            val items = root?.optJSONObject("data")?.optJSONArray("items") ?: return
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val subjectId = extractSubjectId(obj)
                val title = obj.optString("title", "").trim()
                if (subjectId.isEmpty() || title.isEmpty() || !seenSubjects.add(subjectId)) continue
                val msgId = obj.optString("messageId", "").trim().ifBlank { subjectId }
                val desc = obj.optString("desc", "").trim()
                val poster = extractPoster(obj, preferImageListFirst)
                val rawType = obj.optInt("subjectType", 0)
                val inferredType = when {
                    rawType in listOf(1, 2, 7) -> rawType
                    obj.optString("deeplink", "").contains("type=2") -> 2
                    else -> 1
                }
                results.add(
                    MovieBoxPushItem(
                        messageId = msgId,
                        subjectId = subjectId,
                        title = title,
                        desc = desc,
                        posterUrl = poster,
                        subjectType = inferredType
                    )
                )
            }
        }

        try {
            appendFromRoot(
                executeAuthedJson("GET", "/wefeed-mobile-bff/message/push/local/list"),
                preferImageListFirst = true
            )
        } catch (e: Exception) {
            Log.w(TAG, "fetchPushNotifications local/list error: ${e.message}")
        }

        try {
            appendFromRoot(
                executeAuthedJson("GET", "/wefeed-mobile-bff/message/notify-bar/v2?page=1&perPage=30"),
                preferImageListFirst = false
            )
        } catch (e: Exception) {
            Log.w(TAG, "fetchPushNotifications notify-bar/v2 error: ${e.message}")
        }

        results
    }

    /**
     * Fetches full subject metadata, dubs, cast/crew, real seasons/episodes, and recommendations
     * directly from the official MovieBox Android Mobile BFF:
     * - `GET /wefeed-mobile-bff/subject-api/get?subjectId=...`
     * - `GET /wefeed-mobile-bff/subject-api/season-info?subjectId=...`
     * - `POST /wefeed-mobile-bff/subject-api/detail-rec`
     */
    suspend fun fetchDetail(fallback: MovieBoxSubject): Result<MovieBoxDetail> = withContext(Dispatchers.IO) {
        val sid = fallback.subjectId.trim()
        if (sid.isBlank()) return@withContext Result.failure(Exception("Missing subjectId"))

        val detailRoot = executeAuthedJson("GET", "/wefeed-mobile-bff/subject-api/get?subjectId=$sid")
            ?: return@withContext Result.failure(Exception("Mobile subject-api/get failed for $sid"))
        val d = detailRoot.optJSONObject("data")
            ?: return@withContext Result.failure(Exception("Empty Mobile detail data"))

        val title = d.optString("title").trim().ifBlank { fallback.title }
        val detailPath = extractDetailPath(d.optString("detailUrl")).ifBlank { fallback.detailPath }
        val posterUrl = d.optJSONObject("cover")?.optString("url").orEmpty().ifBlank { fallback.posterUrl }
        val trailerObj = d.optJSONObject("trailer")
        val trailerVideo = trailerObj?.optJSONObject("VideoAddress") ?: trailerObj?.optJSONObject("videoAddress")
        val trailerUrl = trailerVideo?.optString("url").orEmpty()
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: fallback.trailerUrl
        val trailerCover = trailerObj?.optJSONObject("cover")?.optString("url").orEmpty()
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: fallback.trailerCoverUrl
        val backdropUrl = d.optJSONObject("stills")?.optString("url").orEmpty()
            .ifBlank { trailerCover }
            .ifBlank { fallback.backdropUrl }
            .ifBlank { posterUrl }
        val genres = d.optString("genre")
            .split(",", "/", "|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { fallback.genres }
        val rating = normalizeRating(
            d.optString("imdbRatingValue").ifBlank { d.optString("imdbRate") }
        ).ifBlank { fallback.rating }
        val description = d.optString("description").trim().ifBlank { fallback.description }
        val rawType = d.optInt("subjectType", fallback.subjectType)
        val durationSec = d.optInt("durationSeconds", 0).takeIf { it > 0 }
            ?: d.optInt("duration", fallback.durationSeconds)
        val releaseDate = d.optString("releaseDate").trim().ifBlank { fallback.releaseDate }
        val country = d.optString("countryName").trim().ifBlank { fallback.country }
        val subtitlesText = d.optString("subtitles").trim().ifBlank { fallback.subtitlesText }

        val seasons = mutableListOf<MovieBoxSeason>()
        val inlineEpisodeMeta = LinkedHashMap<String, MovieBoxEpisodeMeta>()
        val seasonRoot = executeAuthedJson("GET", "/wefeed-mobile-bff/subject-api/season-info?subjectId=$sid")
        val seasonsArr = seasonRoot?.optJSONObject("data")?.optJSONArray("seasons")
        if (seasonsArr != null) {
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                val se = sObj.optInt("se", i + 1)
                val maxEp = sObj.optInt("maxEp", 1).coerceAtLeast(1)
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
                val inlineEps = sObj.optJSONArray("episodes") ?: sObj.optJSONArray("episodeList")
                if (inlineEps != null && se > 0) {
                    val tempMap = LinkedHashMap<Int, MovieBoxEpisodeMeta>()
                    parseEpisodeMetaArray(inlineEps, se, tempMap)
                    tempMap.forEach { (epNum, meta) -> inlineEpisodeMeta["${se}_$epNum"] = meta }
                }
                if (se > 0) {
                    seasons.add(MovieBoxSeason(se, maxEp, resList.distinct().sortedDescending(), allEpList))
                }
            }
        }

        val dubs = mutableListOf<MovieBoxDubVariant>()
        val dubsArr = d.optJSONArray("dubs")
        if (dubsArr != null) {
            for (i in 0 until dubsArr.length()) {
                val obj = dubsArr.optJSONObject(i) ?: continue
                val dId = obj.optString("subjectId").trim()
                val dPath = extractDetailPath(obj.optString("detailUrl")).ifBlank { obj.optString("detailPath").trim() }
                val dLang = obj.optString("lanName")
                    .ifBlank { obj.optString("lanCode") }
                    .ifBlank { "Original" }
                    .trim()
                if (dId.isNotBlank()) {
                    dubs.add(MovieBoxDubVariant(subjectId = dId, detailPath = dPath, language = dLang))
                }
            }
        }

        val cast = mutableListOf<MovieBoxCastMember>()
        val crew = mutableListOf<MovieBoxCastMember>()
        val staffArr = d.optJSONArray("staffList")
        if (staffArr != null) {
            val seenCast = HashSet<String>()
            val seenCrew = HashSet<String>()
            for (i in 0 until staffArr.length().coerceAtMost(45)) {
                val cObj = staffArr.optJSONObject(i) ?: continue
                val name = cObj.optString("name").trim()
                if (name.isBlank()) continue
                val character = cObj.optString("character").trim()
                val avatar = cObj.optString("avatarUrl").trim()
                val staffId = cObj.optString("staffId").trim()
                val staffType = cObj.optInt("staffType", 1)
                val isDirector = staffType == 2 || character.equals("Director", ignoreCase = true)
                val isWriter = staffType == 3 || character.equals("Writer", ignoreCase = true)
                if (isDirector || isWriter) {
                    val key = "${name.lowercase()}_${if (isDirector) "d" else "w"}"
                    if (seenCrew.add(key)) {
                        crew.add(
                            MovieBoxCastMember(
                                name = name,
                                character = character.ifBlank { if (isDirector) "Director" else "Writer" },
                                avatarUrl = avatar,
                                staffType = if (isDirector) 2 else 3,
                                staffId = staffId
                            )
                        )
                    }
                } else {
                    val key = name.lowercase()
                    if (seenCast.add(key)) {
                        cast.add(
                            MovieBoxCastMember(
                                name = name,
                                character = character,
                                avatarUrl = avatar,
                                staffType = 1,
                                staffId = staffId
                            )
                        )
                    }
                }
            }
        }

        val rawRecs = mutableListOf<MovieBoxSubject>()
        val recPayload = JSONObject().apply {
            put("subjectId", sid)
            put("page", 1)
            put("perPage", 20)
        }.toString()
        val recRoot = executeAuthedJson("POST", "/wefeed-mobile-bff/subject-api/detail-rec", recPayload)
        recRoot?.optJSONObject("data")?.optJSONArray("items")?.let { arr ->
            rawRecs.addAll(parseSubjects(arr))
        }

        val finalType = if (seasons.isNotEmpty() && rawType == 1) 2 else rawType
        val enrichedSubject = fallback.copy(
            subjectId = sid,
            detailPath = detailPath,
            title = title,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            releaseDate = releaseDate,
            rating = rating,
            genres = genres,
            subjectType = finalType,
            description = description,
            country = country,
            hasResource = d.optBoolean("hasResource", true),
            durationSeconds = durationSec,
            subtitlesText = subtitlesText,
            trailerUrl = trailerUrl,
            trailerCoverUrl = trailerCover
        )

        val cleanedRecs = MovieBoxCatalogBridge.filterDetailRecommendations(
            currentSubject = enrichedSubject,
            dubs = dubs,
            recommendations = rawRecs
        ).take(15)

        Result.success(
            MovieBoxDetail(
                subject = enrichedSubject,
                seasons = seasons.sortedBy { it.seasonNumber },
                dubs = MovieBoxCatalogBridge.sortDubsForIndia(dubs, sid),
                cast = cast.take(18),
                crew = crew.take(8),
                recommendations = cleanedRecs,
                episodeMeta = inlineEpisodeMeta
            )
        )
    }

    private val episodeMetaCache = java.util.concurrent.ConcurrentHashMap<String, Map<Int, MovieBoxEpisodeMeta>>()

    private fun isGenericEpisodeLabel(rawTitle: String, epNum: Int): Boolean {
        val cleaned = rawTitle.trim()
        if (cleaned.isBlank()) return true
        val lower = cleaned.lowercase()
        if (lower == "episode $epNum" || lower == "ep $epNum" || lower == "ep$epNum" || lower == "e$epNum") return true
        if (Regex("^s\\d+\\s*e(?:p)?\\s*\\d+$", RegexOption.IGNORE_CASE).matches(cleaned)) return true
        if (Regex("^(?:episode|ep|e)\\s*[:\\-#.]?\\s*\\d+$", RegexOption.IGNORE_CASE).matches(cleaned)) return true
        return cleaned.all { it.isDigit() }
    }

    private fun extractEpisodeImageUrl(obj: JSONObject): String {
        val coverUrl = obj.optJSONObject("cover")?.optString("url").orEmpty().trim()
        if (coverUrl.startsWith("http")) return coverUrl
        val stillUrl = obj.optJSONObject("still")?.optString("url").orEmpty().trim()
        if (stillUrl.startsWith("http")) return stillUrl
        val thumbObjUrl = obj.optJSONObject("thumbnail")?.optString("url").orEmpty().trim()
        if (thumbObjUrl.startsWith("http")) return thumbObjUrl
        val imageObjUrl = obj.optJSONObject("image")?.optString("url").orEmpty().trim()
        if (imageObjUrl.startsWith("http")) return imageObjUrl
        listOf("cover", "coverUrl", "thumbnail", "thumbnailUrl", "stillUrl", "imageUrl", "image_url").forEach { key ->
            val v = obj.optString(key).trim()
            if (v.startsWith("http")) return v
        }
        return ""
    }

    private fun parseEpisodeMetaArray(
        arr: JSONArray,
        seasonNumber: Int,
        out: MutableMap<Int, MovieBoxEpisodeMeta>
    ) {
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val epNum = listOf("ep", "episode", "episodeNumber", "episode_number", "videoNum", "num")
                .firstNotNullOfOrNull { key ->
                    val v = e.optInt(key, -1)
                    if (v > 0) v else null
                } ?: continue
            val rawTitle = listOf("epTitle", "episodeTitle", "episode_title", "title", "name")
                .map { e.optString(it).trim() }
                .firstOrNull { !isGenericEpisodeLabel(it, epNum) }
                .orEmpty()
            val thumb = extractEpisodeImageUrl(e)
            val overview = listOf("description", "overview", "plot", "summary")
                .map { e.optString(it).trim() }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()

            if (rawTitle.isNotBlank() || thumb.isNotBlank() || overview.isNotBlank()) {
                val prev = out[epNum]
                out[epNum] = MovieBoxEpisodeMeta(
                    seasonNumber = seasonNumber,
                    episodeNumber = epNum,
                    title = rawTitle.ifBlank { prev?.title.orEmpty() },
                    thumbnailUrl = thumb.ifBlank { prev?.thumbnailUrl.orEmpty() },
                    overview = overview.ifBlank { prev?.overview.orEmpty() }
                )
            }
        }
    }

    /**
     * Fetches real MovieBox episode titles, thumbnails, and synopses for a season (cached in-memory).
     * Gracefully returns emptyMap() if the upstream subject has no rich per-episode metadata.
     */
    suspend fun fetchEpisodeMetadata(
        subjectId: String,
        seasonNumber: Int,
        maxPages: Int = 3
    ): Map<Int, MovieBoxEpisodeMeta> = withContext(Dispatchers.IO) {
        val sid = subjectId.trim()
        if (sid.isBlank() || seasonNumber <= 0) return@withContext emptyMap()
        val cacheKey = "$sid:$seasonNumber"
        episodeMetaCache[cacheKey]?.let { return@withContext it }

        val collected = LinkedHashMap<Int, MovieBoxEpisodeMeta>()
        val perPage = 50
        for (page in 1..maxPages.coerceIn(1, 6)) {
            val path = if (page == 1) {
                "/wefeed-mobile-bff/subject-api/episode-list?subjectId=$sid&se=$seasonNumber&page=$page&perPage=$perPage"
            } else {
                "/wefeed-mobile-bff/subject-api/episode-more?subjectId=$sid&se=$seasonNumber&page=$page&perPage=$perPage"
            }
            var root = executeAuthedJson("GET", path)
            if (root == null && page > 1) {
                root = executeAuthedJson(
                    "GET",
                    "/wefeed-mobile-bff/subject-api/episode-list?subjectId=$sid&se=$seasonNumber&page=$page&perPage=$perPage"
                )
            }
            val dataObj = root?.optJSONObject("data") ?: break
            val listArr = dataObj.optJSONArray("episodes")
                ?: dataObj.optJSONArray("items")
                ?: dataObj.optJSONArray("list")
                ?: dataObj.optJSONArray("episodeList")
                ?: JSONArray()
            if (listArr.length() == 0) break

            val sizeBefore = collected.size
            parseEpisodeMetaArray(listArr, seasonNumber, collected)
            val pager = dataObj.optJSONObject("pager")
            val hasMore = pager?.optBoolean("hasMore", false) ?: (listArr.length() >= perPage)
            if (!hasMore || (page > 1 && collected.size == sizeBefore)) break
        }

        if (collected.isNotEmpty()) {
            episodeMetaCache[cacheKey] = collected
        } else {
            // Cache empty lookup for this session to avoid repeating 404/empty calls
            episodeMetaCache[cacheKey] = emptyMap()
        }
        collected
    }

    /**
     * Fetches full-length adaptive DASH/MP4 streams + signed cookies + sidecar subtitles
     * directly from the official MovieBox Android Mobile BFF:
     * - `GET /wefeed-mobile-bff/subject-api/play-info/v2?subjectId=...&se=...&ep=...`
     * - `GET /wefeed-mobile-bff/subject-api/get-stream-captions?subjectId=...&streamId=...`
     *
     * Automatically rejects MovieBox's 23s / 824 KB `macdn.aoneroom.com/other/` anti-leech decoy clip.
     */
    suspend fun fetchPlayInfoV2(
        subjectId: String,
        season: Int,
        episode: Int
    ): Result<MovieBoxStreamBundle> = withContext(Dispatchers.IO) {
        val sid = subjectId.trim()
        if (sid.isBlank()) return@withContext Result.failure(Exception("Missing subjectId"))

        val root = executeAuthedJson(
            "GET",
            "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$sid&se=$season&ep=$episode"
        ) ?: return@withContext Result.failure(Exception("Mobile play-info/v2 failed"))

        val dataObj = root.optJSONObject("data")
            ?: return@withContext Result.failure(Exception("Empty play-info/v2 data"))
        val limited = dataObj.optBoolean("limited", false)
        val freeNum = dataObj.optInt("freeNum", 0)
        val freeSeconds = dataObj.optInt("freeTime", dataObj.optInt("freeSeconds", 0))
        val hasResource = dataObj.optBoolean("hasResource", true)
        val streamsArr = dataObj.optJSONArray("streams") ?: JSONArray()

        val streams = mutableListOf<MovieBoxStream>()
        var firstStreamId = ""
        for (i in 0 until streamsArr.length()) {
            val s = streamsArr.optJSONObject(i) ?: continue
            val url = s.optString("url").trim()
            val signCookie = s.optString("signCookie")
                .replace("\r", "")
                .replace("\n", "")
                .trim()
            val sizeBytes = s.optString("size").toLongOrNull() ?: s.optLong("size", 0L)
            val durationSec = parseDurationSeconds(s)

            val rawRes = s.optString("resolutions")
            val resInt = rawRes.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .maxOrNull()
                ?: dataObj.optString("displayResolutions")
                    .split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .maxOrNull()
                ?: 720
            val qualityLabel = if (resInt >= 2160) "4K (2160p)" else "${resInt}p"
            val streamId = s.optString("id").trim()
            val headers = buildMap {
                put("Referer", "https://netfilm.world/")
                put("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36")
                if (signCookie.isNotBlank()) put("Cookie", signCookie)
            }

            val isDecoy = !url.startsWith("http") || isDecoyStream(url, sizeBytes, durationSec)
            val isShortMovieClip = season == 0 && episode == 0 && durationSec in 31..1200
            val rescuedDashUrl = resolveDashManifestFromCookie(signCookie)
            if ((isDecoy || isShortMovieClip) && rescuedDashUrl != null && !rescuedDashUrl.equals(url, ignoreCase = true)) {
                if (firstStreamId.isBlank() && streamId.isNotBlank()) firstStreamId = streamId
                streams.add(
                    MovieBoxStream(
                        id = "mobdash:$i:${streamId.ifBlank { qualityLabel }}",
                        url = rescuedDashUrl,
                        quality = qualityLabel,
                        resolutionInt = resInt,
                        format = "DASH",
                        sizeBytes = 0L,
                        durationSeconds = if (isShortMovieClip) 0 else durationSec,
                        codec = s.optString("codecName").trim(),
                        sourceTag = "Direct HD",
                        headers = headers
                    )
                )
            }

            // Guard against MovieBox's 23s / 824,720-byte decoy update-prompt clip
            if (isDecoy) continue

            val rawFormat = s.optString("format").uppercase()
            val format = when {
                rawFormat.contains("DASH") || url.contains(".mpd", ignoreCase = true) -> "DASH"
                rawFormat.contains("HLS") || url.contains(".m3u8", ignoreCase = true) -> "HLS"
                rawFormat.isNotBlank() -> rawFormat
                else -> "MP4"
            }
            if (firstStreamId.isBlank() && streamId.isNotBlank()) firstStreamId = streamId

            streams.add(
                MovieBoxStream(
                    id = "mobv2:$i:${streamId.ifBlank { qualityLabel }}",
                    url = url,
                    quality = qualityLabel,
                    resolutionInt = resInt,
                    format = format,
                    sizeBytes = sizeBytes,
                    durationSeconds = durationSec,
                    codec = s.optString("codecName").trim(),
                    sourceTag = "Direct HD",
                    headers = headers
                )
            )
        }

        if (streams.isEmpty()) {
            return@withContext Result.failure(Exception("No valid play-info/v2 streams"))
        }

        val subtitles = mutableListOf<MovieBoxSubtitle>()
        if (firstStreamId.isNotBlank()) {
            val capRoot = executeAuthedJson(
                "GET",
                "/wefeed-mobile-bff/subject-api/get-stream-captions?subjectId=$sid&streamId=$firstStreamId"
            )
            val extArr = capRoot?.optJSONObject("data")?.optJSONArray("extCaptions")
            if (extArr != null) {
                for (i in 0 until extArr.length()) {
                    val c = extArr.optJSONObject(i) ?: continue
                    val subUrl = c.optString("url").trim()
                    if (!subUrl.startsWith("http")) continue
                    val lang = c.optString("lanName").ifBlank { c.optString("lan") }.ifBlank { "Subtitle" }.trim()
                    val code = c.optString("lan").ifBlank { "en" }.trim()
                    val fmt = when {
                        subUrl.contains(".vtt", ignoreCase = true) -> "vtt"
                        subUrl.contains(".ass", ignoreCase = true) -> "ass"
                        else -> "srt"
                    }
                    subtitles.add(
                        MovieBoxSubtitle(
                            id = c.optString("id").ifBlank { "mobsub_$i" },
                            language = lang,
                            languageCode = code,
                            url = subUrl,
                            format = fmt
                        )
                    )
                }
            }
        }

        val isLimitedFlag = limited || freeSeconds > 0 || !hasResource
        val durSummary = streams.joinToString(",") { "${it.resolutionInt}p:${it.durationSeconds}s" }
        Log.d(TAG, "play-info/v2 S${season}E${episode} count=${streams.size} limited=$limited freeNum=$freeNum freeSec=$freeSeconds hasRes=$hasResource [$durSummary]")

        Result.success(
            MovieBoxStreamBundle(
                streams = sortStreamsByCompleteness(streams),
                subtitles = subtitles.distinctBy { it.url },
                rawDebugInfo = "mobile_play_info_v2: ${streams.size} streams, ${subtitles.size} captions (S${season}E${episode}, limited=$limited, freeNum=$freeNum, freeSec=$freeSeconds, durs=$durSummary)",
                isLimited = isLimitedFlag
            )
        )
    }

    /**
     * Secondary Mobile BFF mirror lookup (`/wefeed-mobile-bff/subject-api/resource/v2`) used
     * when `play-info/v2` returns empty, limited, or suspiciously short movie streams.
     */
    suspend fun fetchResourceV2(
        subjectId: String,
        season: Int,
        episode: Int
    ): Result<MovieBoxStreamBundle> = withContext(Dispatchers.IO) {
        val sid = subjectId.trim()
        if (sid.isBlank()) return@withContext Result.failure(Exception("Missing subjectId"))

        val root = executeAuthedJson(
            "GET",
            "/wefeed-mobile-bff/subject-api/resource/v2?subjectId=$sid&se=$season&epFrom=$episode&epTo=$episode&page=1&perPage=20&pagerMode=2"
        ) ?: return@withContext Result.failure(Exception("Mobile resource/v2 failed"))

        val dataObj = root.optJSONObject("data") ?: root
        val arrays = listOfNotNull(
            dataObj.optJSONArray("streams"),
            dataObj.optJSONArray("downloads"),
            dataObj.optJSONArray("list"),
            dataObj.optJSONArray("items"),
            dataObj.optJSONArray("resources")
        )

        val streams = mutableListOf<MovieBoxStream>()
        for (arr in arrays) {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val url = s.optString("url")
                    .ifBlank { s.optString("playUrl") }
                    .ifBlank { s.optString("downloadUrl") }
                    .trim()
                if (!url.startsWith("http")) continue
                val sizeBytes = s.optString("size").toLongOrNull() ?: s.optLong("size", 0L)
                val durationSec = parseDurationSeconds(s)
                if (isDecoyStream(url, sizeBytes, durationSec)) continue

                val rawRes = s.optString("resolutions")
                    .ifBlank { s.optString("resolution") }
                    .ifBlank { s.optString("quality") }
                val resInt = rawRes.split(",")
                    .mapNotNull { it.trim().filter(Char::isDigit).toIntOrNull() }
                    .maxOrNull()
                    ?: s.optInt("resolution", 0).takeIf { it > 0 }
                    ?: when {
                        url.contains("2160") || url.contains("4k", ignoreCase = true) -> 2160
                        url.contains("1080") -> 1080
                        url.contains("720") -> 720
                        url.contains("480") -> 480
                        url.contains("360") -> 360
                        else -> 720
                    }
                val qualityLabel = if (resInt >= 2160) "4K (2160p)" else "${resInt}p"
                val rawFormat = s.optString("format").uppercase()
                val format = when {
                    rawFormat.contains("DASH") || url.contains(".mpd", ignoreCase = true) -> "DASH"
                    rawFormat.contains("HLS") || url.contains(".m3u8", ignoreCase = true) -> "HLS"
                    rawFormat.isNotBlank() -> rawFormat
                    else -> "MP4"
                }
                val signCookie = s.optString("signCookie")
                    .replace("\r", "")
                    .replace("\n", "")
                    .trim()
                val headers = buildMap {
                    put("Referer", "https://netfilm.world/")
                    put("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36")
                    if (signCookie.isNotBlank()) put("Cookie", signCookie)
                }
                val streamId = s.optString("id").trim()
                streams.add(
                    MovieBoxStream(
                        id = "mobres:$i:${streamId.ifBlank { qualityLabel }}",
                        url = url,
                        quality = qualityLabel,
                        resolutionInt = resInt,
                        format = format,
                        sizeBytes = sizeBytes,
                        durationSeconds = durationSec,
                        codec = s.optString("codecName").ifBlank { s.optString("codec") }.trim(),
                        sourceTag = "Mirror HD",
                        headers = headers
                    )
                )
            }
        }

        if (streams.isEmpty()) {
            return@withContext Result.failure(Exception("No valid resource/v2 streams"))
        }

        val durSummary = streams.joinToString(",") { "${it.resolutionInt}p:${it.durationSeconds}s" }
        Log.d(TAG, "resource/v2 S${season}E${episode} count=${streams.size} [$durSummary]")

        Result.success(
            MovieBoxStreamBundle(
                streams = sortStreamsByCompleteness(streams),
                rawDebugInfo = "mobile_resource_v2: ${streams.size} streams (S${season}E${episode}, durs=$durSummary)"
            )
        )
    }

    internal fun parseDurationSeconds(obj: JSONObject): Int {
        val keys = listOf("duration", "durationSeconds", "length", "seconds")
        for (k in keys) {
            if (obj.isNull(k)) continue
            val intVal = obj.optInt(k, 0)
            if (intVal > 0) return intVal
            val strVal = obj.optString(k, "").trim().toDoubleOrNull()?.toInt() ?: 0
            if (strVal > 0) return strVal
        }
        return 0
    }

    internal fun isSuspiciouslyShortMovieStream(
        isSeries: Boolean,
        streamDurationSec: Int,
        expectedDurationSec: Int,
        streamSizeBytes: Long
    ): Boolean {
        if (isSeries) return false
        if (expectedDurationSec >= 2400) {
            val minExpected = (expectedDurationSec * 0.50).toInt().coerceAtLeast(1500)
            if (streamDurationSec in 1 until minExpected) return true
            if (streamDurationSec == 0 && streamSizeBytes in 1L..200_000_000L) return true
            return false
        }
        // Even if metadata reports a short/missing runtime (e.g. 15:02 CAM preview),
        // flag 31s..20m movie streams so failover lanes hunt for a full-length copy.
        if (streamDurationSec in 31..1200) return true
        return streamDurationSec == 0 && streamSizeBytes in 1L..120_000_000L
    }

    internal fun sortStreamsByCompleteness(
        streams: List<MovieBoxStream>,
        preferDashOverShortMovie: Boolean = false
    ): List<MovieBoxStream> {
        if (streams.size <= 1) return streams
        val maxKnownDur = streams.maxOfOrNull { it.durationSeconds } ?: 0
        val minFullDur = if (maxKnownDur >= 1800) (maxKnownDur * 0.70).toInt() else 0
        val onlyShortKnown = preferDashOverShortMovie && maxKnownDur in 31..1200
        return streams.sortedWith(
            compareBy<MovieBoxStream> { stream ->
                when {
                    minFullDur > 0 -> when {
                        stream.durationSeconds >= minFullDur -> 0
                        stream.durationSeconds == 0 && stream.sizeBytes >= 250_000_000L -> 1
                        stream.durationSeconds == 0 -> 2
                        else -> 3
                    }
                    onlyShortKnown -> when {
                        stream.isDash && stream.durationSeconds == 0 -> 0
                        stream.durationSeconds == 0 && stream.sizeBytes >= 250_000_000L -> 1
                        else -> 2
                    }
                    else -> 0
                }
            }
                .thenByDescending { it.resolutionInt }
                .thenByDescending { it.sizeBytes }
                .thenBy {
                    when (it.format) {
                        "MP4" -> 0
                        "HLS" -> 1
                        else -> 2
                    }
                }
        )
    }

    internal fun isDecoyStream(url: String, sizeBytes: Long, durationSeconds: Int): Boolean {
        val lower = url.lowercase()
        if (lower.contains("macdn.aoneroom.com/other/")) return true
        if (lower.contains("b164fbfb4347792950bdfbfb563d39d9")) return true
        return sizeBytes == 824720L || (sizeBytes in 700_000L..950_000L && durationSeconds in 15..30)
    }

    internal fun resolveDashManifestFromCookie(signCookie: String): String? {
        if (signCookie.isBlank()) return null
        val parts = signCookie.split(";")
        for (rawPart in parts) {
            val part = rawPart.trim()
            val prefixIdx = part.indexOf("urlprefix=", ignoreCase = true)
            if (prefixIdx >= 0) {
                val encoded = part.substring(prefixIdx + "urlprefix=".length)
                    .substringBefore("&")
                    .substringBefore(";")
                    .trim()
                val decoded = decodeSafeBase64(encoded)?.trim()?.trimEnd('*')
                val mpdUrl = normalizeDashManifestUrl(decoded)
                if (mpdUrl != null) return mpdUrl
            }
            if (part.startsWith("CloudFront-Policy=", ignoreCase = true)) {
                val encoded = part.substringAfter("=").trim()
                val decodedJson = decodeSafeBase64(encoded)
                if (!decodedJson.isNullOrBlank() && decodedJson.contains("Resource")) {
                    val resource = runCatching {
                        JSONObject(decodedJson)
                            .optJSONArray("Statement")
                            ?.optJSONObject(0)
                            ?.optString("Resource")
                            ?.trim()
                            ?.trimEnd('*')
                    }.getOrNull()
                    val mpdUrl = normalizeDashManifestUrl(resource)
                    if (mpdUrl != null) return mpdUrl
                }
            }
        }
        return null
    }

    private fun decodeSafeBase64(raw: String): String? {
        if (raw.isBlank()) return null
        val normalized = raw
            .replace('-', '+')
            .replace('_', '/')
            .replace('~', '=')
            .replace(" ", "")
        val padLen = (4 - (normalized.length % 4)) % 4
        val padded = normalized + "=".repeat(padLen)
        return runCatching {
            String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun normalizeDashManifestUrl(raw: String?): String? {
        val candidate = raw?.trim().orEmpty()
        if (!candidate.startsWith("https://", ignoreCase = true)) return null
        val clean = candidate.substringBefore("*").trim()
        return when {
            clean.contains(".mpd", ignoreCase = true) -> clean
            clean.contains("/dash/", ignoreCase = true) -> {
                val dir = if (clean.endsWith("/")) clean else "$clean/"
                "${dir}index.mpd"
            }
            else -> null
        }
    }

    private fun parseTabOperating(tabId: Int, dataObj: JSONObject): MobileTabOperatingData {
        val itemsArr = dataObj.optJSONArray("items")
            ?: dataObj.optJSONArray("operatingList")
            ?: JSONArray()

        val banners = mutableListOf<MovieBoxSubject>()
        val rankings = mutableListOf<MobileMultiTabRanking>()
        val shelves = mutableListOf<MovieBoxShelf>()
        val customStars = mutableListOf<MovieBoxCastMember>()
        val filterChips = mutableListOf<MobileCategoryFilterChip>()
        val collectionShelves = mutableListOf<MobileFranchiseShelf>()
        var isAfricaFallback = false

        for (i in 0 until itemsArr.length()) {
            val section = itemsArr.optJSONObject(i) ?: continue
            val type = section.optString("type", "").trim()
            val rawTitle = section.optString("title", "").trim()
            val lowerTitle = rawTitle.lowercase()

            // Only mark Africa fallback when the primary Banner itself is Banner_Africa (non-India IP on tabId=0)
            if (type.equals("BANNER", ignoreCase = true) &&
                (lowerTitle.contains("africa") || lowerTitle.contains("nollywood"))
            ) {
                isAfricaFallback = true
            }

            // Parse official FILTER category chips ("Categories": Crime, Romance, Action, etc.)
            if (type.equals("FILTER", ignoreCase = true)) {
                val filtersArr = section.optJSONArray("filters")
                    ?: section.optJSONObject("filterData")?.optJSONArray("items")
                    ?: section.optJSONObject("filter")?.optJSONArray("items")
                    ?: section.optJSONArray("items")
                if (filtersArr != null) {
                    for (f in 0 until filtersArr.length()) {
                        val fObj = filtersArr.optJSONObject(f) ?: continue
                        val fTitle = cleanShelfTitle(
                            fObj.optString("title", "")
                                .ifBlank { fObj.optString("name", "") }
                                .ifBlank { fObj.optString("content", "") }
                        )
                        if (fTitle.isBlank()) continue
                        val fImg = fObj.optJSONObject("image")?.optString("url").orEmpty()
                        val fUrl = fObj.optString("url", "")
                            .ifBlank { fObj.optString("deepLink", "") }
                        if (filterChips.none { it.title.equals(fTitle, ignoreCase = true) }) {
                            filterChips.add(MobileCategoryFilterChip(title = fTitle, imageUrl = fImg, filterUrl = fUrl))
                        }
                    }
                }
                continue
            }

            // Skip ads, sports, education, music, games, adult, regional Africa/French noise
            if (type.equals("SPORT_LIVE", ignoreCase = true) ||
                type.equals("SINGLE_IMAGE", ignoreCase = true) ||
                type.equals("MUSIC_CHARTS", ignoreCase = true) ||
                type.equals("SPORT_POST_LIST", ignoreCase = true) ||
                lowerTitle.contains("get free premium") ||
                lowerTitle.contains("new user exclusive") ||
                lowerTitle.contains("football") ||
                lowerTitle.contains("cricket") ||
                lowerTitle.contains("wwe") ||
                lowerTitle.contains("join us") ||
                lowerTitle.contains("update now") ||
                lowerTitle.contains("18+") ||
                lowerTitle.contains("porn") ||
                lowerTitle.contains("hentai") ||
                lowerTitle.contains("adult") ||
                lowerTitle.contains("vivamax") ||
                lowerTitle.contains("ullu") ||
                lowerTitle.contains("nollywood") ||
                lowerTitle.contains("yoruba") ||
                lowerTitle.contains("black shows") ||
                lowerTitle.contains("black teen") ||
                lowerTitle.contains("african") ||
                lowerTitle.contains("french kids") ||
                lowerTitle.contains("nursery") ||
                lowerTitle.contains("early learning") ||
                lowerTitle.contains("preschool") ||
                lowerTitle.contains("maths") ||
                lowerTitle.contains("neet") ||
                lowerTitle.contains("phonics") ||
                lowerTitle.contains("games")
            ) {
                continue
            }

            when {
                type.equals("BANNER", ignoreCase = true) -> {
                    val bannerObj = section.optJSONObject("banner")
                    val bannerArr = bannerObj?.optJSONArray("banners")
                        ?: bannerObj?.optJSONArray("items")
                        ?: section.optJSONArray("subjects")
                    if (bannerArr != null) {
                        for (b in 0 until bannerArr.length()) {
                            val bObj = bannerArr.optJSONObject(b) ?: continue
                            parseBannerEntry(bObj)?.let { banners.add(it) }
                        }
                    }
                }

                type.equals("RANKING_LIST_MULTI_TAB", ignoreCase = true) -> {
                    val rankItems = section.optJSONObject("rankingListData")?.optJSONArray("items")
                        ?: section.optJSONArray("rankings")
                    if (rankItems != null) {
                        val tabsMap = linkedMapOf<String, List<MovieBoxSubject>>()
                        for (r in 0 until rankItems.length()) {
                            val tabObj = rankItems.optJSONObject(r) ?: continue
                            val subTabTitle = cleanShelfTitle(tabObj.optString("title", ""))
                            val lowerSub = subTabTitle.lowercase()
                            if (subTabTitle.isBlank() ||
                                lowerSub.contains("nollywood") ||
                                lowerSub.contains("yoruba") ||
                                lowerSub.contains("black drama") ||
                                lowerSub.contains("sa drama")
                            ) continue
                            val subsArr = tabObj.optJSONArray("subjects") ?: continue
                            val parsedSubs = parseSubjects(subsArr)
                            if (parsedSubs.size >= 3) {
                                tabsMap[subTabTitle] = parsedSubs
                            }
                        }
                        if (tabsMap.isNotEmpty()) {
                            rankings.add(
                                MobileMultiTabRanking(
                                    title = cleanShelfTitle(rawTitle).ifBlank { "Rankings" },
                                    tabs = tabsMap
                                )
                            )
                        }
                    }
                }

                type.equals("CUSTOM", ignoreCase = true) -> {
                    val customArr = section.optJSONObject("customData")?.optJSONArray("items") ?: continue
                    if (lowerTitle.contains("star") || lowerTitle.contains("actor") || lowerTitle.contains("cast")) {
                        val starRole = when {
                            lowerTitle.contains("hollywood") -> "Hollywood Star"
                            lowerTitle.contains("k-star") || lowerTitle.contains("korea") -> "K-Star"
                            else -> "Indian Star"
                        }
                        for (c in 0 until customArr.length()) {
                            val item = customArr.optJSONObject(c) ?: continue
                            val name = item.optString("content")
                                .ifBlank { item.optString("title") }
                                .ifBlank { item.optString("name") }
                                .trim()
                            val avatar = item.optJSONObject("image")?.optString("url").orEmpty()
                            val deepLink = item.optString("deepLink", "")
                            val staffId = item.optString("subjectId")
                                .ifBlank { Regex("[?&]id=(\\d+)").find(deepLink)?.groupValues?.getOrNull(1).orEmpty() }
                                .trim()
                            if (name.isNotBlank() && avatar.startsWith("http")) {
                                customStars.add(
                                    MovieBoxCastMember(
                                        name = name,
                                        character = starRole,
                                        avatarUrl = avatar,
                                        staffId = staffId
                                    )
                                )
                            }
                        }
                    } else {
                        // Playable CUSTOM subjects (Classic Series, Classic Anime, Popular Movie and TV Series)
                        // AND Franchise/Collection CUSTOM shelves (Movie Series, Fan Favorites, Global Hits, Seasonal Anime)
                        val customSubs = mutableListOf<MovieBoxSubject>()
                        val franchiseCards = mutableListOf<MobileFranchiseCollection>()
                        var portraitCount = 0
                        for (c in 0 until customArr.length()) {
                            val item = customArr.optJSONObject(c) ?: continue
                            val parsedSubject = parseCustomSubjectEntry(item)
                            if (parsedSubject != null) {
                                customSubs.add(parsedSubject)
                            } else {
                                val deepLink = item.optString("deepLink", "")
                                val catId = Regex("[?&]categoryType=(\\d+)").find(deepLink)?.groupValues?.getOrNull(1).orEmpty()
                                val imgObj = item.optJSONObject("image")
                                val imgUrl = imgObj?.optString("url").orEmpty().trim()
                                val imgW = imgObj?.optInt("width", 0) ?: 0
                                val imgH = imgObj?.optInt("height", 0) ?: 0
                                val isPortrait = imgH > imgW || (imgW == 0 && imgH == 0)
                                val label = item.optString("content")
                                    .ifBlank { item.optString("title") }
                                    .trim()
                                if (catId.isNotBlank() && imgUrl.startsWith("http")) {
                                    if (isPortrait) portraitCount++
                                    franchiseCards.add(
                                        MobileFranchiseCollection(
                                            id = catId,
                                            title = label,
                                            imageUrl = imgUrl,
                                            isPortrait = isPortrait
                                        )
                                    )
                                }
                            }
                        }
                        val cleanTitle = cleanShelfTitle(rawTitle)
                        if (customSubs.size >= 3 && cleanTitle.isNotBlank()) {
                            shelves.add(
                                MovieBoxShelf(
                                    id = section.optString("opId", "mob_custom_${tabId}_$i"),
                                    title = cleanTitle,
                                    type = type,
                                    items = customSubs.distinctBy { it.subjectId }
                                )
                            )
                        } else if (franchiseCards.size >= 2 && cleanTitle.isNotBlank()) {
                            collectionShelves.add(
                                MobileFranchiseShelf(
                                    title = cleanTitle,
                                    isPortraitPopOut = portraitCount * 2 >= franchiseCards.size,
                                    items = franchiseCards.distinctBy { it.id }
                                )
                            )
                        }
                    }
                }

                else -> {
                    // SUBJECTS_MOVIE / PLAY_LIST / APPOINTMENT_LIST / standard shelves
                    val rawSubs = section.optJSONArray("subjects")
                        ?: section.optJSONArray("items")
                        ?: section.optJSONObject("playList")?.optJSONArray("items")
                        ?: section.optJSONObject("subjectList")?.optJSONArray("items")
                        ?: continue
                    val parsedSubs = parseSubjects(rawSubs)
                    val cleanTitle = cleanShelfTitle(rawTitle)
                    if (parsedSubs.size >= 3 && cleanTitle.isNotBlank()) {
                        shelves.add(
                            MovieBoxShelf(
                                id = section.optString("opId", "mob_${tabId}_$i"),
                                title = cleanTitle,
                                type = type.ifBlank { "SUBJECTS_MOVIE" },
                                items = parsedSubs.distinctBy { it.subjectId }
                            )
                        )
                    }
                }
            }
        }

        return MobileTabOperatingData(
            tabId = tabId,
            banners = banners.distinctBy { it.subjectId },
            rankings = rankings,
            shelves = shelves,
            customStars = customStars.distinctBy { it.name.lowercase() },
            isAfricaFallback = isAfricaFallback,
            filterChips = filterChips,
            collectionShelves = collectionShelves
        )
    }

    private fun parseBannerEntry(bObj: JSONObject): MovieBoxSubject? {
        val nested = bObj.optJSONObject("subject")
        val deepLink = bObj.optString("deepLink", "")
        val idFromDeepLink = Regex("[?&]id=(\\d+)").find(deepLink)?.groupValues?.getOrNull(1).orEmpty()
        val typeFromDeepLink = Regex("[?&]subject_type=(\\d+)").find(deepLink)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val subjectId = nested?.optString("subjectId").orEmpty()
            .ifBlank { bObj.optString("subjectId") }
            .ifBlank { idFromDeepLink }
            .trim()
        if (subjectId.isBlank() || subjectId == "0") return null

        val bannerImg = bObj.optJSONObject("image")?.optString("url").orEmpty()
        val posterImg = nested?.optJSONObject("cover")?.optString("url").orEmpty().ifBlank { bannerImg }
        if (posterImg.isBlank() && bannerImg.isBlank()) return null

        val title = nested?.optString("title").orEmpty()
            .ifBlank { bObj.optString("content") }
            .ifBlank { bObj.optString("title") }
            .trim()
        if (title.isBlank()) return null

        val detailUrl = nested?.optString("detailUrl").orEmpty()
        val detailPath = extractDetailPath(detailUrl)
        val rawGenre = nested?.optString("genre").orEmpty()
        val genres = rawGenre.split(",", "/", "|").map { it.trim() }.filter { it.isNotBlank() }
        val subjectType = nested?.optInt("subjectType", 0)?.takeIf { it > 0 }
            ?: typeFromDeepLink
            ?: if (genres.any { it.equals("Anime", ignoreCase = true) }) 2 else 1

        return MovieBoxSubject(
            subjectId = subjectId,
            detailPath = detailPath,
            title = title,
            posterUrl = posterImg,
            backdropUrl = bannerImg.ifBlank { posterImg },
            releaseDate = nested?.optString("releaseDate").orEmpty(),
            rating = normalizeRating(nested?.optString("imdbRatingValue").orEmpty().ifBlank { nested?.optString("imdbRate").orEmpty() }),
            genres = genres,
            subjectType = subjectType,
            description = nested?.optString("description").orEmpty(),
            country = nested?.optString("countryName").orEmpty(),
            hasResource = bObj.optBoolean("hasResource", true)
        )
    }

    private fun parseCustomSubjectEntry(item: JSONObject): MovieBoxSubject? {
        val nested = item.optJSONObject("subject")
        val deepLink = item.optString("deepLink", "")
        val idFromDeepLink = Regex("[?&]id=(\\d+)").find(deepLink)?.groupValues?.getOrNull(1).orEmpty()
        val typeFromDeepLink = Regex("[?&]subject_type=(\\d+)").find(deepLink)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val subjectId = nested?.optString("subjectId").orEmpty()
            .ifBlank { item.optString("subjectId") }
            .ifBlank { idFromDeepLink }
            .trim()
        if (subjectId.isBlank() || subjectId == "0") return null

        val customImgObj = item.optJSONObject("image")
        val customImgUrl = customImgObj?.optString("url").orEmpty().trim()
        val customW = customImgObj?.optInt("width", 0) ?: 0
        val customH = customImgObj?.optInt("height", 0) ?: 0
        val isPortraitCustomArt = customImgUrl.startsWith("http") &&
            (customH == 0 || customW == 0 || customH >= customW)

        val posterImg = nested?.optJSONObject("cover")?.optString("url").orEmpty()
            .ifBlank { customImgUrl }
        if (posterImg.isBlank()) return null

        val title = nested?.optString("title").orEmpty()
            .ifBlank { item.optString("content") }
            .ifBlank { item.optString("title") }
            .trim()
        if (title.isBlank()) return null

        val detailPath = extractDetailPath(nested?.optString("detailUrl").orEmpty())
        val genres = nested?.optString("genre").orEmpty()
            .split(",", "/", "|").map { it.trim() }.filter { it.isNotBlank() }
        val subjectType = nested?.optInt("subjectType", 0)?.takeIf { it > 0 }
            ?: typeFromDeepLink
            ?: 2

        return MovieBoxSubject(
            subjectId = subjectId,
            detailPath = detailPath,
            title = title,
            posterUrl = posterImg,
            backdropUrl = posterImg,
            releaseDate = nested?.optString("releaseDate").orEmpty(),
            rating = normalizeRating(nested?.optString("imdbRatingValue").orEmpty().ifBlank { nested?.optString("imdbRate").orEmpty() }),
            genres = genres,
            subjectType = subjectType,
            description = nested?.optString("description").orEmpty(),
            country = nested?.optString("countryName").orEmpty(),
            hasResource = true,
            customArtworkUrl = if (isPortraitCustomArt) customImgUrl else ""
        )
    }

    private fun parseSubjects(arr: JSONArray): List<MovieBoxSubject> {
        val list = mutableListOf<MovieBoxSubject>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val subjectId = obj.optString("subjectId").ifBlank { obj.optString("id") }.trim()
            val title = obj.optString("title").trim()
            if (subjectId.isBlank() || title.isBlank()) continue
            val subjectType = obj.optInt("subjectType", 1)
            // Skip music videos (6) and gameplay/adult entries
            if (subjectType == 6) continue
            val poster = obj.optJSONObject("cover")?.optString("url").orEmpty()
                .ifBlank { obj.optString("poster") }
            if (poster.isBlank()) continue
            val backdrop = obj.optJSONObject("stills")?.optString("url").orEmpty().ifBlank { poster }
            val detailPath = obj.optString("detailPath").ifBlank { extractDetailPath(obj.optString("detailUrl")) }
            val genres = obj.optString("genre").split(",", "/", "|").map { it.trim() }.filter { it.isNotBlank() }
            val releaseDate = obj.optString("appointmentDate")
                .ifBlank { obj.optString("releaseDate") }
                .trim()
            val rating = normalizeRating(
                obj.optString("imdbRatingValue").ifBlank { obj.optString("imdbRate") }
            )
            list.add(
                MovieBoxSubject(
                    subjectId = subjectId,
                    detailPath = detailPath,
                    title = title,
                    posterUrl = poster,
                    backdropUrl = backdrop,
                    releaseDate = releaseDate,
                    rating = rating,
                    genres = genres,
                    subjectType = subjectType,
                    description = obj.optString("description"),
                    country = obj.optString("countryName"),
                    hasResource = obj.optBoolean("hasResource", true),
                    durationSeconds = obj.optInt("seconds", obj.optInt("duration", 0))
                )
            )
        }
        return list
    }

    private fun extractDetailPath(detailUrl: String): String {
        val clean = detailUrl.trim()
        if (clean.isBlank()) return ""
        return when {
            clean.contains("/detail/") -> clean.substringAfter("/detail/").substringBefore("?").trim('/')
            !clean.startsWith("http") -> clean.trim('/')
            else -> ""
        }
    }

    private fun cleanShelfTitle(raw: String): String {
        return raw
            .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\u2600-\\u27BF]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeRating(raw: String): String {
        val v = raw.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: return ""
        return String.format(java.util.Locale.US, "%.1f", v)
    }

    private fun buildSignedGetRequest(url: String, host: String, bearerToken: String? = null): Request {
        return buildSignedRequest("GET", url, host, "", bearerToken)
    }

    private fun buildSignedPostRequest(url: String, host: String, jsonBody: String, bearerToken: String? = null): Request {
        return buildSignedRequest("POST", url, host, jsonBody, bearerToken)
    }

    private fun buildSignedRequest(method: String, url: String, host: String, jsonBody: String, bearerToken: String? = null): Request {
        val ts = System.currentTimeMillis()
        val tsStr = ts.toString()
        val randPart = (ts % 997).toInt().coerceAtLeast(10)
        val stamp = "${ts / 1000}${String.format("%03d", ts % 1000)}000$randPart"
        val indiaPkg = currentIndiaPackage()
        val buildTag = "$stamp.${md5Hex("${currentCertSha256()}oneroom$stamp")}"
        val clientToken = "$tsStr,${md5Hex(tsStr.reversed())}"
        val signature = computeTrSignature(method, url, jsonBody, tsStr)

        val clientInfo = JSONObject().apply {
            put("package_name", indiaPkg)
            put("version_name", VERSION_NAME)
            put("version_code", VERSION_CODE)
            put("os", "android")
            put("os_version", "13")
            put("install_ch", "ps")
            put("device_id", deviceId)
            put("install_store", "ps")
            put("gaid", gaid)
            put("brand", "Redmi")
            put("model", "23078RKD5C")
            put("system_language", "en")
            put("net", "NETWORK_WIFI")
            put("region", "IN")
            put("timezone", "Asia/Kolkata")
            put("sp_code", "40401")
            put("X-Play-Mode", "2")
            put("X-Client-Build", buildTag)
        }.toString()

        val builder = Request.Builder().url(url)
        if (method.equals("POST", ignoreCase = true)) {
            val body = jsonBody.toRequestBody("application/json;charset=UTF-8".toMediaType())
            builder.post(body)
        } else {
            builder.get()
        }

        return builder
            .addHeader(
                "User-Agent",
                "$indiaPkg/$VERSION_CODE (Linux; U; Android 13; en_IN; 23078RKD5C; Build/TQ2A.230405.003; Cronet/135.0.7012.3)"
            )
            .addHeader("Accept", "application/json")
            .addHeader("Content-Type", "application/json;charset=UTF-8")
            .addHeader("X-M-Version", VERSION_NAME)
            .addHeader("Referer", "$host/")
            .addHeader("X-Sign-Version", "2.0")
            .addHeader("X-Client-Token", clientToken)
            .addHeader("X-Client-Build", buildTag)
            .addHeader("X-Client-Info", clientInfo)
            .addHeader("X-Client-Status", "0")
            .addHeader("X-Play-Mode", "2")
            .addHeader("appid", currentGatewayAppId())
            .addHeader("region", "IN")
            .addHeader("lang", "en")
            .addHeader("os", "android")
            .addHeader("X-Timestamp", tsStr)
            .addHeader("x-tr-signature", "$tsStr|2|$signature")
            .apply {
                if (!bearerToken.isNullOrBlank()) {
                    addHeader("Authorization", "Bearer $bearerToken")
                }
            }
            .build()
    }

    private fun computeTrSignature(method: String, url: String, body: String, tsStr: String): String {
        val uri = Uri.parse(url)
        val path = uri.path ?: "/"
        val query = uri.encodedQuery.orEmpty()
        val resource = if (query.isNotBlank()) {
            val pairs = query.split("&")
                .filter { it.isNotBlank() }
                .map { part ->
                    val idx = part.indexOf('=')
                    if (idx >= 0) {
                        URLDecoder.decode(part.substring(0, idx), "UTF-8") to
                            URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                    } else {
                        URLDecoder.decode(part, "UTF-8") to ""
                    }
                }
                .sortedBy { it.first }
            "$path?${pairs.joinToString("&") { "${it.first}=${it.second}" }}"
        } else {
            path
        }

        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val bodyMd5 = if (bodyBytes.isNotEmpty()) md5Hex(bodyBytes) else ""
        val contentLength = if (bodyBytes.isNotEmpty()) bodyBytes.size.toString() else ""
        val canonical = listOf(
            method.uppercase(),
            "application/json",
            "application/json;charset=UTF-8",
            contentLength,
            tsStr,
            bodyMd5,
            resource
        ).joinToString("\n")

        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(currentSecretKeyBytes(), "HmacMD5"))
        val digest = mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    private fun md5Hex(input: String): String = md5Hex(input.toByteArray(Charsets.UTF_8))

    private fun md5Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("MD5").digest(bytes)
        return md.joinToString("") { "%02x".format(it) }
    }
}
