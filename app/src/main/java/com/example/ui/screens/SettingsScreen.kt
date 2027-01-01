package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.browser.DefaultBrowserHelper
import com.example.model.AppUpdateState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.example.model.AppearanceMode
import com.example.model.BrowserSettings
import com.example.model.FontStyle
import com.example.model.InstalledWebApp
import com.example.model.MouseGestureAction
import com.example.model.MouseGesturePattern
import com.example.model.SearchEngine
import com.example.model.SettingsSection
import com.example.model.ShortcutAction
import com.example.model.SidebarPosition
import com.example.model.StartupBehavior
import com.example.model.TabStripDensity
import com.example.model.ThemeStyle
import com.example.model.UiCornerStyle
import com.example.ui.components.KeyboardShortcutManager
import com.example.ui.components.MouseGestureManager
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.fontFamilyFor
import com.example.viewmodel.BrowserUiState
import com.example.widgets.VeltoWidgetHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: BrowserUiState,
    isDesktopMode: Boolean,
    selectedSection: SettingsSection,
    onSelectSection: (SettingsSection) -> Unit,
    onToggleDarkMode: () -> Unit,
    onSelectThemeStyle: (ThemeStyle) -> Unit,
    onSelectFontStyle: (FontStyle) -> Unit,
    onSelectCornerStyle: (UiCornerStyle) -> Unit,
    onToggleBookmarksBar: () -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onToggleBottomAddressBar: () -> Unit,
    onToggleAdBlocker: () -> Unit,
    onToggleTrackerShield: () -> Unit,
    onToggleHttpsOnly: () -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateModal: () -> Unit,
    onDownloadUpdateApk: (url: String, fileName: String) -> Unit,
    onInspectLocalApk: (Uri) -> Unit,
    onOpenDeviceDownloads: () -> Unit,
    onOpenAuth: () -> Unit,
    onSignOut: () -> Unit,
    onOpenShieldDashboard: () -> Unit = {},
    onExportEncryptedBackup: (Uri, String, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _, _ -> },
    onImportEncryptedBackup: (Uri, String) -> Unit = { _, _ -> },
    onSelectAppearanceMode: (AppearanceMode) -> Unit = {},
    onToggleForceDarkWebPages: () -> Unit = {},
    onToggleSearchSuggestions: () -> Unit = {},
    onToggleDoNotTrack: () -> Unit = {},
    onToggleBlockThirdPartyCookies: () -> Unit = {},
    onToggleSafeBrowsing: () -> Unit = {},
    onToggleBlockPopups: () -> Unit = {},
    onToggleJavaScript: () -> Unit = {},
    onSelectStartupBehavior: (StartupBehavior) -> Unit = {},
    onSetHomepageUrl: (String) -> Unit = {},
    onOpenDownloadSettings: () -> Unit = {},
    onOpenClearBrowsingData: () -> Unit = {},
    onSelectTabStripDensity: (TabStripDensity) -> Unit = {},
    onSelectSidebarPosition: (SidebarPosition) -> Unit = {},
    onSetSidebarWidthDp: (Int) -> Unit = {},
    onSetAutoUnloadMinutes: (Int) -> Unit = {},
    onToggleMouseGestures: () -> Unit = {},
    onShortcutsChanged: (Map<ShortcutAction, String>) -> Unit = {},
    onMouseGesturesChanged: (Map<MouseGesturePattern, MouseGestureAction>) -> Unit = {},
    onToggleStartPageClock: () -> Unit = {},
    onToggleToolbarVpn: () -> Unit = {},
    onToggleToolbarAi: () -> Unit = {},
    onToggleToolbarQr: () -> Unit = {},
    onToggleToolbarSplit: () -> Unit = {},
    onToggleToolbarZen: () -> Unit = {},
    onLaunchWebApp: (InstalledWebApp) -> Unit = {},
    onRemoveWebApp: (InstalledWebApp) -> Unit = {}
) {
    val settings = uiState.settings
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    var showVeltoHub by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showVeltoHub) {
        showVeltoHub = false
    }
    val normalizedQuery = settingsQuery.trim().lowercase(Locale.ROOT)
    val isSearching = normalizedQuery.isNotEmpty()
    val matchesQuery: (String) -> Boolean = { keywords ->
        !isSearching || keywords.lowercase(Locale.ROOT).contains(normalizedQuery)
    }
    val isCheckingUpdates by remember(uiState.appUpdateState) {
        derivedStateOf { uiState.appUpdateState is AppUpdateState.Checking }
    }
    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectLocalApk(uri)
        }
    }

    var backupDialogMode by rememberSaveable { mutableStateOf<String?>(null) } // "export" | "import" | null
    var pendingExportPassphrase by remember { mutableStateOf("") }
    var pendingIncludeBm by rememberSaveable { mutableStateOf(true) }
    var pendingIncludeHist by rememberSaveable { mutableStateOf(true) }
    var pendingIncludePw by rememberSaveable { mutableStateOf(true) }
    var pendingImportPassphrase by remember { mutableStateOf("") }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val pass = pendingExportPassphrase
        pendingExportPassphrase = ""
        if (uri != null && pass.length >= 6) {
            onExportEncryptedBackup(
                uri,
                pass,
                pendingIncludeBm,
                pendingIncludeHist,
                pendingIncludePw
            )
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val pass = pendingImportPassphrase
        pendingImportPassphrase = ""
        if (uri != null && pass.isNotEmpty()) {
            onImportEncryptedBackup(uri, pass)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val showSidebar = isDesktopMode && maxWidth >= 680.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (showSidebar) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .width(240.dp)
                    .fillMaxHeight()
                    .border(0.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    SettingsSection.entries.forEach { section ->
                        val selected = selectedSection == section
                        val icon = when (section) {
                            SettingsSection.APPEARANCE -> Icons.Filled.Palette
                            SettingsSection.PRIVACY -> Icons.Filled.Shield
                            SettingsSection.SEARCH -> Icons.Filled.Search
                            SettingsSection.DOWNLOADS -> Icons.Filled.Download
                            SettingsSection.UPDATES -> Icons.Filled.SystemUpdate
                            SettingsSection.ACCOUNT -> Icons.Filled.AccountCircle
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .clickable { onSelectSection(section) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("settings_nav_${section.name.lowercase()}")
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = section.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            if (showVeltoHub) {
                item(key = "velto_hub_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = { showVeltoHub = false },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("velto_hub_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Settings"
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Velto Hub",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Workspaces, sidebar, toolbar, shortcuts, gestures & web apps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item(key = "settings_velto_hub_content") {
                    AdvancedBrowserSettingsCard(
                        settings = settings,
                        installedWebApps = uiState.installedWebApps,
                        onSelectTabStripDensity = onSelectTabStripDensity,
                        onSelectSidebarPosition = onSelectSidebarPosition,
                        onSetSidebarWidthDp = onSetSidebarWidthDp,
                        onSetAutoUnloadMinutes = onSetAutoUnloadMinutes,
                        onToggleMouseGestures = onToggleMouseGestures,
                        onShortcutsChanged = onShortcutsChanged,
                        onMouseGesturesChanged = onMouseGesturesChanged,
                        onToggleStartPageClock = onToggleStartPageClock,
                        onToggleToolbarVpn = onToggleToolbarVpn,
                        onToggleToolbarAi = onToggleToolbarAi,
                        onToggleToolbarQr = onToggleToolbarQr,
                        onToggleToolbarSplit = onToggleToolbarSplit,
                        onToggleToolbarZen = onToggleToolbarZen,
                        onLaunchWebApp = onLaunchWebApp,
                        onRemoveWebApp = onRemoveWebApp
                    )
                }
            } else {
            val showAll = !showSidebar || isSearching

            item(key = "settings_search_bar") {
                OutlinedTextField(
                    value = settingsQuery,
                    onValueChange = { settingsQuery = it },
                    placeholder = { Text("Find in Settings") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (settingsQuery.isNotEmpty()) {
                            IconButton(onClick = { settingsQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .testTag("settings_find_input")
                )
            }

            if (!isSearching || matchesQuery("velto hub workspaces sidebar gestures toolbar clock web apps")) {
                item(key = "settings_velto_hub_banner") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                            .testTag("settings_velto_hub_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Velto-specific controls such as Workspaces, panel sidebar, toolbar buttons, mouse gestures, and Web Apps are managed in Velto Hub.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    settingsQuery = ""
                                    showVeltoHub = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("settings_open_velto_hub_button")
                            ) {
                                Text("Velto Hub")
                            }
                        }
                    }
                }
            }

            if ((showAll || selectedSection == SettingsSection.APPEARANCE) &&
                matchesQuery("theme appearance dark mode font color corner zoom bookmarks bar address bar")) {
                item(key = "settings_appearance") {
                    SettingsGroupCard(
                        title = "Themes, Fonts & Design Style",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Text(
                            text = "Appearance",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppearanceMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.appearanceMode == mode,
                                    onClick = { onSelectAppearanceMode(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("settings_appearance_${mode.name.lowercase()}")
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        SettingsSwitchRow(
                            title = "Dark Mode",
                            subtitle = "Switch between light and nocturnal dark surfaces",
                            checked = settings.isDarkMode,
                            onCheckedChange = { onToggleDarkMode() },
                            testTag = "settings_dark_mode_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Force Dark Web Pages",
                            subtitle = "Apply automatic dark theme CSS to bright websites",
                            checked = settings.forceDarkWebPages,
                            onCheckedChange = { onToggleForceDarkWebPages() },
                            testTag = "settings_force_dark_web_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Color Theme",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeStyle.entries.forEach { theme ->
                                val selected = settings.themeStyle == theme
                                val primary = Color(theme.primaryHex)
                                val secondary = Color(theme.secondaryHex)
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = if (selected) primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = androidx.compose.foundation.BorderStroke(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) primary else MaterialTheme.colorScheme.outline
                                    ),
                                    modifier = Modifier
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable { onSelectThemeStyle(theme) }
                                        .testTag("settings_theme_${theme.name.lowercase()}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(Brush.linearGradient(listOf(primary, secondary)))
                                        ) {
                                            if (selected) {
                                                Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(13.dp))
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(theme.label, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Typography & Font Family",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FontStyle.entries.forEach { font ->
                                val selected = settings.fontStyle == font
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectFontStyle(font) },
                                    label = {
                                        Text(
                                            text = font.label,
                                            fontFamily = fontFamilyFor(font),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier.testTag("settings_font_${font.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Corner & Component Style",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UiCornerStyle.entries.forEach { corner ->
                                FilterChip(
                                    selected = settings.cornerStyle == corner,
                                    onClick = { onSelectCornerStyle(corner) },
                                    label = { Text(corner.label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.testTag("settings_corner_${corner.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Show Bookmarks Bar (Desktop)",
                            subtitle = "Pin quick bookmarks strip beneath the Desktop Omnibox",
                            checked = settings.showBookmarksBar,
                            onCheckedChange = { onToggleBookmarksBar() },
                            testTag = "settings_bookmarks_bar_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Bottom Address Bar (Android)",
                            subtitle = "Move Android Omnibox to bottom for one-handed thumb reach",
                            checked = settings.isBottomAddressBar,
                            onCheckedChange = { onToggleBottomAddressBar() },
                            testTag = "settings_bottom_address_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        ) {
                            Column {
                                Text("Page Zoom", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Adjust default viewport scaling",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onAdjustZoom(-10) }) {
                                    Icon(Icons.Filled.Remove, "Zoom out")
                                }
                                Text(
                                    text = "${settings.zoomPercent}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(onClick = { onAdjustZoom(10) }) {
                                    Icon(Icons.Filled.Add, "Zoom in")
                                }
                            }
                        }
                    }
                }
            }

            if ((showAll || selectedSection == SettingsSection.PRIVACY) &&
                matchesQuery("privacy security ad blocker tracker shield https safe browsing cookies dnt javascript popups backup clear data")) {
                item(key = "settings_privacy") {
                    SettingsGroupCard(
                        title = "Privacy & Velto Shield",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        SettingsSwitchRow(
                            title = "Velto Ad-Blocker",
                            subtitle = "Block ad network hosts & YouTube ad requests inside WebView",
                            checked = settings.adBlockerEnabled,
                            onCheckedChange = { onToggleAdBlocker() },
                            testTag = "settings_adblock_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Tracker & Fingerprint Shield",
                            subtitle = "Block analytics and cross-site tracker scripts",
                            checked = settings.trackerShieldEnabled,
                            onCheckedChange = { onToggleTrackerShield() },
                            testTag = "settings_tracker_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "HTTPS-Only Mode",
                            subtitle = "Automatically upgrade insecure HTTP requests to encrypted HTTPS",
                            checked = settings.httpsOnlyEnabled,
                            onCheckedChange = { onToggleHttpsOnly() },
                            testTag = "settings_https_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Safe Browsing",
                            subtitle = "Warn against known phishing and malware pages via WebView Safe Browsing",
                            checked = settings.safeBrowsingEnabled,
                            onCheckedChange = { onToggleSafeBrowsing() },
                            testTag = "settings_safe_browsing_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Do Not Track (DNT)",
                            subtitle = "Send a Do Not Track header with browser page requests",
                            checked = settings.doNotTrackEnabled,
                            onCheckedChange = { onToggleDoNotTrack() },
                            testTag = "settings_dnt_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Block Third-Party Cookies",
                            subtitle = "Stop cross-site trackers from storing cookies across websites",
                            checked = settings.blockThirdPartyCookies,
                            onCheckedChange = { onToggleBlockThirdPartyCookies() },
                            testTag = "settings_third_party_cookies_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Block Pop-ups & Redirects",
                            subtitle = "Prevent sites from opening unsolicited popup windows",
                            checked = settings.blockPopupsEnabled,
                            onCheckedChange = { onToggleBlockPopups() },
                            testTag = "settings_block_popups_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "JavaScript",
                            subtitle = "Allow websites to run interactive scripts (recommended)",
                            checked = settings.javaScriptEnabled,
                            onCheckedChange = { onToggleJavaScript() },
                            testTag = "settings_javascript_switch"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = ShieldEmerald.copy(alpha = 0.10f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ShieldEmerald.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = "${uiState.shieldStats.totalBlocked} blocked · ${uiState.shieldStats.formattedSavedData()} saved",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ShieldEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${uiState.shieldStats.adsBlocked} Display Ads · ${uiState.shieldStats.youtubeAdsBlocked} YouTube Ads · ${uiState.shieldStats.trackersBlocked} Trackers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = onOpenShieldDashboard,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_open_shield_dashboard")
                                ) {
                                    Icon(Icons.Filled.Shield, null, tint = ShieldEmerald, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Live Shield Dashboard")
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onOpenClearBrowsingData,
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRose),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DangerRose.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_clear_browsing_data_button")
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = DangerRose, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear Browsing Data, Cookies & Cache")
                        }
                    }
                }

                item(key = "settings_encrypted_backup") {
                    val vaultLocked = uiState.isVaultProtected && !uiState.isVaultUnlocked
                    SettingsGroupCard(
                        title = stringResource(R.string.backup_section_title),
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ShieldEmerald.copy(alpha = 0.14f))
                            ) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.backup_section_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${uiState.bookmarks.size} bookmarks · ${uiState.history.size} history · ${if (vaultLocked) "Vault locked" else "${uiState.savedPasswords.size} passwords"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { backupDialogMode = "export" },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_backup_export_button")
                            ) {
                                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.backup_export_action))
                            }
                            OutlinedButton(
                                onClick = { backupDialogMode = "import" },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_backup_restore_button")
                            ) {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.backup_restore_action))
                            }
                        }
                    }
                }
            }

            if ((showAll || selectedSection == SettingsSection.SEARCH) &&
                matchesQuery("search engine suggestions default browser startup homepage")) {
                item(key = "settings_default_browser") {
                    val context = LocalContext.current
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var isDefaultBrowser by remember {
                        mutableStateOf(DefaultBrowserHelper.isDefaultBrowser(context))
                    }
                    val defaultBrowserLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.StartActivityForResult()
                    ) {
                        isDefaultBrowser = DefaultBrowserHelper.isDefaultBrowser(context)
                    }
                    DisposableEffect(lifecycleOwner, context) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                isDefaultBrowser = DefaultBrowserHelper.isDefaultBrowser(context)
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    SettingsGroupCard(
                        title = "Default Browser",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isDefaultBrowser) ShieldEmerald.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.primaryContainer
                                    )
                            ) {
                                Icon(
                                    imageVector = if (isDefaultBrowser) Icons.Filled.CheckCircle else Icons.Filled.OpenInBrowser,
                                    contentDescription = null,
                                    tint = if (isDefaultBrowser) ShieldEmerald else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isDefaultBrowser) "Velto-Browser is your default browser"
                                    else "Set Velto-Browser as default",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isDefaultBrowser) {
                                        "Web links from other apps open directly in Velto-Browser."
                                    } else {
                                        "Open web links from messages and other apps in Velto-Browser automatically."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    runCatching {
                                        defaultBrowserLauncher.launch(
                                            DefaultBrowserHelper.createRequestDefaultBrowserIntent(context)
                                        )
                                    }.onFailure {
                                        runCatching {
                                            context.startActivity(DefaultBrowserHelper.createDefaultAppsSettingsIntent())
                                        }
                                    }
                                },
                                enabled = !isDefaultBrowser,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_set_default_browser_button")
                            ) {
                                Text(if (isDefaultBrowser) "Default Active" else "Set as Default")
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(DefaultBrowserHelper.createDefaultAppsSettingsIntent())
                                    }
                                },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.testTag("settings_default_apps_button")
                            ) {
                                Text("System Apps")
                            }
                        }
                    }
                }

                item(key = "settings_search") {
                    SettingsGroupCard(
                        title = "Search Engine",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        SearchEngine.entries.forEach { engine ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { onSelectSearchEngine(engine) }
                                    .padding(vertical = 4.dp)
                                    .testTag("settings_engine_${engine.name.lowercase()}")
                            ) {
                                RadioButton(
                                    selected = settings.searchEngine == engine,
                                    onClick = { onSelectSearchEngine(engine) }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(engine.label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        SettingsSwitchRow(
                            title = "Live Search Suggestions",
                            subtitle = "Show autocomplete queries from your selected search engine while typing",
                            checked = settings.searchSuggestionsEnabled,
                            onCheckedChange = { onToggleSearchSuggestions() },
                            testTag = "settings_search_suggestions_switch"
                        )
                    }
                }

                item(key = "settings_startup_homepage") {
                    var homeDraft by rememberSaveable(settings.homepageUrl) { mutableStateOf(settings.homepageUrl) }
                    SettingsGroupCard(
                        title = "On Startup & Homepage",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        StartupBehavior.entries.forEach { behavior ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { onSelectStartupBehavior(behavior) }
                                    .padding(vertical = 4.dp)
                            ) {
                                RadioButton(
                                    selected = settings.startupBehavior == behavior,
                                    onClick = { onSelectStartupBehavior(behavior) }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(behavior.label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = homeDraft,
                            onValueChange = { homeDraft = it },
                            label = { Text("Homepage URL") },
                            singleLine = true,
                            trailingIcon = {
                                TextButton(onClick = { onSetHomepageUrl(homeDraft.trim().ifBlank { "velto://start" }) }) {
                                    Text("Save")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if ((showAll || selectedSection == SettingsSection.DOWNLOADS) &&
                matchesQuery("downloads turbo folder files")) {
                item(key = "settings_downloads") {
                    SettingsGroupCard(
                        title = "Downloads",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Text(
                            text = "Multi-stream resumable downloads are saved to your device Downloads folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenDownloadSettings,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.testTag("settings_open_download_engine")
                            ) {
                                Text("Engine Settings")
                            }
                            OutlinedButton(
                                onClick = onOpenDeviceDownloads,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.testTag("settings_open_system_downloads")
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Downloads Folder")
                            }
                        }
                    }
                }
            }

            if ((showAll || selectedSection == SettingsSection.UPDATES) &&
                matchesQuery("updates version apk check")) {
                item(key = "settings_updates") {
                    SettingsGroupCard(
                        title = "App Updates & GitHub Releases",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            VeltoCompassLogo(size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Velto-Browser v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Package ID: ${BuildConfig.APPLICATION_ID}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Button(
                            onClick = onCheckForUpdates,
                            enabled = !isCheckingUpdates,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_check_updates_button")
                        ) {
                            if (isCheckingUpdates) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isCheckingUpdates) "Checking..." else "Check Updates")
                        }

                        when (val updateState = uiState.appUpdateState) {
                            is AppUpdateState.Idle -> Unit
                            is AppUpdateState.Checking -> {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Checking latest Velto-Browser APK release on GitHub...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            is AppUpdateState.Ready -> {
                                Spacer(Modifier.height(12.dp))
                                val info = updateState.info
                                val statusColor = if (info.isUpdateAvailable) MaterialTheme.colorScheme.primary else ShieldEmerald
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = statusColor.copy(alpha = 0.10f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth().testTag("settings_update_ready_card")
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (info.isUpdateAvailable) Icons.Filled.SystemUpdate else Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = statusColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (info.isUpdateAvailable) {
                                                        "Update Available: ${info.releaseTitle}"
                                                    } else {
                                                        "Up to Date (${info.tagName})"
                                                    },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusColor
                                                )
                                                val sizeLabel = info.apkSizeMb?.let {
                                                    String.format(Locale.US, " · %.1f MB", it)
                                                }.orEmpty()
                                                Text(
                                                    text = "${info.apkFileName}$sizeLabel${if (info.publishedDate.isNotBlank()) " · ${info.publishedDate}" else ""}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        if (info.releaseNotes.isNotBlank()) {
                                            Spacer(Modifier.height(10.dp))
                                            Text(
                                                text = "WHAT'S NEW",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = statusColor
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = info.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        Spacer(Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (info.apkDownloadUrl != null) {
                                                Button(
                                                    onClick = onOpenUpdateModal,
                                                    shape = MaterialTheme.shapes.small,
                                                    modifier = Modifier.weight(1f).testTag("settings_download_update_button")
                                                ) {
                                                    Icon(Icons.Filled.SystemUpdate, null, modifier = Modifier.size(17.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(if (info.isUpdateAvailable) "Install In-App" else "Open Updater")
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = onOpenUpdateModal,
                                                shape = MaterialTheme.shapes.small,
                                                modifier = Modifier.weight(1f).testTag("settings_open_update_modal_button")
                                            ) {
                                                Icon(Icons.Filled.CloudDownload, null, modifier = Modifier.size(17.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Update Modal")
                                            }
                                        }
                                    }
                                }
                            }
                            is AppUpdateState.Error -> {
                                Spacer(Modifier.height(12.dp))
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = WarningAmber.copy(alpha = 0.12f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth().testTag("settings_update_error_card")
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Icon(Icons.Filled.Warning, null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = updateState.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = onCheckForUpdates,
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier.testTag("settings_retry_update_check_button")
                                        ) {
                                            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Retry Check In-App")
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Or verify and install an already-downloaded APK directly from device storage or Downloads:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    apkPickerLauncher.launch(
                                        arrayOf("application/vnd.android.package-archive", "*/*")
                                    )
                                },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_select_local_apk")
                            ) {
                                Icon(Icons.Filled.SystemUpdate, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Select Local APK")
                            }

                            Button(
                                onClick = onOpenDeviceDownloads,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_install_from_downloads")
                            ) {
                                Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Install from Downloads")
                            }
                        }

                        uiState.localApkInspection?.let { inspection ->
                            Spacer(Modifier.height(12.dp))
                            val bannerColor = when {
                                inspection.isCompatiblePackage && inspection.isNewerOrSame -> ShieldEmerald
                                inspection.isCompatiblePackage -> WarningAmber
                                else -> DangerRose
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = bannerColor.copy(alpha = 0.12f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, bannerColor.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("local_apk_inspection_result")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (inspection.isCompatiblePackage && inspection.isNewerOrSame) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.Warning
                                        },
                                        contentDescription = null,
                                        tint = bannerColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = inspection.fileName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = bannerColor
                                        )
                                        if (inspection.packageName != null) {
                                            Text(
                                                text = "${inspection.packageName} · v${inspection.versionName} (build ${inspection.versionCode})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = inspection.statusMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if ((showAll || selectedSection == SettingsSection.ACCOUNT) &&
                matchesQuery("account sync google sign in sign out profile")) {
                item(key = "settings_account") {
                    SettingsGroupCard(
                        title = "Google & Email Account Sync",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Text(
                                    text = uiState.userDisplayName.take(2).uppercase().ifBlank { "VB" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (uiState.isSignedIn) uiState.userDisplayName.ifBlank { "Signed In" } else "Local Device Mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (uiState.userEmail.isNotBlank()) {
                                    Text(
                                        text = uiState.userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val statusColor = if (uiState.isSignedIn) ShieldEmerald else WarningAmber
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(statusColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.CloudDone, null, tint = statusColor, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = when {
                                        !uiState.isSignedIn -> "Local"
                                        uiState.isCloudSynced -> "Synced"
                                        else -> "Connecting"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (!uiState.isSignedIn) {
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = onOpenAuth,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.testTag("settings_signin_button")
                            ) {
                                Icon(Icons.Filled.AccountCircle, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sign In with Google")
                            }
                        } else {
                            Spacer(Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = onSignOut,
                                shape = MaterialTheme.shapes.small,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRose),
                                modifier = Modifier.testTag("settings_signout_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sign Out")
                            }
                        }
                    }
                }
            }

            }
        }
        }
    }

    backupDialogMode?.let { mode ->
        EncryptedBackupPassphraseDialog(
            isExport = mode == "export",
            bookmarkCount = uiState.bookmarks.size,
            historyCount = uiState.history.size,
            passwordCount = uiState.savedPasswords.size,
            isVaultLocked = uiState.isVaultProtected && !uiState.isVaultUnlocked,
            onDismiss = { backupDialogMode = null },
            onConfirmExport = { passphrase, incBm, incHist, incPw ->
                pendingExportPassphrase = passphrase
                pendingIncludeBm = incBm
                pendingIncludeHist = incHist
                pendingIncludePw = incPw
                backupDialogMode = null
                val dateTag = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                exportBackupLauncher.launch("velto-backup-$dateTag.json")
            },
            onConfirmImport = { passphrase ->
                pendingImportPassphrase = passphrase
                backupDialogMode = null
                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        )
    }
}

@Composable
private fun EncryptedBackupPassphraseDialog(
    isExport: Boolean,
    bookmarkCount: Int,
    historyCount: Int,
    passwordCount: Int,
    isVaultLocked: Boolean,
    onDismiss: () -> Unit,
    onConfirmExport: (String, Boolean, Boolean, Boolean) -> Unit,
    onConfirmImport: (String) -> Unit
) {
    var passphrase by rememberSaveable { mutableStateOf("") }
    var confirmPassphrase by rememberSaveable { mutableStateOf("") }
    var showPassphrase by rememberSaveable { mutableStateOf(false) }
    var includeBookmarks by rememberSaveable { mutableStateOf(true) }
    var includeHistory by rememberSaveable { mutableStateOf(true) }
    var includePasswords by rememberSaveable { mutableStateOf(!isVaultLocked) }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isExport) "Export Encrypted JSON Backup" else "Restore Encrypted JSON Backup",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isExport) {
                        "Your backup is encrypted with PBKDF2-SHA256 + AES-256-GCM and works on both Android and Windows."
                    } else {
                        "Choose a Velto encrypted .json backup file and enter its passphrase."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isExport) {
                    BackupToggleCheckRow(
                        label = "Bookmarks ($bookmarkCount)",
                        checked = includeBookmarks,
                        enabled = true,
                        onCheckedChange = { includeBookmarks = it },
                        testTag = "backup_include_bookmarks"
                    )
                    BackupToggleCheckRow(
                        label = "Browsing History ($historyCount)",
                        checked = includeHistory,
                        enabled = true,
                        onCheckedChange = { includeHistory = it },
                        testTag = "backup_include_history"
                    )
                    BackupToggleCheckRow(
                        label = if (isVaultLocked) "Saved Passwords (Unlock Vault first)" else "Saved Passwords ($passwordCount)",
                        checked = includePasswords && !isVaultLocked,
                        enabled = !isVaultLocked,
                        onCheckedChange = { includePasswords = it },
                        testTag = "backup_include_passwords"
                    )
                } else if (isVaultLocked) {
                    Text(
                        text = "Tip: Unlock Password Vault first if the backup contains saved passwords.",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarningAmber
                    )
                }

                OutlinedTextField(
                    value = passphrase,
                    onValueChange = {
                        passphrase = it
                        errorText = null
                    },
                    label = { Text(if (isExport) "Encryption Passphrase (6+ chars)" else "Decryption Passphrase") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassphrase = !showPassphrase }) {
                            Icon(
                                imageVector = if (showPassphrase) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_passphrase_input")
                )

                if (isExport) {
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = {
                            confirmPassphrase = it
                            errorText = null
                        },
                        label = { Text("Confirm Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_passphrase_confirm_input")
                    )
                }

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = DangerRose
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isExport) {
                        val effectivePw = includePasswords && !isVaultLocked
                        when {
                            !includeBookmarks && !includeHistory && !effectivePw ->
                                errorText = "Select at least one category."
                            passphrase.length < 6 ->
                                errorText = "Passphrase must be at least 6 characters."
                            passphrase != confirmPassphrase ->
                                errorText = "Passphrases do not match."
                            else -> onConfirmExport(passphrase, includeBookmarks, includeHistory, effectivePw)
                        }
                    } else {
                        if (passphrase.isEmpty()) {
                            errorText = "Enter your backup passphrase."
                        } else {
                            onConfirmImport(passphrase)
                        }
                    }
                },
                modifier = Modifier.testTag("backup_dialog_confirm_button")
            ) {
                Text(if (isExport) "Choose Save Location" else "Choose Backup JSON")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun BackupToggleCheckRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp)
            .testTag(testTag)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdvancedBrowserSettingsCard(
    settings: BrowserSettings,
    installedWebApps: List<InstalledWebApp>,
    onSelectTabStripDensity: (TabStripDensity) -> Unit,
    onSelectSidebarPosition: (SidebarPosition) -> Unit,
    onSetSidebarWidthDp: (Int) -> Unit,
    onSetAutoUnloadMinutes: (Int) -> Unit,
    onToggleMouseGestures: () -> Unit,
    onShortcutsChanged: (Map<ShortcutAction, String>) -> Unit,
    onMouseGesturesChanged: (Map<MouseGesturePattern, MouseGestureAction>) -> Unit,
    onToggleStartPageClock: () -> Unit,
    onToggleToolbarVpn: () -> Unit,
    onToggleToolbarAi: () -> Unit,
    onToggleToolbarQr: () -> Unit,
    onToggleToolbarSplit: () -> Unit,
    onToggleToolbarZen: () -> Unit,
    onLaunchWebApp: (InstalledWebApp) -> Unit,
    onRemoveWebApp: (InstalledWebApp) -> Unit
) {
    val context = LocalContext.current
    var shortcutBindings by remember { mutableStateOf(KeyboardShortcutManager.loadBindings(context)) }
    var editingShortcut by remember { mutableStateOf<ShortcutAction?>(null) }
    var shortcutDraft by remember { mutableStateOf("") }
    var shortcutError by remember { mutableStateOf<String?>(null) }
    var gestureMappings by remember { mutableStateOf(MouseGestureManager.loadMappings(context)) }
    var hubStatusMessage by remember { mutableStateOf<String?>(null) }
    val widthPresets = remember { listOf(280, 320, 380, 440) }
    val nearestWidthPreset = remember(settings.sidebarWidthDp) {
        widthPresets.minByOrNull { kotlin.math.abs(settings.sidebarWidthDp - it) } ?: 320
    }

    SettingsGroupCard(
        title = "Workspaces, Toolbar & Power Controls",
        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
    ) {
        hubStatusMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .testTag("velto_hub_status_banner")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { hubStatusMessage = null },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dismiss message",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Text(
            text = "Tab Strip Density (Desktop)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabStripDensity.entries.forEach { density ->
                FilterChip(
                    selected = settings.tabStripDensity == density,
                    onClick = {
                        onSelectTabStripDensity(density)
                        hubStatusMessage = "Tab strip density saved: ${density.label}"
                    },
                    label = { Text(density.label) },
                    modifier = Modifier.testTag("settings_density_${density.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "Desktop Sidebar Position",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SidebarPosition.entries.forEach { pos ->
                FilterChip(
                    selected = settings.sidebarPosition == pos,
                    onClick = {
                        onSelectSidebarPosition(pos)
                        hubStatusMessage = "Desktop sidebar moved to ${pos.label}"
                    },
                    label = { Text(pos.label) },
                    modifier = Modifier.testTag("settings_sidebar_${pos.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Sidebar Width: ${settings.sidebarWidthDp} dp",
            style = MaterialTheme.typography.labelMedium
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            widthPresets.forEach { w ->
                FilterChip(
                    selected = nearestWidthPreset == w,
                    onClick = {
                        onSetSidebarWidthDp(w)
                        hubStatusMessage = "Sidebar width set to ${w} dp"
                    },
                    label = { Text("${w}dp") },
                    modifier = Modifier.testTag("settings_sidebar_width_$w")
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "Automatic Tab Unloading (Memory Saver)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Suspends inactive non-pinned, non-split tabs without active downloads while keeping navigation state.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(0 to "Off", 5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "60 min").forEach { (mins, label) ->
                FilterChip(
                    selected = settings.autoUnloadMinutes == mins,
                    onClick = {
                        onSetAutoUnloadMinutes(mins)
                        hubStatusMessage = if (mins == 0) "Tab auto-unload turned off" else "Auto-unload inactive tabs after $label"
                    },
                    label = { Text(label) },
                    modifier = Modifier.testTag("settings_unload_$mins")
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        SettingsSwitchRow(
            title = "Desktop Mouse Gestures (Right-Drag)",
            subtitle = "Active only for mouse input; never blocks touch scrolling or text selection",
            checked = settings.mouseGesturesEnabled,
            onCheckedChange = {
                onToggleMouseGestures()
                hubStatusMessage = if (!settings.mouseGesturesEnabled) "Mouse gestures enabled" else "Mouse gestures disabled"
            },
            testTag = "settings_mouse_gestures_switch"
        )
        if (settings.mouseGesturesEnabled) {
            Spacer(Modifier.height(6.dp))
            MouseGesturePattern.entries.forEach { pattern ->
                val currentAction = gestureMappings[pattern] ?: pattern.defaultAction
                var expanded by remember { mutableStateOf(false) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                ) {
                    Text(
                        text = "${pattern.label} (${pattern.code})",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        TextButton(
                            onClick = { expanded = true },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(currentAction.label)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            MouseGestureAction.entries.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(action.label) },
                                    onClick = {
                                        expanded = false
                                        val updated = MouseGestureManager.saveMapping(context, pattern, action)
                                        gestureMappings = updated
                                        onMouseGesturesChanged(updated)
                                        hubStatusMessage = "${pattern.label} set to ${action.label}"
                                    }
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = {
                    val reset = MouseGestureManager.resetDefaults(context)
                    gestureMappings = reset
                    onMouseGesturesChanged(reset)
                    hubStatusMessage = "Mouse gestures reset to defaults"
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Reset Gesture Defaults")
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Keyboard Shortcuts",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(onClick = {
                val reset = KeyboardShortcutManager.resetDefaults(context)
                shortcutBindings = reset
                onShortcutsChanged(reset)
            }) {
                Text("Restore Defaults")
            }
        }
        ShortcutAction.entries.forEach { action ->
            val combo = shortcutBindings[action] ?: action.defaultCombo
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        editingShortcut = action
                        shortcutDraft = combo
                        shortcutError = null
                    }
                    .padding(vertical = 6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(action.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        action.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = combo,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Start Page & Toolbar Button Visibility",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        SettingsSwitchRow(
            title = "Start Page Clock Widget",
            subtitle = "Show floating time and date badge in the top-right corner of Start Page",
            checked = settings.showStartPageClock,
            onCheckedChange = { onToggleStartPageClock() },
            testTag = "settings_start_clock_switch"
        )
        SettingsSwitchRow(
            title = "Show VPN Button",
            subtitle = "Keep the live VPN pill visible on the desktop toolbar",
            checked = settings.showToolbarVpn,
            onCheckedChange = { onToggleToolbarVpn() },
            testTag = "settings_toolbar_vpn_switch"
        )
        SettingsSwitchRow(
            title = "Show AI Button",
            subtitle = "Show the Velto AI quick button inside the address bar",
            checked = settings.showToolbarAi,
            onCheckedChange = { onToggleToolbarAi() },
            testTag = "settings_toolbar_ai_switch"
        )
        SettingsSwitchRow(
            title = "Show QR Scanner Button",
            subtitle = "Show the QR/barcode scanner button inside the address bar",
            checked = settings.showToolbarQr,
            onCheckedChange = { onToggleToolbarQr() },
            testTag = "settings_toolbar_qr_switch"
        )
        SettingsSwitchRow(
            title = "Show Split View Button",
            subtitle = "Show the dual-pane split view toggle on the desktop toolbar",
            checked = settings.showToolbarSplit,
            onCheckedChange = { onToggleToolbarSplit() },
            testTag = "settings_toolbar_split_switch"
        )
        SettingsSwitchRow(
            title = "Show Zen Mode Button",
            subtitle = "Show the distraction-free fullscreen button on the desktop toolbar",
            checked = settings.showToolbarZen,
            onCheckedChange = { onToggleToolbarZen() },
            testTag = "settings_toolbar_zen_switch"
        )

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Installed Web Apps (${installedWebApps.size})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        if (installedWebApps.isEmpty()) {
            Text(
                text = "No web apps installed yet. Open any site and run \"Install Site as Web App\" from the Command Palette (Ctrl+K).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                installedWebApps.forEach { app ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("installed_webapp_${app.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = app.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (app.isManifestPwa) {
                                            ShieldEmerald.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = if (app.isManifestPwa) "PWA" else "Shortcut",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (app.isManifestPwa) ShieldEmerald
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = app.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { onLaunchWebApp(app) },
                                modifier = Modifier.testTag("launch_webapp_${app.id}")
                            ) {
                                Text("Open")
                            }
                            IconButton(
                                onClick = { onRemoveWebApp(app) },
                                modifier = Modifier.testTag("remove_webapp_${app.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Remove ${app.name}",
                                    tint = DangerRose
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Platform note: Android WebView uses a single shared cookie and storage process per app. Workspaces organize tabs by context rather than creating isolated browser profiles. Use Incognito Mode for private sessions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    editingShortcut?.let { action ->
        AlertDialog(
            onDismissRequest = { editingShortcut = null },
            title = { Text("Shortcut: ${action.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shortcutDraft,
                        onValueChange = {
                            shortcutDraft = it
                            val conflict = KeyboardShortcutManager.findConflict(shortcutBindings, action, it)
                            shortcutError = conflict?.let { other -> "Conflicts with ${other.label}" }
                        },
                        label = { Text("Key combo (e.g. Ctrl+K, Ctrl+Shift+S)") },
                        singleLine = true,
                        isError = shortcutError != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (shortcutError != null) {
                        Text(
                            text = shortcutError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = KeyboardShortcutManager.saveBinding(context, action, shortcutDraft)
                        shortcutBindings = updated
                        onShortcutsChanged(updated)
                        editingShortcut = null
                    },
                    enabled = shortcutError == null && shortcutDraft.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingShortcut = null }) { Text("Cancel") }
            }
        )
    }
}
