package com.mobixournal.render

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeAutoScrollTest {

    private val vp1x = EdgeScrollViewport.fromDp(0f, 0f, 1000f, 700f, density = 1f)

    @Test
    fun `interior pointer produces zero velocity and quadratic ramp scales smoothly`() {
        assertEquals(0f to 0f, computeEdgeTargetVelocityDp(500f, 350f, vp1x))
        assertEquals(0f to 0f, computeEdgeTargetVelocityDp(1000f - 44f, 350f, vp1x))

        val quarter = computeEdgeTargetVelocityDp(1000f - 11f, 350f, vp1x).first
        val half = computeEdgeTargetVelocityDp(1000f - 22f, 350f, vp1x).first
        val edge = computeEdgeTargetVelocityDp(1000f, 350f, vp1x).first

        assertTrue("shallow entry is much gentler than half-band ($half vs $quarter)", quarter > half * 2f)
        assertEquals("edge hits clamped max speed (900 dp/s for 1000 dp)", 900f, edge, 0.5f)
        assertEquals("ratio matches quadratic curve (0.75^2 / 0.5^2 = 2.25)", 2.25f, quarter / half, 0.05f)
    }

    @Test
    fun `small screens cap the trigger band at 12 percent of visible span`() {
        // 200 dp tall visible area -> band = min(44, 200 * 0.12) = 24 dp
        val small = EdgeScrollViewport.fromDp(0f, 0f, 400f, 200f, density = 1f)
        assertEquals("30 dp from edge is outside the 24 dp cap", 0f, computeEdgeTargetVelocityDp(200f, 170f, small).second, 0f)
        assertTrue("10 dp from edge is inside the 24 dp cap", computeEdgeTargetVelocityDp(200f, 190f, small).second > 0f)
    }

    @Test
    fun `overshoot past the border applies controlled boost up to cap`() {
        val atEdge = computeEdgeTargetVelocityDp(1000f, 350f, vp1x).first
        val midBoost = computeEdgeTargetVelocityDp(1050f, 350f, vp1x).first
        val fullBoost = computeEdgeTargetVelocityDp(1200f, 350f, vp1x).first
        assertEquals(900f, atEdge, 0.5f)
        assertEquals(900f * 1.25f, midBoost, 1f)
        assertEquals(900f * 1.5f, fullBoost, 1f)
    }

    @Test
    fun `diagonal corner drag normalizes speed instead of jumping by sqrt 2`() {
        val square = EdgeScrollViewport.fromDp(0f, 0f, 800f, 800f, density = 1f)
        val straight = computeEdgeTargetVelocityDp(800f, 400f, square).first
        val (dx, dy) = computeEdgeTargetVelocityDp(800f, 800f, square)
        assertEquals("diagonal magnitude equals straight max speed", straight, hypot(dx, dy), 0.5f)
        assertEquals("both axes contribute equally at symmetric corner", dx, dy, 0.5f)
    }

    @Test
    fun `hidpi density keeps identical physical band in dp`() {
        val vp150 = EdgeScrollViewport.fromDp(0f, 0f, 1000f, 700f, density = 1.5f)
        val vp200 = EdgeScrollViewport.fromDp(0f, 0f, 1000f, 700f, density = 2f)
        // 800 dp is well inside a 1000 dp canvas on every HiDPI scale
        assertEquals(0f, computeEdgeTargetVelocityDp(800f * 1.5f, 350f * 1.5f, vp150).first, 0f)
        assertEquals(0f, computeEdgeTargetVelocityDp(800f * 2f, 350f * 2f, vp200).first, 0f)
        // 10 dp inside the right border gives the same dp/s speed on all scales
        val s1 = computeEdgeTargetVelocityDp(990f, 350f, vp1x).first
        val s15 = computeEdgeTargetVelocityDp(990f * 1.5f, 350f * 1.5f, vp150).first
        val s2 = computeEdgeTargetVelocityDp(990f * 2f, 350f * 2f, vp200).first
        assertEquals(s1, s15, 0.1f)
        assertEquals(s1, s2, 0.1f)
    }

    @Test
    fun `chrome insets shift trigger bands to visible safe area`() {
        val inset = EdgeScrollViewport.fromDp(60f, 50f, 980f, 680f, density = 1f)
        assertTrue("pointer near inset top scrolls up", computeEdgeTargetVelocityDp(500f, 60f, inset).second < 0f)
        assertTrue("pointer near inset left scrolls left", computeEdgeTargetVelocityDp(70f, 350f, inset).first < 0f)
    }

    @Test
    fun `arm delay applies only when drag begins inside an edge band`() {
        val scroller = EdgeAutoScroll(EdgeScrollConfig(armDelayMs = 80L))
        scroller.begin(995f, 350f, vp1x)
        val waiting = scroller.step(40f, 995f, 350f, vp1x)
        assertEquals(0f, waiting.dxPx, 0f)
        assertTrue("ticker must stay active during arm delay", waiting.active)
        val started = scroller.step(50f, 995f, 350f, vp1x)
        assertTrue("scroll begins once arm delay elapses", started.dxPx > 0f)

        // Starting in the interior and moving into the band starts right away
        scroller.begin(500f, 350f, vp1x)
        assertEquals(0f, scroller.step(16f, 500f, 350f, vp1x).dxPx, 0f)
        val immediate = scroller.step(16f, 995f, 350f, vp1x)
        assertTrue("entering the band mid-drag starts easing immediately", immediate.dxPx > 0f)
    }

    @Test
    fun `ease-in and ease-out are frame-rate independent and clamp stops velocity`() {
        fun travel(dtMs: Float, steps: Int): Float {
            val s = EdgeAutoScroll(EdgeScrollConfig(armDelayMs = 0L))
            s.begin(500f, 350f, vp1x)
            var sum = 0f
            repeat(steps) { sum += s.step(dtMs, 998f, 350f, vp1x).dxPx }
            return sum
        }
        val at60 = travel(16f, 20)
        val at120 = travel(8f, 40)
        assertTrue("60 Hz and 120 Hz travel the same distance ($at60 vs $at120)", abs(at60 - at120) / at60 < 0.05f)

        val s = EdgeAutoScroll(EdgeScrollConfig(armDelayMs = 0L))
        s.begin(500f, 350f, vp1x)
        repeat(40) { s.step(16f, 998f, 350f, vp1x) }
        assertTrue(s.vxDpPerSec > 500f)

        // Leaving band coasts briefly then comes to rest
        val firstOut = s.step(16f, 500f, 350f, vp1x).dxPx
        assertTrue("coasts gently on exit", firstOut > 0f)
        repeat(40) { s.step(16f, 500f, 350f, vp1x) }
        assertFalse("eventually settles to rest", s.isMoving)

        // Clamping a pinned axis zeros velocity immediately
        repeat(20) { s.step(16f, 998f, 350f, vp1x) }
        s.notifyClamped(movedX = false, movedY = true)
        assertEquals(0f, s.vxDpPerSec, 0f)
    }
}
