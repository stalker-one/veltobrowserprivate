package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.extractHistoryDomain
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.viewmodel.BrowserUiState

@Composable
fun HistoryScreen(
    uiState: BrowserUiState,
    onOpenUrl: (String, String) -> Unit,
    onOpenInNewTab: (String, String) -> Unit = { u, t -> onOpenUrl(u, t) },
    onRemoveItem: (String) -> Unit,
    onOpenClearDialog: () -> Unit,
    onShowToast: (String) -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedGroup by rememberSaveable { mutableStateOf<HistoryGroup?>(null) }
    var selectedDomain by rememberSaveable { mutableStateOf<String?>(null) }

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
        uiState.history.filter { item ->
            val dom = item.domain.ifBlank { extractHistoryDomain(item.url) }
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true) ||
                dom.contains(searchQuery, ignoreCase = true)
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxSize()
        ) {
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
                        text = "${filtered.size} of ${uiState.history.size} recorded visits",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onOpenClearDialog,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRose),
                    modifier = Modifier.testTag("history_clear_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Data")
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search titles, URLs, or domains...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_input")
            )

            Spacer(Modifier.height(10.dp))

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

            if (topDomains.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (grouped.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (searchQuery.isNotBlank() || selectedGroup != null || selectedDomain != null) {
                                "No matching history visits."
                            } else {
                                "No browsing history recorded yet."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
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
                                Text(
                                    text = group.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${itemsInGroup.size} visits",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                                onRemove = { onRemoveItem(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRowCard(
    item: HistoryItem,
    onOpen: () -> Unit,
    onOpenNewTab: () -> Unit,
    onCopy: () -> Unit,
    onRemove: () -> Unit
) {
    val domain = remember(item.domain, item.url) {
        item.domain.ifBlank { extractHistoryDomain(item.url) }
    }
    val initial = domain.firstOrNull()?.uppercaseChar()?.toString() ?: "W"

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpen() }
            .testTag("history_item_${item.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                Text(
                    text = if (domain.isNotBlank()) "$domain · ${item.url}" else item.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = item.timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(
                onClick = onOpenNewTab,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "Open in new tab",
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "Copy URL",
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("remove_history_${item.id}")
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Remove history item",
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}
