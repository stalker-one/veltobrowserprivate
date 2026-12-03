package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BrowserTab
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan

private enum class TabSwitcherFilter(val label: String) {
    ALL("All"),
    STANDARD("Standard"),
    INCOGNITO("Incognito")
}

@Composable
fun TabSwitcherScreen(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewStandardTab: () -> Unit,
    onNewIncognitoTab: () -> Unit
) {
    var selectedFilterName by rememberSaveable { mutableStateOf(TabSwitcherFilter.ALL.name) }
    val selectedFilter = remember(selectedFilterName) {
        TabSwitcherFilter.entries.firstOrNull { it.name == selectedFilterName } ?: TabSwitcherFilter.ALL
    }
    val gridState = rememberLazyGridState()

    val standardCount by remember(tabs) {
        derivedStateOf { tabs.count { !it.isIncognito } }
    }
    val incognitoCount by remember(tabs) {
        derivedStateOf { tabs.count { it.isIncognito } }
    }
    val filteredTabs by remember(tabs, selectedFilter) {
        derivedStateOf {
            when (selectedFilter) {
                TabSwitcherFilter.ALL -> tabs
                TabSwitcherFilter.STANDARD -> tabs.filter { !it.isIncognito }
                TabSwitcherFilter.INCOGNITO -> tabs.filter { it.isIncognito }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "Visual Tab Switcher",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${tabs.size} open tabs · Velto Shield active",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedButton(
                onClick = onNewIncognitoTab,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("tabs_incognito_shortcut")
            ) {
                Icon(
                    Icons.Outlined.VisibilityOff,
                    contentDescription = null,
                    tint = IncognitoAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Incognito", color = IncognitoAccent)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TabSwitcherFilter.entries.forEach { filter ->
                val count = when (filter) {
                    TabSwitcherFilter.ALL -> tabs.size
                    TabSwitcherFilter.STANDARD -> standardCount
                    TabSwitcherFilter.INCOGNITO -> incognitoCount
                }
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilterName = filter.name },
                    label = { Text("${filter.label} ($count)") },
                    modifier = Modifier.testTag("tab_filter_${filter.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filteredTabs.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "No ${selectedFilter.label.lowercase()} tabs open",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(
                    items = filteredTabs,
                    key = { it.id },
                    contentType = { "tab_card" }
                ) { tab ->
                    val isActive by remember(activeTabId, tab.id) {
                        derivedStateOf { tab.id == activeTabId }
                    }
                    val selectAction = remember(tab.id, onSelectTab) { { onSelectTab(tab.id) } }
                    val closeAction = remember(tab.id, onCloseTab) { { onCloseTab(tab.id) } }
                    VisualTabCard(
                        tab = tab,
                        isActive = isActive,
                        onClick = selectAction,
                        onClose = closeAction
                    )
                }
            }
        }

        Button(
            onClick = onNewStandardTab,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("tabs_new_standard_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("New Standard Tab", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun VisualTabCard(
    tab: BrowserTab,
    isActive: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val borderColor = remember(isActive, tab.isIncognito, primaryColor) {
        when {
            isActive && tab.isIncognito -> IncognitoAccent
            isActive -> primaryColor
            else -> Color.Transparent
        }
    }
    val previewBrush = remember(tab.isIncognito, primaryColor) {
        Brush.linearGradient(
            if (tab.isIncognito) {
                listOf(IncognitoAccent.copy(alpha = 0.25f), Color(0xFF1E1B4B))
            } else {
                listOf(primaryColor.copy(alpha = 0.14f), VeltoCyan.copy(alpha = 0.12f))
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (tab.isIncognito) Color(0xFF131526) else MaterialTheme.colorScheme.surface,
        tonalElevation = if (isActive) 4.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) borderColor else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(18.dp)
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("tab_card_${tab.id}")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (tab.isIncognito) Color(0xFF1D2038)
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            ) {
                if (tab.isIncognito) {
                    Icon(
                        Icons.Outlined.VisibilityOff,
                        contentDescription = "Incognito",
                        tint = IncognitoAccent,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    VeltoCompassLogo(size = 15.dp)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(28.dp).testTag("close_tab_${tab.id}")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close tab",
                        tint = if (tab.isIncognito) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(previewBrush)
                        .padding(10.dp)
                ) {
                    Text(
                        text = tab.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (tab.isIncognito) Color(0xFFE9D5FF) else MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isActive) {
                        Text(
                            text = "ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (tab.isIncognito) IncognitoAccent else VeltoBlue)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    } else {
                        Text(
                            text = if (tab.isIncognito) "Stealth" else "Standard",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (tab.isIncognito) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = "${tab.trackersBlocked} blocked",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShieldEmerald
                    )
                }
            }
        }
    }
}
