package com.mobixournal.desktop.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Properties

/** Edge where the floating Focus deck docks inside the canvas. */
enum class FocusDeckDock(val label: String) {
    BOTTOM("Bottom"),
    TOP("Top"),
    LEFT("Left"),
    RIGHT("Right"),
    ;

    val isVertical: Boolean get() = this == LEFT || this == RIGHT

    /** Cycles through all four canvas edges clockwise. */
    fun next(): FocusDeckDock = when (this) {
        BOTTOM -> LEFT
        LEFT -> TOP
        TOP -> RIGHT
        RIGHT -> BOTTOM
    }

    companion object {
        val DEFAULT: FocusDeckDock = BOTTOM

        fun of(raw: String?): FocusDeckDock =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

/** Control density for the horizontal floating Focus deck. */
enum class FocusDeckStyle(val label: String) {
    /** Core tools, inline stroke widths and palette swatches, Undo/Redo, Save, Collapse, Exit. */
    BALANCED("Balanced"),

    /** Core tools with a single active ink chip opening a compact popover. */
    MINIMAL("Minimal"),

    /** Hide ink controls from the Focus deck for the smallest footprint. */
    HIDDEN("Hidden"),
    ;

    companion object {
        val DEFAULT: FocusDeckStyle = BALANCED

        fun of(raw: String?): FocusDeckStyle =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

/** Persistence slice for desktop Focus mode preferences inside `desktop.properties`. */
internal class DesktopFocusStore(
    private val properties: Properties,
    private val save: () -> Unit,
) {
    var autoFullScreen: Boolean
        get() = properties.getProperty(KEY_FOCUS_AUTO_FULLSCREEN)?.toBooleanStrictOrNull() ?: true
        set(value) {
            properties.setProperty(KEY_FOCUS_AUTO_FULLSCREEN, value.toString())
            save()
        }

    var dock: FocusDeckDock
        get() = FocusDeckDock.of(properties.getProperty(KEY_FOCUS_DECK_DOCK))
        set(value) {
            properties.setProperty(KEY_FOCUS_DECK_DOCK, value.name)
            save()
        }

    var style: FocusDeckStyle
        get() = FocusDeckStyle.of(properties.getProperty(KEY_FOCUS_DECK_STYLE))
        set(value) {
            properties.setProperty(KEY_FOCUS_DECK_STYLE, value.name)
            save()
        }

    var showHud: Boolean
        get() = properties.getProperty(KEY_FOCUS_SHOW_HUD)?.toBooleanStrictOrNull() ?: true
        set(value) {
            properties.setProperty(KEY_FOCUS_SHOW_HUD, value.toString())
            save()
        }

    var items: List<BarToolItem>
        get() = BarListOps.decodeItems(
            raw = properties.getProperty(KEY_FOCUS_DECK_ITEMS),
            allowDividers = false,
            minTools = BarToolItem.FOCUS_MIN_TOOLS,
            maxTools = BarToolItem.FOCUS_MAX_TOOLS,
            fallback = BarToolItem.DEFAULT_FOCUS_ITEMS,
        )
        set(value) {
            val clean = BarListOps.sanitize(
                raw = value,
                allowDividers = false,
                minTools = BarToolItem.FOCUS_MIN_TOOLS,
                maxTools = BarToolItem.FOCUS_MAX_TOOLS,
                fallback = BarToolItem.DEFAULT_FOCUS_ITEMS,
            )
            if (clean == BarToolItem.DEFAULT_FOCUS_ITEMS) {
                properties.remove(KEY_FOCUS_DECK_ITEMS)
            } else {
                properties.setProperty(KEY_FOCUS_DECK_ITEMS, BarListOps.encodeItems(clean))
            }
            save()
        }

    var showMoreMenu: Boolean
        get() = properties.getProperty(KEY_FOCUS_SHOW_MORE)?.toBooleanStrictOrNull() ?: true
        set(value) {
            properties.setProperty(KEY_FOCUS_SHOW_MORE, value.toString())
            save()
        }

    var showUndoRedo: Boolean
        get() = properties.getProperty(KEY_FOCUS_SHOW_UNDO_REDO)?.toBooleanStrictOrNull() ?: true
        set(value) {
            properties.setProperty(KEY_FOCUS_SHOW_UNDO_REDO, value.toString())
            save()
        }

    var showSave: Boolean
        get() = properties.getProperty(KEY_FOCUS_SHOW_SAVE)?.toBooleanStrictOrNull() ?: true
        set(value) {
            properties.setProperty(KEY_FOCUS_SHOW_SAVE, value.toString())
            save()
        }

    companion object {
        const val KEY_FOCUS_AUTO_FULLSCREEN = "window.focusAutoFullScreen"
        const val KEY_FOCUS_DECK_DOCK = "window.focusDeckDock"
        const val KEY_FOCUS_DECK_STYLE = "window.focusDeckStyle"
        const val KEY_FOCUS_SHOW_HUD = "window.focusShowHud"
        const val KEY_FOCUS_DECK_ITEMS = "window.focusDeckItems"
        const val KEY_FOCUS_SHOW_MORE = "window.focusShowMoreMenu"
        const val KEY_FOCUS_SHOW_UNDO_REDO = "window.focusShowUndoRedo"
        const val KEY_FOCUS_SHOW_SAVE = "window.focusShowSave"
    }
}

/** Live snapshot state for Focus mode preferences plus session-only deck collapse. */
internal class DesktopFocusState(private val store: DesktopFocusStore) {
    var autoFullScreen by mutableStateOf(store.autoFullScreen)
        private set

    var dock by mutableStateOf(store.dock)
        private set

    var style by mutableStateOf(store.style)
        private set

    var showHud by mutableStateOf(store.showHud)
        private set

    var items by mutableStateOf(store.items)
        private set

    var showMoreMenu by mutableStateOf(store.showMoreMenu)
        private set

    var showUndoRedo by mutableStateOf(store.showUndoRedo)
        private set

    var showSave by mutableStateOf(store.showSave)
        private set

    /** Session-only collapse state for the floating deck (reset on exiting Focus mode). */
    var collapsed by mutableStateOf(false)
        private set

    val isModified: Boolean
        get() = !autoFullScreen ||
            dock != FocusDeckDock.DEFAULT ||
            style != FocusDeckStyle.DEFAULT ||
            !showHud ||
            items != BarToolItem.DEFAULT_FOCUS_ITEMS ||
            !showMoreMenu ||
            !showUndoRedo ||
            !showSave

    fun chooseAutoFullScreen(value: Boolean) {
        autoFullScreen = value
        store.autoFullScreen = value
    }

    fun chooseDock(value: FocusDeckDock) {
        dock = value
        store.dock = value
    }

    fun chooseStyle(value: FocusDeckStyle) {
        style = value
        store.style = value
    }

    fun chooseShowHud(value: Boolean) {
        showHud = value
        store.showHud = value
    }

    fun chooseShowMoreMenu(value: Boolean) {
        showMoreMenu = value
        store.showMoreMenu = value
    }

    fun chooseShowUndoRedo(value: Boolean) {
        showUndoRedo = value
        store.showUndoRedo = value
    }

    fun chooseShowSave(value: Boolean) {
        showSave = value
        store.showSave = value
    }

    fun toggleItem(item: BarToolItem): Boolean {
        val next = BarListOps.toggle(
            items = items,
            item = item,
            allowDividers = false,
            minTools = BarToolItem.FOCUS_MIN_TOOLS,
            maxTools = BarToolItem.FOCUS_MAX_TOOLS,
        ) ?: return false
        items = next
        store.items = next
        return true
    }

    fun moveItem(from: Int, to: Int) {
        val next = BarListOps.move(items, from, to, allowDividers = false)
        if (next == items) return
        items = next
        store.items = next
    }

    fun removeAt(index: Int): Boolean {
        val next = BarListOps.removeAt(
            items = items,
            index = index,
            allowDividers = false,
            minTools = BarToolItem.FOCUS_MIN_TOOLS,
        ) ?: return false
        items = next
        store.items = next
        return true
    }

    fun chooseCollapsed(value: Boolean) {
        collapsed = value
    }

    fun resetDefaults() {
        chooseAutoFullScreen(true)
        chooseDock(FocusDeckDock.DEFAULT)
        chooseStyle(FocusDeckStyle.DEFAULT)
        chooseShowHud(true)
        chooseShowMoreMenu(true)
        chooseShowUndoRedo(true)
        chooseShowSave(true)
        items = BarToolItem.DEFAULT_FOCUS_ITEMS
        store.items = BarToolItem.DEFAULT_FOCUS_ITEMS
    }

    fun reload() {
        autoFullScreen = store.autoFullScreen
        dock = store.dock
        style = store.style
        showHud = store.showHud
        items = store.items
        showMoreMenu = store.showMoreMenu
        showUndoRedo = store.showUndoRedo
        showSave = store.showSave
    }

    /** Returns the updated full-screen flag when toggling Focus mode on or off. */
    fun transitionFullScreen(entering: Boolean, currentlyFullScreen: Boolean): Boolean {
        return if (entering) {
            enteredFullScreen = autoFullScreen && !currentlyFullScreen
            if (enteredFullScreen) true else currentlyFullScreen
        } else {
            collapsed = false
            val restore = enteredFullScreen
            enteredFullScreen = false
            if (restore) false else currentlyFullScreen
        }
    }

    fun noteManualFullScreenToggle() {
        enteredFullScreen = false
    }

    private var enteredFullScreen = false
}
