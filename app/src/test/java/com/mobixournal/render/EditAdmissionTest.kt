package com.mobixournal.render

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
}
