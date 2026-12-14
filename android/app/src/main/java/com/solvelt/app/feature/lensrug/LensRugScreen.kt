package com.solvelt.app.feature.lensrug

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.SolanaRwaMarketItemDto
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.ui.ShimmerPlaceholder
import com.solvelt.app.core.wallet.WalletUiState
import java.util.Locale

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

        LiveVerifiedRwasStrip(
            rwaMarkets = uiState.rwaMarkets,
            loading = uiState.rwaMarketsLoading,
            activeMint = uiState.activeMint,
            onInspectMint = onInspectMint,
        )

        if (uiState.xrayLoading) {
            LensRugShimmerCard()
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
            LensRugIdleGuideCard()
            CoinGeckoAttributionChip(isOnchainDex = true)
        }
    }
}

@Composable
private fun LensRugIdleGuideCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Instant 4-Pillar Forensic X-Ray",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Tap any Verified RWA above, pick a preset, paste a mint/DEX link, or share a token screenshot to SolVelt to inspect:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ForensicGuideBadge("RWA Whitelist", Modifier.weight(1f))
                ForensicGuideBadge("Mint & Freeze", Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ForensicGuideBadge("Top-10 Holders", Modifier.weight(1f))
                ForensicGuideBadge("Wash-Trade Scan", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ForensicGuideBadge(
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Text(
            text = "✓ $label",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun LiveVerifiedRwasStrip(
    rwaMarkets: List<SolanaRwaMarketItemDto>,
    loading: Boolean,
    activeMint: String?,
    onInspectMint: (mint: String, sourceLabel: String) -> Unit,
) {
    if (!loading && rwaMarkets.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Live Verified Solana RWAs",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "CoinGecko Whitelist",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }

        if (loading && rwaMarkets.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(3) {
                    ShimmerPlaceholder(
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp),
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rwaMarkets, key = { it.mint }) { item ->
                    val selected = activeMint == item.mint
                    val displaySymbol = item.symbol.ifBlank { item.rwaSymbol }.uppercase(Locale.US)
                    val priceText = item.priceUsd?.let {
                        String.format(Locale.US, "$%.2f", it)
                    } ?: "Live RWA"
                    val pct = item.priceChange24hPct
                    val isUp = (pct ?: 0.0) >= 0.0
                    val deltaColor = if (isUp) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.error
                    }

                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onInspectMint(item.mint, "RWA Market ($displaySymbol)")
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(160.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = displaySymbol,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (pct != null) {
                                    val arrow = if (isUp) "▲" else "▼"
                                    Text(
                                        text = "$arrow ${String.format(Locale.US, "%+.2f%%", pct)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = deltaColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            Text(
                                text = priceText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            Text(
                                text = item.issuerName.ifBlank { "Verified Issuer" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LensRugShimmerCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerPlaceholder(
                        modifier = Modifier
                            .width(150.dp)
                            .height(22.dp),
                        shape = RoundedCornerShape(8.dp),
                    )
                    ShimmerPlaceholder(
                        modifier = Modifier
                            .width(100.dp)
                            .height(14.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                }
                ShimmerPlaceholder(
                    modifier = Modifier.size(84.dp),
                    shape = RoundedCornerShape(42.dp),
                )
            }
            ShimmerPlaceholder(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
                shape = RoundedCornerShape(14.dp),
            )
            ShimmerPlaceholder(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
            )
            Text(
                text = "Analyzing CoinGecko RWA whitelist, authorities, OHLCV & anomalous trades…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
