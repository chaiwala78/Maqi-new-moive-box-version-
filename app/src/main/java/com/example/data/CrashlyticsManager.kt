package com.example.data

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Enterprise crash monitoring & telemetry manager powered by Firebase Crashlytics.
 * Ensures production stability tracking, error reporting, and release diagnostics.
 */
object CrashlyticsManager {

    private const val TAG = "CrashlyticsManager"
    private var isInitialized = false

    /**
     * Initializes Firebase Crashlytics with safe fallback and environment tagging.
     */
    fun init(context: Context) {
        try {
            // Ensure Firebase is initialized
            if (FirebaseApp.getApps(context).isEmpty()) {
                val apiKey = com.example.data.security.AppSecurityUtil.getFirebaseApiKey()
                val projectId = com.example.data.security.AppSecurityUtil.getFirebaseProjectId()
                val databaseUrl = com.example.data.security.AppSecurityUtil.getFirebaseRtdbFallbackUrl()
                val appId = com.example.data.security.AppSecurityUtil.getFirebaseAppId()

                if (apiKey.isNotEmpty() && appId.isNotEmpty() && projectId.isNotEmpty()) {
                    val builder = com.google.firebase.FirebaseOptions.Builder()
                        .setApiKey(apiKey)
                        .setProjectId(projectId)
                        .setApplicationId(appId)
                    if (databaseUrl.isNotEmpty()) {
                        builder.setDatabaseUrl(databaseUrl)
                    }
                    FirebaseApp.initializeApp(context, builder.build())
                } else {
                    FirebaseApp.initializeApp(context)
                }
            }

            val crashlytics = FirebaseCrashlytics.getInstance()

            // Enable crash collection in production builds
            crashlytics.setCrashlyticsCollectionEnabled(true)
            crashlytics.sendUnsentReports()

            // Setup global diagnostic keys
            crashlytics.setCustomKey("app_version_name", BuildConfig.VERSION_NAME)
            crashlytics.setCustomKey("app_version_code", BuildConfig.VERSION_CODE)
            crashlytics.setCustomKey("device_model", "${Build.MANUFACTURER} ${Build.MODEL}")
            crashlytics.setCustomKey("android_os_version", Build.VERSION.RELEASE)
            crashlytics.setCustomKey("android_sdk_int", Build.VERSION.SDK_INT)
            crashlytics.setCustomKey("build_type", BuildConfig.BUILD_TYPE)

            isInitialized = true
            Log.d(TAG, "Firebase Crashlytics initialized & active (v${BuildConfig.VERSION_NAME}/${BuildConfig.VERSION_CODE})")
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to initialize Firebase Crashlytics: ${e.message}")
        }
    }

    /**
     * Logs non-fatal exceptions to Firebase Crashlytics with additional contextual metadata.
     */
    fun recordException(throwable: Throwable, contextTag: String? = null) {
        try {
            if (isInitialized) {
                val crashlytics = FirebaseCrashlytics.getInstance()
                if (!contextTag.isNullOrBlank()) {
                    crashlytics.setCustomKey("error_context", contextTag)
                }
                crashlytics.recordException(throwable)
            } else {
                Log.w(TAG, "Crashlytics not initialized, logging exception locally: ${throwable.message}")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Error recording exception to Crashlytics: ${e.message}")
        }
    }

    /**
     * Logs custom analytics breadcrumbs to Crashlytics for user interaction timeline.
     */
    fun logBreadcrumb(message: String) {
        try {
            if (isInitialized) {
                FirebaseCrashlytics.getInstance().log(message)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error logging breadcrumb: ${e.message}")
        }
    }

    /**
     * Sets user identifier for tracking user-specific crash sessions securely.
     */
    fun setUserId(userId: String) {
        try {
            if (isInitialized) {
                FirebaseCrashlytics.getInstance().setUserId(userId)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error setting user ID in Crashlytics: ${e.message}")
        }
    }

    /**
     * Sets custom key-value diagnostics for tracking features, player state, etc.
     */
    fun setCustomKey(key: String, value: String) {
        try {
            if (isInitialized) {
                FirebaseCrashlytics.getInstance().setCustomKey(key, value)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error setting custom key in Crashlytics: ${e.message}")
        }
    }

    /**
     * Test function to verify Crashlytics crash reporting in development/staging.
     */
    fun triggerTestCrash() {
        throw RuntimeException("MaQi Production Stability Test - Firebase Crashlytics Verified!")
    }
}
