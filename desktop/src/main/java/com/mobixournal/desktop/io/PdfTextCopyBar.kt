package com.mobixournal.desktop.io
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.drawChromeGlyph
import com.mobixournal.desktop.shell.WindowKeys

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.PenPalette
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
 * **Proposta A** two-row 1-tap floating bar over a settled PDF text selection.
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
        val activeRgb = ui.match.stroke.color and 0x00FFFFFF
        Column(
            modifier
                .width(IntrinsicSize.Max)
                .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
                .blockPassThrough()
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (kind in PdfAnnotationKind.entries) {
                    StyleWord(
                        kind = kind,
                        selected = ui.match.kind == kind,
                        enabled = ui.canEdit,
                        blockedReason = "Read-only document",
                        onClick = { ui.onConvertKind(kind) },
                    )
                }
                DividerBar()
                IconAction(
                    description = "Delete annotation",
                    glyph = ChromeGlyph.DELETE,
                    tint = DesktopTheme.danger,
                    enabled = ui.canEdit,
                    onClick = ui.onDelete,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .height(1.dp)
                    .background(DesktopTheme.hairline),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                for (argb in PenPalette.PDF_QUICK_COLORS) {
                    AdaptiveQuickSwatch(
                        kind = ui.match.kind,
                        argb = argb,
                        selected = (argb and 0x00FFFFFF) == activeRgb,
                        enabled = ui.canEdit,
                        blockedReason = "Read-only document",
                        onClick = { ui.onRecolor(argb) },
                    )
                }
            }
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
    val canEdit = ui.onApplyStyleColor != null || ui.onHighlight != null ||
        ui.onUnderline != null || ui.onStrikethrough != null
    Column(
        modifier
            .width(IntrinsicSize.Max)
            .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
            .blockPassThrough()
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(DESELECT_ACTION) {
                        ui.onDeselect?.invoke()
                        ui.onDeselect != null
                    },
                )
            }
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BarWord(label = "Copy", glyph = ChromeGlyph.COPY, onClick = ui.onCopy)
            DividerBar()
            for (kind in PdfAnnotationKind.entries) {
                val active = ui.palette.active == kind
                StyleWord(
                    kind = kind,
                    selected = active,
                    enabled = canEdit,
                    blockedReason = ui.editBlockedReason,
                    onClick = {
                        if (active) {
                            invokeStyle(ui, kind, ui.palette.colorFor(kind))
                        } else {
                            ui.onSelectStyle(kind)
                        }
                    },
                )
            }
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
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .height(1.dp)
                .background(DesktopTheme.hairline),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            for (argb in PenPalette.PDF_QUICK_COLORS) {
                AdaptiveQuickSwatch(
                    kind = ui.palette.active,
                    argb = argb,
                    selected = false,
                    enabled = canEdit,
                    blockedReason = ui.editBlockedReason,
                    onClick = { invokeStyle(ui, ui.palette.active, argb) },
                )
            }
        }
    }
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

private fun Modifier.blockPassThrough(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Main)
        }
    }
}

@Composable
private fun DividerBar() {
    Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(18.dp).background(DesktopTheme.hairline))
}

@Composable
private fun StyleWord(
    kind: PdfAnnotationKind,
    selected: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .heightIn(min = DesignTokens.COMPACT_BUTTON_SIZE_DP.dp)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                this.selected = selected
                if (!enabled) {
                    disabled()
                    stateDescription = blockedReason ?: "Unavailable"
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .heightIn(min = 32.dp)
                .clip(DesktopTheme.controlShape)
                .then(
                    if (selected) Modifier.background(DesktopTheme.accent.copy(alpha = 0.16f))
                    else Modifier.hoverFill(DesktopTheme.controlShape),
                )
                .border(
                    width = 1.dp,
                    color = if (focused) DesktopTheme.accent else Color.Transparent,
                    shape = DesktopTheme.controlShape,
                )
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = kind.label,
                color = if (enabled) DesktopTheme.ink else DesktopTheme.ink.copy(alpha = 0.45f),
                style = DesktopTheme.label,
            )
        }
    }
}

@Composable
private fun AdaptiveQuickSwatch(
    kind: PdfAnnotationKind,
    argb: Int,
    selected: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val name = quickColourName(argb)
    val ring = when {
        focused -> DesktopTheme.accent
        selected -> DesktopTheme.ink
        else -> DesktopTheme.hairline
    }
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = 32.dp)
            .clip(DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = "Colour: $name"
                this.selected = selected
                if (!enabled) {
                    disabled()
                    stateDescription = blockedReason ?: "Unavailable"
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) DesktopTheme.accent.copy(alpha = 0.16f) else Color.Transparent)
                .border(width = if (selected || focused) 2.dp else 1.dp, color = ring, shape = RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val ink = Color(argb).copy(alpha = if (enabled) 1f else 0.4f)
            when (kind) {
                PdfAnnotationKind.HIGHLIGHT -> Box(
                    Modifier.size(width = 14.dp, height = 10.dp).clip(RoundedCornerShape(3.dp)).background(ink),
                )
                PdfAnnotationKind.UNDERLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("A", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = DesktopTheme.ink)
                    Box(Modifier.width(12.dp).height(2.5.dp).background(ink))
                }
                PdfAnnotationKind.STRIKETHROUGH -> Box(contentAlignment = Alignment.Center) {
                    Text("S", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = DesktopTheme.ink)
                    Box(Modifier.width(12.dp).height(2.dp).background(ink))
                }
            }
        }
    }
}

@Composable
private fun IconAction(
    description: String,
    glyph: ChromeGlyph,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(DesignTokens.COMPACT_BUTTON_SIZE_DP.dp)
            .clip(DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .semantics {
                contentDescription = description
                if (!enabled) disabled()
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(15.dp)) {
            drawChromeGlyph(glyph, if (enabled) tint else tint.copy(alpha = 0.4f))
        }
    }
}

private fun quickColourName(argb: Int): String = when (argb) {
    PenPalette.YELLOW -> "Yellow"
    PenPalette.GREEN -> "Green"
    PenPalette.BLUE -> "Blue"
    PenPalette.MAGENTA -> "Magenta"
    PenPalette.RED -> "Red"
    else -> "Custom"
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

@Composable
private fun BarWord(label: String, glyph: ChromeGlyph?, onClick: (() -> Unit)?, blockedReason: String? = null) {
    var focused by remember { mutableStateOf(false) }
    val enabled = onClick != null
    Box(
        modifier = Modifier
            .heightIn(min = DesignTokens.COMPACT_BUTTON_SIZE_DP.dp)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                if (!enabled) {
                    disabled()
                    stateDescription = blockedReason ?: "Unavailable"
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = { onClick?.invoke() }),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .heightIn(min = 32.dp)
                .hoverFill(DesktopTheme.controlShape)
                .border(
                    width = 1.dp,
                    color = if (focused) DesktopTheme.accent else Color.Transparent,
                    shape = DesktopTheme.controlShape,
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (glyph != null) {
                Canvas(Modifier.size(14.dp)) { drawChromeGlyph(glyph, DesktopTheme.inkSecondary) }
            }
            Text(
                text = label,
                color = if (enabled) DesktopTheme.ink else DesktopTheme.ink.copy(alpha = 0.45f),
                style = DesktopTheme.label,
            )
        }
    }
}
