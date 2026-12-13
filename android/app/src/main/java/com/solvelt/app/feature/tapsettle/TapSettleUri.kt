package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.solana.SolanaPda
import java.net.URLDecoder
import java.net.URLEncoder

data class ParsedSolanaPayUri(
    val recipient: String,
    val amount: String?,
    val splToken: String?,
    val label: String?,
    val message: String?,
)

/** Pure-Kotlin Solana Pay URI builder and parser (JVM-testable without `android.net.Uri`). */
object TapSettleUri {
    fun buildSolanaPayUri(
        merchantAddress: String,
        usdcAmount: String,
        usdcMint: String,
        label: String = "SolVelt Merchant",
        message: String,
    ): String {
        require(SolanaPda.isValidSolanaAddress(merchantAddress)) { "Invalid merchant address" }
        require(SolanaPda.isValidSolanaAddress(usdcMint)) { "Invalid USDC mint" }
        val params = listOf(
            "amount" to encodeParam(usdcAmount.trim()),
            "spl-token" to encodeParam(usdcMint.trim()),
            "label" to encodeParam(label),
            "message" to encodeParam(message),
        ).joinToString("&") { (k, v) -> "$k=$v" }
        return "solana:${merchantAddress.trim()}?$params"
    }

    fun parseSolanaPayUri(raw: String): ParsedSolanaPayUri? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("solana:", ignoreCase = true)) return null
        val rest = trimmed.substringAfter(':')
        val qIndex = rest.indexOf('?')
        val recipient = (if (qIndex >= 0) rest.substring(0, qIndex) else rest).trim()
        if (!SolanaPda.isValidSolanaAddress(recipient)) return null

        val queryMap = if (qIndex >= 0 && qIndex + 1 < rest.length) {
            rest.substring(qIndex + 1)
                .split('&')
                .mapNotNull { pair ->
                    if (pair.isBlank()) return@mapNotNull null
                    val eq = pair.indexOf('=')
                    if (eq <= 0) return@mapNotNull null
                    val k = decodeParam(pair.substring(0, eq))
                    val v = decodeParam(pair.substring(eq + 1))
                    k to v
                }
                .toMap()
        } else {
            emptyMap()
        }

        return ParsedSolanaPayUri(
            recipient = recipient,
            amount = queryMap["amount"],
            splToken = queryMap["spl-token"],
            label = queryMap["label"],
            message = queryMap["message"],
        )
    }

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun decodeParam(value: String): String =
        URLDecoder.decode(value, Charsets.UTF_8.name())
}
