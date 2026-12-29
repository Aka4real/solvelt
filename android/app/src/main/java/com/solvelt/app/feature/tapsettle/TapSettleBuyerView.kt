package com.solvelt.app.feature.tapsettle

import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PosQuoteResponseDto
import com.solvelt.app.core.network.RouteMode
import com.solvelt.app.core.network.VerifyReceiptStatus
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.ui.VerifiedPaidCelebration
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.SavedWallet
import com.solvelt.app.ui.theme.SolVeltSpacing
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val QUOTE_FRESHNESS_SECONDS = 25

@Composable
internal fun BuyerModeContent(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onConnect: () -> Unit,
    onSelectSpendWallet: (walletId: String) -> Unit,
    onToggleHideBuyerBalances: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
    onRefreshBuyerTokens: () -> Unit,
    onSelectBuyerToken: (LiquidTokenDto) -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
) {
    val invoice = uiState.invoice
    val connectedPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Connecting, WalletUiState.Disconnected -> null
    }
    val connectedWalletLabel = (wallet as? WalletUiState.Connected)?.walletLabel

    var showWalletPicker by remember { mutableStateOf(false) }

    if (showWalletPicker) {
        SpendWalletPickerSheet(
            cluster = cluster,
            activePubkey = connectedPubkey,
            savedWallets = uiState.savedWalletsForCluster,
            onSelectWallet = { walletId ->
                showWalletPicker = false
                onSelectSpendWallet(walletId)
            },
            onConnectOrAddWallet = {
                showWalletPicker = false
                onConnect()
            },
            onDismiss = { showWalletPicker = false },
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
    ) {
        when {
            invoice == null -> {
                PayWalletBalanceHeroCard(
                    walletPubkey = connectedPubkey,
                    walletLabel = connectedWalletLabel,
                    savedWallets = uiState.savedWalletsForCluster,
                    cluster = cluster,
                    tokens = uiState.buyerTokens,
                    loading = uiState.buyerTokensLoading,
                    error = uiState.buyerTokensError,
                    hideBalances = uiState.hideBuyerBalances,
                    onOpenWalletPicker = { showWalletPicker = true },
                    onToggleHideBalances = onToggleHideBuyerBalances,
                    onConnect = onConnect,
                    onRefresh = onRefreshBuyerTokens,
                    onVerifyTokenInLensRug = onVerifyTokenInLensRug,
                )
                BuyerLaunchpadView(
                    manualUriInput = uiState.manualUriInput,
                    isBusy = uiState.isBusy,
                    nfcAvailable = uiState.nfcAvailable,
                    onOpenQrScanner = onOpenQrScanner,
                    onManualUriChange = onManualUriChange,
                    onIngestUri = onIngestUri,
                )
            }
            invoice.stage == PaymentStage.CREATED || invoice.stage == PaymentStage.QUOTED -> {
                BuyerCheckoutSheet(
                    invoice = invoice,
                    uiState = uiState,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
                    onConnect = onConnect,
                    onRefreshBuyerTokens = onRefreshBuyerTokens,
                    onSelectBuyerToken = onSelectBuyerToken,
                    onVerifyTokenInLensRug = onVerifyTokenInLensRug,
                    onSwitchToDemoMerchant = onSwitchToDemoMerchant,
                    onRequestQuote = onRequestQuote,
                    onPayInvoice = onPayInvoice,
                    onResetInvoice = onResetInvoice,
                )
                BuyerQuickUtilitiesBar(
                    isBusy = uiState.isBusy,
                    onScanAnotherQr = onOpenQrScanner,
                    onClearInvoice = onResetInvoice,
                )
            }
            else -> {
                SettlementOutcomeCard(
                    invoice = invoice,
                    uiState = uiState,
                    onRetryVerify = onRetryVerify,
                    onResetInvoice = onResetInvoice,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PayWalletBalanceHeroCard(
    walletPubkey: String?,
    walletLabel: String?,
    savedWallets: List<SavedWallet>,
    cluster: ClusterConfig,
    tokens: List<LiquidTokenDto>,
    loading: Boolean,
    error: String?,
    hideBalances: Boolean,
    onOpenWalletPicker: () -> Unit,
    onToggleHideBalances: () -> Unit,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val activeSavedWallet = remember(savedWallets, walletPubkey) {
        savedWallets.firstOrNull { walletPubkey != null && it.address == walletPubkey }
            ?: savedWallets.firstOrNull { it.isActive }
    }
    val pillTitle = when {
        !activeSavedWallet?.label.isNullOrBlank() -> activeSavedWallet.label.trim()
        !walletLabel.isNullOrBlank() -> walletLabel.trim()
        walletPubkey != null -> shortenAddress(walletPubkey, 4, 4)
        else -> "Select Wallet"
    }
    val clusterDotColor = if (cluster == ClusterConfig.DEVNET) sem.sandbox else sem.success
    val totalHeroText = when {
        walletPubkey == null -> if (hideBalances) MASKED_BALANCE_TEXT else "Not connected"
        loading && tokens.isEmpty() -> if (hideBalances) MASKED_BALANCE_TEXT else "Syncing…"
        else -> formatBuyerTotalUsdBalance(tokens, hidden = hideBalances)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            cs.primary.copy(alpha = 0.12f),
                            cs.tertiary.copy(alpha = 0.04f),
                            Color.Transparent,
                        ),
                    ),
                )
                .padding(SolVeltSpacing.xl),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
            ) {
                // Top row: active spend wallet pill (opens switcher sheet) + 48dp Hide/View toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onOpenWalletPicker,
                        shape = RoundedCornerShape(999.dp),
                        color = cs.surfaceContainerHigh,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.heightIn(min = 42.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Canvas(modifier = Modifier.size(8.dp)) {
                                drawCircle(color = clusterDotColor)
                            }
                            Text(
                                text = pillTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            ChevronDownGlyph(tint = cs.onSurfaceVariant, modifier = Modifier.size(12.dp))
                        }
                    }

                    Surface(
                        onClick = onToggleHideBalances,
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription = if (hideBalances) "Show balances" else "Hide balances"
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            EyeGlyph(
                                hidden = hideBalances,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Primary hero spendable USD readout + subtle refresh pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Spendable balance · ${cluster.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                        )
                        Text(
                            text = totalHeroText,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (walletPubkey != null) cs.onSurface else cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (walletPubkey != null) {
                        Surface(
                            onClick = onRefresh,
                            enabled = !loading,
                            shape = RoundedCornerShape(999.dp),
                            color = cs.surfaceContainerHigh,
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (loading) {
                                    LoadingIndicator(modifier = Modifier.size(14.dp))
                                } else {
                                    RefreshGlyph(tint = cs.primary, modifier = Modifier.size(14.dp))
                                }
                                Text(
                                    text = if (loading) "Syncing" else "Refresh",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.primary,
                                )
                            }
                        }
                    }
                }

                // Unified compact token rows inside the same card
                when {
                    walletPubkey == null -> {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = cs.surfaceContainer,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(SolVeltSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                            ) {
                                Text(
                                    text = "Connect your Seeker or MWA wallet to view USDC, SOL, and spendable tokens.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                                Button(
                                    onClick = onConnect,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp),
                                ) {
                                    WalletGlyph(tint = cs.onPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Connect Seeker / MWA Wallet",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    loading && tokens.isEmpty() -> {
                        Row(
                            modifier = Modifier.padding(vertical = SolVeltSpacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LoadingIndicator(modifier = Modifier.size(18.dp))
                            Text(
                                text = "Fetching liquid token balances…",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    error != null && tokens.isEmpty() -> {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.error,
                        )
                    }
                    tokens.isEmpty() -> {
                        Text(
                            text = "No spendable balances found on ${cluster.label} yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            val visibleTokens = tokens.take(6)
                            visibleTokens.forEachIndexed { idx, token ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TokenAvatarBadge(
                                        symbol = token.symbol.ifBlank { "?" },
                                        isRwa = token.tokenType.equals("rwa", ignoreCase = true),
                                        isNativeSol = token.mint == SolanaPda.SOL_MINT_BASE58,
                                        size = 36.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = token.symbol.ifBlank { shortenAddress(token.mint, 4, 4) },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = formatTokenBalanceLine(token, hidden = hideBalances),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            onVerifyTokenInLensRug(
                                                token.mint,
                                                token.symbol.ifBlank { shortenAddress(token.mint, 4, 4) },
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = cs.surfaceContainerHigh,
                                        modifier = Modifier.heightIn(min = 38.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            SearchInspectGlyph(tint = cs.primary, modifier = Modifier.size(12.dp))
                                            Text(
                                                text = "X-Ray",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.primary,
                                            )
                                        }
                                    }
                                }
                                if (idx < visibleTokens.lastIndex) {
                                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                                }
                            }
                        }
                    }
                }

                CoinGeckoAttributionChip(isOnchainDex = cluster != ClusterConfig.DEVNET)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SpendWalletPickerSheet(
    cluster: ClusterConfig,
    activePubkey: String?,
    savedWallets: List<SavedWallet>,
    onSelectWallet: (walletId: String) -> Unit,
    onConnectOrAddWallet: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = SolVeltSpacing.xl)
                .padding(bottom = SolVeltSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Spend Wallet · ${cluster.label}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Choose which wallet pays invoices on ${cluster.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }

            if (savedWallets.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainerLow,
                ) {
                    Text(
                        text = if (activePubkey != null) {
                            "Active wallet: ${shortenAddress(activePubkey, 6, 6)}"
                        } else {
                            "No saved ${cluster.label} wallets yet. Connect a wallet to add one."
                        },
                        modifier = Modifier.padding(SolVeltSpacing.lg),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm)) {
                    savedWallets.forEach { saved ->
                        val selected = (activePubkey != null && saved.address == activePubkey) ||
                            (activePubkey == null && saved.isActive)
                        Surface(
                            onClick = { onSelectWallet(saved.id) },
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.4f),
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .padding(horizontal = SolVeltSpacing.lg, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else cs.surfaceContainerHigh,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        WalletGlyph(
                                            tint = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = saved.label.ifBlank { shortenAddress(saved.address, 6, 6) },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = shortenAddress(saved.address, 6, 6),
                                        style = SolVeltTextStyles.Address,
                                        color = if (selected) {
                                            cs.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            cs.onSurfaceVariant
                                        },
                                    )
                                }
                                if (selected) {
                                    CheckCircleGlyph(
                                        tint = cs.onPrimary,
                                        fillColor = cs.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onConnectOrAddWallet,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                PlusGlyph(tint = cs.onPrimary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
                Text("Connect / Add Wallet", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerLaunchpadView(
    manualUriInput: String,
    isBusy: Boolean,
    nfcAvailable: Boolean,
    onOpenQrScanner: () -> Unit,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val context = LocalContext.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SolVeltSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        QrScanGlyph(tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scan & Pay",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Instant Solana Pay checkout",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = onOpenQrScanner,
                enabled = !isBusy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
            ) {
                QrScanGlyph(tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Scan Merchant QR",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (nfcAvailable) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = cs.secondaryContainer.copy(alpha = 0.72f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NfcWaveGlyph(tint = cs.onSecondaryContainer, modifier = Modifier.size(14.dp))
                        Text(
                            text = "NFC tap-to-pay ready",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSecondaryContainer,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = manualUriInput,
                onValueChange = onManualUriChange,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                label = { Text("Paste Solana Pay URI") },
                placeholder = { Text("solana:merchant?amount=15.00&spl-token=…") },
                textStyle = SolVeltTextStyles.Address,
                maxLines = 2,
                trailingIcon = {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            val clip = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                ?.trim()
                            if (!clip.isNullOrBlank()) {
                                onManualUriChange(clip)
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Paste")
                    }
                },
            )

            AnimatedVisibility(
                visible = manualUriInput.trim().isNotEmpty(),
                enter = fadeIn(motion.fastEffectsSpec()) + expandVertically(motion.fastSpatialSpec()),
                exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
            ) {
                OutlinedButton(
                    onClick = { onIngestUri(manualUriInput.trim()) },
                    enabled = !isBusy && manualUriInput.trim().startsWith("solana:", ignoreCase = true),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("Load Payment Link", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerCheckoutSheet(
    invoice: TapSettleInvoice,
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    onConnect: () -> Unit,
    onRefreshBuyerTokens: () -> Unit,
    onSelectBuyerToken: (LiquidTokenDto) -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
    onResetInvoice: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic

    val targetMerchant = invoice.resolvedMerchantPubkey ?: invoice.merchantInput
    val isSelfRecipient = connectedPubkey != null && connectedPubkey == targetMerchant
    val recipientDisplay = when {
        invoice.skrDomain != null && invoice.resolvedMerchantPubkey != null ->
            "${invoice.skrDomain} (${shortenAddress(invoice.resolvedMerchantPubkey, 4, 4)})"
        else -> shortenAddress(invoice.merchantInput, 5, 5)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SolVeltSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
        ) {
            InvoiceMerchantBrandingBanner(
                profile = invoice.merchantProfile,
                fallbackLabel = invoice.merchantLabel,
                merchantDisplay = recipientDisplay,
                cluster = cluster,
                compact = true,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Bill ${invoice.invoiceId}",
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                StageBadgePill(stage = invoice.stage)
            }

            SettlementTimeline(stage = invoice.stage)

            // Amount summary card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Merchant Receives",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                        )
                        invoice.fiatDisplay?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                        }
                    }
                    Text(
                        text = "${invoice.targetUsdcDisplay} USDC",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = cs.onSurface,
                    )
                    if (invoice.itemNote.isNotBlank()) {
                        Text(
                            text = "Item: ${invoice.itemNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }

            if (isSelfRecipient) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = sem.warningContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AlertTriangleGlyph(tint = sem.onWarningContainer, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Connected wallet matches the merchant address. Paying your own wallet moves 0 net funds and fails receipt verification — switch your spending wallet or use Demo Store.",
                                style = MaterialTheme.typography.bodySmall,
                                color = sem.onWarningContainer,
                            )
                        }
                        OutlinedButton(
                            onClick = onSwitchToDemoMerchant,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Switch Recipient to Demo Store")
                        }
                    }
                }
            }

            // Token Selector Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Pay With",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(
                    onClick = onRefreshBuyerTokens,
                    enabled = !uiState.buyerTokensLoading && connectedPubkey != null,
                    modifier = Modifier.heightIn(min = 42.dp),
                ) {
                    Text(if (uiState.buyerTokensLoading) "Syncing…" else "Refresh Balances")
                }
            }

            val selectableTokens = remember(uiState.buyerTokens, cluster) {
                if (uiState.buyerTokens.isNotEmpty()) {
                    uiState.buyerTokens
                } else {
                    buildList {
                        add(
                            LiquidTokenDto(
                                mint = cluster.usdcMint,
                                symbol = "USDC",
                                name = if (cluster == ClusterConfig.DEVNET) "Devnet USDC" else "USD Coin",
                                decimals = TapSettleStateMachine.USDC_DECIMALS,
                                balance = "—",
                            ),
                        )
                        if (cluster == ClusterConfig.DEVNET) {
                            add(
                                LiquidTokenDto(
                                    mint = SolanaPda.SOL_MINT_BASE58,
                                    symbol = "SOL",
                                    name = "Devnet SOL",
                                    decimals = 9,
                                    balance = "—",
                                ),
                            )
                        }
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(selectableTokens, key = { it.mint }) { token ->
                    PayTokenTile(
                        token = token,
                        selected = invoice.selectedInputMint == token.mint,
                        enabled = !uiState.isBusy,
                        hideBalances = uiState.hideBuyerBalances,
                        onSelect = { onSelectBuyerToken(token) },
                        onVerifyInLensRug = {
                            onVerifyTokenInLensRug(
                                token.mint,
                                token.symbol.ifBlank { shortenAddress(token.mint, 4, 4) },
                            )
                        },
                    )
                }
            }

            CoinGeckoAttributionChip(isOnchainDex = cluster != ClusterConfig.DEVNET)

            // Quote Preview + 25-Second Freshness Timer OR Request Quote CTA
            val quote = invoice.quote
            if (quote == null) {
                Button(
                    onClick = { if (connectedPubkey != null) onRequestQuote() else onConnect() },
                    enabled = !uiState.isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                ) {
                    if (uiState.isBusy) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(uiState.busyLabel ?: "Quoting route…")
                    } else {
                        SparkleSwapGlyph(tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (connectedPubkey != null) {
                                "Lock Live ${invoice.selectedTokenSymbol} Quote"
                            } else {
                                "Connect Wallet to Quote"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                QuoteRouteAndTimerCard(
                    invoice = invoice,
                    quote = quote,
                    isBusy = uiState.isBusy,
                    busyLabel = uiState.busyLabel,
                    connected = connectedPubkey != null,
                    isSelfRecipient = isSelfRecipient,
                    onConnect = onConnect,
                    onRefreshQuote = onRequestQuote,
                    onPayInvoice = onPayInvoice,
                    onResetInvoice = onResetInvoice,
                )
            }
        }
    }
}

@Composable
private fun PayTokenTile(
    token: LiquidTokenDto,
    selected: Boolean,
    enabled: Boolean,
    hideBalances: Boolean,
    onSelect: () -> Unit,
    onVerifyInLensRug: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val symbol = token.symbol.ifBlank { shortenAddress(token.mint, 3, 3) }
    Surface(
        onClick = onSelect,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Column(
            modifier = Modifier
                .width(146.dp)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TokenAvatarBadge(
                    symbol = symbol,
                    isRwa = token.tokenType.equals("rwa", ignoreCase = true),
                    isNativeSol = token.mint == SolanaPda.SOL_MINT_BASE58,
                    size = 30.dp,
                )
                Surface(
                    onClick = onVerifyInLensRug,
                    shape = RoundedCornerShape(999.dp),
                    color = cs.surface,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchInspectGlyph(tint = cs.primary, modifier = Modifier.size(10.dp))
                        Text(
                            text = "X-Ray",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Column {
                Text(
                    text = symbol,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = formatTokenBalanceLine(token, hidden = hideBalances),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuoteRouteAndTimerCard(
    invoice: TapSettleInvoice,
    quote: PosQuoteResponseDto,
    isBusy: Boolean,
    busyLabel: String?,
    connected: Boolean,
    isSelfRecipient: Boolean = false,
    onConnect: () -> Unit,
    onRefreshQuote: () -> Unit,
    onPayInvoice: () -> Unit,
    onResetInvoice: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic

    val quoteSessionKey = remember(quote) {
        quote.requestId ?: "${quote.inputMint}_${quote.inAmountAtomic}_${quote.minGuaranteedUsdcAtomic}"
    }
    var secondsLeft by remember(quoteSessionKey) { mutableIntStateOf(QUOTE_FRESHNESS_SECONDS) }

    LaunchedEffect(quoteSessionKey) {
        secondsLeft = QUOTE_FRESHNESS_SECONDS
        while (secondsLeft > 0) {
            delay(1_000L)
            secondsLeft -= 1
        }
    }

    val isExpired = secondsLeft <= 0
    val isWarning = secondsLeft in 1..6

    val inFormatted = remember(quote.inAmountAtomic, invoice.selectedTokenDecimals) {
        TapSettleStateMachine.formatRawTokenAmount(quote.inAmountAtomic, invoice.selectedTokenDecimals)
    }
    val guaranteedDisplay = remember(quote) {
        if (quote.routeMode == RouteMode.SOL_DIRECT_DEVNET) {
            val lamports = quote.minGuaranteedLamports ?: quote.inAmountAtomic
            "${TapSettleStateMachine.formatRawTokenAmount(lamports, 9)} SOL"
        } else {
            "${TapSettleStateMachine.formatRawTokenAmount(quote.minGuaranteedUsdcAtomic, TapSettleStateMachine.USDC_DECIMALS)} USDC"
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Freshness Progress Bar + Router Strip
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (isExpired || isWarning) sem.warning.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.55f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RouterBadgeChip(
                        routeMode = quote.routeMode,
                        routerName = quote.router,
                        topUpRequoted = quote.topUpRequoted,
                    )
                    Surface(
                        onClick = onRefreshQuote,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(999.dp),
                        color = if (isExpired || isWarning) sem.warningContainer else cs.surfaceContainerHighest,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ClockGlyph(
                                tint = if (isExpired || isWarning) sem.onWarningContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (isExpired) "Refresh Quote" else "${secondsLeft}s",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = if (isExpired || isWarning) sem.onWarningContainer else cs.onSurfaceVariant,
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { (secondsLeft.toFloat() / QUOTE_FRESHNESS_SECONDS.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (isExpired || isWarning) sem.warning else sem.success,
                    trackColor = cs.surfaceContainerHighest,
                )

                // Visual 2-column Route Confirmation Strip: You Pay -> Guaranteed Min
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "You Pay",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                        Text(
                            text = "$inFormatted ${invoice.selectedTokenSymbol}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.ExtraBold,
                            color = cs.onSurface,
                        )
                    }
                    SparkleSwapGlyph(tint = cs.primary, modifier = Modifier.size(18.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Guaranteed Min",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                        Text(
                            text = guaranteedDisplay,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.ExtraBold,
                            color = sem.success,
                        )
                    }
                }

                quote.priceImpactPct?.let { impact ->
                    val impactFormatted = if (kotlin.math.abs(impact) < 0.01) {
                        "<0.01%"
                    } else {
                        String.format(Locale.US, "%.2f%%", impact)
                    }
                    Text(
                        text = "Est. price impact: $impactFormatted • Verified post-minus-pre receipt",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }

        // Primary Sign & Pay CTA (auto re-quotes if expired, or prompts wallet connection if disconnected)
        Button(
            onClick = {
                when {
                    !connected -> onConnect()
                    isExpired -> onRefreshQuote()
                    else -> onPayInvoice()
                }
            },
            enabled = !isBusy && !isSelfRecipient,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            if (isBusy) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = busyLabel ?: "Signing & Submitting…",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            } else if (!connected) {
                Text(
                    text = "Connect Wallet to Pay",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            } else if (isSelfRecipient) {
                Text(
                    text = "Switch Wallet to Pay",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            } else if (isExpired) {
                Text(
                    text = "Refresh Expired Quote",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Text(
                    text = "Sign & Pay $inFormatted ${invoice.selectedTokenSymbol}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = onRefreshQuote,
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Re-Quote")
            }
            TextButton(
                onClick = onResetInvoice,
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel", color = cs.error)
            }
        }
    }
}

@Composable
private fun BuyerQuickUtilitiesBar(
    isBusy: Boolean,
    onScanAnotherQr: () -> Unit,
    onClearInvoice: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = onScanAnotherQr,
            enabled = !isBusy,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
        ) {
            Text("Scan Different QR")
        }
        TextButton(
            onClick = onClearInvoice,
            enabled = !isBusy,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text("Clear Bill")
        }
    }
}

// ---------------------------------------------------------------------------
// Shared Settlement Outcome Card (Used by BOTH Merchant & Buyer modes)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettlementOutcomeCard(
    invoice: TapSettleInvoice,
    uiState: TapSettleUiState,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
    onResumeListening: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    val recipientDisplay = when {
        invoice.skrDomain != null && invoice.resolvedMerchantPubkey != null ->
            "${invoice.skrDomain} (${shortenAddress(invoice.resolvedMerchantPubkey, 4, 4)})"
        else -> shortenAddress(invoice.merchantInput, 5, 5)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SolVeltSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
        ) {
            InvoiceMerchantBrandingBanner(
                profile = invoice.merchantProfile,
                fallbackLabel = invoice.merchantLabel,
                merchantDisplay = recipientDisplay,
                cluster = invoice.cluster,
                compact = true,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Receipt ${invoice.invoiceId}",
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                StageBadgePill(stage = invoice.stage)
            }

            SettlementTimeline(stage = invoice.stage)

            val verify = invoice.verifyResult
            when (invoice.stage) {
                PaymentStage.PAID -> {
                    val isSolSettlement =
                        (invoice.settledMint ?: invoice.quote?.outputMint) == SolanaPda.SOL_MINT_BASE58
                    val receivedFormatted = verify?.receivedAtomic?.let { raw ->
                        if (isSolSettlement) {
                            "+${TapSettleStateMachine.formatRawTokenAmount(raw, 9)} SOL"
                        } else {
                            "+${TapSettleStateMachine.formatRawTokenAmount(raw, TapSettleStateMachine.USDC_DECIMALS)} USDC"
                        }
                    } ?: "+${invoice.targetUsdcDisplay} USDC"

                    VerifiedPaidCelebration(
                        accentColor = sem.success,
                        amountLabel = receivedFormatted,
                        subtitle = "Verified on ${invoice.cluster.label} via confirmed balance delta",
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            invoice.fiatDisplay?.let { OutcomeRow("Bill Total", it) }
                            if (invoice.itemNote.isNotBlank()) OutcomeRow("Item", invoice.itemNote)
                            if (invoice.taxRateBps > 0 && invoice.taxFiatDisplay != null) {
                                OutcomeRow(invoice.taxLabel, invoice.taxFiatDisplay)
                            }
                            if (invoice.tipPercent > 0) OutcomeRow("Tip", "+${invoice.tipPercent}%")
                            if (invoice.splitCount > 1) OutcomeRow("Split", "1/${invoice.splitCount}")
                            verify?.slot?.let { OutcomeRow("Confirmed Slot", it.toString()) }
                            invoice.signature?.let { sig ->
                                OutcomeRow("Tx Signature", shortenAddress(sig, 8, 8))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val matchingRecord = uiState.receiptHistory.firstOrNull {
                                    it.invoiceId == invoice.invoiceId
                                } ?: buildFallbackReceiptRecord(invoice, receivedFormatted, isSolSettlement)
                                scope.launch {
                                    ReceiptCardRenderer.exportAndShareReceipt(context, matchingRecord)
                                        .onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.message ?: "Unable to export receipt card",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .weight(1.1f)
                                .heightIn(min = 50.dp),
                        ) {
                            ShareGlyph(tint = cs.primary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share Receipt", maxLines = 1)
                        }

                        invoice.explorerUrl?.let { url ->
                            OutlinedButton(
                                onClick = { uriHandler.openUri(url) },
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp),
                            ) {
                                Text("Explorer", maxLines = 1)
                            }
                        }
                    }

                    Button(
                        onClick = onResetInvoice,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp),
                    ) {
                        Text(
                            text = "New Sale / Done",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                PaymentStage.UNDERPAID, PaymentStage.FAILED -> {
                    val isUnderpaid = invoice.stage == PaymentStage.UNDERPAID ||
                        verify?.status == VerifyReceiptStatus.UNDERPAID
                    val isReplayed = verify?.status == VerifyReceiptStatus.REPLAYED
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = if (isUnderpaid) sem.warningContainer else cs.errorContainer,
                        border = if (isReplayed) BorderStroke(1.5.dp, cs.error) else null,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AlertTriangleGlyph(
                                    tint = if (isUnderpaid) sem.onWarningContainer else cs.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = when {
                                        isReplayed -> "Replay Blocked — Do Not Release Goods"
                                        isUnderpaid -> "Confirmed Underpayment"
                                        else -> "Verification Failed"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isUnderpaid) sem.onWarningContainer else cs.onErrorContainer,
                                )
                            }
                            Text(
                                text = invoice.statusMessage
                                    ?: "On-chain balance delta did not satisfy the minimum guaranteed settlement target.",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isUnderpaid) sem.onWarningContainer else cs.onErrorContainer,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onResumeListening != null && !isReplayed) {
                            Button(
                                onClick = onResumeListening,
                                enabled = !uiState.isBusy,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp),
                            ) {
                                Text("Keep Listening")
                            }
                        } else if (!isReplayed && !invoice.signature.isNullOrBlank()) {
                            Button(
                                onClick = onRetryVerify,
                                enabled = !uiState.isBusy,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp),
                            ) {
                                Text("Re-Check Receipt")
                            }
                        }
                        OutlinedButton(
                            onClick = onResetInvoice,
                            enabled = !uiState.isBusy,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp),
                        ) {
                            Text("Start Over")
                        }
                    }

                    invoice.explorerUrl?.let { url ->
                        TextButton(
                            onClick = { uriHandler.openUri(url) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Inspect on Solana Explorer")
                        }
                    }
                }

                else -> {
                    // SIGNED / SUBMITTED / CONFIRMED polling in progress
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LoadingIndicator(modifier = Modifier.size(22.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = uiState.busyLabel ?: "Verifying settlement on-chain…",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = invoice.statusMessage
                                        ?: "Checking post-minus-pre token balance delta on ${invoice.cluster.label}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!invoice.signature.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = onRetryVerify,
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Check Now")
                            }
                        }
                        invoice.explorerUrl?.let { url ->
                            OutlinedButton(
                                onClick = { uriHandler.openUri(url) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Explorer")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutcomeRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
        )
    }
}

private fun buildFallbackReceiptRecord(
    invoice: TapSettleInvoice,
    receivedDisplay: String,
    isSolSettlement: Boolean,
): VerifiedReceiptRecord = VerifiedReceiptRecord(
    invoiceId = invoice.invoiceId,
    cluster = invoice.cluster.proxyCluster,
    fiatDisplay = invoice.fiatDisplay.orEmpty(),
    subtotalFiatDisplay = invoice.subtotalFiatDisplay.orEmpty(),
    taxLabel = invoice.taxLabel,
    taxRateBps = invoice.taxRateBps,
    taxFiatDisplay = invoice.taxFiatDisplay.orEmpty(),
    receivedDisplay = receivedDisplay,
    receivedUsdcEquivalent = invoice.targetUsdcDisplay.toDoubleOrNull() ?: 0.0,
    settlementSymbol = if (isSolSettlement) "SOL" else "USDC",
    receivedAtomic = invoice.verifyResult?.receivedAtomic ?: invoice.targetUsdcAtomic,
    merchantLabel = invoice.merchantLabel,
    merchantPubkey = invoice.effectiveMerchantPubkey ?: invoice.merchantInput,
    signature = invoice.signature.orEmpty(),
    explorerUrl = invoice.explorerUrl ?: invoice.cluster.explorerTxUrl(invoice.signature.orEmpty()),
    slot = invoice.verifyResult?.slot,
    tipPercent = invoice.tipPercent,
    splitCount = invoice.splitCount,
    itemNote = invoice.itemNote,
    verifiedAtEpochMs = System.currentTimeMillis(),
    merchantProfile = invoice.merchantProfile,
)
