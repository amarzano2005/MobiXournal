package com.mobixournal.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.desktopSurfaceFade
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.rememberDesktopScrimAlpha
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pixel verification for `DesignTokens.DesktopMotion` (Option A):
 *
 * - Surfaces fade strictly in alpha (`80 ms` in / `60 ms` out) with **zero scale and zero slide**.
 * - Modal scrims start at `0f` on frame 0 and fade smoothly in sync with the card.
 * - [GlassPresence] holds closing surfaces for `EXIT_HOLD_MS` (`70 ms`) while fading out, then releases.
 */
class GlassMotionTest {

    private val viewportWidth = 260
    private val viewportHeight = 200
    private val panelWidth = 200
    private val panelHeight = 120

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun thePanelFadesInAtFullSizeWithNoScaleOrSlide() {
        val scene = scene { Box(Modifier.size(panelWidth.dp, panelHeight.dp).fadedSurface()) }
        try {
            val centreX = viewportWidth / 2
            val centreY = viewportHeight / 2
            val edgeY = centreY - panelHeight / 2 + 1
            val outsideY = centreY - panelHeight / 2 - 2

            val opening = frame(scene, 0)
            val early = advance(scene, to = 32)

            assertEquals(
                "at t=0 the panel is transparent",
                0xFFFFFF,
                opening.getRGB(centreX, centreY) and 0xFFFFFF,
            )

            val settledFill = DesktopTheme.panel.toArgb() and 0xFFFFFF
            assertTrue(
                "32 ms in, the panel is fading in at centre: ${Integer.toHexString(early.getRGB(centreX, centreY))}",
                luminance(early.getRGB(centreX, centreY)) > luminance(settledFill) &&
                    luminance(early.getRGB(centreX, centreY)) < 255,
            )
            assertEquals(
                "no scale or slide: outer edge fades in sync with centre at 32 ms",
                early.getRGB(centreX, centreY) and 0xFFFFFF,
                early.getRGB(centreX, edgeY) and 0xFFFFFF,
            )
            assertEquals(
                "nothing is painted outside final bounds",
                0xFFFFFF,
                early.getRGB(centreX, outsideY) and 0xFFFFFF,
            )

            val settled = advance(scene, to = DesignTokens.DesktopMotion.FADE_IN_MS + 64L)
            assertTrue(
                "by fade completion the panel reaches its opaque fill",
                channelDistance(settled.getRGB(centreX, centreY) and 0xFFFFFF, settledFill) <= 2,
            )
            assertEquals(
                "settled frame stays cleanly inside its exact bounds",
                0xFFFFFF,
                settled.getRGB(centreX, outsideY) and 0xFFFFFF,
            )
        } finally {
            scene.close()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun theScrimStartsTransparentAndFadesInSynchronized() {
        val scene = scene {
            val scrimAlpha = rememberDesktopScrimAlpha(closing = false)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrimAlpha)))
        }
        try {
            val opening = frame(scene, 0)
            assertEquals(
                "on frame 0 the scrim must start transparent instead of snapping opaque",
                0xFFFFFF,
                opening.getRGB(10, 10) and 0xFFFFFF,
            )

            val mid = advance(scene, to = 32)
            val midLum = luminance(mid.getRGB(10, 10))
            assertTrue("mid-fade scrim ($midLum) is partially dimmed", midLum in 1..254)

            val settled = advance(scene, to = DesignTokens.DesktopMotion.FADE_IN_MS + 64L)
            assertEquals(
                "after fade-in the scrim reaches full target opacity",
                0x000000,
                settled.getRGB(10, 10) and 0xFFFFFF,
            )
        } finally {
            scene.close()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun theExitIsHeldAndThenReleased() {
        val visible = mutableStateOf(true)
        val scene = scene {
            GlassPresence(visible.value) { Box(Modifier.size(panelWidth.dp, panelHeight.dp).fadedSurface()) }
        }
        try {
            val centreX = viewportWidth / 2
            val centreY = viewportHeight / 2

            frame(scene, 0)
            val full = advance(scene, to = 200).getRGB(centreX, centreY)

            visible.value = false
            Snapshot.sendApplyNotifications()
            // 3-frame handoff: GlassPresence -> closing -> desktopSurfaceFade animateTo start (t=248);
            // at t=264 (playTime=16ms, before the 70ms wall-clock EXIT_HOLD_MS) the panel is mid-fade.
            val closing = advance(scene, to = 200L + 64L)
            assertTrue(
                "mid-exit the surface is still composed and fading out: ${Integer.toHexString(closing.getRGB(centreX, centreY))}",
                luminance(closing.getRGB(centreX, centreY)) > luminance(full),
            )

            Thread.sleep(DesignTokens.DesktopMotion.EXIT_HOLD_MS + 80L)
            val gone = advance(scene, to = 400)
            assertEquals(
                "after EXIT_HOLD_MS the surface is released",
                0xFFFFFF,
                gone.getRGB(centreX, centreY) and 0xFFFFFF,
            )
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun Modifier.fadedSurface(): Modifier = desktopSurfaceFade().glassSurface()

    @OptIn(ExperimentalComposeUiApi::class)
    private fun scene(panel: @Composable () -> Unit): ImageComposeScene =
        ImageComposeScene(viewportWidth, viewportHeight, Density(1f)) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.align(Alignment.Center)) { panel() }
            }
        }

    private var now = 0L

    private fun frame(scene: ImageComposeScene, millis: Long): BufferedImage {
        now = millis
        val image = scene.render(millis * 1_000_000L)
        val bytes = requireNotNull(image.encodeToData()?.bytes) { "Skia produced no PNG" }
        return ImageIO.read(ByteArrayInputStream(bytes))
    }

    private fun advance(scene: ImageComposeScene, to: Long): BufferedImage {
        var last = frame(scene, now)
        while (now < to) {
            last = frame(scene, minOf(now + FRAME_MS, to))
        }
        return last
    }

    private fun luminance(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun channelDistance(a: Int, b: Int): Int {
        fun channel(rgb: Int, shift: Int) = (rgb shr shift) and 0xFF
        return maxOf(
            kotlin.math.abs(channel(a, 16) - channel(b, 16)),
            kotlin.math.abs(channel(a, 8) - channel(b, 8)),
            kotlin.math.abs(channel(a, 0) - channel(b, 0)),
        )
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
