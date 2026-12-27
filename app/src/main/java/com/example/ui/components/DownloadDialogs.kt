package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.FileChecksumResult
import com.example.model.DownloadItem
import com.example.model.DownloadSettings
import com.example.model.DownloadSortOrder
import com.example.model.DownloadStatus
import com.example.ui.theme.DangerRose
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DownloadSortDialog(
    current: DownloadSortOrder,
    onSelect: (DownloadSortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sort downloads") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                DownloadSortOrder.entries.forEach { order ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelect(order)
                                onDismiss()
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                            .testTag("download_sort_${order.name.lowercase()}")
                    ) {
                        RadioButton(
                            selected = current == order,
                            onClick = {
                                onSelect(order)
                                onDismiss()
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = order.label,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun BatchDownloadDialog(
    onEnqueueBatch: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var rawUrls by rememberSaveable { mutableStateOf("") }

    val txtPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { text ->
                rawUrls = if (rawUrls.isBlank()) text else "$rawUrls\n$text"
            }
        }
    }

    val validUrls = remember(rawUrls) {
        rawUrls.lines()
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Download") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter one direct HTTP/HTTPS download link per line, paste from clipboard, or import a .txt link list.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val clipText = clipboard.getText()?.text.orEmpty()
                            if (clipText.isNotBlank()) {
                                rawUrls = if (rawUrls.isBlank()) clipText else "$rawUrls\n$clipText"
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_paste_clipboard_button")
                    ) {
                        Icon(Icons.Filled.ContentPaste, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }
                    OutlinedButton(
                        onClick = { txtPicker.launch(arrayOf("text/plain", "*/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_import_txt_button")
                    ) {
                        Icon(Icons.Filled.UploadFile, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import .txt")
                    }
                }
                OutlinedTextField(
                    value = rawUrls,
                    onValueChange = { rawUrls = it },
                    placeholder = { Text("https://example.com/file1.zip\nhttps://example.com/file2.mp4") },
                    minLines = 5,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("batch_urls_input")
                )
                Text(
                    text = if (validUrls.isEmpty()) "0 valid links detected"
                    else "${validUrls.size} unique link${if (validUrls.size == 1) "" else "s"} ready to queue",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (validUrls.isNotEmpty()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onEnqueueBatch(validUrls)
                    onDismiss()
                },
                enabled = validUrls.isNotEmpty(),
                modifier = Modifier.testTag("batch_enqueue_button")
            ) {
                Text("Queue ${validUrls.size}")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DownloadSettingsDialog(
    settings: DownloadSettings,
    onUpdate: (DownloadSettings) -> Unit,
    onOpenFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download Engine Settings") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                // Max concurrent downloads
                Column {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Max concurrent downloads", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${settings.maxConcurrentDownloads}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.maxConcurrentDownloads.toFloat(),
                        onValueChange = { onUpdate(settings.copy(maxConcurrentDownloads = it.roundToInt().coerceIn(1, 6))) },
                        valueRange = 1f..6f,
                        steps = 4
                    )
                }

                // Connections per download
                Column {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Connections per file", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${settings.defaultConnections} streams",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.defaultConnections.toFloat(),
                        onValueChange = { onUpdate(settings.copy(defaultConnections = it.roundToInt().coerceIn(1, 12))) },
                        valueRange = 1f..12f,
                        steps = 10
                    )
                }

                // Speed limit
                Column {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Speed limit", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = when {
                                settings.speedLimitKbps <= 0 -> "Unlimited"
                                settings.speedLimitKbps >= 1024 -> String.format(Locale.US, "%.1f MB/s", settings.speedLimitKbps / 1024f)
                                else -> "${settings.speedLimitKbps} KB/s"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.speedLimitKbps.coerceIn(0, 20480).toFloat(),
                        onValueChange = {
                            val stepped = ((it / 256f).roundToInt() * 256).coerceIn(0, 20480)
                            onUpdate(settings.copy(speedLimitKbps = stepped))
                        },
                        valueRange = 0f..20480f
                    )
                }

                HorizontalDivider()

                DownloadSettingSwitchRow(
                    title = "Wi-Fi only",
                    subtitle = "Queue downloads while on metered mobile data",
                    checked = settings.wifiOnly,
                    onCheckedChange = { onUpdate(settings.copy(wifiOnly = it)) }
                )
                DownloadSettingSwitchRow(
                    title = "Pause on low battery",
                    subtitle = "Wait when unplugged and below 15% charge",
                    checked = settings.pauseOnLowBattery,
                    onCheckedChange = { onUpdate(settings.copy(pauseOnLowBattery = it)) }
                )
                DownloadSettingSwitchRow(
                    title = "Keep screen awake",
                    subtitle = "Prevent sleep while Downloads screen has active files",
                    checked = settings.keepScreenAwake,
                    onCheckedChange = { onUpdate(settings.copy(keepScreenAwake = it)) }
                )
                DownloadSettingSwitchRow(
                    title = "Auto-categorize folders",
                    subtitle = "Save into Downloads/Velto/<Videos|Audio|APKs|...>",
                    checked = settings.autoCategorize,
                    onCheckedChange = { onUpdate(settings.copy(autoCategorize = it)) }
                )

                HorizontalDivider()

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenFolder() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Storage location", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = if (settings.autoCategorize) "Internal Storage / Downloads / Velto"
                                else "Internal Storage / Downloads",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun DownloadSettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadActionsSheet(
    item: DownloadItem,
    isApk: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onVerifyChecksum: () -> Unit,
    onShowInFolder: () -> Unit,
    onCopyUrl: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Download actions",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                text = item.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            ActionSheetRow(
                label = if (isApk && item.status == DownloadStatus.COMPLETED) "Install APK" else "Open",
                enabled = item.status == DownloadStatus.COMPLETED,
                onClick = { onDismiss(); onOpen() }
            )
            ActionSheetRow(
                label = "Share file",
                enabled = item.status == DownloadStatus.COMPLETED,
                onClick = { onDismiss(); onShare() }
            )
            ActionSheetRow(
                label = "Verify Checksum",
                enabled = item.status == DownloadStatus.COMPLETED,
                onClick = { onDismiss(); onVerifyChecksum() }
            )
            ActionSheetRow(
                label = "Show in folder",
                onClick = { onDismiss(); onShowInFolder() }
            )
            ActionSheetRow(
                label = "Copy download link",
                onClick = { onDismiss(); onCopyUrl() }
            )
            ActionSheetRow(
                label = "Task details",
                onClick = { onDismiss(); onDetails() }
            )
            ActionSheetRow(
                label = "Delete download",
                isDestructive = true,
                onClick = { onDismiss(); onDelete() }
            )
        }
    }
}

@Composable
private fun ActionSheetRow(
    label: String,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        isDestructive -> DangerRose
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp)
            .testTag("download_action_${label.lowercase().replace(" ", "_")}")
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor
        )
    }
}

@Composable
fun DownloadTaskDetailsDialog(
    item: DownloadItem,
    onOpen: () -> Unit,
    onVerifyChecksum: () -> Unit,
    onCopyUrl: () -> Unit,
    onDismiss: () -> Unit
) {
    val formattedDate = remember(item.addedAtMs) {
        SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US).format(Date(item.addedAtMs))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Task details",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                DetailRow("File name", item.fileName)
                DetailRow("Status", item.status.label + if (item.speedLabel.isNotBlank()) " · ${item.speedLabel}" else "")
                DetailRow("Category", item.category)
                DetailRow(
                    "Progress",
                    if (item.totalMb > 0f) {
                        String.format(
                            Locale.US,
                            "%.2f MB / %.2f MB (%d%%)",
                            item.downloadedMb,
                            item.totalMb,
                            (item.progress * 100).roundToInt()
                        )
                    } else {
                        String.format(Locale.US, "%.2f MB downloaded", item.downloadedMb)
                    }
                )
                if (item.totalMb > 0f) {
                    LinearProgressIndicator(
                        progress = { item.progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                    )
                }
                DetailRow("Added", formattedDate)
                DetailRow("URL", item.url)
                if (!item.localFilePath.isNullOrBlank()) {
                    DetailRow("Saved location", item.localFilePath)
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCopyUrl, modifier = Modifier.weight(1f)) {
                        Text("Copy Link")
                    }
                    if (item.status == DownloadStatus.COMPLETED) {
                        OutlinedButton(onClick = onVerifyChecksum, modifier = Modifier.weight(1f)) {
                            Text("Checksum")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (item.status == DownloadStatus.COMPLETED) {
                Button(onClick = { onDismiss(); onOpen() }) { Text("Open") }
            } else {
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            if (item.status == DownloadStatus.COMPLETED) {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun DownloadChecksumDialog(
    fileName: String,
    result: FileChecksumResult?,
    isLoading: Boolean,
    onCopyHash: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.VerifiedUser, contentDescription = null) },
        title = { Text("Verify Checksum") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text("Calculating SHA-256 and MD5...", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (result == null) {
                    Text(
                        text = "Unable to read the downloaded file from device storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DangerRose
                    )
                } else {
                    Text(
                        text = String.format(Locale.US, "Verified size: %,d bytes", result.byteSize),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HashRow("SHA-256", result.sha256) { onCopyHash("SHA-256", result.sha256) }
                    HashRow("MD5", result.md5) { onCopyHash("MD5", result.md5) }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun HashRow(label: String, hash: String, onCopy: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = hash,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "Copy $label hash",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
