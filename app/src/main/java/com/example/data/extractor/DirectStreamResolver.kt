package com.example.data.extractor

import android.content.Context
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

object DirectStreamResolver {

    private const val CACHE_TTL_MS = 15L * 60L * 1000L // 15 minutes RAM cache

    private data class CachedResolveEntry(
        val timestampMs: Long,
        val result: ExtractResult
    )

    private val memoryCache = ConcurrentHashMap<String, CachedResolveEntry>()
    private val inFlightJobs = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<ExtractResult?>>()
    private val resolverScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    data class LiveEnrichmentEvent(
        val tmdbId: Int,
        val isMovie: Boolean,
        val seasonNumber: Int,
        val episodeNumber: Int,
        val result: ExtractResult
    )

    private val _liveEnrichedStreams = kotlinx.coroutines.flow.MutableSharedFlow<LiveEnrichmentEvent>(
        replay = 0,
        extraBufferCapacity = 8
    )
    val liveEnrichedStreams: kotlinx.coroutines.flow.SharedFlow<LiveEnrichmentEvent> = _liveEnrichedStreams

    private fun buildCacheKey(
        tmdbId: Int,
        imdbId: String,
        anilistId: Int?,
        isMovie: Boolean,
        isAnime: Boolean,
        seasonNumber: Int,
        episodeNumber: Int,
        preferredAudio: String
    ): String = buildString {
        append(if (isAnime) "anime" else if (isMovie) "movie" else "tv")
        append("_").append(tmdbId)
        append("_").append(imdbId)
        append("_").append(anilistId ?: 0)
        append("_s").append(seasonNumber).append("e").append(episodeNumber)
        append("_").append(preferredAudio.lowercase())
    }

    /**
     * Silent background pre-fetch called when the user opens AnimeDetailsScreen or switches Season,
     * warming the 15-minute RAM cache so tapping Play starts in 0ms.
     */
    /**
     * Disconnected: Streaming uses MovieBoxStreamBridge directly with zero legacy scraper prefetch calls.
     */
    @Suppress("UNUSED_PARAMETER")
    fun prefetch(
        context: Context,
        tmdbId: Int,
        imdbId: String = "",
        anilistId: Int? = null,
        title: String = "",
        year: String = "",
        isMovie: Boolean,
        isAnime: Boolean = false,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        preferredAudio: String = "hi"
    ) {
        // Intentionally disconnected.
    }

    suspend fun resolve(
        context: Context,
        tmdbId: Int,
        imdbId: String = "",
        anilistId: Int? = null,
        title: String = "",
        year: String = "",
        isMovie: Boolean,
        isAnime: Boolean = false,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        preferredAudio: String = "hi",
        candidateEmbedUrl: String? = null,
        onStatusUpdate: ((String) -> Unit)? = null
    ): ExtractResult? = withContext(Dispatchers.IO) {
        val trimmedEmbed = candidateEmbedUrl?.trim().orEmpty()

        // Fast-path: If candidateEmbedUrl is already a direct .m3u8 or .mp4 stream URL
        if (trimmedEmbed.startsWith("http") &&
            (trimmedEmbed.contains(".m3u8", ignoreCase = true) ||
                (trimmedEmbed.contains(".mp4", ignoreCase = true) && !trimmedEmbed.contains("/embed", ignoreCase = true)))
        ) {
            val hdrs = mutableMapOf(
                "User-Agent" to "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
                "Referer" to trimmedEmbed
            )
            val directLink = ExtractedStreamLink(
                id = "direct_fast_0",
                name = "1080p · Original Audio",
                quality = CoreBetaExtractor.inferQualityFromUrl(trimmedEmbed),
                url = trimmedEmbed,
                type = if (trimmedEmbed.contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                audio = "Hindi Dub",
                headers = hdrs
            )
            return@withContext ExtractResult(
                url = trimmedEmbed,
                headers = hdrs,
                streamLinks = listOf(directLink),
                downloadLinks = listOf(directLink),
                sourceName = "Direct HD"
            )
        }

        // 1. Check 15-Minute Android RAM Cache first (0ms instant hit for Player <-> Pre-fetched Details)
        val cacheKey = buildCacheKey(
            tmdbId = tmdbId,
            imdbId = imdbId,
            anilistId = anilistId,
            isMovie = isMovie,
            isAnime = isAnime,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            preferredAudio = preferredAudio
        )

        val now = System.currentTimeMillis()
        memoryCache[cacheKey]?.let { cached ->
            if (now - cached.timestampMs < CACHE_TTL_MS && cached.result.streamLinks.isNotEmpty()) {
                return@withContext cached.result
            } else {
                memoryCache.remove(cacheKey)
            }
        }

        // 2. Join existing in-flight pre-fetch job if already running for this title/episode
        inFlightJobs[cacheKey]?.let { existingJob ->
            if (existingJob.isActive) {
                onStatusUpdate?.invoke("⚡ Locking Pre-Fetched HD Stream...")
                val joined = try {
                    existingJob.await()
                } catch (_: Exception) {
                    null
                }
                if (joined != null && joined.streamLinks.isNotEmpty()) {
                    return@withContext joined
                }
            }
        }

        val appCtx = context.applicationContext
        val newJob = resolverScope.async {
            performParallelResolve(
                context = appCtx,
                cacheKey = cacheKey,
                tmdbId = tmdbId,
                imdbId = imdbId,
                anilistId = anilistId,
                title = title,
                year = year,
                isMovie = isMovie,
                isAnime = isAnime,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                preferredAudio = preferredAudio,
                trimmedEmbed = trimmedEmbed,
                onStatusUpdate = onStatusUpdate
            )
        }
        inFlightJobs[cacheKey] = newJob
        try {
            newJob.await()
        } finally {
            inFlightJobs.remove(cacheKey, newJob)
        }
    }

    private suspend fun performParallelResolve(
        context: Context,
        cacheKey: String,
        tmdbId: Int,
        imdbId: String,
        anilistId: Int?,
        title: String,
        year: String,
        isMovie: Boolean,
        isAnime: Boolean,
        seasonNumber: Int,
        episodeNumber: Int,
        preferredAudio: String,
        trimmedEmbed: String,
        onStatusUpdate: ((String) -> Unit)?
    ): ExtractResult? = coroutineScope {
        onStatusUpdate?.invoke("⚡ Preparing Best Direct HD Stream...")

        val fastWinner = kotlinx.coroutines.CompletableDeferred<ExtractResult?>()

        // Track B0: CoreBeta Fast Fallback (S39/S31/S42 — ~300ms 720p/1080p backup)
        // Launched in parallel, but does NOT hijack fastWinner ahead of HDHub 1080p/2160p unless HD takes >1.65s
        val way2MoviesJob = async {
            if (!isAnime && tmdbId > 0) {
                withTimeoutOrNull(3600L) {
                    CoreBetaExtractor.extractStreams(
                        tmdbId = tmdbId,
                        isMovie = isMovie,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        preferredAudio = preferredAudio
                    )
                }
            } else {
                null
            }
        }

        // Track B: CoreDelta Direct Extractor launched at t=0ms (for Anime titles)
        val justAnimeJob = async {
            if (isAnime || (anilistId != null && anilistId in 1..9_999_999)) {
                val jaRes = withTimeoutOrNull(5500L) {
                    CoreDeltaExtractor.extractStreams(
                        anilistId = anilistId,
                        title = title,
                        episodeNumber = episodeNumber,
                        preferredAudio = preferredAudio
                    )
                }
                if (jaRes != null && jaRes.streamLinks.isNotEmpty()) {
                    val built = buildFinalExtractResult(
                        rawLinks = jaRes.streamLinks,
                        rawSubs = jaRes.subtitles,
                        isAnime = isAnime,
                        preferredAudio = preferredAudio,
                        introSkip = jaRes.introSkip,
                        outroSkip = jaRes.outroSkip
                    )
                    if (built != null) {
                        fastWinner.complete(built)
                    }
                }
                jaRes
            } else {
                null
            }
        }

        // Track C: Fast IMDb Resolution (~150ms) -> Parallel HDHub Direct API (True 1080p & 2160p 4K) + Pengu (1080p Hindi/Eng)
        val imdbDeferred = async {
            withTimeoutOrNull(2400L) {
                CoreAlphaExtractor.resolveImdbId(
                    context = context,
                    tmdbId = tmdbId,
                    isMovie = isMovie,
                    knownImdbId = imdbId,
                    title = title,
                    year = year
                )
            }.orEmpty()
        }

        val fastImdbApisJob = async {
            val resolvedImdb = imdbDeferred.await()
            if (!resolvedImdb.startsWith("tt")) return@async null

            val firstHdSignal = kotlinx.coroutines.CompletableDeferred<Unit>()

            val hdHubDirectJob = async {
                val links = withTimeoutOrNull(3800L) {
                    CoreGammaExtractor.fetchHdHubDirectApi(
                        imdbId = resolvedImdb,
                        isMovie = isMovie,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber
                    )
                }.orEmpty()
                if (links.isNotEmpty()) firstHdSignal.complete(Unit)
                links
            }

            val penguJob = async {
                // Pengu excels on Hollywood movies (~1.3s 1080p Hindi/Eng); cap timeout to 2.6s so TV never stalls
                val timeoutMs = if (isMovie) 2800L else 2200L
                val links = withTimeoutOrNull(timeoutMs) {
                    CoreAlphaExtractor.fetchPenguMovieBoxStreams(
                        imdbId = resolvedImdb,
                        isMovie = isMovie,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber
                    )
                }.orEmpty()
                if (links.isNotEmpty()) firstHdSignal.complete(Unit)
                links
            }

            val bothDoneWatcher = async {
                hdHubDirectJob.await()
                penguJob.await()
                firstHdSignal.complete(Unit)
            }

            // Wait until HDHub Direct API (1080p/2160p) or Pengu (1080p) responds first
            firstHdSignal.await()
            bothDoneWatcher.cancel()

            // Brief 280ms grace window so sibling HD source & CoreBeta join the very first quality/server list
            val hdLinks = if (hdHubDirectJob.isCompleted) {
                hdHubDirectJob.await()
            } else {
                withTimeoutOrNull(350L) { hdHubDirectJob.await() }.orEmpty()
            }
            val pgLinks = if (penguJob.isCompleted) {
                penguJob.await()
            } else {
                withTimeoutOrNull(250L) { penguJob.await() }.orEmpty()
            }
            val w2mRes = if (way2MoviesJob.isCompleted) {
                way2MoviesJob.await()
            } else {
                withTimeoutOrNull(180L) { way2MoviesJob.await() }
            }
            val w2mLinks = w2mRes?.streamLinks.orEmpty()
            val w2mSubs = w2mRes?.subtitles.orEmpty()

            val mergedFastLinks = if (isAnime) (pgLinks + hdLinks) else (hdLinks + pgLinks + w2mLinks)
            if (mergedFastLinks.isNotEmpty()) {
                val built = buildFinalExtractResult(
                    rawLinks = mergedFastLinks,
                    rawSubs = w2mSubs,
                    isAnime = isAnime,
                    preferredAudio = preferredAudio,
                    introSkip = null,
                    outroSkip = null
                )
                if (built != null) {
                    fastWinner.complete(built)
                    // Background enrich RAM cache + push live to active Player Server/Quality Switcher!
                    resolverScope.async {
                        try {
                            val fullHd = hdHubDirectJob.await()
                            val fullPg = penguJob.await()
                            val fullW2mRes = way2MoviesJob.await()
                            val fullW2m = fullW2mRes?.streamLinks.orEmpty()
                            val fullSubs = fullW2mRes?.subtitles.orEmpty()
                            val fullLinks = if (isAnime) (fullPg + fullHd) else (fullHd + fullPg + fullW2m)
                            if (fullLinks.isNotEmpty()) {
                                buildFinalExtractResult(
                                    rawLinks = fullLinks,
                                    rawSubs = fullSubs,
                                    isAnime = isAnime,
                                    preferredAudio = preferredAudio,
                                    introSkip = null,
                                    outroSkip = null
                                )?.let { enriched ->
                                    cacheResult(cacheKey, enriched)
                                    _liveEnrichedStreams.tryEmit(
                                        LiveEnrichmentEvent(
                                            tmdbId = tmdbId,
                                            isMovie = isMovie,
                                            seasonNumber = seasonNumber,
                                            episodeNumber = episodeNumber,
                                            result = enriched
                                        )
                                    )
                                }
                            }
                        } catch (_: Exception) {}
                    }
                    return@async built
                }
            }
            null
        }

        // Smart Quality-First Fallback Timer:
        // If HDHub (1080p/2160p) + Pengu haven't finished within 1.75s, promote CoreBeta (Fast 720p) immediately
        // so playback NEVER stalls — and when HDHub/Pengu finish a moment later, push 1080p/4K live into the switcher!
        val fastFallbackTimerJob = async {
            if (!isAnime) {
                kotlinx.coroutines.delay(1750L)
                if (!fastWinner.isCompleted) {
                    val w2mRes = if (way2MoviesJob.isCompleted) way2MoviesJob.await() else withTimeoutOrNull(450L) { way2MoviesJob.await() }
                    if (w2mRes != null && w2mRes.streamLinks.isNotEmpty()) {
                        buildFinalExtractResult(
                            rawLinks = w2mRes.streamLinks,
                            rawSubs = w2mRes.subtitles,
                            isAnime = false,
                            preferredAudio = preferredAudio,
                            introSkip = null,
                            outroSkip = null
                        )?.let { fastWinner.complete(it) }
                    }
                }
            }
        }

        // Watcher: if all fast tracks finish without completing fastWinner, unblock fastWinner
        val fastWatcherJob = async {
            val cRes = fastImdbApisJob.await()
            val w2mRes = way2MoviesJob.await()
            val jRes = justAnimeJob.await()
            val fallbackFast = cRes ?: w2mRes?.let {
                buildFinalExtractResult(
                    rawLinks = it.streamLinks,
                    rawSubs = it.subtitles,
                    isAnime = isAnime,
                    preferredAudio = preferredAudio,
                    introSkip = null,
                    outroSkip = null
                )
            } ?: jRes?.let {
                buildFinalExtractResult(
                    rawLinks = it.streamLinks,
                    rawSubs = it.subtitles,
                    isAnime = isAnime,
                    preferredAudio = preferredAudio,
                    introSkip = it.introSkip,
                    outroSkip = it.outroSkip
                )
            }
            fastWinner.complete(fallbackFast)
        }

        // Wait for the Quality-First winning stream!
        val winningFastResult = fastWinner.await()
        fastWatcherJob.cancel()
        fastFallbackTimerJob.cancel()

        if (winningFastResult != null && winningFastResult.streamLinks.isNotEmpty()) {
            cacheResult(cacheKey, winningFastResult)
            // Enrich cache & push newly arrived 1080p/2160p/720p links live to the Player's Server/Quality list
            resolverScope.async {
                try {
                    val fullW2m = way2MoviesJob.await()?.streamLinks.orEmpty()
                    val imdbRes = fastImdbApisJob.await()
                    val extraLinks = (imdbRes?.streamLinks.orEmpty()) + (imdbRes?.downloadLinks.orEmpty()) + fullW2m
                    val mergedAll = (winningFastResult.streamLinks + extraLinks).distinctBy { it.url }
                    if (mergedAll.size > winningFastResult.streamLinks.size) {
                        buildFinalExtractResult(
                            rawLinks = mergedAll,
                            rawSubs = winningFastResult.subtitleTracks + (imdbRes?.subtitleTracks.orEmpty()),
                            isAnime = isAnime,
                            preferredAudio = preferredAudio,
                            introSkip = winningFastResult.introSkip,
                            outroSkip = winningFastResult.outroSkip
                        )?.let { enriched ->
                            cacheResult(cacheKey, enriched)
                            _liveEnrichedStreams.tryEmit(
                                LiveEnrichmentEvent(
                                    tmdbId = tmdbId,
                                    isMovie = isMovie,
                                    seasonNumber = seasonNumber,
                                    episodeNumber = episodeNumber,
                                    result = enriched
                                )
                            )
                        }
                    }
                } catch (_: Exception) {}
            }
            return@coroutineScope winningFastResult
        }

        // 4. Deep Fallback (only reached if Way2Movies + Worker + Pengu + HDHubDirectApi + JustAnime all returned 0 streams)
        onStatusUpdate?.invoke("⚡ Optimizing Direct HD Stream...")
        val resolvedImdbId = imdbDeferred.await()

        val hdHubVegaRes = if (tmdbId > 0 || title.isNotBlank() || resolvedImdbId.startsWith("tt")) {
            withTimeoutOrNull(6500L) {
                CoreGammaExtractor.extractStreams(
                    tmdbId = tmdbId,
                    imdbId = resolvedImdbId,
                    title = title,
                    year = year,
                    isMovie = isMovie,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    preferredAudio = preferredAudio
                )
            }
        } else {
            null
        }

        val combinedLinks = mutableListOf<ExtractedStreamLink>()
        val combinedSubtitles = mutableListOf<ExtractedSubtitleTrack>()

        hdHubVegaRes?.let {
            combinedLinks.addAll(it.streamLinks)
            combinedSubtitles.addAll(it.subtitles)
        }

        var webExtracted: ExtractResult? = null
        if (combinedLinks.isEmpty() && trimmedEmbed.startsWith("http")) {
            webExtracted = withTimeoutOrNull(6500L) {
                CoreOmegaExtractor(context).extract(trimmedEmbed)
            }
            if (webExtracted != null) {
                if (webExtracted.streamLinks.isNotEmpty()) {
                    combinedLinks.addAll(webExtracted.streamLinks)
                } else if (webExtracted.url.isNotBlank()) {
                    val q = CoreBetaExtractor.inferQualityFromUrl(webExtracted.url)
                    combinedLinks.add(
                        ExtractedStreamLink(
                            id = "web_sniffer_0",
                            name = "$q · Hindi / Original",
                            quality = q,
                            url = webExtracted.url,
                            type = if (webExtracted.url.contains(".mp4", ignoreCase = true)) "mp4" else "hls",
                            audio = "Hindi Dub",
                            headers = webExtracted.headers,
                            subtitles = webExtracted.subtitleTracks
                        )
                    )
                }
                combinedSubtitles.addAll(webExtracted.subtitleTracks)
            }
        }

        val fallbackResult = buildFinalExtractResult(
            rawLinks = combinedLinks,
            rawSubs = combinedSubtitles,
            isAnime = isAnime,
            preferredAudio = preferredAudio,
            introSkip = webExtracted?.introSkip,
            outroSkip = webExtracted?.outroSkip
        )

        if (fallbackResult != null) {
            cacheResult(cacheKey, fallbackResult)
        }
        fallbackResult
    }

    private fun buildFinalExtractResult(
        rawLinks: List<ExtractedStreamLink>,
        rawSubs: List<ExtractedSubtitleTrack>,
        isAnime: Boolean,
        preferredAudio: String,
        introSkip: Pair<Long, Long>?,
        outroSkip: Pair<Long, Long>?
    ): ExtractResult? {
        if (rawLinks.isEmpty()) return null

        val cleanedLinks = rawLinks.distinctBy { it.url }.map { link ->
            val cleanQuality = link.quality.ifBlank { "1080p" }
            val cleanAudio = link.audio.ifBlank { "Original" }
            val sizeSuffix = if (link.sizeLabel.isNotBlank()) " • ${link.sizeLabel}" else ""
            val displayName = when {
                link.name.startsWith("Server ", ignoreCase = true) -> link.name
                link.cdnHost.startsWith("Server ", ignoreCase = true) -> "${link.cdnHost} • $cleanAudio ($cleanQuality)$sizeSuffix"
                link.id.startsWith("pengu_", ignoreCase = true) -> "Pengu Server • $cleanAudio ($cleanQuality)$sizeSuffix"
                link.id.startsWith("justanime_", ignoreCase = true) -> {
                    val srvTag = link.cdnHost.ifBlank { "Anime HD" }.replaceFirstChar { it.uppercase() }
                    "$srvTag • $cleanAudio ($cleanQuality)"
                }
                link.cdnHost.isNotBlank() -> "${link.cdnHost} • $cleanAudio ($cleanQuality)$sizeSuffix"
                else -> "$cleanQuality · $cleanAudio$sizeSuffix"
            }
            link.copy(name = displayName)
        }

        val streamCandidates = cleanedLinks.filter { !it.isDownloadOnly }.ifEmpty { cleanedLinks }
        val rankedStreamLinks = rankUnifiedStreams(
            links = streamCandidates,
            isAnime = isAnime,
            preferredAudio = preferredAudio
        )

        val rankedDownloadLinks = rankForDownload(
            links = cleanedLinks,
            isAnime = isAnime,
            preferredAudio = preferredAudio
        )

        val winningLink = rankedStreamLinks.first()

        val mergedSubs = (winningLink.subtitles +
            rawSubs +
            cleanedLinks.flatMap { it.subtitles })
            .distinctBy { it.url }

        val enrichedStreamLinks = rankedStreamLinks.map { link ->
            if (link.subtitles.isEmpty() && mergedSubs.isNotEmpty()) {
                link.copy(subtitles = mergedSubs)
            } else {
                link
            }
        }

        val enrichedDownloadLinks = rankedDownloadLinks.map { link ->
            if (link.subtitles.isEmpty() && mergedSubs.isNotEmpty()) {
                link.copy(subtitles = mergedSubs)
            } else {
                link
            }
        }

        return ExtractResult(
            url = winningLink.url,
            headers = winningLink.headers,
            subtitles = mergedSubs.map { it.url },
            subtitleTracks = mergedSubs,
            streamLinks = enrichedStreamLinks,
            downloadLinks = enrichedDownloadLinks,
            introSkip = introSkip,
            outroSkip = outroSkip,
            sourceName = winningLink.name.ifBlank { "${winningLink.quality.ifBlank { "1080p" }} • ${winningLink.audio.ifBlank { "HD" }}" }
        )
    }

    private fun cacheResult(key: String, result: ExtractResult) {
        if (memoryCache.size > 120) {
            val oldestKey = memoryCache.entries.minByOrNull { it.value.timestampMs }?.key
            if (oldestKey != null) memoryCache.remove(oldestKey)
        }
        memoryCache[key] = CachedResolveEntry(System.currentTimeMillis(), result)
    }

    /**
     * Quality-First Smart Stream Ranking (v5.0 — True 1080p & 2160p 4K Priority):
     * - Auto-plays crisp 1080p (HDHub Direct API / Pengu) #1
     * - Keeps 2160p (4K) directly selectable at the top of Quality/Server switcher (never hidden!)
     * - Keeps CoreBeta (S31/S39/S42 720p) as ultra-fast backup / low-data option
     */
    fun rankUnifiedStreams(
        links: List<ExtractedStreamLink>,
        isAnime: Boolean,
        preferredAudio: String = "hi"
    ): List<ExtractedStreamLink> {
        val prefersHindi = preferredAudio.startsWith("hi", ignoreCase = true)
        return links.sortedWith(
            compareBy<ExtractedStreamLink> { link ->
                // Step 1: Only push explicit download-only links to the bottom
                if (link.isDownloadOnly) 1 else 0
            }.thenBy { link ->
                // Step 2: Audio Language priority (Multi-Audio Hindi & Hindi Dub #1)
                val audioLower = link.audio.lowercase()
                when {
                    prefersHindi && (audioLower.contains("hindi") || audioLower.contains("multi") || audioLower.contains("dual")) -> 0
                    audioLower.contains("hindi") || audioLower.contains("multi") -> 1
                    isAnime && audioLower.contains("dub") -> 2
                    isAnime && audioLower.contains("sub") -> 3
                    audioLower.contains("eng") || audioLower.contains("orig") || audioLower.contains("dub") -> 4
                    else -> 5
                }
            }.thenBy { link ->
                // Step 3: True Resolution Priority (1080p Default #1 -> 2160p 4K #2 -> 720p Fast #3 -> 480p #4)
                val q = link.quality.uppercase()
                val urlLower = link.url.lowercase()
                val isCapped720 = urlLower.contains("/720/")
                when {
                    !isCapped720 && (q.contains("1080") || q == "FHD") -> 0
                    q.contains("2160") || q.contains("4K") || q.contains("UHD") -> 1
                    q.contains("720") || isCapped720 -> 2
                    q.contains("AUTO") -> 3
                    q.contains("480") -> 4
                    else -> 5
                }
            }.thenBy { link ->
                // Step 4: Provider & CDN Reliability within the same resolution tier
                val idLower = link.id.lowercase()
                val cdnLower = link.cdnHost.lowercase()
                if (isAnime) {
                    when {
                        idLower.startsWith("justanime_momo") -> 0
                        idLower.startsWith("justanime_calm") -> 1
                        idLower.startsWith("justanime_animegg") -> 2
                        idLower.startsWith("justanime_gigi") -> 3
                        idLower.startsWith("hdhub_api_") -> 4
                        idLower.startsWith("pengu_") -> 5
                        idLower.startsWith("w2m_") -> 6
                        else -> 7
                    }
                } else {
                    when {
                        idLower.startsWith("hdhub_api_") && (cdnLower.contains("r2") || cdnLower.contains("pixeldrain") || cdnLower.contains("fsl") || cdnLower.contains("cinejoy")) -> 0
                        idLower.startsWith("hdhub_api_") -> 1
                        idLower.startsWith("pengu_") -> 2
                        idLower.startsWith("w2m_s31_") -> 3
                        idLower.startsWith("w2m_s39_") -> 4
                        idLower.startsWith("w2m_s42_") -> 5
                        idLower.startsWith("w2m_s33_") -> 6
                        idLower.startsWith("w2m_") -> 7
                        idLower.startsWith("hdhub_") -> 8
                        else -> 9
                    }
                }
            }.thenBy { link ->
                // Step 5: Prefer lighter, quick-seeking file sizes within the same quality (e.g. 800MB-3.2GB for 1080p)
                if (link.sizeBytes in 100_000_000L..4_500_000_000L) link.sizeBytes else Long.MAX_VALUE
            }
        )
    }

    /**
     * Fast Direct Download Ranking (`filmsnaps` `downloadRank.ts`):
     * Prioritizes direct `.mp4` / `.mkv` files on high-speed CDNs (`Server 31 HakunaMatata MP4`, `PixelDrain`, `Cloudflare R2`, `FSLv2`, `10Gbps`)
     * with Multi-Audio / Hindi and known file sizes so downloads run at maximum parallel HTTP Range speed.
     */
    fun rankForDownload(
        links: List<ExtractedStreamLink>,
        isAnime: Boolean,
        preferredAudio: String = "hi"
    ): List<ExtractedStreamLink> {
        val prefersHindi = preferredAudio.startsWith("hi", ignoreCase = true)
        return links.sortedWith(
            compareBy<ExtractedStreamLink> { link ->
                // Step 1: Prefer Direct MP4/MKV file over segmented HLS for 5x faster multi-connection downloading
                if (link.type.equals("mp4", ignoreCase = true)) 0 else 1
            }.thenBy { link ->
                // Step 2: Prefer Hindi / Multi-Audio
                val audioLower = link.audio.lowercase()
                when {
                    prefersHindi && (audioLower.contains("hindi") || audioLower.contains("multi") || audioLower.contains("dual")) -> 0
                    audioLower.contains("hindi") || audioLower.contains("multi") -> 1
                    else -> 2
                }
            }.thenBy { link ->
                // Step 3: Prefer high-throughput direct download CDNs (Server 31 MP4, PixelDrain, FSLv2, 10Gbps, Pengu, Cloudflare R2)
                val cdnLower = link.cdnHost.lowercase()
                val idLower = link.id.lowercase()
                when {
                    idLower.startsWith("w2m_s31_") -> 0
                    cdnLower.contains("pixeldrain") -> 1
                    cdnLower.contains("fsl") -> 2
                    cdnLower.contains("10gbps") -> 3
                    idLower.startsWith("pengu_") -> 4
                    cdnLower.contains("r2") -> 5
                    idLower.startsWith("hdhub_api_") -> 6
                    idLower.startsWith("w2m_") -> 7
                    else -> 8
                }
            }.thenBy { link ->
                // Step 4: Prefer links with exact known videoSize bytes
                if (link.sizeBytes > 0L) 0 else 1
            }
        )
    }
}
