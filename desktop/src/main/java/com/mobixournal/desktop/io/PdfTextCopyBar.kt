package com.mobixournal.desktop.io
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.tools.pointerBarrier
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.shell.WindowKeys

import com.mobixournal.desktop.tools.SmoothHorizontalExpandVisibility
import com.mobixournal.desktop.tools.desktopStateTween
import com.mobixournal.desktop.tools.smoothContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.design.ToolGlyph
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.render.Bounds
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationMatch
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.PdfBarBox
import com.mobixournal.render.PdfSelectionSpan
import com.mobixournal.render.PdfTextBarPlacement
import com.mobixournal.render.PdfTextHandle
import com.mobixournal.render.PdfTextHandlePoint
import kotlin.math.roundToInt

internal data class PdfTextCopyUi(
    val bounds: Bounds?,
    val onCopy: () -> Unit,
    val onHighlight: (() -> Unit)? = null,
    val onUnderline: (() -> Unit)? = null,
    val onStrikethrough: (() -> Unit)? = null,
    val palette: PdfAnnotationPalette = PdfAnnotationPalette(),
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
    val onRecolor: (Int) -> Unit,
    val onConvertKind: (PdfAnnotationKind) -> Unit,
    val onDelete: () -> Unit,
)

/**
 * Unified single-row floating capsule over a settled PDF text selection:
 * `Copy` | `Highlight / Underline / Strike` | active colour dot expanding inline to 5 quick colours | `Find`.
 */
@Composable
internal fun PdfTextCopyBar(
    ui: PdfTextCopyUi,
    zoom: Float,
    density: Float,
    offsetX: Float,
    offsetY: Float,
    canvas: Size,
    modifier: Modifier = Modifier,
) {
    if (ui.bounds == null || !ui.settled || canvas.width <= 0f || canvas.height <= 0f) return
    var focused by remember { mutableStateOf(false) }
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
        avoid = ui.focusHandle?.toBox(pxPerPt, origin),
        canvas = canvas,
        gapPx = 8f * density,
        marginPx = 6f * density,
    ) {
        PdfTextCopyBarRow(
            ui = ui,
            onFocusChanged = {
                focused = it
                WindowKeys.focusControl(owner, it)
            },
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
    ) {
        var paletteExpanded by remember { mutableStateOf(false) }
        val activeRgb = ui.match.stroke.color and 0x00FFFFFF
        val barrier = pointerBarrier()
        Row(
            modifier
                .then(barrier)
                .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
                .blockPassThrough()
                .smoothContentSize()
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
            )
            ExpandableQuickColourDrawer(
                visible = paletteExpanded,
                kind = ui.match.kind,
                selectedRgb = activeRgb,
                enabled = ui.canEdit,
                blockedReason = "Read-only document",
                onPickColour = { argb ->
                    ui.onRecolor(argb)
                    paletteExpanded = false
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
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.layout { measurable, constraints ->
            val safeMaxW = if (canvas.width > 0f) {
                (canvas.width - 2f * marginPx).roundToInt().coerceAtLeast(1)
            } else {
                constraints.maxWidth
            }
            val childMaxW = if (constraints.hasBoundedWidth) minOf(constraints.maxWidth, safeMaxW) else safeMaxW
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
    var paletteExpanded by remember(ui.selectionKey) { mutableStateOf(false) }
    var activeKinds by remember(ui.selectionKey) { mutableStateOf(ui.initialStyles.keys) }
    var focusedKind by remember(ui.selectionKey) { mutableStateOf(ui.initialStyles.keys.lastOrNull()) }
    var appliedColors by remember(ui.selectionKey) { mutableStateOf(ui.initialStyles) }
    val targetKind = focusedKind ?: activeKinds.lastOrNull() ?: ui.palette.active
    val activeColor = appliedColors[targetKind] ?: ui.palette.colorFor(targetKind)
    val barrier = pointerBarrier()
    Row(
        modifier
            .then(barrier)
            .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
            .blockPassThrough()
            .smoothContentSize()
            .horizontalScroll(rememberScrollState())
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(DESELECT_ACTION) {
                        ui.onDeselect?.invoke()
                        ui.onDeselect != null
                    },
                )
            }
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BarWord(label = "Copy", glyph = ChromeGlyph.COPY, onClick = ui.onCopy)
        DividerBar()
        for (kind in PdfAnnotationKind.entries) {
            StyleSlot(
                kind = kind,
                selected = kind in activeKinds,
                enabled = canEdit,
                blockedReason = ui.editBlockedReason,
                onClick = {
                    val nowActive = toggleDesktopStyle(ui, kind, kind in activeKinds)
                    if (nowActive) {
                        activeKinds = activeKinds + kind
                        focusedKind = kind
                        appliedColors = appliedColors + (kind to ui.palette.colorFor(kind))
                    } else {
                        activeKinds = activeKinds - kind
                        appliedColors = appliedColors - kind
                        if (focusedKind == kind) focusedKind = activeKinds.lastOrNull()
                    }
                },
            )
        }
        DividerBar()
        ActiveColourDotTrigger(
            argb = activeColor,
            expanded = paletteExpanded,
            enabled = canEdit,
            blockedReason = ui.editBlockedReason,
            onClick = { paletteExpanded = !paletteExpanded },
        )
        ExpandableQuickColourDrawer(
            visible = paletteExpanded,
            kind = targetKind,
            selectedRgb = activeColor and 0x00FFFFFF,
            enabled = canEdit,
            blockedReason = ui.editBlockedReason,
            onPickColour = { argb ->
                focusedKind = targetKind
                activeKinds = activeKinds + targetKind
                appliedColors = appliedColors + (targetKind to argb)
                invokeStyle(ui, targetKind, argb)
                paletteExpanded = false
            },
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
 * so clicks never pass through to the underlying canvas, without consuming events on `Final`
 * (which would cancel child `clickable` gestures during pointer jitter or horizontal scroll).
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

private fun PdfTextHandlePoint.toBox(pxPerPt: Float, origin: Offset): PdfBarBox = PdfBarBox(
    left = (x * pxPerPt).toFloat() + origin.x,
    top = (y * pxPerPt).toFloat() + origin.y,
    right = (x * pxPerPt).toFloat() + origin.x,
    bottom = (y * pxPerPt).toFloat() + origin.y,
)
