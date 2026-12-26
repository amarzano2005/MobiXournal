package com.mobixournal.io

import android.net.Uri
import com.mobixournal.format.mobix.CanvasMode
import com.mobixournal.format.mobix.MobixCanvasFile
import com.mobixournal.format.mobix.MobixDocument
import com.mobixournal.format.mobix.MobixFormat
import com.mobixournal.format.mobix.MobixPagedReader
import com.mobixournal.format.model.Document
import java.io.File

/**
 * What this session knows about the `.mobix` files it opened — split out of [DocumentIo] because it is
 * a **record of opens**, not document I/O: what each document was read from, where its parts sit, how
 * shaped it is, and which page reader is still backing it.
 *
 * Everything here is keyed by the document's own id ([Document.documentId]), because that is what a
 * save of it carries back: a document the session no longer holds, or one that never was a `.mobix`,
 * simply has no entry, and the save falls back to writing the whole archive.
 *
 * The lifetime is a session's, and one sweep releases it: [prune] is called with the ids every open tab
 * and live canvas still carries ([DocumentIo.prunePagedOpens]), so a document being shown keeps its
 * reader — a paged document reads its pages *through* it — while one nothing points at is let go.
 */
internal class MobixOpenSessions {

    /** Where each open `.mobix` was read from, by document id (multiple opens may share an id). */
    private val sources = HashMap<String, MutableList<OpenMobix>>()

    /**
     * An open `.mobix`'s own bytes: the staged copy the session keeps, and the URI it came in through.
     * A save landing back on that URI repacks over these bytes instead of writing the archive again.
     */
    class OpenMobix(val staged: File, val uri: String?, val owned: Boolean = false)

    /**
     * The page readers of the `.mobix` documents opened page by page, by the document they back. A
     * document can be held by more than one surface at once, so this is a list.
     */
    private val readers = LinkedHashMap<String, MutableList<MobixPagedReader>>()

    /**
     * The canvas mode each open `.mobix` declares, by document id: what its next save must write back
     * ([canvasModeOf]). A chunked document saved as paginated is the rewrite `docs/mobix-format.md`
     * refuses a document over, and the mode is a fact of the opened *file* rather than of the page
     * model — which is why it is remembered here and not put on `Document`.
     */
    private val canvasModes = HashMap<String, CanvasMode>()

    /**
     * Where each open **chunked** document's parts sit, by document id, in manifest order: the source
     * manifest's own chunk coordinates. A chunk is named after them (`chunks/chunk_<cx>_<cy>.json`), so
     * a write that derived them from the page index would move every chunk of a 2D board to the first
     * column; keeping the grid is what lets an edited chunk be written back exactly where it was
     * ([chunkCoordsOf]).
     */
    private val chunkGrids = HashMap<String, List<Pair<Int, Int>>>()

    /**
     * The board geometry each open **chunked** document declares, by document id: `canvas.json` as the
     * file wrote it — the locked dimension, the tile size its chunk names were computed against, the
     * printed-sheet origin and whatever fields this build does not model.
     *
     * None of that is derivable from the page model, so a write that rebuilt it from the pages would
     * silently change a board's geometry (and drop the origin and the unknown fields with it). It rides
     * with [canvasModeOf] and is written back as it was read ([MobixDocument.of] `canvas`).
     */
    private val canvases = HashMap<String, MobixCanvasFile>()

    /** Record that [documentId] was read from [staged], through [uri] when the caller knows it. */
    @Synchronized
    fun remember(documentId: String, staged: File, uri: String?, owned: Boolean = false) {
        val list = sources.getOrPut(documentId) { mutableListOf() }
        val path = staged.absolutePath
        val existingIdx = list.indexOfFirst { it.staged.absolutePath == path }
        if (existingIdx >= 0) {
            val prev = list.removeAt(existingIdx)
            list.add(OpenMobix(staged, uri ?: prev.uri, prev.owned || owned))
        } else {
            list.add(OpenMobix(staged, uri, owned))
        }
    }

    /**
     * The **instances** documents were opened as, before any edit — weak, because they are the
     * caller's. Multiple simultaneously opened `.mobix` tabs each keep verbatim-snapshot eligibility.
     */
    private val openedInstances = ArrayList<java.lang.ref.WeakReference<Document>>()

    @Synchronized
    fun opened(document: Document) {
        openedInstances.removeAll { val ref = it.get(); ref == null || ref === document }
        openedInstances.add(java.lang.ref.WeakReference(document))
    }

    /** Whether [document] is still the very instance its file was opened as. */
    @Synchronized
    fun openedUnedited(document: Document): Boolean {
        openedInstances.removeAll { it.get() == null }
        return openedInstances.any { it.get() === document }
    }

    /** The staged copy [document] was read from, or null when this session does not hold one. */
    @Synchronized
    fun stagedOf(document: Document): File? =
        document.documentId?.let { sources[it] }?.asReversed()?.firstOrNull { it.staged.isFile }?.staged

    /**
     * Whether [file] is an open document's own archive — the staging copy the session keeps for it.
     *
     * A `.mobix` is read **through** its bytes after the open returns: a deferred recording payload
     * opens them, an independent reader indexes them, and a repack save copies entries out of them.
     * The caller that staged them may therefore not sweep the file while this session holds it.
     */
    @Synchronized
    fun retains(file: File): Boolean {
        val path = file.absolutePath
        return sources.values.any { list -> list.any { it.staged.absolutePath == path } }
    }

    /**
     * The archive a save of [document] to [target] repacks over, or null when there is none: a `.mobix`
     * written back to the very file it was opened from is the one case that can copy anything, so
     * anything else — a new document, a first save, a Save As — writes the whole archive.
     *
     * Keyed by the *incoming* document's id: a document that never was a `.mobix` has none, and one
     * that [MobixDocument.of] was about to mint has no source either. The target has to match the URI
     * the document came in through **as a string**, because that is what a session remembers it as and
     * what SAF hands back for the same file.
     */
    @Synchronized
    fun sourceFor(document: Document, target: Uri?): OpenMobix? {
        val targetStr = target?.toString() ?: return null
        return document.documentId?.let { sources[it] }
            ?.asReversed()
            ?.firstOrNull { it.staged.isFile && it.uri != null && it.uri == targetStr }
    }

    /** Keep [reader] alive for as long as the session holds [documentId] — it is what its pages read. */
    @Synchronized
    fun keep(documentId: String, reader: MobixPagedReader) {
        readers.getOrPut(documentId) { mutableListOf() } += reader
    }

    /**
     * Remember how [mobixDoc] was shaped, under its own id: its canvas mode, and the grid a chunked
     * document's parts sit at.
     *
     * Both are read from what the open already has — the manifest's mode, and the chunk coordinates its
     * entry **names** carry, which is why this costs no page read on a two-hundred-page notebook. A
     * chunk entry whose name cannot be parsed leaves the whole grid unrecorded rather than a partial one
     * being trusted: a wrong grid moves content, and the derived strip the writer falls back to at least
     * keeps every part readable.
     */
    @Synchronized
    fun shape(mobixDoc: MobixDocument) {
        val id = mobixDoc.manifest.documentId
        canvasModes[id] = mobixDoc.manifest.canvasMode
        if (mobixDoc.manifest.canvasMode == CanvasMode.PAGINATED) return
        canvases[id] = mobixDoc.canvas
        val chunks = mobixDoc.manifest.chunks
        val grid = chunks.mapNotNull { MobixFormat.parseChunkEntry(it.entry) }
        if (grid.size == chunks.size) chunkGrids[id] = grid
    }

    /**
     * The canvas mode a write of [document] must claim: the one the file it was opened from declares,
     * or null for a document this session never opened. Writing a chunked document as paginated is the
     * rewrite `docs/mobix-format.md` refuses a document to avoid, so a file the session *did* open wins.
     */
    @Synchronized
    fun canvasModeOf(document: Document): CanvasMode? =
        document.documentId?.let { canvasModes[it] }

    /**
     * Where [document]'s parts sit on a chunked canvas, when this session opened it: the source
     * manifest's own coordinates, or null for a document with no board behind it (the writer then lays
     * its parts out as the mode's strip, `MobixDocument.of`).
     */
    @Synchronized
    fun chunkCoordsOf(document: Document): List<Pair<Int, Int>>? =
        document.documentId?.let { chunkGrids[it] }

    /**
     * The board geometry [document] was opened with, or null for a document with no board behind it — a
     * `.xopp`, a new document, or one opened before this session remembered it.
     */
    @Synchronized
    fun canvasOf(document: Document): MobixCanvasFile? =
        document.documentId?.let { canvases[it] }

    /**
     * Close the page readers behind documents the session no longer holds. Called with the ids every
     * open tab and live canvas still carries, so a document being shown, mirrored or kept in the
     * background keeps its reader and only the ones nothing points at are released.
     */
    @Synchronized
    fun prune(liveDocumentIds: Collection<String?>): Set<String> {
        val live = liveDocumentIds.filterNotNull().toSet()
        for (id in readers.keys.filterNot { it in live }) {
            readers.remove(id)?.forEach { reader -> runCatching { reader.close() } }
        }
        // An open `.mobix`'s own bytes are the session's staged copy: a deferred recording payload and
        // a repack save both read it after the open returned, so it is released with the document only
        // when no other surviving document entry still references the same path.
        val removed = mutableListOf<OpenMobix>()
        for (id in sources.keys.filterNot { it in live }) {
            sources.remove(id)?.let { removed.addAll(it) }
        }
        val stillRetainedPaths = sources.values
            .flatMap { list -> list.map { it.staged.absolutePath } }
            .toSet()
        val releasedPaths = LinkedHashSet<String>()
        for (gone in removed) {
            val path = gone.staged.absolutePath
            if (path !in stillRetainedPaths) {
                releasedPaths.add(path)
                if (gone.owned) runCatching { gone.staged.delete() }
            }
        }
        // The mode and the chunk grid are per-document facts of an open, so they are let go with it:
        // an id the session no longer holds cannot be saved again ([canvasModeOf]).
        for (id in canvasModes.keys.filterNot { it in live }) {
            canvasModes.remove(id)
            chunkGrids.remove(id)
            canvases.remove(id)
        }
        return releasedPaths
    }
}
