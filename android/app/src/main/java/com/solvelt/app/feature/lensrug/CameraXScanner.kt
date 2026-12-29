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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
private val LensRugHudScrim = Color(0xBF0A0D16)
private val LensRugHudBorder = Color.White.copy(alpha = 0.16f)

/**
 * 100% native Compose CameraX scanner (`PreviewView(COMPATIBLE)` + ML Kit Barcode & Text Recognition).
 * When expanded, all live controls (live pill, circular torch toggle, collapse pill, and bottom
 * Paste Mint / URL dock) live cleanly inside the rounded 276dp viewfinder frame without overlapping
 * the targeting reticle. Popular token presets are rendered separately via [PopularTokensContainer].
 */
@Suppress("UNUSED_PARAMETER")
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
    var retryNonce by remember { mutableIntStateOf(0) }

    val latestOnDetected by rememberUpdatedState(onMintDetected)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        cameraError = if (granted) {
            null
        } else {
            "Camera permission denied — use Paste Mint / URL or a popular token below."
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

    if (isExpanded && hasCameraPermission && cameraError == null) {
        LensRugLiveViewfinder(
            torchEnabled = torchEnabled,
            hasFlashUnit = hasFlashUnit,
            retryNonce = retryNonce,
            onTorchSupportChanged = { supported -> hasFlashUnit = supported },
            onToggleTorch = { torchEnabled = !torchEnabled },
            onCollapse = {
                torchEnabled = false
                onToggleExpanded(false)
            },
            onOpenPasteDialog = onOpenPasteDialog,
            onMintDetected = { mint -> latestOnDetected(mint, "Live CameraX Scan") },
            onCameraError = { msg ->
                torchEnabled = false
                hasFlashUnit = false
                cameraError = msg
            },
            modifier = modifier,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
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
                            text = "Scan any token QR, Solana mint, or DEX screen — or paste a link.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isExpanded) {
                        TextButton(
                            onClick = { onToggleExpanded(false) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Collapse")
                        }
                    }
                }

                if (isExpanded) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = cameraError ?: "Camera permission is needed for live QR & mint OCR scanning.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        cameraError = null
                                        if (hasCameraPermission) {
                                            retryNonce += 1
                                        } else {
                                            permissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(if (hasCameraPermission) "Retry Camera" else "Allow Camera", maxLines = 1)
                                }
                                Button(
                                    onClick = onOpenPasteDialog,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Paste Mint / URL", maxLines = 1)
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenPasteDialog,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Paste Mint / URL", maxLines = 1)
                        }
                        Button(
                            onClick = { onToggleExpanded(true) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Scan New Token", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LensRugLiveViewfinder(
    torchEnabled: Boolean,
    hasFlashUnit: Boolean,
    retryNonce: Int,
    onTorchSupportChanged: (Boolean) -> Unit,
    onToggleTorch: () -> Unit,
    onCollapse: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onMintDetected: (String) -> Unit,
    onCameraError: (String) -> Unit,
    modifier: Modifier = Modifier,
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

    DisposableEffect(lifecycleOwner, retryNonce) {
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

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(276.dp),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF0D0F16),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF0D0F16)),
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )

            // Vignette, corner-bracket reticle, and scan beam shifted slightly upward
            // so the bottom frosted dock never overlaps the targeting window.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val topReserve = 58.dp.toPx()
                val bottomReserve = 76.dp.toPx()
                val availableHeight = (size.height - topReserve - bottomReserve).coerceAtLeast(80.dp.toPx())
                val reticleSide = minOf(size.width * 0.62f, availableHeight * 0.90f, 134.dp.toPx())
                val left = (size.width - reticleSide) / 2f
                val bandTop = topReserve + (availableHeight - reticleSide) / 2f
                val top = (bandTop - 4.dp.toPx()).coerceAtLeast(topReserve)
                val reticleRect = Rect(left, top, left + reticleSide, top + reticleSide)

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
                drawPath(vignettePath, color = Color(0x78090B12))

                // Subtle outline around targeting window
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(left, top),
                    size = Size(reticleSide, reticleSide),
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )

                // Animated horizontal scan beam
                val beamY = top + reticleSide * beamProgress
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            LensRugEmeraldAccent.copy(alpha = 0.88f),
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
                        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }

            // Top HUD bar inside viewfinder: live pill + circular Torch toggle + compact Collapse pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = LensRugHudScrim,
                    border = BorderStroke(1.dp, LensRugHudBorder),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(LensRugEmeraldAccent),
                        )
                        Text(
                            text = "LIVE X-RAY · QR + OCR",
                            style = MaterialTheme.typography.labelSmall,
                            color = LensRugEmeraldAccent,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasFlashUnit) {
                        Surface(
                            onClick = onToggleTorch,
                            shape = CircleShape,
                            color = if (torchEnabled) LensRugEmeraldAccent else LensRugHudScrim,
                            border = BorderStroke(1.dp, LensRugHudBorder),
                            modifier = Modifier
                                .size(42.dp)
                                .semantics {
                                    contentDescription = if (torchEnabled) {
                                        "Turn camera flashlight off"
                                    } else {
                                        "Turn camera flashlight on"
                                    }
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
                    }

                    Surface(
                        onClick = onCollapse,
                        shape = CircleShape,
                        color = LensRugHudScrim,
                        border = BorderStroke(1.dp, LensRugHudBorder),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .semantics {
                                contentDescription = "Collapse scanner"
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Canvas(modifier = Modifier.size(10.dp)) {
                                val chevron = Path().apply {
                                    moveTo(size.width * 0.14f, size.height * 0.68f)
                                    lineTo(size.width * 0.50f, size.height * 0.30f)
                                    lineTo(size.width * 0.86f, size.height * 0.68f)
                                }
                                drawPath(
                                    path = chevron,
                                    color = Color.White,
                                    style = Stroke(
                                        width = 1.8.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                            }
                            Text(
                                text = "Collapse",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            // Bottom dock inside viewfinder: frosted dark pill bar with Paste Mint / URL + hint
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                shape = CircleShape,
                color = LensRugHudScrim,
                border = BorderStroke(1.dp, LensRugHudBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Align QR or mint in frame",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onOpenPasteDialog,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LensRugEmeraldAccent,
                            contentColor = Color(0xFF0A0D16),
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = "Paste Mint / URL",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Soft, rounded M3 Expressive container for instant demo / popular Solana token presets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PopularTokensContainer(
    activeMint: String?,
    onSelectPreset: (LensRugDemoPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Popular Tokens",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Instant X-Ray",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MintExtractor.DEMO_PRESETS.forEach { preset ->
                    val selected = activeMint == preset.mint
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPreset(preset) },
                        shape = RoundedCornerShape(16.dp),
                        label = {
                            Text(
                                text = "${preset.symbol} · ${preset.badge}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        },
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                        ),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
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
