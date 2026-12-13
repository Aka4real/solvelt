package com.solvelt.app.feature.lensrug

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.wallet.WalletUiState

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LensRugScreen(
    uiState: LensRugUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onToggleScanner: (Boolean) -> Unit,
    onInspectMint: (mint: String, sourceLabel: String) -> Unit,
    onOpenPasteDialog: () -> Unit,
    onDismissPasteDialog: () -> Unit,
    onPasteInputChange: (String) -> Unit,
    onSubmitPaste: (String) -> Unit,
    onSelectQuickBuyAmount: (Long) -> Unit,
    onQuickBuyClick: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CameraXScanner(
            activeMint = uiState.activeMint,
            isExpanded = uiState.scannerExpanded,
            showPasteDialog = uiState.showPasteDialog,
            pasteInput = uiState.pasteInput,
            onToggleExpanded = onToggleScanner,
            onMintDetected = onInspectMint,
            onOpenPasteDialog = onOpenPasteDialog,
            onDismissPasteDialog = onDismissPasteDialog,
            onPasteInputChange = onPasteInputChange,
            onSubmitPaste = onSubmitPaste,
        )

        if (uiState.sourceNotice != null && uiState.activeMint != null) {
            Text(
                text = "Source: ${uiState.sourceNotice}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (uiState.xrayError != null) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = uiState.xrayError,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onDismissError) {
                        Text("Dismiss")
                    }
                }
            }
        }

        if (uiState.xrayLoading) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                    Column {
                        Text("Running Forensic X-Ray…", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Checking CoinGecko RWA whitelist, authorities, holders & anomalous trades",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val xray = uiState.xrayResult
        if (xray != null) {
            ConvictionCard(
                xray = xray,
                cluster = cluster,
                wallet = wallet,
                quickBuyAmountUsdc = uiState.quickBuyAmountUsdc,
                quickBuySlippageBps = uiState.quickBuySlippageBps,
                quickBuyBusy = uiState.quickBuyBusy,
                quickBuyBusyLabel = uiState.quickBuyBusyLabel,
                quickBuyQuote = uiState.quickBuyQuote,
                quickBuySignature = uiState.quickBuySignature,
                quickBuyExplorerUrl = uiState.quickBuyExplorerUrl,
                quickBuyError = uiState.quickBuyError,
                onSelectQuickBuyAmount = onSelectQuickBuyAmount,
                onQuickBuyClick = onQuickBuyClick,
            )
        } else if (!uiState.xrayLoading) {
            CoinGeckoAttributionChip(isOnchainDex = true)
        }
    }
}
