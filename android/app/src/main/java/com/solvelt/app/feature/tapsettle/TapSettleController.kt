package com.solvelt.app.feature.tapsettle

import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.proxy.FiatCurrency
import com.solvelt.app.core.proxy.PosExecuteResponse
import com.solvelt.app.core.proxy.PosQuoteRequest
import com.solvelt.app.core.proxy.PosVerifyResponse
import com.solvelt.app.core.proxy.ProxyApiException
import com.solvelt.app.core.proxy.SettlementMode
import com.solvelt.app.core.proxy.SolVeltProxyClient
import com.solvelt.app.core.proxy.VerifyStatus
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.solana.SolanaRpc
import com.solvelt.app.core.solana.SplTokenTransferTx
import com.solvelt.app.core.wallet.SolVeltWalletManager
import java.math.BigInteger
import java.util.Base64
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
 * Coordinates the full TapSettle POS lifecycle:
 * `CREATED -> QUOTED -> SIGNED -> SUBMITTED -> CONFIRMED -> PAID`.
 */
class TapSettleController(
    private val wallet: SolVeltWalletManager,
    private val proxy: SolVeltProxyClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(TapSettleUiState())
    val state: StateFlow<TapSettleUiState> = _state.asStateFlow()

    private var activeJob: Job? = null

    init {
        scope.launch { refreshRatesInternal() }
        // Switching between Devnet and Mainnet changes the USDC mint and quote route; clear open invoices.
        wallet.cluster
            .drop(1)
            .onEach {
                activeJob?.cancel()
                _state.update {
                    it.copy(
                        invoice = null,
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = null,
                    )
                }
            }
            .launchIn(scope)
    }

    fun refreshRates() {
        scope.launch { refreshRatesInternal() }
    }

    fun selectCurrency(currency: FiatCurrency) {
        _state.update { current ->
            val updatedAmount = if (current.amountInput.toDoubleOrNull() in listOf(5_000.0, 10_000.0, 25_000.0, 50_000.0, 5.0, 15.0, 25.0, 50.0)) {
                currency.presets[2].toString()
            } else {
                current.amountInput
            }
            current.copy(currency = currency, amountInput = updatedAmount, errorMessage = null)
        }
    }

    fun updateAmountInput(raw: String) {
        val filtered = raw.filter { it.isDigit() || it == '.' }
        if (filtered.count { it == '.' } > 1) return
        _state.update { it.copy(amountInput = filtered, errorMessage = null) }
    }

    fun selectPresetAmount(amount: Long) {
        _state.update { it.copy(amountInput = amount.toString(), errorMessage = null) }
    }

    fun selectMerchantMode(mode: MerchantTargetMode) {
        _state.update { it.copy(merchantMode = mode, errorMessage = null) }
    }

    fun updateCustomMerchantInput(addr: String) {
        _state.update { it.copy(customMerchantInput = addr.trim(), errorMessage = null) }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun resetInvoice() {
        activeJob?.cancel()
        _state.update {
            it.copy(
                invoice = null,
                isBusy = false,
                busyLabel = null,
                errorMessage = null,
            )
        }
    }

    fun createInvoice(cluster: ClusterConfig, connectedPubkey: String?) {
        scope.launch {
            createInvoiceInternal(cluster, connectedPubkey)
        }
    }

    fun selectPaymentAsset(asset: PaymentAsset, cluster: ClusterConfig, connectedPubkey: String?) {
        val current = _state.value.invoice ?: return
        if (current.stage !in setOf(PaymentStage.CREATED, PaymentStage.QUOTED, PaymentStage.FAILED)) return
        if (current.paymentAsset == asset) return

        val resetToCreated = current.copy(
            paymentAsset = asset,
            stage = PaymentStage.CREATED,
            quote = null,
            merchantPreBalanceRaw = null,
            statusMessage = null,
        )
        _state.update { it.copy(invoice = resetToCreated, errorMessage = null) }
        requestQuote(cluster, connectedPubkey)
    }

    fun switchInvoiceToDemoMerchant(cluster: ClusterConfig, connectedPubkey: String?) {
        val current = _state.value.invoice ?: return
        if (current.stage !in setOf(PaymentStage.CREATED, PaymentStage.QUOTED, PaymentStage.FAILED)) return
        val uri = TapSettleUri.buildSolanaPayUri(
            merchantAddress = DEMO_MERCHANT_ADDRESS,
            usdcAmount = current.indicativeUsdc,
            usdcMint = cluster.usdcMint,
            message = "Invoice ${current.invoiceId}",
        )
        _state.update {
            it.copy(
                merchantMode = MerchantTargetMode.DEMO_MERCHANT,
                invoice = current.copy(
                    merchantAddress = DEMO_MERCHANT_ADDRESS,
                    solanaPayUri = uri,
                    stage = PaymentStage.CREATED,
                    quote = null,
                    merchantPreBalanceRaw = null,
                    statusMessage = null,
                ),
                errorMessage = null,
            )
        }
        requestQuote(cluster, connectedPubkey)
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
        if (current.signature == null) return
        if (current.stage !in setOf(PaymentStage.SUBMITTED, PaymentStage.CONFIRMED, PaymentStage.FAILED)) return
        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Checking on-chain settlement…", errorMessage = null) }
            try {
                runVerificationLoop(cluster, current)
            } finally {
                _state.update { it.copy(isBusy = false, busyLabel = null) }
            }
        }
    }

    private suspend fun refreshRatesInternal(): Boolean {
        _state.update { it.copy(ratesLoading = true, ratesError = null) }
        return try {
            val fetched = proxy.fetchFiatRates()
            _state.update { it.copy(rates = fetched, ratesLoading = false, ratesError = null) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    ratesLoading = false,
                    ratesError = e.message ?: "Could not load CoinGecko rates",
                )
            }
            false
        }
    }

    private suspend fun createInvoiceInternal(
        cluster: ClusterConfig,
        connectedPubkey: String?,
    ): TapSettleInvoice? {
        val snap = _state.value
        val merchantAddress = when (snap.merchantMode) {
            MerchantTargetMode.DEMO_MERCHANT -> DEMO_MERCHANT_ADDRESS
            MerchantTargetMode.CONNECTED_WALLET -> {
                if (connectedPubkey == null) {
                    _state.update {
                        it.copy(errorMessage = "Connect your wallet first or choose Demo Merchant.")
                    }
                    return null
                }
                connectedPubkey
            }
            MerchantTargetMode.CUSTOM -> snap.customMerchantInput.trim()
        }

        if (!SolanaPda.isValidSolanaAddress(merchantAddress)) {
            _state.update { it.copy(errorMessage = "Enter a valid Solana Base58 merchant address.") }
            return null
        }

        val fiatAmount = snap.amountInput.trim().toDoubleOrNull()
        if (fiatAmount == null || !fiatAmount.isFinite() || fiatAmount <= 0.0) {
            _state.update { it.copy(errorMessage = "Enter a positive invoice amount.") }
            return null
        }

        var rates = snap.rates
        if (rates == null || rates.usdcRates[snap.currency] == null) {
            _state.update { it.copy(isBusy = true, busyLabel = "Fetching CoinGecko rates…", errorMessage = null) }
            val ok = refreshRatesInternal()
            _state.update { it.copy(isBusy = false, busyLabel = null) }
            rates = _state.value.rates
            if (!ok || rates == null) return null
        }

        val usdcRate = rates.usdcRates[snap.currency]
        if (usdcRate == null || usdcRate <= 0.0) {
            _state.update { it.copy(errorMessage = "Missing CoinGecko USDC/${snap.currency.displayCode} rate.") }
            return null
        }

        val indicativeUsdc = TapSettleStateMachine.computeIndicativeUsdc(fiatAmount, usdcRate)
        val invoiceId = "SV-${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"
        val uri = TapSettleUri.buildSolanaPayUri(
            merchantAddress = merchantAddress,
            usdcAmount = indicativeUsdc,
            usdcMint = cluster.usdcMint,
            message = "Invoice $invoiceId",
        )

        val invoice = TapSettleInvoice(
            invoiceId = invoiceId,
            cluster = cluster,
            merchantAddress = merchantAddress,
            fiatCurrency = snap.currency,
            fiatAmount = fiatAmount,
            fiatDisplay = TapSettleStateMachine.formatFiatAmount(snap.currency, fiatAmount),
            indicativeUsdc = indicativeUsdc,
            usdcRateAtCreation = usdcRate,
            solanaPayUri = uri,
            stage = PaymentStage.CREATED,
            paymentAsset = PaymentAsset.USDC,
        )
        _state.update { it.copy(invoice = invoice, errorMessage = null) }
        return invoice
    }

    private suspend fun requestQuoteInternal(cluster: ClusterConfig, connectedPubkey: String?) {
        val inv = _state.value.invoice ?: return
        if (inv.cluster != cluster) {
            _state.update { it.copy(errorMessage = "Cluster changed; create a new invoice on ${cluster.label}.") }
            return
        }
        if (inv.paymentAsset == PaymentAsset.SOL && cluster != ClusterConfig.MAINNET) {
            _state.update {
                it.copy(
                    errorMessage = "SOL → USDC swaps use Jupiter Swap V2 on Mainnet. Switch to Mainnet or select USDC.",
                )
            }
            return
        }

        _state.update {
            it.copy(
                isBusy = true,
                busyLabel = if (inv.paymentAsset == PaymentAsset.SOL) {
                    "Quoting Jupiter Swap V2…"
                } else {
                    "Locking USDC settlement quote…"
                },
                errorMessage = null,
            )
        }

        try {
            val inputMint = if (inv.paymentAsset == PaymentAsset.SOL) {
                SolanaPda.SOL_MINT_BASE58
            } else {
                cluster.usdcMint
            }
            val quote = proxy.requestPosQuote(
                PosQuoteRequest(
                    cluster = cluster,
                    merchantAddress = inv.merchantAddress,
                    payerAddress = connectedPubkey,
                    inputMint = inputMint,
                    fiatCurrency = inv.fiatCurrency,
                    fiatAmount = inv.fiatAmount,
                ),
            )
            if (quote.usdcMint != cluster.usdcMint) {
                throw IllegalStateException("Cluster USDC mint mismatch from proxy (${quote.usdcMint}).")
            }

            // Use proxy pre-balance snapshot, or query cluster RPC directly if Devnet upstream blocked Worker egress.
            val preBalanceRaw = quote.merchantPreBalanceRaw
                ?: SolanaRpc(cluster.rpcUrl)
                    .getTokenBalanceRaw(inv.merchantAddress, cluster.usdcMint)
                    .toString()

            val quoted = TapSettleStateMachine.transition(inv, PaymentStage.QUOTED).copy(
                quote = quote,
                merchantPreBalanceRaw = preBalanceRaw,
                statusMessage = null,
            )
            _state.update {
                it.copy(invoice = quoted, isBusy = false, busyLabel = null, errorMessage = null)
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

    private suspend fun payQuotedInvoiceInternal(
        host: ComponentActivity,
        cluster: ClusterConfig,
        connectedPubkey: String?,
    ) {
        val inv = _state.value.invoice ?: return
        val quote = inv.quote
        val preBalanceRaw = inv.merchantPreBalanceRaw
        if (connectedPubkey == null) {
            _state.update { it.copy(errorMessage = "Connect a Solana wallet before signing.") }
            return
        }
        if (inv.cluster != cluster) {
            _state.update { it.copy(errorMessage = "Cluster changed; create a new invoice on ${cluster.label}.") }
            return
        }
        if (inv.stage != PaymentStage.QUOTED || quote == null || preBalanceRaw == null) {
            _state.update { it.copy(errorMessage = "Get a live quote before signing.") }
            return
        }

        _state.update {
            it.copy(isBusy = true, busyLabel = "Preparing transaction…", errorMessage = null)
        }

        try {
            val unsignedBytes: ByteArray = when (quote.mode) {
                SettlementMode.DIRECT_USDC -> {
                    val amountRaw = quote.guaranteedMinUsdcOut.toLongOrNull()
                        ?: throw IllegalStateException("Invalid USDC quote amount: ${quote.guaranteedMinUsdcOut}")
                    _state.update { it.copy(busyLabel = "Fetching confirmed blockhash…") }
                    val blockhash = SolanaRpc(cluster.rpcUrl).getLatestBlockhash()
                    SplTokenTransferTx.buildUsdcTransfer(
                        payerBase58 = connectedPubkey,
                        merchantBase58 = inv.merchantAddress,
                        usdcMintBase58 = cluster.usdcMint,
                        amountRaw = amountRaw,
                        recentBlockhashBase58 = blockhash,
                    )
                }
                SettlementMode.JUPITER_V2 -> {
                    val txB64 = quote.transactionBase64?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException(
                            "Jupiter Swap V2 could not build an executable swap transaction for this wallet. Ensure sufficient Mainnet SOL balance and retry quote.",
                        )
                    Base64.getDecoder().decode(txB64)
                }
            }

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

            // Transition QUOTED -> SIGNED (never PAID!)
            val signedInv = TapSettleStateMachine.transition(inv, PaymentStage.SIGNED)
                .copy(statusMessage = "Signed by wallet. Submitting transaction…")
            _state.update {
                it.copy(invoice = signedInv, busyLabel = "Broadcasting signed transaction…")
            }

            val signedB64 = Base64.getEncoder().encodeToString(signedBytes)
            val exec = try {
                proxy.executePosPayment(
                    cluster = cluster,
                    mode = quote.mode,
                    signedTransactionBase64 = signedB64,
                    requestId = quote.requestId,
                    lastValidBlockHeight = quote.lastValidBlockHeight,
                )
            } catch (e: ProxyApiException) {
                // Fallback to direct Devnet RPC only if public Devnet RPC blocked Cloudflare Workers egress.
                if (cluster == ClusterConfig.DEVNET &&
                    quote.mode == SettlementMode.DIRECT_USDC &&
                    e.statusCode == 502
                ) {
                    val sig = SolanaRpc(cluster.rpcUrl).sendTransaction(signedBytes)
                    PosExecuteResponse(
                        status = "SUBMITTED",
                        verifiedPaid = false,
                        mode = quote.mode,
                        cluster = "devnet",
                        signature = sig,
                        slot = null,
                        totalOutputAmount = null,
                        message = "Submitted via Devnet RPC; verifying on-chain settlement.",
                    )
                } else {
                    throw e
                }
            }

            // Transition SIGNED -> SUBMITTED (never PAID on execute!)
            val submittedInv = TapSettleStateMachine.transition(signedInv, PaymentStage.SUBMITTED).copy(
                signature = exec.signature,
                explorerUrl = cluster.explorerTxUrl(exec.signature),
                statusMessage = "Transaction submitted. Verifying on-chain USDC arrival…",
            )
            _state.update {
                it.copy(invoice = submittedInv, busyLabel = "Verifying on-chain USDC delta…")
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
        val preBalanceRaw = current.merchantPreBalanceRaw ?: return
        val expectedMinRaw = current.quote?.guaranteedMinUsdcOut ?: return

        var confirmedIndexRetries = 0
        for (attempt in 1..MAX_VERIFY_ATTEMPTS) {
            val verify = verifyOnce(cluster, sig, current.merchantAddress, preBalanceRaw, expectedMinRaw)

            if (verify.status == VerifyStatus.FAILED) {
                current = TapSettleStateMachine.transition(current, PaymentStage.FAILED).copy(
                    observedDeltaRaw = verify.observedDeltaRaw,
                    observedDeltaUsdc = verify.observedDeltaUsdc,
                    confirmationStatus = verify.confirmationStatus,
                    statusMessage = verify.reason ?: "Transaction failed on-chain.",
                )
                _state.update { it.copy(invoice = current) }
                return
            }

            if (TapSettleStateMachine.canMarkPaid(verify)) {
                current = TapSettleStateMachine.transition(current, PaymentStage.PAID).copy(
                    observedDeltaRaw = verify.observedDeltaRaw,
                    observedDeltaUsdc = verify.observedDeltaUsdc,
                    confirmationStatus = verify.confirmationStatus,
                    statusMessage = "Verified on-chain: merchant received +${verify.observedDeltaUsdc} USDC.",
                )
                _state.update { it.copy(invoice = current) }
                return
            }

            if (verify.confirmed) {
                current = TapSettleStateMachine.transition(current, PaymentStage.CONFIRMED).copy(
                    observedDeltaRaw = verify.observedDeltaRaw,
                    observedDeltaUsdc = verify.observedDeltaUsdc,
                    confirmationStatus = verify.confirmationStatus,
                    statusMessage = verify.reason
                        ?: "Confirmed on-chain, but merchant USDC delta (+${verify.observedDeltaUsdc}) is below target.",
                )
                _state.update { it.copy(invoice = current) }
                confirmedIndexRetries++
                if (confirmedIndexRetries >= MAX_CONFIRMED_RECHECKS) {
                    return
                }
            } else {
                current = current.copy(
                    observedDeltaRaw = verify.observedDeltaRaw,
                    observedDeltaUsdc = verify.observedDeltaUsdc,
                    confirmationStatus = verify.confirmationStatus,
                    statusMessage = "Waiting for on-chain confirmation (attempt $attempt/$MAX_VERIFY_ATTEMPTS)…",
                )
                _state.update { it.copy(invoice = current) }
            }

            if (attempt < MAX_VERIFY_ATTEMPTS) {
                delay(VERIFY_POLL_INTERVAL_MS)
            }
        }

        _state.update { state ->
            val inv = state.invoice
            if (inv != null && inv.stage == PaymentStage.SUBMITTED) {
                state.copy(
                    invoice = inv.copy(
                        statusMessage = "Still awaiting on-chain confirmation. Tap Re-verify On-Chain shortly.",
                    ),
                )
            } else {
                state
            }
        }
    }

    private suspend fun verifyOnce(
        cluster: ClusterConfig,
        signature: String,
        merchantAddress: String,
        preBalanceRaw: String,
        expectedMinUsdcRaw: String,
    ): PosVerifyResponse {
        return try {
            proxy.verifyPosPayment(
                cluster = cluster,
                signature = signature,
                merchantAddress = merchantAddress,
                merchantPreBalanceRaw = preBalanceRaw,
                expectedMinUsdcRaw = expectedMinUsdcRaw,
            )
        } catch (e: ProxyApiException) {
            if (cluster == ClusterConfig.DEVNET && e.statusCode == 502) {
                val rpc = SolanaRpc(cluster.rpcUrl)
                val sigStatus = rpc.getSignatureStatus(signature)
                val currentRaw = rpc.getTokenBalanceRaw(merchantAddress, cluster.usdcMint)
                val preBig = preBalanceRaw.toBigIntegerOrNull() ?: BigInteger.ZERO
                val expectedBig = expectedMinUsdcRaw.toBigIntegerOrNull() ?: BigInteger.ONE
                val currentBig = BigInteger.valueOf(currentRaw)
                val deltaBig = currentBig.subtract(preBig)
                val deltaFormatted = TapSettleStateMachine.formatRawTokenAmount(deltaBig.toString())
                val deltaSufficient = deltaBig >= expectedBig

                val status = when {
                    sigStatus.error != null -> VerifyStatus.FAILED
                    sigStatus.confirmed && deltaSufficient -> VerifyStatus.PAID
                    sigStatus.confirmed -> VerifyStatus.CONFIRMED
                    else -> VerifyStatus.SUBMITTED
                }
                PosVerifyResponse(
                    status = status,
                    verifiedPaid = status == VerifyStatus.PAID,
                    confirmed = sigStatus.confirmed,
                    confirmationStatus = sigStatus.confirmationStatus,
                    cluster = "devnet",
                    usdcMint = cluster.usdcMint,
                    signature = signature,
                    merchantAddress = merchantAddress,
                    merchantPreBalanceRaw = preBalanceRaw,
                    currentBalanceRaw = currentBig.toString(),
                    observedDeltaRaw = deltaBig.toString(),
                    observedDeltaUsdc = deltaFormatted,
                    expectedMinUsdcRaw = expectedMinUsdcRaw,
                    reason = when (status) {
                        VerifyStatus.FAILED -> "Transaction failed on-chain: ${sigStatus.error}"
                        VerifyStatus.CONFIRMED -> "Transaction confirmed on-chain, but merchant USDC delta is below expected target."
                        VerifyStatus.SUBMITTED -> "Transaction is not yet confirmed on-chain."
                        VerifyStatus.PAID -> null
                    },
                )
            } else {
                throw e
            }
        }
    }

    private companion object {
        const val VERIFY_POLL_INTERVAL_MS = 2_000L
        const val MAX_VERIFY_ATTEMPTS = 15
        const val MAX_CONFIRMED_RECHECKS = 3
    }
}
