package com.solvelt.app.feature.tapsettle

import android.Manifest
import android.content.ClipboardManager
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.solvelt.app.ui.theme.SolVeltTextStyles
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private val ScannerEmerald = Color(0xFF2CE5B5)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun QrScannerSheet(
    manualUriInput: String,
    onManualUriChange: (String) -> Unit,
    onQrDetected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            cameraError = "Camera access denied. Paste a Solana Pay URI below."
        } else {
            cameraError = null
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Scan Solana Pay QR",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Center the merchant invoice inside the frame",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Close")
                }
            }

            if (hasCameraPermission && cameraError == null) {
                CameraQrPreviewBox(
                    torchEnabled = torchEnabled,
                    onTorchSupportChanged = { supported -> hasFlashUnit = supported },
                    onToggleTorch = { torchEnabled = !torchEnabled },
                    hasFlashUnit = hasFlashUnit,
                    onQrDetected = { uri ->
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onQrDetected(uri)
                    },
                    onCameraUnavailable = { msg -> cameraError = msg },
                )
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = cameraError ?: "Camera permission is needed to scan printed QR invoices.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    cameraError = null
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (hasCameraPermission) "Retry Camera" else "Allow Camera")
                            }
                        }
                    }
                }
            }

            Text(
                text = "Or paste a payment link",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = manualUriInput,
                onValueChange = onManualUriChange,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                label = { Text("Solana Pay URI") },
                placeholder = { Text("solana:G2FA…noY?amount=15.40&spl-token=…") },
                textStyle = SolVeltTextStyles.Address,
                maxLines = 3,
                trailingIcon = {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            val clipText = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                ?.trim()
                            if (!clipText.isNullOrBlank()) {
                                onManualUriChange(clipText)
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Paste")
                    }
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onQrDetected(manualUriInput.trim())
                    },
                    enabled = manualUriInput.trim().startsWith("solana:", ignoreCase = true),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1.6f)
                        .heightIn(min = 52.dp),
                ) {
                    Text("Load Invoice")
                }
            }
        }
    }
}

@Composable
private fun CameraQrPreviewBox(
    torchEnabled: Boolean,
    hasFlashUnit: Boolean,
    onTorchSupportChanged: (Boolean) -> Unit,
    onToggleTorch: () -> Unit,
    onQrDetected: (String) -> Unit,
    onCameraUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val detectedFlag = remember { AtomicBoolean(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val zxingReader = remember {
        MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(boundCamera, torchEnabled) {
        val cam = boundCamera ?: return@LaunchedEffect
        runCatching { cam.cameraControl.enableTorch(torchEnabled) }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        val mainExecutor = ContextCompat.getMainExecutor(context)

        cameraProviderFuture.addListener(
            {
                runCatching {
                    val provider = cameraProviderFuture.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(analyzerExecutor) { imageProxy ->
                                decodeQrFrame(imageProxy, zxingReader) { rawText ->
                                    if (rawText.trim().startsWith("solana:", ignoreCase = true) &&
                                        detectedFlag.compareAndSet(false, true)
                                    ) {
                                        mainExecutor.execute { onQrDetected(rawText.trim()) }
                                    }
                                }
                            }
                        }

                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    boundCamera = camera
                    onTorchSupportChanged(camera.cameraInfo.hasFlashUnit())
                }.onFailure { err ->
                    onCameraUnavailable(err.message ?: "Camera hardware unavailable on this device.")
                }
            },
            mainExecutor,
        )

        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { boundProvider?.unbindAll() }
            boundCamera = null
            analyzerExecutor.shutdown()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "qrScanBeam")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanBeamY",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(22.dp)),
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val boxSide = minOf(size.width, size.height) * 0.68f
            val left = (size.width - boxSide) / 2f
            val top = (size.height - boxSide) / 2f
            val reticleRect = Rect(left, top, left + boxSide, top + boxSide)

            val vignettePath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(
                    RoundRect(
                        rect = reticleRect,
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    ),
                )
            }
            drawPath(vignettePath, color = Color(0x94090B12))

            // Animated horizontal scan laser line inside reticle
            val beamY = top + boxSide * beamProgress
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        ScannerEmerald,
                        Color.Transparent,
                    ),
                    startX = left + 10.dp.toPx(),
                    endX = left + boxSide - 10.dp.toPx(),
                ),
                start = Offset(left + 10.dp.toPx(), beamY),
                end = Offset(left + boxSide - 10.dp.toPx(), beamY),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Four corner brackets
            val stroke = 3.5.dp.toPx()
            val arm = 24.dp.toPx()
            val brackets = listOf(
                // Top-left
                listOf(Offset(left, top + arm), Offset(left, top), Offset(left + arm, top)),
                // Top-right
                listOf(Offset(left + boxSide - arm, top), Offset(left + boxSide, top), Offset(left + boxSide, top + arm)),
                // Bottom-left
                listOf(Offset(left, top + boxSide - arm), Offset(left, top + boxSide), Offset(left + arm, top + boxSide)),
                // Bottom-right
                listOf(Offset(left + boxSide - arm, top + boxSide), Offset(left + boxSide, top + boxSide), Offset(left + boxSide, top + boxSide - arm)),
            )
            brackets.forEach { pts ->
                val cornerPath = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                }
                drawPath(
                    path = cornerPath,
                    color = ScannerEmerald,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xAA0A0D16),
            ) {
                Text(
                    text = "LIVE QR FINDER",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = ScannerEmerald,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (hasFlashUnit) {
                Surface(
                    onClick = onToggleTorch,
                    shape = CircleShape,
                    color = if (torchEnabled) ScannerEmerald else Color(0xAA0A0D16),
                    modifier = Modifier
                        .size(48.dp)
                        .semantics {
                            contentDescription = if (torchEnabled) "Turn camera flashlight off" else "Turn camera flashlight on"
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val iconTint = if (torchEnabled) Color(0xFF0A0D16) else Color.White
                        Canvas(modifier = Modifier.size(20.dp)) {
                            val bolt = Path().apply {
                                moveTo(size.width * 0.56f, size.height * 0.08f)
                                lineTo(size.width * 0.22f, size.height * 0.54f)
                                lineTo(size.width * 0.50f, size.height * 0.54f)
                                lineTo(size.width * 0.42f, size.height * 0.92f)
                                lineTo(size.width * 0.78f, size.height * 0.44f)
                                lineTo(size.width * 0.50f, size.height * 0.44f)
                                close()
                            }
                            drawPath(bolt, color = iconTint)
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.size(1.dp))
            }
        }
    }
}

private fun decodeQrFrame(
    imageProxy: ImageProxy,
    reader: MultiFormatReader,
    onResult: (String) -> Unit,
) {
    try {
        val plane = imageProxy.planes.firstOrNull() ?: return
        val width = imageProxy.width
        val height = imageProxy.height
        val rowStride = plane.rowStride
        val buffer = plane.buffer
        buffer.rewind()

        val yBytes = ByteArray(width * height)
        if (rowStride == width) {
            buffer.get(yBytes, 0, minOf(buffer.remaining(), yBytes.size))
        } else {
            val rowScratch = ByteArray(rowStride)
            for (row in 0 until height) {
                val toRead = minOf(rowStride, buffer.remaining())
                if (toRead < width) break
                buffer.get(rowScratch, 0, toRead)
                rowScratch.copyInto(yBytes, destinationOffset = row * width, startIndex = 0, endIndex = width)
            }
        }

        val source = PlanarYUVLuminanceSource(yBytes, width, height, 0, 0, width, height, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val text = runCatching { reader.decodeWithState(bitmap).text }.getOrNull()
        if (!text.isNullOrBlank()) {
            onResult(text)
        }
    } finally {
        reader.reset()
        imageProxy.close()
    }
}
