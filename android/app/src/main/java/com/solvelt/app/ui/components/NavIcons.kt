package com.solvelt.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Contactless / settlement waves icon for the TapSettle tab. */
@Composable
fun TapSettleIcon(modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val stroke = Stroke(width = size.width * 0.085f, cap = StrokeCap.Round)
        val cx = size.width * 0.28f
        val cy = size.height * 0.5f
        drawCircle(color = color, radius = size.width * 0.075f, center = Offset(cx, cy))

        listOf(0.28f, 0.48f, 0.68f).forEach { factor ->
            val r = size.width * factor
            drawArc(
                color = color,
                startAngle = -48f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = stroke,
            )
        }
    }
}

/** Magnifying lens with reticle icon for the LensRug token X-ray tab. */
@Composable
fun LensRugIcon(modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val strokeWidth = size.width * 0.085f
        val center = Offset(size.width * 0.43f, size.height * 0.43f)
        val radius = size.width * 0.27f
        drawCircle(
            color = color,
            radius = radius,
            center = center,
            style = Stroke(width = strokeWidth),
        )
        // Subtle inner scan reticle.
        val r = radius * 0.46f
        drawLine(
            color = color,
            start = Offset(center.x - r, center.y),
            end = Offset(center.x + r, center.y),
            strokeWidth = strokeWidth * 0.85f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(center.x, center.y - r),
            end = Offset(center.x, center.y + r),
            strokeWidth = strokeWidth * 0.85f,
            cap = StrokeCap.Round,
        )
        // Diagonal handle.
        drawLine(
            color = color,
            start = Offset(size.width * 0.63f, size.height * 0.63f),
            end = Offset(size.width * 0.85f, size.height * 0.85f),
            strokeWidth = strokeWidth * 1.1f,
            cap = StrokeCap.Round,
        )
    }
}

/** Market / portfolio pulse line icon for the Pulse tab. */
@Composable
fun PulseIcon(modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.10f, h * 0.54f)
            lineTo(w * 0.28f, h * 0.54f)
            lineTo(w * 0.39f, h * 0.24f)
            lineTo(w * 0.53f, h * 0.78f)
            lineTo(w * 0.66f, h * 0.42f)
            lineTo(w * 0.74f, h * 0.54f)
            lineTo(w * 0.90f, h * 0.54f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = w * 0.085f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/** Gear icon for the Settings & Merchant Profile tab. */
@Composable
fun SettingsIcon(modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeWidth = w * 0.085f
        drawCircle(
            color = color,
            radius = w * 0.14f,
            center = Offset(cx, cy),
            style = Stroke(width = strokeWidth),
        )
        val teeth = 8
        val innerR = w * 0.27f
        val outerR = w * 0.39f
        drawCircle(
            color = color,
            radius = innerR,
            center = Offset(cx, cy),
            style = Stroke(width = strokeWidth * 0.9f),
        )
        for (i in 0 until teeth) {
            val angle = (i * 45.0) * (Math.PI / 180.0)
            val cosA = kotlin.math.cos(angle).toFloat()
            val sinA = kotlin.math.sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(cx + cosA * innerR, cy + sinA * innerR),
                end = Offset(cx + cosA * outerR, cy + sinA * outerR),
                strokeWidth = strokeWidth * 1.05f,
                cap = StrokeCap.Round,
            )
        }
    }
}
