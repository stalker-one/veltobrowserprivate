package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.FileChecksumResult
import com.example.model.DownloadFilter
import com.example.model.DownloadItem
import com.example.model.DownloadSettings
import com.example.model.DownloadSortOrder
import com.example.model.DownloadStatus
import com.example.ui.components.BatchDownloadDialog
import com.example.ui.components.DownloadActionsSheet
import com.example.ui.components.DownloadChecksumDialog
import com.example.ui.components.DownloadSettingsDialog
import com.example.ui.components.DownloadSortDialog
import com.example.ui.components.DownloadTaskDetailsDialog
import com.example.ui.components.InAppDownloadViewerDialog
import com.example.ui.components.TurboSpeedThrottleCard
import com.example.ui.components.TurboThroughputHeroCard
import com.example.ui.components.formatDownloadEta
import com.example.ui.components.formatThrottleLimit
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SPEED_HISTORY_CAPACITY = 36

@Composable
fun DownloadsScreen(
    uiState: BrowserUiState,
    selectedFilter: DownloadFilter,
    onSelectFilter: (DownloadFilter) -> Unit,
    onTogglePauseResume: (String) -> Unit,
    onInstallApk: (DownloadItem) -> Unit,
    onShareExternally: (DownloadItem) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onStartUrlDownload: (String) -> Unit,
    onOpenHtmlInTab: (String, String) -> Unit,
    onShowToast: (String) -> Unit,
    mimeTypeForFileName: (String) -> String,
    onConsumePendingViewDownload: () -> Unit = {},
    downloadSettings: DownloadSettings = DownloadSettings(),
    onUpdateDownloadSettings: (DownloadSettings) -> Unit = {},
    onEnqueueBatchDownloads: (List<String>) -> Unit = { urls -> urls.forEach(onStartUrlDownload) },
    onStartAllDownloads: () -> Unit = {},
    onPauseAllDownloads: () -> Unit = {},
    onRetryFailedDownloads: () -> Unit = {},
    onClearCompletedDownloads: () -> Unit = {},
    onExportLinksText: () -> String = { uiState.downloads.joinToString("\n") { it.url } },
    onShareFile: (DownloadItem) -> Unit = onShareExternally,
    onOpenDownloadsFolder: () -> Unit = {},
    onVerifyChecksum: suspend (String) -> FileChecksumResult? = { null }
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortOrder by rememberSaveable { mutableStateOf(DownloadSortOrder.NEWEST) }
    var showUrlDialog by rememberSaveable { mutableStateOf(false) }
    var showSortDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchDialog by rememberSaveable { mutableStateOf(false) }
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var directUrl by rememberSaveable { mutableStateOf("") }
    var viewingItem by remember { mutableStateOf<DownloadItem?>(null) }
    var actionItem by remember { mutableStateOf<DownloadItem?>(null) }
    var detailsItem by remember { mutableStateOf<DownloadItem?>(null) }
    var checksumItem by remember { mutableStateOf<DownloadItem?>(null) }
    var checksumLoading by remember { mutableStateOf(false) }
    var checksumResult by remember { mutableStateOf<FileChecksumResult?>(null) }

    val activeCount = remember(uiState.downloads) {
        uiState.downloads.count { it.status == DownloadStatus.DOWNLOADING }
    }
    val queuedCount = remember(uiState.downloads) {
        uiState.downloads.count { it.status == DownloadStatus.QUEUED }
    }
    val pausedOnlyCount = remember(uiState.downloads) {
        uiState.downloads.count { it.status == DownloadStatus.PAUSED }
    }
    val failedCount = remember(uiState.downloads) {
        uiState.downloads.count { it.status == DownloadStatus.FAILED }
    }
    val pausedOrFailedCount = pausedOnlyCount + failedCount
    val completedCount = remember(uiState.downloads) {
        uiState.downloads.count { it.status == DownloadStatus.COMPLETED }
    }

    val aggregateSpeed = remember(uiState.downloads) {
        uiState.downloads
            .filter { it.status == DownloadStatus.DOWNLOADING }
            .sumOf { it.speedBytesPerSec.coerceAtLeast(0L) }
    }
    val pendingDownloads = remember(uiState.downloads) {
        uiState.downloads.filter {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.PAUSED ||
                it.status == DownloadStatus.QUEUED
        }
    }
    val overallDownloadedMb = remember(pendingDownloads) {
        pendingDownloads.sumOf { it.downloadedMb.toDouble() }.toFloat()
    }
    val overallTotalMb = remember(pendingDownloads) {
        pendingDownloads.filter { it.totalMb > 0f }.sumOf { it.totalMb.toDouble() }.toFloat()
    }

    // Real-time throughput sparkline history sampled strictly from live engine telemetry
    val speedHistory = remember { mutableStateListOf<Long>().apply { repeat(24) { add(0L) } } }
    var peakSpeed by remember { mutableLongStateOf(0L) }
    val latestAggregateSpeed by rememberUpdatedState(aggregateSpeed)

    LaunchedEffect(activeCount > 0) {
        if (activeCount > 0) {
            while (isActive) {
                val sample = latestAggregateSpeed
                if (sample > peakSpeed) peakSpeed = sample
                speedHistory.add(sample)
                while (speedHistory.size > SPEED_HISTORY_CAPACITY) {
                    speedHistory.removeAt(0)
                }
                delay(500L)
            }
        } else if (speedHistory.lastOrNull() != 0L) {
            speedHistory.add(0L)
            while (speedHistory.size > SPEED_HISTORY_CAPACITY) {
                speedHistory.removeAt(0)
            }
        }
    }

    val keepAwakeActive = downloadSettings.keepScreenAwake && activeCount > 0
    DisposableEffect(keepAwakeActive, context) {
        val window = (context as? Activity)?.window
        if (keepAwakeActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (keepAwakeActive) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    val pendingId = uiState.pendingViewDownloadId
    LaunchedEffect(pendingId, uiState.downloads) {
        if (!pendingId.isNullOrBlank()) {
            val match = uiState.downloads.firstOrNull { it.id == pendingId }
            if (match != null) {
                viewingItem = match
            }
            onConsumePendingViewDownload()
        }
    }

    val filtered = remember(uiState.downloads, selectedFilter, searchQuery, sortOrder) {
        val byFilter = when (selectedFilter) {
            DownloadFilter.ALL -> uiState.downloads
            DownloadFilter.ACTIVE -> uiState.downloads.filter {
                it.status == DownloadStatus.DOWNLOADING
            }
            DownloadFilter.COMPLETED -> uiState.downloads.filter {
                it.status == DownloadStatus.COMPLETED
            }
            DownloadFilter.QUEUED -> uiState.downloads.filter {
                it.status == DownloadStatus.QUEUED
            }
            DownloadFilter.PAUSED -> uiState.downloads.filter {
                it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED
            }
        }
        val bySearch = if (searchQuery.isBlank()) byFilter else {
            byFilter.filter {
                it.fileName.contains(searchQuery, ignoreCase = true) ||
                    it.url.contains(searchQuery, ignoreCase = true) ||
                    it.category.contains(searchQuery, ignoreCase = true)
            }
        }
        when (sortOrder) {
            DownloadSortOrder.NEWEST -> bySearch.sortedByDescending { it.addedAtMs }
            DownloadSortOrder.OLDEST -> bySearch.sortedBy { it.addedAtMs }
            DownloadSortOrder.NAME_ASC -> bySearch.sortedBy { it.fileName.lowercase(Locale.US) }
            DownloadSortOrder.NAME_DESC -> bySearch.sortedByDescending { it.fileName.lowercase(Locale.US) }
            DownloadSortOrder.SIZE_DESC -> bySearch.sortedByDescending { it.totalMb.coerceAtLeast(it.downloadedMb) }
            DownloadSortOrder.SIZE_ASC -> bySearch.sortedBy { it.totalMb.coerceAtLeast(it.downloadedMb) }
            DownloadSortOrder.PROGRESS_DESC -> bySearch.sortedByDescending { it.progress }
        }
    }

    fun launchChecksum(item: DownloadItem) {
        checksumItem = item
        checksumResult = null
        checksumLoading = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { onVerifyChecksum(item.id) }
            checksumResult = res
            checksumLoading = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxSize()
            ) {
                // Branded Turbo Downloads header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VeltoBlue.copy(alpha = 0.14f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = VeltoBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Turbo Downloads",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${downloadSettings.defaultConnections} streams · ${formatThrottleLimit(downloadSettings.speedLimitKbps)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { showSortDialog = true },
                        modifier = Modifier.testTag("downloads_sort_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort downloads")
                    }
                    IconButton(
                        onClick = { showBatchDialog = true },
                        modifier = Modifier.testTag("downloads_batch_button")
                    ) {
                        Icon(Icons.Filled.Layers, contentDescription = "Batch download")
                    }
                    Box {
                        IconButton(
                            onClick = { showTopMenu = true },
                            modifier = Modifier.testTag("downloads_overflow_button")
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More download options")
                        }
                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Start all") },
                                onClick = {
                                    showTopMenu = false
                                    onStartAllDownloads()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Pause all") },
                                onClick = {
                                    showTopMenu = false
                                    onPauseAllDownloads()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Retry failed ($failedCount)") },
                                enabled = failedCount > 0,
                                onClick = {
                                    showTopMenu = false
                                    onRetryFailedDownloads()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear completed") },
                                enabled = completedCount > 0,
                                onClick = {
                                    showTopMenu = false
                                    onClearCompletedDownloads()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export links") },
                                onClick = {
                                    showTopMenu = false
                                    val links = onExportLinksText()
                                    if (links.isBlank()) {
                                        onShowToast("No download links to export")
                                    } else {
                                        clipboard.setText(AnnotatedString(links))
                                        onShowToast("Copied ${links.lines().size} link(s) to clipboard")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Engine settings") },
                                onClick = {
                                    showTopMenu = false
                                    showSettingsDialog = true
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 104.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "turbo_hero", contentType = "hero") {
                        TurboThroughputHeroCard(
                            speedHistory = speedHistory.toList(),
                            aggregateSpeedBytesPerSec = aggregateSpeed,
                            peakSpeedBytesPerSec = peakSpeed,
                            activeCount = activeCount,
                            queuedCount = queuedCount,
                            pausedCount = pausedOrFailedCount,
                            failedCount = failedCount,
                            completedCount = completedCount,
                            overallDownloadedMb = overallDownloadedMb,
                            overallTotalMb = overallTotalMb,
                            speedLimitKbps = downloadSettings.speedLimitKbps,
                            onStartAll = onStartAllDownloads,
                            onPauseAll = onPauseAllDownloads,
                            onRetryFailed = onRetryFailedDownloads
                        )
                    }

                    item(key = "turbo_throttle", contentType = "throttle") {
                        TurboSpeedThrottleCard(
                            speedLimitKbps = downloadSettings.speedLimitKbps,
                            onSpeedLimitChanged = { newLimitKbps ->
                                onUpdateDownloadSettings(
                                    downloadSettings.copy(speedLimitKbps = newLimitKbps)
                                )
                            }
                        )
                    }

                    item(key = "turbo_search", contentType = "search") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search files, links, or categories...") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("downloads_search_input")
                        )
                    }

                    item(key = "turbo_filters", contentType = "filters") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            DownloadFilter.entries.forEach { filter ->
                                val selected = selectedFilter == filter
                                val count = when (filter) {
                                    DownloadFilter.ALL -> uiState.downloads.size
                                    DownloadFilter.ACTIVE -> activeCount
                                    DownloadFilter.QUEUED -> queuedCount
                                    DownloadFilter.PAUSED -> pausedOrFailedCount
                                    DownloadFilter.COMPLETED -> completedCount
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSelectFilter(filter) }
                                        .testTag("downloads_filter_${filter.name.lowercase()}")
                                ) {
                                    Text(
                                        text = "${filter.label} ($count)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "turbo_empty", contentType = "empty") {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = when {
                                            searchQuery.isNotBlank() ->
                                                "No downloads match \"$searchQuery\"."
                                            selectedFilter == DownloadFilter.ACTIVE ->
                                                "No active transfers right now."
                                            selectedFilter == DownloadFilter.PAUSED ->
                                                "No paused or failed downloads."
                                            selectedFilter == DownloadFilter.QUEUED ->
                                                "No queued downloads waiting."
                                            selectedFilter == DownloadFilter.COMPLETED ->
                                                "No completed downloads yet."
                                            else ->
                                                "Tap + New download to start a multi-stream resumable transfer."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }, contentType = { "download_card" }) { item ->
                            val isApk = item.fileName.endsWith(".apk", ignoreCase = true)
                            DownloadCard(
                                item = item,
                                isApk = isApk,
                                threadCount = downloadSettings.defaultConnections,
                                onCardClick = {
                                    if (item.status == DownloadStatus.COMPLETED) {
                                        if (isApk) onInstallApk(item) else viewingItem = item
                                    } else {
                                        onTogglePauseResume(item.id)
                                    }
                                },
                                onInspectInApp = { viewingItem = item },
                                onTogglePauseResume = { onTogglePauseResume(item.id) },
                                onOpenActions = { actionItem = item }
                            )
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showUrlDialog = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("New download") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp)
                .testTag("downloads_add_url_button")
        )
    }

    val activeViewerItem = viewingItem
    if (activeViewerItem != null) {
        InAppDownloadViewerDialog(
            item = activeViewerItem,
            mimeType = mimeTypeForFileName(activeViewerItem.fileName),
            onDismiss = { viewingItem = null },
            onInstallApk = onInstallApk,
            onOpenHtmlInTab = onOpenHtmlInTab,
            onShareExternally = onShareExternally,
            onShowToast = onShowToast
        )
    }

    val pendingActionItem = actionItem
    if (pendingActionItem != null) {
        val isApk = pendingActionItem.fileName.endsWith(".apk", ignoreCase = true)
        DownloadActionsSheet(
            item = pendingActionItem,
            isApk = isApk,
            onOpen = {
                if (isApk) onInstallApk(pendingActionItem) else viewingItem = pendingActionItem
            },
            onShare = { onShareFile(pendingActionItem) },
            onVerifyChecksum = { launchChecksum(pendingActionItem) },
            onShowInFolder = onOpenDownloadsFolder,
            onCopyUrl = {
                clipboard.setText(AnnotatedString(pendingActionItem.url))
                onShowToast("Download link copied")
            },
            onDetails = { detailsItem = pendingActionItem },
            onDelete = {
                if (viewingItem?.id == pendingActionItem.id) viewingItem = null
                onDeleteDownload(pendingActionItem.id)
            },
            onDismiss = { actionItem = null }
        )
    }

    val pendingDetails = detailsItem
    if (pendingDetails != null) {
        val isApk = pendingDetails.fileName.endsWith(".apk", ignoreCase = true)
        DownloadTaskDetailsDialog(
            item = pendingDetails,
            onOpen = { if (isApk) onInstallApk(pendingDetails) else viewingItem = pendingDetails },
            onVerifyChecksum = {
                detailsItem = null
                launchChecksum(pendingDetails)
            },
            onCopyUrl = {
                clipboard.setText(AnnotatedString(pendingDetails.url))
                onShowToast("Download link copied")
            },
            onDismiss = { detailsItem = null }
        )
    }

    val pendingChecksum = checksumItem
    if (pendingChecksum != null) {
        DownloadChecksumDialog(
            fileName = pendingChecksum.fileName,
            result = checksumResult,
            isLoading = checksumLoading,
            onCopyHash = { label, hash ->
                clipboard.setText(AnnotatedString(hash))
                onShowToast("$label copied")
            },
            onDismiss = { checksumItem = null }
        )
    }

    if (showSortDialog) {
        DownloadSortDialog(
            current = sortOrder,
            onSelect = { sortOrder = it },
            onDismiss = { showSortDialog = false }
        )
    }

    if (showBatchDialog) {
        BatchDownloadDialog(
            onEnqueueBatch = onEnqueueBatchDownloads,
            onDismiss = { showBatchDialog = false }
        )
    }

    if (showSettingsDialog) {
        DownloadSettingsDialog(
            settings = downloadSettings,
            onUpdate = onUpdateDownloadSettings,
            onOpenFolder = onOpenDownloadsFolder,
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("New Turbo download") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a direct link for multi-stream resumable download.",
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
                    TextButton(
                        onClick = {
                            showUrlDialog = false
                            showBatchDialog = true
                        }
                    ) {
                        Icon(Icons.Filled.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Need multiple links? Open Batch Download")
                    }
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
    isApk: Boolean,
    threadCount: Int,
    onCardClick: () -> Unit,
    onInspectInApp: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onOpenActions: () -> Unit
) {
    val badgeColor = when (item.status) {
        DownloadStatus.QUEUED -> MaterialTheme.colorScheme.secondary
        DownloadStatus.DOWNLOADING -> VeltoBlue
        DownloadStatus.PAUSED -> WarningAmber
        DownloadStatus.COMPLETED -> ShieldEmerald
        DownloadStatus.FAILED -> DangerRose
    }
    val animatedProgress by animateFloatAsState(
        targetValue = item.progress,
        animationSpec = tween(durationMillis = 280),
        label = "item_progress_${item.id}"
    )
    val remainingMb = (item.totalMb - item.downloadedMb).coerceAtLeast(0f)
    val etaLabel = if (item.status == DownloadStatus.DOWNLOADING && remainingMb > 0f && item.speedBytesPerSec > 0L) {
        formatDownloadEta(remainingMb, item.speedBytesPerSec)
    } else ""

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (item.status == DownloadStatus.DOWNLOADING) VeltoCyan.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onCardClick() }
            .testTag("download_card_${item.id}")
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.fileName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.status == DownloadStatus.DOWNLOADING && threadCount > 1) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = VeltoCyan.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "${threadCount}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VeltoCyan,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    val statusDetail = when {
                        item.status == DownloadStatus.COMPLETED && isApk -> "Tap to install APK"
                        item.status == DownloadStatus.COMPLETED -> "${item.category} · Completed"
                        item.speedLabel.isNotBlank() && etaLabel.isNotBlank() ->
                            "${item.speedLabel} · $etaLabel"
                        item.speedLabel.isNotBlank() -> item.speedLabel
                        else -> item.status.label
                    }
                    val sizeSummary = if (item.totalMb > 0f) {
                        String.format(
                            Locale.US,
                            "%.1f / %.1f MB · %s",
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
                        color = when (item.status) {
                            DownloadStatus.DOWNLOADING -> VeltoBlue
                            DownloadStatus.COMPLETED -> ShieldEmerald
                            DownloadStatus.FAILED -> DangerRose
                            DownloadStatus.PAUSED -> WarningAmber
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (item.status) {
                    DownloadStatus.QUEUED -> {
                        IconButton(
                            onClick = onTogglePauseResume,
                            modifier = Modifier.testTag("toggle_download_${item.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f))
                            ) {
                                Icon(
                                    Icons.Filled.Schedule,
                                    contentDescription = "Queued — tap to start",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    DownloadStatus.DOWNLOADING -> {
                        IconButton(
                            onClick = onTogglePauseResume,
                            modifier = Modifier.testTag("toggle_download_${item.id}")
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
                            modifier = Modifier.testTag("toggle_download_${item.id}")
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
                        IconButton(
                            onClick = if (isApk) onCardClick else onInspectInApp,
                            modifier = Modifier.testTag("open_in_app_${item.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(ShieldEmerald.copy(alpha = 0.16f))
                            ) {
                                Icon(
                                    imageVector = if (isApk) Icons.Filled.InstallMobile else Icons.Filled.Visibility,
                                    contentDescription = if (isApk) "Install APK" else "Open file",
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onOpenActions,
                    modifier = Modifier.testTag("download_more_${item.id}")
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "Download actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING ||
                item.status == DownloadStatus.PAUSED ||
                item.status == DownloadStatus.QUEUED
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, end = 8.dp)
                ) {
                    if (item.totalMb > 0f && item.status != DownloadStatus.QUEUED) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = badgeColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${(animatedProgress * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Bold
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
}
