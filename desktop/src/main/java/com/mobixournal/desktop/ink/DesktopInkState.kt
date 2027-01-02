package com.mobixournal.desktop.ink
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.InkGeometry

/**
 * The window's **ink**: the two tools' colours, widths and stroke patterns, the palette they share and
 * the three favourites each one picks from.
 *
 * It is a piece of the shell's state rather than a second one: [DesktopShellState] owns it and forwards
 * every member, so `state.ink`, `state.pickColour(…)` and the colour panel read exactly what they read
 * before, while the commands that keep the settings file in step live here
 * (`SourceStructureTest` keeps `DesktopShell.kt` inside its budget).
 *
 * The picked tool is a **lambda**, not a copy: the ink is always the ink of the tool in hand, so a
 * second copy of "the current ink" could only be a copy that disagrees with the tool.
 */
internal class DesktopInkState(
    private val settings: DesktopSettings,
    private val currentTool: () -> DesktopTool,
) {

    /**
     * The two inks the window holds — the pen's and the highlighter's — restored from the settings file.
     */
    private var inks by mutableStateOf(
        DesktopInks(
            pen = DesktopInk(
                colour = settings.inkColour,
                width = settings.inkWidth,
                lineStyle = settings.inkLineStyle,
            ),
            highlighter = DesktopInk(
                colour = settings.highlighterColour,
                width = settings.highlighterWidth,
                lineStyle = settings.highlighterLineStyle,
            ),
        ),
    )

    /** The ink of the picked tool, **as the strips and the settings file hold it** — a slot width. */
    val ink: DesktopInk get() = inks.forTool(currentTool())

    /**
     * The ink the **page** is written with — for the highlighter, [ink] already holds the real tip width
     * in points (`2.83 / 8.50 / 19.84 pt` by default).
     */
    val pageInk: DesktopInk get() = ink

    /**
     * The **pen's** ink, whatever tool is in hand — what a figure, a circuit or a placement writes with.
     * The tablet draws figures in the pencil's colour even while the highlighter is picked, so a marker
     * never turns a rectangle yellow; the highlighter's ink stays its own case.
     */
    val shapeInk: DesktopInk get() = inks.pen

    /** The highlighter's own ink, whatever tool is picked: what *Highlight* on a PDF text selection writes with. */
    val highlightInk: DesktopInk get() = inks.highlighter

    /** Dedicated eraser diameter (pt) and S/M/L slots, shared across partial and whole-stroke modes. */
    var eraserWidth by mutableStateOf(settings.eraserWidth)
        private set
    var eraserWidths by mutableStateOf(settings.eraserWidths)
        private set

    /**
     * The palette's editable custom slot, shared by both tools like the palette itself (a palette is what
     * the user has, not what a tool is). Null while it is empty.
     */
    var paletteCustom by mutableStateOf(settings.paletteCustom)
        private set

    /** What the colour panel is editing, or null while it is closed. */
    var editing by mutableStateOf<ColourEditorTarget?>(null)
        private set

    /** Palette index targeted by [ColourEditorTarget.EDIT_SWATCH], or null otherwise. */
    var editingSwatchIndex by mutableStateOf<Int?>(null)
        private set

    /** The pen palette the colour flyout offers; the factory eight until the settings file says otherwise. */
    var palette by mutableStateOf(settings.paletteColours)
        private set

    /** The highlighter palette; marker-friendly defaults until the settings file says otherwise. */
    var highlighterPalette by mutableStateOf(settings.highlighterPaletteColours)
        private set

    /** The palette matching the picked tool. */
    val activePalette: List<Int>
        get() = if (currentTool() == DesktopTool.HIGHLIGHTER) highlighterPalette else palette

    /** The three favourites of each tool, restored from the settings file. */
    private var favs by mutableStateOf(
        DesktopFavourites(pen = settings.colourFavourites, highlighter = settings.highlighterFavourites),
    )

    /** The terna the picked tool picks from — keys `1`–`3` and `Alt`+digit read this one. */
    val favourites: List<Int> get() = favs.forTool(currentTool())

    /**
     * Read the two inks, the palette and its custom slot back from the settings file.
     *
     * The store is the authority on every choice, so an imported settings backup has to reach **this**
     * copy too: the strips and the page draw from it, and refreshing only the settings surface would leave
     * the window painting in the colours the backup replaced.
     */
    fun reload() {
        inks = DesktopInks(
            pen = DesktopInk(
                colour = settings.inkColour,
                width = settings.inkWidth,
                lineStyle = settings.inkLineStyle,
            ),
            highlighter = DesktopInk(
                colour = settings.highlighterColour,
                width = settings.highlighterWidth,
                lineStyle = settings.highlighterLineStyle,
            ),
        )
        palette = settings.paletteColours
        highlighterPalette = settings.highlighterPaletteColours
        paletteCustom = settings.paletteCustom
        eraserWidth = settings.eraserWidth
        eraserWidths = settings.eraserWidths
        favs = DesktopFavourites(
            pen = settings.colourFavourites,
            highlighter = settings.highlighterFavourites,
        )
        editing = null
    }

    /**
     * Pick the ink colour **of the picked tool**, and remember it: the pen and the highlighter keep their
     * own, so switching to the highlighter never repaints the pencil.
     */
    fun pickColour(colour: Int) = pickColourFor(currentTool(), colour)

    /** Pick [colour] for the highlighter specifically (e.g. from Settings → Colors). */
    fun pickHighlighterColour(colour: Int) = pickColourFor(DesktopTool.HIGHLIGHTER, colour)

    private fun pickColourFor(tool: DesktopTool, colour: Int) {
        inks = inks.withInk(tool, inks.forTool(tool).withColour(colour))
        persistInk(tool)
    }

    /** Pick the picked tool's stroke width (or eraser diameter), and remember it. */
    fun pickWidth(width: Float) {
        val tool = currentTool()
        if (tool == DesktopTool.ERASER || tool == DesktopTool.ERASER_WHOLE) {
            pickEraserWidth(width)
            return
        }
        val updated = if (tool == DesktopTool.HIGHLIGHTER) {
            inks.forTool(tool).withHighlighterWidth(width)
        } else {
            inks.forTool(tool).withWidth(width)
        }
        inks = inks.withInk(tool, updated)
        persistInk(tool)
    }

    /** Set the dedicated eraser diameter (pt) without touching pen or highlighter widths. */
    fun pickEraserWidth(width: Float) {
        val clamped = PenPalette.clampEraserWidth(width)
        eraserWidth = clamped
        settings.eraserWidth = clamped
    }

    /** Redefine one of the three eraser diameter slots (pt), updating [eraserWidth] if active. */
    fun redefineEraserWidthSlot(index: Int, widthPt: Float) {
        if (index !in eraserWidths.indices) return
        val old = eraserWidths[index]
        val clamped = PenPalette.clampEraserWidth(widthPt)
        val updated = eraserWidths.toMutableList().also { it[index] = clamped }
        eraserWidths = updated
        settings.eraserWidths = updated
        if (kotlin.math.abs(eraserWidth - old) < 0.05f) pickEraserWidth(clamped)
    }

    /** Pick the picked tool's stroke pattern (solid, dashed, dash-dot, dotted), and remember it. */
    fun pickLineStyle(style: LineStyle) {
        val tool = currentTool()
        inks = inks.withInk(tool, inks.forTool(tool).withLineStyle(style))
        persistInk(tool)
    }

    /** Write [tool]'s ink to the settings file — the other tool's entry is not touched. */
    private fun persistInk(tool: DesktopTool) {
        val value = inks.forTool(tool)
        if (tool == DesktopTool.HIGHLIGHTER) {
            settings.highlighterColour = value.colour
            settings.highlighterWidth = value.width
            settings.highlighterLineStyle = value.lineStyle
        } else {
            settings.inkColour = value.colour
            settings.inkWidth = value.width
            settings.inkLineStyle = value.lineStyle
        }
    }

    /** Pick favourite [index] — what keys `1`–`3` do. */
    fun pickFavourite(index: Int) {
        favourites.getOrNull(index)?.let(::pickColour)
    }

    /** Make the colour in use favourite [index] **of the picked tool** — what `Alt`+digit does. */
    fun setFavourite(index: Int) {
        val tool = currentTool()
        val current = favs.forTool(tool)
        if (index !in current.indices) return
        favs = favs.withFavourites(tool, current.toMutableList().also { it[index] = ink.colour })
        if (tool == DesktopTool.HIGHLIGHTER) settings.highlighterFavourites = favs.highlighter
        else settings.colourFavourites = favs.pen
    }

    /**
     * Step the width one slot up ([direction] `+1`, `]`) or down (`-1`, `[`), stopping at the ends
     * rather than wrapping: a thin pen must not jump to the thickest one.
     */
    fun stepWidth(direction: Int) {
        val tool = currentTool()
        when {
            tool == DesktopTool.ERASER || tool == DesktopTool.ERASER_WHOLE -> {
                val slot = PenPalette.eraserWidthSlot(eraserWidth, eraserWidths) + direction
                pickEraserWidth(eraserWidths[slot.coerceIn(0, eraserWidths.lastIndex)])
            }
            tool == DesktopTool.HIGHLIGHTER -> {
                val widths = PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS
                val slot = PenPalette.highlighterWidthSlot(ink.width) + direction
                pickWidth(widths[slot.coerceIn(0, widths.lastIndex)])
            }
            else -> {
                val widths = PenPalette.DEFAULT_WIDTHS
                val slot = PenPalette.widthSlot(ink.width) + direction
                pickWidth(widths[slot.coerceIn(0, widths.lastIndex)])
            }
        }
    }

    /** Open the panel on the custom slot (`CUSTOM`) or on a colour to append (`NEW`). */
    fun editColour(target: ColourEditorTarget) {
        if (target != ColourEditorTarget.EDIT_SWATCH) editingSwatchIndex = null
        editing = target
    }

    /** Open the unified picker to edit or remove an existing swatch at [index]. */
    fun editPaletteSwatch(index: Int) {
        if (index !in activePalette.indices) return
        editingSwatchIndex = index
        editing = ColourEditorTarget.EDIT_SWATCH
    }

    /** Close the panel without committing anything. */
    fun cancelColourEdit() {
        editing = null
        editingSwatchIndex = null
    }

    /** Remove the swatch currently being edited (refused when only one swatch remains). */
    fun removeEditingSwatch() {
        val index = editingSwatchIndex ?: return
        removePaletteColour(index, isHighlighter = currentTool() == DesktopTool.HIGHLIGHTER)
        editing = null
        editingSwatchIndex = null
    }

    /**
     * Commit what the panel handed back: custom slot for [ColourEditorTarget.CUSTOM], optional append
     * for [ColourEditorTarget.NEW], or in-place swatch update for [ColourEditorTarget.EDIT_SWATCH].
     */
    fun commitColour(colour: Int, saveToPalette: Boolean = true) {
        val isHighlighter = currentTool() == DesktopTool.HIGHLIGHTER
        when (editing) {
            ColourEditorTarget.CUSTOM -> {
                paletteCustom = colour
                settings.paletteCustom = colour
                pickColour(colour)
            }
            ColourEditorTarget.NEW -> {
                if (saveToPalette) addPaletteColour(colour, isHighlighter = isHighlighter)
                pickColour(colour)
            }
            ColourEditorTarget.EDIT_SWATCH -> {
                editingSwatchIndex?.let { definePaletteColour(it, colour, isHighlighter = isHighlighter) }
                pickColour(colour)
            }
            null -> return
        }
        editing = null
        editingSwatchIndex = null
    }

    private fun updatePalette(isHighlighter: Boolean, transform: (List<Int>) -> List<Int>) {
        if (isHighlighter) {
            highlighterPalette = transform(highlighterPalette)
            settings.highlighterPaletteColours = highlighterPalette
        } else {
            palette = transform(palette)
            settings.paletteColours = palette
        }
    }

    /**
     * Redefine palette entry [index]: the swatch keeps its **place**, the colour changes, the entry stays
     * opaque and the list stays distinct — the tablet's own rule for its Colors page ([PenPalette]).
     */
    fun definePaletteColour(index: Int, colour: Int, isHighlighter: Boolean = false) {
        updatePalette(isHighlighter) { list ->
            if (index !in list.indices) list
            else list.toMutableList().also { it[index] = PenPalette.opaque(colour) }.distinct()
        }
    }

    /** Append [colour] — opaque, de-duplicated and capped at [PenPalette.MAX_COLORS]. */
    fun addPaletteColour(colour: Int, isHighlighter: Boolean = false) {
        updatePalette(isHighlighter) { list -> PenPalette.add(list, colour) }
    }

    /**
     * Remove entry [index], refusing the **last** one: a picker with nothing in it cannot pick, which is
     * why the tablet dims its own delete button at a single swatch.
     */
    fun removePaletteColour(index: Int, isHighlighter: Boolean = false) {
        updatePalette(isHighlighter) { list ->
            if (list.size <= 1 || index !in list.indices) list
            else list.filterIndexed { at, _ -> at != index }
        }
    }

    /**
     * Move palette entry [from] to [to] — the Colors page's **drag**, which lands several places away
     * in one gesture.
     */
    fun movePaletteColour(from: Int, to: Int, isHighlighter: Boolean = false) {
        updatePalette(isHighlighter) { list ->
            if (from !in list.indices || to !in list.indices || from == to) list
            else list.toMutableList().also { it.add(to, it.removeAt(from)) }
        }
    }

    /** Restore the factory palette for pen or highlighter. */
    fun resetPalette(isHighlighter: Boolean = false) {
        updatePalette(isHighlighter) {
            if (isHighlighter) PenPalette.HIGHLIGHTER_COLORS else PenPalette.COLORS
        }
    }
}
