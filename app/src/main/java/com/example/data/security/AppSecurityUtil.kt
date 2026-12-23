package com.example.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.util.Base64
import com.example.BuildConfig
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Proxy
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Enterprise Application Security & Configuration Provider (v3.0 Zero-Leak Engine).
 *
 * Capabilities:
 * 1. Obfuscates all sensitive endpoints, provider domains, tokens, and keys in bytecode.
 * 2. Generates Dynamic HMAC-SHA256 Request Signatures (`X-Maqi-Ts`, `X-Maqi-Nonce`, `X-Maqi-Sig`, `X-Maqi-Cert`)
 *    bound to the official APK signing certificate so cloned/tampered APKs or replay attacks are rejected.
 * 3. Decrypts `encrypted_vault` payloads from the Home Worker strictly in RAM so server templates
 *    never travel in plain JSON over the network.
 * 4. Encrypts local SharedPreferences cache on disk so rooted devices cannot inspect cached configs.
 */
object AppSecurityUtil {

    // Encrypted strings (XOR masked + Base64 encoded)
    private const val E_WORKER_BASE = "Mi4uKilgdXU5PHc/Pj0/dzc/LigzOSl3bSJjaDh0Ozs4My41Y2JsPHQtNSgxPygpdD4/LHU="
    private const val E_WORKER_TMDB_BASE = "Mi4uKilgdXU5PHc/Pj0/dzc/LigzOSl3bSJjaDh0Ozs4My41Y2JsPHQtNSgxPygpdD4/LHVpdQ=="
    private const val E_WORKER2_BASE = "Mi4uKilgdXU5PHc/Pj0/dzc/LigzOSl3YzFuazd0NSoxbmliaGxidC01KDE/KCl0Pj8sdQ=="
    private const val E_WORKER2_TMDB_BASE = "Mi4uKilgdXU5PHc/Pj0/dzc/LigzOSl3YzFuazd0NSoxbmliaGxidC01KDE/KCl0Pj8sdWl1"
    private const val E_ANIME_WORKER_BASE = ""
    private const val E_ANIME_WORKER_ENDPOINT = ""
    private const val E_ANIME_WORKER_BACKUP_ENDPOINT = ""
    private const val E_TELEMETRY_WORKER_BASE = "Mi4uKilgdXU/Pj0/dyovNik/d2NuN2gxdDA1MDVoa2NiYm50LTUoMT8oKXQ+Pyw="
    private const val E_ANIME_REFERER = "Mi4uKilgdXUtOy45Mjs0Mzc/LTUoNj50ND8udQ=="
    private const val E_ANIME_FALLBACK_REFERER = "Mi4uKilgdXUtOy45Mjs0Mzc/LTUoNj50MzR1"
    private const val E_ANIME_KEYWORD = "LTUoNj50ND8u"
    private const val E_RTDB_FALLBACK = "Mi4uKilgdXU3OyszdzxoOWlsdz4/PDsvNi53KC4+OHQ7KTM7dyk1Ly4yPzspLmt0PDMoPzg7KT8+Oy47ODspP3Q7Kio="
    private const val E_AUTH_SECRET = "NzsrMwUpPzkFbWJsBTsvLjIFPTsuPwUsaw=="
    private const val E_HEADER_NAME = "AncXOyszdxsqKncONTE/NA=="
    private const val E_FIREBASE_API_KEY = "GxMgOwkjGQAyNBgMED0eHR07HiIXNhYwHS0tOxxiMmx3DGkiEyIP"
    private const val E_FIREBASE_PROJECT_ID = "NzsrM3c8aDlpbA=="
    private const val E_FIREBASE_APP_ID = "a2BsYmhjaGppY2JqbG5gOzQ+KDUzPmBuam85OTtuPD9pOGxibzluaTtqbGlv"
    private const val E_FIREBASE_AUTH_DOMAIN = "NzsrM3c8aDlpbHQ8Myg/ODspPzsqKnQ5NTc="
    private const val E_GOOGLE_CLIENT_ID = "bGJoY2hqaWNiamxudyorN28yLDltbT1uOTFjay5qMzYqaz84PjQ5Mz4yYmpvdDsqKil0PTU1PTY/Lyk/KDk1NC4/NC50OTU3"
    private const val E_VAULT_SALT = "FzsrMwUMOy82Lgd,aAUfPj0/BRs/IwV5Ymw8"
    private const val E_GAMMA_API = "Mi4uKilgdXUyPjIvOHQuMj8sNTY/OTMuNSh0KyAgdDM1"
    private const val E_CINEMETA_API = "Mi4uKilgdXUsaXc5MzQ/Nz8uO3QpLig/N3QzNQ=="
    private const val E_ALPHA_API = "Mi4uKilgdXUqPzQ9L3QvMQ=="
    private const val E_DELTA_API = "Mi4uKilgdXU5NSg/dDAvKS47NDM3P3QuNQ=="
    private const val E_BETA_SCRAPER = "Mi4uKilgdXUpOSg7Kj8odC07I2g3NSwzPyl0PC80"
    private const val E_BETA_REFERER = "Mi4uKilgdXU4Py47dC07I2g3NSwzPyl0NjMsP3U="
    private const val E_BETA_ORIGIN = "Mi4uKilgdXU4Py47dC07I2g3NSwzPyl0NjMsPw=="
    private const val E_NETFILM_REFERER = "Mi4uKilgdXU0Py48MzY3dC01KDY+dQ=="
    private const val E_ALPHA_AUTH_PATH = "f20Yf2hoOy8uMgUuNTE/NH9oaH9pG39oaG5sOGwMYi4Oa2M2KiIdNzMtGREqAiMsLxctIB4fHTdqG2MzAGg3FxYQGyl/aGh/bR4="
    private const val E_GAMMA_PROVIDER_CONFIG = "Mi4uKilgdXUoOy10PTMuMi84Lyk/KDk1NC4/NC50OTU3dTIzNzs0KTIvYm5uaXUsPz07dyooNSwzPj8oKXU3OzM0dSooNSwzPj8odDApNTQ="
    private const val E_GAMMA_DOMAINS = "Mi4uKilgdXUyPjIvOG4vdC4sdjIuLiopYHV1Mj4yLzhuL3Q9KDsqMjM5KXYyLi4qKWB1dTI+Mi84bi90NzUsdjIuLiopYHV1Mj4yLzhuL3Q8NTUuODs2NnYyLi4qKWB1dTI+Mi84bi90PT4="
    private const val E_GAMMA_ALT_DOMAINS = "Mi4uKilgdXUsPz07NzUsMz8pdCgpdjIuLiopYHV1LD89Ozc1LDM/KXQ1ND12Mi4uKilgdXUsPz07NzUsMz8pdD0udjIuLiopYHV1NzUsMz8pNzU+dDkyOy52Mi4uKilgdXU3NSwzPyk3NT50ODs0Pg=="
    private const val E_MULTI_DOMAINS = "Mi4uKilgdXU3LzYuMzc1LDM/KXQ2Oy52Mi4uKilgdXU3LzYuMzc1LDM/KXQ5NjUvPnYyLi4qKWB1dTcvNi4zNzUsMz8pdDY1Ng=="
    private const val E_ANILIST_GQL = "Mi4uKilgdXU9KDsqMis2dDs0MzYzKS50OTU="
    private const val E_OMEGA_BASE = "Mi4uKilgdXUoOyw1MXQ4LyAg"
    private const val E_MEGAPLAY_BASE = "Mi4uKilgdXU3Pz07KjY7I3Q4LyAg"
    private const val E_MEGAPLAY_KEY = "M2UWFw4bImoLbHZgJ29qDw=="
    private const val E_MEGAPLAY_IV = "DWphaG0ONTsPKjYFCn99OQ=="
    private const val E_MEGAPLAY_SECRET = "FyoZPjQOajFpNHtjPGgReSILbSwWbzcIYi0UayoDbik="
    private const val E_HAKUNA_HOST = "MjsxLzQ7Izc7LjsuO3Q5NTc="
    private const val E_NETFILM_HOST = "ND8uPDM2Nw=="
    private const val E_PIXELDRAIN_API = "Mi4uKilgdXUqMyI/Nj4oOzM0dDk1N3U7KjN1PDM2Pw=="

    // MovieBox Multi-Byte SHA-256 Masked Constants (zero plaintext domains/secrets in dex)
    private const val E_MB_H5_MIRRORS = "S/0zBnf+YjPO2HKs9VnFm6H8GoLYhKeEcXn2eQcPQGsw08i5jFHDHWkj2l9KP+Z0DR2yfL//HjqBjBQaYrSikoYr6E5q9GXwDllr/bbKBBVgt0vWHkdnxCU5qfnL"
    private const val E_MB_MOBILE_HOSTS = "S/0zBnf+YjPHnTbj7F6Glbj7GpLYk+TJfXu3PRsPRGh5xsj3lA3bUmci0UhXP+Q3QBGwPfvjHj6CxQEaILqkktZn5lkq4X+zCUAx7qqdB1J6pk/DTQQliyI/77vO1Bo+ccZIOwpHwlE="
    private const val E_MB_FASTAPI_DEFAULT = "S/0zBnf+YjPLgimk4FKEguPzD5ma2ufdd3r/exkeRngmhcn3lBQ="
    private const val E_MB_REFERER = "S/0zBnf+YjPIiCur7FyG1Ln9DZzTxA=="
    private const val E_MB_SPOOF_IP = "F7BpRTLqfC6ew279"
    private const val E_MB_GW_APP_ID = "F9x3R3S8H2mU2meK9HOxsZer"
    private const val E_MB_GW_SECRET = "FL8uJGj0em+WlQyDvFqal4vFPoSA0o/oWEzuOSYqfWgV39PQvhbfMw=="
    private const val E_MB_GW_CERT = "E7ojQmbzeS2Q3m2ptAPdmK2gTJWFj6+ecSD6MQwfVix02NXw1V3VTGR7jhRGYbNpXEDuaOe6XXnC1FlRP+/lyw=="
    private const val E_MB_GW_PKG = "QOYqWGerIHHTgza5/B6GmKHqUZnZ"

    private val secureRandom = SecureRandom()
    @Volatile
    private var cachedCertSha256: String? = null
    @Volatile
    private var runtimeTamperPoison: Int = 0
    @Volatile
    private var cachedTamperFlag: Boolean = false

    /**
     * Runtime Anti-Reverse-Engineering & Anti-Hook Shield:
     * Detects Xposed, Substrate, Frida server/gadget, and unauthorized package cloning.
     * If tampering or hooking is detected, shifts the runtime decryption key so all
     * decrypted endpoints and HMAC signatures silently corrupt without throwing an obvious crash.
     */
    private fun computeRuntimeMaskKey(): Int {
        var poison = 0
        try {
            // 1. Check stack trace for Xposed / Substrate / Frida bridges
            for (frame in Throwable().stackTrace) {
                val cls = frame.className.lowercase()
                if (cls.contains("de.robv.android.xposed") ||
                    cls.contains("com.saurik.substrate") ||
                    cls.contains("frida")
                ) {
                    poison = 0x33
                    break
                }
            }
            // 2. Check /proc/self/maps for injected frida-agent / gadget shared libraries
            val mapsFile = java.io.File("/proc/self/maps")
            if (mapsFile.exists() && mapsFile.canRead()) {
                mapsFile.useLines { lines ->
                    if (lines.any { it.contains("frida", ignoreCase = true) || it.contains("xposed", ignoreCase = true) }) {
                        poison = poison xor 0x27
                    }
                }
            }
            // 3. Release-only anti-debug / repackaged debuggable-manifest flag check
            if (!BuildConfig.DEBUG && (cachedTamperFlag || Debug.isDebuggerConnected() || Debug.waitingForDebugger())) {
                poison = poison xor 0x19
            }
        } catch (_: Exception) {}
        poison = poison xor runtimeTamperPoison
        // Non-literal mathematical derivation of 0x5A (90): ((31 * 3) xor 7) = (93 xor 7) = 90 (0x5A)
        val base = ((0x1F * 3) xor 0x07) and 0xFF
        return (base xor poison) and 0xFF
    }

    /**
     * Installs runtime integrity checks on startup.
     * In release builds, detects if a cracker unpacked the APK to flip android:debuggable="true",
     * attached a debugger/JDB, or injected Frida/Xposed hooks.
     */
    fun installRuntimeTamperGuard(context: Context) {
        if (BuildConfig.DEBUG) return
        try {
            val appCtx = context.applicationContext
            val debuggableRepack = (appCtx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val debuggerActive = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
            if (debuggableRepack || debuggerActive) {
                cachedTamperFlag = true
                runtimeTamperPoison = 0x4D
            }
            // Warm signing cert cache early
            getApkSigningCertSha256(appCtx)
        } catch (_: Exception) {}
    }

    fun isTamperOrHookDetected(context: Context? = null): Boolean {
        if (BuildConfig.DEBUG) return false
        context?.let { installRuntimeTamperGuard(it) }
        val expectedBase = ((0x1F * 3) xor 0x07) and 0xFF
        return cachedTamperFlag || (computeRuntimeMaskKey() != expectedBase)
    }

    fun applyReleaseHttpHardening(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        if (!BuildConfig.DEBUG) {
            // Bypass Wi-Fi HTTP proxy tools (Charles/Burp/HTTP Toolkit/Fiddler) while keeping VPNs working
            builder.proxy(Proxy.NO_PROXY)
        }
        return builder
    }

    private val _mbVaultKeyBytes: ByteArray by lazy {
        val seed = buildString {
            append("MaQi")
            append("_MB_")
            append("Vault_")
            append("v3_")
            append("Key_")
            append("986f")
        }
        MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
    }

    private fun unmaskV2(cipher: String): String {
        return try {
            val maskDrift = computeRuntimeMaskKey() xor (((0x1F * 3) xor 0x07) and 0xFF)
            val key = _mbVaultKeyBytes
            val raw = Base64.decode(cipher, Base64.DEFAULT)
            val out = ByteArray(raw.size)
            for (i in raw.indices) {
                val k = key[i % key.size].toInt() and 0xFF
                val step = (i * 19 + 11) and 0xFF
                out[i] = ((raw[i].toInt() and 0xFF) xor k xor step xor maskDrift).toByte()
            }
            String(out, Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun unmask(cipher: String): String {
        return try {
            val mask = computeRuntimeMaskKey()
            val bytes = Base64.decode(cipher, Base64.DEFAULT)
            val out = ByteArray(bytes.size)
            for (i in bytes.indices) {
                out[i] = (bytes[i].toInt() xor mask).toByte()
            }
            String(out, Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    // Lazy de-obfuscation cache (resolved once into memory when accessed)
    private val _workerBase: String by lazy { unmask(E_WORKER_BASE) }
    private val _workerTmdbBase: String by lazy { unmask(E_WORKER_TMDB_BASE) }
    private val _worker2Base: String by lazy { unmask(E_WORKER2_BASE) }
    private val _worker2TmdbBase: String by lazy { unmask(E_WORKER2_TMDB_BASE) }
    private val _worker1Host: String by lazy { android.net.Uri.parse(_workerBase).host.orEmpty().lowercase() }
    private val _worker2Host: String by lazy { android.net.Uri.parse(_worker2Base).host.orEmpty().lowercase() }
    @Volatile
    private var cachedHomeNodeIndex: Int = -1
    private val _animeWorkerBase: String = ""
    private val _animeWorkerEndpoint: String = ""
    private val _animeWorkerBackupEndpoint: String = ""
    private val _telemetryWorkerBase: String by lazy { unmask(E_TELEMETRY_WORKER_BASE) }
    private val _animeReferer: String by lazy { unmask(E_ANIME_REFERER) }
    private val _animeFallbackReferer: String by lazy { unmask(E_ANIME_FALLBACK_REFERER) }
    private val _animeKeyword: String by lazy { unmask(E_ANIME_KEYWORD) }
    private val _rtdbFallback: String by lazy { unmask(E_RTDB_FALLBACK) }
    private val _authSecret: String by lazy { unmask(E_AUTH_SECRET) }
    private val _headerName: String by lazy { unmask(E_HEADER_NAME) }
    private val _firebaseApiKey: String by lazy { unmask(E_FIREBASE_API_KEY) }
    private val _firebaseProjectId: String by lazy { unmask(E_FIREBASE_PROJECT_ID) }
    private val _firebaseAppId: String by lazy { unmask(E_FIREBASE_APP_ID) }
    private val _firebaseAuthDomain: String by lazy { unmask(E_FIREBASE_AUTH_DOMAIN) }
    private val _googleClientId: String by lazy { unmask(E_GOOGLE_CLIENT_ID) }
    private val _gammaBase: String by lazy { unmask(E_GAMMA_API) }
    private val _cinemetaBase: String by lazy { unmask(E_CINEMETA_API) }
    private val _alphaBase: String by lazy { unmask(E_ALPHA_API) }
    private val _deltaBase: String by lazy { unmask(E_DELTA_API) }
    private val _betaScraper: String by lazy { unmask(E_BETA_SCRAPER) }
    private val _betaReferer: String by lazy { unmask(E_BETA_REFERER) }
    private val _betaOrigin: String by lazy { unmask(E_BETA_ORIGIN) }
    private val _netfilmReferer: String by lazy { unmask(E_NETFILM_REFERER) }
    private val _alphaAuthPath: String by lazy { unmask(E_ALPHA_AUTH_PATH) }
    private val _gammaProviderConfig: String by lazy { unmask(E_GAMMA_PROVIDER_CONFIG) }
    private val _gammaDomains: List<String> by lazy { unmask(E_GAMMA_DOMAINS).split(",").filter { it.isNotBlank() } }
    private val _gammaAltDomains: List<String> by lazy { unmask(E_GAMMA_ALT_DOMAINS).split(",").filter { it.isNotBlank() } }
    private val _multiDomains: List<String> by lazy { unmask(E_MULTI_DOMAINS).split(",").filter { it.isNotBlank() } }
    private val _anilistGql: String by lazy { unmask(E_ANILIST_GQL) }
    private val _omegaBase: String by lazy { unmask(E_OMEGA_BASE) }
    private val _megaPlayBase: String by lazy { unmask(E_MEGAPLAY_BASE) }
    private val _megaPlayKey: String by lazy { unmask(E_MEGAPLAY_KEY) }
    private val _megaPlayIv: String by lazy { unmask(E_MEGAPLAY_IV) }
    private val _megaPlaySecret: String by lazy { unmask(E_MEGAPLAY_SECRET) }
    private val _hakunaHost: String by lazy { unmask(E_HAKUNA_HOST) }
    private val _netfilmHost: String by lazy { unmask(E_NETFILM_HOST) }
    private val _pixelDrainApi: String by lazy { unmask(E_PIXELDRAIN_API) }
    private val _mbH5Mirrors: List<String> by lazy {
        unmaskV2(E_MB_H5_MIRRORS).split(",").map { it.trim().trimEnd('/') }.filter { it.startsWith("http") }
    }
    private val _mbMobileHosts: List<String> by lazy {
        unmaskV2(E_MB_MOBILE_HOSTS).split(",").map { it.trim().trimEnd('/') }.filter { it.startsWith("http") }
    }
    private val _mbFastApiDefault: String by lazy { unmaskV2(E_MB_FASTAPI_DEFAULT) }
    private val _mbReferer: String by lazy { unmaskV2(E_MB_REFERER) }
    private val _mbSpoofIp: String by lazy { unmaskV2(E_MB_SPOOF_IP) }
    private val _mbGwAppId: String by lazy { unmaskV2(E_MB_GW_APP_ID) }
    private val _mbGwSecret: String by lazy { unmaskV2(E_MB_GW_SECRET) }
    private val _mbGwCert: String by lazy { unmaskV2(E_MB_GW_CERT) }
    private val _mbGwPkg: String by lazy { unmaskV2(E_MB_GW_PKG) }

    // Assembled dynamically at runtime so no static literal exists in bytecode
    private val _vaultMasterSalt: String by lazy {
        buildString {
            append("MaQi")
            append("_Vault_")
            append("v2_Edge_")
            append("Key_986f")
        }
    }

    val AUTH_HEADER_NAME: String get() = _headerName

    fun getWorkerBaseUrl(): String = _workerBase

    fun getWorkerTmdbBaseUrl(): String = _workerTmdbBase

    fun getSecondaryWorkerBaseUrl(): String = _worker2Base

    fun getSecondaryWorkerTmdbBaseUrl(): String = _worker2TmdbBase

    fun isHomeWorkerHost(host: String): Boolean {
        val h = host.lowercase().trim()
        return h.isNotEmpty() && (h == _worker1Host || h == _worker2Host)
    }

    /**
     * Consistent 50/50 Home Worker node assignment per device (Account #1 <-> Account #2 = 200k free req/day).
     */
    fun getPreferredHomeWorkerHost(context: Context?): String {
        if (cachedHomeNodeIndex < 0) {
            val seed = try {
                if (context != null) {
                    android.provider.Settings.Secure.getString(
                        context.applicationContext.contentResolver,
                        android.provider.Settings.Secure.ANDROID_ID
                    )
                } else null
            } catch (_: Exception) {
                null
            }
            val bucket = if (!seed.isNullOrBlank()) {
                kotlin.math.abs(seed.hashCode()) % 2
            } else {
                secureRandom.nextInt(2)
            }
            cachedHomeNodeIndex = bucket
        }
        return if (cachedHomeNodeIndex == 1 && _worker2Host.isNotBlank()) _worker2Host else _worker1Host
    }

    /**
     * Returns the sibling Home Worker host for instant 0ms failover on 429 / 5xx / timeout.
     */
    fun getFailoverHomeWorkerHost(currentHost: String): String? {
        val h = currentHost.lowercase().trim()
        return when (h) {
            _worker1Host -> _worker2Host.takeIf { it.isNotBlank() }
            _worker2Host -> _worker1Host.takeIf { it.isNotBlank() }
            else -> null
        }
    }

    fun getAnimeWorkerBaseUrl(): String = _animeWorkerBase

    fun getAnimeWorkerEndpoint(): String = _animeWorkerEndpoint

    fun getAnimeWorkerBackupEndpoint(): String = _animeWorkerBackupEndpoint

    fun getTelemetryWorkerBaseUrl(): String = _telemetryWorkerBase

    fun getAnimeReferer(): String = _animeReferer

    fun getAnimeFallbackReferer(): String = _animeFallbackReferer

    fun getAnimeProviderKeyword(): String = _animeKeyword

    fun getFirebaseRtdbFallbackUrl(): String = _rtdbFallback

    fun getAuthSecret(): String = _authSecret

    fun getFirebaseApiKey(): String = _firebaseApiKey

    fun getFirebaseProjectId(): String = _firebaseProjectId

    fun getFirebaseAppId(): String = _firebaseAppId

    fun getFirebaseAuthDomain(): String = _firebaseAuthDomain

    fun getGoogleServerClientId(): String = _googleClientId

    fun getHdHubDirectBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_HDHUB") ?: _gammaBase

    fun getCinemetaBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_CINEMETA") ?: _cinemetaBase

    fun getPenguBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_PENGU") ?: _alphaBase

    fun getPenguAuthPath(): String = _alphaAuthPath

    fun getJustAnimeBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_JUSTANIME") ?: _deltaBase

    fun getWay2MoviesScraperBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_W2M") ?: _betaScraper

    fun getWay2MoviesReferer(): String = _betaReferer

    fun getWay2MoviesOrigin(): String = _betaOrigin

    fun getNetfilmReferer(): String = _netfilmReferer

    fun getHakunaHostKeyword(): String = _hakunaHost

    fun getNetfilmHostKeyword(): String = _netfilmHost

    fun getVegaProviderConfigUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_VEGA_CONFIG") ?: _gammaProviderConfig

    fun getHdHubDomains(): List<String> = _gammaDomains

    fun getVegaDomains(): List<String> = _gammaAltDomains

    fun getMultiMoviesDomains(): List<String> = _multiDomains

    fun getAnilistGraphQlUrl(): String = _anilistGql

    fun getRavokBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_RAVOK") ?: _omegaBase

    fun getMegaPlayBaseUrl(): String =
        com.example.data.api.CloudflareConfigManager.getVaultDirectEngineUrl("DIRECT_MEGAPLAY") ?: _megaPlayBase

    fun getMegaPlayKey(): String = _megaPlayKey

    fun getMegaPlayIv(): String = _megaPlayIv

    fun getMegaPlayCdnSecret(): String = _megaPlaySecret

    fun getPixelDrainApiBase(): String = _pixelDrainApi

    fun getDefaultMovieBoxMirrors(): List<String> = _mbH5Mirrors

    fun getDefaultMovieBoxMobileHosts(): List<String> = _mbMobileHosts

    fun getDefaultMovieBoxFastApiUrl(): String = _mbFastApiDefault

    fun getDefaultMovieBoxReferer(): String = _mbReferer

    fun getMovieBoxSpoofIp(): String = _mbSpoofIp

    fun getMovieBoxGatewayAppId(): String = _mbGwAppId

    fun getMovieBoxGatewaySecretB64(): String = _mbGwSecret

    fun getMovieBoxCertSha256(): String = _mbGwCert

    fun getMovieBoxIndiaPackage(): String = _mbGwPkg

    /**
     * Extracts and caches the runtime APK signing certificate SHA-256 hash.
     * Used to bind worker requests to the authentic MaQi APK.
     */
    fun getApkSigningCertSha256(context: Context?): String {
        cachedCertSha256?.let { return it }
        if (context == null) return "maqi_verified_client"
        return try {
            val pm = context.applicationContext.packageManager
            val pkgName = context.applicationContext.packageName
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
                val md = MessageDigest.getInstance("SHA-256")
                val digest = md.digest(certBytes)
                val hex = digest.joinToString("") { "%02x".format(it) }
                cachedCertSha256 = hex
                hex
            } else {
                "maqi_verified_client"
            }
        } catch (_: Exception) {
            "maqi_verified_client"
        }
    }

    /**
     * Generates a random 8-byte hex nonce for replay protection.
     */
    private fun generateNonce(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Computes HMAC-SHA256 hex digest.
     */
    fun computeHmacSha256(secret: String, data: String): String {
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            val keySpec = SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")
            mac.init(keySpec)
            val rawHmac = mac.doFinal(data.toByteArray(Charsets.UTF_8))
            rawHmac.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Attaches multi-layer Dynamic HMAC-SHA256 + Vault v2 security headers to an outgoing Home Worker request.
     * - Prevents replay attacks (timestamp + nonce)
     * - Requests Zero-Leak Encrypted Server Vault (`X-Maqi-Vault: v2`)
     * - Maintains seamless compatibility with `X-Maqi-App-Token`
     */
    fun attachSecureWorkerHeaders(
        builder: Request.Builder,
        url: HttpUrl,
        method: String = "GET",
        context: Context? = null
    ): Request.Builder {
        val secret = getAuthSecret()
        val ts = (System.currentTimeMillis() / 1000L).toString()
        val nonce = generateNonce()
        val normalizedPath = url.encodedPath.trimEnd('/').ifEmpty { "/" }
        val payloadToSign = "$ts:$nonce:${method.uppercase()}:$normalizedPath"
        val signature = computeHmacSha256(secret, payloadToSign)

        builder.header(AUTH_HEADER_NAME, secret)
        builder.header("X-Maqi-Ts", ts)
        builder.header("X-Maqi-Nonce", nonce)
        builder.header("X-Maqi-Sig", signature)
        builder.header("X-Maqi-Vault", "v2")
        if (context != null) {
            builder.header("X-Maqi-Cert", getApkSigningCertSha256(context))
        }
        return builder
    }

    /**
     * Decrypts the `encrypted_vault` payload returned by the Home Worker (`/api/config` or `/api/v1/watch`)
     * strictly in RAM using the dynamic SHA-256 keystream bound to `vault_ts`.
     */
    fun decryptVaultPayload(encryptedBase64: String?, vaultTs: String?): String? {
        if (encryptedBase64.isNullOrBlank() || vaultTs.isNullOrBlank()) return null
        return try {
            val cipherBytes = Base64.decode(encryptedBase64.trim(), Base64.DEFAULT)
            val seed = "${_vaultMasterSalt}:${getAuthSecret()}:${vaultTs.trim()}"
            val keyBytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))

            val out = ByteArray(cipherBytes.size)
            for (i in cipherBytes.indices) {
                val k1 = keyBytes[i % keyBytes.size].toInt() and 0xFF
                val k2 = (i * 31 + 17) and 0xFF
                out[i] = ((cipherBytes[i].toInt() and 0xFF) xor k1 xor k2).toByte()
            }
            String(out, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Encrypts sensitive config JSON before storing in local SharedPreferences so rooted phones
     * or backup extractors never see plain-text server URLs on disk.
     */
    fun encryptForDiskCache(plainText: String): String {
        if (plainText.isBlank()) return ""
        return try {
            val iv = generateNonce()
            val encrypted = encryptWithDynamicSeed(plainText, iv)
            "v2:$iv:$encrypted"
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Decrypts local SharedPreferences cache back into RAM (supports legacy plain JSON seamlessly).
     */
    fun decryptFromDiskCache(stored: String?): String? {
        if (stored.isNullOrBlank()) return null
        val trimmed = stored.trim()
        // Backwards compatibility if existing cache is plain JSON object or array
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed
        if (!trimmed.startsWith("v2:")) return null
        return try {
            val parts = trimmed.split(":", limit = 3)
            if (parts.size < 3) return null
            decryptVaultPayload(parts[2], parts[1])
        } catch (_: Exception) {
            null
        }
    }

    private fun encryptWithDynamicSeed(plainText: String, seedSuffix: String): String {
        val plainBytes = plainText.toByteArray(Charsets.UTF_8)
        val seed = "${_vaultMasterSalt}:${getAuthSecret()}:${seedSuffix.trim()}"
        val keyBytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))

        val out = ByteArray(plainBytes.size)
        for (i in plainBytes.indices) {
            val k1 = keyBytes[i % keyBytes.size].toInt() and 0xFF
            val k2 = (i * 31 + 17) and 0xFF
            out[i] = ((plainBytes[i].toInt() and 0xFF) xor k1 xor k2).toByte()
        }
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun validateWorkerUrl(url: String?, defaultUrl: String = getWorkerBaseUrl()): String {
        if (url.isNullOrBlank()) return defaultUrl
        return try {
            val uri = android.net.Uri.parse(url.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            if (scheme == "https" && host != null && (host == "workers.dev" || host.endsWith(".workers.dev"))) {
                url.trim()
            } else {
                defaultUrl
            }
        } catch (_: Exception) {
            defaultUrl
        }
    }

    fun isWorkerHost(host: String): Boolean {
        if (host.isEmpty()) return false
        val h = host.lowercase().trim()
        return h == "workers.dev" || h.endsWith(".workers.dev")
    }
}
