package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.SplineNode
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for lifecycle-cancellation and page/layer command notifications that guard
 * Split View, load/mirror, history moves, and page/layer reordering from leaving stale state.
 */
class CanvasLifecycleStateTest {

    private fun twoPageDoc(): Document = Document(
        pages = listOf(
            Page(400.0, 600.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(emptyList()), Layer(emptyList()))),
            Page(400.0, 600.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(emptyList()))),
        ),
    )

    @Test
    fun `page and layer commands emit expected invalidation callbacks`() {
        var doc = twoPageDoc()
        val window = PageWindow(canvasPageSource { doc.pages })
        var pagesChangedCount = 0
        val stackChanges = mutableListOf<LayerStackChange>()
        val commands = PageCommands(
            document = { doc },
            window = window,
            commit = { doc = it },
            visiblePage = { 0 },
            currentPage = { 0 },
            resetLayerVisibility = {},
            clearActiveLayer = {},
            onLayerStackChanged = { _, change, _, _ -> stackChanges += change },
            onPagesChanged = { pagesChangedCount++ },
            refresh = {},
            onPageCountChanged = {},
            onLayersChanged = {},
        )

        commands.editPages(listOf(doc.pages[1], doc.pages[0]))
        assertEquals(1, pagesChangedCount)

        commands.addLayer()
        assertTrue(stackChanges.last() is LayerStackChange.Added)

        commands.deleteLayer(1)
        assertTrue(stackChanges.last() is LayerStackChange.Removed)

        commands.mergeLayerDown(1)
        assertTrue(stackChanges.last() is LayerStackChange.Removed)

        commands.addLayer()
        commands.moveLayer(0, 1)
        assertTrue(stackChanges.last() is LayerStackChange.Moved)
    }

    @Test
    fun `gesture session, spline draft, and vertical space drag clear cleanly on reset`() {
        var doc = twoPageDoc()
        val session = GestureSession()
        session.open(doc)
        assertTrue(session.open)
        session.abort()
        assertFalse(session.open)
        assertNull(session.baseline)

        val draft = SplineDraft()
        draft.active = true
        draft.closed = true
        draft.draggingGesture = true
        draft.draggingHandles = true
        draft.nodes.add(SplineNode(x = 10.0, y = 20.0))
        var changed = 0
        draft.onChanged = { changed++ }
        draft.reset()
        assertFalse(draft.active)
        assertFalse(draft.closed)
        assertFalse(draft.draggingGesture)
        assertFalse(draft.draggingHandles)
        assertTrue(draft.nodes.isEmpty())
        assertEquals(1, changed)

        val layout = StackedLayout(
            boxes = listOf(PageBox(0, 0f, 0f, 400f, 600f, 1f, canvasPageSource { doc.pages })),
            totalHeightPx = 600f,
            contentWidthPx = 400f,
        )
        val vspace = VerticalSpaceDrag(
            document = { doc },
            setDocument = { doc = it },
            layout = { layout },
            viewport = ViewportState(),
            beginGesture = { session.open(it) },
            snapSpacingPt = { 0.0 },
            refresh = {},
        )
        assertEquals(0, vspace.begin(10f, 10f))
        assertTrue(vspace.active)
        vspace.reset()
        assertFalse(vspace.active)
    }

    @Test
    fun `commitMove re-homes selection, notifies listener, and refreshes layout`() {
        val movedStroke = Stroke(
            Tool.PEN,
            0xFF000000.toInt(),
            "round",
            listOf(StrokePoint(10.0, 550.0, 1.5), StrokePoint(40.0, 580.0, 1.5)),
            uniformWidth = false,
        )
        var doc = Document(
            pages = listOf(
                Page(400.0, 400.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(listOf(movedStroke)))),
                Page(400.0, 400.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(emptyList()))),
            ),
        )
        val source = canvasPageSource { doc.pages }
        val layout = StackedLayout(
            boxes = listOf(
                PageBox(0, 0f, 0f, 400f, 400f, 1f, source),
                PageBox(1, 420f, 0f, 400f, 400f, 1f, source),
            ),
            totalHeightPx = 820f,
            contentWidthPx = 400f,
        )
        var refreshCount = 0
        val selectionEvents = mutableListOf<Boolean>()
        val controller = SelectionGestureController(
            document = { doc },
            pageAt = { doc.pages.getOrNull(it) },
            setDocument = { doc = it },
            layout = { layout },
            viewport = ViewportState(),
            activeLayerOf = { 0 },
            snapRotation = { false },
            beginGesture = {},
            refresh = { refreshCount++ },
            render = {},
            onSelectionChanged = { selectionEvents += it },
        )
        controller.selection = ActiveSelection(0, setOf(ElementRef(0, 0)))

        controller.commitMove()

        assertEquals(1, controller.selection?.pageIndex)
        assertEquals(setOf(ElementRef(0, 0)), controller.selection?.refs)
        assertEquals(listOf(true), selectionEvents)
        assertEquals(1, refreshCount)
    }

    @Test
    fun `commitMove clears selection when moveToPage yields empty refs`() {
        val stroke = Stroke(
            Tool.PEN,
            0xFF000000.toInt(),
            "round",
            listOf(StrokePoint(10.0, 550.0, 1.5), StrokePoint(40.0, 580.0, 1.5)),
            uniformWidth = false,
        )
        val stalePage0 = Page(400.0, 400.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(listOf(stroke))))
        val emptyPage0 = Page(400.0, 400.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(emptyList())))
        val emptyPage1 = Page(400.0, 400.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(emptyList())))
        val stalePages = listOf(stalePage0, emptyPage1)
        var doc = Document(pages = listOf(emptyPage0, emptyPage1))
        val staleSource = canvasPageSource { stalePages }
        val layout = StackedLayout(
            boxes = listOf(
                PageBox(0, 0f, 0f, 400f, 400f, 1f, staleSource),
                PageBox(1, 420f, 0f, 400f, 400f, 1f, staleSource),
            ),
            totalHeightPx = 820f,
            contentWidthPx = 400f,
        )
        var refreshCount = 0
        val selectionEvents = mutableListOf<Boolean>()
        val controller = SelectionGestureController(
            document = { doc },
            pageAt = { stalePages.getOrNull(it) },
            setDocument = { doc = it },
            layout = { layout },
            viewport = ViewportState(),
            activeLayerOf = { 0 },
            snapRotation = { false },
            beginGesture = {},
            refresh = { refreshCount++ },
            render = {},
            onSelectionChanged = { selectionEvents += it },
        )
        controller.selection = ActiveSelection(0, setOf(ElementRef(0, 0)))

        controller.commitMove()

        assertNull(controller.selection)
        assertEquals(listOf(false), selectionEvents)
        assertEquals(1, refreshCount)
    }

    @Test
    fun `selection gesture controller reset clears splineGrab so later polygon vertex drag stays isolated`() {
        val spline = SplineElement(
            nodes = listOf(SplineNode(20.0, 20.0), SplineNode(80.0, 20.0)),
            closed = false,
            id = "s1",
        )
        val poly = ParametricShapeElement(
            shape = "POLYGON",
            vertices = listOf(ShapeVertex(10.0, 10.0), ShapeVertex(60.0, 10.0), ShapeVertex(35.0, 50.0)),
            strokeColor = 0xFF000000.toInt(),
            aspectLocked = false,
            id = "p1",
        )
        var doc = Document(
            pages = listOf(
                Page(400.0, 400.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(listOf(spline, poly)))),
            ),
        )
        val source = canvasPageSource { doc.pages }
        val layout = StackedLayout(
            boxes = listOf(PageBox(0, 0f, 0f, 400f, 400f, 1f, source)),
            totalHeightPx = 400f,
            contentWidthPx = 400f,
        )
        val controller = SelectionGestureController(
            document = { doc },
            pageAt = { doc.pages.getOrNull(it) },
            setDocument = { doc = it },
            layout = { layout },
            viewport = ViewportState(),
            activeLayerOf = { 0 },
            snapRotation = { false },
            beginGesture = {},
            refresh = {},
            render = {},
            onSelectionChanged = {},
        )
        // Simulate a previous spline knot grab left behind if reset() forgets splineGrab.
        val grabField = SelectionGestureController::class.java.getDeclaredField("splineGrab").apply { isAccessible = true }
        val draggingField = SelectionGestureController::class.java.getDeclaredField("draggingVertex").apply { isAccessible = true }
        val vertexIdxField = SelectionGestureController::class.java.getDeclaredField("vertexIndex").apply { isAccessible = true }
        val vertexBaseField = SelectionGestureController::class.java.getDeclaredField("vertexBase").apply { isAccessible = true }

        grabField.set(controller, SplineHandleGrab(spline, 0, SplineHandleKind.KNOT))
        controller.reset()
        assertNull("reset() must clear splineGrab", grabField.get(controller))

        // Follow with a polygon vertex drag and ensure the spline is untouched.
        controller.selection = ActiveSelection(0, setOf(ElementRef(0, 1)))
        draggingField.setBoolean(controller, true)
        vertexIdxField.setInt(controller, 0)
        vertexBaseField.set(controller, poly)
        controller.dragVertexTo(150f, 150f)

        val currentSpline = doc.pages[0].layers[0].elements[0] as SplineElement
        val currentPoly = doc.pages[0].layers[0].elements[1] as ParametricShapeElement
        assertEquals(spline, currentSpline)
        assertEquals(150.0, currentPoly.vertices[0].x, 1e-6)
        assertEquals(150.0, currentPoly.vertices[0].y, 1e-6)
    }

    @Test
    fun `isMismatchedPenMove rejects only non-pen moves for pen-owned gestures`() {
        assertFalse(isMismatchedPenMove(penOwned = true, kind = PointerKind.STYLUS))
        assertFalse(isMismatchedPenMove(penOwned = true, kind = PointerKind.ERASER_TIP))
        assertTrue(isMismatchedPenMove(penOwned = true, kind = PointerKind.FINGER))
        assertTrue(isMismatchedPenMove(penOwned = true, kind = PointerKind.UNKNOWN))
        assertFalse(isMismatchedPenMove(penOwned = false, kind = PointerKind.FINGER))
        assertFalse(isMismatchedPenMove(penOwned = false, kind = PointerKind.UNKNOWN))
        assertFalse(isMismatchedPenMove(penOwned = false, kind = PointerKind.STYLUS))
        assertFalse(isMismatchedPenMove(penOwned = false, kind = PointerKind.ERASER_TIP))
    }
}
