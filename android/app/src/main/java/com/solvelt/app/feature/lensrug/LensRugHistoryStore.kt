package com.solvelt.app.feature.lensrug

import android.content.Context
import com.solvelt.app.core.network.TokenXrayResponseDto
import com.solvelt.app.core.network.XrayVerdict
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LensRugHistoryItem(
    val mint: String,
    val symbol: String,
    val name: String,
    val verdict: XrayVerdict,
    val priceUsd: String? = null,
    val issuerName: String? = null,
    val scannedAtEpochMs: Long,
)

@Serializable
private data class LensRugHistorySnapshot(
    val recentScans: List<LensRugHistoryItem> = emptyList(),
    val watchlistMints: Set<String> = emptySet(),
)

interface LensRugHistoryPersistence {
    fun loadRaw(): String?
    fun saveRaw(serialized: String)
}

class InMemoryLensRugHistoryPersistence(initialRaw: String? = null) : LensRugHistoryPersistence {
    private var payload: String? = initialRaw

    override fun loadRaw(): String? = payload

    override fun saveRaw(serialized: String) {
        payload = serialized
    }
}

class SharedPrefsLensRugHistoryPersistence(context: Context) : LensRugHistoryPersistence {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadRaw(): String? = prefs.getString(KEY_HISTORY, null)

    override fun saveRaw(serialized: String) {
        prefs.edit().putString(KEY_HISTORY, serialized).apply()
    }

    private companion object {
        const val PREFS_NAME = "solvelt_lensrug_history"
        const val KEY_HISTORY = "lensrug_history_v1"
    }
}

class LensRugHistoryStore(
    private val persistence: LensRugHistoryPersistence,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    constructor(context: Context) : this(SharedPrefsLensRugHistoryPersistence(context))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val initialSnapshot = readInitial()

    private val _recentScans = MutableStateFlow(initialSnapshot.recentScans)
    val recentScans: StateFlow<List<LensRugHistoryItem>> = _recentScans.asStateFlow()

    private val _watchlistMints = MutableStateFlow(initialSnapshot.watchlistMints)
    val watchlistMints: StateFlow<Set<String>> = _watchlistMints.asStateFlow()

    fun recordScan(item: LensRugHistoryItem) {
        val cleanMint = item.mint.trim()
        if (cleanMint.isEmpty()) return
        val normalized = item.copy(mint = cleanMint)
        val deduped = listOf(normalized) + _recentScans.value.filterNot { it.mint == cleanMint }
        val nextScans = enforceCap(deduped, _watchlistMints.value, maxEntries)
        _recentScans.value = nextScans
        persist(nextScans, _watchlistMints.value)
    }

    fun toggleWatchlist(item: LensRugHistoryItem): Boolean {
        val cleanMint = item.mint.trim()
        if (cleanMint.isEmpty()) return false
        val normalized = item.copy(mint = cleanMint)
        val currentPins = _watchlistMints.value
        return if (cleanMint in currentPins) {
            val nextPins = currentPins - cleanMint
            val nextScans = enforceCap(_recentScans.value, nextPins, maxEntries)
            _watchlistMints.value = nextPins
            _recentScans.value = nextScans
            persist(nextScans, nextPins)
            false
        } else {
            val nextPins = currentPins + cleanMint
            val existing = _recentScans.value
            val updatedScans = if (existing.any { it.mint == cleanMint }) {
                existing.map { if (it.mint == cleanMint) normalized else it }
            } else {
                listOf(normalized) + existing
            }
            val nextScans = enforceCap(updatedScans, nextPins, maxEntries)
            _watchlistMints.value = nextPins
            _recentScans.value = nextScans
            persist(nextScans, nextPins)
            true
        }
    }

    fun isWatchlisted(mint: String): Boolean = mint.trim() in _watchlistMints.value

    fun clearHistory() {
        val pinned = _watchlistMints.value
        val kept = _recentScans.value.filter { it.mint in pinned }
        _recentScans.value = kept
        persist(kept, pinned)
    }

    private fun readInitial(): LensRugHistorySnapshot {
        val raw = persistence.loadRaw()?.takeIf { it.isNotBlank() } ?: return LensRugHistorySnapshot()
        val parsed = runCatching {
            json.decodeFromString<LensRugHistorySnapshot>(raw)
        }.getOrDefault(LensRugHistorySnapshot())
        val cleanPins = parsed.watchlistMints.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val deduped = linkedMapOf<String, LensRugHistoryItem>()
        for (entry in parsed.recentScans) {
            val cleanMint = entry.mint.trim()
            if (cleanMint.isNotEmpty() && cleanMint !in deduped) {
                deduped[cleanMint] = entry.copy(mint = cleanMint)
            }
        }
        return LensRugHistorySnapshot(
            recentScans = enforceCap(deduped.values.toList(), cleanPins, maxEntries),
            watchlistMints = cleanPins,
        )
    }

    private fun persist(scans: List<LensRugHistoryItem>, pins: Set<String>) {
        val snapshot = LensRugHistorySnapshot(recentScans = scans, watchlistMints = pins)
        runCatching { persistence.saveRaw(json.encodeToString(snapshot)) }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 20

        private fun enforceCap(
            items: List<LensRugHistoryItem>,
            pinnedMints: Set<String>,
            maxEntries: Int,
        ): List<LensRugHistoryItem> {
            val cap = maxEntries.coerceAtLeast(1)
            val deduped = linkedMapOf<String, LensRugHistoryItem>()
            for (item in items) {
                if (item.mint.isNotBlank() && item.mint !in deduped) {
                    deduped[item.mint] = item
                }
            }
            val ordered = deduped.values.toList()
            val pinnedCount = ordered.count { it.mint in pinnedMints }
            var remainingUnpinned = (cap - pinnedCount).coerceAtLeast(0)
            return ordered.filter { item ->
                if (item.mint in pinnedMints) {
                    true
                } else if (remainingUnpinned > 0) {
                    remainingUnpinned -= 1
                    true
                } else {
                    false
                }
            }
        }
    }
}

internal fun TokenXrayResponseDto.toHistoryItem(
    scannedAtEpochMs: Long = System.currentTimeMillis(),
): LensRugHistoryItem {
    val resolvedSymbol = token.symbol?.takeIf { it.isNotBlank() }
        ?: rwaVerification.rwaSymbol?.takeIf { it.isNotBlank() }
        ?: mint.take(6)
    val resolvedName = token.name?.takeIf { it.isNotBlank() } ?: resolvedSymbol
    return LensRugHistoryItem(
        mint = mint,
        symbol = resolvedSymbol,
        name = resolvedName,
        verdict = verdict,
        priceUsd = market.priceUsd,
        issuerName = rwaVerification.issuerName?.takeIf { it.isNotBlank() },
        scannedAtEpochMs = scannedAtEpochMs,
    )
}
