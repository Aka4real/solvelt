package com.solvelt.app.core.solana

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.VerifyReceiptResponseDto
import com.solvelt.app.core.network.VerifyReceiptStatus
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class SolanaRpcException(message: String) : Exception(message)

data class SignatureStatusInfo(
    val confirmed: Boolean,
    val error: String?,
    val confirmationStatus: String?,
)

/** Minimal JSON-RPC client. Mainnet URLs point at the SolVelt proxy, never a keyed RPC. */
class SolanaRpc(private val rpcUrl: String) {

    /** Base58 blockhash of the latest `confirmed` block. */
    suspend fun getLatestBlockhash(): String {
        val result = call("getLatestBlockhash", JSONArray().put(JSONObject().put("commitment", "confirmed")))
        return (result as JSONObject).getJSONObject("value").getString("blockhash")
    }

    /** Broadcasts a fully signed transaction. Returns the signature reported by the node. */
    suspend fun sendTransaction(signedTx: ByteArray): String {
        val options = JSONObject()
            .put("encoding", "base64")
            .put("preflightCommitment", "confirmed")
        val params = JSONArray()
            .put(Base64.getEncoder().encodeToString(signedTx))
            .put(options)
        return call("sendTransaction", params) as String
    }

    /** Native SOL balance in lamports for [ownerAddress] at `confirmed` commitment. */
    suspend fun getBalanceLamports(ownerAddress: String): Long {
        val params = JSONArray()
            .put(ownerAddress)
            .put(JSONObject().put("commitment", "confirmed"))
        val result = call("getBalance", params) as? JSONObject ?: return 0L
        return result.optLong("value", 0L)
    }

    /** Sums SPL token base-unit balance for [ownerAddress] and [mintAddress] at `confirmed` commitment. */
    suspend fun getTokenBalanceRaw(ownerAddress: String, mintAddress: String): Long {
        val params = JSONArray()
            .put(ownerAddress)
            .put(JSONObject().put("mint", mintAddress))
            .put(JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed"))
        val result = call("getTokenAccountsByOwner", params) as? JSONObject ?: return 0L
        val accounts = result.optJSONArray("value") ?: return 0L
        var total = 0L
        for (i in 0 until accounts.length()) {
            val amountStr = accounts.optJSONObject(i)
                ?.optJSONObject("account")
                ?.optJSONObject("data")
                ?.optJSONObject("parsed")
                ?.optJSONObject("info")
                ?.optJSONObject("tokenAmount")
                ?.optString("amount")
            val parsed = amountStr?.toLongOrNull()
            if (parsed != null) {
                total += parsed
            }
        }
        return total
    }

    /** Checks confirmation status for [signature] via `getSignatureStatuses`. */
    suspend fun getSignatureStatus(signature: String): SignatureStatusInfo {
        val params = JSONArray()
            .put(JSONArray().put(signature))
            .put(JSONObject().put("searchTransactionHistory", true))
        val result = call("getSignatureStatuses", params) as? JSONObject
        val statusObj = result?.optJSONArray("value")?.optJSONObject(0)
            ?: return SignatureStatusInfo(confirmed = false, error = null, confirmationStatus = null)
        val errObj = statusObj.opt("err")?.takeUnless { it == JSONObject.NULL }
        val confStatus = statusObj.optString("confirmationStatus").takeIf { it.isNotBlank() }
        val confirmed = errObj == null && (confStatus == "confirmed" || confStatus == "finalized")
        return SignatureStatusInfo(
            confirmed = confirmed,
            error = errObj?.toString(),
            confirmationStatus = confStatus,
        )
    }

    /**
     * Direct `getTransaction` fallback strictly for [ClusterConfig.DEVNET] when public Devnet
     * RPC nodes block Cloudflare Workers egress (HTTP 502). Evaluates exact post-minus-pre balance
     * delta for [merchantPubkey] on [expectedMint].
     */
    suspend fun verifyTransactionReceiptDirect(
        signature: String,
        merchantPubkey: String,
        expectedMint: String,
        minExpectedAtomic: String,
        cluster: ClusterConfig,
    ): VerifyReceiptResponseDto {
        val params = JSONArray()
            .put(signature)
            .put(
                JSONObject()
                    .put("commitment", "confirmed")
                    .put("maxSupportedTransactionVersion", 0)
                    .put("encoding", "jsonParsed"),
            )
        val result = callNullable("getTransaction", params) as? JSONObject
        return evaluateParsedTransactionJson(
            tx = result,
            signature = signature,
            merchantPubkey = merchantPubkey,
            expectedMint = expectedMint,
            minExpectedAtomic = minExpectedAtomic,
            cluster = cluster,
        )
    }

    private suspend fun call(method: String, params: JSONArray): Any =
        callNullable(method, params) ?: throw SolanaRpcException("RPC returned null result for $method")

    private suspend fun callNullable(method: String, params: JSONArray): Any? = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 1)
            .put("method", method)
            .put("params", params)
            .toString()

        val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                throw SolanaRpcException("RPC HTTP ${conn.responseCode}: ${text.take(200)}")
            }
            json.optJSONObject("error")?.let {
                throw SolanaRpcException(it.optString("message", "RPC error"))
            }
            json.opt("result")?.takeUnless { it == JSONObject.NULL }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        internal fun evaluateParsedTransactionJson(
            tx: JSONObject?,
            signature: String,
            merchantPubkey: String,
            expectedMint: String,
            minExpectedAtomic: String,
            cluster: ClusterConfig,
        ): VerifyReceiptResponseDto {
            val explorerUrl = cluster.explorerTxUrl(signature)
            val target = minExpectedAtomic.trim().toBigIntegerOrNull() ?: BigInteger.ONE

            val meta = tx?.optJSONObject("meta")
            if (tx == null || meta == null) {
                val slotVal = tx?.optLong("slot")?.takeIf { tx.has("slot") }
                return VerifyReceiptResponseDto(
                    status = VerifyReceiptStatus.PENDING,
                    receivedAtomic = "0",
                    shortfallAtomic = target.toString(),
                    slot = slotVal,
                    confirmedAt = null,
                    explorerUrl = explorerUrl,
                )
            }

            val slot = if (tx.has("slot") && !tx.isNull("slot")) tx.optLong("slot") else null
            val blockTime = if (tx.has("blockTime") && !tx.isNull("blockTime")) tx.optLong("blockTime") else null
            val confirmedAt = blockTime?.let { Instant.ofEpochSecond(it).toString() }

            val err = meta.opt("err")?.takeUnless { it == JSONObject.NULL }
            if (err != null) {
                return VerifyReceiptResponseDto(
                    status = VerifyReceiptStatus.FAILED,
                    receivedAtomic = "0",
                    shortfallAtomic = target.toString(),
                    slot = slot,
                    confirmedAt = confirmedAt,
                    explorerUrl = explorerUrl,
                )
            }

            val delta = if (expectedMint == SolanaPda.SOL_MINT_BASE58) {
                computeSolLamportDelta(tx, meta, merchantPubkey)
            } else {
                val pre = sumMerchantTokenBalances(meta.optJSONArray("preTokenBalances"), merchantPubkey, expectedMint)
                val post = sumMerchantTokenBalances(meta.optJSONArray("postTokenBalances"), merchantPubkey, expectedMint)
                post.subtract(pre)
            }

            val received = if (delta > BigInteger.ZERO) delta else BigInteger.ZERO
            return if (received >= target) {
                VerifyReceiptResponseDto(
                    status = VerifyReceiptStatus.PAID,
                    receivedAtomic = received.toString(),
                    shortfallAtomic = "0",
                    slot = slot,
                    confirmedAt = confirmedAt,
                    explorerUrl = explorerUrl,
                )
            } else {
                VerifyReceiptResponseDto(
                    status = VerifyReceiptStatus.UNDERPAID,
                    receivedAtomic = received.toString(),
                    shortfallAtomic = target.subtract(received).toString(),
                    slot = slot,
                    confirmedAt = confirmedAt,
                    explorerUrl = explorerUrl,
                )
            }
        }

        private fun sumMerchantTokenBalances(
            entries: JSONArray?,
            merchantPubkey: String,
            mint: String,
        ): BigInteger {
            if (entries == null) return BigInteger.ZERO
            var total = BigInteger.ZERO
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                if (entry.optString("owner") == merchantPubkey && entry.optString("mint") == mint) {
                    val amt = entry.optJSONObject("uiTokenAmount")?.optString("amount").orEmpty()
                    val parsed = amt.toBigIntegerOrNull()
                    if (parsed != null) {
                        total = total.add(parsed)
                    }
                }
            }
            return total
        }

        private fun computeSolLamportDelta(
            tx: JSONObject,
            meta: JSONObject,
            merchantPubkey: String,
        ): BigInteger {
            if (merchantPubkey.isEmpty()) return BigInteger.ZERO
            val messageKeys = tx.optJSONObject("transaction")
                ?.optJSONObject("message")
                ?.optJSONArray("accountKeys")
                ?: return BigInteger.ZERO
            val loadedAddresses = meta.optJSONObject("loadedAddresses")
            val writableKeys = loadedAddresses?.optJSONArray("writable")
            val readonlyKeys = loadedAddresses?.optJSONArray("readonly")

            val allKeys = ArrayList<String>(
                messageKeys.length() + (writableKeys?.length() ?: 0) + (readonlyKeys?.length() ?: 0),
            )
            fun appendKeys(array: JSONArray?) {
                if (array == null) return
                for (i in 0 until array.length()) {
                    val raw = array.opt(i)
                    val key = when (raw) {
                        is String -> raw
                        is JSONObject -> raw.optString("pubkey")
                        else -> null
                    }
                    allKeys.add(key.orEmpty())
                }
            }
            appendKeys(messageKeys)
            appendKeys(writableKeys)
            appendKeys(readonlyKeys)

            val targetIdx = allKeys.indexOf(merchantPubkey)
            if (targetIdx < 0) return BigInteger.ZERO
            val preBalances = meta.optJSONArray("preBalances") ?: return BigInteger.ZERO
            val postBalances = meta.optJSONArray("postBalances") ?: return BigInteger.ZERO
            val pre = preBalances.opt(targetIdx)?.toString()?.toBigIntegerOrNull() ?: return BigInteger.ZERO
            val post = postBalances.opt(targetIdx)?.toString()?.toBigIntegerOrNull() ?: return BigInteger.ZERO
            return post.subtract(pre)
        }
    }
}
