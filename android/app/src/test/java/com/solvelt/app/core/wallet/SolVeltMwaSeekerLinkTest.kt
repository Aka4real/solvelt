package com.solvelt.app.core.wallet

import com.solana.mobilewalletadapter.clientlib.protocol.JsonRpc20Client.JsonRpc20RemoteException
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationScenario
import com.solana.mobilewalletadapter.common.ProtocolContract
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectException.Code
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SolVeltMwaSeekerLinkTest {

    @Test
    fun `resolve pins cached walletUriBase when app link resolves to installed MWA wallet`() {
        val target = WalletTargetResolver.resolve(
            firstConnectWalletBaseUri = "https://connect.solanamobile.com",
            walletUriBase = "https://phantom.app/ul/v1",
            installedMwaPackages = setOf("app.phantom", "com.solflare.mobile"),
            resolveAppLinkPackage = { uri ->
                if (uri == "https://phantom.app/ul/v1") "app.phantom" else "com.android.chrome"
            },
        )

        assertEquals("https://phantom.app/ul/v1", target.endpointBaseUri)
        assertEquals("app.phantom", target.walletPackage)
    }

    @Test
    fun `resolve ignores unverified browser handler for firstConnectWalletBaseUri`() {
        val target = WalletTargetResolver.resolve(
            firstConnectWalletBaseUri = "https://connect.solanamobile.com",
            walletUriBase = null,
            installedMwaPackages = setOf("app.phantom", "com.solflare.mobile"),
            resolveAppLinkPackage = { "com.sec.android.app.sbrowser" },
        )

        assertNull(target.endpointBaseUri)
        assertNull(target.walletPackage)
    }

    @Test
    fun `resolve directly targets single installed MWA wallet to bypass chooser`() {
        val target = WalletTargetResolver.resolve(
            firstConnectWalletBaseUri = "https://connect.solanamobile.com",
            walletUriBase = null,
            installedMwaPackages = setOf("app.phantom"),
            resolveAppLinkPackage = { "com.android.chrome" },
        )

        assertNull(target.endpointBaseUri)
        assertEquals("app.phantom", target.walletPackage)
    }

    @Test
    fun `resolve uses chooser when multiple MWA wallets exist and no app link matches`() {
        val target = WalletTargetResolver.resolve(
            firstConnectWalletBaseUri = "https://connect.solanamobile.com",
            walletUriBase = null,
            installedMwaPackages = setOf("app.phantom", "com.solflare.mobile"),
            resolveAppLinkPackage = { null },
        )

        assertNull(target.endpointBaseUri)
        assertNull(target.walletPackage)
    }

    @Test
    fun `resolve falls back to generic solana-wallet intent when package query returns empty`() {
        val target = WalletTargetResolver.resolve(
            firstConnectWalletBaseUri = "https://connect.solanamobile.com",
            walletUriBase = null,
            installedMwaPackages = emptySet(),
            resolveAppLinkPackage = { null },
        )

        assertNull(target.endpointBaseUri)
        assertNull(target.walletPackage)
    }

    @Test
    fun `grace timers allow singleTask Phantom cold start and trampoline handoff`() {
        assertTrue(AssociationClosePolicy.EARLY_RESULT_GRACE_MS >= 8_000L)
        assertTrue(AssociationClosePolicy.RETURN_TO_APP_GRACE_MS >= 5_000L)
    }

    @Test
    fun `walletErrorCopy gives Phantom-specific Devnet Testnet Mode guidance`() {
        val (title, body) = walletErrorCopy(
            code = Code.SESSION_CLOSED,
            walletLabel = "Phantom",
            isPhantom = true,
            cluster = com.solvelt.app.core.cluster.ClusterConfig.DEVNET,
        )

        assertTrue(title.contains("Closed"))
        assertTrue(body.contains("Phantom"))
        assertTrue(body.contains("Testnet Mode"))
    }

    @Test
    fun `walletErrorCopy names installed wallet instead of Seeker on association failure`() {
        val (title, body) = walletErrorCopy(
            code = Code.ASSOCIATION_FAILED,
            walletLabel = "Phantom",
            isPhantom = true,
            cluster = com.solvelt.app.core.cluster.ClusterConfig.MAINNET,
        )

        assertEquals("Could Not Reach Phantom", title)
        assertTrue(body.contains("Phantom"))
        assertFalse(body.contains("Seeker"))
    }

    @Test
    fun `shouldCloseScenario returns false when early result was followed by wallet taking focus`() {
        assertFalse(
            AssociationClosePolicy.shouldCloseScenario(
                establishedIsDone = false,
                hostIsResumed = true,
                hostWasPaused = true,
                requireUnpaused = true,
            ),
        )
    }

    @Test
    fun `shouldCloseScenario returns true when early result fires and host stays resumed unpaused`() {
        assertTrue(
            AssociationClosePolicy.shouldCloseScenario(
                establishedIsDone = false,
                hostIsResumed = true,
                hostWasPaused = false,
                requireUnpaused = true,
            ),
        )
    }

    @Test
    fun `shouldCloseScenario returns true when wallet had focus and user returned to SolVelt`() {
        assertTrue(
            AssociationClosePolicy.shouldCloseScenario(
                establishedIsDone = false,
                hostIsResumed = true,
                hostWasPaused = true,
                requireUnpaused = false,
            ),
        )
    }

    @Test
    fun `shouldCloseScenario returns false when WebSocket already established or host not resumed`() {
        assertFalse(
            AssociationClosePolicy.shouldCloseScenario(
                establishedIsDone = true,
                hostIsResumed = true,
                hostWasPaused = true,
                requireUnpaused = false,
            ),
        )
        assertFalse(
            AssociationClosePolicy.shouldCloseScenario(
                establishedIsDone = false,
                hostIsResumed = false,
                hostWasPaused = true,
                requireUnpaused = false,
            ),
        )
    }

    @Test
    fun `toSeekerConnectException maps MWA connection, transport, and JSON-RPC failures accurately`() {
        assertEquals(
            Code.ASSOCIATION_FAILED,
            LocalAssociationScenario.ConnectionFailedException("closed").toSeekerConnectException().code,
        )
        assertEquals(Code.SESSION_CLOSED, IOException("eof").toSeekerConnectException().code)
        assertEquals(Code.SESSION_CLOSED, TimeoutException("timeout").toSeekerConnectException().code)
        assertEquals(Code.SESSION_CLOSED, CancellationException("cancelled").toSeekerConnectException().code)

        assertEquals(
            Code.AUTHORIZATION_DECLINED,
            JsonRpc20RemoteException(
                ProtocolContract.ERROR_AUTHORIZATION_FAILED,
                "declined",
                null,
            ).toSeekerConnectException().code,
        )
        assertEquals(
            Code.REQUEST_DECLINED,
            JsonRpc20RemoteException(
                ProtocolContract.ERROR_NOT_SIGNED,
                "not signed",
                null,
            ).toSeekerConnectException().code,
        )
        assertEquals(
            Code.WALLET_ERROR,
            JsonRpc20RemoteException(-32603, "internal", null).toSeekerConnectException().code,
        )
    }
}
