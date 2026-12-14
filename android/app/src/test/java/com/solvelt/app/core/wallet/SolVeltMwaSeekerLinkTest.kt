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
    fun `resolve throws NO_WALLET_FOUND when zero MWA wallets are installed`() {
        try {
            WalletTargetResolver.resolve(
                firstConnectWalletBaseUri = "https://connect.solanamobile.com",
                walletUriBase = null,
                installedMwaPackages = emptySet(),
                resolveAppLinkPackage = { null },
            )
            fail("Expected SeekerConnectException(NO_WALLET_FOUND)")
        } catch (e: SeekerConnectException) {
            assertEquals(Code.NO_WALLET_FOUND, e.code)
        }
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
