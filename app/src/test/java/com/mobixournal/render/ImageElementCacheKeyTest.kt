package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure checks for the Android image-element cache key and its nearest-stand-in lookup. */
class ImageElementCacheKeyTest {

    @Test
    fun `same data reference and size bucket hit the same key`() {
        val data = byteArrayOf(1, 2, 3)
        val first = ImageElementCacheKey.of(data, 300, 200)
        val second = ImageElementCacheKey.of(data, 310, 210)
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `equal bytes in different arrays do not collide`() {
        val first = ImageElementCacheKey.of(byteArrayOf(1, 2, 3), 300, 200)
        val second = ImageElementCacheKey.of(byteArrayOf(1, 2, 3), 300, 200)
        assertNotEquals(first, second)
    }

    @Test
    fun `crossing a bucket produces a new key`() {
        val data = byteArrayOf(1, 2, 3)
        assertNotEquals(
            ImageElementCacheKey.of(data, 256, 256),
            ImageElementCacheKey.of(data, 257, 256),
        )
        assertEquals(4096, ImageElementCacheKey.bucket(10_000))
        assertEquals(128, ImageElementCacheKey.bucket(0))
    }

    @Test
    fun `nearest picks the closest cached bucket of the same data`() {
        val data = byteArrayOf(1, 2, 3)
        val other = byteArrayOf(1, 2, 3)
        val target = ImageElementCacheKey.of(data, 600, 600)
        val near = ImageElementCacheKey.of(data, 640, 512)
        val far = ImageElementCacheKey.of(data, 1024, 1024)
        val foreign = ImageElementCacheKey.of(other, 640, 640)
        assertEquals(near, ImageElementCacheKey.nearest(target, listOf(far, foreign, near)))
        assertNull(ImageElementCacheKey.nearest(target, listOf(foreign)))
    }
}
