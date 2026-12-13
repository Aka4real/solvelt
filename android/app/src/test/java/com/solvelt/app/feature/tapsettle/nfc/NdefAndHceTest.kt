package com.solvelt.app.feature.tapsettle.nfc

import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.feature.tapsettle.DEMO_MERCHANT_ADDRESS
import com.solvelt.app.feature.tapsettle.TapSettleUri
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NdefAndHceTest {

    @Test
    fun buildsValidType4NdefUriFileAndReadsViaBothP2Variants() {
        val uri = TapSettleUri.buildSolanaPayUri(
            merchant = DEMO_MERCHANT_ADDRESS,
            usdcAmount = "18.164909",
            usdcMint = ClusterConfig.DEVNET.usdcMint,
            label = "SolVelt",
            memo = "SV-A1B2C3",
        )
        NdefInvoiceStore.setActiveUri(uri)
        val file = NdefInvoiceStore.currentNdefFile()
        val nlen = ((file[0].toInt() and 0xFF) shl 8) or (file[1].toInt() and 0xFF)
        assertEquals(file.size - 2, nlen)
        // Record header: SR=1, TNF=0x01 -> 0xD1, Type='U'
        assertEquals(0xD1.toByte(), file[2])
        assertEquals(0x01.toByte(), file[3])
        assertEquals(0x55.toByte(), file[5])
        assertEquals(0x00.toByte(), file[6]) // URI ID code 0x00 (unabbreviated UTF-8)
        val decodedUri = String(file.copyOfRange(7, file.size), Charsets.UTF_8)
        assertEquals(uri, decodedUri)

        val handler = Type4TagApduHandler { NdefInvoiceStore.currentNdefFile() }

        // 1. SELECT AID D2760000850101
        val selectAid = byteArrayOf(
            0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01, 0x00,
        )
        assertArrayEquals(Type4TagApduHandler.SW_OK, handler.processCommandApdu(selectAid))

        // 2. SELECT CC (E103) with P2 = 0x00 AND read binary
        val selectCcP2Zero = byteArrayOf(0x00, 0xA4.toByte(), 0x00, 0x00, 0x02, 0xE1.toByte(), 0x03)
        assertArrayEquals(Type4TagApduHandler.SW_OK, handler.processCommandApdu(selectCcP2Zero))
        val readCc = handler.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x00, 0x0F))
        assertEquals(17, readCc.size)
        assertArrayEquals(Type4TagApduHandler.CAPABILITY_CONTAINER, readCc.copyOfRange(0, 15))
        assertArrayEquals(Type4TagApduHandler.SW_OK, readCc.copyOfRange(15, 17))

        // 3. SELECT NDEF (E104) with P2 = 0x0C (standard Type 4 Tag reader variant!)
        val selectNdefP20C = byteArrayOf(0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x04)
        assertArrayEquals(Type4TagApduHandler.SW_OK, handler.processCommandApdu(selectNdefP20C))

        // Read 2-byte NLEN, then read payload
        val nlenResp = handler.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x00, 0x02))
        assertArrayEquals(file.copyOfRange(0, 2), nlenResp.copyOfRange(0, 2))
        assertArrayEquals(Type4TagApduHandler.SW_OK, nlenResp.copyOfRange(2, 4))

        val bodyResp = handler.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x02, nlen.toByte()))
        assertTrue(bodyResp.size >= nlen + 2)
        assertArrayEquals(file.copyOfRange(2, file.size), bodyResp.copyOfRange(0, nlen))
        assertArrayEquals(Type4TagApduHandler.SW_OK, bodyResp.copyOfRange(nlen, nlen + 2))

        NdefInvoiceStore.clear()
    }
}
