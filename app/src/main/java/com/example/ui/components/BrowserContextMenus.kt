package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BrowserTab
import com.example.model.BrowserWorkspace
import com.example.model.TabGroup

/**
 * Reusable tab context menu covering Floorp-inspired tab operations:
 * duplicate, pin, group, move to workspace, split view, unload/sleep, close relatives.
 */
@Composable
fun TabContextMenu(
    expanded: Boolean,
    tab: BrowserTab,
    workspaces: List<BrowserWorkspace>,
    groups: List<TabGroup>,
    canReopenClosed: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onDuplicate: () -> Unit,
    onTogglePin: () -> Unit,
    onOpenInSplitView: () -> Unit,
    onUnloadTab: () -> Unit,
    onReload: () -> Unit,
    onReopenClosed: () -> Unit,
    onMoveToWorkspace: (String) -> Unit,
    onAssignToGroup: (String?) -> Unit,
    onRequestNewGroup: () -> Unit,
    onCloseTab: () -> Unit,
    onCloseLeft: () -> Unit,
    onCloseRight: () -> Unit,
    onCloseOthers: () -> Unit,
    onCloseGroup: (String) -> Unit,
    onNewTabToRight: (() -> Unit)? = null,
    onToggleMute: (() -> Unit)? = null,
    onRenameTab: (() -> Unit)? = null,
    onBookmarkTab: (() -> Unit)? = null,
    onOpenExternal: (() -> Unit)? = null,
    onAskAi: (() -> Unit)? = null,
    onMoveLeft: (() -> Unit)? = null,
    onMoveRight: (() -> Unit)? = null,
    onCloseDuplicates: (() -> Unit)? = null,
    onConfigureAutoRefresh: (() -> Unit)? = null
) {
    val activeGroup = remember(tab.groupId, groups) {
        groups.firstOrNull { it.id == tab.groupId }
    }
    var submenu by remember(expanded) { mutableStateOf("root") }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("tab_context_menu")
    ) {
        when (submenu) {
            "workspace" -> {
                DropdownMenuItem(
                    text = { Text("← Back") },
                    onClick = { submenu = "root" }
                )
                HorizontalDivider()
                workspaces.forEach { ws ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = ws.name + if (ws.id == tab.workspaceId) " (Current)" else "",
                                fontWeight = if (ws.id == tab.workspaceId) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(ws.colorHex))
                            )
                        },
                        enabled = ws.id != tab.workspaceId && !tab.isIncognito,
                        onClick = {
                            onDismiss()
                            onMoveToWorkspace(ws.id)
                        }
                    )
                }
            }
            "group" -> {
                DropdownMenuItem(
                    text = { Text("← Back") },
                    onClick = { submenu = "root" }
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("New Group...") },
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        onDismiss()
                        onRequestNewGroup()
                    }
                )
                if (tab.groupId != null) {
                    DropdownMenuItem(
                        text = { Text("Remove from Group") },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            onDismiss()
                            onAssignToGroup(null)
                        }
                    )
                }
                groups.filter { it.workspaceId == tab.workspaceId }.forEach { grp ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = grp.name + if (grp.id == tab.groupId) " ✓" else "",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(grp.colorHex))
                            )
                        },
                        onClick = {
                            onDismiss()
                            onAssignToGroup(grp.id)
                        }
                    )
                }
            }
            "move" -> {
                DropdownMenuItem(text = { Text("← Back") }, onClick = { submenu = "root" })
                HorizontalDivider()
                if (onMoveLeft != null) {
                    DropdownMenuItem(
                        text = { Text("Move Tab Left") },
                        onClick = { onDismiss(); onMoveLeft() }
                    )
                }
                if (onMoveRight != null) {
                    DropdownMenuItem(
                        text = { Text("Move Tab Right") },
                        onClick = { onDismiss(); onMoveRight() }
                    )
                }
            }
            "close_multi" -> {
                DropdownMenuItem(text = { Text("← Back") }, onClick = { submenu = "root" })
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Close Tabs to Left") },
                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onCloseLeft() }
                )
                DropdownMenuItem(
                    text = { Text("Close Tabs to Right") },
                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onCloseRight() }
                )
                DropdownMenuItem(
                    text = { Text("Close Other Tabs") },
                    leadingIcon = { Icon(Icons.Rounded.Tab, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onCloseOthers() }
                )
            }
            else -> {
                DropdownMenuItem(
                    text = { Text("New Tab") },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onNewTab() }
                )
                if (onNewTabToRight != null) {
                    DropdownMenuItem(
                        text = { Text("New Tab to Right") },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onNewTabToRight() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Reload") },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onReload() }
                )
                if (onConfigureAutoRefresh != null && tab.url.startsWith("http", true)) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (tab.autoRefreshEnabled && tab.autoRefreshSeconds > 0)
                                    "Auto-Refresh (${tab.autoRefreshSeconds}s)"
                                else "Auto-Refresh..."
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onConfigureAutoRefresh() }
                    )
                }
                if (onToggleMute != null) {
                    DropdownMenuItem(
                        text = { Text(if (tab.isMuted) "Unmute Tab" else "Mute Tab") },
                        leadingIcon = {
                            Icon(
                                if (tab.isMuted) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = { onDismiss(); onToggleMute() }
                    )
                }
                if (onRenameTab != null) {
                    DropdownMenuItem(
                        text = { Text("Rename Tab...") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onRenameTab() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Duplicate Tab") },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onDuplicate() }
                )
                DropdownMenuItem(
                    text = { Text(if (tab.isPinned) "Unpin Tab" else "Pin Tab") },
                    leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onTogglePin() }
                )
                DropdownMenuItem(
                    text = { Text("Open in Split View") },
                    leadingIcon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onOpenInSplitView() }
                )
                if (onAskAi != null && tab.url.startsWith("http", true)) {
                    DropdownMenuItem(
                        text = { Text("Ask Velto AI") },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onAskAi() }
                    )
                }
                if (onBookmarkTab != null && tab.url.startsWith("http", true)) {
                    DropdownMenuItem(
                        text = { Text("Bookmark Tab...") },
                        leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onBookmarkTab() }
                    )
                }
                if (onOpenExternal != null && tab.url.startsWith("http", true)) {
                    DropdownMenuItem(
                        text = { Text("Open in External Browser") },
                        leadingIcon = { Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onOpenExternal() }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(activeGroup?.let { "Group: ${it.name}" } ?: "Add to Tab Group") },
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { submenu = "group" }
                )
                if (!tab.isIncognito && workspaces.size > 1) {
                    DropdownMenuItem(
                        text = { Text("Move to Workspace") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { submenu = "workspace" }
                    )
                }
                if (onMoveLeft != null || onMoveRight != null) {
                    DropdownMenuItem(
                        text = { Text("Move Tab") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { submenu = "move" }
                    )
                }
                if (tab.url.startsWith("http", ignoreCase = true) && !tab.isUnloaded) {
                    DropdownMenuItem(
                        text = { Text("Unload Tab (Sleep)") },
                        leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onUnloadTab() }
                    )
                }
                if (canReopenClosed) {
                    DropdownMenuItem(
                        text = { Text("Reopen Closed Tab") },
                        leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onReopenClosed() }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Close Tab") },
                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onCloseTab() }
                )
                if (onCloseDuplicates != null) {
                    DropdownMenuItem(
                        text = { Text("Close Duplicate Tabs") },
                        leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onCloseDuplicates() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Close Multiple Tabs") },
                    leadingIcon = { Icon(Icons.Rounded.Tab, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { submenu = "close_multi" }
                )
                if (activeGroup != null) {
                    DropdownMenuItem(
                        text = { Text("Close Group \"${activeGroup.name}\"") },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onDismiss(); onCloseGroup(activeGroup.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun RenameTabDialog(
    initialLabel: String,
    fallbackTitle: String,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit
) {
    var text by remember(initialLabel) { mutableStateOf(initialLabel) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Tab") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                label = { Text("Custom Label") },
                placeholder = { Text(fallbackTitle.take(32)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("rename_tab_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(text.trim().ifBlank { null }) },
                modifier = Modifier.testTag("rename_tab_save_button")
            ) { Text("Save") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initialLabel.isNotBlank()) {
                    TextButton(onClick = { onSave(null) }) { Text("Reset") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun AutoRefreshDialog(
    currentSeconds: Int,
    currentlyEnabled: Boolean,
    onDismiss: () -> Unit,
    onApply: (seconds: Int, enabled: Boolean) -> Unit
) {
    val presets = listOf(0 to "Off", 30 to "30 sec", 60 to "1 min", 300 to "5 min", 900 to "15 min")
    var selected by remember { mutableStateOf(if (currentlyEnabled) currentSeconds else 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tab Auto-Refresh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Automatically reloads this page while idle. Pauses when hidden, private, playing media, or editing forms.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                presets.forEach { (sec, label) ->
                    Surface(
                        color = if (selected == sec) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = sec }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            if (selected == sec) {
                                Text("Selected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(selected, selected > 0) }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CreateTabGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, colorHex: Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableLongStateOf(BrowserWorkspace.paletteHexes.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Tab Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("Group Name") },
                    placeholder = { Text("e.g. Research, Docs, Shopping") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tab_group_name_input")
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowserWorkspace.paletteHexes.forEach { colorHex ->
                        val isSelected = selectedColor == colorHex
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(colorHex))
                                .clickable { selectedColor = colorHex }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) onCreate(name.trim(), selectedColor)
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("tab_group_create_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Context action sheet for webpage content (links, images, selected text, and page actions).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebContentContextSheet(
    pageUrl: String,
    linkUrl: String?,
    imageUrl: String?,
    selectedText: String?,
    onDismiss: () -> Unit,
    onOpenInNewTab: (String) -> Unit,
    onOpenInIncognito: (String) -> Unit,
    onOpenInSplitView: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onShareUrl: (String) -> Unit,
    onSearchSelection: (String) -> Unit,
    onDownloadImage: (String) -> Unit,
    onShowPageQr: () -> Unit,
    onReloadPage: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("web_content_context_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            val header = when {
                !linkUrl.isNullOrBlank() -> "Link Actions"
                !imageUrl.isNullOrBlank() -> "Image Actions"
                !selectedText.isNullOrBlank() -> "Selection Actions"
                else -> "Page Actions"
            }
            val subheader = linkUrl?.takeIf { it.isNotBlank() }
                ?: imageUrl?.takeIf { it.isNotBlank() }
                ?: selectedText?.takeIf { it.isNotBlank() }
                ?: pageUrl

            Text(
                text = header,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Text(
                text = subheader,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()

            if (!linkUrl.isNullOrBlank()) {
                ListItem(
                    headlineContent = { Text("Open Link in New Tab") },
                    leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onOpenInNewTab(linkUrl) }
                )
                ListItem(
                    headlineContent = { Text("Open Link in Incognito") },
                    leadingContent = { Icon(Icons.Rounded.Tab, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onOpenInIncognito(linkUrl) }
                )
                ListItem(
                    headlineContent = { Text("Open Link in Split View") },
                    leadingContent = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onOpenInSplitView(linkUrl) }
                )
                ListItem(
                    headlineContent = { Text("Copy Link Address") },
                    leadingContent = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onCopyText(linkUrl, "Link copied") }
                )
                ListItem(
                    headlineContent = { Text("Share Link") },
                    leadingContent = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onShareUrl(linkUrl) }
                )
                HorizontalDivider()
            }

            if (!imageUrl.isNullOrBlank()) {
                ListItem(
                    headlineContent = { Text("Download Image") },
                    leadingContent = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onDownloadImage(imageUrl) }
                )
                ListItem(
                    headlineContent = { Text("Open Image in New Tab") },
                    leadingContent = { Icon(Icons.Rounded.Image, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onOpenInNewTab(imageUrl) }
                )
                ListItem(
                    headlineContent = { Text("Copy Image Address") },
                    leadingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onCopyText(imageUrl, "Image link copied") }
                )
                HorizontalDivider()
            }

            if (!selectedText.isNullOrBlank()) {
                ListItem(
                    headlineContent = { Text("Copy Selected Text") },
                    leadingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onCopyText(selectedText, "Text copied") }
                )
                ListItem(
                    headlineContent = { Text("Search Web for Selection") },
                    leadingContent = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onSearchSelection(selectedText) }
                )
                HorizontalDivider()
            }

            ListItem(
                headlineContent = { Text("Reload Page") },
                leadingContent = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                modifier = Modifier.clickable { onDismiss(); onReloadPage() }
            )
            if (pageUrl.startsWith("http", ignoreCase = true)) {
                ListItem(
                    headlineContent = { Text("Copy Page URL") },
                    leadingContent = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onCopyText(pageUrl, "Page URL copied") }
                )
                ListItem(
                    headlineContent = { Text("Share Page") },
                    leadingContent = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onShareUrl(pageUrl) }
                )
                ListItem(
                    headlineContent = { Text("Show Page QR Code") },
                    leadingContent = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onShowPageQr() }
                )
            }
        }
    }
}
