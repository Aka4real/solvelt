package com.solvelt.app.feature.tapsettle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `persists merchant branding and tax fields and remains backwards compatible with legacy json`() {
        val backend = InMemoryReceiptPersistence()
        val store = TapSettleReceiptStore(persistence = backend, maxEntries = 5)
        val branded = sampleRecord("KOPA-101", "sig-branded", usdc = 18.5).copy(
            fiatDisplay = "₦10,750",
            subtotalFiatDisplay = "₦10,000",
            taxLabel = "VAT",
            taxRateBps = 750,
            taxFiatDisplay = "₦750",
            itemNote = "Single Origin Pour-Over",
            merchantLabel = "Kopa Cafe",
            merchantProfile = MerchantInvoiceSnapshot(
                businessName = "Kopa Cafe",
                businessCategory = "Cafe & Restaurant",
                businessAddress = "14 Admiralty Way, Lekki",
                businessEmail = "billing@kopako.ng",
                businessPhone = "+2348099988877",
                taxId = "RC-994411",
                taxRateBps = 750,
                taxLabel = "VAT",
                receiptFooter = "See you soon!",
                logoBase64 = "data:image/jpeg;base64,QUJD",
            ),
        )
        store.recordVerifiedPayment(branded)

        val restored = TapSettleReceiptStore(persistence = backend, maxEntries = 5)
        assertEquals(1, restored.records.value.size)
        assertEquals(branded, restored.records.value.first())
        assertEquals("Single Origin Pour-Over", restored.records.value.first().itemNote)

        // Legacy v1 receipt JSON without subtotal/tax/itemNote/merchantProfile fields deserializes cleanly.
        val legacyJson = """
            [
              {
                "invoiceId": "SV-LEGACY",
                "cluster": "devnet",
                "fiatDisplay": "₦5,000",
                "receivedDisplay": "+3.63 USDC",
                "receivedUsdcEquivalent": 3.63,
                "settlementSymbol": "USDC",
                "receivedAtomic": "3630000",
                "merchantLabel": "Legacy Merchant",
                "merchantPubkey": "$DEMO_MERCHANT_ADDRESS",
                "signature": "sig-legacy",
                "explorerUrl": "https://explorer.solana.com/tx/sig-legacy?cluster=devnet",
                "verifiedAtEpochMs": 1797120000000
              }
            ]
        """.trimIndent()
        val legacyStore = TapSettleReceiptStore(
            persistence = InMemoryReceiptPersistence(legacyJson),
            maxEntries = 5,
        )
        assertEquals(1, legacyStore.records.value.size)
        val rec = legacyStore.records.value.first()
        assertEquals("SV-LEGACY", rec.invoiceId)
        assertEquals(0, rec.taxRateBps)
        assertEquals("VAT", rec.taxLabel)
        assertEquals("", rec.subtotalFiatDisplay)
        assertEquals("", rec.itemNote)
        assertNull(rec.merchantProfile)
    }

    @Test
    fun `mergeRemoteReceipts deduplicates by signature, keeps local merchantProfile when remote lacks it, sorts newest first, caps, and persists`() {
        val backend = InMemoryReceiptPersistence()
        val store = TapSettleReceiptStore(persistence = backend, maxEntries = 3)
        val localProfile = MerchantInvoiceSnapshot(
            businessName = "Local Roasters",
            businessCategory = "Cafe",
            taxRateBps = 750,
            taxLabel = "VAT",
        )
        val remoteProfile = MerchantInvoiceSnapshot(
            businessName = "Remote Roasters",
            businessCategory = "Bakery",
        )

        store.recordVerifiedPayment(
            sampleRecord("SV-OLD", "sig-old", usdc = 10.0, verifiedAtMs = 1_000L),
        )
        store.recordVerifiedPayment(
            sampleRecord("SV-DUP", "sig-dup", usdc = 20.0, verifiedAtMs = 2_000L).copy(
                merchantProfile = localProfile,
                itemNote = "Local Espresso Note",
            ),
        )

        store.mergeRemoteReceipts(
            listOf(
                sampleRecord("SV-BLANK", "   ", usdc = 99.0, verifiedAtMs = 9_999L),
                sampleRecord("SV-DUP", "sig-dup", usdc = 20.0, verifiedAtMs = 2_500L).copy(
                    merchantProfile = null,
                    itemNote = "",
                ),
                sampleRecord("SV-NEW", "sig-new", usdc = 30.0, verifiedAtMs = 4_000L).copy(
                    merchantProfile = remoteProfile,
                ),
                sampleRecord("SV-MID", "sig-mid", usdc = 15.0, verifiedAtMs = 3_000L),
            ),
        )

        // Sorted newest-first and capped at 3 -> drops SV-OLD (1000L) and ignores blank signature
        assertEquals(listOf("SV-NEW", "SV-MID", "SV-DUP"), store.records.value.map { it.invoiceId })
        val mergedDup = store.records.value.first { it.signature == "sig-dup" }
        assertEquals(localProfile, mergedDup.merchantProfile)
        assertEquals("Local Espresso Note", mergedDup.itemNote)
        val mergedNew = store.records.value.first { it.signature == "sig-new" }
        assertEquals(remoteProfile, mergedNew.merchantProfile)

        // Re-hydrating from persistence preserves exact merged result.
        val restored = TapSettleReceiptStore(persistence = backend, maxEntries = 3)
        assertEquals(store.records.value, restored.records.value)
    }

    @Test
    fun `persists verified treasury sweeps separately from customer receipts and today revenue summary`() {
        val backend = InMemoryReceiptPersistence()
        val store = TapSettleReceiptStore(persistence = backend, maxEntries = 2)
        val nowMs = 1_797_120_000_000L

        val sweep1 = VerifiedTreasurySweepRecord(
            sweepId = "SWEEP-1",
            cluster = "mainnet-beta",
            provider = "Jupiter V2 (metis)",
            providerFeeBps = 0,
            inputMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            inputDisplay = "25 USDC",
            inputAtomic = "25000000",
            outputSymbol = "SOL",
            outputMint = "So11111111111111111111111111111111111111112",
            minExpectedOutDisplay = "0.41 SOL",
            verifiedReceivedDisplay = "+0.4125 SOL",
            verifiedReceivedAtomic = "412500000",
            recipientPubkey = DEMO_MERCHANT_ADDRESS,
            signature = "sig-sweep-1",
            explorerUrl = "https://explorer.solana.com/tx/sig-sweep-1",
            slot = 400_500L,
            verifiedAtEpochMs = nowMs,
            note = "Net of Solana network fee",
        )
        val sweep2 = sweep1.copy(sweepId = "SWEEP-2", signature = "sig-sweep-2", outputSymbol = "NVDAx")
        val sweep3 = sweep1.copy(sweepId = "SWEEP-3", signature = "sig-sweep-3")

        store.recordVerifiedSweep(sweep1)
        store.recordVerifiedSweep(sweep2)
        store.recordVerifiedSweep(sweep1.copy(sweepId = "SWEEP-1-RETRY")) // dedup moves to front
        store.recordVerifiedSweep(sweep3)
        store.recordVerifiedSweep(sweep1.copy(sweepId = "SWEEP-BLANK", signature = "   "))

        assertEquals(listOf("SWEEP-3", "SWEEP-1-RETRY"), store.sweeps.value.map { it.sweepId })
        assertTrue(store.records.value.isEmpty())
        assertEquals(0, store.todayVerifiedSummary(nowEpochMs = nowMs, timeZone = TimeZone.getTimeZone("UTC")).count)
        assertEquals(
            0.0,
            store.todayVerifiedSummary(nowEpochMs = nowMs, timeZone = TimeZone.getTimeZone("UTC")).totalUsdcEquivalent,
            1e-6,
        )

        val restored = TapSettleReceiptStore(persistence = backend, maxEntries = 2)
        assertEquals(store.sweeps.value, restored.sweeps.value)

        restored.clearAll()
        assertTrue(restored.sweeps.value.isEmpty())
        assertTrue(restored.records.value.isEmpty())
    }
}
