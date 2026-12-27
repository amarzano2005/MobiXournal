package com.mobixournal.desktop.shell

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.format.model.OutlineNode
import com.mobixournal.render.OutlineEdits
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class DesktopBookmarkNavigationTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private fun show(): DesktopShellState {
        val settings = DesktopSettings(temp.newFile()).apply {
            newDocumentFormat = DesktopNewDocumentFormat.MOBIX
            documentFormatChosen = true
        }
        val state = DesktopShellState(settings).also { it.newDocument() }
        repeat(40) { state.pagesSection.addBookmark("Row $it") }
        val tab = state.tabs.active!!
        compose.setContent {
            MaterialTheme {
                ContentsPanel(tab, {}, ContentsEdits(
                    add = { title, page -> state.pagesSection.addBookmark(title, page = page) },
                    rename = state.pagesSection::renameBookmark,
                    remove = state.pagesSection::deleteBookmark,
                    move = state.pagesSection::moveBookmark,
                ), Modifier.width(320.dp).height(400.dp))
            }
        }
        return state
    }

    @Test fun addRenameUndoAndRedoRefreshTheOpenFilteredPanel() {
        val state = show()
        try {
            compose.onNodeWithContentDescription("Filter…").performTextInput("Row 39")
            compose.onNodeWithContentDescription("Row 39, page 1").assertExists()
            compose.onNodeWithContentDescription("Add bookmark").performClick()
            compose.onNodeWithContentDescription("Bookmark title").performTextInput("New item")
            compose.onNodeWithText("Add").performClick()
            compose.onNodeWithText("New item").assertIsDisplayed()
            compose.onNodeWithContentDescription("New item, page 1").performMouseInput { enter(); moveTo(center) }
            compose.onNodeWithContentDescription("Rename New item", useUnmergedTree = true).performClick()
            compose.onNodeWithContentDescription("Bookmark title").performTextReplacement("Renamed item")
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithContentDescription("Rename Renamed item").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals("Renamed item", state.tabs.active!!.document.model.outline.nodes.last().title)
                state.tabs.active!!.undo()
            }
            compose.onNodeWithText("New item").assertIsDisplayed()
            compose.runOnIdle { state.tabs.active!!.redo() }
            compose.onNodeWithText("Renamed item").assertIsDisplayed()
        } finally { state.tabs.closeAll() }
    }

    @Test fun bookmarksSortAutomaticallyByPageOrderAndDeleteRemovesRow() {
        val settings = DesktopSettings(temp.newFile()).apply {
            newDocumentFormat = DesktopNewDocumentFormat.MOBIX
            documentFormatChosen = true
        }
        val state = DesktopShellState(settings).also { it.newDocument() }
        try {
            val tab = state.tabs.active!!
            val p0 = tab.document.page(0).copy(id = "pg_0")
            val p1 = p0.copy(id = "pg_1")
            val p2 = p0.copy(id = "pg_2")
            tab.document.replacePages(listOf(p0, p1, p2))
            state.pagesSection.addBookmark("Later", page = 2)
            state.pagesSection.addBookmark("Earlier", page = 0)
            compose.setContent {
                MaterialTheme {
                    ContentsPanel(tab, {}, ContentsEdits(
                        add = { title, page -> state.pagesSection.addBookmark(title, page = page) },
                        rename = state.pagesSection::renameBookmark,
                        remove = state.pagesSection::deleteBookmark,
                        move = state.pagesSection::moveBookmark,
                    ), Modifier.width(320.dp).height(400.dp))
                }
            }
            val earlierY = compose.onNodeWithText("Earlier").fetchSemanticsNode().boundsInRoot.top
            val laterY = compose.onNodeWithText("Later").fetchSemanticsNode().boundsInRoot.top
            assertTrue("page 1 bookmark appears above page 3 bookmark", earlierY < laterY)

            compose.onNodeWithContentDescription("Earlier, page 1").performMouseInput { enter(); moveTo(center) }
            compose.onNodeWithContentDescription("Delete Earlier", useUnmergedTree = true).performClick()
            compose.onNodeWithText("Delete").performClick()
            compose.onNodeWithText("Earlier").assertDoesNotExist()
        } finally { state.tabs.closeAll() }
    }
}
