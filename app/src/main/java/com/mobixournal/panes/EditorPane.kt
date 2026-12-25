package com.mobixournal.panes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.format.SaveFormat
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.tabs.SnapshotSources
import com.mobixournal.tabs.TabSessions
import com.mobixournal.tabs.TabStore

/**
 * One editing pane: a canvas plus the set of documents open in it.
 *
 * In split view the editor shows **two** of these side by side, and each one keeps its own tab
 * session, its own canvas (hence its own scroll/zoom and undo history) and its own sticky save
 * format. Whichever pane the user last touched is the *active* one; every menu and toolbar action
 * in [com.mobixournal.MainActivity] is routed to it, which is what lets the rest of the app carry
 * on being written against "the" document.
 *
 * Panes are persisted independently — each has its own [TabStore] directory — so a split session
 * comes back the way it was left.
 */
class EditorPane(
    /** Where this pane's open tabs (unsaved edits included) are cached across restarts. */
    val store: TabStore,
    /**
     * What the live canvas can hand a snapshot for the document on it ([SnapshotSources]) — the app
     * wires this because the answer comes from two layers this pane does not know: the document I/O
     * that owns a chunked document's shape, and the canvas that holds the imported sources.
     */
    private val sourcesOf: (DrawingSurfaceView) -> SnapshotSources = { SnapshotSources() },
    private val onWriteStart: () -> AutoCloseable? = { null },
) {
    /** The live canvas, once Compose has created it. Null before the first composition. */
    var surface: DrawingSurfaceView? = null

    /** The documents open in this pane and which one is showing. */
    val tabs = TabSessions()

    /**
     * True while this pane is **offering** the session the last run left in [store] instead of holding
     * it: the entry screen says what was open and lets the reader take it back.
     *
     * It is what keeps the empty pane from answering for the reader — [persist] writes nothing until
     * the offer is taken or dropped, so the session index and the snapshots it names survive the pane
     * that is offering them (an empty write would sweep every snapshot away).
     *
     * **Snapshot state**, because the entry screen reads it while composing: as a plain `var` the answer
     * Compose saw was the launch one, so the cards of an offer that had already been answered stayed on
     * the screen — with their documents hidden from the recents they were claiming — until something else
     * happened to recompose the screen.
     */
    var holdsPreviousSession: Boolean by mutableStateOf(false)

    /**
     * The sticky save format for this pane. "Save As" sets it; every later plain Save reuses it.
     * Opening a document adopts the format it was stored in.
     */
    var saveFormat: SaveFormat = SaveFormat.ORIGINAL

    /** The file name last chosen in the Save As dialog for this pane; reused by plain Save. */
    var pendingSaveName: String = "document.xopp"

    /**
     * Write this pane's session out — called on every tab change and on the way to the background.
     *
     * The session is read here, on the caller's (main) thread, so it is a consistent snapshot; the
     * writing itself is gzip XML per open document, far too slow for the main thread, so it is queued
     * onto [writer]. A serial latest-only queue retains one active write and one replaceable request,
     * so obsolete pending sessions do not accumulate behind a slow encode.
     */
    fun persist() {
        // An unclaimed previous session is not overwritten by the empty pane that is offering it.
        if (tabs.isEmpty && holdsPreviousSession) return
        if (!tabs.isEmpty) holdsPreviousSession = false
        val session = tabs.session()
        // The app's stores hold this document's sources only while it is on the canvas, so they are read
        // here, with the session: a `.mobix` snapshot has to carry a picture or a recording that was
        // imported this session ([SnapshotSources]), and this is the moment it can be asked.
        val sources = liveSources().let { it.copy(images = it.images.toMap()) }
        writes.submit(session to sources)
    }

    /** What the canvas can supply for the active tab's document — nothing before it exists. */
    private fun liveSources(): SnapshotSources = surface?.let(sourcesOf) ?: SnapshotSources()

    /**
     * Block until the queued session writes have finished — used when the app is going away and the
     * snapshot has to be on disk before the process can be killed.
     */
    fun awaitPersist(timeoutMs: Long) {
        runCatching { writes.awaitLatest(timeoutMs) }
    }

    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val writes = com.mobixournal.concurrent.LatestWriteQueue<Pair<com.mobixournal.tabs.TabSession, SnapshotSources>>(writer, onWriteStart) {
        (session, sources) -> store.save(session, sources)
    }
}
