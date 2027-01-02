package com.mobixournal.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.LayerInfo
import com.mobixournal.render.PdfOutline

/** How many panes the editor can show. Two: one document per half of the screen. */
const val PANE_COUNT = 2

/**
 * Everything the chrome mirrors out of **one** canvas.
 *
 * The canvas is a [DrawingSurfaceView] living outside the Compose tree, so it pushes its state up
 * through callbacks; this is where that lands. [EditorScreen] keeps one instance per pane, so in
 * split view the two documents keep separate zoom, page, layer and undo state — the toolbar simply
 * reads whichever pane is active (see [com.mobixournal.panes.EditorPane]).
 */
@Stable
class PaneState {
    /** The canvas this pane wraps; null until the surface is created. */
    var surface by mutableStateOf<DrawingSurfaceView?>(null)

    /** Side-button override shown while the button is physically held. */
    internal var heldBarrelTool by mutableStateOf<EditorTool?>(null)
    
    /** Current zoom factor (1.0 = 100%, fit-to-width on first load). */
    var zoom by mutableFloatStateOf(1f)
    
    /** Total number of pages in the document. */
    var pageCount by mutableIntStateOf(1)

    /** Current page index, 0-based. */
    var currentPage by mutableIntStateOf(0)

    // Vertical scroll geometry (content px) fed from the surface, driving the right-edge scroll thumb.
    /** Current vertical scroll offset in pixels. */
    var scrollY by mutableFloatStateOf(0f)
    /** Current horizontal scroll offset in pixels — published per frame so view-anchored overlays track a horizontal pan too (see `DrawingSurfaceView.reportScroll`). */
    var scrollX by mutableFloatStateOf(0f)
    /** Total height of the scrollable content in pixels. */
    var contentHeight by mutableFloatStateOf(0f)
    /** Height of the visible viewport in pixels. */
    var viewportHeight by mutableFloatStateOf(0f)

    /** Whether this pane's document is open in read-only mode. */
    var isReadOnly by mutableStateOf(false)
    /** Whether PDF backgrounds are embedded in the active tab's saved document. */
    var embedPdf by mutableStateOf(true)
    /** Whether undo is available. */
    var canUndo by mutableStateOf(false)
    /** Whether redo is available. */
    var canRedo by mutableStateOf(false)
    /** Whether there is an active element selection. */
    var hasSelection by mutableStateOf(false)
    /**
     * The active selection's box in this canvas's own view px, or null when nothing is selected.
     * Republished by the surface whenever the selection or the view moves, and used to float the
     * contextual action bar next to what is selected.
     */
    var selectionRect by mutableStateOf<android.graphics.RectF?>(null)
    /** Monotonic tick bumped whenever a selection box or live canvas transform updates. */
    var selectionLiveTick by mutableIntStateOf(0)
    /** Whether there is an active PDF text selection on this pane. */
    var hasTextSelection by mutableStateOf(false)
    /**
     * The PDF text selection's box in this canvas's own view px, or null when nothing is selected.
     * Republished by the surface whenever the range or the view moves, and used to float the Copy bar
     * beside the words instead of on the pane's bottom edge.
     */
    var textSelectionRect by mutableStateOf<android.graphics.RectF?>(null)
    /**
     * The washed line bands of that selection, in view px and in reading order — what the action bar hangs
     * from, one band per line, exactly as the page is painted.
     */
    var textSelectionSpans by mutableStateOf<List<android.graphics.RectF>>(emptyList())
    /** The band under the selection's focus end (the reader's finger), or null when it cannot be mapped. */
    var textSelectionActiveSpan by mutableStateOf<android.graphics.RectF?>(null)
    /**
     * Where that selection is in its life: absent, still being made, or settled. Only a settled range shows
     * the action bar — see [com.mobixournal.render.PdfTextActionPhase].
     */
    var textSelectionPhase by mutableStateOf(com.mobixournal.render.PdfTextActionPhase.ABSENT)
    /** Focus-handle screen target to avoid overlapping the floating bar. */
    var textSelectionFocusHandle by mutableStateOf<com.mobixournal.render.PdfBarBox?>(null)
    /** Quick-pick per-style palette remembered across PDF text selections. */
    var pdfAnnotationPalette by mutableStateOf(com.mobixournal.render.PdfAnnotationPalette())
    /** Tapped existing PDF annotation currently being edited inline, or null. */
    var activePdfAnnotation by mutableStateOf<com.mobixournal.render.PdfAnnotationOverlay?>(null)
    /**
     * Whether a direct selection attempt found no words — a long press on a scan, a page still being read, or a
     * read that failed. The availability pill is shown while it is true, so the entry explains itself; a
     * successful selection or a page change clears it.
     */
    var pdfTextEntryMissed by mutableStateOf(false)
    /** Whether there is content on the clipboard (cut or copied selection/pages). */
    var hasClipboard by mutableStateOf(false)
    /** Whether a released background-select region is waiting to be copied or cut. */
    var hasBackgroundRegion by mutableStateOf(false)
    /** Whether the search bar is open. */
    var searchOpen by mutableStateOf(false)
    /** Current search query text. */
    var searchQuery by mutableStateOf("")
    /** Current match index (1-based) in the search results. */
    var searchCurrent by mutableIntStateOf(0)
    /** Total number of search matches found. */
    var searchTotal by mutableIntStateOf(0)
    /** Whether handwriting AI recognition is currently indexing the document. */
    var searchIndexing by mutableStateOf(false)
    /** Current indexing progress message (e.g. "Processing page 1 of 3..."). */
    var searchIndexingProgress by mutableStateOf<String?>(null)
    /**
     * The lines of the live pen-diagnostics log, oldest first, while [EditorUiState.penDiagnostics]
     * is on (see `PenInputLog`). Filled by the canvas as events arrive.
     */
    var penDebugLines by mutableStateOf<List<String>>(emptyList())
    /** List of visible layers on the current page. */
    var layers by mutableStateOf<List<LayerInfo>>(emptyList())
    /** Background style of the current page (plain/lined/ruled/graph/dotted), or null for PDF backgrounds. */
    var backgroundStyle by mutableStateOf<String?>(null)
    var backgroundColor by mutableStateOf(DEFAULT_PAGE_COLOR)

    /** The visible page's ruling parameters (desktop's `<background config=…>`), or null. */
    var backgroundConfig by mutableStateOf<String?>(null)
    /** The open document's page bookmarks, in page order (see [PageBookmarks]). */
    var bookmarks by mutableStateOf<List<PageBookmark>>(emptyList())

    /** Identity used by the inline navigator to keep each document's reading session separate. */
    internal var navigationDocumentKey by mutableStateOf("")
    /** Retained across immersive view and focus changes as well as opening/closing the lane. */
    internal val navigationSessions = mutableMapOf<String, ContentsSession>()
    /**
     * The backing PDF's Contents tree, or null when there is no PDF (or it carries no outline).
     * Extracted off the UI thread once the file is opened, so it lands a moment after the pages do.
     */
    var outline by mutableStateOf<PdfOutline?>(null)
    /**
     * Adopt an edited bookmark list: assign it and persist it against the document this pane is
     * showing. Wired by `EditorScreen`, which owns the store and the document key — the toolbar and
     * the dialogs here only say *what* the list became, never where it is kept.
     */
    var onBookmarksChange: ((List<PageBookmark>) -> Unit)? = null
    /** The bookmarked page indices and their colours, for the canvas's page flags. */
    val bookmarkedPages: Map<Int, Int> get() = bookmarks.associate { it.page to it.color }
    /** Whether an active spline draft is being placed on this pane. */
    var hasSplineDraft by mutableStateOf(false)
    /** Page size as (widthPt, heightPt) in points, or null when unavailable. */
    var pageSize by mutableStateOf<Pair<Double, Double>?>(null)
    /** Monotonically increasing version counter bumped whenever a new document is loaded into the canvas. */
    var documentVersion by mutableIntStateOf(0)
}
