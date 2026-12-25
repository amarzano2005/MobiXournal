package com.mobixournal.desktop.glyphs

import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Circle
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.Line
import com.mobixournal.desktop.glyphs.DesktopGlyphPart.SvgStroke

/** GTK-symbolic desktop electronic circuit and logic gate icon art. */
internal fun buildToolArtCircuit(): Map<DesktopToolGlyph, DesktopGlyphArt> = buildMap {
    putPassiveAndSourceSymbols()
    putActiveAndSwitchSymbols()
    putLogicGateSymbols()
}

private fun MutableMap<DesktopToolGlyph, DesktopGlyphArt>.putPassiveAndSourceSymbols() {
    put(
        DesktopToolGlyph.RESISTOR,
        DesktopGlyphArt(
            listOf(
                Line(2.5f, 12f, 5.5f, 12f),
                poly(5.5f to 12f, 7f to 8.5f, 9.5f to 15.5f, 12f to 8.5f, 14.5f to 15.5f, 17f to 8.5f, 18.5f to 12f),
                Line(18.5f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.CAPACITOR,
        DesktopGlyphArt(
            listOf(
                Line(3f, 12f, 10f, 12f),
                Line(10f, 6.5f, 10f, 17.5f),
                Line(14f, 6.5f, 14f, 17.5f),
                Line(14f, 12f, 21f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.INDUCTOR,
        DesktopGlyphArt(
            listOf(
                Line(2.5f, 13.5f, 5f, 13.5f),
                SvgStroke("M5 13.5 A2.3 3 0 0 1 9.6 13.5 A2.3 3 0 0 1 14.2 13.5 A2.3 3 0 0 1 18.8 13.5"),
                Line(18.8f, 13.5f, 21.5f, 13.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.GROUND,
        DesktopGlyphArt(
            listOf(
                Line(12f, 4.5f, 12f, 11.5f),
                Line(5.5f, 11.5f, 18.5f, 11.5f),
                Line(8f, 15f, 16f, 15f),
                Line(10.2f, 18.5f, 13.8f, 18.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.DC_SOURCE,
        DesktopGlyphArt(
            listOf(
                Line(12f, 3.5f, 12f, 6.5f),
                Circle(12f, 12f, 5.5f),
                Line(12f, 9f, 12f, 12f),
                Line(10.5f, 10.5f, 13.5f, 10.5f),
                Line(10.5f, 14.5f, 13.5f, 14.5f),
                Line(12f, 17.5f, 12f, 20.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.CURRENT_SOURCE,
        DesktopGlyphArt(
            listOf(
                Line(12f, 3.5f, 12f, 6.5f),
                Circle(12f, 12f, 5.5f),
                Line(12f, 15f, 12f, 8.8f),
                poly(9.6f to 11.2f, 12f to 8.8f, 14.4f to 11.2f),
                Line(12f, 17.5f, 12f, 20.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.TRANSFORMER,
        DesktopGlyphArt(
            listOf(
                SvgStroke("M5 5.5 A2.5 2.1 0 0 1 5 9.8 A2.5 2.1 0 0 1 5 14.1 A2.5 2.1 0 0 1 5 18.4"),
                SvgStroke("M19 5.5 A2.5 2.1 0 0 0 19 9.8 A2.5 2.1 0 0 0 19 14.1 A2.5 2.1 0 0 0 19 18.4"),
                Line(10.5f, 5.5f, 10.5f, 18.5f),
                Line(13.5f, 5.5f, 13.5f, 18.5f),
            ),
        ),
    )
}

private fun MutableMap<DesktopToolGlyph, DesktopGlyphArt>.putActiveAndSwitchSymbols() {
    put(
        DesktopToolGlyph.DIODE,
        DesktopGlyphArt(
            listOf(
                Line(3f, 12f, 8.5f, 12f),
                poly(8.5f to 7f, 15.5f to 12f, 8.5f to 17f, closed = true),
                Line(15.5f, 7f, 15.5f, 17f),
                Line(15.5f, 12f, 21f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.LED,
        DesktopGlyphArt(
            listOf(
                Line(3f, 13.5f, 8f, 13.5f),
                poly(8f to 9f, 14.5f to 13.5f, 8f to 18f, closed = true),
                Line(14.5f, 9f, 14.5f, 18f),
                Line(14.5f, 13.5f, 20.5f, 13.5f),
                Line(13f, 7.5f, 16f, 4.5f),
                Line(16.2f, 8.8f, 19.2f, 5.8f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.ZENER_DIODE,
        DesktopGlyphArt(
            listOf(
                Line(3f, 12f, 8.5f, 12f),
                poly(8.5f to 7f, 15.5f to 12f, 8.5f to 17f, closed = true),
                poly(13.5f to 7f, 15.5f to 7f, 15.5f to 17f, 17.5f to 17f),
                Line(15.5f, 12f, 21f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.OPAMP,
        DesktopGlyphArt(
            listOf(
                poly(5.5f to 5f, 19f to 12f, 5.5f to 19f, closed = true),
                Line(3f, 9f, 5.5f, 9f),
                Line(3f, 15f, 5.5f, 15f),
                Line(19f, 12f, 21.5f, 12f),
                Line(7.8f, 9.2f, 10.2f, 9.2f),
                Line(7.8f, 14.8f, 10.2f, 14.8f),
                Line(9f, 13.6f, 9f, 16f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.BJT_NPN,
        DesktopGlyphArt(
            listOf(
                Line(3.5f, 12f, 9.5f, 12f),
                Line(9.5f, 6.5f, 9.5f, 17.5f),
                Line(9.5f, 9.5f, 16.5f, 5.5f),
                Line(9.5f, 14.5f, 16.5f, 18.5f),
                poly(14f to 18.5f, 16.8f to 18.6f, 15.8f to 16.1f),
                Circle(12f, 12f, 7.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.BJT_PNP,
        DesktopGlyphArt(
            listOf(
                Line(3.5f, 12f, 9.5f, 12f),
                Line(9.5f, 6.5f, 9.5f, 17.5f),
                Line(9.5f, 9.5f, 16.5f, 5.5f),
                Line(9.5f, 14.5f, 16.5f, 18.5f),
                poly(11.8f to 6.2f, 9.8f to 9.2f, 13.3f to 8.9f),
                Circle(12f, 12f, 7.5f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.SWITCH_OPEN,
        DesktopGlyphArt(
            listOf(
                Line(3f, 14f, 7.5f, 14f),
                Circle(8.5f, 14f, 1.3f),
                Line(9.6f, 13.2f, 16f, 8.5f),
                Circle(16f, 14f, 1.3f),
                Line(17.3f, 14f, 21f, 14f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.SWITCH_CLOSED,
        DesktopGlyphArt(
            listOf(
                Line(3f, 13f, 7.5f, 13f),
                Circle(8.5f, 13f, 1.3f),
                Line(9.8f, 13f, 14.7f, 13f),
                Circle(16f, 13f, 1.3f),
                Line(17.3f, 13f, 21f, 13f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.JUNCTION,
        DesktopGlyphArt(
            listOf(
                Line(4f, 12f, 20f, 12f),
                Line(12f, 4f, 12f, 20f),
                Circle(12f, 12f, 2.4f, filled = true),
            ),
        ),
    )
}

private fun MutableMap<DesktopToolGlyph, DesktopGlyphArt>.putLogicGateSymbols() {
    put(
        DesktopToolGlyph.AND_GATE,
        DesktopGlyphArt(
            listOf(
                Line(3f, 9f, 7f, 9f),
                Line(3f, 15f, 7f, 15f),
                SvgStroke("M7 6 H12 A6 6 0 0 1 12 18 H7 Z"),
                Line(18f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.OR_GATE,
        DesktopGlyphArt(
            listOf(
                Line(3f, 9f, 7.5f, 9f),
                Line(3f, 15f, 7.5f, 15f),
                SvgStroke("M6.5 6 Q9.5 12 6.5 18 Q13.5 18 18 12 Q13.5 6 6.5 6 Z"),
                Line(18f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.NOT_GATE,
        DesktopGlyphArt(
            listOf(
                Line(3f, 12f, 6.5f, 12f),
                poly(6.5f to 6.5f, 15.5f to 12f, 6.5f to 17.5f, closed = true),
                Circle(17.1f, 12f, 1.5f),
                Line(18.6f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.NAND_GATE,
        DesktopGlyphArt(
            listOf(
                Line(2.8f, 9f, 6.5f, 9f),
                Line(2.8f, 15f, 6.5f, 15f),
                SvgStroke("M6.5 6 H10.5 A6 6 0 0 1 10.5 18 H6.5 Z"),
                Circle(18f, 12f, 1.4f),
                Line(19.4f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.NOR_GATE,
        DesktopGlyphArt(
            listOf(
                Line(2.8f, 9f, 6.8f, 9f),
                Line(2.8f, 15f, 6.8f, 15f),
                SvgStroke("M5.8 6 Q8.6 12 5.8 18 Q12.2 18 16.5 12 Q12.2 6 5.8 6 Z"),
                Circle(18f, 12f, 1.4f),
                Line(19.4f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.XOR_GATE,
        DesktopGlyphArt(
            listOf(
                Line(2.5f, 9f, 5.5f, 9f),
                Line(2.5f, 15f, 5.5f, 15f),
                SvgStroke("M5 6 Q7.8 12 5 18"),
                SvgStroke("M7.8 6 Q10.6 12 7.8 18 Q14.2 18 18.2 12 Q14.2 6 7.8 6 Z"),
                Line(18.2f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.XNOR_GATE,
        DesktopGlyphArt(
            listOf(
                Line(2.2f, 9f, 5f, 9f),
                Line(2.2f, 15f, 5f, 15f),
                SvgStroke("M4.5 6 Q7 12 4.5 18"),
                SvgStroke("M7 6 Q9.5 12 7 18 Q12.8 18 16.6 12 Q12.8 6 7 6 Z"),
                Circle(18.1f, 12f, 1.35f),
                Line(19.5f, 12f, 21.5f, 12f),
            ),
        ),
    )
    put(
        DesktopToolGlyph.BUFFER_GATE,
        DesktopGlyphArt(
            listOf(
                Line(3.5f, 12f, 7.5f, 12f),
                poly(7.5f to 6.5f, 17f to 12f, 7.5f to 17.5f, closed = true),
                Line(17f, 12f, 21f, 12f),
            ),
        ),
    )
}
