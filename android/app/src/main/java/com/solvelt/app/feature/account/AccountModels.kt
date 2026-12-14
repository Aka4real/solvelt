package com.solvelt.app.feature.account

import com.solvelt.app.core.network.FiatCurrency
import com.solvelt.app.core.network.MerchantProfileDto
import com.solvelt.app.core.network.UserProfileDto
import com.solvelt.app.feature.tapsettle.MerchantInvoiceSnapshot
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

enum class AccountRole(
    val wireValue: String,
    val title: String,
    val subtitle: String,
) {
    BOTH(
        wireValue = "both",
        title = "Personal & Merchant",
        subtitle = "Run your merchant POS terminal with branded invoices & receipts, plus full wallet tools.",
    ),
    MERCHANT(
        wireValue = "merchant",
        title = "Merchant / Business",
        subtitle = "Register your business profile, tax/VAT rate, logo, and settlement wallet for TapSettle POS.",
    ),
    PERSONAL(
        wireValue = "personal",
        title = "Personal User",
        subtitle = "Pay merchants in USDC/SOL, scan tokens with LensRug, and track your Pulse portfolio.",
    );

    companion object {
        fun fromWire(raw: String?): AccountRole =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: PERSONAL
    }
}

enum class AuthEntryMode(val label: String) {
    SIGN_IN("Sign In"),
    SIGN_UP("Create Account"),
}

enum class OnboardingStep {
    ROLE_SELECTION,
    USER_PROFILE,
    MERCHANT_REGISTRATION,
}

@Serializable
data class UserProfile(
    val id: String = "",
    val email: String? = null,
    val walletAddress: String? = null,
    val authProvider: String = "email",
    val hasPassword: Boolean = false,
    val accountRole: AccountRole = AccountRole.PERSONAL,
    val fullName: String = "",
    val displayHandle: String = "",
    val phone: String = "",
    val country: String = "Nigeria",
    val preferredCurrency: FiatCurrency = FiatCurrency.NGN,
    val onboardingCompleted: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    val effectiveDisplayName: String
        get() = fullName.trim().ifBlank {
            displayHandle.trim().ifBlank {
                email?.substringBefore('@')?.takeIf { it.isNotBlank() }
                    ?: walletAddress?.let { "${it.take(4)}…${it.takeLast(4)}" }
                    ?: "Guest Sandbox"
            }
        }

    fun toDraft(): UserDraft = UserDraft(
        fullName = fullName,
        displayHandle = displayHandle,
        email = email.orEmpty(),
        phone = phone,
        country = country.ifBlank { "Nigeria" },
        preferredCurrency = preferredCurrency,
        accountRole = accountRole,
    )

    companion object {
        fun fromDto(dto: UserProfileDto): UserProfile = UserProfile(
            id = dto.id,
            email = dto.email,
            walletAddress = dto.walletAddress,
            authProvider = dto.authProvider,
            hasPassword = dto.hasPassword,
            accountRole = AccountRole.fromWire(dto.accountRole),
            fullName = dto.fullName,
            displayHandle = dto.displayHandle,
            phone = dto.phone,
            country = dto.country.ifBlank { "Nigeria" },
            preferredCurrency = FiatCurrency.fromCode(dto.preferredCurrency) ?: FiatCurrency.NGN,
            onboardingCompleted = dto.onboardingCompleted,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
        )
    }
}

@Serializable
data class MerchantProfile(
    val userId: String = "",
    val businessName: String = "",
    val businessCategory: String = "Retail",
    val businessAddress: String = "",
    val businessEmail: String = "",
    val businessPhone: String = "",
    val taxId: String = "",
    val taxRateBps: Int = 0,
    val taxLabel: String = "VAT",
    val invoicePrefix: String = "SV",
    val defaultCurrency: FiatCurrency = FiatCurrency.NGN,
    val receivingWallet: String = "",
    val receiptFooter: String = "Thank you for your business!",
    val logoBase64: String = "",
    val isRegistered: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    val hasBusinessDetails: Boolean
        get() = isRegistered && businessName.isNotBlank()

    val effectiveInvoicePrefix: String
        get() = invoicePrefix.trim().uppercase().takeIf {
            Regex("^[A-Z0-9]{2,6}$").matches(it)
        } ?: "SV"

    val taxPercentDisplay: String
        get() = formatTaxBps(taxRateBps)

    fun toInvoiceSnapshot(): MerchantInvoiceSnapshot? {
        if (!hasBusinessDetails) return null
        return MerchantInvoiceSnapshot(
            businessName = businessName.trim(),
            businessCategory = businessCategory.trim(),
            businessAddress = businessAddress.trim(),
            businessEmail = businessEmail.trim(),
            businessPhone = businessPhone.trim(),
            taxId = taxId.trim(),
            taxRateBps = taxRateBps.coerceIn(0, 5000),
            taxLabel = taxLabel.trim().ifBlank { "VAT" },
            receiptFooter = receiptFooter.trim(),
            logoBase64 = logoBase64,
        )
    }

    fun toDraft(): MerchantDraft = MerchantDraft(
        businessName = businessName,
        businessCategory = businessCategory.ifBlank { "Retail" },
        businessAddress = businessAddress,
        businessEmail = businessEmail,
        businessPhone = businessPhone,
        taxId = taxId,
        taxPercentInput = if (taxRateBps <= 0) "0" else {
            val pct = taxRateBps / 100.0
            if (taxRateBps % 100 == 0) (taxRateBps / 100).toString()
            else String.format(Locale.US, "%.2f", pct).trimEnd('0').trimEnd('.')
        },
        taxLabel = taxLabel.ifBlank { "VAT" },
        invoicePrefix = effectiveInvoicePrefix,
        defaultCurrency = defaultCurrency,
        receivingWallet = receivingWallet,
        receiptFooter = receiptFooter.ifBlank { "Thank you for your business!" },
        logoBase64 = logoBase64,
        isRegistered = isRegistered,
    )

    companion object {
        fun formatTaxBps(bps: Int): String {
            val clamped = bps.coerceIn(0, 5000)
            if (clamped == 0) return "0%"
            return if (clamped % 100 == 0) {
                "${clamped / 100}%"
            } else {
                String.format(Locale.US, "%.2f", clamped / 100.0)
                    .trimEnd('0')
                    .trimEnd('.') + "%"
            }
        }

        fun fromDto(dto: MerchantProfileDto): MerchantProfile = MerchantProfile(
            userId = dto.userId,
            businessName = dto.businessName,
            businessCategory = dto.businessCategory.ifBlank { "Retail" },
            businessAddress = dto.businessAddress,
            businessEmail = dto.businessEmail,
            businessPhone = dto.businessPhone,
            taxId = dto.taxId,
            taxRateBps = dto.taxRateBps.coerceIn(0, 5000),
            taxLabel = dto.taxLabel.ifBlank { "VAT" },
            invoicePrefix = dto.invoicePrefix.ifBlank { "SV" },
            defaultCurrency = FiatCurrency.fromCode(dto.defaultCurrency) ?: FiatCurrency.NGN,
            receivingWallet = dto.receivingWallet,
            receiptFooter = dto.receiptFooter,
            logoBase64 = dto.logoBase64,
            isRegistered = dto.isRegistered,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
        )
    }
}

sealed interface AuthSessionState {
    data object Unauthenticated : AuthSessionState

    data class Guest(
        val user: UserProfile = UserProfile(
            id = "guest",
            authProvider = "guest",
            accountRole = AccountRole.BOTH,
            fullName = "",
            country = "Nigeria",
            preferredCurrency = FiatCurrency.NGN,
            onboardingCompleted = true,
        ),
        val merchant: MerchantProfile = MerchantProfile(),
    ) : AuthSessionState

    data class Authenticated(
        val token: String,
        val expiresAt: String,
        val user: UserProfile,
        val merchant: MerchantProfile,
    ) : AuthSessionState
}

data class UserDraft(
    val fullName: String = "",
    val displayHandle: String = "",
    val email: String = "",
    val phone: String = "",
    val country: String = "Nigeria",
    val preferredCurrency: FiatCurrency = FiatCurrency.NGN,
    val accountRole: AccountRole = AccountRole.PERSONAL,
)

data class MerchantDraft(
    val businessName: String = "",
    val businessCategory: String = "Retail",
    val businessAddress: String = "",
    val businessEmail: String = "",
    val businessPhone: String = "",
    val taxId: String = "",
    val taxPercentInput: String = "0",
    val taxLabel: String = "VAT",
    val invoicePrefix: String = "SV",
    val defaultCurrency: FiatCurrency = FiatCurrency.NGN,
    val receivingWallet: String = "",
    val receiptFooter: String = "Thank you for your business!",
    val logoBase64: String = "",
    val isRegistered: Boolean = false,
) {
    fun parsedTaxRateBps(): Int {
        val raw = taxPercentInput.trim().toDoubleOrNull() ?: return 0
        if (!raw.isFinite() || raw <= 0.0) return 0
        return (raw * 100.0).roundToInt().coerceIn(0, 5000)
    }

    fun sanitizedInvoicePrefix(): String {
        val upper = invoicePrefix.trim().uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        return upper.take(6)
    }
}

data class AccountUiState(
    val session: AuthSessionState = AuthSessionState.Unauthenticated,
    val authMode: AuthEntryMode = AuthEntryMode.SIGN_IN,
    val emailInput: String = "",
    val passwordInput: String = "",
    val confirmPasswordInput: String = "",
    val signUpFullNameInput: String = "",
    val onboardingStep: OnboardingStep = OnboardingStep.ROLE_SELECTION,
    val selectedOnboardingRole: AccountRole = AccountRole.BOTH,
    val userDraft: UserDraft = UserDraft(),
    val merchantDraft: MerchantDraft = MerchantDraft(),
    val authModalOpen: Boolean = false,
    val onboardingOverrideOpen: Boolean = false,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val showAuthGate: Boolean
        get() = session is AuthSessionState.Unauthenticated || authModalOpen

    val canDismissAuthGate: Boolean
        get() = authModalOpen && session !is AuthSessionState.Unauthenticated

    val needsOnboarding: Boolean
        get() = when (val s = session) {
            is AuthSessionState.Authenticated -> !s.user.onboardingCompleted || onboardingOverrideOpen
            is AuthSessionState.Guest -> onboardingOverrideOpen
            AuthSessionState.Unauthenticated -> false
        }

    val isAuthenticated: Boolean
        get() = session is AuthSessionState.Authenticated

    val isGuest: Boolean
        get() = session is AuthSessionState.Guest

    val authToken: String?
        get() = (session as? AuthSessionState.Authenticated)?.token

    val activeUser: UserProfile
        get() = when (val s = session) {
            is AuthSessionState.Authenticated -> s.user
            is AuthSessionState.Guest -> s.user
            AuthSessionState.Unauthenticated -> UserProfile()
        }

    val activeMerchant: MerchantProfile
        get() = when (val s = session) {
            is AuthSessionState.Authenticated -> s.merchant
            is AuthSessionState.Guest -> s.merchant
            AuthSessionState.Unauthenticated -> MerchantProfile()
        }
}

object AccountPresets {
    val MERCHANT_CATEGORIES = listOf(
        "Retail",
        "Cafe & Restaurant",
        "Grocery & Mini-Mart",
        "Tech & Digital Services",
        "Fashion & Beauty",
        "Logistics & Travel",
        "Freelance / Studio",
    )

    val COUNTRIES = listOf(
        "Nigeria",
        "United States",
        "United Kingdom",
        "Philippines",
        "Malaysia",
        "Kenya",
        "Ghana",
        "Germany",
        "Singapore",
    )

    val TAX_PRESET_BPS = listOf(
        0 to "No Tax (0%)",
        500 to "5%",
        750 to "7.5% VAT",
        1000 to "10%",
        1500 to "15%",
        2000 to "20%",
    )
}
