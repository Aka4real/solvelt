package com.solvelt.app.core.wallet

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.SeekerSignInResult
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.cluster.PROXY_BASE_URL
import com.solvelt.app.feature.account.SavedWallet
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Returned when a wallet operation is already in flight so callers ignore duplicate taps quietly. */
class WalletBusyException : Exception("Wallet interaction already in progress")

sealed interface WalletUiState {
    data object Disconnected : WalletUiState

    /** Interactive wallet authorization is in flight. */
    data object Connecting : WalletUiState

    data class Connected(
        val pubkey: String,
        val authToken: String,
        val walletLabel: String? = null,
        val hasLiveMwaSession: Boolean = authToken.isNotBlank(),
    ) : WalletUiState

    /** A wallet signing request is in flight. [pubkey] is kept so the UI can still show the account. */
    data class Signing(val pubkey: String) : WalletUiState

    /** [pubkey] is non-null when the failure happened while a session was still held. */
    data class Error(val message: String, val pubkey: String? = null) : WalletUiState
}

/**
 * Single wallet entry point for SolVelt. Wraps Seeker Connect (MWA under the hood).
 *
 * - One Seeker Connect client and one isolated authorization cache per [ClusterConfig], so a
 *   Devnet authorization can never be replayed on Mainnet (or vice versa).
 * - Signing uses `signTransactions` only. The app broadcasts the signed bytes itself, so it always
 *   holds the signature before submission and never faces `signAndSendTransactions` session-closed
 *   duplicate-payment ambiguity.
 */
class SolVeltWalletManager(
    private val application: Application,
    private val scope: CoroutineScope,
) {
    private data class SelectedWalletRef(
        val address: String,
        val label: String?,
    )

    private val link = SolVeltMwaSeekerLink(application)
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _cluster = MutableStateFlow(loadCluster())
    val cluster: StateFlow<ClusterConfig> = _cluster.asStateFlow()

    private val _installedWalletInfo = MutableStateFlow(link.inspectInstalledWallets())
    val installedWalletInfo: StateFlow<InstalledWalletInfo> = _installedWalletInfo.asStateFlow()

    val dialogs = SolVeltWalletDialogState(
        currentWalletInfo = { _installedWalletInfo.value },
        currentCluster = { _cluster.value },
    )

    private val _state = MutableStateFlow<WalletUiState>(WalletUiState.Disconnected)
    val state: StateFlow<WalletUiState> = _state.asStateFlow()

    /** Invoked whenever interactive MWA connect or signIn succeeds for a cluster & pubkey. */
    var onWalletAuthorized: ((ClusterConfig, String) -> Unit)? = null

    @Volatile
    private var persistedWallets: List<SavedWallet> = emptyList()

    @Volatile
    private var selectedByCluster: Map<ClusterConfig, SelectedWalletRef> = emptyMap()

    @Volatile
    private var userDisconnectedClusters: Set<ClusterConfig> = emptySet()

    private var client: SeekerConnect<ComponentActivity> = newClient(_cluster.value)
    private var observer: Job? = null

    /** Serializes restore, connect, cluster switches, and signing so only one wallet op runs at once. */
    private val gate = Mutex()

    init {
        observe(client, _cluster.value)
        // Automatic cached session restore: serialized under gate and never launches the wallet.
        scope.launch {
            gate.withLock {
                restoreSafely(client, _cluster.value)
                restoreConnected()
            }
        }
    }

    /** Updates saved multi-wallet metadata from AccountController and refreshes visible connection state. */
    fun syncPersistedWallets(wallets: List<SavedWallet>) {
        persistedWallets = wallets
        val currentCluster = _cluster.value
        val activeSelected = selectedByCluster[currentCluster]
        if (activeSelected != null) {
            val matching = wallets.firstOrNull {
                it.toClusterConfigOrNull() == currentCluster && it.address == activeSelected.address
            }
            if (matching == null && wallets.any { it.toClusterConfigOrNull() == currentCluster }) {
                selectedByCluster = selectedByCluster - currentCluster
            }
        }
        val currentState = _state.value
        if (currentState !is WalletUiState.Connecting &&
            currentState !is WalletUiState.Signing &&
            currentState !is WalletUiState.Error
        ) {
            restoreConnected()
        }
    }

    /** Selects a persisted wallet for [cluster] immediately without forcing an MWA prompt. */
    fun selectPersistedWallet(cluster: ClusterConfig, address: String, label: String? = null) {
        val cleanAddress = address.trim()
        if (cleanAddress.isEmpty()) return
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        selectedByCluster = selectedByCluster + (cluster to SelectedWalletRef(cleanAddress, cleanLabel))
        userDisconnectedClusters = userDisconnectedClusters - cluster
        if (cluster == _cluster.value) {
            val currentState = _state.value
            if (currentState !is WalletUiState.Connecting && currentState !is WalletUiState.Signing) {
                _state.value = resolveConnectedState(cluster, client.authorization.value)
            }
        }
    }

    /** Re-queries installed MWA wallets (e.g. if user installed Phantom while app was backgrounded). */
    fun refreshInstalledWallets(): InstalledWalletInfo {
        val info = link.inspectInstalledWallets()
        _installedWalletInfo.value = info
        return info
    }

    /** Authorizes with the wallet (or reuses the cached session). Launch from the activity's lifecycleScope. */
    suspend fun connect(activity: ComponentActivity): Result<Unit> {
        if (!gate.tryLock()) return Result.failure(WalletBusyException())
        try {
            refreshInstalledWallets()
            _state.value = WalletUiState.Connecting
            return try {
                client.connect(activity)
                val activeCluster = _cluster.value
                val authorizedPubkey = currentPubkey()
                if (!authorizedPubkey.isNullOrBlank()) {
                    userDisconnectedClusters = userDisconnectedClusters - activeCluster
                    val existingLabel = lookupPersistedLabel(activeCluster, authorizedPubkey)
                    selectedByCluster = selectedByCluster + (activeCluster to SelectedWalletRef(authorizedPubkey, existingLabel))
                }
                restoreConnected()
                if (!authorizedPubkey.isNullOrBlank()) {
                    onWalletAuthorized?.invoke(activeCluster, authorizedPubkey)
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                restoreConnected()
                throw e
            } catch (e: SeekerConnectException) {
                handleFailure(e, "connect")
                Result.failure(e)
            } catch (e: Exception) {
                Log.w(TAG, "connect failed", e)
                _state.value = WalletUiState.Error(e.message ?: "Wallet connection failed", currentPubkey())
                Result.failure(e)
            }
        } finally {
            gate.unlock()
        }
    }

    /** Switches to [target] cluster and immediately launches wallet authorization. */
    suspend fun switchClusterAndConnect(activity: ComponentActivity, target: ClusterConfig): Result<Unit> {
        selectCluster(target)
        return connect(activity)
    }

    /**
     * Authorizes and executes Sign-In-With-Solana (SIWS) in a single wallet session.
     * Falls back automatically inside SolVeltMwaSeekerWallet to `signMessagesDetached` if wallet lacks native SIWS.
     */
    suspend fun signIn(
        activity: ComponentActivity,
        payload: SeekerSignInPayload,
    ): Result<SeekerSignInResult> {
        if (!gate.tryLock()) return Result.failure(WalletBusyException())
        try {
            refreshInstalledWallets()
            _state.value = WalletUiState.Connecting
            return try {
                val result = client.signIn(activity, payload)
                val activeCluster = _cluster.value
                val authorizedPubkey = result.address.takeIf { it.isNotBlank() } ?: currentPubkey()
                if (!authorizedPubkey.isNullOrBlank()) {
                    userDisconnectedClusters = userDisconnectedClusters - activeCluster
                    val existingLabel = lookupPersistedLabel(activeCluster, authorizedPubkey)
                    selectedByCluster = selectedByCluster + (activeCluster to SelectedWalletRef(authorizedPubkey, existingLabel))
                }
                restoreConnected()
                if (!authorizedPubkey.isNullOrBlank()) {
                    onWalletAuthorized?.invoke(activeCluster, authorizedPubkey)
                }
                Result.success(result)
            } catch (e: CancellationException) {
                restoreConnected()
                throw e
            } catch (e: SeekerConnectException) {
                handleFailure(e, "signIn")
                Result.failure(e)
            } catch (e: Exception) {
                Log.w(TAG, "signIn failed", e)
                _state.value = WalletUiState.Error(e.message ?: "Wallet sign-in failed", currentPubkey())
                Result.failure(e)
            }
        } finally {
            gate.unlock()
        }
    }

    /** Forgets the session locally only. The wallet-side token is not revoked. */
    suspend fun disconnect() = gate.withLock {
        val activeCluster = _cluster.value
        userDisconnectedClusters = userDisconnectedClusters + activeCluster
        try {
            client.disconnect()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "disconnect failed", e)
        }
        _state.value = WalletUiState.Disconnected
    }

    /**
     * Switches cluster while preserving the previous cluster's cached authorization.
     * Restores any cached MWA session or active persisted wallet for [target] without launching the wallet.
     */
    suspend fun selectCluster(target: ClusterConfig) = gate.withLock {
        if (target == _cluster.value) return@withLock
        observer?.cancel()
        observer = null
        prefs.edit { putString(KEY_CLUSTER, target.name) }
        _cluster.value = target
        _state.value = resolveConnectedState(target, authorization = null)
        val nextClient = newClient(target)
        client = nextClient
        observe(nextClient, target)
        restoreSafely(nextClient, target)
        restoreConnected()
    }

    /**
     * Signs a serialized, unsigned transaction via `signTransactions` and returns the signed bytes.
     * Transparently connects via MWA first if only a persisted wallet is currently held.
     * Never broadcasts; the caller submits through the RPC/proxy.
     */
    suspend fun signTransaction(activity: ComponentActivity, unsignedTxBytes: ByteArray): Result<ByteArray> =
        gate.withLock {
            val activeCluster = _cluster.value
            val knownPubkey = currentPubkey()
                ?: (_state.value as? WalletUiState.Connected)?.pubkey
                ?: activePersistedWallet(activeCluster)?.address
                ?: return@withLock Result.failure(IllegalStateException("Wallet is not connected"))

            refreshInstalledWallets()
            if (client.authorization.value == null) {
                _state.value = WalletUiState.Connecting
                try {
                    client.connect(activity)
                    val authorizedPubkey = currentPubkey()
                    if (!authorizedPubkey.isNullOrBlank()) {
                        userDisconnectedClusters = userDisconnectedClusters - activeCluster
                        val existingLabel = lookupPersistedLabel(activeCluster, authorizedPubkey)
                        selectedByCluster = selectedByCluster + (activeCluster to SelectedWalletRef(authorizedPubkey, existingLabel))
                        onWalletAuthorized?.invoke(activeCluster, authorizedPubkey)
                    }
                } catch (e: CancellationException) {
                    restoreConnected()
                    throw e
                } catch (e: SeekerConnectException) {
                    handleFailure(e, "connect")
                    return@withLock Result.failure(e)
                } catch (e: Exception) {
                    Log.w(TAG, "connect before signTransactions failed", e)
                    _state.value = WalletUiState.Error(e.message ?: "Wallet connection failed", knownPubkey)
                    return@withLock Result.failure(e)
                }
            }

            val pubkey = currentPubkey()
                ?: return@withLock Result.failure(IllegalStateException("Wallet is not connected"))

            _state.value = WalletUiState.Signing(pubkey)
            try {
                val signed = client.signTransactions(activity, listOf(unsignedTxBytes)).single()
                restoreConnected()
                Result.success(signed)
            } catch (e: CancellationException) {
                restoreConnected()
                throw e
            } catch (e: SeekerConnectException) {
                handleFailure(e, "signTransactions")
                Result.failure(e)
            } catch (e: Exception) {
                Log.w(TAG, "signTransactions failed", e)
                _state.value = WalletUiState.Error(e.message ?: "Signing failed", currentPubkey())
                Result.failure(e)
            }
        }

    /** Dismisses an [WalletUiState.Error], returning to the state implied by the held session or saved wallet. */
    fun clearError() {
        if (_state.value is WalletUiState.Error) restoreConnected()
    }

    private fun newClient(cluster: ClusterConfig): SeekerConnect<ComponentActivity> = SeekerConnect(
        SeekerConnectConfig(
            // Uses deployed proxy domain serving /.well-known/assetlinks.json; set SHA-256 secrets before release.
            identity = DappIdentity(APP_NAME, APP_URI, APP_ICON),
            chain = cluster.seekerChain,
        ),
        link,
        SharedPreferencesAuthorizationCache(application, "solvelt_auth_${cluster.name}"),
        dialogs,
    )

    private fun observe(target: SeekerConnect<ComponentActivity>, targetCluster: ClusterConfig) {
        observer?.cancel()
        observer = target.authorization
            .onEach { authorization ->
                _state.value = when {
                    _state.value is WalletUiState.Connecting || _state.value is WalletUiState.Signing -> _state.value
                    _cluster.value != targetCluster -> _state.value
                    else -> resolveConnectedState(targetCluster, authorization)
                }
            }
            .launchIn(scope)
    }

    private fun activePersistedWallet(targetCluster: ClusterConfig): SavedWallet? {
        val clusterWallets = persistedWallets.filter { it.toClusterConfigOrNull() == targetCluster }
        val explicit = selectedByCluster[targetCluster]
        if (explicit != null) {
            clusterWallets.firstOrNull { it.address == explicit.address }?.let { return it }
            return SavedWallet(
                id = "selected-${targetCluster.proxyCluster}",
                cluster = targetCluster.proxyCluster,
                address = explicit.address,
                label = explicit.label.orEmpty(),
                isActive = true,
            )
        }
        return clusterWallets.firstOrNull { it.isActive } ?: clusterWallets.firstOrNull()
    }

    private fun lookupPersistedLabel(targetCluster: ClusterConfig, address: String): String? =
        persistedWallets.firstOrNull {
            it.toClusterConfigOrNull() == targetCluster && it.address == address
        }?.label?.takeIf { it.isNotBlank() }
            ?: selectedByCluster[targetCluster]?.takeIf { it.address == address }?.label

    private fun resolveConnectedState(
        targetCluster: ClusterConfig,
        authorization: com.solanamobile.seekerconnect.StoredAuthorization?,
    ): WalletUiState {
        val liveAccount = authorization?.accounts?.firstOrNull()
        val explicit = selectedByCluster[targetCluster]

        if (targetCluster !in userDisconnectedClusters && explicit != null && liveAccount?.address != explicit.address) {
            return WalletUiState.Connected(
                pubkey = explicit.address,
                authToken = "",
                walletLabel = explicit.label ?: lookupPersistedLabel(targetCluster, explicit.address),
                hasLiveMwaSession = false,
            )
        }

        if (authorization != null && liveAccount != null) {
            val savedActive = persistedWallets
                .filter { it.toClusterConfigOrNull() == targetCluster }
                .firstOrNull { it.isActive }
            if (targetCluster !in userDisconnectedClusters &&
                savedActive != null &&
                explicit == null &&
                savedActive.address != liveAccount.address
            ) {
                return WalletUiState.Connected(
                    pubkey = savedActive.address,
                    authToken = "",
                    walletLabel = savedActive.label.takeIf { it.isNotBlank() },
                    hasLiveMwaSession = false,
                )
            }
            return WalletUiState.Connected(
                pubkey = liveAccount.address,
                authToken = authorization.authToken,
                walletLabel = lookupPersistedLabel(targetCluster, liveAccount.address),
                hasLiveMwaSession = true,
            )
        }

        if (targetCluster !in userDisconnectedClusters) {
            val fallback = activePersistedWallet(targetCluster)
            if (fallback != null) {
                return WalletUiState.Connected(
                    pubkey = fallback.address,
                    authToken = "",
                    walletLabel = fallback.label.takeIf { it.isNotBlank() },
                    hasLiveMwaSession = false,
                )
            }
        }

        return WalletUiState.Disconnected
    }

    private fun currentPubkey(): String? =
        client.authorization.value?.accounts?.firstOrNull()?.address

    private fun restoreConnected() {
        _state.value = resolveConnectedState(_cluster.value, client.authorization.value)
    }

    private suspend fun restoreSafely(target: SeekerConnect<ComponentActivity>, expectedCluster: ClusterConfig) {
        try {
            val restored = target.restore()
            if (restored != null && restored.chain != expectedCluster.seekerChain) {
                Log.w(TAG, "Discarding cached session for chain ${restored.chain} (expected ${expectedCluster.seekerChain})")
                target.disconnect()
                _state.value = resolveConnectedState(expectedCluster, authorization = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "session restore failed", e)
        }
    }

    private fun handleFailure(e: SeekerConnectException, op: String) {
        val code = e.code
        Log.w(TAG, "$op failed: code=$code, msg=${e.message}", e.cause)
        if (code == SeekerConnectException.Code.CANCELLED) {
            // The user closed the overlay. Normal outcome, not an error.
            restoreConnected()
            return
        }
        // Read live authorization so wiped sessions (e.g. AUTHORIZATION_DECLINED) clear the pubkey.
        _state.value = WalletUiState.Error(describe(code), currentPubkey())
    }

    private fun describe(code: SeekerConnectException.Code): String {
        val info = _installedWalletInfo.value
        val walletLabel = info.primaryWalletName ?: "your Solana wallet"
        val (_, body) = walletErrorCopy(
            code = code,
            walletLabel = walletLabel,
            isPhantom = info.isPhantomPrimary,
            cluster = _cluster.value,
        )
        return body
    }

    private fun loadCluster(): ClusterConfig =
        prefs.getString(KEY_CLUSTER, null)
            ?.let { saved -> ClusterConfig.entries.firstOrNull { it.name == saved } }
            ?: ClusterConfig.DEFAULT

    private companion object {
        const val TAG = "SolVeltWallet"
        const val PREFS_NAME = "solvelt_wallet"
        const val KEY_CLUSTER = "cluster"
        const val APP_NAME = "SolVelt"
        val APP_URI: String
            get() = PROXY_BASE_URL
        const val APP_ICON = "/icon.png"
    }
}
