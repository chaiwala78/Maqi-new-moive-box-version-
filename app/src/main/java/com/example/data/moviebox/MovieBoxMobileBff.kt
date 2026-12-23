package com.example.data.moviebox

import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.Dispatchers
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
                if (filtersArr != null) {
                    for (f in 0 until filtersArr.length()) {
                        val fObj = filtersArr.optJSONObject(f) ?: continue
                        val fTitle = cleanShelfTitle(fObj.optString("title", "").ifBlank { fObj.optString("name", "") })
                        if (fTitle.isBlank()) continue
                        val fImg = fObj.optJSONObject("image")?.optString("url").orEmpty()
                        val fUrl = fObj.optString("url", "")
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

    private fun buildSignedGetRequest(url: String, host: String): Request {
        return buildSignedRequest("GET", url, host, "")
    }

    private fun buildSignedPostRequest(url: String, host: String, jsonBody: String): Request {
        return buildSignedRequest("POST", url, host, jsonBody)
    }

    private fun buildSignedRequest(method: String, url: String, host: String, jsonBody: String): Request {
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
