package com.solvelt.app.core.solana

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TransferTxTest {
    private val payer = ByteArray(32) { (it + 1).toByte() }
    private val blockhash = ByteArray(32) { (100 + it).toByte() }

    @Test
    fun selfTransferHasExpectedLayout() {
        val tx = TransferTx.buildTransfer(payer, payer, 100_000L, blockhash)

        var o = 0
        assertEquals(1, tx[o++].toInt()) // one signature slot
        assertArrayEquals(ByteArray(64), tx.copyOfRange(o, o + 64)) // zeroed placeholder
        o += 64
        assertEquals(1, tx[o++].toInt()) // numRequiredSignatures
        assertEquals(0, tx[o++].toInt()) // numReadonlySigned
        assertEquals(1, tx[o++].toInt()) // numReadonlyUnsigned
        assertEquals(2, tx[o++].toInt()) // payer + System Program
        assertArrayEquals(payer, tx.copyOfRange(o, o + 32)); o += 32
        assertArrayEquals(ByteArray(32), tx.copyOfRange(o, o + 32)); o += 32
        assertArrayEquals(blockhash, tx.copyOfRange(o, o + 32)); o += 32
        assertEquals(1, tx[o++].toInt()) // one instruction
        assertEquals(1, tx[o++].toInt()) // program id index
        assertEquals(2, tx[o++].toInt()) // two account indices
        assertEquals(0, tx[o++].toInt()) // from
        assertEquals(0, tx[o++].toInt()) // to (self)
        assertEquals(12, tx[o++].toInt()) // data length
        assertArrayEquals(byteArrayOf(2, 0, 0, 0), tx.copyOfRange(o, o + 4)); o += 4 // Transfer
        // 100_000 = 0x0186A0 little-endian
        assertArrayEquals(byteArrayOf(0xA0.toByte(), 0x86.toByte(), 0x01, 0, 0, 0, 0, 0), tx.copyOfRange(o, o + 8)); o += 8
        assertEquals(tx.size, o)
    }

    @Test
    fun distinctRecipientAddsAccount() {
        val to = ByteArray(32) { 9 }
        val tx = TransferTx.buildTransfer(payer, to, 1L, blockhash)
        // 1 + 64 sig slot, 3 header bytes, then account count
        assertEquals(3, tx[1 + 64 + 3].toInt())
    }

    @Test
    fun firstSignatureIsReadBackFromSignedBytes() {
        val tx = TransferTx.buildTransfer(payer, payer, 1L, blockhash)
        val sig = ByteArray(64) { 7 }
        sig.copyInto(tx, destinationOffset = 1)
        assertEquals(
            com.funkatronics.encoders.Base58.encodeToString(sig),
            TransferTx.firstSignatureBase58(tx),
        )
    }
}
