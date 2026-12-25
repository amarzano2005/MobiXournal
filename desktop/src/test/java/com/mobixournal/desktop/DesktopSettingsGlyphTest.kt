package com.mobixournal.desktop

import com.mobixournal.desktop.glyphs.DesktopSettingsGlyph
import com.mobixournal.desktop.glyphs.desktopSettingsGlyphArt
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.glyphs.toDesktopSettingsGlyph
import com.mobixournal.desktop.settings.DesktopSettingSection
import com.mobixournal.design.SettingsGlyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies dedicated desktop settings category glyphs stay complete and unique. */
class DesktopSettingsGlyphTest {

    private val sectionGlyph = mapOf(
        DesktopSettingSection.INPUT to SettingsGlyph.STYLUS,
        DesktopSettingSection.CANVAS to SettingsGlyph.FIGURES,
        DesktopSettingSection.PALETTE_RING to SettingsGlyph.RING,
        DesktopSettingSection.WORKSPACE to SettingsGlyph.APPEARANCE,
        DesktopSettingSection.SHORTCUTS to SettingsGlyph.SHORTCUTS,
        DesktopSettingSection.FILES to SettingsGlyph.DOCUMENTS,
        DesktopSettingSection.ABOUT to SettingsGlyph.ABOUT,
    )

    @Test
    fun `every section carries its dedicated desktop glyph and none repeats`() {
        val glyphs = DesktopSettingSection.entries.map { it.glyph }
        assertEquals(DesktopSettingSection.entries.size, glyphs.size)
        assertEquals(glyphs.size, glyphs.toSet().size)
        for (section in DesktopSettingSection.entries) {
            assertEquals(sectionGlyph.getValue(section), section.glyph)
            val art = desktopSettingsGlyphArt(section.glyph.toDesktopSettingsGlyph())
            assertTrue("${section.title} desktop glyph must have >= 2 parts", art.parts.size >= 2)
        }
    }

    @Test
    fun `every desktop settings glyph has art`() {
        for (glyph in DesktopSettingsGlyph.entries) {
            val art = desktopSettingsGlyphArt(glyph)
            assertTrue("$glyph must have >= 2 parts", art.parts.size >= 2)
        }
    }
}
