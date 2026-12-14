package com.solvelt.app.core.wallet

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.withResumed
import com.solana.mobilewalletadapter.clientlib.protocol.JsonRpc20Client.JsonRpc20RemoteException
import com.solana.mobilewalletadapter.clientlib.protocol.MobileWalletAdapterClient
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationIntentCreator
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationScenario
import com.solana.mobilewalletadapter.clientlib.scenario.Scenario
import com.solana.mobilewalletadapter.common.AssociationContract
import com.solana.mobilewalletadapter.common.ProtocolContract
import com.solana.mobilewalletadapter.common.protocol.SessionProperties.ProtocolVersion
import com.solana.mobilewalletadapter.common.signin.SignInWithSolana
import com.solana.mobilewalletadapter.common.util.Base58
import com.solana.mobilewalletadapter.common.util.NotifyOnCompleteFuture
import com.solanamobile.seekerconnect.SeekerAccount
import com.solanamobile.seekerconnect.SeekerAuthorization
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectException.Code
import com.solanamobile.seekerconnect.SeekerLink
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.SeekerSignInResult
import com.solanamobile.seekerconnect.SeekerWallet
import com.solanamobile.seekerconnect.SeekerWalletCapabilities
import com.solanamobile.seekerconnect.WalletAvailability
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class WalletTargetSpec(
    val endpointBaseUri: String?,
    val walletPackage: String?,
)

/**
 * Resolves which MWA endpoint/package to target without calling Android framework classes directly,
 * making wallet-targeting rules pure and unit-testable.
 */
internal object WalletTargetResolver {
    fun resolve(
        firstConnectWalletBaseUri: String,
        walletUriBase: String?,
        installedMwaPackages: Set<String>,
        resolveAppLinkPackage: (String) -> String?,
    ): WalletTargetSpec {
        for (baseUri in listOfNotNull(walletUriBase, firstConnectWalletBaseUri)) {
            val resolvedPkg = resolveAppLinkPackage(baseUri)
            if (resolvedPkg != null && resolvedPkg in installedMwaPackages) {
                return WalletTargetSpec(endpointBaseUri = baseUri, walletPackage = resolvedPkg)
            }
        }
        if (installedMwaPackages.isEmpty()) {
            throw SeekerConnectException(Code.NO_WALLET_FOUND, "No Mobile Wallet Adapter wallet is installed")
        }
        if (installedMwaPackages.size == 1) {
            // Bypass Android's ResolverActivity chooser when exactly one MWA wallet is installed.
            return WalletTargetSpec(
                endpointBaseUri = null,
                walletPackage = installedMwaPackages.single(),
            )
        }
        return WalletTargetSpec(endpointBaseUri = null, walletPackage = null)
    }
}

/**
 * Guards when a delayed close of [LocalAssociationScenario] may tear down an un-associated session.
 * Upstream MwaSeekerLink closes immediately inside `ActivityResultCallback`; on singleTask/trampoline
 * wallets and Samsung choosers that cancels the session before `ws://127.0.0.1:<port>` connects.
 */
internal object AssociationClosePolicy {
    const val EARLY_RESULT_GRACE_MS = 2_000L
    const val RETURN_TO_APP_GRACE_MS = 2_500L
    const val CLOSE_TIMEOUT_MS = 5_000L

    fun shouldCloseScenario(
        establishedIsDone: Boolean,
        hostIsResumed: Boolean,
        hostWasPaused: Boolean,
        requireUnpaused: Boolean,
    ): Boolean {
        if (establishedIsDone) return false
        if (!hostIsResumed) return false
        if (requireUnpaused && hostWasPaused) return false
        return true
    }
}

/**
 * Hardened [SeekerLink] implementation over MWA [LocalAssociationScenario].
 *
 * Fixes three real-device failure modes in upstream `MwaSeekerLink`:
 * 1. Waits for `host.lifecycle.withResumed` before launching the wallet intent.
 * 2. Bypasses chooser disambiguation when a single MWA wallet is installed.
 * 3. Does not kill [LocalAssociationScenario] synchronously on `onActivityResult(RESULT_CANCELED)`:
 *    uses pause/resume lifecycle + grace timers so `singleTask`/trampoline wallets can launch and
 *    bind `ws://127.0.0.1:<port>/solana-wallet` reliably on both first and subsequent connects.
 */
class SolVeltMwaSeekerLink internal constructor(
    context: Context,
    private val newScenario: () -> LocalAssociationScenario,
) : SeekerLink<ComponentActivity> {
    constructor(context: Context) : this(context, { LocalAssociationScenario(Scenario.DEFAULT_CLIENT_TIMEOUT_MS) })

    private val packageManager = context.applicationContext.packageManager

    override fun walletAvailability(config: SeekerConnectConfig): WalletAvailability {
        val mwaPackages = mwaWallets()
        return when {
            walletFor(config.firstConnectWalletBaseUri, mwaPackages) != null -> WalletAvailability.CERTIFIED
            mwaPackages.isNotEmpty() -> WalletAvailability.OTHER
            else -> WalletAvailability.NONE
        }
    }

    override suspend fun <T> transact(
        host: ComponentActivity,
        config: SeekerConnectConfig,
        walletUriBase: String?,
        block: suspend (SeekerWallet) -> T,
    ): T {
        val mwaPackages = mwaWallets()
        val target = WalletTargetResolver.resolve(
            firstConnectWalletBaseUri = config.firstConnectWalletBaseUri,
            walletUriBase = walletUriBase,
            installedMwaPackages = mwaPackages,
            resolveAppLinkPackage = { baseUri -> walletFor(baseUri, mwaPackages) },
        )
        val scenario = newScenario()
        val endpointUri = target.endpointBaseUri?.let(Uri::parse)
        val intent = LocalAssociationIntentCreator
            .createAssociationIntent(endpointUri, scenario.port, scenario.session)
            .apply {
                target.walletPackage?.let(::setPackage)
            }

        Log.i(
            TAG,
            "MWA transact start: port=${scenario.port} pkg=${target.walletPackage ?: "<chooser>"} " +
                "uri=${target.endpointBaseUri ?: "solana-wallet:"} installed=$mwaPackages",
        )

        var launcher: ActivityResultLauncher<Intent>? = null
        // Guarded strictly on the main thread.
        var awaitingResult = false
        var ended = false
        var hostPaused = false
        var pendingCloseJob: Job? = null
        val timerScope = CoroutineScope(SupervisorJob() + mainDispatcher)
        var lifecycleObserver: DefaultLifecycleObserver? = null

        try {
            // Ensure previous chooser/wallet transitions have settled and host is RESUMED.
            host.lifecycle.withResumed { }

            val established = scenario.start()

            val registered = withContext(NonCancellable) {
                onMain {
                    fun scheduleDelayedClose(delayMs: Long, requireUnpaused: Boolean, reason: String) {
                        pendingCloseJob?.cancel()
                        pendingCloseJob = timerScope.launch {
                            delay(delayMs)
                            val resumed = host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                            if (AssociationClosePolicy.shouldCloseScenario(
                                    establishedIsDone = established.isDone,
                                    hostIsResumed = resumed,
                                    hostWasPaused = hostPaused,
                                    requireUnpaused = requireUnpaused,
                                )
                            ) {
                                Log.w(TAG, "Closing MWA scenario ($reason): port=${scenario.port}")
                                scenario.close()
                            }
                        }
                    }

                    val observer = object : DefaultLifecycleObserver {
                        override fun onPause(owner: LifecycleOwner) {
                            hostPaused = true
                            pendingCloseJob?.cancel()
                            pendingCloseJob = null
                        }

                        override fun onResume(owner: LifecycleOwner) {
                            if (hostPaused && !established.isDone) {
                                scheduleDelayedClose(
                                    delayMs = AssociationClosePolicy.RETURN_TO_APP_GRACE_MS,
                                    requireUnpaused = false,
                                    reason = "returned to SolVelt before WebSocket associated",
                                )
                            }
                        }
                    }
                    lifecycleObserver = observer
                    host.lifecycle.addObserver(observer)

                    host.activityResultRegistry.register(
                        "solvelt-seeker-connect-${UUID.randomUUID()}",
                        ActivityResultContracts.StartActivityForResult(),
                    ) { result ->
                        awaitingResult = false
                        Log.d(
                            TAG,
                            "MWA onActivityResult: resultCode=${result.resultCode} hostPaused=$hostPaused " +
                                "establishedDone=${established.isDone}",
                        )
                        if (!established.isDone) {
                            if (!hostPaused) {
                                scheduleDelayedClose(
                                    delayMs = AssociationClosePolicy.EARLY_RESULT_GRACE_MS,
                                    requireUnpaused = true,
                                    reason = "early activity result without wallet focus",
                                )
                            } else if (host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                scheduleDelayedClose(
                                    delayMs = AssociationClosePolicy.RETURN_TO_APP_GRACE_MS,
                                    requireUnpaused = false,
                                    reason = "activity result after return to SolVelt",
                                )
                            }
                        }
                        if (ended) mainHandler.post { launcher?.unregister() }
                    }
                }
            }
            launcher = registered

            onMain {
                try {
                    registered.launch(intent)
                    awaitingResult = true
                } catch (e: ActivityNotFoundException) {
                    throw SeekerConnectException(Code.NO_WALLET_FOUND, "No wallet handles the association intent", e)
                }
            }

            val client = withTimeoutOrNull(config.associationTimeoutMs) { established.awaitMwa() }
                ?: throw SeekerConnectException(
                    Code.ASSOCIATION_FAILED,
                    "No wallet completed association within ${config.associationTimeoutMs} ms",
                )

            withContext(NonCancellable) {
                onMain {
                    pendingCloseJob?.cancel()
                    pendingCloseJob = null
                    timerScope.cancel()
                    lifecycleObserver?.let {
                        host.lifecycle.removeObserver(it)
                        lifecycleObserver = null
                    }
                }
            }

            Log.i(
                TAG,
                "MWA WebSocket associated: port=${scenario.port} " +
                    "proto=${scenario.session.sessionProperties.protocolVersion}",
            )
            return block(SolVeltMwaSeekerWallet(client, scenario.session.sessionProperties.protocolVersion, config))
        } finally {
            withContext(NonCancellable) {
                onMain {
                    pendingCloseJob?.cancel()
                    pendingCloseJob = null
                    timerScope.cancel()
                    lifecycleObserver?.let {
                        host.lifecycle.removeObserver(it)
                        lifecycleObserver = null
                    }
                }
                withTimeoutOrNull(AssociationClosePolicy.CLOSE_TIMEOUT_MS) {
                    runCatching { scenario.close().awaitMwa() }
                }
                launcher?.let {
                    onMain {
                        ended = true
                        if (!awaitingResult) it.unregister()
                    }
                }
            }
        }
    }

    private fun walletFor(baseUri: String, mwaPackages: Set<String>): String? =
        packageManager.resolveActivity(viewIntent(associationUri(Uri.parse(baseUri))), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
            ?.takeIf { it in mwaPackages }

    private fun mwaWallets(): Set<String> = packageManager
        .queryIntentActivities(viewIntent(associationUri(null)), PackageManager.MATCH_DEFAULT_ONLY)
        .map { it.activityInfo.packageName }
        .toSet()

    private fun viewIntent(uri: Uri) = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)

    private fun associationUri(endpointPrefix: Uri?): Uri =
        (endpointPrefix?.buildUpon()?.clearQuery()?.fragment(null)
            ?: Uri.Builder().scheme(AssociationContract.SCHEME_MOBILE_WALLET_ADAPTER))
            .appendEncodedPath(AssociationContract.LOCAL_PATH_SUFFIX)
            .build()

    private companion object {
        const val TAG = "SolVeltWallet"

        val mainHandler = Handler(Looper.getMainLooper())
        val mainDispatcher = Executor(mainHandler::post).asCoroutineDispatcher()

        suspend fun <R> onMain(action: () -> R): R =
            if (Looper.myLooper() == Looper.getMainLooper()) action() else withContext(mainDispatcher) { action() }
    }
}

internal class SolVeltMwaSeekerWallet(
    private val client: MobileWalletAdapterClient,
    private val protocolVersion: ProtocolVersion,
    private val config: SeekerConnectConfig,
) : SeekerWallet {
    private val identityUri = Uri.parse(config.identity.uri)
    private val iconUri = config.identity.icon?.let(Uri::parse)
    private val identityName = config.identity.name

    override suspend fun authorize(
        chain: String?,
        authToken: String?,
        signInPayload: SeekerSignInPayload?,
    ): SeekerAuthorization {
        val targetChain = chain ?: config.chain
        val siws = signInPayload?.toMwa()
        val result = call {
            if (protocolVersion == ProtocolVersion.LEGACY) {
                if (authToken != null) {
                    client.reauthorize(identityUri, iconUri, identityName, authToken)
                } else {
                    @Suppress("DEPRECATION")
                    client.authorize(identityUri, iconUri, identityName, LEGACY_CLUSTERS[targetChain] ?: targetChain)
                }
            } else {
                client.authorize(identityUri, iconUri, identityName, targetChain, authToken, null, null, siws)
            }
        }
        val signInResult = siws?.let { payload ->
            result.signInResult?.let {
                SeekerSignInResult(Base58.encode(it.publicKey), it.publicKey, it.signedMessage, it.signature)
            } ?: signInWithMessage(payload, result.accounts.first().publicKey)
        }
        return SeekerAuthorization(
            accounts = result.accounts.map { SeekerAccount(Base58.encode(it.publicKey), it.publicKey, it.accountLabel) },
            authToken = result.authToken,
            walletUriBase = result.walletUriBase?.toString(),
            signInResult = signInResult,
        )
    }

    override suspend fun deauthorize(authToken: String) {
        call { client.deauthorize(authToken) }
    }

    override suspend fun getCapabilities(): SeekerWalletCapabilities {
        val capabilities = call { client.capabilities }
        return SeekerWalletCapabilities(
            maxMessagesPerRequest = capabilities.maxMessagesPerSigningRequest.takeIf { it > 0 },
            maxTransactionsPerRequest = capabilities.maxTransactionsPerSigningRequest.takeIf { it > 0 },
            supportedTransactionVersions = capabilities.supportedTransactionVersions.toList(),
            features = capabilities.supportedOptionalFeatures.toList(),
            supportsSignAndSendTransactions = capabilities.supportsSignAndSendTransactions,
        )
    }

    @Suppress("DEPRECATION")
    override suspend fun signMessages(addresses: List<String>, payloads: List<ByteArray>): List<ByteArray> =
        call { client.signMessages(payloads.toTypedArray(), addresses.map(Base58::decode).toTypedArray()) }
            .signedPayloads.toList()

    override suspend fun signTransactions(payloads: List<ByteArray>): List<ByteArray> =
        call { client.signTransactions(payloads.toTypedArray()) }.signedPayloads.toList()

    override suspend fun signAndSendTransactions(
        payloads: List<ByteArray>,
        options: SeekerSignAndSendOptions?,
    ): List<ByteArray> = call {
        client.signAndSendTransactions(
            payloads.toTypedArray(),
            options?.minContextSlot,
            options?.commitment,
            options?.skipPreflight,
            options?.maxRetries,
            options?.waitForCommitmentToSendNextTransaction,
        )
    }.signatures.toList()

    private suspend fun signInWithMessage(payload: SignInWithSolana.Payload, account: ByteArray): SeekerSignInResult {
        val address = payload.addressRaw ?: account
        val message = payload.prepareMessage(address).encodeToByteArray()
        val signed = call { client.signMessagesDetached(arrayOf(message), arrayOf(address)) }.messages.first()
        return SeekerSignInResult(Base58.encode(address), address, signed.message, signed.signatures.first())
    }

    private fun SeekerSignInPayload.toMwa() = SignInWithSolana.Payload(
        domain ?: identityUri.host,
        address?.let(Base58::decode),
        statement,
        uri?.let(Uri::parse),
        version,
        chainId,
        nonce,
        issuedAt,
        expirationTime,
        notBefore,
        requestId,
        resources?.map(Uri::parse)?.toTypedArray(),
    )

    private suspend fun <T> call(request: () -> NotifyOnCompleteFuture<T>): T {
        val future = try {
            request()
        } catch (e: IOException) {
            throw SeekerConnectException(Code.SESSION_CLOSED, "The wallet session ended", e)
        }
        return future.awaitMwa()
    }

    private companion object {
        val LEGACY_CLUSTERS = mapOf(
            ProtocolContract.CHAIN_SOLANA_MAINNET to ProtocolContract.CLUSTER_MAINNET_BETA,
            ProtocolContract.CHAIN_SOLANA_TESTNET to ProtocolContract.CLUSTER_TESTNET,
            ProtocolContract.CHAIN_SOLANA_DEVNET to ProtocolContract.CLUSTER_DEVNET,
        )
    }
}

internal suspend fun <T> NotifyOnCompleteFuture<T>.awaitMwa(): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel(true) }
    notifyOnComplete { future ->
        try {
            val value = future.get()
            if (continuation.isActive) continuation.resume(value)
        } catch (e: ExecutionException) {
            if (continuation.isActive) continuation.resumeWithException((e.cause ?: e).toSeekerConnectException())
        } catch (e: CancellationException) {
            if (continuation.isActive) continuation.resumeWithException(e.toSeekerConnectException())
        }
    }
}

internal fun Throwable.toSeekerConnectException(): SeekerConnectException = when (this) {
    is SeekerConnectException -> this
    is JsonRpc20RemoteException -> when (code) {
        ProtocolContract.ERROR_AUTHORIZATION_FAILED ->
            SeekerConnectException(Code.AUTHORIZATION_DECLINED, "The wallet declined authorization", this)
        ProtocolContract.ERROR_NOT_SIGNED, ProtocolContract.ERROR_NOT_SUBMITTED ->
            SeekerConnectException(Code.REQUEST_DECLINED, "The wallet declined the request", this)
        else ->
            SeekerConnectException(Code.WALLET_ERROR, "The wallet reported error $code: $message", this)
    }
    is LocalAssociationScenario.ConnectionFailedException ->
        SeekerConnectException(Code.ASSOCIATION_FAILED, "No wallet completed association", this)
    is IOException, is TimeoutException, is CancellationException ->
        SeekerConnectException(Code.SESSION_CLOSED, "The wallet session ended", this)
    else ->
        SeekerConnectException(Code.WALLET_ERROR, "The wallet request failed: $message", this)
}
