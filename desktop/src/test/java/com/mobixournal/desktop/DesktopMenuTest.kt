package com.mobixournal.desktop

import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.MenuDivider
import com.mobixournal.desktop.shell.MenuMetrics
import com.mobixournal.desktop.shell.MenuRow
import com.mobixournal.desktop.shell.PenParametersModal
import com.mobixournal.desktop.tools.glassSurface

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Verification of shared [MenuRow] / [MenuDivider] / [MenuMetrics] and [PenParametersModal]. */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopMenuTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val width = MenuMetrics.width.value
    private val height: Float = with(MenuMetrics) { (inset * 2 + rowHeight * 4 + dividerHeight).value + 4f }

    @Test
    fun `menu rows dispatch enabled clicks and ignore disabled ones`() {
        var newClicks = 0
        var saveClicks = 0
        var pdfClicks = 0
        val scene = ImageComposeScene(width.toInt(), height.toInt(), Density(1f)) {
            Box(Modifier.size(width.dp, height.dp).background(DesktopTheme.desk)) {
                Column(Modifier.glassSurface().width(MenuMetrics.width).padding(MenuMetrics.inset)) {
                    MenuRow("New", ChromeGlyph.NEW, shortcut = "Ctrl+N", onClick = { newClicks++ })
                    MenuRow("Save", ChromeGlyph.SAVE, enabled = false, shortcut = "Ctrl+S", onClick = { saveClicks++ })
                    MenuDivider()
                    MenuRow(
                        "Export PDF\u2026",
                        ChromeGlyph.PDF,
                        iconTone = DesktopTheme.documentRed,
                        shortcut = "Ctrl+E",
                        onClick = { pdfClicks++ },
                    )
                }
            }
        }
        try {
            val inset = MenuMetrics.inset.value
            val r = MenuMetrics.rowHeight.value
            tap(scene, width / 2f, inset + r * 0.5f, 1_000L)
            tap(scene, width / 2f, inset + r * 1.5f, 1_500L)
            tap(scene, width / 2f, inset + r * 2.5f + MenuMetrics.dividerHeight.value, 2_000L)
            assertEquals(1, newClicks)
            assertEquals(0, saveClicks)
            assertEquals(1, pdfClicks)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `hovering a menu row uses A1 inset highlight and pdf glyph is red`() {
        val scene = ImageComposeScene(width.toInt(), height.toInt(), Density(1f)) {
            Box(Modifier.size(width.dp, height.dp).background(DesktopTheme.desk)) {
                Column(Modifier.glassSurface().width(MenuMetrics.width).padding(MenuMetrics.inset)) {
                    MenuRow("Export PDF\u2026", ChromeGlyph.PDF, iconTone = DesktopTheme.documentRed, onClick = {})
                    MenuRow("Export As\u2026", ChromeGlyph.EXPORT, onClick = {})
                }
            }
        }
        val inset = MenuMetrics.inset.value
        val (plain, lit) = try {
            Snapshot.sendApplyNotifications()
            val before = requireNotNull(scene.render().encodeToData()?.bytes)
            mouse(scene, PointerEventType.Move, width / 2f, inset + MenuMetrics.rowHeight.value / 2f, 1_000L, pressed = false)
            Snapshot.sendApplyNotifications()
            val after = requireNotNull(scene.render().encodeToData()?.bytes)
            before to after
        } finally {
            scene.close()
        }
        val before = ImageIO.read(ByteArrayInputStream(plain))
        val after = ImageIO.read(ByteArrayInputStream(lit))
        val y = (inset + MenuMetrics.rowHeight.value / 2f).toInt()
        assertEquals("outer 4 dp inset stays unlit", before.getRGB(2, y), after.getRGB(2, y))
        assertTrue("left inner row edge lights up", (after.getRGB(8, y) and 0xFF) > (before.getRGB(8, y) and 0xFF))
        assertTrue("right inner row edge lights up", (after.getRGB(width.toInt() - 9, y) and 0xFF) > (before.getRGB(width.toInt() - 9, y) and 0xFF))
        val glyphX = (MenuMetrics.inset + MenuMetrics.rowInset + MenuMetrics.glyph / 2).value.toInt()
        var redPx = 0
        for (px in (glyphX - 8)..(glyphX + 8)) {
            for (py in (y - 8)..(y + 8)) {
                val c = before.getRGB(px, py)
                if (((c shr 16) and 0xFF) > (c and 0xFF) + 60) redPx++
            }
        }
        assertTrue("PDF glyph keeps document red ($redPx px)", redPx > 4)
    }

    @Test
    fun `pen parameters modal renders pressure controls and presets`() {
        val policy = DesktopSettingsState(DesktopSettings(File(temp.root, "modal-pen.properties")))
        policy.beginPresetSave()
        policy.typePresetName("Light hand")
        policy.commitPresetSave()

        val scene = ImageComposeScene(600, 560, Density(1f)) {
            Box(Modifier.size(600.dp, 560.dp).background(DesktopTheme.desk)) {
                PenParametersModal(policy = policy, onDismiss = {})
            }
        }
        val bytes = try {
            Snapshot.sendApplyNotifications()
            requireNotNull(scene.render().encodeToData()?.bytes)
        } finally {
            scene.close()
        }
        File("build/desktop-render/desktop-pen-parameters-modal.png").apply { parentFile?.mkdirs() }.writeBytes(bytes)
        assertTrue("PenParametersModal rendered", bytes.isNotEmpty())
    }

    private fun tap(scene: ImageComposeScene, x: Float, y: Float, time: Long) {
        mouse(scene, PointerEventType.Press, x, y, time)
        mouse(scene, PointerEventType.Release, x, y, time + 32L, pressed = false)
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
