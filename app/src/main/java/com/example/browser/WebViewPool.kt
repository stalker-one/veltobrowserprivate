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
import com.example.model.DetectedMediaItem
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
import org.json.JSONArray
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
            var mediaExt = /\.(mp4|m3u8|webm|mov|mkv|avi|mp3|m4a|wav|ogg|flac|aac|opus)(\?|#|$)/i;
            function classify(url, hintType) {
                var u = (url || '').toLowerCase();
                if (u.indexOf('.m3u8') !== -1) return { mediaType: 'Stream', mimeType: 'application/x-mpegURL' };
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
            function addItem(rawUrl, sourceLabel, hintType) {
                if (!rawUrl || rawUrl.indexOf('blob:') === 0 || rawUrl.indexOf('data:') === 0) return;
                var abs = rawUrl;
                try { abs = new URL(rawUrl, location.href).href; } catch (e) { return; }
                if (abs.indexOf('http://') !== 0 && abs.indexOf('https://') !== 0) return;
                if (seen[abs]) return;
                seen[abs] = true;
                var c = classify(abs, hintType);
                var name = 'media_file';
                try {
                    var seg = new URL(abs).pathname.split('/').pop();
                    if (seg) name = decodeURIComponent(seg);
                } catch (e) {}
                if (name.indexOf('.') === -1) {
                    name += c.mediaType === 'Audio' ? '.mp3' : (c.mediaType === 'Stream' ? '.m3u8' : '.mp4');
                }
                results.push({ url: abs, fileName: name.slice(0, 96), mediaType: c.mediaType, mimeType: c.mimeType, sourceLabel: sourceLabel });
            }
            var videos = document.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
                var v = videos[i];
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
            var links = document.querySelectorAll('a[href]');
            for (var n = 0; n < links.length; n++) {
                var href = links[n].getAttribute('href') || '';
                if (mediaExt.test(href)) addItem(href, 'Page Link', '');
            }
            if (window.performance && performance.getEntriesByType) {
                var entries = performance.getEntriesByType('resource') || [];
                for (var r = 0; r < entries.length; r++) {
                    var e = entries[r];
                    if (e && e.name && (e.initiatorType === 'video' || e.initiatorType === 'audio' || mediaExt.test(e.name))) {
                        addItem(e.name, 'Network Stream', e.initiatorType === 'audio' ? 'audio' : 'video');
                    }
                }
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
                var inputs = document.querySelectorAll('form input, input[type="email"], input[type="password"], input[type="text"], textarea, select');
                var visibleCount = 0;
                for (var i = 0; i < inputs.length; i++) {
                    var t = (inputs[i].type || 'text').toLowerCase();
                    if (t === 'hidden' || t === 'submit' || t === 'button' || t === 'search') continue;
                    var r = inputs[i].getBoundingClientRect ? inputs[i].getBoundingClientRect() : null;
                    if (r && r.width > 0 && r.height > 0) visibleCount++;
                    if (visibleCount >= 2) break;
                }
                if (visibleCount < 2) return;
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
                        fetchViaVpnProxy(uri.toString(), request, activeProxy, isIncognito, flags.doNotTrackEnabled)?.let {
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
                    // Allow user-initiated window links inside the same tab
                    val hitTest = view?.hitTestResult
                    val targetUrl = hitTest?.extra
                    if (!targetUrl.isNullOrBlank() && (targetUrl.startsWith("http://") || targetUrl.startsWith("https://"))) {
                        loadUrlWithDnt(view, targetUrl, flags.doNotTrackEnabled)
                    }
                    return false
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
        val wv = pool[tabId]
        if (wv == null) {
            onResult(emptyList())
            return
        }
        wv.evaluateJavascript(MEDIA_SNIFFER_JS) { raw ->
            val parsed = parseDetectedMediaJson(raw)
            onResult(parsed)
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
}
