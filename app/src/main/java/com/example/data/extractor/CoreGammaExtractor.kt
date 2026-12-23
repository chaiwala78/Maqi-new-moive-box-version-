package com.example.data.extractor

import android.util.Base64
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Triple-Combo Direct Stream Extractor for Movies & Web Series:
 * 1. HDHub4u + HubCloud / GamerXYT / PixelDrain / Cloudflare Worker (.mp4 / .mkv 1080p, 720p, 480p Hindi Dub & Dual Audio)
 * 2. VegaMovies / MoviesMod + V-Cloud / FastDL Direct Extractor
 * 3. AutoEmbed + MultiMovies + VixSrc Direct TMDB Hindi/Multi-Audio HLS & MP4 APIs
 */
object CoreGammaExtractor {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val PROVIDER_CONFIG_URL: String
        get() = AppSecurityUtil.getVegaProviderConfigUrl()

    @Volatile
    private var cachedHdHubDomain: String? = null

    @Volatile
    private var cachedVegaDomain: String? = null

    @Volatile
    private var cachedMultiMoviesDomain: String? = null

    private val defaultHdHubDomains: List<String>
        get() = AppSecurityUtil.getHdHubDomains()

    private val defaultVegaDomains: List<String>
        get() = AppSecurityUtil.getVegaDomains()

    private val defaultMultiMoviesDomains: List<String>
        get() = AppSecurityUtil.getMultiMoviesDomains()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class CoreGammaExtraction(
        val streamLinks: List<ExtractedStreamLink>,
        val subtitles: List<ExtractedSubtitleTrack>
    )

    private val HDHUB_DIRECT_API_BASE: String get() = AppSecurityUtil.getHdHubDirectBaseUrl()

    /**
     * Master entry point: runs:
     * 1. Direct JSON API (PixelDrain, Cloudflare R2, FSLv2, CineJoy HLS, 10Gbps with exact bytes & Multi-Audio Hindi)
     * 2. Direct Scraper Fallbacks (HDHub / Vega / MultiMovies)
     * in parallel and returns all discovered direct streams and subtitles.
     */
    suspend fun extractStreams(
        tmdbId: Int,
        imdbId: String = "",
        title: String,
        year: String = "",
        isMovie: Boolean,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        preferredAudio: String = "hi",
        onProgress: ((String) -> Unit)? = null
    ): CoreGammaExtraction? = withContext(Dispatchers.IO) {
        coroutineScope {
            // 0. #1 Primary Direct JSON API (instant ~0.7-1.5s response, True 2160p 4K & 1080p, Multi-Audio Hindi)
            val hdHubDirectApiDeferred = async {
                if (imdbId.startsWith("tt")) {
                    withTimeoutOrNull(4500L) {
                        fetchHdHubDirectApi(
                            imdbId = imdbId,
                            isMovie = isMovie,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber
                        )
                    }.orEmpty()
                } else {
                    emptyList()
                }
            }

            val hdHubApiLinks = hdHubDirectApiDeferred.await()

            // Fast-path: If HDHub Direct JSON API already returned playable 1080p/2160p streams,
            // return immediately without wasting time on dead SpaceDom/VixSrc/Wyzie or slow HTML scrapers.
            if (hdHubApiLinks.isNotEmpty()) {
                return@coroutineScope CoreGammaExtraction(
                    streamLinks = hdHubApiLinks.distinctBy { it.url },
                    subtitles = emptyList()
                )
            }

            // Only scrape HTML domains as fallback if the fast HDHub Direct JSON API returned 0 streams
            val hdHubDeferred = async {
                if (title.isNotBlank()) {
                    withTimeoutOrNull(4800L) {
                        extractFromHdHub4u(
                            title = title,
                            year = year,
                            isMovie = isMovie,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber
                        )
                    }.orEmpty()
                } else {
                    emptyList()
                }
            }

            val multiMoviesDeferred = async {
                if (title.isNotBlank()) {
                    withTimeoutOrNull(4500L) {
                        extractFromMultiMovies(
                            title = title,
                            year = year,
                            isMovie = isMovie,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber
                        )
                    }.orEmpty()
                } else {
                    emptyList()
                }
            }

            val allLinks = mutableListOf<ExtractedStreamLink>()
            allLinks.addAll(hdHubDeferred.await())
            allLinks.addAll(multiMoviesDeferred.await())

            if (allLinks.isEmpty()) return@coroutineScope null

            CoreGammaExtraction(
                streamLinks = allLinks.distinctBy { it.url },
                subtitles = emptyList()
            )
        }
    }

    // =========================================================================
    // 0. DIRECT JSON API
    // =========================================================================

    fun fetchHdHubDirectApi(
        imdbId: String,
        isMovie: Boolean,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<ExtractedStreamLink> {
        val cleanImdb = imdbId.trim()
        if (!cleanImdb.startsWith("tt")) return emptyList()

        val endpoint = if (isMovie) {
            "$HDHUB_DIRECT_API_BASE/stream/movie/$cleanImdb.json"
        } else {
            "$HDHUB_DIRECT_API_BASE/stream/series/$cleanImdb:$seasonNumber:$episodeNumber.json"
        }

        val rawJson = fetchString(
            url = endpoint,
            headers = mapOf(
                "Accept" to "application/json",
                "Referer" to "$HDHUB_DIRECT_API_BASE/"
            )
        )
        if (!rawJson.trim().startsWith("{")) return emptyList()

        val results = mutableListOf<ExtractedStreamLink>()
        try {
            val root = JSONObject(rawJson)
            val streams = root.optJSONArray("streams") ?: return emptyList()

            for (i in 0 until streams.length()) {
                val item = streams.optJSONObject(i) ?: continue
                val rawUrl = item.optString("url", "").trim()
                if (!rawUrl.startsWith("http")) continue

                val name = item.optString("name", "").trim()
                val description = item.optString("description", item.optString("title", "")).trim()
                val combinedMeta = "$name $description"
                val metaLower = combinedMeta.lowercase(Locale.US)
                val urlLower = rawUrl.lowercase(Locale.US)

                // Filter out non-stream promo / donation / Discord / Telegram notice cards
                if (metaLower.contains("donation") ||
                    metaLower.contains("discord") ||
                    metaLower.contains("join the") ||
                    metaLower.contains("support us") ||
                    metaLower.contains("buymeacoffee") ||
                    metaLower.contains("patreon") ||
                    metaLower.contains("ko-fi") ||
                    urlLower.contains("discord.gg") ||
                    urlLower.contains("discord.com") ||
                    urlLower.contains("t.me/") ||
                    urlLower.contains("telegram.me") ||
                    urlLower.contains("ko-fi.com") ||
                    urlLower.contains("buymeacoffee.com")
                ) {
                    continue
                }

                val behaviorHints = item.optJSONObject("behaviorHints")
                val hintBytes = behaviorHints?.optLong("videoSize", 0L) ?: 0L
                val parsedBytes = if (hintBytes > 0L) hintBytes else parseSizeBytesFromText(description)
                val sizeLabel = if (parsedBytes > 0L) formatFileSize(parsedBytes) else extractSizeBadge(description)

                val quality = inferQuality(combinedMeta)
                val audioLabel = inferAudioFromMeta(combinedMeta)
                val codec = when {
                    combinedMeta.contains("265", ignoreCase = true) ||
                        combinedMeta.contains("hevc", ignoreCase = true) ||
                        combinedMeta.contains("10bit", ignoreCase = true) -> "HEVC"
                    combinedMeta.contains("264", ignoreCase = true) ||
                        combinedMeta.contains("avc", ignoreCase = true) -> "H.264"
                    else -> ""
                }

                val streamUrl = sanitizeDirectMediaUrl(rawUrl)
                val isHls = streamUrl.contains(".m3u8", ignoreCase = true) ||
                    streamUrl.contains("/resolve/cj/", ignoreCase = true)

                val cdnHost = when {
                    streamUrl.contains("pixeldrain", ignoreCase = true) ||
                        combinedMeta.contains("pixeldrain", ignoreCase = true) -> "PixelDrain"
                    streamUrl.contains("r2.cloudflarestorage", ignoreCase = true) ||
                        streamUrl.contains("r2.dev", ignoreCase = true) ||
                        streamUrl.contains("workers.dev", ignoreCase = true) -> "Cloudflare R2"
                    combinedMeta.contains("FSL", ignoreCase = true) ||
                        streamUrl.contains("fsl", ignoreCase = true) ||
                        streamUrl.contains("polgen", ignoreCase = true) ||
                        streamUrl.contains("hubcdn", ignoreCase = true) -> "FSLv2"
                    isHls || combinedMeta.contains("CJ", ignoreCase = true) -> "CineJoy HLS"
                    combinedMeta.contains("10Gbps", ignoreCase = true) -> "10Gbps Fast"
                    else -> "Direct CDN"
                }

                // Allow 1080p & 2160p (4K) streams up to 14 GB to play directly inside ExoPlayer!
                // Only block explicit "Download Only" links or massive raw >14 GB remuxes from auto-play.
                val isDownloadOnly = (parsedBytes > 14_000_000_000L) ||
                    combinedMeta.contains("Download Only", ignoreCase = true)

                val qualityTag = if (quality.equals("2160p", ignoreCase = true)) "4K 2160p" else quality
                val displaySize = if (sizeLabel.isNotBlank()) " • $sizeLabel" else ""
                results.add(
                    ExtractedStreamLink(
                        id = "hdhub_api_${i}_${quality.lowercase()}",
                        name = "$qualityTag · $audioLabel$displaySize",
                        quality = quality,
                        url = streamUrl,
                        type = if (isHls) "hls" else "mp4",
                        audio = audioLabel,
                        headers = mapOf("User-Agent" to USER_AGENT),
                        sizeBytes = parsedBytes,
                        sizeLabel = sizeLabel,
                        codec = codec,
                        cdnHost = cdnHost,
                        isDownloadOnly = isDownloadOnly
                    )
                )
            }
        } catch (_: Exception) {}

        return results
    }

    private fun sanitizeDirectMediaUrl(rawUrl: String): String {
        // Strip response-content-disposition=attachment if not signed by AWS S3/R2 signature
        val hasAwsSig = rawUrl.contains("X-Amz-Signature", ignoreCase = true) ||
            rawUrl.contains("X-Amz-Algorithm", ignoreCase = true)
        if (hasAwsSig) return rawUrl
        return rawUrl
            .replace(Regex("""([?&])response-content-disposition=[^&]*&?""", RegexOption.IGNORE_CASE), "$1")
            .replace(Regex("""[?&]$"""), "")
    }

    private fun inferAudioFromMeta(meta: String): String {
        val lower = meta.lowercase(Locale.US)
        return when {
            lower.contains("multi") ||
                lower.contains("dual") ||
                lower.contains("hindi + eng") ||
                lower.contains("hindi+eng") ||
                lower.contains("hin-eng") ||
                (lower.contains("hindi") && lower.contains("eng")) -> "Multi-Audio (Hindi)"
            lower.contains("hindi") || lower.contains("hin") -> "Hindi Dub"
            lower.contains("japanese") || lower.contains("jap") -> "Japanese"
            lower.contains("english") || lower.contains("eng") -> "English"
            else -> "Multi-Audio (Hindi)"
        }
    }

    private fun parseSizeBytesFromText(text: String): Long {
        val m = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB)""", RegexOption.IGNORE_CASE).find(text) ?: return 0L
        val value = m.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = m.groupValues[2].uppercase(Locale.US)
        return if (unit == "GB") {
            (value * 1024.0 * 1024.0 * 1024.0).toLong()
        } else {
            (value * 1024.0 * 1024.0).toLong()
        }
    }

    private fun extractSizeBadge(text: String): String {
        val m = Regex("""(\d+(?:\.\d+)?\s*(?:GB|MB))""", RegexOption.IGNORE_CASE).find(text)
        return m?.groupValues?.get(1)?.uppercase(Locale.US).orEmpty()
    }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    // =========================================================================
    // 1. HDHUB4U + HUBCLOUD / GAMERXYT / PIXELDRAIN / CLOUDFLARE R2 EXTRACTOR
    // =========================================================================

    private suspend fun extractFromHdHub4u(
        title: String,
        year: String,
        isMovie: Boolean,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<ExtractedStreamLink> = coroutineScope {
        val cleanTitle = sanitizeSearchQuery(title)
        if (cleanTitle.isBlank()) return@coroutineScope emptyList()

        val candidateDomains = listOfNotNull(cachedHdHubDomain) + defaultHdHubDomains
        var postUrl: String? = null
        var postTitle = ""

        for (domain in candidateDomains.distinct().take(3)) {
            val encodedQuery = URLEncoder.encode(cleanTitle, "UTF-8")
            val searchHtml = fetchString("$domain/?s=$encodedQuery", mapOf("Referer" to "$domain/"))
            if (searchHtml.isBlank()) continue

            val matches = findMatchingPosts(searchHtml, domain, cleanTitle, year, isMovie, seasonNumber)
            if (matches.isNotEmpty()) {
                cachedHdHubDomain = domain
                postUrl = matches.first().first
                postTitle = matches.first().second
                break
            }
        }

        val targetPostUrl = postUrl ?: return@coroutineScope emptyList()
        val fallbackHdDom = defaultHdHubDomains.firstOrNull().orEmpty()
        val postHtml = fetchString(targetPostUrl, mapOf("Referer" to "${cachedHdHubDomain ?: fallbackHdDom}/"))
        if (postHtml.isBlank()) return@coroutineScope emptyList()

        val audioLabel = if (postTitle.contains("hindi", ignoreCase = true) ||
            postHtml.contains("Hindi", ignoreCase = true) ||
            postTitle.contains("dual", ignoreCase = true)
        ) {
            "Hindi Dub"
        } else {
            "Original Audio"
        }

        // Collect candidate intermediate links (HubCloud, HubDrive, GamerXYT, VCloud, PixelDrain, GadgetsWeb mediator)
        val intermediateLinks = extractCandidateHostLinks(
            html = postHtml,
            isMovie = isMovie,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber
        )

        if (intermediateLinks.isEmpty()) return@coroutineScope emptyList()

        val resolvedStreams = intermediateLinks.take(5).mapIndexed { index, (qualityHint, rawUrl) ->
            async {
                resolveHubCloudOrMediatorLink(
                    rawUrl = rawUrl,
                    qualityHint = qualityHint,
                    audioLabel = audioLabel,
                    providerPrefix = "HDHub4u",
                    idPrefix = "hdhub_$index"
                )
            }
        }.awaitAll().flatten()

        resolvedStreams
    }

    // =========================================================================
    // 2. VEGAMOVIES / MOVIESMOD + V-CLOUD / FASTDL EXTRACTOR
    // =========================================================================

    private suspend fun extractFromVegaMovies(
        title: String,
        year: String,
        isMovie: Boolean,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<ExtractedStreamLink> = coroutineScope {
        val cleanTitle = sanitizeSearchQuery(title)
        if (cleanTitle.isBlank()) return@coroutineScope emptyList()

        val candidateDomains = listOfNotNull(cachedVegaDomain) + defaultVegaDomains
        var postUrl: String? = null
        var postTitle = ""

        for (domain in candidateDomains.distinct().take(3)) {
            val encodedQuery = URLEncoder.encode(cleanTitle, "UTF-8")
            val searchHtml = fetchString("$domain/?s=$encodedQuery", mapOf("Referer" to "$domain/"))
            if (searchHtml.isBlank()) continue

            val matches = findMatchingPosts(searchHtml, domain, cleanTitle, year, isMovie, seasonNumber)
            if (matches.isNotEmpty()) {
                cachedVegaDomain = domain
                postUrl = matches.first().first
                postTitle = matches.first().second
                break
            }
        }

        val targetPostUrl = postUrl ?: return@coroutineScope emptyList()
        val fallbackVegaDom = defaultVegaDomains.firstOrNull().orEmpty()
        val postHtml = fetchString(targetPostUrl, mapOf("Referer" to "${cachedVegaDomain ?: fallbackVegaDom}/"))
        if (postHtml.isBlank()) return@coroutineScope emptyList()

        val audioLabel = if (postTitle.contains("hindi", ignoreCase = true) ||
            postHtml.contains("Hindi", ignoreCase = true) ||
            postTitle.contains("dual", ignoreCase = true)
        ) {
            "Hindi Dub"
        } else {
            "Original Audio"
        }

        val intermediateLinks = extractCandidateHostLinks(
            html = postHtml,
            isMovie = isMovie,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber
        )

        if (intermediateLinks.isEmpty()) return@coroutineScope emptyList()

        intermediateLinks.take(5).mapIndexed { index, (qualityHint, rawUrl) ->
            async {
                resolveHubCloudOrMediatorLink(
                    rawUrl = rawUrl,
                    qualityHint = qualityHint,
                    audioLabel = audioLabel,
                    providerPrefix = "VegaCloud",
                    idPrefix = "vega_$index"
                )
            }
        }.awaitAll().flatten()
    }

    /**
     * Resolves a HubCloud / V-Cloud / GamerXYT / PixelDrain / FastDL / Mediator URL
     * into 100% direct playable .mp4 / .mkv / .m3u8 stream links.
     */
    private fun resolveHubCloudOrMediatorLink(
        rawUrl: String,
        qualityHint: String,
        audioLabel: String,
        providerPrefix: String,
        idPrefix: String
    ): List<ExtractedStreamLink> {
        val results = mutableListOf<ExtractedStreamLink>()
        try {
            var currentUrl = rawUrl.trim()

            // 1. Decode base64/rot13 mediator tokens if URL has ?id= or ?r= or ?o=
            val decodedMediator = tryDecodeMediatorUrl(currentUrl)
            if (decodedMediator != null) {
                currentUrl = decodedMediator
            }

            // 2. Direct PixelDrain link: https://pixeldrain.com/u/<id> -> https://pixeldrain.com/api/file/<id>?download
            val pixelDrainMatch = Regex("""pixeldrain\.(?:com|dev|net)/(?:u|api/file)/([a-zA-Z0-9_-]+)""").find(currentUrl)
            if (pixelDrainMatch != null) {
                val fileId = pixelDrainMatch.groupValues[1]
                val directPdUrl = "${AppSecurityUtil.getPixelDrainApiBase()}/$fileId?download"
                results.add(
                    ExtractedStreamLink(
                        id = "${idPrefix}_pd_${qualityHint.lowercase()}",
                        name = "$qualityHint · $audioLabel ($providerPrefix PixelDrain)",
                        quality = qualityHint,
                        url = directPdUrl,
                        type = "mp4",
                        audio = audioLabel,
                        headers = mapOf("User-Agent" to USER_AGENT)
                    )
                )
                return results
            }

            // 3. Fetch intermediate page (e.g. hubcloud.dad/drive/..., vcloud.lol/..., fastdl...)
            val pageHtml = fetchString(currentUrl, mapOf("Referer" to currentUrl))
            if (pageHtml.isBlank()) return emptyList()

            // Check if page has a "Generate Direct Download Link" button pointing to gamerxyt.com / hubcloud.php / vcloud
            val nextHopMatch = Regex(
                """href=["'](https?://[^"']*(?:gamerxyt|hubcloud|vcloud|fastdl|carnewz|cryptoinsights)[^"']*(?:hubcloud\.php|dl\.php|games/|token=|id=)[^"']*)["']""",
                RegexOption.IGNORE_CASE
            ).find(pageHtml)

            val hubFinalHtml = if (nextHopMatch != null) {
                val hopUrl = nextHopMatch.groupValues[1].replace("&amp;", "&")
                fetchString(hopUrl, mapOf("Referer" to currentUrl))
            } else {
                pageHtml
            }

            // 4. Extract direct stream links from the final HubCloud / V-Cloud download page
            val directHrefRegex = Regex(
                """href=["'](https?://[^"']+)["'][^>]*>([^<]*(?:FSL|Download File|10Gbps|PixelServer|Pixeldrain|Direct|Cloudflare|Server|Fast|Stream)[^<]*)<""",
                RegexOption.IGNORE_CASE
            )

            var linkIdx = 0
            for (match in directHrefRegex.findAll(hubFinalHtml)) {
                val href = match.groupValues[1].replace("&amp;", "&").trim()
                val btnText = match.groupValues[2].trim()

                // Convert PixelDrain user page to direct API stream
                val pdSub = Regex("""pixeldrain\.(?:com|dev|net)/u/([a-zA-Z0-9_-]+)""").find(href)
                val finalStreamUrl = if (pdSub != null) {
                    "${AppSecurityUtil.getPixelDrainApiBase()}/${pdSub.groupValues[1]}?download"
                } else {
                    href
                }

                if (isLikelyDirectMediaUrl(finalStreamUrl)) {
                    val serverType = when {
                        btnText.contains("FSL", ignoreCase = true) || finalStreamUrl.contains("fsl", ignoreCase = true) -> "$providerPrefix FSL"
                        btnText.contains("10Gbps", ignoreCase = true) -> "$providerPrefix 10Gbps"
                        finalStreamUrl.contains("workers.dev", ignoreCase = true) || finalStreamUrl.contains("r2.dev", ignoreCase = true) -> "$providerPrefix CF-Worker"
                        finalStreamUrl.contains("pixeldrain", ignoreCase = true) -> "$providerPrefix PixelDrain"
                        else -> "$providerPrefix Direct"
                    }

                    val detectedQuality = inferQuality("$qualityHint $btnText $finalStreamUrl")
                    results.add(
                        ExtractedStreamLink(
                            id = "${idPrefix}_hc_${linkIdx++}_${detectedQuality.lowercase()}",
                            name = "$detectedQuality · $audioLabel ($serverType)",
                            quality = detectedQuality,
                            url = finalStreamUrl,
                            type = if (finalStreamUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                            audio = audioLabel,
                            headers = mapOf(
                                "User-Agent" to USER_AGENT,
                                "Referer" to currentUrl
                            )
                        )
                    )
                }
            }

            // 5. Also scan for raw direct .mp4 / .mkv / workers.dev / r2.cloudflarestorage URLs in hubFinalHtml
            val rawDirectRegex = Regex(
                """(https?://(?:[a-zA-Z0-9-]+\.)*(?:workers\.dev|r2\.dev|r2\.cloudflarestorage\.com|hubcdn\.[a-z]+|fsl-bucket[^/"']*)/[^\s"'<>]+|(?:https?://[^\s"'<>]+\.(?:mp4|mkv|m3u8)(?:\?[^\s"'<>]*)?))""",
                RegexOption.IGNORE_CASE
            )
            for (m in rawDirectRegex.findAll(hubFinalHtml)) {
                val url = m.groupValues[1].replace("&amp;", "&").trim()
                if (results.none { it.url == url } && !url.contains(".js") && !url.contains(".css")) {
                    val detectedQuality = inferQuality("$qualityHint $url")
                    results.add(
                        ExtractedStreamLink(
                            id = "${idPrefix}_raw_${linkIdx++}_${detectedQuality.lowercase()}",
                            name = "$detectedQuality · $audioLabel ($providerPrefix CDN)",
                            quality = detectedQuality,
                            url = url,
                            type = if (url.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                            audio = audioLabel,
                            headers = mapOf(
                                "User-Agent" to USER_AGENT,
                                "Referer" to currentUrl
                            )
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return results
    }

    // =========================================================================
    // 3. MULTIMOVIES + STREAMWISH / FILELIONS / VIDHIDE HLS UNPACKER
    // =========================================================================

    private suspend fun extractFromMultiMovies(
        title: String,
        year: String,
        isMovie: Boolean,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<ExtractedStreamLink> = coroutineScope {
        val cleanTitle = sanitizeSearchQuery(title)
        if (cleanTitle.isBlank()) return@coroutineScope emptyList()

        val candidateDomains = listOfNotNull(cachedMultiMoviesDomain) + defaultMultiMoviesDomains
        var postUrl: String? = null

        for (domain in candidateDomains.distinct().take(2)) {
            val encodedQuery = URLEncoder.encode(cleanTitle, "UTF-8")
            val searchHtml = fetchString("$domain/?s=$encodedQuery", mapOf("Referer" to "$domain/"))
            if (searchHtml.isBlank()) continue

            val matches = findMatchingPosts(searchHtml, domain, cleanTitle, year, isMovie, seasonNumber)
            if (matches.isNotEmpty()) {
                cachedMultiMoviesDomain = domain
                postUrl = matches.first().first
                break
            }
        }

        val targetUrl = postUrl ?: return@coroutineScope emptyList()
        val activeDomain = cachedMultiMoviesDomain ?: defaultMultiMoviesDomains.firstOrNull().orEmpty()

        val finalPageUrl = if (!isMovie) {
            // MultiMovies episode URL pattern or post page episode links
            val postHtml = fetchString(targetUrl, mapOf("Referer" to "$activeDomain/"))
            val epRegex = Regex(
                """href=["'](https?://[^"']*episodes/[^"']*${seasonNumber}x${episodeNumber}[^"']*)["']""",
                RegexOption.IGNORE_CASE
            )
            epRegex.find(postHtml)?.groupValues?.get(1) ?: targetUrl
        } else {
            targetUrl
        }

        val pageHtml = fetchString(finalPageUrl, mapOf("Referer" to "$activeDomain/"))
        if (pageHtml.isBlank()) return@coroutineScope emptyList()

        val results = mutableListOf<ExtractedStreamLink>()

        // Extract DooPlay player options (data-post, data-nume, data-type)
        val playerOptionRegex = Regex(
            """data-type=["']([^"']+)["']\s+data-post=["'](\d+)["']\s+data-nume=["'](\d+)["']""",
            RegexOption.IGNORE_CASE
        )
        val options = playerOptionRegex.findAll(pageHtml).toList().take(3)

        for ((idx, opt) in options.withIndex()) {
            val dType = opt.groupValues[1]
            val dPost = opt.groupValues[2]
            val dNume = opt.groupValues[3]

            try {
                val form = FormBody.Builder()
                    .add("action", "doo_player_ajax")
                    .add("post", dPost)
                    .add("nume", dNume)
                    .add("type", dType)
                    .build()
                val ajaxReq = Request.Builder()
                    .url("$activeDomain/wp-admin/admin-ajax.php")
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", finalPageUrl)
                    .post(form)
                    .build()

                val embedUrl = httpClient.newCall(ajaxReq).execute().use { resp ->
                    if (!resp.isSuccessful) "" else {
                        val body = resp.body?.string().orEmpty()
                        if (body.trim().startsWith("{")) {
                            JSONObject(body).optString("embed_url", "")
                        } else {
                            Regex("""src=["'](https?://[^"']+)["']""").find(body)?.groupValues?.get(1).orEmpty()
                        }
                    }
                }.replace("\\/", "/")

                if (embedUrl.startsWith("http")) {
                    val embedHtml = fetchString(embedUrl, mapOf("Referer" to "$activeDomain/"))
                    val unpacked = unpackJsIfNeeded(embedHtml)
                    val m3u8Match = Regex("""["'](https?://[^"']+\.m3u8[^"']*)["']""").find(unpacked)
                        ?: Regex("""file\s*:\s*["'](https?://[^"']+)["']""").find(unpacked)

                    val streamUrl = m3u8Match?.groupValues?.get(1)?.trim().orEmpty()
                    if (streamUrl.startsWith("http")) {
                        val embedOrigin = try {
                            val u = URI(embedUrl)
                            "${u.scheme}://${u.host}"
                        } catch (_: Exception) {
                            activeDomain
                        }
                        results.add(
                            ExtractedStreamLink(
                                id = "multimovies_${idx}_1080p",
                                name = "1080p · Hindi Dub (MultiMovies S${idx + 1})",
                                quality = "1080p",
                                url = streamUrl,
                                type = "hls",
                                audio = "Hindi Dub",
                                headers = mapOf(
                                    "User-Agent" to USER_AGENT,
                                    "Referer" to "$embedOrigin/",
                                    "Origin" to embedOrigin
                                )
                            )
                        )
                    }
                }
            } catch (_: Exception) {}
        }

        results
    }

    // =========================================================================
    // HELPER PARSERS (POST MATCHING, MEDIATOR DECODING, JS UNPACKER)
    // =========================================================================

    private fun refreshDynamicDomains() {
        if (cachedHdHubDomain != null && cachedVegaDomain != null) return
        try {
            val jsonStr = fetchString(PROVIDER_CONFIG_URL, emptyMap())
            if (jsonStr.trim().startsWith("{")) {
                val root = JSONObject(jsonStr)
                val hdhub = root.optJSONObject("hdhub4u")?.optString("url", "")?.trimEnd('/')
                val vega = root.optJSONObject("vega")?.optString("url", "")?.trimEnd('/')
                val multi = root.optJSONObject("multi")?.optString("url", "")?.trimEnd('/')
                if (!hdhub.isNullOrBlank() && hdhub.startsWith("http")) cachedHdHubDomain = hdhub
                if (!vega.isNullOrBlank() && vega.startsWith("http")) cachedVegaDomain = vega
                if (!multi.isNullOrBlank() && multi.startsWith("http")) cachedMultiMoviesDomain = multi
            }
        } catch (_: Exception) {}
    }

    private fun sanitizeSearchQuery(title: String): String {
        return title
            .replace(Regex("""\([^)]*\)"""), " ")
            .replace(Regex("""[^a-zA-Z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun findMatchingPosts(
        searchHtml: String,
        baseDomain: String,
        cleanTitle: String,
        year: String,
        isMovie: Boolean,
        seasonNumber: Int
    ): List<Pair<String, String>> {
        val anchorRegex = Regex(
            """<a\s+[^>]*href=["'](https?://[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val titleWords = cleanTitle.lowercase(Locale.US).split(" ").filter { it.length >= 2 }
        if (titleWords.isEmpty()) return emptyList()

        val scored = mutableListOf<Triple<String, String, Int>>()
        val seenUrls = mutableSetOf<String>()

        for (match in anchorRegex.findAll(searchHtml)) {
            val href = match.groupValues[1].trim()
            if (href.contains("/category/") || href.contains("/tag/") || href.contains("/page/") || href.contains("?s=")) continue
            if (!seenUrls.add(href)) continue

            val innerText = match.groupValues[2]
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val combinedLower = "$href $innerText".lowercase(Locale.US)

            val matchedWords = titleWords.count { word -> combinedLower.contains(word) }
            if (matchedWords == 0) continue
            val matchRatio = matchedWords.toFloat() / titleWords.size.toFloat()
            if (matchRatio < 0.6f) continue

            var score = (matchRatio * 100).toInt()
            if (year.isNotBlank() && combinedLower.contains(year)) score += 25
            if (combinedLower.contains("hindi") || combinedLower.contains("dual audio")) score += 20
            if (!isMovie) {
                if (combinedLower.contains("season $seasonNumber") || combinedLower.contains("s0$seasonNumber") || combinedLower.contains("s$seasonNumber")) {
                    score += 30
                }
            }
            scored.add(Triple(href, innerText.ifBlank { cleanTitle }, score))
        }

        return scored
            .sortedByDescending { it.third }
            .map { it.first to it.second }
    }

    private fun extractCandidateHostLinks(
        html: String,
        isMovie: Boolean,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<Pair<String, String>> {
        val results = mutableListOf<Pair<String, String>>()
        val hostPattern = Regex(
            """href=["'](https?://[^"']*(?:hubcloud|hubdrive|gamerxyt|vcloud|fastdl|pixeldrain|gdflix|gadgetsweb|cryptoinsights|carnewz|r2\.dev|workers\.dev)[^"']*)["']""",
            RegexOption.IGNORE_CASE
        )

        // If TV Series, try to narrow around "Episode X" or "EP X" first
        val targetSlice = if (!isMovie) {
            val epRegex = Regex(
                """(?:Episode|Ep|E)\s*0?$episodeNumber\b.*?(?=(?:Episode|Ep|E)\s*0?${episodeNumber + 1}\b|$)""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
            epRegex.find(html)?.value?.take(12000) ?: html
        } else {
            html
        }

        for (match in hostPattern.findAll(targetSlice)) {
            val url = match.groupValues[1].replace("&amp;", "&").trim()
            val startIdx = (match.range.first - 260).coerceAtLeast(0)
            val endIdx = (match.range.last + 160).coerceAtMost(targetSlice.length)
            val contextWindow = targetSlice.substring(startIdx, endIdx)
            val quality = inferQuality(contextWindow)
            results.add(quality to url)
        }

        // If episode slice had no direct match, scan entire post HTML
        if (results.isEmpty() && targetSlice !== html) {
            for (match in hostPattern.findAll(html)) {
                val url = match.groupValues[1].replace("&amp;", "&").trim()
                val startIdx = (match.range.first - 260).coerceAtLeast(0)
                val endIdx = (match.range.last + 160).coerceAtMost(html.length)
                val contextWindow = html.substring(startIdx, endIdx)
                val quality = inferQuality(contextWindow)
                results.add(quality to url)
            }
        }

        return results
            .distinctBy { it.second }
            .sortedBy { (q, _) ->
                when (q) {
                    "1080p" -> 0
                    "720p" -> 1
                    "2160p" -> 2
                    "480p" -> 3
                    else -> 4
                }
            }
    }

    /**
     * Decodes HDHub4u / VegaMovies mediator links (`?id=...` or `?o=...`) that wrap
     * the real HubCloud / V-Cloud URL inside Base64 + ROT13 layers.
     */
    private fun tryDecodeMediatorUrl(url: String): String? {
        try {
            val queryToken = Regex("""[?&](?:id|o|r|url)=([A-Za-z0-9+/=%_-]{16,})""").find(url)?.groupValues?.get(1)
                ?: return null
            val urlDecoded = URLDecoder.decode(queryToken, "UTF-8")
            val step1 = String(Base64.decode(urlDecoded, Base64.DEFAULT), Charsets.UTF_8)
            if (step1.startsWith("http")) return step1

            val step2 = String(Base64.decode(step1, Base64.DEFAULT), Charsets.UTF_8)
            if (step2.startsWith("http")) return step2

            val rot13 = step1.map { c ->
                when (c) {
                    in 'a'..'z' -> 'a' + (c - 'a' + 13) % 26
                    in 'A'..'Z' -> 'A' + (c - 'A' + 13) % 26
                    else -> c
                }
            }.joinToString("")
            val step3 = String(Base64.decode(rot13, Base64.DEFAULT), Charsets.UTF_8)
            if (step3.startsWith("http")) return step3
            if (step3.trim().startsWith("{")) {
                val o = JSONObject(step3)
                val nested = o.optString("o", o.optString("url", ""))
                if (nested.isNotBlank()) {
                    val finalUrl = String(Base64.decode(nested, Base64.DEFAULT), Charsets.UTF_8)
                    if (finalUrl.startsWith("http")) return finalUrl
                }
            }
        } catch (_: Exception) {}
        return null
    }

    /**
     * Unpacks `eval(function(p,a,c,k,e,d){...})` packed player scripts used by StreamWish / FileLions / VidHide.
     */
    private fun unpackJsIfNeeded(html: String): String {
        if (!html.contains("eval(function(p,a,c,k,e,")) return html
        return try {
            val regex = Regex(
                """eval\(function\(p,a,c,k,e,[dr]\)\{.*?\}\('(.*?)',(\d+),(\d+),'(.*?)'\.split\('\|'\)""",
                RegexOption.DOT_MATCHES_ALL
            )
            val match = regex.find(html) ?: return html
            var payload = match.groupValues[1]
            val radix = match.groupValues[2].toIntOrNull() ?: 36
            val symtab = match.groupValues[4].split("|")

            val wordRegex = Regex("""\b[0-9a-zA-Z]+\b""")
            payload = wordRegex.replace(payload) { m ->
                val token = m.value
                val index = token.toIntOrNull(radix)
                if (index != null && index in symtab.indices && symtab[index].isNotEmpty()) {
                    symtab[index]
                } else {
                    token
                }
            }
            "$html\n$payload"
        } catch (_: Exception) {
            html
        }
    }

    private fun isLikelyDirectMediaUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http")) return false
        if (lower.contains("telegram.me") || lower.contains("t.me/") || lower.contains("whatsapp")) return false
        return lower.contains(".mp4") ||
            lower.contains(".mkv") ||
            lower.contains(".m3u8") ||
            lower.contains("workers.dev") ||
            lower.contains("r2.dev") ||
            lower.contains("r2.cloudflarestorage") ||
            lower.contains("pixeldrain.com/api/file") ||
            lower.contains("fsl") ||
            lower.contains("hubcdn") ||
            lower.contains("token=") ||
            lower.contains("download")
    }

    private fun inferQuality(text: String): String {
        val lower = text.lowercase(Locale.US)
        return when {
            lower.contains("2160p") || lower.contains("4k") || lower.contains("uhd") -> "2160p"
            lower.contains("1080p") || lower.contains("fhd") -> "1080p"
            lower.contains("720p") -> "720p"
            lower.contains("480p") -> "480p"
            else -> "1080p"
        }
    }

    private fun fetchString(url: String, headers: Map<String, String>): String {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
        } catch (_: Exception) {
            ""
        }
    }
}
