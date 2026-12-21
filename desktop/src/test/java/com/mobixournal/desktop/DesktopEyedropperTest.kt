package com.mobixournal.desktop

import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.mobixournal.desktop.ink.DesktopEyedropperState
import com.mobixournal.desktop.ink.samplePagePatch
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.ShortcutFamilies
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.sheet.PagePicture
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.WindowEscape
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopEyedropperTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `eyedropper state commits opaque argb and cancels cleanly`() {
        val eye = DesktopEyedropperState()
        var picked: Int? = null
        var cancelled = false
        eye.start(onPicked = { picked = it }, onCancelled = { cancelled = true })
        assertNotNull(eye.active)
        eye.commit(0x0012AB34)
        assertNull(eye.active)
        assertEquals(0xFF12AB34.toInt(), picked)
        assertTrue(!cancelled)

        eye.start(onPicked = { picked = it }, onCancelled = { cancelled = true })
        assertTrue(eye.cancel())
        assertNull(eye.active)
        assertTrue(cancelled)
    }

    @Test
    fun `WindowEscape cancels active eyedropper before other overlays`() {
        val state = DesktopShellState(DesktopSettings(temp.newFile("esc.properties")))
        var cancelled = false
        state.eyedropper.start(onPicked = {}, onCancelled = { cancelled = true })
        assertTrue(WindowEscape.keys(state))
        assertNull(state.eyedropper.active)
        assertTrue(cancelled)
    }

    @Test
    fun `shell command EYEDROPPER binds to I inside the Ink family`() {
        val table = ShortcutTable.defaults()
        assertEquals("I", table[ShellCommand.EYEDROPPER.name])
        assertEquals(ShellCommand.EYEDROPPER, ShortcutTable.command(table, "I"))
        val inkFamily = ShortcutFamilies.of(ShortcutTable.entries).first { it.title == "Ink" }
        assertTrue(inkFamily.entries.any { it.command == ShellCommand.EYEDROPPER })
    }

    @Test
    fun `samplePagePatch samples solid background and drawn stroke colours`() {
        val bgArgb = 0xFFFAF6EE.toInt()
        val strokeArgb = 0xFFD9261C.toInt()
        val stroke = Stroke(
            tool = Tool.PEN,
            color = strokeArgb,
            capStyle = "round",
            points = listOf(StrokePoint(50.0, 50.0, 12.0), StrokePoint(150.0, 50.0, 12.0)),
            uniformWidth = true,
            lineStyle = LineStyle.PLAIN,
        )
        val page = Page(
            width = 200.0,
            height = 200.0,
            background = Background.Solid(color = bgArgb, style = "plain"),
            layers = listOf(Layer(listOf(stroke), "Layer 1")),
        )
        val picture = PagePicture()
        val scopeSurface = org.jetbrains.skia.Surface.makeRasterN32Premul(200, 200)
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = androidx.compose.ui.text.font.createFontFamilyResolver(),
            defaultDensity = Density(1f),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        try {
            // Prime picture with one draw into a scratch CanvasDrawScope.
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                density = Density(1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = scopeSurface.canvas.asComposeCanvas(),
                size = androidx.compose.ui.geometry.Size(200f, 200f),
            ) {
                picture.draw(this, page, Viewport(0f, 0f, 1f), 1f, 1f, null, emptySet(), measurer)
            }
            val bgSample = samplePagePatch(page, picture, null, Viewport(0f, 0f, 1f), 1f, 1f, 20f, 180f)
            assertNotNull(bgSample)
            assertEquals(bgArgb, bgSample!!.argb)

            val strokeSample = samplePagePatch(page, picture, null, Viewport(0f, 0f, 1f), 1f, 1f, 100f, 50f)
            assertNotNull(strokeSample)
            assertEquals(strokeArgb, strokeSample!!.argb)
        } finally {
            picture.close()
            scopeSurface.close()
        }
    }
}
