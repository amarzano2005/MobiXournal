package com.mobixournal.desktop.io

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.mobixournal.format.model.ImageElement
import org.jetbrains.skia.Image as SkiaImage

/**
 * An LRU cache of decoded Compose [ImageBitmap]s for [ImageElement]s, bounded both by entry count
 * and by estimated decoded bytes so a few large photos cannot grow the heap without limit.
 *
 * Keyed by the raw byte array *reference* (identity, not content) so moving or scaling an element
 * during interactive gestures reuses the cached bitmap without re-decoding. A failed decode is
 * remembered briefly and retried later, never cached as a permanent null.
 */
internal object DesktopImageCache {
    private const val MAX_ENTRIES = 64
    private const val DEFAULT_MAX_BYTES = 64L * 1024 * 1024
    private const val FAILED_RETRY_NANOS = 1_500_000_000L

    private class Key(val data: ByteArray) {
        override fun equals(other: Any?): Boolean = other is Key && other.data === data
        override fun hashCode(): Int = System.identityHashCode(data)
    }

    private val lock = Any()
    private val lruCache = LinkedHashMap<Key, ImageBitmap>(MAX_ENTRIES, 0.75f, true)
    private val failed = HashMap<Key, Long>()
    private var cachedBytes = 0L
    private var maxBytes = DEFAULT_MAX_BYTES

    /**
     * Resolves the [ImageBitmap] for [element], decoding and caching if needed.
     * Returns null if decoding fails (e.g. corrupt or invalid bytes).
     */
    fun get(element: ImageElement): ImageBitmap? {
        val key = Key(element.data)
        synchronized(lock) {
            lruCache[key]?.let { return it }
            val failedAt = failed[key]
            if (failedAt != null) {
                if (System.nanoTime() - failedAt < FAILED_RETRY_NANOS) return null
                failed.remove(key)
            }
        }
        val bitmap = runCatching {
            SkiaImage.makeFromEncoded(element.data).toComposeImageBitmap()
        }.getOrNull()

        synchronized(lock) {
            if (bitmap == null) {
                if (failed.size >= MAX_ENTRIES) failed.clear()
                failed[key] = System.nanoTime()
                return null
            }
            failed.remove(key)
            lruCache[key]?.let { return it }
            lruCache[key] = bitmap
            cachedBytes += bitmapBytes(bitmap)
            evictLocked()
        }
        return bitmap
    }

    private fun bitmapBytes(bitmap: ImageBitmap): Long =
        bitmap.width.toLong() * bitmap.height.toLong() * 4L

    private fun evictLocked() {
        val iterator = lruCache.entries.iterator()
        while ((lruCache.size > MAX_ENTRIES || cachedBytes > maxBytes) && iterator.hasNext()) {
            val entry = iterator.next()
            cachedBytes -= bitmapBytes(entry.value)
            iterator.remove()
        }
        if (cachedBytes < 0) cachedBytes = 0
    }

    fun clear() {
        synchronized(lock) {
            lruCache.clear()
            failed.clear()
            cachedBytes = 0
        }
    }

    /** Test seam: reset the cache and set a smaller byte budget. */
    internal fun resetForTest(budgetBytes: Long = DEFAULT_MAX_BYTES) {
        synchronized(lock) {
            lruCache.clear()
            failed.clear()
            cachedBytes = 0
            maxBytes = budgetBytes
        }
    }

    internal fun cachedBytesForTest(): Long = synchronized(lock) { cachedBytes }

    internal fun entryCountForTest(): Int = synchronized(lock) { lruCache.size }
}
