package com.solvelt.app.core.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClusterConfigTest {
    @Test
    fun devnetIsDefaultAndMapsStrictly() {
        assertEquals(ClusterConfig.DEVNET, ClusterConfig.DEFAULT)
        assertEquals("https://api.devnet.solana.com", ClusterConfig.DEVNET.rpcUrl)
        assertEquals("4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU", ClusterConfig.DEVNET.usdcMint)
    }

    @Test
    fun mainnetUsesProxyAndMainnetMint() {
        assertTrue(PROXY_BASE_URL.startsWith("https://"))
        assertFalse(PROXY_BASE_URL.contains("example.workers.dev"))
        assertEquals("$PROXY_BASE_URL/rpc?cluster=mainnet", PROXY_RPC_URL)
        assertEquals(PROXY_RPC_URL, ClusterConfig.MAINNET.rpcUrl)
        assertEquals("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", ClusterConfig.MAINNET.usdcMint)
    }

    @Test
    fun explorerLinksCarryCluster() {
        assertEquals("https://explorer.solana.com/tx/abc?cluster=devnet", ClusterConfig.DEVNET.explorerTxUrl("abc"))
        assertEquals("https://explorer.solana.com/tx/abc", ClusterConfig.MAINNET.explorerTxUrl("abc"))
    }
}
