package com.mobixournal.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AutoSaveTrackerTest {

    private fun cand(
        paneIndex: Int = 0,
        tabId: String,
        docKey: String = tabId,
        edits: Int = 1,
        audioVersion: Int = 0,
        liveBusy: Boolean = false,
        eligible: Boolean = true,
    ) = AutoSaveTracker.AutoSaveCandidate(paneIndex, tabId, docKey, edits, audioVersion, liveBusy, eligible)

    @Test
    fun switchingTabsWithIdenticalEditCountTriggersAutosaveForNewTab() {
        val tracker = AutoSaveTracker()
        val tabA = cand(tabId = "a", edits = 3)
        assertNull(tracker.tick(listOf(tabA), tickMs = 1_000L, quietThresholdMs = 2_000L))
        assertEquals("a", tracker.tick(listOf(tabA), tickMs = 1_000L, quietThresholdMs = 2_000L)?.tabId)
        assertNull(tracker.tick(listOf(tabA), tickMs = 1_000L, quietThresholdMs = 2_000L))

        val tabB = cand(tabId = "b", edits = 3)
        assertNull(tracker.tick(listOf(tabB), tickMs = 1_000L, quietThresholdMs = 2_000L))
        assertEquals("b", tracker.tick(listOf(tabB), tickMs = 1_000L, quietThresholdMs = 2_000L)?.tabId)
    }

    @Test
    fun mirroredDocKeyIsOnlySubmittedOnceAndUnfocusedDirtyPaneSaves() {
        val tracker = AutoSaveTracker()
        val cleanLeft = cand(paneIndex = 0, tabId = "left", docKey = "d-left", edits = 0, eligible = false)
        val dirtyRight = cand(paneIndex = 1, tabId = "right", docKey = "d-right", edits = 2, eligible = true)
        assertNull(tracker.tick(listOf(cleanLeft, dirtyRight), tickMs = 1_000L, quietThresholdMs = 2_000L))
        assertEquals("right", tracker.tick(listOf(cleanLeft, dirtyRight), tickMs = 1_000L, quietThresholdMs = 2_000L)?.tabId)

        val mirrorLeft = cand(paneIndex = 0, tabId = "ml", docKey = "shared", edits = 5)
        val mirrorRight = cand(paneIndex = 1, tabId = "mr", docKey = "shared", edits = 5)
        assertNull(tracker.tick(listOf(mirrorLeft, mirrorRight), tickMs = 1_000L, quietThresholdMs = 2_000L))
        val chosen = tracker.tick(listOf(mirrorLeft, mirrorRight), tickMs = 1_000L, quietThresholdMs = 2_000L)
        assertNotNull(chosen)
        assertEquals("ml", chosen?.tabId)
        assertNull(tracker.tick(listOf(mirrorLeft, mirrorRight), tickMs = 2_000L, quietThresholdMs = 2_000L))
    }

    @Test
    fun liveGestureResetsQuietTimerAndClearSubmissionAllowsRetry() {
        val tracker = AutoSaveTracker()
        assertNull(tracker.tick(listOf(cand(tabId = "a", edits = 1)), 1_000L, 2_000L))
        assertNull(tracker.tick(listOf(cand(tabId = "a", edits = 1, liveBusy = true)), 1_000L, 2_000L))
        assertNull(tracker.tick(listOf(cand(tabId = "a", edits = 1)), 1_000L, 2_000L))
        assertEquals("a", tracker.tick(listOf(cand(tabId = "a", edits = 1)), 1_000L, 2_000L)?.tabId)

        // After save fails, clearSubmission allows retrying without a new edit.
        tracker.clearSubmission("a")
        assertNull(tracker.tick(listOf(cand(tabId = "a", edits = 1)), 1_000L, 2_000L))
        assertEquals("a", tracker.tick(listOf(cand(tabId = "a", edits = 1)), 1_000L, 2_000L)?.tabId)
    }
}
