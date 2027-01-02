package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.ink.ColourEditorTarget
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.io.saveOrPick
import com.mobixournal.desktop.settings.BarToolItem
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.FocusDeckDock
import com.mobixournal.desktop.settings.FocusDeckStyle
import com.mobixournal.desktop.tools.ClampedPopupPositionProvider
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopRichText
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.FloatingSurface
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.HIGHLIGHTER_BAR_STROKES
import com.mobixournal.desktop.tools.PEN_BAR_STROKES
import com.mobixournal.desktop.tools.TOOLBAR_LINE_TOOLS
import com.mobixournal.desktop.tools.TOOLBAR_SHAPE_TOOLS
import com.mobixournal.desktop.tools.TOOLBAR_STEM_TOOLS
import com.mobixournal.desktop.tools.ThicknessBarButton
import com.mobixournal.desktop.tools.ToolbarColorDot
import com.mobixournal.desktop.tools.WIDTH_TIER_LABELS
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.tools.selectTool
import com.mobixournal.desktop.tools.textSizeFor
import com.mobixournal.desktop.sheet.circuitFamilyOf
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class FocusPopup { NONE, ERASER, TEXT, LINES, SHAPES, STEM, CIRCUITS, SELECT, GUIDES, MORE, INK }

@Composable
internal fun rememberFocusPopupProvider(dock: FocusDeckDock): ClampedPopupPositionProvider {
    val density = LocalDensity.current
    return remember(density, dock) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { 6.dp.roundToPx() },
            marginPx = with(density) { 8.dp.roundToPx() },
            preferRight = dock.isVertical,
        )
    }
}

@Composable
internal fun FocusDeckTools(
    state: DesktopShellState,
    dock: FocusDeckDock,
    onInsertImagePicker: () -> Unit,
) {
    val tool = state.tools.current
    val vertical = dock.isVertical
    val provider = rememberFocusPopupProvider(dock)
    var openPopup by remember { mutableStateOf(FocusPopup.NONE) }
    val guard = remember { DismissGuard() }
    val toggle: (FocusPopup) -> Unit = { target ->
        if (openPopup == target) openPopup = FocusPopup.NONE
        else if (guard.mayOpen(target)) openPopup = target
    }
    val dismiss: (FocusPopup) -> Unit = { target ->
        guard.closed(target)
        if (openPopup == target) openPopup = FocusPopup.NONE
    }
    state.prefs.focus.items.forEach { item ->
        FocusDeckToolEntry(
            item = item,
            tool = tool,
            vertical = vertical,
            openPopup = openPopup,
            provider = provider,
            state = state,
            onToggle = toggle,
            onDismiss = dismiss,
            onInsertImagePicker = onInsertImagePicker,
        )
    }
    if (state.prefs.focus.showMoreMenu) {
        FocusMoreToolsButton(
            tool = tool,
            menuOpen = openPopup == FocusPopup.MORE,
            provider = provider,
            onToggle = { toggle(FocusPopup.MORE) },
            onDismiss = { dismiss(FocusPopup.MORE) },
            onPickTool = { state.selectTool(it); dismiss(FocusPopup.MORE) },
            onInsertImage = { dismiss(FocusPopup.MORE); onInsertImagePicker() },
        )
    }
}

@Composable
private fun FocusDeckToolEntry(
    item: BarToolItem,
    tool: DesktopTool,
    vertical: Boolean,
    openPopup: FocusPopup,
    provider: ClampedPopupPositionProvider,
    state: DesktopShellState,
    onToggle: (FocusPopup) -> Unit,
    onDismiss: (FocusPopup) -> Unit,
    onInsertImagePicker: () -> Unit,
) {
    val eraserFace = if (tool == DesktopTool.ERASER_WHOLE) DesktopTool.ERASER_WHOLE else DesktopTool.ERASER
    val textFace = if (tool == DesktopTool.MATH) DesktopTool.MATH else DesktopTool.TEXT
    val selectFace = when (tool) {
        DesktopTool.LASSO -> DesktopTool.LASSO
        DesktopTool.BG_SELECT -> DesktopTool.BG_SELECT
        else -> DesktopTool.MARQUEE
    }
    val linesFace = tool.takeIf { it in TOOLBAR_LINE_TOOLS } ?: DesktopTool.LINE
    val shapesFace = tool.takeIf { it in TOOLBAR_SHAPE_TOOLS } ?: DesktopTool.RECTANGLE
    val stemFace = tool.takeIf { it in TOOLBAR_STEM_TOOLS } ?: DesktopTool.PLOT
    val circuitFace = tool.takeIf { circuitFamilyOf(it) != null } ?: DesktopTool.CIRCUIT
    val guideFace = if (tool == DesktopTool.COMPASS) DesktopTool.COMPASS else DesktopTool.SETSQUARE
    when (item) {
        BarToolItem.PEN -> FocusToolSlot(DesktopTool.PEN, tool == DesktopTool.PEN) { state.selectTool(DesktopTool.PEN) }
        BarToolItem.HIGHLIGHTER -> FocusToolSlot(DesktopTool.HIGHLIGHTER, tool == DesktopTool.HIGHLIGHTER) { state.selectTool(DesktopTool.HIGHLIGHTER) }
        BarToolItem.TEXT_ONLY -> FocusToolSlot(DesktopTool.TEXT, tool == DesktopTool.TEXT) { state.selectTool(DesktopTool.TEXT) }
        BarToolItem.FORMULA -> FocusToolSlot(DesktopTool.MATH, tool == DesktopTool.MATH) { state.selectTool(DesktopTool.MATH) }
        BarToolItem.AXES -> FocusToolSlot(DesktopTool.AXES, tool == DesktopTool.AXES) { state.selectTool(DesktopTool.AXES) }
        BarToolItem.PLOT -> FocusToolSlot(DesktopTool.PLOT, tool == DesktopTool.PLOT) { state.selectTool(DesktopTool.PLOT) }
        BarToolItem.TABLE -> FocusToolSlot(DesktopTool.TABLE, tool == DesktopTool.TABLE) { state.selectTool(DesktopTool.TABLE) }
        BarToolItem.HAND -> FocusToolSlot(DesktopTool.HAND, tool == DesktopTool.HAND) { state.selectTool(DesktopTool.HAND) }
        BarToolItem.VERTICAL_SPACE -> FocusToolSlot(DesktopTool.VERTICAL_SPACE, tool == DesktopTool.VERTICAL_SPACE) { state.selectTool(DesktopTool.VERTICAL_SPACE) }
        BarToolItem.IMAGE -> DesktopIconButton("Insert image", onInsertImagePicker, size = 26.dp) {
            Canvas(Modifier.size(15.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.PICTURE, DesktopTheme.chromeInk) }
        }
        BarToolItem.ERASER_GROUP -> FocusSplitSlot(eraserFace, tool == DesktopTool.ERASER || tool == DesktopTool.ERASER_WHOLE, vertical, openPopup == FocusPopup.ERASER, { state.selectTool(eraserFace) }, { onToggle(FocusPopup.ERASER) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.ERASER) }) {
                FocusMenuRow("Standard eraser", "E", tool == DesktopTool.ERASER) { state.selectTool(DesktopTool.ERASER); onDismiss(FocusPopup.ERASER) }
                FocusMenuRow("Whole-stroke eraser", "Shift+E", tool == DesktopTool.ERASER_WHOLE) { state.selectTool(DesktopTool.ERASER_WHOLE); onDismiss(FocusPopup.ERASER) }
            }
        }
        BarToolItem.TEXT_GROUP -> FocusSplitSlot(textFace, tool == DesktopTool.TEXT || tool == DesktopTool.MATH, vertical, openPopup == FocusPopup.TEXT, { state.selectTool(textFace) }, { onToggle(FocusPopup.TEXT) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.TEXT) }) {
                FocusMenuRow("Text box", "X", tool == DesktopTool.TEXT) { state.selectTool(DesktopTool.TEXT); onDismiss(FocusPopup.TEXT) }
                FocusMenuRow("Formula (LaTeX / Typst)", "Shift+T", tool == DesktopTool.MATH) { state.selectTool(DesktopTool.MATH); onDismiss(FocusPopup.TEXT) }
            }
        }
        BarToolItem.LINES_GROUP -> FocusSplitSlot(linesFace, tool in TOOLBAR_LINE_TOOLS, vertical, openPopup == FocusPopup.LINES, { state.selectTool(linesFace) }, { onToggle(FocusPopup.LINES) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.LINES) }) {
                FocusMenuRow("Line", "L", tool == DesktopTool.LINE) { state.selectTool(DesktopTool.LINE); onDismiss(FocusPopup.LINES) }
                FocusMenuRow("Spline", "", tool == DesktopTool.SPLINE) { state.selectTool(DesktopTool.SPLINE); onDismiss(FocusPopup.LINES) }
                FocusMenuRow("Arrow", "A", tool == DesktopTool.ARROW) { state.selectTool(DesktopTool.ARROW); onDismiss(FocusPopup.LINES) }
                FocusMenuRow("Double arrow", "Shift+A", tool == DesktopTool.DOUBLE_ARROW) { state.selectTool(DesktopTool.DOUBLE_ARROW); onDismiss(FocusPopup.LINES) }
            }
        }
        BarToolItem.SHAPES_GROUP -> FocusSplitSlot(shapesFace, tool in TOOLBAR_SHAPE_TOOLS, vertical, openPopup == FocusPopup.SHAPES, { state.selectTool(shapesFace) }, { onToggle(FocusPopup.SHAPES) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.SHAPES) }) {
                FocusMenuRow("Rectangle", "R", tool == DesktopTool.RECTANGLE) { state.selectTool(DesktopTool.RECTANGLE); onDismiss(FocusPopup.SHAPES) }
                FocusMenuRow("Ellipse", "C", tool == DesktopTool.ELLIPSE) { state.selectTool(DesktopTool.ELLIPSE); onDismiss(FocusPopup.SHAPES) }
                FocusMenuRow("Triangle", "Alt+R", tool == DesktopTool.TRIANGLE) { state.selectTool(DesktopTool.TRIANGLE); onDismiss(FocusPopup.SHAPES) }
                FocusMenuRow("Trapezoid", "Alt+Z", tool == DesktopTool.TRAPEZOID) { state.selectTool(DesktopTool.TRAPEZOID); onDismiss(FocusPopup.SHAPES) }
                FocusMenuRow("Polygon", "P", tool == DesktopTool.POLYGON) { state.selectTool(DesktopTool.POLYGON); onDismiss(FocusPopup.SHAPES) }
            }
        }
        BarToolItem.STEM_GROUP -> FocusSplitSlot(stemFace, tool in TOOLBAR_STEM_TOOLS, vertical, openPopup == FocusPopup.STEM, { state.selectTool(stemFace) }, { onToggle(FocusPopup.STEM) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.STEM) }) {
                FocusMenuRow("Axes", "Shift+X", tool == DesktopTool.AXES) { state.selectTool(DesktopTool.AXES); onDismiss(FocusPopup.STEM) }
                FocusMenuRow("Function plot", "M", tool == DesktopTool.PLOT) { state.selectTool(DesktopTool.PLOT); onDismiss(FocusPopup.STEM) }
                FocusMenuRow("Table", "T", tool == DesktopTool.TABLE) { state.selectTool(DesktopTool.TABLE); onDismiss(FocusPopup.STEM) }
            }
        }
        BarToolItem.CIRCUITS_GROUP -> FocusToolSlot(circuitFace, circuitFamilyOf(tool) != null) { state.selectTool(circuitFace) }
        BarToolItem.SELECT_GROUP -> FocusSplitSlot(selectFace, tool == DesktopTool.MARQUEE || tool == DesktopTool.LASSO || tool == DesktopTool.BG_SELECT, vertical, openPopup == FocusPopup.SELECT, { state.selectTool(selectFace) }, { onToggle(FocusPopup.SELECT) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.SELECT) }) {
                FocusMenuRow("Rectangle select", "S", tool == DesktopTool.MARQUEE) { state.selectTool(DesktopTool.MARQUEE); onDismiss(FocusPopup.SELECT) }
                FocusMenuRow("Lasso select", "V", tool == DesktopTool.LASSO) { state.selectTool(DesktopTool.LASSO); onDismiss(FocusPopup.SELECT) }
                FocusMenuRow("Background select", "", tool == DesktopTool.BG_SELECT) { state.selectTool(DesktopTool.BG_SELECT); onDismiss(FocusPopup.SELECT) }
            }
        }
        BarToolItem.GUIDES_GROUP -> FocusSplitSlot(guideFace, tool == DesktopTool.SETSQUARE || tool == DesktopTool.COMPASS, vertical, openPopup == FocusPopup.GUIDES, { state.selectTool(guideFace) }, { onToggle(FocusPopup.GUIDES) }) {
            FocusPopupList(provider, { onDismiss(FocusPopup.GUIDES) }) {
                FocusMenuRow("Setsquare", "Q", tool == DesktopTool.SETSQUARE) { state.selectTool(DesktopTool.SETSQUARE); onDismiss(FocusPopup.GUIDES) }
                FocusMenuRow("Compass", "Shift+Q", tool == DesktopTool.COMPASS) { state.selectTool(DesktopTool.COMPASS); onDismiss(FocusPopup.GUIDES) }
            }
        }
        BarToolItem.DIVIDER -> Unit
    }
}

@Composable
private fun FocusMoreToolsButton(
    tool: DesktopTool,
    menuOpen: Boolean,
    provider: ClampedPopupPositionProvider,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onPickTool: (DesktopTool) -> Unit,
    onInsertImage: () -> Unit,
) {
    Box {
        DesktopIconButton("More tools", onToggle, size = 26.dp, picked = menuOpen) {
            Canvas(Modifier.size(15.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.MORE_HORIZ,
                    if (menuOpen) DesktopTheme.accent else DesktopTheme.chromeInk,
                )
            }
        }
        if (menuOpen) {
            FocusPopupList(provider, onDismiss, minWidth = 196.dp) {
                FocusMenuRow("Lines & arrows", "L", tool == DesktopTool.LINE) { onPickTool(DesktopTool.LINE) }
                FocusMenuRow("Shapes", "R", tool == DesktopTool.RECTANGLE) { onPickTool(DesktopTool.RECTANGLE) }
                FocusMenuRow("Insert image\u2026", "", false, onClick = onInsertImage)
                FocusPopupDivider()
                FocusMenuRow("Axes", "Shift+X", tool == DesktopTool.AXES) { onPickTool(DesktopTool.AXES) }
                FocusMenuRow("Function plot", "M", tool == DesktopTool.PLOT) { onPickTool(DesktopTool.PLOT) }
                FocusMenuRow("Table", "T", tool == DesktopTool.TABLE) { onPickTool(DesktopTool.TABLE) }
                FocusMenuRow("Circuits", "K", tool == DesktopTool.CIRCUIT) { onPickTool(DesktopTool.CIRCUIT) }
                FocusPopupDivider()
                FocusMenuRow("Setsquare", "Q", tool == DesktopTool.SETSQUARE) { onPickTool(DesktopTool.SETSQUARE) }
                FocusMenuRow("Compass", "Shift+Q", tool == DesktopTool.COMPASS) { onPickTool(DesktopTool.COMPASS) }
            }
        }
    }
}

@Composable
internal fun FocusDeckInkSection(
    state: DesktopShellState,
    tab: DesktopTab,
    dock: FocusDeckDock,
    style: FocusDeckStyle,
) {
    if (style == FocusDeckStyle.HIDDEN) return
    val tool = state.tools.current
    val vertical = dock.isVertical
    val useChip = style == FocusDeckStyle.MINIMAL || vertical
    val ink = if (tool.inkTool() != null) state.ink else state.shapeInk
    val palette = if (tool == DesktopTool.HIGHLIGHTER) state.highlighterPalette else state.penPalette
    val showText = (tool == DesktopTool.TEXT || state.textBox.box != null) && !useChip
    val isEraser = isEraserSlot(tool)

    when {
        showText -> FocusTextInlineControls(state, tab)
        isEraser && !useChip -> com.mobixournal.desktop.tools.DesktopToolbarEraser(
            eraserWidth = state.eraserWidth,
            eraserWidths = state.eraserWidths,
            onWidth = state::pickWidth,
            onRedefineSlot = state::redefineEraserSlot,
        )
        isEraser -> com.mobixournal.desktop.tools.FocusEraserChipButton(state, dock)
        useChip -> FocusInkChipButton(state, tool, ink.colour, ink.width, palette, dock)
        else -> FocusInkInlineControls(state, tool, ink.colour, ink.width, palette)
    }
}

@Composable
private fun FocusInkInlineControls(
    state: DesktopShellState,
    tool: DesktopTool,
    activeColour: Int,
    activeWidth: Float,
    palette: List<Int>,
) {
    val isHighlighter = tool == DesktopTool.HIGHLIGHTER
    val widths = if (isHighlighter) PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS else PenPalette.DEFAULT_WIDTHS
    val strokes = if (isHighlighter) HIGHLIGHTER_BAR_STROKES else PEN_BAR_STROKES
    val visiblePalette = remember(palette, activeColour) {
        val top = palette.take(5)
        if (activeColour in top || palette.size <= 5) top else top.take(4) + activeColour
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        widths.forEachIndexed { idx, w ->
            ThicknessBarButton(
                label = WIDTH_TIER_LABELS.getOrElse(idx) { "Width" },
                widthPt = w,
                barStrokeDp = strokes.getOrElse(idx) { strokes.last() },
                active = abs(activeWidth - w) < 0.05f,
                onClick = { state.pickWidth(w) },
            )
        }
        Spacer(Modifier.width(3.dp))
        visiblePalette.forEachIndexed { idx, argb ->
            val realIdx = palette.indexOf(argb).takeIf { it >= 0 } ?: idx
            ToolbarColorDot(
                argb = argb,
                active = argb == activeColour,
                onPick = { state.pickColour(argb) },
                onEdit = { state.inkState.editPaletteSwatch(realIdx) },
            )
        }
        DesktopIconButton("Pick colour from page", {
            state.eyedropper.start(onPicked = { state.pickColour(it) })
        }, size = 24.dp, shortcut = "I") {
            Canvas(Modifier.size(13.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.EYEDROPPER, DesktopTheme.chromeInk) }
        }
        DesktopIconButton("Custom colour", { state.editColour(ColourEditorTarget.NEW) }, size = 24.dp) {
            Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.ADD, DesktopTheme.chromeInk) }
        }
    }
}

@Composable
private fun FocusTextInlineControls(state: DesktopShellState, tab: DesktopTab) {
    val textBox = state.textBox
    val draft = textBox.box
    val activeStyle = remember(draft) { draft?.let { DesktopRichText.activeRunStyle(it) } }
    val sizePt = (activeStyle?.size ?: draft?.size ?: textBox.defaultSizePt ?: textSizeFor(state.ink.width)).roundToInt()
    val isBold = activeStyle?.bold ?: textBox.defaultBold
    val isItalic = activeStyle?.italic ?: textBox.defaultItalic
    val isUnderline = activeStyle?.underline ?: textBox.defaultUnderline
    val colour = activeStyle?.color ?: draft?.colour ?: textBox.defaultColour ?: state.ink.colour
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        FocusTextStepButton("${sizePt} pt", "Smaller / larger size", Modifier.focusProperties { canFocus = false }) {
            textBox.setFontSize((sizePt + 2).coerceAtMost(72).toDouble())
        }
        FocusFormatToggle("B", isBold, FontWeight.Bold, FontStyle.Normal, TextDecoration.None) { textBox.toggleBold() }
        FocusFormatToggle("I", isItalic, FontWeight.Medium, FontStyle.Italic, TextDecoration.None) { textBox.toggleItalic() }
        FocusFormatToggle("U", isUnderline, FontWeight.Medium, FontStyle.Normal, TextDecoration.Underline) { textBox.toggleUnderline() }
        ToolbarColorDot(colour, active = true, onPick = { state.editColour(ColourEditorTarget.CUSTOM) }, onEdit = { state.editColour(ColourEditorTarget.CUSTOM) })
        if (draft != null) {
            DesktopIconButton("Finish text", { textBox.commit(tab, state::edited) }, size = 24.dp) {
                Canvas(Modifier.size(13.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent) }
            }
        }
    }
}

@Composable
private fun FocusInkChipButton(
    state: DesktopShellState,
    tool: DesktopTool,
    activeColour: Int,
    activeWidth: Float,
    palette: List<Int>,
    dock: FocusDeckDock,
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val provider = rememberFocusPopupProvider(dock)
    val vertical = dock.isVertical
    val isHighlighter = tool == DesktopTool.HIGHLIGHTER
    val widths = if (isHighlighter) PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS else PenPalette.DEFAULT_WIDTHS
    val strokes = if (isHighlighter) HIGHLIGHTER_BAR_STROKES else PEN_BAR_STROKES
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box {
        Row(
            Modifier
                .height(26.dp)
                .then(if (vertical) Modifier.width(26.dp) else Modifier.padding(horizontal = 0.dp))
                .clip(DesktopTheme.controlShape)
                .background(
                    when {
                        open -> DesktopTheme.recessed
                        hovered -> DesktopTheme.hoverSlot
                        else -> Color.Transparent
                    },
                    DesktopTheme.controlShape,
                )
                .border(
                    1.dp,
                    if (open) DesktopTheme.border else Color.Transparent,
                    DesktopTheme.controlShape,
                )
                .clickable(interactionSource = interactions, indication = null, role = Role.Button) {
                    if (open) open = false else if (guard.mayOpen(Unit)) open = true
                }
                .padding(horizontal = if (vertical) 0.dp else 6.dp)
                .semantics { contentDescription = "Ink colour and width" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (vertical) Arrangement.Center else Arrangement.spacedBy(5.dp),
        ) {
            Box(
                Modifier
                    .size(13.dp)
                    .clip(DesktopTheme.controlShape)
                    .background(Color(activeColour), DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
            )
            if (!vertical) {
                Text(
                    String.format(Locale.ROOT, "%.1f", activeWidth),
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.numeric,
                )
                Canvas(Modifier.size(8.dp)) {
                    drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, DesktopTheme.inkMuted)
                }
            }
        }
        DesktopTooltip(label = "Ink colour & width", visible = hovered && !open)
        if (open) {
            FocusPopupList(provider, { guard.closed(Unit); open = false }, minWidth = 188.dp) {
                Text("Width", color = DesktopTheme.inkMuted, style = DesktopTheme.label, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    widths.forEachIndexed { idx, w ->
                        ThicknessBarButton(
                            label = WIDTH_TIER_LABELS.getOrElse(idx) { "Width" },
                            widthPt = w,
                            barStrokeDp = strokes.getOrElse(idx) { strokes.last() },
                            active = abs(activeWidth - w) < 0.05f,
                            onClick = { state.pickWidth(w) },
                        )
                    }
                }
                FocusPopupDivider()
                Text("Colour", color = DesktopTheme.inkMuted, style = DesktopTheme.label, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                Row(Modifier.padding(horizontal = 4.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    palette.take(6).forEachIndexed { idx, argb ->
                        ToolbarColorDot(argb, argb == activeColour, { state.pickColour(argb) }, { state.inkState.editPaletteSwatch(idx) })
                    }
                }
                FocusPopupDivider()
                FocusMenuRow("Pick from page", "I", false) {
                    open = false
                    state.eyedropper.start(onPicked = { state.pickColour(it) })
                }
                FocusMenuRow("Custom colour\u2026", "", false) {
                    open = false
                    state.editColour(ColourEditorTarget.NEW)
                }
            }
        }
    }
}

@Composable
internal fun FocusDeckActionsAndExit(
    state: DesktopShellState,
    tab: DesktopTab,
    dock: FocusDeckDock,
    onSavePicker: () -> Unit,
    onCollapse: () -> Unit,
    onExit: () -> Unit,
) {
    val vertical = dock.isVertical
    val focus = state.prefs.focus
    val saveTurn = rememberSavingTurn(state.isSaving)
    if (focus.showUndoRedo) {
        DesktopIconButton("Undo", { state.apply(ShellCommand.UNDO) }, size = 26.dp, enabled = tab.canUndo, shortcut = "Ctrl+Z") {
            Canvas(Modifier.size(15.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.UNDO, if (tab.canUndo) DesktopTheme.chromeInk else DesktopTheme.inkMuted)
            }
        }
        DesktopIconButton("Redo", { state.apply(ShellCommand.REDO) }, size = 26.dp, enabled = tab.canRedo, shortcut = "Ctrl+Shift+Z") {
            Canvas(Modifier.size(15.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.REDO, if (tab.canRedo) DesktopTheme.chromeInk else DesktopTheme.inkMuted)
            }
        }
    }
    if (focus.showSave) {
        Box {
            DesktopIconButton("Save", { state.saveOrPick(onSavePicker) }, size = 26.dp, enabled = tab.canSave, shortcut = "Ctrl+S") {
                Canvas(Modifier.size(15.dp)) {
                    if (state.isSaving) drawSavingArc(DesktopTheme.accent, saveTurn.value)
                    else drawDesktopChromeGlyph(DesktopChromeGlyph.SAVE, if (tab.canSave) DesktopTheme.chromeInk else DesktopTheme.inkMuted)
                }
            }
            if (tab.isDirty) {
                Box(Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).size(5.dp).clip(CircleShape).background(DesktopTheme.accent, CircleShape))
            }
        }
    }
    if (focus.showUndoRedo || focus.showSave) FocusDeckSep(vertical)
    val collapseGlyph = when (dock) {
        FocusDeckDock.BOTTOM -> DesktopChromeGlyph.CHEVRON_DOWN
        FocusDeckDock.TOP -> DesktopChromeGlyph.CHEVRON_UP
        FocusDeckDock.LEFT -> DesktopChromeGlyph.CHEVRON_LEFT
        FocusDeckDock.RIGHT -> DesktopChromeGlyph.CHEVRON_RIGHT
    }
    DesktopIconButton("Collapse deck", onCollapse, size = 26.dp) {
        Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(collapseGlyph, DesktopTheme.inkSecondary) }
    }
    if (vertical) {
        DesktopIconButton("Exit focus mode", onExit, size = 26.dp, shortcut = "Esc") {
            Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.FULLSCREEN_EXIT, DesktopTheme.chromeInk) }
        }
    } else {
        FocusDeckExitButton(onExit)
    }
}

@Composable
private fun FocusDeckExitButton(onExit: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box {
        Row(
            Modifier
                .height(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered) DesktopTheme.controlHover else DesktopTheme.control, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
                .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onExit)
                .padding(horizontal = 8.dp)
                .semantics { contentDescription = "Exit focus mode" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.size(13.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.FULLSCREEN_EXIT, DesktopTheme.ink) }
            Text("Exit", color = DesktopTheme.ink, style = DesktopTheme.label)
        }
        DesktopTooltip(label = "Exit focus mode", shortcut = "Ctrl+Shift+F / Esc", visible = hovered)
    }
}

@Composable
private fun FocusToolSlot(tool: DesktopTool, active: Boolean, onClick: () -> Unit) {
    DesktopIconButton(tool.label, onClick, size = 26.dp, picked = active, shortcut = tool.shortcut.ifEmpty { null }) {
        Canvas(Modifier.size(15.dp)) { drawToolGlyph(tool.glyph, if (active) DesktopTheme.accent else DesktopTheme.chromeInk) }
    }
}

@Composable
private fun FocusSplitSlot(
    face: DesktopTool,
    active: Boolean,
    vertical: Boolean,
    menuOpen: Boolean,
    onSelect: () -> Unit,
    onToggleMenu: () -> Unit,
    popup: @Composable () -> Unit,
) {
    Box {
        Row(
            Modifier
                .height(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (active || menuOpen) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.controlShape)
                .hoverFill(DesktopTheme.controlShape, active = active || menuOpen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(width = if (vertical) 26.dp else 23.dp, height = 26.dp)
                    .clickable(role = Role.Button, onClick = if (active) onToggleMenu else onSelect)
                    .semantics { contentDescription = face.label },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(15.dp)) { drawToolGlyph(face.glyph, if (active) DesktopTheme.accent else DesktopTheme.chromeInk) }
            }
            if (!vertical) {
                Box(
                    Modifier
                        .size(width = 11.dp, height = 26.dp)
                        .clickable(role = Role.Button, onClick = onToggleMenu)
                        .semantics { contentDescription = "${face.label} options" },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(8.dp)) {
                        drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, if (active || menuOpen) DesktopTheme.accent else DesktopTheme.inkMuted)
                    }
                }
            }
        }
        if (menuOpen) popup()
    }
}

@Composable
internal fun FocusPopupList(
    provider: ClampedPopupPositionProvider,
    onDismiss: () -> Unit,
    minWidth: androidx.compose.ui.unit.Dp = 188.dp,
    content: @Composable () -> Unit,
) {
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier.width(minWidth).glassSurface().padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) { content() }
    }
}

@Composable
private fun FocusMenuRow(label: String, shortcut: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(DesktopTheme.popupRowHeight)
            .clip(DesktopTheme.popupRowShape)
            .hoverFill(DesktopTheme.popupRowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(14.dp), contentAlignment = Alignment.CenterStart) {
            if (active) Canvas(Modifier.size(10.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent) }
        }
        Text(label, color = if (active) DesktopTheme.accent else DesktopTheme.ink, style = DesktopTheme.label, modifier = Modifier.weight(1f))
        if (shortcut.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            Text(shortcut, color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
        }
    }
}

@Composable
private fun FocusPopupDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp).height(1.dp).background(DesktopTheme.toolbarSep))
}

@Composable
private fun FocusTextStepButton(label: String, tip: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = tip },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = DesktopTheme.ink, style = DesktopTheme.numeric)
    }
}

@Composable
private fun FocusFormatToggle(
    letter: String,
    active: Boolean,
    weight: FontWeight,
    style: FontStyle,
    decoration: TextDecoration,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .focusProperties { canFocus = false }
            .size(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.controlShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            color = if (active) DesktopTheme.accent else DesktopTheme.chromeInk,
            style = DesktopTheme.label.copy(fontWeight = weight, fontStyle = style, textDecoration = decoration),
        )
    }
}
