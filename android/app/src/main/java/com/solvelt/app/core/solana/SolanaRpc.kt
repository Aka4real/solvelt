package com.solvelt.app.core.solana

import java.net.HttpURLConnection
import java.net.URL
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

    private suspend fun call(method: String, params: JSONArray): Any = withContext(Dispatchers.IO) {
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
            json.get("result")
        } finally {
            conn.disconnect()
        }
    }
}
