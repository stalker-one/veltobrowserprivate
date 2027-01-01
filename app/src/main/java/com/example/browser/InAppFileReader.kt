package com.example.browser

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class InAppFileKind {
    IMAGE,
    PDF,
    VIDEO,
    AUDIO,
    TEXT,
    ARCHIVE,
    APK,
    BINARY
}

data class ArchiveEntryInfo(
    val path: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)

data class ApkPackageSummary(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long
)

sealed interface InAppFileContent {
    data class ImagePreview(
        val bitmap: Bitmap,
        val width: Int,
        val height: Int
    ) : InAppFileContent

    data class PdfDocumentPreview(
        val pageCount: Int,
        val firstPageBitmap: Bitmap?,
        val pageAspectRatios: List<Float> = emptyList()
    ) : InAppFileContent

    data class MediaPreview(
        val uri: Uri,
        val isVideo: Boolean
    ) : InAppFileContent

    data class TextPreview(
        val content: String,
        val isTruncated: Boolean,
        val isHtml: Boolean
    ) : InAppFileContent

    data class ArchivePreview(
        val entries: List<ArchiveEntryInfo>,
        val totalEntries: Int
    ) : InAppFileContent

    data class ApkPreview(
        val summary: ApkPackageSummary?,
        val errorMessage: String? = null
    ) : InAppFileContent

    data class BinaryPreview(
        val hexSnippet: String
    ) : InAppFileContent

    data class ErrorPreview(
        val message: String
    ) : InAppFileContent
}

data class LoadedDownloadFile(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: InAppFileKind,
    val content: InAppFileContent
)

object InAppFileReader {

    fun classifyFileKind(fileName: String, mimeType: String = ""): InAppFileKind {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType.lowercase(Locale.US)
        return when {
            ext == "apk" || mime == "application/vnd.android.package-archive" -> InAppFileKind.APK
            ext == "pdf" || mime == "application/pdf" -> InAppFileKind.PDF
            ext in IMAGE_EXTENSIONS || mime.startsWith("image/") -> InAppFileKind.IMAGE
            ext in VIDEO_EXTENSIONS || mime.startsWith("video/") -> InAppFileKind.VIDEO
            ext in AUDIO_EXTENSIONS || mime.startsWith("audio/") -> InAppFileKind.AUDIO
            ext in ARCHIVE_EXTENSIONS || mime == "application/zip" || mime == "application/x-zip-compressed" ->
                InAppFileKind.ARCHIVE
            ext in TEXT_EXTENSIONS || mime.startsWith("text/") ||
                mime in setOf("application/json", "application/xml", "application/javascript") ->
                InAppFileKind.TEXT
            else -> InAppFileKind.BINARY
        }
    }

    fun resolveViewableUri(context: Context, localFilePath: String?): Uri? {
        if (localFilePath.isNullOrBlank()) return null
        return runCatching {
            when {
                localFilePath.startsWith("content://") -> Uri.parse(localFilePath)
                localFilePath.startsWith("file://") -> {
                    val f = File(Uri.parse(localFilePath).path ?: return null)
                    if (!f.exists()) null
                    else FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                }
                else -> {
                    val f = File(localFilePath)
                    if (!f.exists()) null
                    else FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                }
            }
        }.getOrNull()
    }

    suspend fun loadForInAppViewer(
        context: Context,
        localFilePath: String?,
        fileName: String,
        mimeType: String
    ): LoadedDownloadFile = withContext(Dispatchers.IO) {
        val kind = classifyFileKind(fileName, mimeType)
        if (localFilePath.isNullOrBlank()) {
            return@withContext LoadedDownloadFile(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = 0L,
                kind = kind,
                content = InAppFileContent.ErrorPreview("File is missing or was removed from device storage.")
            )
        }

        val sizeBytes = resolveFileSize(context, localFilePath)
        if (sizeBytes < 0L) {
            return@withContext LoadedDownloadFile(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = 0L,
                kind = kind,
                content = InAppFileContent.ErrorPreview("This file is no longer available on mobile storage.")
            )
        }

        val content: InAppFileContent = when (kind) {
            InAppFileKind.IMAGE -> loadImagePreview(context, localFilePath)
            InAppFileKind.PDF -> loadPdfFirstPage(context, localFilePath)
            InAppFileKind.VIDEO, InAppFileKind.AUDIO -> {
                val uri = resolveViewableUri(context, localFilePath)
                if (uri != null) {
                    InAppFileContent.MediaPreview(uri = uri, isVideo = kind == InAppFileKind.VIDEO)
                } else {
                    InAppFileContent.ErrorPreview("Unable to open media stream.")
                }
            }
            InAppFileKind.TEXT -> loadTextPreview(context, localFilePath, fileName)
            InAppFileKind.ARCHIVE -> loadArchivePreview(context, localFilePath)
            InAppFileKind.APK -> loadApkPreview(context, localFilePath)
            InAppFileKind.BINARY -> loadBinaryPreview(context, localFilePath)
        }

        LoadedDownloadFile(
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            kind = kind,
            content = content
        )
    }

    private val pdfRenderMutex = Mutex()

    suspend fun renderPdfPage(
        context: Context,
        localFilePath: String?,
        pageIndex: Int,
        maxWidthPx: Int = 1280
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (localFilePath.isNullOrBlank()) return@withContext null
        pdfRenderMutex.withLock {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = openParcelFileDescriptor(context, localFilePath) ?: return@withLock null
                renderer = PdfRenderer(pfd)
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withLock null
                renderer.openPage(pageIndex).use { page ->
                    val scale = (maxWidthPx.toFloat() / page.width.coerceAtLeast(1)).coerceIn(0.8f, 2.2f)
                    val targetW = (page.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }
    }

    private fun loadPdfFirstPage(context: Context, localFilePath: String): InAppFileContent {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = openParcelFileDescriptor(context, localFilePath)
                ?: return InAppFileContent.ErrorPreview("Unable to open PDF descriptor.")
            renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            if (count <= 0) {
                return InAppFileContent.ErrorPreview("PDF document has 0 pages.")
            }
            var firstRatio = 0.707f // default A4 width / height
            val firstBitmap = renderer.openPage(0).use { page ->
                val pw = page.width.coerceAtLeast(1)
                val ph = page.height.coerceAtLeast(1)
                firstRatio = (pw.toFloat() / ph.toFloat()).coerceIn(0.35f, 2.5f)
                val scale = (1280f / pw).coerceIn(0.8f, 2.2f)
                val w = (pw * scale).toInt().coerceAtLeast(1)
                val h = (ph * scale).toInt().coerceAtLeast(1)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
            val ratios = ArrayList<Float>(count)
            ratios.add(firstRatio)
            // Read aspect ratios for up to 150 pages so unloaded cards have stable heights during fast scroll
            val maxRatioProbe = count.coerceAtMost(150)
            for (idx in 1 until maxRatioProbe) {
                val ratio = runCatching {
                    renderer.openPage(idx).use { p ->
                        (p.width.coerceAtLeast(1).toFloat() / p.height.coerceAtLeast(1).toFloat())
                            .coerceIn(0.35f, 2.5f)
                    }
                }.getOrDefault(firstRatio)
                ratios.add(ratio)
            }
            while (ratios.size < count) {
                ratios.add(firstRatio)
            }
            InAppFileContent.PdfDocumentPreview(
                pageCount = count,
                firstPageBitmap = firstBitmap,
                pageAspectRatios = ratios
            )
        } catch (e: Exception) {
            InAppFileContent.ErrorPreview(e.localizedMessage ?: "Failed to render PDF in-app.")
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun loadImagePreview(context: Context, localFilePath: String): InAppFileContent {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, localFilePath)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            } ?: return InAppFileContent.ErrorPreview("Unable to read image file.")

            val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 2048, 2048)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = openStream(context, localFilePath)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return InAppFileContent.ErrorPreview("Unsupported or corrupted image file.")

            InAppFileContent.ImagePreview(
                bitmap = bitmap,
                width = boundsOpts.outWidth.takeIf { it > 0 } ?: bitmap.width,
                height = boundsOpts.outHeight.takeIf { it > 0 } ?: bitmap.height
            )
        } catch (e: Exception) {
            InAppFileContent.ErrorPreview(e.localizedMessage ?: "Failed to load image.")
        }
    }

    private fun loadTextPreview(
        context: Context,
        localFilePath: String,
        fileName: String
    ): InAppFileContent {
        return try {
            val maxBytes = 256 * 1024
            val buffer = ByteArray(maxBytes + 1)
            var totalRead = 0
            openStream(context, localFilePath)?.use { input ->
                while (totalRead < buffer.size) {
                    val read = input.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
            } ?: return InAppFileContent.ErrorPreview("Unable to read text file.")

            val truncated = totalRead > maxBytes
            val text = String(buffer, 0, totalRead.coerceAtMost(maxBytes), Charsets.UTF_8)
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            InAppFileContent.TextPreview(
                content = text,
                isTruncated = truncated,
                isHtml = ext == "html" || ext == "htm" || ext == "svg"
            )
        } catch (e: Exception) {
            InAppFileContent.ErrorPreview(e.localizedMessage ?: "Failed to read file contents.")
        }
    }

    private fun loadArchivePreview(context: Context, localFilePath: String): InAppFileContent {
        return try {
            val entries = mutableListOf<ArchiveEntryInfo>()
            var totalCount = 0
            openStream(context, localFilePath)?.use { raw ->
                ZipInputStream(raw).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        totalCount++
                        if (entries.size < 400) {
                            entries.add(
                                ArchiveEntryInfo(
                                    path = entry.name,
                                    sizeBytes = entry.size.coerceAtLeast(0L),
                                    isDirectory = entry.isDirectory
                                )
                            )
                        }
                        zip.closeEntry()
                    }
                }
            } ?: return InAppFileContent.ErrorPreview("Unable to open archive.")
            InAppFileContent.ArchivePreview(entries = entries, totalEntries = totalCount)
        } catch (e: Exception) {
            InAppFileContent.ErrorPreview(e.localizedMessage ?: "Not a readable ZIP archive.")
        }
    }

    private fun loadApkPreview(context: Context, localFilePath: String): InAppFileContent {
        val tempApk = File(context.cacheDir, "viewer_inspect_${System.currentTimeMillis()}.apk")
        return try {
            openStream(context, localFilePath)?.use { input ->
                tempApk.outputStream().use { out -> input.copyTo(out) }
            } ?: return InAppFileContent.ApkPreview(null, "Unable to read APK package.")

            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    tempApk.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(tempApk.absolutePath, 0)
            } ?: return InAppFileContent.ApkPreview(null, "Corrupted or invalid APK archive.")

            val appInfo = pkgInfo.applicationInfo
            val appName = if (appInfo != null) {
                appInfo.sourceDir = tempApk.absolutePath
                appInfo.publicSourceDir = tempApk.absolutePath
                runCatching { appInfo.loadLabel(pm).toString() }.getOrNull().orEmpty()
            } else ""

            val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            InAppFileContent.ApkPreview(
                summary = ApkPackageSummary(
                    appName = appName.ifBlank { pkgInfo.packageName },
                    packageName = pkgInfo.packageName,
                    versionName = pkgInfo.versionName ?: "Unknown",
                    versionCode = verCode
                )
            )
        } catch (e: Exception) {
            InAppFileContent.ApkPreview(null, e.localizedMessage ?: "Unable to inspect APK.")
        } finally {
            tempApk.delete()
        }
    }

    private fun loadBinaryPreview(context: Context, localFilePath: String): InAppFileContent {
        return try {
            val sample = ByteArray(1024)
            var count = 0
            openStream(context, localFilePath)?.use { input ->
                while (count < sample.size) {
                    val read = input.read(sample, count, sample.size - count)
                    if (read <= 0) break
                    count += read
                }
            } ?: return InAppFileContent.ErrorPreview("Unable to read binary file.")

            val sb = StringBuilder()
            var offset = 0
            while (offset < count) {
                val end = (offset + 16).coerceAtMost(count)
                sb.append(String.format(Locale.US, "%04X  ", offset))
                for (i in offset until offset + 16) {
                    if (i < end) {
                        sb.append(String.format(Locale.US, "%02X ", sample[i].toInt() and 0xFF))
                    } else {
                        sb.append("   ")
                    }
                }
                sb.append(" ")
                for (i in offset until end) {
                    val b = sample[i].toInt() and 0xFF
                    sb.append(if (b in 32..126) b.toChar() else '.')
                }
                sb.append('\n')
                offset += 16
            }
            InAppFileContent.BinaryPreview(hexSnippet = sb.toString().ifBlank { "(Empty 0-byte file)" })
        } catch (e: Exception) {
            InAppFileContent.ErrorPreview(e.localizedMessage ?: "Failed to read file header.")
        }
    }

    private fun openStream(context: Context, localFilePath: String): InputStream? {
        return when {
            localFilePath.startsWith("content://") ->
                context.contentResolver.openInputStream(Uri.parse(localFilePath))
            localFilePath.startsWith("file://") -> {
                val path = Uri.parse(localFilePath).path ?: return null
                File(path).takeIf { it.exists() }?.inputStream()
            }
            else -> File(localFilePath).takeIf { it.exists() }?.inputStream()
        }
    }

    private fun openParcelFileDescriptor(context: Context, localFilePath: String): ParcelFileDescriptor? {
        return when {
            localFilePath.startsWith("content://") ->
                context.contentResolver.openFileDescriptor(Uri.parse(localFilePath), "r")
            localFilePath.startsWith("file://") -> {
                val path = Uri.parse(localFilePath).path ?: return null
                val f = File(path)
                if (f.exists()) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
            }
            else -> {
                val f = File(localFilePath)
                if (f.exists()) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
            }
        }
    }

    private fun resolveFileSize(context: Context, localFilePath: String): Long {
        return try {
            if (localFilePath.startsWith("content://")) {
                val uri = Uri.parse(localFilePath)
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx)
                    }
                }
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length
                } ?: -1L
            } else {
                val path = if (localFilePath.startsWith("file://")) {
                    Uri.parse(localFilePath).path ?: return -1L
                } else {
                    localFilePath
                }
                val file = File(path)
                if (file.exists()) file.length() else -1L
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024f * 1024f * 1024f))
    }

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "3gp", "m4v")
    private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus")
    private val ARCHIVE_EXTENSIONS = setOf("zip", "jar", "aab")
    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "log", "json", "xml", "csv", "html", "htm", "css", "js", "ts",
        "kt", "kts", "java", "py", "yaml", "yml", "ini", "conf", "sh", "gradle",
        "properties", "svg"
    )
}
