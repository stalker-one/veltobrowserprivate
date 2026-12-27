package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Equalizer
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

private val PulseSurfaceTop = Color(0xFF0A141C)
private val PulseSurfaceMid = Color(0xFF0F1F2B)
private val PulseSurfaceBottom = Color(0xFF081018)
private val PulseDeckBg = Color(0xFF060E15)
private val PulseVioletPeak = Color(0xFFC084FC)
private val PulseCoral = Color(0xFFF87171)

private const val SPECTRUM_BAR_COUNT = 28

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
            SpeedTestPhase.IDLE -> ShieldEmerald
        },
        label = "pulse_phase_accent"
    )

    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ── Velto Pulse Horizontal Spectrum Analyzer Hero ──
        item(key = "velto_pulse_hero") {
            VeltoPulseHeroCard(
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

        // ── Bento Metric Cards with Left Accent Bar & Scale Track ──
        item(key = "velto_pulse_metrics_grid") {
            PulseBentoGrid(state = state)
        }

        // ── Real-Time Experience Readiness Matrix ──
        item(key = "velto_pulse_readiness") {
            ExperienceReadinessCard(state = state)
        }

        // ── Live Connection & Device Diagnostics ──
        item(key = "velto_pulse_diagnostics") {
            PulseDiagnosticsCard(state = state)
        }

        if (state.history.isNotEmpty()) {
            item(key = "velto_pulse_history_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 4.dp, end = 4.dp)
                ) {
                    Text(
                        text = "PULSE LOG (${state.history.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "Down / Up balance",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(
                items = state.history,
                key = { it.id }
            ) { entry ->
                PulseHistoryRow(entry = entry)
            }
        }
    }
}

@Composable
private fun VeltoPulseHeroCard(
    state: NetworkSpeedTestState,
    phaseAccent: Color,
    onRefreshDiagnostics: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val isWifi = state.networkTypeLabel.contains("Wi-Fi", ignoreCase = true)
    val pulseTransition = rememberInfiniteTransition(label = "velto_pulse_wave")
    val wavePhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state.isRunning) 1150 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_wave_phase"
    )
    val liveDotAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_dot_alpha"
    )

    val scoreValue = computeConnectionScore(state)
    val readoutText = when {
        state.phase == SpeedTestPhase.PING -> state.pingMs?.toString() ?: "…"
        state.phase == SpeedTestPhase.IDLE && state.downloadMbps != null ->
            NetworkSpeedTestEngine.formatMbps(state.downloadMbps)
        state.phase == SpeedTestPhase.IDLE -> "0.0"
        state.phase == SpeedTestPhase.COMPLETED && state.downloadMbps != null ->
            NetworkSpeedTestEngine.formatMbps(state.downloadMbps)
        else -> NetworkSpeedTestEngine.formatMbps(state.liveSpeedMbps)
    }
    val readoutUnit = when {
        state.phase == SpeedTestPhase.PING -> "MS PING"
        state.phase == SpeedTestPhase.UPLOAD -> "MBPS UP"
        state.phase == SpeedTestPhase.DOWNLOAD -> "MBPS DOWN"
        else -> "MBPS"
    }
    val statusBadge = when (state.phase) {
        SpeedTestPhase.PING -> "PROBING LATENCY"
        SpeedTestPhase.DOWNLOAD -> "DOWNSTREAM ACTIVE"
        SpeedTestPhase.UPLOAD -> "UPSTREAM ACTIVE"
        SpeedTestPhase.COMPLETED -> "MEASURED"
        SpeedTestPhase.ERROR -> "CHECK LINK"
        SpeedTestPhase.IDLE -> "STANDBY"
    }

    val dlProgress by animateFloatAsState(
        targetValue = when {
            state.phase == SpeedTestPhase.COMPLETED -> 1f
            state.phase == SpeedTestPhase.UPLOAD -> 1f
            state.phase == SpeedTestPhase.DOWNLOAD ->
                (state.downloadSamplesMbps.size / 14f).coerceIn(0.14f, 0.96f)
            state.downloadMbps != null -> speedToScaleFraction(state.downloadMbps)
            else -> 0f
        },
        animationSpec = spring(stiffness = 220f),
        label = "dl_channel_progress"
    )
    val ulProgress by animateFloatAsState(
        targetValue = when {
            state.phase == SpeedTestPhase.COMPLETED -> 1f
            state.phase == SpeedTestPhase.UPLOAD ->
                (state.uploadSamplesMbps.size / 12f).coerceIn(0.14f, 0.96f)
            state.uploadMbps != null -> speedToScaleFraction(state.uploadMbps)
            else -> 0f
        },
        animationSpec = spring(stiffness = 220f),
        label = "ul_channel_progress"
    )

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, phaseAccent.copy(alpha = 0.4f)),
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(PulseSurfaceTop, PulseSurfaceMid, PulseSurfaceBottom)
                    )
                )
        ) {
            // Subtle horizontal scanline glow backdrop (no circles/dials)
            Canvas(modifier = Modifier.matchParentSize()) {
                val step = 18.dp.toPx()
                val lineColor = Color.White.copy(alpha = 0.032f)
                var y = step
                while (y < size.height) {
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            phaseAccent.copy(alpha = 0.14f),
                            Color.Transparent,
                            VeltoIndigo.copy(alpha = 0.1f)
                        )
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height * 0.55f)
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                // ── Top Branded Strip ──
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
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(phaseAccent.copy(alpha = 0.16f))
                        ) {
                            Icon(
                                imageVector = if (isWifi) Icons.Filled.Equalizer else Icons.Filled.CellTower,
                                contentDescription = "Velto Pulse",
                                tint = phaseAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "VELTO PULSE",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.3.sp
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.isRunning) phaseAccent.copy(alpha = liveDotAlpha)
                                            else phaseAccent.copy(alpha = 0.7f)
                                        )
                                )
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
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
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

                // ── Horizontal Live Readout + Action Control ──
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = phaseAccent.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = statusBadge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = phaseAccent,
                                letterSpacing = 0.9.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = readoutText,
                                fontSize = 48.sp,
                                lineHeight = 50.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum")
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = readoutUnit,
                                style = MaterialTheme.typography.labelMedium,
                                color = phaseAccent,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        Text(
                            text = "${state.serverEdgeNode} · ${NetworkSpeedTestEngine.qualityLabel(state.downloadMbps, state.pingMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    if (state.isRunning) {
                        OutlinedButton(
                            onClick = onStop,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PulseCoral),
                            border = BorderStroke(1.2.dp, DangerRose),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("speed_test_stop_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onStart,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = phaseAccent,
                                contentColor = Color(0xFF041016)
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("speed_test_start_button")
                        ) {
                            Icon(
                                imageVector = if (state.phase == SpeedTestPhase.COMPLETED) {
                                    Icons.Filled.Refresh
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = "Start speed test",
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.phase == SpeedTestPhase.COMPLETED) "Retest" else "Run Pulse",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                // ── 28-Bar Animated Spectrum Equalizer Deck ──
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PulseDeckBg,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        SpectrumEqualizerCanvas(
                            state = state,
                            wavePhase = wavePhase,
                            phaseAccent = phaseAccent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DeckLegendChip("Download", VeltoCyanBright)
                                DeckLegendChip("Upload", AmethystLight)
                            }
                            Text(
                                text = if (state.bytesTransferredMb > 0.0) {
                                    String.format(Locale.US, "%.1f MB sampled", state.bytesTransferredMb)
                                } else {
                                    "28-band live signal deck"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Color.White.copy(alpha = 0.62f)
                            )
                        }
                    }
                }

                // ── 4-Stage Horizontal Ribbon Bar ──
                PulseStageRibbon(
                    phase = state.phase,
                    pingMs = state.pingMs,
                    downloadMbps = state.downloadMbps,
                    uploadMbps = state.uploadMbps,
                    score = scoreValue,
                    activeAccent = phaseAccent
                )

                // ── Dual-Channel Horizontal Progress Track ──
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    DualChannelTrackRow(
                        label = "DOWN",
                        progress = dlProgress,
                        barColors = listOf(VeltoCyanBright, ShieldEmerald),
                        badgeText = if (state.peakDownloadMbps > 0.0) {
                            "Peak ${NetworkSpeedTestEngine.formatMbps(state.peakDownloadMbps)} Mbps"
                        } else {
                            "Awaiting sample"
                        }
                    )
                    DualChannelTrackRow(
                        label = "UP",
                        progress = ulProgress,
                        barColors = listOf(VeltoIndigo, AmethystLight, PulseVioletPeak),
                        badgeText = if (state.peakUploadMbps > 0.0) {
                            "Peak ${NetworkSpeedTestEngine.formatMbps(state.peakUploadMbps)} Mbps"
                        } else {
                            "Awaiting sample"
                        }
                    )
                }

                if (state.errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DangerRose.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpectrumEqualizerCanvas(
    state: NetworkSpeedTestState,
    wavePhase: Float,
    phaseAccent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val barCount = SPECTRUM_BAR_COUNT
        val gapPx = 4.dp.toPx()
        val totalGap = gapPx * (barCount - 1)
        val barWidth = ((size.width - totalGap) / barCount).coerceAtLeast(3.dp.toPx())
        val maxBarHeight = size.height - 10.dp.toPx()
        val baseY = size.height - 2.dp.toPx()
        val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        // Subtle horizontal reference gridlines
        listOf(0.25f, 0.5f, 0.75f).forEach { ratio ->
            val y = baseY - maxBarHeight * ratio
            drawLine(
                color = Color.White.copy(alpha = 0.065f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
        }

        val dlSamples = state.downloadSamplesMbps
        val ulSamples = state.uploadSamplesMbps
        val maxSample = maxOf(
            dlSamples.maxOrNull() ?: 0.0,
            ulSamples.maxOrNull() ?: 0.0,
            state.liveSpeedMbps,
            10.0
        )

        for (i in 0 until barCount) {
            val x = i * (barWidth + gapPx)
            val normIndex = i.toFloat() / (barCount - 1).coerceAtLeast(1)

            val (barFraction, topColor, bottomColor, showCap) = when (state.phase) {
                SpeedTestPhase.PING -> {
                    val wave = 0.5f + 0.5f * sin(wavePhase - i * 0.42f).toFloat()
                    val h = 0.14f + wave * 0.48f
                    SpectrumBarSpec(h, WarningAmber, WarningAmber.copy(alpha = 0.25f), wave > 0.78f)
                }

                SpeedTestPhase.DOWNLOAD -> {
                    val sampleVal = sampleAtIndex(dlSamples, i, barCount)
                    val shimmer = 0.06f * sin(wavePhase + i * 0.5f).toFloat()
                    val raw = if (sampleVal != null) {
                        (sampleVal / maxSample).toFloat()
                    } else {
                        speedToScaleFraction(state.liveSpeedMbps) * (0.45f + 0.55f * abs(sin(wavePhase + i * 0.35f).toFloat()))
                    }
                    val h = (raw + shimmer).coerceIn(0.12f, 0.96f)
                    SpectrumBarSpec(h, ShieldEmerald, VeltoCyanBright.copy(alpha = 0.35f), true)
                }

                SpeedTestPhase.UPLOAD -> {
                    val isRightHalf = i >= barCount / 2
                    val sampleVal = if (isRightHalf) {
                        sampleAtIndex(ulSamples, i - barCount / 2, barCount / 2)
                    } else {
                        sampleAtIndex(dlSamples, i, barCount / 2)
                    }
                    val shimmer = 0.05f * sin(wavePhase + i * 0.55f).toFloat()
                    val raw = if (sampleVal != null) {
                        (sampleVal / maxSample).toFloat()
                    } else if (isRightHalf) {
                        speedToScaleFraction(state.liveSpeedMbps) * (0.4f + 0.6f * abs(sin(wavePhase + i * 0.4f).toFloat()))
                    } else {
                        0.16f
                    }
                    val h = (raw + shimmer).coerceIn(0.12f, 0.96f)
                    if (isRightHalf) {
                        SpectrumBarSpec(h, PulseVioletPeak, VeltoIndigo.copy(alpha = 0.35f), true)
                    } else {
                        SpectrumBarSpec(h, ShieldEmerald.copy(alpha = 0.72f), VeltoCyanBright.copy(alpha = 0.25f), false)
                    }
                }

                SpeedTestPhase.COMPLETED -> {
                    val split = barCount / 2
                    val isRight = i >= split
                    val sampleVal = if (isRight) {
                        sampleAtIndex(ulSamples, i - split, barCount - split)
                            ?: state.uploadMbps
                    } else {
                        sampleAtIndex(dlSamples, i, split)
                            ?: state.downloadMbps
                    }
                    val raw = if (sampleVal != null) (sampleVal / maxSample).toFloat() else 0.12f
                    val h = raw.coerceIn(0.12f, 0.94f)
                    if (isRight) {
                        SpectrumBarSpec(h, PulseVioletPeak, AmethystLight.copy(alpha = 0.3f), true)
                    } else {
                        SpectrumBarSpec(h, ShieldEmerald, VeltoCyanBright.copy(alpha = 0.3f), true)
                    }
                }

                SpeedTestPhase.ERROR -> {
                    val wave = 0.5f + 0.5f * sin(wavePhase * 0.5f + i * 0.45f).toFloat()
                    SpectrumBarSpec(0.1f + wave * 0.18f, DangerRose.copy(alpha = 0.75f), DangerRose.copy(alpha = 0.18f), false)
                }

                SpeedTestPhase.IDLE -> {
                    val envelope = 0.45f + 0.55f * sin(normIndex * PI).toFloat()
                    val breathe = 0.5f + 0.5f * sin(wavePhase + i * 0.34f).toFloat()
                    val h = (0.10f + envelope * breathe * 0.28f).coerceIn(0.08f, 0.44f)
                    SpectrumBarSpec(h, phaseAccent.copy(alpha = 0.62f), VeltoCyanBright.copy(alpha = 0.16f), false)
                }
            }

            val barH = maxBarHeight * barFraction
            val barTop = baseY - barH

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(topColor, bottomColor),
                    startY = barTop,
                    endY = baseY
                ),
                topLeft = Offset(x, barTop),
                size = Size(barWidth, barH),
                cornerRadius = corner
            )

            // Floating signal peak cap dash
            if (showCap) {
                val capY = (barTop - 5.dp.toPx()).coerceAtLeast(1.dp.toPx())
                drawRoundRect(
                    color = topColor.copy(alpha = 0.92f),
                    topLeft = Offset(x, capY),
                    size = Size(barWidth, 2.2.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}

private data class SpectrumBarSpec(
    val fraction: Float,
    val topColor: Color,
    val bottomColor: Color,
    val showCap: Boolean
)

private fun sampleAtIndex(samples: List<Double>, index: Int, bucketCount: Int): Double? {
    if (samples.isEmpty()) return null
    if (samples.size == 1) return samples.first()
    val pos = (index.toFloat() / (bucketCount - 1).coerceAtLeast(1)) * (samples.size - 1)
    val lo = pos.toInt().coerceIn(0, samples.lastIndex)
    val hi = (lo + 1).coerceIn(0, samples.lastIndex)
    val t = pos - lo
    return samples[lo] + (samples[hi] - samples[lo]) * t
}

@Composable
private fun DeckLegendChip(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(3.dp))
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
private fun PulseStageRibbon(
    phase: SpeedTestPhase,
    pingMs: Int?,
    downloadMbps: Double?,
    uploadMbps: Double?,
    score: Int?,
    activeAccent: Color
) {
    val activeIdx = when (phase) {
        SpeedTestPhase.PING -> 0
        SpeedTestPhase.DOWNLOAD -> 1
        SpeedTestPhase.UPLOAD -> 2
        SpeedTestPhase.COMPLETED -> 3
        else -> -1
    }

    val stages = listOf(
        StageItem("LATENCY", pingMs?.let { "$it ms" } ?: "—"),
        StageItem("DOWN", downloadMbps?.let { NetworkSpeedTestEngine.formatMbps(it) } ?: "—"),
        StageItem("UP", uploadMbps?.let { NetworkSpeedTestEngine.formatMbps(it) } ?: "—"),
        StageItem("SCORE", score?.let { "$it/100" } ?: "—")
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        stages.forEachIndexed { idx, item ->
            val isCurrent = activeIdx == idx && phase != SpeedTestPhase.COMPLETED
            val isCompleted = activeIdx > idx || phase == SpeedTestPhase.COMPLETED
            val accent = when {
                isCurrent -> activeAccent
                isCompleted -> ShieldEmerald
                else -> Color.White.copy(alpha = 0.25f)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isCurrent) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.055f),
                border = BorderStroke(
                    width = if (isCurrent) 1.2.dp else 1.dp,
                    color = if (isCurrent) accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f)
                ),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = item.label,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isCurrent || isCompleted) accent else Color.White.copy(alpha = 0.48f),
                        letterSpacing = 0.6.sp,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.value,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCurrent || isCompleted) Color.White else Color.White.copy(alpha = 0.58f),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class StageItem(val label: String, val value: String)

@Composable
private fun DualChannelTrackRow(
    label: String,
    progress: Float,
    barColors: List<Color>,
    badgeText: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White.copy(alpha = 0.68f),
            letterSpacing = 0.7.sp,
            modifier = Modifier.width(34.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.09f))
        ) {
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Brush.horizontalGradient(barColors))
                )
            }
        }
        Text(
            text = badgeText,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.76f),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1
        )
    }
}

@Composable
private fun PulseBentoGrid(state: NetworkSpeedTestState) {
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
            PulseTileData(
                icon = Icons.Filled.ArrowDownward,
                label = "DOWNLOAD",
                value = NetworkSpeedTestEngine.formatMbps(state.downloadMbps),
                unit = "Mbps",
                caption = if (state.peakDownloadMbps > 0.0) {
                    "Peak ${NetworkSpeedTestEngine.formatMbps(state.peakDownloadMbps)}"
                } else "Downstream rate",
                fraction = dlFraction,
                tint = VeltoCyanBright,
                active = state.phase == SpeedTestPhase.DOWNLOAD
            ),
            PulseTileData(
                icon = Icons.Filled.ArrowUpward,
                label = "UPLOAD",
                value = NetworkSpeedTestEngine.formatMbps(state.uploadMbps),
                unit = "Mbps",
                caption = if (state.peakUploadMbps > 0.0) {
                    "Peak ${NetworkSpeedTestEngine.formatMbps(state.peakUploadMbps)}"
                } else "Upstream rate",
                fraction = ulFraction,
                tint = AmethystLight,
                active = state.phase == SpeedTestPhase.UPLOAD
            ),
            PulseTileData(
                icon = Icons.Filled.NetworkPing,
                label = "LATENCY",
                value = state.pingMs?.toString() ?: "—",
                unit = "ms",
                caption = "Round-trip RTT",
                fraction = pingFraction,
                tint = WarningAmber,
                active = state.phase == SpeedTestPhase.PING
            ),
            PulseTileData(
                icon = Icons.Filled.GraphicEq,
                label = "JITTER",
                value = state.jitterMs?.toString() ?: "—",
                unit = "ms",
                caption = "${state.packetLossPercent}% packet loss",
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
                    PulseBentoCard(data = data, modifier = Modifier.weight(1f))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PulseBentoCard(data = tiles[0], modifier = Modifier.weight(1f))
                    PulseBentoCard(data = tiles[1], modifier = Modifier.weight(1f))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PulseBentoCard(data = tiles[2], modifier = Modifier.weight(1f))
                    PulseBentoCard(data = tiles[3], modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private data class PulseTileData(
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
private fun PulseBentoCard(
    data: PulseTileData,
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
        Row(modifier = Modifier.fillMaxWidth()) {
            // Left vertical accent rail
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(114.dp)
                    .background(
                        if (data.active) data.tint else data.tint.copy(alpha = 0.45f)
                    )
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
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
                    Icon(
                        imageVector = data.icon,
                        contentDescription = data.label,
                        tint = data.tint,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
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
                Spacer(Modifier.height(5.dp))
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
                    text = if (hasData) "Live measured" else "Run Pulse to score",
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
private fun PulseDiagnosticsCard(state: NetworkSpeedTestState) {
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

            PulseSpecRow(
                icon = Icons.Filled.Dns,
                label = "Test Endpoint",
                primaryValue = "${state.serverLabel} (${state.serverEdgeNode})",
                secondaryValue = "${state.serverHost} · IP ${state.serverIp} · ${state.protocolLabel}",
                tint = VeltoIndigo
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            PulseSpecRow(
                icon = Icons.Filled.Language,
                label = "Public & Local IP",
                primaryValue = "Public: ${state.publicIp}",
                secondaryValue = "Local: ${state.localIp} · ${state.locationLabel}",
                tint = VeltoCyanBright
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            PulseSpecRow(
                icon = Icons.Filled.Router,
                label = "Carrier & Interface",
                primaryValue = "${state.networkTypeLabel} · ${state.ispName}",
                secondaryValue = "${state.networkInterfaceName} · DNS ${state.dnsServers} · ${state.linkSpecsLabel}",
                tint = ShieldEmerald
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            PulseSpecRow(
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
private fun PulseSpecRow(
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
private fun PulseHistoryRow(entry: SpeedTestHistoryEntry) {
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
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

private fun speedToScaleFraction(mbps: Double): Float {
    if (mbps <= 0.0) return 0f
    val maxLog = ln(501.0)
    return (ln(mbps.coerceAtMost(500.0) + 1.0) / maxLog).toFloat().coerceIn(0f, 1f)
}

private fun computeConnectionScore(state: NetworkSpeedTestState): Int? {
    val dl = state.downloadMbps ?: return null
    val ul = state.uploadMbps ?: return null
    val ping = state.pingMs ?: return null
    val dlPts = (speedToScaleFraction(dl) * 55f)
    val ulPts = (speedToScaleFraction(ul) * 25f)
    val pingPts = (1f - (ping / 220f)).coerceIn(0f, 1f) * 20f
    return (dlPts + ulPts + pingPts).roundToInt().coerceIn(0, 100)
}
