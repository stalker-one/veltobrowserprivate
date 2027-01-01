package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.VpnConnectionStatus
import com.example.model.VpnCountryServer
import com.example.model.VpnServerNode
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.VeltoCyanBright
import com.example.ui.theme.WarningAmber
import com.example.vpn.VpnManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TunnelStageTop = Color(0xFF061B22)
private val TunnelStageMid = Color(0xFF0A2730)
private val TunnelStageBottom = Color(0xFF051318)
private val TunnelCardGlass = Color(0xFF0E2B35)

private enum class VpnServerFilter(val label: String) {
    ALL("All Locations"),
    FAST("Fast <60ms"),
    VERIFIED("Selected & Live")
}

@Composable
fun VpnScreen(
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vpnState by VpnManager.state.collectAsStateWithLifecycle()
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var showAdvancedGateway by rememberSaveable { mutableStateOf(false) }
    var selectedFilter by rememberSaveable { mutableStateOf(VpnServerFilter.ALL) }

    LaunchedEffect(Unit) {
        VpnManager.initBypassRules(context)
        if (vpnState.liveIpInfo == null) {
            VpnManager.refreshLivePublicIp()
        }
    }

    LaunchedEffect(vpnState.status, vpnState.connectedSinceMs) {
        if (vpnState.status == VpnConnectionStatus.CONNECTED && vpnState.connectedSinceMs > 0L) {
            while (true) {
                elapsedSeconds = ((System.currentTimeMillis() - vpnState.connectedSinceMs) / 1000L)
                    .coerceAtLeast(0L)
                delay(1_000L)
            }
        } else {
            elapsedSeconds = 0L
        }
    }

    var pendingGlobalRelay by remember { mutableStateOf(false) }
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            if (pendingGlobalRelay) {
                pendingGlobalRelay = false
                VpnManager.connectAnyFastRelay(context)
            } else {
                VpnManager.startVpn(context)
            }
        } else {
            pendingGlobalRelay = false
            onShowToast("VPN permission cancelled.")
        }
    }

    val startVpnWithPermissionCheck: (Boolean) -> Unit = { useGlobal ->
        val prepareIntent = VpnManager.prepareVpnIntent(context)
        if (prepareIntent != null) {
            pendingGlobalRelay = useGlobal
            vpnPermissionLauncher.launch(prepareIntent)
        } else if (useGlobal) {
            VpnManager.connectAnyFastRelay(context)
        } else {
            VpnManager.startVpn(context)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        startVpnWithPermissionCheck(pendingGlobalRelay)
    }

    val connectOrToggleVpn: () -> Unit = {
        if (vpnState.status == VpnConnectionStatus.CONNECTED || vpnState.status == VpnConnectionStatus.CONNECTING) {
            VpnManager.stopVpn(context)
            scope.launch {
                delay(450L)
                VpnManager.refreshLivePublicIp()
            }
        } else {
            pendingGlobalRelay = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startVpnWithPermissionCheck(false)
            }
        }
    }

    val isConnected = vpnState.status == VpnConnectionStatus.CONNECTED
    val isConnecting = vpnState.status == VpnConnectionStatus.CONNECTING
    val accentColor by animateColorAsState(
        targetValue = when {
            isConnected && vpnState.isExitRelayActive -> ShieldEmerald
            isConnected || isConnecting -> WarningAmber
            else -> VeltoCyanBright
        },
        label = "tunnel_accent"
    )

    val filteredCountries = remember(selectedFilter, vpnState.selectedCountry.code) {
        when (selectedFilter) {
            VpnServerFilter.ALL -> VpnManager.availableCountries
            VpnServerFilter.FAST -> VpnManager.availableCountries.filter { it.latencyMs < 60 }
            VpnServerFilter.VERIFIED -> VpnManager.availableCountries.filter {
                it.code == vpnState.selectedCountry.code || it.latencyMs <= 90
            }
        }.ifEmpty { VpnManager.availableCountries }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideGrid = maxWidth >= 720.dp
        val maxContentWidth = if (isWideGrid) 940.dp else 760.dp

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // ── Signature Branded Tactical Hero Stage ──
            item(key = "vpn_hero_stage") {
                VeltoTunnelHeroStage(
                    status = vpnState.status,
                    isExitRelayActive = vpnState.isExitRelayActive,
                    selectedCountry = vpnState.selectedCountry,
                    directIp = vpnState.directPublicIp,
                    liveIp = vpnState.liveIpInfo?.ipAddress.orEmpty(),
                    relayProtocol = vpnState.relayProtocolLabel,
                    statusNote = vpnState.statusNote,
                    elapsedSeconds = elapsedSeconds,
                    accentColor = accentColor,
                    isFetchingRelay = vpnState.isFetchingRelay,
                    onToggleConnect = connectOrToggleVpn,
                    onConnectFastRelay = { startVpnWithPermissionCheck(true) },
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                )
            }

            // ── Active Region City Nodes & Live Relay Scanner ──
            item(key = "vpn_country_nodes_card") {
                val selectedCountry = vpnState.selectedCountry
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CountryMedallion(
                                    flagEmoji = selectedCountry.flagEmoji,
                                    code = selectedCountry.code,
                                    accent = accentColor,
                                    size = 38.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "${selectedCountry.countryName} Endpoints",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${selectedCountry.nodes.size} edge cities · DNS ${selectedCountry.dnsPrimary}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            SignalStrengthBars(
                                latencyMs = selectedCountry.latencyMs,
                                activeColor = if (selectedCountry.latencyMs < 60) ShieldEmerald else WarningAmber
                            )
                        }

                        if (selectedCountry.nodes.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                selectedCountry.nodes.forEach { node ->
                                    val isSelectedNode = vpnState.selectedNodeId == node.id ||
                                        (vpnState.selectedNodeId.isBlank() && selectedCountry.nodes.firstOrNull()?.id == node.id)
                                    TunnelNodePill(
                                        node = node,
                                        selected = isSelectedNode,
                                        onClick = { VpnManager.selectServerNode(context, selectedCountry, node) }
                                    )
                                }
                            }
                        }

                        if (vpnState.discoveredRelays.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "VERIFIED LIVE EXIT RELAYS (${vpnState.discoveredRelays.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShieldEmerald,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                vpnState.discoveredRelays.forEach { relayLabel ->
                                    val isCurrentRelay = vpnState.customProxyHost.isNotBlank() &&
                                        relayLabel.contains("${vpnState.customProxyHost}:${vpnState.customProxyPort}")
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isCurrentRelay) ShieldEmerald.copy(alpha = 0.16f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isCurrentRelay) ShieldEmerald else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { VpnManager.activateDiscoveredRelay(context, relayLabel) }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(ShieldEmerald)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = relayLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isCurrentRelay) ShieldEmerald else MaterialTheme.colorScheme.onSurface,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val msg = VpnManager.findLiveCountryRelay(selectedCountry)
                                        onShowToast(msg)
                                        if (vpnState.status == VpnConnectionStatus.CONNECTED) {
                                            VpnManager.refreshLivePublicIp()
                                        }
                                    }
                                },
                                enabled = !vpnState.isFetchingRelay,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vpn_find_relay_button")
                            ) {
                                if (vpnState.isFetchingRelay) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Scanning Exits...")
                                } else {
                                    Icon(Icons.Filled.Language, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan Live ${selectedCountry.code} Exit IPs", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (vpnState.customProxyHost.isNotBlank() || vpnState.customProxyPort.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        VpnManager.clearCustomProxy()
                                        if (vpnState.status == VpnConnectionStatus.CONNECTED) {
                                            VpnManager.startVpn(context)
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.Clear, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset")
                                }
                            }
                        }
                    }
                }
            }

            // ── Compact Dual Info Strip: Live IP + Advanced Custom Gateway ──
            item(key = "vpn_live_ip_card") {
                val ipInfo = vpnState.liveIpInfo
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(VeltoCyan.copy(alpha = 0.14f))
                        ) {
                            Icon(
                                Icons.Filled.Public,
                                contentDescription = null,
                                tint = VeltoCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VERIFIED PUBLIC EXIT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = ipInfo?.ipAddress ?: "Checking public IP...",
                                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!ipInfo?.country.isNullOrBlank()) {
                                val loc = listOfNotNull(
                                    ipInfo?.city?.takeIf { it.isNotBlank() },
                                    ipInfo?.country?.takeIf { it.isNotBlank() }
                                ).joinToString(", ")
                                val ispSuffix = ipInfo?.isp?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                Text(
                                    text = "$loc$ispSuffix",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (!ipInfo?.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = ipInfo?.errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DangerRose
                                )
                            }
                        }
                        IconButton(
                            onClick = { scope.launch { VpnManager.refreshLivePublicIp() } },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vpn_refresh_ip_button")
                        ) {
                            if (ipInfo?.isLoading == true) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "Refresh live IP",
                                    tint = VeltoCyan
                                )
                            }
                        }
                    }
                }
            }

            item(key = "vpn_gateway_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAdvancedGateway = !showAdvancedGateway }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Router,
                                    contentDescription = null,
                                    tint = VeltoCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Custom Relay Gateway",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (vpnState.customProxyHost.isNotBlank()) {
                                            "Active: ${vpnState.customProxyHost}:${vpnState.customProxyPort}"
                                        } else {
                                            "HTTP/HTTPS, SOCKS5 & SOCKS4 override"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showAdvancedGateway) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = "Toggle custom gateway",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = showAdvancedGateway) {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = vpnState.customProxyHost,
                                        onValueChange = { host ->
                                            VpnManager.updateCustomProxy(host, vpnState.customProxyPort)
                                        },
                                        label = { Text("Proxy Host / IP") },
                                        placeholder = { Text("198.51.100.24") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1.7f)
                                    )
                                    OutlinedTextField(
                                        value = vpnState.customProxyPort,
                                        onValueChange = { port ->
                                            VpnManager.updateCustomProxy(vpnState.customProxyHost, port)
                                        },
                                        label = { Text("Port") },
                                        placeholder = { Text("1080") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Per-Site VPN Rules (Bypass Exclusions) + Honest Scope Copy ──
            item(key = "vpn_bypass_rules_card") {
                var bypassInput by remember { mutableStateOf("") }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                        .testTag("vpn_bypass_rules_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = VeltoCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Per-Site VPN Bypass Rules",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Applies to eligible browser proxy requests; DNS/tunnel routing obeys Android VpnService limits.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = bypassInput,
                                onValueChange = { bypassInput = it },
                                placeholder = { Text("example.com") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vpn_bypass_domain_input")
                            )
                            Button(
                                onClick = {
                                    if (VpnManager.addBypassDomain(bypassInput, context)) {
                                        bypassInput = ""
                                        onShowToast("Added VPN bypass rule")
                                    } else {
                                        onShowToast("Enter a valid domain (e.g. bank.com)")
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("vpn_bypass_add_button")
                            ) {
                                Text("Bypass")
                            }
                        }
                        if (vpnState.bypassDomains.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                vpnState.bypassDomains.forEach { domain ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                                        ) {
                                            Text(
                                                text = domain,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                            IconButton(
                                                onClick = { VpnManager.removeBypassDomain(domain, context) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Filled.Clear,
                                                    contentDescription = "Remove bypass $domain",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── Server Directory Filter Strip ──
            item(key = "vpn_countries_header") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = null,
                                tint = VeltoCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "GLOBAL TUNNEL NODES (${filteredCountries.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        VpnServerFilter.entries.forEach { filter ->
                            val isSelected = selectedFilter == filter
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isSelected) Color(0xFF0E7490) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) VeltoCyanBright else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { selectedFilter = filter }
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isWideGrid) {
                val rows = filteredCountries.chunked(2)
                items(
                    items = rows,
                    key = { row -> row.joinToString("_") { it.code } }
                ) { pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .widthIn(max = maxContentWidth)
                            .fillMaxWidth()
                    ) {
                        pair.forEach { country ->
                            val selected = vpnState.selectedCountry.code == country.code
                            val connectedHere = selected && isConnected
                            BrandedCountryCard(
                                country = country,
                                selected = selected,
                                connectedHere = connectedHere,
                                onClick = {
                                    VpnManager.selectCountry(country)
                                    if (isConnected || isConnecting) {
                                        VpnManager.startVpn(context, countryOverride = country)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                items(
                    items = filteredCountries,
                    key = { it.code }
                ) { country ->
                    val selected = vpnState.selectedCountry.code == country.code
                    val connectedHere = selected && isConnected
                    BrandedCountryCard(
                        country = country,
                        selected = selected,
                        connectedHere = connectedHere,
                        onClick = {
                            VpnManager.selectCountry(country)
                            if (isConnected || isConnecting) {
                                VpnManager.startVpn(context, countryOverride = country)
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = maxContentWidth)
                            .fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun VeltoTunnelHeroStage(
    status: VpnConnectionStatus,
    isExitRelayActive: Boolean,
    selectedCountry: VpnCountryServer,
    directIp: String,
    liveIp: String,
    relayProtocol: String,
    statusNote: String,
    elapsedSeconds: Long,
    accentColor: Color,
    isFetchingRelay: Boolean,
    onToggleConnect: () -> Unit,
    onConnectFastRelay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = status == VpnConnectionStatus.CONNECTED
    val isConnecting = status == VpnConnectionStatus.CONNECTING

    val infiniteTransition = rememberInfiniteTransition(label = "tunnel_radar")
    val radarAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 2200 else 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_angle"
    )
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_wave"
    )
    val packetFlow by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "packet_flow"
    )

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = if (isConnected) 0.55f else 0.3f)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(TunnelStageTop, TunnelStageMid, TunnelStageBottom)
                    )
                )
        ) {
            // Subtle background tactical grid lines
            Canvas(modifier = Modifier.matchParentSize()) {
                val spacing = 30.dp.toPx()
                val gridColor = Color.White.copy(alpha = 0.035f)
                var x = spacing
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += spacing
                }
                var y = spacing
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += spacing
                }
                // Corner ambient glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accentColor.copy(alpha = if (isConnected) 0.2f else 0.1f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.36f),
                        radius = size.width * 0.55f
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.5f, size.height * 0.36f)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp)
            ) {
                // Branded top bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "VELTO TUNNEL",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 1.4.sp
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = when {
                                isConnected && isExitRelayActive -> "EXIT MASKED · ${formatDuration(elapsedSeconds)}"
                                isConnected -> "DNS SHIELD · ${formatDuration(elapsedSeconds)}"
                                isConnecting -> "HANDSHAKE..."
                                else -> "UNPROTECTED"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Orbital Shield Power Core Button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(188.dp)
                        .clip(CircleShape)
                        .clickable { onToggleConnect() }
                        .testTag("vpn_connect_button")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxR = size.minDimension / 2f

                        // Pulsing wave rings when connected or connecting
                        if (isConnected || isConnecting) {
                            listOf(0f, 0.5f).forEach { phaseOffset ->
                                val t = (pulseProgress + phaseOffset) % 1f
                                drawCircle(
                                    color = accentColor.copy(alpha = (1f - t) * 0.35f),
                                    radius = maxR * (0.56f + t * 0.44f),
                                    center = center,
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                        } else {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.08f),
                                radius = maxR * 0.88f,
                                center = center,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }

                        // Rotating dashed encryption ring
                        rotate(degrees = radarAngle, pivot = center) {
                            drawCircle(
                                color = accentColor.copy(alpha = if (isConnected) 0.65f else 0.25f),
                                radius = maxR * 0.78f,
                                center = center,
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                                )
                            )
                            if (isConnecting) {
                                drawArc(
                                    color = accentColor,
                                    startAngle = 0f,
                                    sweepAngle = 72f,
                                    useCenter = false,
                                    topLeft = Offset(center.x - maxR * 0.68f, center.y - maxR * 0.68f),
                                    size = Size(maxR * 1.36f, maxR * 1.36f),
                                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                        }

                        // Core halo ring
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(
                                    accentColor.copy(alpha = if (isConnected) 0.42f else 0.16f),
                                    TunnelCardGlass
                                ),
                                center = center,
                                radius = maxR * 0.56f
                            ),
                            radius = maxR * 0.56f,
                            center = center
                        )
                        drawCircle(
                            color = accentColor.copy(alpha = 0.85f),
                            radius = maxR * 0.56f,
                            center = center,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = when {
                                isConnected -> Icons.Filled.VerifiedUser
                                isConnecting -> Icons.Filled.VpnKey
                                else -> Icons.Filled.PowerSettingsNew
                            },
                            contentDescription = if (isConnected) "Disconnect VPN" else "Connect VPN",
                            tint = if (isConnected) Color.White else accentColor,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when {
                                isConnected -> "SECURED"
                                isConnecting -> "LINKING"
                                else -> "CONNECT"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Route Topology Flow Visualizer
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TunnelCardGlass.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TopologyNode(
                                icon = Icons.Filled.Smartphone,
                                label = "Device",
                                sub = directIp.ifBlank { "ISP IP" },
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.weight(1f)
                            )
                            AnimatedRouteConnector(
                                active = isConnected || isConnecting,
                                accent = accentColor,
                                progress = packetFlow,
                                modifier = Modifier.width(38.dp).height(18.dp)
                            )
                            TopologyNode(
                                icon = Icons.Filled.Shield,
                                label = relayProtocol.ifBlank { "Tunnel" },
                                sub = if (isConnected) "Encrypted" else "Standby",
                                color = accentColor,
                                modifier = Modifier.weight(0.9f)
                            )
                            AnimatedRouteConnector(
                                active = isConnected && isExitRelayActive,
                                accent = if (isExitRelayActive) ShieldEmerald else accentColor,
                                progress = (packetFlow + 0.5f) % 1f,
                                modifier = Modifier.width(38.dp).height(18.dp)
                            )
                            TopologyNode(
                                emoji = selectedCountry.flagEmoji,
                                label = selectedCountry.code,
                                sub = liveIp.ifBlank { selectedCountry.virtualIpLabel },
                                color = if (isExitRelayActive) ShieldEmerald else Color.White,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Quick telemetry status strip
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TunnelMetricPill(
                        label = "REGION",
                        value = "${selectedCountry.flagEmoji} ${selectedCountry.city}",
                        modifier = Modifier.weight(1.2f)
                    )
                    TunnelMetricPill(
                        label = "LATENCY",
                        value = "~${selectedCountry.latencyMs} ms",
                        modifier = Modifier.weight(0.8f)
                    )
                    TunnelMetricPill(
                        label = "PROTOCOL",
                        value = relayProtocol.ifBlank { "DNS+TLS" },
                        modifier = Modifier.weight(0.9f)
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!isExitRelayActive) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onConnectFastRelay,
                        enabled = !isFetchingRelay,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vpn_global_fast_relay_button")
                    ) {
                        Icon(Icons.Filled.FlashOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Link Fastest Verified Exit", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopologyNode(
    label: String,
    sub: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    emoji: String? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.14f))
        ) {
            if (!emoji.isNullOrBlank()) {
                Text(text = emoji, fontSize = 15.sp)
            } else if (icon != null) {
                Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = 0.68f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AnimatedRouteConnector(
    active: Boolean,
    accent: Color,
    progress: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val y = size.height / 2f
        drawLine(
            color = if (active) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.18f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        )
        if (active) {
            val dotX = (size.width * progress).coerceIn(3f, size.width - 3f)
            drawCircle(
                color = accent,
                radius = 3.5.dp.toPx(),
                center = Offset(dotX, y)
            )
        }
    }
}

@Composable
private fun TunnelMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
            Text(
                text = label,
                fontSize = 9.sp,
                color = Color.White.copy(alpha = 0.55f),
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SignalStrengthBars(
    latencyMs: Int,
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    val activeBars = when {
        latencyMs < 40 -> 4
        latencyMs < 75 -> 3
        latencyMs < 130 -> 2
        else -> 1
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = modifier.height(14.dp)
    ) {
        for (i in 1..4) {
            val barHeight = (3 + i * 2.6f).dp
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(barHeight)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(
                        if (i <= activeBars) activeColor else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

@Composable
private fun CountryMedallion(
    flagEmoji: String,
    code: String,
    accent: Color,
    size: Dp = 44.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.5.dp, accent.copy(alpha = 0.45f), CircleShape)
    ) {
        Text(
            text = flagEmoji.ifBlank { code },
            fontSize = if (size >= 42.dp) 20.sp else 17.sp
        )
    }
}

@Composable
private fun TunnelNodePill(
    node: VpnServerNode,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = VeltoCyan
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Column {
                Text(
                    text = node.city,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = node.ipLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                SignalStrengthBars(
                    latencyMs = node.latencyMs,
                    activeColor = if (node.latencyMs < 60) ShieldEmerald else WarningAmber
                )
                Text(
                    text = "${node.latencyMs}ms",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (node.latencyMs < 60) ShieldEmerald else WarningAmber
                )
            }
        }
    }
}

@Composable
private fun BrandedCountryCard(
    country: VpnCountryServer,
    selected: Boolean,
    connectedHere: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (connectedHere) ShieldEmerald else VeltoCyan
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("vpn_country_${country.code.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            CountryMedallion(
                flagEmoji = country.flagEmoji,
                code = country.code,
                accent = accent,
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = country.countryName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = country.code,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${country.city} · ${country.nodes.size.coerceAtLeast(1)} nodes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                SignalStrengthBars(
                    latencyMs = country.latencyMs,
                    activeColor = if (country.latencyMs < 60) ShieldEmerald else WarningAmber
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${country.latencyMs} ms",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (country.latencyMs < 60) ShieldEmerald else WarningAmber
                )
            }
            Spacer(Modifier.width(10.dp))
            if (connectedHere) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Connected",
                    tint = ShieldEmerald,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = "Select country",
                    tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        "%02d:%02d:%02d".format(hrs, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}
