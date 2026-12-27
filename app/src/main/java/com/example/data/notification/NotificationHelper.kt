package com.example.data.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ProfileSyncManager
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Centralized Notification Manager for MaQi app.
 * Handles channel creation, FCM token management, and rich notification display.
 */
object NotificationHelper {
    private const val TAG = "NotificationHelper"

    const val CHANNEL_ID = "maqi_notifications"
    const val CHANNEL_NAME = "MaQi Notifications"
    const val CHANNEL_DESCRIPTION = "General announcements and alerts from MaQi"

    const val CHANNEL_RECOMMENDATIONS = "maqi_recommendations"
    const val CHANNEL_RECOMMENDATIONS_NAME = "New Movies, Anime & Shows"
    const val CHANNEL_RECOMMENDATIONS_DESCRIPTION = "Personalized alerts for new releases matching what you watch"

    const val CHANNEL_UPDATES = "maqi_updates"
    const val CHANNEL_UPDATES_NAME = "App Updates"
    const val CHANNEL_UPDATES_DESCRIPTION = "Notifications when a new MaQi version is available"

    const val EXTRA_OPEN_UPDATE = "extra_open_update"
    private const val UPDATE_NOTIFICATION_ID = 9101

    private val notificationIdGenerator = AtomicInteger(1001)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isInitialized = false
    private var isInitializing = false

    private const val KEY_LAST_SYNCED_TOKEN_SIG = "fcm_last_synced_sig"
    private const val KEY_LAST_TOKEN_SYNC_MS = "fcm_last_sync_ms"
    private const val TOKEN_RESYNC_INTERVAL_MS = 30L * 24 * 60 * 60 * 1000L
    private const val KEY_LAST_BROADCAST_CHECK_MS = "last_broadcast_check_ms"
    private const val BROADCAST_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000L

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /**
     * Initializes and registers notification channels on Android 8.0 (API 26) and above.
     */
    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (notificationManager != null) {
                val brandLight = ContextCompat.getColor(context, R.color.brand_red)

                val generalChannel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESCRIPTION
                    enableLights(true)
                    lightColor = brandLight
                    enableVibration(true)
                    setShowBadge(true)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                }

                val recChannel = NotificationChannel(
                    CHANNEL_RECOMMENDATIONS,
                    CHANNEL_RECOMMENDATIONS_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_RECOMMENDATIONS_DESCRIPTION
                    enableLights(true)
                    lightColor = brandLight
                    enableVibration(true)
                    setShowBadge(true)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                }

                val updateChannel = NotificationChannel(
                    CHANNEL_UPDATES,
                    CHANNEL_UPDATES_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_UPDATES_DESCRIPTION
                    enableLights(true)
                    lightColor = brandLight
                    enableVibration(true)
                    setShowBadge(true)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                }

                notificationManager.createNotificationChannel(generalChannel)
                notificationManager.createNotificationChannel(recChannel)
                notificationManager.createNotificationChannel(updateChannel)
                Log.d(TAG, "Notification channels created/verified.")
            }
        }
    }

    /**
     * Retrieves the current FCM device token and subscribes to global notification topics.
     * Guarded against redundant executions and handles TOO_MANY_REGISTRATIONS gracefully.
     */
    @Synchronized
    fun initializeFcm(context: Context) {
        createNotificationChannel(context)

        // Prevent repeated redundant token calls within the same process session
        if (isInitialized || isInitializing) return
        isInitializing = true

        val prefs = context.getSharedPreferences("maqi_fcm_prefs", Context.MODE_PRIVATE)
        val cachedToken = prefs.getString("fcm_token", null)

        // If Firebase isn't initialized or available on device, exit cleanly
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            isInitializing = false
            return
        }

        // If we already have a cached token, sync it directly and avoid re-registering
        if (!cachedToken.isNullOrBlank()) {
            saveToken(context, cachedToken)
            val alreadySubscribed = prefs.getBoolean("topics_subscribed_v2", false)
            if (alreadySubscribed) {
                isInitialized = true
                isInitializing = false
                return
            }
        }

        try {
            val fcm = FirebaseMessaging.getInstance()
            // Enable auto-init programmatically only if needed
            fcm.isAutoInitEnabled = false

            fcm.token.addOnCompleteListener { task ->
                isInitializing = false
                if (!task.isSuccessful) {
                    val ex = task.exception
                    val errorMsg = ex?.message ?: ex?.cause?.message ?: ""
                    Log.w(TAG, "Fetching FCM registration token failed (gracefully handled): $errorMsg")
                    // Do not retry repeatedly when TOO_MANY_REGISTRATIONS is hit by Play Services
                    isInitialized = true
                    return@addOnCompleteListener
                }

                isInitialized = true
                val token = task.result
                if (!token.isNullOrBlank()) {
                    Log.d(TAG, "FCM Device Token initialized successfully.")
                    saveToken(context, token)

                    val alreadySubscribed = prefs.getBoolean("topics_subscribed_v2", false)
                    if (!alreadySubscribed) {
                        try {
                            val topics = listOf("all_users", "releases", "announcements")
                            var remaining = topics.size
                            var allOk = true
                            topics.forEach { topic ->
                                fcm.subscribeToTopic(topic).addOnCompleteListener { subTask ->
                                    if (!subTask.isSuccessful) allOk = false
                                    remaining -= 1
                                    if (remaining == 0 && allOk) {
                                        prefs.edit()
                                            .putBoolean("topics_subscribed_v1", true)
                                            .putBoolean("topics_subscribed_v2", true)
                                            .apply()
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Topic subscription skipped: ${e.message}")
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            isInitializing = false
            isInitialized = true
            Log.w(TAG, "FCM initialization handled safely: ${e.message}")
        }
    }

    /**
     * Saves or syncs the FCM token to Firestore ONLY when token/uid/version changes or 7d heartbeat expires.
     * Prevents ~10k-20k redundant daily Firestore writes at 10k DAU.
     */
    fun saveToken(context: Context, token: String) {
        scope.launch {
            try {
                // Save locally
                val prefs = context.getSharedPreferences("maqi_fcm_prefs", Context.MODE_PRIVATE)
                prefs.edit().putString("fcm_token", token).apply()

                val authUser = try { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser } catch (e: Exception) { null }
                val uid = authUser?.uid ?: ProfileSyncManager.currentUserUid.value
                val now = System.currentTimeMillis()
                val currentSig = "$token|${uid.orEmpty()}|${com.example.BuildConfig.VERSION_NAME}"
                val lastSyncedSig = prefs.getString(KEY_LAST_SYNCED_TOKEN_SIG, null)
                val lastSyncedAt = prefs.getLong(KEY_LAST_TOKEN_SYNC_MS, 0L)

                if (lastSyncedSig == currentSig && (now - lastSyncedAt) < TOKEN_RESYNC_INTERVAL_MS) {
                    return@launch
                }

                // Only sync FCM token onto users/{uid} for logged-in users.
                // Broadcasts use the free unlimited FCM topic `all_users`, eliminating the `fcm_tokens` collection write flood.
                if (uid.isNullOrBlank()) {
                    return@launch
                }

                val firestore = try { FirebaseFirestore.getInstance() } catch (e: Exception) { null }
                if (firestore != null) {
                    firestore.collection("users").document(uid)
                        .set(
                            mapOf(
                                "fcmToken" to token,
                                "tokenUpdatedAt" to now,
                                "appVersion" to com.example.BuildConfig.VERSION_NAME
                            ),
                            SetOptions.merge()
                        )
                        .addOnSuccessListener {
                            prefs.edit()
                                .putString(KEY_LAST_SYNCED_TOKEN_SIG, currentSig)
                                .putLong(KEY_LAST_TOKEN_SYNC_MS, now)
                                .apply()
                        }
                        .addOnFailureListener { e ->
                            Log.w(TAG, "Failed to update user profile token: ${e.message}")
                        }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to save FCM token to cloud: ${e.message}")
            }
        }
    }

    /**
     * Builds and displays a rich notification.
     */
    fun displayNotification(
        context: Context,
        title: String?,
        body: String?,
        imageUrl: String? = null,
        dataPayload: Map<String, String> = emptyMap(),
        channelId: String = CHANNEL_ID
    ) {
        if (!hasNotificationPermission(context)) return
        createNotificationChannel(context)

        val finalTitle = title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.app_name)
        val finalBody = body?.takeIf { it.isNotBlank() } ?: ""

        // Intent to launch app on notification click
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            // Forward data payloads as extras
            for ((key, value) in dataPayload) {
                putExtra(key, value)
            }
            putExtra("from_notification", true)
        }

        val requestCode = (System.currentTimeMillis() % 10000).toInt()
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            pendingIntentFlags
        )

        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        scope.launch {
            val notificationBuilder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(finalTitle)
                .setContentText(finalBody)
                .setAutoCancel(true)
                .setSound(defaultSoundUri)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setColor(ContextCompat.getColor(context, R.color.brand_red))
                .setContentIntent(pendingIntent)

            // If image URL is provided, load bitmap asynchronously for BigPictureStyle
            if (!imageUrl.isNullOrBlank()) {
                val bitmap = downloadBitmap(imageUrl)
                if (bitmap != null) {
                    notificationBuilder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bitmap)
                            .setSummaryText(finalBody)
                            .bigLargeIcon(null as Bitmap?)
                    )
                    notificationBuilder.setLargeIcon(bitmap)
                } else {
                    notificationBuilder.setStyle(
                        NotificationCompat.BigTextStyle().bigText(finalBody)
                    )
                }
            } else {
                notificationBuilder.setStyle(
                    NotificationCompat.BigTextStyle().bigText(finalBody)
                )
            }

            try {
                val notificationManager = NotificationManagerCompat.from(context)
                val notificationId = notificationIdGenerator.incrementAndGet()
                notificationManager.notify(notificationId, notificationBuilder.build())
                Log.d(TAG, "Notification displayed successfully: ID=$notificationId, Channel=$channelId, Title=$finalTitle")
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission missing or rejected: ${e.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Error displaying notification: ${e.message}", e)
            }
        }
    }

    fun showAppUpdateNotification(
        context: Context,
        versionName: String,
        changelog: String
    ) {
        if (!hasNotificationPermission(context)) return
        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
            putExtra("from_notification", true)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(context, UPDATE_NOTIFICATION_ID, intent, flags)
        val summary = changelog.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: "Tap to download and install the latest version."

        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("MaQi v$versionName Update Available")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(changelog.ifBlank { summary }))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setColor(ContextCompat.getColor(context, R.color.brand_red))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        try {
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Update notification permission missing: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "Update notification failed: ${e.message}")
        }
    }

    private suspend fun downloadBitmap(urlStr: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val url = URL(urlStr)
            val connection = url.openConnection() as HttpURLConnection
            connection.doInput = true
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.connect()
            val input: InputStream = connection.inputStream
            BitmapFactory.decodeStream(input)
        } catch (e: Exception) {
            Log.w(TAG, "Could not download notification image: ${e.message}")
            null
        }
    }

    /**
     * Checks `broadcast_notifications` via a 6-hour throttled one-shot Firestore query
     * as a lightweight fallback to FCM topic push (`all_users`).
     * Avoids holding 10k+ permanent snapshot listeners on Spark free tier.
     */
    fun startBroadcastListener(context: Context) {
        scope.launch {
            try {
                if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) return@launch
                val prefs = context.getSharedPreferences("maqi_broadcast_prefs", Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastCheckMs = prefs.getLong(KEY_LAST_BROADCAST_CHECK_MS, 0L)
                if (now - lastCheckMs < BROADCAST_CHECK_INTERVAL_MS) return@launch

                val db = FirebaseFirestore.getInstance()
                val lastSeenTimestamp = prefs.getLong("last_broadcast_seen", now)

                db.collection("broadcast_notifications")
                    .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { snapshot ->
                        prefs.edit().putLong(KEY_LAST_BROADCAST_CHECK_MS, now).apply()
                        if (snapshot == null || snapshot.isEmpty) return@addOnSuccessListener
                        val doc = snapshot.documents[0]
                        val ts = doc.getLong("timestamp") ?: 0L
                        if (ts > lastSeenTimestamp) {
                            prefs.edit().putLong("last_broadcast_seen", ts).apply()

                            val title = doc.getString("title")
                            val body = doc.getString("body")
                            val imageUrl = doc.getString("imageUrl")
                            displayNotification(
                                context = context,
                                title = title,
                                body = body,
                                imageUrl = imageUrl,
                                dataPayload = mapOf("from_broadcast" to "true")
                            )
                        }
                    }
            } catch (e: Exception) {
                Log.w(TAG, "Broadcast check skipped: ${e.message}")
            }
        }
    }
}
