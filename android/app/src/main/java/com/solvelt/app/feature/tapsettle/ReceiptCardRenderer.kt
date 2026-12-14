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
import com.solvelt.app.feature.account.LogoImageHelper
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
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        canvas.drawText("SOLVELT  •  VERIFIED RECEIPT", 104f, 166f, eyebrowPaint)

        val isMainnet = record.cluster.equals("mainnet-beta", ignoreCase = true)
        val clusterLabel = if (isMainnet) "MAINNET-BETA" else "DEVNET SANDBOX"
        val clusterPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isMainnet) Color.parseColor("#183630") else Color.parseColor("#2A2246")
        }
        val clusterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isMainnet) Color.parseColor("#2CE5B5") else Color.parseColor("#C2B8FF")
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val clusterTextWidth = clusterTextPaint.measureText(clusterLabel)
        val pillLeft = CARD_WIDTH - 104f - clusterTextWidth - 36f
        canvas.drawRoundRect(
            RectF(pillLeft, 134f, CARD_WIDTH - 104f, 180f),
            23f,
            23f,
            clusterPillPaint,
        )
        canvas.drawText(clusterLabel, pillLeft + 18f, 165f, clusterTextPaint)

        val profile = record.merchantProfile
        val hasBrandBlock = profile != null && profile.businessName.isNotBlank()

        if (profile != null && profile.businessName.isNotBlank()) {
            // Merchant Business Branding Strip (y = 200..294)
            val boxRect = RectF(104f, 200f, CARD_WIDTH - 104f, 294f)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1A1E2F")
            }
            val boxBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.parseColor("#2C334D")
            }
            canvas.drawRoundRect(boxRect, 22f, 22f, boxPaint)
            canvas.drawRoundRect(boxRect, 22f, 22f, boxBorderPaint)

            val logoSize = 68f
            val logoLeft = 122f
            val logoTop = 213f
            val logoRect = RectF(logoLeft, logoTop, logoLeft + logoSize, logoTop + logoSize)
            val logoBmp = LogoImageHelper.decodeLogoBitmap(profile.logoBase64)
            if (logoBmp != null) {
                val clipPath = Path().apply {
                    addRoundRect(logoRect, 16f, 16f, Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawBitmap(logoBmp, null, logoRect, Paint(Paint.FILTER_BITMAP_FLAG))
                canvas.restore()
            } else {
                val avatarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        logoLeft,
                        logoTop,
                        logoLeft + logoSize,
                        logoTop + logoSize,
                        Color.parseColor("#5236E8"),
                        Color.parseColor("#007A62"),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRoundRect(logoRect, 16f, 16f, avatarPaint)
                val initialsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 26f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(
                    LogoImageHelper.initialsFor(profile.businessName),
                    logoLeft + logoSize / 2f,
                    logoTop + logoSize / 2f + 9f,
                    initialsPaint,
                )
            }

            val textStartX = logoLeft + logoSize + 20f
            val maxTextWidth = (CARD_WIDTH - 122f) - textStartX
            val bizNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F5F7FF")
                textSize = 29f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(
                ellipsizeToWidth(profile.businessName, bizNamePaint, maxTextWidth),
                textStartX,
                238f,
                bizNamePaint,
            )

            val metaLine = buildList {
                if (profile.businessCategory.isNotBlank()) add(profile.businessCategory)
                if (profile.taxId.isNotBlank()) add("ID: ${profile.taxId}")
            }.joinToString("  •  ")
            val subInfoLine = buildList {
                if (profile.businessAddress.isNotBlank()) add(profile.businessAddress)
                if (profile.businessPhone.isNotBlank()) add(profile.businessPhone)
                else if (profile.businessEmail.isNotBlank()) add(profile.businessEmail)
            }.joinToString("  •  ")

            val bizSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#A5AEC4")
                textSize = 21f
            }
            if (metaLine.isNotBlank()) {
                canvas.drawText(
                    ellipsizeToWidth(metaLine, bizSubPaint, maxTextWidth),
                    textStartX,
                    264f,
                    bizSubPaint,
                )
            }
            if (subInfoLine.isNotBlank()) {
                canvas.drawText(
                    ellipsizeToWidth(subInfoLine, bizSubPaint, maxTextWidth),
                    textStartX,
                    286f,
                    bizSubPaint,
                )
            }
        }

        // Emerald check circle + hero headline
        val cx = CARD_WIDTH / 2f
        val cy = if (hasBrandBlock) 354f else 284f
        val badgeHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2CE5B5")
            alpha = 36
        }
        val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B3B35")
        }
        canvas.drawCircle(cx, cy, 48f, badgeHaloPaint)
        canvas.drawCircle(cx, cy, 36f, badgeFillPaint)
        val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2CE5B5")
            style = Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val checkPath = Path().apply {
            moveTo(cx - 15f, cy + 2f)
            lineTo(cx - 4f, cy + 13f)
            lineTo(cx + 17f, cy - 12f)
        }
        canvas.drawPath(checkPath, checkPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2CE5B5")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val headlineY = if (hasBrandBlock) 432f else 374f
        canvas.drawText("VERIFIED PAID ON-CHAIN", cx, headlineY, titlePaint)

        val amountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F6FC")
            textSize = if (hasBrandBlock) 62f else 70f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val amountY = if (hasBrandBlock) 498f else 456f
        canvas.drawText(record.receivedDisplay, cx, amountY, amountPaint)

        val sublineParts = buildList {
            if (record.fiatDisplay.isNotBlank()) add("Total ${record.fiatDisplay}")
            if (record.taxRateBps > 0 && record.taxFiatDisplay.isNotBlank()) {
                add("${record.taxLabel} ${record.taxFiatDisplay}")
            }
            if (record.tipPercent > 0) add("Tip +${record.tipPercent}%")
            if (record.splitCount > 1) add("Split 1/${record.splitCount}")
        }
        if (sublineParts.isNotEmpty()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#A7B0C6")
                textSize = 24f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                ellipsizeToWidth(sublineParts.joinToString("  •  "), subPaint, CARD_WIDTH - 208f),
                cx,
                amountY + 38f,
                subPaint,
            )
        }

        // Divider
        val dividerY = if (hasBrandBlock) 558f else 532f
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#252B3E")
            strokeWidth = 2f
        }
        canvas.drawLine(104f, dividerY, CARD_WIDTH - 104f, dividerY, dividerPaint)

        // Key-value receipt ledger fields
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8D96AD")
            textSize = 24f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EDF1FA")
            textSize = 25f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        val timestampText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(Date(record.verifiedAtEpochMs))

        val rows = buildList {
            add("Invoice" to record.invoiceId)
            add("Merchant" to record.merchantLabel.take(26))
            if (record.itemNote.isNotBlank()) {
                add("Item" to record.itemNote.trim())
            }
            if (record.taxRateBps > 0 && record.subtotalFiatDisplay.isNotBlank() && record.taxFiatDisplay.isNotBlank()) {
                val pctStr = if (record.taxRateBps % 100 == 0) {
                    "${record.taxRateBps / 100}%"
                } else {
                    String.format(Locale.US, "%.2f", record.taxRateBps / 100.0).trimEnd('0').trimEnd('.') + "%"
                }
                add("Subtotal / ${record.taxLabel} ($pctStr)" to "${record.subtotalFiatDisplay} + ${record.taxFiatDisplay}")
            }
            add("Receiver" to shortenMiddle(record.merchantPubkey, 6, 6))
            add("Balance Delta" to "${record.receivedAtomic} base")
            add("Confirmed Slot" to (record.slot?.toString() ?: "Confirmed"))
            add("Verified At" to timestampText)
            add("Signature" to shortenMiddle(record.signature, 8, 8))
        }

        var rowY = dividerY + 46f
        val rowStep = when {
            rows.size >= 9 -> 41f
            rows.size == 8 -> 46f
            else -> 52f
        }
        rows.forEach { (k, v) ->
            canvas.drawText(k, 104f, rowY, labelPaint)
            canvas.drawText(ellipsizeToWidth(v, valuePaint, 520f), CARD_WIDTH - 104f, rowY, valuePaint)
            rowY += rowStep
        }

        // Explorer verification QR code block
        val qrSize = 216
        val qrBitmap = createQrBitmap(record.explorerUrl, qrSize)
        val qrLeft = 104f
        val qrTop = 1022f
        val qrBgRect = RectF(qrLeft - 14f, qrTop - 14f, qrLeft + qrSize + 14f, qrTop + qrSize + 14f)
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(qrBgRect, 20f, 20f, whitePaint)
        canvas.drawBitmap(qrBitmap, qrLeft, qrTop, null)

        val scanTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1F4FC")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val scanDescPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9DA6BD")
            textSize = 22f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7D0E6")
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val textX = qrLeft + qrSize + 40f
        val rightMaxWidth = (CARD_WIDTH - 104f) - textX
        canvas.drawText("Scan to Audit On-Chain", textX, qrTop + 44f, scanTitlePaint)
        canvas.drawText("Verified via confirmed post-minus-pre", textX, qrTop + 86f, scanDescPaint)
        canvas.drawText("Solana balance delta. Never memo-only.", textX, qrTop + 116f, scanDescPaint)

        val footerNote = profile?.receiptFooter?.trim().orEmpty()
        if (footerNote.isNotBlank()) {
            canvas.drawText(
                ellipsizeToWidth("\"$footerNote\"", footerPaint, rightMaxWidth),
                textX,
                qrTop + 160f,
                footerPaint,
            )
            canvas.drawText("FX rates via CoinGecko.", textX, qrTop + 198f, eyebrowPaint.apply { textSize = 21f })
        } else {
            canvas.drawText("FX rates via CoinGecko.", textX, qrTop + 178f, eyebrowPaint.apply { textSize = 21f })
        }

        return bitmap
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidthPx: Float): String {
        if (paint.measureText(text) <= maxWidthPx) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidthPx) {
            end--
        }
        return text.substring(0, end) + "…"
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
