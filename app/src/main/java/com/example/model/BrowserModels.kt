package com.example.model

enum class PlatformMode(val label: String) {
    DESKTOP_UI("Desktop UI"),
    ANDROID_APP("Android App"),
    ANDROID_FULLSCREEN("Android Fullscreen")
}

sealed class VeltoPage(val url: String, val title: String) {
    data object Start : VeltoPage("velto://start", "Velto Start")
    data object Tabs : VeltoPage("velto://tabs", "Tab Switcher")
    data object Incognito : VeltoPage("velto://incognito", "Private Incognito")
    data object Bookmarks : VeltoPage("velto://bookmarks", "Bookmarks Manager")
    data object History : VeltoPage("velto://history", "Browsing History")
    data object Downloads : VeltoPage("velto://downloads", "Turbo Downloads")
    data object Extensions : VeltoPage("velto://extensions", "Extensions Store")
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

data class BrowserTab(
    val id: String,
    val url: String,
    val title: String,
    val isIncognito: Boolean = false,
    val backStack: List<String> = emptyList(),
    val forwardStack: List<String> = emptyList(),
    val trackersBlocked: Int = 14,
    val isLoading: Boolean = false
)

data class SpeedDialItem(
    val id: String,
    val title: String,
    val url: String,
    val badge: String,
    val subtitle: String,
    val colorIndex: Int
)

data class DiscoverArticle(
    val id: String,
    val title: String,
    val source: String,
    val category: String,
    val readTime: String,
    val url: String,
    val summary: String,
    val accentIndex: Int
)

data class BookmarkItem(
    val id: String,
    val title: String,
    val url: String,
    val folder: String,
    val createdAt: String
)

enum class HistoryGroup(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday")
}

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
    COMPLETED("Completed")
}

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed")
}

data class DownloadItem(
    val id: String,
    val fileName: String,
    val url: String,
    val totalMb: Float,
    val downloadedMb: Float,
    val speedMbps: Float,
    val status: DownloadStatus,
    val fileType: String
) {
    val progress: Float
        get() = if (totalMb <= 0f) 0f else (downloadedMb / totalMb).coerceIn(0f, 1f)
}

data class ExtensionItem(
    val id: String,
    val name: String,
    val author: String,
    val description: String,
    val version: String,
    val rating: String,
    val usersCount: String,
    val category: String,
    val isInstalled: Boolean,
    val isEnabled: Boolean,
    val accentIndex: Int
)

enum class SettingsSection(val label: String) {
    APPEARANCE("Appearance & Themes"),
    PRIVACY("Privacy & Velto Shield"),
    SEARCH("Search Engine"),
    DOWNLOADS("Downloads"),
    ABOUT("About Velto-Browser")
}

enum class SearchEngine(val label: String, val searchUrlTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s")
}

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
    val downloadsDirectory: String = "/storage/emulated/0/Download/Velto",
    val turboEngineEnabled: Boolean = true,
    val wallpaperIndex: Int = 0
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}
