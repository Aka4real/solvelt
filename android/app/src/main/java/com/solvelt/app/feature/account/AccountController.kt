package com.solvelt.app.feature.account

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignInPayload
import kotlin.math.roundToInt
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.AccountPreferencesDto
import com.solvelt.app.core.network.AddUserWalletRequestDto
import com.solvelt.app.core.network.ChangePasswordRequestDto
import com.solvelt.app.core.network.EmailSignInRequestDto
import com.solvelt.app.core.network.EmailSignUpRequestDto
import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.MerchantProfileDto
import com.solvelt.app.core.network.SolVeltApiClient
import com.solvelt.app.core.network.SolVeltApiException
import com.solvelt.app.core.network.UpdateMerchantProfileRequestDto
import com.solvelt.app.core.network.UpdateUserProfileRequestDto
import com.solvelt.app.core.network.UserProfileDto
import com.solvelt.app.core.network.UserWalletDto
import com.solvelt.app.core.network.WalletVerifyRequestDto
import com.solvelt.app.core.solana.SolanaPda
import com.solvelt.app.core.wallet.SolVeltWalletManager
import com.solvelt.app.core.wallet.WalletBusyException
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.tapsettle.TapSettleUri
import java.util.Base64
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope

class AccountController(
    private val wallet: SolVeltWalletManager,
    private val api: SolVeltApiClient,
    private val scope: CoroutineScope,
    private val appContext: Context,
    private val store: AccountSessionStore = AccountSessionStore(appContext),
) {
    private val _state = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    @Volatile
    private var pendingWalletLabels: Map<ClusterConfig, String> = emptyMap()

    init {
        wallet.onWalletAuthorized = { authorizedCluster, address ->
            handleWalletAuthorized(authorizedCluster, address)
        }
        restorePersistedSession()
    }

    private fun restorePersistedSession() {
        val snapshot = store.loadSnapshot() ?: return
        when (snapshot.mode) {
            AccountSessionStore.MODE_AUTHENTICATED -> {
                if (snapshot.token.isBlank()) {
                    store.clear()
                    return
                }
                val session = AuthSessionState.Authenticated(
                    token = snapshot.token,
                    expiresAt = snapshot.expiresAt,
                    user = snapshot.user,
                    merchant = snapshot.merchant,
                )
                _state.value = AccountUiState(
                    session = session,
                    selectedOnboardingRole = snapshot.user.accountRole,
                    userDraft = snapshot.user.toDraft(),
                    merchantDraft = snapshot.merchant.toDraft(),
                    onboardingStep = initialOnboardingStep(snapshot.user),
                    wallets = snapshot.wallets,
                    preferences = snapshot.preferences,
                )
                wallet.syncPersistedWallets(snapshot.wallets)
                scope.launch { refreshProfileInternal(silent = true) }
            }
            AccountSessionStore.MODE_GUEST -> {
                val session = AuthSessionState.Guest(
                    user = snapshot.user.copy(onboardingCompleted = true),
                    merchant = snapshot.merchant,
                )
                _state.value = AccountUiState(
                    session = session,
                    selectedOnboardingRole = session.user.accountRole,
                    userDraft = session.user.toDraft(),
                    merchantDraft = session.merchant.toDraft(),
                    wallets = snapshot.wallets,
                    preferences = snapshot.preferences,
                )
                wallet.syncPersistedWallets(snapshot.wallets)
            }
        }
    }

    fun selectAuthMode(mode: AuthEntryMode) {
        _state.update { it.copy(authMode = mode, errorMessage = null, statusMessage = null) }
    }

    fun updateEmailInput(value: String) {
        _state.update { it.copy(emailInput = value, errorMessage = null) }
    }

    fun updatePasswordInput(value: String) {
        _state.update { it.copy(passwordInput = value, errorMessage = null) }
    }

    fun updateConfirmPasswordInput(value: String) {
        _state.update { it.copy(confirmPasswordInput = value, errorMessage = null) }
    }

    fun updateSignUpFullNameInput(value: String) {
        _state.update { it.copy(signUpFullNameInput = value, errorMessage = null) }
    }

    fun clearMessages() {
        _state.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun continueAsGuest() {
        val current = _state.value
        val existingGuest = current.session as? AuthSessionState.Guest
        val guestUser = existingGuest?.user ?: UserProfile(
            id = "guest",
            authProvider = "guest",
            accountRole = AccountRole.PERSONAL,
            country = "Nigeria",
            preferredCurrency = FiatCurrency.NGN,
            onboardingCompleted = true,
        )
        val guestMerchant = existingGuest?.merchant ?: MerchantProfile()
        val guestWallets = current.wallets
        val guestPrefs = current.preferences
        store.saveGuest(guestUser, guestMerchant, guestWallets, guestPrefs)
        wallet.syncPersistedWallets(guestWallets)
        _state.update {
            it.copy(
                session = AuthSessionState.Guest(guestUser, guestMerchant),
                authModalOpen = false,
                onboardingOverrideOpen = false,
                selectedOnboardingRole = guestUser.accountRole,
                userDraft = guestUser.toDraft(),
                merchantDraft = guestMerchant.toDraft(),
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    /** Ensures deep links (`solana:`, `solvelt:`, Share Sheet) aren't blocked behind the welcome gate. */
    fun bypassAuthGateForDeepLink() {
        val current = _state.value
        if (current.session is AuthSessionState.Unauthenticated) {
            continueAsGuest()
        } else if (current.authModalOpen || current.onboardingOverrideOpen) {
            _state.update {
                it.copy(authModalOpen = false, onboardingOverrideOpen = false)
            }
        }
    }

    fun openAuthFromSettings(mode: AuthEntryMode = AuthEntryMode.SIGN_IN) {
        _state.update {
            it.copy(
                authMode = mode,
                authModalOpen = true,
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun closeAuthOverlay() {
        if (!_state.value.canDismissAuthGate) return
        _state.update { it.copy(authModalOpen = false, errorMessage = null) }
    }

    fun signUpWithEmail() {
        val snap = _state.value
        val email = snap.emailInput.trim().lowercase()
        val password = snap.passwordInput
        val confirm = snap.confirmPasswordInput
        val fullName = snap.signUpFullNameInput.trim()

        if (!isValidEmail(email)) {
            _state.update { it.copy(errorMessage = "Enter a valid email address.") }
            return
        }
        if (password.length < 8) {
            _state.update { it.copy(errorMessage = "Password must be at least 8 characters.") }
            return
        }
        if (password != confirm) {
            _state.update { it.copy(errorMessage = "Passwords do not match.") }
            return
        }

        scope.launch {
            _state.update {
                it.copy(isBusy = true, busyLabel = "Creating your SolVelt account…", errorMessage = null, statusMessage = null)
            }
            try {
                val res = api.signUpWithEmail(
                    EmailSignUpRequestDto(
                        email = email,
                        password = password,
                        fullName = fullName,
                        preferredCurrency = snap.activeUser.preferredCurrency.code,
                        country = snap.activeUser.country.ifBlank { "Nigeria" },
                    ),
                )
                applyAuthenticatedResponse(
                    token = res.token,
                    expiresAt = res.expiresAt,
                    userDto = res.user,
                    merchantDto = res.merchant,
                    walletsDto = res.wallets,
                    preferencesDto = res.preferences,
                    clearPasswords = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Sign-up failed")
                }
            }
        }
    }

    fun signInWithEmail() {
        val snap = _state.value
        val email = snap.emailInput.trim().lowercase()
        val password = snap.passwordInput

        if (!isValidEmail(email)) {
            _state.update { it.copy(errorMessage = "Enter a valid email address.") }
            return
        }
        if (password.isEmpty()) {
            _state.update { it.copy(errorMessage = "Enter your password.") }
            return
        }

        scope.launch {
            _state.update {
                it.copy(isBusy = true, busyLabel = "Signing in…", errorMessage = null, statusMessage = null)
            }
            try {
                val res = api.signInWithEmail(EmailSignInRequestDto(email = email, password = password))
                applyAuthenticatedResponse(
                    token = res.token,
                    expiresAt = res.expiresAt,
                    userDto = res.user,
                    merchantDto = res.merchant,
                    walletsDto = res.wallets,
                    preferencesDto = res.preferences,
                    clearPasswords = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Sign-in failed")
                }
            }
        }
    }

    fun signInWithSolanaWallet(host: ComponentActivity) {
        runWalletSiwsFlow(host = host, linkToCurrentSession = false)
    }

    fun linkSolanaWallet(host: ComponentActivity) {
        if (!_state.value.isAuthenticated) {
            _state.update { it.copy(errorMessage = "Sign in to link a Solana wallet to your profile.") }
            return
        }
        runWalletSiwsFlow(host = host, linkToCurrentSession = true)
    }

    private fun runWalletSiwsFlow(host: ComponentActivity, linkToCurrentSession: Boolean) {
        val bearerToken = if (linkToCurrentSession) _state.value.authToken else null
        if (linkToCurrentSession && bearerToken.isNullOrBlank()) return

        host.lifecycleScope.launch {
            _state.update {
                it.copy(
                    isBusy = true,
                    busyLabel = if (linkToCurrentSession) "Requesting wallet signature…" else "Preparing Sign-In with Seeker…",
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                val hintPubkey = (wallet.state.value as? WalletUiState.Connected)?.pubkey
                val nonceRes = api.requestWalletNonce(hintPubkey)

                // Omit chainId so account sign-in works cleanly with Phantom even when SolVelt
                // is on Devnet (backend verifies domain, nonce, and Ed25519 signature).
                val payload = SeekerSignInPayload(
                    domain = nonceRes.domain,
                    statement = nonceRes.statement,
                    uri = nonceRes.uri,
                    version = "1",
                    chainId = null,
                    nonce = nonceRes.nonce,
                    issuedAt = nonceRes.issuedAt,
                    expirationTime = nonceRes.expirationTime,
                )

                val walletLabel = wallet.installedWalletInfo.value.primaryWalletName ?: "your wallet"
                _state.update { it.copy(busyLabel = "Approve sign-in in $walletLabel…") }
                val siws = wallet.signIn(host, payload).getOrElse { err ->
                    val seekerErr = err as? SeekerConnectException
                    if (err is WalletBusyException || seekerErr?.code == SeekerConnectException.Code.CANCELLED) {
                        _state.update { it.copy(isBusy = false, busyLabel = null) }
                    } else {
                        val friendlyMsg = (wallet.state.value as? WalletUiState.Error)?.message
                            ?: err.message
                            ?: "Wallet sign-in failed"
                        _state.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                errorMessage = friendlyMsg,
                            )
                        }
                    }
                    return@launch
                }

                _state.update { it.copy(busyLabel = "Verifying wallet signature…") }
                val signedMessageBase64 = Base64.getEncoder().encodeToString(siws.signedMessage)
                val signatureBase64 = Base64.getEncoder().encodeToString(siws.signature)

                val res = api.verifyWalletSignIn(
                    request = WalletVerifyRequestDto(
                        walletAddress = siws.address,
                        nonce = nonceRes.nonce,
                        signedMessageBase64 = signedMessageBase64,
                        signatureBase64 = signatureBase64,
                        linkToCurrentSession = linkToCurrentSession,
                        cluster = wallet.cluster.value.proxyCluster,
                    ),
                    bearerToken = bearerToken,
                )

                applyAuthenticatedResponse(
                    token = res.token,
                    expiresAt = res.expiresAt,
                    userDto = res.user,
                    merchantDto = res.merchant,
                    walletsDto = res.wallets,
                    preferencesDto = res.preferences,
                    clearPasswords = true,
                    statusNote = if (linkToCurrentSession) "Solana wallet linked to your account." else null,
                )
            } catch (e: CancellationException) {
                _state.update { it.copy(isBusy = false, busyLabel = null) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = e.message ?: "Solana wallet sign-in failed",
                    )
                }
            }
        }
    }

    // ---- Onboarding Navigation & Actions ---------------------------------------------------

    fun selectOnboardingRole(role: AccountRole) {
        _state.update {
            it.copy(
                selectedOnboardingRole = role,
                userDraft = it.userDraft.copy(accountRole = role),
                errorMessage = null,
            )
        }
    }

    fun proceedFromRoleSelection() {
        _state.update {
            it.copy(
                onboardingStep = OnboardingStep.USER_PROFILE,
                errorMessage = null,
            )
        }
    }

    fun goBackOnboardingStep() {
        _state.update { current ->
            val prev = when (current.onboardingStep) {
                OnboardingStep.ROLE_SELECTION -> OnboardingStep.ROLE_SELECTION
                OnboardingStep.USER_PROFILE -> OnboardingStep.ROLE_SELECTION
                OnboardingStep.MERCHANT_REGISTRATION -> OnboardingStep.USER_PROFILE
            }
            current.copy(onboardingStep = prev, errorMessage = null)
        }
    }

    fun restartOnboarding() {
        val current = _state.value
        val activeUser = current.activeUser
        val activeMerchant = current.activeMerchant
        _state.update {
            it.copy(
                onboardingOverrideOpen = true,
                onboardingStep = OnboardingStep.ROLE_SELECTION,
                selectedOnboardingRole = activeUser.accountRole,
                userDraft = activeUser.toDraft(),
                merchantDraft = activeMerchant.toDraft(),
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun startMerchantCreation(tier: MerchantTier) {
        val current = _state.value
        val activeUser = current.activeUser
        val activeMerchant = current.activeMerchant
        val role = if (activeUser.accountRole == AccountRole.MERCHANT) {
            AccountRole.MERCHANT
        } else {
            AccountRole.BOTH
        }
        val prefilledMerchantDraft = activeMerchant.toDraft().let { m ->
            m.copy(
                merchantTier = tier,
                defaultCurrency = if (activeMerchant.isRegistered) m.defaultCurrency else activeUser.preferredCurrency,
                businessEmail = m.businessEmail.ifBlank { activeUser.email.orEmpty() },
                businessPhone = m.businessPhone.ifBlank { activeUser.phone },
                receivingWallet = m.receivingWallet.ifBlank {
                    (wallet.state.value as? WalletUiState.Connected)?.pubkey
                        ?: activeUser.walletAddress.orEmpty()
                },
            )
        }
        _state.update {
            it.copy(
                authModalOpen = false,
                onboardingOverrideOpen = true,
                onboardingStep = OnboardingStep.MERCHANT_REGISTRATION,
                selectedOnboardingRole = role,
                userDraft = activeUser.toDraft().copy(accountRole = role),
                merchantDraft = prefilledMerchantDraft,
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun cancelOnboardingOverride() {
        val activeUser = _state.value.activeUser
        val activeMerchant = _state.value.activeMerchant
        _state.update {
            it.copy(
                onboardingOverrideOpen = false,
                userDraft = activeUser.toDraft(),
                merchantDraft = activeMerchant.toDraft(),
                errorMessage = null,
            )
        }
    }

    fun updateUserDraft(transform: (UserDraft) -> UserDraft) {
        _state.update { it.copy(userDraft = transform(it.userDraft), errorMessage = null, statusMessage = null) }
    }

    fun updateMerchantDraft(transform: (MerchantDraft) -> MerchantDraft) {
        _state.update { it.copy(merchantDraft = transform(it.merchantDraft), errorMessage = null, statusMessage = null) }
    }

    fun pickMerchantLogoFromUri(uri: Uri) {
        scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Optimizing business logo…", errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                LogoImageHelper.encodeUriToLogoBase64(appContext, uri)
            }
            result.onSuccess { dataUri ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        merchantDraft = it.merchantDraft.copy(logoBase64 = dataUri),
                        statusMessage = "Logo attached — save business details to apply to invoices & receipts.",
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = err.message ?: "Failed to process selected logo image",
                    )
                }
            }
        }
    }

    fun removeMerchantLogo() {
        _state.update {
            it.copy(
                merchantDraft = it.merchantDraft.copy(logoBase64 = ""),
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun useConnectedWalletForMerchant() {
        val pubkey = (wallet.state.value as? WalletUiState.Connected)?.pubkey
            ?: _state.value.activeUser.walletAddress
        if (pubkey.isNullOrBlank()) {
            _state.update { it.copy(errorMessage = "Connect your Solana wallet first.") }
            return
        }
        _state.update {
            it.copy(
                merchantDraft = it.merchantDraft.copy(receivingWallet = pubkey),
                errorMessage = null,
            )
        }
    }

    fun saveUserOnboarding() {
        val snap = _state.value
        val draft = snap.userDraft
        if (draft.fullName.trim().length < 2) {
            _state.update { it.copy(errorMessage = "Please enter your full name (at least 2 characters).") }
            return
        }
        val trimmedEmail = draft.email.trim()
        if (trimmedEmail.isNotEmpty() && !isValidEmail(trimmedEmail)) {
            _state.update { it.copy(errorMessage = "Enter a valid email address or leave blank.") }
            return
        }

        val needsMerchantStep = snap.selectedOnboardingRole != AccountRole.PERSONAL
        val token = snap.authToken
        if (token == null) {
            // Guest onboarding path
            val updatedUser = snap.activeUser.copy(
                fullName = draft.fullName.trim(),
                displayHandle = draft.displayHandle.trim(),
                email = trimmedEmail.ifBlank { null },
                phone = draft.phone.trim(),
                country = draft.country.trim().ifBlank { "Nigeria" },
                preferredCurrency = draft.preferredCurrency,
                accountRole = snap.selectedOnboardingRole,
                onboardingCompleted = !needsMerchantStep,
            )
            store.saveGuest(updatedUser, snap.activeMerchant, snap.wallets, snap.preferences)
            _state.update {
                it.copy(
                    session = AuthSessionState.Guest(updatedUser, snap.activeMerchant),
                    onboardingStep = if (needsMerchantStep) OnboardingStep.MERCHANT_REGISTRATION else OnboardingStep.ROLE_SELECTION,
                    onboardingOverrideOpen = needsMerchantStep && it.onboardingOverrideOpen,
                    merchantDraft = it.merchantDraft.copy(
                        defaultCurrency = if (snap.activeMerchant.isRegistered) it.merchantDraft.defaultCurrency else draft.preferredCurrency,
                        businessEmail = it.merchantDraft.businessEmail.ifBlank { trimmedEmail },
                        businessPhone = it.merchantDraft.businessPhone.ifBlank { draft.phone.trim() },
                    ),
                )
            }
            return
        }

        scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Saving your profile…", errorMessage = null) }
            try {
                val res = api.updateUserProfile(
                    bearerToken = token,
                    request = UpdateUserProfileRequestDto(
                        fullName = draft.fullName.trim(),
                        displayHandle = draft.displayHandle.trim(),
                        email = trimmedEmail.ifBlank { null },
                        phone = draft.phone.trim(),
                        country = draft.country.trim().ifBlank { "Nigeria" },
                        preferredCurrency = draft.preferredCurrency.code,
                        accountRole = snap.selectedOnboardingRole.wireValue,
                        onboardingCompleted = if (needsMerchantStep) null else true,
                    ),
                )
                val user = UserProfile.fromDto(res.user)
                val merchant = MerchantProfile.fromDto(res.merchant)
                val wallets = if (res.wallets.isNotEmpty()) res.wallets.map(SavedWallet::fromDto) else snap.wallets
                val preferences = _state.value.preferences
                val currentAuth = snap.session as? AuthSessionState.Authenticated
                val expiresAt = currentAuth?.expiresAt.orEmpty()
                store.saveAuthenticated(token, expiresAt, user, merchant, wallets, preferences)
                if (res.wallets.isNotEmpty()) wallet.syncPersistedWallets(wallets)

                val prefilledMerchantDraft = merchant.toDraft().let { m ->
                    m.copy(
                        businessEmail = m.businessEmail.ifBlank { user.email.orEmpty() },
                        businessPhone = m.businessPhone.ifBlank { user.phone },
                        defaultCurrency = if (merchant.isRegistered) merchant.defaultCurrency else user.preferredCurrency,
                        receivingWallet = m.receivingWallet.ifBlank { user.walletAddress.orEmpty() },
                    )
                }

                _state.update {
                    it.copy(
                        session = AuthSessionState.Authenticated(token, expiresAt, user, merchant),
                        isBusy = false,
                        busyLabel = null,
                        userDraft = user.toDraft(),
                        merchantDraft = prefilledMerchantDraft,
                        wallets = wallets,
                        onboardingStep = if (needsMerchantStep) OnboardingStep.MERCHANT_REGISTRATION else OnboardingStep.ROLE_SELECTION,
                        onboardingOverrideOpen = if (needsMerchantStep) it.onboardingOverrideOpen else false,
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Failed to save profile")
                }
            }
        }
    }

    fun saveMerchantOnboarding() {
        persistMerchantProfile(isOnboarding = true)
    }

    fun skipMerchantOnboarding() {
        val snap = _state.value
        val token = snap.authToken
        if (token == null) {
            _state.update { it.copy(onboardingOverrideOpen = false, errorMessage = null) }
            return
        }
        scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Finishing setup…", errorMessage = null) }
            try {
                val res = api.completeOnboarding(token)
                val user = UserProfile.fromDto(res.user)
                val merchant = MerchantProfile.fromDto(res.merchant)
                val wallets = if (res.wallets.isNotEmpty()) res.wallets.map(SavedWallet::fromDto) else snap.wallets
                val preferences = _state.value.preferences
                val expiresAt = (snap.session as? AuthSessionState.Authenticated)?.expiresAt.orEmpty()
                store.saveAuthenticated(token, expiresAt, user, merchant, wallets, preferences)
                if (res.wallets.isNotEmpty()) wallet.syncPersistedWallets(wallets)
                _state.update {
                    it.copy(
                        session = AuthSessionState.Authenticated(token, expiresAt, user, merchant),
                        onboardingOverrideOpen = false,
                        isBusy = false,
                        busyLabel = null,
                        userDraft = user.toDraft(),
                        merchantDraft = merchant.toDraft(),
                        wallets = wallets,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Unable to complete setup")
                }
            }
        }
    }

    fun saveUserProfileFromSettings() {
        val snap = _state.value
        val draft = snap.userDraft
        if (draft.fullName.trim().length < 2) {
            _state.update { it.copy(errorMessage = "Full name must be at least 2 characters.") }
            return
        }
        val trimmedEmail = draft.email.trim()
        if (trimmedEmail.isNotEmpty() && !isValidEmail(trimmedEmail)) {
            _state.update { it.copy(errorMessage = "Enter a valid email address or leave blank.") }
            return
        }

        val token = snap.authToken
        if (token == null) {
            val updatedUser = snap.activeUser.copy(
                fullName = draft.fullName.trim(),
                displayHandle = draft.displayHandle.trim(),
                email = trimmedEmail.ifBlank { null },
                phone = draft.phone.trim(),
                country = draft.country.trim().ifBlank { "Nigeria" },
                preferredCurrency = draft.preferredCurrency,
                accountRole = draft.accountRole,
                onboardingCompleted = true,
            )
            store.saveGuest(updatedUser, snap.activeMerchant, snap.wallets, snap.preferences)
            _state.update {
                it.copy(
                    session = AuthSessionState.Guest(updatedUser, snap.activeMerchant),
                    userDraft = updatedUser.toDraft(),
                    statusMessage = "Personal details saved locally (Guest Sandbox).",
                    errorMessage = null,
                )
            }
            return
        }

        scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Updating personal details…", errorMessage = null, statusMessage = null) }
            try {
                val res = api.updateUserProfile(
                    bearerToken = token,
                    request = UpdateUserProfileRequestDto(
                        fullName = draft.fullName.trim(),
                        displayHandle = draft.displayHandle.trim(),
                        email = trimmedEmail.ifBlank { null },
                        phone = draft.phone.trim(),
                        country = draft.country.trim().ifBlank { "Nigeria" },
                        preferredCurrency = draft.preferredCurrency.code,
                        accountRole = draft.accountRole.wireValue,
                    ),
                )
                val user = UserProfile.fromDto(res.user)
                val merchant = MerchantProfile.fromDto(res.merchant)
                val wallets = if (res.wallets.isNotEmpty()) res.wallets.map(SavedWallet::fromDto) else snap.wallets
                val preferences = _state.value.preferences
                val expiresAt = (snap.session as? AuthSessionState.Authenticated)?.expiresAt.orEmpty()
                store.saveAuthenticated(token, expiresAt, user, merchant, wallets, preferences)
                if (res.wallets.isNotEmpty()) wallet.syncPersistedWallets(wallets)
                _state.update {
                    it.copy(
                        session = AuthSessionState.Authenticated(token, expiresAt, user, merchant),
                        isBusy = false,
                        busyLabel = null,
                        userDraft = user.toDraft(),
                        merchantDraft = merchant.toDraft(),
                        wallets = wallets,
                        statusMessage = "Personal profile updated.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Failed to update profile")
                }
            }
        }
    }

    fun saveMerchantProfileFromSettings() {
        persistMerchantProfile(isOnboarding = false)
    }

    private fun persistMerchantProfile(isOnboarding: Boolean) {
        val snap = _state.value
        val draft = snap.merchantDraft
        val businessName = draft.businessName.trim()
        if (businessName.length < 2) {
            _state.update { it.copy(errorMessage = "Business Name must be at least 2 characters.") }
            return
        }
        val businessEmail = draft.businessEmail.trim()
        if (businessEmail.isNotEmpty() && !isValidEmail(businessEmail)) {
            _state.update { it.copy(errorMessage = "Enter a valid business email address.") }
            return
        }
        val receivingWallet = draft.receivingWallet.trim()
        if (receivingWallet.isNotEmpty() && !TapSettleUri.isValidMerchantInput(receivingWallet)) {
            _state.update {
                it.copy(errorMessage = "Receiving wallet must be a valid Solana address or .skr domain.")
            }
            return
        }
        val rawPrefix = draft.invoicePrefix.trim().uppercase()
        val prefix = if (rawPrefix.isEmpty()) "SV" else rawPrefix
        if (!Regex("^[A-Z0-9]{2,6}$").matches(prefix)) {
            _state.update {
                it.copy(errorMessage = "Invoice prefix must be 2–6 letters or digits (e.g. SV, LRC).")
            }
            return
        }
        val taxPctRaw = draft.taxPercentInput.trim()
        val taxPctVal = if (taxPctRaw.isEmpty()) 0.0 else taxPctRaw.toDoubleOrNull()
        if (taxPctVal == null || !taxPctVal.isFinite() || taxPctVal < 0.0 || taxPctVal > 50.0) {
            _state.update { it.copy(errorMessage = "Tax / VAT rate must be between 0% and 50%.") }
            return
        }
        val taxRateBps = (taxPctVal * 100.0).roundToInt().coerceIn(0, 5000)

        val token = snap.authToken
        if (token == null) {
            val updatedMerchant = MerchantProfile(
                userId = "guest",
                businessName = businessName,
                businessCategory = draft.businessCategory.trim().ifBlank { "Retail" },
                businessAddress = draft.businessAddress.trim(),
                businessEmail = businessEmail,
                businessPhone = draft.businessPhone.trim(),
                taxId = draft.taxId.trim(),
                taxRateBps = taxRateBps,
                taxLabel = draft.taxLabel.trim().ifBlank { "VAT" },
                invoicePrefix = prefix,
                defaultCurrency = draft.defaultCurrency,
                receivingWallet = if (TapSettleUri.isValidSkrDomain(receivingWallet)) {
                    receivingWallet.lowercase()
                } else {
                    receivingWallet
                },
                receiptFooter = draft.receiptFooter.trim().ifBlank { "Thank you for your business!" },
                logoBase64 = draft.logoBase64,
                isRegistered = true,
                merchantTier = draft.merchantTier,
            )
            val updatedUser = snap.activeUser.copy(
                accountRole = if (snap.activeUser.accountRole == AccountRole.PERSONAL) AccountRole.BOTH else snap.activeUser.accountRole,
                onboardingCompleted = true,
            )
            store.saveGuest(updatedUser, updatedMerchant, snap.wallets, snap.preferences)
            _state.update {
                it.copy(
                    session = AuthSessionState.Guest(updatedUser, updatedMerchant),
                    onboardingOverrideOpen = false,
                    userDraft = updatedUser.toDraft(),
                    merchantDraft = updatedMerchant.toDraft(),
                    statusMessage = "Business details saved locally — active on new invoices & receipts.",
                    errorMessage = null,
                )
            }
            return
        }

        scope.launch {
            _state.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Saving merchant business profile…",
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                val res = api.updateMerchantProfile(
                    bearerToken = token,
                    request = UpdateMerchantProfileRequestDto(
                        businessName = businessName,
                        businessCategory = draft.businessCategory.trim().ifBlank { "Retail" },
                        businessAddress = draft.businessAddress.trim(),
                        businessEmail = businessEmail,
                        businessPhone = draft.businessPhone.trim(),
                        taxId = draft.taxId.trim(),
                        taxRateBps = taxRateBps,
                        taxLabel = draft.taxLabel.trim().ifBlank { "VAT" },
                        invoicePrefix = prefix,
                        defaultCurrency = draft.defaultCurrency.code,
                        receivingWallet = if (TapSettleUri.isValidSkrDomain(receivingWallet)) {
                            receivingWallet.lowercase()
                        } else {
                            receivingWallet
                        },
                        receiptFooter = draft.receiptFooter.trim().ifBlank { "Thank you for your business!" },
                        logoBase64 = draft.logoBase64,
                        isRegistered = true,
                        completeOnboarding = if (isOnboarding) true else null,
                        merchantTier = draft.merchantTier.wireValue,
                    ),
                )
                val user = UserProfile.fromDto(res.user)
                val merchant = MerchantProfile.fromDto(res.merchant)
                val wallets = if (res.wallets.isNotEmpty()) res.wallets.map(SavedWallet::fromDto) else snap.wallets
                val preferences = _state.value.preferences
                val expiresAt = (snap.session as? AuthSessionState.Authenticated)?.expiresAt.orEmpty()
                store.saveAuthenticated(token, expiresAt, user, merchant, wallets, preferences)
                if (res.wallets.isNotEmpty()) wallet.syncPersistedWallets(wallets)
                _state.update {
                    it.copy(
                        session = AuthSessionState.Authenticated(token, expiresAt, user, merchant),
                        onboardingOverrideOpen = false,
                        isBusy = false,
                        busyLabel = null,
                        userDraft = user.toDraft(),
                        merchantDraft = merchant.toDraft(),
                        wallets = wallets,
                        statusMessage = if (isOnboarding) {
                            "Merchant registration complete! Invoices & receipts now carry your branding."
                        } else {
                            "Business profile saved — updated for new invoices & receipts."
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = e.message ?: "Failed to save business details",
                    )
                }
            }
        }
    }

    // ---- Multi-Wallet Management -----------------------------------------------------------

    fun addManualWallet(
        cluster: ClusterConfig,
        address: String,
        label: String,
        setActive: Boolean = true,
    ) {
        val cleanAddress = address.trim()
        if (!SolanaPda.isValidSolanaAddress(cleanAddress)) {
            _state.update { it.copy(errorMessage = "Enter a valid Solana wallet address.") }
            return
        }
        val cleanLabel = label.trim().take(48)
        persistWalletInternal(cluster, cleanAddress, cleanLabel, setActive = setActive, showBusy = true)
    }

    fun connectAndAddWallet(
        host: ComponentActivity,
        cluster: ClusterConfig,
        label: String = "",
    ) {
        val cleanLabel = label.trim().take(48)
        host.lifecycleScope.launch {
            if (cleanLabel.isNotEmpty()) {
                pendingWalletLabels = pendingWalletLabels + (cluster to cleanLabel)
            }
            _state.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Connecting wallet on ${cluster.label}…",
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                val res = if (wallet.cluster.value != cluster) {
                    wallet.switchClusterAndConnect(host, cluster)
                } else {
                    wallet.connect(host)
                }
                res.onSuccess {
                    _state.update { it.copy(isBusy = false, busyLabel = null) }
                }.onFailure { err ->
                    val seekerErr = err as? SeekerConnectException
                    if (err is WalletBusyException || seekerErr?.code == SeekerConnectException.Code.CANCELLED) {
                        _state.update { it.copy(isBusy = false, busyLabel = null) }
                    } else {
                        val msg = (wallet.state.value as? WalletUiState.Error)?.message
                            ?: err.message
                            ?: "Wallet connection failed"
                        _state.update { it.copy(isBusy = false, busyLabel = null, errorMessage = msg) }
                    }
                }
            } finally {
                pendingWalletLabels = pendingWalletLabels - cluster
            }
        }
    }

    fun selectSpendWallet(walletId: String) {
        val snap = _state.value
        val target = snap.wallets.firstOrNull { it.id == walletId } ?: return
        val targetCluster = target.toClusterConfigOrNull() ?: return

        val optimisticWallets = snap.wallets.map { w ->
            if (w.toClusterConfigOrNull() == targetCluster) {
                w.copy(isActive = w.id == walletId)
            } else {
                w
            }
        }
        _state.update { it.copy(wallets = optimisticWallets, errorMessage = null) }
        persistCurrentSnapshot(walletsOverride = optimisticWallets)
        wallet.syncPersistedWallets(optimisticWallets)
        wallet.selectPersistedWallet(targetCluster, target.address, target.label.takeIf { it.isNotBlank() })
        if (wallet.cluster.value != targetCluster) {
            scope.launch { wallet.selectCluster(targetCluster) }
        }

        val token = snap.authToken ?: return
        scope.launch {
            try {
                val res = api.setActiveUserWallet(token, walletId)
                val updatedWallets = res.wallets.map(SavedWallet::fromDto)
                val updatedUser = res.user?.let(UserProfile::fromDto)
                val updatedMerchant = res.merchant?.let(MerchantProfile::fromDto)
                applyWalletsAndOptionalProfiles(token, updatedWallets, updatedUser, updatedMerchant)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(errorMessage = e.message ?: "Failed to switch active wallet")
                }
            }
        }
    }

    fun removeSavedWallet(walletId: String) {
        val snap = _state.value
        val target = snap.wallets.firstOrNull { it.id == walletId } ?: return
        val token = snap.authToken

        if (token == null) {
            val cluster = target.toClusterConfigOrNull()
            val remaining = snap.wallets.filterNot { it.id == walletId }
            val promoted = if (target.isActive && cluster != null) {
                val firstForCluster = remaining.firstOrNull { it.toClusterConfigOrNull() == cluster }?.id
                remaining.map { w ->
                    if (w.id == firstForCluster) w.copy(isActive = true) else w
                }
            } else {
                remaining
            }
            _state.update {
                it.copy(
                    wallets = promoted,
                    statusMessage = "Wallet removed.",
                    errorMessage = null,
                )
            }
            persistCurrentSnapshot(walletsOverride = promoted)
            wallet.syncPersistedWallets(promoted)
            return
        }

        scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Removing wallet…", errorMessage = null, statusMessage = null) }
            try {
                val res = api.deleteUserWallet(token, walletId)
                val updatedWallets = res.wallets.map(SavedWallet::fromDto)
                val updatedUser = res.user?.let(UserProfile::fromDto)
                val updatedMerchant = res.merchant?.let(MerchantProfile::fromDto)
                applyWalletsAndOptionalProfiles(
                    token = token,
                    wallets = updatedWallets,
                    user = updatedUser,
                    merchant = updatedMerchant,
                    statusMessage = "Wallet removed.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = e.message ?: "Failed to remove wallet",
                    )
                }
            }
        }
    }

    private fun handleWalletAuthorized(authorizedCluster: ClusterConfig, address: String) {
        val cleanAddress = address.trim()
        if (cleanAddress.isEmpty()) return
        val current = _state.value
        if (current.session is AuthSessionState.Unauthenticated) return

        val pendingLabel = pendingWalletLabels[authorizedCluster]
        pendingWalletLabels = pendingWalletLabels - authorizedCluster
        val existing = current.wallets.firstOrNull {
            it.toClusterConfigOrNull() == authorizedCluster && it.address == cleanAddress
        }
        val effectiveLabel = pendingLabel?.takeIf { it.isNotBlank() } ?: existing?.label.orEmpty()
        if (existing != null && existing.isActive && (pendingLabel.isNullOrBlank() || existing.label == pendingLabel)) {
            return
        }
        persistWalletInternal(
            cluster = authorizedCluster,
            address = cleanAddress,
            label = effectiveLabel,
            setActive = true,
            showBusy = false,
        )
    }

    private fun persistWalletInternal(
        cluster: ClusterConfig,
        address: String,
        label: String,
        setActive: Boolean,
        showBusy: Boolean,
    ) {
        val snap = _state.value
        val token = snap.authToken
        if (token == null) {
            val updated = upsertWalletLocally(snap.wallets, cluster, address, label, setActive)
            _state.update {
                it.copy(
                    wallets = updated,
                    statusMessage = if (showBusy) "Wallet saved locally." else it.statusMessage,
                    errorMessage = null,
                )
            }
            persistCurrentSnapshot(walletsOverride = updated)
            wallet.syncPersistedWallets(updated)
            if (setActive) {
                wallet.selectPersistedWallet(cluster, address, label.ifBlank { null })
            }
            return
        }

        scope.launch {
            if (showBusy) {
                _state.update { it.copy(isBusy = true, busyLabel = "Saving wallet…", errorMessage = null, statusMessage = null) }
            }
            try {
                val res = api.addUserWallet(
                    authToken = token,
                    req = AddUserWalletRequestDto(
                        cluster = cluster.proxyCluster,
                        address = address,
                        label = label,
                        setActive = setActive,
                    ),
                )
                val updatedWallets = res.wallets.map(SavedWallet::fromDto)
                val updatedUser = res.user?.let(UserProfile::fromDto)
                val updatedMerchant = res.merchant?.let(MerchantProfile::fromDto)
                applyWalletsAndOptionalProfiles(
                    token = token,
                    wallets = updatedWallets,
                    user = updatedUser,
                    merchant = updatedMerchant,
                    statusMessage = if (showBusy) "Wallet saved to your SolVelt account." else null,
                )
                if (setActive) {
                    wallet.selectPersistedWallet(cluster, address, label.ifBlank { null })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep newly connected/entered wallet usable locally when offline or proxy hasn't migrated yet.
                val fallbackWallets = upsertWalletLocally(_state.value.wallets, cluster, address, label, setActive)
                persistCurrentSnapshot(walletsOverride = fallbackWallets)
                wallet.syncPersistedWallets(fallbackWallets)
                if (setActive) {
                    wallet.selectPersistedWallet(cluster, address, label.ifBlank { null })
                }
                _state.update {
                    it.copy(
                        wallets = fallbackWallets,
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = if (showBusy) e.message ?: "Saved locally (cloud sync failed)" else it.errorMessage,
                    )
                }
            }
        }
    }

    private fun upsertWalletLocally(
        existing: List<SavedWallet>,
        cluster: ClusterConfig,
        address: String,
        label: String,
        setActive: Boolean,
    ): List<SavedWallet> {
        val found = existing.firstOrNull {
            it.toClusterConfigOrNull() == cluster && it.address == address
        }
        val effectiveLabel = label.ifBlank { found?.label.orEmpty() }
        val updatedItem = found?.copy(
            label = effectiveLabel,
            isActive = if (setActive) true else found.isActive,
        ) ?: SavedWallet(
            id = "local-${UUID.randomUUID()}",
            cluster = cluster.proxyCluster,
            address = address,
            label = effectiveLabel,
            isActive = setActive || existing.none { it.toClusterConfigOrNull() == cluster },
        )
        val withoutTarget = existing.filterNot {
            it.toClusterConfigOrNull() == cluster && it.address == address
        }.map { w ->
            if (setActive && w.toClusterConfigOrNull() == cluster) w.copy(isActive = false) else w
        }
        return withoutTarget + updatedItem
    }

    private fun applyWalletsAndOptionalProfiles(
        token: String,
        wallets: List<SavedWallet>,
        user: UserProfile?,
        merchant: MerchantProfile?,
        statusMessage: String? = null,
    ) {
        val current = _state.value
        val currentAuth = current.session as? AuthSessionState.Authenticated
        val nextUser = user ?: current.activeUser
        val nextMerchant = merchant ?: current.activeMerchant
        val expiresAt = currentAuth?.expiresAt.orEmpty()
        val nextSession = AuthSessionState.Authenticated(token, expiresAt, nextUser, nextMerchant)
        store.saveAuthenticated(token, expiresAt, nextUser, nextMerchant, wallets, current.preferences)
        wallet.syncPersistedWallets(wallets)
        _state.update {
            it.copy(
                session = nextSession,
                wallets = wallets,
                userDraft = if (user != null) user.toDraft() else it.userDraft,
                merchantDraft = if (merchant != null) merchant.toDraft() else it.merchantDraft,
                isBusy = false,
                busyLabel = null,
                errorMessage = null,
                statusMessage = statusMessage ?: it.statusMessage,
            )
        }
    }

    // ---- Preferences & Active Sessions -----------------------------------------------------

    fun updatePreferences(transform: (AccountPreferences) -> AccountPreferences) {
        val snap = _state.value
        val previous = snap.preferences
        val next = transform(previous)
        _state.update { it.copy(preferences = next, errorMessage = null) }
        persistCurrentSnapshot(preferencesOverride = next)

        val token = snap.authToken ?: return
        scope.launch {
            try {
                val res = api.updateAccountPreferences(token, next.toDto())
                val resolvedPrefs = AccountPreferences.fromDto(res.preferences)
                val resolvedWallets = res.wallets?.map(SavedWallet::fromDto) ?: _state.value.wallets
                val resolvedUser = res.user?.let(UserProfile::fromDto) ?: _state.value.activeUser
                val resolvedMerchant = res.merchant?.let(MerchantProfile::fromDto) ?: _state.value.activeMerchant
                val expiresAt = (_state.value.session as? AuthSessionState.Authenticated)?.expiresAt.orEmpty()
                store.saveAuthenticated(token, expiresAt, resolvedUser, resolvedMerchant, resolvedWallets, resolvedPrefs)
                if (res.wallets != null) {
                    wallet.syncPersistedWallets(resolvedWallets)
                }
                _state.update {
                    it.copy(
                        session = AuthSessionState.Authenticated(token, expiresAt, resolvedUser, resolvedMerchant),
                        preferences = resolvedPrefs,
                        wallets = resolvedWallets,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        preferences = previous,
                        errorMessage = e.message ?: "Failed to save preference",
                    )
                }
                persistCurrentSnapshot(preferencesOverride = previous)
            }
        }
    }

    fun loadActiveSessions() {
        val token = _state.value.authToken
        if (token == null) {
            _state.update { it.copy(activeSessions = emptyList(), sessionsLoading = false) }
            return
        }
        scope.launch {
            _state.update { it.copy(sessionsLoading = true, errorMessage = null) }
            try {
                val res = api.fetchAccountSessions(token)
                _state.update {
                    it.copy(
                        activeSessions = res.sessions.map(ActiveSessionInfo::fromDto),
                        sessionsLoading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        sessionsLoading = false,
                        errorMessage = e.message ?: "Failed to load active sessions",
                    )
                }
            }
        }
    }

    fun revokeOtherSessions() {
        val token = _state.value.authToken ?: return
        scope.launch {
            _state.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Signing out other devices…",
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                api.revokeOtherSessions(token)
                val refreshed = runCatching {
                    api.fetchAccountSessions(token).sessions.map(ActiveSessionInfo::fromDto)
                }.getOrElse {
                    _state.value.activeSessions.filter { s -> s.isCurrent }
                }
                _state.update {
                    it.copy(
                        activeSessions = refreshed,
                        isBusy = false,
                        busyLabel = null,
                        statusMessage = "Signed out all other devices.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        errorMessage = e.message ?: "Failed to revoke other sessions",
                    )
                }
            }
        }
    }

    fun changePassword(
        currentPassword: String?,
        newPassword: String,
        emailForWalletUser: String?,
        onSuccess: () -> Unit = {},
    ) {
        val snap = _state.value
        val token = snap.authToken ?: return
        if (newPassword.length < 8) {
            _state.update { it.copy(errorMessage = "New password must be at least 8 characters.") }
            return
        }
        val cleanEmail = emailForWalletUser?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (!snap.activeUser.hasPassword && snap.activeUser.email.isNullOrBlank()) {
            if (cleanEmail == null || !isValidEmail(cleanEmail)) {
                _state.update { it.copy(errorMessage = "Enter a valid email address to enable email sign-in.") }
                return
            }
        }

        scope.launch {
            _state.update { it.copy(isBusy = true, busyLabel = "Updating password…", errorMessage = null, statusMessage = null) }
            try {
                val res = api.changePassword(
                    bearerToken = token,
                    request = ChangePasswordRequestDto(
                        currentPassword = currentPassword?.takeIf { it.isNotEmpty() },
                        newPassword = newPassword,
                        email = cleanEmail,
                    ),
                )
                val user = UserProfile.fromDto(res.user)
                val auth = snap.session as? AuthSessionState.Authenticated
                val merchant = auth?.merchant ?: snap.activeMerchant
                val expiresAt = auth?.expiresAt.orEmpty()
                store.saveAuthenticated(token, expiresAt, user, merchant, snap.wallets, snap.preferences)
                _state.update {
                    it.copy(
                        session = AuthSessionState.Authenticated(token, expiresAt, user, merchant),
                        isBusy = false,
                        busyLabel = null,
                        userDraft = user.toDraft(),
                        statusMessage = "Password credentials updated.",
                    )
                }
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Failed to update password")
                }
            }
        }
    }

    fun refreshProfile() {
        scope.launch { refreshProfileInternal(silent = false) }
    }

    private suspend fun refreshProfileInternal(silent: Boolean) {
        val current = _state.value.session as? AuthSessionState.Authenticated ?: return
        if (!silent) {
            _state.update { it.copy(isBusy = true, busyLabel = "Syncing profile…", errorMessage = null) }
        }
        try {
            val res = api.fetchMyProfile(current.token)
            val user = UserProfile.fromDto(res.user)
            val merchant = MerchantProfile.fromDto(res.merchant)
            val wallets = res.wallets.map(SavedWallet::fromDto)
            val preferences = AccountPreferences.fromDto(res.preferences)
            store.saveAuthenticated(current.token, current.expiresAt, user, merchant, wallets, preferences)
            wallet.syncPersistedWallets(wallets)
            _state.update {
                it.copy(
                    session = current.copy(user = user, merchant = merchant),
                    isBusy = false,
                    busyLabel = null,
                    userDraft = user.toDraft(),
                    merchantDraft = merchant.toDraft(),
                    wallets = wallets,
                    preferences = preferences,
                    statusMessage = if (silent) it.statusMessage else "Profile synced with SolVelt Cloud.",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SolVeltApiException) {
            if (e.statusCode == 401) {
                store.clear()
                wallet.syncPersistedWallets(emptyList())
                _state.update {
                    AccountUiState(
                        errorMessage = "Your session expired. Please sign in again.",
                    )
                }
            } else if (!silent) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Sync failed")
                }
            }
        } catch (e: Exception) {
            if (!silent) {
                _state.update {
                    it.copy(isBusy = false, busyLabel = null, errorMessage = e.message ?: "Unable to reach server")
                }
            }
        }
    }

    fun signOut() {
        val token = _state.value.authToken
        store.clear()
        wallet.syncPersistedWallets(emptyList())
        _state.value = AccountUiState()
        if (!token.isNullOrBlank()) {
            scope.launch {
                runCatching { api.signOut(token) }
            }
        }
    }

    private fun persistCurrentSnapshot(
        walletsOverride: List<SavedWallet>? = null,
        preferencesOverride: AccountPreferences? = null,
    ) {
        val snap = _state.value
        val wallets = walletsOverride ?: snap.wallets
        val prefs = preferencesOverride ?: snap.preferences
        when (val s = snap.session) {
            is AuthSessionState.Authenticated -> store.saveAuthenticated(
                token = s.token,
                expiresAt = s.expiresAt,
                user = s.user,
                merchant = s.merchant,
                wallets = wallets,
                preferences = prefs,
            )
            is AuthSessionState.Guest -> store.saveGuest(
                user = s.user,
                merchant = s.merchant,
                wallets = wallets,
                preferences = prefs,
            )
            AuthSessionState.Unauthenticated -> Unit
        }
    }

    private fun applyAuthenticatedResponse(
        token: String,
        expiresAt: String,
        userDto: UserProfileDto,
        merchantDto: MerchantProfileDto,
        walletsDto: List<UserWalletDto> = emptyList(),
        preferencesDto: AccountPreferencesDto = AccountPreferencesDto(),
        clearPasswords: Boolean,
        statusNote: String? = null,
    ) {
        val user = UserProfile.fromDto(userDto)
        val merchant = MerchantProfile.fromDto(merchantDto)
        val wallets = walletsDto.map(SavedWallet::fromDto)
        val preferences = AccountPreferences.fromDto(preferencesDto)
        store.saveAuthenticated(token, expiresAt, user, merchant, wallets, preferences)
        wallet.syncPersistedWallets(wallets)
        val prefilledMerchantDraft = merchant.toDraft().let { m ->
            m.copy(
                businessEmail = m.businessEmail.ifBlank { user.email.orEmpty() },
                businessPhone = m.businessPhone.ifBlank { user.phone },
                receivingWallet = m.receivingWallet.ifBlank { user.walletAddress.orEmpty() },
            )
        }
        val initialRole = if (user.onboardingCompleted) user.accountRole else AccountRole.PERSONAL
        _state.update {
            it.copy(
                session = AuthSessionState.Authenticated(token, expiresAt, user, merchant),
                authModalOpen = false,
                onboardingOverrideOpen = false,
                onboardingStep = initialOnboardingStep(user),
                selectedOnboardingRole = initialRole,
                userDraft = user.toDraft().copy(accountRole = initialRole),
                merchantDraft = prefilledMerchantDraft,
                wallets = wallets,
                preferences = preferences,
                passwordInput = if (clearPasswords) "" else it.passwordInput,
                confirmPasswordInput = if (clearPasswords) "" else it.confirmPasswordInput,
                isBusy = false,
                busyLabel = null,
                errorMessage = null,
                statusMessage = statusNote,
            )
        }
    }

    private fun initialOnboardingStep(user: UserProfile): OnboardingStep {
        if (!user.onboardingCompleted) return OnboardingStep.ROLE_SELECTION
        return OnboardingStep.ROLE_SELECTION
    }

    private fun isValidEmail(email: String): Boolean {
        val clean = email.trim()
        return clean.length <= 254 && Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(clean)
    }
}
