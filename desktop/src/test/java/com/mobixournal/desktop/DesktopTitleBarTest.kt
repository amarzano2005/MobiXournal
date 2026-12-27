package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.ui.geometry.Rect
import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.shell.TitleBarHitRegion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The numbers the native title bar is painted with: the band's **composite** colour and its Win32 spelling.
 *
 * The caption is the one surface in the window the system paints, so it cannot take the glass' alpha; what it
 * takes instead is the glass already composited over the desk. Two things must hold for the title bar not to
 * become a second material: the composite is a few units above black (it is the band over the true-black
 * desk, not the band's raw RGB), and `COLORREF` really is byte-reversed — `0xRRGGBB` in, `0x00BBGGRR` out,
 * which is the mistake that would paint a blue caption red.
 */
class DesktopTitleBarTest {

    @Test
    fun `the band's colour is the flat band token`() {
        val band = DesktopTheme.bandRgb
        // The flat contract's band, opaque: the caption is the band's own tone, not a composite — there
        // is no alpha left to composite (`docs/interface-contract.md` §1).
        assertEquals("the caption takes the band's tone", DesignTokens.DESKTOP_BAND_DARK_RGB, band)
        assertEquals("its red channel", 0x2E, (band shr 16) and 0xFF)
        assertEquals("its blue channel", 0x2E, band and 0xFF)
        assertEquals(
            "the window border matches the desktop desk",
            DesktopTheme.colourRef(DesignTokens.DESKTOP_DESK_DARK_RGB),
            DesktopTheme.deskColourRef,
        )
        assertEquals(
            "an opaque band with no alpha is the glass itself",
            DesignTokens.GLASS_DARK_RGB,
            DesktopTheme.blendRgb(DesignTokens.GLASS_DARK_RGB, 1f, DesignTokens.DESK_RGB),
        )
        assertEquals(
            "and a transparent band is the desk",
            DesignTokens.DESK_RGB,
            DesktopTheme.blendRgb(DesignTokens.GLASS_DARK_RGB, 0f, DesignTokens.DESK_RGB),
        )
    }

    /**
     * The caption is the **system's** again: hiding it left an empty 32 dp void above the flat header, and
     * took Snap Layouts, the window menu and the taskbar preview's title with it. The window names the
     * document instead, and DWM paints that caption in the band's own tone and ink.
     */
    @Test
    fun `the native caption is not suppressed`() {
        val source = File(root(), "shell/DesktopTitleBar.kt").readText()
        assertFalse("the title bar must draw its own caption text", source.contains("suppressTitleBarCaption"))
        assertFalse("and keep its window icon", source.contains("WTNCA_"))
    }

    @Test
    fun `a colour reaches Win32 in COLORREF order`() {
        assertEquals("#RRGGBB 0x123456 becomes 0x563412", 0x563412, DesktopTheme.colourRef(0x123456))
        assertEquals("black is black either way", 0, DesktopTheme.colourRef(DesignTokens.DESK_RGB))
        assertEquals(
            "the chrome ink is white either way",
            0xFFFFFF,
            DesktopTheme.colourRef(DesignTokens.CHROME_INK_DARK_RGB),
        )
    }

    @Test
    fun `the unified title bar uses headerBandRgb in dark and light themes`() {
        try {
            DesktopTheme.use(false)
            assertEquals(DesignTokens.DESKTOP_HEADER_DARK_RGB, DesktopTheme.headerBandRgb)
            assertEquals(0x222222, DesktopTheme.headerBandRgb)
            assertEquals(DesktopTheme.colourRef(0x222222), DesktopTheme.headerBandColourRef)
            assertEquals(0x52 / 255f, DesktopTheme.titleSearchBorder.red, 0.005f)

            DesktopTheme.use(true)
            assertEquals(DesignTokens.DESKTOP_HEADER_LIGHT_RGB, DesktopTheme.headerBandRgb)
            assertEquals(0xE4E4E4, DesktopTheme.headerBandRgb)
            assertEquals(DesktopTheme.colourRef(0xE4E4E4), DesktopTheme.headerBandColourRef)
            assertEquals(0xA8 / 255f, DesktopTheme.titleSearchBorder.red, 0.005f)
        } finally {
            DesktopTheme.use(false)
        }
    }

    @Test
    fun `hit region routes left and right clusters as client and center gap as native drag`() {
        val region = TitleBarHitRegion()
        assertFalse("empty rects stay draggable", region.isClient(10f, 10f))

        region.leftRect = Rect(8f, 4f, 260f, 28f)
        region.rightRect = Rect(880f, 4f, 1130f, 28f)

        assertTrue("left menus cluster is client", region.isClient(100f, 16f))
        assertTrue("right actions cluster is client", region.isClient(950f, 16f))
        assertFalse("center title gap stays draggable", region.isClient(540f, 16f))
        assertFalse("right native caption inset stays non-client", region.isClient(1200f, 16f))
        assertFalse("outside vertically stays draggable", region.isClient(100f, 30f))
        assertTrue("active menu forces client hit test", region.isClient(540f, 16f, forceClient = true))
    }

    /** `desktop/src/main/java/com/mobixournal/desktop`, found from wherever the test is run. */
    private fun root(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) {
                return File(dir, "desktop/src/main/java/com/mobixournal/desktop")
            }
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }
}
