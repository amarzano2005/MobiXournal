package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.OpenFailureCard
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.sheet.PageCanvas
import com.mobixournal.desktop.sheet.PageView
import com.mobixournal.desktop.sheet.number
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.PageSidebar
import com.mobixournal.desktop.shell.TabStrip
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.ToolGlyphCatalogue
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The desktop's half of the token guard (`ModernThemeTest` is the Android half).
 *
 * The window used to carry its own greys: `Color(0xFF141418)` for the bands, `0xFF2A2A31` for a
 * selected tab, `0xFF60A5FA` for the accent — numbers that no doc mentioned and that had already
 * drifted from the app's. Two things are now enforced:
 *
 *  1. **One source.** `DesignTokens` (plain Kotlin, `mobix-core`) holds the documented values,
 *     `DesktopTheme` turns them into Compose types, and this test re-reads the JSON block in
 *     `docs/ui-modernization.md` so a token cannot move in code without moving in the doc.
 *  2. **No palette in the canvas's own code.** Every chrome file draws from [DesktopTheme]; a
 *     `Color(0x…)` literal creeping back into one of them fails the build by name.
 */
class DesktopThemeTest {

    @Test
    fun `tokens match the documented json block`() {
        val doc = File(repoRoot(), "docs/ui-modernization.md")
        assertTrue("docs/ui-modernization.md must exist", doc.isFile)
        val match = Regex("""(?s)## Design token specification.*?```json\s*(.*?)\s*```""")
            .find(doc.readText())
        assertNotNull("the token JSON block must be present", match)
        val json = match!!.groupValues[1]

        fun string(key: String): String =
            Regex("""\"$key\"\s*:\s*\"([^\"]+)\"""").find(json)?.groupValues?.get(1)
                ?: error("key $key missing from the doc's token json")

        fun number(key: String): Double =
            Regex("""\"$key\"\s*:\s*([0-9.]+)""").find(json)?.groupValues?.get(1)?.toDouble()
                ?: error("key $key missing from the doc's token json")

        assertEquals(DesignTokens.GLASS_DARK_RAW, string("glassDark"))
        assertEquals(DesignTokens.GLASS_LIGHT_RAW, string("glassLight"))
        assertEquals(DesignTokens.HAIRLINE_BORDER_RAW, string("hairlineBorder"))
        assertEquals(DesignTokens.FLOATING_PANEL_ALPHA_RAW, number("floatingPanelAlpha").toString())
        assertEquals(DesignTokens.PANEL_CORNER_RADIUS_DP, number("panelCornerRadiusDp").toInt())
        assertEquals(DesignTokens.BLUR_RADIUS_DP, number("blurRadiusDp").toInt())
        assertEquals(DesignTokens.CAPSULE_CORNER_RADIUS_DP, number("capsuleCornerRadiusDp").toInt())
        assertEquals(DesignTokens.COMPACT_BUTTON_SIZE_DP, number("compactButtonSizeDp").toInt())
        assertEquals(DesignTokens.COMPACT_ACTION_HEIGHT_DP, number("compactActionHeightDp").toInt())
        assertEquals(DesignTokens.HAIRLINE_STROKE_WIDTH_DP, number("hairlineStrokeWidthDp"), 1e-4)

        // The raised glass: the lift under a band and a capsule, and the chrome's own ink.
        assertEquals(DesignTokens.BAND_SHADOW_DP, number("bandShadowDp").toInt())
        assertEquals(DesignTokens.CAPSULE_SHADOW_DP, number("capsuleShadowDp").toInt())
        assertEquals(DesignTokens.CHROME_INK_DARK_RAW, string("chromeInkDark"))
        assertEquals(DesignTokens.HOVER_SLOT_ALPHA, number("hoverSlotAlpha").toFloat(), 1e-4f)
        // The hover step is neutral ink lift over the Classic GTK3 chrome.
        assertEquals(DesignTokens.DESKTOP_HOVER_DARK_ALPHA, DesktopTheme.hoverSlot.alpha, 0.005f)
        assertEquals(0xFF / 255f, DesktopTheme.hoverSlot.red, 1e-4f)

        // The instrument both shells lay on the sheet: one amber, and one wash alpha. Reading the token
        // back is what keeps the window's overlay from picking a second amber (`CanvasChrome.GUIDE_COLOR`
        // is the tablet's name for the same number).
        assertEquals(
            "the guide wears the shared amber",
            DesktopTheme.tokenColour(DesignTokens.GUIDE_RGB),
            DesktopTheme.guide,
        )
        // Compose packs alpha to 8 bits, so 0x22 of 255 comes back as 34/255.
        assertEquals(DesignTokens.GUIDE_FILL_ALPHA / 255f, DesktopTheme.guideFill.alpha, 0.005f)
        assertEquals(DesktopTheme.guide.red, DesktopTheme.guideFill.red, 1e-6f)
        assertEquals(DesktopTheme.guide.blue, DesktopTheme.guideFill.blue, 1e-6f)

        // The rail both shells draw: one capsule, one lane, one slot corner, one glyph grid.
        assertEquals(DesignTokens.RAIL_CAPSULE_WIDTH_DP, number("railCapsuleWidthDp").toInt())
        assertEquals(DesignTokens.RAIL_LANE_PADDING_DP, number("railLanePaddingDp").toInt())
        assertEquals(DesignTokens.RAIL_LANE_WIDTH_DP, number("railLaneWidthDp").toInt())
        assertEquals(DesignTokens.RAIL_OUTER_PADDING_DP, number("railOuterPaddingDp").toInt())
        assertEquals(DesignTokens.RAIL_SLOT_CORNER_RADIUS_DP, number("railSlotCornerRadiusDp").toInt())
        assertEquals(DesignTokens.HEADER_CONTROL_SIZE_DP, number("headerControlSizeDp").toInt())
        assertEquals(DesignTokens.TOOL_GLYPH_GRID, number("toolGlyphGrid").toFloat(), 1e-4f)
        assertEquals(
            DesignTokens.TOOL_GLYPH_STROKE_UNITS,
            number("toolGlyphStrokeUnits").toFloat(),
            1e-4f,
        )
        assertEquals(DesignTokens.SPRING_STIFFNESS, number("springStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.SPRING_DAMPING, number("springDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.FADE_TRANSITION_MS, number("fadeTransitionMs").toInt())

        // Shared desktop flat-workstation and section-motion tokens.
        assertEquals(DesignTokens.DESKTOP_RAIL_WIDTH_DP, number("desktopRailWidthDp").toInt())
        assertEquals(DesignTokens.DESKTOP_RIBBON_HEIGHT_DP, number("desktopRibbonHeightDp").toInt())
        assertEquals(DesignTokens.DESKTOP_HEADER_BUTTON_DP, number("desktopHeaderButtonDp").toInt())
        assertEquals(DesignTokens.DESKTOP_CONTROL_CORNER_DP, number("desktopControlCornerDp").toInt())
        assertEquals(DesignTokens.DESKTOP_POPUP_CORNER_RADIUS_DP, number("desktopPopupCornerRadiusDp").toInt())
        assertEquals(DesignTokens.DESKTOP_POPUP_ROW_HEIGHT_DP, number("desktopPopupRowHeightDp").toInt())
        assertEquals(DesignTokens.DESKTOP_HOVER_DARK_ALPHA, number("desktopHoverDarkAlpha").toFloat(), 1e-4f)
        assertEquals(DesignTokens.SectionMotion.SIZE_MS, number("sizeMs").toInt())
        assertEquals(DesignTokens.SectionMotion.COLLAPSE_MS, number("collapseMs").toInt())
        assertEquals(DesignTokens.SectionMotion.FADE_IN_MS, number("sectionFadeInMs").toInt())
        assertEquals(DesignTokens.SectionMotion.FADE_OUT_MS, number("sectionFadeOutMs").toInt())
        assertEquals(DesignTokens.DesktopMotion.FADE_IN_MS, number("desktopFadeInMs").toInt())
        assertEquals(DesignTokens.DesktopMotion.FADE_OUT_MS, number("desktopFadeOutMs").toInt())
        assertEquals(DesignTokens.DesktopMotion.EXIT_HOLD_MS, number("desktopExitHoldMs").toInt())

        // The glass' arrival: the same numbers the tablet's panels move by.
        assertEquals(DesignTokens.GlassMotion.START_SCALE, number("startScale").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.POPOVER_SLIDE_DP, number("popoverSlideDp").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.OPEN_DAMPING_RATIO, number("openDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.OPEN_STIFFNESS, number("openStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.FADE_IN_MS, number("fadeInMs").toInt())
        assertEquals(DesignTokens.GlassMotion.CLOSE_DAMPING_RATIO, number("closeDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.CLOSE_STIFFNESS, number("closeStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.FADE_OUT_MS, number("fadeOutMs").toInt())
        assertEquals(DesignTokens.GlassMotion.EXIT_HOLD_MS, number("exitHoldMs").toInt())
        assertEquals(DesignTokens.GlassMotion.SHEET_START_SCALE, number("sheetStartScale").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.SHEET_SLIDE_DP, number("sheetSlideDp").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.SHEET_OPEN_DAMPING_RATIO, number("sheetOpenDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.SHEET_OPEN_STIFFNESS, number("sheetOpenStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.SHEET_FADE_IN_MS, number("sheetFadeInMs").toInt())
        assertEquals(DesignTokens.GlassMotion.SHEET_CLOSE_DAMPING_RATIO, number("sheetCloseDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.SHEET_CLOSE_STIFFNESS, number("sheetCloseStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.SHEET_FADE_OUT_MS, number("sheetFadeOutMs").toInt())
        assertEquals(DesignTokens.GlassMotion.DIALOG_START_SCALE, number("dialogStartScale").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.DIALOG_SLIDE_DP, number("dialogSlideDp").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.DIALOG_OPEN_DAMPING_RATIO, number("dialogOpenDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.DIALOG_OPEN_STIFFNESS, number("dialogOpenStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.DIALOG_FADE_IN_MS, number("dialogFadeInMs").toInt())
        assertEquals(DesignTokens.GlassMotion.DIALOG_CLOSE_DAMPING_RATIO, number("dialogCloseDamping").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.DIALOG_CLOSE_STIFFNESS, number("dialogCloseStiffness").toFloat(), 1e-4f)
        assertEquals(DesignTokens.GlassMotion.DIALOG_FADE_OUT_MS, number("dialogFadeOutMs").toInt())
    }

    @Test
    fun `the window's colours are the tokens, not colours of their own`() {
        val tolerance = 0.005f
        assertEquals(0x2E / 255f, DesktopTheme.glass.red, tolerance)
        assertEquals(0x2E / 255f, DesktopTheme.glass.green, tolerance)
        assertEquals(0x2E / 255f, DesktopTheme.glass.blue, tolerance)
        assertEquals("chrome surface is opaque", 1f, DesktopTheme.glass.alpha, tolerance)

        assertEquals(0x22 / 255f, DesktopTheme.desk.red, tolerance)
        assertEquals(0x22 / 255f, DesktopTheme.desk.green, tolerance)
        assertEquals(0x22 / 255f, DesktopTheme.desk.blue, tolerance)

        assertEquals(0x25 / 255f, DesktopTheme.bandAlt.red, tolerance)
        assertEquals(0x22 / 255f, DesktopTheme.headerBand.red, tolerance)
        assertEquals(0x52 / 255f, DesktopTheme.titleSearchBorder.red, tolerance)
        assertEquals(0x2E / 255f, DesktopTheme.floating.red, tolerance)
        assertEquals("a floating surface is opaque too", 1f, DesktopTheme.floating.alpha, tolerance)
        assertEquals("and the panel is that same tone", DesktopTheme.panel, DesktopTheme.floating)

        // Classic GTK3 surface ladder: field < desk < alt < band <= raised control.
        assertTrue(DesktopTheme.panelField.red < DesktopTheme.desk.red)
        assertTrue(DesktopTheme.desk.red < DesktopTheme.bandAlt.red)
        assertTrue(DesktopTheme.bandAlt.red < DesktopTheme.glass.red)
        assertTrue(DesktopTheme.glass.red < DesktopTheme.control.red)
        assertEquals(0x3A / 255f, DesktopTheme.control.red, tolerance)
        assertEquals(0x21 / 255f, DesktopTheme.panelField.red, tolerance)
        assertEquals("property bar matches primary chrome", DesktopTheme.glass, DesktopTheme.propBar)
        assertEquals("workspace perimeter matches primary chrome", DesktopTheme.glass, DesktopTheme.sidebarBand)
        assertEquals("active tab matches primary chrome", DesktopTheme.glass, DesktopTheme.tabActive)
        assertEquals("settings panel matches primary chrome", DesktopTheme.glass, DesktopTheme.settingsPanel)
        assertEquals("the resting chip is opaque too", 1f, DesktopTheme.tabFillResting.alpha, tolerance)
        assertEquals("and it is the tab's own fill", DesktopTheme.tabFill, DesktopTheme.tabFillResting)

        assertEquals(0x4A / 255f, DesktopTheme.accent.red, tolerance)
        assertEquals(0x86 / 255f, DesktopTheme.accent.green, tolerance)
        assertEquals(0xD4 / 255f, DesktopTheme.accent.blue, tolerance)
        assertEquals(0xFF / 255f, DesktopTheme.onAccent.red, tolerance)
        assertEquals(0xE2 / 255f, DesktopTheme.chromeInk.red, tolerance)

        // WCAG AA contrast for muted ink on primary dark surface (#8F8F8F on #2E2E2E >= 4.5:1).
        val mutedLum = relativeLuminance(DesktopTheme.inkMuted)
        val bandLum = relativeLuminance(DesktopTheme.glass)
        val contrast = (maxOf(mutedLum, bandLum) + 0.05) / (minOf(mutedLum, bandLum) + 0.05)
        assertTrue("dark muted ink contrast ($contrast) must be >= 4.5", contrast >= 4.5)
    }

    private fun relativeLuminance(color: androidx.compose.ui.graphics.Color): Double {
        fun lin(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(color.red) + 0.7152 * lin(color.green) + 0.0722 * lin(color.blue)
    }

    @Test
    fun `the window's geometry is the tokens`() {
        assertEquals(CornerSize(DesignTokens.PANEL_CORNER_RADIUS_DP.dp), DesktopTheme.panelShape.topStart)
        assertEquals(CornerSize(DesignTokens.CAPSULE_CORNER_RADIUS_DP.dp), DesktopTheme.capsuleShape.topStart)
        // A flat header is the shared 40 dp: a 28 dp button with air above and below it.
        assertEquals(DesignTokens.HEADER_HEIGHT_DP.dp, DesktopTheme.headerHeight)
        assertEquals(
            CornerSize(DesignTokens.DESKTOP_CONTROL_CORNER_DP.dp),
            DesktopTheme.controlShape.topStart,
        )
        assertEquals(
            CornerSize(DesignTokens.DESKTOP_POPUP_CORNER_RADIUS_DP.dp),
            DesktopTheme.surfaceShape.topStart,
        )
        assertEquals("a header glyph is drawn at the 20 dp it has to read at", 20.dp, DesktopTheme.headerGlyphSize)
        assertEquals(DesignTokens.DESKTOP_STATUS_HEIGHT_DP.dp, DesktopTheme.statusHeight)
        assertEquals(DesignTokens.GLYPH_STROKE_DP, DesktopTheme.glyphStroke.value, 1e-4f)
        assertEquals(DesignTokens.PAGE_SHADOW_DP.dp, DesktopTheme.pageShadow)
        assertEquals("a flat band casts no shadow", 0.dp, DesktopTheme.bandShadow)
        assertEquals(DesignTokens.CAPSULE_SHADOW_DP.dp, DesktopTheme.capsuleShadow)
        assertEquals(DesignTokens.RAIL_CAPSULE_WIDTH_DP.dp, DesktopTheme.railCapsuleWidth)
        assertEquals(DesignTokens.RAIL_LANE_WIDTH_DP.dp, DesktopTheme.railLaneWidth)
        assertEquals(DesignTokens.RAIL_LANE_PADDING_DP.dp, DesktopTheme.railLanePadding)
        assertEquals(DesignTokens.RAIL_OUTER_PADDING_DP.dp, DesktopTheme.railOuterPadding)
        assertEquals(DesignTokens.RAIL_SLOT_CORNER_RADIUS_DP.dp, DesktopTheme.railSlotRadius)
        assertEquals(DesignTokens.HEADER_CONTROL_SIZE_DP.dp, DesktopTheme.headerControlSize)
        assertEquals("desktop glyph ink is calm #E2E2E2", 1f, DesktopTheme.chromeInk.alpha, 1e-4f)
        assertEquals(0xE2 / 255f, DesktopTheme.chromeInk.red, 0.005f)
        assertEquals(0xE2 / 255f, DesktopTheme.chromeInk.green, 0.005f)
        assertEquals(0xE2 / 255f, DesktopTheme.chromeInk.blue, 0.005f)
    }

    /** The window sets Inter, and the three weights travel with the module (no OS font guess). */
    @Test
    fun `inter ships with the module`() {
        for (weight in listOf("regular", "medium", "bold")) {
            val resource = DesktopThemeTest::class.java.getResource("/fonts/inter_$weight.ttf")
            assertNotNull("desktop/src/main/resources/fonts/inter_$weight.ttf is missing", resource)
        }
        assertEquals("tabular figures", "tnum", DesktopTheme.numeric.fontFeatureSettings)
        assertEquals(DesktopTheme.inter, DesktopTheme.numeric.fontFamily)
    }

    /**
     * **Every** Material role is Inter, not just the window's named styles: a `Text` that names no style
     * reads the theme's own typography, and a role left at the framework's default face made the window
     * mix two typefaces — which is what made the PC's text look unlike the tablet's.
     */
    @Test
    fun `the theme's type scale is the tablet's, in Inter`() {
        val scale = DesktopTheme.typography
        val roles = listOf(
            scale.displayLarge, scale.displayMedium, scale.displaySmall,
            scale.headlineLarge, scale.headlineMedium, scale.headlineSmall,
            scale.titleLarge, scale.titleMedium, scale.titleSmall,
            scale.bodyLarge, scale.bodyMedium, scale.bodySmall,
            scale.labelLarge, scale.labelMedium, scale.labelSmall,
        )
        for (role in roles) {
            assertEquals("a Material role kept the framework's face", DesktopTheme.inter, role.fontFamily)
        }
        // The window's roles are the flat scale's own sizes: 13 sp for prose and neutral group headings,
        // 12 sp for labels/figures/fields/tabs, 11 sp for eyebrows, 16 sp for inspector titles, 18 sp for panel titles.
        assertEquals(12.sp, DesktopTheme.label.fontSize)
        assertEquals(12.sp, DesktopTheme.numeric.fontSize)
        assertEquals(12.sp, DesktopTheme.tab.fontSize)
        assertEquals(12.sp, DesktopTheme.field.fontSize)
        assertEquals(13.sp, DesktopTheme.body.fontSize)
        assertEquals(13.sp, DesktopTheme.heading.fontSize)
        assertEquals(15.sp, DesktopTheme.subtitle.fontSize)
        assertEquals(16.sp, DesktopTheme.inspectorTitle.fontSize)
        assertEquals(18.sp, DesktopTheme.title.fontSize)
        assertEquals(11.sp, DesktopTheme.eyebrow.fontSize)
        assertNotEquals(
            "a weight the family does not ship is not asked for",
            androidx.compose.ui.text.font.FontWeight.SemiBold,
            DesktopTheme.tab.fontWeight,
        )
    }

    /**
     * No chrome colour of its own — the sweep [ColorContractGuardTest] runs on the Android side, over
     * **every** desktop source file except `DesktopTheme.kt`.
     */
    @Test
    fun `no chrome file paints a colour of its own`() {
        val offenders = mutableListOf<String>()
        for (file in desktopSources()) {
            if (file.name == "DesktopTheme.kt") continue
            for ((index, line) in file.readLines().withIndex()) {
                val code = line.substringBefore("//")
                if (code.contains("Color(0x") || code.contains("Color(0f")) {
                    offenders += "${file.name}:${index + 1} ${line.trim()}"
                }
            }
        }
        assertTrue(
            "these lines carry a palette the tokens do not name — read DesktopTheme instead: " +
                offenders.joinToString("; "),
            offenders.isEmpty(),
        )
    }

    /**
     * The window's tool glyphs are the tablet's, by identity.
     *
     * `ToolGlyphCatalogue` is the one definition; a tool added to the window without a catalogue entry
     * does not compile (the `when` in `DesktopTool.glyph` is exhaustive), and two tools sharing one
     * picture would be a copy-paste bug the eye might not catch.
     */
    @Test
    fun `every tool draws a dedicated desktop glyph of its own`() {
        val glyphs = DesktopTool.entries.map {
            with(com.mobixournal.desktop.glyphs.DesktopToolGlyph::class) {
                com.mobixournal.desktop.glyphs.desktopToolGlyphArt(it.glyph.let { g ->
                    com.mobixournal.desktop.glyphs.DesktopToolGlyph.valueOf(g.name)
                })
            }
        }
        val names = DesktopTool.entries.map { it.glyph }
        assertEquals("two tools draw the same glyph", names.size, names.toSet().size)
        for (art in glyphs) {
            assertTrue("every desktop tool glyph has art", art.parts.isNotEmpty())
        }
    }

    /**
     * No Material icon in the window.
     *
     * The desktop chrome draws its own monoline art (`docs/ui-modernization.md`), and the toolbars draw
     * the shared catalogue. A `material.icons` import creeping back in is the first step towards the two
     * shells' toolbars drifting apart again, so it fails here by name.
     */
    @Test
    fun `the window imports no Material icon`() {
        val offenders = mutableListOf<String>()
        desktopSources()
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    if (line.contains("androidx.compose.material.icons")) {
                        offenders += "${file.name}:${index + 1} ${line.trim()}"
                    }
                }
            }
        assertTrue("Material icons in the window: ${offenders.joinToString("; ")}", offenders.isEmpty())
    }

    /** The theme itself must read the tokens, not repeat them. */
    @Test
    fun `the theme is built from tokens`() {
        val theme = desktopSource("DesktopTheme.kt")
        val text = theme.readText()
        assertTrue("DesktopTheme must read DesignTokens", text.contains("import com.mobixournal.design.DesignTokens"))
        assertFalse(
            "DesktopTheme must not hard-code a palette of its own",
            text.contains("Color(0x"),
        )
    }

    /**
     * One file of the window's sources, wherever the theme packages put it.
     *
     * The window's code is split into topic packages (`docs/code-structure.md`), so a style test that named a
     * file by its old flat path would fail for the move rather than for the rule it is checking.
     */
    private fun desktopSource(name: String): File = desktopSources().firstOrNull { it.name == name }
        ?: error("no desktop source named $name")

    /** Every Kotlin source of the window, in every topic package. */
    private fun desktopSources(): List<File> =
        File(repoRoot(), "desktop/src/main/java/com/mobixournal/desktop")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }
}
