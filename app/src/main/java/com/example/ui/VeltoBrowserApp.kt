package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.WindowCompat
import com.example.NotificationNavigationRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.example.model.AppearanceMode
import com.example.model.PlatformMode
import com.example.model.SettingsSection
import com.example.model.ShieldBlockCategory
import com.example.model.StartupBehavior
import com.example.model.UpdateDownloadUiState
import com.example.model.VeltoPage
import com.example.model.VpnConnectionStatus
import com.example.network.NetworkSpeedTestEngine
import com.example.vpn.VpnManager
import com.example.widgets.VeltoWidgetHelper
import android.app.Activity
import android.speech.RecognizerIntent
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.example.model.BrowserTab
import com.example.model.MouseGestureAction
import com.example.model.ShortcutAction
import com.example.model.SplitViewOrientation
import com.example.ui.components.AddBookmarkDialog
import com.example.ui.components.AndroidBrowserShell
import com.example.ui.components.ClearBrowsingDataDialog
import com.example.ui.components.CommandPaletteDialog
import com.example.ui.components.CommandPaletteItem
import com.example.ui.components.DesktopBrowserShell
import com.example.ui.components.DetectedMediaSheet
import com.example.ui.components.DownloadSettingsDialog
import com.example.ui.components.KeyboardShortcutManager
import com.example.ui.components.MouseGestureLayer
import com.example.ui.components.MouseGestureManager
import com.example.ui.components.PageQrCodeDialog
import com.example.ui.components.QrBarcodeScannerDialog
import com.example.ui.components.SplitViewWorkspace
import com.example.ui.components.ThemeStudioSheet
import com.example.ui.components.UserscriptsQuickSheet
import com.example.ui.components.VeltoAiSheet
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.components.VeltoShieldDashboardSheet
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
    HydratedVeltoBrowserHost(
        appCheckDebugToken = appCheckDebugToken,
        notificationNavigationRequest = notificationNavigationRequest,
        onConsumeNotificationNavigation = onConsumeNotificationNavigation
    )
}

@Composable
private fun HydratedVeltoBrowserHost(
    appCheckDebugToken: String?,
    notificationNavigationRequest: NotificationNavigationRequest?,
    onConsumeNotificationNavigation: () -> Unit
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

    // Lazily hydrate local storage caches, WebView engine, and Firebase Auth/Firestore off the UI frame
    LaunchedEffect(Unit) {
        viewModel.loadLocalCachesAsync()
        viewModel.loadInstalledWebApps(context)
        VpnManager.initBypassRules(context)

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
    val clipboard = LocalClipboardManager.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestUiState by rememberUpdatedState(uiState)
    var initializedLayout by rememberSaveable { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    var showThemeStudioSheet by rememberSaveable { mutableStateOf(false) }
    var showUserscriptsSheet by rememberSaveable { mutableStateOf(false) }
    var showMediaSheet by rememberSaveable { mutableStateOf(false) }
    var showPageQrDialog by rememberSaveable { mutableStateOf(false) }
    var showDownloadSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var clearDialogCookiesCacheOnly by rememberSaveable { mutableStateOf(false) }
    var appliedStartupBehavior by rememberSaveable { mutableStateOf(false) }

    var shortcutBindings by remember { mutableStateOf(KeyboardShortcutManager.loadBindings(context)) }
    var mouseGestureMappings by remember { mutableStateOf(MouseGestureManager.loadMappings(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(
        engineState.tabs,
        engineState.activeTabId,
        engineState.recentlyClosedTabs,
        engineState.workspaces,
        engineState.activeWorkspaceId,
        engineState.tabGroups,
        engineState.isSplitViewEnabled,
        engineState.splitSecondaryTabId,
        engineState.splitOrientation,
        engineState.splitFraction
    ) {
        BrowserEngineState.persistSessionToDisk(
            context = context,
            tabs = engineState.tabs,
            activeTabId = engineState.activeTabId,
            recentlyClosedTabs = engineState.recentlyClosedTabs,
            workspaces = engineState.workspaces,
            activeWorkspaceId = engineState.activeWorkspaceId,
            tabGroups = engineState.tabGroups,
            isSplitViewEnabled = engineState.isSplitViewEnabled,
            splitSecondaryTabId = engineState.splitSecondaryTabId,
            splitOrientation = engineState.splitOrientation,
            splitFraction = engineState.splitFraction,
            commitNow = false
        )
    }
    // Periodic automatic tab unloading (Memory Saver) respecting pinned, split, active & downloading tabs
    LaunchedEffect(uiState.settings.autoUnloadMinutes, uiState.activeDownloadCount) {
        val threshold = uiState.settings.autoUnloadMinutes
        if (threshold > 0) {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                val protectedIds = if (latestUiState.activeDownloadCount > 0) {
                    setOf(engineState.activeTabId)
                } else emptySet()
                val unloaded = engineState.unloadInactiveTabs(threshold, protectedTabIds = protectedIds)
                if (unloaded > 0) {
                    viewModel.showToast("Put $unloaded inactive tab${if (unloaded == 1) "" else "s"} to sleep")
                }
            }
        }
    }
    DisposableEffect(lifecycleOwner, engineState, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                BrowserEngineState.persistSessionToDisk(
                    context = context,
                    tabs = engineState.tabs,
                    activeTabId = engineState.activeTabId,
                    recentlyClosedTabs = engineState.recentlyClosedTabs,
                    workspaces = engineState.workspaces,
                    activeWorkspaceId = engineState.activeWorkspaceId,
                    tabGroups = engineState.tabGroups,
                    isSplitViewEnabled = engineState.isSplitViewEnabled,
                    splitSecondaryTabId = engineState.splitSecondaryTabId,
                    splitOrientation = engineState.splitOrientation,
                    splitFraction = engineState.splitFraction,
                    commitNow = true
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            BrowserEngineState.persistSessionToDisk(
                context = context,
                tabs = engineState.tabs,
                activeTabId = engineState.activeTabId,
                recentlyClosedTabs = engineState.recentlyClosedTabs,
                workspaces = engineState.workspaces,
                activeWorkspaceId = engineState.activeWorkspaceId,
                tabGroups = engineState.tabGroups,
                isSplitViewEnabled = engineState.isSplitViewEnabled,
                splitSecondaryTabId = engineState.splitSecondaryTabId,
                splitOrientation = engineState.splitOrientation,
                splitFraction = engineState.splitFraction,
                commitNow = true
            )
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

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

    val voiceWidgetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                engineState.navigateToInput(
                    rawInput = spoken,
                    searchEngine = latestUiState.settings.searchEngine,
                    httpsOnlyEnabled = latestUiState.settings.httpsOnlyEnabled,
                    stripTrackingParams = latestUiState.utmStripperEnabled,
                    onRecordHistory = viewModel::recordHistory
                )
            }
        }
    }

    val vpnStateSnapshot by VpnManager.state.collectAsStateWithLifecycle()
    val speedStateSnapshot by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()

    LaunchedEffect(
        uiState.shieldStats.totalBlocked,
        uiState.shieldStats.savedBytes,
        uiState.bookmarks.size,
        vpnStateSnapshot.status,
        vpnStateSnapshot.selectedCountry.code,
        speedStateSnapshot.downloadMbps,
        speedStateSnapshot.uploadMbps,
        speedStateSnapshot.pingMs
    ) {
        VeltoWidgetHelper.saveSnapshotAndRefresh(
            context = context,
            blockedCount = uiState.shieldStats.totalBlocked,
            dataSavedMb = uiState.shieldStats.savedBytes / (1024.0 * 1024.0),
            vpnConnected = vpnStateSnapshot.status == VpnConnectionStatus.CONNECTED,
            vpnConnecting = vpnStateSnapshot.status == VpnConnectionStatus.CONNECTING,
            vpnCountryCode = vpnStateSnapshot.selectedCountry.code,
            vpnCountryName = vpnStateSnapshot.selectedCountry.countryName,
            downloadMbps = speedStateSnapshot.downloadMbps,
            uploadMbps = speedStateSnapshot.uploadMbps,
            pingMs = speedStateSnapshot.pingMs,
            bookmarks = uiState.bookmarks
        )
    }

    var externalDocRequest by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    LaunchedEffect(notificationNavigationRequest?.requestNonce) {
        val req = notificationNavigationRequest ?: return@LaunchedEffect
        val docUri = req.openDocumentUri?.takeIf { it.isNotBlank() }
        if (docUri != null) {
            externalDocRequest = Triple(
                docUri,
                req.openDocumentMime?.ifBlank { "*/*" } ?: "*/*",
                req.openDocumentName?.ifBlank { "Document" } ?: "Document"
            )
            onConsumeNotificationNavigation()
            return@LaunchedEffect
        }
        val externalUrl = req.openExternalUrl?.takeIf { it.isNotBlank() }
        if (externalUrl != null) {
            engineState.createNewTab(
                url = externalUrl,
                isIncognito = false,
                onRecordHistory = viewModel::recordHistory
            )
            onConsumeNotificationNavigation()
            return@LaunchedEffect
        }
        val widgetAction = req.widgetAction?.takeIf { it.isNotBlank() }
        if (widgetAction != null) {
            when (widgetAction) {
                VeltoWidgetHelper.ACTION_FOCUS_SEARCH -> {
                    engineState.navigateToUrl(
                        url = "velto://start",
                        httpsOnlyEnabled = latestUiState.settings.httpsOnlyEnabled
                    )
                    engineState.setSearchOverlayVisible(true)
                }
                VeltoWidgetHelper.ACTION_NEW_TAB -> {
                    engineState.createNewTab(url = "velto://start", isIncognito = false)
                }
                VeltoWidgetHelper.ACTION_NEW_INCOGNITO -> {
                    engineState.createNewTab(url = "velto://incognito", isIncognito = true)
                }
                VeltoWidgetHelper.ACTION_OPEN_QR -> {
                    engineState.setQrScannerDialogVisible(true)
                }
                VeltoWidgetHelper.ACTION_OPEN_AI -> {
                    viewModel.askVeltoAi("How can you help me browse and research today?")
                }
                VeltoWidgetHelper.ACTION_OPEN_VOICE -> {
                    runCatching {
                        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search with Velto")
                        }
                        voiceWidgetLauncher.launch(speechIntent)
                    }.onFailure {
                        engineState.setSearchOverlayVisible(true)
                    }
                }
            }
            onConsumeNotificationNavigation()
            return@LaunchedEffect
        }
        val targetPage = req.navigatePage?.takeIf { it.isNotBlank() } ?: "velto://downloads"
        if (targetPage.equals("velto://shield", ignoreCase = true)) {
            viewModel.openShieldDashboard()
            onConsumeNotificationNavigation()
            return@LaunchedEffect
        }
        engineState.navigateToUrl(
            url = targetPage,
            customTitle = if (targetPage == "velto://downloads") "Downloads" else null,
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
    val systemDark = isSystemInDarkTheme()
    val effectiveDarkTheme = when (uiState.settings.appearanceMode) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.DARK -> true
        AppearanceMode.LIGHT -> false
    }

    LaunchedEffect(activeTab.id, activeTab.url) {
        viewModel.clearReaderModeState()
    }

    // Per-tab Auto-Refresh honoring pause rules (active, standard, HTTP(S), not downloading, not editing/playing media)
    LaunchedEffect(
        activeTab.id,
        activeTab.url,
        activeTab.isIncognito,
        activeTab.autoRefreshEnabled,
        activeTab.autoRefreshSeconds
    ) {
        val sec = activeTab.autoRefreshSeconds
        if (!activeTab.autoRefreshEnabled || sec < 10 || activeTab.isIncognito || !activeTab.url.startsWith("http", true)) {
            return@LaunchedEffect
        }
        val tabId = activeTab.id
        while (true) {
            delay(sec * 1_000L)
            if (latestUiState.activeDownloadCount > 0) continue
            WebViewPool.checkTabCanAutoRefresh(tabId) { canRefresh ->
                if (canRefresh) {
                    WebViewPool.reloadOrLoad(tabId, activeTab.url)
                }
            }
        }
    }

    LaunchedEffect(uiState.settings.startupBehavior, uiState.settings.homepageUrl) {
        if (!appliedStartupBehavior &&
            uiState.settings.startupBehavior == StartupBehavior.HOMEPAGE &&
            activeTab.url == "velto://start"
        ) {
            val homeUrl = uiState.settings.homepageUrl.trim()
            if (homeUrl.startsWith("http://", ignoreCase = true) ||
                homeUrl.startsWith("https://", ignoreCase = true)
            ) {
                appliedStartupBehavior = true
                engineState.navigateToUrl(
                    url = homeUrl,
                    httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled,
                    stripTrackingParams = uiState.utmStripperEnabled,
                    onRecordHistory = viewModel::recordHistory
                )
            }
        }
    }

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
    val onToggleIncognitoMode = remember(engineState, viewModel) {
        {
            val enteredIncognito = engineState.toggleIncognitoMode()
            viewModel.showToast(
                if (enteredIncognito) "Incognito Stealth Mode active"
                else "Switched to Standard Mode"
            )
        }
    }
    val onExitIncognitoAndClear = remember(engineState, viewModel) {
        {
            val closed = engineState.exitIncognitoAndClear()
            viewModel.showToast(
                if (closed > 0) "Cleared $closed private tab${if (closed == 1) "" else "s"}"
                else "Exited Incognito Mode"
            )
        }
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

    val backHandlerEnabled by remember(drawerState, engineState, uiState.showAiSheet, uiState.showUpdateModal, uiState.showShieldDashboard) {
        derivedStateOf {
            drawerState.isOpen ||
                engineState.showCommandPalette ||
                engineState.isDistractionFreeMode ||
                engineState.showFindInPage ||
                engineState.showSearchOverlay ||
                uiState.showShieldDashboard ||
                uiState.showAiSheet ||
                uiState.showUpdateModal ||
                engineState.showBottomMenuSheet ||
                engineState.canGoBack
        }
    }

    BackHandler(enabled = backHandlerEnabled) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            engineState.showCommandPalette -> engineState.setCommandPaletteVisible(false)
            engineState.isDistractionFreeMode -> engineState.updateDistractionFreeMode(false)
            engineState.showFindInPage -> engineState.setFindInPageVisible(false)
            engineState.showSearchOverlay -> engineState.setSearchOverlayVisible(false)
            uiState.showShieldDashboard -> viewModel.dismissShieldDashboard()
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

    val hostView = LocalView.current
    val useDarkSystemBars = !(effectiveDarkTheme || isIncognitoTheme)
    SideEffect {
        val activity = hostView.context as? Activity ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(activity.window, hostView)
        controller.isAppearanceLightStatusBars = useDarkSystemBars
        controller.isAppearanceLightNavigationBars = useDarkSystemBars
    }

    VeltoBrowserTheme(
        darkTheme = effectiveDarkTheme,
        isIncognito = isIncognitoTheme,
        themeStyle = uiState.settings.themeStyle,
        fontStyle = uiState.settings.fontStyle,
        cornerStyle = uiState.settings.cornerStyle
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = false,
                drawerContent = {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        VeltoSidebarDrawerContent(
                            activeUrl = activeTab.url,
                            isIncognito = isIncognitoTheme,
                            tabCount = tabCount,
                            uiState = uiState,
                            onCloseDrawer = onCloseSidebar,
                            onNavigatePage = onNavigatePage,
                            onToggleDesktopSite = viewModel::toggleDesktopSite,
                            onToggleDarkMode = viewModel::toggleDarkMode,
                            onToggleBottomAddressBar = viewModel::toggleBottomAddressBar,
                            onOpenShieldDashboard = viewModel::openShieldDashboard,
                            isIncognitoActive = isIncognitoTheme,
                            onToggleIncognitoMode = onToggleIncognitoMode
                        )
                    }
                }
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { keyEvent ->
                        val rawCombo = KeyboardShortcutManager.comboFromKeyEvent(keyEvent)
                            ?: return@onPreviewKeyEvent false
                        if (KeyboardShortcutManager.isStandardTextEditCombo(rawCombo)) {
                            return@onPreviewKeyEvent false
                        }
                        val matched = KeyboardShortcutManager.matchAction(keyEvent, shortcutBindings)
                            ?: return@onPreviewKeyEvent false
                        when (matched) {
                            ShortcutAction.NEW_TAB -> onNewTab(false)
                            ShortcutAction.NEW_INCOGNITO_TAB -> onNewTab(true)
                            ShortcutAction.CLOSE_TAB -> engineState.closeTab(engineState.activeTabId)
                            ShortcutAction.REOPEN_CLOSED_TAB -> onReopenClosedTab()
                            ShortcutAction.NEXT_TAB -> engineState.cycleActiveTab(1)
                            ShortcutAction.PREV_TAB -> engineState.cycleActiveTab(-1)
                            ShortcutAction.RELOAD_PAGE -> reloadActiveTab()
                            ShortcutAction.FOCUS_ADDRESS_BAR -> engineState.triggerFocusAddressBar()
                            ShortcutAction.COMMAND_PALETTE -> engineState.setCommandPaletteVisible(!engineState.showCommandPalette)
                            ShortcutAction.TOGGLE_SPLIT_VIEW -> {
                                if (engineState.isSplitViewEnabled) engineState.exitSplitView()
                                else engineState.openSplitView()
                            }
                            ShortcutAction.NEXT_WORKSPACE -> engineState.cycleWorkspace(1)
                            ShortcutAction.TOGGLE_SIDEBAR -> {
                                scope.launch {
                                    if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                }
                            }
                            ShortcutAction.TOGGLE_ZEN_MODE -> engineState.toggleDistractionFreeMode()
                            ShortcutAction.FIND_IN_PAGE -> onOpenFindInPage()
                            ShortcutAction.ZOOM_IN -> viewModel.adjustZoom(10)
                            ShortcutAction.ZOOM_OUT -> viewModel.adjustZoom(-10)
                            ShortcutAction.RESET_ZOOM -> {
                                val delta = 100 - latestUiState.settings.zoomPercent
                                if (delta != 0) viewModel.adjustZoom(delta)
                            }
                            ShortcutAction.MUTE_TAB -> {
                                val muted = engineState.toggleMuteTab(engineState.activeTabId)
                                viewModel.showToast(if (muted) "Tab muted" else "Tab unmuted")
                            }
                        }
                        true
                    },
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
                            onStopLoading = engineState::stopLoadingCurrentTab,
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
                            onAskVeltoAi = viewModel::askVeltoAi,
                            onOpenQrScanner = {
                                engineState.setQrScannerDialogVisible(true)
                            },
                            onOpenShieldDashboard = viewModel::openShieldDashboard,
                            onAutofillCredential = { item ->
                                viewModel.autofillTabCredentials(activeTab.id, item)
                            },
                            onRunFakeFill = {
                                viewModel.runFakeFillOnTab(activeTab.id)
                            },
                            isIncognito = isIncognitoTheme,
                            incognitoTabCount = engineState.incognitoTabCount,
                            onToggleIncognitoMode = onToggleIncognitoMode,
                            onExitIncognitoAndClear = onExitIncognitoAndClear,
                            workspaces = engineState.workspaces,
                            activeWorkspaceId = engineState.activeWorkspaceId,
                            tabGroups = engineState.tabGroups,
                            isSplitViewEnabled = engineState.isSplitViewEnabled,
                            isDistractionFreeMode = engineState.isDistractionFreeMode,
                            focusAddressBarNonce = engineState.focusAddressBarNonce,
                            onSelectWorkspace = engineState::selectWorkspace,
                            onCreateWorkspace = { name, colorHex ->
                                engineState.createWorkspace(name, colorHex = colorHex)
                            },
                            onRenameWorkspace = { wsId, newName, colorHex ->
                                engineState.renameWorkspace(wsId, newName, colorHex)
                            },
                            onReorderWorkspace = { wsId, delta ->
                                engineState.reorderWorkspace(wsId, delta)
                            },
                            onDeleteWorkspace = { wsId ->
                                if (!engineState.deleteWorkspace(wsId)) {
                                    viewModel.showToast("At least one workspace is required")
                                }
                            },
                            onMoveTabToWorkspace = engineState::moveTabToWorkspace,
                            onDuplicateTab = engineState::duplicateTab,
                            onTogglePinTab = { id ->
                                val pinned = engineState.togglePinTab(id)
                                viewModel.showToast(if (pinned) "Tab pinned" else "Tab unpinned")
                            },
                            onUnloadTab = { id ->
                                if (engineState.unloadTab(id)) {
                                    viewModel.showToast("Tab put to sleep to save memory")
                                }
                            },
                            onCreateTabGroup = { name, colorHex, initialTabId ->
                                engineState.createTabGroup(name, colorHex, initialTabId)
                            },
                            onRenameTabGroup = { gid, newName, colorHex ->
                                engineState.renameTabGroup(gid, newName, colorHex)
                            },
                            onToggleTabGroupCollapsed = engineState::toggleTabGroupCollapsed,
                            onDeleteTabGroup = engineState::deleteTabGroup,
                            onAssignTabToGroup = engineState::assignTabToGroup,
                            onCloseTabsToLeft = { id -> engineState.closeTabsToLeft(id); Unit },
                            onCloseTabsToRight = { id -> engineState.closeTabsToRight(id); Unit },
                            onCloseOtherTabs = { id -> engineState.closeOtherTabs(id); Unit },
                            onCloseTabsInGroup = { gid -> engineState.closeTabsInGroup(gid); Unit },
                            onNewTabToRight = { afterId ->
                                engineState.newTabToRight(afterId)
                                Unit
                            },
                            onToggleMuteTab = { id ->
                                val muted = engineState.toggleMuteTab(id)
                                viewModel.showToast(if (muted) "Tab muted" else "Tab unmuted")
                            },
                            onRenameTab = { id, label ->
                                engineState.renameTab(id, label)
                            },
                            onBookmarkTab = { tab ->
                                viewModel.toggleBookmark(tab.title, tab.url)
                            },
                            onOpenTabExternal = { url ->
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    context.startActivity(intent)
                                }.onFailure {
                                    viewModel.showToast("No external browser available for this link")
                                }
                            },
                            onAskAiForTab = { tab ->
                                viewModel.summarizePage(tab.title, tab.url)
                            },
                            onMoveTabLeft = { id -> engineState.moveTabRelative(id, -1) },
                            onMoveTabRight = { id -> engineState.moveTabRelative(id, 1) },
                            onCloseDuplicateTabs = {
                                val closed = engineState.closeDuplicateTabs()
                                viewModel.showToast(
                                    if (closed > 0) "Closed $closed duplicate tab${if (closed == 1) "" else "s"}"
                                    else "No duplicate tabs found"
                                )
                            },
                            onSetAutoRefresh = { id, sec, enabled ->
                                engineState.setAutoRefresh(id, sec, enabled)
                                viewModel.showToast(
                                    if (enabled && sec > 0) "Auto-refresh set to ${sec}s"
                                    else "Auto-refresh disabled"
                                )
                            },
                            onToggleSplitView = {
                                if (engineState.isSplitViewEnabled) engineState.exitSplitView()
                                else engineState.openSplitView()
                            },
                            onOpenTabInSplitView = { tabId -> engineState.openSplitView(tabId) },
                            onOpenCommandPalette = { engineState.setCommandPaletteVisible(true) },
                            onToggleDistractionFreeMode = { engineState.toggleDistractionFreeMode(); Unit }
                        ) {
                            MouseGestureLayer(
                                enabled = uiState.settings.mouseGesturesEnabled,
                                mappings = mouseGestureMappings,
                                onAction = { action ->
                                    when (action) {
                                        MouseGestureAction.GO_BACK -> onGoBack()
                                        MouseGestureAction.GO_FORWARD -> onGoForward()
                                        MouseGestureAction.RELOAD -> reloadActiveTab()
                                        MouseGestureAction.NEW_TAB -> onNewTab(false)
                                        MouseGestureAction.CLOSE_TAB -> engineState.closeTab(engineState.activeTabId)
                                        MouseGestureAction.NEXT_TAB -> engineState.cycleActiveTab(1)
                                        MouseGestureAction.PREV_TAB -> engineState.cycleActiveTab(-1)
                                        MouseGestureAction.NONE -> Unit
                                    }
                                }
                            ) {
                                VeltoPageViewport(
                                    engineState = engineState,
                                    uiState = uiState,
                                    isDesktopMode = true,
                                    viewModel = viewModel,
                                    navigateUrl = navigateUrl,
                                    navigateInput = navigateInput,
                                    onSignOut = onSignOutAction,
                                    onOpenThemeStudio = { showThemeStudioSheet = true },
                                    onOpenUserscripts = { showUserscriptsSheet = true },
                                    onOpenDownloadSettings = { showDownloadSettingsDialog = true },
                                    onOpenClearAllData = {
                                        clearDialogCookiesCacheOnly = false
                                        viewModel.refreshCacheSizeEstimate()
                                        engineState.setClearHistoryDialogVisible(true)
                                    },
                                    onOpenClearCookiesCache = {
                                        clearDialogCookiesCacheOnly = true
                                        viewModel.refreshCacheSizeEstimate()
                                        engineState.setClearHistoryDialogVisible(true)
                                    },
                                    onOpenPageQr = { showPageQrDialog = true },
                                    onShortcutsChanged = { shortcutBindings = it },
                                    onMouseGesturesChanged = { mouseGestureMappings = it }
                                )
                            }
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
                            onStopLoading = engineState::stopLoadingCurrentTab,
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
                            onOpenShieldDashboard = viewModel::openShieldDashboard,
                            onRunFakeFill = {
                                viewModel.runFakeFillOnTab(activeTab.id)
                            },
                            onOpenThemeStudio = { showThemeStudioSheet = true },
                            onOpenUserscripts = { showUserscriptsSheet = true },
                            onOpenMediaSheet = {
                                viewModel.scanMediaOnTab(activeTab.id)
                                showMediaSheet = true
                            },
                            onOpenPageQr = { showPageQrDialog = true },
                            onToggleReaderMode = {
                                viewModel.toggleReaderModeOnTab(activeTab.id)
                            },
                            onAddHomeScreenShortcut = {
                                pinShortcutToHomeScreen(
                                    context = context,
                                    title = activeTab.title,
                                    url = activeTab.url,
                                    tabId = activeTab.id,
                                    onToast = viewModel::showToast
                                )
                            },
                            onClearBrowsingData = {
                                engineState.setClearHistoryDialogVisible(true)
                            },
                            readerModeActive = uiState.readerModeActive,
                            isIncognito = isIncognitoTheme,
                            incognitoTabCount = engineState.incognitoTabCount,
                            onToggleIncognitoMode = onToggleIncognitoMode,
                            onExitIncognitoAndClear = onExitIncognitoAndClear,
                            isDistractionFreeMode = engineState.isDistractionFreeMode,
                            onOpenCommandPalette = { engineState.setCommandPaletteVisible(true) },
                            onToggleSplitView = {
                                if (engineState.isSplitViewEnabled) engineState.exitSplitView()
                                else engineState.openSplitView()
                            },
                            onToggleDistractionFreeMode = { engineState.toggleDistractionFreeMode(); Unit },
                            onShowToast = viewModel::showToast
                        ) {
                            VeltoPageViewport(
                                engineState = engineState,
                                uiState = uiState,
                                isDesktopMode = false,
                                viewModel = viewModel,
                                navigateUrl = navigateUrl,
                                navigateInput = navigateInput,
                                onSignOut = onSignOutAction,
                                onOpenThemeStudio = { showThemeStudioSheet = true },
                                onOpenUserscripts = { showUserscriptsSheet = true },
                                onOpenDownloadSettings = { showDownloadSettingsDialog = true },
                                onOpenClearAllData = {
                                    clearDialogCookiesCacheOnly = false
                                    viewModel.refreshCacheSizeEstimate()
                                    engineState.setClearHistoryDialogVisible(true)
                                },
                                onOpenClearCookiesCache = {
                                    clearDialogCookiesCacheOnly = true
                                    viewModel.refreshCacheSizeEstimate()
                                    engineState.setClearHistoryDialogVisible(true)
                                },
                                onOpenPageQr = { showPageQrDialog = true },
                                onShortcutsChanged = { shortcutBindings = it },
                                onMouseGesturesChanged = { mouseGestureMappings = it }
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
            LaunchedEffect(Unit) {
                viewModel.refreshCacheSizeEstimate()
            }
            val inactiveDownloadsCount = remember(uiState.downloads) {
                uiState.downloads.count {
                    it.status == com.example.model.DownloadStatus.COMPLETED ||
                        it.status == com.example.model.DownloadStatus.FAILED
                }
            }
            ClearBrowsingDataDialog(
                onDismiss = {
                    clearDialogCookiesCacheOnly = false
                    engineState.setClearHistoryDialogVisible(false)
                },
                onConfirm = { clearHistory, clearCookies, clearCache, clearDownloads, cutoffMs ->
                    viewModel.clearBrowsingData(clearHistory, clearCookies, clearCache, clearDownloads, cutoffMs)
                    clearDialogCookiesCacheOnly = false
                    engineState.setClearHistoryDialogVisible(false)
                },
                historyCount = uiState.history.size,
                matchingHistoryCountByWindow = { cutoffMs ->
                    if (cutoffMs == null) uiState.history.size
                    else uiState.history.count { it.visitedAtMs >= cutoffMs }
                },
                cacheSizeBytes = uiState.cacheSizeBytes,
                inactiveDownloadsCount = inactiveDownloadsCount,
                isCloudSynced = uiState.isCloudSynced,
                initialClearHistory = !clearDialogCookiesCacheOnly,
                initialClearCookies = true,
                initialClearCache = true
            )
        }

        if (engineState.showQrScannerDialog) {
            QrBarcodeScannerDialog(
                onDismiss = { engineState.setQrScannerDialogVisible(false) },
                onNavigateOrSearch = { scannedInput ->
                    engineState.setQrScannerDialogVisible(false)
                    navigateInput(scannedInput)
                },
                onCopyCode = {
                    viewModel.showToast("Scanned code copied to clipboard")
                }
            )
        }

        if (uiState.showAiSheet) {
            VeltoAiSheet(
                promptLabel = uiState.aiPromptLabel,
                aiUiState = uiState.aiUiState,
                currentUrl = activeTab.url,
                appCheckModeLabel = viewModel.activeAppCheckModeLabel(),
                onDismiss = viewModel::dismissAiSheet,
                onAskPrompt = viewModel::askVeltoAi,
                onSummarizePage = onSummarizeActivePage,
                onAnalyzePageLocally = {
                    viewModel.analyzePageLocally(activeTab.id, activeTab.title, activeTab.url)
                },
                onRetryCloudAi = viewModel::retryLastAiQuery,
                onLookupLiveWeb = {
                    viewModel.lookupLastQueryOnWeb(activeTab.title, activeTab.url)
                }
            )
        }

        if (uiState.showShieldDashboard) {
            VeltoShieldDashboardSheet(
                shieldStats = uiState.shieldStats,
                adBlockerEnabled = uiState.settings.adBlockerEnabled,
                trackerShieldEnabled = uiState.settings.trackerShieldEnabled,
                httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled,
                safeBrowsingEnabled = uiState.settings.safeBrowsingEnabled,
                onToggleAdBlocker = viewModel::toggleAdBlocker,
                onToggleTrackerShield = viewModel::toggleTrackerShield,
                onToggleHttpsOnly = viewModel::toggleHttpsOnly,
                onToggleSafeBrowsing = viewModel::toggleSafeBrowsing,
                onResetStats = viewModel::resetShieldStats,
                onOpenPrivacySettings = {
                    viewModel.dismissShieldDashboard()
                    engineState.selectSettingsSection(SettingsSection.PRIVACY)
                    navigateUrl("velto://settings", "Settings & Themes")
                },
                onDismiss = viewModel::dismissShieldDashboard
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

        if (showThemeStudioSheet) {
            ThemeStudioSheet(
                settings = uiState.settings,
                onSelectAppearanceMode = viewModel::setAppearanceMode,
                onSelectThemeStyle = viewModel::setThemeStyle,
                onToggleForceDarkWebPages = viewModel::toggleForceDarkWebPages,
                onOpenFullSettings = {
                    engineState.selectSettingsSection(SettingsSection.APPEARANCE)
                    navigateUrl("velto://settings", "Settings & Themes")
                },
                onDismiss = { showThemeStudioSheet = false }
            )
        }

        if (showUserscriptsSheet) {
            UserscriptsQuickSheet(
                currentUrl = activeTab.url,
                extensions = uiState.extensions,
                onToggleExtension = { extId ->
                    viewModel.toggleExtensionEnabled(extId, activeTab.title, activeTab.url)
                },
                onManageExtensions = {
                    navigateUrl("velto://extensions", "Extensions")
                },
                onDismiss = { showUserscriptsSheet = false }
            )
        }

        if (showMediaSheet) {
            DetectedMediaSheet(
                items = uiState.detectedMediaItems,
                isScanning = uiState.isScanningMedia,
                onRescan = { viewModel.scanMediaOnTab(activeTab.id) },
                onDownload = { media ->
                    val mime = when (media.mediaType) {
                        "Audio" -> "audio/*"
                        "Video" -> "video/*"
                        else -> "application/octet-stream"
                    }
                    viewModel.enqueueRealDownload(media.url, media.fileName, mime)
                    showMediaSheet = false
                },
                onShowToast = viewModel::showToast,
                onDismiss = { showMediaSheet = false }
            )
        }

        if (showPageQrDialog) {
            PageQrCodeDialog(
                title = activeTab.title,
                url = activeTab.url,
                onCopyUrl = {
                    clipboard.setText(AnnotatedString(activeTab.url))
                    viewModel.showToast("Page URL copied")
                },
                onShowToast = viewModel::showToast,
                onDismiss = { showPageQrDialog = false }
            )
        }

        if (showDownloadSettingsDialog) {
            DownloadSettingsDialog(
                settings = uiState.downloadSettings,
                onUpdate = viewModel::updateDownloadSettings,
                onOpenFolder = viewModel::openDownloadsFolder,
                onDismiss = { showDownloadSettingsDialog = false }
            )
        }

        if (engineState.showCommandPalette) {
            val commands = remember(
                engineState.tabs,
                engineState.workspaces,
                engineState.isSplitViewEnabled,
                engineState.isDistractionFreeMode,
                shortcutBindings
            ) {
                buildList {
                    add(CommandPaletteItem("new_tab", "New Tab", "Open a fresh Start Page tab", "Tabs", Icons.Filled.Add, shortcutBindings[ShortcutAction.NEW_TAB]) { onNewTab(false) })
                    add(CommandPaletteItem("new_incognito", "New Incognito Tab", "Browse privately", "Tabs", Icons.Filled.VisibilityOff, shortcutBindings[ShortcutAction.NEW_INCOGNITO_TAB]) { onNewTab(true) })
                    add(CommandPaletteItem("close_tab", "Close Active Tab", activeTab.title, "Tabs", Icons.Filled.Close, shortcutBindings[ShortcutAction.CLOSE_TAB]) { engineState.closeTab(engineState.activeTabId) })
                    if (engineState.canReopenClosedTab) {
                        add(CommandPaletteItem("reopen_tab", "Reopen Closed Tab", "Restore last closed tab", "Tabs", Icons.Filled.Restore, shortcutBindings[ShortcutAction.REOPEN_CLOSED_TAB]) { onReopenClosedTab() })
                    }
                    add(CommandPaletteItem("toggle_pin", if (activeTab.isPinned) "Unpin Active Tab" else "Pin Active Tab", activeTab.title, "Tabs", Icons.Filled.Bookmark) { engineState.togglePinTab(activeTab.id) })
                    add(CommandPaletteItem("reload", "Reload Page", activeTab.url, "Page", Icons.Filled.Refresh, shortcutBindings[ShortcutAction.RELOAD_PAGE]) { reloadActiveTab() })
                    add(CommandPaletteItem("split_view", if (engineState.isSplitViewEnabled) "Exit Split View" else "Open Split View", "Browse two tabs side by side", "Layout", Icons.Filled.VerticalSplit, shortcutBindings[ShortcutAction.TOGGLE_SPLIT_VIEW]) {
                        if (engineState.isSplitViewEnabled) engineState.exitSplitView() else engineState.openSplitView()
                    })
                    add(CommandPaletteItem("zen_mode", if (engineState.isDistractionFreeMode) "Exit Distraction-Free Mode" else "Enter Distraction-Free Mode", "Hide nonessential browser chrome", "Layout", Icons.Filled.Fullscreen, shortcutBindings[ShortcutAction.TOGGLE_ZEN_MODE]) { engineState.toggleDistractionFreeMode() })
                    add(CommandPaletteItem("sleep_tabs", "Sleep Inactive Tabs", "Unload background tabs to free memory", "Tabs", Icons.Filled.Bedtime) {
                        val n = engineState.unloadInactiveTabs(thresholdMinutes = 1)
                        viewModel.showToast(if (n > 0) "Slept $n inactive tab(s)" else "No eligible inactive tabs")
                    })
                    add(CommandPaletteItem("mute_tab", if (activeTab.isMuted) "Unmute Active Tab" else "Mute Active Tab", activeTab.title, "Tabs", Icons.Filled.Language, shortcutBindings[ShortcutAction.MUTE_TAB]) {
                        val muted = engineState.toggleMuteTab(activeTab.id)
                        viewModel.showToast(if (muted) "Tab muted" else "Tab unmuted")
                    })
                    add(CommandPaletteItem("close_duplicates", "Close Duplicate Tabs", "Remove repeated open URLs in this workspace", "Tabs", Icons.Filled.Close) {
                        val count = engineState.closeDuplicateTabs()
                        viewModel.showToast(if (count > 0) "Closed $count duplicate tab(s)" else "No duplicate tabs")
                    })
                    add(CommandPaletteItem("zoom_in", "Zoom In (+10%)", "Current zoom: ${uiState.settings.zoomPercent}%", "Page", Icons.Filled.Add, shortcutBindings[ShortcutAction.ZOOM_IN]) { viewModel.adjustZoom(10) })
                    add(CommandPaletteItem("zoom_out", "Zoom Out (-10%)", "Current zoom: ${uiState.settings.zoomPercent}%", "Page", Icons.Filled.Close, shortcutBindings[ShortcutAction.ZOOM_OUT]) { viewModel.adjustZoom(-10) })
                    add(CommandPaletteItem("zoom_reset", "Reset Zoom (100%)", "Restore default text size", "Page", Icons.Filled.Refresh, shortcutBindings[ShortcutAction.RESET_ZOOM]) {
                        val delta = 100 - latestUiState.settings.zoomPercent
                        if (delta != 0) viewModel.adjustZoom(delta)
                    })
                    add(CommandPaletteItem("toggle_adblock", if (uiState.settings.adBlockerEnabled) "Disable Ad Blocker" else "Enable Ad Blocker", "Velto Shield ad filtering", "Privacy", Icons.Filled.Shield) { viewModel.toggleAdBlocker() })
                    if (activeTab.url.startsWith("http", true)) {
                        add(CommandPaletteItem("install_pwa", "Install Site as Web App", "Detect manifest & save to Web Apps", "Tools", Icons.Filled.Extension) {
                            WebViewPool.detectWebAppManifest(activeTab.id) { info ->
                                viewModel.installWebApp(context, info, activeTab.url, activeTab.title)
                            }
                        })
                    }
                    add(CommandPaletteItem("find", "Find in Page", "Search inside current page", "Page", Icons.Filled.Search, shortcutBindings[ShortcutAction.FIND_IN_PAGE]) { onOpenFindInPage() })
                    add(CommandPaletteItem("qr", "Share & Page QR Code", "Generate, save or share QR PNG", "Page", Icons.Filled.QrCode2) { showPageQrDialog = true })
                    add(CommandPaletteItem("ai", "Ask Velto AI / Page Brief", "Summarize or analyze current page", "Tools", Icons.Filled.AutoAwesome) { onSummarizeActivePage() })
                    add(CommandPaletteItem("shield", "Velto Shield Dashboard", "Trackers, ads & HTTPS protection", "Privacy", Icons.Filled.Shield) { viewModel.openShieldDashboard() })
                    add(CommandPaletteItem("vpn", "Velto VPN", "Connect or change exit region", "Privacy", Icons.Filled.EnhancedEncryption) { navigateUrl("velto://vpn", "Velto VPN") })
                    add(CommandPaletteItem("speed", "Network Speed Test", "Measure ping, download & upload", "Tools", Icons.Filled.Speed) { navigateUrl("velto://speedtest", "Speed Test") })
                    add(CommandPaletteItem("bookmarks", "Bookmarks", "Open saved bookmarks", "Pages", Icons.Filled.Bookmark) { navigateUrl("velto://bookmarks", "Bookmarks") })
                    add(CommandPaletteItem("history", "Browsing History", "Search and clear history", "Pages", Icons.Filled.History) { navigateUrl("velto://history", "History") })
                    add(CommandPaletteItem("downloads", "Downloads", "Manage active & saved files", "Pages", Icons.Filled.Download) { navigateUrl("velto://downloads", "Downloads") })
                    add(CommandPaletteItem("passwords", "Passwords Vault", "Saved logins & autofill", "Pages", Icons.Filled.Key) { navigateUrl("velto://passwords", "Passwords") })
                    add(CommandPaletteItem("extensions", "Extensions", "Manage scripts & blockers", "Pages", Icons.Filled.Extension) { navigateUrl("velto://extensions", "Extensions") })
                    add(CommandPaletteItem("themes", "Theme Studio", "Customize colors, font & corners", "Appearance", Icons.Filled.Palette) { showThemeStudioSheet = true })
                    add(CommandPaletteItem("settings", "Settings", "Preferences, shortcuts & gestures", "Pages", Icons.Filled.Settings) { navigateUrl("velto://settings", "Settings") })
                    add(CommandPaletteItem("home", "Start Page", "Go to home Start Page", "Pages", Icons.Filled.Home) { onGoHome() })
                    engineState.workspaces.forEach { ws ->
                        add(CommandPaletteItem("ws_${ws.id}", "Switch Workspace: ${ws.name}", "View tabs in ${ws.name}", "Workspaces", Icons.Filled.Workspaces, keywords = ws.name) {
                            engineState.selectWorkspace(ws.id)
                        })
                    }
                    engineState.tabs.take(15).forEach { tab ->
                        add(CommandPaletteItem("tab_${tab.id}", tab.customLabel ?: tab.title.ifBlank { "Untitled Tab" }, tab.url, "Open Tab", Icons.Filled.Language, keywords = tab.url) {
                            engineState.selectTab(tab.id)
                        })
                    }
                }
            }
            CommandPaletteDialog(
                commands = commands,
                onDismiss = { engineState.setCommandPaletteVisible(false) },
                onSubmitQueryAsNavigation = { query -> navigateInput(query) }
            )
        }

        externalDocRequest?.let { (docUri, docMime, docName) ->
            val tempItem = remember(docUri, docName, docMime) {
                com.example.model.DownloadItem(
                    id = "ext_${docUri.hashCode()}",
                    systemDownloadId = -1L,
                    fileName = docName,
                    url = docUri,
                    totalMb = 0f,
                    downloadedMb = 0f,
                    status = com.example.model.DownloadStatus.COMPLETED,
                    fileType = docMime,
                    localFilePath = docUri
                )
            }
            com.example.ui.components.InAppDownloadViewerDialog(
                item = tempItem,
                mimeType = docMime,
                onDismiss = { externalDocRequest = null },
                onInstallApk = { viewModel.showToast("Install APKs from Velto Downloads for signature checks") },
                onOpenHtmlInTab = { url, title ->
                    externalDocRequest = null
                    navigateUrl(url, title)
                },
                onShareExternally = {
                    runCatching {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = docMime
                            putExtra(Intent.EXTRA_STREAM, Uri.parse(docUri))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share $docName"))
                    }
                },
                onShowToast = viewModel::showToast
            )
        }
    }
}

private fun pinShortcutToHomeScreen(
    context: Context,
    title: String,
    url: String,
    tabId: String? = null,
    onToast: (String) -> Unit
) {
    if (!url.startsWith("http://", ignoreCase = true) &&
        !url.startsWith("https://", ignoreCase = true)
    ) {
        onToast("Open a webpage to add a home screen shortcut")
        return
    }
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
        onToast("Your launcher does not support pinned shortcuts")
        return
    }
    val doPin: (String, String) -> Unit = { resolvedName, modeNote ->
        val label = resolvedName.ifBlank {
            runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
        }.ifBlank { "Webpage" }.take(30)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(context.packageName)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "velto_pin_${url.hashCode()}")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        onToast("$modeNote: $label")
    }
    if (tabId != null) {
        WebViewPool.detectWebAppManifest(tabId) { info ->
            val note = if (info.hasManifest) {
                "Web app manifest detected (${info.displayMode.ifBlank { "browser" }}); pinned as Velto shortcut"
            } else {
                "No web app manifest found; pinned as browser shortcut"
            }
            doPin(info.shortName.ifBlank { info.name.ifBlank { title } }, note)
        }
    } else {
        doPin(title, "Shortcut request sent")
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
    onSignOut: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenUserscripts: () -> Unit,
    onOpenDownloadSettings: () -> Unit,
    onOpenClearAllData: () -> Unit = {},
    onOpenClearCookiesCache: () -> Unit = {},
    onOpenPageQr: () -> Unit = {},
    onShortcutsChanged: (Map<ShortcutAction, String>) -> Unit = {},
    onMouseGesturesChanged: (Map<com.example.model.MouseGesturePattern, MouseGestureAction>) -> Unit = {}
) {
    val activeTab = engineState.activeTab
    val currentPage = engineState.currentPage
    val context = LocalContext.current

    if (engineState.isSplitViewEnabled) {
        val secondaryTab = engineState.tabs.firstOrNull {
            it.id == engineState.splitSecondaryTabId && it.id != activeTab.id
        }
        SplitViewWorkspace(
            primaryTab = activeTab,
            secondaryTab = secondaryTab,
            availableTabs = engineState.tabs,
            orientation = engineState.splitOrientation,
            splitFraction = engineState.splitFraction,
            onSplitFractionChange = engineState::updateSplitFraction,
            onToggleOrientation = {
                val next = if (engineState.splitOrientation == SplitViewOrientation.HORIZONTAL) {
                    SplitViewOrientation.VERTICAL
                } else SplitViewOrientation.HORIZONTAL
                engineState.updateSplitOrientation(next)
            },
            onSwapPanes = engineState::swapSplitPanes,
            onSelectSecondaryTab = { id -> engineState.setSplitSecondaryTab(id) },
            onCreateSecondaryTab = {
                engineState.createNewTab("velto://start", isIncognito = false)
                val newId = engineState.activeTabId
                engineState.selectTab(activeTab.id)
                engineState.setSplitSecondaryTab(newId)
            },
            onPaneBack = { id -> WebViewPool.goBack(id) },
            onPaneReload = { id ->
                val t = engineState.tabs.firstOrNull { it.id == id }
                if (t != null) WebViewPool.reloadOrLoad(id, t.url)
            },
            onExitSplitView = engineState::exitSplitView
        ) { paneTab, _ ->
            val panePage = VeltoPage.fromUrl(paneTab.url, paneTab.title)
            if (panePage is VeltoPage.Web) {
                val bundle = remember(paneTab.id) { engineState.consumeWebBundle(paneTab.id) }
                WebPageScreen(
                    tabId = paneTab.id,
                    url = panePage.webUrl,
                    isIncognito = paneTab.isIncognito,
                    isDesktopSite = uiState.settings.isDesktopSite || isDesktopMode,
                    zoomPercent = uiState.settings.zoomPercent,
                    savedBundle = bundle,
                    progressProvider = remember(engineState, paneTab.id) { { engineState.progressForTab(paneTab.id) } },
                    extensionFlags = WebExtensionFlags(
                        adBlockEnabled = uiState.settings.adBlockerEnabled,
                        trackerShieldEnabled = uiState.settings.trackerShieldEnabled,
                        httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled,
                        doNotTrackEnabled = uiState.settings.doNotTrackEnabled,
                        blockThirdPartyCookies = uiState.settings.blockThirdPartyCookies,
                        safeBrowsingEnabled = uiState.settings.safeBrowsingEnabled,
                        blockPopupsEnabled = uiState.settings.blockPopupsEnabled,
                        forceDarkWebPages = uiState.settings.forceDarkWebPages,
                        javaScriptEnabled = uiState.settings.javaScriptEnabled
                    ),
                    showFindInPage = false,
                    findQuery = "",
                    findActiveOrdinal = 0,
                    findTotalMatches = 0,
                    onFindQueryChange = {},
                    onFindStep = {},
                    onCloseFindInPage = {},
                    matchingPasswords = emptyList(),
                    pendingPasswordSavePrompt = null,
                    onSaveWebBundle = { b -> engineState.saveWebBundle(paneTab.id, b) },
                    onMetadataUpdate = { title, loading, currentUrl, progress ->
                        engineState.updateActiveWebMetadata(paneTab.id, title, loading, currentUrl, progress)
                    },
                    onTrackerBlocked = { category, host, bytesSaved ->
                        if (category != ShieldBlockCategory.HTTPS_UPGRADE) {
                            engineState.incrementTabTrackerBlocked(paneTab.id)
                        }
                        viewModel.recordBlockedRequest(category, host, bytesSaved)
                    },
                    onStartDownload = viewModel::enqueueRealDownload,
                    onCredentialsCaptured = viewModel::onLoginCredentialsCaptured,
                    onAutofillCredentials = { item -> viewModel.autofillTabCredentials(paneTab.id, item) },
                    onConfirmSavePassword = viewModel::confirmSavePendingPassword,
                    onDismissSavePassword = viewModel::dismissPendingPasswordPrompt,
                    onOpenNewTab = { newUrl -> engineState.createNewTab(newUrl, isIncognito = paneTab.isIncognito) },
                    onGoBack = { WebViewPool.goBack(paneTab.id); Unit },
                    onGoHome = { engineState.selectTab(paneTab.id); engineState.goHome(uiState.settings.httpsOnlyEnabled) },
                    onOpenSpeedTest = { navigateUrl("velto://speedtest", "Speed Test") },
                    onShowToast = viewModel::showToast
                )
            } else {
                StartPageScreen(
                    uiState = uiState,
                    isDesktopMode = isDesktopMode,
                    onSearchSubmit = { raw ->
                        engineState.selectTab(paneTab.id)
                        navigateInput(raw)
                    },
                    onOpenUrl = { u, t ->
                        engineState.selectTab(paneTab.id)
                        navigateUrl(u, t)
                    },
                    onAskVeltoAi = viewModel::askVeltoAi,
                    onCycleWallpaper = viewModel::cycleWallpaper,
                    onAddSpeedDial = viewModel::addSpeedDialShortcut,
                    onRemoveSpeedDial = viewModel::removeSpeedDialShortcut,
                    onOpenShieldDashboard = viewModel::openShieldDashboard,
                    onOpenThemeStudio = onOpenThemeStudio,
                    onOpenUserscripts = onOpenUserscripts,
                    onShowToast = viewModel::showToast
                )
            }
        }
        return
    }

    if (currentPage is VeltoPage.Web) {
        val savedBundle = remember(activeTab.id) { engineState.consumeWebBundle(activeTab.id) }
        val matchingPasswords by remember(uiState.savedPasswords, currentPage.webUrl) {
            derivedStateOf { uiState.matchingPasswordsFor(currentPage.webUrl) }
        }
        val extensionFlags = remember(
            uiState.settings.adBlockerEnabled,
            uiState.settings.trackerShieldEnabled,
            uiState.settings.httpsOnlyEnabled,
            uiState.settings.doNotTrackEnabled,
            uiState.settings.blockThirdPartyCookies,
            uiState.settings.safeBrowsingEnabled,
            uiState.settings.blockPopupsEnabled,
            uiState.settings.forceDarkWebPages,
            uiState.settings.javaScriptEnabled,
            uiState.readerModeActive,
            uiState.youtubeAdBlockEnabled,
            uiState.sponsorBlockEnabled,
            uiState.darkReaderEnabled,
            uiState.cookieHiderEnabled,
            uiState.amoledWebEnabled,
            uiState.readerFocusEnabled,
            uiState.videoBoostEnabled,
            uiState.fakeFillEnabled,
            uiState.customExtensions
        ) {
            WebExtensionFlags(
                adBlockEnabled = uiState.settings.adBlockerEnabled,
                trackerShieldEnabled = uiState.settings.trackerShieldEnabled,
                httpsOnlyEnabled = uiState.settings.httpsOnlyEnabled,
                youtubeAdBlockEnabled = uiState.youtubeAdBlockEnabled,
                sponsorBlockEnabled = uiState.sponsorBlockEnabled,
                darkReaderEnabled = uiState.darkReaderEnabled,
                cookieHiderEnabled = uiState.cookieHiderEnabled,
                amoledWebEnabled = uiState.amoledWebEnabled,
                readerFocusEnabled = uiState.readerFocusEnabled,
                videoBoostEnabled = uiState.videoBoostEnabled,
                fakeFillEnabled = uiState.fakeFillEnabled,
                customExtensions = uiState.customExtensions,
                doNotTrackEnabled = uiState.settings.doNotTrackEnabled,
                blockThirdPartyCookies = uiState.settings.blockThirdPartyCookies,
                safeBrowsingEnabled = uiState.settings.safeBrowsingEnabled,
                blockPopupsEnabled = uiState.settings.blockPopupsEnabled,
                forceDarkWebPages = uiState.settings.forceDarkWebPages,
                javaScriptEnabled = uiState.settings.javaScriptEnabled,
                readerModeActive = uiState.readerModeActive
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
            allSavedPasswords = uiState.savedPasswords,
            isVaultLocked = uiState.isVaultProtected && !uiState.isVaultUnlocked,
            isVaultPinEnabled = uiState.isVaultPinEnabled,
            isSystemLockEnabled = uiState.isSystemLockEnabled,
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
                { category, host, bytesSaved ->
                    if (category != ShieldBlockCategory.HTTPS_UPGRADE) {
                        engineState.incrementTabTrackerBlocked(activeTab.id)
                    }
                    viewModel.recordBlockedRequest(category, host, bytesSaved)
                }
            },
            onStartDownload = viewModel::enqueueRealDownload,
            onCredentialsCaptured = viewModel::onLoginCredentialsCaptured,
            onLoginFieldFocused = viewModel::onLoginFieldFocused,
            onUnlockVaultPin = viewModel::unlockVault,
            onUnlockVaultWithSystemLock = viewModel::unlockVaultWithSystemLock,
            onAutofillCredentials = remember(viewModel, activeTab.id) {
                { item -> viewModel.autofillTabCredentials(activeTab.id, item) }
            },
            onAddOrUpdatePassword = viewModel::addOrUpdatePassword,
            onDeletePassword = viewModel::deletePassword,
            onConfirmSavePassword = viewModel::confirmSavePendingPassword,
            onDismissSavePassword = viewModel::dismissPendingPasswordPrompt,
            onOpenNewTab = remember(engineState, viewModel, activeTab.isIncognito) {
                { newUrl ->
                    engineState.createNewTab(
                        url = newUrl,
                        isIncognito = activeTab.isIncognito,
                        onRecordHistory = viewModel::recordHistory
                    )
                }
            },
            onOpenInIncognito = remember(engineState) {
                { newUrl ->
                    engineState.createNewTab(url = newUrl, isIncognito = true)
                }
            },
            onOpenInSplitView = remember(engineState, viewModel) {
                { newUrl ->
                    engineState.createNewTab(url = newUrl, isIncognito = false, onRecordHistory = viewModel::recordHistory)
                    val newId = engineState.activeTabId
                    engineState.selectTab(activeTab.id)
                    engineState.openSplitView(newId)
                }
            },
            onSearchSelection = remember(navigateInput) { { sel -> navigateInput(sel) } },
            onShowPageQr = onOpenPageQr,
            onGoBack = remember(engineState) { { engineState.goBack(); Unit } },
            onGoHome = remember(engineState, uiState.settings.httpsOnlyEnabled) {
                { engineState.goHome(uiState.settings.httpsOnlyEnabled) }
            },
            onOpenSpeedTest = remember(navigateUrl) {
                { navigateUrl("velto://speedtest", "Network Speed Test") }
            },
            onShowToast = viewModel::showToast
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
                    onOpenShieldDashboard = viewModel::openShieldDashboard,
                    onOpenThemeStudio = onOpenThemeStudio,
                    onOpenUserscripts = onOpenUserscripts,
                    onShowToast = viewModel::showToast
                )
            }
            is VeltoPage.Tabs -> {
                TabSwitcherScreen(
                    tabs = engineState.tabs,
                    activeTabId = engineState.activeTabId,
                    recentlyClosedTabs = engineState.recentlyClosedTabs,
                    canReopenClosedTab = engineState.canReopenClosedTab,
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
                    },
                    onReopenClosedTab = {
                        if (!engineState.reopenLastClosedTab()) {
                            viewModel.showToast("No recently closed tabs")
                        }
                    },
                    onReopenClosedTabById = { id ->
                        if (!engineState.reopenClosedTabById(id)) {
                            viewModel.showToast("Unable to restore tab")
                        }
                    },
                    onCloseAllTabs = { incognitoOnly ->
                        val closedCount = engineState.closeAllTabs(incognitoOnly)
                        if (closedCount > 0) {
                            viewModel.showToast(
                                if (incognitoOnly) "Closed $closedCount incognito tabs"
                                else "Closed $closedCount tabs"
                            )
                        }
                    },
                    onMoveTab = engineState::moveTab,
                    onDuplicateTab = engineState::duplicateTab,
                    workspaces = engineState.workspaces,
                    activeWorkspaceId = engineState.activeWorkspaceId,
                    onSelectWorkspace = engineState::selectWorkspace,
                    onTogglePinTab = { id -> engineState.togglePinTab(id); Unit },
                    onUnloadTab = { id -> engineState.unloadTab(id); Unit },
                    onOpenInSplitView = { id -> engineState.openSplitView(id) }
                )
            }
            is VeltoPage.Incognito -> {
                IncognitoScreen(
                    trackersBlocked = activeTab.trackersBlocked,
                    onPrivateSearch = navigateInput,
                    incognitoTabCount = maxOf(1, engineState.incognitoTabCount),
                    onExitIncognito = {
                        val closed = engineState.exitIncognitoAndClear()
                        viewModel.showToast(
                            if (closed > 0) "Cleared $closed private tab${if (closed == 1) "" else "s"}"
                            else "Exited Incognito Mode"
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
                    onOpenBookmark = navigateUrl,
                    onDeleteBookmark = viewModel::deleteBookmark,
                    onEditBookmark = viewModel::editBookmark,
                    onTogglePinToSpeedDial = viewModel::toggleBookmarkInSpeedDial,
                    onImportBookmarksHtml = viewModel::importBookmarksHtml,
                    onExportBookmarksHtml = viewModel::exportBookmarksHtml,
                    onShowToast = viewModel::showToast
                )
            }
            is VeltoPage.History -> {
                HistoryScreen(
                    uiState = uiState,
                    onOpenUrl = navigateUrl,
                    onOpenInNewTab = { url, _ ->
                        engineState.createNewTab(url = url, isIncognito = false)
                    },
                    onRemoveItem = viewModel::removeHistoryItem,
                    onRemoveDomain = viewModel::removeHistoryByDomain,
                    onRemoveGroup = viewModel::removeHistoryGroup,
                    onRestoreItems = viewModel::restoreHistoryItems,
                    onRefreshCacheSize = viewModel::refreshCacheSizeEstimate,
                    onOpenClearDialog = onOpenClearAllData,
                    onOpenClearCookiesCacheDialog = onOpenClearCookiesCache,
                    onShowToast = viewModel::showToast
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
                    onConsumePendingViewDownload = viewModel::consumePendingViewDownload,
                    downloadSettings = uiState.downloadSettings,
                    onUpdateDownloadSettings = viewModel::updateDownloadSettings,
                    onEnqueueBatchDownloads = viewModel::enqueueBatchDownloads,
                    onStartAllDownloads = viewModel::startAllDownloads,
                    onPauseAllDownloads = viewModel::pauseAllDownloads,
                    onRetryFailedDownloads = viewModel::retryFailedDownloads,
                    onClearCompletedDownloads = viewModel::clearCompletedDownloads,
                    onExportLinksText = viewModel::exportDownloadLinksText,
                    onShareFile = viewModel::shareDownloadFile,
                    onOpenDownloadsFolder = viewModel::openDownloadsFolder,
                    onVerifyChecksum = { id ->
                        withContext(Dispatchers.IO) { viewModel.verifyDownloadChecksum(id) }
                    }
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
                    onLaunchAiSummarizer = { viewModel.summarizePage(activeTab.title, activeTab.url) },
                    onRunFakeFill = {
                        val firstWebTab = engineState.tabs.firstOrNull { it.id == activeTab.id && it.url.startsWith("http", ignoreCase = true) }
                            ?: engineState.tabs.lastOrNull { it.url.startsWith("http", ignoreCase = true) }
                        if (firstWebTab != null) {
                            engineState.selectTab(firstWebTab.id)
                            viewModel.runFakeFillOnTab(firstWebTab.id)
                        } else {
                            viewModel.showToast("Open any webpage form tab, then tap Fill Forms")
                        }
                    }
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
                    onUnlockWithSystemLock = viewModel::unlockVaultWithSystemLock,
                    onToggleSystemLock = viewModel::setVaultSystemLockEnabled,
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
                    isCloudSynced = uiState.isCloudSynced,
                    onDeleteHistoryItem = viewModel::deleteSpeedTestHistoryItem,
                    onClearHistory = viewModel::clearAllSpeedTestHistory,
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
                    onSignOut = onSignOut,
                    onOpenShieldDashboard = viewModel::openShieldDashboard,
                    onExportEncryptedBackup = viewModel::exportEncryptedBackupToUri,
                    onImportEncryptedBackup = viewModel::importEncryptedBackupFromUri,
                    onSelectAppearanceMode = viewModel::setAppearanceMode,
                    onToggleForceDarkWebPages = viewModel::toggleForceDarkWebPages,
                    onToggleSearchSuggestions = viewModel::toggleSearchSuggestions,
                    onToggleDoNotTrack = viewModel::toggleDoNotTrack,
                    onToggleBlockThirdPartyCookies = viewModel::toggleBlockThirdPartyCookies,
                    onToggleSafeBrowsing = viewModel::toggleSafeBrowsing,
                    onToggleBlockPopups = viewModel::toggleBlockPopups,
                    onToggleJavaScript = viewModel::toggleJavaScript,
                    onSelectStartupBehavior = viewModel::setStartupBehavior,
                    onSetHomepageUrl = viewModel::setHomepageUrl,
                    onOpenDownloadSettings = onOpenDownloadSettings,
                    onOpenClearBrowsingData = onOpenClearAllData,
                    onSelectTabStripDensity = viewModel::setTabStripDensity,
                    onSelectSidebarPosition = viewModel::setSidebarPosition,
                    onSetSidebarWidthDp = viewModel::setSidebarWidthDp,
                    onSetAutoUnloadMinutes = viewModel::setAutoUnloadMinutes,
                    onToggleMouseGestures = viewModel::toggleMouseGestures,
                    onShortcutsChanged = onShortcutsChanged,
                    onMouseGesturesChanged = onMouseGesturesChanged,
                    onToggleStartPageClock = viewModel::toggleStartPageClock,
                    onToggleToolbarVpn = viewModel::toggleToolbarVpn,
                    onToggleToolbarAi = viewModel::toggleToolbarAi,
                    onToggleToolbarQr = viewModel::toggleToolbarQr,
                    onToggleToolbarSplit = viewModel::toggleToolbarSplit,
                    onToggleToolbarZen = viewModel::toggleToolbarZen,
                    onLaunchWebApp = { app ->
                        navigateUrl(app.url, app.name)
                    },
                    onRemoveWebApp = { app ->
                        viewModel.removeWebApp(context, app.id)
                    }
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
