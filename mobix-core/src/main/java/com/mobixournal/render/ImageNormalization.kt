package com.mobixournal.render

import kotlin.math.roundToInt

/**
 * Shared policy for inserted picture bytes: which container format they are (from the magic bytes)
 * and when they are too large to keep at their original pixel size.
 *
 * Both shells enforce the same [MAX_EDGE_PX] ceiling on insertion (Android re-encodes with
 * BitmapFactory/Bitmap.compress, desktop with Skia), so a phone photo never lands as a full
 * 12-megapixel bitmap in the document or its decoded cache. The pure arithmetic lives here so the
 * JVM suite can pin it; the SVG writer labels data URIs with [mimeOf] for the same reason.
 */
object ImageNormalization {
    /** Longest edge kept when a picture is inserted; larger images are scaled down preserving ratio. */
    const val MAX_EDGE_PX = 2048
    const val JPEG_QUALITY = 85
    const val WEBP_QUALITY = 85

    enum class Format(val mime: String) {
        JPEG("image/jpeg"),
        PNG("image/png"),
        GIF("image/gif"),
        WEBP("image/webp"),
    }

    /** The output encoder chosen when a picture has to be rescaled. GIF is flattened to PNG. */
    enum class Encoding { JPEG, PNG, WEBP }

    /** The format read from [data]'s magic bytes, or null when the signature is unknown. */
    fun formatOf(data: ByteArray): Format? = when {
        data.size >= 3 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte() && data[2] == 0xFF.toByte() ->
            Format.JPEG
        data.size >= 8 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
            data[2] == 0x4E.toByte() && data[3] == 0x47.toByte() &&
            data[4] == 0x0D.toByte() && data[5] == 0x0A.toByte() &&
            data[6] == 0x1A.toByte() && data[7] == 0x0A.toByte() -> Format.PNG
        data.size >= 6 && data[0] == 'G'.code.toByte() && data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == '8'.code.toByte() &&
            (data[4] == '7'.code.toByte() || data[4] == '9'.code.toByte()) &&
            data[5] == 'a'.code.toByte() -> Format.GIF
        data.size >= 12 && data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte() &&
            data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
            data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte() -> Format.WEBP
        else -> null
    }

    /** The MIME type for an SVG data URI; unknown signatures keep the editor's PNG default. */
    fun mimeOf(data: ByteArray): String = formatOf(data)?.mime ?: Format.PNG.mime

    /** The encoder to use when resizing [data] to a smaller edge. */
    fun encodingFor(data: ByteArray): Encoding = when (formatOf(data)) {
        Format.JPEG -> Encoding.JPEG
        Format.WEBP -> Encoding.WEBP
        else -> Encoding.PNG
    }

    /**
     * The target size for a [width] × [height] picture under [maxEdge], or null when it already fits
     * (or the dimensions are unusable). The longer edge is clamped exactly to [maxEdge] and the other
     * follows the original ratio, at least 1 px.
     */
    fun scaledSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE_PX): Pair<Int, Int>? {
        if (width <= 0 || height <= 0 || maxEdge <= 0) return null
        val longest = maxOf(width, height)
        if (longest <= maxEdge) return null
        val scale = maxEdge.toDouble() / longest
        val w = (width * scale).roundToInt().coerceIn(1, maxEdge)
        val h = (height * scale).roundToInt().coerceIn(1, maxEdge)
        return w to h
    }
}
