package com.mobixournal.desktop.glyphs

import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Circle
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Line
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Rect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.RoundRect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.SvgFill
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.SvgStroke

/** GTK-symbolic desktop chrome art: file, page, workspace, audio, and text formatting glyphs. */
internal fun buildChromeArtFileAndMedia(): Map<DesktopChromeGlyph, DesktopGlyphArt> = buildMap {
    putFileGlyphs()
    putPageAndWorkspaceGlyphs()
    putAudioAndTextGlyphs()
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putFileGlyphs() {
    put(
        DesktopChromeGlyph.NEW,
        DesktopGlyphArt(
            listOf(
                poly(5f to 3f, 14f to 3f, 19f to 8f, 19f to 21f, 5f to 21f, closed = true),
                poly(14f to 3f, 14f to 8f, 19f to 8f),
                Line(12f, 11.5f, 12f, 17.5f),
                Line(9f, 14.5f, 15f, 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.OPEN,
        DesktopGlyphArt(
            listOf(
                poly(3f to 7f, 3f to 19f, 20f to 19f, 21f to 10f, 9f to 10f, 7f to 7f, closed = true),
                poly(3f to 7f, 3f to 5f, 9f to 5f, 11f to 8f, 19f to 8f, 19f to 10f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SAVE,
        DesktopGlyphArt(
            listOf(
                poly(4f to 4f, 17f to 4f, 20f to 7f, 20f to 20f, 4f to 20f, closed = true),
                Rect(8f, 4f, 7f, 5f),
                Rect(7.5f, 13f, 9f, 7f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SAVE_AS,
        DesktopGlyphArt(
            listOf(
                poly(3f to 4f, 15f to 4f, 18f to 7f, 18f to 11f),
                poly(11f to 20f, 3f to 20f, 3f to 4f),
                Rect(7f, 4f, 6f, 4.5f),
                Circle(9.5f, 13.5f, 2.2f),
                poly(13.5f to 20.5f, 14.2f to 17.5f, 19.2f to 12.5f, 21.2f to 14.5f, 16.2f to 19.5f, closed = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.EXPORT,
        DesktopGlyphArt(
            listOf(
                Line(12f, 15f, 12f, 4f),
                poly(8f to 8f, 12f to 4f, 16f to 8f),
                poly(4f to 13f, 4f to 19.5f, 20f to 19.5f, 20f to 13f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PORTABLE,
        DesktopGlyphArt(
            listOf(
                RoundRect(4f, 5f, 16f, 14f, 2f),
                Line(4f, 10f, 20f, 10f),
                Line(12f, 5f, 12f, 10f),
                Line(10f, 14.5f, 14f, 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.RESTORE,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M5 9 A8 8 0 1 1 5.5 16"),
                poly(4.5f to 5f, 5f to 9f, 9f to 8.5f),
                poly(12f to 7.5f, 12f to 12.5f, 15.5f to 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PDF,
        DesktopGlyphArt(
            listOf(
                poly(5f to 3f, 14f to 3f, 19f to 8f, 19f to 21f, 5f to 21f, closed = true),
                poly(14f to 3f, 14f to 8f, 19f to 8f),
                Line(8f, 12.5f, 16f, 12.5f),
                Line(8f, 16f, 14f, 16f),
                Circle(15.5f, 16f, 0.9f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PICTURE,
        DesktopGlyphArt(
            listOf(
                RoundRect(3.5f, 4.5f, 17f, 15f, 1.5f),
                Circle(8.5f, 9.5f, 1.6f),
                poly(4.5f to 17f, 9.5f to 12.5f, 13f to 15.5f, 16f to 11.5f, 19.5f to 16.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.GALLERY,
        DesktopGlyphArt(
            listOf(
                RoundRect(6f, 3.5f, 14.5f, 13f, 1.4f),
                poly(3.5f to 7f, 3.5f to 20f, 17f to 20f),
                Circle(10f, 8f, 1.2f),
                poly(7f to 14.5f, 11f to 11f, 14.5f to 13.5f, 17f to 10.5f, 19.5f to 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.CAMERA,
        DesktopGlyphArt(
            listOf(
                poly(3f to 8f, 7f to 8f, 8.8f to 5f, 15.2f to 5f, 17f to 8f, 21f to 8f, 21f to 19f, 3f to 19f, closed = true),
                Circle(12f, 13.5f, 3.5f),
            ),
        ),
    )
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putPageAndWorkspaceGlyphs() {
    put(
        DesktopChromeGlyph.PAGE_FORMAT,
        DesktopGlyphArt(
            listOf(
                RoundRect(3f, 5f, 18f, 14f, 1.5f),
                poly(6.5f to 11.5f, 6.5f to 8.5f, 9.5f to 8.5f),
                poly(17.5f to 12.5f, 17.5f to 15.5f, 14.5f to 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PAGE_BACKGROUND,
        DesktopGlyphArt(
            listOf(
                RoundRect(4f, 4f, 16f, 16f, 1.5f),
                Line(9.3f, 4f, 9.3f, 20f),
                Line(14.7f, 4f, 14.7f, 20f),
                Line(4f, 9.3f, 20f, 9.3f),
                Line(4f, 14.7f, 20f, 14.7f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PAGE_RANGE,
        DesktopGlyphArt(
            listOf(
                poly(4f to 4f, 13f to 4f, 13f to 16f, 4f to 16f, closed = true),
                poly(8f to 8f, 20f to 8f, 20f to 20f, 8f to 20f, closed = true),
                Line(11f, 12f, 17f, 12f),
                Line(11f, 16f, 15f, 16f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.DESCRIPTION,
        DesktopGlyphArt(
            listOf(
                poly(5f to 3f, 14f to 3f, 19f to 8f, 19f to 21f, 5f to 21f, closed = true),
                poly(14f to 3f, 14f to 8f, 19f to 8f),
                Line(8f, 12f, 16f, 12f),
                Line(8f, 15.5f, 16f, 15.5f),
                Line(8f, 18.5f, 13f, 18.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MENU,
        DesktopGlyphArt(
            listOf(
                Line(4f, 6.5f, 20f, 6.5f),
                Line(4f, 12f, 20f, 12f),
                Line(4f, 17.5f, 20f, 17.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MORE_HORIZ,
        DesktopGlyphArt(
            listOf(
                Circle(6f, 12f, 1.5f, filled = true),
                Circle(12f, 12f, 1.5f, filled = true),
                Circle(18f, 12f, 1.5f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SIDEBAR,
        DesktopGlyphArt(
            listOf(
                RoundRect(3f, 4.5f, 18f, 15f, 1.5f),
                Line(9f, 4.5f, 9f, 19.5f),
                Line(5.5f, 8.5f, 7f, 8.5f),
                Line(5.5f, 12f, 7f, 12f),
                Line(5.5f, 15.5f, 7f, 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.BOOKMARK,
        DesktopGlyphArt(
            listOf(
                poly(6f to 3.5f, 18f to 3.5f, 18f to 20.5f, 12f to 16f, 6f to 20.5f, closed = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.LAYERS,
        DesktopGlyphArt(
            listOf(
                poly(12f to 4f, 20.5f to 8.5f, 12f to 13f, 3.5f to 8.5f, closed = true),
                poly(3.5f to 12.5f, 12f to 17f, 20.5f to 12.5f),
                poly(3.5f to 16.5f, 12f to 21f, 20.5f to 16.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SETTINGS,
        DesktopGlyphArt(
            listOf(
                Circle(12f, 12f, 3.2f),
                Circle(12f, 12f, 6.8f),
                Line(12f, 2.5f, 12f, 5.2f),
                Line(12f, 18.8f, 12f, 21.5f),
                Line(2.5f, 12f, 5.2f, 12f),
                Line(18.8f, 12f, 21.5f, 12f),
                Line(5.3f, 5.3f, 7.2f, 7.2f),
                Line(16.8f, 16.8f, 18.7f, 18.7f),
                Line(18.7f, 5.3f, 16.8f, 7.2f),
                Line(7.2f, 16.8f, 5.3f, 18.7f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.INFO,
        DesktopGlyphArt(
            listOf(
                Circle(12f, 12f, 8.8f),
                Line(12f, 11f, 12f, 16.5f),
                Circle(12f, 7.5f, 0.9f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.WARNING,
        DesktopGlyphArt(
            listOf(
                poly(12f to 3f, 21f to 19.5f, 3f to 19.5f, closed = true),
                Line(12f, 9f, 12f, 14f),
                Circle(12f, 17f, 0.9f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.GITHUB,
        DesktopGlyphArt(
            listOf(
                SvgFill(
                    "M12 2.5C6.75 2.5 2.5 6.75 2.5 12c0 4.2 2.72 7.76 6.5 9.02.47.09.65-.21.65-.46 " +
                        "0-.23-.01-.98-.01-1.78-2.39.44-3.01-.58-3.2-1.12-.11-.27-.58-1.12-.99-1.35-" +
                        ".34-.18-.82-.63-.01-.64.76-.01 1.3.7 1.48.99.87 1.46 2.25 1.05 2.81.8.09-.63" +
                        ".34-1.05.62-1.29-2.12-.24-4.34-1.06-4.34-4.7 0-1.04.37-1.9.98-2.56-.1-.24-.43" +
                        "-1.22.09-2.53 0 0 .8-.25 2.61.98a8.9 8.9 0 0 1 4.76 0c1.81-1.24 2.61-.98 2.61" +
                        "-.98.52 1.31.19 2.29.09 2.53.61.66.98 1.51.98 2.56 0 3.65-2.23 4.46-4.35 4.7" +
                        ".35.3.65.87.65 1.76 0 1.27-.01 2.29-.01 2.61 0 .25.18.56.66.46A9.51 9.51 0 " +
                        "0 0 21.5 12c0-5.25-4.25-9.5-9.5-9.5z",
                ),
            ),
        ),
    )
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putAudioAndTextGlyphs() {
    put(
        DesktopChromeGlyph.MIC,
        DesktopGlyphArt(
            listOf(
                RoundRect(9f, 3.5f, 6f, 10.5f, 3f),
                SvgStroke("M6 11 A6 6 0 0 0 18 11"),
                Line(12f, 17f, 12f, 20.5f),
                Line(9f, 20.5f, 15f, 20.5f),
            ),
        ),
    )
    put(DesktopChromeGlyph.RECORD, DesktopGlyphArt(listOf(Circle(12f, 12f, 5.5f, filled = true))))
    put(
        DesktopChromeGlyph.PLAY,
        DesktopGlyphArt(listOf(poly(7.5f to 5f, 19f to 12f, 7.5f to 19f, closed = true))),
    )
    put(
        DesktopChromeGlyph.PAUSE,
        DesktopGlyphArt(
            listOf(
                Line(9f, 5.5f, 9f, 18.5f, strokeScale = 1.2f),
                Line(15f, 5.5f, 15f, 18.5f, strokeScale = 1.2f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.STOP,
        DesktopGlyphArt(listOf(RoundRect(6.5f, 6.5f, 11f, 11f, 1.5f))),
    )
    put(
        DesktopChromeGlyph.VOLUME,
        DesktopGlyphArt(
            listOf(
                poly(4f to 9.5f, 8f to 9.5f, 12.5f to 5.5f, 12.5f to 18.5f, 8f to 14.5f, 4f to 14.5f, closed = true),
                SvgStroke("M16 9 A4 4 0 0 1 16 15"),
                SvgStroke("M18.5 6.5 A7 7 0 0 1 18.5 17.5"),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.HIGHLIGHT,
        DesktopGlyphArt(
            listOf(
                poly(4f to 18f, 9.5f to 12.5f, 14f to 17f, 8.5f to 20f, closed = true),
                poly(9.5f to 12.5f, 15.5f to 6.5f, 19.5f to 10.5f, 14f to 17f),
                Line(14f, 20f, 20.5f, 20f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.HIGHLIGHT_PEN,
        DesktopGlyphArt(
            listOf(
                poly(14f to 4f, 20f to 10f, 10f to 20f, 4f to 20f, 4f to 14f, closed = true),
                Line(11.5f, 6.5f, 17.5f, 12.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.UNDERLINE,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M7 5 V12 A5 5 0 0 0 17 12 V5"),
                Line(5f, 19.5f, 19f, 19.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.STRIKETHROUGH,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M16.5 7.5 C16 5.5 14 4.5 12 4.5 C9 4.5 7.5 6 7.5 8 C7.5 10 9.5 11 12 12"),
                SvgStroke("M12 12 C14.5 13 16.5 14 16.5 16.2 C16.5 18.2 14.5 19.5 12 19.5 C9.5 19.5 7.8 18.2 7.2 16.2"),
                Line(4f, 12f, 20f, 12f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.BULLET_LIST,
        DesktopGlyphArt(
            listOf(
                Circle(5f, 6.5f, 1.3f, filled = true),
                Circle(5f, 12f, 1.3f, filled = true),
                Circle(5f, 17.5f, 1.3f, filled = true),
                Line(9f, 6.5f, 20f, 6.5f),
                Line(9f, 12f, 20f, 12f),
                Line(9f, 17.5f, 20f, 17.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.NUMBERED_LIST,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 5f, 4.5f, 8.5f),
                poly(3.5f to 11f, 6f to 11f, 3.5f to 14f, 6f to 14f),
                poly(3.5f to 16.5f, 6f to 16.5f, 5f to 18f, 6f to 19.5f, 3.5f to 19.5f),
                Line(9.5f, 6.5f, 20f, 6.5f),
                Line(9.5f, 12.2f, 20f, 12.2f),
                Line(9.5f, 17.8f, 20f, 17.8f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.LINE_SPACING,
        DesktopGlyphArt(
            listOf(
                Line(6f, 5f, 6f, 19f),
                poly(3.5f to 7.5f, 6f to 5f, 8.5f to 7.5f),
                poly(3.5f to 16.5f, 6f to 19f, 8.5f to 16.5f),
                Line(11.5f, 6.5f, 20.5f, 6.5f),
                Line(11.5f, 12f, 20.5f, 12f),
                Line(11.5f, 17.5f, 20.5f, 17.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.CLEAR_FORMATTING,
        DesktopGlyphArt(
            listOf(
                poly(3.5f to 18.5f, 8.5f to 5.5f, 13.5f to 18.5f),
                Line(5.5f, 14f, 11.5f, 14f),
                poly(14f to 15.5f, 17.5f to 11.5f, 20.5f to 14.5f, 17f to 18.5f, closed = true),
                Line(13.5f, 18.5f, 20.5f, 18.5f),
            ),
        ),
    )
}
