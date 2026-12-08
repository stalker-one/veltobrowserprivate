package com.example.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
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

    fun ensureInitialized(context: Context, userId: String? = null) {
        val ctx = context.applicationContext
        appContext = ctx
        ensureEngine(ctx)

        val resolvedUserId = userId?.takeIf { it.isNotBlank() } ?: resolveLastUserId(ctx)
        synchronized(lock) {
            if (!initializedFromDisk || resolvedUserId != activeUserId) {
                val diskItems = loadPersistedDownloads(ctx, resolvedUserId, markOrphanedAsPaused = !initializedFromDisk)
                val currentLive = _downloads.value
                val liveActiveMap = currentLive
                    .filter { it.status == DownloadStatus.DOWNLOADING }
                    .associateBy { it.id }

                val merged = buildList {
                    // Keep any live background downloads at the top even if user session finished attaching later
                    currentLive.filter { it.status == DownloadStatus.DOWNLOADING }.forEach { add(it) }
                    diskItems.forEach { diskItem ->
                        if (!liveActiveMap.containsKey(diskItem.id)) {
                            add(diskItem)
                        }
                    }
                    // Also keep non-active live items added before attach if not yet saved under resolvedUserId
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

    fun enqueue(
        context: Context,
        userId: String,
        url: String,
        fileName: String,
        mimeType: String
    ): DownloadItem {
        val ctx = context.applicationContext
        ensureInitialized(ctx, userId)
        val safeName = fileName.ifBlank { "velto_download.bin" }
        val ext = safeName.substringAfterLast('.', "FILE").uppercase().take(4)
        val id = "dl_${UUID.randomUUID().toString().take(8)}"
        val newItem = DownloadItem(
            id = id,
            systemDownloadId = -1L,
            fileName = safeName,
            url = url,
            totalMb = 0f,
            downloadedMb = 0f,
            status = DownloadStatus.DOWNLOADING,
            fileType = ext,
            speedLabel = "Connecting..."
        )
        _downloads.update { current ->
            val updated = listOf(newItem) + current
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        VeltoDownloadNotifications.cancelItemNotification(ctx, id)
        startForegroundDownloadService(ctx)
        ensureEngine(ctx).startOrResume(
            id = id,
            url = url,
            fileName = safeName,
            mimeType = mimeType.ifBlank { mimeTypeForFileName(safeName) }
        )
        return newItem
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
        syncOrStopService(ctx)
    }

    fun pauseAll(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val activeIds = _downloads.value.filter { it.status == DownloadStatus.DOWNLOADING }.map { it.id }
        activeIds.forEach { ensureEngine(ctx).pause(it) }
        val pausedItems = mutableListOf<DownloadItem>()
        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.id in activeIds) {
                    val copy = item.copy(status = DownloadStatus.PAUSED, speedLabel = "Paused")
                    pausedItems += copy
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
        _downloads.update { current ->
            val updated = current.map { item ->
                if (item.id == id) {
                    item.copy(status = DownloadStatus.DOWNLOADING, speedLabel = "Resuming...")
                } else item
            }
            persistDownloads(ctx, activeUserId, updated)
            updated
        }
        VeltoDownloadNotifications.cancelItemNotification(ctx, id)
        startForegroundDownloadService(ctx)
        ensureEngine(ctx).startOrResume(
            id = target.id,
            url = target.url,
            fileName = target.fileName,
            mimeType = mimeTypeForFileName(target.fileName)
        )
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

    fun deleteFilesOnDisk(context: Context, item: DownloadItem) {
        ensureEngine(context.applicationContext).deleteFiles(item.id, item.fileName, item.localFilePath)
    }

    fun mimeTypeForFileName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext == "apk") return "application/vnd.android.package-archive"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun hasActiveDownloads(): Boolean =
        _downloads.value.any { it.status == DownloadStatus.DOWNLOADING }

    private fun ensureEngine(ctx: Context): FastDownloadEngine {
        return engine ?: synchronized(lock) {
            engine ?: FastDownloadEngine(ctx) { snapshot ->
                onEngineProgress(snapshot)
            }.also { engine = it }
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
                    if (snapshot.status == DownloadStatus.DOWNLOADING && item.status == DownloadStatus.PAUSED) {
                        item
                    } else {
                        changed = true
                        previousStatus = item.status
                        val speedText = when (snapshot.status) {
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
                val savedStatus = DownloadStatus.entries.firstOrNull {
                    it.name == o.optString("status", DownloadStatus.COMPLETED.name)
                } ?: DownloadStatus.COMPLETED
                val restoredStatus = if (markOrphanedAsPaused && savedStatus == DownloadStatus.DOWNLOADING && sysId <= 0L) {
                    DownloadStatus.PAUSED
                } else {
                    savedStatus
                }
                val savedPath = o.optString("localFilePath", "").takeIf { it.isNotBlank() }
                DownloadItem(
                    id = o.getString("id"),
                    systemDownloadId = sysId,
                    fileName = o.getString("fileName"),
                    url = o.getString("url"),
                    totalMb = o.optDouble("totalMb", 0.0).toFloat(),
                    downloadedMb = o.optDouble("downloadedMb", 0.0).toFloat(),
                    status = restoredStatus,
                    fileType = o.optString("fileType", "FILE"),
                    speedLabel = if (restoredStatus == DownloadStatus.PAUSED) "Paused" else "",
                    localFilePath = savedPath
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
                if (!item.localFilePath.isNullOrBlank()) {
                    put("localFilePath", item.localFilePath)
                }
            })
        }
        prefs.edit().putString("downloads_json", arr.toString()).apply()
    }
}
