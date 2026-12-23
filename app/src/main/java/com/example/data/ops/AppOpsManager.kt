package com.example.data.ops

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.analytics.DeviceTelemetryManager
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

data class ContentOverride(
    val id: String = "",
    val contentId: String = "",
    val title: String = "",
    val mediaType: String = "movie",
    val season: Int? = null,
    val episode: Int? = null,
    val streamUrl: String = "",
    val mirrorUrl: String = "",
    val hidden: Boolean = false,
    val dmcaReason: String = "",
    val pinned: Boolean = false,
    val boostRank: Int = 0
)

/**
 * Lightweight, quota-safe Android operations helper connected to the isolated Admin Panel:
 * - Broken stream reports & content requests -> Firestore `user_reports`
 * - Content/stream overrides & DMCA hides -> Firestore `content_overrides` (6h cache)
 * - Single-device ban check -> Firestore `banned_devices/{deviceId}` (6h cache)
 * - Deduplicated playback errors -> Firestore `playback_errors`
 * - Deduplicated search analytics (with zero-result flag) -> Firestore `search_events`
 */
object AppOpsManager {
    private const val TAG = "AppOpsManager"
    private const val PREFS_NAME = "maqi_ops_prefs"
    private const val KEY_LAST_BAN_CHECK_MS = "last_ban_check_ms"
    private const val KEY_IS_BANNED = "is_device_banned"
    private const val KEY_BAN_REASON = "ban_reason"
    private const val KEY_LAST_OVERRIDES_MS = "last_overrides_ms"
    private const val CACHE_TTL_MS = 6L * 60 * 60 * 1000L
    private const val ERROR_DEDUPE_MS = 5L * 60 * 1000L
    private const val SEARCH_DEDUPE_MS = 3L * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentErrorKeys = ConcurrentHashMap<String, Long>()
    private val recentSearchKeys = ConcurrentHashMap<String, Long>()

    private val _isDeviceBanned = MutableStateFlow(false)
    val isDeviceBanned: StateFlow<Boolean> = _isDeviceBanned.asStateFlow()

    private val _banReason = MutableStateFlow("")
    val banReason: StateFlow<String> = _banReason.asStateFlow()

    private val _overrides = MutableStateFlow<List<ContentOverride>>(emptyList())
    val overrides: StateFlow<List<ContentOverride>> = _overrides.asStateFlow()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _isDeviceBanned.value = prefs.getBoolean(KEY_IS_BANNED, false)
        _banReason.value = prefs.getString(KEY_BAN_REASON, "") ?: ""
        checkDeviceBanIfStale(appCtx)
        fetchOverridesIfStale(appCtx)
    }

    fun checkDeviceBanIfStale(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        scope.launch {
            try {
                if (FirebaseApp.getApps(appCtx).isEmpty()) return@launch
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val last = prefs.getLong(KEY_LAST_BAN_CHECK_MS, 0L)
                if (!force && (now - last) < CACHE_TTL_MS) return@launch

                val deviceId = DeviceTelemetryManager.getDeviceId(appCtx)
                val doc = FirebaseFirestore.getInstance()
                    .collection("banned_devices")
                    .document(deviceId)
                    .get()
                    .await()

                val expiresAt = doc.getLong("expiresAt")
                val activeBan = doc.exists() &&
                    (doc.getBoolean("active") != false) &&
                    (expiresAt == null || expiresAt > now)
                val reason = if (activeBan) (doc.getString("reason") ?: "Access restricted") else ""

                _isDeviceBanned.value = activeBan
                _banReason.value = reason
                prefs.edit()
                    .putLong(KEY_LAST_BAN_CHECK_MS, now)
                    .putBoolean(KEY_IS_BANNED, activeBan)
                    .putString(KEY_BAN_REASON, reason)
                    .apply()
            } catch (e: Exception) {
                Log.w(TAG, "Device ban check skipped: ${e.message}")
            }
        }
    }

    fun fetchOverridesIfStale(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        scope.launch {
            try {
                if (FirebaseApp.getApps(appCtx).isEmpty()) return@launch
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val last = prefs.getLong(KEY_LAST_OVERRIDES_MS, 0L)
                if (!force && (now - last) < CACHE_TTL_MS) return@launch

                val snap = FirebaseFirestore.getInstance()
                    .collection("content_overrides")
                    .limit(100)
                    .get()
                    .await()

                val list = snap.documents.map { d ->
                    ContentOverride(
                        id = d.id,
                        contentId = d.getString("contentId") ?: "",
                        title = d.getString("title") ?: "",
                        mediaType = d.getString("mediaType") ?: "movie",
                        season = (d.get("season") as? Number)?.toInt(),
                        episode = (d.get("episode") as? Number)?.toInt(),
                        streamUrl = d.getString("streamUrl") ?: "",
                        mirrorUrl = d.getString("mirrorUrl") ?: "",
                        hidden = d.getBoolean("hidden") ?: false,
                        dmcaReason = d.getString("dmcaReason") ?: "",
                        pinned = d.getBoolean("pinned") ?: false,
                        boostRank = (d.get("boostRank") as? Number)?.toInt() ?: 0
                    )
                }
                _overrides.value = list
                prefs.edit().putLong(KEY_LAST_OVERRIDES_MS, now).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Content overrides fetch skipped: ${e.message}")
            }
        }
    }

    fun findStreamOverride(
        contentId: String,
        mediaType: String,
        season: Int? = null,
        episode: Int? = null
    ): ContentOverride? {
        if (contentId.isBlank()) return null
        return _overrides.value.firstOrNull {
            it.contentId == contentId &&
                it.mediaType.equals(mediaType, ignoreCase = true) &&
                (it.season == null || it.season == season) &&
                (it.episode == null || it.episode == episode)
        }
    }

    fun isContentHidden(contentId: String, mediaType: String): Boolean {
        if (contentId.isBlank()) return false
        return _overrides.value.any {
            it.hidden &&
                it.contentId == contentId &&
                it.mediaType.equals(mediaType, ignoreCase = true)
        }
    }

    suspend fun submitReport(
        context: Context,
        kind: String, // "broken_stream" or "request"
        title: String,
        mediaType: String = "movie",
        contentId: String = "",
        season: Int? = null,
        episode: Int? = null,
        serverName: String = "",
        note: String = ""
    ): Result<Unit> {
        val cleanTitle = title.trim().take(200)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Title is required"))
        }
        val safeKind = if (kind == "request") "request" else "broken_stream"
        return try {
            val payload = hashMapOf<String, Any>(
                "kind" to safeKind,
                "title" to cleanTitle,
                "status" to "pending",
                "mediaType" to mediaType.take(24),
                "contentId" to contentId.take(64),
                "serverName" to serverName.take(64),
                "note" to note.trim().take(400),
                "deviceId" to DeviceTelemetryManager.getDeviceId(context.applicationContext),
                "appVersion" to BuildConfig.VERSION_NAME,
                "createdAt" to System.currentTimeMillis()
            )
            if (season != null && season > 0) payload["season"] = season
            if (episode != null && episode > 0) payload["episode"] = episode

            FirebaseFirestore.getInstance()
                .collection("user_reports")
                .add(payload)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to submit report: ${e.message}")
            Result.failure(e)
        }
    }

    fun logPlaybackError(
        title: String,
        category: String,
        contentId: String = "",
        mediaType: String = "",
        episodeInfo: String = "",
        serverName: String = "",
        errorCode: String = "",
        message: String = ""
    ) {
        val cleanTitle = title.trim().ifBlank { "Unknown" }.take(200)
        val cleanCategory = category.trim().ifBlank { "unknown" }.take(60)
        val dedupeKey = "${cleanTitle.lowercase()}|$cleanCategory|${serverName.lowercase()}"
        val now = System.currentTimeMillis()
        val prev = recentErrorKeys[dedupeKey]
        if (prev != null && (now - prev) < ERROR_DEDUPE_MS) return
        recentErrorKeys[dedupeKey] = now

        scope.launch {
            try {
                val payload = hashMapOf<String, Any>(
                    "title" to cleanTitle,
                    "category" to cleanCategory,
                    "contentId" to contentId.take(64),
                    "mediaType" to mediaType.take(24),
                    "episodeInfo" to episodeInfo.take(40),
                    "serverName" to serverName.take(64),
                    "errorCode" to errorCode.take(40),
                    "message" to message.take(240),
                    "deviceModel" to "${Build.MANUFACTURER} ${Build.MODEL}".take(64),
                    "androidRelease" to "Android ${Build.VERSION.RELEASE}",
                    "appVersion" to BuildConfig.VERSION_NAME,
                    "createdAt" to now
                )
                FirebaseFirestore.getInstance()
                    .collection("playback_errors")
                    .add(payload)
            } catch (_: Throwable) {
                // Non-fatal telemetry write
            }
        }
    }

    fun logSearchEvent(query: String, resultCount: Int, category: String = "Home") {
        val clean = query.trim().take(120)
        if (clean.length < 2) return
        val key = "${clean.lowercase()}|$category|${if (resultCount == 0) 0 else 1}"
        val now = System.currentTimeMillis()
        val prev = recentSearchKeys[key]
        if (prev != null && (now - prev) < SEARCH_DEDUPE_MS) return
        recentSearchKeys[key] = now

        scope.launch {
            try {
                val payload = hashMapOf<String, Any>(
                    "query" to clean,
                    "category" to category.take(32),
                    "resultCount" to resultCount.coerceAtLeast(0),
                    "createdAt" to now
                )
                FirebaseFirestore.getInstance()
                    .collection("search_events")
                    .add(payload)
            } catch (_: Throwable) {
                // Non-fatal analytics write
            }
        }
    }
}
