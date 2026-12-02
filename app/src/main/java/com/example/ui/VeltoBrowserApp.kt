package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.browser.BrowserEngineState
import com.example.browser.rememberBrowserEngineState
import com.example.model.PlatformMode
import com.example.model.VeltoPage
import com.example.ui.components.AddBookmarkDialog
import com.example.ui.components.AndroidBrowserShell
import com.example.ui.components.ClearBrowsingDataDialog
import com.example.ui.components.DesktopBrowserShell
import com.example.ui.components.QrScannerDialog
import com.example.ui.components.VeltoAiSheet
import com.example.ui.components.VeltoSidebarDrawerContent
import com.example.ui.components.VeltoToastBanner
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.IncognitoScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StartPageScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.screens.WebPageScreen
import com.example.ui.theme.VeltoBrowserTheme
import com.example.viewmodel.BrowserUiState
import com.example.viewmodel.BrowserViewModel
import kotlinx.coroutines.launch

@Composable
fun VeltoBrowserApp(
    viewModel: BrowserViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val engineState = rememberBrowserEngineState()
    var initializedLayout by rememberSaveable { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val activeTab = engineState.activeTab
    val currentPage = engineState.currentPage
    val isIncognitoTheme by remember(activeTab.isIncognito, currentPage) {
        derivedStateOf { activeTab.isIncognito || currentPage is VeltoPage.Incognito }
    }
    val isCurrentPageBookmarked by remember(uiState.bookmarks, activeTab.url) {
        derivedStateOf { uiState.isBookmarked(activeTab.url) }
    }
    val canGoBack = remember(
        activeTab.id,
        activeTab.url,
        activeTab.backStack,
        activeTab.isLoading
    ) {
        engineState.canCurrentTabGoBack()
    }
    val canGoForward = remember(
        activeTab.id,
        activeTab.url,
        activeTab.forwardStack,
        activeTab.isLoading
    ) {
        engineState.canCurrentTabGoForward()
    }

    val navigateUrl: (String, String?) -> Unit = { url, title ->
        engineState.navigateToUrl(
            url = url,
            customTitle = title,
            httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled,
            onRecordHistory = viewModel::recordHistory
        )
    }
    val navigateInput: (String) -> Unit = { rawInput ->
        engineState.navigateToInput(
            rawInput = rawInput,
            searchEngine = uiState.settings.searchEngine,
            httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled,
            onRecordHistory = viewModel::recordHistory
        )
    }

    BackHandler(
        enabled = drawerState.isOpen ||
            engineState.showSearchOverlay ||
            uiState.showAiSheet ||
            engineState.showBottomMenuSheet ||
            canGoBack
    ) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            engineState.showSearchOverlay -> engineState.setSearchOverlayVisible(false)
            uiState.showAiSheet -> viewModel.dismissAiSheet()
            engineState.showBottomMenuSheet -> engineState.setBottomMenuVisible(false)
            else -> engineState.goBack()
        }
    }

    VeltoBrowserTheme(
        darkTheme = uiState.settings.isDarkMode,
        isIncognito = isIncognitoTheme
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !engineState.showSearchOverlay,
            drawerContent = {
                VeltoSidebarDrawerContent(
                    activeUrl = activeTab.url,
                    isIncognito = activeTab.isIncognito,
                    tabCount = engineState.tabs.size,
                    platformMode = engineState.platformMode,
                    uiState = uiState,
                    onCloseDrawer = { scope.launch { drawerState.close() } },
                    onNavigatePage = { url -> navigateUrl(url, null) },
                    onSelectPlatform = engineState::updatePlatformMode,
                    onToggleDarkMode = viewModel::toggleDarkMode,
                    onToggleBottomAddressBar = viewModel::toggleBottomAddressBar
                )
            }
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                val isWideScreen = maxWidth >= 760.dp
                LaunchedEffect(isWideScreen) {
                    if (!initializedLayout) {
                        initializedLayout = true
                        if (isWideScreen) {
                            engineState.updatePlatformMode(PlatformMode.DESKTOP_UI)
                        }
                    }
                }

                when (engineState.platformMode) {
                    PlatformMode.DESKTOP_UI -> {
                        DesktopBrowserShell(
                            tabs = engineState.tabs,
                            activeTab = activeTab,
                            isBookmarked = isCurrentPageBookmarked,
                            showDesktopMenu = engineState.showDesktopMenu,
                            uiState = uiState,
                            canGoBack = canGoBack,
                            canGoForward = canGoForward,
                            onOpenSidebar = { scope.launch { drawerState.open() } },
                            onSelectTab = engineState::selectTab,
                            onCloseTab = engineState::closeTab,
                            onNewTab = { incognito -> engineState.createNewTab(isIncognito = incognito) },
                            onNavigateUrl = { url -> navigateUrl(url, null) },
                            onNavigateInput = navigateInput,
                            onBack = { engineState.goBack() },
                            onForward = { engineState.goForward() },
                            onReload = engineState::reloadCurrentTab,
                            onHome = { engineState.goHome(uiState.settings.httpsOnlyEnabled) },
                            onToggleBookmark = { viewModel.toggleBookmark(activeTab.title, activeTab.url) },
                            onToggleTheme = viewModel::toggleDarkMode,
                            onToggleDesktopMenu = engineState::setDesktopMenuVisible,
                            onAdjustZoom = viewModel::adjustZoom,
                            onResetZoom = viewModel::resetZoom,
                            onToggleBookmarksBar = viewModel::toggleBookmarksBar,
                            onSummarizeAi = { viewModel.summarizePage(activeTab.title, activeTab.url) }
                        ) {
                            VeltoPageViewport(
                                engineState = engineState,
                                uiState = uiState,
                                isDesktopMode = true,
                                viewModel = viewModel
                            )
                        }
                    }
                    PlatformMode.ANDROID_APP, PlatformMode.ANDROID_FULLSCREEN -> {
                        AndroidBrowserShell(
                            activeTab = activeTab,
                            tabCount = engineState.tabs.size,
                            isBookmarked = isCurrentPageBookmarked,
                            showSearchOverlay = engineState.showSearchOverlay,
                            showBottomMenuSheet = engineState.showBottomMenuSheet,
                            uiState = uiState,
                            isFramed = engineState.platformMode == PlatformMode.ANDROID_APP,
                            canGoBack = canGoBack,
                            canGoForward = canGoForward,
                            onOpenSidebar = { scope.launch { drawerState.open() } },
                            onNavigateUrl = { url -> navigateUrl(url, null) },
                            onNavigateInput = navigateInput,
                            onBack = { engineState.goBack() },
                            onForward = { engineState.goForward() },
                            onHome = { engineState.goHome(uiState.settings.httpsOnlyEnabled) },
                            onReload = engineState::reloadCurrentTab,
                            onToggleBookmark = { viewModel.toggleBookmark(activeTab.title, activeTab.url) },
                            onOpenSearchOverlay = engineState::setSearchOverlayVisible,
                            onOpenBottomMenu = engineState::setBottomMenuVisible,
                            onOpenQrScanner = { engineState.setQrScannerDialogVisible(true) },
                            onNewTab = { incognito -> engineState.createNewTab(isIncognito = incognito) },
                            onToggleNightMode = viewModel::toggleDarkMode,
                            onToggleDesktopSite = viewModel::toggleDesktopSite,
                            onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                            onAskVeltoAi = viewModel::askVeltoAi,
                            onSummarizePage = { viewModel.summarizePage(activeTab.title, activeTab.url) },
                            onShowToast = viewModel::showToast
                        ) {
                            VeltoPageViewport(
                                engineState = engineState,
                                uiState = uiState,
                                isDesktopMode = false,
                                viewModel = viewModel
                            )
                        }
                    }
                }

                // Toast Notification Banner
                VeltoToastBanner(
                    message = uiState.toastMessage,
                    onDismiss = viewModel::dismissToast,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 86.dp)
                )
            }
        }

        // Modals & AI Sheet
        if (engineState.showAddBookmarkDialog) {
            AddBookmarkDialog(
                initialTitle = activeTab.title,
                initialUrl = activeTab.url,
                onDismiss = { engineState.setAddBookmarkDialogVisible(false) },
                onConfirm = { title, url, folder ->
                    viewModel.addBookmark(title, url, folder)
                    engineState.setAddBookmarkDialogVisible(false)
                }
            )
        }

        if (engineState.showClearHistoryDialog) {
            ClearBrowsingDataDialog(
                onDismiss = { engineState.setClearHistoryDialogVisible(false) },
                onConfirm = { clearHistory, clearCookies, clearCache, clearDownloads ->
                    viewModel.clearBrowsingData(clearHistory, clearCookies, clearCache, clearDownloads)
                    engineState.setClearHistoryDialogVisible(false)
                }
            )
        }

        if (engineState.showQrScannerDialog) {
            QrScannerDialog(
                onDismiss = { engineState.setQrScannerDialogVisible(false) },
                onOpenUrl = { url ->
                    engineState.setQrScannerDialogVisible(false)
                    navigateUrl(url, null)
                }
            )
        }

        if (uiState.showAiSheet) {
            VeltoAiSheet(
                promptLabel = uiState.aiPromptLabel,
                aiUiState = uiState.aiUiState,
                currentUrl = activeTab.url,
                onDismiss = viewModel::dismissAiSheet,
                onAskPrompt = viewModel::askVeltoAi,
                onSummarizePage = { viewModel.summarizePage(activeTab.title, activeTab.url) }
            )
        }
    }
}

@Composable
private fun VeltoPageViewport(
    engineState: BrowserEngineState,
    uiState: BrowserUiState,
    isDesktopMode: Boolean,
    viewModel: BrowserViewModel
) {
    val activeTab = engineState.activeTab
    val httpsOnly = uiState.settings.httpsOnlyEnabled

    when (val page = engineState.currentPage) {
        is VeltoPage.Start -> {
            StartPageScreen(
                uiState = uiState,
                isDesktopMode = isDesktopMode,
                onSearchSubmit = { input ->
                    engineState.navigateToInput(
                        rawInput = input,
                        searchEngine = uiState.settings.searchEngine,
                        httpsOnlyEnabled = httpsOnly,
                        onRecordHistory = viewModel::recordHistory
                    )
                },
                onOpenUrl = { url, title ->
                    engineState.navigateToUrl(
                        url = url,
                        customTitle = title,
                        httpsOnlyEnabled = httpsOnly,
                        onRecordHistory = viewModel::recordHistory
                    )
                },
                onAskVeltoAi = viewModel::askVeltoAi,
                onCycleWallpaper = viewModel::cycleWallpaper,
                onAddSpeedDial = viewModel::addSpeedDialShortcut,
                onRemoveSpeedDial = viewModel::removeSpeedDialShortcut,
                onShowToast = viewModel::showToast
            )
        }
        is VeltoPage.Tabs -> {
            TabSwitcherScreen(
                tabs = engineState.tabs,
                activeTabId = engineState.activeTabId,
                onSelectTab = { tabId ->
                    engineState.selectTab(tabId)
                    if (engineState.tabs.firstOrNull { it.id == tabId }?.url == "velto://tabs") {
                        engineState.navigateToUrl(
                            url = "velto://start",
                            httpsOnlyEnabled = httpsOnly
                        )
                    }
                },
                onCloseTab = engineState::closeTab,
                onNewStandardTab = { engineState.createNewTab(url = "velto://start", isIncognito = false) },
                onNewIncognitoTab = { engineState.createNewTab(url = "velto://incognito", isIncognito = true) }
            )
        }
        is VeltoPage.Incognito -> {
            IncognitoScreen(
                trackersBlocked = activeTab.trackersBlocked,
                onPrivateSearch = { input ->
                    engineState.navigateToInput(
                        rawInput = input,
                        searchEngine = uiState.settings.searchEngine,
                        httpsOnlyEnabled = httpsOnly,
                        onRecordHistory = viewModel::recordHistory
                    )
                }
            )
        }
        is VeltoPage.Bookmarks -> {
            BookmarksScreen(
                uiState = uiState,
                isDesktopMode = isDesktopMode,
                selectedFolder = engineState.selectedBookmarkFolder,
                isGridView = engineState.isBookmarkGridView,
                onSelectFolder = engineState::selectBookmarkFolder,
                onToggleGridView = engineState::toggleBookmarkGridView,
                onOpenAddDialog = { engineState.setAddBookmarkDialogVisible(true) },
                onOpenBookmark = { url, title ->
                    engineState.navigateToUrl(
                        url = url,
                        customTitle = title,
                        httpsOnlyEnabled = httpsOnly,
                        onRecordHistory = viewModel::recordHistory
                    )
                },
                onDeleteBookmark = viewModel::deleteBookmark
            )
        }
        is VeltoPage.History -> {
            HistoryScreen(
                uiState = uiState,
                onOpenUrl = { url, title ->
                    engineState.navigateToUrl(
                        url = url,
                        customTitle = title,
                        httpsOnlyEnabled = httpsOnly,
                        onRecordHistory = viewModel::recordHistory
                    )
                },
                onRemoveItem = viewModel::removeHistoryItem,
                onOpenClearDialog = { engineState.setClearHistoryDialogVisible(true) }
            )
        }
        is VeltoPage.Downloads -> {
            DownloadsScreen(
                uiState = uiState,
                selectedFilter = engineState.downloadFilter,
                onSelectFilter = engineState::updateDownloadFilter,
                onDeleteDownload = viewModel::deleteDownload,
                onOpenSystemDownloads = viewModel::openDeviceDownloadsToInstallApk
            )
        }
        is VeltoPage.Extensions -> {
            ExtensionsScreen(
                uiState = uiState,
                onToggleExtension = { extId ->
                    viewModel.toggleExtensionEnabled(extId, activeTab.title, activeTab.url)
                },
                onLaunchAiSummarizer = { viewModel.summarizePage(activeTab.title, activeTab.url) }
            )
        }
        is VeltoPage.Settings -> {
            SettingsScreen(
                uiState = uiState,
                isDesktopMode = isDesktopMode,
                selectedSection = engineState.selectedSettingsSection,
                onSelectSection = engineState::selectSettingsSection,
                onToggleDarkMode = viewModel::toggleDarkMode,
                onToggleBookmarksBar = viewModel::toggleBookmarksBar,
                onAdjustZoom = viewModel::adjustZoom,
                onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                onToggleAdBlocker = viewModel::toggleAdBlocker,
                onToggleTrackerShield = viewModel::toggleTrackerShield,
                onToggleHttpsOnly = viewModel::toggleHttpsOnly,
                onSelectSearchEngine = viewModel::setSearchEngine,
                onInspectLocalApk = viewModel::inspectLocalApk,
                onOpenDeviceDownloads = viewModel::openDeviceDownloadsToInstallApk
            )
        }
        is VeltoPage.Web -> {
            val savedBundle = remember(activeTab.id) { engineState.consumeWebBundle(activeTab.id) }
            WebPageScreen(
                tabId = activeTab.id,
                url = page.webUrl,
                isIncognito = activeTab.isIncognito,
                isDesktopSite = uiState.settings.isDesktopSite || isDesktopMode,
                zoomPercent = uiState.settings.zoomPercent,
                savedBundle = savedBundle,
                progressProvider = { engineState.progressForTab(activeTab.id) },
                adBlockEnabled = uiState.settings.adBlockerEnabled && uiState.settings.trackerShieldEnabled,
                darkReaderEnabled = uiState.darkReaderEnabled,
                onSaveWebBundle = { bundle -> engineState.saveWebBundle(activeTab.id, bundle) },
                onMetadataUpdate = { title, loading, currentUrl, progress ->
                    engineState.updateActiveWebMetadata(
                        tabId = activeTab.id,
                        title = title,
                        isLoading = loading,
                        currentUrl = currentUrl,
                        progress = progress
                    )
                },
                onTrackerBlocked = {
                    engineState.incrementTabTrackerBlocked(activeTab.id)
                    viewModel.incrementTotalTrackersBlocked()
                },
                onStartDownload = viewModel::enqueueRealDownload,
                onSummarizePage = { viewModel.summarizePage(activeTab.title, activeTab.url) }
            )
        }
    }
}
