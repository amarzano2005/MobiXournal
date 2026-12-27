package com.mobixournal.desktop

import com.mobixournal.desktop.glyphs.DesktopSettingsGlyph
import com.mobixournal.desktop.glyphs.desktopSettingsGlyphArt
import com.mobixournal.desktop.settings.DesktopSettingSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies dedicated desktop settings category glyphs stay complete and unique. */
class DesktopSettingsGlyphTest {

    private val sectionGlyph = mapOf(
        DesktopSettingSection.STYLUS to DesktopSettingsGlyph.STYLUS,
        DesktopSettingSection.DIAL to DesktopSettingsGlyph.DIAL,
        DesktopSettingSection.PALETTE_RING to DesktopSettingsGlyph.RING,
        DesktopSettingSection.PAGE to DesktopSettingsGlyph.PAGE,
        DesktopSettingSection.SHAPES_NAVIGATION to DesktopSettingsGlyph.FIGURES,
        DesktopSettingSection.APPEARANCE to DesktopSettingsGlyph.APPEARANCE,
        DesktopSettingSection.SHORTCUTS to DesktopSettingsGlyph.SHORTCUTS,
        DesktopSettingSection.FILES to DesktopSettingsGlyph.DOCUMENTS,
        DesktopSettingSection.AUDIO to DesktopSettingsGlyph.AUDIO,
        DesktopSettingSection.ABOUT to DesktopSettingsGlyph.ABOUT,
    )

    @Test
    fun `every section carries its dedicated desktop glyph and none repeats`() {
        val glyphs = DesktopSettingSection.entries.map { it.glyph }
        assertEquals(DesktopSettingSection.entries.size, glyphs.size)
        assertEquals(glyphs.size, glyphs.toSet().size)
        for (section in DesktopSettingSection.entries) {
            assertEquals(sectionGlyph.getValue(section), section.glyph)
            val art = desktopSettingsGlyphArt(section.glyph)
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
