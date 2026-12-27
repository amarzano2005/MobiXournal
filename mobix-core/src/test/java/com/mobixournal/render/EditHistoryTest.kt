package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditHistoryTest {

    @Test fun startsEmpty() {
        val h = EditHistory<String>()
        assertFalse(h.canUndo)
        assertFalse(h.canRedo)
        assertNull(h.undo("a"))
        assertNull(h.redo("a"))
    }

    @Test fun recordThenUndoRestoresPreviousSnapshot() {
        val h = EditHistory<String>()
        h.record("a")        // edited a -> b
        assertTrue(h.canUndo)
        assertEquals("a", h.undo("b")) // restore a; b goes to redo
        assertFalse(h.canUndo)
        assertTrue(h.canRedo)
    }

    @Test fun redoReappliesTheUndoneEdit() {
        val h = EditHistory<String>()
        h.record("a")
        assertEquals("a", h.undo("b"))
        assertEquals("b", h.redo("a")) // re-apply b; a goes back to undo
        assertTrue(h.canUndo)
        assertFalse(h.canRedo)
    }

    @Test fun recordingANewEditClearsTheRedoBranch() {
        val h = EditHistory<String>()
        h.record("a")
        h.undo("b")          // now redo branch holds b
        assertTrue(h.canRedo)
        h.record("a")        // a new edit a -> c
        assertFalse(h.canRedo)
        assertNull(h.redo("c"))
    }

    @Test fun undoWalksBackThroughMultipleEdits() {
        val h = EditHistory<String>()
        h.record("a") // a -> b
        h.record("b") // b -> c
        assertEquals("b", h.undo("c"))
        assertEquals("a", h.undo("b"))
        assertFalse(h.canUndo)
    }

    @Test fun depthCapDropsOldestStepsAndKeepsNewestUndoable() {
        val h = EditHistory<Int>(maxDepth = 3)
        repeat(5) { h.record(it) } // records 0,1,2,3,4; only 2,3,4 survive
        assertEquals(4, h.undo(5))
        assertEquals(3, h.undo(4))
        assertEquals(2, h.undo(3))
        assertFalse(h.canUndo)
        // the whole dropped branch is still redoable back to where we started
        assertEquals(3, h.redo(2))
        assertEquals(4, h.redo(3))
        assertEquals(5, h.redo(4))
    }

    @Test fun defaultDepthIsDeepEnoughForALongSession() {
        val h = EditHistory<Int>()
        repeat(EditHistory.DEFAULT_MAX_DEPTH) { h.record(it) }
        repeat(EditHistory.DEFAULT_MAX_DEPTH) { h.undo(0) }
        assertFalse(h.canUndo)
    }

    @Test fun clearDropsBothBranches() {
        val h = EditHistory<String>()
        h.record("a")
        h.undo("b")
        h.clear()
        assertFalse(h.canUndo)
        assertFalse(h.canRedo)
    }

    /**
     * The identity a save point is kept as: an undo back to a recorded state answers **that** state's
     * id, so "do I match the file?" survives walking the history. A new edit is a new id even when the
     * bytes look the same, and [EditHistory.clear] never reuses one.
     */
    @Test fun stateIdFollowsTheHistoryAndReturnsOnUndo() {
        val h = EditHistory<String>()
        val opened = h.stateId
        h.record("a")
        val firstEdit = h.stateId
        assertNotEquals("an edit is a new state", opened, firstEdit)

        h.undo("b")
        assertEquals("an undo back to an untouched state is that state's id", opened, h.stateId)
        h.redo("a")
        assertEquals("and a redo returns to the edited one", firstEdit, h.stateId)

        h.record("a")
        assertNotEquals("a new edit gets a new id even when it restores the same bytes", firstEdit, h.stateId)
    }

    @Test fun clearStartsAStateNoEarlierStepNames() {
        val h = EditHistory<String>()
        h.record("a")
        val before = h.stateId
        h.clear()
        assertNotEquals(before, h.stateId)
        assertFalse("nothing to undo after a clear", h.canUndo)
    }

    @Test fun recordWithIntermediateSupportsTwoStepUndoAndRedo() {
        val h = EditHistory<String>()
        val initialId = h.stateId
        h.recordWithIntermediate("empty", "raw")
        val snappedId = h.stateId

        assertEquals("raw", h.undo("snapped"))
        val rawId = h.stateId
        assertNotEquals(initialId, rawId)
        assertNotEquals(snappedId, rawId)

        assertEquals("empty", h.undo("raw"))
        assertEquals(initialId, h.stateId)

        assertEquals("raw", h.redo("empty"))
        assertEquals(rawId, h.stateId)
        assertEquals("snapped", h.redo("raw"))
        assertEquals(snappedId, h.stateId)
    }

    @Test fun recordWithIntermediateAutoCompactsOnSubsequentEdit() {
        val h = EditHistory<String>()
        h.recordWithIntermediate("empty", "raw1")
        val savedAfterSnap = h.stateId

        // Next edit compacts out "raw1" so older snaps undo in 1 step.
        h.record("snapped1")
        assertEquals("snapped1", h.undo("after2"))
        assertEquals("save point after snapped1 is preserved", savedAfterSnap, h.stateId)
        assertEquals("empty", h.undo("snapped1"))
        assertFalse(h.canUndo)
    }

    @Test fun recordWithIntermediateRespectsMaxDepthOne() {
        val h = EditHistory<String>(maxDepth = 1)
        h.recordWithIntermediate("empty", "raw")
        assertEquals("empty", h.undo("snapped"))
        assertFalse(h.canUndo)
    }
}
