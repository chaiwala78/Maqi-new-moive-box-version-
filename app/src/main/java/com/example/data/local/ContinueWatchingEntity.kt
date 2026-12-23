package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "continue_watching")
data class ContinueWatchingEntity(
    @PrimaryKey val animeId: Int,
    val title: String,
    val coverImage: String,
    val bannerImage: String?,
    val episodeNumber: Int,
    val episodeTitle: String,
    val progressSeconds: Int,
    val totalSeconds: Int,
    val isAnime: Boolean = false,
    val lastWatchedAt: Long = System.currentTimeMillis(),
    val playerType: String = ""
)
