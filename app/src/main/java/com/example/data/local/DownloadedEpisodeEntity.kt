package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room database entity storing full metadata for downloaded anime episodes.
 * Supports multiple qualities and languages for the same episode.
 */
@Entity(tableName = "downloaded_episodes")
data class DownloadedEpisodeEntity(
    @PrimaryKey
    val id: String, // Composite key: "${animeId}_s${seasonNumber}_e${episodeNumber}_${quality}"
    val animeId: Int,
    val animeTitle: String,
    val episodeNumber: Int,
    val seasonNumber: Int,
    val episodeTitle: String,
    val thumbnail: String?,
    val quality: String = "720p",
    val language: String = "Default",
    val localM3u8Path: String, // Absolute path to the local master / index.m3u8 playlist
    val localDirPath: String,  // Absolute path to the episode's download directory
    val totalBytes: Long,      // Downloaded size in bytes
    val totalSegments: Int,    // Total segment count
    val state: String = "COMPLETED", // QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED
    val downloadedAt: Long = System.currentTimeMillis()
)
