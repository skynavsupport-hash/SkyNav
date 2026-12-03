package com.skynav.ui.task

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads a QR code from a picture (a screenshot of the task QR shared on WhatsApp, a photo of the briefing board…).
 * Tries the picture at a few sizes, both binarizers and inverted (white on black), as photos and big screenshots
 * often fail at full size. Returns the QR text, or null if none was found.
 */
object QrImage {
    suspend fun decode(ctx: Context, uri: Uri): String? = withContext(Dispatchers.Default) {
        val full = ctx.contentResolver.openInputStream(uri)?.use { input ->
            // decode at most ~2000 px on the long side (a 12 MP photo would waste memory)
            val bytes = input.readBytes()
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 2000) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@withContext null
        val reader = MultiFormatReader().apply {
            setHints(mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8",
            ))
        }
        val long = maxOf(full.width, full.height)
        for (target in listOf(long, 1600, 1000, 700)) {
            if (target > long) continue
            val bmp = if (target == long) full else {
                val k = target.toFloat() / long
                Bitmap.createScaledBitmap(full, (full.width * k).toInt().coerceAtLeast(1), (full.height * k).toInt().coerceAtLeast(1), true)
            }
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val src = RGBLuminanceSource(bmp.width, bmp.height, px)
            for (s in listOf(src, src.invert())) {
                for (bin in listOf(HybridBinarizer(s), GlobalHistogramBinarizer(s))) {
                    val text = runCatching { reader.decodeWithState(BinaryBitmap(bin)).text }.getOrNull()
                    reader.reset()
                    if (!text.isNullOrBlank()) return@withContext text
                }
            }
        }
        null
    }
}
