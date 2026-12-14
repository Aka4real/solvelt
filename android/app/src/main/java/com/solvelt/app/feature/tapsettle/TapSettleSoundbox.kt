package com.solvelt.app.feature.tapsettle

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.UUID

/**
 * Pure JVM-testable spoken receipt and anti-fraud alert phrase builder
 * for the offline TapSettle Counter Soundbox.
 */
object SoundboxPhraseBuilder {
    private val FIAT_CURRENCY_REGEX = Regex("""(RM|₦|\$|€|£|₱)\s*([0-9][0-9,]*(?:\.[0-9]+)?)""")
    private val ATOMIC_AMOUNT_REGEX = Regex("""^\+?\s*([0-9][0-9,]*(?:\.[0-9]+)?)\s*([A-Za-z0-9]+)$""")

    fun normalizeFiatForSpeech(rawFiat: String?): String {
        val text = rawFiat?.trim().orEmpty()
        if (text.isEmpty()) return ""
        val match = FIAT_CURRENCY_REGEX.find(text) ?: return text
        val sym = match.groupValues[1]
        val rawNumber = match.groupValues[2]
        val cleanNumber = if (rawNumber.contains('.')) {
            val trimmed = rawNumber.trimEnd('0').trimEnd('.')
            trimmed.ifEmpty { rawNumber }
        } else {
            rawNumber
        }
        val unit = when (sym) {
            "₦" -> "Naira"
            "$" -> if (cleanNumber == "1") "dollar" else "dollars"
            "€" -> if (cleanNumber == "1") "euro" else "euros"
            "£" -> if (cleanNumber == "1") "pound" else "pounds"
            "₱" -> if (cleanNumber == "1") "peso" else "pesos"
            "RM" -> "ringgit"
            else -> ""
        }
        return "$cleanNumber $unit".trim()
    }

    fun normalizeTokenReceiptForSpeech(receivedDisplay: String): String {
        val trimmed = receivedDisplay.trim().removePrefix("+").trim()
        val match = ATOMIC_AMOUNT_REGEX.matchEntire(trimmed) ?: return trimmed
        val numStr = match.groupValues[1]
        val sym = match.groupValues[2].uppercase(Locale.US)
        val rounded = numStr.replace(",", "").toDoubleOrNull()?.let { v ->
            String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        } ?: numStr
        return "$rounded $sym"
    }

    fun buildPaidAnnouncement(
        fiatDisplay: String?,
        receivedDisplay: String,
        merchantLabel: String = "",
        itemNote: String = "",
    ): String {
        val fiatSpoken = normalizeFiatForSpeech(fiatDisplay)
        val tokenSpoken = normalizeTokenReceiptForSpeech(receivedDisplay)
        val amountClause = if (fiatSpoken.isNotBlank()) {
            "$fiatSpoken, $tokenSpoken received"
        } else {
            "$tokenSpoken received"
        }
        val contextClause = when {
            itemNote.isNotBlank() -> " for ${itemNote.trim()}"
            merchantLabel.isNotBlank() && !merchantLabel.equals("SolVelt Merchant", ignoreCase = true) ->
                " for ${merchantLabel.trim()}"
            else -> ""
        }
        return "Payment verified on chain. $amountClause$contextClause."
    }

    fun buildAlertAnnouncement(isUnderpaid: Boolean): String = if (isUnderpaid) {
        "Alert. Underpaid transaction detected. Do not release goods."
    } else {
        "Alert. Payment failed on chain. Do not release goods."
    }

    fun buildTestAnnouncement(): String =
        "SolVelt Soundbox active. Verified on chain voice alerts are ready."
}

/**
 * Offline Android Text-to-Speech + procedural ToneGenerator settlement chime.
 * Strictly triggered after real on-chain balance-delta verification completes.
 */
class TapSettleSoundbox(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var ttsReady = false

    @Volatile
    private var shutDown = false

    private var pendingPhrase: String? = null
    private var pendingTimestampMs: Long = 0L

    private var tts: TextToSpeech? = runCatching {
        TextToSpeech(appContext) { status ->
            if (shutDown) return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.03f)
                ttsReady = true
                val queued = pendingPhrase
                val ageMs = System.currentTimeMillis() - pendingTimestampMs
                if (queued != null && ageMs <= 8_000L) {
                    pendingPhrase = null
                    speakInternal(queued)
                }
            }
        }
    }.getOrNull()

    fun announcePaid(
        fiatDisplay: String?,
        receivedDisplay: String,
        merchantLabel: String = "",
        itemNote: String = "",
    ) {
        if (shutDown) return
        playChime(isError = false)
        speakWithDelay(
            phrase = SoundboxPhraseBuilder.buildPaidAnnouncement(
                fiatDisplay = fiatDisplay,
                receivedDisplay = receivedDisplay,
                merchantLabel = merchantLabel,
                itemNote = itemNote,
            ),
            delayMs = 260L,
        )
    }

    fun announceAlert(isUnderpaid: Boolean) {
        if (shutDown) return
        playChime(isError = true)
        speakWithDelay(
            phrase = SoundboxPhraseBuilder.buildAlertAnnouncement(isUnderpaid = isUnderpaid),
            delayMs = 340L,
        )
    }

    fun announceTest() {
        if (shutDown) return
        playChime(isError = false)
        speakWithDelay(SoundboxPhraseBuilder.buildTestAnnouncement(), delayMs = 240L)
    }

    private fun playChime(isError: Boolean) {
        runCatching {
            val gen = ToneGenerator(AudioManager.STREAM_MUSIC, if (isError) 95 else 85)
            val tone = if (isError) ToneGenerator.TONE_SUP_ERROR else ToneGenerator.TONE_PROP_ACK
            val durationMs = if (isError) 360 else 220
            gen.startTone(tone, durationMs)
            mainHandler.postDelayed({ runCatching { gen.release() } }, durationMs + 180L)
        }
    }

    private fun speakWithDelay(phrase: String, delayMs: Long) {
        mainHandler.postDelayed({
            if (shutDown) return@postDelayed
            if (ttsReady) {
                speakInternal(phrase)
            } else {
                pendingPhrase = phrase
                pendingTimestampMs = System.currentTimeMillis()
            }
        }, delayMs)
    }

    private fun speakInternal(phrase: String) {
        runCatching {
            tts?.speak(
                phrase,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "sv_soundbox_${UUID.randomUUID()}",
            )
        }
    }

    fun shutdown() {
        shutDown = true
        ttsReady = false
        pendingPhrase = null
        mainHandler.removeCallbacksAndMessages(null)
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
