package com.example.data.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Smart TMDB-Powered Auto-Engagement & Weekend Blockbuster Scheduler.
 *
 * Features:
 * 1. Zero-Annoyance Smart Timing:
 *    - Triggers when the user has been inactive for >= 48 hours, OR
 *    - Triggers a "Weekend Special Pick" on Saturday/Sunday evenings (if no notification was sent in the last 36h).
 *    - Strictly enforces a minimum 36-hour cooldown between automatic notifications so users are NEVER spammed daily.
 * 2. Live TMDB Trending Fetch (Dual-Node Zero-Secret Home Edge Workers + Resilient DoH DNS):
 *    - Pulls live trending Movies, Web Series, Indian Blockbusters, and Anime via HMAC-signed Home Workers.
 *    - Zero TMDB API keys in APK — automatically fails over between Home Node #1 and Home Node #2.
 *    - Extracts real Title, Rating (★), Overview, and HD Backdrop/Poster (`w780`).
 *    - Remembers the last 25 notified TMDB IDs on-device so the same title is NEVER repeated.
 * 3. Rich BigPicture Banner + 1-Tap Deep-Link:
 *    - Displays a full-width HD poster banner in the Android notification shade.
 *    - Tapping the notification opens MaQi directly on that Movie/Series details page.
 */
object SmartEngagementScheduler {

    private const val TAG = "SmartEngagement"
    private const val PREFS_NAME = "maqi_engagement_prefs"
    private const val KEY_LAST_APP_OPEN = "last_app_open_timestamp"
    private const val KEY_LAST_NOTIF_SENT = "last_notif_sent_timestamp"
    private const val KEY_NOTIFICATION_INDEX = "notification_rotation_index"
    private const val KEY_NOTIFIED_TMDB_IDS = "notified_tmdb_ids_csv"
    private const val KEY_ENABLED = "smart_engagement_enabled"

    // 48 hours inactivity threshold
    private const val INACTIVITY_THRESHOLD_MS = 48L * 60L * 60L * 1000L
    // Minimum 36 hours gap between any two auto-notifications (prevents daily annoyance)
    private const val MIN_COOLDOWN_BETWEEN_NOTIFS_MS = 36L * 60L * 60L * 1000L
    // Weekend check interval (24 hours when landing on Sat/Sun evening)
    private const val WEEKEND_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    // Rotating TMDB endpoints for diverse recommendations (Global Trending, Blockbuster Movies, Indian Hits, Top Series/Anime)
    private val TMDB_FEEDS = listOf(
        "trending/all/day",
        "trending/movie/week",
        "discover/movie?with_original_language=hi&sort_by=popularity.desc",
        "trending/tv/week"
    )

    data class EngagementTemplate(
        val title: String,
        val body: String,
        val category: String
    )

    private val FALLBACK_TEMPLATES = listOf(
        EngagementTemplate(
            title = "Weekend Binge Time! 🍿",
            body = "Discover new trending Web Series, Blockbuster Movies & Anime hits streaming on MaQi.",
            category = "all"
        ),
        EngagementTemplate(
            title = "Looking for something great to watch? 🎬",
            body = "Fresh blockbuster cinema releases and top-rated web series episodes are ready for you!",
            category = "movies_series"
        ),
        EngagementTemplate(
            title = "New Releases Alert! 🔥",
            body = "Trending movies, hit web series, and hot anime episodes are now live in Full HD.",
            category = "all"
        )
    )

    data class LiveTmdbPick(
        val tmdbId: Int,
        val title: String,
        val overview: String,
        val rating: Double,
        val mediaType: String,
        val imageUrl: String
    )

    /**
     * Called whenever the user opens or resumes the application.
     * Resets the inactivity timer and schedules the next smart check (24h for Weekend Special or 48h for Inactivity).
     */
    fun recordAppOpen(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        prefs.edit()
            .putLong(KEY_LAST_APP_OPEN, now)
            .putBoolean(KEY_ENABLED, true)
            .apply()

        val nextDelay = if (isWeekendApproachingOrActive()) {
            WEEKEND_CHECK_INTERVAL_MS
        } else {
            INACTIVITY_THRESHOLD_MS
        }
        scheduleNextCheck(appContext, nextDelay)
    }

    private fun isWeekendApproachingOrActive(): Boolean {
        return try {
            val day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
            day == Calendar.FRIDAY || day == Calendar.SATURDAY || day == Calendar.SUNDAY
        } catch (_: Throwable) {
            false
        }
    }

    private fun isWeekendDay(): Boolean {
        return try {
            val cal = Calendar.getInstance()
            val day = cal.get(Calendar.DAY_OF_WEEK)
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            (day == Calendar.SATURDAY || day == Calendar.SUNDAY) && hour in 11..22
        } catch (_: Throwable) {
            false
        }
    }

    private fun isAllowedDaytimeHour(): Boolean {
        return try {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour in 11..22 // Only between 11:00 AM and 10:59 PM local time
        } catch (_: Throwable) {
            true
        }
    }

    private fun getDelayUntilNextEveningMs(): Long {
        return try {
            val now = Calendar.getInstance()
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 18) // 6:00 PM prime time
                set(Calendar.MINUTE, 30)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (before(now)) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            (target.timeInMillis - now.timeInMillis).coerceAtLeast(60 * 60 * 1000L)
        } catch (_: Throwable) {
            12L * 60L * 60L * 1000L
        }
    }

    /**
     * Evaluates whether to send a notification (48h inactivity OR Weekend Special),
     * enforces a 36-hour minimum cooldown and daytime-only window (11 AM - 10 PM),
     * then fetches a live non-repeating TMDB Trending Movie/Series with HD Poster Banner.
     */
    fun checkAndTriggerEngagement(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_ENABLED, true)
        if (!enabled) return

        // Never disturb users late at night or early morning — defer to 6:30 PM
        if (!isAllowedDaytimeHour()) {
            scheduleNextCheck(appContext, getDelayUntilNextEveningMs())
            return
        }

        val now = System.currentTimeMillis()
        val lastOpen = prefs.getLong(KEY_LAST_APP_OPEN, now)
        val lastSent = prefs.getLong(KEY_LAST_NOTIF_SENT, 0L)

        // Enforce 36-hour minimum cooldown so notifications never feel spammy
        if (now - lastSent < MIN_COOLDOWN_BETWEEN_NOTIFS_MS) {
            val remainingCooldown = (MIN_COOLDOWN_BETWEEN_NOTIFS_MS - (now - lastSent))
                .coerceAtLeast(6L * 60L * 60L * 1000L)
            scheduleNextCheck(appContext, remainingCooldown)
            return
        }

        val inactiveDuration = now - lastOpen
        val isWeekend = isWeekendDay()

        // Trigger ONLY if user has been inactive for >= 48 hours OR it is a Weekend (Sat/Sun daytime/evening)
        if (inactiveDuration < INACTIVITY_THRESHOLD_MS && !isWeekend) {
            val remainingToInactivity = (INACTIVITY_THRESHOLD_MS - inactiveDuration)
                .coerceAtLeast(6L * 60L * 60L * 1000L)
            scheduleNextCheck(appContext, remainingToInactivity)
            return
        }

        scope.launch {
            val currentIndex = prefs.getInt(KEY_NOTIFICATION_INDEX, 0)
            val notifiedCsv = prefs.getString(KEY_NOTIFIED_TMDB_IDS, "") ?: ""
            val notifiedSet = notifiedCsv.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .toMutableSet()

            val livePick = fetchLiveTmdbTrendingPick(appContext, currentIndex, notifiedSet)

            prefs.edit()
                .putInt(KEY_NOTIFICATION_INDEX, currentIndex + 1)
                .putLong(KEY_LAST_NOTIF_SENT, now)
                .apply()

            if (livePick != null) {
                // Save TMDB ID so we never repeat the same movie/series to this user
                val updatedIds = (listOf(livePick.tmdbId) + notifiedSet).take(25).joinToString(",")
                prefs.edit().putString(KEY_NOTIFIED_TMDB_IDS, updatedIds).apply()

                val ratingBadge = if (livePick.rating >= 5.0) {
                    String.format(Locale.US, " ★ %.1f", livePick.rating)
                } else {
                    ""
                }

                val prefix = when {
                    isWeekend -> "🍿 Weekend Pick:"
                    livePick.mediaType == "tv" -> "🔥 Trending Series:"
                    else -> "🎬 Trending #1 Today:"
                }

                val notifTitle = "$prefix ${livePick.title}$ratingBadge"
                val notifBody = livePick.overview.ifBlank {
                    "Now streaming in Full HD on MaQi — tap to watch instantly!"
                }

                NotificationHelper.displayNotification(
                    context = appContext,
                    title = notifTitle,
                    body = notifBody,
                    imageUrl = livePick.imageUrl,
                    dataPayload = mapOf(
                        "type" to "tmdb_engagement",
                        "id" to livePick.tmdbId.toString(),
                        "animeId" to livePick.tmdbId.toString(),
                        "media_type" to livePick.mediaType,
                        "target" to "details"
                    )
                )
            } else {
                // Offline fallback
                val template = FALLBACK_TEMPLATES[currentIndex % FALLBACK_TEMPLATES.size]
                NotificationHelper.displayNotification(
                    context = appContext,
                    title = template.title,
                    body = template.body,
                    imageUrl = null,
                    dataPayload = mapOf(
                        "type" to "engagement",
                        "category" to template.category,
                        "target" to "home"
                    )
                )
            }

            scheduleNextCheck(appContext, INACTIVITY_THRESHOLD_MS)
        }
    }

    /**
     * Fetches a live, non-repeated trending Movie/Series via MaQi's HMAC-signed Dual-Node Home Edge Workers
     * (automatic failover between Home Account #1 and Home Account #2 — zero TMDB keys in APK).
     */
    private fun fetchLiveTmdbTrendingPick(
        context: Context,
        rotationIndex: Int,
        alreadyNotifiedIds: Set<Int>
    ): LiveTmdbPick? {
        val feedPath = TMDB_FEEDS[rotationIndex % TMDB_FEEDS.size]
        val separator = if (feedPath.contains("?")) "&" else "?"
        val querySuffix = "$feedPath${separator}language=en-US"

        val primaryBase = AppSecurityUtil.getWorkerTmdbBaseUrl().trimEnd('/')
        val secondaryBase = AppSecurityUtil.getSecondaryWorkerTmdbBaseUrl().trimEnd('/')
        val preferredHost = AppSecurityUtil.getPreferredHomeWorkerHost(context)

        val candidateBases = if (secondaryBase.isNotBlank() && secondaryBase.contains(preferredHost, ignoreCase = true)) {
            listOf(secondaryBase, primaryBase)
        } else {
            listOfNotNull(primaryBase.takeIf { it.isNotBlank() }, secondaryBase.takeIf { it.isNotBlank() })
        }.distinct()

        for (base in candidateBases) {
            parseTmdbFeedUrl(context, "$base/$querySuffix", alreadyNotifiedIds)?.let { return it }
        }
        return null
    }

    private fun parseTmdbFeedUrl(
        context: Context,
        url: String,
        alreadyNotifiedIds: Set<Int>
    ): LiveTmdbPick? {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
            val preliminary = reqBuilder.build()
            AppSecurityUtil.attachSecureWorkerHeaders(
                builder = reqBuilder,
                url = preliminary.url,
                method = "GET",
                context = context
            )
            val req = reqBuilder.build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bodyStr = resp.body?.string() ?: return null
                val json = JSONObject(bodyStr)
                val results = json.optJSONArray("results") ?: return null

                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val id = item.optInt("id", 0)
                    if (id <= 0 || alreadyNotifiedIds.contains(id)) continue

                    val mediaTypeRaw = item.optString("media_type", "")
                    if (mediaTypeRaw == "person") continue

                    val title = item.optString("title").ifBlank { item.optString("name") }.trim()
                    if (title.isBlank()) continue

                    val backdrop = item.optString("backdrop_path", "").takeIf { it.startsWith("/") }
                    val poster = item.optString("poster_path", "").takeIf { it.startsWith("/") }
                    val chosenPath = backdrop ?: poster ?: continue

                    val overviewRaw = item.optString("overview", "").trim()
                    val cleanOverview = if (overviewRaw.length > 135) {
                        overviewRaw.take(132).trimEnd() + "…"
                    } else {
                        overviewRaw
                    }

                    val rating = item.optDouble("vote_average", 0.0)
                    val mediaType = if (mediaTypeRaw == "tv" || item.has("first_air_date")) "tv" else "movie"

                    return LiveTmdbPick(
                        tmdbId = id,
                        title = title,
                        overview = cleanOverview,
                        rating = rating,
                        mediaType = mediaType,
                        imageUrl = "https://image.tmdb.org/t/p/w780$chosenPath"
                    )
                }
                null
            }
        } catch (e: Throwable) {
            Log.w(TAG, "TMDB live notification pick fetch skipped: ${e.message}")
            null
        }
    }

    /**
     * Schedules inexact alarm via AlarmManager.
     */
    fun scheduleNextCheck(context: Context, delayMs: Long) {
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, EngagementAlarmReceiver::class.java).apply {
                action = EngagementAlarmReceiver.ACTION_CHECK_ENGAGEMENT
            }

            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                8821,
                intent,
                flags
            )

            val triggerAtMillis = System.currentTimeMillis() + delayMs

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }

            Log.d(TAG, "Scheduled next smart TMDB engagement check in ${delayMs / (1000 * 60)} minutes.")
        } catch (e: Exception) {
            Log.w(TAG, "Could not schedule engagement alarm: ${e.message}")
        }
    }
}

/**
 * BroadcastReceiver triggered by AlarmManager to evaluate user inactivity & weekend specials.
 */
class EngagementAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        Log.d("EngagementAlarmReceiver", "Received alarm trigger: ${intent?.action}")
        when (intent?.action) {
            ACTION_CHECK_ENGAGEMENT -> {
                SmartEngagementScheduler.checkAndTriggerEngagement(context.applicationContext)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // Re-arm schedule after device boot or app update
                SmartEngagementScheduler.scheduleNextCheck(context.applicationContext, 24L * 60L * 60L * 1000L)
            }
        }
    }

    companion object {
        const val ACTION_CHECK_ENGAGEMENT = "com.example.action.CHECK_SMART_ENGAGEMENT"
    }
}
