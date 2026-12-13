package com.solvelt.app.feature.lensrug

import com.solvelt.app.core.cluster.ClusterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MintExtractorTest {

    @Test
    fun extractsMintsFromSupportedDexUrlsAndSolanaUris() {
        val nvdax = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh"
        val bonk = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        val gtavi = "5qPbSaTb4FQCT7dMyRUW2K3PRsN1XRxoRGz2sRCHGvq9"

        assertEquals(
            nvdax,
            MintExtractor.extractPrimaryMint("https://pump.fun/coin/$nvdax"),
        )
        assertEquals(
            bonk,
            MintExtractor.extractPrimaryMint("https://dexscreener.com/solana/$bonk"),
        )
        assertEquals(
            gtavi,
            MintExtractor.extractPrimaryMint("https://www.geckoterminal.com/solana/tokens/$gtavi"),
        )
        assertEquals(
            nvdax,
            MintExtractor.extractPrimaryMint("https://jup.ag/swap/USDC-$nvdax"),
        )
        assertEquals(
            nvdax,
            MintExtractor.extractPrimaryMint("https://jup.ag/tokens/$nvdax"),
        )
        assertEquals(
            ClusterConfig.MAINNET.usdcMint,
            MintExtractor.extractPrimaryMint(
                "solana:G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY?amount=10&spl-token=${ClusterConfig.MAINNET.usdcMint}",
            ),
        )
    }

    @Test
    fun extractsMintFromNoisyOcrTextAndRejectsProgramIdsAndGarbage() {
        val nvdax = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh"
        val noisyOcr = """
            NVIDIA xStock (NVDAx)
            Program: TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA
            Contract: $nvdax
            24h Vol $2.3M | Slippage 1%
        """.trimIndent()
        assertEquals(nvdax, MintExtractor.extractPrimaryMint(noisyOcr))

        assertNull(MintExtractor.extractPrimaryMint("hello world no mint here"))
        assertNull(MintExtractor.extractPrimaryMint("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"))
        assertNull(MintExtractor.extractPrimaryMint("0OIlInvalidBase58Address123456789012345678"))
    }
}
