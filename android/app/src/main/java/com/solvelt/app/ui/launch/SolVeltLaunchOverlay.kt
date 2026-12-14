package com.solvelt.app.ui.launch

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solvelt.app.ui.theme.SolVeltTheme
import kotlin.math.pow
import kotlinx.coroutines.delay

object LaunchAnimationSpec {
    const val SETTLE_END_MS = 80L
    const val DIP_END_MS = 240L
    const val INTERACTION_UNLOCK_MS = 450L
    const val TOTAL_DURATION_MS = 620L

    const val REST_SCALE = 1.0f
    const val DIP_MIN_SCALE = 0.76f
    const val PORTAL_MAX_SCALE = 18.0f
    const val CONTENT_INITIAL_SCALE = 0.93f
    const val RIM_GLOW_PEAK_ALPHA = 0.24f
}

@Immutable
data class LaunchAnimationFrame(
    val logoScale: Float,
    val obsidianFillAlpha: Float,
    val innerDetailsAlpha: Float,
    val borderAlpha: Float,
    val rimGlowAlpha: Float,
    val backdropAlpha: Float,
    val contentScale: Float,
    val blocksTouch: Boolean,
    val isFinished: Boolean,
)

@Immutable
data class SplashIconAnchor(
    val centerX: Float,
    val centerY: Float,
    val containerSizePx: Float,
)

private val DipEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)
private val ZoomEasing = CubicBezierEasing(0.42f, 0.0f, 0.85f, 0.25f)
private val ContentSettleEasing = CubicBezierEasing(0.18f, 0.85f, 0.22f, 1.0f)

private val ObsidianDiamondFill = Color(0xFF131624)
private val GradientViolet = Color(0xFF8B7BFF)
private val GradientUpperViolet = Color(0xFF9C8FFF)
private val GradientTeal = Color(0xFF2CE5B5)
private val CenterWaveWhite = Color(0xFFF1F4FF)

private const val SPLASH_VIEWPORT_SIZE = 288f
private const val SPLASH_CENTER = 144f

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

fun evaluateLaunchAnimationFrame(elapsedMs: Long): LaunchAnimationFrame {
    val clampedElapsed = elapsedMs.coerceIn(0L, LaunchAnimationSpec.TOTAL_DURATION_MS)
    val blocksTouch = clampedElapsed < LaunchAnimationSpec.INTERACTION_UNLOCK_MS
    val isFinished = clampedElapsed >= LaunchAnimationSpec.TOTAL_DURATION_MS

    if (clampedElapsed <= LaunchAnimationSpec.SETTLE_END_MS) {
        return LaunchAnimationFrame(
            logoScale = LaunchAnimationSpec.REST_SCALE,
            obsidianFillAlpha = 1f,
            innerDetailsAlpha = 1f,
            borderAlpha = 1f,
            rimGlowAlpha = 0f,
            backdropAlpha = 1f,
            contentScale = LaunchAnimationSpec.CONTENT_INITIAL_SCALE,
            blocksTouch = blocksTouch,
            isFinished = isFinished,
        )
    }

    if (clampedElapsed <= LaunchAnimationSpec.DIP_END_MS) {
        val dipDuration = (LaunchAnimationSpec.DIP_END_MS - LaunchAnimationSpec.SETTLE_END_MS).toFloat()
        val p = ((clampedElapsed - LaunchAnimationSpec.SETTLE_END_MS).toFloat() / dipDuration).coerceIn(0f, 1f)
        val dipEased = DipEasing.transform(p)
        return LaunchAnimationFrame(
            logoScale = lerpFloat(LaunchAnimationSpec.REST_SCALE, LaunchAnimationSpec.DIP_MIN_SCALE, dipEased),
            obsidianFillAlpha = 1f,
            innerDetailsAlpha = 1f,
            borderAlpha = 1f,
            rimGlowAlpha = LaunchAnimationSpec.RIM_GLOW_PEAK_ALPHA * dipEased,
            backdropAlpha = 1f,
            contentScale = LaunchAnimationSpec.CONTENT_INITIAL_SCALE,
            blocksTouch = blocksTouch,
            isFinished = isFinished,
        )
    }

    val zoomDuration = (LaunchAnimationSpec.TOTAL_DURATION_MS - LaunchAnimationSpec.DIP_END_MS).toFloat()
    val p = ((clampedElapsed - LaunchAnimationSpec.DIP_END_MS).toFloat() / zoomDuration).coerceIn(0f, 1f)
    val zoomEased = ZoomEasing.transform(p)
    val scaleRatio = (LaunchAnimationSpec.PORTAL_MAX_SCALE / LaunchAnimationSpec.DIP_MIN_SCALE).toDouble()
    val logoScale = if (p >= 1f) {
        LaunchAnimationSpec.PORTAL_MAX_SCALE
    } else {
        (LaunchAnimationSpec.DIP_MIN_SCALE.toDouble() * scaleRatio.pow(zoomEased.toDouble())).toFloat()
    }

    val obsidianFillAlpha = 1f - smoothstep(0.0f, 0.24f, p)
    val innerDetailsAlpha = 1f - smoothstep(0.0f, 0.30f, p)
    val borderAlpha = 1f - smoothstep(0.22f, 0.72f, p)
    val rimGlowAlpha = LaunchAnimationSpec.RIM_GLOW_PEAK_ALPHA * (1f - smoothstep(0.0f, 0.40f, p))
    val backdropAlpha = 1f - smoothstep(0.55f, 1.0f, p)
    val contentScale = lerpFloat(
        LaunchAnimationSpec.CONTENT_INITIAL_SCALE,
        1.0f,
        ContentSettleEasing.transform(p),
    )

    return LaunchAnimationFrame(
        logoScale = logoScale,
        obsidianFillAlpha = obsidianFillAlpha,
        innerDetailsAlpha = innerDetailsAlpha,
        borderAlpha = borderAlpha,
        rimGlowAlpha = rimGlowAlpha,
        backdropAlpha = backdropAlpha,
        contentScale = contentScale,
        blocksTouch = blocksTouch,
        isFinished = isFinished,
    )
}

fun isReducedMotionEnabled(context: Context): Boolean =
    try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    } catch (_: Exception) {
        false
    }

@Composable
fun SolVeltLaunchContainer(
    showLaunchOverlay: Boolean,
    startAnimation: Boolean,
    iconAnchor: SplashIconAnchor?,
    onFallbackStart: () -> Unit,
    onAnimationFinished: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!showLaunchOverlay) {
        content()
        return
    }

    val context = LocalContext.current
    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }
    val currentOnFallbackStart by rememberUpdatedState(onFallbackStart)
    val currentOnAnimationFinished by rememberUpdatedState(onAnimationFinished)

    if (reducedMotion) {
        LaunchedEffect(Unit) {
            currentOnAnimationFinished()
        }
        content()
        return
    }

    var elapsedMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(showLaunchOverlay, startAnimation) {
        if (showLaunchOverlay && !startAnimation) {
            delay(120L)
            currentOnFallbackStart()
        }
    }

    LaunchedEffect(showLaunchOverlay, startAnimation) {
        if (showLaunchOverlay && startAnimation) {
            var startNanos = -1L
            while (true) {
                val elapsed = withFrameNanos { frameTimeNanos ->
                    if (startNanos < 0L) {
                        startNanos = frameTimeNanos
                    }
                    ((frameTimeNanos - startNanos) / 1_000_000L)
                        .coerceAtMost(LaunchAnimationSpec.TOTAL_DURATION_MS)
                }
                elapsedMs = elapsed
                if (elapsed >= LaunchAnimationSpec.TOTAL_DURATION_MS) {
                    break
                }
            }
            currentOnAnimationFinished()
        }
    }

    val frame = evaluateLaunchAnimationFrame(elapsedMs)

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = frame.contentScale
                    scaleY = frame.contentScale
                },
        ) {
            content()
        }

        SolVeltLaunchOverlay(
            frame = frame,
            iconAnchor = iconAnchor,
        )
    }
}

@Composable
private fun SolVeltLaunchOverlay(
    frame: LaunchAnimationFrame,
    iconAnchor: SplashIconAnchor?,
    modifier: Modifier = Modifier,
) {
    val backdropColor = MaterialTheme.colorScheme.background
    var canvasWindowOffset by remember { mutableStateOf(Offset.Zero) }

    val diamondPath = remember {
        Path().apply {
            moveTo(144f, 96f)
            lineTo(188.8f, 144f)
            lineTo(144f, 192f)
            lineTo(99.2f, 144f)
            close()
        }
    }
    val upperRibbonPath = remember {
        Path().apply {
            moveTo(120f, 131.2f)
            lineTo(158.4f, 131.2f)
            lineTo(168f, 121.6f)
            lineTo(129.6f, 121.6f)
            close()
        }
    }
    val centerWavePath = remember {
        Path().apply {
            moveTo(116.8f, 144f)
            lineTo(161.6f, 144f)
            lineTo(171.2f, 134.4f)
            lineTo(126.4f, 134.4f)
            close()
        }
    }
    val lowerWavePath = remember {
        Path().apply {
            moveTo(120f, 156.8f)
            lineTo(168f, 156.8f)
            lineTo(158.4f, 166.4f)
            lineTo(120f, 166.4f)
            close()
        }
    }

    val borderBrush = remember {
        Brush.linearGradient(
            colors = listOf(GradientViolet, GradientTeal),
            start = Offset(99.2f, 96f),
            end = Offset(188.8f, 192f),
        )
    }
    val upperRibbonBrush = remember {
        Brush.linearGradient(
            colors = listOf(GradientUpperViolet, GradientTeal),
            start = Offset(120f, 131.2f),
            end = Offset(168f, 121.6f),
        )
    }
    val lowerWaveBrush = remember {
        Brush.linearGradient(
            colors = listOf(GradientTeal, GradientViolet),
            start = Offset(120f, 156.8f),
            end = Offset(168f, 166.4f),
        )
    }

    val touchBlockerModifier = if (frame.blocksTouch) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                }
            }
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                canvasWindowOffset = coordinates.positionInWindow()
            }
            .then(touchBlockerModifier)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            },
    ) {
        if (frame.backdropAlpha > 0f) {
            drawRect(color = backdropColor.copy(alpha = frame.backdropAlpha))
        }

        val anchorCenter = if (iconAnchor != null) {
            Offset(
                x = iconAnchor.centerX - canvasWindowOffset.x,
                y = iconAnchor.centerY - canvasWindowOffset.y,
            )
        } else {
            center
        }
        val containerPx = iconAnchor?.containerSizePx?.takeIf { it > 0f }
            ?: SPLASH_VIEWPORT_SIZE.dp.toPx()
        val unitScale = (containerPx / SPLASH_VIEWPORT_SIZE) * frame.logoScale

        withTransform({
            translate(left = anchorCenter.x, top = anchorCenter.y)
            scale(scaleX = unitScale, scaleY = unitScale, pivot = Offset.Zero)
            translate(left = -SPLASH_CENTER, top = -SPLASH_CENTER)
        }) {
            if (frame.obsidianFillAlpha < 0.999f) {
                drawPath(
                    path = diamondPath,
                    color = Color.Black,
                    blendMode = BlendMode.DstOut,
                )
            }
            if (frame.obsidianFillAlpha > 0f) {
                drawPath(
                    path = diamondPath,
                    color = ObsidianDiamondFill.copy(alpha = frame.obsidianFillAlpha),
                )
            }
            if (frame.rimGlowAlpha > 0f) {
                drawPath(
                    path = diamondPath,
                    brush = borderBrush,
                    alpha = frame.rimGlowAlpha,
                    style = Stroke(
                        width = 10f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            if (frame.innerDetailsAlpha > 0f) {
                drawPath(
                    path = upperRibbonPath,
                    brush = upperRibbonBrush,
                    alpha = frame.innerDetailsAlpha,
                )
                drawPath(
                    path = centerWavePath,
                    color = CenterWaveWhite.copy(alpha = frame.innerDetailsAlpha),
                )
                drawPath(
                    path = lowerWavePath,
                    brush = lowerWaveBrush,
                    alpha = frame.innerDetailsAlpha,
                )
                drawCircle(
                    color = GradientTeal.copy(alpha = frame.innerDetailsAlpha),
                    radius = 4.16f,
                    center = Offset(144f, 108.8f),
                )
            }
            if (frame.borderAlpha > 0f) {
                drawPath(
                    path = diamondPath,
                    brush = borderBrush,
                    alpha = frame.borderAlpha,
                    style = Stroke(
                        width = 3.84f,
                        cap = StrokeCap.Butt,
                        join = StrokeJoin.Miter,
                    ),
                )
            }
        }
    }
}

@Preview(name = "Launch Rest Light", showBackground = true)
@Preview(name = "Launch Rest Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SolVeltLaunchRestPreview() {
    SolVeltTheme {
        val frame = evaluateLaunchAnimationFrame(0L)
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text("SolVelt Content")
            }
            SolVeltLaunchOverlay(frame = frame, iconAnchor = null)
        }
    }
}

@Preview(name = "Launch Portal Mid Light", showBackground = true)
@Preview(name = "Launch Portal Mid Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SolVeltLaunchPortalPreview() {
    SolVeltTheme {
        val frame = evaluateLaunchAnimationFrame(410L)
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = frame.contentScale
                        scaleY = frame.contentScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("SolVelt Content")
            }
            SolVeltLaunchOverlay(frame = frame, iconAnchor = null)
        }
    }
}
