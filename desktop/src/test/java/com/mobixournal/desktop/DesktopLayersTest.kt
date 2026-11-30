package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopLayers
import com.mobixournal.desktop.shell.DesktopPages
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.HEADER_CONTROL
import com.mobixournal.desktop.shell.HEADER_EDGE
import com.mobixournal.desktop.shell.HEADER_GROUP_GAP
import com.mobixournal.desktop.shell.HEADER_ITEM_GAP
import com.mobixournal.desktop.shell.Header
import com.mobixournal.desktop.shell.LayerMenuMetrics
import com.mobixournal.desktop.shell.LayersPanel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The window's **layer manager**, and the capsule on the header band that holds its door.
 *
 * The commands are the tablet's own (`LayerOps`, now shared in `mobix-core`) and the rules under test are the
 * two the two shells must agree on: an edit is **one undo step**, and **the layer picked is the layer new ink
 * lands on**. The picture is a check too — the widened capsule has to show *two* glyphs, because a door with
 * no art reads as nothing between two rims.
 *
 * The band's arithmetic is the layout's own (an 8 dp edge, 28 dp icon commands, the groups' hairline seams
 * and the 200 dp search field), so a door that drifted fails here rather than in the owner's eyes.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopLayersTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `adding a layer leaves an empty top layer and writes new ink into it`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        val before = tab.document.page(tab.page)
        assertTrue(layers.addLayer())
        val page = tab.document.page(tab.page)
        assertEquals("one more layer above the page's own", before.layers.size + 1, page.layers.size)
        assertTrue("the fresh layer is empty", page.layers.last().elements.isEmpty())
        // "No layer picked" resolves to the top one, so the new layer is where the next stroke lands.
        assertEquals(page.layers.lastIndex, tab.inkLayer(page))
        val grown = page.withElement(stroke(), tab.inkLayer(page))
        assertEquals(1, grown.layers.last().elements.size)
        assertEquals(
            "the layers under it are untouched",
            before.layers.map { it.elements.size },
            grown.layers.dropLast(1).map { it.elements.size },
        )
    }

    @Test
    fun `the picked layer receives the next stroke`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.addLayer()
        layers.actions().activate(0)
        val page = tab.document.page(tab.page)
        val counts = page.layers.map { it.elements.size }
        assertEquals(0, tab.inkLayer(page))
        val grown = page.withElement(stroke(), tab.inkLayer(page))
        assertEquals("the bottom layer, because it was picked", counts[0] + 1, grown.layers[0].elements.size)
        assertEquals("and nothing landed on the top one", counts[1], grown.layers[1].elements.size)
    }

    @Test
    fun `a stroke cannot be lost when the picked layer is gone`() {
        val (tabs, _) = open()
        val tab = tabs.active!!
        tab.pickActiveLayer(7)
        val page = tab.document.page(tab.page)
        assertEquals("an index the page does not have falls back to the top layer", page.layers.lastIndex, tab.inkLayer(page))
    }

    @Test
    fun `a rename is one undo step and a blank name clears it`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.addLayer()
        layers.beginRename(1)
        assertEquals("the field starts on the name it has", "Layer 2", layers.draft)
        layers.editDraft("Ink")
        assertTrue(layers.commitRename())
        assertEquals("Ink", tab.document.page(tab.page).layers[1].name)
        assertTrue("one undo takes the name back", tab.undo())
        assertNull(tab.document.page(tab.page).layers[1].name)
    }

    @Test
    fun `merging down folds the picked layer into the one below as one step`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.addLayer()
        val page = tab.document.page(tab.page)
        val top = page.layers.lastIndex
        val under = top - 1
        val lower = page.layers[under].elements.size
        val upper = page.layers[top].elements.size
        layers.actions().activate(top)
        assertTrue(layers.mergeLayerDown(top))
        val merged = tab.document.page(tab.page)
        assertEquals("one layer fewer", page.layers.size - 1, merged.layers.size)
        assertEquals("the upper layer's ink lands after the lower one's", lower + upper, merged.layers[under].elements.size)
        assertTrue("the merge is one step", tab.undo())
        assertEquals(page.layers.size, tab.document.page(tab.page).layers.size)
    }

    @Test
    fun `the last layer is never deleted`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        assertFalse("a page keeps one layer", layers.removeLayer(0))
        assertEquals(1, tab.document.page(tab.page).layers.size)
    }

    @Test
    fun `reordering keeps the picked layer picked`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.addLayer()
        layers.addLayer()
        layers.actions().activate(0)
        assertTrue(layers.moveLayer(0, 2))
        assertEquals("the layer follows its own ink", 2, tab.activeLayer)
        assertEquals("and the page has three layers still", 3, tab.document.page(tab.page).layers.size)
    }

    @Test
    fun `layer edits keep visibility attached to the surviving layers`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.actions().toggleHidden(0, true)
        tab.toggleLayer(1, 0)
        assertTrue(layers.addLayer())
        assertTrue(layers.addLayer())
        assertEquals(setOf(0), tab.hiddenOn(0))

        assertTrue(layers.moveLayer(0, 1))
        assertEquals(setOf(1), tab.hiddenOn(0))
        assertTrue(layers.removeLayer(0))
        assertEquals(setOf(0), tab.hiddenOn(0))
        assertEquals(1, tab.activeLayer)

        assertTrue(layers.mergeLayerDown(1))
        assertEquals(setOf(0), tab.hiddenOn(0))
        assertEquals(setOf(0), tab.hiddenOn(1))
        assertEquals(0, tab.activeLayer)
    }

    @Test
    fun `the open menu deletes the layer just picked`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.addLayer()
        layers.renameLayer(1, "Middle")
        layers.addLayer()
        layers.renameLayer(2, "Top")
        val scene = ImageComposeScene(300, 420, Density(1f)) { LayersPanel(layers.actions()) }
        try {
            frame(scene)
            val metrics = LayerMenuMetrics
            val halfRow = metrics.rowHeight.value / 2f
            tap(scene, 100f, metrics.rowTop(2) { if (it == 0) metrics.headingHeight else metrics.rowHeight }.value + halfRow)
            assertEquals(1, tab.activeLayer)
            val deleteTop = metrics.rowTop(8) { row ->
                when (row) {
                    0, 5 -> metrics.headingHeight
                    4 -> metrics.ruleHeight + metrics.gap
                    else -> metrics.rowHeight
                }
            }
            tap(scene, 100f, deleteTop.value + halfRow)
            assertEquals(listOf("Layer 1", "Top"), tab.document.page(0).layers.map { it.name })
        } finally {
            scene.close()
        }
    }

    @Test
    fun `dragging a layer previews its destination and commits one undoable move on release`() {
        val (tabs, layers) = open()
        val tab = tabs.active!!
        layers.addLayer()
        layers.addLayer()
        layers.renameLayer(2, "Top")
        val original = tab.document.page(0).layers
        var labels = emptyList<String>()
        val scene = ImageComposeScene(300, 420, Density(1f)) {
            val actions = layers.menuActions()
            SideEffect { labels = actions.layers.map { it.label } }
            LayersPanel(actions)
        }
        try {
            frame(scene)
            val metrics = LayerMenuMetrics
            val first = metrics.rowTop(1) { metrics.headingHeight }.value
            val pitch = (metrics.rowHeight + metrics.gap).value
            val middle = first + pitch
            val last = middle + pitch
            val halfRow = metrics.rowHeight.value / 2f
            val gripX = metrics.width.value - metrics.padding.value - metrics.rowInset.value - halfRow
            mouse(scene, PointerEventType.Press, gripX, middle + halfRow, clock)
            mouse(scene, PointerEventType.Move, gripX, middle + halfRow + 12f, clock + 16)
            mouse(scene, PointerEventType.Move, gripX, last + halfRow + 10f, clock + 32)
            assertEquals(original, tab.document.page(0).layers)
            val preview = ImageIO.read(ByteArrayInputStream(frame(scene)))
            assertEquals(DesktopTheme.accent.toArgb(), preview.getRGB(100, last.toInt() + 1))

            mouse(scene, PointerEventType.Release, gripX, last + halfRow + 10f, clock + 48, pressed = false)
            frame(scene)
            assertEquals(listOf("Layer 2", "Layer 1", "Top"), labels)
            assertEquals(listOf(original[1].elements, original[0].elements, original[2].elements),
                tab.document.page(0).layers.map { it.elements })
            assertEquals(2, tab.activeLayer)
            assertTrue(tab.undo())
            assertEquals(original, tab.document.page(0).layers)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `the document capsule draws the pages and layers doors`() {
        val (tabs, layers, pages) = header()
        val width = 900
        val scene = ImageComposeScene(width, DesktopTheme.headerHeight.value.toInt(), Density(1f)) {
            band(tabs, pages, layers)
        }
        val png = frame(scene)
        scene.close()
        File("build/desktop-render/header-document-capsule.png").apply { parentFile?.mkdirs() }.writeBytes(png)
        val image = ImageIO.read(ByteArrayInputStream(png))
        val right = capsuleRight(width)
        val half = HEADER_CONTROL.value / 2f
        // One item gap stands between the two commands, so Pages is the pair's left box.
        val pagesCentre = right - 2 * HEADER_CONTROL.value + HEADER_ITEM_GAP.value + half
        val layersCentre = right - half
        for ((name, centre) in listOf("pages" to pagesCentre, "layers" to layersCentre)) {
            val inked = ((centre - half + 2f).toInt()..<(centre + half - 2f).toInt()).sumOf { x ->
                (0 until image.height).count { y -> image.getRGB(x, y) and 0xFFFFFF >= INK_FLOOR }
            }
            assertTrue("the $name door has its glyph drawn in it", inked > 8)
        }
    }

    @Test
    fun `the layers door opens its menu and the second click puts it away`() {
        val (tabs, layers, pages) = header()
        val width = 900
        val scene = ImageComposeScene(width, 420, Density(1f)) { band(tabs, pages, layers) }
        try {
            val rest = frame(scene)
            val x = capsuleRight(width) - HEADER_CONTROL.value / 2f
            val y = DesktopTheme.headerHeight.value / 2f
            tap(scene, x, y)
            val opened = frame(scene)
            assertFalse("the door opens a surface", rest.contentEquals(opened))
            tap(scene, x, y)
            val closed = frame(scene)
            assertFalse("and the same control closes it", opened.contentEquals(closed))
        } finally {
            scene.close()
        }
    }

    @Test
    fun `the layer menu accepts consecutive commands after rename`() {
        val (tabs, layers) = open()
        val scene = ImageComposeScene(300, 420, Density(1f)) { LayersPanel(layers.actions()) }
        try {
            frame(scene)
            val x = 100f
            val metrics = LayerMenuMetrics
            fun commandY(index: Int) = metrics.rowTop(index) { row ->
                when (row) {
                    0, 3 -> metrics.headingHeight
                    2 -> metrics.ruleHeight + metrics.gap
                    7 -> metrics.ruleHeight
                    else -> metrics.rowHeight
                }
            }.value + metrics.rowHeight.value / 2f

            tap(scene, x, commandY(4))
            assertEquals(0, layers.renaming)
            layers.editDraft("Ink")
            assertTrue(layers.commitRename())
            frame(scene)

            val tab = tabs.active!!
            assertEquals("Ink", tab.document.page(0).layers.first().name)
            val addY = commandY(8)
            val pitch = (metrics.rowHeight + metrics.gap).value
            val bottom = (addY + metrics.rowHeight.value / 2f).toInt()
            val rest = ImageIO.read(ByteArrayInputStream(frame(scene)))
            scene.sendPointerEvent(PointerEventType.Move, Offset(x, addY))
            val hovered = ImageIO.read(ByteArrayInputStream(frame(scene)))
            assertFalse("hover reaches the side", rest.getRGB(2, addY.toInt()) == hovered.getRGB(2, addY.toInt()))
            assertFalse("hover reaches the lower edge", rest.getRGB(100, bottom - 2) == hovered.getRGB(100, bottom - 2))
            tap(scene, x, addY)
            assertEquals(2, tab.document.page(0).layers.size)
            tap(scene, x, addY + pitch)
            assertEquals(3, tab.document.page(0).layers.size)
        } finally {
            scene.close()
        }
    }

    private fun header(): Triple<DesktopTabs, DesktopLayers, DesktopPages> {
        val tabs = DesktopTabs()
        tabs.open(DocumentLoader.load(twoPages()))
        return Triple(tabs, DesktopLayers(tabs) { _, _ -> }, DesktopPages(tabs, { _, _ -> }, { 595.0 to 842.0 }))
    }

    @Composable
    private fun band(tabs: DesktopTabs, pages: DesktopPages, layers: DesktopLayers) = Header(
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
        pages = pages.actions({}, {}),
        layers = layers.menuActions(),
    )

    private fun open(): Pair<DesktopTabs, DesktopLayers> {
        val tabs = DesktopTabs()
        tabs.open(DocumentLoader.load(twoPages()))
        return tabs to DesktopLayers(tabs) { _, _ -> }
    }

    private fun stroke() = Stroke(Tool.PEN, 0, "round", listOf(StrokePoint(10.0, 10.0, 1.0)), true)

    private fun twoPages(): File = temp.newFile("layers.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
    }

    /** One frame of the open scene, with the snapshot notifications a frame loop would send. */
    private fun frame(scene: ImageComposeScene): ByteArray {
        Snapshot.sendApplyNotifications()
        return requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
    }

    /**
     * The Layers door's right edge, counted from the window's right: the edge, the PDF and Save commands,
     * one seam, the history pair, one seam, the search field, and the seam the document pair stands
     * behind — every group separated by two 8 dp gaps and a 1 dp hairline.
     */
    private fun capsuleRight(width: Int): Float = width.toFloat() - HEADER_EDGE.value - 2 * CONTROL -
        GAP - SEAM - 2 * CONTROL - GAP - SEAM - SEARCH_FIELD_WIDTH - SEAM

    /** A tap, on a clock that only ever moves forward (Compose drops an event older than the last one). */
    private fun tap(scene: ImageComposeScene, x: Float, y: Float) {
        mouse(scene, PointerEventType.Press, x, y, clock)
        mouse(scene, PointerEventType.Release, x, y, clock + 32L, pressed = false)
        clock += 512L
    }

    private var clock = 1_000L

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

    private companion object {
        /** Anything at or above this tone is a glyph stroke: the chrome ink is pure white. */
        const val INK_FLOOR = 0x909090

        /** A header command's box, in dp — `Header.HEADER_CONTROL`. */
        const val CONTROL = 28f

        /** The air between two commands of one group (`Header.HEADER_ITEM_GAP`). */
        const val GAP = 4f

        /** A group's seam: two 8 dp gaps around the 1 dp hairline (`Header.HEADER_GROUP_GAP`). */
        val SEAM = HEADER_GROUP_GAP.value * 2 + 1f

        /** The band's always-on search field (`HeaderSearch.SEARCH_FIELD_WIDTH`). */
        const val SEARCH_FIELD_WIDTH = 200f
    }
}
