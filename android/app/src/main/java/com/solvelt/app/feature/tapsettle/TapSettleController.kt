package com.solvelt.app.feature.tapsettle

import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.CloudReceiptDto
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.FindPaymentRequestDto
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PosExecuteRequestDto
import com.solvelt.app.core.network.PosExecuteResponseDto
import com.solvelt.app.core.network.PosQuoteRequestDto
import com.solvelt.app.core.network.PosQuoteResponseDto
import com.solvelt.app.core.network.QuickBuyQuoteRequestDto
import com.solvelt.app.core.network.RouteMode
import com.solvelt.app.core.network.SolVeltApiClient
import com.solvelt.app.core.network.SolVeltApiException
import com.solvelt.app.core.network.VerifyReceiptRequestDto
import com.solvelt.app.core.network.VerifyReceiptResponseDto
import com.solvelt.app.core.network.VerifyReceiptStatus
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.solana.SolanaRpc
import com.solvelt.app.core.solana.SplTokenTransferTx
import com.solvelt.app.core.solana.TransferTx
import com.solvelt.app.core.wallet.SolVeltWalletManager
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.AccountUiState
import com.solvelt.app.feature.tapsettle.nfc.NdefInvoiceStore
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates the full TapSettle Merchant & Buyer settlement lifecycle:
 * `CREATED -> QUOTED -> SIGNED -> SUBMITTED -> CONFIRMED -> PAID` (or `UNDERPAID` / `FAILED`),
 * offline Counter Soundbox alerts, Quick-Tap POS Catalog, and Shift-Close Treasury Auto-Sweep.
 */
class TapSettleController(
    private val wallet: SolVeltWalletManager,
    private val api: SolVeltApiClient,
    private val scope: CoroutineScope,
    nfcAvailable: Boolean = false,
    appContext: android.content.Context? = null,
    private val receiptStore: TapSettleReceiptStore? = appContext?.let(::TapSettleReceiptStore),
    private val accountState: StateFlow<AccountUiState>? = null,
    private val soundbox: TapSettleSoundbox? = appContext?.let(::TapSettleSoundbox),
    private val catalogStore: TapSettleCatalogStore? = appContext?.let(::TapSettleCatalogStore),
) {
    private val prefs: SharedPreferences? = appContext?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        android.content.Context.MODE_PRIVATE,
    )
    private val initialAccount = accountState?.value
    private val initialMerchant = initialAccount?.activeMerchant
        ?: com.solvelt.app.feature.account.MerchantProfile()
    private val initialIsMerchant = initialAccount?.isMerchantAccount ?: false
    private val initialHideBalances = if (prefs?.contains(KEY_HIDE_BUYER_BALANCES) == true) {
        prefs.getBoolean(KEY_HIDE_BUYER_BALANCES, false)
    } else {
        initialAccount?.preferences?.hideBalancesByDefault ?: false
    }
    private val initialReceiptSummary = receiptStore?.todayVerifiedSummary()
    private val _state = MutableStateFlow(
        TapSettleUiState(
            activeMode = defaultTapSettleMode(initialIsMerchant),
            nfcAvailable = nfcAvailable,
            merchantProfile = initialMerchant,
            soundboxEnabled = prefs?.getBoolean(KEY_SOUNDBOX_ENABLED, true) ?: true,
            hideBuyerBalances = initialHideBalances,
            isMerchantAccount = initialIsMerchant,
            savedWalletsForCluster = initialAccount?.walletsForCluster(wallet.cluster.value).orEmpty(),
            catalogItems = catalogStore?.items(FiatCurrency.NGN, initialMerchant.businessCategory).orEmpty(),
            receiptHistory = receiptStore?.records?.value.orEmpty(),
            sweepHistory = receiptStore?.sweeps?.value.orEmpty(),
            todayVerifiedCount = initialReceiptSummary?.count ?: 0,
            todayVerifiedUsdcTotal = initialReceiptSummary?.totalUsdcEquivalent ?: 0.0,
        ),
    )
    val state: StateFlow<TapSettleUiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var merchantWatchJob: Job? = null
    private var cloudSyncJob: Job? = null
    private var tokensJob: Job? = null
    private var sweepJob: Job? = null
    private var lastSyncedAuthToken: String? = null
    private var userManuallySelectedMode: Boolean = false
    private var lastAccountUserId: String? = initialAccount?.activeUser?.id
    private var lastAccountRole: com.solvelt.app.feature.account.AccountRole? = initialAccount?.activeUser?.accountRole
    private var lastIsMerchantAccount: Boolean? = initialAccount?.isMerchantAccount
    private var lastSyncedHidePref: Boolean? = initialAccount?.preferences?.hideBalancesByDefault
    private var ignoredAlertSignaturesByInvoice: Map<String, Set<String>> = emptyMap()

    init {
        scope.launch { refreshRatesInternal() }

        // Keep registered merchant profile, default currency, role-based default view,
        // saved wallets, balance privacy preference, receiving wallet, and catalog synced.
        accountState?.onEach { acct ->
            val merchant = acct.activeMerchant
            val prevMerchant = _state.value.merchantProfile
            val curUserId = acct.activeUser.id
            val curRole = acct.activeUser.accountRole
            val curIsMerchant = acct.isMerchantAccount
            val userChanged = lastAccountUserId != null && lastAccountUserId != curUserId
            val roleOrMerchantChanged = lastIsMerchantAccount != curIsMerchant || lastAccountRole != curRole
            val hidePrefChanged = lastSyncedHidePref != null && lastSyncedHidePref != acct.preferences.hideBalancesByDefault

            if (userChanged) {
                userManuallySelectedMode = false
            }

            val prevHidePref = lastSyncedHidePref
            lastAccountUserId = curUserId
            lastAccountRole = curRole
            lastIsMerchantAccount = curIsMerchant
            lastSyncedHidePref = acct.preferences.hideBalancesByDefault

            val shouldSwitchModeOnAccountChange = (userChanged || roleOrMerchantChanged) &&
                (!userManuallySelectedMode || userChanged)

            var switchedToBuyer = false
            _state.update { cur ->
                val shouldSyncCurrency = cur.invoice == null &&
                    merchant.hasBusinessDetails &&
                    (!prevMerchant.hasBusinessDetails || merchant.defaultCurrency != prevMerchant.defaultCurrency)
                val nextCurrency = if (shouldSyncCurrency) merchant.defaultCurrency else cur.currency
                val nextAmount = if (shouldSyncCurrency) {
                    val currentVal = cur.amountInput.toDoubleOrNull()
                    val isAnyPreset = currentVal != null &&
                        FiatCurrency.entries.any { c -> c.presets.any { it.toDouble() == currentVal } }
                    if (isAnyPreset || cur.amountInput.isBlank()) nextCurrency.presets[2].toString() else cur.amountInput
                } else {
                    cur.amountInput
                }

                val nextMode = if (cur.invoice == null && shouldSwitchModeOnAccountChange) {
                    defaultTapSettleMode(curIsMerchant)
                } else {
                    cur.activeMode
                }
                if (nextMode == TapSettleMode.BUYER && cur.activeMode != TapSettleMode.BUYER) {
                    switchedToBuyer = true
                }

                val nextHideBalances = when {
                    hidePrefChanged -> acct.preferences.hideBalancesByDefault
                    userChanged -> acct.preferences.hideBalancesByDefault
                    prevHidePref == null && prefs?.contains(KEY_HIDE_BUYER_BALANCES) != true ->
                        acct.preferences.hideBalancesByDefault
                    else -> cur.hideBuyerBalances
                }
                if (nextHideBalances != cur.hideBuyerBalances) {
                    prefs?.edit()?.putBoolean(KEY_HIDE_BUYER_BALANCES, nextHideBalances)?.apply()
                }

                val validBusinessWallet = merchant.receivingWallet.isNotBlank() &&
                    TapSettleUri.isValidMerchantInput(merchant.receivingWallet)
                val nextMerchantMode = when {
                    cur.merchantModeUserSelected -> cur.merchantMode
                    validBusinessWallet && merchant.hasBusinessDetails -> MerchantTargetMode.BUSINESS_WALLET
                    cur.merchantMode == MerchantTargetMode.BUSINESS_WALLET && !validBusinessWallet ->
                        if (connectedPubkeyFromWallet() != null) MerchantTargetMode.CONNECTED_WALLET else MerchantTargetMode.DEMO_MERCHANT
                    else -> cur.merchantMode
                }
                val refreshedCatalog = catalogStore?.items(nextCurrency, merchant.businessCategory) ?: cur.catalogItems
                cur.copy(
                    activeMode = nextMode,
                    isMerchantAccount = curIsMerchant,
                    hideBuyerBalances = nextHideBalances,
                    savedWalletsForCluster = acct.walletsForCluster(wallet.cluster.value),
                    merchantProfile = merchant,
                    currency = nextCurrency,
                    amountInput = nextAmount,
                    merchantMode = nextMerchantMode,
                    merchantAutoWatchActive = if (switchedToBuyer) false else cur.merchantAutoWatchActive,
                    merchantAutoWatchStatus = if (switchedToBuyer) null else cur.merchantAutoWatchStatus,
                    catalogItems = refreshedCatalog,
                )
            }
            if (switchedToBuyer) {
                merchantWatchJob?.cancel()
            }

            val token = acct.authToken?.takeIf { it.isNotBlank() }
            if (token != lastSyncedAuthToken) {
                lastSyncedAuthToken = token
                if (token != null) {
                    syncCloudReceipts(token)
                } else {
                    cloudSyncJob?.cancel()
                    _state.update { it.copy(cloudReceiptsSyncing = false) }
                }
            }
        }?.launchIn(scope)

        // Switching clusters invalidates any open invoice and reloads liquid tokens on the new cluster.
        wallet.cluster
            .drop(1)
            .onEach { newCluster ->
                activeJob?.cancel()
                merchantWatchJob?.cancel()
                NdefInvoiceStore.clear()
                val updatedWallets = accountState?.value?.walletsForCluster(newCluster).orEmpty()
                _state.update {
                    val preservePending = it.pendingClusterTarget == newCluster &&
                        !it.pendingClusterSwitchUri.isNullOrBlank()
                    it.copy(
                        invoice = null,
                        buyerTokens = emptyList(),
                        buyerTokensError = null,
                        savedWalletsForCluster = updatedWallets,
                        nfcBroadcastActive = false,
                        merchantAutoWatchActive = false,
                        merchantAutoWatchStatus = null,
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = if (preservePending) it.errorMessage else null,
                        pendingClusterSwitchUri = if (preservePending) it.pendingClusterSwitchUri else null,
                        pendingClusterTarget = if (preservePending) it.pendingClusterTarget else null,
                    )
                }
                val pubkey = connectedPubkeyFromWallet()
                if (pubkey != null) {
                    loadBuyerLiquidTokens(newCluster, pubkey)
                }
            }
            .launchIn(scope)

        // Auto-fill Merchant receiving address when wallet connects (unless user explicitly chose another mode
        // or already has a registered business wallet) and prefetch buyer liquid tokens.
        wallet.state
            .onEach { walletState ->
                when (walletState) {
                    is WalletUiState.Connected -> {
                        if (!_state.value.merchantModeUserSelected) {
                            val hasBizWallet = _state.value.merchantProfile.let {
                                it.hasBusinessDetails &&
                                    it.receivingWallet.isNotBlank() &&
                                    TapSettleUri.isValidMerchantInput(it.receivingWallet)
                            }
                            if (!hasBizWallet) {
                                _state.update { it.copy(merchantMode = MerchantTargetMode.CONNECTED_WALLET) }
                            }
                        }
                        if (_state.value.buyerTokens.isEmpty() && !_state.value.buyerTokensLoading) {
                            loadBuyerLiquidTokens(wallet.cluster.value, walletState.pubkey)
                        }
                    }
                    WalletUiState.Disconnected -> {
                        if (!_state.value.merchantModeUserSelected &&
                            _state.value.merchantMode == MerchantTargetMode.CONNECTED_WALLET
                        ) {
                            _state.update { it.copy(merchantMode = MerchantTargetMode.DEMO_MERCHANT) }
                        }
                        _state.update { it.copy(buyerTokens = emptyList(), buyerTokensError = null) }
                    }
                    else -> Unit
                }
            }
            .launchIn(scope)
    }

    fun selectMode(mode: TapSettleMode, cluster: ClusterConfig, connectedPubkey: String?) {
        userManuallySelectedMode = true
        if (mode == TapSettleMode.BUYER) {
            merchantWatchJob?.cancel()
        }
        _state.update {
            it.copy(
                activeMode = mode,
                merchantAutoWatchActive = if (mode == TapSettleMode.BUYER) false else it.merchantAutoWatchActive,
                merchantAutoWatchStatus = if (mode == TapSettleMode.BUYER) null else it.merchantAutoWatchStatus,
                errorMessage = null,
            )
        }
        if (mode == TapSettleMode.BUYER && connectedPubkey != null) {
            loadBuyerLiquidTokens(cluster, connectedPubkey)
        }
    }

    fun toggleHideBuyerBalances() {
        val next = !_state.value.hideBuyerBalances
        prefs?.edit()?.putBoolean(KEY_HIDE_BUYER_BALANCES, next)?.apply()
        _state.update { it.copy(hideBuyerBalances = next) }
    }

    fun refreshRates() {
        scope.launch { refreshRatesInternal() }
    }

    fun selectCurrency(currency: FiatCurrency) {
        _state.update { current ->
            val currentVal = current.amountInput.toDoubleOrNull()
            val isAnyPreset = currentVal != null &&
                FiatCurrency.entries.any { c -> c.presets.any { it.toDouble() == currentVal } }
            val updatedAmount = if (isAnyPreset || current.amountInput.isBlank()) {
                currency.presets[2].toString()
            } else {
                current.amountInput
            }
            val changed = current.currency != currency
            val refreshedItems = catalogStore?.items(currency, current.merchantProfile.businessCategory)
                ?: current.catalogItems
            current.copy(
                currency = currency,
                amountInput = updatedAmount,
                catalogItems = refreshedItems,
                cartQuantities = if (changed) emptyMap() else current.cartQuantities,
                itemNote = if (changed && current.cartQuantities.isNotEmpty()) "" else current.itemNote,
                errorMessage = null,
            )
        }
    }

    fun onKeypadPress(key: String) {
        _state.update { current ->
            current.copy(
                amountInput = TapSettleStateMachine.applyKeypadPress(current.amountInput, key),
                cartQuantities = emptyMap(),
                errorMessage = null,
            )
        }
    }

    fun selectPresetAmount(amount: Long) {
        _state.update {
            it.copy(
                amountInput = amount.toString(),
                cartQuantities = emptyMap(),
                errorMessage = null,
            )
        }
    }

    fun selectTipPercent(tipPercent: Int) {
        _state.update {
            it.copy(tipPercent = tipPercent.coerceIn(0, 100), errorMessage = null)
        }
    }

    fun selectSplitCount(splitCount: Int) {
        _state.update {
            it.copy(splitCount = splitCount.coerceIn(1, 16), errorMessage = null)
        }
    }

    fun updateItemNote(raw: String) {
        _state.update {
            it.copy(itemNote = raw.take(64), errorMessage = null)
        }
    }

    fun toggleSoundbox() {
        val next = !_state.value.soundboxEnabled
        prefs?.edit()?.putBoolean(KEY_SOUNDBOX_ENABLED, next)?.apply()
        _state.update { it.copy(soundboxEnabled = next) }
        if (next) {
            soundbox?.announceTest()
        }
    }

    fun testSoundbox() {
        soundbox?.announceTest()
    }

    fun shutdown() {
        merchantWatchJob?.cancel()
        cloudSyncJob?.cancel()
        soundbox?.shutdown()
    }

    fun selectPosInputMode(mode: PosInputMode) {
        _state.update { it.copy(posInputMode = mode, errorMessage = null) }
    }

    fun incrementCartItem(itemId: String) {
        _state.update { current ->
            val updatedQty = current.cartQuantities.toMutableMap().apply {
                this[itemId] = (this[itemId] ?: 0) + 1
            }
            val summary = PosCartFormatter.buildSummary(current.catalogItems, updatedQty)
            current.copy(
                cartQuantities = updatedQty,
                amountInput = summary.formattedAmountInput,
                itemNote = summary.itemNote,
                errorMessage = null,
            )
        }
    }

    fun decrementCartItem(itemId: String) {
        _state.update { current ->
            val existing = current.cartQuantities[itemId] ?: 0
            if (existing <= 0) return@update current
            val updatedQty = current.cartQuantities.toMutableMap().apply {
                if (existing <= 1) remove(itemId) else this[itemId] = existing - 1
            }
            val summary = PosCartFormatter.buildSummary(current.catalogItems, updatedQty)
            current.copy(
                cartQuantities = updatedQty,
                amountInput = summary.formattedAmountInput,
                itemNote = summary.itemNote,
                errorMessage = null,
            )
        }
    }

    fun clearCart() {
        _state.update { current ->
            current.copy(
                cartQuantities = emptyMap(),
                amountInput = "",
                itemNote = "",
                errorMessage = null,
            )
        }
    }

    fun addCatalogItem(name: String, priceFiat: Double) {
        val store = catalogStore ?: return
        val cur = _state.value
        val updatedItems = store.addItem(name, priceFiat, cur.merchantProfile.businessCategory)
        _state.update { it.copy(catalogItems = updatedItems, errorMessage = null) }
    }

    fun updateCatalogItem(id: String, name: String, priceFiat: Double) {
        val store = catalogStore ?: return
        val updatedItems = store.updateItem(id, name, priceFiat)
        _state.update { current ->
            if (current.cartQuantities.containsKey(id)) {
                val summary = PosCartFormatter.buildSummary(updatedItems, current.cartQuantities)
                current.copy(
                    catalogItems = updatedItems,
                    amountInput = summary.formattedAmountInput,
                    itemNote = summary.itemNote,
                    errorMessage = null,
                )
            } else {
                current.copy(catalogItems = updatedItems, errorMessage = null)
            }
        }
    }

    fun deleteCatalogItem(id: String) {
        val store = catalogStore ?: return
        val updatedItems = store.deleteItem(id)
        _state.update { current ->
            val updatedQty = current.cartQuantities - id
            if (current.cartQuantities.containsKey(id)) {
                val summary = PosCartFormatter.buildSummary(updatedItems, updatedQty)
                current.copy(
                    catalogItems = updatedItems,
                    cartQuantities = updatedQty,
                    amountInput = summary.formattedAmountInput,
                    itemNote = summary.itemNote,
                    errorMessage = null,
                )
            } else {
                current.copy(catalogItems = updatedItems, errorMessage = null)
            }
        }
    }

    fun resetCatalogDefaults() {
        val store = catalogStore ?: return
        val cur = _state.value
        val defaults = store.resetToDefaults(cur.currency, cur.merchantProfile.businessCategory)
        _state.update {
            it.copy(
                catalogItems = defaults,
                cartQuantities = emptyMap(),
                itemNote = "",
                errorMessage = null,
            )
        }
    }

    fun clearReceiptHistory() {
        receiptStore?.clearAll()
        _state.update {
            it.copy(
                receiptHistory = emptyList(),
                sweepHistory = emptyList(),
                todayVerifiedCount = 0,
                todayVerifiedUsdcTotal = 0.0,
            )
        }
    }

    fun selectMerchantMode(mode: MerchantTargetMode) {
        _state.update {
            it.copy(
                merchantMode = mode,
                merchantModeUserSelected = true,
                errorMessage = null,
            )
        }
    }

    fun updateCustomMerchantInput(addr: String) {
        _state.update {
            it.copy(
                customMerchantInput = addr.trim(),
                merchantMode = MerchantTargetMode.CUSTOM,
                merchantModeUserSelected = true,
                errorMessage = null,
            )
        }
    }

    fun updateManualUriInput(raw: String) {
        _state.update { it.copy(manualUriInput = raw, errorMessage = null) }
    }

    fun updateExternalSignatureInput(raw: String) {
        _state.update { it.copy(externalSignatureInput = raw.trim(), errorMessage = null) }
    }

    fun setQrScannerVisible(visible: Boolean) {
        _state.update { it.copy(showQrScanner = visible, errorMessage = null) }
    }

    fun dismissError() {
        _state.update {
            it.copy(
                errorMessage = null,
                pendingClusterSwitchUri = null,
                pendingClusterTarget = null,
            )
        }
    }

    fun resetInvoice() {
        activeJob?.cancel()
        merchantWatchJob?.cancel()
        ignoredAlertSignaturesByInvoice = emptyMap()
        NdefInvoiceStore.clear()
        _state.update {
            it.copy(
                invoice = null,
                itemNote = "",
                cartQuantities = emptyMap(),
                nfcBroadcastActive = false,
                merchantAutoWatchActive = false,
                merchantAutoWatchStatus = null,
                externalSignatureInput = "",
                isBusy = false,
                busyLabel = null,
                errorMessage = null,
                pendingClusterSwitchUri = null,
                pendingClusterTarget = null,
            )
        }
    }

    fun createInvoice(cluster: ClusterConfig, connectedPubkey: String?) {
        scope.launch {
            createInvoiceInternal(cluster, connectedPubkey, startAutoWatch = true)
        }
    }

    fun simulateTapCheckout(cluster: ClusterConfig, connectedPubkey: String?) {
        activeJob?.cancel()
        merchantWatchJob?.cancel()
        activeJob = scope.launch {
            val invoice = _state.value.invoice
                ?: createInvoiceInternal(cluster, connectedPubkey, startAutoWatch = false)
                ?: return@launch
            _state.update {
                it.copy(
                    activeMode = TapSettleMode.BUYER,
                    showQrScanner = false,
                    merchantAutoWatchActive = false,
                    merchantAutoWatchStatus = null,
                    errorMessage = null,
                )
            }
            prepareBuyerCheckoutForInvoice(invoice, cluster, connectedPubkey)
        }
    }

    fun toggleMerchantAutoWatch() {
        if (merchantWatchJob?.isActive == true || _state.value.merchantAutoWatchActive) {
            merchantWatchJob?.cancel()
            _state.update {
                it.copy(
                    merchantAutoWatchActive = false,
                    merchantAutoWatchStatus = "Auto-watch paused",
                )
            }
            return
        }
        val current = _state.value.invoice ?: return
        if (current.cluster != wallet.cluster.value || _state.value.activeMode != TapSettleMode.MERCHANT) {
            return
        }
        if (current.stage == PaymentStage.UNDERPAID || current.stage == PaymentStage.FAILED) {
            val dismissedSig = current.signature?.takeIf { it.isNotBlank() }
            if (dismissedSig != null) {
                val existing = ignoredAlertSignaturesByInvoice[current.invoiceId].orEmpty()
                ignoredAlertSignaturesByInvoice = ignoredAlertSignaturesByInvoice +
                    (current.invoiceId to (existing + dismissedSig))
            }
            val resumed = TapSettleStateMachine.transition(current, PaymentStage.CREATED).copy(
                signature = null,
                explorerUrl = null,
                verifyResult = null,
                settledMint = null,
                statusMessage = null,
            )
            val nfcActive = if (_state.value.nfcAvailable) {
                NdefInvoiceStore.setActiveUri(resumed.solanaPayUri)
                true
            } else {
                false
            }
            _state.update {
                it.copy(
                    invoice = resumed,
                    nfcBroadcastActive = nfcActive,
                    errorMessage = null,
                )
            }
            startMerchantAutoWatch(resumed, current.cluster, immediateFirstPoll = true)
            return
        }
        if (current.stage != PaymentStage.CREATED) {
            return
        }
        startMerchantAutoWatch(current, current.cluster, immediateFirstPoll = true)
    }

    fun consumePendingClusterUri(newCluster: ClusterConfig, connectedPubkey: String?) {
        val snap = _state.value
        val pendingUri = snap.pendingClusterSwitchUri ?: return
        val pendingTarget = snap.pendingClusterTarget ?: return
        if (pendingTarget != newCluster) return
        _state.update {
            it.copy(
                pendingClusterSwitchUri = null,
                pendingClusterTarget = null,
                errorMessage = null,
            )
        }
        ingestSolanaPayUri(pendingUri, newCluster, connectedPubkey)
    }

    fun ingestSolanaPayUri(rawUri: String, cluster: ClusterConfig, connectedPubkey: String?) {
        val parsed = TapSettleUri.parseSolanaPayUri(rawUri)
        if (parsed == null) {
            _state.update {
                it.copy(
                    errorMessage = "Invalid Solana Pay URI. Expected solana:<merchant>?amount=...",
                    pendingClusterSwitchUri = null,
                    pendingClusterTarget = null,
                )
            }
            return
        }

        val uriMint = parsed.splToken
        if (uriMint != null && uriMint != cluster.usdcMint) {
            val targetCluster = when (uriMint) {
                ClusterConfig.DEVNET.usdcMint -> ClusterConfig.DEVNET
                ClusterConfig.MAINNET.usdcMint -> ClusterConfig.MAINNET
                else -> null
            }
            val expectedClusterLabel = targetCluster?.label ?: "a different token/cluster ($uriMint)"
            _state.update {
                it.copy(
                    showQrScanner = false,
                    errorMessage = if (targetCluster != null) {
                        "Invoice is scoped for $expectedClusterLabel. Switch clusters to load this bill."
                    } else {
                        "Invoice is scoped for $expectedClusterLabel. Switch the cluster toggle at the top to match."
                    },
                    pendingClusterSwitchUri = if (targetCluster != null) rawUri else null,
                    pendingClusterTarget = targetCluster,
                )
            }
            return
        }

        val amountStr = parsed.amount
        val atomic = if (amountStr != null) TapSettleStateMachine.parseUsdcDisplayToAtomic(amountStr) else BigInteger.ZERO
        if (atomic <= BigInteger.ZERO) {
            _state.update {
                it.copy(
                    showQrScanner = false,
                    errorMessage = "Solana Pay URI must include a positive USDC amount.",
                    pendingClusterSwitchUri = null,
                    pendingClusterTarget = null,
                )
            }
            return
        }

        val displayUsdc = TapSettleStateMachine.formatRawTokenAmount(atomic.toString())
        val isSkr = TapSettleUri.isValidSkrDomain(parsed.recipient)
        val invoiceId = parsed.memo?.takeIf { it.isNotBlank() }
            ?: "SV-${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"

        val canonicalUri = TapSettleUri.buildSolanaPayUri(
            merchant = parsed.recipient,
            usdcAmount = displayUsdc,
            usdcMint = cluster.usdcMint,
            label = parsed.label ?: "SolVelt Merchant",
            memo = invoiceId,
        )

        val invoice = TapSettleInvoice(
            invoiceId = invoiceId,
            cluster = cluster,
            merchantInput = parsed.recipient,
            resolvedMerchantPubkey = if (isSkr) null else parsed.recipient,
            skrDomain = if (isSkr) parsed.recipient else null,
            merchantLabel = parsed.label ?: if (isSkr) parsed.recipient else "SolVelt Merchant",
            targetUsdcDisplay = displayUsdc,
            targetUsdcAtomic = atomic.toString(),
            solanaPayUri = canonicalUri,
            stage = PaymentStage.CREATED,
            selectedInputMint = cluster.usdcMint,
            selectedTokenSymbol = "USDC",
            selectedTokenDecimals = TapSettleStateMachine.USDC_DECIMALS,
        )

        merchantWatchJob?.cancel()
        NdefInvoiceStore.clear()
        _state.update {
            it.copy(
                activeMode = TapSettleMode.BUYER,
                showQrScanner = false,
                manualUriInput = rawUri,
                invoice = invoice,
                nfcBroadcastActive = false,
                merchantAutoWatchActive = false,
                merchantAutoWatchStatus = null,
                errorMessage = null,
                pendingClusterSwitchUri = null,
                pendingClusterTarget = null,
            )
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            prepareBuyerCheckoutForInvoice(invoice, cluster, connectedPubkey)
        }
    }

    fun loadBuyerLiquidTokens(cluster: ClusterConfig, connectedPubkey: String?) {
        if (connectedPubkey == null) return
        tokensJob?.cancel()
        tokensJob = scope.launch {
            loadBuyerLiquidTokensInternal(cluster, connectedPubkey)
        }
    }

    fun selectBuyerToken(token: LiquidTokenDto, cluster: ClusterConfig, connectedPubkey: String?) {
        val current = _state.value.invoice ?: return
        if (current.stage !in setOf(PaymentStage.CREATED, PaymentStage.QUOTED, PaymentStage.FAILED)) return

        val updated = current.copy(
            stage = PaymentStage.CREATED,
            selectedInputMint = token.mint,
            selectedTokenSymbol = token.symbol.ifBlank { token.name.ifBlank { token.mint.take(4) } },
            selectedTokenDecimals = token.decimals,
            quote = null,
            statusMessage = null,
        )
        _state.update { it.copy(invoice = updated, errorMessage = null) }
        requestQuote(cluster, connectedPubkey)
    }

    fun switchInvoiceToDemoMerchant(cluster: ClusterConfig, connectedPubkey: String?) {
        val current = _state.value.invoice ?: return
        if (current.stage !in setOf(PaymentStage.CREATED, PaymentStage.QUOTED, PaymentStage.FAILED)) return

        val uri = TapSettleUri.buildSolanaPayUri(
            merchant = DEMO_MERCHANT_ADDRESS,
            usdcAmount = current.targetUsdcDisplay,
            usdcMint = cluster.usdcMint,
            label = "SolVelt Test Merchant",
            memo = current.invoiceId,
        )
        val updated = current.copy(
            merchantInput = DEMO_MERCHANT_ADDRESS,
            resolvedMerchantPubkey = DEMO_MERCHANT_ADDRESS,
            skrDomain = null,
            merchantLabel = "SolVelt Test Merchant",
            solanaPayUri = uri,
            stage = PaymentStage.CREATED,
            quote = null,
            statusMessage = null,
        )
        if (_state.value.nfcAvailable && _state.value.activeMode == TapSettleMode.MERCHANT) {
            NdefInvoiceStore.setActiveUri(uri)
        }
        _state.update {
            it.copy(
                merchantMode = MerchantTargetMode.DEMO_MERCHANT,
                merchantModeUserSelected = true,
                invoice = updated,
                errorMessage = null,
            )
        }
        if (connectedPubkey != null) {
            requestQuote(cluster, connectedPubkey)
        }
    }

    fun requestQuote(cluster: ClusterConfig, connectedPubkey: String?) {
        activeJob?.cancel()
        activeJob = scope.launch {
            requestQuoteInternal(cluster, connectedPubkey)
        }
    }

    fun payQuotedInvoice(host: ComponentActivity, cluster: ClusterConfig, connectedPubkey: String?) {
        activeJob?.cancel()
        activeJob = host.lifecycleScope.launch {
            payQuotedInvoiceInternal(host, cluster, connectedPubkey)
        }
    }

    fun retryVerify(cluster: ClusterConfig) {
        val current = _state.value.invoice ?: return
        val sig = current.signature ?: return
        if (current.stage !in setOf(
                PaymentStage.SUBMITTED,
                PaymentStage.CONFIRMED,
                PaymentStage.UNDERPAID,
                PaymentStage.FAILED,
            )
        ) return

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update {
                it.copy(isBusy = true, busyLabel = "Verifying on-chain settlement…", errorMessage = null)
            }
            try {
                runVerificationLoop(cluster, current)
            } finally {
                _state.update { it.copy(isBusy = false, busyLabel = null) }
            }
        }
    }

    fun verifyExternalSignature(signature: String, cluster: ClusterConfig) {
        val current = _state.value.invoice ?: return
        val trimmedSig = signature.trim()
        if (trimmedSig.length !in 64..96) {
            _state.update { it.copy(errorMessage = "Enter a valid Base58 Solana transaction signature.") }
            return
        }
        val merchantPubkey = current.effectiveMerchantPubkey
        if (merchantPubkey == null) {
            _state.update {
                it.copy(
                    errorMessage = "Merchant pubkey not resolved yet. Use Simulate Tap or a Base58 merchant address.",
                )
            }
            return
        }

        val withSig = if (current.stage == PaymentStage.CREATED) {
            TapSettleStateMachine.transition(current, PaymentStage.SUBMITTED).copy(
                signature = trimmedSig,
                explorerUrl = cluster.explorerTxUrl(trimmedSig),
                statusMessage = "Checking signature on ${cluster.label}…",
            )
        } else if (current.stage == PaymentStage.QUOTED) {
            current.copy(
                stage = PaymentStage.SUBMITTED,
                signature = trimmedSig,
                explorerUrl = cluster.explorerTxUrl(trimmedSig),
                statusMessage = "Checking signature on ${cluster.label}…",
            )
        } else {
            current.copy(
                signature = trimmedSig,
                explorerUrl = cluster.explorerTxUrl(trimmedSig),
            )
        }
        merchantWatchJob?.cancel()
        _state.update {
            it.copy(
                invoice = withSig,
                merchantAutoWatchActive = false,
                merchantAutoWatchStatus = null,
                errorMessage = null,
            )
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update {
                it.copy(isBusy = true, busyLabel = "Verifying on-chain receipt…", errorMessage = null)
            }
            try {
                runVerificationLoop(cluster, withSig)
            } finally {
                _state.update { it.copy(isBusy = false, busyLabel = null) }
            }
        }
    }

    private suspend fun refreshRatesInternal(): Boolean {
        _state.update { it.copy(ratesLoading = true, ratesError = null) }
        return try {
            val fetched = api.fetchFiatRates()
            _state.update { it.copy(rates = fetched, ratesLoading = false, ratesError = null) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    ratesLoading = false,
                    ratesError = e.message ?: "Could not load CoinGecko FX rates",
                )
            }
            false
        }
    }

    private suspend fun createInvoiceInternal(
        cluster: ClusterConfig,
        connectedPubkey: String?,
        startAutoWatch: Boolean = true,
    ): TapSettleInvoice? {
        val snap = _state.value
        val merchantInput = when (snap.merchantMode) {
            MerchantTargetMode.CONNECTED_WALLET -> {
                if (connectedPubkey == null) {
                    _state.update {
                        it.copy(errorMessage = "Connect your wallet first or switch to Test Merchant.")
                    }
                    return null
                }
                connectedPubkey
            }
            MerchantTargetMode.BUSINESS_WALLET -> {
                val configured = snap.merchantProfile.receivingWallet.trim()
                if (configured.isBlank()) {
                    _state.update {
                        it.copy(errorMessage = "Set a Business Receiving Wallet in Settings first.")
                    }
                    return null
                }
                configured
            }
            MerchantTargetMode.DEMO_MERCHANT -> DEMO_MERCHANT_ADDRESS
            MerchantTargetMode.CUSTOM -> snap.customMerchantInput.trim()
        }

        if (!TapSettleUri.isValidMerchantInput(merchantInput)) {
            _state.update {
                it.copy(errorMessage = "Enter a valid Solana Base58 address or .skr domain (e.g. solvelt.skr).")
            }
            return null
        }

        val fiatAmount = snap.amountInput.trim().toDoubleOrNull()
        if (fiatAmount == null || !fiatAmount.isFinite() || fiatAmount <= 0.0) {
            _state.update { it.copy(errorMessage = "Enter a positive invoice amount.") }
            return null
        }

        var rates = snap.rates
        if (rates == null || rates.usdcRates[snap.currency] == null) {
            _state.update { it.copy(isBusy = true, busyLabel = "Fetching CoinGecko FX rates…", errorMessage = null) }
            val ok = refreshRatesInternal()
            _state.update { it.copy(isBusy = false, busyLabel = null) }
            rates = _state.value.rates
            if (!ok || rates == null) return null
        }

        val usdcRate = rates.usdcRates[snap.currency]
        if (usdcRate == null || usdcRate <= 0.0) {
            _state.update {
                it.copy(errorMessage = "Missing CoinGecko USDC/${snap.currency.displayCode} FX rate.")
            }
            return null
        }

        val registeredProfile = snap.merchantProfile.takeIf { it.hasBusinessDetails }
        val activeTaxBps = registeredProfile?.taxRateBps ?: 0
        val taxLabel = registeredProfile?.taxLabel?.trim()?.ifBlank { "VAT" } ?: "VAT"
        val breakdown = TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = fiatAmount,
            taxRateBps = activeTaxBps,
            tipPercent = snap.tipPercent,
            splitCount = snap.splitCount,
        )
        val effectiveFiatAmount = breakdown.perSplitFiat
        val targetAtomic = TapSettleStateMachine.computeIndicativeUsdcRaw(effectiveFiatAmount, usdcRate)
        val displayUsdc = TapSettleStateMachine.formatRawTokenAmount(targetAtomic.toString())
        val prefix = registeredProfile?.effectiveInvoicePrefix ?: "SV"
        val invoiceId = "$prefix-${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"
        val isSkr = TapSettleUri.isValidSkrDomain(merchantInput)
        val normalizedInput = if (isSkr) merchantInput.lowercase() else merchantInput
        val merchantLabel = when {
            registeredProfile != null -> registeredProfile.businessName.trim()
            isSkr -> normalizedInput
            else -> "SolVelt Merchant"
        }
        val merchantSnapshot = registeredProfile?.toInvoiceSnapshot()

        val uri = TapSettleUri.buildSolanaPayUri(
            merchant = normalizedInput,
            usdcAmount = displayUsdc,
            usdcMint = cluster.usdcMint,
            label = merchantLabel,
            memo = invoiceId,
        )

        val invoice = TapSettleInvoice(
            invoiceId = invoiceId,
            cluster = cluster,
            merchantInput = normalizedInput,
            resolvedMerchantPubkey = if (isSkr) null else normalizedInput,
            skrDomain = if (isSkr) normalizedInput else null,
            merchantLabel = merchantLabel,
            fiatCurrency = snap.currency,
            fiatAmount = effectiveFiatAmount,
            fiatDisplay = TapSettleStateMachine.formatFiatAmount(snap.currency, effectiveFiatAmount),
            subtotalFiatDisplay = TapSettleStateMachine.formatFiatAmount(snap.currency, breakdown.subtotalFiat),
            taxLabel = taxLabel,
            taxRateBps = activeTaxBps,
            taxFiatDisplay = if (activeTaxBps > 0) {
                TapSettleStateMachine.formatFiatAmount(snap.currency, breakdown.taxFiat)
            } else {
                null
            },
            tipPercent = snap.tipPercent,
            splitCount = snap.splitCount,
            targetUsdcDisplay = displayUsdc,
            targetUsdcAtomic = targetAtomic.toString(),
            usdcRateAtCreation = usdcRate,
            solanaPayUri = uri,
            stage = PaymentStage.CREATED,
            selectedInputMint = cluster.usdcMint,
            selectedTokenSymbol = "USDC",
            selectedTokenDecimals = TapSettleStateMachine.USDC_DECIMALS,
            itemNote = snap.itemNote.trim(),
            merchantProfile = merchantSnapshot,
        )

        val nfcActive = if (snap.nfcAvailable) {
            NdefInvoiceStore.setActiveUri(uri)
            true
        } else {
            NdefInvoiceStore.clear()
            false
        }

        merchantWatchJob?.cancel()
        ignoredAlertSignaturesByInvoice = emptyMap()
        _state.update {
            it.copy(
                invoice = invoice,
                nfcBroadcastActive = nfcActive,
                merchantAutoWatchActive = false,
                merchantAutoWatchStatus = null,
                externalSignatureInput = "",
                errorMessage = null,
                pendingClusterSwitchUri = null,
                pendingClusterTarget = null,
            )
        }
        if (startAutoWatch) {
            startMerchantAutoWatch(invoice, cluster, immediateFirstPoll = false)
        }
        return invoice
    }

    private suspend fun prepareBuyerCheckoutForInvoice(
        invoice: TapSettleInvoice,
        cluster: ClusterConfig,
        connectedPubkey: String?,
    ) {
        if (connectedPubkey == null) return

        val tokens = loadBuyerLiquidTokensInternal(cluster, connectedPubkey)
        val targetAtomic = invoice.targetUsdcAtomic.toBigIntegerOrNull() ?: BigInteger.ZERO
        val usdcToken = tokens.firstOrNull { it.mint == cluster.usdcMint }
        val usdcBalanceRaw = usdcToken?.balanceRaw?.toBigIntegerOrNull() ?: BigInteger.ZERO
        val solToken = tokens.firstOrNull { it.mint == SolanaPda.SOL_MINT_BASE58 }
        val solBalanceRaw = solToken?.balanceRaw?.toBigIntegerOrNull() ?: BigInteger.ZERO

        // Smart default:
        // - If buyer holds enough cluster USDC, keep USDC.
        // - Otherwise on Devnet, if buyer holds Devnet SOL (e.g., fresh Fake Wallet judge), pick SOL_DIRECT_DEVNET.
        // - Otherwise pick largest liquid token on Mainnet.
        val chosen = when {
            usdcBalanceRaw >= targetAtomic && usdcToken != null -> usdcToken
            cluster == ClusterConfig.DEVNET && solBalanceRaw > BigInteger.ZERO && solToken != null -> solToken
            else -> tokens.firstOrNull { (it.balanceRaw?.toBigIntegerOrNull() ?: BigInteger.ZERO) > BigInteger.ZERO }
                ?: usdcToken
                ?: solToken
        }

        if (chosen != null) {
            val updated = _state.value.invoice?.copy(
                selectedInputMint = chosen.mint,
                selectedTokenSymbol = chosen.symbol.ifBlank { chosen.mint.take(4) },
                selectedTokenDecimals = chosen.decimals,
            )
            if (updated != null) {
                _state.update { it.copy(invoice = updated) }
            }
        }

        requestQuoteInternal(cluster, connectedPubkey)
    }

    private suspend fun loadBuyerLiquidTokensInternal(
        cluster: ClusterConfig,
        walletAddr: String,
    ): List<LiquidTokenDto> {
        _state.update { it.copy(buyerTokensLoading = true, buyerTokensError = null) }
        return try {
            val res = api.fetchLiquidTokens(walletAddr, cluster)
            _state.update {
                it.copy(
                    buyerTokens = res.tokens,
                    buyerTokensLoading = false,
                    buyerTokensError = null,
                )
            }
            res.tokens
        } catch (e: CancellationException) {
            throw e
        } catch (e: SolVeltApiException) {
            if (cluster == ClusterConfig.DEVNET && e.statusCode == 502) {
                return loadDevnetLiquidTokensFallback(walletAddr)
            }
            _state.update {
                it.copy(
                    buyerTokensLoading = false,
                    buyerTokensError = e.message ?: "Failed to load wallet tokens",
                )
            }
            emptyList()
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    buyerTokensLoading = false,
                    buyerTokensError = e.message ?: "Failed to load wallet tokens",
                )
            }
            emptyList()
        }
    }

    private suspend fun loadDevnetLiquidTokensFallback(walletAddr: String): List<LiquidTokenDto> {
        return try {
            val rpc = SolanaRpc(ClusterConfig.DEVNET.rpcUrl)
            val lamports = rpc.getBalanceLamports(walletAddr)
            val usdcRaw = rpc.getTokenBalanceRaw(walletAddr, ClusterConfig.DEVNET.usdcMint)
            val rates = _state.value.rates ?: runCatching { api.fetchFiatRates() }.getOrNull()
            val solUsd = rates?.solRates?.get(FiatCurrency.USD)
            val usdcUsd = rates?.usdcRates?.get(FiatCurrency.USD)

            val usdcValueUsd = usdcUsd?.let {
                String.format(
                    java.util.Locale.US,
                    "%.4f",
                    (usdcRaw.toDouble() / 1_000_000.0) * it,
                )
            }
            val solValueUsd = solUsd?.let {
                String.format(java.util.Locale.US, "%.4f", (lamports.toDouble() / 1_000_000_000.0) * it)
            }

            val tokens = listOf(
                LiquidTokenDto(
                    mint = ClusterConfig.DEVNET.usdcMint,
                    tokenType = "spl",
                    name = "USD Coin (Devnet)",
                    symbol = "USDC",
                    decimals = TapSettleStateMachine.USDC_DECIMALS,
                    balance = TapSettleStateMachine.formatRawTokenAmount(usdcRaw.toString(), 6),
                    balanceRaw = usdcRaw.toString(),
                    priceUsd = usdcUsd?.toString(),
                    valueUsd = usdcValueUsd,
                    coingeckoCoinId = "usd-coin",
                ),
                LiquidTokenDto(
                    mint = SolanaPda.SOL_MINT_BASE58,
                    tokenType = "native",
                    name = "Solana (Devnet)",
                    symbol = "SOL",
                    decimals = 9,
                    balance = TapSettleStateMachine.formatRawTokenAmount(lamports.toString(), 9),
                    balanceRaw = lamports.toString(),
                    priceUsd = solUsd?.toString(),
                    valueUsd = solValueUsd,
                    coingeckoCoinId = "solana",
                ),
            ).sortedByDescending { it.valueUsd?.toDoubleOrNull() ?: 0.0 }

            _state.update {
                it.copy(
                    buyerTokens = tokens,
                    buyerTokensLoading = false,
                    buyerTokensError = null,
                )
            }
            tokens
        } catch (fallbackErr: Exception) {
            _state.update {
                it.copy(
                    buyerTokensLoading = false,
                    buyerTokensError = fallbackErr.message ?: "Unable to fetch Devnet balances",
                )
            }
            emptyList()
        }
    }

    private suspend fun requestQuoteInternal(cluster: ClusterConfig, connectedPubkey: String?) {
        val inv = _state.value.invoice ?: return
        if (inv.cluster != cluster) {
            _state.update { it.copy(errorMessage = "Cluster changed; create a new invoice on ${cluster.label}.") }
            return
        }
        if (connectedPubkey == null) {
            _state.update { it.copy(errorMessage = "Connect a wallet above to fetch a live settlement quote.") }
            return
        }

        val busyText = when {
            inv.selectedInputMint == cluster.usdcMint -> "Building ${cluster.label} USDC settlement…"
            cluster == ClusterConfig.DEVNET -> "Pricing Devnet SOL Sandbox transfer…"
            else -> "Quoting Jupiter Swap V2…"
        }

        _state.update { it.copy(isBusy = true, busyLabel = busyText, errorMessage = null) }

        try {
            val quote = try {
                api.requestPosQuote(
                    PosQuoteRequestDto(
                        invoiceId = inv.invoiceId,
                        taker = connectedPubkey,
                        merchantInput = inv.merchantInput,
                        targetUsdcAtomic = inv.targetUsdcAtomic,
                        inputMint = inv.selectedInputMint,
                        slippageBps = 50,
                        cluster = cluster.proxyCluster,
                    ),
                )
            } catch (e: SolVeltApiException) {
                if (cluster == ClusterConfig.DEVNET && e.statusCode == 502) {
                    buildDevnetQuoteFallback(inv, connectedPubkey)
                } else {
                    throw e
                }
            }

            if (quote.routeMode == RouteMode.SOL_DIRECT_DEVNET) {
                if (cluster != ClusterConfig.DEVNET || quote.outputMint != SolanaPda.SOL_MINT_BASE58) {
                    throw IllegalStateException("Invalid SOL_DIRECT_DEVNET quote output mint.")
                }
            } else if (quote.outputMint != cluster.usdcMint) {
                throw IllegalStateException("Cluster USDC mint mismatch from proxy (${quote.outputMint}).")
            }

            val updated = if (inv.stage == PaymentStage.FAILED || inv.stage == PaymentStage.UNDERPAID) {
                TapSettleStateMachine.transition(inv, PaymentStage.QUOTED)
            } else {
                TapSettleStateMachine.transition(inv, PaymentStage.QUOTED)
            }.copy(
                resolvedMerchantPubkey = quote.merchantPubkey,
                skrDomain = quote.skrDomain ?: inv.skrDomain,
                quote = quote,
                statusMessage = null,
            )

            _state.update {
                it.copy(invoice = updated, isBusy = false, busyLabel = null, errorMessage = null)
            }
        } catch (e: CancellationException) {
            _state.update { it.copy(isBusy = false, busyLabel = null) }
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isBusy = false,
                    busyLabel = null,
                    errorMessage = e.message ?: "Failed to fetch live quote.",
                )
            }
        }
    }

    private suspend fun buildDevnetQuoteFallback(
        inv: TapSettleInvoice,
        takerPubkey: String,
    ): PosQuoteResponseDto {
        val merchantPubkey = inv.resolvedMerchantPubkey
            ?: if (SolanaPda.isValidSolanaAddress(inv.merchantInput)) {
                inv.merchantInput
            } else {
                throw IllegalStateException(
                    "Proxy Devnet RPC is unavailable (502); cannot resolve ${inv.merchantInput} on fallback.",
                )
            }

        val rpc = SolanaRpc(ClusterConfig.DEVNET.rpcUrl)
        val blockhash = rpc.getLatestBlockhash()

        return if (inv.selectedInputMint == ClusterConfig.DEVNET.usdcMint) {
            val targetAtomic = inv.targetUsdcAtomic.toLongOrNull()
                ?: throw IllegalStateException("Invalid USDC atomic amount")
            val unsignedBytes = SplTokenTransferTx.buildUsdcTransfer(
                payerBase58 = takerPubkey,
                merchantBase58 = merchantPubkey,
                usdcMintBase58 = ClusterConfig.DEVNET.usdcMint,
                amountRaw = targetAtomic,
                recentBlockhashBase58 = blockhash,
            )
            PosQuoteResponseDto(
                invoiceId = inv.invoiceId,
                cluster = "devnet",
                routeMode = RouteMode.USDC_DIRECT,
                taker = takerPubkey,
                merchantInput = inv.merchantInput,
                merchantPubkey = merchantPubkey,
                skrDomain = inv.skrDomain,
                inputMint = ClusterConfig.DEVNET.usdcMint,
                outputMint = ClusterConfig.DEVNET.usdcMint,
                inAmountAtomic = inv.targetUsdcAtomic,
                expectedUsdcAtomic = inv.targetUsdcAtomic,
                minGuaranteedUsdcAtomic = inv.targetUsdcAtomic,
                unsignedTxBase64 = Base64.getEncoder().encodeToString(unsignedBytes),
                router = "spl-token-direct",
                priceImpactPct = 0.0,
            )
        } else if (inv.selectedInputMint == SolanaPda.SOL_MINT_BASE58) {
            val rates = _state.value.rates ?: api.fetchFiatRates()
            val solUsd = rates.solRates[FiatCurrency.USD]
                ?: throw IllegalStateException("Missing live CoinGecko SOL/USD rate for Devnet SOL quote.")
            val usdcUsd = rates.usdcRates[FiatCurrency.USD]
                ?: throw IllegalStateException("Missing live CoinGecko USDC/USD rate for Devnet SOL quote.")
            val targetUsd = BigDecimal(inv.targetUsdcAtomic)
                .movePointLeft(TapSettleStateMachine.USDC_DECIMALS)
                .multiply(BigDecimal.valueOf(usdcUsd))
            val lamports = targetUsd
                .divide(BigDecimal.valueOf(solUsd), 12, RoundingMode.HALF_UP)
                .movePointRight(9)
                .setScale(0, RoundingMode.CEILING)
                .toLong()
                .coerceAtLeast(1L)

            val unsignedBytes = TransferTx.buildTransfer(
                payer = com.funkatronics.encoders.Base58.decode(takerPubkey),
                recipient = com.funkatronics.encoders.Base58.decode(merchantPubkey),
                lamports = lamports,
                recentBlockhash = com.funkatronics.encoders.Base58.decode(blockhash),
            )
            PosQuoteResponseDto(
                invoiceId = inv.invoiceId,
                cluster = "devnet",
                routeMode = RouteMode.SOL_DIRECT_DEVNET,
                taker = takerPubkey,
                merchantInput = inv.merchantInput,
                merchantPubkey = merchantPubkey,
                skrDomain = inv.skrDomain,
                inputMint = SolanaPda.SOL_MINT_BASE58,
                outputMint = SolanaPda.SOL_MINT_BASE58,
                inAmountAtomic = lamports.toString(),
                expectedUsdcAtomic = inv.targetUsdcAtomic,
                minGuaranteedUsdcAtomic = inv.targetUsdcAtomic,
                minGuaranteedLamports = lamports.toString(),
                solUsdRate = solUsd,
                unsignedTxBase64 = Base64.getEncoder().encodeToString(unsignedBytes),
                router = "system-sol-devnet",
                priceImpactPct = 0.0,
            )
        } else {
            throw IllegalStateException("Devnet Sandbox supports Devnet USDC or native SOL only.")
        }
    }

    private suspend fun payQuotedInvoiceInternal(
        host: ComponentActivity,
        cluster: ClusterConfig,
        connectedPubkey: String?,
    ) {
        val inv = _state.value.invoice ?: return
        val quote = inv.quote
        if (connectedPubkey == null) {
            _state.update { it.copy(errorMessage = "Connect a Solana wallet before signing.") }
            return
        }
        if (connectedPubkey == inv.effectiveMerchantPubkey || connectedPubkey == inv.merchantInput) {
            _state.update {
                it.copy(
                    errorMessage = "You're paying your own merchant wallet, so no net funds move and the receipt would " +
                        "show as underpaid. Switch your spending wallet to a different address or pay a different merchant.",
                )
            }
            return
        }
        if (inv.cluster != cluster) {
            _state.update { it.copy(errorMessage = "Cluster changed; create a new invoice on ${cluster.label}.") }
            return
        }
        if (inv.stage != PaymentStage.QUOTED || quote == null) {
            _state.update { it.copy(errorMessage = "Get a live quote before signing.") }
            return
        }

        val unsignedB64 = quote.unsignedTxBase64?.takeIf { it.isNotBlank() }
        if (unsignedB64 == null) {
            val detail = quote.router?.let { " (router: $it)" }.orEmpty()
            _state.update {
                it.copy(errorMessage = "Quote returned no executable transaction$detail. Ensure sufficient balance and refresh quote.")
            }
            return
        }

        _state.update {
            it.copy(isBusy = true, busyLabel = "Decoding transaction…", errorMessage = null)
        }

        try {
            val unsignedBytes = Base64.getDecoder().decode(unsignedB64)

            _state.update { it.copy(busyLabel = "Waiting for wallet signature…") }
            val signedBytes = wallet.signTransaction(host, unsignedBytes).getOrElse { err ->
                val code = (err as? SeekerConnectException)?.code?.name
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = if (code == "CANCELLED") null else (err.message ?: "Wallet signing failed."),
                    )
                }
                return
            }

            // Transition QUOTED -> SIGNED (never mark PAID on sign!)
            val signedInv = TapSettleStateMachine.transition(inv, PaymentStage.SIGNED)
                .copy(statusMessage = "Signed via signTransactions. Submitting via proxy…")
            _state.update {
                it.copy(invoice = signedInv, busyLabel = "Submitting transaction…")
            }

            val signedB64 = Base64.getEncoder().encodeToString(signedBytes)
            val exec: PosExecuteResponseDto = try {
                api.executePosPayment(
                    PosExecuteRequestDto(
                        signedTxBase64 = signedB64,
                        requestId = quote.requestId,
                        routeMode = quote.routeMode,
                        cluster = cluster.proxyCluster,
                        lastValidBlockHeight = quote.lastValidBlockHeight,
                    ),
                )
            } catch (e: SolVeltApiException) {
                if (cluster == ClusterConfig.DEVNET &&
                    quote.routeMode != RouteMode.JUP_V2_EXACT_IN &&
                    e.statusCode == 502
                ) {
                    val sig = SolanaRpc(cluster.rpcUrl).sendTransaction(signedBytes)
                    PosExecuteResponseDto(
                        signature = sig,
                        explorerUrl = cluster.explorerTxUrl(sig),
                        routeMode = quote.routeMode,
                        cluster = "devnet",
                    )
                } else {
                    throw e
                }
            }

            // Transition SIGNED -> SUBMITTED (never PAID on execute!)
            val submittedInv = TapSettleStateMachine.transition(signedInv, PaymentStage.SUBMITTED).copy(
                signature = exec.signature,
                explorerUrl = exec.explorerUrl.ifBlank { cluster.explorerTxUrl(exec.signature) },
                statusMessage = "Submitted to ${cluster.label}. Polling /v1/pos/verify-receipt…",
            )
            _state.update {
                it.copy(invoice = submittedInv, busyLabel = "Verifying on-chain balance delta…")
            }

            runVerificationLoop(cluster, submittedInv)
        } catch (e: CancellationException) {
            _state.update { it.copy(isBusy = false, busyLabel = null) }
            throw e
        } catch (e: Exception) {
            _state.update { state ->
                val cur = state.invoice
                val updated = if (cur != null && TapSettleStateMachine.canTransition(cur.stage, PaymentStage.FAILED)) {
                    TapSettleStateMachine.transition(cur, PaymentStage.FAILED)
                        .copy(statusMessage = e.message ?: "Payment failed")
                } else {
                    cur
                }
                state.copy(
                    invoice = updated,
                    isBusy = false,
                    busyLabel = null,
                    errorMessage = e.message ?: "Payment failed",
                )
            }
        } finally {
            _state.update { it.copy(isBusy = false, busyLabel = null) }
        }
    }

    private suspend fun runVerificationLoop(cluster: ClusterConfig, startingInvoice: TapSettleInvoice) {
        var current = startingInvoice
        val sig = current.signature ?: return
        val merchantPubkey = current.effectiveMerchantPubkey ?: return
        val expectedMint = current.quote?.outputMint ?: cluster.usdcMint
        val isSol = expectedMint == SolanaPda.SOL_MINT_BASE58
        val minExpectedAtomic = current.expectedSettlementAtomic

        suspend fun finalizePaid(settledMint: String, verified: VerifyReceiptResponseDto) {
            val confirmedStep = if (current.stage == PaymentStage.SUBMITTED) {
                TapSettleStateMachine.transition(current, PaymentStage.CONFIRMED)
            } else {
                current
            }
            val paid = TapSettleStateMachine.transition(confirmedStep, PaymentStage.PAID).copy(
                verifyResult = verified,
                settledMint = settledMint,
                explorerUrl = verified.explorerUrl.ifBlank { current.explorerUrl },
                statusMessage = buildPaidMessage(settledMint, verified.receivedAtomic),
            )
            merchantWatchJob?.cancel()
            NdefInvoiceStore.clear()
            _state.update {
                it.copy(
                    invoice = paid,
                    nfcBroadcastActive = false,
                    merchantAutoWatchActive = false,
                    merchantAutoWatchStatus = null,
                )
            }
            persistPaidInvoice(
                paid = paid,
                cluster = cluster,
                expectedMint = settledMint,
                receivedAtomic = verified.receivedAtomic,
                slot = verified.slot,
            )
            announcePaidSoundbox(paid, settledMint, verified.receivedAtomic)
        }

        suspend fun tryExternalDevnetSolFallback(): Boolean {
            if (current.quote != null ||
                cluster != ClusterConfig.DEVNET ||
                expectedMint != cluster.usdcMint
            ) {
                return false
            }
            val solMin = computeDevnetSolMinLamports(current.targetUsdcAtomic) ?: return false
            val solVerify = verifyOnce(
                cluster = cluster,
                signature = sig,
                merchantPubkey = merchantPubkey,
                expectedMint = SolanaPda.SOL_MINT_BASE58,
                minExpectedAtomic = solMin,
                invoiceId = current.invoiceId,
                createdAfterEpochSec = current.createdAtEpochSec,
            )
            if (TapSettleStateMachine.canMarkPaid(solVerify, solMin)) {
                finalizePaid(SolanaPda.SOL_MINT_BASE58, solVerify)
                return true
            }
            return false
        }

        for (attempt in 1..MAX_VERIFY_ATTEMPTS) {
            val live = _state.value.invoice
            if (live == null || live.invoiceId != current.invoiceId || live.cluster != cluster) {
                return
            }
            val verify = verifyOnce(
                cluster = cluster,
                signature = sig,
                merchantPubkey = merchantPubkey,
                expectedMint = expectedMint,
                minExpectedAtomic = minExpectedAtomic,
                invoiceId = current.invoiceId,
                createdAfterEpochSec = current.createdAtEpochSec,
            )

            when (verify.status) {
                VerifyReceiptStatus.PAID -> {
                    if (TapSettleStateMachine.canMarkPaid(verify, minExpectedAtomic)) {
                        finalizePaid(expectedMint, verify)
                        return
                    } else {
                        if (verify.receivedAtomic == "0" && tryExternalDevnetSolFallback()) {
                            return
                        }
                        val receivedLabel = TapSettleStateMachine.formatSettlementAmount(verify.receivedAtomic, isSol)
                        val minLabel = TapSettleStateMachine.formatSettlementAmount(minExpectedAtomic, isSol)
                        val underpaid = TapSettleStateMachine.transition(current, PaymentStage.UNDERPAID).copy(
                            verifyResult = verify,
                            settledMint = expectedMint,
                            statusMessage = "Confirmed receipt ($receivedLabel) is below minimum expected ($minLabel).",
                        )
                        merchantWatchJob?.cancel()
                        _state.update {
                            it.copy(
                                invoice = underpaid,
                                merchantAutoWatchActive = false,
                                merchantAutoWatchStatus = null,
                            )
                        }
                        if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = true)
                        return
                    }
                }
                VerifyReceiptStatus.UNDERPAID -> {
                    if (verify.receivedAtomic == "0" && tryExternalDevnetSolFallback()) {
                        return
                    }
                    val confirmedStep = if (current.stage == PaymentStage.SUBMITTED) {
                        TapSettleStateMachine.transition(current, PaymentStage.CONFIRMED)
                    } else {
                        current
                    }
                    val receivedLabel = TapSettleStateMachine.formatSettlementAmount(verify.receivedAtomic, isSol)
                    val shortfallLabel = TapSettleStateMachine.formatSettlementAmount(verify.shortfallAtomic, isSol)
                    val underpaid = TapSettleStateMachine.transition(confirmedStep, PaymentStage.UNDERPAID).copy(
                        verifyResult = verify,
                        settledMint = expectedMint,
                        explorerUrl = verify.explorerUrl.ifBlank { current.explorerUrl },
                        statusMessage = "Confirmed on-chain, but payment was underpaid (received $receivedLabel, shortfall $shortfallLabel).",
                    )
                    merchantWatchJob?.cancel()
                    _state.update {
                        it.copy(
                            invoice = underpaid,
                            merchantAutoWatchActive = false,
                            merchantAutoWatchStatus = null,
                        )
                    }
                    if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = true)
                    return
                }
                VerifyReceiptStatus.REPLAYED -> {
                    val details = buildList {
                        verify.claimedInvoiceId?.takeIf { it.isNotBlank() }?.let { add("Invoice: $it") }
                        verify.reason?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" • ")
                    val banner = if (details.isNotBlank()) {
                        "Replay Blocked: this transaction was already used for another invoice. Do not release goods. ($details)"
                    } else {
                        "Replay Blocked: this transaction was already used for another invoice. Do not release goods."
                    }
                    val failed = TapSettleStateMachine.transition(current, PaymentStage.FAILED).copy(
                        verifyResult = verify,
                        settledMint = expectedMint,
                        explorerUrl = verify.explorerUrl.ifBlank { current.explorerUrl },
                        statusMessage = banner,
                    )
                    merchantWatchJob?.cancel()
                    _state.update {
                        it.copy(
                            invoice = failed,
                            merchantAutoWatchActive = false,
                            merchantAutoWatchStatus = null,
                        )
                    }
                    if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = false)
                    return
                }
                VerifyReceiptStatus.FAILED -> {
                    val failed = TapSettleStateMachine.transition(current, PaymentStage.FAILED).copy(
                        verifyResult = verify,
                        settledMint = expectedMint,
                        explorerUrl = verify.explorerUrl.ifBlank { current.explorerUrl },
                        statusMessage = verify.reason?.takeIf { it.isNotBlank() }
                            ?: "Transaction failed on-chain (no funds transferred).",
                    )
                    merchantWatchJob?.cancel()
                    _state.update {
                        it.copy(
                            invoice = failed,
                            merchantAutoWatchActive = false,
                            merchantAutoWatchStatus = null,
                        )
                    }
                    if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = false)
                    return
                }
                VerifyReceiptStatus.PENDING -> {
                    current = current.copy(
                        verifyResult = verify,
                        explorerUrl = verify.explorerUrl.ifBlank { current.explorerUrl },
                        statusMessage = "Awaiting confirmed transaction receipt ($attempt/$MAX_VERIFY_ATTEMPTS)…",
                    )
                    _state.update { it.copy(invoice = current) }
                }
            }

            if (attempt < MAX_VERIFY_ATTEMPTS) {
                delay(VERIFY_POLL_INTERVAL_MS)
            }
        }

        _state.update { state ->
            val inv = state.invoice
            if (inv != null && inv.invoiceId == current.invoiceId && inv.stage == PaymentStage.SUBMITTED) {
                state.copy(
                    invoice = inv.copy(
                        statusMessage = "Still awaiting finality. Tap Re-verify On-Chain in a few seconds.",
                    ),
                )
            } else {
                state
            }
        }
    }

    private fun startMerchantAutoWatch(
        invoice: TapSettleInvoice,
        cluster: ClusterConfig,
        immediateFirstPoll: Boolean,
    ) {
        merchantWatchJob?.cancel()
        val merchantPubkey = invoice.effectiveMerchantPubkey
        if (merchantPubkey.isNullOrBlank()) {
            _state.update {
                it.copy(
                    merchantAutoWatchActive = false,
                    merchantAutoWatchStatus = "Auto-watch requires a Base58 address (or paste tx signature).",
                )
            }
            return
        }

        val watchedInvoiceId = invoice.invoiceId
        _state.update {
            it.copy(
                merchantAutoWatchActive = true,
                merchantAutoWatchStatus = "Listening on-chain…",
            )
        }

        merchantWatchJob = scope.launch {
            for (attempt in 1..MAX_MERCHANT_WATCH_ATTEMPTS) {
                if (attempt > 1 || !immediateFirstPoll) {
                    delay(MERCHANT_WATCH_POLL_INTERVAL_MS)
                }

                val current = _state.value.invoice
                if (current == null ||
                    current.invoiceId != watchedInvoiceId ||
                    current.cluster != cluster ||
                    wallet.cluster.value != cluster ||
                    _state.value.activeMode != TapSettleMode.MERCHANT ||
                    current.stage != PaymentStage.CREATED
                ) {
                    return@launch
                }

                val expectedMint = current.quote?.outputMint ?: cluster.usdcMint
                val minExpectedAtomic = current.expectedSettlementAtomic
                val allowSolFallback = cluster == ClusterConfig.DEVNET && expectedMint == cluster.usdcMint
                val localMinSolLamports = if (allowSolFallback) {
                    computeDevnetSolMinLamports(current.targetUsdcAtomic)
                } else {
                    null
                }
                val ignoredSigs = ignoredAlertSignaturesByInvoice[watchedInvoiceId]?.toList().orEmpty()
                val result = try {
                    api.findIncomingPayment(
                        FindPaymentRequestDto(
                            merchantPubkey = merchantPubkey,
                            expectedMint = expectedMint,
                            minExpectedAtomic = minExpectedAtomic,
                            invoiceId = watchedInvoiceId,
                            createdAfterEpochSec = current.createdAtEpochSec,
                            cluster = cluster.proxyCluster,
                            allowDevnetSolFallback = allowSolFallback,
                            minExpectedSolLamports = localMinSolLamports,
                            ignoredSignatures = ignoredSigs,
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _state.update { state ->
                        if (state.invoice?.invoiceId == watchedInvoiceId && state.invoice.cluster == cluster) {
                            state.copy(merchantAutoWatchStatus = "Listening on-chain… (retrying)")
                        } else {
                            state
                        }
                    }
                    continue
                }

                val latest = _state.value.invoice
                if (latest == null ||
                    latest.invoiceId != watchedInvoiceId ||
                    latest.cluster != cluster ||
                    wallet.cluster.value != cluster ||
                    _state.value.activeMode != TapSettleMode.MERCHANT ||
                    latest.stage != PaymentStage.CREATED
                ) {
                    return@launch
                }

                val sig = result.signature
                val receipt = result.receipt
                if (result.found && !sig.isNullOrBlank() && receipt != null) {
                    if (sig in ignoredAlertSignaturesByInvoice[watchedInvoiceId].orEmpty()) {
                        continue
                    }
                    val settledMint = result.settledMint?.takeIf { it.isNotBlank() } ?: expectedMint
                    val isSol = settledMint == SolanaPda.SOL_MINT_BASE58
                    if (isSol && cluster != ClusterConfig.DEVNET) continue
                    if (!isSol && settledMint != cluster.usdcMint) continue

                    val requiredMinAtomic = if (isSol) {
                        localMinSolLamports
                            ?: result.minExpectedAtomic?.takeIf {
                                it.toBigIntegerOrNull()?.let { v -> v > BigInteger.ZERO } == true
                            }
                            ?: continue
                    } else {
                        minExpectedAtomic
                    }

                    if (receipt.status == VerifyReceiptStatus.REPLAYED) {
                        val details = buildList {
                            receipt.claimedInvoiceId?.takeIf { it.isNotBlank() }?.let { add("Invoice: $it") }
                            receipt.reason?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }.joinToString(" • ")
                        val banner = if (details.isNotBlank()) {
                            "Replay Blocked: this transaction was already used for another invoice. Do not release goods. ($details)"
                        } else {
                            "Replay Blocked: this transaction was already used for another invoice. Do not release goods."
                        }
                        val submitted = TapSettleStateMachine.transition(latest, PaymentStage.SUBMITTED).copy(
                            signature = sig,
                            settledMint = settledMint,
                            explorerUrl = receipt.explorerUrl.ifBlank { cluster.explorerTxUrl(sig) },
                        )
                        val failed = TapSettleStateMachine.transition(submitted, PaymentStage.FAILED).copy(
                            verifyResult = receipt,
                            statusMessage = banner,
                        )
                        NdefInvoiceStore.clear()
                        _state.update {
                            it.copy(
                                invoice = failed,
                                nfcBroadcastActive = false,
                                merchantAutoWatchActive = false,
                                merchantAutoWatchStatus = null,
                            )
                        }
                        if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = false)
                        return@launch
                    }

                    if (TapSettleStateMachine.canMarkPaid(receipt, requiredMinAtomic)) {
                        val submitted = TapSettleStateMachine.transition(latest, PaymentStage.SUBMITTED).copy(
                            signature = sig,
                            settledMint = settledMint,
                            explorerUrl = receipt.explorerUrl.ifBlank { cluster.explorerTxUrl(sig) },
                        )
                        val confirmed = TapSettleStateMachine.transition(submitted, PaymentStage.CONFIRMED)
                        val paid = TapSettleStateMachine.transition(confirmed, PaymentStage.PAID).copy(
                            verifyResult = receipt,
                            settledMint = settledMint,
                            explorerUrl = receipt.explorerUrl.ifBlank { cluster.explorerTxUrl(sig) },
                            statusMessage = buildPaidMessage(settledMint, receipt.receivedAtomic),
                        )
                        NdefInvoiceStore.clear()
                        _state.update {
                            it.copy(
                                invoice = paid,
                                nfcBroadcastActive = false,
                                merchantAutoWatchActive = false,
                                merchantAutoWatchStatus = "Payment detected & verified on-chain",
                            )
                        }
                        persistPaidInvoice(
                            paid = paid,
                            cluster = cluster,
                            expectedMint = settledMint,
                            receivedAtomic = receipt.receivedAtomic,
                            slot = receipt.slot,
                        )
                        announcePaidSoundbox(paid, settledMint, receipt.receivedAtomic)
                        return@launch
                    } else if (receipt.status == VerifyReceiptStatus.UNDERPAID) {
                        val receivedLabel = TapSettleStateMachine.formatSettlementAmount(receipt.receivedAtomic, isSol)
                        val shortfallLabel = TapSettleStateMachine.formatSettlementAmount(receipt.shortfallAtomic, isSol)
                        val submitted = TapSettleStateMachine.transition(latest, PaymentStage.SUBMITTED).copy(
                            signature = sig,
                            settledMint = settledMint,
                            explorerUrl = receipt.explorerUrl.ifBlank { cluster.explorerTxUrl(sig) },
                        )
                        val confirmed = TapSettleStateMachine.transition(submitted, PaymentStage.CONFIRMED)
                        val underpaid = TapSettleStateMachine.transition(confirmed, PaymentStage.UNDERPAID).copy(
                            verifyResult = receipt,
                            settledMint = settledMint,
                            statusMessage = "Customer payment confirmed on-chain but underpaid (received $receivedLabel, shortfall $shortfallLabel).",
                        )
                        NdefInvoiceStore.clear()
                        _state.update {
                            it.copy(
                                invoice = underpaid,
                                nfcBroadcastActive = false,
                                merchantAutoWatchActive = false,
                                merchantAutoWatchStatus = "Underpayment detected on-chain",
                            )
                        }
                        if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = true)
                        return@launch
                    } else if (receipt.status == VerifyReceiptStatus.FAILED) {
                        val submitted = TapSettleStateMachine.transition(latest, PaymentStage.SUBMITTED).copy(
                            signature = sig,
                            settledMint = settledMint,
                            explorerUrl = receipt.explorerUrl.ifBlank { cluster.explorerTxUrl(sig) },
                        )
                        val failed = TapSettleStateMachine.transition(submitted, PaymentStage.FAILED).copy(
                            verifyResult = receipt,
                            settledMint = settledMint,
                            statusMessage = receipt.reason?.takeIf { it.isNotBlank() }
                                ?: "Customer transaction failed on-chain (no funds received).",
                        )
                        NdefInvoiceStore.clear()
                        _state.update {
                            it.copy(
                                invoice = failed,
                                nfcBroadcastActive = false,
                                merchantAutoWatchActive = false,
                                merchantAutoWatchStatus = "Failed payment detected on-chain",
                            )
                        }
                        if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = false)
                        return@launch
                    }
                } else {
                    _state.update { state ->
                        if (state.invoice?.invoiceId == watchedInvoiceId &&
                            state.invoice.cluster == cluster &&
                            state.merchantAutoWatchActive
                        ) {
                            state.copy(merchantAutoWatchStatus = "Listening on-chain…")
                        } else {
                            state
                        }
                    }
                }
            }

            _state.update { state ->
                if (state.invoice?.invoiceId == watchedInvoiceId && state.invoice.cluster == cluster) {
                    state.copy(
                        merchantAutoWatchActive = false,
                        merchantAutoWatchStatus = "Auto-watch paused after timeout — tap Resume",
                    )
                } else {
                    state
                }
            }
        }
    }

    private fun announcePaidSoundbox(
        paid: TapSettleInvoice,
        expectedMint: String,
        receivedAtomic: String,
    ) {
        if (!_state.value.soundboxEnabled) return
        val receivedStr = if (expectedMint == SolanaPda.SOL_MINT_BASE58) {
            "+${TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, 9)} SOL"
        } else {
            "+${TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, TapSettleStateMachine.USDC_DECIMALS)} USDC"
        }
        soundbox?.announcePaid(
            fiatDisplay = paid.fiatDisplay,
            receivedDisplay = receivedStr,
            merchantLabel = paid.merchantLabel,
            itemNote = paid.itemNote,
        )
    }

    private suspend fun verifyOnce(
        cluster: ClusterConfig,
        signature: String,
        merchantPubkey: String,
        expectedMint: String,
        minExpectedAtomic: String,
        invoiceId: String? = null,
        createdAfterEpochSec: Long? = null,
    ): VerifyReceiptResponseDto {
        return try {
            api.verifyReceipt(
                VerifyReceiptRequestDto(
                    signature = signature,
                    merchantPubkey = merchantPubkey,
                    expectedMint = expectedMint,
                    minExpectedAtomic = minExpectedAtomic,
                    cluster = cluster.proxyCluster,
                    invoiceId = invoiceId,
                    createdAfterEpochSec = createdAfterEpochSec,
                ),
            )
        } catch (e: SolVeltApiException) {
            if (cluster == ClusterConfig.DEVNET && e.statusCode == 502) {
                SolanaRpc(cluster.rpcUrl).verifyTransactionReceiptDirect(
                    signature = signature,
                    merchantPubkey = merchantPubkey,
                    expectedMint = expectedMint,
                    minExpectedAtomic = minExpectedAtomic,
                    cluster = cluster,
                )
            } else {
                throw e
            }
        }
    }

    private fun buildPaidMessage(expectedMint: String, receivedAtomic: String): String {
        return if (expectedMint == SolanaPda.SOL_MINT_BASE58) {
            val sol = TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, 9)
            "Verified on-chain: merchant received +$sol SOL (Devnet Sandbox)."
        } else {
            val usdc = TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, TapSettleStateMachine.USDC_DECIMALS)
            "Verified on-chain: merchant received +$usdc USDC."
        }
    }

    private fun persistPaidInvoice(
        paid: TapSettleInvoice,
        cluster: ClusterConfig,
        expectedMint: String,
        receivedAtomic: String,
        slot: Long?,
    ) {
        val store = receiptStore ?: return
        val merchantPubkey = paid.effectiveMerchantPubkey ?: paid.merchantInput
        val isSol = expectedMint == SolanaPda.SOL_MINT_BASE58
        val formattedReceived = if (isSol) {
            "+${TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, 9)} SOL"
        } else {
            "+${TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, TapSettleStateMachine.USDC_DECIMALS)} USDC"
        }
        val usdcEquiv = if (isSol) {
            paid.targetUsdcDisplay.toDoubleOrNull() ?: 0.0
        } else {
            TapSettleStateMachine.formatRawTokenAmount(receivedAtomic, TapSettleStateMachine.USDC_DECIMALS)
                .toDoubleOrNull()
                ?: (paid.targetUsdcDisplay.toDoubleOrNull() ?: 0.0)
        }
        val record = VerifiedReceiptRecord(
            invoiceId = paid.invoiceId,
            cluster = cluster.proxyCluster,
            fiatDisplay = paid.fiatDisplay.orEmpty(),
            subtotalFiatDisplay = paid.subtotalFiatDisplay.orEmpty(),
            taxLabel = paid.taxLabel,
            taxRateBps = paid.taxRateBps,
            taxFiatDisplay = paid.taxFiatDisplay.orEmpty(),
            receivedDisplay = formattedReceived,
            receivedUsdcEquivalent = usdcEquiv,
            settlementSymbol = if (isSol) "SOL" else "USDC",
            receivedAtomic = receivedAtomic,
            merchantLabel = paid.merchantLabel,
            merchantPubkey = merchantPubkey,
            signature = paid.signature.orEmpty(),
            explorerUrl = paid.explorerUrl ?: cluster.explorerTxUrl(paid.signature.orEmpty()),
            slot = slot,
            tipPercent = paid.tipPercent,
            splitCount = paid.splitCount,
            itemNote = paid.itemNote,
            verifiedAtEpochMs = System.currentTimeMillis(),
            merchantProfile = paid.merchantProfile,
        )
        store.recordVerifiedPayment(record)
        refreshReceiptSummaryFromStore(store)

        val token = accountState?.value?.authToken?.takeIf { it.isNotBlank() }
        if (token != null && record.signature.isNotBlank()) {
            scope.launch {
                runCatching { api.saveCloudReceipt(token, record.toCloudReceiptDto()) }
            }
        }
    }

    private fun syncCloudReceipts(token: String) {
        val store = receiptStore ?: return
        cloudSyncJob?.cancel()
        cloudSyncJob = scope.launch {
            _state.update { it.copy(cloudReceiptsSyncing = true) }
            try {
                val res = api.fetchCloudReceipts(token)
                val remoteRecords = res.receipts.map { it.toVerifiedReceiptRecord() }
                store.mergeRemoteReceipts(remoteRecords)
                refreshReceiptSummaryFromStore(store)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Cloud sync is best-effort; keep local ledger intact when offline.
            } finally {
                _state.update { it.copy(cloudReceiptsSyncing = false) }
            }
        }
    }

    private fun refreshReceiptSummaryFromStore(store: TapSettleReceiptStore) {
        val summary = store.todayVerifiedSummary()
        _state.update {
            it.copy(
                receiptHistory = store.records.value,
                todayVerifiedCount = summary.count,
                todayVerifiedUsdcTotal = summary.totalUsdcEquivalent,
            )
        }
    }

    private fun VerifiedReceiptRecord.toCloudReceiptDto(): CloudReceiptDto = CloudReceiptDto(
        invoiceId = invoiceId,
        cluster = cluster,
        fiatDisplay = fiatDisplay,
        subtotalFiatDisplay = subtotalFiatDisplay,
        taxLabel = taxLabel,
        taxRateBps = taxRateBps,
        taxFiatDisplay = taxFiatDisplay,
        receivedDisplay = receivedDisplay,
        receivedUsdcEquivalent = receivedUsdcEquivalent,
        settlementSymbol = settlementSymbol,
        receivedAtomic = receivedAtomic,
        merchantLabel = merchantLabel,
        merchantPubkey = merchantPubkey,
        signature = signature,
        explorerUrl = explorerUrl,
        slot = slot,
        tipPercent = tipPercent,
        splitCount = splitCount,
        itemNote = itemNote,
        verifiedAtEpochMs = verifiedAtEpochMs,
    )

    private fun CloudReceiptDto.toVerifiedReceiptRecord(): VerifiedReceiptRecord {
        val clusterCfg = if (cluster.startsWith("mainnet", ignoreCase = true)) {
            ClusterConfig.MAINNET
        } else {
            ClusterConfig.DEVNET
        }
        return VerifiedReceiptRecord(
            invoiceId = invoiceId,
            cluster = cluster,
            fiatDisplay = fiatDisplay,
            subtotalFiatDisplay = subtotalFiatDisplay,
            taxLabel = taxLabel,
            taxRateBps = taxRateBps,
            taxFiatDisplay = taxFiatDisplay,
            receivedDisplay = receivedDisplay,
            receivedUsdcEquivalent = receivedUsdcEquivalent,
            settlementSymbol = settlementSymbol,
            receivedAtomic = receivedAtomic,
            merchantLabel = merchantLabel,
            merchantPubkey = merchantPubkey,
            signature = signature,
            explorerUrl = explorerUrl.ifBlank { clusterCfg.explorerTxUrl(signature) },
            slot = slot,
            tipPercent = tipPercent,
            splitCount = splitCount,
            itemNote = itemNote,
            verifiedAtEpochMs = verifiedAtEpochMs,
            merchantProfile = null,
        )
    }

    // -------------------------------------------------------------------------
    // Shift-Close Treasury Auto-Sweep (CoinGecko RWA Whitelist + Jupiter V2)
    // -------------------------------------------------------------------------

    fun openTreasurySweep(cluster: ClusterConfig, connectedPubkey: String?) {
        val cur = _state.value
        val pct = cur.treasurySweep.selectedPercent.takeIf { it > 0 } ?: 30
        val defaultInput = computeSweepUsdcInput(pct, cur.todayVerifiedUsdcTotal)
        val vaultAddr = resolveVaultRecipient(connectedPubkey)

        _state.update { state ->
            state.copy(
                treasurySweep = state.treasurySweep.copy(
                    visible = true,
                    loadingAssets = true,
                    selectedPercent = pct,
                    amountUsdcInput = defaultInput,
                    quote = null,
                    signature = null,
                    explorerUrl = null,
                    statusMessage = null,
                    errorMessage = null,
                    vaultRecipientDisplay = shortenBase58(vaultAddr),
                ),
            )
        }

        sweepJob?.cancel()
        sweepJob = scope.launch {
            val loadedAssets = runCatching { api.fetchSolanaRwaMarkets().items }.getOrDefault(emptyList())
                .map { item ->
                    val defaultDecimals = if (item.issuerName.contains("xStocks", ignoreCase = true) ||
                        item.issuerName.contains("Backed", ignoreCase = true) ||
                        item.issuerName.contains("Ondo", ignoreCase = true)
                    ) {
                        8
                    } else {
                        6
                    }
                    TreasurySweepAsset(
                        mint = item.mint,
                        symbol = item.symbol,
                        name = item.name,
                        issuerName = item.issuerName.ifBlank { "Verified RWA" },
                        isRwa = true,
                        decimals = defaultDecimals,
                        priceUsd = item.priceUsd,
                        priceChange24hPct = item.priceChange24hPct,
                    )
                }
                .toMutableList()

            val solUsd = _state.value.rates?.solRates?.get(FiatCurrency.USD)
            if (loadedAssets.none { it.mint == SolanaPda.SOL_MINT_BASE58 }) {
                loadedAssets.add(
                    TreasurySweepAsset(
                        mint = SolanaPda.SOL_MINT_BASE58,
                        symbol = "SOL",
                        name = "Solana",
                        issuerName = "Native Gas & Ecosystem",
                        isRwa = false,
                        decimals = 9,
                        priceUsd = solUsd,
                    ),
                )
            }

            val currentSelected = _state.value.treasurySweep.selectedMint
            val chosenMint = if (loadedAssets.any { it.mint == currentSelected }) {
                currentSelected
            } else {
                loadedAssets.firstOrNull()?.mint ?: SolanaPda.SOL_MINT_BASE58
            }

            _state.update { state ->
                state.copy(
                    treasurySweep = state.treasurySweep.copy(
                        loadingAssets = false,
                        assets = loadedAssets,
                        selectedMint = chosenMint,
                    ),
                )
            }
            requestTreasurySweepQuoteInternal(cluster, connectedPubkey)
        }
    }

    fun dismissTreasurySweep() {
        sweepJob?.cancel()
        _state.update { state ->
            state.copy(treasurySweep = state.treasurySweep.copy(visible = false, isBusy = false, busyLabel = null))
        }
    }

    fun selectSweepAsset(mint: String, cluster: ClusterConfig, connectedPubkey: String?) {
        _state.update { state ->
            state.copy(
                treasurySweep = state.treasurySweep.copy(
                    selectedMint = mint,
                    quote = null,
                    signature = null,
                    explorerUrl = null,
                    statusMessage = null,
                    errorMessage = null,
                ),
            )
        }
        sweepJob?.cancel()
        sweepJob = scope.launch { requestTreasurySweepQuoteInternal(cluster, connectedPubkey) }
    }

    fun selectSweepPercent(percent: Int, cluster: ClusterConfig, connectedPubkey: String?) {
        val safePct = percent.coerceIn(1, 100)
        val input = computeSweepUsdcInput(safePct, _state.value.todayVerifiedUsdcTotal)
        _state.update { state ->
            state.copy(
                treasurySweep = state.treasurySweep.copy(
                    selectedPercent = safePct,
                    amountUsdcInput = input,
                    quote = null,
                    signature = null,
                    explorerUrl = null,
                    statusMessage = null,
                    errorMessage = null,
                ),
            )
        }
        sweepJob?.cancel()
        sweepJob = scope.launch { requestTreasurySweepQuoteInternal(cluster, connectedPubkey) }
    }

    fun updateSweepAmountUsdc(raw: String) {
        val filtered = buildString {
            var dotSeen = false
            raw.trim().forEach { ch ->
                if (ch.isDigit()) append(ch)
                else if (ch == '.' && !dotSeen) {
                    dotSeen = true
                    append(ch)
                }
            }
        }
        _state.update { state ->
            state.copy(
                treasurySweep = state.treasurySweep.copy(
                    amountUsdcInput = filtered,
                    quote = null,
                    errorMessage = null,
                ),
            )
        }
    }

    fun requestTreasurySweepQuote(cluster: ClusterConfig, connectedPubkey: String?) {
        sweepJob?.cancel()
        sweepJob = scope.launch { requestTreasurySweepQuoteInternal(cluster, connectedPubkey) }
    }

    fun executeMainnetTreasurySweep(host: ComponentActivity, cluster: ClusterConfig, connectedPubkey: String?) {
        if (cluster != ClusterConfig.MAINNET) {
            _state.update { state ->
                state.copy(
                    treasurySweep = state.treasurySweep.copy(
                        errorMessage = "Switch cluster to Mainnet Beta for live Jupiter V2 RWA swaps.",
                    ),
                )
            }
            return
        }
        val pubkey = connectedPubkey ?: run {
            _state.update { state ->
                state.copy(treasurySweep = state.treasurySweep.copy(errorMessage = "Connect your wallet first."))
            }
            return
        }

        sweepJob?.cancel()
        sweepJob = host.lifecycleScope.launch {
            _state.update { state ->
                state.copy(
                    treasurySweep = state.treasurySweep.copy(
                        isBusy = true,
                        busyLabel = "Locking Jupiter V2 RWA quote…",
                        errorMessage = null,
                        statusMessage = null,
                    ),
                )
            }
            try {
                val usdcAtomic = parseUsdcInputToAtomic(_state.value.treasurySweep.amountUsdcInput)
                    ?: throw IllegalStateException("Enter a valid USDC amount (at least 0.01 USDC).")
                val outputMint = _state.value.treasurySweep.selectedMint
                if (outputMint.isBlank()) throw IllegalStateException("Select a destination RWA asset.")
                val sweepId = "SWEEP-${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"
                val sweepCreatedAtEpochSec = System.currentTimeMillis() / 1000L

                val quote = api.requestQuickBuyQuote(
                    QuickBuyQuoteRequestDto(
                        inputMint = ClusterConfig.MAINNET.usdcMint,
                        outputMint = outputMint,
                        inAmountAtomic = usdcAtomic,
                        taker = pubkey,
                        slippageBps = 100,
                    ),
                )
                _state.update { state ->
                    state.copy(treasurySweep = state.treasurySweep.copy(quote = quote, busyLabel = "Waiting for wallet signature…"))
                }

                val unsignedB64 = quote.unsignedTxBase64?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException(
                        "Jupiter V2 (${quote.router ?: "router"}) returned no executable swap transaction. Ensure Mainnet USDC + SOL balance.",
                    )
                val unsignedBytes = Base64.getDecoder().decode(unsignedB64)
                val signedBytes = wallet.signTransaction(host, unsignedBytes).getOrElse { err ->
                    val code = (err as? SeekerConnectException)?.code?.name
                    _state.update { state ->
                        state.copy(
                            treasurySweep = state.treasurySweep.copy(
                                isBusy = false,
                                busyLabel = null,
                                errorMessage = if (code == "CANCELLED") null else (err.message ?: "Wallet signing failed."),
                            ),
                        )
                    }
                    return@launch
                }

                _state.update { state ->
                    state.copy(treasurySweep = state.treasurySweep.copy(busyLabel = "Submitting RWA sweep…"))
                }
                val signedB64 = Base64.getEncoder().encodeToString(signedBytes)
                val exec = api.executePosPayment(
                    PosExecuteRequestDto(
                        signedTxBase64 = signedB64,
                        requestId = quote.requestId,
                        routeMode = RouteMode.JUP_V2_EXACT_IN,
                        cluster = ClusterConfig.MAINNET.proxyCluster,
                        lastValidBlockHeight = quote.lastValidBlockHeight,
                    ),
                )
                _state.update { state ->
                    state.copy(treasurySweep = state.treasurySweep.copy(busyLabel = "Verifying on-chain balance delta…"))
                }

                val asset = _state.value.treasurySweep.assets.firstOrNull { it.mint == outputMint }
                val isSolOutput = outputMint == SolanaPda.SOL_MINT_BASE58
                val outDecimals = asset?.decimals ?: if (isSolOutput) 9 else 6
                val outSymbol = asset?.symbol?.ifBlank { null } ?: if (isSolOutput) "SOL" else outputMint.take(4)

                var verifiedDelta: String? = null
                var verifiedSlot: Long? = null
                var verificationNote = ""
                for (attempt in 1..10) {
                    val verify = verifyOnce(
                        cluster = ClusterConfig.MAINNET,
                        signature = exec.signature,
                        merchantPubkey = pubkey,
                        expectedMint = outputMint,
                        minExpectedAtomic = quote.minOutAtomic,
                        invoiceId = sweepId,
                        createdAfterEpochSec = sweepCreatedAtEpochSec,
                    )
                    if (verify.status == VerifyReceiptStatus.PAID &&
                        TapSettleStateMachine.canMarkPaid(verify, quote.minOutAtomic)
                    ) {
                        verifiedDelta = verify.receivedAtomic
                        verifiedSlot = verify.slot
                        break
                    } else if (verify.status == VerifyReceiptStatus.UNDERPAID && isSolOutput) {
                        // Self-swaps deduct Solana tx/priority fee from postBalances on native SOL output.
                        val received = verify.receivedAtomic.toBigIntegerOrNull()
                        val minOut = quote.minOutAtomic.toBigIntegerOrNull()
                        if (received != null &&
                            minOut != null &&
                            received > BigInteger.ZERO &&
                            (minOut - received) <= BigInteger.valueOf(5_000_000L)
                        ) {
                            verifiedDelta = verify.receivedAtomic
                            verifiedSlot = verify.slot
                            verificationNote = "Net of Solana network fee"
                            break
                        }
                        throw IllegalStateException(
                            "Treasury sweep verification reported underpaid balance delta (${verify.receivedAtomic} < ${quote.minOutAtomic}).",
                        )
                    } else if (verify.status == VerifyReceiptStatus.PAID ||
                        verify.status == VerifyReceiptStatus.UNDERPAID
                    ) {
                        throw IllegalStateException(
                            "Treasury sweep verification reported underpaid balance delta (${verify.receivedAtomic} < ${quote.minOutAtomic}).",
                        )
                    } else if (verify.status == VerifyReceiptStatus.REPLAYED) {
                        val details = listOfNotNull(
                            verify.claimedInvoiceId?.takeIf { it.isNotBlank() }?.let { "Invoice: $it" },
                            verify.reason?.takeIf { it.isNotBlank() },
                        ).joinToString(" • ")
                        val suffix = if (details.isNotBlank()) " ($details)" else ""
                        if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = false)
                        throw IllegalStateException(
                            "Replay Blocked: this transaction was already used for another invoice. Do not release goods.$suffix",
                        )
                    } else if (verify.status == VerifyReceiptStatus.FAILED) {
                        throw IllegalStateException("Treasury sweep failed on-chain (meta.err != null).")
                    }
                    if (attempt < 10) delay(1_600L)
                }

                val explorerUrl = exec.explorerUrl.ifBlank { ClusterConfig.MAINNET.explorerTxUrl(exec.signature) }
                val minOutStr = TapSettleStateMachine.formatRawTokenAmount(quote.minOutAtomic, outDecimals)
                val statusMsg = if (verifiedDelta != null) {
                    val verifiedOutStr = TapSettleStateMachine.formatRawTokenAmount(verifiedDelta, outDecimals)
                    val inUsdcStr = TapSettleStateMachine.formatRawTokenAmount(usdcAtomic, TapSettleStateMachine.USDC_DECIMALS)
                    persistVerifiedSweep(
                        VerifiedTreasurySweepRecord(
                            sweepId = sweepId,
                            cluster = ClusterConfig.MAINNET.proxyCluster,
                            provider = "Jupiter V2 (${quote.router?.ifBlank { "metis" } ?: "metis"})",
                            providerFeeBps = 0,
                            inputMint = ClusterConfig.MAINNET.usdcMint,
                            inputDisplay = "$inUsdcStr USDC",
                            inputAtomic = usdcAtomic,
                            outputSymbol = outSymbol,
                            outputMint = outputMint,
                            minExpectedOutDisplay = "$minOutStr $outSymbol",
                            verifiedReceivedDisplay = "+$verifiedOutStr $outSymbol",
                            verifiedReceivedAtomic = verifiedDelta,
                            recipientPubkey = pubkey,
                            signature = exec.signature,
                            explorerUrl = explorerUrl,
                            slot = verifiedSlot,
                            verifiedAtEpochMs = System.currentTimeMillis(),
                            note = verificationNote,
                        ),
                    )
                    "Verified treasury sweep: +$verifiedOutStr $outSymbol received on-chain via Jupiter V2."
                } else {
                    "Treasury sweep submitted (min $minOutStr $outSymbol via Jupiter V2) — awaiting on-chain finality."
                }
                _state.update { state ->
                    state.copy(
                        treasurySweep = state.treasurySweep.copy(
                            isBusy = false,
                            busyLabel = null,
                            signature = exec.signature,
                            explorerUrl = explorerUrl,
                            statusMessage = statusMsg,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { state ->
                    state.copy(
                        treasurySweep = state.treasurySweep.copy(
                            isBusy = false,
                            busyLabel = null,
                            errorMessage = e.message ?: "Treasury sweep failed.",
                        ),
                    )
                }
            }
        }
    }

    fun executeDevnetVaultSweep(host: ComponentActivity, cluster: ClusterConfig, connectedPubkey: String?) {
        if (cluster != ClusterConfig.DEVNET) return
        val pubkey = connectedPubkey ?: run {
            _state.update { state ->
                state.copy(treasurySweep = state.treasurySweep.copy(errorMessage = "Connect your wallet first."))
            }
            return
        }

        sweepJob?.cancel()
        sweepJob = host.lifecycleScope.launch {
            _state.update { state ->
                state.copy(
                    treasurySweep = state.treasurySweep.copy(
                        isBusy = true,
                        busyLabel = "Preparing Devnet Vault USDC transfer…",
                        errorMessage = null,
                        statusMessage = null,
                    ),
                )
            }
            try {
                val usdcAtomic = parseUsdcInputToAtomic(_state.value.treasurySweep.amountUsdcInput)
                    ?: throw IllegalStateException("Enter a valid USDC amount (at least 0.01 USDC).")
                val vaultAddr = resolveVaultRecipient(pubkey)
                val sweepInvoiceId = "SWEEP-${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"
                val sweepCreatedAtEpochSec = System.currentTimeMillis() / 1000L

                val quote = try {
                    api.requestPosQuote(
                        PosQuoteRequestDto(
                            invoiceId = sweepInvoiceId,
                            taker = pubkey,
                            merchantInput = vaultAddr,
                            targetUsdcAtomic = usdcAtomic,
                            inputMint = ClusterConfig.DEVNET.usdcMint,
                            slippageBps = 50,
                            cluster = ClusterConfig.DEVNET.proxyCluster,
                        ),
                    )
                } catch (e: SolVeltApiException) {
                    if (e.statusCode == 502 && SolanaPda.isValidSolanaAddress(vaultAddr)) {
                        val blockhash = SolanaRpc(ClusterConfig.DEVNET.rpcUrl).getLatestBlockhash()
                        val unsignedBytes = SplTokenTransferTx.buildUsdcTransfer(
                            payerBase58 = pubkey,
                            merchantBase58 = vaultAddr,
                            usdcMintBase58 = ClusterConfig.DEVNET.usdcMint,
                            amountRaw = usdcAtomic.toLong(),
                            recentBlockhashBase58 = blockhash,
                        )
                        PosQuoteResponseDto(
                            invoiceId = sweepInvoiceId,
                            cluster = "devnet",
                            routeMode = RouteMode.USDC_DIRECT,
                            taker = pubkey,
                            merchantInput = vaultAddr,
                            merchantPubkey = vaultAddr,
                            inputMint = ClusterConfig.DEVNET.usdcMint,
                            outputMint = ClusterConfig.DEVNET.usdcMint,
                            inAmountAtomic = usdcAtomic,
                            expectedUsdcAtomic = usdcAtomic,
                            minGuaranteedUsdcAtomic = usdcAtomic,
                            unsignedTxBase64 = Base64.getEncoder().encodeToString(unsignedBytes),
                        )
                    } else {
                        throw e
                    }
                }

                val unsignedB64 = quote.unsignedTxBase64?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Missing unsigned sweep transaction bytes.")
                _state.update { state ->
                    state.copy(treasurySweep = state.treasurySweep.copy(busyLabel = "Waiting for wallet signature…"))
                }
                val signedBytes = wallet.signTransaction(host, Base64.getDecoder().decode(unsignedB64)).getOrElse { err ->
                    val code = (err as? SeekerConnectException)?.code?.name
                    _state.update { state ->
                        state.copy(
                            treasurySweep = state.treasurySweep.copy(
                                isBusy = false,
                                busyLabel = null,
                                errorMessage = if (code == "CANCELLED") null else (err.message ?: "Wallet signing failed."),
                            ),
                        )
                    }
                    return@launch
                }

                _state.update { state ->
                    state.copy(treasurySweep = state.treasurySweep.copy(busyLabel = "Broadcasting & verifying Vault sweep…"))
                }
                val signedB64 = Base64.getEncoder().encodeToString(signedBytes)
                val exec = try {
                    api.executePosPayment(
                        PosExecuteRequestDto(
                            signedTxBase64 = signedB64,
                            requestId = quote.requestId,
                            routeMode = RouteMode.USDC_DIRECT,
                            cluster = ClusterConfig.DEVNET.proxyCluster,
                            lastValidBlockHeight = quote.lastValidBlockHeight,
                        ),
                    )
                } catch (e: SolVeltApiException) {
                    if (e.statusCode == 502) {
                        val sig = SolanaRpc(ClusterConfig.DEVNET.rpcUrl).sendTransaction(signedBytes)
                        PosExecuteResponseDto(
                            signature = sig,
                            explorerUrl = ClusterConfig.DEVNET.explorerTxUrl(sig),
                            routeMode = RouteMode.USDC_DIRECT,
                            cluster = "devnet",
                        )
                    } else {
                        throw e
                    }
                }

                var verifiedDelta: String? = null
                var verifiedSlot: Long? = null
                for (attempt in 1..10) {
                    val verify = verifyOnce(
                        cluster = ClusterConfig.DEVNET,
                        signature = exec.signature,
                        merchantPubkey = quote.merchantPubkey,
                        expectedMint = ClusterConfig.DEVNET.usdcMint,
                        minExpectedAtomic = usdcAtomic,
                        invoiceId = sweepInvoiceId,
                        createdAfterEpochSec = sweepCreatedAtEpochSec,
                    )
                    if (verify.status == VerifyReceiptStatus.PAID &&
                        TapSettleStateMachine.canMarkPaid(verify, usdcAtomic)
                    ) {
                        verifiedDelta = verify.receivedAtomic
                        verifiedSlot = verify.slot
                        break
                    } else if (verify.status == VerifyReceiptStatus.PAID) {
                        throw IllegalStateException(
                            "Vault sweep verification reported underpaid balance delta (${verify.receivedAtomic} < $usdcAtomic).",
                        )
                    } else if (verify.status == VerifyReceiptStatus.REPLAYED) {
                        val details = listOfNotNull(
                            verify.claimedInvoiceId?.takeIf { it.isNotBlank() }?.let { "Invoice: $it" },
                            verify.reason?.takeIf { it.isNotBlank() },
                        ).joinToString(" • ")
                        val suffix = if (details.isNotBlank()) " ($details)" else ""
                        if (_state.value.soundboxEnabled) soundbox?.announceAlert(isUnderpaid = false)
                        throw IllegalStateException(
                            "Replay Blocked: this transaction was already used for another invoice. Do not release goods.$suffix",
                        )
                    } else if (verify.status == VerifyReceiptStatus.FAILED || verify.status == VerifyReceiptStatus.UNDERPAID) {
                        throw IllegalStateException("Vault sweep verification reported ${verify.status.name}.")
                    }
                    if (attempt < 10) delay(1_600L)
                }

                val explorerUrl = exec.explorerUrl.ifBlank { ClusterConfig.DEVNET.explorerTxUrl(exec.signature) }
                val statusMsg = if (verifiedDelta != null) {
                    val usdcStr = TapSettleStateMachine.formatRawTokenAmount(
                        verifiedDelta,
                        TapSettleStateMachine.USDC_DECIMALS,
                    )
                    val inUsdcStr = TapSettleStateMachine.formatRawTokenAmount(
                        usdcAtomic,
                        TapSettleStateMachine.USDC_DECIMALS,
                    )
                    persistVerifiedSweep(
                        VerifiedTreasurySweepRecord(
                            sweepId = sweepInvoiceId,
                            cluster = ClusterConfig.DEVNET.proxyCluster,
                            provider = "Direct SPL USDC",
                            providerFeeBps = 0,
                            inputMint = ClusterConfig.DEVNET.usdcMint,
                            inputDisplay = "$inUsdcStr USDC",
                            inputAtomic = usdcAtomic,
                            outputSymbol = "USDC",
                            outputMint = ClusterConfig.DEVNET.usdcMint,
                            minExpectedOutDisplay = "$inUsdcStr USDC",
                            verifiedReceivedDisplay = "+$usdcStr USDC",
                            verifiedReceivedAtomic = verifiedDelta,
                            recipientPubkey = quote.merchantPubkey,
                            signature = exec.signature,
                            explorerUrl = explorerUrl,
                            slot = verifiedSlot,
                            verifiedAtEpochMs = System.currentTimeMillis(),
                            note = "Devnet Vault transfer",
                        ),
                    )
                    "Verified Devnet Vault sweep: +$usdcStr USDC transferred on-chain."
                } else {
                    "Devnet Vault sweep submitted — awaiting on-chain finality. Inspect on Solana Explorer to confirm."
                }
                _state.update { state ->
                    state.copy(
                        treasurySweep = state.treasurySweep.copy(
                            isBusy = false,
                            busyLabel = null,
                            signature = exec.signature,
                            explorerUrl = explorerUrl,
                            statusMessage = statusMsg,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { state ->
                    state.copy(
                        treasurySweep = state.treasurySweep.copy(
                            isBusy = false,
                            busyLabel = null,
                            errorMessage = e.message ?: "Devnet Vault sweep failed.",
                        ),
                    )
                }
            }
        }
    }

    private fun persistVerifiedSweep(record: VerifiedTreasurySweepRecord) {
        val store = receiptStore
        if (store != null) {
            store.recordVerifiedSweep(record)
            _state.update { it.copy(sweepHistory = store.sweeps.value) }
        } else {
            _state.update { state ->
                val filtered = state.sweepHistory.filterNot { it.signature == record.signature }
                state.copy(sweepHistory = listOf(record) + filtered)
            }
        }
    }

    private suspend fun requestTreasurySweepQuoteInternal(
        cluster: ClusterConfig,
        connectedPubkey: String?,
    ) {
        val snap = _state.value.treasurySweep
        val outputMint = snap.selectedMint.takeIf { it.isNotBlank() } ?: return
        val usdcAtomic = parseUsdcInputToAtomic(snap.amountUsdcInput) ?: run {
            _state.update { state ->
                state.copy(treasurySweep = state.treasurySweep.copy(errorMessage = "Enter >= 0.01 USDC to quote."))
            }
            return
        }

        _state.update { state ->
            state.copy(
                treasurySweep = state.treasurySweep.copy(
                    isBusy = true,
                    busyLabel = "Quoting Jupiter V2 RWA route…",
                    errorMessage = null,
                ),
            )
        }
        try {
            // Ensure accurate decimals from CoinGecko /onchain for non-SOL RWA destinations.
            val currentAsset = _state.value.treasurySweep.assets.firstOrNull { it.mint == outputMint }
            if (currentAsset != null && currentAsset.mint != SolanaPda.SOL_MINT_BASE58) {
                val liveDecimals = runCatching { api.fetchTokenXray(outputMint).token.decimals }.getOrNull()
                if (liveDecimals != null && liveDecimals != currentAsset.decimals) {
                    _state.update { state ->
                        state.copy(
                            treasurySweep = state.treasurySweep.copy(
                                assets = state.treasurySweep.assets.map { a ->
                                    if (a.mint == outputMint) a.copy(decimals = liveDecimals) else a
                                },
                            ),
                        )
                    }
                }
            }

            val quote = api.requestQuickBuyQuote(
                QuickBuyQuoteRequestDto(
                    inputMint = ClusterConfig.MAINNET.usdcMint,
                    outputMint = outputMint,
                    inAmountAtomic = usdcAtomic,
                    taker = if (cluster == ClusterConfig.MAINNET) connectedPubkey else null,
                    slippageBps = 100,
                ),
            )
            _state.update { state ->
                state.copy(
                    treasurySweep = state.treasurySweep.copy(
                        quote = quote,
                        isBusy = false,
                        busyLabel = null,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { state ->
                state.copy(
                    treasurySweep = state.treasurySweep.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = e.message ?: "Unable to fetch RWA swap quote.",
                    ),
                )
            }
        }
    }

    private fun resolveVaultRecipient(connectedPubkey: String?): String {
        val biz = _state.value.merchantProfile.receivingWallet.trim()
        if (TapSettleUri.isValidMerchantInput(biz) && biz != connectedPubkey) {
            return biz
        }
        return DEMO_MERCHANT_ADDRESS
    }

    private fun computeSweepUsdcInput(percent: Int, todayUsdcTotal: Double): String {
        val base = if (todayUsdcTotal >= 1.0) todayUsdcTotal else 25.0
        val amount = (base * percent.toDouble() / 100.0).coerceAtLeast(1.0)
        return String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }

    private fun computeDevnetSolMinLamports(targetUsdcAtomic: String): String? {
        val rates = _state.value.rates ?: return null
        val solUsd = rates.solRates[FiatCurrency.USD] ?: return null
        if (!solUsd.isFinite() || solUsd <= 0.0) return null
        val usdcUsd = rates.usdcRates[FiatCurrency.USD]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        val atomicBd = targetUsdcAtomic.trim().toBigDecimalOrNull() ?: return null
        if (atomicBd <= BigDecimal.ZERO) return null
        val targetUsd = atomicBd
            .movePointLeft(TapSettleStateMachine.USDC_DECIMALS)
            .multiply(BigDecimal.valueOf(usdcUsd))
        val exactLamports = targetUsd
            .divide(BigDecimal.valueOf(solUsd), 12, RoundingMode.HALF_UP)
            .movePointRight(9)
            .setScale(0, RoundingMode.CEILING)
            .toBigInteger()
        // Allow up to 2% live FX drift between buyer quote and merchant watch evaluation.
        val floorLamports = exactLamports
            .multiply(BigInteger.valueOf(98L))
            .divide(BigInteger.valueOf(100L))
            .max(BigInteger.ONE)
        return floorLamports.toString()
    }

    private fun parseUsdcInputToAtomic(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val bd = runCatching { BigDecimal(trimmed) }.getOrNull() ?: return null
        if (bd <= BigDecimal.ZERO) return null
        val atomic = bd.movePointRight(TapSettleStateMachine.USDC_DECIMALS)
            .setScale(0, RoundingMode.DOWN)
            .toBigInteger()
        if (atomic < BigInteger.valueOf(10_000L)) return null
        return atomic.toString()
    }

    private fun shortenBase58(value: String): String {
        val t = value.trim()
        if (t.length <= 12) return t
        return "${t.take(4)}…${t.takeLast(4)}"
    }

    private fun connectedPubkeyFromWallet(): String? =
        (wallet.state.value as? WalletUiState.Connected)?.pubkey

    private companion object {
        const val VERIFY_POLL_INTERVAL_MS = 2_000L
        const val MAX_VERIFY_ATTEMPTS = 15
        const val MERCHANT_WATCH_POLL_INTERVAL_MS = 2_000L
        const val MAX_MERCHANT_WATCH_ATTEMPTS = 120
        const val PREFS_NAME = "solvelt_tapsettle_prefs"
        const val KEY_SOUNDBOX_ENABLED = "soundbox_enabled"
        const val KEY_HIDE_BUYER_BALANCES = "hide_buyer_balances"
    }
}
