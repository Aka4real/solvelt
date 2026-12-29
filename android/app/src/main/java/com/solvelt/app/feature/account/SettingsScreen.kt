package com.solvelt.app.feature.account

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.system.LensRugXrayTileService
import com.solvelt.app.core.system.SolVeltQuickTileHelper
import com.solvelt.app.core.system.TapSettlePosTileService
import com.solvelt.app.ui.components.ClusterMenuPill
import com.solvelt.app.ui.theme.SolVeltSpacing
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.semantic

object SettingsSectionKeys {
    const val WALLETS = "wallets"
    const val PERSONAL = "personal"
    const val MERCHANT = "merchant"
    const val SECURITY = "security"
    const val BILLING = "billing"
    const val NOTIFICATIONS = "notifications"
    const val SYSTEM = "system"
}

private val SLIPPAGE_PRESETS_BPS = listOf(50, 100, 150)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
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
    onStartMerchantCreation: (MerchantTier) -> Unit = {},
    onAddManualWallet: (cluster: ClusterConfig, address: String, label: String, setActive: Boolean) -> Unit = { _, _, _, _ -> },
    onConnectAndAddWallet: (cluster: ClusterConfig, label: String) -> Unit = { _, _ -> },
    onSelectSpendWallet: (walletId: String) -> Unit = {},
    onRemoveSavedWallet: (walletId: String) -> Unit = {},
    onUpdatePreferences: ((AccountPreferences) -> AccountPreferences) -> Unit = {},
    onLoadActiveSessions: () -> Unit = {},
    onRevokeOtherSessions: () -> Unit = {},
    onTestSoundbox: () -> Unit = {},
    initialExpandedSection: String? = null,
    onConsumeExpandedSection: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeUser = uiState.activeUser
    val activeMerchant = uiState.activeMerchant
    val prefs = uiState.preferences

    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }
    var showRevokeSessionsDialog by rememberSaveable { mutableStateOf(false) }
    var showAddWalletDialog by rememberSaveable { mutableStateOf(false) }
    var walletPendingRemoval by remember { mutableStateOf<SavedWallet?>(null) }

    var showPasswordEditor by rememberSaveable { mutableStateOf(false) }
    var currentPasswordInput by rememberSaveable { mutableStateOf("") }
    var newPasswordInput by rememberSaveable { mutableStateOf("") }
    var passwordEmailInput by rememberSaveable { mutableStateOf("") }
    var selectedMerchantTierForSetup by rememberSaveable { mutableStateOf(MerchantTier.COMMERCIAL) }

    // All 7 accordions start collapsed by default.
    var walletsExpanded by rememberSaveable { mutableStateOf(false) }
    var personalExpanded by rememberSaveable { mutableStateOf(false) }
    var merchantExpanded by rememberSaveable { mutableStateOf(false) }
    var securityExpanded by rememberSaveable { mutableStateOf(false) }
    var billingExpanded by rememberSaveable { mutableStateOf(false) }
    var notificationsExpanded by rememberSaveable { mutableStateOf(false) }
    var systemExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(initialExpandedSection) {
        when (initialExpandedSection) {
            SettingsSectionKeys.WALLETS -> walletsExpanded = true
            SettingsSectionKeys.PERSONAL -> personalExpanded = true
            SettingsSectionKeys.MERCHANT -> merchantExpanded = true
            SettingsSectionKeys.SECURITY -> {
                securityExpanded = true
                if (uiState.isAuthenticated && uiState.activeSessions.isEmpty() && !uiState.sessionsLoading) {
                    onLoadActiveSessions()
                }
            }
            SettingsSectionKeys.BILLING -> billingExpanded = true
            SettingsSectionKeys.NOTIFICATIONS -> notificationsExpanded = true
            SettingsSectionKeys.SYSTEM -> systemExpanded = true
        }
        if (initialExpandedSection != null) {
            onConsumeExpandedSection()
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Sign Out of SolVelt?") },
            text = {
                Text("Your user, wallet list, and merchant business profiles remain safely stored in SolVelt Cloud for your next sign-in.")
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

    if (showRevokeSessionsDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeSessionsDialog = false },
            title = { Text("Sign Out Other Devices?") },
            text = {
                Text("Every other active SolVelt session will be revoked immediately. This device stays signed in.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRevokeSessionsDialog = false
                        onRevokeOtherSessions()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Sign Out Others")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeSessionsDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    walletPendingRemoval?.let { pending ->
        val displayTitle = pending.label.ifBlank { "${pending.address.take(4)}…${pending.address.takeLast(4)}" }
        val clusterLabel = if (pending.toClusterConfigOrNull() == ClusterConfig.DEVNET) "Devnet" else "Mainnet"
        AlertDialog(
            onDismissRequest = { walletPendingRemoval = null },
            title = { Text("Remove Saved Wallet?") },
            text = {
                Text("Remove $displayTitle from your $clusterLabel wallet list? Your on-chain funds are never affected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = pending.id
                        walletPendingRemoval = null
                        onRemoveSavedWallet(id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { walletPendingRemoval = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showAddWalletDialog) {
        AddWalletAddressDialog(
            initialCluster = cluster,
            busy = uiState.isBusy,
            onDismiss = { showAddWalletDialog = false },
            onSave = { targetCluster, address, label, setActive ->
                showAddWalletDialog = false
                onAddManualWallet(targetCluster, address, label, setActive)
            },
        )
    }

    val mainnetWallets = uiState.walletsForCluster(ClusterConfig.MAINNET)
    val devnetWallets = uiState.walletsForCluster(ClusterConfig.DEVNET)
    val totalSavedWallets = uiState.wallets.size
    val activeClusterShort = if (cluster == ClusterConfig.DEVNET) "Devnet" else "Mainnet"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(SolVeltSpacing.md),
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
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                    Text(uiState.busyLabel, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Compact Account Identity Header Card
        AccountIdentityHeaderCard(
            uiState = uiState,
            detectedWalletName = detectedWalletName,
            onOpenAuth = onOpenAuth,
            onSignInWallet = onSignInWallet,
            onLinkWallet = onLinkWallet,
            onRefreshProfile = onRefreshProfile,
            onRequestSignOut = { showSignOutDialog = true },
        )

        // 1. Wallets & Networks
        val walletsSummary = if (totalSavedWallets == 0) {
            if (connectedWalletPubkey != null) {
                "Connected ${connectedWalletPubkey.take(4)}…${connectedWalletPubkey.takeLast(4)} · $activeClusterShort"
            } else {
                "No saved wallets · $activeClusterShort active"
            }
        } else {
            val noun = if (totalSavedWallets == 1) "wallet" else "wallets"
            "$totalSavedWallets $noun · $activeClusterShort active"
        }
        SettingsAccordionSection(
            title = "Wallets & Networks",
            summary = walletsSummary,
            badgeText = activeClusterShort,
            badgeContainerColor = if (cluster == ClusterConfig.DEVNET) {
                MaterialTheme.semantic.sandboxContainer
            } else {
                MaterialTheme.semantic.successContainer
            },
            badgeContentColor = if (cluster == ClusterConfig.DEVNET) {
                MaterialTheme.semantic.onSandboxContainer
            } else {
                MaterialTheme.semantic.onSuccessContainer
            },
            expanded = walletsExpanded,
            onToggle = { walletsExpanded = !walletsExpanded },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Active Solana Network",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (cluster == ClusterConfig.DEVNET) "Devnet Sandbox active" else "Mainnet-Beta live",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ClusterMenuPill(selected = cluster, onSelect = onSelectCluster)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            ClusterWalletGroup(
                cluster = ClusterConfig.MAINNET,
                title = "Mainnet-Beta Wallets",
                isActiveCluster = cluster == ClusterConfig.MAINNET,
                wallets = mainnetWallets,
                connectedWalletPubkey = if (cluster == ClusterConfig.MAINNET) connectedWalletPubkey else null,
                onSelectWallet = onSelectSpendWallet,
                onRequestRemove = { walletPendingRemoval = it },
            )

            ClusterWalletGroup(
                cluster = ClusterConfig.DEVNET,
                title = "Devnet Sandbox Wallets",
                isActiveCluster = cluster == ClusterConfig.DEVNET,
                wallets = devnetWallets,
                connectedWalletPubkey = if (cluster == ClusterConfig.DEVNET) connectedWalletPubkey else null,
                onSelectWallet = onSelectSpendWallet,
                onRequestRemove = { walletPendingRemoval = it },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onConnectAndAddWallet(cluster, "") },
                    enabled = !uiState.isBusy,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Connect Wallet (MWA)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { showAddWalletDialog = true },
                    enabled = !uiState.isBusy,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Add Wallet Address",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 2. Personal Details
        val personalSummary = buildList {
            add(activeUser.effectiveDisplayName)
            add(activeUser.preferredCurrency.displayCode)
            if (activeUser.country.isNotBlank()) add(activeUser.country)
        }.joinToString(" · ")
        val rolePillLabel = when {
            activeUser.accountRole == AccountRole.PERSONAL && !activeMerchant.hasBusinessDetails -> "Personal"
            activeUser.accountRole == AccountRole.MERCHANT -> "Merchant"
            else -> "Dual"
        }
        SettingsAccordionSection(
            title = "Personal Details",
            summary = personalSummary,
            badgeText = rolePillLabel,
            expanded = personalExpanded,
            onToggle = { personalExpanded = !personalExpanded },
        ) {
            UserDetailsFormFields(
                draft = uiState.userDraft,
                enabled = !uiState.isBusy,
                showRoleSelector = false,
                onDraftChange = onUserDraftChange,
            )
            Button(
                onClick = onSaveUserProfile,
                enabled = !uiState.isBusy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Save Personal Details",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 3. Merchant Business Profile
        val tierShort = if (activeMerchant.merchantTier == MerchantTier.COMMERCIAL) "Commercial" else "Personal"
        val merchantSummary = if (activeMerchant.hasBusinessDetails) {
            "${activeMerchant.businessName} · $tierShort"
        } else {
            "Not registered · Create a merchant profile"
        }
        SettingsAccordionSection(
            title = "Merchant Business Profile",
            summary = merchantSummary,
            badgeText = if (activeMerchant.hasBusinessDetails) tierShort else "Not Set",
            badgeContainerColor = if (activeMerchant.hasBusinessDetails) {
                MaterialTheme.semantic.successContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeContentColor = if (activeMerchant.hasBusinessDetails) {
                MaterialTheme.semantic.onSuccessContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            expanded = merchantExpanded,
            onToggle = { merchantExpanded = !merchantExpanded },
        ) {
            if (!activeMerchant.hasBusinessDetails) {
                UnregisteredMerchantCard(
                    selectedTier = selectedMerchantTierForSetup,
                    enabled = !uiState.isBusy,
                    onSelectTier = { selectedMerchantTierForSetup = it },
                    onCreateClick = { onStartMerchantCreation(selectedMerchantTierForSetup) },
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Merchant Tier",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Text(
                                text = if (uiState.merchantDraft.merchantTier == MerchantTier.COMMERCIAL) "Commercial" else "Personal",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MerchantTier.entries.forEach { tier ->
                            FilterChip(
                                selected = uiState.merchantDraft.merchantTier == tier,
                                onClick = { onMerchantDraftChange { it.copy(merchantTier = tier) } },
                                enabled = !uiState.isBusy,
                                label = {
                                    Text(
                                        text = if (tier == MerchantTier.COMMERCIAL) "Commercial" else "Personal",
                                        style = MaterialTheme.typography.labelMedium,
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

                MerchantDetailsFormFields(
                    draft = uiState.merchantDraft,
                    enabled = !uiState.isBusy,
                    connectedWalletPubkey = connectedWalletPubkey,
                    onDraftChange = onMerchantDraftChange,
                    onPickLogoUri = onPickLogoUri,
                    onRemoveLogo = onRemoveLogo,
                    onUseConnectedWallet = onUseConnectedWallet,
                    merchantTier = uiState.merchantDraft.merchantTier,
                )

                MerchantLiveReceiptPreview(
                    draft = uiState.merchantDraft,
                    merchantTier = uiState.merchantDraft.merchantTier,
                )

                Button(
                    onClick = onSaveMerchantProfile,
                    enabled = !uiState.isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                ) {
                    Text(
                        text = "Update Business Details",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 4. Account Security
        val securitySummary = buildList {
            if (prefs.requireConfirmHighValue) add("High-value confirm ON") else add("Confirm OFF")
            if (prefs.hideBalancesByDefault) add("Balances hidden") else add("Balances visible")
        }.joinToString(" · ")
        val securityBadge = when {
            uiState.isAuthenticated && uiState.activeSessions.isNotEmpty() -> {
                val count = uiState.activeSessions.size
                "$count ${if (count == 1) "session" else "sessions"}"
            }
            uiState.isAuthenticated -> "Secured"
            else -> "Local"
        }
        SettingsAccordionSection(
            title = "Account Security",
            summary = securitySummary,
            badgeText = securityBadge,
            expanded = securityExpanded,
            onToggle = {
                val next = !securityExpanded
                securityExpanded = next
                if (next && uiState.isAuthenticated && uiState.activeSessions.isEmpty() && !uiState.sessionsLoading) {
                    onLoadActiveSessions()
                }
            },
        ) {
            if (uiState.isAuthenticated) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (activeUser.hasPassword) "Password Credentials" else "Add Email & Password Login",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (activeUser.hasPassword) "Change your account password" else "Enable backup email sign-in",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { showPasswordEditor = !showPasswordEditor },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (showPasswordEditor) "Close" else "Configure")
                    }
                }

                AnimatedVisibility(visible = showPasswordEditor) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (activeUser.hasPassword) {
                            OutlinedTextField(
                                value = currentPasswordInput,
                                onValueChange = { currentPasswordInput = it },
                                label = { Text("Current Password") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            )
                        } else if (activeUser.email.isNullOrBlank()) {
                            OutlinedTextField(
                                value = passwordEmailInput,
                                onValueChange = { passwordEmailInput = it },
                                label = { Text("Email Address") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            )
                        }
                        OutlinedTextField(
                            value = newPasswordInput,
                            onValueChange = { newPasswordInput = it },
                            label = { Text("New Password (8+ chars)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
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
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Save Password")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                // Active Sessions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Active Sessions",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(
                        onClick = onLoadActiveSessions,
                        enabled = !uiState.sessionsLoading && !uiState.isBusy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (uiState.activeSessions.isEmpty()) "Load Sessions" else "Refresh")
                    }
                }

                if (uiState.sessionsLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                        Text(
                            text = "Checking active devices…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (uiState.activeSessions.isEmpty()) {
                    Text(
                        text = "Tap Load Sessions to review signed-in devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.activeSessions.forEach { session ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (session.isCurrent) {
                                        MaterialTheme.semantic.success.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    },
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = session.deviceLabel.ifBlank { "Android Device" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            session.createdAt.take(10).takeIf { it.isNotBlank() }?.let { "Signed in $it" },
                                            session.expiresAt.take(10).takeIf { it.isNotBlank() }?.let { "Exp $it" },
                                        ).joinToString(" · ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (session.isCurrent) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.semantic.successContainer,
                                            contentColor = MaterialTheme.semantic.onSuccessContainer,
                                        ) {
                                            Text(
                                                text = "This device",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (uiState.activeSessions.any { !it.isCurrent }) {
                            OutlinedButton(
                                onClick = { showRevokeSessionsDialog = true },
                                enabled = !uiState.isBusy,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = "Sign Out Other Devices",
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "Sign in to manage password credentials and review active device sessions across SolVelt Cloud.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            SettingsSwitchRow(
                title = "Require confirmation for high-value transactions",
                subtitle = "Adds an extra review step before large swaps or payments",
                checked = prefs.requireConfirmHighValue,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(requireConfirmHighValue = checked) }
                },
            )

            SettingsSwitchRow(
                title = "Hide balances by default",
                subtitle = "Masks USD and token balances in Pulse & Pay Checkout",
                checked = prefs.hideBalancesByDefault,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(hideBalancesByDefault = checked) }
                },
            )
        }

        // 5. Billing & Settlement Preferences
        val billingSummary = "${prefs.defaultCurrency.displayCode} · ${prefs.defaultSlippageBps} bps · ${
            if (prefs.autoWatchPayments) "Auto-watch ON" else "Auto-watch OFF"
        }"
        SettingsAccordionSection(
            title = "Billing & Settlement Preferences",
            summary = billingSummary,
            badgeText = prefs.defaultCurrency.displayCode,
            expanded = billingExpanded,
            onToggle = { billingExpanded = !billingExpanded },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Default Display Currency",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FiatCurrency.entries.forEach { currency ->
                        FilterChip(
                            selected = prefs.defaultCurrency == currency,
                            onClick = { onUpdatePreferences { it.copy(defaultCurrency = currency) } },
                            enabled = !uiState.isBusy,
                            label = {
                                Text(
                                    text = "${currency.symbol} ${currency.displayCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (prefs.defaultCurrency == currency) FontWeight.Bold else FontWeight.Medium,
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

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Default Swap Slippage Tolerance",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SLIPPAGE_PRESETS_BPS.forEach { bps ->
                        val pctLabel = when (bps) {
                            50 -> "0.5% (50 bps)"
                            100 -> "1.0% (100 bps)"
                            else -> "1.5% (150 bps)"
                        }
                        FilterChip(
                            selected = prefs.defaultSlippageBps == bps,
                            onClick = { onUpdatePreferences { it.copy(defaultSlippageBps = bps) } },
                            enabled = !uiState.isBusy,
                            label = {
                                Text(
                                    text = pctLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (prefs.defaultSlippageBps == bps) FontWeight.Bold else FontWeight.Medium,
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            SettingsSwitchRow(
                title = "Auto-watch incoming merchant payments",
                subtitle = "Automatically polls on-chain settlement on active POS invoices",
                checked = prefs.autoWatchPayments,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(autoWatchPayments = checked) }
                },
            )

            SettingsSwitchRow(
                title = "Sync verified receipts to Cloud",
                subtitle = "Back up confirmed TapSettle receipts across devices",
                checked = prefs.cloudReceiptsEnabled,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(cloudReceiptsEnabled = checked) }
                },
            )
        }

        // 6. Notifications & Soundbox Triggers
        val enabledAlertCount = listOf(
            prefs.notifyPaymentConfirmed,
            prefs.notifyFraudAlerts,
            prefs.notifyWatchlistMovers,
            prefs.notifySecurityAlerts,
        ).count { it }
        val notifSummary = "Soundbox ${if (prefs.soundboxEnabled) "ON" else "OFF"} · $enabledAlertCount/4 alerts"
        SettingsAccordionSection(
            title = "Notifications & Soundbox Triggers",
            summary = notifSummary,
            badgeText = if (prefs.soundboxEnabled) "Soundbox ON" else "Muted",
            badgeContainerColor = if (prefs.soundboxEnabled) {
                MaterialTheme.semantic.successContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeContentColor = if (prefs.soundboxEnabled) {
                MaterialTheme.semantic.onSuccessContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            expanded = notificationsExpanded,
            onToggle = { notificationsExpanded = !notificationsExpanded },
        ) {
            SettingsSwitchRow(
                title = "Counter Soundbox voice alerts",
                subtitle = "Announces verified USDC payments aloud at checkout",
                checked = prefs.soundboxEnabled,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(soundboxEnabled = checked) }
                },
            )
            OutlinedButton(
                onClick = onTestSoundbox,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text("Test Chime", fontWeight = FontWeight.SemiBold)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            SettingsSwitchRow(
                title = "Payment Confirmed alerts",
                subtitle = "Notify when on-chain settlement delta matches invoice target",
                checked = prefs.notifyPaymentConfirmed,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(notifyPaymentConfirmed = checked) }
                },
            )
            SettingsSwitchRow(
                title = "Underpaid / Fraud warning alerts",
                subtitle = "Flag short payments, spoofed mints, or unverified senders",
                checked = prefs.notifyFraudAlerts,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(notifyFraudAlerts = checked) }
                },
            )
            SettingsSwitchRow(
                title = "Watchlist & Top Mover alerts",
                subtitle = "Surface large 24h swings on saved LensRug & Pulse tokens",
                checked = prefs.notifyWatchlistMovers,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(notifyWatchlistMovers = checked) }
                },
            )
            SettingsSwitchRow(
                title = "Security & login alerts",
                subtitle = "Notify on new sign-ins, password changes, or wallet links",
                checked = prefs.notifySecurityAlerts,
                enabled = !uiState.isBusy,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(notifySecurityAlerts = checked) }
                },
            )
        }

        // 7. System & Quick-Launch
        SettingsAccordionSection(
            title = "System & Quick-Launch",
            summary = "v${BuildConfig.VERSION_NAME} · Quick tiles, onboarding & diagnostics",
            expanded = systemExpanded,
            onToggle = { systemExpanded = !systemExpanded },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Seeker OS Quick Settings Tiles",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Pin TapSettle POS & LensRug X-Ray to Android Quick Settings, or long-press the SolVelt icon for 1-tap shortcuts.",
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
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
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
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Add X-Ray Tile", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            OutlinedButton(
                onClick = onRestartOnboarding,
                enabled = !uiState.isBusy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text("Re-run Onboarding Wizard", fontWeight = FontWeight.SemiBold)
            }

            DeveloperDiagnosticsSection(
                cluster = cluster,
                walletConnected = walletConnected,
                testTx = testTx,
                onRun = onTestSignAndBroadcast,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Text(
                text = "SolVelt v${BuildConfig.VERSION_NAME} · Proxy: ${BuildConfig.SOLVELT_PROXY_URL.removePrefix("https://")}",
                style = SolVeltTextStyles.Address,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsAccordionSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    badgeText: String? = null,
    badgeContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    badgeContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "accordionChevron_$title",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(motion.defaultSpatialSpec()),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = badgeContainerColor,
                        contentColor = badgeContentColor,
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            maxLines = 1,
                        )
                    }
                }

                ChevronDownGlyph(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(motion.fastEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
                exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.defaultSpatialSpec()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    content()
                }
            }
        }
    }
}

@Composable
private fun AccountIdentityHeaderCard(
    uiState: AccountUiState,
    detectedWalletName: String?,
    onOpenAuth: (AuthEntryMode) -> Unit,
    onSignInWallet: () -> Unit,
    onLinkWallet: () -> Unit,
    onRefreshProfile: () -> Unit,
    onRequestSignOut: () -> Unit,
) {
    val activeUser = uiState.activeUser
    val activeMerchant = uiState.activeMerchant

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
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
                        if (activeUser.displayHandle.isNotBlank()) add(activeUser.displayHandle.trim())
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

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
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
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        val roleBadge = if (uiState.isMerchantAccount) {
                            if (activeMerchant.hasBusinessDetails && activeMerchant.merchantTier == MerchantTier.PERSONAL) {
                                "Personal Merchant"
                            } else {
                                "Merchant"
                            }
                        } else {
                            "Personal"
                        }
                        Text(
                            text = roleBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (uiState.isGuest) {
                Text(
                    text = "Sign in or create a free SolVelt account to back up your wallets, preferences & merchant profile across sessions.",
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onOpenAuth(AuthEntryMode.SIGN_UP) },
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Create Account")
                    }
                    OutlinedButton(
                        onClick = { onOpenAuth(AuthEntryMode.SIGN_IN) },
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Sign In")
                    }
                }
            } else {
                if (activeUser.walletAddress.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onLinkWallet,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Link Solana Wallet (Seeker SIWS)")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onRefreshProfile,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Sync Profile")
                    }
                    OutlinedButton(
                        onClick = onRequestSignOut,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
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
}

@Composable
private fun ClusterWalletGroup(
    cluster: ClusterConfig,
    title: String,
    isActiveCluster: Boolean,
    wallets: List<SavedWallet>,
    connectedWalletPubkey: String?,
    onSelectWallet: (String) -> Unit,
    onRequestRemove: (SavedWallet) -> Unit,
) {
    val dotColor = if (cluster == ClusterConfig.DEVNET) {
        MaterialTheme.semantic.sandbox
    } else {
        MaterialTheme.semantic.success
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActiveCluster) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "${wallets.size} saved",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (wallets.isEmpty()) {
                val hint = if (!connectedWalletPubkey.isNullOrBlank()) {
                    "Active MWA session: ${connectedWalletPubkey.take(6)}…${connectedWalletPubkey.takeLast(4)} (not yet saved to list)"
                } else {
                    "No saved ${if (cluster == ClusterConfig.DEVNET) "Devnet" else "Mainnet"} wallets yet."
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            } else {
                wallets.forEachIndexed { index, saved ->
                    val shortAddr = "${saved.address.take(6)}…${saved.address.takeLast(4)}"
                    val displayLabel = saved.label.ifBlank { "Wallet ${index + 1}" }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { onSelectWallet(saved.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (saved.isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (saved.isActive) 1.5.dp else 1.dp,
                            color = if (saved.isActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                        text = displayLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (saved.isActive) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ) {
                                            Text(
                                                text = "Active",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = shortAddr,
                                    style = SolVeltTextStyles.Address,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            IconButton(
                                onClick = { onRequestRemove(saved) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .semantics { contentDescription = "Remove $displayLabel" },
                            ) {
                                TrashGlyph(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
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
private fun AddWalletAddressDialog(
    initialCluster: ClusterConfig,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (cluster: ClusterConfig, address: String, label: String, setActive: Boolean) -> Unit,
) {
    var selectedCluster by rememberSaveable { mutableStateOf(initialCluster.proxyCluster) }
    var addressInput by rememberSaveable { mutableStateOf("") }
    var labelInput by rememberSaveable { mutableStateOf("") }
    var setAsActive by rememberSaveable { mutableStateOf(true) }

    val clusterConfig = if (selectedCluster == ClusterConfig.DEVNET.proxyCluster) {
        ClusterConfig.DEVNET
    } else {
        ClusterConfig.MAINNET
    }
    val trimmedAddress = addressInput.trim()
    val isValidAddress = SolanaPda.isValidSolanaAddress(trimmedAddress)
    val showValidationError = trimmedAddress.isNotEmpty() && !isValidAddress

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Wallet Address") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Network Cluster",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ClusterConfig.MAINNET, ClusterConfig.DEVNET).forEach { target ->
                            FilterChip(
                                selected = clusterConfig == target,
                                onClick = { selectedCluster = target.proxyCluster },
                                label = {
                                    Text(
                                        text = if (target == ClusterConfig.DEVNET) "Devnet" else "Mainnet",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                shape = RoundedCornerShape(50),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = addressInput,
                    onValueChange = { addressInput = it.trim().take(48) },
                    label = { Text("Solana Address (Base58) *") },
                    placeholder = { Text("Enter 32–44 char pubkey") },
                    singleLine = true,
                    isError = showValidationError,
                    supportingText = if (showValidationError) {
                        { Text("Enter a valid Base58 Solana public key.") }
                    } else {
                        null
                    },
                    textStyle = SolVeltTextStyles.Address,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it.take(48) },
                    label = { Text("Label (optional)") },
                    placeholder = { Text("e.g. Daily Spend, Treasury") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { setAsActive = !setAsActive },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Set as active spend wallet",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = setAsActive,
                        onCheckedChange = { setAsActive = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(clusterConfig, trimmedAddress, labelInput.trim(), setAsActive) },
                enabled = isValidAddress && !busy,
            ) {
                Text("Save Wallet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UnregisteredMerchantCard(
    selectedTier: MerchantTier,
    enabled: Boolean,
    onSelectTier: (MerchantTier) -> Unit,
    onCreateClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Create Merchant Business Profile",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Keep Personal Checkout uncluttered until you are ready to accept payments. Choose a tier to unlock Collect POS, invoices & receipts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            MerchantTier.entries.forEach { tier ->
                val selected = selectedTier == tier
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { onSelectTier(tier) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        },
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = tier.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    contentColor = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                ) {
                                    Text(
                                        text = if (tier == MerchantTier.COMMERCIAL) "BUSINESS" else "SOLO",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = tier.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) {
                                Text(
                                    text = "✓",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onCreateClick,
                enabled = enabled,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
            ) {
                Text(
                    text = "Create Merchant Business Profile",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeveloperDiagnosticsSection(
    cluster: ClusterConfig,
    walletConnected: Boolean,
    testTx: TestTxState,
    onRun: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val canRun = cluster == ClusterConfig.DEVNET &&
        walletConnected &&
        testTx !is TestTxState.Working

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Developer Diagnostics",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Sends 0.0001 SOL to yourself on Devnet using signTransactions + app broadcast.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onRun,
                shapes = ButtonDefaults.shapes(),
                enabled = canRun,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Test Devnet Sign & Broadcast")
            }
            if (cluster != ClusterConfig.DEVNET) {
                Text(
                    text = "Switch to Devnet Sandbox to run this self-transfer check.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (!walletConnected) {
                Text(
                    text = "Connect a Devnet wallet to run this check.",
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
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(testTx.step, style = MaterialTheme.typography.bodySmall)
                }
                is TestTxState.Failure -> Text(
                    text = testTx.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                is TestTxState.Success -> {
                    Text(
                        text = "Submitted. Signature:",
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

@Composable
private fun ChevronDownGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.36f)
            lineTo(size.width * 0.50f, size.height * 0.66f)
            lineTo(size.width * 0.78f, size.height * 0.36f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun TrashGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        // Lid & handle
        drawLine(color = color, start = Offset(w * 0.18f, h * 0.28f), end = Offset(w * 0.82f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.36f, h * 0.16f), end = Offset(w * 0.64f, h * 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Body
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.26f, h * 0.32f),
            size = Size(w * 0.48f, h * 0.54f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = stroke,
        )
        // Inner lines
        drawLine(color = color, start = Offset(w * 0.42f, h * 0.44f), end = Offset(w * 0.42f, h * 0.74f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.58f, h * 0.44f), end = Offset(w * 0.58f, h * 0.74f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
    }
}
