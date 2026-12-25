package com.mobixournal.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.MenuBarMetrics
import com.mobixournal.desktop.shell.TAB_BAR_HEIGHT
import com.mobixournal.desktop.tools.TOOLBAR_TWO_ROW_HEIGHT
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
 * Verifies the Classic GTK3 horizontal top chrome layout: MenuBar (24 dp) + 2-row Toolbar (64 dp) +
 * Tab bar (30 dp) stacked cleanly above a full-width canvas with no vertical left tool rail.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopStripLayoutTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val width = 1000
    private val height = 700

    private val notebook: File by lazy {
        temp.newFile("strips.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(4)) }
    }

    private fun render(zoom: Float? = null): IntArray {
        val name = "layout-classic-2row${zoom?.let { "-z$it" } ?: ""}"
        val settings = DesktopSettings(File(temp.root, "$name.properties"))
        val state = DesktopShellState(settings)
        state.prefs.chooseNewDocumentFormat(DesktopNewDocumentFormat.MOBIX)
        state.open(notebook)
        state.toggleSidebar()
        if (zoom != null) {
            val tab = state.tabs.active!!
            tab.fit = FitMode.NONE
            tab.viewport = Viewport(zoom = zoom, offsetX = 0f, offsetY = 0f)
        }
        val scene = ImageComposeScene(width, height, Density(1f)) {
            DesktopShell(state = state, onOpenPicker = {})
        }
        return try {
            Snapshot.sendApplyNotifications()
            val png = scene.render().encodeToData()!!.bytes
            File("build/desktop-render/$name.png").apply { parentFile?.mkdirs() }.writeBytes(png)
            val image = ImageIO.read(ByteArrayInputStream(png))
            IntArray(image.width * image.height).also {
                image.getRGB(0, 0, image.width, image.height, it, 0, image.width)
            }
        } finally {
            scene.close()
            state.tabs.closeAll()
        }
    }

    @Test
    fun `classic 2-row toolbar and tab bar sit above a full-width sheet`() {
        val topChrome = MenuBarMetrics.height.value.toInt() +
            TOOLBAR_TWO_ROW_HEIGHT.value.toInt() +
            TAB_BAR_HEIGHT.value.toInt()
        val pixels = render(zoom = 2f)

        fun at(x: Int, y: Int) = pixels[y * width + x] and 0xFFFFFF
        fun isSheet(x: Int, y: Int) = (pixels[y * width + x] and 0xFF) >= 0xD0

        // Menu bar / toolbar / tab bar never let the zoomed sheet bleed through.
        assertTrue("menu bar hides sheet", !isSheet(width / 2, 2))
        assertTrue("toolbar row 1 hides sheet", !isSheet(width - 80, MenuBarMetrics.height.value.toInt() + 10))
        assertTrue("toolbar row 2 hides sheet", !isSheet(width - 80, MenuBarMetrics.height.value.toInt() + 44))
        assertTrue("tab bar hides sheet", !isSheet(width - 20, topChrome - 10))

        // Toolbar wears the GTK3 band colour on its empty gap; canvas starts right below topChrome.
        assertEquals(DesktopTheme.bandRgb, at(width - 4, MenuBarMetrics.height.value.toInt() + 44))
        assertTrue("sheet begins beneath the tab bar", isSheet(width / 2, topChrome + 24))

        // No vertical left tool rail: zoomed paper reaches the left canvas edge.
        assertTrue("canvas uses the left edge without a tool rail", isSheet(8, height / 2))
    }
}
