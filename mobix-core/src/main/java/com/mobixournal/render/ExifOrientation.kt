package com.mobixournal.render

/**
 * EXIF orientation (tag 0x0112) and the affine map that turns a stored pixel grid upright.
 *
 * [read] parses the orientation from JPEG APP1, WebP EXIF and PNG eXIf metadata with bounds-checked
 * reads and falls back to [NORMAL] for absent or malformed metadata. [ExifTransform] is the single
 * geometry definition both shells apply before resizing and re-encoding an inserted picture, so a
 * portrait phone photo lands upright instead of losing its EXIF tag with sideways pixels.
 */
enum class ExifOrientation(val exifValue: Int) {
    NORMAL(1),
    MIRROR_HORIZONTAL(2),
    ROTATE_180(3),
    MIRROR_VERTICAL(4),
    TRANSPOSE(5),
    ROTATE_90_CW(6),
    TRANSVERSE(7),
    ROTATE_270_CW(8);

    /** True when making the image upright swaps its stored width and height. */
    val swapsDimensions: Boolean
        get() = this == TRANSPOSE || this == ROTATE_90_CW || this == TRANSVERSE || this == ROTATE_270_CW

    companion object {
        fun fromExifValue(value: Int): ExifOrientation =
            entries.firstOrNull { it.exifValue == value } ?: NORMAL

        /** Orientation stored in [data], or [NORMAL] when missing, malformed or an unknown format. */
        fun read(data: ByteArray): ExifOrientation = fromExifValue(
            when (ImageNormalization.formatOf(data)) {
                ImageNormalization.Format.JPEG -> jpegValue(data)
                ImageNormalization.Format.WEBP -> webpValue(data)
                ImageNormalization.Format.PNG -> pngValue(data)
                else -> 0
            },
        )

        private fun jpegValue(data: ByteArray): Int {
            var pos = 2
            while (pos + 3 <= data.size) {
                if (byte(data, pos) != 0xFF) {
                    pos++
                    continue
                }
                while (pos < data.size && byte(data, pos) == 0xFF) pos++
                if (pos >= data.size) return 0
                val marker = byte(data, pos)
                pos++
                if (marker == 0xDA || marker == 0xD9) return 0
                if (marker == 0x01 || marker == 0xD8 || marker in 0xD0..0xD7) continue
                if (pos + 2 > data.size) return 0
                val length = u16(data, pos, little = false)
                if (length < 2 || length > data.size - pos) return 0
                val payload = pos + 2
                val end = pos + length
                if (marker == 0xE1 && hasExifHeader(data, payload, end)) {
                    return tiffValue(data, payload + 6, end)
                }
                pos = end
            }
            return 0
        }

        private fun webpValue(data: ByteArray): Int {
            if (data.size < 12) return 0
            var pos = 12
            while (pos + 8 <= data.size) {
                val size = u32(data, pos + 4, little = true)
                if (size < 0 || size > (data.size - pos - 8).toLong()) return 0
                if (fourCc(data, pos, "EXIF")) {
                    val payload = pos + 8
                    val end = payload + size.toInt()
                    return if (hasExifHeader(data, payload, end)) {
                        tiffValue(data, payload + 6, end)
                    } else {
                        tiffValue(data, payload, end)
                    }
                }
                val step = 8L + size + (size and 1L)
                if (pos + step > data.size) return 0
                pos += step.toInt()
            }
            return 0
        }

        private fun pngValue(data: ByteArray): Int {
            var pos = 8
            while (pos + 12 <= data.size) {
                val length = u32(data, pos, little = false)
                if (length < 0 || length > (data.size - pos - 12).toLong()) return 0
                if (fourCc(data, pos + 4, "eXIf")) {
                    val payload = pos + 8
                    return tiffValue(data, payload, payload + length.toInt())
                }
                val next = pos + 12L + length
                if (next > data.size) return 0
                pos = next.toInt()
            }
            return 0
        }

        private fun tiffValue(data: ByteArray, start: Int, end: Int): Int {
            if (start < 0 || end > data.size || start + 8 > end) return 0
            val little = when {
                byte(data, start) == 0x49 && byte(data, start + 1) == 0x49 -> true
                byte(data, start) == 0x4D && byte(data, start + 1) == 0x4D -> false
                else -> return 0
            }
            if (u16(data, start + 2, little) != 42) return 0
            val ifdOffset = u32(data, start + 4, little)
            if (ifdOffset < 0 || ifdOffset > (end - start).toLong()) return 0
            val ifd = start + ifdOffset.toInt()
            if (ifd + 2 > end) return 0
            val count = u16(data, ifd, little)
            for (i in 0 until count) {
                val entry = ifd + 2 + i * 12
                if (entry + 12 > end) break
                if (u16(data, entry, little) != 0x0112) continue
                val type = u16(data, entry + 2, little)
                val valueCount = u32(data, entry + 4, little)
                if (type != 3 || valueCount != 1L) return 0
                return u16(data, entry + 8, little)
            }
            return 0
        }

        private fun hasExifHeader(data: ByteArray, at: Int, end: Int): Boolean =
            at + 6 <= end && at + 6 <= data.size &&
                fourCc(data, at, "Exif") && byte(data, at + 4) == 0 && byte(data, at + 5) == 0

        private fun fourCc(data: ByteArray, at: Int, text: String): Boolean {
            if (at < 0 || at + text.length > data.size) return false
            for (i in text.indices) if (byte(data, at + i) != text[i].code) return false
            return true
        }

        private fun byte(data: ByteArray, at: Int): Int = data[at].toInt() and 0xFF

        private fun u16(data: ByteArray, at: Int, little: Boolean): Int {
            if (at < 0 || at + 2 > data.size) return 0
            val first = byte(data, at)
            val second = byte(data, at + 1)
            return if (little) first or (second shl 8) else (first shl 8) or second
        }

        private fun u32(data: ByteArray, at: Int, little: Boolean): Long {
            if (at < 0 || at + 4 > data.size) return -1L
            val b0 = byte(data, at).toLong()
            val b1 = byte(data, at + 1).toLong()
            val b2 = byte(data, at + 2).toLong()
            val b3 = byte(data, at + 3).toLong()
            return if (little) {
                b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
            } else {
                (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
            }
        }
    }
}

/**
 * Affine map from stored pixel coordinates to upright pixel coordinates, plus the upright size:
 * `x = a*u + b*v + tx`, `y = c*u + d*v + ty` over the source rectangle `[0,width] × [0,height]`.
 */
data class ExifTransform(
    val width: Int,
    val height: Int,
    val a: Float,
    val b: Float,
    val tx: Float,
    val c: Float,
    val d: Float,
    val ty: Float,
) {
    fun mapX(u: Float, v: Float): Float = a * u + b * v + tx

    fun mapY(u: Float, v: Float): Float = c * u + d * v + ty

    companion object {
        fun of(orientation: ExifOrientation, sourceWidth: Int, sourceHeight: Int): ExifTransform {
            val w = sourceWidth.toFloat()
            val h = sourceHeight.toFloat()
            return when (orientation) {
                ExifOrientation.NORMAL ->
                    ExifTransform(sourceWidth, sourceHeight, 1f, 0f, 0f, 0f, 1f, 0f)
                ExifOrientation.MIRROR_HORIZONTAL ->
                    ExifTransform(sourceWidth, sourceHeight, -1f, 0f, w, 0f, 1f, 0f)
                ExifOrientation.ROTATE_180 ->
                    ExifTransform(sourceWidth, sourceHeight, -1f, 0f, w, 0f, -1f, h)
                ExifOrientation.MIRROR_VERTICAL ->
                    ExifTransform(sourceWidth, sourceHeight, 1f, 0f, 0f, 0f, -1f, h)
                ExifOrientation.TRANSPOSE ->
                    ExifTransform(sourceHeight, sourceWidth, 0f, 1f, 0f, 1f, 0f, 0f)
                ExifOrientation.ROTATE_90_CW ->
                    ExifTransform(sourceHeight, sourceWidth, 0f, -1f, h, 1f, 0f, 0f)
                ExifOrientation.TRANSVERSE ->
                    ExifTransform(sourceHeight, sourceWidth, 0f, -1f, h, -1f, 0f, w)
                ExifOrientation.ROTATE_270_CW ->
                    ExifTransform(sourceHeight, sourceWidth, 0f, 1f, 0f, -1f, 0f, w)
            }
        }
    }
}
