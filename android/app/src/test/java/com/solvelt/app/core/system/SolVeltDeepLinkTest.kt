package com.solvelt.app.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SolVeltDeepLinkTest {

    @Test
    fun `parses Quick Settings tiles, launcher shortcuts, and Pulse rebalance links`() {
        assertEquals(SolVeltDeepLinkTarget.PosTerminal, SolVeltDeepLinkRouter.parse("solvelt://pos"))
        assertEquals(SolVeltDeepLinkTarget.PosTerminal, SolVeltDeepLinkRouter.parse("SOLVELT://POS"))
        assertEquals(SolVeltDeepLinkTarget.ScanToPay, SolVeltDeepLinkRouter.parse("solvelt://scan-pay"))
        assertEquals(SolVeltDeepLinkTarget.LensRugScanner, SolVeltDeepLinkRouter.parse("solvelt://xray"))
        assertEquals(SolVeltDeepLinkTarget.PulseHub, SolVeltDeepLinkRouter.parse("solvelt://pulse"))

        val mint = "Xs7ZdzSHLU9ftNJsii5fCeJhoRWSC32SQGzGQtePxNu"
        assertEquals(
            SolVeltDeepLinkTarget.RebalanceMint(mint),
            SolVeltDeepLinkRouter.parse("solvelt://rebalance?mint=$mint"),
        )
    }

    @Test
    fun `rejects invalid schemes, unknown hosts, and malformed mint queries`() {
        assertNull(SolVeltDeepLinkRouter.parse(null))
        assertNull(SolVeltDeepLinkRouter.parse("   "))
        assertNull(SolVeltDeepLinkRouter.parse("https://solvelt.app/pos"))
        assertNull(SolVeltDeepLinkRouter.parse("solvelt://unknown"))
        assertNull(SolVeltDeepLinkRouter.parse("solvelt://rebalance"))
        assertNull(SolVeltDeepLinkRouter.parse("solvelt://rebalance?mint=tooshort"))
    }
}
