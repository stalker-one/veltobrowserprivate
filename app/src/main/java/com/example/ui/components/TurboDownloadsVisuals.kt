package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DangerRose
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.VeltoCyanBright
import com.example.ui.theme.WarningAmber
import java.util.Locale
import kotlin.math.roundToInt

private data class ThrottlePreset(val kbps: Int, val label: String)

private val THROTTLE_PRESETS = listOf(
    ThrottlePreset(0, "Unlimited"),
    ThrottlePreset(512, "512 KB/s"),
    ThrottlePreset(1024, "1 MB/s"),
    ThrottlePreset(2048, "2 MB/s"),
    ThrottlePreset(5120, "5 MB/s"),
    ThrottlePreset(10240, "10 MB/s")
)

fun formatThroughputSpeed(bytesPerSec: Long): String {
    val safe = bytesPerSec.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB/s", safe / (1024f * 1024f))
        safe >= 1024L -> String.format(Locale.US, "%.0f KB/s", safe / 1024f)
        safe > 0L -> "$safe B/s"
        else -> "0 B/s"
    }
}

fun formatThrottleLimit(speedLimitKbps: Int): String = when {
    speedLimitKbps <= 0 -> "Unlimited"
    speedLimitKbps >= 1024 -> {
        val mb = speedLimitKbps / 1024f
        if (mb % 1f == 0f) "${mb.toInt()} MB/s" else String.format(Locale.US, "%.1f MB/s", mb)
    }
    else -> "$speedLimitKbps KB/s"
}

fun formatDownloadEta(remainingMb: Float, speedBytesPerSec: Long): String {
    if (remainingMb <= 0f || speedBytesPerSec <= 0L) return ""
    val remainingBytes = remainingMb * 1024f * 1024f
    val seconds = (remainingBytes / speedBytesPerSec.toFloat()).roundToInt().coerceAtLeast(1)
    return when {
        seconds < 60 -> "${seconds}s left"
        seconds < 3600 -> {
            val m = seconds / 60
            val s = seconds % 60
            if (s == 0) "${m}m left" else "${m}m ${s}s left"
        }
        else -> {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            "${h}h ${m}m left"
        }
    }
}

@Composable
fun TurboThroughputHeroCard(
    speedHistory: List<Long>,
    aggregateSpeedBytesPerSec: Long,
    peakSpeedBytesPerSec: Long,
    activeCount: Int,
    queuedCount: Int,
    pausedCount: Int,
    failedCount: Int,
    completedCount: Int,
    overallDownloadedMb: Float,
    overallTotalMb: Float,
    speedLimitKbps: Int,
    onStartAll: () -> Unit,
    onPauseAll: () -> Unit,
    onRetryFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = activeCount > 0
    val pulseTransition = rememberInfiniteTransition(label = "turbo_live_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val rawProgress = if (overallTotalMb > 0f) (overallDownloadedMb / overallTotalMb).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 360),
        label = "overall_progress"
    )
    val remainingMb = (overallTotalMb - overallDownloadedMb).coerceAtLeast(0f)
    val etaText = if (isLive && remainingMb > 0f && aggregateSpeedBytesPerSec > 0L) {
        formatDownloadEta(remainingMb, aggregateSpeedBytesPerSec)
    } else ""

    val borderColor by animateColorAsState(
        targetValue = if (isLive) VeltoCyanBright.copy(alpha = 0.5f) else VeltoBlue.copy(alpha = 0.25f),
        animationSpec = tween(300),
        label = "hero_border"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("turbo_hero_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            DarkBackground,
                            Color(0xFF0E1D33),
                            Color(0xFF0B2630)
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Top speed & status row
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isLive) VeltoCyanBright.copy(alpha = pulseAlpha)
                                        else ShieldEmerald.copy(alpha = 0.75f)
                                    )
                            )
                            Text(
                                text = when {
                                    isLive -> "TURBO LIVE · $activeCount ACTIVE"
                                    queuedCount > 0 -> "QUEUE WAITING · $queuedCount"
                                    pausedCount > 0 -> "$pausedCount PAUSED"
                                    else -> "TURBO ENGINE READY"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLive) VeltoCyanBright else DarkTextSecondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = formatThroughputSpeed(aggregateSpeedBytesPerSec),
                            style = MaterialTheme.typography.headlineMedium,
                            color = DarkTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.testTag("turbo_live_speed_text")
                        )
                        Text(
                            text = buildString {
                                append("Peak ${formatThroughputSpeed(peakSpeedBytesPerSec)}")
                                if (etaText.isNotBlank()) append(" · $etaText")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DarkTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Throttle cap pill
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (speedLimitKbps > 0) WarningAmber.copy(alpha = 0.16f)
                        else VeltoCyan.copy(alpha = 0.16f),
                        border = BorderStroke(
                            1.dp,
                            if (speedLimitKbps > 0) WarningAmber.copy(alpha = 0.4f)
                            else VeltoCyanBright.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (speedLimitKbps > 0) Icons.Filled.Speed else Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = if (speedLimitKbps > 0) WarningAmber else VeltoCyanBright,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = formatThrottleLimit(speedLimitKbps),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (speedLimitKbps > 0) WarningAmber else VeltoCyanBright,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Real-time throughput sparkline canvas
                ThroughputSparkline(
                    samples = speedHistory,
                    isLive = isLive,
                    capBytesPerSec = if (speedLimitKbps > 0) speedLimitKbps * 1024L else 0L,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .testTag("turbo_speed_chart")
                )

                // Overall progress bar (when there is any sized pending/active transfer)
                if (overallTotalMb > 0f && (activeCount > 0 || pausedCount > 0 || queuedCount > 0)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Queue progress · %.1f MB / %.1f MB",
                                    overallDownloadedMb,
                                    overallTotalMb
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = DarkTextSecondary
                            )
                            Text(
                                text = "${(animatedProgress * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = VeltoCyanBright,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(VeltoBlue, VeltoCyanBright)
                                        )
                                    )
                            )
                        }
                    }
                }

                // Counts strip + quick batch action pills
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HeroMetricDot(color = VeltoCyanBright, label = "Active", count = activeCount)
                        HeroMetricDot(color = WarningAmber, label = "Paused", count = pausedCount)
                        HeroMetricDot(color = VeltoBlue, label = "Queued", count = queuedCount)
                        HeroMetricDot(color = ShieldEmerald, label = "Done", count = completedCount)
                    }

                    Spacer(Modifier.width(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeCount > 0) {
                            HeroActionPill(
                                label = "Pause all",
                                icon = Icons.Filled.Pause,
                                accent = WarningAmber,
                                onClick = onPauseAll,
                                testTag = "turbo_pause_all_button"
                            )
                        } else if (pausedCount > 0 || queuedCount > 0) {
                            HeroActionPill(
                                label = "Resume all",
                                icon = Icons.Filled.PlayArrow,
                                accent = ShieldEmerald,
                                onClick = onStartAll,
                                testTag = "turbo_start_all_button"
                            )
                        }
                        if (failedCount > 0) {
                            HeroActionPill(
                                label = "Retry ($failedCount)",
                                icon = Icons.Filled.Refresh,
                                accent = DangerRose,
                                onClick = onRetryFailed,
                                testTag = "turbo_retry_failed_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricDot(color: Color, label: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = "$count $label",
            style = MaterialTheme.typography.labelSmall,
            color = DarkTextSecondary
        )
    }
}

@Composable
private fun HeroActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = DarkTextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ThroughputSparkline(
    samples: List<Long>,
    isLive: Boolean,
    capBytesPerSec: Long,
    modifier: Modifier = Modifier
) {
    val lineColor = if (isLive) VeltoCyanBright else VeltoCyan.copy(alpha = 0.65f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padTop = 8.dp.toPx()
        val padBottom = 6.dp.toPx()
        val chartH = (h - padTop - padBottom).coerceAtLeast(1f)

        // Subtle horizontal reference grid
        val gridColor = Color.White.copy(alpha = 0.08f)
        for (i in 0..2) {
            val y = padTop + (chartH * i / 2f)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val data = if (samples.size >= 2) samples else List(24) { samples.lastOrNull() ?: 0L }
        val peakSample = data.maxOrNull()?.coerceAtLeast(0L) ?: 0L
        val maxVal = maxOf(
            peakSample.toFloat() * 1.18f,
            capBytesPerSec.takeIf { it > 0L && peakSample > 0L }?.toFloat()?.times(1.1f) ?: 0f,
            512f * 1024f // keep idle baseline steady near the bottom
        )

        // Optional dashed throttle cap line when active
        if (capBytesPerSec > 0L && capBytesPerSec.toFloat() <= maxVal) {
            val capY = padTop + chartH * (1f - (capBytesPerSec.toFloat() / maxVal).coerceIn(0f, 1f))
            drawLine(
                color = WarningAmber.copy(alpha = 0.55f),
                start = Offset(0f, capY),
                end = Offset(w, capY),
                strokeWidth = 1.25.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )
        }

        val stepX = if (data.size > 1) w / (data.size - 1).toFloat() else w
        val points = data.mapIndexed { idx, v ->
            val x = idx * stepX
            val normalized = (v.toFloat() / maxVal).coerceIn(0f, 1f)
            val y = padTop + chartH * (1f - normalized)
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val ctrlX = (prev.x + curr.x) / 2f
                cubicTo(ctrlX, prev.y, ctrlX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, padTop + chartH)
            lineTo(points.first().x, padTop + chartH)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = if (isLive) 0.34f else 0.14f),
                    lineColor.copy(alpha = 0.02f)
                ),
                startY = padTop,
                endY = padTop + chartH
            )
        )

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.25.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        val tail = points.last()
        if (isLive) {
            drawCircle(
                color = VeltoCyanBright.copy(alpha = 0.28f),
                radius = 7.dp.toPx(),
                center = tail
            )
            drawCircle(
                color = VeltoCyanBright,
                radius = 3.5.dp.toPx(),
                center = tail
            )
        }
    }
}

@Composable
fun TurboSpeedThrottleCard(
    speedLimitKbps: Int,
    onSpeedLimitChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderValue by remember { mutableFloatStateOf(speedLimitKbps.coerceIn(0, 20_480).toFloat()) }
    LaunchedEffect(speedLimitKbps) {
        sliderValue = speedLimitKbps.coerceIn(0, 20_480).toFloat()
    }
    val previewKbps = ((sliderValue / 128f).roundToInt() * 128).coerceIn(0, 20_480)
    val isCapped = previewKbps > 0

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (isCapped) WarningAmber.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("turbo_throttle_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isCapped) WarningAmber.copy(alpha = 0.16f)
                                else VeltoBlue.copy(alpha = 0.14f)
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = null,
                            tint = if (isCapped) WarningAmber else VeltoBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Speed Throttling",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Applies live to active downloads",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isCapped) WarningAmber.copy(alpha = 0.16f)
                    else ShieldEmerald.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (isCapped) "Cap ${formatThrottleLimit(previewKbps)}" else "Unlimited",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isCapped) WarningAmber else ShieldEmerald,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("turbo_throttle_badge")
                    )
                }
            }

            // Quick presets
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                THROTTLE_PRESETS.forEach { preset ->
                    val selected = speedLimitKbps == preset.kbps
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                sliderValue = preset.kbps.toFloat()
                                onSpeedLimitChanged(preset.kbps)
                            }
                            .testTag("turbo_throttle_preset_${preset.kbps}")
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = {
                    val snapped = ((sliderValue / 128f).roundToInt() * 128).coerceIn(0, 20_480)
                    sliderValue = snapped.toFloat()
                    onSpeedLimitChanged(snapped)
                },
                valueRange = 0f..20_480f,
                colors = SliderDefaults.colors(
                    thumbColor = if (isCapped) WarningAmber else VeltoBlue,
                    activeTrackColor = if (isCapped) WarningAmber else VeltoBlue
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("turbo_throttle_slider")
            )
        }
    }
}
