package com.solvelt.app.feature.lensrug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.network.XrayOhlcvCandleDto
import com.solvelt.app.ui.theme.semantic
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ForensicChartMath {
    fun computePriceBounds(candles: List<XrayOhlcvCandleDto>): Pair<Double, Double> {
        if (candles.isEmpty()) return 0.0 to 1.0
        var minLow = Double.POSITIVE_INFINITY
        var maxHigh = Double.NEGATIVE_INFINITY
        for (c in candles) {
            val lo = minOf(c.l, c.o, c.c)
            val hi = maxOf(c.h, c.o, c.c)
            if (lo.isFinite() && lo < minLow) minLow = lo
            if (hi.isFinite() && hi > maxHigh) maxHigh = hi
        }
        if (!minLow.isFinite() || !maxHigh.isFinite()) return 0.0 to 1.0
        if (maxHigh <= minLow) {
            val pad = (minLow * 0.01).coerceAtLeast(1e-9)
            return (minLow - pad).coerceAtLeast(0.0) to (maxHigh + pad)
        }
        val span = maxHigh - minLow
        return (minLow - span * 0.06).coerceAtLeast(0.0) to (maxHigh + span * 0.10)
    }

    fun mapAnomalousCandleIndices(
        candles: List<XrayOhlcvCandleDto>,
        anomalousTimestampsSec: List<Long>,
        bucketSpanSec: Long,
    ): Map<Int, Int> {
        if (candles.isEmpty() || anomalousTimestampsSec.isEmpty() || bucketSpanSec <= 0L) {
            return emptyMap()
        }
        val result = linkedMapOf<Int, Int>()
        val lastIdx = candles.lastIndex
        for (rawTs in anomalousTimestampsSec) {
            if (rawTs <= 0L) continue
            var matchedIndex = -1
            for (i in candles.indices) {
                val start = candles[i].t
                val end = if (i < lastIdx) candles[i + 1].t else start + bucketSpanSec * 2L
                if (rawTs in start until end) {
                    matchedIndex = i
                    break
                }
            }
            if (matchedIndex == -1 && rawTs >= candles[lastIdx].t - bucketSpanSec &&
                rawTs <= candles[lastIdx].t + bucketSpanSec * 2L
            ) {
                matchedIndex = lastIdx
            }
            if (matchedIndex >= 0) {
                result[matchedIndex] = (result[matchedIndex] ?: 0) + 1
            }
        }
        return result
    }

    fun formatOhlcvPrice(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return "$0.00"
        return when {
            value < 0.0001 -> "$" + String.format(Locale.US, "%.8f", value).trimEnd('0').trimEnd('.')
            value < 0.01 -> "$" + String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')
            value < 1.0 -> "$" + String.format(Locale.US, "%.4f", value)
            value < 100.0 -> "$" + String.format(Locale.US, "%.2f", value)
            else -> "$" + NumberFormat.getNumberInstance(Locale.US).apply {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }.format(value)
        }
    }

    fun formatVolumeCompact(usd: Double): String {
        if (!usd.isFinite() || usd <= 0.0) return "$0"
        return when {
            usd >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", usd / 1_000_000.0)
            usd >= 1_000.0 -> String.format(Locale.US, "$%.1fK", usd / 1_000.0)
            else -> String.format(Locale.US, "$%.0f", usd)
        }
    }

    fun formatCandleTimestamp(epochSec: Long, is7d: Boolean): String {
        if (epochSec <= 0L) return ""
        val pattern = if (is7d) "MMM d, HH:mm" else "HH:mm"
        return SimpleDateFormat(pattern, Locale.US).format(Date(epochSec * 1000L))
    }
}

@Composable
fun ForensicOhlcvChart(
    candles24h: List<XrayOhlcvCandleDto>,
    candles7d: List<XrayOhlcvCandleDto>,
    priceChange24hPct: Double?,
    priceChange7dPct: Double?,
    anomalousTimestampsSec: List<Long>,
    totalAnomalousCount: Int,
    isVerifiedRwa: Boolean,
    rwaIssuerName: String?,
    reserveUsdFormatted: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val haptic = LocalHapticFeedback.current

    var show7d by remember(candles24h, candles7d) {
        mutableStateOf(candles24h.size < 2 && candles7d.size >= 2)
    }
    var showCandles by remember { mutableStateOf(true) }

    val activeCandles = remember(show7d, candles24h, candles7d) {
        if (show7d && candles7d.size >= 2) candles7d else candles24h
    }
    if (activeCandles.size < 2) return

    var scrubbedIndex by remember(activeCandles) { mutableStateOf<Int?>(null) }

    val activeChangePct = if (show7d && candles7d.size >= 2) priceChange7dPct else priceChange24hPct
    val isUp = (activeChangePct ?: (activeCandles.last().c - activeCandles.first().c)) >= 0.0
    val bucketSpanSec = if (show7d && candles7d.size >= 2) 4L * 3600L else 3600L
    val anomalousMap = remember(activeCandles, anomalousTimestampsSec, bucketSpanSec, isVerifiedRwa) {
        if (isVerifiedRwa) emptyMap()
        else ForensicChartMath.mapAnomalousCandleIndices(activeCandles, anomalousTimestampsSec, bucketSpanSec)
    }

    val selectedCandle = scrubbedIndex?.let { activeCandles.getOrNull(it) } ?: activeCandles.last()
    val selectedAnomalyCount = scrubbedIndex?.let { anomalousMap[it] ?: 0 } ?: 0

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top bar: Timeframe & Chart Mode pills + % Delta
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (candles24h.size >= 2) {
                        ChartControlChip(
                            label = "24H",
                            selected = !show7d,
                            onClick = { show7d = false },
                        )
                    }
                    if (candles7d.size >= 2) {
                        ChartControlChip(
                            label = "7D",
                            selected = show7d,
                            onClick = { show7d = true },
                        )
                    }
                    ChartControlChip(
                        label = if (showCandles) "Candles" else "Area",
                        selected = showCandles,
                        onClick = { showCandles = !showCandles },
                    )
                }

                activeChangePct?.let { pct ->
                    val arrow = if (isUp) "▲" else "▼"
                    Text(
                        text = "$arrow ${String.format(Locale.US, "%+.2f%%", pct)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (isUp) sem.success else cs.error,
                    )
                }
            }

            // Live Scrubbing HUD
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val closeStr = ForensicChartMath.formatOhlcvPrice(selectedCandle.c)
                val highStr = ForensicChartMath.formatOhlcvPrice(selectedCandle.h)
                val lowStr = ForensicChartMath.formatOhlcvPrice(selectedCandle.l)
                val volStr = ForensicChartMath.formatVolumeCompact(selectedCandle.v)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$closeStr  •  Vol $volStr",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val timeLabel = ForensicChartMath.formatCandleTimestamp(selectedCandle.t, show7d)
                    Text(
                        text = if (scrubbedIndex != null) {
                            "H $highStr · L $lowStr · $timeLabel"
                        } else {
                            "Touch & drag chart to inspect candles · $timeLabel"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (selectedAnomalyCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = cs.errorContainer,
                    ) {
                        Text(
                            text = "◆ $selectedAnomalyCount anomalous",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onErrorContainer,
                        )
                    }
                }
            }

            // Pure Native Compose Canvas Chart (Candles / Area + Volume Histogram + Crosshair + Wash Overlay)
            val bounds = remember(activeCandles) { ForensicChartMath.computePriceBounds(activeCandles) }
            val maxVol = remember(activeCandles) {
                activeCandles.maxOfOrNull { it.v }?.takeIf { it > 0.0 } ?: 1.0
            }
            val bullColor = sem.success
            val bearColor = cs.error
            val gridColor = cs.outlineVariant.copy(alpha = 0.4f)
            val crosshairColor = cs.primary
            val markerColor = sem.warning

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceContainerLowest.copy(alpha = 0.65f))
                    .pointerInput(activeCandles) {
                        detectTapGestures { offset ->
                            val idx = ((offset.x / size.width.toFloat()) * activeCandles.size)
                                .toInt()
                                .coerceIn(0, activeCandles.lastIndex)
                            if (scrubbedIndex != idx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            scrubbedIndex = if (scrubbedIndex == idx) null else idx
                        }
                    }
                    .pointerInput(activeCandles) {
                        detectHorizontalDragGestures(
                            onDragEnd = {},
                            onDragCancel = {},
                            onHorizontalDrag = { change, _ ->
                                val idx = ((change.position.x / size.width.toFloat()) * activeCandles.size)
                                    .toInt()
                                    .coerceIn(0, activeCandles.lastIndex)
                                if (scrubbedIndex != idx) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scrubbedIndex = idx
                                }
                            },
                        )
                    },
            ) {
                val count = activeCandles.size
                val w = size.width
                val h = size.height
                val topPad = 12.dp.toPx()
                val priceBottom = h * 0.78f
                val priceHeight = (priceBottom - topPad).coerceAtLeast(12f)
                val volTop = h * 0.82f
                val volHeight = (h - volTop - 4.dp.toPx()).coerceAtLeast(8f)

                val minP = bounds.first
                val maxP = bounds.second
                val pRange = (maxP - minP).takeIf { it > 0.0 } ?: 1.0

                fun yForPrice(p: Double): Float {
                    val norm = ((p - minP) / pRange).toFloat().coerceIn(0f, 1f)
                    return priceBottom - norm * priceHeight
                }

                // Horizontal reference hairlines
                listOf(0.25f, 0.50f, 0.75f).forEach { frac ->
                    val gy = topPad + priceHeight * frac
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1.dp.toPx())
                }
                drawLine(gridColor, Offset(0f, volTop), Offset(w, volTop), strokeWidth = 1.dp.toPx())

                val stepX = w / count.toFloat()

                // Bottom Volume Histogram Bars
                activeCandles.forEachIndexed { idx, c ->
                    val cx = (idx + 0.5f) * stepX
                    val barW = (stepX * 0.56f).coerceAtLeast(2f)
                    val barH = ((c.v / maxVol).toFloat().coerceIn(0f, 1f)) * volHeight
                    val vColor = (if (c.c >= c.o) bullColor else bearColor).copy(alpha = 0.38f)
                    if (barH > 0f) {
                        drawRect(
                            color = vColor,
                            topLeft = Offset(cx - barW / 2f, h - 4.dp.toPx() - barH),
                            size = Size(barW, barH),
                        )
                    }
                }

                if (showCandles) {
                    val bodyWidth = (stepX * 0.58f).coerceIn(2.dp.toPx(), 10.dp.toPx())
                    val wickWidth = 1.5.dp.toPx()
                    activeCandles.forEachIndexed { idx, c ->
                        val cx = (idx + 0.5f) * stepX
                        val isBull = c.c >= c.o
                        val color = if (isBull) bullColor else bearColor
                        val yH = yForPrice(c.h)
                        val yL = yForPrice(c.l)
                        val yO = yForPrice(c.o)
                        val yC = yForPrice(c.c)

                        drawLine(
                            color = color,
                            start = Offset(cx, yH),
                            end = Offset(cx, yL),
                            strokeWidth = wickWidth,
                            cap = StrokeCap.Round,
                        )
                        val topY = minOf(yO, yC)
                        val bodyH = kotlin.math.abs(yC - yO).coerceAtLeast(2.dp.toPx())
                        drawRect(
                            color = color,
                            topLeft = Offset(cx - bodyWidth / 2f, topY),
                            size = Size(bodyWidth, bodyH),
                        )
                    }
                } else {
                    val lineColor = if (isUp) bullColor else bearColor
                    val linePath = Path()
                    val fillPath = Path()
                    activeCandles.forEachIndexed { idx, c ->
                        val cx = (idx + 0.5f) * stepX
                        val cy = yForPrice(c.c)
                        if (idx == 0) {
                            linePath.moveTo(cx, cy)
                            fillPath.moveTo(cx, priceBottom)
                            fillPath.lineTo(cx, cy)
                        } else {
                            linePath.lineTo(cx, cy)
                            fillPath.lineTo(cx, cy)
                        }
                        if (idx == activeCandles.lastIndex) {
                            fillPath.lineTo(cx, priceBottom)
                            fillPath.close()
                        }
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.30f), Color.Transparent),
                            startY = topPad,
                            endY = priceBottom,
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                // Anomalous / Wash-Trade Diamond Markers (non-RWA)
                if (!isVerifiedRwa) {
                    anomalousMap.keys.forEach { idx ->
                        val c = activeCandles.getOrNull(idx) ?: return@forEach
                        val cx = (idx + 0.5f) * stepX
                        val markerY = (yForPrice(c.h) - 8.dp.toPx()).coerceAtLeast(8.dp.toPx())
                        val r = 4.dp.toPx()
                        val diamond = Path().apply {
                            moveTo(cx, markerY - r)
                            lineTo(cx + r, markerY)
                            lineTo(cx, markerY + r)
                            lineTo(cx - r, markerY)
                            close()
                        }
                        drawPath(diamond, color = markerColor)
                    }
                }

                // Interactive Scrub Crosshair
                scrubbedIndex?.let { idx ->
                    val c = activeCandles.getOrNull(idx) ?: return@let
                    val cx = (idx + 0.5f) * stepX
                    val cy = yForPrice(c.c)
                    drawLine(
                        color = crosshairColor.copy(alpha = 0.6f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, h),
                        strokeWidth = 1.2.dp.toPx(),
                    )
                    drawCircle(
                        color = crosshairColor,
                        radius = 4.5.dp.toPx(),
                        center = Offset(cx, cy),
                    )
                }
            }

            // Context Strip below Canvas
            if (isVerifiedRwa) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = sem.successContainer.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = "✓ Verified RWA custody (${rwaIssuerName ?: "Regulated Issuer"}) • Top pool depth $reserveUsdFormatted",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = sem.onSuccessContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else if (anomalousMap.isNotEmpty() || totalAnomalousCount > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = sem.warningContainer.copy(alpha = 0.75f),
                ) {
                    Text(
                        text = "◆ Gold diamonds mark ${totalAnomalousCount} anomalous/wash trade(s) flagged in recent pool flow.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = sem.onWarningContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartControlChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.6f),
        ),
        modifier = Modifier.heightIn(min = 34.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
            )
        }
    }
}
