package com.solvelt.app.feature.pulse

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.SolVeltApiClient
import com.solvelt.app.core.network.SolVeltApiException
import com.solvelt.app.core.wallet.SolVeltWalletManager
import com.solvelt.app.core.wallet.WalletUiState
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Pulse Hub portfolio/PnL/catalyst loading, read-only Seeker Genesis Token
 * verification, optional Devnet sandbox balance display, privacy mode persistence,
 * DataStore persistence, and Glance widget updates.
 */
class PulseController(
    private val appContext: Context,
    private val wallet: SolVeltWalletManager,
    private val api: SolVeltApiClient,
    private val scope: CoroutineScope,
) {
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        PulseUiState(hideBalances = prefs.getBoolean(KEY_HIDE_BALANCES, false)),
    )
    val state: StateFlow<PulseUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var rwaJob: Job? = null
    private var devnetJob: Job? = null

    init {
        refreshRwaMarkets()
        wallet.state
            .map { extractPubkey(it) }
            .distinctUntilChanged()
            .onEach { pubkey ->
                if (pubkey == null) {
                    onWalletDisconnected()
                } else {
                    onWalletConnected(pubkey)
                }
            }
            .launchIn(scope)
        wallet.cluster
            .drop(1)
            .distinctUntilChanged()
            .onEach { nextCluster ->
                if (nextCluster == ClusterConfig.DEVNET) {
                    val pubkey = extractPubkey(wallet.state.value)
                    if (pubkey != null) {
                        loadDevnetBalances(pubkey)
                    }
                } else {
                    devnetJob?.cancel()
                    val currentPulse = _state.value.pulse
                    val currentPubkey = extractPubkey(wallet.state.value)
                    _state.update {
                        it.copy(
                            devnetTokens = emptyList(),
                            devnetTokensLoading = false,
                        )
                    }
                    if (currentPubkey != null && currentPulse != null && currentPulse.topCryptoMover == null) {
                        val currentState = _state.value
                        val updatedSnapshot = PulseWidgetStore.fromNetworkResponses(
                            walletAddress = currentPubkey,
                            pulse = currentPulse,
                            sgt = if (currentState.sgtChecked) {
                                com.solvelt.app.core.network.SgtCheckResponseDto(
                                    wallet = currentPubkey,
                                    hasSgt = currentState.hasSgt,
                                    mintCount = currentState.sgtMintCount,
                                )
                            } else {
                                null
                            },
                            sgtChecked = currentState.sgtChecked,
                            devnetTokens = emptyList(),
                        )
                        _state.update { it.copy(cachedSnapshot = updatedSnapshot) }
                        runCatching {
                            PulseWidgetStore.saveSnapshot(appContext, updatedSnapshot)
                            PulseGlanceWidget().updateAll(appContext)
                        }
                    }
                }
            }
            .launchIn(scope)
    }

    fun toggleHideBalances() {
        val next = !_state.value.hideBalances
        prefs.edit().putBoolean(KEY_HIDE_BALANCES, next).apply()
        _state.update { it.copy(hideBalances = next) }
    }

    fun refresh() {
        refreshRwaMarkets()
        val pubkey = extractPubkey(wallet.state.value) ?: return
        loadPulseForWallet(pubkey)
    }

    fun syncWidgetNow() {
        val pubkey = extractPubkey(wallet.state.value) ?: return
        loadPulseForWallet(pubkey)
    }

    fun refreshRwaMarkets() {
        rwaJob?.cancel()
        rwaJob = scope.launch {
            _state.update { it.copy(rwaMarketsLoading = true) }
            try {
                val res = api.fetchSolanaRwaMarkets()
                _state.update {
                    it.copy(
                        rwaMarkets = res.items,
                        rwaMarketsLoading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(rwaMarketsLoading = false) }
            }
        }
    }

    fun dismissError() {
        _state.update {
            it.copy(
                errorKind = PulseErrorKind.NONE,
                errorMessage = null,
            )
        }
    }

    private suspend fun onWalletConnected(pubkey: String) {
        refreshJob?.cancel()
        devnetJob?.cancel()
        val previousCached = runCatching { PulseWidgetStore.readSnapshot(appContext) }.getOrNull()
        val matchingCached = previousCached?.takeIf { it.walletAddress == pubkey && it.updatedAtIso != null }
        val existingRwas = _state.value.rwaMarkets
        val existingRwasLoading = _state.value.rwaMarketsLoading
        val existingHideBalances = _state.value.hideBalances

        _state.value = PulseUiState(
            walletAddress = pubkey,
            loading = matchingCached == null,
            refreshing = matchingCached != null,
            cachedSnapshot = matchingCached,
            sgtChecked = matchingCached?.sgtChecked ?: false,
            hasSgt = (matchingCached?.sgtChecked == true) && matchingCached.hasSgt,
            sgtMintCount = if (matchingCached?.sgtChecked == true) matchingCached.sgtMintCount else 0,
            lastSyncedAt = matchingCached?.updatedAtIso,
            rwaMarkets = existingRwas,
            rwaMarketsLoading = existingRwasLoading,
            hideBalances = existingHideBalances,
        )

        runCatching {
            PulseWidgetStore.setActiveWallet(appContext, pubkey)
            PulseSyncWorker.schedulePeriodicSync(appContext)
            PulseGlanceWidget().updateAll(appContext)
        }

        loadPulseForWallet(pubkey)
    }

    private suspend fun onWalletDisconnected() {
        refreshJob?.cancel()
        devnetJob?.cancel()
        val existingRwas = _state.value.rwaMarkets
        val existingRwasLoading = _state.value.rwaMarketsLoading
        val existingHideBalances = _state.value.hideBalances
        _state.value = PulseUiState(
            rwaMarkets = existingRwas,
            rwaMarketsLoading = existingRwasLoading,
            hideBalances = existingHideBalances,
        )
        runCatching {
            PulseSyncWorker.cancelPeriodicSync(appContext)
            PulseWidgetStore.clearWalletData(appContext)
            PulseGlanceWidget().updateAll(appContext)
        }
    }

    private fun loadPulseForWallet(pubkey: String) {
        val isDevnet = wallet.cluster.value == ClusterConfig.DEVNET
        devnetJob?.cancel()
        if (!isDevnet) {
            _state.update {
                if (it.devnetTokens.isEmpty() && !it.devnetTokensLoading) {
                    it
                } else {
                    it.copy(devnetTokens = emptyList(), devnetTokensLoading = false)
                }
            }
        }
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val hasCachedOrLive = _state.value.hasAnyMetrics
            _state.update {
                it.copy(
                    walletAddress = pubkey,
                    loading = !hasCachedOrLive,
                    refreshing = true,
                    devnetTokensLoading = isDevnet,
                    errorKind = PulseErrorKind.NONE,
                    errorMessage = null,
                )
            }
            runCatching { PulseWidgetStore.setRefreshing(appContext, true) }

            try {
                coroutineScope {
                    val pulseDeferred = async { api.fetchWalletPulse(pubkey) }
                    val sgtDeferred = async {
                        runCatching { api.checkSeekerGenesisToken(pubkey) }
                    }
                    val devnetDeferred = if (isDevnet) {
                        async { runCatching { api.fetchLiquidTokens(pubkey, ClusterConfig.DEVNET) } }
                    } else {
                        null
                    }

                    val sgtOutcome = sgtDeferred.await()
                    val sgtDto = sgtOutcome.getOrNull()
                    val sgtChecked = sgtDto != null

                    val pulseDto = pulseDeferred.await()
                    val devnetOutcome = devnetDeferred?.await()?.getOrNull()
                    val stillDevnet = wallet.cluster.value == ClusterConfig.DEVNET
                    val resolvedDevnetTokens = if (stillDevnet) {
                        devnetOutcome?.tokens ?: _state.value.devnetTokens
                    } else {
                        emptyList()
                    }
                    val snapshot = PulseWidgetStore.fromNetworkResponses(
                        walletAddress = pubkey,
                        pulse = pulseDto,
                        sgt = sgtDto,
                        sgtChecked = sgtChecked,
                        devnetTokens = resolvedDevnetTokens,
                    )

                    _state.update {
                        it.copy(
                            walletAddress = pubkey,
                            loading = false,
                            refreshing = false,
                            pulse = pulseDto,
                            cachedSnapshot = snapshot,
                            sgtChecked = sgtChecked,
                            hasSgt = sgtChecked && sgtDto.hasSgt,
                            sgtMintCount = if (sgtChecked) sgtDto.mintCount else 0,
                            sgtUnavailableNote = if (sgtChecked) null else "SGT check temporarily unavailable",
                            devnetTokens = resolvedDevnetTokens,
                            devnetTokensLoading = false,
                            errorKind = PulseErrorKind.NONE,
                            errorMessage = null,
                            lastSyncedAt = pulseDto.updatedAt.takeIf { ts -> ts.isNotBlank() },
                        )
                    }

                    runCatching {
                        PulseWidgetStore.saveSnapshot(appContext, snapshot)
                        PulseGlanceWidget().updateAll(appContext)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val (kind, message) = classifyError(e)
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        devnetTokensLoading = false,
                        errorKind = kind,
                        errorMessage = message,
                    )
                }
                runCatching {
                    PulseWidgetStore.updateLastError(appContext, message)
                    PulseGlanceWidget().updateAll(appContext)
                }
            }
        }
    }

    private fun classifyError(e: Exception): Pair<PulseErrorKind, String> = when {
        e is SolVeltApiException && e.statusCode == 429 ->
            PulseErrorKind.RATE_LIMITED to
                "Market data rate-limited (HTTP 429). Wait a moment and tap Retry."
        e is IOException ->
            PulseErrorKind.OFFLINE to
                "You appear to be offline or the proxy timed out. Check your connection and retry."
        else ->
            PulseErrorKind.GENERIC to
                (e.message?.takeIf { it.isNotBlank() } ?: "Could not load wallet Pulse data.")
    }

    private fun loadDevnetBalances(pubkey: String) {
        devnetJob?.cancel()
        if (wallet.cluster.value != ClusterConfig.DEVNET) {
            _state.update {
                it.copy(
                    devnetTokens = emptyList(),
                    devnetTokensLoading = false,
                )
            }
            return
        }
        devnetJob = scope.launch {
            _state.update { it.copy(devnetTokensLoading = true) }
            try {
                val res = api.fetchLiquidTokens(pubkey, ClusterConfig.DEVNET)
                if (extractPubkey(wallet.state.value) == pubkey && wallet.cluster.value == ClusterConfig.DEVNET) {
                    val currentState = _state.value
                    val currentPulse = currentState.pulse
                    val updatedSnapshot = if (currentPulse != null) {
                        PulseWidgetStore.fromNetworkResponses(
                            walletAddress = pubkey,
                            pulse = currentPulse,
                            sgt = if (currentState.sgtChecked) {
                                com.solvelt.app.core.network.SgtCheckResponseDto(
                                    wallet = pubkey,
                                    hasSgt = currentState.hasSgt,
                                    mintCount = currentState.sgtMintCount,
                                )
                            } else {
                                null
                            },
                            sgtChecked = currentState.sgtChecked,
                            devnetTokens = res.tokens,
                        )
                    } else {
                        null
                    }
                    _state.update {
                        it.copy(
                            devnetTokens = res.tokens,
                            devnetTokensLoading = false,
                            cachedSnapshot = updatedSnapshot ?: it.cachedSnapshot,
                        )
                    }
                    if (updatedSnapshot != null) {
                        runCatching {
                            PulseWidgetStore.saveSnapshot(appContext, updatedSnapshot)
                            PulseGlanceWidget().updateAll(appContext)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (extractPubkey(wallet.state.value) == pubkey && wallet.cluster.value == ClusterConfig.DEVNET) {
                    _state.update { it.copy(devnetTokensLoading = false) }
                }
            }
        }
    }

    private fun extractPubkey(state: WalletUiState): String? = when (state) {
        is WalletUiState.Connected -> state.pubkey
        is WalletUiState.Signing -> state.pubkey
        is WalletUiState.Error -> state.pubkey
        WalletUiState.Disconnected, WalletUiState.Connecting -> null
    }

    companion object {
        const val PREFS_NAME = "solvelt_pulse_prefs"
        const val KEY_HIDE_BALANCES = "hide_balances"
    }
}
