package com.solvelt.app.feature.lensrug

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.PosExecuteRequestDto
import com.solvelt.app.core.network.QuickBuyQuoteRequestDto
import com.solvelt.app.core.network.RouteMode
import com.solvelt.app.core.network.SolVeltApiClient
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.wallet.SolVeltWalletManager
import java.util.Base64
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
 * Coordinates LensRug scanning, Share Sheet text/image mint extraction, live token search,
 * persistent scan history/watchlist, `/v1/token/{mint}/xray`, and slippage-capped (100 bps)
 * Quick Buy via Jupiter Swap V2.
 */
class LensRugController(
    private val wallet: SolVeltWalletManager,
    private val api: SolVeltApiClient,
    private val scope: CoroutineScope,
    appContext: Context? = null,
    private val historyStore: LensRugHistoryStore? = appContext?.let(::LensRugHistoryStore),
) {
    private val effectiveHistoryStore: LensRugHistoryStore =
        historyStore ?: LensRugHistoryStore(InMemoryLensRugHistoryPersistence())

    private val _state = MutableStateFlow(
        LensRugUiState(
            recentScans = effectiveHistoryStore.recentScans.value,
            watchlistMints = effectiveHistoryStore.watchlistMints.value,
        ),
    )
    val state: StateFlow<LensRugUiState> = _state.asStateFlow()

    private var xrayJob: Job? = null
    private var quickBuyJob: Job? = null
    private var searchJob: Job? = null

    init {
        refreshRwaMarkets()
    }

    init {
        // Clear pending swap state if user switches between Devnet Sandbox and Mainnet.
        wallet.cluster
            .drop(1)
            .onEach {
                quickBuyJob?.cancel()
                _state.update {
                    it.copy(
                        quickBuyBusy = false,
                        quickBuyBusyLabel = null,
                        quickBuyQuote = null,
                        quickBuySignature = null,
                        quickBuyExplorerUrl = null,
                        quickBuyError = null,
                    )
                }
            }
            .launchIn(scope)
    }

    fun inspectMint(mint: String, sourceLabel: String? = null) {
        val cleaned = mint.trim()
        if (!SolanaPda.isValidSolanaAddress(cleaned)) {
            _state.update {
                it.copy(
                    xrayError = "Invalid Solana mint address.",
                    sourceNotice = sourceLabel,
                )
            }
            return
        }

        xrayJob?.cancel()
        quickBuyJob?.cancel()
        _state.update {
            it.copy(
                activeMint = cleaned,
                sourceNotice = sourceLabel,
                xrayLoading = true,
                xrayError = null,
                showPasteDialog = false,
                scannerExpanded = false,
                quickBuyBusy = false,
                quickBuyBusyLabel = null,
                quickBuyQuote = null,
                quickBuySignature = null,
                quickBuyExplorerUrl = null,
                quickBuyError = null,
            )
        }

        xrayJob = scope.launch {
            try {
                val xray = api.fetchTokenXray(cleaned)
                effectiveHistoryStore.recordScan(xray.toHistoryItem())
                _state.update {
                    it.copy(
                        xrayLoading = false,
                        xrayResult = xray,
                        xrayError = null,
                        recentScans = effectiveHistoryStore.recentScans.value,
                        watchlistMints = effectiveHistoryStore.watchlistMints.value,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        xrayLoading = false,
                        xrayError = e.message ?: "Could not load Token X-Ray report.",
                    )
                }
            }
        }
    }

    fun ingestRawInput(raw: String, sourceLabel: String? = null) {
        val mint = MintExtractor.extractPrimaryMint(raw)
        if (mint == null) {
            _state.update {
                it.copy(
                    xrayError = "No valid Solana mint or supported link found in pasted/shared text.",
                    sourceNotice = sourceLabel,
                    showPasteDialog = false,
                )
            }
            return
        }
        inspectMint(mint, sourceLabel = sourceLabel)
    }

    fun ingestSharedImage(context: Context, uri: Uri) {
        xrayJob?.cancel()
        _state.update {
            it.copy(
                xrayLoading = true,
                xrayError = null,
                sourceNotice = "Shared screenshot",
                scannerExpanded = false,
            )
        }
        xrayJob = scope.launch {
            try {
                val mint = ShareImageMintDecoder.extractMintFromSharedImage(context, uri)
                if (mint == null) {
                    _state.update {
                        it.copy(
                            xrayLoading = false,
                            xrayError = "Could not detect a Solana mint address or QR code inside the shared image.",
                        )
                    }
                } else {
                    inspectMint(mint, sourceLabel = "Shared screenshot")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        xrayLoading = false,
                        xrayError = e.message ?: "Failed to inspect shared screenshot.",
                    )
                }
            }
        }
    }

    fun setScannerExpanded(expanded: Boolean) {
        _state.update { it.copy(scannerExpanded = expanded, xrayError = null) }
    }

    fun setPasteDialogVisible(visible: Boolean) {
        _state.update { it.copy(showPasteDialog = visible, xrayError = null) }
    }

    fun updatePasteInput(raw: String) {
        _state.update { it.copy(pasteInput = raw, xrayError = null) }
    }

    fun dismissError() {
        _state.update { it.copy(xrayError = null, quickBuyError = null, searchError = null) }
    }

    fun updateSearchQuery(query: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _state.update {
                it.copy(
                    searchQuery = "",
                    searchResults = emptyList(),
                    searchLoading = false,
                    searchError = null,
                )
            }
            return
        }
        if (trimmed.length < 2) {
            _state.update {
                it.copy(
                    searchQuery = query,
                    searchResults = emptyList(),
                    searchLoading = false,
                    searchError = null,
                )
            }
            return
        }

        _state.update {
            it.copy(
                searchQuery = query,
                searchLoading = true,
                searchError = null,
            )
        }

        searchJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            try {
                val response = api.searchSolanaTokens(trimmed)
                _state.update { current ->
                    if (current.searchQuery.trim() != trimmed) {
                        current
                    } else {
                        current.copy(
                            searchResults = response.results,
                            searchLoading = false,
                            searchError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { current ->
                    if (current.searchQuery.trim() != trimmed) {
                        current
                    } else {
                        current.copy(
                            searchResults = emptyList(),
                            searchLoading = false,
                            searchError = e.message ?: "Token search failed.",
                        )
                    }
                }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _state.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
            )
        }
    }

    fun toggleWatchlist(item: LensRugHistoryItem) {
        effectiveHistoryStore.toggleWatchlist(item)
        _state.update {
            it.copy(
                recentScans = effectiveHistoryStore.recentScans.value,
                watchlistMints = effectiveHistoryStore.watchlistMints.value,
            )
        }
    }

    fun toggleCurrentWatchlist() {
        val xray = _state.value.xrayResult ?: return
        toggleWatchlist(xray.toHistoryItem())
    }

    fun clearHistory() {
        effectiveHistoryStore.clearHistory()
        _state.update {
            it.copy(
                recentScans = effectiveHistoryStore.recentScans.value,
                watchlistMints = effectiveHistoryStore.watchlistMints.value,
            )
        }
    }

    fun selectQuickBuyAmount(usdcAmount: Long) {
        _state.update {
            it.copy(
                quickBuyAmountUsdc = usdcAmount,
                quickBuyQuote = null,
                quickBuySignature = null,
                quickBuyExplorerUrl = null,
                quickBuyError = null,
            )
        }
    }

    fun quickBuyViaJupiterV2(
        host: ComponentActivity,
        cluster: ClusterConfig,
        connectedPubkey: String?,
    ) {
        val outputMint = _state.value.activeMint ?: return
        val slippageBps = _state.value.quickBuySlippageBps
        val inputMint = if (outputMint == ClusterConfig.MAINNET.usdcMint) {
            SolanaPda.SOL_MINT_BASE58
        } else {
            ClusterConfig.MAINNET.usdcMint
        }
        val inAmountAtomic = if (inputMint == SolanaPda.SOL_MINT_BASE58) {
            "50000000" // 0.05 SOL fallback when buying USDC
        } else {
            (_state.value.quickBuyAmountUsdc * 1_000_000L).toString()
        }

        val isExecutableMainnet = cluster == ClusterConfig.MAINNET && connectedPubkey != null

        quickBuyJob?.cancel()
        quickBuyJob = host.lifecycleScope.launch {
            _state.update {
                it.copy(
                    quickBuyBusy = true,
                    quickBuyBusyLabel = if (isExecutableMainnet) {
                        "Quoting Jupiter V2 (100 bps cap)…"
                    } else {
                        "Loading Jupiter V2 quote preview…"
                    },
                    quickBuyError = null,
                    quickBuySignature = null,
                    quickBuyExplorerUrl = null,
                )
            }

            try {
                val quote = api.requestQuickBuyQuote(
                    QuickBuyQuoteRequestDto(
                        inputMint = inputMint,
                        outputMint = outputMint,
                        inAmountAtomic = inAmountAtomic,
                        taker = if (isExecutableMainnet) connectedPubkey else null,
                        slippageBps = slippageBps,
                    ),
                )

                _state.update { it.copy(quickBuyQuote = quote) }

                if (!isExecutableMainnet) {
                    _state.update {
                        it.copy(
                            quickBuyBusy = false,
                            quickBuyBusyLabel = null,
                        )
                    }
                    return@launch
                }

                val unsignedB64 = quote.unsignedTxBase64?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException(
                        "Jupiter Swap V2 (${quote.router ?: "router"}) returned no executable transaction. Ensure sufficient Mainnet USDC/SOL balance.",
                    )

                _state.update { it.copy(quickBuyBusyLabel = "Waiting for wallet signature…") }
                val unsignedBytes = Base64.getDecoder().decode(unsignedB64)
                val signedBytes = wallet.signTransaction(host, unsignedBytes).getOrElse { err ->
                    val code = (err as? SeekerConnectException)?.code?.name
                    _state.update {
                        it.copy(
                            quickBuyBusy = false,
                            quickBuyBusyLabel = null,
                            quickBuyError = if (code == "CANCELLED") null else (err.message ?: "Signing failed."),
                        )
                    }
                    return@launch
                }

                _state.update { it.copy(quickBuyBusyLabel = "Submitting swap via Jupiter V2…") }
                val signedB64 = Base64.getEncoder().encodeToString(signedBytes)
                val exec = api.executePosPayment(
                    PosExecuteRequestDto(
                        signedTxBase64 = signedB64,
                        requestId = quote.requestId,
                        routeMode = RouteMode.JUP_V2_EXACT_IN,
                        cluster = ClusterConfig.MAINNET.proxyCluster,
                    ),
                )

                _state.update {
                    it.copy(
                        quickBuyBusy = false,
                        quickBuyBusyLabel = null,
                        quickBuySignature = exec.signature,
                        quickBuyExplorerUrl = exec.explorerUrl.ifBlank {
                            ClusterConfig.MAINNET.explorerTxUrl(exec.signature)
                        },
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(quickBuyBusy = false, quickBuyBusyLabel = null) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        quickBuyBusy = false,
                        quickBuyBusyLabel = null,
                        quickBuyError = e.message ?: "Quick Buy quote failed.",
                    )
                }
            }
        }
    }

    fun refreshRwaMarkets() {
        scope.launch {
            _state.update { it.copy(rwaMarketsLoading = true) }
            try {
                val res = api.fetchSolanaRwaMarkets()
                _state.update { it.copy(rwaMarkets = res.items, rwaMarketsLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(rwaMarketsLoading = false) }
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
