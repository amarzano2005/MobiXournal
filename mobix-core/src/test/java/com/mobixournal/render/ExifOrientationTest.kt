package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure EXIF orientation parsing and upright transform geometry. */
class ExifOrientationTest {

    private fun tiff(orientation: Int, little: Boolean): ByteArray {
        val bytes = ByteArray(26)
        fun put16(at: Int, value: Int) {
            if (little) {
                bytes[at] = value.toByte()
                bytes[at + 1] = (value shr 8).toByte()
            } else {
                bytes[at] = (value shr 8).toByte()
                bytes[at + 1] = value.toByte()
            }
        }
        fun put32(at: Int, value: Int) {
            if (little) {
                bytes[at] = value.toByte()
                bytes[at + 1] = (value shr 8).toByte()
                bytes[at + 2] = (value shr 16).toByte()
                bytes[at + 3] = (value shr 24).toByte()
            } else {
                bytes[at] = (value shr 24).toByte()
                bytes[at + 1] = (value shr 16).toByte()
                bytes[at + 2] = (value shr 8).toByte()
                bytes[at + 3] = value.toByte()
            }
        }
        if (little) {
            bytes[0] = 'I'.code.toByte()
            bytes[1] = 'I'.code.toByte()
        } else {
            bytes[0] = 'M'.code.toByte()
            bytes[1] = 'M'.code.toByte()
        }
        put16(2, 42)
        put32(4, 8)
        put16(8, 1)
        put16(10, 0x0112)
        put16(12, 3)
        put32(14, 1)
        put16(18, orientation)
        put32(22, 0)
        return bytes
    }

    private fun jpeg(orientation: Int, little: Boolean = true): ByteArray {
        val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff(orientation, little)
        val length = payload.size + 2
        val app1 = byteArrayOf(
            0xFF.toByte(), 0xE1.toByte(),
            (length shr 8).toByte(), length.toByte(),
        ) + payload
        return byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + app1
    }

    private fun png(orientation: Int): ByteArray {
        val tiff = tiff(orientation, little = false)
        val chunk = byteArrayOf(
            (tiff.size shr 24).toByte(), (tiff.size shr 16).toByte(),
            (tiff.size shr 8).toByte(), tiff.size.toByte(),
            'e'.code.toByte(), 'X'.code.toByte(), 'I'.code.toByte(), 'f'.code.toByte(),
        ) + tiff + byteArrayOf(0, 0, 0, 0)
        val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        return signature + chunk
    }

    private fun webp(orientation: Int): ByteArray {
        val tiff = tiff(orientation, little = true)
        val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val size = payload.size
        val riffSize = 4 + 8 + size
        fun le32(value: Int) = byteArrayOf(
            value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte(),
        )
        return "RIFF".toByteArray() + le32(riffSize) + "WEBP".toByteArray() +
            "EXIF".toByteArray() + le32(size) + payload
    }

    @Test
    fun `reads orientation from little and big endian jpeg app1`() {
        assertEquals(ExifOrientation.ROTATE_90_CW, ExifOrientation.read(jpeg(6, little = true)))
        assertEquals(ExifOrientation.ROTATE_270_CW, ExifOrientation.read(jpeg(8, little = false)))
    }

    @Test
    fun `reads orientation from png exif and webp exif chunks`() {
        assertEquals(ExifOrientation.TRANSPOSE, ExifOrientation.read(png(5)))
        assertEquals(ExifOrientation.ROTATE_180, ExifOrientation.read(webp(3)))
    }

    @Test
    fun `missing malformed or unknown metadata falls back to normal`() {
        assertEquals(ExifOrientation.NORMAL, ExifOrientation.read(byteArrayOf(1, 2, 3)))
        assertEquals(ExifOrientation.NORMAL, ExifOrientation.read(jpeg(9)))
        assertEquals(ExifOrientation.NORMAL, ExifOrientation.read(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte())))
        assertEquals(ExifOrientation.NORMAL, ExifOrientation.fromExifValue(0))
    }

    @Test
    fun `every orientation maps the stored rectangle to upright bounds`() {
        val corners = listOf(0f to 0f, 4f to 0f, 0f to 3f, 4f to 3f)
        val expected = mapOf(
            ExifOrientation.NORMAL to listOf(0f to 0f, 4f to 0f, 0f to 3f, 4f to 3f),
            ExifOrientation.MIRROR_HORIZONTAL to listOf(4f to 0f, 0f to 0f, 4f to 3f, 0f to 3f),
            ExifOrientation.ROTATE_180 to listOf(4f to 3f, 0f to 3f, 4f to 0f, 0f to 0f),
            ExifOrientation.MIRROR_VERTICAL to listOf(0f to 3f, 4f to 3f, 0f to 0f, 4f to 0f),
            ExifOrientation.TRANSPOSE to listOf(0f to 0f, 0f to 4f, 3f to 0f, 3f to 4f),
            ExifOrientation.ROTATE_90_CW to listOf(3f to 0f, 3f to 4f, 0f to 0f, 0f to 4f),
            ExifOrientation.TRANSVERSE to listOf(3f to 4f, 3f to 0f, 0f to 4f, 0f to 0f),
            ExifOrientation.ROTATE_270_CW to listOf(0f to 4f, 0f to 0f, 3f to 4f, 3f to 0f),
        )
        for ((orientation, points) in expected) {
            val transform = ExifTransform.of(orientation, 4, 3)
            assertEquals(if (orientation.swapsDimensions) 3 else 4, transform.width)
            assertEquals(if (orientation.swapsDimensions) 4 else 3, transform.height)
            for (i in corners.indices) {
                assertEquals(orientation.name, points[i].first, transform.mapX(corners[i].first, corners[i].second), 0f)
                assertEquals(orientation.name, points[i].second, transform.mapY(corners[i].first, corners[i].second), 0f)
            }
        }
    }

    @Test
    fun `portrait photo with exif 6 is sized using upright dimensions`() {
        val transform = ExifTransform.of(ExifOrientation.ROTATE_90_CW, 4000, 3000)
        assertEquals(3000, transform.width)
        assertEquals(4000, transform.height)
        assertEquals("rotated photo stays portrait when scaled", 1536 to 2048, ImageNormalization.scaledSize(transform.width, transform.height))
    }
}
