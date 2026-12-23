package com.mobixournal.desktop

import com.mobixournal.desktop.sheet.EDGE_PAN_BAND_DP
import com.mobixournal.desktop.sheet.EdgeScroll
import com.mobixournal.render.EdgeScrollConfig
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeScrollTest {

    private val viewW = 1000f
    private val viewH = 700f
    private val noDelay = EdgeScrollConfig(armDelayMs = 0L)

    private fun atBorder(scroll: EdgeScroll, dtMs: Float) =
        scroll.step(dtMs, viewW - 1f, viewH / 2f, viewW, viewH)

    @Test
    fun `the scroll winds up rather than snapping to full speed`() {
        val scroll = EdgeScroll(noDelay)
        scroll.reset()
        val first = -atBorder(scroll, 8f).first

        repeat(60) { atBorder(scroll, 8f) }
        val settled = -atBorder(scroll, 8f).first

        assertTrue("the first tick moves a little ($first px)", first > 0f)
        assertTrue("but far less than settled speed ($first vs $settled)", first < settled / 4f)
    }

    @Test
    fun `the scroll unwinds to a stop when the pointer leaves the band`() {
        val scroll = EdgeScroll(noDelay)
        scroll.reset()
        repeat(40) { atBorder(scroll, 16f) }

        val justLeft = -scroll.step(8f, viewW / 2f, viewH / 2f, viewW, viewH).first
        assertTrue("it coasts for a moment ($justLeft)", justLeft > 0f)

        var coasted = 0f
        repeat(120) {
            val step = -scroll.step(8f, viewW / 2f, viewH / 2f, viewW, viewH).first
            coasted += step
            assertTrue("and never reverses", step >= 0f)
        }
        assertTrue("the coast is short, not a free flight ($coasted px)", coasted < EDGE_PAN_BAND_DP)
        assertEquals(
            "and it comes to rest",
            0f,
            scroll.step(8f, viewW / 2f, viewH / 2f, viewW, viewH).first,
            0f,
        )
    }

    @Test
    fun `the same time crosses the same distance whatever the frame rate`() {
        fun travel(dtMs: Float, ticks: Int): Float {
            val scroll = EdgeScroll(noDelay)
            scroll.reset()
            var total = 0f
            repeat(ticks) { total += -atBorder(scroll, dtMs).first }
            return total
        }
        val sixty = travel(16f, 15)
        val oneTwenty = travel(8f, 30)
        assertTrue("both travelled ($sixty vs $oneTwenty)", sixty > 60f && oneTwenty > 60f)
        assertTrue("the faster tick is not a different gesture", abs(sixty - oneTwenty) / sixty < 0.05f)
    }

    @Test
    fun `a stalled tick cannot lurch the sheet`() {
        val scroll = EdgeScroll(noDelay)
        scroll.reset()
        repeat(40) { atBorder(scroll, 16f) }
        val stalled = -scroll.step(500f, viewW - 1f, viewH / 2f, viewW, viewH).first
        val maxStep = noDelay.maxSpeedDpPerSec * (noDelay.maxTickMs / 1000f)
        assertTrue("the catch-up is bounded ($stalled <= $maxStep)", stalled <= maxStep + 0.5f)
    }

    @Test
    fun `a new drag starts from rest, not from the last gesture's speed`() {
        val warm = EdgeScroll(noDelay).apply {
            reset()
            repeat(40) { atBorder(this, 16f) }
        }
        val cold = EdgeScroll(noDelay).apply { reset() }
        val warmStep = -atBorder(warm, 8f).first
        val coldStep = -atBorder(cold, 8f).first

        assertTrue("a scroll already at speed moves in one tick ($warmStep px)", warmStep > 4f)
        assertTrue("a fresh one has to wind up again ($coldStep px)", coldStep < warmStep / 4f)
    }
}
