package com.solvelt.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solvelt.app.core.wallet.SolVeltWalletDialogs
import com.solvelt.app.feature.account.SettingsSectionKeys
import com.solvelt.app.ui.AccountCallbacks
import com.solvelt.app.ui.LensRugCallbacks
import com.solvelt.app.ui.PulseCallbacks
import com.solvelt.app.ui.SolVeltApp
import com.solvelt.app.ui.TapSettleCallbacks
import com.solvelt.app.ui.launch.SolVeltLaunchContainer
import com.solvelt.app.ui.launch.SplashIconAnchor
import com.solvelt.app.ui.launch.isReducedMotionEnabled
import com.solvelt.app.ui.theme.SolVeltTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Volatile
    private var firstFrameComposed = false
    private var launchAnimationStarted by mutableStateOf(false)
    private var splashIconAnchor by mutableStateOf<SplashIconAnchor?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val reducedMotion = isReducedMotionEnabled(this)
        if (reducedMotion) {
            viewModel.markLaunchAnimationComplete()
        } else if (viewModel.shouldShowLaunchOverlay.value) {
            splashScreen.setKeepOnScreenCondition { !firstFrameComposed }
            splashScreen.setOnExitAnimationListener { provider ->
                runCatching {
                    val iconView = provider.iconView
                    if (iconView.width > 0 && iconView.height > 0) {
                        val location = IntArray(2)
                        iconView.getLocationInWindow(location)
                        splashIconAnchor = SplashIconAnchor(
                            centerX = location[0] + iconView.width / 2f,
                            centerY = location[1] + iconView.height / 2f,
                            containerSizePx = minOf(iconView.width, iconView.height).toFloat(),
                        )
                    }
                }
                provider.remove()
                launchAnimationStarted = true
            }
        }

        if (savedInstanceState == null) {
            dispatchIncomingIntent(intent)
        }

        setContent {
            SolVeltTheme {
                SideEffect {
                    firstFrameComposed = true
                }

                val wallet by viewModel.walletState.collectAsStateWithLifecycle()
                val installedWalletInfo by viewModel.installedWalletInfo.collectAsStateWithLifecycle()
                val cluster by viewModel.cluster.collectAsStateWithLifecycle()
                val testTx by viewModel.testTx.collectAsStateWithLifecycle()
                val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
                val settingsExpandedSection by viewModel.settingsExpandedSection.collectAsStateWithLifecycle()
                val tapSettle by viewModel.tapSettleState.collectAsStateWithLifecycle()
                val lensRug by viewModel.lensRugState.collectAsStateWithLifecycle()
                val pulse by viewModel.pulseState.collectAsStateWithLifecycle()
                val account by viewModel.accountState.collectAsStateWithLifecycle()
                val showLaunchOverlay by viewModel.shouldShowLaunchOverlay.collectAsStateWithLifecycle()

                SolVeltLaunchContainer(
                    showLaunchOverlay = showLaunchOverlay,
                    startAnimation = launchAnimationStarted,
                    iconAnchor = splashIconAnchor,
                    onFallbackStart = { launchAnimationStarted = true },
                    onAnimationFinished = viewModel::markLaunchAnimationComplete,
                ) {
                    SolVeltApp(
                        wallet = wallet,
                        installedWalletInfo = installedWalletInfo,
                        cluster = cluster,
                        testTx = testTx,
                        selectedTab = selectedTab,
                        onSelectTab = viewModel::selectTab,
                        settingsExpandedSection = settingsExpandedSection,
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
                            onItemNoteChange = viewModel::updateTapSettleItemNote,
                            onClearReceiptHistory = viewModel::clearTapSettleReceipts,
                            onOpenMerchantSettings = { viewModel.openSettingsSection(SettingsSectionKeys.MERCHANT) },
                            onToggleSoundbox = viewModel::toggleTapSettleSoundbox,
                            onTestSoundbox = viewModel::testTapSettleSoundbox,
                            onSelectPosInputMode = viewModel::selectPosInputMode,
                            onIncrementCartItem = viewModel::incrementCartItem,
                            onDecrementCartItem = viewModel::decrementCartItem,
                            onClearCart = viewModel::clearCart,
                            onAddCatalogItem = viewModel::addCatalogItem,
                            onUpdateCatalogItem = viewModel::updateCatalogItem,
                            onDeleteCatalogItem = viewModel::deleteCatalogItem,
                            onResetCatalogDefaults = viewModel::resetCatalogDefaults,
                            onOpenTreasurySweep = viewModel::openTreasurySweep,
                            onDismissTreasurySweep = viewModel::dismissTreasurySweep,
                            onSelectSweepAsset = viewModel::selectSweepAsset,
                            onSelectSweepPercent = viewModel::selectSweepPercent,
                            onSweepAmountChange = viewModel::updateSweepAmountUsdc,
                            onRefreshSweepQuote = viewModel::refreshTreasurySweepQuote,
                            onExecuteMainnetSweep = { viewModel.executeMainnetTreasurySweep(this) },
                            onExecuteDevnetVaultSweep = { viewModel.executeDevnetVaultSweep(this) },
                            onSwitchToMainnet = viewModel::switchClusterToMainnetFromSweep,
                            onSwitchClusterAndLoadPendingUri = viewModel::switchClusterAndLoadPendingUri,
                            onToggleMerchantAutoWatch = viewModel::toggleMerchantAutoWatch,
                            onSelectSpendWallet = viewModel::selectSpendWallet,
                            onStartMerchantCreation = viewModel::startMerchantCreation,
                            onToggleHideBuyerBalances = viewModel::toggleTapSettleHideBuyerBalances,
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
                            onSearchQueryChange = viewModel::updateLensRugSearchQuery,
                            onClearSearch = viewModel::clearLensRugSearch,
                            onToggleWatchlist = viewModel::toggleLensRugWatchlist,
                            onClearHistory = viewModel::clearLensRugHistory,
                        ),
                        pulse = pulse,
                        pulseCallbacks = PulseCallbacks(
                            onRefresh = viewModel::refreshPulse,
                            onOpenTokenInLensRug = viewModel::openPulseTokenInLensRug,
                            onSyncWidget = viewModel::syncPulseWidget,
                            onDismissError = viewModel::dismissPulseError,
                            onToggleHideBalances = viewModel::togglePulseHideBalances,
                            onQuickChargePos = viewModel::quickChargePos,
                            onQuickScanToken = viewModel::quickScanToken,
                            onQuickSweepRwa = viewModel::quickSweepRwa,
                        ),
                        account = account,
                        accountCallbacks = AccountCallbacks(
                            onSelectAuthMode = viewModel::selectAuthMode,
                            onEmailChange = viewModel::updateAuthEmail,
                            onPasswordChange = viewModel::updateAuthPassword,
                            onConfirmPasswordChange = viewModel::updateAuthConfirmPassword,
                            onSignUpFullNameChange = viewModel::updateAuthSignUpFullName,
                            onSignInEmail = viewModel::signInWithEmail,
                            onSignUpEmail = viewModel::signUpWithEmail,
                            onSignInWallet = { viewModel.signInWithSolanaWallet(this) },
                            onLinkWallet = { viewModel.linkSolanaWallet(this) },
                            onContinueAsGuest = viewModel::continueAsGuest,
                            onOpenAuthFromSettings = viewModel::openAuthFromSettings,
                            onDismissAuthOverlay = viewModel::closeAuthOverlay,
                            onSelectOnboardingRole = viewModel::selectOnboardingRole,
                            onProceedFromRoleSelection = viewModel::proceedFromRoleSelection,
                            onGoBackOnboardingStep = viewModel::goBackOnboardingStep,
                            onRestartOnboarding = viewModel::restartOnboarding,
                            onCancelOnboardingOverride = viewModel::cancelOnboardingOverride,
                            onUserDraftChange = viewModel::updateUserDraft,
                            onSaveUserOnboarding = viewModel::saveUserOnboarding,
                            onMerchantDraftChange = viewModel::updateMerchantDraft,
                            onPickLogoUri = viewModel::pickMerchantLogoUri,
                            onRemoveLogo = viewModel::removeMerchantLogo,
                            onUseConnectedWallet = viewModel::useConnectedWalletForMerchant,
                            onSaveMerchantOnboarding = viewModel::saveMerchantOnboarding,
                            onSkipMerchantOnboarding = viewModel::skipMerchantOnboarding,
                            onSaveUserProfile = viewModel::saveUserProfileFromSettings,
                            onSaveMerchantProfile = viewModel::saveMerchantProfileFromSettings,
                            onChangePassword = viewModel::changePassword,
                            onRefreshProfile = viewModel::refreshAccountProfile,
                            onSignOut = viewModel::signOutAccount,
                            onClearMessages = viewModel::clearAccountMessages,
                            onStartMerchantCreation = viewModel::startMerchantCreation,
                            onAddManualWallet = viewModel::addManualWallet,
                            onConnectAndAddWallet = { targetCluster, label ->
                                viewModel.connectAndAddWallet(this, targetCluster, label)
                            },
                            onSelectSpendWallet = viewModel::selectSpendWallet,
                            onRemoveSavedWallet = viewModel::removeSavedWallet,
                            onUpdatePreferences = viewModel::updateAccountPreferences,
                            onLoadActiveSessions = viewModel::loadActiveSessions,
                            onRevokeOtherSessions = viewModel::revokeOtherSessions,
                            onTestSoundbox = viewModel::testTapSettleSoundbox,
                            onConsumeExpandedSection = viewModel::consumeSettingsExpandedSection,
                        ),
                        onSelectCluster = viewModel::selectCluster,
                        onConnect = { viewModel.connect(this) },
                        onDisconnect = viewModel::disconnect,
                        onDismissError = viewModel::dismissWalletError,
                        onTestSignAndBroadcast = { viewModel.testDevnetSignAndBroadcast(this) },
                    )
                }
                SolVeltWalletDialogs(
                    state = viewModel.dialogs,
                    onRetryConnect = { viewModel.connect(this) },
                    onSwitchToMainnetAndRetry = { viewModel.switchClusterToMainnetAndConnect(this) },
                )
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
