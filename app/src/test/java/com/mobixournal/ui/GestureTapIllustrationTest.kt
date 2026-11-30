package com.mobixournal.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GestureTapIllustrationTest {
    @Test
    fun doubleTapShowsTwoDistinctContactsWithLiftBetweenThem() {
        val tap = GestureTap.Double
        assertEquals(GestureTapFrame(0f, 0f), gestureTapFrame(tap, 240f))
        assertEquals(1f, gestureTapFrame(tap, 345f).lift, 0f)
        assertEquals(GestureTapFrame(0f, 0f), gestureTapFrame(tap, 450f))
        assertNull(gestureTapFrame(tap, 200f).ripple)
    }

    @Test
    fun multifingerPreviewsMakeOneContactAndStaticFrameShowsTheContact() {
        for (tap in listOf(GestureTap.TwoFingers, GestureTap.ThreeFingers)) {
            assertEquals(GestureTapFrame(0f, 0f), gestureTapFrame(tap, 240f))
            assertEquals(GestureTapFrame(1f, null), gestureTapFrame(tap, 450f))
            assertEquals(GestureTapFrame(0f, 0f), gestureTapFrame(tap, GESTURE_PREVIEW_PERIOD_MS.toFloat()))
        }
    }
}
