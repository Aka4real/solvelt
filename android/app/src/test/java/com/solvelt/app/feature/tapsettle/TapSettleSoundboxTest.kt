package com.solvelt.app.feature.tapsettle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSettleSoundboxTest {

    @Test
    fun `normalizes multi-currency fiat labels cleanly for speech`() {
        assertEquals("25,000 Naira", SoundboxPhraseBuilder.normalizeFiatForSpeech("₦25,000"))
        assertEquals("1 dollar", SoundboxPhraseBuilder.normalizeFiatForSpeech("$1.00"))
        assertEquals("15.5 dollars", SoundboxPhraseBuilder.normalizeFiatForSpeech("$15.50"))
        assertEquals("45 euros", SoundboxPhraseBuilder.normalizeFiatForSpeech("€45.00"))
        assertEquals("1 pound", SoundboxPhraseBuilder.normalizeFiatForSpeech("£1"))
        assertEquals("500 pesos", SoundboxPhraseBuilder.normalizeFiatForSpeech("₱500"))
        assertEquals("42.5 ringgit", SoundboxPhraseBuilder.normalizeFiatForSpeech("RM 42.50"))
        assertEquals("", SoundboxPhraseBuilder.normalizeFiatForSpeech("   "))
    }

    @Test
    fun `normalizes atomic token receipt amounts without noisy decimals`() {
        assertEquals("15.62 USDC", SoundboxPhraseBuilder.normalizeTokenReceiptForSpeech("+15.620000 USDC"))
        assertEquals("10 USDC", SoundboxPhraseBuilder.normalizeTokenReceiptForSpeech("10.00 usdc"))
        assertEquals("0.11 SOL", SoundboxPhraseBuilder.normalizeTokenReceiptForSpeech("+0.106 SOL"))
    }

    @Test
    fun `builds verified paid announcement with item or merchant context`() {
        val withItem = SoundboxPhraseBuilder.buildPaidAnnouncement(
            fiatDisplay = "₦25,000",
            receivedDisplay = "+15.62 USDC",
            merchantLabel = "Kopa Cafe",
            itemNote = "2x Oat Latte",
        )
        assertEquals(
            "Payment verified on chain. 25,000 Naira, 15.62 USDC received for 2x Oat Latte.",
            withItem,
        )

        val withMerchant = SoundboxPhraseBuilder.buildPaidAnnouncement(
            fiatDisplay = "$20.00",
            receivedDisplay = "+20 USDC",
            merchantLabel = "Lagos Roasters",
            itemNote = "",
        )
        assertEquals(
            "Payment verified on chain. 20 dollars, 20 USDC received for Lagos Roasters.",
            withMerchant,
        )

        val genericMerchantNoFiat = SoundboxPhraseBuilder.buildPaidAnnouncement(
            fiatDisplay = null,
            receivedDisplay = "+5.50 USDC",
            merchantLabel = "SolVelt Merchant",
            itemNote = "",
        )
        assertEquals(
            "Payment verified on chain. 5.5 USDC received.",
            genericMerchantNoFiat,
        )
    }

    @Test
    fun `builds distinct anti-fraud alert and test phrases`() {
        val underpaid = SoundboxPhraseBuilder.buildAlertAnnouncement(isUnderpaid = true)
        val failed = SoundboxPhraseBuilder.buildAlertAnnouncement(isUnderpaid = false)
        assertTrue(underpaid.contains("Underpaid transaction", ignoreCase = true))
        assertTrue(underpaid.contains("Do not release goods", ignoreCase = true))
        assertTrue(failed.contains("Payment failed on chain", ignoreCase = true))
        assertTrue(failed.contains("Do not release goods", ignoreCase = true))
        assertTrue(SoundboxPhraseBuilder.buildTestAnnouncement().isNotBlank())
    }
}
