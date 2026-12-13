package com.mobixournal.desktop.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.mobixournal.render.OutlineRow
import org.jetbrains.skia.Image
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Measure actual descendants, including the tooltip's text and a four-digit destination. */
@OptIn(ExperimentalTestApi::class)
class DesktopContentsMeasurementTest {
    @get:Rule val compose = createComposeRule()
    private val title = "A very long chapter title about optical experiments and measurements"

    private fun show(expanded: Boolean) {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(240.dp).testTag("sidebar")) {
                    SidebarViewSwitch(DesktopSidebarView.CONTENTS) {}
                    OutlineRowView(
                        OutlineRow(id = "bkm_parent", title = title, depth = 0, page = 1233,
                            branch = true, expanded = expanded),
                        240f, 1234, {}, onToggle = {}, onRename = {}, onDelete = {},
                    )
                    if (expanded) OutlineRowView(
                        OutlineRow(id = "bkm_child", title = "Child section with a long title", depth = 8, page = 12),
                        240f, 1234, {}, onRename = {}, onDelete = {},
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun verifyRow(name: String, number: String) {
        val titleNode = compose.onAllNodesWithText(name, useUnmergedTree = true).onFirst()
        val pageNode = compose.onNodeWithText(number, useUnmergedTree = true)
        val bounds = compose.onNodeWithTag("sidebar").fetchSemanticsNode().boundsInRoot
        val pageBounds = pageNode.fetchSemanticsNode().boundsInRoot
        val titleBounds = titleNode.fetchSemanticsNode().boundsInRoot
        listOf(pageBounds, titleBounds).forEach {
            assertTrue("$it inside $bounds", it.left >= bounds.left && it.right <= bounds.right)
            assertTrue(it.top >= bounds.top && it.bottom <= bounds.bottom)
            assertTrue(it.width > 0 && it.height > 0)
        }
        assertTrue("title precedes right-aligned page number", titleBounds.right <= pageBounds.left)
        val layouts = mutableListOf<TextLayoutResult>()
        pageNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(1, layout.lineCount)
        assertFalse("no vertical overflow", layout.didOverflowHeight)
        assertTrue("all digits fit: ${layout.getLineRight(0)} <= ${pageBounds.width}", layout.getLineRight(0) <= pageBounds.width)
        compose.onNodeWithContentDescription("Rename $name", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Delete $name", useUnmergedTree = true).assertDoesNotExist()
        titleNode.performMouseInput {
            enter(center)
            moveTo(center)
        }
        compose.waitForIdle()
        val renameBounds = compose.onNodeWithContentDescription("Rename $name", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val deleteBounds = compose.onNodeWithContentDescription("Delete $name", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("actions appear inside bounds on hover", renameBounds.left >= titleBounds.right && deleteBounds.right <= bounds.right)
        assertTrue("rename precedes delete", renameBounds.right <= deleteBounds.left)
        titleNode.performMouseInput { exit() }
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        val bitmap = compose.onNodeWithTag("sidebar").captureToImage().asSkiaBitmap()
        val file = File("build/contents-$name.png")
        file.parentFile.mkdirs()
        file.writeBytes(Image.makeFromBitmap(bitmap).encodeToData()!!.bytes)
    }

    @Test fun expandedRowsKeepEveryColumnInside240dp() {
        show(true)
        verifyRow(title, "1234")
        verifyRow("Child section with a long title", "13")
        val parentTitle = compose.onAllNodesWithText(title, useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
        val childTitle = compose.onAllNodesWithText("Child section with a long title", useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("child is indented further right than parent", childTitle.left > parentTitle.left)
        val arrow = compose.onNodeWithContentDescription("Collapse $title", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(arrow.left >= 0 && arrow.right <= parentTitle.left)
        screenshot("expanded")
    }

    @Test fun collapsedChapterKeepsItsActionsAndNumberInside240dp() {
        show(false)
        verifyRow(title, "1234")
        compose.onNodeWithText("Child section with a long title").assertDoesNotExist()
        screenshot("collapsed")
    }
}

