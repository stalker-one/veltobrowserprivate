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
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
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
        mimeType: String
    ) {
        pauseRequestedIds.remove(id)
        deleteRequestedIds.remove(id)
        activeJobs.remove(id)?.cancel()

        val safeName = sanitizeFileName(fileName)
        val partFile = File(stagingDir, "${id}_$safeName.part")
        val metaFile = File(stagingDir, "${id}.meta")

        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            var totalBytes = readMetaTotalBytes(metaFile)
            val downloadedCounter = AtomicLong(currentDownloadedBytes(id, safeName))
            var lastTickBytes = downloadedCounter.get()
            var lastTickTime = System.currentTimeMillis()
            var latestSpeed = 0L

            val ticker = launch {
                while (isActive) {
                    delay(400L)
                    if (!isActive || pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id)) {
                        break
                    }
                    val now = System.currentTimeMillis()
                    val currentBytes = downloadedCounter.get()
                    val deltaMs = (now - lastTickTime).coerceAtLeast(1L)
                    latestSpeed = (((currentBytes - lastTickBytes) * 1000L) / deltaMs).coerceAtLeast(0L)
                    lastTickBytes = currentBytes
                    lastTickTime = now
                    onProgress(
                        DownloadProgressSnapshot(
                            id = id,
                            downloadedBytes = currentBytes,
                            totalBytes = totalBytes,
                            speedBytesPerSec = latestSpeed,
                            status = DownloadStatus.DOWNLOADING
                        )
                    )
                }
            }

            try {
                val probe = probeRemoteFile(url)
                if (probe.contentLength > 0L) {
                    totalBytes = probe.contentLength
                }

                val existingMeta = readParallelMeta(metaFile)
                val hasValidParallelState = existingMeta != null &&
                    totalBytes > 0L &&
                    existingMeta.totalBytes == totalBytes &&
                    partFile.length() == 0L

                val canUseParallel = (probe.acceptRanges && totalBytes >= PARALLEL_THRESHOLD_BYTES && partFile.length() == 0L) ||
                    hasValidParallelState

                if (canUseParallel) {
                    val chunkCount = existingMeta?.chunkCount ?: CHUNK_COUNT
                    if (!hasValidParallelState) {
                        clearChunkFiles(id)
                        writeParallelMeta(metaFile, totalBytes, chunkCount)
                    }
                    downloadedCounter.set(computeChunkDownloadedBytes(id, chunkCount))
                    downloadParallelChunks(
                        id = id,
                        url = url,
                        totalBytes = totalBytes,
                        chunkCount = chunkCount,
                        downloadedCounter = downloadedCounter
                    )
                    if (pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id) || !isActive) {
                        throw CancellationException("Download paused")
                    }
                    mergeChunksToPartFile(id, chunkCount, partFile)
                    clearChunkFiles(id)
                    metaFile.delete()
                } else {
                    clearChunkFiles(id)
                    metaFile.delete()
                    val existingBytes = partFile.length()
                    downloadedCounter.set(existingBytes)
                    if (totalBytes > 0L && existingBytes >= totalBytes) {
                        // Already completely downloaded in staging
                    } else {
                        downloadSequentialResumable(
                            id = id,
                            url = url,
                            targetFile = partFile,
                            resumeFromByte = existingBytes,
                            expectedTotalBytes = totalBytes,
                            acceptRanges = probe.acceptRanges,
                            downloadedCounter = downloadedCounter
                        )
                    }
                }

                if (pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id) || !isActive) {
                    throw CancellationException("Download paused")
                }

                ticker.cancel()
                val publishedPath = publishCompletedFile(partFile, safeName, mimeType)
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

        // 1. Delete staging part, parallel chunks & metadata
        val partFile = File(stagingDir, "${id}_$safeName.part")
        if (partFile.exists() && partFile.delete()) deletedAnything = true
        val metaFile = File(stagingDir, "${id}.meta")
        if (metaFile.exists() && metaFile.delete()) deletedAnything = true
        if (clearChunkFiles(id)) deletedAnything = true

        // 2. Delete cached APK installer copy if present
        val cachedApk = File(apkCacheDir, safeName)
        if (cachedApk.exists() && cachedApk.delete()) deletedAnything = true

        // 3. Delete published file on mobile device storage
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

        // 4. Fallback cleanup in app-external Download dir or MediaStore by exact display name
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
            val chunkSum = computeChunkDownloadedBytes(id, meta.chunkCount)
            if (chunkSum > 0L) return chunkSum
        }
        return File(stagingDir, "${id}_$safeName.part").length()
    }

    private fun computeChunkDownloadedBytes(id: String, chunkCount: Int): Long {
        var total = 0L
        for (idx in 0 until chunkCount) {
            total += File(stagingDir, "${id}_chunk_${idx}.part").length()
        }
        return total
    }

    private fun clearChunkFiles(id: String): Boolean {
        var removed = false
        stagingDir.listFiles { file ->
            file.name.startsWith("${id}_chunk_") && file.name.endsWith(".part")
        }?.forEach { file ->
            if (file.delete()) removed = true
        }
        return removed
    }

    private data class ParallelMeta(val totalBytes: Long, val chunkCount: Int)

    private fun readMetaTotalBytes(metaFile: File): Long =
        readParallelMeta(metaFile)?.totalBytes ?: -1L

    private fun readParallelMeta(metaFile: File): ParallelMeta? {
        if (!metaFile.exists()) return null
        return runCatching {
            val props = Properties()
            metaFile.inputStream().use { props.load(it) }
            val total = props.getProperty("totalBytes")?.toLongOrNull() ?: return null
            val chunks = props.getProperty("chunkCount")?.toIntOrNull() ?: CHUNK_COUNT
            if (total > 0L && chunks > 0) ParallelMeta(total, chunks) else null
        }.getOrNull()
    }

    private fun writeParallelMeta(metaFile: File, totalBytes: Long, chunkCount: Int) {
        runCatching {
            val props = Properties().apply {
                setProperty("totalBytes", totalBytes.toString())
                setProperty("chunkCount", chunkCount.toString())
            }
            metaFile.outputStream().use { props.store(it, null) }
        }
    }

    private data class RemoteProbe(
        val contentLength: Long,
        val acceptRanges: Boolean
    )

    private fun probeRemoteFile(url: String): RemoteProbe {
        var headLength = -1L
        var headRanges = false
        try {
            val headConn = openConnection(url, method = "HEAD")
            try {
                if (headConn.responseCode in 200..299) {
                    headLength = headConn.contentLengthLong
                    headRanges = headConn.getHeaderField("Accept-Ranges")
                        ?.contains("bytes", ignoreCase = true) == true
                    if (headLength > 0L && headRanges) {
                        return RemoteProbe(headLength, true)
                    }
                }
            } finally {
                headConn.disconnect()
            }
        } catch (_: Exception) {
        }

        // Fallback probe with GET Range: bytes=0-0 (works on servers/CDNs that reject HEAD or omit Accept-Ranges)
        return try {
            val rangeConn = openConnection(url, method = "GET").apply {
                setRequestProperty("Range", "bytes=0-0")
            }
            try {
                val code = rangeConn.responseCode
                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    val contentRange = rangeConn.getHeaderField("Content-Range")
                    val parsedTotal = parseContentRangeTotal(contentRange) ?: headLength
                    RemoteProbe(parsedTotal, acceptRanges = true)
                } else if (code in 200..299) {
                    val len = rangeConn.contentLengthLong.takeIf { it > 0L } ?: headLength
                    val ranges = headRanges ||
                        rangeConn.getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                    RemoteProbe(len, ranges)
                } else {
                    RemoteProbe(headLength, headRanges)
                }
            } finally {
                rangeConn.disconnect()
            }
        } catch (_: Exception) {
            RemoteProbe(headLength, headRanges)
        }
    }

    private suspend fun downloadParallelChunks(
        id: String,
        url: String,
        totalBytes: Long,
        chunkCount: Int,
        downloadedCounter: AtomicLong
    ) = coroutineScope {
        val ranges = computeChunkRanges(totalBytes, chunkCount)
        val jobs = ranges.map { range ->
            async(Dispatchers.IO) {
                val chunkFile = File(stagingDir, "${id}_chunk_${range.index}.part")
                val alreadyDone = chunkFile.length()
                if (alreadyDone >= range.expectedSize) {
                    return@async
                }

                val requestStart = range.start + alreadyDone
                val conn = openConnection(url, method = "GET").apply {
                    setRequestProperty("Range", "bytes=$requestStart-${range.end}")
                }
                try {
                    val code = conn.responseCode
                    if (code != HttpURLConnection.HTTP_PARTIAL &&
                        !(code == HttpURLConnection.HTTP_OK && alreadyDone == 0L && range.index == 0 && chunkCount == 1)
                    ) {
                        throw IOException("Server returned HTTP $code for chunk ${range.index}")
                    }
                    val appendMode = alreadyDone > 0L && code == HttpURLConnection.HTTP_PARTIAL
                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    conn.inputStream.use { input ->
                        FileOutputStream(chunkFile, appendMode).use { output ->
                            var remaining = range.expectedSize - if (appendMode) alreadyDone else 0L
                            while (isActive && !pauseRequestedIds.contains(id) && !deleteRequestedIds.contains(id) && remaining > 0L) {
                                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                val read = input.read(buffer, 0, toRead)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                remaining -= read
                                downloadedCounter.addAndGet(read.toLong())
                            }
                            output.flush()
                        }
                    }
                    if (!isActive || pauseRequestedIds.contains(id) || deleteRequestedIds.contains(id)) {
                        throw CancellationException("Download paused")
                    }
                    if (chunkFile.length() < range.expectedSize) {
                        throw IOException("Incomplete chunk ${range.index}: ${chunkFile.length()} / ${range.expectedSize}")
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
        jobs.awaitAll()
    }

    private fun mergeChunksToPartFile(id: String, chunkCount: Int, targetFile: File) {
        val buffer = ByteArray(IO_BUFFER_SIZE)
        FileOutputStream(targetFile, false).use { output ->
            for (idx in 0 until chunkCount) {
                val chunkFile = File(stagingDir, "${id}_chunk_${idx}.part")
                if (!chunkFile.exists()) {
                    throw IOException("Missing chunk $idx during merge")
                }
                chunkFile.inputStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            output.flush()
        }
    }

    private suspend fun downloadSequentialResumable(
        id: String,
        url: String,
        targetFile: File,
        resumeFromByte: Long,
        expectedTotalBytes: Long,
        acceptRanges: Boolean,
        downloadedCounter: AtomicLong
    ) = coroutineScope {
        val canAttemptResume = resumeFromByte > 0L && acceptRanges
        val conn = openConnection(url, method = "GET").apply {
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
            conn.inputStream.use { input ->
                FileOutputStream(targetFile, appendMode).use { output ->
                    while (isActive && !pauseRequestedIds.contains(id) && !deleteRequestedIds.contains(id)) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedCounter.addAndGet(read.toLong())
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

    private fun openConnection(url: String, method: String): HttpURLConnection {
        val activeProxy = VpnManager.activeHttpProxy()
        val conn = (if (activeProxy != null) {
            URL(url).openConnection(activeProxy)
        } else {
            URL(url).openConnection()
        }) as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "VeltoBrowser/1.1 Android")
        conn.setRequestProperty("Accept-Encoding", "identity")
        runCatching { CookieManager.getInstance()?.getCookie(url) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { conn.setRequestProperty("Cookie", it) }
        return conn
    }

    private fun publishCompletedFile(partFile: File, fileName: String, mimeType: String): String {
        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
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

        val appDownloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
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
        private const val CHUNK_COUNT = 4
        private const val IO_BUFFER_SIZE = 64 * 1024
        private const val PARALLEL_THRESHOLD_BYTES = 1024L * 1024L

        fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val slashPart = header.substringAfter('/', "").trim()
            return slashPart.toLongOrNull()?.takeIf { it > 0L }
        }

        fun computeChunkRanges(totalBytes: Long, chunkCount: Int = CHUNK_COUNT): List<ChunkRange> {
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
