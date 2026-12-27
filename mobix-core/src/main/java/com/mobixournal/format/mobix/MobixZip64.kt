package com.mobixournal.format.mobix

import java.io.RandomAccessFile

/**
 * Thresholds deciding when [MobixZip] switches from classic 32-bit ZIP headers to APPNOTE ZIP64.
 *
 * [Standard] matches the ZIP APPNOTE specification (`0xFFFF` entries, `0xFFFFFFFF` unsigned 32-bit
 * field values). Tests pass smaller thresholds to exercise full ZIP64 read/write round-trips in
 * milliseconds without allocating 4 GiB files.
 */
internal data class Zip64Thresholds(
    val maxClassicEntries: Int = 0xFFFF,
    val maxClassicField: Long = 0xFFFFFFFFL,
) {
    /** True when [count] cannot fit in a classic 16-bit EOCD entry counter. */
    fun needsEntryCount64(count: Int): Boolean = count >= maxClassicEntries

    /** True when [value] cannot fit in a classic 32-bit unsigned ZIP field. */
    fun needsField64(value: Long): Boolean = value >= maxClassicField

    companion object {
        val Standard = Zip64Thresholds()
    }
}

/**
 * APPNOTE 4.5.3 / 4.3.14 / 4.3.15 ZIP64 record encoders and decoders used by [MobixZip].
 */
internal object MobixZip64 {
    const val VERSION_NEEDED_CLASSIC = 20
    const val VERSION_NEEDED_ZIP64 = 45

    const val SENTINEL_SHORT = 0xFFFF
    const val SENTINEL_INT = 0xFFFFFFFFL

    const val EXTRA_TAG = 0x0001
    const val DESCRIPTOR_SIG = 0x08074b50
    const val DATA_DESCRIPTOR_32_SIZE = 16
    const val DATA_DESCRIPTOR_64_SIZE = 24

    const val EOCD64_SIG = 0x06064b50
    const val EOCD64_FIXED_SIZE = 56
    const val EOCD64_BODY_SIZE = 44L

    const val LOCATOR64_SIG = 0x07064b50
    const val LOCATOR64_SIZE = 20

    /**
     * Parsed `0x0001` ZIP64 extended information extra field values for a central directory record.
     * Each field is non-null only when the corresponding 32-bit field in the record held [SENTINEL_INT].
     */
    data class ExtraValues(
        val size: Long?,
        val compressedSize: Long?,
        val localHeaderOffset: Long?,
    )

    /** Encode a local-header `0x0001` extra field holding both 64-bit uncompressed and compressed sizes. */
    fun encodeLocalExtra(size: Long, compressed: Long): ByteArray {
        val out = ByteArray(4 + 16)
        out.writeShortLe(0, EXTRA_TAG)
        out.writeShortLe(2, 16)
        out.writeLongLe(4, size)
        out.writeLongLe(12, compressed)
        return out
    }

    /**
     * Encode a central-directory `0x0001` extra field containing only those values that overflowed
     * their 32-bit header slots, in APPNOTE order: size, compressed size, local header offset.
     */
    fun encodeCentralExtra(
        includeSize: Boolean,
        size: Long,
        includeCompressed: Boolean,
        compressed: Long,
        includeOffset: Boolean,
        offset: Long,
    ): ByteArray {
        val payloadSize = (if (includeSize) 8 else 0) +
            (if (includeCompressed) 8 else 0) +
            (if (includeOffset) 8 else 0)
        if (payloadSize == 0) return ByteArray(0)
        val out = ByteArray(4 + payloadSize)
        out.writeShortLe(0, EXTRA_TAG)
        out.writeShortLe(2, payloadSize)
        var pos = 4
        if (includeSize) {
            out.writeLongLe(pos, size)
            pos += 8
        }
        if (includeCompressed) {
            out.writeLongLe(pos, compressed)
            pos += 8
        }
        if (includeOffset) {
            out.writeLongLe(pos, offset)
        }
        return out
    }

    /** Decode a central-directory extra field buffer for any sentinel-marked 64-bit fields. */
    fun decodeCentralExtra(
        extra: ByteArray,
        needSize: Boolean,
        needCompressed: Boolean,
        needOffset: Boolean,
    ): ExtraValues? {
        var pos = 0
        while (pos + 4 <= extra.size) {
            val tag = extra.shortAt(pos)
            val dataLen = extra.shortAt(pos + 2)
            pos += 4
            if (pos + dataLen > extra.size) return null
            if (tag == EXTRA_TAG) {
                var p = pos
                val end = pos + dataLen
                val size = if (needSize) {
                    if (p + 8 > end) return null
                    extra.longAt(p).also { p += 8 }
                } else null
                val compressed = if (needCompressed) {
                    if (p + 8 > end) return null
                    extra.longAt(p).also { p += 8 }
                } else null
                val offset = if (needOffset) {
                    if (p + 8 > end) return null
                    extra.longAt(p)
                } else null
                return ExtraValues(size, compressed, offset)
            }
            pos += dataLen
        }
        return null
    }

    /** Encode a 32-bit (16 B) or 64-bit (24 B) streaming data descriptor. */
    fun encodeDataDescriptor(crc: Long, compressed: Long, size: Long, zip64: Boolean): ByteArray {
        return if (zip64) {
            ByteArray(DATA_DESCRIPTOR_64_SIZE).also {
                it.writeIntLe(0, DESCRIPTOR_SIG)
                it.writeIntLe(4, crc.toInt())
                it.writeLongLe(8, compressed)
                it.writeLongLe(16, size)
            }
        } else {
            ByteArray(DATA_DESCRIPTOR_32_SIZE).also {
                it.writeIntLe(0, DESCRIPTOR_SIG)
                it.writeIntLe(4, crc.toInt())
                it.writeIntLe(8, compressed.toInt())
                it.writeIntLe(12, size.toInt())
            }
        }
    }

    /** Encode a ZIP64 End of Central Directory Record (56 bytes). */
    fun encodeEocd64(
        entryCount: Long,
        centralDirSize: Long,
        centralDirOffset: Long,
    ): ByteArray = ByteArray(EOCD64_FIXED_SIZE).also { out ->
        out.writeIntLe(0, EOCD64_SIG)
        out.writeLongLe(4, EOCD64_BODY_SIZE)
        out.writeShortLe(12, VERSION_NEEDED_ZIP64)
        out.writeShortLe(14, VERSION_NEEDED_ZIP64)
        out.writeIntLe(16, 0) // disk number
        out.writeIntLe(20, 0) // disk with CD start
        out.writeLongLe(24, entryCount)
        out.writeLongLe(32, entryCount)
        out.writeLongLe(40, centralDirSize)
        out.writeLongLe(48, centralDirOffset)
    }

    /** Encode a ZIP64 End of Central Directory Locator (20 bytes). */
    fun encodeLocator64(eocd64Offset: Long): ByteArray = ByteArray(LOCATOR64_SIZE).also { out ->
        out.writeIntLe(0, LOCATOR64_SIG)
        out.writeIntLe(4, 0) // disk with ZIP64 EOCD
        out.writeLongLe(8, eocd64Offset)
        out.writeIntLe(16, 1) // total disks
    }

    /** Parsed ZIP64 EOCD central-directory pointer. */
    data class Zip64End(val cdOffset: Long, val entryCount: Long)

    /**
     * Read the ZIP64 EOCD Locator immediately preceding the classic EOCD at [eocdFileOffset] and
     * resolve the ZIP64 EOCD record it references. Returns null if no valid ZIP64 locator/record exists.
     */
    fun readEndRecord64(raf: RandomAccessFile, eocdFileOffset: Long): Zip64End? {
        val locatorOffset = eocdFileOffset - LOCATOR64_SIZE
        if (locatorOffset < 0) return null
        val locator = ByteArray(LOCATOR64_SIZE)
        raf.seek(locatorOffset)
        raf.readFully(locator)
        if (locator.intAt(0) != LOCATOR64_SIG) return null
        val eocd64Offset = locator.longAt(8)
        if (eocd64Offset < 0 || eocd64Offset + EOCD64_FIXED_SIZE > locatorOffset) return null

        val rec = ByteArray(EOCD64_FIXED_SIZE)
        raf.seek(eocd64Offset)
        raf.readFully(rec)
        if (rec.intAt(0) != EOCD64_SIG) return null
        val count = rec.longAt(32)
        val cdOffset = rec.longAt(48)
        if (count < 0 || cdOffset < 0) return null
        return Zip64End(cdOffset = cdOffset, entryCount = count)
    }

    private fun ByteArray.shortAt(at: Int): Int =
        (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

    private fun ByteArray.intAt(at: Int): Int =
        (this[at].toInt() and 0xFF) or
            ((this[at + 1].toInt() and 0xFF) shl 8) or
            ((this[at + 2].toInt() and 0xFF) shl 16) or
            ((this[at + 3].toInt() and 0xFF) shl 24)

    private fun ByteArray.longAt(at: Int): Long =
        (intAt(at).toLong() and 0xFFFFFFFFL) or (intAt(at + 4).toLong() shl 32)

    private fun ByteArray.writeShortLe(at: Int, value: Int) {
        this[at] = (value and 0xFF).toByte()
        this[at + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun ByteArray.writeIntLe(at: Int, value: Int) {
        this[at] = (value and 0xFF).toByte()
        this[at + 1] = ((value ushr 8) and 0xFF).toByte()
        this[at + 2] = ((value ushr 16) and 0xFF).toByte()
        this[at + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun ByteArray.writeLongLe(at: Int, value: Long) {
        writeIntLe(at, value.toInt())
        writeIntLe(at + 4, (value ushr 32).toInt())
    }
}
