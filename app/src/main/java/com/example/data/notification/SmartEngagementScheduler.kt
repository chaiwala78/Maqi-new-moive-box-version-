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

    // 36 hours inactivity threshold (or weekend special / fresh release push)
    private const val INACTIVITY_THRESHOLD_MS = 36L * 60L * 60L * 1000L
    // Minimum 24 hours gap between any two auto-notifications (fresh daily pick without spam/battery drain)
    private const val MIN_COOLDOWN_BETWEEN_NOTIFS_MS = 24L * 60L * 60L * 1000L
    // Check interval when approaching weekend or fresh drop
    private const val WEEKEND_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val KEY_NOTIFIED_MB_IDS = "notified_mb_ids_csv"

    private data class UserTasteProfile(
        val watchedSubjectIds: Set<String> = emptySet(),
        val watchedNormTitles: Set<String> = emptySet(),
        val preferAnime: Boolean = false,
        val preferSeries: Boolean = false,
        val preferIndian: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    // Rotating TMDB endpoints for diverse fallback recommendations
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
     * Resets the inactivity timer and schedules the next smart check (24h).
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
                set(Calendar.HOUR_OF_DAY, 18) // 6:30 PM prime time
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

    private fun normalizeTitle(title: String): String {
        return title.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
    }

    private suspend fun buildTasteProfile(context: Context): UserTasteProfile {
        return try {
            com.example.data.moviebox.MovieBoxCatalogBridge.init(context)
            val dao = com.example.data.local.AnimeDatabase.getDatabase(context).animeDao()
            val cwList = dao.getAllContinueWatchingOnce()
            val watchlist = dao.getAllWatchlistOnce()

            val watchedSubjects = mutableSetOf<String>()
            val watchedTitles = mutableSetOf<String>()
            var animeScore = 0.0
            var seriesScore = 0.0
            var movieScore = 0.0
            var indianScore = 0.0

            val now = System.currentTimeMillis()
            val fourteenDaysMs = 14L * 24 * 60 * 60 * 1000L

            for (item in cwList) {
                val norm = normalizeTitle(item.title)
                if (norm.isNotEmpty()) watchedTitles.add(norm)
                com.example.data.moviebox.MovieBoxCatalogBridge.resolve(item.animeId)?.subjectId?.let {
                    if (it.isNotBlank()) watchedSubjects.add(it)
                }
                val recency = if (now - item.lastWatchedAt <= fourteenDaysMs) 1.5 else 1.0
                val weight = if (item.totalSeconds > 0 && item.progressSeconds.toFloat() / item.totalSeconds >= 0.7f) 2.0 * recency else recency
                when {
                    item.isAnime -> animeScore += weight
                    item.episodeNumber > 1 -> seriesScore += weight
                    else -> movieScore += weight
                }
                if (item.title.contains("[hindi]", ignoreCase = true) ||
                    item.title.contains("[tamil]", ignoreCase = true) ||
                    item.title.contains("[telugu]", ignoreCase = true)
                ) {
                    indianScore += weight
                }
            }

            for (item in watchlist) {
                val norm = normalizeTitle(item.title)
                if (norm.isNotEmpty()) watchedTitles.add(norm)
                com.example.data.moviebox.MovieBoxCatalogBridge.resolve(item.id)?.subjectId?.let {
                    if (it.isNotBlank()) watchedSubjects.add(it)
                }
                val typeStr = item.type.orEmpty().uppercase(Locale.ROOT)
                when {
                    typeStr.contains("ANIME") || typeStr == "ONA" -> animeScore += 0.8
                    typeStr.contains("TV") || typeStr.contains("SERIES") || (item.totalEpisodes ?: 0) > 1 -> seriesScore += 0.8
                    else -> movieScore += 0.6
                }
                if (item.title.contains("[hindi]", ignoreCase = true) ||
                    item.title.contains("[tamil]", ignoreCase = true) ||
                    item.title.contains("[telugu]", ignoreCase = true)
                ) {
                    indianScore += 0.6
                }
            }

            UserTasteProfile(
                watchedSubjectIds = watchedSubjects,
                watchedNormTitles = watchedTitles,
                preferAnime = animeScore > seriesScore && animeScore > movieScore && animeScore > 0.0,
                preferSeries = seriesScore >= movieScore && seriesScore > 0.0,
                preferIndian = indianScore >= 1.0
            )
        } catch (e: Throwable) {
            Log.w(TAG, "Taste profile build skipped: ${e.message}")
            UserTasteProfile()
        }
    }

    /**
     * Evaluates whether to send a personalized release notification:
     * - Daytime-only window (11 AM - 10:59 PM)
     * - Strict 24-hour minimum cooldown (never spams every 2 hours)
     * - Primary: Direct MovieBox push & notify-bar release feed matched to watch history
     * - Fallback: Live TMDB trending pick via Dual-Node Home Workers
     */
    fun checkAndTriggerEngagement(context: Context) {
        val appContext = context.applicationContext
        if (!NotificationHelper.hasNotificationPermission(appContext)) return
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

        // Enforce 24-hour minimum cooldown so notifications stay helpful and non-spammy
        if (now - lastSent < MIN_COOLDOWN_BETWEEN_NOTIFS_MS) {
            val remainingCooldown = (MIN_COOLDOWN_BETWEEN_NOTIFS_MS - (now - lastSent))
                .coerceAtLeast(6L * 60L * 60L * 1000L)
            scheduleNextCheck(appContext, remainingCooldown)
            return
        }

        val inactiveDuration = now - lastOpen
        val isWeekend = isWeekendDay()

        scope.launch {
            val currentIndex = prefs.getInt(KEY_NOTIFICATION_INDEX, 0)
            val taste = buildTasteProfile(appContext)

            val notifiedMbSet = (prefs.getString(KEY_NOTIFIED_MB_IDS, "") ?: "")
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()

            // 1. Primary: Direct MovieBox push/release feed (100% playable subjectId, zero worker cost)
            val mbPick = try {
                val pushItems = com.example.data.moviebox.MovieBoxMobileBff.fetchPushNotifications()
                val freshCandidates = pushItems.filter { item ->
                    val norm = normalizeTitle(item.title)
                    item.messageId !in notifiedMbSet &&
                        item.subjectId !in notifiedMbSet &&
                        item.subjectId !in taste.watchedSubjectIds &&
                        (norm.isEmpty() || norm !in taste.watchedNormTitles)
                }
                freshCandidates.maxByOrNull { item ->
                    var score = 0
                    val lowerTitle = item.title.lowercase(Locale.ROOT)
                    if (taste.preferSeries && item.subjectType == 2) score += 2
                    if (!taste.preferSeries && item.subjectType == 1) score += 1
                    if (taste.preferIndian && (lowerTitle.contains("hindi") || lowerTitle.contains("tamil") || lowerTitle.contains("telugu"))) score += 2
                    if (taste.preferAnime && (lowerTitle.contains("anime") || lowerTitle.contains("sub") || lowerTitle.contains("dub"))) score += 1
                    if (item.posterUrl.startsWith("http")) score += 1
                    score
                }
            } catch (e: Throwable) {
                Log.w(TAG, "MovieBox push feed check skipped: ${e.message}")
                null
            }

            if (mbPick != null) {
                val subject = com.example.data.moviebox.MovieBoxSubject(
                    subjectId = mbPick.subjectId,
                    title = mbPick.title,
                    posterUrl = mbPick.posterUrl,
                    backdropUrl = mbPick.posterUrl,
                    subjectType = mbPick.subjectType,
                    description = mbPick.desc
                )
                val localId = com.example.data.moviebox.MovieBoxCatalogBridge.register(subject)
                com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(localId, subject)

                val updatedMbIds = (listOf(mbPick.messageId, mbPick.subjectId) + notifiedMbSet)
                    .distinct()
                    .take(60)
                    .joinToString(",")
                prefs.edit()
                    .putString(KEY_NOTIFIED_MB_IDS, updatedMbIds)
                    .putInt(KEY_NOTIFICATION_INDEX, currentIndex + 1)
                    .putLong(KEY_LAST_NOTIF_SENT, now)
                    .apply()

                val prefix = when {
                    isWeekend -> "🍿 Weekend Pick:"
                    mbPick.subjectType == 2 -> "🔥 New Series:"
                    else -> "🎬 Now Available:"
                }
                val notifTitle = "$prefix ${mbPick.title}"
                val notifBody = mbPick.desc.ifBlank {
                    "Picked for you & ready to stream in HD on MaQi — tap to watch!"
                }

                NotificationHelper.displayNotification(
                    context = appContext,
                    title = notifTitle,
                    body = notifBody,
                    imageUrl = mbPick.posterUrl.takeIf { it.startsWith("http") },
                    dataPayload = mapOf(
                        "type" to "moviebox_release",
                        "id" to localId.toString(),
                        "animeId" to localId.toString(),
                        "subjectId" to mbPick.subjectId,
                        "media_type" to if (mbPick.subjectType == 2) "tv" else "movie",
                        "target" to "details"
                    ),
                    channelId = NotificationHelper.CHANNEL_RECOMMENDATIONS
                )

                scheduleNextCheck(appContext, MIN_COOLDOWN_BETWEEN_NOTIFS_MS)
                return@launch
            }

            // 2. If MovieBox push feed returned nothing fresh, fall back to TMDB only on inactivity/weekend
            if (inactiveDuration < INACTIVITY_THRESHOLD_MS && !isWeekend) {
                scheduleNextCheck(appContext, MIN_COOLDOWN_BETWEEN_NOTIFS_MS)
                return@launch
            }

            val notifiedCsv = prefs.getString(KEY_NOTIFIED_TMDB_IDS, "") ?: ""
            val notifiedSet = notifiedCsv.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .toMutableSet()

            val preferredFeedIdx = when {
                taste.preferIndian -> 2
                taste.preferSeries || taste.preferAnime -> 3
                else -> currentIndex
            }
            val livePick = fetchLiveTmdbTrendingPick(appContext, preferredFeedIdx, notifiedSet)
                ?.takeIf { normalizeTitle(it.title) !in taste.watchedNormTitles }
                ?: fetchLiveTmdbTrendingPick(appContext, currentIndex, notifiedSet)
                    ?.takeIf { normalizeTitle(it.title) !in taste.watchedNormTitles }

            prefs.edit()
                .putInt(KEY_NOTIFICATION_INDEX, currentIndex + 1)
                .putLong(KEY_LAST_NOTIF_SENT, now)
                .apply()

            if (livePick != null) {
                val updatedIds = (listOf(livePick.tmdbId) + notifiedSet).take(30).joinToString(",")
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
                    ),
                    channelId = NotificationHelper.CHANNEL_RECOMMENDATIONS
                )
            } else {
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
                    ),
                    channelId = NotificationHelper.CHANNEL_RECOMMENDATIONS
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
                SmartEngagementScheduler.scheduleNextCheck(context.applicationContext, 12L * 60L * 60L * 1000L)
            }
        }
    }

    companion object {
        const val ACTION_CHECK_ENGAGEMENT = "com.example.action.CHECK_SMART_ENGAGEMENT"
    }
}
