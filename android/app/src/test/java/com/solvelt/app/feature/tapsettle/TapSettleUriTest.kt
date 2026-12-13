package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TapSettleUriTest {
    @Test
    fun buildsAndParsesClusterAwareSolanaPayUris() {
        val devnetUri = TapSettleUri.buildSolanaPayUri(
            merchantAddress = DEMO_MERCHANT_ADDRESS,
            usdcAmount = "18.164909",
            usdcMint = ClusterConfig.DEVNET.usdcMint,
            message = "Invoice SV-ABC123",
        )
        val parsedDevnet = TapSettleUri.parseSolanaPayUri(devnetUri)
        assertNotNull(parsedDevnet)
        assertEquals(DEMO_MERCHANT_ADDRESS, parsedDevnet?.recipient)
        assertEquals("18.164909", parsedDevnet?.amount)
        assertEquals(ClusterConfig.DEVNET.usdcMint, parsedDevnet?.splToken)
        assertEquals("SolVelt Merchant", parsedDevnet?.label)
        assertEquals("Invoice SV-ABC123", parsedDevnet?.message)

        val mainnetUri = TapSettleUri.buildSolanaPayUri(
            merchantAddress = DEMO_MERCHANT_ADDRESS,
            usdcAmount = "25",
            usdcMint = ClusterConfig.MAINNET.usdcMint,
            message = "Invoice SV-XYZ",
        )
        assertEquals(ClusterConfig.MAINNET.usdcMint, TapSettleUri.parseSolanaPayUri(mainnetUri)?.splToken)
    }

    @Test
    fun rejectsInvalidPayUri() {
        assertNull(TapSettleUri.parseSolanaPayUri("https://example.com"))
        assertNull(TapSettleUri.parseSolanaPayUri("solana:not-valid"))
    }
}
