package com.mobixournal.desktop.glyphs

import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Circle
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Line
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Rect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.RoundRect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.SvgStroke

/** GTK-symbolic / Xournal++-inspired desktop tool art: writing, selection, shapes, guides, STEM. */
internal fun buildToolArtCore(): Map<DesktopToolGlyph, DesktopGlyphArt> = buildMap {
    putWritingAndSelectionTools()
    putGeometryAndShapeTools()
    putStemAndGuideTools()
}

private fun MutableMap<DesktopToolGlyph, DesktopGlyphArt>.putWritingAndSelectionTools() {
    put(
        DesktopToolGlyph.PEN,
        DesktopGlyphArt(
            listOf(
                poly(4.5f to 19.5f, 5.5f to 14.5f, 15.8f to 4.2f, 19.8f to 8.2f, 9.5f to 18.5f, closed = true),
                Line(13.2f, 6.8f, 17.2f, 10.8f),
                Line(5.5f, 14.5f, 9.5f, 18.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.HIGHLIGHTER,
        DesktopGlyphArt(
            listOf(
                poly(13.5f to 4f, 19.5f to 10f, 10.5f to 19f, 4.5f to 13f, closed = true),
                poly(4.5f to 13f, 3.5f to 18.5f, 8.5f to 19.5f, 10.5f to 19f),
                Line(11f, 20.2f, 20f, 20.2f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.ERASER,
        DesktopGlyphArt(
            listOf(
                poly(4f to 14.5f, 13.5f to 5f, 19.5f to 11f, 11.5f to 19f, 7f to 19f, closed = true),
                Line(9f, 9.5f, 15f, 15.5f),
                Line(11.5f, 19f, 20f, 19f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.ERASER_WHOLE,
        DesktopGlyphArt(
            listOf(
                poly(4f to 14.5f, 12.5f to 6f, 18f to 11.5f, 10.5f to 19f, 7f to 19f, closed = true),
                Line(8.5f, 10f, 14f, 15.5f),
                Line(14.5f, 14.5f, 20f, 20f),
                Line(20f, 14.5f, 14.5f, 20f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.HAND,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M8 12 V6.5 A1.2 1.2 0 0 1 10.4 6.5 V11"),
                SvgStroke("M10.4 10.5 V4.8 A1.2 1.2 0 0 1 12.8 4.8 V10.5"),
                SvgStroke("M12.8 10.5 V5.5 A1.2 1.2 0 0 1 15.2 5.5 V11"),
                SvgStroke("M15.2 11 V7.5 A1.2 1.2 0 0 1 17.6 7.5 V14.5 A5.5 5.5 0 0 1 12.1 20 H10.5 A5 5 0 0 1 6.2 16.5 L4.5 13 A1.3 1.3 0 0 1 6.8 11.5 L8 13.5"),
            ),
        ),
    )
    put(
        DesktopToolGlyph.MARQUEE,
        DesktopGlyphArt(listOf(Rect(4.5f, 4.5f, 15f, 15f, dashed = true))),
    )
    put(
        DesktopToolGlyph.LASSO,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M12 5 C17 5 20 8 20 11.5 C20 15 16.5 17.5 12 17.5 C7.5 17.5 4 15 4 11.5 C4 8 7 5 12 5 Z", dashed = true),
                Circle(9f, 17.5f, 1.5f),
                SvgStroke("M9 19 C9.5 20.8 11 21 12.5 20"),
            ),
        ),
    )
    put(
        DesktopToolGlyph.SELECT_TEXT,
        DesktopGlyphArt(
            listOf(
                Line(9f, 5f, 15f, 5f),
                Line(12f, 5f, 12f, 19f),
                Line(9f, 19f, 15f, 19f),
                Line(10.2f, 12f, 13.8f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.SELECT_BG,
        DesktopGlyphArt(
            listOf(
                Rect(4f, 4f, 16f, 16f, dashed = true),
                Rect(8.5f, 8.5f, 7f, 7f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TEXT,
        DesktopGlyphArt(
            listOf(
                Line(5.5f, 6f, 18.5f, 6f),
                Line(5.5f, 6f, 5.5f, 8.2f),
                Line(18.5f, 6f, 18.5f, 8.2f),
                Line(12f, 6f, 12f, 19f),
                Line(9f, 19f, 15f, 19f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.IMAGE,
        DesktopGlyphArt(
            listOf(
                RoundRect(3.5f, 4.5f, 17f, 15f, 1.5f),
                Circle(8.5f, 9.5f, 1.6f),
                poly(4.5f to 17f, 9.5f to 12.5f, 13f to 15.5f, 16f to 11.5f, 19.5f to 16.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TEXIMAGE,
        DesktopGlyphArt(
            listOf(
                poly(17f to 6f, 7f to 6f, 13f to 12f, 7f to 18f, 17f to 18f),
                Line(17f, 6f, 17f, 8f),
                Line(17f, 16f, 17f, 18f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.VSPACE,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 10f, 19.5f, 10f, dashed = true),
                Line(4.5f, 14f, 19.5f, 14f, dashed = true),
                Line(12f, 3.5f, 12f, 10f),
                poly(9.2f to 6.5f, 12f to 3.5f, 14.8f to 6.5f),
                Line(12f, 14f, 12f, 20.5f),
                poly(9.2f to 17.5f, 12f to 20.5f, 14.8f to 17.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.PLAY,
        DesktopGlyphArt(
            listOf(
                Circle(12f, 12f, 8.5f),
                poly(10f to 8f, 16.5f to 12f, 10f to 16f, closed = true),
            ),
        ),
    )
    put(
        DesktopToolGlyph.PAGE,
        DesktopGlyphArt(
            listOf(
                poly(5.5f to 3.5f, 14.5f to 3.5f, 18.5f to 7.5f, 18.5f to 20.5f, 5.5f to 20.5f, closed = true),
                poly(14.5f to 3.5f, 14.5f to 7.5f, 18.5f to 7.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.PAGE_SIZE,
        DesktopGlyphArt(
            listOf(
                Rect(4.5f, 5.5f, 15f, 13f),
                Line(7.5f, 12f, 16.5f, 12f),
                poly(9.5f to 10f, 7.5f to 12f, 9.5f to 14f),
                poly(14.5f to 10f, 16.5f to 12f, 14.5f to 14f),
            ),
        ),
    )
}

private fun MutableMap<DesktopToolGlyph, DesktopGlyphArt>.putGeometryAndShapeTools() {
    put(DesktopToolGlyph.LINE, DesktopGlyphArt(listOf(Line(5f, 19f, 19f, 5f))))
    put(
        DesktopToolGlyph.SPLINE,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M4 17 C8 5 16 19 20 7"),
                Circle(4f, 17f, 1.3f, filled = true),
                Circle(20f, 7f, 1.3f, filled = true),
            ),
        ),
    )
    put(
        DesktopToolGlyph.ARROW,
        DesktopGlyphArt(listOf(Line(5f, 19f, 18.5f, 5.5f), poly(12.5f to 5.5f, 18.5f to 5.5f, 18.5f to 11.5f))),
    )
    put(
        DesktopToolGlyph.DOUBLE_ARROW,
        DesktopGlyphArt(
            listOf(
                Line(5.5f, 18.5f, 18.5f, 5.5f),
                poly(12.8f to 5.5f, 18.5f to 5.5f, 18.5f to 11.2f),
                poly(11.2f to 18.5f, 5.5f to 18.5f, 5.5f to 12.8f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.DIMENSION,
        DesktopGlyphArt(
            listOf(
                Line(5f, 6f, 5f, 18f),
                Line(19f, 6f, 19f, 18f),
                Line(6f, 12f, 18f, 12f),
                poly(8.8f to 9.5f, 6f to 12f, 8.8f to 14.5f),
                poly(15.2f to 9.5f, 18f to 12f, 15.2f to 14.5f),
            ),
        ),
    )
    put(DesktopToolGlyph.RECTANGLE, DesktopGlyphArt(listOf(Rect(4f, 6f, 16f, 12f))))
    put(DesktopToolGlyph.SQUARE, DesktopGlyphArt(listOf(Rect(5.5f, 5.5f, 13f, 13f))))
    put(DesktopToolGlyph.ELLIPSE, DesktopGlyphArt(listOf(SvgStroke("M3.5 12 A8.5 6 0 1 0 20.5 12 A8.5 6 0 1 0 3.5 12 Z"))))
    put(DesktopToolGlyph.TRIANGLE, DesktopGlyphArt(listOf(poly(12f to 5f, 20f to 19f, 4f to 19f, closed = true))))
    put(
        DesktopToolGlyph.TRIANGLE_EQUILATERAL,
        DesktopGlyphArt(
            listOf(
                poly(12f to 5.2f, 19.5f to 18.2f, 4.5f to 18.2f, closed = true),
                Line(12f, 11f, 12f, 12.6f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TRIANGLE_ISOSCELES,
        DesktopGlyphArt(listOf(poly(12f to 4f, 17.5f to 19.5f, 6.5f to 19.5f, closed = true))),
    )
    put(
        DesktopToolGlyph.TRIANGLE_RIGHT,
        DesktopGlyphArt(
            listOf(
                poly(5.5f to 5f, 5.5f to 19f, 19.5f to 19f, closed = true),
                poly(5.5f to 15.5f, 9f to 15.5f, 9f to 19f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TRIANGLE_SCALENE,
        DesktopGlyphArt(listOf(poly(4f to 19f, 8.5f to 5.5f, 20.5f to 16.5f, closed = true))),
    )
    put(
        DesktopToolGlyph.TRAPEZOID,
        DesktopGlyphArt(listOf(poly(7.5f to 7f, 16.5f to 7f, 20.5f to 17.5f, 3.5f to 17.5f, closed = true))),
    )
    put(
        DesktopToolGlyph.TRAPEZOID_RIGHT,
        DesktopGlyphArt(
            listOf(
                poly(5.5f to 7f, 14f to 7f, 19.5f to 17.5f, 5.5f to 17.5f, closed = true),
                poly(5.5f to 14.5f, 8.5f to 14.5f, 8.5f to 17.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TRAPEZOID_SCALENE,
        DesktopGlyphArt(listOf(poly(8.5f to 7f, 15.5f to 7f, 20.5f to 17.5f, 4f to 17.5f, closed = true))),
    )
    put(
        DesktopToolGlyph.POLYGON,
        DesktopGlyphArt(
            listOf(
                poly(12f to 4f, 19.5f to 9.5f, 16.5f to 18.8f, 7.5f to 18.8f, 4.5f to 9.5f, closed = true),
            ),
        ),
    )
}

private fun MutableMap<DesktopToolGlyph, DesktopGlyphArt>.putStemAndGuideTools() {
    put(
        DesktopToolGlyph.AXES,
        DesktopGlyphArt(
            listOf(
                Line(5f, 19.5f, 5f, 4.5f),
                poly(3f to 7f, 5f to 4.5f, 7f to 7f),
                Line(4.5f, 19f, 19.5f, 19f),
                poly(17f to 17f, 19.5f to 19f, 17f to 21f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.PLOT,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 19f, 4.5f, 4.5f),
                Line(4.5f, 19f, 20f, 19f),
                SvgStroke("M6 17 C8.5 7 12.5 16 15 11 C16.8 7.5 18 6.5 19.5 5.5"),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TABLE,
        DesktopGlyphArt(
            listOf(
                Rect(4f, 5f, 16f, 14f),
                Line(4f, 9.5f, 20f, 9.5f),
                Line(4f, 14.5f, 20f, 14.5f),
                Line(9.5f, 5f, 9.5f, 19f),
                Line(14.5f, 5f, 14.5f, 19f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.SETSQUARE,
        DesktopGlyphArt(
            listOf(
                poly(4.5f to 4.5f, 4.5f to 19.5f, 19.5f to 19.5f, closed = true),
                poly(7.5f to 11.5f, 7.5f to 16.5f, 12.5f to 16.5f, closed = true),
            ),
        ),
    )
    put(
        DesktopToolGlyph.COMPASS,
        DesktopGlyphArt(
            listOf(
                Circle(12f, 5.5f, 1.8f),
                Line(11f, 7.2f, 6f, 19.5f),
                Line(13f, 7.2f, 18f, 19.5f),
                SvgStroke("M7.8 14.5 A7 7 0 0 0 16.2 14.5"),
            ),
        ),
    )
}
