package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.PenPacket
import com.mobixournal.desktop.ink.PenPacketSource
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PEN_GAIN
import com.mobixournal.desktop.sheet.PageCanvas
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.PointerOwnership
import com.mobixournal.desktop.tools.pointerBarrier
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Stroke

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A pen click on a surface **over** the sheet belongs to the surface, never to the page underneath.
 *
 * The tablet's Wintab packets reach the canvas without Compose hit testing, so this pins the two doors:
 * a full modal (`DesktopDialogFrame` → `PointerOwnership.take`) stops every packet, and a compact surface
 * (`pointerBarrier`) blocks only the contacts that start inside its rectangle. The contact that starts on
 * a surface is ignored until its lift, so dragging off the surface still inks nothing. The tablet's pan
 * (`PenPacketPan`) follows the same ownership in the Hand slot and while Space holds pan mode.
 */
@OptIn(ExperimentalComposeUiApi::class)
class PenOverlayIsolationTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val viewW = 500
    private val viewH = 700

    private fun notebook(name: String): File = temp.newFile(name).also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(3))
    }

    private fun strokes(tab: DesktopTab) =
        tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()

    @Test
    fun `a dialog over the page blocks packet strokes and the page works again when it closes`() {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook("dialog-isolation.mobix")))
        tab.fit = FitMode.NONE
        tab.viewport = Viewport(zoom = 1f)
        val packets = FakePackets()
        var open by mutableStateOf(false)
        val scene = ImageComposeScene(viewW, viewH, Density(1f)) {
            Box(Modifier.fillMaxSize()) {
                PageCanvas(
                    tab = tab,
                    panMode = false,
                    onViewport = {},
                    onFit = {},
                    ink = DesktopInk(width = 4f),
                    packets = packets,
                )
                if (open) {
                    DesktopDialogFrame(title = "Overlay", onDismiss = {}, footer = {}) {}
                }
            }
        }
        try {
            settle(scene)
            val before = strokes(tab).size
            assertEquals("the fixture's page holds one stroke", 1, before)

            open = true
            settle(scene)
            assertFalse("the dialog owns the pointer", PointerOwnership.pageIsLive)

            // A whole contact over the page while the dialog is up: it must not ink the sheet behind it.
            packets.send(120f, 120f, pressure = 0.5f)
            packets.send(170f, 150f, pressure = 0.8f)
            packets.send(170f, 150f, pressure = 0f, tip = false)
            settle(scene)
            assertEquals("no ink lands behind the dialog", before, strokes(tab).size)

            open = false
            settle(scene)
            assertTrue("the page takes the pointer back", PointerOwnership.pageIsLive)

            packets.send(120f, 120f, pressure = 0.5f)
            packets.send(170f, 150f, pressure = 0.8f)
            packets.send(170f, 150f, pressure = 0f, tip = false)
            settle(scene)
            assertEquals("the pen draws again after the dialog closes", before + 1, strokes(tab).size)
        } finally {
            open = false
            runCatching { settle(scene) }
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `a compact surface blocks the contact that starts on it and nothing else`() {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook("barrier-isolation.mobix")))
        tab.fit = FitMode.NONE
        tab.viewport = Viewport(zoom = 1f)
        val packets = FakePackets()
        val scene = ImageComposeScene(viewW, viewH, Density(1f)) {
            Box(Modifier.fillMaxSize()) {
                PageCanvas(
                    tab = tab,
                    panMode = false,
                    onViewport = {},
                    onFit = {},
                    ink = DesktopInk(width = 4f),
                    packets = packets,
                )
                Box(Modifier.fillMaxSize().padding(start = 100.dp, top = 100.dp)) {
                    Box(Modifier.size(120.dp, 40.dp).then(pointerBarrier()))
                }
            }
        }
        try {
            settle(scene)
            val before = strokes(tab).size
            assertEquals("the fixture's page holds one stroke", 1, before)
            assertTrue("the barrier covers its own rectangle", PointerOwnership.blocksAt(Offset(150f, 120f)))
            assertFalse("and not the sheet beside it", PointerOwnership.blocksAt(Offset(300f, 300f)))

            // Tip-down on the surface: nothing is drawn, and dragging off it before the lift still draws nothing.
            packets.send(150f, 120f, pressure = 0.5f)
            packets.send(320f, 320f, pressure = 0.8f)
            packets.send(320f, 320f, pressure = 0f, tip = false)
            settle(scene)
            assertEquals("the contact that started on the surface inks nothing", before, strokes(tab).size)

            // A contact on the sheet itself still draws.
            packets.send(300f, 300f, pressure = 0.5f)
            packets.send(350f, 340f, pressure = 0.8f)
            packets.send(350f, 340f, pressure = 0f, tip = false)
            settle(scene)
            assertEquals("the rest of the sheet stays live", before + 1, strokes(tab).size)
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `the hand slot pan is blocked by a dialog over the sheet`() {
        assertDialogBlocksPenPan(tool = DesktopTool.HAND, panMode = false)
    }

    @Test
    fun `Space pan is blocked by a dialog over the sheet`() {
        assertDialogBlocksPenPan(tool = DesktopTool.PEN, panMode = true)
    }

    @Test
    fun `the hand slot pan is blocked by a compact surface`() {
        assertBarrierBlocksPenPan(tool = DesktopTool.HAND, panMode = false)
    }

    @Test
    fun `Space pan is blocked by a compact surface`() {
        assertBarrierBlocksPenPan(tool = DesktopTool.PEN, panMode = true)
    }

    private fun assertDialogBlocksPenPan(tool: DesktopTool, panMode: Boolean) {
        val tab = panTab("dialog-pan.mobix")
        val packets = FakePackets()
        var open by mutableStateOf(false)
        val scene = panScene(tab, packets, tool, panMode, open = { open })
        try {
            settle(scene)
            open = true
            settle(scene)
            assertFalse("the dialog owns the pointer", PointerOwnership.pageIsLive)

            sendPan(packets, 300f, 400f, 300f, 350f)
            settle(scene)
            assertEquals("no pan travels behind the dialog", 0f, tab.viewport.offsetY, 0.5f)

            open = false
            settle(scene)
            assertTrue("the page takes the pointer back", PointerOwnership.pageIsLive)
            sendPan(packets, 300f, 400f, 300f, 350f)
            settle(scene)
            assertEquals(
                "the pan works again after the dialog closes",
                -50f * PEN_GAIN,
                tab.viewport.offsetY,
                0.5f,
            )
        } finally {
            open = false
            runCatching { settle(scene) }
            scene.close()
            tab.document.close()
        }
    }

    private fun assertBarrierBlocksPenPan(tool: DesktopTool, panMode: Boolean) {
        val tab = panTab("barrier-pan.mobix")
        val packets = FakePackets()
        val scene = panScene(tab, packets, tool, panMode, barrier = true)
        try {
            settle(scene)
            assertTrue("the barrier covers its own rectangle", PointerOwnership.blocksAt(Offset(150f, 120f)))

            // A contact that starts on the bar drags off it: the sheet must not move.
            sendPan(packets, 150f, 120f, 320f, 320f)
            settle(scene)
            assertEquals("a pan starting on the surface moves nothing", 0f, tab.viewport.offsetY, 0.5f)

            sendPan(packets, 300f, 400f, 300f, 350f)
            settle(scene)
            assertEquals(
                "the sheet still pans outside the surface",
                -50f * PEN_GAIN,
                tab.viewport.offsetY,
                0.5f,
            )
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    private fun panTab(name: String): DesktopTab =
        DesktopTabs().open(DocumentLoader.load(notebook(name))).also { tab ->
            tab.fit = FitMode.NONE
            tab.viewport = Viewport(zoom = 1f, offsetX = 0f, offsetY = 0f)
        }

    private fun panScene(
        tab: DesktopTab,
        packets: FakePackets,
        tool: DesktopTool,
        panMode: Boolean,
        open: () -> Boolean = { false },
        barrier: Boolean = false,
    ): ImageComposeScene = ImageComposeScene(viewW, viewH, Density(1f)) {
        Box(Modifier.fillMaxSize()) {
            PageCanvas(
                tab = tab,
                panMode = panMode,
                tool = tool,
                onViewport = { tab.viewport = it },
                onFit = {},
                packets = packets,
            )
            if (barrier) {
                Box(Modifier.fillMaxSize().padding(start = 100.dp, top = 100.dp)) {
                    Box(Modifier.size(120.dp, 40.dp).then(pointerBarrier()))
                }
            }
            if (open()) {
                DesktopDialogFrame(title = "Overlay", onDismiss = {}, footer = {}) {}
            }
        }
    }

    /** One packet pan contact from ([fromX], [fromY]) to ([toX], [toY]) followed by its lift. */
    private fun sendPan(packets: FakePackets, fromX: Float, fromY: Float, toX: Float, toY: Float) {
        packets.send(fromX, fromY, pressure = null)
        packets.send(toX, toY, pressure = null)
        packets.send(toX, toY, pressure = 0f, tip = false)
    }

    private fun settle(scene: ImageComposeScene) {
        repeat(2) {
            Snapshot.sendApplyNotifications()
            scene.render()
        }
        Snapshot.sendApplyNotifications()
    }

    /** The driver's packet stream, listening the way the window's readers do. */
    private class FakePackets : PenPacketSource {
        private val listeners = mutableListOf<(PenPacket) -> Unit>()

        override fun listen(listener: (PenPacket) -> Unit): () -> Unit {
            listeners.add(listener)
            return { listeners.remove(listener) }
        }

        fun send(x: Float, y: Float, pressure: Float?, tip: Boolean = true) {
            val packet = PenPacket(
                x = x,
                y = y,
                pressure = pressure,
                tiltRad = 0.4f,
                azimuthRad = 1.2f,
                rotationRad = 0f,
                tip = tip,
                eraser = false,
                atNanos = System.nanoTime(),
                barrel = false,
            )
            for (listener in listeners.toList()) listener(packet)
        }
    }
}
