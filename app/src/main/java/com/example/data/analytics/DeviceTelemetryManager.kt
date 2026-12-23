package com.example.data.analytics

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.ProfileSyncManager
import com.example.data.security.AppSecurityUtil
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Lightweight, Privacy-First Device Presence & Version Tracker for MaQi.
 *
 * Tracks ONLY essential device & account status:
 * - Real Device Brand & Model (strictly ignores Android Studio / SDK emulators)
 * - Android OS Version (e.g., Android 14 / API 34)
 * - Installed App Version (e.g., v1.2 / Code 3)
 * - Login Status (Signed-In User vs Guest)
 * - Last Active Timestamp
 *
 * Zero search query logging, zero watched-title history logging, and zero network calls
 * during video playback or search.
 */
object DeviceTelemetryManager {
    private const val TAG = "DeviceTelemetryManager"
    private const val PREFS_NAME = "maqi_device_prefs"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_FIRST_SEEN = "first_seen_timestamp"
    private const val KEY_LAST_EDGE_PING = "last_edge_ping_ms"
    private const val KEY_LAST_EDGE_PING_DAY = "last_edge_ping_utc_day"
    private const val KEY_CACHED_IS_GUEST = "cached_is_guest"
    private const val KEY_CACHED_APP_VERSION = "cached_app_version"
    private const val KEY_TOTAL_PLAYS = "telemetry_total_plays"
    private const val KEY_GUEST_PROMPT_DISMISSED_AT = "guest_prompt_dismissed_at_ms"

    // Cloudflare D1 Edge telemetry: max once per UTC day (24h fallback) so 25k-50k DAU stay inside CF free limits.
    private const val EDGE_PING_THROTTLE_MS = 24 * 60 * 60 * 1000L
    // 12 hours cooldown for soft guest login prompt once dismissed
    private const val GUEST_PROMPT_COOLDOWN_MS = 12 * 60 * 60 * 1000L

    private val _shouldShowGuestLoginPrompt = kotlinx.coroutines.flow.MutableStateFlow(false)
    val shouldShowGuestLoginPrompt: kotlinx.coroutines.flow.StateFlow<Boolean> = _shouldShowGuestLoginPrompt

    private val _guestPromptSubtitle = kotlinx.coroutines.flow.MutableStateFlow(
        "Save your Watch History & Watchlist across devices — 1-Tap Google Sign-In auto-merges your guest progress!"
    )
    val guestPromptSubtitle: kotlinx.coroutines.flow.StateFlow<String> = _guestPromptSubtitle

    private val _guestTotalPlays = kotlinx.coroutines.flow.MutableStateFlow(0)
    val guestTotalPlays: kotlinx.coroutines.flow.StateFlow<Int> = _guestTotalPlays

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient by lazy {
        AppSecurityUtil.applyReleaseHttpHardening(
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
        ).build()
    }

    /**
     * Detects Android Studio / Cloud emulators (e.g., Google sdk_gphone64_arm64) so test
     * environments never pollute real production device analytics.
     */
    fun isEmulatorDevice(): Boolean {
        val model = Build.MODEL.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        val product = Build.PRODUCT.lowercase()
        val fingerprint = Build.FINGERPRINT.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        return model.contains("sdk_gphone") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            product.contains("sdk_gphone") ||
            product.contains("vbox86p") ||
            product.contains("emulator") ||
            fingerprint.startsWith("generic") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            (manufacturer.contains("google") && model.contains("sdk"))
    }

    /**
     * Retrieves or generates a persistent device UUID.
     */
    fun getDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId.isNullOrBlank()) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit()
                .putString(KEY_DEVICE_ID, deviceId)
                .putLong(KEY_FIRST_SEEN, System.currentTimeMillis())
                .apply()
        }
        return deviceId
    }

    /**
     * Called on app startup to record device presence (skipped on emulators).
     */
    fun syncTelemetry(context: Context, forceSync: Boolean = false) {
        if (isEmulatorDevice()) return
        val appContext = context.applicationContext
        scope.launch {
            try {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                _guestTotalPlays.value = prefs.getInt(KEY_TOTAL_PLAYS, 0)
                syncDevicePresence(
                    appContext = appContext,
                    forceFirestoreSync = forceSync
                )
            } catch (e: Throwable) {
                Log.w(TAG, "Error in syncTelemetry: ${e.message}")
            }
        }
    }

    /**
     * Local-only play counter to trigger the gentle Guest-to-Google-Login backup prompt.
     * Does NOT send watched titles or network telemetry calls.
     */
    fun trackMediaPlay(
        context: Context,
        title: String,
        category: String,
        server: String,
        episodeInfo: String = ""
    ) {
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        scope.launch {
            try {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val totalPlays = prefs.getInt(KEY_TOTAL_PLAYS, 0) + 1
                _guestTotalPlays.value = totalPlays
                prefs.edit().putInt(KEY_TOTAL_PLAYS, totalPlays).apply()

                val isLoggedIn = ProfileSyncManager.isLoggedIn.value
                val lastDismissed = prefs.getLong(KEY_GUEST_PROMPT_DISMISSED_AT, 0L)
                if (!isLoggedIn && (totalPlays == 3 || (totalPlays > 3 && totalPlays % 6 == 0)) && (now - lastDismissed > GUEST_PROMPT_COOLDOWN_MS)) {
                    _guestPromptSubtitle.value =
                        "You've streamed $totalPlays titles as a Guest! Sign in with 1-Tap Google so your Watch History & Watchlist stay backed up forever."
                    _shouldShowGuestLoginPrompt.value = true
                }
            } catch (_: Throwable) {}
        }
    }

    /**
     * No-op for privacy & zero unnecessary data collection.
     */
    @Suppress("UNUSED_PARAMETER")
    fun trackSearch(
        context: Context,
        query: String,
        category: String = "Home"
    ) {
        // Intentionally empty: search queries are no longer collected.
    }

    /**
     * Triggered when a Guest adds a Movie, Series, or Anime to their Watchlist.
     */
    fun onGuestWatchlistAdded(context: Context, title: String) {
        if (ProfileSyncManager.isLoggedIn.value) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastDismissed = prefs.getLong(KEY_GUEST_PROMPT_DISMISSED_AT, 0L)
        if (now - lastDismissed > GUEST_PROMPT_COOLDOWN_MS) {
            _guestPromptSubtitle.value =
                "\"${title.take(32)}\" saved to your device! Sign in with 1-Tap Google to sync your Watchlist & Watch History to the cloud."
            _shouldShowGuestLoginPrompt.value = true
        }
    }

    /**
     * Dismisses the soft Guest-to-User prompt for 12 hours.
     */
    fun dismissGuestLoginPrompt(context: Context) {
        _shouldShowGuestLoginPrompt.value = false
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_GUEST_PROMPT_DISMISSED_AT, System.currentTimeMillis()).apply()
    }

    /**
     * Called whenever a user logs in to immediately update their status from Guest to Signed In.
     */
    @Suppress("UNUSED_PARAMETER")
    fun onUserLogin(context: Context, uid: String?) {
        _shouldShowGuestLoginPrompt.value = false
        syncTelemetry(context, forceSync = true)
    }

    private fun syncDevicePresence(
        appContext: Context,
        forceFirestoreSync: Boolean = false
    ) {
        if (isEmulatorDevice()) return

        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val deviceId = getDeviceId(appContext)
        val firstSeenAt = prefs.getLong(KEY_FIRST_SEEN, System.currentTimeMillis())
        val now = System.currentTimeMillis()

        val authUser = try { FirebaseAuth.getInstance().currentUser } catch (_: Throwable) { null }
        val uid = authUser?.uid ?: ProfileSyncManager.currentUserUid.value
        val isGuest = (authUser == null && uid.isNullOrBlank())
        val cachedIsGuest = prefs.getBoolean(KEY_CACHED_IS_GUEST, true)
        val cachedAppVersion = prefs.getString(KEY_CACHED_APP_VERSION, "") ?: ""

        val brand = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }.trim()
        val rawModel = Build.MODEL.trim()
        val deviceModel = if (rawModel.startsWith(brand, ignoreCase = true)) {
            rawModel
        } else {
            "$brand $rawModel".trim()
        }
        val androidRelease = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val currentAppVersion = BuildConfig.VERSION_NAME
        val currentVersionCode = BuildConfig.VERSION_CODE

        val utcDay = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(now))

        val payloadJson = JSONObject().apply {
            put("deviceId", deviceId)
            put("isGuest", isGuest)
            put("deviceModel", deviceModel)
            put("androidVersion", Build.VERSION.SDK_INT)
            put("androidRelease", androidRelease)
            put("appVersion", currentAppVersion)
            put("appVersionCode", currentVersionCode)
            put("firstSeenAt", firstSeenAt)
            put("lastActiveTimestamp", now)
            put("lastActiveDay", utcDay)
            put("eventType", "app_open")
            if (!uid.isNullOrBlank()) {
                put("uid", uid)
            }
        }

        val stateChanged = forceFirestoreSync ||
            (isGuest != cachedIsGuest) ||
            (currentAppVersion != cachedAppVersion)

        // Primary & sole presence sink: Cloudflare D1 Edge Telemetry Worker (HMAC-SHA256 signed).
        // Zero routine Firestore / RTDB heartbeat writes so Firebase Spark quota stays 100% free.
        val lastEdgePing = prefs.getLong(KEY_LAST_EDGE_PING, 0L)
        val lastEdgePingDay = prefs.getString(KEY_LAST_EDGE_PING_DAY, "") ?: ""
        val shouldPingEdge = stateChanged ||
            (lastEdgePingDay != utcDay) ||
            (lastEdgePing == 0L) ||
            (now - lastEdgePing >= EDGE_PING_THROTTLE_MS)

        if (!shouldPingEdge) return

        try {
            val workerBase = AppSecurityUtil.getTelemetryWorkerBaseUrl().trimEnd('/')
            val pingUrl = "$workerBase/ping".toHttpUrlOrNull() ?: return
            val reqBuilder = Request.Builder()
                .url(pingUrl)
                .post(payloadJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Accept", "application/json")
                .header("User-Agent", "MaQi-Android/${BuildConfig.VERSION_NAME}")
            AppSecurityUtil.attachSecureWorkerHeaders(reqBuilder, pingUrl, "POST", appContext)

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    prefs.edit()
                        .putLong(KEY_LAST_EDGE_PING, now)
                        .putString(KEY_LAST_EDGE_PING_DAY, utcDay)
                        .putBoolean(KEY_CACHED_IS_GUEST, isGuest)
                        .putString(KEY_CACHED_APP_VERSION, currentAppVersion)
                        .apply()
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Cloudflare D1 telemetry ping skipped: ${e.message}")
        }
    }
}
