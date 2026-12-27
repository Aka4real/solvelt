package com.solvelt.app.feature.account

import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectButtonVariant
import com.solvelt.app.BuildConfig
import com.solvelt.app.R
import com.solvelt.app.TestTxState
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.system.LensRugXrayTileService
import com.solvelt.app.core.system.SolVeltQuickTileHelper
import com.solvelt.app.core.system.TapSettlePosTileService
import com.solvelt.app.ui.components.ClusterMenuPill
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    uiState: AccountUiState,
    cluster: ClusterConfig,
    connectedWalletPubkey: String?,
    detectedWalletName: String? = null,
    onSelectCluster: (ClusterConfig) -> Unit,
    onOpenAuth: (AuthEntryMode) -> Unit,
    onSignInWallet: () -> Unit,
    onLinkWallet: () -> Unit,
    onRefreshProfile: () -> Unit,
    onSignOut: () -> Unit,
    onRestartOnboarding: () -> Unit,
    onUserDraftChange: ((UserDraft) -> UserDraft) -> Unit,
    onSaveUserProfile: () -> Unit,
    onMerchantDraftChange: ((MerchantDraft) -> MerchantDraft) -> Unit,
    onPickLogoUri: (Uri) -> Unit,
    onRemoveLogo: () -> Unit,
    onUseConnectedWallet: () -> Unit,
    onSaveMerchantProfile: () -> Unit,
    onChangePassword: (currentPassword: String?, newPassword: String, email: String?, onDone: () -> Unit) -> Unit,
    onClearMessages: () -> Unit,
    testTx: TestTxState = TestTxState.Idle,
    walletConnected: Boolean = connectedWalletPubkey != null,
    onTestSignAndBroadcast: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeUser = uiState.activeUser
    val activeMerchant = uiState.activeMerchant
    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }
    var showPasswordEditor by rememberSaveable { mutableStateOf(false) }
    var currentPasswordInput by rememberSaveable { mutableStateOf("") }
    var newPasswordInput by rememberSaveable { mutableStateOf("") }
    var passwordEmailInput by rememberSaveable { mutableStateOf("") }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Sign Out of SolVelt?") },
            text = {
                Text("Your user and merchant business profiles remain safely stored in SolVelt Cloud for your next sign-in.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.errorMessage != null) {
            AccountAlertBanner(
                message = uiState.errorMessage,
                isError = true,
                onDismiss = onClearMessages,
            )
        }
        if (uiState.statusMessage != null) {
            AccountAlertBanner(
                message = uiState.statusMessage,
                isError = false,
                onDismiss = onClearMessages,
            )
        }
        if (uiState.isBusy && uiState.busyLabel != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                    Text(uiState.busyLabel, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // 1. Account Identity Header Card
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MerchantLogoAvatar(
                        logoBase64 = activeMerchant.logoBase64,
                        businessName = activeMerchant.businessName.ifBlank { activeUser.effectiveDisplayName },
                        size = 52.dp,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = activeUser.effectiveDisplayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val identityLine = buildList {
                            activeUser.email?.let { add(it) }
                            activeUser.walletAddress?.let { add("${it.take(4)}…${it.takeLast(4)}") }
                        }.joinToString(" · ").ifBlank { "Local Demo Sandbox" }
                        Text(
                            text = identityLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    val badgeLabel = when {
                        uiState.isGuest -> "Guest"
                        activeUser.authProvider == "both" -> "Email + Wallet"
                        activeUser.authProvider == "wallet" -> "Wallet"
                        else -> "Email"
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (uiState.isAuthenticated) {
                            MaterialTheme.semantic.successContainer
                        } else {
                            MaterialTheme.semantic.sandboxContainer
                        },
                        contentColor = if (uiState.isAuthenticated) {
                            MaterialTheme.semantic.onSuccessContainer
                        } else {
                            MaterialTheme.semantic.onSandboxContainer
                        },
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                if (uiState.isGuest) {
                    Text(
                        text = "Sign in or create a free SolVelt account to back up your personal & merchant details across sessions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SeekerConnectButton(
                        onClick = onSignInWallet,
                        variant = SeekerConnectButtonVariant.SIGN_IN,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!detectedWalletName.isNullOrBlank() && detectedWalletName != "Seeker Wallet") {
                        Text(
                            text = "✓ $detectedWalletName detected — tapping opens $detectedWalletName via Mobile Wallet Adapter.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onOpenAuth(AuthEntryMode.SIGN_UP) },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Create Account")
                        }
                        OutlinedButton(
                            onClick = { onOpenAuth(AuthEntryMode.SIGN_IN) },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Sign In")
                        }
                    }
                } else {
                    if (activeUser.walletAddress.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onLinkWallet,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Link Solana Wallet (Seeker SIWS)")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRefreshProfile,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Sync Profile")
                        }
                        OutlinedButton(
                            onClick = { showSignOutDialog = true },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = "Sign Out",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        // 2. Personal User Profile Card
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
                    text = "Personal User Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                UserDetailsFormFields(
                    draft = uiState.userDraft,
                    enabled = !uiState.isBusy,
                    showRoleSelector = true,
                    onDraftChange = onUserDraftChange,
                )
                Button(
                    onClick = onSaveUserProfile,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text(
                        text = "Save Personal Details",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 3. Merchant Business Profile & Invoice/Receipt Registration Card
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
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Merchant Business Profile",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Displayed on invoices, checkout & exported PNG receipts",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (activeMerchant.hasBusinessDetails) {
                            MaterialTheme.semantic.successContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (activeMerchant.hasBusinessDetails) {
                            MaterialTheme.semantic.onSuccessContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        Text(
                            text = if (activeMerchant.hasBusinessDetails) "Registered" else "Not Set",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                MerchantDetailsFormFields(
                    draft = uiState.merchantDraft,
                    enabled = !uiState.isBusy,
                    connectedWalletPubkey = connectedWalletPubkey,
                    onDraftChange = onMerchantDraftChange,
                    onPickLogoUri = onPickLogoUri,
                    onRemoveLogo = onRemoveLogo,
                    onUseConnectedWallet = onUseConnectedWallet,
                )

                MerchantLiveReceiptPreview(draft = uiState.merchantDraft)

                Button(
                    onClick = onSaveMerchantProfile,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Text(
                        text = if (activeMerchant.hasBusinessDetails) {
                            "Update Business Details"
                        } else {
                            "Register Business Profile"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 4. Security & App Settings Card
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
                    text = "Security & App Settings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Solana Network", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = if (cluster == ClusterConfig.DEVNET) "Devnet Sandbox active" else "Mainnet-Beta live",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ClusterMenuPill(selected = cluster, onSelect = onSelectCluster)
                }

                if (uiState.isAuthenticated) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (activeUser.hasPassword) "Password Credentials" else "Add Email & Password Login",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        TextButton(
                            onClick = { showPasswordEditor = !showPasswordEditor },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(if (showPasswordEditor) "Close" else "Configure")
                        }
                    }

                    if (showPasswordEditor) {
                        if (activeUser.hasPassword) {
                            OutlinedTextField(
                                value = currentPasswordInput,
                                onValueChange = { currentPasswordInput = it },
                                label = { Text("Current Password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else if (activeUser.email.isNullOrBlank()) {
                            OutlinedTextField(
                                value = passwordEmailInput,
                                onValueChange = { passwordEmailInput = it },
                                label = { Text("Email Address") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        OutlinedTextField(
                            value = newPasswordInput,
                            onValueChange = { newPasswordInput = it },
                            label = { Text("New Password (8+ chars)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onChangePassword(
                                    currentPasswordInput.takeIf { activeUser.hasPassword },
                                    newPasswordInput,
                                    passwordEmailInput.takeIf { !activeUser.hasPassword && activeUser.email.isNullOrBlank() },
                                ) {
                                    currentPasswordInput = ""
                                    newPasswordInput = ""
                                    showPasswordEditor = false
                                }
                            },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Save Password")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                OutlinedButton(
                    onClick = onRestartOnboarding,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Re-run Onboarding Wizard")
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "SolVelt v${BuildConfig.VERSION_NAME} · Proxy: ${BuildConfig.SOLVELT_PROXY_URL.removePrefix("https://")}",
                    style = SolVeltTextStyles.Address,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Seeker OS Quick-Launch",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Pin TapSettle POS & LensRug X-Ray to Android Quick Settings, or long-press the SolVelt icon for 1-tap launcher shortcuts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            SolVeltQuickTileHelper.requestAddTile(
                                context = context,
                                serviceClass = TapSettlePosTileService::class.java,
                                label = context.getString(R.string.tile_pos_label),
                                iconRes = R.drawable.ic_tile_pos,
                            )
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Add POS Tile", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            SolVeltQuickTileHelper.requestAddTile(
                                context = context,
                                serviceClass = LensRugXrayTileService::class.java,
                                label = context.getString(R.string.tile_xray_label),
                                iconRes = R.drawable.ic_tile_xray,
                            )
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Add X-Ray Tile", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (cluster == ClusterConfig.DEVNET || testTx != TestTxState.Idle) {
            DeveloperDiagnosticsCard(
                cluster = cluster,
                walletConnected = walletConnected,
                testTx = testTx,
                onRun = onTestSignAndBroadcast,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeveloperDiagnosticsCard(
    cluster: ClusterConfig,
    walletConnected: Boolean,
    testTx: TestTxState,
    onRun: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val showBody = expanded || testTx != TestTxState.Idle
    val canRun = cluster == ClusterConfig.DEVNET &&
        walletConnected &&
        testTx !is TestTxState.Working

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Developer Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Wallet spine check (Devnet 0.0001 SOL)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { expanded = !expanded },
                    enabled = testTx == TestTxState.Idle,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(if (showBody) "Hide" else "Show")
                }
            }

            if (showBody) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    "Sends 0.0001 SOL from your wallet to itself on Devnet, signed with signTransactions and broadcast by the app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onRun,
                    shapes = ButtonDefaults.shapes(),
                    enabled = canRun,
                ) {
                    Text("Test Devnet Sign & Broadcast")
                }
                if (cluster != ClusterConfig.DEVNET) {
                    Text(
                        "Switch to Devnet Sandbox to run this test.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                when (testTx) {
                    TestTxState.Idle -> Unit
                    is TestTxState.Working -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(24.dp))
                        Text(testTx.step, style = MaterialTheme.typography.bodySmall)
                    }
                    is TestTxState.Failure -> Text(
                        testTx.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    is TestTxState.Success -> {
                        Text(
                            "Submitted. Signature:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.semantic.success,
                        )
                        Text(
                            text = testTx.signature,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                            style = SolVeltTextStyles.Address,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { uriHandler.openUri(testTx.explorerUrl) },
                        )
                    }
                }
            }
        }
    }
}
