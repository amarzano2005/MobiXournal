package com.mobixournal.format.mobix

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Shared delta write-ahead log (WAL) for `.mobix` session snapshots and crash recovery.
 *
 * Appends immutable `<baseline>.delta-<seq>.zip` records carrying only dirty entries under a
 * Base64-URL-isolated `entries/` namespace plus an `order` manifest. Metadata lives outside the
 * document entry namespace, so unknown document entries pass through untouched. Compaction writes a
 * watermarked baseline ([ZipCommentWatermark]) published via [AtomicPublish.commitStaged] before
 * deleting superseded deltas, keeping replay and cleanup idempotent after any crash.
 */
class MobixSessionJournal(private val baseline: File) {

    /** All delta records currently present alongside [baseline], sorted ascending by name. */
    fun records(): List<File> = baseline.parentFile?.listFiles()?.filter {
        it.name.startsWith(baseline.name + DELTA_PREFIX) && it.name.endsWith(DELTA_SUFFIX)
    }.orEmpty().sortedBy { it.name }

    /** Numeric sequence parsed from a delta filename, or `0L` if malformed. */
    fun sequenceOf(file: File): Long =
        file.name.substringAfterLast(DELTA_PREFIX).removeSuffix(DELTA_SUFFIX).toLongOrNull() ?: 0L

    /** Monotonic sequence strictly above wall-clock, baseline watermark, and existing delta files. */
    fun nextSequence(): Long = maxOf(
        System.currentTimeMillis(),
        ZipCommentWatermark.read(baseline) + 1L,
        (records().maxOfOrNull(::sequenceOf) ?: 0L) + 1L,
    )

    /** Stamp [file]'s ZIP comment checkpoint watermark with [sequence]. */
    fun mark(file: File, sequence: Long) = ZipCommentWatermark.write(file, sequence)

    /** True when there is at least one delta record newer than the baseline watermark. */
    fun hasUncompactedDeltas(): Boolean {
        val position = ZipCommentWatermark.read(baseline)
        return records().any { sequenceOf(it) > position }
    }

    /** Layered view over [baseline] plus every valid delta newer than the baseline watermark. */
    class Layered internal constructor(
        private val sources: List<MobixEntrySource>,
        val order: List<String>?,
        val position: Long,
    ) : MobixEntrySource {
        override val entryNames: Set<String> = sources.flatMapTo(LinkedHashSet()) { it.entryNames }

        override fun openEntry(name: String): InputStream? =
            sources.asReversed().firstOrNull { name in it.entryNames }?.openEntry(name)

        override fun rawEntry(name: String): MobixRawEntry? =
            sources.asReversed().firstOrNull { name in it.entryNames }?.rawEntry(name)

        override fun storedSizes(name: String): MobixStoredSize? =
            sources.asReversed().firstOrNull { name in it.entryNames }?.storedSizes(name)

        override fun close() {
            sources.asReversed().forEach { runCatching { it.close() } }
        }
    }

    private class DeltaRecord(file: File) : MobixEntrySource {
        private val zip = ZipFile(file)
        val order: List<String>
        override val entryNames: Set<String>

        init {
            try {
                val orderEntry = requireNotNull(zip.getEntry(ORDER_ENTRY)) { "delta record missing order" }
                order = DataInputStream(zip.getInputStream(orderEntry)).use { input ->
                    val count = input.readInt()
                    require(count in 0..MAX_ORDER_ENTRIES) { "delta order count out of range: $count" }
                    List(count) { input.readUTF() }
                }
                entryNames = zip.entries().asSequence()
                    .filter { it.name.startsWith(DATA_PREFIX) }
                    .map { decodeName(it.name.removePrefix(DATA_PREFIX)) }
                    .toSet()
                require(MobixFormat.MANIFEST_ENTRY in entryNames) { "delta record missing manifest" }
            } catch (failure: Throwable) {
                zip.close()
                throw failure
            }
        }

        override fun openEntry(name: String): InputStream? =
            zip.getEntry(encodeEntry(name))?.let(zip::getInputStream)

        override fun close() = zip.close()
    }

    /** Open [baseline] layered with all readable delta records newer than its watermark. */
    fun layered(): Layered {
        val sources = ArrayList<MobixEntrySource>()
        try {
            sources += MobixEntrySource.fromFile(baseline)
            var position = ZipCommentWatermark.read(baseline)
            var order: List<String>? = null
            for (file in records().filter { sequenceOf(it) > position }) {
                val record = runCatching { DeltaRecord(file) }.getOrNull() ?: break
                sources += record
                order = record.order
                position = sequenceOf(file)
            }
            return Layered(sources, order, position)
        } catch (failure: Throwable) {
            sources.forEach { runCatching { it.close() } }
            throw failure
        }
    }

    /**
     * Stage a delta record containing only entries in [plan] that differ from [source].
     * Returns `(tempFile, targetDeltaFile)` so the caller can publish via [AtomicPublish.commitStaged].
     */
    fun stageDelta(plan: MobixSavePlan, source: MobixEntrySource, sequence: Long): Pair<File, File> {
        val dirty = MobixIncrementalSave.dirtyEntries(plan.entries, MobixManifest.read(source), source)
        val target = File(baseline.parentFile, "${baseline.name}$DELTA_PREFIX${sequence.toString().padStart(20, '0')}$DELTA_SUFFIX")
        val temp = File.createTempFile("delta-", ".writing", baseline.parentFile)
        try {
            ZipOutputStream(temp.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry(ORDER_ENTRY))
                val data = DataOutputStream(zip)
                data.writeInt(plan.order.size)
                plan.order.forEach(data::writeUTF)
                zip.closeEntry()
                for ((name, payload) in dirty) {
                    zip.putNextEntry(ZipEntry(encodeEntry(name)))
                    payload.open().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            return temp to target
        } catch (failure: Throwable) {
            temp.delete()
            throw failure
        }
    }

    /** Convenience: stage and atomically commit one delta record. Returns the committed delta file. */
    fun appendDelta(
        plan: MobixSavePlan,
        source: MobixEntrySource,
        sequence: Long = nextSequence(),
    ): File {
        val (temp, target) = stageDelta(plan, source, sequence)
        try {
            AtomicPublish.commitStaged(temp, target)
            return target
        } finally {
            temp.delete()
        }
    }

    /**
     * Atomically consolidate all newer deltas into [baseline] using [mover], stamping the ZIP
     * comment watermark before removing superseded delta files.
     */
    fun compact(
        mover: ((from: File, to: File) -> Unit)? = null,
    ) {
        val position = ZipCommentWatermark.read(baseline)
        if (records().none { sequenceOf(it) > position }) {
            discardOld()
            return
        }
        val temp = File.createTempFile("compact-", ".writing", baseline.parentFile)
        try {
            layered().use { source ->
                val order = source.order ?: return
                temp.outputStream().use { out ->
                    MobixIncrementalSave.repack(source, MobixSavePlan(emptyList(), order), out)
                }
                mark(temp, source.position)
            }
            if (mover != null) {
                AtomicPublish.commitStaged(temp, baseline, backup = null, mover = mover)
            } else {
                AtomicPublish.commitStaged(temp, baseline)
            }
            discardOld()
        } finally {
            temp.delete()
        }
    }

    /** True when the delta log has reached 16 records or exceeds `max(1 MiB, baseline / 2)`. */
    fun shouldCompact(): Boolean {
        val all = records()
        if (all.isEmpty()) return false
        return all.size >= COMPACT_DELTA_COUNT ||
            all.sumOf { it.length() } > maxOf(COMPACT_MIN_BYTES, baseline.length() / 2L)
    }

    /** Remove delta records already absorbed into [baseline]'s watermark. */
    fun discardOld() {
        val position = if (baseline.isFile) ZipCommentWatermark.read(baseline) else Long.MAX_VALUE
        records().filter { sequenceOf(it) <= position }.forEach { it.delete() }
    }

    /** Remove every delta record belonging to [baseline]. */
    fun discardAll() {
        records().forEach { it.delete() }
    }

    companion object {
        const val COMPACT_DELTA_COUNT = 16
        const val COMPACT_MIN_BYTES = 1_048_576L
        private const val DELTA_PREFIX = ".delta-"
        private const val DELTA_SUFFIX = ".zip"
        private const val ORDER_ENTRY = "order"
        private const val DATA_PREFIX = "entries/"
        private const val MAX_ORDER_ENTRIES = 1_000_000

        private fun encodeEntry(name: String): String =
            DATA_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(name.toByteArray(Charsets.UTF_8))

        private fun decodeName(encoded: String): String =
            String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
    }
}
