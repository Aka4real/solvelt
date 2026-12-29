package com.solvelt.app.feature.pulse

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.SgtCheckResponseDto
import com.solvelt.app.core.network.WalletPulseResponseDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.pulseWidgetDataStore by preferencesDataStore(name = "solvelt_pulse_widget")

@Serializable
data class PulseWidgetSnapshot(
    val walletAddress: String? = null,
    val skrHandle: String? = null,
    val hasSgt: Boolean = false,
    val sgtChecked: Boolean = false,
    val sgtMintCount: Int = 0,
    val totalValueUsd: Double? = null,
    val totalHoldings: Int = 0,
    val pnlAvailable: Boolean = false,
    val realizedPnlUsd: Double? = null,
    val unrealizedPnlUsd: Double? = null,
    val topCryptoSymbol: String? = null,
    val topCryptoName: String? = null,
    val topCryptoMint: String? = null,
    val topCryptoChangePct: Double? = null,
    val topCryptoPriceUsd: Double? = null,
    val topRwaSymbol: String? = null,
    val topRwaName: String? = null,
    val topRwaMint: String? = null,
    val topRwaAssetType: String? = null,
    val topRwaChangePct: Double? = null,
    val topRwaPriceUsd: Double? = null,
    val catalystOneLiner: String? = null,
    val updatedAtIso: String? = null,
    val lastError: String? = null,
    val isRefreshing: Boolean = false,
)

/**
 * DataStore-backed snapshot store shared between [PulseController], [PulseSyncWorker],
 * and [PulseGlanceWidget]. Never invents SGT ownership or fake balances.
 */
object PulseWidgetStore {
    private val KEY_ACTIVE_WALLET = stringPreferencesKey("active_wallet")
    private val KEY_SNAPSHOT_JSON = stringPreferencesKey("snapshot_json")

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun snapshotFlow(context: Context): Flow<PulseWidgetSnapshot> =
        context.applicationContext.pulseWidgetDataStore.data.map { prefs ->
            decodeSnapshot(prefs[KEY_SNAPSHOT_JSON])
        }

    suspend fun readSnapshot(context: Context): PulseWidgetSnapshot =
        snapshotFlow(context).first()

    suspend fun readActiveWallet(context: Context): String? =
        context.applicationContext.pulseWidgetDataStore.data.first()[KEY_ACTIVE_WALLET]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    suspend fun setActiveWallet(context: Context, wallet: String?) {
        val cleaned = wallet?.trim()?.takeIf { it.isNotEmpty() }
        context.applicationContext.pulseWidgetDataStore.edit { prefs ->
            val previousWallet = prefs[KEY_ACTIVE_WALLET]
            if (cleaned == null) {
                prefs.remove(KEY_ACTIVE_WALLET)
                prefs.remove(KEY_SNAPSHOT_JSON)
            } else {
                prefs[KEY_ACTIVE_WALLET] = cleaned
                if (previousWallet != cleaned) {
                    val blank = PulseWidgetSnapshot(walletAddress = cleaned)
                    prefs[KEY_SNAPSHOT_JSON] = jsonCodec.encodeToString(PulseWidgetSnapshot.serializer(), blank)
                }
            }
        }
    }

    suspend fun saveSnapshot(context: Context, snapshot: PulseWidgetSnapshot) {
        context.applicationContext.pulseWidgetDataStore.edit { prefs ->
            val wallet = snapshot.walletAddress?.trim()?.takeIf { it.isNotEmpty() }
            if (wallet != null) {
                prefs[KEY_ACTIVE_WALLET] = wallet
            }
            prefs[KEY_SNAPSHOT_JSON] = jsonCodec.encodeToString(PulseWidgetSnapshot.serializer(), snapshot)
        }
    }

    suspend fun setRefreshing(context: Context, refreshing: Boolean) {
        context.applicationContext.pulseWidgetDataStore.edit { prefs ->
            val current = decodeSnapshot(prefs[KEY_SNAPSHOT_JSON])
            val updated = current.copy(isRefreshing = refreshing)
            prefs[KEY_SNAPSHOT_JSON] = jsonCodec.encodeToString(PulseWidgetSnapshot.serializer(), updated)
        }
    }

    suspend fun updateLastError(context: Context, message: String?) {
        context.applicationContext.pulseWidgetDataStore.edit { prefs ->
            val current = decodeSnapshot(prefs[KEY_SNAPSHOT_JSON])
            val updated = current.copy(lastError = message, isRefreshing = false)
            prefs[KEY_SNAPSHOT_JSON] = jsonCodec.encodeToString(PulseWidgetSnapshot.serializer(), updated)
        }
    }

    suspend fun clearWalletData(context: Context) {
        context.applicationContext.pulseWidgetDataStore.edit { prefs ->
            prefs.remove(KEY_ACTIVE_WALLET)
            prefs.remove(KEY_SNAPSHOT_JSON)
        }
    }

    fun fromNetworkResponses(
        walletAddress: String,
        pulse: WalletPulseResponseDto,
        sgt: SgtCheckResponseDto?,
        sgtChecked: Boolean,
        devnetTokens: List<LiquidTokenDto> = emptyList(),
    ): PulseWidgetSnapshot {
        val resolvedCryptoMover = PulseFormatter.resolveTopCryptoMover(
            existingMover = pulse.topCryptoMover,
            holdings = pulse.holdings,
            devnetTokens = devnetTokens,
        )
        val cryptoPrice = resolvedCryptoMover?.priceUsd?.toDoubleOrNull()?.takeIf { it.isFinite() }
        return PulseWidgetSnapshot(
            walletAddress = walletAddress,
            skrHandle = pulse.skrHandle,
            hasSgt = sgtChecked && (sgt?.hasSgt == true),
            sgtChecked = sgtChecked,
            sgtMintCount = if (sgtChecked) (sgt?.mintCount ?: 0) else 0,
            totalValueUsd = pulse.totalUsd(),
            totalHoldings = pulse.totalHoldings,
            pnlAvailable = pulse.pnl.available,
            realizedPnlUsd = pulse.pnl.realizedUsd(),
            unrealizedPnlUsd = pulse.pnl.unrealizedUsd(),
            topCryptoSymbol = resolvedCryptoMover?.symbol,
            topCryptoName = resolvedCryptoMover?.name,
            topCryptoMint = resolvedCryptoMover?.mint,
            topCryptoChangePct = resolvedCryptoMover?.change24hPct,
            topCryptoPriceUsd = cryptoPrice,
            topRwaSymbol = pulse.topRwaMover?.symbol,
            topRwaName = pulse.topRwaMover?.name,
            topRwaMint = pulse.topRwaMover?.mint,
            topRwaAssetType = pulse.topRwaMover?.assetType,
            topRwaChangePct = pulse.topRwaMover?.change24hPct,
            topRwaPriceUsd = pulse.topRwaMover?.currentPriceUsd,
            catalystOneLiner = pulse.catalyst?.oneLiner?.takeIf { it.isNotBlank() },
            updatedAtIso = pulse.updatedAt.takeIf { it.isNotBlank() },
            lastError = null,
            isRefreshing = false,
        )
    }

    private fun decodeSnapshot(raw: String?): PulseWidgetSnapshot {
        if (raw.isNullOrBlank()) return PulseWidgetSnapshot()
        return runCatching {
            jsonCodec.decodeFromString(PulseWidgetSnapshot.serializer(), raw)
        }.getOrElse { PulseWidgetSnapshot() }
    }
}
