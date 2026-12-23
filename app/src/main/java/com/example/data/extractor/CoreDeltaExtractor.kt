package com.example.data.extractor

import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Direct Anime Stream Extractor (Core Delta).
 *
 * - Scrapes multi-servers (`momo`, `calm`, `animegg`, `gigi`) in parallel.
 * - Extracts both Subbed (Japanese) and Dubbed (English/Hindi) direct `master.m3u8` / MP4 streams,
 *   sidecar `.vtt` subtitle tracks, per-source HTTP headers (`Referer`), and `intro` / `outro` skip intervals.
 * - Automatically resolves AniList ID from title when only a TMDB ID or title is available.
 */
object CoreDeltaExtractor {

    private val JUSTANIME_BASE_URL: String get() = AppSecurityUtil.getJustAnimeBaseUrl()
    private val JUSTANIME_REFERER: String get() = AppSecurityUtil.getAnimeReferer()
    private val JUSTANIME_ORIGIN: String get() = AppSecurityUtil.getAnimeReferer().trimEnd('/')
    private val ANILIST_GRAPHQL_URL: String get() = AppSecurityUtil.getAnilistGraphQlUrl()
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /**
     * Core anime servers in priority order (`momo > calm > animegg > gigi`).
     */
    val SERVERS = listOf("momo", "calm", "animegg", "gigi")

    private val anilistIdCache = ConcurrentHashMap<String, Int>()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class CoreDeltaExtraction(
        val streamLinks: List<ExtractedStreamLink>,
        val subtitles: List<ExtractedSubtitleTrack>,
        val introSkip: Pair<Long, Long>? = null,
        val outroSkip: Pair<Long, Long>? = null
    )

    /**
     * Resolves an AniList media ID for an anime title via AniList GraphQL if not already known.
     */
    suspend fun resolveAnilistIdByTitle(title: String): Int? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext null
        val cacheKey = cleanTitle.lowercase()
        anilistIdCache[cacheKey]?.let { return@withContext it }

        try {
            val query = """
                query (${'$'}search: String) {
                  Media(search: ${'$'}search, type: ANIME, sort: SEARCH_MATCH) {
                    id
                  }
                }
            """.trimIndent()
            val payload = JSONObject().apply {
                put("query", query)
                put("variables", JSONObject().put("search", cleanTitle))
            }
            val req = Request.Builder()
                .url(ANILIST_GRAPHQL_URL)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("User-Agent", DEFAULT_USER_AGENT)
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                val id = JSONObject(body)
                    .optJSONObject("data")
                    ?.optJSONObject("Media")
                    ?.optInt("id", 0) ?: 0
                if (id > 0) {
                    anilistIdCache[cacheKey] = id
                    return@withContext id
                }
            }
        } catch (_: Exception) {}
        null
    }

    /**
     * Queries all anime servers (`momo`, `calm`, `animegg`, `gigi`) in parallel for the given
     * AniList ID and episode number.
     */
    suspend fun extractStreams(
        anilistId: Int?,
        title: String = "",
        episodeNumber: Int = 1,
        preferredAudio: String = "hi"
    ): CoreDeltaExtraction = withContext(Dispatchers.IO) {
        val resolvedId = if (anilistId != null && anilistId in 1..9_999_999) {
            anilistId
        } else {
            resolveAnilistIdByTitle(title)
        } ?: return@withContext CoreDeltaExtraction(emptyList(), emptyList())

        val safeEp = episodeNumber.coerceAtLeast(1)
        val allLinks = mutableListOf<ExtractedStreamLink>()
        val allSubtitles = mutableListOf<ExtractedSubtitleTrack>()
        var detectedIntro: Pair<Long, Long>? = null
        var detectedOutro: Pair<Long, Long>? = null

        coroutineScope {
            val deferredList = SERVERS.map { serverName ->
                async {
                    withTimeoutOrNull(6800L) {
                        fetchServerStreams(
                            anilistId = resolvedId,
                            episodeNumber = safeEp,
                            serverName = serverName
                        )
                    }
                }
            }

            val results = deferredList.awaitAll().filterNotNull()
            for (res in results) {
                allLinks.addAll(res.streamLinks)
                for (sub in res.subtitles) {
                    if (allSubtitles.none { it.url == sub.url }) {
                        allSubtitles.add(sub)
                    }
                }
                if (detectedIntro == null && res.introSkip != null) {
                    detectedIntro = res.introSkip
                }
                if (detectedOutro == null && res.outroSkip != null) {
                    detectedOutro = res.outroSkip
                }
            }
        }

        val ranked = rankCoreDeltaLinks(
            links = allLinks.distinctBy { "${it.url}|${it.audio}|${it.id}" },
            preferredAudio = preferredAudio
        )

        CoreDeltaExtraction(
            streamLinks = ranked,
            subtitles = allSubtitles,
            introSkip = detectedIntro,
            outroSkip = detectedOutro
        )
    }

    private fun fetchServerStreams(
        anilistId: Int,
        episodeNumber: Int,
        serverName: String
    ): CoreDeltaExtraction? {
        val endpoint = "$JUSTANIME_BASE_URL/api/watch/$anilistId/episode/$episodeNumber/$serverName"
        return try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .header("Referer", JUSTANIME_REFERER)
                .header("Origin", JUSTANIME_ORIGIN)
                .header("User-Agent", DEFAULT_USER_AGENT)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return null
                parseServerResponse(body, serverName)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseServerResponse(
        jsonStr: String,
        serverName: String
    ): CoreDeltaExtraction? {
        return try {
            val root = JSONObject(jsonStr)
            val dataObj = root.optJSONObject("data") ?: root

            val links = mutableListOf<ExtractedStreamLink>()
            val allSubs = mutableListOf<ExtractedSubtitleTrack>()
            var introPair: Pair<Long, Long>? = null
            var outroPair: Pair<Long, Long>? = null

            val displayServer = when (serverName.lowercase()) {
                "momo" -> "Momo"
                "calm" -> "Calm"
                "animegg" -> "AnimeGG"
                "gigi" -> "Gigi"
                else -> serverName.replaceFirstChar { it.uppercase() }
            }

            // Parse both "dub" (English/Hindi Dubbed) and "sub" (Japanese Subbed) sections
            for (sectionKey in listOf("dub", "sub")) {
                val trackSection = dataObj.optJSONObject(sectionKey) ?: continue
                val audioLabel = if (sectionKey == "dub") "Dubbed" else "Subbed (Japanese)"

                // Extract intro [startSec, endSec]
                val introArr = trackSection.optJSONArray("intro")
                if (introArr != null && introArr.length() >= 2 && introPair == null) {
                    val startMs = (introArr.optDouble(0, 0.0) * 1000L).toLong()
                    val endMs = (introArr.optDouble(1, 0.0) * 1000L).toLong()
                    if (endMs > startMs) introPair = startMs to endMs
                }

                // Extract outro [startSec, endSec]
                val outroArr = trackSection.optJSONArray("outro")
                if (outroArr != null && outroArr.length() >= 2 && outroPair == null) {
                    val startMs = (outroArr.optDouble(0, 0.0) * 1000L).toLong()
                    val endMs = (outroArr.optDouble(1, 0.0) * 1000L).toLong()
                    if (endMs > startMs) outroPair = startMs to endMs
                }

                // Extract VTT subtitles from subtitles[] or tracks[]
                val trackSubs = mutableListOf<ExtractedSubtitleTrack>()
                val subsArr = trackSection.optJSONArray("subtitles") ?: trackSection.optJSONArray("tracks")
                if (subsArr != null) {
                    parseSubtitlesArray(subsArr, trackSubs)
                    for (sub in trackSubs) {
                        if (allSubs.none { it.url == sub.url }) {
                            allSubs.add(sub)
                        }
                    }
                }

                // Track-level default headers
                val sectionHeaders = mutableMapOf(
                    "User-Agent" to DEFAULT_USER_AGENT,
                    "Referer" to JUSTANIME_REFERER
                )
                val trackHeadersObj = trackSection.optJSONObject("headers")
                if (trackHeadersObj != null) {
                    val keys = trackHeadersObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = trackHeadersObj.optString(k, "").trim()
                        if (k.isNotBlank() && v.isNotBlank()) sectionHeaders[k] = v
                    }
                }

                val sourcesArr = trackSection.optJSONArray("sources") ?: continue
                for (i in 0 until sourcesArr.length()) {
                    val srcObj = sourcesArr.optJSONObject(i) ?: continue
                    val streamUrl = srcObj.optString("url", srcObj.optString("file", "")).trim()
                    if (!streamUrl.startsWith("http://") && !streamUrl.startsWith("https://")) continue

                    val quality = srcObj.optString("quality", "").trim().ifBlank {
                        if (streamUrl.contains("master.m3u8", ignoreCase = true)) "Auto (1080p)" else "1080p"
                    }
                    val isM3u8 = srcObj.optBoolean(
                        "isM3U8",
                        streamUrl.contains(".m3u8", ignoreCase = true) || streamUrl.contains("/hls/", ignoreCase = true)
                    )

                    val sourceHeaders = HashMap(sectionHeaders)
                    val srcHeadersObj = srcObj.optJSONObject("headers")
                    if (srcHeadersObj != null) {
                        val keys = srcHeadersObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = srcHeadersObj.optString(k, "").trim()
                            if (k.isNotBlank() && v.isNotBlank()) sourceHeaders[k] = v
                        }
                    }

                    val effectiveSubs = if (trackSubs.isNotEmpty()) trackSubs else allSubs
                    links.add(
                        ExtractedStreamLink(
                            id = "justanime_${serverName.lowercase()}_${sectionKey}_$i",
                            name = "$displayServer • $audioLabel ($quality)",
                            quality = quality,
                            url = streamUrl,
                            type = if (isM3u8) "hls" else "mp4",
                            audio = audioLabel,
                            headers = sourceHeaders,
                            subtitles = effectiveSubs
                        )
                    )
                }
            }

            if (links.isEmpty()) null else CoreDeltaExtraction(
                streamLinks = links,
                subtitles = allSubs,
                introSkip = introPair,
                outroSkip = outroPair
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSubtitlesArray(arr: JSONArray, out: MutableList<ExtractedSubtitleTrack>) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val kind = obj.optString("kind", "captions").lowercase()
            if (kind == "thumbnails") continue
            val subUrl = obj.optString("file", obj.optString("url", "")).trim()
            if (!subUrl.startsWith("http://") && !subUrl.startsWith("https://")) continue
            val label = obj.optString(
                "label",
                obj.optString("lang", obj.optString("language", "English"))
            ).ifBlank { "English" }
            val isDefault = obj.optBoolean("default", label.contains("eng", ignoreCase = true) || i == 0)
            if (out.none { it.url == subUrl }) {
                out.add(
                    ExtractedSubtitleTrack(
                        lang = label,
                        url = subUrl,
                        isDefault = isDefault
                    )
                )
            }
        }
    }

    /**
     * Ranks anime streams by preferred audio (`Dubbed` first when user prefers Hindi/English dub,
     * or `Subbed` when user prefers Japanese) and server order (`momo > calm > animegg > gigi`).
     */
    fun rankCoreDeltaLinks(
        links: List<ExtractedStreamLink>,
        preferredAudio: String = "hi"
    ): List<ExtractedStreamLink> {
        val prefersDub = !preferredAudio.startsWith("ja", ignoreCase = true)
        return links.sortedWith(
            compareBy<ExtractedStreamLink> { link ->
                val isDub = link.audio.contains("dub", ignoreCase = true)
                when {
                    prefersDub && isDub -> 0
                    !prefersDub && !isDub -> 0
                    else -> 1
                }
            }.thenBy { link ->
                when {
                    link.id.contains("_momo_") -> 0
                    link.id.contains("_calm_") -> 1
                    link.id.contains("_animegg_") -> 2
                    link.id.contains("_gigi_") -> 3
                    else -> 4
                }
            }
        )
    }
}
