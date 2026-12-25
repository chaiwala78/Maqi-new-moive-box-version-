package com.example.data.config

import android.content.Context
import android.util.Log
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches a single public static `config.json` (Cloudflare Pages / R2 / GitHub Raw CDN)
 * containing: `global`, `update`, `ads`, `content_overrides`, and `banned_devices`.
 *
 * Benefits for 30k+ DAU free-tier scaling:
 * - Serves all 5 public configs in 1 CDN request (unlimited free reads, 0 Firestore reads).
 * - Uses 6-hour local TTL + HTTP ETag (`304 Not Modified`) + encrypted disk cache.
 * - Falls back gracefully to existing Firestore one-shot reads whenever URL is unset or unreachable.
 */
object StaticConfigClient {
    private const val TAG = "StaticConfigClient"
    private const val PREFS_NAME = "maqi_static_config_prefs"
    private const val KEY_CONFIG_URL = "static_config_url"
    private const val KEY_CACHED_JSON = "cached_static_config_json"
    private const val KEY_ETAG = "static_config_etag"
    private const val KEY_LAST_FETCH_MS = "static_config_last_fetch_ms"

    const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours

    /**
     * Live Cloudflare Workers Static Assets endpoint (unlimited free reads, 0 Worker invocations,
     * 0 Firestore reads). Admin updates can publish a new config.json directly to `maqi-config`.
     */
    const val DEFAULT_STATIC_CONFIG_URL = "https://maqi-config.jojo219884.workers.dev/config.json"

    private val fetchMutex = Mutex()
    @Volatile
    private var memoryRoot: JSONObject? = null
    @Volatile
    private var memoryLoaded = false

    fun getConfiguredUrl(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_CONFIG_URL, null)?.trim().orEmpty()
        val candidate = saved.ifBlank { DEFAULT_STATIC_CONFIG_URL }
        return if (candidate.startsWith("https://")) candidate else ""
    }

    fun setConfiguredUrl(context: Context, url: String) {
        val clean = url.trim()
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (clean.isEmpty() || clean.startsWith("https://")) {
            prefs.edit()
                .putString(KEY_CONFIG_URL, clean)
                .remove(KEY_ETAG)
                .putLong(KEY_LAST_FETCH_MS, 0L)
                .apply()
        }
    }

    private fun ensureMemoryLoaded(context: Context): JSONObject? {
        if (memoryLoaded) return memoryRoot
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_JSON, null)
        memoryRoot = if (!raw.isNullOrBlank()) {
            runCatching {
                val decrypted = AppSecurityUtil.decryptFromDiskCache(raw) ?: raw
                JSONObject(decrypted)
            }.getOrNull()
        } else {
            null
        }
        memoryLoaded = true
        return memoryRoot
    }

    /**
     * Fetches and caches the unified static config JSON if stale (or when [force] is true).
     * Returns the parsed [JSONObject], or null if no static URL is configured and no cache exists.
     */
    suspend fun fetchIfStale(context: Context, force: Boolean = false): JSONObject? =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val urlStr = getConfiguredUrl(appCtx)
            if (urlStr.isBlank()) return@withContext ensureMemoryLoaded(appCtx)

            fetchMutex.withLock {
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val cached = ensureMemoryLoaded(appCtx)
                val now = System.currentTimeMillis()
                val lastFetch = prefs.getLong(KEY_LAST_FETCH_MS, 0L)

                if (!force && cached != null && (now - lastFetch) in 0 until CACHE_TTL_MS) {
                    return@withLock cached
                }

                var conn: HttpURLConnection? = null
                try {
                    val etag = prefs.getString(KEY_ETAG, null).orEmpty()
                    conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 6_000
                        readTimeout = 8_000
                        setRequestProperty("Accept", "application/json")
                        if (!force && etag.isNotBlank()) {
                            setRequestProperty("If-None-Match", etag)
                        }
                    }

                    val code = conn.responseCode
                    if (code == HttpURLConnection.HTTP_NOT_MODIFIED && cached != null) {
                        prefs.edit().putLong(KEY_LAST_FETCH_MS, now).apply()
                        return@withLock cached
                    }

                    if (code in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val parsed = JSONObject(body)
                        val newEtag = conn.getHeaderField("ETag")?.trim().orEmpty()
                        val encrypted = AppSecurityUtil.encryptForDiskCache(parsed.toString())
                            .ifBlank { parsed.toString() }

                        prefs.edit()
                            .putString(KEY_CACHED_JSON, encrypted)
                            .putLong(KEY_LAST_FETCH_MS, now)
                            .apply {
                                if (newEtag.isNotBlank()) putString(KEY_ETAG, newEtag)
                            }
                            .apply()

                        memoryRoot = parsed
                        memoryLoaded = true
                        return@withLock parsed
                    }
                    Log.w(TAG, "Static config HTTP $code from $urlStr")
                } catch (e: Exception) {
                    Log.w(TAG, "Static config fetch failed (falling back to cache/Firestore): ${e.message}")
                } finally {
                    conn?.disconnect()
                }
                cached
            }
        }

    fun getGlobalObject(root: JSONObject?): JSONObject? = root?.optJSONObject("global")

    fun getUpdateObject(root: JSONObject?): JSONObject? = root?.optJSONObject("update")

    fun getAdsMap(root: JSONObject?): Map<String, Any?>? {
        val obj = root?.optJSONObject("ads") ?: return null
        val out = HashMap<String, Any?>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            out[k] = if (v == JSONObject.NULL) null else v
        }
        return out
    }

    fun getContentOverridesArray(root: JSONObject?): JSONArray? = root?.optJSONArray("content_overrides")

    fun getBannedDevicesArray(root: JSONObject?): JSONArray? = root?.optJSONArray("banned_devices")
}
