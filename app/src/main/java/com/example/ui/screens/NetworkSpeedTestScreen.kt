package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.example.model.NetworkSpeedTestState
import com.example.model.SpeedTestHistoryEntry
import com.example.model.SpeedTestPhase
import com.example.network.NetworkSpeedTestEngine
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.VeltoIndigo
import com.example.ui.theme.WarningAmber
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

@Composable
fun NetworkSpeedTestScreen(
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val state by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        NetworkSpeedTestEngine.refreshNetworkInfo(context)
    }

    val phaseAccent by animateColorAsState(
        targetValue = when (state.phase) {
            SpeedTestPhase.PING -> WarningAmber
            SpeedTestPhase.DOWNLOAD -> ShieldEmerald
            SpeedTestPhase.UPLOAD -> VeltoIndigo
            SpeedTestPhase.COMPLETED -> MaterialTheme.colorScheme.primary
            SpeedTestPhase.ERROR -> DangerRose
            SpeedTestPhase.IDLE -> MaterialTheme.colorScheme.primary
        },
        label = "speed_phase_accent"
    )

    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        item(key = "speed_header") {
            SpeedTestHeaderCard(
                state = state,
                phaseAccent = phaseAccent,
                onRefreshDiagnostics = {
                    NetworkSpeedTestEngine.refreshNetworkInfo(context)
                }
            )
        }

        item(key = "speed_gauge") {
            SpeedometerHeroCard(
                state = state,
                phaseAccent = phaseAccent,
                onStart = {
                    NetworkSpeedTestEngine.startTest(context)
                },
                onStop = {
                    NetworkSpeedTestEngine.stopTest()
                    onShowToast("Speed test stopped")
                }
            )
        }

        item(key = "speed_metrics") {
            SpeedMetricsRow(state = state)
        }

        item(key = "live_diagnostics") {
            LiveConnectionDiagnosticsCard(state = state)
        }

        if (state.downloadSamplesMbps.isNotEmpty() || state.uploadSamplesMbps.isNotEmpty()) {
            item(key = "speed_waveform") {
                LiveThroughputChartCard(
                    downloadSamples = state.downloadSamplesMbps,
                    uploadSamples = state.uploadSamplesMbps,
                    bytesTransferredMb = state.bytesTransferredMb
                )
            }
        }

        if (state.history.isNotEmpty()) {
            item(key = "history_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = "RECENT SPEED TESTS",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(
                items = state.history,
                key = { it.id }
            ) { entry ->
                SpeedTestHistoryCard(entry = entry)
            }
        }
    }
}

@Composable
private fun SpeedTestHeaderCard(
    state: NetworkSpeedTestState,
    phaseAccent: Color,
    onRefreshDiagnostics: () -> Unit
) {
    val isWifi = state.networkTypeLabel.contains("Wi-Fi", ignoreCase = true)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .widthIn(max = 820.dp)
            .fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(phaseAccent.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = if (isWifi) Icons.Filled.Wifi else Icons.Filled.CellTower,
                        contentDescription = null,
                        tint = phaseAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network Speed Test",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${state.networkTypeLabel} · ${state.ispName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.isFetchingDiagnostics) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    IconButton(
                        onClick = onRefreshDiagnostics,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("speed_test_refresh_info")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh network info",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = phaseAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, phaseAccent.copy(alpha = 0.35f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = phaseAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (state.isRunning) "LIVE" else "NATIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = phaseAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedometerHeroCard(
    state: NetworkSpeedTestState,
    phaseAccent: Color,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val targetSweepFraction = speedToGaugeFraction(state.liveSpeedMbps)
    val animatedFraction by animateFloatAsState(
        targetValue = targetSweepFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "gauge_needle"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val needleDotColor = MaterialTheme.colorScheme.onSurface

    val gaugeColors = when (state.phase) {
        SpeedTestPhase.UPLOAD -> listOf(VeltoIndigo, VeltoCyan)
        SpeedTestPhase.DOWNLOAD -> listOf(VeltoBlue, ShieldEmerald)
        SpeedTestPhase.PING -> listOf(WarningAmber, VeltoCyan)
        else -> listOf(VeltoBlue, ShieldEmerald)
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 1.dp,
        modifier = Modifier
            .widthIn(max = 820.dp)
            .fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(236.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 18.dp.toPx()
                    val inset = strokePx / 2f + 10.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)
                    val startAngle = 150f
                    val maxSweep = 240f

                    drawArc(
                        color = trackColor,
                        startAngle = startAngle,
                        sweepAngle = maxSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = arcSize.width / 2f - strokePx * 0.85f
                    val innerRadius = outerRadius - 8.dp.toPx()
                    for (step in 0..8) {
                        val deg = startAngle + (maxSweep / 8f) * step
                        val rad = deg * (PI / 180.0)
                        val startPt = Offset(
                            center.x + (innerRadius * cos(rad)).toFloat(),
                            center.y + (innerRadius * sin(rad)).toFloat()
                        )
                        val endPt = Offset(
                            center.x + (outerRadius * cos(rad)).toFloat(),
                            center.y + (outerRadius * sin(rad)).toFloat()
                        )
                        drawLine(
                            color = tickColor,
                            start = startPt,
                            end = endPt,
                            strokeWidth = if (step % 2 == 0) 2.5.dp.toPx() else 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    val activeSweep = (maxSweep * animatedFraction).coerceIn(0f, maxSweep)
                    if (activeSweep > 0.5f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = gaugeColors + gaugeColors.first(),
                                center = center
                            ),
                            startAngle = startAngle,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        val tipRad = (startAngle + activeSweep) * (PI / 180.0)
                        val arcRadius = arcSize.width / 2f
                        val tipOffset = Offset(
                            center.x + (arcRadius * cos(tipRad)).toFloat(),
                            center.y + (arcRadius * sin(tipRad)).toFloat()
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 6.dp.toPx(),
                            center = tipOffset
                        )
                        drawCircle(
                            color = needleDotColor.copy(alpha = 0.25f),
                            radius = 9.dp.toPx(),
                            center = tipOffset,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(
                        text = state.phase.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = phaseAccent,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    val displayNumber = when {
                        state.phase == SpeedTestPhase.PING -> state.pingMs?.toString() ?: "…"
                        state.phase == SpeedTestPhase.IDLE && state.downloadMbps != null ->
                            NetworkSpeedTestEngine.formatMbps(state.downloadMbps)
                        state.phase == SpeedTestPhase.IDLE -> "0.0"
                        else -> NetworkSpeedTestEngine.formatMbps(state.liveSpeedMbps)
                    }
                    val displayUnit = when (state.phase) {
                        SpeedTestPhase.PING -> "ms ping"
                        else -> "Mbps"
                    }
                    Text(
                        text = displayNumber,
                        fontSize = 46.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = displayUnit,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (state.isRunning) {
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
                    color = phaseAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.height(14.dp))
            } else {
                Spacer(Modifier.height(6.dp))
            }

            if (state.errorMessage != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = DangerRose.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DangerRose,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Text(
                    text = NetworkSpeedTestEngine.qualityLabel(state.downloadMbps, state.pingMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 14.dp)
                )
            }

            if (state.isRunning) {
                OutlinedButton(
                    onClick = onStop,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRose),
                    border = BorderStroke(1.dp, DangerRose),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("speed_test_stop_button")
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Stop Speed Test", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("speed_test_start_button")
                ) {
                    Icon(
                        imageVector = if (state.phase == SpeedTestPhase.COMPLETED) {
                            Icons.Filled.Refresh
                        } else {
                            Icons.Filled.PlayArrow
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.phase == SpeedTestPhase.COMPLETED) "Test Again" else "Start Speed Test",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedMetricsRow(state: NetworkSpeedTestState) {
    BoxWithConstraints(
        modifier = Modifier
            .widthIn(max = 820.dp)
            .fillMaxWidth()
    ) {
        if (maxWidth >= 680.dp) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MetricTile(
                    icon = Icons.Filled.ArrowDownward,
                    label = "Download",
                    value = NetworkSpeedTestEngine.formatMbps(state.downloadMbps),
                    unit = "Mbps",
                    tint = ShieldEmerald,
                    active = state.phase == SpeedTestPhase.DOWNLOAD,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    icon = Icons.Filled.ArrowUpward,
                    label = "Upload",
                    value = NetworkSpeedTestEngine.formatMbps(state.uploadMbps),
                    unit = "Mbps",
                    tint = VeltoIndigo,
                    active = state.phase == SpeedTestPhase.UPLOAD,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    icon = Icons.Filled.NetworkPing,
                    label = "Ping",
                    value = state.pingMs?.toString() ?: "—",
                    unit = "ms",
                    tint = WarningAmber,
                    active = state.phase == SpeedTestPhase.PING,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    icon = Icons.Filled.GraphicEq,
                    label = "Jitter",
                    value = state.jitterMs?.toString() ?: "—",
                    unit = "ms · ${state.packetLossPercent}% loss",
                    tint = VeltoCyan,
                    active = false,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MetricTile(
                        icon = Icons.Filled.ArrowDownward,
                        label = "Download",
                        value = NetworkSpeedTestEngine.formatMbps(state.downloadMbps),
                        unit = "Mbps",
                        tint = ShieldEmerald,
                        active = state.phase == SpeedTestPhase.DOWNLOAD,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        icon = Icons.Filled.ArrowUpward,
                        label = "Upload",
                        value = NetworkSpeedTestEngine.formatMbps(state.uploadMbps),
                        unit = "Mbps",
                        tint = VeltoIndigo,
                        active = state.phase == SpeedTestPhase.UPLOAD,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MetricTile(
                        icon = Icons.Filled.NetworkPing,
                        label = "Ping",
                        value = state.pingMs?.toString() ?: "—",
                        unit = "ms",
                        tint = WarningAmber,
                        active = state.phase == SpeedTestPhase.PING,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        icon = Icons.Filled.GraphicEq,
                        label = "Jitter",
                        value = state.jitterMs?.toString() ?: "—",
                        unit = "ms · ${state.packetLossPercent}% loss",
                        tint = VeltoCyan,
                        active = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveConnectionDiagnosticsCard(state: NetworkSpeedTestState) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .widthIn(max = 820.dp)
            .fillMaxWidth()
            .testTag("speed_test_diagnostics_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "LIVE CONNECTION & DEVICE DETAILS",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            DiagnosticInfoRow(
                icon = Icons.Filled.Dns,
                label = "Test Server",
                primaryValue = "${state.serverLabel} (${state.serverEdgeNode})",
                secondaryValue = "${state.serverHost} · IP ${state.serverIp} · ${state.protocolLabel}",
                tint = MaterialTheme.colorScheme.primary
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            DiagnosticInfoRow(
                icon = Icons.Filled.Language,
                label = "Public & Local IP",
                primaryValue = "Public IP: ${state.publicIp}",
                secondaryValue = "Local IP: ${state.localIp} · ${state.locationLabel}",
                tint = ShieldEmerald
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            DiagnosticInfoRow(
                icon = Icons.Filled.Router,
                label = "Network & ISP",
                primaryValue = "${state.networkTypeLabel} · ${state.ispName}",
                secondaryValue = "Interface: ${state.networkInterfaceName} · DNS: ${state.dnsServers} · ${state.linkSpecsLabel}",
                tint = VeltoCyan
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            DiagnosticInfoRow(
                icon = Icons.Filled.PhoneAndroid,
                label = "Device",
                primaryValue = state.deviceName.ifBlank { "Android Device" },
                secondaryValue = state.deviceOsLabel.ifBlank { "Velto-Browser Native Engine" },
                tint = VeltoIndigo
            )
        }
    }
}

@Composable
private fun DiagnosticInfoRow(
    icon: ImageVector,
    label: String,
    primaryValue: String,
    secondaryValue: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.12f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = primaryValue,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = secondaryValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    unit: String,
    tint: Color,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (active) 1.5.dp else 1.dp,
            color = if (active) tint else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(tint.copy(alpha = 0.14f))
                ) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveThroughputChartCard(
    downloadSamples: List<Double>,
    uploadSamples: List<Double>,
    bytesTransferredMb: Double
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .widthIn(max = 820.dp)
            .fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Throughput Stability",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = String.format(Locale.US, "%.1f MB transferred", bytesTransferredMb),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
            ) {
                val maxSample = maxOf(
                    downloadSamples.maxOrNull() ?: 1.0,
                    uploadSamples.maxOrNull() ?: 1.0,
                    5.0
                )

                listOf(0.25f, 0.5f, 0.75f).forEach { ratio ->
                    val y = size.height * ratio
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                fun drawSeries(samples: List<Double>, strokeColor: Color) {
                    if (samples.size < 2) return
                    val path = Path()
                    val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                    samples.forEachIndexed { idx, value ->
                        val x = idx * stepX
                        val normY = (value / maxSample).toFloat().coerceIn(0f, 1f)
                        val y = size.height - normY * (size.height - 6.dp.toPx()) - 3.dp.toPx()
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                drawSeries(downloadSamples, ShieldEmerald)
                drawSeries(uploadSamples, VeltoIndigo)
            }

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendChip(label = "Download", color = ShieldEmerald)
                LegendChip(label = "Upload", color = VeltoIndigo)
            }
        }
    }
}

@Composable
private fun LegendChip(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SpeedTestHistoryCard(entry: SpeedTestHistoryEntry) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .widthIn(max = 820.dp)
            .fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.networkLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.timestampLabel} · Ping ${entry.pingMs} ms · Jitter ${entry.jitterMs} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = "Download",
                        tint = ShieldEmerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = NetworkSpeedTestEngine.formatMbps(entry.downloadMbps),
                        style = MaterialTheme.typography.labelLarge,
                        color = ShieldEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = "Upload",
                        tint = VeltoIndigo,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = NetworkSpeedTestEngine.formatMbps(entry.uploadMbps),
                        style = MaterialTheme.typography.labelLarge,
                        color = VeltoIndigo,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun speedToGaugeFraction(mbps: Double): Float {
    if (mbps <= 0.0) return 0f
    val maxLog = ln(501.0)
    return (ln(mbps.coerceAtMost(500.0) + 1.0) / maxLog).toFloat().coerceIn(0f, 1f)
}
