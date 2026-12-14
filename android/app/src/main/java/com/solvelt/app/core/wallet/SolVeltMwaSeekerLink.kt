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
import com.solanamobile.seekerconnect.DEFAULT_FIRST_CONNECT_WALLET_BASE_URI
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

/** Summary of MWA-compatible wallets detected on this device for wallet-aware UX & diagnostics. */
data class InstalledWalletInfo(
    val availability: WalletAvailability = WalletAvailability.NONE,
    val primaryWalletName: String? = null,
    val primaryWalletPackage: String? = null,
    val installedPackages: Set<String> = emptySet(),
) {
    val isPhantomPrimary: Boolean
        get() = primaryWalletPackage == PACKAGE_PHANTOM ||
            (installedPackages.size == 1 && PACKAGE_PHANTOM in installedPackages)

    val isCertifiedSeeker: Boolean
        get() = availability == WalletAvailability.CERTIFIED

    companion object {
        const val PACKAGE_PHANTOM = "app.phantom"
        const val PACKAGE_SOLFLARE = "com.solflare.mobile"
        const val PACKAGE_BACKPACK = "app.backpack.mobile"
        const val PACKAGE_SEEKER = "com.solanamobile.wallet"
        const val PACKAGE_JUPITER = "com.jup.ag.mobile"
        const val PACKAGE_FAKE_WALLET = "com.solana.mobilewalletadapter.fakewallet"

        private val KNOWN_NAMES = mapOf(
            PACKAGE_PHANTOM to "Phantom",
            PACKAGE_SOLFLARE to "Solflare",
            PACKAGE_BACKPACK to "Backpack",
            PACKAGE_SEEKER to "Seeker Wallet",
            PACKAGE_JUPITER to "Jupiter Mobile",
            PACKAGE_FAKE_WALLET to "Fake Wallet",
        )

        fun displayNameForPackage(packageManager: PackageManager, pkg: String): String {
            KNOWN_NAMES[pkg]?.let { return it }
            return runCatching {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Solana Wallet"
        }
    }
}

/**
 * Resolves which MWA endpoint/package to target without calling Android framework classes directly,
 * making wallet-targeting rules pure and unit-testable.
 *
 * Importantly, when [installedMwaPackages] is empty (e.g. OEM package-visibility quirk), this
 * falls back to the generic `solana-wallet:` intent rather than pre-throwing [Code.NO_WALLET_FOUND],
 * letting Android's ActivityManager perform the authoritative dispatch (and throwing
 * `NO_WALLET_FOUND` only if `ActivityNotFoundException` actually occurs).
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
 *
 * Upstream `MwaSeekerLink` closes immediately inside `ActivityResultCallback`. On `singleTask` /
 * React Native wallets like Phantom and on Samsung One UI, Android delivers `RESULT_CANCELED`
 * synchronously on launch and may briefly bounce focus during trampoline → main activity /
 * biometric unlock transitions. Generous grace windows prevent killing the WebSocket while the
 * wallet is still starting up, while users can still cancel immediately via the progress dialog.
 */
internal object AssociationClosePolicy {
    const val EARLY_RESULT_GRACE_MS = 10_000L
    const val RETURN_TO_APP_GRACE_MS = 6_000L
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
 * Fixes real-device failure modes with Phantom, Solflare, Backpack, and Seeker wallets:
 * 1. Waits for `host.lifecycle.withResumed` before launching the wallet intent.
 * 2. Launches the wallet intent FIRST (with automatic generic `solana-wallet:` fallback on
 *    `ActivityNotFoundException`), then starts `LocalAssociationScenario` in the same main-thread
 *    turn so initial fast WebSocket retries aren't wasted before dispatch.
 * 3. Bypasses chooser disambiguation when a single MWA wallet is installed, without pre-aborting
 *    when OEM package queries return empty.
 * 4. Uses generous lifecycle grace timers instead of killing `LocalAssociationScenario` on
 *    `singleTask` `onActivityResult(RESULT_CANCELED)` or trampoline focus bounces.
 * 5. Hardens `authorize` (with automatic SIWS fallback to `signMessagesDetached`) and
 *    `getCapabilities` (non-fatal default fallback if a wallet closes after `authorize`).
 */
class SolVeltMwaSeekerLink internal constructor(
    context: Context,
    private val newScenario: () -> LocalAssociationScenario,
) : SeekerLink<ComponentActivity> {
    constructor(context: Context) : this(context, { LocalAssociationScenario(Scenario.DEFAULT_CLIENT_TIMEOUT_MS) })

    private val packageManager = context.applicationContext.packageManager

    fun inspectInstalledWallets(
        firstConnectWalletBaseUri: String = DEFAULT_FIRST_CONNECT_WALLET_BASE_URI,
    ): InstalledWalletInfo {
        val mwaPackages = mwaWallets()
        val certifiedPkg = walletFor(firstConnectWalletBaseUri, mwaPackages)
        val availability = when {
            certifiedPkg != null -> WalletAvailability.CERTIFIED
            mwaPackages.isNotEmpty() -> WalletAvailability.OTHER
            else -> WalletAvailability.NONE
        }
        val primaryPkg = certifiedPkg ?: mwaPackages.singleOrNull() ?: mwaPackages.firstOrNull {
            it == InstalledWalletInfo.PACKAGE_PHANTOM || it == InstalledWalletInfo.PACKAGE_SOLFLARE
        } ?: mwaPackages.firstOrNull()
        val primaryName = primaryPkg?.let { InstalledWalletInfo.displayNameForPackage(packageManager, it) }
        return InstalledWalletInfo(
            availability = availability,
            primaryWalletName = primaryName,
            primaryWalletPackage = primaryPkg,
            installedPackages = mwaPackages,
        )
    }

    override fun walletAvailability(config: SeekerConnectConfig): WalletAvailability =
        inspectInstalledWallets(config.firstConnectWalletBaseUri).availability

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
        val targetedIntent = LocalAssociationIntentCreator
            .createAssociationIntent(endpointUri, scenario.port, scenario.session)
            .apply {
                target.walletPackage?.let(::setPackage)
            }
        val fallbackGenericIntent = LocalAssociationIntentCreator
            .createAssociationIntent(null, scenario.port, scenario.session)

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
        var establishedRef: NotifyOnCompleteFuture<MobileWalletAdapterClient>? = null
        val timerScope = CoroutineScope(SupervisorJob() + mainDispatcher)
        var lifecycleObserver: DefaultLifecycleObserver? = null

        try {
            // Ensure previous chooser/wallet transitions have settled and host is RESUMED.
            host.lifecycle.withResumed { }

            val established = withContext(NonCancellable) {
                onMain {
                    fun isEstablishedDone(): Boolean = establishedRef?.isDone == true

                    fun scheduleDelayedClose(delayMs: Long, requireUnpaused: Boolean, reason: String) {
                        pendingCloseJob?.cancel()
                        pendingCloseJob = timerScope.launch {
                            delay(delayMs)
                            val resumed = host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                            if (AssociationClosePolicy.shouldCloseScenario(
                                    establishedIsDone = isEstablishedDone(),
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
                            if (hostPaused && !isEstablishedDone()) {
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

                    val registered = host.activityResultRegistry.register(
                        "solvelt-seeker-connect-${UUID.randomUUID()}",
                        ActivityResultContracts.StartActivityForResult(),
                    ) { result ->
                        awaitingResult = false
                        Log.d(
                            TAG,
                            "MWA onActivityResult: resultCode=${result.resultCode} hostPaused=$hostPaused " +
                                "establishedDone=${isEstablishedDone()}",
                        )
                        if (!isEstablishedDone()) {
                            if (!hostPaused) {
                                // `singleTask` wallets (including Phantom) deliver RESULT_CANCELED
                                // synchronously before their UI opens; only close after a generous grace.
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
                    launcher = registered

                    try {
                        registered.launch(targetedIntent)
                        awaitingResult = true
                    } catch (primaryErr: ActivityNotFoundException) {
                        if (target.endpointBaseUri != null || target.walletPackage != null) {
                            Log.w(
                                TAG,
                                "Targeted MWA intent failed (${target.walletPackage}/${target.endpointBaseUri}); " +
                                    "falling back to generic solana-wallet: intent",
                                primaryErr,
                            )
                            try {
                                registered.launch(fallbackGenericIntent)
                                awaitingResult = true
                            } catch (fallbackErr: ActivityNotFoundException) {
                                throw SeekerConnectException(
                                    Code.NO_WALLET_FOUND,
                                    "No Solana wallet handles Mobile Wallet Adapter intents on this device",
                                    fallbackErr,
                                )
                            }
                        } else {
                            throw SeekerConnectException(
                                Code.NO_WALLET_FOUND,
                                "No Solana wallet handles Mobile Wallet Adapter intents on this device",
                                primaryErr,
                            )
                        }
                    }

                    // Start WebSocket backoff right after ActivityManager receives the launch intent,
                    // in the same main-thread turn so callbacks always see non-null establishedRef.
                    scenario.start().also { establishedRef = it }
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

    private fun mwaWallets(): Set<String> {
        val browsable = packageManager
            .queryIntentActivities(viewIntent(associationUri(null)), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()
        if (browsable.isNotEmpty()) return browsable

        // Fallback query without MATCH_DEFAULT_ONLY / BROWSABLE in case of OEM profile quirks.
        return packageManager
            .queryIntentActivities(Intent(Intent.ACTION_VIEW, associationUri(null)), 0)
            .map { it.activityInfo.packageName }
            .toSet()
    }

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
        val result = if (protocolVersion == ProtocolVersion.LEGACY) {
            call {
                if (authToken != null) {
                    client.reauthorize(identityUri, iconUri, identityName, authToken)
                } else {
                    @Suppress("DEPRECATION")
                    client.authorize(identityUri, iconUri, identityName, LEGACY_CLUSTERS[targetChain] ?: targetChain)
                }
            }
        } else if (siws != null) {
            try {
                call {
                    client.authorize(identityUri, iconUri, identityName, targetChain, authToken, null, null, siws)
                }
            } catch (e: SeekerConnectException) {
                // Some wallets (including certain Phantom versions) reject inline SIWS payloads with
                // a protocol error; fall back to plain authorize + signMessagesDetached in the same session.
                if (e.code == Code.WALLET_ERROR) {
                    Log.w(TAG, "Native SIWS authorize failed (${e.message}); falling back to authorize + signMessagesDetached")
                    call {
                        client.authorize(identityUri, iconUri, identityName, targetChain, authToken, null, null, null)
                    }
                } else {
                    throw e
                }
            }
        } else {
            call {
                client.authorize(identityUri, iconUri, identityName, targetChain, authToken, null, null, null)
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
        return try {
            val capabilities = call { client.capabilities }
            SeekerWalletCapabilities(
                maxMessagesPerRequest = capabilities.maxMessagesPerSigningRequest.takeIf { it > 0 },
                maxTransactionsPerRequest = capabilities.maxTransactionsPerSigningRequest.takeIf { it > 0 },
                supportedTransactionVersions = capabilities.supportedTransactionVersions.toList(),
                features = capabilities.supportedOptionalFeatures.toList(),
                supportsSignAndSendTransactions = capabilities.supportsSignAndSendTransactions,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never fail an already-approved authorize() session if a wallet closes or rejects get_capabilities.
            Log.w(TAG, "getCapabilities failed after authorize; using safe defaults", e)
            SeekerWalletCapabilities(
                maxMessagesPerRequest = 1,
                maxTransactionsPerRequest = 1,
                supportedTransactionVersions = listOf("legacy", 0),
                features = emptyList(),
                supportsSignAndSendTransactions = true,
            )
        }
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
        const val TAG = "SolVeltWallet"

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
