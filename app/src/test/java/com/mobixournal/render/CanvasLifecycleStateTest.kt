package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.SplineNode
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
}
