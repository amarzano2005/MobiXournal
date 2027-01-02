package com.mobixournal.desktop.io

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.ChromeInset
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.desktopSurfaceFade
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.pointerBarrier
import com.mobixournal.render.Bounds
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationMatch
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.PdfBarBox
import com.mobixournal.render.PdfSelectionSpan
import com.mobixournal.render.PdfTextBarPlacement
import com.mobixournal.render.PdfTextHandle
import com.mobixournal.render.PdfTextHandlePoint
import com.mobixournal.render.PdfTextHandles
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal data class PdfTextCopyUi(
    val bounds: Bounds?,
    val onCopy: () -> Unit,
    val onHighlight: (() -> Unit)? = null,
    val onUnderline: (() -> Unit)? = null,
    val onStrikethrough: (() -> Unit)? = null,
    val palette: PdfAnnotationPalette = PdfAnnotationPalette(),
    val penPalette: List<Int> = PenPalette.COLORS,
    val highlighterPalette: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
    val onSelectStyle: (PdfAnnotationKind) -> Unit = {},
    val onApplyStyleColor: ((PdfAnnotationKind, Int) -> Unit)? = null,
    val onToggleStyle: ((PdfAnnotationKind, Int) -> Boolean)? = null,
    val initialStyles: Map<PdfAnnotationKind, Int> = emptyMap(),
    val selectionKey: Any? = Unit,
    val onFind: (() -> Unit)? = null,
    val editBlockedReason: String? = null,
    val onDeselect: (() -> Unit)? = null,
    val spans: List<PdfSelectionSpan> = emptyList(),
    val active: PdfSelectionSpan? = null,
    val settled: Boolean = true,
    val handles: List<PdfTextHandlePoint> = emptyList(),
    val focusHandle: PdfTextHandlePoint? = null,
    val onHandleNudge: ((PdfTextHandle, Int) -> Boolean)? = null,
)

internal data class PdfAnnotationEditUi(
    val match: PdfAnnotationMatch,
    val canEdit: Boolean,
    val penPalette: List<Int> = PenPalette.COLORS,
    val highlighterPalette: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
    val onRecolor: (Int) -> Unit,
    val onConvertKind: (PdfAnnotationKind) -> Unit,
    val onDelete: () -> Unit,
)

/**
 * Unified single-row floating capsule over a settled PDF text selection:
 * `Copy` | `Highlight / Underline / Strike` | active colour dot opening an anchored 5-colour popover | `Find`.
 */
@Composable
internal fun PdfTextCopyBar(
    ui: PdfTextCopyUi,
    zoom: Float,
    density: Float,
    offsetX: Float,
    offsetY: Float,
    canvas: Size,
    chrome: ChromeInset = ChromeInset.NONE,
    modifier: Modifier = Modifier,
) {
    if (ui.bounds == null || !ui.settled || canvas.width <= 0f || canvas.height <= 0f) return
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val pxPerPt = zoom * density
    val origin = Offset(offsetX * density, offsetY * density)
    val bands = ui.spans.ifEmpty {
        ui.bounds.let { listOf(PdfSelectionSpan(it.left, it.top, it.right, it.bottom)) }
    }
    PlacedOverSpans(
        spans = bands.map { it.toBox(pxPerPt, origin) },
        active = ui.active?.toBox(pxPerPt, origin),
        avoid = ui.focusHandle?.toBox(pxPerPt, origin, density),
        canvas = canvas,
        gapPx = 8f * density,
        marginPx = 6f * density,
        chrome = chrome,
        density = density,
    ) {
        PdfTextCopyBarRow(
            ui = ui,
            onFocusChanged = { WindowKeys.focusControl(owner, it) },
            modifier = modifier,
        )
    }
}

@Composable
internal fun PdfAnnotationEditBar(
    ui: PdfAnnotationEditUi,
    zoom: Float,
    density: Float,
    offsetX: Float,
    offsetY: Float,
    canvas: Size,
    chrome: ChromeInset = ChromeInset.NONE,
    modifier: Modifier = Modifier,
) {
    if (canvas.width <= 0f || canvas.height <= 0f) return
    val pxPerPt = zoom * density
    val origin = Offset(offsetX * density, offsetY * density)
    val box = PdfSelectionSpan(ui.match.bounds.left, ui.match.bounds.top, ui.match.bounds.right, ui.match.bounds.bottom)
        .toBox(pxPerPt, origin)
    PlacedOverSpans(
        spans = listOf(box),
        active = box,
        avoid = null,
        canvas = canvas,
        gapPx = 8f * density,
        marginPx = 6f * density,
        chrome = chrome,
        density = density,
    ) {
        var paletteExpanded by remember(ui.match.layerIndex, ui.match.elementIndex) { mutableStateOf(false) }
        val activeRgb = ui.match.stroke.color and 0x00FFFFFF
        val barrier = pointerBarrier()
        Row(
            modifier
                .then(barrier)
                .desktopSurfaceFade()
                .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
                .blockPassThrough()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (kind in PdfAnnotationKind.entries) {
                StyleSlot(
                    kind = kind,
                    selected = ui.match.kind == kind,
                    enabled = ui.canEdit,
                    blockedReason = "Read-only document",
                    onClick = { ui.onConvertKind(kind) },
                )
            }
            DividerBar()
            ActiveColourDotTrigger(
                argb = ui.match.stroke.color,
                expanded = paletteExpanded,
                enabled = ui.canEdit,
                blockedReason = "Read-only document",
                onClick = { paletteExpanded = !paletteExpanded },
                popover = {
                    QuickColourPopover(
                        visible = paletteExpanded,
                        kind = ui.match.kind,
                        penPalette = ui.penPalette,
                        highlighterPalette = ui.highlighterPalette,
                        selectedRgb = activeRgb,
                        enabled = ui.canEdit,
                        blockedReason = "Read-only document",
                        onPickColour = { argb ->
                            ui.onRecolor(argb)
                            paletteExpanded = false
                        },
                        onDismiss = { paletteExpanded = false },
                    )
                },
            )
            DividerBar()
            IconAction(
                description = "Delete annotation",
                glyph = ChromeGlyph.DELETE,
                tint = DesktopTheme.danger,
                enabled = ui.canEdit,
                onClick = ui.onDelete,
            )
        }
    }
}

@Composable
private fun PlacedOverSpans(
    spans: List<PdfBarBox>,
    active: PdfBarBox?,
    avoid: PdfBarBox?,
    canvas: Size,
    gapPx: Float,
    marginPx: Float,
    chrome: ChromeInset,
    density: Float,
    content: @Composable () -> Unit,
) {
    val safeLeftPx = chrome.left * density
    val safeTopPx = chrome.top * density
    val safeRightPx = chrome.right * density
    val safeBottomPx = 0f
    Box(
        Modifier.layout { measurable, constraints ->
            val availW = (canvas.width - safeLeftPx - safeRightPx - 2f * marginPx).roundToInt().coerceAtLeast(1)
            val childMaxW = if (constraints.hasBoundedWidth) minOf(constraints.maxWidth, availW) else availW
            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = childMaxW))
            val placed = PdfTextBarPlacement.offset(
                spans = spans,
                active = active,
                barWidth = placeable.width.toFloat(),
                barHeight = placeable.height.toFloat(),
                canvasWidth = canvas.width,
                canvasHeight = canvas.height,
                gapPx = gapPx,
                marginPx = marginPx,
                avoid = avoid,
                safeLeftPx = safeLeftPx,
                safeTopPx = safeTopPx,
                safeRightPx = safeRightPx,
                safeBottomPx = safeBottomPx,
            )
            if (placed == null) {
                layout(0, 0) {}
            } else {
                val px = placed.x.roundToInt()
                val py = placed.y.roundToInt()
                val w = if (constraints.hasBoundedWidth) constraints.maxWidth else px + placeable.width
                val h = if (constraints.hasBoundedHeight) constraints.maxHeight else py + placeable.height
                layout(w.coerceAtLeast(px + placeable.width), h.coerceAtLeast(py + placeable.height)) {
                    placeable.placeRelative(px, py)
                }
            }
        },
    ) {
        content()
    }
}

@Composable
private fun PdfTextCopyBarRow(
    ui: PdfTextCopyUi,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canEdit = ui.onToggleStyle != null || ui.onApplyStyleColor != null || ui.onHighlight != null ||
        ui.onUnderline != null || ui.onStrikethrough != null
    // Active styles come directly from the document snapshot so Undo/Redo updates the bar immediately.
    val activeKinds = ui.initialStyles.keys
    val appliedColors = ui.initialStyles
    var paletteExpanded by remember(ui.selectionKey) { mutableStateOf(false) }
    var focusedKind by remember(ui.selectionKey) { mutableStateOf<PdfAnnotationKind?>(null) }
    var copiedFeedback by remember(ui.selectionKey) { mutableStateOf(false) }
    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1200L)
            copiedFeedback = false
        }
    }
    val targetKind = focusedKind?.takeIf { it in activeKinds } ?: activeKinds.lastOrNull() ?: ui.palette.active
    val activeColor = appliedColors[targetKind] ?: ui.palette.colorFor(targetKind)
    val barrier = pointerBarrier()
    Row(
        modifier
            .then(barrier)
            .desktopSurfaceFade()
            .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
            .blockPassThrough()
            .horizontalScroll(rememberScrollState())
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(DESELECT_ACTION) {
                        ui.onDeselect?.invoke()
                        ui.onDeselect != null
                    },
                )
            }
            .onFocusChanged { onFocusChanged(it.hasFocus) }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BarWord(
            label = "Copy",
            glyph = ChromeGlyph.COPY,
            shortcut = "Ctrl+C",
            copiedFeedback = copiedFeedback,
            onClick = {
                ui.onCopy()
                copiedFeedback = true
            },
        )
        DividerBar()
        for (kind in PdfAnnotationKind.entries) {
            StyleSlot(
                kind = kind,
                selected = kind in activeKinds,
                enabled = canEdit,
                blockedReason = ui.editBlockedReason,
                onClick = {
                    val nowActive = toggleDesktopStyle(ui, kind, kind in activeKinds)
                    focusedKind = if (nowActive) kind else null
                },
            )
        }
        DividerBar()
        CopyBarColourTrigger(
            activeColor = activeColor,
            expanded = paletteExpanded,
            enabled = canEdit,
            blockedReason = ui.editBlockedReason,
            targetKind = targetKind,
            penPalette = ui.penPalette,
            highlighterPalette = ui.highlighterPalette,
            onToggle = { paletteExpanded = !paletteExpanded },
            onPickColour = { argb ->
                focusedKind = targetKind
                invokeStyle(ui, targetKind, argb)
                paletteExpanded = false
            },
            onDismiss = { paletteExpanded = false },
        )
        if (ui.onFind != null) {
            DividerBar()
            IconAction(
                description = "Find in PDF",
                glyph = ChromeGlyph.SEARCH,
                tint = DesktopTheme.inkSecondary,
                enabled = true,
                onClick = ui.onFind,
            )
        }
    }
}

@Composable
private fun CopyBarColourTrigger(
    activeColor: Int,
    expanded: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    targetKind: PdfAnnotationKind,
    penPalette: List<Int>,
    highlighterPalette: List<Int>,
    onToggle: () -> Unit,
    onPickColour: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ActiveColourDotTrigger(
        argb = activeColor,
        expanded = expanded,
        enabled = enabled,
        blockedReason = blockedReason,
        onClick = onToggle,
        popover = {
            QuickColourPopover(
                visible = expanded,
                kind = targetKind,
                penPalette = penPalette,
                highlighterPalette = highlighterPalette,
                selectedRgb = activeColor and 0x00FFFFFF,
                enabled = enabled,
                blockedReason = blockedReason,
                onPickColour = onPickColour,
                onDismiss = onDismiss,
            )
        },
    )
}

private fun toggleDesktopStyle(ui: PdfTextCopyUi, kind: PdfAnnotationKind, wasActive: Boolean): Boolean {
    val nextColor = ui.palette.colorFor(kind)
    val toggleCb = ui.onToggleStyle
    if (toggleCb != null) {
        val nowActive = toggleCb(kind, nextColor)
        if (nowActive) ui.onSelectStyle(kind)
        return nowActive
    }
    if (wasActive) return false
    ui.onSelectStyle(kind)
    invokeStyle(ui, kind, nextColor)
    return true
}

private fun invokeStyle(ui: PdfTextCopyUi, kind: PdfAnnotationKind, argb: Int) {
    val cb = ui.onApplyStyleColor
    if (cb != null) {
        cb(kind, argb)
        return
    }
    when (kind) {
        PdfAnnotationKind.HIGHLIGHT -> ui.onHighlight?.invoke()
        PdfAnnotationKind.UNDERLINE -> ui.onUnderline?.invoke()
        PdfAnnotationKind.STRIKETHROUGH -> ui.onStrikethrough?.invoke()
    }
}

/**
 * Participates in Compose hit-testing across the bar's full bounds (including padding and gaps)
 * so clicks never pass through to the underlying canvas, without consuming events on `Final`.
 */
private fun Modifier.blockPassThrough(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Main)
        }
    }
}

private const val DESELECT_ACTION = "Deselect"

private fun PdfSelectionSpan.toBox(pxPerPt: Float, origin: Offset): PdfBarBox = PdfBarBox(
    left = (left * pxPerPt).toFloat() + origin.x,
    top = (top * pxPerPt).toFloat() + origin.y,
    right = (right * pxPerPt).toFloat() + origin.x,
    bottom = (bottom * pxPerPt).toFloat() + origin.y,
)

private fun PdfTextHandlePoint.toBox(pxPerPt: Float, origin: Offset, density: Float): PdfBarBox {
    val at = PdfTextHandles.screen(this, pxPerPt.toDouble(), origin.x.toDouble(), origin.y.toDouble())
    val touchR = PdfTextHandles.touchRadiusPx(density)
    val drop = PdfTextHandles.drawnRadiusPx(density) * 0.65f
    return PdfBarBox(
        left = at.x - touchR,
        top = at.topY,
        right = at.x + touchR,
        bottom = at.y + drop + touchR,
    )
}
