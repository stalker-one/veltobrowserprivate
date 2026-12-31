package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.VpnLock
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BrowserTab
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.theme.DangerRose
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import java.net.URI
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    onDuplicateTab: (tabId: String) -> Unit = {},
    workspaces: List<com.example.model.BrowserWorkspace> = emptyList(),
    activeWorkspaceId: String = com.example.model.BrowserWorkspace.DEFAULT_PERSONAL_ID,
    onSelectWorkspace: (String) -> Unit = {},
    onTogglePinTab: (String) -> Unit = {},
    onUnloadTab: (String) -> Unit = {},
    onOpenInSplitView: (String) -> Unit = {}
) {
    var selectedFilterName by rememberSaveable { mutableStateOf(TabSwitcherFilter.ALL.name) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var is3DMode by rememberSaveable { mutableStateOf(true) }
    var lastSwipedClosedTitle by remember { mutableStateOf<String?>(null) }
    var lastSwipedClosedId by remember { mutableStateOf<String?>(null) }
    var undoNonce by remember { mutableStateOf(0) }

    LaunchedEffect(undoNonce) {
        if (lastSwipedClosedTitle != null) {
            delay(4500L)
            lastSwipedClosedTitle = null
            lastSwipedClosedId = null
        }
    }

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
            IncognitoAccent.copy(alpha = 0.08f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(250),
        label = "tabs_bg_tint"
    )

    val triggerCloseWithUndo: (BrowserTab) -> Unit = { closingTab ->
        val canRestore = !closingTab.isIncognito &&
            !closingTab.url.equals("velto://start", ignoreCase = true) &&
            !closingTab.url.equals("velto://tabs", ignoreCase = true)
        onCloseTab(closingTab.id)
        if (canRestore) {
            lastSwipedClosedTitle = closingTab.title.ifBlank { extractTabHost(closingTab.url) }
            lastSwipedClosedId = recentlyClosedTabs.firstOrNull()?.id
            undoNonce++
        }
    }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (is3DMode) "3D Tab Switcher" else "Tab Switcher",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (is3DMode) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "3D",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${tabs.size} open · Swipe to close",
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
                                text = "$totalTrackersBlocked",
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
                    onClick = { is3DMode = !is3DMode },
                    modifier = Modifier.testTag("tabs_3d_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ViewInAr,
                        contentDescription = if (is3DMode) "Switch to flat grid" else "Switch to 3D grid",
                        tint = if (is3DMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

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
                        DropdownMenuItem(
                            text = { Text(if (is3DMode) "Switch to Flat Grid" else "Switch to 3D Grid") },
                            leadingIcon = { Icon(Icons.Filled.ViewInAr, null) },
                            onClick = {
                                showOverflowMenu = false
                                is3DMode = !is3DMode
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

        // Filter Chips + Swipe hint badge
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(TabSwitcherFilter.entries.size) { idx ->
                    val filter = TabSwitcherFilter.entries[idx]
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
        }

        if (workspaces.size > 1) {
            Spacer(Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(workspaces.size, key = { workspaces[it].id }) { wsIdx ->
                    val ws = workspaces[wsIdx]
                    val wsSelected = ws.id == activeWorkspaceId
                    val wsCount = tabs.count { !it.isIncognito && it.workspaceId == ws.id }
                    FilterChip(
                        selected = wsSelected,
                        onClick = { onSelectWorkspace(ws.id) },
                        label = {
                            Text(
                                text = "${ws.name} ($wsCount)",
                                fontWeight = if (wsSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(ws.colorHex))
                            )
                        },
                        modifier = Modifier.testTag("tab_workspace_${ws.id}")
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Main Animated 3D Grid or Empty State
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
                                .size(68.dp)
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
                            else "Open a fresh tab below to keep browsing.",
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
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val colCount = maxOf(2, (maxWidth / 168.dp).toInt().coerceAtMost(5))
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(colCount),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("tabs_visual_grid")
                    ) {
                        itemsIndexed(
                            items = filteredTabs,
                            key = { _, tab -> tab.id },
                            contentType = { _, _ -> "tab_card_3d" }
                        ) { index, tab ->
                            val isActive by remember(activeTabId, tab.id) {
                                derivedStateOf { tab.id == activeTabId }
                            }
                            val canReorder = selectedFilter == TabSwitcherFilter.ALL && searchQuery.isBlank()

                            // Dynamic scroll-based 3D perspective angle per card
                            val scrollTiltX by remember(gridState, index, is3DMode) {
                                derivedStateOf {
                                    if (!is3DMode) return@derivedStateOf 0f
                                    val layoutInfo = gridState.layoutInfo
                                    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                                        ?: return@derivedStateOf 0f
                                    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
                                    if (viewportCenter <= 0f) return@derivedStateOf 0f
                                    val itemCenter = item.offset.y + item.size.height / 2f
                                    val normalized = ((itemCenter - viewportCenter) / viewportCenter).coerceIn(-1.2f, 1.2f)
                                    (-normalized * 7.5f)
                                }
                            }

                            val columnTiltY = remember(index, colCount, is3DMode) {
                                if (!is3DMode || colCount <= 1) 0f
                                else {
                                    val col = index % colCount
                                    val centerCol = (colCount - 1) / 2f
                                    ((col - centerCol) / centerCol) * -6.5f
                                }
                            }

                            Swipeable3DTabCard(
                                tab = tab,
                                index = index,
                                totalCount = filteredTabs.size,
                                isActive = isActive,
                                is3DMode = is3DMode,
                                scrollTiltX = scrollTiltX,
                                columnTiltY = columnTiltY,
                                canReorder = canReorder,
                                onClick = { onSelectTab(tab.id) },
                                onClose = { triggerCloseWithUndo(tab) },
                                onMoveLeft = { onMoveTab(tab.id, -1) },
                                onMoveRight = { onMoveTab(tab.id, 1) },
                                onDuplicate = { onDuplicateTab(tab.id) },
                                onTogglePin = { onTogglePinTab(tab.id) },
                                onUnload = { onUnloadTab(tab.id) },
                                onOpenInSplit = { onOpenInSplitView(tab.id) },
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
        }

        // Inline Undo Banner after Swipe-to-Dismiss
        AnimatedVisibility(
            visible = lastSwipedClosedTitle != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("tabs_undo_banner")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Swipe,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Closed ${lastSwipedClosedTitle.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            lastSwipedClosedTitle = null
                            lastSwipedClosedId = null
                            onReopenClosedTab()
                        },
                        modifier = Modifier.testTag("tabs_undo_button")
                    ) {
                        Text(
                            text = "UNDO",
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.inversePrimary
                        )
                    }
                }
            }
        }

        // Persisted Recent Tabs Strip (restorable even after closing app from Recents)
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
                    LazyRow(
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

        // Bottom Primary Actions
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
private fun Swipeable3DTabCard(
    tab: BrowserTab,
    index: Int,
    totalCount: Int,
    isActive: Boolean,
    is3DMode: Boolean,
    scrollTiltX: Float,
    columnTiltY: Float,
    canReorder: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDuplicate: () -> Unit,
    onTogglePin: () -> Unit = {},
    onUnload: () -> Unit = {},
    onOpenInSplit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val offsetX = remember(tab.id) { Animatable(0f) }
    var cardWidthPx by remember { mutableFloatStateOf(420f) }
    var crossedThreshold by remember { mutableStateOf(false) }

    val dismissFraction = (abs(offsetX.value) / (cardWidthPx.coerceAtLeast(180f) * 0.42f)).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp)
            .onSizeChanged { cardWidthPx = it.width.toFloat().coerceAtLeast(180f) }
    ) {
        // Swipe-to-dismiss reveal backdrop
        if (abs(offsetX.value) > 6f) {
            val isSwipingRight = offsetX.value > 0f
            Box(
                contentAlignment = if (isSwipingRight) Alignment.CenterStart else Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (isSwipingRight) {
                                listOf(
                                    DangerRose.copy(alpha = 0.22f + dismissFraction * 0.5f),
                                    DangerRose.copy(alpha = 0.06f)
                                )
                            } else {
                                listOf(
                                    DangerRose.copy(alpha = 0.06f),
                                    DangerRose.copy(alpha = 0.22f + dismissFraction * 0.5f)
                                )
                            }
                        )
                    )
                    .padding(horizontal = 20.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.graphicsLayer {
                        val s = 0.78f + dismissFraction * 0.3f
                        scaleX = s
                        scaleY = s
                        alpha = (0.35f + dismissFraction * 0.65f).coerceIn(0f, 1f)
                    }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(DangerRose.copy(alpha = 0.9f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (dismissFraction >= 0.98f) "Release" else "Close",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = DangerRose
                    )
                }
            }
        }

        // Foreground 3D perspective card
        VisualTabCard3D(
            tab = tab,
            index = index,
            totalCount = totalCount,
            isActive = isActive,
            is3DMode = is3DMode,
            scrollTiltX = scrollTiltX,
            columnTiltY = columnTiltY,
            dragOffsetX = offsetX.value,
            cardWidthPx = cardWidthPx,
            density = density,
            canReorder = canReorder,
            onClick = onClick,
            onClose = onClose,
            onMoveLeft = onMoveLeft,
            onMoveRight = onMoveRight,
            onDuplicate = onDuplicate,
            onTogglePin = onTogglePin,
            onUnload = onUnload,
            onOpenInSplit = onOpenInSplit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(tab.id, cardWidthPx) {
                    val threshold = (cardWidthPx * 0.38f).coerceAtLeast(110f)
                    detectHorizontalDragGestures(
                        onDragStart = { crossedThreshold = false },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = offsetX.value + dragAmount
                            scope.launch { offsetX.snapTo(next) }
                            val nowPast = abs(next) >= threshold
                            if (nowPast && !crossedThreshold) {
                                crossedThreshold = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (!nowPast && crossedThreshold) {
                                crossedThreshold = false
                            }
                        },
                        onDragEnd = {
                            val current = offsetX.value
                            if (abs(current) >= threshold) {
                                val target = if (current > 0f) cardWidthPx * 1.45f else -cardWidthPx * 1.45f
                                scope.launch {
                                    offsetX.animateTo(
                                        targetValue = target,
                                        animationSpec = tween(durationMillis = 190)
                                    )
                                    onClose()
                                }
                            } else {
                                scope.launch {
                                    offsetX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                            }
                        }
                    )
                }
        )
    }
}

@Composable
private fun VisualTabCard3D(
    tab: BrowserTab,
    index: Int,
    totalCount: Int,
    isActive: Boolean,
    is3DMode: Boolean,
    scrollTiltX: Float,
    columnTiltY: Float,
    dragOffsetX: Float,
    cardWidthPx: Float,
    density: Float,
    canReorder: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDuplicate: () -> Unit,
    onTogglePin: () -> Unit = {},
    onUnload: () -> Unit = {},
    onOpenInSplit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var showCardMenu by remember { mutableStateOf(false) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.955f else if (isActive && is3DMode) 1.015f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "tab_card_scale"
    )
    val smoothTiltX by animateFloatAsState(
        targetValue = if (isPressed && is3DMode) 4.5f else scrollTiltX,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "tab_tilt_x"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val borderColor by animateColorAsState(
        targetValue = when {
            isActive && tab.isIncognito -> IncognitoAccent
            isActive -> primaryColor
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        },
        animationSpec = tween(220),
        label = "tab_card_border"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isActive) 2.4.dp else 1.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "tab_card_border_w"
    )
    val shadowDp by animateDpAsState(
        targetValue = when {
            isActive && is3DMode -> 10.dp
            is3DMode -> 5.dp
            isActive -> 5.dp
            else -> 1.dp
        },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "tab_card_shadow"
    )

    val domainLabel = remember(tab.url) { extractTabHost(tab.url) }
    val accentPair = remember(tab.url, tab.isIncognito, primaryColor) {
        resolveTabPreviewTheme(tab.url, tab.isIncognito, primaryColor)
    }
    val pageIcon = remember(tab.url, tab.isIncognito) { resolveTabPageIcon(tab.url, tab.isIncognito) }
    val isHttps = tab.url.startsWith("https://", ignoreCase = true)

    val dragRatio = (dragOffsetX / cardWidthPx.coerceAtLeast(180f)).coerceIn(-1.5f, 1.5f)
    val cardAlpha = (1f - dragRatio.absoluteValue * 0.42f).coerceIn(0.28f, 1f)

    val cardBg = if (tab.isIncognito) Color(0xFF131526) else MaterialTheme.colorScheme.surface
    val headerBg = if (tab.isIncognito) Color(0xFF1F233D) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
    val titleColor = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
    val subtleColor = if (tab.isIncognito) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        tonalElevation = if (isActive) 6.dp else 2.dp,
        shadowElevation = shadowDp,
        modifier = modifier
            .graphicsLayer {
                translationX = dragOffsetX
                cameraDistance = 14f * density
                rotationX = smoothTiltX
                rotationY = columnTiltY + dragRatio * 18f
                rotationZ = dragRatio * 6.5f
                val shrink = (1f - dragRatio.absoluteValue * 0.08f).coerceIn(0.86f, 1f)
                scaleX = pressScale * shrink
                scaleY = pressScale * shrink
                alpha = cardAlpha
            }
            .border(width = borderWidth, color = borderColor, shape = RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .testTag("tab_card_${tab.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Card Header (mini browser chrome)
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
                                text = { Text(if (tab.isPinned) "Unpin Tab" else "Pin Tab") },
                                onClick = {
                                    showCardMenu = false
                                    onTogglePin()
                                }
                            )
                            if (!isActive) {
                                DropdownMenuItem(
                                    text = { Text("Open in Split View") },
                                    onClick = {
                                        showCardMenu = false
                                        onOpenInSplit()
                                    }
                                )
                            }
                            if (!tab.isUnloaded && !isActive && tab.url.startsWith("http", ignoreCase = true)) {
                                DropdownMenuItem(
                                    text = { Text("Unload (Sleep)") },
                                    onClick = {
                                        showCardMenu = false
                                        onUnload()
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

                // Stylized 3D Visual Page Preview Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    accentPair.first.copy(alpha = if (tab.isIncognito) 0.42f else 0.18f),
                                    accentPair.second.copy(alpha = if (tab.isIncognito) 0.28f else 0.10f),
                                    if (tab.isIncognito) Color(0xFF0F172A) else MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .border(
                            width = 0.8.dp,
                            color = if (tab.isIncognito) IncognitoAccent.copy(alpha = 0.34f)
                            else accentPair.first.copy(alpha = 0.26f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(10.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Mini Domain Row + SSL lock badge
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (tab.isIncognito) IncognitoAccent.copy(alpha = 0.36f)
                                        else accentPair.first.copy(alpha = 0.20f)
                                    )
                            ) {
                                if (pageIcon != null) {
                                    Icon(
                                        imageVector = pageIcon,
                                        contentDescription = null,
                                        tint = if (tab.isIncognito) Color(0xFFE9D5FF) else accentPair.first,
                                        modifier = Modifier.size(14.dp)
                                    )
                                } else {
                                    Text(
                                        text = domainLabel.firstOrNull()?.uppercase() ?: "V",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (tab.isIncognito) Color(0xFFE9D5FF) else accentPair.first
                                    )
                                }
                            }
                            Text(
                                text = domainLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (tab.isIncognito) Color(0xFFE9D5FF) else accentPair.first,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isHttps) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "HTTPS secure",
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }

                        // Mini Page Layout Wireframe
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val barColor = if (tab.isIncognito) Color.White.copy(alpha = 0.16f)
                            else accentPair.first.copy(alpha = 0.16f)
                            val subtleBar = if (tab.isIncognito) Color.White.copy(alpha = 0.08f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(0.65f)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(barColor)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(0.35f)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(subtleBar)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(subtleBar)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(subtleBar)
                            )
                            Text(
                                text = tab.url,
                                style = MaterialTheme.typography.labelSmall,
                                color = subtleColor.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                    }
                }

                // Card Footer: Status Pill + Trackers + Close Button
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
                        if (tab.isPinned) {
                            Text(
                                text = "PIN",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                        if (tab.isUnloaded) {
                            Text(
                                text = "SLEEP",
                                style = MaterialTheme.typography.labelSmall,
                                color = com.example.ui.theme.WarningAmber,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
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

            // Subtle 3D glass sheen overlay
            if (is3DMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (tab.isIncognito) 0.06f else 0.14f),
                                    Color.Transparent,
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
        }
    }
}

private fun resolveTabPageIcon(url: String, isIncognito: Boolean): ImageVector? {
    if (isIncognito || url.startsWith("velto://incognito", ignoreCase = true)) {
        return Icons.Outlined.VisibilityOff
    }
    return when {
        url.startsWith("velto://start", true) -> Icons.Filled.Home
        url.startsWith("velto://history", true) -> Icons.Filled.History
        url.startsWith("velto://downloads", true) -> Icons.Filled.Download
        url.startsWith("velto://bookmarks", true) -> Icons.Filled.Bookmark
        url.startsWith("velto://passwords", true) -> Icons.Filled.Key
        url.startsWith("velto://extensions", true) -> Icons.Filled.Extension
        url.startsWith("velto://vpn", true) -> Icons.Filled.VpnLock
        url.startsWith("velto://speedtest", true) -> Icons.Filled.Speed
        url.startsWith("velto://settings", true) -> Icons.Filled.Settings
        else -> null
    }
}

private fun resolveTabPreviewTheme(
    url: String,
    isIncognito: Boolean,
    defaultPrimary: Color
): Pair<Color, Color> {
    if (isIncognito || url.startsWith("velto://incognito", true)) {
        return Color(0xFF7C3AED) to Color(0xFF312E81)
    }
    return when {
        url.startsWith("velto://start", true) -> defaultPrimary to VeltoCyan
        url.startsWith("velto://history", true) -> Color(0xFF8B5CF6) to Color(0xFF06B6D4)
        url.startsWith("velto://downloads", true) -> Color(0xFF0EA5E9) to Color(0xFF10B981)
        url.startsWith("velto://vpn", true) -> ShieldEmerald to Color(0xFF0284C7)
        url.startsWith("velto://speedtest", true) -> Color(0xFF10B981) to Color(0xFF3B82F6)
        url.startsWith("velto://passwords", true) -> Color(0xFFD946EF) to Color(0xFF6366F1)
        url.startsWith("velto://settings", true) -> Color(0xFFF59E0B) to Color(0xFF6366F1)
        url.startsWith("velto://bookmarks", true) -> Color(0xFF3B82F6) to Color(0xFF8B5CF6)
        url.startsWith("velto://extensions", true) -> Color(0xFF06B6D4) to Color(0xFF6366F1)
        else -> {
            val palette = listOf(
                Color(0xFF2563EB) to Color(0xFF06B6D4),
                Color(0xFF7C3AED) to Color(0xFFEC4899),
                Color(0xFF059669) to Color(0xFF0EA5E9),
                Color(0xFFEA580C) to Color(0xFFF59E0B),
                Color(0xFF0284C7) to Color(0xFF6366F1),
                Color(0xFFBE185D) to Color(0xFF8B5CF6)
            )
            palette[abs(extractTabHost(url).hashCode()) % palette.size]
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
