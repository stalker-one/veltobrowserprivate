package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BookmarkItem
import com.example.model.BrowserTab
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState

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
    onHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDesktopMenu: (Boolean) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onResetZoom: () -> Unit,
    onToggleBookmarksBar: () -> Unit,
    onFindInPage: () -> Unit,
    onPrintOrPdf: () -> Unit,
    onSummarizeAi: () -> Unit,
    content: @Composable () -> Unit
) {
    var omniboxText by rememberSaveable(activeTab.id, activeTab.url) { mutableStateOf(activeTab.url) }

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
        derivedStateOf { uiState.bookmarks.take(7) }
    }

    LaunchedEffect(activeTab.url) {
        omniboxText = activeTab.url
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. Desktop Tab Strip + Window Dots
        DesktopTabStrip(
            tabs = tabs,
            activeTabId = activeTab.id,
            onSelectTab = onSelectTab,
            onCloseTab = onCloseTab,
            onNewTab = { onNewTab(false) }
        )

        // 2. Desktop Navigation & Omnibox Toolbar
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
                IconButton(
                    onClick = onOpenSidebar,
                    modifier = Modifier.size(38.dp).testTag("desktop_sidebar_menu_button")
                ) {
                    Icon(Icons.Filled.Menu, contentDescription = "Open sidebar menu", modifier = Modifier.size(19.dp))
                }
                IconButton(
                    onClick = onBack,
                    enabled = canGoBack,
                    modifier = Modifier.size(38.dp).testTag("desktop_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onForward,
                    enabled = canGoForward,
                    modifier = Modifier.size(38.dp).testTag("desktop_forward_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onReload,
                    modifier = Modifier.size(38.dp).testTag("desktop_reload_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reload", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onHome,
                    modifier = Modifier.size(38.dp).testTag("desktop_home_button")
                ) {
                    Icon(Icons.Filled.Home, contentDescription = "Home", modifier = Modifier.size(18.dp))
                }

                Spacer(Modifier.width(6.dp))

                // Desktop Omnibox with Velto Shield badge & Bookmark star
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = if (activeTab.isIncognito) Icons.Outlined.VisibilityOff else Icons.Filled.Lock,
                        contentDescription = "Connection security",
                        tint = if (activeTab.isIncognito) IncognitoAccent else ShieldEmerald,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))

                    // Velto Shield Counter Badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ShieldEmerald.copy(alpha = 0.14f))
                            .clickable { onNavigateUrl("velto://settings") }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("desktop_shield_badge")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Velto Shield",
                            tint = ShieldEmerald,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${activeTab.trackersBlocked}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShieldEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    BasicTextField(
                        value = omniboxText,
                        onValueChange = { omniboxText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onNavigateInput(omniboxText) }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("desktop_omnibox_input")
                    )

                    IconButton(
                        onClick = onSummarizeAi,
                        modifier = Modifier.size(28.dp).testTag("desktop_ai_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Ask Velto AI",
                            tint = VeltoBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.size(28.dp).testTag("desktop_bookmark_star")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Bookmark this page",
                            tint = if (isBookmarked) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                // Downloads indicator
                Box(modifier = Modifier.testTag("desktop_downloads_button")) {
                    IconButton(
                        onClick = { onNavigateUrl("velto://downloads") },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Turbo Downloads",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (uiState.activeDownloadCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(VeltoCyan)
                        )
                    }
                }

                // Extensions button
                IconButton(
                    onClick = { onNavigateUrl("velto://extensions") },
                    modifier = Modifier.size(38.dp).testTag("desktop_extensions_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Extension,
                        contentDescription = "Extensions",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Theme toggle
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.size(38.dp).testTag("desktop_theme_button")
                ) {
                    Icon(
                        imageVector = if (uiState.settings.isDarkMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Toggle Theme",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Profile avatar
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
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

                // 3-dot Desktop Menu with Zoom controls
                Box {
                    IconButton(
                        onClick = { onToggleDesktopMenu(true) },
                        modifier = Modifier.size(38.dp).testTag("desktop_menu_button")
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Browser Menu", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = showDesktopMenu,
                        onDismissRequest = { onToggleDesktopMenu(false) }
                    ) {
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
                        // Zoom Controls Row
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
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Remove, "Zoom Out", modifier = Modifier.size(16.dp))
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
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Add, "Zoom In", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        HorizontalDivider()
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
                        DropdownMenuItem(
                            text = { Text("Network Speed Test") },
                            leadingIcon = { Icon(Icons.Filled.Speed, null) },
                            onClick = { onNavigateUrl("velto://speedtest") }
                        )
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                            onClick = { onNavigateUrl("velto://settings") }
                        )
                    }
                }
            }
        }

        // 3. Optional Bookmarks Bar (hidden when empty)
        if (uiState.settings.showBookmarksBar && pinnedBookmarks.isNotEmpty()) {
            DesktopBookmarksBar(
                bookmarks = pinnedBookmarks,
                onOpenBookmark = onNavigateUrl
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))

        // 4. Page Viewport
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun DesktopTabStrip(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit
) {
    val listState = rememberLazyListState()
    val activeIndex by remember(tabs, activeTabId) {
        derivedStateOf { tabs.indexOfFirst { it.id == activeTabId } }
    }

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Window Control Dots
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFEF4444)))
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFF59E0B)))
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF10B981)))
        }

        Spacer(Modifier.width(12.dp))

        // Open Tabs Row
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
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
                val selectAction = remember(tab.id, onSelectTab) { { onSelectTab(tab.id) } }
                val closeAction = remember(tab.id, onCloseTab) { { onCloseTab(tab.id) } }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(min = 110.dp, max = 180.dp)
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 6.dp, bottomEnd = 6.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.surface
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.outline else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = selectAction)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("desktop_tab_${tab.id}")
                ) {
                    if (tab.isIncognito) {
                        Icon(
                            Icons.Outlined.VisibilityOff,
                            contentDescription = "Incognito",
                            tint = IncognitoAccent,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        VeltoCompassLogo(size = 13.dp)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close tab",
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .clickable(onClick = closeAction)
                    )
                }
            }

            item(key = "desktop_new_tab_btn", contentType = "new_tab_button") {
                IconButton(
                    onClick = onNewTab,
                    modifier = Modifier.size(30.dp).testTag("desktop_new_tab_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "New Tab", modifier = Modifier.size(16.dp))
                }
            }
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenBookmark(bm.url) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = bm.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
