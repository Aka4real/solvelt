package com.solvelt.app.feature.tapsettle

import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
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
}
