package com.solvelt.app.core.solana

import com.funkatronics.encoders.Base58
import com.solvelt.app.core.cluster.ClusterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SolanaPdaTest {
    private val wallet1 = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
    private val wallet2 = "G2FAbFQPFa5qKXCetoFZQEvF9BVvCKbvUZvodpVidnoY"

    @Test
    fun matchesSolanaKitDevnetAndMainnetUsdcAtaVectors() {
        assertEquals(
            "88JViKyZjnLH9rKBzo6Z15tgB3hMaHPcHygydZxu1hsF",
            SolanaPda.findAssociatedTokenAddress(wallet1, ClusterConfig.DEVNET.usdcMint),
        )
        assertEquals(
            "7uzu2zatNvzkHGTiLCQMWdZXzQdwimPmXTiYNN6mm3eU",
            SolanaPda.findAssociatedTokenAddress(wallet1, ClusterConfig.MAINNET.usdcMint),
        )
        assertEquals(
            "9AH7dX3sLHKCACghHKtnk3r51zTgpe7NmZcxmxGqM8VS",
            SolanaPda.findAssociatedTokenAddress(wallet2, ClusterConfig.DEVNET.usdcMint),
        )
        assertEquals(
            "9NpcSkRJLwPfCUwNsWaf146DSd9Wze83FLtUfQJtzqCT",
            SolanaPda.findAssociatedTokenAddress(wallet2, ClusterConfig.MAINNET.usdcMint),
        )
    }

    @Test
    fun matchesSolanaKitBumpSeeds() {
        val (_, devnetBump1) = SolanaPda.findProgramAddress(
            seeds = listOf(
                Base58.decode(wallet1),
                SolanaPda.TOKEN_PROGRAM_ID,
                Base58.decode(ClusterConfig.DEVNET.usdcMint),
            ),
            programId = SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID,
        )
        val (_, mainnetBump1) = SolanaPda.findProgramAddress(
            seeds = listOf(
                Base58.decode(wallet1),
                SolanaPda.TOKEN_PROGRAM_ID,
                Base58.decode(ClusterConfig.MAINNET.usdcMint),
            ),
            programId = SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID,
        )
        val (_, devnetBump2) = SolanaPda.findProgramAddress(
            seeds = listOf(
                Base58.decode(wallet2),
                SolanaPda.TOKEN_PROGRAM_ID,
                Base58.decode(ClusterConfig.DEVNET.usdcMint),
            ),
            programId = SolanaPda.ASSOCIATED_TOKEN_PROGRAM_ID,
        )

        assertEquals(255, devnetBump1)
        assertEquals(250, mainnetBump1) // Exercises 5 on-curve rejections before off-curve bump 250
        assertEquals(254, devnetBump2)
    }

    @Test
    fun validatesSolanaAddressesAndCurvePoints() {
        assertTrue(SolanaPda.isValidSolanaAddress(wallet1))
        assertTrue(SolanaPda.isValidSolanaAddress(SolanaPda.SYSTEM_PROGRAM_ID_BASE58))
        assertFalse(SolanaPda.isValidSolanaAddress("not-a-pubkey"))
        assertFalse(SolanaPda.isValidSolanaAddress(""))

        assertTrue(SolanaPda.isOnEd25519Curve(Base58.decode(wallet1)))
        assertFalse(
            SolanaPda.isOnEd25519Curve(
                Base58.decode("7uzu2zatNvzkHGTiLCQMWdZXzQdwimPmXTiYNN6mm3eU"),
            ),
        )
    }
}
