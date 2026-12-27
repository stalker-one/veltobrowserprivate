package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.example.ui.theme.AmethystLight
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoCyanBright
import com.example.ui.theme.VeltoIndigo
import com.example.ui.theme.WarningAmber
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

private val TelemetryStageTop = Color(0xFF100B26)
private val TelemetryStageMid = Color(0xFF1A133C)
private val TelemetryStageBottom = Color(0xFF0A0818)
private val TelemetryScopeBg = Color(0xFF0C0A1E)

@Composable
fun NetworkSpeedTestScreen(
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val state by NetworkSpeedTestEngine.state.collectAsStateWithLifecycle()

    DisposableEffect(context) {
        NetworkSpeedTestEngine.startLiveObserving(context)
        onDispose {
            NetworkSpeedTestEngine.stopLiveObserving()
        }
    }

    val phaseAccent by animateColorAsState(
        targetValue = when (state.phase) {
            SpeedTestPhase.PING -> WarningAmber
            SpeedTestPhase.DOWNLOAD -> VeltoCyanBright
            SpeedTestPhase.UPLOAD -> AmethystLight
            SpeedTestPhase.COMPLETED -> ShieldEmerald
            SpeedTestPhase.ERROR -> DangerRose
            SpeedTestPhase.IDLE -> AmethystLight
        },
        label = "telemetry_phase_accent"
    )

    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ── Branded Cyber-Cockpit Hero Stage ──
        item(key = "telemetry_cockpit_hero") {
            VeltoTelemetryCockpit(
                state = state,
                phaseAccent = phaseAccent,
                onRefreshDiagnostics = { NetworkSpeedTestEngine.refreshNetworkInfo(context) },
                onStart = { NetworkSpeedTestEngine.startTest(context) },
                onStop = {
                    NetworkSpeedTestEngine.stopTest()
                    onShowToast("Speed test stopped")
                }
            )
        }

        // ── Bento Metric Cards with Scale Bar Indicators ──
        item(key = "telemetry_metrics_grid") {
            TelemetryBentoGrid(state = state)
        }

        // ── Real-Time Experience Readiness Matrix ──
        item(key = "telemetry_readiness") {
            ExperienceReadinessCard(state = state)
        }

        // ── Live Connection & Device Diagnostics ──
        item(key = "telemetry_diagnostics") {
            TelemetryDiagnosticsCard(state = state)
        }

        if (state.history.isNotEmpty()) {
            item(key = "telemetry_history_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 4.dp, end = 4.dp)
                ) {
                    Text(
                        text = "TELEMETRY LOG (${state.history.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "Down / Up ratio",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(
                items = state.history,
                key = { it.id }
            ) { entry ->
                TelemetryHistoryRow(entry = entry)
            }
        }
    }
}

@Composable
private fun VeltoTelemetryCockpit(
    state: NetworkSpeedTestState,
    phaseAccent: Color,
    onRefreshDiagnostics: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val isWifi = state.networkTypeLabel.contains("Wi-Fi", ignoreCase = true)
    val animatedFraction by animateFloatAsState(
        targetValue = speedToGaugeFraction(state.liveSpeedMbps),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "telemetry_needle"
    )
    val pulseTransition = rememberInfiniteTransition(label = "telemetry_live_dot")
    val liveDotAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_dot_alpha"
    )

    val gaugeBrushColors = when (state.phase) {
        SpeedTestPhase.PING -> listOf(WarningAmber, VeltoCyanBright)
        SpeedTestPhase.DOWNLOAD -> listOf(VeltoCyanBright, ShieldEmerald)
        SpeedTestPhase.UPLOAD -> listOf(VeltoIndigo, AmethystLight, Color(0xFFE879F9))
        SpeedTestPhase.COMPLETED -> listOf(VeltoCyanBright, ShieldEmerald)
        else -> listOf(VeltoIndigo, VeltoCyanBright)
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, phaseAccent.copy(alpha = 0.45f)),
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(TelemetryStageTop, TelemetryStageMid, TelemetryStageBottom)
                    )
                )
        ) {
            // Subtle dot-matrix telemetry backdrop
            Canvas(modifier = Modifier.matchParentSize()) {
                val gap = 22.dp.toPx()
                val dotColor = Color.White.copy(alpha = 0.055f)
                var x = gap / 2f
                while (x < size.width) {
                    var y = gap / 2f
                    while (y < size.height) {
                        drawCircle(dotColor, radius = 1.1.dp.toPx(), center = Offset(x, y))
                        y += gap
                    }
                    x += gap
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(phaseAccent.copy(alpha = 0.2f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.42f),
                        radius = size.width * 0.56f
                    ),
                    radius = size.width * 0.56f,
                    center = Offset(size.width * 0.5f, size.height * 0.42f)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                // Branded header strip
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(phaseAccent.copy(alpha = 0.16f))
                        ) {
                            Icon(
                                imageVector = if (isWifi) Icons.Filled.Wifi else Icons.Filled.CellTower,
                                contentDescription = null,
                                tint = phaseAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "VELTO TELEMETRY",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.2.sp
                                )
                                if (state.isRunning) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(phaseAccent.copy(alpha = liveDotAlpha))
                                    )
                                }
                            }
                            Text(
                                text = "${state.networkTypeLabel} · ${state.ispName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = state.publicIp,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Color.White.copy(alpha = 0.9f),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = onRefreshDiagnostics,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("speed_test_refresh_info")
                        ) {
                            if (state.isFetchingDiagnostics) {
                                CircularProgressIndicator(
                                    color = phaseAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh network info",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Phase Stepper Strip
                PhaseStepperBar(phase = state.phase, activeAccent = phaseAccent)

                Spacer(Modifier.height(10.dp))

                // Precision Dual-Ring Chronometer Gauge
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(236.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 15.dp.toPx()
                        val inset = strokePx / 2f + 16.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val topLeft = Offset(inset, inset)
                        val startAngle = 140f
                        val maxSweep = 260f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerTickR = size.minDimension / 2f - 4.dp.toPx()

                        // Outer 32-tick precision ring
                        for (step in 0..32) {
                            val fraction = step / 32f
                            val deg = startAngle + maxSweep * fraction
                            val rad = deg * (PI / 180.0)
                            val isMajor = step % 4 == 0
                            val tickLen = if (isMajor) 9.dp.toPx() else 4.5.dp.toPx()
                            val innerR = outerTickR - tickLen
                            val lit = fraction <= animatedFraction && animatedFraction > 0.01f
                            val tickColor = if (lit) {
                                phaseAccent.copy(alpha = if (isMajor) 0.95f else 0.7f)
                            } else {
                                Color.White.copy(alpha = if (isMajor) 0.25f else 0.12f)
                            }
                            drawLine(
                                color = tickColor,
                                start = Offset(
                                    center.x + (innerR * cos(rad)).toFloat(),
                                    center.y + (innerR * sin(rad)).toFloat()
                                ),
                                end = Offset(
                                    center.x + (outerTickR * cos(rad)).toFloat(),
                                    center.y + (outerTickR * sin(rad)).toFloat()
                                ),
                                strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.1.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Inner track
                        drawArc(
                            color = Color.White.copy(alpha = 0.09f),
                            startAngle = startAngle,
                            sweepAngle = maxSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        // Active glowing sweep arc
                        val activeSweep = (maxSweep * animatedFraction).coerceIn(0f, maxSweep)
                        if (activeSweep > 0.6f) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    colors = gaugeBrushColors.map { it.copy(alpha = 0.24f) } +
                                        gaugeBrushColors.first().copy(alpha = 0.24f),
                                    center = center
                                ),
                                startAngle = startAngle,
                                sweepAngle = activeSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx + 10.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(
                                    colors = gaugeBrushColors + gaugeBrushColors.first(),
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
                            val arcR = arcSize.width / 2f
                            val tip = Offset(
                                center.x + (arcR * cos(tipRad)).toFloat(),
                                center.y + (arcR * sin(tipRad)).toFloat()
                            )
                            drawCircle(
                                color = phaseAccent.copy(alpha = 0.45f),
                                radius = 10.dp.toPx(),
                                center = tip
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5.dp.toPx(),
                                center = tip
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text(
                            text = state.serverEdgeNode.uppercase(),
                            fontSize = 9.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val readout = when {
                            state.phase == SpeedTestPhase.PING -> state.pingMs?.toString() ?: "…"
                            state.phase == SpeedTestPhase.IDLE && state.downloadMbps != null ->
                                NetworkSpeedTestEngine.formatMbps(state.downloadMbps)
                            state.phase == SpeedTestPhase.IDLE -> "0.0"
                            else -> NetworkSpeedTestEngine.formatMbps(state.liveSpeedMbps)
                        }
                        Text(
                            text = readout,
                            fontSize = 50.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum")
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = phaseAccent.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (state.phase == SpeedTestPhase.PING) "MS PING" else "MBPS",
                                style = MaterialTheme.typography.labelSmall,
                                color = phaseAccent,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Scale ticks caption
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .width(196.dp)
                        .padding(bottom = 8.dp)
                ) {
                    listOf("0", "10", "50", "150", "500+").forEach { mark ->
                        Text(
                            text = mark,
                            fontSize = 9.sp,
                            color = Color.White.copy(alpha = 0.48f),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Peak pills when data exists
                if (state.peakDownloadMbps > 0.0 || state.peakUploadMbps > 0.0 || state.bytesTransferredMb > 0.0) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.peakDownloadMbps > 0.0) {
                            CockpitBadge(
                                text = "↓ ${NetworkSpeedTestEngine.formatMbps(state.peakDownloadMbps)} peak",
                                color = VeltoCyanBright
                            )
                        }
                        if (state.peakUploadMbps > 0.0) {
                            CockpitBadge(
                                text = "↑ ${NetworkSpeedTestEngine.formatMbps(state.peakUploadMbps)} peak",
                                color = AmethystLight
                            )
                        }
                        CockpitBadge(
                            text = String.format(Locale.US, "%.1f MB", state.bytesTransferredMb),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // Oscilloscope Real-Time Waveform Scope
                if (state.downloadSamplesMbps.size >= 2 || state.uploadSamplesMbps.size >= 2) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = TelemetryScopeBg,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                            ) {
                                val maxSample = maxOf(
                                    state.downloadSamplesMbps.maxOrNull() ?: 1.0,
                                    state.uploadSamplesMbps.maxOrNull() ?: 1.0,
                                    5.0
                                )
                                listOf(0.25f, 0.5f, 0.75f).forEach { ratio ->
                                    val y = size.height * ratio
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.08f),
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = 1f
                                    )
                                }

                                fun drawScopeTrace(samples: List<Double>, color: Color) {
                                    if (samples.size < 2) return
                                    val line = Path()
                                    val area = Path()
                                    val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                                    var lastPt = Offset.Zero
                                    samples.forEachIndexed { idx, value ->
                                        val x = idx * stepX
                                        val normY = (value / maxSample).toFloat().coerceIn(0f, 1f)
                                        val y = size.height - normY * (size.height - 10.dp.toPx()) - 5.dp.toPx()
                                        if (idx == 0) {
                                            line.moveTo(x, y)
                                            area.moveTo(x, size.height)
                                            area.lineTo(x, y)
                                        } else {
                                            line.lineTo(x, y)
                                            area.lineTo(x, y)
                                        }
                                        if (idx == samples.lastIndex) {
                                            lastPt = Offset(x, y)
                                            area.lineTo(x, size.height)
                                            area.close()
                                        }
                                    }
                                    drawPath(
                                        path = area,
                                        brush = Brush.verticalGradient(
                                            listOf(color.copy(alpha = 0.32f), Color.Transparent)
                                        )
                                    )
                                    drawPath(
                                        path = line,
                                        color = color,
                                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                                    )
                                    drawCircle(color.copy(alpha = 0.35f), radius = 6.dp.toPx(), center = lastPt)
                                    drawCircle(Color.White, radius = 2.8.dp.toPx(), center = lastPt)
                                }

                                drawScopeTrace(state.downloadSamplesMbps, VeltoCyanBright)
                                drawScopeTrace(state.uploadSamplesMbps, AmethystLight)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ScopeLegendDot("Download trace", VeltoCyanBright)
                                ScopeLegendDot("Upload trace", AmethystLight)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (state.errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DangerRose.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Text(
                        text = NetworkSpeedTestEngine.qualityLabel(state.downloadMbps, state.pingMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                if (state.isRunning) {
                    OutlinedButton(
                        onClick = onStop,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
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
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VeltoIndigo,
                            contentColor = Color.White
                        ),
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
                            text = if (state.phase == SpeedTestPhase.COMPLETED) "Run Diagnostics Again" else "Start Speed Test",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhaseStepperBar(phase: SpeedTestPhase, activeAccent: Color) {
    val steps = listOf(
        "PING" to SpeedTestPhase.PING,
        "DOWN" to SpeedTestPhase.DOWNLOAD,
        "UP" to SpeedTestPhase.UPLOAD,
        "DONE" to SpeedTestPhase.COMPLETED
    )
    val activeIdx = when (phase) {
        SpeedTestPhase.PING -> 0
        SpeedTestPhase.DOWNLOAD -> 1
        SpeedTestPhase.UPLOAD -> 2
        SpeedTestPhase.COMPLETED -> 3
        else -> -1
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        steps.forEachIndexed { idx, (label, _) ->
            val isDone = activeIdx > idx || phase == SpeedTestPhase.COMPLETED
            val isCurrent = activeIdx == idx && phase != SpeedTestPhase.COMPLETED
            val color = when {
                isCurrent -> activeAccent
                isDone -> ShieldEmerald
                else -> Color.White.copy(alpha = 0.25f)
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(color)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    fontSize = 9.sp,
                    fontWeight = if (isCurrent || isDone) FontWeight.ExtraBold else FontWeight.Medium,
                    color = if (isCurrent || isDone) Color.White else Color.White.copy(alpha = 0.45f),
                    letterSpacing = 0.6.sp
                )
            }
        }
    }
}

@Composable
private fun CockpitBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f))
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ScopeLegendDot(label: String, color: Color) {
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
            color = Color.White.copy(alpha = 0.72f)
        )
    }
}

@Composable
private fun TelemetryBentoGrid(state: NetworkSpeedTestState) {
    val dlFraction = ((state.downloadMbps ?: 0.0) / 150.0).toFloat().coerceIn(0f, 1f)
    val ulFraction = ((state.uploadMbps ?: 0.0) / 80.0).toFloat().coerceIn(0f, 1f)
    val pingFraction = state.pingMs?.let { (1f - (it / 220f)).coerceIn(0.1f, 1f) } ?: 0f
    val jitterFraction = state.jitterMs?.let { (1f - (it / 60f)).coerceIn(0.1f, 1f) } ?: 0f

    BoxWithConstraints(
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxWidth()
    ) {
        val wide = maxWidth >= 680.dp
        val tiles = listOf(
            TelemetryTileData(
                icon = Icons.Filled.ArrowDownward,
                label = "DOWNLOAD",
                value = NetworkSpeedTestEngine.formatMbps(state.downloadMbps),
                unit = "Mbps",
                caption = if (state.peakDownloadMbps > 0.0) "Peak ${NetworkSpeedTestEngine.formatMbps(state.peakDownloadMbps)}" else "Throughput",
                fraction = dlFraction,
                tint = VeltoCyanBright,
                active = state.phase == SpeedTestPhase.DOWNLOAD
            ),
            TelemetryTileData(
                icon = Icons.Filled.ArrowUpward,
                label = "UPLOAD",
                value = NetworkSpeedTestEngine.formatMbps(state.uploadMbps),
                unit = "Mbps",
                caption = if (state.peakUploadMbps > 0.0) "Peak ${NetworkSpeedTestEngine.formatMbps(state.peakUploadMbps)}" else "Upstream",
                fraction = ulFraction,
                tint = AmethystLight,
                active = state.phase == SpeedTestPhase.UPLOAD
            ),
            TelemetryTileData(
                icon = Icons.Filled.NetworkPing,
                label = "LATENCY",
                value = state.pingMs?.toString() ?: "—",
                unit = "ms",
                caption = "Round-trip RTT",
                fraction = pingFraction,
                tint = WarningAmber,
                active = state.phase == SpeedTestPhase.PING
            ),
            TelemetryTileData(
                icon = Icons.Filled.GraphicEq,
                label = "JITTER",
                value = state.jitterMs?.toString() ?: "—",
                unit = "ms",
                caption = "${state.packetLossPercent}% loss",
                fraction = jitterFraction,
                tint = ShieldEmerald,
                active = false
            )
        )

        if (wide) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                tiles.forEach { data ->
                    TelemetryBentoCard(data = data, modifier = Modifier.weight(1f))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TelemetryBentoCard(data = tiles[0], modifier = Modifier.weight(1f))
                    TelemetryBentoCard(data = tiles[1], modifier = Modifier.weight(1f))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TelemetryBentoCard(data = tiles[2], modifier = Modifier.weight(1f))
                    TelemetryBentoCard(data = tiles[3], modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private data class TelemetryTileData(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val unit: String,
    val caption: String,
    val fraction: Float,
    val tint: Color,
    val active: Boolean
)

@Composable
private fun TelemetryBentoCard(
    data: TelemetryTileData,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (data.active) 1.5.dp else 1.dp,
            color = if (data.active) data.tint else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = data.label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.6.sp
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(data.tint.copy(alpha = 0.14f))
                ) {
                    Icon(data.icon, contentDescription = data.label, tint = data.tint, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = data.value,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = data.unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            // Scale bar indicator
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (data.fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(data.fraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(data.tint)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = data.caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExperienceReadinessCard(state: NetworkSpeedTestState) {
    val dl = state.downloadMbps
    val ul = state.uploadMbps
    val ping = state.pingMs

    val hasData = dl != null || ping != null
    val streamGrade = when {
        dl == null -> "Untested"
        dl >= 25 -> "Ready"
        dl >= 8 -> "HD OK"
        else -> "Slow"
    }
    val gamingGrade = when {
        ping == null -> "Untested"
        ping <= 45 -> "Low Lag"
        ping <= 95 -> "Playable"
        else -> "High Ping"
    }
    val callGrade = when {
        dl == null || ul == null -> "Untested"
        dl >= 5 && ul >= 3 && (ping ?: 999) <= 120 -> "Smooth"
        dl >= 2 -> "Fair"
        else -> "Limited"
    }
    val webGrade = when {
        dl == null -> "Untested"
        dl >= 10 -> "Instant"
        dl >= 3 -> "Good"
        else -> "Basic"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxWidth()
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
                    text = "CONNECTION READINESS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.7.sp
                )
                Text(
                    text = if (hasData) "Live measured" else "Run test to score",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ReadinessBadge(Icons.Filled.LiveTv, "4K Stream", streamGrade, readinessColor(streamGrade), Modifier.weight(1f))
                ReadinessBadge(Icons.Filled.SportsEsports, "Gaming", gamingGrade, readinessColor(gamingGrade), Modifier.weight(1f))
                ReadinessBadge(Icons.Filled.Videocam, "HD Calls", callGrade, readinessColor(callGrade), Modifier.weight(1f))
                ReadinessBadge(Icons.Filled.Public, "Browsing", webGrade, readinessColor(webGrade), Modifier.weight(1f))
            }
        }
    }
}

private fun readinessColor(grade: String): Color = when (grade) {
    "Ready", "Low Lag", "Smooth", "Instant" -> ShieldEmerald
    "HD OK", "Playable", "Fair", "Good" -> WarningAmber
    "Untested" -> Color(0xFF94A3B8)
    else -> DangerRose
}

@Composable
private fun ReadinessBadge(
    icon: ImageVector,
    label: String,
    grade: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
        ) {
            Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = grade,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TelemetryDiagnosticsCard(state: NetworkSpeedTestState) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxWidth()
            .testTag("speed_test_diagnostics_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(ShieldEmerald)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "NETWORK & HARDWARE SPECS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.7.sp
                )
            }

            TelemetrySpecRow(
                icon = Icons.Filled.Dns,
                label = "Test Endpoint",
                primaryValue = "${state.serverLabel} (${state.serverEdgeNode})",
                secondaryValue = "${state.serverHost} · IP ${state.serverIp} · ${state.protocolLabel}",
                tint = VeltoIndigo
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            TelemetrySpecRow(
                icon = Icons.Filled.Language,
                label = "Public & Local IP",
                primaryValue = "Public: ${state.publicIp}",
                secondaryValue = "Local: ${state.localIp} · ${state.locationLabel}",
                tint = VeltoCyanBright
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            TelemetrySpecRow(
                icon = Icons.Filled.Router,
                label = "Carrier & Interface",
                primaryValue = "${state.networkTypeLabel} · ${state.ispName}",
                secondaryValue = "${state.networkInterfaceName} · DNS ${state.dnsServers} · ${state.linkSpecsLabel}",
                tint = ShieldEmerald
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            TelemetrySpecRow(
                icon = Icons.Filled.PhoneAndroid,
                label = "Client Device",
                primaryValue = state.deviceName.ifBlank { "Android Device" },
                secondaryValue = state.deviceOsLabel.ifBlank { "Velto-Browser Native Engine" },
                tint = AmethystLight
            )
        }
    }
}

@Composable
private fun TelemetrySpecRow(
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
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f))
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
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
private fun TelemetryHistoryRow(entry: SpeedTestHistoryEntry) {
    val total = (entry.downloadMbps + entry.uploadMbps).coerceAtLeast(0.1)
    val downWeight = (entry.downloadMbps / total).toFloat().coerceIn(0.08f, 0.92f)
    val upWeight = (1f - downWeight).coerceAtLeast(0.08f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.networkLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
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
                    Text(
                        text = "↓ ${NetworkSpeedTestEngine.formatMbps(entry.downloadMbps)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = VeltoCyanBright,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "↑ ${NetworkSpeedTestEngine.formatMbps(entry.uploadMbps)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = AmethystLight,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            // Ratio bar indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxWidth().height(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(downWeight)
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(VeltoCyanBright)
                )
                Box(
                    modifier = Modifier
                        .weight(upWeight)
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(AmethystLight)
                )
            }
        }
    }
}

private fun speedToGaugeFraction(mbps: Double): Float {
    if (mbps <= 0.0) return 0f
    val maxLog = ln(501.0)
    return (ln(mbps.coerceAtMost(500.0) + 1.0) / maxLog).toFloat().coerceIn(0f, 1f)
}
