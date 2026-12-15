package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A read-only document must refuse external drops and element commits. */
class EditAdmissionTest {

    @Test
    fun `read-only refuses drops and element edits`() {
        assertFalse(EditAdmission.allowsDrop(isReadOnly = true))
        assertFalse(EditAdmission.allowsElementEdit(isReadOnly = true))
    }

    @Test
    fun `editable documents accept both`() {
        assertTrue(EditAdmission.allowsDrop(isReadOnly = false))
        assertTrue(EditAdmission.allowsElementEdit(isReadOnly = false))
    }

    @Test
    fun `background image drop inserts only into the same editable tab`() {
        assertEquals(
            EditAdmission.ImageDropCompletion.INSERT,
            EditAdmission.finishImageDrop("tab-1", "tab-1", isReadOnly = false),
        )
    }

    @Test
    fun `background image drop refuses a read-only target`() {
        assertEquals(
            EditAdmission.ImageDropCompletion.READ_ONLY,
            EditAdmission.finishImageDrop("tab-1", "tab-1", isReadOnly = true),
        )
    }

    @Test
    fun `background image drop cancels when the tab changed or disappeared`() {
        assertEquals(
            EditAdmission.ImageDropCompletion.CANCELLED,
            EditAdmission.finishImageDrop("tab-1", "tab-2", isReadOnly = false),
        )
        assertEquals(
            EditAdmission.ImageDropCompletion.CANCELLED,
            EditAdmission.finishImageDrop(null, "tab-1", isReadOnly = false),
        )
    }
}
