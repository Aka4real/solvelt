package com.solvelt.app.feature.tapsettle

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.MerchantLogoAvatar
import com.solvelt.app.feature.account.MerchantTier
import com.solvelt.app.ui.theme.SolVeltSpacing
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MerchantModeContent(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onSelectTipPercent: (Int) -> Unit,
    onSelectSplitCount: (Int) -> Unit,
    onItemNoteChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onSimulateTapCheckout: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
    onClearReceiptHistory: () -> Unit,
    onOpenMerchantSettings: () -> Unit,
    onToggleSoundbox: () -> Unit = {},
    onTestSoundbox: () -> Unit = {},
    onSelectPosInputMode: (PosInputMode) -> Unit = {},
    onIncrementCartItem: (String) -> Unit = {},
    onDecrementCartItem: (String) -> Unit = {},
    onClearCart: () -> Unit = {},
    onAddCatalogItem: (name: String, priceFiat: Double) -> Unit = { _, _ -> },
    onUpdateCatalogItem: (id: String, name: String, priceFiat: Double) -> Unit = { _, _, _ -> },
    onDeleteCatalogItem: (String) -> Unit = {},
    onResetCatalogDefaults: () -> Unit = {},
    onOpenTreasurySweep: () -> Unit = {},
    onDismissTreasurySweep: () -> Unit = {},
    onSelectSweepAsset: (String) -> Unit = {},
    onSelectSweepPercent: (Int) -> Unit = {},
    onSweepAmountChange: (String) -> Unit = {},
    onRefreshSweepQuote: () -> Unit = {},
    onExecuteMainnetSweep: () -> Unit = {},
    onExecuteDevnetVaultSweep: () -> Unit = {},
    onSwitchToMainnet: () -> Unit = {},
    onToggleMerchantAutoWatch: () -> Unit = {},
) {
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showReceiptsSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }

    val connectedPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Connecting, WalletUiState.Disconnected -> null
    }

    val registeredProfile = uiState.merchantProfile.takeIf { it.hasBusinessDetails }
    val activeTaxBps = registeredProfile?.taxRateBps ?: 0
    val rawAmount = uiState.amountInput.toDoubleOrNull() ?: 0.0
    val breakdown = remember(rawAmount, activeTaxBps, uiState.tipPercent, uiState.splitCount) {
        TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = rawAmount,
            taxRateBps = activeTaxBps,
            tipPercent = uiState.tipPercent,
            splitCount = uiState.splitCount,
        )
    }

    if (showCurrencyPicker) {
        CurrencyPickerSheet(
            selectedCurrency = uiState.currency,
            rates = uiState.rates,
            isLoadingRates = uiState.ratesLoading,
            onRefreshRates = onRefreshRates,
            onSelectCurrency = onSelectCurrency,
            onDismiss = { showCurrencyPicker = false },
        )
    }

    if (showToolsSheet) {
        PosToolsMenuSheet(
            uiState = uiState,
            connectedPubkey = connectedPubkey,
            perSplitFiat = breakdown.perSplitFiat,
            onToggleSoundbox = onToggleSoundbox,
            onTestSoundbox = onTestSoundbox,
            onSelectPosInputMode = onSelectPosInputMode,
            onSelectTipPercent = onSelectTipPercent,
            onSelectSplitCount = onSelectSplitCount,
            onItemNoteChange = onItemNoteChange,
            onSelectMerchantMode = onSelectMerchantMode,
            onCustomMerchantChange = onCustomMerchantChange,
            onOpenLedger = {
                showToolsSheet = false
                showReceiptsSheet = true
            },
            onOpenTreasurySweep = {
                showToolsSheet = false
                onOpenTreasurySweep()
            },
            onOpenMerchantSettings = {
                showToolsSheet = false
                onOpenMerchantSettings()
            },
            onDismiss = { showToolsSheet = false },
        )
    }

    if (showReceiptsSheet) {
        VerifiedReceiptsSheet(
            records = uiState.receiptHistory,
            sweeps = uiState.sweepHistory,
            todayCount = uiState.todayVerifiedCount,
            todayUsdcTotal = uiState.todayVerifiedUsdcTotal,
            cloudReceiptsSyncing = uiState.cloudReceiptsSyncing,
            onOpenTreasurySweep = {
                showReceiptsSheet = false
                onOpenTreasurySweep()
            },
            onClearAll = {
                onClearReceiptHistory()
                showReceiptsSheet = false
            },
            onDismiss = { showReceiptsSheet = false },
        )
    }

    if (uiState.treasurySweep.visible) {
        TreasurySweepSheet(
            sweepState = uiState.treasurySweep,
            cluster = cluster,
            connectedPubkey = connectedPubkey,
            todayVerifiedCount = uiState.todayVerifiedCount,
            todayVerifiedUsdcTotal = uiState.todayVerifiedUsdcTotal,
            onSelectPercent = onSelectSweepPercent,
            onAmountUsdcChange = onSweepAmountChange,
            onSelectAsset = onSelectSweepAsset,
            onRefreshQuote = onRefreshSweepQuote,
            onExecuteMainnetSweep = onExecuteMainnetSweep,
            onExecuteDevnetVaultSweep = onExecuteDevnetVaultSweep,
            onSwitchToMainnet = onSwitchToMainnet,
            onDismiss = onDismissTreasurySweep,
        )
    }

    val invoice = uiState.invoice
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
    ) {
        when {
            invoice == null -> {
                MerchantPosTerminal(
                    uiState = uiState,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
                    breakdown = breakdown,
                    onOpenCurrencyPicker = { showCurrencyPicker = true },
                    onOpenToolsSheet = { showToolsSheet = true },
                    onRefreshRates = onRefreshRates,
                    onKeypadPress = onKeypadPress,
                    onSelectPreset = onSelectPreset,
                    onCreateInvoice = onCreateInvoice,
                    onOpenMerchantSettings = onOpenMerchantSettings,
                    onSelectPosInputMode = onSelectPosInputMode,
                    onIncrementCartItem = onIncrementCartItem,
                    onDecrementCartItem = onDecrementCartItem,
                    onClearCart = onClearCart,
                    onAddCatalogItem = onAddCatalogItem,
                    onUpdateCatalogItem = onUpdateCatalogItem,
                    onDeleteCatalogItem = onDeleteCatalogItem,
                    onResetCatalogDefaults = onResetCatalogDefaults,
                )
            }
            invoice.stage == PaymentStage.CREATED || invoice.stage == PaymentStage.QUOTED -> {
                MerchantActiveInvoiceView(
                    invoice = invoice,
                    uiState = uiState,
                    onToggleMerchantAutoWatch = onToggleMerchantAutoWatch,
                    onSimulateTapCheckout = onSimulateTapCheckout,
                    onExternalSigChange = onExternalSigChange,
                    onVerifyExternalSig = onVerifyExternalSig,
                    onResetInvoice = onResetInvoice,
                )
            }
            else -> {
                SettlementOutcomeCard(
                    invoice = invoice,
                    uiState = uiState,
                    onRetryVerify = onRetryVerify,
                    onResetInvoice = onResetInvoice,
                    onResumeListening = onToggleMerchantAutoWatch,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantPosTerminal(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    breakdown: TapSettleStateMachine.InvoiceAmountBreakdown,
    onOpenCurrencyPicker: () -> Unit,
    onOpenToolsSheet: () -> Unit,
    onRefreshRates: () -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onCreateInvoice: () -> Unit,
    onOpenMerchantSettings: () -> Unit,
    onSelectPosInputMode: (PosInputMode) -> Unit,
    onIncrementCartItem: (String) -> Unit,
    onDecrementCartItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onAddCatalogItem: (name: String, priceFiat: Double) -> Unit,
    onUpdateCatalogItem: (id: String, name: String, priceFiat: Double) -> Unit,
    onDeleteCatalogItem: (String) -> Unit,
    onResetCatalogDefaults: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val motion = MaterialTheme.motionScheme

    val registeredProfile = uiState.merchantProfile.takeIf { it.hasBusinessDetails }
    val activeTaxBps = registeredProfile?.taxRateBps ?: 0
    val taxLabel = registeredProfile?.taxLabel?.trim()?.ifBlank { "VAT" } ?: "VAT"
    val rawAmount = uiState.amountInput.toDoubleOrNull() ?: 0.0

    val usdcRate = uiState.rates?.usdcRates?.get(uiState.currency)
    val indicativeUsdcDisplay = remember(breakdown.perSplitFiat, usdcRate) {
        if (usdcRate != null && usdcRate > 0.0 && breakdown.perSplitFiat > 0.0) {
            val atomic = TapSettleStateMachine.computeIndicativeUsdcRaw(breakdown.perSplitFiat, usdcRate)
            TapSettleStateMachine.formatRawTokenAmount(atomic.toString())
        } else {
            null
        }
    }

    val heroDisplayText = remember(uiState.currency, uiState.amountInput) {
        formatLiveTypedAmount(uiState.currency, uiState.amountInput)
    }

    val recipientSummary = when (uiState.merchantMode) {
        MerchantTargetMode.CONNECTED_WALLET -> connectedPubkey?.let { shortenAddress(it, 4, 4) } ?: "Connect Wallet"
        MerchantTargetMode.BUSINESS_WALLET -> uiState.merchantProfile.receivingWallet.trim()
            .takeIf { it.isNotBlank() }
            ?.let { if (it.endsWith(".skr", ignoreCase = true)) it.lowercase() else shortenAddress(it, 4, 4) }
            ?: "Business Wallet"
        MerchantTargetMode.DEMO_MERCHANT -> "Demo Store"
        MerchantTargetMode.CUSTOM -> uiState.customMerchantInput.trim().takeIf { it.isNotBlank() }?.let {
            if (it.endsWith(".skr", ignoreCase = true)) it.lowercase() else shortenAddress(it, 4, 4)
        } ?: "Set Address"
    }

    val toolsHaveActiveState = hasNonDefaultPosTools(uiState)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
    ) {
        // Slim top Store Identity header + single 48dp Tools overflow button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MerchantProfileBannerRow(
                profile = uiState.merchantProfile,
                recipientSummary = recipientSummary,
                onOpenMerchantSettings = onOpenMerchantSettings,
                modifier = Modifier.weight(1f),
            )
            PosToolsOverflowButton(
                showIndicatorDot = toolsHaveActiveState,
                onClick = onOpenToolsSheet,
            )
        }

        // Spacious Hero Amount Display Stage (M3 Expressive rounded tonal canvas)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                cs.primary.copy(alpha = 0.14f),
                                cs.tertiary.copy(alpha = 0.05f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .padding(horizontal = SolVeltSpacing.xl, vertical = SolVeltSpacing.xxl),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                ) {
                    // Currency selector pill & cluster pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onOpenCurrencyPicker,
                            shape = RoundedCornerShape(999.dp),
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.38f)),
                            modifier = Modifier.heightIn(min = 42.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${uiState.currency.symbol} ${uiState.currency.displayCode}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                )
                                ChevronDownGlyph(tint = cs.onSurfaceVariant)
                            }
                        }

                        if (uiState.ratesLoading) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LoadingIndicator(modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Syncing FX…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (cluster == ClusterConfig.DEVNET) sem.sandboxContainer else sem.successContainer,
                            ) {
                                Text(
                                    text = if (cluster == ClusterConfig.DEVNET) "DEVNET" else "MAINNET",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (cluster == ClusterConfig.DEVNET) sem.onSandboxContainer else sem.onSuccessContainer,
                                )
                            }
                        }
                    }

                    // Giant Tabular Fiat Display
                    Text(
                        text = heroDisplayText,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = adaptiveHeroFontSize(heroDisplayText),
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (rawAmount > 0.0) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = SolVeltSpacing.xs),
                    )

                    // Live CoinGecko USDC readout pill
                    Surface(
                        onClick = onRefreshRates,
                        shape = RoundedCornerShape(999.dp),
                        color = cs.primaryContainer.copy(alpha = 0.72f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    indicativeUsdcDisplay != null -> "≈ $indicativeUsdcDisplay USDC"
                                    uiState.ratesError != null -> "FX unavailable · Tap to retry"
                                    rawAmount <= 0.0 -> "Enter bill amount"
                                    else -> "Loading live USDC FX…"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer,
                            )
                            fiatRateLineText(uiState.currency, uiState.rates)?.let { rateText ->
                                Text(
                                    text = "• $rateText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }

                    // Active modifier chips shown ONLY when non-default
                    val activeBadges = buildList {
                        if (activeTaxBps > 0 && rawAmount > 0.0) {
                            add("$taxLabel +${registeredProfile?.taxPercentDisplay}")
                        }
                        if (uiState.tipPercent > 0) add("Tip +${uiState.tipPercent}%")
                        if (uiState.splitCount > 1) {
                            val shareText = TapSettleStateMachine.formatFiatAmount(uiState.currency, breakdown.perSplitFiat)
                            add("÷${uiState.splitCount} · $shareText ea")
                        }
                        if (uiState.itemNote.isNotBlank()) add("\"${uiState.itemNote.trim()}\"")
                        if (!uiState.soundboxEnabled) add("Soundbox muted")
                    }
                    if (activeBadges.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(activeBadges) { badge ->
                                Surface(
                                    onClick = onOpenToolsSheet,
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.surfaceContainerHighest,
                                ) {
                                    Text(
                                        text = badge,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // Required visible, hyperlinked CoinGecko attribution directly below FX readout
                    CoinGeckoAttributionChip(isOnchainDex = false)
                }
            }
        }

        // Quick Fiat Amount Presets Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(uiState.currency.presets) { preset ->
                val isSelected = uiState.amountInput == preset.toString()
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPreset(preset) },
                    shape = RoundedCornerShape(999.dp),
                    label = {
                        Text(
                            text = "${uiState.currency.symbol}${NumberFormat.getNumberInstance(Locale.US).format(preset)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    modifier = Modifier.heightIn(min = 42.dp),
                )
            }
        }

        // Clean Tonal 48dp+ M3 Expressive Keypad OR Quick-Tap Menu Grid (toggled via Tools sheet)
        AnimatedContent(
            targetState = uiState.posInputMode,
            transitionSpec = {
                fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "posInputModeSwitch",
        ) { inputMode ->
            when (inputMode) {
                PosInputMode.KEYPAD -> {
                    PosNumericKeypad(
                        enabled = !uiState.isBusy,
                        onKeyPress = onKeypadPress,
                    )
                }
                PosInputMode.CATALOG -> {
                    Column(verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Quick-Tap Menu",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                            TextButton(
                                onClick = { onSelectPosInputMode(PosInputMode.KEYPAD) },
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text("Switch to Keypad")
                            }
                        }
                        PosMenuCatalogGrid(
                            items = uiState.catalogItems,
                            quantities = uiState.cartQuantities,
                            currency = uiState.currency,
                            enabled = !uiState.isBusy,
                            onIncrement = onIncrementCartItem,
                            onDecrement = onDecrementCartItem,
                            onClearCart = onClearCart,
                            onAddItem = onAddCatalogItem,
                            onUpdateItem = onUpdateCatalogItem,
                            onDeleteItem = onDeleteCatalogItem,
                            onResetDefaults = onResetCatalogDefaults,
                        )
                    }
                }
            }
        }

        // Primary Expressive Charge CTA
        Button(
            onClick = onCreateInvoice,
            enabled = !uiState.isBusy && rawAmount > 0.0,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            if (uiState.isBusy) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = uiState.busyLabel ?: "Preparing Invoice…",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                val chargeAmount = if (uiState.splitCount > 1) {
                    TapSettleStateMachine.formatFiatAmount(uiState.currency, breakdown.perSplitFiat)
                } else {
                    heroDisplayText
                }
                val suffix = indicativeUsdcDisplay?.let { " • $it USDC" }.orEmpty()
                Text(
                    text = if (rawAmount > 0.0) "Charge $chargeAmount$suffix" else "Enter Amount to Charge",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PosToolsOverflowButton(
    showIndicatorDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                contentDescription = if (showIndicatorDot) "POS Tools, active modifiers applied" else "POS Tools"
            },
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Box {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MoreDotsGlyph(tint = cs.onSurface, modifier = Modifier.size(16.dp))
                Text(
                    text = "Tools",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                )
            }
            if (showIndicatorDot) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 7.dp, end = 7.dp)
                        .size(8.dp),
                ) {
                    drawCircle(color = cs.primary)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PosToolsMenuSheet(
    uiState: TapSettleUiState,
    connectedPubkey: String?,
    perSplitFiat: Double,
    onToggleSoundbox: () -> Unit,
    onTestSoundbox: () -> Unit,
    onSelectPosInputMode: (PosInputMode) -> Unit,
    onSelectTipPercent: (Int) -> Unit,
    onSelectSplitCount: (Int) -> Unit,
    onItemNoteChange: (String) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onOpenLedger: () -> Unit,
    onOpenTreasurySweep: () -> Unit,
    onOpenMerchantSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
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
            verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "POS Tools & Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Modifiers, soundbox, ledger & shift treasury",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Done")
                }
            }

            // 1. Counter Soundbox toggle + Test Chime
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier.padding(SolVeltSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                color = if (uiState.soundboxEnabled) sem.successContainer else cs.surfaceContainerHigh,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SpeakerGlyph(
                                        muted = !uiState.soundboxEnabled,
                                        tint = if (uiState.soundboxEnabled) sem.onSuccessContainer else cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "Counter Soundbox",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (uiState.soundboxEnabled) "Announces confirmed receipts" else "Audio alerts muted",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = uiState.soundboxEnabled,
                            onCheckedChange = { onToggleSoundbox() },
                        )
                    }
                    OutlinedButton(
                        onClick = onTestSoundbox,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        SpeakerGlyph(muted = false, tint = cs.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Test Chime", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 2. Input Mode Switcher
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier.padding(SolVeltSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.sm),
                ) {
                    Text(
                        text = "Input Mode",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    PosInputModeToggle(
                        activeMode = uiState.posInputMode,
                        enabled = !uiState.isBusy,
                        onSelectMode = { mode ->
                            onSelectPosInputMode(mode)
                            onDismiss()
                        },
                    )
                }
            }

            // 3. Order Modifiers (Tip, Split, Item Note, Settlement Recipient)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier.padding(SolVeltSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.lg),
                ) {
                    TipModifierTray(
                        tipPercent = uiState.tipPercent,
                        onSelectTipPercent = onSelectTipPercent,
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                    SplitModifierTray(
                        splitCount = uiState.splitCount,
                        currency = uiState.currency,
                        perSplitFiat = perSplitFiat,
                        onSelectSplitCount = onSelectSplitCount,
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                    NoteModifierTray(
                        itemNote = uiState.itemNote,
                        onItemNoteChange = onItemNoteChange,
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                    RecipientModifierTray(
                        merchantMode = uiState.merchantMode,
                        customMerchantInput = uiState.customMerchantInput,
                        connectedPubkey = connectedPubkey,
                        businessWallet = uiState.merchantProfile.receivingWallet.trim(),
                        onSelectMerchantMode = onSelectMerchantMode,
                        onCustomMerchantChange = onCustomMerchantChange,
                    )
                }
            }

            // 4. Today's Shift Summary + Ledger + Treasury Sweep + Profile Settings
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier.padding(SolVeltSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = CircleShape,
                            color = sem.successContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                HistoryLedgerGlyph(tint = sem.onSuccessContainer, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Today's Shift Summary",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${uiState.todayVerifiedCount} settled • $${String.format(Locale.US, "%.2f", uiState.todayVerifiedUsdcTotal)} USDC",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenLedger,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                    ) {
                        CsvExportGlyph(tint = cs.primary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Verified Receipts Ledger (CSV) · ${uiState.receiptHistory.size}",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Button(
                        onClick = onOpenTreasurySweep,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                    ) {
                        VaultSweepGlyph(tint = cs.onPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Shift-Close Treasury RWA Sweep",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenMerchantSettings,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                    ) {
                        SlidersGlyph(tint = cs.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Merchant Profile Settings", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PosInputModeToggle(
    activeMode: PosInputMode,
    enabled: Boolean,
    onSelectMode: (PosInputMode) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PosInputMode.entries.forEach { mode ->
            val selected = mode == activeMode
            Surface(
                onClick = { onSelectMode(mode) },
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.6f),
                ),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(
                        text = if (mode == PosInputMode.KEYPAD) "Number Keypad" else "Quick-Tap Menu",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosMenuCatalogGrid(
    items: List<PosCatalogItem>,
    quantities: Map<String, Int>,
    currency: FiatCurrency,
    enabled: Boolean,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit,
    onClearCart: () -> Unit,
    onAddItem: (name: String, priceFiat: Double) -> Unit,
    onUpdateItem: (id: String, name: String, priceFiat: Double) -> Unit,
    onDeleteItem: (String) -> Unit,
    onResetDefaults: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var editingItem by remember { mutableStateOf<PosCatalogItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val totalSelectedCount = quantities.values.sum()

    if (showAddDialog || editingItem != null) {
        CatalogItemEditorDialog(
            currency = currency,
            existing = editingItem,
            onSave = { name, price ->
                val cur = editingItem
                if (cur == null) onAddItem(name, price)
                else onUpdateItem(cur.id, name, price)
                showAddDialog = false
                editingItem = null
            },
            onDelete = editingItem?.let { item ->
                {
                    onDeleteItem(item.id)
                    editingItem = null
                }
            },
            onDismiss = {
                showAddDialog = false
                editingItem = null
            },
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Cart & Catalog Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (totalSelectedCount > 0) {
                        "Cart: $totalSelectedCount item(s)"
                    } else {
                        "Tap to add · Hold to edit"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (totalSelectedCount > 0) FontWeight.Bold else FontWeight.Medium,
                    color = if (totalSelectedCount > 0) cs.primary else cs.onSurfaceVariant,
                )
                if (totalSelectedCount > 0) {
                    TextButton(
                        onClick = onClearCart,
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Text("Clear", color = cs.error)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onResetDefaults,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 42.dp),
                ) {
                    Text("Reset")
                }
                Surface(
                    onClick = { showAddDialog = true },
                    enabled = enabled,
                    shape = RoundedCornerShape(999.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.heightIn(min = 42.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlusGlyph(tint = cs.onPrimaryContainer, modifier = Modifier.size(12.dp))
                        Text(
                            text = "Add Item",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        if (items.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
            ) {
                Text(
                    text = "Menu catalog empty. Tap + Add Item or Reset to restore starter items.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        } else {
            // 2-column grid (regular Rows inside scrollable tab parent — zero nested lazy containers!)
            items.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { item ->
                        val qty = quantities[item.id] ?: 0
                        val selected = qty > 0
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 82.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    enabled = enabled,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onIncrement(item.id)
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        editingItem = item
                                    },
                                ),
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.65f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (qty > 0) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = cs.primary,
                                        ) {
                                            Text(
                                                text = "${qty}x",
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = cs.onPrimary,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = TapSettleStateMachine.formatFiatAmount(currency, item.priceFiat),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant,
                                    )
                                    if (qty > 0) {
                                        Surface(
                                            onClick = { onDecrement(item.id) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = cs.surface,
                                        ) {
                                            Text(
                                                text = " − ",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogItemEditorDialog(
    currency: FiatCurrency,
    existing: PosCatalogItem?,
    onSave: (name: String, priceFiat: Double) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var nameInput by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var priceInput by remember(existing) {
        mutableStateOf(
            existing?.priceFiat?.let { p ->
                if (p % 1.0 == 0.0) p.toLong().toString() else p.toString()
            }.orEmpty(),
        )
    }

    val parsedPrice = priceInput.trim().toDoubleOrNull()
    val canSave = nameInput.trim().isNotBlank() && parsedPrice != null && parsedPrice.isFinite() && parsedPrice > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Menu Item" else "Edit Menu Item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(40) },
                    label = { Text("Item Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = priceInput,
                    onValueChange = { priceInput = it },
                    label = { Text("Price (${currency.displayCode})") },
                    prefix = { Text(currency.symbol) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (nameInput.isNotBlank() && parsedPrice != null) onSave(nameInput.trim(), parsedPrice) },
                enabled = canSave,
            ) {
                Text(if (existing == null) "Add Item" else "Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = cs.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
private fun MerchantProfileBannerRow(
    profile: com.solvelt.app.feature.account.MerchantProfile,
    recipientSummary: String,
    onOpenMerchantSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onOpenMerchantSettings,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (profile.hasBusinessDetails) {
                MerchantLogoAvatar(
                    logoBase64 = profile.logoBase64,
                    businessName = profile.businessName,
                    size = 32.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.businessName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildList {
                            add(if (profile.merchantTier == MerchantTier.PERSONAL) "Personal" else "Commercial")
                            if (profile.taxRateBps > 0) add("${profile.taxLabel} ${profile.taxPercentDisplay}")
                            add(recipientSummary)
                        }.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Surface(
                    modifier = Modifier.size(32.dp),
                    shape = CircleShape,
                    color = cs.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        StorefrontGlyph(tint = cs.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Collect POS",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = recipientSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TipModifierTray(
    tipPercent: Int,
    onSelectTipPercent: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Gratuity / Service Tip",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(0, 5, 10, 15)) { pct ->
                FilterChip(
                    selected = tipPercent == pct,
                    onClick = { onSelectTipPercent(pct) },
                    shape = RoundedCornerShape(999.dp),
                    label = { Text(if (pct == 0) "0%" else "+$pct%") },
                    modifier = Modifier.heightIn(min = 42.dp),
                )
            }
        }
    }
}

@Composable
private fun SplitModifierTray(
    splitCount: Int,
    currency: FiatCurrency,
    perSplitFiat: Double,
    onSelectSplitCount: (Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Split Bill Equally",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            if (splitCount > 1 && perSplitFiat > 0.0) {
                Text(
                    text = "${TapSettleStateMachine.formatFiatAmount(currency, perSplitFiat)} / guest",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(1, 2, 3, 4)) { split ->
                FilterChip(
                    selected = splitCount == split,
                    onClick = { onSelectSplitCount(split) },
                    shape = RoundedCornerShape(999.dp),
                    label = { Text(if (split == 1) "1×" else "÷$split") },
                    modifier = Modifier.heightIn(min = 42.dp),
                )
            }
        }
    }
}

@Composable
private fun NoteModifierTray(
    itemNote: String,
    onItemNoteChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Item Description / Memo (optional)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        OutlinedTextField(
            value = itemNote,
            onValueChange = onItemNoteChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("e.g. Table 4 Espresso, Order #18") },
            trailingIcon = {
                if (itemNote.isNotEmpty()) {
                    TextButton(
                        onClick = { onItemNoteChange("") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Clear")
                    }
                }
            },
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("Espresso", "Lunch Table", "Delivery", "Consultation")) { quick ->
                FilterChip(
                    selected = itemNote == quick,
                    onClick = { onItemNoteChange(quick) },
                    label = { Text(quick) },
                    modifier = Modifier.heightIn(min = 38.dp),
                )
            }
        }
    }
}

@Composable
private fun RecipientModifierTray(
    merchantMode: MerchantTargetMode,
    customMerchantInput: String,
    connectedPubkey: String?,
    businessWallet: String,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Merchant Settlement Destination",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (businessWallet.isNotBlank()) {
                item {
                    FilterChip(
                        selected = merchantMode == MerchantTargetMode.BUSINESS_WALLET,
                        onClick = { onSelectMerchantMode(MerchantTargetMode.BUSINESS_WALLET) },
                        label = {
                            val shortBiz = if (businessWallet.endsWith(".skr", ignoreCase = true)) {
                                businessWallet.lowercase()
                            } else {
                                shortenAddress(businessWallet, 3, 3)
                            }
                            Text("Business ($shortBiz)")
                        },
                        modifier = Modifier.heightIn(min = 42.dp),
                    )
                }
            }
            item {
                FilterChip(
                    selected = merchantMode == MerchantTargetMode.DEMO_MERCHANT,
                    onClick = { onSelectMerchantMode(MerchantTargetMode.DEMO_MERCHANT) },
                    label = { Text("Demo Store") },
                    modifier = Modifier.heightIn(min = 42.dp),
                )
            }
            item {
                FilterChip(
                    selected = merchantMode == MerchantTargetMode.CONNECTED_WALLET,
                    enabled = connectedPubkey != null,
                    onClick = { onSelectMerchantMode(MerchantTargetMode.CONNECTED_WALLET) },
                    label = {
                        Text(
                            if (connectedPubkey != null) {
                                "My Wallet (${shortenAddress(connectedPubkey, 3, 3)})"
                            } else {
                                "Connect Wallet"
                            },
                        )
                    },
                    modifier = Modifier.heightIn(min = 42.dp),
                )
            }
            item {
                FilterChip(
                    selected = merchantMode == MerchantTargetMode.CUSTOM,
                    onClick = { onSelectMerchantMode(MerchantTargetMode.CUSTOM) },
                    label = { Text("Custom / .skr") },
                    modifier = Modifier.heightIn(min = 42.dp),
                )
            }
        }
        if (merchantMode == MerchantTargetMode.CUSTOM) {
            OutlinedTextField(
                value = customMerchantInput,
                onValueChange = onCustomMerchantChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text("Solana address or .skr domain") },
                placeholder = { Text("e.g. merchant.skr or Base58 pubkey") },
                textStyle = SolVeltTextStyles.Address,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Active Merchant Invoice Card + NFC Pulse + Customer Present Dialog
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantActiveInvoiceView(
    invoice: TapSettleInvoice,
    uiState: TapSettleUiState,
    onToggleMerchantAutoWatch: () -> Unit,
    onSimulateTapCheckout: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onResetInvoice: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var showCustomerPresent by remember { mutableStateOf(false) }
    var showExternalVerifier by remember { mutableStateOf(false) }
    val canResumeAutoWatch = invoice.effectiveMerchantPubkey != null && invoice.stage == PaymentStage.CREATED

    if (showCustomerPresent) {
        CustomerPresentDialog(
            invoice = invoice,
            nfcActive = uiState.nfcBroadcastActive,
            autoWatchActive = uiState.merchantAutoWatchActive,
            autoWatchStatus = uiState.merchantAutoWatchStatus,
            canResumeAutoWatch = canResumeAutoWatch,
            onToggleAutoWatch = onToggleMerchantAutoWatch,
            onDismiss = { showCustomerPresent = false },
        )
    }

    val recipientDisplay = when {
        invoice.skrDomain != null && invoice.resolvedMerchantPubkey != null ->
            "${invoice.skrDomain} (${shortenAddress(invoice.resolvedMerchantPubkey, 4, 4)})"
        else -> shortenAddress(invoice.merchantInput, 5, 5)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        text = "Invoice ${invoice.invoiceId}",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    StageBadgePill(stage = invoice.stage)
                }

                SettlementTimeline(stage = invoice.stage)

                // Hero Bill Readout
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "${invoice.targetUsdcDisplay} USDC",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = cs.onSurface,
                    )
                    val subDetails = buildList {
                        invoice.fiatDisplay?.let { add(it) }
                        if (invoice.taxRateBps > 0 && invoice.taxFiatDisplay != null) {
                            add("${invoice.taxLabel} ${invoice.taxFiatDisplay}")
                        }
                        if (invoice.tipPercent > 0) add("Tip +${invoice.tipPercent}%")
                        if (invoice.splitCount > 1) add("Share 1/${invoice.splitCount}")
                    }.joinToString(" • ")
                    if (subDetails.isNotBlank()) {
                        Text(
                            text = subDetails,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (invoice.itemNote.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = cs.secondaryContainer,
                        ) {
                            Text(
                                text = "Item: ${invoice.itemNote}",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSecondaryContainer,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                // Live QR Stage with subtle animated NFC pulse halo when HCE active
                Box(contentAlignment = Alignment.Center) {
                    if (uiState.nfcBroadcastActive) {
                        NfcPulseRings(
                            ringColor = cs.primary,
                            modifier = Modifier.size(254.dp),
                        )
                    }
                    QrCodeCanvas(
                        content = invoice.solanaPayUri,
                        sizeDp = 192.dp,
                    )
                }

                // Contactless / QR status pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (uiState.nfcBroadcastActive) cs.primaryContainer else cs.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NfcWaveGlyph(
                            tint = if (uiState.nfcBroadcastActive) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (uiState.nfcBroadcastActive) {
                                "HCE NFC broadcasting • or scan Solana Pay QR"
                            } else {
                                "Ready to scan with SolVelt or Solana Pay wallet"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (uiState.nfcBroadcastActive) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Live Automatic Incoming Payment Watcher Indicator
                MerchantAutoWatchPill(
                    active = uiState.merchantAutoWatchActive,
                    statusText = uiState.merchantAutoWatchStatus,
                    canResume = canResumeAutoWatch,
                    onToggle = onToggleMerchantAutoWatch,
                )

                // Primary Production CTA: Present Fullscreen QR to Customer
                Button(
                    onClick = { showCustomerPresent = true },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                ) {
                    QrScanGlyph(tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Present Fullscreen QR",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                // Utility Strip: Share | Copy URI
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            sharePaymentRequest(
                                context = context,
                                uri = invoice.solanaPayUri,
                                invoiceId = invoice.invoiceId,
                                amountDisplay = invoice.fiatDisplay ?: "${invoice.targetUsdcDisplay} USDC",
                                merchantLabel = invoice.merchantLabel,
                            )
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        ShareGlyph(tint = cs.primary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Solana Pay URI", invoice.solanaPayUri))
                            Toast.makeText(context, "Payment link copied", Toast.LENGTH_SHORT).show()
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        CopyGlyph(tint = cs.primary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy", maxLines = 1)
                    }
                }

                // Secondary Self-Pay / Devnet Test Action
                OutlinedButton(
                    onClick = onSimulateTapCheckout,
                    enabled = !uiState.isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    NfcWaveGlyph(tint = cs.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (invoice.cluster == ClusterConfig.DEVNET) {
                            "Simulate Customer Pay (Devnet)"
                        } else {
                            "Pay on This Device"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { showExternalVerifier = !showExternalVerifier },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        SearchInspectGlyph(tint = cs.primary, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (showExternalVerifier) "Hide Tx Verifier" else "Paid Externally? Verify Tx")
                    }
                    TextButton(
                        onClick = onResetInvoice,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Cancel Sale", color = cs.error)
                    }
                }

                AnimatedVisibility(visible = showExternalVerifier) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = uiState.externalSignatureInput,
                            onValueChange = onExternalSigChange,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true,
                            label = { Text("Customer transaction signature") },
                            placeholder = { Text("Paste Base58 Solana tx signature…") },
                            textStyle = SolVeltTextStyles.Address,
                        )
                        Button(
                            onClick = { onVerifyExternalSig(uiState.externalSignatureInput) },
                            enabled = !uiState.isBusy && uiState.externalSignatureInput.trim().length >= 32,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Verify Confirmed Receipt On-Chain")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MerchantAutoWatchPill(
    active: Boolean,
    statusText: String?,
    canResume: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val pulse = rememberInfiniteTransition(label = "autoWatchPulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotAlpha",
    )
    val dotScale by pulse.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotScale",
    )

    val containerColor = when {
        active -> sem.successContainer.copy(alpha = 0.72f)
        !canResume && statusText != null -> sem.warningContainer.copy(alpha = 0.65f)
        else -> cs.surfaceContainerHigh
    }
    val contentColor = when {
        active -> sem.onSuccessContainer
        !canResume && statusText != null -> sem.onWarningContainer
        else -> cs.onSurfaceVariant
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.22f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    if (active) {
                        drawCircle(
                            color = contentColor.copy(alpha = 0.28f * dotAlpha),
                            radius = (size.minDimension / 2f) * dotScale,
                        )
                    }
                    drawCircle(
                        color = if (active) contentColor.copy(alpha = 0.7f + 0.3f * dotAlpha) else contentColor.copy(alpha = 0.55f),
                        radius = size.minDimension * 0.28f,
                    )
                }
            }
            Text(
                text = statusText ?: if (active) "Listening on-chain…" else "Auto-watch paused",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (active || canResume) {
                Surface(
                    onClick = onToggle,
                    modifier = Modifier.heightIn(min = 40.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = cs.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, contentColor.copy(alpha = 0.3f)),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (active) "Pause" else "Resume",
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NfcPulseRings(
    ringColor: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "nfcPulse")
    val p1 by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring1",
    )
    Canvas(modifier = modifier) {
        val radius = (size.minDimension / 2f) * p1
        val alpha = (1f - p1).coerceIn(0f, 0.35f)
        drawCircle(
            color = ringColor.copy(alpha = alpha),
            radius = radius,
            style = Stroke(width = 2.5.dp.toPx()),
        )
    }
}

@Composable
private fun CustomerPresentDialog(
    invoice: TapSettleInvoice,
    nfcActive: Boolean,
    autoWatchActive: Boolean,
    autoWatchStatus: String?,
    canResumeAutoWatch: Boolean,
    onToggleAutoWatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(32.dp),
            color = cs.surface,
            border = BorderStroke(1.dp, cs.outlineVariant),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                InvoiceMerchantBrandingBanner(
                    profile = invoice.merchantProfile,
                    fallbackLabel = invoice.merchantLabel,
                    merchantDisplay = invoice.invoiceId,
                    cluster = invoice.cluster,
                )

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "AMOUNT DUE",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurfaceVariant,
                    )
                    Text(
                        text = invoice.fiatDisplay ?: "${invoice.targetUsdcDisplay} USDC",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = cs.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "${invoice.targetUsdcDisplay} USDC",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = cs.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    if (invoice.itemNote.isNotBlank()) {
                        Text(
                            text = invoice.itemNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                QrCodeCanvas(
                    content = invoice.solanaPayUri,
                    sizeDp = 240.dp,
                )

                Text(
                    text = if (nfcActive) {
                        "Tap Seeker or scan QR with any Solana wallet"
                    } else {
                        "Scan QR with any Solana wallet to pay"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                MerchantAutoWatchPill(
                    active = autoWatchActive,
                    statusText = autoWatchStatus,
                    canResume = canResumeAutoWatch,
                    onToggle = onToggleAutoWatch,
                )

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text("Back to Register")
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Verified Receipt History Bottom Sheet
// ---------------------------------------------------------------------------

private enum class LedgerClusterFilter(val label: String) {
    ALL("All"),
    MAINNET("Mainnet"),
    DEVNET("Devnet"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VerifiedReceiptsSheet(
    records: List<VerifiedReceiptRecord>,
    sweeps: List<VerifiedTreasurySweepRecord> = emptyList(),
    todayCount: Int,
    todayUsdcTotal: Double,
    cloudReceiptsSyncing: Boolean = false,
    onOpenTreasurySweep: () -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var clusterFilter by remember { mutableStateOf(LedgerClusterFilter.ALL) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val filteredRecords = remember(records, searchQuery, clusterFilter) {
        val q = searchQuery.trim()
        records.filter { rec ->
            val matchesCluster = when (clusterFilter) {
                LedgerClusterFilter.ALL -> true
                LedgerClusterFilter.MAINNET -> rec.cluster.startsWith("mainnet", ignoreCase = true)
                LedgerClusterFilter.DEVNET -> rec.cluster.equals("devnet", ignoreCase = true)
            }
            if (!matchesCluster) return@filter false
            if (q.isEmpty()) return@filter true
            rec.invoiceId.contains(q, ignoreCase = true) ||
                rec.itemNote.contains(q, ignoreCase = true) ||
                rec.merchantLabel.contains(q, ignoreCase = true) ||
                (rec.merchantProfile?.businessName?.contains(q, ignoreCase = true) == true) ||
                rec.signature.contains(q, ignoreCase = true)
        }
    }

    val filteredSweeps = remember(sweeps, searchQuery, clusterFilter) {
        val q = searchQuery.trim()
        sweeps.filter { sweep ->
            val matchesCluster = when (clusterFilter) {
                LedgerClusterFilter.ALL -> true
                LedgerClusterFilter.MAINNET -> sweep.cluster.startsWith("mainnet", ignoreCase = true)
                LedgerClusterFilter.DEVNET -> sweep.cluster.equals("devnet", ignoreCase = true)
            }
            if (!matchesCluster) return@filter false
            if (q.isEmpty()) return@filter true
            sweep.sweepId.contains(q, ignoreCase = true) ||
                sweep.provider.contains(q, ignoreCase = true) ||
                sweep.outputSymbol.contains(q, ignoreCase = true) ||
                sweep.note.contains(q, ignoreCase = true) ||
                sweep.signature.contains(q, ignoreCase = true)
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Device Ledger?") },
            text = {
                Text(
                    "Clears this device's ledger history and sweep logs. Cloud-synced receipts remain stored in your account.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    },
                ) {
                    Text("Clear History", color = cs.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verified On-Chain Ledger",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Today: $todayCount settled • $${String.format(Locale.US, "%.2f", todayUsdcTotal)} USDC",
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

            if (cloudReceiptsSyncing) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadingIndicator(modifier = Modifier.size(16.dp))
                    Text(
                        text = "Syncing cloud ledger…",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            if (records.isNotEmpty() || sweeps.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val hasAnyFiltered = filteredRecords.isNotEmpty() || filteredSweeps.isNotEmpty()
                                val targetRecords = if (hasAnyFiltered) filteredRecords else records
                                val targetSweeps = if (hasAnyFiltered) filteredSweeps else sweeps
                                ReceiptCsvExporter.exportAndShareCsv(context, targetRecords, targetSweeps)
                                    .onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: "Failed to export CSV ledger",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        CsvExportGlyph(tint = cs.primary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export CSV", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenTreasurySweep,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        VaultSweepGlyph(tint = cs.primary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sweep RWA", maxLines = 1)
                    }
                    TextButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Clear", color = cs.error)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("Search invoice, note, merchant, tx…") },
                    leadingIcon = {
                        SearchInspectGlyph(tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            TextButton(onClick = { searchQuery = "" }) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LedgerClusterFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = clusterFilter == filter,
                            onClick = { clusterFilter = filter },
                            label = { Text(filter.label) },
                        )
                    }
                }
            }

            if (records.isEmpty() && sweeps.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = cs.surfaceContainerLow,
                ) {
                    Text(
                        text = "No verified settlements recorded on this device yet.",
                        modifier = Modifier.padding(18.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            } else if (filteredRecords.isEmpty() && filteredSweeps.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = cs.surfaceContainerLow,
                ) {
                    Text(
                        text = "No receipts or sweeps match your search or cluster filter.",
                        modifier = Modifier.padding(18.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            } else {
                filteredRecords.forEach { rec ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surfaceContainerLow,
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rec.invoiceId} · ${rec.merchantProfile?.businessName ?: rec.merchantLabel}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val dateStr = remember(rec.verifiedAtEpochMs) {
                                        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(rec.verifiedAtEpochMs))
                                    }
                                    Text(
                                        text = "$dateStr • ${rec.cluster.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = sem.successContainer,
                                ) {
                                    Text(
                                        text = rec.receivedDisplay,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = sem.onSuccessContainer,
                                    )
                                }
                            }

                            val metaParts = buildList {
                                if (rec.fiatDisplay.isNotBlank()) add(rec.fiatDisplay)
                                if (rec.itemNote.isNotBlank()) add(rec.itemNote)
                                if (rec.taxRateBps > 0 && rec.taxFiatDisplay.isNotBlank()) add("${rec.taxLabel} ${rec.taxFiatDisplay}")
                                if (rec.tipPercent > 0) add("+${rec.tipPercent}% tip")
                                if (rec.splitCount > 1) add("1/${rec.splitCount} split")
                            }
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { uriHandler.openUri(rec.explorerUrl) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp),
                                ) {
                                    Text("Explorer", maxLines = 1)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            ReceiptCardRenderer.exportAndShareReceipt(context, rec)
                                                .onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        err.message ?: "Failed to export receipt card",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                        }
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .heightIn(min = 44.dp),
                                ) {
                                    ShareGlyph(tint = cs.onPrimary, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share PNG", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (filteredSweeps.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = cs.outlineVariant.copy(alpha = 0.5f),
                    )
                    Text(
                        text = "Treasury Sweeps (${filteredSweeps.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                    )
                    filteredSweeps.forEach { sweep ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = cs.surfaceContainer,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${sweep.sweepId} · ${sweep.inputDisplay} → ${sweep.outputSymbol}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val dateStr = remember(sweep.verifiedAtEpochMs) {
                                            SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(sweep.verifiedAtEpochMs))
                                        }
                                        Text(
                                            text = "$dateStr • ${sweep.cluster.uppercase()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = cs.secondaryContainer,
                                    ) {
                                        Text(
                                            text = sweep.verifiedReceivedDisplay,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onSecondaryContainer,
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = cs.surfaceContainerHighest,
                                    ) {
                                        Text(
                                            text = "${sweep.provider} · ${sweep.providerFeeBps} bps fee",
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (sweep.note.isNotBlank()) {
                                        Text(
                                            text = sweep.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                OutlinedButton(
                                    onClick = { uriHandler.openUri(sweep.explorerUrl) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp),
                                ) {
                                    Text("Inspect Sweep on Explorer", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
