package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.view.Window
import android.view.WindowManager

/**
 * Optional screenshot/recording block (FLAG_SECURE) adapted from Mochy-Music's ScreenProtection.
 * Defaults to OFF so existing user behavior is unchanged until explicitly enabled in Profile.
 */
object MaQiScreenProtection {
    private const val PREFS_NAME = "aniflux_profile_prefs"
    const val KEY_ENABLED = "screen_protection_enabled"

    fun isEnabled(context: Context): Boolean = try {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    } catch (_: Exception) {
        false
    }

    fun setEnabled(context: Context, activity: Activity?, enabled: Boolean) {
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {
        }
        activity?.window?.let { apply(it, enabled) }
    }

    fun applyFromPrefs(activity: Activity) {
        activity.window?.let { apply(it, isEnabled(activity)) }
    }

    fun apply(window: Window, enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
