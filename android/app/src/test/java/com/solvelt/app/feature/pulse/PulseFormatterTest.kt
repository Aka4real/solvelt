package com.solvelt.app.feature.pulse

import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PulseHoldingDto
import com.solvelt.app.core.network.PulsePnlDto
import com.solvelt.app.core.network.SgtCheckResponseDto
import com.solvelt.app.core.network.TopCryptoMoverDto
import com.solvelt.app.core.network.WalletPulseResponseDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test
    fun resolveTopCryptoMoverPrefersServerMover() {
        val serverMover = TopCryptoMoverDto(
            mint = "So11111111111111111111111111111111111111112",
            symbol = "SOL",
            name = "Solana",
            change24hPct = 3.2,
            priceUsd = "180.00",
            valueUsd = "360.00",
        )
        val biggerHolding = PulseHoldingDto(
            mint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            symbol = "JUP",
            name = "Jupiter",
            priceUsd = "1.20",
            valueUsd = "500.00",
            h24PriceChangePercentage = "18.5",
        )
        val devnetSol = LiquidTokenDto(
            mint = "So11111111111111111111111111111111111111112",
            symbol = "SOL",
            name = "Solana (Devnet)",
            valueUsd = "100.00",
            h24PriceChangePercentage = "-12.0",
        )

        val resolved = PulseFormatter.resolveTopCryptoMover(
            existingMover = serverMover,
            holdings = listOf(biggerHolding),
            devnetTokens = listOf(devnetSol),
        )
        assertEquals(serverMover, resolved)
    }

    @Test
    fun resolveTopCryptoMoverFallsBackToNonDustMainnetHoldings() {
        val dustSpam = PulseHoldingDto(
            mint = "DustMint11111111111111111111111111111111111",
            symbol = "SCAM",
            name = "Dust Spam",
            priceUsd = "0.0001",
            valueUsd = "0.005",
            h24PriceChangePercentage = "950.0",
        )
        val realUsdc = PulseHoldingDto(
            mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            symbol = "USDC",
            name = "USD Coin",
            priceUsd = "1.00",
            valueUsd = "120.00",
            h24PriceChangePercentage = "0.02",
        )
        val realSol = PulseHoldingDto(
            mint = "So11111111111111111111111111111111111111112",
            symbol = "SOL",
            name = "Solana",
            priceUsd = "180.50",
            valueUsd = "361.00",
            h24PriceChangePercentage = "-6.45",
        )

        val resolved = PulseFormatter.resolveTopCryptoMover(
            existingMover = null,
            holdings = listOf(dustSpam, realUsdc, realSol),
        )
        assertNotNull(resolved)
        assertEquals("SOL", resolved!!.symbol)
        assertEquals(-6.45, resolved.change24hPct, 0.0001)
        assertEquals("180.50", resolved.priceUsd)
    }

    @Test
    fun resolveTopCryptoMoverFallsBackToAllHoldingsWhenOnlyDustOrNullValueExist() {
        val dustA = PulseHoldingDto(
            mint = "DustA11111111111111111111111111111111111111",
            symbol = "DUSTA",
            name = "Dust A",
            valueUsd = "0.004",
            h24PriceChangePercentage = "2.1",
        )
        val dustB = PulseHoldingDto(
            mint = "DustB11111111111111111111111111111111111111",
            symbol = "DUSTB",
            name = "Dust B",
            valueUsd = null,
            h24PriceChangePercentage = "-8.7",
        )
        val invalidHolding = PulseHoldingDto(
            mint = "Invalid111111111111111111111111111111111111",
            symbol = "BAD",
            name = "Bad Pct",
            valueUsd = "50.00",
            h24PriceChangePercentage = "NaN",
        )

        val resolved = PulseFormatter.resolveTopCryptoMover(
            existingMover = null,
            holdings = listOf(dustA, dustB, invalidHolding),
        )
        assertNotNull(resolved)
        assertEquals("DUSTB", resolved!!.symbol)
        assertEquals(-8.7, resolved.change24hPct, 0.0001)
    }

    @Test
    fun resolveTopCryptoMoverDerivesFromDevnetTokensWhenMainnetEmpty() {
        val devnetUsdc = LiquidTokenDto(
            mint = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU",
            symbol = "USDC",
            name = "USD Coin (Devnet)",
            decimals = 6,
            balance = "50",
            priceUsd = "1.00",
            valueUsd = "50.00",
            h24PriceChangePercentage = "0.01",
        )
        val devnetSol = LiquidTokenDto(
            mint = "So11111111111111111111111111111111111111112",
            symbol = "SOL",
            name = "Solana (Devnet)",
            decimals = 9,
            balance = "2.5",
            priceUsd = "175.40",
            valueUsd = "438.50",
            h24PriceChangePercentage = "5.80",
        )

        val pulseResponse = WalletPulseResponseDto(
            walletAddress = sampleWallet,
            totalHoldings = 0,
            pnl = PulsePnlDto(available = false),
            holdings = emptyList(),
            topCryptoMover = null,
            updatedAt = "2026-12-29T07:00:00Z",
        )

        val snapshot = PulseWidgetStore.fromNetworkResponses(
            walletAddress = sampleWallet,
            pulse = pulseResponse,
            sgt = SgtCheckResponseDto(wallet = sampleWallet, hasSgt = true, mintCount = 1),
            sgtChecked = true,
            devnetTokens = listOf(devnetUsdc, devnetSol),
        )
        assertEquals("SOL", snapshot.topCryptoSymbol)
        assertEquals("So11111111111111111111111111111111111111112", snapshot.topCryptoMint)
        assertEquals(5.80, snapshot.topCryptoChangePct!!, 0.0001)
        assertEquals(175.40, snapshot.topCryptoPriceUsd!!, 0.0001)

        val uiState = PulseUiState(
            walletAddress = sampleWallet,
            pulse = pulseResponse,
            devnetTokens = listOf(devnetUsdc, devnetSol),
        )
        assertEquals("SOL", uiState.topCryptoMover?.symbol)
        assertEquals(5.80, uiState.topCryptoMover?.change24hPct!!, 0.0001)

        assertNull(
            PulseFormatter.resolveTopCryptoMover(
                existingMover = null,
                holdings = emptyList(),
                devnetTokens = listOf(devnetSol.copy(h24PriceChangePercentage = null)),
            ),
        )
    }
}
