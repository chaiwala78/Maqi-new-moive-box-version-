package com.example.data.downloader

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.Locale

data class DownloadStorageOption(
    val key: String,
    val label: String,
    val subtitle: String,
    val dir: File,
    val availableBytes: Long,
    val isRemovable: Boolean
)

/**
 * Manages scoped-storage-safe offline download locations (zero broad permissions required):
 * - Internal app storage (default, existing downloads stay untouched)
 * - Primary external app storage (Android/data/<pkg>/files/downloads)
 * - Removable SD card(s) when mounted
 *
 * Existing partial/completed download directories are always checked across all mounted roots
 * so switching storage location never breaks in-progress resume or cancel cleanup.
 */
object DownloadStorage {
    private const val PREFS_NAME = "maqi_settings"
    private const val KEY_LOCATION = "download_storage_location"
    const val KEY_INTERNAL = "internal"
    private const val DOWNLOADS_SUBDIR = "downloads"

    fun getSelectedLocationKey(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOCATION, KEY_INTERNAL)
            ?: KEY_INTERNAL
    }

    fun setSelectedLocationKey(context: Context, key: String) {
        val options = getAvailableLocations(context)
        val validKey = if (options.any { it.key == key }) key else KEY_INTERNAL
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCATION, validKey)
            .apply()
    }

    fun getAvailableLocations(context: Context): List<DownloadStorageOption> {
        val appCtx = context.applicationContext
        val options = mutableListOf<DownloadStorageOption>()

        val internalDir = File(appCtx.filesDir, DOWNLOADS_SUBDIR)
        options.add(
            DownloadStorageOption(
                key = KEY_INTERNAL,
                label = "Internal Storage",
                subtitle = "App private storage (default)",
                dir = internalDir,
                availableBytes = safeAvailableBytes(appCtx.filesDir),
                isRemovable = false
            )
        )

        val externalDirs = try {
            appCtx.getExternalFilesDirs(null).filterNotNull()
        } catch (_: Exception) {
            emptyList()
        }

        externalDirs.forEachIndexed { idx, extRoot ->
            val mounted = try {
                Environment.getExternalStorageState(extRoot) == Environment.MEDIA_MOUNTED
            } catch (_: Exception) {
                false
            }
            if (!mounted) return@forEachIndexed

            val removable = try {
                Environment.isExternalStorageRemovable(extRoot)
            } catch (_: Exception) {
                idx > 0
            }
            val key = if (removable) "sd_card_$idx" else "external_$idx"
            val label = when {
                removable && idx <= 1 -> "SD Card"
                removable -> "SD Card ${idx}"
                else -> "Phone Storage (External)"
            }
            val subtitle = if (removable) {
                "Removable card • Android/data/${appCtx.packageName}/files/downloads"
            } else {
                "Shared app folder • Android/data/${appCtx.packageName}/files/downloads"
            }
            val dlDir = File(extRoot, DOWNLOADS_SUBDIR)
            options.add(
                DownloadStorageOption(
                    key = key,
                    label = label,
                    subtitle = subtitle,
                    dir = dlDir,
                    availableBytes = safeAvailableBytes(extRoot),
                    isRemovable = removable
                )
            )
        }

        return options
    }

    fun getSelectedOption(context: Context): DownloadStorageOption {
        val options = getAvailableLocations(context)
        val savedKey = getSelectedLocationKey(context)
        return options.firstOrNull { it.key == savedKey } ?: options.first()
    }

    fun getSelectedDownloadRoot(context: Context): File {
        val selected = getSelectedOption(context).dir
        return try {
            if (!selected.exists()) selected.mkdirs()
            if (selected.exists() && selected.canWrite()) {
                selected
            } else {
                File(context.applicationContext.filesDir, DOWNLOADS_SUBDIR).apply { mkdirs() }
            }
        } catch (_: Exception) {
            File(context.applicationContext.filesDir, DOWNLOADS_SUBDIR).apply { mkdirs() }
        }
    }

    fun resolveDownloadDir(context: Context, dirName: String): File {
        val options = getAvailableLocations(context)
        // Preserve resume continuity if this episode already exists in another storage root
        for (option in options) {
            val candidate = File(option.dir, dirName)
            if (candidate.exists()) {
                return candidate
            }
        }
        return File(getSelectedDownloadRoot(context), dirName)
    }

    fun getAllExistingDownloadDirs(context: Context, dirName: String): List<File> {
        return getAvailableLocations(context)
            .map { File(it.dir, dirName) }
            .filter { it.exists() }
    }

    fun getAvailableBytesForSelected(context: Context): Long {
        val root = getSelectedDownloadRoot(context)
        return safeAvailableBytes(root)
    }

    fun formatFreeGb(bytes: Long): String {
        val gb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f GB free", gb)
    }

    private fun safeAvailableBytes(dir: File): Long {
        return try {
            val target = if (dir.exists()) dir else (dir.parentFile ?: dir)
            StatFs(target.absolutePath).availableBytes.coerceAtLeast(0L)
        } catch (_: Exception) {
            0L
        }
    }
}
