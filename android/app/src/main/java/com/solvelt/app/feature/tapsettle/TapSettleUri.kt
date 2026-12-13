package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.solana.SolanaPda
import java.net.URLDecoder
import java.net.URLEncoder

data class ParsedSolanaPayUri(
    val recipient: String,
    val amount: String?,
    val splToken: String?,
    val label: String?,
    val memo: String?,
)

/**
 * Pure-Kotlin Solana Pay URI builder and parser supporting both raw 32-byte Base58 pubkeys
 * and `.skr` Seeker domain recipients (`memo=<invoiceId>`).
 */
object TapSettleUri {
    private val SKR_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.skr$", RegexOption.IGNORE_CASE)

    fun isValidSkrDomain(input: String): Boolean = SKR_REGEX.matches(input.trim())

    fun isValidMerchantInput(input: String): Boolean {
        val trimmed = input.trim()
        return SolanaPda.isValidSolanaAddress(trimmed) || isValidSkrDomain(trimmed)
    }

    fun buildSolanaPayUri(
        merchant: String,
        usdcAmount: String,
        usdcMint: String,
        label: String = "SolVelt Merchant",
        memo: String,
    ): String {
        val trimmedMerchant = merchant.trim()
        require(isValidMerchantInput(trimmedMerchant)) { "Invalid merchant address or .skr domain" }
        require(SolanaPda.isValidSolanaAddress(usdcMint.trim())) { "Invalid USDC mint" }
        val cleanRecipient = if (isValidSkrDomain(trimmedMerchant)) {
            trimmedMerchant.lowercase()
        } else {
            trimmedMerchant
        }
        val params = listOf(
            "amount" to encodeParam(usdcAmount.trim()),
            "spl-token" to encodeParam(usdcMint.trim()),
            "label" to encodeParam(label.ifBlank { "SolVelt Merchant" }),
            "memo" to encodeParam(memo.trim()),
        ).joinToString("&") { (k, v) -> "$k=$v" }
        return "solana:$cleanRecipient?$params"
    }

    fun parseSolanaPayUri(raw: String): ParsedSolanaPayUri? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("solana:", ignoreCase = true)) return null
        val rest = trimmed.substringAfter(':')
        val qIndex = rest.indexOf('?')
        val recipient = (if (qIndex >= 0) rest.substring(0, qIndex) else rest).trim()
        if (!isValidMerchantInput(recipient)) return null

        val normalizedRecipient = if (isValidSkrDomain(recipient)) recipient.lowercase() else recipient
        val queryMap = if (qIndex >= 0 && qIndex + 1 < rest.length) {
            rest.substring(qIndex + 1)
                .split('&')
                .mapNotNull { pair ->
                    if (pair.isBlank()) return@mapNotNull null
                    val eq = pair.indexOf('=')
                    if (eq <= 0) return@mapNotNull null
                    val k = decodeParam(pair.substring(0, eq)).lowercase()
                    val v = decodeParam(pair.substring(eq + 1))
                    k to v
                }
                .toMap()
        } else {
            emptyMap()
        }

        val memoValue = queryMap["memo"]?.takeIf { it.isNotBlank() }
            ?: queryMap["message"]?.takeIf { it.isNotBlank() }

        return ParsedSolanaPayUri(
            recipient = normalizedRecipient,
            amount = queryMap["amount"]?.takeIf { it.isNotBlank() },
            splToken = queryMap["spl-token"]?.takeIf { it.isNotBlank() },
            label = queryMap["label"]?.takeIf { it.isNotBlank() },
            memo = memoValue,
        )
    }

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun decodeParam(value: String): String =
        URLDecoder.decode(value, Charsets.UTF_8.name())
}
