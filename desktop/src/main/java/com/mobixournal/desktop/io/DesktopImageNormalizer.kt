package com.mobixournal.desktop.io

import com.mobixournal.render.ImageNormalization
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Image as SkiaImage

/** Bytes plus the decoded pixel size after normalisation. */
internal data class DesktopNormalizedImage(val bytes: ByteArray, val width: Int, val height: Int)

/**
 * Desktop side of [ImageNormalization]: decodes with Skia (PNG, JPEG, WebP, GIF), scales down to the
 * shared longest-edge ceiling and re-encodes in the source's own format. Small, transparent-safe and
 * already-fits pictures keep their original bytes untouched; unreadable bytes return null.
 */
internal object DesktopImageNormalizer {

    fun normalize(bytes: ByteArray): DesktopNormalizedImage? {
        val image = runCatching { SkiaImage.makeFromEncoded(bytes) }.getOrNull() ?: return null
        try {
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return null
            val target = ImageNormalization.scaledSize(width, height)
                ?: return DesktopNormalizedImage(bytes, width, height)
            val resized = runCatching { resize(image, width, height, target.first, target.second, bytes) }.getOrNull()
            return resized ?: DesktopNormalizedImage(bytes, width, height)
        } finally {
            image.close()
        }
    }

    private fun resize(
        image: SkiaImage,
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        original: ByteArray,
    ): DesktopNormalizedImage? {
        val encoding = ImageNormalization.encodingFor(original)
        val format = when (encoding) {
            ImageNormalization.Encoding.JPEG -> EncodedImageFormat.JPEG
            ImageNormalization.Encoding.PNG -> EncodedImageFormat.PNG
            ImageNormalization.Encoding.WEBP -> EncodedImageFormat.WEBP
        }
        val quality = when (encoding) {
            ImageNormalization.Encoding.JPEG -> ImageNormalization.JPEG_QUALITY
            ImageNormalization.Encoding.WEBP -> ImageNormalization.WEBP_QUALITY
            ImageNormalization.Encoding.PNG -> 100
        }
        val surface = Surface.makeRasterN32Premul(targetWidth, targetHeight)
        try {
            surface.canvas.drawImageRect(
                image,
                Rect.makeWH(sourceWidth.toFloat(), sourceHeight.toFloat()),
                Rect.makeWH(targetWidth.toFloat(), targetHeight.toFloat()),
                SamplingMode.LINEAR,
                null,
                true,
            )
            val snapshot = surface.makeImageSnapshot()
            try {
                val data = snapshot.encodeToData(format, quality) ?: return null
                return DesktopNormalizedImage(data.bytes, targetWidth, targetHeight)
            } finally {
                snapshot.close()
            }
        } finally {
            surface.close()
        }
    }
}
