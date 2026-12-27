package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BookmarkItem
import com.example.ui.theme.DangerRose
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState

@Composable
fun BookmarksScreen(
    uiState: BrowserUiState,
    isDesktopMode: Boolean,
    selectedFolder: String,
    isGridView: Boolean,
    onSelectFolder: (String) -> Unit,
    onToggleGridView: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onOpenBookmark: (String, String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onEditBookmark: (id: String, title: String, url: String, folder: String) -> Unit = { _, _, _, _ -> },
    onTogglePinToSpeedDial: (BookmarkItem) -> Unit = {},
    onImportBookmarksHtml: (Uri) -> Unit = {},
    onExportBookmarksHtml: (Uri) -> Unit = {},
    onShowToast: (String) -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    val folders = listOf(
        "All Bookmarks",
        "Bookmarks Bar",
        "Development",
        "Reading List",
        "Work & Design"
    )
    val editableFolders = remember { folders.drop(1) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<BookmarkItem?>(null) }

    val importHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBookmarksHtml(uri)
    }
    val exportHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) onExportBookmarksHtml(uri)
    }

    val speedDialUrls = remember(uiState.speedDial) {
        uiState.speedDial.map { it.url.trim().lowercase() }.toHashSet()
    }

    val filtered = remember(uiState.bookmarks, selectedFolder, searchQuery) {
        uiState.bookmarks.filter { item ->
            val matchesFolder = selectedFolder == "All Bookmarks" ||
                item.folder == selectedFolder
            val matchesSearch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true)
            matchesFolder && matchesSearch
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val showSidebar = isDesktopMode && maxWidth >= 680.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (showSidebar) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(220.dp)
                        .fillMaxHeight()
                        .border(0.5.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Text(
                            text = "Bookmark Folders",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        folders.forEach { folder ->
                            val selected = selectedFolder == folder
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    )
                                    .clickable { onSelectFolder(folder) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("bookmark_folder_${folder.lowercase().replace(" ", "_")}")
                            ) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = folder,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bookmarks",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${filtered.size} saved in $selectedFolder",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleGridView,
                            modifier = Modifier.testTag("bookmarks_view_toggle")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                                contentDescription = "Toggle Grid or List view"
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("bookmarks_overflow_menu")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "Import or export bookmarks"
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Import Bookmarks (HTML)") },
                                    onClick = {
                                        showOverflowMenu = false
                                        importHtmlLauncher.launch(arrayOf("text/html", "application/xhtml+xml", "*/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export Bookmarks (HTML)") },
                                    onClick = {
                                        showOverflowMenu = false
                                        exportHtmlLauncher.launch("velto_bookmarks.html")
                                    }
                                )
                            }
                        }
                        Button(
                            onClick = onOpenAddDialog,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("bookmarks_add_button")
                        ) {
                            Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search bookmarks...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bookmarks_search_input")
                )

                if (!showSidebar) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        folders.forEach { folder ->
                            val selected = selectedFolder == folder
                            Text(
                                text = folder,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .clickable { onSelectFolder(folder) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (filtered.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = "No bookmarks match your filter. Tap Add or import an HTML file from Chrome.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (isGridView) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }, contentType = { "bookmark_card" }) { bm ->
                            BookmarkCard(
                                item = bm,
                                isPinnedToSpeedDial = bm.url.trim().lowercase() in speedDialUrls,
                                onOpen = { onOpenBookmark(bm.url, bm.title) },
                                onEdit = { editingBookmark = bm },
                                onTogglePin = { onTogglePinToSpeedDial(bm) },
                                onCopyUrl = {
                                    clipboard.setText(AnnotatedString(bm.url))
                                    onShowToast("URL copied")
                                },
                                onDelete = { onDeleteBookmark(bm.id) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }, contentType = { "bookmark_card" }) { bm ->
                            BookmarkCard(
                                item = bm,
                                isPinnedToSpeedDial = bm.url.trim().lowercase() in speedDialUrls,
                                onOpen = { onOpenBookmark(bm.url, bm.title) },
                                onEdit = { editingBookmark = bm },
                                onTogglePin = { onTogglePinToSpeedDial(bm) },
                                onCopyUrl = {
                                    clipboard.setText(AnnotatedString(bm.url))
                                    onShowToast("URL copied")
                                },
                                onDelete = { onDeleteBookmark(bm.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    val targetEdit = editingBookmark
    if (targetEdit != null) {
        EditBookmarkDialog(
            item = targetEdit,
            folders = editableFolders,
            onSave = { title, url, folder ->
                onEditBookmark(targetEdit.id, title, url, folder)
                editingBookmark = null
            },
            onDismiss = { editingBookmark = null }
        )
    }
}

@Composable
private fun EditBookmarkDialog(
    item: BookmarkItem,
    folders: List<String>,
    onSave: (title: String, url: String, folder: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by rememberSaveable(item.id) { mutableStateOf(item.title) }
    var url by rememberSaveable(item.id) { mutableStateOf(item.url) }
    var folder by rememberSaveable(item.id) { mutableStateOf(item.folder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit bookmark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Folder",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    folders.forEach { f ->
                        FilterChip(
                            selected = folder == f,
                            onClick = { folder = f },
                            label = { Text(f) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title.trim().ifBlank { url.trim() }, url.trim(), folder) },
                enabled = url.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun BookmarkCard(
    item: BookmarkItem,
    isPinnedToSpeedDial: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpen() }
            .testTag("bookmark_item_${item.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
        ) {
            Icon(
                Icons.Filled.Star,
                contentDescription = null,
                tint = WarningAmber,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.folder} · ${item.createdAt}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("bookmark_more_${item.id}")
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "Bookmark options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        onClick = { menuExpanded = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isPinnedToSpeedDial) "Remove from Speed Dial" else "Pin to Speed Dial") },
                        onClick = { menuExpanded = false; onTogglePin() }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy URL") },
                        onClick = { menuExpanded = false; onCopyUrl() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = DangerRose) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}
