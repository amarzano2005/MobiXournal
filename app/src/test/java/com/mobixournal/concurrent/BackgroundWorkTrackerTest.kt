package com.mobixournal.concurrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundWorkTrackerTest {

    @Test
    fun overlappingSavingDoesNotHideBlockingTransferLabel() {
        val tracker = BackgroundWorkTracker()
        val open = tracker.begin("Opening lecture.mobix…")
        assertEquals("Opening lecture.mobix…", tracker.effectiveLabel())

        val save = tracker.begin("Saving")
        assertEquals("Opening lecture.mobix…", tracker.effectiveLabel())
        assertEquals(2, tracker.inFlightCount)

        tracker.finishLabel(save)
        assertFalse(tracker.complete(save))
        assertEquals("Opening lecture.mobix…", tracker.effectiveLabel())
        assertEquals(1, tracker.inFlightCount)

        tracker.finishLabel(open)
        assertNull(tracker.effectiveLabel())
        assertTrue(tracker.complete(open))
        assertEquals(0, tracker.inFlightCount)
    }

    @Test
    fun reverseCompletionOrderShowsRemainingTransferLabel() {
        val tracker = BackgroundWorkTracker()
        val first = tracker.begin("Opening first.mobix…")
        val second = tracker.begin("Importing second.pdf…")
        assertEquals("Importing second.pdf…", tracker.effectiveLabel())

        tracker.finishLabel(second)
        assertEquals("Opening first.mobix…", tracker.effectiveLabel())
        assertFalse(tracker.complete(second))

        tracker.finishLabel(first)
        assertNull(tracker.effectiveLabel())
        assertTrue(tracker.complete(first))
    }

    @Test
    fun nullLabelPreservesExistingOverlay() {
        val tracker = BackgroundWorkTracker()
        val open = tracker.begin("Opening notes.xopp…")
        val quiet = tracker.begin(null)
        assertEquals("Opening notes.xopp…", tracker.effectiveLabel())
        assertFalse(tracker.complete(quiet))
        assertEquals("Opening notes.xopp…", tracker.effectiveLabel())
        assertTrue(tracker.complete(open))
    }
}
