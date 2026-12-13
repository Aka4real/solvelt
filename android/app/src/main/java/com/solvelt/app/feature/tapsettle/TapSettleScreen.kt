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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.proxy.FiatCurrency
import com.solvelt.app.core.proxy.FiatRatesResponse
import com.solvelt.app.core.proxy.PosQuoteResponse
import com.solvelt.app.core.proxy.QuotedFiatMeta
import com.solvelt.app.core.proxy.SettlementMode
import com.solvelt.app.core.ui.CoinGeckoAttribution
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TapSettleScreen(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    onRefreshRates: () -> Unit,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onAmountChange: (String) -> Unit,
    onSelectPreset: (Long) -> Unit,
    onSelectMerchantMode: (MerchantTargetMode) -> Unit,
    onCustomMerchantChange: (String) -> Unit,
    onCreateInvoice: () -> Unit,
    onSelectPaymentAsset: (PaymentAsset) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FiatRateHeader(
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
            targetState = uiState.invoice == null,
            transitionSpec = {
                fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "tapSettleMode",
        ) { showBuilder ->
            if (showBuilder) {
                InvoiceBuilderCard(
                    uiState = uiState,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
                    onSelectCurrency = onSelectCurrency,
                    onAmountChange = onAmountChange,
                    onSelectPreset = onSelectPreset,
                    onSelectMerchantMode = onSelectMerchantMode,
                    onCustomMerchantChange = onCustomMerchantChange,
                    onCreateInvoice = onCreateInvoice,
                )
            } else {
                val invoice = uiState.invoice ?: return@AnimatedContent
                ActiveInvoiceFlow(
                    invoice = invoice,
                    uiState = uiState,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
                    onSelectPaymentAsset = onSelectPaymentAsset,
                    onSwitchToDemoMerchant = onSwitchToDemoMerchant,
                    onRequestQuote = onRequestQuote,
                    onPayInvoice = onPayInvoice,
                    onRetryVerify = onRetryVerify,
                    onResetInvoice = onResetInvoice,
                )
            }
        }

        CoinGeckoAttribution()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FiatRateHeader(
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("TapSettle POS", style = MaterialTheme.typography.titleMedium)
                    val rateLine = when {
                        usdcRate != null -> "1 USDC ≈ ${TapSettleStateMachine.formatFiatAmount(uiState.currency, usdcRate)}"
                        uiState.ratesLoading -> "Loading CoinGecko FX rate…"
                        else -> uiState.ratesError ?: "Tap Refresh to fetch FX rate"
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

                if (uiState.ratesLoading) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                } else {
                    TextButton(onClick = onRefreshRates) {
                        Text("Refresh")
                    }
                }
            }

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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InvoiceBuilderCard(
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    onSelectCurrency: (FiatCurrency) -> Unit,
    onAmountChange: (String) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Create Merchant Invoice", style = MaterialTheme.typography.titleSmall)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val currencies = FiatCurrency.entries
                currencies.forEachIndexed { idx, cur ->
                    val shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        currencies.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }
                    ToggleButton(
                        checked = uiState.currency == cur,
                        onCheckedChange = { if (it) onSelectCurrency(cur) },
                        modifier = Modifier.weight(1f),
                        shapes = shapes,
                        colors = ToggleButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(cur.displayCode, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            OutlinedTextField(
                value = uiState.amountInput,
                onValueChange = onAmountChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Amount (${uiState.currency.displayCode})") },
                prefix = { Text("${uiState.currency.symbol} ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                supportingText = {
                    Text(
                        text = if (indicativeUsdc != null) {
                            "Indicative settlement: ≈ $indicativeUsdc USDC (live quote locked at checkout)"
                        } else {
                            "Enter invoice amount in ${uiState.currency.displayCode}"
                        },
                    )
                },
            )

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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Merchant Receiving Account",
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
                    MerchantTargetMode.DEMO_MERCHANT -> Text(
                        text = "Demo merchant (${DEMO_MERCHANT_ADDRESS.take(6)}…${DEMO_MERCHANT_ADDRESS.takeLast(6)}) — ideal for single-device Devnet tap verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MerchantTargetMode.CONNECTED_WALLET -> Text(
                        text = connectedPubkey?.let {
                            "Connected wallet (${it.take(6)}…${it.takeLast(6)})"
                        } ?: "Connect a wallet above to receive funds.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MerchantTargetMode.CUSTOM -> OutlinedTextField(
                        value = uiState.customMerchantInput,
                        onValueChange = onCustomMerchantChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Merchant Solana Address") },
                        singleLine = true,
                        textStyle = SolVeltTextStyles.Address,
                    )
                }
            }

            Button(
                onClick = onCreateInvoice,
                enabled = !uiState.isBusy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (uiState.isBusy) (uiState.busyLabel ?: "Preparing…") else "Create Invoice")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActiveInvoiceFlow(
    invoice: TapSettleInvoice,
    uiState: TapSettleUiState,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    onSelectPaymentAsset: (PaymentAsset) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
    onRetryVerify: () -> Unit,
    onResetInvoice: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LifecycleStepperCard(invoice = invoice)

        if (invoice.stage in setOf(PaymentStage.CREATED, PaymentStage.QUOTED)) {
            MerchantQrCard(
                invoice = invoice,
                isBusy = uiState.isBusy,
                onSimulateTap = onRequestQuote,
                onCancelInvoice = onResetInvoice,
            )

            BuyerQuoteCard(
                invoice = invoice,
                cluster = cluster,
                connectedPubkey = connectedPubkey,
                isBusy = uiState.isBusy,
                busyLabel = uiState.busyLabel,
                onSelectPaymentAsset = onSelectPaymentAsset,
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

@Composable
private fun LifecycleStepperCard(invoice: TapSettleInvoice) {
    val activeIdx = invoice.stage.stepIndex
    val isFailed = invoice.stage == PaymentStage.FAILED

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
                Text(
                    text = "Invoice ${invoice.invoiceId} · ${invoice.fiatDisplay}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = when {
                        invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.successContainer
                        isFailed -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = when {
                        invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.onSuccessContainer
                        isFailed -> MaterialTheme.colorScheme.onErrorContainer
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
                    val reached = !isFailed && activeIdx >= step.stepIndex
                    val isCurrent = !isFailed && activeIdx == step.stepIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        val dotColor = when {
                            invoice.stage == PaymentStage.PAID -> MaterialTheme.semantic.success
                            isFailed -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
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
private fun MerchantQrCard(
    invoice: TapSettleInvoice,
    isBusy: Boolean,
    onSimulateTap: () -> Unit,
    onCancelInvoice: () -> Unit,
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
            Text(
                text = invoice.fiatDisplay,
                style = MaterialTheme.typography.headlineMediumEmphasized,
            )
            Text(
                text = "≈ ${invoice.indicativeUsdc} USDC (${invoice.cluster.label})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            QrCodeCanvas(content = invoice.solanaPayUri)

            Text(
                text = "Merchant: ${invoice.merchantAddress.take(6)}…${invoice.merchantAddress.takeLast(6)}",
                style = SolVeltTextStyles.Address,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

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
                    Text(if (copiedUri) "URI Copied" else "Copy Pay URI")
                }
                TextButton(
                    onClick = onCancelInvoice,
                    enabled = !isBusy,
                ) {
                    Text("Edit")
                }
            }

            if (invoice.stage == PaymentStage.CREATED) {
                Button(
                    onClick = onSimulateTap,
                    enabled = !isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Simulate Tap Checkout")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuyerQuoteCard(
    invoice: TapSettleInvoice,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    isBusy: Boolean,
    busyLabel: String?,
    onSelectPaymentAsset: (PaymentAsset) -> Unit,
    onSwitchToDemoMerchant: () -> Unit,
    onRequestQuote: () -> Unit,
    onPayInvoice: () -> Unit,
) {
    val quote = invoice.quote
    val isSelfRecipient = connectedPubkey != null && connectedPubkey == invoice.merchantAddress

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
            Text("Buyer Checkout & Quote", style = MaterialTheme.typography.titleSmall)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val assets = PaymentAsset.entries
                assets.forEachIndexed { idx, asset ->
                    val shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        else -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    }
                    val enabled = asset == PaymentAsset.USDC || cluster == ClusterConfig.MAINNET
                    ToggleButton(
                        checked = invoice.paymentAsset == asset,
                        onCheckedChange = { if (it) onSelectPaymentAsset(asset) },
                        enabled = !isBusy && enabled,
                        modifier = Modifier.weight(1f),
                        shapes = shapes,
                        colors = ToggleButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(asset.title, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (cluster != ClusterConfig.MAINNET) {
                Text(
                    text = "Devnet Sandbox settles via Direct SPL USDC. Switch to Mainnet to route SOL → USDC through Jupiter Swap V2.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                            text = "Sending USDC to your own wallet yields 0 net balance delta, so on-chain verification will stay CONFIRMED instead of PAID.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = onSwitchToDemoMerchant) {
                            Text("Switch to Demo Merchant")
                        }
                    }
                }
            }

            if (quote != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        QuoteRow(
                            label = "Route",
                            value = if (quote.mode == SettlementMode.JUPITER_V2) {
                                "Jupiter V2 (${quote.router ?: "metis"})"
                            } else {
                                "Direct SPL USDC"
                            },
                        )
                        QuoteRow(
                            label = "Guaranteed Min Settlement",
                            value = "${quote.guaranteedMinUsdcFormatted} USDC",
                            emphasize = true,
                        )
                        if (quote.mode == SettlementMode.JUPITER_V2) {
                            val solFormatted = TapSettleStateMachine.formatRawTokenAmount(quote.inAmountRaw, 9)
                            QuoteRow(label = "Estimated SOL Input", value = "$solFormatted SOL")
                        }
                        val preFormatted = invoice.merchantPreBalanceRaw?.let {
                            TapSettleStateMachine.formatRawTokenAmount(it)
                        } ?: "0"
                        QuoteRow(label = "Merchant Pre-Balance", value = "$preFormatted USDC")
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
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (quote == null) "Get Live Quote" else "Refresh Quote")
                }

                Button(
                    onClick = onPayInvoice,
                    enabled = !isBusy && quote != null && connectedPubkey != null,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1.2f),
                ) {
                    Text("Sign & Pay")
                }
            }

            if (connectedPubkey == null) {
                Text(
                    text = "Connect a Solana wallet in the card above to sign and settle this invoice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
    val isFailed = invoice.stage == PaymentStage.FAILED

    val containerColor = when {
        isPaid -> MaterialTheme.semantic.successContainer
        isFailed -> MaterialTheme.colorScheme.errorContainer
        invoice.stage == PaymentStage.CONFIRMED -> MaterialTheme.semantic.warningContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        isPaid -> MaterialTheme.semantic.onSuccessContainer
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
            Text(
                text = when (invoice.stage) {
                    PaymentStage.PAID -> "VERIFIED PAID ON-CHAIN"
                    PaymentStage.CONFIRMED -> "CONFIRMED (PENDING USDC DELTA)"
                    PaymentStage.FAILED -> "SETTLEMENT FAILED"
                    else -> "SETTLEMENT IN PROGRESS"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )

            invoice.statusMessage?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium)
            }

            if (invoice.observedDeltaUsdc != null && invoice.quote != null) {
                Text(
                    text = "Observed merchant USDC delta: +${invoice.observedDeltaUsdc} USDC (required: ${invoice.quote.guaranteedMinUsdcFormatted} USDC)",
                    style = MaterialTheme.typography.bodySmall,
                )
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

            if (invoice.signature != null && invoice.explorerUrl != null) {
                Text(
                    text = "Tx: ${invoice.signature}",
                    style = SolVeltTextStyles.Address,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { uriHandler.openUri(invoice.explorerUrl) },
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
                    Text("New Invoice")
                }
            }
        }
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

@Preview(name = "TapSettle Builder Light", showBackground = true)
@Preview(name = "TapSettle Builder Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TapSettleBuilderPreview() {
    SolVeltTheme {
        Surface {
            TapSettleScreen(
                uiState = TapSettleUiState(
                    rates = FiatRatesResponse(
                        usdcRates = mapOf(FiatCurrency.NGN to 1376.28, FiatCurrency.USD to 1.0),
                        solRates = mapOf(FiatCurrency.NGN to 79688.0, FiatCurrency.USD to 57.89),
                        cached = true,
                        fetchedAt = "2026-12-13T10:25:00Z",
                    ),
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Connected("Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU", "tok"),
                onRefreshRates = {},
                onSelectCurrency = {},
                onAmountChange = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSelectPaymentAsset = {},
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Preview(name = "TapSettle Paid Light", showBackground = true)
@Preview(name = "TapSettle Paid Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TapSettlePaidPreview() {
    SolVeltTheme {
        Surface {
            val invoice = TapSettleInvoice(
                invoiceId = "SV-88A1C2",
                cluster = ClusterConfig.DEVNET,
                merchantAddress = DEMO_MERCHANT_ADDRESS,
                fiatCurrency = FiatCurrency.NGN,
                fiatAmount = 25000.0,
                fiatDisplay = "₦25,000",
                indicativeUsdc = "18.164909",
                usdcRateAtCreation = 1376.28,
                solanaPayUri = "solana:$DEMO_MERCHANT_ADDRESS?amount=18.164909&spl-token=${ClusterConfig.DEVNET.usdcMint}",
                stage = PaymentStage.PAID,
                quote = PosQuoteResponse(
                    mode = SettlementMode.DIRECT_USDC,
                    cluster = "devnet",
                    usdcMint = ClusterConfig.DEVNET.usdcMint,
                    inputMint = ClusterConfig.DEVNET.usdcMint,
                    outputMint = ClusterConfig.DEVNET.usdcMint,
                    merchantAddress = DEMO_MERCHANT_ADDRESS,
                    payerAddress = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                    inAmountRaw = "18164909",
                    expectedOutRaw = "18164909",
                    guaranteedMinUsdcOut = "18164909",
                    guaranteedMinUsdcFormatted = "18.164909",
                    slippageBps = null,
                    priceImpact = null,
                    router = null,
                    transactionBase64 = null,
                    transactionVersion = null,
                    lastValidBlockHeight = null,
                    requestId = null,
                    gasless = false,
                    fiat = QuotedFiatMeta(FiatCurrency.NGN, 25000.0, 1376.28),
                    merchantPreBalanceRaw = "0",
                ),
                merchantPreBalanceRaw = "0",
                signature = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
                explorerUrl = "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW?cluster=devnet",
                observedDeltaRaw = "18164909",
                observedDeltaUsdc = "18.164909",
                confirmationStatus = "confirmed",
                statusMessage = "Verified on-chain: merchant received +18.164909 USDC.",
            )
            TapSettleScreen(
                uiState = TapSettleUiState(invoice = invoice),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Connected("Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU", "tok"),
                onRefreshRates = {},
                onSelectCurrency = {},
                onAmountChange = {},
                onSelectPreset = {},
                onSelectMerchantMode = {},
                onCustomMerchantChange = {},
                onCreateInvoice = {},
                onSelectPaymentAsset = {},
                onSwitchToDemoMerchant = {},
                onRequestQuote = {},
                onPayInvoice = {},
                onRetryVerify = {},
                onResetInvoice = {},
                onDismissError = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
