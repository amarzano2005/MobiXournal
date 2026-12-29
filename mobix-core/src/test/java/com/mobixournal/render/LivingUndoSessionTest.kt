package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LivingUndoSessionTest {

    @Test
    fun `initial state is clean and has not recorded undo`() {
        val session = LivingEditSession("base")
        assertEquals("base", session.baseline)
        assertEquals("base", session.current)
        assertFalse(session.dirty)
        assertFalse(session.hasRecordedUndo)
    }

    @Test
    fun `no-op apply does not record undo or mark dirty`() {
        val session = LivingEditSession(10)
        val step = session.apply(10)
        assertFalse(step.changed)
        assertFalse(step.recordUndo)
        assertEquals(10, step.element)
        assertFalse(session.dirty)
        assertFalse(session.hasRecordedUndo)
    }

    @Test
    fun `five sequential edits record undo only on the first edit`() {
        val session = LivingEditSession(0)
        val steps = (1..5).map { session.apply(it) }
        assertTrue(steps.all { it.changed })
        assertEquals(listOf(true, false, false, false, false), steps.map { it.recordUndo })
        assertEquals(5, session.current)
        assertTrue(session.dirty)
        assertTrue(session.hasRecordedUndo)
    }

    @Test
    fun `revert restores baseline without recording undo and second revert is a no-op`() {
        val session = LivingEditSession("v0")
        session.apply("v1")
        session.apply("v2")

        val firstRevert = session.revert()
        assertTrue(firstRevert.changed)
        assertFalse(firstRevert.recordUndo)
        assertEquals("v0", firstRevert.element)
        assertFalse(session.dirty)
        assertTrue(session.hasRecordedUndo)

        val secondRevert = session.revert()
        assertFalse(secondRevert.changed)
        assertFalse(secondRevert.recordUndo)
        assertEquals("v0", secondRevert.element)
    }

    @Test
    fun `editing after revert stays coalesced into the single session undo`() {
        val session = LivingEditSession("initial")
        val s1 = session.apply("edited")
        assertTrue(s1.recordUndo)

        val reverted = session.revert()
        assertTrue(reverted.changed)
        assertFalse(reverted.recordUndo)

        val s2 = session.apply("re-edited")
        assertTrue(s2.changed)
        assertFalse(s2.recordUndo)
        assertTrue(session.dirty)
        assertEquals("re-edited", session.current)
    }

    @Test
    fun `syncExternal updates current without changing baseline or undo flag`() {
        val session = LivingEditSession("base")
        session.syncExternal("moved")
        assertEquals("base", session.baseline)
        assertEquals("moved", session.current)
        assertTrue(session.dirty)
        assertFalse(session.hasRecordedUndo)

        val reverted = session.revert()
        assertTrue(reverted.changed)
        assertEquals("base", reverted.element)
    }
}
