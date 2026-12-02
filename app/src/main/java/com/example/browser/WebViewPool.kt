package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

object WebViewPool {

    private data class AppliedConfig(
        val isDesktopSite: Boolean,
        val zoomPercent: Int,
        val darkReader: Boolean
    )

    private val pool = ConcurrentHashMap<String, WebView>()
    private val appliedConfigs = WeakHashMap<WebView, AppliedConfig>()
    @Volatile
    private var cachedDefaultUa: String? = null

    private val emptyResponseBytes = ByteArray(0)

    private val blockedHosts = hashSetOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "google-analytics.com",
        "googletagmanager.com",
        "connect.facebook.net",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "scorecardresearch.com",
        "quantserve.com",
        "ads.yahoo.com",
        "amazon-adsystem.com",
        "adnxs.com"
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
        (function() {
            var existing = document.getElementById('velto-dark-reader-style');
            if (existing) existing.remove();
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
        adBlockEnabled: () -> Boolean,
        darkReaderEnabled: () -> Boolean,
        onMetadataUpdate: (title: String?, isLoading: Boolean, currentUrl: String?, progress: Int) -> Unit,
        onTrackerBlocked: () -> Unit,
        onStartDownload: (url: String, fileName: String, mimeType: String) -> Unit
    ): WebView {
        val existing = pool[tabId]
        if (existing != null) {
            applySettingsIfChanged(existing, isDesktopSite, zoomPercent, darkReaderEnabled())
            if (initialUrl.startsWith("http") && existing.url != initialUrl && !existing.canGoBack()) {
                existing.loadUrl(initialUrl)
            }
            return existing
        }

        val appContext = context.applicationContext
        val webView = WebView(appContext).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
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
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    offscreenPreRaster = true
                }
            }

            if (cachedDefaultUa == null) {
                cachedDefaultUa = settings.userAgentString
                    ?: WebSettings.getDefaultUserAgent(appContext)
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    if (adBlockEnabled()) {
                        val host = request?.url?.host?.lowercase()
                        if (!host.isNullOrEmpty() && isBlockedHost(host)) {
                            onTrackerBlocked()
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                ByteArrayInputStream(emptyResponseBytes)
                            )
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    onMetadataUpdate(view?.title, true, url, 15)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view != null && darkReaderEnabled()) {
                        view.evaluateJavascript(DARK_READER_JS, null)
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

            applySettingsIfChanged(this, isDesktopSite, zoomPercent, darkReaderEnabled())

            val restored = savedBundle != null && restoreState(savedBundle) != null
            if (!restored && initialUrl.startsWith("http")) {
                loadUrl(initialUrl)
            }
        }

        pool[tabId] = webView
        return webView
    }

    fun applySettingsIfChanged(
        webView: WebView,
        isDesktopSite: Boolean,
        zoomPercent: Int,
        darkReader: Boolean
    ) {
        val nextConfig = AppliedConfig(isDesktopSite, zoomPercent, darkReader)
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

        if (prevConfig != null && prevConfig.darkReader != darkReader) {
            val js = if (darkReader) DARK_READER_JS else REMOVE_DARK_READER_JS
            webView.evaluateJavascript(js, null)
        }

        synchronized(appliedConfigs) {
            appliedConfigs[webView] = nextConfig
        }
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

    fun reload(tabId: String) {
        pool[tabId]?.reload()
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

    private fun isBlockedHost(host: String): Boolean {
        if (blockedHosts.contains(host)) return true
        var dotIdx = host.indexOf('.')
        while (dotIdx >= 0 && dotIdx + 1 < host.length) {
            val parent = host.substring(dotIdx + 1)
            if (blockedHosts.contains(parent)) return true
            dotIdx = host.indexOf('.', dotIdx + 1)
        }
        return false
    }
}
