package com.solvelt.app.feature.pulse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseFormatterTest {

    private val nvdaxMint = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh"
    private val sampleWallet = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"

    @Test
    fun formatsHandlesAndAddresses() {
        assertEquals("Ho5v…bjfU", PulseFormatter.shortAddress(sampleWallet))
        assertEquals("solvelt.skr", PulseFormatter.displayHandle("  solvelt.skr ", sampleWallet))
        assertEquals("Ho5v…bjfU", PulseFormatter.displayHandle("  ", sampleWallet))
        assertEquals("Not connected", PulseFormatter.displayHandle(null, null))
    }

    @Test
    fun formatsUsdSignedUsdAndSignedPctCleanly() {
        assertEquals("$1,234.56", PulseFormatter.formatUsd(1234.56))
        assertEquals("$0.00", PulseFormatter.formatUsd(0.0))
        assertEquals("-$18.40", PulseFormatter.formatUsd(-18.4))
        assertEquals("—", PulseFormatter.formatUsd(null))
        assertEquals("—", PulseFormatter.formatUsd(Double.NaN))

        assertEquals("+$45.10", PulseFormatter.formatSignedUsd(45.10))
        assertEquals("-$12.50", PulseFormatter.formatSignedUsd(-12.50))
        assertEquals("$0.00", PulseFormatter.formatSignedUsd(0.001))
        assertEquals("—", PulseFormatter.formatSignedUsd(null))

        assertEquals("+4.20%", PulseFormatter.formatSignedPct(4.2))
        assertEquals("-1.85%", PulseFormatter.formatSignedPct(-1.85))
        assertEquals("0.00%", PulseFormatter.formatSignedPct(-0.001))
        assertEquals("—", PulseFormatter.formatSignedPct(Double.POSITIVE_INFINITY))

        assertEquals(32.6, PulseFormatter.combinedPnlUsd(45.10, -12.50)!!, 0.0001)
        assertNull(PulseFormatter.combinedPnlUsd(null, null))
    }

    @Test
    fun buildsAndParsesPulseDeepLinksStrictly() {
        val uri = PulseFormatter.buildRebalanceUri(nvdaxMint)
        assertEquals("solvelt://rebalance?mint=$nvdaxMint", uri)
        assertEquals(nvdaxMint, PulseFormatter.parseRebalanceMint(uri))
        assertEquals(nvdaxMint, PulseFormatter.parseRebalanceMint("SOLVELT://rebalance?foo=1&mint=$nvdaxMint"))

        assertNull(PulseFormatter.parseRebalanceMint("solvelt://rebalance?mint=not-a-valid-mint"))
        assertNull(PulseFormatter.parseRebalanceMint("solana:$nvdaxMint"))
        assertNull(PulseFormatter.parseRebalanceMint("solvelt://other?mint=$nvdaxMint"))

        assertTrue(PulseFormatter.isPulseHomeUri("solvelt://pulse"))
        assertTrue(PulseFormatter.isPulseHomeUri("SOLVELT://PULSE"))
        assertFalse(PulseFormatter.isPulseHomeUri(uri))
    }
}
