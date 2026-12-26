package com.example.ui.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Shared 200 MB LRU disk cache for ExoPlayer remote streaming playback.
 * Local offline downloads (file://, content://) bypass this factory automatically
 * via DefaultDataSource.Factory.
 */
@OptIn(UnstableApi::class)
object MaQiVideoCache {
    private const val TAG = "MaQiVideoCache"
    const val CACHE_DIR_NAME = "video_cache"
    const val MAX_CACHE_BYTES: Long = 200L * 1024L * 1024L // 200 MB LRU cap

    @Volatile
    private var simpleCache: SimpleCache? = null

    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    @Synchronized
    fun get(context: Context): SimpleCache? {
        simpleCache?.let { return it }
        return try {
            val appContext = context.applicationContext
            val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME).apply {
                if (!exists()) mkdirs()
            }
            val dbProvider = databaseProvider ?: StandaloneDatabaseProvider(appContext).also {
                databaseProvider = it
            }
            val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
            SimpleCache(cacheDir, evictor, dbProvider).also {
                simpleCache = it
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Video disk cache unavailable, falling back to direct stream: ${t.message}")
            null
        }
    }

    /**
     * Wraps an upstream HTTP DataSource.Factory with the LRU SimpleCache.
     * Falls back seamlessly to [upstreamFactory] on any cache failure.
     */
    fun buildDataSourceFactory(
        context: Context,
        upstreamFactory: DataSource.Factory
    ): DataSource.Factory {
        val cache = get(context) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Clears cached streaming segments safely even if a player instance is still active.
     */
    @Synchronized
    fun clear(context: Context) {
        val activeCache = simpleCache
        if (activeCache != null) {
            try {
                val keys = activeCache.keys.toList()
                for (key in keys) {
                    try {
                        activeCache.removeResource(key)
                    } catch (_: Throwable) {
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed clearing active video cache keys: ${t.message}")
            }
        } else {
            try {
                val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
                if (dir.exists()) dir.deleteRecursively()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed deleting video cache directory: ${t.message}")
            }
        }
    }
}
