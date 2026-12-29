package com.solvelt.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.SolVeltApiClient
import com.solvelt.app.core.solana.SolanaRpc
import com.solvelt.app.core.solana.TransferTx
import com.solvelt.app.core.wallet.SolVeltWalletManager
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.AccountController
import com.solvelt.app.feature.account.AccountPreferences
import com.solvelt.app.feature.account.AccountRole
import com.solvelt.app.feature.account.AccountUiState
import com.solvelt.app.feature.account.AuthEntryMode
import com.solvelt.app.feature.account.MerchantDraft
import com.solvelt.app.feature.account.MerchantTier
import com.solvelt.app.feature.account.UserDraft
import com.solvelt.app.feature.lensrug.LensRugController
import com.solvelt.app.feature.lensrug.LensRugHistoryItem
import com.solvelt.app.feature.lensrug.LensRugUiState
import com.solvelt.app.feature.pulse.PulseController
import com.solvelt.app.feature.pulse.PulseFormatter
import com.solvelt.app.feature.pulse.PulseUiState
import com.solvelt.app.feature.tapsettle.MerchantTargetMode
import com.solvelt.app.feature.tapsettle.TapSettleController
import com.solvelt.app.feature.tapsettle.TapSettleMode
import com.solvelt.app.feature.tapsettle.TapSettleUiState
import com.solvelt.app.feature.tapsettle.nfc.NdefInvoiceStore
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** State of the temporary "Test Devnet Sign & Broadcast" flow. */
sealed interface TestTxState {
    data object Idle : TestTxState
    data class Working(val step: String) : TestTxState
    data class Success(val signature: String, val explorerUrl: String) : TestTxState
    data class Failure(val message: String) : TestTxState
}

enum class SolVeltTab(val title: String) {
    TapSettle("TapSettle"),
    LensRug("LensRug"),
    Pulse("Pulse"),
    Settings("Settings"),
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val wallet = SolVeltWalletManager(application, viewModelScope)
    private val api = SolVeltApiClient()
    private val account = AccountController(
        wallet = wallet,
        api = api,
        scope = viewModelScope,
        appContext = application.applicationContext,
    )
    private val tapSettle = TapSettleController(
        wallet = wallet,
        api = api,
        scope = viewModelScope,
        nfcAvailable = NdefInvoiceStore.isNfcHardwareAvailable(application),
        appContext = application.applicationContext,
        accountState = account.state,
    )
    private val lensRug = LensRugController(
        wallet = wallet,
        api = api,
        scope = viewModelScope,
        appContext = application.applicationContext,
    )
    private val pulse = PulseController(
        appContext = application.applicationContext,
        wallet = wallet,
        api = api,
        scope = viewModelScope,
    )

    val dialogs = wallet.dialogs
    val walletState: StateFlow<WalletUiState> = wallet.state
    val installedWalletInfo = wallet.installedWalletInfo
    val cluster: StateFlow<ClusterConfig> = wallet.cluster
    val accountState: StateFlow<AccountUiState> = account.state
    val tapSettleState: StateFlow<TapSettleUiState> = tapSettle.state
    val lensRugState: StateFlow<LensRugUiState> = lensRug.state
    val pulseState: StateFlow<PulseUiState> = pulse.state

    private val _selectedTab = MutableStateFlow(SolVeltTab.TapSettle)
    val selectedTab: StateFlow<SolVeltTab> = _selectedTab.asStateFlow()

    private val _settingsExpandedSection = MutableStateFlow<String?>(null)
    val settingsExpandedSection: StateFlow<String?> = _settingsExpandedSection.asStateFlow()

    private val _testTx = MutableStateFlow<TestTxState>(TestTxState.Idle)
    val testTx: StateFlow<TestTxState> = _testTx.asStateFlow()

    private val _shouldShowLaunchOverlay = MutableStateFlow(true)
    val shouldShowLaunchOverlay: StateFlow<Boolean> = _shouldShowLaunchOverlay.asStateFlow()

    init {
        // Reload TapSettle buyer tokens whenever the active spend wallet changes (including same-cluster switches).
        wallet.state
            .map { state -> (state as? WalletUiState.Connected)?.pubkey }
            .distinctUntilChanged()
            .drop(1)
            .onEach { pubkey ->
                if (pubkey != null) {
                    tapSettle.loadBuyerLiquidTokens(cluster.value, pubkey)
                }
            }
            .launchIn(viewModelScope)
    }

    override fun onCleared() {
        tapSettle.shutdown()
        api.close()
        super.onCleared()
    }

    fun markLaunchAnimationComplete() {
        _shouldShowLaunchOverlay.value = false
    }

    fun selectTab(tab: SolVeltTab) {
        _selectedTab.value = tab
    }

    fun openSettingsSection(sectionKey: String) {
        _settingsExpandedSection.value = sectionKey
        _selectedTab.value = SolVeltTab.Settings
    }

    fun consumeSettingsExpandedSection() {
        _settingsExpandedSection.value = null
    }

    fun connect(host: ComponentActivity) {
        host.lifecycleScope.launch { wallet.connect(host) }
    }

    fun switchClusterToMainnetAndConnect(host: ComponentActivity) {
        _testTx.value = TestTxState.Idle
        host.lifecycleScope.launch {
            wallet.switchClusterAndConnect(host, ClusterConfig.MAINNET)
        }
    }

    fun disconnect() {
        viewModelScope.launch { wallet.disconnect() }
        _testTx.value = TestTxState.Idle
    }

    fun selectCluster(target: ClusterConfig) {
        viewModelScope.launch { wallet.selectCluster(target) }
        _testTx.value = TestTxState.Idle
    }

    fun dismissWalletError() = wallet.clearError()

    // Auth, Onboarding & Settings
    fun selectAuthMode(mode: AuthEntryMode) = account.selectAuthMode(mode)
    fun updateAuthEmail(value: String) = account.updateEmailInput(value)
    fun updateAuthPassword(value: String) = account.updatePasswordInput(value)
    fun updateAuthConfirmPassword(value: String) = account.updateConfirmPasswordInput(value)
    fun updateAuthSignUpFullName(value: String) = account.updateSignUpFullNameInput(value)
    fun signInWithEmail() = account.signInWithEmail()
    fun signUpWithEmail() = account.signUpWithEmail()
    fun signInWithSolanaWallet(host: ComponentActivity) = account.signInWithSolanaWallet(host)
    fun linkSolanaWallet(host: ComponentActivity) = account.linkSolanaWallet(host)
    fun continueAsGuest() = account.continueAsGuest()
    fun openAuthFromSettings(mode: AuthEntryMode) = account.openAuthFromSettings(mode)
    fun closeAuthOverlay() = account.closeAuthOverlay()
    fun selectOnboardingRole(role: AccountRole) = account.selectOnboardingRole(role)
    fun proceedFromRoleSelection() = account.proceedFromRoleSelection()
    fun goBackOnboardingStep() = account.goBackOnboardingStep()
    fun restartOnboarding() = account.restartOnboarding()
    fun cancelOnboardingOverride() = account.cancelOnboardingOverride()
    fun updateUserDraft(transform: (UserDraft) -> UserDraft) = account.updateUserDraft(transform)
    fun saveUserOnboarding() = account.saveUserOnboarding()
    fun updateMerchantDraft(transform: (MerchantDraft) -> MerchantDraft) = account.updateMerchantDraft(transform)
    fun pickMerchantLogoUri(uri: Uri) = account.pickMerchantLogoFromUri(uri)
    fun removeMerchantLogo() = account.removeMerchantLogo()
    fun useConnectedWalletForMerchant() = account.useConnectedWalletForMerchant()
    fun saveMerchantOnboarding() = account.saveMerchantOnboarding()
    fun skipMerchantOnboarding() = account.skipMerchantOnboarding()
    fun saveUserProfileFromSettings() = account.saveUserProfileFromSettings()
    fun saveMerchantProfileFromSettings() = account.saveMerchantProfileFromSettings()
    fun changePassword(
        currentPassword: String?,
        newPassword: String,
        emailForWalletUser: String?,
        onDone: () -> Unit,
    ) = account.changePassword(currentPassword, newPassword, emailForWalletUser, onDone)
    fun refreshAccountProfile() = account.refreshProfile()
    fun signOutAccount() {
        account.signOut()
        _selectedTab.value = SolVeltTab.TapSettle
    }
    fun clearAccountMessages() = account.clearMessages()
    fun startMerchantCreation(tier: MerchantTier) = account.startMerchantCreation(tier)
    fun addManualWallet(
        cluster: ClusterConfig,
        address: String,
        label: String,
        setActive: Boolean = true,
    ) = account.addManualWallet(cluster, address, label, setActive)
    fun connectAndAddWallet(
        host: ComponentActivity,
        cluster: ClusterConfig,
        label: String = "",
    ) = account.connectAndAddWallet(host, cluster, label)
    fun selectSpendWallet(walletId: String) = account.selectSpendWallet(walletId)
    fun removeSavedWallet(walletId: String) = account.removeSavedWallet(walletId)
    fun loadActiveSessions() = account.loadActiveSessions()
    fun revokeOtherSessions() = account.revokeOtherSessions()
    fun updateAccountPreferences(transform: (AccountPreferences) -> AccountPreferences) {
        val prev = account.state.value.preferences
        val next = transform(prev)
        account.updatePreferences(transform)

        if (prev.defaultCurrency != next.defaultCurrency && tapSettle.state.value.invoice == null) {
            tapSettle.selectCurrency(next.defaultCurrency)
        }
        if (prev.soundboxEnabled != next.soundboxEnabled &&
            tapSettle.state.value.soundboxEnabled != next.soundboxEnabled
        ) {
            tapSettle.toggleSoundbox()
        }
        if (prev.hideBalancesByDefault != next.hideBalancesByDefault &&
            pulse.state.value.hideBalances != next.hideBalancesByDefault
        ) {
            pulse.toggleHideBalances()
        }
        if (prev.autoWatchPayments != next.autoWatchPayments &&
            !next.autoWatchPayments &&
            tapSettle.state.value.merchantAutoWatchActive
        ) {
            tapSettle.toggleMerchantAutoWatch()
        }
    }

    // TapSettle
    fun selectTapSettleMode(mode: TapSettleMode) =
        tapSettle.selectMode(mode, cluster.value, connectedPubkey())
    fun refreshFiatRates() = tapSettle.refreshRates()
    fun selectTapSettleCurrency(currency: FiatCurrency) = tapSettle.selectCurrency(currency)
    fun onTapSettleKeypadPress(key: String) = tapSettle.onKeypadPress(key)
    fun selectTapSettlePreset(amount: Long) = tapSettle.selectPresetAmount(amount)
    fun selectTapSettleTipPercent(tipPercent: Int) = tapSettle.selectTipPercent(tipPercent)
    fun selectTapSettleSplitCount(splitCount: Int) = tapSettle.selectSplitCount(splitCount)
    fun updateTapSettleItemNote(note: String) = tapSettle.updateItemNote(note)
    fun clearTapSettleReceipts() = tapSettle.clearReceiptHistory()
    fun selectTapSettleMerchantMode(mode: MerchantTargetMode) = tapSettle.selectMerchantMode(mode)
    fun updateTapSettleCustomMerchant(addr: String) = tapSettle.updateCustomMerchantInput(addr)
    fun createTapSettleInvoice() = tapSettle.createInvoice(cluster.value, connectedPubkey())
    fun simulateTapCheckout() = tapSettle.simulateTapCheckout(cluster.value, connectedPubkey())
    fun openQrScanner() = tapSettle.setQrScannerVisible(true)
    fun dismissQrScanner() = tapSettle.setQrScannerVisible(false)
    fun updateManualUriInput(raw: String) = tapSettle.updateManualUriInput(raw)

    fun handleIncomingSolanaPayUri(rawUri: String) {
        account.bypassAuthGateForDeepLink()
        _selectedTab.value = SolVeltTab.TapSettle
        tapSettle.ingestSolanaPayUri(rawUri, cluster.value, connectedPubkey())
    }

    fun refreshBuyerTokens() = tapSettle.loadBuyerLiquidTokens(cluster.value, connectedPubkey())
    fun selectBuyerToken(token: LiquidTokenDto) =
        tapSettle.selectBuyerToken(token, cluster.value, connectedPubkey())

    fun openTokenInLensRug(mint: String, symbol: String) {
        _selectedTab.value = SolVeltTab.LensRug
        lensRug.inspectMint(mint, sourceLabel = "TapSettle · $symbol")
    }

    fun switchTapSettleToDemoMerchant() =
        tapSettle.switchInvoiceToDemoMerchant(cluster.value, connectedPubkey())
    fun requestTapSettleQuote() = tapSettle.requestQuote(cluster.value, connectedPubkey())
    fun payTapSettleInvoice(host: ComponentActivity) =
        tapSettle.payQuotedInvoice(host, cluster.value, connectedPubkey())
    fun updateExternalSig(sig: String) = tapSettle.updateExternalSignatureInput(sig)
    fun verifyExternalSig(sig: String) = tapSettle.verifyExternalSignature(sig, cluster.value)
    fun retryTapSettleVerify() = tapSettle.retryVerify(cluster.value)
    fun resetTapSettleInvoice() = tapSettle.resetInvoice()
    fun dismissTapSettleError() = tapSettle.dismissError()
    fun toggleTapSettleSoundbox() {
        tapSettle.toggleSoundbox()
        val enabled = tapSettle.state.value.soundboxEnabled
        if (account.state.value.preferences.soundboxEnabled != enabled) {
            account.updatePreferences { it.copy(soundboxEnabled = enabled) }
        }
    }
    fun toggleTapSettleHideBuyerBalances() {
        tapSettle.toggleHideBuyerBalances()
        val hidden = tapSettle.state.value.hideBuyerBalances
        if (pulse.state.value.hideBalances != hidden) {
            pulse.toggleHideBalances()
        }
        if (account.state.value.preferences.hideBalancesByDefault != hidden) {
            account.updatePreferences { it.copy(hideBalancesByDefault = hidden) }
        }
    }
    fun testTapSettleSoundbox() = tapSettle.testSoundbox()
    fun selectPosInputMode(mode: com.solvelt.app.feature.tapsettle.PosInputMode) =
        tapSettle.selectPosInputMode(mode)
    fun incrementCartItem(itemId: String) = tapSettle.incrementCartItem(itemId)
    fun decrementCartItem(itemId: String) = tapSettle.decrementCartItem(itemId)
    fun clearCart() = tapSettle.clearCart()
    fun addCatalogItem(name: String, priceFiat: Double) = tapSettle.addCatalogItem(name, priceFiat)
    fun updateCatalogItem(id: String, name: String, priceFiat: Double) =
        tapSettle.updateCatalogItem(id, name, priceFiat)
    fun deleteCatalogItem(id: String) = tapSettle.deleteCatalogItem(id)
    fun resetCatalogDefaults() = tapSettle.resetCatalogDefaults()
    fun openTreasurySweep() = tapSettle.openTreasurySweep(cluster.value, connectedPubkey())
    fun dismissTreasurySweep() = tapSettle.dismissTreasurySweep()
    fun selectSweepAsset(mint: String) = tapSettle.selectSweepAsset(mint, cluster.value, connectedPubkey())
    fun selectSweepPercent(percent: Int) = tapSettle.selectSweepPercent(percent, cluster.value, connectedPubkey())
    fun updateSweepAmountUsdc(raw: String) = tapSettle.updateSweepAmountUsdc(raw)
    fun refreshTreasurySweepQuote() = tapSettle.requestTreasurySweepQuote(cluster.value, connectedPubkey())
    fun executeMainnetTreasurySweep(host: ComponentActivity) =
        tapSettle.executeMainnetTreasurySweep(host, cluster.value, connectedPubkey())
    fun executeDevnetVaultSweep(host: ComponentActivity) =
        tapSettle.executeDevnetVaultSweep(host, cluster.value, connectedPubkey())
    fun switchClusterToMainnetFromSweep() {
        selectCluster(ClusterConfig.MAINNET)
        tapSettle.requestTreasurySweepQuote(ClusterConfig.MAINNET, connectedPubkey())
    }
    fun toggleMerchantAutoWatch() = tapSettle.toggleMerchantAutoWatch()
    fun switchClusterAndLoadPendingUri() {
        val target = tapSettle.state.value.pendingClusterTarget ?: return
        _testTx.value = TestTxState.Idle
        viewModelScope.launch {
            wallet.selectCluster(target)
            yield()
            tapSettle.consumePendingClusterUri(target, connectedPubkey())
        }
    }

    // LensRug & Android Share Sheet
    fun toggleLensRugScanner(expanded: Boolean) = lensRug.setScannerExpanded(expanded)
    fun inspectLensRugMint(mint: String, sourceLabel: String) = lensRug.inspectMint(mint, sourceLabel)
    fun openLensRugPasteDialog() = lensRug.setPasteDialogVisible(true)
    fun dismissLensRugPasteDialog() = lensRug.setPasteDialogVisible(false)
    fun updateLensRugPasteInput(raw: String) = lensRug.updatePasteInput(raw)
    fun submitLensRugPaste(raw: String) = lensRug.ingestRawInput(raw, sourceLabel = "Pasted Mint / URL")
    fun selectLensRugQuickBuyAmount(amount: Long) = lensRug.selectQuickBuyAmount(amount)
    fun triggerLensRugQuickBuy(host: ComponentActivity) =
        lensRug.quickBuyViaJupiterV2(host, cluster.value, connectedPubkey())
    fun dismissLensRugError() = lensRug.dismissError()
    fun updateLensRugSearchQuery(query: String) = lensRug.updateSearchQuery(query)
    fun clearLensRugSearch() = lensRug.clearSearch()
    fun toggleLensRugWatchlist(item: LensRugHistoryItem) = lensRug.toggleWatchlist(item)
    fun clearLensRugHistory() = lensRug.clearHistory()

    fun handleSharedText(rawText: String) {
        account.bypassAuthGateForDeepLink()
        _selectedTab.value = SolVeltTab.LensRug
        lensRug.ingestRawInput(rawText, sourceLabel = "Shared Link / Text")
    }

    fun handleSharedImageUri(context: Context, uri: Uri) {
        account.bypassAuthGateForDeepLink()
        _selectedTab.value = SolVeltTab.LensRug
        lensRug.ingestSharedImage(context.applicationContext, uri)
    }

    // Pulse & Home Widget Deep Links
    fun refreshPulse() = pulse.refresh()
    fun syncPulseWidget() = pulse.syncWidgetNow()
    fun dismissPulseError() = pulse.dismissError()
    fun togglePulseHideBalances() {
        pulse.toggleHideBalances()
        val hidden = pulse.state.value.hideBalances
        if (account.state.value.preferences.hideBalancesByDefault != hidden) {
            account.updatePreferences { it.copy(hideBalancesByDefault = hidden) }
        }
    }
    fun quickChargePos() {
        _selectedTab.value = SolVeltTab.TapSettle
        tapSettle.selectMode(TapSettleMode.MERCHANT, cluster.value, connectedPubkey())
        tapSettle.setQrScannerVisible(false)
    }
    fun quickScanToken() {
        _selectedTab.value = SolVeltTab.LensRug
        lensRug.setScannerExpanded(true)
    }
    fun quickSweepRwa() {
        _selectedTab.value = SolVeltTab.TapSettle
        tapSettle.selectMode(TapSettleMode.MERCHANT, cluster.value, connectedPubkey())
        tapSettle.setQrScannerVisible(false)
        tapSettle.openTreasurySweep(cluster.value, connectedPubkey())
    }

    fun openPulseTokenInLensRug(mint: String, sourceLabel: String) {
        _selectedTab.value = SolVeltTab.LensRug
        lensRug.inspectMint(mint, sourceLabel = sourceLabel)
    }

    fun handleSolVeltDeepLink(uri: Uri) {
        account.bypassAuthGateForDeepLink()
        val raw = uri.toString()
        when (val target = com.solvelt.app.core.system.SolVeltDeepLinkRouter.parse(raw)) {
            com.solvelt.app.core.system.SolVeltDeepLinkTarget.PosTerminal -> {
                _selectedTab.value = SolVeltTab.TapSettle
                tapSettle.selectMode(
                    com.solvelt.app.feature.tapsettle.TapSettleMode.MERCHANT,
                    cluster.value,
                    connectedPubkey(),
                )
                tapSettle.setQrScannerVisible(false)
            }
            com.solvelt.app.core.system.SolVeltDeepLinkTarget.ScanToPay -> {
                _selectedTab.value = SolVeltTab.TapSettle
                tapSettle.selectMode(
                    com.solvelt.app.feature.tapsettle.TapSettleMode.BUYER,
                    cluster.value,
                    connectedPubkey(),
                )
                tapSettle.setQrScannerVisible(true)
            }
            com.solvelt.app.core.system.SolVeltDeepLinkTarget.LensRugScanner -> {
                _selectedTab.value = SolVeltTab.LensRug
                lensRug.setScannerExpanded(true)
            }
            com.solvelt.app.core.system.SolVeltDeepLinkTarget.PulseHub -> {
                _selectedTab.value = SolVeltTab.Pulse
                pulse.refresh()
            }
            is com.solvelt.app.core.system.SolVeltDeepLinkTarget.RebalanceMint -> {
                _selectedTab.value = SolVeltTab.LensRug
                lensRug.inspectMint(target.mint, sourceLabel = "Pulse Widget · Rebalance")
            }
            null -> {
                val rebalanceMint = PulseFormatter.parseRebalanceMint(raw)
                if (rebalanceMint != null) {
                    _selectedTab.value = SolVeltTab.LensRug
                    lensRug.inspectMint(rebalanceMint, sourceLabel = "Pulse Widget · Rebalance")
                } else if (PulseFormatter.isPulseHomeUri(raw)) {
                    _selectedTab.value = SolVeltTab.Pulse
                    pulse.refresh()
                }
            }
        }
    }

    private fun connectedPubkey(): String? =
        (walletState.value as? WalletUiState.Connected)?.pubkey

    /** Builds a 0.0001 SOL self-transfer, signs it with `signTransactions`, then broadcasts it ourselves. */
    fun testDevnetSignAndBroadcast(host: ComponentActivity) {
        host.lifecycleScope.launch {
            val current = cluster.value
            val pubkey = (walletState.value as? WalletUiState.Connected)?.pubkey
            if (current != ClusterConfig.DEVNET) {
                _testTx.value = TestTxState.Failure("Test transfers only run on Devnet.")
                return@launch
            }
            if (pubkey == null) {
                _testTx.value = TestTxState.Failure("Connect a wallet first.")
                return@launch
            }
            try {
                val rpc = SolanaRpc(current.rpcUrl)

                _testTx.value = TestTxState.Working("Fetching blockhash…")
                val blockhash = rpc.getLatestBlockhash()
                val unsigned = TransferTx.buildSelfTransfer(pubkey, TEST_LAMPORTS, blockhash)

                _testTx.value = TestTxState.Working("Waiting for wallet signature…")
                val signed = wallet.signTransaction(host, unsigned).getOrElse { err ->
                    val code = (err as? SeekerConnectException)?.code?.name
                    if (walletState.value !is WalletUiState.Error && code != "CANCELLED") {
                        _testTx.value = TestTxState.Failure(err.message ?: "Signing failed")
                    } else {
                        _testTx.value = TestTxState.Idle
                    }
                    return@launch
                }

                _testTx.value = TestTxState.Working("Broadcasting to Devnet…")
                val signature = rpc.sendTransaction(signed)
                _testTx.value = TestTxState.Success(signature, current.explorerTxUrl(signature))
            } catch (e: CancellationException) {
                _testTx.value = TestTxState.Idle
                throw e
            } catch (e: Exception) {
                _testTx.value = TestTxState.Failure(e.message ?: "Test transfer failed")
            }
        }
    }

    private companion object {
        /** 0.0001 SOL */
        const val TEST_LAMPORTS = 100_000L
    }
}
