package com.mobixournal.desktop

import com.mobixournal.desktop.settings.BarCustomTarget
import com.mobixournal.desktop.settings.BarListOps
import com.mobixournal.desktop.settings.BarToolItem
import com.mobixournal.desktop.settings.DesktopSettingSection
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsBackup
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.FocusDeckStyle
import com.mobixournal.desktop.settings.ToolbarActionGroup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopBarConfigTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(name: String = "bars.properties"): DesktopSettings =
        DesktopSettings(File(temp.root, name))

    @Test
    fun `sanitize deduplicates, strips or collapses dividers, and enforces limits`() {
        val cleaned = BarListOps.sanitize(
            raw = listOf(
                BarToolItem.DIVIDER,
                BarToolItem.PEN,
                BarToolItem.PEN,
                BarToolItem.DIVIDER,
                BarToolItem.DIVIDER,
                BarToolItem.FORMULA,
                BarToolItem.DIVIDER,
            ),
            allowDividers = true,
            minTools = 1,
            maxTools = null,
            fallback = BarToolItem.DEFAULT_TOOLBAR_ITEMS,
        )
        assertEquals(listOf(BarToolItem.PEN, BarToolItem.DIVIDER, BarToolItem.FORMULA), cleaned)

        val focusClean = BarListOps.sanitize(
            raw = listOf(BarToolItem.PEN, BarToolItem.DIVIDER, BarToolItem.PLOT),
            allowDividers = false,
            minTools = 2,
            maxTools = 10,
            fallback = BarToolItem.DEFAULT_FOCUS_ITEMS,
        )
        assertEquals(listOf(BarToolItem.PEN, BarToolItem.PLOT), focusClean)

        val tooShort = BarListOps.sanitize(
            raw = listOf(BarToolItem.PEN),
            allowDividers = false,
            minTools = 2,
            maxTools = 10,
            fallback = BarToolItem.DEFAULT_FOCUS_ITEMS,
        )
        assertEquals(BarToolItem.DEFAULT_FOCUS_ITEMS, tooShort)
    }

    @Test
    fun `move, remove, toggle, and divider insertion enforce bounds`() {
        val moved = BarListOps.move(
            items = listOf(BarToolItem.PEN, BarToolItem.HIGHLIGHTER, BarToolItem.HAND),
            from = 2,
            to = 0,
            allowDividers = false,
        )
        assertEquals(listOf(BarToolItem.HAND, BarToolItem.PEN, BarToolItem.HIGHLIGHTER), moved)

        assertNull(
            "cannot drop below minimum of 2 focus tools",
            BarListOps.removeAt(listOf(BarToolItem.PEN, BarToolItem.HAND), 0, allowDividers = false, minTools = 2),
        )

        val fullFocus = BarToolItem.CATALOG_ITEMS.take(BarToolItem.FOCUS_MAX_TOOLS)
        assertNull(
            "cannot exceed focus max of 10 tools",
            BarListOps.toggle(fullFocus, BarToolItem.TABLE, allowDividers = false, minTools = 2, maxTools = BarToolItem.FOCUS_MAX_TOOLS),
        )

        val withDiv = BarListOps.insertDividerAfter(listOf(BarToolItem.PEN, BarToolItem.HAND), 0)
        assertEquals(listOf(BarToolItem.PEN, BarToolItem.DIVIDER, BarToolItem.HAND), withDiv)
        assertEquals("no double divider", withDiv, BarListOps.insertDividerAfter(withDiv, 0))
    }

    @Test
    fun `toolbar and focus customizations persist, reset, and round-trip backup`() {
        val file = File(temp.root, "desktop.properties")
        val policy = DesktopSettingsState(DesktopSettings(file))
        assertFalse(policy.toolbar.isModified)
        assertFalse(policy.focus.isModified)

        assertTrue(policy.toolbar.toggleItem(BarToolItem.FORMULA))
        policy.toolbar.insertDividerAfter(0)
        policy.toolbar.toggleActionGroup(ToolbarActionGroup.AUDIO)
        assertTrue(policy.toolbar.isModified)

        assertTrue(policy.focus.toggleItem(BarToolItem.PLOT))
        policy.focus.chooseStyle(FocusDeckStyle.HIDDEN)
        policy.focus.chooseShowMoreMenu(false)
        policy.focus.chooseShowUndoRedo(false)
        policy.focus.chooseShowSave(false)
        assertTrue(policy.focus.isModified)

        val reopened = DesktopSettingsState(DesktopSettings(file))
        assertTrue(BarToolItem.FORMULA in reopened.toolbar.items)
        assertFalse(reopened.toolbar.isActionVisible(ToolbarActionGroup.AUDIO))
        assertTrue(BarToolItem.PLOT in reopened.focus.items)
        assertEquals(FocusDeckStyle.HIDDEN, reopened.focus.style)
        assertFalse(reopened.focus.showMoreMenu)
        assertFalse(reopened.focus.showUndoRedo)
        assertFalse(reopened.focus.showSave)

        val backup = File(temp.root, "backup.properties")
        DesktopSettingsBackup.write(DesktopSettings(file), backup)
        reopened.toolbar.resetDefaults()
        reopened.focus.resetDefaults()
        assertFalse(reopened.toolbar.isModified)
        assertFalse(reopened.focus.isModified)

        reopened.importBackup(backup)
        assertTrue(BarToolItem.FORMULA in reopened.toolbar.items)
        assertFalse(reopened.toolbar.isActionVisible(ToolbarActionGroup.AUDIO))
        assertTrue(BarToolItem.PLOT in reopened.focus.items)
        assertEquals(FocusDeckStyle.HIDDEN, reopened.focus.style)
    }

    @Test
    fun `openBarCustomizer selects target and opens Appearance section`() {
        val policy = DesktopSettingsState(store())
        policy.openBarCustomizer(BarCustomTarget.FOCUS)
        assertTrue(policy.open)
        assertEquals(DesktopSettingSection.APPEARANCE, policy.section)
        assertEquals(BarCustomTarget.FOCUS, policy.customizerTarget)

        policy.openBarCustomizer(BarCustomTarget.TOOLBAR)
        assertEquals(BarCustomTarget.TOOLBAR, policy.customizerTarget)
    }
}
