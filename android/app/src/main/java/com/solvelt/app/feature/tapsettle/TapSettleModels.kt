package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.FiatRatesData
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PosQuoteResponseDto
import com.solvelt.app.core.network.VerifyReceiptResponseDto

enum class TapSettleMode(val label: String) {
    MERCHANT("Merchant POS"),
    BUYER("Buyer Tap"),
}

/** Strict on-chain settlement lifecycle. Never skip directly to PAID without delta verification. */
enum class PaymentStage(val stepIndex: Int, val label: String) {
    CREATED(0, "Created"),
    QUOTED(1, "Quoted"),
    SIGNED(2, "Signed"),
    SUBMITTED(3, "Submitted"),
    CONFIRMED(4, "Confirmed"),
    PAID(5, "Paid"),
    UNDERPAID(-1, "Underpaid"),
    FAILED(-2, "Failed");

    companion object {
        val LIFECYCLE_STEPS: List<PaymentStage> = listOf(CREATED, QUOTED, SIGNED, SUBMITTED, CONFIRMED, PAID)
    }
}

enum class MerchantTargetMode(val label: String) {
    CONNECTED_WALLET("Connected Wallet"),
    DEMO_MERCHANT("Test Merchant"),
    CUSTOM("Custom / .skr"),
}

data class LensRugTokenShortcut(
    val mint: String,
    val symbol: String,
)

/** Distinct 32-byte Base58 Solana address used for single-device Devnet "Simulate Tap" demos. */
const val DEMO_MERCHANT_ADDRESS = "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY"

data class TapSettleInvoice(
    val invoiceId: String,
    val cluster: ClusterConfig,
    val merchantInput: String,
    val resolvedMerchantPubkey: String? = null,
    val skrDomain: String? = null,
    val merchantLabel: String = "SolVelt Merchant",
    val fiatCurrency: FiatCurrency? = null,
    val fiatAmount: Double? = null,
    val fiatDisplay: String? = null,
    val tipPercent: Int = 0,
    val splitCount: Int = 1,
    val targetUsdcDisplay: String,
    val targetUsdcAtomic: String,
    val usdcRateAtCreation: Double? = null,
    val solanaPayUri: String,
    val stage: PaymentStage,
    val selectedInputMint: String = cluster.usdcMint,
    val selectedTokenSymbol: String = "USDC",
    val selectedTokenDecimals: Int = 6,
    val quote: PosQuoteResponseDto? = null,
    val signature: String? = null,
    val explorerUrl: String? = null,
    val verifyResult: VerifyReceiptResponseDto? = null,
    val statusMessage: String? = null,
) {
    val effectiveMerchantPubkey: String?
        get() = quote?.merchantPubkey ?: resolvedMerchantPubkey

    val expectedSettlementAtomic: String
        get() = when (quote?.routeMode) {
            com.solvelt.app.core.network.RouteMode.SOL_DIRECT_DEVNET ->
                quote.minGuaranteedLamports ?: quote.inAmountAtomic
            else ->
                quote?.minGuaranteedUsdcAtomic ?: targetUsdcAtomic
        }
}

data class TapSettleUiState(
    val activeMode: TapSettleMode = TapSettleMode.MERCHANT,
    val currency: FiatCurrency = FiatCurrency.NGN,
    val amountInput: String = "25000",
    val merchantMode: MerchantTargetMode = MerchantTargetMode.DEMO_MERCHANT,
    val merchantModeUserSelected: Boolean = false,
    val customMerchantInput: String = "",
    val rates: FiatRatesData? = null,
    val ratesLoading: Boolean = false,
    val ratesError: String? = null,
    val invoice: TapSettleInvoice? = null,
    val buyerTokens: List<LiquidTokenDto> = emptyList(),
    val buyerTokensLoading: Boolean = false,
    val buyerTokensError: String? = null,
    val showQrScanner: Boolean = false,
    val manualUriInput: String = "",
    val externalSignatureInput: String = "",
    val nfcAvailable: Boolean = false,
    val nfcBroadcastActive: Boolean = false,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val errorMessage: String? = null,
    val tipPercent: Int = 0,
    val splitCount: Int = 1,
    val receiptHistory: List<VerifiedReceiptRecord> = emptyList(),
    val todayVerifiedCount: Int = 0,
    val todayVerifiedUsdcTotal: Double = 0.0,
)
