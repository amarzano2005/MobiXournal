package com.mobixournal.panes

import android.os.Handler
import android.os.Looper
import com.mobixournal.format.model.Document
import com.mobixournal.render.EditHistory
import com.mobixournal.render.setBackgroundResolver
import com.mobixournal.tabs.OpenTab

/**
 * Keeps the several views of one document in step.
 *
 * The same document may be open in both split panes (long-press a tab → "Mirror on other view"), and
 * the two are *views*, not copies: each pane keeps its own scroll, zoom and page, but there is one
 * document behind them, so a stroke drawn on one side appears on the other at once.
 *
 * Tabs say which views belong together through [OpenTab.docKey]. Pending edits are keyed by `docKey`
 * so edits to two distinct mirrored documents before the next flush never overwrite each other, and
 * `docKey` is retained even if `source.tabs.active` changes before [flush] runs.
 */
class MirrorSync(
    private val panes: List<EditorPane>,
    /** The one undo history per document, shared by every view (and window) of it. */
    private val sessions: DocumentSessions = DocumentSessions.shared,
    /** How a coalesced flush is scheduled; injectable so tests can run it inline. */
    private val post: (Runnable) -> Unit = { Handler(Looper.getMainLooper()).post(it) },
) {

    private data class PendingMirror(val source: EditorPane, val doc: Document)

    private val pending = LinkedHashMap<String, PendingMirror>()
    private var scheduled = false

    /**
     * Note [doc] — the result of an edit made in [source] — as the state the other views of that
     * document should catch up to. A no-op when nothing else is looking at it.
     */
    internal fun propagate(source: EditorPane, doc: Document) {
        val active = source.tabs.active ?: return
        val key = active.docKey
        if (panes.none { p -> p.tabs.tabs.any { it.docKey == key && it.id != active.id } }) return
        pending[key] = PendingMirror(source, doc)
        if (scheduled) return
        scheduled = true
        post { flush() }
    }

    /**
     * Fan all pending edits out now: into every tab record holding each document key, and onto the
     * canvas of any other pane showing one. Marks mirrored tabs dirty so saving/switching preserves it.
     */
    internal fun flush() {
        scheduled = false
        if (pending.isEmpty()) return
        val batch = pending.entries.map { it.key to it.value }
        pending.clear()
        for ((key, entry) in batch) {
            val source = entry.source
            val doc = entry.doc
            val history = sessions.history(key) { source.surface?.history ?: EditHistory() }
            val images = source.surface?.imageSources()?.toMap().orEmpty()
            val backgrounds = source.surface?.backgroundResolver
            for (p in panes) {
                p.tabs.updateMatching({ it.docKey == key }) {
                    it.copy(
                        document = doc,
                        hydrated = true,
                        images = images,
                        backgrounds = backgrounds,
                        unsavedEdits = true,
                    )
                }
                if (p === source) continue
                if (p.tabs.active?.docKey == key) {
                    p.surface?.setImageSources(images)
                    p.surface?.setBackgroundResolver(backgrounds)
                    p.surface?.applyMirroredDocument(doc, history)
                }
            }
        }
    }

    /**
     * Propagate identity-only `.mobix` adoption to tabs and mirrored canvases still showing [snapshot],
     * without clobbering newer edits, bumping `edits`, or aborting any active gesture.
     */
    internal fun adoptIdentity(
        source: EditorPane,
        snapshot: Document,
        identified: Document,
        docKey: String? = source.tabs.active?.docKey,
    ) {
        if (identified === snapshot) return
        val key = docKey ?: return
        val queued = pending[key]
        if (queued != null && queued.doc === snapshot) {
            pending[key] = queued.copy(doc = identified)
        }
        for (p in panes) {
            p.tabs.updateMatching({ it.docKey == key && it.document === snapshot }) {
                it.copy(document = identified)
            }
            if (p === source || p.tabs.active?.docKey != key) continue
            val other = p.surface ?: continue
            if (other.toDocument() === snapshot && !other.isLiveGestureActive && !other.session.open) {
                other.adoptIdentity(identified)
            }
        }
    }
}
