package com.solvelt.app.feature.lensrug

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Decodes Solana token mints from shared screenshots (`ACTION_SEND` image MIME types) using
 * `ContentResolver` type validation + ML Kit (`InputImage.fromFilePath`), never trusting sender filenames.
 */
object ShareImageMintDecoder {

    suspend fun extractMintFromSharedImage(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val mimeType = context.contentResolver.getType(uri)
        if (mimeType != null && !mimeType.startsWith("image/", ignoreCase = true)) {
            throw IllegalArgumentException("Shared attachment is not an image ($mimeType).")
        }

        val inputImage = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: IOException) {
            throw IllegalStateException("Could not open shared image safely.", e)
        }

        val barcodeClient = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
        val textClient = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        try {
            val barcodes = runCatching { barcodeClient.process(inputImage).awaitResult() }
                .getOrElse { if (it is CancellationException) throw it else emptyList() }
            for (barcode in barcodes) {
                val candidate = MintExtractor.extractPrimaryMint(barcode.rawValue)
                if (candidate != null) return@withContext candidate
            }

            val recognized = runCatching { textClient.process(inputImage).awaitResult() }
                .getOrElse { if (it is CancellationException) throw it else null }
            val ocrText = recognized?.text
            MintExtractor.extractPrimaryMint(ocrText)
        } finally {
            runCatching { barcodeClient.close() }
            runCatching { textClient.close() }
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
