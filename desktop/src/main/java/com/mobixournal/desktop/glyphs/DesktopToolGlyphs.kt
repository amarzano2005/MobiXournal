package com.mobixournal.desktop.glyphs

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mobixournal.design.ToolGlyph

/**
 * Dedicated desktop GTK-symbolic / Xournal++-inspired tool icon set, completely decoupled from
 * Android's `ToolGlyphCatalogue`.
 */
internal enum class DesktopToolGlyph {
    PEN,
    HIGHLIGHTER,
    ERASER,
    ERASER_WHOLE,
    HAND,
    MARQUEE,
    LASSO,
    SELECT_TEXT,
    SELECT_BG,
    TEXT,
    IMAGE,
    TEXIMAGE,
    VSPACE,
    PLAY,
    PAGE,
    PAGE_SIZE,
    LINE,
    SPLINE,
    ARROW,
    DOUBLE_ARROW,
    DIMENSION,
    AXES,
    PLOT,
    RECTANGLE,
    ELLIPSE,
    TRIANGLE,
    TRIANGLE_EQUILATERAL,
    TRIANGLE_ISOSCELES,
    TRIANGLE_RIGHT,
    TRIANGLE_SCALENE,
    SQUARE,
    TRAPEZOID,
    TRAPEZOID_RIGHT,
    TRAPEZOID_SCALENE,
    POLYGON,
    SETSQUARE,
    COMPASS,
    TABLE,
    RESISTOR,
    CAPACITOR,
    INDUCTOR,
    GROUND,
    DIODE,
    LED,
    ZENER_DIODE,
    OPAMP,
    BJT_NPN,
    BJT_PNP,
    DC_SOURCE,
    CURRENT_SOURCE,
    TRANSFORMER,
    SWITCH_OPEN,
    SWITCH_CLOSED,
    JUNCTION,
    AND_GATE,
    OR_GATE,
    NOT_GATE,
    NAND_GATE,
    NOR_GATE,
    XOR_GATE,
    XNOR_GATE,
    BUFFER_GATE,
}

private val desktopToolArtMap: Map<DesktopToolGlyph, DesktopGlyphArt> by lazy {
    buildToolArtCore() + buildToolArtCircuit()
}

internal fun desktopToolGlyphArt(glyph: DesktopToolGlyph): DesktopGlyphArt =
    desktopToolArtMap.getValue(glyph)

internal fun DrawScope.drawDesktopToolGlyph(glyph: DesktopToolGlyph, color: Color) {
    drawDesktopGlyphArt(desktopToolGlyphArt(glyph), color)
}

internal fun DrawScope.drawDesktopToolGlyph(glyph: DesktopToolGlyph, color: Color, side: Float, at: Offset) {
    drawDesktopGlyphArt(desktopToolGlyphArt(glyph), color, side = side, at = at)
}

/** Draw a regular n-gon centered on the 24-unit desktop icon grid. */
internal fun DrawScope.drawDesktopRegularPolygon(sides: Int, color: Color) {
    val n = sides.coerceAtLeast(3)
    val pts = (0 until n).map { i ->
        val angle = -Math.PI / 2.0 + (2.0 * Math.PI * i) / n
        (12.0 + 7.8 * kotlin.math.cos(angle)).toFloat() to (12.0 + 7.8 * kotlin.math.sin(angle)).toFloat()
    }
    drawDesktopGlyphArt(DesktopGlyphArt(listOf(DesktopGlyphPart.Polyline(pts, closed = true))), color)
}

/** Exhaustive bridge for desktop call sites referencing the [ToolGlyph] enum name. */
internal fun ToolGlyph.toDesktopToolGlyph(): DesktopToolGlyph = when (this) {
    ToolGlyph.PEN -> DesktopToolGlyph.PEN
    ToolGlyph.HIGHLIGHTER -> DesktopToolGlyph.HIGHLIGHTER
    ToolGlyph.ERASER -> DesktopToolGlyph.ERASER
    ToolGlyph.ERASER_WHOLE -> DesktopToolGlyph.ERASER_WHOLE
    ToolGlyph.HAND -> DesktopToolGlyph.HAND
    ToolGlyph.MARQUEE -> DesktopToolGlyph.MARQUEE
    ToolGlyph.LASSO -> DesktopToolGlyph.LASSO
    ToolGlyph.SELECT_TEXT -> DesktopToolGlyph.SELECT_TEXT
    ToolGlyph.SELECT_BG -> DesktopToolGlyph.SELECT_BG
    ToolGlyph.TEXT -> DesktopToolGlyph.TEXT
    ToolGlyph.IMAGE -> DesktopToolGlyph.IMAGE
    ToolGlyph.TEXIMAGE -> DesktopToolGlyph.TEXIMAGE
    ToolGlyph.VSPACE -> DesktopToolGlyph.VSPACE
    ToolGlyph.PLAY -> DesktopToolGlyph.PLAY
    ToolGlyph.PAGE -> DesktopToolGlyph.PAGE
    ToolGlyph.PAGE_SIZE -> DesktopToolGlyph.PAGE_SIZE
    ToolGlyph.LINE -> DesktopToolGlyph.LINE
    ToolGlyph.SPLINE -> DesktopToolGlyph.SPLINE
    ToolGlyph.ARROW -> DesktopToolGlyph.ARROW
    ToolGlyph.DOUBLE_ARROW -> DesktopToolGlyph.DOUBLE_ARROW
    ToolGlyph.DIMENSION -> DesktopToolGlyph.DIMENSION
    ToolGlyph.AXES -> DesktopToolGlyph.AXES
    ToolGlyph.PLOT -> DesktopToolGlyph.PLOT
    ToolGlyph.RECTANGLE -> DesktopToolGlyph.RECTANGLE
    ToolGlyph.ELLIPSE -> DesktopToolGlyph.ELLIPSE
    ToolGlyph.TRIANGLE -> DesktopToolGlyph.TRIANGLE
    ToolGlyph.TRIANGLE_EQUILATERAL -> DesktopToolGlyph.TRIANGLE_EQUILATERAL
    ToolGlyph.TRIANGLE_ISOSCELES -> DesktopToolGlyph.TRIANGLE_ISOSCELES
    ToolGlyph.TRIANGLE_RIGHT -> DesktopToolGlyph.TRIANGLE_RIGHT
    ToolGlyph.TRIANGLE_SCALENE -> DesktopToolGlyph.TRIANGLE_SCALENE
    ToolGlyph.SQUARE -> DesktopToolGlyph.SQUARE
    ToolGlyph.TRAPEZOID -> DesktopToolGlyph.TRAPEZOID
    ToolGlyph.TRAPEZOID_RIGHT -> DesktopToolGlyph.TRAPEZOID_RIGHT
    ToolGlyph.TRAPEZOID_SCALENE -> DesktopToolGlyph.TRAPEZOID_SCALENE
    ToolGlyph.POLYGON -> DesktopToolGlyph.POLYGON
    ToolGlyph.SETSQUARE -> DesktopToolGlyph.SETSQUARE
    ToolGlyph.COMPASS -> DesktopToolGlyph.COMPASS
    ToolGlyph.TABLE -> DesktopToolGlyph.TABLE
    ToolGlyph.RESISTOR -> DesktopToolGlyph.RESISTOR
    ToolGlyph.CAPACITOR -> DesktopToolGlyph.CAPACITOR
    ToolGlyph.INDUCTOR -> DesktopToolGlyph.INDUCTOR
    ToolGlyph.GROUND -> DesktopToolGlyph.GROUND
    ToolGlyph.DIODE -> DesktopToolGlyph.DIODE
    ToolGlyph.LED -> DesktopToolGlyph.LED
    ToolGlyph.ZENER_DIODE -> DesktopToolGlyph.ZENER_DIODE
    ToolGlyph.OPAMP -> DesktopToolGlyph.OPAMP
    ToolGlyph.BJT_NPN -> DesktopToolGlyph.BJT_NPN
    ToolGlyph.BJT_PNP -> DesktopToolGlyph.BJT_PNP
    ToolGlyph.DC_SOURCE -> DesktopToolGlyph.DC_SOURCE
    ToolGlyph.CURRENT_SOURCE -> DesktopToolGlyph.CURRENT_SOURCE
    ToolGlyph.TRANSFORMER -> DesktopToolGlyph.TRANSFORMER
    ToolGlyph.SWITCH_OPEN -> DesktopToolGlyph.SWITCH_OPEN
    ToolGlyph.SWITCH_CLOSED -> DesktopToolGlyph.SWITCH_CLOSED
    ToolGlyph.JUNCTION -> DesktopToolGlyph.JUNCTION
    ToolGlyph.AND_GATE -> DesktopToolGlyph.AND_GATE
    ToolGlyph.OR_GATE -> DesktopToolGlyph.OR_GATE
    ToolGlyph.NOT_GATE -> DesktopToolGlyph.NOT_GATE
    ToolGlyph.NAND_GATE -> DesktopToolGlyph.NAND_GATE
    ToolGlyph.NOR_GATE -> DesktopToolGlyph.NOR_GATE
    ToolGlyph.XOR_GATE -> DesktopToolGlyph.XOR_GATE
    ToolGlyph.XNOR_GATE -> DesktopToolGlyph.XNOR_GATE
    ToolGlyph.BUFFER_GATE -> DesktopToolGlyph.BUFFER_GATE
}
