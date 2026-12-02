package com.example.data

import android.content.Context
import com.example.model.BookmarkItem
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.model.ExtensionItem
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.SearchEngine
import com.example.model.SpeedDialItem
import com.example.model.DiscoverArticle
import com.example.model.BrowserSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

class BrowserRepository(context: Context) {

    private val prefs = context.getSharedPreferences("velto_browser_prefs", Context.MODE_PRIVATE)

    private val geminiModel by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    fun streamAiResponse(prompt: String): Flow<String> {
        return geminiModel.generateContentStream(prompt).map { chunk ->
            chunk.text.orEmpty()
        }
    }

    fun defaultSpeedDial(): List<SpeedDialItem> = listOf(
        SpeedDialItem("sd_1", "GitHub", "https://github.com", "GH", "Code & Repos", 0),
        SpeedDialItem("sd_2", "Wikipedia", "https://www.wikipedia.org", "W", "Encyclopedia", 1),
        SpeedDialItem("sd_3", "Hacker News", "https://news.ycombinator.com", "Y", "Tech Forum", 4),
        SpeedDialItem("sd_4", "MDN Docs", "https://developer.mozilla.org", "MDN", "Web Standards", 2),
        SpeedDialItem("sd_5", "Stack Overflow", "https://stackoverflow.com", "SO", "Q&A Dev", 5),
        SpeedDialItem("sd_6", "Android Dev", "https://developer.android.com", "AD", "Jetpack & Kotlin", 3),
        SpeedDialItem("sd_7", "Dribbble", "https://dribbble.com", "DR", "UI Inspiration", 6),
        SpeedDialItem("sd_8", "YouTube", "https://m.youtube.com", "YT", "Video Stream", 7)
    )

    fun defaultDiscoverFeed(): List<DiscoverArticle> = listOf(
        DiscoverArticle(
            id = "art_1",
            title = "Next-Gen WebAssembly & Edge Runtimes Cut Page Hydration by 64%",
            source = "Velto Tech Weekly",
            category = "Engineering",
            readTime = "4 min read",
            url = "https://developer.mozilla.org",
            summary = "Browser vendors are converging on zero-overhead Wasm component models and instant streaming hydration.",
            accentIndex = 0
        ),
        DiscoverArticle(
            id = "art_2",
            title = "Material You Adaptive Layouts: Designing Fluid Chrome for Foldables",
            source = "Design Systems Digest",
            category = "UI & UX",
            readTime = "6 min read",
            url = "https://m3.material.io",
            summary = "One-handed bottom omniboxes and responsive list-detail panes boost thumb ergonomics on modern Android devices.",
            accentIndex = 1
        ),
        DiscoverArticle(
            id = "art_3",
            title = "How Tracker Fingerprinting Works — And Why Zero-Latency Shields Stop It",
            source = "Privacy Watch",
            category = "Security",
            readTime = "5 min read",
            url = "https://www.eff.org",
            summary = "Canvas entropy randomization and CNAME cloaking defense now block 99.4% of cross-site telemetry scripts.",
            accentIndex = 3
        ),
        DiscoverArticle(
            id = "art_4",
            title = "Turbo Data Compression Engines Bring Instant Loading on 4G & 5G Edge",
            source = "Mobile Net Lab",
            category = "Performance",
            readTime = "3 min read",
            url = "https://web.dev",
            summary = "Smart image transcoding and predictive DNS prefetching save hundreds of megabytes per week.",
            accentIndex = 2
        )
    )

    fun loadSettings(): BrowserSettings {
        val raw = prefs.getString("settings_json", null) ?: return BrowserSettings()
        return try {
            val obj = JSONObject(raw)
            BrowserSettings(
                isDarkMode = obj.optBoolean("isDarkMode", false),
                showBookmarksBar = obj.optBoolean("showBookmarksBar", true),
                zoomPercent = obj.optInt("zoomPercent", 100).coerceIn(75, 150),
                isBottomAddressBar = obj.optBoolean("isBottomAddressBar", false),
                isDesktopSite = obj.optBoolean("isDesktopSite", false),
                adBlockerEnabled = obj.optBoolean("adBlockerEnabled", true),
                trackerShieldEnabled = obj.optBoolean("trackerShieldEnabled", true),
                httpsOnlyEnabled = obj.optBoolean("httpsOnlyEnabled", true),
                searchEngine = SearchEngine.entries.firstOrNull {
                    it.name == obj.optString("searchEngine", SearchEngine.GOOGLE.name)
                } ?: SearchEngine.GOOGLE,
                downloadsDirectory = obj.optString(
                    "downloadsDirectory",
                    "/storage/emulated/0/Download/Velto"
                ),
                turboEngineEnabled = obj.optBoolean("turboEngineEnabled", true),
                wallpaperIndex = obj.optInt("wallpaperIndex", 0)
            )
        } catch (_: Exception) {
            BrowserSettings()
        }
    }

    fun saveSettings(settings: BrowserSettings) {
        val obj = JSONObject().apply {
            put("isDarkMode", settings.isDarkMode)
            put("showBookmarksBar", settings.showBookmarksBar)
            put("zoomPercent", settings.zoomPercent)
            put("isBottomAddressBar", settings.isBottomAddressBar)
            put("isDesktopSite", settings.isDesktopSite)
            put("adBlockerEnabled", settings.adBlockerEnabled)
            put("trackerShieldEnabled", settings.trackerShieldEnabled)
            put("httpsOnlyEnabled", settings.httpsOnlyEnabled)
            put("searchEngine", settings.searchEngine.name)
            put("downloadsDirectory", settings.downloadsDirectory)
            put("turboEngineEnabled", settings.turboEngineEnabled)
            put("wallpaperIndex", settings.wallpaperIndex)
        }
        prefs.edit().putString("settings_json", obj.toString()).apply()
    }

    fun loadBookmarks(): List<BookmarkItem> {
        val raw = prefs.getString("bookmarks_json", null)
        if (raw == null) {
            val defaults = defaultBookmarks()
            saveBookmarks(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                BookmarkItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    url = o.getString("url"),
                    folder = o.getString("folder"),
                    createdAt = o.optString("createdAt", "Today")
                )
            }
        } catch (_: Exception) {
            defaultBookmarks()
        }
    }

    fun saveBookmarks(items: List<BookmarkItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("url", item.url)
                put("folder", item.folder)
                put("createdAt", item.createdAt)
            })
        }
        prefs.edit().putString("bookmarks_json", arr.toString()).apply()
    }

    private fun defaultBookmarks(): List<BookmarkItem> = listOf(
        BookmarkItem("bm_1", "GitHub Explore", "https://github.com/explore", "Bookmarks Bar", "Today"),
        BookmarkItem("bm_2", "MDN Web Docs", "https://developer.mozilla.org", "Bookmarks Bar", "Today"),
        BookmarkItem("bm_3", "Android Developers", "https://developer.android.com", "Development", "Yesterday"),
        BookmarkItem("bm_4", "Kotlin Documentation", "https://kotlinlang.org/docs/home.html", "Development", "Dec 1"),
        BookmarkItem("bm_5", "Material Design 3", "https://m3.material.io", "Work & Design", "Nov 29"),
        BookmarkItem("bm_6", "Dribbble Shots", "https://dribbble.com", "Work & Design", "Nov 28"),
        BookmarkItem("bm_7", "Hacker News", "https://news.ycombinator.com", "Reading List", "Today"),
        BookmarkItem("bm_8", "Wikipedia Featured", "https://en.wikipedia.org", "Reading List", "Nov 27")
    )

    fun loadHistory(): List<HistoryItem> {
        val raw = prefs.getString("history_json", null)
        if (raw == null) {
            val defaults = defaultHistory()
            saveHistory(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                HistoryItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    url = o.getString("url"),
                    timeLabel = o.getString("timeLabel"),
                    group = HistoryGroup.entries.firstOrNull {
                        it.name == o.optString("group", HistoryGroup.TODAY.name)
                    } ?: HistoryGroup.TODAY
                )
            }
        } catch (_: Exception) {
            defaultHistory()
        }
    }

    fun saveHistory(items: List<HistoryItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("url", item.url)
                put("timeLabel", item.timeLabel)
                put("group", item.group.name)
            })
        }
        prefs.edit().putString("history_json", arr.toString()).apply()
    }

    private fun defaultHistory(): List<HistoryItem> = listOf(
        HistoryItem("h_1", "Velto-Browser Start Hub", "velto://start", "10:42 AM", HistoryGroup.TODAY),
        HistoryItem("h_2", "Material Design 3 — Adaptive Navigation", "https://m3.material.io", "10:15 AM", HistoryGroup.TODAY),
        HistoryItem("h_3", "GitHub · Jetpack Compose Samples", "https://github.com/android/compose-samples", "09:38 AM", HistoryGroup.TODAY),
        HistoryItem("h_4", "MDN Web Docs · CSS Grid Layout", "https://developer.mozilla.org", "08:50 AM", HistoryGroup.TODAY),
        HistoryItem("h_5", "Hacker News · Show HN: Edge AI", "https://news.ycombinator.com", "Yesterday, 8:14 PM", HistoryGroup.YESTERDAY),
        HistoryItem("h_6", "Stack Overflow · Kotlin Coroutines Flow", "https://stackoverflow.com", "Yesterday, 4:02 PM", HistoryGroup.YESTERDAY),
        HistoryItem("h_7", "Wikipedia · History of Web Browsers", "https://en.wikipedia.org", "Yesterday, 1:25 PM", HistoryGroup.YESTERDAY)
    )

    fun defaultDownloads(): List<DownloadItem> = listOf(
        DownloadItem(
            id = "dl_1",
            fileName = "velto-sdk-v4.2-release.zip",
            url = "https://cdn.velto.dev/sdk/velto-sdk-v4.2-release.zip",
            totalMb = 128.0f,
            downloadedMb = 86.4f,
            speedMbps = 18.4f,
            status = DownloadStatus.DOWNLOADING,
            fileType = "ZIP"
        ),
        DownloadItem(
            id = "dl_2",
            fileName = "material-you-ui-kit-2026.fig",
            url = "https://design.velto.dev/assets/material-you-ui-kit.fig",
            totalMb = 64.5f,
            downloadedMb = 29.0f,
            speedMbps = 0f,
            status = DownloadStatus.PAUSED,
            fileType = "FIG"
        ),
        DownloadItem(
            id = "dl_3",
            fileName = "compose-architecture-whitepaper.pdf",
            url = "https://developer.android.com/whitepaper.pdf",
            totalMb = 14.2f,
            downloadedMb = 14.2f,
            speedMbps = 0f,
            status = DownloadStatus.COMPLETED,
            fileType = "PDF"
        ),
        DownloadItem(
            id = "dl_4",
            fileName = "jetbrains-mono-nerdfont-bundle.tar.gz",
            url = "https://github.com/ryanoasis/nerd-fonts/releases/jetbrains.tar.gz",
            totalMb = 42.8f,
            downloadedMb = 42.8f,
            speedMbps = 0f,
            status = DownloadStatus.COMPLETED,
            fileType = "TAR"
        )
    )

    fun loadExtensions(): List<ExtensionItem> {
        val raw = prefs.getString("extensions_json", null)
        if (raw == null) {
            val defaults = defaultExtensions()
            saveExtensions(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                ExtensionItem(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    author = o.getString("author"),
                    description = o.getString("description"),
                    version = o.getString("version"),
                    rating = o.getString("rating"),
                    usersCount = o.getString("usersCount"),
                    category = o.getString("category"),
                    isInstalled = o.getBoolean("isInstalled"),
                    isEnabled = o.getBoolean("isEnabled"),
                    accentIndex = o.getInt("accentIndex")
                )
            }
        } catch (_: Exception) {
            defaultExtensions()
        }
    }

    fun saveExtensions(items: List<ExtensionItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("author", item.author)
                put("description", item.description)
                put("version", item.version)
                put("rating", item.rating)
                put("usersCount", item.usersCount)
                put("category", item.category)
                put("isInstalled", item.isInstalled)
                put("isEnabled", item.isEnabled)
                put("accentIndex", item.accentIndex)
            })
        }
        prefs.edit().putString("extensions_json", arr.toString()).apply()
    }

    private fun defaultExtensions(): List<ExtensionItem> = listOf(
        ExtensionItem(
            id = "ext_adblock",
            name = "Velto AdBlock Ultra",
            author = "Velto Security Labs",
            description = "Zero-overhead ad, popup, and tracker blocking engine with custom filter lists and YouTube sponsor skipping.",
            version = "4.8.2",
            rating = "4.9",
            usersCount = "2.4M+",
            category = "Privacy",
            isInstalled = true,
            isEnabled = true,
            accentIndex = 3
        ),
        ExtensionItem(
            id = "ext_darkreader",
            name = "Dark Reader Pro",
            author = "Nocturne Works",
            description = "Dynamic dark mode for every website with adaptive OLED contrast, sepia filters, and per-site brightness.",
            version = "5.1.0",
            rating = "4.8",
            usersCount = "1.9M+",
            category = "Appearance",
            isInstalled = true,
            isEnabled = false,
            accentIndex = 2
        ),
        ExtensionItem(
            id = "ext_sniffer",
            name = "UC-Style Media Sniffer",
            author = "StreamForge",
            description = "Detects downloadable HLS video, audio streams, and high-res images on active tabs for 1-tap Turbo Downloads.",
            version = "3.4.1",
            rating = "4.7",
            usersCount = "980K+",
            category = "Productivity",
            isInstalled = true,
            isEnabled = true,
            accentIndex = 1
        ),
        ExtensionItem(
            id = "ext_ai_summarizer",
            name = "Velto AI Page Summarizer",
            author = "Velto Intelligence",
            description = "Instant Gemini-powered key takeaways, TL;DR briefs, and smart Q&A for any article or webpage.",
            version = "2.6.0",
            rating = "4.9",
            usersCount = "1.2M+",
            category = "AI & Tools",
            isInstalled = true,
            isEnabled = true,
            accentIndex = 0
        ),
        ExtensionItem(
            id = "ext_json",
            name = "JSON & API Formatter",
            author = "DevCraft Studio",
            description = "Syntax-highlighted collapsible JSON tree viewer, schema inspector, and copy-path utility for REST endpoints.",
            version = "2.1.4",
            rating = "4.8",
            usersCount = "640K+",
            category = "Developer",
            isInstalled = false,
            isEnabled = false,
            accentIndex = 4
        ),
        ExtensionItem(
            id = "ext_grammar",
            name = "Grammar & Tone Guard",
            author = "Lexicon AI",
            description = "Real-time clarity, grammar, and tone refinement across web forms, emails, and developer comments.",
            version = "3.0.7",
            rating = "4.7",
            usersCount = "790K+",
            category = "Writing",
            isInstalled = false,
            isEnabled = false,
            accentIndex = 5
        )
    )
}
