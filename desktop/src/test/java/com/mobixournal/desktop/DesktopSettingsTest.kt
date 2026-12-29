package com.mobixournal.desktop

import com.mobixournal.format.model.Tool
import com.mobixournal.desktop.sheet.RingFace

import com.mobixournal.desktop.ink.PressureFeel
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettingSection
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.sheet.RingContents
import com.mobixournal.desktop.settings.FitOnOpen
import com.mobixournal.desktop.settings.InspectorPolicy
import com.mobixournal.desktop.settings.PenStream
import com.mobixournal.desktop.settings.RailSide
import com.mobixournal.desktop.settings.SettingsKeyAction
import com.mobixournal.desktop.settings.SidebarPolicy
import com.mobixournal.desktop.settings.StripPlacement
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.search.find
import com.mobixournal.desktop.shell.shellCommand
import com.mobixournal.desktop.tools.DEFAULT_IMAGE_ANCHOR
import com.mobixournal.desktop.tools.DESKTOP_TOOL_GROUPS
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.ui.input.key.Key
import com.mobixournal.render.PressureCurve
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The Settings, as a **store and a state**: every choice is one key, every change is written the moment the
 * row is clicked, and a restart reads the answers back.
 *
 * The restart is the half that cannot be seen by eye — a window that only held the value in Compose state
 * would look right until the next launch — so each setting is written through [DesktopSettingsState],
 * reopened from the same file, and read again, which is the test a new row must extend.
 */
class DesktopSettingsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(name: String = "desktop.properties") = DesktopSettings(File(temp.root, name))

    @Test
    fun `every choice survives a restart`() {
        val file = File(temp.root, "restart.properties")
        val policy = DesktopSettingsState(DesktopSettings(file))
        policy.chooseStripPlacement(StripPlacement.RIGHT)
        policy.chooseFitOnOpen(FitOnOpen.WIDTH)
        policy.chooseSidebarPolicy(SidebarPolicy.ALWAYS)
        policy.chooseInspectorPolicy(InspectorPolicy.NEVER)
        policy.chooseFrameTime(true)
        policy.choosePenStream(PenStream.INK)

        val reopened = DesktopSettings(file)
        assertEquals(StripPlacement.RIGHT, reopened.stripPlacement)
        assertEquals("the edge is part of the placement now", RailSide.RIGHT, reopened.stripPlacement.railSide)
        assertEquals(FitOnOpen.WIDTH, reopened.fitOnOpen)
        assertEquals(SidebarPolicy.ALWAYS, reopened.sidebarPolicy)
        assertEquals(InspectorPolicy.NEVER, reopened.inspectorPolicy)
        assertTrue("a readout switched on stays on", reopened.frameTime)
        assertEquals(PenStream.INK, reopened.penStream)

        // And the state a second window builds over the same file opens on those answers.
        val second = DesktopSettingsState(reopened)
        assertEquals(StripPlacement.RIGHT, second.stripPlacement)
        assertEquals(RailSide.RIGHT, second.railSide)
        assertEquals(FitOnOpen.WIDTH, second.fitOnOpen)
        assertEquals(SidebarPolicy.ALWAYS, second.sidebarPolicy)
        assertEquals(InspectorPolicy.NEVER, second.inspectorPolicy)
        assertTrue(second.frameTime)
        assertEquals(PenStream.INK, second.penStream)
    }

    /**
     * The tablet's three pressure settings: remembered, clamped, and **in force** for the next reading.
     *
     * The filter is the same arithmetic as desktop Xournal++'s — the floor, then the multiplier —
     * and nothing else, and the last part is the one a file cannot show: a switch that only reached the
     * file would look
     * applied and draw exactly as before.
     */
    @Test
    fun `the pressure filter survives a restart and shapes the next reading`() {
        val file = File(temp.root, "filter.properties")
        val policy = DesktopSettingsState(DesktopSettings(file))
        assertEquals("full width at the default", 0.5f, PressureFeel.factor(0.5f), 1e-6f)

        policy.chooseMinimumPressure(0.4f)
        assertEquals("a light press is floored", 0.4f, PressureFeel.factor(0.05f), 1e-6f)

        policy.choosePressureMultiplier(2f)
        // No upper clamp, exactly as desktop Xournal++ allows: a multiplier above 1 may push a stroke
        // past its nominal width.
        assertEquals("and a firm one is multiplied", 1.2f, PressureFeel.factor(0.6f), 1e-6f)

        policy.choosePressureEnabled(false)
        assertEquals("sensitivity off draws at the tool's width", 1f, PressureFeel.factor(0.2f), 1e-6f)

        val reopened = DesktopSettings(file)
        assertFalse(reopened.pressureEnabled)
        assertEquals(0.4f, reopened.minimumPressure, 1e-6f)
        assertEquals(2f, reopened.pressureMultiplier, 1e-6f)

        policy.chooseMinimumPressure(9f)
        assertEquals("clamped to the range the desktop offers", PressureCurve.MINIMUM_PRESSURE_MAX, policy.minimumPressure, 1e-6f)
    }

    /** The strips' arrangement: stored as the slots' names, and read back by both strips. */
    @Test
    fun `a reordered strip survives a restart`() {
        val file = File(temp.root, "order.properties")
        val policy = DesktopSettingsState(DesktopSettings(file))
        assertEquals(DESKTOP_TOOL_GROUPS.map { it.face }, policy.toolGroups.map { it.face })

        policy.moveToolSlot(1, -1)
        assertEquals(
            "the second slot took the first place",
            DESKTOP_TOOL_GROUPS[1].face,
            policy.toolGroups.first().face,
        )
        assertEquals(DESKTOP_TOOL_GROUPS.size, policy.toolGroups.size)
        assertEquals(
            "and it is written to the file",
            policy.toolGroups.map { it.face.name },
            DesktopSettings(file).toolOrder,
        )

        policy.moveImageSlot(1)
        policy.resetToolOrder()
        val reopened = DesktopSettingsState(DesktopSettings(file))
        assertEquals(DESKTOP_TOOL_GROUPS.map { it.face }, reopened.toolGroups.map { it.face })
        assertEquals(DEFAULT_IMAGE_ANCHOR.name, reopened.imageAfter)
    }

    @After
    fun resetTheReadingCurve() {
        // The shape is a module-level seam, so a test that changed it must hand it back.
        PressureFeel.enabled = true
        PressureFeel.multiplier = 1f
        PressureFeel.minimum = PressureCurve.MINIMUM_PRESSURE_DEFAULT
    }

    /** A first run: the window's documented defaults, and nothing invented. */
    @Test
    fun `a window with no file opens on the documented defaults`() {
        val fresh = store("fresh.properties")
        assertEquals(StripPlacement.LEFT, fresh.stripPlacement)
        assertEquals(RailSide.LEFT, fresh.stripPlacement.railSide)
        assertTrue("a fresh pen reads its pressure", fresh.pressureEnabled)
        assertEquals(PressureCurve.MINIMUM_PRESSURE_DEFAULT, fresh.minimumPressure, 1e-6f)
        assertEquals(1f, fresh.pressureMultiplier, 1e-6f)
        assertEquals(DesktopNewDocumentFormat.MOBIX, fresh.newDocumentFormat)
        assertFalse("the first run is still owed the format question", fresh.documentFormatChosen)
        assertTrue("no arrangement is the factory order", fresh.toolOrder.isEmpty())
        assertEquals(FitOnOpen.WIDTH, fresh.fitOnOpen)
        assertEquals(SidebarPolicy.AUTOMATIC, fresh.sidebarPolicy)
        assertEquals(InspectorPolicy.AUTOMATIC, fresh.inspectorPolicy)
        assertFalse("the diagnostics readout is off until switched on", fresh.frameTime)
        assertEquals(PenStream.AUTOMATIC, fresh.penStream)
    }

    /** The first run's question is owed until somebody answers it, and a stored format is not an answer. */
    @Test
    fun `the first run owes the format question until it is answered`() {
        val file = File(temp.root, "first-run.properties")
        val fresh = DesktopSettings(file)
        assertFalse("a fresh install is asked", fresh.documentFormatChosen)
        fresh.newDocumentFormat = DesktopNewDocumentFormat.XOPP
        assertFalse("a stored format is not an answer to the card", fresh.documentFormatChosen)

        val policy = DesktopSettingsState(fresh)
        policy.chooseNewDocumentFormat(DesktopNewDocumentFormat.MOBIX)
        assertTrue("choosing it answers the card", policy.documentFormatChosen)
        assertTrue("and the file remembers", DesktopSettings(file).documentFormatChosen)
    }

    /**
     * The three names the properties file held before the Settings row existed: an install that had already
     * picked `Ribbon` must not find its strips back on the rail.
     */
    @Test
    fun `the placement names this file used to hold still answer`() {
        assertEquals(StripPlacement.LEFT, StripPlacement.of("Rail"))
        assertEquals(StripPlacement.TOP, StripPlacement.of("Ribbon"))
        assertEquals("the old both-lanes answer keeps a strip it had", StripPlacement.TOP, StripPlacement.of("Both"))
        assertEquals(StripPlacement.TOP, StripPlacement.of("top"))

        val legacy = File(temp.root, "legacy.properties")
        legacy.writeText("interface.toolPlacement=Ribbon\n")
        assertEquals(StripPlacement.TOP, DesktopSettings(legacy).stripPlacement)

        // The two old rows together: a rail the reader had moved to the right stays on the right.
        val moved = File(temp.root, "moved.properties")
        moved.writeText("interface.toolPlacement=Side\ninterface.railSide=RIGHT\n")
        assertEquals(StripPlacement.RIGHT, DesktopSettings(moved).stripPlacement)
    }

    /** An unknown value is the default, never an exception: a hand-edited file still opens a window. */
    @Test
    fun `an unknown value falls back to the default`() {
        assertEquals(StripPlacement.LEFT, StripPlacement.of("Diagonal"))
        assertEquals(RailSide.LEFT, RailSide.of("upwards"))
        assertEquals(FitOnOpen.WIDTH, FitOnOpen.of("zoomed"))
        assertEquals(SidebarPolicy.AUTOMATIC, SidebarPolicy.of("sometimes"))
        assertEquals(InspectorPolicy.AUTOMATIC, InspectorPolicy.of("always"))
        assertEquals(PenStream.AUTOMATIC, PenStream.of("bluetooth"))
    }

    @Test
    fun `ctrl and comma opens the settings, and escape closes them`() {
        assertEquals(
            "the window's door to its own settings",
            ShellCommand.OPEN_SETTINGS,
            shellCommand(Key.Comma, ctrl = true, shift = false),
        )
        assertEquals("a bare comma is not a command", null, shellCommand(Key.Comma, ctrl = false, shift = false))

        val policy = DesktopSettingsState(store())
        assertEquals("closed, a key is the window's", SettingsKeyAction.NONE, policy.keyAction(Key.Escape))
        policy.openAt()
        assertTrue(policy.open)
        assertEquals(SettingsKeyAction.CLOSE, policy.keyAction(Key.Escape))
        assertTrue(policy.press(Key.Escape))
        assertFalse(policy.open)
    }

    @Test
    fun `escape cancels the reset confirmation before it clears search or closes settings`() {
        val policy = DesktopSettingsState(store())
        policy.openAt(DesktopSettingSection.FILES)
        policy.search("backup")
        policy.confirmingSettingsReset = true
        assertEquals(SettingsKeyAction.NONE, policy.keyAction(Key.Tab))
        assertTrue(policy.press(Key.Escape))
        assertFalse(policy.confirmingSettingsReset)
        assertEquals("backup", policy.query)
        assertTrue(policy.open)
    }

    /** The search is a filter with an `Esc` of its own: the first clears it, the second puts the page away. */
    @Test
    fun `escape clears the search before it closes the surface`() {
        val policy = DesktopSettingsState(store())
        policy.openAt()
        policy.search("wintab")
        assertEquals(SettingsKeyAction.CLEAR_SEARCH, policy.keyAction(Key.Escape))

        assertTrue(policy.press(Key.Escape))
        assertEquals("", policy.query)
        assertTrue("clearing the field keeps the page up", policy.open)

        assertTrue(policy.press(Key.Escape))
        assertFalse("the second escape closes it", policy.open)
    }

    /** Nothing reaches the page while the surface covers it — with the field typing, the field has it. */
    @Test
    fun `the page's keys do not reach a page the surface covers`() {
        val policy = DesktopSettingsState(store())
        assertEquals(SettingsKeyAction.NONE, policy.keyAction(Key.G))

        policy.openAt()
        assertEquals(SettingsKeyAction.CAPTURE, policy.keyAction(Key.G))
        assertTrue("the surface takes the key", policy.press(Key.G))

        policy.typing = true
        assertEquals("a focused field is typing, not commanding", SettingsKeyAction.NONE, policy.keyAction(Key.G))
        assertFalse(policy.press(Key.G))
    }

    /** The field **finds** a section by an everyday word, and the page follows the list. */
    @Test
    fun `the search narrows the sections by a word the reader knows`() {
        val policy = DesktopSettingsState(store())
        policy.openAt()
        assertEquals(DesktopSettingSection.ORDERED, policy.sections)

        policy.typing = true
        policy.search("wintab")
        assertEquals(listOf(DesktopSettingSection.STYLUS), policy.sections)
        assertEquals("the page follows the list", DesktopSettingSection.STYLUS, policy.shownSection)

        policy.search("toolbar")
        assertEquals(listOf(DesktopSettingSection.APPEARANCE), policy.sections)

        policy.search("zzz")
        assertTrue("nothing matches, and the page says so", policy.sections.isEmpty())
        assertNull(policy.shownSection)
    }

    /**
     * The unified search filter stays active while browsing results and clears only when query is emptied.
     */
    @Test
    fun `the search filter stays active while browsing results until cleared`() {
        val policy = DesktopSettingsState(store())
        policy.openAt()
        policy.search("wintab")
        assertEquals(listOf(DesktopSettingSection.STYLUS), policy.sections)

        // Blurring the search field does not wipe the results while the word is still in the field
        policy.typing = false
        assertEquals(listOf(DesktopSettingSection.STYLUS), policy.sections)

        // Clearing query restores all sections
        policy.search("")
        assertEquals(DesktopSettingSection.ORDERED, policy.sections)
    }

    @Test
    fun `per-row reset and clear shortcuts persist cleanly`() {
        val policy = DesktopSettingsState(store())
        val first = ShortcutTable.entries.first()
        assertTrue("a fresh default store has no shortcut overrides", policy.shortcuts.isEmpty())
        policy.rebind(first.id, "Alt+Q")
        assertEquals("Alt+Q", policy.shortcuts[first.id])
        assertEquals("Alt+Q", ShortcutTable.key(policy.shortcutTable, first.id))
        policy.clearShortcut(first.id)
        assertEquals("", ShortcutTable.key(policy.shortcutTable, first.id))
        policy.resetShortcut(first.id)
        assertTrue(first.id !in policy.shortcuts)
        assertEquals(first.defaultKey, ShortcutTable.key(policy.shortcutTable, first.id))
    }

    @Test
    fun `the unified search finds shortcut commands and keys`() {
        val policy = DesktopSettingsState(store())
        policy.openAt(DesktopSettingSection.APPEARANCE)
        policy.search("fullscreen")
        assertTrue("Shortcuts matches when a command matches", DesktopSettingSection.SHORTCUTS in policy.sections)
        policy.search("")
        assertEquals("clearing search keeps the user's original section", DesktopSettingSection.APPEARANCE, policy.section)
    }

    @Test
    fun `matchingSections lights up area titles and newly indexed settings`() {
        val policy = DesktopSettingsState(store())
        val inputHits = com.mobixournal.desktop.settings.matchingSections(policy, "Input")
        assertTrue(DesktopSettingSection.STYLUS in inputHits)
        assertTrue(DesktopSettingSection.DIAL in inputHits)
        assertTrue(DesktopSettingSection.PALETTE_RING in inputHits)
        assertTrue(DesktopSettingSection.APPEARANCE in com.mobixournal.desktop.settings.matchingSections(policy, "focus"))
        assertTrue(DesktopSettingSection.FILES in com.mobixournal.desktop.settings.matchingSections(policy, "embed pdf"))
        assertTrue(DesktopSettingSection.FILES in com.mobixournal.desktop.settings.matchingSections(policy, "export"))
    }

    @Test
    fun `action notice clears on clearNotice and on section switch`() {
        val policy = DesktopSettingsState(store())
        policy.openAt(DesktopSettingSection.STYLUS)
        policy.noteChange("Updated")
        assertEquals("Updated", policy.lastActionNotice)
        policy.clearNotice()
        assertNull(policy.lastActionNotice)
        policy.noteChange("Again")
        policy.show(DesktopSettingSection.AUDIO)
        assertNull(policy.lastActionNotice)
    }

    @Test
    fun `the ring's positions survive a restart, and reset puts the automatic ring back`() {
        val file = File(temp.root, "ring.properties")
        val policy = DesktopSettingsState(DesktopSettings(file))
        assertEquals("a fresh window draws the automatic ring", RingContents.Auto, policy.ring.contents)

        policy.ring.chooseFace(0, RingFace.Tool(DesktopTool.ERASER))
        policy.ring.addPosition()

        val reopened = DesktopSettingsState(DesktopSettings(file))
        assertEquals(RingFace.Tool(DesktopTool.ERASER), reopened.ring.slots.first())
        assertTrue("the position that was added is there", reopened.ring.slots.size > 1)
        assertTrue(
            "and the ring is the reader's own, not the palette's",
            reopened.ring.contents is RingContents.Fixed,
        )

        reopened.ring.reset()
        assertEquals(RingContents.Auto, reopened.ring.contents)
        assertEquals(
            "the automatic ring is what the next window reads",
            RingContents.Auto,
            DesktopSettingsState(DesktopSettings(file)).ring.contents,
        )
    }

}
