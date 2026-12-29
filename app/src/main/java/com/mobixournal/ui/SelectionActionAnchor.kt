package com.mobixournal.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.render.beautifySelection
import com.mobixournal.render.canToggleSelectionAspectLock
import com.mobixournal.render.selectionHasBeautifiableStrokes
import com.mobixournal.render.clearSelection
import com.mobixournal.render.copySelection
import com.mobixournal.render.cutSelection
import com.mobixournal.render.deleteSelection
import com.mobixournal.render.duplicateSelection
import com.mobixournal.render.isSelectionAspectLocked
import com.mobixournal.render.pasteClipboard
import com.mobixournal.render.restyleSelection
import com.mobixournal.render.selectionIsHighlighterOnly
import com.mobixournal.render.selectionStyleSummary
import com.mobixournal.render.setSelectionAspectLocked
import com.mobixournal.render.singleSelectedCircuit
import com.mobixournal.render.singleSelectedMathBlock
import com.mobixournal.render.singleSelectedTexImage
import com.mobixournal.render.singleSelectedPlot
import com.mobixournal.render.singleSelectedShape
import com.mobixournal.render.addSplineMidpointNode
import com.mobixournal.render.removeSplineNode
import com.mobixournal.render.singleSelectedSpline
import com.mobixournal.render.singleSelectedStroke
import com.mobixournal.render.singleSelectedTable
import com.mobixournal.render.singleSelectedText
import com.mobixournal.render.singleSelectedTextPage
import com.mobixournal.render.storedAspectLocked
import com.mobixournal.render.toggleSplineClosed
import com.mobixournal.render.toggleSplineNodeSmooth
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import kotlin.math.roundToInt

private data class SelectionBarCapabilities(
    val canEditShape: Boolean = false,
    val canEditPlot: Boolean = false,
    val canEditTable: Boolean = false,
    val canEditCircuit: Boolean = false,
    val canEditMathBlock: Boolean = false,
    val canEditSpline: Boolean = false,
    val canEditText: Boolean = false,
    val splineCanRemoveNode: Boolean = false,
    val splineCanToggleClosed: Boolean = false,
    val splineClosed: Boolean = false,
    val canToggleAspectLock: Boolean = false,
    val canBeautify: Boolean = false,
)

private fun currentSelectionCapabilities(
    pane: PaneState,
    surface: com.mobixournal.render.DrawingSurfaceView?,
): SelectionBarCapabilities? = if (pane.selectionRect != null) {
    val spline = surface?.singleSelectedSpline()
    SelectionBarCapabilities(
        canEditShape = surface?.singleSelectedShape() != null,
        canEditPlot = surface?.singleSelectedPlot() != null,
        canEditTable = surface?.singleSelectedTable() != null,
        canEditCircuit = surface?.singleSelectedCircuit() != null,
        canEditMathBlock = surface?.singleSelectedMathBlock() != null || surface?.singleSelectedTexImage() != null,
        canEditSpline = spline != null,
        canEditText = surface?.singleSelectedText() != null,
        splineCanRemoveNode = (spline?.nodes?.size ?: 0) > 2,
        splineCanToggleClosed = spline?.let { it.nodes.size >= 3 || it.closed } == true,
        splineClosed = spline?.closed == true,
        canToggleAspectLock = surface?.canToggleSelectionAspectLock() == true,
        canBeautify = surface?.selectionHasBeautifiableStrokes() == true,
    )
} else null

/** Gap between the floating action bar and the selection it belongs to. */
private val SELECTION_BAR_GAP = 10.dp

/** Smallest distance the floating action bar keeps from the canvas edges. */
private val SELECTION_BAR_MARGIN = 8.dp

/**
 * The element-selection action bar (cut / copy / paste / duplicate / recolour / width / delete),
 * floating against the selection instead of in a fixed corner of the screen: **below** it, since that
 * is the side the eye expects the controls of something to be on, and **above** it only when the
 * canvas runs out below (a selection at the foot of the page would otherwise push the bar off-screen).
 *
 * With no selection — but something on the clipboard, in a tool that can act on what a paste lands —
 * the same bar stands in at the **bottom centre** carrying Paste alone, rather than a second, separate
 * bar appearing for it. One bar, one place, whichever state the canvas is in.
 *
 * It is rendered by [EditorPaneView] **inside the canvas box** that hosts the surface, so the
 * selection box the surface reports — its own view px — maps to this composable's coordinates with
 * no further conversion, and in split view the bar lands on whichever pane holds the selection.
 */
private data class SelectionBarFrame(
    val gapPx: Int,
    val marginPx: Int,
    val safeLeftPx: Int,
    val safeTopPx: Int,
    val safeRightPx: Int,
    val safeBottomPx: Int,
    val maxWidthDp: androidx.compose.ui.unit.Dp,
) {
    fun offset(anchorX: Float, top: Float, bottom: Float, barSize: IntSize, canvasSize: IntSize): IntOffset =
        selectionBarOffset(
            anchorX = anchorX, selectionTop = top, selectionBottom = bottom,
            barSize = barSize, canvasSize = canvasSize, gapPx = gapPx, marginPx = marginPx,
            safeLeftPx = safeLeftPx, safeTopPx = safeTopPx, safeRightPx = safeRightPx, safeBottomPx = safeBottomPx,
        )
}

@Composable
private fun rememberSelectionBarFrame(
    safeInsets: PaddingValues,
    canvasSizePx: IntSize,
): SelectionBarFrame {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val gapPx = with(density) { SELECTION_BAR_GAP.roundToPx() }
    val marginPx = with(density) { SELECTION_BAR_MARGIN.roundToPx() }
    val safeLeftPx = with(density) { safeInsets.calculateStartPadding(layoutDirection).roundToPx() }
    val safeRightPx = with(density) { safeInsets.calculateEndPadding(layoutDirection).roundToPx() }
    val safeTopPx = with(density) { safeInsets.calculateTopPadding().roundToPx() }
    val safeBottomPx = with(density) { safeInsets.calculateBottomPadding().roundToPx() }
    val maxWidthDp = with(density) {
        (canvasSizePx.width - safeLeftPx - safeRightPx - 2 * marginPx).coerceAtLeast(0).toDp()
    }
    return SelectionBarFrame(gapPx, marginPx, safeLeftPx, safeTopPx, safeRightPx, safeBottomPx, maxWidthDp)
}

@Composable
fun SelectionActionAnchor(
    pane: PaneState,
    ui: EditorUiState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    canvasSizePx: IntSize,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val surface = pane.surface
    val context = androidx.compose.ui.platform.LocalContext.current
    val paneIndex = ui.panes.indexOf(pane).coerceAtLeast(0)
    val isLiveSelection = pane.selectionRect != null && !ui.isEditingLivingInPane(paneIndex)
    val rect = com.mobixournal.ui.theme.rememberClosingArgument(pane.selectionRect) ?: return
    val canPaste = com.mobixournal.ui.theme.rememberClosingArgument(
        canPasteOnCanvas(pane, ui).takeIf { isLiveSelection },
    ) ?: false
    val onlyHighlighters = com.mobixournal.ui.theme.rememberClosingArgument(
        surface?.selectionIsHighlighterOnly().takeIf { isLiveSelection },
    ) ?: false
    val palette = rememberColorPaletteState(settings, onSettingsChange, isHighlighter = onlyHighlighters)
    val liveCaps = currentSelectionCapabilities(pane, surface)
    val caps = com.mobixournal.ui.theme.rememberClosingArgument(liveCaps) ?: SelectionBarCapabilities()
    val selectedShape = com.mobixournal.ui.theme.rememberClosingArgument(surface?.singleSelectedShape())
    val selectedStroke = com.mobixournal.ui.theme.rememberClosingArgument(surface?.singleSelectedStroke())
    val selectionTick = pane.selectionLiveTick
    val styleSummary = com.mobixournal.ui.theme.rememberClosingArgument(surface?.takeIf { isLiveSelection && selectionTick >= 0 }?.selectionStyleSummary()) ?: com.mobixournal.render.SelectionStyleSummary.EMPTY
    val widthSlots = if (onlyHighlighters) settings.highlighterWidths else settings.penWidths
    val selectedText = com.mobixournal.ui.theme.rememberClosingArgument(surface?.singleSelectedText())
    val selectedTextPage = com.mobixournal.ui.theme.rememberClosingArgument(
        surface?.singleSelectedTextPage()?.takeIf { it >= 0 },
    )
    var aspectLocked by remember(surface, rect, selectedShape?.id, selectedShape?.aspectLocked, selectedStroke?.id, selectedStroke?.storedAspectLocked()) {
        mutableStateOf(surface?.isSelectionAspectLocked() ?: settings.defaultFigureAspectLock)
    }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val measured = barSize.width > 0
    val frame = rememberSelectionBarFrame(safeInsets, canvasSizePx)
    val offset = frame.offset(rect.centerX(), rect.top, rect.bottom, barSize, canvasSizePx)
    // Track the selection's live bounds 1:1 with zero spring lag so the bar moves in lockstep
    // with the dragged element; arrival/departure motion is owned by [liquidGlassSpringAnimation].
    SelectionActionBar(
        hasSelection = true,
        canPaste = canPaste,
        onPaste = { pasteFromActionBar(ui, pane, settings, onSettingsChange) },
        onCut = { surface?.cutSelection() },
        onCopy = { surface?.copySelection() },
        onDuplicate = { surface?.duplicateSelection() },
        onDelete = { surface?.deleteSelection() },
        onRecolor = { c -> surface?.restyleSelection(c, null) },
        palette = palette,
        canRecolor = styleSummary.supportsRecolor,
        canRewidth = styleSummary.supportsWidth,
        isHighlighterOnly = onlyHighlighters,
        onReWidth = { w -> surface?.restyleSelection(null, w.toDouble(), scaleHighlighter = !onlyHighlighters) },
        widthSlots = widthSlots,
        currentColor = styleSummary.color,
        currentWidthPt = styleSummary.matchWidthSlot(widthSlots),
        onReStyle = if (onlyHighlighters || !styleSummary.supportsLineStyle) null else ({ style -> surface?.restyleSelection(null, null, lineStyle = style) }),
        currentLineStyle = styleSummary.lineStyle,
        canEditShape = caps.canEditShape,
        onEditShape = { surface?.singleSelectedShape()?.let { ui.openShapeInspector(it, paneIndex) } },
        canEditPlot = caps.canEditPlot,
        onEditPlot = { surface?.singleSelectedPlot()?.let { ui.openPlotInspector(it, paneIndex) } },
        canEditTable = caps.canEditTable,
        onEditTable = { surface?.singleSelectedTable()?.let { ui.openTableInspector(it, 0, 0, paneIndex) } },
        canEditCircuit = caps.canEditCircuit,
        onEditCircuit = { surface?.singleSelectedCircuit()?.let { ui.openCircuitInspector(it, paneIndex) } },
        canEditMathBlock = caps.canEditMathBlock,
        onEditMathBlock = { openMathEditor(surface, ui, paneIndex) },
        canEditText = caps.canEditText,
        onEditText = {
            if (selectedText != null && selectedTextPage != null) {
                ui.openInlineText(selectedTextPage, selectedText.x, selectedText.y, selectedText, openedFromSelect = true, paneIndex = paneIndex)
            }
        },
        splineSelected = caps.canEditSpline,
        onEditSpline = { surface?.singleSelectedSpline()?.let { ui.openSplineInspector(it, paneIndex) } },
        splineCanRemoveNode = caps.splineCanRemoveNode,
        splineCanToggleClosed = caps.splineCanToggleClosed,
        splineClosed = caps.splineClosed,
        onSplineAddNode = { surface?.singleSelectedSpline()?.let { surface.addSplineMidpointNode(it) } },
        onSplineToggleSmooth = { surface?.singleSelectedSpline()?.let { surface.toggleSplineNodeSmooth(it) } },
        onSplineRemoveNode = { surface?.singleSelectedSpline()?.let { surface.removeSplineNode(it) } },
        onSplineToggleClosed = { surface?.singleSelectedSpline()?.let { surface.toggleSplineClosed(it) } },
        canToggleAspectLock = caps.canToggleAspectLock,
        aspectLocked = aspectLocked,
        onToggleAspectLock = { aspectLocked = !aspectLocked; surface?.setSelectionAspectLocked(aspectLocked) },
        canBeautify = caps.canBeautify,
        onBeautify = { beautifySelectionWithToast(surface, context) },
        modifier = modifier
            .offset { offset }
            .then(if (canvasSizePx.width > 0) Modifier.widthIn(max = frame.maxWidthDp) else Modifier)
            .graphicsLayer { if (!measured) alpha = 0f }
            .liquidGlassSpringAnimation(origin = TransformOrigin(0.5f, 0f))
            .onSizeChanged { barSize = it },
    )
}

private fun openMathEditor(
    surface: com.mobixournal.render.DrawingSurfaceView?,
    ui: EditorUiState,
    paneIndex: Int,
) {
    surface?.singleSelectedMathBlock()?.let { ui.openMathBlockEditor(it, paneIndex) }
        ?: surface?.singleSelectedTexImage()?.let { ui.openTexImageEditor(it, paneIndex) }
}

private fun beautifySelectionWithToast(
    surface: com.mobixournal.render.DrawingSurfaceView?,
    context: android.content.Context,
) {
    if ((surface?.beautifySelection() ?: 0) == 0) {
        android.widget.Toast.makeText(
            context, "No shapes recognised in selection", android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}

/**
 * The paste-only stand-in at the **bottom centre** of the canvas when nothing is selected and the
 * clipboard holds something to paste. Hosted in its own [com.mobixournal.ui.theme.DialogPresence]
 * so it springs in/out cleanly without morphing or jumping into [SelectionActionAnchor].
 */
@Composable
internal fun PasteActionAnchor(
    pane: PaneState,
    ui: EditorUiState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    canvasSizePx: IntSize,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val palette = rememberColorPaletteState(settings, onSettingsChange)
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val measured = barSize.width > 0
    val frame = rememberSelectionBarFrame(safeInsets, canvasSizePx)
    val offset = frame.offset(
        anchorX = (canvasSizePx.width + frame.safeLeftPx - frame.safeRightPx) / 2f,
        top = (canvasSizePx.height - frame.safeBottomPx).toFloat(),
        bottom = (canvasSizePx.height - frame.safeBottomPx).toFloat(),
        barSize = barSize,
        canvasSize = canvasSizePx,
    )
    SelectionActionBar(
        hasSelection = false,
        canPaste = true,
        onPaste = { pasteFromActionBar(ui, pane, settings, onSettingsChange) },
        onCut = {},
        onCopy = {},
        onDuplicate = {},
        onDelete = {},
        onRecolor = {},
        palette = palette,
        onReWidth = {},
        widthSlots = settings.penWidths,
        modifier = modifier
            .offset { offset }
            .then(if (canvasSizePx.width > 0) Modifier.widthIn(max = frame.maxWidthDp) else Modifier)
            .graphicsLayer { if (!measured) alpha = 0f }
            .liquidGlassSpringAnimation(origin = TransformOrigin(0.5f, 1f))
            .onSizeChanged { barSize = it },
    )
}

/**
 * Whether the action bar should offer **Paste** right now: something is on the clipboard, the canvas
 * is in a tool that can act on what a paste lands, and the background-region bar isn't already up —
 * pasting needs no selection, so this is the bar that carries it either way.
 */
internal fun canPasteOnCanvas(pane: PaneState, ui: EditorUiState): Boolean =
    pane.hasClipboard && !pane.hasBackgroundRegion && ui.tool in MARQUEE_TOOLS

/**
 * Paste the clipboard onto the visible page.
 *
 * A paste lands a **fresh selection**, so the canvas is switched to SELECT first: under BG_SELECT the
 * gesture layer never reaches the selection controller, and the pasted elements would draw as selected
 * yet be undraggable (and die on the next touch).
 */
internal fun pasteFromActionBar(
    ui: EditorUiState,
    pane: PaneState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    if (ui.tool != EditorTool.SELECT && ui.tool != EditorTool.LASSO_SELECT) {
        ui.tool = EditorTool.SELECT
        pane.surface?.applyTool(ui.tool)
        // Point the rail's Select slot at SELECT too, or it would keep facing the tool we just left
        // and misreport what the canvas is actually in.
        groupOf(EditorTool.SELECT)?.let {
            onSettingsChange(
                settings.copy(
                    toolGroupSelections =
                        it.withSelection(settings.toolGroupSelections, EditorTool.SELECT),
                ),
            )
        }
    }
    pane.surface?.pasteClipboard()
}

/**
 * Where [SelectionActionBar] sits for a selection whose horizontal centre is [anchorX] and whose top
 * and bottom edges are [selectionTop]/[selectionBottom]: centred over it and **below** it when the
 * canvas has room, lifted **above** it when a bar below would fall off the bottom, and always kept
 * inside the canvas by [marginPx]. Pure geometry, so it is unit-testable without a device.
 */
internal fun selectionBarOffset(
    anchorX: Float,
    selectionTop: Float,
    selectionBottom: Float,
    barSize: IntSize,
    canvasSize: IntSize,
    gapPx: Int,
    marginPx: Int,
    safeLeftPx: Int = 0,
    safeTopPx: Int = 0,
    safeRightPx: Int = 0,
    safeBottomPx: Int = 0,
): IntOffset {
    val minX = safeLeftPx + marginPx
    val minY = safeTopPx + marginPx
    // Size is unknown for the first frame or two (measurement lands after layout); park the bar out
    // of the way at the margin rather than letting it jump to the canvas origin. [SelectionActionAnchor]
    // keeps it at zero alpha until then, so the parked position is never seen.
    if (canvasSize.width <= 0 || canvasSize.height <= 0 || barSize.width <= 0) {
        return IntOffset(minX, minY)
    }
    val maxX = (canvasSize.width - safeRightPx - barSize.width - marginPx).coerceAtLeast(minX)
    val x = (anchorX - barSize.width / 2f).roundToInt().coerceIn(minX, maxX)
    val maxY = (canvasSize.height - safeBottomPx - barSize.height - marginPx).coerceAtLeast(minY)
    val below = (selectionBottom + gapPx).roundToInt()
    val above = (selectionTop - barSize.height - gapPx).roundToInt()
    val y = when {
        // The default: the bar belongs under the thing it acts on.
        below <= maxY -> below
        // The canvas ends below the selection, so the bar goes above it instead of off-screen.
        above >= minY -> above
        // Too tight either way (a selection taller than what's left of the canvas): stay below and
        // let the clamp pull it just inside the bottom edge, which keeps it nearest the selection.
        else -> below
    }.coerceIn(minY, maxY)
    return IntOffset(x, y)
}
