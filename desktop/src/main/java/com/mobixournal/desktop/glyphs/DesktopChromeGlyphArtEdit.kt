package com.mobixournal.desktop.glyphs

import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Circle
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Line
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Rect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.RoundRect
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.SvgStroke

/** GTK-symbolic desktop chrome art: edit, navigation, alignment, visibility, and pane glyphs. */
internal fun buildChromeArtEditAndLayout(): Map<DesktopChromeGlyph, DesktopGlyphArt> = buildMap {
    putEditGlyphs()
    putNavigationAndZoomGlyphs()
    putAlignAndDistributeGlyphs()
    putStateAndPaneGlyphs()
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putEditGlyphs() {
    put(
        DesktopChromeGlyph.UNDO,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M3 10 H14 A6 6 0 0 1 14 20 H10"),
                poly(7.5f to 5.5f, 2.5f to 10f, 7.5f to 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.REDO,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M21 10 H10 A6 6 0 0 0 10 20 H14"),
                poly(16.5f to 5.5f, 21.5f to 10f, 16.5f to 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.CUT,
        DesktopGlyphArt(
            listOf(
                Circle(6.5f, 17f, 2.5f),
                Circle(17.5f, 17f, 2.5f),
                Line(8.2f, 15.2f, 16.5f, 4.5f),
                Line(15.8f, 15.2f, 7.5f, 4.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.COPY,
        DesktopGlyphArt(
            listOf(
                RoundRect(8f, 7f, 11.5f, 13.5f, 1.5f),
                poly(15.5f to 7f, 15.5f to 3.5f, 4.5f to 3.5f, 4.5f to 16.5f, 8f to 16.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PASTE,
        DesktopGlyphArt(
            listOf(
                RoundRect(5f, 5.5f, 14f, 15.5f, 1.5f),
                RoundRect(9f, 3.2f, 6f, 4f, 1f),
                Line(8.5f, 11.5f, 15.5f, 11.5f),
                Line(8.5f, 15.5f, 13.5f, 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.DUPLICATE,
        DesktopGlyphArt(
            listOf(
                RoundRect(8f, 7f, 11.5f, 13.5f, 1.5f),
                poly(15.5f to 7f, 15.5f to 3.5f, 4.5f to 3.5f, 4.5f to 16.5f, 8f to 16.5f),
                Line(13.7f, 11f, 13.7f, 16.5f),
                Line(11f, 13.7f, 16.5f, 13.7f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.DELETE,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 6.5f, 19.5f, 6.5f),
                poly(9f to 6.5f, 9f to 4f, 15f to 4f, 15f to 6.5f),
                poly(6.5f to 6.5f, 7.5f to 20f, 16.5f to 20f, 17.5f to 6.5f),
                Line(10.5f, 10.5f, 10.5f, 16.5f),
                Line(13.5f, 10.5f, 13.5f, 16.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.EDIT,
        DesktopGlyphArt(
            listOf(
                poly(4.5f to 19.5f, 5.5f to 14.5f, 15.5f to 4.5f, 19.5f to 8.5f, 9.5f to 18.5f, closed = true),
                Line(13.5f, 6.5f, 17.5f, 10.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.EYEDROPPER,
        DesktopGlyphArt(
            listOf(
                poly(4.5f to 19.5f, 7.5f to 18.5f, 16f to 10f, 14f to 8f, 5.5f to 16.5f, closed = true),
                poly(13f to 7f, 17f to 11f, 19.8f to 8.2f, 15.8f to 4.2f, closed = true),
                Line(11.5f, 5.5f, 18.5f, 12.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.RECOLOUR,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M12 3.5 A8.5 8.5 0 1 0 19.5 16 C20 14.5 18.5 13.5 16.8 13.5 H14.8 A2 2 0 0 1 13 11.5"),
                Circle(8.5f, 9.5f, 1.1f, filled = true),
                Circle(12.5f, 7.2f, 1.1f, filled = true),
                Circle(7.2f, 14f, 1.1f, filled = true),
                Circle(16.8f, 9.5f, 1.1f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.WIDTH,
        DesktopGlyphArt(
            listOf(
                Line(4f, 6f, 20f, 6f, strokeScale = 0.7f),
                Line(4f, 10.5f, 20f, 10.5f, strokeScale = 1.2f),
                Line(4f, 16.5f, 20f, 16.5f, strokeScale = 2.0f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SEARCH,
        DesktopGlyphArt(
            listOf(
                Circle(10.5f, 10.5f, 6f),
                Line(15f, 15f, 20f, 20f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.CLEAR,
        DesktopGlyphArt(
            listOf(
                Circle(12f, 12f, 8.2f),
                Line(9f, 9f, 15f, 15f),
                Line(15f, 9f, 9f, 15f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.CLOSE,
        DesktopGlyphArt(
            listOf(
                Line(6f, 6f, 18f, 18f),
                Line(18f, 6f, 6f, 18f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.CHECK,
        DesktopGlyphArt(listOf(poly(4.5f to 12.5f, 9.5f to 17.5f, 19.5f to 6.5f))),
    )
    put(
        DesktopChromeGlyph.ADD,
        DesktopGlyphArt(
            listOf(
                Line(12f, 5f, 12f, 19f),
                Line(5f, 12f, 19f, 12f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.PLUS,
        DesktopGlyphArt(
            listOf(
                Line(12f, 6f, 12f, 18f),
                Line(6f, 12f, 18f, 12f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.GRID_VIEW,
        DesktopGlyphArt(
            listOf(
                RoundRect(4f, 4f, 6.5f, 6.5f, 1f),
                RoundRect(13.5f, 4f, 6.5f, 6.5f, 1f),
                RoundRect(4f, 13.5f, 6.5f, 6.5f, 1f),
                RoundRect(13.5f, 13.5f, 6.5f, 6.5f, 1f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.LIST_VIEW,
        DesktopGlyphArt(
            listOf(
                RoundRect(5f, 4.5f, 14f, 6f, 1f),
                RoundRect(5f, 13.5f, 14f, 6f, 1f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MERGE_DOWN,
        DesktopGlyphArt(
            listOf(
                Line(5f, 6f, 19f, 6f),
                Line(8f, 11f, 16f, 11f),
                Line(12f, 11f, 12f, 19f),
                poly(8.5f to 15.5f, 12f to 19f, 15.5f to 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MINUS,
        DesktopGlyphArt(listOf(Line(5.5f, 12f, 18.5f, 12f))),
    )
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putNavigationAndZoomGlyphs() {
    put(DesktopChromeGlyph.CHEVRON_DOWN, DesktopGlyphArt(listOf(poly(6f to 9f, 12f to 15f, 18f to 9f))))
    put(DesktopChromeGlyph.CHEVRON_UP, DesktopGlyphArt(listOf(poly(6f to 15f, 12f to 9f, 18f to 15f))))
    put(DesktopChromeGlyph.CHEVRON_LEFT, DesktopGlyphArt(listOf(poly(15f to 6f, 9f to 12f, 15f to 18f))))
    put(DesktopChromeGlyph.CHEVRON_RIGHT, DesktopGlyphArt(listOf(poly(9f to 6f, 15f to 12f, 9f to 18f))))
    put(
        DesktopChromeGlyph.ARROW_UP,
        DesktopGlyphArt(listOf(Line(12f, 19f, 12f, 5f), poly(7f to 10f, 12f to 5f, 17f to 10f))),
    )
    put(
        DesktopChromeGlyph.ARROW_DOWN,
        DesktopGlyphArt(listOf(Line(12f, 5f, 12f, 19f), poly(7f to 14f, 12f to 19f, 17f to 14f))),
    )
    put(
        DesktopChromeGlyph.DRAG_HANDLE,
        DesktopGlyphArt(
            listOf(
                Line(5f, 9.5f, 19f, 9.5f),
                Line(5f, 14.5f, 19f, 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MOVE,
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
        DesktopChromeGlyph.FIT_WIDTH,
        DesktopGlyphArt(
            listOf(
                Line(3.5f, 5f, 3.5f, 19f),
                Line(20.5f, 5f, 20.5f, 19f),
                Line(6.5f, 12f, 17.5f, 12f),
                poly(9.5f to 9f, 6.5f to 12f, 9.5f to 15f),
                poly(14.5f to 9f, 17.5f to 12f, 14.5f to 15f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.FIT_PAGE,
        DesktopGlyphArt(
            listOf(
                poly(4f to 8.5f, 4f to 4f, 8.5f to 4f),
                poly(15.5f to 4f, 20f to 4f, 20f to 8.5f),
                poly(4f to 15.5f, 4f to 20f, 8.5f to 20f),
                poly(15.5f to 20f, 20f to 20f, 20f to 15.5f),
                Rect(8.5f, 7.5f, 7f, 9f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ZOOM_IN,
        DesktopGlyphArt(
            listOf(
                Circle(10.5f, 10.5f, 6f),
                Line(15f, 15f, 20f, 20f),
                Line(10.5f, 7.8f, 10.5f, 13.2f),
                Line(7.8f, 10.5f, 13.2f, 10.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ZOOM_OUT,
        DesktopGlyphArt(
            listOf(
                Circle(10.5f, 10.5f, 6f),
                Line(15f, 15f, 20f, 20f),
                Line(7.8f, 10.5f, 13.2f, 10.5f),
            ),
        ),
    )
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putAlignAndDistributeGlyphs() {
    put(
        DesktopChromeGlyph.ALIGN_LEFT,
        DesktopGlyphArt(
            listOf(
                Line(4f, 4.5f, 4f, 19.5f),
                Line(7.5f, 7f, 19f, 7f),
                Line(7.5f, 12f, 15f, 12f),
                Line(7.5f, 17f, 17.5f, 17f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ALIGN_H_CENTRE,
        DesktopGlyphArt(
            listOf(
                Line(12f, 4f, 12f, 20f),
                Line(5f, 7f, 19f, 7f),
                Line(7.5f, 12f, 16.5f, 12f),
                Line(6f, 17f, 18f, 17f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ALIGN_RIGHT,
        DesktopGlyphArt(
            listOf(
                Line(20f, 4.5f, 20f, 19.5f),
                Line(5f, 7f, 16.5f, 7f),
                Line(9f, 12f, 16.5f, 12f),
                Line(6.5f, 17f, 16.5f, 17f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ALIGN_JUSTIFY,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 6.5f, 19.5f, 6.5f),
                Line(4.5f, 10.5f, 19.5f, 10.5f),
                Line(4.5f, 14.5f, 19.5f, 14.5f),
                Line(4.5f, 18.5f, 19.5f, 18.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ALIGN_TOP,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 4.5f, 19.5f, 4.5f),
                Rect(7f, 7.5f, 3.5f, 11.5f),
                Rect(13.5f, 7.5f, 3.5f, 7.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ALIGN_V_MIDDLE,
        DesktopGlyphArt(
            listOf(
                Line(4f, 12f, 20f, 12f),
                Rect(7f, 6f, 3.5f, 12f),
                Rect(13.5f, 8f, 3.5f, 8f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ALIGN_BOTTOM,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 19.5f, 19.5f, 19.5f),
                Rect(7f, 5f, 3.5f, 11.5f),
                Rect(13.5f, 9f, 3.5f, 7.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.DISTRIBUTE_H,
        DesktopGlyphArt(
            listOf(
                Line(4f, 4.5f, 4f, 19.5f),
                Line(20f, 4.5f, 20f, 19.5f),
                Rect(9.5f, 7f, 5f, 10f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.DISTRIBUTE_V,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 4f, 19.5f, 4f),
                Line(4.5f, 20f, 19.5f, 20f),
                Rect(7f, 9.5f, 10f, 5f),
            ),
        ),
    )
}

private fun MutableMap<DesktopChromeGlyph, DesktopGlyphArt>.putStateAndPaneGlyphs() {
    put(
        DesktopChromeGlyph.EYE,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M2.8 12 Q12 5 21.2 12 Q12 19 2.8 12 Z"),
                Circle(12f, 12f, 2.8f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.EYE_OFF,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M2.8 12 Q12 5 21.2 12 Q12 19 2.8 12 Z"),
                Circle(12f, 12f, 2.4f),
                Line(4.5f, 4.5f, 19.5f, 19.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.LOCK,
        DesktopGlyphArt(
            listOf(
                RoundRect(5.5f, 10.5f, 13f, 9.5f, 1.8f),
                SvgStroke("M8.2 10.5 V7.5 A3.8 3.8 0 0 1 15.8 7.5 V10.5"),
                Circle(12f, 15.2f, 1.2f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.UNLOCK,
        DesktopGlyphArt(
            listOf(
                RoundRect(5.5f, 10.5f, 13f, 9.5f, 1.8f),
                SvgStroke("M8.2 10.5 V7.5 A3.8 3.8 0 0 1 15.6 6.2"),
                Circle(12f, 15.2f, 1.2f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ASPECT_LOCK,
        DesktopGlyphArt(
            listOf(
                poly(4f to 9f, 4f to 4.5f, 8.5f to 4.5f),
                poly(15.5f to 19.5f, 20f to 19.5f, 20f to 15f),
                RoundRect(8.5f, 11f, 7f, 6f, 1.2f),
                SvgStroke("M10 11 V9 A2 2 0 0 1 14 9 V11"),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.ASPECT_UNLOCK,
        DesktopGlyphArt(
            listOf(
                poly(4f to 9f, 4f to 4.5f, 8.5f to 4.5f),
                poly(15.5f to 19.5f, 20f to 19.5f, 20f to 15f),
                RoundRect(8.5f, 11f, 7f, 6f, 1.2f),
                SvgStroke("M10 11 V8.8 A2 2 0 0 1 13.8 8"),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SNAP,
        DesktopGlyphArt(
            listOf(
                Line(8f, 4f, 8f, 20f, dashed = true),
                Line(16f, 4f, 16f, 20f, dashed = true),
                Line(4f, 8f, 20f, 8f, dashed = true),
                Line(4f, 16f, 20f, 16f, dashed = true),
                Circle(12f, 12f, 2.1f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.LOOP,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M6 12 A6 6 0 0 1 17 8.5"),
                poly(14f to 8.5f, 17.5f to 8.5f, 17.5f to 5f),
                SvgStroke("M18 12 A6 6 0 0 1 7 15.5"),
                poly(10f to 15.5f, 6.5f to 15.5f, 6.5f to 19f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.TIMELINE,
        DesktopGlyphArt(
            listOf(
                poly(4.5f to 17f, 9.5f to 10f, 14.5f to 14f, 19.5f to 7f),
                Circle(4.5f, 17f, 1.6f, filled = true),
                Circle(9.5f, 10f, 1.6f, filled = true),
                Circle(14.5f, 14f, 1.6f, filled = true),
                Circle(19.5f, 7f, 1.6f, filled = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SWAP_VERT,
        DesktopGlyphArt(
            listOf(
                Line(8.5f, 18.5f, 8.5f, 5.5f),
                poly(5.5f to 8.5f, 8.5f to 5.5f, 11.5f to 8.5f),
                Line(15.5f, 5.5f, 15.5f, 18.5f),
                poly(12.5f to 15.5f, 15.5f to 18.5f, 18.5f to 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SWAP_HORIZ,
        DesktopGlyphArt(
            listOf(
                Line(5.5f, 8.5f, 18.5f, 8.5f),
                poly(15.5f to 5.5f, 18.5f to 8.5f, 15.5f to 11.5f),
                Line(18.5f, 15.5f, 5.5f, 15.5f),
                poly(8.5f to 12.5f, 5.5f to 15.5f, 8.5f to 18.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MOVE_TO_START,
        DesktopGlyphArt(
            listOf(
                Line(5.5f, 5.5f, 5.5f, 18.5f),
                Line(18.5f, 12f, 9f, 12f),
                poly(12.5f to 8f, 8.5f to 12f, 12.5f to 16f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MOVE_TO_END,
        DesktopGlyphArt(
            listOf(
                Line(18.5f, 5.5f, 18.5f, 18.5f),
                Line(5.5f, 12f, 15f, 12f),
                poly(11.5f to 8f, 15.5f to 12f, 11.5f to 16f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.INSERT_BEFORE,
        DesktopGlyphArt(
            listOf(
                Line(5f, 6f, 5f, 18f, dashed = true),
                Line(9f, 12f, 13f, 12f),
                poly(11.5f to 9.5f, 9f to 12f, 11.5f to 14.5f),
                RoundRect(14.5f, 5f, 5.5f, 14f, 1f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.INSERT_AFTER,
        DesktopGlyphArt(
            listOf(
                RoundRect(4f, 5f, 5.5f, 14f, 1f),
                Line(11f, 12f, 15f, 12f),
                poly(12.5f to 9.5f, 15f to 12f, 12.5f to 14.5f),
                Line(19f, 6f, 19f, 18f, dashed = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MOVE_TO_PANE,
        DesktopGlyphArt(
            listOf(
                RoundRect(3.5f, 4.5f, 17f, 15f, 1.5f),
                Line(12f, 4.5f, 12f, 19.5f),
                Line(6.5f, 12f, 16.5f, 12f),
                poly(14f to 9.5f, 16.5f to 12f, 14f to 14.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.MIRROR_PANE,
        DesktopGlyphArt(
            listOf(
                RoundRect(3.5f, 5.5f, 6.5f, 13f, 1f),
                RoundRect(14f, 5.5f, 6.5f, 13f, 1f),
                Line(12f, 3.5f, 12f, 20.5f, dashed = true),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.BEAUTIFY,
        DesktopGlyphArt(
            listOf(
                Line(4.5f, 19.5f, 15.5f, 8.5f),
                Line(12.5f, 11.5f, 14f, 13f),
                Line(18f, 3.5f, 18f, 7.5f),
                Line(16f, 5.5f, 20f, 5.5f),
                Line(8.5f, 3.5f, 8.5f, 6.5f),
                Line(7f, 5f, 10f, 5f),
                Line(19f, 12.5f, 19f, 15.5f),
                Line(17.5f, 14f, 20.5f, 14f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.EXPAND,
        DesktopGlyphArt(
            listOf(
                poly(14f to 4.5f, 19.5f to 4.5f, 19.5f to 10f),
                Line(19.5f, 4.5f, 13.5f, 10.5f),
                poly(10f to 19.5f, 4.5f to 19.5f, 4.5f to 14f),
                Line(4.5f, 19.5f, 10.5f, 13.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.FULLSCREEN,
        DesktopGlyphArt(
            listOf(
                poly(4f to 8.5f, 4f to 4f, 8.5f to 4f),
                poly(15.5f to 4f, 20f to 4f, 20f to 8.5f),
                poly(4f to 15.5f, 4f to 20f, 8.5f to 20f),
                poly(15.5f to 20f, 20f to 20f, 20f to 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.FULLSCREEN_EXIT,
        DesktopGlyphArt(
            listOf(
                poly(4f to 8.5f, 8.5f to 8.5f, 8.5f to 4f),
                poly(15.5f to 4f, 15.5f to 8.5f, 20f to 8.5f),
                poly(4f to 15.5f, 8.5f to 15.5f, 8.5f to 20f),
                poly(15.5f to 20f, 15.5f to 15.5f, 20f to 15.5f),
            ),
        ),
    )
    put(
        DesktopChromeGlyph.SPLIT_VIEW,
        DesktopGlyphArt(
            listOf(
                RoundRect(3.5f, 4.5f, 17f, 15f, 1.5f),
                Line(12f, 4.5f, 12f, 19.5f),
            ),
        ),
    )
}
