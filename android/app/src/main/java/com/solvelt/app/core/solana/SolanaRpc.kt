package com.solvelt.app.core.solana

import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class SolanaRpcException(message: String) : Exception(message)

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
