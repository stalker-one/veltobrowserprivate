package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BrowserRepository
import com.example.model.AiUiState
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DiscoverArticle
import com.example.model.DownloadFilter
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.model.ExtensionItem
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.PlatformMode
import com.example.model.SearchEngine
import com.example.model.SettingsSection
import com.example.model.SpeedDialItem
import com.example.model.VeltoPage
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "BrowserViewModel"

data class BrowserUiState(
    val platformMode: PlatformMode = PlatformMode.ANDROID_FULLSCREEN,
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val settings: BrowserSettings = BrowserSettings(),
    val speedDial: List<SpeedDialItem> = emptyList(),
    val discoverFeed: List<DiscoverArticle> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val extensions: List<ExtensionItem> = emptyList(),
    val downloadFilter: DownloadFilter = DownloadFilter.ALL,
    val selectedBookmarkFolder: String = "All Bookmarks",
    val isBookmarkGridView: Boolean = true,
    val selectedSettingsSection: SettingsSection = SettingsSection.APPEARANCE,
    val dataSavedMb: Float = 142.8f,
    val totalTrackersBlocked: Int = 1284,
    val showSearchOverlay: Boolean = false,
    val showBottomMenuSheet: Boolean = false,
    val showDesktopMenu: Boolean = false,
    val showAddBookmarkDialog: Boolean = false,
    val showClearHistoryDialog: Boolean = false,
    val showQrScannerDialog: Boolean = false,
    val showAiSheet: Boolean = false,
    val aiPromptLabel: String = "",
    val aiUiState: AiUiState = AiUiState.Idle,
    val toastMessage: String? = null
) {
    val activeTab: BrowserTab
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    val currentPage: VeltoPage
        get() = VeltoPage.fromUrl(activeTab.url, activeTab.title)

    val isCurrentPageBookmarked: Boolean
        get() = bookmarks.any { it.url.equals(activeTab.url, ignoreCase = true) }

    val activeDownloadCount: Int
        get() = downloads.count { it.status == DownloadStatus.DOWNLOADING }

    val enabledExtensionCount: Int
        get() = extensions.count { it.isInstalled && it.isEnabled }
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BrowserRepository(application)
    private var downloadJob: Job? = null
    private var toastJob: Job? = null
    private var aiJob: Job? = null

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    init {
        startDownloadSimulationLoop()
    }

    private fun createInitialState(): BrowserUiState {
        val initialTabs = listOf(
            BrowserTab(
                id = "tab_1",
                url = "velto://start",
                title = "Velto Start",
                isIncognito = false,
                trackersBlocked = 18
            ),
            BrowserTab(
                id = "tab_2",
                url = "velto://extensions",
                title = "Extensions Store",
                isIncognito = false,
                trackersBlocked = 9
            ),
            BrowserTab(
                id = "tab_3",
                url = "velto://downloads",
                title = "Turbo Downloads",
                isIncognito = false,
                trackersBlocked = 4
            ),
            BrowserTab(
                id = "tab_4",
                url = "velto://incognito",
                title = "Private Incognito",
                isIncognito = true,
                trackersBlocked = 32
            )
        )
        return BrowserUiState(
            platformMode = PlatformMode.ANDROID_FULLSCREEN,
            tabs = initialTabs,
            activeTabId = "tab_1",
            settings = repository.loadSettings(),
            speedDial = repository.defaultSpeedDial(),
            discoverFeed = repository.defaultDiscoverFeed(),
            bookmarks = repository.loadBookmarks(),
            history = repository.loadHistory(),
            downloads = repository.defaultDownloads(),
            extensions = repository.loadExtensions()
        )
    }

    fun setPlatformMode(mode: PlatformMode) {
        _uiState.update {
            it.copy(
                platformMode = mode,
                showDesktopMenu = false,
                showBottomMenuSheet = false
            )
        }
        showToast("Switched to ${mode.label}")
    }

    fun initializeDefaultPlatform(isWideScreen: Boolean) {
        if (isWideScreen && _uiState.value.platformMode == PlatformMode.ANDROID_FULLSCREEN) {
            _uiState.update { it.copy(platformMode = PlatformMode.DESKTOP_UI) }
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    // --- Tab & Navigation Operations ---

    fun selectTab(tabId: String) {
        _uiState.update { state ->
            if (state.tabs.any { it.id == tabId }) {
                state.copy(
                    activeTabId = tabId,
                    showBottomMenuSheet = false,
                    showDesktopMenu = false
                )
            } else state
        }
    }

    fun createNewTab(url: String = "velto://start", isIncognito: Boolean = false) {
        val targetUrl = if (isIncognito && url == "velto://start") "velto://incognito" else url
        val page = VeltoPage.fromUrl(targetUrl)
        val newTab = BrowserTab(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            url = page.url,
            title = page.title,
            isIncognito = isIncognito,
            trackersBlocked = if (isIncognito) 24 else 12
        )
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + newTab,
                activeTabId = newTab.id,
                showBottomMenuSheet = false,
                showDesktopMenu = false
            )
        }
        showToast(if (isIncognito) "Opened Incognito tab" else "Opened new tab")
    }

    fun closeTab(tabId: String) {
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id == tabId }
            if (remaining.isEmpty()) {
                val fallback = BrowserTab(
                    id = "tab_${UUID.randomUUID().toString().take(8)}",
                    url = "velto://start",
                    title = "Velto Start"
                )
                state.copy(tabs = listOf(fallback), activeTabId = fallback.id)
            } else {
                val nextActiveId = if (state.activeTabId == tabId) {
                    remaining.last().id
                } else {
                    state.activeTabId
                }
                state.copy(tabs = remaining, activeTabId = nextActiveId)
            }
        }
    }

    fun navigateToInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val resolvedUrl = resolveInputToUrl(trimmed, _uiState.value.settings.searchEngine)
        navigateToUrl(resolvedUrl)
    }

    fun navigateToUrl(url: String, customTitle: String? = null) {
        val cleanUrl = if (_uiState.value.settings.httpsOnlyEnabled &&
            url.startsWith("http://", ignoreCase = true)
        ) {
            "https://" + url.removePrefix("http://")
        } else {
            url
        }

        val page = VeltoPage.fromUrl(cleanUrl, customTitle ?: formatTitleFromUrl(cleanUrl))
        val current = _uiState.value.activeTab
        if (current.url == page.url) {
            _uiState.update { it.copy(showSearchOverlay = false) }
            return
        }

        val blockedIncrement = if (_uiState.value.settings.trackerShieldEnabled) (3..9).random() else 0
        val savedIncrement = if (_uiState.value.settings.turboEngineEnabled && page is VeltoPage.Web) 1.4f else 0f

        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == state.activeTabId) {
                    tab.copy(
                        backStack = tab.backStack + tab.url,
                        forwardStack = emptyList(),
                        url = page.url,
                        title = page.title,
                        trackersBlocked = tab.trackersBlocked + blockedIncrement,
                        isLoading = page is VeltoPage.Web
                    )
                } else tab
            }
            state.copy(
                tabs = updatedTabs,
                totalTrackersBlocked = state.totalTrackersBlocked + blockedIncrement,
                dataSavedMb = state.dataSavedMb + savedIncrement,
                showSearchOverlay = false,
                showBottomMenuSheet = false,
                showDesktopMenu = false
            )
        }

        if (!current.isIncognito && page !is VeltoPage.Tabs && page !is VeltoPage.Incognito) {
            recordHistory(page.title, page.url)
        }
    }

    fun updateActiveWebTitleAndLoading(tabId: String, title: String?, isLoading: Boolean, currentUrl: String?) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        title = title?.takeIf { it.isNotBlank() } ?: tab.title,
                        isLoading = isLoading,
                        url = currentUrl?.takeIf { it.startsWith("http") } ?: tab.url
                    )
                } else tab
            }
            state.copy(tabs = updatedTabs)
        }
    }

    fun goBack(): Boolean {
        val active = _uiState.value.activeTab
        if (active.backStack.isEmpty()) return false
        val previousUrl = active.backStack.last()
        val page = VeltoPage.fromUrl(previousUrl, formatTitleFromUrl(previousUrl))
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == state.activeTabId) {
                    tab.copy(
                        backStack = tab.backStack.dropLast(1),
                        forwardStack = tab.forwardStack + tab.url,
                        url = page.url,
                        title = page.title
                    )
                } else tab
            }
            state.copy(tabs = updatedTabs)
        }
        return true
    }

    fun goForward(): Boolean {
        val active = _uiState.value.activeTab
        if (active.forwardStack.isEmpty()) return false
        val nextUrl = active.forwardStack.last()
        val page = VeltoPage.fromUrl(nextUrl, formatTitleFromUrl(nextUrl))
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == state.activeTabId) {
                    tab.copy(
                        backStack = tab.backStack + tab.url,
                        forwardStack = tab.forwardStack.dropLast(1),
                        url = page.url,
                        title = page.title
                    )
                } else tab
            }
            state.copy(tabs = updatedTabs)
        }
        return true
    }

    fun reloadCurrentTab() {
        val active = _uiState.value.activeTab
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs.map { tab ->
                    if (tab.id == active.id) tab.copy(isLoading = true) else tab
                }
            )
        }
        viewModelScope.launch {
            delay(450L)
            _uiState.update { state ->
                state.copy(
                    tabs = state.tabs.map { tab ->
                        if (tab.id == active.id) tab.copy(isLoading = false) else tab
                    }
                )
            }
        }
        showToast("Reloaded ${active.title}")
    }

    fun goHome() {
        val active = _uiState.value.activeTab
        navigateToUrl(if (active.isIncognito) "velto://incognito" else "velto://start")
    }

    // --- Overlays & Modals ---

    fun setSearchOverlayVisible(visible: Boolean) {
        _uiState.update { it.copy(showSearchOverlay = visible) }
    }

    fun setBottomMenuVisible(visible: Boolean) {
        _uiState.update { it.copy(showBottomMenuSheet = visible) }
    }

    fun setDesktopMenuVisible(visible: Boolean) {
        _uiState.update { it.copy(showDesktopMenu = visible) }
    }

    fun setAddBookmarkDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showAddBookmarkDialog = visible) }
    }

    fun setClearHistoryDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showClearHistoryDialog = visible) }
    }

    fun setQrScannerDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showQrScannerDialog = visible) }
    }

    fun dismissAiSheet() {
        aiJob?.cancel()
        _uiState.update { it.copy(showAiSheet = false) }
    }

    // --- Bookmarks ---

    fun toggleCurrentBookmark() {
        val active = _uiState.value.activeTab
        val existing = _uiState.value.bookmarks.firstOrNull {
            it.url.equals(active.url, ignoreCase = true)
        }
        if (existing != null) {
            deleteBookmark(existing.id)
        } else {
            addBookmark(active.title, active.url, "Bookmarks Bar")
        }
    }

    fun addBookmark(title: String, url: String, folder: String) {
        val cleanTitle = title.trim().ifEmpty { formatTitleFromUrl(url) }
        val cleanUrl = url.trim().ifEmpty { return }
        val newBookmark = BookmarkItem(
            id = "bm_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            url = cleanUrl,
            folder = folder,
            createdAt = "Just now"
        )
        _uiState.update { state ->
            val updated = listOf(newBookmark) + state.bookmarks.filterNot {
                it.url.equals(cleanUrl, ignoreCase = true)
            }
            repository.saveBookmarks(updated)
            state.copy(bookmarks = updated, showAddBookmarkDialog = false)
        }
        showToast("Bookmarked \"$cleanTitle\"")
    }

    fun deleteBookmark(id: String) {
        _uiState.update { state ->
            val updated = state.bookmarks.filterNot { it.id == id }
            repository.saveBookmarks(updated)
            state.copy(bookmarks = updated)
        }
        showToast("Bookmark removed")
    }

    fun selectBookmarkFolder(folder: String) {
        _uiState.update { it.copy(selectedBookmarkFolder = folder) }
    }

    fun toggleBookmarkGridView() {
        _uiState.update { it.copy(isBookmarkGridView = !it.isBookmarkGridView) }
    }

    // --- History ---

    private fun recordHistory(title: String, url: String) {
        val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
        val item = HistoryItem(
            id = "h_${UUID.randomUUID().toString().take(8)}",
            title = title,
            url = url,
            timeLabel = formatter.format(Date()),
            group = HistoryGroup.TODAY
        )
        _uiState.update { state ->
            val updated = (listOf(item) + state.history).take(60)
            repository.saveHistory(updated)
            state.copy(history = updated)
        }
    }

    fun removeHistoryItem(id: String) {
        _uiState.update { state ->
            val updated = state.history.filterNot { it.id == id }
            repository.saveHistory(updated)
            state.copy(history = updated)
        }
    }

    fun clearBrowsingData(
        clearHistory: Boolean,
        clearCookies: Boolean,
        clearCache: Boolean,
        clearDownloads: Boolean
    ) {
        _uiState.update { state ->
            val updatedHistory = if (clearHistory) emptyList() else state.history
            if (clearHistory) repository.saveHistory(emptyList())
            val updatedDownloads = if (clearDownloads) {
                state.downloads.filter { it.status == DownloadStatus.DOWNLOADING }
            } else {
                state.downloads
            }
            state.copy(
                history = updatedHistory,
                downloads = updatedDownloads,
                showClearHistoryDialog = false
            )
        }
        val clearedParts = buildList {
            if (clearHistory) add("history")
            if (clearCookies) add("cookies")
            if (clearCache) add("cache")
            if (clearDownloads) add("downloads")
        }
        showToast(
            if (clearedParts.isEmpty()) "No items selected"
            else "Cleared ${clearedParts.joinToString(", ")}"
        )
    }

    // --- Turbo Downloads ---

    fun setDownloadFilter(filter: DownloadFilter) {
        _uiState.update { it.copy(downloadFilter = filter) }
    }

    fun toggleDownloadPause(id: String) {
        _uiState.update { state ->
            val updated = state.downloads.map { item ->
                if (item.id == id && item.status != DownloadStatus.COMPLETED) {
                    val nextStatus = if (item.status == DownloadStatus.DOWNLOADING) {
                        DownloadStatus.PAUSED
                    } else {
                        DownloadStatus.DOWNLOADING
                    }
                    item.copy(
                        status = nextStatus,
                        speedMbps = if (nextStatus == DownloadStatus.DOWNLOADING) 16.5f else 0f
                    )
                } else item
            }
            state.copy(downloads = updated)
        }
    }

    fun deleteDownload(id: String) {
        _uiState.update { state ->
            state.copy(downloads = state.downloads.filterNot { it.id == id })
        }
        showToast("Removed from Turbo Downloads")
    }

    fun startTestTurboDownload() {
        val sampleIndex = (_uiState.value.downloads.size % 4) + 1
        val samples = listOf(
            Triple("velto-aurora-theme-pack.zip", 84.0f, "ZIP"),
            Triple("android-compose-benchmarks.pdf", 32.5f, "PDF"),
            Triple("velto-devtools-bridge-1.4.apk", 58.2f, "APK"),
            Triple("4k-sample-hdr-clip.mp4", 142.0f, "MP4")
        )
        val (name, size, type) = samples[sampleIndex - 1]
        val newItem = DownloadItem(
            id = "dl_${UUID.randomUUID().toString().take(8)}",
            fileName = name,
            url = "https://cdn.velto.dev/files/$name",
            totalMb = size,
            downloadedMb = 2.4f,
            speedMbps = 22.8f,
            status = DownloadStatus.DOWNLOADING,
            fileType = type
        )
        _uiState.update { state ->
            state.copy(downloads = listOf(newItem) + state.downloads)
        }
        showToast("Turbo Download started: $name")
    }

    private fun startDownloadSimulationLoop() {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            while (true) {
                delay(700L)
                _uiState.update { state ->
                    var anyUpdated = false
                    val updated = state.downloads.map { item ->
                        if (item.status == DownloadStatus.DOWNLOADING) {
                            anyUpdated = true
                            val step = if (state.settings.turboEngineEnabled) 4.6f else 2.2f
                            val nextDownloaded = (item.downloadedMb + step).coerceAtMost(item.totalMb)
                            val done = nextDownloaded >= item.totalMb
                            item.copy(
                                downloadedMb = nextDownloaded,
                                speedMbps = if (done) 0f else if (state.settings.turboEngineEnabled) 21.4f else 9.8f,
                                status = if (done) DownloadStatus.COMPLETED else DownloadStatus.DOWNLOADING
                            )
                        } else item
                    }
                    if (anyUpdated) state.copy(downloads = updated) else state
                }
            }
        }
    }

    // --- Extensions ---

    fun toggleExtensionEnabled(id: String) {
        _uiState.update { state ->
            val updated = state.extensions.map { ext ->
                if (ext.id == id) ext.copy(isEnabled = !ext.isEnabled) else ext
            }
            repository.saveExtensions(updated)
            state.copy(extensions = updated)
        }
    }

    fun installExtension(id: String) {
        var installedName = ""
        _uiState.update { state ->
            val updated = state.extensions.map { ext ->
                if (ext.id == id) {
                    installedName = ext.name
                    ext.copy(isInstalled = true, isEnabled = true)
                } else ext
            }
            repository.saveExtensions(updated)
            state.copy(extensions = updated)
        }
        if (installedName.isNotEmpty()) {
            showToast("Added \"$installedName\" to Velto")
        }
    }

    // --- Settings ---

    fun selectSettingsSection(section: SettingsSection) {
        _uiState.update { it.copy(selectedSettingsSection = section) }
    }

    fun toggleDarkMode() {
        updateSettings { it.copy(isDarkMode = !it.isDarkMode) }
    }

    fun toggleBookmarksBar() {
        updateSettings { it.copy(showBookmarksBar = !it.showBookmarksBar) }
    }

    fun adjustZoom(delta: Int) {
        updateSettings {
            val next = (it.zoomPercent + delta).coerceIn(75, 150)
            it.copy(zoomPercent = next)
        }
    }

    fun resetZoom() {
        updateSettings { it.copy(zoomPercent = 100) }
    }

    fun toggleBottomAddressBar() {
        val nextBottom = !_uiState.value.settings.isBottomAddressBar
        updateSettings { it.copy(isBottomAddressBar = nextBottom) }
        showToast(if (nextBottom) "Address bar moved to bottom" else "Address bar moved to top")
    }

    fun toggleDesktopSite() {
        val next = !_uiState.value.settings.isDesktopSite
        updateSettings { it.copy(isDesktopSite = next) }
        showToast(if (next) "Desktop site mode enabled" else "Mobile site mode enabled")
    }

    fun toggleAdBlocker() {
        updateSettings { it.copy(adBlockerEnabled = !it.adBlockerEnabled) }
    }

    fun toggleTrackerShield() {
        updateSettings { it.copy(trackerShieldEnabled = !it.trackerShieldEnabled) }
    }

    fun toggleHttpsOnly() {
        updateSettings { it.copy(httpsOnlyEnabled = !it.httpsOnlyEnabled) }
    }

    fun toggleTurboEngine() {
        updateSettings { it.copy(turboEngineEnabled = !it.turboEngineEnabled) }
    }

    fun setSearchEngine(engine: SearchEngine) {
        updateSettings { it.copy(searchEngine = engine) }
        showToast("Search engine set to ${engine.label}")
    }

    fun cycleWallpaper() {
        updateSettings { it.copy(wallpaperIndex = (it.wallpaperIndex + 1) % 3) }
        val names = listOf("Velto Clean Gradient", "Midnight Aurora", "Coastal Horizon")
        showToast("Wallpaper: ${names[_uiState.value.settings.wallpaperIndex]}")
    }

    private fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
            repository.saveSettings(updated)
            state.copy(settings = updated)
        }
    }

    // --- Firebase AI Logic: Velto AI & Page Summarizer ---

    fun askVeltoAi(query: String) {
        val trimmed = query.trim().ifEmpty { "What are the key trends in modern web browsers?" }
        launchAiInference(
            label = "Velto AI · \"$trimmed\"",
            prompt = """
                You are Velto AI, a concise, helpful, privacy-first browser assistant built into Velto-Browser.
                Answer the user's query clearly with structured bullet points or crisp paragraphs.
                Query: $trimmed
            """.trimIndent()
        )
    }

    fun summarizeCurrentPage(customContext: String? = null) {
        val tab = _uiState.value.activeTab
        val pageContext = customContext ?: "Title: ${tab.title}\nURL: ${tab.url}"
        launchAiInference(
            label = "Velto AI Page Summarizer",
            prompt = """
                You are the Velto AI Page Summarizer extension inside Velto-Browser.
                Provide a crisp 3-bullet TL;DR summary and 2 key takeaways for the following webpage or topic:
                $pageContext
            """.trimIndent()
        )
    }

    private fun launchAiInference(label: String, prompt: String) {
        aiJob?.cancel()
        _uiState.update {
            it.copy(
                showAiSheet = true,
                showSearchOverlay = false,
                showBottomMenuSheet = false,
                aiPromptLabel = label,
                aiUiState = AiUiState.Loading
            )
        }

        aiJob = viewModelScope.launch {
            val accumulated = StringBuilder()
            try {
                withTimeout(60_000L) {
                    repository.streamAiResponse(prompt).collect { chunk ->
                        if (chunk.isNotEmpty()) {
                            accumulated.append(chunk)
                            _uiState.update {
                                it.copy(aiUiState = AiUiState.Streaming(accumulated.toString()))
                            }
                        }
                    }
                }
                if (accumulated.isNotBlank()) {
                    _uiState.update {
                        it.copy(aiUiState = AiUiState.Success(accumulated.toString()))
                    }
                } else {
                    _uiState.update {
                        it.copy(aiUiState = AiUiState.Error("Velto AI returned an empty response."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Velto AI timed out", e)
                _uiState.update {
                    it.copy(aiUiState = AiUiState.Error("Request timed out after 60 seconds. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Velto AI inference failed", e)
                _uiState.update {
                    it.copy(
                        aiUiState = AiUiState.Error(
                            e.localizedMessage ?: "Failed to reach Velto AI."
                        )
                    )
                }
            }
        }
    }

    // --- Helpers ---

    private fun resolveInputToUrl(input: String, engine: SearchEngine): String {
        if (input.startsWith("velto://", ignoreCase = true)) {
            return input.lowercase()
        }
        if (input.startsWith("http://", ignoreCase = true) ||
            input.startsWith("https://", ignoreCase = true)
        ) {
            return input
        }
        val looksLikeDomain = !input.contains(" ") && input.contains(".") && input.length >= 4
        if (looksLikeDomain) {
            return "https://$input"
        }
        val encoded = URLEncoder.encode(input, "UTF-8")
        return engine.searchUrlTemplate.replace("%s", encoded)
    }

    private fun formatTitleFromUrl(url: String): String {
        return when {
            url.startsWith("velto://") -> VeltoPage.fromUrl(url).title
            else -> url.removePrefix("https://").removePrefix("http://")
                .removePrefix("www.")
                .substringBefore("/")
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Web Page" }
        }
    }
}
