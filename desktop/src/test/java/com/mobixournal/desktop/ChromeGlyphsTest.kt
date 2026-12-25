package com.mobixournal.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.desktopChromeGlyphArt
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.svgPath
import com.mobixournal.desktop.glyphs.toDesktopChromeGlyph
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies the dedicated GTK-symbolic desktop chrome icon set and total separation from mobile catalogues. */
class ChromeGlyphsTest {

    @Test
    fun `every desktop chrome glyph has art and renders ink`() {
        for (glyph in DesktopChromeGlyph.entries) {
            val art = desktopChromeGlyphArt(glyph)
            assertTrue("$glyph must define at least one part", art.parts.isNotEmpty())
            val ink = renderInkPixels(glyph)
            assertTrue("$glyph must draw visible ink ($ink px)", ink > 12)
        }
    }

    @Test
    fun `every legacy ChromeGlyph name maps to a desktop icon`() {
        for (glyph in ChromeGlyph.entries) {
            val art = desktopChromeGlyphArt(glyph.toDesktopChromeGlyph())
            assertTrue("$glyph bridge must produce art", art.parts.isNotEmpty())
        }
    }

    @Test
    fun `desktop main sources import zero mobile glyph catalogues`() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }
        val desktopMain = File(root, "desktop/src/main/java/com/mobixournal/desktop")
        val forbidden = listOf("ChromeGlyphCatalogue", "ToolGlyphCatalogue", "SettingsGlyphCatalogue")
        val offenders = mutableListOf<String>()
        desktopMain.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                val code = line.substringBefore("//")
                if (code.trimStart().startsWith("import ") && forbidden.any { code.contains(it) }) {
                    offenders += "${file.relativeTo(desktopMain)}:${idx + 1} -> ${code.trim()}"
                }
            }
        }
        assertTrue("Desktop must stay completely separated from mobile glyph catalogues: $offenders", offenders.isEmpty())
    }

    @Test
    fun `undo and redo are distinct desktop glyphs`() {
        assertNotEquals(
            desktopChromeGlyphArt(DesktopChromeGlyph.UNDO),
            desktopChromeGlyphArt(DesktopChromeGlyph.REDO),
        )
    }

    @Test
    fun `arcs and relative segments land where the data says`() {
        val arc: Path = svgPath("M2 12 A10 10 0 0 1 12 2 Z")
        val bounds = arc.getBounds()
        assertEquals(12f, bounds.right, 0.2f)
        assertEquals(2f, bounds.left, 0.2f)
        assertEquals(2f, bounds.top, 0.2f)
        assertTrue(bounds.bottom >= 11.5f)

        val cubic: Path = svgPath("M4 4 c 0 8 8 8 8 0 V 4 z")
        val cubicBounds = cubic.getBounds()
        assertEquals(4f, cubicBounds.left, 0.01f)
        assertEquals(12f, cubicBounds.right, 0.01f)
        assertTrue(cubicBounds.bottom > 9f)
    }

    @Test(expected = IllegalStateException::class)
    fun `an unknown command is refused`() {
        svgPath("M0 0 K5 5")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun renderInkPixels(glyph: DesktopChromeGlyph): Int {
        val scene = ImageComposeScene(width = 32, height = 32, density = Density(1f)) {
            Box(Modifier.size(32.dp)) {
                Canvas(Modifier.size(32.dp)) { drawDesktopChromeGlyph(glyph, Color.Black) }
            }
        }
        val bytes = try {
            scene.render().encodeToData()?.bytes
        } finally {
            scene.close()
        }
        val image = ImageIO.read(requireNotNull(bytes).inputStream())
        return (0 until image.width).sumOf { x ->
            (0 until image.height).count { y -> (image.getRGB(x, y) ushr 24) != 0 }
        }
    }
}
