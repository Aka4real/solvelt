package com.solvelt.app.feature.lensrug

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.TokenXrayResponseDto
import com.solvelt.app.core.network.XrayMarketDto
import com.solvelt.app.core.network.XrayRwaVerificationDto
import com.solvelt.app.core.network.XraySecurityDto
import com.solvelt.app.core.network.XrayTokenDto
import com.solvelt.app.core.network.XrayVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LensRugHistoryStoreTest {

    private fun sampleItem(
        index: Int,
        verdict: XrayVerdict = XrayVerdict.SAFE,
        priceUsd: String? = "1.23",
        issuerName: String? = null,
    ) = LensRugHistoryItem(
        mint = "MintAddress${index.toString().padStart(2, '0')}11111111111111111111111111",
        symbol = "TOK$index",
        name = "Token $index",
        verdict = verdict,
        priceUsd = priceUsd,
        issuerName = issuerName,
        scannedAtEpochMs = 1_700_000_000_000L + index,
    )

    @Test
    fun recordsDeduplicatesNewestFirstAndCapsAtTwenty() {
        val persistence = InMemoryLensRugHistoryPersistence()
        val store = LensRugHistoryStore(persistence = persistence, maxEntries = 20)

        for (i in 1..25) {
            store.recordScan(sampleItem(i))
        }

        val scans = store.recentScans.value
        assertEquals(20, scans.size)
        assertEquals("TOK25", scans.first().symbol)
        assertEquals("TOK6", scans.last().symbol)

        // Re-scanning an older entry moves it to front with updated metadata and no duplicate.
        val updated = sampleItem(10, verdict = XrayVerdict.CAUTION, priceUsd = "9.99")
            .copy(scannedAtEpochMs = 1_700_000_999_999L)
        store.recordScan(updated)

        val afterRescan = store.recentScans.value
        assertEquals(20, afterRescan.size)
        assertEquals(updated.mint, afterRescan.first().mint)
        assertEquals("9.99", afterRescan.first().priceUsd)
        assertEquals(XrayVerdict.CAUTION, afterRescan.first().verdict)
        assertEquals(1, afterRescan.count { it.mint == updated.mint })
    }

    @Test
    fun watchlistTogglePinsSavesMetadataAndSurvivesClearHistoryAndEviction() {
        val persistence = InMemoryLensRugHistoryPersistence()
        val store = LensRugHistoryStore(persistence = persistence, maxEntries = 20)

        val pinnedNew = sampleItem(
            index = 99,
            verdict = XrayVerdict.VERIFIED_RWA,
            priceUsd = "1.00",
            issuerName = "Circle Internet Financial",
        )
        assertFalse(store.isWatchlisted(pinnedNew.mint))

        // Pinning an item not yet in recentScans saves its metadata too.
        assertTrue(store.toggleWatchlist(pinnedNew))
        assertTrue(store.isWatchlisted(pinnedNew.mint))
        assertEquals(setOf(pinnedNew.mint), store.watchlistMints.value)
        assertTrue(store.recentScans.value.any { it.mint == pinnedNew.mint })

        // Recording 25 more scans must not evict pinned metadata while still capping total at 20.
        for (i in 1..25) {
            store.recordScan(sampleItem(i))
        }
        assertEquals(20, store.recentScans.value.size)
        assertTrue(store.recentScans.value.any { it.mint == pinnedNew.mint })

        // Clear history keeps watchlisted entries and drops unpinned scans.
        store.clearHistory()
        assertEquals(listOf(pinnedNew), store.recentScans.value)
        assertEquals(setOf(pinnedNew.mint), store.watchlistMints.value)

        // Unpinning removes from watchlistMints while keeping metadata until next clear.
        assertFalse(store.toggleWatchlist(pinnedNew))
        assertFalse(store.isWatchlisted(pinnedNew.mint))
        assertTrue(store.watchlistMints.value.isEmpty())

        store.clearHistory()
        assertTrue(store.recentScans.value.isEmpty())
    }

    @Test
    fun persistenceRoundTripRestoresRecentScansAndWatchlistAndRecoversFromCorruptJson() {
        val persistence = InMemoryLensRugHistoryPersistence()
        val store1 = LensRugHistoryStore(persistence)

        val rwa = sampleItem(1, verdict = XrayVerdict.VERIFIED_RWA, issuerName = "xStocks")
        val danger = sampleItem(2, verdict = XrayVerdict.DANGER, priceUsd = "0.0001")
        store1.recordScan(rwa)
        store1.recordScan(danger)
        store1.toggleWatchlist(rwa)

        val store2 = LensRugHistoryStore(persistence)
        assertEquals(listOf(danger, rwa), store2.recentScans.value)
        assertEquals(setOf(rwa.mint), store2.watchlistMints.value)
        assertTrue(store2.isWatchlisted(rwa.mint))
        assertFalse(store2.isWatchlisted(danger.mint))

        val corruptStore = LensRugHistoryStore(InMemoryLensRugHistoryPersistence("{not-valid-json"))
        assertTrue(corruptStore.recentScans.value.isEmpty())
        assertTrue(corruptStore.watchlistMints.value.isEmpty())
    }

    @Test
    fun gaugeSemanticsNeverLabelGtScoreAsRiskIndicator() {
        val rwaWithGt = TokenXrayResponseDto(
            mint = ClusterConfig.MAINNET.usdcMint,
            verdict = XrayVerdict.VERIFIED_RWA,
            riskScore = 0,
            token = XrayTokenDto(symbol = "USDC", name = "USD Coin", gtScore = 88.6),
        )
        val rwaGauge = resolveGaugeDisplay(rwaWithGt)
        assertEquals(89, rwaGauge.score)
        assertEquals("Verified RWA", rwaGauge.label)
        assertEquals("GT Score", rwaGauge.subtitle)

        val nonRwaWithGt = TokenXrayResponseDto(
            mint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
            verdict = XrayVerdict.SAFE,
            riskScore = 12,
            token = XrayTokenDto(symbol = "BONK", name = "Bonk", gtScore = 76.2),
        )
        val trustGauge = resolveGaugeDisplay(nonRwaWithGt)
        assertEquals(76, trustGauge.score)
        assertEquals("Trust Score", trustGauge.label)
        assertEquals("GT Score", trustGauge.subtitle)
        assertNotEquals("Risk Indicator", trustGauge.label)

        val noGt = TokenXrayResponseDto(
            mint = "5qPbSaTb4FQCT7dMyRUW2K3PRsN1XRxoRGz2sRCHGvq9",
            verdict = XrayVerdict.DANGER,
            riskScore = 84,
            token = XrayTokenDto(symbol = "SCAM", name = "Risk Token", gtScore = null),
        )
        val riskGauge = resolveGaugeDisplay(noGt)
        assertEquals(84, riskGauge.score)
        assertEquals("Risk Score", riskGauge.label)
        assertEquals("Risk Index", riskGauge.subtitle)
    }

    @Test
    fun safetyBriefIncludesKeyForensicDetailsAndSolscanLink() {
        val xray = TokenXrayResponseDto(
            mint = ClusterConfig.MAINNET.usdcMint,
            verdict = XrayVerdict.VERIFIED_RWA,
            riskScore = 0,
            token = XrayTokenDto(symbol = "USDC", name = "USD Coin", gtScore = 95.0),
            market = XrayMarketDto(priceUsd = "1.00", totalReserveInUsd = "250000000"),
            security = XraySecurityDto(
                mintAuthorityEnabled = true,
                freezeAuthorityEnabled = true,
                authoritiesExempted = true,
            ),
            rwaVerification = XrayRwaVerificationDto(
                verified = true,
                issuerName = "Circle Internet Financial",
            ),
        )
        val brief = buildSafetyBriefText(xray)
        assertTrue(brief.contains("USDC (USD Coin)"))
        assertTrue(brief.contains("VERIFIED RWA"))
        assertTrue(brief.contains("Circle Internet Financial"))
        assertTrue(brief.contains("$1.00"))
        assertTrue(brief.contains("$250.00M"))
        assertTrue(brief.contains("Exempt (RWA)"))
        assertTrue(brief.contains(ClusterConfig.MAINNET.usdcMint))
        assertTrue(brief.contains("https://solscan.io/token/${ClusterConfig.MAINNET.usdcMint}"))
    }

    @Test
    fun popularPresetsIncludeUsdcAndJupAlongsideExistingEntries() {
        val bySymbol = MintExtractor.DEMO_PRESETS.associateBy { it.symbol }
        assertEquals(ClusterConfig.MAINNET.usdcMint, bySymbol["USDC"]?.mint)
        assertEquals("Regulated USD", bySymbol["USDC"]?.badge)
        assertEquals("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", bySymbol["JUP"]?.mint)
        assertEquals("DeFi", bySymbol["JUP"]?.badge)
        assertTrue(bySymbol.containsKey("NVDAx"))
        assertTrue(bySymbol.containsKey("BONK"))
        assertTrue(bySymbol.containsKey("GTAVI"))
    }
}
