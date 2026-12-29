package com.solvelt.app.feature.pulse

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.UserProfile
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PulseScreen(
    uiState: PulseUiState,
    wallet: WalletUiState,
    cluster: ClusterConfig,
    userProfile: UserProfile? = null,
    onConnect: () -> Unit = {},
    onRefresh: () -> Unit,
    onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit,
    onSyncWidget: () -> Unit,
    onDismissError: () -> Unit,
    onToggleHideBalances: () -> Unit = {},
    onQuickChargePos: () -> Unit = {},
    onQuickScanToken: () -> Unit = {},
    onQuickSweepRwa: () -> Unit = {},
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
        // Quick Actions Row (visible both when connected and disconnected)
        QuickActionsRow(
            onChargePos = onQuickChargePos,
            onScanToken = onQuickScanToken,
            onSweepRwa = onQuickSweepRwa,
        )

        if (connectedPubkey == null) {
            DisconnectedPulseCard(
                connecting = wallet is WalletUiState.Connecting,
                onConnect = onConnect,
            )
            LiveSolanaRwasCard(
                rwaMarkets = uiState.rwaMarkets,
                loading = uiState.rwaMarketsLoading,
                onOpenTokenInLensRug = onOpenTokenInLensRug,
            )
            CoinGeckoAttributionChip(isOnchainDex = false)
            return
        }

        // Identity + Honest Seeker Genesis Token Card + Privacy Mode Toggle
        IdentityHeaderCard(
            uiState = uiState,
            pubkey = connectedPubkey,
            userProfile = userProfile,
            cluster = cluster,
            onRefresh = onRefresh,
            onToggleHideBalances = onToggleHideBalances,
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

        // Live Devnet Sandbox Balances strip (only when DEVNET is active and connected)
        if (cluster == ClusterConfig.DEVNET) {
            DevnetBalancesCard(
                tokens = uiState.devnetTokens,
                loading = uiState.devnetTokensLoading,
                hideBalances = uiState.hideBalances,
            )
        }

        // Portfolio Balance & Realized / Unrealized PnL Card
        if (uiState.loading && !uiState.hasAnyMetrics) {
            PulseShimmerCard()
        } else {
            PortfolioMetricsCard(uiState = uiState)
            val holdings = uiState.pulse?.holdings.orEmpty()
            if (holdings.isNotEmpty()) {
                HoldingsBreakdownCard(
                    holdings = holdings,
                    hideBalances = uiState.hideBalances,
                    onOpenTokenInLensRug = onOpenTokenInLensRug,
                )
            }
        }

        // Required visible hyperlinked attribution directly below portfolio metrics
        CoinGeckoAttributionChip(isOnchainDex = false)

        // Top Crypto Mover + Top RWA Mover
        MoversSection(
            uiState = uiState,
            onOpenTokenInLensRug = onOpenTokenInLensRug,
        )

        // Live Solana Tokenized Stocks & RWAs (visible even on $0 / Devnet wallets)
        LiveSolanaRwasCard(
            rwaMarkets = uiState.rwaMarkets,
            loading = uiState.rwaMarketsLoading,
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
private fun QuickActionsRow(
    onChargePos: () -> Unit,
    onScanToken: () -> Unit,
    onSweepRwa: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickActionPill(
            label = "Charge POS",
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            icon = { tint -> BoltGlyph(tint = tint, modifier = Modifier.size(14.dp)) },
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChargePos()
            },
            modifier = Modifier.weight(1f),
        )
        QuickActionPill(
            label = "Scan Token",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            icon = { tint -> LensScanGlyph(tint = tint, modifier = Modifier.size(14.dp)) },
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onScanToken()
            },
            modifier = Modifier.weight(1f),
        )
        QuickActionPill(
            label = "Sweep RWA",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            icon = { tint -> SweepRwaGlyph(tint = tint, modifier = Modifier.size(14.dp)) },
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSweepRwa()
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    icon: @Composable (Color) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon(contentColor)
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IdentityHeaderCard(
    uiState: PulseUiState,
    pubkey: String,
    userProfile: UserProfile?,
    cluster: ClusterConfig,
    onRefresh: () -> Unit,
    onToggleHideBalances: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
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
            val greetingName = userProfile?.fullName?.trim()?.takeIf { it.isNotBlank() }
                ?: userProfile?.displayHandle?.trim()?.takeIf { it.isNotBlank() }
            if (greetingName != null) {
                val handlePart = userProfile?.displayHandle?.trim()?.takeIf { it.isNotBlank() && it != greetingName }
                Text(
                    text = if (handlePart != null) "Welcome back, $greetingName ($handlePart)" else "Welcome back, $greetingName",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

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

            // Honest read-only Seeker Genesis Token badge (never faked) + Privacy Mode pill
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
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                val privacyContainer = if (uiState.hideBalances) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val privacyContent = if (uiState.hideBalances) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleHideBalances()
                    },
                    shape = RoundedCornerShape(50),
                    color = privacyContainer,
                    contentColor = privacyContent,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        EyeGlyph(
                            hidden = uiState.hideBalances,
                            tint = privacyContent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (uiState.hideBalances) "Show Balances" else "Hide Balances",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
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

@Composable
private fun PulseShimmerCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.solvelt.app.core.ui.ShimmerPlaceholder(
                    modifier = Modifier
                        .width(160.dp)
                        .height(16.dp),
                    shape = CircleShape,
                )
                com.solvelt.app.core.ui.ShimmerPlaceholder(
                    modifier = Modifier
                        .width(68.dp)
                        .height(24.dp),
                    shape = CircleShape,
                )
            }
            com.solvelt.app.core.ui.ShimmerPlaceholder(
                modifier = Modifier
                    .width(200.dp)
                    .height(40.dp),
                shape = RoundedCornerShape(12.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                com.solvelt.app.core.ui.ShimmerPlaceholder(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = RoundedCornerShape(999.dp),
                )
                com.solvelt.app.core.ui.ShimmerPlaceholder(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = RoundedCornerShape(999.dp),
                )
            }
            com.solvelt.app.core.ui.ShimmerPlaceholder(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                shape = CircleShape,
            )
            Text(
                text = "Fetching balances, PnL, RWA movers & .skr identity…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DevnetBalancesCard(
    tokens: List<LiquidTokenDto>,
    loading: Boolean,
    hideBalances: Boolean,
) {
    val solToken = remember(tokens) {
        tokens.firstOrNull { it.mint == SolanaPda.SOL_MINT_BASE58 }
    }
    val usdcToken = remember(tokens) {
        tokens.firstOrNull { it.mint == ClusterConfig.DEVNET.usdcMint }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.semantic.sandboxContainer),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Devnet Sandbox Balances",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Testnet only · USDC ${PulseFormatter.shortAddress(ClusterConfig.DEVNET.usdcMint)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.semantic.sandboxContainer,
                    contentColor = MaterialTheme.semantic.onSandboxContainer,
                ) {
                    Text(
                        text = "Devnet RPC",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (loading && tokens.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    com.solvelt.app.core.ui.ShimmerPlaceholder(
                        modifier = Modifier
                            .weight(1f)
                            .height(62.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                    com.solvelt.app.core.ui.ShimmerPlaceholder(
                        modifier = Modifier
                            .weight(1f)
                            .height(62.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DevnetTokenBalanceTile(
                        label = "SOL",
                        unit = "SOL",
                        token = solToken,
                        hideBalances = hideBalances,
                        modifier = Modifier.weight(1f),
                    )
                    DevnetTokenBalanceTile(
                        label = "USDC (Devnet)",
                        unit = "USDC",
                        token = usdcToken,
                        hideBalances = hideBalances,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (tokens.isEmpty()) {
                    Text(
                        text = "Devnet balances unavailable right now. Tap Refresh to retry.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DevnetTokenBalanceTile(
    label: String,
    unit: String,
    token: LiquidTokenDto?,
    hideBalances: Boolean,
    modifier: Modifier = Modifier,
) {
    val rawFormatted = token?.let {
        PulseFormatter.formatTokenBalance(
            balance = it.balance,
            balanceRaw = it.balanceRaw,
            decimals = it.decimals,
        )
    }
    val balanceDisplay = if (rawFormatted != null && rawFormatted != "—") {
        PulseFormatter.maskIfHidden("$rawFormatted $unit", hideBalances)
    } else {
        PulseFormatter.maskIfHidden("—", hideBalances)
    }
    val usdVal = token?.valueUsd?.toDoubleOrNull()?.takeIf { it.isFinite() }
    val usdDisplay = if (usdVal != null) {
        PulseFormatter.maskIfHidden("≈ ${PulseFormatter.formatUsd(usdVal)}", hideBalances)
    } else {
        PulseFormatter.maskIfHidden("≈ —", hideBalances)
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = balanceDisplay,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = usdDisplay,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PortfolioMetricsCard(uiState: PulseUiState) {
    val holdings = uiState.pulse?.holdings.orEmpty()
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        androidx.compose.ui.graphics.Color(0xFF4CC9F0),
        androidx.compose.ui.graphics.Color(0xFFF59E0B),
    )
    val otherColor = MaterialTheme.colorScheme.outline
    val allocationSlices = androidx.compose.runtime.remember(holdings, palette, otherColor) {
        val valued = holdings.mapNotNull { h ->
            val usd = h.valueUsd?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
            val sym = h.symbol.ifBlank { h.name.ifBlank { h.mint.take(4) } }
            Triple(sym, usd, h)
        }.sortedByDescending { it.second }
        val total = valued.sumOf { it.second }
        if (total <= 0.0) {
            emptyList()
        } else {
            val top = valued.take(5).mapIndexed { index, item ->
                com.solvelt.app.core.ui.AllocationSlice(
                    symbol = item.first,
                    pct = (item.second / total).toFloat(),
                    color = palette[index % palette.size],
                    usdValue = item.second,
                )
            }
            val restUsd = valued.drop(5).sumOf { it.second }
            if (restUsd > 0.0) {
                top + com.solvelt.app.core.ui.AllocationSlice(
                    symbol = "Other",
                    pct = (restUsd / total).toFloat(),
                    color = otherColor,
                    usdValue = restUsd,
                )
            } else {
                top
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PulseSoundwaveBackdrop(modifier = Modifier.matchParentSize())

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Solana Portfolio (Mainnet)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val assetWord = if (uiState.totalHoldings == 1) "asset" else "assets"
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = "${uiState.totalHoldings} $assetWord",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            maxLines = 1,
                        )
                    }
                }

                Text(
                    text = PulseFormatter.maskIfHidden(
                        value = PulseFormatter.formatUsd(uiState.totalValueUsd),
                        hidden = uiState.hideBalances,
                    ),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PnlMetricTile(
                        label = "Realized PnL",
                        amountUsd = if (uiState.pnlAvailable) uiState.realizedPnlUsd else null,
                        hideBalances = uiState.hideBalances,
                        modifier = Modifier.weight(1f),
                    )
                    PnlMetricTile(
                        label = "Unrealized PnL",
                        amountUsd = if (uiState.pnlAvailable) uiState.unrealizedPnlUsd else null,
                        hideBalances = uiState.hideBalances,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (allocationSlices.isNotEmpty()) {
                    com.solvelt.app.core.ui.PortfolioAllocationBar(slices = allocationSlices)
                }

                if (uiState.isEmptyWallet) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No Solana Mainnet balances detected for this wallet yet. Top RWA movers and market insights still update live below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PulseSoundwaveBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val violet = Color(0xFF8B7BFF)
        val mint = Color(0xFF2CE5B5)
        val waves = listOf(
            WaveSpec(color = violet, alpha = 0.06f, strokeDp = 1.1f, yRatio = 0.56f, ampRatio = 0.055f, cycles = 1.6f, phase = 0.4f, center = 0.42f, width = 0.58f),
            WaveSpec(color = violet, alpha = 0.075f, strokeDp = 1.3f, yRatio = 0.65f, ampRatio = 0.08f, cycles = 2.1f, phase = 1.1f, center = 0.62f, width = 0.48f),
            WaveSpec(color = violet, alpha = 0.10f, strokeDp = 1.8f, yRatio = 0.74f, ampRatio = 0.11f, cycles = 2.4f, phase = 0.0f, center = 0.52f, width = 0.42f),
            WaveSpec(color = mint, alpha = 0.09f, strokeDp = 1.6f, yRatio = 0.77f, ampRatio = 0.10f, cycles = 2.3f, phase = 1.8f, center = 0.60f, width = 0.44f),
            WaveSpec(color = mint, alpha = 0.065f, strokeDp = 1.2f, yRatio = 0.85f, ampRatio = 0.065f, cycles = 1.7f, phase = 2.6f, center = 0.45f, width = 0.52f),
        )
        val samples = 48
        waves.forEach { spec ->
            val path = Path()
            for (i in 0..samples) {
                val t = i.toFloat() / samples
                val env = 0.25f + 0.75f * exp(-((t - spec.center) / spec.width).let { it * it })
                val angle = (2.0 * PI * spec.cycles * t + spec.phase).toFloat()
                val x = t * w
                val y = h * spec.yRatio - h * spec.ampRatio * env * sin(angle)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = spec.color.copy(alpha = spec.alpha),
                style = Stroke(
                    width = spec.strokeDp.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

private data class WaveSpec(
    val color: Color,
    val alpha: Float,
    val strokeDp: Float,
    val yRatio: Float,
    val ampRatio: Float,
    val cycles: Float,
    val phase: Float,
    val center: Float,
    val width: Float,
)

@Composable
private fun HoldingsBreakdownCard(
    holdings: List<com.solvelt.app.core.network.PulseHoldingDto>,
    hideBalances: Boolean,
    onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit,
) {
    if (holdings.isEmpty()) return
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var showAll by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val sorted = androidx.compose.runtime.remember(holdings) {
        holdings.sortedByDescending { it.valueUsd?.toDoubleOrNull() ?: 0.0 }
    }
    val visible = if (showAll) sorted else sorted.take(6)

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
                Text(
                    text = "Holdings Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Tap for LensRug →",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            visible.forEach { holding ->
                val sym = holding.symbol.ifBlank { holding.name.ifBlank { holding.mint.take(4) } }
                val usdVal = holding.valueUsd?.toDoubleOrNull()?.takeIf { it.isFinite() }
                val changePct = holding.h24PriceChangePercentage?.toDoubleOrNull()?.takeIf { it.isFinite() }
                val balanceDisplay = PulseFormatter.maskIfHidden(holding.balance, hideBalances)
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        onOpenTokenInLensRug(holding.mint, "Pulse Holding ($sym)")
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = sym.take(2).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sym,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (holding.name.isNotBlank()) "$balanceDisplay · ${holding.name}" else balanceDisplay,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = PulseFormatter.maskIfHidden(
                                    value = PulseFormatter.formatUsd(usdVal),
                                    hidden = hideBalances,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            if (changePct != null) {
                                val isUp = changePct >= 0.0
                                Text(
                                    text = "${if (isUp) "▲" else "▼"} ${String.format(Locale.US, "%+.2f%%", changePct)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUp) MaterialTheme.semantic.success else MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            if (sorted.size > 6) {
                TextButton(
                    onClick = { showAll = !showAll },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(if (showAll) "Show top 6" else "Show all ${sorted.size} holdings")
                }
            }
        }
    }
}

@Composable
private fun LiveSolanaRwasCard(
    rwaMarkets: List<com.solvelt.app.core.network.SolanaRwaMarketItemDto>,
    loading: Boolean,
    onOpenTokenInLensRug: (mint: String, sourceLabel: String) -> Unit,
) {
    if (!loading && rwaMarkets.isEmpty()) return
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val visible = if (expanded) rwaMarkets else rwaMarkets.take(6)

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Solana Tokenized Stocks & RWAs",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Live RWA whitelist · Tap any asset for X-Ray",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Text(
                        text = "CoinGecko",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            if (loading && rwaMarkets.isEmpty()) {
                repeat(3) {
                    com.solvelt.app.core.ui.ShimmerPlaceholder(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            } else {
                visible.forEach { item ->
                    val sym = item.symbol.ifBlank { item.rwaSymbol }.uppercase(Locale.US)
                    val pct = item.priceChange24hPct
                    val isUp = (pct ?: 0.0) >= 0.0
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onOpenTokenInLensRug(item.mint, "Solana RWA ($sym)")
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = sym,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    ) {
                                        Text(
                                            text = item.issuerName.ifBlank { "Verified RWA" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = item.name.ifBlank { item.rwaName },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = item.priceUsd?.let { String.format(Locale.US, "$%.2f", it) } ?: "—",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (pct != null) {
                                    Text(
                                        text = "${if (isUp) "▲" else "▼"} ${String.format(Locale.US, "%+.2f%%", pct)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isUp) MaterialTheme.semantic.success else MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
                if (rwaMarkets.size > 6) {
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(if (expanded) "Show fewer RWAs" else "Show all ${rwaMarkets.size} RWAs")
                    }
                }
            }
        }
    }
}

@Composable
private fun PnlMetricTile(
    label: String,
    amountUsd: Double?,
    hideBalances: Boolean,
    modifier: Modifier = Modifier,
) {
    val isValid = !hideBalances && amountUsd != null && amountUsd.isFinite()
    val containerColor = when {
        !isValid -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
        amountUsd > 0.0 -> MaterialTheme.semantic.successContainer.copy(alpha = 0.58f)
        amountUsd < 0.0 -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.58f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    }
    val borderColor = when {
        !isValid -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        amountUsd > 0.0 -> MaterialTheme.semantic.success.copy(alpha = 0.25f)
        amountUsd < 0.0 -> MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val valueColor = when {
        !isValid -> MaterialTheme.colorScheme.onSurfaceVariant
        amountUsd > 0.0 -> MaterialTheme.semantic.success
        amountUsd < 0.0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val prefix = when {
        !isValid -> ""
        amountUsd > 0.0 -> "▲ "
        amountUsd < 0.0 -> "▼ "
        else -> ""
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = PulseFormatter.maskIfHidden(
                    value = "$prefix${PulseFormatter.formatSignedUsd(amountUsd)}",
                    hidden = hideBalances,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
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

// ---------------------------------------------------------------------------
// Native Compose Canvas Glyphs (100% Compose, zero material-icons dependency)
// ---------------------------------------------------------------------------

@Composable
private fun BoltGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.56f, h * 0.08f)
            lineTo(w * 0.22f, h * 0.54f)
            lineTo(w * 0.49f, h * 0.54f)
            lineTo(w * 0.44f, h * 0.92f)
            lineTo(w * 0.78f, h * 0.46f)
            lineTo(w * 0.51f, h * 0.46f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun LensScanGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        val arm = w * 0.24f
        val corners = listOf(
            Offset(w * 0.14f, h * 0.14f + arm) to Offset(w * 0.14f, h * 0.14f),
            Offset(w * 0.14f, h * 0.14f) to Offset(w * 0.14f + arm, h * 0.14f),
            Offset(w * 0.86f - arm, h * 0.14f) to Offset(w * 0.86f, h * 0.14f),
            Offset(w * 0.86f, h * 0.14f) to Offset(w * 0.86f, h * 0.14f + arm),
            Offset(w * 0.14f, h * 0.86f - arm) to Offset(w * 0.14f, h * 0.86f),
            Offset(w * 0.14f, h * 0.86f) to Offset(w * 0.14f + arm, h * 0.86f),
            Offset(w * 0.86f - arm, h * 0.86f) to Offset(w * 0.86f, h * 0.86f),
            Offset(w * 0.86f, h * 0.86f) to Offset(w * 0.86f, h * 0.86f - arm),
        )
        corners.forEach { (start, end) ->
            drawLine(color = tint, start = start, end = end, strokeWidth = sw, cap = StrokeCap.Round)
        }
        drawCircle(
            color = tint,
            radius = w * 0.14f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = sw),
        )
    }
}

@Composable
private fun SweepRwaGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.12f
        val line = Path().apply {
            moveTo(w * 0.14f, h * 0.72f)
            lineTo(w * 0.40f, h * 0.46f)
            lineTo(w * 0.56f, h * 0.60f)
            lineTo(w * 0.86f, h * 0.26f)
        }
        drawPath(
            path = line,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(tint, Offset(w * 0.66f, h * 0.26f), Offset(w * 0.86f, h * 0.26f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.86f, h * 0.26f), Offset(w * 0.86f, h * 0.46f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun EyeGlyph(
    hidden: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val outline = Path().apply {
            moveTo(w * 0.08f, h * 0.5f)
            quadraticTo(w * 0.5f, h * 0.10f, w * 0.92f, h * 0.5f)
            quadraticTo(w * 0.5f, h * 0.90f, w * 0.08f, h * 0.5f)
            close()
        }
        drawPath(
            path = outline,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(
            color = tint,
            radius = w * 0.13f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = sw),
        )
        if (hidden) {
            drawLine(
                color = tint,
                start = Offset(w * 0.16f, h * 0.84f),
                end = Offset(w * 0.84f, h * 0.16f),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}
