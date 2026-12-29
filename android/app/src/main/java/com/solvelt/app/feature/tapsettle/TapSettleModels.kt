package com.solvelt.app.feature.tapsettle

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.FiatRatesData
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PosQuoteResponseDto
import com.solvelt.app.core.network.QuickBuyQuoteResponseDto
import com.solvelt.app.core.network.VerifyReceiptResponseDto
import com.solvelt.app.feature.account.MerchantProfile
import com.solvelt.app.feature.account.SavedWallet
import kotlinx.serialization.Serializable

enum class TapSettleMode(val label: String) {
    MERCHANT("Collect POS"),
    BUYER("Pay Checkout"),
}

enum class PosInputMode(val label: String) {
    KEYPAD("Keypad"),
    CATALOG("Menu"),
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
    BUSINESS_WALLET("Business Wallet"),
    DEMO_MERCHANT("Test Merchant"),
    CUSTOM("Custom / .skr"),
}

@Serializable
data class MerchantInvoiceSnapshot(
    val businessName: String,
    val businessCategory: String = "",
    val businessAddress: String = "",
    val businessEmail: String = "",
    val businessPhone: String = "",
    val taxId: String = "",
    val taxRateBps: Int = 0,
    val taxLabel: String = "VAT",
    val receiptFooter: String = "",
    val logoBase64: String = "",
)

data class LensRugTokenShortcut(
    val mint: String,
    val symbol: String,
)

data class TreasurySweepAsset(
    val mint: String,
    val symbol: String,
    val name: String,
    val issuerName: String = "",
    val isRwa: Boolean = true,
    val decimals: Int = 6,
    val priceUsd: Double? = null,
    val priceChange24hPct: Double? = null,
)

data class TreasurySweepUiState(
    val visible: Boolean = false,
    val loadingAssets: Boolean = false,
    val assets: List<TreasurySweepAsset> = emptyList(),
    val selectedMint: String = "",
    val selectedPercent: Int = 30,
    val amountUsdcInput: String = "",
    val quote: QuickBuyQuoteResponseDto? = null,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val signature: String? = null,
    val explorerUrl: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val vaultRecipientDisplay: String = "",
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
    val subtotalFiatDisplay: String? = null,
    val taxLabel: String = "VAT",
    val taxRateBps: Int = 0,
    val taxFiatDisplay: String? = null,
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
    val settledMint: String? = null,
    val statusMessage: String? = null,
    val itemNote: String = "",
    val merchantProfile: MerchantInvoiceSnapshot? = null,
    val createdAtEpochSec: Long = System.currentTimeMillis() / 1000L,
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
    val activeMode: TapSettleMode = TapSettleMode.BUYER,
    val currency: FiatCurrency = FiatCurrency.NGN,
    val amountInput: String = "25000",
    val merchantMode: MerchantTargetMode = MerchantTargetMode.DEMO_MERCHANT,
    val merchantModeUserSelected: Boolean = false,
    val customMerchantInput: String = "",
    val merchantProfile: MerchantProfile = MerchantProfile(),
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
    val merchantAutoWatchActive: Boolean = false,
    val merchantAutoWatchStatus: String? = null,
    val pendingClusterSwitchUri: String? = null,
    val pendingClusterTarget: ClusterConfig? = null,
    val cloudReceiptsSyncing: Boolean = false,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val errorMessage: String? = null,
    val tipPercent: Int = 0,
    val splitCount: Int = 1,
    val itemNote: String = "",
    val soundboxEnabled: Boolean = true,
    val posInputMode: PosInputMode = PosInputMode.KEYPAD,
    val catalogItems: List<PosCatalogItem> = emptyList(),
    val cartQuantities: Map<String, Int> = emptyMap(),
    val treasurySweep: TreasurySweepUiState = TreasurySweepUiState(),
    val receiptHistory: List<VerifiedReceiptRecord> = emptyList(),
    val sweepHistory: List<VerifiedTreasurySweepRecord> = emptyList(),
    val todayVerifiedCount: Int = 0,
    val todayVerifiedUsdcTotal: Double = 0.0,
    val hideBuyerBalances: Boolean = false,
    val isMerchantAccount: Boolean = false,
    val savedWalletsForCluster: List<SavedWallet> = emptyList(),
)

internal fun defaultTapSettleMode(isMerchantAccount: Boolean): TapSettleMode =
    if (isMerchantAccount) TapSettleMode.MERCHANT else TapSettleMode.BUYER
