package com.solvelt.app.feature.lensrug

import com.solvelt.app.core.network.XrayOhlcvCandleDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForensicChartMathTest {

    @Test
    fun `computePriceBounds handles empty, flat, and multi-candle series cleanly`() {
        assertEquals(0.0 to 1.0, ForensicChartMath.computePriceBounds(emptyList()))

        val flat = listOf(XrayOhlcvCandleDto(t = 1_700_000_000L, o = 10.0, h = 10.0, l = 10.0, c = 10.0, v = 100.0))
        val (flatLo, flatHi) = ForensicChartMath.computePriceBounds(flat)
        assertTrue(flatLo < 10.0 && flatHi > 10.0)

        val candles = listOf(
            XrayOhlcvCandleDto(t = 1_700_000_000L, o = 100.0, h = 110.0, l = 95.0, c = 105.0, v = 1_000.0),
            XrayOhlcvCandleDto(t = 1_700_003_600L, o = 105.0, h = 120.0, l = 100.0, c = 115.0, v = 2_000.0),
        )
        val (lo, hi) = ForensicChartMath.computePriceBounds(candles)
        assertTrue(lo < 95.0 && lo >= 0.0)
        assertTrue(hi > 120.0)
    }

    @Test
    fun `mapAnomalousCandleIndices places timestamps into exact hourly and 4h buckets`() {
        val base = 1_700_000_000L
        val candles24h = listOf(
            XrayOhlcvCandleDto(t = base, o = 1.0, h = 1.1, l = 0.9, c = 1.05, v = 50.0),
            XrayOhlcvCandleDto(t = base + 3_600L, o = 1.05, h = 1.2, l = 1.0, c = 1.15, v = 80.0),
            XrayOhlcvCandleDto(t = base + 7_200L, o = 1.15, h = 1.3, l = 1.1, c = 1.25, v = 120.0),
        )
        val mapped = ForensicChartMath.mapAnomalousCandleIndices(
            candles = candles24h,
            anomalousTimestampsSec = listOf(
                base + 120L,        // bucket 0
                base + 4_000L,      // bucket 1
                base + 4_200L,      // bucket 1 (second anomaly in same candle)
                base + 8_500L,      // bucket 2 (last bucket within 2x span)
                base - 99_999L,     // out of range -> ignored
            ),
            bucketSpanSec = 3_600L,
        )
        assertEquals(mapOf(0 to 1, 1 to 2, 2 to 1), mapped)
    }

    @Test
    fun `formats micro, mid, large prices and compact volumes accurately`() {
        assertEquals("$0.00", ForensicChartMath.formatOhlcvPrice(-1.0))
        assertEquals("$0.000018", ForensicChartMath.formatOhlcvPrice(0.000018))
        assertEquals("$0.0025", ForensicChartMath.formatOhlcvPrice(0.0025))
        assertEquals("$0.4250", ForensicChartMath.formatOhlcvPrice(0.425))
        assertEquals("$198.40", ForensicChartMath.formatOhlcvPrice(198.4))
        assertEquals("$1,234.56", ForensicChartMath.formatOhlcvPrice(1234.56))

        assertEquals("$0", ForensicChartMath.formatVolumeCompact(0.0))
        assertEquals("$850", ForensicChartMath.formatVolumeCompact(850.0))
        assertEquals("$12.5K", ForensicChartMath.formatVolumeCompact(12_500.0))
        assertEquals("$2.35M", ForensicChartMath.formatVolumeCompact(2_350_000.0))

        assertEquals("", ForensicChartMath.formatCandleTimestamp(0L, is7d = false))
        assertTrue(ForensicChartMath.formatCandleTimestamp(1_797_120_000L, is7d = false).contains(":"))
        assertTrue(ForensicChartMath.formatCandleTimestamp(1_797_120_000L, is7d = true).contains(","))
    }
}
