package com.mobixournal

import android.graphics.Bitmap
import android.net.Uri
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Background
import com.mobixournal.panes.DocumentSessions
import com.mobixournal.panes.EditorPane
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.PageThumbnail
import com.mobixournal.render.PdfPageCache
import com.mobixournal.render.blankDocument
import com.mobixournal.render.capturePane0StandIn
import com.mobixournal.render.captureStandInBitmap
import com.mobixournal.render.clearSelection
import com.mobixournal.render.pdfSourceFor
import com.mobixournal.render.restoreViewport
import com.mobixournal.render.setBackgroundResolver
import com.mobixournal.tabs.DocColors
import com.mobixournal.tabs.OpenTab
import com.mobixournal.tabs.TabStore
import com.mobixournal.tabs.retargetUntitledFormat
import com.mobixournal.ui.AppSettings
import com.mobixournal.ui.SplitStandInBus
import com.mobixournal.ui.SplitStandInState
import com.mobixournal.ui.TabsUiState
import java.io.File

// --- tabs: several documents open at once, restored on the next launch ----------------------
//
// [MainActivity]'s tab/session half, kept out of the activity file itself.
//
// A pane has exactly one canvas, so a tab switch is a swap: snapshot the outgoing document out of
// the surface ([snapshotActiveTab]), then load the incoming one into it ([showTab]). Everything a
// tab needs to come back — its document, source URI, save format, background PDF and page — lives
// in its [OpenTab] record, which is also what [TabStore] writes to disk.
//
// Every function here takes the [EditorPane] it applies to, defaulting to the pane in focus, so
// split view is just "the same thing, twice" — each pane keeps its own session and its own file.
//
// Undo history belongs to the **document**, not the surface: the stack a tab recorded into is handed
// back to the canvas when the tab comes back (`DocumentSessions`, keyed by [OpenTab.docKey]), so a tab
// switch costs no step — and a mirrored view or the split's other pane is undoing the same document.

/** A pane's tab strip view of its session, re-read whenever [MainActivity.tabsTick] changes. */
internal fun MainActivity.tabsUiState(p: EditorPane): TabsUiState {
    tabsTick.value // read so Compose re-invokes this when the session changes
    val dots = DocColors.assign(panes.flatMap { pane -> pane.tabs.tabs.map(OpenTab::docKey) })
    val index = panes.indexOf(p)
    return TabsUiState(
        titles = p.tabs.tabs.map { it.title },
        formats = p.tabs.tabs.map { it.format },
        unsaved = p.tabs.tabs.map { it.unsavedEdits },
        canSave = p.tabs.active?.let { !it.isReadOnly && (it.uri == null || it.unsavedEdits) } == true,
        dotColors = p.tabs.tabs.map { dots[it.docKey] },
        activeIndex = p.tabs.activeIndex,
        activeTabId = p.tabs.active?.id,
        // Split view shows one strip lane per pane, so a strip has to know whose it is: the badge
        // names the pane, and the focused one wears the accent (see `TabsUiState`).
        paneIndex = index.coerceAtLeast(0),
        paneCount = if (splitView.value) panes.size else 1,
        focused = activePane.value == index,
        onFocus = { if (index >= 0) activePane.value = index },
        onSelect = { selectTab(it, p) },
        onClose = { closeTab(it, p) },
        onNew = { newTab(p) },
        onMove = { sendTabToOtherPane(it, p, keepHere = false) },
        onMirror = { sendTabToOtherPane(it, p, keepHere = true) },
        onReorder = { from, to -> reorderTab(from, to, p) },
        // The showing tab's live edits are only in the canvas until it is snapshotted, so the
        // overview would otherwise preview a stale page for the tab you are looking at.
        onOverview = { snapshotActiveTab(p) },
        preview = { index, widthPx, onReady -> previewTabPage(p, index, widthPx, onReady) },
    )
}

/**
 * Hand [from]'s tab at [index] to the other pane — the long-press actions on a tab.
 *
 * With [keepHere] false this is a *move*: the tab leaves this pane (which falls back to a blank
 * document if it was the last one) and opens in the other. With [keepHere] true it is a *mirror*:
 * a second **view** of the same document opens in the other pane. The two views share one
 * document — the new tab keeps the original's [OpenTab.docKey], so `MirrorSync` pushes every edit
 * from either side straight into the other — while keeping their own scroll, zoom and page, and
 * both write back to the same file. Split view is opened if it was closed, since otherwise there
 * is nowhere to put it.
 */
internal fun MainActivity.sendTabToOtherPane(index: Int, from: EditorPane, keepHere: Boolean) {
    val other = panes.firstOrNull { it !== from } ?: return
    snapshotActiveTab(from)
    val source = from.tabs.tabs.getOrNull(index) ?: return
    hydrate(other)
    val newId = TabStore.newId()
    // A tab still waiting to be parsed is handed over as a *file*: its snapshot is copied under
    // the copy's new id, so the other pane can hydrate it itself rather than us parsing a whole
    // document inside this long-press.
    if (!source.hydrated) other.store.adopt(from.store, source.id, newId)
    other.tabs.open(source.copy(id = newId))
    if (!keepHere) {
        val showing = from.tabs.active?.id
        from.tabs.close(index)
        if (from.tabs.isEmpty) from.tabs.open(blankTab(from))
        from.tabs.active?.takeIf { it.id != showing }?.let { show(it, from) }
        // The document just moved: hand the tools to the pane it landed in, so the next stroke edits
        // the tab the user chose to move rather than the one left behind.
        activePane.value = panes.indexOf(other).coerceAtLeast(0)
    }
    // Only paints now if that pane already has a canvas; otherwise [restoreTabs] shows it when
    // split view builds one.
    other.tabs.active?.let { show(it, other) }
    if (!splitView.value) {
        val landingPage = source.document.pages.getOrNull(source.page)
            ?: source.document.pages.firstOrNull()
        if (SplitStandInBus.pane0 == null) {
            SplitStandInBus.pane0 = panes.firstOrNull()?.surface?.capturePane0StandIn(minScale = 0.45f, maxWidthPx = 720)
        }
        SplitStandInBus.pane1Ready = false
        SplitStandInBus.state = SplitStandInState(page = landingPage, snapshot = null, tabId = newId)
    }
    splitView.value = true
    entryRecents.rememberSplitLeft(panes.firstOrNull()?.tabs?.active?.id)
    from.persist()
    other.persist()
    tabsTick.value++
}

/** Load a pane's stored session into its manager without touching a canvas, if it has none yet. */
internal fun MainActivity.hydrate(p: EditorPane) {
    if (!p.tabs.isEmpty) return
    val session = p.store.load() ?: return
    session.tabs.forEach(p.tabs::open)
    p.tabs.select(session.activeIndex)
}

/** Copy the live canvas back into the showing tab's record, so switching away doesn't lose it. */
internal fun MainActivity.snapshotActiveTab(p: EditorPane = pane) {
    // A mirrored edit may still be waiting on its coalesced pass; apply it first so the records this
    // is about to read (and the other pane's canvas) are current.
    mirrors.flush()
    val view = p.surface ?: return
    // A tab still being parsed *or fetched* in the background hasn't reached the canvas yet, so what
    // is on it belongs to the tab before it — copying that in would overwrite the pending document
    // (and, for a slow remote/cloud open, persist an empty page over a good snapshot).
    if (p.tabs.active?.hydrated == false || p.tabs.active?.opening == true) return
    p.tabs.updateActive {
        it.copy(
            document = view.toDocument(),
            format = p.saveFormat,
            // The canvas is the truth about unsaved work: a tab is dirty when what is on it is not the
            // reading its file was last written at. Kept as an `or` so a tab that was already unsaved stays
            // unsaved even after it has been switched away from and back (the reload resets [savedAt]).
            unsavedEdits = it.unsavedEdits || view.edits != it.savedAt,
            embedPdf = view.embedPdf,
            pdfPath = view.pdfSourceFile()?.absolutePath,
            // The resolver a paged `.mobix` reads its backgrounds through, captured like the PDF
            // path: the tab has to be able to hand the next canvas the same one.
            backgrounds = view.backgroundResolver,
            images = view.imageSources().toMap(),
            page = view.visiblePageIndex(),
            scrollX = view.scrollX,
            scrollY = view.scrollY,
            zoom = view.zoom,
        )
    }
}

/**
 * The canvas has just recorded an edit: this pane's showing tab is no longer what its file holds.
 *
 * The window flips the same flag on the same event, so the dot is there at the **first** stroke rather than
 * at the next snapshot. The tab's own record is what makes the answer survive a tab switch (a tab hidden in
 * the strip has no canvas to ask); `tabsTick` is what makes the strip draw it now.
 */
internal fun MainActivity.markShowingTabEdited(p: EditorPane) {
    val tab = p.tabs.active ?: return
    // An edit is also what starts the auto-save watch: a document cannot need writing before one.
    AutoSaveWatch.start(this)
    if (tab.unsavedEdits) return
    p.tabs.updateMatching({ it.id == tab.id }) { it.copy(unsavedEdits = true) }
    tabsTick.value++
}

/**
 * Put [p]'s showing tab on its canvas, parsing its snapshot first if it is still a lazy
 * placeholder from the session index ([TabStore.load]).
 *
 * The parse is gzip + XML over a whole document, far too slow for the main thread, so an
 * unhydrated tab is read on a worker and handed to [showTab] when it lands — the canvas keeps
 * whatever it was showing for those few frames instead of freezing. A tab whose selection has
 * moved on by then is dropped: only the still-showing tab is painted.
 */
internal fun MainActivity.show(tab: OpenTab, p: EditorPane = pane, then: () -> Unit = {}) {
    if (tab.hydrated) {
        showTab(tab, p)
        then()
        return
    }
    val lease = pruneGate.acquire()
    try {
        Thread {
            val full = runCatching { p.store.hydrate(tab) }.getOrNull()
            runOnUiThread {
                try {
                    if (full == null || p.tabs.active?.id != full.id) {
                        if (full != null) pruneGate.deferPrune()
                        then()
                        return@runOnUiThread
                    }
                    if (!full.hydrated) {
                        // The snapshot exists but couldn't be parsed. Say so and leave it on disk untouched —
                        // the tab stays unhydrated so no later persist can overwrite it with a blank page.
                        toast(getString(R.string.restore_failed, tab.title))
                        then()
                        return@runOnUiThread
                    }
                    p.tabs.updateActive { if (it.id == full.id) full else it }
                    showTab(full, p)
                    tabsTick.value++
                    then()
                } finally {
                    lease.close()
                }
            }
        }.start()
    } catch (failure: Throwable) {
        lease.close()
        throw failure
    }
}

/** Load [tab] onto [p]'s canvas: its document, background PDF, save format and page. */
internal fun MainActivity.showTab(tab: OpenTab, p: EditorPane = pane) {
    audioWork.cancelPlayback()
    val view = p.surface ?: return
    if (audio.isPlaying || audio.nowPlaying != null) {
        audio.stopPlayback()
        karaokeDriver?.stop()
    }
    lastAudioRef = null
    miniPlayerVisible.value = false
    audioTick.value++
    p.saveFormat = tab.format
    p.pendingSaveName = tab.title
    val pdf = tab.pdfPath?.let(::File)?.takeIf(File::exists)
    view.isReadOnly = tab.isReadOnly
    view.embedPdf = tab.embedPdf
    // Backgrounds first: a paged `.mobix` resolves its PDF when a page names it, so the file the
    // tab recorded may be null while the resolver can still answer.
    view.setImageSources(tab.images)
    view.setBackgroundResolver(tab.backgrounds)
    view.setPdfSource(pdf?.let(PdfPageCache::shared))
    view.clearPdfAnalysis() // cleared until extraction below finishes
    // **The tab brings its own undo stack.** The canvas used to start every load with a clean history, so
    // switching tabs cost every step taken so far; the stack belongs to the *document* (`DocumentSessions`,
    // the same instance the split's two views share), so handing it back is what makes a tab switch free.
    view.load(tab.document, DocumentSessions.shared.history(tab.docKey))
    // A fresh history on the canvas: this is the reading a save compares against, so a document that was
    // clean when it was switched away from stays clean, and one that was not keeps its stored flag.
    p.tabs.updateMatching({ it.id == tab.id }) { it.copy(savedAt = view.edits) }
    view.restoreViewport(tab.scrollX, tab.scrollY, tab.zoom, fallbackPage = tab.page)
    if (pdf != null) analyzePdfInBackground(pdf, view) else resolveInitialMobixPdf(view)
}

/** Connect [DrawingSurfaceView] PDF toast and async `.mobix` resolution analysis callbacks. */
internal fun MainActivity.attachPdfCallbacks(view: DrawingSurfaceView) {
    view.pdfTextState.onToast = { message -> toast(message) }
    view.pdfTextState.onResolvedPdfFile = { file -> analyzePdfInBackground(file, view) }
}

/** Kick off non-blocking PDF resolution + background text/outline extraction for a `.mobix` PDF page. */
internal fun MainActivity.resolveInitialMobixPdf(view: DrawingSurfaceView?) {
    if (view == null || view.pdfSource != null || view.backgroundResolver == null) return
    val doc = view.toDocument()
    val startIndex = view.currentPageIndex().coerceIn(0, (doc.pages.size - 1).coerceAtLeast(0))
    val pdfBg = (doc.pages.getOrNull(startIndex)?.background as? Background.Pdf)
        ?: doc.pages.firstNotNullOfOrNull { it.background as? Background.Pdf }
        ?: return
    view.pdfSourceFor(pdfBg)
}

/**
 * The single worker every preview is queued on: the tab overview's ([previewTabPage]) and the entry
 * screen's cards ([RememberRecentNotebook]). It lives here because rasterising a page is the work it
 * runs.
 */
internal val MainActivity.previewWorker: java.util.concurrent.ExecutorService by lazy {
    java.util.concurrent.Executors.newSingleThreadExecutor()
}

/**
 * Rasterise the page tab [index] of [p] is showing, for the tab overview grid, and hand it back on
 * the main thread.
 *
 * Both halves run off the main thread: a tab still waiting to be parsed ([OpenTab.hydrated] false)
 * costs a whole gzip + XML read, and even a parsed one can be a document of many thousand strokes,
 * neither of which belongs in the tap that opened the grid. Hydrating here deliberately does *not*
 * write the parsed tab back into the session — looking at the overview shouldn't undo the lazy
 * restore that keeps a cold start off the ANR watchdog.
 *
 * The whole grid's previews share **one** worker ([MainActivity.previewWorker]) so only a single
 * document is ever parsed at a time. Fanning a thread out per tab instead put every open document
 * in memory at once, which is an out-of-memory kill on a session of large files.
 */
internal fun MainActivity.previewTabPage(
    p: EditorPane,
    index: Int,
    widthPx: Int,
    onReady: (Bitmap?) -> Unit,
) {
    val tab = p.tabs.tabs.getOrNull(index) ?: return onReady(null)
    val lease = pruneGate.acquire()
    try {
        previewWorker.execute {
            try {
                val full = if (tab.hydrated) tab else runCatching { p.store.hydrate(tab) }.getOrNull()
                if (!tab.hydrated && full != null) pruneGate.deferPrune()
                val page = full?.document?.pages?.getOrNull(full.page)
                val bitmap = page?.let { runCatching { PageThumbnail.render(it, widthPx) }.getOrNull() }
                runOnUiThread { onReady(bitmap) }
            } finally {
                lease.close()
            }
        }
    } catch (failure: Throwable) {
        lease.close()
        throw failure
    }
}

/** Switch [p] to the tab at [index], snapshotting the one being left. */
internal fun MainActivity.selectTab(index: Int, p: EditorPane = pane) {
    audioWork.cancelPlayback()
    // A chip is a statement about *its* pane: selecting one from a lane the tools aren't on has to
    // hand them over too, or the toolbar would keep editing the other half.
    activePane.value = panes.indexOf(p).coerceAtLeast(0)
    snapshotActiveTab(p)
    if (audio.isPlaying || audio.nowPlaying != null) {
        audio.stopPlayback()
        karaokeDriver?.stop()
    }
    lastAudioRef = null
    miniPlayerVisible.value = false
    audioTick.value++
    if (!p.tabs.select(index)) return
    p.tabs.active?.let { show(it, p) }
    tabsTick.value++
    p.persist()
}

/**
 * Reorder [p]'s strip: the tab at [from] moves to [to] — the drag gesture on a tab. No document
 * is loaded or unloaded, so the canvas is left alone; only the strip order and the saved session
 * change.
 */
internal fun MainActivity.reorderTab(from: Int, to: Int, p: EditorPane = pane) {
    if (!p.tabs.move(from, to)) return
    tabsTick.value++
    p.persist()
}

/**
 * Close [p]'s tab at [index]. The canvas is only reloaded when the *showing* tab actually changed.
 *
 * Closing the **last** tab of a pane is two different situations. In split view the half is never left
 * empty: the reader is working on two documents, so the last tab closes into a clean sheet in that half
 * rather than into the entry screen, which would take the workspace away from a tap that only meant "done
 * with this one". In single-pane mode it leaves the pane empty on purpose — that is what makes "nothing
 * open" a state the app can be in, and what the entry screen is for.
 */
internal fun MainActivity.closeTab(index: Int, p: EditorPane = pane) {
    audioWork.cancelPlayback()
    // Closing a tab in a lane focuses that pane: what takes its place (or the fallback blank page)
    // is now what the chrome will act on, so it must be the pane in focus.
    activePane.value = panes.indexOf(p).coerceAtLeast(0)
    snapshotActiveTab(p)
    if (audio.isPlaying || audio.nowPlaying != null) {
        audio.stopPlayback()
        karaokeDriver?.stop()
    }
    lastAudioRef = null
    miniPlayerVisible.value = false
    audioTick.value++
    // Closing the tab whose take is running finishes that take: a recording outliving the document whose
    // strokes it stamps has no tab to belong to (`docs/audio.md`).
    if (p.tabs.tabs.getOrNull(index)?.id == recordingTabId) stopRecordingTake()
    val showing = p.tabs.active?.id
    val closed = p.tabs.close(index) ?: return
    audio.folderPromptGate.clearTab(closed.id)
    p.store.forgetAdopted(closed.id)
    // A half of a split closes into a sheet of its own (see this function's note).
    if (splitView.value && p.tabs.isEmpty) p.tabs.open(blankTab(p))
    if (p.tabs.isEmpty) {
        p.surface?.clearSelection()
    }
    // A document's stack outlives a tab switch, so it goes only when the **last** view of it closes — asked of
    // every pane, because the other half of a split may still be showing the same document.
    DocumentSessions.shared.retain(panes.flatMap { pane -> pane.tabs.tabs.map { it.docKey } }.toSet())
    p.tabs.active?.takeIf { it.id != showing }?.let { show(it, p) }
    tabsTick.value++
    if (!splitView.value && p.tabs.isEmpty) {
        window.decorView.postDelayed({ p.persist(); prunePdfCache() }, 380L)
    } else {
        p.persist()
        prunePdfCache() // the closed tab's background PDF is now unreferenced
    }
}

/** Open a fresh blank document in a new tab of [p] and switch to it. */
internal fun MainActivity.newTab(p: EditorPane = pane, deferPersist: Boolean = false) {
    // The "+" belongs to a lane, so the new document opens — and the tools land — in that pane.
    activePane.value = panes.indexOf(p).coerceAtLeast(0)
    snapshotActiveTab(p)
    p.tabs.open(blankTab(p))
    p.tabs.active?.let { show(it, p) }
    tabsTick.value++
    if (deferPersist) {
        window.decorView.postDelayed({ p.persist() }, 380L)
    } else {
        p.persist()
    }
}

/**
 * A fresh blank document in the format **new documents are born in** — the choice made in Settings →
 * App & data ([newDocumentFormat], pushed down by [applyNewDocumentFormat]).
 *
 * It is set on the tab rather than left to the pane's default because the tab's value *is* the sticky
 * one ([OpenTab.format], restored with the tab): a new document started as `.mobix` stays one, and one
 * started as `.xopp` is what plain Save offers to write.
 *
 * The document itself is one blank page of the default paper.
 */
internal fun MainActivity.blankTab(p: EditorPane = pane): OpenTab =
    OpenTab(
        TabStore.newId(),
        MainActivity.UNTITLED,
        blankDocument(),
        format = newDocumentFormat,
        // Nothing has been written yet: the strip earns its dot from the first moment, as the window's new
        // tab does.
        unsavedEdits = true,
    )

/**
 * Put [p]'s showing tab on a canvas that has just been built — a surface rebuilt within this activity
 * (split view toggled, the layout changed). A pane with no tabs keeps them empty: the window is the
 * entry screen, and the last run's session is *offered* there (`EntryRecents`) rather than restored
 * here — reopening it behind the reader's back is what makes that offer unreachable.
 */
internal fun MainActivity.restoreTabs(p: EditorPane, then: () -> Unit = {}) {
    // A pane that already has a session is being handed a *replacement* canvas (split view was
    // switched off and on again): put its showing document straight back onto the new surface.
    if (!p.tabs.isEmpty) {
        p.tabs.active?.let { show(it, p, then) } ?: then()
        return
    }
    then()
}

/** Write the focused pane's session out, on every tab change and on the way to the background. */
internal fun MainActivity.persistTabs() {
    mirrors.flush() // don't write a session that predates a pending mirrored edit
    pane.persist()
    prunePdfCache()
}

/**
 * Drop the background PDFs no open tab refers to any more. Each open allocates its own file
 * (`PdfStore`), so without this sweep the folders would grow with every document opened.
 *
 * The live surfaces are counted alongside the tab records: a document whose PDF was just
 * imported has not been snapshotted back into its tab yet, and deleting the file out from under
 * the canvas is precisely the bug this store exists to prevent.
 */
internal fun MainActivity.prunePdfCache() {
    if (backgroundWorkCount > 0 || !pruneGate.isIdle) {
        pruneGate.deferPrune()
        return
    }
    pruneGate.clearPending()
    val live = panes.flatMap { p ->
        p.tabs.tabs.map(OpenTab::pdfPath) + listOf(p.surface?.pdfSourceFile()?.absolutePath)
    }
    // The documents still open keep their page readers: a paged `.mobix` reads its pages through
    // one, so a reader whose document is gone from every tab *and* every canvas is safe to close.
    val liveDocuments = panes.flatMap { p ->
        p.tabs.tabs.map { it.document.documentId } + listOf(p.surface?.toDocument()?.documentId)
    }
    val removedArchives = io.prunePagedOpens(liveDocuments)
    audio.pruneDeferredForArchives(removedArchives)
    val liveDocInstances = panes.flatMap { p ->
        p.tabs.tabs.map { it.document } + listOfNotNull(p.surface?.toDocument())
    }
    com.mobixournal.audio.AudioSeekIndex.retainOnly(liveDocInstances)
    // Inactive tabs still own their eagerly resolved copies and their lazy resolver's copies.
    val liveImages = panes.flatMap { p ->
        p.tabs.tabs.flatMap { it.images.values + it.backgrounds?.images.orEmpty().values }
            .map(File::getAbsolutePath) +
            p.surface?.imageSources()?.values?.map(File::getAbsolutePath).orEmpty()
    }
    io.prune(live, liveImages, listOfNotNull(pendingPdfImport?.file?.absolutePath))
}

/**
 * Turn split view on or off. Leaving it snapshots both panes, merges the right-hand pane's tabs into
 * the left one in order (so no open tab becomes hidden in single view), keeps the focused pane's
 * active tab showing, and hands focus back to pane 0.
 *
 * A toggle hands every pane a canvas of a different width in the *same* frame — the one layout change
 * a canvas cannot hear about through an input event — so each surface is told to rebuild from the
 * extent it ends up with (see `render/DrawingSurfaceResize.kt`). The pane's own Compose box announces
 * its new size on the traversal that follows, and this is the belt to that braces: the call is posted,
 * so it runs once the frame has committed the new width, and a pane left drawing the split's extent
 * cannot survive the toggle. The zoom level is preserved as the user set it, ensuring switching
 * between single view and split view remains completely stable.
 */
private var pendingSplitPersist: Runnable? = null

internal fun MainActivity.toggleSplitView() {
    val on = !splitView.value
    pendingSplitPersist?.let { window.decorView.removeCallbacks(it) }
    val left = panes.firstOrNull()
    val right = panes.getOrNull(1)
    val focusedRight = !on && activePane.value == 1 && right != null && !right.tabs.isEmpty
    if (SplitStandInBus.pane0 == null) {
        val standInSource = if (focusedRight) right?.surface else left?.surface
        SplitStandInBus.pane0 = standInSource?.capturePane0StandIn(
            minScale = if (on) 0.45f else 1.0f,
            maxWidthPx = if (on) 720 else 960,
        )
    }
    if (on) {
        // The new half opens **on a sheet of its own**: turning the split on is a request to work on two
        // documents, and a half holding nothing is a placeholder nobody asked for.
        if (right != null && right.tabs.isEmpty) {
            right.tabs.open(blankTab(right))
            tabsTick.value++
        }
        val activeRight = right?.tabs?.active
        val reuseSnap = SplitStandInBus.state.takeIf {
            it.tabId != null && it.tabId == activeRight?.id && it.snapshot?.isRecycled == false
        }?.snapshot
        val page = activeRight?.document?.pages?.getOrNull(activeRight.page)
            ?: activeRight?.document?.pages?.firstOrNull()
        SplitStandInBus.pane1Ready = false
        SplitStandInBus.state = SplitStandInState(page = page, snapshot = reuseSnap, tabId = activeRight?.id)
    } else {
        val activeRight = right?.tabs?.active
        val snap = right?.surface?.captureStandInBitmap(maxWidthPx = 720)
        val page = activeRight?.document?.pages?.getOrNull(activeRight.page)
            ?: activeRight?.document?.pages?.firstOrNull()
        SplitStandInBus.pane1Ready = false
        SplitStandInBus.state = SplitStandInState(page = page, snapshot = snap, tabId = activeRight?.id)
        panes.forEach { snapshotActiveTab(it) }
        if (left != null && right != null && !right.tabs.isEmpty) {
            val prevLeftActiveId = left.tabs.active?.id
            right.tabs.tabs.filterNot { it.hydrated }.forEach { left.store.adopt(right.store, it.id, it.id) }
            val merged = left.tabs.mergeFrom(right.tabs, selectFromOther = focusedRight)
            if (focusedRight) {
                left.saveFormat = right.saveFormat
                left.pendingSaveName = right.pendingSaveName
            }
            if (merged > 0) {
                if (left.tabs.active?.id != prevLeftActiveId) {
                    left.tabs.active?.let { show(it, left) }
                }
                tabsTick.value++
            }
        }
        activePane.value = 0
    }
    splitView.value = on
    // Defer disk persistence past the ~230 ms 144 Hz spring so frame 0 has zero I/O stalls.
    val persist = Runnable {
        pendingSplitPersist = null
        entryRecents.rememberSplitLeft(if (splitView.value) panes.firstOrNull()?.tabs?.active?.id else null)
        if (splitView.value) right?.persist() else panes.forEach { it.persist() }
    }
    pendingSplitPersist = persist
    window.decorView.postDelayed(persist, 420L)
}

/** Swap both split panes' tab sessions, sticky save metadata, and active focus in place. */
internal fun MainActivity.swapSplitPanes() {
    if (!splitView.value || panes.size < 2) return
    val left = panes[0]
    val right = panes[1]
    mirrors.flush()
    snapshotActiveTab(left)
    snapshotActiveTab(right)
    left.tabs.tabs.filterNot { it.hydrated }.forEach { right.store.adopt(left.store, it.id, it.id) }
    right.tabs.tabs.filterNot { it.hydrated }.forEach { left.store.adopt(right.store, it.id, it.id) }
    left.tabs.swapWith(right.tabs)
    val tmpFormat = left.saveFormat; left.saveFormat = right.saveFormat; right.saveFormat = tmpFormat
    val tmpName = left.pendingSaveName; left.pendingSaveName = right.pendingSaveName; right.pendingSaveName = tmpName
    left.tabs.active?.let { show(it, left) }
    right.tabs.active?.let { show(it, right) }
    activePane.value = 1 - activePane.value
    val activeRight = right.tabs.active
    SplitStandInBus.state = SplitStandInState(
        page = activeRight?.document?.pages?.getOrNull(activeRight.page) ?: activeRight?.document?.pages?.firstOrNull(),
        snapshot = null,
        tabId = activeRight?.id,
    )
    entryRecents.rememberSplitLeft(left.tabs.active?.id)
    left.persist()
    right.persist()
    tabsTick.value++
}

/** The file name behind a `content://` URI, for the tab's label. Falls back to `UNTITLED`. */
internal fun MainActivity.displayName(uri: Uri): String = io.displayName(uri, MainActivity.UNTITLED)

/** Apply [next] as live settings and retarget any open unsaved untitled tabs if the default format changed (persistence lives in [MainActivity.commitSettings]). */
internal fun MainActivity.applySettingsUpdate(next: AppSettings) {
    val formatChanged = settingsState.value.newDocumentFormat != next.newDocumentFormat
    settingsState.value = next
    applySettingsToLayers(next)
    if (formatChanged) syncUntitledTabsFormat(next.newDocumentFormat.format)
}

/** Update any open unsaved untitled tabs (plus active pane `saveFormat`) to [format], leaving opened/saved files intact. */
internal fun MainActivity.syncUntitledTabsFormat(format: SaveFormat) {
    for (p in panes) {
        var changed = false
        p.tabs.updateMatching({ true }) { tab ->
            val updated = retargetUntitledFormat(tab, MainActivity.UNTITLED, format)
            if (updated !== tab) changed = true
            updated
        }
        val active = p.tabs.active
        if (active != null && active.uri == null && !active.isReadOnly && active.title == MainActivity.UNTITLED) {
            if (p.saveFormat != format) {
                p.saveFormat = format
                changed = true
            }
        }
        if (changed) {
            tabsTick.value++
            p.persist()
        }
    }
}
