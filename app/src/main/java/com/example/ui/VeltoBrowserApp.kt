package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
    var initializedLayout by rememberSaveable { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val activeTab = uiState.activeTab
    val isIncognitoTheme = activeTab.isIncognito || uiState.currentPage is VeltoPage.Incognito

    BackHandler(
        enabled = drawerState.isOpen ||
            uiState.showSearchOverlay ||
            uiState.showAiSheet ||
            uiState.showBottomMenuSheet ||
            activeTab.backStack.isNotEmpty()
    ) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            uiState.showSearchOverlay -> viewModel.setSearchOverlayVisible(false)
            uiState.showAiSheet -> viewModel.dismissAiSheet()
            uiState.showBottomMenuSheet -> viewModel.setBottomMenuVisible(false)
            else -> viewModel.goBack()
        }
    }

    VeltoBrowserTheme(
        darkTheme = uiState.settings.isDarkMode,
        isIncognito = isIncognitoTheme
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !uiState.showSearchOverlay,
            drawerContent = {
                VeltoSidebarDrawerContent(
                    uiState = uiState,
                    onCloseDrawer = { scope.launch { drawerState.close() } },
                    onNavigatePage = { url -> viewModel.navigateToUrl(url) },
                    onSelectPlatform = viewModel::setPlatformMode,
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
                        viewModel.initializeDefaultPlatform(isWideScreen)
                    }
                }

                when (uiState.platformMode) {
                    PlatformMode.DESKTOP_UI -> {
                        DesktopBrowserShell(
                            uiState = uiState,
                            onOpenSidebar = { scope.launch { drawerState.open() } },
                            onSelectTab = viewModel::selectTab,
                            onCloseTab = viewModel::closeTab,
                            onNewTab = { incognito -> viewModel.createNewTab(isIncognito = incognito) },
                            onNavigateUrl = { url -> viewModel.navigateToUrl(url) },
                            onNavigateInput = viewModel::navigateToInput,
                            onBack = { viewModel.goBack() },
                            onForward = { viewModel.goForward() },
                            onReload = viewModel::reloadCurrentTab,
                            onHome = viewModel::goHome,
                            onToggleBookmark = viewModel::toggleCurrentBookmark,
                            onToggleTheme = viewModel::toggleDarkMode,
                            onToggleDesktopMenu = viewModel::setDesktopMenuVisible,
                            onAdjustZoom = viewModel::adjustZoom,
                            onResetZoom = viewModel::resetZoom,
                            onToggleBookmarksBar = viewModel::toggleBookmarksBar,
                            onSummarizeAi = { viewModel.summarizeCurrentPage() }
                        ) {
                            VeltoPageViewport(
                                uiState = uiState,
                                isDesktopMode = true,
                                viewModel = viewModel
                            )
                        }
                    }
                    PlatformMode.ANDROID_APP, PlatformMode.ANDROID_FULLSCREEN -> {
                        AndroidBrowserShell(
                            uiState = uiState,
                            isFramed = uiState.platformMode == PlatformMode.ANDROID_APP,
                            onOpenSidebar = { scope.launch { drawerState.open() } },
                            onNavigateUrl = { url -> viewModel.navigateToUrl(url) },
                            onNavigateInput = viewModel::navigateToInput,
                            onBack = { viewModel.goBack() },
                            onForward = { viewModel.goForward() },
                            onHome = viewModel::goHome,
                            onReload = viewModel::reloadCurrentTab,
                            onToggleBookmark = viewModel::toggleCurrentBookmark,
                            onOpenSearchOverlay = viewModel::setSearchOverlayVisible,
                            onOpenBottomMenu = viewModel::setBottomMenuVisible,
                            onOpenQrScanner = { viewModel.setQrScannerDialogVisible(true) },
                            onNewTab = { incognito -> viewModel.createNewTab(isIncognito = incognito) },
                            onToggleNightMode = viewModel::toggleDarkMode,
                            onToggleDesktopSite = viewModel::toggleDesktopSite,
                            onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                            onAskVeltoAi = viewModel::askVeltoAi,
                            onSummarizePage = { viewModel.summarizeCurrentPage() },
                            onShowToast = viewModel::showToast
                        ) {
                            VeltoPageViewport(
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
        if (uiState.showAddBookmarkDialog) {
            AddBookmarkDialog(
                initialTitle = activeTab.title,
                initialUrl = activeTab.url,
                onDismiss = { viewModel.setAddBookmarkDialogVisible(false) },
                onConfirm = viewModel::addBookmark
            )
        }

        if (uiState.showClearHistoryDialog) {
            ClearBrowsingDataDialog(
                onDismiss = { viewModel.setClearHistoryDialogVisible(false) },
                onConfirm = viewModel::clearBrowsingData
            )
        }

        if (uiState.showQrScannerDialog) {
            QrScannerDialog(
                onDismiss = { viewModel.setQrScannerDialogVisible(false) },
                onOpenUrl = { url ->
                    viewModel.setQrScannerDialogVisible(false)
                    viewModel.navigateToUrl(url)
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
                onSummarizePage = { viewModel.summarizeCurrentPage() }
            )
        }
    }
}

@Composable
private fun VeltoPageViewport(
    uiState: BrowserUiState,
    isDesktopMode: Boolean,
    viewModel: BrowserViewModel
) {
    when (val page = uiState.currentPage) {
        is VeltoPage.Start -> {
            StartPageScreen(
                uiState = uiState,
                isDesktopMode = isDesktopMode,
                onSearchSubmit = viewModel::navigateToInput,
                onOpenUrl = { url, title -> viewModel.navigateToUrl(url, title) },
                onAskVeltoAi = viewModel::askVeltoAi,
                onSummarizeArticle = { article ->
                    viewModel.summarizeCurrentPage(
                        "Article Title: ${article.title}\nSource: ${article.source}\nSummary: ${article.summary}"
                    )
                },
                onCycleWallpaper = viewModel::cycleWallpaper
            )
        }
        is VeltoPage.Tabs -> {
            TabSwitcherScreen(
                uiState = uiState,
                onSelectTab = { tabId ->
                    viewModel.selectTab(tabId)
                    if (uiState.tabs.firstOrNull { it.id == tabId }?.url == "velto://tabs") {
                        viewModel.navigateToUrl("velto://start")
                    }
                },
                onCloseTab = viewModel::closeTab,
                onNewStandardTab = { viewModel.createNewTab(url = "velto://start", isIncognito = false) },
                onNewIncognitoTab = { viewModel.createNewTab(url = "velto://incognito", isIncognito = true) }
            )
        }
        is VeltoPage.Incognito -> {
            IncognitoScreen(
                uiState = uiState,
                onPrivateSearch = viewModel::navigateToInput
            )
        }
        is VeltoPage.Bookmarks -> {
            BookmarksScreen(
                uiState = uiState,
                isDesktopMode = isDesktopMode,
                onSelectFolder = viewModel::selectBookmarkFolder,
                onToggleGridView = viewModel::toggleBookmarkGridView,
                onOpenAddDialog = { viewModel.setAddBookmarkDialogVisible(true) },
                onOpenBookmark = { url, title -> viewModel.navigateToUrl(url, title) },
                onDeleteBookmark = viewModel::deleteBookmark
            )
        }
        is VeltoPage.History -> {
            HistoryScreen(
                uiState = uiState,
                onOpenUrl = { url, title -> viewModel.navigateToUrl(url, title) },
                onRemoveItem = viewModel::removeHistoryItem,
                onOpenClearDialog = { viewModel.setClearHistoryDialogVisible(true) }
            )
        }
        is VeltoPage.Downloads -> {
            DownloadsScreen(
                uiState = uiState,
                onSelectFilter = viewModel::setDownloadFilter,
                onTogglePause = viewModel::toggleDownloadPause,
                onDeleteDownload = viewModel::deleteDownload,
                onStartTestDownload = viewModel::startTestTurboDownload
            )
        }
        is VeltoPage.Extensions -> {
            ExtensionsScreen(
                uiState = uiState,
                onToggleExtension = viewModel::toggleExtensionEnabled,
                onInstallExtension = viewModel::installExtension,
                onLaunchAiSummarizer = { viewModel.summarizeCurrentPage() }
            )
        }
        is VeltoPage.Settings -> {
            SettingsScreen(
                uiState = uiState,
                isDesktopMode = isDesktopMode,
                onSelectSection = viewModel::selectSettingsSection,
                onToggleDarkMode = viewModel::toggleDarkMode,
                onToggleBookmarksBar = viewModel::toggleBookmarksBar,
                onAdjustZoom = viewModel::adjustZoom,
                onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                onToggleAdBlocker = viewModel::toggleAdBlocker,
                onToggleTrackerShield = viewModel::toggleTrackerShield,
                onToggleHttpsOnly = viewModel::toggleHttpsOnly,
                onSelectSearchEngine = viewModel::setSearchEngine,
                onToggleTurboEngine = viewModel::toggleTurboEngine
            )
        }
        is VeltoPage.Web -> {
            WebPageScreen(
                tabId = uiState.activeTab.id,
                url = page.webUrl,
                isDesktopSite = uiState.settings.isDesktopSite || isDesktopMode,
                zoomPercent = uiState.settings.zoomPercent,
                onProgressMetadata = { title, loading, currentUrl ->
                    viewModel.updateActiveWebTitleAndLoading(
                        tabId = uiState.activeTab.id,
                        title = title,
                        isLoading = loading,
                        currentUrl = currentUrl
                    )
                },
                onSummarizePage = { viewModel.summarizeCurrentPage() }
            )
        }
    }
}
