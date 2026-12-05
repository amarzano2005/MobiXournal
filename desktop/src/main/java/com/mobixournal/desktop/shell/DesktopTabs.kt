package com.mobixournal.desktop.shell
import com.mobixournal.desktop.ink.HandwritingCache
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopDocuments
import com.mobixournal.desktop.io.DesktopPdfIndex
import com.mobixournal.desktop.io.DesktopPdfTextSelection
import com.mobixournal.desktop.io.DesktopRecovery
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.io.PdfIndexLoader
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.FitOnOpen
import com.mobixournal.desktop.sheet.DesktopGuidePose
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.Viewport

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.format.model.Page
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.ContentsNavigation
import com.mobixournal.render.EditHistory
import com.mobixournal.render.LayerStackChange
import com.mobixournal.render.PageSelection
import com.mobixournal.render.Uncompilable
import java.io.File

/**
 * One open document and **its own view state** — page, zoom, pan, fit mode.
 *
 * Per-tab state is the point of tabs on a workstation: checking a formula against a chapter must not
 * move the chapter, and coming back to a tab has to land where you left it. The document itself owns a
 * file handle (a `.mobix` reader), so closing a tab closes it ([DesktopTabs.close]).
 *
 * The view state starts as [FitMode.WIDTH]: a document opens at **100 %**, the sheet's width filling the
 * window, which is the scale the tablet opens it at and now the desktop's own default
 * (`FitOnOpen.DEFAULT`); every zoom key sets a mode explicitly.
 *
 * The fields are **snapshot state**: the strip, the canvas and the status bar read them, so a wheel zoom
 * or a page change has to invalidate those readers or nothing on screen would move. Snapshot state also
 * works outside a composition, which is what keeps the rules below ordinary JVM tests.
 */
class DesktopTab(
    document: DesktopDocument,
    /** What the strip shows; a double-click renames it. A tab is not the file, so a rename is a label. */
    title: String = document.file.name,
    page: Int = 0,
    viewport: Viewport = Viewport(),
    fit: FitMode = FitMode.WIDTH,
    /**
     * The crash snapshot this tab was adopted from, or null when the tab came from its own file
     * ([DesktopRecovery]). A recovered tab is dirty from the start: the snapshot holds edits the file
     * does not.
     */
    recoveredFrom: File? = null,
    /**
     * True for a **new page** whose file has not been written yet. It starts dirty, so `Ctrl+S` asks
     * where to put it and closing asks whether to keep it — the same promise a recovered tab makes.
     */
    unsaved: Boolean = false,
    embedPdf: Boolean = document.container == com.mobixournal.desktop.io.DesktopContainer.XOPP_ZIP ||
        document.model.pages.any { (it.background as? com.mobixournal.format.model.Background.Pdf)?.bundledAsset != null },
) {
    /**
     * The document this tab shows. A Save As **re-homes** the tab onto the file it just wrote, so the
     * next Save writes back to it — and the loader's copy of the old one is closed with it.
     */
    var document: DesktopDocument by mutableStateOf(document)
        private set

    var title: String by mutableStateOf(title)
    var page: Int by mutableStateOf(page)
    var viewport: Viewport by mutableStateOf(viewport)
    var fit: FitMode by mutableStateOf(fit)
    var embedPdf: Boolean by mutableStateOf(embedPdf)

    /**
     * Which view this tab's navigation sidebar shows — page thumbnails or the document's Contents. View
     * state, like a selection: switching tabs and coming back finds the view where it was left.
     */
    var contentsView: DesktopSidebarView by mutableStateOf(DesktopSidebarView.PAGES)

    /**
     * What the reader has done to this tab's Contents and where the list was left — view state, kept on the tab
     * so switching to Pages and back, or renaming a bookmark, does not clear the filter or lose the place.
     */
    var contentsNavigation: ContentsNavigation by mutableStateOf(ContentsNavigation())

    /** The Contents list's own scroll position, kept for the same reason. */
    val contentsList: LazyListState = LazyListState()

    var viewWidth: Float by mutableStateOf(0f)
    var viewHeight: Float by mutableStateOf(0f)
    var selectedSplineNodeIndex: Int by mutableStateOf(0)

    /**
     * The zoom the status bar calls **100 %**: the page's width filling the canvas
     * (`Viewport.fitWidthZoom`), measured by the page's layout pass. 0 until a page has been laid out.
     */
    var widthFitZoom: Float by mutableStateOf(0f)

    /** Point in page space (pt) currently centered in this tab's visible viewport. */
    fun visiblePageCenter(page: com.mobixournal.format.model.Page): Pair<Double, Double> {
        if (viewWidth <= 0f || viewHeight <= 0f || viewport.zoom <= 0f) {
            return Pair(page.width / 2.0, page.height / 2.0)
        }
        val centerPtX = ((viewWidth / 2f - viewport.offsetX) / viewport.zoom).toDouble().coerceIn(0.0, page.width)
        val centerPtY = ((viewHeight / 2f - viewport.offsetY) / viewport.zoom).toDouble().coerceIn(0.0, page.height)
        return Pair(centerPtX, centerPtY)
    }

    /**
     * The live selection on **this** tab's page, or null when nothing is selected.
     *
     * View state, like the hidden layers: a selection is what the user is pointing at, not an edit, so nothing
     * about it is written to the file and undoing an edit does not have to restore it. It is per tab because
     * two tabs show two pages, and per page in practice — a marquee names a region of the page it was drawn on.
     */
    var selection: PageSelection? by mutableStateOf(null)

    /**
     * The pin a move has **caught** right now, or null — view state, like [selection].
     *
     * The drag sets it from its magnet — [com.mobixournal.render.PinMagnet] for a moved selection, one hold
     * per end for a wire being drawn or a part being placed ([com.mobixournal.render.EndsMagnet]) — and
     * clears it when the hand lifts, so the sheet can light the target the release will join. Without it a
     * part jumped onto a pin the user never saw, which is the half of the magnet's feel that was missing.
     */
    var magnetTargets: List<CircuitSnapping.PinTarget> by mutableStateOf(emptyList())
    internal var draftPinSpan: com.mobixournal.desktop.sheet.CircuitSpan? by mutableStateOf(null)
    var selectionPinPointer: com.mobixournal.render.Vec2? by mutableStateOf(null)

    /**
     * The **drawing guide** standing on this tab's page, or null when none is.
     *
     * View state, like the selection: a guide is an input aid the tablet has never written to a document
     * (only the stroke it ruled reaches the file), so it is kept here rather than in the page — it is not
     * saved, one undo does not restore it, and closing the tab drops it. [DesktopGuidePose.page] pins it
     * to the page it was placed on, so turning a page leaves the ink alone.
     */
    var guide: DesktopGuidePose? by mutableStateOf(null)

    /**
     * The current PDF's text layer and Contents outline, or null for a document with no PDF (or one
     * whose index has not landed yet). **View state**: it is read off the file, never written to it, and
     * one `Ctrl+Z` does not have to restore it.
     *
     * Published by [PdfIndexLoader] from a `Dispatchers.Default` read, so opening a 200-page PDF stalls no
     * frame. Cleared when the document's PDF reference changes, and dropped wholesale by the cache's
     * `forgetAll` on a save, a merge or a re-import.
     */
    internal var pdfIndex: DesktopPdfIndex? by mutableStateOf(null)

    /** The cache key [pdfIndex] belongs to — what tells the loader its answer is still current. */
    internal var pdfIndexKey: String? = null

    /** The pages picked in the sidebar — view state, cleared once `Delete` or the bar removes them. */
    internal var pickedPages: com.mobixournal.desktop.sheet.PageSelection by mutableStateOf(
        com.mobixournal.desktop.sheet.PageSelection(),
    )

    /** True while this tab's document has not yet been written to disk (`Ctrl+S` / Save opens Save As). */
    var unsaved: Boolean by mutableStateOf(unsaved)
        internal set

    /**
     * Layers hidden **in this window**, by page index. Never written to the document.
     *
     * A layer the user has switched off is a view state, not an edit: hiding an annotation to read the
     * page underneath must not change the file, and it must not survive a reopen either. It is per tab
     * because two tabs may be looking at the same document for two different reasons, and per page
     * because "Layer 2" of page 1 is not "Layer 2" of page 7.
     */
    private val hidden = mutableStateMapOf<Int, Set<Int>>()

    /**
     * This tab's **own** undo history, as `EditHistory` says it should be: one per editor, one per tab
     * (`docs/ui-modernization.md` §3). A snapshot is the document at one instant — the immutable model
     * plus the page window's overlay — so a step costs the pages the session touched, not the notebook,
     * and undo of an untouched page never reads it.
     *
     * Every command records **one** step, taken before it changes anything: a stroke records on its
     * lift and an eraser drag records on its first bite, never per pointer sample. Recording a new step
     * discards the redo branch, as in every editor.
     */
    private val history = EditHistory<DesktopDocument.Snapshot>()

    /** True while there is a step to undo — false is what greys the command out. */
    var canUndo: Boolean by mutableStateOf(false)
        private set

    /** True while an undone step can be re-applied. */
    var canRedo: Boolean by mutableStateOf(false)
        private set

    /**
     * The [EditHistory.stateId] the file on disk matches — the **save point**, moved on open, on a
     * successful save and on a Save As.
     *
     * Deliberately not a boolean edited by hand at every command: a flag is one early return away from
     * losing work, while an id compared with the history cannot disagree with the history. Undoing back
     * to the saved state makes the tab clean again, which is exactly what the user sees.
     */
    private var savePoint: Long = history.stateId

    /** True when a finalized audio take has not yet been written to the document's file. */
    private var pendingAudio: Boolean by mutableStateOf(false)

    /**
     * True when the document holds edits the file does not — what the strip's dot shows and what makes
     * closing the tab (or the window) ask first. Snapshot state, because both of those read it.
     */
    var isDirty: Boolean by mutableStateOf(false)
        private set

    /** The crash snapshot this tab was recovered from, if any; cleared once its edits are in the file. */
    var recoveredFrom: File? = recoveredFrom
        private set

    init {
        if (recoveredFrom != null || unsaved) {
            // The snapshot is newer than the file it stands for, and a new page has no file at all, so
            // both start with unpublished work.
            savePoint = NO_SAVE_POINT
            isDirty = true
        }
    }

    /**
     * The PDF text selection on **this** tab's page, or null when nothing is selected.
     *
     * View state like the ink selection: it is what the reader is pointing at, not document content — no
     * page edit, no undo step, and a select-copy-save leaves the file byte-identical (`docs/pdf.md`).
     * Cleared by `Esc`, by a click off the text, and by a page change.
     */
    internal var pdfTextSelection: DesktopPdfTextSelection? by mutableStateOf(null)

    /**
     * True while a pointer is still **making** that selection: the range and its wash update live, and the
     * Copy/Highlight capsule waits for the release (see `PdfTextActionPhase`). It is a drag flag, not view
     * state of the document, and it is reset by every path that ends a gesture.
     */
    internal var pdfTextSelecting by mutableStateOf(false)

    /** Remembered per-style palette for PDF text actions (Highlight / Underline / Strike). */
    internal var pdfAnnotationPalette: com.mobixournal.render.PdfAnnotationPalette by mutableStateOf(
        com.mobixournal.render.PdfAnnotationPalette(),
    )

    /** Strokes applied per style during the active PDF text selection for combinable toggle/recolour. */
    internal val pdfAppliedSelection = com.mobixournal.desktop.io.DesktopPdfAppliedSelection()

    /** Tapped existing PDF annotation currently being edited inline, or null. */
    internal var activePdfAnnotation: com.mobixournal.render.PdfAnnotationMatch? by mutableStateOf(null)

    /**
     * The header's search field, per tab: what the reader typed on **this** document.
     *
     * Per tab like the page and the zoom, because two documents have two different answers — switching
     * tabs and back must not carry one document's query onto another's page list. View state: nothing
     * about a query is written to the file.
     */
    internal var searchQuery: String by mutableStateOf("")

    /** The answer to [searchQuery], kept so a repaint never walks the document again ([SearchRunner]). */
    internal var search: DesktopSearch by mutableStateOf(DesktopSearch.EMPTY)

    /**
     * True while the field is showing (`Ctrl+F` opens it, `Esc` closes it) — the band draws the capsule
     * and the sidebar the results while this is true, and both read the same flag so they cannot disagree.
     */
    internal var searchOpen: Boolean by mutableStateOf(false)

    /**
     * What the tab's ink says, recognised **once per page** and thrown away when the document is edited
     * ([HandwritingCache]): the search asks this before it walks the pages, so a written page costs its
     * recognition on the first query and nothing after that.
     */
    internal val handwriting = HandwritingCache()

    /** The layers switched off on [page] — the set the painter and the thumbnails skip. */
    fun hiddenOn(page: Int): Set<Int> = hidden[page].orEmpty()

    /** Whether [layer] of [page] is switched off. */
    fun isLayerHidden(page: Int, layer: Int): Boolean = hidden[page]?.contains(layer) == true

    /** Switches [layer] of [page] off or back on; the document is untouched. */
    fun toggleLayer(page: Int, layer: Int) {
        val current = hidden[page].orEmpty()
        hidden[page] = if (layer in current) current - layer else current + layer
    }

    internal fun rebaseLayerView(page: Int, change: LayerStackChange, previousCount: Int, nextCount: Int) {
        val nextHidden = hiddenOn(page).mapNotNull(change::survivingIndex).toSet()
        if (nextHidden.isEmpty()) hidden.remove(page) else hidden[page] = nextHidden
        pickActiveLayer(change.activeIndex(activeLayer, previousCount, nextCount))
        if (change != LayerStackChange.Added) selection = null
    }

    /**
     * The layer the reader **picked** as the one new ink lands on, or -1 while none has been picked.
     *
     * View state like a hidden layer: which layer is being written on is what the reader is looking at, not
     * a fact about the file — nothing about it is saved, and one undo does not have to restore it. -1 is the
     * tablet's "no layer chosen": [inkLayer] resolves it to the page's top layer, which is where ink went
     * before there was a manager.
     */
    var activeLayer: Int by mutableStateOf(-1)
        private set

    /**
     * Where new ink lands on [page]: [activeLayer] when the page has it, else the top layer — the same
     * fallback the tablet's `resolvedActiveLayer` keeps, so a layer deleted by an undo cannot cost a stroke.
     */
    fun inkLayer(page: Page): Int {
        if (page.layers.isEmpty()) return 0
        return if (activeLayer in page.layers.indices) activeLayer else page.layers.lastIndex
    }

    /** Write new ink on [index] from now on; -1 goes back to the page's top layer. */
    fun pickActiveLayer(index: Int) {
        activeLayer = if (index < 0) -1 else index
    }

    val file: File get() = document.file

    /**
     * Point this tab at [target], which a Save As has just written: the file is re-opened (the write
     * produced it, so it is the truth), the previous document is closed, and the tab's label follows
     * the new name. The page and viewport stay where they were — a Save As is not a new document.
     */
    fun rehome(target: File) {
        if (DesktopTabs.keyOf(target) == DesktopTabs.keyOf(document.file) && !unsaved) return
        val reloaded = DocumentLoader.load(target)
        val previous = document
        com.mobixournal.desktop.io.DesktopAudioSession.rehome(key, DesktopTabs.keyOf(target))
        reloaded.audioStore = previous.audioStore
        document = reloaded
        title = target.name
        unsaved = false
        // The write just made the new file the truth, and the snapshots name pages of the archive
        // that was closed; a history across a Save As would undo onto a document that no longer is one.
        forgetHistory()
        previous.close()
    }

    /**
     * Record the state **before** one command, so `Ctrl+Z` returns to it. Called by the tool that is
     * about to change the page — once per gesture, never per sample.
     */
    fun record(before: DesktopDocument.Snapshot) {
        history.record(before)
        syncHistory()
    }

    /** A later frame can change the history entry an in-place save already published. */
    internal fun noteSelectionFrame() {
        if (savePoint != history.stateId) return
        savePoint = NO_SAVE_POINT
        syncHistory()
    }

    /** Undo the last command of **this tab**, restoring the page window with it. False when empty. */
    fun undo(): Boolean {
        val previous = history.undo(document.snapshot()) ?: return false
        document.restore(previous)
        syncHistory()
        return true
    }

    /** Re-apply the step [undo] took back. False when there is nothing to redo. */
    fun redo(): Boolean {
        val next = history.redo(document.snapshot()) ?: return false
        document.restore(next)
        syncHistory()
        return true
    }

    /** The three readouts the commands and the chrome keep, kept in step with the history. */
    private fun syncHistory() {
        canUndo = history.canUndo
        canRedo = history.canRedo
        isDirty = pendingAudio || history.stateId != savePoint
    }

    /** Mark this tab dirty after an audio recording is finalized so Save / auto-save embeds it. */
    internal fun markAudioFinalized() {
        pendingAudio = true
        document.markAudioFinalized()
        syncHistory()
    }

    /**
     * Drop every step. The **save point** moves to where the document stands when [dirty] is false — the
     * file was just replaced wholesale (a save, a Save As), so it is the new baseline and the tab is
     * clean — and stays unreachable when it is true, which is what a save that did **not** land leaves:
     * the pages in hand are unpublished, and a clean-looking dot would hide that until the window closed.
     */
    private fun forgetHistory(dirty: Boolean = false) {
        history.clear()
        if (!dirty) pendingAudio = false
        savePoint = if (dirty) NO_SAVE_POINT else history.stateId
        syncHistory()
    }

    /** Forget the crash snapshot this tab was adopted from — a save or a discard has settled it. */
    fun forgetRecovery() {
        recoveredFrom = null
    }

    /**
     * Write this tab's document back over its own file (`Ctrl+S`).
     *
     * The write is [DesktopSaves.stage]: it produces the bytes while the document can still be read (a
     * `.mobix` repack streams its unchanged entries out of that very archive), then this releases the
     * archive, moves the staged file into place and opens the file again — the order Windows requires,
     * since it will not replace a file this process still holds open. The tab keeps its page, viewport
     * and label: what comes back is the same document, read from the file that now holds the edit.
     */
    fun saveBack(
        format: com.mobixournal.format.SaveFormat = DesktopSaves.formatOf(document.container),
        /**
         * The step that puts the staged bytes in place. Defaulted to the real move; a test hands it a
         * mover that fails, which is the one case this method must survive without costing the author
         * anything — and the case a filesystem will not stage on request.
         */
        replace: (File, File) -> Unit = DesktopSaves::replace,
    ): List<Uncompilable> {
        val target = file
        // A portable copy is a hand-off file, not a working one: writing this tab back over it would turn
        // the export the author gave someone into a notebook two people now edit. Save As writes the
        // working `.mobix`; the refusal says so instead of doing it quietly.
        if (com.mobixournal.portability.PortableCopy.isPortableCopy(target.name)) {
            throw com.mobixournal.desktop.io.DesktopSaves.SaveRefused(
                com.mobixournal.desktop.io.DesktopSaves.PORTABLE_COPY_REFUSAL,
            )
        }
        val audioStore = document.audioStore
        // A staged file an earlier failed save adopted, if there is one: once this save lands it is litter.
        val adopted = document.pageSource.takeIf { it.absoluteFile != document.file.absoluteFile }
        val staged = DesktopSaves.stage(document, target, format)
        // A `.xopp` is read whole into memory, so nothing holds the file and the model in hand is what was
        // just written: the tab keeps it rather than parsing the file back (a save's largest cost).
        // Kept only while the write leaves the document the container it is already in: a Save As that
        // changes it must read the new file back, or the tab would keep claiming the old one.
        val keepsModel = document.container != com.mobixournal.desktop.io.DesktopContainer.MOBIX &&
            format == DesktopSaves.formatOf(document.container)
        val failure = try {
            if (!keepsModel) document.close()
            replace(staged.temp, target)
            null
        } catch (thrown: Throwable) {
            thrown
        }
        if (failure != null) {
            // **A save that cannot land must cost nothing.** The staged file *is* the document the author
            // has — every page, including the ones whose edits exist only in this session — so the tab
            // adopts it and reads on from there, rather than reloading the old bytes and dropping the very
            // work the save was meant to publish. The destination is still [target], so Save tries it again
            // and Save As is the way out; the tab stays **dirty**, because the file does not hold these
            // pages. Only the undo steps are gone: their snapshots name pages of the archive just released.
            document = DocumentLoader.adopt(target, staged.temp).also { it.audioStore = audioStore }
            forgetHistory(dirty = true)
            throw failure
        }
        staged.close()
        if (!keepsModel) document = DocumentLoader.load(target).also { it.audioStore = audioStore }
        unsaved = false
        // The closed archive's pages are what the old steps would restore; after a save the file is the
        // new baseline, so the history starts here and the save point moves with it.
        forgetHistory()
        adopted?.delete()
        return staged.uncompiled
    }

    internal fun adoptSaved(reloaded: DesktopDocument, dirty: Boolean) {
        val oldKey = key
        document = reloaded
        if (!dirty) {
            com.mobixournal.desktop.io.DesktopAudioSession.rehome(oldKey, key)
            title = reloaded.file.name
            unsaved = false
        }
        forgetHistory(dirty)
    }

    /**
     * The file now holds this tab's pages, and the tab **keeps** the document it was drawing on — the save
     * that never had to close the reader (`DesktopReadCopies`). [dirty] says an edit landed after the
     * snapshot: the file does not hold it, so the tab stays dirty rather than losing the truth.
     */
    internal fun notePublished(dirty: Boolean) {
        if (dirty) {
            // The file now holds an older snapshot, which may have been taken between history entries.
            savePoint = NO_SAVE_POINT
            syncHistory()
            return
        }
        unsaved = false
        pendingAudio = false
        // **The steps stay.** A save over the tab's own file does not close the document the history's
        // snapshots describe, so there is nothing to forget: the file now holds the state the history is at,
        // and moving the *save point* there is exactly what makes the tab clean while `Ctrl+Z` keeps working.
        // Clearing here is what made every autosave end the undo history.
        savePoint = history.stateId
        syncHistory()
    }

    /**
     * Whether **Save** has anything to do: the file is behind the page, or there is no file yet.
     *
     * The header's glyph, the menu's tile and the key ask this one question, so what a reader can press is what
     * will do something — a document already on disk and unedited greys out instead of being written again for
     * nothing, and a read-only document never offers to write at all. A tab that has **no** file stays enabled:
     * saving it is what asks where it lives (`saveOrPick`).
     */
    val canSave: Boolean get() = !document.readOnly && (unsaved || isDirty)

    /** The identity two opens of the same document share — the absolute path, not the label. */
    val key: String get() = DesktopTabs.keyOf(document.file)

    val pageCount: Int get() = document.pageCount

    /** The zoom actually used: the fitted one while a fit mode is on, the user's own otherwise. */
    fun effectiveZoom(pageW: Float, pageH: Float, viewW: Float, viewH: Float): Float =
        fit.zoomFor(pageW, pageH, viewW, viewH) ?: viewport.zoom

    /** The mode the status bar names: [FitMode.AUTO] resolved against this page's shape. */
    fun fitFor(pageW: Float, pageH: Float): FitMode = fit.resolve(pageW, pageH)

    override fun toString(): String = "DesktopTab($title, page=$page, fit=$fit)"
}

/**
 * The open documents, the active one, and the operations a strip and a keyboard need — a plain state
 * class with no Compose types in it, so every rule below is a JVM test rather than a window to poke at.
 *
 * The list and the active index are snapshot state too, for the same reason: opening, closing and
 * switching documents are exactly the moments the strip must be redrawn.
 *
 * The rules worth stating:
 *  - opening a file that is already open **activates its tab** instead of opening a second view of it
 *    (and closes the document the caller just loaded, so no file handle leaks);
 *  - closing a tab activates a **neighbour** — the next one, or the previous one when the last tab closed;
 *  - closing the last tab empties the shell;
 *  - reordering never changes which tab is active.
 */
/** A save point no history state can hold: a recovered tab starts dirty, whatever it was opened on. */
private const val NO_SAVE_POINT = Long.MIN_VALUE

class DesktopTabs {

    private val tabs = mutableStateListOf<DesktopTab>()

    /** Index of the active tab, or -1 when nothing is open. */
    var activeIndex: Int by mutableStateOf(-1)
        private set

    val all: List<DesktopTab> get() = tabs
    val size: Int get() = tabs.size
    val isEmpty: Boolean get() = tabs.isEmpty()
    val active: DesktopTab? get() = tabs.getOrNull(activeIndex)

    /**
     * A **new page**: a blank document tab, its file name still unwritten. This is what the strip's `+`,
     * the menu's New command and a window with nothing open all produce.
     */
    /**
     * A new blank tab on a sheet of [widthPt] × [heightPt] — the window's stored default page, or A4
     * when nothing is stored (`newBlankDocument()`).
     */
    fun newBlankDocument(
        widthPt: Double = DesktopDocuments.PAGE_WIDTH_PT,
        heightPt: Double = DesktopDocuments.PAGE_HEIGHT_PT,
        /** What the new tab is written as: `.mobix`, a gzip `.xopp`, or a zipped `.xopp` package. */
        format: DesktopNewDocumentFormat = DesktopNewDocumentFormat.DEFAULT,
    ): DesktopTab {
        val path = DesktopDocuments.newPath(tabs.map { it.key }.toSet(), format.extension)
        val tab = DesktopTab(
            document = DesktopDocuments.blank(path, widthPt, heightPt, format.container),
            title = path.nameWithoutExtension,
            unsaved = true,
        )
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    /**
     * Add [document] as a tab and activate it. When the same file is already open, that tab is
     * activated and [document] is closed — the caller has just decoded a document it no longer needs.
     */
    fun open(document: DesktopDocument, fit: FitOnOpen = FitOnOpen.DEFAULT): DesktopTab {
        val key = keyOf(document.file)
        val existing = tabs.indexOfFirst { it.key == key }
        if (existing >= 0) {
            document.close()
            activeIndex = existing
            return tabs[existing]
        }
        val tab = DesktopTab(document)
        // The zoom the Settings asked for, chosen once at open: a page already on screen keeps the zoom
        // its reader gave it, so changing the default never moves the sheet being written on.
        tab.fit = fit.fit
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    /** Close tab [index], closing its document. Returns true when the shell still has a tab open. */
    fun close(index: Int): Boolean {
        if (index !in tabs.indices) return tabs.isNotEmpty()
        val closing = tabs.removeAt(index)
        closing.document.close()
        activeIndex = when {
            tabs.isEmpty() -> -1
            index < activeIndex -> activeIndex - 1
            index == activeIndex && index >= tabs.size -> tabs.lastIndex
            else -> activeIndex.coerceAtMost(tabs.lastIndex)
        }
        return tabs.isNotEmpty()
    }

    /** Close the active tab; returns true when a document is still open. */
    fun closeActive(): Boolean = close(activeIndex)

    /**
     * Add an already-built tab — a **recovered** one, which carries its own snapshot and dirty state —
     * unless its document is already open: then the caller's copy is closed and the open tab activated,
     * the same rule [open] follows for a second open of one file.
     */
    fun adopt(tab: DesktopTab): DesktopTab {
        val existing = tabs.indexOfFirst { it.key == tab.key }
        if (existing >= 0) {
            tab.document.close()
            activeIndex = existing
            return tabs[existing]
        }
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    fun activate(index: Int): DesktopTab? {
        if (index !in tabs.indices) return null
        activeIndex = index
        return tabs[index]
    }

    fun activate(tab: DesktopTab): DesktopTab? = activate(tabs.indexOf(tab))

    /** The next tab (Ctrl+Tab), wrapping — null when there is nothing to switch to. */
    fun next(): DesktopTab? {
        if (tabs.isEmpty()) return null
        activeIndex = (activeIndex + 1).mod(tabs.size)
        return tabs[activeIndex]
    }

    /** The previous tab (Ctrl+Shift+Tab), wrapping. */
    fun previous(): DesktopTab? {
        if (tabs.isEmpty()) return null
        activeIndex = (activeIndex - 1).mod(tabs.size)
        return tabs[activeIndex]
    }

    /**
     * Move tab [from] to [to], keeping the **same** tab active. A drag that lands out of range is
     * clamped rather than dropped: letting go slightly past the strip must not lose the tab.
     */
    fun move(from: Int, to: Int) {
        if (from !in tabs.indices) return
        val target = to.coerceIn(0, tabs.lastIndex)
        if (target == from) return
        val moving = tabs.removeAt(from)
        tabs.add(target, moving)
        val active = activeIndex
        activeIndex = when {
            active == from -> target
            from < active && target >= active -> active - 1
            from > active && target <= active -> active + 1
            else -> active
        }
    }

    /** Close every tab (the shell is shutting down). */
    fun closeAll() {
        for (tab in tabs) tab.document.close()
        tabs.clear()
        activeIndex = -1
    }

    companion object {

        /** The identity of an open document: its absolute path, normalised so `./a.xopp` == `a.xopp`. */
        fun keyOf(file: File): String = runCatching {
            file.canonicalFile.path
        }.getOrElse { file.absoluteFile.normalize().path }
    }
}
