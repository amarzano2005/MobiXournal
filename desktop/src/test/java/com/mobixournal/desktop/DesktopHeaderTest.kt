package com.mobixournal.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.Header
import com.mobixournal.desktop.shell.TAB_BAR_HEIGHT
import com.mobixournal.format.mobix.SyntheticNotebook
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Flush 28 dp editor document tab bar (Hierarchy B): sits beneath the 2-row toolbar on
 * `sidebarBand`, fuses the active tab into `desk` with a `2 dp` top `accent` bar and no bottom
 * seam, and lights up an accent dot below the bar only when dirty.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopHeaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `clean active tab fuses into desk with top accent bar and sidebarBand outside`() {
        val tabs = DesktopTabs()
        tabs.open(DocumentLoader.load(twoPages()))

        val width = 900
        val height = TAB_BAR_HEIGHT.value.toInt()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            Header(
                tabs = tabs,
                onActivate = {},
                onClose = {},
                onMove = { _, _ -> },
                onNew = {},
            )
        }
        val png = try {
            Snapshot.sendApplyNotifications()
            requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
        } finally {
            scene.close()
        }
        File("build/desktop-render/header-actions.png").apply { parentFile?.mkdirs() }.writeBytes(png)
        val image = ImageIO.read(ByteArrayInputStream(png))

        assertEquals(
            DesktopTheme.sidebarBand.toArgb() and 0xFFFFFF,
            image.getRGB(width - 20, height / 2) and 0xFFFFFF,
        )
        assertEquals(
            DesktopTheme.sidebarBand.toArgb() and 0xFFFFFF,
            image.getRGB(width - 20, height - 1) and 0xFFFFFF,
        )
        assertEquals(
            DesktopTheme.accent.toArgb() and 0xFFFFFF,
            image.getRGB(40, 0) and 0xFFFFFF,
        )
        assertEquals(
            DesktopTheme.desk.toArgb() and 0xFFFFFF,
            image.getRGB(40, 10) and 0xFFFFFF,
        )
        assertEquals(
            "active tab bottom edge fuses into desk without a seam",
            DesktopTheme.desk.toArgb() and 0xFFFFFF,
            image.getRGB(40, height - 1) and 0xFFFFFF,
        )
        val accentRgb = DesktopTheme.accent.toArgb() and 0xFFFFFF
        var bodyAccentPixels = 0
        for (x in 0 until width) {
            for (y in 3 until height) {
                if ((image.getRGB(x, y) and 0xFFFFFF) == accentRgb) bodyAccentPixels++
            }
        }
        assertEquals("clean active tab carries zero accent pixels below the 2 dp top bar", 0, bodyAccentPixels)
    }

    @Test
    fun `dirty active tab displays the accent indicator dot`() {
        val tabs = DesktopTabs()
        val tab = tabs.open(DocumentLoader.load(twoPages()))
        tab.record(tab.document.snapshot())

        val width = 900
        val height = TAB_BAR_HEIGHT.value.toInt()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            Header(
                tabs = tabs,
                onActivate = {},
                onClose = {},
                onMove = { _, _ -> },
                onNew = {},
            )
        }
        val png = try {
            Snapshot.sendApplyNotifications()
            requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
        } finally {
            scene.close()
        }
        val image = ImageIO.read(ByteArrayInputStream(png))
        val accentRgb = DesktopTheme.accent.toArgb() and 0xFFFFFF
        var accentPixels = 0
        for (x in 0 until width) {
            for (y in 3 until height) {
                if ((image.getRGB(x, y) and 0xFFFFFF) == accentRgb) accentPixels++
            }
        }
        assertTrue("dirty tab displays accent dot below the top bar ($accentPixels px)", accentPixels > 10)
    }

    private fun twoPages(): File = temp.newFile("header.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
    }
}
