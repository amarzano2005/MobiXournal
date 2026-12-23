package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.settings.DesktopTheme

/**
 * The Classic Workstation **primary rail slots**: 10 calm top-level groups + Insert Image, keeping every
 * slot visible without vertical clipping on laptop heights while Shapes and STEM fan out inside
 * [ContextualPropertyBar].
 */
@Composable
internal fun PrimaryRailSlots(state: ToolStripState, onSelect: (DesktopTool) -> Unit) {
    val current = state.selection.current
    val primary = listOf(
        Triple(DesktopTool.PEN, "Pen", current == DesktopTool.PEN),
        Triple(DesktopTool.HIGHLIGHTER, "Highlighter", current == DesktopTool.HIGHLIGHTER),
        Triple(DesktopTool.ERASER, "Eraser", current == DesktopTool.ERASER || current == DesktopTool.ERASER_WHOLE),
        Triple(DesktopTool.MARQUEE, "Select", current == DesktopTool.MARQUEE || current == DesktopTool.LASSO),
        Triple(DesktopTool.HAND, "Hand", current == DesktopTool.HAND),
    )
    val secondary = listOf(
        Triple(DesktopTool.TEXT, "Text", current == DesktopTool.TEXT || current == DesktopTool.MATH),
        Triple(DesktopTool.RECTANGLE, "Shapes", current in SHAPE_TOOLS),
        Triple(DesktopTool.VERTICAL_SPACE, "Vertical space", current == DesktopTool.VERTICAL_SPACE),
    )
    val tertiary = listOf(
        Triple(DesktopTool.PLOT, "STEM & Living", current in STEM_TOOLS),
        Triple(DesktopTool.SETSQUARE, "Guides", current == DesktopTool.SETSQUARE || current == DesktopTool.COMPASS),
    )
    primary.forEach { (tool, tip, active) -> PrimaryRailButton(tool, tip, active, onSelect) }
    StripDivider(vertical = true)
    secondary.forEach { (tool, tip, active) -> PrimaryRailButton(tool, tip, active, onSelect) }
    DesktopIconButton(
        description = "Insert image",
        onClick = state.onInsertImage,
        size = ToolStripMetrics.slotSize,
    ) {
        Canvas(Modifier.size(ToolStripMetrics.glyphSize)) {
            drawChromeGlyph(ChromeGlyph.PICTURE, DesktopTheme.chromeInk)
        }
    }
    StripDivider(vertical = true)
    tertiary.forEach { (tool, tip, active) -> PrimaryRailButton(tool, tip, active, onSelect) }
}

@Composable
private fun PrimaryRailButton(
    tool: DesktopTool,
    label: String,
    active: Boolean,
    onSelect: (DesktopTool) -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(ToolStripMetrics.slotSize), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(2.dp)
                    .height(14.dp)
                    .background(DesktopTheme.accent, DesktopTheme.controlShape),
            )
        }
        DesktopIconButton(
            description = label,
            onClick = { onSelect(tool) },
            size = ToolStripMetrics.slotSize,
            picked = active,
            shortcut = tool.shortcut,
        ) {
            Canvas(Modifier.size(ToolStripMetrics.glyphSize)) {
                drawToolGlyph(tool.glyph, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
            }
        }
    }
}
