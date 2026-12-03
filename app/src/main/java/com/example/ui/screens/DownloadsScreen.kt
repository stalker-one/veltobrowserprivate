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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DownloadFilter
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState
import java.util.Locale

@Composable
fun DownloadsScreen(
    uiState: BrowserUiState,
    selectedFilter: DownloadFilter,
    onSelectFilter: (DownloadFilter) -> Unit,
    onTogglePauseResume: (String) -> Unit,
    onOpenDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onStartUrlDownload: (String) -> Unit,
    onOpenSystemDownloads: () -> Unit
) {
    var showUrlDialog by rememberSaveable { mutableStateOf(false) }
    var directUrl by rememberSaveable { mutableStateOf("") }

    val filtered = remember(uiState.downloads, selectedFilter) {
        when (selectedFilter) {
            DownloadFilter.ALL -> uiState.downloads
            DownloadFilter.ACTIVE -> uiState.downloads.filter {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED
            }
            DownloadFilter.COMPLETED -> uiState.downloads.filter {
                it.status == DownloadStatus.COMPLETED
            }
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
                .widthIn(max = 820.dp)
                .fillMaxSize()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Downloads",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Speed,
                            contentDescription = null,
                            tint = VeltoBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (uiState.activeDownloadCount > 0) {
                                "${uiState.activeDownloadCount} active · 4-stream turbo · Tap to pause"
                            } else {
                                "4-stream turbo downloader · Tap card to pause/resume"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showUrlDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("downloads_add_url_button")
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("URL")
                    }

                    Button(
                        onClick = onOpenSystemDownloads,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VeltoBlue),
                        modifier = Modifier.testTag("downloads_open_system_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Files")
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Filter Tabs
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DownloadFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { onSelectFilter(filter) }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("downloads_filter_${filter.name.lowercase()}")
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (filtered.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No downloads yet. Downloads use 4 parallel streams and support tap-to-pause and tap-to-resume.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }, contentType = { "download_card" }) { item ->
                        DownloadCard(
                            item = item,
                            onCardClick = {
                                if (item.status == DownloadStatus.COMPLETED) {
                                    onOpenDownload(item.id)
                                } else {
                                    onTogglePauseResume(item.id)
                                }
                            },
                            onTogglePauseResume = { onTogglePauseResume(item.id) },
                            onDelete = { onDeleteDownload(item.id) }
                        )
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Turbo File Download") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a direct download link to start a multi-stream pausable download.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = directUrl,
                        onValueChange = { directUrl = it },
                        label = { Text("https://...") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (directUrl.isNotBlank()) {
                                    onStartUrlDownload(directUrl)
                                    directUrl = ""
                                    showUrlDialog = false
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("downloads_direct_url_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onStartUrlDownload(directUrl)
                        directUrl = ""
                        showUrlDialog = false
                    },
                    enabled = directUrl.isNotBlank()
                ) {
                    Text("Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DownloadCard(
    item: DownloadItem,
    onCardClick: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = when (item.status) {
        DownloadStatus.DOWNLOADING -> VeltoBlue
        DownloadStatus.PAUSED -> WarningAmber
        DownloadStatus.COMPLETED -> ShieldEmerald
        DownloadStatus.FAILED -> DangerRose
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onCardClick() }
            .testTag("download_card_${item.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeColor.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = item.fileType,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val statusDetail = item.speedLabel.ifBlank { item.status.label }
                    val sizeSummary = if (item.totalMb > 0f) {
                        String.format(
                            Locale.US,
                            "%.1f MB / %.1f MB · %s",
                            item.downloadedMb,
                            item.totalMb,
                            statusDetail
                        )
                    } else {
                        String.format(
                            Locale.US,
                            "%.1f MB · %s",
                            item.downloadedMb,
                            statusDetail
                        )
                    }
                    Text(
                        text = sizeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == DownloadStatus.DOWNLOADING) {
                            VeltoBlue
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (item.status) {
                    DownloadStatus.DOWNLOADING -> {
                        IconButton(
                            onClick = onTogglePauseResume,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("toggle_download_${item.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(VeltoBlue.copy(alpha = 0.14f))
                            ) {
                                Icon(
                                    Icons.Filled.Pause,
                                    contentDescription = "Pause download",
                                    tint = VeltoBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        IconButton(
                            onClick = onTogglePauseResume,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("toggle_download_${item.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(ShieldEmerald.copy(alpha = 0.16f))
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = "Resume download",
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Completed",
                            tint = ShieldEmerald,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .size(22.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("delete_download_${item.id}")
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Delete download",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.PAUSED) {
                Spacer(Modifier.height(10.dp))
                if (item.totalMb > 0f) {
                    LinearProgressIndicator(
                        progress = { item.progress },
                        color = badgeColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        color = badgeColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}
