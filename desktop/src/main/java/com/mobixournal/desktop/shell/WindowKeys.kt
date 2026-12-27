package com.mobixournal.desktop.shell
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type

/**
 * The window's **shortcuts, as the window's**: the one hook that fires whatever holds the keyboard.
 *
 * The keys used to be dispatched from the root of the composition, which works only while the focus path
 * runs through that root — so every way of losing composition focus silenced the whole table: a text box's
 * field being removed, a drag on the page, a bar that came and went. It read as "the shortcuts stop after
 * some gesture", and clicking the page was the only way back, because a click was what restored focus.
 *
 * `Window(onPreviewKeyEvent = …)` has no such condition: it sees the key before the composition is asked,
 * whether a field is focused or nothing is. [DesktopApp] installs the shell's answer here, and the answer
 * itself is unchanged — [DesktopShellState.onKey] still refuses to act while a text box owns the typing,
 * while a Shortcuts row waits for a key, or while the settings surface is up.
 *
 * [menuOpen] is the one exception the popup decides itself: the hamburger menu is the only surface that
 * takes the keyboard (`MenuSurface`), so its own field types without the table reaching under it.
 */
internal object WindowKeys {

    /** The shell's answer, installed while the window is composed; null in a test with no window. */
    var onKey: ((KeyEvent) -> Boolean)? = null

    /** True while the legacy hamburger menu is open — kept alongside [popupMenuDepth]. */
    var menuOpen: Boolean = false

    private var popupMenuDepth: Int = 0

    internal fun enterPopupMenu() = synchronized(this) { popupMenuDepth++ }

    internal fun exitPopupMenu() = synchronized(this) {
        popupMenuDepth = (popupMenuDepth - 1).coerceAtLeast(0)
    }

    internal val isPopupMenuOpen: Boolean
        get() = synchronized(this) { menuOpen || popupMenuDepth > 0 }

    /** True while the classic menu bar is armed or has a dropdown open. */
    var menuBarActive: Boolean = false

    /** Intercepts F10, isolated Alt taps, and navigation while the classic menu bar is active. */
    var onMenuBarKey: ((KeyEvent) -> Boolean)? = null

    /** Fallback for conflict-free Alt+F/V/P after ShortcutTable, ink keys, and tool bindings. */
    var onMenuBarDirectAlt: ((KeyEvent) -> Boolean)? = null

    private val controls = mutableSetOf<Any>()
    /** Focused controls that also own the arrow keys (sliders, dialog radio rows, handles). */
    private val navigationControls = mutableSetOf<Any>()
    internal fun focusControl(owner: Any, focused: Boolean) = synchronized(controls) {
        if (focused) controls.add(owner) else { controls.remove(owner); navigationControls.remove(owner) }
        Unit
    }
    /** Register a focused control that consumes arrows, so page navigation stands down for it. */
    internal fun focusNavigation(owner: Any, focused: Boolean) = synchronized(controls) {
        if (focused) { controls.add(owner); navigationControls.add(owner) } else {
            controls.remove(owner); navigationControls.remove(owner)
        }
        Unit
    }
    /** Owners that take the keys as **characters** while focused — the properties lane's fields. */
    private val typingFields = mutableSetOf<Any>()
    internal fun focusField(owner: Any, focused: Boolean) = synchronized(typingFields) {
        if (focused) typingFields.add(owner) else typingFields.remove(owner)
        Unit
    }
    /** True while a field is being typed in: no key it receives may be read as a shortcut. */
    internal fun isTyping(): Boolean = synchronized(typingFields) { typingFields.isNotEmpty() }

    private val arrowKeys = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)
    private val controlKeys = setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.Home, Key.MoveHome, Key.MoveEnd)

    internal fun defersControlKey(key: Key): Boolean = synchronized(controls) {
        when {
            key in arrowKeys -> navigationControls.isNotEmpty()
            key in controlKeys -> controls.isNotEmpty()
            else -> false
        }
    }

    /** True when the shell took the key, which is what makes the window consume it. */
    fun handle(event: KeyEvent): Boolean {
        if (isPopupMenuOpen) return false
        // A field being typed in takes the key as a character. Without this the window read a letter as a
        // tool's accelerator, and picking a tool drops the selection — which closed the lane mid-value, so a
        // cell could not be filled at all. A release is still forwarded, so a held modifier cannot stay down.
        if (isTyping()) {
            if (event.type == KeyEventType.KeyUp) onKey?.invoke(event)
            return false
        }
        if (onMenuBarKey?.invoke(event) == true) return true
        if (defersControlKey(event.key)) {
            // Release held shell modifiers too, while letting the focused control see its key-up.
            if (event.type == KeyEventType.KeyUp) onKey?.invoke(event)
            return false
        }
        if (onKey?.invoke(event) == true) return true
        return onMenuBarDirectAlt?.invoke(event) == true
    }
}
