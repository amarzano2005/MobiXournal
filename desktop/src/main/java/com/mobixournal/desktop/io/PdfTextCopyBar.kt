package com.mobixournal.desktop.io
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.tools.pointerBarrier
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.shell.WindowKeys

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.PenPalette
import com.mobixournal.design.ToolGlyph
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
                .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 420f))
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
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 420f))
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
private fun StyleSlot(
    kind: PdfAnnotationKind,
    selected: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (selected) DesktopTheme.activeSlot else Color.Transparent,
        animationSpec = tween(160),
    )
    val tint by animateColorAsState(
        targetValue = when {
            !enabled -> DesktopTheme.ink.copy(alpha = 0.40f)
            selected -> DesktopTheme.accent
            else -> DesktopTheme.ink
        },
        animationSpec = tween(160),
    )
    Box(
        modifier = Modifier
            .size(DesignTokens.COMPACT_BUTTON_SIZE_DP.dp)
            .clip(DesktopTheme.controlShape)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = kind.label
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
                .size(DesignTokens.COMPACT_ACTION_HEIGHT_DP.dp)
                .clip(DesktopTheme.controlShape)
                .background(bg)
                .hoverFill(DesktopTheme.controlShape)
                .border(
                    width = 1.dp,
                    color = if (focused) DesktopTheme.accent else Color.Transparent,
                    shape = DesktopTheme.controlShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                if (kind == PdfAnnotationKind.HIGHLIGHT) drawToolGlyph(ToolGlyph.HIGHLIGHTER, tint)
                else drawChromeGlyph(kind.chromeGlyph(), tint)
            }
        }
    }
}

@Composable
private fun ActiveColourDotTrigger(
    argb: Int,
    expanded: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val ring by animateColorAsState(
        targetValue = if (expanded || focused) DesktopTheme.accent else DesktopTheme.hairline,
        animationSpec = tween(160),
    )
    val dotColor by animateColorAsState(
        targetValue = Color(argb).copy(alpha = if (enabled) 1f else 0.40f),
        animationSpec = tween(160),
    )
    Box(
        modifier = Modifier
            .size(DesignTokens.COMPACT_BUTTON_SIZE_DP.dp)
            .clip(CircleShape)
            .hoverFill(CircleShape)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = "Choose colour"
                this.selected = expanded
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
                .size(20.dp)
                .clip(CircleShape)
                .background(dotColor)
                .border(width = if (expanded || focused) 2.dp else 1.5.dp, color = ring, shape = CircleShape),
        )
    }
}

@Composable
private fun ExpandableQuickColourDrawer(
    visible: Boolean,
    kind: PdfAnnotationKind,
    selectedRgb: Int?,
    enabled: Boolean,
    blockedReason: String?,
    onPickColour: (Int) -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + expandHorizontally(expandFrom = Alignment.Start, animationSpec = tween(180)),
        exit = fadeOut(tween(110)) + shrinkHorizontally(shrinkTowards = Alignment.Start, animationSpec = tween(150)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (argb in PenPalette.PDF_QUICK_COLORS) {
                val isSelected = selectedRgb != null && (argb and 0x00FFFFFF) == selectedRgb
                QuickColourDot(
                    kind = kind,
                    argb = argb,
                    selected = isSelected,
                    enabled = enabled,
                    blockedReason = blockedReason,
                    onClick = { onPickColour(argb) },
                )
            }
        }
    }
}

@Composable
private fun QuickColourDot(
    kind: PdfAnnotationKind,
    argb: Int,
    selected: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val name = quickColourName(argb)
    val ring by animateColorAsState(
        targetValue = if (selected || focused) DesktopTheme.accent else DesktopTheme.hairline,
        animationSpec = tween(150),
    )
    val ink = Color(argb).copy(alpha = if (enabled) 1f else 0.40f)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .hoverFill(CircleShape)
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
                .size(20.dp)
                .clip(CircleShape)
                .background(if (kind == PdfAnnotationKind.HIGHLIGHT) ink else DesktopTheme.ink.copy(alpha = 0.08f))
                .border(width = if (selected || focused) 2.dp else 1.dp, color = ring, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            when (kind) {
                PdfAnnotationKind.HIGHLIGHT -> Unit
                PdfAnnotationKind.UNDERLINE -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(Modifier.width(9.dp).height(2.dp).clip(CircleShape).background(DesktopTheme.ink.copy(alpha = 0.35f)))
                    Box(Modifier.width(11.dp).height(2.5.dp).clip(CircleShape).background(ink))
                }
                PdfAnnotationKind.STRIKETHROUGH -> Box(
                    Modifier.width(11.dp).height(2.5.dp).clip(CircleShape).background(ink),
                )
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

private fun PdfAnnotationKind.chromeGlyph(): ChromeGlyph = when (this) {
    PdfAnnotationKind.HIGHLIGHT -> ChromeGlyph.HIGHLIGHT
    PdfAnnotationKind.UNDERLINE -> ChromeGlyph.UNDERLINE
    PdfAnnotationKind.STRIKETHROUGH -> ChromeGlyph.STRIKETHROUGH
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
            .clip(DesktopTheme.controlShape)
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
                .heightIn(min = DesignTokens.COMPACT_ACTION_HEIGHT_DP.dp)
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
