package com.solvelt.app.feature.lensrug

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.solana.SolanaPda
import java.net.URLDecoder

data class LensRugDemoPreset(
    val symbol: String,
    val mint: String,
    val badge: String,
)

/**
 * Pure-Kotlin extractor for Solana SPL mints inside QR payloads, Share Sheet URLs, and ML Kit OCR text.
 * Understands `solana:`, `pump.fun`, `dexscreener.com/solana/`, `geckoterminal.com/solana/`,
 * `jup.ag`, `solscan.io`, `birdeye.so`, and raw Base58 mint addresses (`\b[1-9A-HJ-NP-Za-km-z]{32,44}\b`).
 */
object MintExtractor {
    private val BASE58_CANDIDATE_REGEX = Regex("\\b[1-9A-HJ-NP-Za-km-z]{32,44}\\b")
    private val PUMP_FUN_REGEX = Regex("https?://(?:www\\.)?pump\\.fun/(?:coin/)?([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE)
    private val DEXSCREENER_REGEX = Regex("https?://(?:www\\.)?dexscreener\\.com/solana/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE)
    private val GECKOTERMINAL_REGEX = Regex("https?://(?:www\\.)?geckoterminal\\.com/solana/(?:tokens|pools)/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE)
    private val JUP_PATH_REGEX = Regex("https?://(?:www\\.)?jup\\.ag/(?:tokens|swap)/([^?&#\\s]+)", RegexOption.IGNORE_CASE)
    private val SOLSCAN_BIRDEYE_REGEX = Regex("https?://(?:www\\.)?(?:solscan\\.io/token|birdeye\\.so/token|explorer\\.solana\\.com/address)/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE)
    private val QUERY_MINT_PARAM_REGEX = Regex("(?:spl-token|outputMint|mint|token)=([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE)

    private val EXCLUDED_PROGRAM_IDS = setOf(
        SolanaPda.SYSTEM_PROGRAM_ID_BASE58,
        SolanaPda.TOKEN_PROGRAM_ID_BASE58,
        SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID_BASE58,
        "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb", // Token-2022 program ID
        "SysvarRent111111111111111111111111111111111",
        "SysvarC1ock11111111111111111111111111111111",
        "ComputeBudget111111111111111111111111111111",
        "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4",
    )

    val DEMO_PRESETS: List<LensRugDemoPreset> = listOf(
        LensRugDemoPreset(
            symbol = "NVDAx",
            mint = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh",
            badge = "Verified RWA",
        ),
        LensRugDemoPreset(
            symbol = "USDC",
            mint = ClusterConfig.MAINNET.usdcMint,
            badge = "Regulated USD",
        ),
        LensRugDemoPreset(
            symbol = "JUP",
            mint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            badge = "DeFi",
        ),
        LensRugDemoPreset(
            symbol = "BONK",
            mint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
            badge = "Safe",
        ),
        LensRugDemoPreset(
            symbol = "GTAVI",
            mint = "5qPbSaTb4FQCT7dMyRUW2K3PRsN1XRxoRGz2sRCHGvq9",
            badge = "High Risk",
        ),
    )

    fun extractPrimaryMint(raw: String?): String? = extractAllMints(raw).firstOrNull()

    fun extractAllMints(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()

        val found = LinkedHashSet<String>()

        fun addIfValid(candidate: String?) {
            val cleaned = candidate?.trim() ?: return
            if (cleaned in EXCLUDED_PROGRAM_IDS) return
            if (SolanaPda.isValidSolanaAddress(cleaned)) {
                found.add(cleaned)
            }
        }

        // 1. Solana Pay URI (`solana:<recipient>?spl-token=<mint>&...`)
        extractFromSolanaPayUri(text, ::addIfValid)

        // 2. Explicit DEX / explorer query params (`spl-token=`, `outputMint=`, `mint=`)
        QUERY_MINT_PARAM_REGEX.findAll(text).forEach { match ->
            addIfValid(match.groupValues.getOrNull(1))
        }

        // 3. Recognized Solana token URLs (pump.fun, dexscreener, geckoterminal, jup.ag, solscan/birdeye)
        PUMP_FUN_REGEX.findAll(text).forEach { addIfValid(it.groupValues.getOrNull(1)) }
        DEXSCREENER_REGEX.findAll(text).forEach { addIfValid(it.groupValues.getOrNull(1)) }
        GECKOTERMINAL_REGEX.findAll(text).forEach { addIfValid(it.groupValues.getOrNull(1)) }
        SOLSCAN_BIRDEYE_REGEX.findAll(text).forEach { addIfValid(it.groupValues.getOrNull(1)) }

        JUP_PATH_REGEX.findAll(text).forEach { match ->
            val segment = match.groupValues.getOrNull(1).orEmpty()
            // Handles `jup.ag/tokens/<mint>`, `jup.ag/swap/SOL-<mint>`, `jup.ag/swap/<mintA>-<mintB>`
            val parts = segment.split('-').asReversed()
            for (part in parts) {
                addIfValid(part)
            }
        }

        // 4. Generic Base58 Solana public keys from raw paste or OCR scan lines
        BASE58_CANDIDATE_REGEX.findAll(text).forEach { match ->
            addIfValid(match.value)
        }

        return found.toList()
    }

    private fun extractFromSolanaPayUri(text: String, onMint: (String?) -> Unit) {
        val solanaStart = text.indexOf("solana:", ignoreCase = true)
        if (solanaStart < 0) return
        val slice = text.substring(solanaStart + 7).substringBefore(' ').substringBefore('\n')
        val qIdx = slice.indexOf('?')
        val recipient = if (qIdx >= 0) slice.substring(0, qIdx) else slice
        if (qIdx >= 0 && qIdx + 1 < slice.length) {
            val query = slice.substring(qIdx + 1)
            query.split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val key = runCatching {
                        URLDecoder.decode(pair.substring(0, eq), Charsets.UTF_8.name())
                    }.getOrDefault("").lowercase()
                    val valDecoded = runCatching {
                        URLDecoder.decode(pair.substring(eq + 1), Charsets.UTF_8.name())
                    }.getOrDefault("")
                    if (key == "spl-token" || key == "mint") {
                        onMint(valDecoded)
                    }
                }
            }
        }
        // Only fall back to recipient if spl-token wasn't a non-USDC meme token
        onMint(recipient)
    }
}
