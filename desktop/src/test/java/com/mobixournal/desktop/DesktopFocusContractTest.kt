package com.mobixournal.desktop

import androidx.compose.ui.input.key.Key
import com.mobixournal.desktop.settings.DesktopModalGuard
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.SettingsKeyAction
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Enforces the Classic GTK3 desktop focus contract (`docs/interface-contract.md` §6):
 *
 * 1. Focus indicators in `PdfContentsSidebar.kt` and `DesktopPdfTextOverlay.kt` are gated by
 *    `LocalKeyboardFocusVisible`.
 * 2. Interactive controls do not stack `.focusable(` and `.clickable(` (no duplicate Tab stops).
 * 3. Arrow-key controls (`DesktopSlider`, `DesktopComboBox`, `SettingsSelect`) register
 *    `WindowKeys.focusNavigation`, and `SettingsSelectCapsule` wires `interactions` to `clickable`.
 * 4. Preferences lets navigation keys (`Tab`, `Enter`, `Space`, arrows, `PageUp`/`PageDown`) pass
 *    through to Compose while still capturing stray tool shortcuts (`G`, `K`).
 * 5. `DesktopModalGuard` tracks single and nested modals accurately.
 */
class DesktopFocusContractTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }
    private val source = File(root, "desktop/src/main/java/com/mobixournal/desktop")

    @Test
    fun `focus indicators are gated on LocalKeyboardFocusVisible`() {
        listOf(
            "shell/PdfContentsSidebar.kt",
            "io/DesktopPdfTextOverlay.kt",
        ).forEach { rel ->
            val text = File(source, rel).readText()
            assertTrue(
                "$rel must gate focus visuals on LocalKeyboardFocusVisible",
                text.contains("LocalKeyboardFocusVisible"),
            )
        }
    }

    @Test
    fun `controls do not stack focusable and clickable`() {
        listOf(
            "sheet/SelectionBarPopups.kt",
            "settings/SettingsRows.kt",
            "tools/DesktopComboBox.kt",
            "settings/SettingsSelect.kt",
        ).forEach { rel ->
            val text = File(source, rel).readText()
            assertFalse(
                "$rel must not stack .focusable( and .clickable( on the same control",
                Regex("""\.focusable\([^)]*\)\s*(?:\.onFocusChanged\s*\{[^}]*\}\s*)?(?:\.onPreviewKeyEvent\s*\{[\s\S]{0,400}?\}\s*)?\.clickable\(""").containsMatchIn(text),
            )
        }
    }

    @Test
    fun `arrow controls register WindowKeys focusNavigation and SettingsSelect wires interactions`() {
        listOf(
            "tools/DesktopSlider.kt",
            "tools/DesktopComboBox.kt",
            "settings/SettingsSelect.kt",
        ).forEach { rel ->
            val text = File(source, rel).readText()
            assertTrue(
                "$rel must register WindowKeys.focusNavigation so arrow keys reach the control",
                text.contains("WindowKeys.focusNavigation("),
            )
        }
        val select = File(source, "settings/SettingsSelect.kt").readText()
        assertTrue(
            "SettingsSelectCapsule must attach interactionSource to clickable for hover/press feedback",
            select.contains("interactionSource = interactions"),
        )
    }

    @Test
    fun `preferences passes navigation keys through and captures stray shortcuts`() {
        val state = DesktopSettingsState(DesktopSettings(File(temp.root, "focus.properties")))
        state.openAt()
        listOf(
            Key.Tab,
            Key.Enter,
            Key.NumPadEnter,
            Key.Spacebar,
            Key.DirectionUp,
            Key.DirectionDown,
            Key.DirectionLeft,
            Key.DirectionRight,
            Key.PageUp,
            Key.PageDown,
        ).forEach { key ->
            assertEquals("$key must pass through Preferences to Compose", SettingsKeyAction.NONE, state.keyAction(key))
        }
        assertEquals("stray tool keys stay captured", SettingsKeyAction.CAPTURE, state.keyAction(Key.G))
    }

    @Test
    fun `modal guard tracks single and nested modals cleanly`() {
        DesktopModalGuard.clearForTest()
        try {
            val first = Any()
            val second = Any()
            assertFalse(DesktopModalGuard.isActive)
            DesktopModalGuard.push(first)
            assertTrue(DesktopModalGuard.isActive)
            assertTrue(DesktopModalGuard.isTop(first))
            DesktopModalGuard.push(second)
            assertFalse(DesktopModalGuard.isTop(first))
            assertTrue(DesktopModalGuard.isTop(second))
            DesktopModalGuard.pop(second)
            assertTrue(DesktopModalGuard.isTop(first))
            DesktopModalGuard.pop(first)
            assertFalse(DesktopModalGuard.isActive)
        } finally {
            DesktopModalGuard.clearForTest()
        }
    }
}
