package com.mobixournal.ui

import com.mobixournal.render.PageSizeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageBackgroundSettingsTest {

    @Test
    fun `sanitizeDefaultPageStyle accepts known styles and falls back otherwise`() {
        assertEquals("plain", sanitizeDefaultPageStyle("plain"))
        assertEquals("isograph", sanitizeDefaultPageStyle("isograph"))
        assertEquals(DEFAULT_PAGE_STYLE, sanitizeDefaultPageStyle("unknown_style"))
        assertEquals(DEFAULT_PAGE_STYLE, sanitizeDefaultPageStyle(null))
    }

    @Test
    fun `sanitizeDefaultPageRulingMm clamps finite values and handles non-finite`() {
        assertEquals(5.0, sanitizeDefaultPageRulingMm(5.0), 0.0001)
        assertEquals(1.0, sanitizeDefaultPageRulingMm(0.2), 0.0001)
        assertEquals(20.0, sanitizeDefaultPageRulingMm(99.0), 0.0001)
        assertEquals(DEFAULT_PAGE_RULING_MM, sanitizeDefaultPageRulingMm(Double.NaN), 0.0001)
    }

    @Test
    fun `defaultPageRulingConfig omits r1 for plain and formats pt for ruled styles`() {
        assertNull(defaultPageRulingConfig("plain", 5.0))
        assertEquals("r1=14.173", defaultPageRulingConfig("graph", 5.0))
        assertEquals("r1=19.843", defaultPageRulingConfig("lined", 7.0))
    }

    @Test
    fun `AppSettingsBackup round-trips default page background fields`() {
        val original = AppSettings(
            defaultPageWidthPt = 419.528,
            defaultPageHeightPt = 595.276,
            pageSizeUnit = PageSizeUnit.MM,
            defaultPageStyle = "dotted",
            defaultPageRulingMm = 7.0,
            defaultPageColor = 0xFFFAF6EE.toInt(),
        )
        val restored = AppSettingsBackup.fromJson(AppSettingsBackup.toJson(original))
        assertEquals("dotted", restored.defaultPageStyle)
        assertEquals(7.0, restored.defaultPageRulingMm, 0.0001)
        assertEquals(0xFFFAF6EE.toInt(), restored.defaultPageColor)
    }

    @Test
    fun `ruling spacings include 1 mm and custom tints compute contrasting lines`() {
        assertEquals(listOf(1.0, 2.0, 3.0, 5.0, 7.0, 10.0), PAGE_RULING_SPACINGS_MM)
        val darkTint = pageTintForColor(0xFF1A2230.toInt())
        assertEquals("custom", darkTint.id)
        assertEquals(0xFF394558.toInt(), darkTint.lineArgb)
        val lightTint = pageTintForColor(0xFFE8F4EA.toInt())
        assertEquals("custom", lightTint.id)
        assertEquals(0xFFB0BECE.toInt(), lightTint.lineArgb)
    }
}
