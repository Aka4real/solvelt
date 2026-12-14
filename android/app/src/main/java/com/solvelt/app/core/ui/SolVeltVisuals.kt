package com.solvelt.app.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class AllocationSlice(
    val symbol: String,
    val pct: Float,
    val color: Color,
    val usdValue: Double,
)

@Composable
fun SolVeltSparklineChart(
    prices: List<Double>,
    positiveColor: Color,
    negativeColor: Color,
    modifier: Modifier = Modifier,
    priceChangePct: Double? = null,
) {
    val validPrices = remember(prices) { prices.filter { it.isFinite() && it > 0.0 } }
    val deltaPct = priceChangePct ?: if (validPrices.size >= 2) {
        val first = validPrices.first()
        val last = validPrices.last()
        if (first > 0.0) ((last - first) / first) * 100.0 else 0.0
    } else {
        0.0
    }
    val trendColor = if (deltaPct >= 0.0) positiveColor else negativeColor
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    if (validPrices.size < 2) {
        Canvas(modifier = modifier.fillMaxWidth().height(72.dp)) {
            val midY = size.height / 2f
            drawLine(
                color = gridColor,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )
        }
        return
    }

    val minVal = validPrices.min()
    val maxVal = validPrices.max()
    val range = (maxVal - minVal).takeIf { it > 1e-12 } ?: (maxVal * 0.02).coerceAtLeast(1e-6)

    Canvas(modifier = modifier.fillMaxWidth().height(84.dp)) {
        val topPad = 8.dp.toPx()
        val bottomPad = 8.dp.toPx()
        val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
        val stepX = size.width / (validPrices.size - 1).coerceAtLeast(1)

        // Mid reference guide line
        drawLine(
            color = gridColor,
            start = Offset(0f, topPad + usableHeight * 0.5f),
            end = Offset(size.width, topPad + usableHeight * 0.5f),
            strokeWidth = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
        )

        val points = validPrices.mapIndexed { index, price ->
            val x = index * stepX
            val normalized = ((price - minVal) / range).toFloat().coerceIn(0f, 1f)
            val y = topPad + usableHeight * (1f - normalized)
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val midX = (prev.x + curr.x) * 0.5f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, size.height)
            lineTo(points.first().x, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    trendColor.copy(alpha = 0.26f),
                    trendColor.copy(alpha = 0.01f),
                ),
            ),
        )

        drawPath(
            path = linePath,
            color = trendColor,
            style = Stroke(
                width = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        val lastPt = points.last()
        drawCircle(
            color = trendColor.copy(alpha = 0.25f),
            radius = 7.dp.toPx(),
            center = lastPt,
        )
        drawCircle(
            color = trendColor,
            radius = 3.5.dp.toPx(),
            center = lastPt,
        )
    }
}

@Composable
fun AnimatedRiskArcGauge(
    score: Int,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val clamped = score.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "riskArcGaugeProgress",
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier.size(116.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 10.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = accentColor,
                startAngle = 150f,
                sweepAngle = 240f * animatedProgress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = clamped.toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun HolderConcentrationBar(
    top10Pct: Double?,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = top10Pct?.coerceIn(0.0, 100.0)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (clamped != null) {
                    "Top-10 Holders: ${String.format(Locale.US, "%.1f", clamped)}%"
                } else {
                    "Top-10 Holders: Pending sample"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (clamped != null) {
                    "Float: ${String.format(Locale.US, "%.1f", 100.0 - clamped)}%"
                } else {
                    "—"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(trackColor),
        ) {
            if (clamped != null && clamped > 0.0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((clamped / 100.0).toFloat().coerceIn(0.02f, 1f))
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortfolioAllocationBar(
    slices: List<AllocationSlice>,
    modifier: Modifier = Modifier,
) {
    val visible = remember(slices) { slices.filter { it.pct > 0.005f } }
    if (visible.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            visible.forEach { slice ->
                Box(
                    modifier = Modifier
                        .weight(slice.pct.coerceAtLeast(0.02f))
                        .height(10.dp)
                        .background(slice.color),
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            visible.forEach { slice ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(slice.color),
                    )
                    Text(
                        text = "${slice.symbol} ${String.format(Locale.US, "%.0f", slice.pct * 100f)}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun ShimmerPlaceholder(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
) {
    val transition = rememberInfiniteTransition(label = "solveltShimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "solveltShimmerShift",
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
    val startX = -300f + shift * 900f
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(startX, 0f),
                    end = Offset(startX + 320f, 140f),
                ),
            ),
    )
}

@Composable
fun VerifiedPaidCelebration(
    accentColor: Color,
    amountLabel: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val burst = remember { Animatable(0f) }
    val scale = remember { Animatable(0.76f) }

    LaunchedEffect(amountLabel, subtitle) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        burst.snapTo(0f)
        scale.snapTo(0.76f)
        scale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
        burst.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = accentColor.copy(alpha = 0.10f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier.size(68.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val progress = burst.value
                    val center = Offset(size.width / 2f, size.height / 2f)
                    if (progress in 0.01f..0.98f) {
                        val alpha = (1f - progress).coerceIn(0f, 1f)
                        val maxRadius = size.minDimension * 0.48f
                        val count = 12
                        for (i in 0 until count) {
                            val angle = (2.0 * PI * i) / count
                            val dist = maxRadius * (0.38f + progress * 0.62f)
                            val dotCenter = Offset(
                                x = center.x + (cos(angle) * dist).toFloat(),
                                y = center.y + (sin(angle) * dist).toFloat(),
                            )
                            drawCircle(
                                color = accentColor.copy(alpha = alpha),
                                radius = (3.4f - progress * 1.8f).dp.toPx().coerceAtLeast(1.2f),
                                center = dotCenter,
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.size(24.dp)) {
                        val checkPath = Path().apply {
                            moveTo(size.width * 0.20f, size.height * 0.54f)
                            lineTo(size.width * 0.42f, size.height * 0.74f)
                            lineTo(size.width * 0.82f, size.height * 0.28f)
                        }
                        drawPath(
                            path = checkPath,
                            color = accentColor,
                            style = Stroke(
                                width = 3.2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }
            }
            Text(
                text = amountLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
