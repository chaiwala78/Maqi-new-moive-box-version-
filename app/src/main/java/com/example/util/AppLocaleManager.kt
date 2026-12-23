package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Manages per-app language selection using Android AppCompat per-app locales,
 * persists user choice in SharedPreferences, and cleanly re-applies configuration
 * without causing startup crash loops or activity leaks.
 */
object AppLocaleManager {
    private val _currentLanguageCode = mutableStateOf("en")
    val currentLanguageCode: State<String> = _currentLanguageCode

    fun getDisplayName(code: String): String {
        return when (code.lowercase()) {
            "hi" -> "हिन्दी (Hindi)"
            else -> "English"
        }
    }

    fun getSavedLanguageCode(context: Context): String {
        return try {
            val prefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
            prefs.getString("app_language_code", null)
                ?: prefs.getString("app_language", "en")?.let {
                    if (it.equals("Hindi", ignoreCase = true) || it.equals("hi", ignoreCase = true)) "hi" else "en"
                } ?: "en"
        } catch (_: Throwable) {
            "en"
        }
    }

    fun getLocalizedContext(context: Context, langCode: String): Context {
        return try {
            val locale = Locale.forLanguageTag(langCode)
            Locale.setDefault(locale)
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            context.createConfigurationContext(config)
        } catch (_: Throwable) {
            context
        }
    }

    fun init(context: Context) {
        val saved = getSavedLanguageCode(context)
        _currentLanguageCode.value = saved
        try {
            Locale.setDefault(Locale.forLanguageTag(saved))
        } catch (_: Throwable) {}
    }

    fun setLanguage(context: Context, langCode: String) {
        val normalizedCode = if (langCode.equals("hi", ignoreCase = true) || langCode.equals("Hindi", ignoreCase = true)) "hi" else "en"
        _currentLanguageCode.value = normalizedCode
        val langName = if (normalizedCode == "hi") "Hindi" else "English"

        try {
            val prefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("app_language_code", normalizedCode)
                .putString("app_language", langName)
                .apply()
        } catch (_: Throwable) {}

        try {
            val locale = Locale.forLanguageTag(normalizedCode)
            Locale.setDefault(locale)
        } catch (_: Throwable) {}

        // Set AppCompat per-app locales
        try {
            val appLocales = LocaleListCompat.forLanguageTags(normalizedCode)
            AppCompatDelegate.setApplicationLocales(appLocales)
        } catch (_: Throwable) {}

        // Find activity and recreate cleanly to load new resources
        findActivity(context)?.recreate()
    }

    private fun findActivity(context: Context): Activity? {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }
}
