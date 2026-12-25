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
 * Classic GTK3 document tab bar: sits beneath the 2-row toolbar on `bandAlt`, draws the active tab in
 * `tabActive` with zero accent pixels when clean, and lights up an accent dot only when dirty.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopHeaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `clean active tab wears tabActive without accent pixels and bandAlt outside`() {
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
            DesktopTheme.bandAlt.toArgb() and 0xFFFFFF,
            image.getRGB(width - 20, height / 2) and 0xFFFFFF,
        )
        assertEquals(
            DesktopTheme.tabActive.toArgb() and 0xFFFFFF,
            image.getRGB(40, 6) and 0xFFFFFF,
        )
        val accentRgb = DesktopTheme.accent.toArgb() and 0xFFFFFF
        var accentPixels = 0
        for (x in 0 until width) {
            for (y in 0 until height) {
                if ((image.getRGB(x, y) and 0xFFFFFF) == accentRgb) accentPixels++
            }
        }
        assertEquals("clean active tab carries zero accent pixels", 0, accentPixels)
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
            for (y in 0 until height) {
                if ((image.getRGB(x, y) and 0xFFFFFF) == accentRgb) accentPixels++
            }
        }
        assertTrue("dirty tab displays accent dot ($accentPixels px)", accentPixels > 10)
    }

    private fun twoPages(): File = temp.newFile("header.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
    }
}
