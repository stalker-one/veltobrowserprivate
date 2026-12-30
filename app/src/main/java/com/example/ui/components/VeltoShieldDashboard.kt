package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayDisabled
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ShieldBlockCategory
import com.example.model.ShieldDomainStat
import com.example.model.ShieldEvent
import com.example.model.ShieldStatistics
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

private enum class ShieldStatFilter(val label: String) {
    ALL("All"),
    TRACKERS("Trackers"),
    HTTPS("HTTPS"),
    MALWARE("Malware"),
    ADS("Ads & YT");

    fun matches(category: ShieldBlockCategory): Boolean = when (this) {
        ALL -> true
        TRACKERS -> category == ShieldBlockCategory.TRACKER
        HTTPS -> category == ShieldBlockCategory.HTTPS_UPGRADE
        MALWARE -> category == ShieldBlockCategory.MALWARE
        ADS -> category == ShieldBlockCategory.AD || category == ShieldBlockCategory.YOUTUBE_AD
    }
}

private fun categoryAccent(category: ShieldBlockCategory): Color = when (category) {
    ShieldBlockCategory.TRACKER -> ShieldEmerald
    ShieldBlockCategory.HTTPS_UPGRADE -> VeltoCyanBright
    ShieldBlockCategory.MALWARE -> DangerRose
    ShieldBlockCategory.YOUTUBE_AD -> Color(0xFFF97316)
    ShieldBlockCategory.AD -> VeltoBlue
}

private fun categoryIcon(category: ShieldBlockCategory): ImageVector = when (category) {
    ShieldBlockCategory.TRACKER -> Icons.Filled.Fingerprint
    ShieldBlockCategory.HTTPS_UPGRADE -> Icons.Filled.Lock
    ShieldBlockCategory.MALWARE -> Icons.Filled.BugReport
    ShieldBlockCategory.YOUTUBE_AD -> Icons.Filled.PlayDisabled
    ShieldBlockCategory.AD -> Icons.Filled.Block
}

private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Recent"
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 5 -> "Just now"
        diffSec < 60 -> "${diffSec}s ago"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        else -> "${diffSec / 86400}d ago"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VeltoShieldDashboardSheet(
    shieldStats: ShieldStatistics,
    adBlockerEnabled: Boolean,
    trackerShieldEnabled: Boolean,
    httpsOnlyEnabled: Boolean,
    onToggleAdBlocker: () -> Unit,
    onToggleTrackerShield: () -> Unit,
    onToggleHttpsOnly: () -> Unit,
    onResetStats: () -> Unit,
    onOpenPrivacySettings: () -> Unit,
    onDismiss: () -> Unit,
    safeBrowsingEnabled: Boolean = true,
    onToggleSafeBrowsing: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFilter by remember { mutableStateOf(ShieldStatFilter.ALL) }
    var selectedFeedTab by remember { mutableIntStateOf(0) } // 0 = Live Feed, 1 = Top Domains

    val activeGuardCount = listOf(
        adBlockerEnabled,
        trackerShieldEnabled,
        httpsOnlyEnabled,
        safeBrowsingEnabled
    ).count { it }

    val protectionScore = when (activeGuardCount) {
        4 -> 99
        3 -> 82
        2 -> 60
        1 -> 34
        else -> 0
    }
    val statusColor by animateColorAsState(
        targetValue = when (activeGuardCount) {
            4 -> ShieldEmerald
            2, 3 -> VeltoCyanBright
            1 -> WarningAmber
            else -> DangerRose
        },
        animationSpec = tween(260),
        label = "shield_status_color"
    )
    val statusLabel = when (activeGuardCount) {
        4 -> "ARMED · FULL GUARD"
        2, 3 -> "PARTIAL GUARD"
        1 -> "LOW PROTECTION"
        else -> "SHIELDS PAUSED"
    }

    val totalBlocked = shieldStats.totalBlocked
    val totalActions = shieldStats.totalProtectedActions
    val estLatencySavedSec = String.format(Locale.US, "%.1f", totalBlocked * 0.14)

    val filteredEvents = remember(shieldStats.recentEvents, selectedFilter) {
        shieldStats.recentEvents.filter { selectedFilter.matches(it.category) }
    }
    val filteredDomains = remember(shieldStats.topDomains, selectedFilter) {
        shieldStats.topDomains.filter { selectedFilter.matches(it.category) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("velto_shield_dashboard_sheet")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            // Sheet header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = if (activeGuardCount == 4) Icons.Filled.GppGood else Icons.Filled.Shield,
                        contentDescription = stringResource(R.string.velto_shield_title),
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.velto_shield_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Real-time privacy & threat telemetry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("shield_dashboard_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close Shield Dashboard")
                }
            }

            // Tactical Hero Command Card with animated Protection Score Gauge
            ShieldHeroCommandCard(
                protectionScore = protectionScore,
                statusLabel = statusLabel,
                statusColor = statusColor,
                totalBlocked = totalBlocked,
                httpsUpgrades = shieldStats.httpsUpgrades,
                savedDataLabel = shieldStats.formattedSavedData(),
                latencySavedSec = estLatencySavedSec,
                activeGuardCount = activeGuardCount
            )

            // 2x2 Interactive Stat Cards (tap to filter below)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                InteractiveShieldStatTile(
                    title = "Trackers Blocked",
                    value = shieldStats.trackersBlocked.toString(),
                    subtitle = if (totalActions > 0) "${((shieldStats.trackersBlocked * 100f) / totalActions).toInt()}% of actions" else "Analytics & pixels",
                    icon = Icons.Filled.Fingerprint,
                    accent = ShieldEmerald,
                    selected = selectedFilter == ShieldStatFilter.TRACKERS,
                    onClick = {
                        selectedFilter = if (selectedFilter == ShieldStatFilter.TRACKERS) ShieldStatFilter.ALL else ShieldStatFilter.TRACKERS
                    },
                    testTag = "shield_stat_trackers",
                    modifier = Modifier.weight(1f)
                )
                InteractiveShieldStatTile(
                    title = "HTTPS Upgrades",
                    value = shieldStats.httpsUpgrades.toString(),
                    subtitle = if (httpsOnlyEnabled) "Auto-upgrading HTTP" else "Guard paused",
                    icon = Icons.Filled.Lock,
                    accent = VeltoCyanBright,
                    selected = selectedFilter == ShieldStatFilter.HTTPS,
                    onClick = {
                        selectedFilter = if (selectedFilter == ShieldStatFilter.HTTPS) ShieldStatFilter.ALL else ShieldStatFilter.HTTPS
                    },
                    testTag = "shield_stat_https",
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                InteractiveShieldStatTile(
                    title = "Malware Guard",
                    value = shieldStats.malwareBlocked.toString(),
                    subtitle = if (safeBrowsingEnabled) "Safe Browsing ON" else "Guard paused",
                    icon = Icons.Filled.BugReport,
                    accent = DangerRose,
                    selected = selectedFilter == ShieldStatFilter.MALWARE,
                    onClick = {
                        selectedFilter = if (selectedFilter == ShieldStatFilter.MALWARE) ShieldStatFilter.ALL else ShieldStatFilter.MALWARE
                    },
                    testTag = "shield_stat_malware",
                    modifier = Modifier.weight(1f)
                )
                InteractiveShieldStatTile(
                    title = "Ads & YouTube",
                    value = (shieldStats.adsBlocked + shieldStats.youtubeAdsBlocked).toString(),
                    subtitle = "${shieldStats.adsBlocked} display · ${shieldStats.youtubeAdsBlocked} YT",
                    icon = Icons.Filled.Block,
                    accent = VeltoBlue,
                    selected = selectedFilter == ShieldStatFilter.ADS,
                    onClick = {
                        selectedFilter = if (selectedFilter == ShieldStatFilter.ADS) ShieldStatFilter.ALL else ShieldStatFilter.ADS
                    },
                    testTag = "shield_stat_ads",
                    modifier = Modifier.weight(1f)
                )
            }

            // Proportional Breakdown Bar Card
            ShieldBreakdownCard(
                stats = shieldStats,
                totalActions = totalActions
            )

            // Interactive Protection Toggles
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    ShieldGuardToggleRow(
                        icon = Icons.Filled.Fingerprint,
                        accent = ShieldEmerald,
                        title = "Tracker & Fingerprint Shield",
                        subtitle = "Analytics, beacons & cross-site tracking",
                        checked = trackerShieldEnabled,
                        onToggle = onToggleTrackerShield,
                        testTag = "shield_toggle_tracker"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ShieldGuardToggleRow(
                        icon = Icons.Filled.Lock,
                        accent = VeltoCyan,
                        title = "HTTPS-Only Upgrades",
                        subtitle = "Auto-upgrade insecure http:// links to HTTPS",
                        checked = httpsOnlyEnabled,
                        onToggle = onToggleHttpsOnly,
                        testTag = "shield_toggle_https"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ShieldGuardToggleRow(
                        icon = Icons.Filled.BugReport,
                        accent = DangerRose,
                        title = "Malware & Safe Browsing",
                        subtitle = "Block phishing, cryptominers & threat hosts",
                        checked = safeBrowsingEnabled,
                        onToggle = onToggleSafeBrowsing,
                        testTag = "shield_toggle_malware"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ShieldGuardToggleRow(
                        icon = Icons.Filled.Block,
                        accent = VeltoBlue,
                        title = "Velto Ad-Blocker",
                        subtitle = "Display ads & YouTube video ad filtering",
                        checked = adBlockerEnabled,
                        onToggle = onToggleAdBlocker,
                        testTag = "shield_toggle_adblock"
                    )
                }
            }

            // Interactive Feed / Domains Explorer
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shield_security_insights_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    // Segmented switch: Live Feed vs Top Domains
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ShieldSegmentButton(
                            label = "Live Feed (${filteredEvents.size})",
                            selected = selectedFeedTab == 0,
                            onClick = { selectedFeedTab = 0 },
                            testTag = "shield_tab_live_feed",
                            modifier = Modifier.weight(1f)
                        )
                        ShieldSegmentButton(
                            label = "Top Hosts (${filteredDomains.size})",
                            selected = selectedFeedTab == 1,
                            onClick = { selectedFeedTab = 1 },
                            testTag = "shield_tab_top_hosts",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Filter chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        ShieldStatFilter.entries.forEach { filter ->
                            val isSelected = selectedFilter == filter
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedFilter = filter }
                                    .testTag("shield_filter_${filter.name.lowercase()}")
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = selectedFeedTab,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "shield_feed_content"
                    ) { tab ->
                        if (tab == 0) {
                            LiveEventsList(
                                events = filteredEvents,
                                activeFilter = selectedFilter
                            )
                        } else {
                            TopDomainsList(
                                domains = filteredDomains,
                                activeFilter = selectedFilter
                            )
                        }
                    }
                }
            }

            // Actions row
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onResetStats,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("shield_reset_stats_button")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.velto_shield_reset_stats), maxLines = 1)
                }
                Button(
                    onClick = onOpenPrivacySettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("shield_privacy_settings_button")
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Privacy", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ShieldHeroCommandCard(
    protectionScore: Int,
    statusLabel: String,
    statusColor: Color,
    totalBlocked: Int,
    httpsUpgrades: Int,
    savedDataLabel: String,
    latencySavedSec: String,
    activeGuardCount: Int
) {
    val animatedSweep by animateFloatAsState(
        targetValue = (protectionScore / 100f).coerceIn(0f, 1f) * 280f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "score_gauge_sweep"
    )
    val pulseTransition = rememberInfiniteTransition(label = "shield_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_pulse_alpha"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shield_hero_command_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            DarkBackground,
                            Color(0xFF0A2426),
                            Color(0xFF0B1C30)
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Radial Protection Score Gauge
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(92.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 8.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                        drawArc(
                            color = Color.White.copy(alpha = 0.12f),
                            startAngle = 130f,
                            sweepAngle = 280f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = statusColor,
                            startAngle = 130f,
                            sweepAngle = animatedSweep,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$protectionScore%",
                            style = MaterialTheme.typography.titleLarge,
                            color = DarkTextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "$activeGuardCount/4 ON",
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = if (activeGuardCount > 0) pulseAlpha else 0.7f))
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = "$totalBlocked blocked · $httpsUpgrades HTTPS",
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column {
                            Text(
                                text = savedDataLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = VeltoCyanBright,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Data saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = DarkTextSecondary
                            )
                        }
                        Column {
                            Text(
                                text = "~${latencySavedSec}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = ShieldEmerald,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Time saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = DarkTextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveShieldStatTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else accent.copy(alpha = 0.08f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else accent.copy(alpha = 0.28f)
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                if (selected) {
                    Text(
                        text = "Filtered",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ShieldBreakdownCard(
    stats: ShieldStatistics,
    totalActions: Int
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Protection Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "$totalActions total events",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (totalActions <= 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    )
                } else {
                    val segments = listOf(
                        stats.trackersBlocked to ShieldEmerald,
                        stats.httpsUpgrades to VeltoCyanBright,
                        stats.malwareBlocked to DangerRose,
                        stats.adsBlocked to VeltoBlue,
                        stats.youtubeAdsBlocked to Color(0xFFF97316)
                    )
                    segments.forEach { (count, color) ->
                        if (count > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(count.toFloat())
                                    .fillMaxHeight()
                                    .background(color)
                            )
                        }
                    }
                }
            }

            ShieldBreakdownLegendRow(ShieldEmerald, "Trackers", stats.trackersBlocked, totalActions)
            ShieldBreakdownLegendRow(VeltoCyanBright, "HTTPS Upgrades", stats.httpsUpgrades, totalActions)
            ShieldBreakdownLegendRow(DangerRose, "Malware / Phishing", stats.malwareBlocked, totalActions)
            ShieldBreakdownLegendRow(VeltoBlue, "Display Ads", stats.adsBlocked, totalActions)
            ShieldBreakdownLegendRow(Color(0xFFF97316), "YouTube Ads", stats.youtubeAdsBlocked, totalActions)
        }
    }
}

@Composable
private fun ShieldBreakdownLegendRow(
    color: Color,
    label: String,
    count: Int,
    total: Int
) {
    val pct = if (total > 0) ((count * 100f) / total).toInt() else 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$count ($pct%)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ShieldGuardToggleRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onToggle() }
            .padding(vertical = 8.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background((if (checked) accent else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.14f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() }
        )
    }
}

@Composable
private fun ShieldSegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LiveEventsList(
    events: List<ShieldEvent>,
    activeFilter: ShieldStatFilter
) {
    if (events.isEmpty()) {
        Text(
            text = if (activeFilter == ShieldStatFilter.ALL) {
                "No live protection events recorded yet. Browse websites to see real-time tracker blocks, HTTPS upgrades, and malware defenses appear here."
            } else {
                "No ${activeFilter.label.lowercase(Locale.US)} events captured yet."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        events.take(12).forEachIndexed { idx, event ->
            if (idx > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            }
            val accent = categoryAccent(event.category)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = categoryIcon(event.category),
                        contentDescription = event.category.label,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = event.host,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(event.category.label)
                            if (event.bytesSaved > 0L) {
                                append(" · ${ShieldStatistics.formatShieldBytes(event.bytesSaved)}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatRelativeTime(event.timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TopDomainsList(
    domains: List<ShieldDomainStat>,
    activeFilter: ShieldStatFilter
) {
    if (domains.isEmpty()) {
        Text(
            text = if (activeFilter == ShieldStatFilter.ALL) {
                "No blocked hosts recorded yet. As trackers, ads, or threats are stopped, the top offending domains appear here."
            } else {
                "No blocked ${activeFilter.label.lowercase(Locale.US)} hosts recorded yet."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        domains.take(10).forEachIndexed { idx, domainStat ->
            if (idx > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            }
            val accent = categoryAccent(domainStat.category)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = domainStat.domain,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${domainStat.category.label} · ${ShieldStatistics.formatShieldBytes(domainStat.savedBytes)} saved",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${domainStat.count}×",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
