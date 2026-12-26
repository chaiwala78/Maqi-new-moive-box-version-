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
 * Shared Media3 LRU disk cache (180 MB) for online MP4/HLS/DASH video chunks.
 * Makes backward seeks, pause/resume, and brief network dips noticeably smoother
 * while keeping local offline files untouched and failing open on any disk error.
 */
@OptIn(UnstableApi::class)
object MaQiPlayerCache {
    private const val TAG = "MaQiPlayerCache"
    private const val CACHE_DIR_NAME = "maqi_media_cache"
    private const val MAX_CACHE_BYTES = 180L * 1024L * 1024L // 180 MB LRU

    @Volatile
    private var cacheInstance: SimpleCache? = null

    @Volatile
    private var initFailed: Boolean = false

    private fun getOrCreate(context: Context): SimpleCache? {
        cacheInstance?.let { return it }
        if (initFailed) return null
        synchronized(this) {
            cacheInstance?.let { return it }
            if (initFailed) return null
            return try {
                val appCtx = context.applicationContext
                val dir = File(appCtx.cacheDir, CACHE_DIR_NAME)
                if (!dir.exists()) dir.mkdirs()
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                SimpleCache(dir, evictor, dbProvider).also {
                    cacheInstance = it
                    Log.d(TAG, "Initialized SimpleCache at ${dir.absolutePath} (180 MB LRU)")
                }
            } catch (e: Throwable) {
                initFailed = true
                Log.w(TAG, "SimpleCache unavailable; falling back to direct HTTP", e)
                null
            }
        }
    }

    /**
     * Wraps an HTTP(S) upstream DataSource.Factory with read-through LRU caching.
     * Skips caching cleanly for local `file://`/`content://` URIs or if cache init fails.
     */
    fun wrapHttpDataSource(
        context: Context,
        streamUrl: String,
        upstreamFactory: DataSource.Factory
    ): DataSource.Factory {
        val lower = streamUrl.trim().lowercase()
        val isRemote = lower.startsWith("http://") || lower.startsWith("https://")
        if (!isRemote) return upstreamFactory
        val cache = getOrCreate(context) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
