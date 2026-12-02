package com.example.data

import android.content.Context
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.model.ExtensionItem
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.SearchEngine
import com.example.model.SpeedDialItem
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

class BrowserRepository(context: Context) {

    private val prefs = context.getSharedPreferences("velto_browser_prefs_v2", Context.MODE_PRIVATE)

    private val geminiModel by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    fun streamAiResponse(prompt: String): Flow<String> {
        return geminiModel.generateContentStream(prompt).map { chunk ->
            chunk.text.orEmpty()
        }
    }

    fun loadSpeedDial(): List<SpeedDialItem> {
        val raw = prefs.getString("speed_dial_json", null)
        if (raw == null) {
            val defaults = defaultSpeedDial()
            saveSpeedDial(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                SpeedDialItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    url = o.getString("url"),
                    badge = o.getString("badge"),
                    colorIndex = o.getInt("colorIndex")
                )
            }
        } catch (_: Exception) {
            defaultSpeedDial()
        }
    }

    fun saveSpeedDial(items: List<SpeedDialItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("url", item.url)
                put("badge", item.badge)
                put("colorIndex", item.colorIndex)
            })
        }
        prefs.edit().putString("speed_dial_json", arr.toString()).apply()
    }

    private fun defaultSpeedDial(): List<SpeedDialItem> = listOf(
        SpeedDialItem("sd_google", "Google", "https://www.google.com", "G", 0),
        SpeedDialItem("sd_github", "GitHub", "https://github.com", "GH", 2),
        SpeedDialItem("sd_wiki", "Wikipedia", "https://www.wikipedia.org", "W", 1),
        SpeedDialItem("sd_youtube", "YouTube", "https://m.youtube.com", "YT", 6)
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
            put("wallpaperIndex", settings.wallpaperIndex)
        }
        prefs.edit().putString("settings_json", obj.toString()).apply()
    }

    fun loadBookmarks(): List<BookmarkItem> {
        val raw = prefs.getString("bookmarks_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                BookmarkItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    url = o.getString("url"),
                    folder = o.getString("folder"),
                    createdAt = o.optString("createdAt", "Saved")
                )
            }
        } catch (_: Exception) {
            emptyList()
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

    fun loadHistory(): List<HistoryItem> {
        val raw = prefs.getString("history_json", null) ?: return emptyList()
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
            emptyList()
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

    fun loadDownloads(): List<DownloadItem> {
        val raw = prefs.getString("downloads_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                DownloadItem(
                    id = o.getString("id"),
                    systemDownloadId = o.optLong("systemDownloadId", -1L),
                    fileName = o.getString("fileName"),
                    url = o.getString("url"),
                    totalMb = o.optDouble("totalMb", 0.0).toFloat(),
                    downloadedMb = o.optDouble("downloadedMb", 0.0).toFloat(),
                    status = DownloadStatus.entries.firstOrNull {
                        it.name == o.optString("status", DownloadStatus.COMPLETED.name)
                    } ?: DownloadStatus.COMPLETED,
                    fileType = o.optString("fileType", "FILE")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveDownloads(items: List<DownloadItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("systemDownloadId", item.systemDownloadId)
                put("fileName", item.fileName)
                put("url", item.url)
                put("totalMb", item.totalMb.toDouble())
                put("downloadedMb", item.downloadedMb.toDouble())
                put("status", item.status.name)
                put("fileType", item.fileType)
            })
        }
        prefs.edit().putString("downloads_json", arr.toString()).apply()
    }

    fun loadExtensions(settings: BrowserSettings): List<ExtensionItem> {
        val darkReaderEnabled = prefs.getBoolean("ext_darkreader_enabled", false)
        return listOf(
            ExtensionItem(
                id = "ext_adblock",
                name = "Velto Ad & Tracker Blocker",
                version = "2.1.0",
                description = "Actively intercepts and blocks ad networks and cross-site tracker scripts inside the browser engine.",
                capabilitySummary = "Active network request filtering",
                category = "Privacy",
                isEnabled = settings.adBlockerEnabled && settings.trackerShieldEnabled,
                accentIndex = 3
            ),
            ExtensionItem(
                id = "ext_darkreader",
                name = "Dark Reader",
                version = "2.0.4",
                description = "Applies an adaptive dark stylesheet directly to loaded webpages for comfortable night reading.",
                capabilitySummary = "Live CSS page theme injection",
                category = "Appearance",
                isEnabled = darkReaderEnabled,
                accentIndex = 2
            ),
            ExtensionItem(
                id = "ext_ai_summarizer",
                name = "Velto AI Page Summarizer",
                version = "1.4.0",
                description = "Uses Gemini via Firebase AI Logic to summarize the active webpage or answer questions about it.",
                capabilitySummary = "Gemini streaming page analysis",
                category = "AI Engine",
                isEnabled = true,
                accentIndex = 0
            ),
            ExtensionItem(
                id = "ext_desktop_view",
                name = "Desktop View Enhancer",
                version = "1.2.0",
                description = "Switches WebView User-Agent and viewport scaling to full desktop layout on any site.",
                capabilitySummary = "Desktop User-Agent & wide viewport",
                category = "Layout",
                isEnabled = settings.isDesktopSite,
                accentIndex = 1
            ),
            ExtensionItem(
                id = "ext_https_guard",
                name = "HTTPS Upgrade Guard",
                version = "1.3.0",
                description = "Automatically upgrades insecure HTTP addresses to encrypted HTTPS connections before loading.",
                capabilitySummary = "Automatic TLS URL enforcement",
                category = "Security",
                isEnabled = settings.httpsOnlyEnabled,
                accentIndex = 4
            )
        )
    }

    fun setDarkReaderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("ext_darkreader_enabled", enabled).apply()
    }

    fun isDarkReaderEnabled(): Boolean = prefs.getBoolean("ext_darkreader_enabled", false)

    fun loadTotalTrackersBlocked(): Int = prefs.getInt("total_trackers_blocked", 0)

    fun saveTotalTrackersBlocked(count: Int) {
        prefs.edit().putInt("total_trackers_blocked", count).apply()
    }
}
