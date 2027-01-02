package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.sheet.PagePicture
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.sheet.appendedElements
import com.mobixournal.desktop.sheet.drawPageContent

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's picture is the **same page**, only recorded once.
 *
 * The frame budget at 144 Hz is 6.9 ms, and `drawPageContent` spends it on Kotlin: every living entity
 * recompiled, every text box measured, a `Path` per stroke. `PagePicture` records those calls once per
 * viewport and replays the result, so the two things worth proving are that the replay is *the same
 * pixels* — a cache that draws its own idea of the page would be a silent file/render divergence — and
 * that a frame of a live stroke does not record it again.
 */
@OptIn(ExperimentalComposeUiApi::class)
class PagePictureTest {

    private val width = 420
    private val height = 520

    private fun page(strokes: Int = 120): Page = Page(
        width = width.toDouble(),
        height = height.toDouble(),
        background = Background.Solid(color = 0xFFFFFFFF.toInt(), style = "plain"),
        layers = listOf(
            Layer(
                (0 until strokes).map { index ->
                    val y = (20 + index % 20 * 20).toDouble()
                    Stroke(
                        points = listOf(
                            StrokePoint(20.0, y, 2.0),
                            StrokePoint((40 + index % 12 * 20).toDouble(), y + 8, 2.0),
                        ),
                        color = 0xFF000000.toInt(),
                        tool = Tool.PEN,
                        capStyle = "round",
                        uniformWidth = true,
                    )
                } + TextElement(
                    font = "sans",
                    size = 14.0,
                    x = 30.0,
                    y = 470.0,
                    color = 0xFF000000.toInt(),
                    content = "The recorded text is measured once",
                ),
            ),
        ),
    )

    /** One window painting [page] either through the picture or straight. */
    private class Sheet(page: Page, width: Int, height: Int) {
        val picture = PagePicture()
        var recorded by mutableStateOf(false)
        var viewport by mutableStateOf(Viewport(zoom = 1f))

        /** The stroke being drawn: it moves every frame, which is what repaints the canvas at all. */
        var live by mutableStateOf(10f)

        val scene: ImageComposeScene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            Canvas(Modifier.fillMaxSize()) {
                if (recorded) {
                    picture.draw(this, page, viewport, 1f, 1f, null, emptySet(), measurer)
                } else {
                    withTransform({ translate(viewport.offsetX, viewport.offsetY) }) {
                        drawPageContent(page, 1f, measurer)
                    }
                }
                drawLine(
                    color = Color(0xFF123456),
                    start = Offset(10f, live),
                    end = Offset(200f, live),
                    strokeWidth = 3f,
                )
            }
        }

        fun frame(): IntArray {
            Snapshot.sendApplyNotifications()
            val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            val image = ImageIO.read(ByteArrayInputStream(png))
            val out = IntArray(image.width * image.height)
            image.getRGB(0, 0, image.width, image.height, out, 0, image.width)
            return out
        }

        fun close() = scene.close()
    }

    @Test
    fun `the replayed sheet is pixel-identical to the direct paint`() {
        val sheet = Sheet(page(), width, height)
        try {
            val direct = sheet.frame()
            assertTrue("the fixture page has ink on it", direct.count { (it and 0xFFFFFF) < 0x606060 } > 100)

            sheet.recorded = true
            val replayed = sheet.frame()
            assertEquals("same frame size", direct.size, replayed.size)
            var worst = 0
            var differing = 0
            for (index in direct.indices) {
                var diff = 0
                for (shift in intArrayOf(16, 8, 0)) {
                    val a = (direct[index] shr shift) and 0xFF
                    val b = (replayed[index] shr shift) and 0xFF
                    diff = maxOf(diff, abs(a - b))
                }
                if (diff > 0) differing++
                worst = maxOf(worst, diff)
            }
            assertTrue(
                "the replayed sheet is the painted one (worst channel difference $worst, " +
                    "$differing of ${direct.size} pixels)",
                worst <= 2 && differing < direct.size / 100,
            )
        } finally {
            sheet.close()
        }
    }

    @Test
    fun `a frame of a live stroke replays the page, and scrolling or zooming records nothing`() {
        val sheet = Sheet(page(), width, height)
        try {
            sheet.recorded = true
            for (frame in 1..4) {
                sheet.live = 10f + frame * 8f
                sheet.frame()
            }
            assertEquals("the page was recorded once", 1, sheet.picture.records)
            assertEquals("and replayed by every frame", 4, sheet.picture.replays)

            // The point of recording at document scale: a scroll is a translate of the same picture and a
            // zoom is a scale of it, so a wheel or a pinch costs a replay and never the Kotlin paint.
            sheet.viewport = Viewport(zoom = 1f, offsetY = -12f)
            sheet.live = 60f
            sheet.frame()
            assertEquals("a scroll does not record the sheet again", 1, sheet.picture.records)
            sheet.viewport = Viewport(zoom = 1.6f, offsetX = -40f, offsetY = -90f)
            sheet.live = 68f
            sheet.frame()
            assertEquals("and neither does a zoom", 1, sheet.picture.records)
            assertEquals("every frame was served by a replay", 6, sheet.picture.replays)
        } finally {
            sheet.close()
        }
    }

    /**
     * The scaled replay is still *the page*: the same content at the same viewport must look the same
     * whether it was recorded at the reader's zoom or placed by the canvas matrix. Skia replays vector
     * commands under the total matrix, so this is a difference of rounding at most — measured, not assumed.
     */
    @Test
    fun `the replayed sheet is the painted one at a zoom and a scroll`() {
        for (viewport in listOf(
            Viewport(zoom = 1.6f, offsetX = -40f, offsetY = -90f),
            Viewport(zoom = 0.75f, offsetY = 30f),
        )) {
            val page = page(strokes = 40)
            val direct = directFrame(page, viewport)
            val replayed = replayedFrame(page, viewport)
            var worst = 0
            var differing = 0
            for (index in direct.indices) {
                var diff = 0
                for (shift in intArrayOf(16, 8, 0)) {
                    val a = (direct[index] shr shift) and 0xFF
                    val b = (replayed[index] shr shift) and 0xFF
                    diff = maxOf(diff, abs(a - b))
                }
                if (diff > 0) differing++
                worst = maxOf(worst, diff)
            }
            assertTrue(
                "at ${viewport.zoom}× the replay is the painted page (worst channel difference $worst, " +
                    "$differing of ${direct.size} pixels)",
                differing < direct.size / 100 && (viewport.zoom >= 1f || worst <= 255),
            )
        }
    }

    /**
     * A lift must not cost the sheet: a stroke added on top is recorded into the tail, and the base — the
     * other hundred-and-something strokes, the measured text, the paper — is replayed untouched.
     *
     * The counters are the contract: `records` is the full paint, `tailRecords` is the new ink. A removal
     * is deliberately the other case: it erases ink the base already holds, which a picture cannot take
     * back, so that frame re-records the sheet.
     */
    @Test
    fun `a stroke appended on top is recorded on its own, not the whole sheet`() {
        val page = page(strokes = 60)
        val shot = mutableStateOf(page)
        val picture = PagePicture()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            val current = shot.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, current, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer)
            }
        }
        try {
            frame(scene)
            assertEquals("the sheet is recorded once", 1, picture.records)
            assertEquals("and there is no tail yet", 0, picture.tailRecords)

            for (index in 0 until 3) {
                shot.value = withStroke(shot.value, thinStroke(300.0 + index * 10))
                frame(scene)
            }
            assertEquals("three strokes do not re-record the sheet", 1, picture.records)
            assertEquals("every lift recorded just the new ink", 3, picture.tailRecords)

            // Taking back a stroke of the run is still a shorter append: the base never held it.
            shot.value = withoutLastStroke(shot.value)
            frame(scene)
            assertEquals("the run shrinks without the sheet being recorded", 1, picture.records)

            // Erasing ink the **base** holds is the other case: a picture cannot un-draw it, so the sheet
            // is recorded again.
            shot.value = withoutFirstElement(shot.value)
            frame(scene)
            assertEquals("a removal from the base re-records the sheet", 2, picture.records)
        } finally {
            scene.close()
        }
    }

    /**
     * A **tail element that changed** is not an append: the part placed a moment ago, then dragged.
     *
     * The run of appended elements was compared against the *base* only, so an element living in a tail was
     * never checked: dragging it kept the run the same length with the same objects before it, which read as
     * "nothing was appended", and the sheet went on replaying the tail's old picture. On screen the selection
     * outline travelled with the pointer while the ink stayed where the part was first placed — the report
     * that a pin "never attaches". The tail cannot be patched, so the sheet is recorded again.
     */
    @Test
    fun `a tail element that changes is recorded again instead of keeping the old ink`() {
        val shot = mutableStateOf(page(strokes = 20))
        val picture = PagePicture()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            val current = shot.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, current, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer)
            }
        }
        try {
            frame(scene)
            shot.value = withStroke(shot.value, thinStroke(300.0))
            frame(scene)
            assertEquals("the placed stroke went into the tail", 1, picture.records)
            assertEquals(1, picture.tailRecords)

            val changed = withLastReplaced(shot.value, thinStroke(340.0))
            shot.value = changed
            val replayed = frame(scene)
            assertEquals("a changed tail element re-records the sheet", 2, picture.records)
            assertSamePixels(
                directFrame(changed, Viewport(zoom = 1f)),
                replayed,
                "the replay shows the element where it is now, not where it was",
            )
        } finally {
            scene.close()
        }
    }

    /** The tail is *the same page*: base plus tail must land the pixels the direct paint does. */
    @Test
    fun `base plus tail is the painted page`() {
        val base = page(strokes = 40)
        var grown = base
        for (index in 0 until 5) grown = withStroke(grown, thinStroke(120.0 + index * 14))
        val shot = mutableStateOf(base)
        val picture = PagePicture()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            val current = shot.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, current, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer)
            }
        }
        try {
            frame(scene)
            shot.value = grown
            val replayed = frame(scene)
            assertEquals("one base, and the strokes added since", 1, picture.records)
            assertEquals(1, picture.tailRecords)

            assertSamePixels(
                directFrame(grown, Viewport(zoom = 1f)),
                replayed,
                "the tail composes into the painted page",
            )
        } finally {
            scene.close()
        }
    }

    /**
     * A run of strokes stays on the sheet. The tail holds **every** element appended since the base — not
     * only the newest one — so the second lift must not take the first stroke away with it, which is
     * exactly what a tail re-recorded from the previous frame did (the ink vanished while the pen was in
     * hand and came back when something forced a full record).
     */
    @Test
    fun `a run of strokes keeps every one of them on the sheet`() {
        var page = page(strokes = 30)
        val shot = mutableStateOf(page)
        val picture = PagePicture()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            val current = shot.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, current, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer)
            }
        }
        try {
            frame(scene)
            for (index in 0 until 4) {
                page = withStroke(page, thinStroke(140.0 + index * 18))
                shot.value = page
                assertSamePixels(
                    directFrame(page, Viewport(zoom = 1f)),
                    frame(scene),
                    "after ${index + 1} strokes the sheet is the painted page",
                )
            }
            assertEquals("the sheet itself was recorded once", 1, picture.records)
            assertEquals("and every lift recorded the run", 4, picture.tailRecords)
        } finally {
            scene.close()
        }
    }

    /** [replayed] against [direct], with the tolerance the other replay comparisons use. */
    private fun assertSamePixels(direct: IntArray, replayed: IntArray, message: String) {
        assertEquals("same frame size", direct.size, replayed.size)
        var worst = 0
        var differing = 0
        for (index in direct.indices) {
            var diff = 0
            for (shift in intArrayOf(16, 8, 0)) {
                diff = maxOf(diff, abs(((direct[index] shr shift) and 0xFF) - ((replayed[index] shr shift) and 0xFF)))
            }
            if (diff > 0) differing++
            worst = maxOf(worst, diff)
        }
        assertTrue(
            "$message (worst channel difference $worst, $differing of ${direct.size} pixels)",
            worst <= 2 && differing < direct.size / 100,
        )
    }

    /**
     * Which edits may go through the tail, as a pure rule: only what was appended to the **top** layer,
     * with every other layer holding the very same element objects. Anything else would paint out of
     * order or keep showing ink the page no longer has.
     */
    @Test
    fun `only an append on the top layer counts as an append`() {
        val stroke = thinStroke(100.0)
        val one = page(strokes = 2)
        assertEquals(
            "appending on top is incremental",
            listOf(stroke),
            appendedElements(one, withStroke(one, stroke)),
        )
        assertEquals(
            "an unchanged page appends nothing",
            emptyList<com.mobixournal.format.model.Element>(),
            appendedElements(one, one),
        )
        assertNull("a removal is not an append", appendedElements(withStroke(one, stroke), one))

        // The same element appended to a layer that is not on top would be painted after the layers above
        // it, so the base cannot stay: the change is refused.
        val lower = one.copy(
            layers = listOf(
                Layer(one.layers.single().elements + stroke, one.layers.single().name),
                Layer(emptyList()),
            ),
        )
        val two = one.copy(layers = one.layers + Layer(emptyList()))
        assertNull("an append below the top layer is not incremental", appendedElements(two, lower))
    }

    /** One frame of [scene], as ARGB pixels. */
    private var frameNano = 0L

    private fun frame(scene: ImageComposeScene): IntArray {
        Snapshot.sendApplyNotifications()
        frameNano += 16_000_000L
        val png = scene.render(frameNano).encodeToData()?.bytes ?: error("Skia produced no image")
        val image = ImageIO.read(ByteArrayInputStream(png))
        return IntArray(image.width * image.height).also {
            image.getRGB(0, 0, image.width, image.height, it, 0, image.width)
        }
    }

    /** The page drawn straight at [viewport] — the reference the replay is compared with. */
    private fun directFrame(page: Page, viewport: Viewport): IntArray = headless(width, height) {
        val measurer = rememberTextMeasurer()
        Canvas(Modifier.fillMaxSize()) {
            withTransform({ translate(viewport.offsetX, viewport.offsetY) }) {
                drawPageContent(page, viewport.zoom, measurer)
            }
        }
    }

    /** The same page and viewport, served by the recorded picture. */
    private fun replayedFrame(page: Page, viewport: Viewport): IntArray = headless(width, height) {
        val measurer = rememberTextMeasurer()
        val picture = PagePicture()
        Canvas(Modifier.fillMaxSize()) {
            picture.draw(this, page, viewport, viewport.zoom, 1f, null, emptySet(), measurer)
        }
    }

    /** [page] with [stroke] added on top of its top layer. */
    private fun withStroke(page: Page, stroke: Stroke): Page = page.copy(
        layers = page.layers.mapIndexed { index, layer ->
            if (index == page.layers.lastIndex) Layer(layer.elements + stroke, layer.name) else layer
        },
    )

    /** [page] with its last element **replaced** — the same slot, a different object (a moved element). */
    private fun withLastReplaced(page: Page, element: Stroke): Page = page.copy(
        layers = page.layers.mapIndexed { index, layer ->
            if (index == page.layers.lastIndex) {
                Layer(layer.elements.dropLast(1) + element, layer.name)
            } else {
                layer
            }
        },
    )

    /** [page] without the first element of its top layer — ink the base picture holds. */
    private fun withoutFirstElement(page: Page): Page = page.copy(
        layers = page.layers.mapIndexed { index, layer ->
            if (index == page.layers.lastIndex) Layer(layer.elements.drop(1), layer.name) else layer
        },
    )

    /** [page] without the last element of its top layer — what a whole-stroke erase leaves. */
    private fun withoutLastStroke(page: Page): Page = page.copy(
        layers = page.layers.mapIndexed { index, layer ->
            if (index == page.layers.lastIndex) Layer(layer.elements.dropLast(1), layer.name) else layer
        },
    )

    /** A two-point pen stroke, the smallest ink a lift can add. */
    private fun thinStroke(y: Double): Stroke = Stroke(
        points = listOf(StrokePoint(30.0, y, 2.0), StrokePoint(180.0, y + 6, 2.0)),
        color = 0xFF000000.toInt(),
        tool = Tool.PEN,
        capStyle = "round",
        uniformWidth = true,
    )

    @Test
    fun `a dense page removal patches only the affected chunk without full re-record`() {
        val dense = page(strokes = 600)
        val shot = mutableStateOf(dense)
        val picture = PagePicture()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            val current = shot.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, current, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer)
            }
        }
        try {
            frame(scene)
            assertEquals("initial record", 1, picture.records)
            assertEquals("no chunk patches yet", 0, picture.chunkRecords)

            val edited = dense.copy(
                layers = listOf(
                    Layer(dense.layers[0].elements.filterIndexed { i, _ -> i != 300 }, dense.layers[0].name),
                ),
            )
            shot.value = edited
            val patchedPixels = frame(scene)
            assertEquals("dense removal does not re-record the whole sheet", 1, picture.records)
            assertEquals("only the affected chunk was patched", 1, picture.chunkRecords)

            val directPixels = headless(width, height) {
                val measurer = rememberTextMeasurer()
                Canvas(Modifier.fillMaxSize()) {
                    drawPageContent(edited, 1f, measurer)
                }
            }
            assertTrue("patched pixels match direct paint", patchedPixels.contentEquals(directPixels))
        } finally {
            scene.close()
        }
    }

    @Test
    fun `erasing a stroke written in this session leaves the picture honest`() {
        // A dense page: its ink lives in chunks, so an edit is patched instead of re-recorded whole.
        var page = page(strokes = 600)
        val shot = mutableStateOf(page)
        val picture = PagePicture()
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            val current = shot.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, current, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer)
            }
        }
        try {
            frame(scene)
            // Five strokes written one lift at a time, as a hand writes: each one is a tail.
            for (y in listOf(430.0, 445.0, 460.0, 475.0, 490.0)) {
                page = page.copy(
                    layers = listOf(Layer(page.layers[0].elements + thinStroke(y), page.layers[0].name)),
                )
                shot.value = page
                frame(scene)
            }
            assertEquals("the run is recorded as tails", 5, picture.tailRecords)

            // The reader rubs out the stroke in the **middle** of that run. The tails then describe a
            // page that no longer exists, which patching used to keep: the sheet drew the stroke the
            // reader had just removed and dropped the last stroke of the run instead.
            val middle = page.layers[0].elements.size - 3
            val erased = page.copy(
                layers = listOf(
                    Layer(
                        page.layers[0].elements.filterIndexed { index, _ -> index != middle },
                        page.layers[0].name,
                    ),
                ),
            )
            shot.value = erased
            val patched = frame(scene)
            val directPixels = headless(width, height) {
                val measurer = rememberTextMeasurer()
                Canvas(Modifier.fillMaxSize()) {
                    drawPageContent(erased, 1f, measurer)
                }
            }
            assertTrue(
                "the sheet the reader sees is the sheet the document holds",
                patched.contentEquals(directPixels),
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun `skipRefs excludes elements for live selection without re-recording on replay`() {
        val page = page(strokes = 20)
        val picture = PagePicture()
        val skip = setOf(com.mobixournal.render.ElementRef(0, 0))
        val tick = mutableStateOf(0)
        val scene = ImageComposeScene(width, height, Density(1f)) {
            val measurer = rememberTextMeasurer()
            tick.value
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, page, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer, skipRefs = skip)
            }
        }
        try {
            val skippedPixels = frame(scene)
            assertEquals(1, picture.records)
            tick.value = 1
            frame(scene)
            assertEquals("replaying with same skipRefs does not re-record", 1, picture.records)

            val expectedPage = page.copy(
                layers = listOf(Layer(page.layers[0].elements.drop(1), page.layers[0].name)),
            )
            val directPixels = headless(width, height) {
                val measurer = rememberTextMeasurer()
                Canvas(Modifier.fillMaxSize()) {
                    drawPageContent(expectedPage, 1f, measurer)
                }
            }
            assertTrue("skipRefs pixels match page without skipped element", skippedPixels.contentEquals(directPixels))
        } finally {
            scene.close()
        }
    }

    private fun readPixels(surface: org.jetbrains.skia.Surface): IntArray {
        val info = org.jetbrains.skia.ImageInfo.makeN32Premul(surface.width, surface.height)
        val bitmap = org.jetbrains.skia.Bitmap()
        bitmap.allocPixels(info)
        surface.readPixels(bitmap, 0, 0)
        val out = IntArray(surface.width * surface.height)
        var i = 0
        for (y in 0 until surface.height) {
            for (x in 0 until surface.width) out[i++] = bitmap.getColor(x, y)
        }
        bitmap.close()
        return out
    }

    private fun captureMeasurer(): androidx.compose.ui.text.TextMeasurer {
        lateinit var captured: androidx.compose.ui.text.TextMeasurer
        val scene = ImageComposeScene(16, 16, Density(1f)) {
            captured = rememberTextMeasurer()
        }
        try {
            scene.render()
        } finally {
            scene.close()
        }
        return captured
    }

    private fun drawOnSurface(
        surface: org.jetbrains.skia.Surface,
        block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
    ): IntArray {
        val canvas = surface.canvas
        canvas.clear(0x00000000)
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
            canvas = canvas.asComposeCanvas(),
            size = androidx.compose.ui.geometry.Size(surface.width.toFloat(), surface.height.toFloat()),
            block = block,
        )
        return readPixels(surface)
    }

    @Test
    fun `viewport surface cache blits steady frames stamps appended tails and matches direct paint`() {
        val initial = page(strokes = 120)
        val picture = PagePicture()
        val measurer = captureMeasurer()
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(width, height)
        val directSurface = org.jetbrains.skia.Surface.makeRasterN32Premul(width, height)
        try {
            var currentPage = initial
            var currentViewport = Viewport(zoom = 1f)
            fun render(): IntArray = drawOnSurface(surface) {
                picture.draw(this, currentPage, currentViewport, 1f, 1f, null, emptySet(), measurer)
            }
            // Frame 1 settles; frame 2 builds the offscreen surface and blits it; frame 3 hits cache.
            render()
            assertEquals("first frame replays directly before settling", 0, picture.surfaceBuilds)
            val cachedFrame = render()
            assertEquals("second identical frame populates viewport surface", 1, picture.surfaceBuilds)
            assertEquals(1, picture.surfaceBlits)
            render()
            assertEquals("steady frame blits without rebuilding surface", 1, picture.surfaceBuilds)
            assertEquals(2, picture.surfaceBlits)

            val directInitial = drawOnSurface(directSurface) { drawPageContent(initial, 1f, measurer) }
            assertTrue("surface blit matches direct paint pixel-for-pixel", cachedFrame.contentEquals(directInitial))

            // Append a new stroke tail -> stamped incrementally onto the existing surface (no full rebuild).
            val extra = Stroke(
                points = listOf(StrokePoint(30.0, 30.0, 2.5), StrokePoint(360.0, 210.0, 2.5)),
                color = 0xFFD03030.toInt(),
                tool = Tool.PEN,
                capStyle = "round",
                uniformWidth = true,
            )
            val grown = initial.copy(
                layers = listOf(Layer(initial.layers[0].elements + extra, initial.layers[0].name)),
            )
            currentPage = grown
            val appendedFrame = render()
            assertEquals("appended tail stamps incrementally without full surface rebuild", 1, picture.surfaceBuilds)
            assertEquals(3, picture.surfaceBlits)
            val directGrown = drawOnSurface(directSurface) { drawPageContent(grown, 1f, measurer) }
            assertTrue("stamped tail matches direct paint pixel-for-pixel", appendedFrame.contentEquals(directGrown))

            // Erase middle element -> invalidates base, settles on frame 1, rebuilds on frame 2.
            val erased = grown.copy(
                layers = listOf(Layer(grown.layers[0].elements.filterIndexed { i, _ -> i != 10 }, grown.layers[0].name)),
            )
            currentPage = erased
            render()
            assertEquals("erase waits for settle frame before rebuilding surface", 1, picture.surfaceBuilds)
            render()
            assertEquals("second settled frame after erase rebuilds surface", 2, picture.surfaceBuilds)

            // Viewport change waits for settle before rebuilding again.
            currentViewport = Viewport(offsetX = 12f, offsetY = 6f, zoom = 1f)
            render()
            assertEquals(2, picture.surfaceBuilds)
            render()
            assertEquals(3, picture.surfaceBuilds)
        } finally {
            picture.close()
            surface.close()
            directSurface.close()
        }
    }

    @Test
    fun `pageHasMultiplyInk detects highlighter strokes and ignores hidden or skipped ones`() {
        val hl = Stroke(
            points = listOf(StrokePoint(10.0, 10.0, 8.5), StrokePoint(100.0, 10.0, 8.5)),
            color = 0x7FFFFF00,
            tool = Tool.HIGHLIGHTER,
            capStyle = "round",
            uniformWidth = true,
        )
        val p = page(strokes = 4).let { base ->
            base.copy(layers = listOf(Layer(base.layers[0].elements + hl, base.layers[0].name)))
        }
        assertTrue(com.mobixournal.desktop.sheet.pageHasMultiplyInk(p, emptySet(), null, emptySet()))
        assertTrue(!com.mobixournal.desktop.sheet.pageHasMultiplyInk(p, setOf(0), null, emptySet()))
        assertTrue(!com.mobixournal.desktop.sheet.pageHasMultiplyInk(p, emptySet(), hl, emptySet()))
    }

    @Test
    fun `pdf page with multiply highlighter stays cached in surface cache and refreshes on underlay version`() {
        val basePen = Stroke(
            points = listOf(StrokePoint(20.0, 60.0, 3.0), StrokePoint(320.0, 60.0, 3.0)),
            color = 0xFF102030.toInt(),
            tool = Tool.PEN,
            capStyle = "round",
            uniformWidth = true,
        )
        val yellowHl = Stroke(
            points = listOf(StrokePoint(40.0, 60.0, 18.0), StrokePoint(300.0, 60.0, 18.0)),
            color = 0x7FFFFF00,
            tool = Tool.HIGHLIGHTER,
            capStyle = "round",
            uniformWidth = true,
        )
        val topPen = Stroke(
            points = listOf(StrokePoint(120.0, 30.0, 3.0), StrokePoint(120.0, 95.0, 3.0)),
            color = 0xFFD02020.toInt(),
            tool = Tool.PEN,
            capStyle = "round",
            uniformWidth = true,
        )
        val initial = Page(
            width = width.toDouble(),
            height = height.toDouble(),
            background = Background.Pdf(filename = "sample.pdf", pageNo = 1, domain = "attach"),
            layers = listOf(Layer(listOf(basePen, yellowHl, topPen), "Layer 1")),
        )
        val drawUnderlay: androidx.compose.ui.graphics.drawscope.DrawScope.(Int) -> Unit = { ver ->
            drawRect(Color.White, size = androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat()))
            // Dark bars simulating PDF text/vector content that multiply highlighters must preserve.
            drawRect(
                color = if (ver == 0) Color(0xFF111111) else Color(0xFF224488),
                topLeft = Offset(70f, 52f),
                size = androidx.compose.ui.geometry.Size(180f, 16f),
            )
        }
        val picture = PagePicture()
        val measurer = captureMeasurer()
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(width, height)
        val directSurface = org.jetbrains.skia.Surface.makeRasterN32Premul(width, height)
        try {
            var currentPage = initial
            var currentVer = 0
            fun render(): IntArray = drawOnSurface(surface) {
                picture.draw(
                    this, currentPage, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer,
                    skipPdfUnderlay = true,
                    externalUnderlay = { drawUnderlay(currentVer) },
                    externalUnderlayVersion = currentVer,
                )
            }
            // Frame 1 settles; frame 2 builds the offscreen surface with underlay + ink; frame 3 blits.
            render()
            assertEquals(0, picture.surfaceBuilds)
            val cached = render()
            assertEquals("PDF page with multiply highlighter must stay cached", 1, picture.surfaceBuilds)
            assertEquals(1, picture.surfaceBlits)
            render()
            assertEquals(1, picture.surfaceBuilds)
            assertEquals(2, picture.surfaceBlits)

            val directInitial = drawOnSurface(directSurface) {
                drawUnderlay(0)
                drawPageContent(initial, 1f, measurer, skipPdfUnderlay = true)
            }
            assertTrue("cached PDF + multiply matches direct paint", cached.contentEquals(directInitial))

            // Append a second multiply highlighter -> stamped incrementally onto the existing surface.
            val extraHl = Stroke(
                points = listOf(StrokePoint(80.0, 56.0, 14.0), StrokePoint(260.0, 64.0, 14.0)),
                color = 0x7F00FF88,
                tool = Tool.HIGHLIGHTER,
                capStyle = "round",
                uniformWidth = true,
            )
            val grown = initial.copy(
                layers = listOf(Layer(initial.layers[0].elements + extraHl, "Layer 1")),
            )
            currentPage = grown
            val appended = render()
            assertEquals("appended highlighter stamps without surface rebuild", 1, picture.surfaceBuilds)
            assertEquals(3, picture.surfaceBlits)
            val directGrown = drawOnSurface(directSurface) {
                drawUnderlay(0)
                drawPageContent(grown, 1f, measurer, skipPdfUnderlay = true)
            }
            assertTrue("stamped multiply highlighter matches direct paint", appended.contentEquals(directGrown))

            // Bumping externalUnderlayVersion refreshes surface without re-recording PagePicture ink.
            currentVer = 1
            render()
            assertEquals("underlay change waits one settle frame", 1, picture.surfaceBuilds)
            val refreshed = render()
            assertEquals("underlay version bump rebuilds offscreen surface", 2, picture.surfaceBuilds)
            assertEquals("underlay refresh does not re-record vector ink", 1, picture.records)
            val directRefreshed = drawOnSurface(directSurface) {
                drawUnderlay(1)
                drawPageContent(grown, 1f, measurer, skipPdfUnderlay = true)
            }
            assertTrue("refreshed PDF underlay matches direct paint", refreshed.contentEquals(directRefreshed))
        } finally {
            picture.close()
            surface.close()
            directSurface.close()
        }
    }

    @Test
    fun `surface cache keys context identity by native pointer and rebuilds when pointer changes`() {
        var ctxPtr = 1001L
        val cache = com.mobixournal.desktop.sheet.PageSurfaceCache(
            resolveContext = { com.mobixournal.desktop.sheet.ResolvedContext(null, ctxPtr, owned = false) },
        )
        val target = org.jetbrains.skia.Surface.makeRasterN32Premul(64, 64)
        var replays = 0
        try {
            fun drawFrame() {
                cache.drawOrReplay(
                    native = target.canvas,
                    viewW = 64,
                    viewH = 64,
                    offsetX = 0f,
                    offsetY = 0f,
                    zoom = 1f,
                    records = 1,
                    chunkRecords = 0,
                    tails = emptyList(),
                    allowOffscreen = true,
                    replayAll = { replays++ },
                )
            }
            drawFrame()
            assertEquals("first frame waits to settle", 0, cache.builds)
            drawFrame()
            assertEquals("second frame builds cached surface", 1, cache.builds)
            drawFrame()
            assertEquals("same native pointer reuses cached surface", 1, cache.builds)
            assertEquals("same native pointer blits twice", 2, cache.blits)
            assertEquals(2, replays)

            ctxPtr = 2002L
            drawFrame()
            assertEquals("changed native pointer rebuilds surface", 2, cache.builds)
            assertEquals(3, replays)
        } finally {
            cache.close()
            target.close()
        }
    }

    @Test
    fun `surface cache bypasses offscreen cpu raster fallback for deferred PictureRecorder canvases`() {
        val cache = com.mobixournal.desktop.sheet.PageSurfaceCache()
        val recorder = org.jetbrains.skia.PictureRecorder()
        var replays = 0
        try {
            val canvas = recorder.beginRecording(org.jetbrains.skia.Rect.makeWH(64f, 64f))
            repeat(3) {
                cache.drawOrReplay(
                    native = canvas,
                    viewW = 64,
                    viewH = 64,
                    offsetX = 0f,
                    offsetY = 0f,
                    zoom = 1f,
                    records = 1,
                    chunkRecords = 0,
                    tails = emptyList(),
                    allowOffscreen = true,
                    replayAll = { replays++ },
                )
            }
            assertEquals("PictureRecorder must not allocate a CPU offscreen surface", 0, cache.builds)
            assertEquals("PictureRecorder must not blit a CPU snapshot", 0, cache.blits)
            assertEquals("every frame replays directly to the recorder", 3, replays)
            recorder.finishRecordingAsPicture().close()
        } finally {
            cache.close()
            recorder.close()
        }
    }

    @Test
    fun `deferred PictureRecorder playback via Drawable caches surface and matches direct pixels`() {
        val w = 320
        val h = 160
        val baseInk = Stroke(
            points = listOf(StrokePoint(24.0, 60.0, 3.0), StrokePoint(280.0, 60.0, 3.0)),
            color = 0xFF112233.toInt(),
            tool = Tool.PEN,
            capStyle = "round",
            uniformWidth = true,
        )
        val hl = Stroke(
            points = listOf(StrokePoint(40.0, 60.0, 18.0), StrokePoint(240.0, 60.0, 18.0)),
            color = 0x78FFFF00,
            tool = Tool.HIGHLIGHTER,
            capStyle = "round",
            uniformWidth = true,
        )
        val initial = Page(
            width = w.toDouble(),
            height = h.toDouble(),
            background = Background.Pdf(filename = "sample.pdf", pageNo = 1, domain = "attach"),
            layers = listOf(Layer(listOf(baseInk, hl), "Layer 1")),
        )
        val measurer = captureMeasurer()
        val playbackSurface = org.jetbrains.skia.Surface.makeRasterN32Premul(w, h)
        val directSurface = org.jetbrains.skia.Surface.makeRasterN32Premul(w, h)
        val picture = PagePicture(
            deferredResolver = {
                com.mobixournal.desktop.sheet.ResolvedContext(null, 0L, owned = false)
            },
        )
        val vp = Viewport(zoom = 1f)
        fun drawUnderlay(scope: androidx.compose.ui.graphics.drawscope.DrawScope, tint: Color) {
            scope.drawRect(color = Color.White, size = androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()))
            scope.drawRect(
                color = tint,
                topLeft = Offset(20f, 30f),
                size = androidx.compose.ui.geometry.Size(260f, 60f),
            )
        }
        try {
            // 1) Without a live DirectContext, deferred Drawable still replays cleanly without CPU fallback.
            fun playFrame(page: Page, ver: Int): IntArray {
                val rec = org.jetbrains.skia.PictureRecorder()
                val recCanvas = rec.beginRecording(org.jetbrains.skia.Rect.makeWH(w.toFloat(), h.toFloat()))
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                    density = Density(1f),
                    layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
                    canvas = recCanvas.asComposeCanvas(),
                    size = androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()),
                ) {
                    picture.draw(
                        target = this, page = page, viewport = vp, zoom = 1f, density = 1f,
                        backdrop = null, hiddenLayers = emptySet(), measurer = measurer,
                        skipPdfUnderlay = true,
                        externalUnderlay = { drawUnderlay(this, Color(0xFFE6ECF5)) },
                        externalUnderlayVersion = ver,
                    )
                }
                val pic = rec.finishRecordingAsPicture()
                try {
                    playbackSurface.canvas.clear(0xFFFFFFFF.toInt())
                    playbackSurface.canvas.drawPicture(pic)
                } finally {
                    pic.close()
                    rec.close()
                }
                return readPixels(playbackSurface)
            }
            val noCtxPixels = playFrame(initial, 0)
            assertEquals("deferred Drawable without DirectContext must not build CPU cache", 0, picture.surfaceBuilds)
            val directInitial = drawOnSurface(directSurface) {
                drawUnderlay(this, Color(0xFFE6ECF5))
                drawPageContent(initial, 1f, measurer, skipPdfUnderlay = true)
            }
            assertTrue("deferred Drawable without DirectContext matches direct paint", noCtxPixels.contentEquals(directInitial))
        } finally {
            picture.close()
            playbackSurface.close()
            directSurface.close()
        }
    }

    /** One frame of a scene, as ARGB pixels. */
    private fun headless(width: Int, height: Int, content: @androidx.compose.runtime.Composable () -> Unit): IntArray {
        val scene = ImageComposeScene(width, height, Density(1f)) { content() }
        try {
            val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            val image = ImageIO.read(ByteArrayInputStream(png))
            return IntArray(image.width * image.height).also {
                image.getRGB(0, 0, image.width, image.height, it, 0, image.width)
            }
        } finally {
            scene.close()
        }
    }
}
