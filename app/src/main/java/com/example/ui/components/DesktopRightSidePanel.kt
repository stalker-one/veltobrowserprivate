package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BookmarkItem
import com.example.model.ShieldStatistics
import com.example.model.SpeedTestPhase
import com.example.model.VpnConnectionStatus
import com.example.network.NetworkSpeedTestEngine
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import com.example.vpn.VpnManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Workspaces
import com.example.model.BrowserTab
import com.example.model.BrowserWorkspace
import com.example.model.TabGroup
import com.example.ui.theme.IncognitoAccent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.unit.Dp

enum class DesktopPanelTab(val label: String, val icon: ImageVector) {
    WORKSPACES("Spaces", Icons.Filled.Workspaces),
    TABS("Tabs", Icons.Filled.Tab),
    VPN("VPN", Icons.Filled.EnhancedEncryption),
    NETWORK("Net", Icons.Filled.Speed),
    AI("AI", Icons.Filled.AutoAwesome),
    BOOKMARKS("Saved", Icons.Filled.Bookmark)
}

@Composable
fun DesktopRightSidePanel(
    selectedTab: DesktopPanelTab,
    onSelectTab: (DesktopPanelTab) -> Unit,
    onClosePanel: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onSummarizeAi: () -> Unit,
    onAskVeltoAi: (String) -> Unit,
    onOpenShieldDashboard: () -> Unit,
    bookmarks: List<BookmarkItem>,
    shieldStats: ShieldStatistics,
    workspaces: List<BrowserWorkspace> = emptyList(),
    activeWorkspaceId: String = BrowserWorkspace.DEFAULT_PERSONAL_ID,
    tabs: List<BrowserTab> = emptyList(),
    activeTabId: String = "",
    tabGroups: List<TabGroup> = emptyList(),
    panelWidth: Dp = 320.dp,
    onSelectWorkspace: (String) -> Unit = {},
    onCreateWorkspace: (name: String, colorHex: Long) -> Unit = { _, _ -> },
    onRenameWorkspace: (workspaceId: String, newName: String, colorHex: Long) -> Unit = { _, _, _ -> },
    onReorderWorkspace: (workspaceId: String, delta: Int) -> Unit = { _, _ -> },
    onDeleteWorkspace: (String) -> Unit = {},
    onRenameTabGroup: (groupId: String, newName: String, colorHex: Long) -> Unit = { _, _, _ -> },
    onToggleTabGroupCollapsed: (groupId: String) -> Unit = {},
    onDeleteTabGroup: (groupId: String) -> Unit = {},
    onSelectBrowserTab: (String) -> Unit = {},
    onCloseBrowserTab: (String) -> Unit = {},
    onTogglePinTab: (String) -> Unit = {},
    onUnloadTab: (String) -> Unit = {},
    onOpenInSplitView: (String) -> Unit = {},
    onNewTabInWorkspace: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val vpnState by VpnManager.state.collectAsStateWithLifecycle()
    val speedState by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()

    if (selectedTab == DesktopPanelTab.NETWORK) {
        DisposableEffect(context) {
            NetworkSpeedTestEngine.startLiveObserving(context)
            onDispose { NetworkSpeedTestEngine.stopLiveObserving() }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier
            .width(panelWidth.coerceIn(280.dp, 500.dp))
            .fillMaxHeight()
            .testTag("desktop_right_side_panel")
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
            )

            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (vpnState.status == VpnConnectionStatus.CONNECTED) ShieldEmerald
                                    else VeltoCyan
                                )
                        )
                        Text(
                            text = "Velto Deck",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    IconButton(
                        onClick = onClosePanel,
                        modifier = Modifier.testTag("desktop_right_panel_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close side panel",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Segmented Pill Tabs
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(4.dp)
                ) {
                    DesktopPanelTab.entries.forEach { tab ->
                        val active = selectedTab == tab
                        val bg by animateColorAsState(
                            targetValue = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                            animationSpec = tween(180),
                            label = "panel_tab_bg"
                        )
                        val fg by animateColorAsState(
                            targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(180),
                            label = "panel_tab_fg"
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bg)
                                .clickable { onSelectTab(tab) }
                                .padding(vertical = 7.dp)
                                .testTag("desktop_panel_tab_${tab.name.lowercase()}")
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = fg,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = fg,
                                maxLines = 1
                            )
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    modifier = Modifier.padding(top = 6.dp)
                )

                // Tab Body
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    modifier = Modifier.weight(1f),
                    label = "desktop_panel_content"
                ) { tab ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        when (tab) {
                            DesktopPanelTab.WORKSPACES -> DesktopWorkspacesPanelContent(
                                workspaces = workspaces,
                                activeWorkspaceId = activeWorkspaceId,
                                tabs = tabs,
                                onSelectWorkspace = onSelectWorkspace,
                                onCreateWorkspace = onCreateWorkspace,
                                onRenameWorkspace = onRenameWorkspace,
                                onReorderWorkspace = onReorderWorkspace,
                                onDeleteWorkspace = onDeleteWorkspace
                            )
                            DesktopPanelTab.TABS -> DesktopTabsPanelContent(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                tabGroups = tabGroups,
                                onSelectTab = onSelectBrowserTab,
                                onCloseTab = onCloseBrowserTab,
                                onTogglePin = onTogglePinTab,
                                onUnload = onUnloadTab,
                                onOpenInSplit = onOpenInSplitView,
                                onNewTab = onNewTabInWorkspace,
                                onRenameTabGroup = onRenameTabGroup,
                                onToggleTabGroupCollapsed = onToggleTabGroupCollapsed,
                                onDeleteTabGroup = onDeleteTabGroup
                            )
                            DesktopPanelTab.VPN -> DesktopVpnPanelContent(
                                vpnConnected = vpnState.status == VpnConnectionStatus.CONNECTED,
                                vpnConnecting = vpnState.status == VpnConnectionStatus.CONNECTING,
                                selectedCountryCode = vpnState.selectedCountry.code,
                                selectedCountryName = vpnState.selectedCountry.countryName,
                                selectedCity = vpnState.selectedCountry.city,
                                selectedFlag = vpnState.selectedCountry.flagEmoji,
                                statusNote = vpnState.statusNote,
                                publicIp = vpnState.liveIpInfo?.ipAddress?.ifBlank { vpnState.directPublicIp }
                                    ?: vpnState.directPublicIp.ifBlank { "Auto IP" },
                                onOpenFullVpn = { onNavigateUrl("velto://vpn") }
                            )
                            DesktopPanelTab.NETWORK -> DesktopNetworkPanelContent(
                                phase = speedState.phase,
                                liveSpeedMbps = speedState.liveSpeedMbps,
                                downloadMbps = speedState.downloadMbps,
                                uploadMbps = speedState.uploadMbps,
                                pingMs = speedState.pingMs,
                                networkType = speedState.networkTypeLabel,
                                publicIp = speedState.publicIp,
                                isp = speedState.ispName,
                                onOpenFullSpeedTest = { onNavigateUrl("velto://speedtest") }
                            )
                            DesktopPanelTab.AI -> DesktopAiPanelContent(
                                onSummarizeAi = onSummarizeAi,
                                onAskVeltoAi = onAskVeltoAi
                            )
                            DesktopPanelTab.BOOKMARKS -> DesktopBookmarksPanelContent(
                                bookmarks = bookmarks,
                                shieldStats = shieldStats,
                                onOpenUrl = onNavigateUrl,
                                onOpenShieldDashboard = onOpenShieldDashboard
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopVpnPanelContent(
    vpnConnected: Boolean,
    vpnConnecting: Boolean,
    selectedCountryCode: String,
    selectedCountryName: String,
    selectedCity: String,
    selectedFlag: String,
    statusNote: String,
    publicIp: String,
    onOpenFullVpn: () -> Unit
) {
    val context = LocalContext.current
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            VpnManager.startVpn(context)
        }
    }

    val accentColor by animateColorAsState(
        targetValue = when {
            vpnConnected -> ShieldEmerald
            vpnConnecting -> WarningAmber
            else -> VeltoBlue
        },
        animationSpec = tween(250),
        label = "vpn_panel_accent"
    )

    // Hero Tunnel Status Card
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(accentColor.copy(alpha = 0.18f), Color.Transparent)
                    )
                )
                .padding(16.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f))
                    .border(2.dp, accentColor.copy(alpha = 0.7f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Filled.EnhancedEncryption,
                    contentDescription = "Velto Tunnel Status",
                    tint = accentColor,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = when {
                    vpnConnected -> "PROTECTED"
                    vpnConnecting -> "CONNECTING..."
                    else -> "UNPROTECTED"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "$selectedFlag $selectedCountryName",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$selectedCity · $publicIp",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))

            Button(
                onClick = {
                    if (vpnConnected || vpnConnecting) {
                        VpnManager.stopVpn(context)
                    } else {
                        val prep = VpnManager.prepareVpnIntent(context)
                        if (prep != null) {
                            vpnPermissionLauncher.launch(prep)
                        } else {
                            VpnManager.startVpn(context)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (vpnConnected) Color(0xFFEF4444) else accentColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("desktop_panel_vpn_toggle")
            ) {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        vpnConnected -> "Disconnect"
                        vpnConnecting -> "Cancel"
                        else -> "Connect Tunnel"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
            if (statusNote.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    Text(
        text = "Quick Regions",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VpnManager.availableCountries.take(6).forEach { country ->
            val isSelected = country.code == selectedCountryCode
            Surface(
                onClick = { VpnManager.selectCountry(country) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(country.flagEmoji, fontSize = 18.sp)
                        Column {
                            Text(
                                text = country.countryName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                text = country.city,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "${country.latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShieldEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    OutlinedButton(
        onClick = onOpenFullVpn,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.OpenInFull, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text("Open Full VPN Page")
    }
}

@Composable
private fun DesktopNetworkPanelContent(
    phase: SpeedTestPhase,
    liveSpeedMbps: Double,
    downloadMbps: Double?,
    uploadMbps: Double?,
    pingMs: Int?,
    networkType: String,
    publicIp: String,
    isp: String,
    onOpenFullSpeedTest: () -> Unit
) {
    val context = LocalContext.current
    val isRunning = phase == SpeedTestPhase.PING ||
        phase == SpeedTestPhase.DOWNLOAD ||
        phase == SpeedTestPhase.UPLOAD

    val displayedSpeed = when (phase) {
        SpeedTestPhase.DOWNLOAD, SpeedTestPhase.UPLOAD -> liveSpeedMbps
        else -> downloadMbps ?: 0.0
    }
    val targetFraction = (displayedSpeed / 250.0).coerceIn(0.0, 1.0).toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "panel_gauge_fraction"
    )

    // Speedtest Mini-Dial Card
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A),
        border = BorderStroke(1.dp, VeltoCyan.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(172.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 14.dp.toPx()
                    val startAngle = 150f
                    val sweepTotal = 240f
                    val arcSize = Size(size.width - strokeW, size.height - strokeW)
                    val topLeft = Offset(strokeW / 2f, strokeW / 2f)

                    drawArc(
                        color = Color(0xFF1E293B),
                        startAngle = startAngle,
                        sweepAngle = sweepTotal,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )

                    val activeSweep = sweepTotal * animatedFraction
                    if (activeSweep > 0.5f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(VeltoBlue, VeltoCyan, ShieldEmerald, VeltoCyan)
                            ),
                            startAngle = startAngle,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }

                    // Tip Orb
                    val angleRad = ((startAngle + activeSweep) * PI / 180.0)
                    val radius = (size.width - strokeW) / 2f
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val tipX = cx + (radius * cos(angleRad)).toFloat()
                    val tipY = cy + (radius * sin(angleRad)).toFloat()
                    drawCircle(
                        color = Color.White,
                        radius = 6.dp.toPx(),
                        center = Offset(tipX, tipY)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when (phase) {
                            SpeedTestPhase.PING -> "PING"
                            SpeedTestPhase.DOWNLOAD -> "DOWNLOAD"
                            SpeedTestPhase.UPLOAD -> "UPLOAD"
                            SpeedTestPhase.COMPLETED -> "RESULT"
                            else -> "READY"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = VeltoCyan,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = NetworkSpeedTestEngine.formatMbps(displayedSpeed),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "Mbps",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }

            Button(
                onClick = {
                    if (isRunning) NetworkSpeedTestEngine.stopTest()
                    else NetworkSpeedTestEngine.startTest(context)
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) Color(0xFFEF4444) else VeltoCyan
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .testTag("desktop_panel_speed_go")
            ) {
                Icon(
                    imageVector = if (isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = if (isRunning) Color.White else Color(0xFF0F172A),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isRunning) "Stop Test" else "Start Speed Test",
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isRunning) Color.White else Color(0xFF0F172A)
                )
            }
        }
    }

    // 3-Column Metrics Row
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        PanelMetricBox(
            label = "DL",
            value = downloadMbps?.let { NetworkSpeedTestEngine.formatMbps(it) } ?: "--",
            unit = "Mbps",
            accent = VeltoCyan,
            modifier = Modifier.weight(1f)
        )
        PanelMetricBox(
            label = "UL",
            value = uploadMbps?.let { NetworkSpeedTestEngine.formatMbps(it) } ?: "--",
            unit = "Mbps",
            accent = ShieldEmerald,
            modifier = Modifier.weight(1f)
        )
        PanelMetricBox(
            label = "Ping",
            value = pingMs?.toString() ?: "--",
            unit = "ms",
            accent = WarningAmber,
            modifier = Modifier.weight(1f)
        )
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = networkType.ifBlank { "Live Network" },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "IP: ${publicIp.ifBlank { "—" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isp.isNotBlank()) {
                Text(
                    text = "ISP: $isp",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    OutlinedButton(
        onClick = onOpenFullSpeedTest,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.OpenInFull, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text("Full Gauge & History")
    }
}

@Composable
private fun PanelMetricBox(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DesktopAiPanelContent(
    onSummarizeAi: () -> Unit,
    onAskVeltoAi: (String) -> Unit
) {
    var draftPrompt by rememberSaveable { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = VeltoBlue, modifier = Modifier.size(20.dp))
                Text(
                    text = "Velto Free AI",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Text(
                text = "100% Free · Zero API key or sign-in. Predicts next steps, explains full details, and summarizes any page.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = draftPrompt,
                onValueChange = { draftPrompt = it },
                placeholder = { Text("Ask Free AI to predict or explain...") },
                singleLine = false,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val q = draftPrompt.trim()
                    if (q.isNotEmpty()) {
                        onAskVeltoAi(q)
                        draftPrompt = ""
                    } else {
                        onSummarizeAi()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (draftPrompt.isBlank()) "Summarize Active Page" else "Ask Free AI")
            }
        }
    }

    OutlinedButton(
        onClick = { onAskVeltoAi("Predict key trends and give detailed insights about modern browser privacy and speed.") },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Predict & Detail Insights")
    }
    OutlinedButton(
        onClick = { onAskVeltoAi("Give me 3 actionable tips to protect my privacy online right now.") },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Privacy Check Tips")
    }
    OutlinedButton(
        onClick = { onAskVeltoAi("Compare fiber, 5G, and Wi-Fi 6E latency, speeds, and real-world use cases.") },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Explain Network Speeds")
    }
}

@Composable
private fun DesktopBookmarksPanelContent(
    bookmarks: List<BookmarkItem>,
    shieldStats: ShieldStatistics,
    onOpenUrl: (String) -> Unit,
    onOpenShieldDashboard: () -> Unit
) {
    Surface(
        onClick = onOpenShieldDashboard,
        shape = RoundedCornerShape(14.dp),
        color = ShieldEmerald.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ShieldEmerald.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = ShieldEmerald, modifier = Modifier.size(22.dp))
            Column {
                Text(
                    text = "${shieldStats.totalBlocked} trackers blocked",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = ShieldEmerald
                )
                Text(
                    text = "${shieldStats.formattedSavedData()} saved",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    Text(
        text = "Pinned Bookmarks (${bookmarks.size})",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )

    if (bookmarks.isEmpty()) {
        Text(
            text = "Star any page in the omnibox to pin it here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        bookmarks.take(12).forEach { bm ->
            Surface(
                onClick = { onOpenUrl(bm.url) },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bm.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = bm.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopWorkspacesPanelContent(
    workspaces: List<BrowserWorkspace>,
    activeWorkspaceId: String,
    tabs: List<BrowserTab>,
    onSelectWorkspace: (String) -> Unit,
    onCreateWorkspace: (name: String, colorHex: Long) -> Unit,
    onRenameWorkspace: (workspaceId: String, newName: String, colorHex: Long) -> Unit,
    onReorderWorkspace: (workspaceId: String, delta: Int) -> Unit,
    onDeleteWorkspace: (String) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingWorkspace by remember { mutableStateOf<BrowserWorkspace?>(null) }
    var editName by remember { mutableStateOf("") }
    var editColor by remember { mutableStateOf(BrowserWorkspace.paletteHexes.first()) }
    var newName by remember { mutableStateOf("") }
    var newColor by remember { mutableStateOf(BrowserWorkspace.paletteHexes.first()) }

    Text(
        text = "Workspaces organize tabs into focused spaces. Note: Android WebView shares cookies/storage across workspaces; use Incognito for private sessions.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    workspaces.forEachIndexed { index, ws ->
        val isActive = ws.id == activeWorkspaceId
        val wsTabCount = tabs.count { !it.isIncognito && it.workspaceId == ws.id }
        Surface(
            onClick = { onSelectWorkspace(ws.id) },
            shape = RoundedCornerShape(12.dp),
            color = if (isActive) Color(ws.colorHex).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = if (isActive) BorderStroke(1.dp, Color(ws.colorHex)) else null,
            modifier = Modifier.fillMaxWidth().testTag("side_panel_ws_${ws.id}")
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color(ws.colorHex))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ws.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$wsTabCount ${if (wsTabCount == 1) "tab" else "tabs"}" + if (isActive) " · Active" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (index > 0) {
                        IconButton(
                            onClick = { onReorderWorkspace(ws.id, -1) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = "Move workspace ${ws.name} up",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (index < workspaces.lastIndex) {
                        IconButton(
                            onClick = { onReorderWorkspace(ws.id, 1) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Move workspace ${ws.name} down",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            editName = ws.name
                            editColor = ws.colorHex
                            editingWorkspace = ws
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Rename or recolor workspace ${ws.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (workspaces.size > 1) {
                        IconButton(
                            onClick = { onDeleteWorkspace(ws.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete workspace ${ws.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    OutlinedButton(
        onClick = {
            newName = ""
            newColor = BrowserWorkspace.paletteHexes[workspaces.size % BrowserWorkspace.paletteHexes.size]
            showCreateDialog = true
        },
        modifier = Modifier.fillMaxWidth().testTag("side_panel_add_workspace")
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("New Workspace")
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(28) },
                        label = { Text("Workspace Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrowserWorkspace.paletteHexes.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (newColor == hex) 2.5.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape
                                    )
                                    .clickable { newColor = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateWorkspace(newName.trim(), newColor)
                            showCreateDialog = false
                        }
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
    editingWorkspace?.let { target ->
        AlertDialog(
            onDismissRequest = { editingWorkspace = null },
            title = { Text("Edit Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it.take(28) },
                        label = { Text("Workspace Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrowserWorkspace.paletteHexes.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (editColor == hex) 2.5.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape
                                    )
                                    .clickable { editColor = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank()) {
                            onRenameWorkspace(target.id, editName.trim(), editColor)
                            editingWorkspace = null
                        }
                    },
                    enabled = editName.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingWorkspace = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DesktopTabsPanelContent(
    tabs: List<BrowserTab>,
    activeTabId: String,
    tabGroups: List<TabGroup>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onUnload: (String) -> Unit,
    onOpenInSplit: (String) -> Unit,
    onNewTab: () -> Unit,
    onRenameTabGroup: (groupId: String, newName: String, colorHex: Long) -> Unit,
    onToggleTabGroupCollapsed: (groupId: String) -> Unit,
    onDeleteTabGroup: (groupId: String) -> Unit
) {
    var editingGroup by remember { mutableStateOf<TabGroup?>(null) }
    var editGroupName by remember { mutableStateOf("") }
    var editGroupColor by remember { mutableStateOf(BrowserWorkspace.paletteHexes.first()) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "${tabs.size} tabs in view",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        OutlinedButton(onClick = onNewTab) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("New")
        }
    }

    if (tabGroups.isNotEmpty()) {
        Text(
            text = "Tab Groups (${tabGroups.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        tabGroups.forEach { grp ->
            val groupTabCount = tabs.count { it.groupId == grp.id }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(grp.colorHex).copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color(grp.colorHex).copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(grp.colorHex))
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = grp.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$groupTabCount tabs",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onToggleTabGroupCollapsed(grp.id) }) {
                        Icon(
                            imageVector = if (grp.isCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                            contentDescription = if (grp.isCollapsed) "Expand group ${grp.name}" else "Collapse group ${grp.name}",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = {
                        editGroupName = grp.name
                        editGroupColor = grp.colorHex
                        editingGroup = grp
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit group ${grp.name}",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = { onDeleteTabGroup(grp.id) }) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Ungroup ${grp.name}",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    tabs.forEach { tab ->
        val isActive = tab.id == activeTabId
        val grp = tabGroups.firstOrNull { it.id == tab.groupId }
        if (grp != null && grp.isCollapsed && !isActive) return@forEach
        Surface(
            onClick = { onSelectTab(tab.id) },
            shape = RoundedCornerShape(12.dp),
            color = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            },
            border = when {
                grp != null -> BorderStroke(1.dp, Color(grp.colorHex).copy(alpha = 0.7f))
                isActive -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                else -> null
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (tab.isPinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    if (tab.isUnloaded) {
                        Icon(
                            Icons.Filled.Bedtime,
                            contentDescription = "Unloaded tab",
                            tint = WarningAmber,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = tab.title.ifBlank { tab.url },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (tab.isIncognito) IncognitoAccent else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = when {
                            tab.isUnloaded -> "Sleeping · Tap to restore"
                            grp != null -> grp.name
                            else -> tab.url.removePrefix("https://").removePrefix("http://").take(26)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onTogglePin(tab.id) }) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = if (tab.isPinned) "Unpin" else "Pin",
                            tint = if (tab.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (tab.id != activeTabId) {
                        IconButton(onClick = { onOpenInSplit(tab.id) }) {
                            Icon(
                                Icons.Filled.VerticalSplit,
                                contentDescription = "Open in split view",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    if (!tab.isUnloaded && tab.id != activeTabId && tab.url.startsWith("http", ignoreCase = true)) {
                        IconButton(onClick = { onUnload(tab.id) }) {
                            Icon(
                                Icons.Filled.Bedtime,
                                contentDescription = "Unload tab",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    IconButton(onClick = { onCloseTab(tab.id) }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close tab",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
    editingGroup?.let { grp ->
        AlertDialog(
            onDismissRequest = { editingGroup = null },
            title = { Text("Edit Tab Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editGroupName,
                        onValueChange = { editGroupName = it.take(28) },
                        label = { Text("Group Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrowserWorkspace.paletteHexes.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (editGroupColor == hex) 2.5.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape
                                    )
                                    .clickable { editGroupColor = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editGroupName.isNotBlank()) {
                            onRenameTabGroup(grp.id, editGroupName.trim(), editGroupColor)
                            editingGroup = null
                        }
                    },
                    enabled = editGroupName.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingGroup = null }) { Text("Cancel") }
            }
        )
    }
}
