package com.mobixournal.desktop.io

import com.mobixournal.format.mobix.*
import java.io.File

/** Desktop wrapper delegating delta recovery WAL operations to shared [MobixSessionJournal]. */
internal class DesktopRecoveryJournal(baseline: File) {
    private val journal = MobixSessionJournal(baseline)

    fun nextSequence(): Long = journal.nextSequence()
    fun mark(file: File, sequence: Long) = journal.mark(file, sequence)
    fun layered(): MobixEntrySource = journal.layered()

    fun stage(request: DesktopRecovery.Request, sequence: Long): Pair<File, File>? = layered().use { source ->
        val previous = MobixManifest.read(source)
        if (previous == null || previous.documentId != request.model.documentId || previous.canvasMode != request.shape.mode) {
            null
        } else {
            val reuse = MobixPageReuse.of(request.model.pages, source, request.shape.mode, previous)
            val carried = source.entryNames.filter { it.startsWith("assets/") }.associateWith { name ->
                MobixPayload.ofSource({ source.openEntry(name) })
            }
            val now = System.currentTimeMillis()
            val model = MobixDocument.of(
                request.model,
                DesktopSaves.APP_VERSION,
                now,
                canvasMode = request.shape.mode,
                reuse = reuse,
                payloads = carried,
                chunkCoords = request.shape.chunkCoords,
                canvas = request.shape.canvas,
                previousManifest = previous,
            )
            val plan = model.encode(
                now,
                backgroundPayloadsOf(request.document.pdfSource(), emptyMap()),
                { request.audio.file(it)?.let(MobixPayload::of) },
                reuse,
            )
            stage(plan, source, sequence)
        }
    }

    fun stage(plan: MobixSavePlan, source: MobixEntrySource, sequence: Long): Pair<File, File> =
        journal.stageDelta(plan, source, sequence)

    /** Baseline publication precedes cleanup. Its ZIP comment watermark makes replay idempotent. */
    fun compact() = journal.compact { from, to -> DesktopSaves.replace(from, to) }

    fun shouldCompact(): Boolean = journal.shouldCompact()
    fun discardOld() = journal.discardOld()
    fun discardAll() = journal.discardAll()
}
