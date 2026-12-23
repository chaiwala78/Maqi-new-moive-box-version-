package com.example.data.extractor

import android.content.Context
import com.example.data.api.CloudflareConfigManager
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Tiered Direct Stream Extraction Engine (Core Alpha).
 *
 * Resolves playable direct `.m3u8` / `.mp4` streams, custom HTTP headers (`Referer`/`Origin`),
 * sidecar `.vtt`/`.srt` subtitle tracks, and `intro`/`outro` skip timestamps for Native ExoPlayer.
 */
object CoreAlphaExtractor {

    private val PENGU_MOVIEBOX_BASE: String
        get() {
            val base = AppSecurityUtil.getPenguBaseUrl().trimEnd('/')
            val authSegment = AppSecurityUtil.getPenguAuthPath()
            return if (base.contains("auth_token") || authSegment.isBlank()) {
                base
            } else {
                "$base/$authSegment"
            }
        }

    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val imdbCache = ConcurrentHashMap<String, String>()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Resolves a TMDB ID / Title into an IMDb ID (`tt...`) using:
     * 1. Pre-resolved `knownImdbId` from `Anime.imdbId` (0ms)
     * 2. Official Cinemeta Stremio Catalog API (`v3-cinemeta.strem.io`) by Title + Year (~150ms, 100% coverage)
     * 3. TMDB External IDs API & MaQi Cloudflare Worker TMDB proxy
     */
    suspend fun resolveImdbId(
        context: Context,
        tmdbId: Int,
        isMovie: Boolean,
        knownImdbId: String = "",
        title: String = "",
        year: String = ""
    ): String? = withContext(Dispatchers.IO) {
        if (knownImdbId.trim().startsWith("tt")) {
            val clean = knownImdbId.trim()
            if (tmdbId > 0) {
                imdbCache["${if (isMovie) "movie" else "tv"}:$tmdbId"] = clean
            }
            return@withContext clean
        }

        val cacheKey = "${if (isMovie) "movie" else "tv"}:$tmdbId:${title.lowercase().trim()}"
        imdbCache[cacheKey]?.let { return@withContext it }
        if (tmdbId > 0) {
            imdbCache["${if (isMovie) "movie" else "tv"}:$tmdbId"]?.let { return@withContext it }
        }

        coroutineScope {
            val mediaPath = if (isMovie) "movie" else "tv"
            val winner = kotlinx.coroutines.CompletableDeferred<String?>()

            // 1. Cinemeta Official Catalog Search (fast ~150ms, zero-key, 100% global movie & series coverage)
            val cinemetaJob = async {
                if (title.isBlank()) return@async null
                try {
                    val kind = if (isMovie) "movie" else "series"
                    val encodedTitle = android.net.Uri.encode(title.trim())
                    val cinemetaUrl = "${AppSecurityUtil.getCinemetaBaseUrl()}/catalog/$kind/top/search=$encodedTitle.json"
                    val req = Request.Builder()
                        .url(cinemetaUrl)
                        .header("User-Agent", DEFAULT_USER_AGENT)
                        .get()
                        .build()
                    val found = httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val bodyStr = resp.body?.string().orEmpty()
                        if (!bodyStr.trim().startsWith("{")) return@use null
                        val metas = JSONObject(bodyStr).optJSONArray("metas") ?: return@use null
                        val normTarget = title.lowercase().replace(Regex("[^a-z0-9]"), "")
                        var bestImdb: String? = null
                        for (i in 0 until metas.length().coerceAtMost(8)) {
                            val m = metas.optJSONObject(i) ?: continue
                            val id = m.optString("id", "").trim()
                            if (!id.startsWith("tt")) continue
                            if (bestImdb == null) bestImdb = id
                            val mName = m.optString("name", "").lowercase().replace(Regex("[^a-z0-9]"), "")
                            val relInfo = m.optString("releaseInfo", "")
                            val nameMatches = mName == normTarget || mName.contains(normTarget) || normTarget.contains(mName)
                            val yearMatches = year.isBlank() || relInfo.contains(year.take(4))
                            if (nameMatches && yearMatches) {
                                return@use id
                            }
                        }
                        bestImdb
                    }
                    if (found != null && found.startsWith("tt")) {
                        winner.complete(found)
                    }
                    found
                } catch (_: Exception) {
                    null
                }
            }

            // 2. Dual-Node Home Edge Worker TMDB external_ids (only for real TMDB IDs; MovieBox local IDs use Cinemeta directly)
            val tmdbJob = async {
                if (tmdbId <= 0 || com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(tmdbId)) return@async null
                val primaryBase = CloudflareConfigManager.WORKER_TMDB_BASE_URL.trimEnd('/')
                val secondaryBase = AppSecurityUtil.getSecondaryWorkerTmdbBaseUrl().trimEnd('/')
                val preferredHost = AppSecurityUtil.getPreferredHomeWorkerHost(context)
                val workerBases = if (secondaryBase.isNotBlank() && secondaryBase.contains(preferredHost, ignoreCase = true)) {
                    listOf(secondaryBase, primaryBase)
                } else {
                    listOfNotNull(primaryBase.takeIf { it.isNotBlank() }, secondaryBase.takeIf { it.isNotBlank() })
                }.distinct()

                for (baseUrl in workerBases) {
                    try {
                        val workerUrl = "$baseUrl/$mediaPath/$tmdbId?append_to_response=external_ids"
                        val reqBuilder = Request.Builder().url(workerUrl).get()
                        AppSecurityUtil.attachSecureWorkerHeaders(
                            builder = reqBuilder,
                            url = reqBuilder.build().url,
                            method = "GET",
                            context = context
                        )
                        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val json = JSONObject(resp.body?.string().orEmpty())
                                val id = json.optString("imdb_id", "").ifBlank {
                                    json.optJSONObject("external_ids")?.optString("imdb_id", "").orEmpty()
                                }.trim()
                                if (id.startsWith("tt")) {
                                    winner.complete(id)
                                    return@async id
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
                null
            }

            // If both finish with null, complete winner with null so we never hang
            val watcherJob = async {
                val r1 = cinemetaJob.await()
                val r2 = tmdbJob.await()
                winner.complete(r1 ?: r2)
            }

            val resolved = winner.await()
            cinemetaJob.cancel()
            tmdbJob.cancel()
            watcherJob.cancel()

            if (resolved != null && resolved.startsWith("tt")) {
                imdbCache[cacheKey] = resolved
                if (tmdbId > 0) {
                    imdbCache["${if (isMovie) "movie" else "tv"}:$tmdbId"] = resolved
                }
                return@coroutineScope resolved
            }
            null
        }
    }

    /**
     * Queries PenguPlay / MovieBox Stremio-compatible endpoint using IMDb ID
     * and parses multi-quality/multi-audio direct streams, custom `proxyHeaders.request`, and `subtitles[]`.
     */
    suspend fun fetchPenguMovieBoxStreams(
        imdbId: String,
        isMovie: Boolean,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1
    ): List<ExtractedStreamLink> = withContext(Dispatchers.IO) {
        if (!imdbId.startsWith("tt")) return@withContext emptyList()
        val endpoint = if (isMovie) {
            "$PENGU_MOVIEBOX_BASE/stream/movie/$imdbId.json"
        } else {
            "$PENGU_MOVIEBOX_BASE/stream/series/$imdbId:$seasonNumber:$episodeNumber.json"
        }

        try {
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .header("User-Agent", DEFAULT_USER_AGENT)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext emptyList()
                return@withContext parseMovieBoxResponse(body)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Parses PenguPlay / MovieBox JSON response (`streams[]`).
     */
    fun parseMovieBoxResponse(jsonStr: String): List<ExtractedStreamLink> {
        val result = mutableListOf<ExtractedStreamLink>()
        try {
            val root = JSONObject(jsonStr)
            val streamsArr = root.optJSONArray("streams") ?: return emptyList()

            for (i in 0 until streamsArr.length()) {
                val item = streamsArr.optJSONObject(i) ?: continue
                val streamUrl = item.optString("url", "").trim()
                if (!streamUrl.startsWith("http://") && !streamUrl.startsWith("https://")) continue

                val description = item.optString("description", "")
                val nameField = item.optString("name", item.optString("title", "PenguPlay"))

                var quality = "Auto"
                var audioLang = "Original"
                var sourceLabel = "PenguPlay"

                // Parse metadata lines
                description.lines().forEach { rawLine ->
                    val line = rawLine.trim()
                    when {
                        line.contains("2160p", ignoreCase = true) || line.contains("4K", ignoreCase = true) -> quality = "2160p"
                        line.contains("1080p", ignoreCase = true) -> quality = "1080p"
                        line.contains("720p", ignoreCase = true) -> quality = "720p"
                        line.contains("480p", ignoreCase = true) -> quality = "480p"
                        line.contains("360p", ignoreCase = true) -> quality = "360p"
                    }
                    if (line.contains("Audio:", ignoreCase = true) || line.contains("🎧")) {
                        val afterColon = line.substringAfter(":", "").trim()
                        if (afterColon.isNotBlank()) {
                            audioLang = normalizeAudioLanguage(afterColon)
                        }
                    }
                    if (line.contains("Source:", ignoreCase = true) || line.contains("🛰")) {
                        val src = line.substringAfter(":", "").trim()
                        if (src.isNotBlank()) sourceLabel = src
                    }
                }

                if (quality == "Auto") {
                    val combined = "$nameField $description $streamUrl"
                    quality = when {
                        combined.contains("2160p", ignoreCase = true) || combined.contains("4k", ignoreCase = true) -> "2160p"
                        combined.contains("1080p", ignoreCase = true) -> "1080p"
                        combined.contains("720p", ignoreCase = true) -> "720p"
                        combined.contains("480p", ignoreCase = true) -> "480p"
                        else -> "1080p"
                    }
                }

                // Extract custom HTTP headers from behaviorHints.proxyHeaders.request
                val headers = mutableMapOf<String, String>(
                    "User-Agent" to DEFAULT_USER_AGENT
                )
                val behaviorHints = item.optJSONObject("behaviorHints")
                val proxyHeaders = behaviorHints?.optJSONObject("proxyHeaders")?.optJSONObject("request")
                    ?: item.optJSONObject("headers")
                if (proxyHeaders != null) {
                    val keys = proxyHeaders.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = proxyHeaders.optString(k, "").trim()
                        if (k.isNotBlank() && v.isNotBlank()) {
                            headers[k] = v
                        }
                    }
                }
                val hakunaKey = AppSecurityUtil.getHakunaHostKeyword()
                if (hakunaKey.isNotBlank() && streamUrl.contains(hakunaKey, ignoreCase = true) && !headers.containsKey("Referer")) {
                    headers["Referer"] = AppSecurityUtil.getNetfilmReferer()
                }

                // Extract sidecar subtitles[]
                val subs = mutableListOf<ExtractedSubtitleTrack>()
                val subsArr = item.optJSONArray("subtitles")
                if (subsArr != null) {
                    for (sIdx in 0 until subsArr.length()) {
                        val subObj = subsArr.optJSONObject(sIdx) ?: continue
                        val subUrl = subObj.optString("url", subObj.optString("file", "")).trim()
                        if (subUrl.startsWith("http://") || subUrl.startsWith("https://")) {
                            val lang = subObj.optString("label", subObj.optString("lang", "English")).ifBlank { "English" }
                            subs.add(
                                ExtractedSubtitleTrack(
                                    lang = lang,
                                    url = subUrl,
                                    isDefault = lang.contains("eng", ignoreCase = true) || sIdx == 0
                                )
                            )
                        }
                    }
                }

                val isHls = streamUrl.contains(".m3u8", ignoreCase = true) || streamUrl.contains("/hls/", ignoreCase = true)
                result.add(
                    ExtractedStreamLink(
                        id = "pengu_${i}_${quality}_${audioLang.lowercase()}",
                        name = "$quality · $audioLang",
                        quality = quality,
                        url = streamUrl,
                        type = if (isHls) "hls" else "mp4",
                        audio = audioLang,
                        headers = headers,
                        subtitles = subs
                    )
                )
            }
        } catch (_: Exception) {}
        return result
    }

    /**
     * Parses direct JSON payloads if a provider/endpoint returns `media_urls`,
     * `sub` / `dub` + `intro`/`outro`, or standard `{ url, headers, subtitles }`.
     */
    fun parseDirectProviderJson(jsonStr: String, fallbackName: String = "Direct"): ExtractResult? {
        try {
            val root = JSONObject(jsonStr)
            val dataObj = root.optJSONObject("data") ?: root

            val links = mutableListOf<ExtractedStreamLink>()
            val allSubs = mutableListOf<ExtractedSubtitleTrack>()
            var introPair: Pair<Long, Long>? = null
            var outroPair: Pair<Long, Long>? = null

            // 1. Check Way2Movies format: media_urls[]
            val mediaUrls = dataObj.optJSONArray("media_urls")
            if (mediaUrls != null && mediaUrls.length() > 0) {
                val lang = normalizeAudioLanguage(dataObj.optString("language", "Hindi"))
                val subsArr = dataObj.optJSONArray("subtitles")
                if (subsArr != null) {
                    parseSubtitlesArray(subsArr, allSubs)
                }
                for (i in 0 until mediaUrls.length()) {
                    val entry = mediaUrls.opt(i)
                    val streamUrl = when (entry) {
                        is String -> entry.trim()
                        is JSONObject -> entry.optString("url", entry.optString("file", "")).trim()
                        else -> ""
                    }
                    if (streamUrl.startsWith("http")) {
                        val hdrs = mutableMapOf("User-Agent" to DEFAULT_USER_AGENT)
                        val hakunaKey = AppSecurityUtil.getHakunaHostKeyword()
                        if (hakunaKey.isNotBlank() && streamUrl.contains(hakunaKey, ignoreCase = true)) {
                            hdrs["Referer"] = AppSecurityUtil.getNetfilmReferer()
                        }
                        val q = inferQualityFromUrl(streamUrl)
                        links.add(
                            ExtractedStreamLink(
                                id = "w2m_$i",
                                name = "Core Stream ($q • $lang)",
                                quality = q,
                                url = streamUrl,
                                type = if (streamUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                                audio = lang,
                                headers = hdrs,
                                subtitles = allSubs
                            )
                        )
                    }
                }
            }

            // 2. Check JustAnime format: sub / dub objects with sources[], tracks[], intro, outro
            for (audioKey in listOf("sub", "dub")) {
                val trackSection = dataObj.optJSONObject(audioKey) ?: continue
                val audioLabel = if (audioKey == "dub") "English Dub" else "Japanese (Sub)"

                val introArr = trackSection.optJSONArray("intro")
                if (introArr != null && introArr.length() >= 2 && introPair == null) {
                    val startMs = (introArr.optDouble(0, 0.0) * 1000L).toLong()
                    val endMs = (introArr.optDouble(1, 0.0) * 1000L).toLong()
                    if (endMs > startMs) introPair = startMs to endMs
                }
                val outroArr = trackSection.optJSONArray("outro")
                if (outroArr != null && outroArr.length() >= 2 && outroPair == null) {
                    val startMs = (outroArr.optDouble(0, 0.0) * 1000L).toLong()
                    val endMs = (outroArr.optDouble(1, 0.0) * 1000L).toLong()
                    if (endMs > startMs) outroPair = startMs to endMs
                }

                val tracksArr = trackSection.optJSONArray("tracks") ?: trackSection.optJSONArray("subtitles")
                if (tracksArr != null) {
                    parseSubtitlesArray(tracksArr, allSubs)
                }

                val sourcesArr = trackSection.optJSONArray("sources")
                if (sourcesArr != null) {
                    for (i in 0 until sourcesArr.length()) {
                        val srcObj = sourcesArr.optJSONObject(i) ?: continue
                        val sUrl = srcObj.optString("url", srcObj.optString("file", "")).trim()
                        if (!sUrl.startsWith("http")) continue
                        val q = srcObj.optString("quality", inferQualityFromUrl(sUrl)).ifBlank { "1080p" }
                        val hdrs = mutableMapOf("User-Agent" to DEFAULT_USER_AGENT)
                        val customHdrs = srcObj.optJSONObject("headers") ?: trackSection.optJSONObject("headers")
                        if (customHdrs != null) {
                            val keys = customHdrs.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = customHdrs.optString(k, "").trim()
                                if (k.isNotBlank() && v.isNotBlank()) hdrs[k] = v
                            }
                        }
                        links.add(
                            ExtractedStreamLink(
                                id = "justanime_${audioKey}_$i",
                                name = "Anime Core ($q • $audioLabel)",
                                quality = q,
                                url = sUrl,
                                type = if (sUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                                audio = audioLabel,
                                headers = hdrs,
                                subtitles = allSubs
                            )
                        )
                    }
                }
            }

            // 3. Check standard sources[] or direct url field
            if (links.isEmpty()) {
                val directUrl = dataObj.optString("url", dataObj.optString("file", dataObj.optString("stream_url", ""))).trim()
                if (directUrl.startsWith("http") &&
                    (directUrl.contains(".m3u8", ignoreCase = true) || directUrl.contains(".mp4", ignoreCase = true))
                ) {
                    val hdrs = mutableMapOf("User-Agent" to DEFAULT_USER_AGENT)
                    val customHdrs = dataObj.optJSONObject("headers")
                    if (customHdrs != null) {
                        val keys = customHdrs.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = customHdrs.optString(k, "").trim()
                            if (k.isNotBlank() && v.isNotBlank()) hdrs[k] = v
                        }
                    }
                    links.add(
                        ExtractedStreamLink(
                            id = "direct_0",
                            name = fallbackName,
                            quality = inferQualityFromUrl(directUrl),
                            url = directUrl,
                            type = if (directUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                            audio = "Hindi",
                            headers = hdrs,
                            subtitles = allSubs
                        )
                    )
                }
            }

            if (links.isEmpty()) return null
            val ranked = rankStreamLinks(links)
            val primary = ranked.first()
            val mergedSubs = (primary.subtitles + allSubs).distinctBy { it.url }

            return ExtractResult(
                url = primary.url,
                headers = primary.headers,
                subtitles = mergedSubs.map { it.url },
                subtitleTracks = mergedSubs,
                streamLinks = ranked,
                introSkip = introPair,
                outroSkip = outroPair,
                sourceName = primary.name
            )
        } catch (_: Exception) {
            return null
        }
    }

    private fun parseSubtitlesArray(arr: JSONArray, target: MutableList<ExtractedSubtitleTrack>) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val kind = obj.optString("kind", "captions").lowercase()
            if (kind == "thumbnails") continue
            val subUrl = obj.optString("file", obj.optString("url", "")).trim()
            if (subUrl.startsWith("http")) {
                val label = obj.optString("label", obj.optString("lang", "English")).ifBlank { "English" }
                val isDef = obj.optBoolean("default", false)
                if (target.none { it.url == subUrl }) {
                    target.add(ExtractedSubtitleTrack(lang = label, url = subUrl, isDefault = isDef))
                }
            }
        }
    }

    /**
     * Ranks extracted stream links by preferred audio (`Hindi` -> `Japanese` -> `English` -> `Original`)
     * and resolution (`1080p` -> `720p` -> `2160p` -> `480p` -> `Auto`).
     */
    fun rankStreamLinks(
        links: List<ExtractedStreamLink>,
        preferredAudioCode: String = "hi"
    ): List<ExtractedStreamLink> {
        val prefersHindi = preferredAudioCode.startsWith("hi", ignoreCase = true)
        return links.sortedWith(
            compareBy<ExtractedStreamLink> { link ->
                val audioLower = link.audio.lowercase()
                when {
                    prefersHindi && audioLower.contains("hindi") -> 0
                    audioLower.contains("hindi") || audioLower.contains("multi") -> 1
                    audioLower.contains("japan") || audioLower.contains("sub") -> 2
                    audioLower.contains("eng") || audioLower.contains("dub") -> 3
                    else -> 4
                }
            }.thenBy { link ->
                when (link.quality.lowercase()) {
                    "1080p" -> 0
                    "720p" -> 1
                    "2160p", "4k" -> 2
                    "auto" -> 3
                    "480p" -> 4
                    else -> 5
                }
            }
        )
    }

    /**
     * Performs a lightweight ranged `GET` (`Range: bytes=0-1`) to verify that a stream URL is reachable
     * and not returning 403/404/5xx before launching ExoPlayer.
     */
    suspend fun probeStreamUrl(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): Boolean = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return@withContext false
        try {
            val isHls = url.contains(".m3u8", ignoreCase = true)
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", headers["User-Agent"] ?: DEFAULT_USER_AGENT)
            if (!isHls) {
                reqBuilder.header("Range", "bytes=0-1")
            }
            headers.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) {
                    reqBuilder.header(k, v)
                }
            }
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                return@withContext (resp.code in 200..299 || resp.code == 206 || resp.code == 416)
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Master resolver for Movies, TV Series, and Anime:
     * 1. If `candidateEmbedUrl` is already a direct `.m3u8` or `.mp4` link, wraps it directly.
     * 2. In parallel, resolves IMDb ID -> queries PenguPlay/MovieBox (`pengu.uk`) AND extracts
     *    from `candidateEmbedUrl` (if provided, e.g. `ravok.buzz` or a direct JSON endpoint).
     * 3. Ranks all discovered direct links, probes the top candidates with a ranged HTTP check,
     *    and returns a rich [ExtractResult] ready for [com.example.ui.player.NativePlayerScreen].
     */
    suspend fun resolveBestDirectStream(
        context: Context,
        tmdbId: Int,
        isMovie: Boolean,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        preferredAudio: String = "hi",
        candidateEmbedUrl: String? = null
    ): ExtractResult? = withContext(Dispatchers.IO) {
        // Fast-path 1: Candidate URL is already a direct .m3u8 or .mp4 stream
        val trimmedEmbed = candidateEmbedUrl?.trim().orEmpty()
        if (trimmedEmbed.startsWith("http") &&
            (trimmedEmbed.contains(".m3u8", ignoreCase = true) ||
                (trimmedEmbed.contains(".mp4", ignoreCase = true) && !trimmedEmbed.contains("/embed", ignoreCase = true)))
        ) {
            val hdrs = mapOf(
                "User-Agent" to DEFAULT_USER_AGENT,
                "Referer" to trimmedEmbed
            )
            val directLink = ExtractedStreamLink(
                id = "direct_url_0",
                name = "Direct HD",
                quality = inferQualityFromUrl(trimmedEmbed),
                url = trimmedEmbed,
                type = if (trimmedEmbed.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                audio = "Hindi",
                headers = hdrs
            )
            return@withContext ExtractResult(
                url = trimmedEmbed,
                headers = hdrs,
                streamLinks = listOf(directLink),
                sourceName = "Direct HD"
            )
        }

        coroutineScope {
            // Tier 1: PenguPlay / MovieBox Direct API (via TMDB -> IMDb ID)
            val penguJob = async {
                withTimeoutOrNull(7500L) {
                    val imdbId = resolveImdbId(context, tmdbId, isMovie)
                    if (!imdbId.isNullOrBlank()) {
                        fetchPenguMovieBoxStreams(
                            imdbId = imdbId,
                            isMovie = isMovie,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber
                        )
                    } else {
                        emptyList()
                    }
                }.orEmpty()
            }

            // Tier 2: Headless WebView / CoreOmegaExtractor if candidateEmbedUrl is an embed page
            val webExtractJob = async {
                if (trimmedEmbed.startsWith("http")) {
                    withTimeoutOrNull(7800L) {
                        CoreOmegaExtractor(context).extract(trimmedEmbed)
                    }
                } else {
                    null
                }
            }

            val penguLinks = penguJob.await()
            val webExtracted = webExtractJob.await()

            val combinedLinks = mutableListOf<ExtractedStreamLink>()
            combinedLinks.addAll(penguLinks)
            if (webExtracted != null) {
                if (webExtracted.streamLinks.isNotEmpty()) {
                    combinedLinks.addAll(webExtracted.streamLinks)
                } else if (webExtracted.url.isNotBlank()) {
                    combinedLinks.add(
                        ExtractedStreamLink(
                            id = "web_direct_0",
                            name = webExtracted.sourceName,
                            quality = inferQualityFromUrl(webExtracted.url),
                            url = webExtracted.url,
                            type = if (webExtracted.url.contains(".mp4", ignoreCase = true)) "mp4" else "hls",
                            audio = "Hindi",
                            headers = webExtracted.headers,
                            subtitles = webExtracted.subtitleTracks
                        )
                    )
                }
            }

            if (combinedLinks.isEmpty()) {
                return@coroutineScope null
            }

            val ranked = rankStreamLinks(combinedLinks.distinctBy { it.url }, preferredAudio)

            // Probe top 3 candidates in parallel so we pick the first verified live stream
            val topToProbe = ranked.take(3)
            val probeResults = topToProbe.map { candidate ->
                async {
                    candidate to probeStreamUrl(candidate.url, candidate.headers)
                }
            }.awaitAll()

            val winningLink = probeResults.firstOrNull { it.second }?.first ?: ranked.first()
            val allSubs = (winningLink.subtitles + ranked.flatMap { it.subtitles } + (webExtracted?.subtitleTracks ?: emptyList()))
                .distinctBy { it.url }

            ExtractResult(
                url = winningLink.url,
                headers = winningLink.headers,
                subtitles = allSubs.map { it.url },
                subtitleTracks = allSubs,
                streamLinks = ranked,
                introSkip = webExtracted?.introSkip,
                outroSkip = webExtracted?.outroSkip,
                sourceName = winningLink.name
            )
        }
    }

    private fun normalizeAudioLanguage(raw: String): String {
        val lower = raw.lowercase()
        return when {
            lower.contains("hin") || lower == "hi" -> "Hindi"
            lower.contains("jap") || lower == "ja" || lower == "jpn" -> "Japanese"
            lower.contains("eng") || lower == "en" -> "English"
            lower.contains("tam") || lower == "ta" -> "Tamil"
            lower.contains("tel") || lower == "te" -> "Telugu"
            lower.contains("multi") || lower.contains("dual") -> "Multi-Audio (Hindi)"
            else -> raw.replaceFirstChar { it.uppercase() }
        }
    }

    private fun inferQualityFromUrl(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("2160") || lower.contains("4k") -> "2160p"
            lower.contains("1080") -> "1080p"
            lower.contains("720") -> "720p"
            lower.contains("480") -> "480p"
            else -> "Auto"
        }
    }
}
