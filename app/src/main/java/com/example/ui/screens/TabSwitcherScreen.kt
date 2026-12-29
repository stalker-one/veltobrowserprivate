package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.scale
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
import java.net.URI

private enum class TabSwitcherFilter(val label: String) {
    ALL("All"),
    STANDARD("Standard"),
    INCOGNITO("Incognito")
}

@Composable
fun TabSwitcherScreen(
    tabs: List<BrowserTab>,
    activeTabId: String,
    recentlyClosedTabs: List<BrowserTab> = emptyList(),
    canReopenClosedTab: Boolean = false,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewStandardTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onReopenClosedTab: () -> Unit = {},
    onReopenClosedTabById: (String) -> Unit = {},
    onCloseAllTabs: (incognitoOnly: Boolean) -> Unit = {},
    onMoveTab: (tabId: String, delta: Int) -> Unit = { _, _ -> },
    onDuplicateTab: (tabId: String) -> Unit = {}
) {
    var selectedFilterName by rememberSaveable { mutableStateOf(TabSwitcherFilter.ALL.name) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }

    val selectedFilter = remember(selectedFilterName) {
        TabSwitcherFilter.entries.firstOrNull { it.name == selectedFilterName } ?: TabSwitcherFilter.ALL
    }
    val gridState = rememberLazyGridState()

    val standardCount by remember(tabs) { derivedStateOf { tabs.count { !it.isIncognito } } }
    val incognitoCount by remember(tabs) { derivedStateOf { tabs.count { it.isIncognito } } }
    val totalTrackersBlocked by remember(tabs) { derivedStateOf { tabs.sumOf { it.trackersBlocked } } }

    val filteredTabs by remember(tabs, selectedFilter, searchQuery) {
        derivedStateOf {
            val byType = when (selectedFilter) {
                TabSwitcherFilter.ALL -> tabs
                TabSwitcherFilter.STANDARD -> tabs.filter { !it.isIncognito }
                TabSwitcherFilter.INCOGNITO -> tabs.filter { it.isIncognito }
            }
            val q = searchQuery.trim()
            if (q.isEmpty()) byType
            else byType.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.url.contains(q, ignoreCase = true)
            }
        }
    }

    val isIncognitoFilter = selectedFilter == TabSwitcherFilter.INCOGNITO
    val bgTint by animateColorAsState(
        targetValue = if (isIncognitoFilter) {
            IncognitoAccent.copy(alpha = 0.06f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(250),
        label = "tabs_bg_tint"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgTint)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Header Row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tab Switcher",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${tabs.size} open",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                    if (totalTrackersBlocked > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(ShieldEmerald.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = ShieldEmerald,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "$totalTrackersBlocked blocked",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShieldEmerald,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    },
                    modifier = Modifier.testTag("tabs_search_toggle")
                ) {
                    Icon(
                        imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = if (showSearch) "Close tab search" else "Search open tabs",
                        tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("tabs_more_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Tab options"
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("New Standard Tab") },
                            leadingIcon = { Icon(Icons.Filled.Add, null) },
                            onClick = {
                                showOverflowMenu = false
                                onNewStandardTab()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("New Incognito Tab") },
                            leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null, tint = IncognitoAccent) },
                            onClick = {
                                showOverflowMenu = false
                                onNewIncognitoTab()
                            }
                        )
                        if (canReopenClosedTab) {
                            DropdownMenuItem(
                                text = { Text("Reopen Last Closed Tab") },
                                leadingIcon = { Icon(Icons.Filled.Restore, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onReopenClosedTab()
                                },
                                modifier = Modifier.testTag("tabs_menu_reopen_closed")
                            )
                        }
                        HorizontalDivider()
                        if (incognitoCount > 0) {
                            DropdownMenuItem(
                                text = { Text("Close All Incognito ($incognitoCount)") },
                                leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null, tint = IncognitoAccent) },
                                onClick = {
                                    showOverflowMenu = false
                                    onCloseAllTabs(true)
                                },
                                modifier = Modifier.testTag("tabs_menu_close_incognito")
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Close All Tabs",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.DeleteSweep, null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                showOverflowMenu = false
                                onCloseAllTabs(false)
                            },
                            modifier = Modifier.testTag("tabs_menu_close_all")
                        )
                    }
                }
            }
        }

        // Animated Search Bar
        AnimatedVisibility(
            visible = showSearch,
            enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = tween(180)) + fadeOut()
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter open tabs by title or site...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("tabs_search_input")
            )
        }

        Spacer(Modifier.height(8.dp))

        // Filter Chips + Quick Reopen Chip
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            TabSwitcherFilter.entries.forEach { filter ->
                val count = when (filter) {
                    TabSwitcherFilter.ALL -> tabs.size
                    TabSwitcherFilter.STANDARD -> standardCount
                    TabSwitcherFilter.INCOGNITO -> incognitoCount
                }
                val isSelected = selectedFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedFilterName = filter.name },
                    label = {
                        Text(
                            text = "${filter.label} ($count)",
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    colors = if (filter == TabSwitcherFilter.INCOGNITO) {
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IncognitoAccent.copy(alpha = 0.2f),
                            selectedLabelColor = IncognitoAccent
                        )
                    } else {
                        FilterChipDefaults.filterChipColors()
                    },
                    modifier = Modifier.testTag("tab_filter_${filter.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Main Animated Grid or Empty State
        AnimatedContent(
            targetState = filteredTabs.isEmpty(),
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
            },
            modifier = Modifier.weight(1f),
            label = "tabs_grid_content"
        ) { isEmpty ->
            if (isEmpty) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isIncognitoFilter) IncognitoAccent.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                        ) {
                            Icon(
                                imageVector = if (searchQuery.isNotBlank()) Icons.Filled.Search else Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                tint = if (isIncognitoFilter) IncognitoAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = if (searchQuery.isNotBlank()) "No tabs match \"$searchQuery\""
                            else "No ${selectedFilter.label.lowercase()} tabs open",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "Try another keyword or clear your filter."
                            else "Open a fresh tab below to keep browsing privately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isIncognitoFilter) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onNewIncognitoTab,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.VisibilityOff, contentDescription = null, tint = IncognitoAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Incognito Tab", color = IncognitoAccent)
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 158.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tabs_visual_grid")
                ) {
                    itemsIndexed(
                        items = filteredTabs,
                        key = { _, tab -> tab.id },
                        contentType = { _, _ -> "tab_card" }
                    ) { index, tab ->
                        val isActive by remember(activeTabId, tab.id) {
                            derivedStateOf { tab.id == activeTabId }
                        }
                        val canReorder = selectedFilter == TabSwitcherFilter.ALL && searchQuery.isBlank()
                        VisualTabCard(
                            tab = tab,
                            index = index,
                            totalCount = filteredTabs.size,
                            isActive = isActive,
                            canReorder = canReorder,
                            onClick = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            onMoveLeft = { onMoveTab(tab.id, -1) },
                            onMoveRight = { onMoveTab(tab.id, 1) },
                            onDuplicate = { onDuplicateTab(tab.id) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(220),
                                placementSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                fadeOutSpec = tween(160)
                            )
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Recent Tabs Strip (recently closed tabs with 1-tap restore)
        AnimatedVisibility(visible = recentlyClosedTabs.isNotEmpty() || canReopenClosedTab) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Restore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Recent Tabs",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (recentlyClosedTabs.isNotEmpty()) {
                        Text(
                            text = "${recentlyClosedTabs.size} saved",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (recentlyClosedTabs.isNotEmpty()) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(
                            count = recentlyClosedTabs.size,
                            key = { idx -> recentlyClosedTabs[idx].id }
                        ) { idx ->
                            val recent = recentlyClosedTabs[idx]
                            Surface(
                                onClick = { onReopenClosedTabById(recent.id) },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("recent_tab_chip_${recent.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Restore,
                                        contentDescription = "Restore recent tab",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = recent.title.ifBlank { extractTabHost(recent.url) }.take(22),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        onClick = onReopenClosedTab,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tabs_reopen_closed_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Restore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Reopen last closed tab",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onNewStandardTab,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("tabs_new_standard_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("New Tab", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onNewIncognitoTab,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, IncognitoAccent.copy(alpha = 0.55f)),
                modifier = Modifier
                    .height(50.dp)
                    .testTag("tabs_incognito_shortcut")
            ) {
                Icon(
                    imageVector = Icons.Outlined.VisibilityOff,
                    contentDescription = "New Incognito Tab",
                    tint = IncognitoAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Incognito", color = IncognitoAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun VisualTabCard(
    tab: BrowserTab,
    index: Int,
    totalCount: Int,
    isActive: Boolean,
    canReorder: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDuplicate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var showCardMenu by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "tab_card_scale"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val borderColor by animateColorAsState(
        targetValue = when {
            isActive && tab.isIncognito -> IncognitoAccent
            isActive -> primaryColor
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        },
        animationSpec = tween(220),
        label = "tab_card_border"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isActive) 2.2.dp else 1.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "tab_card_border_w"
    )
    val elevation by animateDpAsState(
        targetValue = if (isActive) 6.dp else 1.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "tab_card_elevation"
    )

    val domainLabel = remember(tab.url) { extractTabHost(tab.url) }
    val previewBrush = remember(tab.isIncognito, primaryColor, domainLabel) {
        Brush.linearGradient(
            if (tab.isIncognito) {
                listOf(Color(0xFF2E1065), Color(0xFF1E1B4B), Color(0xFF0F172A))
            } else {
                listOf(
                    primaryColor.copy(alpha = 0.16f),
                    VeltoCyan.copy(alpha = 0.14f),
                    Color.Transparent
                )
            }
        )
    }

    val cardBg = if (tab.isIncognito) Color(0xFF131526) else MaterialTheme.colorScheme.surface
    val headerBg = if (tab.isIncognito) Color(0xFF1F233D) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    val titleColor = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
    val subtleColor = if (tab.isIncognito) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        tonalElevation = elevation,
        shadowElevation = if (isActive) 5.dp else 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(206.dp)
            .scale(scale)
            .border(width = borderWidth, color = borderColor, shape = RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .testTag("tab_card_${tab.id}")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Card Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(start = 10.dp, end = 0.dp)
            ) {
                if (tab.isIncognito) {
                    Icon(
                        imageVector = Icons.Outlined.VisibilityOff,
                        contentDescription = "Incognito",
                        tint = IncognitoAccent,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    VeltoCompassLogo(size = 15.dp)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.title.ifBlank { domainLabel },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box {
                    IconButton(
                        onClick = { showCardMenu = true },
                        modifier = Modifier.testTag("tab_card_menu_${tab.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Organize tab",
                            tint = subtleColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showCardMenu,
                        onDismissRequest = { showCardMenu = false }
                    ) {
                        if (canReorder && index > 0) {
                            DropdownMenuItem(
                                text = { Text("Move Earlier") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null) },
                                onClick = {
                                    showCardMenu = false
                                    onMoveLeft()
                                }
                            )
                        }
                        if (canReorder && index < totalCount - 1) {
                            DropdownMenuItem(
                                text = { Text("Move Later") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                onClick = {
                                    showCardMenu = false
                                    onMoveRight()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Duplicate Tab") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                            onClick = {
                                showCardMenu = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Close Tab", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Close, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = {
                                showCardMenu = false
                                onClose()
                            }
                        )
                    }
                }
            }

            if (tab.isLoading && tab.loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { tab.loadProgress / 100f },
                    color = if (tab.isIncognito) IncognitoAccent else VeltoCyan,
                    trackColor = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }

            // Stylized Visual Page Preview Body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(previewBrush)
                    .border(
                        width = 0.8.dp,
                        color = if (tab.isIncognito) IncognitoAccent.copy(alpha = 0.28f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(10.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Domain Chip
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    if (tab.isIncognito) IncognitoAccent.copy(alpha = 0.32f)
                                    else primaryColor.copy(alpha = 0.16f)
                                )
                        ) {
                            Text(
                                text = domainLabel.firstOrNull()?.uppercase() ?: "V",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (tab.isIncognito) Color(0xFFE9D5FF) else primaryColor
                            )
                        }
                        Text(
                            text = domainLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (tab.isIncognito) Color(0xFFE9D5FF) else primaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Mini Page Wireframe Preview
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val barColor = if (tab.isIncognito) Color.White.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(barColor)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(barColor)
                        )
                        Text(
                            text = tab.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = subtleColor.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }

            // Card Footer: Status Pill + Trackers + Close button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, bottom = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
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
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    } else {
                        Text(
                            text = if (tab.isIncognito) "Stealth" else "#${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = subtleColor,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (tab.trackersBlocked > 0) {
                        Text(
                            text = "${tab.trackersBlocked} blk",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShieldEmerald,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose)
                        .testTag("close_tab_${tab.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close tab",
                        tint = subtleColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun extractTabHost(rawUrl: String): String {
    if (rawUrl.startsWith("velto://", ignoreCase = true)) {
        return rawUrl.removePrefix("velto://").replaceFirstChar { it.uppercase() }.ifBlank { "Velto" }
    }
    return runCatching {
        URI(rawUrl).host?.removePrefix("www.") ?: rawUrl
    }.getOrDefault(rawUrl).take(28)
}
