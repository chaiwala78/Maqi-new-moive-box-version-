package com.example.data.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.BuildConfig
import java.security.MessageDigest

/**
 * Defensive native integrity bridge backed by stripped `libmaqi_guard.so`.
 *
 * - Verifies the APK signing certificate SHA-256 in constant time inside native C++
 * - Detects active debugger (`TracerPid`) and injected hooking libraries in release builds
 * - Supplies masked vault key seeds without keeping plain literals in DEX bytecode
 */
internal object MaQiNativeGuard {

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var lastFlags: Int = 0

    init {
        loaded = try {
            System.loadLibrary("maqi_guard")
            true
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    private external fun nativeVerifyIntegrity(certSha256: ByteArray?, enforceCertAndDebug: Boolean): Int

    @JvmStatic
    private external fun nativeGetRuntimeBaseMask(): Int

    @JvmStatic
    private external fun nativeGetMbVaultSeed(): String

    @JvmStatic
    private external fun nativeGetEdgeVaultSalt(): String

    @JvmStatic
    private external fun nativeGetCastleMobSuffix(): String

    @JvmStatic
    private external fun nativeGetCastleTvSuffix(): String

    fun isNativeLoaded(): Boolean = loaded

    fun verifyIntegrity(context: Context): Int {
        val enforce = !BuildConfig.DEBUG
        if (!loaded) {
            lastFlags = if (enforce) 0x10 else 0
            return lastFlags
        }
        val certDigest = if (enforce) computeApkCertDigest(context) else null
        return try {
            val flags = nativeVerifyIntegrity(certDigest, enforce)
            lastFlags = flags
            flags
        } catch (_: Throwable) {
            lastFlags = if (enforce) 0x10 else 0
            lastFlags
        }
    }

    fun isClean(): Boolean = lastFlags == 0

    fun getRuntimeBaseMask(): Int {
        val fallback = ((0x1F * 3) xor 0x07) and 0xFF
        if (!loaded) return if (!BuildConfig.DEBUG) fallback xor 0x41 else fallback
        return try {
            nativeGetRuntimeBaseMask() and 0xFF
        } catch (_: Throwable) {
            if (!BuildConfig.DEBUG) fallback xor 0x41 else fallback
        }
    }

    fun getMbVaultSeed(): String {
        if (loaded) {
            runCatching { return nativeGetMbVaultSeed() }
        }
        if (BuildConfig.DEBUG) {
            return buildString {
                append("MaQi"); append("_MB_"); append("Vault_")
                append("v3_"); append("Key_"); append("986f")
            }
        }
        return ""
    }

    fun getEdgeVaultSalt(): String {
        if (loaded) {
            runCatching { return nativeGetEdgeVaultSalt() }
        }
        if (BuildConfig.DEBUG) {
            return buildString {
                append("MaQi"); append("_Vault_")
                append("v2_Edge_"); append("Key_986f")
            }
        }
        return ""
    }

    fun getCastleMobSuffix(): String {
        if (loaded) {
            runCatching { return nativeGetCastleMobSuffix() }
        }
        return ""
    }

    fun getCastleTvSuffix(): String {
        if (loaded) {
            runCatching { return nativeGetCastleTvSuffix() }
        }
        return ""
    }

    private fun computeApkCertDigest(context: Context): ByteArray? {
        return try {
            val appCtx = context.applicationContext
            val pm = appCtx.packageManager
            val pkgName = appCtx.packageName
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
                val sigs = info.signingInfo?.apkContentsSigners ?: info.signingInfo?.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes != null) {
                MessageDigest.getInstance("SHA-256").digest(certBytes)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
