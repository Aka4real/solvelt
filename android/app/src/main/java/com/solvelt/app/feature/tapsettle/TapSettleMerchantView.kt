package com.solvelt.app.feature.tapsettle

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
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
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private enum class PosModifierTray {
    TIP,
    SPLIT,
    NOTE,
    RECIPIENT,
}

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
) {
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showReceiptsSheet by remember { mutableStateOf(false) }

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

    if (showReceiptsSheet) {
        VerifiedReceiptsSheet(
            records = uiState.receiptHistory,
            todayCount = uiState.todayVerifiedCount,
            todayUsdcTotal = uiState.todayVerifiedUsdcTotal,
            onClearAll = {
                onClearReceiptHistory()
                showReceiptsSheet = false
            },
            onDismiss = { showReceiptsSheet = false },
        )
    }

    val invoice = uiState.invoice
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when {
            invoice == null -> {
                MerchantPosTerminal(
                    uiState = uiState,
                    cluster = cluster,
                    wallet = wallet,
                    onOpenCurrencyPicker = { showCurrencyPicker = true },
                    onRefreshRates = onRefreshRates,
                    onKeypadPress = onKeypadPress,
                    onSelectPreset = onSelectPreset,
                    onSelectMerchantMode = onSelectMerchantMode,
                    onCustomMerchantChange = onCustomMerchantChange,
                    onSelectTipPercent = onSelectTipPercent,
                    onSelectSplitCount = onSelectSplitCount,
                    onItemNoteChange = onItemNoteChange,
                    onCreateInvoice = onCreateInvoice,
                    onOpenMerchantSettings = onOpenMerchantSettings,
                )
            }
            invoice.stage == PaymentStage.CREATED || invoice.stage == PaymentStage.QUOTED -> {
                MerchantActiveInvoiceView(
                    invoice = invoice,
                    uiState = uiState,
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
                )
            }
        }

        if (uiState.receiptHistory.isNotEmpty() || uiState.todayVerifiedCount > 0) {
            DailyRegisterStrip(
                todayCount = uiState.todayVerifiedCount,
                todayUsdcTotal = uiState.todayVerifiedUsdcTotal,
                historyCount = uiState.receiptHistory.size,
                onOpenLedger = { showReceiptsSheet = true },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantPosTerminal(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onOpenCurrencyPicker: () -> Unit,
    onRefreshRates: () -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onSelectTipPercent: (Int) -> Unit,
    onSelectSplitCount: (Int) -> Unit,
    onItemNoteChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onOpenMerchantSettings: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    var activeTray by remember { mutableStateOf<PosModifierTray?>(null) }

    val connectedPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        WalletUiState.Connecting, WalletUiState.Disconnected -> null
    }
    val registeredProfile = uiState.merchantProfile.takeIf { it.hasBusinessDetails }
    val activeTaxBps = registeredProfile?.taxRateBps ?: 0
    val taxLabel = registeredProfile?.taxLabel?.trim()?.ifBlank { "VAT" } ?: "VAT"
    val rawAmount = uiState.amountInput.toDoubleOrNull() ?: 0.0
    val breakdown = remember(rawAmount, activeTaxBps, uiState.tipPercent, uiState.splitCount) {
        TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = rawAmount,
            taxRateBps = activeTaxBps,
            tipPercent = uiState.tipPercent,
            splitCount = uiState.splitCount,
        )
    }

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

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Store identity header bar
        MerchantProfileBannerRow(
            profile = uiState.merchantProfile,
            recipientSummary = recipientSummary,
            onOpenMerchantSettings = onOpenMerchantSettings,
        )

        // Hero Amount Display Stage
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
            shadowElevation = 2.dp,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                cs.primary.copy(alpha = 0.12f),
                                cs.tertiary.copy(alpha = 0.05f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .padding(horizontal = 18.dp, vertical = 18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Top bar inside stage: Currency selector & Cluster indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onOpenCurrencyPicker,
                            shape = RoundedCornerShape(999.dp),
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = adaptiveHeroFontSize(heroDisplayText),
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (rawAmount > 0.0) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )

                    // Live CoinGecko USDC readout pill
                    Surface(
                        onClick = onRefreshRates,
                        shape = RoundedCornerShape(999.dp),
                        color = cs.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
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

                    // Breakdown chips if tax / tip / split / note active
                    val activeBadges = buildList {
                        if (activeTaxBps > 0 && rawAmount > 0.0) {
                            add("$taxLabel +${registeredProfile?.taxPercentDisplay}")
                        }
                        if (uiState.tipPercent > 0) add("Tip +${uiState.tipPercent}%")
                        if (uiState.splitCount > 1) {
                            val shareText = TapSettleStateMachine.formatFiatAmount(uiState.currency, breakdown.perSplitFiat)
                            add("÷${uiState.splitCount} split · $shareText each")
                        }
                        if (uiState.itemNote.isNotBlank()) add("\"${uiState.itemNote.trim()}\"")
                    }
                    if (activeBadges.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(activeBadges) { badge ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.surfaceContainerHighest,
                                ) {
                                    Text(
                                        text = badge,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // CoinGecko attribution directly below FX conversion readout
                    CoinGeckoAttributionChip(isOnchainDex = false)
                }
            }
        }

        // Quick Fiat Amount Presets Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(uiState.currency.presets) { preset ->
                val isSelected = uiState.amountInput == preset.toString()
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPreset(preset) },
                    label = {
                        Text(
                            text = "${uiState.currency.symbol}${NumberFormat.getNumberInstance(Locale.US).format(preset)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    modifier = Modifier.heightIn(min = 40.dp),
                )
            }
        }

        // 4-Pill Compact Modifier Bar (Tip | Split | Note | To)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PosModifierPill(
                label = if (uiState.tipPercent > 0) "Tip ${uiState.tipPercent}%" else "Tip",
                active = activeTray == PosModifierTray.TIP || uiState.tipPercent > 0,
                expanded = activeTray == PosModifierTray.TIP,
                onClick = { activeTray = if (activeTray == PosModifierTray.TIP) null else PosModifierTray.TIP },
                modifier = Modifier.weight(1f),
            )
            PosModifierPill(
                label = if (uiState.splitCount > 1) "Split ÷${uiState.splitCount}" else "Split",
                active = activeTray == PosModifierTray.SPLIT || uiState.splitCount > 1,
                expanded = activeTray == PosModifierTray.SPLIT,
                onClick = { activeTray = if (activeTray == PosModifierTray.SPLIT) null else PosModifierTray.SPLIT },
                modifier = Modifier.weight(1f),
            )
            PosModifierPill(
                label = if (uiState.itemNote.isNotBlank()) "Note ✓" else "Note",
                active = activeTray == PosModifierTray.NOTE || uiState.itemNote.isNotBlank(),
                expanded = activeTray == PosModifierTray.NOTE,
                onClick = { activeTray = if (activeTray == PosModifierTray.NOTE) null else PosModifierTray.NOTE },
                modifier = Modifier.weight(1f),
            )
            PosModifierPill(
                label = "To",
                active = activeTray == PosModifierTray.RECIPIENT,
                expanded = activeTray == PosModifierTray.RECIPIENT,
                onClick = { activeTray = if (activeTray == PosModifierTray.RECIPIENT) null else PosModifierTray.RECIPIENT },
                modifier = Modifier.weight(0.9f),
            )
        }

        // Single Smooth Expandable Modifier Tray
        AnimatedVisibility(
            visible = activeTray != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
            ) {
                Box(modifier = Modifier.padding(14.dp)) {
                    when (activeTray) {
                        PosModifierTray.TIP -> TipModifierTray(
                            tipPercent = uiState.tipPercent,
                            onSelectTipPercent = onSelectTipPercent,
                        )
                        PosModifierTray.SPLIT -> SplitModifierTray(
                            splitCount = uiState.splitCount,
                            currency = uiState.currency,
                            perSplitFiat = breakdown.perSplitFiat,
                            onSelectSplitCount = onSelectSplitCount,
                        )
                        PosModifierTray.NOTE -> NoteModifierTray(
                            itemNote = uiState.itemNote,
                            onItemNoteChange = onItemNoteChange,
                        )
                        PosModifierTray.RECIPIENT -> RecipientModifierTray(
                            merchantMode = uiState.merchantMode,
                            customMerchantInput = uiState.customMerchantInput,
                            connectedPubkey = connectedPubkey,
                            businessWallet = uiState.merchantProfile.receivingWallet.trim(),
                            onSelectMerchantMode = onSelectMerchantMode,
                            onCustomMerchantChange = onCustomMerchantChange,
                        )
                        null -> Unit
                    }
                }
            }
        }

        // Sculpted 56dp Expressive POS Keypad
        PosNumericKeypad(
            enabled = !uiState.isBusy,
            onKeyPress = onKeypadPress,
        )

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
private fun MerchantProfileBannerRow(
    profile: com.solvelt.app.feature.account.MerchantProfile,
    recipientSummary: String,
    onOpenMerchantSettings: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onOpenMerchantSettings,
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (profile.hasBusinessDetails) {
                MerchantLogoAvatar(
                    logoBase64 = profile.logoBase64,
                    businessName = profile.businessName,
                    size = 34.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.businessName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildList {
                            add(profile.businessCategory.ifBlank { "Merchant" })
                            if (profile.taxRateBps > 0) add("${profile.taxLabel} ${profile.taxPercentDisplay}")
                            add("To: $recipientSummary")
                        }.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "Profile",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                StorefrontGlyph(tint = cs.primary, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SolVelt Terminal · To $recipientSummary",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Tap to brand receipts with business logo & tax",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Set Up",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun PosModifierPill(
    label: String,
    active: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 42.dp),
        shape = RoundedCornerShape(999.dp),
        color = when {
            expanded -> cs.primaryContainer
            active -> cs.secondaryContainer
            else -> cs.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = when {
                expanded -> cs.primary
                active -> cs.primary.copy(alpha = 0.4f)
                else -> cs.outlineVariant.copy(alpha = 0.65f)
            },
        ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active || expanded) FontWeight.Bold else FontWeight.Medium,
                color = if (expanded) cs.onPrimaryContainer else cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            items(listOf(0, 5, 10, 15, 20)) { pct ->
                FilterChip(
                    selected = tipPercent == pct,
                    onClick = { onSelectTipPercent(pct) },
                    label = { Text(if (pct == 0) "No Tip" else "+$pct%") },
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
            items(listOf(1, 2, 3, 4, 6, 8)) { split ->
                FilterChip(
                    selected = splitCount == split,
                    onClick = { onSelectSplitCount(split) },
                    label = { Text(if (split == 1) "Full (1x)" else "$split Ways") },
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
    onSimulateTapCheckout: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onResetInvoice: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var showCustomerPresent by remember { mutableStateOf(false) }
    var showExternalVerifier by remember { mutableStateOf(false) }

    if (showCustomerPresent) {
        CustomerPresentDialog(
            invoice = invoice,
            nfcActive = uiState.nfcBroadcastActive,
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
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
            shadowElevation = 2.dp,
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

                // 3-Button Utility Strip: Present | Share | Copy URI
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { showCustomerPresent = true },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        QrScanGlyph(tint = cs.primary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Present", maxLines = 1)
                    }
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

                // Primary Demo / Tap Hand-Off CTA
                Button(
                    onClick = onSimulateTapCheckout,
                    enabled = !uiState.isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                ) {
                    NfcWaveGlyph(tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Simulate Tap Checkout",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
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
                verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    sizeDp = 246.dp,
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
// Daily Register Strip + Verified Receipt History Bottom Sheet
// ---------------------------------------------------------------------------

@Composable
private fun DailyRegisterStrip(
    todayCount: Int,
    todayUsdcTotal: Double,
    historyCount: Int,
    onOpenLedger: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    Surface(
        onClick = onOpenLedger,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                color = sem.successContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    HistoryLedgerGlyph(tint = sem.onSuccessContainer, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Today's Verified Register",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$todayCount settled • $${String.format(Locale.US, "%.2f", todayUsdcTotal)} USDC",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = cs.surfaceContainerHigh,
            ) {
                Text(
                    text = "Ledger ($historyCount)",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VerifiedReceiptsSheet(
    records: List<VerifiedReceiptRecord>,
    todayCount: Int,
    todayUsdcTotal: Double,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = MaterialTheme.semantic
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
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
                Column {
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
                if (records.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Clear All", color = cs.error)
                    }
                }
            }

            if (records.isEmpty()) {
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
            } else {
                records.forEach { rec ->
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
            }
        }
    }
}
