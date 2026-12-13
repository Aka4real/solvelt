package com.solvelt.app.core.proxy

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.cluster.PROXY_BASE_URL
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class FiatCurrency(
    val code: String,
    val symbol: String,
    val displayCode: String,
    val presets: List<Long>,
) {
    NGN("ngn", "₦", "NGN", listOf(5_000L, 10_000L, 25_000L, 50_000L)),
    USD("usd", "$", "USD", listOf(5L, 15L, 25L, 50L)),
    EUR("eur", "€", "EUR", listOf(5L, 15L, 25L, 50L)),
    GBP("gbp", "£", "GBP", listOf(5L, 15L, 25L, 50L));

    companion object {
        fun fromCode(code: String?): FiatCurrency? =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
    }
}

enum class SettlementMode(val apiValue: String) {
    DIRECT_USDC("direct_usdc"),
    JUPITER_V2("jupiter_v2");

    companion object {
        fun fromApiValue(value: String): SettlementMode =
            entries.firstOrNull { it.apiValue == value }
                ?: throw ProxyApiException(502, "Unknown settlement mode: $value")
    }
}

enum class VerifyStatus {
    SUBMITTED,
    CONFIRMED,
    PAID,
    FAILED;

    companion object {
        fun fromApiValue(value: String): VerifyStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: throw ProxyApiException(502, "Unknown verify status: $value")
    }
}

data class FiatRatesResponse(
    val usdcRates: Map<FiatCurrency, Double>,
    val solRates: Map<FiatCurrency, Double>,
    val cached: Boolean,
    val fetchedAt: String,
)

data class PosQuoteRequest(
    val cluster: ClusterConfig,
    val merchantAddress: String,
    val payerAddress: String? = null,
    val inputMint: String? = null,
    val inputAmountRaw: String? = null,
    val fiatCurrency: FiatCurrency? = null,
    val fiatAmount: Double? = null,
    val expectedUsdcRaw: String? = null,
    val slippageBps: Int? = null,
)

data class QuotedFiatMeta(
    val currency: FiatCurrency,
    val amount: Double,
    val usdcRate: Double,
)

data class PosQuoteResponse(
    val mode: SettlementMode,
    val cluster: String,
    val usdcMint: String,
    val inputMint: String,
    val outputMint: String,
    val merchantAddress: String,
    val payerAddress: String?,
    val inAmountRaw: String,
    val expectedOutRaw: String?,
    val guaranteedMinUsdcOut: String,
    val guaranteedMinUsdcFormatted: String,
    val slippageBps: Int?,
    val priceImpact: Double?,
    val router: String?,
    val transactionBase64: String?,
    val transactionVersion: Int?,
    val lastValidBlockHeight: String?,
    val requestId: String?,
    val gasless: Boolean,
    val fiat: QuotedFiatMeta?,
    val merchantPreBalanceRaw: String?,
)

data class PosExecuteResponse(
    val status: String,
    val verifiedPaid: Boolean,
    val mode: SettlementMode,
    val cluster: String,
    val signature: String,
    val slot: String?,
    val totalOutputAmount: String?,
    val message: String?,
)

data class PosVerifyResponse(
    val status: VerifyStatus,
    val verifiedPaid: Boolean,
    val confirmed: Boolean,
    val confirmationStatus: String?,
    val cluster: String,
    val usdcMint: String,
    val signature: String,
    val merchantAddress: String,
    val merchantPreBalanceRaw: String,
    val currentBalanceRaw: String,
    val observedDeltaRaw: String,
    val observedDeltaUsdc: String,
    val expectedMinUsdcRaw: String,
    val reason: String?,
)

class ProxyApiException(
    val statusCode: Int,
    message: String,
) : Exception(message)

/**
 * HTTP client for the SolVelt Cloudflare Worker proxy (`proxy/`).
 * Holds zero upstream API keys; only knows [baseUrl].
 */
class SolVeltProxyClient(
    private val baseUrl: String = PROXY_BASE_URL,
) {
    suspend fun fetchFiatRates(): FiatRatesResponse {
        val text = request("GET", "/v1/fiat/rates", body = null)
        return parseFiatRates(text)
    }

    suspend fun requestPosQuote(request: PosQuoteRequest): PosQuoteResponse {
        val body = JSONObject().apply {
            put("cluster", request.cluster.toProxyClusterName())
            put("merchantAddress", request.merchantAddress)
            request.payerAddress?.let { put("payerAddress", it) }
            request.inputMint?.let { put("inputMint", it) }
            request.inputAmountRaw?.let { put("inputAmountRaw", it) }
            request.fiatCurrency?.let { put("fiatCurrency", it.code) }
            request.fiatAmount?.let { put("fiatAmount", it) }
            request.expectedUsdcRaw?.let { put("expectedUsdcRaw", it) }
            request.slippageBps?.let { put("slippageBps", it) }
        }
        val text = request("POST", "/v1/pos/quote", body.toString())
        return parsePosQuote(text)
    }

    suspend fun executePosPayment(
        cluster: ClusterConfig,
        mode: SettlementMode,
        signedTransactionBase64: String,
        requestId: String? = null,
        lastValidBlockHeight: String? = null,
    ): PosExecuteResponse {
        val body = JSONObject().apply {
            put("cluster", cluster.toProxyClusterName())
            put("mode", mode.apiValue)
            put("signedTransaction", signedTransactionBase64)
            requestId?.let { put("requestId", it) }
            lastValidBlockHeight?.let { put("lastValidBlockHeight", it) }
        }
        val text = request("POST", "/v1/pos/execute", body.toString())
        return parsePosExecute(text)
    }

    suspend fun verifyPosPayment(
        cluster: ClusterConfig,
        signature: String,
        merchantAddress: String,
        merchantPreBalanceRaw: String,
        expectedMinUsdcRaw: String,
    ): PosVerifyResponse {
        val body = JSONObject().apply {
            put("cluster", cluster.toProxyClusterName())
            put("signature", signature)
            put("merchantAddress", merchantAddress)
            put("merchantPreBalanceRaw", merchantPreBalanceRaw)
            put("expectedMinUsdcRaw", expectedMinUsdcRaw)
        }
        val text = request("POST", "/v1/pos/verify", body.toString())
        return parsePosVerify(text)
    }

    private suspend fun request(method: String, path: String, body: String?): String =
        withContext(Dispatchers.IO) {
            val cleanBase = baseUrl.trimEnd('/')
            val conn = (URL("$cleanBase$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
            }
            try {
                if (body != null) {
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val errMsg = runCatching {
                        JSONObject(text).optNullableString("error")
                    }.getOrNull()
                    throw ProxyApiException(
                        statusCode = code,
                        message = errMsg ?: "Proxy HTTP $code",
                    )
                }
                text
            } finally {
                conn.disconnect()
            }
        }

    internal companion object {
        fun ClusterConfig.toProxyClusterName(): String =
            if (this == ClusterConfig.MAINNET) "mainnet" else "devnet"

        fun parseFiatRates(jsonText: String): FiatRatesResponse {
            val root = JSONObject(jsonText)
            val rates = root.getJSONObject("rates")
            val usdcObj = rates.getJSONObject("usdc")
            val solObj = rates.getJSONObject("sol")
            val usdcMap = buildMap {
                for (c in FiatCurrency.entries) {
                    val v = usdcObj.optDouble(c.code)
                    if (!v.isNaN() && v > 0.0) put(c, v)
                }
            }
            val solMap = buildMap {
                for (c in FiatCurrency.entries) {
                    val v = solObj.optDouble(c.code)
                    if (!v.isNaN() && v > 0.0) put(c, v)
                }
            }
            return FiatRatesResponse(
                usdcRates = usdcMap,
                solRates = solMap,
                cached = root.optBoolean("cached", false),
                fetchedAt = root.optNullableString("fetchedAt").orEmpty(),
            )
        }

        fun parsePosQuote(jsonText: String): PosQuoteResponse {
            val root = JSONObject(jsonText)
            val fiatObj = root.optJSONObject("fiat")
            val fiatMeta = fiatObj?.let {
                val cur = FiatCurrency.fromCode(it.optNullableString("currency"))
                val amount = it.optDouble("amount")
                val rate = it.optDouble("usdcRate")
                if (cur != null && !amount.isNaN() && !rate.isNaN()) {
                    QuotedFiatMeta(currency = cur, amount = amount, usdcRate = rate)
                } else {
                    null
                }
            }
            val priceImpact = if (root.has("priceImpact") && !root.isNull("priceImpact")) {
                root.optDouble("priceImpact").takeUnless { it.isNaN() }
            } else {
                null
            }
            val slippage = if (root.has("slippageBps") && !root.isNull("slippageBps")) {
                root.optInt("slippageBps")
            } else {
                null
            }
            val txVersion = if (root.has("transactionVersion") && !root.isNull("transactionVersion")) {
                root.optInt("transactionVersion")
            } else {
                null
            }
            return PosQuoteResponse(
                mode = SettlementMode.fromApiValue(root.getString("mode")),
                cluster = root.getString("cluster"),
                usdcMint = root.getString("usdcMint"),
                inputMint = root.getString("inputMint"),
                outputMint = root.getString("outputMint"),
                merchantAddress = root.getString("merchantAddress"),
                payerAddress = root.optNullableString("payerAddress"),
                inAmountRaw = root.getString("inAmountRaw"),
                expectedOutRaw = root.optNullableString("expectedOutRaw"),
                guaranteedMinUsdcOut = root.getString("guaranteedMinUsdcOut"),
                guaranteedMinUsdcFormatted = root.getString("guaranteedMinUsdcFormatted"),
                slippageBps = slippage,
                priceImpact = priceImpact,
                router = root.optNullableString("router"),
                transactionBase64 = root.optNullableString("transaction"),
                transactionVersion = txVersion,
                lastValidBlockHeight = root.optNullableString("lastValidBlockHeight"),
                requestId = root.optNullableString("requestId"),
                gasless = root.optBoolean("gasless", false),
                fiat = fiatMeta,
                merchantPreBalanceRaw = root.optNullableString("merchantPreBalanceRaw"),
            )
        }

        fun parsePosExecute(jsonText: String): PosExecuteResponse {
            val root = JSONObject(jsonText)
            return PosExecuteResponse(
                status = root.getString("status"),
                verifiedPaid = root.optBoolean("verifiedPaid", false),
                mode = SettlementMode.fromApiValue(root.getString("mode")),
                cluster = root.getString("cluster"),
                signature = root.getString("signature"),
                slot = root.optNullableString("slot"),
                totalOutputAmount = root.optNullableString("totalOutputAmount"),
                message = root.optNullableString("message"),
            )
        }

        fun parsePosVerify(jsonText: String): PosVerifyResponse {
            val root = JSONObject(jsonText)
            return PosVerifyResponse(
                status = VerifyStatus.fromApiValue(root.getString("status")),
                verifiedPaid = root.optBoolean("verifiedPaid", false),
                confirmed = root.optBoolean("confirmed", false),
                confirmationStatus = root.optNullableString("confirmationStatus"),
                cluster = root.getString("cluster"),
                usdcMint = root.getString("usdcMint"),
                signature = root.getString("signature"),
                merchantAddress = root.getString("merchantAddress"),
                merchantPreBalanceRaw = root.getString("merchantPreBalanceRaw"),
                currentBalanceRaw = root.getString("currentBalanceRaw"),
                observedDeltaRaw = root.getString("observedDeltaRaw"),
                observedDeltaUsdc = root.getString("observedDeltaUsdc"),
                expectedMinUsdcRaw = root.getString("expectedMinUsdcRaw"),
                reason = root.optNullableString("reason"),
            )
        }

        private fun JSONObject.optNullableString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            val v = optString(key)
            return v.takeIf { it.isNotEmpty() }
        }
    }
}
