package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.shell.toolForKey

/**
 * The drawing tools of `docs/ui-modernization.md` §3, in the one order every strip shows them.
 *
 * The order is the doc's own — core inking first, then geometry, then STEM — and it lives in the enum
 * rather than in each strip, so the rail and the ribbon cannot end up offering the same tools in a
 * different order. [shortcut] is the accelerator the shortcuts table assigns and the one the hover pill
 * prints; [ToolStrips] draws [label] beside it.
 *
 * Plain Kotlin, no Compose types: what a tool *is* must be answerable in a JVM test with no window,
 * which is also why the key handling ([toolForKey]) derives from these strings instead of holding a
 * second table.
 */
enum class DesktopTool(val label: String, val shortcut: String) {
    PEN("Pen", "B"),
    HIGHLIGHTER("Highlighter", "H"),
    // The tablet's view-only pan mode, as a slot: a primary drag moves the page instead of drawing on it,
    // and every tool keeps its own state while the hand is picked.
    HAND("Hand", "G"),
    ERASER("Eraser", "E"),
    // The eraser's second member (`docs/drawing-tools.md`): a touched stroke goes whole, where the
    // partial eraser cuts the disc's path out of it.
    ERASER_WHOLE("Eraser (whole)", "Shift+E"),
    VERTICAL_SPACE("Vertical space", "Shift+V"),
    LASSO("Lasso", "V"),
    MARQUEE("Marquee", "S"),
    // The tablet's **drawing guides**, one slot with two members (`docs/drawing-tools.md`): a setsquare to
    // rule along and a compass to sweep. A guide is not ink — it is a stateless instrument the page's
    // strokes are pulled onto — so picking one **places** it and the pose then lives on the tab.
    SETSQUARE("Setsquare", "Q"),
    COMPASS("Compass", "Shift+Q"),
    // The tablet's **Select text (PDF)** tool, and the window's: it selects a PDF page's text layer and
    // copies it, and it lays no ink — a selection drag must never be taken by the pen's packets.
    PDF_TEXT_SELECT("Select text (PDF)", "Shift+S"),
    TEXT("Text", "X"),
    // The tablet's **Play object**: a tap on the page seeks to the stroke under it (its own point's
    // time), and plays from there. A tap is not ink, so the pen's packets stand aside for it.
    AUDIO("Audio tap", "Y"),
    // The tablet's Text group carries both halves of typing on the page: prose and a formula. Here they
    // share the slot too, so the window has the tablet's two members rather than a second strip entry.
    MATH("Formula", "Shift+T"),
    LINE("Line", "L"),
    SPLINE("Spline", "Shift+L"),
    ARROW("Arrow", "A"),
    DOUBLE_ARROW("Double arrow", "Shift+A"),
    DIMENSION("Dimension arrow", "Alt+A"),
    RECTANGLE("Rectangle", "R"),
    ELLIPSE("Ellipse", "C"),
    // The tablet's STEM figures, so the strip offers the same set on both shells — one group slot, whose
    // picker lists them as the tablet's figure submenu does. A triangle and a trapezoid carry a variant
    // of their own (Settings ▸ Figures); a square is not here, because the rectangle draws one and the
    // tablet dropped its button for the same reason.
    TRIANGLE("Triangle", "Alt+R"),
    TRAPEZOID("Trapezoid", "Alt+Z"),
    POLYGON("Polygon", "P"),
    PLOT("Plot", "M"),
    AXES("Axes", "Shift+X"),
    TABLE("Table", "T"),
    // The tablet's **three** circuit palettes (`CircuitFamily`), one slot each: the passive parts, the
    // active ones and the gates. One merged "Circuit" slot would hide which family a part belongs to,
    // which is how the tablet's own secondary toolbar draws it.
    CIRCUIT("Passive circuits", "K"),
    CIRCUIT_ACTIVE("Active circuits", "Shift+K"),
    CIRCUIT_LOGIC("Logic gates", "Alt+K"),
}

/**
 * The picked tool, as a **value**: picking one hands back the next selection instead of mutating this
 * one, so the shell can hold it in Compose snapshot state and a test can compare two selections
 * without watching for a change notification.
 *
 * Nothing here draws yet — the strips only set a selection. What the pen does with it arrives with the
 * desktop editing phase (`desktop-editing-undo-and-save`).
 */
data class ToolSelection(val current: DesktopTool = DesktopTool.PEN) {

    /** The selection with [tool] picked; the same object when it already is. */
    fun select(tool: DesktopTool): ToolSelection = if (tool == current) this else copy(current = tool)
}

/** The tool a shortcut names (`"M"`, `"Shift+X"`), or null when no tool claims it. */
fun toolForShortcut(shortcut: String): DesktopTool? =
    DesktopTool.entries.firstOrNull { it.shortcut.equals(shortcut.trim(), ignoreCase = true) }

/**
 * The tool a settings file names — its [DesktopTool.name] — or [fallback] when the name is absent or was
 * written by a build that no longer has that tool.
 */
internal fun toolNamed(name: String?, fallback: DesktopTool): DesktopTool {
    val trimmed = name?.trim()
    // `Select text (PDF)` left the strips: reading a PDF's words is a gesture now, and the window's read-only
    // migration is to the **ordinary Select** — the marquee the reader would have used anyway — rather than to
    // a tool no menu offers. The enum keeps its name so nothing else about the stored file has to change.
    if (trimmed == RETIRED_PDF_TEXT_SELECT || trimmed == RETIRED_BG_SELECT) return DesktopTool.MARQUEE
    return DesktopTool.entries.firstOrNull { it.name == trimmed } ?: fallback
}

/** The retired tool's storage name: stable, because a settings file written by an older build carries it. */
internal const val RETIRED_PDF_TEXT_SELECT: String = "PDF_TEXT_SELECT"

/** Retired background-flatten tool storage name, migrated to [DesktopTool.MARQUEE]. */
internal const val RETIRED_BG_SELECT: String = "BG_SELECT"

/** Hover tooltip text for a tool; keeps [DesktopTool.label] short while clarifying Hand's dual role. */
internal fun DesktopTool.tooltipLabel(): String =
    if (this == DesktopTool.HAND) "Hand — pan & select PDF text" else label
