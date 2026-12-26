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
        overrideSubject: MovieBoxSubject? = null,
        audioLabelOverride: String? = null,
        preferLegacyWebH5: Boolean = false,
        onStatusUpdate: ((String) -> Unit)? = null
    ): ExtractResult? {
        var subject = overrideSubject ?: if (MovieBoxCatalogBridge.isMovieBoxId(localId)) {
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

        var effectiveSubject = overrideSubject ?: subject ?: return null
        if (effectiveSubject.detailPath.isBlank()) {
            val detailRes = MovieBoxClient.fetchDetail(effectiveSubject)
            detailRes.onSuccess { det ->
                MovieBoxCatalogBridge.cacheDetail(localId, det)
                effectiveSubject = det.subject
            }
        }

        val isSeries = effectiveSubject.isSeries
        val effSeason = if (isSeries) seasonNumber.coerceAtLeast(1) else 0
        val effEpisode = if (isSeries) episodeNumber.coerceAtLeast(1) else 0

        // Check Admin Panel stream override before hitting upstream servers
        val mediaTypeKey = if (isSeries) "tv" else "movie"
        val override = com.example.data.ops.AppOpsManager.findStreamOverride(
            contentId = effectiveSubject.subjectId,
            mediaType = mediaTypeKey,
            season = if (isSeries) effSeason else null,
            episode = if (isSeries) effEpisode else null
        ) ?: com.example.data.ops.AppOpsManager.findStreamOverride(
            contentId = localId.toString(),
            mediaType = mediaTypeKey,
            season = if (isSeries) effSeason else null,
            episode = if (isSeries) effEpisode else null
        )
        val overrideUrl = override?.streamUrl?.takeIf { it.startsWith("http") }
            ?: override?.mirrorUrl?.takeIf { it.startsWith("http") }
        if (!overrideUrl.isNullOrBlank()) {
            val lower = overrideUrl.lowercase()
            val ovType = when {
                lower.contains(".mpd") -> "dash"
                lower.contains(".m3u8") -> "hls"
                else -> "mp4"
            }
            val needsMovieBoxReferer = lower.contains("hakunaymatata") ||
                lower.contains("aoneroom") ||
                lower.contains("netfilm") ||
                lower.contains("moviebox") ||
                lower.contains("inmoviebox")
            val overrideHeaders = if (needsMovieBoxReferer) {
                mapOf("Referer" to MovieBoxClient.getActiveReferer())
            } else {
                emptyMap()
            }
            val link = com.example.data.extractor.ExtractedStreamLink(
                id = "ops_override_${override?.id.orEmpty()}",
                name = "Official Direct HD",
                quality = "HD",
                url = overrideUrl,
                type = ovType,
                audio = "Original",
                headers = overrideHeaders
            )
            return ExtractResult(
                url = overrideUrl,
                headers = link.headers,
                streamLinks = listOf(link),
                downloadLinks = listOf(link),
                sourceName = "Official Direct HD"
            )
        }

        onStatusUpdate?.invoke(
            if (isSeries) "⚡ Loading S${effSeason}E${effEpisode} HD Stream..."
            else "⚡ Loading Direct HD Stream..."
        )

        val bundle = MovieBoxClient.fetchStreamsAndSubtitles(
            subject = effectiveSubject,
            season = effSeason,
            episode = effEpisode,
            preferLegacyWebH5 = preferLegacyWebH5
        )

        val validStreams = bundle.streams.filter { it.url.isNotBlank() }
        if (validStreams.isEmpty()) return null

        // Prefer full-length streams over short previews/clips, then pick 1080p/720p for crisp playback
        val maxKnownDuration = validStreams.maxOfOrNull { it.durationSeconds } ?: 0
        val candidatePool = if (!isSeries && maxKnownDuration >= 1800) {
            val minFullDuration = (maxKnownDuration * 0.70).toInt()
            validStreams.filter { it.durationSeconds >= minFullDuration || it.durationSeconds == 0 }
                .ifEmpty { validStreams }
        } else {
            validStreams
        }
        val modeFilteredPool = if (preferLegacyWebH5) {
            candidatePool.filter { !it.isDash && !it.url.contains(".mpd", ignoreCase = true) }
                .ifEmpty { candidatePool }
        } else {
            candidatePool
        }
        val preferDashOverShort = !isSeries && !preferLegacyWebH5
        val sortedCandidates = MovieBoxMobileBff.sortStreamsByCompleteness(
            modeFilteredPool,
            preferDashOverShortMovie = preferDashOverShort
        )
        val preferred = if (preferDashOverShort && maxKnownDuration in 31..1200) {
            sortedCandidates.first()
        } else {
            sortedCandidates.firstOrNull { it.resolutionInt in 720..1080 }
                ?: sortedCandidates.first()
        }

        if (!isSeries && MovieBoxMobileBff.isSuspiciouslyShortMovieStream(
                isSeries = false,
                streamDurationSec = preferred.durationSeconds,
                expectedDurationSec = effectiveSubject.durationSeconds,
                streamSizeBytes = preferred.sizeBytes
            )
        ) {
            val mins = preferred.durationSeconds / 60
            onStatusUpdate?.invoke(
                if (mins >= 1) "⚠ Source only has a ${mins}m clip/preview"
                else "⚠ Source may only have a short preview"
            )
        }

        val audioHint = audioLabelOverride?.takeIf { it.isNotBlank() } ?: when {
            effectiveSubject.title.contains("Hindi", ignoreCase = true) ||
                effectiveSubject.country.contains("India", ignoreCase = true) -> "Hindi"
            effectiveSubject.country.contains("Korea", ignoreCase = true) -> "Korean"
            effectiveSubject.country.contains("Japan", ignoreCase = true) -> "Japanese"
            else -> "Original"
        }

        return bundle.copy(
            streams = MovieBoxMobileBff.sortStreamsByCompleteness(
                validStreams,
                preferDashOverShortMovie = preferDashOverShort
            )
        )
            .toExtractResult(
                selectedStream = preferred,
                audioLabel = audioHint,
                isSeries = isSeries,
                expectedDurationSeconds = effectiveSubject.durationSeconds
            )
    }
}
