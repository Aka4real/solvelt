package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TapSettleUriTest {
    @Test
    fun buildsAndParsesClusterAwareAndSkrSolanaPayUris() {
        val devnetUri = TapSettleUri.buildSolanaPayUri(
            merchant = DEMO_MERCHANT_ADDRESS,
            usdcAmount = "18.164909",
            usdcMint = ClusterConfig.DEVNET.usdcMint,
            label = "SolVelt Merchant",
            memo = "SV-ABC123",
        )
        val parsedDevnet = TapSettleUri.parseSolanaPayUri(devnetUri)
        assertNotNull(parsedDevnet)
        assertEquals(DEMO_MERCHANT_ADDRESS, parsedDevnet?.recipient)
        assertEquals("18.164909", parsedDevnet?.amount)
        assertEquals(ClusterConfig.DEVNET.usdcMint, parsedDevnet?.splToken)
        assertEquals("SolVelt Merchant", parsedDevnet?.label)
        assertEquals("SV-ABC123", parsedDevnet?.memo)

        val skrUri = TapSettleUri.buildSolanaPayUri(
            merchant = "SolVelt.SKR",
            usdcAmount = "25",
            usdcMint = ClusterConfig.MAINNET.usdcMint,
            label = "solvelt.skr",
            memo = "SV-XYZ999",
        )
        val parsedSkr = TapSettleUri.parseSolanaPayUri(skrUri)
        assertEquals("solvelt.skr", parsedSkr?.recipient)
        assertEquals(ClusterConfig.MAINNET.usdcMint, parsedSkr?.splToken)
        assertEquals("SV-XYZ999", parsedSkr?.memo)
    }

    @Test
    fun rejectsInvalidPayUri() {
        assertNull(TapSettleUri.parseSolanaPayUri("https://example.com"))
        assertNull(TapSettleUri.parseSolanaPayUri("solana:not-valid"))
        assertNull(TapSettleUri.parseSolanaPayUri("solana:-bad.skr?amount=5"))
    }
}
