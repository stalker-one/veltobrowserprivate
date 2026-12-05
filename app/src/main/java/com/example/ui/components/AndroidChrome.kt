package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import com.example.browser.rememberVoiceSearchController
import com.example.model.BrowserTab
import com.example.ui.theme.DangerRose
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState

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
    onToggleNightMode: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleBottomAddressBar: () -> Unit,
    onAskVeltoAi: (String) -> Unit,
    onSummarizePage: () -> Unit,
    onShowToast: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isBottomAddress = uiState.settings.isBottomAddressBar
    var autoStartVoice by rememberSaveable { mutableStateOf(false) }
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
            if (!isBottomAddress) {
                AndroidAddressBar(
                    url = activeTab.url,
                    isIncognito = activeTab.isIncognito,
                    trackersBlocked = activeTab.trackersBlocked,
                    isBookmarked = isBookmarked,
                    applyStatusBarInsets = true,
                    showSidebarButton = true,
                    onOpenSidebar = onOpenSidebar,
                    onTapOmnibox = {
                        autoStartVoice = false
                        onOpenSearchOverlay(true)
                    },
                    onTapVoiceSearch = {
                        autoStartVoice = true
                        onOpenSearchOverlay(true)
                    },
                    onToggleBookmark = onToggleBookmark,
                    onReload = onReload
                )
            } else {
                AndroidTopSidebarHeader(
                    isIncognito = activeTab.isIncognito,
                    trackersBlocked = activeTab.trackersBlocked,
                    onOpenSidebar = onOpenSidebar,
                    onReload = onReload
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                content()
            }

            if (isBottomAddress) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                AndroidAddressBar(
                    url = activeTab.url,
                    isIncognito = activeTab.isIncognito,
                    trackersBlocked = activeTab.trackersBlocked,
                    isBookmarked = isBookmarked,
                    applyStatusBarInsets = false,
                    showSidebarButton = false,
                    onOpenSidebar = onOpenSidebar,
                    onTapOmnibox = {
                        autoStartVoice = false
                        onOpenSearchOverlay(true)
                    },
                    onTapVoiceSearch = {
                        autoStartVoice = true
                        onOpenSearchOverlay(true)
                    },
                    onToggleBookmark = onToggleBookmark,
                    onReload = onReload
                )
            }

            AndroidBottomNavBar(
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                tabCount = tabCount,
                isIncognito = activeTab.isIncognito,
                isStartPage = isStartPage,
                isTabsPage = isTabsPage,
                onBack = onBack,
                onForward = onForward,
                onHome = onHome,
                onOpenTabs = remember(onNavigateUrl) { { onNavigateUrl("velto://tabs") } },
                onOpenMenu = remember(onOpenBottomMenu) { { onOpenBottomMenu(true) } }
            )
        }

        AnimatedVisibility(
            visible = showSearchOverlay,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            TapToSearchOverlay(
                initialQuery = if (activeTab.url.startsWith("velto://")) "" else activeTab.url,
                uiState = uiState,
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
            onDismiss = { onOpenBottomMenu(false) },
            onNewTab = { onNewTab(false) },
            onNewIncognito = { onNewTab(true) },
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
                onOpenSearchOverlay(true)
                onShowToast("Type keyword to search page or web")
            },
            onSummarizeAi = {
                onOpenBottomMenu(false)
                onSummarizePage()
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
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(ShieldEmerald.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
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
    onOpenSidebar: () -> Unit,
    onTapOmnibox: () -> Unit,
    onTapVoiceSearch: () -> Unit,
    onToggleBookmark: () -> Unit,
    onReload: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (applyStatusBarInsets) Modifier.statusBarsPadding() else Modifier)
                .padding(start = if (showSidebarButton) 4.dp else 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = MaterialTheme.shapes.extraLarge
                    )
                    .clickable { onTapOmnibox() }
                    .padding(start = 12.dp, end = 4.dp)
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
                    text = url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                if (trackersBlocked > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ShieldEmerald.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Blocked trackers",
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
                }
                IconButton(
                    onClick = onTapVoiceSearch,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("android_address_mic_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Voice search",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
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
                    tint = if (isBookmarked) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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

    val matchingItems by remember(uiState.bookmarks, uiState.history) {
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
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search ${uiState.settings.searchEngine.label} or enter URL...") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        Row {
                            IconButton(
                                onClick = { voiceController.startVoiceSearch() },
                                modifier = Modifier.testTag("search_overlay_voice_button")
                            ) {
                                Icon(
                                    Icons.Filled.Mic,
                                    contentDescription = if (voiceController.isListening) "Stop listening" else "Voice Search",
                                    tint = if (voiceController.isListening) DangerRose else MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onOpenQrScanner,
                                modifier = Modifier.testTag("search_overlay_qr_button")
                            ) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = "QR Scanner")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onSubmit(query) }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_overlay_input")
                )
                Spacer(Modifier.width(8.dp))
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
                        text = "Instant Gemini-powered answer without tracking",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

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
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewIncognito: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onReload: () -> Unit,
    onToggleNightMode: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleBottomAddressBar: () -> Unit,
    onFindInPage: () -> Unit,
    onSummarizeAi: () -> Unit,
    onShare: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                MenuGridTile(Icons.Outlined.History, "History", Modifier.weight(1f)) {
                    onNavigateUrl("velto://history")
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
                MenuGridTile(Icons.Filled.VpnLock, "Velto VPN", Modifier.weight(1f)) {
                    onNavigateUrl("velto://vpn")
                }
                MenuGridTile(Icons.Filled.Settings, "Settings", Modifier.weight(1f)) {
                    onNavigateUrl("velto://settings")
                }
            }

            Spacer(Modifier.height(10.dp))

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onNavigateUrl("velto://speedtest") }
                    .testTag("bottom_menu_network_speed_test")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = "Network Speed Test",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Network Speed Test",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Measure Ping, Download & Upload natively",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(10.dp))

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
    onToggle: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable { onToggle() }
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}
