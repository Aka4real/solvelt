package com.solvelt.app.core.solana

import com.funkatronics.encoders.Base58
import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure-Kotlin Solana address validation and Program Derived Address (PDA) derivation, matching
 * Solana's `find_program_address` / `@solana/kit`'s `getProgramDerivedAddress`.
 */
object SolanaPda {
    const val PUBKEY_LENGTH = 32
    const val SYSTEM_PROGRAM_ID_BASE58 = "11111111111111111111111111111111"
    const val TOKEN_PROGRAM_ID_BASE58 = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val ASSOCIATED_TOKEN_PROGRAM_ID_BASE58 = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"
    const val SOL_MINT_BASE58 = "So11111111111111111111111111111111111111112"

    val SYSTEM_PROGRAM_ID: ByteArray = ByteArray(PUBKEY_LENGTH)
    val TOKEN_PROGRAM_ID: ByteArray by lazy { Base58.decode(TOKEN_PROGRAM_ID_BASE58) }
    val ASSOCIATED_TOKEN_PROGRAM_ID: ByteArray by lazy { Base58.decode(ASSOCIATED_TOKEN_PROGRAM_ID_BASE58) }

    private val PDA_MARKER = "ProgramDerivedAddress".encodeToByteArray()

    // Ed25519 base field prime p = 2^255 - 19 and curve constant d = -121665 / 121666 mod p.
    private val ED25519_P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val ED25519_D: BigInteger = BigInteger.valueOf(-121665L)
        .multiply(BigInteger.valueOf(121666L).modInverse(ED25519_P))
        .mod(ED25519_P)
    private val SQRT_EXP: BigInteger = ED25519_P.add(BigInteger.valueOf(3L)).shiftRight(3)

    /** Strict Solana public-key check: valid Base58 decoding to exactly 32 bytes. */
    fun isValidSolanaAddress(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.length !in 32..44) return false
        return try {
            Base58.decode(trimmed).size == PUBKEY_LENGTH
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks whether a 32-byte compressed Edwards-y candidate decompresses to a valid point on
     * Ed25519 (`-x^2 + y^2 = 1 + d * x^2 * y^2 (mod p)`). PDAs must NOT lie on the curve.
     */
    fun isOnEd25519Curve(point: ByteArray): Boolean {
        if (point.size != PUBKEY_LENGTH) return false
        val signBit = (point[31].toInt() ushr 7) and 1
        // Convert little-endian 32-byte y with top sign bit cleared to big-endian unsigned integer.
        val yBe = ByteArray(PUBKEY_LENGTH)
        for (i in 0 until PUBKEY_LENGTH) {
            val b = point[PUBKEY_LENGTH - 1 - i].toInt() and 0xFF
            yBe[i] = (if (i == 0) b and 0x7F else b).toByte()
        }
        val y = BigInteger(1, yBe)
        if (y >= ED25519_P) return false

        val y2 = y.multiply(y).mod(ED25519_P)
        val u = y2.subtract(BigInteger.ONE).mod(ED25519_P)
        val v = ED25519_D.multiply(y2).add(BigInteger.ONE).mod(ED25519_P)
        val x2 = u.multiply(v.modInverse(ED25519_P)).mod(ED25519_P)

        if (x2 == BigInteger.ZERO) {
            return signBit == 0
        }

        val x = x2.modPow(SQRT_EXP, ED25519_P)
        val sq = x.multiply(x).mod(ED25519_P)
        return sq == x2 || sq.add(x2).mod(ED25519_P) == BigInteger.ZERO
    }

    /** Derives `(address, bump)` matching `Pubkey::find_program_address` (bump 255 down to 0). */
    fun findProgramAddress(seeds: List<ByteArray>, programId: ByteArray): Pair<ByteArray, Int> {
        require(programId.size == PUBKEY_LENGTH) { "programId must be 32 bytes" }
        val md = MessageDigest.getInstance("SHA-256")
        for (bump in 255 downTo 0) {
            md.reset()
            for (seed in seeds) {
                require(seed.size <= 32) { "PDA seed exceeds 32 bytes" }
                md.update(seed)
            }
            md.update(bump.toByte())
            md.update(programId)
            md.update(PDA_MARKER)
            val candidate = md.digest()
            if (!isOnEd25519Curve(candidate)) {
                return candidate to bump
            }
        }
        throw IllegalStateException("Unable to find viable program derived address bump")
    }

    /** Derives the canonical SPL Associated Token Account (ATA) for [owner] and [mint]. */
    fun findAssociatedTokenAddress(owner: ByteArray, mint: ByteArray): ByteArray {
        require(owner.size == PUBKEY_LENGTH) { "owner must be 32 bytes" }
        require(mint.size == PUBKEY_LENGTH) { "mint must be 32 bytes" }
        return findProgramAddress(
            seeds = listOf(owner, TOKEN_PROGRAM_ID, mint),
            programId = ASSOCIATED_TOKEN_PROGRAM_ID,
        ).first
    }

    /** Base58 helper for [findAssociatedTokenAddress]. */
    fun findAssociatedTokenAddress(ownerBase58: String, mintBase58: String): String {
        val ata = findAssociatedTokenAddress(Base58.decode(ownerBase58), Base58.decode(mintBase58))
        return Base58.encodeToString(ata)
    }
}
