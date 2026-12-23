package com.example.data.analytics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Enterprise Firebase Analytics Manager (100% Free Lifetime Tier).
 * Tracks real-time audience trends, popular movies/shows, search queries,
 * and video player server performance for MaQi.
 */
object AnalyticsManager {

    private const val TAG = "AnalyticsManager"
    private var firebaseAnalytics: FirebaseAnalytics? = null

    /**
     * Initializes Firebase Analytics safely.
     */
    fun init(context: Context) {
        try {
            firebaseAnalytics = FirebaseAnalytics.getInstance(context.applicationContext)
            Log.d(TAG, "Firebase Analytics initialized successfully")
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase Analytics init skipped: ${e.message}")
        }
    }

    /**
     * Logs current screen navigation event.
     */
    fun logScreenView(screenName: String) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName)
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenName)
            }
            firebaseAnalytics?.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to log screen view: ${e.message}")
        }
    }

    /**
     * Logs when a user starts streaming a movie or series episode.
     */
    fun logMediaWatch(
        title: String,
        mediaType: String,
        tmdbId: Int? = null,
        serverName: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null
    ) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.ITEM_ID, tmdbId?.toString() ?: "unknown")
                putString(FirebaseAnalytics.Param.ITEM_NAME, title)
                putString(FirebaseAnalytics.Param.CONTENT_TYPE, mediaType)
                putString("server_name", serverName ?: "DEFAULT")
                if (seasonNumber != null) putInt("season_number", seasonNumber)
                if (episodeNumber != null) putInt("episode_number", episodeNumber)
            }
            firebaseAnalytics?.logEvent("watch_stream", bundle)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to log media watch: ${e.message}")
        }
    }

    /**
     * Logs user search keyword query.
     */
    fun logSearch(query: String) {
        if (query.isBlank()) return
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SEARCH_TERM, query.take(100))
            }
            firebaseAnalytics?.logEvent(FirebaseAnalytics.Event.SEARCH, bundle)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to log search: ${e.message}")
        }
    }

    /**
     * Logs server switch during streaming.
     */
    fun logServerSwitch(fromServer: String, toServer: String, title: String) {
        try {
            val bundle = Bundle().apply {
                putString("from_server", fromServer)
                putString("to_server", toServer)
                putString(FirebaseAnalytics.Param.ITEM_NAME, title)
            }
            firebaseAnalytics?.logEvent("switch_streaming_server", bundle)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to log server switch: ${e.message}")
        }
    }

    /**
     * Logs when a user logs in via Google Sign-In.
     */
    fun logLogin(method: String, userId: String? = null) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.METHOD, method)
            }
            firebaseAnalytics?.logEvent(FirebaseAnalytics.Event.LOGIN, bundle)
            if (!userId.isNullOrBlank()) {
                firebaseAnalytics?.setUserId(userId)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to log login: ${e.message}")
        }
    }

    /**
     * Logs when a user adds a title to watchlist or favorites.
     */
    fun logAddToWatchlist(title: String, tmdbId: Int, mediaType: String) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.ITEM_ID, tmdbId.toString())
                putString(FirebaseAnalytics.Param.ITEM_NAME, title)
                putString(FirebaseAnalytics.Param.CONTENT_TYPE, mediaType)
            }
            firebaseAnalytics?.logEvent("add_to_watchlist", bundle)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to log add to watchlist: ${e.message}")
        }
    }
}
