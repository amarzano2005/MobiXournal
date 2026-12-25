package com.mobixournal.desktop.glyphs

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mobixournal.design.SettingsGlyph

/**
 * Desktop adapter delegating every settings glyph to the dedicated GTK-symbolic desktop icon set
 * (`DesktopSettingsGlyphs.kt`), completely decoupled from Android's `SettingsGlyphCatalogue`.
 */
internal fun DrawScope.drawSettingsGlyph(glyph: SettingsGlyph, color: Color) {
    drawDesktopSettingsGlyph(glyph.toDesktopSettingsGlyph(), color)
}
