package com.solvelt.app.feature.lensrug

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.solvelt.app.ui.theme.SolVeltTextStyles
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.launch

private val LensRugReticleAccent = Color(0xFF9F8CFF)
private val LensRugEmeraldAccent = Color(0xFF2CE5B5)

/**
 * 100% native Compose CameraX scanner (`PreviewView(COMPATIBLE)` + ML Kit Barcode & Text Recognition).
 * Keeps the viewfinder completely unobstructed (only a sleek corner-bracket reticle, live pill, and
 * compact corner torch toggle) and places Paste Mint and Instant Preset controls cleanly below it.
 */
@ExperimentalLayoutApi
@Composable
fun CameraXScanner(
    activeMint: String?,
    isExpanded: Boolean,
    showPasteDialog: Boolean,
    pasteInput: String,
    onToggleExpanded: (Boolean) -> Unit,
    onMintDetected: (mint: String, sourceLabel: String) -> Unit,
    onOpenPasteDialog: () -> Unit,
    onDismissPasteDialog: () -> Unit,
    onPasteInputChange: (String) -> Unit,
    onSubmitPaste: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }

    val latestOnDetected by rememberUpdatedState(onMintDetected)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        cameraError = if (granted) {
            null
        } else {
            "Camera permission denied — use Paste Mint / URL or an instant preset below."
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (showPasteDialog) {
        PasteMintDialog(
            pasteInput = pasteInput,
            onPasteInputChange = onPasteInputChange,
            onReadClipboard = {
                scope.launch {
                    val clip = clipboard.getClipEntry()?.clipData
                    val clipText = if (clip != null && clip.itemCount > 0) {
                        clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                    } else {
                        ""
                    }
                    if (clipText.isNotBlank()) {
                        onPasteInputChange(clipText)
                    }
                }
            },
            onSubmit = { onSubmitPaste(pasteInput) },
            onDismiss = onDismissPasteDialog,
        )
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "LensRug Optical Scanner",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Scan any token QR, Solana mint, or DEX screen — or test an instant preset.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { onToggleExpanded(!isExpanded) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(if (isExpanded) "Collapse" else "Open Scanner")
                }
            }

            if (isExpanded) {
                if (hasCameraPermission && cameraError == null) {
                    LensRugLiveViewfinder(
                        torchEnabled = torchEnabled,
                        hasFlashUnit = hasFlashUnit,
                        onTorchSupportChanged = { supported -> hasFlashUnit = supported },
                        onToggleTorch = { torchEnabled = !torchEnabled },
                        onMintDetected = { mint -> latestOnDetected(mint, "Live CameraX Scan") },
                        onCameraError = { msg ->
                            torchEnabled = false
                            hasFlashUnit = false
                            cameraError = msg
                        },
                    )
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = cameraError ?: "Camera permission is needed for live QR & mint OCR scanning.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            OutlinedButton(
                                onClick = {
                                    cameraError = null
                                    if (hasCameraPermission) {
                                        // Trigger recomposition to retry binding CameraX.
                                        hasCameraPermission = true
                                    } else {
                                        permissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(if (hasCameraPermission) "Retry Camera" else "Allow Camera")
                            }
                        }
                    }
                }

                // Clean action row BELOW the viewfinder — zero overlap with camera or reticle.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasCameraPermission && cameraError == null && hasFlashUnit) {
                        OutlinedButton(
                            onClick = { torchEnabled = !torchEnabled },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(0.75f)
                                .heightIn(min = 44.dp),
                        ) {
                            Text(
                                text = if (torchEnabled) "Torch ON" else "Torch",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                    Button(
                        onClick = onOpenPasteDialog,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = "Paste Mint / URL",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                // Compact bar when scanner is collapsed behind an active Conviction Card
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenPasteDialog,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        Text("Paste Mint / URL", maxLines = 1)
                    }
                    Button(
                        onClick = { onToggleExpanded(true) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        Text("Scan New Token", maxLines = 1)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Instant Forensic Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
                DemoPresetRow(
                    activeMint = activeMint,
                    onSelectPreset = { preset ->
                        latestOnDetected(preset.mint, "Demo Preset · ${preset.symbol}")
                    },
                )
            }
        }
    }
}

@Composable
private fun LensRugLiveViewfinder(
    torchEnabled: Boolean,
    hasFlashUnit: Boolean,
    onTorchSupportChanged: (Boolean) -> Unit,
    onToggleTorch: () -> Unit,
    onMintDetected: (String) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnDetected by rememberUpdatedState(onMintDetected)
    val latestOnCameraError by rememberUpdatedState(onCameraError)
    val latestOnTorchSupportChanged by rememberUpdatedState(onTorchSupportChanged)

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
    }
    val textRecognizer = remember {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    val frameCounter = remember { AtomicInteger(0) }
    val disposed = remember { AtomicBoolean(false) }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var lastAutoMint by remember { mutableStateOf<String?>(null) }
    var lastAutoAtMs by remember { mutableLongStateOf(0L) }

    // TextureView (COMPATIBLE) renders reliably inside verticalScroll + AnimatedContent + rounded clip.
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
                if (disposed.get()) return@addListener
                runCatching {
                    val provider = cameraProviderFuture.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(analyzerExecutor) { imageProxy ->
                                if (disposed.get()) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                analyzeCameraFrame(
                                    imageProxy = imageProxy,
                                    frameIndex = frameCounter.getAndIncrement(),
                                    barcodeClient = barcodeScanner,
                                    textClient = textRecognizer,
                                ) { mint ->
                                    val now = System.currentTimeMillis()
                                    if (mint != lastAutoMint || now - lastAutoAtMs > 3_500L) {
                                        lastAutoMint = mint
                                        lastAutoAtMs = now
                                        mainExecutor.execute {
                                            if (!disposed.get()) {
                                                latestOnDetected(mint)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis,
                    )
                    boundCamera = camera
                    latestOnTorchSupportChanged(camera.cameraInfo.hasFlashUnit())
                }.onFailure { err ->
                    if (!disposed.get()) {
                        latestOnCameraError(err.message ?: "Camera viewfinder unavailable on this device.")
                    }
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed.set(true)
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { boundProvider?.unbindAll() }
            boundCamera = null
            runCatching { barcodeScanner.close() }
            runCatching { textRecognizer.close() }
            analyzerExecutor.shutdown()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "lensRugScanBeam")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "lensRugBeamY",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(228.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0D0F16)),
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle vignette, corner-bracket reticle, and soft scan line centered cleanly in viewfinder
        Canvas(modifier = Modifier.fillMaxSize()) {
            val reticleSide = minOf(size.width, size.height) * 0.56f
            val left = (size.width - reticleSide) / 2f
            val top = (size.height - reticleSide) / 2f
            val reticleRect = Rect(left, top, left + reticleSide, top + reticleSide)

            val vignettePath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(
                    RoundRect(
                        rect = reticleRect,
                        cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                    ),
                )
            }
            drawPath(vignettePath, color = Color(0x78090B12))

            // Subtle outline around targeting window
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(left, top),
                size = Size(reticleSide, reticleSide),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )

            // Animated horizontal scan beam
            val beamY = top + reticleSide * beamProgress
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        LensRugEmeraldAccent.copy(alpha = 0.85f),
                        Color.Transparent,
                    ),
                    startX = left + 10.dp.toPx(),
                    endX = left + reticleSide - 10.dp.toPx(),
                ),
                start = Offset(left + 10.dp.toPx(), beamY),
                end = Offset(left + reticleSide - 10.dp.toPx(), beamY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Four corner brackets
            val stroke = 3.dp.toPx()
            val arm = 20.dp.toPx()
            val brackets = listOf(
                listOf(Offset(left, top + arm), Offset(left, top), Offset(left + arm, top)),
                listOf(Offset(left + reticleSide - arm, top), Offset(left + reticleSide, top), Offset(left + reticleSide, top + arm)),
                listOf(Offset(left, top + reticleSide - arm), Offset(left, top + reticleSide), Offset(left + arm, top + reticleSide)),
                listOf(Offset(left + reticleSide - arm, top + reticleSide), Offset(left + reticleSide, top + reticleSide), Offset(left + reticleSide, top + reticleSide - arm)),
            )
            brackets.forEach { pts ->
                val cornerPath = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                }
                drawPath(
                    path = cornerPath,
                    color = LensRugReticleAccent,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }

        // Top HUD: compact live badge + optional circular torch toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xB30A0D16),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            ) {
                Text(
                    text = "LIVE X-RAY · QR + OCR",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = LensRugEmeraldAccent,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (hasFlashUnit) {
                Surface(
                    onClick = onToggleTorch,
                    shape = CircleShape,
                    color = if (torchEnabled) LensRugEmeraldAccent else Color(0xB30A0D16),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .size(38.dp)
                        .semantics {
                            contentDescription = if (torchEnabled) "Turn camera flashlight off" else "Turn camera flashlight on"
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val iconTint = if (torchEnabled) Color(0xFF0A0D16) else Color.White
                        Canvas(modifier = Modifier.size(18.dp)) {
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

        // Minimal bottom hint pill — stays clear of the centered reticle
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp),
            shape = RoundedCornerShape(999.dp),
            color = Color(0xB30A0D16),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        ) {
            Text(
                text = "Align token QR or Solana mint inside frame",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.88f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DemoPresetRow(
    activeMint: String?,
    onSelectPreset: (LensRugDemoPreset) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MintExtractor.DEMO_PRESETS.forEach { preset ->
            val selected = activeMint == preset.mint
            FilterChip(
                selected = selected,
                onClick = { onSelectPreset(preset) },
                label = {
                    Text(
                        text = "${preset.symbol} · ${preset.badge}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}

@Composable
private fun PasteMintDialog(
    pasteInput: String,
    onPasteInputChange: (String) -> Unit,
    onReadClipboard: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste Solana Mint or Link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Supports raw mint addresses, solana:, pump.fun, dexscreener.com, geckoterminal.com, or jup.ag URLs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pasteInput,
                    onValueChange = onPasteInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Mint or URL") },
                    placeholder = { Text("Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh") },
                    textStyle = SolVeltTextStyles.Address,
                    maxLines = 3,
                )
                TextButton(onClick = onReadClipboard) {
                    Text("Paste from Clipboard")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = pasteInput.isNotBlank(),
            ) {
                Text("Inspect Token")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalGetImage::class)
private fun analyzeCameraFrame(
    imageProxy: ImageProxy,
    frameIndex: Int,
    barcodeClient: com.google.mlkit.vision.barcode.BarcodeScanner,
    textClient: com.google.mlkit.vision.text.TextRecognizer,
    onMintFound: (String) -> Unit,
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }
    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

    // Run OCR on every 5th frame and QR barcode scanning on the remaining frames so only one
    // ML Kit pipeline owns `imageProxy` per frame and always closes it safely in `onComplete`.
    if (frameIndex % 5 == 0) {
        textClient.process(inputImage)
            .addOnSuccessListener { visionText ->
                val mint = MintExtractor.extractPrimaryMint(visionText.text)
                if (mint != null) onMintFound(mint)
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    } else {
        barcodeClient.process(inputImage)
            .addOnSuccessListener { barcodes ->
                for (barcode in barcodes) {
                    val mint = MintExtractor.extractPrimaryMint(barcode.rawValue)
                    if (mint != null) {
                        onMintFound(mint)
                        break
                    }
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }
}
