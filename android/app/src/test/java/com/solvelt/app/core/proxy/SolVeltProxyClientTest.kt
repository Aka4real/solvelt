package com.solvelt.app.core.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolVeltProxyClientTest {
    @Test
    fun parsesLiveFiatRatesResponse() {
        val json = """
            {
              "baseCurrencies": ["usd-coin", "solana"],
              "vsCurrencies": ["ngn", "usd", "eur", "gbp"],
              "rates": {
                "usdc": { "ngn": 1376.28, "usd": 0.9998, "eur": 0.927, "gbp": 0.772 },
                "sol": { "ngn": 79688, "usd": 57.89, "eur": 53.69, "gbp": 44.74 }
              },
              "cached": false,
              "fetchedAt": "2026-12-13T10:14:02.817Z"
            }
        """.trimIndent()

        val parsed = SolVeltProxyClient.parseFiatRates(json)
        assertEquals(1376.28, parsed.usdcRates[FiatCurrency.NGN]!!, 0.0001)
        assertEquals(79688.0, parsed.solRates[FiatCurrency.NGN]!!, 0.0001)
        assertFalse(parsed.cached)
    }

    @Test
    fun parsesDirectUsdcQuoteWithNullOptionalsSafely() {
        val json = """
            {
              "status": "QUOTED",
              "mode": "direct_usdc",
              "cluster": "devnet",
              "usdcMint": "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU",
              "inputMint": "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU",
              "outputMint": "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU",
              "merchantAddress": "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY",
              "payerAddress": null,
              "inAmountRaw": "18164909",
              "expectedOutRaw": "18164909",
              "guaranteedMinUsdcOut": "18164909",
              "guaranteedMinUsdcFormatted": "18.164909",
              "fiat": { "currency": "ngn", "amount": 25000, "usdcRate": 1376.28 },
              "merchantPreBalanceRaw": null
            }
        """.trimIndent()

        val quote = SolVeltProxyClient.parsePosQuote(json)
        assertEquals(SettlementMode.DIRECT_USDC, quote.mode)
        assertEquals("18164909", quote.guaranteedMinUsdcOut)
        assertNull(quote.payerAddress)
        assertNull(quote.merchantPreBalanceRaw)
        assertNull(quote.transactionBase64)
        assertEquals(FiatCurrency.NGN, quote.fiat?.currency)
    }

    @Test
    fun parsesJupiterV2QuoteAndVerifyStatuses() {
        val quoteJson = """
            {
              "status": "QUOTED",
              "mode": "jupiter_v2",
              "cluster": "mainnet",
              "usdcMint": "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
              "inputMint": "So11111111111111111111111111111111111111112",
              "outputMint": "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
              "merchantAddress": "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY",
              "payerAddress": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
              "inAmountRaw": "317000000",
              "expectedOutRaw": "18350000",
              "guaranteedMinUsdcOut": "18165000",
              "guaranteedMinUsdcFormatted": "18.165",
              "slippageBps": 50,
              "priceImpact": -0.014,
              "router": "metis",
              "transaction": "AQABBase64Tx==",
              "transactionVersion": 0,
              "lastValidBlockHeight": "300000000",
              "requestId": "req-123",
              "gasless": false,
              "merchantPreBalanceRaw": "5000000"
            }
        """.trimIndent()

        val quote = SolVeltProxyClient.parsePosQuote(quoteJson)
        assertEquals(SettlementMode.JUPITER_V2, quote.mode)
        assertEquals("metis", quote.router)
        assertEquals("AQABBase64Tx==", quote.transactionBase64)
        assertEquals("req-123", quote.requestId)
        assertEquals("5000000", quote.merchantPreBalanceRaw)

        val verifyPaidJson = """
            {
              "status": "PAID",
              "verifiedPaid": true,
              "confirmed": true,
              "confirmationStatus": "confirmed",
              "cluster": "devnet",
              "usdcMint": "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU",
              "signature": "sig123",
              "merchantAddress": "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY",
              "merchantPreBalanceRaw": "0",
              "currentBalanceRaw": "18164909",
              "observedDeltaRaw": "18164909",
              "observedDeltaUsdc": "18.164909",
              "expectedMinUsdcRaw": "18164909"
            }
        """.trimIndent()
        val verify = SolVeltProxyClient.parsePosVerify(verifyPaidJson)
        assertEquals(VerifyStatus.PAID, verify.status)
        assertTrue(verify.verifiedPaid)
        assertTrue(verify.confirmed)
        assertNull(verify.reason)
    }
}
