package com.mobixournal.format.mobix

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.Calendar
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry

/**
 * Rewriting a ZIP **without recompressing it**: reading an entry the way the archive stores it, and
 * writing an archive whose entries can be copied verbatim.
 *
 * `java.util.zip` has no vocabulary for this. `ZipInputStream`/`ZipFile` hand back *inflated* entry
 * bytes, so streaming an unchanged entry through them means inflating and deflating it again — the work
 * an incremental save exists to avoid — and `ZipOutputStream` always deflates what it is given, so it
 * cannot be handed bytes it did not produce. Hence the two narrow pieces here: a read of the central
 * directory, which is the only place that states where an entry's bytes are, and a writer that emits
 * local headers, the central directory and the end record itself.
 *
 * Both are deliberately limited: STORED and DEFLATED only, no encryption, and **no ZIP64** — an archive
 * that needs it is refused here and left to the re-deflating path. Every local header is written with
 * its sizes and CRC already known, so no data descriptor is needed, which is also why an archive this
 * writes comes out slightly *smaller* than one `ZipOutputStream` produced.
 */
internal object MobixZip {

    /**
     * An entry as the archive stores it: how it is compressed, its recorded CRC and sizes, and how to
     * **copy its compressed bytes out** — as a stream, not an array, so copying a 160 MB recording out
     * of a source archive costs a 64 KiB buffer instead of the recording.
     */
    class RawEntry(
        override val method: Int,
        override val crc: Long,
        override val size: Long,
        override val compressedSize: Long,
        private val copy: (OutputStream) -> Unit,
    ) : MobixRawEntry {

        /** Write the entry's stored (compressed) bytes to [sink], exactly as they are in the source. */
        override fun copyTo(sink: OutputStream) = copy(sink)

        /**
         * The entry's stored bytes as one array — what a **test** compares. A writer never asks for
         * this: it would undo the streaming that makes copying a long entry cheap.
         */
        val bytes: ByteArray get() = ByteArrayOutputStream().also { copyTo(it) }.toByteArray()

        /**
         * This entry with its bytes read **now**, so it outlives the [Index] that produced it — the
         * single-shot [rawEntry] helper closes the file it read from.
         */
        internal fun readNow(): RawEntry {
            val read = bytes
            return RawEntry(method, crc, size, compressedSize) { out -> out.write(read) }
        }
    }

    /**
     * The bytes [name] is stored as in [file], or null when this archive cannot be read that way — ZIP64,
     * encrypted, not a ZIP at all, or no such entry. A null is not an error: the caller re-deflates.
     *
     * One entry, one file open: a caller that copies many entries wants [Index] instead, which reads the
     * file once.
     */
    fun rawEntry(file: File, name: String): RawEntry? =
        runCatching { Index(file).use { it.rawEntry(name)?.readNow() } }.getOrNull()

    /**
     * One file's entries, as the archive stores them, **read once**.
     *
     * A repack copies every unchanged entry out of the source, so reading the central directory per
     * entry — which is what [rawEntry] does, and what the first version of this did for every copy — made
     * a save quadratic: a two-hundred-page notebook re-parsed two hundred records two hundred times,
     * which cost half a second and buried everything the save was actually doing
     * (`MobixIncrementalSaveBenchmarkTest` is the measurement that found it). The directory is the
     * archive's own index, so this holds it while the file is open and answers every copy from it.
     */
    class Index(file: File) : AutoCloseable {

        private val raf = RandomAccessFile(file, "r")
        private val records = centralDirectory(raf).associateBy { it.name }

        /**
         * How to copy [name] as the archive stores it, or null when it cannot be handed over. The
         * bytes are read when the copy runs, in bounded chunks — a repack streams a long recording
         * out of its source instead of materialising it.
         */
        @Synchronized
        fun rawEntry(name: String): RawEntry? {
            val record = records[name] ?: return null
            if (record.method != ZipEntry.STORED && record.method != ZipEntry.DEFLATED) return null
            val dataOffset = record.localHeaderOffset + LOCAL_HEADER_SIZE +
                localHeaderSizes(raf, record.localHeaderOffset)
            return RawEntry(record.method, record.crc, record.size, record.compressedSize) { sink ->
                // The index is one file handle: a copy owns it while it runs, so two copies (or a copy
                // and a page read) can never interleave their seeks.
                synchronized(this) {
                    raf.seek(dataOffset)
                    var remaining = record.compressedSize
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (remaining > 0) {
                        val n = raf.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (n <= 0) throw java.io.IOException("entry $name is truncated in the source archive")
                        sink.write(buffer, 0, n)
                        remaining -= n
                    }
                }
            }
        }

        override fun close() = raf.close()
    }

    private class Record(
        val name: String,
        val method: Int,
        val crc: Long,
        val size: Long,
        val compressedSize: Long,
        val localHeaderOffset: Long,
    )

    /** The name and extra-field lengths of the local header at [offset]; the entry's data starts after. */
    private fun localHeaderSizes(raf: RandomAccessFile, offset: Long): Int {
        raf.seek(offset + 26)
        return readShort(raf) + readShort(raf)
    }

    /**
     * Every entry the archive's central directory lists. The local headers cannot be walked instead: an
     * entry written with a data descriptor — which is what `ZipOutputStream` produces — leaves its sizes
     * zero in the local header, so there is no way to skip over its bytes. The central directory always
     * has them.
     */
    private fun centralDirectory(raf: RandomAccessFile): List<Record> {
        val end = endRecord(raf) ?: return emptyList()
        val out = ArrayList<Record>(end.count.coerceAtLeast(0))
        var at = end.offset
        repeat(end.count) {
            raf.seek(at)
            if (readInt(raf) != CENTRAL_SIGNATURE) return out
            readShort(raf) // version made by
            raf.seek(at + 8)
            val flags = readShort(raf)
            val method = readShort(raf)
            raf.seek(at + 16)
            val crc = readInt(raf).toLong() and 0xFFFFFFFFL
            val compressed = readInt(raf).toLong() and 0xFFFFFFFFL
            val size = readInt(raf).toLong() and 0xFFFFFFFFL
            val nameLength = readShort(raf)
            val extraLength = readShort(raf)
            val commentLength = readShort(raf)
            raf.seek(at + 42)
            val headerOffset = readInt(raf).toLong() and 0xFFFFFFFFL
            raf.seek(at + CENTRAL_HEADER_SIZE)
            val name = ByteArray(nameLength).also { raf.readFully(it) }.toString(Charsets.UTF_8)
            val needCompressed = compressed == ZIP64_MARKER
            val needSize = size == ZIP64_MARKER
            val needOffset = headerOffset == ZIP64_MARKER
            var realCompressed = compressed
            var realSize = size
            var realOffset = headerOffset
            var extraOk = true
            if (needCompressed || needSize || needOffset) {
                val extra = if (extraLength > 0) ByteArray(extraLength).also { raf.readFully(it) } else ByteArray(0)
                val decoded = MobixZip64.decodeCentralExtra(extra, needSize, needCompressed, needOffset)
                if (decoded == null) {
                    extraOk = false
                } else {
                    decoded.size?.let { realSize = it }
                    decoded.compressedSize?.let { realCompressed = it }
                    decoded.localHeaderOffset?.let { realOffset = it }
                }
            }
            val usable = flags and FLAG_ENCRYPTED == 0 && extraOk &&
                realCompressed >= 0L && realSize >= 0L && realOffset >= 0L
            if (usable) out += Record(name, method, crc, realSize, realCompressed, realOffset)
            at += CENTRAL_HEADER_SIZE + nameLength + extraLength + commentLength
        }
        return out
    }

    private class EndRecord(val offset: Long, val count: Int)

    private fun endRecord(raf: RandomAccessFile): EndRecord? {
        val length = raf.length()
        val window = minOf(length, MAX_EOCD_SEARCH.toLong()).toInt()
        val tail = ByteArray(window)
        raf.seek(length - window)
        raf.readFully(tail)
        // The last signature whose stated comment length accounts for exactly the bytes left is the one.
        for (at in window - EOCD_SIZE downTo 0) {
            if (tail.intAt(at) != EOCD_SIGNATURE) continue
            if (at + EOCD_SIZE + tail.shortAt(at + 20) == window) {
                val eocdFileOffset = (length - window) + at
                val classicOffset = tail.intAt(at + 16).toLong() and 0xFFFFFFFFL
                val classicCount = tail.shortAt(at + 10)
                if (classicOffset == ZIP64_MARKER || classicCount == MobixZip64.SENTINEL_SHORT) {
                    val end64 = MobixZip64.readEndRecord64(raf, eocdFileOffset) ?: return null
                    if (end64.entryCount > Int.MAX_VALUE.toLong()) return null
                    return EndRecord(end64.cdOffset, end64.entryCount.toInt())
                }
                return EndRecord(classicOffset, classicCount)
            }
        }
        return null
    }

    /** A minimal writer: classic ZIP below [thresholds], APPNOTE ZIP64 beyond them. */
    class Writer(
        private val out: OutputStream,
        private val thresholds: Zip64Thresholds = Zip64Thresholds.Standard,
        private val deflateLevel: Int = Deflater.DEFAULT_COMPRESSION,
    ) {

        private class Centred(
            val name: String,
            val method: Int,
            val crc: Long,
            val size: Long,
            val compressedSize: Long,
            val offset: Long,
            val flags: Int,
            val zip64Local: Boolean,
        )

        private val centred = mutableListOf<Centred>()
        private var written = 0L

        private val calendar = Calendar.getInstance().apply { timeInMillis = System.currentTimeMillis() }
        private val dosDate = ((calendar.get(Calendar.YEAR) - 1980) shl 9) or
            ((calendar.get(Calendar.MONTH) + 1) shl 5) or calendar.get(Calendar.DAY_OF_MONTH)
        private val dosTime = (calendar.get(Calendar.HOUR_OF_DAY) shl 11) or
            (calendar.get(Calendar.MINUTE) shl 5) or (calendar.get(Calendar.SECOND) / 2)

        /** [bytes] stored uncompressed — the mimetype or a pre-compressed media entry. */
        fun putStored(name: String, bytes: ByteArray) =
            put(name, ZipEntry.STORED, crcOf(bytes), bytes, bytes.size.toLong())

        /** Stream [payload] uncompressed (`STORED`) with CRC and size known up front (bounded memory). */
        fun putStored(name: String, payload: MobixPayload) {
            val (crc, size) = payload.crc32AndSize()
            val offset = written
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            ClassicZipLimits.entry(centred.size, offset, nameBytes.size, size, size)
            val zip64Local = thresholds.needsField64(size)
            val extra = if (zip64Local) MobixZip64.encodeLocalExtra(size, size) else ByteArray(0)
            val header = localHeader(nameBytes.size, ZipEntry.STORED, crc, size, size, extra = extra)
            out.write(header)
            out.write(nameBytes)
            if (extra.isNotEmpty()) out.write(extra)
            payload.open().use { input ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n > 0) out.write(buffer, 0, n)
                }
            }
            written += header.size + nameBytes.size + extra.size + size
            centred += Centred(name, ZipEntry.STORED, crc, size, size, offset, 0, zip64Local)
        }

        /** [bytes] deflated fresh: content this save produced. */
        fun putDeflated(name: String, bytes: ByteArray) =
            put(name, ZipEntry.DEFLATED, crcOf(bytes), deflate(bytes), bytes.size.toLong())

        /**
         * [payload] deflated fresh, **read as it is written**: the archive receives the deflated stream
         * and the entry's CRC and sizes follow it in a data descriptor ([FLAG_DATA_DESCRIPTOR]), so a
         * long recording is compressed in a 64 KiB window instead of being buffered whole — twice, once
         * as itself and once as its deflated output.
         */
        fun putDeflated(name: String, payload: MobixPayload) {
            val offset = written
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            ClassicZipLimits.entry(centred.size, offset, nameBytes.size, payload.length.coerceAtLeast(0L), 0)
            val zip64Stream = thresholds.maxClassicField < Zip64Thresholds.Standard.maxClassicField ||
                thresholds.needsField64(payload.length)
            val extra = if (zip64Stream) MobixZip64.encodeLocalExtra(0L, 0L) else ByteArray(0)
            val header = localHeader(
                nameLength = nameBytes.size,
                method = ZipEntry.DEFLATED,
                crc = 0L,
                compressed = 0L,
                size = 0L,
                flags = FLAG_DATA_DESCRIPTOR,
                extra = extra,
            )
            out.write(header)
            out.write(nameBytes)
            if (extra.isNotEmpty()) out.write(extra)

            val counted = CountingOutputStream(out)
            val crc = CRC32()
            var size = 0L
            val deflater = Deflater(deflateLevel, true)
            val deflating = DeflaterOutputStream(counted, deflater, COPY_BUFFER_BYTES, true)
            try {
            payload.open().use { input ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    crc.update(buffer, 0, n)
                    deflating.write(buffer, 0, n)
                    size += n
                    if (!zip64Stream && (thresholds.needsField64(size) || thresholds.needsField64(counted.count))) {
                        throw java.io.IOException("Streamed entry exceeded classic ZIP size without ZIP64 header")
                    }
                }
            }
            deflating.finish()
            } finally { deflater.end() }
            val compressed = counted.count
            if (!zip64Stream && thresholds.needsField64(compressed)) {
                throw java.io.IOException("Streamed entry exceeded classic ZIP size without ZIP64 header")
            }

            val descriptor = MobixZip64.encodeDataDescriptor(crc.value, compressed, size, zip64 = zip64Stream)
            out.write(descriptor)

            written += header.size + nameBytes.size + extra.size + compressed + descriptor.size
            centred += Centred(name, ZipEntry.DEFLATED, crc.value, size, compressed, offset, FLAG_DATA_DESCRIPTOR, zip64Stream)
        }

        /** [entry]'s bytes copied verbatim — nothing is inflated, deflated or rewritten. */
        fun putRaw(name: String, entry: MobixRawEntry) {
            val offset = written
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            ClassicZipLimits.entry(centred.size, offset, nameBytes.size, entry.size, entry.compressedSize)
            val zip64Local = thresholds.needsField64(entry.size) || thresholds.needsField64(entry.compressedSize)
            val extra = if (zip64Local) MobixZip64.encodeLocalExtra(entry.size, entry.compressedSize) else ByteArray(0)
            val header = localHeader(nameBytes.size, entry.method, entry.crc, entry.compressedSize, entry.size, extra = extra)
            out.write(header)
            out.write(nameBytes)
            if (extra.isNotEmpty()) out.write(extra)
            entry.copyTo(out)
            written += header.size + nameBytes.size + extra.size + entry.compressedSize
            centred += Centred(name, entry.method, entry.crc, entry.size, entry.compressedSize, offset, 0, zip64Local)
        }

        /**
         * A local header whose sizes are inside it (no data descriptor, [FLAG_DATA_DESCRIPTOR] clear).
         * Only a stream whose length is unknown ahead of time — [putDeflated] over a payload — needs
         * the trailing descriptor instead.
         */
        private fun localHeader(
            nameLength: Int,
            method: Int,
            crc: Long,
            compressed: Long,
            size: Long,
            flags: Int = 0,
            extra: ByteArray = ByteArray(0),
        ): ByteArray {
            val zip64 = extra.isNotEmpty()
            val header = ByteArray(LOCAL_HEADER_SIZE)
            header.writeIntLe(0, LOCAL_SIGNATURE)
            header.writeShortLe(4, if (zip64) MobixZip64.VERSION_NEEDED_ZIP64 else VERSION_NEEDED)
            header.writeShortLe(6, flags)
            header.writeShortLe(8, method)
            header.writeShortLe(10, dosTime)
            header.writeShortLe(12, dosDate)
            header.writeIntLe(14, crc)
            header.writeIntLe(18, if (zip64) ZIP64_MARKER else compressed)
            header.writeIntLe(22, if (zip64) ZIP64_MARKER else size)
            header.writeShortLe(26, nameLength)
            header.writeShortLe(28, extra.size)
            return header
        }

        private fun put(name: String, method: Int, crc: Long, data: ByteArray, uncompressedSize: Long) {
            val offset = written
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            ClassicZipLimits.entry(centred.size, offset, nameBytes.size, uncompressedSize, data.size.toLong())
            val zip64Local = thresholds.needsField64(uncompressedSize) || thresholds.needsField64(data.size.toLong())
            val extra = if (zip64Local) MobixZip64.encodeLocalExtra(uncompressedSize, data.size.toLong()) else ByteArray(0)
            val header = localHeader(nameBytes.size, method, crc, data.size.toLong(), uncompressedSize, extra = extra)
            out.write(header)
            out.write(nameBytes)
            if (extra.isNotEmpty()) out.write(extra)
            out.write(data)
            written += header.size + nameBytes.size + extra.size + data.size
            centred += Centred(name, method, crc, uncompressedSize, data.size.toLong(), offset, 0, zip64Local)
        }

        /** Write the central directory and EOCD (plus ZIP64 EOCD & Locator when thresholds are crossed). */
        fun finish(): Long {
            val start = written
            ClassicZipLimits.field(start)
            for (entry in centred) {
                val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                val needSize = thresholds.needsField64(entry.size)
                val needCompressed = thresholds.needsField64(entry.compressedSize)
                val needOffset = thresholds.needsField64(entry.offset)
                val extra = MobixZip64.encodeCentralExtra(
                    needSize, entry.size,
                    needCompressed, entry.compressedSize,
                    needOffset, entry.offset,
                )
                val ver = if (entry.zip64Local || extra.isNotEmpty()) MobixZip64.VERSION_NEEDED_ZIP64 else VERSION_NEEDED
                val record = ByteArray(CENTRAL_HEADER_SIZE)
                record.writeIntLe(0, CENTRAL_SIGNATURE)
                record.writeShortLe(4, ver)
                record.writeShortLe(6, ver)
                record.writeShortLe(8, entry.flags)
                record.writeShortLe(10, entry.method)
                record.writeShortLe(12, dosTime)
                record.writeShortLe(14, dosDate)
                record.writeIntLe(16, entry.crc)
                record.writeIntLe(20, if (needCompressed) ZIP64_MARKER else entry.compressedSize)
                record.writeIntLe(24, if (needSize) ZIP64_MARKER else entry.size)
                record.writeShortLe(28, nameBytes.size)
                record.writeShortLe(30, extra.size)
                record.writeIntLe(42, if (needOffset) ZIP64_MARKER else entry.offset)
                out.write(record)
                out.write(nameBytes)
                if (extra.isNotEmpty()) out.write(extra)
                written += record.size + nameBytes.size + extra.size
            }
            val directorySize = written - start
            ClassicZipLimits.field(directorySize)
            val needCount64 = thresholds.needsEntryCount64(centred.size)
            val needDirSize64 = thresholds.needsField64(directorySize)
            val needDirOffset64 = thresholds.needsField64(start)
            if (needCount64 || needDirSize64 || needDirOffset64) {
                val eocd64Offset = written
                val eocd64 = MobixZip64.encodeEocd64(centred.size.toLong(), directorySize, start)
                val locator = MobixZip64.encodeLocator64(eocd64Offset)
                out.write(eocd64)
                out.write(locator)
                written += eocd64.size + locator.size
            }
            val eocd = ByteArray(EOCD_SIZE)
            eocd.writeIntLe(0, EOCD_SIGNATURE)
            eocd.writeShortLe(8, if (needCount64) MobixZip64.SENTINEL_SHORT else centred.size)
            eocd.writeShortLe(10, if (needCount64) MobixZip64.SENTINEL_SHORT else centred.size)
            eocd.writeIntLe(12, if (needDirSize64) ZIP64_MARKER else directorySize)
            eocd.writeIntLe(16, if (needDirOffset64) ZIP64_MARKER else start)
            out.write(eocd)
            written += eocd.size
            out.flush()
            return written
        }

        private fun deflate(bytes: ByteArray): ByteArray {
            val deflater = Deflater(deflateLevel, true)
            try {
                deflater.setInput(bytes)
                deflater.finish()
                val deflated = ByteArrayOutputStream(bytes.size.coerceAtLeast(64))
                val buffer = ByteArray(8192)
                while (!deflater.finished()) deflated.write(buffer, 0, deflater.deflate(buffer))
                return deflated.toByteArray()
            } finally {
                deflater.end()
            }
        }
    }

    private fun crcOf(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    private const val LOCAL_SIGNATURE = 0x04034b50
    private const val CENTRAL_SIGNATURE = 0x02014b50
    private const val EOCD_SIGNATURE = 0x06054b50
    private const val LOCAL_HEADER_SIZE = 30
    private const val CENTRAL_HEADER_SIZE = 46
    private const val EOCD_SIZE = 22

    /** The trailing record that states a streamed entry's CRC and sizes (APPNOTE 4.3.9.3). */
    private const val DATA_DESCRIPTOR_SIZE = 16
    private const val DESCRIPTOR_SIGNATURE = 0x08074b50

    /** Bit 3 of a local header's flags: "the sizes and CRC follow the data, not this header". */
    private const val FLAG_DATA_DESCRIPTOR = 0x8

    /** The chunk every streamed read or copy passes through. */
    private const val COPY_BUFFER_BYTES = 64 * 1024
    private const val VERSION_NEEDED = 20
    private const val FLAG_ENCRYPTED = 0x1
    private const val ZIP64_MARKER = 0xFFFFFFFFL
    private const val MAX_EOCD_SEARCH = 65557

    /** ZIP is little-endian everywhere; [RandomAccessFile] reads big-endian, so nothing goes direct. */
    private fun readShort(raf: RandomAccessFile): Int =
        ByteArray(2).also { raf.readFully(it) }.shortAt(0)

    private fun readInt(raf: RandomAccessFile): Int =
        ByteArray(4).also { raf.readFully(it) }.intAt(0)

    private fun ByteArray.shortAt(at: Int): Int = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)
    private fun ByteArray.intAt(at: Int): Int =
        (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8) or
            ((this[at + 2].toInt() and 0xFF) shl 16) or ((this[at + 3].toInt() and 0xFF) shl 24)

    private fun ByteArray.writeShortLe(at: Int, value: Int) {
        this[at] = (value and 0xFF).toByte()
        this[at + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun ByteArray.writeIntLe(at: Int, value: Int) {
        this[at] = (value and 0xFF).toByte()
        this[at + 1] = ((value shr 8) and 0xFF).toByte()
        this[at + 2] = ((value shr 16) and 0xFF).toByte()
        this[at + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun ByteArray.writeIntLe(at: Int, value: Long) = writeIntLe(at, value.toInt())

    /** An [OutputStream] that counts what passes through it, so a deflated stream can report its size. */
    private class CountingOutputStream(out: OutputStream) : java.io.FilterOutputStream(out) {
        var count: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            count += len
        }
    }
}
