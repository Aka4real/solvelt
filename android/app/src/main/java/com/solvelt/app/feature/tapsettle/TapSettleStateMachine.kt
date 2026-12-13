package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.proxy.FiatCurrency
import com.solvelt.app.core.proxy.PosVerifyResponse
import com.solvelt.app.core.proxy.VerifyStatus
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Pure state-transition rules and exact fixed-point formatting for TapSettle invoices.
 *
 * Hard invariant: an invoice may NEVER enter [PaymentStage.PAID] unless on-chain confirmation AND
 * merchant USDC balance delta (`>= target`) are both verified.
 */
object TapSettleStateMachine {
    const val USDC_DECIMALS = 6

    private val ALLOWED_TRANSITIONS: Map<PaymentStage, Set<PaymentStage>> = mapOf(
        PaymentStage.CREATED to setOf(PaymentStage.QUOTED, PaymentStage.FAILED),
        PaymentStage.QUOTED to setOf(PaymentStage.QUOTED, PaymentStage.SIGNED, PaymentStage.FAILED),
        PaymentStage.SIGNED to setOf(PaymentStage.SUBMITTED, PaymentStage.FAILED),
        PaymentStage.SUBMITTED to setOf(PaymentStage.SUBMITTED, PaymentStage.CONFIRMED, PaymentStage.PAID, PaymentStage.FAILED),
        PaymentStage.CONFIRMED to setOf(PaymentStage.CONFIRMED, PaymentStage.PAID, PaymentStage.FAILED),
        PaymentStage.PAID to emptySet(),
        PaymentStage.FAILED to setOf(PaymentStage.QUOTED, PaymentStage.SUBMITTED, PaymentStage.FAILED),
    )

    fun canTransition(from: PaymentStage, to: PaymentStage): Boolean =
        to in (ALLOWED_TRANSITIONS[from] ?: emptySet())

    fun transition(invoice: TapSettleInvoice, to: PaymentStage): TapSettleInvoice {
        require(canTransition(invoice.stage, to)) {
            "Illegal TapSettle state transition: ${invoice.stage} -> $to"
        }
        return invoice.copy(stage = to)
    }

    /**
     * Authoritative client-side settlement gate. Never trusts `SUBMITTED` or unverified `CONFIRMED`
     * transactions (e.g. memo-only spoof transactions with 0 USDC balance delta).
     */
    fun canMarkPaid(verify: PosVerifyResponse): Boolean {
        if (!verify.confirmed || !verify.verifiedPaid) return false
        if (verify.status != VerifyStatus.PAID) return false
        val observed = verify.observedDeltaRaw.trim().toBigIntegerOrNull() ?: return false
        val expected = verify.expectedMinUsdcRaw.trim().toBigIntegerOrNull() ?: return false
        return expected > BigInteger.ZERO && observed >= expected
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
}
