package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.model.FontStyle
import com.example.model.SearchEngine
import com.example.model.SettingsSection
import com.example.model.ThemeStyle
import com.example.model.UiCornerStyle
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.fontFamilyFor
import com.example.viewmodel.BrowserUiState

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
    onInspectLocalApk: (Uri) -> Unit,
    onOpenDeviceDownloads: () -> Unit,
    onSignOut: () -> Unit
) {
    val settings = uiState.settings
    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectLocalApk(uri)
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        if (isDesktopMode) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .width(240.dp)
                    .fillMaxHeight()
                    .border(0.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(14.dp)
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
            val showAll = !isDesktopMode

            if (showAll || selectedSection == SettingsSection.APPEARANCE) {
                item(key = "settings_appearance") {
                    SettingsGroupCard(
                        title = "Themes, Fonts & Design Style",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        SettingsSwitchRow(
                            title = "Dark Mode",
                            subtitle = "Switch between light and nocturnal dark surfaces",
                            checked = settings.isDarkMode,
                            onCheckedChange = { onToggleDarkMode() },
                            testTag = "settings_dark_mode_switch"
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

            if (showAll || selectedSection == SettingsSection.PRIVACY) {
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
                    }
                }
            }

            if (showAll || selectedSection == SettingsSection.SEARCH) {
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
                    }
                }
            }

            if (showAll || selectedSection == SettingsSection.DOWNLOADS) {
                item(key = "settings_downloads") {
                    SettingsGroupCard(
                        title = "Downloads",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Text(
                            text = "Files are saved directly to your device Downloads folder via Android DownloadManager.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onOpenDeviceDownloads,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.testTag("settings_open_system_downloads")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open Device Downloads")
                        }
                    }
                }
            }

            if (showAll || selectedSection == SettingsSection.UPDATES) {
                item(key = "settings_updates") {
                    SettingsGroupCard(
                        title = "App Updates & Local APK",
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            VeltoCompassLogo(size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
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
                        Text(
                            text = "Verify and install local APK updates directly from device storage or Downloads without redirecting to GitHub.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))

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

            if (showAll || selectedSection == SettingsSection.ACCOUNT) {
                item(key = "settings_account") {
                    SettingsGroupCard(
                        title = "Google Account & Firebase Sync",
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
                                    text = uiState.userDisplayName.ifBlank { "Signed In" },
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ShieldEmerald.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.CloudDone, null, tint = ShieldEmerald, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (uiState.isCloudSynced) "Synced" else "Connecting",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ShieldEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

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
