package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hold-to-snap as an object: when the timer is armed, what it finds, and what it keeps.
 *
 * The canvas hands [HoldSnap] its clock, so a "rest of 300 ms" is a captured `Runnable` run here rather
 * than a `postDelayed` on a device, and the whole state machine is exercised on the JVM.
 */
class HoldSnapTest {

    /** A stand-in for `View.postDelayed`/`removeCallbacks`: it keeps the armed timer and can run it. */
    private class Clock {
        var armed: Runnable? = null
            private set
        var delayMs = -1L
            private set
        var armedCount = 0
            private set

        fun schedule(runnable: Runnable, delayMs: Long) {
            armed = runnable
            this.delayMs = delayMs
            armedCount++
        }

        fun unschedule(runnable: Runnable) {
            if (armed === runnable) armed = null
        }

        /** The tip rests: the armed timer fires. */
        fun rest() {
            val runnable = armed ?: return
            armed = null
            runnable.run()
        }
    }

    private val clock = Clock()
    private var points = listOf<StrokePoint>()
    private var freehand = true
    private var inking = true
    private var repaints = 0

    private val holdSnap = HoldSnap(
        schedule = clock::schedule,
        unschedule = clock::unschedule,
        freehand = { freehand },
        inking = { inking },
        stroke = { points },
        onSnapped = { repaints++ },
    ).also { it.enabled = true }

    /** The hold's own switch: while it is off the tip may rest as long as it likes and the stroke stays ink. */
    @Test
    fun `a resting tip is left alone while the hold switch is off`() {
        holdSnap.enabled = false
        holdSnap.start(straight(1))

        assertNull("no timer is armed", holdSnap.pending)
        assertNull("and nothing is previewed", holdSnap.preview(12))
    }

    /** A straight, slow stroke: the recogniser reads it as a segment. */
    private fun straight(count: Int = 12): List<StrokePoint> =
        (0 until count).map { StrokePoint(it * 12.0, 0.0, 1.5) }

    @Test
    fun `a stroke arms the dwell from where the tip landed`() {
        holdSnap.start(listOf(StrokePoint(30.0, 40.0, 1.5)))

        assertEquals(ShapeDwell.MS, clock.delayMs)
        assertEquals(30.0, holdSnap.anchorX, 1e-9)
        assertEquals(40.0, holdSnap.anchorY, 1e-9)
    }

    @Test
    fun `a move inside the slop keeps the timer, a move past it re-arms`() {
        holdSnap.start(listOf(StrokePoint(0.0, 0.0, 1.5)))
        val afterStart = clock.armedCount

        holdSnap.advance(listOf(StrokePoint(0.0, 0.0, 1.5), StrokePoint(1.0, 0.0, 1.5)))
        assertEquals("tremor while held is not a move", afterStart, clock.armedCount)

        holdSnap.advance(listOf(StrokePoint(0.0, 0.0, 1.5), StrokePoint(9.0, 0.0, 1.5)))
        assertEquals(afterStart + 1, clock.armedCount)
        assertEquals(9.0, holdSnap.anchorX, 1e-9)
    }

    @Test
    fun `a rest over a straight stroke snaps it before lift-off`() {
        points = straight()
        holdSnap.start(points)
        clock.rest()

        assertNotNull("a straight stroke is a segment", holdSnap.figure)
        assertTrue(holdSnap.snapped)
        assertEquals(1, repaints)
        assertNotNull("and the figure is what gets painted", holdSnap.preview(points.size))
    }

    @Test
    fun `dragging after snap adjusts the snapped figure live`() {
        points = straight()
        holdSnap.start(points)
        clock.rest()
        val initial = holdSnap.figure!!

        val dragged = points + StrokePoint(400.0, 300.0, 1.5)
        holdSnap.advance(dragged)

        val adjusted = holdSnap.figure
        assertNotNull("the figure remains snapped while adjusting", adjusted)
        assertTrue(holdSnap.snapped)
        assertEquals(initial.kind, adjusted!!.kind)
        assertEquals(300.0, adjusted.points.last().y, 1.0)
        assertNotNull(holdSnap.preview(dragged.size))
    }

    @Test
    fun `lift-off commits the adjusted figure`() {
        points = straight()
        holdSnap.start(points)
        clock.rest()

        val dragged = points + StrokePoint(400.0, 200.0, 1.5)
        holdSnap.advance(dragged)
        val taken = holdSnap.take(dragged.size)
        assertNotNull("lift-off commits the adjusted figure", taken)
        assertEquals(400.0, taken!!.points.last().x, 1.0)

        holdSnap.start(points)
        clock.rest()
        assertNotNull("and an unmoved hold keeps the figure too", holdSnap.take(points.size))
    }

    @Test
    fun `taking the figure ends the hold`() {
        points = straight()
        holdSnap.start(points)
        clock.rest()
        holdSnap.take(points.size)

        assertNull(holdSnap.figure)
        assertTrue(!holdSnap.snapped)
        assertNull("nothing left to paint", holdSnap.preview(points.size))
    }

    @Test
    fun `no timer is armed when the stroke may not snap`() {
        freehand = false
        holdSnap.start(listOf(StrokePoint(0.0, 0.0, 1.5)))
        holdSnap.advance(listOf(StrokePoint(0.0, 0.0, 1.5), StrokePoint(50.0, 0.0, 1.5)))

        assertEquals("a shape gesture or a recogniser switched off never arms", 0, clock.armedCount)
    }

    @Test
    fun `a tool that lays no ink is not snapped`() {
        points = straight()
        inking = false
        holdSnap.start(points)
        clock.rest()

        assertNull(holdSnap.figure)
        assertEquals(0, repaints)
    }

    @Test
    fun `a reset drops the timer and the figure`() {
        points = straight()
        holdSnap.start(points)
        clock.rest()

        holdSnap.reset()

        assertNull(clock.armed)
        assertNull(holdSnap.figure)
        assertTrue(!holdSnap.snapped)
    }

    @Test
    fun `sub-slop micro-jitter after dwell snap keeps preview and commit figure intact`() {
        points = straight()
        holdSnap.start(points)
        clock.rest()
        val initial = holdSnap.figure!!

        val last = points.last()
        val jittered = points + StrokePoint(last.x + 0.5, last.y + 0.5, last.width)
        holdSnap.advance(jittered)

        assertNotNull("preview must survive sub-slop jitter", holdSnap.preview(jittered.size))
        val taken = holdSnap.take(jittered.size)
        assertNotNull("take must commit the snapped figure after sub-slop jitter", taken)
        assertEquals(initial.kind, taken!!.kind)
    }

    @Test
    fun `haptic tick fires on snap and once per new detent angle with active guide`() {
        var ticks = 0
        var nowNanos = 1_000_000_000L
        val hapticHold = HoldSnap(
            schedule = clock::schedule,
            unschedule = clock::unschedule,
            freehand = { freehand },
            inking = { inking },
            stroke = { points },
            onHapticTick = { ticks++ },
            clockNanos = { nowNanos },
            onSnapped = { repaints++ },
        ).also { it.enabled = true }

        points = straight()
        hapticHold.start(points)
        clock.rest()
        assertEquals("tick on initial dwell snap", 1, ticks)
        assertNull("no guide before drag", hapticHold.guide(points.size))

        // Drag into 45° detent twice: only one tick for entering 45°.
        val d1 = points + StrokePoint(132.0, 128.0, 1.5)
        hapticHold.advance(d1)
        assertEquals("tick on entering 45° detent", 2, ticks)
        assertEquals(45, hapticHold.guide(d1.size)?.angleDeg)

        nowNanos += 40_000_000L
        val d2 = d1 + StrokePoint(140.0, 138.0, 1.5)
        hapticHold.advance(d2)
        assertEquals("staying inside 45° must not spam haptics", 2, ticks)

        // Move into 90° detent after stabilizer dwell: one new tick.
        nowNanos += 150_000_000L
        val d3 = d2 + StrokePoint(2.0, 150.0, 1.5)
        hapticHold.advance(d3)
        assertEquals("tick on entering 90° detent", 3, ticks)
        assertEquals(90, hapticHold.guide(d3.size)?.angleDeg)

        hapticHold.reset()
        assertNull("guide cleared on reset", hapticHold.guide(d3.size))
    }

    @Test
    fun `multi-stroke hold preview composes arrow and Keep ink preserves raw stroke`() {
        val shaft = com.mobixournal.format.model.Stroke(
            tool = com.mobixournal.format.model.Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = "round",
            points = (0..10).map { StrokePoint(100.0 + it * 16.0, 200.0, 1.5) },
            uniformWidth = true,
        )
        var prev = listOf<com.mobixournal.format.model.Element>(shaft)
        var candidateUpdates = 0
        val multiHold = HoldSnap(
            schedule = clock::schedule,
            unschedule = clock::unschedule,
            freehand = { freehand },
            inking = { inking },
            stroke = { points },
            previousElements = { prev },
            onCandidatesChanged = { candidateUpdates++ },
            onSnapped = { repaints++ },
        ).also { it.enabled = true }

        // Chevron drawn near shaft end (260, 200).
        val chevron = listOf(
            StrokePoint(230.0, 175.0, 1.5),
            StrokePoint(245.0, 187.5, 1.5),
            StrokePoint(260.0, 200.0, 1.5),
            StrokePoint(245.0, 212.5, 1.5),
            StrokePoint(230.0, 225.0, 1.5),
        )
        points = chevron
        multiHold.start(chevron)
        clock.rest()

        assertTrue("candidates populated on dwell", multiHold.candidates.size >= 2)
        assertEquals(FigureKind.ARROW, multiHold.figure?.kind)
        assertEquals(1, multiHold.consumedPreviousCount)
        assertTrue(candidateUpdates >= 1)

        // Pick "Keep ink" (last option): figure clears and keepInkChosen is flagged.
        val keepIdx = multiHold.candidates.lastIndex
        assertTrue(multiHold.candidates[keepIdx].isKeepInk)
        assertTrue(multiHold.selectCandidate(keepIdx))
        assertNull("preview cleared when Keep ink selected", multiHold.preview(chevron.size))
        assertTrue(multiHold.wasKeepInkChosen(chevron.size))
        assertNull("takeMatch returns null when Keep ink chosen", multiHold.takeMatch(chevron.size))
    }

    @Test
    fun `context snap applies during hold adjustment`() {
        val planeCtx = PageContextSnap(segments = listOf(ContextSegment(0.0, 0.0, 100.0, 100.0)))
        val ctxHold = HoldSnap(
            schedule = clock::schedule,
            unschedule = clock::unschedule,
            freehand = { freehand },
            inking = { inking },
            stroke = { points },
            contextSnap = { planeCtx },
            onSnapped = { repaints++ },
        ).also { it.enabled = true }

        points = straight()
        ctxHold.start(points)
        clock.rest()
        val dragged = points + StrokePoint(100.0, 96.0, 1.5)
        ctxHold.advance(dragged)
        assertEquals("Parallel", ctxHold.guide(dragged.size)?.label)
    }
}
