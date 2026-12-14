package com.solvelt.app.feature.tapsettle

import android.content.ClipData
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.FiatRatesData
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.PosQuoteResponseDto
import com.solvelt.app.core.network.RouteMode
import com.solvelt.app.core.network.VerifyReceiptResponseDto
import com.solvelt.app.core.network.VerifyReceiptStatus
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.ui.VerifiedPaidCelebration
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.account.MerchantLogoAvatar
import com.solvelt.app.feature.account.MerchantProfile
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TapSettleScreen(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onConnect: () -> Unit = {},
    onSelectMode: (TapSettleMode) -> Unit,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onSimulateTapCheckout: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onDismissQrScanner: () -> Unit,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
    onRefreshBuyerTokens: () -> Unit,
    onSelectBuyerToken: (LiquidTokenDto) -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
    onDismissError: () -> Unit,
    onSelectTipPercent: (Int) -> Unit = {},
    onSelectSplitCount: (Int) -> Unit = {},
    onClearReceiptHistory: () -> Unit = {},
    onOpenMerchantSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val connectedPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        else -> null
    }

    if (uiState.showQrScanner) {
        QrScannerSheet(
            manualUriInput = uiState.manualUriInput,
            onManualUriChange = onManualUriChange,
            onQrDetected = onIngestUri,
            onDismiss = onDismissQrScanner,
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ModeSegmentedBar(
            activeMode = uiState.activeMode,
            onSelectMode = onSelectMode,
        )

        if (uiState.errorMessage != null) {
            ErrorBanner(
                message = uiState.errorMessage,
                onDismiss = onDismissError,
            )
        }

        AnimatedContent(
            targetState = uiState.activeMode,
            transitionSpec = {
                fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "tapSettleRoleMode",
        ) { mode ->
            when (mode) {
                TapSettleMode.MERCHANT -> MerchantModeContent(
                    uiState = uiState,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
                    onRefreshRates = onRefreshRates,
                    onSelectCurrency = onSelectCurrency,
                    onKeypadPress = onKeypadPress,
                    onSelectPreset = onSelectPreset,
                    onSelectTipPercent = onSelectTipPercent,
                    onSelectSplitCount = onSelectSplitCount,
                    onSelectMerchantMode = onSelectMerchantMode,
                    onCustomMerchantChange = onCustomMerchantChange,
                    onCreateInvoice = onCreateInvoice,
                    onSimulateTapCheckout = onSimulateTapCheckout,
                    onExternalSigChange = onExternalSigChange,
                    onVerifyExternalSig = onVerifyExternalSig,
                    onRetryVerify = onRetryVerify,
                    onResetInvoice = onResetInvoice,
                    onClearReceiptHistory = onClearReceiptHistory,
                    onOpenMerchantSettings = onOpenMerchantSettings,
                )
                TapSettleMode.BUYER -> BuyerModeContent(
                    uiState = uiState,
                    cluster = cluster,
                    wallet = wallet,
                    connectedPubkey = connectedPubkey,
                    onConnect = onConnect,
                    onRefreshRates = onRefreshRates,
                    onOpenQrScanner = onOpenQrScanner,
                    onManualUriChange = onManualUriChange,
                    onIngestUri = onIngestUri,
                    onRefreshBuyerTokens = onRefreshBuyerTokens,
                    onSelectBuyerToken = onSelectBuyerToken,
                    onVerifyTokenInLensRug = onVerifyTokenInLensRug,
                    onSwitchToDemoMerchant = onSwitchToDemoMerchant,
                    onRequestQuote = onRequestQuote,
                    onPayInvoice = onPayInvoice,
                    onRetryVerify = onRetryVerify,
                    onResetInvoice = onResetInvoice,
                    onGoToMerchantMode = { onSelectMode(TapSettleMode.MERCHANT) },
                )
            }
        }
    }
}

@Composable
private fun ModeSegmentedBar(
    activeMode: TapSettleMode,
    onSelectMode: (TapSettleMode) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TapSettleMode.entries.forEach { option ->
                val selected = activeMode == option
                Surface(
                    onClick = { onSelectMode(option) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .semantics { role = Role.RadioButton },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = if (selected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    } else null,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MerchantModeContent(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectTipPercent: (Int) -> Unit,
    onSelectSplitCount: (Int) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onSimulateTapCheckout: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
    onClearReceiptHistory: () -> Unit,
    onOpenMerchantSettings: () -> Unit,
) {
    val invoice = uiState.invoice
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (invoice == null) {
            MerchantPosCard(
                uiState = uiState,
                cluster = cluster,
                connectedPubkey = connectedPubkey,
                onRefreshRates = onRefreshRates,
                onSelectCurrency = onSelectCurrency,
                onKeypadPress = onKeypadPress,
                onSelectPreset = onSelectPreset,
                onSelectTipPercent = onSelectTipPercent,
                onSelectSplitCount = onSelectSplitCount,
                onSelectMerchantMode = onSelectMerchantMode,
                onCustomMerchantChange = onCustomMerchantChange,
                onCreateInvoice = onCreateInvoice,
                onOpenMerchantSettings = onOpenMerchantSettings,
            )
        } else {
            MerchantActiveInvoiceCard(
                invoice = invoice,
                nfcActive = uiState.nfcAvailable && uiState.nfcBroadcastActive,
                isBusy = uiState.isBusy,
                onSimulateTapCheckout = onSimulateTapCheckout,
                onEditInvoice = onResetInvoice,
            )

            MerchantReceiptTrackerCard(
                invoice = invoice,
                receiptHistory = uiState.receiptHistory,
                externalSigInput = uiState.externalSignatureInput,
                isBusy = uiState.isBusy,
                busyLabel = uiState.busyLabel,
                onExternalSigChange = onExternalSigChange,
                onVerifyExternalSig = onVerifyExternalSig,
                onRetryVerify = onRetryVerify,
                onNewInvoice = onResetInvoice,
            )
        }

        VerifiedReceiptsLedgerCard(
            records = uiState.receiptHistory,
            todayCount = uiState.todayVerifiedCount,
            todayUsdcTotal = uiState.todayVerifiedUsdcTotal,
            onClearHistory = onClearReceiptHistory,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantPosCard(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectTipPercent: (Int) -> Unit,
    onSelectSplitCount: (Int) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onOpenMerchantSettings: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val usdcRate = uiState.rates?.usdcRates?.get(uiState.currency)
    val parsedAmount = uiState.amountInput.toDoubleOrNull()
    val registeredMerchant = uiState.merchantProfile.takeIf { it.hasBusinessDetails }
    val activeTaxBps = registeredMerchant?.taxRateBps ?: 0
    val taxLabel = registeredMerchant?.taxLabel?.trim()?.ifBlank { "VAT" } ?: "VAT"

    val breakdown = parsedAmount?.takeIf { it > 0.0 }?.let {
        TapSettleStateMachine.computeInvoiceBreakdown(
            baseFiatAmount = it,
            taxRateBps = activeTaxBps,
            tipPercent = uiState.tipPercent,
            splitCount = uiState.splitCount,
        )
    }
    val effectiveFiat = breakdown?.perSplitFiat
    val indicativeUsdc = if (effectiveFiat != null && effectiveFiat > 0.0 && usdcRate != null) {
        TapSettleStateMachine.computeIndicativeUsdc(effectiveFiat, usdcRate)
    } else {
        null
    }
    val hasAdjustment = activeTaxBps > 0 || uiState.tipPercent > 0 || uiState.splitCount > 1
    val formattedInput = formatLiveTypedAmount(uiState.currency, uiState.amountInput)
    val formattedEffective = if (effectiveFiat != null && hasAdjustment) {
        TapSettleStateMachine.formatFiatAmount(uiState.currency, effectiveFiat)
    } else {
        formattedInput
    }
    var recipientExpanded by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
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
            // Compact Merchant Branding Strip
            Surface(
                onClick = onOpenMerchantSettings,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (registeredMerchant != null) {
                        MerchantLogoAvatar(
                            logoBase64 = registeredMerchant.logoBase64,
                            businessName = registeredMerchant.businessName,
                            size = 34.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = registeredMerchant.businessName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = buildList {
                                if (registeredMerchant.businessCategory.isNotBlank()) add(registeredMerchant.businessCategory)
                                if (registeredMerchant.taxRateBps > 0) add("${registeredMerchant.taxLabel} ${registeredMerchant.taxPercentDisplay}")
                                if (registeredMerchant.taxId.isNotBlank()) add(registeredMerchant.taxId)
                            }.joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = "Edit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    } else {
                        Text(
                            text = "Personal / Demo POS · Tap to register business profile & tax →",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Currency picker + inline FX refresh
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(FiatCurrency.entries) { cur ->
                        val selected = uiState.currency == cur
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCurrency(cur) },
                            label = {
                                Text(
                                    text = "${cur.symbol} ${cur.displayCode}",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
                if (uiState.ratesLoading) {
                    Spacer(Modifier.width(8.dp))
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                } else {
                    TextButton(
                        onClick = onRefreshRates,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("↻ FX", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Centerpiece Hero Amount + USDC Equivalent + CoinGecko Attribution
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = formattedEffective,
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (hasAdjustment) {
                    val adjustmentText = buildList {
                        add("Subtotal $formattedInput")
                        if (activeTaxBps > 0 && breakdown != null) {
                            add("+$taxLabel ${MerchantProfile.formatTaxBps(activeTaxBps)}")
                        }
                        if (uiState.tipPercent > 0) add("+${uiState.tipPercent}% tip")
                        if (uiState.splitCount > 1) add("÷${uiState.splitCount} split")
                    }.joinToString(" · ")
                    Text(
                        text = adjustmentText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val usdcLine = when {
                    indicativeUsdc != null -> "≈ \$$indicativeUsdc USDC (${cluster.label})"
                    usdcRate == null -> "Loading live CoinGecko FX rate…"
                    else -> "Enter amount above 0"
                }
                Text(
                    text = usdcLine,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (indicativeUsdc != null) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = FontWeight.SemiBold,
                )

                val rateMeta = when {
                    usdcRate != null -> "1 USDC = ${TapSettleStateMachine.formatFiatAmount(uiState.currency, usdcRate)}"
                    uiState.ratesError != null -> uiState.ratesError
                    else -> null
                }
                if (rateMeta != null) {
                    Text(
                        text = rateMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.ratesError != null && usdcRate == null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                Spacer(Modifier.height(2.dp))
                CoinGeckoAttributionChip(isOnchainDex = false)
            }

            // Quick amount presets
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(uiState.currency.presets) { preset ->
                    val selected = uiState.amountInput == preset.toString()
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectPreset(preset)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Text(
                            text = TapSettleStateMachine.formatFiatAmount(uiState.currency, preset.toDouble()),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            // Compact Tip & Check Split controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(listOf(0, 5, 10, 15)) { tip ->
                        val selected = uiState.tipPercent == tip
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTipPercent(tip)
                            },
                            label = {
                                Text(
                                    text = if (tip == 0) "No Tip" else "+$tip%",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            shape = RoundedCornerShape(50),
                        )
                    }
                }
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(listOf(1, 2, 3, 4)) { split ->
                        val selected = uiState.splitCount == split
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectSplitCount(split)
                            },
                            label = {
                                Text(
                                    text = if (split == 1) "1×" else "÷$split",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            shape = RoundedCornerShape(50),
                        )
                    }
                }
            }

            // Minimal Fintech Numeric Keypad (44dp haptic keys)
            PosNumericKeypad(onKeyPress = onKeypadPress)

            // Progressive-Disclosure Recipient Bar
            val bizWallet = uiState.merchantProfile.receivingWallet.trim()
            val recipientSummary = when (uiState.merchantMode) {
                MerchantTargetMode.CONNECTED_WALLET -> connectedPubkey?.let {
                    "My Wallet · ${it.take(4)}…${it.takeLast(4)}"
                } ?: "My Wallet (connect above)"
                MerchantTargetMode.BUSINESS_WALLET -> when {
                    bizWallet.isBlank() -> "Business Wallet (set in Settings)"
                    bizWallet.endsWith(".skr", ignoreCase = true) -> "Business · $bizWallet"
                    else -> "Business · ${bizWallet.take(4)}…${bizWallet.takeLast(4)}"
                }
                MerchantTargetMode.DEMO_MERCHANT ->
                    "Test Merchant · ${DEMO_MERCHANT_ADDRESS.take(4)}…${DEMO_MERCHANT_ADDRESS.takeLast(4)}"
                MerchantTargetMode.CUSTOM -> {
                    val custom = uiState.customMerchantInput.trim()
                    if (custom.isEmpty()) "Custom pubkey or .skr (tap Change)"
                    else if (custom.endsWith(".skr")) custom
                    else "${custom.take(6)}…${custom.takeLast(4)}"
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recipientExpanded = !recipientExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Receive USDC at",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = recipientSummary,
                                style = SolVeltTextStyles.Address,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (recipientExpanded) "Done ▴" else "Change ▾",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (recipientExpanded || uiState.merchantMode == MerchantTargetMode.CUSTOM) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MerchantTargetMode.entries.forEach { mode ->
                                val modeEnabled = when (mode) {
                                    MerchantTargetMode.CONNECTED_WALLET -> connectedPubkey != null
                                    MerchantTargetMode.BUSINESS_WALLET -> bizWallet.isNotBlank()
                                    MerchantTargetMode.DEMO_MERCHANT, MerchantTargetMode.CUSTOM -> true
                                }
                                FilterChip(
                                    selected = uiState.merchantMode == mode,
                                    onClick = { onSelectMerchantMode(mode) },
                                    enabled = modeEnabled,
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }

                        if (uiState.merchantMode == MerchantTargetMode.CUSTOM) {
                            OutlinedTextField(
                                value = uiState.customMerchantInput,
                                onValueChange = onCustomMerchantChange,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Solana Pubkey or .skr Domain") },
                                placeholder = { Text("solvelt.skr or G2FA...dnoY") },
                                singleLine = true,
                                textStyle = SolVeltTextStyles.Address,
                            )
                        }
                    }
                }
            }

            // Full-Width 52dp Primary Charge CTA
            val chargeLabel = when {
                uiState.isBusy -> uiState.busyLabel ?: "Creating Invoice…"
                (effectiveFiat ?: 0.0) > 0.0 -> "Charge $formattedEffective"
                else -> "Generate Invoice"
            }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onCreateInvoice()
                },
                enabled = !uiState.isBusy && (parsedAmount ?: 0.0) > 0.0,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = chargeLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun PosNumericKeypad(
    onKeyPress: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "BACKSPACE"),
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowKeys.forEach { key ->
                    val isBack = key == "BACKSPACE"
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onKeyPress(key)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isBack) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (isBack) "⌫" else key,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onKeyPress("CLEAR")
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InvoiceMerchantBrandingBlock(
    profile: MerchantInvoiceSnapshot,
    clusterLabel: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MerchantLogoAvatar(
                logoBase64 = profile.logoBase64,
                businessName = profile.businessName,
                size = 40.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = profile.businessName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (profile.businessCategory.isNotBlank()) add(profile.businessCategory)
                    if (profile.taxId.isNotBlank()) add("ID: ${profile.taxId}")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val contact = buildList {
                    if (profile.businessAddress.isNotBlank()) add(profile.businessAddress)
                    if (profile.businessPhone.isNotBlank()) add(profile.businessPhone)
                    else if (profile.businessEmail.isNotBlank()) add(profile.businessEmail)
                }.joinToString(" · ")
                if (contact.isNotBlank()) {
                    Text(
                        text = contact,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = clusterLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
private fun MerchantActiveInvoiceCard(
    invoice: TapSettleInvoice,
    nfcActive: Boolean,
    isBusy: Boolean,
    onSimulateTapCheckout: () -> Unit,
    onEditInvoice: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copiedUri by remember { mutableStateOf(false) }

    LaunchedEffect(copiedUri) {
        if (copiedUri) {
            delay(1_500)
            copiedUri = false
        }
    }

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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Invoice ${invoice.invoiceId}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StageBadgePill(stage = invoice.stage)
            }

            LifecycleProgressBar(invoice = invoice)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                invoice.fiatDisplay?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (invoice.taxRateBps > 0 && !invoice.subtotalFiatDisplay.isNullOrBlank() && !invoice.taxFiatDisplay.isNullOrBlank()) {
                    Text(
                        text = "Subtotal ${invoice.subtotalFiatDisplay} + ${invoice.taxLabel} (${MerchantProfile.formatTaxBps(invoice.taxRateBps)}) ${invoice.taxFiatDisplay}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Target: ${invoice.targetUsdcDisplay} USDC · ${invoice.cluster.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            val merchantProfile = invoice.merchantProfile
            if (merchantProfile != null && merchantProfile.businessName.isNotBlank()) {
                InvoiceMerchantBrandingBlock(
                    profile = merchantProfile,
                    clusterLabel = "${invoice.cluster.label} · USDC",
                )
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "SOLVELT POS TERMINAL",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "${invoice.cluster.label} · USDC",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }

            QrCodeCanvas(content = invoice.solanaPayUri)

            val recipientLabel = if (invoice.skrDomain != null && invoice.resolvedMerchantPubkey != null) {
                "${invoice.skrDomain} (${invoice.resolvedMerchantPubkey.take(4)}…${invoice.resolvedMerchantPubkey.takeLast(4)})"
            } else {
                val r = invoice.merchantInput
                if (r.endsWith(".skr")) r else "${r.take(6)}…${r.takeLast(6)}"
            }
            Text(
                text = "To: $recipientLabel",
                style = SolVeltTextStyles.Address,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!merchantProfile?.receiptFooter.isNullOrBlank()) {
                Text(
                    text = "\"${merchantProfile?.receiptFooter}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (nfcActive) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Text(
                        text = "NFC Tap Ready · HCE Broadcast Active",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (invoice.stage != PaymentStage.PAID) {
                Button(
                    onClick = onSimulateTapCheckout,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text(
                        text = "Simulate Tap Checkout",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipEntry(ClipData.newPlainText("Solana Pay URI", invoice.solanaPayUri)),
                            )
                        }
                        copiedUri = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (copiedUri) "URI Copied" else "Copy Pay URI")
                }

                TextButton(
                    onClick = onEditInvoice,
                    enabled = !isBusy,
                ) {
                    Text(if (invoice.stage == PaymentStage.PAID) "New Invoice" else "Edit Amount")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantReceiptTrackerCard(
    invoice: TapSettleInvoice,
    receiptHistory: List<VerifiedReceiptRecord>,
    externalSigInput: String,
    isBusy: Boolean,
    busyLabel: String?,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onNewInvoice: () -> Unit,
) {
    val hasResult = invoice.signature != null ||
        invoice.stage in setOf(
            PaymentStage.SUBMITTED,
            PaymentStage.CONFIRMED,
            PaymentStage.PAID,
            PaymentStage.UNDERPAID,
            PaymentStage.FAILED,
        )

    if (hasResult) {
        SettlementStatusCard(
            invoice = invoice,
            receiptHistory = receiptHistory,
            isBusy = isBusy,
            busyLabel = busyLabel,
            onRetryVerify = onRetryVerify,
            onRequestQuote = {},
            onNewInvoice = onNewInvoice,
        )
    } else {
        var showManualCheck by rememberSaveable { mutableStateOf(false) }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("On-Chain Receipt Verifier", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { showManualCheck = !showManualCheck }) {
                        Text(if (showManualCheck) "Hide" else "Verify Tx Sig")
                    }
                }
                Text(
                    text = "Awaiting settlement on ${invoice.cluster.label}. Marks PAID only after confirmed merchant balance delta >= ${invoice.targetUsdcDisplay} USDC.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showManualCheck) {
                    OutlinedTextField(
                        value = externalSigInput,
                        onValueChange = onExternalSigChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Buyer Transaction Signature") },
                        singleLine = true,
                        textStyle = SolVeltTextStyles.Address,
                    )
                    Button(
                        onClick = { onVerifyExternalSig(externalSigInput) },
                        enabled = !isBusy && externalSigInput.trim().length >= 64,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Verify Signature On-Chain")
                    }
                }
            }
        }
    }
}

@Composable
private fun BuyerModeContent(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    connectedPubkey: String?,
    onConnect: () -> Unit,
    onRefreshRates: () -> Unit,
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
    onGoToMerchantMode: () -> Unit,
) {
    val invoice = uiState.invoice

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (invoice == null) {
            BuyerEmptyEntryCard(
                manualUriInput = uiState.manualUriInput,
                onOpenQrScanner = onOpenQrScanner,
                onManualUriChange = onManualUriChange,
                onIngestUri = onIngestUri,
                onGoToMerchantMode = onGoToMerchantMode,
            )

            BuyerWalletSummaryCard(
                tokens = uiState.buyerTokens,
                cluster = cluster,
                wallet = wallet,
                connectedPubkey = connectedPubkey,
                isLoading = uiState.buyerTokensLoading,
                error = uiState.buyerTokensError,
                onConnect = onConnect,
                onRefresh = onRefreshBuyerTokens,
                onVerifyTokenInLensRug = onVerifyTokenInLensRug,
            )
            return
        }

        if (invoice.stage in setOf(PaymentStage.CREATED, PaymentStage.QUOTED)) {
            BuyerHeroCheckoutCard(
                invoice = invoice,
                uiState = uiState,
                cluster = cluster,
                wallet = wallet,
                connectedPubkey = connectedPubkey,
                onConnect = onConnect,
                onRefreshRates = onRefreshRates,
                onOpenQrScanner = onOpenQrScanner,
                onRefreshBuyerTokens = onRefreshBuyerTokens,
                onSelectBuyerToken = onSelectBuyerToken,
                onVerifyTokenInLensRug = onVerifyTokenInLensRug,
                onSwitchToDemoMerchant = onSwitchToDemoMerchant,
                onRequestQuote = onRequestQuote,
                onPayInvoice = onPayInvoice,
            )

            BuyerSecondaryFooter(
                manualUriInput = uiState.manualUriInput,
                onManualUriChange = onManualUriChange,
                onIngestUri = onIngestUri,
                onOpenQrScanner = onOpenQrScanner,
                cluster = cluster,
            )
        } else {
            // Post-signature / settlement outcome states (SIGNED, SUBMITTED, CONFIRMED, PAID, UNDERPAID, FAILED)
            BuyerInvoiceHeaderSummary(invoice = invoice, onScanNew = onOpenQrScanner)
            SettlementStatusCard(
                invoice = invoice,
                isBusy = uiState.isBusy,
                busyLabel = uiState.busyLabel,
                onRetryVerify = onRetryVerify,
                onRequestQuote = onRequestQuote,
                onNewInvoice = onResetInvoice,
            )
            CoinGeckoAttributionChip(isOnchainDex = cluster == ClusterConfig.MAINNET)
        }
    }
}

@Composable
private fun BuyerEmptyEntryCard(
    manualUriInput: String,
    onOpenQrScanner: () -> Unit,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
    onGoToMerchantMode: () -> Unit,
) {
    var showPaste by rememberSaveable { mutableStateOf(false) }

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
            Text(
                text = "Tap or Scan to Pay",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Scan a Solana Pay QR code, paste a solana: checkout link, or create a charge in Merchant POS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = onOpenQrScanner,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = "Scan Solana Pay QR",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { showPaste = !showPaste },
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(if (showPaste) "Hide URI Input" else "Paste solana: URI")
                }

                TextButton(onClick = onGoToMerchantMode) {
                    Text("Open Merchant POS →")
                }
            }

            if (showPaste) {
                OutlinedTextField(
                    value = manualUriInput,
                    onValueChange = onManualUriChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("solana: Pay URI") },
                    placeholder = { Text("solana:<merchant>?amount=18.16&spl-token=...") },
                    textStyle = SolVeltTextStyles.Address,
                    maxLines = 3,
                )
                Button(
                    onClick = { onIngestUri(manualUriInput.trim()) },
                    enabled = manualUriInput.trim().startsWith("solana:", ignoreCase = true),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Load Invoice URI")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerWalletSummaryCard(
    tokens: List<LiquidTokenDto>,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    connectedPubkey: String?,
    isLoading: Boolean,
    error: String?,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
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
                Text("Payable Wallet Balances", style = MaterialTheme.typography.titleSmall)
                if (isLoading) {
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                } else if (connectedPubkey != null) {
                    TextButton(
                        onClick = onRefresh,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Refresh")
                    }
                }
            }

            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (connectedPubkey == null) {
                Text(
                    text = "Connect your Seeker or MWA wallet to load liquid balances on ${cluster.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SeekerConnectButton(
                    onClick = onConnect,
                    enabled = wallet !is WalletUiState.Connecting,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (tokens.isEmpty() && !isLoading) {
                Text(
                    text = "No liquid tokens returned for this wallet on ${cluster.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                tokens.forEach { token ->
                    PayTokenRow(
                        token = token,
                        isSelected = false,
                        enabled = false,
                        onSelect = null,
                        onInspectXray = {
                            val symbol = token.symbol.ifBlank { token.name.ifBlank { token.mint.take(4) } }
                            onVerifyTokenInLensRug(token.mint, symbol)
                        },
                    )
                }
            }

            CoinGeckoAttributionChip(isOnchainDex = cluster == ClusterConfig.MAINNET)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerHeroCheckoutCard(
    invoice: TapSettleInvoice,
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    connectedPubkey: String?,
    onConnect: () -> Unit,
    onRefreshRates: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onRefreshBuyerTokens: () -> Unit,
    onSelectBuyerToken: (LiquidTokenDto) -> Unit,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
) {
    val quote = invoice.quote
    val resolvedPubkey = invoice.effectiveMerchantPubkey
    val isSelfRecipient = connectedPubkey != null && resolvedPubkey != null && connectedPubkey == resolvedPubkey
    val usdcRate = uiState.rates?.usdcRates?.get(uiState.currency)

    val displayTokens = remember(uiState.buyerTokens, cluster, connectedPubkey) {
        when {
            connectedPubkey == null -> emptyList()
            uiState.buyerTokens.isNotEmpty() || cluster != ClusterConfig.DEVNET -> uiState.buyerTokens
            else -> listOf(
                LiquidTokenDto(
                    mint = ClusterConfig.DEVNET.usdcMint,
                    tokenType = "spl",
                    name = "USD Coin (Devnet)",
                    symbol = "USDC",
                    decimals = 6,
                    balance = "0",
                    coingeckoCoinId = "usd-coin",
                ),
                LiquidTokenDto(
                    mint = SolanaPda.SOL_MINT_BASE58,
                    tokenType = "native",
                    name = "Solana (Devnet)",
                    symbol = "SOL",
                    decimals = 9,
                    balance = "0",
                    coingeckoCoinId = "solana",
                ),
            )
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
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
            // 1. Header: Invoice ID + Stage Pill + Scan New
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = invoice.invoiceId,
                        style = SolVeltTextStyles.Address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StageBadgePill(stage = invoice.stage)
                }
                TextButton(
                    onClick = onOpenQrScanner,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Scan QR", style = MaterialTheme.typography.labelMedium)
                }
            }

            // 2. Hero Amount Block
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val primaryHeadline = invoice.fiatDisplay ?: "${invoice.targetUsdcDisplay} USDC"
                Text(
                    text = primaryHeadline,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (invoice.taxRateBps > 0 && !invoice.subtotalFiatDisplay.isNullOrBlank() && !invoice.taxFiatDisplay.isNullOrBlank()) {
                    Text(
                        text = "Subtotal ${invoice.subtotalFiatDisplay} + ${invoice.taxLabel} (${MerchantProfile.formatTaxBps(invoice.taxRateBps)}) ${invoice.taxFiatDisplay}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "≈ ${invoice.targetUsdcDisplay} USDC",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (usdcRate != null) {
                        Text(
                            text = "1 USDC ≈ ${TapSettleStateMachine.formatFiatAmount(uiState.currency, usdcRate)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { onRefreshRates() },
                        )
                    }
                }

                invoice.merchantProfile?.takeIf { it.businessName.isNotBlank() }?.let { profile ->
                    Spacer(modifier = Modifier.height(2.dp))
                    InvoiceMerchantBrandingBlock(
                        profile = profile,
                        clusterLabel = "${invoice.cluster.label} · USDC",
                    )
                }

                val merchantText = if (invoice.skrDomain != null && resolvedPubkey != null) {
                    "${invoice.skrDomain} (${resolvedPubkey.take(4)}…${resolvedPubkey.takeLast(4)})"
                } else {
                    val m = resolvedPubkey ?: invoice.merchantInput
                    if (m.endsWith(".skr")) m else "${m.take(6)}…${m.takeLast(6)}"
                }
                Text(
                    text = "To $merchantText · ${invoice.cluster.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val footerNote = invoice.merchantProfile?.receiptFooter?.takeIf { it.isNotBlank() }
                if (footerNote != null) {
                    Text(
                        text = "\"$footerNote\"",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3. Slim 6-Segment Linear Progress Bar
            LifecycleProgressBar(invoice = invoice)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 4. Pay With Section — Honest Wallet Prompt when disconnected, clean Token Rows when connected
            if (connectedPubkey == null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Connect your Solana wallet to load live balances and sign this checkout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SeekerConnectButton(
                            onClick = onConnect,
                            enabled = wallet !is WalletUiState.Connecting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Pay With",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (uiState.buyerTokensLoading) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        TextButton(
                            onClick = onRefreshBuyerTokens,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("↻ Balances", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (uiState.buyerTokensError != null) {
                    Text(
                        text = uiState.buyerTokensError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    displayTokens.forEach { token ->
                        val symbolLabel = token.symbol.ifBlank { token.name.ifBlank { token.mint.take(4) } }
                        PayTokenRow(
                            token = token,
                            isSelected = token.mint == invoice.selectedInputMint,
                            enabled = !uiState.isBusy,
                            onSelect = { onSelectBuyerToken(token) },
                            onInspectXray = { onVerifyTokenInLensRug(token.mint, symbolLabel) },
                        )
                    }
                }

                if (isSelfRecipient) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.semantic.warningContainer,
                        contentColor = MaterialTheme.semantic.onWarningContainer,
                        border = BorderStroke(1.dp, MaterialTheme.semantic.warning.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Paying your own wallet yields 0 net delta on verification.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onSwitchToDemoMerchant) {
                                Text("Use Test Merchant")
                            }
                        }
                    }
                }

                // Quote Summary Strip
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (quote != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Settlement Quote",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                RouterBadgeChip(quote = quote)
                            }

                            val payInputFormatted = TapSettleStateMachine.formatRawTokenAmount(
                                quote.inAmountAtomic,
                                invoice.selectedTokenDecimals,
                            )
                            QuoteRow(
                                label = "You Pay",
                                value = "$payInputFormatted ${invoice.selectedTokenSymbol}",
                                emphasize = true,
                            )

                            val minReceiptStr = if (quote.routeMode == RouteMode.SOL_DIRECT_DEVNET) {
                                val solMin = TapSettleStateMachine.formatRawTokenAmount(
                                    quote.minGuaranteedLamports ?: quote.inAmountAtomic,
                                    9,
                                )
                                val usdcEq = TapSettleStateMachine.formatRawTokenAmount(quote.minGuaranteedUsdcAtomic, 6)
                                "$solMin SOL (≈ \$$usdcEq USD)"
                            } else {
                                val usdcMin = TapSettleStateMachine.formatRawTokenAmount(quote.minGuaranteedUsdcAtomic, 6)
                                "$usdcMin USDC"
                            }
                            QuoteRow(
                                label = "Guaranteed Min Receipt",
                                value = minReceiptStr,
                                valueColor = MaterialTheme.semantic.success,
                                emphasize = true,
                            )

                            if (quote.priceImpactPct != null && kotlin.math.abs(quote.priceImpactPct) > 0.0001) {
                                QuoteRow(
                                    label = "Price Impact",
                                    value = String.format(Locale.US, "%.3f%%", quote.priceImpactPct),
                                )
                            }
                            if (quote.topUpRequoted) {
                                QuoteRow(
                                    label = "Slippage Guard",
                                    value = "Auto top-up applied",
                                )
                            }
                        } else {
                            Text(
                                text = "Fetch a live quote to lock exact pay amount and guaranteed merchant output.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (uiState.isBusy && uiState.busyLabel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(20.dp))
                        Text(uiState.busyLabel, style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Primary Action CTA
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (quote != null) {
                        OutlinedButton(
                            onClick = onRequestQuote,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(52.dp),
                        ) {
                            Text("↻", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = onPayInvoice,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                        ) {
                            Text(
                                text = "Sign & Pay",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        Button(
                            onClick = onRequestQuote,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Text(
                                text = "Get Live Quote",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PayTokenRow(
    token: LiquidTokenDto,
    isSelected: Boolean,
    enabled: Boolean,
    onSelect: (() -> Unit)?,
    onInspectXray: () -> Unit,
) {
    val symbolLabel = token.symbol.ifBlank { token.name.ifBlank { token.mint.take(4) } }
    val usdFormatted = token.valueUsd?.toDoubleOrNull()?.let {
        String.format(Locale.US, "$%.2f", it)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .let { mod ->
                if (enabled && onSelect != null) mod.clickable { onSelect() } else mod
            },
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Circular Token Avatar Badge
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = symbolLabel.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = symbolLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (isSelected) {
                        Text(
                            text = "✓",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(
                    text = "${token.balance} $symbolLabel" + (usdFormatted?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                onClick = onInspectXray,
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.heightIn(min = 30.dp),
            ) {
                Text(
                    text = "X-Ray ↗",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun BuyerSecondaryFooter(
    manualUriInput: String,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
    onOpenQrScanner: () -> Unit,
    cluster: ClusterConfig,
) {
    var showPaste by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoinGeckoAttributionChip(isOnchainDex = cluster == ClusterConfig.MAINNET)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { showPaste = !showPaste },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (showPaste) "Hide URI" else "Paste URI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onOpenQrScanner,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Scan Another",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (showPaste) {
            OutlinedTextField(
                value = manualUriInput,
                onValueChange = onManualUriChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("solana: Pay URI") },
                placeholder = { Text("solana:<merchant>?amount=18.16&spl-token=...") },
                textStyle = SolVeltTextStyles.Address,
                maxLines = 3,
            )
            OutlinedButton(
                onClick = { onIngestUri(manualUriInput.trim()) },
                enabled = manualUriInput.trim().startsWith("solana:", ignoreCase = true),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Load Invoice URI")
            }
        }
    }
}

@Composable
private fun BuyerInvoiceHeaderSummary(
    invoice: TapSettleInvoice,
    onScanNew: () -> Unit,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = invoice.invoiceId,
                        style = SolVeltTextStyles.Address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StageBadgePill(stage = invoice.stage)
                }
                if (invoice.stage == PaymentStage.FAILED || invoice.stage == PaymentStage.UNDERPAID) {
                    TextButton(
                        onClick = onScanNew,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Scan New", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            invoice.fiatDisplay?.let {
                Text(text = it, style = MaterialTheme.typography.headlineMedium)
            }
            if (invoice.taxRateBps > 0 && !invoice.subtotalFiatDisplay.isNullOrBlank() && !invoice.taxFiatDisplay.isNullOrBlank()) {
                Text(
                    text = "Subtotal ${invoice.subtotalFiatDisplay} + ${invoice.taxLabel} (${MerchantProfile.formatTaxBps(invoice.taxRateBps)}) ${invoice.taxFiatDisplay}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            invoice.merchantProfile?.takeIf { it.businessName.isNotBlank() }?.let { profile ->
                InvoiceMerchantBrandingBlock(
                    profile = profile,
                    clusterLabel = "${invoice.cluster.label} · USDC",
                )
            }
            LifecycleProgressBar(invoice = invoice)
        }
    }
}

@Composable
private fun StageBadgePill(stage: PaymentStage) {
    val isBad = stage == PaymentStage.FAILED || stage == PaymentStage.UNDERPAID
    Surface(
        shape = RoundedCornerShape(50),
        color = when {
            stage == PaymentStage.PAID -> MaterialTheme.semantic.successContainer
            stage == PaymentStage.UNDERPAID -> MaterialTheme.semantic.warningContainer
            isBad -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = when {
            stage == PaymentStage.PAID -> MaterialTheme.semantic.onSuccessContainer
            stage == PaymentStage.UNDERPAID -> MaterialTheme.semantic.onWarningContainer
            isBad -> MaterialTheme.colorScheme.onErrorContainer
            else -> MaterialTheme.colorScheme.onPrimaryContainer
        },
    ) {
        Text(
            text = stage.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun LifecycleProgressBar(invoice: TapSettleInvoice) {
    val steps = PaymentStage.LIFECYCLE_STEPS
    val activeIdx = invoice.stage.stepIndex
    val isBad = invoice.stage == PaymentStage.FAILED || invoice.stage == PaymentStage.UNDERPAID

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            steps.forEach { step ->
                val reached = !isBad && activeIdx >= step.stepIndex
                val segmentColor = when {
                    invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.success
                    isBad -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                    reached -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(segmentColor),
                )
            }
        }
        val stepText = when {
            invoice.stage == PaymentStage.PAID -> "Step 6 of 6 · Verified Paid On-Chain"
            invoice.stage == PaymentStage.UNDERPAID -> "Verification flagged underpaid delta"
            invoice.stage == PaymentStage.FAILED -> "Settlement failed or timed out"
            activeIdx >= 0 -> "Step ${activeIdx + 1} of 6 · ${invoice.stage.label}"
            else -> invoice.stage.label
        }
        Text(
            text = stepText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RouterBadgeChip(quote: PosQuoteResponseDto) {
    val label = when (quote.routeMode) {
        RouteMode.JUP_V2_EXACT_IN -> {
            val routerTitle = quote.router?.replaceFirstChar { it.uppercase() } ?: "Metis"
            "Jupiter V2 · $routerTitle"
        }
        RouteMode.USDC_DIRECT -> "Direct SPL USDC"
        RouteMode.SOL_DIRECT_DEVNET -> "Devnet SOL Sandbox"
    }
    val container = when (quote.routeMode) {
        RouteMode.JUP_V2_EXACT_IN -> MaterialTheme.colorScheme.primaryContainer
        RouteMode.USDC_DIRECT -> MaterialTheme.colorScheme.tertiaryContainer
        RouteMode.SOL_DIRECT_DEVNET -> MaterialTheme.semantic.sandboxContainer
    }
    val content = when (quote.routeMode) {
        RouteMode.JUP_V2_EXACT_IN -> MaterialTheme.colorScheme.onPrimaryContainer
        RouteMode.USDC_DIRECT -> MaterialTheme.colorScheme.onTertiaryContainer
        RouteMode.SOL_DIRECT_DEVNET -> MaterialTheme.semantic.onSandboxContainer
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettlementStatusCard(
    invoice: TapSettleInvoice,
    isBusy: Boolean,
    busyLabel: String?,
    onRetryVerify: () -> Unit,
    onRequestQuote: () -> Unit,
    onNewInvoice: () -> Unit,
    receiptHistory: List<VerifiedReceiptRecord> = emptyList(),
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var shareError by remember { mutableStateOf<String?>(null) }
    val isPaid = invoice.stage == PaymentStage.PAID
    val isUnderpaid = invoice.stage == PaymentStage.UNDERPAID
    val isFailed = invoice.stage == PaymentStage.FAILED

    val isSolSettlement = invoice.quote?.routeMode == RouteMode.SOL_DIRECT_DEVNET
    val decimals = if (isSolSettlement) 9 else TapSettleStateMachine.USDC_DECIMALS
    val unit = if (isSolSettlement) "SOL" else "USDC"
    val receivedFmt = invoice.verifyResult?.let {
        TapSettleStateMachine.formatRawTokenAmount(it.receivedAtomic, decimals)
    }

    val containerColor = when {
        isPaid -> MaterialTheme.semantic.successContainer
        isUnderpaid -> MaterialTheme.semantic.warningContainer
        isFailed -> MaterialTheme.colorScheme.errorContainer
        invoice.stage == PaymentStage.CONFIRMED -> MaterialTheme.semantic.warningContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        isPaid -> MaterialTheme.semantic.onSuccessContainer
        isUnderpaid -> MaterialTheme.semantic.onWarningContainer
        isFailed -> MaterialTheme.colorScheme.onErrorContainer
        invoice.stage == PaymentStage.CONFIRMED -> MaterialTheme.semantic.onWarningContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        isPaid -> MaterialTheme.semantic.success.copy(alpha = 0.55f)
        isUnderpaid -> MaterialTheme.semantic.warning.copy(alpha = 0.55f)
        isFailed -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isPaid) {
                VerifiedPaidCelebration(
                    accentColor = MaterialTheme.semantic.success,
                    amountLabel = "+${receivedFmt ?: invoice.targetUsdcDisplay} $unit",
                    subtitle = "VERIFIED PAID ON-CHAIN · ${invoice.invoiceId}",
                )
                invoice.merchantProfile?.takeIf { it.businessName.isNotBlank() }?.let { profile ->
                    InvoiceMerchantBrandingBlock(
                        profile = profile,
                        clusterLabel = "${invoice.cluster.label} · $unit",
                    )
                }
                if (invoice.taxRateBps > 0 && !invoice.subtotalFiatDisplay.isNullOrBlank() && !invoice.taxFiatDisplay.isNullOrBlank()) {
                    Text(
                        text = "Subtotal ${invoice.subtotalFiatDisplay} + ${invoice.taxLabel} (${MerchantProfile.formatTaxBps(invoice.taxRateBps)}) ${invoice.taxFiatDisplay}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                val paidFooter = invoice.merchantProfile?.receiptFooter?.takeIf { it.isNotBlank() }
                if (paidFooter != null) {
                    Text(
                        text = "\"$paidFooter\"",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            } else {
                Text(
                    text = when (invoice.stage) {
                        PaymentStage.UNDERPAID -> "UNDERPAID ON-CHAIN"
                        PaymentStage.CONFIRMED -> "CONFIRMED · VERIFYING DELTA"
                        PaymentStage.FAILED -> "SETTLEMENT FAILED"
                        else -> "VERIFYING ON-CHAIN SETTLEMENT"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            invoice.statusMessage?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium)
            }

            invoice.verifyResult?.let { verify ->
                val resolvedReceived = receivedFmt ?: TapSettleStateMachine.formatRawTokenAmount(verify.receivedAtomic, decimals)
                val requiredFmt = TapSettleStateMachine.formatRawTokenAmount(invoice.expectedSettlementAtomic, decimals)

                Text(
                    text = "Confirmed merchant balance delta: +$resolvedReceived $unit (required: $requiredFmt $unit)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (verify.shortfallAtomic != "0") {
                    val shortfallFmt = TapSettleStateMachine.formatRawTokenAmount(verify.shortfallAtomic, decimals)
                    Text(
                        text = "Shortfall: $shortfallFmt $unit",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                verify.slot?.let { slotVal ->
                    val timePart = verify.confirmedAt?.let { " · $it" }.orEmpty()
                    Text(
                        text = "Slot #$slotVal$timePart",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            if (isBusy && busyLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                    Text(busyLabel, style = MaterialTheme.typography.bodySmall)
                }
            }

            val explorerUrl = invoice.verifyResult?.explorerUrl?.takeIf { it.isNotBlank() } ?: invoice.explorerUrl
            if (invoice.signature != null && explorerUrl != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { uriHandler.openUri(explorerUrl) },
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Open on Solana Explorer ↗",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline,
                        )
                        Text(
                            text = invoice.signature,
                            style = SolVeltTextStyles.Address,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (isPaid && invoice.signature != null) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        shareError = null
                        val resolvedReceived = receivedFmt ?: invoice.targetUsdcDisplay
                        val storedRecord = receiptHistory.firstOrNull { it.signature == invoice.signature }
                            ?: VerifiedReceiptRecord(
                                invoiceId = invoice.invoiceId,
                                cluster = invoice.cluster.proxyCluster,
                                fiatDisplay = invoice.fiatDisplay.orEmpty(),
                                subtotalFiatDisplay = invoice.subtotalFiatDisplay.orEmpty(),
                                taxLabel = invoice.taxLabel,
                                taxRateBps = invoice.taxRateBps,
                                taxFiatDisplay = invoice.taxFiatDisplay.orEmpty(),
                                receivedDisplay = "+$resolvedReceived $unit",
                                receivedUsdcEquivalent = invoice.targetUsdcDisplay.toDoubleOrNull() ?: 0.0,
                                settlementSymbol = unit,
                                receivedAtomic = invoice.verifyResult?.receivedAtomic ?: invoice.expectedSettlementAtomic,
                                merchantLabel = invoice.merchantLabel,
                                merchantPubkey = invoice.effectiveMerchantPubkey ?: invoice.merchantInput,
                                signature = invoice.signature,
                                explorerUrl = explorerUrl ?: invoice.cluster.explorerTxUrl(invoice.signature),
                                slot = invoice.verifyResult?.slot,
                                tipPercent = invoice.tipPercent,
                                splitCount = invoice.splitCount,
                                verifiedAtEpochMs = System.currentTimeMillis(),
                                merchantProfile = invoice.merchantProfile,
                            )
                        ReceiptCardRenderer.exportAndShareReceipt(context, storedRecord)
                            .onFailure { shareError = it.message ?: "Unable to share receipt PNG" }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text(
                        text = "Share Verified Receipt PNG",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            shareError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (invoice.signature != null && !isPaid) {
                    OutlinedButton(
                        onClick = onRetryVerify,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Re-verify On-Chain")
                    }
                } else if (isFailed && invoice.signature == null) {
                    OutlinedButton(
                        onClick = onRequestQuote,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Retry Quote")
                    }
                }

                Button(
                    onClick = onNewInvoice,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isPaid) "New Invoice" else "Reset")
                }
            }
        }
    }
}

@Composable
private fun VerifiedReceiptsLedgerCard(
    records: List<VerifiedReceiptRecord>,
    todayCount: Int,
    todayUsdcTotal: Double,
    onClearHistory: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var shareError by remember { mutableStateOf<String?>(null) }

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
                        text = "Verified Receipts Ledger",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Today: $todayCount paid · \$${String.format(Locale.US, "%.2f", todayUsdcTotal)} USDC",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (records.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            shareError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (records.isEmpty()) {
                Text(
                    text = "Confirmed settlements appear here once verified on-chain via /v1/pos/verify-receipt, ready for 1080×1350 PNG export.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                records.take(5).forEach { rec ->
                    val dateFmt = remember(rec.verifiedAtEpochMs) {
                        java.text.SimpleDateFormat("MMM d, HH:mm", Locale.US)
                            .format(java.util.Date(rec.verifiedAtEpochMs))
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = rec.invoiceId,
                                        style = SolVeltTextStyles.Address,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (rec.cluster == "mainnet-beta") {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.semantic.sandboxContainer
                                        },
                                    ) {
                                        Text(
                                            text = if (rec.cluster == "mainnet-beta") "Mainnet" else "Devnet",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = rec.receivedDisplay,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.semantic.success,
                                )
                            }

                            val merchantDisplay = rec.merchantProfile?.businessName?.takeIf { it.isNotBlank() }
                                ?: rec.merchantLabel
                            if (merchantDisplay.isNotBlank()) {
                                Text(
                                    text = merchantDisplay,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            val metaLine = buildList {
                                if (rec.fiatDisplay.isNotBlank()) add(rec.fiatDisplay)
                                if (rec.taxRateBps > 0 && rec.taxFiatDisplay.isNotBlank()) {
                                    add("incl. ${rec.taxLabel} ${rec.taxFiatDisplay}")
                                }
                                if (rec.tipPercent > 0) add("+${rec.tipPercent}% tip")
                                if (rec.splitCount > 1) add("1/${rec.splitCount} split")
                                add(dateFmt)
                            }.joinToString(" · ")
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                        shareError = null
                                        ReceiptCardRenderer.exportAndShareReceipt(context, rec)
                                            .onFailure { shareError = it.message ?: "Unable to share PNG" }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Share PNG", style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(
                                    onClick = { uriHandler.openUri(rec.explorerUrl) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "Explorer ↗",
                                        style = MaterialTheme.typography.labelMedium,
                                        textDecoration = TextDecoration.Underline,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color? = null,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (emphasize) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = valueColor ?: if (emphasize) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    }
}

private fun formatLiveTypedAmount(currency: FiatCurrency, rawInput: String): String {
    if (rawInput.isBlank()) return "${currency.symbol}0"
    val trailingDot = rawInput.endsWith('.')
    val intStr = rawInput.substringBefore('.')
    val fracStr = if (rawInput.contains('.')) rawInput.substringAfter('.') else ""
    val intVal = intStr.toLongOrNull() ?: 0L
    val formattedInt = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).format(intVal)
    return when {
        trailingDot -> "${currency.symbol}$formattedInt."
        fracStr.isNotEmpty() -> "${currency.symbol}$formattedInt.$fracStr"
        else -> "${currency.symbol}$formattedInt"
    }
}

@Preview(name = "Merchant POS Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Merchant POS Light", showBackground = true)
@Composable
private fun TapSettleMerchantPreview() {
    SolVeltTheme {
        Surface {
            TapSettleScreen(
                uiState = TapSettleUiState(
                    rates = FiatRatesData(
                        usdcRates = mapOf(FiatCurrency.NGN to 1376.28, FiatCurrency.USD to 1.0),
                        solRates = mapOf(FiatCurrency.NGN to 79688.0, FiatCurrency.USD to 57.89),
                        cached = true,
                        updatedAt = "2026-12-13T10:25:00Z",
                    ),
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Connected("Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU", "tok"),
                onSelectMode = {},
                onRefreshRates = {},
                onSelectCurrency = {},
                onKeypadPress = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSimulateTapCheckout = {},
                onOpenQrScanner = {},
                onDismissQrScanner = {},
                onManualUriChange = {},
                onIngestUri = {},
                onRefreshBuyerTokens = {},
                onSelectBuyerToken = {},
                onVerifyTokenInLensRug = { _, _ -> },
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onExternalSigChange = {},
                onVerifyExternalSig = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Preview(name = "Buyer Checkout Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Buyer Checkout Light", showBackground = true)
@Composable
private fun TapSettleBuyerCheckoutPreview() {
    SolVeltTheme {
        Surface {
            val invoice = TapSettleInvoice(
                invoiceId = "SV-F415E2",
                cluster = ClusterConfig.DEVNET,
                merchantInput = DEMO_MERCHANT_ADDRESS,
                resolvedMerchantPubkey = DEMO_MERCHANT_ADDRESS,
                fiatCurrency = FiatCurrency.NGN,
                fiatAmount = 50000.0,
                fiatDisplay = "₦50,000",
                targetUsdcDisplay = "36.335375",
                targetUsdcAtomic = "36335375",
                usdcRateAtCreation = 1376.07,
                solanaPayUri = "solana:$DEMO_MERCHANT_ADDRESS?amount=36.335375&spl-token=${ClusterConfig.DEVNET.usdcMint}&label=SolVelt&memo=SV-F415E2",
                stage = PaymentStage.CREATED,
            )
            TapSettleScreen(
                uiState = TapSettleUiState(
                    activeMode = TapSettleMode.BUYER,
                    invoice = invoice,
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Disconnected,
                onSelectMode = {},
                onRefreshRates = {},
                onSelectCurrency = {},
                onKeypadPress = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSimulateTapCheckout = {},
                onOpenQrScanner = {},
                onDismissQrScanner = {},
                onManualUriChange = {},
                onIngestUri = {},
                onRefreshBuyerTokens = {},
                onSelectBuyerToken = {},
                onVerifyTokenInLensRug = { _, _ -> },
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onExternalSigChange = {},
                onVerifyExternalSig = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
