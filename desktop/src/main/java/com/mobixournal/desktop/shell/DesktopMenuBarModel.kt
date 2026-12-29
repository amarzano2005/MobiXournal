package com.mobixournal.desktop.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.SettingsGlyph
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.CompactionOffer

/**
 * Top-level entries of the classic desktop menu bar.
 *
 * `Alt+E` (`TOGGLE_ERASER`) and `Alt+H` (`TOGGLE_HAND`) are already owned by `ShortcutTable.kt`,
 * so [directAltKey] is null for [EDIT] and [HELP]. Pressing `F10` or tapping `Alt` alone arms
 * the menu bar, where bare `F / E / V / P / H` open any menu without colliding with tool keys.
 */
enum class DesktopMenuId(
    val label: String,
    val mnemonic: Char,
    val mnemonicKey: Key,
    val directAltKey: Key?,
) {
    FILE("File", 'F', Key.F, Key.F),
    EDIT("Edit", 'E', Key.E, null),
    VIEW("View", 'V', Key.V, Key.V),
    PAGE("Page", 'P', Key.P, Key.P),
    TOOLS("Tools", 'T', Key.T, Key.T),
    HELP("Help", 'H', Key.H, null),
    ;

    companion object {
        fun forMnemonic(key: Key): DesktopMenuId? = entries.firstOrNull { it.mnemonicKey == key }
        fun forDirectAlt(key: Key): DesktopMenuId? = entries.firstOrNull { it.directAltKey == key }
    }
}

/** One entry in a menu bar dropdown: a command row or a horizontal hairline rule. */
sealed interface MenuBarEntry {
    data class Item(
        val id: String,
        val label: String,
        val glyph: ChromeGlyph? = null,
        val settingsGlyph: SettingsGlyph? = null,
        val iconTone: Color? = null,
        val shortcut: String? = null,
        val enabled: Boolean = true,
        val onClick: () -> Unit = {},
    ) : MenuBarEntry

    data object Divider : MenuBarEntry
}

/** Live callbacks and availability flags used to populate the five classic menus. */
internal data class DesktopMenuBarActions(
    val hasTab: Boolean = false,
    val canSave: Boolean = false,
    val canExport: Boolean = false,
    val compactAssetsOffer: CompactionOffer? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val canCutCopy: Boolean = false,
    val canPaste: Boolean = false,
    val canDuplicate: Boolean = false,
    val canDelete: Boolean = false,
    val sidebarVisible: Boolean = false,
    val fullScreen: Boolean = false,
    val focusMode: Boolean = false,
    val splitView: Boolean = false,
    val pages: PageMenuActions = PageMenuActions(),
    val onNew: () -> Unit = {},
    val onOpen: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onSaveAs: () -> Unit = {},
    val onImportPdf: () -> Unit = {},
    val onExportPdf: () -> Unit = {},
    val onExportAs: () -> Unit = {},
    val onCompactAssets: () -> Unit = {},
    val onCloseTab: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onExit: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onCut: () -> Unit = {},
    val onCopy: () -> Unit = {},
    val onPaste: () -> Unit = {},
    val onDuplicate: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onSearch: () -> Unit = {},
    val onToggleSidebar: () -> Unit = {},
    val onZoomIn: () -> Unit = {},
    val onZoomOut: () -> Unit = {},
    val onFitPage: () -> Unit = {},
    val onFitWidth: () -> Unit = {},
    val onToggleFullScreen: () -> Unit = {},
    val onToggleFocusMode: () -> Unit = {},
    val onToggleSplitView: () -> Unit = {},
    val onMirrorTabInSplit: () -> Unit = {},
    val onSwapSplitPanes: () -> Unit = {},
    val onSwitchSplitPane: () -> Unit = {},
    val onShortcuts: () -> Unit = {},
    val onPenParameters: () -> Unit = {},
    val onReconnectTablet: () -> Unit = {},
    val onSelectTool: (DesktopTool) -> Unit = {},
    val onCheckUpdates: () -> Unit = {},
    val onAbout: () -> Unit = {},
)

/** Build the ordered entries for [id] from live shell state and callbacks. */
internal fun buildMenuItems(
    id: DesktopMenuId,
    actions: DesktopMenuBarActions,
    documentRed: Color? = null,
): List<MenuBarEntry> = when (id) {
    DesktopMenuId.FILE -> buildList {
        add(MenuBarEntry.Item("new", "New", ChromeGlyph.NEW, shortcut = "Ctrl+N", onClick = actions.onNew))
        add(MenuBarEntry.Item("open", "Open\u2026", ChromeGlyph.OPEN, shortcut = "Ctrl+O", onClick = actions.onOpen))
        add(MenuBarEntry.Item("save", "Save", ChromeGlyph.SAVE, shortcut = "Ctrl+S", enabled = actions.canSave, onClick = actions.onSave))
        add(MenuBarEntry.Item("save_as", "Save As\u2026", ChromeGlyph.SAVE_AS, shortcut = "Ctrl+Shift+S", enabled = actions.canExport, onClick = actions.onSaveAs))
        add(MenuBarEntry.Divider)
        add(MenuBarEntry.Item("import_pdf", "Import PDF\u2026", ChromeGlyph.PDF, iconTone = documentRed, onClick = actions.onImportPdf))
        add(MenuBarEntry.Item("export_pdf", "Export PDF\u2026", ChromeGlyph.PDF, iconTone = documentRed, shortcut = "Ctrl+E", enabled = actions.canExport, onClick = actions.onExportPdf))
        add(MenuBarEntry.Item("export_as", "Export As\u2026", ChromeGlyph.EXPORT, enabled = actions.canExport, onClick = actions.onExportAs))
        actions.compactAssetsOffer?.let { offer ->
            add(
                MenuBarEntry.Item(
                    id = "compact_assets",
                    label = CompactionAvailability.menuLabel(offer.bytesToReclaim),
                    settingsGlyph = SettingsGlyph.STORAGE,
                    enabled = true,
                    onClick = actions.onCompactAssets,
                ),
            )
        }
        add(MenuBarEntry.Divider)
        add(MenuBarEntry.Item("close_tab", "Close tab", ChromeGlyph.CLOSE, shortcut = "Ctrl+W", enabled = actions.hasTab, onClick = actions.onCloseTab))
        add(MenuBarEntry.Item("settings", "Settings", ChromeGlyph.SETTINGS, shortcut = "Ctrl+,", onClick = actions.onSettings))
        add(MenuBarEntry.Divider)
        add(MenuBarEntry.Item("exit", "Exit", onClick = actions.onExit))
    }
    DesktopMenuId.EDIT -> listOf(
        MenuBarEntry.Item("undo", "Undo", ChromeGlyph.UNDO, shortcut = "Ctrl+Z", enabled = actions.canUndo, onClick = actions.onUndo),
        MenuBarEntry.Item("redo", "Redo", ChromeGlyph.REDO, shortcut = "Ctrl+Shift+Z", enabled = actions.canRedo, onClick = actions.onRedo),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("cut", "Cut", ChromeGlyph.CUT, shortcut = "Ctrl+X", enabled = actions.canCutCopy, onClick = actions.onCut),
        MenuBarEntry.Item("copy", "Copy", ChromeGlyph.COPY, shortcut = "Ctrl+C", enabled = actions.canCutCopy, onClick = actions.onCopy),
        MenuBarEntry.Item("paste", "Paste", ChromeGlyph.PASTE, shortcut = "Ctrl+V", enabled = actions.canPaste, onClick = actions.onPaste),
        MenuBarEntry.Item("duplicate", "Duplicate", ChromeGlyph.DUPLICATE, shortcut = "Ctrl+D", enabled = actions.canDuplicate, onClick = actions.onDuplicate),
        MenuBarEntry.Item("delete", "Delete", ChromeGlyph.DELETE, shortcut = "Delete", enabled = actions.canDelete, onClick = actions.onDelete),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("search", "Search\u2026", ChromeGlyph.SEARCH, shortcut = "Ctrl+F", enabled = actions.hasTab, onClick = actions.onSearch),
    )
    DesktopMenuId.VIEW -> listOf(
        MenuBarEntry.Item(
            "sidebar",
            if (actions.sidebarVisible) "Hide sidebar" else "Show sidebar",
            ChromeGlyph.DESCRIPTION,
            shortcut = "F12",
            onClick = actions.onToggleSidebar,
        ),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("zoom_in", "Zoom in", shortcut = "Ctrl+=", enabled = actions.hasTab, onClick = actions.onZoomIn),
        MenuBarEntry.Item("zoom_out", "Zoom out", shortcut = "Ctrl+-", enabled = actions.hasTab, onClick = actions.onZoomOut),
        MenuBarEntry.Item("fit_page", "Fit page", shortcut = "Ctrl+0", enabled = actions.hasTab, onClick = actions.onFitPage),
        MenuBarEntry.Item("fit_width", "Fit width (100%)", shortcut = "Ctrl+1", enabled = actions.hasTab, onClick = actions.onFitWidth),
        MenuBarEntry.Divider,
        MenuBarEntry.Item(
            "split_view",
            if (actions.splitView) "Close split view" else "Split view",
            shortcut = "Ctrl+\\",
            enabled = actions.hasTab || actions.splitView,
            onClick = actions.onToggleSplitView,
        ),
        MenuBarEntry.Item(
            "mirror_split",
            "Mirror active tab in split",
            shortcut = "Ctrl+Shift+\\",
            enabled = actions.hasTab,
            onClick = actions.onMirrorTabInSplit,
        ),
        *(if (actions.splitView) arrayOf(
            MenuBarEntry.Item("swap_panes", "Swap split panes", onClick = actions.onSwapSplitPanes),
            MenuBarEntry.Item("switch_pane", "Switch active pane", shortcut = "F6", onClick = actions.onSwitchSplitPane),
        ) else emptyArray()),
        MenuBarEntry.Divider,
        MenuBarEntry.Item(
            "fullscreen",
            if (actions.fullScreen) "Exit full screen" else "Full screen",
            shortcut = "F11",
            onClick = actions.onToggleFullScreen,
        ),
        MenuBarEntry.Item(
            "focus_mode",
            if (actions.focusMode) "Exit focus mode" else "Focus mode",
            shortcut = "Ctrl+Shift+F",
            onClick = actions.onToggleFocusMode,
        ),
    )
    DesktopMenuId.PAGE -> {
        val p = actions.pages
        listOf(
            MenuBarEntry.Item("prev_page", "Previous page", ChromeGlyph.CHEVRON_UP, shortcut = "PageUp", enabled = p.canStep && p.page > 0, onClick = p.previousPage),
            MenuBarEntry.Item("next_page", "Next page", ChromeGlyph.CHEVRON_DOWN, shortcut = "PageDown", enabled = p.canStep && p.page < p.pageCount - 1, onClick = p.nextPage),
            MenuBarEntry.Divider,
            MenuBarEntry.Item("add_page", "Add page", ChromeGlyph.ADD, enabled = p.canManage, onClick = p.addPage),
            MenuBarEntry.Item("remove_page", "Remove page", ChromeGlyph.MINUS, enabled = p.canRemove, onClick = p.removePage),
            MenuBarEntry.Item("move_up", "Move page up", ChromeGlyph.CHEVRON_UP, enabled = p.canMoveUp, onClick = p.movePageUp),
            MenuBarEntry.Item("move_down", "Move page down", ChromeGlyph.CHEVRON_DOWN, enabled = p.canMoveDown, onClick = p.movePageDown),
            MenuBarEntry.Divider,
            MenuBarEntry.Item("page_setup", "Page setup\u2026", ChromeGlyph.PAGE_FORMAT, enabled = p.canManage, onClick = p.format),
            MenuBarEntry.Item("manage_pages", "Manage pages\u2026", ChromeGlyph.SWAP_VERT, enabled = p.canManage && p.pageCount > 1, onClick = p.managePages),
        )
    }
    DesktopMenuId.TOOLS -> listOf(
        MenuBarEntry.Item("tool_pen", "Pen", shortcut = "B", onClick = { actions.onSelectTool(DesktopTool.PEN) }),
        MenuBarEntry.Item("tool_highlighter", "Highlighter", shortcut = "H", onClick = { actions.onSelectTool(DesktopTool.HIGHLIGHTER) }),
        MenuBarEntry.Item("tool_eraser", "Eraser", shortcut = "E", onClick = { actions.onSelectTool(DesktopTool.ERASER) }),
        MenuBarEntry.Item("tool_text", "Text", shortcut = "X", onClick = { actions.onSelectTool(DesktopTool.TEXT) }),
        MenuBarEntry.Item("tool_math", "Formula", shortcut = "Shift+T", onClick = { actions.onSelectTool(DesktopTool.MATH) }),
        MenuBarEntry.Item("tool_vspace", "Vertical space", shortcut = "Shift+V", onClick = { actions.onSelectTool(DesktopTool.VERTICAL_SPACE) }),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("tool_rect", "Rectangle", shortcut = "R", onClick = { actions.onSelectTool(DesktopTool.RECTANGLE) }),
        MenuBarEntry.Item("tool_ellipse", "Ellipse", shortcut = "C", onClick = { actions.onSelectTool(DesktopTool.ELLIPSE) }),
        MenuBarEntry.Item("tool_triangle", "Triangle", shortcut = "Alt+R", onClick = { actions.onSelectTool(DesktopTool.TRIANGLE) }),
        MenuBarEntry.Item("tool_polygon", "Polygon", shortcut = "P", onClick = { actions.onSelectTool(DesktopTool.POLYGON) }),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("tool_axes", "Axes", shortcut = "Shift+X", onClick = { actions.onSelectTool(DesktopTool.AXES) }),
        MenuBarEntry.Item("tool_plot", "Plot", shortcut = "M", onClick = { actions.onSelectTool(DesktopTool.PLOT) }),
        MenuBarEntry.Item("tool_table", "Table", shortcut = "T", onClick = { actions.onSelectTool(DesktopTool.TABLE) }),
        MenuBarEntry.Item("tool_circuit", "Circuits", shortcut = "K", onClick = { actions.onSelectTool(DesktopTool.CIRCUIT) }),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("tool_select", "Select", shortcut = "S", onClick = { actions.onSelectTool(DesktopTool.MARQUEE) }),
        MenuBarEntry.Item("tool_hand", "Hand", shortcut = "G", onClick = { actions.onSelectTool(DesktopTool.HAND) }),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("tool_pen_params", "Pen parameters\u2026", settingsGlyph = SettingsGlyph.STYLUS, onClick = actions.onPenParameters),
        MenuBarEntry.Item("tool_reconnect_tablet", "Reconnect tablet", ChromeGlyph.LOOP, onClick = actions.onReconnectTablet),
    )
    DesktopMenuId.HELP -> listOf(
        MenuBarEntry.Item("shortcuts", "Keyboard shortcuts\u2026", settingsGlyph = SettingsGlyph.SHORTCUTS, onClick = actions.onShortcuts),
        MenuBarEntry.Item("pen_params", "Pen parameters\u2026", settingsGlyph = SettingsGlyph.STYLUS, onClick = actions.onPenParameters),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("updates", "Check for updates\u2026", ChromeGlyph.LOOP, onClick = actions.onCheckUpdates),
        MenuBarEntry.Item("about", "About MobiXournal", ChromeGlyph.INFO, onClick = actions.onAbout),
    )
}

/**
 * Keyboard and focus state for the classic desktop menu bar.
 *
 * Pure Compose snapshot state with no window dependency, so `F10`, isolated `Alt` taps,
 * mnemonic letters, arrow navigation, `Enter`, and `Esc` are directly unit-testable.
 */
class DesktopMenuBarState {
    var armed: Boolean by mutableStateOf(false)
        private set

    var openMenu: DesktopMenuId? by mutableStateOf(null)
        private set

    var focusedIndex: Int by mutableStateOf(0)
        private set

    /** Index into [MenuBarEntry.Item] entries (excluding dividers) for the open menu, or -1. */
    var highlightedItem: Int by mutableStateOf(-1)
        private set

    private var altDownAlone: Boolean = false
    private var hoveredOpenAtNanos: Long = 0L

    val isActive: Boolean get() = armed || openMenu != null

    fun arm(index: Int = 0) {
        armed = true
        openMenu = null
        focusedIndex = index.coerceIn(0, DesktopMenuId.entries.lastIndex)
        highlightedItem = -1
        hoveredOpenAtNanos = 0L
    }

    fun open(id: DesktopMenuId, selectFirst: Boolean = false, items: List<MenuBarEntry> = emptyList()) {
        armed = true
        openMenu = id
        focusedIndex = DesktopMenuId.entries.indexOf(id)
        highlightedItem = if (selectFirst) firstEnabledItemIndex(items) else -1
        hoveredOpenAtNanos = 0L
    }

    fun toggle(id: DesktopMenuId) {
        if (openMenu == id) dismiss() else open(id, selectFirst = false)
    }

    /**
     * Press handler for a top-level menu button: opens on mouse down like a native menu bar,
     * and avoids immediately dismissing a menu that was just switched into by pointer hover.
     */
    fun pressTopLevel(id: DesktopMenuId, nowNanos: Long = System.nanoTime()) {
        if (openMenu == id) {
            val justHovered = hoveredOpenAtNanos != 0L && (nowNanos - hoveredOpenAtNanos) < HOVER_CLICK_GRACE_NANOS
            if (justHovered) {
                hoveredOpenAtNanos = 0L
            } else {
                dismiss()
            }
        } else {
            open(id, selectFirst = false)
        }
    }

    fun hoverTopLevel(id: DesktopMenuId, nowNanos: Long = System.nanoTime()) {
        if (openMenu != null && openMenu != id) {
            open(id, selectFirst = false)
            hoveredOpenAtNanos = nowNanos
        }
    }

    fun highlight(itemIndex: Int) {
        highlightedItem = itemIndex
    }

    fun dismiss() {
        armed = false
        openMenu = null
        highlightedItem = -1
        altDownAlone = false
        hoveredOpenAtNanos = 0L
    }

    private companion object {
        const val HOVER_CLICK_GRACE_NANOS = 450_000_000L
    }

    /**
     * Handle a key event while the menu bar is active, or listen for `F10` / isolated `Alt` taps.
     *
     * Direct `Alt+F / Alt+V / Alt+P` are handled via [handleDirectAlt] **after** `ShortcutTable`,
     * so any user binding or tool chord always wins.
     */
    fun handleKey(event: KeyEvent, itemsFor: (DesktopMenuId) -> List<MenuBarEntry>): Boolean =
        handleKey(
            key = event.key,
            type = event.type,
            ctrl = event.isCtrlPressed,
            shift = event.isShiftPressed,
            alt = event.isAltPressed,
            itemsFor = itemsFor,
        )

    /** Platform-independent entry point for unit testing without constructing Compose `KeyEvent`. */
    fun handleKey(
        key: Key,
        type: KeyEventType,
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false,
        itemsFor: (DesktopMenuId) -> List<MenuBarEntry> = { emptyList() },
    ): Boolean {
        if (isAltKey(key)) return handleAltKey(type, ctrl, shift)
        if (type != KeyEventType.KeyDown) return false
        if (alt) altDownAlone = false

        if (key == Key.F10 && !ctrl && !shift && !alt) {
            if (isActive) dismiss() else arm(focusedIndex)
            return true
        }
        if (!isActive) return false
        return handleActiveKey(key, ctrl, shift, alt, itemsFor)
    }

    /** Fallback checked **after** `ShortcutTable`, ink keys, and tool bindings. */
    fun handleDirectAlt(
        key: Key,
        type: KeyEventType,
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false,
        itemsFor: (DesktopMenuId) -> List<MenuBarEntry> = { emptyList() },
    ): Boolean {
        if (type != KeyEventType.KeyDown || !alt || ctrl || shift) return false
        val menu = DesktopMenuId.forDirectAlt(key) ?: return false
        altDownAlone = false
        open(menu, selectFirst = true, items = itemsFor(menu))
        return true
    }

    private fun handleAltKey(type: KeyEventType, ctrl: Boolean, shift: Boolean): Boolean {
        if (type == KeyEventType.KeyDown) {
            altDownAlone = !ctrl && !shift
            return false
        }
        if (type == KeyEventType.KeyUp) {
            val tap = altDownAlone && !ctrl && !shift
            altDownAlone = false
            if (tap) {
                if (isActive) dismiss() else arm(0)
                return true
            }
        }
        return false
    }

    private fun handleActiveKey(
        key: Key,
        ctrl: Boolean,
        shift: Boolean,
        alt: Boolean,
        itemsFor: (DesktopMenuId) -> List<MenuBarEntry>,
    ): Boolean {
        if (key == Key.Escape) {
            if (openMenu != null) {
                // First Escape closes the dropdown and keeps the bar armed? Standard Windows closes all.
                dismiss()
            } else {
                dismiss()
            }
            return true
        }
        if (ctrl || shift) return false
        return when (key) {
            Key.DirectionLeft -> { stepTopLevel(-1, itemsFor); true }
            Key.DirectionRight -> { stepTopLevel(1, itemsFor); true }
            Key.DirectionDown -> { stepDown(itemsFor); true }
            Key.DirectionUp -> { stepUp(itemsFor); true }
            Key.Enter, Key.NumPadEnter, Key.Spacebar -> { activateCurrent(itemsFor); true }
            else -> {
                val target = DesktopMenuId.forMnemonic(key)
                if (target != null && !alt) {
                    open(target, selectFirst = true, items = itemsFor(target))
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun stepTopLevel(delta: Int, itemsFor: (DesktopMenuId) -> List<MenuBarEntry>) {
        val count = DesktopMenuId.entries.size
        focusedIndex = (focusedIndex + delta).mod(count)
        if (openMenu != null) {
            val next = DesktopMenuId.entries[focusedIndex]
            open(next, selectFirst = true, items = itemsFor(next))
        }
    }

    private fun stepDown(itemsFor: (DesktopMenuId) -> List<MenuBarEntry>) {
        val menu = openMenu
        if (menu == null) {
            val target = DesktopMenuId.entries[focusedIndex]
            open(target, selectFirst = true, items = itemsFor(target))
            return
        }
        val items = enabledItemIndices(itemsFor(menu))
        if (items.isEmpty()) return
        val pos = items.indexOf(highlightedItem)
        highlightedItem = if (pos < 0) items.first() else items[(pos + 1).mod(items.size)]
    }

    private fun stepUp(itemsFor: (DesktopMenuId) -> List<MenuBarEntry>) {
        val menu = openMenu ?: return
        val items = enabledItemIndices(itemsFor(menu))
        if (items.isEmpty()) return
        val pos = items.indexOf(highlightedItem)
        highlightedItem = if (pos < 0) items.last() else items[(pos - 1).mod(items.size)]
    }

    private fun activateCurrent(itemsFor: (DesktopMenuId) -> List<MenuBarEntry>) {
        val menu = openMenu
        if (menu == null) {
            val target = DesktopMenuId.entries[focusedIndex]
            open(target, selectFirst = true, items = itemsFor(target))
            return
        }
        val actionItems = itemsFor(menu).filterIsInstance<MenuBarEntry.Item>()
        val selected = actionItems.getOrNull(highlightedItem)?.takeIf { it.enabled } ?: return
        dismiss()
        selected.onClick()
    }

    private fun isAltKey(key: Key): Boolean = key == Key.AltLeft || key == Key.AltRight

    private fun firstEnabledItemIndex(entries: List<MenuBarEntry>): Int =
        enabledItemIndices(entries).firstOrNull() ?: -1

    private fun enabledItemIndices(entries: List<MenuBarEntry>): List<Int> =
        entries.filterIsInstance<MenuBarEntry.Item>()
            .mapIndexedNotNull { idx, item -> if (item.enabled) idx else null }
}
