package com.mobixournal.desktop.settings

import androidx.compose.runtime.Composable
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

    companion object {
        const val KEY_FOCUS_AUTO_FULLSCREEN = "window.focusAutoFullScreen"
        const val KEY_FOCUS_DECK_DOCK = "window.focusDeckDock"
        const val KEY_FOCUS_DECK_STYLE = "window.focusDeckStyle"
        const val KEY_FOCUS_SHOW_HUD = "window.focusShowHud"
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

    /** Session-only collapse state for the floating deck (reset on exiting Focus mode). */
    var collapsed by mutableStateOf(false)
        private set

    val isModified: Boolean
        get() = !autoFullScreen ||
            dock != FocusDeckDock.DEFAULT ||
            style != FocusDeckStyle.DEFAULT ||
            !showHud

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

    fun chooseCollapsed(value: Boolean) {
        collapsed = value
    }

    fun resetDefaults() {
        chooseAutoFullScreen(true)
        chooseDock(FocusDeckDock.DEFAULT)
        chooseStyle(FocusDeckStyle.DEFAULT)
        chooseShowHud(true)
    }

    fun reload() {
        autoFullScreen = store.autoFullScreen
        dock = store.dock
        style = store.style
        showHud = store.showHud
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

/** **Settings → Appearance & Layout → Focus mode** group. */
@Composable
internal fun AppearanceFocusGroup(policy: DesktopSettingsState) {
    val focus = policy.focus
    SettingsGroup(
        title = "Focus mode",
        onReset = {
            focus.resetDefaults()
            policy.noteChange("Focus mode restored to defaults")
        },
        resetEnabled = focus.isModified,
    ) {
        SettingsCheckRow(
            label = "Enter full screen automatically",
            note = "Switch to full screen (F11) when entering Focus mode and restore the window on exit.",
            checked = focus.autoFullScreen,
            onChange = {
                focus.chooseAutoFullScreen(it)
                policy.noteChange(
                    if (it) "Focus mode will enter full screen automatically"
                    else "Focus mode will keep the current window state",
                )
            },
        )
        SettingsSegmentedRow(
            label = "Floating deck position",
            note = "Edge where the Focus deck docks. You can also drag or click its grip handle.",
            options = FocusDeckDock.entries,
            selected = focus.dock,
            optionLabel = { it.label },
            onSelect = {
                focus.chooseDock(it)
                policy.noteChange("Focus deck position set to ${it.label}")
            },
        )
        SettingsSegmentedRow(
            label = "Deck style",
            note = "Balanced keeps stroke widths and colour swatches inline; Minimal folds them into one chip.",
            options = FocusDeckStyle.entries,
            selected = focus.style,
            optionLabel = { it.label },
            onSelect = {
                focus.chooseStyle(it)
                policy.noteChange("Focus deck style set to ${it.label}")
            },
        )
        SettingsCheckRow(
            label = "Show page & zoom HUD",
            note = "Keep the compact bottom-right page and zoom readout visible in Focus mode.",
            checked = focus.showHud,
            onChange = {
                focus.chooseShowHud(it)
                policy.noteChange(if (it) "Focus mode HUD enabled" else "Focus mode HUD hidden")
            },
        )
    }
}
