package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VpnLock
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
import androidx.compose.ui.graphics.Color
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
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import com.example.vpn.VpnManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VpnScreen(
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vpnState by VpnManager.state.collectAsStateWithLifecycle()
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var showAdvancedGateway by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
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

    val statusColor by animateColorAsState(
        targetValue = when (vpnState.status) {
            VpnConnectionStatus.CONNECTED -> if (vpnState.isExitRelayActive) ShieldEmerald else WarningAmber
            VpnConnectionStatus.CONNECTING -> WarningAmber
            VpnConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.primary
        },
        label = "vpn_status_color"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideGrid = maxWidth >= 720.dp
        val maxContentWidth = if (isWideGrid) 920.dp else 760.dp

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "vpn_hero_card") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.5.dp, statusColor.copy(alpha = 0.45f)),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(statusColor.copy(alpha = 0.14f))
                                ) {
                                    Icon(
                                        Icons.Filled.VpnLock,
                                        contentDescription = "Velto VPN",
                                        tint = statusColor,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Velto Shield VPN",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = vpnState.status.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = statusColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (vpnState.status == VpnConnectionStatus.CONNECTED) {
                                val badgeColor = if (vpnState.isExitRelayActive) ShieldEmerald else WarningAmber
                                val protoSuffix = vpnState.relayProtocolLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                val badgeLabel = if (vpnState.isExitRelayActive) {
                                    "Exit IP Masked$protoSuffix · ${formatDuration(elapsedSeconds)}"
                                } else {
                                    "DNS Shield · ${formatDuration(elapsedSeconds)}"
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            } else if (vpnState.status == VpnConnectionStatus.CONNECTING) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.5.dp,
                                    color = WarningAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Active country + city flag banner
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(14.dp)
                            ) {
                                CountryFlagBadge(
                                    flagEmoji = vpnState.selectedCountry.flagEmoji,
                                    code = vpnState.selectedCountry.code,
                                    accent = statusColor,
                                    size = 46.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${vpnState.selectedCountry.countryName} · ${vpnState.selectedCountry.city}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val routeModeText = when {
                                        vpnState.isExitRelayActive && vpnState.customProxyHost.isNotBlank() ->
                                            "Exit Gateway ${vpnState.customProxyHost}:${vpnState.customProxyPort} (${vpnState.relayProtocolLabel.ifBlank { "HTTPS" }})"
                                        vpnState.customProxyHost.isNotBlank() && vpnState.customProxyPort.isNotBlank() ->
                                            "Gateway ${vpnState.customProxyHost}:${vpnState.customProxyPort} · DNS ${vpnState.selectedCountry.dnsPrimary}"
                                        else ->
                                            "Node IP ${vpnState.selectedCountry.virtualIpLabel} · Ping ~${vpnState.selectedCountry.latencyMs}ms"
                                    }
                                    Text(
                                        text = routeModeText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Direct vs Masked IP comparison strip
                        val liveIp = vpnState.liveIpInfo?.ipAddress.orEmpty()
                        if (vpnState.directPublicIp.isNotBlank() || liveIp.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "DEVICE ISP IP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = vpnState.directPublicIp.ifBlank { liveIp.ifBlank { "Detecting..." } },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (vpnState.isExitRelayActive) "MASKED EXIT IP" else "CURRENT BROWSER IP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (vpnState.isExitRelayActive) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = liveIp.ifBlank { "Not Connected" },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (vpnState.isExitRelayActive) ShieldEmerald else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = vpnState.statusNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))

                        Button(
                            onClick = connectOrToggleVpn,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (vpnState.status == VpnConnectionStatus.CONNECTED) DangerRose else VeltoBlue
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("vpn_connect_button")
                        ) {
                            Icon(
                                Icons.Filled.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when (vpnState.status) {
                                    VpnConnectionStatus.CONNECTED -> "Disconnect VPN"
                                    VpnConnectionStatus.CONNECTING -> "Cancel Connection"
                                    VpnConnectionStatus.DISCONNECTED ->
                                        "Connect ${vpnState.selectedCountry.flagEmoji} ${vpnState.selectedCountry.countryName}"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (!vpnState.isExitRelayActive) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { startVpnWithPermissionCheck(true) },
                                enabled = !vpnState.isFetchingRelay,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vpn_global_fast_relay_button")
                            ) {
                                Icon(Icons.Filled.FlashOn, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Connect Fastest Verified Global Exit IP", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item(key = "vpn_country_nodes_card") {
                val selectedCountry = vpnState.selectedCountry
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = selectedCountry.flagEmoji,
                                    fontSize = 20.sp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${selectedCountry.countryName} Server IPs",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "${selectedCountry.nodes.size} cities",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(10.dp))

                        if (selectedCountry.nodes.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                selectedCountry.nodes.forEach { node ->
                                    val isSelectedNode = vpnState.selectedNodeId == node.id ||
                                        (vpnState.selectedNodeId.isBlank() && selectedCountry.nodes.firstOrNull()?.id == node.id)
                                    ServerNodeChip(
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
                                text = "LIVE VERIFIED EXIT IPS (${vpnState.discoveredRelays.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShieldEmerald,
                                fontWeight = FontWeight.Bold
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
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isCurrentRelay) ShieldEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isCurrentRelay) ShieldEmerald else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { VpnManager.activateDiscoveredRelay(context, relayLabel) }
                                    ) {
                                        Text(
                                            text = relayLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isCurrentRelay) ShieldEmerald else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        )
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
                                shape = RoundedCornerShape(12.dp),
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
                                    Text("Scanning IPs...")
                                } else {
                                    Icon(Icons.Filled.Language, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan Live ${selectedCountry.code} Exit IPs")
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
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Filled.Clear, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            item(key = "vpn_live_ip_card") {
                val ipInfo = vpnState.liveIpInfo
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = VeltoCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Live Browser Public IP",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = { scope.launch { VpnManager.refreshLivePublicIp() } },
                                modifier = Modifier.testTag("vpn_refresh_ip_button")
                            ) {
                                if (ipInfo?.isLoading == true) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh live IP")
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ipInfo?.ipAddress ?: "Tap refresh to inspect public IP",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (!ipInfo?.country.isNullOrBlank()) {
                            val loc = listOfNotNull(
                                ipInfo?.city?.takeIf { it.isNotBlank() },
                                ipInfo?.country?.takeIf { it.isNotBlank() }
                            ).joinToString(", ")
                            val ispSuffix = ipInfo?.isp?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                            Text(
                                text = "$loc$ispSuffix",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!ipInfo?.errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = ipInfo?.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = DangerRose
                            )
                        }
                    }
                }
            }

            item(key = "vpn_gateway_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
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
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Custom Exit Gateway (Advanced)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Icon(
                                imageVector = if (showAdvancedGateway) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = "Toggle custom gateway",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = showAdvancedGateway) {
                            Column {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Supports HTTP/HTTPS, SOCKS5, and SOCKS4 relays. Leave blank to let Velto auto-discover live exit IPs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                                        placeholder = { Text("e.g. 198.51.100.24") },
                                        singleLine = true,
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
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "vpn_countries_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "COUNTRY SERVERS (${VpnManager.availableCountries.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isWideGrid) {
                val rows = VpnManager.availableCountries.chunked(2)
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
                            val connectedHere = selected && vpnState.status == VpnConnectionStatus.CONNECTED
                            CountryServerCard(
                                country = country,
                                selected = selected,
                                connectedHere = connectedHere,
                                onClick = {
                                    if (vpnState.status == VpnConnectionStatus.CONNECTED ||
                                        vpnState.status == VpnConnectionStatus.CONNECTING
                                    ) {
                                        VpnManager.selectCountry(country)
                                        VpnManager.startVpn(context, countryOverride = country)
                                    } else {
                                        VpnManager.selectCountry(country)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(
                    items = VpnManager.availableCountries,
                    key = { it.code }
                ) { country ->
                    val selected = vpnState.selectedCountry.code == country.code
                    val connectedHere = selected && vpnState.status == VpnConnectionStatus.CONNECTED
                    CountryServerCard(
                        country = country,
                        selected = selected,
                        connectedHere = connectedHere,
                        onClick = {
                            if (vpnState.status == VpnConnectionStatus.CONNECTED ||
                                vpnState.status == VpnConnectionStatus.CONNECTING
                            ) {
                                VpnManager.selectCountry(country)
                                VpnManager.startVpn(context, countryOverride = country)
                            } else {
                                VpnManager.selectCountry(country)
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CountryFlagBadge(
    flagEmoji: String,
    code: String,
    accent: Color,
    size: Dp = 44.dp
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
    ) {
        Text(
            text = flagEmoji.ifBlank { code },
            fontSize = if (size >= 44.dp) 22.sp else 19.sp
        )
        Text(
            text = code.uppercase(),
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent
        )
    }
}

@Composable
private fun ServerNodeChip(
    node: VpnServerNode,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = node.city,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${node.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (node.latencyMs < 60) ShieldEmerald else WarningAmber,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "IP ${node.ipLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CountryServerCard(
    country: VpnCountryServer,
    selected: Boolean,
    connectedHere: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (connectedHere) ShieldEmerald else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("vpn_country_${country.code.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            CountryFlagBadge(
                flagEmoji = country.flagEmoji,
                code = country.code,
                accent = accent,
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = country.countryName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    val ipCount = country.nodes.size.coerceAtLeast(1)
                    Text(
                        text = "${country.city} · $ipCount IPs · ${country.virtualIpLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Speed,
                    contentDescription = null,
                    tint = if (country.latencyMs < 60) ShieldEmerald else WarningAmber,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${country.latencyMs} ms",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (country.latencyMs < 60) ShieldEmerald else WarningAmber
                )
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
                        tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                }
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
