package com.solvelt.app.feature.tapsettle

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TreasurySweepSheet(
    sweepState: TreasurySweepUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    todayVerifiedCount: Int,
    todayVerifiedUsdcTotal: Double,
    onSelectPercent: (Int) -> Unit,
    onAmountUsdcChange: (String) -> Unit,
    onSelectAsset: (String) -> Unit,
    onRefreshQuote: () -> Unit,
    onExecuteMainnetSweep: () -> Unit,
    onExecuteDevnetVaultSweep: () -> Unit,
    onSwitchToMainnet: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val uriHandler = LocalUriHandler.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val selectedAsset = sweepState.assets.firstOrNull { it.mint == sweepState.selectedMint }
        ?: sweepState.assets.firstOrNull()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Shift Treasury Auto-Sweep",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Sweep settled register revenue into CoinGecko-verified RWAs or SOL",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Close")
                }
            }

            // Today's Verified Register Summary
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = sem.successContainer.copy(alpha = 0.72f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (todayVerifiedUsdcTotal > 0.0) {
                                "$todayVerifiedCount verified receipts today"
                            } else {
                                "Shift preview ready (no today receipts yet)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = sem.onSuccessContainer,
                        )
                        Text(
                            text = if (todayVerifiedUsdcTotal > 0.0) {
                                "$${String.format(Locale.US, "%.2f", todayVerifiedUsdcTotal)} USDC settled"
                            } else {
                                "Using 25.00 USDC sample register allocation"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = sem.onSuccessContainer.copy(alpha = 0.85f),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (cluster == ClusterConfig.DEVNET) sem.sandboxContainer else sem.success,
                    ) {
                        Text(
                            text = if (cluster == ClusterConfig.DEVNET) "DEVNET" else "MAINNET",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (cluster == ClusterConfig.DEVNET) sem.onSandboxContainer else sem.onSuccess,
                        )
                    }
                }
            }

            // Split Percentage Chips + Custom USDC Input
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Register Allocation Split",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(20, 30, 50, 100)) { pct ->
                        FilterChip(
                            selected = sweepState.selectedPercent == pct,
                            onClick = { onSelectPercent(pct) },
                            label = { Text("$pct% Sweep") },
                            modifier = Modifier.heightIn(min = 42.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = sweepState.amountUsdcInput,
                    onValueChange = onAmountUsdcChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    label = { Text("USDC Amount to Sweep") },
                    suffix = { Text("USDC", fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    trailingIcon = {
                        TextButton(
                            onClick = onRefreshQuote,
                            enabled = !sweepState.isBusy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Quote")
                        }
                    },
                )
            }

            // CoinGecko RWA Whitelist Destination Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Verified RWA Whitelist & SOL Destination",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (sweepState.loadingAssets && sweepState.assets.isEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                        Text(
                            text = "Loading CoinGecko /rwas/solana whitelist…",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(sweepState.assets, key = { it.mint }) { asset ->
                            val selected = asset.mint == (selectedAsset?.mint ?: "")
                            Surface(
                                onClick = { onSelectAsset(asset.mint) },
                                enabled = !sweepState.isBusy,
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.65f),
                                ),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .width(142.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TokenAvatarBadge(
                                            symbol = asset.symbol,
                                            isRwa = asset.isRwa,
                                            isNativeSol = asset.mint == SolanaPda.SOL_MINT_BASE58,
                                            size = 30.dp,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (asset.isRwa) sem.successContainer else cs.secondaryContainer,
                                        ) {
                                            Text(
                                                text = if (asset.isRwa) "RWA ✓" else "NATIVE",
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (asset.isRwa) sem.onSuccessContainer else cs.onSecondaryContainer,
                                            )
                                        }
                                    }
                                    Text(
                                        text = asset.symbol,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                    )
                                    Text(
                                        text = asset.issuerName.ifBlank { asset.name },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val priceStr = asset.priceUsd?.let {
                                        "$${String.format(Locale.US, "%.2f", it)}"
                                    } ?: "Market Quote"
                                    val deltaStr = asset.priceChange24hPct?.let {
                                        " (${String.format(Locale.US, "%+.1f%%", it)})"
                                    }.orEmpty()
                                    Text(
                                        text = "$priceStr$deltaStr",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                CoinGeckoAttributionChip(isOnchainDex = false)
            }

            // Jupiter V2 Swap Preview Card
            sweepState.quote?.let { quote ->
                val targetSymbol = selectedAsset?.symbol ?: "ASSET"
                val decimals = selectedAsset?.decimals ?: 6
                val minOutFormatted = TapSettleStateMachine.formatRawTokenAmount(quote.minOutAtomic, decimals)
                val expOutFormatted = TapSettleStateMachine.formatRawTokenAmount(quote.expectedOutAtomic, decimals)

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Jupiter Swap V2 (${quote.router ?: "Metis"})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (cluster == ClusterConfig.DEVNET) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = sem.sandboxContainer,
                                ) {
                                    Text(
                                        text = "MAINNET PREVIEW",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = sem.onSandboxContainer,
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("Expected Output", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                Text(
                                    text = "$expOutFormatted $targetSymbol",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Min Guaranteed (100 bps)", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                Text(
                                    text = "$minOutFormatted $targetSymbol",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = sem.success,
                                )
                            }
                        }
                    }
                }
            }

            if (sweepState.errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.errorContainer,
                ) {
                    Text(
                        text = sweepState.errorMessage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onErrorContainer,
                    )
                }
            }

            if (sweepState.statusMessage != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = sem.successContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = sweepState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = sem.onSuccessContainer,
                        )
                        sweepState.signature?.let { sig ->
                            Text(
                                text = "Tx: ${shortenAddress(sig, 8, 8)}",
                                style = SolVeltTextStyles.Address,
                                color = sem.onSuccessContainer,
                            )
                        }
                        sweepState.explorerUrl?.let { url ->
                            TextButton(
                                onClick = { uriHandler.openUri(url) },
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text("View Verified Sweep on Explorer")
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

            if (cluster == ClusterConfig.MAINNET) {
                Button(
                    onClick = onExecuteMainnetSweep,
                    enabled = !sweepState.isBusy && connectedPubkey != null,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                ) {
                    if (sweepState.isBusy) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(sweepState.busyLabel ?: "Executing RWA Sweep…")
                    } else {
                        VaultSweepGlyph(tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (connectedPubkey != null) {
                                "Sign & Sweep to ${selectedAsset?.symbol ?: "RWA"}"
                            } else {
                                "Connect Wallet Above First"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                // Devnet Sandbox: real Devnet USDC Vault Sweep + 1-tap Switch to Mainnet for live RWA swaps
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onExecuteDevnetVaultSweep,
                        enabled = !sweepState.isBusy && connectedPubkey != null,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp),
                    ) {
                        if (sweepState.isBusy) {
                            LoadingIndicator(modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(sweepState.busyLabel ?: "Sweeping Devnet USDC…")
                        } else {
                            VaultSweepGlyph(tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            val targetVault = sweepState.vaultRecipientDisplay.ifBlank { "Vault" }
                            Text(
                                text = if (connectedPubkey != null) {
                                    "Sweep ${sweepState.amountUsdcInput.ifBlank { "25" }} USDC to $targetVault (Devnet)"
                                } else {
                                    "Connect Wallet Above First"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onSwitchToMainnet,
                        enabled = !sweepState.isBusy,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Switch to Mainnet for Live ${selectedAsset?.symbol ?: "RWA"} Swap")
                    }
                }
            }
        }
    }
}
