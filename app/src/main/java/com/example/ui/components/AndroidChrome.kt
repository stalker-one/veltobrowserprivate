package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.net.Uri
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import com.example.browser.rememberVoiceSearchController
import com.example.model.BrowserTab
import com.example.model.NetworkSpeedTestState
import com.example.model.SpeedTestPhase
import com.example.network.NetworkSpeedTestEngine
import com.example.network.SearchSuggestionsClient
import com.example.ui.theme.DangerRose
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoAccentGlow
import com.example.ui.theme.IncognitoSurfaceElevated
import com.example.ui.theme.IncognitoTextSecondary
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoIndigo
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState
import kotlinx.coroutines.delay

@Composable
fun AndroidBrowserShell(
    activeTab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    showSearchOverlay: Boolean,
    showBottomMenuSheet: Boolean,
    uiState: BrowserUiState,
    canGoBack: Boolean,
    canGoForward: Boolean,
    canReopenClosedTab: Boolean,
    onOpenSidebar: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onNavigateInput: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onReload: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenSearchOverlay: (Boolean) -> Unit,
    onOpenBottomMenu: (Boolean) -> Unit,
    onOpenQrScanner: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onReopenClosedTab: () -> Unit,
    onFindInPage: () -> Unit,
    onPrintOrPdf: () -> Unit,
    onToggleNightMode: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleBottomAddressBar: () -> Unit,
    onAskVeltoAi: (String) -> Unit,
    onSummarizePage: () -> Unit,
    onOpenShieldDashboard: () -> Unit = {},
    onRunFakeFill: () -> Unit = {},
    onOpenThemeStudio: () -> Unit = {},
    onOpenUserscripts: () -> Unit = {},
    onOpenMediaSheet: () -> Unit = {},
    onOpenPageQr: () -> Unit = {},
    onToggleReaderMode: () -> Unit = {},
    onAddHomeScreenShortcut: () -> Unit = {},
    onClearBrowsingData: () -> Unit = {},
    readerModeActive: Boolean = false,
    isIncognito: Boolean = activeTab.isIncognito,
    incognitoTabCount: Int = 0,
    onToggleIncognitoMode: () -> Unit = {},
    onExitIncognitoAndClear: () -> Unit = {},
    isDistractionFreeMode: Boolean = false,
    onOpenCommandPalette: () -> Unit = {},
    onToggleSplitView: () -> Unit = {},
    onToggleDistractionFreeMode: () -> Unit = {},
    onShowToast: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isBottomAddress = uiState.settings.isBottomAddressBar
    var autoStartVoice by rememberSaveable { mutableStateOf(false) }
    val shieldBadgeCount = maxOf(activeTab.trackersBlocked, uiState.shieldStats.totalBlocked)
    val isStartPage by remember(activeTab.url) {
        derivedStateOf { activeTab.url.equals("velto://start", ignoreCase = true) }
    }
    val isTabsPage by remember(activeTab.url) {
        derivedStateOf { activeTab.url.equals("velto://tabs", ignoreCase = true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!isDistractionFreeMode) {
                if (!isBottomAddress) {
                    AndroidAddressBar(
                        url = activeTab.url,
                        isIncognito = isIncognito,
                        trackersBlocked = shieldBadgeCount,
                        isBookmarked = isBookmarked,
                        applyStatusBarInsets = true,
                        showSidebarButton = true,
                        showIncognitoToggle = true,
                        onOpenSidebar = onOpenSidebar,
                        onOpenShieldDashboard = onOpenShieldDashboard,
                        onTapOmnibox = {
                            autoStartVoice = false
                            onOpenSearchOverlay(true)
                        },
                        onTapVoiceSearch = {
                            autoStartVoice = true
                            onOpenSearchOverlay(true)
                        },
                        onOpenQrScanner = onOpenQrScanner,
                        onToggleBookmark = onToggleBookmark,
                        onToggleIncognitoMode = onToggleIncognitoMode,
                        onReload = onReload
                    )
                } else {
                    AndroidTopSidebarHeader(
                        isIncognito = isIncognito,
                        trackersBlocked = shieldBadgeCount,
                        onOpenSidebar = onOpenSidebar,
                        onOpenShieldDashboard = onOpenShieldDashboard,
                        onToggleIncognitoMode = onToggleIncognitoMode,
                        onReload = onReload
                    )
                }

                IncognitoPrivacyIndicatorBanner(
                    visible = isIncognito,
                    incognitoTabCount = incognitoTabCount,
                    onExitAndClear = onExitIncognitoAndClear
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                content()
                if (isDistractionFreeMode) {
                    Surface(
                        onClick = onToggleDistractionFreeMode,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(12.dp)
                            .testTag("mobile_exit_zen_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Exit Zen",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.inverseOnSurface
                            )
                        }
                    }
                }
            }

            if (!isDistractionFreeMode) {
                if (isBottomAddress) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    AndroidAddressBar(
                        url = activeTab.url,
                        isIncognito = isIncognito,
                        trackersBlocked = shieldBadgeCount,
                        isBookmarked = isBookmarked,
                        applyStatusBarInsets = false,
                        showSidebarButton = false,
                        showIncognitoToggle = false,
                        onOpenSidebar = onOpenSidebar,
                        onOpenShieldDashboard = onOpenShieldDashboard,
                        onTapOmnibox = {
                            autoStartVoice = false
                            onOpenSearchOverlay(true)
                        },
                        onTapVoiceSearch = {
                            autoStartVoice = true
                            onOpenSearchOverlay(true)
                        },
                        onOpenQrScanner = onOpenQrScanner,
                        onToggleBookmark = onToggleBookmark,
                        onToggleIncognitoMode = onToggleIncognitoMode,
                        onReload = onReload
                    )
                }

                AndroidBottomNavBar(
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    tabCount = tabCount,
                    isIncognito = isIncognito,
                    isStartPage = isStartPage,
                    isTabsPage = isTabsPage,
                    onBack = onBack,
                    onForward = onForward,
                    onHome = onHome,
                    onOpenTabs = remember(onNavigateUrl) { { onNavigateUrl("velto://tabs") } },
                    onOpenMenu = remember(onOpenBottomMenu) { { onOpenBottomMenu(true) } }
                )
            }
        }

        AnimatedVisibility(
            visible = showSearchOverlay,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            TapToSearchOverlay(
                initialQuery = if (activeTab.url.startsWith("velto://")) "" else activeTab.url,
                uiState = uiState,
                isIncognito = isIncognito,
                autoStartVoice = autoStartVoice,
                onAutoStartConsumed = { autoStartVoice = false },
                onDismiss = {
                    autoStartVoice = false
                    onOpenSearchOverlay(false)
                },
                onSubmit = onNavigateInput,
                onAskAi = onAskVeltoAi,
                onShowToast = onShowToast,
                onOpenQrScanner = {
                    autoStartVoice = false
                    onOpenSearchOverlay(false)
                    onOpenQrScanner()
                }
            )
        }
    }

    if (showBottomMenuSheet) {
        AndroidBottomSheetMenu(
            uiState = uiState,
            isIncognito = isIncognito,
            canReopenClosedTab = canReopenClosedTab,
            isWebPage = activeTab.url.startsWith("http", ignoreCase = true),
            onDismiss = { onOpenBottomMenu(false) },
            onNewTab = { onNewTab(false) },
            onNewIncognito = { onNewTab(true) },
            onToggleIncognitoMode = {
                onOpenBottomMenu(false)
                onToggleIncognitoMode()
            },
            onReopenClosedTab = {
                onOpenBottomMenu(false)
                onReopenClosedTab()
            },
            onNavigateUrl = onNavigateUrl,
            onReload = {
                onOpenBottomMenu(false)
                onReload()
            },
            onToggleNightMode = onToggleNightMode,
            onToggleDesktopSite = onToggleDesktopSite,
            onToggleBottomAddressBar = onToggleBottomAddressBar,
            onFindInPage = {
                onOpenBottomMenu(false)
                if (activeTab.url.startsWith("http", ignoreCase = true)) {
                    onFindInPage()
                } else {
                    onOpenSearchOverlay(true)
                }
            },
            onPrintOrPdf = {
                onOpenBottomMenu(false)
                onPrintOrPdf()
            },
            onSummarizeAi = {
                onOpenBottomMenu(false)
                onSummarizePage()
            },
            onRunFakeFill = {
                onOpenBottomMenu(false)
                onRunFakeFill()
            },
            onHome = {
                onOpenBottomMenu(false)
                onHome()
            },
            onOpenThemeStudio = {
                onOpenBottomMenu(false)
                onOpenThemeStudio()
            },
            onOpenUserscripts = {
                onOpenBottomMenu(false)
                onOpenUserscripts()
            },
            onOpenMediaSheet = {
                onOpenBottomMenu(false)
                onOpenMediaSheet()
            },
            onOpenPageQr = {
                onOpenBottomMenu(false)
                onOpenPageQr()
            },
            onToggleReaderMode = {
                onOpenBottomMenu(false)
                onToggleReaderMode()
            },
            readerModeActive = readerModeActive,
            onTranslatePage = {
                onOpenBottomMenu(false)
                val target = activeTab.url
                if (target.startsWith("http", ignoreCase = true)) {
                    val encoded = Uri.encode(target)
                    onNavigateUrl("https://translate.google.com/translate?sl=auto&tl=en&u=$encoded")
                } else {
                    onShowToast("Open a web page to translate")
                }
            },
            onOpenInAnotherBrowser = {
                onOpenBottomMenu(false)
                val target = activeTab.url
                if (target.startsWith("http", ignoreCase = true)) {
                    runCatching {
                        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                        }
                        context.startActivity(Intent.createChooser(viewIntent, "Open in browser"))
                    }.onFailure {
                        onShowToast("No external browser available")
                    }
                } else {
                    onShowToast("Open a web page first")
                }
            },
            onAddHomeScreenShortcut = {
                onOpenBottomMenu(false)
                onAddHomeScreenShortcut()
            },
            onClearBrowsingData = {
                onOpenBottomMenu(false)
                onClearBrowsingData()
            },
            onOpenCommandPalette = {
                onOpenBottomMenu(false)
                onOpenCommandPalette()
            },
            onToggleSplitView = {
                onOpenBottomMenu(false)
                onToggleSplitView()
            },
            onToggleDistractionFreeMode = {
                onOpenBottomMenu(false)
                onToggleDistractionFreeMode()
            },
            onShare = {
                onOpenBottomMenu(false)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                    putExtra(Intent.EXTRA_TEXT, "${activeTab.title} — ${activeTab.url}")
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share via Velto-Browser"))
            }
        )
    }
}

@Composable
private fun AndroidTopSidebarHeader(
    isIncognito: Boolean,
    trackersBlocked: Int,
    onOpenSidebar: () -> Unit,
    onOpenShieldDashboard: () -> Unit,
    onToggleIncognitoMode: () -> Unit = {},
    onReload: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            IconButton(
                onClick = onOpenSidebar,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("android_sidebar_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Menu,
                    contentDescription = "Open sidebar menu",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            VeltoCompassLogo(size = 20.dp, isIncognito = isIncognito)
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isIncognito) "Velto Incognito" else "Velto-Browser",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IncognitoModeTogglePill(
                isIncognito = isIncognito,
                showLabel = false,
                onToggle = onToggleIncognitoMode,
                testTag = "android_header_incognito_toggle"
            )
            Spacer(Modifier.width(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(ShieldEmerald.copy(alpha = 0.14f))
                    .clickable { onOpenShieldDashboard() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("android_header_shield_badge")
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = "Velto Shield",
                    tint = ShieldEmerald,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "$trackersBlocked",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShieldEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = onReload,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("android_header_reload_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Reload page",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AndroidAddressBar(
    url: String,
    isIncognito: Boolean,
    trackersBlocked: Int,
    isBookmarked: Boolean,
    applyStatusBarInsets: Boolean,
    showSidebarButton: Boolean,
    showIncognitoToggle: Boolean = true,
    onOpenSidebar: () -> Unit,
    onOpenShieldDashboard: () -> Unit,
    onTapOmnibox: () -> Unit,
    onTapVoiceSearch: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleIncognitoMode: () -> Unit = {},
    onReload: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (applyStatusBarInsets) Modifier.statusBarsPadding() else Modifier)
        ) {
            val isWideBar = maxWidth >= 460.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (showSidebarButton) 2.dp else 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp)
            ) {
                if (showSidebarButton) {
                    IconButton(
                        onClick = onOpenSidebar,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("android_sidebar_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Menu,
                            contentDescription = "Open sidebar menu",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Clean spacious URL pill: no cramped QR or Shield squeezing the site address on phones
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.extraLarge
                        )
                        .clickable { onTapOmnibox() }
                        .padding(start = 12.dp, end = if (isWideBar) 4.dp else 2.dp)
                        .testTag("android_address_bar")
                ) {
                    Icon(
                        imageVector = if (isIncognito) Icons.Outlined.VisibilityOff else Icons.Filled.Lock,
                        contentDescription = "Security status",
                        tint = if (isIncognito) IncognitoAccent else ShieldEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = url.removePrefix("https://").removePrefix("http://"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isWideBar) {
                        Spacer(Modifier.width(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ShieldEmerald.copy(alpha = 0.14f))
                                .clickable { onOpenShieldDashboard() }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                .testTag("android_address_shield_badge")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "Velto Shield Dashboard",
                                tint = ShieldEmerald,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "$trackersBlocked",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShieldEmerald,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(
                            onClick = onTapVoiceSearch,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("android_address_mic_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = "Voice search",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenQrScanner,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("android_address_qr_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = "Scan QR or Barcode",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onReload,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("android_reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload page",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("android_bookmark_button")
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Bookmark page",
                        tint = if (isBookmarked) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }

                if (showIncognitoToggle) {
                    IncognitoModeTogglePill(
                        isIncognito = isIncognito,
                        showLabel = false,
                        onToggle = onToggleIncognitoMode,
                        testTag = "android_address_incognito_toggle"
                    )
                }

                if (isWideBar) {
                    IconButton(
                        onClick = onReload,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("android_reload_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Reload page",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidBottomNavBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    isIncognito: Boolean,
    isStartPage: Boolean,
    isTabsPage: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 4.dp)
        ) {
            IconButton(
                onClick = onBack,
                enabled = canGoBack,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("android_nav_back")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }

            IconButton(
                onClick = onForward,
                enabled = canGoForward,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("android_nav_forward")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
            }

            IconButton(
                onClick = onHome,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("android_nav_home")
            ) {
                Icon(
                    Icons.Filled.Home,
                    contentDescription = "Start Page",
                    tint = if (isStartPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenTabs() }
                    .padding(10.dp)
                    .testTag("android_nav_tabs")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(23.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isTabsPage) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else Color.Transparent
                        )
                        .border(
                            width = 2.dp,
                            color = when {
                                isTabsPage -> MaterialTheme.colorScheme.primary
                                isIncognito -> IncognitoAccent
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            shape = RoundedCornerShape(6.dp)
                        )
                ) {
                    Text(
                        text = tabCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = when {
                            isTabsPage -> MaterialTheme.colorScheme.primary
                            isIncognito -> IncognitoAccent
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }

            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("android_nav_menu")
            ) {
                Icon(Icons.Filled.Menu, contentDescription = "Menu")
            }
        }
    }
}

@Composable
private fun TapToSearchOverlay(
    initialQuery: String,
    uiState: BrowserUiState,
    isIncognito: Boolean = false,
    autoStartVoice: Boolean,
    onAutoStartConsumed: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
    onAskAi: (String) -> Unit,
    onShowToast: (String) -> Unit,
    onOpenQrScanner: () -> Unit
) {
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }

    val voiceController = rememberVoiceSearchController(
        onPartialResult = { partial -> query = partial },
        onFinalResult = { spoken ->
            query = spoken
            onSubmit(spoken)
        },
        onError = { message -> onShowToast(message) }
    )

    LaunchedEffect(autoStartVoice) {
        if (autoStartVoice) {
            onAutoStartConsumed()
            voiceController.startVoiceSearch()
        }
    }

    var webSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(query, uiState.settings.searchEngine, uiState.settings.searchSuggestionsEnabled) {
        val trimmed = query.trim()
        if (!uiState.settings.searchSuggestionsEnabled || trimmed.length < 2 ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("velto://", ignoreCase = true)
        ) {
            webSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220L)
        webSuggestions = SearchSuggestionsClient.fetchSuggestions(trimmed, uiState.settings.searchEngine)
    }

    val matchingItems by remember(uiState.bookmarks, uiState.history, query) {
        derivedStateOf {
            if (query.isBlank()) {
                uiState.bookmarks.take(4).map { it.title to it.url }
            } else {
                (uiState.bookmarks.map { it.title to it.url } + uiState.history.map { it.title to it.url })
                    .distinctBy { it.second }
                    .filter {
                        it.first.contains(query, ignoreCase = true) ||
                            it.second.contains(query, ignoreCase = true)
                    }
                    .take(8)
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 14.dp, end = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        ScrollableUrlTextField(
                            text = query,
                            onTextChange = { query = it },
                            placeholderText = "Search ${uiState.settings.searchEngine.label} or enter URL...",
                            inputTestTag = "search_overlay_input",
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            imeAction = ImeAction.Go,
                            onImeAction = { onSubmit(query) },
                            modifier = Modifier.weight(1f)
                        )
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    query = ""
                                    webSuggestions = emptyList()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("search_overlay_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear URL",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { voiceController.startVoiceSearch() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_overlay_voice_button")
                        ) {
                            Icon(
                                Icons.Filled.Mic,
                                contentDescription = if (voiceController.isListening) "Stop listening" else "Voice Search",
                                tint = if (voiceController.isListening) DangerRose else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (query.isEmpty()) {
                            IconButton(
                                onClick = onOpenQrScanner,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("search_overlay_qr_button")
                            ) {
                                Icon(
                                    Icons.Filled.QrCodeScanner,
                                    contentDescription = "QR Scanner",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        voiceController.stopVoiceSearch()
                        onDismiss()
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close search")
                }
            }

            if (isIncognito) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = IncognitoSurfaceElevated,
                    border = BorderStroke(1.dp, IncognitoAccent.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("search_overlay_incognito_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VisibilityOff,
                            contentDescription = "Private search",
                            tint = IncognitoAccentGlow,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Private Search · Not saved to history",
                            style = MaterialTheme.typography.labelSmall,
                            color = IncognitoTextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (voiceController.isListening) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(DangerRose.copy(alpha = 0.12f))
                        .border(1.dp, DangerRose.copy(alpha = 0.4f), MaterialTheme.shapes.small)
                        .clickable { voiceController.stopVoiceSearch() }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("voice_listening_banner")
                ) {
                    Icon(
                        Icons.Filled.Mic,
                        contentDescription = null,
                        tint = DangerRose,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${voiceController.statusText ?: "Listening..."} · Tap to stop",
                        style = MaterialTheme.typography.labelLarge,
                        color = DangerRose,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        MaterialTheme.shapes.medium
                    )
                    .clickable {
                        voiceController.stopVoiceSearch()
                        onAskAi(query.ifBlank { "What can Velto-Browser do?" })
                    }
                    .padding(14.dp)
                    .testTag("search_overlay_ask_ai")
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (query.isBlank()) "Ask Velto AI Assistant" else "Ask Velto AI: \"$query\"",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Instant free AI answer without tracking or tokens",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            if (webSuggestions.isNotEmpty()) {
                Text(
                    text = "${uiState.settings.searchEngine.label} Suggestions",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    webSuggestions.take(5).forEach { suggestion ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                                .clickable {
                                    voiceController.stopVoiceSearch()
                                    onSubmit(suggestion)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { query = suggestion },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        Icons.Filled.NorthWest,
                                        contentDescription = "Insert suggestion",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            Text(
                text = if (query.isBlank()) "Saved Bookmarks" else "Matching History & Bookmarks",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            if (matchingItems.isEmpty()) {
                Text(
                    text = if (query.isBlank()) {
                        "No bookmarks saved yet. Type a URL or tap the mic icon to speak."
                    } else {
                        "Press Go to search ${uiState.settings.searchEngine.label} for \"$query\"."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = matchingItems,
                        key = { it.second },
                        contentType = { "search_suggestion" }
                    ) { (title, url) ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                                .clickable {
                                    voiceController.stopVoiceSearch()
                                    onSubmit(url)
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AndroidBottomSheetMenu(
    uiState: BrowserUiState,
    isIncognito: Boolean = false,
    canReopenClosedTab: Boolean,
    isWebPage: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewIncognito: () -> Unit,
    onToggleIncognitoMode: () -> Unit = {},
    onReopenClosedTab: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onReload: () -> Unit,
    onToggleNightMode: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleBottomAddressBar: () -> Unit,
    onFindInPage: () -> Unit,
    onPrintOrPdf: () -> Unit,
    onSummarizeAi: () -> Unit,
    onRunFakeFill: () -> Unit,
    onHome: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenUserscripts: () -> Unit,
    onOpenMediaSheet: () -> Unit,
    onOpenPageQr: () -> Unit,
    onToggleReaderMode: () -> Unit,
    readerModeActive: Boolean,
    onTranslatePage: () -> Unit,
    onOpenInAnotherBrowser: () -> Unit,
    onAddHomeScreenShortcut: () -> Unit,
    onClearBrowsingData: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onToggleSplitView: () -> Unit,
    onToggleDistractionFreeMode: () -> Unit,
    onShare: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val speedState by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()

    DisposableEffect(context) {
        NetworkSpeedTestEngine.startLiveObserving(context)
        onDispose {
            NetworkSpeedTestEngine.stopLiveObserving()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MenuGridTile(Icons.Filled.Add, "New Tab", Modifier.weight(1f), onNewTab)
                MenuGridTile(Icons.Outlined.VisibilityOff, "Incognito", Modifier.weight(1f), onNewIncognito)
                MenuGridTile(Icons.Filled.Bookmark, "Bookmarks", Modifier.weight(1f)) {
                    onNavigateUrl("velto://bookmarks")
                }
                MenuGridTile(Icons.Filled.Key, "Passwords", Modifier.weight(1f)) {
                    onNavigateUrl("velto://passwords")
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MenuGridTile(Icons.Filled.Download, "Downloads", Modifier.weight(1f)) {
                    onNavigateUrl("velto://downloads")
                }
                MenuGridTile(Icons.Filled.Extension, "Extensions", Modifier.weight(1f)) {
                    onNavigateUrl("velto://extensions")
                }
                MenuGridTile(Icons.Outlined.History, "History", Modifier.weight(1f)) {
                    onNavigateUrl("velto://history")
                }
                MenuGridTile(Icons.Filled.Settings, "Settings", Modifier.weight(1f)) {
                    onNavigateUrl("velto://settings")
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MenuGridTile(Icons.Filled.Home, "Home", Modifier.weight(1f), onHome)
                MenuGridTile(Icons.Filled.EnhancedEncryption, "Velto VPN", Modifier.weight(1f)) {
                    onNavigateUrl("velto://vpn")
                }
                MenuGridTile(Icons.Filled.Speed, "Speed Test", Modifier.weight(1f)) {
                    onNavigateUrl("velto://speedtest")
                }
                MenuGridTile(Icons.Filled.Palette, "Theme", Modifier.weight(1f), onOpenThemeStudio)
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MenuGridTile(Icons.Filled.Extension, "Scripts", Modifier.weight(1f), onOpenUserscripts)
                MenuGridTile(Icons.Filled.DeleteSweep, "Clear Data", Modifier.weight(1f), onClearBrowsingData)
                if (canReopenClosedTab) {
                    MenuGridTile(Icons.Filled.Restore, "Reopen Tab", Modifier.weight(1f), onReopenClosedTab)
                }
                if (isWebPage) {
                    MenuGridTile(Icons.Filled.AddToHomeScreen, "Shortcut", Modifier.weight(1f), onAddHomeScreenShortcut)
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MenuGridTile(Icons.Filled.Search, "Commands", Modifier.weight(1f), onOpenCommandPalette)
                MenuGridTile(Icons.Filled.VerticalSplit, "Split View", Modifier.weight(1f), onToggleSplitView)
                MenuGridTile(Icons.Filled.Fullscreen, "Zen Mode", Modifier.weight(1f), onToggleDistractionFreeMode)
                Spacer(Modifier.weight(1f))
            }

            if (isWebPage) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MenuGridTile(Icons.Filled.VideoLibrary, "Media", Modifier.weight(1f), onOpenMediaSheet)
                    MenuGridTile(
                        Icons.Filled.MenuBook,
                        if (readerModeActive) "Exit Read" else "Reader",
                        Modifier.weight(1f),
                        onToggleReaderMode
                    )
                    MenuGridTile(Icons.Filled.Translate, "Translate", Modifier.weight(1f), onTranslatePage)
                    MenuGridTile(Icons.Filled.QrCode2, "Page QR", Modifier.weight(1f), onOpenPageQr)
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MenuGridTile(Icons.Filled.OpenInBrowser, "External", Modifier.weight(1f), onOpenInAnotherBrowser)
                    MenuGridTile(Icons.Filled.Print, "Print / PDF", Modifier.weight(1f), onPrintOrPdf)
                    if (uiState.fakeFillEnabled) {
                        MenuGridTile(Icons.Filled.DynamicForm, "Fake Fill", Modifier.weight(1f), onRunFakeFill)
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(12.dp))

            MenuLiveSpeedTestCard(
                state = speedState,
                onStartOrStopTest = {
                    if (speedState.isRunning) NetworkSpeedTestEngine.stopTest()
                    else NetworkSpeedTestEngine.startTest(context)
                },
                onOpenFullSpeedTest = { onNavigateUrl("velto://speedtest") }
            )

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(10.dp))

            MenuToggleRow(
                icon = Icons.Outlined.VisibilityOff,
                label = "Incognito Mode",
                checked = isIncognito,
                accentColor = IncognitoAccent,
                testTag = "bottom_menu_incognito_toggle",
                onToggle = onToggleIncognitoMode
            )
            MenuToggleRow(
                icon = Icons.Outlined.DarkMode,
                label = "Night Mode",
                checked = uiState.settings.isDarkMode,
                onToggle = onToggleNightMode
            )
            MenuToggleRow(
                icon = Icons.Filled.DesktopWindows,
                label = "Desktop Site",
                checked = uiState.settings.isDesktopSite,
                onToggle = onToggleDesktopSite
            )
            MenuToggleRow(
                icon = Icons.Filled.SwapVert,
                label = "Bottom Address Bar",
                checked = uiState.settings.isBottomAddressBar,
                onToggle = onToggleBottomAddressBar
            )

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onFindInPage() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        Icon(Icons.Outlined.FindInPage, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Find in Page", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSummarizeAi() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Velto AI",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onShare() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuGridTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable { onClick() }
            .testTag("bottom_menu_${label.lowercase().replace(" ", "_")}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    testTag: String? = null,
    onToggle: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(MaterialTheme.shapes.small)
            .background(if (checked && accentColor == IncognitoAccent) IncognitoAccent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onToggle() }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (checked && accentColor == IncognitoAccent) IncognitoAccentGlow else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accentColor
            )
        )
    }
}

@Composable
private fun MenuLiveSpeedTestCard(
    state: NetworkSpeedTestState,
    onStartOrStopTest: () -> Unit,
    onOpenFullSpeedTest: () -> Unit
) {
    val downloadDisplay = when {
        state.phase == SpeedTestPhase.DOWNLOAD -> NetworkSpeedTestEngine.formatMbps(state.liveSpeedMbps)
        state.downloadMbps != null -> NetworkSpeedTestEngine.formatMbps(state.downloadMbps)
        else -> "—"
    }
    val uploadDisplay = when {
        state.phase == SpeedTestPhase.UPLOAD -> NetworkSpeedTestEngine.formatMbps(state.liveSpeedMbps)
        state.uploadMbps != null -> NetworkSpeedTestEngine.formatMbps(state.uploadMbps)
        else -> "—"
    }
    val pingDisplay = state.pingMs?.let { "$it ms" } ?: "—"

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bottom_menu_speed_test_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = "Network Speed Test",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network Speed Test",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${state.networkTypeLabel} · ${state.publicIp}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (state.isRunning) ShieldEmerald.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onStartOrStopTest() }
                        .testTag("menu_speed_test_toggle_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isRunning) "Stop speed test" else "Run speed test",
                            tint = if (state.isRunning) DangerRose else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (state.isRunning) "Stop" else "Test",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (state.isRunning) DangerRose else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (state.isRunning) {
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MenuSpeedStatChip(
                    icon = Icons.Filled.ArrowDownward,
                    label = "Download",
                    value = "$downloadDisplay Mbps",
                    tint = ShieldEmerald,
                    modifier = Modifier.weight(1f)
                )
                MenuSpeedStatChip(
                    icon = Icons.Filled.ArrowUpward,
                    label = "Upload",
                    value = "$uploadDisplay Mbps",
                    tint = VeltoIndigo,
                    modifier = Modifier.weight(1f)
                )
                MenuSpeedStatChip(
                    icon = Icons.Filled.NetworkPing,
                    label = "Ping",
                    value = pingDisplay,
                    tint = WarningAmber,
                    modifier = Modifier.weight(1f)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                MenuTelemetryLine(
                    icon = Icons.Filled.Dns,
                    label = "Server",
                    value = "${state.serverLabel} (${state.serverEdgeNode}) · ${state.serverIp}"
                )
                MenuTelemetryLine(
                    icon = Icons.Filled.Router,
                    label = "Network",
                    value = "${state.networkTypeLabel} · ${state.ispName} (${state.networkInterfaceName})"
                )
                MenuTelemetryLine(
                    icon = Icons.Filled.PhoneAndroid,
                    label = "Device",
                    value = state.deviceName.ifBlank { "Android Device" }
                )
                MenuTelemetryLine(
                    icon = Icons.Filled.Language,
                    label = "User IP",
                    value = "Public ${state.publicIp} · Local ${state.localIp}"
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Open Full Speedometer →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenFullSpeedTest() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("menu_open_full_speed_test")
                )
            }
        }
    }
}

@Composable
private fun MenuSpeedStatChip(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuTelemetryLine(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
