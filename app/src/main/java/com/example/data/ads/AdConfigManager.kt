package com.example.data.ads

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URI

enum class AdBannerPlacement {
    HOME,
    SEARCH,
    DETAILS
}

/**
 * Remote-controlled monetization configuration synced from Firestore `app_config/ads`.
 * Pre-seeded with live MaQi Adsterra + Monetag defaults so ads work immediately on first install
 * while staying 100% controllable (ON/OFF, network mix, timer, banners, URLs) from Admin Panel.
 */
data class AdConfig(
    val adsEnabled: Boolean = true,
    val adNetworkMode: String = "rotate", // "rotate" | "adsterra" | "monetag" | "off"
    val adsterraDirectUrl: String = DEFAULT_ADSTERRA_DIRECT_URL,
    val monetagDirectUrl: String = DEFAULT_MONETAG_DIRECT_URL,
    val gateEnabled: Boolean = true,
    val unlockHours: Int = 6,
    val countdownSeconds: Int = 10,
    val graceNewUserMinutes: Int = 15,
    val gateTitle: String = "Unlock Free HD Streaming",
    val gateMessage: String = "Open a quick sponsor link to enjoy {hours} hours of uninterrupted HD streaming. Offline downloads are always free.",
    val bannerEnabled: Boolean = true,
    val bannerOnHome: Boolean = true,
    val bannerOnSearch: Boolean = true,
    val bannerOnDetails: Boolean = true,
    val adsterraBannerHtml: String = DEFAULT_ADSTERRA_BANNER_HTML,
    val customSponsorBannerImageUrl: String = "",
    val customSponsorBannerClickUrl: String = "",
    val minVersionForAds: Int = 6
) {
    companion object {
        const val DEFAULT_ADSTERRA_DIRECT_URL =
            "https://asiafilm.org/4/db28becb8015cdb99fbd4325cad39826"
        const val DEFAULT_MONETAG_DIRECT_URL =
            "https://uplcm.com/4/12535863"
        const val DEFAULT_ADSTERRA_BANNER_HTML = """<script>
  atOptions = {
    'key' : '267d8f8ac6753bea8ef1849d481cc803',
    'format' : 'iframe',
    'height' : 50,
    'width' : 320,
    'params' : {}
  };
</script>
<script data-cfasync="false" src="https://bancadeltempoidea.org/22/267d8f8ac6753bea8ef1849d481cc803"></script>"""
    }
}

object AdConfigManager {
    private const val TAG = "AdConfigManager"
    private const val PREFS_NAME = "maqi_ads_prefs_v1"
    private const val FIRESTORE_COLLECTION = "app_config"
    private const val FIRESTORE_DOC = "ads"
    private const val SYNC_CACHE_MS = 6L * 60L * 60L * 1000L // 6 hours

    private const val KEY_FIRST_SEEN_MS = "first_seen_ms"
    private const val KEY_UNLOCK_UNTIL_MS = "unlock_until_ms"
    private const val KEY_ROTATION_COUNTER = "rotation_counter"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"

    private const val KEY_ADS_ENABLED = "cfg_ads_enabled"
    private const val KEY_NETWORK_MODE = "cfg_network_mode"
    private const val KEY_ADSTERRA_DIRECT = "cfg_adsterra_direct_url"
    private const val KEY_MONETAG_DIRECT = "cfg_monetag_direct_url"
    private const val KEY_GATE_ENABLED = "cfg_gate_enabled"
    private const val KEY_UNLOCK_HOURS = "cfg_unlock_hours"
    private const val KEY_COUNTDOWN_SECONDS = "cfg_countdown_seconds"
    private const val KEY_GRACE_MINUTES = "cfg_grace_new_user_minutes"
    private const val KEY_GATE_TITLE = "cfg_gate_title"
    private const val KEY_GATE_MESSAGE = "cfg_gate_message"
    private const val KEY_BANNER_ENABLED = "cfg_banner_enabled"
    private const val KEY_BANNER_HOME = "cfg_banner_home"
    private const val KEY_BANNER_SEARCH = "cfg_banner_search"
    private const val KEY_BANNER_DETAILS = "cfg_banner_details"
    private const val KEY_BANNER_HTML = "cfg_banner_html"
    private const val KEY_SPONSOR_IMAGE = "cfg_sponsor_image_url"
    private const val KEY_SPONSOR_CLICK = "cfg_sponsor_click_url"
    private const val KEY_MIN_VERSION = "cfg_min_version_for_ads"

    private val _configState = MutableStateFlow(AdConfig())
    val configState: StateFlow<AdConfig> = _configState.asStateFlow()

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var initialized = false

    internal fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context, forceSync: Boolean = false) {
        val appContext = context.applicationContext
        val p = prefs(appContext)
        val now = System.currentTimeMillis()

        if (!p.contains(KEY_FIRST_SEEN_MS)) {
            p.edit().putLong(KEY_FIRST_SEEN_MS, now).apply()
        }

        if (!initialized) {
            _configState.value = loadCachedConfig(p)
            initialized = true
        }

        val lastSync = p.getLong(KEY_LAST_SYNC_MS, 0L)
        if (!forceSync && now - lastSync < SYNC_CACHE_MS) {
            return
        }

        syncScope.launch {
            val staticRoot = com.example.data.config.StaticConfigClient.fetchIfStale(appContext, forceSync)
            val staticAds = com.example.data.config.StaticConfigClient.getAdsMap(staticRoot)
            if (staticAds != null) {
                val updated = parseFromMap(staticAds, _configState.value)
                _configState.value = updated
                persistConfig(p, updated, System.currentTimeMillis())
                return@launch
            }

            runCatching {
                FirebaseFirestore.getInstance()
                    .collection(FIRESTORE_COLLECTION)
                    .document(FIRESTORE_DOC)
                    .get()
                    .addOnSuccessListener { doc ->
                        if (doc != null && doc.exists()) {
                            val updated = parseFromMap(doc.data.orEmpty(), _configState.value)
                            _configState.value = updated
                            persistConfig(p, updated, System.currentTimeMillis())
                        } else {
                            p.edit().putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis()).apply()
                        }
                    }
                    .addOnFailureListener { err ->
                        Log.w(TAG, "Ads remote config sync skipped: ${err.message}")
                    }
            }.onFailure { err ->
                Log.w(TAG, "Firestore unavailable for ads config: ${err.message}")
            }
        }
    }

    internal fun setConfigForTest(config: AdConfig) {
        _configState.value = config
    }

    internal fun parseFromMap(data: Map<String, Any?>, fallback: AdConfig = AdConfig()): AdConfig {
        fun boolVal(key: String, def: Boolean): Boolean = when (val v = data[key]) {
            is Boolean -> v
            is String -> v.equals("true", ignoreCase = true)
            else -> def
        }

        fun intVal(key: String, def: Int, min: Int, max: Int): Int {
            val raw = when (val v = data[key]) {
                is Number -> v.toInt()
                is String -> v.toIntOrNull()
                else -> null
            } ?: def
            return raw.coerceIn(min, max)
        }

        fun strVal(key: String, def: String): String {
            val s = data[key] as? String ?: return def
            return s.trim()
        }

        val modeRaw = strVal("ad_network_mode", fallback.adNetworkMode).lowercase()
        val mode = if (modeRaw in setOf("rotate", "adsterra", "monetag", "off")) modeRaw else "rotate"

        return AdConfig(
            adsEnabled = boolVal("ads_enabled", fallback.adsEnabled),
            adNetworkMode = mode,
            adsterraDirectUrl = strVal("adsterra_direct_url", fallback.adsterraDirectUrl),
            monetagDirectUrl = strVal("monetag_direct_url", fallback.monetagDirectUrl),
            gateEnabled = boolVal("gate_enabled", fallback.gateEnabled),
            unlockHours = intVal("unlock_hours", fallback.unlockHours, 0, 72),
            countdownSeconds = intVal("countdown_seconds", fallback.countdownSeconds, 3, 30),
            graceNewUserMinutes = intVal("grace_new_user_minutes", fallback.graceNewUserMinutes, 0, 1440),
            gateTitle = strVal("gate_title", fallback.gateTitle).ifBlank { fallback.gateTitle },
            gateMessage = strVal("gate_message", fallback.gateMessage).ifBlank { fallback.gateMessage },
            bannerEnabled = boolVal("banner_enabled", fallback.bannerEnabled),
            bannerOnHome = boolVal("banner_on_home", fallback.bannerOnHome),
            bannerOnSearch = boolVal("banner_on_search", fallback.bannerOnSearch),
            bannerOnDetails = boolVal("banner_on_details", fallback.bannerOnDetails),
            adsterraBannerHtml = strVal("adsterra_banner_html", fallback.adsterraBannerHtml),
            customSponsorBannerImageUrl = strVal("custom_sponsor_banner_image_url", fallback.customSponsorBannerImageUrl),
            customSponsorBannerClickUrl = strVal("custom_sponsor_banner_click_url", fallback.customSponsorBannerClickUrl),
            minVersionForAds = intVal("min_version_for_ads", fallback.minVersionForAds, 1, 9999)
        )
    }

    private fun loadCachedConfig(p: SharedPreferences): AdConfig {
        val d = AdConfig()
        val mode = p.getString(KEY_NETWORK_MODE, d.adNetworkMode)?.lowercase().orEmpty()
        return AdConfig(
            adsEnabled = p.getBoolean(KEY_ADS_ENABLED, d.adsEnabled),
            adNetworkMode = if (mode in setOf("rotate", "adsterra", "monetag", "off")) mode else d.adNetworkMode,
            adsterraDirectUrl = p.getString(KEY_ADSTERRA_DIRECT, d.adsterraDirectUrl) ?: d.adsterraDirectUrl,
            monetagDirectUrl = p.getString(KEY_MONETAG_DIRECT, d.monetagDirectUrl) ?: d.monetagDirectUrl,
            gateEnabled = p.getBoolean(KEY_GATE_ENABLED, d.gateEnabled),
            unlockHours = p.getInt(KEY_UNLOCK_HOURS, d.unlockHours).coerceIn(0, 72),
            countdownSeconds = p.getInt(KEY_COUNTDOWN_SECONDS, d.countdownSeconds).coerceIn(3, 30),
            graceNewUserMinutes = p.getInt(KEY_GRACE_MINUTES, d.graceNewUserMinutes).coerceIn(0, 1440),
            gateTitle = p.getString(KEY_GATE_TITLE, d.gateTitle).takeUnless { it.isNullOrBlank() } ?: d.gateTitle,
            gateMessage = p.getString(KEY_GATE_MESSAGE, d.gateMessage).takeUnless { it.isNullOrBlank() } ?: d.gateMessage,
            bannerEnabled = p.getBoolean(KEY_BANNER_ENABLED, d.bannerEnabled),
            bannerOnHome = p.getBoolean(KEY_BANNER_HOME, d.bannerOnHome),
            bannerOnSearch = p.getBoolean(KEY_BANNER_SEARCH, d.bannerOnSearch),
            bannerOnDetails = p.getBoolean(KEY_BANNER_DETAILS, d.bannerOnDetails),
            adsterraBannerHtml = p.getString(KEY_BANNER_HTML, d.adsterraBannerHtml) ?: d.adsterraBannerHtml,
            customSponsorBannerImageUrl = p.getString(KEY_SPONSOR_IMAGE, d.customSponsorBannerImageUrl).orEmpty(),
            customSponsorBannerClickUrl = p.getString(KEY_SPONSOR_CLICK, d.customSponsorBannerClickUrl).orEmpty(),
            minVersionForAds = p.getInt(KEY_MIN_VERSION, d.minVersionForAds).coerceIn(1, 9999)
        )
    }

    private fun persistConfig(p: SharedPreferences, cfg: AdConfig, syncTimeMs: Long) {
        p.edit()
            .putBoolean(KEY_ADS_ENABLED, cfg.adsEnabled)
            .putString(KEY_NETWORK_MODE, cfg.adNetworkMode)
            .putString(KEY_ADSTERRA_DIRECT, cfg.adsterraDirectUrl)
            .putString(KEY_MONETAG_DIRECT, cfg.monetagDirectUrl)
            .putBoolean(KEY_GATE_ENABLED, cfg.gateEnabled)
            .putInt(KEY_UNLOCK_HOURS, cfg.unlockHours)
            .putInt(KEY_COUNTDOWN_SECONDS, cfg.countdownSeconds)
            .putInt(KEY_GRACE_MINUTES, cfg.graceNewUserMinutes)
            .putString(KEY_GATE_TITLE, cfg.gateTitle)
            .putString(KEY_GATE_MESSAGE, cfg.gateMessage)
            .putBoolean(KEY_BANNER_ENABLED, cfg.bannerEnabled)
            .putBoolean(KEY_BANNER_HOME, cfg.bannerOnHome)
            .putBoolean(KEY_BANNER_SEARCH, cfg.bannerOnSearch)
            .putBoolean(KEY_BANNER_DETAILS, cfg.bannerOnDetails)
            .putString(KEY_BANNER_HTML, cfg.adsterraBannerHtml)
            .putString(KEY_SPONSOR_IMAGE, cfg.customSponsorBannerImageUrl)
            .putString(KEY_SPONSOR_CLICK, cfg.customSponsorBannerClickUrl)
            .putInt(KEY_MIN_VERSION, cfg.minVersionForAds)
            .putLong(KEY_LAST_SYNC_MS, syncTimeMs)
            .apply()
    }

    fun isValidHttpsUrl(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return runCatching {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun shouldGatePlay(
        context: Context,
        isOfflineLocal: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        appVersionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean {
        if (isOfflineLocal) return false
        val cfg = _configState.value
        if (!cfg.adsEnabled || !cfg.gateEnabled) return false
        if (cfg.adNetworkMode == "off") return false
        if (appVersionCode < cfg.minVersionForAds) return false

        val hasAnyDirectLink = isValidHttpsUrl(cfg.adsterraDirectUrl) || isValidHttpsUrl(cfg.monetagDirectUrl)
        if (!hasAnyDirectLink) return false

        val p = prefs(context)
        val firstSeen = p.getLong(KEY_FIRST_SEEN_MS, 0L).let {
            if (it <= 0L) {
                p.edit().putLong(KEY_FIRST_SEEN_MS, nowMs).apply()
                nowMs
            } else it
        }
        val graceMs = cfg.graceNewUserMinutes * 60L * 1000L
        if (graceMs > 0L && nowMs - firstSeen < graceMs) {
            return false
        }

        val unlockUntil = p.getLong(KEY_UNLOCK_UNTIL_MS, 0L)
        return nowMs >= unlockUntil
    }

    fun grantUnlockPass(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val hours = _configState.value.unlockHours.coerceAtLeast(1)
        val unlockUntil = nowMs + hours * 60L * 60L * 1000L
        prefs(context).edit().putLong(KEY_UNLOCK_UNTIL_MS, unlockUntil).apply()
    }

    fun getRemainingUnlockMinutes(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val remaining = prefs(context).getLong(KEY_UNLOCK_UNTIL_MS, 0L) - nowMs
        return if (remaining > 0L) remaining / (60L * 1000L) else 0L
    }

    /**
     * Picks the direct link URL according to `ad_network_mode`:
     * - "rotate": alternates 50/50 between Adsterra and Monetag
     * - "adsterra": prefers Adsterra, falls back to Monetag if empty/excluded
     * - "monetag": prefers Monetag, falls back to Adsterra if empty/excluded
     * Automatically skips `excludeUrl` when falling back after a load error.
     */
    fun pickDirectLinkUrl(context: Context, excludeUrl: String? = null): String? {
        val cfg = _configState.value
        if (!cfg.adsEnabled || cfg.adNetworkMode == "off") return null

        val adsterra = cfg.adsterraDirectUrl.trim().takeIf { isValidHttpsUrl(it) }
        val monetag = cfg.monetagDirectUrl.trim().takeIf { isValidHttpsUrl(it) }

        val candidates: List<String> = when (cfg.adNetworkMode) {
            "adsterra" -> listOfNotNull(adsterra, monetag)
            "monetag" -> listOfNotNull(monetag, adsterra)
            else -> {
                if (adsterra != null && monetag != null) {
                    val p = prefs(context)
                    val count = p.getInt(KEY_ROTATION_COUNTER, 0)
                    p.edit().putInt(KEY_ROTATION_COUNTER, count + 1).apply()
                    if (count % 2 == 0) listOf(adsterra, monetag) else listOf(monetag, adsterra)
                } else {
                    listOfNotNull(adsterra, monetag)
                }
            }
        }

        val excluded = excludeUrl?.trim()
        return candidates.firstOrNull { !it.equals(excluded, ignoreCase = true) }
    }

    fun isBannerVisible(
        placement: AdBannerPlacement,
        appVersionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean {
        val cfg = _configState.value
        if (!cfg.adsEnabled || !cfg.bannerEnabled) return false
        if (cfg.adNetworkMode == "off") return false
        if (appVersionCode < cfg.minVersionForAds) return false

        val placementOn = when (placement) {
            AdBannerPlacement.HOME -> cfg.bannerOnHome
            AdBannerPlacement.SEARCH -> cfg.bannerOnSearch
            AdBannerPlacement.DETAILS -> cfg.bannerOnDetails
        }
        if (!placementOn) return false

        val hasSponsor = isValidHttpsUrl(cfg.customSponsorBannerImageUrl)
        val hasHtml = cfg.adsterraBannerHtml.isNotBlank()
        return hasSponsor || hasHtml
    }
}
