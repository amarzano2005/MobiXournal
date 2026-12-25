package com.mobixournal.desktop

import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.gtkBevelBorder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pixel checks for Classic GTK3 opaque bands, surface borders, and raised bevel controls. */
class ChromeMaterialRenderTest {

    private val width = 220
    private val height = 160

    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(
        name: String,
        under: Color = Color.White,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): BufferedImage {
        val png = ImageComposeScene(width, height, Density(1f)) {
            Box(Modifier.fillMaxSize().background(under)) {
                Canvas(Modifier.fillMaxSize()) { drawRect(under) }
                content()
            }
        }.use { scene ->
            val bytes = requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
            File("build/desktop-render/$name.png").apply { parentFile?.mkdirs() }.writeBytes(bytes)
            bytes
        }
        return ImageIO.read(ByteArrayInputStream(png))
    }

    @Test
    fun aBandCastsNoShadow() {
        val image = render("chrome-band-shadow") {
            Box(Modifier.width(220.dp).height(40.dp).bandSurface())
        }
        val justBelow = luminance(image.getRGB(width / 2, 41))
        val farBelow = luminance(image.getRGB(width / 2, height - 4))
        assertEquals("a flat band must not darken the surface under it: $justBelow vs $farBelow", farBelow, justBelow)
    }

    @Test
    fun aBandIsTheFlatSharedFill() {
        val image = render("chrome-band-flat") {
            Box(Modifier.width(220.dp).height(40.dp).bandSurface())
        }
        val upper = image.getRGB(width / 2, 10) and 0xFFFFFF
        val lower = image.getRGB(width / 2, 34) and 0xFFFFFF
        assertEquals("a band must not carry a gradient of its own", upper, lower)
        assertEquals("the fill is the Classic GTK3 band token", DesignTokens.DESKTOP_BAND_DARK_RGB, upper)
    }

    @Test
    fun aGtkSurfaceIsOpaqueWithACrispBorder() {
        val image = render("chrome-gtk-surface", under = Color.White) {
            Box(
                Modifier
                    .offset(60.dp, 40.dp)
                    .width(100.dp)
                    .height(80.dp)
                    .glassSurface(),
            )
        }
        val centre = image.getRGB(width / 2, 80) and 0xFFFFFF
        val topEdge = image.getRGB(width / 2, 40) and 0xFFFFFF
        assertEquals("opaque popup surface", DesignTokens.DESKTOP_SURFACE_DARK_RGB, centre)
        assertEquals("crisp GTK outer border", DesignTokens.DESKTOP_BORDER_DARK_RGB, topEdge)
    }

    @Test
    fun aRaisedBevelControlLightsItsTopInnerEdge() {
        val image = render("chrome-gtk-bevel", under = DesktopTheme.glass) {
            Box(
                Modifier
                    .offset(60.dp, 40.dp)
                    .width(100.dp)
                    .height(32.dp)
                    .background(DesktopTheme.control, DesktopTheme.controlShape)
                    .gtkBevelBorder(),
            )
        }
        val bevel = luminance(image.getRGB(width / 2, 41))
        val fill = luminance(image.getRGB(width / 2, 56))
        assertTrue("top bevel highlight ($bevel) must be brighter than fill ($fill)", bevel > fill + 4)
    }

    @Test
    fun theDeskStaysUntouchedAroundTheChrome() {
        val image = render("chrome-desk-clean", under = DesktopTheme.desk) {
            Box(Modifier.width(220.dp).height(40.dp).bandSurface())
        }
        val desk = DesktopTheme.desk.toArgb() and 0xFFFFFF
        val corner = image.getRGB(width - 2, height - 2) and 0xFFFFFF
        assertTrue(
            "the desk at the far corner must still be the desk: ${Integer.toHexString(corner)}",
            difference(corner, desk) <= 4,
        )
    }

    private fun luminance(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun difference(a: Int, b: Int): Int {
        fun channel(rgb: Int, shift: Int) = (rgb shr shift) and 0xFF
        return maxOf(
            kotlin.math.abs(channel(a, 16) - channel(b, 16)),
            kotlin.math.abs(channel(a, 8) - channel(b, 8)),
            kotlin.math.abs(channel(a, 0) - channel(b, 0)),
        )
    }

    private inline fun <T> ImageComposeScene.use(block: (ImageComposeScene) -> T): T =
        try {
            block(this)
        } finally {
            close()
        }
}
