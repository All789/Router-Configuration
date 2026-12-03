package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.EnumMap

class QrImageDecoder {

    private val reader = MultiFormatReader().apply {
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
            put(
                DecodeHintType.POSSIBLE_FORMATS,
                listOf(
                    BarcodeFormat.QR_CODE,
                    BarcodeFormat.DATA_MATRIX,
                    BarcodeFormat.AZTEC,
                    BarcodeFormat.CODE_128,
                    BarcodeFormat.CODE_39
                )
            )
            put(DecodeHintType.TRY_HARDER, true)
            put(DecodeHintType.CHARACTER_SET, "UTF-8")
        }
        setHints(hints)
    }

    fun decodeImageProxy(image: ImageProxy): String? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return null

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        // Normalize Y-plane buffer removing any device-specific rowStride / pixelStride padding
        val yBytes = ByteArray(width * height)
        buffer.rewind()
        if (rowStride == width && pixelStride == 1) {
            val readable = minOf(buffer.remaining(), yBytes.size)
            buffer.get(yBytes, 0, readable)
        } else {
            val rowBuffer = ByteArray(rowStride)
            for (row in 0 until height) {
                val remaining = buffer.remaining()
                if (remaining <= 0) break
                val toRead = minOf(rowStride, remaining)
                buffer.get(rowBuffer, 0, toRead)
                val destOffset = row * width
                if (pixelStride == 1) {
                    System.arraycopy(rowBuffer, 0, yBytes, destOffset, minOf(width, toRead))
                } else {
                    for (col in 0 until width) {
                        val srcIdx = col * pixelStride
                        if (srcIdx < toRead) {
                            yBytes[destOffset + col] = rowBuffer[srcIdx]
                        }
                    }
                }
            }
        }

        // First focus on center 78% region for fast router label QR lock, then fallback to full frame
        val cropW = (width * 0.78f).toInt().coerceAtLeast(1)
        val cropH = (height * 0.78f).toInt().coerceAtLeast(1)
        val cropLeft = ((width - cropW) / 2).coerceAtLeast(0)
        val cropTop = ((height - cropH) / 2).coerceAtLeast(0)

        val centerSource = PlanarYUVLuminanceSource(
            yBytes, width, height, cropLeft, cropTop, cropW, cropH, false
        )
        decodeLuminance(centerSource)?.let { return it }

        val fullSource = PlanarYUVLuminanceSource(
            yBytes, width, height, 0, 0, width, height, false
        )
        decodeLuminance(fullSource)?.let { return it }

        // Support inverted QR stickers (light code on dark router housing)
        return decodeLuminance(centerSource.invert())
    }

    fun decodeUri(context: Context, uri: Uri): String? {
        val bitmap = loadScaledBitmap(context, uri, maxDimension = 1600) ?: return null
        return try {
            decodeBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun decodeBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        return decodeLuminance(source) ?: decodeLuminance(source.invert())
    }

    private fun decodeLuminance(source: LuminanceSource): String? {
        return try {
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(binaryBitmap).text
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }

    private fun loadScaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }
}
