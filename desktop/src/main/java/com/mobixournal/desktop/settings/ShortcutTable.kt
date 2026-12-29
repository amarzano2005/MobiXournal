package com.mobixournal.desktop.settings
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.shellCommand
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.TOGGLE_COMMANDS
import com.mobixournal.desktop.tools.toggledTool
import com.mobixournal.desktop.sheet.circuitKindLabel
import com.mobixournal.render.CircuitFamily
import com.mobixournal.render.ShapeKind

import androidx.compose.ui.input.key.Key
import com.mobixournal.design.ShortcutKeys

/**
 * One row of the window's key table: a command, and the key it ships with.
 *
 * [tool] and [command] are the two kinds of thing a key can reach — a slot of the strips, or a shell
 * command — and exactly one of them is set, so a row can never be both and the resolution below has no
 * ambiguity to resolve.
 */
data class ShortcutEntry(
    val id: String,
    val label: String,
    val defaultKey: String,
    val tool: DesktopTool? = null,
    val command: ShellCommand? = null,
    /**
     * The **specific circuit part** the row arms, when it is one — *Resistor*, *LED*, *XOR gate* …
     *
     * A part's row carries its family's slot as [tool] and the part as [kind], so its key answers *both*
     * questions a press has to answer: which slot is in hand, and which of its parts it will place.
     * [tool] and [command] stay the exclusive pair they were; [kind] only refines a tool row.
     */
    val kind: ShapeKind? = null,
)

/**
 * **The window's key table**, as data: what ships, what the file changed, and which key reaches what.
 *
 * It exists because the table used to be code — `shellCommand`'s `when` and `DesktopTool.shortcut`'s
 * strings — and a table written as code cannot be remapped. The defaults are the same bindings as before
 * (`docs/ui-modernization.md` §3), so a window that has never touched the section behaves identically;
 * what changes is that the lookup now reads a map, and the map is what the Shortcuts section writes.
 *
 * The format, the conflict rule and the reset live in [ShortcutKeys] (in `mobix-core`), which the phone
 * reads too, so a stored table means the same thing in both shells.
 */
internal object ShortcutTable {

    /** The commands a key can run, in the order the Settings section lists them. */
    val entries: List<ShortcutEntry> = tools() + components() + commands()

    private fun tools(): List<ShortcutEntry> = DesktopTool.entries.map { tool ->
        ShortcutEntry(id = tool.name, label = tool.label, defaultKey = tool.shortcut, tool = tool)
    }

    /**
     * The rows the Shortcuts page lists **first**, under *Toggle*: one key that picks a tool and, on the
     * second press, puts back the tool that was in hand ([toggledTool]).
     */
    val toggleEntries: List<ShortcutEntry> get() = entries.filter { it.command in TOGGLE_COMMANDS }

    /**
     * **One row per specific circuit component** — the tablet's per-tool table, as a window table: *Resistor*,
     * *LED*, *XOR gate* … A part's row carries its family's slot as [ShortcutEntry.tool] and the part as
     * [ShortcutEntry.kind], so its key picks the slot **and** arms the part, the palette stop a reader would
     * otherwise make by hand. Every one of them ships **unbound** ([ShortcutKeys.UNBOUND]), which is how the
     * tablet's own fields start: two dozen invented chords would collide with the keys this table already uses.
     */
    private fun components(): List<ShortcutEntry> = CircuitFamily.entries.flatMap { family ->
        val slot = slotOf(family)
        family.members.map { kind ->
            ShortcutEntry(
                id = "${family.name}_${kind.name}",
                label = circuitKindLabel(kind),
                defaultKey = ShortcutKeys.UNBOUND,
                tool = slot,
                kind = kind,
            )
        }
    }

    /** The strip slot that places [family]'s parts — the three family buttons of the STEM dock. */
    private fun slotOf(family: CircuitFamily): DesktopTool = when (family) {
        CircuitFamily.PASSIVE -> DesktopTool.CIRCUIT
        CircuitFamily.ACTIVE -> DesktopTool.CIRCUIT_ACTIVE
        CircuitFamily.LOGIC -> DesktopTool.CIRCUIT_LOGIC
    }

    private fun commands(): List<ShortcutEntry> = listOf(
        // The toggles lead the list: they are the switches a stylus button presses, so the page shows them
        // before the long table of keys.
        entry(ShellCommand.TOGGLE_ERASER, "Toggle eraser", "Alt+E"),
        entry(ShellCommand.TOGGLE_HAND, "Toggle hand", "Alt+H"),
        entry(ShellCommand.TOGGLE_SELECTION, "Toggle selection", "Alt+S"),
        entry(ShellCommand.NEW, "New notebook", "Ctrl+N"),
        entry(ShellCommand.OPEN, "Open document", "Ctrl+O"),
        entry(ShellCommand.FIND, "Search document", "Ctrl+F"),
        entry(ShellCommand.SAVE, "Save", "Ctrl+S"),
        entry(ShellCommand.SAVE_AS, "Save as", "Ctrl+Shift+S"),
        entry(ShellCommand.EXPORT_PDF, "Export PDF", "Ctrl+E"),
        entry(ShellCommand.CLOSE_TAB, "Close tab", "Ctrl+W"),
        entry(ShellCommand.NEXT_TAB, "Next tab", "Ctrl+Tab"),
        entry(ShellCommand.PREVIOUS_TAB, "Previous tab", "Ctrl+Shift+Tab"),
        entry(ShellCommand.UNDO, "Undo", "Ctrl+Z"),
        entry(ShellCommand.REDO, "Redo", "Ctrl+Shift+Z"),
        entry(ShellCommand.CUT_SELECTION, "Cut", "Ctrl+X"),
        entry(ShellCommand.COPY_SELECTION, "Copy", "Ctrl+C"),
        entry(ShellCommand.PASTE_CLIPBOARD, "Paste", "Ctrl+V"),
        entry(ShellCommand.DUPLICATE_SELECTION, "Duplicate", "Ctrl+D"),
        entry(ShellCommand.DELETE_SELECTION, "Delete selection", "Delete"),
        entry(ShellCommand.TOGGLE_SIDEBAR, "Show pages", "F12"),
        entry(ShellCommand.OPEN_SETTINGS, "Settings", "Ctrl+,"),
        entry(ShellCommand.TOGGLE_FULLSCREEN, "Full screen", "F11"),
        entry(ShellCommand.TOGGLE_FOCUS_MODE, "Focus mode", "Ctrl+Shift+F"),
        entry(ShellCommand.TOGGLE_SPLIT_VIEW, "Split view", "Ctrl+\\"),
        entry(ShellCommand.MIRROR_TAB_IN_SPLIT, "Mirror active tab in split", "Ctrl+Shift+\\"),
        entry(ShellCommand.SWITCH_SPLIT_PANE, "Switch active split pane", "F6"),
        entry(ShellCommand.START_PAN, "Pan with pointer", "Space"),
        // The ring at the pen — the door a mouse has, since the tertiary button already pans.
        entry(ShellCommand.RADIAL_HUD, "Ring at the pen", "Alt+B"),
        entry(ShellCommand.EYEDROPPER, "Pick color from page", "I"),
        entry(ShellCommand.NEXT_PAGE, "Next page", "PageDown"),
        entry(ShellCommand.PREVIOUS_PAGE, "Previous page", "PageUp"),
        entry(ShellCommand.ZOOM_IN, "Zoom in", "Ctrl+="),
        entry(ShellCommand.ZOOM_OUT, "Zoom out", "Ctrl+-"),
        entry(ShellCommand.FIT_PAGE, "Fit page", "Ctrl+0"),
        entry(ShellCommand.FIT_WIDTH, "Fit width (100%)", "Ctrl+1"),
        entry(ShellCommand.DISMISS_FAILURE, "Dismiss notice", "Esc"),
    )

    private fun entry(command: ShellCommand, label: String, key: String) =
        ShortcutEntry(id = command.name, label = label, defaultKey = key, command = command)

    /** The factory table, as the file stores it. */
    fun defaults(): Map<String, String> = entries.associate { it.id to it.defaultKey }

    /** The ids this build knows, for the decoder's filter. */
    fun ids(): List<String> = entries.map { it.id }

    /** [stored] laid over the defaults — the table the window actually reads. */
    fun merged(stored: Map<String, String>): Map<String, String> =
        ShortcutKeys.merge(defaults(), stored)

    /** The key [id] answers to in [table], or "" when it has none. */
    fun key(table: Map<String, String>, id: String): String = table[id] ?: ""

    /** The tool [name] reaches in [table], or null when no tool is bound to it. */
    fun tool(table: Map<String, String>, name: String): DesktopTool? =
        entries.firstOrNull { it.tool != null && key(table, it.id).equals(name, ignoreCase = true) }?.tool

    /** The command [name] reaches in [table], or null when no command is bound to it. */
    fun command(table: Map<String, String>, name: String): ShellCommand? =
        entries.firstOrNull { it.command != null && key(table, it.id).equals(name, ignoreCase = true) }?.command

    /** The row an id names, or null for an id a newer build wrote. */
    fun entry(id: String): ShortcutEntry? = entries.firstOrNull { it.id == id }

    /** The specific part a key arms in [table], or null when the key is not a component's own row. */
    fun component(table: Map<String, String>, name: String): ShapeKind? =
        entries.firstOrNull { it.kind != null && key(table, it.id).equals(name, ignoreCase = true) }?.kind

    /**
     * The **canonical name** of a key press — `"Ctrl+Shift+S"`, `"PageDown"`, `"Space"` — or null for a key
     * this table does not name.
     *
     * This is the one place a Compose key becomes text, which is what makes the table a map of strings: the
     * pills print these names, the file stores them, and a press is compared as the same string.
     */
    fun name(key: Key, ctrl: Boolean = false, shift: Boolean = false, alt: Boolean = false): String? {
        val base = names[key] ?: return null
        val modifiers = buildString {
            if (ctrl) append("Ctrl+")
            if (alt) append("Alt+")
            if (shift) append("Shift+")
        }
        return modifiers + base
    }

    /**
     * The key a name stands for — the inverse of [name] for a bare key (`"B"`, `"PageDown"`).
     *
     * What a caller holding a printed shortcut needs in order to press it, which is how a strip's pill and
     * the keyboard are checked against one another.
     */
    fun keyFor(name: String): Key? = names.entries.firstOrNull { it.value == name }?.key

    /** The keys the table (and the window's leftovers) name, by the text a row shows. */
    private val names: Map<Key, String> = buildMap {
        val letters = mapOf(
            Key.A to "A", Key.B to "B", Key.C to "C", Key.D to "D", Key.E to "E", Key.F to "F",
            Key.G to "G", Key.H to "H", Key.I to "I", Key.J to "J", Key.K to "K", Key.L to "L",
            Key.M to "M", Key.N to "N", Key.O to "O", Key.P to "P", Key.Q to "Q", Key.R to "R",
            Key.S to "S", Key.T to "T", Key.U to "U", Key.V to "V", Key.W to "W", Key.X to "X",
            Key.Y to "Y", Key.Z to "Z",
        )
        putAll(letters)
        put(Key.Comma, ",")
        put(Key.Period, ".")
        put(Key.Slash, "/")
        put(Key.Semicolon, ";")
        put(Key.Apostrophe, "'")
        put(Key.Grave, "`")
        put(Key.Backslash, "\\")
        put(Key.Tab, "Tab")
        put(Key.F1, "F1")
        put(Key.F2, "F2")
        put(Key.F3, "F3")
        put(Key.F4, "F4")
        put(Key.F5, "F5")
        put(Key.F6, "F6")
        put(Key.F7, "F7")
        put(Key.F8, "F8")
        put(Key.F9, "F9")
        put(Key.F10, "F10")
        put(Key.F11, "F11")
        put(Key.F12, "F12")
        put(Key.Delete, "Delete")
        put(Key.Backspace, "Backspace")
        put(Key.Insert, "Insert")
        put(Key.MoveHome, "Home")
        put(Key.MoveEnd, "End")
        put(Key.Spacebar, "Space")
        put(Key.Escape, "Esc")
        put(Key.PageUp, "PageUp")
        put(Key.PageDown, "PageDown")
        put(Key.DirectionUp, "Up")
        put(Key.DirectionDown, "Down")
        put(Key.DirectionLeft, "Left")
        put(Key.DirectionRight, "Right")
        put(Key.Zero, "0")
        put(Key.One, "1")
        put(Key.Two, "2")
        put(Key.Three, "3")
        put(Key.Four, "4")
        put(Key.Five, "5")
        put(Key.Six, "6")
        put(Key.Seven, "7")
        put(Key.Eight, "8")
        put(Key.Nine, "9")
        put(Key.Equals, "=")
        put(Key.Minus, "-")
        put(Key.Plus, "+")
        put(Key.RightBracket, "]")
        put(Key.LeftBracket, "[")
        put(Key.NumPadAdd, "Num+")
        put(Key.NumPadSubtract, "Num-")
        put(Key.NumPad0, "Num0")
    }
}
