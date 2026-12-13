package com.solvelt.app.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinGeckoAttributionTest {

    @Test
    fun attributionUrlsIncludeUtmReferralParams() {
        assertEquals(
            "https://www.coingecko.com/?utm_source=solvelt&utm_medium=referral",
            DataProvider.CoinGecko.url,
        )
        assertEquals(
            "https://www.geckoterminal.com/?utm_source=solvelt&utm_medium=referral",
            DataProvider.GeckoTerminal.url,
        )
    }

    @Test
    fun attributionLabelsDoNotImplyEndorsementOrPartnership() {
        for (provider in DataProvider.entries) {
            val lower = provider.label.lowercase()
            assertFalse(lower.contains("partner"))
            assertFalse(lower.contains("official"))
            assertFalse(lower.contains("endorsed"))
            assertFalse(lower.contains("powered by"))
            assertTrue(provider.url.endsWith("?utm_source=solvelt&utm_medium=referral"))
        }
    }
}
