package com.example.model

import androidx.compose.runtime.Immutable

enum class PlatformMode(val label: String) {
    ANDROID_FULLSCREEN("Android Fullscreen"),
    DESKTOP_UI("Desktop UI")
}

enum class ThemeStyle(
    val label: String,
    val tagline: String,
    val primaryHex: Long,
    val secondaryHex: Long
) {
    VELTO_OCEAN("Velto Ocean", "Electric Blue & Cyan", 0xFF2563EB, 0xFF06B6D4),
    EMERALD_CYBER("Emerald Shield", "Matrix Green & Teal", 0xFF059669, 0xFF14B8A6),
    AMETHYST_DUSK("Amethyst Dusk", "Violet & Indigo", 0xFF7C3AED, 0xFF6366F1),
    SUNSET_CORAL("Crimson Sunset", "Coral Rose & Amber", 0xFFE11D48, 0xFFF59E0B),
    MONO_SLATE("Nordic Slate", "Minimal Graphite & Sky", 0xFF334155, 0xFF0EA5E9),
    GLASS_GRADIENT("Glass Gradient", "Frosted Aurora Translucent", 0xFF38BDF8, 0xFFA855F7)
}

enum class FontStyle(
    val label: String,
    val previewSample: String
) {
    INTER_MODERN("Inter Modern", "Clean & Crisp"),
    PLUS_JAKARTA("Plus Jakarta", "Friendly Geometric"),
    SPACE_GROTESK("Space Grotesk", "Futuristic Tech"),
    OUTFIT_ROUNDED("Outfit", "Smooth Rounded"),
    PLAYFAIR_EDITORIAL("Playfair", "Editorial Serif"),
    JETBRAINS_TECH("JetBrains Mono", "Developer Mono")
}

enum class UiCornerStyle(
    val label: String,
    val cardCornerDp: Int,
    val buttonCornerDp: Int,
    val pillCornerDp: Int
) {
    ROUNDED("Modern Rounded", 18, 14, 24),
    PILL("Soft Pill", 26, 22, 28),
    SHARP("Crisp Sharp", 6, 6, 8)
}

sealed class VeltoPage(val url: String, val title: String) {
    data object Start : VeltoPage("velto://start", "Start Page")
    data object Tabs : VeltoPage("velto://tabs", "Tabs")
    data object Incognito : VeltoPage("velto://incognito", "Private Incognito")
    data object Bookmarks : VeltoPage("velto://bookmarks", "Bookmarks")
    data object History : VeltoPage("velto://history", "History")
    data object Downloads : VeltoPage("velto://downloads", "Downloads")
    data object Extensions : VeltoPage("velto://extensions", "Extensions")
    data object Vpn : VeltoPage("velto://vpn", "Velto VPN & IP")
    data object SpeedTest : VeltoPage("velto://speedtest", "Network Speed Test")
    data object Passwords : VeltoPage("velto://passwords", "Passwords")
    data object Settings : VeltoPage("velto://settings", "Settings")
    data object Auth : VeltoPage("velto://auth", "Account Sign In")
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
                "velto://vpn" -> Vpn
                "velto://speedtest" -> SpeedTest
                "velto://passwords" -> Passwords
                "velto://settings" -> Settings
                "velto://auth" -> Auth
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
    val loadProgress: Int = 0,
    val workspaceId: String = BrowserWorkspace.DEFAULT_PERSONAL_ID,
    val groupId: String? = null,
    val isPinned: Boolean = false,
    val isUnloaded: Boolean = false,
    val lastActiveAtMs: Long = System.currentTimeMillis(),
    val isMuted: Boolean = false,
    val customLabel: String? = null,
    val autoRefreshSeconds: Int = 0,
    val autoRefreshEnabled: Boolean = false
)

@Immutable
data class SpeedDialItem(
    val id: String,
    val title: String,
    val url: String,
    val badge: String,
    val colorIndex: Int,
    val sortOrder: Int = 0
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
    YESTERDAY("Yesterday"),
    THIS_WEEK("Last 7 Days"),
    OLDER("Older");

    companion object {
        fun fromWire(raw: String?, visitedAtMs: Long, nowMs: Long = System.currentTimeMillis()): HistoryGroup {
            return when (raw?.trim()?.uppercase()) {
                "TODAY" -> TODAY
                "YESTERDAY" -> YESTERDAY
                "THIS_WEEK" -> THIS_WEEK
                "OLDER", "EARLIER" -> OLDER
                else -> resolveHistoryGroup(visitedAtMs, nowMs)
            }
        }
    }
}

fun resolveHistoryGroup(visitedAtMs: Long, nowMs: Long = System.currentTimeMillis()): HistoryGroup {
    if (visitedAtMs <= 0L) return HistoryGroup.TODAY
    val calNow = java.util.Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }
    val todayStart = calNow.timeInMillis
    val yesterdayStart = todayStart - 86_400_000L
    val weekStart = todayStart - (6L * 86_400_000L)
    return when {
        visitedAtMs >= todayStart -> HistoryGroup.TODAY
        visitedAtMs >= yesterdayStart -> HistoryGroup.YESTERDAY
        visitedAtMs >= weekStart -> HistoryGroup.THIS_WEEK
        else -> HistoryGroup.OLDER
    }
}

fun extractHistoryDomain(url: String): String {
    val clean = url.trim()
    if (clean.startsWith("velto://", ignoreCase = true)) return "velto"
    return runCatching {
        val candidate = if (clean.contains("://")) clean else "https://$clean"
        android.net.Uri.parse(candidate).host
            ?.lowercase(java.util.Locale.US)
            ?.removePrefix("www.")
            .orEmpty()
    }.getOrDefault("")
}

@Immutable
data class HistoryItem(
    val id: String,
    val title: String,
    val url: String,
    val timeLabel: String,
    val group: HistoryGroup,
    val visitedAtMs: Long = System.currentTimeMillis(),
    val domain: String = extractHistoryDomain(url)
)

enum class DownloadStatus(val label: String) {
    QUEUED("Queued"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed"),
    QUEUED("Queued"),
    PAUSED("Paused")
}

enum class DownloadSortOrder(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME_ASC("Name (A-Z)"),
    NAME_DESC("Name (Z-A)"),
    SIZE_DESC("Largest size"),
    SIZE_ASC("Smallest size"),
    PROGRESS_DESC("Highest progress")
}

@Immutable
data class DownloadSettings(
    val maxConcurrentDownloads: Int = 3,
    val defaultConnections: Int = 8,
    val speedLimitKbps: Int = 0, // 0 = Unlimited
    val wifiOnly: Boolean = false,
    val pauseOnLowBattery: Boolean = false,
    val keepScreenAwake: Boolean = false,
    val autoCategorize: Boolean = true
)

@Immutable
data class DownloadItem(
    val id: String,
    val systemDownloadId: Long,
    val fileName: String,
    val url: String,
    val totalMb: Float,
    val downloadedMb: Float,
    val status: DownloadStatus,
    val fileType: String,
    val speedLabel: String = "",
    val speedBytesPerSec: Long = 0L,
    val localFilePath: String? = null,
    val addedAtMs: Long = System.currentTimeMillis(),
    val category: String = "Other"
) {
    val progress: Float
        get() = if (totalMb <= 0f) 0f else (downloadedMb / totalMb).coerceIn(0f, 1f)
}

@Immutable
data class DetectedMediaItem(
    val url: String,
    val fileName: String,
    val mediaType: String, // "Video" or "Audio" or "Stream"
    val mimeType: String,
    val sourceLabel: String = "Web Page"
)

@Immutable
data class VeltoPageError(
    val url: String,
    val codeLabel: String,
    val title: String,
    val message: String,
    val isSslError: Boolean = false,
    val isNotFound: Boolean = false,
    val isOffline: Boolean = false
)

@Immutable
data class ExtensionItem(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val capabilitySummary: String,
    val category: String,
    val isEnabled: Boolean,
    val accentIndex: Int,
    val isBuiltIn: Boolean = true,
    val scriptKey: String = id,
    val urlPattern: String = "*",
    val customJs: String = "",
    val customCss: String = "",
    val sourceLabel: String = "Velto Built-in"
)

@Immutable
data class OnlineExtensionCatalogItem(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    val capabilitySummary: String,
    val category: String,
    val rating: String,
    val downloadsLabel: String,
    val scriptKey: String,
    val accentIndex: Int,
    val tags: List<String> = emptyList()
)

@Immutable
data class SavedPasswordItem(
    val id: String,
    val siteName: String,
    val siteUrl: String,
    val username: String,
    val password: String,
    val notes: String = "",
    val updatedAtLabel: String = ""
)

@Immutable
data class PendingPasswordSavePrompt(
    val siteUrl: String,
    val domain: String,
    val username: String,
    val password: String,
    val isUpdate: Boolean = false
)

enum class SettingsSection(val label: String) {
    APPEARANCE("Appearance, Themes & Fonts"),
    PRIVACY("Privacy & Velto Shield"),
    SEARCH("Search Engine"),
    DOWNLOADS("Downloads"),
    UPDATES("App Updates & Local APK"),
    ACCOUNT("Google Account & Sync")
}

enum class SearchEngine(val label: String, val searchUrlTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s")
}

enum class AppearanceMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class StartupBehavior(val label: String) {
    START_PAGE("Open Start Page"),
    HOMEPAGE("Open Homepage"),
    CONTINUE_LAST("Continue where you left off")
}

@Immutable
data class BrowserSettings(
    val isDarkMode: Boolean = false,
    val appearanceMode: AppearanceMode = AppearanceMode.LIGHT,
    val showBookmarksBar: Boolean = true,
    val zoomPercent: Int = 100,
    val isBottomAddressBar: Boolean = false,
    val isDesktopSite: Boolean = false,
    val adBlockerEnabled: Boolean = true,
    val trackerShieldEnabled: Boolean = true,
    val httpsOnlyEnabled: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val wallpaperIndex: Int = 0,
    val themeStyle: ThemeStyle = ThemeStyle.VELTO_OCEAN,
    val fontStyle: FontStyle = FontStyle.INTER_MODERN,
    val cornerStyle: UiCornerStyle = UiCornerStyle.ROUNDED,
    val searchSuggestionsEnabled: Boolean = true,
    val doNotTrackEnabled: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val safeBrowsingEnabled: Boolean = true,
    val blockPopupsEnabled: Boolean = true,
    val forceDarkWebPages: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    val homepageUrl: String = "velto://start",
    val startupBehavior: StartupBehavior = StartupBehavior.CONTINUE_LAST,
    val tabStripDensity: TabStripDensity = TabStripDensity.EXPANDED,
    val sidebarPosition: SidebarPosition = SidebarPosition.RIGHT,
    val sidebarWidthDp: Int = 332,
    val autoUnloadMinutes: Int = 0, // 0 = Disabled, else inactivity threshold in minutes
    val mouseGesturesEnabled: Boolean = true,
    val commandPaletteShortcut: String = "Ctrl+K",
    val showStartPageClock: Boolean = true,
    val showToolbarVpn: Boolean = true,
    val showToolbarAi: Boolean = true,
    val showToolbarQr: Boolean = true,
    val showToolbarSplit: Boolean = true,
    val showToolbarZen: Boolean = true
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

@Immutable
data class AppUpdateInfo(
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val publishedDate: String,
    val releaseHtmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String,
    val apkSizeMb: Float?,
    val isUpdateAvailable: Boolean,
    val windowsExeDownloadUrl: String? = null,
    val windowsExeFileName: String = "Velto-Browser-Windows.exe",
    val windowsExeSizeMb: Float? = null
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class Ready(val info: AppUpdateInfo) : AppUpdateState
    data class Error(val message: String, val fallbackReleasesUrl: String) : AppUpdateState
}

sealed interface UpdateDownloadUiState {
    data object Idle : UpdateDownloadUiState
    data class Downloading(
        val progress: Float,
        val downloadedMb: Float,
        val totalMb: Float,
        val speedLabel: String
    ) : UpdateDownloadUiState
    data class Ready(val localPath: String, val fileName: String) : UpdateDownloadUiState
    data class SignatureConflict(
        val localPath: String,
        val fileName: String,
        val message: String,
        val savedPathLabel: String? = null
    ) : UpdateDownloadUiState
    data class Error(val message: String) : UpdateDownloadUiState
}

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

enum class VpnConnectionStatus(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting..."),
    CONNECTED("Connected")
}

@Immutable
data class VpnServerNode(
    val id: String,
    val city: String,
    val ipLabel: String,
    val dnsPrimary: String,
    val latencyMs: Int
)

@Immutable
data class VpnCountryServer(
    val code: String,
    val countryName: String,
    val city: String,
    val flagEmoji: String,
    val dnsPrimary: String,
    val dnsSecondary: String,
    val virtualIpLabel: String,
    val latencyMs: Int,
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val nodes: List<VpnServerNode> = emptyList()
)

@Immutable
data class LiveIpInfo(
    val ipAddress: String,
    val country: String,
    val city: String,
    val isp: String,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

@Immutable
data class VpnState(
    val status: VpnConnectionStatus = VpnConnectionStatus.DISCONNECTED,
    val selectedCountry: VpnCountryServer,
    val selectedNodeId: String = "",
    val connectedSinceMs: Long = 0L,
    val customProxyHost: String = "",
    val customProxyPort: String = "",
    val isFetchingRelay: Boolean = false,
    val isExitRelayActive: Boolean = false,
    val activeRelayCount: Int = 0,
    val localProxyPort: Int = 0,
    val isAutoDiscoveredRelay: Boolean = false,
    val directPublicIp: String = "",
    val relayProtocolLabel: String = "",
    val discoveredRelays: List<String> = emptyList(),
    val statusNote: String = "Select any country & server IP node to mask your browser exit IP",
    val liveIpInfo: LiveIpInfo? = null,
    val bypassDomains: List<String> = emptyList()
)

enum class SpeedTestPhase(val label: String) {
    IDLE("Ready to Test"),
    PING("Measuring Ping & Jitter"),
    DOWNLOAD("Testing Download"),
    UPLOAD("Testing Upload"),
    COMPLETED("Test Complete"),
    ERROR("Test Interrupted")
}

@Immutable
data class SpeedTestHistoryEntry(
    val id: String,
    val networkLabel: String,
    val pingMs: Int,
    val jitterMs: Int,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val timestampLabel: String,
    val dateKey: String = "",
    val dateLabel: String = "",
    val testedAtMs: Long = 0L,
    val ispName: String = "",
    val publicIp: String = "",
    val locationLabel: String = "",
    val serverLabel: String = "",
    val packetLossPercent: Int = 0,
    val syncedToCloud: Boolean = false
)

@Immutable
data class NetworkSpeedTestState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val liveSpeedMbps: Double = 0.0,
    val peakDownloadMbps: Double = 0.0,
    val peakUploadMbps: Double = 0.0,
    val pingMs: Int? = null,
    val jitterMs: Int? = null,
    val packetLossPercent: Int = 0,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val bytesTransferredMb: Double = 0.0,
    val networkTypeLabel: String = "Checking...",
    val networkInterfaceName: String = "—",
    val linkSpecsLabel: String = "—",
    val dnsServers: String = "—",
    val publicIp: String = "Detecting...",
    val localIp: String = "—",
    val ispName: String = "Detecting...",
    val locationLabel: String = "Detecting...",
    val serverLabel: String = "Auto · Cloudflare Edge",
    val serverHost: String = "speed.cloudflare.com",
    val serverIp: String = "Resolving...",
    val serverEdgeNode: String = "Anycast Auto",
    val protocolLabel: String = "HTTPS · Multi-Stream",
    val deviceName: String = "",
    val deviceOsLabel: String = "",
    val isFetchingDiagnostics: Boolean = false,
    val downloadSamplesMbps: List<Double> = emptyList(),
    val uploadSamplesMbps: List<Double> = emptyList(),
    val history: List<SpeedTestHistoryEntry> = emptyList(),
    val errorMessage: String? = null
) {
    val isRunning: Boolean
        get() = phase == SpeedTestPhase.PING ||
            phase == SpeedTestPhase.DOWNLOAD ||
            phase == SpeedTestPhase.UPLOAD
}

enum class ShieldBlockCategory(val wireValue: String, val label: String) {
    AD("Ad", "Display Ad"),
    YOUTUBE_AD("YouTubeAd", "YouTube Ad"),
    TRACKER("Tracker", "Tracker"),
    MALWARE("Malware", "Malware / Phishing"),
    HTTPS_UPGRADE("HttpsUpgrade", "HTTPS Upgrade");

    companion object {
        fun fromWire(value: String?): ShieldBlockCategory = when (value?.trim()?.lowercase()) {
            "youtubead", "youtube_ad", "youtube ad" -> YOUTUBE_AD
            "tracker" -> TRACKER
            "malware", "phishing" -> MALWARE
            "httpsupgrade", "https_upgrade", "https upgrade" -> HTTPS_UPGRADE
            else -> AD
        }
    }
}

@Immutable
data class ShieldDomainStat(
    val domain: String,
    val category: ShieldBlockCategory,
    val count: Int,
    val savedBytes: Long
)

@Immutable
data class ShieldEvent(
    val id: String,
    val host: String,
    val category: ShieldBlockCategory,
    val bytesSaved: Long,
    val timestampMs: Long
)

@Immutable
data class ShieldStatistics(
    val adsBlocked: Int = 0,
    val youtubeAdsBlocked: Int = 0,
    val trackersBlocked: Int = 0,
    val malwareBlocked: Int = 0,
    val httpsUpgrades: Int = 0,
    val savedBytes: Long = 0L,
    val topDomains: List<ShieldDomainStat> = emptyList(),
    val recentEvents: List<ShieldEvent> = emptyList()
) {
    val totalBlocked: Int
        get() = adsBlocked + youtubeAdsBlocked + trackersBlocked + malwareBlocked

    val totalProtectedActions: Int
        get() = totalBlocked + httpsUpgrades

    fun formattedSavedData(): String = formatShieldBytes(savedBytes)

    companion object {
        fun formatShieldBytes(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe < 1024L -> "$safe B"
                safe < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", safe / 1024.0)
                safe < 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
                else -> String.format(java.util.Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            }
        }
    }
}

