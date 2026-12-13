package com.solvelt.app.core.solana

import com.funkatronics.encoders.Base58
import com.solvelt.app.core.cluster.ClusterConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SplTokenTransferTxTest {
    private val payer = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
    private val merchant = "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY"
    private val blockhash = "11111111111111111111111111111111"

    private data class ParsedTx(
        val numRequiredSigs: Int,
        val numReadonlySigned: Int,
        val numReadonlyUnsigned: Int,
        val accounts: List<ByteArray>,
        val recentBlockhash: ByteArray,
        val instructions: List<Triple<Int, IntArray, ByteArray>>,
    )

    private fun parseLegacyTx(tx: ByteArray): ParsedTx {
        var o = 0
        val sigCount = tx[o++].toInt() and 0xFF
        assertEquals(1, sigCount)
        assertArrayEquals(ByteArray(64), tx.copyOfRange(o, o + 64))
        o += 64

        val numReq = tx[o++].toInt() and 0xFF
        val numRoSigned = tx[o++].toInt() and 0xFF
        val numRoUnsigned = tx[o++].toInt() and 0xFF
        val accountCount = tx[o++].toInt() and 0xFF
        val accounts = (0 until accountCount).map {
            val slice = tx.copyOfRange(o, o + 32)
            o += 32
            slice
        }
        val bh = tx.copyOfRange(o, o + 32)
        o += 32

        val ixCount = tx[o++].toInt() and 0xFF
        val instructions = (0 until ixCount).map {
            val progIdx = tx[o++].toInt() and 0xFF
            val accLen = tx[o++].toInt() and 0xFF
            val accIndices = IntArray(accLen) { tx[o++].toInt() and 0xFF }
            val dataLen = tx[o++].toInt() and 0xFF
            val data = tx.copyOfRange(o, o + dataLen)
            o += dataLen
            Triple(progIdx, accIndices, data)
        }
        assertEquals(tx.size, o)
        return ParsedTx(numReq, numRoSigned, numRoUnsigned, accounts, bh, instructions)
    }

    @Test
    fun buildsAtomicCreateIdempotentAndTransferCheckedOnDevnetUsdc() {
        val amountRaw = 18_164_909L
        val tx = SplTokenTransferTx.buildUsdcTransfer(
            payerBase58 = payer,
            merchantBase58 = merchant,
            usdcMintBase58 = ClusterConfig.DEVNET.usdcMint,
            amountRaw = amountRaw,
            recentBlockhashBase58 = blockhash,
        )

        val parsed = parseLegacyTx(tx)
        assertEquals(1, parsed.numRequiredSigs)
        assertEquals(0, parsed.numReadonlySigned)
        assertEquals(2, parsed.instructions.size)

        // Instruction 0: AssociatedTokenAccount::CreateIdempotent [0x01]
        val (ataProgIdx, ataAccounts, ataData) = parsed.instructions[0]
        assertEquals(
            SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID_BASE58,
            Base58.encodeToString(parsed.accounts[ataProgIdx]),
        )
        assertEquals(6, ataAccounts.size)
        assertArrayEquals(byteArrayOf(1), ataData)
        assertEquals(
            "9AH7dX3sLHKCACghHKtnk3r51zTgpe7NmZcxmxGqM8VS",
            Base58.encodeToString(parsed.accounts[ataAccounts[1]]),
        )

        // Instruction 1: SplToken::TransferChecked [0x0C, le64(amountRaw), 6]
        val (tokProgIdx, tokAccounts, tokData) = parsed.instructions[1]
        assertEquals(
            SolanaPda.TOKEN_PROGRAM_ID_BASE58,
            Base58.encodeToString(parsed.accounts[tokProgIdx]),
        )
        assertEquals(4, tokAccounts.size)
        assertEquals(
            "88JViKyZjnLH9rKBzo6Z15tgB3hMaHPcHygydZxu1hsF",
            Base58.encodeToString(parsed.accounts[tokAccounts[0]]),
        )
        assertEquals(
            ClusterConfig.DEVNET.usdcMint,
            Base58.encodeToString(parsed.accounts[tokAccounts[1]]),
        )
        assertEquals(
            "9AH7dX3sLHKCACghHKtnk3r51zTgpe7NmZcxmxGqM8VS",
            Base58.encodeToString(parsed.accounts[tokAccounts[2]]),
        )
        assertEquals(payer, Base58.encodeToString(parsed.accounts[tokAccounts[3]]))

        assertEquals(10, tokData.size)
        assertEquals(12, tokData[0].toInt() and 0xFF)
        assertEquals(6, tokData[9].toInt() and 0xFF)
        var decodedAmount = 0L
        for (i in 0 until 8) {
            decodedAmount = decodedAmount or ((tokData[1 + i].toLong() and 0xFF) shl (8 * i))
        }
        assertEquals(amountRaw, decodedAmount)
    }

    @Test
    fun deduplicatesAccountsWhenMerchantEqualsPayer() {
        val tx = SplTokenTransferTx.buildUsdcTransfer(
            payerBase58 = payer,
            merchantBase58 = payer,
            usdcMintBase58 = ClusterConfig.MAINNET.usdcMint,
            amountRaw = 1_000_000L,
            recentBlockhashBase58 = blockhash,
        )
        val parsed = parseLegacyTx(tx)
        val encoded = parsed.accounts.map { Base58.encodeToString(it) }
        assertEquals(encoded.distinct().size, encoded.size)
        // sourceAta == destAta -> same account index in TransferChecked
        val tokAccounts = parsed.instructions[1].second
        assertEquals(tokAccounts[0], tokAccounts[2])
        assertEquals(ClusterConfig.MAINNET.usdcMint, encoded[tokAccounts[1]])
    }
}
