package com.mobixournal.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.render.OutlineRow
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Real pixels must stay unfilled when a text command is hovered, pressed or focused. */
@OptIn(ExperimentalTestApi::class)
class SidebarTextFeedbackTest {
    @get:Rule val compose = createComposeRule()

    private fun assertNoFill(node: SemanticsNodeInteraction) {
        val resting = node.captureToImage().toPixelMap()
        fun check() {
            val actual = node.captureToImage().toPixelMap()
            // The band above the text spans the former pill, without crossing the focus underline.
            for (x in 2 until actual.width - 2) for (y in 2..5) {
                assertEquals("no state background at $x,$y", resting[x, y], actual[x, y])
            }
        }
        node.performMouseInput { enter(); moveTo(center) }
        compose.waitForIdle()
        check()
        node.performMouseInput { press() }
        compose.waitForIdle()
        check()
        node.performMouseInput { release(); exit() }
        node.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        node.assertIsFocused()
        check()
    }

    @Test fun pagesAndAddBookmarkNeverAcquireAPillBackground() {
        compose.setContent {
            DesktopTheme.Apply {
                Column(Modifier.width(240.dp).background(DesktopTheme.desk)) {
                    ContentsRowAction("Rename", "Chapter") {}
                }
            }
        }
        assertNoFill(compose.onNodeWithText("Rename"))
    }
    @Test fun overflowLightsItsWholeRowAndTheMenuHighlightsTheWholeRoundedEntry() {
        compose.setContent {
            DesktopTheme.Apply {
                Column(Modifier.width(240.dp).background(DesktopTheme.desk)) {
                    OutlineRowView(OutlineRow(id = "bkm_test", title = "Chapter", depth = 0, page = 1233),
                        240f, 1234, {}, onRename = {}, onDelete = {})
                }
            }
        }
        // The row is the control the pointer answers, overflow glyph included (`hoverFill` on the row):
        // hovering the row reveals its inline actions and lights the whole row with the rounded corner.
        val rowNode = compose.onNodeWithContentDescription("Chapter, page 1234")
        val row = compose.onAllNodes(isRoot()).onFirst()
        val middle = rowNode.fetchSemanticsNode().boundsInRoot.center.y.toInt()
        val resting = row.captureToImage().toPixelMap()
        rowNode.performMouseInput { enter(); moveTo(center) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Rename Chapter", useUnmergedTree = true).assertExists()
        val hovered = row.captureToImage().toPixelMap()
        assertNotEquals(
            "the row's air lights with the row, not just the glyph",
            resting[2, middle], hovered[2, middle],
        )
        assertEquals(
            "the rounded corner stays outside the state layer",
            resting[0, 0], hovered[0, 0],
        )
    }
}

