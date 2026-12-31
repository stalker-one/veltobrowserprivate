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

enum class DesktopPanelTab(val label: String, val icon: ImageVector) {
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
            .width(304.dp)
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
