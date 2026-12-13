package com.solvelt.app.ui

import android.content.ClipData
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solvelt.app.SolVeltTab
import com.solvelt.app.TestTxState
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.lensrug.LensRugScreen
import com.solvelt.app.feature.lensrug.LensRugUiState
import com.solvelt.app.feature.pulse.PulseScreen
import com.solvelt.app.feature.pulse.PulseUiState
import com.solvelt.app.feature.tapsettle.MerchantTargetMode
import com.solvelt.app.feature.tapsettle.TapSettleMode
import com.solvelt.app.feature.tapsettle.TapSettleScreen
import com.solvelt.app.feature.tapsettle.TapSettleUiState
import com.solvelt.app.ui.components.ClusterTogglePill
import com.solvelt.app.ui.components.LensRugIcon
import com.solvelt.app.ui.components.PulseIcon
import com.solvelt.app.ui.components.SplitActionButton
import com.solvelt.app.ui.components.TapSettleIcon
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class TapSettleCallbacks(
    val onSelectMode: (TapSettleMode) -> Unit = {},
    val onRefreshRates: () -> Unit = {},
    val onSelectCurrency: (FiatCurrency) -> Unit = {},
    val onKeypadPress: (String) -> Unit = {},
    val onSelectPreset: (Long) -> Unit = {},
    val onSelectMerchantMode: (MerchantTargetMode) -> Unit = {},
    val onCustomMerchantChange: (String) -> Unit = {},
    val onCreateInvoice: () -> Unit = {},
    val onSimulateTapCheckout: () -> Unit = {},
    val onOpenQrScanner: () -> Unit = {},
    val onDismissQrScanner: () -> Unit = {},
    val onManualUriChange: (String) -> Unit = {},
    val onIngestUri: (String) -> Unit = {},
    val onRefreshBuyerTokens: () -> Unit = {},
    val onSelectBuyerToken: (LiquidTokenDto) -> Unit = {},
    val onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit = { _, _ -> },
    val onSwitchToDemoMerchant: () -> Unit = {},
    val onRequestQuote: () -> Unit = {},
    val onPayInvoice: () -> Unit = {},
    val onExternalSigChange: (String) -> Unit = {},
    val onVerifyExternalSig: (String) -> Unit = {},
    val onRetryVerify: () -> Unit = {},
    val onResetInvoice: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

data class LensRugCallbacks(
    val onToggleScanner: (Boolean) -> Unit = {},
    val onInspectMint: (mint: String, sourceLabel: String) -> Unit = { _, _ -> },
    val onOpenPasteDialog: () -> Unit = {},
    val onDismissPasteDialog: () -> Unit = {},
    val onPasteInputChange: (String) -> Unit = {},
    val onSubmitPaste: (String) -> Unit = {},
    val onSelectQuickBuyAmount: (Long) -> Unit = {},
    val onQuickBuyClick: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

data class PulseCallbacks(
    val onRefresh: () -> Unit = {},
    val onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit = { _, _ -> },
    val onSyncWidget: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun SolVeltApp(
    wallet: WalletUiState,
    cluster: ClusterConfig,
    testTx: TestTxState,
    selectedTab: SolVeltTab = SolVeltTab.TapSettle,
    onSelectTab: (SolVeltTab) -> Unit = {},
    tapSettle: TapSettleUiState = TapSettleUiState(),
    tapSettleCallbacks: TapSettleCallbacks = TapSettleCallbacks(),
    lensRug: LensRugUiState = LensRugUiState(),
    lensRugCallbacks: LensRugCallbacks = LensRugCallbacks(),
    pulse: PulseUiState = PulseUiState(),
    pulseCallbacks: PulseCallbacks = PulseCallbacks(),
    onSelectCluster: (ClusterConfig) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
    onTestSignAndBroadcast: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = SolVeltTab.entries
    val motion = MaterialTheme.motionScheme

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ClusterTogglePill(
                selected = cluster,
                onSelect = onSelectCluster,
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selectedTab,
                        onClick = { onSelectTab(tab) },
                        icon = {
                            when (tab) {
                                SolVeltTab.TapSettle -> TapSettleIcon()
                                SolVeltTab.LensRug -> LensRugIcon()
                                SolVeltTab.Pulse -> PulseIcon()
                            }
                        },
                        label = { Text(tab.title) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WalletCard(
                wallet = wallet,
                onConnect = onConnect,
                onDisconnect = onDisconnect,
                onDismissError = onDismissError,
            )

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(motion.fastEffectsSpec()) +
                        slideInHorizontally(motion.defaultSpatialSpec()) { it / 8 * direction }) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) +
                            slideOutHorizontally(motion.defaultSpatialSpec()) { -it / 8 * direction })
                },
                label = "tabContent",
            ) { tab ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (tab) {
                        SolVeltTab.TapSettle -> {
                            TapSettleScreen(
                                uiState = tapSettle,
                                cluster = cluster,
                                wallet = wallet,
                                onSelectMode = tapSettleCallbacks.onSelectMode,
                                onRefreshRates = tapSettleCallbacks.onRefreshRates,
                                onSelectCurrency = tapSettleCallbacks.onSelectCurrency,
                                onKeypadPress = tapSettleCallbacks.onKeypadPress,
                                onSelectPreset = tapSettleCallbacks.onSelectPreset,
                                onSelectMerchantMode = tapSettleCallbacks.onSelectMerchantMode,
                                onCustomMerchantChange = tapSettleCallbacks.onCustomMerchantChange,
                                onCreateInvoice = tapSettleCallbacks.onCreateInvoice,
                                onSimulateTapCheckout = tapSettleCallbacks.onSimulateTapCheckout,
                                onOpenQrScanner = tapSettleCallbacks.onOpenQrScanner,
                                onDismissQrScanner = tapSettleCallbacks.onDismissQrScanner,
                                onManualUriChange = tapSettleCallbacks.onManualUriChange,
                                onIngestUri = tapSettleCallbacks.onIngestUri,
                                onRefreshBuyerTokens = tapSettleCallbacks.onRefreshBuyerTokens,
                                onSelectBuyerToken = tapSettleCallbacks.onSelectBuyerToken,
                                onVerifyTokenInLensRug = tapSettleCallbacks.onVerifyTokenInLensRug,
                                onSwitchToDemoMerchant = tapSettleCallbacks.onSwitchToDemoMerchant,
                                onRequestQuote = tapSettleCallbacks.onRequestQuote,
                                onPayInvoice = tapSettleCallbacks.onPayInvoice,
                                onExternalSigChange = tapSettleCallbacks.onExternalSigChange,
                                onVerifyExternalSig = tapSettleCallbacks.onVerifyExternalSig,
                                onRetryVerify = tapSettleCallbacks.onRetryVerify,
                                onResetInvoice = tapSettleCallbacks.onResetInvoice,
                                onDismissError = tapSettleCallbacks.onDismissError,
                            )
                            CollapsibleDevnetTestCard(cluster, wallet, testTx, onTestSignAndBroadcast)
                        }
                        SolVeltTab.LensRug -> {
                            LensRugScreen(
                                uiState = lensRug,
                                cluster = cluster,
                                wallet = wallet,
                                onToggleScanner = lensRugCallbacks.onToggleScanner,
                                onInspectMint = lensRugCallbacks.onInspectMint,
                                onOpenPasteDialog = lensRugCallbacks.onOpenPasteDialog,
                                onDismissPasteDialog = lensRugCallbacks.onDismissPasteDialog,
                                onPasteInputChange = lensRugCallbacks.onPasteInputChange,
                                onSubmitPaste = lensRugCallbacks.onSubmitPaste,
                                onSelectQuickBuyAmount = lensRugCallbacks.onSelectQuickBuyAmount,
                                onQuickBuyClick = lensRugCallbacks.onQuickBuyClick,
                                onDismissError = lensRugCallbacks.onDismissError,
                            )
                        }
                        SolVeltTab.Pulse -> {
                            PulseScreen(
                                uiState = pulse,
                                wallet = wallet,
                                cluster = cluster,
                                onRefresh = pulseCallbacks.onRefresh,
                                onOpenTokenInLensRug = pulseCallbacks.onOpenTokenInLensRug,
                                onSyncWidget = pulseCallbacks.onSyncWidget,
                                onDismissError = pulseCallbacks.onDismissError,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WalletCard(
    wallet: WalletUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val pubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Disconnected, WalletUiState.Connecting -> null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(motion.defaultSpatialSpec()),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = pubkey,
                transitionSpec = {
                    (fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f)) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastEffectsSpec(), targetScale = 0.92f))
                },
                label = "walletAction",
            ) { key ->
                if (key == null) {
                    SeekerConnectButton(
                        onClick = onConnect,
                        enabled = wallet !is WalletUiState.Connecting,
                    )
                } else {
                    ConnectedActions(
                        pubkey = key,
                        busy = wallet is WalletUiState.Signing,
                        onDisconnect = onDisconnect,
                    )
                }
            }

            when (wallet) {
                WalletUiState.Connecting -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                    Text("Connecting wallet…", style = MaterialTheme.typography.bodySmall)
                }
                is WalletUiState.Signing -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                    Text("Waiting for wallet…", style = MaterialTheme.typography.bodySmall)
                }
                is WalletUiState.Error -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = wallet.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = onDismissError) { Text("Dismiss") }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun ConnectedActions(
    pubkey: String,
    busy: Boolean,
    onDisconnect: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500)
            copied = false
        }
    }

    val short = "${pubkey.take(4)}…${pubkey.takeLast(4)}"
    SplitActionButton(
        label = if (copied) "Copied" else "Connected · $short",
        onClick = {
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Wallet address", pubkey))) }
            copied = true
        },
        enabled = !busy,
        menuContentDescription = "Wallet actions",
        menuContent = { dismiss ->
            DropdownMenuItem(
                text = { Text("Copy address") },
                onClick = {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Wallet address", pubkey))) }
                    copied = true
                    dismiss()
                },
            )
            DropdownMenuItem(
                text = { Text("Disconnect") },
                colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
                onClick = {
                    dismiss()
                    onDisconnect()
                },
            )
        },
    )
}

@Composable
private fun CollapsibleDevnetTestCard(
    cluster: ClusterConfig,
    wallet: WalletUiState,
    testTx: TestTxState,
    onRun: () -> Unit,
) {
    if (cluster != ClusterConfig.DEVNET && testTx == TestTxState.Idle) return
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.align(Alignment.Start),
        ) {
            Text(
                text = if (expanded) "Hide Wallet Spine Diagnostic" else "Wallet Spine Diagnostic (Devnet 0.0001 SOL)",
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (expanded || testTx != TestTxState.Idle) {
            DevnetTestCard(cluster, wallet, testTx, onRun)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DevnetTestCard(
    cluster: ClusterConfig,
    wallet: WalletUiState,
    testTx: TestTxState,
    onRun: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val canRun = cluster == ClusterConfig.DEVNET &&
        wallet is WalletUiState.Connected &&
        testTx !is TestTxState.Working

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Wallet spine check (temporary)", style = MaterialTheme.typography.titleSmall)
            Text(
                "Sends 0.0001 SOL from your wallet to itself on Devnet, signed with signTransactions and broadcast by the app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onRun,
                shapes = ButtonDefaults.shapes(),
                enabled = canRun,
            ) {
                Text("Test Devnet Sign & Broadcast")
            }
            if (cluster != ClusterConfig.DEVNET) {
                Text(
                    "Switch to Devnet Sandbox to run this test.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (testTx) {
                TestTxState.Idle -> Unit
                is TestTxState.Working -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                    Text(testTx.step, style = MaterialTheme.typography.bodySmall)
                }
                is TestTxState.Failure -> Text(
                    testTx.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                is TestTxState.Success -> {
                    Text(
                        "Submitted. Signature:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.semantic.success,
                    )
                    Text(
                        text = testTx.signature,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        style = SolVeltTextStyles.Address,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { uriHandler.openUri(testTx.explorerUrl) },
                    )
                }
            }
        }
    }
}

@Preview(name = "Disconnected Light", showBackground = true)
@Preview(name = "Disconnected Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SolVeltAppDisconnectedPreview() {
    SolVeltTheme {
        SolVeltApp(
            wallet = WalletUiState.Disconnected,
            cluster = ClusterConfig.DEVNET,
            testTx = TestTxState.Idle,
            onSelectCluster = {},
            onConnect = {},
            onDisconnect = {},
            onDismissError = {},
            onTestSignAndBroadcast = {},
        )
    }
}

@Preview(name = "Connected Success Light", showBackground = true)
@Preview(name = "Connected Success Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SolVeltAppConnectedPreview() {
    SolVeltTheme {
        SolVeltApp(
            wallet = WalletUiState.Connected(
                pubkey = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                authToken = "preview-token",
            ),
            cluster = ClusterConfig.DEVNET,
            testTx = TestTxState.Success(
                signature = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
                explorerUrl = "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW?cluster=devnet",
            ),
            onSelectCluster = {},
            onConnect = {},
            onDisconnect = {},
            onDismissError = {},
            onTestSignAndBroadcast = {},
        )
    }
}
