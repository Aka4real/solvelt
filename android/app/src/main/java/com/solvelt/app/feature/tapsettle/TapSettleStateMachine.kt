package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.VerifyReceiptResponseDto
import com.solvelt.app.core.network.VerifyReceiptStatus
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Pure state-transition rules, keypad input reducer, and fixed-point token math for TapSettle.
 *
 * Hard invariant: an invoice may NEVER enter [PaymentStage.PAID] unless `/v1/pos/verify-receipt`
 * reports status `PAID` AND confirmed on-chain received delta (`>= minExpectedAtomic`) proves it.
 */
object TapSettleStateMachine {
    const val USDC_DECIMALS = 6

    private val ALLOWED_TRANSITIONS: Map<PaymentStage, Set<PaymentStage>> = mapOf(
        PaymentStage.CREATED to setOf(PaymentStage.QUOTED, PaymentStage.SUBMITTED, PaymentStage.FAILED),
        PaymentStage.QUOTED to setOf(PaymentStage.QUOTED, PaymentStage.SIGNED, PaymentStage.FAILED),
        PaymentStage.SIGNED to setOf(PaymentStage.SUBMITTED, PaymentStage.FAILED),
        PaymentStage.SUBMITTED to setOf(
            PaymentStage.SUBMITTED,
            PaymentStage.CONFIRMED,
            PaymentStage.PAID,
            PaymentStage.UNDERPAID,
            PaymentStage.FAILED,
        ),
        PaymentStage.CONFIRMED to setOf(
            PaymentStage.CONFIRMED,
            PaymentStage.PAID,
            PaymentStage.UNDERPAID,
            PaymentStage.FAILED,
        ),
        PaymentStage.UNDERPAID to setOf(
            PaymentStage.CREATED,
            PaymentStage.QUOTED,
            PaymentStage.CONFIRMED,
            PaymentStage.PAID,
            PaymentStage.UNDERPAID,
            PaymentStage.FAILED,
        ),
        PaymentStage.PAID to emptySet(),
        PaymentStage.FAILED to setOf(
            PaymentStage.CREATED,
            PaymentStage.QUOTED,
            PaymentStage.SUBMITTED,
            PaymentStage.FAILED,
        ),
    )

    fun canTransition(from: PaymentStage, to: PaymentStage): Boolean =
        to in (ALLOWED_TRANSITIONS[from] ?: emptySet())

    fun transition(invoice: TapSettleInvoice, to: PaymentStage): TapSettleInvoice {
        require(canTransition(invoice.stage, to)) {
            "Illegal TapSettle state transition: ${invoice.stage} -> $to"
        }
        return invoice.copy(stage = to)
    }

    /** Formats an atomic base-unit amount with the correct decimals and ticker for SOL or USDC. */
    fun formatSettlementAmount(rawAtomic: String, isSol: Boolean): String =
        if (isSol) {
            "${formatRawTokenAmount(rawAtomic, 9)} SOL"
        } else {
            "${formatRawTokenAmount(rawAtomic, USDC_DECIMALS)} USDC"
        }

    /**
     * Authoritative client-side settlement gate. Never trusts `SUBMITTED`, `PENDING`, `UNDERPAID`,
     * or `PAID` responses whose `receivedAtomic` is strictly below `minExpectedAtomic`.
     */
    fun canMarkPaid(verify: VerifyReceiptResponseDto, minExpectedAtomic: String): Boolean {
        if (verify.status != VerifyReceiptStatus.PAID) return false
        val received = verify.receivedAtomic.trim().toBigIntegerOrNull() ?: return false
        val expected = minExpectedAtomic.trim().toBigIntegerOrNull() ?: return false
        return expected > BigInteger.ZERO && received >= expected
    }

    fun computeIndicativeUsdcRaw(fiatAmount: Double, usdcFiatRate: Double): BigInteger {
        if (!fiatAmount.isFinite() || fiatAmount <= 0.0 || !usdcFiatRate.isFinite() || usdcFiatRate <= 0.0) {
            return BigInteger.ZERO
        }
        val scaled = BigDecimal.valueOf(fiatAmount)
            .divide(BigDecimal.valueOf(usdcFiatRate), 12, RoundingMode.HALF_UP)
            .multiply(BigDecimal.TEN.pow(USDC_DECIMALS))
            .setScale(0, RoundingMode.CEILING)
            .toBigInteger()
        return scaled.max(BigInteger.ONE)
    }

    fun computeIndicativeUsdc(fiatAmount: Double, usdcFiatRate: Double): String {
        val raw = computeIndicativeUsdcRaw(fiatAmount, usdcFiatRate)
        return formatRawTokenAmount(raw.toString(), USDC_DECIMALS)
    }

    fun parseUsdcDisplayToAtomic(amountStr: String): BigInteger {
        val trimmed = amountStr.trim()
        if (trimmed.isEmpty()) return BigInteger.ZERO
        val bd = runCatching { BigDecimal(trimmed) }.getOrNull() ?: return BigInteger.ZERO
        if (bd <= BigDecimal.ZERO) return BigInteger.ZERO
        val scaled = bd.movePointRight(USDC_DECIMALS).setScale(0, RoundingMode.CEILING).toBigInteger()
        return scaled.max(BigInteger.ZERO)
    }

    /** Exact BigInteger base-unit decimal formatting without floating-point rounding drift. */
    fun formatRawTokenAmount(raw: String, decimals: Int = USDC_DECIMALS): String {
        val trimmed = raw.trim()
        if (!Regex("^-?\\d+$").matches(trimmed)) return "0"
        val negative = trimmed.startsWith("-")
        val digits = if (negative) trimmed.substring(1) else trimmed
        val normalized = BigInteger(digits).toString()
        if (normalized == "0") return "0"
        if (decimals <= 0) return (if (negative) "-" else "") + normalized
        val padded = normalized.padStart(decimals + 1, '0')
        val intPart = padded.substring(0, padded.length - decimals)
        val fracPart = padded.substring(padded.length - decimals).trimEnd('0')
        val sign = if (negative) "-" else ""
        return if (fracPart.isEmpty()) "$sign$intPart" else "$sign$intPart.$fracPart"
    }

    fun formatFiatAmount(currency: FiatCurrency, amount: Double): String {
        val symbols = DecimalFormatSymbols(Locale.US)
        val hasFraction = kotlin.math.abs(amount - kotlin.math.round(amount)) > 1e-6
        val pattern = if (hasFraction) "#,##0.00" else "#,##0"
        val formatted = DecimalFormat(pattern, symbols).format(amount)
        return "${currency.symbol}$formatted"
    }

    /** Pure numeric keypad reducer for Merchant POS input (`0`-`9`, `.`, `BACKSPACE`, `CLEAR`). */
    fun applyKeypadPress(current: String, key: String): String {
        return when (key) {
            "CLEAR" -> ""
            "BACKSPACE" -> if (current.isEmpty()) "" else current.dropLast(1)
            "." -> {
                if (current.contains('.')) {
                    current
                } else if (current.isEmpty()) {
                    "0."
                } else {
                    "$current."
                }
            }
            in "0".."9" -> {
                if (current == "0") {
                    key
                } else if (current.contains('.')) {
                    val frac = current.substringAfter('.')
                    if (frac.length >= 2) current else current + key
                } else {
                    if (current.length >= 10) current else current + key
                }
            }
            else -> current
        }
    }

    data class InvoiceAmountBreakdown(
        val subtotalFiat: Double,
        val taxRateBps: Int,
        val taxFiat: Double,
        val tipPercent: Int,
        val tipFiat: Double,
        val grossTotalFiat: Double,
        val splitCount: Int,
        val perSplitFiat: Double,
    )

    /**
     * Fixed-point calculation for POS subtotal + optional automatic tax/VAT + tip + check splitting.
     * Both tax and tip are computed on [baseFiatAmount] before equal split division.
     */
    fun computeInvoiceBreakdown(
        baseFiatAmount: Double,
        taxRateBps: Int = 0,
        tipPercent: Int = 0,
        splitCount: Int = 1,
    ): InvoiceAmountBreakdown {
        val safeSplit = splitCount.coerceIn(1, 16)
        val safeTip = tipPercent.coerceIn(0, 100)
        val safeTaxBps = taxRateBps.coerceIn(0, 5000)
        if (!baseFiatAmount.isFinite() || baseFiatAmount <= 0.0) {
            return InvoiceAmountBreakdown(
                subtotalFiat = 0.0,
                taxRateBps = safeTaxBps,
                taxFiat = 0.0,
                tipPercent = safeTip,
                tipFiat = 0.0,
                grossTotalFiat = 0.0,
                splitCount = safeSplit,
                perSplitFiat = 0.0,
            )
        }
        val baseBd = BigDecimal.valueOf(baseFiatAmount)
        val taxBd = baseBd
            .multiply(BigDecimal.valueOf(safeTaxBps.toLong()))
            .divide(BigDecimal.valueOf(10_000L), 8, RoundingMode.HALF_UP)
        val tipBd = baseBd
            .multiply(BigDecimal.valueOf(safeTip.toLong()))
            .divide(BigDecimal.valueOf(100L), 8, RoundingMode.HALF_UP)
        val grossBd = baseBd.add(taxBd).add(tipBd)
        val perSplitBd = if (safeSplit == 1) {
            grossBd
        } else {
            grossBd.divide(BigDecimal.valueOf(safeSplit.toLong()), 8, RoundingMode.HALF_UP)
        }
        return InvoiceAmountBreakdown(
            subtotalFiat = baseBd.toDouble(),
            taxRateBps = safeTaxBps,
            taxFiat = taxBd.toDouble(),
            tipPercent = safeTip,
            tipFiat = tipBd.toDouble(),
            grossTotalFiat = grossBd.toDouble(),
            splitCount = safeSplit,
            perSplitFiat = perSplitBd.toDouble(),
        )
    }

    /**
     * Fixed-point calculation for POS tip percentage and equal check splitting.
     */
    fun computeTippedSplitFiatAmount(
        baseFiatAmount: Double,
        tipPercent: Int,
        splitCount: Int,
    ): Double {
        if (!baseFiatAmount.isFinite() || baseFiatAmount <= 0.0) return 0.0
        val safeTip = tipPercent.coerceIn(0, 100)
        val safeSplit = splitCount.coerceIn(1, 16)
        if (safeTip == 0 && safeSplit == 1) return baseFiatAmount
        return BigDecimal.valueOf(baseFiatAmount)
            .multiply(BigDecimal.valueOf(100L + safeTip))
            .divide(BigDecimal.valueOf(100L * safeSplit), 8, RoundingMode.HALF_UP)
            .toDouble()
    }
}
