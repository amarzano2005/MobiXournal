package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme

/** Thin compatibility delegates backed by the dedicated desktop GTK-symbolic icon set and tooltip host. */

@Composable
internal fun RibbonChevron(up: Boolean = false, tint: Color = DesktopTheme.inkSecondary) {
    Canvas(Modifier.size(12.dp)) {
        drawDesktopChromeGlyph(if (up) DesktopChromeGlyph.CHEVRON_UP else DesktopChromeGlyph.CHEVRON_DOWN, tint)
    }
}

@Composable
internal fun RibbonTooltipBox(
    tooltip: String,
    shortcut: String = "",
    content: @Composable () -> Unit,
) {
    DesktopTooltipBox(tooltip = tooltip, shortcut = shortcut, content = content)
}

@Composable
internal fun MinusGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.MINUS, tint) }
}

@Composable
internal fun PlusGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.PLUS, tint) }
}

@Composable
internal fun HighlightPenGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.HIGHLIGHT_PEN, tint) }
}

@Composable
internal fun BulletedListGlyph(tint: Color) {
    Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.BULLET_LIST, tint) }
}

@Composable
internal fun NumberedListGlyph(tint: Color) {
    Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.NUMBERED_LIST, tint) }
}

@Composable
internal fun LineSpacingGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.LINE_SPACING, tint) }
}

@Composable
internal fun ClearFormattingGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CLEAR_FORMATTING, tint) }
}
