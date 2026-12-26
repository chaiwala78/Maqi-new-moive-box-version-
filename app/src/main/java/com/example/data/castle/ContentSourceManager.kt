package com.example.data.castle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Multi-source provider mode inspired by AnyFilm's backup architecture.
 * - AUTO: MovieBox primary catalog + automatic silent Castle backup on empty/failed search or stream.
 * - MOVIEBOX: Pure MovieBox India catalog only (no Castle backup).
 * - CASTLE: Pure Castle India catalog only (no MovieBox backup).
 */
enum class ContentSourceMode(
    val id: String,
    val label: String,
    val shortDescription: String
) {
    AUTO(
        id = "auto",
        label = "Auto (Backup)",
        shortDescription = "MovieBox + automatic Castle backup"
    ),
    MOVIEBOX(
        id = "moviebox",
        label = "MovieBox",
        shortDescription = "MovieBox only (no Castle backup)"
    ),
    CASTLE(
        id = "castle",
        label = "Castle",
        shortDescription = "Castle only (no MovieBox backup)"
    );

    companion object {
        fun fromId(raw: String?): ContentSourceMode =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

object ContentSourceManager {
    private const val PREFS_NAME = "aniflux_profile_prefs"
    private const val KEY_CONTENT_SOURCE = "preferred_content_source"

    private val _mode = MutableStateFlow(ContentSourceMode.AUTO)
    val mode: StateFlow<ContentSourceMode> = _mode.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _mode.value = ContentSourceMode.fromId(prefs.getString(KEY_CONTENT_SOURCE, ContentSourceMode.AUTO.id))
        initialized = true
    }

    fun setMode(context: Context, newMode: ContentSourceMode) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CONTENT_SOURCE, newMode.id).apply()
        _mode.value = newMode
    }
}
