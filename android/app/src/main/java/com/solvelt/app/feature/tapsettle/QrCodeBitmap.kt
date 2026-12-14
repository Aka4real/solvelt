package com.solvelt.app.feature.tapsettle

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

data class QrMatrix(
    val size: Int,
    val modules: BooleanArray,
) {
    fun isSet(x: Int, y: Int): Boolean {
        if (x !in 0 until size || y !in 0 until size) return false
        return modules[y * size + x]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrMatrix) return false
        return size == other.size && modules.contentEquals(other.modules)
    }

    override fun hashCode(): Int = 31 * size + modules.contentHashCode()
}

object QrMatrixEncoder {
    fun encode(content: String): QrMatrix {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q,
            EncodeHintType.MARGIN to 0,
        )
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val size = maxOf(width, height)
        val modules = BooleanArray(size * size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                modules[y * size + x] = bitMatrix.get(x, y)
            }
        }
        return QrMatrix(size = size, modules = modules)
    }

    internal fun isFinderZone(x: Int, y: Int, size: Int): Boolean {
        if (size < 7) return false
        val inLeft = x in 0..6
        val inRight = x in (size - 7) until size
        val inTop = y in 0..6
        val inBottom = y in (size - 7) until size
        return (inLeft && inTop) || (inRight && inTop) || (inLeft && inBottom)
    }
}

private val QrInkDark = Color(0xFF0A0D16)
private val QrFinderAccent = Color(0xFF3921BA)
private val QrCardBorder = Color(0xFFE3E8F4)

/**
 * Pure native Compose Canvas QR renderer (zero WebViews).
 * Uses high-contrast ErrorCorrectionLevel.Q modules, crisp rounded finder eyes,
 * and a guaranteed white quiet-zone card so mobile cameras scan reliably in light or dark mode.
 */
@Composable
fun QrCodeCanvas(
    content: String,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 196.dp,
) {
    val matrix = remember(content) { QrMatrixEncoder.encode(content) }
    Surface(
        modifier = modifier.semantics { contentDescription = "Solana Pay QR code for invoice" },
        shape = RoundedCornerShape(22.dp),
        color = Color.White,
        border = BorderStroke(1.dp, QrCardBorder),
        shadowElevation = 2.dp,
    ) {
        Box(
            modifier = Modifier
                .background(Color.White)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(sizeDp)) {
                if (matrix.size <= 0) return@Canvas
                val cell = size.width / matrix.size.toFloat()
                val modInset = cell * 0.055f
                val modSpan = cell * 0.89f
                val modCorner = CornerRadius(cell * 0.25f, cell * 0.25f)

                for (y in 0 until matrix.size) {
                    for (x in 0 until matrix.size) {
                        if (matrix.isSet(x, y) && !QrMatrixEncoder.isFinderZone(x, y, matrix.size)) {
                            drawRoundRect(
                                color = QrInkDark,
                                topLeft = Offset(x * cell + modInset, y * cell + modInset),
                                size = Size(modSpan, modSpan),
                                cornerRadius = modCorner,
                            )
                        }
                    }
                }

                val finderOrigins = listOf(
                    0 to 0,
                    (matrix.size - 7) to 0,
                    0 to (matrix.size - 7),
                )
                finderOrigins.forEach { (fx, fy) ->
                    val left = fx * cell
                    val top = fy * cell
                    drawRoundRect(
                        color = QrInkDark,
                        topLeft = Offset(left, top),
                        size = Size(cell * 7f, cell * 7f),
                        cornerRadius = CornerRadius(cell * 1.65f, cell * 1.65f),
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(left + cell, top + cell),
                        size = Size(cell * 5f, cell * 5f),
                        cornerRadius = CornerRadius(cell * 1.05f, cell * 1.05f),
                    )
                    drawRoundRect(
                        color = QrFinderAccent,
                        topLeft = Offset(left + cell * 2f, top + cell * 2f),
                        size = Size(cell * 3f, cell * 3f),
                        cornerRadius = CornerRadius(cell * 0.72f, cell * 0.72f),
                    )
                }
            }
        }
    }
}
