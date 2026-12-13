package com.solvelt.app.feature.tapsettle.nfc

import android.content.Context
import android.nfc.NfcAdapter
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference

/**
 * Thread-safe holder for the currently active TapSettle invoice's NFC Forum Type 4 NDEF payload.
 * Pure Kotlin helpers allow full JVM unit testing without Android NFC hardware.
 */
object NdefInvoiceStore {
    private val activeUriRef = AtomicReference<String?>(null)
    private val ndefFileRef = AtomicReference<ByteArray>(buildNdefFile(""))

    fun isNfcHardwareAvailable(context: Context): Boolean =
        runCatching { NfcAdapter.getDefaultAdapter(context) != null }.getOrDefault(false)

    fun setActiveUri(uri: String?) {
        val cleaned = uri?.trim()?.takeIf { it.isNotEmpty() }
        activeUriRef.set(cleaned)
        ndefFileRef.set(buildNdefFile(cleaned.orEmpty()))
    }

    fun clear() = setActiveUri(null)

    fun currentUri(): String? = activeUriRef.get()

    fun currentNdefFile(): ByteArray = ndefFileRef.get()

    /**
     * Builds an NFC Forum Type 4 Tag NDEF file (`[NLEN_HI, NLEN_LO] + NDEF URI Record`).
     * Uses TNF=0x01 (Well-Known), Type='U' (0x55), URI identifier code=0x00 (unabbreviated UTF-8 URI).
     */
    fun buildNdefFile(uri: String): ByteArray {
        val messageBytes = if (uri.isEmpty()) {
            ByteArray(0)
        } else {
            val uriBytes = uri.toByteArray(Charsets.UTF_8)
            val payload = ByteArray(1 + uriBytes.size).apply {
                this[0] = 0x00 // Unabbreviated UTF-8 URI
                uriBytes.copyInto(this, destinationOffset = 1)
            }
            ByteArrayOutputStream().apply {
                if (payload.size <= 255) {
                    write(0xD1) // MB=1, ME=1, CF=0, SR=1, IL=0, TNF=0x01
                    write(0x01) // TYPE_LENGTH = 1 ('U')
                    write(payload.size and 0xFF)
                } else {
                    write(0xC1) // MB=1, ME=1, CF=0, SR=0, IL=0, TNF=0x01
                    write(0x01) // TYPE_LENGTH = 1 ('U')
                    write((payload.size ushr 24) and 0xFF)
                    write((payload.size ushr 16) and 0xFF)
                    write((payload.size ushr 8) and 0xFF)
                    write(payload.size and 0xFF)
                }
                write(0x55) // 'U'
                write(payload)
            }.toByteArray()
        }

        val nlen = messageBytes.size
        require(nlen <= 0xFFFE) { "NDEF payload exceeds Type 4 Tag limit" }
        return ByteArray(2 + nlen).apply {
            this[0] = ((nlen ushr 8) and 0xFF).toByte()
            this[1] = (nlen and 0xFF).toByte()
            if (nlen > 0) {
                messageBytes.copyInto(this, destinationOffset = 2)
            }
        }
    }
}
