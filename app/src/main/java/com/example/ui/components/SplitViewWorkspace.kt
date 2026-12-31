package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BrowserTab
import com.example.model.SplitViewOrientation

/**
 * Dual-pane split view container hosting the primary active tab alongside an independent
 * secondary tab. Guarantees the two panes never render the same tab/WebView instance.
 */
@Composable
fun SplitViewWorkspace(
    primaryTab: BrowserTab,
    secondaryTab: BrowserTab?,
    availableTabs: List<BrowserTab>,
    orientation: SplitViewOrientation,
    splitFraction: Float,
    onSplitFractionChange: (Float) -> Unit,
    onToggleOrientation: () -> Unit,
    onSwapPanes: () -> Unit,
    onSelectSecondaryTab: (String) -> Unit,
    onCreateSecondaryTab: () -> Unit,
    onPaneBack: (String) -> Unit,
    onPaneReload: (String) -> Unit,
    onExitSplitView: () -> Unit,
    modifier: Modifier = Modifier,
    renderPane: @Composable (tab: BrowserTab, isPrimary: Boolean) -> Unit
) {
    val density = LocalDensity.current
    val safeSecondary = secondaryTab?.takeIf { it.id != primaryTab.id }
    val selectableForSecondary = remember(availableTabs, primaryTab.id) {
        availableTabs.filter { it.id != primaryTab.id }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .testTag("split_view_workspace")
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val clampedFraction = splitFraction.coerceIn(0.28f, 0.72f)
        val isHorizontal = orientation == SplitViewOrientation.HORIZONTAL

        val dividerBar: @Composable () -> Unit = {
            if (isHorizontal) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(12.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .draggable(
                            orientation = Orientation.Horizontal,
                            state = rememberDraggableState { delta ->
                                onSplitFractionChange((clampedFraction + delta / totalWidthPx).coerceIn(0.28f, 0.72f))
                            }
                        )
                        .testTag("split_view_divider"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                onSplitFractionChange((clampedFraction + delta / totalHeightPx).coerceIn(0.28f, 0.72f))
                            }
                        )
                        .testTag("split_view_divider"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
            }
        }

        val primaryPane: @Composable (Modifier) -> Unit = { paneModifier ->
            Column(modifier = paneModifier.clip(RoundedCornerShape(8.dp))) {
                SplitPaneToolbar(
                    title = primaryTab.title.ifBlank { primaryTab.url },
                    subtitle = "Pane 1",
                    isPrimary = true,
                    selectableTabs = emptyList(),
                    orientation = orientation,
                    onBack = { onPaneBack(primaryTab.id) },
                    onReload = { onPaneReload(primaryTab.id) },
                    onSelectTab = {},
                    onToggleOrientation = onToggleOrientation,
                    onSwapPanes = if (safeSecondary != null) onSwapPanes else null,
                    onClose = onExitSplitView
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    renderPane(primaryTab, true)
                }
            }
        }

        val secondaryPane: @Composable (Modifier) -> Unit = { paneModifier ->
            Column(modifier = paneModifier.clip(RoundedCornerShape(8.dp))) {
                SplitPaneToolbar(
                    title = safeSecondary?.title?.ifBlank { safeSecondary.url } ?: "Choose a Tab",
                    subtitle = "Pane 2",
                    isPrimary = false,
                    selectableTabs = selectableForSecondary,
                    orientation = orientation,
                    onBack = { safeSecondary?.let { onPaneBack(it.id) } },
                    onReload = { safeSecondary?.let { onPaneReload(it.id) } },
                    onSelectTab = onSelectSecondaryTab,
                    onToggleOrientation = onToggleOrientation,
                    onSwapPanes = if (safeSecondary != null) onSwapPanes else null,
                    onClose = onExitSplitView
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (safeSecondary != null) {
                        renderPane(safeSecondary, false)
                    } else {
                        SplitPaneEmptyPicker(
                            availableTabs = selectableForSecondary,
                            onSelectTab = onSelectSecondaryTab,
                            onCreateNewTab = onCreateSecondaryTab
                        )
                    }
                }
            }
        }

        if (isHorizontal) {
            Row(modifier = Modifier.fillMaxSize()) {
                primaryPane(Modifier.weight(clampedFraction).fillMaxHeight())
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                dividerBar()
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                secondaryPane(Modifier.weight(1f - clampedFraction).fillMaxHeight())
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                primaryPane(Modifier.weight(clampedFraction).fillMaxWidth())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                dividerBar()
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                secondaryPane(Modifier.weight(1f - clampedFraction).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SplitPaneToolbar(
    title: String,
    subtitle: String,
    isPrimary: Boolean,
    selectableTabs: List<BrowserTab>,
    orientation: SplitViewOrientation,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onSelectTab: (String) -> Unit,
    onToggleOrientation: () -> Unit,
    onSwapPanes: (() -> Unit)?,
    onClose: () -> Unit
) {
    var showTabPicker by remember { mutableStateOf(false) }

    Surface(
        color = if (isPrimary) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag(if (isPrimary) "split_primary_back" else "split_secondary_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back in $subtitle",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onReload,
                modifier = Modifier.testTag(if (isPrimary) "split_primary_reload" else "split_secondary_reload")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reload $subtitle",
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = !isPrimary && selectableTabs.isNotEmpty()) {
                        showTabPicker = true
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = if (isPrimary) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPrimary) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!isPrimary) {
                    DropdownMenu(
                        expanded = showTabPicker,
                        onDismissRequest = { showTabPicker = false }
                    ) {
                        selectableTabs.forEach { tab ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = tab.title.ifBlank { "Untitled Tab" },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = tab.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showTabPicker = false
                                    onSelectTab(tab.id)
                                }
                            )
                        }
                    }
                }
            }

            if (isPrimary) {
                IconButton(
                    onClick = onToggleOrientation,
                    modifier = Modifier.testTag("split_toggle_orientation")
                ) {
                    Icon(
                        imageVector = if (orientation == SplitViewOrientation.HORIZONTAL) {
                            Icons.Rounded.ViewStream
                        } else {
                            Icons.Rounded.ViewAgenda
                        },
                        contentDescription = "Switch split orientation",
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (onSwapPanes != null) {
                    IconButton(
                        onClick = onSwapPanes,
                        modifier = Modifier.testTag("split_swap_panes")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Swap panes",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("split_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Exit split view",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitPaneEmptyPicker(
    availableTabs: List<BrowserTab>,
    onSelectTab: (String) -> Unit,
    onCreateNewTab: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.VerticalSplit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Open a second tab side by side",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Pick an open tab below or open a fresh Start Page in Pane 2.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onCreateNewTab,
            modifier = Modifier.testTag("split_new_secondary_tab_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Open New Tab Here")
        }
        if (availableTabs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(availableTabs, key = { it.id }) { tab ->
                    OutlinedButton(
                        onClick = { onSelectTab(tab.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tab.title.ifBlank { tab.url },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
