package com.solvelt.app.feature.tapsettle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.TimeZone

@Serializable
data class VerifiedReceiptRecord(
    val invoiceId: String,
    val cluster: String,
    val fiatDisplay: String = "",
    val subtotalFiatDisplay: String = "",
    val taxLabel: String = "VAT",
    val taxRateBps: Int = 0,
    val taxFiatDisplay: String = "",
    val receivedDisplay: String,
    val receivedUsdcEquivalent: Double = 0.0,
    val settlementSymbol: String = "USDC",
    val receivedAtomic: String,
    val merchantLabel: String,
    val merchantPubkey: String,
    val signature: String,
    val explorerUrl: String,
    val slot: Long? = null,
    val tipPercent: Int = 0,
    val splitCount: Int = 1,
    val itemNote: String = "",
    val verifiedAtEpochMs: Long,
    val merchantProfile: MerchantInvoiceSnapshot? = null,
)

@Serializable
data class VerifiedTreasurySweepRecord(
    val sweepId: String,
    val cluster: String,
    val provider: String,
    val providerFeeBps: Int = 0,
    val inputSymbol: String = "USDC",
    val inputMint: String,
    val inputDisplay: String,
    val inputAtomic: String,
    val outputSymbol: String,
    val outputMint: String,
    val minExpectedOutDisplay: String,
    val verifiedReceivedDisplay: String,
    val verifiedReceivedAtomic: String,
    val recipientPubkey: String,
    val signature: String,
    val explorerUrl: String,
    val slot: Long? = null,
    val verifiedAtEpochMs: Long,
    val note: String = "",
)

data class TodayVerifiedSummary(
    val count: Int = 0,
    val totalUsdcEquivalent: Double = 0.0,
)

interface ReceiptPersistence {
    fun loadRaw(): String?
    fun saveRaw(serialized: String)
    fun loadSweepsRaw(): String? = null
    fun saveSweepsRaw(serialized: String) {}
}

class InMemoryReceiptPersistence(
    initialRaw: String? = null,
    initialSweepsRaw: String? = null,
) : ReceiptPersistence {
    private var payload: String? = initialRaw
    private var sweepsPayload: String? = initialSweepsRaw
    override fun loadRaw(): String? = payload
    override fun saveRaw(serialized: String) {
        payload = serialized
    }
    override fun loadSweepsRaw(): String? = sweepsPayload
    override fun saveSweepsRaw(serialized: String) {
        sweepsPayload = serialized
    }
}

class SharedPrefsReceiptPersistence(context: Context) : ReceiptPersistence {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadRaw(): String? = prefs.getString(KEY_RECORDS, null)

    override fun saveRaw(serialized: String) {
        prefs.edit().putString(KEY_RECORDS, serialized).apply()
    }

    override fun loadSweepsRaw(): String? = prefs.getString(KEY_SWEEPS, null)

    override fun saveSweepsRaw(serialized: String) {
        prefs.edit().putString(KEY_SWEEPS, serialized).apply()
    }

    private companion object {
        const val PREFS_NAME = "solvelt_tapsettle_receipts"
        const val KEY_RECORDS = "verified_receipts_v1"
        const val KEY_SWEEPS = "verified_sweeps_v1"
    }
}

class TapSettleReceiptStore(
    private val persistence: ReceiptPersistence,
    private val maxEntries: Int = 50,
) {
    constructor(context: Context) : this(SharedPrefsReceiptPersistence(context))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _records = MutableStateFlow(readInitial())
    val records: StateFlow<List<VerifiedReceiptRecord>> = _records.asStateFlow()

    private val _sweeps = MutableStateFlow(readInitialSweeps())
    val sweeps: StateFlow<List<VerifiedTreasurySweepRecord>> = _sweeps.asStateFlow()

    fun recordVerifiedPayment(record: VerifiedReceiptRecord) {
        if (record.signature.isBlank()) return
        val filtered = _records.value.filterNot {
            it.signature == record.signature ||
                (it.invoiceId == record.invoiceId && it.signature == record.signature)
        }
        val next = (listOf(record) + filtered).take(maxEntries.coerceAtLeast(1))
        _records.value = next
        runCatching { persistence.saveRaw(json.encodeToString(next)) }
    }

    fun recordVerifiedSweep(record: VerifiedTreasurySweepRecord) {
        if (record.signature.isBlank()) return
        val filtered = _sweeps.value.filterNot { it.signature == record.signature }
        val next = (listOf(record) + filtered).take(maxEntries.coerceAtLeast(1))
        _sweeps.value = next
        runCatching { persistence.saveSweepsRaw(json.encodeToString(next)) }
    }

    fun mergeRemoteReceipts(remote: List<VerifiedReceiptRecord>) {
        if (remote.isEmpty()) return
        val bySig = LinkedHashMap<String, VerifiedReceiptRecord>()
        for (local in _records.value) {
            if (local.signature.isNotBlank()) {
                bySig[local.signature] = local
            }
        }
        for (incoming in remote) {
            if (incoming.signature.isBlank()) continue
            val existing = bySig[incoming.signature]
            bySig[incoming.signature] = if (existing != null) {
                incoming.copy(
                    fiatDisplay = incoming.fiatDisplay.ifBlank { existing.fiatDisplay },
                    subtotalFiatDisplay = incoming.subtotalFiatDisplay.ifBlank { existing.subtotalFiatDisplay },
                    taxFiatDisplay = incoming.taxFiatDisplay.ifBlank { existing.taxFiatDisplay },
                    merchantLabel = incoming.merchantLabel.ifBlank { existing.merchantLabel },
                    explorerUrl = incoming.explorerUrl.ifBlank { existing.explorerUrl },
                    itemNote = incoming.itemNote.ifBlank { existing.itemNote },
                    merchantProfile = incoming.merchantProfile ?: existing.merchantProfile,
                )
            } else {
                incoming
            }
        }
        val next = bySig.values
            .sortedByDescending { it.verifiedAtEpochMs }
            .take(maxEntries.coerceAtLeast(1))
        _records.value = next
        runCatching { persistence.saveRaw(json.encodeToString(next)) }
    }

    fun clearAll() {
        _records.value = emptyList()
        _sweeps.value = emptyList()
        runCatching { persistence.saveRaw("[]") }
        runCatching { persistence.saveSweepsRaw("[]") }
    }

    fun todayVerifiedSummary(
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): TodayVerifiedSummary = summarizeForDay(_records.value, nowEpochMs, timeZone)

    private fun readInitial(): List<VerifiedReceiptRecord> {
        val raw = persistence.loadRaw()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<VerifiedReceiptRecord>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun readInitialSweeps(): List<VerifiedTreasurySweepRecord> {
        val raw = persistence.loadSweepsRaw()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<VerifiedTreasurySweepRecord>>(raw)
        }.getOrDefault(emptyList())
    }

    companion object {
        fun summarizeForDay(
            records: List<VerifiedReceiptRecord>,
            nowEpochMs: Long = System.currentTimeMillis(),
            timeZone: TimeZone = TimeZone.getDefault(),
        ): TodayVerifiedSummary {
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowEpochMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfDayMs = cal.timeInMillis
            val endOfDayMs = startOfDayMs + 24L * 60L * 60L * 1000L
            val todays = records.filter {
                it.verifiedAtEpochMs in startOfDayMs until endOfDayMs
            }
            return TodayVerifiedSummary(
                count = todays.size,
                totalUsdcEquivalent = todays.sumOf { it.receivedUsdcEquivalent.coerceAtLeast(0.0) },
            )
        }
    }
}
