package com.solvelt.app.core.solana

import com.funkatronics.encoders.Base58
import java.io.ByteArrayOutputStream

/** Hand-rolled legacy transaction serialization, enough for a System Program transfer. */
object TransferTx {
    const val SIGNATURE_LENGTH = 64
    const val PUBKEY_LENGTH = 32
    const val BLOCKHASH_LENGTH = 32

    private const val SYSTEM_PROGRAM_TRANSFER_INDEX = 2

    /**
     * Unsigned legacy transaction (one zeroed signature slot, which the wallet fills) transferring
     * [lamports] from [payer] to [recipient]. Pass the same key for a self-transfer.
     */
    fun buildTransfer(
        payer: ByteArray,
        recipient: ByteArray,
        lamports: Long,
        recentBlockhash: ByteArray,
    ): ByteArray {
        require(payer.size == PUBKEY_LENGTH) { "payer must be 32 bytes" }
        require(recipient.size == PUBKEY_LENGTH) { "recipient must be 32 bytes" }
        require(recentBlockhash.size == BLOCKHASH_LENGTH) { "blockhash must be 32 bytes" }
        require(lamports > 0) { "lamports must be positive" }

        val selfTransfer = payer.contentEquals(recipient)
        // Account order: writable signer (payer), writable non-signer (recipient, if distinct),
        // read-only non-signer (System Program).
        val accounts = buildList {
            add(payer)
            if (!selfTransfer) add(recipient)
            add(ByteArray(PUBKEY_LENGTH)) // System Program 111…1 = 32 zero bytes
        }
        val programIndex = accounts.lastIndex
        val toIndex = if (selfTransfer) 0 else 1

        val message = ByteArrayOutputStream().apply {
            write(1) // numRequiredSignatures
            write(0) // numReadonlySignedAccounts
            write(1) // numReadonlyUnsignedAccounts (System Program)
            writeCompactU16(accounts.size)
            accounts.forEach { write(it) }
            write(recentBlockhash)
            writeCompactU16(1) // one instruction
            write(programIndex)
            writeCompactU16(2) // account indices: from, to
            write(0)
            write(toIndex)
            writeCompactU16(12) // data: u32 instruction index + u64 lamports
            write(le32(SYSTEM_PROGRAM_TRANSFER_INDEX))
            write(le64(lamports))
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            writeCompactU16(1) // one signature slot
            write(ByteArray(SIGNATURE_LENGTH))
            write(message)
        }.toByteArray()
    }

    fun buildSelfTransfer(payerBase58: String, lamports: Long, recentBlockhashBase58: String): ByteArray {
        val payer = Base58.decode(payerBase58)
        return buildTransfer(payer, payer, lamports, Base58.decode(recentBlockhashBase58))
    }

    /** First signature of a (signed) serialized transaction, base58, i.e. the tx id. */
    fun firstSignatureBase58(serializedTx: ByteArray): String {
        // A single-signature tx has a 1-byte compact-u16 count (< 128).
        require(serializedTx.size > 1 + SIGNATURE_LENGTH) { "transaction too short" }
        return Base58.encodeToString(serializedTx.copyOfRange(1, 1 + SIGNATURE_LENGTH))
    }

    private fun ByteArrayOutputStream.writeCompactU16(value: Int) {
        var v = value
        while (true) {
            val low = v and 0x7F
            v = v ushr 7
            if (v == 0) {
                write(low)
                return
            }
            write(low or 0x80)
        }
    }

    private fun le32(v: Int) = ByteArray(4) { i -> (v ushr (8 * i)).toByte() }
    private fun le64(v: Long) = ByteArray(8) { i -> (v ushr (8 * i)).toByte() }
}
