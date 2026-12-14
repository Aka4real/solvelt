package com.solvelt.app.feature.account

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserDetailsFormFields(
    draft: UserDraft,
    enabled: Boolean,
    showRoleSelector: Boolean,
    onDraftChange: ((UserDraft) -> UserDraft) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = draft.fullName,
            onValueChange = { v -> onDraftChange { it.copy(fullName = v.take(100)) } },
            enabled = enabled,
            label = { Text("Full Name *") },
            placeholder = { Text("Adaeze Okafor") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = draft.displayHandle,
            onValueChange = { v -> onDraftChange { it.copy(displayHandle = v.take(40)) } },
            enabled = enabled,
            label = { Text("Display Handle") },
            placeholder = { Text("@ada_roasts") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = draft.email,
            onValueChange = { v -> onDraftChange { it.copy(email = v.take(254)) } },
            enabled = enabled,
            label = { Text("Email Address") },
            placeholder = { Text("ada@example.com") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = draft.phone,
            onValueChange = { v -> onDraftChange { it.copy(phone = v.take(32)) } },
            enabled = enabled,
            label = { Text("Phone Number") },
            placeholder = { Text("+234 803 555 0199") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Country / Region",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AccountPresets.COUNTRIES) { country ->
                    FilterChip(
                        selected = draft.country.equals(country, ignoreCase = true),
                        onClick = { onDraftChange { it.copy(country = country) } },
                        enabled = enabled,
                        label = { Text(country, style = MaterialTheme.typography.labelSmall) },
                        shape = RoundedCornerShape(50),
                    )
                }
            }
            OutlinedTextField(
                value = draft.country,
                onValueChange = { v -> onDraftChange { it.copy(country = v.take(80)) } },
                enabled = enabled,
                label = { Text("Country") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Preferred Display Currency",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FiatCurrency.entries.forEach { currency ->
                    FilterChip(
                        selected = draft.preferredCurrency == currency,
                        onClick = { onDraftChange { it.copy(preferredCurrency = currency) } },
                        enabled = enabled,
                        label = {
                            Text(
                                text = "${currency.symbol} ${currency.displayCode}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
        }

        if (showRoleSelector) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Account Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountRole.entries.forEach { role ->
                        FilterChip(
                            selected = draft.accountRole == role,
                            onClick = { onDraftChange { it.copy(accountRole = role) } },
                            enabled = enabled,
                            label = { Text(role.title, style = MaterialTheme.typography.labelSmall) },
                            shape = RoundedCornerShape(50),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MerchantDetailsFormFields(
    draft: MerchantDraft,
    enabled: Boolean,
    connectedWalletPubkey: String?,
    onDraftChange: ((MerchantDraft) -> MerchantDraft) -> Unit,
    onPickLogoUri: (Uri) -> Unit,
    onRemoveLogo: () -> Unit,
    onUseConnectedWallet: () -> Unit,
) {
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onPickLogoUri(uri)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Logo picker row
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MerchantLogoAvatar(
                    logoBase64 = draft.logoBase64,
                    businessName = draft.businessName,
                    size = 56.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Business Logo",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Shown on invoices, checkout & 1080×1350 PNG receipts",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (draft.logoBase64.isBlank()) "Choose Logo" else "Change Logo",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (draft.logoBase64.isNotBlank()) {
                            TextButton(
                                onClick = onRemoveLogo,
                                enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text("Remove", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = draft.businessName,
            onValueChange = { v -> onDraftChange { it.copy(businessName = v.take(80)) } },
            enabled = enabled,
            label = { Text("Business / Store Name *") },
            placeholder = { Text("Lagos Roast Coffee") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Business Category",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AccountPresets.MERCHANT_CATEGORIES) { category ->
                    FilterChip(
                        selected = draft.businessCategory.equals(category, ignoreCase = true),
                        onClick = { onDraftChange { it.copy(businessCategory = category) } },
                        enabled = enabled,
                        label = { Text(category, style = MaterialTheme.typography.labelSmall) },
                        shape = RoundedCornerShape(50),
                    )
                }
            }
        }

        OutlinedTextField(
            value = draft.businessAddress,
            onValueChange = { v -> onDraftChange { it.copy(businessAddress = v.take(160)) } },
            enabled = enabled,
            label = { Text("Business Address (shown on invoice & receipt)") },
            placeholder = { Text("14 Admiralty Way, Lekki Phase 1, Lagos") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft.businessPhone,
                onValueChange = { v -> onDraftChange { it.copy(businessPhone = v.take(32)) } },
                enabled = enabled,
                label = { Text("Business Phone") },
                placeholder = { Text("+234 803...") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.taxId,
                onValueChange = { v -> onDraftChange { it.copy(taxId = v.take(48)) } },
                enabled = enabled,
                label = { Text("Tax / RC / VAT ID") },
                placeholder = { Text("RC-1940221") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        OutlinedTextField(
            value = draft.businessEmail,
            onValueChange = { v -> onDraftChange { it.copy(businessEmail = v.take(254)) } },
            enabled = enabled,
            label = { Text("Business Billing Email") },
            placeholder = { Text("billing@lagosroast.ng") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )

        // Automatic Tax / VAT settings
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Automatic Invoice Tax / VAT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AccountPresets.TAX_PRESET_BPS) { (bps, label) ->
                    val currentBps = draft.parsedTaxRateBps()
                    FilterChip(
                        selected = currentBps == bps,
                        onClick = {
                            val pctText = if (bps == 0) "0"
                            else if (bps % 100 == 0) (bps / 100).toString()
                            else String.format(java.util.Locale.US, "%.2f", bps / 100.0).trimEnd('0').trimEnd('.')
                            onDraftChange { it.copy(taxPercentInput = pctText) }
                        },
                        enabled = enabled,
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        shape = RoundedCornerShape(50),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft.taxPercentInput,
                    onValueChange = { v ->
                        val cleaned = v.filter { it.isDigit() || it == '.' }.take(5)
                        onDraftChange { it.copy(taxPercentInput = cleaned) }
                    },
                    enabled = enabled,
                    label = { Text("Tax Rate (%)") },
                    placeholder = { Text("7.5") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.taxLabel,
                    onValueChange = { v -> onDraftChange { it.copy(taxLabel = v.take(16)) } },
                    enabled = enabled,
                    label = { Text("Tax Label") },
                    placeholder = { Text("VAT") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Invoice Prefix & Settlement Currency
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft.invoicePrefix,
                onValueChange = { v ->
                    val filtered = v.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                    onDraftChange { it.copy(invoicePrefix = filtered) }
                },
                enabled = enabled,
                label = { Text("Invoice Prefix") },
                placeholder = { Text("SV") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(
                        text = "ID Preview",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${draft.sanitizedInvoicePrefix().ifBlank { "SV" }}-8F3A2C",
                        style = SolVeltTextStyles.Address,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Default POS Currency",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FiatCurrency.entries.forEach { currency ->
                    FilterChip(
                        selected = draft.defaultCurrency == currency,
                        onClick = { onDraftChange { it.copy(defaultCurrency = currency) } },
                        enabled = enabled,
                        label = {
                            Text(
                                text = "${currency.symbol} ${currency.displayCode}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        shape = RoundedCornerShape(50),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = draft.receivingWallet,
                onValueChange = { v -> onDraftChange { it.copy(receivingWallet = v.trim().take(64)) } },
                enabled = enabled,
                label = { Text("Default Receiving Wallet or .skr Domain") },
                placeholder = { Text("lagosroast.skr or Base58 pubkey") },
                singleLine = true,
                textStyle = SolVeltTextStyles.Address,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!connectedWalletPubkey.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onUseConnectedWallet,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Use Connected Wallet (${connectedWalletPubkey.take(4)}…${connectedWalletPubkey.takeLast(4)})",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = draft.receiptFooter,
            onValueChange = { v -> onDraftChange { it.copy(receiptFooter = v.take(140)) } },
            enabled = enabled,
            label = { Text("Receipt Footer Note") },
            placeholder = { Text("Thank you for your business!") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun MerchantLiveReceiptPreview(
    draft: MerchantDraft,
    modifier: Modifier = Modifier,
) {
    val name = draft.businessName.trim().ifBlank { "Your Business Name" }
    val prefix = draft.sanitizedInvoicePrefix().ifBlank { "SV" }
    val taxBps = draft.parsedTaxRateBps()
    val taxLabel = draft.taxLabel.trim().ifBlank { "VAT" }
    val taxDisplay = MerchantProfile.formatTaxBps(taxBps)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "LIVE INVOICE & RECEIPT PREVIEW",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MerchantLogoAvatar(
                    logoBase64 = draft.logoBase64,
                    businessName = name,
                    size = 40.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        if (draft.businessCategory.isNotBlank()) add(draft.businessCategory.trim())
                        if (draft.taxId.isNotBlank()) add("ID: ${draft.taxId.trim()}")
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
                    if (draft.businessAddress.isNotBlank()) {
                        Text(
                            text = draft.businessAddress.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Invoice $prefix-8F3A2C",
                    style = SolVeltTextStyles.Address,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (taxBps > 0) "$taxLabel $taxDisplay" else "Tax 0%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.semantic.success,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (draft.receiptFooter.isNotBlank()) {
                Text(
                    text = "\"${draft.receiptFooter.trim()}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
