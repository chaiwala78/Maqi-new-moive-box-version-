package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File
import java.util.concurrent.TimeUnit
import com.example.data.CrashlyticsManager
import com.example.data.api.ResilientDns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

open class MaQiApplication : Application(), ImageLoaderFactory {

    private val applicationScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        com.example.data.security.AppSecurityUtil.installRuntimeTamperGuard(this)
        // Initialize Firebase Crashlytics, Analytics & Performance (100% Free Lifetime Tier)
        CrashlyticsManager.init(this)
        com.example.data.analytics.AnalyticsManager.init(this)
        try {
            com.google.firebase.perf.FirebasePerformance.getInstance().isPerformanceCollectionEnabled = true
        } catch (e: Throwable) {
            Log.w("MaQiApplication", "Firebase Performance init skipped: ${e.message}")
        }

        // Initialize Firebase App Check with Play Integrity provider
        try {
            com.google.firebase.FirebaseApp.initializeApp(this)
            val appCheck = com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                try {
                    val debugClass = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                    val getInstance = debugClass.getMethod("getInstance")
                    val factory = getInstance.invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
                    appCheck.installAppCheckProviderFactory(factory)
                } catch (_: Throwable) {
                    appCheck.installAppCheckProviderFactory(
                        com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
                    )
                }
            } else {
                appCheck.installAppCheckProviderFactory(
                    com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
                )
            }
            Log.d("MaQiApplication", "Firebase App Check initialized successfully")
        } catch (e: Throwable) {
            Log.w("MaQiApplication", "Firebase App Check init skipped: ${e.message}")
        }

        // Pre-create Chromium WebView Code Cache directories asynchronously off the main UI thread
        applicationScope.launch {
            ensureWebViewDirectories(this@MaQiApplication)
            // Remove legacy duplicate OkHttp image disk cache (images now live solely in Coil's image_cache)
            try {
                val legacyImageHttpCache = File(cacheDir, "image_http_cache")
                if (legacyImageHttpCache.exists()) legacyImageHttpCache.deleteRecursively()
            } catch (_: Throwable) {
            }
            // Restore any paused/interrupted download queue items across app restarts
            com.example.data.downloader.DownloadManager.restorePersistedDownloads(this@MaQiApplication)
            // Sync throttled device heartbeat telemetry (tracks guests & registered installs safely)
            com.example.data.analytics.DeviceTelemetryManager.syncTelemetry(this@MaQiApplication)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return createImageLoader(this)
    }

    companion object {
        fun createImageLoader(context: Context): ImageLoader {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val isLowRam = am?.isLowRamDevice == true || (am?.memoryClass ?: 256) <= 128
            val memPercent = if (isLowRam) 0.18 else 0.28
            val diskCacheBytes = if (isLowRam) 90L * 1024 * 1024 else 150L * 1024 * 1024

            // No OkHttp disk cache here: Coil's DiskCache("image_cache") handles image disk storage once.
            val imageHttpClient = OkHttpClient.Builder()
                .dns(ResilientDns)
                .connectionPool(ConnectionPool(if (isLowRam) 8 else 12, 5, TimeUnit.MINUTES))
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

            return ImageLoader.Builder(context)
                .okHttpClient(imageHttpClient)
                .dispatcher(Dispatchers.IO)
                .memoryCache {
                    MemoryCache.Builder(context)
                        .maxSizePercent(memPercent)
                        .strongReferencesEnabled(!isLowRam)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(context.cacheDir.resolve("image_cache"))
                        .maxSizeBytes(diskCacheBytes)
                        .build()
                }
                .allowHardware(true)
                .allowRgb565(true)
                .respectCacheHeaders(false)
                .crossfade(100)
                .build()
        }

        fun ensureWebViewDirectories(context: Context) {
            try {
                val cacheDir = context.cacheDir
                // Clean up corrupted Code Cache directories mistakenly nested inside HTTP Cache
                val badNested1 = File(cacheDir, "WebView/Default/HTTP Cache/Code Cache")
                if (badNested1.exists()) badNested1.deleteRecursively()
                val badNested2 = File(cacheDir, "WebView/HTTP Cache/Code Cache")
                if (badNested2.exists()) badNested2.deleteRecursively()

                // Ensure the standard sibling Code Cache directory exists
                val jsCache = File(cacheDir, "WebView/Default/Code Cache/js")
                val wasmCache = File(cacheDir, "WebView/Default/Code Cache/wasm")
                if (!jsCache.exists()) jsCache.mkdirs()
                if (!wasmCache.exists()) wasmCache.mkdirs()
            } catch (e: Throwable) {
                Log.w("MaQiApplication", "Could not configure WebView cache directories: ${e.message}")
            }
        }
    }
}
