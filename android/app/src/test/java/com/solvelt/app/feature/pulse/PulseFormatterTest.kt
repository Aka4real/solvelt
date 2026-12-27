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

    @Test
    fun masksValuesWhenHidden() {
        assertEquals("••••••", PulseFormatter.maskIfHidden("$1,234.56", hidden = true))
        assertEquals("••••••", PulseFormatter.maskIfHidden("+$45.10", hidden = true))
        assertEquals("••••••", PulseFormatter.maskIfHidden("1.2500 SOL", hidden = true))
        assertEquals("••••••", PulseFormatter.maskIfHidden("", hidden = true))
        assertEquals("$1,234.56", PulseFormatter.maskIfHidden("$1,234.56", hidden = false))
        assertEquals("+$45.10", PulseFormatter.maskIfHidden("+$45.10", hidden = false))
        assertEquals("", PulseFormatter.maskIfHidden("", hidden = false))
    }

    @Test
    fun formatsTokenBalancesWithRawFallback() {
        assertEquals("1,234.5678", PulseFormatter.formatTokenBalance("1234.56789", null, decimals = 6))
        assertEquals("5", PulseFormatter.formatTokenBalance("5.000000", null, decimals = 6))
        assertEquals("0", PulseFormatter.formatTokenBalance("0.000000", "0", decimals = 9))
        assertEquals("<0.0001", PulseFormatter.formatTokenBalance("0.00005", null, decimals = 9))
        assertEquals("1.5", PulseFormatter.formatTokenBalance(null, "1500000000", decimals = 9))
        assertEquals("25.25", PulseFormatter.formatTokenBalance("   ", "25250000", decimals = 6))
        assertEquals("0.01", PulseFormatter.formatTokenBalance("not-a-number", "10000", decimals = 6))
        assertEquals("<0.0001", PulseFormatter.formatTokenBalance(null, "100", decimals = 9))
        assertEquals("—", PulseFormatter.formatTokenBalance(null, null, decimals = 6))
        assertEquals("—", PulseFormatter.formatTokenBalance(" ", "invalid", decimals = 6))
    }

    @Test
    fun formatsTokenPricesAcrossMagnitudes() {
        assertEquals("$142.30", PulseFormatter.formatTokenPriceUsd(142.3))
        assertEquals("$0.01", PulseFormatter.formatTokenPriceUsd(0.01))
        assertEquals("$0.0025", PulseFormatter.formatTokenPriceUsd(0.0025))
        assertEquals("$0.000042", PulseFormatter.formatTokenPriceUsd(0.000042))
        assertEquals("$0.00", PulseFormatter.formatTokenPriceUsd(0.0))
        assertEquals("—", PulseFormatter.formatTokenPriceUsd(-1.0))
        assertEquals("—", PulseFormatter.formatTokenPriceUsd(null))
    }
}
