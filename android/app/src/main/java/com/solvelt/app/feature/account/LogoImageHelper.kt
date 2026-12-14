package com.solvelt.app.feature.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object LogoImageHelper {
    private const val MAX_DIMENSION_PX = 256
    private const val FALLBACK_DIMENSION_PX = 192
    private const val MAX_RAW_BYTES = 90_000

    private val bitmapCache = object : LruCache<String, Bitmap>(12) {}

    /**
     * Reads an image selected via Android Photo Picker, downscales safely to <= 256px,
     * and encodes it as a compact `data:image/...;base64,...` URI (< 90 KB raw bytes).
     */
    fun encodeUriToLogoBase64(context: Context, uri: Uri): Result<String> = runCatching {
        val decoded = decodeScaledBitmap(context, uri, MAX_DIMENSION_PX)
            ?: throw IllegalStateException("Could not decode the selected image.")

        val fitted = scaleToMaxDimension(decoded, MAX_DIMENSION_PX)
        if (fitted !== decoded) decoded.recycle()

        val hasAlpha = fitted.hasAlpha()
        var format = if (hasAlpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        var mime = if (hasAlpha) "image/png" else "image/jpeg"
        var bytes = compressBitmap(fitted, format, quality = 84)

        if (bytes.size > MAX_RAW_BYTES) {
            format = Bitmap.CompressFormat.JPEG
            mime = "image/jpeg"
            bytes = compressBitmap(fitted, format, quality = 76)
        }
        if (bytes.size > MAX_RAW_BYTES) {
            bytes = compressBitmap(fitted, Bitmap.CompressFormat.JPEG, quality = 62)
        }
        if (bytes.size > MAX_RAW_BYTES) {
            val smaller = scaleToMaxDimension(fitted, FALLBACK_DIMENSION_PX)
            bytes = compressBitmap(smaller, Bitmap.CompressFormat.JPEG, quality = 62)
            if (smaller !== fitted) smaller.recycle()
        }
        fitted.recycle()

        if (bytes.size > MAX_RAW_BYTES) {
            throw IllegalStateException("Selected image is too large even after compression.")
        }

        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        "data:$mime;base64,$b64"
    }

    fun decodeLogoBitmap(logoBase64: String?): Bitmap? {
        val trimmed = logoBase64?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val cacheKey = "${trimmed.length}:${trimmed.hashCode()}"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        val payload = trimmed.substringAfter("base64,", missingDelimiterValue = trimmed)
        val decodedBytes = runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull()
            ?: return null
        val bmp = runCatching {
            BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
        }.getOrNull() ?: return null

        bitmapCache.put(cacheKey, bmp)
        return bmp
    }

    fun initialsFor(name: String?): String {
        val parts = name.orEmpty()
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "SV"
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val largest = max(w, h)
                    if (largest > maxDim * 2) {
                        val scale = (maxDim * 2).toFloat() / largest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
            }.getOrNull()
        }

        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (largest / sample > maxDim * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun scaleToMaxDimension(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim || largest <= 0) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun compressBitmap(
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(format, quality, out)
        return out.toByteArray()
    }
}

@Composable
fun MerchantLogoAvatar(
    logoBase64: String?,
    businessName: String?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val bmp = remember(logoBase64) { LogoImageHelper.decodeLogoBitmap(logoBase64) }
    val shape = RoundedCornerShape(size * 0.28f)
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = businessName?.takeIf { it.isNotBlank() } ?: "Business logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                primary.copy(alpha = 0.88f),
                                tertiary.copy(alpha = 0.88f),
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = LogoImageHelper.initialsFor(businessName),
                    fontSize = (size.value * 0.36f).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}
