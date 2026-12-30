package com.example.data.castle

import android.util.Base64
import android.util.Log
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Isolated Castle API client using MaQi's existing OkHttp + ResilientDns stack.
 * Supports multi-mirror failover, plain-JSON and AES-128-CBC transport decoding,
 * catalog/search/detail/episode/recommendation lookup, and stream resolution.
 *
 * Strictly respects server-side access restrictions (`permissionDenied` and `isPreview`):
 * never probes beyond preview playlists and never rewrites signed CDN URLs.
 */
object CastleClient {
    private const val TAG = "CastleClient"

    // Runtime XOR-masked constants (keeps Castle hosts, paths & key suffixes out of plain DEX strings)
    private fun d(arr: IntArray): String {
        val out = ByteArray(arr.size)
        for (i in arr.indices) {
            out[i] = ((arr[i] xor ((i * 19 + 0x5A) and 0xFF) xor 0xA7) and 0xFF).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    private val M_H0 = intArrayOf(149, 190, 83, 68, 114, 36, 68, 87, 52, 210, 214, 162, 241, 129, 173, 191, 88, 20, 116, 11, 28)
    private val M_H1 = intArrayOf(149, 190, 83, 68, 114, 36, 68, 87, 52, 210, 214, 162, 255, 154, 182, 179, 67, 20, 116, 11, 28)
    private val M_H2 = intArrayOf(149, 190, 83, 68, 114, 36, 68, 87, 52, 210, 214, 162, 255, 133, 185, 179, 85, 67, 57, 7, 30, 35)
    private val M_H3 = intArrayOf(149, 190, 83, 68, 114, 36, 68, 87, 52, 210, 214, 162, 250, 151, 176, 164, 65, 95, 122, 11, 7, 96, 50, 198)
    private val M_PKG = intArrayOf(158, 165, 74, 26, 100, 102, 31, 29, 39, 204, 222, 224, 183, 149, 162, 163, 89, 86, 114)
    private val M_P_KEY1 = intArrayOf(210, 188, 23, 26, 48, 49, 24, 1, 38, 214, 218, 225, 182, 145, 166, 164, 126, 95, 116, 17, 3, 39, 47, 209, 206, 247, 150, 211, 248)
    private val M_P_KEY6 = intArrayOf(210, 188, 23, 26, 48, 49, 24, 1, 38, 214, 218, 225, 182, 145, 166, 164, 126, 95, 116, 17, 3, 39, 47, 209, 206, 247, 150, 211, 255)
    private val M_P_HOME2 = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 141, 162, 168, 216, 242, 255, 78, 91, 99, 1, 22, 33, 41, 209, 170, 250, 128, 145, 172, 20)
    private val M_P_HOME = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 143, 162, 168, 217, 160, 177, 89, 95, 112, 11, 3, 55, 116, 192, 234, 255, 138)
    private val M_P_CAT = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 143, 162, 168, 217, 160, 177, 89, 95, 112, 11, 3, 55, 116, 207, 224, 230, 172, 157, 189, 67, 84, 111, 111, 19, 4, 59, 207, 202, 238, 246, 129)
    private val M_P_COND = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 142, 162, 168, 216, 243, 255, 64, 85, 97, 13, 20, 97, 60, 205, 241, 223, 128, 138, 160, 67, 113, 121, 78, 15, 38, 38, 194, 214, 200, 247, 155, 166, 182, 88, 80, 121, 13)
    private val M_P_SEARCH = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 142, 162, 168, 216, 243, 255, 64, 85, 97, 13, 20, 97, 40, 205, 228, 224, 140, 148, 139, 95, 120, 101, 100, 29, 40, 38, 197)
    private val M_P_REC = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 143, 162, 168, 217, 174, 191, 91, 83, 114, 75, 22, 43, 47, 250, 224, 241, 128, 145, 164, 67, 93, 100)
    private val M_P_MOVIE = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 142, 162, 160, 216, 250, 255, 64, 85, 97, 13, 20)
    private val M_P_VIDEO2 = intArrayOf(155, 163, 75, 89, 44, 127, 27, 17, 122, 212, 141, 162, 169, 216, 244, 255, 64, 85, 97, 13, 20, 97, 60, 205, 241, 196, 134, 152, 172, 73, 1)

    private val BASE_URLS: List<String> by lazy { listOf(d(M_H0), d(M_H1), d(M_H2), d(M_H3)) }

    private const val CHANNEL = "IndiaA"
    private const val CLIENT_TYPE = "1"
    private const val LANG = "en-US"
    private val PACKAGE_NAME: String by lazy { d(M_PKG) }
    private const val DEFAULT_UA = "okhttp/4.9.0"
    private const val CLIENT_SIGNATURE = "maqi_android"

    private val KEY_SUFFIX_MOBILE: ByteArray by lazy {
        com.example.data.security.MaQiNativeGuard.getCastleMobSuffix().toByteArray(Charsets.UTF_8)
    }
    private val KEY_SUFFIX_TV: ByteArray by lazy {
        com.example.data.security.MaQiNativeGuard.getCastleTvSuffix().toByteArray(Charsets.UTF_8)
    }

    val KNOWN_LANGUAGE_IDS = mapOf(
        "english" to "1003",
        "hindi" to "1018",
        "tamil" to "1033",
        "telugu" to "1037",
        "malayalam" to "1039",
        "kannada" to "1035",
        "marathi" to "1038",
        "punjabi" to "1063",
        "bengali" to "1041",
        "japanese" to "1004",
        "korean" to "1005",
        "chinese" to "1002"
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .apply { AppSecurityUtil.applyReleaseHttpHardening(this) }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile private var activeBaseUrl: String? = null
    @Volatile private var activeAesKey: ByteArray? = null
    @Volatile private var activeTvAesKey: ByteArray? = null

    private val detailCache = ConcurrentHashMap<String, CastleDetail>()

    fun clearCache() {
        detailCache.clear()
    }

    @Synchronized
    private fun ensureKeysInitialized(forceRefresh: Boolean = false): Boolean {
        if (!forceRefresh && activeBaseUrl != null && activeAesKey != null) return true
        if (forceRefresh) {
            activeBaseUrl = null
            activeAesKey = null
            activeTvAesKey = null
        }

        for (host in BASE_URLS) {
            try {
                val mobileUrl = "$host${d(M_P_KEY1)}?channel=$CHANNEL&clientType=$CLIENT_TYPE&lang=$LANG"
                val mobileReq = Request.Builder()
                    .url(mobileUrl)
                    .header("User-Agent", DEFAULT_UA)
                    .build()
                httpClient.newCall(mobileReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string() ?: return@use
                        val json = JSONObject(body)
                        if (json.optInt("code") == 200) {
                            val rawKey = Base64.decode(json.getString("data"), Base64.DEFAULT)
                            val full = ByteArray(rawKey.size + KEY_SUFFIX_MOBILE.size)
                            System.arraycopy(rawKey, 0, full, 0, rawKey.size)
                            System.arraycopy(KEY_SUFFIX_MOBILE, 0, full, rawKey.size, KEY_SUFFIX_MOBILE.size)
                            val derived = ByteArray(16)
                            System.arraycopy(full, 0, derived, 0, minOf(16, full.size))
                            activeBaseUrl = host
                            activeAesKey = derived
                        }
                    }
                }

                // Best-effort TV key for endpoints that respond with clientType=6 encryption
                try {
                    val tvUrl = "$host${d(M_P_KEY6)}?channel=$CHANNEL&clientType=6&lang=$LANG"
                    val tvReq = Request.Builder()
                        .url(tvUrl)
                        .header("User-Agent", DEFAULT_UA)
                        .build()
                    httpClient.newCall(tvReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string() ?: return@use
                            val json = JSONObject(body)
                            if (json.optInt("code") == 200) {
                                val rawKey = Base64.decode(json.getString("data"), Base64.DEFAULT)
                                val full = ByteArray(rawKey.size + KEY_SUFFIX_TV.size)
                                System.arraycopy(rawKey, 0, full, 0, rawKey.size)
                                System.arraycopy(KEY_SUFFIX_TV, 0, full, rawKey.size, KEY_SUFFIX_TV.size)
                                val derived = ByteArray(16)
                                System.arraycopy(full, 0, derived, 0, minOf(16, full.size))
                                activeTvAesKey = derived
                            }
                        }
                    }
                } catch (_: Throwable) {
                }

                if (activeBaseUrl != null && activeAesKey != null) {
                    Log.i(TAG, "Castle connected via $host")
                    return true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Castle host $host unavailable: ${e.message}")
            }
        }
        return false
    }

    private fun decodePayload(rawBody: String, useTvKey: Boolean = false): JSONObject? {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return try { JSONObject(trimmed) } catch (_: Exception) { null }
        }
        val primary = (if (useTvKey) activeTvAesKey else activeAesKey) ?: activeAesKey ?: activeTvAesKey ?: return null
        val fallback = if (primary === activeTvAesKey) activeAesKey else activeTvAesKey
        for (key in listOfNotNull(primary, fallback)) {
            try {
                val ct = Base64.decode(trimmed, Base64.DEFAULT)
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(key))
                val pt = cipher.doFinal(ct)
                return JSONObject(String(pt, Charsets.UTF_8))
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun executeGet(endpoint: String, params: Map<String, String>, retryOnKeyFail: Boolean = true): JSONObject? {
        if (!ensureKeysInitialized()) return null
        val base = activeBaseUrl ?: return null
        val urlBuilder = "$base/$endpoint".toHttpUrlOrNull()?.newBuilder() ?: return null
        val allParams = params + mapOf(
            "channel" to CHANNEL,
            "clientType" to CLIENT_TYPE,
            "lang" to LANG,
            "packageName" to PACKAGE_NAME
        )
        for ((k, v) in allParams) {
            urlBuilder.addEncodedQueryParameter(
                URLEncoder.encode(k, "UTF-8"),
                URLEncoder.encode(v, "UTF-8")
            )
        }
        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", DEFAULT_UA)
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: return null
                val decoded = decodePayload(body)
                if (decoded == null && retryOnKeyFail && ensureKeysInitialized(forceRefresh = true)) {
                    return executeGet(endpoint, params, retryOnKeyFail = false)
                }
                decoded
            }
        } catch (e: Exception) {
            Log.w(TAG, "GET $endpoint failed on $base: ${e.message}")
            if (retryOnKeyFail && switchToNextMirror(base)) {
                return executeGet(endpoint, params, retryOnKeyFail = false)
            }
            null
        }
    }

    @Synchronized
    private fun switchToNextMirror(failedHost: String): Boolean {
        val currentIdx = BASE_URLS.indexOf(failedHost)
        val candidates = if (currentIdx >= 0) {
            BASE_URLS.drop(currentIdx + 1) + BASE_URLS.take(currentIdx)
        } else {
            BASE_URLS
        }
        for (host in candidates) {
            try {
                val mobileUrl = "$host${d(M_P_KEY1)}?channel=$CHANNEL&clientType=$CLIENT_TYPE&lang=$LANG"
                val mobileReq = Request.Builder()
                    .url(mobileUrl)
                    .header("User-Agent", DEFAULT_UA)
                    .build()
                httpClient.newCall(mobileReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string() ?: return@use
                        val json = JSONObject(body)
                        if (json.optInt("code") == 200) {
                            val rawKey = Base64.decode(json.getString("data"), Base64.DEFAULT)
                            val full = ByteArray(rawKey.size + KEY_SUFFIX_MOBILE.size)
                            System.arraycopy(rawKey, 0, full, 0, rawKey.size)
                            System.arraycopy(KEY_SUFFIX_MOBILE, 0, full, rawKey.size, KEY_SUFFIX_MOBILE.size)
                            val derived = ByteArray(16)
                            System.arraycopy(full, 0, derived, 0, minOf(16, full.size))
                            activeBaseUrl = host
                            activeAesKey = derived
                            activeTvAesKey = null
                            // Refresh TV key for the new mirror as well (best-effort)
                            try {
                                val tvUrl = "$host${d(M_P_KEY6)}?channel=$CHANNEL&clientType=6&lang=$LANG"
                                val tvReq = Request.Builder()
                                    .url(tvUrl)
                                    .header("User-Agent", DEFAULT_UA)
                                    .build()
                                httpClient.newCall(tvReq).execute().use { tvResp ->
                                    if (tvResp.isSuccessful) {
                                        val tvBody = tvResp.body?.string() ?: return@use
                                        val tvJson = JSONObject(tvBody)
                                        if (tvJson.optInt("code") == 200) {
                                            val rawTvKey = Base64.decode(tvJson.getString("data"), Base64.DEFAULT)
                                            val fullTv = ByteArray(rawTvKey.size + KEY_SUFFIX_TV.size)
                                            System.arraycopy(rawTvKey, 0, fullTv, 0, rawTvKey.size)
                                            System.arraycopy(KEY_SUFFIX_TV, 0, fullTv, rawTvKey.size, KEY_SUFFIX_TV.size)
                                            val derivedTv = ByteArray(16)
                                            System.arraycopy(fullTv, 0, derivedTv, 0, minOf(16, fullTv.size))
                                            activeTvAesKey = derivedTv
                                        }
                                    }
                                }
                            } catch (_: Throwable) {
                            }
                            Log.i(TAG, "Castle failed over to mirror $host")
                            return true
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun executePost(endpoint: String, bodyJson: JSONObject, retryOnKeyFail: Boolean = true): JSONObject? {
        if (!ensureKeysInitialized()) return null
        val base = activeBaseUrl ?: return null
        val urlBuilder = "$base/$endpoint".toHttpUrlOrNull()?.newBuilder() ?: return null
        mapOf(
            "channel" to CHANNEL,
            "clientType" to CLIENT_TYPE,
            "lang" to LANG,
            "packageName" to PACKAGE_NAME
        ).forEach { (k, v) ->
            urlBuilder.addEncodedQueryParameter(
                URLEncoder.encode(k, "UTF-8"),
                URLEncoder.encode(v, "UTF-8")
            )
        }
        val reqBody = bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(urlBuilder.build())
            .post(reqBody)
            .header("User-Agent", DEFAULT_UA)
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: return null
                val decoded = decodePayload(body)
                if (decoded == null && retryOnKeyFail && ensureKeysInitialized(forceRefresh = true)) {
                    return executePost(endpoint, bodyJson, retryOnKeyFail = false)
                }
                decoded
            }
        } catch (e: Exception) {
            Log.w(TAG, "POST $endpoint failed on $base: ${e.message}")
            if (retryOnKeyFail && switchToNextMirror(base)) {
                return executePost(endpoint, bodyJson, retryOnKeyFail = false)
            }
            null
        }
    }

    suspend fun getHomeSections(page: Int = 1, locationId: String = "1001", size: Int = 30): List<CastleSection> =
        withContext(Dispatchers.IO) {
            val params = mapOf(
                "locationId" to locationId,
                "mode" to "1",
                "page" to page.toString(),
                "size" to size.toString()
            )
            val json = executeGet(d(M_P_HOME2), params)
                ?.takeIf { (it.optJSONObject("data")?.optJSONArray("rows")?.length() ?: 0) > 0 }
                ?: executeGet(d(M_P_HOME), params)
                ?: return@withContext emptyList()
            val rows = json.optJSONObject("data")?.optJSONArray("rows") ?: return@withContext emptyList()

            val sections = mutableListOf<CastleSection>()
            val bannerCandidates = mutableListOf<CastleSubject>()
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val rowId = row.optString("id").takeIf { it.isNotBlank() && it != "null" && it != "0" }.orEmpty()
                val rowType = row.optInt("type", 1)
                if (rowType == 6) continue // Celebrity/star profiles (redirectType=2), not playable titles
                val rowTitle = row.optString("name", "Trending").trim().ifBlank { "Trending" }
                val intro = row.optString("briefIntroduction", "").trim()

                // Type 14 = Castle Anime Updated Schedule (contentsMap keyed by day label: "Today", "26 Dec", ...)
                val contentsMapObj = row.optJSONObject("contentsMap")
                if (rowType == 14 && contentsMapObj != null) {
                    val dayMap = LinkedHashMap<String, List<CastleSubject>>()
                    val flatSchedule = mutableListOf<CastleSubject>()
                    val keys = contentsMapObj.keys()
                    while (keys.hasNext()) {
                        val dayLabel = keys.next().trim()
                        val arr = contentsMapObj.optJSONArray(dayLabel) ?: continue
                        val dayItems = buildList {
                            for (j in 0 until arr.length()) {
                                val item = arr.optJSONObject(j) ?: continue
                                mapContentItem(item)?.let(::add)
                            }
                        }
                        if (dayItems.isNotEmpty()) {
                            dayMap[dayLabel] = dayItems
                            flatSchedule.addAll(dayItems)
                        }
                    }
                    if (dayMap.isNotEmpty()) {
                        sections.add(
                            CastleSection(
                                title = rowTitle,
                                type = "ANIME_SCHEDULE",
                                items = flatSchedule.distinctBy { it.movieId },
                                rowId = rowId,
                                rowType = rowType,
                                briefIntroduction = intro,
                                scheduleMap = dayMap
                            )
                        )
                    }
                    continue
                }

                val contents = row.optJSONArray("contents") ?: JSONArray()
                val items = mutableListOf<CastleSubject>()
                for (j in 0 until contents.length()) {
                    val item = contents.optJSONObject(j) ?: continue
                    val mapped = mapContentItem(item) ?: continue
                    items.add(mapped)
                    if (rowType != 2 && bannerCandidates.size < 8 && mapped.posterUrl.isNotBlank()) {
                        bannerCandidates.add(mapped)
                    }
                }
                if (items.isNotEmpty()) {
                    sections.add(
                        CastleSection(
                            title = rowTitle,
                            type = if (rowType == 4) "CASTLE_SPOTLIGHT" else "CASTLE_SECTION",
                            items = items,
                            rowId = rowId,
                            rowType = rowType,
                            briefIntroduction = intro
                        )
                    )
                }
            }
            if (bannerCandidates.isNotEmpty()) {
                sections.add(0, CastleSection(title = "Banner", type = "BANNER", items = bannerCandidates))
            }
            sections
        }

    /**
     * Paginates any native Castle home/anime row returned by `v2.1.1/category/home2`.
     */
    suspend fun getCategoryContent(
        categoryId: String,
        page: Int = 1,
        size: Int = 30,
        orderType: Int = 1
    ): List<CastleSubject> = withContext(Dispatchers.IO) {
        val cleanId = categoryId.trim()
        if (cleanId.isBlank() || cleanId == "0") return@withContext emptyList()
        val params = mapOf(
            "categoryId" to cleanId,
            "orderType" to orderType.toString(),
            "mode" to "1",
            "page" to page.toString(),
            "size" to size.toString()
        )
        val json = executeGet(d(M_P_CAT), params)
            ?: return@withContext emptyList()
        val rows = json.optJSONObject("data")?.optJSONArray("rows")
            ?: return@withContext emptyList()
        buildList {
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                mapContentItem(item)?.let(::add)
            }
        }
    }

    val GENRE_IDS = mapOf(
        "action" to 1003,
        "drama" to 1004,
        "thriller" to 1005,
        "comedy" to 1006
    )

    // Real Castle OTT platform IDs (items[n].level=8) verified against AnyFilm's TmdbOttService.kt
    val OTT_PLATFORM_IDS = mapOf(
        "netflix" to 5,
        "disney+ hotstar" to 19,
        "jio hotstar" to 19,
        "hotstar" to 19,
        "prime video" to 22,
        "prime" to 22,
        "zee5" to 20,
        "zee 5" to 20,
        "mx player" to 9,
        "mxplayer" to 9,
        "crunchyroll" to 26
    )

    fun resolveOttPlatformId(name: String): Int? {
        val key = name.trim().lowercase(Locale.US)
        OTT_PLATFORM_IDS[key]?.let { return it }
        return when {
            key.contains("netflix") -> 5
            key.contains("hotstar") || key.contains("disney") -> 19
            key.contains("prime") -> 22
            key.contains("zee") -> 20
            key.contains("mx") -> 9
            key.contains("crunchyroll") -> 26
            else -> null
        }
    }

    /**
     * Unified Castle search-condition endpoint supporting type (level=1),
     * genre (level=4), and OTT platform (level=8) filters with pagination.
     * typeId: 1 = Series, 2 = Movies, 5 = Anime
     */
    suspend fun getByCondition(
        typeId: Int? = null,
        genreId: Int? = null,
        platformId: Int? = null,
        page: Int = 1,
        size: Int = 30
    ): List<CastleSubject> = withContext(Dispatchers.IO) {
        val params = mutableMapOf(
            "mode" to "0",
            "page" to page.toString(),
            "size" to size.toString()
        )
        var idx = 0
        if (platformId != null && platformId > 0) {
            params["items[$idx].level"] = "8"
            params["items[$idx].value"] = platformId.toString()
            idx++
        }
        if (typeId != null && typeId > 0) {
            params["items[$idx].level"] = "1"
            params["items[$idx].value"] = typeId.toString()
            idx++
        }
        if (genreId != null && genreId > 0) {
            params["items[$idx].level"] = "4"
            params["items[$idx].value"] = genreId.toString()
        }
        val json = executeGet(d(M_P_COND), params)
            ?: return@withContext emptyList()
        val rows = json.optJSONObject("data")?.optJSONArray("rows") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                mapContentItem(item)?.let(::add)
            }
        }
    }

    /**
     * typeId: 1 = Series, 2 = Movies, 5 = Anime
     */
    suspend fun getCategoryList(typeId: Int, page: Int = 1, size: Int = 30): List<CastleSubject> =
        getByCondition(typeId = typeId.takeIf { it > 0 }, page = page, size = size)

    suspend fun getOttContent(platformId: Int, page: Int = 1, size: Int = 30): List<CastleSubject> =
        getByCondition(platformId = platformId, page = page, size = size)

    /**
     * Full AnyFilm-style Castle section builder:
     * 0 = Home, 1 = Series, 2 = Movies, 5 = Anime
     */
    suspend fun getCategorySections(categoryId: Int, page: Int = 1): List<CastleSection> =
        withContext(Dispatchers.IO) {
            when (categoryId) {
                0 -> getHomeSections(page)
                2 -> { // Movies
                    val movieTitles = listOf(
                        "Watch Popular Movies",
                        "Bollywood Movie",
                        "Tollywood Movies",
                        "Hottest International Film",
                        "Marvel Universe",
                        "Fantasy and Adventure",
                        "Horror, Supernatural & Thriller",
                        "Popular Comedy",
                        "Crime, Investigation & Mystery",
                        "Most Romantic Movie&Series"
                    )
                    val homeSec = getHomeSections(1)
                    val filtered = homeSec.filter { sec ->
                        sec.type != "BANNER" && movieTitles.any { t -> sec.title.contains(t, ignoreCase = true) }
                    }
                    val allMovies = getCategoryList(2, page = page, size = 60)
                    val bannerCandidates = (filtered.firstOrNull()?.items ?: allMovies).take(8)
                    buildList {
                        if (bannerCandidates.isNotEmpty()) {
                            add(CastleSection(title = "Banner", type = "BANNER", items = bannerCandidates))
                        }
                        if (allMovies.isNotEmpty()) {
                            add(CastleSection(title = "Trending Movies", type = "CASTLE_SECTION", items = allMovies.take(24)))
                        }
                        addAll(filtered)
                    }
                }
                1 -> { // Series
                    val seriesTitles = listOf(
                        "Popular WebSeries",
                        "Hot Erotic Series",
                        "Reality Shows",
                        "Crazy Short Shows",
                        "Most Watching Trending Now"
                    )
                    val homeSec = getHomeSections(1)
                    val filtered = homeSec.filter { sec ->
                        sec.type != "BANNER" && seriesTitles.any { t -> sec.title.contains(t, ignoreCase = true) }
                    }
                    val allSeries = getCategoryList(1, page = page, size = 60)
                    val bannerCandidates = (filtered.firstOrNull()?.items ?: allSeries).take(8)
                    buildList {
                        if (bannerCandidates.isNotEmpty()) {
                            add(CastleSection(title = "Banner", type = "BANNER", items = bannerCandidates))
                        }
                        if (allSeries.isNotEmpty()) {
                            add(CastleSection(title = "Popular Web Series", type = "CASTLE_SECTION", items = allSeries.take(24)))
                        }
                        addAll(filtered)
                    }
                }
                5 -> { // Anime (official Castle Anime tab feed: locationId=1069 via v2.1.1/category/home2)
                    val animeFeedSections = getHomeSections(page = page, locationId = "1069", size = 30)
                    if (animeFeedSections.isNotEmpty()) {
                        return@withContext animeFeedSections
                    }
                    // Fallback to flat typeId=5 search condition if home2 is temporarily unreachable
                    val allAnime = getCategoryList(5, page = page, size = 80)
                    val bannerCandidates = allAnime.take(8)
                    buildList {
                        if (bannerCandidates.isNotEmpty()) {
                            add(CastleSection(title = "Banner", type = "BANNER", items = bannerCandidates))
                        }
                        if (allAnime.isNotEmpty()) {
                            add(CastleSection(title = "Trending Anime", type = "CASTLE_SECTION", items = allAnime.take(20)))
                        }
                        val topRated = allAnime.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }.take(20)
                        if (topRated.isNotEmpty()) {
                            add(CastleSection(title = "Top Rated Anime", type = "CASTLE_SECTION", items = topRated))
                        }
                        val actionAnime = allAnime.filter { a ->
                            a.genres.any { it.contains("action", ignoreCase = true) || it.contains("adventure", ignoreCase = true) }
                        }
                        if (actionAnime.size >= 3) {
                            add(CastleSection(title = "Action & Adventure Anime", type = "CASTLE_SECTION", items = actionAnime))
                        }
                        val comedyAnime = allAnime.filter { a ->
                            a.genres.any { it.contains("comedy", ignoreCase = true) }
                        }
                        if (comedyAnime.size >= 3) {
                            add(CastleSection(title = "Comedy & Slice of Life", type = "CASTLE_SECTION", items = comedyAnime))
                        }
                        val fantasyAnime = allAnime.filter { a ->
                            a.genres.any {
                                it.contains("fantasy", ignoreCase = true) ||
                                    it.contains("science fiction", ignoreCase = true) ||
                                    it.contains("sci-fi", ignoreCase = true)
                            }
                        }
                        if (fantasyAnime.size >= 3) {
                            add(CastleSection(title = "Fantasy & Sci-Fi Anime", type = "CASTLE_SECTION", items = fantasyAnime))
                        }
                        val romanceAnime = allAnime.filter { a ->
                            a.genres.any { it.contains("romance", ignoreCase = true) || it.contains("drama", ignoreCase = true) }
                        }
                        if (romanceAnime.size >= 3) {
                            add(CastleSection(title = "Romance & Drama Anime", type = "CASTLE_SECTION", items = romanceAnime))
                        }
                    }
                }
                else -> {
                    val items = getCategoryList(categoryId, page = page, size = 40)
                    buildList {
                        if (items.isNotEmpty()) {
                            add(CastleSection(title = "Banner", type = "BANNER", items = items.take(8)))
                            add(CastleSection(title = "Featured", type = "CASTLE_SECTION", items = items))
                        }
                    }
                }
            }
        }

    suspend fun search(query: String, page: Int = 1, size: Int = 30): Result<List<CastleSubject>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext Result.success(emptyList())
            val params = mapOf(
                "keyword" to clean,
                "mode" to "1",
                "page" to page.toString(),
                "size" to size.toString()
            )
            val json = executeGet(d(M_P_SEARCH), params)
                ?: return@withContext Result.failure(IllegalStateException("Castle search unavailable"))
            val rows = json.optJSONObject("data")?.optJSONArray("rows")
                ?: return@withContext Result.success(emptyList())
            val items = buildList {
                for (i in 0 until rows.length()) {
                    val item = rows.optJSONObject(i) ?: continue
                    mapContentItem(item)?.let(::add)
                }
            }
            Result.success(items)
        }

    suspend fun getRecommendations(movieId: String): List<CastleSubject> = withContext(Dispatchers.IO) {
        val cleanId = movieId.removePrefix("castle_").trim()
        if (cleanId.isBlank()) return@withContext emptyList()
        val json = executeGet(
            d(M_P_REC),
            mapOf("movieId" to cleanId, "mode" to "1", "rating" to "0")
        ) ?: return@withContext emptyList()
        val arr = json.optJSONArray("data") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val mapped = mapContentItem(item) ?: continue
                if (mapped.movieId != cleanId) add(mapped)
            }
        }
    }

    suspend fun getDetail(movieId: String): Result<CastleDetail> = withContext(Dispatchers.IO) {
        val cleanId = movieId.removePrefix("castle_").trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Blank Castle movieId"))
        detailCache[cleanId]?.let { return@withContext Result.success(it) }

        val json = executeGet(d(M_P_MOVIE), mapOf("movieId" to cleanId))
            ?: return@withContext Result.failure(IllegalStateException("Castle details unavailable"))
        val data = json.optJSONObject("data")
            ?: return@withContext Result.failure(IllegalStateException("Empty Castle details"))

        val idStr = data.optString("id", cleanId).ifBlank { cleanId }
        val title = data.optString("title", data.optString("name", "Unknown")).ifBlank { "Unknown" }
        val score = data.optDouble("score", 0.0)
        val scoreStr = if (score > 0.0) String.format(Locale.US, "%.1f", score) else ""
        val brief = data.optString("briefIntroduction", data.optString("introduction", ""))
        val movieType = data.optInt("movieType", 2)
        val isTv = movieType in listOf(1, 3, 4, 5)
        val coverV = data.optString("coverVerticalImage", data.optString("coverImage", ""))
        val coverH = data.optString("coverHorizontalImage", coverV).ifBlank { coverV }
        val yearStr = formatYear(data.optLong("publishTime", 0L))
        val seasonDesc = data.optString("seasonDescription", "")

        val genres = parseTags(data.optJSONArray("tags"))
        val cast = buildList {
            val actors = data.optJSONArray("actors")
            if (actors != null) {
                for (i in 0 until minOf(12, actors.length())) {
                    val act = actors.optJSONObject(i) ?: continue
                    val name = act.optString("name").trim()
                    if (name.isNotBlank()) {
                        add(CastleCastMember(name = name, role = "Actor", avatarUrl = act.optString("avatar", "")))
                    }
                }
            }
        }

        val currentEpisodes = parseEpisodes(data.optJSONArray("episodes"), idStr, 1, coverH)
        val seasonsArr = data.optJSONArray("seasons")
        val initialSeasons = buildList {
            if (seasonsArr != null && seasonsArr.length() > 0) {
                var matchedCurrent = false
                for (i in 0 until seasonsArr.length()) {
                    val sObj = seasonsArr.optJSONObject(i) ?: continue
                    val sNum = sObj.optInt("number", i + 1)
                    val sMovieId = sObj.optString("movieId", idStr).ifBlank { idStr }
                    val isCurrent = (!matchedCurrent && sMovieId == idStr) ||
                        (!matchedCurrent && i == 0 && currentEpisodes.isNotEmpty() &&
                            (0 until seasonsArr.length()).none { idx -> seasonsArr.optJSONObject(idx)?.optString("movieId") == idStr })
                    if (isCurrent && currentEpisodes.isNotEmpty()) {
                        matchedCurrent = true
                        add(CastleSeason(seasonNumber = sNum, movieId = sMovieId, episodes = currentEpisodes.map { it.copy(seasonNumber = sNum) }))
                    } else {
                        add(CastleSeason(seasonNumber = sNum, movieId = sMovieId, episodes = emptyList()))
                    }
                }
            } else if (currentEpisodes.isNotEmpty()) {
                add(CastleSeason(seasonNumber = 1, movieId = idStr, episodes = currentEpisodes))
            }
        }

        // Hydrate real episodes for seasons returned as empty stubs by Castle (e.g., movieId pointed at Season 3
        // while Season 1 & Season 2 have separate movieIds). Fetches up to 6 seasons in parallel.
        val seasons = if (initialSeasons.any { it.episodes.isEmpty() && it.movieId.isNotBlank() && it.movieId != idStr }) {
            coroutineScope {
                initialSeasons.mapIndexed { idx, season ->
                    if (season.episodes.isNotEmpty() || idx >= 6 || season.movieId.isBlank() || season.movieId == idStr) {
                        async { season }
                    } else {
                        async(Dispatchers.IO) {
                            try {
                                val sJson = executeGet(d(M_P_MOVIE), mapOf("movieId" to season.movieId))
                                val sData = sJson?.optJSONObject("data")
                                val sCoverH = sData?.optString("coverHorizontalImage", coverH).orEmpty().ifBlank { coverH }
                                val sEps = parseEpisodes(sData?.optJSONArray("episodes"), season.movieId, season.seasonNumber, sCoverH)
                                if (sEps.isNotEmpty()) season.copy(episodes = sEps) else season
                            } catch (_: Exception) {
                                season
                            }
                        }
                    }
                }.awaitAll()
            }
        } else {
            initialSeasons
        }

        val languages = mutableListOf<CastleLanguageTrack>()
        seasons.forEach { s ->
            s.episodes.firstOrNull()?.tracks?.forEach { track ->
                if (languages.none { it.languageId == track.languageId }) languages.add(track)
            }
        }
        val langsArr = data.optJSONArray("languages")
        if (langsArr != null) {
            for (i in 0 until langsArr.length()) {
                val lName = langsArr.optString(i).trim()
                if (lName.isNotBlank() && languages.none { it.name.equals(lName, ignoreCase = true) }) {
                    val lId = KNOWN_LANGUAGE_IDS[lName.lowercase(Locale.US)] ?: lName
                    languages.add(CastleLanguageTrack(languageId = lId, name = lName))
                }
            }
        }

        val detail = CastleDetail(
            subject = CastleSubject(
                movieId = idStr,
                title = title,
                posterUrl = coverV,
                backdropUrl = coverH,
                year = yearStr,
                rating = scoreStr,
                genres = genres,
                movieType = movieType,
                description = brief,
                isTvShow = isTv
            ),
            seasons = seasons,
            cast = cast,
            languages = languages,
            seasonDescription = seasonDesc
        )
        detailCache[idStr] = detail
        Result.success(detail)
    }

    suspend fun getEpisodes(movieId: String, seasonNumber: Int): List<CastleEpisode> = withContext(Dispatchers.IO) {
        val cleanId = movieId.removePrefix("castle_").trim()
        val detail = getDetail(cleanId).getOrNull() ?: return@withContext emptyList()
        val seasonMeta = detail.seasons.firstOrNull { it.seasonNumber == seasonNumber }
        if (seasonMeta != null && seasonMeta.episodes.isNotEmpty()) {
            return@withContext seasonMeta.episodes
        }
        val targetMovieId = seasonMeta?.movieId?.takeIf { it.isNotBlank() } ?: cleanId
        val json = executeGet(d(M_P_MOVIE), mapOf("movieId" to targetMovieId))
            ?: return@withContext emptyList()
        val data = json.optJSONObject("data") ?: return@withContext emptyList()
        val coverH = data.optString("coverHorizontalImage", detail.subject.backdropUrl)
        parseEpisodes(data.optJSONArray("episodes"), targetMovieId, seasonNumber, coverH)
    }

    /**
     * Resolves authorized playback URLs & subtitles from Castle.
     * Respects `permissionDenied` and `isPreview` flags strictly (no preview/paywall probing)
     * and never rewrites signed CDN URLs (`Signature=`, `KeyName=`, `Expires=`).
     */
    suspend fun getPlayInfo(
        movieId: String,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        languageIdOrName: String? = null
    ): CastleStreamBundle = withContext(Dispatchers.IO) {
        val cleanId = movieId.removePrefix("castle_").trim()
        val detailJson = executeGet(d(M_P_MOVIE), mapOf("movieId" to cleanId))
            ?: return@withContext CastleStreamBundle(errorMessage = "Castle server unreachable")
        val dataObj = detailJson.optJSONObject("data")
            ?: return@withContext CastleStreamBundle(errorMessage = "Castle title not found")

        var targetMovieId = cleanId
        val seasonsArr = dataObj.optJSONArray("seasons")
        if (seasonsArr != null && seasonsArr.length() > 0) {
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                if (sObj.optInt("number", i + 1) == seasonNumber) {
                    targetMovieId = sObj.optString("movieId", cleanId).ifBlank { cleanId }
                    break
                }
            }
        }

        val targetData = if (targetMovieId != cleanId) {
            executeGet(d(M_P_MOVIE), mapOf("movieId" to targetMovieId))?.optJSONObject("data") ?: dataObj
        } else dataObj

        val episodesArr = targetData.optJSONArray("episodes")
        var epId = targetMovieId
        var foundEp: JSONObject? = null
        if (episodesArr != null && episodesArr.length() > 0) {
            foundEp = (0 until episodesArr.length())
                .mapNotNull { idx -> episodesArr.optJSONObject(idx)?.let { idx to it } }
                .firstOrNull { (idx, obj) -> obj.optInt("number", idx + 1) == episodeNumber }
                ?.second
                ?: episodesArr.optJSONObject(0)
            epId = foundEp?.optString("id", targetMovieId)?.ifBlank { targetMovieId } ?: targetMovieId
        }

        var langId: String? = null
        if (!languageIdOrName.isNullOrBlank()) {
            if (languageIdOrName.all(Char::isDigit)) {
                langId = languageIdOrName
            } else {
                val tracks = foundEp?.optJSONArray("tracks")
                if (tracks != null) {
                    for (i in 0 until tracks.length()) {
                        val t = tracks.optJSONObject(i) ?: continue
                        if (t.optString("languageName").equals(languageIdOrName, ignoreCase = true) ||
                            t.optString("languageId") == languageIdOrName ||
                            t.optString("abbreviate").equals(languageIdOrName, ignoreCase = true)
                        ) {
                            langId = t.optString("languageId").takeIf { it.isNotBlank() }
                            break
                        }
                    }
                }
                if (langId == null) {
                    langId = KNOWN_LANGUAGE_IDS[languageIdOrName.lowercase(Locale.US)]
                }
            }
        }

        val streamHeaders = mapOf("User-Agent" to DEFAULT_UA)

        fun buildVideoBody(resolution: Int): JSONObject = JSONObject().apply {
            put("mode", "1")
            put("appMarket", "GuanWang")
            put("clientType", CLIENT_TYPE)
            put("androidVersion", android.os.Build.VERSION.RELEASE ?: "13")
            put("movieId", targetMovieId)
            put("episodeId", epId)
            put("resolution", resolution.toString())
            put("packageName", PACKAGE_NAME)
            put("apkSignKey", CLIENT_SIGNATURE)
            if (!langId.isNullOrBlank()) put("languageId", langId)
        }

        fun detectQuality(resHint: Int, videoUrl: String, fallbackRes: Int): Pair<Int, String> = when {
            videoUrl.contains("/2160/") || videoUrl.contains("/4k/", ignoreCase = true) || resHint == 4 -> 4 to "2160p"
            videoUrl.contains("/1080/") || videoUrl.contains("_1080", ignoreCase = true) || resHint == 3 -> 3 to "1080p"
            videoUrl.contains("/720/") || videoUrl.contains("_720", ignoreCase = true) || resHint == 2 -> 2 to "720p"
            videoUrl.contains("/480/") || videoUrl.contains("_480", ignoreCase = true) || resHint == 1 -> 1 to "480p"
            videoUrl.contains("/360/") || videoUrl.contains("_360", ignoreCase = true) || resHint == 0 && videoUrl.contains("360") -> 0 to "360p"
            fallbackRes == 4 -> 4 to "2160p"
            fallbackRes == 3 -> 3 to "1080p"
            fallbackRes == 1 -> 1 to "480p"
            fallbackRes == 0 -> 0 to "360p"
            else -> 2 to "720p"
        }

        fun parseAvailableFreeResolutions(videosArr: JSONArray?): List<Int> {
            if (videosArr == null || videosArr.length() == 0) return emptyList()
            return buildList {
                for (i in 0 until videosArr.length()) {
                    val v = videosArr.optJSONObject(i) ?: continue
                    val res = v.optInt("resolution", -1)
                    val isVip = v.optBoolean("premiumProPermission", false) || v.optBoolean("vip", false)
                    if (res in 0..4 && !isVip) add(res)
                }
            }.distinct()
        }

        fun formatVideosFlags(videosArr: JSONArray?): String {
            if (videosArr == null || videosArr.length() == 0) return "[]"
            return buildList {
                for (i in 0 until videosArr.length()) {
                    val v = videosArr.optJSONObject(i) ?: continue
                    val res = v.optInt("resolution", -1)
                    val vip = v.optBoolean("premiumProPermission", false) || v.optBoolean("vip", false)
                    add("r$res:vip=$vip")
                }
            }.joinToString(prefix = "[", postfix = "]")
        }

        fun isSignedStreamUrl(url: String): Boolean =
            url.contains("Signature=", ignoreCase = true) ||
                url.contains("KeyName=", ignoreCase = true) ||
                url.contains("Expires=", ignoreCase = true)

        val videoEndpoint = d(M_P_VIDEO2)

        // Read allowed (non-VIP) resolutions declared on episode metadata
        val epVideosArr = foundEp?.optJSONArray("videos")
        val epFreeRes = parseAvailableFreeResolutions(epVideosArr)
        val preferredOrder = buildList {
            if (epFreeRes.isNotEmpty()) {
                addAll(epFreeRes.sortedDescending())
            } else {
                add(2) // Default 720p request when episode metadata omits available resolutions
            }
        }
        // Prefer the highest resolution actually declared as available and non-VIP
        val initialRes = preferredOrder.first()
        Log.i(TAG, "getPlayInfo $targetMovieId/$epId epVideos=${formatVideosFlags(epVideosArr)} preferredFreeOrder=$preferredOrder initialRes=$initialRes")

        var primaryJson = executePost(videoEndpoint, buildVideoBody(initialRes))
        var primaryCode = primaryJson?.optInt("code", -1) ?: -1
        var primaryData = primaryJson?.optJSONObject("data")
        var primaryReqRes = initialRes
        run {
            val u = primaryData?.optString("videoUrl").orEmpty().trim()
            val retRes = if (primaryData != null && primaryData.has("resolution") && !primaryData.isNull("resolution")) {
                primaryData.optInt("resolution", -1).toString()
            } else "none"
            Log.i(
                TAG,
                "getVideo2[$videoEndpoint] $targetMovieId/$epId reqRes=$initialRes code=$primaryCode " +
                    "retRes=$retRes permDenied=${primaryData?.optBoolean("permissionDenied", false)} " +
                    "isPreview=${primaryData?.optBoolean("isPreview", false)} hasUrl=${u.isNotBlank()} " +
                    "signed=${if (u.isNotBlank()) isSignedStreamUrl(u) else false} " +
                    "videos=${formatVideosFlags(primaryData?.optJSONArray("videos"))}"
            )
        }

        // Fallback to another non-VIP resolution if initial request returned no playable URL (never bypass preview/permissionDenied)
        if ((primaryJson == null || primaryCode != 200 || primaryData?.optString("videoUrl").isNullOrBlank()) &&
            primaryData?.optBoolean("permissionDenied", false) != true &&
            primaryData?.optBoolean("isPreview", false) != true
        ) {
            for (altRes in preferredOrder) {
                if (altRes == initialRes) continue
                val altJson = executePost(videoEndpoint, buildVideoBody(altRes))
                val altCode = altJson?.optInt("code", -1) ?: -1
                val altData = altJson?.optJSONObject("data")
                val altUrl = altData?.optString("videoUrl").orEmpty().trim()
                val altRetRes = if (altData != null && altData.has("resolution") && !altData.isNull("resolution")) {
                    altData.optInt("resolution", -1).toString()
                } else "none"
                Log.i(
                    TAG,
                    "getVideo2-fallback[$videoEndpoint] $targetMovieId/$epId reqRes=$altRes code=$altCode " +
                        "retRes=$altRetRes permDenied=${altData?.optBoolean("permissionDenied", false)} " +
                        "isPreview=${altData?.optBoolean("isPreview", false)} hasUrl=${altUrl.isNotBlank()} " +
                        "signed=${if (altUrl.isNotBlank()) isSignedStreamUrl(altUrl) else false} " +
                        "videos=${formatVideosFlags(altData?.optJSONArray("videos"))}"
                )
                if (altJson != null && altCode == 200 && altUrl.isNotBlank()) {
                    primaryJson = altJson
                    primaryCode = altCode
                    primaryData = altData
                    primaryReqRes = altRes
                    break
                }
            }
        }

        val vidJson = primaryJson
            ?: return@withContext CastleStreamBundle(errorMessage = "Castle playback request failed")
        if (primaryCode != 200) {
            val serverMsg = vidJson.optString("msg", "").trim().ifBlank { "Castle error ($primaryCode)" }
            Log.w(TAG, "getVideo2 rejected for $targetMovieId/$epId: code=$primaryCode msg=$serverMsg")
            return@withContext CastleStreamBundle(errorMessage = serverMsg)
        }
        val streamData = primaryData
            ?: return@withContext CastleStreamBundle(errorMessage = "No playback data returned by Castle")

        val permissionDenied = streamData.optBoolean("permissionDenied", false)
        val videoUrl = streamData.optString("videoUrl", "").trim()
        val isPreview = streamData.optBoolean("isPreview", false) || videoUrl.contains("index_preview", ignoreCase = true)

        if (permissionDenied) {
            return@withContext CastleStreamBundle(
                permissionDenied = true,
                errorMessage = "Access restricted by Castle server"
            )
        }
        if (videoUrl.isBlank()) {
            return@withContext CastleStreamBundle(errorMessage = "Castle returned no playable stream")
        }
        val subtitles = buildList {
            val subsArr = streamData.optJSONArray("subtitles")
            if (subsArr != null) {
                for (i in 0 until subsArr.length()) {
                    val s = subsArr.optJSONObject(i) ?: continue
                    val subUrl = s.optString("url").trim()
                    if (subUrl.startsWith("http")) {
                        add(
                            CastleSubtitle(
                                language = s.optString("title", "English").ifBlank { "English" },
                                abbreviate = s.optString("abbreviate", ""),
                                url = subUrl
                            )
                        )
                    }
                }
            }
        }

        if (isPreview) {
            val (previewResId, previewQuality) = detectQuality(
                resHint = streamData.optInt("resolution", -1),
                videoUrl = videoUrl,
                fallbackRes = initialRes
            )
            return@withContext CastleStreamBundle(
                streams = listOf(
                    CastleStream(
                        quality = previewQuality,
                        url = videoUrl,
                        resolutionId = previewResId,
                        headers = streamHeaders
                    )
                ),
                subtitles = subtitles,
                isPreviewOnly = true,
                errorMessage = "Preview-only title on Castle (full stream restricted by Castle server)"
            )
        }

        val streams = mutableListOf<CastleStream>()
        val (primaryResId, primaryQuality) = detectQuality(
            resHint = streamData.optInt("resolution", -1),
            videoUrl = videoUrl,
            fallbackRes = primaryReqRes
        )
        streams.add(CastleStream(quality = primaryQuality, url = videoUrl, resolutionId = primaryResId, headers = streamHeaders))

        // Fetch ALL remaining authorized (non-VIP) resolutions declared by Castle.
        // Strictly respects server-side permissionDenied & isPreview flags (never probes VIP resolutions).
        val responseFreeRes = (parseAvailableFreeResolutions(streamData.optJSONArray("videos")) + epFreeRes)
            .distinct()
            .filter { it != primaryReqRes && it != primaryResId }
        if (responseFreeRes.isNotEmpty()) {
            val extraStreams = coroutineScope {
                responseFreeRes.map { res ->
                    async(Dispatchers.IO) {
                        try {
                            val rJson = executePost(videoEndpoint, buildVideoBody(res)) ?: return@async null
                            val rCode = rJson.optInt("code", -1)
                            val rData = rJson.optJSONObject("data")
                            val rPermDenied = rData?.optBoolean("permissionDenied", false) ?: false
                            val rUrl = rData?.optString("videoUrl").orEmpty().trim()
                            val rPreview = rData?.optBoolean("isPreview", false) == true ||
                                rUrl.contains("index_preview", ignoreCase = true)
                            val rRetRes = if (rData != null && rData.has("resolution") && !rData.isNull("resolution")) {
                                rData.optInt("resolution", -1).toString()
                            } else "none"
                            Log.i(
                                TAG,
                                "getVideo2-extra[$videoEndpoint] $targetMovieId/$epId reqRes=$res code=$rCode " +
                                    "retRes=$rRetRes permDenied=$rPermDenied isPreview=$rPreview " +
                                    "hasUrl=${rUrl.isNotBlank()} signed=${if (rUrl.isNotBlank()) isSignedStreamUrl(rUrl) else false}"
                            )
                            if (rCode != 200 || rData == null || rPermDenied || rUrl.isBlank() || rPreview) {
                                return@async null
                            }
                            val (detResId, detQuality) = detectQuality(
                                resHint = rData.optInt("resolution", -1),
                                videoUrl = rUrl,
                                fallbackRes = res
                            )
                            CastleStream(quality = detQuality, url = rUrl, resolutionId = detResId, headers = streamHeaders)
                        } catch (e: Exception) {
                            Log.w(TAG, "getVideo2-extra error $targetMovieId/$epId reqRes=$res: ${e.message}")
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            extraStreams.forEach { extra ->
                if (streams.none { it.quality == extra.quality || it.url == extra.url }) {
                    streams.add(extra)
                }
            }
        }

        // Only probe sibling unsigned paths when Castle didn't provide an explicit resolution list
        val isSignedUrl = isSignedStreamUrl(videoUrl)
        if (!isSignedUrl && responseFreeRes.isEmpty() && videoUrl.contains("/720/")) {
            val candidate1080 = videoUrl.replace("/720/", "/1080/")
            try {
                val headReq = Request.Builder().url(candidate1080).head().header("User-Agent", DEFAULT_UA).build()
                val ok = httpClient.newCall(headReq).execute().use { it.isSuccessful }
                if (ok && streams.none { it.quality == "1080p" }) {
                    streams.add(CastleStream(quality = "1080p", url = candidate1080, resolutionId = 3, headers = streamHeaders))
                }
            } catch (_: Exception) {
            }
            if (streams.none { it.quality == "480p" }) {
                streams.add(CastleStream(quality = "480p", url = videoUrl.replace("/720/", "/480/"), resolutionId = 1, headers = streamHeaders))
            }
        }

        val sortedStreams = streams
            .distinctBy { it.quality }
            .sortedByDescending { it.resolutionId }
        Log.i(TAG, "getPlayInfo resolved $targetMovieId/$epId qualities=${sortedStreams.map { "${it.quality}(r${it.resolutionId})" }}")

        CastleStreamBundle(streams = sortedStreams, subtitles = subtitles)
    }

    private fun parseEpisodes(
        arr: JSONArray?,
        targetMovieId: String,
        seasonNumber: Int,
        fallbackStill: String
    ): List<CastleEpisode> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val ep = arr.optJSONObject(i) ?: continue
                val epNum = ep.optInt("number", i + 1)
                val epId = ep.optString("id", epNum.toString()).ifBlank { epNum.toString() }
                val epTitle = ep.optString("title", "Episode $epNum").ifBlank { "Episode $epNum" }
                val still = ep.optString("coverImage", fallbackStill).ifBlank { fallbackStill }
                val tracksArr = ep.optJSONArray("tracks")
                val tracks = buildList {
                    if (tracksArr != null) {
                        for (tIdx in 0 until tracksArr.length()) {
                            val t = tracksArr.optJSONObject(tIdx) ?: continue
                            val lId = t.optString("languageId").trim()
                            val lName = t.optString("languageName").trim()
                            if (lId.isNotBlank() && lName.isNotBlank()) {
                                add(
                                    CastleLanguageTrack(
                                        languageId = lId,
                                        name = lName,
                                        abbreviate = t.optString("abbreviate", "")
                                    )
                                )
                            }
                        }
                    }
                }
                add(
                    CastleEpisode(
                        episodeId = epId,
                        targetMovieId = targetMovieId,
                        seasonNumber = seasonNumber,
                        episodeNumber = epNum,
                        title = epTitle,
                        stillUrl = still,
                        tracks = tracks
                    )
                )
            }
        }
    }

    private fun mapContentItem(item: JSONObject): CastleSubject? {
        if (item.has("redirectType") && item.optInt("redirectType", 1) != 1 &&
            item.optString("movieId").isBlank()
        ) {
            return null
        }
        val rawMovieId = item.optString("movieId").takeIf { it.isNotBlank() && it != "null" && it != "0" }
            ?: item.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: item.optString("redirectId").takeIf { it.isNotBlank() && it != "null" }
            ?: return null
        val title = item.optString("title", item.optString("name", "")).trim()
        if (title.isBlank()) return null
        val coverV = item.optString("coverVerticalImage").ifBlank { item.optString("coverImage", "") }
        val coverH = item.optString("coverHorizontalImage").ifBlank { coverV }
        val score = item.optDouble("score", 0.0)
        val scoreStr = if (score > 0.0) String.format(Locale.US, "%.1f", score) else ""
        val movieType = item.optInt("movieType", 2)
        val yearStr = formatYear(item.optLong("publishTime", 0L))
        val langsArr = item.optJSONArray("languages")
        val langs = buildList {
            if (langsArr != null) {
                for (k in 0 until langsArr.length()) {
                    val l = langsArr.optString(k).trim()
                    if (l.isNotBlank()) add(l)
                }
            }
        }
        val seasonDesc = item.optString("seasonDescription", "").trim()
        val updateNum = item.optInt("updateNumber", 0)
        return CastleSubject(
            movieId = rawMovieId.removePrefix("castle_"),
            title = title,
            posterUrl = coverV,
            backdropUrl = coverH,
            year = yearStr,
            rating = scoreStr,
            genres = parseTags(item.optJSONArray("tags")),
            movieType = movieType,
            description = item.optString("briefIntroduction", ""),
            isTvShow = movieType in listOf(1, 3, 4, 5),
            seasonDescription = seasonDesc,
            updateNumber = updateNum,
            languages = langs
        )
    }

    private fun parseTags(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val name = obj?.optString("name") ?: arr.optString(i)
                val clean = name.trim()
                if (clean.isNotBlank()) add(clean)
            }
        }
    }

    private fun formatYear(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return try {
            SimpleDateFormat("yyyy", Locale.US).format(Date(epochMs))
        } catch (_: Exception) {
            ""
        }
    }
}
