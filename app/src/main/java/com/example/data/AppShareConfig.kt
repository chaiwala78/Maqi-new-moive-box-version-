package com.example.data

import android.content.Context
import android.content.Intent

/**
 * Configuration and helper for native app sharing & social community links.
 * Dynamically updated via RemoteConfigManager from Firestore `app_config/global`.
 */
object AppShareConfig {
    var appDownloadLink: String = "https://maqiii.web.app/download"
    var shareMessageTemplate: String =
        "🎬 Movies, Series & Anime — Free on MaQi!\nFind something great to watch anytime.\nDownload MaQi Now: {url}"
    var telegramUrl: String = "https://t.me/maqi_anime"
    var instagramUrl: String = ""
    var supportUrl: String = ""

    fun getShareMessage(): String {
        val tpl = shareMessageTemplate.ifBlank {
            "🎬 Movies, Series & Anime — Free on MaQi!\nDownload MaQi Now: {url}"
        }
        return if (tpl.contains("{url}")) {
            tpl.replace("{url}", appDownloadLink)
        } else {
            "$tpl\n$appDownloadLink"
        }
    }

    fun shareApp(context: Context) {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, getShareMessage())
            type = "text/plain"
        }
        val chooserIntent = Intent.createChooser(sendIntent, "Share MaQi").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooserIntent)
    }
}
