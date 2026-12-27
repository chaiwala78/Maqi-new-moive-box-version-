package com.example.data.notification

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * FirebaseMessagingService implementation for MaQi.
 * Listens for token refreshes and incoming push notifications from Firebase Console & APIs.
 */
class MaQiFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM registration token successfully.")
        NotificationHelper.saveToken(applicationContext, token)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d(TAG, "FCM Message received.")

        // 1. Extract details from Notification payload (if sent via Firebase Console)
        var title = remoteMessage.notification?.title
        var body = remoteMessage.notification?.body
        var imageUrl = remoteMessage.notification?.imageUrl?.toString()

        // 2. Extract details from Data payload (if sent via backend or custom data fields)
        val data = remoteMessage.data
        if (data.isNotEmpty()) {
            if (title.isNullOrBlank() && data.containsKey("title")) {
                title = data["title"]
            }
            if (body.isNullOrBlank()) {
                body = data["body"] ?: data["message"] ?: data["description"]
            }
            if (imageUrl.isNullOrBlank()) {
                imageUrl = data["image"] ?: data["imageUrl"] ?: data["coverImage"]
            }
        }

        // 3. Fallback check: If both are empty, do not trigger an empty notification
        if (title.isNullOrBlank() && body.isNullOrBlank()) {
            Log.w(TAG, "Received FCM message with neither notification nor data title/body")
            return
        }

        val channelId = when {
            data["channel"].equals("updates", ignoreCase = true) ||
                data["type"].equals("update", ignoreCase = true) ||
                data["type"].equals("app_update", ignoreCase = true) -> NotificationHelper.CHANNEL_UPDATES
            data["channel"].equals("recommendations", ignoreCase = true) ||
                data["type"]?.contains("release", ignoreCase = true) == true ||
                data["type"]?.contains("recommend", ignoreCase = true) == true -> NotificationHelper.CHANNEL_RECOMMENDATIONS
            else -> NotificationHelper.CHANNEL_ID
        }

        // 4. Display notification in System Tray & Status Bar
        NotificationHelper.displayNotification(
            context = applicationContext,
            title = title,
            body = body,
            imageUrl = imageUrl,
            dataPayload = data,
            channelId = channelId
        )
    }

    companion object {
        private const val TAG = "MaQiFCMService"
    }
}
