package com.solvelt.app.feature.pulse

import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PulseHoldingDto
import com.solvelt.app.core.network.TopCryptoMoverDto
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

    private const val NON_DUST_USD_THRESHOLD = 0.01

    /**
     * Resolves the top crypto mover consistently across Pulse Hub and the Glance widget:
     * 1) Prefer server-provided [existingMover] when valid and finite.
     * 2) Otherwise scan Mainnet [holdings], preferring non-dust (`valueUsd >= 0.01`) entries
     *    by largest `|h24PriceChangePercentage|`; fall back to any holding with finite 24h change.
     * 3) If still null (e.g. Devnet wallet with no Mainnet balances), derive the live mover
     *    from [devnetTokens] using `h24PriceChangePercentage`.
     */
    fun resolveTopCryptoMover(
        existingMover: TopCryptoMoverDto?,
        holdings: List<PulseHoldingDto>,
        devnetTokens: List<LiquidTokenDto> = emptyList(),
    ): TopCryptoMoverDto? {
        if (
            existingMover != null &&
            existingMover.mint.isNotBlank() &&
            existingMover.symbol.isNotBlank() &&
            existingMover.change24hPct.isFinite()
        ) {
            return existingMover
        }

        val holdingCandidates = holdings.mapNotNull { h ->
            val mint = h.mint.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val pct = h.h24PriceChangePercentage?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
                ?: return@mapNotNull null
            val valueUsd = h.valueUsd?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val symbol = h.symbol.trim().ifBlank { h.name.trim().ifBlank { mint.take(4) } }
            val name = h.name.trim().ifBlank { symbol }
            Triple(
                TopCryptoMoverDto(
                    mint = mint,
                    symbol = symbol,
                    name = name,
                    change24hPct = pct,
                    priceUsd = h.priceUsd?.trim()?.takeIf { it.isNotEmpty() },
                    valueUsd = h.valueUsd?.trim()?.takeIf { it.isNotEmpty() },
                ),
                valueUsd,
                abs(pct),
            )
        }

        pickTopMoverCandidate(holdingCandidates)?.let { return it }

        val devnetCandidates = devnetTokens.mapNotNull { token ->
            val mint = token.mint.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val pct = token.h24PriceChangePercentage?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
                ?: return@mapNotNull null
            val valueUsd = token.valueUsd?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val symbol = token.symbol.trim().ifBlank { token.name.trim().ifBlank { mint.take(4) } }
            val name = token.name.trim().ifBlank { symbol }
            Triple(
                TopCryptoMoverDto(
                    mint = mint,
                    symbol = symbol,
                    name = name,
                    change24hPct = pct,
                    priceUsd = token.priceUsd?.trim()?.takeIf { it.isNotEmpty() },
                    valueUsd = token.valueUsd?.trim()?.takeIf { it.isNotEmpty() },
                ),
                valueUsd,
                abs(pct),
            )
        }

        return pickTopMoverCandidate(devnetCandidates)
    }

    private fun pickTopMoverCandidate(
        candidates: List<Triple<TopCryptoMoverDto, Double?, Double>>,
    ): TopCryptoMoverDto? {
        if (candidates.isEmpty()) return null
        val nonDust = candidates.filter { it.second != null && it.second!! >= NON_DUST_USD_THRESHOLD }
        val pool = if (nonDust.isNotEmpty()) nonDust else candidates
        return pool.maxWithOrNull(
            compareBy<Triple<TopCryptoMoverDto, Double?, Double>> { it.third }
                .thenBy { it.second ?: Double.NEGATIVE_INFINITY },
        )?.first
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
