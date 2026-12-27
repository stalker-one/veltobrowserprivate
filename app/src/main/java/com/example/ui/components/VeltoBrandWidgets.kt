package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.BuildConfig
import com.example.R
import com.example.model.AiUiState
import com.example.model.AppUpdateState
import com.example.model.ShieldBlockCategory
import com.example.model.ShieldStatistics
import com.example.model.UpdateDownloadUiState
import com.example.ui.theme.DangerRose
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.example.ui.theme.WarningAmber
import java.util.Locale

@Composable
fun SpeedDialBrandIcon(
    url: String,
    title: String,
    badge: String,
    accentColor: Color,
    size: Dp = 44.dp
) {
    val host = remember(url) {
        try {
            Uri.parse(url).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    when {
        host == "google.com" || host.endsWith(".google.com") -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(14.dp))
            ) {
                Canvas(modifier = Modifier.size(size * 0.56f)) {
                    val stroke = this.size.minDimension * 0.22f
                    val inset = stroke / 2f
                    val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                    drawArc(
                        color = Color(0xFFEA4335),
                        startAngle = 215f,
                        sweepAngle = 105f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt)
                    )
                    drawArc(
                        color = Color(0xFFFBBC05),
                        startAngle = 145f,
                        sweepAngle = 70f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt)
                    )
                    drawArc(
                        color = Color(0xFF34A853),
                        startAngle = 45f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt)
                    )
                    drawArc(
                        color = Color(0xFF4285F4),
                        startAngle = -5f,
                        sweepAngle = 55f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt)
                    )
                    drawLine(
                        color = Color(0xFF4285F4),
                        start = Offset(this.size.width * 0.52f, this.size.height * 0.5f),
                        end = Offset(this.size.width - inset * 0.4f, this.size.height * 0.5f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Butt
                    )
                }
            }
        }
        host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFFF0000))
            ) {
                Canvas(modifier = Modifier.size(size * 0.46f)) {
                    val p = Path().apply {
                        moveTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.16f)
                        lineTo(this@Canvas.size.width * 0.86f, this@Canvas.size.height * 0.5f)
                        lineTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.84f)
                        close()
                    }
                    drawPath(p, color = Color.White)
                }
            }
        }
        host == "github.com" || host.endsWith(".github.com") -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF161B22))
            ) {
                Canvas(modifier = Modifier.size(size * 0.62f)) {
                    val cx = this.size.width / 2f
                    val cy = this.size.height * 0.54f
                    val r = this.size.minDimension * 0.36f
                    drawCircle(color = Color.White, radius = r, center = Offset(cx, cy))
                    val leftEar = Path().apply {
                        moveTo(cx - r * 0.85f, cy - r * 0.35f)
                        lineTo(cx - r * 0.72f, cy - r * 1.15f)
                        lineTo(cx - r * 0.20f, cy - r * 0.82f)
                        close()
                    }
                    val rightEar = Path().apply {
                        moveTo(cx + r * 0.85f, cy - r * 0.35f)
                        lineTo(cx + r * 0.72f, cy - r * 1.15f)
                        lineTo(cx + r * 0.20f, cy - r * 0.82f)
                        close()
                    }
                    drawPath(leftEar, color = Color.White)
                    drawPath(rightEar, color = Color.White)
                    drawOval(
                        color = Color(0xFF161B22),
                        topLeft = Offset(cx - r * 0.6f, cy - r * 0.25f),
                        size = Size(r * 1.2f, r * 0.7f)
                    )
                    drawCircle(Color.White, radius = r * 0.14f, center = Offset(cx - r * 0.24f, cy + r * 0.08f))
                    drawCircle(Color.White, radius = r * 0.14f, center = Offset(cx + r * 0.24f, cy + r * 0.08f))
                }
            }
        }
        host == "wikipedia.org" || host.endsWith(".wikipedia.org") -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFF8FAFC))
                    .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = "W",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = Color(0xFF0F172A)
                )
            }
        }
        host == "reddit.com" || host.endsWith(".reddit.com") -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFFF4500))
            ) {
                Canvas(modifier = Modifier.size(size * 0.6f)) {
                    val cx = this.size.width / 2f
                    val cy = this.size.height * 0.58f
                    val rx = this.size.width * 0.42f
                    val ry = this.size.height * 0.30f
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(cx - rx, cy - ry),
                        size = Size(rx * 2, ry * 2)
                    )
                    drawCircle(Color(0xFFFF4500), radius = 3.dp.toPx(), center = Offset(cx - rx * 0.38f, cy - ry * 0.08f))
                    drawCircle(Color(0xFFFF4500), radius = 3.dp.toPx(), center = Offset(cx + rx * 0.38f, cy - ry * 0.08f))
                    drawLine(
                        color = Color.White,
                        start = Offset(cx, cy - ry),
                        end = Offset(cx + rx * 0.4f, this.size.height * 0.14f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(Color.White, radius = 2.6.dp.toPx(), center = Offset(cx + rx * 0.48f, this.size.height * 0.14f))
                }
            }
        }
        host == "stackoverflow.com" || host.endsWith(".stackoverflow.com") -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2B2D30))
            ) {
                Canvas(modifier = Modifier.size(size * 0.56f)) {
                    val stroke = 2.5.dp.toPx()
                    val orange = Color(0xFFF48024)
                    drawRect(
                        color = Color(0xFFBCBBBB),
                        topLeft = Offset(this.size.width * 0.15f, this.size.height * 0.62f),
                        size = Size(this.size.width * 0.7f, this.size.height * 0.26f),
                        style = Stroke(stroke)
                    )
                    drawLine(orange, Offset(this.size.width * 0.28f, this.size.height * 0.68f), Offset(this.size.width * 0.72f, this.size.height * 0.68f), stroke)
                    drawLine(orange, Offset(this.size.width * 0.30f, this.size.height * 0.50f), Offset(this.size.width * 0.74f, this.size.height * 0.56f), stroke)
                    drawLine(orange, Offset(this.size.width * 0.36f, this.size.height * 0.32f), Offset(this.size.width * 0.76f, this.size.height * 0.44f), stroke)
                }
            }
        }
        host == "x.com" || host == "twitter.com" -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF090D16))
            ) {
                Text(
                    text = "𝕏",
                    fontSize = 21.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        host == "instagram.com" || host.endsWith(".instagram.com") -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
                        )
                    )
            ) {
                Canvas(modifier = Modifier.size(size * 0.54f)) {
                    drawRoundRect(
                        color = Color.White,
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(2.2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = this.size.minDimension * 0.22f,
                        style = Stroke(2.2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 1.8.dp.toPx(),
                        center = Offset(this.size.width * 0.76f, this.size.height * 0.24f)
                    )
                }
            }
        }
        host.isNotBlank() -> {
            val context = LocalContext.current
            val faviconUrl = "https://www.google.com/s2/favicons?domain=$host&sz=128"
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.14f))
                    .border(1.dp, accentColor.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            ) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(faviconUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "$title icon",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(size * 0.62f)
                        .clip(RoundedCornerShape(8.dp)),
                    loading = {
                        Text(
                            text = badge.ifBlank { title.take(2).uppercase() },
                            style = MaterialTheme.typography.titleSmall,
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    error = {
                        Text(
                            text = badge.ifBlank { title.take(2).uppercase() },
                            style = MaterialTheme.typography.titleSmall,
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }
        }
        else -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.16f))
            ) {
                Text(
                    text = badge.ifBlank { title.take(2).uppercase() },
                    style = MaterialTheme.typography.titleSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun VeltoCompassLogo(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    isIncognito: Boolean = false
) {
    val startColor = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary
    val endColor = if (isIncognito) Color(0xFF6366F1) else MaterialTheme.colorScheme.secondary

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) * 0.44f

        val gradient = Brush.linearGradient(
            colors = listOf(startColor, endColor),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )

        drawCircle(
            brush = gradient,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = minOf(w, h) * 0.12f, cap = StrokeCap.Round)
        )

        val needlePathNorth = Path().apply {
            moveTo(cx + radius * 0.42f, cy - radius * 0.42f)
            lineTo(cx - radius * 0.14f, cy - radius * 0.14f)
            lineTo(cx + radius * 0.14f, cy + radius * 0.14f)
            close()
        }
        drawPath(path = needlePathNorth, brush = gradient)

        val needlePathSouth = Path().apply {
            moveTo(cx - radius * 0.42f, cy + radius * 0.42f)
            lineTo(cx - radius * 0.14f, cy - radius * 0.14f)
            lineTo(cx + radius * 0.14f, cy + radius * 0.14f)
            close()
        }
        drawPath(
            path = needlePathSouth,
            color = endColor.copy(alpha = 0.45f)
        )

        drawCircle(
            color = Color.White,
            radius = minOf(w, h) * 0.08f,
            center = Offset(cx, cy)
        )
    }
}

@Composable
fun VeltoToastBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
            shadowElevation = 8.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .clickable { onDismiss() }
                .testTag("velto_toast_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = ShieldEmerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddBookmarkDialog(
    initialTitle: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String, folder: String) -> Unit
) {
    var title by rememberSaveable(initialTitle) { mutableStateOf(initialTitle) }
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    val folders = listOf("Bookmarks Bar", "Development", "Reading List", "Work & Design")
    var selectedFolder by rememberSaveable { mutableStateOf(folders.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Add Bookmark", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bookmark_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bookmark_url_input")
                )
                Text(
                    text = "Folder",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    folders.forEach { folder ->
                        FilterChip(
                            selected = selectedFolder == folder,
                            onClick = { selectedFolder = folder },
                            label = { Text(folder, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, url, selectedFolder) },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("save_bookmark_button")
            ) {
                Text("Save Bookmark")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClearBrowsingDataDialog(
    onDismiss: () -> Unit,
    onConfirm: (history: Boolean, cookies: Boolean, cache: Boolean, downloads: Boolean, cutoffMs: Long?) -> Unit
) {
    var clearHistory by rememberSaveable { mutableStateOf(true) }
    var clearCookies by rememberSaveable { mutableStateOf(true) }
    var clearCache by rememberSaveable { mutableStateOf(true) }
    var clearDownloads by rememberSaveable { mutableStateOf(false) }
    var selectedRangeIndex by rememberSaveable { mutableStateOf(3) }

    val ranges = listOf(
        "Last Hour" to 3_600_000L,
        "Last 24h" to 86_400_000L,
        "Last 7 Days" to 7L * 86_400_000L,
        "All Time" to null
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = null,
                tint = DangerRose
            )
        },
        title = { Text("Clear Browsing Data", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Time Range:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ranges.forEachIndexed { idx, (label, _) ->
                        FilterChip(
                            selected = selectedRangeIndex == idx,
                            onClick = { selectedRangeIndex = idx },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text(
                    text = "Choose which browsing records to remove:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ClearCheckRow("Browsing History (Synced)", clearHistory) { clearHistory = it }
                ClearCheckRow("Cookies & Site Data", clearCookies) { clearCookies = it }
                ClearCheckRow("Cached Images & Files", clearCache) { clearCache = it }
                ClearCheckRow("Completed Download Records", clearDownloads) { clearDownloads = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val windowMs = ranges.getOrNull(selectedRangeIndex)?.second
                    val cutoff = windowMs?.let { System.currentTimeMillis() - it }
                    onConfirm(clearHistory, clearCookies, clearCache, clearDownloads, cutoff)
                },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRose),
                modifier = Modifier.testTag("confirm_clear_data_button")
            ) {
                Text("Clear Data")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ClearCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VeltoAiSheet(
    promptLabel: String,
    aiUiState: AiUiState,
    currentUrl: String,
    appCheckModeLabel: String = "",
    onDismiss: () -> Unit,
    onAskPrompt: (String) -> Unit,
    onSummarizePage: () -> Unit,
    onAnalyzePageLocally: () -> Unit = {},
    onRetryCloudAi: () -> Unit = {},
    onLookupLiveWeb: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var followUpInput by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        )
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "Velto AI",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Velto AI Assistant",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = promptLabel.ifBlank { "Context: $currentUrl" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close Velto AI")
                }
            }

            Spacer(Modifier.height(14.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onSummarizePage,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("Summarize Page (AI)", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onAnalyzePageLocally,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("velto_ai_local_brief_btn")
                ) {
                    Text("On-Device Brief", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onLookupLiveWeb,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("velto_ai_web_lookup_btn")
                ) {
                    Text("Web Lookup", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { onAskPrompt("Explain how Velto Shield stops YouTube ads and tracker fingerprinting") },
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("Privacy Check", style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 320.dp)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(16.dp)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when (aiUiState) {
                        is AiUiState.Idle -> {
                            Text(
                                text = "Ask Velto AI anything or tap \"Summarize Current Page\" for an instant Gemini-powered brief.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is AiUiState.Loading -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "Velto AI is thinking...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        is AiUiState.Streaming -> {
                            Text(
                                text = aiUiState.text,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        is AiUiState.Success -> {
                            Text(
                                text = aiUiState.text,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        is AiUiState.Error -> {
                            val isAppCheckErr = aiUiState.message.contains("app check", ignoreCase = true) ||
                                aiUiState.message.contains("token is invalid", ignoreCase = true)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = null,
                                        tint = DangerRose,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = aiUiState.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = DangerRose
                                        )
                                        if (isAppCheckErr && appCheckModeLabel.isNotBlank()) {
                                            Text(
                                                text = "Provider: $appCheckModeLabel · No API key needed",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onRetryCloudAi,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("velto_ai_retry_cloud_btn")
                                    ) {
                                        Text("Retry Cloud AI")
                                    }
                                    OutlinedButton(
                                        onClick = onLookupLiveWeb,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("velto_ai_live_web_btn")
                                    ) {
                                        Text("Live Web Answer (No Token)")
                                    }
                                    OutlinedButton(
                                        onClick = onAnalyzePageLocally,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("velto_ai_offline_brief_btn")
                                    ) {
                                        Text("Read Current Page On-Device (Offline)")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = followUpInput,
                    onValueChange = { followUpInput = it },
                    placeholder = { Text("Ask Velto AI a question...") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("velto_ai_input")
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (followUpInput.isNotBlank()) {
                            val q = followUpInput
                            followUpInput = ""
                            onAskPrompt(q)
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        )
                        .testTag("velto_ai_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send to Velto AI",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
fun VeltoUpdateModalDialog(
    appUpdateState: AppUpdateState,
    downloadState: UpdateDownloadUiState,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
    onDownloadUpdate: (apkUrl: String, fileName: String) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onResolveSignatureConflict: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (downloadState !is UpdateDownloadUiState.Downloading) {
                onDismiss()
            }
        },
        modifier = Modifier.testTag("velto_update_modal"),
        icon = {
            VeltoCompassLogo(size = 42.dp)
        },
        title = {
            Text(
                text = when {
                    downloadState is UpdateDownloadUiState.Ready -> "Update Ready to Install"
                    downloadState is UpdateDownloadUiState.SignatureConflict -> "Signing Key Differs"
                    downloadState is UpdateDownloadUiState.Downloading -> "Downloading Velto Update"
                    appUpdateState is AppUpdateState.Ready && appUpdateState.info.isUpdateAvailable ->
                        "Update Available · ${appUpdateState.info.tagName}"
                    appUpdateState is AppUpdateState.Ready ->
                        "Velto-Browser is Up to Date"
                    appUpdateState is AppUpdateState.Error ->
                        "Update Check Failed"
                    else -> "Checking for Updates"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Installed: v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (appUpdateState is AppUpdateState.Ready) {
                            Text(
                                text = "Latest: ${appUpdateState.info.tagName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (appUpdateState.info.isUpdateAvailable) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    ShieldEmerald
                                }
                            )
                        }
                    }
                }

                when (appUpdateState) {
                    is AppUpdateState.Idle, is AppUpdateState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Checking latest Velto-Browser release in-app...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is AppUpdateState.Ready -> {
                        val info = appUpdateState.info
                        val sizeText = info.apkSizeMb?.let {
                            String.format(Locale.US, "%.1f MB", it)
                        } ?: "APK Package"
                        Text(
                            text = "${info.apkFileName} · $sizeText${if (info.publishedDate.isNotBlank()) " · ${info.publishedDate}" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (info.releaseNotes.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 170.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(
                                        text = "WHAT'S NEW",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = info.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    is AppUpdateState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WarningAmber.copy(alpha = 0.12f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = WarningAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = appUpdateState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                when (downloadState) {
                    is UpdateDownloadUiState.Idle -> Unit
                    is UpdateDownloadUiState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (downloadState.totalMb > 0f) {
                                LinearProgressIndicator(
                                    progress = { downloadState.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val mbText = if (downloadState.totalMb > 0f) {
                                    String.format(
                                        Locale.US,
                                        "%.1f / %.1f MB (%d%%)",
                                        downloadState.downloadedMb,
                                        downloadState.totalMb,
                                        (downloadState.progress * 100).toInt()
                                    )
                                } else {
                                    String.format(Locale.US, "%.1f MB downloaded", downloadState.downloadedMb)
                                }
                                Text(
                                    text = mbText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = downloadState.speedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    is UpdateDownloadUiState.Ready -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ShieldEmerald.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ShieldEmerald.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${downloadState.fileName} downloaded inside Velto-Browser. Tap Install Update to finish.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    is UpdateDownloadUiState.SignatureConflict -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WarningAmber.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = WarningAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = downloadState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    is UpdateDownloadUiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DangerRose.copy(alpha = 0.12f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DangerRose.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = DangerRose,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = downloadState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DangerRose
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                downloadState is UpdateDownloadUiState.Ready -> {
                    Button(
                        onClick = onInstallUpdate,
                        modifier = Modifier.testTag("update_modal_install_button")
                    ) {
                        Icon(Icons.Filled.SystemUpdate, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Install Update")
                    }
                }
                downloadState is UpdateDownloadUiState.SignatureConflict -> {
                    Button(
                        onClick = onResolveSignatureConflict,
                        modifier = Modifier.testTag("update_modal_replace_conflict_button")
                    ) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (downloadState.savedPathLabel != null) "Uninstall Old Build"
                            else "Save to Downloads & Replace"
                        )
                    }
                }
                downloadState is UpdateDownloadUiState.Downloading -> {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.testTag("update_modal_cancel_download_button")
                    ) {
                        Text("Cancel Download")
                    }
                }
                appUpdateState is AppUpdateState.Ready && appUpdateState.info.apkDownloadUrl != null -> {
                    val info = appUpdateState.info
                    Button(
                        onClick = { onDownloadUpdate(info.apkDownloadUrl, info.apkFileName) },
                        modifier = Modifier.testTag("update_modal_download_button")
                    ) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (info.isUpdateAvailable) "Download Update" else "Re-download Update")
                    }
                }
                appUpdateState is AppUpdateState.Error -> {
                    Button(
                        onClick = onCheckAgain,
                        modifier = Modifier.testTag("update_modal_retry_button")
                    ) {
                        Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Check")
                    }
                }
                else -> {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("update_modal_close_button")
                    ) {
                        Text("OK")
                    }
                }
            }
        },
        dismissButton = {
            if (downloadState !is UpdateDownloadUiState.Downloading) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_modal_dismiss_button")
                ) {
                    Text(
                        if (appUpdateState is AppUpdateState.Ready && appUpdateState.info.isUpdateAvailable) {
                            "Later"
                        } else {
                            "Close"
                        }
                    )
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VeltoShieldDashboardSheet(
    shieldStats: ShieldStatistics,
    adBlockerEnabled: Boolean,
    trackerShieldEnabled: Boolean,
    httpsOnlyEnabled: Boolean,
    onToggleAdBlocker: () -> Unit,
    onToggleTrackerShield: () -> Unit,
    onToggleHttpsOnly: () -> Unit,
    onResetStats: () -> Unit,
    onOpenPrivacySettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isShieldActive = adBlockerEnabled || trackerShieldEnabled
    val total = shieldStats.totalBlocked
    val displayShare = if (total > 0) shieldStats.adsBlocked.toFloat() / total.toFloat() else 0f
    val ytShare = if (total > 0) shieldStats.youtubeAdsBlocked.toFloat() / total.toFloat() else 0f
    val trackerShare = if (total > 0) shieldStats.trackersBlocked.toFloat() / total.toFloat() else 0f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("velto_shield_dashboard_sheet")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isShieldActive) ShieldEmerald.copy(alpha = 0.16f)
                            else WarningAmber.copy(alpha = 0.16f)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = stringResource(R.string.velto_shield_title),
                        tint = if (isShieldActive) ShieldEmerald else WarningAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.velto_shield_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = (if (isShieldActive) ShieldEmerald else WarningAmber).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (isShieldActive) "Active" else "Paused",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isShieldActive) ShieldEmerald else WarningAmber,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.velto_shield_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("shield_dashboard_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close Shield Dashboard")
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ShieldMetricCard(
                    label = stringResource(R.string.velto_shield_total_blocked),
                    value = total.toString(),
                    accent = ShieldEmerald,
                    modifier = Modifier.weight(1f)
                )
                ShieldMetricCard(
                    label = stringResource(R.string.velto_shield_saved_data),
                    value = shieldStats.formattedSavedData(),
                    accent = VeltoCyan,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ShieldMetricCard(
                    label = stringResource(R.string.velto_shield_youtube_ads),
                    value = shieldStats.youtubeAdsBlocked.toString(),
                    accent = DangerRose,
                    modifier = Modifier.weight(1f)
                )
                ShieldMetricCard(
                    label = "${stringResource(R.string.velto_shield_display_ads)} & ${stringResource(R.string.velto_shield_trackers)}",
                    value = "${shieldStats.adsBlocked} · ${shieldStats.trackersBlocked}",
                    accent = VeltoBlue,
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = "Blocked Traffic Breakdown",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (total <= 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            )
                        } else {
                            if (displayShare > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(displayShare)
                                        .fillMaxHeight()
                                        .background(VeltoBlue)
                                )
                            }
                            if (ytShare > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(ytShare)
                                        .fillMaxHeight()
                                        .background(DangerRose)
                                )
                            }
                            if (trackerShare > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(trackerShare)
                                        .fillMaxHeight()
                                        .background(ShieldEmerald)
                                )
                            }
                        }
                    }

                    ShieldBreakdownRow(
                        color = VeltoBlue,
                        label = stringResource(R.string.velto_shield_display_ads),
                        count = shieldStats.adsBlocked,
                        total = total
                    )
                    ShieldBreakdownRow(
                        color = DangerRose,
                        label = stringResource(R.string.velto_shield_youtube_ads),
                        count = shieldStats.youtubeAdsBlocked,
                        total = total
                    )
                    ShieldBreakdownRow(
                        color = ShieldEmerald,
                        label = stringResource(R.string.velto_shield_trackers),
                        count = shieldStats.trackersBlocked,
                        total = total
                    )
                }
            }

            val protectionScore = when {
                adBlockerEnabled && trackerShieldEnabled && httpsOnlyEnabled -> 99
                adBlockerEnabled && trackerShieldEnabled -> 88
                adBlockerEnabled || trackerShieldEnabled || httpsOnlyEnabled -> 64
                else -> 32
            }
            val estLatencySavedSec = String.format(Locale.US, "%.1f", total * 0.14)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shield_security_insights_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Security & Speed Insights",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ShieldEmerald.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Score $protectionScore%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ShieldEmerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = "• Estimated ~${estLatencySavedSec}s of ad-script & tracker load latency eliminated",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "• Active posture: ${if (adBlockerEnabled) "AdBlock ON" else "AdBlock OFF"} · ${if (trackerShieldEnabled) "Tracker Shield ON" else "Trackers OFF"} · ${if (httpsOnlyEnabled) "HTTPS-Only ON" else "HTTP Allowed"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "• Tracked threat hosts mitigated: ${shieldStats.topDomains.size} distinct domains",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    ShieldToggleRow(
                        title = "Velto Ad-Blocker",
                        subtitle = "Display ads & YouTube video ad filtering",
                        checked = adBlockerEnabled,
                        onToggle = onToggleAdBlocker,
                        testTag = "shield_toggle_adblock"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    ShieldToggleRow(
                        title = "Tracker & Fingerprint Shield",
                        subtitle = "Analytics & cross-site tracking prevention",
                        checked = trackerShieldEnabled,
                        onToggle = onToggleTrackerShield,
                        testTag = "shield_toggle_tracker"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    ShieldToggleRow(
                        title = "HTTPS-Only Mode",
                        subtitle = "Upgrade plain HTTP navigations automatically",
                        checked = httpsOnlyEnabled,
                        onToggle = onToggleHttpsOnly,
                        testTag = "shield_toggle_https"
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.velto_shield_top_domains),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (shieldStats.topDomains.isEmpty()) {
                        Text(
                            text = "No blocked domains recorded yet. Browse websites or YouTube to watch live protection metrics populate here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        shieldStats.topDomains.take(8).forEachIndexed { idx, domainStat ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            }
                            val catColor = when (domainStat.category) {
                                ShieldBlockCategory.YOUTUBE_AD -> DangerRose
                                ShieldBlockCategory.AD -> VeltoBlue
                                ShieldBlockCategory.TRACKER -> ShieldEmerald
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = domainStat.domain,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${domainStat.category.label} · ${ShieldStatistics.formatShieldBytes(domainStat.savedBytes)} saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = catColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "${domainStat.count}×",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = catColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onResetStats,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("shield_reset_stats_button")
                ) {
                    Icon(Icons.Filled.DeleteOutline, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.velto_shield_reset_stats), maxLines = 1)
                }
                Button(
                    onClick = onOpenPrivacySettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("shield_privacy_settings_button")
                ) {
                    Text("Privacy Settings", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ShieldMetricCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ShieldBreakdownRow(
    color: Color,
    label: String,
    count: Int,
    total: Int
) {
    val pct = if (total > 0) ((count * 100f) / total).toInt() else 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$count ($pct%)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ShieldToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 6.dp)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() }
        )
    }
}


