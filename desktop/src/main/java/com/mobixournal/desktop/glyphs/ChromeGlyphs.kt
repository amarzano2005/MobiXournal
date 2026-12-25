package com.mobixournal.desktop.glyphs

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mobixournal.design.ChromeGlyph

/**
 * Desktop adapter delegating every chrome glyph to the dedicated GTK-symbolic desktop icon set
 * (`DesktopChromeGlyphs.kt`), completely decoupled from Android's `ChromeGlyphCatalogue`.
 */
internal fun DrawScope.drawChromeGlyph(glyph: ChromeGlyph, color: Color) {
    drawDesktopChromeGlyph(glyph.toDesktopChromeGlyph(), color)
}
