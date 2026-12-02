package com.example.viewmodel

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.browser.LocalApkUpdater
import com.example.browser.WebViewPool
import com.example.data.BrowserRepository
import com.example.model.AiUiState
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DownloadFilter
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.model.ExtensionItem
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.LocalApkInspection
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
    val bookmarks: List<BookmarkItem> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val extensions: List<ExtensionItem> = emptyList(),
    val darkReaderEnabled: Boolean = false,
    val downloadFilter: DownloadFilter = DownloadFilter.ALL,
    val selectedBookmarkFolder: String = "All Bookmarks",
    val isBookmarkGridView: Boolean = true,
    val selectedSettingsSection: SettingsSection = SettingsSection.APPEARANCE,
    val totalTrackersBlocked: Int = 0,
    val localApkInspection: LocalApkInspection? = null,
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
        get() = extensions.count { it.isEnabled }
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BrowserRepository(application)
    private var downloadPollJob: Job? = null
    private var toastJob: Job? = null
    private var aiJob: Job? = null

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    init {
        if (_uiState.value.downloads.any { it.status == DownloadStatus.DOWNLOADING && it.systemDownloadId > 0L }) {
            startDownloadProgressPolling()
        }
    }

    private fun createInitialState(): BrowserUiState {
        val settings = repository.loadSettings()
        val initialTab = BrowserTab(
            id = "tab_1",
            url = "velto://start",
            title = "New Tab",
            isIncognito = false,
            trackersBlocked = 0
        )
        return BrowserUiState(
            platformMode = PlatformMode.ANDROID_FULLSCREEN,
            tabs = listOf(initialTab),
            activeTabId = initialTab.id,
            settings = settings,
            speedDial = repository.loadSpeedDial(),
            bookmarks = repository.loadBookmarks(),
            history = repository.loadHistory(),
            downloads = repository.loadDownloads(),
            extensions = repository.loadExtensions(settings),
            darkReaderEnabled = repository.isDarkReaderEnabled(),
            totalTrackersBlocked = repository.loadTotalTrackersBlocked()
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
            delay(2500L)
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
            trackersBlocked = 0
        )
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + newTab,
                activeTabId = newTab.id,
                showBottomMenuSheet = false,
                showDesktopMenu = false
            )
        }
    }

    fun closeTab(tabId: String) {
        WebViewPool.destroyTab(tabId)
        _uiState.update { state ->
            val remaining = state.tabs.filterNot { it.id == tabId }
            if (remaining.isEmpty()) {
                val fallback = BrowserTab(
                    id = "tab_${UUID.randomUUID().toString().take(8)}",
                    url = "velto://start",
                    title = "New Tab"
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

        if (page is VeltoPage.Web) {
            WebViewPool.loadUrl(current.id, page.webUrl)
        }

        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == state.activeTabId) {
                    tab.copy(
                        backStack = tab.backStack + tab.url,
                        forwardStack = emptyList(),
                        url = page.url,
                        title = page.title,
                        isLoading = page is VeltoPage.Web,
                        loadProgress = if (page is VeltoPage.Web) 10 else 100
                    )
                } else tab
            }
            state.copy(
                tabs = updatedTabs,
                showSearchOverlay = false,
                showBottomMenuSheet = false,
                showDesktopMenu = false
            )
        }

        if (!current.isIncognito && page is VeltoPage.Web) {
            recordHistory(page.title, page.url)
        }
    }

    fun updateActiveWebMetadata(
        tabId: String,
        title: String?,
        isLoading: Boolean,
        currentUrl: String?,
        progress: Int
    ) {
        _uiState.update { state ->
            var changed = false
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    val nextTitle = title?.takeIf { it.isNotBlank() } ?: tab.title
                    val nextUrl = currentUrl?.takeIf { it.startsWith("http") } ?: tab.url
                    if (tab.title != nextTitle || tab.isLoading != isLoading ||
                        tab.url != nextUrl || tab.loadProgress != progress
                    ) {
                        changed = true
                        tab.copy(
                            title = nextTitle,
                            isLoading = isLoading,
                            url = nextUrl,
                            loadProgress = progress
                        )
                    } else tab
                } else tab
            }
            if (changed) state.copy(tabs = updatedTabs) else state
        }
    }

    fun incrementTrackerBlocked(tabId: String) {
        viewModelScope.launch {
            _uiState.update { state ->
                val nextTotal = state.totalTrackersBlocked + 1
                repository.saveTotalTrackersBlocked(nextTotal)
                state.copy(
                    totalTrackersBlocked = nextTotal,
                    tabs = state.tabs.map { tab ->
                        if (tab.id == tabId) tab.copy(trackersBlocked = tab.trackersBlocked + 1)
                        else tab
                    }
                )
            }
        }
    }

    fun goBack(): Boolean {
        val active = _uiState.value.activeTab
        if (active.url.startsWith("http") && WebViewPool.goBack(active.id)) {
            return true
        }
        if (active.backStack.isEmpty()) return false
        val previousUrl = active.backStack.last()
        val page = VeltoPage.fromUrl(previousUrl, formatTitleFromUrl(previousUrl))
        if (page is VeltoPage.Web) {
            WebViewPool.loadUrl(active.id, page.webUrl)
        }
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
        if (active.url.startsWith("http") && WebViewPool.goForward(active.id)) {
            return true
        }
        if (active.forwardStack.isEmpty()) return false
        val nextUrl = active.forwardStack.last()
        val page = VeltoPage.fromUrl(nextUrl, formatTitleFromUrl(nextUrl))
        if (page is VeltoPage.Web) {
            WebViewPool.loadUrl(active.id, page.webUrl)
        }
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

    fun canCurrentTabGoForward(): Boolean {
        val active = _uiState.value.activeTab
        return active.forwardStack.isNotEmpty() ||
            (active.url.startsWith("http") && WebViewPool.canGoForward(active.id))
    }

    fun canCurrentTabGoBack(): Boolean {
        val active = _uiState.value.activeTab
        return active.backStack.isNotEmpty() ||
            (active.url.startsWith("http") && WebViewPool.canGoBack(active.id))
    }

    fun reloadCurrentTab() {
        val active = _uiState.value.activeTab
        if (active.url.startsWith("http")) {
            WebViewPool.reload(active.id)
        }
    }

    fun goHome() {
        val active = _uiState.value.activeTab
        navigateToUrl(if (active.isIncognito) "velto://incognito" else "velto://start")
    }

    // --- Speed Dial Customization ---

    fun addSpeedDialShortcut(title: String, rawUrl: String) {
        val url = resolveInputToUrl(rawUrl, _uiState.value.settings.searchEngine)
        val cleanTitle = title.trim().ifBlank { formatTitleFromUrl(url) }
        val badge = cleanTitle.take(2).uppercase()
        val item = SpeedDialItem(
            id = "sd_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            url = url,
            badge = badge,
            colorIndex = _uiState.value.speedDial.size % 8
        )
        _uiState.update { state ->
            val updated = state.speedDial + item
            repository.saveSpeedDial(updated)
            state.copy(speedDial = updated)
        }
        showToast("Added \"$cleanTitle\" to Speed Dial")
    }

    fun removeSpeedDialShortcut(id: String) {
        _uiState.update { state ->
            val updated = state.speedDial.filterNot { it.id == id }
            repository.saveSpeedDial(updated)
            state.copy(speedDial = updated)
        }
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
            createdAt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date())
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
            val updated = (listOf(item) + state.history).take(100)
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
        if (clearCookies) {
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
        }
        if (clearCache) {
            android.webkit.WebStorage.getInstance().deleteAllData()
        }
        _uiState.update { state ->
            val updatedHistory = if (clearHistory) emptyList() else state.history
            if (clearHistory) repository.saveHistory(emptyList())
            val updatedDownloads = if (clearDownloads) {
                val filtered = state.downloads.filter { it.status == DownloadStatus.DOWNLOADING }
                repository.saveDownloads(filtered)
                filtered
            } else {
                state.downloads
            }
            state.copy(
                history = updatedHistory,
                downloads = updatedDownloads,
                showClearHistoryDialog = false
            )
        }
        showToast("Selected browsing data cleared")
    }

    // --- Real Device Downloads via DownloadManager ---

    fun setDownloadFilter(filter: DownloadFilter) {
        _uiState.update { it.copy(downloadFilter = filter) }
    }

    fun enqueueRealDownload(url: String, fileName: String, mimeType: String) {
        try {
            val dm = getApplication<Application>().getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription("Downloading via Velto-Browser")
                setMimeType(mimeType)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val downloadId = dm.enqueue(request)
            val ext = fileName.substringAfterLast('.', "FILE").uppercase().take(4)
            val newItem = DownloadItem(
                id = "dl_${UUID.randomUUID().toString().take(8)}",
                systemDownloadId = downloadId,
                fileName = fileName,
                url = url,
                totalMb = 0f,
                downloadedMb = 0f,
                status = DownloadStatus.DOWNLOADING,
                fileType = ext
            )
            _uiState.update { state ->
                val updated = listOf(newItem) + state.downloads
                repository.saveDownloads(updated)
                state.copy(downloads = updated)
            }
            startDownloadProgressPolling()
            showToast("Downloading $fileName")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enqueue download", e)
            showToast("Download failed: ${e.localizedMessage ?: "Unsupported URL"}")
        }
    }

    fun deleteDownload(id: String) {
        _uiState.update { state ->
            val target = state.downloads.firstOrNull { it.id == id }
            if (target != null && target.systemDownloadId > 0L) {
                try {
                    val dm = getApplication<Application>().getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.remove(target.systemDownloadId)
                } catch (_: Exception) {
                }
            }
            val updated = state.downloads.filterNot { it.id == id }
            repository.saveDownloads(updated)
            state.copy(downloads = updated)
        }
    }

    private fun startDownloadProgressPolling() {
        if (downloadPollJob?.isActive == true) return
        downloadPollJob = viewModelScope.launch {
            val dm = getApplication<Application>().getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            while (true) {
                val activeDownloads = _uiState.value.downloads.filter {
                    it.status == DownloadStatus.DOWNLOADING && it.systemDownloadId > 0L
                }
                if (activeDownloads.isEmpty()) break

                val updatedMap = mutableMapOf<String, DownloadItem>()
                activeDownloads.forEach { item ->
                    val query = DownloadManager.Query().setFilterById(item.systemDownloadId)
                    dm.query(query)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val bytesDownloaded = cursor.getLong(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            )
                            val bytesTotal = cursor.getLong(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            )
                            val statusInt = cursor.getInt(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                            )
                            val nextStatus = when (statusInt) {
                                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                                DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                                DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                                else -> DownloadStatus.DOWNLOADING
                            }
                            updatedMap[item.id] = item.copy(
                                downloadedMb = bytesDownloaded / (1024f * 1024f),
                                totalMb = if (bytesTotal > 0) bytesTotal / (1024f * 1024f) else item.totalMb,
                                status = nextStatus
                            )
                        }
                    }
                }

                if (updatedMap.isNotEmpty()) {
                    _uiState.update { state ->
                        val updated = state.downloads.map { updatedMap[it.id] ?: it }
                        repository.saveDownloads(updated)
                        state.copy(downloads = updated)
                    }
                }
                delay(1000L)
            }
        }
    }

    // --- Real Functional Extensions ---

    fun toggleExtensionEnabled(id: String) {
        when (id) {
            "ext_adblock" -> {
                val next = !(_uiState.value.settings.adBlockerEnabled && _uiState.value.settings.trackerShieldEnabled)
                updateSettings { it.copy(adBlockerEnabled = next, trackerShieldEnabled = next) }
            }
            "ext_darkreader" -> {
                val next = !_uiState.value.darkReaderEnabled
                repository.setDarkReaderEnabled(next)
                _uiState.update { state ->
                    state.copy(
                        darkReaderEnabled = next,
                        extensions = repository.loadExtensions(state.settings)
                    )
                }
                showToast(if (next) "Dark Reader enabled for webpages" else "Dark Reader disabled")
            }
            "ext_desktop_view" -> toggleDesktopSite()
            "ext_https_guard" -> toggleHttpsOnly()
            "ext_ai_summarizer" -> summarizeCurrentPage()
        }
    }

    // --- Local APK Updater ---

    fun inspectLocalApk(uri: Uri) {
        viewModelScope.launch {
            val result = LocalApkUpdater.inspectLocalApk(getApplication(), uri)
            _uiState.update { it.copy(localApkInspection = result) }
        }
    }

    fun openDeviceDownloadsToInstallApk() {
        val opened = LocalApkUpdater.openDeviceDownloads(getApplication())
        if (!opened) {
            showToast("Open your phone's Files / Downloads app to install the downloaded APK")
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

    fun setSearchEngine(engine: SearchEngine) {
        updateSettings { it.copy(searchEngine = engine) }
        showToast("Search engine set to ${engine.label}")
    }

    fun cycleWallpaper() {
        updateSettings { it.copy(wallpaperIndex = (it.wallpaperIndex + 1) % 3) }
    }

    private fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
            repository.saveSettings(updated)
            state.copy(
                settings = updated,
                extensions = repository.loadExtensions(updated)
            )
        }
    }

    // --- Firebase AI Logic: Velto AI & Page Summarizer ---

    fun askVeltoAi(query: String) {
        val trimmed = query.trim().ifEmpty { return }
        launchAiInference(
            label = "Velto AI · \"$trimmed\"",
            prompt = """
                You are Velto AI, a concise, helpful assistant built into Velto-Browser.
                Answer the user's query clearly and concisely.
                Query: $trimmed
            """.trimIndent()
        )
    }

    fun summarizeCurrentPage(customContext: String? = null) {
        val tab = _uiState.value.activeTab
        val pageContext = customContext ?: "Page Title: ${tab.title}\nURL: ${tab.url}"
        launchAiInference(
            label = "Velto AI Page Summarizer",
            prompt = """
                You are the Velto AI Page Summarizer extension inside Velto-Browser.
                Provide a crisp summary and key takeaways for the following webpage:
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
