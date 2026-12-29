package com.solvelt.app.feature.tapsettle

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.FiatRatesData
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.MerchantProfile
import com.solvelt.app.feature.account.MerchantTier
import com.solvelt.app.ui.theme.SolVeltSpacing
import com.solvelt.app.ui.theme.SolVeltTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TapSettleScreen(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onConnect: () -> Unit,
    onSelectMode: (TapSettleMode) -> Unit,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onSimulateTapCheckout: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onDismissQrScanner: () -> Unit,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
    onRefreshBuyerTokens: () -> Unit,
    onSelectBuyerToken: (LiquidTokenDto) -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
    onDismissError: () -> Unit,
    onSelectTipPercent: (Int) -> Unit = {},
    onSelectSplitCount: (Int) -> Unit = {},
    onItemNoteChange: (String) -> Unit = {},
    onClearReceiptHistory: () -> Unit = {},
    onOpenMerchantSettings: () -> Unit = {},
    onToggleSoundbox: () -> Unit = {},
    onTestSoundbox: () -> Unit = {},
    onSelectPosInputMode: (PosInputMode) -> Unit = {},
    onIncrementCartItem: (String) -> Unit = {},
    onDecrementCartItem: (String) -> Unit = {},
    onClearCart: () -> Unit = {},
    onAddCatalogItem: (name: String, priceFiat: Double) -> Unit = { _, _ -> },
    onUpdateCatalogItem: (id: String, name: String, priceFiat: Double) -> Unit = { _, _, _ -> },
    onDeleteCatalogItem: (String) -> Unit = {},
    onResetCatalogDefaults: () -> Unit = {},
    onOpenTreasurySweep: () -> Unit = {},
    onDismissTreasurySweep: () -> Unit = {},
    onSelectSweepAsset: (String) -> Unit = {},
    onSelectSweepPercent: (Int) -> Unit = {},
    onSweepAmountChange: (String) -> Unit = {},
    onRefreshSweepQuote: () -> Unit = {},
    onExecuteMainnetSweep: () -> Unit = {},
    onExecuteDevnetVaultSweep: () -> Unit = {},
    onSwitchToMainnet: () -> Unit = {},
    onSwitchClusterAndLoadPendingUri: () -> Unit = {},
    onToggleMerchantAutoWatch: () -> Unit = {},
    onSelectSpendWallet: (walletId: String) -> Unit = {},
    onStartMerchantCreation: (MerchantTier) -> Unit = {},
    onToggleHideBuyerBalances: () -> Unit = {},
) {
    val motion = MaterialTheme.motionScheme
    var dismissedMerchantSetupCard by remember(uiState.isMerchantAccount, uiState.merchantProfile.hasBusinessDetails) {
        mutableStateOf(false)
    }
    var showTierPickerSheet by remember { mutableStateOf(false) }

    if (uiState.showQrScanner) {
        QrScannerSheet(
            manualUriInput = uiState.manualUriInput,
            onManualUriChange = onManualUriChange,
            onQrDetected = onIngestUri,
            onDismiss = onDismissQrScanner,
        )
    }

    if (showTierPickerSheet) {
        MerchantTierPickerSheet(
            onSelectTier = onStartMerchantCreation,
            onDismiss = { showTierPickerSheet = false },
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
    ) {
        if (uiState.isMerchantAccount) {
            TapSettleModeSwitcher(
                activeMode = uiState.activeMode,
                enabled = !uiState.isBusy,
                onSelectMode = onSelectMode,
            )
        }

        uiState.errorMessage?.let { msg ->
            val target = uiState.pendingClusterTarget
            TapSettleErrorBanner(
                message = msg,
                actionLabel = target?.let { "Switch to ${it.label} & Load Bill" },
                onAction = if (target != null) onSwitchClusterAndLoadPendingUri else null,
                onDismiss = onDismissError,
            )
        }

        AnimatedContent(
            targetState = uiState.activeMode,
            transitionSpec = {
                fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "tapSettleModeContent",
        ) { mode ->
            when (mode) {
                TapSettleMode.MERCHANT -> {
                    if (!uiState.isMerchantAccount) {
                        MerchantAccountGateCard(
                            onStartMerchantCreation = onStartMerchantCreation,
                            onBackToPayCheckout = { onSelectMode(TapSettleMode.BUYER) },
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
                        ) {
                            if (!uiState.merchantProfile.hasBusinessDetails &&
                                !dismissedMerchantSetupCard &&
                                uiState.invoice == null
                            ) {
                                MerchantSetupOnboardingCard(
                                    onStartMerchantCreation = onStartMerchantCreation,
                                    onDismiss = { dismissedMerchantSetupCard = true },
                                )
                            }
                            MerchantModeContent(
                                uiState = uiState,
                                cluster = cluster,
                                wallet = wallet,
                                onRefreshRates = onRefreshRates,
                                onSelectCurrency = onSelectCurrency,
                                onKeypadPress = onKeypadPress,
                                onSelectPreset = onSelectPreset,
                                onSelectMerchantMode = onSelectMerchantMode,
                                onCustomMerchantChange = onCustomMerchantChange,
                                onSelectTipPercent = onSelectTipPercent,
                                onSelectSplitCount = onSelectSplitCount,
                                onItemNoteChange = onItemNoteChange,
                                onCreateInvoice = onCreateInvoice,
                                onSimulateTapCheckout = onSimulateTapCheckout,
                                onExternalSigChange = onExternalSigChange,
                                onVerifyExternalSig = onVerifyExternalSig,
                                onRetryVerify = onRetryVerify,
                                onResetInvoice = onResetInvoice,
                                onClearReceiptHistory = onClearReceiptHistory,
                                onOpenMerchantSettings = onOpenMerchantSettings,
                                onToggleSoundbox = onToggleSoundbox,
                                onTestSoundbox = onTestSoundbox,
                                onSelectPosInputMode = onSelectPosInputMode,
                                onIncrementCartItem = onIncrementCartItem,
                                onDecrementCartItem = onDecrementCartItem,
                                onClearCart = onClearCart,
                                onAddCatalogItem = onAddCatalogItem,
                                onUpdateCatalogItem = onUpdateCatalogItem,
                                onDeleteCatalogItem = onDeleteCatalogItem,
                                onResetCatalogDefaults = onResetCatalogDefaults,
                                onOpenTreasurySweep = onOpenTreasurySweep,
                                onDismissTreasurySweep = onDismissTreasurySweep,
                                onSelectSweepAsset = onSelectSweepAsset,
                                onSelectSweepPercent = onSelectSweepPercent,
                                onSweepAmountChange = onSweepAmountChange,
                                onRefreshSweepQuote = onRefreshSweepQuote,
                                onExecuteMainnetSweep = onExecuteMainnetSweep,
                                onExecuteDevnetVaultSweep = onExecuteDevnetVaultSweep,
                                onSwitchToMainnet = onSwitchToMainnet,
                                onToggleMerchantAutoWatch = onToggleMerchantAutoWatch,
                            )
                        }
                    }
                }
                TapSettleMode.BUYER -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
                    ) {
                        BuyerModeContent(
                            uiState = uiState,
                            cluster = cluster,
                            wallet = wallet,
                            onConnect = onConnect,
                            onSelectSpendWallet = onSelectSpendWallet,
                            onToggleHideBuyerBalances = onToggleHideBuyerBalances,
                            onOpenQrScanner = onOpenQrScanner,
                            onManualUriChange = onManualUriChange,
                            onIngestUri = onIngestUri,
                            onRefreshBuyerTokens = onRefreshBuyerTokens,
                            onSelectBuyerToken = onSelectBuyerToken,
                            onVerifyTokenInLensRug = onVerifyTokenInLensRug,
                            onSwitchToDemoMerchant = onSwitchToDemoMerchant,
                            onRequestQuote = onRequestQuote,
                            onPayInvoice = onPayInvoice,
                            onRetryVerify = onRetryVerify,
                            onResetInvoice = onResetInvoice,
                        )
                        if (!uiState.isMerchantAccount && uiState.invoice == null) {
                            MerchantUpsellFooterCard(
                                onOpenTierPicker = { showTierPickerSheet = true },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "TapSettle Collect POS Light")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, name = "TapSettle Collect POS Dark")
@Composable
private fun TapSettleMerchantPreview() {
    SolVeltTheme(dynamicColor = false) {
        Surface {
            TapSettleScreen(
                uiState = TapSettleUiState(
                    activeMode = TapSettleMode.MERCHANT,
                    isMerchantAccount = true,
                    currency = FiatCurrency.NGN,
                    amountInput = "25000",
                    merchantProfile = MerchantProfile(
                        businessName = "Kano Coffee & Roasters",
                        businessCategory = "Cafe",
                        taxRateBps = 750,
                        taxLabel = "VAT",
                        isRegistered = true,
                    ),
                    rates = FiatRatesData(
                        usdcRates = mapOf(FiatCurrency.NGN to 1376.28, FiatCurrency.USD to 1.0),
                        solRates = mapOf(FiatCurrency.NGN to 79688.0, FiatCurrency.USD to 57.89),
                        cached = false,
                        updatedAt = "2026-12-14T12:00:00Z",
                    ),
                    tipPercent = 10,
                    itemNote = "Single Origin Pour-Over",
                    todayVerifiedCount = 3,
                    todayVerifiedUsdcTotal = 54.80,
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Connected("7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU", "tok"),
                onConnect = {},
                onSelectMode = {},
                onRefreshRates = {},
                onSelectCurrency = {},
                onKeypadPress = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSimulateTapCheckout = {},
                onOpenQrScanner = {},
                onDismissQrScanner = {},
                onManualUriChange = {},
                onIngestUri = {},
                onRefreshBuyerTokens = {},
                onSelectBuyerToken = {},
                onVerifyTokenInLensRug = { _, _ -> },
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onExternalSigChange = {},
                onVerifyExternalSig = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
            )
        }
    }
}

@Preview(showBackground = true, name = "TapSettle Personal Pay Launchpad")
@Composable
private fun TapSettlePersonalPayLaunchpadPreview() {
    SolVeltTheme(dynamicColor = false) {
        Surface {
            TapSettleScreen(
                uiState = TapSettleUiState(
                    activeMode = TapSettleMode.BUYER,
                    isMerchantAccount = false,
                    nfcAvailable = true,
                    buyerTokens = listOf(
                        LiquidTokenDto(
                            mint = ClusterConfig.DEVNET.usdcMint,
                            symbol = "USDC",
                            name = "Devnet USDC",
                            decimals = 6,
                            balance = "42.50",
                            valueUsd = "42.50",
                        ),
                        LiquidTokenDto(
                            mint = SolanaPda.SOL_MINT_BASE58,
                            symbol = "SOL",
                            name = "Solana",
                            decimals = 9,
                            balance = "1.80",
                            valueUsd = "104.20",
                        ),
                    ),
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Connected("7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU", "tok"),
                onConnect = {},
                onSelectMode = {},
                onRefreshRates = {},
                onSelectCurrency = {},
                onKeypadPress = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSimulateTapCheckout = {},
                onOpenQrScanner = {},
                onDismissQrScanner = {},
                onManualUriChange = {},
                onIngestUri = {},
                onRefreshBuyerTokens = {},
                onSelectBuyerToken = {},
                onVerifyTokenInLensRug = { _, _ -> },
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onExternalSigChange = {},
                onVerifyExternalSig = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
            )
        }
    }
}

@Preview(showBackground = true, name = "TapSettle Pay Checkout Active")
@Composable
private fun TapSettleBuyerCheckoutPreview() {
    SolVeltTheme(dynamicColor = false) {
        Surface {
            val invoice = TapSettleInvoice(
                invoiceId = "SV-8B41C2",
                cluster = ClusterConfig.DEVNET,
                merchantInput = DEMO_MERCHANT_ADDRESS,
                resolvedMerchantPubkey = DEMO_MERCHANT_ADDRESS,
                merchantLabel = "Kano Coffee",
                fiatCurrency = FiatCurrency.NGN,
                fiatAmount = 25_000.0,
                fiatDisplay = "₦25,000.00",
                targetUsdcDisplay = "18.165",
                targetUsdcAtomic = "18165000",
                solanaPayUri = "solana:$DEMO_MERCHANT_ADDRESS?amount=18.165",
                stage = PaymentStage.CREATED,
                itemNote = "Table 2 Espresso",
            )
            TapSettleScreen(
                uiState = TapSettleUiState(
                    activeMode = TapSettleMode.BUYER,
                    invoice = invoice,
                    buyerTokens = listOf(
                        LiquidTokenDto(
                            mint = ClusterConfig.DEVNET.usdcMint,
                            symbol = "USDC",
                            name = "Devnet USDC",
                            decimals = 6,
                            balance = "42.50",
                            valueUsd = "42.50",
                        ),
                        LiquidTokenDto(
                            mint = SolanaPda.SOL_MINT_BASE58,
                            symbol = "SOL",
                            name = "Solana",
                            decimals = 9,
                            balance = "1.80",
                            valueUsd = "104.20",
                        ),
                    ),
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Connected("7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU", "tok"),
                onConnect = {},
                onSelectMode = {},
                onRefreshRates = {},
                onSelectCurrency = {},
                onKeypadPress = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSimulateTapCheckout = {},
                onOpenQrScanner = {},
                onDismissQrScanner = {},
                onManualUriChange = {},
                onIngestUri = {},
                onRefreshBuyerTokens = {},
                onSelectBuyerToken = {},
                onVerifyTokenInLensRug = { _, _ -> },
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onExternalSigChange = {},
                onVerifyExternalSig = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
            )
        }
    }
}
