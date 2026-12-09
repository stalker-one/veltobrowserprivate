package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.NotificationNavigationRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.browser.BrowserEngineState
import com.example.browser.WebExtensionFlags
import com.example.browser.WebViewPool
import com.example.browser.rememberBrowserEngineState
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.authStateFlow
import com.example.firebase.ensureFirebaseAndAppCheckInitialized
import com.example.model.PlatformMode
import com.example.model.UpdateDownloadUiState
import com.example.model.VeltoPage
import com.example.ui.components.AddBookmarkDialog
import com.example.ui.components.AndroidBrowserShell
import com.example.ui.components.ClearBrowsingDataDialog
import com.example.ui.components.DesktopBrowserShell
import com.example.ui.components.QrScannerDialog
import com.example.ui.components.VeltoAiSheet
import com.example.ui.components.VeltoSidebarDrawerContent
import com.example.ui.components.VeltoToastBanner
import com.example.ui.components.VeltoUpdateModalDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.IncognitoScreen
import com.example.ui.screens.NetworkSpeedTestScreen
import com.example.ui.screens.PasswordsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StartPageScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.screens.VpnScreen
import com.example.ui.screens.WebPageScreen
import com.example.ui.theme.VeltoBrowserTheme
import com.example.viewmodel.BrowserUiState
import com.example.viewmodel.BrowserViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun VeltoBrowserApp(
    appCheckDebugToken: String? = null,
    notificationNavigationRequest: NotificationNavigationRequest? = null,
    onConsumeNotificationNavigation: () -> Unit = {}
) {
    val context = LocalContext.current
    val engineState = rememberBrowserEngineState()
    val viewModel: BrowserViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                BrowserViewModel(application = this[APPLICATION_KEY] as Application)
            }
        }
    )

    // Render Frame 1 (StartPageScreen) immediately using cached session & settings;
    // warm WebView independently and resolve Firebase/Google auth without flashing Local Mode.
    LaunchedEffect(Unit) {
        withFrameNanos { }

        viewModel.loadLocalCachesAsync()

        // Warm Chromium UA independently so it never delays Firebase Auth or Firestore sync
        launch(Dispatchers.IO) {
            WebViewPool.warmUp(context)
        }

        launch {
            delay(1600L)
            viewModel.checkForAppUpdates(autoShowModal = true, silentIfUpToDate = true)
        }

        val authInstance = withContext(Dispatchers.IO) {
            val ready = ensureFirebaseAndAppCheckInitialized(context, appCheckDebugToken)
            if (ready) runCatching { Firebase.auth }.getOrNull() else null
        }

        if (authInstance != null) {
            val cachedSignedIn = viewModel.uiState.value.isSignedIn
            var silentSignInSettled = authInstance.currentUser != null

            if (!silentSignInSettled) {
                if (cachedSignedIn) {
                    // Hold optimistic signed-in UI until silent sign-in resolves (prevents 2-3s guest flash)
                    withTimeoutOrNull(3_000L) {
                        attemptAutoSignIn(context)
                    }
                    silentSignInSettled = true
                } else {
                    launch {
                        withTimeoutOrNull(3_500L) {
                            attemptAutoSignIn(context)
                        }
                        silentSignInSettled = true
                    }
                }
            }

            var wasGuestSession = !cachedSignedIn && authInstance.currentUser == null
            authInstance.authStateFlow().collect { signedUser ->
                if (signedUser == null) {
                    if (!silentSignInSettled && cachedSignedIn) {
                        return@collect
                    }
                    wasGuestSession = true
                    viewModel.attachCloudSession(
                        firestore = null,
                        userId = "local_device",
                        displayName = "Velto User",
                        email = "Local Mode (Sign in to sync)",
                        isSignedIn = false
                    )
                } else {
                    silentSignInSettled = true
                    val db = withContext(Dispatchers.IO) {
                        runCatching {
                            val dbId = context.getString(R.string.firestore_database_id)
                            if (dbId.isNotBlank()) FirebaseFirestore.getInstance(dbId)
                            else FirebaseFirestore.getInstance()
                        }.getOrNull()
                    }
                    viewModel.attachCloudSession(
                        firestore = db,
                        userId = signedUser.uid,
                        displayName = signedUser.displayName
                            ?: signedUser.email?.substringBefore("@")
                            ?: "Velto User",
                        email = signedUser.email ?: "",
                        isSignedIn = true
                    )
                    if (engineState.currentPage is VeltoPage.Auth) {
                        engineState.navigateToUrl(
                            url = "velto://start",
                            customTitle = "Start Page"
                        )
                    }
                    if (wasGuestSession) {
                        wasGuestSession = false
                        viewModel.showToast("Signed in with Google (${signedUser.email ?: "synced"}).")
                    }
                }
            }
        }
    }

    AuthenticatedVeltoBrowser(
        viewModel = viewModel,
        engineState = engineState,
        notificationNavigationRequest = notificationNavigationRequest,
        onConsumeNotificationNavigation = onConsumeNotificationNavigation
    )
}

@Composable
private fun AuthenticatedVeltoBrowser(
    viewModel: BrowserViewModel,
    engineState: BrowserEngineState,
    notificationNavigationRequest: NotificationNavigationRequest?,
    onConsumeNotificationNavigation: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestUiState by rememberUpdatedState(uiState)
    var initializedLayout by rememberSaveable { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.showToast("Downloads continue in background, but notifications are disabled.")
        }
    }

    LaunchedEffect(uiState.activeDownloadCount) {
        if (uiState.activeDownloadCount > 0 &&
            !askedNotificationPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotificationPermission = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(notificationNavigationRequest?.requestNonce) {
        val req = notificationNavigationRequest ?: return@LaunchedEffect
        val targetPage = req.navigatePage?.takeIf { it.isNotBlank() } ?: "velto://downloads"
        engineState.navigateToUrl(
            url = targetPage,
            customTitle = "Downloads",
            httpsOnlyEnabled = latestUiState.settings.httpsOnlyEnabled
        )
        req.openDownloadId?.takeIf { it.isNotBlank() }?.let { downloadId ->
            viewModel.openDownloadedFile(downloadId)
        }
        req.shareDownloadId?.takeIf { it.isNotBlank() }?.let { downloadId ->
            viewModel.shareDownloadedFileExternallyById(downloadId)
        }
        onConsumeNotificationNavigation()
    }

    val activeTab = engineState.activeTab
    val tabCount = engineState.tabCount
    val isIncognitoTheme = engineState.isCurrentTabIncognito
    val canGoBack = engineState.canGoBack
    val canGoForward = engineState.canGoForward

    val isCurrentPageBookmarked by remember(uiState.bookmarks, activeTab.url) {
        derivedStateOf { uiState.isBookmarked(activeTab.url) }
    }

    val navigateUrl = remember(engineState, viewModel) {
        { url: String, title: String? ->
            engineState.navigateToUrl(
                url = url,
                customTitle = title,
                httpsOnlyEnabled = latestUiState.settings.httpsOnlyEnabled,
                stripTrackingParams = latestUiState.utmStripperEnabled,
                onRecordHistory = viewModel::recordHistory
            )
        }
    }
    val navigateInput = remember(engineState, viewModel) {
        { rawInput: String ->
            engineState.navigateToInput(
                rawInput = rawInput,
                searchEngine = latestUiState.settings.searchEngine,
                httpsOnlyEnabled = latestUiState.settings.httpsOnlyEnabled,
                stripTrackingParams = latestUiState.utmStripperEnabled,
                onRecordHistory = viewModel::recordHistory
            )
        }
    }
    val reloadActiveTab = remember(engineState, viewModel) {
        {
            engineState.reloadCurrentTab(
                onInternalPageRefresh = viewModel::refreshInternalPage
            )
        }
    }
    val onOpenSidebar = remember(scope, drawerState) {
        { scope.launch { drawerState.open() }; Unit }
    }
    val onCloseSidebar = remember(scope, drawerState) {
        { scope.launch { drawerState.close() }; Unit }
    }
    val onNavigatePage = remember(navigateUrl) {
        { url: String -> navigateUrl(url, null) }
    }
    val onGoBack = remember(engineState) {
        { engineState.goBack(); Unit }
    }
    val onGoForward = remember(engineState) {
        { engineState.goForward(); Unit }
    }
    val onGoHome = remember(engineState) {
        { engineState.goHome(latestUiState.settings.httpsOnlyEnabled) }
    }
    val onNewTab = remember(engineState) {
        { incognito: Boolean -> engineState.createNewTab(isIncognito = incognito) }
    }
    val onToggleActiveBookmark = remember(engineState, viewModel) {
        {
            val cur = engineState.activeTab
            viewModel.toggleBookmark(cur.title, cur.url)
        }
    }
    val onSummarizeActivePage = remember(engineState, viewModel) {
        {
            val cur = engineState.activeTab
            viewModel.summarizePage(cur.title, cur.url)
        }
    }
    val onSignOutAction = remember(viewModel, context) {
        { viewModel.signOut(context) }
    }
    val onReopenClosedTab = remember(engineState, viewModel) {
        {
            if (!engineState.reopenLastClosedTab()) {
                viewModel.showToast("No recently closed tabs")
            }
        }
    }
    val onOpenFindInPage = remember(engineState, viewModel) {
        {
            if (engineState.currentPage is VeltoPage.Web) {
                engineState.setFindInPageVisible(true)
            } else {
                viewModel.showToast("Open any webpage to Find in Page")
            }
        }
    }
    val onPrintOrPdf = remember(engineState, viewModel, context) {
        {
            val cur = engineState.activeTab
            if (engineState.currentPage is VeltoPage.Web) {
                if (!WebViewPool.printOrSavePdf(cur.id, context, cur.title)) {
                    viewModel.showToast("Print service unavailable on this device")
                }
            } else {
                viewModel.showToast("Open any webpage to Print or Save as PDF")
            }
        }
    }

    val backHandlerEnabled by remember(drawerState, engineState, uiState.showAiSheet, uiState.showUpdateModal) {
        derivedStateOf {
            drawerState.isOpen ||
                engineState.showFindInPage ||
                engineState.showSearchOverlay ||
                uiState.showAiSheet ||
                uiState.showUpdateModal ||
                engineState.showBottomMenuSheet ||
                engineState.canGoBack
        }
    }

    BackHandler(enabled = backHandlerEnabled) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            engineState.showFindInPage -> engineState.setFindInPageVisible(false)
            engineState.showSearchOverlay -> engineState.setSearchOverlayVisible(false)
            uiState.showAiSheet -> viewModel.dismissAiSheet()
            uiState.showUpdateModal -> {
                if (uiState.updateDownloadUiState !is UpdateDownloadUiState.Downloading) {
                    viewModel.dismissUpdateModal()
                }
            }
            engineState.showBottomMenuSheet -> engineState.setBottomMenuVisible(false)
            else -> engineState.goBack()
        }
    }

    VeltoBrowserTheme(
        darkTheme = uiState.settings.isDarkMode,
        isIncognito = isIncognitoTheme,
        themeStyle = uiState.settings.themeStyle,
        fontStyle = uiState.settings.fontStyle,
        cornerStyle = uiState.settings.cornerStyle
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = false,
            drawerContent = {
                VeltoSidebarDrawerContent(
                    activeUrl = activeTab.url,
                    isIncognito = activeTab.isIncognito,
                    tabCount = tabCount,
                    uiState = uiState,
                    onCloseDrawer = onCloseSidebar,
                    onNavigatePage = onNavigatePage,
                    onToggleDesktopSite = viewModel::toggleDesktopSite,
                    onToggleDarkMode = viewModel::toggleDarkMode,
                    onToggleBottomAddressBar = viewModel::toggleBottomAddressBar
                )
            }
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground
            ) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize()
                ) {
                val isWideScreen = maxWidth >= 760.dp
                LaunchedEffect(isWideScreen) {
                    if (!initializedLayout) {
                        initializedLayout = true
                        engineState.updatePlatformMode(
                            if (isWideScreen) PlatformMode.DESKTOP_UI else PlatformMode.ANDROID_FULLSCREEN
                        )
                    } else if (!isWideScreen && engineState.platformMode == PlatformMode.DESKTOP_UI) {
                        engineState.updatePlatformMode(PlatformMode.ANDROID_FULLSCREEN)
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
                            canReopenClosedTab = engineState.canReopenClosedTab,
                            onOpenSidebar = onOpenSidebar,
                            onSelectTab = engineState::selectTab,
                            onCloseTab = engineState::closeTab,
                            onNewTab = onNewTab,
                            onReopenClosedTab = onReopenClosedTab,
                            onNavigateUrl = onNavigatePage,
                            onNavigateInput = navigateInput,
                            onBack = onGoBack,
                            onForward = onGoForward,
                            onReload = reloadActiveTab,
                            onHome = onGoHome,
                            onToggleBookmark = onToggleActiveBookmark,
                            onToggleTheme = viewModel::toggleDarkMode,
                            onToggleDesktopSite = viewModel::toggleDesktopSite,
                            onToggleDesktopMenu = engineState::setDesktopMenuVisible,
                            onAdjustZoom = viewModel::adjustZoom,
                            onResetZoom = viewModel::resetZoom,
                            onToggleBookmarksBar = viewModel::toggleBookmarksBar,
                            onFindInPage = onOpenFindInPage,
                            onPrintOrPdf = onPrintOrPdf,
                            onSummarizeAi = onSummarizeActivePage,
                            onAutofillCredential = { item ->
                                viewModel.autofillTabCredentials(activeTab.id, item)
                            }
                        ) {
                            VeltoPageViewport(
                                engineState = engineState,
                                uiState = uiState,
                                isDesktopMode = true,
                                viewModel = viewModel,
                                navigateUrl = navigateUrl,
                                navigateInput = navigateInput,
                                onSignOut = onSignOutAction
                            )
                        }
                    }
                    PlatformMode.ANDROID_FULLSCREEN -> {
                        AndroidBrowserShell(
                            activeTab = activeTab,
                            tabCount = tabCount,
                            isBookmarked = isCurrentPageBookmarked,
                            showSearchOverlay = engineState.showSearchOverlay,
                            showBottomMenuSheet = engineState.showBottomMenuSheet,
                            uiState = uiState,
                            canGoBack = canGoBack,
                            canGoForward = canGoForward,
                            canReopenClosedTab = engineState.canReopenClosedTab,
                            onOpenSidebar = onOpenSidebar,
                            onNavigateUrl = onNavigatePage,
                            onNavigateInput = navigateInput,
                            onBack = onGoBack,
                            onForward = onGoForward,
                            onHome = onGoHome,
                            onReload = reloadActiveTab,
                            onToggleBookmark = onToggleActiveBookmark,
                            onOpenSearchOverlay = engineState::setSearchOverlayVisible,
                            onOpenBottomMenu = engineState::setBottomMenuVisible,
                            onOpenQrScanner = remember(engineState) {
                                { engineState.setQrScannerDialogVisible(true) }
                            },
                            onNewTab = onNewTab,
                            onReopenClosedTab = onReopenClosedTab,
                            onFindInPage = onOpenFindInPage,
                            onPrintOrPdf = onPrintOrPdf,
                            onToggleNightMode = viewModel::toggleDarkMode,
                            onToggleDesktopSite = viewModel::toggleDesktopSite,
                            onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                            onAskVeltoAi = viewModel::askVeltoAi,
                            onSummarizePage = onSummarizeActivePage,
                            onShowToast = viewModel::showToast
                        ) {
                            VeltoPageViewport(
                                engineState = engineState,
                                uiState = uiState,
                                isDesktopMode = false,
                                viewModel = viewModel,
                                navigateUrl = navigateUrl,
                                navigateInput = navigateInput,
                                onSignOut = onSignOutAction
                            )
                        }
                    }
                }

                VeltoToastBanner(
                    message = uiState.toastMessage,
                    onDismiss = viewModel::dismissToast,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 86.dp)
                )
                }
            }
        }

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
                onSummarizePage = onSummarizeActivePage
            )
        }

        if (uiState.showUpdateModal) {
            VeltoUpdateModalDialog(
                appUpdateState = uiState.appUpdateState,
                downloadState = uiState.updateDownloadUiState,
                onDismiss = viewModel::dismissUpdateModal,
                onCheckAgain = { viewModel.checkForAppUpdates(autoShowModal = true, silentIfUpToDate = false) },
                onDownloadUpdate = viewModel::startModalApkDownload,
                onCancelDownload = viewModel::cancelUpdateModalDownload,
                onInstallUpdate = viewModel::installModalApk,
                onResolveSignatureConflict = viewModel::saveConflictApkAndUninstall
            )
        }
    }
}

@Composable
private fun VeltoPageViewport(
    engineState: BrowserEngineState,
    uiState: BrowserUiState,
    isDesktopMode: Boolean,
    viewModel: BrowserViewModel,
    navigateUrl: (String, String?) -> Unit,
    navigateInput: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val activeTab = engineState.activeTab
    val currentPage = engineState.currentPage

    if (currentPage is VeltoPage.Web) {
        val savedBundle = remember(activeTab.id) { engineState.consumeWebBundle(activeTab.id) }
        val matchingPasswords by remember(uiState.savedPasswords, currentPage.webUrl) {
            derivedStateOf { uiState.matchingPasswordsFor(currentPage.webUrl) }
        }
        val extensionFlags = remember(
            uiState.settings.adBlockerEnabled,
            uiState.settings.trackerShieldEnabled,
            uiState.youtubeAdBlockEnabled,
            uiState.sponsorBlockEnabled,
            uiState.darkReaderEnabled,
            uiState.cookieHiderEnabled,
            uiState.amoledWebEnabled,
            uiState.readerFocusEnabled,
            uiState.videoBoostEnabled,
            uiState.customExtensions
        ) {
            WebExtensionFlags(
                adBlockEnabled = uiState.settings.adBlockerEnabled && uiState.settings.trackerShieldEnabled,
                youtubeAdBlockEnabled = uiState.youtubeAdBlockEnabled,
                sponsorBlockEnabled = uiState.sponsorBlockEnabled,
                darkReaderEnabled = uiState.darkReaderEnabled,
                cookieHiderEnabled = uiState.cookieHiderEnabled,
                amoledWebEnabled = uiState.amoledWebEnabled,
                readerFocusEnabled = uiState.readerFocusEnabled,
                videoBoostEnabled = uiState.videoBoostEnabled,
                customExtensions = uiState.customExtensions
            )
        }
        WebPageScreen(
            tabId = activeTab.id,
            url = currentPage.webUrl,
            isIncognito = activeTab.isIncognito,
            isDesktopSite = uiState.settings.isDesktopSite || isDesktopMode,
            zoomPercent = uiState.settings.zoomPercent,
            savedBundle = savedBundle,
            progressProvider = remember(engineState, activeTab.id) {
                { engineState.progressForTab(activeTab.id) }
            },
            extensionFlags = extensionFlags,
            showFindInPage = engineState.showFindInPage,
            findQuery = engineState.findQuery,
            findActiveOrdinal = engineState.findActiveOrdinal,
            findTotalMatches = engineState.findTotalMatches,
            onFindQueryChange = engineState::updateFindQuery,
            onFindStep = engineState::stepFindMatch,
            onCloseFindInPage = { engineState.setFindInPageVisible(false) },
            matchingPasswords = matchingPasswords,
            isVaultLocked = uiState.isVaultPinEnabled && !uiState.isVaultUnlocked,
            isLoginFieldFocused = uiState.isLoginFieldFocused,
            pendingPasswordSavePrompt = uiState.pendingPasswordSavePrompt,
            onSaveWebBundle = remember(engineState, activeTab.id) {
                { bundle -> engineState.saveWebBundle(activeTab.id, bundle) }
            },
            onMetadataUpdate = remember(engineState, activeTab.id) {
                { title, loading, currentUrl, progress ->
                    engineState.updateActiveWebMetadata(
                        tabId = activeTab.id,
                        title = title,
                        isLoading = loading,
                        currentUrl = currentUrl,
                        progress = progress
                    )
                }
            },
            onTrackerBlocked = remember(engineState, viewModel, activeTab.id) {
                {
                    engineState.incrementTabTrackerBlocked(activeTab.id)
                    viewModel.incrementTotalTrackersBlocked()
                }
            },
            onStartDownload = viewModel::enqueueRealDownload,
            onCredentialsCaptured = viewModel::onLoginCredentialsCaptured,
            onLoginFieldFocused = viewModel::onLoginFieldFocused,
            onUnlockVaultPin = viewModel::unlockVault,
            onAutofillCredentials = remember(viewModel, activeTab.id) {
                { item -> viewModel.autofillTabCredentials(activeTab.id, item) }
            },
            onConfirmSavePassword = viewModel::confirmSavePendingPassword,
            onDismissSavePassword = viewModel::dismissPendingPasswordPrompt,
            onSummarizePage = remember(viewModel, activeTab.title, activeTab.url) {
                { viewModel.summarizePage(activeTab.title, activeTab.url) }
            }
        )
        return
    }

    key(engineState.refreshNonce) {
        when (currentPage) {
            is VeltoPage.Start -> {
                StartPageScreen(
                    uiState = uiState,
                    isDesktopMode = isDesktopMode,
                    onSearchSubmit = navigateInput,
                    onOpenUrl = navigateUrl,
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
                    onSelectTab = remember(engineState, uiState.settings.httpsOnlyEnabled) {
                        { tabId: String ->
                            engineState.selectTab(tabId)
                            if (engineState.tabs.firstOrNull { it.id == tabId }?.url == "velto://tabs") {
                                engineState.navigateToUrl(
                                    url = "velto://start",
                                    httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled
                                )
                            }
                        }
                    },
                    onCloseTab = engineState::closeTab,
                    onNewStandardTab = remember(engineState) {
                        { engineState.createNewTab(url = "velto://start", isIncognito = false) }
                    },
                    onNewIncognitoTab = remember(engineState) {
                        { engineState.createNewTab(url = "velto://incognito", isIncognito = true) }
                    }
                )
            }
            is VeltoPage.Incognito -> {
                IncognitoScreen(
                    trackersBlocked = activeTab.trackersBlocked,
                    onPrivateSearch = navigateInput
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
                    onOpenBookmark = navigateUrl,
                    onDeleteBookmark = viewModel::deleteBookmark
                )
            }
            is VeltoPage.History -> {
                HistoryScreen(
                    uiState = uiState,
                    onOpenUrl = navigateUrl,
                    onRemoveItem = viewModel::removeHistoryItem,
                    onOpenClearDialog = { engineState.setClearHistoryDialogVisible(true) }
                )
            }
            is VeltoPage.Downloads -> {
                DownloadsScreen(
                    uiState = uiState,
                    selectedFilter = engineState.downloadFilter,
                    onSelectFilter = engineState::updateDownloadFilter,
                    onTogglePauseResume = viewModel::togglePauseResumeDownload,
                    onInstallApk = viewModel::installDownloadedApk,
                    onShareExternally = viewModel::shareDownloadedFileExternally,
                    onDeleteDownload = viewModel::deleteDownload,
                    onStartUrlDownload = viewModel::startDirectUrlDownload,
                    onOpenHtmlInTab = { url, title -> navigateUrl(url, title) },
                    onShowToast = viewModel::showToast,
                    mimeTypeForFileName = viewModel::mimeTypeForFileName,
                    onConsumePendingViewDownload = viewModel::consumePendingViewDownload
                )
            }
            is VeltoPage.Extensions -> {
                ExtensionsScreen(
                    uiState = uiState,
                    onToggleExtension = { extId ->
                        viewModel.toggleExtensionEnabled(extId, activeTab.title, activeTab.url)
                    },
                    onInstallOnlineExtension = viewModel::installOnlineExtension,
                    onUninstallExtension = viewModel::uninstallExtension,
                    onSuggestOnlineExtensions = viewModel::suggestOnlineExtensionsWithAi,
                    onAddChromeExtensionByUrl = viewModel::addChromeExtensionByUrl,
                    onImportChromeExtensionFile = viewModel::importChromeExtensionPackage,
                    onSaveCustomExtension = viewModel::saveCustomExtension,
                    onOpenChromeWebStore = {
                        navigateUrl("https://chromewebstore.google.com", "Chrome Web Store")
                    },
                    onLaunchAiSummarizer = { viewModel.summarizePage(activeTab.title, activeTab.url) }
                )
            }
            is VeltoPage.Passwords -> {
                PasswordsScreen(
                    uiState = uiState,
                    onAddOrUpdatePassword = viewModel::addOrUpdatePassword,
                    onDeletePassword = viewModel::deletePassword,
                    onImportPasswordsCsv = viewModel::importPasswordsCsv,
                    onOpenWebsite = navigateUrl,
                    onShowToast = viewModel::showToast,
                    onSetVaultPin = viewModel::setVaultPin,
                    onUnlockVault = viewModel::unlockVault,
                    onLockVault = viewModel::lockVault,
                    onRemoveVaultPin = viewModel::removeVaultPin
                )
            }
            is VeltoPage.Vpn -> {
                VpnScreen(
                    onShowToast = viewModel::showToast
                )
            }
            is VeltoPage.SpeedTest -> {
                NetworkSpeedTestScreen(
                    onShowToast = viewModel::showToast
                )
            }
            is VeltoPage.Settings -> {
                SettingsScreen(
                    uiState = uiState,
                    isDesktopMode = isDesktopMode,
                    selectedSection = engineState.selectedSettingsSection,
                    onSelectSection = engineState::selectSettingsSection,
                    onToggleDarkMode = viewModel::toggleDarkMode,
                    onSelectThemeStyle = viewModel::setThemeStyle,
                    onSelectFontStyle = viewModel::setFontStyle,
                    onSelectCornerStyle = viewModel::setCornerStyle,
                    onToggleBookmarksBar = viewModel::toggleBookmarksBar,
                    onAdjustZoom = viewModel::adjustZoom,
                    onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                    onToggleAdBlocker = viewModel::toggleAdBlocker,
                    onToggleTrackerShield = viewModel::toggleTrackerShield,
                    onToggleHttpsOnly = viewModel::toggleHttpsOnly,
                    onSelectSearchEngine = viewModel::setSearchEngine,
                    onCheckForUpdates = { viewModel.checkForAppUpdates(autoShowModal = true, silentIfUpToDate = false) },
                    onOpenUpdateModal = viewModel::openUpdateModal,
                    onDownloadUpdateApk = viewModel::downloadUpdateApk,
                    onInspectLocalApk = viewModel::inspectLocalApk,
                    onOpenDeviceDownloads = viewModel::openDeviceDownloadsToInstallApk,
                    onOpenAuth = { navigateUrl("velto://auth", "Account Sign In") },
                    onSignOut = onSignOut
                )
            }
            is VeltoPage.Auth -> {
                AuthScreen(
                    isSignedIn = uiState.isSignedIn,
                    onSignedIn = { msg ->
                        navigateUrl("velto://start", "Start Page")
                        msg?.let(viewModel::showToast)
                    },
                    onContinueWithoutAccount = {
                        navigateUrl("velto://start", "Start Page")
                    }
                )
            }
            is VeltoPage.Web -> Unit
        }
    }
}
