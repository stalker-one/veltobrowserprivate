package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BookmarkItem
import com.example.model.BrowserTab
import com.example.model.SavedPasswordItem
import com.example.model.SpeedTestPhase
import com.example.model.VpnConnectionStatus
import com.example.network.NetworkSpeedTestEngine
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.example.model.BrowserWorkspace
import com.example.model.SidebarPosition
import com.example.model.TabGroup
import com.example.model.TabStripDensity
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState
import com.example.vpn.VpnManager

@Composable
fun DesktopBrowserShell(
    tabs: List<BrowserTab>,
    activeTab: BrowserTab,
    isBookmarked: Boolean,
    showDesktopMenu: Boolean,
    uiState: BrowserUiState,
    canGoBack: Boolean,
    canGoForward: Boolean,
    canReopenClosedTab: Boolean,
    onOpenSidebar: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onReopenClosedTab: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onNavigateInput: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onStopLoading: () -> Unit = {},
    onHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDesktopSite: () -> Unit = {},
    onToggleDesktopMenu: (Boolean) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onResetZoom: () -> Unit,
    onToggleBookmarksBar: () -> Unit,
    onFindInPage: () -> Unit,
    onPrintOrPdf: () -> Unit,
    onSummarizeAi: () -> Unit,
    onAskVeltoAi: (String) -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenShieldDashboard: () -> Unit = {},
    onAutofillCredential: (SavedPasswordItem) -> Unit = {},
    onRunFakeFill: () -> Unit = {},
    isIncognito: Boolean = activeTab.isIncognito,
    incognitoTabCount: Int = 0,
    onToggleIncognitoMode: () -> Unit = {},
    onExitIncognitoAndClear: () -> Unit = {},
    workspaces: List<BrowserWorkspace> = emptyList(),
    activeWorkspaceId: String = BrowserWorkspace.DEFAULT_PERSONAL_ID,
    tabGroups: List<TabGroup> = emptyList(),
    isSplitViewEnabled: Boolean = false,
    isDistractionFreeMode: Boolean = false,
    focusAddressBarNonce: Int = 0,
    onSelectWorkspace: (String) -> Unit = {},
    onCreateWorkspace: (name: String, colorHex: Long) -> Unit = { _, _ -> },
    onRenameWorkspace: (workspaceId: String, newName: String, colorHex: Long) -> Unit = { _, _, _ -> },
    onReorderWorkspace: (workspaceId: String, delta: Int) -> Unit = { _, _ -> },
    onDeleteWorkspace: (String) -> Unit = {},
    onMoveTabToWorkspace: (tabId: String, workspaceId: String) -> Unit = { _, _ -> },
    onDuplicateTab: (String) -> Unit = {},
    onTogglePinTab: (String) -> Unit = {},
    onUnloadTab: (String) -> Unit = {},
    onCreateTabGroup: (name: String, colorHex: Long, initialTabId: String?) -> Unit = { _, _, _ -> },
    onRenameTabGroup: (groupId: String, newName: String, colorHex: Long) -> Unit = { _, _, _ -> },
    onToggleTabGroupCollapsed: (groupId: String) -> Unit = {},
    onDeleteTabGroup: (groupId: String) -> Unit = {},
    onAssignTabToGroup: (tabId: String, groupId: String?) -> Unit = { _, _ -> },
    onCloseTabsToLeft: (String) -> Unit = {},
    onCloseTabsToRight: (String) -> Unit = {},
    onCloseOtherTabs: (String) -> Unit = {},
    onCloseTabsInGroup: (String) -> Unit = {},
    onNewTabToRight: (String) -> Unit = {},
    onToggleMuteTab: (String) -> Unit = {},
    onRenameTab: (tabId: String, customLabel: String?) -> Unit = { _, _ -> },
    onBookmarkTab: (BrowserTab) -> Unit = {},
    onOpenTabExternal: (String) -> Unit = {},
    onAskAiForTab: (BrowserTab) -> Unit = {},
    onMoveTabLeft: (String) -> Unit = {},
    onMoveTabRight: (String) -> Unit = {},
    onCloseDuplicateTabs: () -> Unit = {},
    onSetAutoRefresh: (tabId: String, seconds: Int, enabled: Boolean) -> Unit = { _, _, _ -> },
    onToggleSplitView: () -> Unit = {},
    onOpenTabInSplitView: (String) -> Unit = {},
    onOpenCommandPalette: () -> Unit = {},
    onToggleDistractionFreeMode: () -> Unit = {},
    content: @Composable () -> Unit
) {
    var omniboxText by rememberSaveable(activeTab.id) { mutableStateOf(activeTab.url) }
    var omniboxFocused by remember { mutableStateOf(false) }
    var showDesktopVaultMenu by remember { mutableStateOf(false) }
    var showRightPanel by rememberSaveable { mutableStateOf(true) }
    var selectedRightPanelTab by rememberSaveable { mutableStateOf(DesktopPanelTab.WORKSPACES) }
    var pendingGroupTabId by remember { mutableStateOf<String?>(null) }
    var pendingRenameTab by remember { mutableStateOf<BrowserTab?>(null) }
    var pendingAutoRefreshTab by remember { mutableStateOf<BrowserTab?>(null) }
    val omniboxFocusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val speedState by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()
    val vpnState by VpnManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(focusAddressBarNonce) {
        if (focusAddressBarNonce > 0) {
            runCatching { omniboxFocusRequester.requestFocus() }
        }
    }

    if (showDesktopMenu) {
        DisposableEffect(context) {
            NetworkSpeedTestEngine.startLiveObserving(context)
            onDispose {
                NetworkSpeedTestEngine.stopLiveObserving()
            }
        }
    }

    val avatarInitials by remember(uiState.userDisplayName) {
        derivedStateOf {
            uiState.userDisplayName
                .split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { "VB" }
        }
    }
    val pinnedBookmarks by remember(uiState.bookmarks) {
        derivedStateOf { uiState.bookmarks.take(10) }
    }

    LaunchedEffect(activeTab.id, activeTab.url) {
        if (!omniboxFocused) {
            omniboxText = activeTab.url
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        val windowWidth = maxWidth
        val showExtendedToolbar = windowWidth >= 900.dp
        val isVaultLocked = uiState.isVaultPinEnabled && !uiState.isVaultUnlocked
        val matchingDesktopCredentials by remember(uiState.savedPasswords, activeTab.url, isVaultLocked) {
            derivedStateOf {
                if (activeTab.isIncognito || isVaultLocked) emptyList()
                else uiState.matchingPasswordsFor(activeTab.url)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(if (isDistractionFreeMode) 0.dp else 14.dp))
                .border(
                    width = if (isDistractionFreeMode) 0.dp else 1.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(if (isDistractionFreeMode) 0.dp else 14.dp)
                )
                .background(MaterialTheme.colorScheme.background)
        ) {
            AnimatedVisibility(visible = !isDistractionFreeMode) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 1. Floorp-style Workspaces + Chromium-style Tab Strip
                    DesktopTabStrip(
                        tabs = tabs,
                        activeTabId = activeTab.id,
                        isIncognitoActive = isIncognito,
                        showBrandText = windowWidth >= 860.dp,
                        density = uiState.settings.tabStripDensity,
                        workspaces = workspaces,
                        activeWorkspaceId = activeWorkspaceId,
                        tabGroups = tabGroups,
                        canReopenClosed = canReopenClosedTab,
                        onOpenSidebar = onOpenSidebar,
                        onSelectWorkspace = onSelectWorkspace,
                        onSelectTab = onSelectTab,
                        onCloseTab = onCloseTab,
                        onNewTab = { onNewTab(false) },
                        onNewIncognitoTab = { onNewTab(true) },
                        onDuplicateTab = onDuplicateTab,
                        onTogglePinTab = onTogglePinTab,
                        onUnloadTab = onUnloadTab,
                        onReloadTab = { onReload() },
                        onReopenClosed = onReopenClosedTab,
                        onOpenInSplitView = onOpenTabInSplitView,
                        onMoveToWorkspace = onMoveTabToWorkspace,
                        onAssignToGroup = onAssignTabToGroup,
                        onRequestNewGroup = { pendingGroupTabId = it },
                        onCloseLeft = onCloseTabsToLeft,
                        onCloseRight = onCloseTabsToRight,
                        onCloseOthers = onCloseOtherTabs,
                        onCloseGroup = onCloseTabsInGroup,
                        onNewTabToRight = onNewTabToRight,
                        onToggleMute = onToggleMuteTab,
                        onRequestRenameTab = { pendingRenameTab = it },
                        onBookmarkTab = onBookmarkTab,
                        onOpenExternal = onOpenTabExternal,
                        onAskAi = onAskAiForTab,
                        onMoveLeft = onMoveTabLeft,
                        onMoveRight = onMoveTabRight,
                        onCloseDuplicates = onCloseDuplicateTabs,
                        onRequestAutoRefresh = { pendingAutoRefreshTab = it }
                    )

            // 2. Responsive Navigation & Pill Omnibox Toolbar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    val isDesktopPageLoading = activeTab.isLoading && activeTab.url.startsWith("http", ignoreCase = true)
                    IconButton(
                        onClick = onBack,
                        enabled = canGoBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("desktop_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = onForward,
                        enabled = canGoForward,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("desktop_forward_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = if (isDesktopPageLoading) onStopLoading else onReload,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("desktop_reload_button")
                    ) {
                        Icon(
                            imageVector = if (isDesktopPageLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                            contentDescription = if (isDesktopPageLoading) "Stop loading" else "Reload",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (showExtendedToolbar) {
                        IconButton(
                            onClick = onHome,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("desktop_home_button")
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = "Home", modifier = Modifier.size(20.dp))
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // Elevated Pill Omnibox
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (omniboxFocused) MaterialTheme.colorScheme.surface
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                            )
                            .border(
                                width = if (omniboxFocused) 1.5.dp else 1.dp,
                                color = if (omniboxFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 12.dp)
                    ) {
                        val isDesktopHttps = activeTab.url.startsWith("https://", ignoreCase = true)
                        val isDesktopHttp = activeTab.url.startsWith("http://", ignoreCase = true)
                        Icon(
                            imageVector = when {
                                activeTab.isIncognito -> Icons.Outlined.VisibilityOff
                                isDesktopHttps -> Icons.Filled.Lock
                                isDesktopHttp -> Icons.Outlined.LockOpen
                                else -> Icons.Filled.Shield
                            },
                            contentDescription = when {
                                activeTab.isIncognito -> "Incognito stealth session"
                                isDesktopHttps -> "Secure HTTPS connection"
                                isDesktopHttp -> "Not secure HTTP connection"
                                else -> "Internal Velto page"
                            },
                            tint = when {
                                activeTab.isIncognito -> IncognitoAccent
                                isDesktopHttps -> ShieldEmerald
                                isDesktopHttp -> WarningAmber
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ShieldEmerald.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenShieldDashboard() }
                                .testTag("desktop_shield_badge")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = "Velto Shield Dashboard",
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "${maxOf(activeTab.trackersBlocked, uiState.shieldStats.totalBlocked)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ShieldEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        ScrollableUrlTextField(
                            text = omniboxText,
                            onTextChange = { omniboxText = it },
                            syncKey = activeTab.id,
                            placeholderText = "Search or enter URL...",
                            inputTestTag = "desktop_omnibox_input",
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            imeAction = ImeAction.Go,
                            onImeAction = { onNavigateInput(omniboxText) },
                            onFocusChanged = { focused ->
                                omniboxFocused = focused
                                if (!focused && omniboxText != activeTab.url) {
                                    omniboxText = activeTab.url
                                }
                            },
                            modifier = Modifier.weight(1f).focusRequester(omniboxFocusRequester)
                        )

                        if (uiState.settings.showToolbarQr) {
                            IconButton(
                                onClick = onOpenQrScanner,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("desktop_qr_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = "Scan QR or Barcode",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (uiState.settings.showToolbarAi) {
                            IconButton(
                                onClick = onSummarizeAi,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("desktop_ai_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = "Ask Velto AI",
                                    tint = VeltoBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onToggleBookmark,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("desktop_bookmark_star")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = "Bookmark this page",
                                tint = if (isBookmarked) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // Live Velto VPN Pill Button on Desktop Toolbar (always visible in Desktop Mode)
                    val vpnConnected = vpnState.status == VpnConnectionStatus.CONNECTED
                    val vpnConnecting = vpnState.status == VpnConnectionStatus.CONNECTING
                    val vpnTint = when {
                        vpnConnected -> ShieldEmerald
                        vpnConnecting -> WarningAmber
                        else -> MaterialTheme.colorScheme.primary
                    }
                    if (uiState.settings.showToolbarVpn) {
                        Surface(
                            onClick = { onNavigateUrl("velto://vpn") },
                            shape = RoundedCornerShape(18.dp),
                            color = vpnTint.copy(alpha = if (vpnConnected || vpnConnecting) 0.16f else 0.10f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = vpnTint.copy(alpha = if (vpnConnected || vpnConnecting) 0.65f else 0.40f)
                            ),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("desktop_vpn_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = if (windowWidth >= 600.dp) 10.dp else 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.EnhancedEncryption,
                                    contentDescription = if (vpnConnected) {
                                        "Velto VPN Connected to ${vpnState.selectedCountry.countryName}"
                                    } else {
                                        "Open Velto VPN"
                                    },
                                    tint = vpnTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (windowWidth >= 560.dp || vpnConnected || vpnConnecting) {
                                    Text(
                                        text = when {
                                            vpnConnected -> vpnState.selectedCountry.code
                                            vpnConnecting -> "..."
                                            else -> "VPN"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = vpnTint,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(4.dp))

                    IncognitoModeTogglePill(
                        isIncognito = isIncognito,
                        showLabel = windowWidth >= 680.dp,
                        onToggle = onToggleIncognitoMode,
                        testTag = "desktop_incognito_toggle"
                    )

                    Spacer(Modifier.width(2.dp))

                    // Encrypted Password Vault & 1-Click Autofill
                    Box {
                        IconButton(
                            onClick = { showDesktopVaultMenu = true },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("desktop_passwords_button")
                        ) {
                            Icon(
                                imageVector = if (isVaultLocked) Icons.Filled.Lock else Icons.Filled.Key,
                                contentDescription = if (isVaultLocked) "Password Vault Locked" else "Password Manager & Autofill",
                                tint = when {
                                    isVaultLocked -> WarningAmber
                                    matchingDesktopCredentials.isNotEmpty() -> ShieldEmerald
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (isVaultLocked || matchingDesktopCredentials.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isVaultLocked) WarningAmber else ShieldEmerald)
                            )
                        }
                        DropdownMenu(
                            expanded = showDesktopVaultMenu,
                            onDismissRequest = { showDesktopVaultMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isVaultLocked) "Encrypted Vault Locked" else "AES-256-GCM Vault",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isVaultLocked) Icons.Filled.Lock else Icons.Filled.Shield,
                                        contentDescription = null,
                                        tint = if (isVaultLocked) WarningAmber else ShieldEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    showDesktopVaultMenu = false
                                    onNavigateUrl("velto://passwords")
                                }
                            )
                            HorizontalDivider()
                            if (isVaultLocked) {
                                DropdownMenuItem(
                                    text = { Text("Unlock with Master PIN") },
                                    leadingIcon = { Icon(Icons.Filled.Key, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showDesktopVaultMenu = false
                                        onNavigateUrl("velto://passwords")
                                    }
                                )
                            } else if (matchingDesktopCredentials.isNotEmpty()) {
                                matchingDesktopCredentials.forEach { entry ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("Fill ${entry.username.ifBlank { entry.siteName }}")
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.Key,
                                                null,
                                                tint = ShieldEmerald,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        onClick = {
                                            showDesktopVaultMenu = false
                                            onAutofillCredential(entry)
                                        }
                                    )
                                }
                                HorizontalDivider()
                            }
                            DropdownMenuItem(
                                text = { Text("Open Password Manager") },
                                leadingIcon = { Icon(Icons.Filled.Key, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showDesktopVaultMenu = false
                                    onNavigateUrl("velto://passwords")
                                }
                            )
                        }
                    }

                    // Downloads indicator (always handy on Desktop)
                    Box(modifier = Modifier.testTag("desktop_downloads_button")) {
                        IconButton(
                            onClick = { onNavigateUrl("velto://downloads") },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Turbo Downloads",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (uiState.activeDownloadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(VeltoCyan)
                            )
                        }
                    }

                    if (showExtendedToolbar) {
                        IconButton(
                            onClick = { onNavigateUrl("velto://extensions") },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("desktop_extensions_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Extension,
                                contentDescription = "Extensions",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("desktop_theme_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.settings.isDarkMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                contentDescription = "Toggle Theme",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(2.dp))

                    // Profile avatar
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)))
                            .clickable { onNavigateUrl("velto://settings") }
                            .testTag("desktop_profile_avatar")
                    ) {
                        Text(
                            text = avatarInitials,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Command Palette (Ctrl+K)
                    IconButton(
                        onClick = onOpenCommandPalette,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("desktop_command_palette_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Command Palette (Ctrl+K)",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Split View Toggle
                    if (uiState.settings.showToolbarSplit) {
                        IconButton(
                            onClick = onToggleSplitView,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("desktop_split_view_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerticalSplit,
                                contentDescription = if (isSplitViewEnabled) "Exit Split View" else "Split View",
                                tint = if (isSplitViewEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Distraction-Free (Zen) Mode Toggle
                    if (showExtendedToolbar && uiState.settings.showToolbarZen) {
                        IconButton(
                            onClick = onToggleDistractionFreeMode,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("desktop_zen_mode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fullscreen,
                                contentDescription = "Distraction-Free Mode",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Side Panel Toggle (Velto Deck: Workspaces / Tabs / VPN / Net / AI / Bookmarks)
                    IconButton(
                        onClick = { showRightPanel = !showRightPanel },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("desktop_right_panel_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ViewSidebar,
                            contentDescription = if (showRightPanel) "Hide side panel" else "Show side panel",
                            tint = if (showRightPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // 3-line Navigation Drawer Button (aligned on right side)
                    IconButton(
                        onClick = onOpenSidebar,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("desktop_sidebar_menu_button")
                    ) {
                        Icon(Icons.Filled.Menu, contentDescription = "Open sidebar menu", modifier = Modifier.size(20.dp))
                    }

                    // 3-dot Desktop Menu
                    Box {
                        IconButton(
                            onClick = { onToggleDesktopMenu(true) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("desktop_menu_button")
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Browser Menu", modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = showDesktopMenu,
                            onDismissRequest = { onToggleDesktopMenu(false) }
                        ) {
                            if (!showExtendedToolbar) {
                                DropdownMenuItem(
                                    text = { Text("Home Start Page") },
                                    leadingIcon = { Icon(Icons.Filled.Home, null) },
                                    onClick = {
                                        onHome()
                                        onToggleDesktopMenu(false)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("New Tab") },
                                leadingIcon = { Icon(Icons.Filled.Add, null) },
                                onClick = { onNewTab(false) }
                            )
                            DropdownMenuItem(
                                text = { Text("New Incognito Window") },
                                leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
                                onClick = { onNewTab(true) }
                            )
                            if (canReopenClosedTab) {
                                DropdownMenuItem(
                                    text = { Text("Reopen Closed Tab") },
                                    leadingIcon = { Icon(Icons.Filled.Restore, null) },
                                    onClick = {
                                        onReopenClosedTab()
                                        onToggleDesktopMenu(false)
                                    }
                                )
                            }
                            HorizontalDivider()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Zoom", style = MaterialTheme.typography.bodyMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onAdjustZoom(-10) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Filled.Remove, "Zoom Out", modifier = Modifier.size(17.dp))
                                    }
                                    Text(
                                        text = "${uiState.settings.zoomPercent}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier
                                            .clickable { onResetZoom() }
                                            .padding(horizontal = 6.dp)
                                    )
                                    IconButton(
                                        onClick = { onAdjustZoom(10) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Filled.Add, "Zoom In", modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Desktop Site") },
                                leadingIcon = { Icon(Icons.Filled.DesktopWindows, null) },
                                trailingIcon = if (uiState.settings.isDesktopSite) {
                                    { Icon(Icons.Filled.Check, null, tint = ShieldEmerald) }
                                } else null,
                                onClick = {
                                    onToggleDesktopSite()
                                    onToggleDesktopMenu(false)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Find in Page") },
                                leadingIcon = { Icon(Icons.Outlined.FindInPage, null) },
                                onClick = {
                                    onFindInPage()
                                    onToggleDesktopMenu(false)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Print / Save PDF") },
                                leadingIcon = { Icon(Icons.Filled.Print, null) },
                                onClick = {
                                    onPrintOrPdf()
                                    onToggleDesktopMenu(false)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (uiState.settings.showBookmarksBar) "Hide Bookmarks Bar" else "Show Bookmarks Bar") },
                                leadingIcon = { Icon(Icons.Filled.Bookmark, null) },
                                onClick = {
                                    onToggleBookmarksBar()
                                    onToggleDesktopMenu(false)
                                }
                            )
                            if (!showExtendedToolbar) {
                                DropdownMenuItem(
                                    text = { Text(if (uiState.settings.isDarkMode) "Switch to Light Mode" else "Switch to Dark Mode") },
                                    leadingIcon = {
                                        Icon(
                                            if (uiState.settings.isDarkMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                            null
                                        )
                                    },
                                    onClick = {
                                        onToggleTheme()
                                        onToggleDesktopMenu(false)
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Password Manager") },
                                leadingIcon = { Icon(Icons.Filled.Key, null) },
                                onClick = { onNavigateUrl("velto://passwords") }
                            )
                            DropdownMenuItem(
                                text = { Text("Bookmarks Manager") },
                                leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, null) },
                                onClick = { onNavigateUrl("velto://bookmarks") }
                            )
                            DropdownMenuItem(
                                text = { Text("History") },
                                leadingIcon = { Icon(Icons.Outlined.History, null) },
                                onClick = { onNavigateUrl("velto://history") }
                            )
                            DropdownMenuItem(
                                text = { Text("Downloads") },
                                leadingIcon = { Icon(Icons.Filled.Download, null) },
                                onClick = { onNavigateUrl("velto://downloads") }
                            )
                            DropdownMenuItem(
                                text = { Text("Extensions") },
                                leadingIcon = { Icon(Icons.Filled.Extension, null) },
                                onClick = { onNavigateUrl("velto://extensions") }
                            )
                            if (uiState.fakeFillEnabled && activeTab.url.startsWith("http", ignoreCase = true)) {
                                DropdownMenuItem(
                                    text = { Text("Fake Fill All Forms") },
                                    leadingIcon = { Icon(Icons.Filled.DynamicForm, null, tint = VeltoBlue) },
                                    onClick = {
                                        onToggleDesktopMenu(false)
                                        onRunFakeFill()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    val vpnSubtitle = when (vpnState.status) {
                                        VpnConnectionStatus.CONNECTED -> "Connected · ${vpnState.selectedCountry.countryName}"
                                        VpnConnectionStatus.CONNECTING -> "Connecting..."
                                        VpnConnectionStatus.DISCONNECTED -> "Disconnected · Tap to protect"
                                    }
                                    Column {
                                        Text("Velto VPN & IP")
                                        Text(
                                            text = vpnSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (vpnState.status == VpnConnectionStatus.CONNECTED) ShieldEmerald
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.EnhancedEncryption,
                                        null,
                                        tint = when (vpnState.status) {
                                            VpnConnectionStatus.CONNECTED -> ShieldEmerald
                                            VpnConnectionStatus.CONNECTING -> WarningAmber
                                            VpnConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onNavigateUrl("velto://vpn")
                                },
                                modifier = Modifier.testTag("desktop_menu_vpn_item")
                            )
                            DropdownMenuItem(
                                text = {
                                    val dl = when {
                                        speedState.phase == SpeedTestPhase.DOWNLOAD -> "${NetworkSpeedTestEngine.formatMbps(speedState.liveSpeedMbps)} Mbps"
                                        speedState.downloadMbps != null -> "${NetworkSpeedTestEngine.formatMbps(speedState.downloadMbps)} Mbps"
                                        else -> "Tap to test"
                                    }
                                    val up = speedState.uploadMbps?.let { "${NetworkSpeedTestEngine.formatMbps(it)} ↑" } ?: ""
                                    val ping = speedState.pingMs?.let { "${it}ms" } ?: "—"
                                    Column {
                                        Text("Network Speed Test ($ping · $dl)")
                                        Text(
                                            text = "${speedState.networkTypeLabel} · ${speedState.publicIp} · ${speedState.deviceName} $up".trim(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Filled.Speed, null, tint = ShieldEmerald) },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onNavigateUrl("velto://speedtest")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Velto Shield (${uiState.shieldStats.totalBlocked} blocked)") },
                                leadingIcon = { Icon(Icons.Filled.Shield, null, tint = ShieldEmerald) },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onOpenShieldDashboard()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Command Palette (Ctrl+K)") },
                                leadingIcon = { Icon(Icons.Filled.Search, null) },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onOpenCommandPalette()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isSplitViewEnabled) "Exit Split View" else "Split View") },
                                leadingIcon = { Icon(Icons.Filled.VerticalSplit, null) },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onToggleSplitView()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Distraction-Free Mode") },
                                leadingIcon = { Icon(Icons.Filled.Fullscreen, null) },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onToggleDistractionFreeMode()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = {
                                    onToggleDesktopMenu(false)
                                    onNavigateUrl("velto://settings")
                                }
                            )
                        }
                    }
                }
            }

            // 3. Optional Bookmarks Bar
            if (uiState.settings.showBookmarksBar && pinnedBookmarks.isNotEmpty()) {
                DesktopBookmarksBar(
                    bookmarks = pinnedBookmarks,
                    onOpenBookmark = onNavigateUrl
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))

            IncognitoPrivacyIndicatorBanner(
                visible = isIncognito,
                incognitoTabCount = incognitoTabCount,
                onExitAndClear = onExitIncognitoAndClear
            )
                }
            }

            // 4. Page Viewport + Collapsible Side Utility Panel (Left or Right per settings)
            val panelOnLeft = uiState.settings.sidebarPosition == SidebarPosition.LEFT
            val sidePanelComposable: @Composable () -> Unit = {
                AnimatedVisibility(
                    visible = !isDistractionFreeMode && showRightPanel && windowWidth >= 680.dp,
                    enter = expandHorizontally(expandFrom = if (panelOnLeft) Alignment.Start else Alignment.End) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = if (panelOnLeft) Alignment.Start else Alignment.End) + fadeOut()
                ) {
                    DesktopRightSidePanel(
                        selectedTab = selectedRightPanelTab,
                        onSelectTab = { selectedRightPanelTab = it },
                        onClosePanel = { showRightPanel = false },
                        onNavigateUrl = onNavigateUrl,
                        onSummarizeAi = onSummarizeAi,
                        onAskVeltoAi = onAskVeltoAi,
                        onOpenShieldDashboard = onOpenShieldDashboard,
                        bookmarks = uiState.bookmarks,
                        shieldStats = uiState.shieldStats,
                        workspaces = workspaces,
                        activeWorkspaceId = activeWorkspaceId,
                        tabs = tabs,
                        activeTabId = activeTab.id,
                        tabGroups = tabGroups,
                        panelWidth = uiState.settings.sidebarWidthDp.dp,
                        onSelectWorkspace = onSelectWorkspace,
                        onCreateWorkspace = onCreateWorkspace,
                        onRenameWorkspace = onRenameWorkspace,
                        onReorderWorkspace = onReorderWorkspace,
                        onDeleteWorkspace = onDeleteWorkspace,
                        onRenameTabGroup = onRenameTabGroup,
                        onToggleTabGroupCollapsed = onToggleTabGroupCollapsed,
                        onDeleteTabGroup = onDeleteTabGroup,
                        onSelectBrowserTab = onSelectTab,
                        onCloseBrowserTab = onCloseTab,
                        onTogglePinTab = onTogglePinTab,
                        onUnloadTab = onUnloadTab,
                        onOpenInSplitView = onOpenTabInSplitView,
                        onNewTabInWorkspace = { onNewTab(false) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (panelOnLeft) sidePanelComposable()
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        content()
                    }
                    if (!panelOnLeft) sidePanelComposable()
                }

                if (isDistractionFreeMode) {
                    Surface(
                        onClick = onToggleDistractionFreeMode,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(14.dp)
                            .testTag("exit_zen_mode_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FullscreenExit,
                                contentDescription = "Exit distraction-free mode",
                                tint = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Exit Zen Mode",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.inverseOnSurface
                            )
                        }
                    }
                }
            }
        }
    }

    pendingGroupTabId?.let { targetTabId ->
        CreateTabGroupDialog(
            onDismiss = { pendingGroupTabId = null },
            onCreate = { name, colorHex ->
                onCreateTabGroup(name, colorHex, targetTabId)
                pendingGroupTabId = null
            }
        )
    }

    pendingRenameTab?.let { target ->
        RenameTabDialog(
            initialLabel = target.customLabel.orEmpty(),
            fallbackTitle = target.title,
            onDismiss = { pendingRenameTab = null },
            onSave = { label ->
                onRenameTab(target.id, label)
                pendingRenameTab = null
            }
        )
    }

    pendingAutoRefreshTab?.let { target ->
        AutoRefreshDialog(
            currentSeconds = target.autoRefreshSeconds,
            currentlyEnabled = target.autoRefreshEnabled,
            onDismiss = { pendingAutoRefreshTab = null },
            onApply = { seconds, enabled ->
                onSetAutoRefresh(target.id, seconds, enabled)
                pendingAutoRefreshTab = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopTabStrip(
    tabs: List<BrowserTab>,
    activeTabId: String,
    isIncognitoActive: Boolean,
    showBrandText: Boolean,
    density: TabStripDensity,
    workspaces: List<BrowserWorkspace>,
    activeWorkspaceId: String,
    tabGroups: List<TabGroup>,
    canReopenClosed: Boolean,
    onOpenSidebar: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onDuplicateTab: (String) -> Unit,
    onTogglePinTab: (String) -> Unit,
    onUnloadTab: (String) -> Unit,
    onReloadTab: () -> Unit,
    onReopenClosed: () -> Unit,
    onOpenInSplitView: (String) -> Unit,
    onMoveToWorkspace: (tabId: String, workspaceId: String) -> Unit,
    onAssignToGroup: (tabId: String, groupId: String?) -> Unit,
    onRequestNewGroup: (String) -> Unit,
    onCloseLeft: (String) -> Unit,
    onCloseRight: (String) -> Unit,
    onCloseOthers: (String) -> Unit,
    onCloseGroup: (String) -> Unit,
    onNewTabToRight: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onRequestRenameTab: (BrowserTab) -> Unit,
    onBookmarkTab: (BrowserTab) -> Unit,
    onOpenExternal: (String) -> Unit,
    onAskAi: (BrowserTab) -> Unit,
    onMoveLeft: (String) -> Unit,
    onMoveRight: (String) -> Unit,
    onCloseDuplicates: () -> Unit,
    onRequestAutoRefresh: (BrowserTab) -> Unit
) {
    val listState = rememberLazyListState()
    val activeIndex by remember(tabs, activeTabId) {
        derivedStateOf { tabs.indexOfFirst { it.id == activeTabId } }
    }
    val tabHeight = if (density == TabStripDensity.COMPACT) 30.dp else 38.dp
    val tabMaxWidth = if (density == TabStripDensity.COMPACT) 168.dp else 220.dp

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 0.dp)
    ) {
        // Brand badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenSidebar)
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            VeltoCompassLogo(size = 18.dp)
            if (showBrandText) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Velto",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Compact Workspace Switcher Pill
        if (workspaces.size > 1 && showBrandText) {
            Spacer(Modifier.width(4.dp))
            var wsMenuOpen by remember { mutableStateOf(false) }
            val currentWs = workspaces.firstOrNull { it.id == activeWorkspaceId } ?: workspaces.first()
            Box {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(currentWs.colorHex).copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color(currentWs.colorHex).copy(alpha = 0.5f)),
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { wsMenuOpen = true }
                        .testTag("desktop_workspace_switcher")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(currentWs.colorHex))
                        )
                        Text(
                            text = currentWs.name,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
                DropdownMenu(
                    expanded = wsMenuOpen,
                    onDismissRequest = { wsMenuOpen = false }
                ) {
                    workspaces.forEach { ws ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = ws.name + if (ws.id == activeWorkspaceId) " ✓" else "",
                                    fontWeight = if (ws.id == activeWorkspaceId) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(ws.colorHex))
                                )
                            },
                            onClick = {
                                wsMenuOpen = false
                                onSelectWorkspace(ws.id)
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        // Open Tabs Row
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.weight(1f)
        ) {
            items(
                items = tabs,
                key = { it.id },
                contentType = { "desktop_tab" }
            ) { tab ->
                val isSelected by remember(activeTabId, tab.id) {
                    derivedStateOf { tab.id == activeTabId }
                }
                val grp = remember(tab.groupId, tabGroups) {
                    tabGroups.firstOrNull { it.id == tab.groupId }
                }
                var tabMenuOpen by remember { mutableStateOf(false) }
                val selectAction = remember(tab.id, onSelectTab) { { onSelectTab(tab.id) } }
                val closeAction = remember(tab.id, onCloseTab) { { onCloseTab(tab.id) } }
                val tabShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                Box {
                    Surface(
                        shape = tabShape,
                        color = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.42f),
                        border = when {
                            grp != null -> BorderStroke(1.dp, Color(grp.colorHex).copy(alpha = 0.75f))
                            isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            else -> null
                        },
                        modifier = Modifier
                            .widthIn(min = if (tab.isPinned) 52.dp else 112.dp, max = if (tab.isPinned) 88.dp else tabMaxWidth)
                            .height(tabHeight)
                            .clip(tabShape)
                            .combinedClickable(
                                onClick = selectAction,
                                onLongClick = { tabMenuOpen = true }
                            )
                            .testTag("desktop_tab_${tab.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 6.dp)
                        ) {
                            when {
                                tab.isPinned -> Icon(
                                    Icons.Filled.PushPin,
                                    contentDescription = "Pinned tab",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                tab.isUnloaded -> Icon(
                                    Icons.Filled.Bedtime,
                                    contentDescription = "Sleeping tab",
                                    tint = WarningAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                                tab.isIncognito -> Icon(
                                    Icons.Outlined.VisibilityOff,
                                    contentDescription = "Incognito",
                                    tint = IncognitoAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                else -> VeltoCompassLogo(size = 13.dp)
                            }
                            if (!tab.isPinned) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = tab.customLabel?.takeIf { it.isNotBlank() } ?: tab.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (tab.isUnloaded) MaterialTheme.colorScheme.onSurfaceVariant else if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (tab.isMuted) {
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.VolumeOff,
                                        contentDescription = "Muted",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                if (tab.autoRefreshEnabled && tab.autoRefreshSeconds > 0) {
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.Filled.Timer,
                                        contentDescription = "Auto-refresh ${tab.autoRefreshSeconds}s",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = closeAction)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close tab",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }

                    TabContextMenu(
                        expanded = tabMenuOpen,
                        tab = tab,
                        workspaces = workspaces,
                        groups = tabGroups,
                        canReopenClosed = canReopenClosed,
                        onDismiss = { tabMenuOpen = false },
                        onNewTab = onNewTab,
                        onDuplicate = { onDuplicateTab(tab.id) },
                        onTogglePin = { onTogglePinTab(tab.id) },
                        onOpenInSplitView = { onOpenInSplitView(tab.id) },
                        onUnloadTab = { onUnloadTab(tab.id) },
                        onReload = onReloadTab,
                        onReopenClosed = onReopenClosed,
                        onMoveToWorkspace = { wsId -> onMoveToWorkspace(tab.id, wsId) },
                        onAssignToGroup = { grpId -> onAssignToGroup(tab.id, grpId) },
                        onRequestNewGroup = { onRequestNewGroup(tab.id) },
                        onCloseTab = { onCloseTab(tab.id) },
                        onCloseLeft = { onCloseLeft(tab.id) },
                        onCloseRight = { onCloseRight(tab.id) },
                        onCloseOthers = { onCloseOthers(tab.id) },
                        onCloseGroup = onCloseGroup,
                        onNewTabToRight = { onNewTabToRight(tab.id) },
                        onToggleMute = { onToggleMute(tab.id) },
                        onRenameTab = { onRequestRenameTab(tab) },
                        onBookmarkTab = { onBookmarkTab(tab) },
                        onOpenExternal = if (tab.url.startsWith("http", true)) { { onOpenExternal(tab.url) } } else null,
                        onAskAi = { onAskAi(tab) },
                        onMoveLeft = { onMoveLeft(tab.id) },
                        onMoveRight = { onMoveRight(tab.id) },
                        onCloseDuplicates = onCloseDuplicates,
                        onConfigureAutoRefresh = { onRequestAutoRefresh(tab) }
                    )
                }
            }

            item(key = "desktop_new_tab_btn", contentType = "new_tab_button") {
                IconButton(
                    onClick = onNewTab,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("desktop_new_tab_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "New Tab", modifier = Modifier.size(18.dp))
                }
            }
        }

        IconButton(
            onClick = onNewIncognitoTab,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (isIncognitoActive) IncognitoAccent.copy(alpha = 0.22f) else Color.Transparent)
                .testTag("desktop_tabstrip_incognito_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = "New Incognito Tab",
                tint = if (isIncognitoActive) IncognitoAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun DesktopBookmarksBar(
    bookmarks: List<BookmarkItem>,
    onOpenBookmark: (String) -> Unit
) {
    LazyRow(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        items(
            items = bookmarks,
            key = { it.id },
            contentType = { "bookmark_bar_pill" }
        ) { bm ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenBookmark(bm.url) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = bm.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
