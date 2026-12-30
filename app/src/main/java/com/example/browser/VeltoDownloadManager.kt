package com.example.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.example.model.DownloadItem
import com.example.model.DownloadSettings
import com.example.model.DownloadStatus
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Process-wide singleton managing active and persisted downloads so file transfers continue
 * running seamlessly inside [VeltoDownloadService] even after the user closes the UI.
 */
object VeltoDownloadManager {

    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var engine: FastDownloadEngine? = null

    @Volatile
    private var activeUserId: String = "local_device"

    @Volatile
    private var initializedFromDisk: Boolean = false

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloadsFlow: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    private val _downloadSettings = MutableStateFlow(DownloadSettings())
    val downloadSettingsFlow: StateFlow<DownloadSettings> = _downloadSettings.asStateFlow()

    fun ensureInitialized(context: Context, userId: String? = null) {
        val ctx = context.applicationContext
        appContext = ctx
        ensureEngine(ctx)

        val resolvedUserId = userId?.takeIf { it.isNotBlank() } ?: resolveLastUserId(ctx)
        synchronized(lock) {
            if (!initializedFromDisk) {
                val loadedSettings = loadSettings(ctx)
                _downloadSettings.value = loadedSettings
                engine?.setGlobalSpeedLimit(loadedSettings.speedLimitKbps * 1024L)
            }
            if (!initializedFromDisk || resolvedUserId != activeUserId) {
                val diskItems = loadPersistedDownloads(ctx, resolvedUserId, markOrphanedAsPaused = !initializedFromDisk)
                val currentLive = _downloads.value
                val liveActiveMap = currentLive
                    .filter { it.status == DownloadStatus.DOWNLOADING }
                    .associateBy { it.id }

                val merged = buildList {
                    currentLive.filter { it.status == DownloadStatus.DOWNLOADING }.forEach { add(it) }
                    diskItems.forEach { diskItem ->
                        if (!liveActiveMap.containsKey(diskItem.id)) {
                            add(diskItem)
                        }
                    }
                    val seenIds = map { it.id }.toHashSet()
                    currentLive.forEach { live ->
                        if (seenIds.add(live.id)) add(live)
                    }
                }
                activeUserId = resolvedUserId
                initializedFromDisk = true
                _downloads.value = merged
                persistDownloads(ctx, resolvedUserId, merged)
            }
        }
    }

    fun updateSettings(context: Context, settings: DownloadSettings) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val normalized = settings.copy(
            maxConcurrentDownloads = settings.maxConcurrentDownloads.coerceIn(1, 6),
            defaultConnections = settings.defaultConnections.coerceIn(1, 12),
            speedLimitKbps = settings.speedLimitKbps.coerceIn(0, 100_000)
        )
        _downloadSettings.value = normalized
        saveSettings(ctx, normalized)
        ensureEngine(ctx).setGlobalSpeedLimit(normalized.speedLimitKbps * 1024L)
        processQueue(ctx)
    }

    fun enqueue(
        context: Context,
        userId: String,
        url: String,
        fileName: String,
        mimeType: String
    ): DownloadItem {
        val ctx = context.applicationContext
        ensureInitialized(ctx, userId)
        val settings = _downloadSettings.value
        val safeName = fileName.ifBlank { deriveFileNameFromUrl(url) }
        val resolvedMime = mimeType.ifBlank { mimeTypeForFileName(safeName) }
        val ext = safeName.substringAfterLast('.', "FILE").uppercase(Locale.US).take(4)
        val category = classifyDownloadCategory(safeName, resolvedMime)
        val id = "dl_${UUID.randomUUID().toString().take(8)}"

        val blockedReason = queueBlockReason(ctx, settings)
        val activeCount = _downloads.value.count { it.status == DownloadStatus.DOWNLOADING }
        val shouldStartNow = blockedReason == null && activeCount < settings.maxConcurrentDownloads

        val initialStatus = if (shouldStartNow) DownloadStatus.DOWNLOADING else DownloadStatus.QUEUED
        val initialLabel = when {
            shouldStartNow -> "Connecting..."
            blockedReason != null -> blockedReason
            else -> "Queued"
        }

        val newItem = DownloadItem(
            id = id,
            systemDownloadId = -1L,
            fileName = safeName,
            url = url,
            totalMb = 0f,
            downloadedMb = 0f,
            status = initialStatus,
            fileType = ext,
            speedLabel = initialLabel,
            addedAtMs = System.currentTimeMillis(),
            category = category
        )
        _downloads.update { current ->
            val updated = listOf(newItem) + current
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        VeltoDownloadNotifications.cancelItemNotification(ctx, id)
        if (shouldStartNow) {
            startItemEngine(ctx, newItem, resolvedMime)
        }
        return newItem
    }

    fun enqueueBatch(context: Context, userId: String, urls: List<String>): Int {
        val ctx = context.applicationContext
        ensureInitialized(ctx, userId)
        val cleaned = urls.map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
        if (cleaned.isEmpty()) return 0
        cleaned.forEach { url ->
            val name = deriveFileNameFromUrl(url)
            enqueue(ctx, userId, url, name, mimeTypeForFileName(name))
        }
        return cleaned.size
    }

    fun startAll(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val settings = _downloadSettings.value
        val blockedReason = queueBlockReason(ctx, settings)
        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.status == DownloadStatus.PAUSED || item.status == DownloadStatus.FAILED) {
                    item.copy(
                        status = DownloadStatus.QUEUED,
                        speedLabel = blockedReason ?: "Queued"
                    )
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        processQueue(ctx)
    }

    fun retryFailed(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val settings = _downloadSettings.value
        val blockedReason = queueBlockReason(ctx, settings)
        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.status == DownloadStatus.FAILED) {
                    item.copy(
                        status = DownloadStatus.QUEUED,
                        speedLabel = blockedReason ?: "Queued"
                    )
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        processQueue(ctx)
    }

    fun clearCompleted(context: Context): Int {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        var removedCount = 0
        val toCancel = mutableListOf<String>()
        _downloads.update { current ->
            val keep = current.filter { item ->
                if (item.status == DownloadStatus.COMPLETED) {
                    removedCount++
                    toCancel += item.id
                    false
                } else true
            }
            persistDownloads(ctx, activeUserId, keep)
            keep
        }
        toCancel.forEach { VeltoDownloadNotifications.cancelItemNotification(ctx, it) }
        return removedCount
    }

    fun exportLinksText(): String {
        return _downloads.value
            .map { it.url.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
    }

    fun pause(context: Context, id: String) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        ensureEngine(ctx).pause(id)
        var pausedItem: DownloadItem? = null
        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.id == id) {
                    val copy = item.copy(status = DownloadStatus.PAUSED, speedLabel = "Paused")
                    pausedItem = copy
                    copy
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        pausedItem?.let { VeltoDownloadNotifications.showPausedNotification(ctx, it) }
        processQueue(ctx)
        syncOrStopService(ctx)
    }

    fun pauseAll(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val activeIds = _downloads.value
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .map { it.id }
        activeIds.forEach { ensureEngine(ctx).pause(it) }
        val pausedItems = mutableListOf<DownloadItem>()
        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.id in activeIds) {
                    val copy = item.copy(status = DownloadStatus.PAUSED, speedLabel = "Paused")
                    if (item.status == DownloadStatus.DOWNLOADING) {
                        pausedItems += copy
                    }
                    copy
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        pausedItems.forEach { VeltoDownloadNotifications.showPausedNotification(ctx, it) }
        syncOrStopService(ctx)
    }

    fun resume(context: Context, id: String) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val target = _downloads.value.firstOrNull { it.id == id } ?: return
        val settings = _downloadSettings.value
        val activeCount = _downloads.value.count { it.status == DownloadStatus.DOWNLOADING && it.id != id }
        val blockedReason = queueBlockReason(ctx, settings)
        val canStart = blockedReason == null && activeCount < settings.maxConcurrentDownloads

        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.id == id) {
                    item.copy(
                        status = if (canStart) DownloadStatus.DOWNLOADING else DownloadStatus.QUEUED,
                        speedLabel = when {
                            canStart -> "Resuming..."
                            blockedReason != null -> blockedReason
                            else -> "Queued"
                        }
                    )
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        VeltoDownloadNotifications.cancelItemNotification(ctx, id)
        if (canStart) {
            startItemEngine(ctx, target, mimeTypeForFileName(target.fileName))
        }
    }

    fun deleteDownload(context: Context, id: String): DownloadItem? {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val target = _downloads.value.firstOrNull { it.id == id }
        _downloads.update { current ->
            val updated = current.filterNot { it.id == id }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        VeltoDownloadNotifications.cancelItemNotification(ctx, id)
        if (target != null) {
            ensureEngine(ctx).deleteFiles(target.id, target.fileName, target.localFilePath)
            if (target.systemDownloadId > 0L) {
                runCatching {
                    val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.remove(target.systemDownloadId)
                }
            }
        }
        processQueue(ctx)
        syncOrStopService(ctx)
        return target
    }

    fun clearInactiveDownloads(context: Context): List<DownloadItem> {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val toDelete = _downloads.value.filter { it.status != DownloadStatus.DOWNLOADING }
        _downloads.update { current ->
            val activeOnly = current.filter { it.status == DownloadStatus.DOWNLOADING }
            persistDownloads(ctx, activeUserId, activeOnly)
            activeOnly
        }
        toDelete.forEach {
            VeltoDownloadNotifications.cancelItemNotification(ctx, it.id)
        }
        return toDelete
    }

    fun updateLegacySystemDownloads(context: Context, updatedMap: Map<String, DownloadItem>) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val completedNow = mutableListOf<DownloadItem>()
        _downloads.update { current ->
            val updated = current.map { item ->
                val next = updatedMap[item.id] ?: return@map item
                if (item.status != DownloadStatus.COMPLETED && next.status == DownloadStatus.COMPLETED) {
                    completedNow += next
                }
                next
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        completedNow.forEach { VeltoDownloadNotifications.showCompletedNotification(ctx, it) }
    }

    fun installApk(context: Context, localFilePath: String?, fileName: String): ApkInstallResult =
        ensureEngine(context.applicationContext).installApk(localFilePath, fileName)

    fun shareOrOpenExternally(
        context: Context,
        localFilePath: String?,
        fileName: String,
        mimeType: String
    ): Boolean = ensureEngine(context.applicationContext).shareOrOpenExternally(localFilePath, fileName, mimeType)

    fun shareFile(
        context: Context,
        localFilePath: String?,
        fileName: String,
        mimeType: String
    ): Boolean = ensureEngine(context.applicationContext).shareFile(localFilePath, fileName, mimeType)

    fun openDownloadsFolder(context: Context): Boolean =
        ensureEngine(context.applicationContext).openDownloadsFolder()

    fun verifyChecksum(context: Context, id: String): FileChecksumResult? {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return null
        return ensureEngine(context.applicationContext).computeFileChecksums(item.localFilePath)
    }

    fun deleteFilesOnDisk(context: Context, item: DownloadItem) {
        ensureEngine(context.applicationContext).deleteFiles(item.id, item.fileName, item.localFilePath)
    }

    fun mimeTypeForFileName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext == "apk") return "application/vnd.android.package-archive"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun classifyDownloadCategory(fileName: String, mimeType: String = ""): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType.lowercase(Locale.US)
        return when {
            ext == "apk" || ext == "xapk" || mime.contains("android.package-archive") -> "APKs"
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "avi", "m3u8", "flv", "3gp") -> "Videos"
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus") -> "Audio"
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "bmp", "heic") -> "Images"
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> "Archives"
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "md", "json", "html") ||
                mime.startsWith("text/") || mime.contains("pdf") -> "Documents"
            else -> "Other"
        }
    }

    fun deriveFileNameFromUrl(url: String): String {
        return runCatching {
            val uri = Uri.parse(url)
            val seg = uri.lastPathSegment?.substringBefore('?')?.substringBefore('#')?.trim()
            if (!seg.isNullOrBlank() && seg.contains('.')) seg
            else "velto_download_${System.currentTimeMillis() % 10000}.bin"
        }.getOrDefault("velto_download.bin")
    }

    fun hasActiveDownloads(): Boolean =
        _downloads.value.any { it.status == DownloadStatus.DOWNLOADING }

    private fun startItemEngine(ctx: Context, item: DownloadItem, mimeType: String) {
        val settings = _downloadSettings.value
        val subfolder = if (settings.autoCategorize) item.category else null
        startForegroundDownloadService(ctx)
        ensureEngine(ctx).startOrResume(
            id = item.id,
            url = item.url,
            fileName = item.fileName,
            mimeType = mimeType,
            maxConnections = settings.defaultConnections,
            speedLimitBytesPerSec = settings.speedLimitKbps * 1024L,
            categorySubfolder = subfolder
        )
    }

    private fun processQueue(ctx: Context) {
        val settings = _downloadSettings.value
        val blockedReason = queueBlockReason(ctx, settings)
        if (blockedReason != null) {
            _downloads.update { current ->
                var changed = false
                val updated = current.map { item ->
                    if (item.status == DownloadStatus.QUEUED && item.speedLabel != blockedReason) {
                        changed = true
                        item.copy(speedLabel = blockedReason)
                    } else item
                }
                if (changed) persistDownloads(ctx, activeUserId, updated)
                updated
            }
            return
        }

        val toStart = mutableListOf<DownloadItem>()
        _downloads.update { current ->
            val activeCount = current.count { it.status == DownloadStatus.DOWNLOADING }
            val slots = (settings.maxConcurrentDownloads - activeCount).coerceAtLeast(0)
            if (slots == 0) return@update current

            val queuedIds = current
                .filter { it.status == DownloadStatus.QUEUED }
                .sortedBy { it.addedAtMs }
                .take(slots)
                .map { it.id }
                .toHashSet()
            if (queuedIds.isEmpty()) return@update current

            val updated = current.map { item ->
                if (item.id in queuedIds) {
                    val started = item.copy(status = DownloadStatus.DOWNLOADING, speedLabel = "Connecting...")
                    toStart += started
                    started
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        toStart.forEach { item ->
            VeltoDownloadNotifications.cancelItemNotification(ctx, item.id)
            startItemEngine(ctx, item, mimeTypeForFileName(item.fileName))
        }
    }

    private fun queueBlockReason(ctx: Context, settings: DownloadSettings): String? {
        if (settings.wifiOnly && !isOnUnmeteredOrWifi(ctx)) {
            return "Waiting for Wi-Fi"
        }
        if (settings.pauseOnLowBattery && isBatteryLowAndUnplugged(ctx)) {
            return "Waiting for battery"
        }
        return null
    }

    private fun isOnUnmeteredOrWifi(ctx: Context): Boolean {
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                !cm.isActiveNetworkMetered
        }.getOrDefault(true)
    }

    private fun isBatteryLowAndUnplugged(ctx: Context): Boolean {
        return runCatching {
            val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (isCharging || level < 0 || scale <= 0) return false
            val pct = (level * 100) / scale
            pct <= 15
        }.getOrDefault(false)
    }

    private fun ensureEngine(ctx: Context): FastDownloadEngine {
        return engine ?: synchronized(lock) {
            engine ?: FastDownloadEngine(ctx) { snapshot ->
                onEngineProgress(snapshot)
            }.also { created ->
                created.setGlobalSpeedLimit(_downloadSettings.value.speedLimitKbps * 1024L)
                engine = created
            }
        }
    }

    private fun onEngineProgress(snapshot: DownloadProgressSnapshot) {
        val ctx = appContext ?: return
        var completedItem: DownloadItem? = null
        var pausedOrFailedItem: DownloadItem? = null
        var previousStatus: DownloadStatus? = null

        _downloads.update { current ->
            var changed = false
            val updated = current.map { item ->
                if (item.id == snapshot.id) {
                    if (snapshot.status == DownloadStatus.DOWNLOADING &&
                        (item.status == DownloadStatus.PAUSED || item.status == DownloadStatus.QUEUED)
                    ) {
                        item
                    } else {
                        changed = true
                        previousStatus = item.status
                        val speedText = when (snapshot.status) {
                            DownloadStatus.QUEUED -> "Queued"
                            DownloadStatus.DOWNLOADING ->
                                FastDownloadEngine.formatSpeed(snapshot.speedBytesPerSec)
                                    .ifBlank { "Downloading..." }
                            DownloadStatus.PAUSED -> "Paused"
                            DownloadStatus.COMPLETED -> "Completed"
                            DownloadStatus.FAILED -> "Failed · Tap to retry"
                        }
                        val nextItem = item.copy(
                            downloadedMb = snapshot.downloadedBytes / (1024f * 1024f),
                            totalMb = if (snapshot.totalBytes > 0L) {
                                snapshot.totalBytes / (1024f * 1024f)
                            } else item.totalMb,
                            status = snapshot.status,
                            speedLabel = speedText,
                            speedBytesPerSec = if (snapshot.status == DownloadStatus.DOWNLOADING) {
                                snapshot.speedBytesPerSec.coerceAtLeast(0L)
                            } else 0L,
                            localFilePath = snapshot.localFilePath ?: item.localFilePath
                        )
                        if (snapshot.status == DownloadStatus.COMPLETED && previousStatus != DownloadStatus.COMPLETED) {
                            completedItem = nextItem
                        } else if ((snapshot.status == DownloadStatus.PAUSED || snapshot.status == DownloadStatus.FAILED) &&
                            previousStatus != snapshot.status
                        ) {
                            pausedOrFailedItem = nextItem
                        }
                        nextItem
                    }
                } else item
            }
            if (changed && snapshot.status != DownloadStatus.DOWNLOADING) {
                persistDownloads(ctx, activeUserId, updated)
            }
            updated
        }

        completedItem?.let {
            VeltoDownloadNotifications.showCompletedNotification(ctx, it)
        }
        pausedOrFailedItem?.let {
            VeltoDownloadNotifications.showPausedNotification(ctx, it)
        }
        if (snapshot.status != DownloadStatus.DOWNLOADING) {
            processQueue(ctx)
            syncOrStopService(ctx)
        }
    }

    private fun startForegroundDownloadService(ctx: Context) {
        runCatching {
            val intent = Intent(ctx, VeltoDownloadService::class.java).apply {
                action = VeltoDownloadService.ACTION_SYNC
            }
            ContextCompat.startForegroundService(ctx, intent)
        }
    }

    private fun syncOrStopService(ctx: Context) {
        if (!hasActiveDownloads()) {
            VeltoDownloadNotifications.cancelActiveSummary(ctx)
            runCatching {
                ctx.stopService(Intent(ctx, VeltoDownloadService::class.java))
            }
        }
    }

    private fun resolveLastUserId(ctx: Context): String {
        val uiPrefs = ctx.getSharedPreferences("velto_ui_cache", Context.MODE_PRIVATE)
        val signedIn = uiPrefs.getBoolean("cached_is_signed_in", false)
        val uid = if (signedIn) uiPrefs.getString("cached_user_id", null)?.takeIf { it.isNotBlank() } else null
        return uid ?: "local_device"
    }

    private fun loadSettings(ctx: Context): DownloadSettings {
        val prefs = ctx.getSharedPreferences("velto_download_settings", Context.MODE_PRIVATE)
        return DownloadSettings(
            maxConcurrentDownloads = prefs.getInt("max_concurrent", 3).coerceIn(1, 6),
            defaultConnections = prefs.getInt("default_connections", 8).coerceIn(1, 12),
            speedLimitKbps = prefs.getInt("speed_limit_kbps", 0).coerceAtLeast(0),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            pauseOnLowBattery = prefs.getBoolean("pause_low_battery", false),
            keepScreenAwake = prefs.getBoolean("keep_screen_awake", false),
            autoCategorize = prefs.getBoolean("auto_categorize", true)
        )
    }

    private fun saveSettings(ctx: Context, settings: DownloadSettings) {
        val prefs = ctx.getSharedPreferences("velto_download_settings", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("max_concurrent", settings.maxConcurrentDownloads)
            .putInt("default_connections", settings.defaultConnections)
            .putInt("speed_limit_kbps", settings.speedLimitKbps)
            .putBoolean("wifi_only", settings.wifiOnly)
            .putBoolean("pause_low_battery", settings.pauseOnLowBattery)
            .putBoolean("keep_screen_awake", settings.keepScreenAwake)
            .putBoolean("auto_categorize", settings.autoCategorize)
            .apply()
    }

    private fun loadPersistedDownloads(
        ctx: Context,
        userId: String,
        markOrphanedAsPaused: Boolean
    ): List<DownloadItem> {
        val prefs = ctx.getSharedPreferences("velto_local_downloads_$userId", Context.MODE_PRIVATE)
        val raw = prefs.getString("downloads_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                val sysId = o.optLong("systemDownloadId", -1L)
                val fileName = o.getString("fileName")
                val savedStatus = DownloadStatus.entries.firstOrNull {
                    it.name == o.optString("status", DownloadStatus.COMPLETED.name)
                } ?: DownloadStatus.COMPLETED
                val restoredStatus = if (markOrphanedAsPaused && savedStatus == DownloadStatus.DOWNLOADING && sysId <= 0L) {
                    DownloadStatus.PAUSED
                } else {
                    savedStatus
                }
                val savedPath = o.optString("localFilePath", "").takeIf { it.isNotBlank() }
                val category = o.optString("category", "").takeIf { it.isNotBlank() }
                    ?: classifyDownloadCategory(fileName, mimeTypeForFileName(fileName))
                DownloadItem(
                    id = o.getString("id"),
                    systemDownloadId = sysId,
                    fileName = fileName,
                    url = o.getString("url"),
                    totalMb = o.optDouble("totalMb", 0.0).toFloat(),
                    downloadedMb = o.optDouble("downloadedMb", 0.0).toFloat(),
                    status = restoredStatus,
                    fileType = o.optString("fileType", "FILE"),
                    speedLabel = when (restoredStatus) {
                        DownloadStatus.PAUSED -> "Paused"
                        DownloadStatus.QUEUED -> "Queued"
                        else -> ""
                    },
                    localFilePath = savedPath,
                    addedAtMs = o.optLong("addedAtMs", System.currentTimeMillis() - idx * 1000L),
                    category = category
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistDownloads(ctx: Context, userId: String, items: List<DownloadItem>) {
        val prefs = ctx.getSharedPreferences("velto_local_downloads_$userId", Context.MODE_PRIVATE)
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("systemDownloadId", item.systemDownloadId)
                put("fileName", item.fileName)
                put("url", item.url)
                put("totalMb", item.totalMb.toDouble())
                put("downloadedMb", item.downloadedMb.toDouble())
                put("status", item.status.name)
                put("fileType", item.fileType)
                put("addedAtMs", item.addedAtMs)
                put("category", item.category)
                if (!item.localFilePath.isNullOrBlank()) {
                    put("localFilePath", item.localFilePath)
                }
            })
        }
        prefs.edit().putString("downloads_json", arr.toString()).apply()
    }
}
