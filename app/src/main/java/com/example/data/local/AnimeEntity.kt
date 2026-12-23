package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watchlist")
data class AnimeEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val coverImage: String,
    val bannerImage: String?,
    val type: String?,
    val status: String, // WATCHING, PLAN_TO_WATCH, COMPLETED, FAVORITE
    val episodeProgress: Int,
    val totalEpisodes: Int?,
    val score: Double,
    val addedAt: Long = System.currentTimeMillis()
)
