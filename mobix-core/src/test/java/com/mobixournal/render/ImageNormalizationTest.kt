package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure policy checks for inserted image sizing and magic-byte format detection. */
class ImageNormalizationTest {

    @Test
    fun `pictures within the ceiling keep their size`() {
        assertNull(ImageNormalization.scaledSize(2048, 1024))
        assertNull(ImageNormalization.scaledSize(100, 50))
    }

    @Test
    fun `large landscape and square pictures clamp the longest edge`() {
        assertEquals(2048 to 1024, ImageNormalization.scaledSize(3000, 1500))
        assertEquals(2048 to 2048, ImageNormalization.scaledSize(4000, 4000))
    }

    @Test
    fun `large portrait pictures keep their ratio`() {
        assertEquals(1024 to 2048, ImageNormalization.scaledSize(1500, 3000))
    }

    @Test
    fun `degenerate sizes are not resized`() {
        assertNull(ImageNormalization.scaledSize(0, 100))
        assertNull(ImageNormalization.scaledSize(100, -1))
    }

    @Test
    fun `magic bytes identify jpeg png gif and webp`() {
        assertEquals(ImageNormalization.Format.JPEG, ImageNormalization.formatOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertEquals(
            ImageNormalization.Format.PNG,
            ImageNormalization.formatOf(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)),
        )
        assertEquals(
            ImageNormalization.Format.GIF,
            ImageNormalization.formatOf("GIF89a".toByteArray() + ByteArray(4)),
        )
        assertEquals(
            ImageNormalization.Format.WEBP,
            ImageNormalization.formatOf("RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray()),
        )
    }

    @Test
    fun `unknown bytes default to png`() {
        assertNull(ImageNormalization.formatOf(byteArrayOf(1, 2, 3)))
        assertEquals("image/png", ImageNormalization.mimeOf(byteArrayOf(1, 2, 3)))
        assertEquals("image/webp", ImageNormalization.mimeOf("RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray()))
    }

    @Test
    fun `resize keeps jpeg and webp while gif flattens to png`() {
        assertEquals(
            ImageNormalization.Encoding.JPEG,
            ImageNormalization.encodingFor(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())),
        )
        assertEquals(
            ImageNormalization.Encoding.WEBP,
            ImageNormalization.encodingFor("RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray()),
        )
        assertEquals(ImageNormalization.Encoding.PNG, ImageNormalization.encodingFor("GIF89a".toByteArray()))
    }
}
