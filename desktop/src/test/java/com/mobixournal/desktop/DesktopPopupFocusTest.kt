package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.tools.FloatingSurface
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.NonModalMenuSurface

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The window's floating surfaces must **never take the keyboard**.
 *
 * Compose Desktop's `Popup` is focusable by default, and a focusable popup takes the window's focus while
 * it is up — including a tool's hover pill, which comes and goes as the pointer crosses the strip. The
 * shortcuts are dispatched from the root of the composition, so each of those surfaces turned the keyboard
 * off until the reader clicked back into the page: the pen stayed put and `Ctrl+Z`, `G`, `Esc` did nothing.
 * The reader described it as the shortcuts "stopping after some buttons", which is exactly what a popup
 * holding the focus looks like from the page.
 *
 * Every surface is therefore a menu ([FloatingSurface]): the ones that edit text are overlays inside the
 * window rather than popups, so they keep their own focus. This test fails the build if a new `Popup` is
 * added without it, which is the only way that rule stays true as the strips grow.
 *
 * deliberate click that opens them, and shortcuts pause while a focusable popup menu is up (tracked
 * automatically via `WindowKeys.enterPopupMenu()` / `exitPopupMenu()` inside `GlassPopup`).
 */
class DesktopPopupFocusTest {

    @Test
    fun `every popup opens as a menu that does not take the keyboard`() {
        // The window's sources are split into topic packages (`docs/code-structure.md`), so this walks the
        // tree instead of listing one folder: a popup in a new package must not escape the rule.
        val sources = File("src/main/java/com/mobixournal/desktop")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("the desktop sources are where the test expects them", sources.isNotEmpty())

        val offenders = mutableListOf<String>()
        val keyboardTakers = mutableListOf<String>()
        for (file in sources) {
            val lines = file.readLines()
            for ((index, line) in lines.withIndex()) {
                if (!line.contains("Popup(")) continue
                // The call's own arguments: from `Popup(` to the line that closes it.
                val call = lines.drop(index).takeWhile { it.trim() != "{" }.joinToString("\n")
                when {
                    call.contains("properties = FloatingSurface") -> Unit
                    call.contains("properties = NonModalMenuSurface") -> Unit
                    call.contains("properties = MenuSurface") -> keyboardTakers += file.name
                    // `GlassPopup` is this window's own wrapper: its default surface is already the menu's
                    // `FloatingSurface`, so a call site that names none takes nothing from the keyboard.
                    line.contains("GlassPopup(") && !call.contains("properties = properties") -> Unit
                    // The wrapper's own `Popup` call passes its properties through — the one call that
                    // cannot spell the literal, and the only file allowed to.
                    call.contains("properties = properties") && file.name == "GlassMotion.kt" -> Unit
                    else -> offenders += "${file.name}:${index + 1}"
                }
            }
        }
        assertTrue(
            "a focusable popup turns the shortcuts off while it is up:\n  " + offenders.joinToString("\n  "),
            offenders.isEmpty(),
        )
        assertEquals(
            "only deliberate menus/combos/pickers take the keyboard",
            setOf("TabStrip.kt", "SettingsSelect.kt", "DesktopComboBox.kt", "TextFormattingFlyouts.kt", "PageSidebarRows.kt", "InspectorWells.kt"),
            keyboardTakers.toSet(),
        )
    }

    /** The properties themselves: a menu, dismissed by a click outside, and never the keyboard's owner. */
    @Test
    fun `the shared surface is a non-focusable menu`() {
        assertFalse("it must not take the keyboard", FloatingSurface.focusable)
        assertTrue("a click outside closes it", FloatingSurface.dismissOnClickOutside)
    }

    @Test
    fun `the menu bar dropdown is non-modal and non-focusable`() {
        assertFalse("hover-to-switch menu bar must not steal keyboard focus", NonModalMenuSurface.focusable)
        assertFalse("root shell handler and window focus listener dismiss it cleanly", NonModalMenuSurface.dismissOnClickOutside)
    }

    /** Focusable popup menus suspend `WindowKeys` dispatch while open and restore it on close. */
    @Test
    fun `focusable popup menus suspend and restore WindowKeys dispatch`() {
        val prev = com.mobixournal.desktop.shell.WindowKeys.onKey
        try {
            com.mobixournal.desktop.shell.WindowKeys.onKey = { true }
            assertFalse("starts inactive", com.mobixournal.desktop.shell.WindowKeys.isPopupMenuOpen)
            com.mobixournal.desktop.shell.WindowKeys.enterPopupMenu()
            assertTrue("active while menu popup is open", com.mobixournal.desktop.shell.WindowKeys.isPopupMenuOpen)
            com.mobixournal.desktop.shell.WindowKeys.exitPopupMenu()
            assertFalse("restored when menu popup closes", com.mobixournal.desktop.shell.WindowKeys.isPopupMenuOpen)
        } finally {
            com.mobixournal.desktop.shell.WindowKeys.onKey = prev
        }
    }

    /** And [MenuSurface] stays focusable so combos, context menus, and flyout search fields accept input. */
    @Test
    fun `the menu surface takes the keyboard for interactive popups`() {
        assertTrue("a field in it must be typeable", MenuSurface.focusable)
        assertTrue("a click outside closes it", MenuSurface.dismissOnClickOutside)
    }
}
