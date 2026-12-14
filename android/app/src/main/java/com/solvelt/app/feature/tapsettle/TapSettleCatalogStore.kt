package com.solvelt.app.feature.tapsettle

import android.content.Context
import com.solvelt.app.core.network.FiatCurrency
import java.math.BigDecimal
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PosCatalogItem(
    val id: String,
    val name: String,
    val priceFiat: Double,
    val category: String = "Retail",
)

@Serializable
internal data class PosCatalogSnapshot(
    val items: List<PosCatalogItem> = emptyList(),
    val customized: Boolean = false,
    val seedCurrency: String = FiatCurrency.NGN.code,
    val seedCategory: String = "Retail",
)

data class PosCartSummary(
    val totalFiat: Double,
    val totalCount: Int,
    val formattedAmountInput: String,
    val itemNote: String,
)

object PosCartFormatter {
    fun buildSummary(
        items: List<PosCatalogItem>,
        quantities: Map<String, Int>,
    ): PosCartSummary {
        if (items.isEmpty() || quantities.isEmpty()) {
            return PosCartSummary(totalFiat = 0.0, totalCount = 0, formattedAmountInput = "", itemNote = "")
        }
        var total = BigDecimal.ZERO
        var count = 0
        val parts = mutableListOf<String>()
        items.forEach { item ->
            val qty = quantities[item.id] ?: 0
            if (qty > 0 && item.priceFiat.isFinite() && item.priceFiat > 0.0) {
                total = total.add(BigDecimal.valueOf(item.priceFiat).multiply(BigDecimal.valueOf(qty.toLong())))
                count += qty
                parts.add("${qty}x ${item.name.trim()}")
            }
        }
        if (count <= 0) {
            return PosCartSummary(totalFiat = 0.0, totalCount = 0, formattedAmountInput = "", itemNote = "")
        }
        val stripped = total.stripTrailingZeros()
        val amountInput = if (stripped.scale() <= 0) {
            stripped.toBigInteger().toString()
        } else {
            stripped.toPlainString()
        }
        val joined = parts.joinToString(", ")
        val note = if (joined.length <= 64) joined else joined.take(63).trimEnd() + "…"
        return PosCartSummary(
            totalFiat = total.toDouble(),
            totalCount = count,
            formattedAmountInput = amountInput,
            itemNote = note,
        )
    }
}

class TapSettleCatalogStore(
    private val persistence: Persistence,
) {
    interface Persistence {
        fun read(): String?
        fun write(raw: String)
    }

    constructor(context: Context) : this(SharedPrefsPersistence(context.applicationContext))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var snapshot: PosCatalogSnapshot = readInitial()

    fun items(currency: FiatCurrency, businessCategory: String): List<PosCatalogItem> {
        val cat = businessCategory.trim().ifBlank { "Retail" }
        if (!snapshot.customized &&
            (snapshot.items.isEmpty() || snapshot.seedCurrency != currency.code || !snapshot.seedCategory.equals(cat, ignoreCase = true))
        ) {
            snapshot = PosCatalogSnapshot(
                items = defaultItemsFor(cat, currency),
                customized = false,
                seedCurrency = currency.code,
                seedCategory = cat,
            )
            save()
        }
        return snapshot.items
    }

    fun addItem(name: String, priceFiat: Double, category: String): List<PosCatalogItem> {
        val cleanName = name.trim().take(40)
        if (cleanName.isBlank() || !priceFiat.isFinite() || priceFiat <= 0.0) return snapshot.items
        val newItem = PosCatalogItem(
            id = "cat_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            priceFiat = priceFiat,
            category = category.trim().ifBlank { "Retail" },
        )
        snapshot = snapshot.copy(
            items = snapshot.items + newItem,
            customized = true,
        )
        save()
        return snapshot.items
    }

    fun updateItem(id: String, name: String, priceFiat: Double): List<PosCatalogItem> {
        val cleanName = name.trim().take(40)
        if (cleanName.isBlank() || !priceFiat.isFinite() || priceFiat <= 0.0) return snapshot.items
        snapshot = snapshot.copy(
            items = snapshot.items.map { item ->
                if (item.id == id) item.copy(name = cleanName, priceFiat = priceFiat) else item
            },
            customized = true,
        )
        save()
        return snapshot.items
    }

    fun deleteItem(id: String): List<PosCatalogItem> {
        snapshot = snapshot.copy(
            items = snapshot.items.filterNot { it.id == id },
            customized = true,
        )
        save()
        return snapshot.items
    }

    fun resetToDefaults(currency: FiatCurrency, businessCategory: String): List<PosCatalogItem> {
        val cat = businessCategory.trim().ifBlank { "Retail" }
        snapshot = PosCatalogSnapshot(
            items = defaultItemsFor(cat, currency),
            customized = false,
            seedCurrency = currency.code,
            seedCategory = cat,
        )
        save()
        return snapshot.items
    }

    private fun readInitial(): PosCatalogSnapshot {
        val raw = persistence.read() ?: return PosCatalogSnapshot()
        return runCatching { json.decodeFromString<PosCatalogSnapshot>(raw) }
            .getOrDefault(PosCatalogSnapshot())
    }

    private fun save() {
        runCatching { persistence.write(json.encodeToString(snapshot)) }
    }

    companion object {
        private const val PREFS_NAME = "solvelt_pos_catalog"
        private const val KEY_CATALOG_JSON = "catalog_v1"

        fun defaultItemsFor(businessCategory: String, currency: FiatCurrency): List<PosCatalogItem> {
            val multiplier = when (currency) {
                FiatCurrency.NGN -> 1_000.0
                FiatCurrency.PHP -> 45.0
                FiatCurrency.MYR -> 3.5
                FiatCurrency.USD -> 1.0
                FiatCurrency.EUR -> 0.92
                FiatCurrency.GBP -> 0.78
            }
            val lower = businessCategory.trim().lowercase()
            val baseTemplates: List<Pair<String, Double>> = when {
                "cafe" in lower || "coffee" in lower || "bakery" in lower -> listOf(
                    "Espresso" to 3.5,
                    "Oat Latte" to 5.5,
                    "Matcha" to 6.0,
                    "Croissant" to 4.5,
                    "Coffee Bag" to 18.0,
                    "Cold Brew" to 5.0,
                )
                "food" in lower || "rest" in lower || "dining" in lower || "kitchen" in lower -> listOf(
                    "House Bowl" to 12.0,
                    "Grill Plate" to 18.0,
                    "Tasting Duo" to 25.0,
                    "Fresh Juice" to 4.5,
                    "Sparkling Water" to 3.0,
                    "Dessert" to 7.0,
                )
                "service" in lower || "consult" in lower || "salon" in lower || "tech" in lower -> listOf(
                    "Quick Consult" to 15.0,
                    "Standard Session" to 35.0,
                    "Priority Support" to 60.0,
                    "Express Setup" to 25.0,
                    "Device Tune-Up" to 20.0,
                    "Audit Pass" to 50.0,
                )
                else -> listOf(
                    "Signature Tee" to 25.0,
                    "Tote Bag" to 12.0,
                    "Travel Flask" to 18.0,
                    "Gift Voucher" to 15.0,
                    "Starter Pack" to 10.0,
                    "VIP Bundle" to 45.0,
                )
            }
            return baseTemplates.mapIndexed { idx, (label, usdBase) ->
                val rawScaled = usdBase * multiplier
                val rounded = when {
                    rawScaled >= 1000.0 -> (kotlin.math.round(rawScaled / 500.0) * 500.0)
                    rawScaled >= 100.0 -> (kotlin.math.round(rawScaled / 10.0) * 10.0)
                    else -> kotlin.math.round(rawScaled * 2.0) / 2.0
                }.coerceAtLeast(1.0)
                PosCatalogItem(
                    id = "seed_${idx + 1}",
                    name = label,
                    priceFiat = rounded,
                    category = businessCategory.ifBlank { "Retail" },
                )
            }
        }
    }

    private class SharedPrefsPersistence(context: Context) : Persistence {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        override fun read(): String? = prefs.getString(KEY_CATALOG_JSON, null)
        override fun write(raw: String) {
            prefs.edit().putString(KEY_CATALOG_JSON, raw).apply()
        }
    }
}
