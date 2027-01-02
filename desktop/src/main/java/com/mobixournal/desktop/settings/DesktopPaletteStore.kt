package com.mobixournal.desktop.settings

import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.DesktopInks
import com.mobixournal.desktop.ink.PaletteCodec
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.InkGeometry
import java.util.Properties

/**
 * Pen and highlighter palette, widths, favourites, and line-style persistence extracted from
 * [DesktopSettings]. Reads and writes the owning [properties] directly and triggers [save] on write.
 */
internal class DesktopPaletteStore(
    private val properties: Properties,
    private val save: () -> Unit,
    private val lineStyleOf: (String?) -> LineStyle,
) {
    var inkColour: Int
        get() = PaletteCodec.parseHex(properties.getProperty(DesktopSettings.KEY_INK_COLOUR))
            ?.let(PenPalette::opaque)
            ?: DesktopInk().colour
        set(value) {
            properties.setProperty(DesktopSettings.KEY_INK_COLOUR, PaletteCodec.hex(value))
            save()
        }

    var colourFavourites: List<Int>
        get() = PaletteCodec.decodeFavourites(properties.getProperty(DesktopSettings.KEY_COLOUR_FAVOURITES))
        set(value) {
            properties.setProperty(
                DesktopSettings.KEY_COLOUR_FAVOURITES,
                PaletteCodec.encode(value.map(PenPalette::opaque).take(PaletteCodec.FAVOURITES)),
            )
            save()
        }

    var paletteCustom: Int?
        get() = PaletteCodec.parseHex(properties.getProperty(DesktopSettings.KEY_PALETTE_CUSTOM))
            ?.let(PenPalette::opaque)
        set(value) {
            if (value == null) {
                properties.remove(DesktopSettings.KEY_PALETTE_CUSTOM)
            } else {
                properties.setProperty(DesktopSettings.KEY_PALETTE_CUSTOM, PaletteCodec.hex(value))
            }
            save()
        }

    var highlighterColour: Int
        get() = PaletteCodec.parseHex(properties.getProperty(DesktopSettings.KEY_HIGHLIGHTER_COLOUR))
            ?.let(PenPalette::opaque)
            ?: DesktopInks().highlighter.colour
        set(value) {
            properties.setProperty(DesktopSettings.KEY_HIGHLIGHTER_COLOUR, PaletteCodec.hex(value))
            save()
        }

    var highlighterWidth: Float
        get() = properties.getProperty(DesktopSettings.KEY_HIGHLIGHTER_WIDTH)?.toFloatOrNull()
            ?.let { raw ->
                if (raw < PenPalette.HIGHLIGHTER_WIDTH_MIN) {
                    InkGeometry.highlighterWidthFor(raw).toFloat()
                } else {
                    PenPalette.clampHighlighterWidth(raw)
                }
            }
            ?: DesktopInks().highlighter.width
        set(value) {
            properties.setProperty(
                DesktopSettings.KEY_HIGHLIGHTER_WIDTH,
                PenPalette.clampHighlighterWidth(value).toString(),
            )
            save()
        }

    var eraserWidth: Float
        get() = properties.getProperty(DesktopSettings.KEY_ERASER_WIDTH)?.toFloatOrNull()
            ?.takeIf { it.isFinite() }
            ?.let(PenPalette::clampEraserWidth)
            ?: PenPalette.DEFAULT_ERASER_WIDTH
        set(value) {
            properties.setProperty(
                DesktopSettings.KEY_ERASER_WIDTH,
                PenPalette.clampEraserWidth(value).toString(),
            )
            save()
        }

    var eraserWidths: List<Float>
        get() {
            val raw = properties.getProperty(DesktopSettings.KEY_ERASER_WIDTHS)
            val parsed = raw?.split(',')
                ?.mapNotNull { it.trim().toFloatOrNull()?.takeIf(Float::isFinite)?.let(PenPalette::clampEraserWidth) }
            return if (parsed != null && parsed.size == PenPalette.DEFAULT_ERASER_WIDTHS.size) {
                parsed
            } else {
                PenPalette.DEFAULT_ERASER_WIDTHS
            }
        }
        set(value) {
            val clean = if (value.size == PenPalette.DEFAULT_ERASER_WIDTHS.size) {
                value.map(PenPalette::clampEraserWidth)
            } else {
                PenPalette.DEFAULT_ERASER_WIDTHS
            }
            properties.setProperty(DesktopSettings.KEY_ERASER_WIDTHS, clean.joinToString(","))
            save()
        }

    var highlighterFavourites: List<Int>
        get() = PaletteCodec.decodeFavourites(
            properties.getProperty(DesktopSettings.KEY_HIGHLIGHTER_FAVOURITES),
            PenPalette.HIGHLIGHTER_FAVOURITES,
        )
        set(value) {
            properties.setProperty(
                DesktopSettings.KEY_HIGHLIGHTER_FAVOURITES,
                PaletteCodec.encode(value.map(PenPalette::opaque).take(PaletteCodec.FAVOURITES)),
            )
            save()
        }

    var inkWidth: Float
        get() = properties.getProperty(DesktopSettings.KEY_INK_WIDTH)?.toFloatOrNull()
            ?.let(PenPalette::clampWidth)
            ?: DesktopInk().width
        set(value) {
            properties.setProperty(DesktopSettings.KEY_INK_WIDTH, PenPalette.clampWidth(value).toString())
            save()
        }

    var inkLineStyle: LineStyle
        get() = lineStyleOf(properties.getProperty(DesktopSettings.KEY_INK_LINE_STYLE))
        set(value) {
            properties.setProperty(DesktopSettings.KEY_INK_LINE_STYLE, value.name)
            save()
        }

    var highlighterLineStyle: LineStyle
        get() = lineStyleOf(properties.getProperty(DesktopSettings.KEY_HIGHLIGHTER_LINE_STYLE))
        set(value) {
            properties.setProperty(DesktopSettings.KEY_HIGHLIGHTER_LINE_STYLE, value.name)
            save()
        }
}
