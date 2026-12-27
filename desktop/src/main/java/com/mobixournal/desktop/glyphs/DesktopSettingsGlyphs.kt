package com.mobixournal.desktop.glyphs

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mobixournal.design.SettingsGlyph
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Circle
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Line
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Rect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.RoundRect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.SvgStroke

/**
 * Dedicated desktop GTK-symbolic settings category icon set, completely decoupled from Android's
 * `SettingsGlyphCatalogue`.
 */
internal enum class DesktopSettingsGlyph {
    STYLUS,
    DIAL,
    EDITOR,
    TOOLBAR,
    FIGURES,
    COLORS,
    RING,
    PAGE,
    GESTURES,
    SHORTCUTS,
    AUDIO,
    NAVIGATION,
    FOCUS_MODE,
    APPEARANCE,
    DOCUMENTS,
    STORAGE,
    BACKUP,
    ABOUT,
}

private val desktopSettingsArtMap: Map<DesktopSettingsGlyph, DesktopGlyphArt> by lazy {
    buildMap {
        put(
            DesktopSettingsGlyph.STYLUS,
            DesktopGlyphArt(
                listOf(
                    poly(4.5f to 19.5f, 5.5f to 14.5f, 15.8f to 4.2f, 19.8f to 8.2f, 9.5f to 18.5f, closed = true),
                    Line(13.2f, 6.8f, 17.2f, 10.8f),
                    Line(5.5f, 14.5f, 9.5f, 18.5f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.DIAL,
            DesktopGlyphArt(
                listOf(
                    Circle(12f, 12f, 8f),
                    Circle(12f, 12f, 2f, filled = true),
                    Line(12f, 6.2f, 12f, 9f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.PAGE,
            DesktopGlyphArt(
                listOf(
                    poly(5.5f to 3.5f, 14f to 3.5f, 18.5f to 8f, 18.5f to 20.5f, 5.5f to 20.5f, closed = true),
                    poly(14f to 3.5f, 14f to 8f, 18.5f to 8f),
                    Line(8.5f, 12f, 15.5f, 12f),
                    Line(8.5f, 15.5f, 15.5f, 15.5f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.EDITOR,
            DesktopGlyphArt(
                listOf(
                    Line(4f, 7f, 20f, 7f),
                    Circle(9f, 7f, 2.2f, filled = false),
                    Line(4f, 12f, 20f, 12f),
                    Circle(15.5f, 12f, 2.2f, filled = false),
                    Line(4f, 17f, 20f, 17f),
                    Circle(11f, 17f, 2.2f, filled = false),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.TOOLBAR,
            DesktopGlyphArt(
                listOf(
                    RoundRect(3.5f, 5f, 17f, 14f, 1.5f),
                    Line(3.5f, 10f, 20.5f, 10f),
                    Line(7f, 7.5f, 9f, 7.5f),
                    Line(11.5f, 7.5f, 13.5f, 7.5f),
                    Line(16f, 7.5f, 17.5f, 7.5f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.FIGURES,
            DesktopGlyphArt(
                listOf(
                    poly(8.5f to 4.5f, 13f to 12f, 4f to 12f, closed = true),
                    Circle(16.5f, 9f, 3.2f),
                    Rect(8.5f, 13.5f, 7f, 6f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.COLORS,
            DesktopGlyphArt(
                listOf(
                    SvgStroke("M12 3.8 C12 3.8 6 10.5 6 14.5 A6 6 0 0 0 18 14.5 C18 10.5 12 3.8 12 3.8 Z"),
                    SvgStroke("M9.5 15 A2.5 2.5 0 0 0 12 17.5"),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.RING,
            DesktopGlyphArt(
                listOf(
                    Circle(12f, 12f, 1.6f, filled = true),
                    Circle(12f, 4.8f, 2.0f),
                    Circle(18.2f, 8.4f, 2.0f),
                    Circle(18.2f, 15.6f, 2.0f),
                    Circle(12f, 19.2f, 2.0f),
                    Circle(5.8f, 15.6f, 2.0f),
                    Circle(5.8f, 8.4f, 2.0f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.GESTURES,
            DesktopGlyphArt(
                listOf(
                    SvgStroke("M12 13 V6.5 A1.5 1.5 0 0 1 15 6.5 V11.5"),
                    SvgStroke("M15 11.5 H17.5 A1.5 1.5 0 0 1 19 13 V15.5 A4.5 4.5 0 0 1 14.5 20 H11 A4.5 4.5 0 0 1 7 16 L5.5 13.5"),
                    SvgStroke("M9.5 7.5 A4.2 4.2 0 0 1 17.5 7.5"),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.SHORTCUTS,
            DesktopGlyphArt(
                listOf(
                    RoundRect(3.5f, 6f, 17f, 12f, 1.6f),
                    Line(7f, 9.8f, 8.5f, 9.8f),
                    Line(11.2f, 9.8f, 12.8f, 9.8f),
                    Line(15.5f, 9.8f, 17f, 9.8f),
                    Line(7f, 14.2f, 17f, 14.2f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.AUDIO,
            DesktopGlyphArt(
                listOf(
                    RoundRect(9f, 4f, 6f, 10f, 3f),
                    SvgStroke("M6 11 A6 6 0 0 0 18 11"),
                    Line(12f, 17f, 12f, 20f),
                    Line(9f, 20f, 15f, 20f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.NAVIGATION,
            DesktopGlyphArt(
                listOf(
                    Line(12f, 4f, 12f, 20f),
                    Line(4f, 12f, 20f, 12f),
                    poly(9.5f to 6.5f, 12f to 4f, 14.5f to 6.5f),
                    poly(9.5f to 17.5f, 12f to 20f, 14.5f to 17.5f),
                    poly(6.5f to 9.5f, 4f to 12f, 6.5f to 14.5f),
                    poly(17.5f to 9.5f, 20f to 12f, 17.5f to 14.5f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.FOCUS_MODE,
            DesktopGlyphArt(
                listOf(
                    poly(4f to 9f, 4f to 4f, 9f to 4f),
                    poly(15f to 4f, 20f to 4f, 20f to 9f),
                    poly(4f to 15f, 4f to 20f, 9f to 20f),
                    poly(15f to 20f, 20f to 20f, 20f to 15f),
                    Circle(12f, 12f, 2.2f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.APPEARANCE,
            DesktopGlyphArt(
                listOf(
                    Circle(12f, 12f, 8f),
                    Line(12f, 4f, 12f, 20f),
                    Line(12f, 8f, 18.8f, 8f),
                    Line(12f, 12f, 20f, 12f),
                    Line(12f, 16f, 18.8f, 16f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.DOCUMENTS,
            DesktopGlyphArt(
                listOf(
                    SvgStroke("M3.5 7.5 A1.8 1.8 0 0 1 5.3 5.7 H9.5 L11.5 8 H18.7 A1.8 1.8 0 0 1 20.5 9.8 V17.5 A1.8 1.8 0 0 1 18.7 19.3 H5.3 A1.8 1.8 0 0 1 3.5 17.5 Z"),
                    Line(3.5f, 10.5f, 20.5f, 10.5f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.STORAGE,
            DesktopGlyphArt(
                listOf(
                    SvgStroke("M5 7 A7 2.8 0 1 0 19 7 A7 2.8 0 1 0 5 7 Z"),
                    SvgStroke("M5 7 V12 A7 2.8 0 0 0 19 12 V7"),
                    SvgStroke("M5 12 V17 A7 2.8 0 0 0 19 17 V12"),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.BACKUP,
            DesktopGlyphArt(
                listOf(
                    SvgStroke("M5.2 9.5 A7.5 7.5 0 1 1 5.8 15.8"),
                    poly(4.8f to 5.5f, 5.2f to 9.5f, 9.2f to 9f),
                    poly(12f to 8f, 12f to 12.5f, 15.2f to 14.5f),
                ),
            ),
        )
        put(
            DesktopSettingsGlyph.ABOUT,
            DesktopGlyphArt(
                listOf(
                    Circle(12f, 12f, 8.2f),
                    Line(12f, 11f, 12f, 16.5f),
                    Circle(12f, 7.6f, 0.9f, filled = true),
                ),
            ),
        )
    }
}

internal fun desktopSettingsGlyphArt(glyph: DesktopSettingsGlyph): DesktopGlyphArt =
    desktopSettingsArtMap.getValue(glyph)

internal fun DrawScope.drawDesktopSettingsGlyph(glyph: DesktopSettingsGlyph, color: Color) {
    drawDesktopGlyphArt(desktopSettingsGlyphArt(glyph), color)
}

/** Exhaustive bridge for desktop call sites referencing the [SettingsGlyph] enum name. */
internal fun SettingsGlyph.toDesktopSettingsGlyph(): DesktopSettingsGlyph = when (this) {
    SettingsGlyph.STYLUS -> DesktopSettingsGlyph.STYLUS
    SettingsGlyph.EDITOR -> DesktopSettingsGlyph.EDITOR
    SettingsGlyph.TOOLBAR -> DesktopSettingsGlyph.TOOLBAR
    SettingsGlyph.FIGURES -> DesktopSettingsGlyph.FIGURES
    SettingsGlyph.COLORS -> DesktopSettingsGlyph.COLORS
    SettingsGlyph.RING -> DesktopSettingsGlyph.RING
    SettingsGlyph.GESTURES -> DesktopSettingsGlyph.GESTURES
    SettingsGlyph.SHORTCUTS -> DesktopSettingsGlyph.SHORTCUTS
    SettingsGlyph.AUDIO -> DesktopSettingsGlyph.AUDIO
    SettingsGlyph.NAVIGATION -> DesktopSettingsGlyph.NAVIGATION
    SettingsGlyph.FOCUS_MODE -> DesktopSettingsGlyph.FOCUS_MODE
    SettingsGlyph.APPEARANCE -> DesktopSettingsGlyph.APPEARANCE
    SettingsGlyph.DOCUMENTS -> DesktopSettingsGlyph.DOCUMENTS
    SettingsGlyph.STORAGE -> DesktopSettingsGlyph.STORAGE
    SettingsGlyph.BACKUP -> DesktopSettingsGlyph.BACKUP
    SettingsGlyph.ABOUT -> DesktopSettingsGlyph.ABOUT
}
