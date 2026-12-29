package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.VerifyReceiptResponseDto
import com.solvelt.app.core.network.VerifyReceiptStatus
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.solana.SolanaRpc
import java.math.BigInteger
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSettleStateMachineTest {
    private fun verifyResponse(
        status: VerifyReceiptStatus,
        receivedAtomic: String,
        shortfallAtomic: String = "0",
    ) = VerifyReceiptResponseDto(
        status = status,
        receivedAtomic = receivedAtomic,
        shortfallAtomic = shortfallAtomic,
        slot = 345000000L,
        confirmedAt = "2026-12-13T18:00:00Z",
        explorerUrl = "https://explorer.solana.com/tx/sig?cluster=devnet",
    )

    @Test
    fun canMarkPaidRejectsPendingUnderpaidFailedAndClientShortfall() {
        // Pending -> NEVER PAID
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(VerifyReceiptStatus.PENDING, "18164909"),
                minExpectedAtomic = "18164909",
            ),
        )

        // Underpaid -> NEVER PAID
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(VerifyReceiptStatus.UNDERPAID, "0", shortfallAtomic = "18164909"),
                minExpectedAtomic = "18164909",
            ),
        )

        // Failed -> NEVER PAID
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(VerifyReceiptStatus.FAILED, "0", shortfallAtomic = "18164909"),
                minExpectedAtomic = "18164909",
            ),
        )

        // Replayed -> NEVER PAID even if receivedAtomic >= minExpectedAtomic
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(VerifyReceiptStatus.REPLAYED, "18164909"),
                minExpectedAtomic = "18164909",
            ),
        )

        // Server claims PAID but receivedAtomic < minExpectedAtomic -> NEVER PAID
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(VerifyReceiptStatus.PAID, "18164908"),
                minExpectedAtomic = "18164909",
            ),
        )

        // Confirmed PAID and receivedAtomic >= minExpectedAtomic -> PAID
        assertTrue(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(VerifyReceiptStatus.PAID, "18164909"),
                minExpectedAtomic = "18164909",
            ),
        )
    }

    @Test
    fun enforcesStrictLifecycleTransitions() {
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CREATED, PaymentStage.QUOTED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CREATED, PaymentStage.SUBMITTED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.QUOTED, PaymentStage.SIGNED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.SIGNED, PaymentStage.SUBMITTED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.SUBMITTED, PaymentStage.CONFIRMED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CONFIRMED, PaymentStage.PAID))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CONFIRMED, PaymentStage.UNDERPAID))

        // Illegal shortcuts must be blocked
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.CREATED, PaymentStage.PAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.QUOTED, PaymentStage.PAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.SIGNED, PaymentStage.PAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.PAID, PaymentStage.CREATED))
    }

    @Test
    fun canMarkPaidRejectsReplayedEvenWithClaimedInvoiceIdAndReason() {
        val replayed = VerifyReceiptResponseDto(
            status = VerifyReceiptStatus.REPLAYED,
            receivedAtomic = "99999999",
            shortfallAtomic = "0",
            slot = 345000010L,
            confirmedAt = "2026-12-13T18:01:00Z",
            explorerUrl = "https://explorer.solana.com/tx/replayed?cluster=devnet",
            reason = "signature already claimed",
            claimedInvoiceId = "SV-PREV01",
        )
        assertFalse(TapSettleStateMachine.canMarkPaid(replayed, minExpectedAtomic = "1"))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CREATED, PaymentStage.SUBMITTED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.SUBMITTED, PaymentStage.FAILED))
    }

    @Test
    fun formatsIndicativeUsdcSixCurrenciesAndKeypad() {
        assertEquals("18.164909", TapSettleStateMachine.computeIndicativeUsdc(25_000.0, 1376.28))
        assertEquals(BigInteger("18164909"), TapSettleStateMachine.parseUsdcDisplayToAtomic("18.164909"))
        assertEquals("₦25,000", TapSettleStateMachine.formatFiatAmount(FiatCurrency.NGN, 25_000.0))
        assertEquals("$25.50", TapSettleStateMachine.formatFiatAmount(FiatCurrency.USD, 25.5))
        assertEquals("₱1,000", TapSettleStateMachine.formatFiatAmount(FiatCurrency.PHP, 1_000.0))
        assertEquals("RM250", TapSettleStateMachine.formatFiatAmount(FiatCurrency.MYR, 250.0))

        var input = "0"
        input = TapSettleStateMachine.applyKeypadPress(input, "2")
        input = TapSettleStateMachine.applyKeypadPress(input, "5")
        input = TapSettleStateMachine.applyKeypadPress(input, ".")
        input = TapSettleStateMachine.applyKeypadPress(input, "5")
        input = TapSettleStateMachine.applyKeypadPress(input, "9")
        input = TapSettleStateMachine.applyKeypadPress(input, "7") // clamped to 2 decimals
        assertEquals("25.59", input)
        assertEquals("25.5", TapSettleStateMachine.applyKeypadPress(input, "BACKSPACE"))
        assertEquals("", TapSettleStateMachine.applyKeypadPress(input, "CLEAR"))
    }

    @Test
    fun evaluatesDevnetParsedTransactionBalanceDeltasAccurately() {
        val splTx = JSONObject(
            """
            {
              "slot": 310000,
              "blockTime": 1797156800,
              "meta": {
                "err": null,
                "preTokenBalances": [],
                "postTokenBalances": [
                  {
                    "mint": "${ClusterConfig.DEVNET.usdcMint}",
                    "owner": "$DEMO_MERCHANT_ADDRESS",
                    "uiTokenAmount": { "amount": "18165000", "decimals": 6 }
                  }
                ]
              }
            }
            """.trimIndent(),
        )
        val splPaid = SolanaRpc.evaluateParsedTransactionJson(
            tx = splTx,
            signature = "sigSpl",
            merchantPubkey = DEMO_MERCHANT_ADDRESS,
            expectedMint = ClusterConfig.DEVNET.usdcMint,
            minExpectedAtomic = "18165000",
            cluster = ClusterConfig.DEVNET,
        )
        assertEquals(VerifyReceiptStatus.PAID, splPaid.status)
        assertEquals("18165000", splPaid.receivedAtomic)

        val solTx = JSONObject(
            """
            {
              "slot": 310001,
              "blockTime": 1797156810,
              "meta": {
                "err": null,
                "preBalances": [500000000, 10000000],
                "postBalances": [429995000, 80000000]
              },
              "transaction": {
                "message": {
                  "accountKeys": [
                    { "pubkey": "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU" },
                    { "pubkey": "$DEMO_MERCHANT_ADDRESS" }
                  ]
                }
              }
            }
            """.trimIndent(),
        )
        val solUnderpaid = SolanaRpc.evaluateParsedTransactionJson(
            tx = solTx,
            signature = "sigSol",
            merchantPubkey = DEMO_MERCHANT_ADDRESS,
            expectedMint = SolanaPda.SOL_MINT_BASE58,
            minExpectedAtomic = "100000000",
            cluster = ClusterConfig.DEVNET,
        )
        assertEquals(VerifyReceiptStatus.UNDERPAID, solUnderpaid.status)
        assertEquals("70000000", solUnderpaid.receivedAtomic)
        assertEquals("30000000", solUnderpaid.shortfallAtomic)
    }

    @Test
    fun computesFixedPointTipAndSplitFiatAmountsAccurately() {
        assertEquals(25_000.0, TapSettleStateMachine.computeTippedSplitFiatAmount(25_000.0, 0, 1), 1e-6)
        assertEquals(27_500.0, TapSettleStateMachine.computeTippedSplitFiatAmount(25_000.0, 10, 1), 1e-6)
        assertEquals(10_000.0, TapSettleStateMachine.computeTippedSplitFiatAmount(30_000.0, 0, 3), 1e-6)
        // 100.00 + 15% tip = 115.00; split 4 ways = 28.75
        assertEquals(28.75, TapSettleStateMachine.computeTippedSplitFiatAmount(100.0, 15, 4), 1e-6)
        // Zero and negative inputs stay clamped cleanly at 0.0
        assertEquals(0.0, TapSettleStateMachine.computeTippedSplitFiatAmount(0.0, 10, 2), 1e-6)
        assertEquals(0.0, TapSettleStateMachine.computeTippedSplitFiatAmount(-50.0, 10, 2), 1e-6)
    }

    @Test
    fun computesInvoiceBreakdownWithTaxTipAndSplit() {
        val plain = TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = 10_000.0,
            taxRateBps = 0,
            tipPercent = 0,
            splitCount = 1,
        )
        assertEquals(10_000.0, plain.subtotalFiat, 1e-6)
        assertEquals(0, plain.taxRateBps)
        assertEquals(0.0, plain.taxFiat, 1e-6)
        assertEquals(10_000.0, plain.grossTotalFiat, 1e-6)
        assertEquals(10_000.0, plain.perSplitFiat, 1e-6)

        val vatOnly = TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = 10_000.0,
            taxRateBps = 750,
            tipPercent = 0,
            splitCount = 1,
        )
        assertEquals(750, vatOnly.taxRateBps)
        assertEquals(750.0, vatOnly.taxFiat, 1e-6)
        assertEquals(10_750.0, vatOnly.grossTotalFiat, 1e-6)
        assertEquals(10_750.0, vatOnly.perSplitFiat, 1e-6)

        val vatTipSplit = TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = 10_000.0,
            taxRateBps = 750,
            tipPercent = 10,
            splitCount = 2,
        )
        assertEquals(10_000.0, vatTipSplit.subtotalFiat, 1e-6)
        assertEquals(750.0, vatTipSplit.taxFiat, 1e-6)
        assertEquals(1_000.0, vatTipSplit.tipFiat, 1e-6)
        assertEquals(11_750.0, vatTipSplit.grossTotalFiat, 1e-6)
        assertEquals(5_875.0, vatTipSplit.perSplitFiat, 1e-6)

        val zeroAndClamped = TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = 0.0,
            taxRateBps = -100,
            tipPercent = 20,
            splitCount = 4,
        )
        assertEquals(0, zeroAndClamped.taxRateBps)
        assertEquals(0.0, zeroAndClamped.grossTotalFiat, 1e-6)
        assertEquals(0.0, zeroAndClamped.perSplitFiat, 1e-6)

        val maxTax = TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = -25.0,
            taxRateBps = 9999,
            tipPercent = 0,
            splitCount = 1,
        )
        assertEquals(5000, maxTax.taxRateBps)
        assertEquals(0.0, maxTax.grossTotalFiat, 1e-6)
    }

    @Test
    fun tapSettleModeLabelsAndRoleDefaultsMatchPersonalVsMerchant() {
        assertEquals("Collect POS", TapSettleMode.MERCHANT.label)
        assertEquals("Pay Checkout", TapSettleMode.BUYER.label)

        val defaultState = TapSettleUiState()
        assertEquals(TapSettleMode.BUYER, defaultState.activeMode)
        assertFalse(defaultState.isMerchantAccount)
        assertFalse(defaultState.hideBuyerBalances)
        assertTrue(defaultState.savedWalletsForCluster.isEmpty())

        assertEquals(TapSettleMode.BUYER, defaultTapSettleMode(isMerchantAccount = false))
        assertEquals(TapSettleMode.MERCHANT, defaultTapSettleMode(isMerchantAccount = true))
    }

    @Test
    fun allowsResumingListeningFromUnderpaidOrFailedButNeverFromPaid() {
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.UNDERPAID, PaymentStage.CREATED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.FAILED, PaymentStage.CREATED))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.PAID, PaymentStage.CREATED))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.PAID, PaymentStage.UNDERPAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.PAID, PaymentStage.FAILED))
    }

    @Test
    fun formatsSettlementAmountsWithCorrectDecimalsAndTickers() {
        assertEquals("2.159455175 SOL", TapSettleStateMachine.formatSettlementAmount("2159455175", isSol = true))
        assertEquals("0.05 SOL", TapSettleStateMachine.formatSettlementAmount("50000000", isSol = true))
        assertEquals("18.165 USDC", TapSettleStateMachine.formatSettlementAmount("18165000", isSol = false))
        assertEquals("5 USDC", TapSettleStateMachine.formatSettlementAmount("5000000", isSol = false))
    }
}
