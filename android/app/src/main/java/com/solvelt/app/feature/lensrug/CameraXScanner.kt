package com.solvelt.app.feature.lensrug

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/**
 * 100% native Compose CameraX scanner (`CameraXViewfinder` + ML Kit Barcode & Text Recognition).
 * Overlays floating Torch, Paste Mint, and Demo Preset controls cleanly (also usable on emulators
 * without physical cameras).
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
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }

    val latestOnDetected by rememberUpdatedState(onMintDetected)
    var lastAutoMint by remember { mutableStateOf<String?>(null) }
    var lastAutoAtMs by remember { mutableLongStateOf(0L) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            cameraError = "Camera permission denied — use Demo Presets or Paste Mint below."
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("LensRug Optical Scanner", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Scan any token QR, Solana mint, or DEX screen — or test an instant preset.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onToggleExpanded(!isExpanded) }) {
                    Text(if (isExpanded) "Collapse" else "Open Scanner")
                }
            }

            if (isExpanded) {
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

                DisposableEffect(Unit) {
                    onDispose {
                        runCatching { barcodeScanner.close() }
                        runCatching { textRecognizer.close() }
                        analyzerExecutor.shutdown()
                    }
                }

                if (hasCameraPermission && cameraError == null) {
                    LaunchedEffect(lifecycleOwner, hasCameraPermission) {
                        val mainExecutor = ContextCompat.getMainExecutor(context)
                        try {
                            val cameraProvider = ProcessCameraProvider.awaitInstance(context.applicationContext)
                            val preview = Preview.Builder().build().apply {
                                setSurfaceProvider { req -> surfaceRequest = req }
                            }
                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .apply {
                                    setAnalyzer(analyzerExecutor) { imageProxy ->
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
                                                    latestOnDetected(mint, "Live CameraX Scan")
                                                }
                                            }
                                        }
                                    }
                                }

                            cameraProvider.unbindAll()
                            boundCamera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageAnalysis,
                            )
                            awaitCancellation()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            boundCamera = null
                            surfaceRequest = null
                            cameraError = e.message ?: "Camera viewfinder unavailable on this device."
                        } finally {
                            boundCamera?.cameraControl?.enableTorch(false)
                            torchEnabled = false
                            boundCamera = null
                            runCatching {
                                ProcessCameraProvider.awaitInstance(context.applicationContext).unbindAll()
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(276.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF101116)),
                ) {
                    val activeSurface = surfaceRequest
                    if (hasCameraPermission && cameraError == null && activeSurface != null) {
                        CameraXViewfinder(
                            surfaceRequest = activeSurface,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = cameraError ?: "Camera permission needed for live viewfinder",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            if (!hasCameraPermission) {
                                TextButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                    Text("Allow Camera", color = Color(0xFFCBBEFF))
                                }
                            }
                        }
                    }

                    // Crisp targeting reticle drawn directly on Compose Canvas
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val reticleSize = minOf(size.width, size.height) * 0.44f
                        val left = (size.width - reticleSize) / 2f
                        val top = (size.height - reticleSize) / 2f - 28f
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.72f),
                            topLeft = Offset(left, top),
                            size = Size(reticleSize, reticleSize),
                            cornerRadius = CornerRadius(24f, 24f),
                            style = Stroke(width = 3f),
                        )
                    }

                    // Floating quick-action overlay (Torch + Paste Mint + Demo Presets)
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(10.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.76f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val hasFlash = boundCamera?.cameraInfo?.hasFlashUnit() == true
                                OutlinedButton(
                                    onClick = {
                                        val next = !torchEnabled
                                        boundCamera?.cameraControl?.enableTorch(next)
                                        torchEnabled = next
                                    },
                                    enabled = hasFlash,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = if (torchEnabled) "Torch ON" else "Torch",
                                        color = if (hasFlash) Color.White else Color.White.copy(alpha = 0.45f),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }

                                Button(
                                    onClick = onOpenPasteDialog,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1.25f),
                                ) {
                                    Text(
                                        text = "Paste Mint / URL",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }

                            DemoPresetRow(
                                activeMint = activeMint,
                                onSelectPreset = { preset ->
                                    latestOnDetected(preset.mint, "Demo Preset · ${preset.symbol}")
                                },
                                darkSurface = true,
                            )
                        }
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
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Paste Mint / URL")
                    }
                    Button(
                        onClick = { onToggleExpanded(true) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Scan New Token")
                    }
                }
                DemoPresetRow(
                    activeMint = activeMint,
                    onSelectPreset = { preset ->
                        latestOnDetected(preset.mint, "Demo Preset · ${preset.symbol}")
                    },
                    darkSurface = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DemoPresetRow(
    activeMint: String?,
    onSelectPreset: (LensRugDemoPreset) -> Unit,
    darkSurface: Boolean,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                colors = if (darkSurface) {
                    FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        labelColor = Color.White,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    FilterChipDefaults.filterChipColors()
                },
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
