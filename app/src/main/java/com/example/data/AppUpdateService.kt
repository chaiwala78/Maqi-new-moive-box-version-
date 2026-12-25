package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val currentVersionCode: Int = 1,
    val currentVersionName: String = "1.0",
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0",
    val forceUpdate: Boolean = false,
    val minSupportedVersionCode: Int = 1,
    val title: String = "Update Available",
    val changelog: String = "• Faster anime playback & enhanced streaming\n• Custom profile & cloud synchronization\n• Performance improvements & bug fixes",
    val apkDownloadUrl: String = "",
    val isUpdateAvailable: Boolean = false
)

data class DownloadProgressState(
    val isDownloading: Boolean = false,
    val progress: Float = 0f, // 0.0 to 1.0
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val isCompleted: Boolean = false,
    val downloadedFile: File? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null
)

object AppUpdateService {
    private const val TAG = "AppUpdateService"

    // RemoteConfig Keys
    private const val KEY_FORCE_UPDATE = "force_update"
    private const val KEY_MINIMUM_APP_VERSION = "minimum_app_version"
    private const val KEY_UPDATE_URL = "update_url"
    private const val KEY_LATEST_VERSION_CODE = "latest_version_code"
    private const val KEY_LATEST_VERSION_NAME = "latest_version_name"
    private const val KEY_MIN_SUPPORTED_VERSION = "min_supported_version"
    private const val KEY_UPDATE_TITLE = "update_title"
    private const val KEY_UPDATE_CHANGELOG = "update_changelog"
    private const val KEY_APK_DOWNLOAD_URL = "apk_download_url"

    private const val UPDATE_PREFS_NAME = "maqi_update_prefs"
    private const val KEY_LAST_FS_UPDATE_CHECK_MS = "last_fs_update_check_ms"
    // Throttle secondary Firestore fallback to once per 12h (Firebase Remote Config stays primary & free)
    private const val FS_UPDATE_CHECK_THROTTLE_MS = 12L * 60 * 60 * 1000L

    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val updateInfo: StateFlow<AppUpdateInfo?> = _updateInfo.asStateFlow()

    private val _downloadState = MutableStateFlow(DownloadProgressState())
    val downloadState: StateFlow<DownloadProgressState> = _downloadState.asStateFlow()

    @Volatile
    private var activeCall: Call? = null

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getCurrentVersionCode(context: Context): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionCode
            }
        } catch (e: Exception) {
            BuildConfig.VERSION_CODE
        }
    }

    fun getCurrentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
        } catch (e: Exception) {
            BuildConfig.VERSION_NAME
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.packageManager.canRequestPackageInstalls()
            } catch (e: Exception) {
                false
            }
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to open unknown app sources settings", e)
                try {
                    val fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallbackIntent)
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Check for app updates using Firebase Remote Config (with Firestore fallback)
     */
    suspend fun checkForUpdates(context: Context, forceRefresh: Boolean = false): AppUpdateInfo? {
        return withContext(Dispatchers.IO) {
            val currentCode = getCurrentVersionCode(context)
            val currentName = getCurrentVersionName(context)

            var latestCode = currentCode
            var latestName = currentName
            var force = false
            var minSupportedCode = currentCode
            var title = "Update Available"
            var changelog = "• Faster anime streaming & new controls\n• Profile sync & performance improvements\n• Bug fixes & stability enhancements"
            var downloadUrl = ""

            // 1. Try Firebase Remote Config
            try {
                if (FirebaseApp.getApps(context).isNotEmpty()) {
                    val remoteConfig = FirebaseRemoteConfig.getInstance()
                    val configSettings = FirebaseRemoteConfigSettings.Builder()
                        .setMinimumFetchIntervalInSeconds(if (forceRefresh || BuildConfig.DEBUG) 0 else 3600)
                        .build()
                    remoteConfig.setConfigSettingsAsync(configSettings).await()

                    val defaults = mapOf(
                        KEY_LATEST_VERSION_CODE to currentCode.toString(),
                        KEY_LATEST_VERSION_NAME to currentName,
                        KEY_FORCE_UPDATE to false,
                        KEY_MIN_SUPPORTED_VERSION to currentCode.toString(),
                        KEY_UPDATE_TITLE to "Update Available",
                        KEY_UPDATE_CHANGELOG to changelog,
                        KEY_APK_DOWNLOAD_URL to ""
                    )
                    remoteConfig.setDefaultsAsync(defaults).await()
                    remoteConfig.fetchAndActivate().await()

                    val rcLatestCode = remoteConfig.getLong(KEY_LATEST_VERSION_CODE).toInt()
                    val rcLatestName = remoteConfig.getString(KEY_LATEST_VERSION_NAME)
                    val rcForce = remoteConfig.getBoolean(KEY_FORCE_UPDATE)
                    val rcMinSupported = remoteConfig.getLong(KEY_MIN_SUPPORTED_VERSION).toInt()
                    val rcMinAppVersion = remoteConfig.getString(KEY_MINIMUM_APP_VERSION)
                    val rcTitle = remoteConfig.getString(KEY_UPDATE_TITLE)
                    val rcChangelog = remoteConfig.getString(KEY_UPDATE_CHANGELOG)
                    val rcUrl = remoteConfig.getString(KEY_APK_DOWNLOAD_URL).ifBlank { remoteConfig.getString(KEY_UPDATE_URL) }

                    if (rcLatestCode > 0) {
                        latestCode = rcLatestCode
                        if (rcLatestName.isNotBlank()) latestName = rcLatestName
                        force = rcForce
                        if (rcMinSupported > 0) minSupportedCode = rcMinSupported
                        if (rcTitle.isNotBlank()) title = rcTitle
                        if (rcChangelog.isNotBlank()) changelog = rcChangelog
                        if (rcUrl.isNotBlank()) downloadUrl = rcUrl
                    } else if (rcMinAppVersion.isNotBlank()) {
                        if (RemoteConfigManager.isVersionLower(currentName, rcMinAppVersion)) {
                            force = true
                            latestName = rcMinAppVersion
                        }
                        if (rcUrl.isNotBlank()) downloadUrl = rcUrl
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "RemoteConfig fetch error (will try Firestore fallback): ${e.message}")
            }

            // 2. Secondary Fallback: Unified Static CDN config.json (0 Firestore reads), then Firestore 'app_config/update' (12h)
            if (latestCode <= currentCode && !RemoteConfigManager.isVersionLower(currentName, latestName)) {
                try {
                    val staticRoot = com.example.data.config.StaticConfigClient.fetchIfStale(context, forceRefresh)
                    val staticUpdate = com.example.data.config.StaticConfigClient.getUpdateObject(staticRoot)
                    if (staticUpdate != null) {
                        val sCode = staticUpdate.optInt("latest_version_code", 0)
                        val sName = staticUpdate.optString("latest_version_name", "")
                        val sForce = staticUpdate.optBoolean("force_update", false)
                        val sMin = staticUpdate.optInt("min_supported_version", 0)
                        val sTitle = staticUpdate.optString("update_title", "")
                        val sChangelog = staticUpdate.optString("update_changelog", "")
                        val sUrl = staticUpdate.optString("apk_download_url").ifBlank { staticUpdate.optString("update_url") }
                        if (sCode > 0 || sName.isNotBlank()) {
                            if (sCode > 0) latestCode = sCode
                            if (sName.isNotBlank()) latestName = sName
                            force = sForce
                            if (sMin > 0) minSupportedCode = sMin
                            if (sTitle.isNotBlank()) title = sTitle
                            if (sChangelog.isNotBlank()) changelog = sChangelog
                            if (sUrl.isNotBlank()) downloadUrl = sUrl
                        }
                    } else {
                        val updatePrefs = context.getSharedPreferences(UPDATE_PREFS_NAME, Context.MODE_PRIVATE)
                        val now = System.currentTimeMillis()
                        val lastFsCheck = updatePrefs.getLong(KEY_LAST_FS_UPDATE_CHECK_MS, 0L)
                        val shouldCheckFirestore = forceRefresh || (now - lastFsCheck >= FS_UPDATE_CHECK_THROTTLE_MS)

                        if (shouldCheckFirestore && FirebaseApp.getApps(context).isNotEmpty()) {
                            val db = FirebaseFirestore.getInstance()
                            val doc = db.collection("app_config").document("update").get().await()
                            updatePrefs.edit().putLong(KEY_LAST_FS_UPDATE_CHECK_MS, now).apply()
                            if (doc.exists()) {
                                val fsCode = doc.getLong("latest_version_code")?.toInt() ?: 0
                                val fsName = doc.getString("latest_version_name") ?: ""
                                val fsForce = doc.getBoolean("force_update") ?: false
                                val fsMin = doc.getLong("min_supported_version")?.toInt() ?: 0
                                val fsTitle = doc.getString("update_title") ?: ""
                                val fsChangelog = doc.getString("update_changelog") ?: ""
                                val fsUrl = doc.getString("apk_download_url")
                                    ?: doc.getString("update_url")
                                    ?: ""

                                if (fsCode > 0 || fsName.isNotBlank()) {
                                    if (fsCode > 0) latestCode = fsCode
                                    if (fsName.isNotBlank()) latestName = fsName
                                    force = fsForce
                                    if (fsMin > 0) minSupportedCode = fsMin
                                    if (fsTitle.isNotBlank()) title = fsTitle
                                    if (fsChangelog.isNotBlank()) changelog = fsChangelog
                                    if (fsUrl.isNotBlank()) downloadUrl = fsUrl
                                }
                            }
                        }
                    }

                    // Reuse already-fetched RemoteConfigManager updateUrl instead of doing a 2nd Firestore read
                    if (downloadUrl.isBlank()) {
                        val cachedGlobalUrl = RemoteConfigManager.configState.value.updateUrl
                        if (cachedGlobalUrl.isNotBlank()) {
                            downloadUrl = cachedGlobalUrl
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Firestore update config check skipped/fallback: ${e.message}")
                }
            }

            val isSemanticNewer = RemoteConfigManager.isVersionLower(currentName, latestName)
            val isOutdated = latestCode > currentCode || currentCode < minSupportedCode || isSemanticNewer
            val isMandatory = (force && isOutdated) || (currentCode < minSupportedCode)

            val info = AppUpdateInfo(
                currentVersionCode = currentCode,
                currentVersionName = currentName,
                latestVersionCode = latestCode,
                latestVersionName = latestName,
                forceUpdate = isMandatory,
                minSupportedVersionCode = minSupportedCode,
                title = title,
                changelog = changelog,
                apkDownloadUrl = downloadUrl,
                isUpdateAvailable = isOutdated
            )

            _updateInfo.value = info
            info
        }
    }

    /**
     * Cancel an ongoing in-app APK download
     */
    fun cancelDownload() {
        try {
            activeCall?.cancel()
        } catch (_: Exception) {}
        activeCall = null
        _downloadState.value = DownloadProgressState()
    }

    /**
     * Download the APK file in-app with real-time progress, speed calculation,
     * HTML landing-page APK link resolution, and automatic package installation.
     */
    suspend fun downloadApk(context: Context, downloadUrl: String) {
        val rawUrl = downloadUrl.trim().ifBlank {
            _updateInfo.value?.apkDownloadUrl?.trim().orEmpty()
        }
        if (rawUrl.isBlank()) {
            _downloadState.value = _downloadState.value.copy(
                isDownloading = false,
                errorMessage = "Update link is not configured yet. Try downloading from the website."
            )
            return
        }

        if (!rawUrl.startsWith("https://", ignoreCase = true) && !rawUrl.startsWith("http://", ignoreCase = true)) {
            _downloadState.value = _downloadState.value.copy(
                isDownloading = false,
                errorMessage = "Invalid update URL format."
            )
            return
        }

        withContext(Dispatchers.IO) {
            _downloadState.value = DownloadProgressState(
                isDownloading = true,
                progress = 0f,
                bytesDownloaded = 0L,
                totalBytes = 0L,
                speedBytesPerSec = 0L,
                isCompleted = false,
                needsInstallPermission = false,
                errorMessage = null
            )

            try {
                val apkFile = executeApkDownload(context, rawUrl, allowHtmlResolution = true)
                if (apkFile != null && apkFile.exists() && apkFile.length() > 0L) {
                    val finalSize = apkFile.length()
                    _downloadState.value = DownloadProgressState(
                        isDownloading = false,
                        progress = 1f,
                        bytesDownloaded = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                        isCompleted = true,
                        downloadedFile = apkFile,
                        needsInstallPermission = !canInstallPackages(context),
                        errorMessage = null
                    )

                    // Automatically launch the system APK package installer on completion
                    withContext(Dispatchers.Main) {
                        installApk(context, apkFile)
                    }
                }
            } catch (e: CancellationException) {
                _downloadState.value = DownloadProgressState()
                throw e
            } catch (e: Exception) {
                if (activeCall?.isCanceled() == true) {
                    _downloadState.value = DownloadProgressState()
                    return@withContext
                }
                Log.e(TAG, "Error downloading update APK", e)
                _downloadState.value = DownloadProgressState(
                    isDownloading = false,
                    errorMessage = e.localizedMessage ?: "Network error while downloading update."
                )
            } finally {
                activeCall = null
            }
        }
    }

    private suspend fun executeApkDownload(
        context: Context,
        targetUrl: String,
        allowHtmlResolution: Boolean
    ): File? {
        val request = Request.Builder()
            .url(targetUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}; MaQi-App) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "application/vnd.android.package-archive,application/octet-stream,*/*")
            .build()

        val call = okHttpClient.newCall(request)
        activeCall = call
        val response = call.execute()

        if (!response.isSuccessful) {
            response.close()
            _downloadState.value = DownloadProgressState(
                isDownloading = false,
                errorMessage = "Server returned HTTP ${response.code}. Try downloading via browser."
            )
            return null
        }

        val body = response.body
        if (body == null) {
            response.close()
            _downloadState.value = DownloadProgressState(
                isDownloading = false,
                errorMessage = "Empty response from update server."
            )
            return null
        }

        val contentType = response.header("Content-Type")?.lowercase().orEmpty()
        // If the URL returned an HTML webpage instead of a binary APK, inspect it for a direct .apk link
        if (allowHtmlResolution && contentType.contains("text/html")) {
            val htmlText = try {
                body.string()
            } finally {
                response.close()
            }
            val extractedApkUrl = extractApkUrlFromHtml(targetUrl, htmlText)
            if (!extractedApkUrl.isNullOrBlank() && extractedApkUrl != targetUrl) {
                Log.d(TAG, "Resolved direct APK URL from HTML page: $extractedApkUrl")
                return executeApkDownload(context, extractedApkUrl, allowHtmlResolution = false)
            } else {
                // Target URL is a web download portal without an embedded direct .apk link; open in browser
                _downloadState.value = DownloadProgressState(
                    isDownloading = false,
                    errorMessage = null
                )
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Opening download page in browser...",
                        Toast.LENGTH_SHORT
                    ).show()
                    openInBrowser(context, targetUrl)
                }
                return null
            }
        }

        val totalBytes = body.contentLength()
        val updateDir = File(context.cacheDir, "updates")
        if (!updateDir.exists()) {
            updateDir.mkdirs()
        }

        // Verify sufficient free disk space before streaming the APK to cache
        val requiredBytes = (if (totalBytes > 0L) totalBytes else 15L * 1024 * 1024) + 20L * 1024 * 1024
        val freeBytes = try {
            android.os.StatFs(updateDir.absolutePath).availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
        if (freeBytes < requiredBytes) {
            response.close()
            _downloadState.value = DownloadProgressState(
                isDownloading = false,
                errorMessage = "Not enough storage space to download update. Please free up at least ${requiredBytes / (1024 * 1024)} MB."
            )
            return null
        }

        val apkFile = File(updateDir, "MaQi-update.apk")
        if (apkFile.exists()) {
            apkFile.delete()
        }

        val inputStream = body.byteStream()
        val outputStream = FileOutputStream(apkFile)
        val buffer = ByteArray(32 * 1024)
        var bytesRead: Int
        var totalBytesRead = 0L

        var speedWindowStartMs = System.currentTimeMillis()
        var speedWindowBytes = 0L
        var currentSpeedBps = 0L
        var lastUiEmitMs = 0L

        try {
            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                currentCoroutineContext().ensureActive()
                outputStream.write(buffer, 0, bytesRead)
                totalBytesRead += bytesRead
                speedWindowBytes += bytesRead

                val now = System.currentTimeMillis()
                val elapsedWindowMs = now - speedWindowStartMs
                if (elapsedWindowMs >= 400L) {
                    currentSpeedBps = (speedWindowBytes * 1000L) / elapsedWindowMs.coerceAtLeast(1L)
                    speedWindowStartMs = now
                    speedWindowBytes = 0L
                }

                if (now - lastUiEmitMs >= 80L || (totalBytes > 0 && totalBytesRead == totalBytes)) {
                    lastUiEmitMs = now
                    val progress = if (totalBytes > 0) {
                        (totalBytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        // Smooth pseudo-progress for chunked responses without Content-Length (~12 MB typical APK)
                        (totalBytesRead.toFloat() / (12f * 1024f * 1024f)).coerceIn(0.05f, 0.95f)
                    }

                    _downloadState.value = DownloadProgressState(
                        isDownloading = true,
                        progress = progress,
                        bytesDownloaded = totalBytesRead,
                        totalBytes = totalBytes,
                        speedBytesPerSec = currentSpeedBps
                    )
                }
            }
            outputStream.flush()
        } finally {
            try { outputStream.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}
            try { response.close() } catch (_: Exception) {}
        }

        if (apkFile.length() < 1024L) {
            apkFile.delete()
            _downloadState.value = DownloadProgressState(
                isDownloading = false,
                errorMessage = "Downloaded update file is incomplete or empty."
            )
            return null
        }

        // Verify APK / ZIP magic header ('P', 'K', 0x03, 0x04) so Android Package Installer never fails with parse error
        if (!isValidApkFile(apkFile)) {
            if (allowHtmlResolution) {
                val contentSample = try {
                    apkFile.readText(Charsets.UTF_8)
                } catch (_: Exception) {
                    ""
                }
                apkFile.delete()
                val extractedApkUrl = extractApkUrlFromHtml(targetUrl, contentSample)
                if (!extractedApkUrl.isNullOrBlank() && extractedApkUrl != targetUrl) {
                    return executeApkDownload(context, extractedApkUrl, allowHtmlResolution = false)
                }
            } else {
                apkFile.delete()
            }

            _downloadState.value = DownloadProgressState(
                isDownloading = false,
                errorMessage = "The download link points to a web page instead of a direct .apk file. Tap 'Download via Browser' below."
            )
            return null
        }

        // Verify downloaded APK belongs to this package and isn't a downgrade / corrupt archive
        if (!isMatchingPackageApk(context, apkFile)) {
            apkFile.delete()
            _downloadState.value = DownloadProgressState(
                isDownloading = false,
                errorMessage = "Downloaded APK failed package integrity verification. Please try downloading via browser."
            )
            return null
        }

        return apkFile
    }

    private fun isMatchingPackageApk(context: Context, apkFile: File): Boolean {
        return try {
            val archiveInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0) ?: return false
            if (archiveInfo.packageName != context.packageName) {
                Log.e(TAG, "APK package mismatch: expected=${context.packageName}, got=${archiveInfo.packageName}")
                return false
            }
            val currentInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val archiveVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archiveInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archiveInfo.versionCode.toLong()
            }
            val currentVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                currentInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                currentInfo.versionCode.toLong()
            }
            if (archiveVersion < currentVersion) {
                Log.e(TAG, "APK version downgrade rejected: archive=$archiveVersion, current=$currentVersion")
                return false
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "APK archive verification error: ${e.message}")
            false
        }
    }

    private fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                val read = fis.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() && // 'P'
                    header[1] == 0x4B.toByte() && // 'K'
                    (header[2] == 0x03.toByte() || header[2] == 0x05.toByte() || header[2] == 0x07.toByte())
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun extractApkUrlFromHtml(baseUrl: String, html: String): String? {
        if (html.isBlank()) return null
        return try {
            // Look for direct https://...apk or href="...apk" links
            val fullUrlRegex = Regex("""https?://[^\s"'<>]+\.apk(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
            fullUrlRegex.find(html)?.value?.let { return it }

            val hrefRegex = Regex("""href\s*=\s*["']([^"']+\.apk(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE)
            val relativeMatch = hrefRegex.find(html)?.groupValues?.getOrNull(1)
            if (!relativeMatch.isNullOrBlank()) {
                return URI(baseUrl).resolve(relativeMatch).toString()
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Launch the Android system Package Installer for the downloaded APK file.
     * Automatically handles Android 8.0+ 'Install unknown apps' permission flow.
     */
    fun installApk(context: Context, apkFile: File? = null) {
        val targetFile = apkFile
            ?: _downloadState.value.downloadedFile
            ?: File(File(context.cacheDir, "updates"), "MaQi-update.apk")

        if (!targetFile.exists() || targetFile.length() <= 0L) {
            val fallbackUrl = _updateInfo.value?.apkDownloadUrl?.ifBlank { "https://maqiii.web.app" }
                ?: "https://maqiii.web.app"
            openInBrowser(context, fallbackUrl)
            return
        }

        // Check Android 8.0+ (API 26+) install packages permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !canInstallPackages(context)) {
            _downloadState.value = _downloadState.value.copy(
                needsInstallPermission = true,
                errorMessage = null
            )
            Toast.makeText(
                context,
                "Please allow 'Install unknown apps' to install the MaQi update",
                Toast.LENGTH_LONG
            ).show()
            openInstallPermissionSettings(context)
            return
        }

        try {
            _downloadState.value = _downloadState.value.copy(
                needsInstallPermission = false,
                errorMessage = null
            )

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            }

            context.startActivity(installIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch package installer for APK", e)
            _downloadState.value = _downloadState.value.copy(
                errorMessage = "Could not launch installer (${e.localizedMessage}). Try downloading via browser."
            )
        }
    }

    /**
     * Fallback to opening download URL in default browser
     */
    fun openInBrowser(context: Context, url: String) {
        try {
            val target = url.trim().ifBlank { "https://maqiii.web.app" }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open browser", e)
        }
    }

    fun resetDownloadState() {
        _downloadState.value = DownloadProgressState()
    }

    fun dismissUpdate() {
        _updateInfo.value = _updateInfo.value?.copy(isUpdateAvailable = false)
    }
}
