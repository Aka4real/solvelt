package com.solvelt.app.feature.tapsettle

import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.solana.SolanaPda
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSettleModernUiTest {

    @Test
    fun `adaptiveHeroFontSize scales down cleanly as formatted length grows`() {
        assertEquals(48.sp, adaptiveHeroFontSize("₦500"))
        assertEquals(48.sp, adaptiveHeroFontSize("₦25,00"))
        assertEquals(40.sp, adaptiveHeroFontSize("₦25,000"))
        assertEquals(40.sp, adaptiveHeroFontSize("RM123,456"))
        assertEquals(34.sp, adaptiveHeroFontSize("₦12,345,678"))
        assertEquals(28.sp, adaptiveHeroFontSize("₦1,234,567,890"))
    }

    @Test
    fun `formatLiveTypedAmount formats commas, decimals, and empty inputs accurately`() {
        assertEquals("₦0", formatLiveTypedAmount(FiatCurrency.NGN, ""))
        assertEquals("₦0", formatLiveTypedAmount(FiatCurrency.NGN, "   "))
        assertEquals("₦25,000", formatLiveTypedAmount(FiatCurrency.NGN, "25000"))
        assertEquals("$1,250.", formatLiveTypedAmount(FiatCurrency.USD, "1250."))
        assertEquals("€1,250.75", formatLiveTypedAmount(FiatCurrency.EUR, "1250.75"))
        assertEquals("RM0.5", formatLiveTypedAmount(FiatCurrency.MYR, "000.5"))
        assertEquals("£12,345,678,901", formatLiveTypedAmount(FiatCurrency.GBP, "12345678901"))
    }

    @Test
    fun `QrMatrixEncoder uses ErrorCorrectionLevel Q with valid finder patterns`() {
        val uri = TapSettleUri.buildSolanaPayUri(
            merchant = DEMO_MERCHANT_ADDRESS,
            usdcAmount = "18.165",
            usdcMint = ClusterConfig.DEVNET.usdcMint,
            label = "Kano Coffee & Roasters",
            memo = "KOPA-9A21F4",
        )
        val matrix = QrMatrixEncoder.encode(uri)
        val expectedQ = QRCodeWriter().encode(
            uri,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q,
                EncodeHintType.MARGIN to 0,
            ),
        )
        assertTrue(matrix.size >= 21)
        assertEquals(expectedQ.width, matrix.size)
        assertEquals(matrix.size * matrix.size, matrix.modules.size)

        // All three 7x7 finder outer corners + inner 3x3 centers are set, separated by white 5x5 inner ring
        val cornerOffsets = listOf(0 to 0, (matrix.size - 7) to 0, 0 to (matrix.size - 7))
        var finderCellsCount = 0
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (QrMatrixEncoder.isFinderZone(x, y, matrix.size)) {
                    finderCellsCount += 1
                }
            }
        }
        assertEquals(3 * 49, finderCellsCount)
        cornerOffsets.forEach { (fx, fy) ->
            assertTrue(matrix.isSet(fx, fy))
            assertTrue(matrix.isSet(fx + 6, fy + 6))
            assertFalse(matrix.isSet(fx + 1, fy + 1))
            assertTrue(matrix.isSet(fx + 3, fy + 3))
        }
    }

    @Test
    fun `buyer balance total falls back to balanceRaw and masks cleanly when hidden`() {
        val usdcDirect = LiquidTokenDto(
            mint = ClusterConfig.DEVNET.usdcMint,
            symbol = "USDC",
            name = "USD Coin",
            decimals = 6,
            balance = "42.50",
            valueUsd = "42.50",
        )
        val solRawFallback = LiquidTokenDto(
            mint = SolanaPda.SOL_MINT_BASE58,
            symbol = "SOL",
            name = "Solana",
            decimals = 9,
            balance = "",
            balanceRaw = "1500000000", // 1.5 SOL
            priceUsd = "100.0",
            valueUsd = null,
        )
        val tokens = listOf(usdcDirect, solRawFallback)

        assertEquals(1.5, resolveTokenNumericBalance(solRawFallback) ?: 0.0, 1e-6)
        assertEquals(150.0, resolveTokenUsdValue(solRawFallback) ?: 0.0, 1e-6)
        assertEquals(192.50, computeBuyerTotalUsdBalance(tokens), 1e-6)
        assertEquals("$192.50", formatBuyerTotalUsdBalance(tokens, hidden = false))
        assertEquals(MASKED_BALANCE_TEXT, formatBuyerTotalUsdBalance(tokens, hidden = true))

        assertEquals("42.50 ($42.50)", formatTokenBalanceLine(usdcDirect, hidden = false))
        assertEquals("1.5 ($150.00)", formatTokenBalanceLine(solRawFallback, hidden = false))
        assertEquals(MASKED_TOKEN_LINE, formatTokenBalanceLine(usdcDirect, hidden = true))
        assertEquals(MASKED_TOKEN_LINE, formatTokenBalanceLine(solRawFallback, hidden = true))
    }

    @Test
    fun `hasNonDefaultPosTools tracks soundbox, tip, split, and note`() {
        assertFalse(hasNonDefaultPosTools(TapSettleUiState()))
        assertTrue(hasNonDefaultPosTools(TapSettleUiState(soundboxEnabled = false)))
        assertTrue(hasNonDefaultPosTools(TapSettleUiState(tipPercent = 10)))
        assertTrue(hasNonDefaultPosTools(TapSettleUiState(splitCount = 2)))
        assertTrue(hasNonDefaultPosTools(TapSettleUiState(itemNote = "Espresso")))
    }
}
