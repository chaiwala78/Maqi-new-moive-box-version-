package com.example.data.castle

import android.util.Log
import com.example.data.extractor.ExtractResult
import com.example.data.model.Anime
import com.example.data.moviebox.MovieBoxStreamBridge
import com.example.data.moviebox.MovieBoxSubject

/**
 * Resolves Castle streams and provides AnyFilm-style automatic cross-provider backup:
 * - If primary source fails, expires, or returns preview/permissionDenied on Castle,
 *   automatically falls back to the backup source (MovieBox <-> Castle) by title match.
 */
object CastleStreamBridge {
    private const val TAG = "CastleStreamBridge"

    @Volatile
    var lastErrorMessage: String? = null
        private set

    @Volatile
    var lastErrorIsPreviewOnly: Boolean = false
        private set

    @Volatile
    var lastPreviewResult: ExtractResult? = null
        private set

    suspend fun resolveToExtractResult(
        localId: Int,
        anime: Anime? = null,
        titleFallback: String? = null,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        languageIdOrName: String? = null,
        onStatusUpdate: ((String) -> Unit)? = null
    ): ExtractResult? {
        lastErrorMessage = null
        lastErrorIsPreviewOnly = false
        lastPreviewResult = null
        var subject = if (CastleCatalogBridge.isCastleId(localId)) {
            CastleCatalogBridge.resolve(localId)
        } else null

        if (subject == null) {
            val rawId = anime?.rawId?.takeIf { it.startsWith("castle_") }?.removePrefix("castle_")
            if (!rawId.isNullOrBlank()) {
                subject = CastleSubject(
                    movieId = rawId,
                    title = anime.displayTitle,
                    posterUrl = anime.coverImage.displayImage,
                    backdropUrl = anime.bannerImage.orEmpty(),
                    movieType = if (anime.isMovie) 2 else 1
                )
            }
        }

        if (subject == null) {
            val query = anime?.displayTitle?.takeIf { it.isNotBlank() }
                ?: titleFallback?.takeIf { it.isNotBlank() }
                ?: return null
            val results = CastleClient.search(query).getOrNull().orEmpty()
            subject = pickBestMatch(results, query, wantMovie = anime?.isMovie)
        }

        val resolved = subject ?: run {
            lastErrorMessage = "Title not found on Castle"
            return null
        }
        onStatusUpdate?.invoke(
            if (resolved.isTvShow) "Connecting to Castle S${seasonNumber}E${episodeNumber}..."
            else "Connecting to Castle HD Stream..."
        )

        val cleanLang = languageIdOrName?.removePrefix("castle_lang_")?.takeIf { it.isNotBlank() }
        val bundle = CastleClient.getPlayInfo(
            movieId = resolved.movieId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            languageIdOrName = cleanLang
        )

        if (bundle.permissionDenied || bundle.isPreviewOnly) {
            lastErrorMessage = bundle.errorMessage?.takeIf { it.isNotBlank() } ?: "Restricted by Castle server"
            lastErrorIsPreviewOnly = bundle.isPreviewOnly && !bundle.permissionDenied
            lastPreviewResult = if (lastErrorIsPreviewOnly) {
                bundle.toPreviewExtractResult(audioLabel = cleanLang ?: "Original")
            } else null
            Log.i(TAG, "Castle stream restricted (${bundle.errorMessage}) for ${resolved.title}")
            return null
        }

        val result = bundle.toExtractResult(audioLabel = cleanLang ?: "Original")
        if (result == null) {
            lastErrorMessage = bundle.errorMessage?.takeIf { it.isNotBlank() } ?: "Castle returned no playable stream"
        }
        return result
    }

    /**
     * Unified AnyFilm-style resolver with automatic backup failover:
     * - Castle target -> tries Castle first, falls back to MovieBox on failure/restriction.
     * - MovieBox target -> tries MovieBox first; in AUTO mode falls back to Castle if unavailable.
     */
    suspend fun resolveWithAutoBackup(
        localId: Int,
        anime: Anime? = null,
        titleFallback: String? = null,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        overrideMovieBoxSubject: MovieBoxSubject? = null,
        audioLabelOverride: String? = null,
        castleLanguageOverride: String? = null,
        onStatusUpdate: ((String) -> Unit)? = null
    ): ExtractResult? {
        val isCastleTarget = CastleCatalogBridge.isCastleId(localId) ||
            anime?.rawId?.startsWith("castle_") == true

        if (isCastleTarget) {
            val primary = resolveToExtractResult(
                localId = localId,
                anime = anime,
                titleFallback = titleFallback,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                languageIdOrName = castleLanguageOverride,
                onStatusUpdate = onStatusUpdate
            )
            if (primary != null && primary.url.isNotBlank()) {
                // In AUTO mode, if Castle only offered <1080p (e.g. 1080p is VIP-locked on Castle),
                // check MovieBox for the same title and merge authorized higher-res streams while keeping Castle links.
                if (ContentSourceManager.mode.value == ContentSourceMode.AUTO && maxStreamHeight(primary) < 1080) {
                    val alt = MovieBoxStreamBridge.resolveToExtractResult(
                        localId = 0,
                        anime = anime?.copy(id = 0, rawId = null),
                        titleFallback = anime?.displayTitle ?: titleFallback,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        audioLabelOverride = audioLabelOverride
                    )
                    if (alt != null && maxStreamHeight(alt) > maxStreamHeight(primary)) {
                        Log.i(TAG, "AUTO mode upgraded stream quality from ${maxStreamHeight(primary)}p (Castle) to ${maxStreamHeight(alt)}p (MovieBox)")
                        return mergeHigherResStreams(primary = primary, upgrade = alt)
                    }
                }
                return primary
            }

            // Only fall back to MovieBox in AUTO mode; keep CASTLE mode strictly isolated
            if (ContentSourceManager.mode.value == ContentSourceMode.AUTO) {
                onStatusUpdate?.invoke("Switching to Backup Server (MovieBox)...")
                return MovieBoxStreamBridge.resolveToExtractResult(
                    localId = 0,
                    anime = anime?.copy(id = 0, rawId = null),
                    titleFallback = anime?.displayTitle ?: titleFallback,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    audioLabelOverride = audioLabelOverride,
                    onStatusUpdate = onStatusUpdate
                )
            }
            onStatusUpdate?.invoke("Unavailable on Castle (no backup)")
            return null
        } else {
            val primary = MovieBoxStreamBridge.resolveToExtractResult(
                localId = localId,
                anime = anime,
                titleFallback = titleFallback,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                overrideSubject = overrideMovieBoxSubject,
                audioLabelOverride = audioLabelOverride,
                onStatusUpdate = onStatusUpdate
            )
            if (primary != null && primary.url.isNotBlank()) {
                // Symmetric AUTO-mode upgrade: if MovieBox only offered <1080p, check if Castle has a free 1080p stream.
                if (ContentSourceManager.mode.value == ContentSourceMode.AUTO && maxStreamHeight(primary) < 1080) {
                    val alt = resolveToExtractResult(
                        localId = 0,
                        anime = anime,
                        titleFallback = anime?.displayTitle ?: titleFallback,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        languageIdOrName = castleLanguageOverride ?: audioLabelOverride
                    )
                    if (alt != null && maxStreamHeight(alt) > maxStreamHeight(primary)) {
                        Log.i(TAG, "AUTO mode upgraded stream quality from ${maxStreamHeight(primary)}p (MovieBox) to ${maxStreamHeight(alt)}p (Castle)")
                        return mergeHigherResStreams(primary = primary, upgrade = alt)
                    }
                }
                return primary
            }

            // Automatic Castle backup when AUTO mode is active
            if (ContentSourceManager.mode.value == ContentSourceMode.AUTO) {
                onStatusUpdate?.invoke("Switching to Backup Server (Castle)...")
                return resolveToExtractResult(
                    localId = 0,
                    anime = anime,
                    titleFallback = anime?.displayTitle ?: titleFallback,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    languageIdOrName = castleLanguageOverride ?: audioLabelOverride,
                    onStatusUpdate = onStatusUpdate
                )
            }
            return null
        }
    }

    /**
     * Explicit user-initiated fallback to MovieBox for the current title when Castle is
     * unavailable or preview-only (works without changing the global ContentSourceMode).
     */
    suspend fun resolveMovieBoxBackup(
        anime: Anime? = null,
        titleFallback: String? = null,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        audioLabelOverride: String? = null,
        onStatusUpdate: ((String) -> Unit)? = null
    ): ExtractResult? {
        onStatusUpdate?.invoke("Loading from MovieBox backup...")
        return MovieBoxStreamBridge.resolveToExtractResult(
            localId = 0,
            anime = anime?.copy(id = 0, rawId = null),
            titleFallback = anime?.displayTitle ?: titleFallback,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            audioLabelOverride = audioLabelOverride,
            onStatusUpdate = onStatusUpdate
        )
    }

    /**
     * Explicit user-initiated check for an authorized higher-resolution MovieBox stream
     * for the same title (works even when global mode is CASTLE without changing global mode).
     */
    suspend fun fetchMovieBoxUpgrade(
        primary: ExtractResult,
        anime: Anime? = null,
        titleFallback: String? = null,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        audioLabelOverride: String? = null
    ): ExtractResult? {
        val alt = MovieBoxStreamBridge.resolveToExtractResult(
            localId = 0,
            anime = anime?.copy(id = 0, rawId = null),
            titleFallback = anime?.displayTitle ?: titleFallback,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            audioLabelOverride = audioLabelOverride
        ) ?: return null
        return if (maxStreamHeight(alt) > maxStreamHeight(primary)) {
            Log.i(TAG, "User-initiated 1080p upgrade from ${maxStreamHeight(primary)}p to ${maxStreamHeight(alt)}p (MovieBox)")
            mergeHigherResStreams(primary = primary, upgrade = alt)
        } else {
            null
        }
    }

    private fun parseQualityHeight(quality: String): Int = when {
        quality.contains("2160") || quality.contains("4k", ignoreCase = true) -> 2160
        quality.contains("1080") -> 1080
        quality.contains("720") -> 720
        quality.contains("480") -> 480
        quality.contains("360") -> 360
        else -> quality.filter { it.isDigit() }.toIntOrNull() ?: 0
    }

    private fun maxStreamHeight(result: ExtractResult): Int {
        val linkMax = result.streamLinks.maxOfOrNull { parseQualityHeight(it.quality) } ?: 0
        val urlHint = when {
            result.url.contains("/2160/") -> 2160
            result.url.contains("/1080/") || result.url.contains("_1080", ignoreCase = true) -> 1080
            result.url.contains("/720/") || result.url.contains("_720", ignoreCase = true) -> 720
            result.url.contains("/480/") || result.url.contains("_480", ignoreCase = true) -> 480
            else -> 0
        }
        return maxOf(linkMax, urlHint)
    }

    private fun mergeHigherResStreams(primary: ExtractResult, upgrade: ExtractResult): ExtractResult {
        val mergedStreams = (upgrade.streamLinks + primary.streamLinks)
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }
            .sortedByDescending { parseQualityHeight(it.quality) }
        val mergedDownloads = (upgrade.downloadLinks + primary.downloadLinks)
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }
            .sortedByDescending { parseQualityHeight(it.quality) }
        val mergedTracks = (upgrade.subtitleTracks + primary.subtitleTracks)
            .distinctBy { it.url }
        val mergedSubs = (upgrade.subtitles + primary.subtitles).distinct()
        val bestLink = mergedStreams.firstOrNull()
        return upgrade.copy(
            url = bestLink?.url ?: upgrade.url,
            headers = bestLink?.headers?.ifEmpty { upgrade.headers } ?: upgrade.headers,
            subtitles = mergedSubs,
            subtitleTracks = mergedTracks,
            streamLinks = mergedStreams,
            downloadLinks = mergedDownloads,
            introSkip = upgrade.introSkip ?: primary.introSkip,
            outroSkip = upgrade.outroSkip ?: primary.outroSkip
        )
    }

    private fun pickBestMatch(candidates: List<CastleSubject>, query: String, wantMovie: Boolean?): CastleSubject? {
        if (candidates.isEmpty()) return null
        val normQuery = query.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (normQuery.length < 2) return null
        return candidates
            .map { sub ->
                val normTitle = sub.title.lowercase().replace(Regex("[^a-z0-9]"), "")
                var score = 0
                if (normTitle == normQuery) score += 100
                else if (normTitle.contains(normQuery) || normQuery.contains(normTitle)) score += 60
                if (wantMovie != null && wantMovie == !sub.isTvShow) score += 25
                sub to score
            }
            .filter { it.second >= 60 }
            .maxByOrNull { it.second }
            ?.first
    }
}
