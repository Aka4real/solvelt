package com.solvelt.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.solvelt.app.ui.LensRugCallbacks
import com.solvelt.app.ui.PulseCallbacks
import com.solvelt.app.ui.SolVeltApp
import com.solvelt.app.ui.TapSettleCallbacks
import com.solvelt.app.ui.theme.SolVeltTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            dispatchIncomingIntent(intent)
        }

        setContent {
            SolVeltTheme {
                val wallet by viewModel.walletState.collectAsStateWithLifecycle()
                val cluster by viewModel.cluster.collectAsStateWithLifecycle()
                val testTx by viewModel.testTx.collectAsStateWithLifecycle()
                val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
                val tapSettle by viewModel.tapSettleState.collectAsStateWithLifecycle()
                val lensRug by viewModel.lensRugState.collectAsStateWithLifecycle()
                val pulse by viewModel.pulseState.collectAsStateWithLifecycle()

                SolVeltApp(
                    wallet = wallet,
                    cluster = cluster,
                    testTx = testTx,
                    selectedTab = selectedTab,
                    onSelectTab = viewModel::selectTab,
                    tapSettle = tapSettle,
                    tapSettleCallbacks = TapSettleCallbacks(
                        onSelectMode = viewModel::selectTapSettleMode,
                        onRefreshRates = viewModel::refreshFiatRates,
                        onSelectCurrency = viewModel::selectTapSettleCurrency,
                        onKeypadPress = viewModel::onTapSettleKeypadPress,
                        onSelectPreset = viewModel::selectTapSettlePreset,
                        onSelectMerchantMode = viewModel::selectTapSettleMerchantMode,
                        onCustomMerchantChange = viewModel::updateTapSettleCustomMerchant,
                        onCreateInvoice = viewModel::createTapSettleInvoice,
                        onSimulateTapCheckout = viewModel::simulateTapCheckout,
                        onOpenQrScanner = viewModel::openQrScanner,
                        onDismissQrScanner = viewModel::dismissQrScanner,
                        onManualUriChange = viewModel::updateManualUriInput,
                        onIngestUri = viewModel::handleIncomingSolanaPayUri,
                        onRefreshBuyerTokens = viewModel::refreshBuyerTokens,
                        onSelectBuyerToken = viewModel::selectBuyerToken,
                        onVerifyTokenInLensRug = viewModel::openTokenInLensRug,
                        onSwitchToDemoMerchant = viewModel::switchTapSettleToDemoMerchant,
                        onRequestQuote = viewModel::requestTapSettleQuote,
                        onPayInvoice = { viewModel.payTapSettleInvoice(this) },
                        onExternalSigChange = viewModel::updateExternalSig,
                        onVerifyExternalSig = viewModel::verifyExternalSig,
                        onRetryVerify = viewModel::retryTapSettleVerify,
                        onResetInvoice = viewModel::resetTapSettleInvoice,
                        onDismissError = viewModel::dismissTapSettleError,
                        onSelectTipPercent = viewModel::selectTapSettleTipPercent,
                        onSelectSplitCount = viewModel::selectTapSettleSplitCount,
                        onClearReceiptHistory = viewModel::clearTapSettleReceipts,
                    ),
                    lensRug = lensRug,
                    lensRugCallbacks = LensRugCallbacks(
                        onToggleScanner = viewModel::toggleLensRugScanner,
                        onInspectMint = viewModel::inspectLensRugMint,
                        onOpenPasteDialog = viewModel::openLensRugPasteDialog,
                        onDismissPasteDialog = viewModel::dismissLensRugPasteDialog,
                        onPasteInputChange = viewModel::updateLensRugPasteInput,
                        onSubmitPaste = viewModel::submitLensRugPaste,
                        onSelectQuickBuyAmount = viewModel::selectLensRugQuickBuyAmount,
                        onQuickBuyClick = { viewModel.triggerLensRugQuickBuy(this) },
                        onDismissError = viewModel::dismissLensRugError,
                    ),
                    pulse = pulse,
                    pulseCallbacks = PulseCallbacks(
                        onRefresh = viewModel::refreshPulse,
                        onOpenTokenInLensRug = viewModel::openPulseTokenInLensRug,
                        onSyncWidget = viewModel::syncPulseWidget,
                        onDismissError = viewModel::dismissPulseError,
                    ),
                    onSelectCluster = viewModel::selectCluster,
                    onConnect = { viewModel.connect(this) },
                    onDisconnect = viewModel::disconnect,
                    onDismissError = viewModel::dismissWalletError,
                    onTestSignAndBroadcast = { viewModel.testDevnetSignAndBroadcast(this) },
                )
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchIncomingIntent(intent)
    }

    private fun dispatchIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (data.scheme.equals("solana", ignoreCase = true)) {
                    viewModel.handleIncomingSolanaPayUri(data.toString())
                } else if (data.scheme.equals("solvelt", ignoreCase = true)) {
                    viewModel.handleSolVeltDeepLink(data)
                }
            }
            Intent.ACTION_SEND -> {
                val mime = intent.type.orEmpty()
                if (mime.startsWith("image/", ignoreCase = true)) {
                    val streamUri = IntentCompat.getParcelableExtra(
                        intent,
                        Intent.EXTRA_STREAM,
                        Uri::class.java,
                    )
                    if (streamUri != null) {
                        viewModel.handleSharedImageUri(this, streamUri)
                    }
                } else {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        viewModel.handleSharedText(sharedText)
                    } else {
                        val streamUri = IntentCompat.getParcelableExtra(
                            intent,
                            Intent.EXTRA_STREAM,
                            Uri::class.java,
                        )
                        if (streamUri != null) {
                            viewModel.handleSharedImageUri(this, streamUri)
                        }
                    }
                }
            }
        }
    }
}
