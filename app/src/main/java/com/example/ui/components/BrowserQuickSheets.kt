package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.example.browser.ChromeExtensionImporter
import com.example.model.AppearanceMode
import com.example.model.BrowserSettings
import com.example.model.DetectedMediaItem
import com.example.model.ExtensionItem
import com.example.model.ThemeStyle
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioSheet(
    settings: BrowserSettings,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSelectThemeStyle: (ThemeStyle) -> Unit,
    onToggleForceDarkWebPages: () -> Unit,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Palette, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Theme Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Appearance & accent palettes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Appearance", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppearanceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.appearanceMode == mode,
                            onClick = { onSelectAppearanceMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Color palette", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    ThemeStyle.entries.forEach { style ->
                        val selected = settings.themeStyle == style
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectThemeStyle(style) }
                                .padding(6.dp)
                                .testTag("theme_palette_${style.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(style.primaryHex))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface
                                        else Color.White.copy(alpha = 0.4f),
                                        shape = CircleShape
                                    )
                            ) {
                                if (selected) {
                                    Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = style.label.substringBefore(' '),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onToggleForceDarkWebPages() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Force Dark Web Pages", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Darken bright sites automatically",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.forceDarkWebPages,
                        onCheckedChange = { onToggleForceDarkWebPages() }
                    )
                }
            }

            Button(
                onClick = { onDismiss(); onOpenFullSettings() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Full Appearance Settings")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserscriptsQuickSheet(
    currentUrl: String,
    extensions: List<ExtensionItem>,
    onToggleExtension: (String) -> Unit,
    onManageExtensions: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val matchingExtensions = remember(extensions, currentUrl) {
        if (currentUrl.startsWith("http", ignoreCase = true)) {
            extensions.filter { ext ->
                ext.isBuiltIn || ChromeExtensionImporter.matchesUrlPattern(currentUrl, ext.urlPattern)
            }
        } else {
            extensions
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Extension, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Userscripts & Extensions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (currentUrl.startsWith("http", ignoreCase = true)) {
                            "Active on ${currentUrl.substringAfter("://").substringBefore('/')}"
                        } else "Toggle scripts & extensions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (matchingExtensions.isEmpty()) {
                Text(
                    "No extensions installed yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                matchingExtensions.forEach { ext ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ext.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    ext.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = ext.isEnabled,
                                onCheckedChange = { onToggleExtension(ext.id) }
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { onDismiss(); onManageExtensions() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Manage All Extensions")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetectedMediaSheet(
    items: List<DetectedMediaItem>,
    isScanning: Boolean,
    onRescan: () -> Unit,
    onDownload: (DetectedMediaItem) -> Unit,
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Media detected", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (isScanning) "Scanning page for video & audio streams..."
                        else "${items.size} stream${if (items.size == 1) "" else "s"} found on this page",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRescan) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Rescan page media")
                }
            }

            if (isScanning) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                ) {
                    CircularProgressIndicator()
                }
            } else if (items.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No downloadable video or audio streams detected yet. Start playing the media on the page, then tap refresh.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items.forEach { media ->
                    val isMseReference = media.sourceLabel == "Active MSE / Blob Stream"
                    val isManifestStream = media.mimeType.contains("mpegurl", ignoreCase = true) ||
                        media.mimeType.contains("dash+xml", ignoreCase = true)
                    val qualityBadge = when {
                        media.sourceLabel.contains("2160p", true) || media.sourceLabel.contains("4K", true) -> "4K"
                        media.sourceLabel.contains("1440p", true) -> "1440p"
                        media.sourceLabel.contains("1080p", true) -> "1080p"
                        media.sourceLabel.contains("720p", true) -> "720p"
                        media.sourceLabel.contains("480p", true) -> "480p"
                        media.sourceLabel.contains("360p", true) -> "360p"
                        media.sourceLabel.contains("240p", true) -> "240p"
                        media.mediaType == "Audio" -> "AUDIO"
                        isManifestStream -> "HLS"
                        isMseReference -> "LIVE"
                        else -> "MP4"
                    }
                    val icon = when (media.mediaType) {
                        "Audio" -> Icons.Filled.AudioFile
                        "Stream" -> Icons.Filled.Stream
                        else -> Icons.Filled.VideoFile
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp)
                        ) {
                            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = media.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (media.mediaType == "Audio") MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = qualityBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (media.mediaType == "Audio") MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                    Text(
                                        text = media.sourceLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isMseReference) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(media.url))
                                    onShowToast(if (isMseReference) "Stream page link copied" else "Media URL copied")
                                }
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy media URL", modifier = Modifier.size(18.dp))
                            }
                            if (!isMseReference) {
                                IconButton(onClick = { onDownload(media) }) {
                                    Icon(
                                        Icons.Filled.Download,
                                        contentDescription = "Download media",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PageQrCodeDialog(
    title: String,
    url: String,
    onCopyUrl: () -> Unit,
    onShowToast: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val matrix = remember(url) { SimpleQrEncoder.encode(url) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share & QR Code") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    if (matrix != null) {
                        Canvas(
                            modifier = Modifier
                                .padding(14.dp)
                                .size(200.dp)
                        ) {
                            val n = matrix.size
                            val cell = size.width / n.toFloat()
                            for (r in 0 until n) {
                                for (c in 0 until n) {
                                    if (matrix[r][c]) {
                                        drawRect(
                                            color = Color.Black,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell + 0.4f, cell + 0.4f)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(200.dp).padding(16.dp)
                        ) {
                            Text(
                                "URL is too long for a compact QR code. Copy or share the link below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Black
                            )
                        }
                    }
                }
                Text(
                    text = title.ifBlank { url },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "Shared from Velto" })
                                putExtra(Intent.EXTRA_TEXT, url)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share link"))
                            }.onFailure {
                                onShowToast("Unable to open share sheet")
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("qr_share_link_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Link", maxLines = 1)
                    }
                    if (matrix != null) {
                        OutlinedButton(
                            onClick = {
                                val saved = saveQrPngToGallery(context, matrix, title.ifBlank { "velto_qr" })
                                onShowToast(if (saved) "QR image saved to Pictures/Velto" else "Failed to save QR image")
                            },
                            modifier = Modifier.weight(1f).testTag("qr_save_png_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save PNG", maxLines = 1)
                        }
                    }
                }
                if (matrix != null) {
                    OutlinedButton(
                        onClick = {
                            val shared = shareQrPng(context, matrix, title.ifBlank { "velto_qr" })
                            if (!shared) onShowToast("Unable to share QR image")
                        },
                        modifier = Modifier.fillMaxWidth().testTag("qr_share_png_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share QR Image (PNG)")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onCopyUrl, modifier = Modifier.testTag("qr_copy_link_button")) {
                Text("Copy link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun renderQrBitmap(matrix: Array<BooleanArray>, sizePx: Int = 720, marginModules: Int = 4): Bitmap {
    val n = matrix.size
    val totalModules = n + marginModules * 2
    val cellPx = sizePx.toFloat() / totalModules.toFloat()
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(AndroidColor.WHITE)
    val paint = Paint().apply {
        color = AndroidColor.BLACK
        style = Paint.Style.FILL
        isAntiAlias = false
    }
    for (r in 0 until n) {
        for (c in 0 until n) {
            if (matrix[r][c]) {
                val left = (c + marginModules) * cellPx
                val top = (r + marginModules) * cellPx
                canvas.drawRect(left, top, left + cellPx + 0.5f, top + cellPx + 0.5f, paint)
            }
        }
    }
    return bitmap
}

private fun safeQrFileName(label: String): String {
    val cleaned = label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(28)
    return "velto_qr_${cleaned.ifBlank { "page" }}_${System.currentTimeMillis()}.png"
}

private fun saveQrPngToGallery(context: Context, matrix: Array<BooleanArray>, label: String): Boolean {
    return runCatching {
        val bitmap = renderQrBitmap(matrix)
        val fileName = safeQrFileName(label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Velto")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            val outFile = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), fileName)
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            true
        }
    }.getOrDefault(false)
}

private fun shareQrPng(context: Context, matrix: Array<BooleanArray>, label: String): Boolean {
    return runCatching {
        val bitmap = renderQrBitmap(matrix)
        val file = File(context.cacheDir, safeQrFileName(label))
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share QR Code"))
        true
    }.getOrDefault(false)
}

/**
 * Pure-Kotlin QR Code encoder (Versions 1..6, Byte mode, Error Correction Level L, Mask 0)
 * producing standard scannable QR matrices with zero external dependencies.
 */
private object SimpleQrEncoder {
    private data class QrVersionSpec(val version: Int, val size: Int, val dataBytes: Int, val ecBytes: Int, val alignment: IntArray)

    private val specs = listOf(
        QrVersionSpec(1, 21, 19, 7, intArrayOf()),
        QrVersionSpec(2, 25, 34, 10, intArrayOf(6, 18)),
        QrVersionSpec(3, 29, 55, 15, intArrayOf(6, 22)),
        QrVersionSpec(4, 33, 80, 20, intArrayOf(6, 26)),
        QrVersionSpec(5, 37, 108, 26, intArrayOf(6, 30)),
        QrVersionSpec(6, 41, 136, 36, intArrayOf(6, 34)) // Note: V6-L uses 2 blocks of (68,18); keep simple single-block V1..V5
    ).filter { it.version <= 5 }

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) gfExp[i] = gfExp[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else gfExp[gfLog[a] + gfLog[b]]

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var g = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(g.size + 1)
            val root = gfExp[i]
            for (j in g.indices) {
                next[j] = next[j] xor g[j]
                next[j + 1] = next[j + 1] xor gfMul(g[j], root)
            }
            g = next
        }
        return g
    }

    private fun rsRemainder(data: ByteArray, ecLen: Int): ByteArray {
        val gen = rsGeneratorPoly(ecLen)
        val res = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor res[0]
            System.arraycopy(res, 1, res, 0, ecLen - 1)
            res[ecLen - 1] = 0
            for (j in 0 until ecLen) {
                res[j] = res[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return ByteArray(ecLen) { res[it].toByte() }
    }

    fun encode(text: String): Array<BooleanArray>? {
        val payload = text.toByteArray(StandardCharsets.UTF_8)
        val spec = specs.firstOrNull { payload.size + 2 <= it.dataBytes } ?: return null

        val bits = ArrayList<Boolean>(spec.dataBytes * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add(((value ushr i) and 1) == 1)
        }
        pushBits(0b0100, 4) // Byte mode
        pushBits(payload.size, 8)
        payload.forEach { pushBits(it.toInt() and 0xFF, 8) }
        val maxBits = spec.dataBytes * 8
        repeat(minOf(4, maxBits - bits.size)) { bits.add(false) }
        while (bits.size % 8 != 0) bits.add(false)

        val data = ByteArray(spec.dataBytes)
        var byteIdx = 0
        var i = 0
        while (i < bits.size && byteIdx < spec.dataBytes) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or if (bits[i + b]) 1 else 0
            }
            data[byteIdx++] = v.toByte()
            i += 8
        }
        val pad = byteArrayOf(0xEC.toByte(), 0x11.toByte())
        var p = 0
        while (byteIdx < spec.dataBytes) {
            data[byteIdx++] = pad[p % 2]
            p++
        }

        val ec = rsRemainder(data, spec.ecBytes)
        val allBytes = data + ec
        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun setModule(r: Int, c: Int, dark: Boolean, markReserved: Boolean = true) {
            if (r in 0 until n && c in 0 until n) {
                modules[r][c] = dark
                if (markReserved) reserved[r][c] = true
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val rr = top + r
                    val cc = left + c
                    if (rr !in 0 until n || cc !in 0 until n) continue
                    val inBox = r in 0..6 && c in 0..6
                    val dark = inBox && (
                        r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                    )
                    setModule(rr, cc, dark)
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, n - 7)
        drawFinder(n - 7, 0)

        for (k in 8 until n - 8) {
            setModule(6, k, k % 2 == 0)
            setModule(k, 6, k % 2 == 0)
        }
        setModule(n - 8, 8, true)

        if (spec.alignment.isNotEmpty()) {
            val pos = spec.alignment
            for (ar in pos) {
                for (ac in pos) {
                    if ((ar < 9 && ac < 9) || (ar < 9 && ac > n - 10) || (ar > n - 10 && ac < 9)) continue
                    for (r in -2..2) {
                        for (c in -2..2) {
                            val dark = kotlin.math.abs(r) == 2 || kotlin.math.abs(c) == 2 || (r == 0 && c == 0)
                            setModule(ar + r, ac + c, dark)
                        }
                    }
                }
            }
        }

        // Reserve format info cells
        for (k in 0..8) {
            if (!reserved[8][k]) reserved[8][k] = true
            if (!reserved[k][8]) reserved[k][8] = true
        }
        for (k in 0..7) {
            reserved[8][n - 1 - k] = true
            reserved[n - 1 - k][8] = true
        }

        // Place data bits with mask 0: (r + c) % 2 == 0
        var bitPtr = 0
        val totalBits = allBytes.size * 8
        var col = n - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (n - 1 downTo 0) else (0 until n)
            for (r in rows) {
                for (dc in 0..1) {
                    val c = col - dc
                    if (reserved[r][c]) continue
                    val rawBit = if (bitPtr < totalBits) {
                        ((allBytes[bitPtr ushr 3].toInt() and 0xFF) ushr (7 - (bitPtr and 7))) and 1 == 1
                    } else false
                    bitPtr++
                    val masked = if ((r + c) % 2 == 0) !rawBit else rawBit
                    modules[r][c] = masked
                }
            }
            upward = !upward
            col -= 2
        }

        // Format info for EC level L (01) and Mask 0 (000) -> BCH encoded & XOR 0x5412 = 0x77C4
        val formatBits = 0x77C4
        val coordsA = arrayOf(
            8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, 8 to 7, 8 to 8,
            7 to 8, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8
        )
        val coordsB = arrayOf(
            n - 1 to 8, n - 2 to 8, n - 3 to 8, n - 4 to 8, n - 5 to 8, n - 6 to 8, n - 7 to 8,
            8 to n - 8, 8 to n - 7, 8 to n - 6, 8 to n - 5, 8 to n - 4, 8 to n - 3, 8 to n - 2, 8 to n - 1
        )
        for (idx in 0 until 15) {
            val bit = ((formatBits ushr (14 - idx)) and 1) == 1
            val (ar, ac) = coordsA[idx]
            val (br, bc) = coordsB[idx]
            modules[ar][ac] = bit
            modules[br][bc] = bit
        }

        return modules
    }
}
