package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.extractHistoryDomain
import com.example.ui.components.formatStorageSize
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState
import kotlin.math.abs

private data class UndoHistoryDeletion(
    val label: String,
    val items: List<HistoryItem>
)

@Composable
fun HistoryScreen(
    uiState: BrowserUiState,
    onOpenUrl: (String, String) -> Unit,
    onOpenInNewTab: (String, String) -> Unit = { u, t -> onOpenUrl(u, t) },
    onRemoveItem: (String) -> Unit,
    onRemoveDomain: (String) -> List<HistoryItem> = { emptyList() },
    onRemoveGroup: (HistoryGroup) -> List<HistoryItem> = { emptyList() },
    onRestoreItems: (List<HistoryItem>) -> Unit = {},
    onRefreshCacheSize: () -> Unit = {},
    onOpenClearDialog: () -> Unit,
    onOpenClearCookiesCacheDialog: () -> Unit = onOpenClearDialog,
    onShowToast: (String) -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedGroup by rememberSaveable { mutableStateOf<HistoryGroup?>(null) }
    var selectedDomain by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUndo by remember { mutableStateOf<UndoHistoryDeletion?>(null) }

    LaunchedEffect(Unit) {
        onRefreshCacheSize()
    }

    val uniqueDomainsCount = remember(uiState.history) {
        uiState.history
            .map { it.domain.ifBlank { extractHistoryDomain(it.url) } }
            .filter { it.isNotBlank() && it != "velto" }
            .distinct()
            .size
    }

    val topDomains = remember(uiState.history) {
        uiState.history
            .map { it.domain.ifBlank { extractHistoryDomain(it.url) } }
            .filter { it.isNotBlank() && it != "velto" }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key to it.value }
    }

    val filtered = remember(uiState.history, searchQuery, selectedGroup, selectedDomain) {
        val q = searchQuery.trim()
        uiState.history.filter { item ->
            val dom = item.domain.ifBlank { extractHistoryDomain(item.url) }
            val matchesQuery = q.isBlank() ||
                item.title.contains(q, ignoreCase = true) ||
                item.url.contains(q, ignoreCase = true) ||
                dom.contains(q, ignoreCase = true)
            val matchesGroup = selectedGroup == null || item.group == selectedGroup
            val matchesDomain = selectedDomain == null || dom.equals(selectedDomain, ignoreCase = true)
            matchesQuery && matchesGroup && matchesDomain
        }
    }

    val grouped = remember(filtered) {
        HistoryGroup.entries.mapNotNull { group ->
            val itemsInGroup = filtered.filter { it.group == group }
            if (itemsInGroup.isEmpty()) null else group to itemsInGroup
        }
    }

    val hasActiveFilter = searchQuery.isNotBlank() || selectedGroup != null || selectedDomain != null
    val cacheLabel = remember(uiState.cacheSizeBytes) {
        if (uiState.cacheSizeBytes > 0L) formatStorageSize(uiState.cacheSizeBytes) else "0 KB"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxSize()
        ) {
            // Header row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Browsing History",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (uiState.isCloudSynced) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = ShieldEmerald.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.CloudDone,
                                        contentDescription = "Synced to Cloud",
                                        tint = ShieldEmerald,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Synced",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ShieldEmerald,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = if (hasActiveFilter) {
                            "Showing ${filtered.size} of ${uiState.history.size} visits"
                        } else {
                            "${uiState.history.size} visit${if (uiState.history.size == 1) "" else "s"} across $uniqueDomainsCount site${if (uniqueDomainsCount == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.width(8.dp))

                OutlinedButton(
                    onClick = onOpenClearDialog,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRose),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("history_clear_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Data", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Compact Privacy & Storage Summary Strip
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 1.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    HistoryStatPill(
                        icon = Icons.Outlined.History,
                        label = "Visits",
                        value = "${uiState.history.size}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    HistoryStatPill(
                        icon = Icons.Filled.Language,
                        label = "Sites",
                        value = "$uniqueDomainsCount",
                        tint = VeltoCyan,
                        modifier = Modifier.weight(1f)
                    )
                    HistoryStatPill(
                        icon = Icons.Filled.Storage,
                        label = "Cache",
                        value = cacheLabel,
                        tint = WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DangerRose.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.30f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenClearCookiesCacheDialog() }
                            .testTag("history_quick_clear_cookies_cache")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cookie,
                                contentDescription = "Clear cookies and cache",
                                tint = DangerRose,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Cookies",
                                style = MaterialTheme.typography.labelSmall,
                                color = DangerRose,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Search input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search titles, URLs, or domains...") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag("history_search_clear_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_input")
            )

            Spacer(Modifier.height(10.dp))

            // Time-range chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "filter_all") {
                    FilterChip(
                        selected = selectedGroup == null,
                        onClick = { selectedGroup = null },
                        label = { Text("All (${uiState.history.size})") },
                        modifier = Modifier.testTag("history_filter_all")
                    )
                }
                items(HistoryGroup.entries, key = { it.name }) { group ->
                    val count = uiState.history.count { it.group == group }
                    FilterChip(
                        selected = selectedGroup == group,
                        onClick = { selectedGroup = if (selectedGroup == group) null else group },
                        label = { Text("${group.label} ($count)") },
                        modifier = Modifier.testTag("history_filter_${group.name.lowercase()}")
                    )
                }
            }

            // Top domain chips
            if (topDomains.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(topDomains, key = { it.first }) { (domain, count) ->
                        val active = selectedDomain.equals(domain, ignoreCase = true)
                        FilterChip(
                            selected = active,
                            onClick = { selectedDomain = if (active) null else domain },
                            label = {
                                Text(
                                    text = "$domain · $count",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("history_domain_${domain.replace('.', '_')}")
                        )
                    }
                }
            }

            // Active domain quick-delete pill
            AnimatedVisibility(
                visible = selectedDomain != null && filtered.isNotEmpty(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val activeDomain = selectedDomain ?: return@AnimatedVisibility
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Text(
                        text = "Filtered by $activeDomain",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            val removed = onRemoveDomain(activeDomain)
                            if (removed.isNotEmpty()) {
                                pendingUndo = UndoHistoryDeletion(
                                    label = "Removed ${removed.size} visit${if (removed.size == 1) "" else "s"} from $activeDomain",
                                    items = removed
                                )
                            }
                            selectedDomain = null
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = DangerRose),
                        modifier = Modifier.testTag("history_remove_domain_button")
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove site visits")
                    }
                }
            }

            // Undo Banner
            AnimatedVisibility(
                visible = pendingUndo != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val undo = pendingUndo ?: return@AnimatedVisibility
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("history_undo_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = undo.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                onRestoreItems(undo.items)
                                pendingUndo = null
                            },
                            modifier = Modifier.testTag("history_undo_button")
                        ) {
                            Text(
                                text = "Undo",
                                color = VeltoCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(onClick = { pendingUndo = null }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss undo notice",
                                tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // History list or empty state
            if (grouped.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        ) {
                            Icon(
                                Icons.Outlined.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = if (hasActiveFilter) {
                                "No matching history visits"
                            } else {
                                "Your browsing history is clear"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (hasActiveFilter) {
                                "Try a different keyword or reset your date and site filters."
                            } else {
                                "Pages you visit outside Incognito appear here. You can still clear saved cookies and cached files anytime."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 320.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        if (hasActiveFilter) {
                            OutlinedButton(
                                onClick = {
                                    searchQuery = ""
                                    selectedGroup = null
                                    selectedDomain = null
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("history_reset_filters_button")
                            ) {
                                Text("Clear Filters")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenClearCookiesCacheDialog,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRose),
                                border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("history_empty_clear_cache_button")
                            ) {
                                Icon(Icons.Filled.Cookie, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Cookies & Cache")
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    grouped.forEach { (group, itemsInGroup) ->
                        item(key = "header_${group.name}", contentType = "history_header") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = group.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "${itemsInGroup.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (!hasActiveFilter) {
                                    TextButton(
                                        onClick = {
                                            val removed = onRemoveGroup(group)
                                            if (removed.isNotEmpty()) {
                                                pendingUndo = UndoHistoryDeletion(
                                                    label = "Removed ${removed.size} ${group.label.lowercase()} visit${if (removed.size == 1) "" else "s"}",
                                                    items = removed
                                                )
                                            }
                                        },
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("history_clear_group_${group.name.lowercase()}")
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        items(itemsInGroup, key = { it.id }, contentType = { "history_item" }) { item ->
                            HistoryRowCard(
                                item = item,
                                onOpen = { onOpenUrl(item.url, item.title) },
                                onOpenNewTab = { onOpenInNewTab(item.url, item.title) },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(item.url))
                                    onShowToast("Copied URL")
                                },
                                onRemove = {
                                    onRemoveItem(item.id)
                                    pendingUndo = UndoHistoryDeletion(
                                        label = "Removed \"${item.title.ifBlank { item.domain }.take(28)}\"",
                                        items = listOf(item)
                                    )
                                },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryStatPill(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(tint.copy(alpha = 0.14f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
        }
        Column {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private val domainPalette = listOf(
    VeltoBlue,
    VeltoCyan,
    ShieldEmerald,
    Color(0xFF8B5CF6),
    WarningAmber,
    DangerRose,
    Color(0xFF0EA5E9),
    Color(0xFFEC4899)
)

@Composable
private fun HistoryRowCard(
    item: HistoryItem,
    onOpen: () -> Unit,
    onOpenNewTab: () -> Unit,
    onCopy: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val domain = remember(item.domain, item.url) {
        item.domain.ifBlank { extractHistoryDomain(item.url) }
    }
    val initial = domain.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    val accent = remember(domain) {
        domainPalette[abs(domain.hashCode()) % domainPalette.size]
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpen() }
            .testTag("history_item_${item.id}")
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isWide = maxWidth >= 460.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f))
                ) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title.ifBlank { domain.ifBlank { item.url } },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (domain.isNotBlank()) "$domain · ${item.url}" else item.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (!isWide && item.timeLabel.isNotBlank()) {
                        Text(
                            text = item.timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                }
                if (isWide) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = onOpenNewTab,
                        modifier = Modifier.testTag("history_open_new_tab_${item.id}")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open in new tab",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("history_copy_${item.id}")
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = "Copy URL",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("history_more_${item.id}")
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = "More actions for ${item.title}",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Open in new tab") },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenNewTab()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy URL") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onCopy()
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("remove_history_${item.id}")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Remove history item",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
