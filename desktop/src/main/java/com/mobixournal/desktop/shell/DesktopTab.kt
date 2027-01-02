package com.mobixournal.desktop.shell

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.ink.HandwritingCache
import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopPdfIndex
import com.mobixournal.desktop.io.DesktopPdfTextSelection
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.sheet.ChromeInset
import com.mobixournal.desktop.sheet.CircuitSpan
import com.mobixournal.desktop.sheet.DesktopGuidePose
import com.mobixournal.desktop.sheet.DesktopShapeCandidateState
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PAGE_MARGIN_DP
import com.mobixournal.desktop.sheet.PagePicture
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Page
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.ContentsNavigation
import com.mobixournal.render.ElementRef
import com.mobixournal.render.FigureKind
import com.mobixournal.render.LayerStackChange
import com.mobixournal.render.PageSelection
import com.mobixournal.render.PdfAnnotationMatch
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.SelectionRegion
import com.mobixournal.render.ShapeCalibration
import com.mobixournal.render.ShapeRecognizer
import com.mobixournal.render.Uncompilable
import com.mobixournal.render.Vec2
import java.io.File

/**
 * One open document **view** — its own page, zoom, pan, fit mode, selection, and sidebar state.
 *
 * Document-level state (model, undo history, dirty state, save point, PDF index, handwriting cache,
 * and reference-counted file handle) lives in [session], allowing two [DesktopTab]s in split view to
 * mirror the exact same document live with independent viewports.
 */
class DesktopTab internal constructor(
    internal val session: DesktopDocumentSession,
    page: Int = 0,
    viewport: Viewport = Viewport(offsetY = PAGE_MARGIN_DP),
    fit: FitMode = FitMode.WIDTH,
) {
    constructor(
        document: DesktopDocument,
        title: String = document.file.name,
        page: Int = 0,
        viewport: Viewport = Viewport(offsetY = PAGE_MARGIN_DP),
        fit: FitMode = FitMode.WIDTH,
        recoveredFrom: File? = null,
        unsaved: Boolean = false,
        embedPdf: Boolean = document.container == DesktopContainer.XOPP_ZIP ||
            document.model.pages.any { (it.background as? Background.Pdf)?.bundledAsset != null },
    ) : this(
        session = DesktopDocumentSession(
            document = document,
            title = title,
            recoveredFrom = recoveredFrom,
            unsaved = unsaved,
            embedPdf = embedPdf,
        ),
        page = page,
        viewport = viewport,
        fit = fit,
    )

    // ── Delegated document-session state ──────────────────────────────────────────────────────────

    val document: DesktopDocument get() = session.document

    var title: String
        get() = session.title
        set(value) { session.title = value }

    var embedPdf: Boolean
        get() = session.embedPdf
        set(value) { session.embedPdf = value }

    var unsaved: Boolean
        get() = session.unsaved
        internal set(value) { session.unsaved = value }

    val canUndo: Boolean get() = session.canUndo
    val canRedo: Boolean get() = session.canRedo
    val isDirty: Boolean get() = session.isDirty
    val recoveredFrom: File? get() = session.recoveredFrom
    val file: File get() = session.file
    val canSave: Boolean get() = session.canSave
    val key: String get() = session.key
    val pageCount: Int get() = session.pageCount
    internal val handwriting: HandwritingCache get() = session.handwriting

    internal var pdfIndex: DesktopPdfIndex?
        get() = session.pdfIndex
        set(value) { session.pdfIndex = value }

    internal var pdfIndexKey: String?
        get() = session.pdfIndexKey
        set(value) { session.pdfIndexKey = value }

    // ── Per-view (pane-local) state ───────────────────────────────────────────────────────────────

    var page: Int by mutableStateOf(page)
    var viewport: Viewport by mutableStateOf(viewport)
    var fit: FitMode by mutableStateOf(fit)

    var contentsView: DesktopSidebarView by mutableStateOf(DesktopSidebarView.PAGES)
    var contentsNavigation: ContentsNavigation by mutableStateOf(ContentsNavigation())
    val contentsList: LazyListState = LazyListState()

    var viewWidth: Float by mutableStateOf(0f)
    var viewHeight: Float by mutableStateOf(0f)
    var canvasOriginX: Float by mutableStateOf(0f)
    var canvasOriginY: Float by mutableStateOf(0f)
    var canvasDensity: Float by mutableStateOf(1f)

    internal val shapeCandidates = DesktopShapeCandidateState()
    var heldConsumedRefs: Set<ElementRef> by mutableStateOf(emptySet())
    internal var shapeCalibration: ShapeCalibration = ShapeCalibration.EMPTY
    internal var shapeSnapToGrid: Boolean = false
    internal var shapeRecognitionSensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY
    internal var shapeDefaultAspectLock: Boolean = true
    internal var onCalibrationFeedback: ((FigureKind, Boolean) -> Unit)? = null
    private var lastSnappedKind: FigureKind? = null
    private var lastSnappedStateId: Long = -1L

    internal fun flushPendingCalibration() {
        val kind = lastSnappedKind ?: return
        if (session.history.stateId != lastSnappedStateId) {
            lastSnappedKind = null; lastSnappedStateId = -1L
            onCalibrationFeedback?.invoke(kind, true)
        }
    }

    internal fun recordShapeSnap(kind: FigureKind) {
        lastSnappedKind = kind; lastSnappedStateId = session.history.stateId
    }

    internal fun recordShapeRejection(kind: FigureKind) {
        lastSnappedKind = null; lastSnappedStateId = -1L
        onCalibrationFeedback?.invoke(kind, false)
    }

    var selectedSplineNodeIndex: Int by mutableStateOf(0)

    /** Zoom level the status bar reports as 100% (width fit measured by the canvas layout pass). */
    var widthFitZoom: Float by mutableStateOf(0f)

    var chrome: ChromeInset by mutableStateOf(ChromeInset.NONE)
    internal var livePicture: PagePicture? = null

    fun effectiveViewport(page: Page): Viewport {
        if (viewWidth <= 0f || viewHeight <= 0f) return viewport
        val pageW = page.width.toFloat()
        val pageH = page.height.toFloat()
        val zoom = fit.zoomFor(pageW, pageH, viewWidth - chrome.width, viewHeight - chrome.height) ?: viewport.zoom
        return viewport.copy(zoom = zoom).inChrome(
            chrome, pageW, pageH, viewWidth, viewHeight, margin = PAGE_MARGIN_DP,
        )
    }

    fun visiblePageCenter(page: Page): Pair<Double, Double> {
        if (viewWidth <= 0f || viewHeight <= 0f) return Pair(page.width / 2.0, page.height / 2.0)
        val effective = effectiveViewport(page)
        if (effective.zoom <= 0f) return Pair(page.width / 2.0, page.height / 2.0)
        val cx = chrome.left + (viewWidth - chrome.width).coerceAtLeast(1f) / 2f
        val cy = chrome.top + (viewHeight - chrome.height).coerceAtLeast(1f) / 2f
        val (ptX, ptY) = effective.toPage(cx, cy)
        return ptX.toDouble().coerceIn(0.0, page.width) to ptY.toDouble().coerceIn(0.0, page.height)
    }

    var selection: PageSelection? by mutableStateOf(null)
    var magnetTargets: List<CircuitSnapping.PinTarget> by mutableStateOf(emptyList())
    internal var draftPinSpan: CircuitSpan? by mutableStateOf(null)
    var selectionPinPointer: Vec2? by mutableStateOf(null)
    var guide: DesktopGuidePose? by mutableStateOf(null)
    internal var pickedPages: com.mobixournal.desktop.sheet.PageSelection by mutableStateOf(
        com.mobixournal.desktop.sheet.PageSelection(),
    )

    private val hidden = mutableStateMapOf<Int, Set<Int>>()

    internal var pdfTextSelection: DesktopPdfTextSelection? by mutableStateOf(null)
    internal var pdfTextSelecting by mutableStateOf(false)
    /** True only when the active PDF selection was started via touch (shows desktop teardrop handles). */
    internal var pdfTextTouchHandles by mutableStateOf(false)
    internal var pdfAnnotationPalette: PdfAnnotationPalette by mutableStateOf(PdfAnnotationPalette())
    internal val pdfAppliedSelection = com.mobixournal.desktop.io.DesktopPdfAppliedSelection()
    internal var activePdfAnnotation: PdfAnnotationMatch? by mutableStateOf(null)

    internal var searchQuery: String by mutableStateOf("")
    internal var search: DesktopSearch by mutableStateOf(DesktopSearch.EMPTY)
    internal var searchOpen: Boolean by mutableStateOf(false)
    internal var searchFocusNonce: Int by mutableStateOf(0)

    fun hiddenOn(page: Int): Set<Int> = hidden[page].orEmpty()
    fun isLayerHidden(page: Int, layer: Int): Boolean = hidden[page]?.contains(layer) == true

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

    var activeLayer: Int by mutableStateOf(-1)
        private set

    fun inkLayer(page: Page): Int {
        if (page.layers.isEmpty()) return 0
        return if (activeLayer in page.layers.indices) activeLayer else page.layers.lastIndex
    }

    fun pickActiveLayer(index: Int) {
        activeLayer = if (index < 0) -1 else index
    }

    /** Create an independent viewport sharing this tab's [DesktopDocumentSession] for live mirroring. */
    fun mirror(): DesktopTab {
        session.retain()
        return DesktopTab(
            session = session,
            page = page,
            viewport = viewport,
            fit = fit,
        )
    }

    /** Copy another mirrored view's viewport state onto this tab (used when collapsing split view). */
    internal fun copyViewportFrom(other: DesktopTab) {
        page = other.page
        viewport = other.viewport
        fit = other.fit
        selection = other.selection
        activeLayer = other.activeLayer
    }

    // ── Delegated session operations ──────────────────────────────────────────────────────────────

    fun rehome(target: File) = session.rehome(target)
    fun record(before: DesktopDocument.Snapshot) = session.record(before)
    fun recordWithIntermediate(before: DesktopDocument.Snapshot, intermediate: DesktopDocument.Snapshot) =
        session.recordWithIntermediate(before, intermediate)
    internal fun noteSelectionFrame() = session.noteSelectionFrame()

    fun undo(): Boolean {
        val snapped = lastSnappedKind
        if (!session.undo()) return false
        if (snapped != null && kotlin.math.abs(session.history.stateId - lastSnappedStateId) <= 2L) {
            recordShapeRejection(snapped)
        }
        shapeCandidates.dismiss()
        heldConsumedRefs = emptySet()
        return true
    }

    fun redo(): Boolean {
        if (!session.redo()) return false
        shapeCandidates.dismiss()
        heldConsumedRefs = emptySet()
        return true
    }

    internal fun markAudioFinalized() = session.markAudioFinalized()
    fun forgetRecovery() = session.forgetRecovery()

    fun saveBack(
        format: SaveFormat = DesktopSaves.formatOf(document.container),
        replace: (File, File) -> Unit = DesktopSaves::replace,
    ): List<Uncompilable> = session.saveBack(format, replace)

    internal fun adoptSaved(reloaded: DesktopDocument, dirty: Boolean) = session.adoptSaved(reloaded, dirty)
    internal fun notePublished(dirty: Boolean) = session.notePublished(dirty)

    fun effectiveZoom(pageW: Float, pageH: Float, viewW: Float, viewH: Float): Float =
        fit.zoomFor(pageW, pageH, viewW, viewH) ?: viewport.zoom

    fun fitFor(pageW: Float, pageH: Float): FitMode = fit.resolve(pageW, pageH)

    override fun toString(): String = "DesktopTab($title, page=$page, fit=$fit)"
}
