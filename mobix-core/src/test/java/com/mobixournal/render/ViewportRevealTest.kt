package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportRevealTest {

    @Test fun `an element already inside the viewport does not move it`() {
        assertEquals(0f, ViewportReveal.revealAxis(100f, 200f, 0f, 700f, 28f), 0f)
    }

    @Test fun `an element past the far edge is brought in with its margin`() {
        val shift = ViewportReveal.revealAxis(800f, 900f, 0f, 700f, 28f)
        assertEquals(228f, shift, 0f)
        assertEquals("its end sits at the far margin", 672f, 900f - shift, 0f)
    }

    @Test fun `an element before the near edge is brought in with its margin`() {
        val shift = ViewportReveal.revealAxis(10f, 120f, 500f, 1200f, 28f)
        assertEquals(-518f, shift, 0f)
        assertEquals("its start sits at the near margin", 528f, 10f - shift, 0f)
    }

    @Test fun `an element larger than the viewport is shown from its start`() {
        val shift = ViewportReveal.revealAxis(500f, 2500f, 0f, 700f, 28f)
        assertEquals(472f, shift, 0f)
        assertEquals("its start sits at the near margin", 28f, 500f - shift, 0f)
    }

    @Test fun `a partially visible element moves only to clear the clipped edge`() {
        val shift = ViewportReveal.revealAxis(100f, 750f, 0f, 700f, 28f)
        assertEquals(78f, shift, 0f)
        assertEquals(672f, 750f - shift, 0f)
    }

    @Test fun `a zero-size viewport stays still`() {
        assertEquals(0f, ViewportReveal.revealAxis(100f, 200f, 10f, 10f, 28f), 0f)
    }
}
