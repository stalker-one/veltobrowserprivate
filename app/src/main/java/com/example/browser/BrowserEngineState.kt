package com.example.browser

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.model.BrowserTab
import com.example.model.DownloadFilter
import com.example.model.PlatformMode
import com.example.model.SearchEngine
import com.example.model.SettingsSection
import com.example.model.VeltoPage
import java.net.URLEncoder
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

@Stable
class BrowserEngineState(
    initialTabs: List<BrowserTab> = listOf(defaultInitialTab()),
    initialActiveTabId: String = initialTabs.first().id,
    initialPlatformMode: PlatformMode = PlatformMode.ANDROID_FULLSCREEN,
    initialBookmarkFolder: String = "All Bookmarks",
    initialBookmarkGridView: Boolean = true,
    initialDownloadFilter: DownloadFilter = DownloadFilter.ALL,
    initialSettingsSection: SettingsSection = SettingsSection.APPEARANCE,
    initialShowSearchOverlay: Boolean = false,
    initialShowBottomMenuSheet: Boolean = false,
    initialShowDesktopMenu: Boolean = false,
    initialShowAddBookmarkDialog: Boolean = false,
    initialShowClearHistoryDialog: Boolean = false,
    initialShowQrScannerDialog: Boolean = false,
    initialWebBundles: Map<String, Bundle> = emptyMap(),
    initialRecentlyClosedTabs: List<BrowserTab> = emptyList()
) {
    var tabs by mutableStateOf(initialTabs.ifEmpty { listOf(defaultInitialTab()) })
        private set

    var activeTabId by mutableStateOf(initialActiveTabId)
        private set

    var platformMode by mutableStateOf(initialPlatformMode)
        private set

    var selectedBookmarkFolder by mutableStateOf(initialBookmarkFolder)
        private set

    var isBookmarkGridView by mutableStateOf(initialBookmarkGridView)
        private set

    var downloadFilter by mutableStateOf(initialDownloadFilter)
        private set

    var selectedSettingsSection by mutableStateOf(initialSettingsSection)
        private set

    var showSearchOverlay by mutableStateOf(initialShowSearchOverlay)
        private set

    var showBottomMenuSheet by mutableStateOf(initialShowBottomMenuSheet)
        private set

    var showDesktopMenu by mutableStateOf(initialShowDesktopMenu)
        private set

    var showAddBookmarkDialog by mutableStateOf(initialShowAddBookmarkDialog)
        private set

    var showClearHistoryDialog by mutableStateOf(initialShowClearHistoryDialog)
        private set

    var showQrScannerDialog by mutableStateOf(initialShowQrScannerDialog)
        private set

    var showFindInPage by mutableStateOf(false)
        private set

    var findQuery by mutableStateOf("")
        private set

    var findActiveOrdinal by mutableIntStateOf(0)
        private set

    var findTotalMatches by mutableIntStateOf(0)
        private set

    var recentlyClosedTabs by mutableStateOf(initialRecentlyClosedTabs)
        private set

    var refreshNonce by mutableIntStateOf(0)
        private set

    var webNavigationRevision by mutableIntStateOf(0)
        private set

    private val _tabLoadProgress = mutableStateMapOf<String, Int>()
    private val _savedWebBundles = mutableMapOf<String, Bundle>().apply {
        putAll(initialWebBundles)
    }

    val activeTab: BrowserTab by derivedStateOf {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    }

    val currentPage: VeltoPage by derivedStateOf {
        VeltoPage.fromUrl(activeTab.url, activeTab.title)
    }

    val tabCount: Int by derivedStateOf { tabs.size }

    val isCurrentTabIncognito: Boolean by derivedStateOf {
        activeTab.isIncognito || currentPage is VeltoPage.Incognito
    }

    val incognitoTabCount: Int by derivedStateOf {
        tabs.count { it.isIncognito }
    }

    val isStartPage: Boolean by derivedStateOf { currentPage is VeltoPage.Start }

    val isTabsPage: Boolean by derivedStateOf { currentPage is VeltoPage.Tabs }

    val canReopenClosedTab: Boolean by derivedStateOf { recentlyClosedTabs.isNotEmpty() }

    val canGoBack: Boolean by derivedStateOf {
        @Suppress("UNUSED_EXPRESSION")
        webNavigationRevision
        val current = activeTab
        current.backStack.isNotEmpty() ||
            (current.url.startsWith("http") && WebViewPool.canGoBack(current.id))
    }

    val canGoForward: Boolean by derivedStateOf {
        @Suppress("UNUSED_EXPRESSION")
        webNavigationRevision
        val current = activeTab
        current.forwardStack.isNotEmpty() ||
            (current.url.startsWith("http") && WebViewPool.canGoForward(current.id))
    }

    fun progressForTab(tabId: String): Int = _tabLoadProgress[tabId] ?: 100

    fun updatePlatformMode(mode: PlatformMode) {
        platformMode = mode
        showDesktopMenu = false
        showBottomMenuSheet = false
    }

    fun selectTab(tabId: String) {
        if (tabs.any { it.id == tabId }) {
            activeTabId = tabId
            showBottomMenuSheet = false
            showDesktopMenu = false
        }
    }

    fun createNewTab(
        url: String = "velto://start",
        isIncognito: Boolean = false,
        onRecordHistory: ((title: String, url: String) -> Unit)? = null
    ) {
        val targetUrl = if (isIncognito && url == "velto://start") "velto://incognito" else url
        val page = VeltoPage.fromUrl(targetUrl, formatTitleFromUrl(targetUrl))
        val isWeb = page is VeltoPage.Web
        val newTab = BrowserTab(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            url = page.url,
            title = page.title,
            isIncognito = isIncognito,
            isLoading = isWeb,
            loadProgress = if (isWeb) 12 else 100,
            trackersBlocked = 0
        )
        if (isWeb) {
            _tabLoadProgress[newTab.id] = 12
        }
        tabs = tabs + newTab
        activeTabId = newTab.id
        showBottomMenuSheet = false
        showDesktopMenu = false
        if (!isIncognito && isWeb) {
            onRecordHistory?.invoke(page.title, page.url)
        }
        webNavigationRevision++
    }

    fun closeTab(tabId: String) {
        val closingTab = tabs.firstOrNull { it.id == tabId }
        if (closingTab != null &&
            !closingTab.isIncognito &&
            !closingTab.url.equals("velto://start", ignoreCase = true) &&
            !closingTab.url.equals("velto://tabs", ignoreCase = true)
        ) {
            recentlyClosedTabs = (listOf(closingTab) + recentlyClosedTabs).take(10)
        }

        WebViewPool.destroyTab(tabId)
        _tabLoadProgress.remove(tabId)
        _savedWebBundles.remove(tabId)
        if (activeTabId == tabId) {
            showFindInPage = false
            findQuery = ""
            findActiveOrdinal = 0
            findTotalMatches = 0
        }

        val remaining = tabs.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fallback = BrowserTab(
                id = "tab_${UUID.randomUUID().toString().take(8)}",
                url = "velto://start",
                title = "Start Page"
            )
            tabs = listOf(fallback)
            activeTabId = fallback.id
        } else {
            val nextActive = if (activeTabId == tabId) remaining.last().id else activeTabId
            tabs = remaining
            activeTabId = nextActive
        }
    }

    fun reopenLastClosedTab(): Boolean {
        val last = recentlyClosedTabs.firstOrNull() ?: return false
        return reopenClosedTabById(last.id)
    }

    fun reopenClosedTabById(tabId: String): Boolean {
        val target = recentlyClosedTabs.firstOrNull { it.id == tabId } ?: return false
        recentlyClosedTabs = recentlyClosedTabs.filterNot { it.id == tabId }
        val restored = target.copy(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            isLoading = target.url.startsWith("http", ignoreCase = true)
        )
        tabs = tabs + restored
        activeTabId = restored.id
        showBottomMenuSheet = false
        showDesktopMenu = false
        if (restored.url.startsWith("http", ignoreCase = true)) {
            _tabLoadProgress[restored.id] = 10
            WebViewPool.loadUrl(restored.id, restored.url)
        }
        webNavigationRevision++
        return true
    }

    fun moveTab(tabId: String, delta: Int) {
        val currentIndex = tabs.indexOfFirst { it.id == tabId }
        if (currentIndex < 0) return
        val targetIndex = (currentIndex + delta).coerceIn(0, tabs.lastIndex)
        if (targetIndex == currentIndex) return
        val mutable = tabs.toMutableList()
        val moved = mutable.removeAt(currentIndex)
        mutable.add(targetIndex, moved)
        tabs = mutable
    }

    fun duplicateTab(tabId: String) {
        val source = tabs.firstOrNull { it.id == tabId } ?: return
        val copy = source.copy(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            isLoading = false,
            loadProgress = 100
        )
        val idx = tabs.indexOfFirst { it.id == tabId }
        val mutable = tabs.toMutableList()
        mutable.add((idx + 1).coerceAtMost(mutable.size), copy)
        tabs = mutable
        activeTabId = copy.id
    }

    fun closeAllTabs(incognitoOnly: Boolean = false): Int {
        val toClose = if (incognitoOnly) tabs.filter { it.isIncognito } else tabs
        if (toClose.isEmpty()) return 0
        val archivable = toClose.filter {
            !it.isIncognito &&
                !it.url.equals("velto://start", ignoreCase = true) &&
                !it.url.equals("velto://tabs", ignoreCase = true)
        }
        if (archivable.isNotEmpty()) {
            recentlyClosedTabs = (archivable.reversed() + recentlyClosedTabs).take(10)
        }
        toClose.forEach { closing ->
            WebViewPool.destroyTab(closing.id)
            _tabLoadProgress.remove(closing.id)
            _savedWebBundles.remove(closing.id)
        }
        val remaining = if (incognitoOnly) tabs.filterNot { it.isIncognito } else emptyList()
        if (remaining.isEmpty()) {
            val fallback = BrowserTab(
                id = "tab_${UUID.randomUUID().toString().take(8)}",
                url = "velto://start",
                title = "Start Page"
            )
            tabs = listOf(fallback)
            activeTabId = fallback.id
        } else {
            tabs = remaining
            if (remaining.none { it.id == activeTabId }) {
                activeTabId = remaining.last().id
            }
        }
        showFindInPage = false
        findQuery = ""
        findActiveOrdinal = 0
        findTotalMatches = 0
        return toClose.size
    }

    fun toggleIncognitoMode(): Boolean {
        return if (isCurrentTabIncognito) {
            val standardTab = tabs.lastOrNull { !it.isIncognito && !it.url.equals("velto://incognito", ignoreCase = true) }
            if (standardTab != null) {
                activeTabId = standardTab.id
            } else {
                createNewTab(url = "velto://start", isIncognito = false)
            }
            showBottomMenuSheet = false
            showDesktopMenu = false
            false
        } else {
            val existingPrivate = tabs.lastOrNull { it.isIncognito }
            if (existingPrivate != null) {
                activeTabId = existingPrivate.id
                showBottomMenuSheet = false
                showDesktopMenu = false
            } else {
                createNewTab(url = "velto://incognito", isIncognito = true)
            }
            true
        }
    }

    fun exitIncognitoAndClear(): Int {
        val closed = closeAllTabs(incognitoOnly = true)
        if (activeTab.url.equals("velto://incognito", ignoreCase = true)) {
            navigateToUrl("velto://start", customTitle = "Start Page", httpsOnlyEnabled = true)
        }
        showBottomMenuSheet = false
        showDesktopMenu = false
        return closed
    }

    fun navigateToInput(
        rawInput: String,
        searchEngine: SearchEngine,
        httpsOnlyEnabled: Boolean,
        stripTrackingParams: Boolean = false,
        onRecordHistory: (title: String, url: String) -> Unit = { _, _ -> }
    ) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val resolvedUrl = resolveInputToUrl(trimmed, searchEngine)
        navigateToUrl(
            url = resolvedUrl,
            customTitle = null,
            httpsOnlyEnabled = httpsOnlyEnabled,
            stripTrackingParams = stripTrackingParams,
            onRecordHistory = onRecordHistory
        )
    }

    fun navigateToUrl(
        url: String,
        customTitle: String? = null,
        httpsOnlyEnabled: Boolean = true,
        stripTrackingParams: Boolean = false,
        onRecordHistory: (title: String, url: String) -> Unit = { _, _ -> }
    ) {
        val httpsUrl = if (httpsOnlyEnabled && url.startsWith("http://", ignoreCase = true)) {
            "https://" + url.removePrefix("http://")
        } else {
            url
        }
        val cleanUrl = if (stripTrackingParams && httpsUrl.startsWith("http", ignoreCase = true)) {
            stripUtmParams(httpsUrl)
        } else {
            httpsUrl
        }

        val page = VeltoPage.fromUrl(cleanUrl, customTitle ?: formatTitleFromUrl(cleanUrl))
        val current = activeTab

        showSearchOverlay = false
        showBottomMenuSheet = false
        showDesktopMenu = false

        if (current.url.equals(page.url, ignoreCase = true)) {
            if (page is VeltoPage.Web) {
                _tabLoadProgress[current.id] = 12
                WebViewPool.reloadOrLoad(current.id, page.webUrl)
            }
            return
        }

        if (page is VeltoPage.Web) {
            _tabLoadProgress[current.id] = 10
            WebViewPool.loadUrl(current.id, page.webUrl)
        } else {
            WebViewPool.stopLoading(current.id)
            _tabLoadProgress[current.id] = 100
        }

        tabs = tabs.map { tab ->
            if (tab.id == activeTabId) {
                tab.copy(
                    backStack = tab.backStack + tab.url,
                    forwardStack = emptyList(),
                    url = page.url,
                    title = page.title,
                    isLoading = page is VeltoPage.Web
                )
            } else tab
        }

        if (!current.isIncognito && page is VeltoPage.Web) {
            onRecordHistory(page.title, page.url)
        }
        webNavigationRevision++
    }

    fun updateActiveWebMetadata(
        tabId: String,
        title: String?,
        isLoading: Boolean,
        currentUrl: String?,
        progress: Int
    ) {
        val clampedProgress = progress.coerceIn(0, 100)
        if (_tabLoadProgress[tabId] != clampedProgress) {
            _tabLoadProgress[tabId] = clampedProgress
        }

        val target = tabs.firstOrNull { it.id == tabId } ?: return
        val nextTitle = title?.takeIf { it.isNotBlank() } ?: target.title
        val nextUrl = currentUrl?.takeIf { it.startsWith("http") } ?: target.url
        if (target.title == nextTitle && target.isLoading == isLoading && target.url == nextUrl) {
            if (!isLoading) webNavigationRevision++
            return
        }

        tabs = tabs.map { tab ->
            if (tab.id == tabId) {
                tab.copy(
                    title = nextTitle,
                    isLoading = isLoading,
                    url = nextUrl
                )
            } else tab
        }
        webNavigationRevision++
    }

    fun incrementTabTrackerBlocked(tabId: String) {
        tabs = tabs.map { tab ->
            if (tab.id == tabId) tab.copy(trackersBlocked = tab.trackersBlocked + 1)
            else tab
        }
    }

    fun goBack(): Boolean {
        val current = activeTab
        if (current.url.startsWith("http") && WebViewPool.goBack(current.id)) {
            webNavigationRevision++
            return true
        }
        if (current.backStack.isEmpty()) return false
        val previousUrl = current.backStack.last()
        val page = VeltoPage.fromUrl(previousUrl, formatTitleFromUrl(previousUrl))
        if (page is VeltoPage.Web) {
            WebViewPool.loadUrl(current.id, page.webUrl)
        } else {
            WebViewPool.stopLoading(current.id)
        }
        tabs = tabs.map { tab ->
            if (tab.id == activeTabId) {
                tab.copy(
                    backStack = tab.backStack.dropLast(1),
                    forwardStack = tab.forwardStack + tab.url,
                    url = page.url,
                    title = page.title
                )
            } else tab
        }
        webNavigationRevision++
        return true
    }

    fun goForward(): Boolean {
        val current = activeTab
        if (current.url.startsWith("http") && WebViewPool.goForward(current.id)) {
            webNavigationRevision++
            return true
        }
        if (current.forwardStack.isEmpty()) return false
        val nextUrl = current.forwardStack.last()
        val page = VeltoPage.fromUrl(nextUrl, formatTitleFromUrl(nextUrl))
        if (page is VeltoPage.Web) {
            WebViewPool.loadUrl(current.id, page.webUrl)
        } else {
            WebViewPool.stopLoading(current.id)
        }
        tabs = tabs.map { tab ->
            if (tab.id == activeTabId) {
                tab.copy(
                    backStack = tab.backStack + tab.url,
                    forwardStack = tab.forwardStack.dropLast(1),
                    url = page.url,
                    title = page.title
                )
            } else tab
        }
        webNavigationRevision++
        return true
    }

    fun canCurrentTabGoBack(): Boolean = canGoBack

    fun canCurrentTabGoForward(): Boolean = canGoForward

    fun reloadCurrentTab(onInternalPageRefresh: (VeltoPage) -> Unit = {}) {
        val current = activeTab
        refreshNonce++
        if (current.url.startsWith("http", ignoreCase = true)) {
            _tabLoadProgress[current.id] = 12
            tabs = tabs.map { tab ->
                if (tab.id == current.id) tab.copy(isLoading = true) else tab
            }
            WebViewPool.reloadOrLoad(current.id, current.url)
        } else {
            _tabLoadProgress[current.id] = 100
            onInternalPageRefresh(VeltoPage.fromUrl(current.url, current.title))
        }
    }

    fun goHome(httpsOnlyEnabled: Boolean) {
        navigateToUrl(
            url = "velto://start",
            customTitle = "Start Page",
            httpsOnlyEnabled = httpsOnlyEnabled
        )
    }

    fun setSearchOverlayVisible(visible: Boolean) {
        showSearchOverlay = visible
    }

    fun setBottomMenuVisible(visible: Boolean) {
        showBottomMenuSheet = visible
    }

    fun setDesktopMenuVisible(visible: Boolean) {
        showDesktopMenu = visible
    }

    fun setAddBookmarkDialogVisible(visible: Boolean) {
        showAddBookmarkDialog = visible
    }

    fun setClearHistoryDialogVisible(visible: Boolean) {
        showClearHistoryDialog = visible
    }

    fun setQrScannerDialogVisible(visible: Boolean) {
        showQrScannerDialog = visible
    }

    fun setFindInPageVisible(visible: Boolean) {
        showFindInPage = visible
        showBottomMenuSheet = false
        showDesktopMenu = false
        if (!visible) {
            findQuery = ""
            findActiveOrdinal = 0
            findTotalMatches = 0
            WebViewPool.clearFindMatches(activeTabId)
        }
    }

    fun updateFindQuery(query: String) {
        findQuery = query
        WebViewPool.findInPage(activeTabId, query) { activeOrdinal, totalMatches ->
            findActiveOrdinal = activeOrdinal
            findTotalMatches = totalMatches
        }
    }

    fun stepFindMatch(forward: Boolean) {
        if (findQuery.isNotBlank()) {
            WebViewPool.findNext(activeTabId, forward)
        }
    }

    fun selectBookmarkFolder(folder: String) {
        selectedBookmarkFolder = folder
    }

    fun toggleBookmarkGridView() {
        isBookmarkGridView = !isBookmarkGridView
    }

    fun updateDownloadFilter(filter: DownloadFilter) {
        downloadFilter = filter
    }

    fun selectSettingsSection(section: SettingsSection) {
        selectedSettingsSection = section
    }

    fun saveWebBundle(tabId: String, bundle: Bundle) {
        _savedWebBundles[tabId] = bundle
    }

    fun consumeWebBundle(tabId: String): Bundle? = _savedWebBundles[tabId]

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

    private fun stripUtmParams(rawUrl: String): String {
        return try {
            val uri = Uri.parse(rawUrl)
            val trackingKeys = setOf("utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "fbclid", "gclid", "si")
            val names = uri.queryParameterNames
            if (names.none { it in trackingKeys }) return rawUrl
            val builder = uri.buildUpon().clearQuery()
            names.filterNot { it in trackingKeys }.forEach { key ->
                uri.getQueryParameters(key).forEach { value ->
                    builder.appendQueryParameter(key, value)
                }
            }
            builder.build().toString()
        } catch (_: Exception) {
            rawUrl
        }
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

    companion object {
        private const val KEY_TABS_JSON = "tabs_json"
        private const val KEY_ACTIVE_TAB_ID = "active_tab_id"
        private const val KEY_PLATFORM_MODE = "platform_mode"
        private const val KEY_BOOKMARK_FOLDER = "bookmark_folder"
        private const val KEY_BOOKMARK_GRID = "bookmark_grid"
        private const val KEY_DOWNLOAD_FILTER = "download_filter"
        private const val KEY_SETTINGS_SECTION = "settings_section"
        private const val KEY_SHOW_SEARCH = "show_search"
        private const val KEY_SHOW_BOTTOM_MENU = "show_bottom_menu"
        private const val KEY_SHOW_DESKTOP_MENU = "show_desktop_menu"
        private const val KEY_SHOW_ADD_BOOKMARK = "show_add_bookmark"
        private const val KEY_SHOW_CLEAR_HISTORY = "show_clear_history"
        private const val KEY_SHOW_QR = "show_qr"
        private const val KEY_WEB_BUNDLES = "web_bundles"
        private const val KEY_RECENTLY_CLOSED_JSON = "recently_closed_json"

        private const val SESSION_PREFS = "velto_browser_session"
        private const val PREF_OPEN_TABS_JSON = "open_tabs_json"
        private const val PREF_ACTIVE_TAB_ID = "active_tab_id"
        private const val PREF_RECENTLY_CLOSED_JSON = "recently_closed_tabs_json"
        private const val PREF_STARTUP_BEHAVIOR = "startup_behavior_mirror"

        fun defaultInitialTab(): BrowserTab = BrowserTab(
            id = "tab_1",
            url = "velto://start",
            title = "Start Page",
            isIncognito = false,
            trackersBlocked = 0
        )

        val Saver: Saver<BrowserEngineState, Bundle> = Saver(
            save = { state ->
                val webBundles = Bundle()
                state.tabs.forEach { tab ->
                    val liveBundle = WebViewPool.saveTabState(tab.id)
                        ?: state._savedWebBundles[tab.id]
                    if (liveBundle != null) {
                        webBundles.putBundle(tab.id, liveBundle)
                    }
                }
                Bundle().apply {
                    putString(KEY_TABS_JSON, serializeTabs(state.tabs))
                    putString(KEY_ACTIVE_TAB_ID, state.activeTabId)
                    putString(KEY_PLATFORM_MODE, state.platformMode.name)
                    putString(KEY_BOOKMARK_FOLDER, state.selectedBookmarkFolder)
                    putBoolean(KEY_BOOKMARK_GRID, state.isBookmarkGridView)
                    putString(KEY_DOWNLOAD_FILTER, state.downloadFilter.name)
                    putString(KEY_SETTINGS_SECTION, state.selectedSettingsSection.name)
                    putBoolean(KEY_SHOW_SEARCH, state.showSearchOverlay)
                    putBoolean(KEY_SHOW_BOTTOM_MENU, state.showBottomMenuSheet)
                    putBoolean(KEY_SHOW_DESKTOP_MENU, state.showDesktopMenu)
                    putBoolean(KEY_SHOW_ADD_BOOKMARK, state.showAddBookmarkDialog)
                    putBoolean(KEY_SHOW_CLEAR_HISTORY, state.showClearHistoryDialog)
                    putBoolean(KEY_SHOW_QR, state.showQrScannerDialog)
                    putBundle(KEY_WEB_BUNDLES, webBundles)
                    putString(KEY_RECENTLY_CLOSED_JSON, serializeTabs(state.recentlyClosedTabs))
                }
            },
            restore = { bundle ->
                val restoredTabs = deserializeTabs(bundle.getString(KEY_TABS_JSON))
                    .ifEmpty { listOf(defaultInitialTab()) }
                val activeId = bundle.getString(KEY_ACTIVE_TAB_ID)
                    ?.takeIf { id -> restoredTabs.any { it.id == id } }
                    ?: restoredTabs.first().id
                val platformMode = PlatformMode.entries.firstOrNull {
                    it.name == bundle.getString(KEY_PLATFORM_MODE)
                } ?: PlatformMode.ANDROID_FULLSCREEN
                val downloadFilter = DownloadFilter.entries.firstOrNull {
                    it.name == bundle.getString(KEY_DOWNLOAD_FILTER)
                } ?: DownloadFilter.ALL
                val settingsSection = SettingsSection.entries.firstOrNull {
                    it.name == bundle.getString(KEY_SETTINGS_SECTION)
                } ?: SettingsSection.APPEARANCE

                val restoredWebBundles = mutableMapOf<String, Bundle>()
                val webBundleContainer = bundle.getBundle(KEY_WEB_BUNDLES)
                if (webBundleContainer != null) {
                    restoredTabs.forEach { tab ->
                        webBundleContainer.getBundle(tab.id)?.let { tabBundle ->
                            restoredWebBundles[tab.id] = tabBundle
                        }
                    }
                }

                BrowserEngineState(
                    initialTabs = restoredTabs,
                    initialActiveTabId = activeId,
                    initialPlatformMode = platformMode,
                    initialBookmarkFolder = bundle.getString(KEY_BOOKMARK_FOLDER) ?: "All Bookmarks",
                    initialBookmarkGridView = bundle.getBoolean(KEY_BOOKMARK_GRID, true),
                    initialDownloadFilter = downloadFilter,
                    initialSettingsSection = settingsSection,
                    initialShowSearchOverlay = bundle.getBoolean(KEY_SHOW_SEARCH, false),
                    initialShowBottomMenuSheet = bundle.getBoolean(KEY_SHOW_BOTTOM_MENU, false),
                    initialShowDesktopMenu = bundle.getBoolean(KEY_SHOW_DESKTOP_MENU, false),
                    initialShowAddBookmarkDialog = bundle.getBoolean(KEY_SHOW_ADD_BOOKMARK, false),
                    initialShowClearHistoryDialog = bundle.getBoolean(KEY_SHOW_CLEAR_HISTORY, false),
                    initialShowQrScannerDialog = bundle.getBoolean(KEY_SHOW_QR, false),
                    initialWebBundles = restoredWebBundles,
                    initialRecentlyClosedTabs = deserializeTabs(bundle.getString(KEY_RECENTLY_CLOSED_JSON))
                )
            }
        )

        /**
         * Persists standard (non-incognito) open tabs, active tab id, and recently closed tabs
         * to SharedPreferences so closing Velto-Browser from Android Recents never wipes tabs.
         */
        fun persistSessionToDisk(
            context: Context,
            tabs: List<BrowserTab>,
            activeTabId: String,
            recentlyClosedTabs: List<BrowserTab>,
            commitNow: Boolean = false
        ) {
            runCatching {
                val prefs = context.applicationContext.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)
                val editor = prefs.edit()
                val standardTabs = tabs.filter { !it.isIncognito }
                if (standardTabs.isNotEmpty()) {
                    val persistedActiveId = standardTabs.firstOrNull { it.id == activeTabId }?.id
                        ?: standardTabs.last().id
                    editor.putString(PREF_OPEN_TABS_JSON, serializeTabs(standardTabs))
                    editor.putString(PREF_ACTIVE_TAB_ID, persistedActiveId)
                }
                editor.putString(PREF_RECENTLY_CLOSED_JSON, serializeTabs(recentlyClosedTabs.take(12)))
                if (commitNow) editor.commit() else editor.apply()
            }
        }

        fun createRestoredFromDisk(
            context: Context,
            defaultPlatformMode: PlatformMode = PlatformMode.ANDROID_FULLSCREEN
        ): BrowserEngineState {
            return runCatching {
                val prefs = context.applicationContext.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)
                val savedOpen = deserializeTabs(prefs.getString(PREF_OPEN_TABS_JSON, null))
                    .filter { !it.isIncognito }
                    .map { tab ->
                        tab.copy(
                            isLoading = tab.url.startsWith("http", ignoreCase = true),
                            loadProgress = if (tab.url.startsWith("http", ignoreCase = true)) 12 else 100
                        )
                    }
                val savedRecent = deserializeTabs(prefs.getString(PREF_RECENTLY_CLOSED_JSON, null))
                    .filter { !it.isIncognito }
                    .take(12)
                val startupBehaviorName = prefs.getString(PREF_STARTUP_BEHAVIOR, "CONTINUE_LAST")
                    ?: "CONTINUE_LAST"
                val shouldContinue = startupBehaviorName.equals("CONTINUE_LAST", ignoreCase = true)

                if (shouldContinue && savedOpen.isNotEmpty()) {
                    val savedActiveId = prefs.getString(PREF_ACTIVE_TAB_ID, null)
                        ?.takeIf { id -> savedOpen.any { it.id == id } }
                        ?: savedOpen.last().id
                    BrowserEngineState(
                        initialTabs = savedOpen,
                        initialActiveTabId = savedActiveId,
                        initialPlatformMode = defaultPlatformMode,
                        initialRecentlyClosedTabs = savedRecent
                    )
                } else {
                    // Even when user explicitly chooses Start Page/Homepage, keep previous open
                    // non-start tabs inside Recent Tabs so nothing is ever lost.
                    val archivedPrevious = savedOpen.filter {
                        !it.url.equals("velto://start", ignoreCase = true) &&
                            !it.url.equals("velto://tabs", ignoreCase = true)
                    }
                    val mergedRecent = (archivedPrevious + savedRecent)
                        .distinctBy { it.url }
                        .take(12)
                    BrowserEngineState(
                        initialPlatformMode = defaultPlatformMode,
                        initialRecentlyClosedTabs = mergedRecent
                    )
                }
            }.getOrElse {
                BrowserEngineState(initialPlatformMode = defaultPlatformMode)
            }
        }

        private fun serializeTabs(tabs: List<BrowserTab>): String {
            val arr = JSONArray()
            tabs.forEach { tab ->
                arr.put(JSONObject().apply {
                    put("id", tab.id)
                    put("url", tab.url)
                    put("title", tab.title)
                    put("isIncognito", tab.isIncognito)
                    put("trackersBlocked", tab.trackersBlocked)
                    put("backStack", JSONArray(tab.backStack))
                    put("forwardStack", JSONArray(tab.forwardStack))
                })
            }
            return arr.toString()
        }

        private fun deserializeTabs(raw: String?): List<BrowserTab> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val backArr = o.optJSONArray("backStack")
                    val forwardArr = o.optJSONArray("forwardStack")
                    BrowserTab(
                        id = o.getString("id"),
                        url = o.getString("url"),
                        title = o.getString("title"),
                        isIncognito = o.optBoolean("isIncognito", false),
                        trackersBlocked = o.optInt("trackersBlocked", 0),
                        backStack = if (backArr != null) {
                            (0 until backArr.length()).map { backArr.getString(it) }
                        } else emptyList(),
                        forwardStack = if (forwardArr != null) {
                            (0 until forwardArr.length()).map { forwardArr.getString(it) }
                        } else emptyList()
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

@Composable
fun rememberBrowserEngineState(
    defaultPlatformMode: PlatformMode = PlatformMode.ANDROID_FULLSCREEN
): BrowserEngineState {
    val context = LocalContext.current
    return rememberSaveable(saver = BrowserEngineState.Saver) {
        BrowserEngineState.createRestoredFromDisk(
            context = context,
            defaultPlatformMode = defaultPlatformMode
        )
    }
}
