package com.mobixournal.render

import kotlin.math.abs

/**
 * Cache key for a decoded image element: the *byte array reference* plus a 128 px size bucket.
 *
 * [ByteArray] equality compares content, so hashing a picture's megabytes every frame would be
 * wasteful; a copy of an image element made by a drag or resize keeps the same `data` reference, so
 * it hits the same entry while the requested box stays in one bucket.
 */
internal class ImageElementCacheKey private constructor(
    val data: ByteArray,
    val widthBucket: Int,
    val heightBucket: Int,
) {
    override fun equals(other: Any?): Boolean =
        other is ImageElementCacheKey && other.data === data &&
            other.widthBucket == widthBucket && other.heightBucket == heightBucket

    override fun hashCode(): Int {
        var result = System.identityHashCode(data)
        result = 31 * result + widthBucket
        result = 31 * result + heightBucket
        return result
    }

    companion object {
        const val BUCKET_PX = 128
        const val MAX_BUCKET_PX = 4096

        fun bucket(px: Int): Int {
            val safe = px.coerceIn(1, MAX_BUCKET_PX)
            return (((safe + BUCKET_PX - 1) / BUCKET_PX) * BUCKET_PX).coerceAtMost(MAX_BUCKET_PX)
        }

        fun of(data: ByteArray, reqWidth: Int, reqHeight: Int): ImageElementCacheKey =
            ImageElementCacheKey(data, bucket(reqWidth), bucket(reqHeight))

        /**
         * The closest cached key with the same [target]'s byte reference, so a resize can paint the
         * nearest already-decoded bitmap as a stand-in until the exact bucket lands.
         */
        fun nearest(
            target: ImageElementCacheKey,
            candidates: Collection<ImageElementCacheKey>,
        ): ImageElementCacheKey? = candidates.asSequence()
            .filter { it.data === target.data }
            .minByOrNull {
                abs(it.widthBucket - target.widthBucket) + abs(it.heightBucket - target.heightBucket)
            }
    }
}
