package com.mobixournal.ui

import com.mobixournal.render.PaneSelectionOwner
import com.mobixournal.render.otherSelectionOwners
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EditorBackHandlerTest {

    @Test
    fun `inline text editing dismisses before pdf text and element selections`() {
        assertEquals(
            EditorBackAction.CANCEL_INLINE_TEXT,
            resolveEditorBackAction(
                editingInlineText = true,
                hasPdfTextSelection = true,
                hasElementSelection = true,
                hasBackgroundRegion = true,
            ),
        )
    }

    @Test
    fun `pdf text selection clears itself instead of cancelling text edit`() {
        assertEquals(
            EditorBackAction.CLEAR_PDF_TEXT_SELECTION,
            resolveEditorBackAction(
                hasPdfTextSelection = true,
                hasElementSelection = true,
                hasBackgroundRegion = true,
            ),
        )
    }

    @Test
    fun `element selection and background region peel off in order before full page`() {
        assertEquals(
            EditorBackAction.CLEAR_ELEMENT_SELECTION,
            resolveEditorBackAction(
                hasElementSelection = true,
                hasBackgroundRegion = true,
                fullPage = true,
            ),
        )
        assertEquals(
            EditorBackAction.CLEAR_BACKGROUND_REGION,
            resolveEditorBackAction(
                hasBackgroundRegion = true,
                fullPage = true,
            ),
        )
        assertEquals(
            EditorBackAction.EXIT_FULL_PAGE,
            resolveEditorBackAction(fullPage = true, penDiagnostics = true),
        )
        assertEquals(
            EditorBackAction.EXIT_APP,
            resolveEditorBackAction(),
        )
    }

    @Test
    fun `claiming any pane selection owner clears the other two`() {
        for (owner in PaneSelectionOwner.entries) {
            val cleared = otherSelectionOwners(owner)
            assertFalse(owner in cleared)
            assertEquals(PaneSelectionOwner.entries.size - 1, cleared.size)
        }
    }
}
