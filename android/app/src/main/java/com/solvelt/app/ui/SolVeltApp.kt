package com.solvelt.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solvelt.app.TestTxState
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.wallet.WalletUiState

private enum class Tab(val title: String, val glyph: String) {
    TapSettle("TapSettle", "◎"),
    LensRug("LensRug", "⌕"),
    Pulse("Pulse", "∿"),
}

@Composable
fun SolVeltApp(
    wallet: WalletUiState,
    cluster: ClusterConfig,
    testTx: TestTxState,
    onSelectCluster: (ClusterConfig) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
    onTestSignAndBroadcast: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = Tab.entries

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClusterTogglePill(
                selected = cluster,
                onSelect = onSelectCluster,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = index == selectedTab,
                        onClick = { selectedTab = index },
                        icon = { Text(tab.glyph, style = MaterialTheme.typography.titleMedium) },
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

            when (tabs[selectedTab]) {
                Tab.TapSettle -> {
                    PlaceholderTab("TapSettle", "USDC invoicing and tap-to-settle. Coming in a later phase.")
                    DevnetTestCard(cluster, wallet, testTx, onTestSignAndBroadcast)
                }
                Tab.LensRug -> PlaceholderTab("LensRug", "Token safety lens. Coming in a later phase.")
                Tab.Pulse -> PlaceholderTab("Pulse", "Market pulse. Coming in a later phase.")
            }
        }
    }
}

/** Top pill toggling between Devnet Sandbox and Mainnet. */
@Composable
fun ClusterTogglePill(
    selected: ClusterConfig,
    onSelect: (ClusterConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = ClusterConfig.entries
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(option.label)
            }
        }
    }
}

@Composable
private fun WalletCard(
    wallet: WalletUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val pubkey = when (wallet) {
                is WalletUiState.Connected -> wallet.pubkey
                is WalletUiState.Signing -> wallet.pubkey
                is WalletUiState.Error -> wallet.pubkey
                WalletUiState.Disconnected -> null
            }

            if (pubkey == null) {
                SeekerConnectButton(onClick = onConnect)
            } else {
                Text(
                    text = "Connected: ${pubkey.take(4)}…${pubkey.takeLast(4)}",
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = wallet !is WalletUiState.Signing,
                ) { Text("Disconnect") }
            }

            when (wallet) {
                is WalletUiState.Signing -> Text("Waiting for wallet…", style = MaterialTheme.typography.bodySmall)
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

    Card(modifier = Modifier.fillMaxWidth()) {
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
            )
            Button(onClick = onRun, enabled = canRun) { Text("Test Devnet Sign & Broadcast") }
            if (cluster != ClusterConfig.DEVNET) {
                Text("Switch to Devnet Sandbox to run this test.", style = MaterialTheme.typography.bodySmall)
            }

            when (testTx) {
                TestTxState.Idle -> Unit
                is TestTxState.Working -> Text(testTx.step, style = MaterialTheme.typography.bodySmall)
                is TestTxState.Failure -> Text(
                    testTx.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                is TestTxState.Success -> {
                    Text("Confirmed submission. Signature:", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = testTx.signature,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { uriHandler.openUri(testTx.explorerUrl) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceholderTab(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
