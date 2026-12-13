package com.solvelt.app.feature.pulse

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PulseScreen(
    uiState: PulseUiState,
    wallet: WalletUiState,
    cluster: ClusterConfig,
    onConnect: () -> Unit = {},
    onRefresh: () -> Unit,
    onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit,
    onSyncWidget: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connectedPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Disconnected, WalletUiState.Connecting -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (connectedPubkey == null) {
            DisconnectedPulseCard(
                connecting = wallet is WalletUiState.Connecting,
                onConnect = onConnect,
            )
            CoinGeckoAttributionChip(isOnchainDex = false)
            return
        }

        // Identity + Honest Seeker Genesis Token Card
        IdentityHeaderCard(
            uiState = uiState,
            pubkey = connectedPubkey,
            cluster = cluster,
            onRefresh = onRefresh,
        )

        // Offline / Rate-Limited (HTTP 429) / Generic Error Banner
        if (uiState.errorKind != PulseErrorKind.NONE && uiState.errorMessage != null) {
            PulseErrorBanner(
                errorKind = uiState.errorKind,
                message = uiState.errorMessage,
                hasCachedFallback = uiState.cachedSnapshot?.updatedAtIso != null,
                onRetry = onRefresh,
                onDismiss = onDismissError,
            )
        }

        // Portfolio Balance & Realized / Unrealized PnL Card
        if (uiState.loading && !uiState.hasAnyMetrics) {
            PulseLoadingCard()
        } else {
            PortfolioMetricsCard(uiState = uiState)
        }

        // Required visible hyperlinked attribution directly below portfolio metrics
        CoinGeckoAttributionChip(isOnchainDex = false)

        // Top Crypto Mover + Top RWA Mover
        MoversSection(
            uiState = uiState,
            onOpenTokenInLensRug = onOpenTokenInLensRug,
        )

        // 1-Line CoinGecko /insights Catalyst
        CatalystCard(uiState = uiState)

        // Home-Screen Jetpack Glance Widget Card
        HomeWidgetSyncCard(
            lastSyncedIso = uiState.lastSyncedAt,
            refreshing = uiState.refreshing,
            onSyncWidget = onSyncWidget,
        )
    }
}

@Composable
private fun DisconnectedPulseCard(
    connecting: Boolean,
    onConnect: () -> Unit,
) {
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
            Text("Solana Pulse Hub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "Connect your Seeker or MWA wallet to inspect your .skr handle, live Seeker Genesis Token status, Mainnet holdings & PnL, market movers, and enable the Home-Screen Glance Widget.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SeekerConnectButton(
                onClick = onConnect,
                enabled = !connecting,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IdentityHeaderCard(
    uiState: PulseUiState,
    pubkey: String,
    cluster: ClusterConfig,
    onRefresh: () -> Unit,
) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = uiState.effectiveHandle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = PulseFormatter.shortAddress(pubkey),
                        style = SolVeltTextStyles.Address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !uiState.refreshing,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    if (uiState.refreshing) {
                        LoadingIndicator(modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(if (uiState.refreshing) "Syncing" else "Refresh")
                }
            }

            // Honest read-only Seeker Genesis Token badge (never faked)
            val sgtContainer: Color
            val sgtContent: Color
            val sgtLabel: String
            when {
                uiState.sgtChecked && uiState.hasSgt -> {
                    sgtContainer = MaterialTheme.semantic.successContainer
                    sgtContent = MaterialTheme.semantic.onSuccessContainer
                    val suffix = if (uiState.sgtMintCount > 1) " (${uiState.sgtMintCount})" else ""
                    sgtLabel = "✓ Seeker Genesis Token Verified$suffix"
                }
                uiState.sgtChecked && !uiState.hasSgt -> {
                    sgtContainer = MaterialTheme.colorScheme.surfaceContainerHigh
                    sgtContent = MaterialTheme.colorScheme.onSurfaceVariant
                    sgtLabel = "○ No Seeker Genesis Token on wallet"
                }
                else -> {
                    sgtContainer = MaterialTheme.semantic.warningContainer
                    sgtContent = MaterialTheme.semantic.onWarningContainer
                    sgtLabel = uiState.sgtUnavailableNote ?: "◌ Checking Seeker Genesis Token…"
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = sgtContainer,
                contentColor = sgtContent,
            ) {
                Text(
                    text = sgtLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            if (cluster == ClusterConfig.DEVNET) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.semantic.sandboxContainer,
                    contentColor = MaterialTheme.semantic.onSandboxContainer,
                ) {
                    Text(
                        text = "Devnet Sandbox active · Pulse portfolio, .skr & SGT reflect Mainnet data",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PulseErrorBanner(
    errorKind: PulseErrorKind,
    message: String,
    hasCachedFallback: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isRateLimit = errorKind == PulseErrorKind.RATE_LIMITED
    val container = if (isRateLimit) {
        MaterialTheme.semantic.warningContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val content = if (isRateLimit) {
        MaterialTheme.semantic.onWarningContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val border = if (isRateLimit) {
        MaterialTheme.semantic.warning
    } else {
        MaterialTheme.colorScheme.error
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = container,
            contentColor = content,
        ),
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val heading = when (errorKind) {
                PulseErrorKind.RATE_LIMITED -> "Rate Limit Reached (HTTP 429)"
                PulseErrorKind.OFFLINE -> "Network Offline"
                PulseErrorKind.GENERIC -> "Pulse Sync Issue"
                PulseErrorKind.NONE -> ""
            }
            Text(text = heading, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(text = message, style = MaterialTheme.typography.bodySmall)
            if (hasCachedFallback) {
                Text(
                    text = "Showing your last saved snapshot below.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onRetry) {
                    Text("Retry")
                }
                TextButton(onClick = onDismiss) {
                    Text("Dismiss")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PulseLoadingCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadingIndicator(modifier = Modifier.size(28.dp))
            Column {
                Text("Loading Solana Pulse…", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Fetching balances, PnL, RWA movers & .skr identity",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PortfolioMetricsCard(uiState: PulseUiState) {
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
                Text(
                    text = "Solana Portfolio (Mainnet)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "${uiState.totalHoldings} assets",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = PulseFormatter.formatUsd(uiState.totalValueUsd),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PnlMetricTile(
                    label = "Realized PnL",
                    amountUsd = if (uiState.pnlAvailable) uiState.realizedPnlUsd else null,
                    modifier = Modifier.weight(1f),
                )
                PnlMetricTile(
                    label = "Unrealized PnL",
                    amountUsd = if (uiState.pnlAvailable) uiState.unrealizedPnlUsd else null,
                    modifier = Modifier.weight(1f),
                )
            }

            if (uiState.isEmptyWallet) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No Solana Mainnet balances detected for this wallet yet. Top RWA movers and market insights still update live below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PnlMetricTile(
    label: String,
    amountUsd: Double?,
    modifier: Modifier = Modifier,
) {
    val color = when {
        amountUsd == null || !amountUsd.isFinite() -> MaterialTheme.colorScheme.onSurfaceVariant
        amountUsd > 0.0 -> MaterialTheme.semantic.success
        amountUsd < 0.0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = PulseFormatter.formatSignedUsd(amountUsd),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color,
            )
        }
    }
}

@Composable
private fun MoversSection(
    uiState: PulseUiState,
    onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit,
) {
    val cryptoMover = uiState.topCryptoMover
    val rwaMover = uiState.topRwaMover

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MoverCard(
            categoryLabel = "Top Crypto Mover",
            symbol = cryptoMover?.symbol,
            name = cryptoMover?.name,
            priceText = PulseFormatter.formatTokenPriceUsd(cryptoMover?.priceUsd?.toDoubleOrNull()),
            changePct = cryptoMover?.change24hPct,
            badgeText = "Wallet 24h",
            actionHint = if (cryptoMover != null) "Inspect in LensRug →" else null,
            emptyHint = "No 24h crypto holding mover yet.",
            onClick = cryptoMover?.let { mover ->
                { onOpenTokenInLensRug(mover.mint, "Pulse · ${mover.symbol}") }
            },
            modifier = Modifier.weight(1f),
        )

        MoverCard(
            categoryLabel = "Top RWA / Stock",
            symbol = rwaMover?.symbol,
            name = rwaMover?.name,
            priceText = PulseFormatter.formatTokenPriceUsd(rwaMover?.currentPriceUsd),
            changePct = rwaMover?.change24hPct,
            badgeText = rwaMover?.assetType?.uppercase() ?: "RWA 24h",
            actionHint = if (rwaMover?.mint != null) "Verify & Buy →" else null,
            emptyHint = "RWA market data temporarily unavailable.",
            onClick = rwaMover?.mint?.let { mint ->
                { onOpenTokenInLensRug(mint, "Pulse RWA · ${rwaMover.symbol}") }
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MoverCard(
    categoryLabel: String,
    symbol: String?,
    name: String?,
    priceText: String,
    changePct: Double?,
    badgeText: String,
    actionHint: String?,
    emptyHint: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = categoryLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (symbol == null) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = symbol,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Text(
                    text = name ?: symbol,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val arrow = when {
                    changePct == null -> ""
                    changePct > 0 -> "▲ "
                    changePct < 0 -> "▼ "
                    else -> ""
                }
                val pctColor = when {
                    changePct == null -> MaterialTheme.colorScheme.onSurfaceVariant
                    changePct >= 0 -> MaterialTheme.semantic.success
                    else -> MaterialTheme.colorScheme.error
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = priceText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "$arrow${PulseFormatter.formatSignedPct(changePct)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = pctColor,
                    )
                }

                if (actionHint != null) {
                    Text(
                        text = actionHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalystCard(uiState: PulseUiState) {
    val catalyst = uiState.catalyst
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "CoinGecko Market Catalyst",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            if (catalyst != null && catalyst.oneLiner.isNotBlank()) {
                if (catalyst.title.isNotBlank()) {
                    Text(
                        text = catalyst.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = catalyst.oneLiner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = "No new CoinGecko catalyst headline right now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeWidgetSyncCard(
    lastSyncedIso: String?,
    refreshing: Boolean,
    onSyncWidget: () -> Unit,
) {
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Home-Screen Glance Widget",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val syncedText = PulseFormatter.formatUpdatedTime(lastSyncedIso)
                    ?.let { "Synced $it · Auto-syncs every 15m" }
                    ?: "Add SolVelt Pulse from your home screen widgets · Auto-syncs every 15m"
                Text(
                    text = syncedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onSyncWidget,
                enabled = !refreshing,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Sync Widget")
            }
        }
    }
}
