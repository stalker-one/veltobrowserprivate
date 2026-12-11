package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.JavascriptInterface
import com.example.model.ExtensionItem
import com.example.model.ShieldBlockCategory
import com.example.vpn.VpnManager
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

data class WebExtensionFlags(
    val adBlockEnabled: Boolean = true,
    val youtubeAdBlockEnabled: Boolean = true,
    val sponsorBlockEnabled: Boolean = true,
    val darkReaderEnabled: Boolean = false,
    val cookieHiderEnabled: Boolean = false,
    val amoledWebEnabled: Boolean = false,
    val readerFocusEnabled: Boolean = false,
    val videoBoostEnabled: Boolean = false,
    val customExtensions: List<ExtensionItem> = emptyList()
)

object WebViewPool {

    private data class AppliedConfig(
        val isDesktopSite: Boolean,
        val zoomPercent: Int,
        val extensions: WebExtensionFlags
    )

    private val pool = ConcurrentHashMap<String, WebView>()
    private val appliedConfigs = WeakHashMap<WebView, AppliedConfig>()

    @Volatile
    private var cachedDefaultUa: String? = null

    @Volatile
    private var warmedUp = false

    private val emptyResponseBytes = ByteArray(0)

    fun warmUp(context: Context) {
        if (warmedUp) return
        warmedUp = true
        runCatching {
            val appContext = context.applicationContext
            if (cachedDefaultUa == null) {
                cachedDefaultUa = WebSettings.getDefaultUserAgent(appContext)
            }
        }
    }

    private data class RequestBlockDecision(
        val blocked: Boolean,
        val category: ShieldBlockCategory = ShieldBlockCategory.AD,
        val matchedHost: String = "",
        val bytesSaved: Long = 0L
    )

    private val adHosts = hashSetOf(
        "doubleclick.net",
        "g.doubleclick.net",
        "googleads.g.doubleclick.net",
        "static.doubleclick.net",
        "googlesyndication.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googleadservices.com",
        "pagead2.googleadservices.com",
        "adservice.google.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "ads.yahoo.com",
        "amazon-adsystem.com",
        "adnxs.com",
        "s0.2mdn.net",
        "media.net",
        "openx.net",
        "casalemedia.com",
        "adsrvr.org",
        "moatads.com",
        "adsafeprotected.com"
    )

    private val youtubeAdHosts = hashSetOf(
        "ads.youtube.com",
        "ad.youtube.com"
    )

    private val trackerHosts = hashSetOf(
        "google-analytics.com",
        "googletagmanager.com",
        "connect.facebook.net",
        "scorecardresearch.com",
        "quantserve.com",
        "branch.io",
        "adjust.com",
        "appsflyer.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "amplitude.com",
        "demdex.net",
        "krxd.net",
        "bluekai.com",
        "bat.bing.com"
    )

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private const val DARK_READER_JS = """
        (function() {
            var id = 'velto-dark-reader-style';
            if (!document.getElementById(id)) {
                var style = document.createElement('style');
                style.id = id;
                style.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background: #0f172a !important; } img, video, picture, canvas, svg { filter: invert(1) hue-rotate(180deg) !important; }';
                (document.head || document.documentElement).appendChild(style);
            }
        })();
    """

    private const val REMOVE_DARK_READER_JS = """
        (function() { var el = document.getElementById('velto-dark-reader-style'); if (el) el.remove(); })();
    """

    private const val AMOLED_WEB_JS = """
        (function() {
            var id = 'velto-amoled-style';
            if (!document.getElementById(id)) {
                var style = document.createElement('style');
                style.id = id;
                style.textContent = 'html, body { background-color: #000000 !important; color: #f8fafc !important; }';
                (document.head || document.documentElement).appendChild(style);
            }
        })();
    """

    private const val REMOVE_AMOLED_WEB_JS = """
        (function() { var el = document.getElementById('velto-amoled-style'); if (el) el.remove(); })();
    """

    private const val COOKIE_HIDER_JS = """
        (function() {
            var id = 'velto-cookie-hider-style';
            if (!document.getElementById(id)) {
                var style = document.createElement('style');
                style.id = id;
                style.textContent = '[id*="cookie" i], [class*="cookie" i], [id*="consent" i], [class*="consent" i], [aria-label*="cookie" i], .fc-consent-root, #onetrust-banner-sdk { display: none !important; visibility: hidden !important; pointer-events: none !important; }';
                (document.head || document.documentElement).appendChild(style);
            }
        })();
    """

    private const val REMOVE_COOKIE_HIDER_JS = """
        (function() { var el = document.getElementById('velto-cookie-hider-style'); if (el) el.remove(); })();
    """

    private const val READER_FOCUS_JS = """
        (function() {
            var id = 'velto-reader-focus-style';
            if (!document.getElementById(id)) {
                var style = document.createElement('style');
                style.id = id;
                style.textContent = 'article, main, p { line-height: 1.72 !important; letter-spacing: 0.01em !important; } aside, [class*="sidebar" i], [class*="newsletter" i] { opacity: 0.25 !important; }';
                (document.head || document.documentElement).appendChild(style);
            }
        })();
    """

    private const val REMOVE_READER_FOCUS_JS = """
        (function() { var el = document.getElementById('velto-reader-focus-style'); if (el) el.remove(); })();
    """

    private const val VIDEO_BOOST_JS = """
        (function() {
            var id = 'velto-video-boost-bar';
            if (document.getElementById(id)) return;
            var videos = document.querySelectorAll('video');
            if (!videos || videos.length === 0) return;
            var bar = document.createElement('div');
            bar.id = id;
            bar.style.cssText = 'position:fixed;bottom:14px;right:14px;z-index:2147483647;background:rgba(15,23,42,0.86);color:#fff;padding:6px 10px;border-radius:18px;font-size:12px;font-family:sans-serif;display:flex;gap:6px;backdrop-filter:blur(6px);';
            [1, 1.5, 2].forEach(function(rate) {
                var btn = document.createElement('button');
                btn.textContent = rate + 'x';
                btn.style.cssText = 'background:#2563eb;color:#fff;border:none;border-radius:12px;padding:3px 8px;font-weight:bold;';
                btn.onclick = function() {
                    document.querySelectorAll('video').forEach(function(v) { v.playbackRate = rate; });
                };
                bar.appendChild(btn);
            });
            document.body.appendChild(bar);
        })();
    """

    private const val REMOVE_VIDEO_BOOST_JS = """
        (function() { var el = document.getElementById('velto-video-boost-bar'); if (el) el.remove(); })();
    """

    private const val YOUTUBE_AD_SPONSOR_JS = """
        (function() {
            if (!location.hostname.includes('youtube.com') && !location.hostname.includes('youtu.be')) return;
            var styleId = 'velto-yt-adblock-style';
            if (!document.getElementById(styleId)) {
                var st = document.createElement('style');
                st.id = styleId;
                st.textContent = [
                    'ytd-ad-slot-renderer',
                    'ytm-ad-slot-renderer',
                    'ad-slot-renderer',
                    'ytm-promoted-sparkles-web-renderer',
                    'ytm-promoted-video-renderer',
                    'ytd-promoted-sparkles-web-renderer',
                    'ytm-companion-slot-renderer',
                    'ytd-companion-slot-renderer',
                    'ytd-banner-promo-renderer',
                    'ytd-statement-banner-renderer',
                    '#player-ads',
                    '.ytp-ad-module',
                    '.ytp-ad-overlay-container',
                    '.ytp-ad-message-container',
                    'ytm-mealbar-promo-renderer'
                ].join(', ') + ' { display: none !important; visibility: hidden !important; height: 0 !important; }';
                (document.head || document.documentElement).appendChild(st);
            }

            if (window.__veltoYtGuardActive) return;
            window.__veltoYtGuardActive = true;

            function cleanYouTubeAds() {
                try {
                    var player = document.querySelector('#movie_player, .html5-video-player');
                    var video = document.querySelector('video');
                    if (player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting'))) {
                        if (video) {
                            video.muted = true;
                            if (isFinite(video.duration) && video.duration > 0.2) {
                                video.currentTime = Math.max(0, video.duration - 0.05);
                            } else {
                                video.playbackRate = 16.0;
                            }
                        }
                    } else if (video && video.playbackRate > 4.0) {
                        video.playbackRate = 1.0;
                    }

                    var skipSelectors = [
                        '.ytp-ad-skip-button',
                        '.ytp-ad-skip-button-modern',
                        '.ytp-skip-ad-button',
                        '.ytp-ad-overlay-close-button',
                        'button.ytp-ad-skip-button-modern'
                    ];
                    skipSelectors.forEach(function(sel) {
                        var btn = document.querySelector(sel);
                        if (btn) btn.click();
                    });

                    document.querySelectorAll('ytm-promoted-video-renderer, ytd-ad-slot-renderer, ytm-ad-slot-renderer').forEach(function(node) {
                        node.style.display = 'none';
                    });
                } catch (e) {}
            }

            cleanYouTubeAds();
            var rafPending = false;
            function scheduleClean() {
                if (rafPending) return;
                rafPending = true;
                requestAnimationFrame(function() {
                    rafPending = false;
                    cleanYouTubeAds();
                });
            }
            setInterval(cleanYouTubeAds, 700);
            var obs = new MutationObserver(scheduleClean);
            var target = document.querySelector('#movie_player') || document.body || document.documentElement;
            if (target) {
                obs.observe(target, { childList: true, subtree: true });
            }
        })();
    """

    private const val PASSWORD_CAPTURE_JS = """
        (function() {
            if (window.__veltoPwHooked) return;
            window.__veltoPwHooked = true;
            var lastFocusNotify = 0;
            function allRoots() {
                var roots = [document];
                try {
                    var queue = [document];
                    while (queue.length > 0) {
                        var root = queue.shift();
                        var els = root.querySelectorAll ? root.querySelectorAll('*') : [];
                        for (var i = 0; i < els.length; i++) {
                            var el = els[i];
                            if (el.shadowRoot) {
                                roots.push(el.shadowRoot);
                                queue.push(el.shadowRoot);
                            }
                            if (el.tagName === 'IFRAME') {
                                try {
                                    if (el.contentDocument) {
                                        roots.push(el.contentDocument);
                                        queue.push(el.contentDocument);
                                    }
                                } catch (e) {}
                            }
                        }
                    }
                } catch (e) {}
                return roots;
            }
            function queryAllDeep(selector) {
                var out = [];
                var roots = allRoots();
                for (var i = 0; i < roots.length; i++) {
                    try {
                        var list = roots[i].querySelectorAll(selector);
                        for (var j = 0; j < list.length; j++) out.push(list[j]);
                    } catch (e) {}
                }
                return out;
            }
            function isUsernameField(el) {
                if (!el || el.tagName !== 'INPUT') return false;
                var t = (el.type || 'text').toLowerCase();
                if (t === 'password' || t === 'hidden' || t === 'submit' || t === 'button' || t === 'checkbox' || t === 'radio') return false;
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                if (ac === 'username' || ac === 'email' || ac === 'tel') return true;
                if (t === 'email' || t === 'tel' || (el.getAttribute('inputmode') || '').toLowerCase() === 'email') return true;
                var hint = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                return /user|email|e-mail|login|account|identifier|phone|mobile|uid|uname|handle/.test(hint);
            }
            function isLoginField(el) {
                if (!el || el.tagName !== 'INPUT') return false;
                var t = (el.type || '').toLowerCase();
                if (t === 'password') return true;
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                if (ac === 'current-password' || ac === 'new-password') return true;
                return isUsernameField(el);
            }
            function rememberUsername(el) {
                try {
                    if (!isUsernameField(el)) return;
                    var v = (el.value || '').trim();
                    if (v.length > 0 && v.length < 320) {
                        sessionStorage.setItem('__velto_last_user', v);
                    }
                } catch (e) {}
            }
            function pickBestUserValue(root) {
                var selector = 'input[autocomplete="username"], input[autocomplete="email"], input[type="email"], input[inputmode="email"], input[name*="email" i], input[name*="user" i], input[name*="login" i], input[name*="identifier" i], input[id*="email" i], input[id*="user" i], input[id*="identifier" i], input[type="text"], input:not([type])';
                var candidates = [];
                try {
                    if (root && root.querySelectorAll) {
                        var scoped = root.querySelectorAll(selector);
                        for (var i = 0; i < scoped.length; i++) candidates.push(scoped[i]);
                    }
                } catch (e) {}
                candidates = candidates.concat(queryAllDeep(selector));
                for (var k = 0; k < candidates.length; k++) {
                    var c = candidates[k];
                    var ct = (c.type || 'text').toLowerCase();
                    if (ct === 'password' || ct === 'hidden' || ct === 'search') continue;
                    var val = (c.value || '').trim();
                    if (val.length > 0) return val;
                }
                try {
                    return (sessionStorage.getItem('__velto_last_user') || '').trim();
                } catch (e) {}
                return '';
            }
            function captureFromContainer(root) {
                try {
                    var passInput = root && root.querySelector ? root.querySelector('input[type="password"]') : null;
                    if (!passInput) {
                        var passes = queryAllDeep('input[type="password"]');
                        for (var i = 0; i < passes.length; i++) {
                            if (passes[i].value) { passInput = passes[i]; break; }
                        }
                    }
                    if (!passInput || !passInput.value) return;
                    var userVal = pickBestUserValue(root);
                    if (window.VeltoBridge && typeof window.VeltoBridge.onLoginSubmitted === 'function') {
                        window.VeltoBridge.onLoginSubmitted(userVal, passInput.value, location.href);
                    }
                } catch (e) {}
            }
            document.addEventListener('input', function(ev) {
                rememberUsername(ev && ev.target);
            }, true);
            document.addEventListener('change', function(ev) {
                rememberUsername(ev && ev.target);
            }, true);
            document.addEventListener('blur', function(ev) {
                rememberUsername(ev && ev.target);
            }, true);
            document.addEventListener('focusin', function(ev) {
                try {
                    var el = ev && ev.target;
                    if (!isLoginField(el)) return;
                    var now = Date.now();
                    if (now - lastFocusNotify < 250) return;
                    lastFocusNotify = now;
                    var isPass = ((el.type || '').toLowerCase() === 'password');
                    if (window.VeltoBridge && typeof window.VeltoBridge.onLoginFieldFocused === 'function') {
                        window.VeltoBridge.onLoginFieldFocused(location.href, isPass);
                    }
                } catch (e) {}
            }, true);
            document.addEventListener('submit', function(ev) {
                var target = ev && ev.target;
                if (target) {
                    var inputs = target.querySelectorAll ? target.querySelectorAll('input') : [];
                    for (var i = 0; i < inputs.length; i++) rememberUsername(inputs[i]);
                    captureFromContainer(target);
                }
            }, true);
            document.addEventListener('click', function(ev) {
                var allInputs = queryAllDeep('input');
                for (var i = 0; i < allInputs.length; i++) rememberUsername(allInputs[i]);
                var el = ev.target && ev.target.closest ? ev.target.closest('button, input[type="submit"], [role="button"]') : null;
                if (el) {
                    captureFromContainer(el.form || document);
                }
            }, true);
        })();
    """

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreate(
        context: Context,
        tabId: String,
        initialUrl: String,
        savedBundle: Bundle?,
        isIncognito: Boolean,
        isDesktopSite: Boolean,
        zoomPercent: Int,
        extensionFlagsProvider: () -> WebExtensionFlags,
        onMetadataUpdate: (title: String?, isLoading: Boolean, currentUrl: String?, progress: Int) -> Unit,
        onTrackerBlocked: (category: ShieldBlockCategory, host: String, bytesSaved: Long) -> Unit,
        onStartDownload: (url: String, fileName: String, mimeType: String) -> Unit,
        onCredentialsCaptured: (url: String, username: String, password: String) -> Unit = { _, _, _ -> },
        onLoginFieldFocused: (url: String, isPasswordField: Boolean) -> Unit = { _, _ -> }
    ): WebView {
        val existing = pool[tabId]
        if (existing != null) {
            applySettingsIfChanged(existing, isDesktopSite, zoomPercent, extensionFlagsProvider())
            if (initialUrl.startsWith("http") && existing.url != initialUrl && !existing.canGoBack()) {
                existing.loadUrl(initialUrl)
            }
            return existing
        }

        val appContext = context.applicationContext
        val webView = WebView(appContext).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = !isIncognito
                databaseEnabled = !isIncognito
                loadsImagesAutomatically = true
                cacheMode = if (isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                @Suppress("DEPRECATION")
                setRenderPriority(WebSettings.RenderPriority.HIGH)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    offscreenPreRaster = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
            }

            if (cachedDefaultUa == null) {
                cachedDefaultUa = settings.userAgentString
                    ?: WebSettings.getDefaultUserAgent(appContext)
            }

            if (!isIncognito) {
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onLoginSubmitted(username: String?, password: String?, pageUrl: String?) {
                            val pw = password.orEmpty()
                            if (pw.isNotEmpty()) {
                                onCredentialsCaptured(
                                    pageUrl.orEmpty(),
                                    username.orEmpty(),
                                    pw
                                )
                            }
                        }

                        @JavascriptInterface
                        fun onLoginFieldFocused(pageUrl: String?, isPasswordField: Boolean) {
                            onLoginFieldFocused(pageUrl.orEmpty(), isPasswordField)
                        }
                    },
                    "VeltoBridge"
                )
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val flags = extensionFlagsProvider()
                    val uri = request?.url
                    val host = uri?.host?.lowercase()?.removePrefix("www.").orEmpty()
                    val fullUrl = uri?.toString()?.lowercase().orEmpty()

                    val decision = evaluateRequest(host, fullUrl, flags.adBlockEnabled, flags.youtubeAdBlockEnabled)
                    if (decision.blocked) {
                        onTrackerBlocked(decision.category, decision.matchedHost, decision.bytesSaved)
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(emptyResponseBytes)
                        )
                    }

                    val activeProxy = VpnManager.activeHttpProxy()
                    val scheme = uri?.scheme?.lowercase().orEmpty()
                    if (activeProxy != null &&
                        request != null &&
                        request.method.equals("GET", ignoreCase = true) &&
                        (scheme == "http" || scheme == "https") &&
                        !request.requestHeaders.containsKey("Range")
                    ) {
                        fetchViaVpnProxy(uri.toString(), request, activeProxy, isIncognito)?.let {
                            return it
                        }
                    }

                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    onMetadataUpdate(view?.title, true, url, 15)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view != null) {
                        injectAllActiveScripts(view, url.orEmpty(), isIncognito, extensionFlagsProvider())
                    }
                    onMetadataUpdate(view?.title, false, url, 100)
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    onMetadataUpdate(view?.title, newProgress < 100, view?.url, newProgress)
                }
            }

            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                onStartDownload(url, guessedName, mimeType ?: "*/*")
            })

            applySettingsIfChanged(this, isDesktopSite, zoomPercent, extensionFlagsProvider())

            val restored = savedBundle != null && restoreState(savedBundle) != null
            if (!restored && initialUrl.startsWith("http")) {
                loadUrl(initialUrl)
            }
        }

        pool[tabId] = webView
        return webView
    }

    private fun injectAllActiveScripts(
        webView: WebView,
        pageUrl: String,
        isIncognito: Boolean,
        flags: WebExtensionFlags
    ) {
        if (!isIncognito) {
            webView.evaluateJavascript(PASSWORD_CAPTURE_JS, null)
        }
        if (flags.youtubeAdBlockEnabled || flags.sponsorBlockEnabled) {
            webView.evaluateJavascript(YOUTUBE_AD_SPONSOR_JS, null)
        }
        if (flags.darkReaderEnabled) {
            webView.evaluateJavascript(DARK_READER_JS, null)
        }
        if (flags.amoledWebEnabled) {
            webView.evaluateJavascript(AMOLED_WEB_JS, null)
        }
        if (flags.cookieHiderEnabled) {
            webView.evaluateJavascript(COOKIE_HIDER_JS, null)
        }
        if (flags.readerFocusEnabled) {
            webView.evaluateJavascript(READER_FOCUS_JS, null)
        }
        if (flags.videoBoostEnabled) {
            webView.evaluateJavascript(VIDEO_BOOST_JS, null)
        }
        injectCustomExtensions(webView, pageUrl, flags.customExtensions)
    }

    private fun injectCustomExtensions(
        webView: WebView,
        pageUrl: String,
        customExtensions: List<ExtensionItem>
    ) {
        customExtensions.forEach { ext ->
            if (ext.isEnabled && ChromeExtensionImporter.matchesUrlPattern(pageUrl, ext.urlPattern)) {
                if (ext.customCss.isNotBlank()) {
                    val cssJson = JSONObject.quote(ext.customCss)
                    val idJson = JSONObject.quote("velto-custom-css-${ext.id}")
                    webView.evaluateJavascript(
                        """
                        (function() {
                            var sid = $idJson;
                            var el = document.getElementById(sid);
                            if (!el) {
                                el = document.createElement('style');
                                el.id = sid;
                                (document.head || document.documentElement).appendChild(el);
                            }
                            el.textContent = $cssJson;
                        })();
                        """.trimIndent(),
                        null
                    )
                }
                if (ext.customJs.isNotBlank()) {
                    webView.evaluateJavascript("try { ${ext.customJs} } catch (e) { console.warn('Velto ext error:', e); }", null)
                }
            }
        }
    }

    fun applySettingsIfChanged(
        webView: WebView,
        isDesktopSite: Boolean,
        zoomPercent: Int,
        extensions: WebExtensionFlags
    ) {
        val nextConfig = AppliedConfig(isDesktopSite, zoomPercent, extensions)
        val prevConfig = synchronized(appliedConfigs) { appliedConfigs[webView] }
        if (prevConfig == nextConfig) return

        if (prevConfig == null || prevConfig.zoomPercent != zoomPercent) {
            if (webView.settings.textZoom != zoomPercent) {
                webView.settings.textZoom = zoomPercent
            }
        }

        if (prevConfig == null || prevConfig.isDesktopSite != isDesktopSite) {
            val targetUa = if (isDesktopSite) {
                DESKTOP_USER_AGENT
            } else {
                cachedDefaultUa ?: WebSettings.getDefaultUserAgent(webView.context).also {
                    cachedDefaultUa = it
                }
            }
            if (webView.settings.userAgentString != targetUa) {
                webView.settings.userAgentString = targetUa
            }
        }

        if (prevConfig != null && prevConfig.extensions != extensions) {
            if (prevConfig.extensions.darkReaderEnabled != extensions.darkReaderEnabled) {
                webView.evaluateJavascript(if (extensions.darkReaderEnabled) DARK_READER_JS else REMOVE_DARK_READER_JS, null)
            }
            if (prevConfig.extensions.amoledWebEnabled != extensions.amoledWebEnabled) {
                webView.evaluateJavascript(if (extensions.amoledWebEnabled) AMOLED_WEB_JS else REMOVE_AMOLED_WEB_JS, null)
            }
            if (prevConfig.extensions.cookieHiderEnabled != extensions.cookieHiderEnabled) {
                webView.evaluateJavascript(if (extensions.cookieHiderEnabled) COOKIE_HIDER_JS else REMOVE_COOKIE_HIDER_JS, null)
            }
            if (prevConfig.extensions.readerFocusEnabled != extensions.readerFocusEnabled) {
                webView.evaluateJavascript(if (extensions.readerFocusEnabled) READER_FOCUS_JS else REMOVE_READER_FOCUS_JS, null)
            }
            if (prevConfig.extensions.videoBoostEnabled != extensions.videoBoostEnabled) {
                webView.evaluateJavascript(if (extensions.videoBoostEnabled) VIDEO_BOOST_JS else REMOVE_VIDEO_BOOST_JS, null)
            }
            if ((extensions.youtubeAdBlockEnabled || extensions.sponsorBlockEnabled) &&
                (!prevConfig.extensions.youtubeAdBlockEnabled && !prevConfig.extensions.sponsorBlockEnabled)
            ) {
                webView.evaluateJavascript(YOUTUBE_AD_SPONSOR_JS, null)
            }
            if (prevConfig.extensions.customExtensions != extensions.customExtensions) {
                injectCustomExtensions(webView, webView.url.orEmpty(), extensions.customExtensions)
            }
        }

        synchronized(appliedConfigs) {
            appliedConfigs[webView] = nextConfig
        }
    }

    fun findInPage(
        tabId: String,
        query: String,
        onMatchResult: (activeMatchOrdinal: Int, totalMatches: Int) -> Unit
    ) {
        val wv = pool[tabId] ?: return
        wv.setFindListener { activeOrdinal, numberOfMatches, isDoneCounting ->
            if (isDoneCounting) {
                onMatchResult(if (numberOfMatches > 0) activeOrdinal + 1 else 0, numberOfMatches)
            }
        }
        if (query.isBlank()) {
            wv.clearMatches()
            onMatchResult(0, 0)
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        pool[tabId]?.findNext(forward)
    }

    fun clearFindMatches(tabId: String) {
        pool[tabId]?.clearMatches()
    }

    fun autofillCredentials(tabId: String, username: String, password: String): Boolean {
        val wv = pool[tabId] ?: return false
        val userJson = JSONObject.quote(username)
        val passJson = JSONObject.quote(password)
        val js = """
            (function() {
                function queryAllDeep(selector) {
                    var out = [];
                    var queue = [document];
                    while (queue.length > 0) {
                        var root = queue.shift();
                        try {
                            var matched = root.querySelectorAll(selector);
                            for (var i = 0; i < matched.length; i++) out.push(matched[i]);
                            var all = root.querySelectorAll('*');
                            for (var j = 0; j < all.length; j++) {
                                if (all[j].shadowRoot) queue.push(all[j].shadowRoot);
                                if (all[j].tagName === 'IFRAME') {
                                    try { if (all[j].contentDocument) queue.push(all[j].contentDocument); } catch (e) {}
                                }
                            }
                        } catch (e) {}
                    }
                    return out;
                }
                function isUsable(el) {
                    if (!el || el.disabled || el.readOnly) return false;
                    var t = (el.type || 'text').toLowerCase();
                    return t !== 'hidden' && t !== 'submit' && t !== 'button' && t !== 'checkbox' && t !== 'radio';
                }
                function pickVisible(selectors) {
                    var list = queryAllDeep(selectors);
                    var fallback = null;
                    for (var i = 0; i < list.length; i++) {
                        var el = list[i];
                        if (!isUsable(el)) continue;
                        if (!fallback) fallback = el;
                        var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                        if (el.offsetParent !== null || (rect && rect.width > 0 && rect.height > 0)) return el;
                    }
                    return fallback;
                }
                function setNativeValue(el, val) {
                    if (!el || !val) return false;
                    try { el.focus(); } catch (e) {}
                    var win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                    var proto = (win.HTMLInputElement && win.HTMLInputElement.prototype) || window.HTMLInputElement.prototype;
                    var desc = Object.getOwnPropertyDescriptor(proto, 'value');
                    var prev = el.value;
                    if (desc && desc.set) desc.set.call(el, val); else el.value = val;
                    try {
                        if (el._valueTracker && typeof el._valueTracker.setValue === 'function') {
                            el._valueTracker.setValue(prev);
                        }
                    } catch (e) {}
                    try {
                        el.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, inputType: 'insertText', data: val }));
                    } catch (e) {
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                    }
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'Enter' }));
                    el.dispatchEvent(new Event('blur', { bubbles: true }));
                    return true;
                }
                var u = pickVisible('input[autocomplete="username"], input[autocomplete="email"], input[type="email"], input[inputmode="email"], input[name*="email" i], input[name*="user" i], input[name*="login" i], input[name*="identifier" i], input[id*="email" i], input[id*="user" i], input[id*="identifier" i], input[aria-label*="email" i], input[aria-label*="user" i], input[placeholder*="email" i], input[placeholder*="user" i], input[type="text"], input:not([type])');
                var p = pickVisible('input[type="password"], input[autocomplete="current-password"], input[autocomplete="new-password"]');
                var filledUser = setNativeValue(u, $userJson);
                if ($userJson) {
                    try { sessionStorage.setItem('__velto_last_user', $userJson); } catch (e) {}
                }
                var filledPass = setNativeValue(p, $passJson);
                return filledUser || filledPass;
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
        return true
    }

    fun printOrSavePdf(tabId: String, context: Context, title: String): Boolean {
        val wv = pool[tabId] ?: return false
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val jobName = title.ifBlank { "Velto Page" }
        val adapter = wv.createPrintDocumentAdapter(jobName)
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        return true
    }

    fun saveTabState(tabId: String): Bundle? {
        val wv = pool[tabId] ?: return null
        return Bundle().also { wv.saveState(it) }
    }

    fun canGoBack(tabId: String): Boolean = pool[tabId]?.canGoBack() == true

    fun goBack(tabId: String): Boolean {
        val wv = pool[tabId] ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else false
    }

    fun canGoForward(tabId: String): Boolean = pool[tabId]?.canGoForward() == true

    fun goForward(tabId: String): Boolean {
        val wv = pool[tabId] ?: return false
        return if (wv.canGoForward()) {
            wv.goForward()
            true
        } else false
    }

    fun reloadOrLoad(tabId: String, fallbackUrl: String) {
        val wv = pool[tabId] ?: return
        wv.stopLoading()
        if (wv.url.isNullOrBlank()) {
            if (fallbackUrl.startsWith("http", ignoreCase = true)) {
                wv.loadUrl(fallbackUrl)
            }
        } else {
            wv.reload()
        }
    }

    fun stopLoading(tabId: String) {
        pool[tabId]?.stopLoading()
    }

    fun loadUrl(tabId: String, url: String) {
        pool[tabId]?.loadUrl(url)
    }

    fun destroyTab(tabId: String) {
        pool.remove(tabId)?.apply {
            synchronized(appliedConfigs) {
                appliedConfigs.remove(this)
            }
            stopLoading()
            clearHistory()
            destroy()
        }
    }

    private fun evaluateRequest(
        host: String,
        fullUrl: String,
        adBlockEnabled: Boolean,
        youtubeBlockerActive: Boolean
    ): RequestBlockDecision {
        if (!adBlockEnabled && !youtubeBlockerActive) return RequestBlockDecision(false)

        if (host.isNotEmpty() && (adBlockEnabled || youtubeBlockerActive)) {
            findMatchingHost(host, youtubeAdHosts)?.let { matched ->
                return RequestBlockDecision(true, ShieldBlockCategory.YOUTUBE_AD, matched, 420_000L)
            }
        }

        if (youtubeBlockerActive) {
            if (host.contains("youtube.com") || host.contains("youtu.be")) {
                if (fullUrl.contains("/pagead/") ||
                    fullUrl.contains("/api/stats/ads") ||
                    fullUrl.contains("/ptracking") ||
                    fullUrl.contains("/get_midroll_") ||
                    fullUrl.contains("/pcs/activeview") ||
                    fullUrl.contains("youtubei/v1/player/ad_break")
                ) {
                    return RequestBlockDecision(true, ShieldBlockCategory.YOUTUBE_AD, host.ifBlank { "youtube.com" }, 420_000L)
                }
            }
            if (host.contains("googlevideo.com") &&
                (fullUrl.contains("&oad=") || fullUrl.contains("&ctier=l") || fullUrl.contains("adformat="))
            ) {
                return RequestBlockDecision(true, ShieldBlockCategory.YOUTUBE_AD, "googlevideo.com", 480_000L)
            }
        }

        if (adBlockEnabled && host.isNotEmpty()) {
            findMatchingHost(host, adHosts)?.let { matched ->
                return RequestBlockDecision(true, ShieldBlockCategory.AD, matched, 85_000L)
            }
            findMatchingHost(host, trackerHosts)?.let { matched ->
                return RequestBlockDecision(true, ShieldBlockCategory.TRACKER, matched, 28_000L)
            }
        }

        return RequestBlockDecision(false)
    }

    private fun findMatchingHost(host: String, set: HashSet<String>): String? {
        if (set.contains(host)) return host
        var dotIdx = host.indexOf('.')
        while (dotIdx >= 0 && dotIdx + 1 < host.length) {
            val parent = host.substring(dotIdx + 1)
            if (set.contains(parent)) return parent
            dotIdx = host.indexOf('.', dotIdx + 1)
        }
        return null
    }

    private fun fetchViaVpnProxy(
        targetUrl: String,
        request: WebResourceRequest,
        proxy: Proxy,
        isIncognito: Boolean
    ): WebResourceResponse? {
        return try {
            val conn = (URL(targetUrl).openConnection(proxy) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7_500
                readTimeout = 10_000
                instanceFollowRedirects = true
            }
            request.requestHeaders.forEach { (key, value) ->
                if (!key.equals("Accept-Encoding", ignoreCase = true) &&
                    !key.equals("Host", ignoreCase = true)
                ) {
                    conn.setRequestProperty(key, value)
                }
            }
            if (!isIncognito) {
                runCatching { CookieManager.getInstance()?.getCookie(targetUrl) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { cookie ->
                        if (conn.getRequestProperty("Cookie").isNullOrBlank()) {
                            conn.setRequestProperty("Cookie", cookie)
                        }
                    }
            }

            val statusCode = conn.responseCode.takeIf { it in 100..599 } ?: 200
            val reason = conn.responseMessage?.takeIf { it.isNotBlank() } ?: "OK"
            val rawContentType = conn.contentType ?: "text/html"
            val mimeType = rawContentType.substringBefore(';').trim().ifBlank { "text/html" }
            val charset = rawContentType
                .substringAfter("charset=", "")
                .substringBefore(';')
                .trim()
                .ifBlank { "utf-8" }

            val responseHeaders = linkedMapOf<String, String>()
            val cookieMgr = if (!isIncognito) runCatching { CookieManager.getInstance() }.getOrNull() else null
            conn.headerFields?.forEach { (headerName, values) ->
                if (headerName != null && !values.isNullOrEmpty()) {
                    if (headerName.equals("Set-Cookie", ignoreCase = true)) {
                        values.forEach { setCookie ->
                            runCatching { cookieMgr?.setCookie(targetUrl, setCookie) }
                        }
                    } else if (!headerName.equals("Content-Encoding", ignoreCase = true) &&
                        !headerName.equals("Transfer-Encoding", ignoreCase = true) &&
                        !headerName.equals("Content-Length", ignoreCase = true)
                    ) {
                        responseHeaders[headerName] = values.last()
                    }
                }
            }

            val rawStream = if (statusCode >= 400) (conn.errorStream ?: conn.inputStream) else conn.inputStream
            val managedStream = object : FilterInputStream(rawStream) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        runCatching { conn.disconnect() }
                    }
                }
            }

            WebResourceResponse(mimeType, charset, statusCode, reason, responseHeaders, managedStream)
        } catch (_: Exception) {
            null
        }
    }
}
