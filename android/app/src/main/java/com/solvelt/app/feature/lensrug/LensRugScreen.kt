package com.solvelt.app.feature.lensrug

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.SolanaRwaMarketItemDto
import com.solvelt.app.core.network.TokenSearchItemDto
import com.solvelt.app.core.network.XrayVerdict
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.ui.ShimmerPlaceholder
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic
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
    onSearchQueryChange: (String) -> Unit = {},
    onClearSearch: () -> Unit = {},
    onToggleWatchlist: (LensRugHistoryItem) -> Unit = {},
    onClearHistory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TokenSearchSection(
            query = uiState.searchQuery,
            results = uiState.searchResults,
            loading = uiState.searchLoading,
            error = uiState.searchError,
            onQueryChange = onSearchQueryChange,
            onClearSearch = onClearSearch,
            onSelectMint = { mint, sourceLabel ->
                onInspectMint(mint, sourceLabel)
                onClearSearch()
            },
        )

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

        PopularTokensContainer(
            activeMint = uiState.activeMint,
            onSelectPreset = { preset ->
                onInspectMint(preset.mint, "Popular · ${preset.symbol}")
            },
        )

        if (uiState.xrayError != null) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = uiState.xrayError,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = onDismissError,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Dismiss")
                    }
                }
            }
        }

        if (uiState.recentScans.isNotEmpty()) {
            WatchlistAndRecentStrip(
                recentScans = uiState.recentScans,
                watchlistMints = uiState.watchlistMints,
                activeMint = uiState.activeMint,
                onInspectMint = onInspectMint,
                onClearHistory = onClearHistory,
            )
        }

        LiveVerifiedRwasStrip(
            rwaMarkets = uiState.rwaMarkets,
            loading = uiState.rwaMarketsLoading,
            activeMint = uiState.activeMint,
            onInspectMint = onInspectMint,
        )

        if (uiState.sourceNotice != null && uiState.activeMint != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = "Source: ${uiState.sourceNotice}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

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
                isWatchlisted = xray.mint in uiState.watchlistMints,
                onToggleWatchlist = { onToggleWatchlist(xray.toHistoryItem()) },
            )
        } else if (!uiState.xrayLoading) {
            LensRugIdleGuideCard()
            CoinGeckoAttributionChip(isOnchainDex = true)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TokenSearchSection(
    query: String,
    results: List<TokenSearchItemDto>,
    loading: Boolean,
    error: String?,
    onQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectMint: (mint: String, sourceLabel: String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val detectedMint = remember(query) {
        if (query.isBlank()) null else MintExtractor.extractPrimaryMint(query)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            label = { Text("Search Solana Tokens (Name, Ticker, or Mint)") },
            placeholder = { Text("e.g., USDC, JUP, NVDAx, or mint address") },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    TextButton(onClick = onClearSearch) {
                        Text("✕")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (detectedMint != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectMint(detectedMint, "Direct Mint Search")
                    }
                },
            ),
        )

        if (query.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (detectedMint != null) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectMint(detectedMint, "Direct Mint Search")
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "Inspect ${shortenSolanaAddress(detectedMint)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = detectedMint,
                                        style = SolVeltTextStyles.Address,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Run X-Ray →",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    when {
                        loading -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LoadingIndicator(modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Searching Solana pools…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        error != null -> {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                        results.isNotEmpty() -> {
                            results.forEachIndexed { index, item ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    )
                                }
                                TokenSearchResultRow(
                                    item = item,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val sym = item.symbol.ifBlank { item.mint.take(6) }
                                        onSelectMint(item.mint, "Search · $sym")
                                    },
                                )
                            }
                        }
                        query.trim().length >= 2 && detectedMint == null -> {
                            Text(
                                text = "No Solana pools matched \"${query.trim()}\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            CoinGeckoAttributionChip(isOnchainDex = true)
        }
    }
}

@Composable
private fun TokenSearchResultRow(
    item: TokenSearchItemDto,
    onClick: () -> Unit,
) {
    val displaySymbol = item.symbol.ifBlank { item.mint.take(6) }.uppercase(Locale.US)
    val displayName = item.name.ifBlank { shortenSolanaAddress(item.mint) }
    val priceFormatted = formatUsdPrice(item.priceUsd)
    val liquidityFormatted = item.reserveUsd?.let { formatUsdCompact(it) }?.takeIf { it != "N/A" }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = displaySymbol,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    if (item.isVerifiedRwa) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.semantic.successContainer,
                            contentColor = MaterialTheme.semantic.onSuccessContainer,
                        ) {
                            Text(
                                text = "✓ ${item.issuerName?.takeIf { it.isNotBlank() } ?: "Verified RWA"}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = priceFormatted ?: "—",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = liquidityFormatted?.let { "Liq $it" } ?: shortenSolanaAddress(item.mint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun WatchlistAndRecentStrip(
    recentScans: List<LensRugHistoryItem>,
    watchlistMints: Set<String>,
    activeMint: String?,
    onInspectMint: (mint: String, sourceLabel: String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val ordered = remember(recentScans, watchlistMints) {
        val pinned = recentScans.filter { it.mint in watchlistMints }
        val unpinned = recentScans.filterNot { it.mint in watchlistMints }
        pinned + unpinned
    }
    val hasUnpinned = recentScans.any { it.mint !in watchlistMints }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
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
                    text = "Watchlist & Recent Scans",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (hasUnpinned) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Text(
                            text = "Clear History",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(ordered, key = { it.mint }) { item ->
                    val isPinned = item.mint in watchlistMints
                    val selected = activeMint == item.mint
                    val verdictIcon = when (item.verdict) {
                        XrayVerdict.VERIFIED_RWA, XrayVerdict.SAFE -> "✓"
                        XrayVerdict.CAUTION -> "▲"
                        XrayVerdict.DANGER -> "✕"
                    }
                    val verdictColor = when (item.verdict) {
                        XrayVerdict.VERIFIED_RWA, XrayVerdict.SAFE -> MaterialTheme.semantic.success
                        XrayVerdict.CAUTION -> MaterialTheme.semantic.warning
                        XrayVerdict.DANGER -> MaterialTheme.colorScheme.error
                    }
                    val subtitle = formatUsdPrice(item.priceUsd)
                        ?: item.issuerName?.takeIf { it.isNotBlank() }
                        ?: shortenSolanaAddress(item.mint)

                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val prefix = if (isPinned) "Watchlist" else "Recent"
                            onInspectMint(item.mint, "$prefix · ${item.symbol}")
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else if (isPinned) {
                                MaterialTheme.semantic.warning.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            },
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(140.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (isPinned) "★ ${item.symbol}" else item.symbol,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = verdictIcon,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = verdictColor,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = subtitle,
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
private fun LensRugIdleGuideCard() {
    val pillars = listOf("RWA Whitelist", "Mint & Freeze", "Top-10 Holders", "Wash-Trade Scan")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Instant 4-Pillar Forensic X-Ray",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Search any Solana token, tap a Verified RWA, pick a popular token, paste a mint/DEX link, or share a screenshot to SolVelt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .widthIn(min = maxWidth)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        pillars.forEachIndexed { index, label ->
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(12.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "✓",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.semantic.success,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(3) {
                        ShimmerPlaceholder(
                            modifier = Modifier
                                .weight(1f)
                                .height(76.dp),
                            shape = RoundedCornerShape(16.dp),
                        )
                    }
                }
            } else {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                },
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(164.dp)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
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
}

@Composable
private fun LensRugShimmerCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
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
                    shape = CircleShape,
                )
            }
            ShimmerPlaceholder(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
                shape = RoundedCornerShape(16.dp),
            )
            ShimmerPlaceholder(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp),
            )
            Text(
                text = "Analyzing CoinGecko RWA whitelist, authorities, OHLCV & anomalous trades…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
