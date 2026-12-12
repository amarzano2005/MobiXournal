package com.mobixournal.design

/**
 * What is left of the chemistry half of the tool-glyph catalogue.
 *
 * The three bond orders went with their tools: the app no longer offers a chemistry palette, so a bond
 * glyph would be art for a button that does not exist. The aromatic ring stays in the catalogue as
 * `ToolGlyph.BENZENE`, because the chemistry **drawing guide** still draws that picture.
 *
 * The spline's art lives here too, and is unrelated to the palette that used to share the file.
 */

internal fun splineGlyph(): List<GlyphPart> = listOf(
    GlyphPart.Cubic(3f, 18f, 8f, 3f, 16f, 21f, 21f, 6f),
    GlyphPart.Circle(3f, 18f, 1.4f),
    GlyphPart.Circle(12f, 12f, 1.2f),
    GlyphPart.Circle(21f, 6f, 1.4f),
)
