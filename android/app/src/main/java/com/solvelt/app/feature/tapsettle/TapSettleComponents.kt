package com.solvelt.app.feature.tapsettle

import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.FiatRatesData
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.RouteMode
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.feature.account.MerchantLogoAvatar
import com.solvelt.app.feature.account.MerchantTier
import com.solvelt.app.ui.theme.SolVeltSpacing
import com.solvelt.app.ui.theme.semantic
import java.util.Locale

internal const val MASKED_BALANCE_TEXT = "••••••"
internal const val MASKED_TOKEN_LINE = "••••"

internal fun resolveTokenNumericBalance(token: LiquidTokenDto): Double? {
    val parsedDirect = token.balance.trim()
        .takeIf { it.isNotEmpty() && it != "—" && it != "-" }
        ?.replace(",", "")
        ?.toDoubleOrNull()
    val rawFormatted = token.balanceRaw?.trim()?.takeIf { it.isNotEmpty() }?.let {
        TapSettleStateMachine.formatRawTokenAmount(it, token.decimals)
    }
    val parsedRaw = rawFormatted?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    if (parsedDirect != null && parsedDirect.isFinite() && parsedDirect > 0.0) {
        return parsedDirect
    }
    if (parsedRaw != null && parsedRaw > 0.0) {
        return parsedRaw
    }
    return parsedDirect?.takeIf { it.isFinite() && it >= 0.0 } ?: parsedRaw
}

internal fun resolveTokenUsdValue(token: LiquidTokenDto): Double? {
    val direct = token.valueUsd?.trim()?.replace(",", "")?.toDoubleOrNull()
    if (direct != null && direct.isFinite() && direct >= 0.0) return direct
    val price = token.priceUsd?.trim()?.replace(",", "")?.toDoubleOrNull() ?: return null
    if (!price.isFinite() || price < 0.0) return null
    val qty = resolveTokenNumericBalance(token) ?: return null
    return qty * price
}

internal fun computeBuyerTotalUsdBalance(tokens: List<LiquidTokenDto>): Double {
    var total = 0.0
    for (token in tokens) {
        total += resolveTokenUsdValue(token) ?: 0.0
    }
    return total
}

internal fun formatBuyerTotalUsdBalance(tokens: List<LiquidTokenDto>, hidden: Boolean): String {
    if (hidden) return MASKED_BALANCE_TEXT
    val total = computeBuyerTotalUsdBalance(tokens)
    return "$" + String.format(Locale.US, "%,.2f", total)
}

internal fun formatTokenBalanceLine(token: LiquidTokenDto, hidden: Boolean = false): String {
    if (hidden) return MASKED_TOKEN_LINE
    val rawFormatted = token.balanceRaw?.trim()?.takeIf { it.isNotEmpty() }?.let {
        TapSettleStateMachine.formatRawTokenAmount(it, token.decimals)
    }
    val direct = token.balance.trim().takeIf { it.isNotEmpty() && it != "—" && it != "-" }
    val directNum = direct?.replace(",", "")?.toDoubleOrNull()
    val rawNum = rawFormatted?.toDoubleOrNull()
    val displayBal = when {
        direct != null && directNum != null && directNum > 0.0 -> direct
        rawFormatted != null && rawNum != null && rawNum > 0.0 -> rawFormatted
        direct != null -> direct
        rawFormatted != null -> rawFormatted
        else -> return token.name.ifBlank { "Balance loading" }
    }
    val usd = resolveTokenUsdValue(token)?.let { v ->
        if (v > 0.0) " ($" + String.format(Locale.US, "%,.2f", v) + ")" else ""
    }.orEmpty()
    return "$displayBal$usd"
}

internal fun hasNonDefaultPosTools(uiState: TapSettleUiState): Boolean =
    !uiState.soundboxEnabled ||
        uiState.tipPercent > 0 ||
        uiState.splitCount > 1 ||
        uiState.itemNote.isNotBlank()

internal fun adaptiveHeroFontSize(displayText: String): TextUnit = when {
    displayText.length <= 6 -> 48.sp
    displayText.length <= 9 -> 40.sp
    displayText.length <= 12 -> 34.sp
    else -> 28.sp
}

internal fun formatLiveTypedAmount(currency: FiatCurrency, rawInput: String): String {
    val clean = rawInput.trim()
    if (clean.isEmpty()) return "${currency.symbol}0"
    val dotIdx = clean.indexOf('.')
    val rawInt = if (dotIdx >= 0) clean.substring(0, dotIdx) else clean
    val rawFrac = if (dotIdx >= 0) clean.substring(dotIdx) else ""
    val digitsOnlyInt = rawInt.filter { it.isDigit() }.trimStart('0').ifEmpty { "0" }
    val groupedInt = buildString {
        val len = digitsOnlyInt.length
        digitsOnlyInt.forEachIndexed { idx, ch ->
            append(ch)
            val remaining = len - idx - 1
            if (remaining > 0 && remaining % 3 == 0) append(',')
        }
    }
    return "${currency.symbol}$groupedInt$rawFrac"
}

internal fun shortenAddress(addr: String, head: Int = 5, tail: Int = 5): String {
    val trimmed = addr.trim()
    if (trimmed.length <= head + tail + 3) return trimmed
    return "${trimmed.take(head)}…${trimmed.takeLast(tail)}"
}

internal fun formatCurrencyName(currency: FiatCurrency): String = when (currency) {
    FiatCurrency.NGN -> "Nigerian Naira"
    FiatCurrency.USD -> "US Dollar"
    FiatCurrency.EUR -> "Euro"
    FiatCurrency.GBP -> "British Pound"
    FiatCurrency.PHP -> "Philippine Peso"
    FiatCurrency.MYR -> "Malaysian Ringgit"
}

internal fun fiatRateLineText(currency: FiatCurrency, rates: FiatRatesData?): String? {
    val usdcRate = rates?.usdcRates?.get(currency) ?: return null
    if (!usdcRate.isFinite() || usdcRate <= 0.0) return null
    return "1 USDC = ${TapSettleStateMachine.formatFiatAmount(currency, usdcRate)}"
}

internal fun sharePaymentRequest(
    context: Context,
    uri: String,
    invoiceId: String,
    amountDisplay: String,
    merchantLabel: String,
) {
    val text = buildString {
        append("$merchantLabel requests $amountDisplay")
        append(" ($invoiceId)")
        append("\nTap or scan to settle on Solana:\n")
        append(uri)
    }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "SolVelt Payment Request $invoiceId")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(sendIntent, "Share payment request"))
}

// ---------------------------------------------------------------------------
// Native Compose Canvas Icons (100% Compose, zero material-icons dependency)
// ---------------------------------------------------------------------------

@Composable
internal fun StorefrontGlyph(tint: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Roof awning
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.16f),
            size = Size(w * 0.76f, h * 0.24f),
            cornerRadius = CornerRadius(w * 0.08f),
            style = stroke,
        )
        // Store body
        drawLine(tint, Offset(w * 0.18f, h * 0.40f), Offset(w * 0.18f, h * 0.84f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.82f, h * 0.40f), Offset(w * 0.82f, h * 0.84f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.10f, h * 0.84f), Offset(w * 0.90f, h * 0.84f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Counter door
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.38f, h * 0.52f),
            size = Size(w * 0.24f, h * 0.32f),
            cornerRadius = CornerRadius(w * 0.05f),
            style = stroke,
        )
    }
}

@Composable
internal fun QrScanGlyph(tint: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        val arm = w * 0.22f
        val corners = listOf(
            listOf(Offset(w * 0.14f, h * 0.14f + arm), Offset(w * 0.14f, h * 0.14f), Offset(w * 0.14f + arm, h * 0.14f)),
            listOf(Offset(w * 0.86f - arm, h * 0.14f), Offset(w * 0.86f, h * 0.14f), Offset(w * 0.86f, h * 0.14f + arm)),
            listOf(Offset(w * 0.14f, h * 0.86f - arm), Offset(w * 0.14f, h * 0.86f), Offset(w * 0.14f + arm, h * 0.86f)),
            listOf(Offset(w * 0.86f - arm, h * 0.86f), Offset(w * 0.86f, h * 0.86f), Offset(w * 0.86f, h * 0.86f - arm)),
        )
        corners.forEach { pts ->
            val p = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
            }
            drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawLine(
            color = tint,
            start = Offset(w * 0.24f, h * 0.50f),
            end = Offset(w * 0.76f, h * 0.50f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun NfcWaveGlyph(tint: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
        val cx = w * 0.18f
        val cy = h * 0.50f
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(cx, cy))
        listOf(0.28f, 0.50f, 0.72f).forEach { factor ->
            val r = w * factor
            drawArc(
                color = tint,
                startAngle = -42f,
                sweepAngle = 84f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = stroke,
            )
        }
    }
}

@Composable
internal fun CheckCircleGlyph(
    tint: Color,
    fillColor: Color,
    modifier: Modifier = Modifier.size(16.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(color = fillColor, radius = minOf(w, h) * 0.46f)
        val check = Path().apply {
            moveTo(w * 0.28f, h * 0.52f)
            lineTo(w * 0.44f, h * 0.68f)
            lineTo(w * 0.73f, h * 0.34f)
        }
        drawPath(
            path = check,
            color = tint,
            style = Stroke(width = w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
internal fun AlertTriangleGlyph(tint: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.84f)
            lineTo(w * 0.12f, h * 0.84f)
            close()
        }
        drawPath(p, color = tint, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.50f, h * 0.40f), Offset(w * 0.50f, h * 0.62f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.74f))
    }
}

@Composable
internal fun BackspaceGlyph(tint: Color, modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val outline = Path().apply {
            moveTo(w * 0.34f, h * 0.22f)
            lineTo(w * 0.88f, h * 0.22f)
            lineTo(w * 0.88f, h * 0.78f)
            lineTo(w * 0.34f, h * 0.78f)
            lineTo(w * 0.10f, h * 0.50f)
            close()
        }
        drawPath(outline, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.48f, h * 0.38f), Offset(w * 0.72f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.72f, h * 0.38f), Offset(w * 0.48f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun ShareGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val left = Offset(w * 0.24f, h * 0.50f)
        val topRight = Offset(w * 0.76f, h * 0.22f)
        val botRight = Offset(w * 0.76f, h * 0.78f)
        drawLine(tint, left, topRight, strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, left, botRight, strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(tint, radius = w * 0.12f, center = left)
        drawCircle(tint, radius = w * 0.12f, center = topRight)
        drawCircle(tint, radius = w * 0.12f, center = botRight)
    }
}

@Composable
internal fun CopyGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.34f, h * 0.16f),
            size = Size(w * 0.50f, h * 0.54f),
            cornerRadius = CornerRadius(w * 0.10f),
            style = stroke,
        )
        val back = Path().apply {
            moveTo(w * 0.24f, h * 0.34f)
            lineTo(w * 0.16f, h * 0.34f)
            lineTo(w * 0.16f, h * 0.84f)
            lineTo(w * 0.66f, h * 0.84f)
            lineTo(w * 0.66f, h * 0.76f)
        }
        drawPath(back, color = tint, style = stroke)
    }
}

@Composable
internal fun ChevronDownGlyph(tint: Color, modifier: Modifier = Modifier.size(14.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.20f, h * 0.36f)
            lineTo(w * 0.50f, h * 0.68f)
            lineTo(w * 0.80f, h * 0.36f)
        }
        drawPath(p, color = tint, style = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun ClockGlyph(tint: Color, modifier: Modifier = Modifier.size(14.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        drawCircle(
            color = tint,
            radius = minOf(w, h) * 0.42f,
            style = Stroke(width = sw),
        )
        drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.26f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.68f, h * 0.58f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SparkleSwapGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        drawLine(tint, Offset(w * 0.16f, h * 0.34f), Offset(w * 0.82f, h * 0.34f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.64f, h * 0.18f), Offset(w * 0.82f, h * 0.34f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.84f, h * 0.66f), Offset(w * 0.18f, h * 0.66f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.36f, h * 0.82f), Offset(w * 0.18f, h * 0.66f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SearchInspectGlyph(tint: Color, modifier: Modifier = Modifier.size(14.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.13f
        drawCircle(
            color = tint,
            radius = w * 0.26f,
            center = Offset(w * 0.42f, h * 0.42f),
            style = Stroke(width = sw),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.61f, h * 0.61f),
            end = Offset(w * 0.86f, h * 0.86f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun HistoryLedgerGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.18f, h * 0.14f),
            size = Size(w * 0.64f, h * 0.72f),
            cornerRadius = CornerRadius(w * 0.10f),
            style = stroke,
        )
        drawLine(tint, Offset(w * 0.32f, h * 0.36f), Offset(w * 0.68f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.32f, h * 0.52f), Offset(w * 0.68f, h * 0.52f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.32f, h * 0.68f), Offset(w * 0.54f, h * 0.68f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SpeakerGlyph(
    muted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier.size(16.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.10f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val body = Path().apply {
            moveTo(w * 0.14f, h * 0.38f)
            lineTo(w * 0.32f, h * 0.38f)
            lineTo(w * 0.54f, h * 0.20f)
            lineTo(w * 0.54f, h * 0.80f)
            lineTo(w * 0.32f, h * 0.62f)
            lineTo(w * 0.14f, h * 0.62f)
            close()
        }
        drawPath(body, color = tint)
        if (muted) {
            drawLine(tint, Offset(w * 0.66f, h * 0.36f), Offset(w * 0.88f, h * 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.88f, h * 0.36f), Offset(w * 0.66f, h * 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
        } else {
            drawArc(
                color = tint,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.44f, h * 0.28f),
                size = Size(w * 0.32f, h * 0.44f),
                style = stroke,
            )
            drawArc(
                color = tint,
                startAngle = -48f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(w * 0.48f, h * 0.16f),
                size = Size(w * 0.44f, h * 0.68f),
                style = stroke,
            )
        }
    }
}

@Composable
internal fun CsvExportGlyph(tint: Color, modifier: Modifier = Modifier.size(15.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(w * 0.50f, h * 0.14f), Offset(w * 0.50f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.32f, h * 0.46f), Offset(w * 0.50f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.68f, h * 0.46f), Offset(w * 0.50f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val tray = Path().apply {
            moveTo(w * 0.18f, h * 0.64f)
            lineTo(w * 0.18f, h * 0.84f)
            lineTo(w * 0.82f, h * 0.84f)
            lineTo(w * 0.82f, h * 0.64f)
        }
        drawPath(tray, color = tint, style = stroke)
    }
}

@Composable
internal fun PlusGlyph(tint: Color, modifier: Modifier = Modifier.size(14.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.14f
        drawLine(tint, Offset(w * 0.50f, h * 0.18f), Offset(w * 0.50f, h * 0.82f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
internal fun VaultSweepGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.84f, h * 0.26f)
            lineTo(w * 0.84f, h * 0.56f)
            lineTo(w * 0.50f, h * 0.88f)
            lineTo(w * 0.16f, h * 0.56f)
            lineTo(w * 0.16f, h * 0.26f)
            close()
        }
        drawPath(shield, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.36f, h * 0.52f), Offset(w * 0.48f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.48f, h * 0.64f), Offset(w * 0.66f, h * 0.40f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun MoreDotsGlyph(tint: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val cy = size.height * 0.50f
        val r = w * 0.095f
        drawCircle(color = tint, radius = r, center = Offset(w * 0.22f, cy))
        drawCircle(color = tint, radius = r, center = Offset(w * 0.50f, cy))
        drawCircle(color = tint, radius = r, center = Offset(w * 0.78f, cy))
    }
}

@Composable
internal fun EyeGlyph(
    hidden: Boolean,
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val eye = Path().apply {
            moveTo(w * 0.10f, h * 0.50f)
            cubicTo(w * 0.28f, h * 0.22f, w * 0.72f, h * 0.22f, w * 0.90f, h * 0.50f)
            cubicTo(w * 0.72f, h * 0.78f, w * 0.28f, h * 0.78f, w * 0.10f, h * 0.50f)
            close()
        }
        drawPath(eye, color = tint, style = stroke)
        if (!hidden) {
            drawCircle(color = tint, radius = w * 0.13f, center = Offset(w * 0.50f, h * 0.50f))
        } else {
            drawCircle(
                color = tint,
                radius = w * 0.11f,
                center = Offset(w * 0.50f, h * 0.50f),
                style = Stroke(width = w * 0.08f),
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.18f, h * 0.82f),
                end = Offset(w * 0.82f, h * 0.18f),
                strokeWidth = w * 0.10f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun WalletGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.22f),
            size = Size(w * 0.76f, h * 0.58f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = stroke,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.18f, h * 0.22f),
            end = Offset(w * 0.72f, h * 0.12f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.60f, h * 0.42f),
            size = Size(w * 0.28f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.06f),
            style = stroke,
        )
        drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.72f, h * 0.52f))
    }
}

@Composable
internal fun RefreshGlyph(tint: Color, modifier: Modifier = Modifier.size(15.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        drawArc(
            color = tint,
            startAngle = -55f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.16f, h * 0.16f),
            size = Size(w * 0.68f, h * 0.68f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        val arrow = Path().apply {
            moveTo(w * 0.60f, h * 0.14f)
            lineTo(w * 0.80f, h * 0.24f)
            lineTo(w * 0.64f, h * 0.36f)
        }
        drawPath(arrow, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun SlidersGlyph(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.10f
        drawLine(tint, Offset(w * 0.14f, h * 0.30f), Offset(w * 0.86f, h * 0.30f), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(color = tint, radius = w * 0.11f, center = Offset(w * 0.34f, h * 0.30f))
        drawLine(tint, Offset(w * 0.14f, h * 0.70f), Offset(w * 0.86f, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(color = tint, radius = w * 0.11f, center = Offset(w * 0.66f, h * 0.70f))
    }
}

// ---------------------------------------------------------------------------
// Expressive Mode Switcher (Collect / Pay)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TapSettleModeSwitcher(
    activeMode: TapSettleMode,
    enabled: Boolean,
    onSelectMode: (TapSettleMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            val slotWidth = maxWidth / 2f
            val targetOffset = if (activeMode == TapSettleMode.MERCHANT) 0.dp else slotWidth
            val indicatorOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "modePillOffset",
            )

            Surface(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .height(48.dp),
                shape = RoundedCornerShape(999.dp),
                color = cs.primaryContainer,
            ) {}

            Row(modifier = Modifier.fillMaxWidth()) {
                ModeSegmentButton(
                    selected = activeMode == TapSettleMode.MERCHANT,
                    enabled = enabled,
                    label = TapSettleMode.MERCHANT.label,
                    glyph = { tint -> StorefrontGlyph(tint = tint) },
                    onClick = {
                        if (activeMode != TapSettleMode.MERCHANT) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMode(TapSettleMode.MERCHANT)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                ModeSegmentButton(
                    selected = activeMode == TapSettleMode.BUYER,
                    enabled = enabled,
                    label = TapSettleMode.BUYER.label,
                    glyph = { tint -> QrScanGlyph(tint = tint) },
                    onClick = {
                        if (activeMode != TapSettleMode.BUYER) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMode(TapSettleMode.BUYER)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ModeSegmentButton(
    selected: Boolean,
    enabled: Boolean,
    label: String,
    glyph: @Composable (Color) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> cs.onSurfaceVariant.copy(alpha = 0.45f)
            selected -> cs.onPrimaryContainer
            else -> cs.onSurfaceVariant
        },
        label = "modeTabColor",
    )
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                enabled = enabled,
                role = Role.Tab,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            glyph(contentColor)
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Sculpted 56dp Expressive POS Keypad (Tap backspace deletes 1, hold clears)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PosNumericKeypad(
    enabled: Boolean,
    onKeyPress: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "BACKSPACE"),
        )
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
            ) {
                row.forEach { key ->
                    KeypadButton(
                        key = key,
                        enabled = enabled,
                        onTap = { onKeyPress(key) },
                        onLongPress = if (key == "BACKSPACE") {
                            { onKeyPress("CLEAR") }
                        } else {
                            null
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadButton(
    key: String,
    enabled: Boolean,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "keypadScale",
    )
    val isBackspace = key == "BACKSPACE"
    val containerColor = if (isBackspace) cs.surfaceContainerHigh else cs.surfaceContainerLow

    Surface(
        modifier = modifier
            .height(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                },
                onLongClick = if (onLongPress != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                } else {
                    null
                },
            )
            .semantics {
                contentDescription = if (isBackspace) "Backspace digit, hold to clear" else "Key $key"
            },
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (pressed && enabled) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.35f),
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isBackspace) {
                BackspaceGlyph(tint = cs.onSurface)
            } else {
                Text(
                    text = key,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settlement Status Badges, Timeline, Router Badge, Token Avatar
// ---------------------------------------------------------------------------

@Composable
internal fun StageBadgePill(
    stage: PaymentStage,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val (bg, fg, label, isTerminalOk, isErrorState) = when (stage) {
        PaymentStage.CREATED -> StageVisual(cs.primaryContainer, cs.onPrimaryContainer, "READY FOR PAYER", false, false)
        PaymentStage.QUOTED -> StageVisual(cs.primaryContainer, cs.onPrimaryContainer, "QUOTE LOCKED", false, false)
        PaymentStage.SIGNED -> StageVisual(cs.primaryContainer, cs.onPrimaryContainer, "SIGNED", false, false)
        PaymentStage.SUBMITTED -> StageVisual(cs.secondaryContainer, cs.onSecondaryContainer, "BROADCASTING", false, false)
        PaymentStage.CONFIRMED -> StageVisual(sem.warningContainer, sem.onWarningContainer, "AUDITING LEDGER", false, false)
        PaymentStage.PAID -> StageVisual(sem.successContainer, sem.onSuccessContainer, "PAID ON-CHAIN", true, false)
        PaymentStage.UNDERPAID -> StageVisual(sem.warningContainer, sem.onWarningContainer, "UNDERPAID", false, true)
        PaymentStage.FAILED -> StageVisual(cs.errorContainer, cs.onErrorContainer, "FAILED", false, true)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                isTerminalOk -> CheckCircleGlyph(tint = bg, fillColor = fg, modifier = Modifier.size(14.dp))
                isErrorState -> AlertTriangleGlyph(tint = fg, modifier = Modifier.size(14.dp))
                else -> Canvas(modifier = Modifier.size(8.dp)) {
                    drawCircle(color = fg)
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
        }
    }
}

private data class StageVisual(
    val bg: Color,
    val fg: Color,
    val label: String,
    val isPaid: Boolean,
    val isAlert: Boolean,
)

@Composable
internal fun SettlementTimeline(
    stage: PaymentStage,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val milestones = remember {
        listOf("Invoice", "Quoted", "Signed", "Verified")
    }
    val activeStep = when (stage) {
        PaymentStage.CREATED -> 0
        PaymentStage.QUOTED -> 1
        PaymentStage.SIGNED, PaymentStage.SUBMITTED -> 2
        PaymentStage.CONFIRMED, PaymentStage.PAID, PaymentStage.UNDERPAID, PaymentStage.FAILED -> 3
    }
    val hasIssue = stage == PaymentStage.UNDERPAID || stage == PaymentStage.FAILED
    val isComplete = stage == PaymentStage.PAID

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            milestones.forEachIndexed { idx, _ ->
                val done = idx < activeStep || (idx == activeStep && isComplete)
                val current = idx == activeStep && !isComplete
                val dotColor = when {
                    hasIssue && idx == activeStep -> cs.error
                    done -> sem.success
                    current -> cs.primary
                    else -> cs.outlineVariant
                }
                Box(
                    modifier = Modifier.size(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) {
                        CheckCircleGlyph(tint = Color.White, fillColor = sem.success, modifier = Modifier.size(18.dp))
                    } else if (hasIssue && idx == activeStep) {
                        AlertTriangleGlyph(tint = cs.error, modifier = Modifier.size(18.dp))
                    } else {
                        Canvas(modifier = Modifier.size(if (current) 14.dp else 10.dp)) {
                            if (current) {
                                drawCircle(color = dotColor.copy(alpha = 0.28f), radius = size.minDimension / 2f)
                                drawCircle(color = dotColor, radius = size.minDimension * 0.30f)
                            } else {
                                drawCircle(color = dotColor, radius = size.minDimension * 0.42f)
                            }
                        }
                    }
                }
                if (idx < milestones.lastIndex) {
                    val lineDone = idx < activeStep
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (lineDone) sem.success else cs.outlineVariant.copy(alpha = 0.55f)),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            milestones.forEachIndexed { idx, title ->
                val active = idx <= activeStep
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (idx == activeStep) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        hasIssue && idx == activeStep -> cs.error
                        active -> cs.onSurface
                        else -> cs.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
internal fun RouterBadgeChip(
    routeMode: RouteMode,
    routerName: String?,
    topUpRequoted: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val label = when (routeMode) {
        RouteMode.USDC_DIRECT -> "SPL Direct"
        RouteMode.SOL_DIRECT_DEVNET -> "SOL Sandbox"
        RouteMode.JUP_V2_EXACT_IN -> "Jup V2 • ${routerName?.ifBlank { null } ?: "Metis"}"
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = cs.secondaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SparkleSwapGlyph(tint = cs.onSecondaryContainer, modifier = Modifier.size(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSecondaryContainer,
                )
            }
        }
        if (topUpRequoted) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = sem.successContainer,
            ) {
                Text(
                    text = "Auto-TopUp",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = sem.onSuccessContainer,
                )
            }
        }
    }
}

@Composable
internal fun TokenAvatarBadge(
    symbol: String,
    isRwa: Boolean,
    isNativeSol: Boolean,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val upper = symbol.trim().uppercase()
    val brush = when {
        upper == "USDC" -> Brush.linearGradient(listOf(Color(0xFF2775CA), Color(0xFF1A5499)))
        isNativeSol || upper == "SOL" -> Brush.linearGradient(listOf(Color(0xFF9945FF), Color(0xFF14F195)))
        isRwa -> Brush.linearGradient(listOf(cs.tertiary, cs.primary))
        else -> Brush.linearGradient(listOf(cs.primary, cs.primary.copy(alpha = 0.72f)))
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(brush),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = upper.take(3).ifEmpty { "?" },
            style = if (upper.length >= 3) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
        )
    }
}

@Composable
internal fun InvoiceMerchantBrandingBanner(
    profile: MerchantInvoiceSnapshot?,
    fallbackLabel: String,
    merchantDisplay: String,
    cluster: ClusterConfig,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val displayTitle = profile?.businessName?.takeIf { it.isNotBlank() } ?: fallbackLabel

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MerchantLogoAvatar(
            logoBase64 = profile?.logoBase64,
            businessName = displayTitle,
            size = if (compact) 38.dp else 46.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayTitle,
                style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (profile != null && profile.businessCategory.isNotBlank()) add(profile.businessCategory)
                if (profile != null && profile.taxId.isNotBlank()) add("ID ${profile.taxId}")
                add(merchantDisplay)
            }.joinToString(" • ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (cluster == ClusterConfig.DEVNET) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = sem.sandboxContainer,
            ) {
                Text(
                    text = "DEVNET",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = sem.onSandboxContainer,
                )
            }
        }
    }
}

@Composable
internal fun TapSettleErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = cs.errorContainer,
        border = BorderStroke(1.dp, cs.error.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AlertTriangleGlyph(tint = cs.onErrorContainer, modifier = Modifier.size(18.dp))
                Text(
                    text = message,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onErrorContainer,
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Dismiss",
                        color = cs.onErrorContainer,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = actionLabel,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Currency Picker Bottom Sheet (CoinGecko Live FX Rates)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CurrencyPickerSheet(
    selectedCurrency: FiatCurrency,
    rates: FiatRatesData?,
    isLoadingRates: Boolean,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Billing Currency",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Live settlement benchmark vs USDC & SOL",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onRefreshRates,
                    enabled = !isLoadingRates,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (isLoadingRates) "Syncing…" else "Refresh FX")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FiatCurrency.entries.forEach { cur ->
                    val selected = cur == selectedCurrency
                    val usdcRate = rates?.usdcRates?.get(cur)
                    val solRate = rates?.solRates?.get(cur)
                    Surface(
                        onClick = {
                            onSelectCurrency(cur)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.6f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                color = if (selected) cs.primary else cs.surfaceContainerHigh,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = cur.symbol,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) cs.onPrimary else cs.onSurface,
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${cur.displayCode} · ${formatCurrencyName(cur)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                )
                                val rateLine = buildList {
                                    if (usdcRate != null) add("1 USDC = ${TapSettleStateMachine.formatFiatAmount(cur, usdcRate)}")
                                    if (solRate != null) add("1 SOL = ${TapSettleStateMachine.formatFiatAmount(cur, solRate)}")
                                }.joinToString("  •  ").ifEmpty { "Tap Refresh FX to load live rate" }
                                Text(
                                    text = rateLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                CheckCircleGlyph(
                                    tint = cs.onPrimary,
                                    fillColor = cs.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoinGeckoAttributionChip(isOnchainDex = false)
                if (rates != null) {
                    Text(
                        text = if (rates.cached) "Cached" else "Live",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Merchant Setup Onboarding, Gate & Personal Upsell (Commercial / Personal)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MerchantSetupOnboardingCard(
    onStartMerchantCreation: (MerchantTier) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    var selectedTier by remember { mutableStateOf(MerchantTier.COMMERCIAL) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            cs.primary.copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                    ),
                )
                .padding(SolVeltSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.primaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            StorefrontGlyph(tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Finish Merchant Setup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        Text(
                            text = "Brand invoices, receipts & settlement wallet",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Later", color = cs.onSurfaceVariant)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
            ) {
                MerchantTierOptionChip(
                    tier = MerchantTier.COMMERCIAL,
                    selected = selectedTier == MerchantTier.COMMERCIAL,
                    onClick = { selectedTier = MerchantTier.COMMERCIAL },
                    modifier = Modifier.weight(1f),
                )
                MerchantTierOptionChip(
                    tier = MerchantTier.PERSONAL,
                    selected = selectedTier == MerchantTier.PERSONAL,
                    onClick = { selectedTier = MerchantTier.PERSONAL },
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = selectedTier.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )

            Button(
                onClick = { onStartMerchantCreation(selectedTier) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Text(
                    text = "Create Merchant Business Profile",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MerchantTierOptionChip(
    tier: MerchantTier,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (tier == MerchantTier.COMMERCIAL) "Commercial" else "Personal",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                maxLines = 1,
            )
            if (selected) {
                Spacer(Modifier.width(6.dp))
                CheckCircleGlyph(
                    tint = cs.onPrimary,
                    fillColor = cs.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun MerchantUpsellFooterCard(
    onOpenTierPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onOpenTierPicker,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SolVeltSpacing.lg, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = cs.secondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    StorefrontGlyph(tint = cs.onSecondaryContainer, modifier = Modifier.size(17.dp))
                }
            }
            Text(
                text = "Collecting payments? Create a Commercial or Personal Merchant account",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = cs.surfaceContainerHigh,
            ) {
                Text(
                    text = "Set up",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MerchantAccountGateCard(
    onStartMerchantCreation: (MerchantTier) -> Unit,
    onBackToPayCheckout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SolVeltSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(18.dp),
                color = cs.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    StorefrontGlyph(tint = cs.onPrimaryContainer, modifier = Modifier.size(26.dp))
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Merchant Account Required",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                )
                Text(
                    text = "Choose Commercial or Personal Merchant to unlock Collect POS, branded invoices, and verified shift receipts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
            ) {
                Button(
                    onClick = { onStartMerchantCreation(MerchantTier.COMMERCIAL) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                ) {
                    Text("Create Commercial Merchant", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { onStartMerchantCreation(MerchantTier.PERSONAL) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text("Create Personal Merchant", fontWeight = FontWeight.SemiBold)
                }
                TextButton(
                    onClick = onBackToPayCheckout,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("Back to Pay Checkout")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MerchantTierPickerSheet(
    onSelectTier: (MerchantTier) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = SolVeltSpacing.xl)
                .padding(bottom = SolVeltSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Create Merchant Account",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Choose how you want to collect Solana Pay settlements.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }

            MerchantTier.entries.forEach { tier ->
                Surface(
                    onClick = {
                        onDismiss()
                        onSelectTier(tier)
                    },
                    shape = RoundedCornerShape(24.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp)
                            .padding(SolVeltSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (tier == MerchantTier.COMMERCIAL) cs.primaryContainer else cs.secondaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                StorefrontGlyph(
                                    tint = if (tier == MerchantTier.COMMERCIAL) cs.onPrimaryContainer else cs.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = tier.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                            Text(
                                text = tier.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

