package com.example.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AnimeDao {
    @Query("SELECT * FROM watchlist")
    suspend fun getAllWatchlistOnce(): List<AnimeEntity>

    @Query("SELECT * FROM watchlist ORDER BY addedAt DESC")
    fun getWatchlist(): Flow<List<AnimeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addToWatchlist(anime: AnimeEntity)

    @Delete
    suspend fun removeFromWatchlist(anime: AnimeEntity)

    @Query("SELECT * FROM watchlist WHERE id = :id LIMIT 1")
    suspend fun getAnimeById(id: Int): AnimeEntity?

    @Query("UPDATE watchlist SET episodeProgress = :progress WHERE id = :id")
    suspend fun updateProgress(id: Int, progress: Int)

    @Query("UPDATE watchlist SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Int, status: String)

    @Query("DELETE FROM watchlist WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM watchlist")
    suspend fun clearWatchlist()

    // Continue Watching Operations
    @Query("SELECT * FROM continue_watching")
    suspend fun getAllContinueWatchingOnce(): List<ContinueWatchingEntity>

    @Query("SELECT * FROM continue_watching ORDER BY lastWatchedAt DESC")
    fun getContinueWatchingList(): Flow<List<ContinueWatchingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveContinueWatching(item: ContinueWatchingEntity)

    @Query("SELECT * FROM continue_watching WHERE animeId = :animeId LIMIT 1")
    suspend fun getContinueWatchingById(animeId: Int): ContinueWatchingEntity?

    @Query("DELETE FROM continue_watching WHERE animeId = :animeId")
    suspend fun deleteContinueWatchingById(animeId: Int)

    @Query("DELETE FROM continue_watching")
    suspend fun clearContinueWatching()

    // Offline Download Operations
    @Query("SELECT * FROM downloaded_episodes ORDER BY downloadedAt DESC")
    fun getAllDownloads(): Flow<List<DownloadedEpisodeEntity>>

    @Query("SELECT * FROM downloaded_episodes WHERE id = :id LIMIT 1")
    suspend fun getDownloadById(id: String): DownloadedEpisodeEntity?

    @Query("SELECT * FROM downloaded_episodes WHERE animeId = :animeId")
    fun getDownloadsForAnime(animeId: Int): Flow<List<DownloadedEpisodeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadedEpisodeEntity)

    @Delete
    suspend fun deleteDownload(download: DownloadedEpisodeEntity)

    @Query("DELETE FROM downloaded_episodes WHERE id = :id")
    suspend fun deleteDownloadById(id: String)

    @Query("UPDATE downloaded_episodes SET state = :state WHERE id = :id")
    suspend fun updateDownloadState(id: String, state: String)

    @Query("UPDATE downloaded_episodes SET state = :state, totalBytes = :bytes WHERE id = :id")
    suspend fun updateDownloadProgress(id: String, bytes: Long, state: String)
}
