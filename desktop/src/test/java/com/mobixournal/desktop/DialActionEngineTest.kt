package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DialActionEngine
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialConfig
import com.mobixournal.desktop.ink.DialHost
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

class DialActionEngineTest {

    private class FakeHost : DialHost {
        val zooms = mutableListOf<Pair<Float, Pair<Float, Float>?>>()
        val scrolls = mutableListOf<Float>()
        val widthSteps = mutableListOf<Int>()
        val undoRedos = mutableListOf<Boolean>()
        val pageSteps = mutableListOf<Int>()
        val toolSteps = mutableListOf<Int>()
        var fits = 0
        var eraserToggles = 0

        override fun zoomBy(factor: Float, anchorDp: Pair<Float, Float>?): String {
            zooms += factor to anchorDp
            return "125%"
        }

        override fun scrollBy(dyDp: Float): String {
            scrolls += dyDp
            return "Scroll"
        }

        override fun stepWidth(direction: Int): Triple<Float, String, String> {
            widthSteps += direction
            return Triple(2.0f, "2.0 pt", "Pen size")
        }

        override fun cycleWidthPreset(): Triple<Float, String, String> = Triple(2.0f, "2.0 pt", "Pen size")

        override fun undoRedo(redo: Boolean): Boolean {
            undoRedos += redo
            return true
        }

        override fun stepPage(delta: Int): String {
            pageSteps += delta
            return "Page 2 / 4"
        }

        override fun cycleTool(direction: Int): String {
            toolSteps += direction
            return "Highlighter"
        }

        override fun fitPage() {
            fits++
        }

        override fun toggleEraser(): String {
            eraserToggles++
            return "Eraser"
        }
    }

    @Test
    fun `continuous zoom applies 1 degree deltas without 10 degree quantization and respects anchor`() {
        val host = FakeHost()
        val engine = DialActionEngine()
        val cursor = 120f to 240f

        val reading = engine.onRadialDegrees(
            rawDegrees = 2.0,
            config = DialConfig(zoomAnchor = DialZoomAnchor.CURSOR),
            anchorDp = cursor,
            zoomStepWheel = 0.12f,
            scrollStepDp = 64f,
            host = host,
        )

        assertNotNull(reading)
        assertEquals("Zoom", reading!!.title)
        assertEquals("125%", reading.detail)
        assertEquals(1, host.zooms.size)
        assertEquals(exp(0.2 * 0.12).toFloat(), host.zooms[0].first, 1e-5f)
        assertEquals(cursor, host.zooms[0].second)

        engine.onRadialDegrees(
            rawDegrees = 5.0,
            config = DialConfig(zoomAnchor = DialZoomAnchor.PAGE_CENTER, invertRotation = true, sensitivity = 2.0f),
            anchorDp = cursor,
            zoomStepWheel = 0.12f,
            scrollStepDp = 64f,
            host = host,
        )
        assertEquals(exp(-1.0 * 0.12).toFloat(), host.zooms[1].first, 1e-5f)
        assertNull(host.zooms[1].second)
    }

    @Test
    fun `scroll mode and high-resolution raw wheel notches move smoothly`() {
        val host = FakeHost()
        val engine = DialActionEngine(initialMode = DialMode.SCROLL)
        val reading = engine.onRawWheelNotches(
            rawNotches = 0.25f,
            config = DialConfig(defaultMode = DialMode.SCROLL),
            anchorDp = null,
            zoomStepWheel = 0.12f,
            scrollStepDp = 64f,
            host = host,
        )

        assertNotNull(reading)
        assertEquals("Scroll", reading!!.title)
        assertEquals(listOf(-16f), host.scrolls)
    }

    @Test
    fun `detented modes accumulate degrees and rate limit undo redo`() {
        var now = 1_000_000_000L
        val host = FakeHost()
        val engine = DialActionEngine(clockNanos = { now }, initialMode = DialMode.PEN_SIZE)
        val cfg = DialConfig()

        assertNull(engine.onRadialDegrees(8.0, cfg, null, 0.12f, 64f, host))
        val sizeHud = engine.onRadialDegrees(7.0, cfg, null, 0.12f, 64f, host)
        assertEquals("Pen size", sizeHud?.title)
        assertEquals("2.0 pt", sizeHud?.detail)
        assertEquals(listOf(1), host.widthSteps)

        engine.selectMode(DialMode.UNDO_REDO)
        val firstUndo = engine.onRadialDegrees(-15.0, cfg, null, 0.12f, 64f, host)
        assertEquals("Undo", firstUndo?.title)
        // Within 70 ms rate-limit window: ignored.
        now += 20_000_000L
        assertNull(engine.onRadialDegrees(-15.0, cfg, null, 0.12f, 64f, host))
        // After cooldown: allowed.
        now += 80_000_000L
        val redo = engine.onRadialDegrees(15.0, cfg, null, 0.12f, 64f, host)
        assertEquals("Redo", redo?.title)
        assertEquals(listOf(false, true), host.undoRedos)
    }

    @Test
    fun `click actions cover fit page, cycle mode, toggle eraser, and undo`() {
        val host = FakeHost()
        val engine = DialActionEngine()

        assertEquals("Fit page", engine.onClick(DialConfig(clickAction = DialClickAction.FIT_PAGE), host)?.title)
        assertEquals(1, host.fits)

        assertEquals("Dial: Pen size", engine.onClick(DialConfig(clickAction = DialClickAction.CYCLE_MODE), host)?.title)
        assertEquals(DialMode.PEN_SIZE, engine.activeMode)

        assertEquals("Eraser", engine.onClick(DialConfig(clickAction = DialClickAction.TOGGLE_ERASER), host)?.detail)
        assertEquals(1, host.eraserToggles)

        assertEquals("Undo", engine.onClick(DialConfig(clickAction = DialClickAction.UNDO), host)?.title)
        assertTrue(host.undoRedos.contains(false))
    }

    @Test
    fun `page nav and tool cycle modes step cleanly`() {
        val host = FakeHost()
        val engine = DialActionEngine(initialMode = DialMode.PAGE_NAV)
        assertEquals("Page 2 / 4", engine.onRadialDegrees(20.0, DialConfig(), null, 0.12f, 64f, host)?.title)
        assertEquals(listOf(1), host.pageSteps)

        engine.selectMode(DialMode.TOOL_CYCLE)
        val toolHud = engine.onRadialDegrees(-20.0, DialConfig(), null, 0.12f, 64f, host)
        assertEquals("Tool", toolHud?.title)
        assertEquals("Highlighter", toolHud?.detail)
        assertEquals(listOf(-1), host.toolSteps)
    }
}
