package com.solvelt.app.feature.account

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectButtonVariant
import com.solvelt.app.ui.theme.semantic

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AuthOnboardingScreen(
    uiState: AccountUiState,
    connectedWalletPubkey: String?,
    detectedWalletName: String? = null,
    onSelectAuthMode: (AuthEntryMode) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onSignUpFullNameChange: (String) -> Unit,
    onSignInEmail: () -> Unit,
    onSignUpEmail: () -> Unit,
    onSignInWallet: () -> Unit,
    onContinueAsGuest: () -> Unit,
    onDismissAuthOverlay: () -> Unit,
    onSelectOnboardingRole: (AccountRole) -> Unit,
    onProceedFromRoleSelection: () -> Unit,
    onGoBackOnboardingStep: () -> Unit,
    onCancelOnboardingOverride: () -> Unit,
    onUserDraftChange: ((UserDraft) -> UserDraft) -> Unit,
    onSaveUserOnboarding: () -> Unit,
    onMerchantDraftChange: ((MerchantDraft) -> MerchantDraft) -> Unit,
    onPickLogoUri: (Uri) -> Unit,
    onRemoveLogo: () -> Unit,
    onUseConnectedWallet: () -> Unit,
    onSaveMerchantOnboarding: () -> Unit,
    onSkipMerchantOnboarding: () -> Unit,
    onClearMessages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (uiState.showAuthGate) {
                AuthGateContent(
                    uiState = uiState,
                    detectedWalletName = detectedWalletName,
                    onSelectAuthMode = onSelectAuthMode,
                    onEmailChange = onEmailChange,
                    onPasswordChange = onPasswordChange,
                    onConfirmPasswordChange = onConfirmPasswordChange,
                    onSignUpFullNameChange = onSignUpFullNameChange,
                    onSignInEmail = onSignInEmail,
                    onSignUpEmail = onSignUpEmail,
                    onSignInWallet = onSignInWallet,
                    onContinueAsGuest = onContinueAsGuest,
                    onDismissAuthOverlay = onDismissAuthOverlay,
                    onClearMessages = onClearMessages,
                )
            } else {
                OnboardingWizardContent(
                    uiState = uiState,
                    connectedWalletPubkey = connectedWalletPubkey,
                    onSelectOnboardingRole = onSelectOnboardingRole,
                    onProceedFromRoleSelection = onProceedFromRoleSelection,
                    onGoBackOnboardingStep = onGoBackOnboardingStep,
                    onCancelOnboardingOverride = onCancelOnboardingOverride,
                    onUserDraftChange = onUserDraftChange,
                    onSaveUserOnboarding = onSaveUserOnboarding,
                    onMerchantDraftChange = onMerchantDraftChange,
                    onPickLogoUri = onPickLogoUri,
                    onRemoveLogo = onRemoveLogo,
                    onUseConnectedWallet = onUseConnectedWallet,
                    onSaveMerchantOnboarding = onSaveMerchantOnboarding,
                    onSkipMerchantOnboarding = onSkipMerchantOnboarding,
                    onClearMessages = onClearMessages,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AuthGateContent(
    uiState: AccountUiState,
    detectedWalletName: String?,
    onSelectAuthMode: (AuthEntryMode) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onSignUpFullNameChange: (String) -> Unit,
    onSignInEmail: () -> Unit,
    onSignUpEmail: () -> Unit,
    onSignInWallet: () -> Unit,
    onContinueAsGuest: () -> Unit,
    onDismissAuthOverlay: () -> Unit,
    onClearMessages: () -> Unit,
) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    if (uiState.canDismissAuthGate) {
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onDismissAuthOverlay) {
                Text("← Back to App")
            }
        }
    }

    // Hero Brand Lockup
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandDiamondMark(modifier = Modifier.size(44.dp))
        Text(
            text = "SolVelt",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        )
        Text(
            text = "Verified Solana POS Settlements, Branded Receipts & RWA Trust",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }

    if (uiState.errorMessage != null) {
        AccountAlertBanner(
            message = uiState.errorMessage,
            isError = true,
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
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
                Text(uiState.busyLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    // Primary Wallet Sign-In (SIWS via Seeker Connect / MWA — works with Seeker, Phantom, Solflare, Backpack)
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
            Text(
                text = "One-Tap Solana Sign-In",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = if (!detectedWalletName.isNullOrBlank()) {
                    "Sign in cryptographically with $detectedWalletName (or any Seeker / MWA wallet) to sync your user & merchant profile."
                } else {
                    "Sign in cryptographically with your Seeker, Phantom, Solflare, or MWA wallet to sync your user & merchant profile."
                },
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
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "OR EMAIL & PASSWORD",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }

    // Email + Password Card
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
            // Segmented Auth Mode Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AuthEntryMode.entries.forEach { mode ->
                        val selected = uiState.authMode == mode
                        Surface(
                            onClick = { onSelectAuthMode(mode) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            if (uiState.authMode == AuthEntryMode.SIGN_UP) {
                OutlinedTextField(
                    value = uiState.signUpFullNameInput,
                    onValueChange = onSignUpFullNameChange,
                    enabled = !uiState.isBusy,
                    label = { Text("Full Name") },
                    placeholder = { Text("Adaeze Okafor") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = uiState.emailInput,
                onValueChange = onEmailChange,
                enabled = !uiState.isBusy,
                label = { Text("Email Address") },
                placeholder = { Text("merchant@solvelt.app") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = uiState.passwordInput,
                onValueChange = onPasswordChange,
                enabled = !uiState.isBusy,
                label = { Text("Password") },
                placeholder = { Text(if (uiState.authMode == AuthEntryMode.SIGN_UP) "At least 8 characters" else "Enter password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (uiState.authMode == AuthEntryMode.SIGN_UP) ImeAction.Next else ImeAction.Done,
                ),
                trailingIcon = {
                    TextButton(onClick = { passwordVisible = !passwordVisible }) {
                        Text(if (passwordVisible) "Hide" else "Show", style = MaterialTheme.typography.labelSmall)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (uiState.authMode == AuthEntryMode.SIGN_UP) {
                OutlinedTextField(
                    value = uiState.confirmPasswordInput,
                    onValueChange = onConfirmPasswordChange,
                    enabled = !uiState.isBusy,
                    label = { Text("Confirm Password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Button(
                onClick = {
                    if (uiState.authMode == AuthEntryMode.SIGN_UP) onSignUpEmail() else onSignInEmail()
                },
                enabled = !uiState.isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = if (uiState.authMode == AuthEntryMode.SIGN_UP) "Create Account & Onboard" else "Sign In",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    // Track 5 Non-Blocking Guest / Sandbox Bypass
    if (!uiState.canDismissAuthGate) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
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
                    text = "Evaluating or Demoing on Devnet?",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Jump straight into TapSettle POS, LensRug, and Pulse without creating an account. You can sign in or register your business anytime from Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onContinueAsGuest,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Continue as Guest / Demo Sandbox →",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingWizardContent(
    uiState: AccountUiState,
    connectedWalletPubkey: String?,
    onSelectOnboardingRole: (AccountRole) -> Unit,
    onProceedFromRoleSelection: () -> Unit,
    onGoBackOnboardingStep: () -> Unit,
    onCancelOnboardingOverride: () -> Unit,
    onUserDraftChange: ((UserDraft) -> UserDraft) -> Unit,
    onSaveUserOnboarding: () -> Unit,
    onMerchantDraftChange: ((MerchantDraft) -> MerchantDraft) -> Unit,
    onPickLogoUri: (Uri) -> Unit,
    onRemoveLogo: () -> Unit,
    onUseConnectedWallet: () -> Unit,
    onSaveMerchantOnboarding: () -> Unit,
    onSkipMerchantOnboarding: () -> Unit,
    onClearMessages: () -> Unit,
) {
    val totalSteps = if (uiState.selectedOnboardingRole == AccountRole.PERSONAL) 2 else 3
    val currentStepNum = when (uiState.onboardingStep) {
        OnboardingStep.ROLE_SELECTION -> 1
        OnboardingStep.USER_PROFILE -> 2
        OnboardingStep.MERCHANT_REGISTRATION -> 3
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (uiState.onboardingStep != OnboardingStep.ROLE_SELECTION) {
            TextButton(
                onClick = onGoBackOnboardingStep,
                enabled = !uiState.isBusy,
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                Text("← Back")
            }
        } else if (uiState.onboardingOverrideOpen) {
            TextButton(
                onClick = onCancelOnboardingOverride,
                enabled = !uiState.isBusy,
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                Text("Cancel")
            }
        } else {
            Spacer(Modifier.width(1.dp))
        }

        Text(
            text = "Step $currentStepNum of $totalSteps",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
    }

    LinearProgressIndicator(
        progress = { currentStepNum.toFloat() / totalSteps.toFloat() },
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp),
    )

    if (uiState.errorMessage != null) {
        AccountAlertBanner(
            message = uiState.errorMessage,
            isError = true,
            onDismiss = onClearMessages,
        )
    }

    if (uiState.isBusy && uiState.busyLabel != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LoadingIndicator(modifier = Modifier.size(18.dp))
            Text(uiState.busyLabel, style = MaterialTheme.typography.bodySmall)
        }
    }

    AnimatedContent(
        targetState = uiState.onboardingStep,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "onboardingStep",
    ) { step ->
        when (step) {
            OnboardingStep.ROLE_SELECTION -> {
                val isMerchantSelected = uiState.selectedOnboardingRole != AccountRole.PERSONAL
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "How will you use SolVelt?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Start as a Personal User to pay & scan right away, or unlock a Merchant Account to collect USDC/SOL via TapSettle POS.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OnboardingSelectionCard(
                        title = "Personal User (Pay & Explore)",
                        badgeText = "PAYER",
                        subtitle = "Pay merchants in USDC or SOL, inspect tokens with LensRug, and track your Pulse portfolio without POS terminal clutter.",
                        selected = !isMerchantSelected,
                        enabled = !uiState.isBusy,
                        onClick = { onSelectOnboardingRole(AccountRole.PERSONAL) },
                    )

                    OnboardingSelectionCard(
                        title = "Merchant Account (Collect Payments)",
                        badgeText = "POS",
                        subtitle = "Unlock TapSettle POS to charge customers, issue invoices & verified PNG receipts, and choose Commercial or Personal tier.",
                        selected = isMerchantSelected,
                        enabled = !uiState.isBusy,
                        onClick = { onSelectOnboardingRole(AccountRole.BOTH) },
                    )

                    Button(
                        onClick = onProceedFromRoleSelection,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text(
                            text = if (isMerchantSelected) {
                                "Continue to Profile & Merchant Setup →"
                            } else {
                                "Continue as Personal User →"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            OnboardingStep.USER_PROFILE -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Your Personal Profile",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Set your name, handle, and preferred local currency. You can update these anytime in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            UserDetailsFormFields(
                                draft = uiState.userDraft,
                                enabled = !uiState.isBusy,
                                showRoleSelector = false,
                                onDraftChange = onUserDraftChange,
                            )
                        }
                    }

                    Button(
                        onClick = onSaveUserOnboarding,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text(
                            text = if (uiState.selectedOnboardingRole == AccountRole.PERSONAL) {
                                "Finish Setup →"
                            } else {
                                "Save & Choose Merchant Tier →"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            OnboardingStep.MERCHANT_REGISTRATION -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Set Up Merchant Account",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Choose Commercial or Personal Merchant mode. These details power your TapSettle POS invoices, buyer checkout sheets, and 1080×1350 PNG receipts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Text(
                        text = "Merchant Tier",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    MerchantTier.entries.forEach { tier ->
                        OnboardingSelectionCard(
                            title = tier.title,
                            badgeText = if (tier == MerchantTier.COMMERCIAL) "BUSINESS" else "SOLO",
                            subtitle = tier.subtitle,
                            selected = uiState.merchantDraft.merchantTier == tier,
                            enabled = !uiState.isBusy,
                            onClick = { onMerchantDraftChange { it.copy(merchantTier = tier) } },
                        )
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            MerchantDetailsFormFields(
                                draft = uiState.merchantDraft,
                                enabled = !uiState.isBusy,
                                connectedWalletPubkey = connectedWalletPubkey,
                                onDraftChange = onMerchantDraftChange,
                                onPickLogoUri = onPickLogoUri,
                                onRemoveLogo = onRemoveLogo,
                                onUseConnectedWallet = onUseConnectedWallet,
                            )
                        }
                    }

                    MerchantLiveReceiptPreview(draft = uiState.merchantDraft)

                    Button(
                        onClick = onSaveMerchantOnboarding,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text(
                            text = "Complete Merchant Registration",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (uiState.onboardingOverrideOpen) {
                            TextButton(
                                onClick = onCancelOnboardingOverride,
                                enabled = !uiState.isBusy,
                            ) {
                                Text("Cancel")
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        TextButton(
                            onClick = onSkipMerchantOnboarding,
                            enabled = !uiState.isBusy,
                        ) {
                            Text("Skip for Now (Set up later in Settings)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingSelectionCard(
    title: String,
    badgeText: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = subtitle,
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
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AccountAlertBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val container = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.semantic.successContainer
    val content = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.semantic.onSuccessContainer
    val border = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.55f) else MaterialTheme.semantic.success.copy(alpha = 0.55f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, border),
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

@Composable
private fun BrandDiamondMark(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            moveTo(w * 0.5f, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w * 0.5f, h)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(path = outer, brush = Brush.linearGradient(listOf(primary, tertiary)))
        val inner = Path().apply {
            moveTo(w * 0.5f, h * 0.24f)
            lineTo(w * 0.72f, h * 0.5f)
            lineTo(w * 0.5f, h * 0.76f)
            lineTo(w * 0.28f, h * 0.5f)
            close()
        }
        drawPath(path = inner, color = Color.White.copy(alpha = 0.24f))
    }
}
