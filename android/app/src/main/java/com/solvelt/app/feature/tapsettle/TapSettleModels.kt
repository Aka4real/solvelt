package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.proxy.FiatCurrency
import com.solvelt.app.core.proxy.FiatRatesResponse
import com.solvelt.app.core.proxy.PosQuoteResponse

/** Strict on-chain settlement lifecycle. Never skip directly to PAID without delta verification. */
enum class PaymentStage(val stepIndex: Int, val label: String) {
    CREATED(0, "Created"),
    QUOTED(1, "Quoted"),
    SIGNED(2, "Signed"),
    SUBMITTED(3, "Submitted"),
    CONFIRMED(4, "Confirmed"),
    PAID(5, "Paid"),
    FAILED(-1, "Failed");

    companion object {
        val LIFECYCLE_STEPS: List<PaymentStage> = listOf(CREATED, QUOTED, SIGNED, SUBMITTED, CONFIRMED, PAID)
    }
}

enum class PaymentAsset(val title: String, val subtitle: String) {
    USDC("USDC", "Direct SPL USDC"),
    SOL("SOL → USDC", "Jupiter Swap V2 (Mainnet)"),
}

enum class MerchantTargetMode(val label: String) {
    DEMO_MERCHANT("Demo Merchant"),
    CONNECTED_WALLET("My Wallet"),
    CUSTOM("Custom"),
}

/** Distinct 32-byte Base58 Solana address used for single-device Devnet "Simulate Tap" demos. */
const val DEMO_MERCHANT_ADDRESS = "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY"

data class TapSettleInvoice(
    val invoiceId: String,
    val cluster: ClusterConfig,
    val merchantAddress: String,
    val fiatCurrency: FiatCurrency,
    val fiatAmount: Double,
    val fiatDisplay: String,
    val indicativeUsdc: String,
    val usdcRateAtCreation: Double,
    val solanaPayUri: String,
    val stage: PaymentStage,
    val paymentAsset: PaymentAsset = PaymentAsset.USDC,
    val quote: PosQuoteResponse? = null,
    val merchantPreBalanceRaw: String? = null,
    val signature: String? = null,
    val explorerUrl: String? = null,
    val observedDeltaRaw: String? = null,
    val observedDeltaUsdc: String? = null,
    val confirmationStatus: String? = null,
    val statusMessage: String? = null,
)

data class TapSettleUiState(
    val currency: FiatCurrency = FiatCurrency.NGN,
    val amountInput: String = "25000",
    val merchantMode: MerchantTargetMode = MerchantTargetMode.DEMO_MERCHANT,
    val customMerchantInput: String = "",
    val rates: FiatRatesResponse? = null,
    val ratesLoading: Boolean = false,
    val ratesError: String? = null,
    val invoice: TapSettleInvoice? = null,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val errorMessage: String? = null,
)
