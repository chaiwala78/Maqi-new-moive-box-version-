package com.example.data.local

import android.content.Context
import coil.Coil
import com.example.data.moviebox.MovieBoxClient
import com.example.ui.player.MaQiVideoCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Reports and clears temporary media/image/API caches strictly inside [Context.getCacheDir].
 * Never touches filesDir/downloads, Room databases, Watchlist, History, or user preferences.
 */
object AppCacheManager {
    const val COIL_IMAGE_CACHE_DIR = "image_cache"
    const val LEGACY_IMAGE_HTTP_CACHE_DIR = "image_http_cache"
    const val MOVIEBOX_HTTP_CACHE_DIR = "moviebox_http_cache"

    suspend fun getTempCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        val cacheDir = context.applicationContext.cacheDir
        val dirs = listOf(
            File(cacheDir, COIL_IMAGE_CACHE_DIR),
            File(cacheDir, LEGACY_IMAGE_HTTP_CACHE_DIR),
            File(cacheDir, MOVIEBOX_HTTP_CACHE_DIR),
            File(cacheDir, MaQiVideoCache.CACHE_DIR_NAME)
        )
        dirs.sumOf { folderSizeBytes(it) }
    }

    /**
     * Clears Coil memory+disk cache, legacy duplicate HTTP image cache, MovieBox HTTP cache,
     * and the ExoPlayer video streaming cache. Returns the approximate number of bytes freed.
     */
    suspend fun clearTempCaches(context: Context): Long = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val beforeBytes = getTempCacheSizeBytes(appContext)

        try {
            val imageLoader = Coil.imageLoader(appContext)
            imageLoader.memoryCache?.clear()
            imageLoader.diskCache?.clear()
        } catch (_: Throwable) {
        }

        try {
            val legacyDir = File(appContext.cacheDir, LEGACY_IMAGE_HTTP_CACHE_DIR)
            if (legacyDir.exists()) legacyDir.deleteRecursively()
        } catch (_: Throwable) {
        }

        try {
            MovieBoxClient.clearHttpCache()
        } catch (_: Throwable) {
        }

        try {
            com.example.data.castle.CastleClient.clearCache()
        } catch (_: Throwable) {
        }

        try {
            MaQiVideoCache.clear(appContext)
        } catch (_: Throwable) {
        }

        val afterBytes = getTempCacheSizeBytes(appContext)
        (beforeBytes - afterBytes).coerceAtLeast(0L)
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 0.1 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    private fun folderSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        val children = file.listFiles() ?: return 0L
        for (child in children) {
            total += folderSizeBytes(child)
        }
        return total
    }
}
