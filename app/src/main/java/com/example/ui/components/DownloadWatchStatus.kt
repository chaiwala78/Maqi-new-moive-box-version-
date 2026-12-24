package com.example.ui.components

import androidx.compose.runtime.Immutable
import com.example.data.local.ContinueWatchingEntity
import com.example.data.local.DownloadedEpisodeEntity
import com.example.data.moviebox.MovieBoxCatalogBridge

/**
 * Lightweight watch-progress snapshot computed for an offline download card
 * using the existing Room `continue_watching` table (zero extra DB schema changes).
 */
@Immutable
data class DownloadWatchStatus(
    val progressRatio: Float,
    val isWatched: Boolean,
    val statusLabel: String
)

private val seasonPattern = Regex("S(\\d+)", RegexOption.IGNORE_CASE)
private val seasonWordPattern = Regex("Season\\s*(\\d+)", RegexOption.IGNORE_CASE)
private val episodePattern = Regex("E(\\d+)", RegexOption.IGNORE_CASE)
private val episodeWordPattern = Regex("Ep(?:isode)?\\s*(\\d+)", RegexOption.IGNORE_CASE)

/**
 * Resolves watch status for a [DownloadedEpisodeEntity] against the live [continueWatchingList].
 * Handles MovieBox IDs, movies, and S/E episodes gracefully.
 */
fun resolveDownloadWatchStatus(
    download: DownloadedEpisodeEntity,
    continueWatchingList: List<ContinueWatchingEntity>
): DownloadWatchStatus? {
    if (continueWatchingList.isEmpty()) return null

    val matchingEntry = continueWatchingList.firstOrNull { cw ->
        cw.animeId == download.animeId
    } ?: return null

    val isMovieDownload = download.episodeTitle.equals("Full Movie", ignoreCase = true) ||
        download.episodeTitle.contains("Movie", ignoreCase = true) ||
        run {
            val isMb = MovieBoxCatalogBridge.isMovieBoxId(download.animeId)
            val resolved = if (isMb) MovieBoxCatalogBridge.resolve(download.animeId) else null
            resolved != null && !resolved.isSeries
        }

    val isSameItem = if (isMovieDownload) {
        true
    } else {
        val cwSeason = seasonPattern.find(matchingEntry.episodeTitle)?.groupValues?.get(1)?.toIntOrNull()
            ?: seasonWordPattern.find(matchingEntry.episodeTitle)?.groupValues?.get(1)?.toIntOrNull()
            ?: 1
        val cwEpisode = episodePattern.find(matchingEntry.episodeTitle)?.groupValues?.get(1)?.toIntOrNull()
            ?: episodeWordPattern.find(matchingEntry.episodeTitle)?.groupValues?.get(1)?.toIntOrNull()
            ?: matchingEntry.episodeNumber.coerceAtLeast(1)

        val dlSeason = download.seasonNumber.coerceAtLeast(1)
        val dlEpisode = download.episodeNumber.coerceAtLeast(1)

        when {
            cwSeason == dlSeason && cwEpisode == dlEpisode -> true
            cwSeason > dlSeason || (cwSeason == dlSeason && cwEpisode > dlEpisode) -> {
                // User already progressed past this downloaded episode
                return DownloadWatchStatus(
                    progressRatio = 1f,
                    isWatched = true,
                    statusLabel = "Watched"
                )
            }
            else -> false
        }
    }

    if (!isSameItem) return null

    val total = matchingEntry.totalSeconds
    val progress = matchingEntry.progressSeconds
    if (total <= 0 || progress <= 0) return null

    val ratio = (progress.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val watched = ratio >= 0.90f
    val label = if (watched) {
        "Watched"
    } else {
        formatRemainingWatchTime((total - progress).coerceAtLeast(0))
    }

    return DownloadWatchStatus(
        progressRatio = if (watched) 1f else ratio.coerceAtLeast(0.05f),
        isWatched = watched,
        statusLabel = label
    )
}

private fun formatRemainingWatchTime(remainingSeconds: Int): String {
    return if (remainingSeconds >= 3600) {
        val hours = remainingSeconds / 3600
        val mins = (remainingSeconds % 3600) / 60
        if (mins > 0) "${hours}h ${mins}m left" else "${hours}h left"
    } else {
        val mins = (remainingSeconds / 60).coerceAtLeast(1)
        "${mins}m left"
    }
}
