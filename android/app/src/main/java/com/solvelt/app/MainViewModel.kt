package com.solvelt.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.solana.SolanaRpc
import com.solvelt.app.core.solana.TransferTx
import com.solvelt.app.core.wallet.SolVeltWalletManager
import com.solvelt.app.core.wallet.WalletUiState
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of the temporary "Test Devnet Sign & Broadcast" flow. */
sealed interface TestTxState {
    data object Idle : TestTxState
    data class Working(val step: String) : TestTxState
    data class Success(val signature: String, val explorerUrl: String) : TestTxState
    data class Failure(val message: String) : TestTxState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val wallet = SolVeltWalletManager(application, viewModelScope)

    val dialogs = wallet.dialogs
    val walletState: StateFlow<WalletUiState> = wallet.state
    val cluster: StateFlow<ClusterConfig> = wallet.cluster

    private val _testTx = MutableStateFlow<TestTxState>(TestTxState.Idle)
    val testTx: StateFlow<TestTxState> = _testTx.asStateFlow()

    fun connect(host: ComponentActivity) {
        host.lifecycleScope.launch { wallet.connect(host) }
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
