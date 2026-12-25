package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.moviebox.MovieBoxClient
import com.example.data.security.AppSecurityUtil
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Data model for Remote Config parameters in MaQi.
 */
data class RemoteConfigData(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "MaQi is currently undergoing scheduled maintenance. Please check back shortly!",
    val forceUpdate: Boolean = false,
    val minimumAppVersion: String = "1.0",
    val updateUrl: String = "https://maqiii.web.app",
    val announcementEnabled: Boolean = false,
    val announcementTitle: String = "",
    val announcementMessage: String = "",
    val announcementId: String = "",
    val isUpdateRequired: Boolean = false,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val isAnnouncementDismissed: Boolean = false,
    val isChecking: Boolean = false,
    // Feature Kill Switches
    val featureDownloaderEnabled: Boolean = true,
    val featureAnimeEnabled: Boolean = true,
    val featureWatchlistSyncEnabled: Boolean = true,
    val featureSupportBannerEnabled: Boolean = false,
    val supportBannerText: String = "",
    val supportBannerUrl: String = "",
    // Worker Failover Priority
    val activeWorkerPriority: String = "maqi-moviebox",
    val backupWorkerUrl: String = ""
)

/**
 * Centralized Firebase Remote Config Manager.
 * Safely fetches, activates, and falls back to defaults without blocking app startup.
 */
object RemoteConfigManager {
    private const val TAG = "RemoteConfigManager"
    private const val PREFS_NAME = "maqi_remote_config_prefs"
    private const val PREF_DISMISSED_ANNOUNCEMENT_PREFIX = "dismissed_announcement_"
    private const val PREF_LAST_FS_GLOBAL_FETCH_MS = "last_fs_global_config_ms"
    private const val PREF_CACHED_FS_GLOBAL_JSON = "cached_fs_global_config_json"
    private const val FS_GLOBAL_FETCH_INTERVAL_MS = 6L * 60 * 60 * 1000L

    // Remote Config Parameter Keys
    const val KEY_MAINTENANCE_MODE = "maintenance_mode"
    const val KEY_MAINTENANCE_MESSAGE = "maintenance_message"
    const val KEY_FORCE_UPDATE = "force_update"
    const val KEY_MINIMUM_APP_VERSION = "minimum_app_version"
    const val KEY_UPDATE_URL = "update_url"
    const val KEY_ANNOUNCEMENT_ENABLED = "announcement_enabled"
    const val KEY_ANNOUNCEMENT_TITLE = "announcement_title"
    const val KEY_ANNOUNCEMENT_MESSAGE = "announcement_message"
    const val KEY_ANNOUNCEMENT_ID = "announcement_id"

    // Remote MovieBox Domain & Gateway Rotation Keys (zero-downtime domain recovery)
    const val KEY_MB_MIRROR_HOSTS = "moviebox_mirror_hosts"
    const val KEY_MB_MOBILE_HOSTS = "moviebox_mobile_hosts"
    const val KEY_MB_REFERER = "moviebox_referer"
    const val KEY_MB_H5_ORIGIN = "moviebox_h5_origin"
    const val KEY_MB_FASTAPI_URL = "moviebox_fastapi_url"
    const val KEY_MB_ENGINE_MODE = "moviebox_engine_mode"
    const val KEY_MB_MOBILE_APP_ID = "moviebox_mobile_app_id"
    const val KEY_MB_MOBILE_SECRET = "moviebox_mobile_secret"

    // Feature Kill Switches & Social Links
    const val KEY_FEATURE_DOWNLOADER = "feature_downloader_enabled"
    const val KEY_FEATURE_ANIME = "feature_anime_enabled"
    const val KEY_FEATURE_WATCHLIST_SYNC = "feature_watchlist_sync_enabled"
    const val KEY_FEATURE_SUPPORT_BANNER = "feature_support_banner_enabled"
    const val KEY_SUPPORT_BANNER_TEXT = "support_banner_text"
    const val KEY_SUPPORT_BANNER_URL = "support_banner_url"
    const val KEY_SHARE_MESSAGE = "share_message"
    const val KEY_TELEGRAM_URL = "telegram_url"
    const val KEY_INSTAGRAM_URL = "instagram_url"
    const val KEY_SUPPORT_URL = "support_url"
    const val KEY_ACTIVE_WORKER_PRIORITY = "active_worker_priority"
    const val KEY_BACKUP_WORKER_URL = "backup_worker_url"

    // In-app default values
    private val DEFAULTS = mapOf(
        KEY_MAINTENANCE_MODE to false,
        KEY_MAINTENANCE_MESSAGE to "MaQi is currently undergoing scheduled maintenance. Please check back shortly!",
        KEY_FORCE_UPDATE to false,
        KEY_MINIMUM_APP_VERSION to "1.0",
        KEY_UPDATE_URL to "https://maqiii.web.app",
        KEY_ANNOUNCEMENT_ENABLED to false,
        KEY_ANNOUNCEMENT_TITLE to "",
        KEY_ANNOUNCEMENT_MESSAGE to "",
        KEY_ANNOUNCEMENT_ID to "",
        KEY_MB_MIRROR_HOSTS to "",
        KEY_MB_MOBILE_HOSTS to "",
        KEY_MB_REFERER to "",
        KEY_MB_H5_ORIGIN to "",
        KEY_MB_FASTAPI_URL to "",
        KEY_MB_ENGINE_MODE to "",
        KEY_MB_MOBILE_APP_ID to "",
        KEY_MB_MOBILE_SECRET to ""
    )

    private val _configState = MutableStateFlow(RemoteConfigData())
    val configState: StateFlow<RemoteConfigData> = _configState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var appContext: Context? = null

    /**
     * Initializes Remote Config and syncs Firestore `app_config/global` using a 6-hour cached one-shot read
     * instead of a permanent real-time listener (protects Spark free-tier reads & concurrent connections at 10k+ DAU).
     */
    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val currentVersion = getInstalledVersionName(appCtx)
        _configState.value = _configState.value.copy(currentVersionName = currentVersion)
        applyCachedFirestoreGlobalConfig(appCtx)
        fetchAndActivate(appCtx, forceRefresh = false)
        fetchFirestoreGlobalConfigIfStale(appCtx, forceRefresh = false)
        com.example.data.ops.AppOpsManager.init(appCtx)
    }

    private fun applyCachedFirestoreGlobalConfig(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val rawStored = prefs.getString(PREF_CACHED_FS_GLOBAL_JSON, null) ?: return
            val cachedJson = AppSecurityUtil.decryptFromDiskCache(rawStored) ?: return
            val obj = org.json.JSONObject(cachedJson)
            applyGlobalConfigFields(
                context = context,
                maint = if (obj.has(KEY_MAINTENANCE_MODE)) obj.optBoolean(KEY_MAINTENANCE_MODE) else null,
                maintMsg = obj.optString(KEY_MAINTENANCE_MESSAGE).takeIf { it.isNotBlank() },
                forceUp = if (obj.has(KEY_FORCE_UPDATE)) obj.optBoolean(KEY_FORCE_UPDATE) else null,
                minVer = obj.optString(KEY_MINIMUM_APP_VERSION).takeIf { it.isNotBlank() },
                upUrl = obj.optString(KEY_UPDATE_URL).takeIf { it.isNotBlank() },
                shareUrl = obj.optString("share_url").takeIf { it.isNotBlank() },
                annEnabled = if (obj.has(KEY_ANNOUNCEMENT_ENABLED)) obj.optBoolean(KEY_ANNOUNCEMENT_ENABLED) else null,
                annTitle = obj.optString(KEY_ANNOUNCEMENT_TITLE).takeIf { it.isNotBlank() },
                annMsg = obj.optString(KEY_ANNOUNCEMENT_MESSAGE).takeIf { it.isNotBlank() },
                annId = obj.optString(KEY_ANNOUNCEMENT_ID).takeIf { it.isNotBlank() },
                mbMirrors = obj.optString(KEY_MB_MIRROR_HOSTS).takeIf { it.isNotBlank() },
                mbMobileHosts = obj.optString(KEY_MB_MOBILE_HOSTS).takeIf { it.isNotBlank() },
                mbReferer = obj.optString(KEY_MB_REFERER).takeIf { it.isNotBlank() },
                mbH5Origin = obj.optString(KEY_MB_H5_ORIGIN).takeIf { it.isNotBlank() },
                mbFastApi = obj.optString(KEY_MB_FASTAPI_URL).takeIf { it.isNotBlank() },
                mbEngineMode = obj.optString(KEY_MB_ENGINE_MODE).takeIf { it.isNotBlank() },
                mbMobileAppId = obj.optString(KEY_MB_MOBILE_APP_ID).takeIf { it.isNotBlank() },
                mbMobileSecret = obj.optString(KEY_MB_MOBILE_SECRET).takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {}
    }

    private fun fetchFirestoreGlobalConfigIfStale(context: Context, forceRefresh: Boolean = false) {
        scope.launch {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastFetch = prefs.getLong(PREF_LAST_FS_GLOBAL_FETCH_MS, 0L)
                if (!forceRefresh && (now - lastFetch) < FS_GLOBAL_FETCH_INTERVAL_MS) return@launch

                // Prefer unified static CDN config.json (0 Firestore reads on 30k+ DAU)
                val staticRoot = com.example.data.config.StaticConfigClient.fetchIfStale(context, forceRefresh)
                val staticGlobal = com.example.data.config.StaticConfigClient.getGlobalObject(staticRoot)
                if (staticGlobal != null) {
                    val staticUrl = staticGlobal.optString("static_config_url").takeIf { it.startsWith("https://") }
                    if (!staticUrl.isNullOrBlank()) {
                        com.example.data.config.StaticConfigClient.setConfiguredUrl(context, staticUrl)
                    }
                    val encryptedCache = AppSecurityUtil.encryptForDiskCache(staticGlobal.toString())
                        .ifBlank { staticGlobal.toString() }
                    prefs.edit()
                        .putLong(PREF_LAST_FS_GLOBAL_FETCH_MS, now)
                        .putString(PREF_CACHED_FS_GLOBAL_JSON, encryptedCache)
                        .apply()

                    if (staticGlobal.has(KEY_FEATURE_DOWNLOADER)) {
                        _configState.value = _configState.value.copy(featureDownloaderEnabled = staticGlobal.optBoolean(KEY_FEATURE_DOWNLOADER, true))
                    }
                    if (staticGlobal.has(KEY_FEATURE_ANIME)) {
                        _configState.value = _configState.value.copy(featureAnimeEnabled = staticGlobal.optBoolean(KEY_FEATURE_ANIME, true))
                    }
                    if (staticGlobal.has(KEY_FEATURE_WATCHLIST_SYNC)) {
                        _configState.value = _configState.value.copy(featureWatchlistSyncEnabled = staticGlobal.optBoolean(KEY_FEATURE_WATCHLIST_SYNC, true))
                    }
                    if (staticGlobal.has(KEY_FEATURE_SUPPORT_BANNER)) {
                        _configState.value = _configState.value.copy(featureSupportBannerEnabled = staticGlobal.optBoolean(KEY_FEATURE_SUPPORT_BANNER, false))
                    }
                    staticGlobal.optString(KEY_SUPPORT_BANNER_TEXT).takeIf { it.isNotBlank() }?.let {
                        _configState.value = _configState.value.copy(supportBannerText = it)
                    }
                    staticGlobal.optString(KEY_SUPPORT_BANNER_URL).takeIf { it.isNotBlank() }?.let {
                        _configState.value = _configState.value.copy(supportBannerUrl = it)
                    }
                    staticGlobal.optString(KEY_SHARE_MESSAGE).takeIf { it.isNotBlank() }?.let { AppShareConfig.shareMessageTemplate = it }
                    staticGlobal.optString(KEY_TELEGRAM_URL).takeIf { it.isNotBlank() }?.let { AppShareConfig.telegramUrl = it }
                    staticGlobal.optString(KEY_INSTAGRAM_URL).takeIf { it.isNotBlank() }?.let { AppShareConfig.instagramUrl = it }
                    staticGlobal.optString(KEY_SUPPORT_URL).takeIf { it.isNotBlank() }?.let { AppShareConfig.supportUrl = it }

                    applyGlobalConfigFields(
                        context = context,
                        maint = if (staticGlobal.has(KEY_MAINTENANCE_MODE)) staticGlobal.optBoolean(KEY_MAINTENANCE_MODE) else null,
                        maintMsg = staticGlobal.optString(KEY_MAINTENANCE_MESSAGE).takeIf { it.isNotBlank() },
                        forceUp = if (staticGlobal.has(KEY_FORCE_UPDATE)) staticGlobal.optBoolean(KEY_FORCE_UPDATE) else null,
                        minVer = staticGlobal.optString(KEY_MINIMUM_APP_VERSION).takeIf { it.isNotBlank() },
                        upUrl = staticGlobal.optString(KEY_UPDATE_URL).takeIf { it.isNotBlank() },
                        shareUrl = staticGlobal.optString("share_url").ifBlank { staticGlobal.optString("shareUrl") }.takeIf { it.isNotBlank() },
                        annEnabled = if (staticGlobal.has(KEY_ANNOUNCEMENT_ENABLED)) staticGlobal.optBoolean(KEY_ANNOUNCEMENT_ENABLED) else null,
                        annTitle = staticGlobal.optString(KEY_ANNOUNCEMENT_TITLE).takeIf { it.isNotBlank() },
                        annMsg = staticGlobal.optString(KEY_ANNOUNCEMENT_MESSAGE).takeIf { it.isNotBlank() },
                        annId = staticGlobal.optString(KEY_ANNOUNCEMENT_ID).takeIf { it.isNotBlank() },
                        mbMirrors = staticGlobal.optString(KEY_MB_MIRROR_HOSTS).takeIf { it.isNotBlank() },
                        mbMobileHosts = staticGlobal.optString(KEY_MB_MOBILE_HOSTS).takeIf { it.isNotBlank() },
                        mbReferer = staticGlobal.optString(KEY_MB_REFERER).takeIf { it.isNotBlank() },
                        mbH5Origin = staticGlobal.optString(KEY_MB_H5_ORIGIN).takeIf { it.isNotBlank() },
                        mbFastApi = staticGlobal.optString(KEY_MB_FASTAPI_URL).takeIf { it.isNotBlank() },
                        mbEngineMode = staticGlobal.optString(KEY_MB_ENGINE_MODE).takeIf { it.isNotBlank() },
                        mbMobileAppId = staticGlobal.optString(KEY_MB_MOBILE_APP_ID).takeIf { it.isNotBlank() },
                        mbMobileSecret = staticGlobal.optString(KEY_MB_MOBILE_SECRET).takeIf { it.isNotBlank() }
                    )
                    return@launch
                }

                if (FirebaseApp.getApps(context).isEmpty()) return@launch

                val snap = FirebaseFirestore.getInstance()
                    .collection("app_config")
                    .document("global")
                    .get()
                    .await()

                prefs.edit().putLong(PREF_LAST_FS_GLOBAL_FETCH_MS, now).apply()
                if (snap == null || !snap.exists()) return@launch

                val maint = snap.getBoolean(KEY_MAINTENANCE_MODE)
                    ?: snap.getString(KEY_MAINTENANCE_MODE)?.toBooleanStrictOrNull()
                val maintMsg = snap.getString(KEY_MAINTENANCE_MESSAGE)
                val forceUp = snap.getBoolean(KEY_FORCE_UPDATE)
                    ?: snap.getString(KEY_FORCE_UPDATE)?.toBooleanStrictOrNull()
                val minVer = snap.getString(KEY_MINIMUM_APP_VERSION)
                val upUrl = snap.getString(KEY_UPDATE_URL)
                val shareUrl = snap.getString("share_url") ?: snap.getString("shareUrl")
                val annEnabled = snap.getBoolean(KEY_ANNOUNCEMENT_ENABLED)
                    ?: snap.getString(KEY_ANNOUNCEMENT_ENABLED)?.toBooleanStrictOrNull()
                val annTitle = snap.getString(KEY_ANNOUNCEMENT_TITLE)
                val annMsg = snap.getString(KEY_ANNOUNCEMENT_MESSAGE)
                val annId = snap.getString(KEY_ANNOUNCEMENT_ID)
                val mbMirrors = extractListOrString(snap.get(KEY_MB_MIRROR_HOSTS))
                val mbMobileHosts = extractListOrString(snap.get(KEY_MB_MOBILE_HOSTS))
                val mbReferer = snap.getString(KEY_MB_REFERER)
                val mbH5Origin = snap.getString(KEY_MB_H5_ORIGIN)
                val mbFastApi = snap.getString(KEY_MB_FASTAPI_URL)
                val mbEngineMode = snap.getString(KEY_MB_ENGINE_MODE)
                val mbMobileAppId = snap.getString(KEY_MB_MOBILE_APP_ID)
                val mbMobileSecret = snap.getString(KEY_MB_MOBILE_SECRET)
                val featDl = snap.getBoolean(KEY_FEATURE_DOWNLOADER)
                val featAnime = snap.getBoolean(KEY_FEATURE_ANIME)
                val featWatchSync = snap.getBoolean(KEY_FEATURE_WATCHLIST_SYNC)
                val featSupport = snap.getBoolean(KEY_FEATURE_SUPPORT_BANNER)
                val supportBannerText = snap.getString(KEY_SUPPORT_BANNER_TEXT)
                val supportBannerUrl = snap.getString(KEY_SUPPORT_BANNER_URL)
                val shareMsg = snap.getString(KEY_SHARE_MESSAGE)
                val telegramUrl = snap.getString(KEY_TELEGRAM_URL)
                val instagramUrl = snap.getString(KEY_INSTAGRAM_URL)
                val supportUrl = snap.getString(KEY_SUPPORT_URL)
                val workerPriority = snap.getString(KEY_ACTIVE_WORKER_PRIORITY)
                val backupWorkerUrl = snap.getString(KEY_BACKUP_WORKER_URL)

                featDl?.let { _configState.value = _configState.value.copy(featureDownloaderEnabled = it) }
                featAnime?.let { _configState.value = _configState.value.copy(featureAnimeEnabled = it) }
                featWatchSync?.let { _configState.value = _configState.value.copy(featureWatchlistSyncEnabled = it) }
                featSupport?.let { _configState.value = _configState.value.copy(featureSupportBannerEnabled = it) }
                if (!supportBannerText.isNullOrBlank()) _configState.value = _configState.value.copy(supportBannerText = supportBannerText)
                if (!supportBannerUrl.isNullOrBlank()) _configState.value = _configState.value.copy(supportBannerUrl = supportBannerUrl)
                if (!shareMsg.isNullOrBlank()) AppShareConfig.shareMessageTemplate = shareMsg
                if (!telegramUrl.isNullOrBlank()) AppShareConfig.telegramUrl = telegramUrl
                if (!instagramUrl.isNullOrBlank()) AppShareConfig.instagramUrl = instagramUrl
                if (!supportUrl.isNullOrBlank()) AppShareConfig.supportUrl = supportUrl
                if (!workerPriority.isNullOrBlank()) _configState.value = _configState.value.copy(activeWorkerPriority = workerPriority)
                if (!backupWorkerUrl.isNullOrBlank()) _configState.value = _configState.value.copy(backupWorkerUrl = backupWorkerUrl)

                // Persist encrypted on disk so rooted devices / backup extractors cannot dump overrides
                val cacheObj = org.json.JSONObject().apply {
                    maint?.let { put(KEY_MAINTENANCE_MODE, it) }
                    if (!maintMsg.isNullOrBlank()) put(KEY_MAINTENANCE_MESSAGE, maintMsg)
                    forceUp?.let { put(KEY_FORCE_UPDATE, it) }
                    if (!minVer.isNullOrBlank()) put(KEY_MINIMUM_APP_VERSION, minVer)
                    if (!upUrl.isNullOrBlank()) put(KEY_UPDATE_URL, upUrl)
                    if (!shareUrl.isNullOrBlank()) put("share_url", shareUrl)
                    annEnabled?.let { put(KEY_ANNOUNCEMENT_ENABLED, it) }
                    if (!annTitle.isNullOrBlank()) put(KEY_ANNOUNCEMENT_TITLE, annTitle)
                    if (!annMsg.isNullOrBlank()) put(KEY_ANNOUNCEMENT_MESSAGE, annMsg)
                    if (!annId.isNullOrBlank()) put(KEY_ANNOUNCEMENT_ID, annId)
                    if (!mbMirrors.isNullOrBlank()) put(KEY_MB_MIRROR_HOSTS, mbMirrors)
                    if (!mbMobileHosts.isNullOrBlank()) put(KEY_MB_MOBILE_HOSTS, mbMobileHosts)
                    if (!mbReferer.isNullOrBlank()) put(KEY_MB_REFERER, mbReferer)
                    if (!mbH5Origin.isNullOrBlank()) put(KEY_MB_H5_ORIGIN, mbH5Origin)
                    if (!mbFastApi.isNullOrBlank()) put(KEY_MB_FASTAPI_URL, mbFastApi)
                    if (!mbEngineMode.isNullOrBlank()) put(KEY_MB_ENGINE_MODE, mbEngineMode)
                    if (!mbMobileAppId.isNullOrBlank()) put(KEY_MB_MOBILE_APP_ID, mbMobileAppId)
                    if (!mbMobileSecret.isNullOrBlank()) put(KEY_MB_MOBILE_SECRET, mbMobileSecret)
                }
                val encryptedCache = AppSecurityUtil.encryptForDiskCache(cacheObj.toString())
                    .ifBlank { cacheObj.toString() }
                prefs.edit().putString(PREF_CACHED_FS_GLOBAL_JSON, encryptedCache).apply()

                applyGlobalConfigFields(
                    context = context,
                    maint = maint,
                    maintMsg = maintMsg,
                    forceUp = forceUp,
                    minVer = minVer,
                    upUrl = upUrl,
                    shareUrl = shareUrl,
                    annEnabled = annEnabled,
                    annTitle = annTitle,
                    annMsg = annMsg,
                    annId = annId,
                    mbMirrors = mbMirrors,
                    mbMobileHosts = mbMobileHosts,
                    mbReferer = mbReferer,
                    mbH5Origin = mbH5Origin,
                    mbFastApi = mbFastApi,
                    mbEngineMode = mbEngineMode,
                    mbMobileAppId = mbMobileAppId,
                    mbMobileSecret = mbMobileSecret
                )
            } catch (e: Exception) {
                Log.w(TAG, "Firestore app_config/global fetch skipped: ${e.message}")
            }
        }
    }

    private fun extractListOrString(raw: Any?): String? {
        return when (raw) {
            is String -> raw.trim().takeIf { it.isNotBlank() }
            is List<*> -> raw.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                .joinToString(",")
                .takeIf { it.isNotBlank() }
            else -> null
        }
    }

    private fun applyGlobalConfigFields(
        context: Context,
        maint: Boolean?,
        maintMsg: String?,
        forceUp: Boolean?,
        minVer: String?,
        upUrl: String?,
        shareUrl: String?,
        annEnabled: Boolean?,
        annTitle: String?,
        annMsg: String?,
        annId: String?,
        mbMirrors: String? = null,
        mbMobileHosts: String? = null,
        mbReferer: String? = null,
        mbH5Origin: String? = null,
        mbFastApi: String? = null,
        mbEngineMode: String? = null,
        mbMobileAppId: String? = null,
        mbMobileSecret: String? = null
    ) {
        MovieBoxClient.applyRemoteConfig(
            mirrorHostsRaw = mbMirrors,
            mobileHostsRaw = mbMobileHosts,
            referer = mbReferer,
            h5Origin = mbH5Origin,
            fastApiUrl = mbFastApi,
            engineModeRaw = mbEngineMode,
            mobileAppId = mbMobileAppId,
            mobileSecretB64 = mbMobileSecret
        )

        var current = _configState.value
        if (maint != null) {
            current = current.copy(
                maintenanceMode = maint,
                maintenanceMessage = if (!maintMsg.isNullOrBlank()) maintMsg else current.maintenanceMessage
            )
        }
        if (forceUp != null || !minVer.isNullOrBlank()) {
            val effectiveMinVer = if (!minVer.isNullOrBlank()) minVer else current.minimumAppVersion
            val effectiveForce = forceUp ?: current.forceUpdate
            val isLower = isVersionLower(current.currentVersionName, effectiveMinVer)
            current = current.copy(
                forceUpdate = effectiveForce,
                minimumAppVersion = effectiveMinVer,
                updateUrl = if (!upUrl.isNullOrBlank()) upUrl else current.updateUrl,
                isUpdateRequired = isLower
            )
        }
        if (!shareUrl.isNullOrBlank()) {
            AppShareConfig.appDownloadLink = shareUrl
        } else if (!upUrl.isNullOrBlank()) {
            AppShareConfig.appDownloadLink = upUrl
        }
        if (annEnabled != null) {
            val resolvedId = if (!annId.isNullOrBlank()) annId else "${annTitle}_${annMsg}".hashCode().toString()
            current = current.copy(
                announcementEnabled = annEnabled,
                announcementTitle = annTitle ?: current.announcementTitle,
                announcementMessage = annMsg ?: current.announcementMessage,
                announcementId = resolvedId,
                isAnnouncementDismissed = isAnnouncementDismissed(context, resolvedId)
            )
        }
        _configState.value = current
    }

    /**
     * Fetches and activates Remote Config safely in the background.
     */
    fun fetchAndActivate(context: Context, forceRefresh: Boolean = false) {
        if (forceRefresh) {
            fetchFirestoreGlobalConfigIfStale(context.applicationContext, forceRefresh = true)
        }
        scope.launch {
            _configState.value = _configState.value.copy(isChecking = true)
            try {
                if (FirebaseApp.getApps(context).isNotEmpty()) {
                    val remoteConfig = FirebaseRemoteConfig.getInstance()
                    
                    // Set fetch intervals: 0 seconds in debug or on force refresh, 3600 seconds in release
                    val minFetchInterval = if (forceRefresh || BuildConfig.DEBUG) 0L else 3600L
                    val configSettings = FirebaseRemoteConfigSettings.Builder()
                        .setMinimumFetchIntervalInSeconds(minFetchInterval)
                        .setFetchTimeoutInSeconds(10L)
                        .build()

                    remoteConfig.setConfigSettingsAsync(configSettings).await()
                    remoteConfig.setDefaultsAsync(DEFAULTS).await()

                    // Asynchronously fetch and activate
                    remoteConfig.fetchAndActivate().await()
                    Log.d(TAG, "Remote Config fetched and activated successfully.")

                    applyConfigValues(context, remoteConfig)
                } else {
                    Log.w(TAG, "FirebaseApp not initialized yet. Using local defaults.")
                    _configState.value = _configState.value.copy(isChecking = false)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Remote Config fetch failed (using cached/default values): ${e.message}")
                try {
                    // Even if fetch failed, read any existing activated/cached values
                    if (FirebaseApp.getApps(context).isNotEmpty()) {
                        val remoteConfig = FirebaseRemoteConfig.getInstance()
                        applyConfigValues(context, remoteConfig)
                    } else {
                        _configState.value = _configState.value.copy(isChecking = false)
                    }
                } catch (e2: Exception) {
                    _configState.value = _configState.value.copy(isChecking = false)
                }
            }
        }
    }

    private fun applyConfigValues(context: Context, remoteConfig: FirebaseRemoteConfig) {
        val maintenanceMode = remoteConfig.getBoolean(KEY_MAINTENANCE_MODE)
        val maintenanceMessage = remoteConfig.getString(KEY_MAINTENANCE_MESSAGE).ifBlank {
            "MaQi is currently undergoing scheduled maintenance. Please check back shortly!"
        }
        val forceUpdate = remoteConfig.getBoolean(KEY_FORCE_UPDATE)
        val minimumAppVersion = remoteConfig.getString(KEY_MINIMUM_APP_VERSION).ifBlank { "1.0" }
        val updateUrl = remoteConfig.getString(KEY_UPDATE_URL).ifBlank { "https://maqiii.web.app" }
        val announcementEnabled = remoteConfig.getBoolean(KEY_ANNOUNCEMENT_ENABLED)
        val announcementTitle = remoteConfig.getString(KEY_ANNOUNCEMENT_TITLE)
        val announcementMessage = remoteConfig.getString(KEY_ANNOUNCEMENT_MESSAGE)
        val announcementId = remoteConfig.getString(KEY_ANNOUNCEMENT_ID).ifBlank {
            "${announcementTitle}_${announcementMessage}".hashCode().toString()
        }

        val currentVersion = getInstalledVersionName(context)
        val isLower = isVersionLower(currentVersion, minimumAppVersion)
        val isUpdateRequired = isLower

        // Check if this specific announcement has been dismissed by the user
        val isDismissed = isAnnouncementDismissed(context, announcementId)

        // Sync download URL with share config if valid
        if (updateUrl.isNotBlank()) {
            AppShareConfig.appDownloadLink = updateUrl
        }

        // Push Remote Config MovieBox overrides (only non-blank values override existing settings)
        MovieBoxClient.applyRemoteConfig(
            mirrorHostsRaw = remoteConfig.getString(KEY_MB_MIRROR_HOSTS),
            mobileHostsRaw = remoteConfig.getString(KEY_MB_MOBILE_HOSTS),
            referer = remoteConfig.getString(KEY_MB_REFERER),
            h5Origin = remoteConfig.getString(KEY_MB_H5_ORIGIN),
            fastApiUrl = remoteConfig.getString(KEY_MB_FASTAPI_URL),
            engineModeRaw = remoteConfig.getString(KEY_MB_ENGINE_MODE),
            mobileAppId = remoteConfig.getString(KEY_MB_MOBILE_APP_ID),
            mobileSecretB64 = remoteConfig.getString(KEY_MB_MOBILE_SECRET)
        )

        _configState.value = RemoteConfigData(
            maintenanceMode = maintenanceMode,
            maintenanceMessage = maintenanceMessage,
            forceUpdate = forceUpdate,
            minimumAppVersion = minimumAppVersion,
            updateUrl = updateUrl,
            announcementEnabled = announcementEnabled,
            announcementTitle = announcementTitle,
            announcementMessage = announcementMessage,
            announcementId = announcementId,
            isUpdateRequired = isUpdateRequired,
            currentVersionName = currentVersion,
            isAnnouncementDismissed = isDismissed,
            isChecking = false
        )

        Log.d(TAG, "Config state updated: maintenance=$maintenanceMode, updateRequired=$isUpdateRequired, announcement=$announcementEnabled")
    }

    /**
     * Checks if a specific announcement ID was previously dismissed.
     */
    fun isAnnouncementDismissed(context: Context, announcementId: String): Boolean {
        if (announcementId.isBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(PREF_DISMISSED_ANNOUNCEMENT_PREFIX + announcementId, false)
    }

    /**
     * Marks an announcement as dismissed so it will not appear repeatedly.
     */
    fun dismissAnnouncement(context: Context, announcementId: String) {
        val finalId = announcementId.ifBlank {
            "${_configState.value.announcementTitle}_${_configState.value.announcementMessage}".hashCode().toString()
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(PREF_DISMISSED_ANNOUNCEMENT_PREFIX + finalId, true).apply()
        _configState.value = _configState.value.copy(isAnnouncementDismissed = true)
        Log.d(TAG, "Announcement '$finalId' marked as dismissed.")
    }

    /**
     * Accurately compares two semantic versions (e.g., 1.9.10 > 1.9.2, 2.0.0 > 1.9.9).
     * Returns true if currentVersion is strictly LOWER than minimumVersion.
     */
    fun isVersionLower(currentVersion: String, minimumVersion: String): Boolean {
        if (minimumVersion.isBlank() || minimumVersion == "0") return false
        try {
            val cleanCurrent = currentVersion.trim().removePrefix("v").removePrefix("V")
            val cleanMin = minimumVersion.trim().removePrefix("v").removePrefix("V")

            if (cleanCurrent == cleanMin) return false

            val currentParts = cleanCurrent.split(".", "-").mapNotNull { it.toIntOrNull() }
            val minParts = cleanMin.split(".", "-").mapNotNull { it.toIntOrNull() }

            if (currentParts.isEmpty() || minParts.isEmpty()) return false

            val maxLength = maxOf(currentParts.size, minParts.size)
            for (i in 0 until maxLength) {
                val curr = currentParts.getOrElse(i) { 0 }
                val min = minParts.getOrElse(i) { 0 }
                if (curr < min) return true
                if (curr > min) return false
            }
            return false
        } catch (e: Exception) {
            Log.w(TAG, "Version comparison error between '$currentVersion' and '$minimumVersion': ${e.message}")
            return false
        }
    }

    fun getInstalledVersionName(context: Context): String {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pInfo.versionName ?: BuildConfig.VERSION_NAME
        } catch (e: Exception) {
            BuildConfig.VERSION_NAME
        }
    }

    /**
     * Applies instantaneous edge config overrides from Cloudflare Worker KV / Web Admin Panel.
     */
    fun applyWorkerOverrides(
        appConfig: Map<String, String>?,
        appNotice: com.example.data.api.RemoteAppNotice?
    ) {
        var current = _configState.value
        if (appConfig != null) {
            val maintenance = appConfig["maintenance_mode"]?.toBooleanStrictOrNull()
            val maintenanceMsg = appConfig["maintenance_message"]
            val forceUp = appConfig["force_update"]?.toBooleanStrictOrNull()
            val minVer = appConfig["minimum_app_version"]
            val upUrl = appConfig["update_url"]

            if (maintenance != null) {
                current = current.copy(
                    maintenanceMode = maintenance,
                    maintenanceMessage = if (!maintenanceMsg.isNullOrBlank()) maintenanceMsg else current.maintenanceMessage
                )
            }
            if (forceUp != null || !minVer.isNullOrBlank()) {
                val effectiveMinVer = if (!minVer.isNullOrBlank()) minVer else current.minimumAppVersion
                val isLower = isVersionLower(current.currentVersionName, effectiveMinVer)
                current = current.copy(
                    forceUpdate = forceUp ?: current.forceUpdate,
                    minimumAppVersion = effectiveMinVer,
                    updateUrl = upUrl ?: current.updateUrl,
                    isUpdateRequired = isLower
                )
            }
        }
        if (appNotice != null) {
            if (appNotice.enabled) {
                val resolvedId = appNotice.id?.takeIf { it.isNotBlank() } ?: "notice_${appNotice.title.hashCode()}"
                val dismissed = appContext?.let { isAnnouncementDismissed(it, resolvedId) } ?: false
                current = current.copy(
                    announcementEnabled = true,
                    announcementTitle = appNotice.title ?: "",
                    announcementMessage = appNotice.message ?: "",
                    announcementId = resolvedId,
                    isAnnouncementDismissed = dismissed
                )
            } else {
                current = current.copy(announcementEnabled = false)
            }
        }
        _configState.value = current
    }
}
