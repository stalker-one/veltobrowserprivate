package com.example.browser

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import com.example.model.DownloadStatus
import com.example.vpn.VpnManager
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DownloadProgressSnapshot(
    val id: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val status: DownloadStatus,
    val localFilePath: String? = null
)

sealed interface ApkInstallResult {
    data object Launched : ApkInstallResult
    data object NeedsUnknownSourcesPermission : ApkInstallResult
    data object FileMissing : ApkInstallResult
    data class Error(val message: String) : ApkInstallResult
}

data class FileChecksumResult(
    val sha256: String,
    val md5: String,
    val byteSize: Long
)

data class ChunkRange(
    val index: Int,
    val start: Long,
    val end: Long
) {
    val expectedSize: Long get() = (end - start + 1L).coerceAtLeast(0L)
}

class FastDownloadEngine(
    private val context: Context,
    private val onProgress: (DownloadProgressSnapshot) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseRequestedIds = ConcurrentHashMap.newKeySet<String>()
    private val deleteRequestedIds = ConcurrentHashMap.newKeySet<String>()

    // -1L means unset (fall back to per-call parameter); >= 0L overrides all active transfers live (0L = unlimited).
    @Volatile
    private var globalSpeedLimitBytesPerSec: Long = -1L

    fun setGlobalSpeedLimit(bytesPerSec: Long) {
        globalSpeedLimitBytesPerSec = bytesPerSec.coerceAtLeast(0L)
    }

    private fun resolveLiveSpeedLimit(fallbackBytesPerSec: Long): Long {
        val global = globalSpeedLimitBytesPerSec
        return if (global >= 0L) global else fallbackBytesPerSec.coerceAtLeast(0L)
    }

    private val stagingDir: File by lazy {
        File(context.filesDir, "velto_downloads").apply { mkdirs() }
    }

    private val apkCacheDir: File by lazy {
        File(context.cacheDir, "apk_install").apply { mkdirs() }
    }

    fun startOrResume(
        id: String,
        url: String,
        fileName: String,
        mimeType: String,
        maxConnections: Int = DEFAULT_CHUNK_COUNT,
        speedLimitBytesPerSec: Long = 0L,
        categorySubfolder: String? = null
    ) {
        pauseRequestedIds.remove(id)
        deleteRequestedIds.remove(id)
        activeJobs.remove(id)?.cancel()

        val safeName = sanitizeFileName(fileName)
        val partFile = File(stagingDir, "${id}_$safeName.part")
        val metaFile = File(stagingDir, "${id}.meta")

        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            val initialMeta = readParallelMeta(metaFile)
            var totalBytes = initialMeta?.totalBytes ?: -1L
            val downloadedCounter = AtomicLong(currentDownloadedBytes(id, safeName))
            var lastTickBytes = downloadedCounter.get()
            var lastTickTime = System.currentTimeMillis()
            var smoothedSpeed = 0L

            val ticker = launch {
                while (isActive) {
                    delay(240L)
                    if (!isActive || pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id)) {
                        break
                    }
                    val now = System.currentTimeMillis()
                    val currentBytes = downloadedCounter.get()
                    val deltaMs = (now - lastTickTime).coerceAtLeast(1L)
                    val instantSpeed = (((currentBytes - lastTickBytes) * 1000L) / deltaMs).coerceAtLeast(0L)
                    smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else (smoothedSpeed * 35L + instantSpeed * 65L) / 100L
                    lastTickBytes = currentBytes
                    lastTickTime = now
                    onProgress(
                        DownloadProgressSnapshot(
                            id = id,
                            downloadedBytes = currentBytes,
                            totalBytes = totalBytes,
                            speedBytesPerSec = smoothedSpeed,
                            status = DownloadStatus.DOWNLOADING
                        )
                    )
                }
            }

            try {
                val probe = probeRemoteFile(url, VpnManager.activeHttpProxy(), withCookies = true)
                if (probe.contentLength > 0L) {
                    totalBytes = probe.contentLength
                }

                val existingMeta = readParallelMeta(metaFile)
                val hasValidParallelState = existingMeta != null &&
                    totalBytes > 0L &&
                    existingMeta.totalBytes == totalBytes &&
                    partFile.exists() &&
                    partFile.length() == totalBytes

                val lowerUrl = url.lowercase()
                val isSignedOrAdaptiveMedia = lowerUrl.contains("googlevideo.com/videoplayback") ||
                    lowerUrl.contains(".m3u8") ||
                    lowerUrl.contains(".mpd") ||
                    lowerUrl.contains("signature=") ||
                    lowerUrl.contains("expire=") ||
                    lowerUrl.contains("policy=")

                val canUseParallel = !isSignedOrAdaptiveMedia &&
                    ((probe.acceptRanges && totalBytes >= PARALLEL_THRESHOLD_BYTES) || hasValidParallelState)

                if (canUseParallel) {
                    val chunkCount = existingMeta?.takeIf { hasValidParallelState }?.chunkCount
                        ?: adaptiveChunkCount(totalBytes, maxConnections)
                    val chunkProgress = AtomicLongArray(chunkCount)
                    if (hasValidParallelState && existingMeta != null) {
                        for (i in 0 until chunkCount) {
                            chunkProgress.set(i, existingMeta.chunkDone.getOrElse(i) { 0L })
                        }
                    } else {
                        clearLegacyChunkFiles(id)
                        RandomAccessFile(partFile, "rw").use { raf ->
                            raf.setLength(totalBytes)
                        }
                        writeParallelMeta(metaFile, totalBytes, chunkCount, chunkProgress)
                    }

                    downloadedCounter.set(sumProgress(chunkProgress))
                    val liveLimitProvider: () -> Long = {
                        val totalLimit = resolveLiveSpeedLimit(speedLimitBytesPerSec)
                        if (totalLimit > 0L && chunkCount > 0) {
                            (totalLimit / chunkCount).coerceAtLeast(1024L)
                        } else 0L
                    }
                    try {
                        downloadParallelToRandomAccessFile(
                            url = probe.resolvedUrl.ifBlank { url },
                            partFile = partFile,
                            totalBytes = totalBytes,
                            chunkCount = chunkCount,
                            chunkProgress = chunkProgress,
                            downloadedCounter = downloadedCounter,
                            proxy = VpnManager.activeHttpProxy(),
                            withCookies = true,
                            isStopped = { pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id) },
                            perStreamSpeedLimitProvider = liveLimitProvider,
                            onCheckpoint = {
                                writeParallelMeta(metaFile, totalBytes, chunkCount, chunkProgress)
                            }
                        )
                    } finally {
                        if (pauseRequestedIds.contains(id) || !isActive) {
                            writeParallelMeta(metaFile, totalBytes, chunkCount, chunkProgress)
                        }
                    }

                    if (pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id) || !isActive) {
                        throw CancellationException("Download paused")
                    }
                    metaFile.delete()
                } else {
                    clearLegacyChunkFiles(id)
                    metaFile.delete()
                    val existingBytes = partFile.length()
                    downloadedCounter.set(existingBytes)
                    if (!(totalBytes > 0L && existingBytes >= totalBytes)) {
                        downloadSequentialResumable(
                            id = id,
                            url = probe.resolvedUrl.ifBlank { url },
                            targetFile = partFile,
                            resumeFromByte = existingBytes,
                            expectedTotalBytes = totalBytes,
                            acceptRanges = probe.acceptRanges,
                            downloadedCounter = downloadedCounter,
                            speedLimitProvider = { resolveLiveSpeedLimit(speedLimitBytesPerSec) }
                        )
                    }
                }

                if (pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id) || !isActive) {
                    throw CancellationException("Download paused")
                }

                ticker.cancel()
                val publishedPath = publishCompletedFile(partFile, safeName, mimeType, categorySubfolder)
                val finalSize = totalBytes.takeIf { it > 0L } ?: downloadedCounter.get()
                onProgress(
                    DownloadProgressSnapshot(
                        id = id,
                        downloadedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.COMPLETED,
                        localFilePath = publishedPath
                    )
                )
            } catch (e: CancellationException) {
                ticker.cancel()
                if (!deleteRequestedIds.contains(id)) {
                    onProgress(
                        DownloadProgressSnapshot(
                            id = id,
                            downloadedBytes = currentDownloadedBytes(id, safeName),
                            totalBytes = totalBytes,
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.PAUSED
                        )
                    )
                }
                throw e
            } catch (_: Exception) {
                ticker.cancel()
                if (!deleteRequestedIds.contains(id)) {
                    if (pauseRequestedIds.contains(id)) {
                        onProgress(
                            DownloadProgressSnapshot(
                                id = id,
                                downloadedBytes = currentDownloadedBytes(id, safeName),
                                totalBytes = totalBytes,
                                speedBytesPerSec = 0L,
                                status = DownloadStatus.PAUSED
                            )
                        )
                    } else {
                        onProgress(
                            DownloadProgressSnapshot(
                                id = id,
                                downloadedBytes = currentDownloadedBytes(id, safeName),
                                totalBytes = totalBytes,
                                speedBytesPerSec = 0L,
                                status = DownloadStatus.FAILED
                            )
                        )
                    }
                }
            } finally {
                activeJobs.remove(id, job)
            }
        }
        activeJobs[id] = job
        job.start()
    }

    fun pause(id: String) {
        pauseRequestedIds.add(id)
        activeJobs.remove(id)?.cancel()
    }

    fun deleteFiles(id: String, fileName: String, localFilePath: String?): Boolean {
        deleteRequestedIds.add(id)
        pauseRequestedIds.remove(id)
        activeJobs.remove(id)?.cancel()

        val safeName = sanitizeFileName(fileName)
        var deletedAnything = false

        val partFile = File(stagingDir, "${id}_$safeName.part")
        if (partFile.exists() && partFile.delete()) deletedAnything = true
        val metaFile = File(stagingDir, "${id}.meta")
        if (metaFile.exists() && metaFile.delete()) deletedAnything = true
        if (clearLegacyChunkFiles(id)) deletedAnything = true

        val cachedApk = File(apkCacheDir, safeName)
        if (cachedApk.exists() && cachedApk.delete()) deletedAnything = true

        if (!localFilePath.isNullOrBlank()) {
            when {
                localFilePath.startsWith("content://") -> {
                    val uri = runCatching { Uri.parse(localFilePath) }.getOrNull()
                    if (uri != null) {
                        val rows = runCatching {
                            context.contentResolver.delete(uri, null, null)
                        }.getOrDefault(0)
                        if (rows > 0) deletedAnything = true
                    }
                }
                localFilePath.startsWith("file://") -> {
                    val path = runCatching { Uri.parse(localFilePath).path }.getOrNull()
                    if (!path.isNullOrBlank()) {
                        val f = File(path)
                        if (f.exists() && f.delete()) deletedAnything = true
                    }
                }
                localFilePath.startsWith("/") -> {
                    val f = File(localFilePath)
                    if (f.exists() && f.delete()) deletedAnything = true
                }
            }
        }

        val appDownloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (appDownloadsDir != null) {
            val fallbackLocal = File(appDownloadsDir, safeName)
            if (fallbackLocal.exists() && fallbackLocal.delete()) deletedAnything = true
            val rawLocal = File(appDownloadsDir, fileName)
            if (rawLocal.exists() && rawLocal.delete()) deletedAnything = true
        }

        if (!deletedAnything && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            deletedAnything = deleteMediaStoreFallbackByName(safeName) ||
                (safeName != fileName && deleteMediaStoreFallbackByName(fileName))
        }

        return deletedAnything
    }

    fun installApk(localFilePath: String?, fileName: String): ApkInstallResult {
        if (localFilePath.isNullOrBlank()) return ApkInstallResult.FileMissing

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return runCatching {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(settingsIntent)
                ApkInstallResult.NeedsUnknownSourcesPermission
            }.getOrElse { err ->
                ApkInstallResult.Error(err.localizedMessage ?: "Cannot open app install permission settings.")
            }
        }

        val safeName = sanitizeFileName(fileName).let {
            if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk"
        }
        val installCopy = File(apkCacheDir, safeName)
        val prepared = prepareApkCacheFile(localFilePath, installCopy)
        if (!prepared || !installCopy.exists() || installCopy.length() <= 0L) {
            return ApkInstallResult.FileMissing
        }

        return try {
            val providerUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                installCopy
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(providerUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (viewIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(viewIntent)
                ApkInstallResult.Launched
            } else {
                @Suppress("DEPRECATION")
                val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = providerUri
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                }
                context.startActivity(installIntent)
                ApkInstallResult.Launched
            }
        } catch (e: Exception) {
            ApkInstallResult.Error(e.localizedMessage ?: "Unable to launch package installer.")
        }
    }

    fun shareOrOpenExternally(localFilePath: String?, fileName: String, mimeType: String): Boolean {
        if (localFilePath.isNullOrBlank()) return false
        return try {
            val uri = when {
                localFilePath.startsWith("content://") -> Uri.parse(localFilePath)
                else -> {
                    val file = File(localFilePath)
                    if (!file.exists()) return false
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
            }
            val resolvedMime = mimeType.ifBlank { "*/*" }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, resolvedMime)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(viewIntent, "Open $fileName with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFile(localFilePath: String?, fileName: String, mimeType: String): Boolean {
        if (localFilePath.isNullOrBlank()) return false
        return try {
            val uri = when {
                localFilePath.startsWith("content://") -> Uri.parse(localFilePath)
                else -> {
                    val file = File(localFilePath)
                    if (!file.exists()) return false
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
            }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, fileName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share $fileName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openDownloadsFolder(): Boolean {
        val candidates = listOf(
            Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"),
                    "vnd.android.document/directory"
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun computeFileChecksums(localFilePath: String?): FileChecksumResult? {
        if (localFilePath.isNullOrBlank()) return null
        return runCatching {
            val inputStream = if (localFilePath.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(localFilePath))
            } else {
                val path = if (localFilePath.startsWith("file://")) {
                    Uri.parse(localFilePath).path ?: ""
                } else {
                    localFilePath
                }
                val file = File(path)
                if (file.exists()) file.inputStream() else null
            } ?: return@runCatching null

            val sha256 = MessageDigest.getInstance("SHA-256")
            val md5 = MessageDigest.getInstance("MD5")
            val buf = ByteArray(64 * 1024)
            var total = 0L
            inputStream.use { stream ->
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    sha256.update(buf, 0, read)
                    md5.update(buf, 0, read)
                    total += read
                }
            }
            fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
            FileChecksumResult(
                sha256 = sha256.digest().toHex(),
                md5 = md5.digest().toHex(),
                byteSize = total
            )
        }.getOrNull()
    }

    fun existsOnDevice(localFilePath: String?): Boolean {
        if (localFilePath.isNullOrBlank()) return false
        return try {
            if (localFilePath.startsWith("content://")) {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(localFilePath), "r")?.use {
                    true
                } ?: false
            } else {
                val path = if (localFilePath.startsWith("file://")) {
                    Uri.parse(localFilePath).path ?: ""
                } else {
                    localFilePath
                }
                path.isNotBlank() && File(path).exists()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun prepareApkCacheFile(localFilePath: String, destFile: File): Boolean {
        return try {
            destFile.parentFile?.mkdirs()
            if (localFilePath.startsWith("content://")) {
                val uri = Uri.parse(localFilePath)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, IO_BUFFER_SIZE)
                    }
                } ?: return false
                true
            } else {
                val sourcePath = if (localFilePath.startsWith("file://")) {
                    Uri.parse(localFilePath).path ?: return false
                } else {
                    localFilePath
                }
                val source = File(sourcePath)
                if (!source.exists()) return false
                if (source.canonicalPath == destFile.canonicalPath) return true
                source.inputStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, IO_BUFFER_SIZE)
                    }
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun deleteMediaStoreFallbackByName(displayName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val resolver = context.contentResolver
            val projection = arrayOf(MediaStore.Downloads._ID)
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ?"
            val args = arrayOf(displayName)
            var deleted = false
            resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                while (cursor.moveToNext()) {
                    val itemUri = ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        cursor.getLong(idCol)
                    )
                    if (runCatching { resolver.delete(itemUri, null, null) }.getOrDefault(0) > 0) {
                        deleted = true
                    }
                }
            }
            deleted
        }.getOrDefault(false)
    }

    private fun currentDownloadedBytes(id: String, safeName: String): Long {
        val metaFile = File(stagingDir, "${id}.meta")
        val meta = readParallelMeta(metaFile)
        if (meta != null) {
            return meta.chunkDone.sum().coerceAtLeast(0L)
        }
        return File(stagingDir, "${id}_$safeName.part").length()
    }

    private fun clearLegacyChunkFiles(id: String): Boolean {
        var removed = false
        stagingDir.listFiles { file ->
            file.name.startsWith("${id}_chunk_") && file.name.endsWith(".part")
        }?.forEach { file ->
            if (file.delete()) removed = true
        }
        return removed
    }

    private data class ParallelMeta(
        val totalBytes: Long,
        val chunkCount: Int,
        val chunkDone: List<Long>
    )

    private fun readParallelMeta(metaFile: File): ParallelMeta? {
        if (!metaFile.exists()) return null
        return runCatching {
            val props = Properties()
            metaFile.inputStream().use { props.load(it) }
            val total = props.getProperty("totalBytes")?.toLongOrNull() ?: return null
            val chunks = props.getProperty("chunkCount")?.toIntOrNull() ?: DEFAULT_CHUNK_COUNT
            if (total <= 0L || chunks <= 0) return null
            val doneList = (0 until chunks).map { idx ->
                props.getProperty("chunkDone_$idx")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            }
            ParallelMeta(total, chunks, doneList)
        }.getOrNull()
    }

    private fun writeParallelMeta(
        metaFile: File,
        totalBytes: Long,
        chunkCount: Int,
        chunkProgress: AtomicLongArray
    ) {
        synchronized(metaFile.name.intern()) {
            runCatching {
                val props = Properties().apply {
                    setProperty("totalBytes", totalBytes.toString())
                    setProperty("chunkCount", chunkCount.toString())
                    for (i in 0 until chunkCount) {
                        setProperty("chunkDone_$i", chunkProgress.get(i).toString())
                    }
                }
                metaFile.outputStream().use { props.store(it, null) }
            }
        }
    }

    private suspend fun downloadSequentialResumable(
        id: String,
        url: String,
        targetFile: File,
        resumeFromByte: Long,
        expectedTotalBytes: Long,
        acceptRanges: Boolean,
        downloadedCounter: AtomicLong,
        speedLimitProvider: () -> Long = { 0L }
    ) = coroutineScope {
        val canAttemptResume = resumeFromByte > 0L && acceptRanges
        val conn = openHttpConnection(url, method = "GET", proxy = VpnManager.activeHttpProxy(), withCookies = true).apply {
            if (canAttemptResume) {
                setRequestProperty("Range", "bytes=$resumeFromByte-")
            }
        }
        try {
            val responseCode = conn.responseCode
            if (responseCode == 416 && expectedTotalBytes > 0L && resumeFromByte >= expectedTotalBytes) {
                return@coroutineScope
            }
            if (responseCode !in 200..299) {
                throw IOException("Server returned HTTP $responseCode")
            }
            val appendMode = canAttemptResume && responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!appendMode) {
                downloadedCounter.set(0L)
            }
            val buffer = ByteArray(IO_BUFFER_SIZE)
            var throttleWindowStartNs = System.nanoTime()
            var throttleWindowBytes = 0L
            var lastAppliedLimit = speedLimitProvider()
            conn.inputStream.use { input ->
                FileOutputStream(targetFile, appendMode).use { output ->
                    while (isActive && !pauseRequestedIds.contains(id) && !deleteRequestedIds.contains(id)) {
                        val liveLimit = speedLimitProvider()
                        if (liveLimit != lastAppliedLimit) {
                            lastAppliedLimit = liveLimit
                            throttleWindowStartNs = System.nanoTime()
                            throttleWindowBytes = 0L
                        }
                        val maxChunk = if (liveLimit in 1L..256_000L) 16 * 1024 else buffer.size
                        val read = input.read(buffer, 0, maxChunk)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedCounter.addAndGet(read.toLong())
                        if (liveLimit > 0L) {
                            throttleWindowBytes += read
                            val expectedMs = (throttleWindowBytes * 1000L) / liveLimit
                            val elapsedMs = (System.nanoTime() - throttleWindowStartNs) / 1_000_000L
                            if (expectedMs > elapsedMs) {
                                delay((expectedMs - elapsedMs).coerceAtMost(500L))
                            }
                            if (elapsedMs > 1500L) {
                                throttleWindowStartNs = System.nanoTime()
                                throttleWindowBytes = 0L
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (!isActive || pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id)) {
                throw CancellationException("Download paused")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun publishCompletedFile(
        partFile: File,
        fileName: String,
        mimeType: String,
        categorySubfolder: String? = null
    ): String {
        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        val safeSub = categorySubfolder?.trim()?.replace(Regex("[^a-zA-Z0-9_-]"), "")?.takeIf { it.isNotBlank() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = if (safeSub != null) {
                "${Environment.DIRECTORY_DOWNLOADS}/Velto/$safeSub"
            } else {
                Environment.DIRECTORY_DOWNLOADS
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (itemUri != null) {
                resolver.openOutputStream(itemUri)?.use { out ->
                    partFile.inputStream().use { input -> input.copyTo(out, IO_BUFFER_SIZE) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                partFile.delete()
                return itemUri.toString()
            }
        }

        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val appDownloadsDir = if (safeSub != null) File(baseDir, safeSub) else baseDir
        appDownloadsDir.mkdirs()
        val destFile = File(appDownloadsDir, fileName)
        partFile.inputStream().use { input ->
            FileOutputStream(destFile).use { out -> input.copyTo(out, IO_BUFFER_SIZE) }
        }
        partFile.delete()
        return destFile.absolutePath
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "download.bin" }

    companion object {
        private const val DEFAULT_CHUNK_COUNT = 8
        private const val IO_BUFFER_SIZE = 256 * 1024
        private const val PARALLEL_THRESHOLD_BYTES = 512L * 1024L

        fun adaptiveChunkCount(totalBytes: Long, maxConnections: Int = 12): Int {
            val cap = maxConnections.coerceIn(1, 12)
            val suggested = when {
                totalBytes >= 16L * 1024L * 1024L -> 12
                totalBytes >= 2L * 1024L * 1024L -> 8
                totalBytes >= PARALLEL_THRESHOLD_BYTES -> 6
                else -> 1
            }
            return suggested.coerceAtMost(cap)
        }

        private fun sumProgress(arr: AtomicLongArray): Long {
            var total = 0L
            for (i in 0 until arr.length()) {
                total += arr.get(i)
            }
            return total
        }

        private data class RemoteProbe(
            val resolvedUrl: String,
            val contentLength: Long,
            val acceptRanges: Boolean
        )

        private fun resolveRedirects(url: String, proxy: Proxy?, withCookies: Boolean): String {
            var current = url
            for (step in 0 until 6) {
                val conn = openRawConnection(current, "HEAD", proxy, withCookies, followRedirects = false)
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")
                        if (loc.isNullOrBlank()) break
                        current = URL(URL(current), loc).toString()
                    } else {
                        break
                    }
                } catch (_: Exception) {
                    break
                } finally {
                    conn.disconnect()
                }
            }
            return current
        }

        private fun probeRemoteFile(url: String, proxy: Proxy?, withCookies: Boolean): RemoteProbe {
            val resolvedUrl = resolveRedirects(url, proxy, withCookies)
            var headLength = -1L
            var headRanges = false
            try {
                val headConn = openHttpConnection(resolvedUrl, method = "HEAD", proxy = proxy, withCookies = withCookies)
                try {
                    if (headConn.responseCode in 200..299) {
                        headLength = headConn.contentLengthLong
                        headRanges = headConn.getHeaderField("Accept-Ranges")
                            ?.contains("bytes", ignoreCase = true) == true
                        if (headLength > 0L && headRanges) {
                            return RemoteProbe(resolvedUrl, headLength, true)
                        }
                    }
                } finally {
                    headConn.disconnect()
                }
            } catch (_: Exception) {
            }

            return try {
                val rangeConn = openHttpConnection(resolvedUrl, method = "GET", proxy = proxy, withCookies = withCookies).apply {
                    setRequestProperty("Range", "bytes=0-0")
                }
                try {
                    val code = rangeConn.responseCode
                    if (code == HttpURLConnection.HTTP_PARTIAL) {
                        val contentRange = rangeConn.getHeaderField("Content-Range")
                        val parsedTotal = parseContentRangeTotal(contentRange) ?: headLength
                        RemoteProbe(resolvedUrl, parsedTotal, acceptRanges = true)
                    } else if (code in 200..299) {
                        val len = rangeConn.contentLengthLong.takeIf { it > 0L } ?: headLength
                        val ranges = headRanges ||
                            rangeConn.getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                        RemoteProbe(resolvedUrl, len, ranges)
                    } else {
                        RemoteProbe(resolvedUrl, headLength, headRanges)
                    }
                } finally {
                    rangeConn.disconnect()
                }
            } catch (_: Exception) {
                RemoteProbe(resolvedUrl, headLength, headRanges)
            }
        }

        private suspend fun downloadParallelToRandomAccessFile(
            url: String,
            partFile: File,
            totalBytes: Long,
            chunkCount: Int,
            chunkProgress: AtomicLongArray,
            downloadedCounter: AtomicLong,
            proxy: Proxy?,
            withCookies: Boolean,
            isStopped: () -> Boolean,
            perStreamSpeedLimitProvider: () -> Long = { 0L },
            onCheckpoint: () -> Unit = {}
        ) = coroutineScope {
            val ranges = computeChunkRanges(totalBytes, chunkCount)
            val checkpointCounter = AtomicLong(0L)

            val jobs = ranges.map { range ->
                async(Dispatchers.IO) {
                    var attempt = 0
                    var lastError: Exception? = null
                    while (attempt < 3 && isActive && !isStopped()) {
                        val alreadyDone = chunkProgress.get(range.index)
                        if (alreadyDone >= range.expectedSize) return@async

                        val requestStart = range.start + alreadyDone
                        val conn = openHttpConnection(url, method = "GET", proxy = proxy, withCookies = withCookies).apply {
                            setRequestProperty("Range", "bytes=$requestStart-${range.end}")
                        }
                        try {
                            val code = conn.responseCode
                            if (code != HttpURLConnection.HTTP_PARTIAL &&
                                !(code == HttpURLConnection.HTTP_OK && alreadyDone == 0L && chunkCount == 1)
                            ) {
                                throw IOException("Server returned HTTP $code for stream ${range.index}")
                            }

                            val buffer = ByteArray(IO_BUFFER_SIZE)
                            var remaining = range.expectedSize - alreadyDone
                            var throttleStartNs = System.nanoTime()
                            var throttleBytes = 0L
                            var lastAppliedLimit = perStreamSpeedLimitProvider()
                            RandomAccessFile(partFile, "rw").use { raf ->
                                raf.seek(requestStart)
                                conn.inputStream.use { input ->
                                    while (isActive && !isStopped() && remaining > 0L) {
                                        val livePerStreamLimit = perStreamSpeedLimitProvider()
                                        if (livePerStreamLimit != lastAppliedLimit) {
                                            lastAppliedLimit = livePerStreamLimit
                                            throttleStartNs = System.nanoTime()
                                            throttleBytes = 0L
                                        }
                                        val maxChunk = if (livePerStreamLimit in 1L..256_000L) 16 * 1024 else buffer.size
                                        val toRead = minOf(maxChunk.toLong(), remaining).toInt()
                                        val read = input.read(buffer, 0, toRead)
                                        if (read <= 0) break
                                        raf.write(buffer, 0, read)
                                        remaining -= read
                                        chunkProgress.addAndGet(range.index, read.toLong())
                                        downloadedCounter.addAndGet(read.toLong())
                                        val totalStep = checkpointCounter.addAndGet(read.toLong())
                                        if (totalStep % (512L * 1024L) < IO_BUFFER_SIZE) {
                                            onCheckpoint()
                                        }
                                        if (livePerStreamLimit > 0L) {
                                            throttleBytes += read
                                            val expectedMs = (throttleBytes * 1000L) / livePerStreamLimit
                                            val elapsedMs = (System.nanoTime() - throttleStartNs) / 1_000_000L
                                            if (expectedMs > elapsedMs) {
                                                delay((expectedMs - elapsedMs).coerceAtMost(500L))
                                            }
                                            if (elapsedMs > 1500L) {
                                                throttleStartNs = System.nanoTime()
                                                throttleBytes = 0L
                                            }
                                        }
                                    }
                                }
                            }

                            if (!isActive || isStopped()) {
                                throw CancellationException("Download paused")
                            }
                            if (chunkProgress.get(range.index) >= range.expectedSize) {
                                return@async
                            }
                            throw IOException("Incomplete stream ${range.index}")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            lastError = e
                            attempt++
                            if (attempt < 3 && isActive && !isStopped()) {
                                delay(250L * attempt)
                            }
                        } finally {
                            conn.disconnect()
                        }
                    }
                    if (lastError != null && chunkProgress.get(range.index) < range.expectedSize) {
                        throw lastError
                    }
                }
            }
            jobs.awaitAll()
        }

        /**
         * Shared 10x multi-stream downloader used by the in-app APK Update Modal as well.
         */
        suspend fun downloadFileParallelFast(
            url: String,
            partFile: File,
            finalFile: File,
            proxy: Proxy? = VpnManager.activeHttpProxy(),
            onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit
        ) = coroutineScope {
            val probe = probeRemoteFile(url, proxy = proxy, withCookies = false)
            val totalBytes = probe.contentLength
            val downloadedCounter = AtomicLong(0L)
            val stopSignal = java.util.concurrent.atomic.AtomicBoolean(false)
            val startNs = System.nanoTime()
            var lastTickBytes = 0L
            var lastTickNs = startNs
            var smoothedSpeed = 0L

            val ticker = launch(Dispatchers.IO) {
                while (isActive && !stopSignal.get()) {
                    delay(140L)
                    if (!isActive || stopSignal.get()) break
                    val nowNs = System.nanoTime()
                    val cur = downloadedCounter.get()
                    val dtSec = ((nowNs - lastTickNs) / 1_000_000_000.0).coerceAtLeast(0.04)
                    val instant = ((cur - lastTickBytes) / dtSec).toLong().coerceAtLeast(0L)
                    smoothedSpeed = if (smoothedSpeed == 0L) instant else (smoothedSpeed * 35L + instant * 65L) / 100L
                    lastTickBytes = cur
                    lastTickNs = nowNs
                    onProgress(cur, totalBytes, smoothedSpeed)
                }
            }

            try {
                if (partFile.exists()) partFile.delete()
                if (probe.acceptRanges && totalBytes >= PARALLEL_THRESHOLD_BYTES) {
                    val chunks = adaptiveChunkCount(totalBytes)
                    val chunkProgress = AtomicLongArray(chunks)
                    RandomAccessFile(partFile, "rw").use { it.setLength(totalBytes) }
                    downloadParallelToRandomAccessFile(
                        url = probe.resolvedUrl.ifBlank { url },
                        partFile = partFile,
                        totalBytes = totalBytes,
                        chunkCount = chunks,
                        chunkProgress = chunkProgress,
                        downloadedCounter = downloadedCounter,
                        proxy = proxy,
                        withCookies = false,
                        isStopped = { !isActive || stopSignal.get() }
                    )
                } else {
                    val conn = openHttpConnection(
                        probe.resolvedUrl.ifBlank { url },
                        method = "GET",
                        proxy = proxy,
                        withCookies = false
                    )
                    try {
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            throw IOException("Download returned HTTP $code.")
                        }
                        val buffer = ByteArray(IO_BUFFER_SIZE)
                        conn.inputStream.use { input ->
                            FileOutputStream(partFile).use { output ->
                                while (isActive && !stopSignal.get()) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    downloadedCounter.addAndGet(read.toLong())
                                }
                                output.flush()
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
            } finally {
                stopSignal.set(true)
                ticker.cancel()
            }
        }

        private fun openRawConnection(
            url: String,
            method: String,
            proxy: Proxy?,
            withCookies: Boolean,
            followRedirects: Boolean
        ): HttpURLConnection {
            val conn = (if (proxy != null) {
                URL(url).openConnection(proxy)
            } else {
                URL(url).openConnection()
            }) as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 12_000
            conn.readTimeout = 25_000
            conn.instanceFollowRedirects = followRedirects
            conn.useCaches = false
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            conn.setRequestProperty("Accept", "*/*")
            conn.setRequestProperty("Accept-Encoding", "identity")
            runCatching {
                val parsed = URL(url)
                val host = parsed.host.lowercase()
                if (host.contains("googlevideo.com") || host.contains("youtube.com") || host.contains("ytimg.com")) {
                    conn.setRequestProperty("Referer", "https://m.youtube.com/")
                    conn.setRequestProperty("Origin", "https://m.youtube.com")
                } else {
                    conn.setRequestProperty("Referer", "${parsed.protocol}://${parsed.host}/")
                }
            }
            if (withCookies) {
                runCatching { CookieManager.getInstance()?.getCookie(url) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { conn.setRequestProperty("Cookie", it) }
            }
            return conn
        }

        private fun openHttpConnection(
            url: String,
            method: String,
            proxy: Proxy?,
            withCookies: Boolean
        ): HttpURLConnection = openRawConnection(
            url = url,
            method = method,
            proxy = proxy,
            withCookies = withCookies,
            followRedirects = true
        )

        fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val slashPart = header.substringAfter('/', "").trim()
            return slashPart.toLongOrNull()?.takeIf { it > 0L }
        }

        fun computeChunkRanges(totalBytes: Long, chunkCount: Int = DEFAULT_CHUNK_COUNT): List<ChunkRange> {
            if (totalBytes <= 0L || chunkCount <= 0) return emptyList()
            val effectiveCount = chunkCount.coerceAtMost(totalBytes.toInt().coerceAtLeast(1))
            val chunkSize = totalBytes / effectiveCount
            return (0 until effectiveCount).map { idx ->
                val start = idx * chunkSize
                val end = if (idx == effectiveCount - 1) totalBytes - 1 else ((idx + 1) * chunkSize) - 1
                ChunkRange(index = idx, start = start, end = end)
            }
        }

        fun formatSpeed(bytesPerSec: Long): String = when {
            bytesPerSec <= 0L -> ""
            bytesPerSec >= 1024L * 1024L ->
                String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024f * 1024f))
            else ->
                String.format(Locale.US, "%d KB/s", (bytesPerSec / 1024L).coerceAtLeast(1L))
        }
    }
}
