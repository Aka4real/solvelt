package com.solvelt.app.core.solana

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.VerifyReceiptStatus
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SolanaRpcReceiptTest {

    private val merchant = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
    private val payer = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
    private val fillerA = "11111111111111111111111111111111"
    private val fillerB = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    private val signature = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW"

    @Test
    fun `legacy SOL transaction with string and object accountKeys computes PAID delta`() {
        val tx = JSONObject()
            .put("slot", 401L)
            .put("blockTime", 1_760_000_000L)
            .put(
                "transaction",
                JSONObject().put(
                    "message",
                    JSONObject().put(
                        "accountKeys",
                        JSONArray()
                            .put(JSONObject().put("pubkey", payer))
                            .put(merchant),
                    ),
                ),
            )
            .put(
                "meta",
                JSONObject()
                    .put("err", JSONObject.NULL)
                    .put("preBalances", JSONArray().put(2_000_000_000L).put(500_000L))
                    .put("postBalances", JSONArray().put(1_499_995_000L).put(500_500_000L)),
            )

        val receipt = SolanaRpc.evaluateParsedTransactionJson(
            tx = tx,
            signature = signature,
            merchantPubkey = merchant,
            expectedMint = SolanaPda.SOL_MINT_BASE58,
            minExpectedAtomic = "500000000",
            cluster = ClusterConfig.DEVNET,
        )

        assertEquals(VerifyReceiptStatus.PAID, receipt.status)
        assertEquals("500000000", receipt.receivedAtomic)
        assertEquals("0", receipt.shortfallAtomic)
        assertEquals(401L, receipt.slot)
    }

    @Test
    fun `v0 transaction resolves SOL delta for merchant in loadedAddresses writable`() {
        val tx = JSONObject()
            .put("slot", 502L)
            .put("blockTime", 1_760_000_010L)
            .put(
                "transaction",
                JSONObject().put(
                    "message",
                    JSONObject().put(
                        "accountKeys",
                        JSONArray()
                            .put(JSONObject().put("pubkey", payer))
                            .put(JSONObject().put("pubkey", fillerA)),
                    ),
                ),
            )
            .put(
                "meta",
                JSONObject()
                    .put("err", JSONObject.NULL)
                    .put(
                        "loadedAddresses",
                        JSONObject()
                            .put("writable", JSONArray().put(merchant))
                            .put("readonly", JSONArray().put(fillerB)),
                    )
                    .put("preBalances", JSONArray().put(3_000_000_000L).put(0L).put(1_000_000L).put(1L))
                    .put("postBalances", JSONArray().put(2_749_995_000L).put(0L).put(251_000_000L).put(1L)),
            )

        val receipt = SolanaRpc.evaluateParsedTransactionJson(
            tx = tx,
            signature = signature,
            merchantPubkey = merchant,
            expectedMint = SolanaPda.SOL_MINT_BASE58,
            minExpectedAtomic = "250000000",
            cluster = ClusterConfig.MAINNET,
        )

        assertEquals(VerifyReceiptStatus.PAID, receipt.status)
        assertEquals("250000000", receipt.receivedAtomic)
        assertEquals("0", receipt.shortfallAtomic)
        assertEquals(502L, receipt.slot)
    }

    @Test
    fun `v0 transaction resolves SOL delta for merchant in loadedAddresses readonly after writable offset`() {
        val tx = JSONObject()
            .put("slot", 603L)
            .put("blockTime", 1_760_000_020L)
            .put(
                "transaction",
                JSONObject().put(
                    "message",
                    JSONObject().put(
                        "accountKeys",
                        JSONArray()
                            .put(payer)
                            .put(fillerA),
                    ),
                ),
            )
            .put(
                "meta",
                JSONObject()
                    .put("err", JSONObject.NULL)
                    .put(
                        "loadedAddresses",
                        JSONObject()
                            .put("writable", JSONArray().put(fillerB))
                            .put("readonly", JSONArray().put(merchant)),
                    )
                    // Index order: [payer(0), fillerA(1), fillerB(2), merchant(3)]
                    .put("preBalances", JSONArray().put(2_000_000_000L).put(0L).put(10L).put(100_000L))
                    .put("postBalances", JSONArray().put(1_899_995_000L).put(0L).put(10L).put(180_000L)),
            )

        val receipt = SolanaRpc.evaluateParsedTransactionJson(
            tx = tx,
            signature = signature,
            merchantPubkey = merchant,
            expectedMint = SolanaPda.SOL_MINT_BASE58,
            minExpectedAtomic = "100000",
            cluster = ClusterConfig.DEVNET,
        )

        assertEquals(VerifyReceiptStatus.UNDERPAID, receipt.status)
        assertEquals("80000", receipt.receivedAtomic)
        assertEquals("20000", receipt.shortfallAtomic)
        assertEquals(603L, receipt.slot)
    }

    @Test
    fun `SPL token transaction sums owner mint balances for delta and marks PAID`() {
        val devnetUsdc = ClusterConfig.DEVNET.usdcMint
        val tx = JSONObject()
            .put("slot", 704L)
            .put("blockTime", 1_760_000_030L)
            .put(
                "meta",
                JSONObject()
                    .put("err", JSONObject.NULL)
                    .put(
                        "preTokenBalances",
                        JSONArray()
                            .put(tokenBalance(owner = merchant, mint = devnetUsdc, amount = "2000000"))
                            .put(tokenBalance(owner = merchant, mint = fillerB, amount = "9999999"))
                            .put(tokenBalance(owner = payer, mint = devnetUsdc, amount = "10000000")),
                    )
                    .put(
                        "postTokenBalances",
                        JSONArray()
                            .put(tokenBalance(owner = merchant, mint = devnetUsdc, amount = "7500000"))
                            .put(tokenBalance(owner = merchant, mint = devnetUsdc, amount = "500000"))
                            .put(tokenBalance(owner = merchant, mint = fillerB, amount = "9999999"))
                            .put(tokenBalance(owner = payer, mint = devnetUsdc, amount = "4000000")),
                    ),
            )

        val receipt = SolanaRpc.evaluateParsedTransactionJson(
            tx = tx,
            signature = signature,
            merchantPubkey = merchant,
            expectedMint = devnetUsdc,
            minExpectedAtomic = "6000000",
            cluster = ClusterConfig.DEVNET,
        )

        assertEquals(VerifyReceiptStatus.PAID, receipt.status)
        assertEquals("6000000", receipt.receivedAtomic)
        assertEquals("0", receipt.shortfallAtomic)
        assertEquals(704L, receipt.slot)
    }

    private fun tokenBalance(owner: String, mint: String, amount: String): JSONObject =
        JSONObject()
            .put("owner", owner)
            .put("mint", mint)
            .put("uiTokenAmount", JSONObject().put("amount", amount))
}
