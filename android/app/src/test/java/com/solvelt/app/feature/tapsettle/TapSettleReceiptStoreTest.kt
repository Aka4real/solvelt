package com.solvelt.app.feature.tapsettle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class TapSettleReceiptStoreTest {

    private fun sampleRecord(
        invoiceId: String,
        signature: String,
        usdc: Double = 15.0,
        verifiedAtMs: Long = 1_797_120_000_000L, // 2026-12-13T00:00:00Z
    ) = VerifiedReceiptRecord(
        invoiceId = invoiceId,
        cluster = "devnet",
        fiatDisplay = "₦25,000",
        receivedDisplay = "+$usdc USDC",
        receivedUsdcEquivalent = usdc,
        settlementSymbol = "USDC",
        receivedAtomic = "${(usdc * 1_000_000).toLong()}",
        merchantLabel = "SolVelt Test Merchant",
        merchantPubkey = DEMO_MERCHANT_ADDRESS,
        signature = signature,
        explorerUrl = "https://explorer.solana.com/tx/$signature?cluster=devnet",
        slot = 400_001L,
        tipPercent = 10,
        splitCount = 2,
        verifiedAtEpochMs = verifiedAtMs,
    )

    @Test
    fun `persists records newest-first, deduplicates by signature, and enforces cap`() {
        val backend = InMemoryReceiptPersistence()
        val store = TapSettleReceiptStore(persistence = backend, maxEntries = 3)

        store.recordVerifiedPayment(sampleRecord("SV-1", "sig-1", usdc = 10.0))
        store.recordVerifiedPayment(sampleRecord("SV-2", "sig-2", usdc = 20.0))
        // Re-verifying sig-1 moves it to top without creating a duplicate.
        store.recordVerifiedPayment(sampleRecord("SV-1", "sig-1", usdc = 10.0))
        store.recordVerifiedPayment(sampleRecord("SV-3", "sig-3", usdc = 30.0))
        store.recordVerifiedPayment(sampleRecord("SV-4", "sig-4", usdc = 40.0))

        assertEquals(listOf("SV-4", "SV-3", "SV-1"), store.records.value.map { it.invoiceId })

        // Re-hydrating from persisted JSON restores identical order and fields.
        val restored = TapSettleReceiptStore(persistence = backend, maxEntries = 3)
        assertEquals(store.records.value, restored.records.value)

        restored.clearAll()
        assertTrue(restored.records.value.isEmpty())
    }

    @Test
    fun `summarizeForDay aggregates only verified receipts within target UTC day`() {
        val utc = TimeZone.getTimeZone("UTC")
        val dayStartMs = 1_797_120_000_000L // 2026-12-13T00:00:00Z
        val records = listOf(
            sampleRecord("SV-PREV", "sig-prev", usdc = 99.0, verifiedAtMs = dayStartMs - 1_000L),
            sampleRecord("SV-AM", "sig-am", usdc = 12.5, verifiedAtMs = dayStartMs + 3_600_000L),
            sampleRecord("SV-PM", "sig-pm", usdc = 27.5, verifiedAtMs = dayStartMs + 72_000_000L),
            sampleRecord("SV-NEXT", "sig-next", usdc = 50.0, verifiedAtMs = dayStartMs + 86_400_000L),
        )

        val summary = TapSettleReceiptStore.summarizeForDay(
            records = records,
            nowEpochMs = dayStartMs + 10_000L,
            timeZone = utc,
        )
        assertEquals(2, summary.count)
        assertEquals(40.0, summary.totalUsdcEquivalent, 1e-6)
    }
}
