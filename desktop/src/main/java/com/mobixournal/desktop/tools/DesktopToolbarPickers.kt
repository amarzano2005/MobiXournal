package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.circuitKindLabel
import com.mobixournal.render.CircuitFamily
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind
import kotlin.math.roundToInt

internal val TOOLBAR_LINE_TOOLS = listOf(
    DesktopTool.LINE,
    DesktopTool.SPLINE,
    DesktopTool.ARROW,
    DesktopTool.DOUBLE_ARROW,
    DesktopTool.DIMENSION,
)

internal val TOOLBAR_SHAPE_TOOLS = listOf(
    DesktopTool.RECTANGLE,
    DesktopTool.ELLIPSE,
    DesktopTool.TRIANGLE,
    DesktopTool.TRAPEZOID,
    DesktopTool.POLYGON,
)

internal val TOOLBAR_STEM_TOOLS = listOf(
    DesktopTool.AXES,
    DesktopTool.PLOT,
    DesktopTool.TABLE,
)

@Composable
internal fun rememberToolbarPopupProvider(): ClampedPopupPositionProvider {
    val density = LocalDensity.current
    return remember(density) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { 4.dp.roundToPx() },
            marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() },
        )
    }
}

/** Shapes dropdown picker: 3x3 tool grid with contextual sub-options for Triangle, Trapezoid, and Polygon. */
@Composable
internal fun ShapesToolbarPicker(
    current: DesktopTool,
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = rememberToolbarPopupProvider()
    val hasOptions = current == DesktopTool.TRIANGLE ||
        current == DesktopTool.TRAPEZOID ||
        current == DesktopTool.POLYGON
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier
                .width(304.dp)
                .glassSurface()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Shapes", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            TOOLBAR_SHAPE_TOOLS.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { shape ->
                        val shapeHasOptions = shape == DesktopTool.TRIANGLE ||
                            shape == DesktopTool.TRAPEZOID ||
                            shape == DesktopTool.POLYGON
                        ShapePickerCell(shape, shape == current, Modifier.weight(1f)) {
                            if (shapeHasOptions && shape != current) {
                                onSelect(shape)
                            } else if (shapeHasOptions) {
                                onDismiss()
                            } else {
                                onSelect(shape)
                                onDismiss()
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (hasOptions) {
                when (current) {
                    DesktopTool.TRIANGLE -> TriangleVariantSection(figures, onSelect, onDismiss)
                    DesktopTool.TRAPEZOID -> TrapezoidVariantSection(figures, onSelect, onDismiss)
                    DesktopTool.POLYGON -> PolygonSidesSection(figures, onSelect, onDismiss)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun ShapePickerCell(
    tool: DesktopTool,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val tint = if (active) DesktopTheme.ink else DesktopTheme.chromeInk
    Row(
        modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.controlShape)
            .border(
                1.dp,
                if (active) DesktopTheme.accent else Color.Transparent,
                DesktopTheme.controlShape,
            )
            .hoverFill(DesktopTheme.controlShape, active = active)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(14.dp)) { drawToolGlyph(tool.glyph, tint) }
        Text(
            text = tool.label,
            color = DesktopTheme.ink,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TriangleVariantSection(
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    DesktopGroupBox("Triangle options", itemSpacing = 6.dp) {
        TriangleKind.entries.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { kind ->
                    val picked = figures.shape.triangleKind == kind
                    CompactVariantChip(kind.label, picked, Modifier.weight(1f)) {
                        figures.onShape(figures.shape.copy(triangleKind = kind))
                        onSelect(DesktopTool.TRIANGLE)
                        onDismiss()
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        DesktopButton(
            label = "Configure angles\u2026",
            variant = DesktopButtonVariant.Secondary,
            minHeight = 26.dp,
            style = DesktopTheme.label,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                onSelect(DesktopTool.TRIANGLE)
                onDismiss()
                figures.onOpenDialog(DesktopTool.TRIANGLE)
            },
        )
    }
}

@Composable
private fun TrapezoidVariantSection(
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    DesktopGroupBox("Trapezoid options", itemSpacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TrapezoidKind.entries.forEach { kind ->
                val shortLabel = if (kind == TrapezoidKind.RIGHT) "Right" else kind.label
                val picked = figures.shape.trapezoidKind == kind
                CompactVariantChip(shortLabel, picked, Modifier.weight(1f)) {
                    figures.onShape(figures.shape.copy(trapezoidKind = kind))
                    onSelect(DesktopTool.TRAPEZOID)
                    onDismiss()
                }
            }
        }
        DesktopButton(
            label = "Configure angles\u2026",
            variant = DesktopButtonVariant.Secondary,
            minHeight = 26.dp,
            style = DesktopTheme.label,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                onSelect(DesktopTool.TRAPEZOID)
                onDismiss()
                figures.onOpenDialog(DesktopTool.TRAPEZOID)
            },
        )
    }
}

@Composable
private fun PolygonSidesSection(
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val quickPresets = listOf(3, 4, 5, 6, 8)
    DesktopGroupBox("Polygon options", itemSpacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Sides", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
            Spacer(Modifier.weight(1f))
            DesktopSpinBox(
                value = figures.shape.polygonSides.toDouble(),
                onValueChange = { next ->
                    val clamped = next.roundToInt().coerceIn(
                        ShapeBuilder.MIN_POLYGON_SIDES,
                        ShapeBuilder.MAX_POLYGON_SIDES,
                    )
                    figures.onShape(figures.shape.withPolygonSides(clamped))
                    onSelect(DesktopTool.POLYGON)
                },
                range = ShapeBuilder.MIN_POLYGON_SIDES.toDouble()..ShapeBuilder.MAX_POLYGON_SIDES.toDouble(),
                step = 1.0,
                decimals = 0,
                height = 24.dp,
                modifier = Modifier.width(72.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            quickPresets.forEach { sides ->
                CompactVariantChip(sides.toString(), figures.shape.polygonSides == sides, Modifier.weight(1f)) {
                    figures.onShape(figures.shape.withPolygonSides(sides))
                    onSelect(DesktopTool.POLYGON)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun CompactVariantChip(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val borderMod = if (active) {
        Modifier.border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape)
    } else {
        Modifier.gtkBevelBorder(DesktopTheme.border, DesktopTheme.bevelHighlight, DesktopTheme.controlRadius)
    }
    Box(
        modifier
            .height(26.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else DesktopTheme.control, DesktopTheme.controlShape)
            .then(borderMod)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = DesktopTheme.ink,
            style = DesktopTheme.label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Lines & arrows dropdown picker: Line, Spline, Arrow, and Double arrow with shortcuts. */
@Composable
internal fun LinesToolbarPicker(
    current: DesktopTool,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    ToolbarToolListPicker(TOOLBAR_LINE_TOOLS, current, 208.dp, onSelect, onDismiss)
}

/** STEM dropdown picker: Axes, Plot, and Table. */
@Composable
internal fun StemToolbarPicker(
    current: DesktopTool,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    ToolbarToolListPicker(TOOLBAR_STEM_TOOLS, current, 190.dp, onSelect, onDismiss)
}

@Composable
private fun ToolbarToolListPicker(
    tools: List<DesktopTool>,
    current: DesktopTool,
    width: Dp,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = rememberToolbarPopupProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier
                .width(width)
                .glassSurface()
                .padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            tools.forEach { tool ->
                val picked = tool == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(DesktopTheme.popupRowHeight)
                        .clip(DesktopTheme.popupRowShape)
                        .hoverFill(DesktopTheme.popupRowShape)
                        .pointerInput(tool) {
                            detectTapGestures {
                                onSelect(tool)
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Canvas(Modifier.size(16.dp)) {
                        drawToolGlyph(tool.glyph, if (picked) DesktopTheme.accent else DesktopTheme.chromeInk)
                    }
                    Text(
                        tool.label,
                        color = if (picked) DesktopTheme.accent else DesktopTheme.ink,
                        style = DesktopTheme.label,
                        modifier = Modifier.weight(1f),
                    )
                    Text(tool.shortcut, color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
                }
            }
        }
    }
}

/** Circuit component picker with Passive / Active / Logic family tabs and real [drawCircuitSymbol] previews. */
@Composable
internal fun CircuitToolbarPicker(
    initialFamily: CircuitFamily,
    circuitKinds: Map<CircuitFamily, ShapeKind>,
    onPickPart: (CircuitFamily, ShapeKind) -> Unit,
    onDismiss: () -> Unit,
) {
    var family by remember(initialFamily) { mutableStateOf(initialFamily) }
    val currentKind = circuitKinds[family] ?: family.face
    val provider = rememberToolbarPopupProvider()

    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier
                .width(296.dp)
                .glassSurface()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CircuitFamily.entries.forEach { entry ->
                    val label = when (entry) {
                        CircuitFamily.PASSIVE -> "Passive"
                        CircuitFamily.ACTIVE -> "Active"
                        CircuitFamily.LOGIC -> "Logic"
                    }
                    CompactVariantChip(label, entry == family, Modifier.weight(1f)) {
                        family = entry
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
            family.members.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { kind ->
                        CircuitPickerCell(kind, kind == currentKind, Modifier.weight(1f)) {
                            onPickPart(family, kind)
                            onDismiss()
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CircuitPickerCell(
    kind: ShapeKind,
    picked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val tint = if (picked) DesktopTheme.ink else DesktopTheme.chromeInk
    Column(
        modifier
            .clip(DesktopTheme.controlShape)
            .background(if (picked) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.controlShape)
            .border(
                1.dp,
                if (picked) DesktopTheme.accent else Color.Transparent,
                DesktopTheme.controlShape,
            )
            .hoverFill(DesktopTheme.controlShape, active = picked)
            .pointerInput(kind) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(24.dp)) { drawCircuitSymbol(kind, tint) }
        Text(
            text = circuitPickerLabel(kind),
            color = DesktopTheme.ink,
            style = DesktopTheme.label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun circuitPickerLabel(kind: ShapeKind): String = when (kind) {
    ShapeKind.RESISTOR -> "Resistor"
    ShapeKind.CAPACITOR -> "Capacitor"
    ShapeKind.INDUCTOR -> "Inductor"
    ShapeKind.GROUND -> "Ground"
    ShapeKind.SWITCH_OPEN -> "Switch open"
    ShapeKind.SWITCH_CLOSED -> "Switch closed"
    ShapeKind.JUNCTION -> "Junction"
    ShapeKind.DIODE -> "Diode"
    ShapeKind.LED -> "LED"
    ShapeKind.ZENER_DIODE -> "Zener diode"
    ShapeKind.OPAMP -> "Op-amp"
    ShapeKind.BJT_NPN -> "BJT NPN"
    ShapeKind.BJT_PNP -> "BJT PNP"
    ShapeKind.DC_SOURCE -> "DC source"
    ShapeKind.CURRENT_SOURCE -> "Current src"
    ShapeKind.TRANSFORMER -> "Transformer"
    ShapeKind.AND_GATE -> "AND"
    ShapeKind.OR_GATE -> "OR"
    ShapeKind.NOT_GATE -> "NOT"
    ShapeKind.NAND_GATE -> "NAND"
    ShapeKind.NOR_GATE -> "NOR"
    ShapeKind.XOR_GATE -> "XOR"
    ShapeKind.XNOR_GATE -> "XNOR"
    ShapeKind.BUFFER_GATE -> "Buffer"
    else -> circuitKindLabel(kind)
}

/** Shared helper for a small dropdown chevron badge inside toolbar tool slots. */
@Composable
internal fun ToolbarSlotChevron(active: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(8.dp)) {
        drawDesktopChromeGlyph(
            DesktopChromeGlyph.CHEVRON_DOWN,
            if (active) DesktopTheme.accent else DesktopTheme.inkSecondary,
        )
    }
}
