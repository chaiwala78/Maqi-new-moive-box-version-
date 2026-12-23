package com.example.ui.player

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * MaQi Hardened WebView Shield & Telemetry Engine.
 *
 * Features:
 * 1. [DEVTOOL_NEUTRALIZER_SCRIPT]: Neutralizes disable-devtool, getter-trap anti-inspectors,
 *    location redirect hijackers (/404.html, theajack.github.io), and body innerHTML wipers.
 * 2. [DEVTOOL_KILL_TIMERS]: Secondary circuit breaker that clears runaway interval timers if an
 *    embed attempts a /404.html or disable-devtool redirect.
 * 3. [MEDIA_HOOK_SCRIPT]: 1 Hz `<video>` + same-origin `<iframe>` scanner that selects the longest-duration
 *    active video element, reports real-time progress/duration to `AndroidPlayerBridge`, and auto-seeks
 *    to the user's saved resume position.
 * 4. [R0 / R0b Session-Trusted CDN Fast-Path]: Any host serving a video segment (.m3u8, .ts, .mp4, .m4s, .mpd, .key)
 *    is promoted into `sessionTrustedCdnHosts` (15-min sliding TTL) so all subsequent chunk fetches bypass
 *    adblock inspection in O(1) with zero latency.
 * 5. [COSMETIC_CSS_BY_HOST]: Provider-specific CSS rules that hide embedded download/Telegram/external buttons.
 */
object MaQiWebViewShield {

    private const val SESSION_TRUST_TTL_MS = 15L * 60L * 1000L

    /**
     * R0: Video media URL pattern (.m3u8, .ts, .mp4, .webm, .key, .m4s, .init, .mpd)
     */
    private val VIDEO_URL_REGEX = Regex(
        """\.(m3u8|ts|mp4|webm|key|m4s|init|mpd)(\?|$)|/hls/|/dash/|/manifest""",
        RegexOption.IGNORE_CASE
    )

    /**
     * R0b: Dynamic session-trusted CDN hosts (host -> expiryEpochMs).
     */
    private val sessionTrustedCdnHosts = ConcurrentHashMap<String, Long>().apply {
        val initialExpiry = System.currentTimeMillis() + SESSION_TRUST_TTL_MS * 4
        listOf(
            "nxcdn.app",
            "cdn.nxsha.app",
            "nhdcdn.com",
            "nhd.video",
            "wyzie.io",
            "vdrk.site",
            "east-cloud.v01d.lol",
            "upcloud.animanga.fun",
            "megacloud.animanga.fun",
            "proxy.itsnitrox.tech",
            "oo.itsnitrox.tech",
            "vidapi.cloud",
            "core.vidzee.wtf",
            "test.zxcstream.xyz",
            "hakunaymatata.com",
            "netfilm.world",
            "pengu.uk",
            "as-cdn26.top",
            "short.icu"
        ).forEach { put(it, initialExpiry) }
    }

    /**
     * Negative cache of hosts confirmed not to be video CDNs so regex checks are skipped on repeat beacons.
     */
    private val nonVideoHosts = ConcurrentHashMap.newKeySet<String>()

    /**
     * High-speed domain suffix set for ad/tracker/popunder blocking.
     */
    private val blockedHostSuffixes = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "exoclick.com",
        "exosrv.com",
        "exdynsrv.com",
        "realsrv.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "adskeeper.co.uk",
        "adskeeper.com",
        "mgid.com",
        "juicyads.com",
        "hilltopads.net",
        "trafficjunky.net",
        "trafficstars.com",
        "clickadu.com",
        "monetag.com",
        "adcash.com",
        "bidvertiser.com",
        "yllix.com",
        "taboola.com",
        "outbrain.com",
        "revcontent.com",
        "histats.com",
        "whos.amung.us",
        "tsyndicate.com",
        "adsco.re",
        "adxcore.com",
        "vban.xyz",
        "theajack.github.io",
        "bet365.com",
        "1xbet.com",
        "parimatch.com",
        "stake.com",
        "mostbet.com",
        "melbet.com"
    )

    private val blockedUrlKeywords = listOf(
        "doubleclick", "googleads", "googlesyndication", "exoclick",
        "popads", "popcash", "mgid", "propellerads", "adsterra",
        "onclickads", "clictrip", "juicyads", "exdynsrv", "realsrv",
        "adskeeper", "popunder", "exosrv", "click-track", "histats",
        "hilltopads", "bet365", "1xbet", "parimatch", "stake.com", "vban.xyz",
        "tsyndicate", "trafficstars", "zeroredirect", "monetag", "adcash",
        "propellerclick", "clickadu", "bidvertiser", "yllix", "adsco.re",
        "adxcore", "disable-devtool", "theajack.github.io"
    )

    /**
     * Per-provider cosmetic CSS rules ported from filmsnaps providers.json.
     */
    private val COSMETIC_CSS_BY_HOST: Map<String, String> = mapOf(
        "screenscape.me" to "button[aria-label=\"Download\"], a[href*=\"t.me\"], .download-btn { display: none !important; }",
        "peachify.top" to ".download-button, a[href*=\"telegram\"], .ads-overlay { display: none !important; }",
        "web.nxsha.app" to "a[href*=\"discord\"], .support-banner, .ad-overlay { display: none !important; }",
        "cinemaos.live" to ".server-notice, .promo-banner, a[target=\"_blank\"] { display: none !important; }",
        "vidnest.fun" to ".dl-btn, .popup-overlay, a[href*=\"bit.ly\"] { display: none !important; }",
        "viduki.net" to ".floating-ad, .banner-wrap { display: none !important; }",
        "zxcstream.xyz" to ".ad-layer, .Watermark, a[href*=\"t.me\"] { display: none !important; }",
        "videasy.net" to "button[title*=\"Download\"], .external-link { display: none !important; }",
        "megaplay.buzz" to ".mg-ad-overlay, .popup-shield { display: none !important; }"
    )

    /**
     * Ported from filmsnaps PlayerWebViewOverlayView.kt:
     * Neutralizes disable-devtool, getter-trap anti-debuggers, /404.html redirects, and DOM body wipes.
     */
    const val DEVTOOL_NEUTRALIZER_SCRIPT = """
(function() {
    if (window.__fsDevtoolNeutralized) return;
    window.__fsDevtoolNeutralized = true;
    try {
        var origToString = Function.prototype.toString;
        var maskedFns = new WeakMap();
        function maskFunction(fn, name) {
            try { maskedFns.set(fn, "function " + (name || fn.name || "") + "() { [native code] }"); } catch(_) {}
            return fn;
        }
        Function.prototype.toString = maskFunction(function() {
            if (maskedFns.has(this)) return maskedFns.get(this);
            return origToString.apply(this, arguments);
        }, "toString");

        // 1. Block Object.prototype.__defineGetter__('id') anti-debugger traps
        if (Object.prototype.__defineGetter__) {
            var origDefineGetter = Object.prototype.__defineGetter__;
            Object.prototype.__defineGetter__ = maskFunction(function(prop, fn) {
                if (prop === 'id' || prop === 'nodeType' || prop === 'innerHTML') return;
                return origDefineGetter.apply(this, arguments);
            }, "__defineGetter__");
        }

        // 2. Guard Object.defineProperty against 'id' getter traps on DOM nodes/console objects
        var origDefineProperty = Object.defineProperty;
        Object.defineProperty = maskFunction(function(target, prop, desc) {
            try {
                if (prop === 'id' && desc && typeof desc.get === 'function') {
                    if (target && (typeof target.tagName === 'string' || target instanceof Element || target instanceof HTMLElement)) {
                        return target;
                    }
                }
            } catch(_) {}
            return origDefineProperty.apply(this, arguments);
        }, "defineProperty");

        // 3. Guard Location redirects to /404.html or disable-devtool pages
        var blockedRedirectTokens = ['theajack.github.io', 'disable-devtool', '/404.html', 'about:blank'];
        function isBlockedRedirect(url) {
            if (typeof url !== 'string') return false;
            var lower = url.toLowerCase();
            for (var i = 0; i < blockedRedirectTokens.length; i++) {
                if (lower.indexOf(blockedRedirectTokens[i]) !== -1) return true;
            }
            return false;
        }
        try {
            var origAssign = window.location.assign;
            var origReplace = window.location.replace;
            if (typeof origAssign === 'function') {
                window.location.assign = maskFunction(function(u) {
                    if (isBlockedRedirect(u)) return;
                    return origAssign.apply(this, arguments);
                }, "assign");
            }
            if (typeof origReplace === 'function') {
                window.location.replace = maskFunction(function(u) {
                    if (isBlockedRedirect(u)) return;
                    return origReplace.apply(this, arguments);
                }, "replace");
            }
        } catch(_) {}

        // 4. Prevent body/documentElement innerHTML = '' wipes triggered by anti-inspectors
        try {
            var elemProto = window.Element && window.Element.prototype;
            if (elemProto) {
                var innerDesc = Object.getOwnPropertyDescriptor(elemProto, 'innerHTML');
                if (innerDesc && typeof innerDesc.set === 'function') {
                    var origInnerSet = innerDesc.set;
                    Object.defineProperty(elemProto, 'innerHTML', {
                        configurable: true,
                        enumerable: innerDesc.enumerable,
                        get: innerDesc.get,
                        set: maskFunction(function(val) {
                            if ((this === document.body || this === document.documentElement) &&
                                (val === '' || (typeof val === 'string' && val.length < 32 && this.querySelector && this.querySelector('video, iframe')))) {
                                return;
                            }
                            return origInnerSet.apply(this, arguments);
                        }, "set innerHTML")
                    });
                }
            }
        } catch(_) {}

        // 5. Neutralize destructive document.write / close / back
        document.write = maskFunction(function() {}, "write");
        document.writeln = maskFunction(function() {}, "writeln");
        window.close = maskFunction(function() {}, "close");
        if (window.history && window.history.back) {
            window.history.back = maskFunction(function() {}, "back");
        }
    } catch(e) {}
})();
"""

    /**
     * Circuit breaker executed when a page attempts to redirect to /404.html or disable-devtool.
     */
    const val DEVTOOL_KILL_TIMERS = """
(function() {
    try {
        var maxId = setTimeout(function(){}, 0);
        for (var i = Math.max(1, maxId - 500); i <= maxId; i++) {
            clearInterval(i);
            clearTimeout(i);
        }
    } catch(e) {}
})();
"""

    /**
     * 1 Hz `<video>` + same-origin `<iframe>` scanner that selects the longest-duration active video,
     * seeks to `initialProgressSeconds` on first load, and posts `onPlayerTimeUpdate` & `onStreamReady`
     * to `AndroidPlayerBridge` / `AndroidBridge`.
     */
    fun buildMediaHookScript(initialProgressSeconds: Int = 0): String = """
(function() {
    if (window.__mqMediaHookActive) return;
    window.__mqMediaHookActive = true;
    var initSeekSec = $initialProgressSeconds;
    var hasAppliedInitialSeek = false;

    function collectVideos(rootDoc) {
        var list = [];
        if (!rootDoc) return list;
        try {
            var vids = rootDoc.querySelectorAll('video');
            for (var i = 0; i < vids.length; i++) list.push(vids[i]);
            var frames = rootDoc.querySelectorAll('iframe');
            for (var j = 0; j < frames.length; j++) {
                try {
                    var subDoc = frames[j].contentDocument || (frames[j].contentWindow && frames[j].contentWindow.document);
                    if (subDoc) {
                        var subVids = subDoc.querySelectorAll('video');
                        for (var k = 0; k < subVids.length; k++) list.push(subVids[k]);
                    }
                } catch(_) {}
            }
        } catch(_) {}
        return list;
    }

    function selectBestVideo() {
        var vids = collectVideos(document);
        if (!vids.length) return null;
        var best = null;
        var bestScore = -1;
        for (var i = 0; i < vids.length; i++) {
            var v = vids[i];
            var dur = (typeof v.duration === 'number' && !isNaN(v.duration) && isFinite(v.duration)) ? v.duration : 0;
            var score = dur + (v.paused ? 0 : 1000) + (v.readyState >= 2 ? 500 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = v;
            }
        }
        return best;
    }

    function pulseMediaHook() {
        try {
            var v = selectBestVideo();
            if (!v) return;
            if (initSeekSec > 5 && !hasAppliedInitialSeek && v.readyState >= 1 && v.currentTime < 5) {
                try {
                    v.currentTime = initSeekSec;
                    hasAppliedInitialSeek = true;
                } catch(_) {}
            }
            var cur = (typeof v.currentTime === 'number' && !isNaN(v.currentTime)) ? v.currentTime : 0;
            var dur = (typeof v.duration === 'number' && !isNaN(v.duration) && isFinite(v.duration)) ? v.duration : 0;
            if (v.readyState >= 1 || cur > 0 || !v.paused) {
                if (window.AndroidPlayerBridge && window.AndroidPlayerBridge.onStreamReady) {
                    window.AndroidPlayerBridge.onStreamReady();
                }
                if (window.AndroidBridge && window.AndroidBridge.onStreamReady) {
                    window.AndroidBridge.onStreamReady();
                }
            }
            if (cur > 0 && window.AndroidPlayerBridge && window.AndroidPlayerBridge.onPlayerTimeUpdate) {
                window.AndroidPlayerBridge.onPlayerTimeUpdate(cur, dur);
            }
        } catch(_) {}
    }

    setInterval(pulseMediaHook, 1000);
    pulseMediaHook();
})();
"""

    /**
     * Injects universal + per-provider cosmetic CSS rules into the active WebView.
     */
    fun buildCosmeticCssInjectionScript(pageUrl: String?): String {
        val host = try {
            pageUrl?.let { Uri.parse(it).host?.lowercase()?.removePrefix("www.") }.orEmpty()
        } catch (_: Exception) {
            ""
        }
        val providerCss = COSMETIC_CSS_BY_HOST.entries
            .firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }
            ?.value
            .orEmpty()

        val combinedCss = """
            .ad-box, .ad-banner, [id*="ad-"], [class*="ad-"], [class*="popup"],
            [id*="popup"], iframe[src*="ad"], iframe[src*="bet"], iframe[src*="casino"],
            .jw-preview, [class*="banner"], [id*="banner"], .overlay-ad,
            [style*="position: fixed; z-index: 99999"], [style*="position: absolute; z-index: 99999"],
            [style*="position: fixed; z-index: 2147483647"], [style*="position: absolute; z-index: 2147483647"],
            a[href*="telegram"], a[href*="whatsapp"], a[href*="t.me"],
            a[href*="bit.ly"], a[href*="cutt.ly"] {
                display: none !important;
                visibility: hidden !important;
                pointer-events: none !important;
                opacity: 0 !important;
            }
            $providerCss
        """.trimIndent()

        val escapedCss = combinedCss
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("$", "\\$")

        return """
(function() {
    try {
        var styleId = '__fs_cosmetic_shield';
        if (!document.getElementById(styleId)) {
            var st = document.createElement('style');
            st.id = styleId;
            st.type = 'text/css';
            st.appendChild(document.createTextNode(`$escapedCss`));
            (document.head || document.documentElement).appendChild(st);
        }
    } catch(e) {}
})();
"""
    }

    /**
     * Evaluates all MaQi shield scripts on `onPageStarted` / `onPageFinished`.
     */
    fun injectShieldScripts(webView: WebView?, pageUrl: String?, initialProgressSeconds: Int = 0) {
        if (webView == null) return
        webView.evaluateJavascript(DEVTOOL_NEUTRALIZER_SCRIPT, null)
        webView.evaluateJavascript(buildCosmeticCssInjectionScript(pageUrl), null)
        webView.evaluateJavascript(buildMediaHookScript(initialProgressSeconds), null)
    }

    /**
     * Checks if a host is currently in the Session-Trusted CDN cache (R0b).
     */
    fun isSessionTrustedCdn(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val normalized = host.lowercase()
        val now = System.currentTimeMillis()
        val directExpiry = sessionTrustedCdnHosts[normalized]
        if (directExpiry != null) {
            if (directExpiry > now) {
                sessionTrustedCdnHosts[normalized] = now + SESSION_TRUST_TTL_MS
                return true
            } else {
                sessionTrustedCdnHosts.remove(normalized)
            }
        }
        // Check parent domain suffix
        var dotIdx = normalized.indexOf('.')
        while (dotIdx != -1 && dotIdx < normalized.length - 1) {
            val suffix = normalized.substring(dotIdx + 1)
            val suffixExpiry = sessionTrustedCdnHosts[suffix]
            if (suffixExpiry != null && suffixExpiry > now) {
                sessionTrustedCdnHosts[normalized] = now + SESSION_TRUST_TTL_MS
                return true
            }
            dotIdx = normalized.indexOf('.', dotIdx + 1)
        }
        return false
    }

    private fun isBlockedHost(host: String): Boolean {
        val normalized = host.lowercase().removePrefix("www.")
        if (blockedHostSuffixes.contains(normalized)) return true
        var dotIdx = normalized.indexOf('.')
        while (dotIdx != -1 && dotIdx < normalized.length - 1) {
            val suffix = normalized.substring(dotIdx + 1)
            if (blockedHostSuffixes.contains(suffix)) return true
            dotIdx = normalized.indexOf('.', dotIdx + 1)
        }
        return false
    }

    /**
     * Fast-path request interceptor implementing R0 (Video URL Regex) + R0b (Session-Trusted CDN)
     * + O(1) Domain Suffix Adblock.
     *
     * @return non-null empty [WebResourceResponse] if the request should be blocked, or `null` to allow.
     */
    fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
        val uri = request?.url ?: return null
        val urlStr = uri.toString()
        val host = uri.host?.lowercase().orEmpty()

        // R0b: Immediate O(1) bypass if this host is a known or session-trusted video CDN
        if (host.isNotEmpty() && isSessionTrustedCdn(host)) {
            return null
        }

        // R0: Check if this URL is a video playlist/segment; if so, promote host to sessionTrustedCdnHosts!
        if (VIDEO_URL_REGEX.containsMatchIn(urlStr) ||
            urlStr.contains("subtitle", ignoreCase = true) ||
            urlStr.contains(".vtt", ignoreCase = true) ||
            urlStr.contains(".srt", ignoreCase = true)
        ) {
            if (host.isNotEmpty() && !isBlockedHost(host)) {
                sessionTrustedCdnHosts[host] = System.currentTimeMillis() + SESSION_TRUST_TTL_MS
                nonVideoHosts.remove(host)
            }
            return null
        }

        // Check domain suffix blocklist
        if (host.isNotEmpty() && isBlockedHost(host)) {
            return createEmptyBlockedResponse()
        }

        // Check URL keyword blocklist
        val urlLower = urlStr.lowercase()
        if (blockedUrlKeywords.any { urlLower.contains(it) }) {
            return createEmptyBlockedResponse()
        }

        if (host.isNotEmpty()) {
            nonVideoHosts.add(host)
        }
        return null
    }

    /**
     * Returns true if a top-frame or sub-frame navigation is an anti-devtool redirect (/404.html or theajack)
     * and triggers the timer circuit breaker on the WebView.
     */
    fun handleAntiDevtoolRedirectIfNeeded(view: WebView?, url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        if (lower.contains("theajack.github.io") ||
            lower.contains("disable-devtool") ||
            lower.endsWith("/404.html") ||
            lower.contains("/404.html?")
        ) {
            view?.post {
                try {
                    view.stopLoading()
                    view.evaluateJavascript(DEVTOOL_KILL_TIMERS, null)
                    view.evaluateJavascript(DEVTOOL_NEUTRALIZER_SCRIPT, null)
                } catch (_: Exception) {}
            }
            return true
        }
        return false
    }

    private fun createEmptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }
}
