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
        assertEquals(
            listOf(Section.PAGE, Section.SHAPES_NAVIGATION, Section.APPEARANCE, Section.SHORTCUTS),
            Section.search("workspace"),
        )
        assertEquals(Section.ORDERED, Section.search(""))
    }

    @Test fun severalWordsCanFindASettingRegardlessOfTheirOrder() {
        assertTrue(Section.STYLUS in Section.search("pen pressure"))
        assertTrue(Section.STYLUS in Section.search("  pressure   PEN "))
        assertTrue(Section.APPEARANCE in Section.search("dark theme"))
        assertTrue(Section.search("pressure nonexistent").isEmpty())
    }

    @Test fun theIndexUsesTheTenDesktopNativeSectionsInThreeGroups() {
        assertEquals(
            listOf(
                "Stylus & Tablet", "Wheel & Dial", "Palette & Ring",
                "Page & Paper", "Shapes & Navigation", "Appearance & Layout", "Shortcuts",
                "Files & Backup", "Audio", "About",
            ),
            Section.ORDERED.map { it.title },
        )
        assertEquals(listOf("Input", "Workspace", "System"), DesktopSettingArea.entries.map { it.title })
        assertTrue("Focus mode has no bar on the window", Section.entries.none { it.title == "Focus mode" })
    }

    @Test fun dialPageRingAndAudioHaveDedicatedHomes() {
        assertEquals(DesktopSettingArea.INPUT, Section.STYLUS.area)
        assertEquals(DesktopSettingArea.INPUT, Section.DIAL.area)
        assertEquals(DesktopSettingArea.INPUT, Section.PALETTE_RING.area)
        assertEquals(DesktopSettingArea.WORKSPACE, Section.PAGE.area)
        assertEquals(DesktopSettingArea.WORKSPACE, Section.SHAPES_NAVIGATION.area)
        assertEquals(DesktopSettingArea.WORKSPACE, Section.APPEARANCE.area)
        assertEquals(DesktopSettingArea.SYSTEM, Section.FILES.area)
        assertEquals(DesktopSettingArea.SYSTEM, Section.AUDIO.area)
        assertTrue(Section.PALETTE_RING.summary.contains("ring"))
        assertTrue(Section.FILES.summary.contains("backup"))
    }
}
