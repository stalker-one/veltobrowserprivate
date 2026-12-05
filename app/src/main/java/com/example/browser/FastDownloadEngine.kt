package com.example.browser

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import com.example.model.DownloadStatus
import com.example.vpn.VpnManager
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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

class FastDownloadEngine(
    private val context: Context,
    private val onProgress: (DownloadProgressSnapshot) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val stagingDir: File by lazy {
        File(context.filesDir, "velto_downloads").apply { mkdirs() }
    }

    fun startOrResume(
        id: String,
        url: String,
        fileName: String,
        mimeType: String
    ) {
        activeJobs[id]?.cancel()
        val safeName = sanitizeFileName(fileName)
        val partFile = File(stagingDir, "${id}_$safeName.part")

        val job = scope.launch {
            var totalBytes = -1L
            val downloadedCounter = AtomicLong(partFile.length())
            var lastTickBytes = downloadedCounter.get()
            var lastTickTime = System.currentTimeMillis()
            var latestSpeed = 0L

            val ticker = launch {
                while (isActive) {
                    delay(450L)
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
                totalBytes = probe.contentLength
                val existingBytes = partFile.length()

                val useParallel = probe.acceptRanges &&
                    totalBytes >= PARALLEL_THRESHOLD_BYTES &&
                    existingBytes == 0L

                if (useParallel) {
                    downloadParallelChunks(
                        url = url,
                        targetFile = partFile,
                        totalBytes = totalBytes,
                        downloadedCounter = downloadedCounter
                    )
                } else {
                    downloadSequentialResumable(
                        url = url,
                        targetFile = partFile,
                        resumeFromByte = existingBytes,
                        acceptRanges = probe.acceptRanges,
                        downloadedCounter = downloadedCounter
                    )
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
            } catch (_: CancellationException) {
                ticker.cancel()
                onProgress(
                    DownloadProgressSnapshot(
                        id = id,
                        downloadedBytes = partFile.length(),
                        totalBytes = totalBytes,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.PAUSED
                    )
                )
            } catch (_: Exception) {
                ticker.cancel()
                onProgress(
                    DownloadProgressSnapshot(
                        id = id,
                        downloadedBytes = partFile.length(),
                        totalBytes = totalBytes,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.FAILED
                    )
                )
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
    }

    fun pause(id: String) {
        activeJobs.remove(id)?.cancel()
    }

    fun deleteFiles(id: String, fileName: String, localFilePath: String?) {
        activeJobs.remove(id)?.cancel()
        val safeName = sanitizeFileName(fileName)
        runCatching { File(stagingDir, "${id}_$safeName.part").delete() }
        if (!localFilePath.isNullOrBlank() && localFilePath.startsWith("/")) {
            runCatching { File(localFilePath).delete() }
        }
    }

    fun openFile(localFilePath: String?, mimeType: String = "*/*"): Boolean {
        if (localFilePath.isNullOrBlank()) return false
        return try {
            val uri = if (localFilePath.startsWith("content://")) {
                Uri.parse(localFilePath)
            } else {
                val file = File(localFilePath)
                if (!file.exists()) return false
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private data class RemoteProbe(
        val contentLength: Long,
        val acceptRanges: Boolean
    )

    private fun probeRemoteFile(url: String): RemoteProbe {
        return try {
            val conn = openConnection(url, method = "HEAD")
            val len = conn.contentLengthLong
            val ranges = conn.getHeaderField("Accept-Ranges")
                ?.contains("bytes", ignoreCase = true) == true
            conn.disconnect()
            RemoteProbe(len, ranges)
        } catch (_: Exception) {
            RemoteProbe(-1L, false)
        }
    }

    private suspend fun downloadParallelChunks(
        url: String,
        targetFile: File,
        totalBytes: Long,
        downloadedCounter: AtomicLong
    ) = coroutineScope {
        RandomAccessFile(targetFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }

        val chunkCount = CHUNK_COUNT
        val chunkSize = totalBytes / chunkCount
        val jobs = (0 until chunkCount).map { idx ->
            val start = idx * chunkSize
            val end = if (idx == chunkCount - 1) totalBytes - 1 else ((idx + 1) * chunkSize) - 1
            async(Dispatchers.IO) {
                val conn = openConnection(url, method = "GET").apply {
                    setRequestProperty("Range", "bytes=$start-$end")
                }
                try {
                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    var writeOffset = start
                    conn.inputStream.use { input ->
                        RandomAccessFile(targetFile, "rw").use { raf ->
                            raf.seek(writeOffset)
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                raf.write(buffer, 0, read)
                                writeOffset += read
                                downloadedCounter.addAndGet(read.toLong())
                            }
                        }
                    }
                    if (!isActive) throw CancellationException("Download paused")
                } finally {
                    conn.disconnect()
                }
            }
        }
        jobs.awaitAll()
    }

    private suspend fun downloadSequentialResumable(
        url: String,
        targetFile: File,
        resumeFromByte: Long,
        acceptRanges: Boolean,
        downloadedCounter: AtomicLong
    ) = coroutineScope {
        val canResume = acceptRanges && resumeFromByte > 0L
        val conn = openConnection(url, method = "GET").apply {
            if (canResume) {
                setRequestProperty("Range", "bytes=$resumeFromByte-")
            }
        }
        try {
            val responseCode = conn.responseCode
            val appendMode = canResume && responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!appendMode) {
                downloadedCounter.set(0L)
            }
            val buffer = ByteArray(IO_BUFFER_SIZE)
            conn.inputStream.use { input ->
                FileOutputStream(targetFile, appendMode).use { output ->
                    while (isActive) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedCounter.addAndGet(read.toLong())
                    }
                }
            }
            if (!isActive) throw CancellationException("Download paused")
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

        fun formatSpeed(bytesPerSec: Long): String = when {
            bytesPerSec <= 0L -> ""
            bytesPerSec >= 1024L * 1024L ->
                String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024f * 1024f))
            else ->
                String.format(Locale.US, "%d KB/s", (bytesPerSec / 1024L).coerceAtLeast(1L))
        }
    }
}
