package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.design.ToolGlyph
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationOverlay
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.PdfBarBox
import com.mobixournal.render.PdfTextBarPlacement
import com.mobixournal.render.convertActivePdfAnnotation
import com.mobixournal.render.deleteActivePdfAnnotation
import com.mobixournal.render.recolorActivePdfAnnotation
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.smoothContainerSize
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlin.math.roundToInt

private const val DESELECT_ACTION = "Deselect"
private const val READ_ONLY_REASON = "Read-only document"
private val BarTarget = 32.dp
private val SlotShape = RoundedCornerShape(8.dp)

/**
 * Compact single-row floating capsule for selected PDF text matching `SelectionActionBar` proportions:
 * `Copy` | `Highlighter / Underline / Strike` (none pre-selected until tapped) |
 * active circular colour dot expanding inline to the 5 quick colours (no `+` picker) | optional `Find`.
 */
@Composable
fun TextSelectionBar(
    palette: PdfAnnotationPalette,
    onCopy: () -> Unit,
    onSelectStyle: (PdfAnnotationKind) -> Unit,
    onApplyStyleColor: (PdfAnnotationKind, Int) -> Unit,
    onPickColor: ((PdfAnnotationKind, Int) -> Unit)? = null,
    onToggleStyle: ((PdfAnnotationKind, Int) -> Boolean)? = null,
    initialStyles: Map<PdfAnnotationKind, Int> = emptyMap(),
    selectionKey: Any? = Unit,
    onFind: (() -> Unit)? = null,
    onDeselect: () -> Unit,
    canEdit: Boolean = true,
    penColors: List<Int> = PenPalette.COLORS,
    highlighterColors: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
    modifier: Modifier = Modifier,
) {
    var paletteExpanded by remember(selectionKey) { mutableStateOf(false) }
    var activeKinds by remember(selectionKey) { mutableStateOf(initialStyles.keys) }
    var focusedKind by remember(selectionKey) { mutableStateOf(initialStyles.keys.lastOrNull()) }
    var appliedColors by remember(selectionKey) { mutableStateOf(initialStyles) }
    val targetKind = focusedKind ?: activeKinds.lastOrNull() ?: palette.active
    val activeColor = appliedColors[targetKind] ?: palette.colorFor(targetKind)
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Row(
            modifier = Modifier
                .smoothContainerSize()
                .horizontalScroll(rememberScrollState())
                .semantics {
                    customActions = listOf(CustomAccessibilityAction(DESELECT_ACTION) { onDeselect(); true })
                }
                .padding(horizontal = 2.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            PdfBarIcon(contentDescription = "Copy", glyph = ChromeGlyph.COPY, onClick = onCopy)
            PdfHairlineDivider()
            for (kind in PdfAnnotationKind.entries) {
                PdfStyleSlot(
                    kind = kind,
                    selected = kind in activeKinds,
                    enabled = canEdit,
                    onClick = {
                        val nextColor = palette.colorFor(kind)
                        if (onToggleStyle != null) {
                            val nowActive = onToggleStyle(kind, nextColor)
                            if (nowActive) {
                                activeKinds = activeKinds + kind
                                focusedKind = kind
                                appliedColors = appliedColors + (kind to nextColor)
                                onSelectStyle(kind)
                            } else {
                                activeKinds = activeKinds - kind
                                appliedColors = appliedColors - kind
                                if (focusedKind == kind) focusedKind = activeKinds.lastOrNull()
                            }
                        } else if (kind in activeKinds) {
                            activeKinds = activeKinds - kind
                            appliedColors = appliedColors - kind
                            if (focusedKind == kind) focusedKind = activeKinds.lastOrNull()
                        } else {
                            activeKinds = activeKinds + kind
                            focusedKind = kind
                            appliedColors = appliedColors + (kind to nextColor)
                            onSelectStyle(kind)
                            onApplyStyleColor(kind, nextColor)
                        }
                    },
                )
            }
            PdfHairlineDivider()
            SelectionColorControls(
                activeColor = activeColor,
                expanded = paletteExpanded,
                targetKind = targetKind,
                penColors = penColors,
                highlighterColors = highlighterColors,
                enabled = canEdit,
                onToggle = { paletteExpanded = !paletteExpanded },
                onPick = { argb ->
                    if (targetKind in activeKinds) {
                        focusedKind = targetKind
                        appliedColors = appliedColors + (targetKind to argb)
                        onApplyStyleColor(targetKind, argb)
                    } else {
                        onPickColor?.invoke(targetKind, argb)
                    }
                    paletteExpanded = false
                },
            )
            if (onFind != null) {
                PdfHairlineDivider()
                PdfBarIcon(contentDescription = "Find in PDF", glyph = ChromeGlyph.SEARCH, onClick = onFind)
            }
        }
    }
}

@Composable
private fun SelectionColorControls(
    activeColor: Int,
    expanded: Boolean,
    targetKind: PdfAnnotationKind,
    penColors: List<Int>,
    highlighterColors: List<Int>,
    enabled: Boolean,
    onToggle: () -> Unit,
    onPick: (Int) -> Unit,
) {
    ActiveColorDotTrigger(
        argb = activeColor,
        expanded = expanded,
        enabled = enabled,
        onClick = onToggle,
    )
    ExpandableQuickColorDrawer(
        visible = expanded,
        kind = targetKind,
        penColors = penColors,
        highlighterColors = highlighterColors,
        selectedRgb = activeColor and 0x00FFFFFF,
        enabled = enabled,
        onPickColor = onPick,
    )
}

/**
 * Floating inline editor shown when tapping an existing highlight, underline, or strikethrough on a PDF page.
 */
@Composable
internal fun PdfAnnotationEditAnchor(
    pane: PaneState,
    canvasSizePx: IntSize,
    penColors: List<Int> = PenPalette.COLORS,
    highlighterColors: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val closing = LocalFloatingSurfaceClosing.current
    val live = if (!closing) pane.activePdfAnnotation else null
    val overlay = rememberClosingArgument(live) ?: return
    var preferAbove by remember { mutableStateOf(false) }
    val box = PdfBarBox(
        overlay.screenRect.left,
        overlay.screenRect.top,
        overlay.screenRect.right,
        overlay.screenRect.bottom,
    )
    Box(
        modifier = modifier.placeOverPdfSpans(
            spans = listOf(box),
            active = box,
            avoid = null,
            canvasSizePx = canvasSizePx,
            safeInsets = safeInsets,
            onDirection = { above -> if (preferAbove != above) preferAbove = above },
        ),
    ) {
        PdfAnnotationEditBar(
            overlay = overlay,
            canEdit = !pane.isReadOnly,
            penColors = penColors,
            highlighterColors = highlighterColors,
            onRecolor = { argb ->
                pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withColor(overlay.kind, argb)
                pane.surface?.recolorActivePdfAnnotation(argb)
            },
            onConvertKind = { targetKind ->
                pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withActive(targetKind)
                pane.surface?.convertActivePdfAnnotation(targetKind, overlay.colorArgb)
            },
            onDelete = { pane.surface?.deleteActivePdfAnnotation() },
            modifier = Modifier.liquidGlassSpringAnimation(
                origin = TransformOrigin(0.5f, if (preferAbove) 1f else 0f),
            ),
        )
    }
}

@Composable
internal fun PdfAnnotationEditBar(
    overlay: PdfAnnotationOverlay,
    canEdit: Boolean,
    onRecolor: (Int) -> Unit,
    onConvertKind: (PdfAnnotationKind) -> Unit,
    onDelete: () -> Unit,
    penColors: List<Int> = PenPalette.COLORS,
    highlighterColors: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
    modifier: Modifier = Modifier,
) {
    var paletteExpanded by remember(overlay.pageIndex, overlay.layerIndex, overlay.elementIndex) { mutableStateOf(false) }
    val activeRgb = overlay.colorArgb and 0x00FFFFFF
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Row(
            modifier = Modifier
                .smoothContainerSize()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 2.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            for (kind in PdfAnnotationKind.entries) {
                PdfStyleSlot(
                    kind = kind,
                    selected = overlay.kind == kind,
                    enabled = canEdit,
                    onClick = { onConvertKind(kind) },
                )
            }
            PdfHairlineDivider()
            ActiveColorDotTrigger(
                argb = overlay.colorArgb,
                expanded = paletteExpanded,
                enabled = canEdit,
                onClick = { paletteExpanded = !paletteExpanded },
            )
            ExpandableQuickColorDrawer(
                visible = paletteExpanded,
                kind = overlay.kind,
                penColors = penColors,
                highlighterColors = highlighterColors,
                selectedRgb = activeRgb,
                enabled = canEdit,
                onPickColor = { argb ->
                    onRecolor(argb)
                    paletteExpanded = false
                },
            )
            PdfHairlineDivider()
            PdfBarIcon(
                contentDescription = "Delete annotation",
                glyph = ChromeGlyph.DELETE,
                tint = MaterialTheme.colorScheme.error,
                enabled = canEdit,
                onClick = onDelete,
            )
        }
    }
}

/**
 * Measures and positions a floating PDF bar synchronously in the layout pass so frame 0 opens at its
 * true coordinates with zero hidden-frame flicker or mid-spring jump.
 */
@Composable
internal fun Modifier.placeOverPdfSpans(
    spans: List<PdfBarBox>,
    active: PdfBarBox?,
    avoid: PdfBarBox?,
    canvasSizePx: IntSize,
    safeInsets: PaddingValues,
    onDirection: (preferAbove: Boolean) -> Unit,
): Modifier {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val gapPx = with(density) { 10.dp.roundToPx() }.toFloat()
    val marginPx = with(density) { 8.dp.roundToPx() }.toFloat()
    val safeLeftPx = with(density) { safeInsets.calculateStartPadding(layoutDirection).roundToPx() }.toFloat()
    val safeRightPx = with(density) { safeInsets.calculateEndPadding(layoutDirection).roundToPx() }.toFloat()
    val safeTopPx = with(density) { safeInsets.calculateTopPadding().roundToPx() }.toFloat()
    val safeBottomPx = with(density) { safeInsets.calculateBottomPadding().roundToPx() }.toFloat()
    val maxBarWidthDp = with(density) {
        (canvasSizePx.width - safeLeftPx - safeRightPx - 2f * marginPx).coerceAtLeast(0f).toDp()
    }
    return this
        .widthIn(max = maxBarWidthDp)
        .layout { measurable, constraints ->
            val maxW = (canvasSizePx.width - safeLeftPx - safeRightPx - 2f * marginPx)
                .roundToInt()
                .coerceAtLeast(1)
            val childConstraints = constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = minOf(constraints.maxWidth, maxW),
            )
            val placeable = measurable.measure(childConstraints)
            val placed = PdfTextBarPlacement.offset(
                spans = spans,
                active = active,
                barWidth = placeable.width.toFloat(),
                barHeight = placeable.height.toFloat(),
                canvasWidth = canvasSizePx.width.toFloat(),
                canvasHeight = canvasSizePx.height.toFloat(),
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
                val anchorTop = (active ?: spans.firstOrNull())?.top ?: placed.y
                onDirection(placed.y + placeable.height <= anchorTop + 1f)
                val px = placed.x.roundToInt()
                val py = placed.y.roundToInt()
                val w = if (constraints.hasBoundedWidth) constraints.maxWidth else px + placeable.width
                val h = if (constraints.hasBoundedHeight) constraints.maxHeight else py + placeable.height
                layout(w.coerceAtLeast(px + placeable.width), h.coerceAtLeast(py + placeable.height)) {
                    placeable.placeRelative(px, py)
                }
            }
        }
}

@Composable
private fun PdfHairlineDivider() {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(16.dp)
            .background(rememberChromeInk().copy(alpha = 0.18f)),
    )
}

@Composable
private fun PdfStyleSlot(
    kind: PdfAnnotationKind,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val chromeInk = rememberChromeInk()
    val bg by animateColorAsState(
        targetValue = when {
            selected -> scheme.primaryContainer
            focused -> scheme.primary.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
        label = "pdfStyleBg",
    )
    val tint by animateColorAsState(
        targetValue = when {
            !enabled -> chromeInk.copy(alpha = 0.40f)
            selected -> scheme.primary
            else -> chromeInk
        },
        animationSpec = tween(160),
        label = "pdfStyleTint",
    )
    Box(
        modifier = Modifier
            .size(BarTarget)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = kind.label
                this.selected = selected
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clip(SlotShape)
            .background(bg)
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) scheme.primary else Color.Transparent,
                shape = SlotShape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = kind.styleIcon(),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ActiveColorDotTrigger(
    argb: Int,
    expanded: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val chromeInk = rememberChromeInk()
    val ringColor by animateColorAsState(
        targetValue = when {
            focused || expanded -> scheme.primary
            else -> chromeInk.copy(alpha = 0.28f)
        },
        animationSpec = tween(160),
        label = "activeColorRing",
    )
    val dotColor by animateColorAsState(
        targetValue = Color(argb).copy(alpha = if (enabled) 1f else 0.40f),
        animationSpec = tween(160),
        label = "activeColorDot",
    )
    Box(
        modifier = Modifier
            .size(BarTarget)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = "Choose colour"
                this.selected = expanded
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(dotColor)
                .border(
                    width = if (expanded || focused) 2.dp else 1.5.dp,
                    color = ringColor,
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun ExpandableQuickColorDrawer(
    visible: Boolean,
    kind: PdfAnnotationKind,
    penColors: List<Int>,
    highlighterColors: List<Int>,
    selectedRgb: Int?,
    enabled: Boolean,
    onPickColor: (Int) -> Unit,
) {
    val quickColors = remember(kind, penColors, highlighterColors) {
        PdfAnnotationPalette.quickColorsFor(kind, penColors, highlighterColors)
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + expandHorizontally(expandFrom = Alignment.Start, animationSpec = tween(180)),
        exit = fadeOut(tween(110)) + shrinkHorizontally(shrinkTowards = Alignment.Start, animationSpec = tween(150)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            for (argb in quickColors) {
                val isSelected = selectedRgb != null && (argb and 0x00FFFFFF) == selectedRgb
                QuickColorDot(
                    kind = kind,
                    argb = argb,
                    isSelected = isSelected,
                    enabled = enabled,
                    onClick = { onPickColor(argb) },
                )
            }
        }
    }
}

@Composable
private fun QuickColorDot(
    kind: PdfAnnotationKind,
    argb: Int,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val name = quickTextColorName(argb)
    var focused by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val chromeInk = rememberChromeInk()
    val ring by animateColorAsState(
        targetValue = when {
            focused || isSelected -> scheme.primary
            else -> chromeInk.copy(alpha = 0.25f)
        },
        animationSpec = tween(150),
        label = "quickDotRing",
    )
    val ink = Color(argb).copy(alpha = if (enabled) 1f else 0.40f)
    Box(
        modifier = Modifier
            .size(28.dp)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = "Colour: $name"
                this.selected = isSelected
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (kind == PdfAnnotationKind.HIGHLIGHT) ink else chromeInk.copy(alpha = 0.08f))
                .border(width = if (isSelected || focused) 2.dp else 1.dp, color = ring, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            when (kind) {
                PdfAnnotationKind.HIGHLIGHT -> Unit
                PdfAnnotationKind.UNDERLINE -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.5.dp),
                ) {
                    Box(Modifier.width(8.dp).height(1.5.dp).clip(CircleShape).background(chromeInk.copy(alpha = 0.35f)))
                    Box(Modifier.width(10.dp).height(2.dp).clip(CircleShape).background(ink))
                }
                PdfAnnotationKind.STRIKETHROUGH -> Box(
                    Modifier.width(10.dp).height(2.dp).clip(CircleShape).background(ink),
                )
            }
        }
    }
}

@Composable
private fun PdfBarIcon(
    contentDescription: String,
    glyph: ChromeGlyph,
    tint: Color = rememberChromeInk(),
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(BarTarget)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                this.contentDescription = contentDescription
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clip(SlotShape)
            .background(if (focused) scheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            glyph.imageVector(),
            contentDescription = null,
            tint = if (enabled) tint else tint.copy(alpha = 0.40f),
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun PdfAnnotationKind.styleIcon(): ImageVector = when (this) {
    PdfAnnotationKind.HIGHLIGHT -> ToolGlyph.HIGHLIGHTER.imageVector()
    PdfAnnotationKind.UNDERLINE -> ChromeGlyph.UNDERLINE.imageVector()
    PdfAnnotationKind.STRIKETHROUGH -> ChromeGlyph.STRIKETHROUGH.imageVector()
}

private fun quickTextColorName(argb: Int): String {
    val opaque = PenPalette.opaque(argb)
    return when (opaque) {
        PenPalette.BLACK -> "Black"
        PenPalette.RED -> "Red"
        PenPalette.GREEN -> "Green"
        PenPalette.BLUE -> "Blue"
        PenPalette.ORANGE -> "Orange"
        PenPalette.YELLOW -> "Yellow"
        PenPalette.MAGENTA -> "Magenta"
        PenPalette.WHITE -> "White"
        PenPalette.CYAN -> "Cyan"
        PenPalette.PASTEL_PINK -> "Pink"
        PenPalette.LAVENDER -> "Lavender"
        else -> "#%06X".format(opaque and 0x00FFFFFF)
    }
}
