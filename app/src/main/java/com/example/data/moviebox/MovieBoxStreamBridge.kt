package com.example.data.moviebox

import com.example.data.extractor.ExtractResult
import com.example.data.model.Anime

/**
 * Resolves any MovieBox catalog item (by local Int ID or [Anime]) into MaQi's native
 * [ExtractResult] with all MP4/HLS quality variants (360p-1080p), real file sizes,
 * sidecar subtitles (.srt/.vtt), and required Referer headers for ExoPlayer & Offline Downloader.
 */
object MovieBoxStreamBridge {

    suspend fun resolveToExtractResult(
        localId: Int,
        anime: Anime? = null,
        titleFallback: String? = null,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        onStatusUpdate: ((String) -> Unit)? = null
    ): ExtractResult? {
        var subject = if (MovieBoxCatalogBridge.isMovieBoxId(localId)) {
            MovieBoxCatalogBridge.resolve(localId)
        } else null

        if (subject == null) {
            subject = anime?.rawId?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }?.let { sid ->
                MovieBoxSubject(
                    subjectId = sid,
                    detailPath = anime.title.native.orEmpty(),
                    title = anime.displayTitle,
                    posterUrl = anime.coverImage.displayImage,
                    backdropUrl = anime.bannerImage.orEmpty(),
                    subjectType = when {
                        anime.isShortTv -> 7
                        anime.isMovie -> 1
                        else -> 2
                    }
                )
            }
        }

        if (subject == null) {
            val queryTitle = anime?.displayTitle?.takeIf { it.isNotBlank() }
                ?: titleFallback?.takeIf { it.isNotBlank() }
            if (!queryTitle.isNullOrBlank()) {
                val found = MovieBoxClient.search(queryTitle).getOrNull()?.firstOrNull()
                if (found != null) {
                    subject = found
                    if (MovieBoxCatalogBridge.isMovieBoxId(localId)) {
                        MovieBoxCatalogBridge.persistSubject(localId, found)
                    }
                }
            }
        }

        val resolvedSubject = subject ?: return null

        val isSeries = resolvedSubject.isSeries
        val effSeason = if (isSeries) seasonNumber.coerceAtLeast(1) else 0
        val effEpisode = if (isSeries) episodeNumber.coerceAtLeast(1) else 0

        onStatusUpdate?.invoke(
            if (isSeries) "⚡ Loading S${effSeason}E${effEpisode} HD Stream..."
            else "⚡ Loading Direct HD Stream..."
        )

        var effectiveSubject = resolvedSubject
        if (effectiveSubject.detailPath.isBlank()) {
            val detailRes = MovieBoxClient.fetchDetail(effectiveSubject)
            detailRes.onSuccess { det ->
                MovieBoxCatalogBridge.cacheDetail(localId, det)
                effectiveSubject = det.subject
            }
        }

        val bundle = MovieBoxClient.fetchStreamsAndSubtitles(
            subject = effectiveSubject,
            season = effSeason,
            episode = effEpisode
        )

        val validStreams = bundle.streams.filter { it.url.isNotBlank() }
        if (validStreams.isEmpty()) return null

        // Prefer 1080p or 720p MP4/HLS cleanly for crisp instant playback
        val preferred = validStreams
            .sortedByDescending { it.resolutionInt }
            .firstOrNull { it.resolutionInt in 720..1080 }
            ?: validStreams.maxByOrNull { it.resolutionInt }
            ?: validStreams.first()

        val audioHint = when {
            resolvedSubject.title.contains("Hindi", ignoreCase = true) ||
                resolvedSubject.country.contains("India", ignoreCase = true) -> "Hindi"
            resolvedSubject.country.contains("Korea", ignoreCase = true) -> "Korean"
            resolvedSubject.country.contains("Japan", ignoreCase = true) -> "Japanese"
            else -> "Original"
        }

        return bundle.toExtractResult(selectedStream = preferred, audioLabel = audioHint)
    }
}
