package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ExtensionItem
import com.example.model.OnlineExtensionCatalogItem
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.TileColors
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionsScreen(
    uiState: BrowserUiState,
    onToggleExtension: (String) -> Unit,
    onInstallOnlineExtension: (OnlineExtensionCatalogItem) -> Unit,
    onUninstallExtension: (String) -> Unit,
    onSuggestOnlineExtensions: (String) -> Unit,
    onLaunchAiSummarizer: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Online Store, 1 = Installed
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val filteredInstalled = remember(uiState.extensions, searchQuery) {
        uiState.extensions.filter { ext ->
            searchQuery.isBlank() ||
                ext.name.contains(searchQuery, ignoreCase = true) ||
                ext.description.contains(searchQuery, ignoreCase = true) ||
                ext.capabilitySummary.contains(searchQuery, ignoreCase = true) ||
                ext.category.contains(searchQuery, ignoreCase = true)
        }
    }

    val filteredOnline = remember(uiState.onlineCatalog, uiState.aiSuggestedExtensions, searchQuery) {
        val merged = (uiState.aiSuggestedExtensions + uiState.onlineCatalog).distinctBy { it.id }
        merged.filter { item ->
            searchQuery.isBlank() ||
                item.name.contains(searchQuery, ignoreCase = true) ||
                item.description.contains(searchQuery, ignoreCase = true) ||
                item.category.contains(searchQuery, ignoreCase = true) ||
                item.tags.any { tag -> tag.contains(searchQuery, ignoreCase = true) }
        }
    }

    val quickQueries = listOf("YouTube Ads", "SponsorBlock", "Themes", "Fonts", "Privacy")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxSize()
        ) {
            item(key = "ext_banner", contentType = "banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        )
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Velto Extensions & Online Store",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${uiState.enabledExtensionCount} active · YouTube Ad/Sponsor Block, Themes, Fonts & AI Tools",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                        Icon(
                            Icons.Filled.Extension,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
            }

            item(key = "ext_tabs_and_search", contentType = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            label = {
                                Text("Online Store (${uiState.onlineCatalog.size + uiState.aiSuggestedExtensions.size})")
                            },
                            modifier = Modifier.testTag("extensions_tab_store")
                        )
                        FilterChip(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            label = { Text("Installed (${uiState.extensions.size})") },
                            modifier = Modifier.testTag("extensions_tab_installed")
                        )
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search extensions (e.g. youtube block ads, sponsor, fonts, theme)...") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("extensions_search_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        quickQueries.forEach { tag ->
                            AssistChip(
                                onClick = {
                                    searchQuery = tag
                                    selectedTab = 0
                                },
                                label = { Text(tag, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        AssistChip(
                            onClick = {
                                selectedTab = 0
                                onSuggestOnlineExtensions(searchQuery.ifBlank { "youtube block ads, sponsorblock, themes, fonts" })
                            },
                            leadingIcon = {
                                if (uiState.isSearchingOnlineExtensions) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                } else {
                                    Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(15.dp))
                                }
                            },
                            label = {
                                Text(
                                    if (uiState.isSearchingOnlineExtensions) "Searching AI..." else "AI Suggest Online",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("extensions_ai_suggest_button")
                        )
                    }
                }
            }

            if (uiState.onlineExtensionError != null && selectedTab == 0) {
                item(key = "ext_ai_error") {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = DangerRose.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiState.onlineExtensionError,
                            style = MaterialTheme.typography.bodySmall,
                            color = DangerRose,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                items(filteredOnline, key = { "store_${it.id}" }, contentType = { "store_card" }) { item ->
                    val installedExt = uiState.extensions.firstOrNull { it.id == item.id }
                    OnlineExtensionCard(
                        item = item,
                        isInstalled = installedExt != null,
                        isEnabled = installedExt?.isEnabled == true,
                        onInstall = { onInstallOnlineExtension(item) },
                        onToggle = { onToggleExtension(item.id) }
                    )
                }

                if (filteredOnline.isEmpty()) {
                    item(key = "store_empty") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text(
                                    "No preloaded match for \"$searchQuery\"",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = { onSuggestOnlineExtensions(searchQuery) },
                                    enabled = !uiState.isSearchingOnlineExtensions
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Search Online with Velto AI")
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredInstalled, key = { "installed_${it.id}" }, contentType = { "extension_card" }) { ext ->
                    ExtensionCard(
                        item = ext,
                        totalTrackersBlocked = uiState.totalTrackersBlocked,
                        onToggle = { onToggleExtension(ext.id) },
                        onUninstall = if (!ext.isBuiltIn) ({ onUninstallExtension(ext.id) }) else null,
                        onLaunchSummarizer = if (ext.id == "ext_ai_summarizer") onLaunchAiSummarizer else null
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineExtensionCard(
    item: OnlineExtensionCatalogItem,
    isInstalled: Boolean,
    isEnabled: Boolean,
    onInstall: () -> Unit,
    onToggle: () -> Unit
) {
    val accent = TileColors[item.accentIndex % TileColors.size]
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("online_ext_${item.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(accent.copy(alpha = 0.15f))
                ) {
                    Icon(
                        imageVector = when {
                            item.scriptKey.contains("youtube") || item.scriptKey.contains("sponsor") -> Icons.Filled.PlayCircle
                            item.category.contains("Privacy") -> Icons.Filled.Shield
                            else -> Icons.Filled.Extension
                        },
                        contentDescription = item.name,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Star, null, tint = WarningAmber, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "${item.rating} · ${item.downloadsLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (isInstalled) {
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { onToggle() },
                        modifier = Modifier.testTag("store_toggle_${item.id}")
                    )
                } else {
                    Button(
                        onClick = onInstall,
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("install_ext_${item.id}")
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Install", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "By ${item.author} · v${item.version} · ${item.capabilitySummary}",
                style = MaterialTheme.typography.labelSmall,
                color = if (isInstalled) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExtensionCard(
    item: ExtensionItem,
    totalTrackersBlocked: Int,
    onToggle: () -> Unit,
    onUninstall: (() -> Unit)?,
    onLaunchSummarizer: (() -> Unit)?
) {
    val accent = TileColors[item.accentIndex % TileColors.size]
    val statusColor = if (item.isEnabled) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("extension_card_${item.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(accent.copy(alpha = 0.15f))
                ) {
                    Icon(
                        imageVector = when {
                            item.id == "ext_ai_summarizer" -> Icons.Filled.AutoAwesome
                            item.id == "ext_adblock" -> Icons.Filled.Shield
                            item.scriptKey.contains("youtube") -> Icons.Filled.PlayCircle
                            else -> Icons.Filled.Extension
                        },
                        contentDescription = item.name,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                        Text(
                            text = "v${item.version}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (item.isEnabled) "Active" else "Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(statusColor.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                if (onUninstall != null) {
                    IconButton(
                        onClick = onUninstall,
                        modifier = Modifier.testTag("uninstall_ext_${item.id}")
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Uninstall ${item.name}",
                            tint = DangerRose
                        )
                    }
                }

                if (item.id != "ext_ai_summarizer") {
                    Switch(
                        checked = item.isEnabled,
                        onCheckedChange = { onToggle() },
                        modifier = Modifier.testTag("toggle_ext_${item.id}")
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    val summaryText = if (item.id == "ext_adblock" || item.scriptKey == "youtube_total_adblock") {
                        "${item.capabilitySummary} · $totalTrackersBlocked blocked"
                    } else {
                        item.capabilitySummary
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (onLaunchSummarizer != null && item.isEnabled) {
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onLaunchSummarizer,
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("launch_ai_summarizer_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Summarize Tab", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
