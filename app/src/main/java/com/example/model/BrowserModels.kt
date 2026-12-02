package com.example.model

import androidx.compose.runtime.Immutable

enum class PlatformMode(val label: String) {
    DESKTOP_UI("Desktop UI"),
    ANDROID_APP("Android App"),
    ANDROID_FULLSCREEN("Android Fullscreen")
}

sealed class VeltoPage(val url: String, val title: String) {
    data object Start : VeltoPage("velto://start", "New Tab")
    data object Tabs : VeltoPage("velto://tabs", "Tabs")
    data object Incognito : VeltoPage("velto://incognito", "Private Incognito")
    data object Bookmarks : VeltoPage("velto://bookmarks", "Bookmarks")
    data object History : VeltoPage("velto://history", "History")
    data object Downloads : VeltoPage("velto://downloads", "Downloads")
    data object Extensions : VeltoPage("velto://extensions", "Extensions")
    data object Settings : VeltoPage("velto://settings", "Settings")
    data class Web(val webUrl: String, val pageTitle: String = webUrl) : VeltoPage(webUrl, pageTitle)

    companion object {
        fun fromUrl(url: String, fallbackTitle: String = url): VeltoPage {
            return when (url.trim().lowercase()) {
                "velto://start" -> Start
                "velto://tabs" -> Tabs
                "velto://incognito" -> Incognito
                "velto://bookmarks" -> Bookmarks
                "velto://history" -> History
                "velto://downloads" -> Downloads
                "velto://extensions" -> Extensions
                "velto://settings" -> Settings
                else -> Web(url, fallbackTitle)
            }
        }
    }
}

@Immutable
data class BrowserTab(
    val id: String,
    val url: String,
    val title: String,
    val isIncognito: Boolean = false,
    val backStack: List<String> = emptyList(),
    val forwardStack: List<String> = emptyList(),
    val trackersBlocked: Int = 0,
    val isLoading: Boolean = false,
    val loadProgress: Int = 0
)

@Immutable
data class SpeedDialItem(
    val id: String,
    val title: String,
    val url: String,
    val badge: String,
    val colorIndex: Int
)

@Immutable
data class BookmarkItem(
    val id: String,
    val title: String,
    val url: String,
    val folder: String,
    val createdAt: String
)

enum class HistoryGroup(val label: String) {
    TODAY("Today"),
    EARLIER("Earlier")
}

@Immutable
data class HistoryItem(
    val id: String,
    val title: String,
    val url: String,
    val timeLabel: String,
    val group: HistoryGroup
)

enum class DownloadStatus(val label: String) {
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed")
}

@Immutable
data class DownloadItem(
    val id: String,
    val systemDownloadId: Long,
    val fileName: String,
    val url: String,
    val totalMb: Float,
    val downloadedMb: Float,
    val status: DownloadStatus,
    val fileType: String
) {
    val progress: Float
        get() = if (totalMb <= 0f) 0f else (downloadedMb / totalMb).coerceIn(0f, 1f)
}

@Immutable
data class ExtensionItem(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val capabilitySummary: String,
    val category: String,
    val isEnabled: Boolean,
    val accentIndex: Int
)

enum class SettingsSection(val label: String) {
    APPEARANCE("Appearance & Themes"),
    PRIVACY("Privacy & Velto Shield"),
    SEARCH("Search Engine"),
    DOWNLOADS("Downloads"),
    UPDATES("App Updates & Local APK")
}

enum class SearchEngine(val label: String, val searchUrlTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s")
}

@Immutable
data class BrowserSettings(
    val isDarkMode: Boolean = false,
    val showBookmarksBar: Boolean = true,
    val zoomPercent: Int = 100,
    val isBottomAddressBar: Boolean = false,
    val isDesktopSite: Boolean = false,
    val adBlockerEnabled: Boolean = true,
    val trackerShieldEnabled: Boolean = true,
    val httpsOnlyEnabled: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val wallpaperIndex: Int = 0
)

@Immutable
data class LocalApkInspection(
    val fileName: String,
    val packageName: String?,
    val versionName: String?,
    val versionCode: Long?,
    val isCompatiblePackage: Boolean,
    val isNewerOrSame: Boolean,
    val statusMessage: String
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}
