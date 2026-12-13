package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.proxy.FiatCurrency
import com.solvelt.app.core.proxy.PosVerifyResponse
import com.solvelt.app.core.proxy.VerifyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSettleStateMachineTest {
    private fun verifyResponse(
        status: VerifyStatus,
        verifiedPaid: Boolean,
        confirmed: Boolean,
        observedDeltaRaw: String,
        expectedMinUsdcRaw: String = "18164909",
    ) = PosVerifyResponse(
        status = status,
        verifiedPaid = verifiedPaid,
        confirmed = confirmed,
        confirmationStatus = if (confirmed) "confirmed" else null,
        cluster = "devnet",
        usdcMint = ClusterConfig.DEVNET.usdcMint,
        signature = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
        merchantAddress = DEMO_MERCHANT_ADDRESS,
        merchantPreBalanceRaw = "10000000",
        currentBalanceRaw = "28164909",
        observedDeltaRaw = observedDeltaRaw,
        observedDeltaUsdc = TapSettleStateMachine.formatRawTokenAmount(observedDeltaRaw),
        expectedMinUsdcRaw = expectedMinUsdcRaw,
        reason = null,
    )

    @Test
    fun canMarkPaidRejectsUnconfirmedZeroDeltaAndPartialSettlements() {
        // Memo-only spoof confirmed on-chain with 0 USDC balance delta -> NEVER PAID
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(
                    status = VerifyStatus.CONFIRMED,
                    verifiedPaid = false,
                    confirmed = true,
                    observedDeltaRaw = "0",
                ),
            ),
        )

        // Unconfirmed transaction even if balance changed -> NEVER PAID
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(
                    status = VerifyStatus.SUBMITTED,
                    verifiedPaid = false,
                    confirmed = false,
                    observedDeltaRaw = "18164909",
                ),
            ),
        )

        // Partial payment below target -> NEVER PAID even if server flag lied
        assertFalse(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(
                    status = VerifyStatus.PAID,
                    verifiedPaid = true,
                    confirmed = true,
                    observedDeltaRaw = "18164908",
                    expectedMinUsdcRaw = "18164909",
                ),
            ),
        )

        // Confirmed AND observed delta >= expected -> PAID
        assertTrue(
            TapSettleStateMachine.canMarkPaid(
                verifyResponse(
                    status = VerifyStatus.PAID,
                    verifiedPaid = true,
                    confirmed = true,
                    observedDeltaRaw = "18164909",
                    expectedMinUsdcRaw = "18164909",
                ),
            ),
        )
    }

    @Test
    fun enforcesStrictLifecycleTransitions() {
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CREATED, PaymentStage.QUOTED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.QUOTED, PaymentStage.SIGNED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.SIGNED, PaymentStage.SUBMITTED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.SUBMITTED, PaymentStage.CONFIRMED))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.SUBMITTED, PaymentStage.PAID))
        assertTrue(TapSettleStateMachine.canTransition(PaymentStage.CONFIRMED, PaymentStage.PAID))

        // Illegal shortcuts must be blocked
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.CREATED, PaymentStage.PAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.QUOTED, PaymentStage.PAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.SIGNED, PaymentStage.PAID))
        assertFalse(TapSettleStateMachine.canTransition(PaymentStage.PAID, PaymentStage.CREATED))
    }

    @Test
    fun formatsIndicativeUsdcAndFiatExactly() {
        assertEquals("18.164909", TapSettleStateMachine.computeIndicativeUsdc(25_000.0, 1376.28))
        assertEquals("0.000005", TapSettleStateMachine.formatRawTokenAmount("5", 6))
        assertEquals("18.164909", TapSettleStateMachine.formatRawTokenAmount("18164909", 6))
        assertEquals("₦25,000", TapSettleStateMachine.formatFiatAmount(FiatCurrency.NGN, 25_000.0))
        assertEquals("$25.50", TapSettleStateMachine.formatFiatAmount(FiatCurrency.USD, 25.5))
    }
}
