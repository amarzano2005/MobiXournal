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

internal val TOOLBAR_SHAPE_TOOLS = listOf(
    DesktopTool.LINE,
    DesktopTool.SPLINE,
    DesktopTool.ARROW,
    DesktopTool.DOUBLE_ARROW,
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

/** Shapes dropdown picker: all 9 shape tools + Triangle/Trapezoid variants (with Scalene Angles dialog) + Polygon sides. */
@Composable
internal fun ShapesToolbarPicker(
    current: DesktopTool,
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = rememberToolbarPopupProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier
                .width(296.dp)
                .glassSurface()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Shapes", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            TOOLBAR_SHAPE_TOOLS.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { shape ->
                        ShapePickerCell(shape, shape == current, Modifier.weight(1f)) {
                            onSelect(shape)
                            onDismiss()
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
            TriangleVariantSection(figures, onSelect, onDismiss)
            TrapezoidVariantSection(figures, onSelect, onDismiss)
            PolygonSidesSection(figures, onSelect, onDismiss)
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
    val tint = if (active) DesktopTheme.accent else DesktopTheme.chromeInk
    Row(
        modifier
            .height(28.dp)
            .clip(DesktopTheme.popupRowShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.popupRowShape)
            .hoverFill(DesktopTheme.popupRowShape, active = active)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(14.dp)) { drawToolGlyph(tool.glyph, tint) }
        Text(tool.label, color = if (active) DesktopTheme.accent else DesktopTheme.ink, style = DesktopTheme.label, maxLines = 1)
    }
}

@Composable
private fun TriangleVariantSection(
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Triangle", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            SmallLinkAction("Angles…") {
                onSelect(DesktopTool.TRIANGLE)
                onDismiss()
                figures.onOpenDialog(DesktopTool.TRIANGLE)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            TriangleKind.entries.forEach { kind ->
                val picked = figures.shape.triangleKind == kind
                CompactVariantChip(kind.label, picked, Modifier.weight(1f)) {
                    figures.onShape(figures.shape.copy(triangleKind = kind))
                    onSelect(DesktopTool.TRIANGLE)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun TrapezoidVariantSection(
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Trapezoid", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            SmallLinkAction("Angles…") {
                onSelect(DesktopTool.TRAPEZOID)
                onDismiss()
                figures.onOpenDialog(DesktopTool.TRAPEZOID)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            TrapezoidKind.entries.forEach { kind ->
                val picked = figures.shape.trapezoidKind == kind
                CompactVariantChip(kind.label, picked, Modifier.weight(1f)) {
                    figures.onShape(figures.shape.copy(trapezoidKind = kind))
                    onSelect(DesktopTool.TRAPEZOID)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun PolygonSidesSection(
    figures: FigureStrip,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val sidesList = (ShapeBuilder.MIN_POLYGON_SIDES..ShapeBuilder.MAX_POLYGON_SIDES).toList()
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Polygon sides", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
        sidesList.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { sides ->
                    CompactVariantChip(sides.toString(), figures.shape.polygonSides == sides, Modifier.weight(1f)) {
                        figures.onShape(figures.shape.withPolygonSides(sides))
                        onSelect(DesktopTool.POLYGON)
                        onDismiss()
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CompactVariantChip(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else DesktopTheme.control, DesktopTheme.controlShape)
            .border(1.dp, if (active) DesktopTheme.accent else DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) DesktopTheme.accent else DesktopTheme.ink,
            style = DesktopTheme.label,
            maxLines = 1,
        )
    }
}

@Composable
private fun SmallLinkAction(label: String, onClick: () -> Unit) {
    DesktopTextAction(
        label = label,
        onClick = onClick,
        tone = DesktopTheme.accent,
        style = DesktopTheme.label,
        minHeight = 20.dp,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 1.dp),
    )
}

/** STEM dropdown picker: Axes, Plot, and Table. */
@Composable
internal fun StemToolbarPicker(
    current: DesktopTool,
    onSelect: (DesktopTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = rememberToolbarPopupProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier
                .width(190.dp)
                .glassSurface()
                .padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TOOLBAR_STEM_TOOLS.forEach { tool ->
                val picked = tool == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(DesktopTheme.popupRowShape)
                        .background(if (picked) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.popupRowShape)
                        .hoverFill(DesktopTheme.popupRowShape, active = picked)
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
                    Text(tool.label, color = DesktopTheme.ink, style = DesktopTheme.label, modifier = Modifier.weight(1f))
                    Text(tool.shortcut, color = DesktopTheme.accent, style = DesktopTheme.numeric)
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
                .glassSurface()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CircuitFamily.entries.forEach { entry ->
                    val label = when (entry) {
                        CircuitFamily.PASSIVE -> "Passive"
                        CircuitFamily.ACTIVE -> "Active"
                        CircuitFamily.LOGIC -> "Logic"
                    }
                    CompactVariantChip(label, entry == family, Modifier.width(80.dp)) {
                        family = entry
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
            family.rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { kind ->
                        val picked = kind == currentKind
                        val tint = if (picked) DesktopTheme.accent else DesktopTheme.chromeInk
                        Column(
                            Modifier
                                .width(84.dp)
                                .clip(DesktopTheme.popupRowShape)
                                .background(if (picked) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.popupRowShape)
                                .hoverFill(DesktopTheme.popupRowShape, active = picked)
                                .pointerInput(family, kind) {
                                    detectTapGestures {
                                        onPickPart(family, kind)
                                        onDismiss()
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Canvas(Modifier.size(24.dp)) { drawCircuitSymbol(kind, tint) }
                            Text(
                                text = circuitKindLabel(kind),
                                color = if (picked) DesktopTheme.accent else DesktopTheme.ink,
                                style = DesktopTheme.label,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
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
