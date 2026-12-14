package com.solvelt.app.feature.tapsettle

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReceiptCardRenderer {
    private const val CARD_WIDTH = 1080
    private const val CARD_HEIGHT = 1350

    fun renderPngBitmap(record: VerifiedReceiptRecord): Bitmap {
        val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Obsidian gradient canvas
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                CARD_WIDTH.toFloat(),
                CARD_HEIGHT.toFloat(),
                Color.parseColor("#0B0C10"),
                Color.parseColor("#141729"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, CARD_WIDTH.toFloat(), CARD_HEIGHT.toFloat(), bgPaint)

        // Outer sleek card panel
        val cardRect = RectF(56f, 56f, CARD_WIDTH - 56f, CARD_HEIGHT - 56f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#131622")
        }
        canvas.drawRoundRect(cardRect, 44f, 44f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#2A3044")
        }
        canvas.drawRoundRect(cardRect, 44f, 44f, borderPaint)

        // Top accent ribbon
        val accentBar = RectF(96f, 96f, CARD_WIDTH - 96f, 108f)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                96f,
                0f,
                CARD_WIDTH - 96f,
                0f,
                Color.parseColor("#2CE5B5"),
                Color.parseColor("#8B7BFF"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(accentBar, 6f, 6f, accentPaint)

        // Header eyebrow + cluster badge
        val eyebrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8B7BFF")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        canvas.drawText("SOLVELT  •  VERIFIED RECEIPT", 104f, 168f, eyebrowPaint)

        val isMainnet = record.cluster.equals("mainnet-beta", ignoreCase = true)
        val clusterLabel = if (isMainnet) "MAINNET-BETA" else "DEVNET SANDBOX"
        val clusterPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isMainnet) Color.parseColor("#183630") else Color.parseColor("#2A2246")
        }
        val clusterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isMainnet) Color.parseColor("#2CE5B5") else Color.parseColor("#C2B8FF")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val clusterTextWidth = clusterTextPaint.measureText(clusterLabel)
        val pillLeft = CARD_WIDTH - 104f - clusterTextWidth - 40f
        canvas.drawRoundRect(
            RectF(pillLeft, 134f, CARD_WIDTH - 104f, 182f),
            24f,
            24f,
            clusterPillPaint,
        )
        canvas.drawText(clusterLabel, pillLeft + 20f, 166f, clusterTextPaint)

        // Emerald check circle
        val cx = CARD_WIDTH / 2f
        val cy = 290f
        val badgeHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2CE5B5")
            alpha = 36
        }
        val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B3B35")
        }
        canvas.drawCircle(cx, cy, 62f, badgeHaloPaint)
        canvas.drawCircle(cx, cy, 46f, badgeFillPaint)
        val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2CE5B5")
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val checkPath = Path().apply {
            moveTo(cx - 20f, cy + 2f)
            lineTo(cx - 5f, cy + 17f)
            lineTo(cx + 22f, cy - 15f)
        }
        canvas.drawPath(checkPath, checkPaint)

        // Primary confirmed headline
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2CE5B5")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("VERIFIED PAID ON-CHAIN", cx, 392f, titlePaint)

        val amountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F6FC")
            textSize = 72f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(record.receivedDisplay, cx, 474f, amountPaint)

        val sublineParts = buildList {
            if (record.fiatDisplay.isNotBlank()) add("Bill ${record.fiatDisplay}")
            if (record.tipPercent > 0) add("Tip +${record.tipPercent}%")
            if (record.splitCount > 1) add("Split 1/${record.splitCount}")
        }
        if (sublineParts.isNotEmpty()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#A7B0C6")
                textSize = 28f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(sublineParts.joinToString("  •  "), cx, 522f, subPaint)
        }

        // Divider
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#252B3E")
            strokeWidth = 2f
        }
        canvas.drawLine(104f, 566f, CARD_WIDTH - 104f, 566f, dividerPaint)

        // Key-value receipt ledger fields
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8D96AD")
            textSize = 26f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EDF1FA")
            textSize = 28f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        val timestampText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(Date(record.verifiedAtEpochMs))

        val rows = listOf(
            "Invoice" to record.invoiceId,
            "Merchant" to record.merchantLabel.take(26),
            "Receiver" to shortenMiddle(record.merchantPubkey, 6, 6),
            "Balance Delta" to "${record.receivedAtomic} base",
            "Confirmed Slot" to (record.slot?.toString() ?: "Confirmed"),
            "Verified At" to timestampText,
            "Signature" to shortenMiddle(record.signature, 8, 8),
        )

        var rowY = 626f
        rows.forEach { (k, v) ->
            canvas.drawText(k, 104f, rowY, labelPaint)
            canvas.drawText(v, CARD_WIDTH - 104f, rowY, valuePaint)
            rowY += 54f
        }

        // Explorer verification QR code block
        val qrSize = 232
        val qrBitmap = createQrBitmap(record.explorerUrl, qrSize)
        val qrLeft = 104f
        val qrTop = 1018f
        val qrBgRect = RectF(qrLeft - 14f, qrTop - 14f, qrLeft + qrSize + 14f, qrTop + qrSize + 14f)
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(qrBgRect, 20f, 20f, whitePaint)
        canvas.drawBitmap(qrBitmap, qrLeft, qrTop, null)

        val scanTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1F4FC")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val scanDescPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9DA6BD")
            textSize = 24f
        }
        val textX = qrLeft + qrSize + 44f
        canvas.drawText("Scan to Audit On-Chain", textX, qrTop + 56f, scanTitlePaint)
        canvas.drawText("Verified via confirmed post-minus-pre", textX, qrTop + 104f, scanDescPaint)
        canvas.drawText("Solana balance delta. Never memo-only.", textX, qrTop + 138f, scanDescPaint)
        canvas.drawText("FX rates via CoinGecko.", textX, qrTop + 190f, eyebrowPaint.apply { textSize = 22f })

        return bitmap
    }

    fun exportAndShareReceipt(context: Context, record: VerifiedReceiptRecord): Result<Uri> = runCatching {
        val bitmap = renderPngBitmap(record)
        val receiptsDir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val safeId = record.invoiceId.replace(Regex("[^A-Za-z0-9_-]"), "")
            .ifBlank { "receipt" }
        val outFile = File(receiptsDir, "solvelt-receipt-$safeId.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "SolVelt Verified Receipt (${record.invoiceId}): ${record.receivedDisplay}\n${record.explorerUrl}",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Verified Receipt").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        uri
    }

    private fun createQrBitmap(content: String, sizePx: Int): Bitmap {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(content.ifBlank { "https://explorer.solana.com" }, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }

    private fun shortenMiddle(value: String, head: Int, tail: Int): String {
        if (value.length <= head + tail + 3) return value
        return "${value.take(head)}…${value.takeLast(tail)}"
    }
}
