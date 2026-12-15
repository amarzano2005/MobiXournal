package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * Android side of [ImageNormalization]: scales an inserted picture down to the shared longest-edge
 * ceiling and re-encodes it in its own format (JPEG stays JPEG, WebP stays WebP, PNG/GIF become PNG).
 * Bytes that already fit, fail to decode or hit an out-of-memory error are returned unchanged so
 * insertion still proceeds with the original.
 */
internal object ImageNormalize {
    private const val TAG = "ImageNormalize"

    fun normalize(data: ByteArray): ByteArray {
        if (data.isEmpty()) return data
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val target = ImageNormalization.scaledSize(bounds.outWidth, bounds.outHeight) ?: return data
            val options = BitmapFactory.Options().apply {
                inSampleSize = ImageBackgroundCache.sampleSize(bounds.outWidth, target.first)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return data
            val scaled = scale(decoded, target.first, target.second) ?: return data
            try {
                val out = ByteArrayOutputStream()
                val encoding = ImageNormalization.encodingFor(data)
                val format = when (encoding) {
                    ImageNormalization.Encoding.JPEG -> Bitmap.CompressFormat.JPEG
                    ImageNormalization.Encoding.PNG -> Bitmap.CompressFormat.PNG
                    ImageNormalization.Encoding.WEBP -> {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                }
                val quality = when (encoding) {
                    ImageNormalization.Encoding.JPEG -> ImageNormalization.JPEG_QUALITY
                    ImageNormalization.Encoding.WEBP -> ImageNormalization.WEBP_QUALITY
                    ImageNormalization.Encoding.PNG -> 100
                }
                if (scaled.compress(format, quality, out)) out.toByteArray() else data
            } finally {
                scaled.recycle()
            }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "out of memory normalising a ${data.size}-byte image", e)
            data
        } catch (e: Throwable) {
            Log.w(TAG, "cannot normalise image", e)
            data
        }
    }

    /** Returns a bitmap of exactly [width] × [height], recycling [decoded] when a new one is made. */
    private fun scale(decoded: Bitmap, width: Int, height: Int): Bitmap? = try {
        if (decoded.width == width && decoded.height == height) {
            decoded
        } else {
            Bitmap.createScaledBitmap(decoded, width, height, true).also {
                if (it !== decoded) decoded.recycle()
            }
        }
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "out of memory scaling image", e)
        decoded.recycle()
        null
    }
}
