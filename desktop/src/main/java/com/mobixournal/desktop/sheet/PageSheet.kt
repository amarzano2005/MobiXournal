package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.inksByPackets
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.PenContactStream
import com.mobixournal.desktop.ink.PenPacketPan
import com.mobixournal.desktop.ink.PenPacketSource
import com.mobixournal.desktop.ink.PenPacketStrokes
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.audio.DesktopKaraoke
import com.mobixournal.desktop.io.DesktopPdfAnnotationEdit
import com.mobixournal.desktop.io.pdfTextCopyUi
import com.mobixournal.desktop.shell.DesktopDiagnostics
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.PointerOwnership
import com.mobixournal.desktop.tools.TextBoxUi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextMeasurer
import com.mobixournal.desktop.settings.LocalNavigationState
import com.mobixournal.format.model.Page
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.ShapeRecognition

/**
 * The page inside the box the canvas measured: the tablet's packets first (they draw their own stroke),
 * then the sheet's canvas, which paints the page and takes the Compose pointer.
 *
 * Split out of [PageCanvas] rather than inlined: the canvas keeps the state a page needs, this keeps the
 * two children that spend it, which is the hundred-line rule `SourceStructureTest` enforces.
 */
@Composable
internal fun PageSheet(
    tab: DesktopTab,
    page: Page,
    sheet: SheetLayout,
    tool: DesktopTool,
    ink: DesktopInk, eraserWidth: Float = com.mobixournal.design.PenPalette.DEFAULT_ERASER_WIDTH,
    shapeInk: DesktopInk,
    /** The highlighter's own ink, whatever tool is in hand: what *Highlight* on a selection writes with. */
    highlightInk: DesktopInk = ink,
    circuitKind: ShapeKind,
    /** The triangle's and trapezoid's own answers, read by a figure drag. */
    figures: FigureShape = FigureShape(),
    recognition: ShapeRecognition = ShapeRecognition.OFF,
    recognitionSensitivity: Float = com.mobixournal.render.ShapeRecognizer.DEFAULT_SENSITIVITY,
    onPlaceLiving: (LivingSlot, Bounds, Double) -> Unit,
    onPlaceCircuit: ((ShapeKind, CircuitSpan, Double) -> Unit)?,
    text: TextBoxUi,
    onEditLiving: (() -> Unit)?,
    draft: SnapshotStateList<InkSample>,
    penDraft: SnapshotStateList<InkSample>,
    pen: PenContactStream?,
    pointer: PenPointer,
    sheetPicture: PagePicture,
    karaoke: DesktopKaraoke? = null,
    paintProbe: ((List<List<InkSample>>, Long) -> Unit)?,
    measurer: TextMeasurer,
    density: Float,
    panMode: Boolean,
    dialWheel: () -> Boolean, onDialWheel: ((Float, Float, Offset) -> Boolean)? = null,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    selectionBar: SelectionBarUi,
    origin: () -> Offset,
    extent: () -> Size,
    onViewport: (Viewport) -> Unit,
    onFit: (FitMode) -> Unit,
    onEdited: (Int) -> Unit,
    packets: PenPacketSource?,
    hud: HudUi = HudUi(),
    onFocusPane: () -> Unit = {},
    /** Reports the AWT cursor a text-box handle drag holds, or null when the gesture ends. */
    onTextDragCursor: (Int?) -> Unit = {},
) {
    PenPaths(
        tab = tab,
        tool = tool,
        ink = ink, eraserWidth = eraserWidth,
        sheet = sheet,
        panMode = panMode,
        density = density,
        draft = penDraft,
        pointer = pointer,
        origin = origin,
        extent = extent,
        onViewport = onViewport,
        onEdited = onEdited,
        recognition = recognition, recognitionSensitivity = recognitionSensitivity,
        defaultFigureAspectLock = figures.defaultAspectLock, snapToGrid = figures.snapToGrid,
        packets = packets, hud = hud, onFocusPane = onFocusPane,
    )
    val navigation = LocalNavigationState.current
    val scroller = rememberSmoothScroller()
    DisposableEffect(tab) { onDispose { scroller.cancel() } }
    val wheelMod = pageWheelModifier(tab, sheet, dialWheel, density, navigation, scroller, onFit, onViewport, pointer.edge, onDialWheel)
    Box(Modifier.fillMaxSize().clipToBounds().then(wheelMod)) {
        SheetCanvas(
            tab = tab, page = page, sheet = sheet, tool = tool, ink = ink, eraserWidth = eraserWidth,
            shapeInk = shapeInk, circuitKind = circuitKind, figures = figures,
            recognition = recognition, recognitionSensitivity = recognitionSensitivity,
            onPlaceLiving = onPlaceLiving, onPlaceCircuit = onPlaceCircuit,
            onTextPress = text.onPress, hasOpenTextBox = text.box != null, onDismissText = text.onDismissOutside,
            editingText = text.box?.editing, onEditLiving = onEditLiving,
            draft = draft, penDraft = penDraft, pen = pen, pointer = pointer,
            sheetPicture = sheetPicture, karaoke = karaoke, paintProbe = paintProbe,
            measurer = measurer, density = density, panMode = panMode,
            dialWheel = dialWheel, onDialWheel = onDialWheel, onLiveDrag = onLiveDrag,
            onViewport = onViewport, onFit = onFit, onEdited = onEdited,
            hud = hud, hasPacketSource = packets != null, navigation = navigation, scroller = scroller,
        )
        SheetOverlaysOf(tab, text, sheet, density, selectionBar, extent, highlightInk, shapeInk, onEdited, onViewport, pointer.liveSelection.value?.region?.bounds, onTextDragCursor)
    }
}

/** Attach page wheel scrolling at the enclosing Box so wheel scroll and Ctrl+wheel zoom work inside an active TextBoxHost. */
private fun pageWheelModifier(
    tab: DesktopTab,
    sheet: SheetLayout,
    dialWheel: () -> Boolean,
    density: Float,
    navigation: com.mobixournal.desktop.settings.DesktopNavigationState,
    scroller: SmoothScroller,
    onFit: (FitMode) -> Unit,
    onViewport: (Viewport) -> Unit,
    edge: EdgeBumpState,
    onDialWheel: ((Float, Float, Offset) -> Boolean)?,
): Modifier = if (PointerOwnership.pageIsLive) {
    Modifier.pageWheelScroll(
        tab = tab, sheet = sheet, dialWheel = dialWheel, density = density,
        navigation = navigation, scroller = scroller, onFit = onFit,
        onViewport = onViewport, edge = edge, onDialWheel = onDialWheel,
    )
} else {
    Modifier
}

/**
 * What floats over the sheet — the Text field and the selection's bar — in the page's own mapping.
 *
 * A named composable because the page's own layout is already the canvas and this is the one piece that is not
 * a surface of the page: it reads the mapping rather than taking part in it.
 */
@Composable
private fun SheetOverlaysOf(
    tab: DesktopTab,
    text: TextBoxUi,
    sheet: SheetLayout,
    density: Float,
    selectionBar: SelectionBarUi,
    extent: () -> Size,
    highlightInk: DesktopInk,
    penInk: DesktopInk,
    onEdited: (Int) -> Unit,
    onViewport: (Viewport) -> Unit,
    liveSelectionBounds: Bounds? = null,
    onTextDragCursor: (Int?) -> Unit = {},
) {
    val pdfPalettes = com.mobixournal.desktop.io.LocalDesktopPdfPalettes.current
    SheetOverlays(
        text = text,
        zoom = sheet.zoom,
        density = density,
        offsetX = sheet.viewport.offsetX,
        offsetY = sheet.viewport.offsetY,
        selectionBounds = liveSelectionBounds ?: tab.selection?.bounds,
        selectionBar = selectionBar,
        canvas = extent(),
        viewW = sheet.viewW,
        viewH = sheet.viewH,
        pageW = sheet.pageW,
        pageH = sheet.pageH,
        viewport = sheet.viewport,
        onViewport = onViewport,
        pdfText = pdfTextCopyUi(
            tab, highlightInk.colour, penInk, onEdited,
            penPalette = pdfPalettes.pen,
            highlighterPalette = pdfPalettes.highlighter,
        ),
        pdfAnnotationEdit = DesktopPdfAnnotationEdit.editUi(
            tab, onEdited,
            penPalette = pdfPalettes.pen,
            highlighterPalette = pdfPalettes.highlighter,
        ),
        chrome = sheet.chrome,
        onDragCursor = onTextDragCursor,
    )
}

/**
 * The tablet's **two packet paths**, composed for the slots each owns.
 *
 * A slot whose product is not ink draws it from the Compose drag, so the pen's packets must not take the
 * pen under it: the stroke path is composed only for the slots that lay ink down or rub it out, and the
 * rule is stated (and tested) where a contact on the glass with Line or Vertical space picked draws no ink
 * and still runs its drag. The **hand** is the other half — its pan comes from the same packets, because
 * Windows' copy of this pen is coalesced — and neither path inks, so one contact is claimed exactly once:
 * a held Space takes the packets from the stroke path even when a pen is the picked slot.
 */
@Composable
private fun PenPaths(
    tab: DesktopTab,
    tool: DesktopTool,
    ink: DesktopInk, eraserWidth: Float = com.mobixournal.design.PenPalette.DEFAULT_ERASER_WIDTH,
    sheet: SheetLayout,
    panMode: Boolean,
    density: Float,
    draft: SnapshotStateList<InkSample>,
    pointer: PenPointer,
    origin: () -> Offset,
    extent: () -> Size,
    onViewport: (Viewport) -> Unit,
    onEdited: (Int) -> Unit,
    recognition: ShapeRecognition = ShapeRecognition.OFF,
    recognitionSensitivity: Float = com.mobixournal.render.ShapeRecognizer.DEFAULT_SENSITIVITY,
    defaultFigureAspectLock: Boolean = false,
    snapToGrid: Boolean = false,
    packets: PenPacketSource?,
    /** The pen-tip ring: while it is up the packets answer it and never the page. */
    hud: HudUi = HudUi(),
    onFocusPane: () -> Unit = {},
) {
    // A surface over the page owns the pointer: no packet may ink or pan behind a dialog, popup or
    // Settings while it is up (PointerOwnership).
    val live = PointerOwnership.pageIsLive
    // A held **Space** is the hand's pan with any slot picked, so it takes the packets away from the
    // stroke path: a pen that inked while Space was down would draw a line across the page it is
    // scrolling.
    if (live && tool.inksByPackets() && !panMode) {
        PenPacketStrokes(
            tab = tab,
            tool = tool,
            ink = ink, eraserWidth = eraserWidth,
            density = density,
            pageW = sheet.pageW,
            pageH = sheet.pageH,
            viewport = sheet.viewport,
            draft = draft,
            onEdited = onEdited,
            origin = origin,
            extent = extent,
            owns = pointer.owns,
            hover = pointer.hover,
            penAtNanos = pointer.atNanos,
            bands = pointer.pdfBands,
            // The stroke path is told about the ring so a tip that lands on a face commits it and lays no
            // ink on the sheet beneath — the pen's own packets are the one path the ring cannot see.
            hud = hud,
            recognition = recognition,
            recognitionSensitivity = recognitionSensitivity,
            defaultFigureAspectLock = defaultFigureAspectLock,
            snapToGrid = snapToGrid,
            shapeSnapGuide = pointer.shapeSnapGuide,
            packets = packets,
            onFocusPane = onFocusPane,
        )
    }
    DesktopDiagnostics.panSource(packets != null && live)
    if (live && packets != null && (tool == DesktopTool.HAND || panMode)) {
        PenPacketPan(
            // Read live at each batch, through the painter's own derivation, so a pan carries on from
            // where the sheet actually is (`SheetLayout.liveViewport`).
            viewport = { sheet.liveViewport(tab.viewport) },
            pageW = sheet.pageW,
            pageH = sheet.pageH,
            viewW = sheet.viewW,
            viewH = sheet.viewH,
            density = density,
            onViewport = onViewport,
            owns = pointer.owns,
            edge = pointer.edge,
            packets = packets,
            origin = origin,
            extent = extent,
            onFocusPane = onFocusPane,
        )
    }
}

/**
 * The measured box the sheet is drawn in: the page — or the reason it could not be read — and the sheet's
 * own children. Below the canvas's own layout, above nothing it needs to decide, so `PageCanvas` stays the
 * state a page needs.
 */
@Composable
internal fun BoxWithConstraintsScope.CanvasBox(
    tab: DesktopTab,
    page: Result<Page>,
    tool: DesktopTool,
    ink: DesktopInk, eraserWidth: Float = com.mobixournal.design.PenPalette.DEFAULT_ERASER_WIDTH,
    shapeInk: DesktopInk,
    highlightInk: DesktopInk = ink,
    circuitKind: ShapeKind,
    /** The triangle's and trapezoid's own answers, read by a figure drag. */
    figures: FigureShape = FigureShape(),
    recognition: ShapeRecognition = ShapeRecognition.OFF,
    recognitionSensitivity: Float = com.mobixournal.render.ShapeRecognizer.DEFAULT_SENSITIVITY,
    placeLiving: (LivingSlot, Bounds, Double) -> Unit,
    /** The shell's commit for a circuit drag, or null to place the family's default here. */
    placeCircuit: ((ShapeKind, CircuitSpan, Double) -> Unit)?,
    text: TextBoxUi,
    onEditLiving: (() -> Unit)?,
    draft: SnapshotStateList<InkSample>,
    penDraft: SnapshotStateList<InkSample>,
    pen: PenContactStream?,
    pointer: PenPointer,
    sheetPicture: PagePicture,
    /** The karaoke driver, while a clip sounds — the sheet is then painted per stroke. */
    karaoke: DesktopKaraoke? = null,
    paintProbe: ((List<List<InkSample>>, Long) -> Unit)?,
    measurer: TextMeasurer,
    density: Float,
    panMode: Boolean,
    dialWheel: () -> Boolean, onDialWheel: ((Float, Float, Offset) -> Boolean)? = null,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    selectionBar: SelectionBarUi,
    origin: () -> Offset,
    extent: () -> Size,
    onViewport: (Viewport) -> Unit,
    onFit: (FitMode) -> Unit,
    onEdited: (Int) -> Unit,
    packets: PenPacketSource?,
    /** The room the floating strips take, so a fitted page is framed beside them (`ChromeInset`). */
    chrome: ChromeInset,
    /** The pen-tip ring: up or not, what it holds, and that its press is never the page's. */
    hud: HudUi = HudUi(),
    onFocusPane: () -> Unit = {},
    /** Reports the AWT cursor a text-box handle drag holds, or null when the gesture ends. */
    onTextDragCursor: (Int?) -> Unit = {},
) {
    val viewW = maxWidth.value
    val viewH = maxHeight.value
    val loaded = page.getOrNull()
    if (loaded == null) {
        PageReadFailure(page.exceptionOrNull()?.message)
        return
    }
    PageSheet(
        tab = tab,
        page = loaded,
        sheet = sheetLayout(tab, loaded, viewW, viewH, chrome),
        tool = tool,
        ink = ink, eraserWidth = eraserWidth,
        shapeInk = shapeInk,
        highlightInk = highlightInk,
        circuitKind = circuitKind,
        figures = figures,
        recognition = recognition,
        recognitionSensitivity = recognitionSensitivity,
        onPlaceLiving = placeLiving,
        onPlaceCircuit = placeCircuit,
        text = text,
        onEditLiving = onEditLiving,
        draft = draft,
        penDraft = penDraft,
        pen = pen,
        pointer = pointer,
        sheetPicture = sheetPicture,
        karaoke = karaoke,
        paintProbe = paintProbe,
        measurer = measurer,
        density = density,
        panMode = panMode,
        dialWheel = dialWheel, onDialWheel = onDialWheel,
        onLiveDrag = onLiveDrag,
        selectionBar = selectionBar,
        origin = origin,
        extent = extent,
        onViewport = onViewport,
        onFit = onFit,
        onEdited = onEdited,
        packets = packets,
        hud = hud,
        onFocusPane = onFocusPane,
        onTextDragCursor = onTextDragCursor,
    )
}
