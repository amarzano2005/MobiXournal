package com.mobixournal.desktop.glyphs

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mobixournal.design.ToolGlyph
import com.mobixournal.desktop.tools.DesktopTool

/**
 * Desktop adapter delegating every tool glyph to the dedicated GTK-symbolic desktop icon set
 * (`DesktopToolGlyphs.kt`), completely decoupled from Android's `ToolGlyphCatalogue`.
 */
internal fun DrawScope.drawToolGlyph(tool: DesktopTool, color: Color) =
    drawDesktopToolGlyph(tool.glyph.toDesktopToolGlyph(), color)

internal fun DrawScope.drawToolGlyph(glyph: ToolGlyph, color: Color) =
    drawDesktopToolGlyph(glyph.toDesktopToolGlyph(), color)

internal fun DrawScope.drawToolGlyph(tool: DesktopTool, color: Color, side: Float, at: Offset) =
    drawDesktopToolGlyph(tool.glyph.toDesktopToolGlyph(), color, side = side, at = at)

internal fun DrawScope.drawToolGlyph(glyph: ToolGlyph, color: Color, side: Float, at: Offset) =
    drawDesktopToolGlyph(glyph.toDesktopToolGlyph(), color, side = side, at = at)

internal val DesktopTool.desktopGlyph: DesktopToolGlyph
    get() = glyph.toDesktopToolGlyph()

internal val DesktopTool.glyph: ToolGlyph
    get() = when (this) {
        DesktopTool.PEN -> ToolGlyph.PEN
        DesktopTool.HIGHLIGHTER -> ToolGlyph.HIGHLIGHTER
        DesktopTool.HAND -> ToolGlyph.HAND
        DesktopTool.ERASER -> ToolGlyph.ERASER
        DesktopTool.ERASER_WHOLE -> ToolGlyph.ERASER_WHOLE
        DesktopTool.VERTICAL_SPACE -> ToolGlyph.VSPACE
        DesktopTool.LASSO -> ToolGlyph.LASSO
        DesktopTool.MARQUEE -> ToolGlyph.MARQUEE
        DesktopTool.BG_SELECT -> ToolGlyph.SELECT_BG
        DesktopTool.SETSQUARE -> ToolGlyph.SETSQUARE
        DesktopTool.COMPASS -> ToolGlyph.COMPASS
        DesktopTool.PDF_TEXT_SELECT -> ToolGlyph.SELECT_TEXT
        DesktopTool.TEXT -> ToolGlyph.TEXT
        DesktopTool.AUDIO -> ToolGlyph.PLAY
        DesktopTool.MATH -> ToolGlyph.TEXIMAGE
        DesktopTool.LINE -> ToolGlyph.LINE
        DesktopTool.SPLINE -> ToolGlyph.SPLINE
        DesktopTool.ARROW -> ToolGlyph.ARROW
        DesktopTool.DOUBLE_ARROW -> ToolGlyph.DOUBLE_ARROW
        DesktopTool.DIMENSION -> ToolGlyph.DIMENSION
        DesktopTool.RECTANGLE -> ToolGlyph.RECTANGLE
        DesktopTool.ELLIPSE -> ToolGlyph.ELLIPSE
        DesktopTool.TRIANGLE -> ToolGlyph.TRIANGLE
        DesktopTool.TRAPEZOID -> ToolGlyph.TRAPEZOID
        DesktopTool.POLYGON -> ToolGlyph.POLYGON
        DesktopTool.PLOT -> ToolGlyph.PLOT
        DesktopTool.AXES -> ToolGlyph.AXES
        DesktopTool.TABLE -> ToolGlyph.TABLE
        DesktopTool.CIRCUIT -> ToolGlyph.RESISTOR
        DesktopTool.CIRCUIT_ACTIVE -> ToolGlyph.DIODE
        DesktopTool.CIRCUIT_LOGIC -> ToolGlyph.AND_GATE
    }
