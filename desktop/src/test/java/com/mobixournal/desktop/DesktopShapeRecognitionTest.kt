package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PageInkGesture
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.FigureChoices

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.render.FigurePins
import com.mobixournal.render.InkPointer
import com.mobixournal.render.InkPointerPhase
import com.mobixournal.render.ParametricShapes
import com.mobixournal.render.PointerKind
import com.mobixournal.render.ShapeDwell
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.ShapeSnapGuide
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Shape recognition on desktop: freehand strokes snap to geometric primitives on lift when
 * [DesktopSettings.recognizeShapes] is enabled, matching mobile behavior.
 */
class DesktopShapeRecognitionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun notebook(): File = temp.newFile("recognition.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(1))
    }

    private fun fixture(recognizeShapes: Boolean): Pair<DesktopTab, PageInkGesture> {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook()))
        tab.fit = FitMode.NONE
        tab.viewport = Viewport(zoom = 1f)
        val page = tab.document.page(0)
        val draft = mutableStateListOf<InkSample>()
        val gesture = PageInkGesture(
            tab = tab,
            tool = DesktopTool.PEN,
            ink = DesktopInk(width = 4f),
            view = { tab.viewport },
            pageW = page.width.toFloat(),
            pageH = page.height.toFloat(),
            density = 1f,
            draft = draft,
            onEdited = {},
            startOnDown = true,
            recognition = if (recognizeShapes) ShapeRecognition.ON_LIFT else ShapeRecognition.OFF,
        )
        return tab to gesture
    }

    private fun pointer(x: Float, y: Float, phase: InkPointerPhase, timeMs: Long) = InkPointer(
        id = 1,
        x = x,
        y = y,
        pressure = 1f,
        timeMs = timeMs,
        tool = PointerKind.STYLUS,
        phase = phase,
        buttons = InkPointer.PRIMARY,
    )

    private fun drawCorners(gesture: PageInkGesture, corners: List<Pair<Float, Float>>) {
        var time = 1_000L
        gesture.down(pointer(corners[0].first, corners[0].second, InkPointerPhase.DOWN, time))
        for (edge in 1 until corners.size) {
            val (x0, y0) = corners[edge - 1]
            val (x1, y1) = corners[edge]
            for (step in 1..15) {
                time += 8
                val t = step / 15f
                gesture.move(pointer(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, InkPointerPhase.MOVE, time))
            }
        }
        gesture.up(pointer(corners.last().first, corners.last().second, InkPointerPhase.UP, time + 8))
    }

    @Test
    fun aDrawnRectangleBecomesAParametricShapeOnLiftWhenEnabled() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            val corners = listOf(100f to 100f, 300f to 100f, 300f to 250f, 100f to 250f, 100f to 100f)
            drawCorners(gesture, corners)

            val shapes = tab.document.page(0).layers.flatMap { it.elements }
                .filterIsInstance<ParametricShapeElement>()
            assertEquals("lift commits a parametric shape", 1, shapes.size)
            assertEquals(ParametricShapes.RECTANGLE, shapes[0].shape)
            assertEquals("four rectangle vertices", 4, shapes[0].vertices.size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun aDrawnTriangleBecomesAParametricShapeOnLiftWhenEnabled() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            val corners = listOf(150f to 100f, 250f to 250f, 50f to 250f, 150f to 100f)
            drawCorners(gesture, corners)

            val shapes = tab.document.page(0).layers.flatMap { it.elements }
                .filterIsInstance<ParametricShapeElement>()
            assertEquals("lift commits a parametric triangle", 1, shapes.size)
            assertEquals(ParametricShapes.TRIANGLE, shapes[0].shape)
            assertEquals("three triangle vertices", 3, shapes[0].vertices.size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun aDrawnRectangleStaysRawInkWhenRecognitionIsDisabled() {
        val (tab, gesture) = fixture(recognizeShapes = false)
        try {
            val corners = listOf(100f to 100f, 300f to 100f, 300f to 250f, 100f to 250f, 100f to 100f)
            drawCorners(gesture, corners)

            val shapes = tab.document.page(0).layers.flatMap { it.elements }
                .filterIsInstance<ParametricShapeElement>()
            assertTrue("no parametric shape committed", shapes.isEmpty())

            val strokes = tab.document.page(0).layers.flatMap { it.elements }
                .filterIsInstance<Stroke>()
            assertEquals("committed as raw ink stroke", 2, strokes.size) // 1 initial + 1 drawn
            assertTrue("retains multi-point hand-drawn path", strokes.last().points.size > 10)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun theRecognitionRowPicksOneAnswerAndPersistsIt() {
        val file = temp.newFile("fig-settings.properties")
        val store = DesktopSettings(file)
        assertFalse("lift is off by default", store.recognizeShapes)
        assertTrue("on hold by default", store.recognizeOnHold)

        val choices = FigureChoices(store)
        assertEquals(ShapeRecognition.ON_HOLD, choices.recognition)

        choices.chooseRecognition(ShapeRecognition.ON_LIFT)
        assertEquals(ShapeRecognition.ON_LIFT, choices.recognition)
        assertTrue("the lift is on", choices.recognizeShapes)
        assertFalse("and the hold went off with it", choices.recognizeOnHold)
        assertTrue(store.recognizeShapes)
        assertFalse(store.recognizeOnHold)

        choices.chooseRecognition(ShapeRecognition.OFF)
        assertEquals(ShapeRecognition.OFF, choices.recognition)

        // Reload from disk: the row's answer survives a reopen, and nothing is left ticking.
        val reloaded = DesktopSettings(file)
        assertFalse(reloaded.recognizeShapes)
        assertFalse(reloaded.recognizeOnHold)
        assertEquals(ShapeRecognition.OFF, FigureChoices(reloaded).recognition)
    }

    @Test
    fun oneTriggerAtATimeWhicheverAnswerIsPicked() {
        val choices = FigureChoices(DesktopSettings(temp.newFile("fig-exclusive.properties")))
        for (answer in ShapeRecognition.entries) {
            choices.chooseRecognition(answer)
            assertEquals(answer, choices.recognition)
            assertFalse(
                "the two stored flags are never both on (after ${answer.label})",
                choices.recognizeShapes && choices.recognizeOnHold,
            )
        }
    }

    @Test
    fun twoStepUndoRestoresRawInkThenRemovesAndAutoCompacts() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            val corners = listOf(100f to 100f, 300f to 100f, 300f to 250f, 100f to 250f, 100f to 100f)
            drawCorners(gesture, corners)
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>().size)

            // 1st Undo restores raw freehand stroke.
            assertTrue(tab.undo())
            val afterFirstUndo = tab.document.page(0).layers.flatMap { it.elements }
            assertTrue(afterFirstUndo.filterIsInstance<ParametricShapeElement>().isEmpty())
            assertEquals(2, afterFirstUndo.filterIsInstance<Stroke>().size)

            // 2nd Undo removes it back to original single initial stroke.
            assertTrue(tab.undo())
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)

            // Redo restores raw then snapped shape.
            assertTrue(tab.redo())
            assertEquals(2, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)
            assertTrue(tab.redo())
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>().size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun twoStepUndoAutoCompactsWhenDrawingAnotherStrokeWithoutUndoing() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            val corners = listOf(100f to 100f, 300f to 100f, 300f to 250f, 100f to 250f, 100f to 100f)
            drawCorners(gesture, corners)
            // Squiggle that will not recognise as a primitive.
            drawCorners(gesture, listOf(400f to 100f, 430f to 160f, 460f to 90f, 500f to 180f, 530f to 110f))
            assertTrue(tab.undo()) // removes squiggle
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>().size)
            assertTrue(tab.undo()) // jumps directly past compacted raw intermediate
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun composeOnHoldDwellSnapsAndUpdatesDetentGuideWithoutPacketStream() {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook()))
        try {
            tab.fit = FitMode.NONE
            tab.viewport = Viewport(zoom = 1f)
            val page = tab.document.page(0)
            val draft = mutableStateListOf<InkSample>()
            val guideState = mutableStateOf<ShapeSnapGuide?>(null)
            val gesture = PageInkGesture(
                tab = tab,
                tool = DesktopTool.PEN,
                ink = DesktopInk(width = 4f),
                view = { tab.viewport },
                pageW = page.width.toFloat(),
                pageH = page.height.toFloat(),
                density = 1f,
                draft = draft,
                onEdited = {},
                startOnDown = true,
                recognition = ShapeRecognition.ON_HOLD,
                shapeSnapGuide = guideState,
            )

            gesture.down(pointer(100f, 100f, InkPointerPhase.DOWN, 1_000L))
            for (i in 1..12) {
                gesture.move(pointer(100f + i * 10f, 100f, InkPointerPhase.MOVE, 1_000L + i * 10L))
            }
            gesture.dwellCheck(System.nanoTime() + ShapeDwell.MS_NANOS + 50_000_000L)
            assertEquals("preview snapped to 2-point line", 2, draft.size)

            // Drag tip near 45° relative to start (100,100) to activate detent guide.
            gesture.move(pointer(200f, 195f, InkPointerPhase.MOVE, 1_500L))
            assertEquals(45, guideState.value?.angleDeg)

            gesture.up(pointer(200f, 195f, InkPointerPhase.UP, 1_600L))
            assertEquals("guide cleared on lift", null, guideState.value)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun multiStrokeArrowSetsFigurePinsOnDesktop() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            // Shaft from (100, 200) -> (260, 200)
            drawCorners(gesture, listOf(100f to 200f, 260f to 200f))
            // Chevron arrowhead near tip (260, 200)
            drawCorners(gesture, listOf(230f to 175f, 260f to 200f, 230f to 225f))

            val strokes = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals("two-stroke arrow merges into one stroke", 2, strokes.size)
            assertTrue("merged arrow carries FigurePins.FIGURE_ATTRS", strokes.last().extraAttrs.containsKey(FigurePins.FIGURE_ATTRS.keys.first()))
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun multiStrokeHoldPreviewsArrowAndAllowsKeepInk() {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook()))
        try {
            tab.fit = FitMode.NONE
            tab.viewport = Viewport(zoom = 1f)
            val page = tab.document.page(0)
            val draft = mutableStateListOf<InkSample>()
            val gesture = PageInkGesture(
                tab = tab,
                tool = DesktopTool.PEN,
                ink = DesktopInk(width = 4f),
                view = { tab.viewport },
                pageW = page.width.toFloat(),
                pageH = page.height.toFloat(),
                density = 1f,
                draft = draft,
                onEdited = {},
                startOnDown = true,
                recognition = ShapeRecognition.ON_HOLD,
            )

            // Draw straight shaft first.
            drawCorners(gesture, listOf(100f to 200f, 260f to 200f))
            assertTrue(tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size == 2)

            // Start drawing chevron near tip (260, 200) and hold without lifting.
            val chevron = listOf(230f to 175f, 245f to 187.5f, 260f to 200f, 245f to 212.5f, 230f to 225f)
            gesture.down(pointer(chevron[0].first, chevron[0].second, InkPointerPhase.DOWN, 2_000L))
            chevron.drop(1).forEachIndexed { idx, (x, y) ->
                gesture.move(pointer(x, y, InkPointerPhase.MOVE, 2_010L + idx * 10L))
            }
            gesture.dwellCheck(System.nanoTime() + ShapeDwell.MS_NANOS + 50_000_000L)
            assertTrue("candidate pill populated during hold", tab.shapeCandidates.hasCandidates)
            assertEquals("Arrow", tab.shapeCandidates.active?.selected?.label)

            // Switch via Surface Dial step backward to "Keep ink", preserving raw stroke.
            val steppedLabel = tab.shapeCandidates.step(-1)
            assertEquals("Keep ink", steppedLabel)
            gesture.up(pointer(chevron.last().first, chevron.last().second, InkPointerPhase.UP, 2_500L))

            val strokes = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals("Keep ink must commit chevron as separate raw stroke", 3, strokes.size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun postSnapCandidatePillAndDialCyclingSwitchBetweenShapesAndKeepInk() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            val square = listOf(100f to 100f, 220f to 100f, 220f to 218f, 100f to 218f, 100f to 100f)
            drawCorners(gesture, square)
            assertTrue("post-snap candidate pill should appear", tab.shapeCandidates.hasCandidates)
            assertEquals("Square", tab.shapeCandidates.active?.selected?.label)

            // Step to Rectangle via Surface Dial cycling.
            assertEquals("Rectangle", tab.shapeCandidates.step(1))
            val shapes = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<ParametricShapeElement>()
            assertEquals(1, shapes.size)

            // Select Keep ink directly from pill -> restores raw ink stroke without erasing it.
            val keepIdx = tab.shapeCandidates.active!!.candidates.indexOfFirst { it.isKeepInk }
            assertTrue(keepIdx >= 0)
            assertTrue(tab.shapeCandidates.select(keepIdx))
            val afterKeep = tab.document.page(0).layers.flatMap { it.elements }
            assertTrue("Keep ink replaces parametric shape with raw stroke", afterKeep.filterIsInstance<ParametricShapeElement>().isEmpty())
            assertTrue("raw stroke preserved", afterKeep.filterIsInstance<Stroke>().size == 2)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun contextAwareSnapAlignsParallelLineGuideDuringDesktopHoldDrag() {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook()))
        try {
            tab.fit = FitMode.NONE
            tab.viewport = Viewport(zoom = 1f)
            // Seed a 45° reference figure line on the active layer.
            val refLine = Stroke(
                tool = com.mobixournal.format.model.Tool.PEN,
                color = 0xFF000000.toInt(),
                capStyle = "round",
                points = listOf(
                    com.mobixournal.format.model.StrokePoint(50.0, 50.0, 2.0),
                    com.mobixournal.format.model.StrokePoint(150.0, 150.0, 2.0),
                ),
                uniformWidth = true,
                extraAttrs = FigurePins.FIGURE_ATTRS,
            )
            tab.document.editPage(0) { page ->
                val l = page.layers.last()
                page.copy(layers = page.layers.dropLast(1) + l.copy(elements = l.elements + refLine))
            }

            val page = tab.document.page(0)
            val draft = mutableStateListOf<InkSample>()
            val guideState = mutableStateOf<ShapeSnapGuide?>(null)
            val gesture = PageInkGesture(
                tab = tab,
                tool = DesktopTool.PEN,
                ink = DesktopInk(width = 4f),
                view = { tab.viewport },
                pageW = page.width.toFloat(),
                pageH = page.height.toFloat(),
                density = 1f,
                draft = draft,
                onEdited = {},
                startOnDown = true,
                recognition = ShapeRecognition.ON_HOLD,
                shapeSnapGuide = guideState,
            )
            gesture.down(pointer(200f, 100f, InkPointerPhase.DOWN, 1_000L))
            for (i in 1..10) {
                gesture.move(pointer(200f + i * 10f, 100f, InkPointerPhase.MOVE, 1_000L + i * 10L))
            }
            gesture.dwellCheck(System.nanoTime() + ShapeDwell.MS_NANOS + 50_000_000L)
            // Drag near 43° -> snaps Parallel to the 45° reference line.
            gesture.move(pointer(273f, 168f, InkPointerPhase.MOVE, 1_500L))
            assertEquals("Parallel", guideState.value?.label)
            gesture.up(pointer(273f, 168f, InkPointerPhase.UP, 1_600L))
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun plainLineOnLiftDoesNotShowCandidatePill() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            drawCorners(gesture, listOf(100f to 100f, 260f to 100f))
            assertFalse("unambiguous plain line must not open candidate pill", tab.shapeCandidates.hasCandidates)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun onHoldWithoutHoldingDoesNotSnapMultiStrokeArrowOnLift() {
        val tab = DesktopTabs().open(DocumentLoader.load(notebook()))
        try {
            tab.fit = FitMode.NONE
            tab.viewport = Viewport(zoom = 1f)
            val page = tab.document.page(0)
            val draft = mutableStateListOf<InkSample>()
            val gesture = PageInkGesture(
                tab = tab,
                tool = DesktopTool.PEN,
                ink = DesktopInk(width = 4f),
                view = { tab.viewport },
                pageW = page.width.toFloat(),
                pageH = page.height.toFloat(),
                density = 1f,
                draft = draft,
                onEdited = {},
                startOnDown = true,
                recognition = ShapeRecognition.ON_HOLD,
            )
            // Draw shaft then chevron without dwelling/holding.
            drawCorners(gesture, listOf(100f to 200f, 260f to 200f))
            drawCorners(gesture, listOf(230f to 175f, 260f to 200f, 230f to 225f))

            val strokes = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals("ON_HOLD without holding must keep both strokes separate", 3, strokes.size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun standaloneDigitsAndMultiStrokeCharactersStayRawInkAtHighZoomInOnLift() {
        val (tab, gesture) = fixture(recognizeShapes = true)
        try {
            tab.viewport = Viewport(zoom = 2.2f)
            // Helper draws in view pixels at zoom=2.2f (page pt = view px / 2.2).
            fun drawPt(pts: List<Pair<Float, Float>>) = drawCorners(gesture, pts.map { (x, y) -> x * 2.2f to y * 2.2f })

            // Digit '1' (short vertical stem)
            drawPt(listOf(100f to 100f, 100f to 132f))
            // Digit '7' (top bar + diagonal)
            drawPt(listOf(140f to 100f, 158f to 100f, 146f to 132f))
            // Digit '4' (two strokes)
            drawPt(listOf(190f to 100f, 180f to 120f, 200f to 120f))
            drawPt(listOf(196f to 100f, 196f to 132f))
            // Multi-stroke 'A'
            drawPt(listOf(230f to 132f, 240f to 100f, 250f to 132f))
            drawPt(listOf(234f to 120f, 246f to 120f))
            // Standalone two-semicircle '0'
            val leftArc = (0..16).map { i ->
                val a = -Math.PI / 2 + Math.PI * i / 16.0
                (290.0 + 10.0 * kotlin.math.cos(a)).toFloat() to (116.0 + 14.0 * kotlin.math.sin(a)).toFloat()
            }
            val rightArc = (0..16).map { i ->
                val a = Math.PI / 2 + Math.PI * i / 16.0
                (290.0 + 10.0 * kotlin.math.cos(a)).toFloat() to (116.0 + 14.0 * kotlin.math.sin(a)).toFloat()
            }
            drawPt(leftArc)
            drawPt(rightArc)

            val all = tab.document.page(0).layers.flatMap { it.elements }
            assertTrue("no digits or letters may become parametric shapes", all.filterIsInstance<ParametricShapeElement>().isEmpty())
            assertEquals("all 8 glyph strokes remain separate raw strokes (+1 initial)", 9, all.filterIsInstance<Stroke>().size)

            // Genuine large shapes still snap cleanly at zoom = 2.2f.
            drawPt(listOf(80f to 220f, 240f to 220f))
            val lastLine = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().last()
            assertEquals("160 pt line still snaps", 2, lastLine.points.size)
            assertTrue(lastLine.extraAttrs.containsKey(FigurePins.FIGURE_ATTRS.keys.first()))
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun onLiftRecognitionRecognisesHighlighterStrokes() {
        val (tab, _) = fixture(recognizeShapes = true)
        try {
            val samples = (0..12).map { i ->
                val x = 80.0 + i * 16.0
                val y = 220.0 + if (i % 2 == 0) 0.0 else 1.0
                InkSample(x, y, 1f, pointer(x.toFloat(), y.toFloat(), InkPointerPhase.MOVE, 1_000L + i * 10L))
            }
            val candidates = com.mobixournal.desktop.sheet.classifyOnLiftOnTab(
                tab = tab,
                drawnTool = com.mobixournal.format.model.Tool.HIGHLIGHTER,
                samples = samples,
                ink = DesktopInk(width = 12f),
                recognitionSensitivity = com.mobixournal.render.ShapeRecognizer.DEFAULT_SENSITIVITY,
                zoom = 1f,
            )
            assertTrue("highlighter auto-recognises on lift", candidates.isNotEmpty())
        } finally {
            tab.document.close()
        }
    }
}
