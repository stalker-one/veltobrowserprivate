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
import com.example.model.BrowserWorkspace
import com.example.model.DownloadFilter
import com.example.model.PlatformMode
import com.example.model.SearchEngine
import com.example.model.SettingsSection
import com.example.model.SplitViewOrientation
import com.example.model.TabGroup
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
    initialRecentlyClosedTabs: List<BrowserTab> = emptyList(),
    initialWorkspaces: List<BrowserWorkspace> = BrowserWorkspace.defaults(),
    initialActiveWorkspaceId: String = initialWorkspaces.firstOrNull()?.id ?: BrowserWorkspace.DEFAULT_PERSONAL_ID,
    initialTabGroups: List<TabGroup> = emptyList(),
    initialIsSplitViewEnabled: Boolean = false,
    initialSplitSecondaryTabId: String? = null,
    initialSplitOrientation: SplitViewOrientation = SplitViewOrientation.HORIZONTAL,
    initialSplitFraction: Float = 0.5f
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

    var workspaces by mutableStateOf(initialWorkspaces.ifEmpty { BrowserWorkspace.defaults() })
        private set

    var activeWorkspaceId by mutableStateOf(
        initialActiveWorkspaceId.takeIf { id -> initialWorkspaces.any { it.id == id } }
            ?: initialWorkspaces.firstOrNull()?.id
            ?: BrowserWorkspace.DEFAULT_PERSONAL_ID
    )
        private set

    var tabGroups by mutableStateOf(initialTabGroups)
        private set

    var isSplitViewEnabled by mutableStateOf(
        initialIsSplitViewEnabled && initialSplitSecondaryTabId != null &&
            initialSplitSecondaryTabId != initialActiveTabId &&
            initialTabs.any { it.id == initialSplitSecondaryTabId }
    )
        private set

    var splitSecondaryTabId by mutableStateOf(
        initialSplitSecondaryTabId?.takeIf { id -> id != initialActiveTabId && initialTabs.any { it.id == id } }
    )
        private set

    var splitOrientation by mutableStateOf(initialSplitOrientation)
        private set

    var splitFraction by mutableStateOf(initialSplitFraction.coerceIn(0.28f, 0.72f))
        private set

    var isDistractionFreeMode by mutableStateOf(false)
        private set

    var showCommandPalette by mutableStateOf(false)
        private set

    var focusAddressBarNonce by mutableIntStateOf(0)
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

    val activeWorkspace: BrowserWorkspace by derivedStateOf {
        workspaces.firstOrNull { it.id == activeWorkspaceId } ?: workspaces.first()
    }

    /**
     * Tabs visible in the active workspace, ordered with pinned tabs first.
     */
    val workspaceTabs: List<BrowserTab> by derivedStateOf {
        val wsTabs = tabs.filter { it.isIncognito || it.workspaceId == activeWorkspaceId }
        val base = wsTabs.ifEmpty { tabs }
        base.sortedByDescending { it.isPinned }
    }

    val unloadedTabCount: Int by derivedStateOf { tabs.count { it.isUnloaded } }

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
        val target = tabs.firstOrNull { it.id == tabId } ?: return
        val now = System.currentTimeMillis()
        if (!target.isIncognito && target.workspaceId != activeWorkspaceId &&
            workspaces.any { it.id == target.workspaceId }
        ) {
            activeWorkspaceId = target.workspaceId
        }
        if (target.isUnloaded || now - target.lastActiveAtMs > 5_000L) {
            tabs = tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        isUnloaded = false,
                        lastActiveAtMs = now,
                        isLoading = if (tab.isUnloaded && tab.url.startsWith("http", true)) true else tab.isLoading
                    )
                } else tab
            }
        }
        activeTabId = tabId
        showBottomMenuSheet = false
        showDesktopMenu = false
        showCommandPalette = false
        webNavigationRevision++
    }

    fun createNewTab(
        url: String = "velto://start",
        isIncognito: Boolean = false,
        workspaceId: String = activeWorkspaceId,
        groupId: String? = null,
        onRecordHistory: ((title: String, url: String) -> Unit)? = null
    ) {
        val targetUrl = if (isIncognito && url == "velto://start") "velto://incognito" else url
        val page = VeltoPage.fromUrl(targetUrl, formatTitleFromUrl(targetUrl))
        val isWeb = page is VeltoPage.Web
        val resolvedWsId = workspaces.firstOrNull { it.id == workspaceId }?.id ?: activeWorkspaceId
        val newTab = BrowserTab(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            url = page.url,
            title = page.title,
            isIncognito = isIncognito,
            isLoading = isWeb,
            loadProgress = if (isWeb) 12 else 100,
            trackersBlocked = 0,
            workspaceId = resolvedWsId,
            groupId = groupId,
            isPinned = false,
            isUnloaded = false,
            lastActiveAtMs = System.currentTimeMillis()
        )
        if (isWeb) {
            _tabLoadProgress[newTab.id] = 12
        }
        tabs = tabs + newTab
        activeTabId = newTab.id
        showBottomMenuSheet = false
        showDesktopMenu = false
        showCommandPalette = false
        if (!isIncognito && isWeb) {
            onRecordHistory?.invoke(page.title, page.url)
        }
        webNavigationRevision++
    }

    // --- Workspaces ---

    fun selectWorkspace(workspaceId: String) {
        if (workspaces.none { it.id == workspaceId }) return
        activeWorkspaceId = workspaceId
        val inWorkspace = tabs.filter { !it.isIncognito && it.workspaceId == workspaceId }
        if (inWorkspace.isNotEmpty()) {
            val next = inWorkspace.maxByOrNull { it.lastActiveAtMs } ?: inWorkspace.first()
            selectTab(next.id)
        } else {
            createNewTab(url = "velto://start", isIncognito = false, workspaceId = workspaceId)
        }
    }

    fun cycleWorkspace(delta: Int = 1) {
        if (workspaces.size <= 1) return
        val idx = workspaces.indexOfFirst { it.id == activeWorkspaceId }.coerceAtLeast(0)
        val nextIdx = (idx + delta).mod(workspaces.size)
        selectWorkspace(workspaces[nextIdx].id)
    }

    fun createWorkspace(
        name: String,
        iconKey: String = "globe",
        colorHex: Long = BrowserWorkspace.paletteHexes[workspaces.size % BrowserWorkspace.paletteHexes.size]
    ): BrowserWorkspace? {
        val cleanName = name.trim().take(28)
        if (cleanName.isEmpty()) return null
        val ws = BrowserWorkspace(
            id = "ws_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            iconKey = iconKey,
            colorHex = colorHex,
            sortOrder = workspaces.size
        )
        workspaces = workspaces + ws
        return ws
    }

    fun renameWorkspace(workspaceId: String, newName: String, colorHex: Long? = null, iconKey: String? = null) {
        val cleanName = newName.trim().take(28)
        if (cleanName.isEmpty()) return
        workspaces = workspaces.map { ws ->
            if (ws.id == workspaceId) {
                ws.copy(
                    name = cleanName,
                    colorHex = colorHex ?: ws.colorHex,
                    iconKey = iconKey ?: ws.iconKey
                )
            } else ws
        }
    }

    fun reorderWorkspace(workspaceId: String, delta: Int) {
        val idx = workspaces.indexOfFirst { it.id == workspaceId }
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, workspaces.lastIndex)
        if (target == idx) return
        val mutable = workspaces.toMutableList()
        val moved = mutable.removeAt(idx)
        mutable.add(target, moved)
        workspaces = mutable.mapIndexed { i, ws -> ws.copy(sortOrder = i) }
    }

    fun deleteWorkspace(workspaceId: String): Boolean {
        if (workspaces.size <= 1) return false
        val remainingWs = workspaces.filterNot { it.id == workspaceId }
        if (remainingWs.size == workspaces.size) return false
        val fallbackWsId = remainingWs.first().id
        tabs = tabs.map { tab ->
            if (tab.workspaceId == workspaceId) tab.copy(workspaceId = fallbackWsId, groupId = null)
            else tab
        }
        tabGroups = tabGroups.filterNot { it.workspaceId == workspaceId }
        workspaces = remainingWs.mapIndexed { i, ws -> ws.copy(sortOrder = i) }
        if (activeWorkspaceId == workspaceId) {
            activeWorkspaceId = fallbackWsId
        }
        return true
    }

    fun moveTabToWorkspace(tabId: String, workspaceId: String) {
        if (workspaces.none { it.id == workspaceId }) return
        val target = tabs.firstOrNull { it.id == tabId } ?: return
        if (target.isIncognito) return
        tabs = tabs.map { tab ->
            if (tab.id == tabId) tab.copy(workspaceId = workspaceId, groupId = null) else tab
        }
        if (activeTabId == tabId && activeWorkspaceId != workspaceId) {
            val stayTab = tabs.firstOrNull { !it.isIncognito && it.workspaceId == activeWorkspaceId }
            if (stayTab != null) {
                activeTabId = stayTab.id
            } else {
                activeWorkspaceId = workspaceId
            }
        }
    }

    // --- Tab Groups & Pinning ---

    fun togglePinTab(tabId: String): Boolean {
        var nowPinned = false
        tabs = tabs.map { tab ->
            if (tab.id == tabId) {
                nowPinned = !tab.isPinned
                tab.copy(isPinned = nowPinned)
            } else tab
        }
        return nowPinned
    }

    fun createTabGroup(name: String, colorHex: Long, initialTabId: String? = null): TabGroup? {
        val cleanName = name.trim().take(24)
        if (cleanName.isEmpty()) return null
        val group = TabGroup(
            id = "grp_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            colorHex = colorHex,
            isCollapsed = false,
            workspaceId = activeWorkspaceId
        )
        tabGroups = tabGroups + group
        if (initialTabId != null) {
            assignTabToGroup(initialTabId, group.id)
        }
        return group
    }

    fun renameTabGroup(groupId: String, newName: String, colorHex: Long? = null) {
        val clean = newName.trim().take(24)
        if (clean.isEmpty()) return
        tabGroups = tabGroups.map { g ->
            if (g.id == groupId) g.copy(name = clean, colorHex = colorHex ?: g.colorHex) else g
        }
    }

    fun toggleTabGroupCollapsed(groupId: String) {
        tabGroups = tabGroups.map { g ->
            if (g.id == groupId) g.copy(isCollapsed = !g.isCollapsed) else g
        }
    }

    fun assignTabToGroup(tabId: String, groupId: String?) {
        tabs = tabs.map { tab ->
            if (tab.id == tabId) tab.copy(groupId = groupId) else tab
        }
    }

    fun closeTabsInGroup(groupId: String): Int {
        val toClose = tabs.filter { it.groupId == groupId }
        toClose.forEach { closeTab(it.id) }
        tabGroups = tabGroups.filterNot { it.id == groupId }
        return toClose.size
    }

    fun deleteTabGroup(groupId: String) {
        tabs = tabs.map { tab ->
            if (tab.groupId == groupId) tab.copy(groupId = null) else tab
        }
        tabGroups = tabGroups.filterNot { it.id == groupId }
    }

    fun newTabToRight(
        afterTabId: String,
        url: String = "velto://start",
        title: String? = null
    ): BrowserTab {
        val anchor = tabs.firstOrNull { it.id == afterTabId }
        val page = VeltoPage.fromUrl(url, title ?: formatTitleFromUrl(url))
        val isWeb = page is VeltoPage.Web
        val newTab = BrowserTab(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            url = page.url,
            title = page.title,
            isIncognito = anchor?.isIncognito ?: false,
            isLoading = isWeb,
            loadProgress = if (isWeb) 12 else 100,
            workspaceId = anchor?.workspaceId ?: activeWorkspaceId,
            groupId = anchor?.groupId,
            lastActiveAtMs = System.currentTimeMillis()
        )
        val idx = tabs.indexOfFirst { it.id == afterTabId }
        tabs = if (idx >= 0) {
            tabs.toMutableList().apply { add(idx + 1, newTab) }
        } else {
            tabs + newTab
        }
        if (isWeb) {
            _tabLoadProgress[newTab.id] = 12
        }
        activeTabId = newTab.id
        webNavigationRevision++
        return newTab
    }

    fun toggleMuteTab(tabId: String): Boolean {
        var nowMuted = false
        tabs = tabs.map { tab ->
            if (tab.id == tabId) {
                nowMuted = !tab.isMuted
                tab.copy(isMuted = nowMuted)
            } else tab
        }
        WebViewPool.setTabMuted(tabId, nowMuted)
        return nowMuted
    }

    fun renameTab(tabId: String, customLabel: String?) {
        val clean = customLabel?.trim()?.take(40)?.ifBlank { null }
        tabs = tabs.map { tab ->
            if (tab.id == tabId) tab.copy(customLabel = clean) else tab
        }
    }

    fun moveTabRelative(tabId: String, delta: Int) {
        val ordered = workspaceTabs
        val localIdx = ordered.indexOfFirst { it.id == tabId }
        if (localIdx < 0) return
        val targetLocalIdx = (localIdx + delta).coerceIn(0, ordered.lastIndex)
        if (targetLocalIdx == localIdx) return
        val neighborId = ordered[targetLocalIdx].id
        val globalFrom = tabs.indexOfFirst { it.id == tabId }
        val globalTo = tabs.indexOfFirst { it.id == neighborId }
        if (globalFrom < 0 || globalTo < 0) return
        val mutable = tabs.toMutableList()
        val moved = mutable.removeAt(globalFrom)
        mutable.add(globalTo, moved)
        tabs = mutable
    }

    fun closeDuplicateTabs(): Int {
        val seen = HashSet<String>()
        val toClose = mutableListOf<String>()
        workspaceTabs.forEach { tab ->
            val key = tab.url.trim().lowercase().removeSuffix("/")
            if (!seen.add(key) && !tab.isPinned) {
                toClose.add(tab.id)
            }
        }
        toClose.forEach { closeTab(it) }
        return toClose.size
    }

    fun setAutoRefresh(tabId: String, intervalSeconds: Int, enabled: Boolean = intervalSeconds > 0) {
        val clamped = if (intervalSeconds <= 0) 0 else intervalSeconds.coerceIn(10, 3600)
        tabs = tabs.map { tab ->
            if (tab.id == tabId) {
                tab.copy(
                    autoRefreshSeconds = clamped,
                    autoRefreshEnabled = enabled && clamped > 0
                )
            } else tab
        }
    }

    fun closeTabsToLeft(tabId: String): Int {
        val ordered = workspaceTabs
        val idx = ordered.indexOfFirst { it.id == tabId }
        if (idx <= 0) return 0
        val toClose = ordered.take(idx).filterNot { it.isPinned }
        toClose.forEach { closeTab(it.id) }
        return toClose.size
    }

    fun closeTabsToRight(tabId: String): Int {
        val ordered = workspaceTabs
        val idx = ordered.indexOfFirst { it.id == tabId }
        if (idx < 0 || idx >= ordered.lastIndex) return 0
        val toClose = ordered.drop(idx + 1).filterNot { it.isPinned }
        toClose.forEach { closeTab(it.id) }
        return toClose.size
    }

    fun closeOtherTabs(tabId: String): Int {
        val toClose = workspaceTabs.filter { it.id != tabId && !it.isPinned }
        toClose.forEach { closeTab(it.id) }
        return toClose.size
    }

    fun cycleActiveTab(delta: Int = 1) {
        val ordered = workspaceTabs
        if (ordered.size <= 1) return
        val idx = ordered.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
        val next = ordered[(idx + delta).mod(ordered.size)]
        selectTab(next.id)
    }

    // --- Automatic & Manual Tab Unloading (Memory Saver) ---

    fun unloadTab(tabId: String): Boolean {
        val target = tabs.firstOrNull { it.id == tabId } ?: return false
        if (target.id == activeTabId || target.id == splitSecondaryTabId || target.isUnloaded) return false
        if (!target.url.startsWith("http", ignoreCase = true)) return false
        WebViewPool.saveTabState(tabId)?.let { bundle ->
            _savedWebBundles[tabId] = bundle
        }
        WebViewPool.destroyTab(tabId)
        _tabLoadProgress.remove(tabId)
        tabs = tabs.map { tab ->
            if (tab.id == tabId) tab.copy(isUnloaded = true, isLoading = false, loadProgress = 0)
            else tab
        }
        return true
    }

    fun unloadInactiveTabs(
        thresholdMinutes: Int,
        protectedTabIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (thresholdMinutes <= 0) return 0
        val cutoffMs = nowMs - thresholdMinutes * 60_000L
        val eligible = tabs.filter { tab ->
            !tab.isUnloaded &&
                !tab.isPinned &&
                !tab.isLoading &&
                tab.id != activeTabId &&
                tab.id != splitSecondaryTabId &&
                tab.id !in protectedTabIds &&
                tab.url.startsWith("http", ignoreCase = true) &&
                tab.lastActiveAtMs <= cutoffMs
        }
        var count = 0
        eligible.forEach { if (unloadTab(it.id)) count++ }
        return count
    }

    // --- Split-View Browsing ---

    fun openSplitView(secondaryTabId: String? = null, orientation: SplitViewOrientation = splitOrientation) {
        val candidate = secondaryTabId
            ?.takeIf { id -> id != activeTabId && tabs.any { it.id == id } }
            ?: tabs.firstOrNull { it.id != activeTabId && !it.isIncognito }?.id
        splitOrientation = orientation
        splitSecondaryTabId = candidate
        isSplitViewEnabled = true
        showCommandPalette = false
        showDesktopMenu = false
        showBottomMenuSheet = false
    }

    fun setSplitSecondaryTab(tabId: String?) {
        if (tabId == null || (tabId != activeTabId && tabs.any { it.id == tabId })) {
            if (tabId != null) {
                tabs = tabs.map { tab ->
                    if (tab.id == tabId && tab.isUnloaded) {
                        tab.copy(isUnloaded = false, lastActiveAtMs = System.currentTimeMillis())
                    } else tab
                }
            }
            splitSecondaryTabId = tabId
        }
    }

    fun updateSplitOrientation(orientation: SplitViewOrientation) {
        splitOrientation = orientation
    }

    fun updateSplitFraction(fraction: Float) {
        splitFraction = fraction.coerceIn(0.28f, 0.72f)
    }

    fun swapSplitPanes() {
        val secondary = splitSecondaryTabId ?: return
        if (secondary == activeTabId || tabs.none { it.id == secondary }) return
        val oldActive = activeTabId
        activeTabId = secondary
        splitSecondaryTabId = oldActive
        splitFraction = (1f - splitFraction).coerceIn(0.28f, 0.72f)
        webNavigationRevision++
    }

    fun exitSplitView() {
        isSplitViewEnabled = false
        splitSecondaryTabId = null
    }

    // --- Distraction-Free (Zen) Mode & Command Palette ---

    fun toggleDistractionFreeMode(): Boolean {
        isDistractionFreeMode = !isDistractionFreeMode
        showCommandPalette = false
        showDesktopMenu = false
        showBottomMenuSheet = false
        return isDistractionFreeMode
    }

    fun updateDistractionFreeMode(enabled: Boolean) {
        isDistractionFreeMode = enabled
    }

    fun setCommandPaletteVisible(visible: Boolean) {
        showCommandPalette = visible
        if (visible) {
            showDesktopMenu = false
            showBottomMenuSheet = false
        }
    }

    fun triggerFocusAddressBar() {
        focusAddressBarNonce++
        showCommandPalette = false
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
        if (splitSecondaryTabId == tabId) {
            splitSecondaryTabId = null
        }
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

        val effectiveLoading = if (clampedProgress >= 100) false else isLoading
        val target = tabs.firstOrNull { it.id == tabId } ?: return
        val nextTitle = title?.takeIf { it.isNotBlank() } ?: target.title
        val nextUrl = currentUrl?.takeIf { it.startsWith("http") } ?: target.url
        if (target.title == nextTitle && target.isLoading == effectiveLoading && target.url == nextUrl) {
            if (!effectiveLoading) webNavigationRevision++
            return
        }

        tabs = tabs.map { tab ->
            if (tab.id == tabId) {
                tab.copy(
                    title = nextTitle,
                    isLoading = effectiveLoading,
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

    fun stopLoadingCurrentTab() {
        val current = activeTab
        WebViewPool.stopLoading(current.id)
        _tabLoadProgress[current.id] = 100
        tabs = tabs.map { tab ->
            if (tab.id == current.id) tab.copy(isLoading = false) else tab
        }
        webNavigationRevision++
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

    private fun resolveInputToUrl(input: String, engine: SearchEngine): String =
        resolveOmniboxInput(input, engine)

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
        private val IPV4_WITH_OPTIONAL_PORT_REGEX = Regex(
            """^(\d{1,3}\.){3}\d{1,3}(:\d{1,5})?([/?#].*)?$"""
        )
        private val IPV6_WITH_OPTIONAL_PORT_REGEX = Regex(
            """^\[[0-9a-fA-F:]+](:\d{1,5})?([/?#].*)?$"""
        )
        private val LOCALHOST_REGEX = Regex(
            """^localhost(:\d{1,5})?([/?#].*)?$""",
            RegexOption.IGNORE_CASE
        )
        private val UNSAFE_OMNIBOX_SCHEME_REGEX = Regex(
            """^(javascript|vbscript|data|file):""",
            RegexOption.IGNORE_CASE
        )

        internal fun resolveOmniboxInput(rawInput: String, engine: SearchEngine): String {
            val input = rawInput.trim()
            if (input.isEmpty()) return "velto://start"
            if (input.startsWith("velto://", ignoreCase = true)) {
                return input.lowercase()
            }
            if (input.startsWith("http://", ignoreCase = true) ||
                input.startsWith("https://", ignoreCase = true)
            ) {
                return input
            }
            if (UNSAFE_OMNIBOX_SCHEME_REGEX.containsMatchIn(input)) {
                val encoded = URLEncoder.encode(input, "UTF-8")
                return engine.searchUrlTemplate.replace("%s", encoded)
            }
            if (LOCALHOST_REGEX.matches(input) || IPV4_WITH_OPTIONAL_PORT_REGEX.matches(input)) {
                return "http://$input"
            }
            if (IPV6_WITH_OPTIONAL_PORT_REGEX.matches(input)) {
                val isLoopback = input.startsWith("[::1]")
                return if (isLoopback) "http://$input" else "https://$input"
            }
            val noWhitespace = input.none { it.isWhitespace() }
            val hostPart = input.substringBefore('/').substringBefore('?').substringBefore('#')
            val hasValidDot = hostPart.contains('.') &&
                !hostPart.startsWith('.') &&
                !hostPart.endsWith('.') &&
                !hostPart.contains("..") &&
                hostPart.length >= 4
            if (noWhitespace && hasValidDot) {
                return "https://$input"
            }
            val encoded = URLEncoder.encode(input, "UTF-8")
            return engine.searchUrlTemplate.replace("%s", encoded)
        }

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
        private const val KEY_WORKSPACES_JSON = "workspaces_json"
        private const val KEY_ACTIVE_WORKSPACE_ID = "active_workspace_id"
        private const val KEY_TAB_GROUPS_JSON = "tab_groups_json"
        private const val KEY_SPLIT_ENABLED = "split_enabled"
        private const val KEY_SPLIT_SECONDARY_ID = "split_secondary_id"
        private const val KEY_SPLIT_ORIENTATION = "split_orientation"
        private const val KEY_SPLIT_FRACTION = "split_fraction"

        private const val SESSION_PREFS = "velto_browser_session"
        private const val PREF_OPEN_TABS_JSON = "open_tabs_json"
        private const val PREF_ACTIVE_TAB_ID = "active_tab_id"
        private const val PREF_RECENTLY_CLOSED_JSON = "recently_closed_tabs_json"
        private const val PREF_WORKSPACES_JSON = "workspaces_json"
        private const val PREF_ACTIVE_WORKSPACE_ID = "active_workspace_id"
        private const val PREF_TAB_GROUPS_JSON = "tab_groups_json"
        private const val PREF_SPLIT_ENABLED = "split_enabled"
        private const val PREF_SPLIT_SECONDARY_ID = "split_secondary_id"
        private const val PREF_SPLIT_ORIENTATION = "split_orientation"
        private const val PREF_SPLIT_FRACTION = "split_fraction"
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
                    putString(KEY_WORKSPACES_JSON, serializeWorkspaces(state.workspaces))
                    putString(KEY_ACTIVE_WORKSPACE_ID, state.activeWorkspaceId)
                    putString(KEY_TAB_GROUPS_JSON, serializeTabGroups(state.tabGroups))
                    putBoolean(KEY_SPLIT_ENABLED, state.isSplitViewEnabled)
                    putString(KEY_SPLIT_SECONDARY_ID, state.splitSecondaryTabId)
                    putString(KEY_SPLIT_ORIENTATION, state.splitOrientation.name)
                    putFloat(KEY_SPLIT_FRACTION, state.splitFraction)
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
                    initialRecentlyClosedTabs = deserializeTabs(bundle.getString(KEY_RECENTLY_CLOSED_JSON)),
                    initialWorkspaces = deserializeWorkspaces(bundle.getString(KEY_WORKSPACES_JSON))
                        .ifEmpty { BrowserWorkspace.defaults() },
                    initialActiveWorkspaceId = bundle.getString(KEY_ACTIVE_WORKSPACE_ID)
                        ?: BrowserWorkspace.DEFAULT_PERSONAL_ID,
                    initialTabGroups = deserializeTabGroups(bundle.getString(KEY_TAB_GROUPS_JSON)),
                    initialIsSplitViewEnabled = bundle.getBoolean(KEY_SPLIT_ENABLED, false),
                    initialSplitSecondaryTabId = bundle.getString(KEY_SPLIT_SECONDARY_ID),
                    initialSplitOrientation = SplitViewOrientation.entries.firstOrNull {
                        it.name == bundle.getString(KEY_SPLIT_ORIENTATION)
                    } ?: SplitViewOrientation.HORIZONTAL,
                    initialSplitFraction = bundle.getFloat(KEY_SPLIT_FRACTION, 0.5f)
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
            workspaces: List<BrowserWorkspace> = BrowserWorkspace.defaults(),
            activeWorkspaceId: String = BrowserWorkspace.DEFAULT_PERSONAL_ID,
            tabGroups: List<TabGroup> = emptyList(),
            isSplitViewEnabled: Boolean = false,
            splitSecondaryTabId: String? = null,
            splitOrientation: SplitViewOrientation = SplitViewOrientation.HORIZONTAL,
            splitFraction: Float = 0.5f,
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
                editor.putString(PREF_WORKSPACES_JSON, serializeWorkspaces(workspaces))
                editor.putString(PREF_ACTIVE_WORKSPACE_ID, activeWorkspaceId)
                editor.putString(PREF_TAB_GROUPS_JSON, serializeTabGroups(tabGroups))
                editor.putBoolean(PREF_SPLIT_ENABLED, isSplitViewEnabled)
                editor.putString(PREF_SPLIT_SECONDARY_ID, splitSecondaryTabId)
                editor.putString(PREF_SPLIT_ORIENTATION, splitOrientation.name)
                editor.putFloat(PREF_SPLIT_FRACTION, splitFraction)
                if (commitNow) editor.commit() else editor.apply()
            }
        }

        fun createRestoredFromDisk(
            context: Context,
            defaultPlatformMode: PlatformMode = PlatformMode.ANDROID_FULLSCREEN
        ): BrowserEngineState {
            return runCatching {
                val prefs = context.applicationContext.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)
                val savedWorkspaces = deserializeWorkspaces(prefs.getString(PREF_WORKSPACES_JSON, null))
                    .ifEmpty { BrowserWorkspace.defaults() }
                val savedActiveWsId = prefs.getString(PREF_ACTIVE_WORKSPACE_ID, null)
                    ?.takeIf { id -> savedWorkspaces.any { it.id == id } }
                    ?: savedWorkspaces.first().id
                val savedGroups = deserializeTabGroups(prefs.getString(PREF_TAB_GROUPS_JSON, null))
                val savedOpen = deserializeTabs(prefs.getString(PREF_OPEN_TABS_JSON, null))
                    .filter { !it.isIncognito }
                    .map { tab ->
                        val wsId = tab.workspaceId.takeIf { id -> savedWorkspaces.any { it.id == id } }
                            ?: savedWorkspaces.first().id
                        tab.copy(
                            workspaceId = wsId,
                            isLoading = !tab.isUnloaded && tab.url.startsWith("http", ignoreCase = true),
                            loadProgress = if (!tab.isUnloaded && tab.url.startsWith("http", ignoreCase = true)) 12 else 100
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
                    val savedSplitOrientation = SplitViewOrientation.entries.firstOrNull {
                        it.name == prefs.getString(PREF_SPLIT_ORIENTATION, null)
                    } ?: SplitViewOrientation.HORIZONTAL
                    BrowserEngineState(
                        initialTabs = savedOpen,
                        initialActiveTabId = savedActiveId,
                        initialPlatformMode = defaultPlatformMode,
                        initialRecentlyClosedTabs = savedRecent,
                        initialWorkspaces = savedWorkspaces,
                        initialActiveWorkspaceId = savedActiveWsId,
                        initialTabGroups = savedGroups,
                        initialIsSplitViewEnabled = prefs.getBoolean(PREF_SPLIT_ENABLED, false),
                        initialSplitSecondaryTabId = prefs.getString(PREF_SPLIT_SECONDARY_ID, null),
                        initialSplitOrientation = savedSplitOrientation,
                        initialSplitFraction = prefs.getFloat(PREF_SPLIT_FRACTION, 0.5f)
                    )
                } else {
                    val archivedPrevious = savedOpen.filter {
                        !it.url.equals("velto://start", ignoreCase = true) &&
                            !it.url.equals("velto://tabs", ignoreCase = true)
                    }
                    val mergedRecent = (archivedPrevious + savedRecent)
                        .distinctBy { it.url }
                        .take(12)
                    BrowserEngineState(
                        initialPlatformMode = defaultPlatformMode,
                        initialRecentlyClosedTabs = mergedRecent,
                        initialWorkspaces = savedWorkspaces,
                        initialActiveWorkspaceId = savedActiveWsId,
                        initialTabGroups = savedGroups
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
                    put("workspaceId", tab.workspaceId)
                    put("groupId", tab.groupId ?: "")
                    put("isPinned", tab.isPinned)
                    put("isUnloaded", tab.isUnloaded)
                    put("lastActiveAtMs", tab.lastActiveAtMs)
                    put("isMuted", tab.isMuted)
                    put("customLabel", tab.customLabel ?: "")
                    put("autoRefreshSeconds", tab.autoRefreshSeconds)
                    put("autoRefreshEnabled", tab.autoRefreshEnabled)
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
                    val grp = o.optString("groupId", "").takeIf { it.isNotBlank() }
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
                        } else emptyList(),
                        workspaceId = o.optString("workspaceId", BrowserWorkspace.DEFAULT_PERSONAL_ID)
                            .ifBlank { BrowserWorkspace.DEFAULT_PERSONAL_ID },
                        groupId = grp,
                        isPinned = o.optBoolean("isPinned", false),
                        isUnloaded = o.optBoolean("isUnloaded", false),
                        lastActiveAtMs = o.optLong("lastActiveAtMs", System.currentTimeMillis()),
                        isMuted = o.optBoolean("isMuted", false),
                        customLabel = o.optString("customLabel", "").takeIf { it.isNotBlank() },
                        autoRefreshSeconds = o.optInt("autoRefreshSeconds", 0),
                        autoRefreshEnabled = o.optBoolean("autoRefreshEnabled", false)
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun serializeWorkspaces(items: List<BrowserWorkspace>): String {
            val arr = JSONArray()
            items.forEach { ws ->
                arr.put(JSONObject().apply {
                    put("id", ws.id)
                    put("name", ws.name)
                    put("iconKey", ws.iconKey)
                    put("colorHex", ws.colorHex)
                    put("sortOrder", ws.sortOrder)
                })
            }
            return arr.toString()
        }

        private fun deserializeWorkspaces(raw: String?): List<BrowserWorkspace> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    BrowserWorkspace(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        iconKey = o.optString("iconKey", "globe"),
                        colorHex = o.optLong("colorHex", 0xFF2563EB),
                        sortOrder = o.optInt("sortOrder", i)
                    )
                }.sortedBy { it.sortOrder }
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun serializeTabGroups(items: List<TabGroup>): String {
            val arr = JSONArray()
            items.forEach { g ->
                arr.put(JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("colorHex", g.colorHex)
                    put("isCollapsed", g.isCollapsed)
                    put("workspaceId", g.workspaceId)
                })
            }
            return arr.toString()
        }

        private fun deserializeTabGroups(raw: String?): List<TabGroup> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    TabGroup(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        colorHex = o.optLong("colorHex", 0xFF2563EB),
                        isCollapsed = o.optBoolean("isCollapsed", false),
                        workspaceId = o.optString("workspaceId", BrowserWorkspace.DEFAULT_PERSONAL_ID)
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
