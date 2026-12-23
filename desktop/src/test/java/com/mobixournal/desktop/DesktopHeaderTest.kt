package com.mobixournal.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.HEADER_CONTROL
import com.mobixournal.desktop.shell.HEADER_EDGE
import com.mobixournal.desktop.shell.Header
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
 * The Classic Workstation tab bar: sidebar toggle on the left, clean document tabs with a 2 dp bottom
 * accent bar on the active tab, and no duplicated Undo/Redo/Save/PDF buttons on the tab strip.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopHeaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `sidebar toggle fires from the left edge of the tab bar`() {
        val tabs = DesktopTabs()
        tabs.open(DocumentLoader.load(twoPages()))
        var toggles = 0
        val scene = ImageComposeScene(900, DesktopTheme.headerHeight.value.toInt(), Density(1f)) {
            Header(
                tabs = tabs,
                sidebarVisible = true,
                onActivate = {},
                onClose = {},
                onMove = { _, _ -> },
                onNew = {},
                onOpen = {},
                onSave = {},
                onSaveAs = {},
                onExportPdf = {},
                onExportSvg = {},
                onToggleSidebar = { toggles++ },
                onSettings = {},
                onUndo = {},
                onRedo = {},
            )
        }
        try {
            val x = HEADER_EDGE.value + HEADER_CONTROL.value / 2f
            val y = DesktopTheme.headerHeight.value / 2f
            tap(scene, x, y)
            assertEquals("sidebar toggle", 1, toggles)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `tab bar renders lifted header band, active tab accent bar, and sidebar glyph`() {
        val tabs = DesktopTabs()
        val tab = tabs.open(DocumentLoader.load(twoPages()))
        tab.record(tab.document.snapshot())

        val width = 900
        val height = DesktopTheme.headerHeight.value.toInt()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            Header(
                tabs = tabs,
                sidebarVisible = true,
                onActivate = {},
                onClose = {},
                onMove = { _, _ -> },
                onNew = {},
                onOpen = {},
                onSave = {},
                onSaveAs = {},
                onExportPdf = {},
                onExportSvg = {},
                onToggleSidebar = {},
                onSettings = {},
                onUndo = {},
                onRedo = {},
            )
        }
        val png = frame(scene)
        scene.close()
        File("build/desktop-render/header-actions.png").apply { parentFile?.mkdirs() }.writeBytes(png)
        val image = ImageIO.read(ByteArrayInputStream(png))

        // Right-hand empty region wears the lifted headerBand tone (no wireframe clutter).
        assertEquals(
            DesktopTheme.headerBand.toArgb() and 0xFFFFFF,
            image.getRGB(width - 20, height / 2) and 0xFFFFFF,
        )

        // Active tab wears the 2 dp accent indicator along its bottom edge.
        val accentRgb = DesktopTheme.accent.toArgb() and 0xFFFFFF
        var accentPixels = 0
        for (x in 40..220) {
            for (y in 0 until height) {
                if ((image.getRGB(x, y) and 0xFFFFFF) == accentRgb) accentPixels++
            }
        }
        assertTrue("active tab shows its bottom accent indicator ($accentPixels px)", accentPixels > 40)
    }

    @Test
    fun `sidebar toggle lights up with hover fill`() {
        val tabs = DesktopTabs()
        tabs.open(DocumentLoader.load(twoPages()))
        val width = 900
        val height = DesktopTheme.headerHeight.value.toInt()
        val centreX = HEADER_EDGE.value + HEADER_CONTROL.value / 2f
        val probeX = (HEADER_EDGE.value + 3f).toInt()
        val probeY = height / 2

        fun render(hovered: Boolean): Int {
            val scene = ImageComposeScene(width, height, Density(1f)) {
                Header(
                    tabs = tabs,
                    sidebarVisible = false,
                    onActivate = {},
                    onClose = {},
                    onMove = { _, _ -> },
                    onNew = {},
                    onOpen = {},
                    onSave = {},
                    onSaveAs = {},
                    onExportPdf = {},
                    onExportSvg = {},
                    onToggleSidebar = {},
                    onSettings = {},
                    onUndo = {},
                    onRedo = {},
                )
            }
            return try {
                if (hovered) scene.sendPointerEvent(PointerEventType.Enter, Offset(centreX, probeY.toFloat()))
                val image = ImageIO.read(ByteArrayInputStream(frame(scene)))
                image.getRGB(probeX, probeY) and 0xFFFFFF
            } finally {
                scene.close()
            }
        }

        val rest = render(hovered = false)
        val lit = render(hovered = true)
        assertTrue("hovering sidebar toggle changed nothing (#%06X)".format(rest), rest != lit)
    }

    private fun twoPages(): File = temp.newFile("header.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
    }

    private fun frame(scene: ImageComposeScene): ByteArray {
        Snapshot.sendApplyNotifications()
        return requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
    }

    private var clock = 1_000L

    private fun tap(scene: ImageComposeScene, x: Float, y: Float) {
        mouse(scene, PointerEventType.Press, x, y, clock)
        mouse(scene, PointerEventType.Release, x, y, clock + 32L, pressed = false)
        clock += 512L
    }

    private fun mouse(
        scene: ImageComposeScene,
        type: PointerEventType,
        x: Float,
        y: Float,
        time: Long,
        pressed: Boolean = true,
    ) {
        scene.sendPointerEvent(
            eventType = type,
            pointers = listOf(
                ComposeScenePointer(
                    id = PointerId(1),
                    position = Offset(x, y),
                    pressed = pressed,
                    type = PointerType.Mouse,
                    pressure = 1f,
                ),
            ),
            buttons = if (pressed) PointerButtons(isPrimaryPressed = true) else PointerButtons(),
            timeMillis = time,
        )
        Snapshot.sendApplyNotifications()
        scene.render()
    }
}
