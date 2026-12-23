package com.example.data.extractor

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * JavaScript interface bridge that receives captured streaming URLs.
 * Bridge callbacks arrive on a background thread: completes the CompletableDeferred.
 */
class StreamBridge(private val deferred: CompletableDeferred<String>) {
    @JavascriptInterface
    fun onStreamUrl(url: String) {
        if (!deferred.isCompleted) {
            deferred.complete(url)
        }
    }
}

/**
 * High-speed hybrid stream extractor for Core Omega, MegaPlay, FirePlayer, and Anime embed servers.
 */
class CoreOmegaExtractor(private val context: Context) : StreamExtractor {

    private data class CachedStreamEntry(
        val result: ExtractResult,
        val timestampMs: Long
    )

    companion object {
        val REFERER: String get() = "${AppSecurityUtil.getRavokBaseUrl().trimEnd('/')}/"
        private const val CACHE_TTL_MS = 15 * 60 * 1000L // 15 minutes

        // MegaPlay AES-256-CBC & CDN HMAC constants (XOR-obfuscated in AppSecurityUtil)
        private val MEGAPLAY_ENC_KEY: String get() = AppSecurityUtil.getMegaPlayKey()
        private val MEGAPLAY_ENC_IV: String get() = AppSecurityUtil.getMegaPlayIv()
        private val MEGAPLAY_CDN_SECRET: String get() = AppSecurityUtil.getMegaPlayCdnSecret()

        private val streamMemoryCache = ConcurrentHashMap<String, CachedStreamEntry>()

        private val fastHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(ResilientDns)
                .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        private val VIDEO_HASH_REGEX = Regex("""/(?:video|e|v|embed)/([a-fA-F0-9]{32})""")
        private val SUBTITLE_VAR_REGEX = Regex("""playerjsSubtitle\s*=\s*["']([^"']+)["']""")
        private val BRACKET_SUB_REGEX = Regex("""\[([^\]]+)\](https?://[^\s,"']+)""")
        private val MEGAPLAY_DATA_ID_REGEX = Regex("""id=["']megaplay-player["'][^>]*?data-id=["'](\d+)["']|data-id=["'](\d+)["'][^>]*?id=["']megaplay-player["']""")
        private val MEGAPLAY_PATH_KEY_REGEX = Regex("""/([a-f0-9]{32})/([a-f0-9]{32})/""", RegexOption.IGNORE_CASE)
        private val DIRECT_M3U8_IN_HTML_REGEX = Regex("""(https?://[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?)""", RegexOption.IGNORE_CASE)

        const val CAPTURE_JS = """(function() {
if (window.__m3u8HookInstalled) return;
window.__m3u8HookInstalled = true;
function report(url) {
    if (!url || typeof url !== 'string') return;
    if (url.indexOf('.m3u8') !== -1 || (url.indexOf('.mp4') !== -1 && url.indexOf('favicon') === -1)) {
        if (window.AndroidStreamBridge && window.AndroidStreamBridge.onStreamUrl) {
            window.AndroidStreamBridge.onStreamUrl(url);
        }
    }
}
var origOpen = XMLHttpRequest.prototype.open;
XMLHttpRequest.prototype.open = function(method, url) {
    if (typeof url === 'string') report(url);
    return origOpen.apply(this, arguments);
};
var origFetch = window.fetch;
window.fetch = function(input) {
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    report(url);
    return origFetch.apply(this, arguments);
};
try {
    var vidProto = HTMLMediaElement && HTMLMediaElement.prototype;
    if (vidProto) {
        var desc = Object.getOwnPropertyDescriptor(vidProto, 'src');
        if (desc && desc.set) {
            Object.defineProperty(vidProto, 'src', {
                set: function(v) { report(v); return desc.set.call(this, v); },
                get: desc.get
            });
        }
    }
} catch(e) {}
function checkMedia() {
    try {
        if (window.jwplayer) {
            var p = window.jwplayer();
            if (p && p.getPlaylistItem) {
                var item = p.getPlaylistItem();
                if (item && item.file) report(item.file);
            }
        }
    } catch(e) {}
    var els = document.querySelectorAll('video, source');
    for (var i = 0; i < els.length; i++) {
        var s = els[i].src || els[i].currentSrc;
        if (s) report(s);
    }
    var btn = document.querySelector('.play-button-outer, .play, .vjs-big-play-button, .jw-display-icon-display, button[aria-label="Play"], video');
    if (btn) try { btn.click(); } catch(e) {}
}
setInterval(checkMedia, 150);
checkMedia();
})();"""

        /**
         * Returns a cached [ExtractResult] if still fresh, or null.
         */
        fun getCached(pageUrl: String): ExtractResult? {
            val key = pageUrl.trim()
            val cached = streamMemoryCache[key] ?: return null
            if (System.currentTimeMillis() - cached.timestampMs <= CACHE_TTL_MS) {
                return cached.result
            }
            streamMemoryCache.remove(key)
            return null
        }

        private fun putCache(pageUrl: String, result: ExtractResult) {
            if (pageUrl.isNotBlank() && result.url.isNotBlank()) {
                streamMemoryCache[pageUrl.trim()] = CachedStreamEntry(
                    result = result,
                    timestampMs = System.currentTimeMillis()
                )
            }
        }
    }

    /**
     * Extracts direct .m3u8 media stream URL and associated HTTP headers.
     * Uses Stage 1 Direct OkHttp Fast-Path (~250ms) first, falling back to Stage 2 Turbo Headless WebView only if needed.
     */
    override suspend fun extract(pageUrl: String): ExtractResult? = withContext(Dispatchers.IO) {
        val cleanUrl = pageUrl.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return@withContext null

        // 0. Instant 0ms memory cache hit
        getCached(cleanUrl)?.let { return@withContext it }

        // 1. Direct .m3u8 or .mp4 URL already passed in
        if (cleanUrl.contains(".m3u8", ignoreCase = true) ||
            (cleanUrl.contains(".mp4", ignoreCase = true) && !cleanUrl.contains("/embed", ignoreCase = true))
        ) {
            val originOrigin = extractOrigin(cleanUrl) ?: REFERER
            val directHeaders = mapOf(
                "Referer" to originOrigin,
                "User-Agent" to WebViewExtractorEngine.DESKTOP_USER_AGENT
            )
            return@withContext buildExtractResult(
                streamUrl = cleanUrl,
                headers = directHeaders,
                sourceName = "Direct HD",
                subtitles = emptyList()
            ).also { putCache(cleanUrl, it) }
        }

        // 2. Stage 1A: Direct FirePlayer / Ravok AJAX Fast-Path (~200ms, No WebView!)
        if (cleanUrl.contains("ravok.", ignoreCase = true) || VIDEO_HASH_REGEX.containsMatchIn(cleanUrl)) {
            val fastRavok = withTimeoutOrNull(4200L) {
                extractFirePlayerDirectHttp(cleanUrl)
            }
            if (fastRavok != null && fastRavok.url.isNotBlank()) {
                putCache(cleanUrl, fastRavok)
                return@withContext fastRavok
            }
        }

        // 3. Stage 1B: Direct MegaPlay (`megaplay.buzz`) API + AES-256-CBC Fast-Path (~300ms, No WebView!)
        if (cleanUrl.contains("megaplay.", ignoreCase = true)) {
            val fastMega = withTimeoutOrNull(4500L) {
                extractMegaPlayDirectHttp(cleanUrl)
            }
            if (fastMega != null && fastMega.url.isNotBlank()) {
                putCache(cleanUrl, fastMega)
                return@withContext fastMega
            }
        }

        // 4. Stage 1C: Direct Generic HTML / Packed JS Fast-Path (~350ms, No WebView!)
        val fastHtml = withTimeoutOrNull(3000L) {
            extractGenericHtmlDirectHttp(cleanUrl)
        }
        if (fastHtml != null && fastHtml.url.isNotBlank()) {
            putCache(cleanUrl, fastHtml)
            return@withContext fastHtml
        }

        // 5. Stage 2: Turbo Headless WebView Fallback
        val deferred = CompletableDeferred<String>()
        val engine = WebViewExtractorEngine(context)
        engine.attachBridge(StreamBridge(deferred), "AndroidStreamBridge")

        val capturedUrl = engine.runExtraction(cleanUrl, CAPTURE_JS, timeoutMs = 5500L, deferred = deferred)
            ?: if (deferred.isCompleted) deferred.await() else null

        if (capturedUrl.isNullOrBlank()) {
            return@withContext null
        }

        val originReferer = extractOrigin(cleanUrl) ?: REFERER
        val cookie = try {
            CookieManager.getInstance().getCookie(originReferer).orEmpty()
        } catch (_: Exception) {
            ""
        }

        val headers = buildMap {
            put("Referer", originReferer)
            put("User-Agent", WebViewExtractorEngine.DESKTOP_USER_AGENT)
            if (cookie.isNotBlank()) {
                put("Cookie", cookie)
            }
        }

        buildExtractResult(
            streamUrl = capturedUrl,
            headers = headers,
            sourceName = inferServerName(cleanUrl),
            subtitles = engine.getCapturedSubtitles()
        ).also { putCache(cleanUrl, it) }
    }

    /**
     * Direct HTTP extractor for FirePlayer / Ravok (`https://ravok.buzz/video/<hash>`).
     * Simultaneously fires the POST `do=getVideo` API and scrapes English subtitles from the HTML page.
     */
    private suspend fun extractFirePlayerDirectHttp(pageUrl: String): ExtractResult? = coroutineScope {
        try {
            val hashMatch = VIDEO_HASH_REGEX.find(pageUrl)
                ?: Regex("""([a-fA-F0-9]{32})""").find(pageUrl)
                ?: return@coroutineScope null
            val videoHash = hashMatch.groupValues[1]
            val baseOrigin = extractOrigin(pageUrl)?.trimEnd('/') ?: AppSecurityUtil.getRavokBaseUrl().trimEnd('/')
            val refererHeader = "$baseOrigin/"

            // Run POST getVideo and lightweight HTML subtitle scrape concurrently!
            val postJob = async(Dispatchers.IO) {
                val postUrl = "$baseOrigin/player/index.php?data=$videoHash&do=getVideo"
                val formBody = FormBody.Builder()
                    .add("hash", videoHash)
                    .add("r", refererHeader)
                    .build()
                val req = Request.Builder()
                    .url(postUrl)
                    .post(formBody)
                    .header("User-Agent", WebViewExtractorEngine.DESKTOP_USER_AGENT)
                    .header("Referer", pageUrl)
                    .header("Origin", baseOrigin)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()

                fastHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bodyStr = resp.body?.string()?.trim().orEmpty()
                    if (!bodyStr.startsWith("{")) return@use null
                    val json = JSONObject(bodyStr)
                    val secured = json.optString("securedLink", "").replace("\\/", "/").trim()
                    val source = json.optString("videoSource", "").replace("\\/", "/").trim()
                    secured.takeIf { it.startsWith("http") } ?: source.takeIf { it.startsWith("http") }
                }
            }

            val subtitlesJob = async(Dispatchers.IO) {
                withTimeoutOrNull(1800L) {
                    val req = Request.Builder()
                        .url(pageUrl)
                        .get()
                        .header("User-Agent", WebViewExtractorEngine.DESKTOP_USER_AGENT)
                        .header("Referer", refererHeader)
                        .build()
                    fastHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList()
                        val html = resp.body?.string().orEmpty()
                        parseFirePlayerSubtitles(html)
                    }
                }.orEmpty()
            }

            val m3u8Url = postJob.await() ?: return@coroutineScope null
            val subtitles = subtitlesJob.await()

            val headers = mapOf(
                "Referer" to refererHeader,
                "Origin" to baseOrigin,
                "User-Agent" to WebViewExtractorEngine.DESKTOP_USER_AGENT
            )

            buildExtractResult(
                streamUrl = m3u8Url,
                headers = headers,
                sourceName = "Core Direct",
                subtitles = subtitles
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseFirePlayerSubtitles(html: String): List<ExtractedSubtitleTrack> {
        val rawSub = SUBTITLE_VAR_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim() ?: return emptyList()
        val tracks = mutableListOf<ExtractedSubtitleTrack>()
        BRACKET_SUB_REGEX.findAll(rawSub).forEach { match ->
            val label = match.groupValues[1].trim().ifBlank { "English" }
            val subUrl = match.groupValues[2].trim()
            if (subUrl.startsWith("http")) {
                tracks.add(ExtractedSubtitleTrack(lang = label, url = subUrl))
            }
        }
        return tracks.distinctBy { it.url }
    }

    /**
     * Direct HTTP extractor for MegaPlay (`https://megaplay.buzz/stream/s-2/<id>/<sub|dub>`).
     * Extracts `data-id`, calls `/stream/getSources`, decrypts AES-256-CBC `enc` payload,
     * and signs the CDN token in ~300ms without opening a WebView.
     */
    private fun extractMegaPlayDirectHttp(pageUrl: String): ExtractResult? {
        return try {
            val baseOrigin = extractOrigin(pageUrl)?.trimEnd('/') ?: AppSecurityUtil.getMegaPlayBaseUrl().trimEnd('/')
            val refererHeader = "$baseOrigin/"
            val isDub = pageUrl.lowercase().endsWith("/dub") || pageUrl.lowercase().contains("/dub?")

            // Step 1: Fetch embed HTML to extract `data-id`
            val htmlReq = Request.Builder()
                .url(pageUrl)
                .get()
                .header("User-Agent", WebViewExtractorEngine.DESKTOP_USER_AGENT)
                .header("Referer", refererHeader)
                .build()

            val dataId = fastHttpClient.newCall(htmlReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val html = resp.body?.string().orEmpty()
                val m = MEGAPLAY_DATA_ID_REGEX.find(html)
                m?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                    ?: m?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() }
                    ?: Regex("""data-id=["'](\d+)["']""").find(html)?.groupValues?.getOrNull(1)
            } ?: return null

            // Step 2: Query `/stream/getSources?id=<dataId>`
            val sourcesUrl = "$baseOrigin/stream/getSources?id=$dataId"
            val sourcesReq = Request.Builder()
                .url(sourcesUrl)
                .get()
                .header("User-Agent", WebViewExtractorEngine.DESKTOP_USER_AGENT)
                .header("Referer", pageUrl)
                .header("X-Requested-With", "XMLHttpRequest")
                .build()

            fastHttpClient.newCall(sourcesReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bodyStr = resp.body?.string()?.trim().orEmpty()
                if (!bodyStr.startsWith("{")) return null
                val json = JSONObject(bodyStr)

                // Parse subtitle tracks
                val subtitles = mutableListOf<ExtractedSubtitleTrack>()
                val tracksArr = json.optJSONArray("tracks")
                if (tracksArr != null) {
                    for (i in 0 until tracksArr.length()) {
                        val tObj = tracksArr.optJSONObject(i) ?: continue
                        val kind = tObj.optString("kind", "captions")
                        if (kind.equals("thumbnails", ignoreCase = true)) continue
                        val file = tObj.optString("file", "").replace("\\/", "/").trim()
                        val label = tObj.optString("label", "English").trim().ifBlank { "English" }
                        if (file.startsWith("http")) {
                            subtitles.add(ExtractedSubtitleTrack(lang = label, url = file))
                        }
                    }
                }

                // Resolve stream URL (either direct `sources` or AES-256-CBC encrypted `enc`)
                var rawM3u8Url = ""
                val encPayload = json.optString("enc", "").trim()
                if (encPayload.isNotBlank()) {
                    rawM3u8Url = decryptMegaPlayEnc(encPayload).orEmpty()
                }
                if (rawM3u8Url.isBlank()) {
                    val sourcesObj = json.optJSONObject("sources")
                    if (sourcesObj != null) {
                        rawM3u8Url = sourcesObj.optString("file", "").replace("\\/", "/").trim()
                    } else {
                        val sourcesArr = json.optJSONArray("sources")
                        if (sourcesArr != null && sourcesArr.length() > 0) {
                            rawM3u8Url = sourcesArr.optJSONObject(0)?.optString("file", "")
                                ?.replace("\\/", "/")?.trim().orEmpty()
                        }
                    }
                }

                if (!rawM3u8Url.startsWith("http")) return null

                // Step 3: Attach audio type (`t=dub` or `t=sub`) and HMAC-SHA256 CDN token
                val audioType = if (isDub) "dub" else "sub"
                val finalM3u8Url = attachMegaPlayCdnToken(rawM3u8Url, audioType)

                val headers = mapOf(
                    "Referer" to refererHeader,
                    "Origin" to baseOrigin,
                    "User-Agent" to WebViewExtractorEngine.DESKTOP_USER_AGENT
                )

                buildExtractResult(
                    streamUrl = finalM3u8Url,
                    headers = headers,
                    sourceName = if (isDub) "MegaPlay (Dub)" else "MegaPlay (Sub)",
                    audioLabel = if (isDub) "English/Hindi Dub" else "Japanese (Sub)",
                    subtitles = subtitles
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decryptMegaPlayEnc(encBase64Url: String): String? {
        return try {
            var b64 = encBase64Url.replace('-', '+').replace('_', '/')
            val rem = b64.length % 4
            if (rem != 0) {
                b64 += "====".substring(rem)
            }
            val cipherBytes = Base64.decode(b64, Base64.DEFAULT)

            val keyBytes = ByteArray(32)
            val rawKey = MEGAPLAY_ENC_KEY.toByteArray(Charsets.UTF_8)
            System.arraycopy(rawKey, 0, keyBytes, 0, minOf(32, rawKey.size))

            val ivBytes = ByteArray(16)
            val rawIv = MEGAPLAY_ENC_IV.toByteArray(Charsets.UTF_8)
            System.arraycopy(rawIv, 0, ivBytes, 0, minOf(16, rawIv.size))

            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
            val decryptedText = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            JSONObject(decryptedText).optString("file", "").replace("\\/", "/").trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun attachMegaPlayCdnToken(fileUrl: String, audioType: String): String {
        var updatedUrl = fileUrl
        if (updatedUrl.contains("/master.m3u8", ignoreCase = true) && !updatedUrl.contains("t=")) {
            val sep = if (updatedUrl.contains("?")) "&" else "?"
            updatedUrl = "${updatedUrl}${sep}t=$audioType"
        }
        if (updatedUrl.contains("token=")) return updatedUrl

        val match = MEGAPLAY_PATH_KEY_REGEX.find(updatedUrl) ?: return updatedUrl
        val pathKey = "${match.groupValues[1].lowercase()}/${match.groupValues[2].lowercase()}"
        val exp = (System.currentTimeMillis() / 1000L) + 90L
        val message = "$exp|$pathKey"
        val msgBytes = message.toByteArray(Charsets.UTF_8)

        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(MEGAPLAY_CDN_SECRET.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val sigBytes = mac.doFinal(msgBytes)
            val token = "${base64UrlEncodeNoPad(msgBytes)}.${base64UrlEncodeNoPad(sigBytes)}"
            val sep = if (updatedUrl.contains("?")) "&" else "?"
            "${updatedUrl}${sep}token=$token"
        } catch (_: Exception) {
            updatedUrl
        }
    }

    private fun base64UrlEncodeNoPad(bytes: ByteArray): String {
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
            .replace('+', '-')
            .replace('/', '_')
            .trimEnd('=')
    }

    /**
     * Generic fast HTML scraper for embed pages that expose `.m3u8` in inline scripts or `p,a,c,k,e,d` JS.
     */
    private fun extractGenericHtmlDirectHttp(pageUrl: String): ExtractResult? {
        return try {
            val originReferer = extractOrigin(pageUrl) ?: REFERER
            val req = Request.Builder()
                .url(pageUrl)
                .get()
                .header("User-Agent", WebViewExtractorEngine.DESKTOP_USER_AGENT)
                .header("Referer", originReferer)
                .build()

            fastHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) return null

                val directMatch = DIRECT_M3U8_IN_HTML_REGEX.find(html)?.groupValues?.getOrNull(1)
                    ?.replace("\\/", "/")
                if (!directMatch.isNullOrBlank() && directMatch.startsWith("http")) {
                    val headers = mapOf(
                        "Referer" to originReferer,
                        "User-Agent" to WebViewExtractorEngine.DESKTOP_USER_AGENT
                    )
                    return buildExtractResult(
                        streamUrl = directMatch,
                        headers = headers,
                        sourceName = inferServerName(pageUrl),
                        subtitles = parseFirePlayerSubtitles(html)
                    )
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildExtractResult(
        streamUrl: String,
        headers: Map<String, String>,
        sourceName: String,
        audioLabel: String = "Multi-Audio / Hindi",
        subtitles: List<ExtractedSubtitleTrack>
    ): ExtractResult {
        val isMp4 = streamUrl.contains(".mp4", ignoreCase = true)
        val link = ExtractedStreamLink(
            id = "anime_direct_${streamUrl.hashCode()}",
            name = sourceName,
            quality = "Auto (1080p/720p)",
            url = streamUrl,
            type = if (isMp4) "mp4" else "hls",
            audio = audioLabel,
            headers = headers,
            subtitles = subtitles
        )
        return ExtractResult(
            url = streamUrl,
            headers = headers,
            streamLinks = listOf(link),
            subtitleTracks = subtitles,
            sourceName = sourceName
        )
    }

    private fun extractOrigin(url: String): String? {
        return try {
            val uri = Uri.parse(url)
            val scheme = uri.scheme ?: return null
            val host = uri.host ?: return null
            "$scheme://$host/"
        } catch (_: Exception) {
            null
        }
    }

    private fun inferServerName(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("ravok") -> "Core Direct"
            lower.contains("megaplay") -> "MegaPlay Direct"
            lower.contains("cybervynx") -> "CyberVynx"
            lower.contains("vidstreaming") -> "VidStreaming"
            else -> "Direct Stream"
        }
    }
}
