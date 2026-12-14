package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.network.FiatCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryCatalogPersistence : TapSettleCatalogStore.Persistence {
    private var raw: String? = null
    override fun read(): String? = raw
    override fun write(raw: String) {
        this.raw = raw
    }
}

class TapSettleCatalogAndCsvTest {

    @Test
    fun `seeds catalog by category and currency and persists CRUD edits across reloads`() {
        val persistence = InMemoryCatalogPersistence()
        val store = TapSettleCatalogStore(persistence)

        val ngnCafe = store.items(FiatCurrency.NGN, "Cafe & Restaurant")
        assertEquals(6, ngnCafe.size)
        assertEquals("Espresso", ngnCafe.first().name)
        assertEquals(3500.0, ngnCafe.first().priceFiat, 1e-6)

        // Switching currency before any custom edit automatically re-seeds defaults.
        val usdCafe = store.items(FiatCurrency.USD, "Cafe & Restaurant")
        assertEquals(3.5, usdCafe.first().priceFiat, 1e-6)

        // Customizing locks in merchant edits until explicit reset.
        val afterAdd = store.addItem("Suya Wrap", 8.25, "Cafe & Restaurant")
        assertEquals(7, afterAdd.size)
        val addedId = afterAdd.last().id
        assertEquals(7, store.items(FiatCurrency.NGN, "Retail").size)

        val afterUpdate = store.updateItem(addedId, "Spicy Suya Wrap", 9.5)
        assertEquals("Spicy Suya Wrap", afterUpdate.last().name)
        assertEquals(9.5, afterUpdate.last().priceFiat, 1e-6)

        val restored = TapSettleCatalogStore(persistence)
        assertEquals(7, restored.items(FiatCurrency.USD, "Cafe & Restaurant").size)

        val afterDelete = restored.deleteItem(addedId)
        assertEquals(6, afterDelete.size)
        assertFalse(afterDelete.any { it.id == addedId })

        val afterReset = restored.resetToDefaults(FiatCurrency.USD, "Retail")
        assertEquals(6, afterReset.size)
        assertEquals("Signature Tee", afterReset.first().name)
    }

    @Test
    fun `PosCartFormatter builds exact BigDecimal total and truncated item note`() {
        val items = listOf(
            PosCatalogItem("a", "Espresso", 3.50),
            PosCatalogItem("b", "Long Specialty Artisan Pour Over Reserve Box", 12.25),
            PosCatalogItem("c", "Double Berry Artisanal Croissant Plate", 7.00),
        )
        val empty = PosCartFormatter.buildSummary(items, emptyMap())
        assertEquals(0, empty.totalCount)
        assertEquals("", empty.formattedAmountInput)

        val summary = PosCartFormatter.buildSummary(
            items = items,
            quantities = mapOf("a" to 2, "b" to 1, "c" to 1),
        )
        assertEquals(4, summary.totalCount)
        assertEquals(26.25, summary.totalFiat, 1e-6)
        assertEquals("26.25", summary.formattedAmountInput)
        assertTrue(summary.itemNote.length <= 64)
        assertTrue(summary.itemNote.startsWith("2x Espresso"))
        assertTrue(summary.itemNote.endsWith("…"))
    }

    @Test
    fun `ReceiptCsvExporter escapes RFC-4180 cells and formats tax rates cleanly`() {
        assertEquals("simple", ReceiptCsvExporter.escapeCsvCell("simple"))
        assertEquals("\"Cafe, Lekki\"", ReceiptCsvExporter.escapeCsvCell("Cafe, Lekki"))
        assertEquals("\"\"\"VIP\"\" Pass\"", ReceiptCsvExporter.escapeCsvCell("\"VIP\" Pass"))
        assertEquals("Line1 Line2", ReceiptCsvExporter.escapeCsvCell("Line1\nLine2"))
        assertEquals("\" Cafe \"", ReceiptCsvExporter.escapeCsvCell(" Cafe "))

        assertEquals("0%", ReceiptCsvExporter.formatTaxRatePercent(0))
        assertEquals("7.5%", ReceiptCsvExporter.formatTaxRatePercent(750))
        assertEquals("10%", ReceiptCsvExporter.formatTaxRatePercent(1000))

        val records = listOf(
            VerifiedReceiptRecord(
                invoiceId = "SV-889",
                cluster = "mainnet-beta",
                fiatDisplay = "₦25,000",
                subtotalFiatDisplay = "₦23,255.81",
                taxLabel = "VAT",
                taxRateBps = 750,
                taxFiatDisplay = "₦1,744.19",
                itemNote = "2x Oat Latte, 1x Croissant",
                receivedDisplay = "+15.62 USDC",
                receivedUsdcEquivalent = 15.62,
                settlementSymbol = "USDC",
                receivedAtomic = "15620000",
                merchantLabel = "Kopa, Cafe",
                merchantPubkey = DEMO_MERCHANT_ADDRESS,
                signature = "5xSigTest",
                explorerUrl = "https://explorer.solana.com/tx/5xSigTest",
                slot = 400_123L,
                tipPercent = 10,
                splitCount = 2,
                verifiedAtEpochMs = 1_797_120_000_000L, // 2026-12-13 00:00:00 UTC
            ),
        )
        val csv = ReceiptCsvExporter.buildCsv(records)
        val lines = csv.trimEnd('\n').lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("Invoice,Verified At UTC,Cluster,Merchant"))
        assertTrue(lines[1].contains("SV-889,2026-12-13 00:00:00,mainnet-beta"))
        assertTrue(lines[1].contains("\"Kopa, Cafe\""))
        assertTrue(lines[1].contains("\"2x Oat Latte, 1x Croissant\""))
        assertTrue(lines[1].contains(",VAT,7.5%,"))
    }
}
