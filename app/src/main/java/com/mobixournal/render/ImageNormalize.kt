package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * Android side of [ImageNormalization]: applies the EXIF orientation, scales an inserted picture
 * down to the shared longest-edge ceiling and re-encodes it in its own format (JPEG stays JPEG,
 * WebP stays WebP, PNG/GIF become PNG).
 *
 * A picture with a non-normal orientation is re-encoded even when it already fits, so the upright
 * pixels replace the stale EXIF tag. Bytes that are already normal and fit, fail to decode or hit an
 * out-of-memory error are returned unchanged so insertion still proceeds with the original.
 */
internal object ImageNormalize {
    private const val TAG = "ImageNormalize"

    fun normalize(data: ByteArray): ByteArray {
        if (data.isEmpty()) return data
        return try {
            val orientation = ExifOrientation.read(data)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val transform = ExifTransform.of(orientation, bounds.outWidth, bounds.outHeight)
            if (transform.width <= 0 || transform.height <= 0) return data
            val scaled = ImageNormalization.scaledSize(transform.width, transform.height)
            if (orientation == ExifOrientation.NORMAL && scaled == null) return data
            val targetWidth = scaled?.first ?: transform.width
            val targetHeight = scaled?.second ?: transform.height
            val storedWidthTarget = if (orientation.swapsDimensions) targetHeight else targetWidth
            val options = BitmapFactory.Options().apply {
                inSampleSize = ImageBackgroundCache.sampleSize(bounds.outWidth, storedWidthTarget)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return data
            val normalized = transformAndScale(decoded, orientation, targetWidth, targetHeight) ?: return data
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
                if (normalized.compress(format, quality, out)) out.toByteArray() else data
            } finally {
                normalized.recycle()
            }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "out of memory normalising a ${data.size}-byte image", e)
            data
        } catch (e: Throwable) {
            Log.w(TAG, "cannot normalise image", e)
            data
        }
    }

    /**
     * Computes the affine matrix values mapping a [decodedWidth] × [decodedHeight] bitmap (which
     * may already be subsampled by `inSampleSize`) upright via [orientation] and scaled to exactly
     * [targetWidth] × [targetHeight].
     */
    internal fun buildTransformMatrixValues(
        orientation: ExifOrientation,
        decodedWidth: Int,
        decodedHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): FloatArray? {
        if (decodedWidth <= 0 || decodedHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) return null
        val transform = ExifTransform.of(orientation, decodedWidth, decodedHeight)
        val sx = targetWidth.toFloat() / transform.width
        val sy = targetHeight.toFloat() / transform.height
        return floatArrayOf(
            transform.a * sx, transform.b * sx, transform.tx * sx,
            transform.c * sy, transform.d * sy, transform.ty * sy,
            0f, 0f, 1f,
        )
    }

    /**
     * Draws [decoded] through the pure EXIF transform computed in [decoded]'s actual pixel space
     * plus the target scale into a new bitmap of exactly [width] × [height], always recycling [decoded].
     */
    private fun transformAndScale(
        decoded: Bitmap,
        orientation: ExifOrientation,
        width: Int,
        height: Int,
    ): Bitmap? {
        try {
            val values = buildTransformMatrixValues(orientation, decoded.width, decoded.height, width, height)
                ?: return null
            val out = try {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "out of memory creating normalised bitmap", e)
                return null
            }
            try {
                val matrix = Matrix().apply { setValues(values) }
                Canvas(out).drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                return out
            } catch (e: OutOfMemoryError) {
                out.recycle()
                Log.w(TAG, "out of memory applying image orientation", e)
                return null
            } catch (e: Throwable) {
                out.recycle()
                throw e
            }
        } finally {
            decoded.recycle()
        }
    }
}
