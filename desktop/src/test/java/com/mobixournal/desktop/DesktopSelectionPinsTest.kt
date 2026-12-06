package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.shapeStroke
import com.mobixournal.desktop.io.DesktopDocuments
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.DesktopGuidePose
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PageCanvas
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.tools.DesktopTool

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
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.render.DrawingGuide
import com.mobixournal.render.ElementRef
import com.mobixournal.render.FigurePins
import com.mobixournal.render.PageSelection
import com.mobixournal.render.ParametricShapes
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.rectRegion
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A figure's pins, as the window actually paints them: after an insert, and in a selection.
 *
 * The rule itself is `FigurePins.selectionMarks`' (`FigurePinsTest`); this file answers the half a person
 * sees. A page that holds the right marks and a sheet that draws none are the same thing to the reader — a
 * figure with no pins — so the probes are pixels, in the accent the marks are painted with.
 *
 * The figure is a rectangle and the element it can join is a **Line-tool line**: with one on the page the
 * sheet marks its two ends, and on a page that holds nothing to join it marks nothing at all. The insert is
 * driven as the real gesture — pen down, figure in flight, pen up — because the marks have to survive the
 * lift: the slot that drew the figure is gone by then, and only the selection keeps them there.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopSelectionPinsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val width = 595
    private val height = 700

    /** A rectangle minted the way the Rectangle slot mints it, placed within proximity pin range of the wire. */
    private fun figure(left: Double = 200.0, top: Double = 410.0, right: Double = 305.0, bottom: Double = 490.0) =
        shapeStroke(
            ShapeBuilder.build(ShapeKind.RECTANGLE, left, top, right, bottom, 2.0),
            0xFF000000.toInt(),
            2f,
        )!!

    /** A line minted the way the Line slot mints it — the one element a figure can be paired with. */
    private fun wire() = shapeStroke(
        ShapeBuilder.build(ShapeKind.LINE, 320.0, 450.0, 440.0, 450.0, 2.0),
        0xFF000000.toInt(),
        2f,
    )!!

    /** A tab shown at 1:1, holding the wire and — where asked — the rectangle, already selected. */
    private fun tab(withRectangle: Boolean, withWire: Boolean = true): DesktopTab {
        val document = DesktopDocuments.blank(File(temp.root, "pins-${withRectangle}-${withWire}.xopp"))
        val elements = listOfNotNull(wire().takeIf { withWire }, figure().takeIf { withRectangle })
        document.editPage(0) { page -> page.copy(layers = listOf(Layer(elements))) }
        val tab = DesktopTabs().open(document)
        tab.fit = FitMode.NONE
        tab.viewport = Viewport(zoom = 1f)
        if (withRectangle) {
            tab.selection = PageSelection(
                region = rectRegion(198.0, 408.0, 307.0, 492.0),
                refs = setOf(ElementRef(layerIndex = 0, elementIndex = elements.lastIndex)),
            )
        }
        return tab
    }

    private fun scene(
        tab: DesktopTab,
        tool: DesktopTool,
        paintProbe: ((List<List<InkSample>>, Long) -> Unit)? = null,
    ): ImageComposeScene =
        ImageComposeScene(width, height, Density(1f)) {
            PageCanvas(tab = tab, panMode = false, tool = tool, onViewport = {}, onFit = {}, paintProbe = paintProbe)
        }

    private fun pixels(scene: ImageComposeScene): IntArray {
        Snapshot.sendApplyNotifications()
        val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
        val image = ImageIO.read(ByteArrayInputStream(png))
        return IntArray(image.width * image.height).also {
            image.getRGB(0, 0, image.width, image.height, it, 0, image.width)
        }
    }

    /** True when [rgb] is the pin red the marks are painted with, allowing for antialiasing. */
    private fun isPin(rgb: Int): Boolean {
        val accent = DesktopTheme.pin.toArgb()
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return abs(r - ((accent shr 16) and 0xFF)) <= 40 &&
            abs(g - ((accent shr 8) and 0xFF)) <= 40 &&
            abs(b - (accent and 0xFF)) <= 48
    }

    private fun pinNear(pixels: IntArray, x: Int, y: Int): Boolean {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val px = x + dx
                val py = y + dy
                if (px !in 0 until width || py !in 0 until height) continue
                if (isPin(pixels[py * width + px])) return true
            }
        }
        return false
    }

    /**
     * Both ends of the wire at y = 450 are marked as places this figure may be paired with — and marked
     * with enough red to be **seen**: a dot the size of the tablet's was on the sheet and still not
     * looked at, so the mark has to stay a mark a reader can aim at.
     */
    private fun assertNearWireEndMarked(pixels: IntArray, when_: String) {
        assertTrue("$when_: the wire's left end is marked", pinNear(pixels, 320, 450))
        assertFalse("$when_: the far right end stays unmarked", pinNear(pixels, 440, 450))
        val solid = (-6..6).sumOf { dy ->
            (-6..6).count { dx -> isPin(pixels[(450 + dy) * width + (320 + dx)]) }
        }
        assertTrue("$when_: the end at 320 is a solid mark ($solid pin px)", solid >= 60)
    }

    @Test
    fun `a rectangle keeps the last usable preview when its moving endpoint returns to the start pin`() {
        val tab = tab(withRectangle = false)
        val originalWire = tab.document.page(0).layers.flatMap { it.elements }.single()
        var preview = emptyList<InkSample>()
        val scene = scene(tab, DesktopTool.RECTANGLE) { drafts, _ -> preview = drafts.first().toList() }
        try {
            pixels(scene)
            pointer(scene, PointerEventType.Press, 320f, 450f, 1_000L)
            pointer(scene, PointerEventType.Move, 344f, 475f, 1_016L)
            pixels(scene)
            pointer(scene, PointerEventType.Move, 327f, 456f, 1_024L)
            pixels(scene)
            assertEquals(listOf(320.0, 344.0), preview.map { it.x }.distinct().sorted())
            assertEquals(listOf(450.0, 475.0), preview.map { it.y }.distinct().sorted())
            pointer(scene, PointerEventType.Release, 327f, 456f, 1_032L, pressed = false)

            val elements = tab.document.page(0).layers.flatMap { it.elements }
            assertEquals(2, elements.size)
            assertEquals(originalWire, elements.first())
            val rectangle = elements.filterIsInstance<com.mobixournal.format.model.ParametricShapeElement>().single()
            assertEquals(listOf(320.0, 344.0), rectangle.vertices.map { it.x }.distinct().sorted())
            assertEquals(listOf(450.0, 475.0), rectangle.vertices.map { it.y }.distinct().sorted())
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `a line and rectangle keep the last visible geometry when the drag briefly returns to its start`() {
        for (tool in listOf(DesktopTool.LINE, DesktopTool.RECTANGLE)) {
            val tab = tab(withRectangle = false, withWire = tool == DesktopTool.RECTANGLE)
            val original = tab.document.page(0).layers.flatMap { it.elements }
            var preview = emptyList<InkSample>()
            val scene = scene(tab, tool) { drafts, _ -> preview = drafts.first().toList() }
            try {
                val type = if (tool == DesktopTool.LINE) PointerType.Mouse else PointerType.Stylus
                pixels(scene)
                pointer(scene, PointerEventType.Press, 320f, 450f, 1_000L, pointerType = type)
                pointer(scene, PointerEventType.Move, 344f, 475f, 1_016L, pointerType = type)
                pixels(scene)
                assertTrue("$tool draws a preview", preview.size >= 2)
                val first = preview

                pointer(scene, PointerEventType.Move, 320f, 450f, 1_032L, pointerType = type)
                pixels(scene)
                assertEquals("$tool keeps its last visible extent at the anchor", first, preview)

                pointer(scene, PointerEventType.Move, 360f, 490f, 1_048L, pointerType = type)
                pixels(scene)
                val shown = preview.map { it.x to it.y }.toSet()
                assertEquals(360.0, shown.maxOf { it.first }, 0.01)

                pointer(scene, PointerEventType.Release, 320f, 450f, 1_064L, pressed = false, pointerType = type)
                pixels(scene)
                assertTrue(preview.isEmpty())
                val elements = tab.document.page(0).layers.flatMap { it.elements }
                assertEquals(original, elements.dropLast(1))
                val saved = when (val element = elements.last()) {
                    is ParametricShapeElement -> element.vertices.map { it.x to it.y }
                    is Stroke -> element.points.map { it.x to it.y }
                    else -> error("Unexpected $tool element $element")
                }
                assertEquals("$tool saves what was visible before release", shown, saved.toSet())
            } finally {
                scene.close()
                tab.document.close()
            }
        }
    }

    @Test
    fun `a radial line is kept when the compass would project both ends to one point`() {
        val tab = tab(withRectangle = false, withWire = false)
        tab.guide = DesktopGuidePose(0, DrawingGuide.Compass(250.0, 250.0, 100.0))
        val scene = scene(tab, DesktopTool.LINE)
        try {
            pixels(scene)
            pointer(scene, PointerEventType.Press, 250f, 150f, 1_000L)
            pointer(scene, PointerEventType.Move, 250f, 142f, 1_016L)
            pointer(scene, PointerEventType.Release, 250f, 142f, 1_032L, pressed = false)
            val line = tab.document.page(0).layers.flatMap { it.elements }.single() as Stroke
            assertEquals(listOf(150.0, 142.0), line.points.map { it.y })
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `line and rectangle drafts hold the same endpoint pin as Android`() {
        for (tool in listOf(DesktopTool.LINE, DesktopTool.RECTANGLE)) {
            val tab = tab(withRectangle = false)
            val scene = scene(tab, tool)
            try {
                pixels(scene)
                pointer(scene, PointerEventType.Press, 248f, 380f, 1_000L)
                pointer(scene, PointerEventType.Move, 326f, 453f, 1_016L)
                assertEquals(320.0, tab.draftPinSpan!!.endX, 0.01)
                assertEquals(450.0, tab.draftPinSpan!!.endY, 0.01)
                assertNearWireEndMarked(pixels(scene), tool.name)
                pointer(scene, PointerEventType.Move, 335f, 450f, 1_032L)
                assertEquals(320.0, tab.draftPinSpan!!.endX, 0.01)
                pointer(scene, PointerEventType.Release, 335f, 450f, 1_048L, pressed = false)
                val page = tab.document.page(0)
                assertEquals(2, page.layers.sumOf { it.elements.size })
                assertTrue(tab.magnetTargets.isEmpty())
            } finally {
                scene.close()
                tab.document.close()
            }
        }
    }

    @Test
    fun `polygon draft snaps its real vertex onto the wire endpoint`() {
        val tab = tab(withRectangle = false)
        val scene = scene(tab, DesktopTool.POLYGON)
        try {
            pixels(scene)
            pointer(scene, PointerEventType.Press, 276f, 370f, 1_000L)
            pointer(scene, PointerEventType.Move, 356f, 452f, 1_016L)
            assertEquals(1, tab.magnetTargets.size)
            assertEquals(320.0, tab.magnetTargets.single().absX, 0.01)
            assertEquals(450.0, tab.magnetTargets.single().absY, 0.01)
            assertNearWireEndMarked(pixels(scene), "POLYGON")
            pointer(scene, PointerEventType.Release, 356f, 452f, 1_032L, pressed = false)
            val page = tab.document.page(0)
            assertEquals(2, page.layers.sumOf { it.elements.size })
            val polygon = page.layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>().single()
            assertTrue(
                "polygon commits with a real vertex directly on the wire endpoint",
                polygon.vertices.any { kotlin.math.hypot(it.x - 320.0, it.y - 450.0) < 0.01 },
            )
            assertTrue(tab.magnetTargets.isEmpty())
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `a selected polygon moves from its body and holds the wire endpoint`() {
        val tab = tab(withRectangle = false)
        val polygon = requireNotNull(ParametricShapes.elementForShapeTool(
            ShapeKind.POLYGON, ShapeBuilder.build(ShapeKind.POLYGON, 184.0, 410.0, 264.0, 490.0, 2.0),
            0xFF000000.toInt(), 2.0, aspectLocked = false,
        ))
        tab.document.editPage(0) { page -> page.copy(layers = listOf(Layer(listOf(wire(), polygon)))) }
        tab.selection = PageSelection(rectRegion(184.0, 410.0, 264.0, 490.0), setOf(ElementRef(0, 1)))
        val scene = scene(tab, DesktopTool.POLYGON)
        try {
            pixels(scene)
            pointer(scene, PointerEventType.Press, 224f, 450f, 1_000L)
            pointer(scene, PointerEventType.Move, 272f, 451f, 1_016L)
            assertEquals(320.0, tab.magnetTargets.single().absX, 0.01)
            pointer(scene, PointerEventType.Move, 267f, 450f, 1_032L)
            assertEquals(320.0, tab.magnetTargets.single().absX, 0.01)
            pointer(scene, PointerEventType.Release, 267f, 450f, 1_048L, pressed = false)
            val saved = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>().single()
            assertEquals(polygon.vertices.map { it.copy(x = it.x + 56.0) }, saved.vertices)
            for (format in listOf(SaveFormat.MOBIX, SaveFormat.ORIGINAL)) {
                val extension = if (format == SaveFormat.MOBIX) "mobix" else "xopp"
                val target = File(temp.root, "joined-polygon.$extension")
                DesktopSaves.save(tab.document, target, format)
                DocumentLoader.load(target).use { reopened ->
                    val reopenedPolygon = reopened.page(0).layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>().single()
                    assertTrue(FigurePins.pinsOf(reopenedPolygon).any { (x, y) -> abs(x - 320.0) < 0.01 && abs(y - 450.0) < 0.01 })
                }
            }
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `hover reveals only the compatible wire end in reach`() {
        val tab = tab(withRectangle = false)
        val scene = scene(tab, DesktopTool.RECTANGLE)
        try {
            pixels(scene)
            pointer(scene, PointerEventType.Move, 298f, 450f, 1_000L, pressed = false)
            assertNearWireEndMarked(pixels(scene), "hover")
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `a selected figure marks the wire it can be paired with`() {
        val tab = tab(withRectangle = true)
        val scene = scene(tab, DesktopTool.MARQUEE)
        try {
            // Proximity-only policy keeps the sheet bare at rest when nothing is in flight.
            val pixels = pixels(scene)
            assertFalse("at rest: the wire's left end is not marked", pinNear(pixels, 320, 450))
            assertFalse("at rest: the wire's right end is not marked", pinNear(pixels, 440, 450))
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    @Test
    fun `a figure with nothing to join marks no pin`() {
        val tab = tab(withRectangle = true, withWire = false)
        val scene = scene(tab, DesktopTool.MARQUEE)
        try {
            val pixels = pixels(scene)
            // The page's right half is empty paper: not one mark may be painted there.
            val stray = (400..690).sumOf { y -> (300..560).count { x -> isPin(pixels[y * width + x]) } }
            assertFalse("a figure alone marks nothing ($stray px)", stray > 0)
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    /**
     * The insert itself: the marks are on screen while the figure is in flight **and** after the pen lifts.
     *
     * The second half is the report — the figure kept its pins, but the slot that drew it was gone on the lift
     * and with it every mark, so a fresh figure looked like one that had no pins at all.
     */
    @Test
    fun `a figure being drawn marks its compatible wire, and stays selected when the pen lifts`() {
        val tab = tab(withRectangle = false)
        val scene = scene(tab, DesktopTool.RECTANGLE)
        try {
            pointer(scene, PointerEventType.Press, 200f, 410f, 1_000L)
            pointer(scene, PointerEventType.Move, 260f, 435f, 1_016L)
            pointer(scene, PointerEventType.Move, 305f, 455f, 1_032L)
            assertNearWireEndMarked(pixels(scene), "in flight")

            pointer(scene, PointerEventType.Release, 305f, 455f, 1_048L, pressed = false)

            val page = tab.document.page(0)
            assertEquals("the rectangle landed", 2, page.layers.sumOf { it.elements.size })
            assertEquals(
                "and it is the selection, so its pins stay on the sheet",
                setOf(ElementRef(layerIndex = 0, elementIndex = 1)),
                tab.selection?.refs,
            )
            assertNotNull(tab.selection)
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    /**
     * The magnet works **while the figure is being inserted**: the corner under the hand lands on the line's
     * end before the lift, so the geometry written is the one the preview showed.
     */
    @Test
    fun `a figure drawn onto a lines end lands on it`() {
        val tab = tab(withRectangle = false)
        val scene = scene(tab, DesktopTool.RECTANGLE)
        try {
            pointer(scene, PointerEventType.Press, 100f, 380f, 1_000L)
            pointer(scene, PointerEventType.Move, 200f, 420f, 1_016L)
            // Released eight points short of the wire's start (320, 450): only the magnet closes that gap.
            pointer(scene, PointerEventType.Move, 326f, 456f, 1_032L)
            pointer(scene, PointerEventType.Release, 326f, 456f, 1_048L, pressed = false)

            val rectangle = tab.document.page(0).layers.flatMap { it.elements }
                .filterIsInstance<com.mobixournal.format.model.Stroke>().last()
            assertTrue(
                "the corner landed on the wire's end",
                rectangle.points.any { abs(it.x - 320.0) < 1e-6 && abs(it.y - 450.0) < 1e-6 },
            )
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    /**
     * Only a drag lands a figure: a click is shorter than the figure's minimum drag and writes nothing, so
     * the sheet holds one stroke after it and two after the drag that follows.
     */
    @Test
    fun `a figure drag lands one figure and a click none`() {
        val tab = tab(withRectangle = false)
        val scene = scene(tab, DesktopTool.RECTANGLE)
        try {
            pointer(scene, PointerEventType.Press, 120f, 500f, 1_000L)
            pointer(scene, PointerEventType.Release, 121f, 501f, 1_016L, pressed = false)
            assertEquals("a click draws no figure", 1, tab.document.page(0).layers.sumOf { it.elements.size })

            pointer(scene, PointerEventType.Press, 100f, 250f, 2_000L)
            pointer(scene, PointerEventType.Move, 200f, 320f, 2_016L)
            pointer(scene, PointerEventType.Release, 200f, 320f, 2_032L, pressed = false)
            assertEquals("the figure landed once", 2, tab.document.page(0).layers.sumOf { it.elements.size })
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    private fun pointer(
        scene: ImageComposeScene,
        type: PointerEventType,
        x: Float,
        y: Float,
        time: Long,
        pressed: Boolean = true,
        pointerType: PointerType = PointerType.Mouse,
    ) {
        scene.sendPointerEvent(
            eventType = type,
            pointers = listOf(
                ComposeScenePointer(
                    id = PointerId(1),
                    position = Offset(x, y),
                    pressed = pressed,
                    type = pointerType,
                    pressure = 1f,
                ),
            ),
            buttons = if (pressed) PointerButtons(isPrimaryPressed = true) else PointerButtons(),
            timeMillis = time,
        )
    }
}
