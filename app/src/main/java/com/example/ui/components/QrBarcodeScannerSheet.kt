package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScannedBarcodeResult(
    val rawValue: String,
    val formatLabel: String,
    val isNavigableUrl: Boolean,
    val targetInput: String
)

internal fun classifyScannedBarcode(rawValue: String, format: Int): ScannedBarcodeResult {
    val trimmed = rawValue.trim()
    val formatLabel = when (format) {
        Barcode.FORMAT_QR_CODE -> "QR Code"
        Barcode.FORMAT_EAN_13 -> "EAN-13 Barcode"
        Barcode.FORMAT_EAN_8 -> "EAN-8 Barcode"
        Barcode.FORMAT_UPC_A -> "UPC-A Barcode"
        Barcode.FORMAT_UPC_E -> "UPC-E Barcode"
        Barcode.FORMAT_CODE_128 -> "Code 128 Barcode"
        Barcode.FORMAT_CODE_39 -> "Code 39 Barcode"
        Barcode.FORMAT_CODE_93 -> "Code 93 Barcode"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_AZTEC -> "Aztec Code"
        Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
        Barcode.FORMAT_ITF -> "ITF Barcode"
        Barcode.FORMAT_CODABAR -> "Codabar"
        else -> "Barcode"
    }
    val hasScheme = trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("velto://", ignoreCase = true)
    val bareDomainRegex = Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$")
    val isUrl = hasScheme || (!trimmed.contains(' ') && bareDomainRegex.matches(trimmed))
    val target = if (hasScheme || !isUrl) trimmed else "https://$trimmed"
    return ScannedBarcodeResult(
        rawValue = trimmed,
        formatLabel = if (isUrl && format == Barcode.FORMAT_QR_CODE) "QR Link" else formatLabel,
        isNavigableUrl = isUrl,
        targetInput = target
    )
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun QrBarcodeScannerDialog(
    onDismiss: () -> Unit,
    onNavigateOrSearch: (String) -> Unit,
    onCopyCode: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraUnavailableMessage by remember { mutableStateOf<String?>(null) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var detectedResult by remember { mutableStateOf<ScannedBarcodeResult?>(null) }
    var showManualEntry by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var permissionRequestedOnce by remember { mutableStateOf(false) }

    val barcodeOptions = remember {
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            statusNotice = "Camera access denied. Use Scan Image or grant permission to scan live."
        } else {
            statusNotice = null
            cameraUnavailableMessage = null
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        statusNotice = "Scanning selected image..."
        scope.launch {
            val imageResult = withContext(Dispatchers.IO) {
                runCatching { InputImage.fromFilePath(context, uri) }
            }
            imageResult.onSuccess { img ->
                val imgScanner = BarcodeScanning.getClient(barcodeOptions)
                imgScanner.process(img)
                    .addOnSuccessListener { barcodes ->
                        val hit = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                        if (hit != null && !hit.rawValue.isNullOrBlank()) {
                            detectedResult = classifyScannedBarcode(hit.rawValue!!, hit.format)
                            statusNotice = null
                        } else {
                            statusNotice = "No QR code or barcode detected in that image."
                        }
                        imgScanner.close()
                    }
                    .addOnFailureListener { e ->
                        statusNotice = e.message ?: "Could not scan image."
                        imgScanner.close()
                    }
            }.onFailure { e ->
                statusNotice = e.message ?: "Failed to read selected image."
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequestedOnce) {
            permissionRequestedOnce = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(boundCamera, torchEnabled) {
        runCatching {
            boundCamera?.cameraControl?.enableTorch(torchEnabled)
        }
    }

    val beamTransition = rememberInfiniteTransition(label = "qr_scan_beam")
    val beamProgress by beamTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beam_y"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B14))
                .testTag("qr_barcode_scanner_dialog")
        ) {
            // Live CameraX Preview + ML Kit ImageAnalysis
            if (hasCameraPermission && cameraUnavailableMessage == null) {
                val previewView = remember {
                    PreviewView(context).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                }

                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                DisposableEffect(hasCameraPermission, useFrontCamera, detectedResult == null) {
                    val executor = Executors.newSingleThreadExecutor()
                    val scanner = BarcodeScanning.getClient(barcodeOptions)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    var cameraProvider: ProcessCameraProvider? = null
                    var disposed = false

                    cameraProviderFuture.addListener(
                        {
                            if (disposed) return@addListener
                            try {
                                val provider = cameraProviderFuture.get()
                                cameraProvider = provider
                                val selector = if (useFrontCamera && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                }
                                if (!provider.hasCamera(selector)) {
                                    cameraUnavailableMessage = "No camera hardware available on this device. You can still scan an image or enter a code below."
                                    return@addListener
                                }

                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                analysis.setAnalyzer(executor) { imageProxy ->
                                    val mediaImage = imageProxy.image
                                    if (mediaImage == null || detectedResult != null) {
                                        imageProxy.close()
                                        return@setAnalyzer
                                    }
                                    val inputImage = InputImage.fromMediaImage(
                                        mediaImage,
                                        imageProxy.imageInfo.rotationDegrees
                                    )
                                    scanner.process(inputImage)
                                        .addOnSuccessListener { barcodes ->
                                            val first = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                                            val raw = first?.rawValue
                                            if (first != null && !raw.isNullOrBlank() && detectedResult == null) {
                                                detectedResult = classifyScannedBarcode(raw, first.format)
                                            }
                                        }
                                        .addOnCompleteListener {
                                            imageProxy.close()
                                        }
                                }

                                provider.unbindAll()
                                boundCamera = provider.bindToLifecycle(
                                    lifecycleOwner,
                                    selector,
                                    preview,
                                    analysis
                                )
                            } catch (e: Exception) {
                                cameraUnavailableMessage = e.localizedMessage
                                    ?: "Unable to start camera preview. Use Scan Image below."
                            }
                        },
                        ContextCompat.getMainExecutor(context)
                    )

                    onDispose {
                        disposed = true
                        boundCamera = null
                        runCatching { cameraProvider?.unbindAll() }
                        runCatching { scanner.close() }
                        runCatching { executor.shutdown() }
                    }
                }
            }

            // Scanner Dimmed Overlay + Glowing Reticle
            if (hasCameraPermission && cameraUnavailableMessage == null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                ) {
                    drawRect(Color.Black.copy(alpha = 0.56f))
                    val boxSize = minOf(size.width, size.height) * 0.66f
                    val left = (size.width - boxSize) / 2f
                    val top = (size.height - boxSize) * 0.44f
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(left, top),
                        size = Size(boxSize, boxSize),
                        cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                        blendMode = BlendMode.Clear
                    )

                    val cornerLen = 30.dp.toPx()
                    val strokeW = 4.dp.toPx()
                    val accent = VeltoCyan
                    // Top-left
                    drawLine(accent, Offset(left, top + cornerLen), Offset(left, top), strokeW, StrokeCap.Round)
                    drawLine(accent, Offset(left, top), Offset(left + cornerLen, top), strokeW, StrokeCap.Round)
                    // Top-right
                    drawLine(accent, Offset(left + boxSize - cornerLen, top), Offset(left + boxSize, top), strokeW, StrokeCap.Round)
                    drawLine(accent, Offset(left + boxSize, top), Offset(left + boxSize, top + cornerLen), strokeW, StrokeCap.Round)
                    // Bottom-left
                    drawLine(accent, Offset(left, top + boxSize - cornerLen), Offset(left, top + boxSize), strokeW, StrokeCap.Round)
                    drawLine(accent, Offset(left, top + boxSize), Offset(left + cornerLen, top + boxSize), strokeW, StrokeCap.Round)
                    // Bottom-right
                    drawLine(accent, Offset(left + boxSize - cornerLen, top + boxSize), Offset(left + boxSize, top + boxSize), strokeW, StrokeCap.Round)
                    drawLine(accent, Offset(left + boxSize, top + boxSize - cornerLen), Offset(left + boxSize, top + boxSize), strokeW, StrokeCap.Round)

                    if (detectedResult == null) {
                        val beamY = top + (boxSize * beamProgress)
                        drawLine(
                            brush = Brush.horizontalGradient(
                                listOf(Color.Transparent, VeltoCyan, ShieldEmerald, Color.Transparent),
                                startX = left + 12f,
                                endX = left + boxSize - 12f
                            ),
                            start = Offset(left + 14.dp.toPx(), beamY),
                            end = Offset(left + boxSize - 14.dp.toPx(), beamY),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            } else {
                // Permission Denied or No Hardware Camera State
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(VeltoBlue.copy(alpha = 0.2f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = "QR & Barcode Scanner",
                            tint = VeltoCyan,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (!hasCameraPermission) "Camera Access Required" else "Camera Unavailable",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = cameraUnavailableMessage
                            ?: "Allow camera permission to scan QR codes and product barcodes live, or scan an image from your gallery.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Spacer(Modifier.height(18.dp))
                    if (!hasCameraPermission) {
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.testTag("qr_grant_camera_button")
                        ) {
                            Text("Enable Camera Scanner")
                        }
                    }
                }
            }

            // Top Chrome Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close scanner", tint = Color.White)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.qr_scanner_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.qr_scanner_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasCameraPermission && cameraUnavailableMessage == null) {
                    Surface(
                        shape = CircleShape,
                        color = if (torchEnabled) VeltoCyan.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.55f)
                    ) {
                        IconButton(
                            onClick = { torchEnabled = !torchEnabled },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("qr_torch_button")
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = if (torchEnabled) "Turn off flashlight" else "Turn on flashlight",
                                tint = if (torchEnabled) VeltoCyan else Color.White
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f)
                    ) {
                        IconButton(
                            onClick = {
                                torchEnabled = false
                                useFrontCamera = !useFrontCamera
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("qr_flip_camera_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cameraswitch,
                                contentDescription = "Switch camera",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Bottom Action Dock & Detected Payload Card
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                statusNotice?.let { notice ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = notice,
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = showManualEntry) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "Paste or enter barcode / QR payload",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = manualInput,
                                    onValueChange = { manualInput = it },
                                    placeholder = { Text("URL, EAN/UPC barcode, or text") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            if (manualInput.isNotBlank()) {
                                                detectedResult = classifyScannedBarcode(manualInput, Barcode.FORMAT_QR_CODE)
                                                showManualEntry = false
                                            }
                                        }
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("qr_manual_input")
                                )
                                Button(
                                    onClick = {
                                        if (manualInput.isNotBlank()) {
                                            detectedResult = classifyScannedBarcode(manualInput, Barcode.FORMAT_QR_CODE)
                                            showManualEntry = false
                                        }
                                    }
                                ) {
                                    Text("Decode")
                                }
                            }
                        }
                    }
                }

                detectedResult?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ShieldEmerald.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                            .testTag("qr_detected_result_card")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ShieldEmerald.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = res.formatLabel,
                                        color = ShieldEmerald,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { detectedResult = null },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Scan again")
                                }
                            }
                            Text(
                                text = res.rawValue,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = { onNavigateOrSearch(res.targetInput) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("qr_open_detected_button")
                                ) {
                                    Icon(
                                        imageVector = if (res.isNavigableUrl) Icons.AutoMirrored.Filled.OpenInNew else Icons.Filled.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (res.isNavigableUrl) stringResource(R.string.qr_scanner_open_url)
                                        else stringResource(R.string.qr_scanner_search_web)
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(res.rawValue))
                                        onCopyCode(res.rawValue)
                                    },
                                    modifier = Modifier.testTag("qr_copy_detected_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy")
                                }
                            }
                        }
                    }
                }

                // Bottom Quick Tools Row (Photo Picker Image Scan + Manual/Paste)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_scan_image_button")
                    ) {
                        Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.qr_scanner_scan_image))
                    }
                    FilledTonalButton(
                        onClick = { showManualEntry = !showManualEntry },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_manual_toggle_button")
                    ) {
                        Icon(Icons.Filled.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Enter Code")
                    }
                }
            }
        }
    }
}
