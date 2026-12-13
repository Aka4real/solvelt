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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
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
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import com.solvelt.app.core.wallet.WalletUiState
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
        ModeToggleRow(
            activeMode = uiState.activeMode,
            onSelectMode = onSelectMode,
        )

        ClusterFxHeader(
            uiState = uiState,
            cluster = cluster,
            onRefreshRates = onRefreshRates,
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
                    onSelectCurrency = onSelectCurrency,
                    onKeypadPress = onKeypadPress,
                    onSelectPreset = onSelectPreset,
                    onSelectMerchantMode = onSelectMerchantMode,
                    onCustomMerchantChange = onCustomMerchantChange,
                    onCreateInvoice = onCreateInvoice,
                    onSimulateTapCheckout = onSimulateTapCheckout,
                    onExternalSigChange = onExternalSigChange,
                    onVerifyExternalSig = onVerifyExternalSig,
                    onRetryVerify = onRetryVerify,
                    onResetInvoice = onResetInvoice,
                )
                TapSettleMode.BUYER -> BuyerModeContent(
                    uiState = uiState,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeToggleRow(
    activeMode: TapSettleMode,
    onSelectMode: (TapSettleMode) -> Unit,
) {
    val options = TapSettleMode.entries
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = activeMode == option,
                onCheckedChange = { if (it) onSelectMode(option) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
                shapes = shapes,
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Text(option.label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ClusterFxHeader(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    onRefreshRates: () -> Unit,
) {
    val isDevnet = cluster == ClusterConfig.DEVNET
    val usdcRate = uiState.rates?.usdcRates?.get(uiState.currency)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isDevnet) MaterialTheme.semantic.sandboxContainer else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (isDevnet) MaterialTheme.semantic.onSandboxContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = "${cluster.label} USDC · ${cluster.usdcMint.take(4)}…${cluster.usdcMint.takeLast(4)}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }

                if (uiState.ratesLoading) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                } else {
                    TextButton(
                        onClick = onRefreshRates,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Refresh FX")
                    }
                }
            }

            val rateLine = when {
                usdcRate != null -> "Live FX: 1 USDC ≈ ${TapSettleStateMachine.formatFiatAmount(uiState.currency, usdcRate)}"
                uiState.ratesLoading -> "Fetching CoinGecko FX rates…"
                else -> uiState.ratesError ?: "Tap Refresh FX to load live CoinGecko rates"
            }
            Text(
                text = rateLine,
                style = MaterialTheme.typography.bodySmall,
                color = if (uiState.ratesError != null && usdcRate == null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun MerchantModeContent(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onSimulateTapCheckout: () -> Unit,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
) {
    val invoice = uiState.invoice
    if (invoice == null) {
        MerchantPosKeypadCard(
            uiState = uiState,
            connectedPubkey = connectedPubkey,
            onSelectCurrency = onSelectCurrency,
            onKeypadPress = onKeypadPress,
            onSelectPreset = onSelectPreset,
            onSelectMerchantMode = onSelectMerchantMode,
            onCustomMerchantChange = onCustomMerchantChange,
            onCreateInvoice = onCreateInvoice,
        )
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LifecycleStepperCard(invoice = invoice)

            MerchantQrCard(
                invoice = invoice,
                nfcActive = uiState.nfcAvailable && uiState.nfcBroadcastActive,
                isBusy = uiState.isBusy,
                onSimulateTapCheckout = onSimulateTapCheckout,
                onEditInvoice = onResetInvoice,
            )

            MerchantReceiptTrackerCard(
                invoice = invoice,
                externalSigInput = uiState.externalSignatureInput,
                isBusy = uiState.isBusy,
                busyLabel = uiState.busyLabel,
                onExternalSigChange = onExternalSigChange,
                onVerifyExternalSig = onVerifyExternalSig,
                onRetryVerify = onRetryVerify,
                onNewInvoice = onResetInvoice,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantPosKeypadCard(
    uiState: TapSettleUiState,
    connectedPubkey: String?,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onKeypadPress: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
) {
    val usdcRate = uiState.rates?.usdcRates?.get(uiState.currency)
    val parsedAmount = uiState.amountInput.toDoubleOrNull()
    val indicativeUsdc = if (parsedAmount != null && parsedAmount > 0.0 && usdcRate != null) {
        TapSettleStateMachine.computeIndicativeUsdc(parsedAmount, usdcRate)
    } else {
        null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Merchant Point of Sale", style = MaterialTheme.typography.titleSmall)

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(FiatCurrency.entries) { cur ->
                    FilterChip(
                        selected = uiState.currency == cur,
                        onClick = { onSelectCurrency(cur) },
                        label = { Text("${cur.symbol} ${cur.displayCode}") },
                    )
                }
            }

            // Live FX Conversion Readout + CoinGecko Attribution directly underneath
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val formattedInput = formatLiveTypedAmount(uiState.currency, uiState.amountInput)
                    Text(
                        text = formattedInput,
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val usdcPreviewText = when {
                        indicativeUsdc != null -> "→ ≈ \$$indicativeUsdc USDC"
                        usdcRate == null -> "→ Waiting for live CoinGecko FX rate…"
                        else -> "→ Enter amount above 0"
                    }
                    Text(
                        text = usdcPreviewText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    CoinGeckoAttributionChip(
                        isOnchainDex = false,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            // Quick amount presets
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                uiState.currency.presets.forEach { preset ->
                    FilterChip(
                        selected = uiState.amountInput == preset.toString(),
                        onClick = { onSelectPreset(preset) },
                        label = { Text(TapSettleStateMachine.formatFiatAmount(uiState.currency, preset.toDouble())) },
                    )
                }
            }

            // Tactile POS Numeric Keypad
            PosNumericKeypad(
                onKeyPress = onKeypadPress,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Merchant Destination
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Merchant Receiving Address",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MerchantTargetMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.merchantMode == mode,
                            onClick = { onSelectMerchantMode(mode) },
                            enabled = mode != MerchantTargetMode.CONNECTED_WALLET || connectedPubkey != null,
                            label = { Text(mode.label) },
                        )
                    }
                }

                when (uiState.merchantMode) {
                    MerchantTargetMode.CONNECTED_WALLET -> Text(
                        text = connectedPubkey?.let {
                            "Auto-filled wallet: ${it.take(6)}…${it.takeLast(6)}"
                        } ?: "Connect a wallet above to auto-fill, or select Test Merchant / Custom .skr.",
                        style = SolVeltTextStyles.Address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MerchantTargetMode.DEMO_MERCHANT -> Text(
                        text = "Test merchant: ${DEMO_MERCHANT_ADDRESS.take(6)}…${DEMO_MERCHANT_ADDRESS.takeLast(6)} (ideal for single-device checkout).",
                        style = SolVeltTextStyles.Address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MerchantTargetMode.CUSTOM -> OutlinedTextField(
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

            Button(
                onClick = onCreateInvoice,
                enabled = !uiState.isBusy && (parsedAmount ?: 0.0) > 0.0,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (uiState.isBusy) (uiState.busyLabel ?: "Generating…") else "Generate Invoice")
            }
        }
    }
}

@Composable
private fun PosNumericKeypad(
    onKeyPress: (String) -> Unit,
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "BACKSPACE"),
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowKeys.forEach { key ->
                    FilledTonalButton(
                        onClick = { onKeyPress(key) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        contentPadding = PaddingValues(vertical = 10.dp),
                    ) {
                        Text(
                            text = if (key == "BACKSPACE") "⌫" else key,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { onKeyPress("CLEAR") }) {
                Text("Clear Amount")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantQrCard(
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            invoice.fiatDisplay?.let {
                Text(text = it, style = MaterialTheme.typography.headlineMediumEmphasized)
            }
            Text(
                text = "Target: ${invoice.targetUsdcDisplay} USDC (${invoice.cluster.label})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            QrCodeCanvas(content = invoice.solanaPayUri)

            val recipientLabel = if (invoice.skrDomain != null && invoice.resolvedMerchantPubkey != null) {
                "${invoice.skrDomain} (${invoice.resolvedMerchantPubkey.take(4)}…${invoice.resolvedMerchantPubkey.takeLast(4)})"
            } else {
                val r = invoice.merchantInput
                if (r.endsWith(".skr")) r else "${r.take(6)}…${r.takeLast(6)}"
            }
            Text(
                text = "Recipient: $recipientLabel · Memo: ${invoice.invoiceId}",
                style = SolVeltTextStyles.Address,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (nfcActive) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Text(
                        text = "NFC Tap Ready · HCE NDEF Broadcast Active",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (invoice.stage != PaymentStage.PAID) {
                Button(
                    onClick = onSimulateTapCheckout,
                    enabled = !isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Simulate Tap Checkout")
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
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (copiedUri) "URI Copied" else "Copy Solana Pay URI")
                }

                TextButton(
                    onClick = onEditInvoice,
                    enabled = !isBusy,
                ) {
                    Text(if (invoice.stage == PaymentStage.PAID) "New Invoice" else "Edit")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MerchantReceiptTrackerCard(
    invoice: TapSettleInvoice,
    externalSigInput: String,
    isBusy: Boolean,
    busyLabel: String?,
    onExternalSigChange: (String) -> Unit,
    onVerifyExternalSig: (String) -> Unit,
    onRetryVerify: () -> Unit,
    onNewInvoice: () -> Unit,
) {
    val hasResult = invoice.signature != null ||
        invoice.stage in setOf(PaymentStage.SUBMITTED, PaymentStage.CONFIRMED, PaymentStage.PAID, PaymentStage.UNDERPAID, PaymentStage.FAILED)

    if (hasResult) {
        SettlementStatusCard(
            invoice = invoice,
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
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                    Text("Live Receipt Verification Tracker", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { showManualCheck = !showManualCheck }) {
                        Text(if (showManualCheck) "Hide" else "Verify Tx Sig")
                    }
                }
                Text(
                    text = "Awaiting buyer payment on ${invoice.cluster.label}. Once submitted, SolVelt polls /v1/pos/verify-receipt and marks PAID only after confirmed on-chain balance delta >= ${invoice.targetUsdcDisplay} USDC.",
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
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Verify Signature On-Chain")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerModeContent(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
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
        if (invoice == null || invoice.stage in setOf(PaymentStage.CREATED, PaymentStage.QUOTED, PaymentStage.FAILED)) {
            BuyerEntryCard(
                manualUriInput = uiState.manualUriInput,
                hasInvoice = invoice != null,
                onOpenQrScanner = onOpenQrScanner,
                onManualUriChange = onManualUriChange,
                onIngestUri = onIngestUri,
                onGoToMerchantMode = onGoToMerchantMode,
            )
        }

        if (invoice == null) {
            BuyerLiquidTokensCard(
                tokens = uiState.buyerTokens,
                selectedMint = null,
                cluster = cluster,
                connectedPubkey = connectedPubkey,
                isLoading = uiState.buyerTokensLoading,
                error = uiState.buyerTokensError,
                isBusy = uiState.isBusy,
                onRefresh = onRefreshBuyerTokens,
                onSelectToken = null,
                onVerifyTokenInLensRug = onVerifyTokenInLensRug,
            )
            return
        }

        LifecycleStepperCard(invoice = invoice)

        if (invoice.stage in setOf(PaymentStage.CREATED, PaymentStage.QUOTED)) {
            BuyerLiquidTokensCard(
                tokens = uiState.buyerTokens,
                selectedMint = invoice.selectedInputMint,
                cluster = cluster,
                connectedPubkey = connectedPubkey,
                isLoading = uiState.buyerTokensLoading,
                error = uiState.buyerTokensError,
                isBusy = uiState.isBusy,
                onRefresh = onRefreshBuyerTokens,
                onSelectToken = onSelectBuyerToken,
                onVerifyTokenInLensRug = onVerifyTokenInLensRug,
            )

            BuyerConfirmationCard(
                invoice = invoice,
                cluster = cluster,
                connectedPubkey = connectedPubkey,
                isBusy = uiState.isBusy,
                busyLabel = uiState.busyLabel,
                onSwitchToDemoMerchant = onSwitchToDemoMerchant,
                onRequestQuote = onRequestQuote,
                onPayInvoice = onPayInvoice,
            )
        } else {
            SettlementStatusCard(
                invoice = invoice,
                isBusy = uiState.isBusy,
                busyLabel = uiState.busyLabel,
                onRetryVerify = onRetryVerify,
                onRequestQuote = onRequestQuote,
                onNewInvoice = onResetInvoice,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerEntryCard(
    manualUriInput: String,
    hasInvoice: Boolean,
    onOpenQrScanner: () -> Unit,
    onManualUriChange: (String) -> Unit,
    onIngestUri: (String) -> Unit,
    onGoToMerchantMode: () -> Unit,
) {
    var showPaste by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!hasInvoice) {
                Text("Pay a Merchant Invoice", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Scan a Solana Pay QR code, open a solana: deep link, or create an invoice in Merchant Mode and tap Simulate Tap Checkout.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpenQrScanner,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (hasInvoice) "Scan Another QR" else "Scan Solana Pay QR")
                }
                OutlinedButton(
                    onClick = { showPaste = !showPaste },
                ) {
                    Text(if (showPaste) "Hide URI" else "Paste URI")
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
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Load Invoice URI")
                }
            }

            if (!hasInvoice) {
                TextButton(
                    onClick = onGoToMerchantMode,
                    modifier = Modifier.align(Alignment.Start),
                ) {
                    Text("Switch to Merchant Mode to Create Invoice")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerLiquidTokensCard(
    tokens: List<LiquidTokenDto>,
    selectedMint: String?,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    isLoading: Boolean,
    error: String?,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onSelectToken: ((LiquidTokenDto) -> Unit)?,
    onVerifyTokenInLensRug: (mint: String, symbol: String) -> Unit,
) {
    val displayTokens = remember(tokens, cluster) {
        if (tokens.isNotEmpty() || cluster != ClusterConfig.DEVNET) {
            tokens
        } else {
            listOf(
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
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (onSelectToken != null) "Select Pay Token" else "Your Liquid Tokens",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (isLoading) {
                    LoadingIndicator(modifier = Modifier.size(20.dp))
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
                    text = "Connect a Solana wallet in the top card to load liquid balances and sign payments.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (displayTokens.isEmpty() && !isLoading) {
                Text(
                    text = "No liquid tokens returned for this wallet on ${cluster.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            displayTokens.forEach { token ->
                val isSelected = selectedMint != null && token.mint == selectedMint
                val symbolLabel = token.symbol.ifBlank { token.name.ifBlank { token.mint.take(4) } }
                val usdFormatted = token.valueUsd?.toDoubleOrNull()?.let {
                    String.format(Locale.US, "$%.2f", it)
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { mod ->
                            if (onSelectToken != null && !isBusy) {
                                mod.clickable { onSelectToken(token) }
                            } else {
                                mod
                            }
                        },
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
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
                                    text = symbolLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (isSelected) {
                                    Text(
                                        text = "SELECTED",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Text(
                                text = "Bal: ${token.balance} $symbolLabel" + (usdFormatted?.let { " ($it)" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        OutlinedButton(
                            onClick = { onVerifyTokenInLensRug(token.mint, symbolLabel) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 34.dp),
                        ) {
                            Text(
                                text = "Verify in LensRug",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            CoinGeckoAttributionChip(isOnchainDex = cluster == ClusterConfig.MAINNET)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerConfirmationCard(
    invoice: TapSettleInvoice,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    isBusy: Boolean,
    busyLabel: String?,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
) {
    val quote = invoice.quote
    val resolvedPubkey = invoice.effectiveMerchantPubkey
    val isSelfRecipient = connectedPubkey != null && resolvedPubkey != null && connectedPubkey == resolvedPubkey

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                Text("Checkout Confirmation", style = MaterialTheme.typography.titleSmall)
                if (quote != null) {
                    RouterBadgeChip(quote = quote)
                }
            }

            if (isSelfRecipient) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.semantic.warningContainer,
                    contentColor = MaterialTheme.semantic.onWarningContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Sending funds to your own wallet yields 0 net balance delta, so on-chain receipt verification stays UNDERPAID instead of PAID.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = onSwitchToDemoMerchant) {
                            Text("Use Test Merchant")
                        }
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val fiatPart = invoice.fiatDisplay?.let { "$it → " }.orEmpty()
                    QuoteRow(
                        label = "Invoice Bill",
                        value = "${fiatPart}${invoice.targetUsdcDisplay} USDC",
                    )

                    val merchantText = if (invoice.skrDomain != null && resolvedPubkey != null) {
                        "${invoice.skrDomain} (${resolvedPubkey.take(4)}…${resolvedPubkey.takeLast(4)})"
                    } else {
                        val m = resolvedPubkey ?: invoice.merchantInput
                        if (m.endsWith(".skr")) m else "${m.take(6)}…${m.takeLast(6)}"
                    }
                    QuoteRow(label = "Merchant", value = merchantText)

                    if (quote != null) {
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
                                label = "Slippage Safety",
                                value = "Auto top-up applied",
                            )
                        }
                    } else {
                        Text(
                            text = if (connectedPubkey == null) {
                                "Connect your wallet above to generate an exact settlement quote."
                            } else {
                                "Tap Refresh Quote to lock exact pay amount and router guarantee."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (isBusy && busyLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(busyLabel, style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRequestQuote,
                    enabled = !isBusy && connectedPubkey != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (quote == null) "Get Quote" else "Refresh Quote")
                }

                Button(
                    onClick = onPayInvoice,
                    enabled = !isBusy && quote != null && connectedPubkey != null,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1.25f),
                ) {
                    Text("Sign & Pay")
                }
            }
        }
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
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun LifecycleStepperCard(invoice: TapSettleInvoice) {
    val activeIdx = invoice.stage.stepIndex
    val isBad = invoice.stage == PaymentStage.FAILED || invoice.stage == PaymentStage.UNDERPAID

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                val fiatPart = invoice.fiatDisplay?.let { " · $it" }.orEmpty()
                Text(
                    text = "${invoice.invoiceId}$fiatPart",
                    style = MaterialTheme.typography.titleSmall,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = when {
                        invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.successContainer
                        invoice.stage == PaymentStage.UNDERPAID -> MaterialTheme.semantic.warningContainer
                        isBad -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = when {
                        invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.onSuccessContainer
                        invoice.stage == PaymentStage.UNDERPAID -> MaterialTheme.semantic.onWarningContainer
                        isBad -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                ) {
                    Text(
                        text = invoice.stage.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PaymentStage.LIFECYCLE_STEPS.forEach { step ->
                    val reached = !isBad && activeIdx >= step.stepIndex
                    val isCurrent = !isBad && activeIdx == step.stepIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        val dotColor = when {
                            invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.success
                            isBad -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            reached -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Box(
                            modifier = Modifier
                                .size(if (isCurrent) 12.dp else 9.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = step.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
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
) {
    val uriHandler = LocalUriHandler.current
    val isPaid = invoice.stage == PaymentStage.PAID
    val isUnderpaid = invoice.stage == PaymentStage.UNDERPAID
    val isFailed = invoice.stage == PaymentStage.FAILED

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

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isPaid) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.semantic.success,
                    contentColor = MaterialTheme.semantic.onSuccess,
                ) {
                    Text(
                        text = "VERIFIED PAID ON-CHAIN",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            } else {
                Text(
                    text = when (invoice.stage) {
                        PaymentStage.UNDERPAID -> "UNDERPAID ON-CHAIN"
                        PaymentStage.CONFIRMED -> "CONFIRMED (VERIFYING DELTA)"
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
                val isSolSettlement = invoice.quote?.routeMode == RouteMode.SOL_DIRECT_DEVNET
                val decimals = if (isSolSettlement) 9 else TapSettleStateMachine.USDC_DECIMALS
                val unit = if (isSolSettlement) "SOL" else "USDC"
                val receivedFmt = TapSettleStateMachine.formatRawTokenAmount(verify.receivedAtomic, decimals)
                val requiredFmt = TapSettleStateMachine.formatRawTokenAmount(invoice.expectedSettlementAtomic, decimals)

                Text(
                    text = "Confirmed merchant balance delta: +$receivedFmt $unit (required: $requiredFmt $unit)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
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
                        text = "Confirmed slot #$slotVal$timePart",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            if (isBusy && busyLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(busyLabel, style = MaterialTheme.typography.bodySmall)
                }
            }

            val explorerUrl = invoice.verifyResult?.explorerUrl?.takeIf { it.isNotBlank() } ?: invoice.explorerUrl
            if (invoice.signature != null && explorerUrl != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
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
                            text = "Open on Solana Explorer",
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (invoice.signature != null && !isPaid) {
                    OutlinedButton(
                        onClick = onRetryVerify,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Re-verify On-Chain")
                    }
                } else if (isFailed && invoice.signature == null) {
                    OutlinedButton(
                        onClick = onRequestQuote,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Retry Quote")
                    }
                }

                Button(
                    onClick = onNewInvoice,
                    enabled = !isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isPaid) "New Invoice" else "Reset")
                }
            }
        }
    }
}

@Composable
private fun QuoteRow(
    label: String,
    value: String,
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
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Medium,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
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

@Preview(name = "Merchant POS Light", showBackground = true)
@Preview(name = "Merchant POS Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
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

@Preview(name = "Buyer Verified Paid Light", showBackground = true)
@Preview(name = "Buyer Verified Paid Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TapSettlePaidPreview() {
    SolVeltTheme {
        Surface {
            val invoice = TapSettleInvoice(
                invoiceId = "SV-88A1C2",
                cluster = ClusterConfig.DEVNET,
                merchantInput = DEMO_MERCHANT_ADDRESS,
                resolvedMerchantPubkey = DEMO_MERCHANT_ADDRESS,
                fiatCurrency = FiatCurrency.NGN,
                fiatAmount = 25000.0,
                fiatDisplay = "₦25,000",
                targetUsdcDisplay = "18.164909",
                targetUsdcAtomic = "18164909",
                usdcRateAtCreation = 1376.28,
                solanaPayUri = "solana:$DEMO_MERCHANT_ADDRESS?amount=18.164909&spl-token=${ClusterConfig.DEVNET.usdcMint}&label=SolVelt&memo=SV-88A1C2",
                stage = PaymentStage.PAID,
                signature = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
                explorerUrl = "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW?cluster=devnet",
                verifyResult = VerifyReceiptResponseDto(
                    status = VerifyReceiptStatus.PAID,
                    receivedAtomic = "18164909",
                    shortfallAtomic = "0",
                    slot = 345120001L,
                    confirmedAt = "2026-12-13T18:10:00Z",
                    explorerUrl = "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW?cluster=devnet",
                ),
                statusMessage = "Verified on-chain: merchant received +18.164909 USDC.",
            )
            TapSettleScreen(
                uiState = TapSettleUiState(
                    activeMode = TapSettleMode.BUYER,
                    invoice = invoice,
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
