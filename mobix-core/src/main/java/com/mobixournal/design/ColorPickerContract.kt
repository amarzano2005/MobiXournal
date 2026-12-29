package com.mobixournal.design

import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import java.util.Locale

/** Which persisted user palette feeds a colour picker control. */
enum class ColorPaletteSource {
    PEN,
    HIGHLIGHTER,
}

/**
 * Declarative contract for any colour slot across Android and Desktop:
 * which user palette seeds the swatch strip, whether `None` (clear) is allowed,
 * whether an opacity slider is exposed, what default alpha applies when picking a
 * fresh fill/highlight, and whether the 4-way line-style switcher accompanies it.
 */
data class ColorSlotSpec(
    val paletteSource: ColorPaletteSource = ColorPaletteSource.PEN,
    val allowNone: Boolean = false,
    val allowOpacity: Boolean = false,
    val defaultAlpha: Int = 0xFF,
    val allowLineStyle: Boolean = false,
) {
    companion object {
        val PEN_INK = ColorSlotSpec(
            paletteSource = ColorPaletteSource.PEN,
        )
        val HIGHLIGHTER_INK = ColorSlotSpec(
            paletteSource = ColorPaletteSource.HIGHLIGHTER,
        )
        val STROKE_WITH_STYLE = ColorSlotSpec(
            paletteSource = ColorPaletteSource.PEN,
            allowLineStyle = true,
        )
        val SHAPE_FILL = ColorSlotSpec(
            paletteSource = ColorPaletteSource.PEN,
            allowNone = true,
            allowOpacity = true,
            defaultAlpha = 0x40,
        )
        val TABLE_CELL_FILL = ColorSlotSpec(
            paletteSource = ColorPaletteSource.PEN,
            allowNone = true,
            allowOpacity = true,
            defaultAlpha = 0x33,
        )
        val TEXT_HIGHLIGHT = ColorSlotSpec(
            paletteSource = ColorPaletteSource.HIGHLIGHTER,
            allowNone = true,
            allowOpacity = true,
            defaultAlpha = 0x55,
        )
    }
}

/** Shared pure rules for series colour assignment, page colour extraction, and display names. */
object ColorPickerRules {

    private val KNOWN_NAMES: Map<Int, String> = mapOf(
        0x000000 to "Black",
        0xFF0000 to "Red",
        0x008000 to "Green",
        0x3333CC to "Blue",
        0x0000FF to "Blue",
        0xFF8000 to "Orange",
        0xFFFF00 to "Yellow",
        0xFF00FF to "Magenta",
        0xFFFFFF to "White",
        0x00E5FF to "Cyan",
        0x808080 to "Gray",
    )

    /**
     * Picks the next distinct series colour from the user's live [palette] (falling back to
     * [PenPalette.COLORS] when empty), skipping white when non-white alternatives exist.
     */
    fun nextSeriesColor(palette: List<Int>, usedColors: Collection<Int>): Int {
        val source = palette.map(PenPalette::opaque).distinct().ifEmpty { PenPalette.COLORS }
        val nonWhite = source.filter { (it and 0xFFFFFF) != 0xFFFFFF }.ifEmpty { source }
        val usedRgb = usedColors.mapTo(HashSet()) { it and 0xFFFFFF }
        return nonWhite.firstOrNull { (it and 0xFFFFFF) !in usedRgb }
            ?: nonWhite[usedColors.size % nonWhite.size]
    }

    /**
     * Collects distinct opaque ARGB colours currently used across [elements], preserving first-seen
     * order and capping the result at [maxColors].
     */
    fun extractPageColors(elements: Iterable<Element>, maxColors: Int = 10): List<Int> {
        if (maxColors <= 0) return emptyList()
        val seen = LinkedHashSet<Int>()
        fun record(argb: Int?) {
            if (argb == null || seen.size >= maxColors) return
            seen += PenPalette.opaque(argb)
        }
        for (element in elements) {
            if (seen.size >= maxColors) break
            when (element) {
                is Stroke -> record(element.color)
                is TextElement -> {
                    record(element.color)
                    element.runs?.forEach { run ->
                        record(run.color)
                        record(run.highlightColor)
                    }
                }
                is TexImageElement -> record(element.color)
                is MathBlockElement -> record(element.color)
                is PlotElement -> {
                    element.curves.forEach { record(it.color) }
                    record(element.axisColor)
                }
                is ParametricShapeElement -> {
                    record(element.strokeColor)
                    record(element.fillColor)
                }
                is CircuitElement -> record(element.strokeColor)
                is SplineElement -> record(element.color)
                is TableElement -> {
                    record(element.borderColor)
                    for (row in element.cells) {
                        for (cell in row) {
                            record(cell.fillColor)
                            if (seen.size >= maxColors) break
                        }
                        if (seen.size >= maxColors) break
                    }
                }
                else -> Unit
            }
        }
        return seen.toList()
    }

    /** Human-readable label for a colour value: `"None"`, a standard name, or uppercase `#RRGGBB`. */
    fun colorDisplayLabel(argb: Int?): String {
        if (argb == null) return "None"
        val rgb = argb and 0xFFFFFF
        return KNOWN_NAMES[rgb] ?: String.format(Locale.ROOT, "#%06X", rgb)
    }

    /** Replace the alpha byte of [argb] with clamped [alpha] (0..255). */
    fun withAlphaByte(argb: Int, alpha: Int): Int =
        (argb and 0x00FFFFFF) or (alpha.coerceIn(0, 0xFF) shl 24)
}
