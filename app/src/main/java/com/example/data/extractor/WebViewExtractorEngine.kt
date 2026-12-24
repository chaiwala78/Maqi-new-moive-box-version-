package com.example.data.extractor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.ui.player.MaQiWebViewShield
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Captured media stream metadata from the headless WebView extractor.
 */
data class CapturedWebStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<ExtractedSubtitleTrack> = emptyList()
)

/**
 * Turbo Headless WebView execution engine for dynamic stream extraction.
 * - Uses WebSettings.LOAD_DEFAULT to reuse cached player JS across episodes.
 * - Blocks images, fonts, CSS, and analytics/ads in shouldInterceptRequest for 4x faster execution.
 * - Injects network & media player hooks immediately on page start.
 */
class WebViewExtractorEngine(private val context: Context) {

    companion object {
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val DEFAULT_BRIDGE_NAME = "AndroidStreamBridge"
        private const val DEFAULT_TIMEOUT_MS = 5500L

        private val STREAM_URL_REGEX = Regex(
            """\.(m3u8|mpd|mp4)(\?|$)|/hls/|/manifest\.m3u8|/master\.m3u8|/index\.m3u8|getVideo""",
            RegexOption.IGNORE_CASE
        )

        private val BLOCKED_ASSET_EXTENSIONS = listOf(
            ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico",
            ".woff", ".woff2", ".ttf", ".eot", ".otf", ".css"
        )

        private val BLOCKED_AD_DOMAINS = listOf(
            "doubleclick", "googlesyndication", "google-analytics", "analytics",
            "cloudflareinsights", "statlytic", "exoclick", "popads", "popcash",
            "adsterra", "monetag", "propellerads", "juicyads", "hilltopads",
            "acscdn", "histats", "yandex", "facebook.net", "clarity.ms"
        )
    }

    private var externalBridge: Any? = null
    private var externalBridgeName: String = DEFAULT_BRIDGE_NAME
    private val capturedRequestHeaders = ConcurrentHashMap<String, Map<String, String>>()
    private val capturedSubtitles = ConcurrentHashMap<String, ExtractedSubtitleTrack>()

    /**
     * Attaches a custom JavaScript bridge interface to the engine prior to extraction.
     */
    fun attachBridge(bridge: Any, name: String = DEFAULT_BRIDGE_NAME) {
        this.externalBridge = bridge
        this.externalBridgeName = name
    }

    fun getCapturedHeadersFor(url: String, pageUrl: String): Map<String, String> {
        val recorded = capturedRequestHeaders[url].orEmpty()
        val cookie = try {
            CookieManager.getInstance().getCookie(url)
                ?: CookieManager.getInstance().getCookie(pageUrl)
                ?: ""
        } catch (_: Exception) {
            ""
        }
        val referer = recorded["Referer"] ?: recorded["referer"] ?: pageUrl
        return buildMap {
            putAll(recorded)
            put("Referer", referer)
            put("User-Agent", DESKTOP_USER_AGENT)
            if (cookie.isNotBlank()) {
                put("Cookie", cookie)
            }
        }
    }

    fun getCapturedSubtitles(): List<ExtractedSubtitleTrack> = capturedSubtitles.values.toList()

    /**
     * Runs JavaScript extraction against the target page URL on the Main thread.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun runExtraction(
        pageUrl: String,
        jsCode: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        deferred: CompletableDeferred<String>? = null
    ): String? = withContext(Dispatchers.Main) {
        var webView: WebView? = null
        val resultDeferred = deferred ?: CompletableDeferred<String>()

        try {
            val wv = WebView(context.applicationContext).apply {
                layoutParams = ViewGroup.LayoutParams(1, 1)
                visibility = android.view.View.INVISIBLE
            }
            webView = wv

            try {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(wv, true)
            } catch (_: Exception) {}

            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                blockNetworkImage = true
                loadsImagesAutomatically = false
                userAgentString = DESKTOP_USER_AGENT
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
            }

            val trimmedPageUrl = pageUrl.trim()
            val isSafeHttpPage = trimmedPageUrl.startsWith("https://", ignoreCase = true) ||
                trimmedPageUrl.startsWith("http://", ignoreCase = true)
            if (!isSafeHttpPage) {
                return@withContext null
            }

            val bridge = externalBridge ?: StreamBridge(resultDeferred)
            wv.addJavascriptInterface(bridge, externalBridgeName)

            wv.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    view?.evaluateJavascript(MaQiWebViewShield.DEVTOOL_NEUTRALIZER_SCRIPT, null)
                    view?.evaluateJavascript(jsCode, null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(MaQiWebViewShield.DEVTOOL_NEUTRALIZER_SCRIPT, null)
                    view?.evaluateJavascript(jsCode, null)
                }

                override fun onLoadResource(view: WebView?, url: String?) {
                    super.onLoadResource(view, url)
                    if (url != null) {
                        inspectCandidateUrl(url, emptyMap(), resultDeferred)
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val reqUrl = request?.url?.toString() ?: return true
                    val scheme = request.url?.scheme?.lowercase().orEmpty()
                    if (scheme != "http" && scheme != "https") return true
                    if (MaQiWebViewShield.handleAntiDevtoolRedirectIfNeeded(view, reqUrl)) {
                        return true
                    }
                    return false
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    if (reqUrl != null) {
                        val lower = reqUrl.lowercase()
                        val pathBeforeQuery = lower.substringBefore('?')

                        // 1. Capture subtitles or stream URLs immediately before any blocking check
                        inspectCandidateUrl(reqUrl, request.requestHeaders ?: emptyMap(), resultDeferred)
                        if (resultDeferred.isCompleted) {
                            return emptyResponse()
                        }

                        // 2. Block heavy non-essential visual assets (images, fonts, CSS) for 4x speed
                        if (!lower.contains(".m3u8") && !lower.contains(".mp4") && !lower.contains(".vtt") && !lower.contains(".srt")) {
                            if (BLOCKED_ASSET_EXTENSIONS.any { pathBeforeQuery.endsWith(it) } ||
                                BLOCKED_AD_DOMAINS.any { lower.contains(it) }
                            ) {
                                return emptyResponse()
                            }
                        }

                        val blocked = MaQiWebViewShield.shouldInterceptRequest(request)
                        if (blocked != null) return blocked
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }

            wv.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    if (newProgress > 15 && !resultDeferred.isCompleted) {
                        view?.evaluateJavascript(MaQiWebViewShield.DEVTOOL_NEUTRALIZER_SCRIPT, null)
                        view?.evaluateJavascript(jsCode, null)
                    }
                }
            }

            val initialHeaders = mapOf(
                "Referer" to pageUrl,
                "User-Agent" to DESKTOP_USER_AGENT
            )
            wv.loadUrl(pageUrl, initialHeaders)

            withTimeoutOrNull(timeoutMs) {
                resultDeferred.await()
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                webView?.apply {
                    stopLoading()
                    removeJavascriptInterface(externalBridgeName)
                    loadUrl("about:blank")
                    clearHistory()
                    destroy()
                }
            } catch (_: Exception) {}
        }
    }

    private fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
    }

    private fun inspectCandidateUrl(
        url: String,
        headers: Map<String, String>,
        deferred: CompletableDeferred<String>
    ) {
        val lower = url.lowercase()
        if (lower.contains(".vtt") || lower.contains(".srt")) {
            val lang = when {
                lower.contains("hin") || lower.contains(".hi.") -> "Hindi"
                lower.contains("eng") || lower.contains(".en.") -> "English"
                else -> "English"
            }
            capturedSubtitles.putIfAbsent(url, ExtractedSubtitleTrack(lang = lang, url = url))
            return
        }

        if (STREAM_URL_REGEX.containsMatchIn(url) &&
            !lower.contains("favicon") &&
            !lower.contains("preview") &&
            !lower.contains("getVideo", ignoreCase = true) &&
            !lower.endsWith(".ts") &&
            !lower.endsWith(".js")
        ) {
            if (headers.isNotEmpty()) {
                capturedRequestHeaders[url] = headers
            }
            if (!deferred.isCompleted) {
                deferred.complete(url)
            }
        }
    }
}
