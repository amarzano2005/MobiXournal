package com.mobixournal.desktop

import com.mobixournal.desktop.settings.DesktopSettingArea
import com.mobixournal.desktop.settings.DesktopSettingSection as Section
import org.junit.Assert.*
import org.junit.Test

class SettingsOrganizationTest {
    @Test fun everySectionAppearsOnceAndAreasFollowTheVisibleOrder() {
        assertEquals(Section.entries.toSet(), Section.ORDERED.toSet())
        assertEquals(Section.entries.size, Section.ORDERED.size)
        assertEquals(DesktopSettingArea.entries.toList(), Section.ORDERED.map { it.area }.distinct())
        for (area in DesktopSettingArea.entries) {
            val positions = Section.ORDERED.indices.filter { Section.ORDERED[it].area == area }
            assertEquals((positions.first()..positions.last()).toList(), positions)
        }
    }

    @Test fun workspaceSearchUsesTheSameOrderAsNavigation() {
        assertEquals(listOf(Section.WORKSPACE, Section.SHORTCUTS), Section.search("workspace"))
        assertEquals(Section.ORDERED, Section.search(""))
    }

    @Test fun severalWordsCanFindASettingRegardlessOfTheirOrder() {
        assertTrue(Section.INPUT in Section.search("pen pressure"))
        assertTrue(Section.INPUT in Section.search("  pressure   PEN "))
        assertTrue(Section.WORKSPACE in Section.search("dark theme"))
        assertTrue(Section.search("pressure nonexistent").isEmpty())
    }

    /**
     * The window's index is the tablet's index: its eight pages, minus **Focus mode**, in its three groups.
     *
     * A page the tablet splits in two is one page here (`Palette & Ring`, `Appearance & Toolbars`), and the
     * window's own Audio page sits inside **Files** where the tablet keeps its recordings, so the titles must
     * read word for word as they do on the tablet.
     */
    @Test fun theIndexIsTheTabletsPagesInItsThreeGroups() {
        assertEquals(
            listOf("Input", "Canvas", "Palette & Ring", "Appearance & Toolbars", "Shortcuts", "Files", "About"),
            Section.ORDERED.map { it.title },
        )
        assertEquals(listOf("Drafting", "Interface", "System"), DesktopSettingArea.entries.map { it.title })
        assertTrue("Focus mode has no bar on the window", Section.entries.none { it.title == "Focus mode" })
    }

    @Test fun penRingAndRecordingHaveTaskAppropriateHomes() {
        assertEquals(DesktopSettingArea.DRAFTING, Section.PALETTE_RING.area)
        assertEquals(DesktopSettingArea.SYSTEM, Section.FILES.area)
        assertTrue(Section.PALETTE_RING.summary.contains("ring"))
        assertTrue(Section.CANVAS.summary.contains("momentum"))
        assertTrue(Section.FILES.summary.contains("backup"))
    }
}
