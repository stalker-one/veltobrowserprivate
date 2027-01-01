package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.VpnConnectionStatus
import com.example.network.NetworkSpeedTestEngine
import com.example.vpn.VpnManager
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoAccentGlow
import com.example.ui.theme.ShieldEmerald
import com.example.viewmodel.BrowserUiState

private data class DrawerPageEntry(
    val label: String,
    val url: String,
    val icon: ImageVector,
    val badge: String? = null
)

@Composable
fun VeltoSidebarDrawerContent(
    activeUrl: String,
    isIncognito: Boolean,
    tabCount: Int,
    uiState: BrowserUiState,
    onCloseDrawer: () -> Unit,
    onNavigatePage: (String) -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleBottomAddressBar: () -> Unit,
    onOpenShieldDashboard: () -> Unit = {},
    isIncognitoActive: Boolean = isIncognito,
    onToggleIncognitoMode: () -> Unit = {}
) {
    val vpnState by VpnManager.state.collectAsStateWithLifecycle()
    val speedState by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()
    val bookmarkCount = uiState.bookmarks.size
    val passwordCount = uiState.savedPasswords.size
    val activeDownloadCount = uiState.activeDownloadCount
    val enabledExtensionCount = uiState.enabledExtensionCount
    val vpnBadge = if (vpnState.status == VpnConnectionStatus.CONNECTED) {
        "ON · ${vpnState.selectedCountry.code}"
    } else null
    val speedBadge = when {
        speedState.downloadMbps != null -> "${NetworkSpeedTestEngine.formatMbps(speedState.downloadMbps)} Mbps"
        speedState.pingMs != null -> "${speedState.pingMs} ms"
        else -> null
    }
    val pages by remember(tabCount, bookmarkCount, passwordCount, activeDownloadCount, enabledExtensionCount, vpnBadge, speedBadge) {
        derivedStateOf {
            listOf(
                DrawerPageEntry("Start Page", "velto://start", Icons.Filled.Home),
                DrawerPageEntry("Velto VPN & IP", "velto://vpn", Icons.Filled.EnhancedEncryption, vpnBadge),
                DrawerPageEntry("Network Speed Test", "velto://speedtest", Icons.Filled.Speed, speedBadge),
                DrawerPageEntry("Tabs Switcher", "velto://tabs", Icons.Filled.Tab, "$tabCount"),
                DrawerPageEntry("Incognito Mode", "velto://incognito", Icons.Outlined.VisibilityOff),
                DrawerPageEntry("Bookmarks", "velto://bookmarks", Icons.Filled.Bookmark, "$bookmarkCount"),
                DrawerPageEntry(
                    "Password Manager",
                    "velto://passwords",
                    Icons.Filled.Key,
                    if (passwordCount > 0) "$passwordCount" else null
                ),
                DrawerPageEntry("History", "velto://history", Icons.Outlined.History),
                DrawerPageEntry(
                    "Downloads",
                    "velto://downloads",
                    Icons.Filled.Download,
                    if (activeDownloadCount > 0) "$activeDownloadCount active" else null
                ),
                DrawerPageEntry("Extensions", "velto://extensions", Icons.Filled.Extension, "$enabledExtensionCount"),
                DrawerPageEntry("Settings & Themes", "velto://settings", Icons.Filled.Settings)
            )
        }
    }
    val userInitials by remember(uiState.userDisplayName) {
        derivedStateOf { uiState.userDisplayName.take(2).uppercase().ifBlank { "VB" } }
    }

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 1f),
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        drawerTonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth(0.82f)
            .widthIn(max = 336.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                VeltoCompassLogo(
                    size = 30.dp,
                    isIncognito = isIncognito
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Velto-Browser",
                            style = TextStyle(
                                brush = Brush.linearGradient(
                                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                                ),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        if (isIncognitoActive) {
                            Text(
                                text = "Stealth",
                                style = MaterialTheme.typography.labelSmall,
                                color = IncognitoAccentGlow,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(IncognitoAccent.copy(alpha = 0.22f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable {
                                onCloseDrawer()
                                onOpenShieldDashboard()
                            }
                            .padding(vertical = 2.dp)
                            .testTag("sidebar_shield_badge")
                    ) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = ShieldEmerald,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${uiState.shieldStats.totalBlocked} blocked · ${uiState.shieldStats.formattedSavedData()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShieldEmerald
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Filled.CloudDone,
                            contentDescription = "Synced",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onCloseDrawer,
                    modifier = Modifier.testTag("sidebar_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close sidebar")
                }
            }

            if (uiState.userDisplayName.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onCloseDrawer()
                            onNavigatePage(if (uiState.isSignedIn) "velto://settings" else "velto://auth")
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        ) {
                            Text(
                                text = userInitials,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.userDisplayName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            if (uiState.userEmail.isNotBlank()) {
                                Text(
                                    text = uiState.userEmail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
            Spacer(Modifier.height(6.dp))

            Text(
                text = "NAVIGATION",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )

            pages.forEach { entry ->
                val selected = activeUrl.equals(entry.url, ignoreCase = true)
                NavigationDrawerItem(
                    label = {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    selected = selected,
                    onClick = {
                        onCloseDrawer()
                        onNavigatePage(entry.url)
                    },
                    icon = {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = entry.label,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    badge = entry.badge?.let { badgeText ->
                        {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp, max = 48.dp)
                        .testTag("sidebar_${entry.url.removePrefix("velto://")}")
                )
            }

            NavigationDrawerItem(
                label = {
                    Text(
                        text = "Velto Shield Dashboard",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onOpenShieldDashboard()
                },
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "Velto Shield Dashboard",
                        tint = ShieldEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                },
                badge = {
                    Text(
                        text = "${uiState.shieldStats.totalBlocked}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShieldEmerald,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ShieldEmerald.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp, max = 48.dp)
                    .testTag("sidebar_shield_dashboard")
            )

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
            Spacer(Modifier.height(6.dp))

            Text(
                text = "QUICK CONTROLS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(MaterialTheme.shapes.small)
                    .background(if (isIncognitoActive) IncognitoAccent.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onToggleIncognitoMode() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("sidebar_incognito_toggle")
            ) {
                Icon(
                    Icons.Outlined.VisibilityOff,
                    contentDescription = null,
                    tint = if (isIncognitoActive) IncognitoAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Incognito Mode",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isIncognitoActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isIncognitoActive) IncognitoAccentGlow else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = isIncognitoActive,
                    onCheckedChange = { onToggleIncognitoMode() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = IncognitoAccent
                    )
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onToggleDesktopSite() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("sidebar_desktop_site_toggle")
            ) {
                Icon(Icons.Filled.DesktopWindows, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text("Desktop Site", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = uiState.settings.isDesktopSite, onCheckedChange = { onToggleDesktopSite() })
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onToggleDarkMode() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("sidebar_dark_mode_toggle")
            ) {
                Icon(Icons.Outlined.DarkMode, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text("Dark Mode", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = uiState.settings.isDarkMode, onCheckedChange = { onToggleDarkMode() })
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onToggleBottomAddressBar() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("sidebar_bottom_bar_toggle")
            ) {
                Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text("Bottom Address Bar", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = uiState.settings.isBottomAddressBar, onCheckedChange = { onToggleBottomAddressBar() })
            }
        }
    }
}
