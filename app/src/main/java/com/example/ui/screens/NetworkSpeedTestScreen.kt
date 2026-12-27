package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
import com.example.ui.theme.VeltoIndigo
import com.example.ui.theme.WarningAmber
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val FILTER_ALL_DAYS = "ALL"

private data class DayHistoryGroup(
    val dateKey: String,
    val displayTitle: String,
    val entries: List<SpeedTestHistoryEntry>
)

@Composable
fun NetworkSpeedTestScreen(
    isCloudSynced: Boolean = false,
    onDeleteHistoryItem: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val state by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()
    var selectedDateFilter by remember { mutableStateOf(FILTER_ALL_DAYS) }

    DisposableEffect(context) {
        NetworkSpeedTestEngine.startLiveObserving(context)
        onDispose {
            NetworkSpeedTestEngine.stopLiveObserving()
        }
    }

    val todayKey = remember { formatDayKey(Date()) }
    val yesterdayKey = remember {
        Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.let { formatDayKey(it.time) }
    }

    val dayGroups = remember(state.history, todayKey, yesterdayKey) {
        groupHistoryByDay(state.history, todayKey, yesterdayKey)
    }

    val activeFilter = if (selectedDateFilter == FILTER_ALL_DAYS || dayGroups.any { it.dateKey == selectedDateFilter }) {
        selectedDateFilter
    } else {
        FILTER_ALL_DAYS
    }

    val visibleGroups = remember(dayGroups, activeFilter) {
        if (activeFilter == FILTER_ALL_DAYS) dayGroups
        else dayGroups.filter { it.dateKey == activeFilter }
    }

    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("velto_netlab_screen")
    ) {
        item(key = "netlab_header") {
            NetLabHeaderCard(
                state = state,
                isCloudSynced = isCloudSynced,
                onRefreshDiagnostics = { NetworkSpeedTestEngine.refreshNetworkInfo(context) }
            )
        }

        item(key = "netlab_metric_strip") {
            NetLabPrimaryMetricStrip(state = state)
        }

        item(key = "netlab_controller") {
            NetLabControllerCard(
                state = state,
                isCloudSynced = isCloudSynced,
                onStart = { NetworkSpeedTestEngine.startTest(context) },
                onStop = {
                    NetworkSpeedTestEngine.stopTest()
                    onShowToast("Network test stopped")
                }
            )
        }

        item(key = "netlab_chart") {
            NetLabTelemetryChartCard(state = state)
        }

        item(key = "netlab_readiness") {
            NetLabReadinessCard(state = state)
        }

        item(key = "netlab_diagnostics") {
            NetLabDiagnosticsCard(state = state)
        }

        item(key = "netlab_history_header") {
            NetLabHistoryHeader(
                totalCount = state.history.size,
                dayCount = dayGroups.size,
                isCloudSynced = isCloudSynced,
                dayGroups = dayGroups,
                selectedDateFilter = activeFilter,
                onSelectDay = { selectedDateFilter = it },
                onClearAll = {
                    onClearHistory()
                    selectedDateFilter = FILTER_ALL_DAYS
                    onShowToast("Network test history cleared")
                }
            )
        }

        if (visibleGroups.isEmpty()) {
            item(key = "netlab_history_empty") {
                NetLabEmptyHistoryCard(isCloudSynced = isCloudSynced)
            }
        } else {
            visibleGroups.forEach { group ->
                item(key = "day_header_${group.dateKey}") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = group.displayTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = if (group.entries.size == 1) "1 test" else "${group.entries.size} tests",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                items(
                    items = group.entries,
                    key = { "netlab_hist_${it.id}" }
                ) { entry ->
                    NetLabHistoryRow(
                        entry = entry,
                        onDelete = {
                            onDeleteHistoryItem(entry.id)
                            onShowToast("Removed test result")
                        }
                    )
                }
            }
        }

        item(key = "netlab_bottom_space") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NetLabHeaderCard(
    state: NetworkSpeedTestState,
    isCloudSynced: Boolean,
    onRefreshDiagnostics: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                VeltoIndigo,
                                ShieldEmerald
                            )
                        )
                    )
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NetworkCheck,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "VELTO NETLAB",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.9.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isCloudSynced) ShieldEmerald.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCloudSynced) Icons.Filled.CloudDone else Icons.Outlined.CloudOff,
                                    contentDescription = if (isCloudSynced) "Cloud sync active" else "Local history only",
                                    tint = if (isCloudSynced) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isCloudSynced) "Cloud Synced" else "Local Only",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isCloudSynced) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onRefreshDiagnostics,
                        enabled = !state.isFetchingDiagnostics && !state.isRunning,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("speed_test_refresh_info")
                    ) {
                        if (state.isFetchingDiagnostics) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh network details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = state.networkTypeLabel,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOf(state.ispName, state.locationLabel)
                            .filter { it.isNotBlank() && it != "Detecting..." }
                            .joinToString(" · ")
                            .ifBlank { "Detecting carrier and location..." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    InfoPill(label = "IP", value = state.publicIp)
                    InfoPill(label = "Edge", value = state.serverEdgeNode)
                    InfoPill(label = "Proto", value = state.protocolLabel.substringBefore(" ·"))
                }
            }
        }
    }
}

@Composable
private fun InfoPill(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NetLabPrimaryMetricStrip(state: NetworkSpeedTestState) {
    val downloadDisplay = when {
        state.phase == SpeedTestPhase.DOWNLOAD -> state.liveSpeedMbps
        state.downloadMbps != null -> state.downloadMbps
        else -> null
    }
    val uploadDisplay = when {
        state.phase == SpeedTestPhase.UPLOAD -> state.liveSpeedMbps
        state.uploadMbps != null -> state.uploadMbps
        else -> null
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
    ) {
        NetLabMetricTile(
            label = "Download",
            value = downloadDisplay?.let { formatMbps(it) } ?: "—",
            unit = "Mbps",
            subLabel = if (state.peakDownloadMbps > 0.0) "Peak ${formatMbps(state.peakDownloadMbps)}" else "Waiting",
            accent = MaterialTheme.colorScheme.primary,
            isActive = state.phase == SpeedTestPhase.DOWNLOAD,
            icon = Icons.Filled.ArrowDownward,
            modifier = Modifier.weight(1f)
        )
        NetLabMetricTile(
            label = "Upload",
            value = uploadDisplay?.let { formatMbps(it) } ?: "—",
            unit = "Mbps",
            subLabel = if (state.peakUploadMbps > 0.0) "Peak ${formatMbps(state.peakUploadMbps)}" else "Waiting",
            accent = VeltoIndigo,
            isActive = state.phase == SpeedTestPhase.UPLOAD,
            icon = Icons.Filled.ArrowUpward,
            modifier = Modifier.weight(1f)
        )
        NetLabMetricTile(
            label = "Latency",
            value = state.pingMs?.toString() ?: "—",
            unit = "ms",
            subLabel = if (state.jitterMs != null) "Jit ${state.jitterMs} · ${state.packetLossPercent}%" else "Ping RTT",
            accent = WarningAmber,
            isActive = state.phase == SpeedTestPhase.PING,
            icon = Icons.Filled.NetworkPing,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun NetLabMetricTile(
    label: String,
    value: String,
    unit: String,
    subLabel: String,
    accent: Color,
    isActive: Boolean,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isActive) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        label = "metric_tile_border"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isActive) accent.copy(alpha = 0.07f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.5.dp)
                    .background(accent)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = value,
                        style = TextStyle(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accent,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NetLabControllerCard(
    state: NetworkSpeedTestState,
    isCloudSynced: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 180f),
        label = "netlab_progress"
    )
    val activeStep = when (state.phase) {
        SpeedTestPhase.IDLE -> 0
        SpeedTestPhase.PING -> 1
        SpeedTestPhase.DOWNLOAD -> 2
        SpeedTestPhase.UPLOAD -> 3
        SpeedTestPhase.COMPLETED -> 4
        SpeedTestPhase.ERROR -> 0
    }

    val barColor by animateColorAsState(
        targetValue = when (state.phase) {
            SpeedTestPhase.PING -> WarningAmber
            SpeedTestPhase.DOWNLOAD -> MaterialTheme.colorScheme.primary
            SpeedTestPhase.UPLOAD -> VeltoIndigo
            SpeedTestPhase.COMPLETED -> ShieldEmerald
            SpeedTestPhase.ERROR -> DangerRose
            SpeedTestPhase.IDLE -> MaterialTheme.colorScheme.primary
        },
        label = "netlab_bar_color"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.phase.label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            state.isRunning -> "Active · ${String.format(Locale.US, "%.1f", state.bytesTransferredMb)} MB transferred"
                            state.phase == SpeedTestPhase.COMPLETED && isCloudSynced ->
                                "Result archived locally & synced to cloud"
                            state.phase == SpeedTestPhase.COMPLETED ->
                                "Result saved locally · sign in to sync daily to cloud"
                            else -> "Multi-stream HTTPS benchmark via ${state.serverLabel}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (state.isRunning) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = barColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (state.phase == SpeedTestPhase.PING) {
                                "${state.pingMs ?: "…"} ms"
                            } else {
                                "${formatMbps(state.liveSpeedMbps)} Mbps"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = barColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Clean 4-step progress stepper
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (state.phase == SpeedTestPhase.COMPLETED) 1f else animatedProgress)
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StepLabel("1. Latency", activeStep == 1, activeStep > 1, WarningAmber)
                    StepLabel("2. Download", activeStep == 2, activeStep > 2, MaterialTheme.colorScheme.primary)
                    StepLabel("3. Upload", activeStep == 3, activeStep > 3, VeltoIndigo)
                    StepLabel("4. Saved", false, activeStep >= 4, ShieldEmerald)
                }
            }

            if (state.errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DangerRose.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = DangerRose,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (state.isRunning) {
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DangerRose,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("speed_test_stop_button")
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Stop Diagnostic Test",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            } else {
                Button(
                    onClick = onStart,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("speed_test_start_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.phase == SpeedTestPhase.COMPLETED) "Run New Speed Test" else "Start Speed Test",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepLabel(
    text: String,
    isActive: Boolean,
    isDone: Boolean,
    accent: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (isDone) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (isActive || isDone) FontWeight.Bold else FontWeight.Medium
            ),
            color = when {
                isActive || isDone -> accent
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun NetLabTelemetryChartCard(state: NetworkSpeedTestState) {
    val downloadColor = MaterialTheme.colorScheme.primary
    val uploadColor = VeltoIndigo
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val downloadSamples = state.downloadSamplesMbps
    val uploadSamples = state.uploadSamplesMbps

    val maxSample = remember(downloadSamples, uploadSamples) {
        val peak = max(downloadSamples.maxOrNull() ?: 0.0, uploadSamples.maxOrNull() ?: 0.0)
        when {
            peak <= 10.0 -> 20.0
            peak <= 50.0 -> 60.0
            peak <= 100.0 -> 120.0
            else -> (peak * 1.18).roundToInt().toDouble()
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Throughput Telemetry",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChartLegendChip("DL", downloadColor, downloadSamples.size)
                    ChartLegendChip("UL", uploadColor, uploadSamples.size)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(158.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 10.dp, vertical = 12.dp)
            ) {
                if (downloadSamples.isEmpty() && uploadSamples.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = "No live samples yet",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Dual-series download and upload curves stream here during tests",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                } else {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                        // Horizontal dashed gridlines
                        for (i in 0..3) {
                            val y = h * (i / 3f)
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (i == 3) null else dash
                            )
                        }

                        fun drawSeries(samples: List<Double>, color: Color) {
                            if (samples.isEmpty()) return
                            val stepX = if (samples.size <= 1) w else w / (samples.size - 1).toFloat()
                            val points = samples.mapIndexed { idx, value ->
                                val x = if (samples.size == 1) w * 0.5f else idx * stepX
                                val norm = (value / maxSample).coerceIn(0.0, 1.0).toFloat()
                                val y = h - (norm * (h - 8f)) - 4f
                                Offset(x, y)
                            }

                            val linePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    val prev = points[i - 1]
                                    val curr = points[i]
                                    val midX = (prev.x + curr.x) / 2f
                                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                                }
                            }

                            val areaPath = Path().apply {
                                addPath(linePath)
                                lineTo(points.last().x, h)
                                lineTo(points.first().x, h)
                                close()
                            }

                            drawPath(
                                path = areaPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(color.copy(alpha = 0.24f), Color.Transparent),
                                    startY = 0f,
                                    endY = h
                                )
                            )
                            drawPath(
                                path = linePath,
                                color = color,
                                style = Stroke(
                                    width = 2.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )

                            val tip = points.last()
                            drawCircle(color = color.copy(alpha = 0.22f), radius = 7.dp.toPx(), center = tip)
                            drawCircle(color = color, radius = 3.5.dp.toPx(), center = tip)
                        }

                        drawSeries(downloadSamples, downloadColor)
                        drawSeries(uploadSamples, uploadColor)
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopStart)
                    ) {
                        Text(
                            text = "${maxSample.roundToInt()} Mbps",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "0 Mbps",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendChip(label: String, color: Color, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = if (count > 0) "$label ($count)" else label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NetLabReadinessCard(state: NetworkSpeedTestState) {
    val dl = state.downloadMbps ?: 0.0
    val ul = state.uploadMbps ?: 0.0
    val ping = state.pingMs ?: 999
    val hasResult = state.downloadMbps != null || state.pingMs != null

    val streamingRating = when {
        !hasResult -> "Pending" to MaterialTheme.colorScheme.onSurfaceVariant
        dl >= 25.0 -> "Ultra 4K" to ShieldEmerald
        dl >= 8.0 -> "1080p HD" to WarningAmber
        else -> "Standard" to DangerRose
    }
    val gamingRating = when {
        !hasResult -> "Pending" to MaterialTheme.colorScheme.onSurfaceVariant
        ping <= 45 -> "Low Lag" to ShieldEmerald
        ping <= 95 -> "Playable" to WarningAmber
        else -> "High Ping" to DangerRose
    }
    val videoRating = when {
        !hasResult -> "Pending" to MaterialTheme.colorScheme.onSurfaceVariant
        dl >= 5.0 && ul >= 3.0 -> "Crisp HD" to ShieldEmerald
        dl >= 2.0 && ul >= 1.0 -> "Stable" to WarningAmber
        else -> "Limited" to DangerRose
    }
    val webRating = when {
        !hasResult -> "Pending" to MaterialTheme.colorScheme.onSurfaceVariant
        dl >= 10.0 && ping <= 120 -> "Instant" to ShieldEmerald
        dl >= 2.0 -> "Smooth" to WarningAmber
        else -> "Slow" to DangerRose
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Experience Readiness",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ReadinessTile(Icons.Filled.LiveTv, "4K Streaming", streamingRating.first, streamingRating.second, Modifier.weight(1f))
                ReadinessTile(Icons.Filled.SportsEsports, "Online Gaming", gamingRating.first, gamingRating.second, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ReadinessTile(Icons.Filled.Videocam, "HD Video Calls", videoRating.first, videoRating.second, Modifier.weight(1f))
                ReadinessTile(Icons.Filled.Language, "Web Browsing", webRating.first, webRating.second, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReadinessTile(
    icon: ImageVector,
    title: String,
    rating: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f))
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = rating,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = tint,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NetLabDiagnosticsCard(state: NetworkSpeedTestState) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
            .testTag("speed_test_diagnostics_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Router,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Network & Device Specs",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            SpecRow("Test Endpoint", "${state.serverLabel} (${state.serverHost})")
            SpecRow("Server IP & Node", "${state.serverIp} · ${state.serverEdgeNode}")
            SpecRow("Public / Local IP", "${state.publicIp} / ${state.localIp}")
            SpecRow("Interface & Link", "${state.networkInterfaceName} · ${state.linkSpecsLabel}")
            SpecRow("DNS Servers", state.dnsServers)
            SpecRow("Device", listOf(state.deviceName, state.deviceOsLabel).filter { it.isNotBlank() }.joinToString(" · "), showDivider = false)
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String, showDivider: Boolean = true) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 104.dp).padding(end = 10.dp)
            )
            Text(
                text = value.ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (showDivider) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        }
    }
}

@Composable
private fun NetLabHistoryHeader(
    totalCount: Int,
    dayCount: Int,
    isCloudSynced: Boolean,
    dayGroups: List<DayHistoryGroup>,
    selectedDateFilter: String,
    onSelectDay: (String) -> Unit,
    onClearAll: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
            .padding(top = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Daily Network History",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        totalCount == 0 -> if (isCloudSynced) "Every test saves daily to your cloud archive" else "Every test saves daily on this device"
                        isCloudSynced -> "$totalCount saved across $dayCount day(s) · synced daily to cloud"
                        else -> "$totalCount saved across $dayCount day(s) · stored locally"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (totalCount > 0) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("speed_test_clear_history")
                ) {
                    Text(
                        text = "Clear All",
                        color = DangerRose,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }

        if (dayGroups.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "filter_all") {
                    FilterChip(
                        selected = selectedDateFilter == FILTER_ALL_DAYS,
                        onClick = { onSelectDay(FILTER_ALL_DAYS) },
                        label = { Text("All Days ($totalCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("netlab_filter_all")
                    )
                }
                items(dayGroups, key = { "filter_${it.dateKey}" }) { group ->
                    val shortTitle = group.displayTitle.substringBefore(" ·")
                    FilterChip(
                        selected = selectedDateFilter == group.dateKey,
                        onClick = { onSelectDay(group.dateKey) },
                        label = { Text("$shortTitle (${group.entries.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("netlab_filter_${group.dateKey}")
                    )
                }
            }
        }
    }
}

@Composable
private fun NetLabHistoryRow(
    entry: SpeedTestHistoryEntry,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
            .testTag("netlab_history_row_${entry.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
            ) {
                Icon(
                    imageVector = Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.networkLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = if (entry.syncedToCloud) Icons.Filled.CloudDone else Icons.Outlined.CloudQueue,
                        contentDescription = if (entry.syncedToCloud) "Saved in cloud" else "Saved locally",
                        tint = if (entry.syncedToCloud) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }

                val metaLine = listOf(entry.timestampLabel, entry.ispName, entry.locationLabel)
                    .filter { it.isNotBlank() && it != "Detecting..." && it != "Unknown ISP" }
                    .joinToString(" · ")
                Text(
                    text = metaLine.ifBlank { entry.publicIp.ifBlank { "Saved speed check" } },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = "↓ ${formatMbps(entry.downloadMbps)} Mbps",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "↑ ${formatMbps(entry.uploadMbps)} Mbps",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = VeltoIndigo
                    )
                    Text(
                        text = "${entry.pingMs} ms",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = WarningAmber
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("speed_test_delete_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete test result",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun NetLabEmptyHistoryCard(isCloudSynced: Boolean) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = if (isCloudSynced) Icons.Filled.CloudDone else Icons.Filled.NetworkCheck,
                contentDescription = null,
                tint = if (isCloudSynced) ShieldEmerald else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "No network tests archived yet",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isCloudSynced) {
                    "Run a test above to log download, upload, latency, and carrier details into your daily cloud archive."
                } else {
                    "Run a test above to save results by day on this device. Sign in to mirror every run to cloud sync."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun groupHistoryByDay(
    entries: List<SpeedTestHistoryEntry>,
    todayKey: String,
    yesterdayKey: String
): List<DayHistoryGroup> {
    if (entries.isEmpty()) return emptyList()
    return entries
        .sortedByDescending { it.testedAtMs }
        .groupBy { entry ->
            when {
                entry.dateKey.isNotBlank() -> entry.dateKey
                entry.testedAtMs > 0L -> formatDayKey(Date(entry.testedAtMs))
                else -> todayKey
            }
        }
        .toList()
        .sortedByDescending { it.first }
        .map { (key, list) ->
            val fallbackLabel = list.firstOrNull { it.dateLabel.isNotBlank() }?.dateLabel ?: key
            val title = when (key) {
                todayKey -> "Today · $fallbackLabel"
                yesterdayKey -> "Yesterday · $fallbackLabel"
                else -> fallbackLabel
            }
            DayHistoryGroup(
                dateKey = key,
                displayTitle = title,
                entries = list
            )
        }
}

private fun formatDayKey(date: Date): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
}

private fun formatMbps(value: Double): String {
    return if (value >= 100.0) {
        String.format(Locale.US, "%.0f", value)
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}
