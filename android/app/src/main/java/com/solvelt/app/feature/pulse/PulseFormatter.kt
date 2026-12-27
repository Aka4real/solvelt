package com.solvelt.app.feature.pulse

import com.solvelt.app.core.solana.SolanaPda
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin formatting and deep-link helpers shared between Pulse Hub,
 * the Jetpack Glance widget, and JVM unit tests.
 */
object PulseFormatter {

    fun shortAddress(address: String): String {
        val trimmed = address.trim()
        return if (trimmed.length > 10) {
            "${trimmed.take(4)}…${trimmed.takeLast(4)}"
        } else {
            trimmed
        }
    }

    fun displayHandle(skrHandle: String?, walletAddress: String?): String {
        val cleanHandle = skrHandle?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanHandle != null) return cleanHandle
        val cleanAddr = walletAddress?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanAddr != null) return shortAddress(cleanAddr)
        return "Not connected"
    }

    fun formatUsd(amount: Double?): String {
        if (amount == null || !amount.isFinite()) return "—"
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        val roundedZero = abs(amount) < 0.005
        return if (roundedZero) {
            "$0.00"
        } else if (amount < 0.0) {
            "-$${formatter.format(abs(amount))}"
        } else {
            "$${formatter.format(amount)}"
        }
    }

    fun formatTokenPriceUsd(amount: Double?): String {
        if (amount == null || !amount.isFinite() || amount < 0.0) return "—"
        if (amount == 0.0 || amount >= 0.01) return formatUsd(amount)
        val decimals = if (amount >= 0.0001) 4 else 6
        return String.format(Locale.US, "$%.${decimals}f", amount)
    }

    fun formatSignedUsd(amount: Double?): String {
        if (amount == null || !amount.isFinite()) return "—"
        if (abs(amount) < 0.005) return "$0.00"
        val body = formatUsd(abs(amount))
        return if (amount > 0.0) "+$body" else "-$body"
    }

    fun formatSignedPct(pct: Double?): String {
        if (pct == null || !pct.isFinite()) return "—"
        if (abs(pct) < 0.005) return "0.00%"
        return String.format(Locale.US, "%+.2f%%", pct)
    }

    fun combinedPnlUsd(realizedUsd: Double?, unrealizedUsd: Double?): Double? {
        if (realizedUsd == null && unrealizedUsd == null) return null
        val r = realizedUsd?.takeIf { it.isFinite() } ?: 0.0
        val u = unrealizedUsd?.takeIf { it.isFinite() } ?: 0.0
        return r + u
    }

    fun formatUpdatedTime(isoTimestamp: String?): String? {
        val raw = isoTimestamp?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            val instant = Instant.parse(raw)
            DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
                .withZone(ZoneId.systemDefault())
                .format(instant)
        }.getOrNull()
    }

    fun buildRebalanceUri(mint: String): String = "solvelt://rebalance?mint=${mint.trim()}"

    fun parseRebalanceMint(rawUri: String?): String? {
        val cleaned = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parsed = runCatching { URI(cleaned) }.getOrNull() ?: return null
        if (!parsed.scheme.equals("solvelt", ignoreCase = true)) return null
        val route = parsed.host?.takeIf { it.isNotBlank() }
            ?: parsed.path?.trim('/')?.takeIf { it.isNotBlank() }
            ?: return null
        if (!route.equals("rebalance", ignoreCase = true)) return null

        val query = parsed.rawQuery ?: return null
        for (pair in query.split('&')) {
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            if (!key.equals("mint", ignoreCase = true)) continue
            val rawVal = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val decoded = runCatching {
                URLDecoder.decode(rawVal, StandardCharsets.UTF_8.name())
            }.getOrDefault(rawVal).trim()
            if (SolanaPda.isValidSolanaAddress(decoded)) {
                return decoded
            }
        }
        return null
    }

    const val HIDDEN_BALANCE_MASK = "••••••"

    fun maskIfHidden(value: String, hidden: Boolean): String =
        if (hidden) HIDDEN_BALANCE_MASK else value

    /**
     * Formats a token balance string for display, falling back to `balanceRaw / 10^decimals`
     * whenever `balance` is null, blank, or unparseable.
     */
    fun formatTokenBalance(
        balance: String?,
        balanceRaw: String?,
        decimals: Int,
        maxFractionDigits: Int = 4,
    ): String {
        val parsed = balance?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            runCatching { BigDecimal(raw) }.getOrNull()
        } ?: balanceRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            runCatching { BigDecimal(raw).movePointLeft(decimals.coerceAtLeast(0)) }.getOrNull()
        } ?: return "—"

        if (parsed.compareTo(BigDecimal.ZERO) == 0) return "0"
        val fractionDigits = maxFractionDigits.coerceAtLeast(0)
        val absVal = parsed.abs()
        val threshold = BigDecimal.ONE.movePointLeft(fractionDigits)
        if (absVal > BigDecimal.ZERO && absVal < threshold) {
            val formattedThreshold = threshold.stripTrailingZeros().toPlainString()
            return if (parsed.signum() < 0) ">-$formattedThreshold" else "<$formattedThreshold"
        }

        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = fractionDigits
            roundingMode = RoundingMode.DOWN
        }
        return formatter.format(parsed)
    }

    fun isPulseHomeUri(rawUri: String?): Boolean {
        val cleaned = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val parsed = runCatching { URI(cleaned) }.getOrNull() ?: return false
        if (!parsed.scheme.equals("solvelt", ignoreCase = true)) return false
        val route = parsed.host?.takeIf { it.isNotBlank() }
            ?: parsed.path?.trim('/')?.takeIf { it.isNotBlank() }
            ?: return false
        return route.equals("pulse", ignoreCase = true)
    }
}
