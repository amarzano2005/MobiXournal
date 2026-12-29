package com.mobixournal.desktop.shell
import com.mobixournal.desktop.sheet.placeCircuit
import com.mobixournal.desktop.ink.ColourEditorTarget
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.DialHudOverlay
import com.mobixournal.desktop.ink.TabletInk
import com.mobixournal.desktop.ink.TabletWintab
import com.mobixournal.desktop.ink.dialHost
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.PdfIndexLoader
import com.mobixournal.desktop.io.saveOrPick
import com.mobixournal.render.PdfOutlineSeeding
import com.mobixournal.desktop.settings.FocusDeckDock
import com.mobixournal.desktop.settings.InspectorPolicy
import com.mobixournal.desktop.settings.LocalNavigationState
import com.mobixournal.desktop.settings.RailSide
import com.mobixournal.desktop.settings.SidebarPolicy
import com.mobixournal.desktop.ink.DialHudReading
import com.mobixournal.desktop.ink.DialNotchAccumulator
import com.mobixournal.desktop.sheet.DesktopShapeCandidatesBar
import com.mobixournal.desktop.sheet.HudUi
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.sheet.DesktopPagePrefetch
import com.mobixournal.desktop.sheet.PageCanvas
import com.mobixournal.desktop.sheet.SelectionAction
import com.mobixournal.desktop.sheet.SelectionBarUi
import com.mobixournal.desktop.sheet.restyleSelection
import com.mobixournal.desktop.sheet.selectionBarUi
import com.mobixournal.desktop.tools.DesktopTextBox
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.InkActions
import com.mobixournal.desktop.tools.InspectorLane
import com.mobixournal.desktop.tools.TextBoxUi
import com.mobixournal.desktop.tools.resized
import com.mobixournal.desktop.tools.selectTool

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mobixournal.format.model.LineStyle
import com.mobixournal.desktop.shell.search.showSearchHit

/**
 * The document's half of the window: the sidebar in its lane, the tool strips in theirs, and the page.
 *
 * It is a separate composable because it is the **layout** and nothing else — every value it draws comes
 * from [state] and every gesture goes back through it, so the shell file keeps the state and the commands
 * (`SourceStructureTest` keeps both it and this one small).
 *
 * **The strips take a lane, as they do on the tablet** (decision 2026-10-28). The rail stands in a band down
 * the edge `RailSide` names and the ribbon in a band under the header; the canvas is handed what is left,
 * so the page can never be under a bar. The bands are the header's material (`bandSurface`), and each one
 * carries the tablet's own capsule — a pane of glass with a rim and a lift — standing *in* the band. Earlier
 * (2026-10-26) the strips were panes of glass lying **over** the sheet, which left the canvas full width and
 * the page running behind them; that is not how the tablet draws its rail, and one window is not a second
 * design language. The capsules are opaque to the pointer — their slots' input and their own scroll pane
 * claim every press that starts on them — so a drag begun on a strip is never a stroke drawn beneath it.
 */
/**
 * The canvas keeps **no shade of its own** on the bands' edges any more: every docked band ends in the same
 * 1 dp `bandDivider` hairline, on all four sides — including the bottom edge above the status bar, which had
 * no line at all while the other three were shaded. Two edge recipes in one window read as damage rather than
 * depth (`docs/desktop-workstation.md` §2).
 */

@Composable
internal fun PageWorkspace(
    state: DesktopShellState,
    tab: DesktopTab,
    tablet: DesktopTablet?,
    onSavePicker: () -> Unit = {},
    onExportPdfPicker: () -> Unit = {},
    onInsertImagePicker: () -> Unit = {},
) {
    val inFocusMode = state.prefs.focusMode && state.active != null
    CompositionLocalProvider(LocalNavigationState provides state.prefs.navigation) {
        Row(Modifier.fillMaxSize()) {
            // Docked bands snap without layout animations (`docs/interface-contract.md` §7), avoiding
            // continuous canvas reflow and refit churn on every toggle.
            if (!inFocusMode && state.sidebarVisible) {
                WorkspaceSidebar(state, tab)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!inFocusMode) {
                    Header(
                        tabs = state.tabs,
                        saving = state.isSaving,
                        onActivate = { index -> state.tabs.activate(index) },
                        onClose = { index -> state.requestCloseTab(index) },
                        onCloseOthers = { index -> state.requestCloseOtherTabs(index) },
                        onSaveTab = { index ->
                            state.tabs.activate(index)
                            state.saveOrPick(onSavePicker)
                        },
                        onSaveAsTab = { index ->
                            state.tabs.activate(index)
                            onSavePicker()
                        },
                        onExportPdfTab = { index ->
                            state.tabs.activate(index)
                            onExportPdfPicker()
                        },
                        onMove = { from, to -> state.tabs.move(from, to) },
                        onNew = { state.newDocument() },
                    )
                }
                WorkspaceCanvas(state, tab, tablet, onSavePicker, onInsertImagePicker, Modifier.weight(1f).fillMaxWidth())
            }
            if (state.prefs.inspectorPolicy != InspectorPolicy.NEVER) {
                InspectorLane(state = state, tab = tab)
            }
        }
    }
}

@Composable
private fun WorkspaceCanvas(
    state: DesktopShellState,
    tab: DesktopTab,
    tablet: DesktopTablet?,
    onSavePicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inFocusMode = state.prefs.focusMode && state.active != null
    Box(modifier) {
        // The PDF's text layer and Contents, read once per file off the UI thread and published
        // on the tab: the selection, the magnetic highlighter and the sidebar all read it there.
        PdfIndexLoader(tab)
        DesktopPagePrefetch(tab)
        syncShapePrefs(tab, state)
        PageCanvas(
            tab = tab,
            panMode = state.panMode,
            tool = state.tools.current,
            ink = state.pageInk,
            shapeInk = state.shapeInk,
            highlightInk = state.highlightInk,
            circuitKind = state.activeCircuitKind,
            figures = state.prefs.figures.shape.copy(defaultAspectLock = state.prefs.figures.defaultAspectLock),
            recognition = state.prefs.figures.recognition,
            recognitionSensitivity = state.prefs.figures.recognitionSensitivity,
            onPlaceLiving = { slot, bounds, widthPt -> state.placeOrAsk(tab, slot, bounds, widthPt) },
            onPlaceCircuit = { kind, span, widthPt -> state.placeCircuit(tab, kind, span, widthPt) },
            onEditLiving = { state.runSelection(SelectionAction.EDIT) },
            text = TextBoxUi(
                box = state.textBox.box,
                onPress = { x, y, pageW, pageH ->
                    state.textBox.begin(tab, x, y, pageW, pageH, state.ink, state::edited)
                },
                onChange = { text -> state.textBox.change(text) },
                onMoveBy = { dx, dy -> state.textBox.moveBy(dx, dy) },
                onResizeWidth = { w -> state.textBox.resizeWidth(w) },
                onResizeFromLeft = { dx -> state.textBox.resizeFromLeft(dx) },
                onResizeFromTop = { dy -> state.textBox.resizeFromTop(dy) },
                onResizeHeight = { h -> state.textBox.resizeHeight(h) },
                onBold = { state.textBox.toggleBold() },
                onItalic = { state.textBox.toggleItalic() },
                onUnderline = { state.textBox.toggleUnderline() },
                onInkColor = { argb -> state.textBox.setInkColor(argb) },
                onHighlight = { argb -> state.textBox.setHighlightColor(argb) },
                onAlign = { align -> state.textBox.setAlign(align) },
                onCommit = { state.textBox.commit(tab, state::edited) },
                onDismissOutside = { state.textBox.dismissOutside(tab, state::edited) },
            ),
            pen = tablet?.pen,
            packets = tablet?.packets,
            dialWheel = { tablet?.dialWheelRecently() == true },
            onDialWheel = { dx, dy, anchorDp -> handleDialWheel(state, tab, tablet, dx, dy, anchorDp) },
            onLiveDrag = { cancel -> state.liveDrag = cancel },
            selectionBar = selectionBarFor(state, tab),
            onViewport = { tab.viewport = it },
            onFit = { tab.fit = it },
            onEdited = { index ->
                state.thumbnails[tab.key]?.remove(index)
                state.noteEdit()
            },
            modifier = Modifier.fillMaxSize(),
            hud = HudUi(
                open = { state.ring.open },
                onPress = { x, y, density -> state.ring.press(x, y, density) },
                slots = state.ring.slots,
                onPointerAt = { at, density -> state.ring.notePointer(at, density) },
                onBounds = state.ring::noteBounds,
                pressHeld = { state.ring.pressHeld },
                onRelease = { state.ring.release() },
            ),
        )
        com.mobixournal.desktop.math.MathGhostOverlay(state, tab)
        DesktopShapeCandidatesBar(
            state = tab.shapeCandidates,
            dismissKey = state.tools.current to tab.page,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (inFocusMode && state.prefs.focus.dock == FocusDeckDock.BOTTOM) 56.dp else 14.dp),
        )
        DesktopFocusOverlay(
            state = state,
            tab = tab,
            onSavePicker = onSavePicker,
            onInsertImagePicker = onInsertImagePicker,
        )
        DialHudOverlay(tablet?.dialHud)
    }
}

/**
 * The page sidebar, in the lane it takes beside the canvas.
 *
 * A named composable rather than six inline lambdas: the row reads as the objects it arranges, and the
 * commands the sidebar runs — the page pick, the two drags, the deletes — are written once here.
 */
@Composable
private fun WorkspaceSidebar(state: DesktopShellState, tab: DesktopTab) {
    PageSidebar(
        tab = tab,
        cache = state.thumbnails.getOrPut(tab.key) { mutableMapOf() },
        onSelectPage = { index -> selectPage(tab, index) },
        // The row's own delete: one page, one undo step, and the document's PDF reference kept when the
        // page it lived on is the one dropped.
        onRemovePage = { index -> state.removePageAt(index) },
        // A thumbnail dragged onto another row: one undo step, the same command the Pages menu runs.
        onMovePage = { from, to -> state.movePage(from, to) },
        // A drag on one of the picked rows carries the whole pick, as one block and one undo step.
        onMovePages = { pages, target -> state.movePages(pages, target) },
        // The selection bar's delete: every picked page, with the PDF reference kept.
        onRemovePages = { pages -> state.removePages(pages) },
        // The `+` row in the list: a blank sheet after the page it follows, one undo step.
        onInsertPage = { index -> state.insertPageAt(index, before = false) },
        onInsertPageBefore = { index -> state.insertPageAt(index, before = true) },
        // The pick's clipboard, beside Delete: pages, in one undo step each way.
        onCopyPages = { state.copyPickedPages() },
        onCutPages = { state.cutPickedPages() },
        onPastePages = { state.pastePages() },
        canPastePages = !state.pagesSection.pageClipboard.isEmpty,
        // A row of the search results: that match becomes the one in view, and its page the page on screen.
        onSearchHit = { index -> state.showSearchHit(index) },
        onManagePages = { state.pagesSection.openRange() },
        onOpenPageSetup = { state.openPageSetup(PageSetupSection.PAPER) },
        sizing = state.sidebar.sizing,
        layers = state.layersSection.menuActions(),
        onDuplicatePage = { index -> state.duplicatePage(index) },
        // The Contents section's three edits: a row on the page in view, a retitle, a removal — one undo step
        // each, through the same commands the Pages section runs.
        contentsEdits = ContentsEdits(
            add = { title, page ->
                state.pagesSection.addBookmark(title, tab.pdfIndex?.outline?.let(PdfOutlineSeeding::tree), page)
            },
            rename = { id, title -> state.pagesSection.renameBookmark(id, title) },
            remove = { id -> state.pagesSection.deleteBookmark(id) },
            move = { id, delta -> state.pagesSection.moveBookmark(id, delta) },
        ),
        // A page's thumbnail is re-painted after the edits go quiet, not per stroke.
        revision = state.thumbnailRevision,
    )
}

/** The colour capsule's verbs, as the strips' one action set — built from the shell, not from a copy. */
internal fun DesktopShellState.inkActions(
    onLineStyle: (LineStyle) -> Unit = {},
): InkActions = InkActions(
    onColour = ::pickColour,
    onWidth = ::pickWidth,
    onLineStyle = onLineStyle,
    onEditCustom = { editColour(ColourEditorTarget.CUSTOM) },
    onEditSwatch = { index -> inkState.editPaletteSwatch(index) },
    onEyedropper = { eyedropper.start(onPicked = { colour -> pickColour(colour) }) },
    onAddColour = { editColour(ColourEditorTarget.NEW) },
)

private val SELECTION_TOOLS = setOf(DesktopTool.MARQUEE, DesktopTool.LASSO)

private fun syncShapePrefs(tab: DesktopTab, state: DesktopShellState) {
    val figs = state.prefs.figures
    tab.shapeCalibration = figs.shapeCalibration
    tab.onCalibrationFeedback = figs::recordCalibration
    tab.shapeSnapToGrid = figs.shape.snapToGrid
    tab.shapeRecognitionSensitivity = figs.recognitionSensitivity
    tab.shapeDefaultAspectLock = figs.defaultAspectLock
}

private fun handleDialWheel(
    state: DesktopShellState,
    tab: DesktopTab,
    tablet: DesktopTablet?,
    dx: Float,
    dy: Float,
    anchorDp: androidx.compose.ui.geometry.Offset,
): Boolean {
    val stamp = tablet?.consumeDialWheel(dx, dy)
    if (stamp?.isDial != true) return false
    if (tab.shapeCandidates.hasCandidates) {
        val steps = kotlin.math.round(stamp.notches.toDouble()).toInt().takeIf { it != 0 }
            ?: if (stamp.notches > 0f) 1 else -1
        val label = tab.shapeCandidates.step(if (steps > 0) 1 else -1)
        if (label != null) tablet.dialHud.show(DialHudReading("Shape", label))
        return true
    }
    val reading = tablet.dialEngine.onRawWheelNotches(
        rawNotches = stamp.notches,
        config = state.prefs.dial.asConfig(),
        anchorDp = anchorDp.x to anchorDp.y,
        zoomStepWheel = state.prefs.navigation.zoomStepWheel,
        scrollStepDp = state.prefs.navigation.scrollStepDp,
        host = state.dialHost(),
    )
    tablet.dialHud.show(reading)
    return true
}

internal fun selectionBarFor(state: DesktopShellState, tab: DesktopTab): SelectionBarUi {
    val onlyHighlighters = com.mobixournal.desktop.sheet.selectionIsHighlighterOnly(tab)
    return selectionBarUi(
        tab = tab,
        clipboard = state.clipboard,
        selectTool = state.tools.current in SELECTION_TOOLS,
        palette = if (onlyHighlighters) state.highlighterPalette else state.penPalette,
        onPickColour = { colour ->
            restyleSelection(tab, colour = colour) { index -> state.edited(tab, index) }
        },
        widthSlots = if (onlyHighlighters) {
            com.mobixournal.design.PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS
        } else {
            com.mobixournal.design.PenPalette.DEFAULT_WIDTHS
        },
        onPickWidth = { width ->
            restyleSelection(
                tab, widthPt = width.toDouble(), scaleHighlighter = !onlyHighlighters,
            ) { index -> state.edited(tab, index) }
        },
        supportsLineStyle = !onlyHighlighters && com.mobixournal.desktop.sheet.selectionSupportsLineStyle(tab),
        inspectorOpen = state.editingLiving != null || state.pendingPlacement != null,
        onPickLineStyle = { style ->
            restyleSelection(tab, lineStyle = style) { index -> state.edited(tab, index) }
        },
        onAction = { action -> state.runSelection(action) },
    )
}

internal class DesktopSidebar {
    val sizing = SidebarSizing()
    private val choices = java.util.WeakHashMap<DesktopTab, Boolean>()
    private var revision by mutableStateOf(0)

    fun shows(tab: DesktopTab?, policy: SidebarPolicy = SidebarPolicy.DEFAULT): Boolean {
        if (policy == SidebarPolicy.NEVER) return false
        @Suppress("UNUSED_EXPRESSION")
        revision
        val chosen = if (tab != null) choices[tab] else null
        if (chosen != null) return chosen
        return if (policy == SidebarPolicy.ALWAYS) true else pageListWorthShowing(tab?.pageCount)
    }

    fun toggle(tab: DesktopTab?, policy: SidebarPolicy = SidebarPolicy.DEFAULT) {
        if (tab == null) return
        choices[tab] = !shows(tab, policy)
        revision++
    }
}

internal fun pageListWorthShowing(pageCount: Int?): Boolean = (pageCount ?: 0) > 1
