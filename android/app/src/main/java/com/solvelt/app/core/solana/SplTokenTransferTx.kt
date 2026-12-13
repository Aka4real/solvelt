package com.solvelt.app.core.solana

import com.funkatronics.encoders.Base58
import java.io.ByteArrayOutputStream

/**
 * Hand-rolled unsigned legacy Solana transaction builder for SPL token settlements.
 *
 * Emits two atomic instructions:
 * 1. `AssociatedTokenAccount::CreateIdempotent` (`0x01`) for the merchant's USDC ATA so payment
 *    succeeds even when the merchant wallet has never held USDC before.
 * 2. `SplToken::TransferChecked` (`0x0C`) transferring exact [amountRaw] base units with [decimals].
 */
object SplTokenTransferTx {
    private const val ATA_CREATE_IDEMPOTENT_IX: Byte = 1
    private const val TOKEN_TRANSFER_CHECKED_IX: Byte = 12

    private data class AccountMeta(
        val pubkey: ByteArray,
        var isSigner: Boolean,
        var isWritable: Boolean,
    )

    private data class CompiledInstruction(
        val programId: ByteArray,
        val accounts: List<ByteArray>,
        val data: ByteArray,
    )

    fun buildUsdcTransfer(
        payerBase58: String,
        merchantBase58: String,
        usdcMintBase58: String,
        amountRaw: Long,
        recentBlockhashBase58: String,
        decimals: Int = 6,
    ): ByteArray {
        val payer = Base58.decode(payerBase58)
        val merchant = Base58.decode(merchantBase58)
        val mint = Base58.decode(usdcMintBase58)
        val blockhash = Base58.decode(recentBlockhashBase58)
        return buildTokenTransfer(payer, merchant, mint, amountRaw, blockhash, decimals)
    }

    fun buildTokenTransfer(
        payer: ByteArray,
        merchant: ByteArray,
        mint: ByteArray,
        amountRaw: Long,
        recentBlockhash: ByteArray,
        decimals: Int = 6,
    ): ByteArray {
        require(payer.size == SolanaPda.PUBKEY_LENGTH) { "payer must be 32 bytes" }
        require(merchant.size == SolanaPda.PUBKEY_LENGTH) { "merchant must be 32 bytes" }
        require(mint.size == SolanaPda.PUBKEY_LENGTH) { "mint must be 32 bytes" }
        require(recentBlockhash.size == TransferTx.BLOCKHASH_LENGTH) { "blockhash must be 32 bytes" }
        require(amountRaw > 0L) { "amountRaw must be positive" }
        require(decimals in 0..18) { "decimals out of range: $decimals" }

        val sourceAta = SolanaPda.findAssociatedTokenAddress(payer, mint)
        val destAta = SolanaPda.findAssociatedTokenAddress(merchant, mint)

        val accounts = LinkedHashMap<String, AccountMeta>()
        fun register(pubkey: ByteArray, isSigner: Boolean, isWritable: Boolean) {
            val key = Base58.encodeToString(pubkey)
            val existing = accounts[key]
            if (existing == null) {
                accounts[key] = AccountMeta(pubkey, isSigner, isWritable)
            } else {
                existing.isSigner = existing.isSigner || isSigner
                existing.isWritable = existing.isWritable || isWritable
            }
        }

        // Instruction 1: AssociatedTokenAccount::CreateIdempotent
        register(payer, isSigner = true, isWritable = true)
        register(destAta, isSigner = false, isWritable = true)
        register(merchant, isSigner = false, isWritable = false)
        register(mint, isSigner = false, isWritable = false)
        register(SolanaPda.SYSTEM_PROGRAM_ID, isSigner = false, isWritable = false)
        register(SolanaPda.TOKEN_PROGRAM_ID, isSigner = false, isWritable = false)

        // Instruction 2: SplToken::TransferChecked
        register(sourceAta, isSigner = false, isWritable = true)
        register(mint, isSigner = false, isWritable = false)
        register(destAta, isSigner = false, isWritable = true)
        register(payer, isSigner = true, isWritable = true)

        // Program IDs (read-only non-signers)
        register(SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID, isSigner = false, isWritable = false)
        register(SolanaPda.TOKEN_PROGRAM_ID, isSigner = false, isWritable = false)

        val writableSigners = accounts.values.filter { it.isSigner && it.isWritable }
        val readonlySigners = accounts.values.filter { it.isSigner && !it.isWritable }
        val writableNonSigners = accounts.values.filter { !it.isSigner && it.isWritable }
        val readonlyNonSigners = accounts.values.filter { !it.isSigner && !it.isWritable }

        val orderedAccounts = writableSigners + readonlySigners + writableNonSigners + readonlyNonSigners
        val indexByKey = HashMap<String, Int>(orderedAccounts.size)
        orderedAccounts.forEachIndexed { idx, meta ->
            indexByKey[Base58.encodeToString(meta.pubkey)] = idx
        }

        fun idxOf(pubkey: ByteArray): Int =
            indexByKey[Base58.encodeToString(pubkey)]
                ?: error("Account missing from table")

        val transferData = ByteArrayOutputStream(10).apply {
            write(TOKEN_TRANSFER_CHECKED_IX.toInt())
            write(le64(amountRaw))
            write(decimals)
        }.toByteArray()

        val instructions = listOf(
            CompiledInstruction(
                programId = SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID,
                accounts = listOf(
                    payer,
                    destAta,
                    merchant,
                    mint,
                    SolanaPda.SYSTEM_PROGRAM_ID,
                    SolanaPda.TOKEN_PROGRAM_ID,
                ),
                data = byteArrayOf(ATA_CREATE_IDEMPOTENT_IX),
            ),
            CompiledInstruction(
                programId = SolanaPda.TOKEN_PROGRAM_ID,
                accounts = listOf(sourceAta, mint, destAta, payer),
                data = transferData,
            ),
        )

        val message = ByteArrayOutputStream().apply {
            write(writableSigners.size + readonlySigners.size) // numRequiredSignatures
            write(readonlySigners.size) // numReadonlySignedAccounts
            write(readonlyNonSigners.size) // numReadonlyUnsignedAccounts
            writeCompactU16(orderedAccounts.size)
            orderedAccounts.forEach { write(it.pubkey) }
            write(recentBlockhash)
            writeCompactU16(instructions.size)
            for (ix in instructions) {
                write(idxOf(ix.programId))
                writeCompactU16(ix.accounts.size)
                for (acc in ix.accounts) {
                    write(idxOf(acc))
                }
                writeCompactU16(ix.data.size)
                write(ix.data)
            }
        }.toByteArray()

        val sigCount = writableSigners.size + readonlySigners.size
        return ByteArrayOutputStream().apply {
            writeCompactU16(sigCount)
            repeat(sigCount) { write(ByteArray(TransferTx.SIGNATURE_LENGTH)) }
            write(message)
        }.toByteArray()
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

    private fun le64(v: Long) = ByteArray(8) { i -> (v ushr (8 * i)).toByte() }
}
