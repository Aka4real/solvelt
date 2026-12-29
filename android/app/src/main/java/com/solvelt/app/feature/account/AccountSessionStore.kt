package com.solvelt.app.feature.account

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PersistedAccountSnapshot(
    val mode: String,
    val token: String = "",
    val expiresAt: String = "",
    val user: UserProfile = UserProfile(),
    val merchant: MerchantProfile = MerchantProfile(),
    val wallets: List<SavedWallet> = emptyList(),
    val preferences: AccountPreferences = AccountPreferences(),
)

interface AccountPersistence {
    fun loadRaw(): String?
    fun saveRaw(serialized: String)
    fun clear()
}

class InMemoryAccountPersistence(initialRaw: String? = null) : AccountPersistence {
    private var payload: String? = initialRaw
    override fun loadRaw(): String? = payload
    override fun saveRaw(serialized: String) {
        payload = serialized
    }
    override fun clear() {
        payload = null
    }
}

class SharedPrefsAccountPersistence(context: Context) : AccountPersistence {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadRaw(): String? = prefs.getString(KEY_SNAPSHOT, null)

    override fun saveRaw(serialized: String) {
        prefs.edit().putString(KEY_SNAPSHOT, serialized).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY_SNAPSHOT).apply()
    }

    private companion object {
        const val PREFS_NAME = "solvelt_account_prefs"
        const val KEY_SNAPSHOT = "account_session_v1"
    }
}

class AccountSessionStore(
    private val persistence: AccountPersistence,
) {
    constructor(context: Context) : this(SharedPrefsAccountPersistence(context))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadSnapshot(): PersistedAccountSnapshot? {
        val raw = persistence.loadRaw()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            json.decodeFromString<PersistedAccountSnapshot>(raw)
        }.getOrNull()
    }

    fun saveAuthenticated(
        token: String,
        expiresAt: String,
        user: UserProfile,
        merchant: MerchantProfile,
        wallets: List<SavedWallet> = emptyList(),
        preferences: AccountPreferences = AccountPreferences(),
    ) {
        val snapshot = PersistedAccountSnapshot(
            mode = MODE_AUTHENTICATED,
            token = token,
            expiresAt = expiresAt,
            user = user,
            merchant = merchant,
            wallets = wallets,
            preferences = preferences,
        )
        runCatching { persistence.saveRaw(json.encodeToString(snapshot)) }
    }

    fun saveGuest(
        user: UserProfile,
        merchant: MerchantProfile,
        wallets: List<SavedWallet> = emptyList(),
        preferences: AccountPreferences = AccountPreferences(),
    ) {
        val snapshot = PersistedAccountSnapshot(
            mode = MODE_GUEST,
            token = "",
            expiresAt = "",
            user = user,
            merchant = merchant,
            wallets = wallets,
            preferences = preferences,
        )
        runCatching { persistence.saveRaw(json.encodeToString(snapshot)) }
    }

    fun clear() {
        runCatching { persistence.clear() }
    }

    companion object {
        const val MODE_AUTHENTICATED = "authenticated"
        const val MODE_GUEST = "guest"
    }
}
