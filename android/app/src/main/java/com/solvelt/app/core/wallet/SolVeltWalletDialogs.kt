package com.solvelt.app.core.wallet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectException.Code
import com.solanamobile.seekerconnect.SeekerConnectPresenter
import com.solvelt.app.core.cluster.ClusterConfig

/**
 * Wallet-aware [SeekerConnectPresenter] that adapts progress & error dialogs to the actual wallet
 * installed on the device (Seeker Wallet, Phantom, Solflare, Backpack, etc.) instead of showing
 * hardcoded "We can't find your Seeker" copy on devices running Phantom.
 */
class SolVeltWalletDialogState(
    private val currentWalletInfo: () -> InstalledWalletInfo,
    private val currentCluster: () -> ClusterConfig,
) : SeekerConnectPresenter {
    internal var shown: Shown? by mutableStateOf(null)

    override fun interactionStarted(cancel: () -> Unit): () -> Unit {
        val info = currentWalletInfo()
        val progress = Shown.Progress(
            walletName = info.primaryWalletName,
            isCertifiedSeeker = info.isCertifiedSeeker,
            cancel = cancel,
        )
        shown = progress
        return { if (shown === progress) shown = null }
    }

    override fun interactionFailed(error: SeekerConnectException) {
        if (error.code == Code.CANCELLED) {
            shown = null
            return
        }
        val info = currentWalletInfo()
        val cluster = currentCluster()
        shown = Shown.Error(
            code = error.code,
            detail = error.message,
            walletName = info.primaryWalletName,
            isPhantomPrimary = info.isPhantomPrimary,
            isCertifiedSeeker = info.isCertifiedSeeker,
            cluster = cluster,
        )
    }

    fun dismiss() {
        (shown as? Shown.Progress)?.cancel?.invoke()
        shown = null
    }

    internal sealed interface Shown {
        class Progress(
            val walletName: String?,
            val isCertifiedSeeker: Boolean,
            val cancel: () -> Unit,
        ) : Shown

        class Error(
            val code: Code,
            val detail: String?,
            val walletName: String?,
            val isPhantomPrimary: Boolean,
            val isCertifiedSeeker: Boolean,
            val cluster: ClusterConfig,
        ) : Shown
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SolVeltWalletDialogs(
    state: SolVeltWalletDialogState,
    onRetryConnect: () -> Unit,
    onSwitchToMainnetAndRetry: () -> Unit,
) {
    when (val shown = state.shown) {
        is SolVeltWalletDialogState.Shown.Progress -> {
            val walletLabel = when {
                shown.isCertifiedSeeker -> "Seeker Wallet"
                !shown.walletName.isNullOrBlank() -> shown.walletName
                else -> "your Solana wallet"
            }
            Dialog(onDismissRequest = state::dismiss) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(44.dp))
                        Text(
                            text = "Continue in $walletLabel",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Approve the connection request in $walletLabel. If the wallet is locked, unlock it to continue.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = state::dismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }

        is SolVeltWalletDialogState.Shown.Error -> {
            val walletLabel = when {
                shown.isCertifiedSeeker -> "Seeker Wallet"
                !shown.walletName.isNullOrBlank() -> shown.walletName
                else -> "Solana wallet"
            }
            val showDevnetMainnetHint = shown.cluster == ClusterConfig.DEVNET &&
                !shown.isCertifiedSeeker &&
                shown.code != Code.NO_WALLET_FOUND

            val (title, body) = walletErrorCopy(
                code = shown.code,
                walletLabel = walletLabel,
                isPhantom = shown.isPhantomPrimary,
                cluster = shown.cluster,
            )

            Dialog(onDismissRequest = state::dismiss) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (showDevnetMainnetHint) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Text(
                                    text = if (shown.isPhantomPrimary) {
                                        "Devnet Tip: In Phantom, open Settings → Developer Settings → enable Testnet Mode, or switch SolVelt to Mainnet below."
                                    } else {
                                        "Devnet Tip: Make sure Devnet/Testnet mode is enabled in $walletLabel, or switch SolVelt to Mainnet below."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (showDevnetMainnetHint) {
                                Button(
                                    onClick = {
                                        state.dismiss()
                                        onSwitchToMainnetAndRetry()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Switch to Mainnet & Connect")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = state::dismiss,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Close")
                                }
                                if (shown.code != Code.NO_WALLET_FOUND) {
                                    Button(
                                        onClick = {
                                            state.dismiss()
                                            onRetryConnect()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("Try Again")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        null -> Unit
    }
}

internal fun walletErrorCopy(
    code: Code,
    walletLabel: String,
    isPhantom: Boolean,
    cluster: ClusterConfig,
): Pair<String, String> = when (code) {
    Code.NO_WALLET_FOUND ->
        "No Solana Wallet Found" to
            "Install a Mobile Wallet Adapter wallet (such as Phantom, Solflare, Backpack, or Seeker Wallet) and try again."
    Code.ASSOCIATION_FAILED ->
        "Could Not Reach $walletLabel" to
            "Make sure $walletLabel is unlocked. If it was already open in the background, swipe it closed from Recent Apps and tap Try Again."
    Code.AUTHORIZATION_DECLINED ->
        "Connection Declined" to if (cluster == ClusterConfig.DEVNET && isPhantom) {
            "Phantom declined the Devnet connection. Enable Testnet Mode in Phantom or switch SolVelt to Mainnet."
        } else {
            "You declined the connection request in $walletLabel."
        }
    Code.REQUEST_DECLINED ->
        "Request Declined" to "You declined the request in $walletLabel."
    Code.SESSION_CLOSED ->
        "Wallet Session Closed" to if (cluster == ClusterConfig.DEVNET && isPhantom) {
            "Phantom closed the Devnet session before completing. Enable Testnet Mode in Phantom or switch SolVelt to Mainnet."
        } else {
            "The connection to $walletLabel closed before completing. Nothing was broadcast."
        }
    Code.CANCELLED, Code.WALLET_ERROR ->
        "Wallet Connection Issue" to
            "$walletLabel returned an unexpected error. Make sure the wallet is unlocked and updated to the latest version."
}
