package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.ads.AdBannerPlacement
import com.example.data.ads.AdConfigManager
import com.example.ui.theme.MazzardFontFamily
import kotlinx.coroutines.delay

/**
 * Sandboxed Play Gate Dialog:
 * 1) Shows a clean intro modal ("Unlock Free HD Streaming" / "{hours} Hours Ad-Free Pass").
 * 2) On tap, opens an isolated sandboxed WebView with ZERO @JavascriptInterface,
 *    no file/content access, silent APK downloads blocked, non-HTTP intents blocked,
 *    live countdown progress bar, automatic fallback across Adsterra <-> Monetag on error,
 *    and fail-open unlock button once countdown reaches 0 or loading fails.
 */
@Composable
fun MaQiAdUnlockDialog(
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
    titleOverride: String? = null,
    badgeOverride: String? = null,
    messageOverride: String? = null,
    ctaLabelOverride: String? = null,
    subtitleOverride: String? = null,
    grantGlobalPass: Boolean = true
) {
    val context = LocalContext.current
    val cfg by AdConfigManager.configState.collectAsState()
    val themeColor = MaterialTheme.colorScheme.primary
    val onThemeColor = MaterialTheme.colorScheme.onPrimary

    var stage by remember { mutableStateOf(AdUnlockStage.INTRO) }
    var activeUrl by remember { mutableStateOf<String?>(null) }
    var attemptedUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadFailed by remember { mutableStateOf(false) }
    var isPageLoading by remember { mutableStateOf(true) }
    var hasPageLoaded by remember { mutableStateOf(false) }
    var remainingSeconds by remember(cfg.countdownSeconds) {
        mutableIntStateOf(cfg.countdownSeconds.coerceIn(3, 30))
    }

    val formattedMessage = remember(cfg.gateMessage, cfg.unlockHours, messageOverride) {
        messageOverride ?: cfg.gateMessage.replace("{hours}", cfg.unlockHours.coerceAtLeast(1).toString())
    }
    val resolvedTitle = titleOverride ?: cfg.gateTitle
    val resolvedBadge = badgeOverride ?: if (cfg.unlockHours > 0) "${cfg.unlockHours} Hours Ad-Free Pass" else null
    val resolvedCtaLabel = ctaLabelOverride ?: "Unlock & Play"
    val resolvedSubtitle = subtitleOverride ?: "Sandboxed view • ${cfg.unlockHours}h ad-free after unlock"

    fun startAdSession(excludeUrl: String? = null) {
        val nextUrl = AdConfigManager.pickDirectLinkUrl(context, excludeUrl = excludeUrl)
        if (nextUrl == null) {
            if (grantGlobalPass) {
                AdConfigManager.grantUnlockPass(context)
            }
            onUnlocked()
            return
        }
        attemptedUrls = attemptedUrls + nextUrl
        activeUrl = nextUrl
        loadFailed = false
        isPageLoading = true
        hasPageLoaded = false
        stage = AdUnlockStage.VIEWING
    }

    fun tryFallbackOrFailOpen(failedUrl: String?) {
        val backup = AdConfigManager.pickDirectLinkUrl(context, excludeUrl = failedUrl)
        if (backup != null && backup !in attemptedUrls) {
            attemptedUrls = attemptedUrls + backup
            activeUrl = backup
            loadFailed = false
            isPageLoading = true
            hasPageLoaded = false
        } else {
            loadFailed = true
            isPageLoading = false
            remainingSeconds = 0
        }
    }

    // Load-aware countdown: waits for onPageFinished (max 7s cap on slow 4G) before ticking down
    // so Adsterra/Monetag redirect + tracking pixel reliably complete before Unlock appears.
    LaunchedEffect(stage, activeUrl) {
        if (stage == AdUnlockStage.VIEWING) {
            remainingSeconds = cfg.countdownSeconds.coerceIn(3, 30)
            var waitedMs = 0L
            while (!hasPageLoaded && !loadFailed && waitedMs < 7000L) {
                delay(250L)
                waitedMs += 250L
            }
            while (remainingSeconds > 0 && !loadFailed) {
                delay(1000L)
                remainingSeconds--
            }
        }
    }

    // SandboxedAdWebView manages per-URL WebView lifecycle and destruction cleanly via DisposableEffect(url).

    if (stage == AdUnlockStage.INTRO) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .testTag("ad_unlock_intro_dialog"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF13131A)),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(themeColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockOpen,
                            contentDescription = "Unlock HD streaming",
                            tint = themeColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = resolvedTitle,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (!resolvedBadge.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF1E2A22))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF00E676),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = resolvedBadge,
                                color = Color(0xFF00E676),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Text(
                        text = formattedMessage,
                        color = Color(0xFFB0B0B8),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        fontFamily = MazzardFontFamily,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = { startAdSession() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeColor,
                            contentColor = onThemeColor
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ad_unlock_continue_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Open Sponsor & Unlock (${cfg.countdownSeconds}s)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("ad_unlock_cancel_button")
                    ) {
                        Text(
                            text = "Not Now",
                            color = Color(0xFF8E8E98),
                            fontSize = 13.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
    } else {
        val canUnlockOrExit = remainingSeconds <= 0 || loadFailed
        Dialog(
            onDismissRequest = { if (canUnlockOrExit) onDismiss() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                dismissOnBackPress = canUnlockOrExit
            )
        ) {
            BackHandler(enabled = !canUnlockOrExit) {
                // Disable back navigation until countdown completes or sponsor fails to load
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0A0E))
                    .testTag("ad_unlock_webview_dialog")
            ) {
                val totalSec = cfg.countdownSeconds.coerceIn(3, 30).toFloat()
                val progress = ((totalSec - remainingSeconds) / totalSec).coerceIn(0f, 1f)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF13131A))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canUnlockOrExit) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("ad_unlock_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close sponsor view",
                                tint = Color.White
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (canUnlockOrExit) 0.dp else 4.dp)
                    ) {
                        Text(
                            text = when {
                                canUnlockOrExit -> "Ready to Unlock!"
                                !hasPageLoaded && isPageLoading -> "Loading sponsor page..."
                                else -> "Sponsor Preview"
                            },
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        Text(
                            text = resolvedSubtitle,
                            color = Color(0xFF9A9AA5),
                            fontSize = 11.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    if (canUnlockOrExit) {
                        Button(
                            onClick = {
                                if (grantGlobalPass) {
                                    AdConfigManager.grantUnlockPass(context)
                                }
                                onUnlocked()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00C853),
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("ad_unlock_ready_button")
                        ) {
                            Text(
                                text = resolvedCtaLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF2B2B33),
                            modifier = Modifier.testTag("ad_unlock_countdown_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                if (!hasPageLoaded && isPageLoading) {
                                    CircularProgressIndicator(
                                        color = Color.White.copy(alpha = 0.85f),
                                        strokeWidth = 1.8.dp,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Text(
                                    text = "Continue in $remainingSeconds",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = if (remainingSeconds <= 0) Color(0xFF00E676) else themeColor,
                    trackColor = Color(0xFF1F1F28)
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val urlToLoad = activeUrl
                    if (loadFailed || urlToLoad == null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Sponsor page could not load right now.",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (grantGlobalPass) {
                                    "You can retry or unlock streaming right away."
                                } else {
                                    "You can retry or unlock this feature right away."
                                },
                                color = Color(0xFF9A9AA5),
                                fontSize = 13.sp,
                                fontFamily = MazzardFontFamily,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TextButton(
                                    onClick = {
                                        attemptedUrls = emptySet()
                                        startAdSession()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry", color = Color.White)
                                }
                                Button(
                                    onClick = {
                                        if (grantGlobalPass) {
                                            AdConfigManager.grantUnlockPass(context)
                                        }
                                        onUnlocked()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF00C853),
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(resolvedCtaLabel, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        val backupUrl = remember(urlToLoad, cfg.adsterraDirectUrl, cfg.monetagDirectUrl) {
                            val a = cfg.adsterraDirectUrl.trim()
                            val m = cfg.monetagDirectUrl.trim()
                            when {
                                urlToLoad.equals(a, ignoreCase = true) && AdConfigManager.isValidHttpsUrl(m) -> m
                                urlToLoad.equals(m, ignoreCase = true) && AdConfigManager.isValidHttpsUrl(a) -> a
                                else -> urlToLoad
                            }
                        }
                        androidx.compose.runtime.key(urlToLoad) {
                            SandboxedAdWebView(
                                url = urlToLoad,
                                fallbackBannerHtml = cfg.adsterraBannerHtml,
                                fallbackDirectUrl = backupUrl,
                                onPageStarted = { isPageLoading = true },
                                onPageFinished = {
                                    isPageLoading = false
                                    hasPageLoaded = true
                                },
                                onMainFrameError = { failedUrl -> tryFallbackOrFailOpen(failedUrl) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (isPageLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 20.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xCC13131A)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = themeColor,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Loading sponsor...",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class AdUnlockStage {
    INTRO,
    VIEWING
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedAdWebView(
    url: String,
    fallbackBannerHtml: String,
    fallbackDirectUrl: String,
    onPageStarted: () -> Unit,
    onPageFinished: () -> Unit,
    onMainFrameError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val localWebView = remember(url) { arrayOfNulls<WebView>(1) }
    DisposableEffect(url) {
        onDispose {
            runCatching {
                localWebView[0]?.let { wv ->
                    wv.stopLoading()
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.destroy()
                }
                localWebView[0] = null
            }
        }
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                localWebView[0] = this
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.parseColor("#07070B"))
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    cacheMode = WebSettings.LOAD_DEFAULT
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                // Strictly block silent APK / file downloads inside ad WebViews
                setDownloadListener { _, _, _, _, _ -> }
                webChromeClient = WebChromeClient()
                var showedDarkFallback = false
                fun loadDarkAdGateFallback(wv: WebView?) {
                    if (wv == null || showedDarkFallback) return
                    showedDarkFallback = true
                    val assetHtml = runCatching {
                        ctx.assets.open("adgate.html").bufferedReader().use { it.readText() }
                    }.getOrNull() ?: return
                    val cfgJson = org.json.JSONObject().apply {
                        put("bannerHtml", fallbackBannerHtml)
                        put("fallbackUrl", fallbackDirectUrl)
                        put("timeoutMs", 3200)
                    }.toString()
                    val injected = assetHtml.replace(
                        "</body>",
                        "<script>window.MAQI_AD_CFG=$cfgJson;window.maqiInitAdGate(window.MAQI_AD_CFG);</script></body>"
                    )
                    wv.loadDataWithBaseURL("https://ads-sandbox.invalid/", injected, "text/html", "UTF-8", null)
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val reqUri = request?.url ?: return true
                        val scheme = reqUri.scheme?.lowercase().orEmpty()
                        // Block non-HTTP(S) schemes (intent://, market://, tel://, file://, etc.)
                        return scheme != "https" && scheme != "http"
                    }

                    override fun onPageStarted(
                        view: WebView?,
                        startedUrl: String?,
                        favicon: android.graphics.Bitmap?
                    ) {
                        onPageStarted()
                    }

                    override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                        onPageFinished()
                        if (!showedDarkFallback && view != null) {
                            val finishedLower = finishedUrl?.lowercase().orEmpty()
                            if (finishedLower == "about:blank") {
                                loadDarkAdGateFallback(view)
                                return
                            }
                            // Detect blank white sponsor redirects after JS settles and swap in dark adgate shell
                            view.postDelayed({
                                if (showedDarkFallback) return@postDelayed
                                runCatching {
                                    view.evaluateJavascript(
                                        "(function(){var t=(document.body&&document.body.innerText||'').trim();var m=document.querySelectorAll('img,iframe,video,a,button').length;return t.length+':'+m;})()"
                                    ) { raw ->
                                        val cleaned = raw?.trim('"').orEmpty()
                                        val parts = cleaned.split(":")
                                        val textLen = parts.getOrNull(0)?.toIntOrNull() ?: 1
                                        val mediaCount = parts.getOrNull(1)?.toIntOrNull() ?: 1
                                        if (textLen < 3 && mediaCount == 0) {
                                            loadDarkAdGateFallback(view)
                                        }
                                    }
                                }
                            }, 2800L)
                        }
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true) {
                            onMainFrameError(request.url?.toString() ?: url)
                        }
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        handler?.cancel()
                        onMainFrameError(error?.url ?: url)
                    }
                }
                tag = url
                loadUrl(url)
            }
        },
        update = { webView ->
            if (webView.tag != url) {
                webView.tag = url
                webView.loadUrl(url)
            }
        },
        modifier = modifier
    )
}

/**
 * Clean collapsible 320x50 banner slot for Home, Search, and Details screens.
 * Supports either a Custom Sponsor image override (from Admin Panel) or sandboxed Adsterra HTML.
 * Automatically collapses to 0dp when disabled or when no valid banner source exists.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MaQiBannerAdSlot(
    placement: AdBannerPlacement,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg by AdConfigManager.configState.collectAsState()
    val visible = remember(cfg, placement) { AdConfigManager.isBannerVisible(placement) }
    var bannerFailed by remember(cfg.adsterraBannerHtml, cfg.customSponsorBannerImageUrl) {
        mutableStateOf(false)
    }
    var bannerRetryCount by remember(cfg.adsterraBannerHtml, cfg.customSponsorBannerImageUrl) {
        mutableIntStateOf(0)
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && bannerFailed && bannerRetryCount < 3) {
                bannerRetryCount++
                bannerFailed = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AnimatedVisibility(
        visible = visible && !bannerFailed,
        enter = expandVertically(),
        exit = shrinkVertically(),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag("maqi_banner_ad_${placement.name.lowercase()}"),
            contentAlignment = Alignment.Center
        ) {
            val sponsorImage = cfg.customSponsorBannerImageUrl.trim()
            val sponsorClick = cfg.customSponsorBannerClickUrl.trim()

            if (AdConfigManager.isValidHttpsUrl(sponsorImage)) {
                AsyncImage(
                    model = sponsorImage,
                    contentDescription = "Sponsored banner",
                    contentScale = ContentScale.Crop,
                    onError = { bannerFailed = true },
                    modifier = Modifier
                        .size(width = 320.dp, height = 50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF14141B))
                        .clickable {
                            if (AdConfigManager.isValidHttpsUrl(sponsorClick)) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(sponsorClick)).apply {
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                    )
                                }
                            }
                        }
                )
            } else {
                val htmlDoc = remember(cfg.adsterraBannerHtml) {
                    """<!doctype html>
<html>
<head>
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no"/>
<style>
html,body{margin:0;padding:0;background:transparent;overflow:hidden;display:flex;align-items:center;justify-content:center;width:320px;height:50px;}
</style>
</head>
<body>${cfg.adsterraBannerHtml}</body>
</html>"""
                }
                var webViewRef by remember { mutableStateOf<WebView?>(null) }

                DisposableEffect(Unit) {
                    onDispose {
                        runCatching {
                            webViewRef?.let { wv ->
                                wv.stopLoading()
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                wv.destroy()
                            }
                            webViewRef = null
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(width = 320.dp, height = 50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF101016))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                isVerticalScrollBarEnabled = false
                                isHorizontalScrollBarEnabled = false
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    javaScriptCanOpenWindowsAutomatically = false
                                    setSupportMultipleWindows(false)
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                }
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                setDownloadListener { _, _, _, _, _ -> }
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val reqUri = request?.url ?: return true
                                        val scheme = reqUri.scheme?.lowercase().orEmpty()
                                        if (scheme == "https") {
                                            runCatching {
                                                ctx.startActivity(
                                                    Intent(Intent.ACTION_VIEW, reqUri).apply {
                                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                                    }
                                                )
                                            }
                                        }
                                        return true
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            bannerFailed = true
                                        }
                                    }
                                }
                                webViewRef = this
                                tag = htmlDoc
                                loadDataWithBaseURL("https://ads-sandbox.invalid/", htmlDoc, "text/html", "UTF-8", null)
                            }
                        },
                        update = { webView ->
                            if (webView.tag != htmlDoc) {
                                webView.tag = htmlDoc
                                webView.loadDataWithBaseURL("https://ads-sandbox.invalid/", htmlDoc, "text/html", "UTF-8", null)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
