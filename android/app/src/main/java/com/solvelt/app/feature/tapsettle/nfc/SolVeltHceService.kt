package com.solvelt.app.feature.tapsettle.nfc

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

/**
 * Pure-Kotlin NFC Forum Type 4 Tag APDU state machine.
 * Handles `SELECT AID (D2760000850101)`, `SELECT EF (E103/E104)` accepting both `P2 = 0x00` and
 * `P2 = 0x0C`, and `READ BINARY` over the CC and active NDEF URI files.
 */
class Type4TagApduHandler(
    private val ndefFileProvider: () -> ByteArray,
) {
    private enum class SelectedFile {
        NONE,
        CC,
        NDEF,
    }

    private var aidSelected = false
    private var selectedFile = SelectedFile.NONE

    fun reset() {
        aidSelected = false
        selectedFile = SelectedFile.NONE
    }

    fun processCommandApdu(commandApdu: ByteArray?): ByteArray {
        if (commandApdu == null || commandApdu.size < 4) {
            return SW_WRONG_LENGTH
        }

        val cla = commandApdu[0].toInt() and 0xFF
        val ins = commandApdu[1].toInt() and 0xFF
        val p1 = commandApdu[2].toInt() and 0xFF
        val p2 = commandApdu[3].toInt() and 0xFF

        if (cla != 0x00) {
            return SW_CLA_NOT_SUPPORTED
        }

        return when (ins) {
            INS_SELECT -> handleSelect(commandApdu, p1, p2)
            INS_READ_BINARY -> handleReadBinary(commandApdu, p1, p2)
            else -> SW_INS_NOT_SUPPORTED
        }
    }

    private fun handleSelect(apdu: ByteArray, p1: Int, p2: Int): ByteArray {
        if (apdu.size < 5) return SW_WRONG_LENGTH
        val lc = apdu[4].toInt() and 0xFF
        if (apdu.size < 5 + lc) return SW_WRONG_LENGTH
        val data = apdu.copyOfRange(5, 5 + lc)

        // Select NDEF Tag Application AID: P1=0x04, P2=0x00
        if (p1 == 0x04 && p2 == 0x00) {
            return if (data.contentEquals(NDEF_AID)) {
                aidSelected = true
                selectedFile = SelectedFile.NONE
                SW_OK
            } else {
                SW_FILE_NOT_FOUND
            }
        }

        // Select EF (Capability Container E103 or NDEF File E104): allow both P2=0x00 and P2=0x0C
        if (p1 == 0x00 && (p2 == 0x00 || p2 == 0x0C)) {
            if (!aidSelected) return SW_CONDITIONS_NOT_SATISFIED
            if (lc != 2) return SW_WRONG_LENGTH
            return when {
                data.contentEquals(FID_CC) -> {
                    selectedFile = SelectedFile.CC
                    SW_OK
                }
                data.contentEquals(FID_NDEF) -> {
                    selectedFile = SelectedFile.NDEF
                    SW_OK
                }
                else -> SW_FILE_NOT_FOUND
            }
        }

        return SW_INCORRECT_P1P2
    }

    private fun handleReadBinary(apdu: ByteArray, p1: Int, p2: Int): ByteArray {
        val fileBytes = when (selectedFile) {
            SelectedFile.CC -> CAPABILITY_CONTAINER
            SelectedFile.NDEF -> ndefFileProvider()
            SelectedFile.NONE -> return SW_CONDITIONS_NOT_SATISFIED
        }

        val offset = (p1 shl 8) or p2
        val requestedLen = if (apdu.size >= 5) {
            val le = apdu[4].toInt() and 0xFF
            if (le == 0) 256 else le
        } else {
            return SW_WRONG_LENGTH
        }

        if (offset > fileBytes.size) {
            return SW_INCORRECT_P1P2
        }

        val available = fileBytes.size - offset
        val sliceLen = minOf(requestedLen, available)
        val response = ByteArray(sliceLen + 2)
        if (sliceLen > 0) {
            fileBytes.copyInto(response, destinationOffset = 0, startIndex = offset, endIndex = offset + sliceLen)
        }
        response[sliceLen] = 0x90.toByte()
        response[sliceLen + 1] = 0x00.toByte()
        return response
    }

    companion object {
        private const val INS_SELECT = 0xA4
        private const val INS_READ_BINARY = 0xB0

        private val NDEF_AID = byteArrayOf(
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
        )
        private val FID_CC = byteArrayOf(0xE1.toByte(), 0x03)
        private val FID_NDEF = byteArrayOf(0xE1.toByte(), 0x04)

        // NFC Forum Type 4 Tag Capability Container (15 bytes)
        val CAPABILITY_CONTAINER = byteArrayOf(
            0x00, 0x0F, // CCLEN = 15
            0x20,       // Mapping Version 2.0
            0x00, 0xFF.toByte(), // MLe = 255
            0x00, 0xFF.toByte(), // MLc = 255
            0x04, 0x06, // NDEF File Control TLV (T=04, L=06)
            0xE1.toByte(), 0x04, // NDEF File ID (E104)
            0x7F, 0xFF.toByte(), // Max NDEF size = 32767 bytes
            0x00,       // Read access: always allowed
            0xFF.toByte(), // Write access: read-only
        )

        val SW_OK = byteArrayOf(0x90.toByte(), 0x00)
        val SW_WRONG_LENGTH = byteArrayOf(0x67, 0x00)
        val SW_CONDITIONS_NOT_SATISFIED = byteArrayOf(0x69, 0x85.toByte())
        val SW_FILE_NOT_FOUND = byteArrayOf(0x6A, 0x82.toByte())
        val SW_INCORRECT_P1P2 = byteArrayOf(0x6A, 0x86.toByte())
        val SW_INS_NOT_SUPPORTED = byteArrayOf(0x6D, 0x00)
        val SW_CLA_NOT_SUPPORTED = byteArrayOf(0x6E, 0x00)
    }
}

/**
 * Conditional Host Card Emulation service exposing active TapSettle invoices as NFC Type 4 NDEF URIs.
 * Never initialized directly on emulators or devices without `NfcAdapter.getDefaultAdapter(context)`.
 */
class SolVeltHceService : HostApduService() {
    private val apduHandler = Type4TagApduHandler { NdefInvoiceStore.currentNdefFile() }

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray =
        apduHandler.processCommandApdu(commandApdu)

    override fun onDeactivated(reason: Int) {
        apduHandler.reset()
    }
}
