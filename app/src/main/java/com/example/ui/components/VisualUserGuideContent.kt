package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.MaQiApplication
import com.example.ui.theme.MazzardFontFamily

private const val USER_GUIDE_URL = "https://maqiii.web.app/guide"

// Consistent App Colors
private val DarkBg = Color(0xFF0F1015)
private val TopBarBg = Color(0xFF16171F)
private val CardBorderColor = Color(0xFF232533)
private val BrandPurple = Color(0xFFA855F7)
private val WhiteColor = Color.White
private val TextSecondary = Color(0xFF9CA3AF)

/**
 * Clean in-app WebView for MaQi User Guide.
 * Matches standard app screen navigation: simple back arrow + clean title "User Guide".
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VisualUserGuideContent(
    modifier: Modifier = Modifier,
    isEmbeddedInScrollable: Boolean = false,
    onClose: () -> Unit = {},
    onNavigateToThemes: (() -> Unit)? = null
) {
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var hasError by remember { mutableStateOf(false) }

    // Intercept back button: go back in WebView history if possible, else close screen
    BackHandler {
        if (webViewInstance?.canGoBack() == true) {
            webViewInstance?.goBack()
        } else {
            onClose()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        // Linear Loading Indicator right below top app bar with gradient glow
        if (isLoading) {
            GradientGlowLinearProgressBar(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                height = 3.dp,
                glowRadius = 2.5.dp,
                trackColor = Color(0xFF1E2135)
            )
        }

        // WEBVIEW CONTAINER
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(DarkBg)
        ) {
            AndroidView(
                factory = { context ->
                    MaQiApplication.ensureWebViewDirectories(context)
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(android.graphics.Color.parseColor("#0F1015"))

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            loadsImagesAutomatically = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            allowFileAccess = false
                            allowContentAccess = false
                            userAgentString = userAgentString.replace("; wv", "")
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                isLoading = true
                                hasError = false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isLoading = false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true) {
                                    hasError = true
                                    isLoading = false
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val destinationUrl = request?.url?.toString() ?: return false
                                view?.loadUrl(destinationUrl)
                                return true
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                                if (newProgress >= 100) {
                                    isLoading = false
                                }
                            }
                        }

                        loadUrl(USER_GUIDE_URL)
                        webViewInstance = this
                    }
                },
                update = {},
                onRelease = { wv ->
                    try {
                        wv.stopLoading()
                        wv.webViewClient = WebViewClient()
                        wv.webChromeClient = WebChromeClient()
                        wv.loadUrl("about:blank")
                        wv.destroy()
                    } catch (_: Exception) {}
                    webViewInstance = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // Retry UI if network fails
            if (hasError) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DarkBg)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(text = "⚠️", fontSize = 34.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Unable to load User Guide",
                        color = WhiteColor,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Please check your internet connection.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = {
                            hasError = false
                            isLoading = true
                            webViewInstance?.loadUrl(USER_GUIDE_URL)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPurple),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Retry",
                            color = WhiteColor,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
    }
}
