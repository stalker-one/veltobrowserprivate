package com.example.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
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
import android.net.http.SslError
import android.webkit.JavascriptInterface
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import com.example.data.PasswordVaultStore
import com.example.model.DetectedMediaItem
import com.example.model.ExtensionItem
import com.example.model.ShieldBlockCategory
import com.example.model.VeltoPageError
import com.example.model.WebAppManifestInfo
import com.example.vpn.VpnManager
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

sealed interface UrlNavigationResolution {
    data class LoadInWebView(val url: String) : UrlNavigationResolution
    data class ExternalAction(val uriString: String) : UrlNavigationResolution
    data object Block : UrlNavigationResolution
}

data class WebExtensionFlags(
    val adBlockEnabled: Boolean = true,
    val trackerShieldEnabled: Boolean = true,
    val httpsOnlyEnabled: Boolean = true,
    val youtubeAdBlockEnabled: Boolean = true,
    val sponsorBlockEnabled: Boolean = true,
    val darkReaderEnabled: Boolean = false,
    val cookieHiderEnabled: Boolean = false,
    val amoledWebEnabled: Boolean = false,
    val readerFocusEnabled: Boolean = false,
    val videoBoostEnabled: Boolean = false,
    val fakeFillEnabled: Boolean = true,
    val doNotTrackEnabled: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val safeBrowsingEnabled: Boolean = true,
    val blockPopupsEnabled: Boolean = true,
    val forceDarkWebPages: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    val readerModeActive: Boolean = false,
    val customExtensions: List<ExtensionItem> = emptyList()
)

data class PageSnapshot(
    val title: String,
    val url: String,
    val description: String,
    val wordCount: Int,
    val linkCount: Int,
    val headings: List<String>,
    val excerpt: String
)

object WebViewPool {

    private data class AppliedConfig(
        val isDesktopSite: Boolean,
        val zoomPercent: Int,
        val extensions: WebExtensionFlags
    )

    private data class TabCallbacks(
        val onFullscreenViewChanged: (View?, WebChromeClient.CustomViewCallback?) -> Unit = { _, _ -> },
        val onShowFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean = { _, _ -> false },
        val onWebPermissionRequest: (PermissionRequest) -> Unit = { it.deny() },
        val onExternalIntent: (String) -> Unit = {},
        val onContextMenuRequested: (WebHitTestInfo) -> Unit = {}
    )

    private val pool = ConcurrentHashMap<String, WebView>()
    private val contextWrappers = ConcurrentHashMap<String, MutableContextWrapper>()
    private val tabCallbacks = ConcurrentHashMap<String, TabCallbacks>()
    private val appliedConfigs = WeakHashMap<WebView, AppliedConfig>()
    private val capturedMediaByTab = ConcurrentHashMap<String, LinkedHashMap<String, DetectedMediaItem>>()
    private val mutedTabIds = ConcurrentHashMap.newKeySet<String>()
    private val mediaUrlRegex = Regex(
        """\.(mp4|m3u8|mpd|webm|mov|mkv|avi|mp3|m4a|wav|ogg|flac|aac|opus)(\?|#|$)""",
        RegexOption.IGNORE_CASE
    )

    @Volatile
    private var cachedDefaultUa: String? = null

    @Volatile
    private var warmedUp = false

    private val emptyResponseBytes = ByteArray(0)

    /**
     * Pure JVM helper resolving WebView main-frame navigation URLs so social media apps
     * (YouTube, TikTok, Facebook, Instagram, X, Reddit) never crash into unsupported-scheme errors.
     */
    fun resolveExternalOrFallbackUrl(rawUrl: String): UrlNavigationResolution {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlNavigationResolution.Block
        val lower = trimmed.lowercase(java.util.Locale.US)
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return UrlNavigationResolution.LoadInWebView(trimmed)
        }
        if (lower.startsWith("mailto:") || lower.startsWith("tel:") || lower.startsWith("sms:")) {
            return UrlNavigationResolution.ExternalAction(trimmed)
        }
        if (lower.startsWith("intent://") || lower.startsWith("intent:")) {
            val fallbackMatch = Regex("""(?:^|;)S\.browser_fallback_url=([^;]+)""")
                .find(trimmed)
                ?.groupValues
                ?.getOrNull(1)
            if (!fallbackMatch.isNullOrBlank()) {
                val decoded = runCatching {
                    URLDecoder.decode(fallbackMatch, "UTF-8")
                }.getOrDefault(fallbackMatch).trim()
                val decodedLower = decoded.lowercase(java.util.Locale.US)
                if (decodedLower.startsWith("http://") || decodedLower.startsWith("https://")) {
                    return UrlNavigationResolution.LoadInWebView(decoded)
                }
            }
            return UrlNavigationResolution.Block
        }
        return UrlNavigationResolution.Block
    }

    /**
     * Removes `; wv` and `Version/x.y` markers from Android WebView's default mobile UA so
     * Google/YouTube sign-in, TikTok, Instagram, and Facebook serve full web experiences.
     */
    fun sanitizeMobileUserAgent(rawUa: String): String {
        if (rawUa.isBlank()) return rawUa
        return rawUa
            .replace(Regex(""";\s*wv\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    /**
     * Parses and validates a Web App Manifest JSON payload against standard PWA fields.
     */
    fun parseAndValidateWebAppManifest(
        manifestJson: String,
        pageUrl: String,
        manifestUrl: String,
        fallbackName: String = ""
    ): WebAppManifestInfo {
        if (manifestJson.isBlank()) {
            return WebAppManifestInfo(
                hasManifest = manifestUrl.isNotBlank(),
                name = fallbackName,
                manifestUrl = manifestUrl,
                startUrl = pageUrl,
                isValid = false
            )
        }
        return runCatching {
            val obj = JSONObject(manifestJson)
            val name = obj.optString("name", "").trim().ifBlank { fallbackName.trim() }
            val shortName = obj.optString("short_name", "").trim()
            val displayMode = obj.optString("display", "browser").trim().lowercase(java.util.Locale.US)
            val baseUri = runCatching { URI(manifestUrl.ifBlank { pageUrl }) }.getOrNull()
            val rawStartUrl = obj.optString("start_url", "").trim()
            val resolvedStart = resolveManifestUrl(baseUri, rawStartUrl.ifBlank { pageUrl })
            val rawScope = obj.optString("scope", "").trim()
            val resolvedScope = if (rawScope.isNotBlank()) resolveManifestUrl(baseUri, rawScope) else ""
            val iconUrls = buildList {
                val iconsArr = obj.optJSONArray("icons")
                if (iconsArr != null) {
                    for (i in 0 until iconsArr.length()) {
                        val src = iconsArr.optJSONObject(i)?.optString("src", "").orEmpty().trim()
                        if (src.isNotBlank()) {
                            add(resolveManifestUrl(baseUri, src))
                        }
                    }
                }
            }
            val validDisplay = displayMode in setOf("standalone", "fullscreen", "minimal-ui", "browser", "window-controls-overlay")
            val validStart = resolvedStart.startsWith("http://", true) || resolvedStart.startsWith("https://", true)
            val isValid = validStart && validDisplay && (name.isNotBlank() || shortName.isNotBlank())
            WebAppManifestInfo(
                hasManifest = manifestUrl.isNotBlank() || rawStartUrl.isNotBlank(),
                name = name,
                shortName = shortName,
                manifestUrl = manifestUrl,
                displayMode = displayMode,
                startUrl = resolvedStart,
                scope = resolvedScope,
                iconUrls = iconUrls,
                isValid = isValid
            )
        }.getOrElse {
            WebAppManifestInfo(
                hasManifest = manifestUrl.isNotBlank(),
                name = fallbackName,
                manifestUrl = manifestUrl,
                startUrl = pageUrl,
                isValid = false
            )
        }
    }

    private fun resolveManifestUrl(base: URI?, raw: String): String {
        if (raw.isBlank()) return ""
        if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) return raw
        return runCatching {
            if (base != null) base.resolve(raw).toString() else raw
        }.getOrDefault(raw)
    }

    fun warmUp(context: Context) {
        if (warmedUp) return
        warmedUp = true
        runCatching {
            val appContext = context.applicationContext
            // Remove truncated zero-byte variations seed caches if present; defer Chromium native
            // WebView initialization to the main thread when a web tab is actually created.
            val webViewDir = java.io.File(appContext.dataDir, "app_webview")
            if (webViewDir.isDirectory) {
                listOf("variations_seed", "variations_seed_new", "variations_stamp").forEach { name ->
                    val f = java.io.File(webViewDir, name)
                    if (f.isFile && f.length() == 0L) {
                        f.delete()
                    }
                }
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

    private val malwareHosts = hashSetOf(
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "jsecoin.com",
        "minero.cc",
        "authedmine.com",
        "webminepool.com",
        "crypto-loot.com",
        "malware.testing.google.test",
        "testsafebrowsing.appspot.com",
        "ianfette.org",
        "amtso.org"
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

    private const val FORCE_DARK_CSS_JS = """
        (function() {
            var id = 'velto-force-dark-style';
            if (!document.getElementById(id)) {
                var style = document.createElement('style');
                style.id = id;
                style.textContent = ':root { color-scheme: dark !important; } html { filter: invert(0.90) hue-rotate(180deg) !important; background: #111827 !important; } img, video, picture, canvas, iframe, svg { filter: invert(1) hue-rotate(180deg) !important; }';
                (document.head || document.documentElement).appendChild(style);
            }
        })();
    """

    private const val REMOVE_FORCE_DARK_CSS_JS = """
        (function() { var el = document.getElementById('velto-force-dark-style'); if (el) el.remove(); })();
    """

    private const val READER_MODE_OVERLAY_JS = """
        (function() {
            var id = 'velto-reader-overlay';
            var existing = document.getElementById(id);
            if (existing) existing.remove();
            var source = document.querySelector('article') || document.querySelector('main') || document.querySelector('[role="main"]') || document.body;
            var title = (document.querySelector('h1') && document.querySelector('h1').innerText) || document.title || 'Article';
            var blocks = source ? source.querySelectorAll('h1,h2,h3,p,li,blockquote') : [];
            var htmlParts = [];
            var seen = {};
            for (var i = 0; i < blocks.length; i++) {
                var el = blocks[i];
                var txt = (el.innerText || '').trim();
                if (txt.length < 25 && el.tagName.toLowerCase() === 'p') continue;
                if (!txt || seen[txt]) continue;
                seen[txt] = true;
                var tag = el.tagName.toLowerCase();
                var safe = txt.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
                if (tag === 'h1' || tag === 'h2' || tag === 'h3') {
                    htmlParts.push('<' + tag + ' style="margin:22px 0 10px;line-height:1.3;color:#f8fafc;">' + safe + '</' + tag + '>');
                } else if (tag === 'blockquote') {
                    htmlParts.push('<blockquote style="margin:16px 0;padding:8px 16px;border-left:3px solid #60a5fa;color:#cbd5e1;background:#1e293b;border-radius:6px;">' + safe + '</blockquote>');
                } else {
                    htmlParts.push('<p style="margin:0 0 16px;line-height:1.72;font-size:18px;color:#e2e8f0;">' + safe + '</p>');
                }
            }
            if (htmlParts.length === 0) {
                var raw = ((document.body && document.body.innerText) || '').trim().slice(0, 6000);
                htmlParts.push('<p style="line-height:1.72;font-size:18px;color:#e2e8f0;white-space:pre-line;">' + raw.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;') + '</p>');
            }
            var overlay = document.createElement('div');
            overlay.id = id;
            overlay.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#0f172a;color:#e2e8f0;overflow-y:auto;padding:20px 20px 80px;font-family:Georgia,serif;';
            var safeTitle = title.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
            overlay.innerHTML = '<div style="max-width:720px;margin:0 auto;">' +
                '<div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:20px;font-family:system-ui,sans-serif;">' +
                '<span style="font-size:12px;letter-spacing:0.08em;text-transform:uppercase;color:#93c5fd;font-weight:600;">Reader Mode</span>' +
                '<button id="velto-reader-close" style="background:#1e293b;color:#f8fafc;border:1px solid #334155;border-radius:20px;padding:8px 16px;font-size:14px;cursor:pointer;">Exit Reader</button>' +
                '</div>' +
                '<h1 style="font-size:28px;line-height:1.25;margin:0 0 24px;color:#ffffff;">' + safeTitle + '</h1>' +
                htmlParts.join('') +
                '</div>';
            document.documentElement.appendChild(overlay);
            document.getElementById('velto-reader-close').addEventListener('click', function() { overlay.remove(); });
        })();
    """

    private const val REMOVE_READER_MODE_OVERLAY_JS = """
        (function() { var el = document.getElementById('velto-reader-overlay'); if (el) el.remove(); })();
    """

    private const val MEDIA_SNIFFER_JS = """
        (function() {
            var seen = {};
            var results = [];
            var mediaExt = /\.(mp4|m3u8|mpd|webm|mov|mkv|avi|mp3|m4a|wav|ogg|flac|aac|opus)(\?|#|$)/i;
            var hasVideoPlayback = false;
            var activePageTitle = (document.title || 'Media').replace(/\s+-\s+YouTube$/i, '').trim().slice(0, 60);
            function normalizeVideoPlayback(u) {
                try {
                    var parsed = new URL(u);
                    if (parsed.hostname.indexOf('googlevideo.com') === -1 || parsed.pathname.indexOf('/videoplayback') === -1) return null;
                    var qp = parsed.searchParams;
                    if (qp.get('oad') || qp.get('adformat') || qp.get('ctier') === 'l') return 'AD';
                    var itag = qp.get('itag') || '';
                    var mime = qp.get('mime') || 'video/mp4';
                    var key = 'gv_' + itag + '_' + mime;
                    ['range', 'rn', 'rbuf', 'ump', 'srfvp', 'sq'].forEach(function(k) { qp.delete(k); });
                    return { key: key, url: parsed.toString(), itag: itag, mime: mime };
                } catch (e) { return null; }
            }
            function itagLabel(itag, mime) {
                var map = {
                    '18': '360p MP4', '22': '720p HD MP4', '37': '1080p MP4',
                    '137': '1080p Video', '136': '720p Video', '135': '480p Video', '134': '360p Video', '160': '144p Video',
                    '248': '1080p WebM', '247': '720p WebM', '244': '480p WebM', '243': '360p WebM',
                    '140': 'Audio M4A', '141': 'HQ Audio M4A', '251': 'Audio Opus', '250': 'Audio Opus', '249': 'Audio Opus'
                };
                if (map[itag]) return map[itag];
                return mime.indexOf('audio') !== -1 ? 'Audio Stream' : 'Video Stream';
            }
            function classify(url, hintType) {
                var u = (url || '').toLowerCase();
                if (u.indexOf('.m3u8') !== -1) return { mediaType: 'Stream', mimeType: 'application/x-mpegURL' };
                if (u.indexOf('.mpd') !== -1) return { mediaType: 'Stream', mimeType: 'application/dash+xml' };
                if (u.indexOf('.mp3') !== -1) return { mediaType: 'Audio', mimeType: 'audio/mpeg' };
                if (u.indexOf('.m4a') !== -1 || u.indexOf('.aac') !== -1) return { mediaType: 'Audio', mimeType: 'audio/mp4' };
                if (u.indexOf('.wav') !== -1) return { mediaType: 'Audio', mimeType: 'audio/wav' };
                if (u.indexOf('.ogg') !== -1 || u.indexOf('.opus') !== -1) return { mediaType: 'Audio', mimeType: 'audio/ogg' };
                if (u.indexOf('.flac') !== -1) return { mediaType: 'Audio', mimeType: 'audio/flac' };
                if (u.indexOf('.webm') !== -1) return { mediaType: hintType === 'audio' ? 'Audio' : 'Video', mimeType: hintType === 'audio' ? 'audio/webm' : 'video/webm' };
                if (u.indexOf('.mov') !== -1) return { mediaType: 'Video', mimeType: 'video/quicktime' };
                if (u.indexOf('.mp4') !== -1 || hintType === 'video') return { mediaType: 'Video', mimeType: 'video/mp4' };
                if (hintType === 'audio') return { mediaType: 'Audio', mimeType: 'audio/mpeg' };
                return { mediaType: 'Video', mimeType: 'video/mp4' };
            }
            function addItem(rawUrl, sourceLabel, hintType, customName, customMime) {
                if (!rawUrl || rawUrl.indexOf('data:') === 0) return;
                if (rawUrl.indexOf('blob:') === 0) { hasVideoPlayback = true; return; }
                var abs = rawUrl;
                try { abs = new URL(rawUrl, location.href).href; } catch (e) { return; }
                if (abs.indexOf('http://') !== 0 && abs.indexOf('https://') !== 0) return;
                var gv = normalizeVideoPlayback(abs);
                if (gv === 'AD') return;
                if (gv) {
                    if (seen[gv.key]) return;
                    seen[gv.key] = true;
                    var isAud = gv.mime.indexOf('audio') !== -1 || gv.itag === '140' || gv.itag === '141' || gv.itag === '251' || gv.itag === '250' || gv.itag === '249';
                    var ext = isAud ? '.m4a' : (gv.mime.indexOf('webm') !== -1 ? '.webm' : '.mp4');
                    var lbl = itagLabel(gv.itag, gv.mime);
                    results.push({
                        url: gv.url,
                        fileName: (activePageTitle.replace(/[^\w\s-]/g, '').trim() || 'video') + '_' + lbl.replace(/\s+/g, '_') + ext,
                        mediaType: isAud ? 'Audio' : 'Video',
                        mimeType: gv.mime,
                        sourceLabel: 'YouTube · ' + lbl
                    });
                    return;
                }
                if (seen[abs]) return;
                seen[abs] = true;
                var c = classify(abs, hintType);
                var name = customName || 'media_file';
                if (!customName) {
                    try {
                        var seg = new URL(abs).pathname.split('/').pop();
                        if (seg) name = decodeURIComponent(seg);
                    } catch (e) {}
                }
                if (name.indexOf('.') === -1) {
                    name += c.mediaType === 'Audio' ? '.mp3' : (c.mediaType === 'Stream' ? '.m3u8' : '.mp4');
                }
                results.push({ url: abs, fileName: name.slice(0, 96), mediaType: c.mediaType, mimeType: customMime || c.mimeType, sourceLabel: sourceLabel });
            }
            var videos = document.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
                var v = videos[i];
                if (v.currentSrc || v.src || v.readyState > 0) hasVideoPlayback = true;
                if (v.currentSrc) addItem(v.currentSrc, 'Video Player', 'video');
                if (v.src) addItem(v.src, 'Video Tag', 'video');
                var vs = v.querySelectorAll('source');
                for (var j = 0; j < vs.length; j++) addItem(vs[j].src, 'Video Source', 'video');
            }
            var audios = document.querySelectorAll('audio');
            for (var k = 0; k < audios.length; k++) {
                var a = audios[k];
                if (a.currentSrc) addItem(a.currentSrc, 'Audio Player', 'audio');
                if (a.src) addItem(a.src, 'Audio Tag', 'audio');
                var as = a.querySelectorAll('source');
                for (var m = 0; m < as.length; m++) addItem(as[m].src, 'Audio Source', 'audio');
            }
            // YouTube progressive streamingData check
            try {
                var ytResp = window.ytInitialPlayerResponse || (document.querySelector('#movie_player') && document.querySelector('#movie_player').getPlayerResponse && document.querySelector('#movie_player').getPlayerResponse());
                if (ytResp && ytResp.streamingData) {
                    var allFmts = (ytResp.streamingData.formats || []).concat(ytResp.streamingData.adaptiveFormats || []);
                    for (var f = 0; f < allFmts.length; f++) {
                        var fmt = allFmts[f];
                        if (fmt && fmt.url) {
                            var fMime = (fmt.mimeType || 'video/mp4').split(';')[0];
                            var fLabel = fmt.qualityLabel || (fMime.indexOf('audio') !== -1 ? 'Audio' : 'Video');
                            var fExt = fMime.indexOf('audio') !== -1 ? '.m4a' : (fMime.indexOf('webm') !== -1 ? '.webm' : '.mp4');
                            addItem(fmt.url, 'YouTube · ' + fLabel, fMime.indexOf('audio') !== -1 ? 'audio' : 'video', activePageTitle + '_' + fLabel + fExt, fMime);
                        }
                    }
                }
            } catch (e) {}
            // OpenGraph / JSON-LD meta media
            try {
                var metas = document.querySelectorAll('meta[property="og:video"], meta[property="og:video:url"], meta[property="og:video:secure_url"], meta[property="og:audio"]');
                for (var mi = 0; mi < metas.length; mi++) {
                    var mc = metas[mi].getAttribute('content') || '';
                    if (mc && mediaExt.test(mc)) addItem(mc, 'Meta Media', metas[mi].getAttribute('property').indexOf('audio') !== -1 ? 'audio' : 'video');
                }
                var lds = document.querySelectorAll('script[type="application/ld+json"]');
                for (var li = 0; li < lds.length; li++) {
                    var parsed = JSON.parse(lds[li].textContent || '{}');
                    if (parsed && parsed.contentUrl) addItem(parsed.contentUrl, 'Structured Media', 'video');
                }
            } catch (e) {}
            var links = document.querySelectorAll('a[href]');
            for (var n = 0; n < links.length; n++) {
                var href = links[n].getAttribute('href') || '';
                if (mediaExt.test(href)) addItem(href, 'Page Link', '');
            }
            if (window.performance && performance.getEntriesByType) {
                var entries = performance.getEntriesByType('resource') || [];
                for (var r = 0; r < entries.length; r++) {
                    var e = entries[r];
                    if (e && e.name && (e.initiatorType === 'video' || e.initiatorType === 'audio' || mediaExt.test(e.name) || e.name.indexOf('googlevideo.com/videoplayback') !== -1)) {
                        addItem(e.name, 'Network Stream', e.initiatorType === 'audio' ? 'audio' : 'video');
                    }
                }
            }
            // Fallback honesty item if a protected/MSE blob video is actively playing in player
            if (results.length === 0 && hasVideoPlayback) {
                results.push({
                    url: location.href,
                    fileName: activePageTitle + ' (Live Stream)',
                    mediaType: 'Stream',
                    mimeType: 'video/mp4',
                    sourceLabel: 'Active MSE / Blob Stream'
                });
            }
            return JSON.stringify(results.slice(0, 40));
        })();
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

    private const val FAKE_FILL_RUN_BODY_JS = """
        (function() {
            function isVis(el) {
                if (!el || el.disabled || el.readOnly) return false;
                var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                return (el.offsetParent !== null || (r && r.width > 0 && r.height > 0)) && getComputedStyle(el).visibility !== 'hidden' && getComputedStyle(el).display !== 'none';
            }
            function setNative(el, val) {
                try { el.focus({ preventScroll: true }); } catch (_) { try { el.focus(); } catch (__) {} }
                var win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                var tag = el.tagName === 'TEXTAREA' ? 'HTMLTextAreaElement' : (el.tagName === 'SELECT' ? 'HTMLSelectElement' : 'HTMLInputElement');
                var proto = (win[tag] && win[tag].prototype) || win.HTMLInputElement.prototype;
                var desc = Object.getOwnPropertyDescriptor(proto, 'value');
                var prev = el.value;
                if (desc && desc.set) desc.set.call(el, val); else el.value = val;
                try { if (el._valueTracker && typeof el._valueTracker.setValue === 'function') el._valueTracker.setValue(prev); } catch (_) {}
                try { el.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, inputType: 'insertText', data: String(val) })); }
                catch (_) { el.dispatchEvent(new Event('input', { bubbles: true })); }
                el.dispatchEvent(new Event('change', { bubbles: true }));
                el.dispatchEvent(new Event('blur', { bubbles: true }));
            }
            var seed = Math.floor(100 + Math.random() * 899);
            var firstNames = ['Alex', 'Jordan', 'Taylor', 'Ahsan', 'Morgan', 'Sam'];
            var lastNames = ['Carter', 'Khan', 'Bennett', 'Parker', 'Hayes', 'Reed'];
            var fn = firstNames[seed % firstNames.length];
            var ln = lastNames[(seed + 2) % lastNames.length];
            var fullName = fn + ' ' + ln;
            var userHandle = (fn + '.' + ln + seed).toLowerCase();
            var demoEmail = userHandle + '@example.com';
            var demoPw = 'VeltoDemo!' + seed + '#9';
            var filledCount = 0;
            function hintFor(el) {
                var lbl = '';
                try {
                    if (el.labels && el.labels.length) lbl = Array.prototype.map.call(el.labels, function(l){ return l.textContent || ''; }).join(' ');
                } catch (_) {}
                return ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('autocomplete') || '') + ' ' + lbl).toLowerCase();
            }
            var controls = document.querySelectorAll('input, textarea, select');
            var radioGroups = {};
            for (var i = 0; i < controls.length; i++) {
                var el = controls[i];
                if (!isVis(el)) continue;
                var tag = el.tagName;
                if (tag === 'SELECT') {
                    var picked = -1;
                    for (var oi = 0; oi < el.options.length; oi++) {
                        if (!el.options[oi].disabled && el.options[oi].value !== '') { picked = oi; break; }
                    }
                    if (picked >= 0) {
                        el.selectedIndex = picked;
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        filledCount++;
                    }
                    continue;
                }
                var t = (el.type || (tag === 'TEXTAREA' ? 'textarea' : 'text')).toLowerCase();
                if (t === 'hidden' || t === 'submit' || t === 'button' || t === 'reset' || t === 'image' || t === 'file') continue;
                if (t === 'search' || el.getAttribute('role') === 'searchbox') continue;
                var h = hintFor(el);
                if (t === 'checkbox') {
                    if (!el.checked && (/agree|terms|consent|accept|privacy|confirm/.test(h) || el.required)) {
                        el.click();
                        filledCount++;
                    }
                    continue;
                }
                if (t === 'radio') {
                    var rg = el.name || ('__rg_' + i);
                    if (!radioGroups[rg]) {
                        radioGroups[rg] = true;
                        if (!el.checked) el.click();
                        filledCount++;
                    }
                    continue;
                }
                var val = '';
                if (t === 'password') {
                    val = demoPw;
                } else if (t === 'email' || /e-?mail/.test(h) && !/user/.test(h)) {
                    val = demoEmail;
                } else if (/user|username|login|handle|account/.test(h)) {
                    val = /email/.test(h) ? demoEmail : userHandle;
                } else if (t === 'tel' || /phone|mobile|whatsapp|cell|contact/.test(h)) {
                    val = '+1 555 014 ' + (1000 + seed);
                } else if (/first.?name|given.?name|fname/.test(h)) {
                    val = fn;
                } else if (/last.?name|family.?name|surname|lname/.test(h)) {
                    val = ln;
                } else if (/full.?name|your.?name|\bname\b/.test(h)) {
                    val = fullName;
                } else if (/company|org|business|school|academy/.test(h)) {
                    val = 'Velto Studio Labs';
                } else if (t === 'url' || /website|url|domain|site|link/.test(h)) {
                    val = 'https://demo.velto.example.com';
                } else if (/street|address|addr/.test(h)) {
                    val = seed + ' Aurora Avenue, Suite 4B';
                } else if (/city|town/.test(h)) {
                    val = 'London';
                } else if (/state|province|region|county/.test(h)) {
                    val = 'Greater London';
                } else if (/zip|postal|postcode/.test(h)) {
                    val = 'SW1A 1AA';
                } else if (/country/.test(h)) {
                    val = 'United Kingdom';
                } else if (t === 'date') {
                    val = '1998-06-15';
                } else if (t === 'time') {
                    val = '10:30';
                } else if (t === 'number' || /age|qty|quantity|amount|price|year/.test(h)) {
                    var minV = Number(el.min); var maxV = Number(el.max);
                    var num = /year/.test(h) ? 2026 : (/age/.test(h) ? 26 : 12);
                    if (!isNaN(minV) && el.min !== '') num = Math.max(num, minV);
                    if (!isNaN(maxV) && el.max !== '') num = Math.min(num, maxV);
                    val = String(num);
                } else if (tag === 'TEXTAREA' || /bio|message|comment|desc|about|notes/.test(h)) {
                    val = 'Sample demo inquiry generated by Velto Fake Fill for quick form testing.';
                } else {
                    val = 'Demo ' + fn + ' ' + seed;
                }
                setNative(el, val);
                filledCount++;
            }
            return filledCount;
        })();
    """

    private const val FAKE_FILL_PAGE_SCRIPT = """
        (function() {
            if (window.__veltoFakeFillInstalled) return;
            window.__veltoFakeFillInstalled = true;
            window.__veltoRunFakeFill = function() {
                return $FAKE_FILL_RUN_BODY_JS
            };
            function maybeShowPill() {
                if (document.getElementById('velto-fake-fill-pill')) return;
                var forms = document.querySelectorAll('form');
                var hasFillableForm = false;
                for (var f = 0; f < forms.length; f++) {
                    var inputs = forms[f].querySelectorAll('input, textarea, select');
                    var visibleCount = 0;
                    for (var i = 0; i < inputs.length; i++) {
                        var el = inputs[i];
                        var t = (el.type || 'text').toLowerCase();
                        if (t === 'hidden' || t === 'submit' || t === 'button' || t === 'reset' || t === 'image' || t === 'search' || t === 'checkbox' || t === 'radio' || t === 'file') continue;
                        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                        if (r && r.width >= 80 && r.height >= 24) visibleCount++;
                        if (visibleCount >= 3) {
                            hasFillableForm = true;
                            break;
                        }
                    }
                    if (hasFillableForm) break;
                }
                if (!hasFillableForm) return;
                var host = document.createElement('div');
                host.id = 'velto-fake-fill-pill';
                host.style.cssText = 'position:fixed;right:12px;bottom:14px;z-index:2147483646;display:flex;align-items:center;gap:4px;background:rgba(15,23,42,0.92);color:#e2e8f0;border:1px solid rgba(56,189,248,0.45);border-radius:999px;padding:5px 10px;font:600 12px sans-serif;box-shadow:0 8px 24px rgba(0,0,0,0.35);';
                var btn = document.createElement('button');
                btn.type = 'button';
                btn.textContent = 'Fake Fill';
                btn.style.cssText = 'background:transparent;border:none;color:#38bdf8;font:700 12px sans-serif;cursor:pointer;padding:2px 4px;';
                btn.onclick = function() {
                    var c = window.__veltoRunFakeFill();
                    btn.textContent = 'Filled ' + c;
                    setTimeout(function() { btn.textContent = 'Fake Fill'; }, 1800);
                };
                var x = document.createElement('button');
                x.type = 'button';
                x.textContent = '✕';
                x.style.cssText = 'background:transparent;border:none;color:#94a3b8;font:600 11px sans-serif;cursor:pointer;padding:0 3px;';
                x.onclick = function() { host.remove(); };
                host.appendChild(btn);
                host.appendChild(x);
                (document.body || document.documentElement).appendChild(host);
            }
            setTimeout(maybeShowPill, 450);
        })();
    """

    private const val REMOVE_FAKE_FILL_PAGE_SCRIPT = """
        (function() {
            window.__veltoFakeFillInstalled = false;
            var el = document.getElementById('velto-fake-fill-pill');
            if (el) el.remove();
        })();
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
                if (t === 'password' || t === 'hidden' || t === 'submit' || t === 'button' || t === 'checkbox' || t === 'radio' || t === 'search') return false;
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                var hint = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                if (/search|newsletter|subscribe|coupon|promo/.test(hint) && !/user|login|sign/.test(hint)) return false;
                if (ac === 'username' || ac === 'email' || ac === 'tel') return true;
                if (t === 'email' || t === 'tel' || (el.getAttribute('inputmode') || '').toLowerCase() === 'email') return true;
                return /user|email|e-mail|login|account|identifier|phone|mobile|uid|uname|handle/.test(hint) || t === 'text';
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
            function pickBestUserValue(root, passInput) {
                if (passInput && passInput.form) {
                    var fi = passInput.form.querySelectorAll('input');
                    for (var i = 0; i < fi.length; i++) {
                        if (fi[i] !== passInput && isUsernameField(fi[i])) {
                            var fv = (fi[i].value || '').trim();
                            if (fv.length > 0) return fv;
                        }
                    }
                }
                if (passInput) {
                    var anc = passInput.parentElement;
                    for (var d = 0; d < 7 && anc && anc !== document.body; d++) {
                        var ai = anc.querySelectorAll('input');
                        for (var j = 0; j < ai.length; j++) {
                            if (ai[j] !== passInput && isUsernameField(ai[j])) {
                                var av = (ai[j].value || '').trim();
                                if (av.length > 0) return av;
                            }
                        }
                        anc = anc.parentElement;
                    }
                }
                var all = queryAllDeep('input');
                for (var k = 0; k < all.length; k++) {
                    var c = all[k];
                    if (c === passInput || (c.closest && c.closest('footer'))) continue;
                    if (isUsernameField(c)) {
                        var val = (c.value || '').trim();
                        if (val.length > 0) return val;
                    }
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
                    var userVal = pickBestUserValue(root, passInput);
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
                    window.__veltoLastLoginEl = el;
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
        onLoginFieldFocused: (url: String, isPasswordField: Boolean) -> Unit = { _, _ -> },
        onPageError: (VeltoPageError?) -> Unit = {},
        onOpenNewTab: (String) -> Unit = {},
        onFullscreenViewChanged: (View?, WebChromeClient.CustomViewCallback?) -> Unit = { _, _ -> },
        onShowFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean = { _, _ -> false },
        onWebPermissionRequest: (PermissionRequest) -> Unit = { it.deny() },
        onExternalIntent: (String) -> Unit = {},
        onContextMenuRequested: (WebHitTestInfo) -> Unit = {}
    ): WebView {
        tabCallbacks[tabId] = TabCallbacks(
            onFullscreenViewChanged = onFullscreenViewChanged,
            onShowFileChooser = onShowFileChooser,
            onWebPermissionRequest = onWebPermissionRequest,
            onExternalIntent = onExternalIntent,
            onContextMenuRequested = onContextMenuRequested
        )
        val existing = pool[tabId]
        val activityCtx = findActivityContext(context)
        if (existing != null) {
            if (activityCtx != null) {
                contextWrappers[tabId]?.baseContext = activityCtx
            }
            applySettingsIfChanged(existing, isDesktopSite, zoomPercent, extensionFlagsProvider())
            if (initialUrl.startsWith("http") && existing.url != initialUrl && !existing.canGoBack()) {
                existing.loadUrl(initialUrl)
            }
            return existing
        }

        val appContext = context.applicationContext
        // Use MutableContextWrapper backed by Activity so HTML <select> dropdowns, pickers & dialogs open properly.
        val webContextWrapper = MutableContextWrapper(activityCtx ?: context)
        contextWrappers[tabId] = webContextWrapper
        val webView = WebView(webContextWrapper).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false

            val initialFlags = extensionFlagsProvider()
            settings.apply {
                javaScriptEnabled = initialFlags.javaScriptEnabled
                javaScriptCanOpenWindowsAutomatically = !initialFlags.blockPopupsEnabled
                setSupportMultipleWindows(initialFlags.blockPopupsEnabled)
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
                    safeBrowsingEnabled = initialFlags.safeBrowsingEnabled
                }
            }
            runCatching {
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, !initialFlags.blockThirdPartyCookies)
            }

            if (cachedDefaultUa == null) {
                val rawUa = settings.userAgentString
                    ?: WebSettings.getDefaultUserAgent(appContext)
                cachedDefaultUa = sanitizeMobileUserAgent(rawUa)
            }
            setOnLongClickListener {
                val info = getHitTestInfo(tabId)
                if (info != null && (info.isLink || info.isImage || info.isEmail || info.isPhone)) {
                    tabCallbacks[tabId]?.onContextMenuRequested?.invoke(info)
                    true
                } else {
                    false
                }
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
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val rawUrl = uri.toString()
                    when (val resolution = resolveExternalOrFallbackUrl(rawUrl)) {
                        is UrlNavigationResolution.ExternalAction -> {
                            tabCallbacks[tabId]?.onExternalIntent?.invoke(resolution.uriString)
                            return true
                        }
                        is UrlNavigationResolution.Block -> {
                            return true
                        }
                        is UrlNavigationResolution.LoadInWebView -> {
                            val target = resolution.url
                            val changed = !target.equals(rawUrl, ignoreCase = false)
                            if (request.isForMainFrame && target.startsWith("http://", ignoreCase = true)) {
                                val flags = extensionFlagsProvider()
                                val targetUri = runCatching { Uri.parse(target) }.getOrNull()
                                val host = targetUri?.host?.lowercase()?.removePrefix("www.").orEmpty()
                                val isLocalHost = isLocalOrPrivateHost(host)
                                if (flags.httpsOnlyEnabled && host.isNotBlank() && !isLocalHost) {
                                    val upgraded = target.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                                    onTrackerBlocked(ShieldBlockCategory.HTTPS_UPGRADE, host, 0L)
                                    view?.loadUrl(upgraded)
                                    return true
                                }
                            }
                            if (changed) {
                                view?.loadUrl(target)
                                return true
                            }
                            return false
                        }
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val flags = extensionFlagsProvider()
                    val uri = request?.url
                    val host = uri?.host?.lowercase()?.removePrefix("www.").orEmpty()
                    val fullUrl = uri?.toString()?.lowercase().orEmpty()

                    val decision = evaluateRequest(
                        host = host,
                        fullUrl = fullUrl,
                        adBlockEnabled = flags.adBlockEnabled,
                        trackerShieldEnabled = flags.trackerShieldEnabled,
                        youtubeBlockerActive = flags.youtubeAdBlockEnabled,
                        safeBrowsingEnabled = flags.safeBrowsingEnabled
                    )
                    if (decision.blocked) {
                        onTrackerBlocked(decision.category, decision.matchedHost, decision.bytesSaved)
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(emptyResponseBytes)
                        )
                    }

                    // Passively capture playable video/audio/YouTube streams for Media Detection sheet
                    if (uri != null) {
                        recordSniffedMedia(tabId, uri.toString(), request?.isForMainFrame == true)
                    }

                    val activeProxy = VpnManager.activeHttpProxy()
                    val scheme = uri?.scheme?.lowercase().orEmpty()
                    if (activeProxy != null &&
                        request != null &&
                        !VpnManager.isHostBypassed(host) &&
                        request.method.equals("GET", ignoreCase = true) &&
                        (scheme == "http" || scheme == "https") &&
                        !request.requestHeaders.containsKey("Range")
                    ) {
                        fetchViaVpnProxy(uri.toString(), request, activeProxy, isIncognito, flags.doNotTrackEnabled)?.let {
                            return it
                        }
                    }

                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (!url.isNullOrBlank() && url.startsWith("http", ignoreCase = true)) {
                        capturedMediaByTab.remove(tabId)
                        onPageError(null)
                    }
                    onMetadataUpdate(view?.title, true, url, 15)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view != null) {
                        injectAllActiveScripts(view, url.orEmpty(), isIncognito, extensionFlagsProvider())
                    }
                    onMetadataUpdate(view?.title, false, url, 100)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame != true) return
                    val failUrl = request.url?.toString().orEmpty()
                    if (!failUrl.startsWith("http", ignoreCase = true)) return
                    val code = error?.errorCode ?: ERROR_UNKNOWN
                    val desc = error?.description?.toString().orEmpty()
                    val mapped = mapAndroidWebError(failUrl, code, desc)
                    onPageError(mapped)
                    onMetadataUpdate(mapped.title, false, failUrl, 100)
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    if (request?.isForMainFrame != true) return
                    val statusCode = errorResponse?.statusCode ?: return
                    if (statusCode < 400) return
                    val failUrl = request.url?.toString().orEmpty()
                    if (!failUrl.startsWith("http", ignoreCase = true)) return
                    val mapped = mapHttpStatusError(failUrl, statusCode, errorResponse.reasonPhrase.orEmpty())
                    onPageError(mapped)
                    onMetadataUpdate(mapped.title, false, failUrl, 100)
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?
                ) {
                    // Never bypass certificate errors automatically; cancel and display Velto security warning.
                    handler?.cancel()
                    val failUrl = error?.url?.ifBlank { view?.url.orEmpty() }.orEmpty()
                    onPageError(
                        VeltoPageError(
                            url = failUrl,
                            codeLabel = "VELTO-SSL-01",
                            title = "Connection Not Secure",
                            message = "Velto Shield stopped loading this site because its security certificate could not be verified. Your data stays protected.",
                            isSslError = true
                        )
                    )
                    onMetadataUpdate("Security Warning", false, failUrl, 100)
                }

                override fun onSafeBrowsingHit(
                    view: WebView?,
                    request: WebResourceRequest?,
                    threatType: Int,
                    callback: SafeBrowsingResponse?
                ) {
                    val failUrl = request?.url?.toString().orEmpty()
                    val host = request?.url?.host?.lowercase()?.removePrefix("www.").orEmpty().ifBlank { "threat-host" }
                    onTrackerBlocked(ShieldBlockCategory.MALWARE, host, 0L)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        callback?.backToSafety(true)
                    }
                    onPageError(
                        VeltoPageError(
                            url = failUrl,
                            codeLabel = "VELTO-MALWARE-01",
                            title = "Dangerous Site Blocked",
                            message = "Velto Shield malware protection blocked this page because it was flagged for phishing, malware, or unwanted software.",
                            isSslError = true
                        )
                    )
                    onMetadataUpdate("Threat Blocked", false, failUrl, 100)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    val crashedUrl = view?.url.orEmpty()
                    val crashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        detail?.didCrash() == true
                    } else false
                    // Evict the dead WebView safely so subsequent reloads create a fresh instance
                    pool.remove(tabId)
                    contextWrappers.remove(tabId)
                    if (view != null) {
                        synchronized(appliedConfigs) { appliedConfigs.remove(view) }
                        runCatching { (view.parent as? android.view.ViewGroup)?.removeView(view) }
                        runCatching { view.destroy() }
                    }
                    onPageError(
                        VeltoPageError(
                            url = crashedUrl,
                            codeLabel = "VELTO-RENDERER-01",
                            title = if (crashed) "Page Renderer Crashed" else "Tab Paused for Memory",
                            message = "This web page process stopped unexpectedly. Tap Retry to reload it safely.",
                            isSslError = false
                        )
                    )
                    onMetadataUpdate("Page Stopped", false, crashedUrl.ifBlank { null }, 100)
                    // Return true to prevent Android from terminating the entire browser process
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    val safeProgress = newProgress.coerceIn(0, 100)
                    onMetadataUpdate(view?.title, safeProgress < 100, view?.url, safeProgress)
                }

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    tabCallbacks[tabId]?.onFullscreenViewChanged?.invoke(view, callback)
                }

                override fun onHideCustomView() {
                    tabCallbacks[tabId]?.onFullscreenViewChanged?.invoke(null, null)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    if (request == null) return
                    val originScheme = request.origin?.scheme?.lowercase().orEmpty()
                    if (originScheme == "https") {
                        tabCallbacks[tabId]?.onWebPermissionRequest?.invoke(request)
                    } else {
                        request.deny()
                    }
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    callback?.invoke(origin, false, false)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    return tabCallbacks[tabId]?.onShowFileChooser?.invoke(filePathCallback, fileChooserParams) ?: false
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean {
                    val flags = extensionFlagsProvider()
                    if (flags.blockPopupsEnabled && !isUserGesture) {
                        return false
                    }
                    val targetUrl = view?.hitTestResult?.extra
                    if (!targetUrl.isNullOrBlank() && (targetUrl.startsWith("http://", true) || targetUrl.startsWith("https://", true))) {
                        onOpenNewTab(targetUrl)
                        return false
                    }
                    // Support JS window.open(...) popups (e.g., Google / Facebook OAuth sign-in)
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val hostCtx = view?.context ?: return false
                    val tempWebView = WebView(hostCtx).apply {
                        webViewClient = object : WebViewClient() {
                            private var dispatched = false
                            override fun shouldOverrideUrlLoading(popup: WebView?, request: WebResourceRequest?): Boolean {
                                val nextUrl = request?.url?.toString().orEmpty()
                                if (!dispatched && (nextUrl.startsWith("http://", true) || nextUrl.startsWith("https://", true))) {
                                    dispatched = true
                                    onOpenNewTab(nextUrl)
                                }
                                popup?.post { runCatching { popup.destroy() } }
                                return true
                            }
                        }
                    }
                    transport.webView = tempWebView
                    resultMsg.sendToTarget()
                    return true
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
        if (flags.forceDarkWebPages) {
            webView.evaluateJavascript(FORCE_DARK_CSS_JS, null)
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
        if (flags.readerModeActive) {
            webView.evaluateJavascript(READER_MODE_OVERLAY_JS, null)
        }
        if (flags.videoBoostEnabled) {
            webView.evaluateJavascript(VIDEO_BOOST_JS, null)
        }
        if (flags.fakeFillEnabled) {
            webView.evaluateJavascript(FAKE_FILL_PAGE_SCRIPT, null)
        }
        injectCustomExtensions(webView, pageUrl, flags.customExtensions)
        if (mutedTabIds.contains(tabIdForView(webView))) {
            applyMuteScript(webView, true)
        }
    }

    private fun tabIdForView(webView: WebView): String {
        return pool.entries.firstOrNull { it.value === webView }?.key.orEmpty()
    }

    private fun applyMuteScript(webView: WebView, muted: Boolean) {
        val boolJs = if (muted) "true" else "false"
        webView.evaluateJavascript(
            """
            (function(){
                try {
                    window.__veltoTabMuted = $boolJs;
                    var apply = function() {
                        var els = document.querySelectorAll('video, audio');
                        for (var i = 0; i < els.length; i++) { els[i].muted = window.__veltoTabMuted; }
                    };
                    apply();
                    if (window.__veltoMuteObserver) {
                        window.__veltoMuteObserver.disconnect();
                        window.__veltoMuteObserver = null;
                    }
                    if (window.__veltoTabMuted && document.documentElement) {
                        window.__veltoMuteObserver = new MutationObserver(apply);
                        window.__veltoMuteObserver.observe(document.documentElement, { childList: true, subtree: true });
                    }
                } catch(e) {}
            })();
            """.trimIndent(),
            null
        )
    }

    fun setTabMuted(tabId: String, muted: Boolean) {
        if (muted) mutedTabIds.add(tabId) else mutedTabIds.remove(tabId)
        pool[tabId]?.let { applyMuteScript(it, muted) }
    }

    fun checkTabCanAutoRefresh(tabId: String, onResult: (Boolean) -> Unit) {
        val wv = pool[tabId]
        if (wv == null) {
            onResult(false)
            return
        }
        val js = """
            (function(){
                try {
                    var el = document.activeElement;
                    if (el) {
                        var tag = (el.tagName || '').toLowerCase();
                        if (tag === 'input' || tag === 'textarea' || el.isContentEditable) {
                            return 'editing';
                        }
                    }
                    var media = document.querySelectorAll('video, audio');
                    for (var i = 0; i < media.length; i++) {
                        if (!media[i].paused && !media[i].ended && media[i].currentTime > 0) {
                            return 'playing';
                        }
                    }
                    return 'ok';
                } catch(e) { return 'ok'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val state = runCatching { JSONArray("[$raw]").optString(0, "ok") }.getOrDefault("ok")
            onResult(state == "ok")
        }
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
                cachedDefaultUa ?: sanitizeMobileUserAgent(WebSettings.getDefaultUserAgent(webView.context)).also {
                    cachedDefaultUa = it
                }
            }
            if (webView.settings.userAgentString != targetUa) {
                webView.settings.userAgentString = targetUa
            }
        }

        if (prevConfig != null && prevConfig.extensions != extensions) {
            if (prevConfig.extensions.javaScriptEnabled != extensions.javaScriptEnabled) {
                webView.settings.javaScriptEnabled = extensions.javaScriptEnabled
            }
            if (prevConfig.extensions.blockPopupsEnabled != extensions.blockPopupsEnabled) {
                webView.settings.javaScriptCanOpenWindowsAutomatically = !extensions.blockPopupsEnabled
                webView.settings.setSupportMultipleWindows(extensions.blockPopupsEnabled)
            }
            if (prevConfig.extensions.safeBrowsingEnabled != extensions.safeBrowsingEnabled &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ) {
                webView.settings.safeBrowsingEnabled = extensions.safeBrowsingEnabled
            }
            if (prevConfig.extensions.blockThirdPartyCookies != extensions.blockThirdPartyCookies) {
                runCatching {
                    CookieManager.getInstance().setAcceptThirdPartyCookies(webView, !extensions.blockThirdPartyCookies)
                }
            }
            if (prevConfig.extensions.darkReaderEnabled != extensions.darkReaderEnabled) {
                webView.evaluateJavascript(if (extensions.darkReaderEnabled) DARK_READER_JS else REMOVE_DARK_READER_JS, null)
            }
            if (prevConfig.extensions.forceDarkWebPages != extensions.forceDarkWebPages) {
                webView.evaluateJavascript(if (extensions.forceDarkWebPages) FORCE_DARK_CSS_JS else REMOVE_FORCE_DARK_CSS_JS, null)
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
            if (prevConfig.extensions.readerModeActive != extensions.readerModeActive) {
                webView.evaluateJavascript(if (extensions.readerModeActive) READER_MODE_OVERLAY_JS else REMOVE_READER_MODE_OVERLAY_JS, null)
            }
            if (prevConfig.extensions.videoBoostEnabled != extensions.videoBoostEnabled) {
                webView.evaluateJavascript(if (extensions.videoBoostEnabled) VIDEO_BOOST_JS else REMOVE_VIDEO_BOOST_JS, null)
            }
            if (prevConfig.extensions.fakeFillEnabled != extensions.fakeFillEnabled) {
                webView.evaluateJavascript(if (extensions.fakeFillEnabled) FAKE_FILL_PAGE_SCRIPT else REMOVE_FAKE_FILL_PAGE_SCRIPT, null)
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

    fun extractPageSnapshot(tabId: String, onResult: (PageSnapshot?) -> Unit) {
        val wv = pool[tabId]
        if (wv == null) {
            onResult(null)
            return
        }
        val script = """
            (function() {
                try {
                    var title = (document.title || '').trim();
                    var url = location.href || '';
                    var metaDesc = '';
                    var descEl = document.querySelector('meta[name="description"], meta[property="og:description"]');
                    if (descEl) metaDesc = (descEl.getAttribute('content') || '').trim();
                    var headings = [];
                    var hNodes = document.querySelectorAll('h1, h2');
                    for (var i = 0; i < hNodes.length && headings.length < 5; i++) {
                        var ht = (hNodes[i].innerText || hNodes[i].textContent || '').replace(/\s+/g, ' ').trim();
                        if (ht && headings.indexOf(ht) === -1) headings.push(ht.slice(0, 110));
                    }
                    var bodyText = (document.body ? (document.body.innerText || '') : '').replace(/\s+/g, ' ').trim();
                    var words = bodyText ? bodyText.split(' ').filter(function(w) { return w.length > 0; }).length : 0;
                    var links = document.querySelectorAll('a[href]').length;
                    var excerpt = bodyText.slice(0, 480);
                    return JSON.stringify({
                        title: title,
                        url: url,
                        description: metaDesc,
                        wordCount: words,
                        linkCount: links,
                        headings: headings,
                        excerpt: excerpt
                    });
                } catch (e) {
                    return 'null';
                }
            })();
        """.trimIndent()
        wv.evaluateJavascript(script) { raw ->
            val parsed = runCatching {
                if (raw.isNullOrBlank() || raw == "null") return@runCatching null
                val unquoted = org.json.JSONTokener(raw).nextValue()
                val jsonStr = unquoted as? String ?: raw
                if (jsonStr == "null") return@runCatching null
                val obj = JSONObject(jsonStr)
                val hArr = obj.optJSONArray("headings")
                val hList = if (hArr != null) {
                    (0 until hArr.length()).mapNotNull { i ->
                        hArr.optString(i).trim().takeIf { it.isNotEmpty() }
                    }
                } else emptyList()
                PageSnapshot(
                    title = obj.optString("title"),
                    url = obj.optString("url"),
                    description = obj.optString("description"),
                    wordCount = obj.optInt("wordCount", 0),
                    linkCount = obj.optInt("linkCount", 0),
                    headings = hList,
                    excerpt = obj.optString("excerpt")
                )
            }.getOrNull()
            onResult(parsed)
        }
    }

    fun runFakeFill(tabId: String): Boolean {
        val wv = pool[tabId] ?: return false
        wv.evaluateJavascript(FAKE_FILL_RUN_BODY_JS, null)
        return true
    }

    fun autofillCredentials(
        tabId: String,
        username: String,
        password: String,
        expectedUrlOrDomain: String = ""
    ): Boolean {
        val wv = pool[tabId] ?: return false
        if (expectedUrlOrDomain.isNotBlank()) {
            val activeDomain = PasswordVaultStore.normalizeDomain(wv.url.orEmpty())
            val expectedDomain = PasswordVaultStore.normalizeDomain(expectedUrlOrDomain)
            if (activeDomain.isNotBlank() && expectedDomain.isNotBlank() &&
                !activeDomain.equals(expectedDomain, ignoreCase = true) &&
                !activeDomain.endsWith(".$expectedDomain", ignoreCase = true) &&
                !expectedDomain.endsWith(".$activeDomain", ignoreCase = true)
            ) {
                return false
            }
        }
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
                function isVis(el) {
                    if (!el) return false;
                    var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                    return (el.offsetParent !== null || (rect && rect.width > 0 && rect.height > 0)) &&
                        getComputedStyle(el).visibility !== 'hidden' && getComputedStyle(el).display !== 'none';
                }
                function isUsableText(el) {
                    if (!el || el.tagName !== 'INPUT' || el.disabled || el.readOnly) return false;
                    var t = (el.type || 'text').toLowerCase();
                    return t === 'text' || t === 'email' || t === 'tel' || t === 'url' || t === '';
                }
                function modalRoot(el) {
                    return el && el.closest ? el.closest('[role="dialog"],dialog,[aria-modal="true"],[class*="modal" i],[class*="dialog" i]') : null;
                }
                function inFooter(el) {
                    return !!(el && el.closest && el.closest('footer,[role="contentinfo"],[class*="footer" i],[id*="footer" i]'));
                }
                function labelText(el) {
                    var txt = '';
                    try {
                        if (el.labels && el.labels.length) {
                            for (var i = 0; i < el.labels.length; i++) txt += ' ' + (el.labels[i].textContent || '');
                        }
                        var wrap = el.parentElement;
                        if (wrap) txt += ' ' + (wrap.textContent || '').slice(0, 120);
                    } catch (e) {}
                    return txt.toLowerCase();
                }
                var lastActive = window.__veltoLastLoginEl || document.activeElement;
                var pwList = queryAllDeep('input[type="password"], input[autocomplete="current-password"], input[autocomplete="new-password"]').filter(function(el) {
                    return !el.disabled && !el.readOnly;
                });
                var p = null;
                var bestPw = -9999;
                for (var pi = 0; pi < pwList.length; pi++) {
                    var pe = pwList[pi];
                    var ps = 0;
                    if (isVis(pe)) ps += 100;
                    if (pe === lastActive) ps += 120;
                    if (modalRoot(pe)) ps += 80;
                    if (!inFooter(pe)) ps += 40;
                    if (ps > bestPw) { bestPw = ps; p = pe; }
                }
                function scoreUser(el, refPw) {
                    if (!isUsableText(el)) return -9999;
                    var t = (el.type || 'text').toLowerCase();
                    var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                    var own = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                    var hint = own + ' ' + labelText(el);
                    var s = 0;
                    if (isVis(el)) s += 90; else s -= 80;
                    if (el === lastActive) s += 110;
                    if (ac === 'username' || ac === 'email') s += 65;
                    if (t === 'email' || (el.getAttribute('inputmode') || '').toLowerCase() === 'email') s += 45;
                    if (/user|username|email|e-mail|login|account|identifier|phone|mobile|uid|uname/.test(own)) s += 50;
                    else if (/user|username|email|e-mail|login|account|identifier/.test(hint)) s += 30;
                    if (/search|newsletter|subscribe|unsubscribe|coupon|promo|voucher|comment|captcha/.test(hint) && !/user|username|login|sign.?in/.test(own)) s -= 260;
                    if (t === 'search' || el.getAttribute('role') === 'searchbox') s -= 300;
                    if (refPw) {
                        if (inFooter(el) && !inFooter(refPw)) s -= 500;
                        if (refPw.form && el.form === refPw.form) s += 120;
                        var pm = modalRoot(refPw), um = modalRoot(el);
                        if (pm && um === pm) s += 110;
                        else if (pm && um !== pm) s -= 250;
                        try {
                            if ((refPw.compareDocumentPosition(el) & 2) !== 0) s += 60;
                            var pr2 = refPw.getBoundingClientRect(), ur = el.getBoundingClientRect();
                            if (ur && pr2 && ur.top <= pr2.top + 8) {
                                var dist = pr2.top - ur.bottom;
                                if (dist >= -10 && dist < 340) s += Math.max(10, 70 - Math.round(dist / 6));
                            }
                        } catch (e) {}
                    } else {
                        if (inFooter(el) && el !== lastActive) s -= 320;
                        if (modalRoot(el)) s += 60;
                    }
                    return s;
                }
                var candidates = [];
                if (p) {
                    if (p.form) {
                        var fi = p.form.querySelectorAll('input');
                        for (var i = 0; i < fi.length; i++) if (isUsableText(fi[i])) candidates.push(fi[i]);
                    }
                    if (candidates.length === 0) {
                        var anc = p.parentElement;
                        for (var depth = 0; depth < 8 && anc && anc !== document.body && anc !== document.documentElement; depth++) {
                            var ai = anc.querySelectorAll('input');
                            var usable = [];
                            for (var j = 0; j < ai.length; j++) if (isUsableText(ai[j])) usable.push(ai[j]);
                            if (usable.length > 0) { candidates = usable; break; }
                            anc = anc.parentElement;
                        }
                    }
                }
                if (candidates.length === 0) candidates = queryAllDeep('input').filter(isUsableText);
                var u = null;
                var bestUScore = -120;
                for (var ui = 0; ui < candidates.length; ui++) {
                    var sc = scoreUser(candidates[ui], p);
                    if (sc > bestUScore) { bestUScore = sc; u = candidates[ui]; }
                }
                function setNativeValue(el, val) {
                    if (!el || !val) return false;
                    try { el.focus({ preventScroll: true }); } catch (e) { try { el.focus(); } catch (_) {} }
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
                    el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'a' }));
                    el.dispatchEvent(new Event('blur', { bubbles: true }));
                    return true;
                }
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

    data class WebHitTestInfo(
        val type: Int,
        val extra: String,
        val isLink: Boolean,
        val isImage: Boolean,
        val isEmail: Boolean,
        val isPhone: Boolean
    )

    fun getHitTestInfo(tabId: String): WebHitTestInfo? {
        val hit = pool[tabId]?.hitTestResult ?: return null
        val extra = hit.extra.orEmpty()
        val isLink = hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
            hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
        val isImage = hit.type == WebView.HitTestResult.IMAGE_TYPE ||
            hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
        return WebHitTestInfo(
            type = hit.type,
            extra = extra,
            isLink = isLink,
            isImage = isImage,
            isEmail = hit.type == WebView.HitTestResult.EMAIL_TYPE,
            isPhone = hit.type == WebView.HitTestResult.PHONE_TYPE
        )
    }

    fun readSelectedText(tabId: String, onResult: (String) -> Unit) {
        val wv = pool[tabId]
        if (wv == null) {
            onResult("")
            return
        }
        wv.evaluateJavascript("(function(){try{return window.getSelection().toString()||'';}catch(e){return '';}})();") { raw ->
            val decoded = runCatching { JSONArray("[$raw]").optString(0, "") }.getOrDefault("")
            onResult(decoded.trim())
        }
    }

    fun detectWebAppManifest(tabId: String, onResult: (WebAppManifestInfo) -> Unit) {
        val wv = pool[tabId]
        if (wv == null) {
            onResult(WebAppManifestInfo(hasManifest = false))
            return
        }
        val js = """
            (function(){
                try {
                    var link = document.querySelector('link[rel="manifest"]');
                    var metaCapable = document.querySelector('meta[name="mobile-web-app-capable"], meta[name="apple-mobile-web-app-capable"]');
                    var appName = document.querySelector('meta[name="application-name"], meta[name="apple-mobile-web-app-title"]');
                    var hasManifest = Boolean(link && link.href);
                    var href = hasManifest ? link.href : '';
                    var name = (appName && appName.content) || document.title || '';
                    if (!hasManifest) {
                        return JSON.stringify({
                            hasManifest: false,
                            name: name,
                            shortName: '',
                            manifestUrl: '',
                            displayMode: (metaCapable && metaCapable.content === 'yes') ? 'standalone' : 'browser'
                        });
                    }
                    fetch(href, { credentials: 'same-origin' })
                        .then(function(r){ return r.ok ? r.text() : null; })
                        .then(function(txt){
                            if (txt) { window.__veltoManifestRaw = txt; window.__veltoManifestHref = href; }
                        })
                        .catch(function(){});
                    return JSON.stringify({
                        hasManifest: true,
                        name: name,
                        shortName: '',
                        manifestUrl: href,
                        pageUrl: location.href,
                        rawManifest: (window.__veltoManifestHref === href && window.__veltoManifestRaw) ? window.__veltoManifestRaw : '',
                        displayMode: (metaCapable && metaCapable.content === 'yes') ? 'standalone' : 'browser'
                    });
                } catch (e) {
                    return JSON.stringify({ hasManifest: false, name: '', shortName: '', manifestUrl: '', pageUrl: '', rawManifest: '', displayMode: '' });
                }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val info = runCatching {
                val jsonStr = JSONArray("[$raw]").optString(0, "{}")
                val obj = JSONObject(jsonStr)
                val hasManifest = obj.optBoolean("hasManifest", false)
                val manifestUrl = obj.optString("manifestUrl", "")
                val pageUrl = obj.optString("pageUrl", "")
                val fallbackName = obj.optString("name", "")
                val rawManifest = obj.optString("rawManifest", "")
                if (hasManifest && rawManifest.isNotBlank()) {
                    parseAndValidateWebAppManifest(rawManifest, pageUrl, manifestUrl, fallbackName)
                } else {
                    WebAppManifestInfo(
                        hasManifest = hasManifest,
                        name = fallbackName,
                        shortName = obj.optString("shortName", ""),
                        manifestUrl = manifestUrl,
                        displayMode = obj.optString("displayMode", "browser"),
                        startUrl = pageUrl,
                        isValid = fallbackName.isNotBlank() && pageUrl.startsWith("http", true)
                    )
                }
            }.getOrDefault(WebAppManifestInfo(hasManifest = false))
            onResult(info)
        }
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
        val currentUrl = wv.url
        if (currentUrl.isNullOrBlank() || currentUrl.equals("about:blank", ignoreCase = true)) {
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
        val wv = pool[tabId] ?: return
        val dnt = synchronized(appliedConfigs) { appliedConfigs[wv]?.extensions?.doNotTrackEnabled } ?: true
        loadUrlWithDnt(wv, url, dnt)
    }

    private fun loadUrlWithDnt(webView: WebView, url: String, doNotTrackEnabled: Boolean) {
        if (doNotTrackEnabled) {
            webView.loadUrl(url, mapOf("DNT" to "1"))
        } else {
            webView.loadUrl(url)
        }
    }

    fun toggleReaderMode(tabId: String, enabled: Boolean) {
        val wv = pool[tabId] ?: return
        wv.evaluateJavascript(if (enabled) READER_MODE_OVERLAY_JS else REMOVE_READER_MODE_OVERLAY_JS, null)
    }

    fun detectMediaItems(tabId: String, onResult: (List<DetectedMediaItem>) -> Unit) {
        val sniffed = capturedMediaByTab[tabId]?.values?.toList().orEmpty()
        val wv = pool[tabId]
        if (wv == null) {
            onResult(sniffed)
            return
        }
        wv.evaluateJavascript(MEDIA_SNIFFER_JS) { raw ->
            val fromJs = parseDetectedMediaJson(raw)
            // Prioritize direct JS/progressive URLs, then passively sniffed network streams
            val merged = LinkedHashMap<String, DetectedMediaItem>()
            (fromJs + sniffed).forEach { item ->
                // If we found real stream URLs, drop the generic fallback "Active MSE / Blob Stream" badge
                if (item.sourceLabel != "Active MSE / Blob Stream") {
                    merged.putIfAbsent(item.url, item)
                }
            }
            if (merged.isEmpty()) {
                fromJs.forEach { merged.putIfAbsent(it.url, it) }
            }
            val sorted = merged.values.sortedWith(
                compareByDescending<DetectedMediaItem> { mediaQualityRank(it) }
                    .thenBy { it.mediaType != "Video" }
            )
            onResult(sorted.take(40))
        }
    }

    private fun findActivityContext(ctx: Context): Activity? {
        var current: Context? = ctx
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun mediaQualityRank(item: DetectedMediaItem): Int {
        val label = "${item.sourceLabel} ${item.fileName}".lowercase()
        return when {
            label.contains("2160p") || label.contains("4k") -> 100
            label.contains("1440p") || label.contains("2k") -> 90
            label.contains("1080p") -> 80
            label.contains("720p") -> 70
            label.contains("480p") -> 55
            label.contains("360p") -> 45
            label.contains("240p") -> 30
            label.contains("144p") -> 20
            item.mediaType == "Audio" -> 40
            item.sourceLabel == "Active MSE / Blob Stream" -> 1
            else -> 35
        }
    }

    private fun recordSniffedMedia(tabId: String, rawUrl: String, isMainFrame: Boolean) {
        if (isMainFrame) return
        val lower = rawUrl.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return

        val map = capturedMediaByTab.getOrPut(tabId) { LinkedHashMap() }
        if (map.size >= 40) return

        // Handle YouTube / googlevideo.com adaptive & progressive streams
        if (lower.contains("googlevideo.com/videoplayback")) {
            if (lower.contains("&oad=") || lower.contains("adformat=") || lower.contains("&ctier=l")) return
            val parsedUri = runCatching { android.net.Uri.parse(rawUrl) }.getOrNull() ?: return
            val itag = parsedUri.getQueryParameter("itag").orEmpty()
            val mime = parsedUri.getQueryParameter("mime").orEmpty().ifBlank { "video/mp4" }
            val dedupeKey = "gv_${itag}_$mime"
            if (map.containsKey(dedupeKey)) return

            val cleanBuilder = parsedUri.buildUpon().clearQuery()
            parsedUri.queryParameterNames
                .filterNot { it in setOf("range", "rn", "rbuf", "ump", "srfvp", "sq") }
                .forEach { key ->
                    parsedUri.getQueryParameters(key).forEach { v -> cleanBuilder.appendQueryParameter(key, v) }
                }
            val cleanUrl = cleanBuilder.build().toString()
            val isAudio = mime.contains("audio", ignoreCase = true) || itag in setOf("140", "141", "249", "250", "251")
            val quality = when (itag) {
                "22" -> "720p HD MP4"
                "18" -> "360p MP4"
                "37" -> "1080p MP4"
                "137" -> "1080p Video"
                "136" -> "720p Video"
                "135" -> "480p Video"
                "134" -> "360p Video"
                "140", "141" -> "Audio M4A"
                "249", "250", "251" -> "Audio Opus"
                "248" -> "1080p WebM"
                "247" -> "720p WebM"
                else -> if (isAudio) "Audio Stream" else "Video Stream"
            }
            val ext = if (isAudio) ".m4a" else if (mime.contains("webm")) ".webm" else ".mp4"
            synchronized(map) {
                map[dedupeKey] = DetectedMediaItem(
                    url = cleanUrl,
                    fileName = "youtube_${itag.ifBlank { "stream" }}$ext",
                    mediaType = if (isAudio) "Audio" else "Video",
                    mimeType = mime,
                    sourceLabel = "YouTube · $quality"
                )
            }
            return
        }

        if (!mediaUrlRegex.containsMatchIn(rawUrl)) return
        if (map.containsKey(rawUrl)) return

        val (mediaType, mimeType) = when {
            lower.contains(".m3u8") -> "Stream" to "application/x-mpegURL"
            lower.contains(".mpd") -> "Stream" to "application/dash+xml"
            lower.contains(".mp3") -> "Audio" to "audio/mpeg"
            lower.contains(".m4a") || lower.contains(".aac") -> "Audio" to "audio/mp4"
            lower.contains(".wav") -> "Audio" to "audio/wav"
            lower.contains(".ogg") || lower.contains(".opus") -> "Audio" to "audio/ogg"
            lower.contains(".flac") -> "Audio" to "audio/flac"
            lower.contains(".webm") -> "Video" to "video/webm"
            else -> "Video" to "video/mp4"
        }
        val fileName = runCatching {
            android.net.Uri.parse(rawUrl).lastPathSegment?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "media_stream.${if (mediaType == "Audio") "mp3" else "mp4"}"

        synchronized(map) {
            map[rawUrl] = DetectedMediaItem(
                url = rawUrl,
                fileName = fileName.take(96),
                mediaType = mediaType,
                mimeType = mimeType,
                sourceLabel = "Network Stream"
            )
        }
    }

    private fun mapAndroidWebError(url: String, code: Int, description: String): VeltoPageError {
        return when (code) {
            WebViewClient.ERROR_HOST_LOOKUP -> VeltoPageError(
                url = url,
                codeLabel = "VELTO-DNS-404",
                title = "Site Address Not Found",
                message = "Velto-Browser couldn't locate this server. Check the web address for typos or verify your DNS/VPN connection.",
                isOffline = true
            )
            WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT -> VeltoPageError(
                url = url,
                codeLabel = "VELTO-NET-TIMEOUT",
                title = "Connection Timed Out",
                message = "The site took too long to respond through your current connection or VPN relay.",
                isOffline = true
            )
            WebViewClient.ERROR_UNSUPPORTED_SCHEME, WebViewClient.ERROR_BAD_URL -> VeltoPageError(
                url = url,
                codeLabel = "VELTO-URL-400",
                title = "Invalid Web Address",
                message = "Velto-Browser couldn't understand this link format. Check the address and try again."
            )
            else -> VeltoPageError(
                url = url,
                codeLabel = "VELTO-ERR-$code",
                title = "Unable to Open Page",
                message = description.takeIf { it.isNotBlank() }?.let {
                    "Velto-Browser encountered an issue loading this page ($it)."
                } ?: "This site couldn't be reached right now. Check your network or try reloading.",
                isOffline = code == WebViewClient.ERROR_IO
            )
        }
    }

    private fun mapHttpStatusError(url: String, statusCode: Int, reasonPhrase: String): VeltoPageError {
        return when (statusCode) {
            404 -> VeltoPageError(
                url = url,
                codeLabel = "404 NOT FOUND",
                title = "This Page Isn't Here",
                message = "The requested page doesn't exist on this server anymore or the link may have moved.",
                isNotFound = true
            )
            403 -> VeltoPageError(
                url = url,
                codeLabel = "403 FORBIDDEN",
                title = "Access Denied",
                message = "This server refused access to the requested page. You may need to sign in or switch your VPN region."
            )
            401 -> VeltoPageError(
                url = url,
                codeLabel = "401 UNAUTHORIZED",
                title = "Sign-In Required",
                message = "This site requires authentication before viewing this page."
            )
            500, 502, 503, 504 -> VeltoPageError(
                url = url,
                codeLabel = "$statusCode SERVER ERROR",
                title = "Server Temporarily Unavailable",
                message = "The website's server is having trouble right now${if (reasonPhrase.isNotBlank()) " ($reasonPhrase)" else ""}. Try refreshing in a moment."
            )
            else -> VeltoPageError(
                url = url,
                codeLabel = "HTTP $statusCode",
                title = "Page Returned an Error",
                message = reasonPhrase.ifBlank { "The server returned status $statusCode for this address." }
            )
        }
    }

    private fun parseDetectedMediaJson(raw: String?): List<DetectedMediaItem> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return runCatching {
            val unquoted = org.json.JSONTokener(raw).nextValue() as? String ?: return emptyList()
            val arr = JSONArray(unquoted)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("url").trim()
                    if (url.isBlank()) continue
                    add(
                        DetectedMediaItem(
                            url = url,
                            fileName = o.optString("fileName", "media_file"),
                            mediaType = o.optString("mediaType", "Video"),
                            mimeType = o.optString("mimeType", "video/mp4"),
                            sourceLabel = o.optString("sourceLabel", "Web Page")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun destroyTab(tabId: String) {
        capturedMediaByTab.remove(tabId)
        tabCallbacks.remove(tabId)
        mutedTabIds.remove(tabId)
        contextWrappers.remove(tabId)?.let { wrapper ->
            wrapper.baseContext = wrapper.applicationContext
        }
        pool.remove(tabId)?.apply {
            synchronized(appliedConfigs) {
                appliedConfigs.remove(this)
            }
            stopLoading()
            clearHistory()
            destroy()
        }
    }

    fun clearAllCachesAndFormData() {
        pool.values.forEach { webView ->
            runCatching {
                webView.clearCache(true)
                webView.clearFormData()
            }
        }
    }

    fun clearAllCookies() {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.removeSessionCookies(null)
            cookieManager.flush()
        }
    }

    private fun evaluateRequest(
        host: String,
        fullUrl: String,
        adBlockEnabled: Boolean,
        trackerShieldEnabled: Boolean,
        youtubeBlockerActive: Boolean,
        safeBrowsingEnabled: Boolean
    ): RequestBlockDecision {
        if (!adBlockEnabled && !trackerShieldEnabled && !youtubeBlockerActive && !safeBrowsingEnabled) {
            return RequestBlockDecision(false)
        }

        if (safeBrowsingEnabled && host.isNotEmpty()) {
            findMatchingHost(host, malwareHosts)?.let { matched ->
                return RequestBlockDecision(true, ShieldBlockCategory.MALWARE, matched, 120_000L)
            }
        }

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
        }

        if (trackerShieldEnabled && host.isNotEmpty()) {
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
        isIncognito: Boolean,
        doNotTrackEnabled: Boolean = true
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
            if (doNotTrackEnabled && conn.getRequestProperty("DNT").isNullOrBlank()) {
                conn.setRequestProperty("DNT", "1")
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

    internal fun isLocalOrPrivateHost(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (host.isEmpty()) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host == "::1") {
            return true
        }
        if (host.startsWith("192.168.") || host.startsWith("10.")) return true
        if (host.startsWith("172.")) {
            val secondOctet = host.removePrefix("172.").substringBefore('.').toIntOrNull()
            if (secondOctet != null && secondOctet in 16..31) return true
        }
        return false
    }
}
