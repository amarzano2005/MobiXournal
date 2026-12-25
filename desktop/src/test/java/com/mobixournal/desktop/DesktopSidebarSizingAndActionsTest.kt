package com.mobixournal.desktop

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopSearch
import com.mobixournal.desktop.shell.DesktopSidebarView
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.LayerMenuActions
import com.mobixournal.desktop.shell.LayerRowInfo
import com.mobixournal.desktop.shell.PageSidebar
import com.mobixournal.desktop.shell.SIDEBAR_DEFAULT_WIDTH
import com.mobixournal.desktop.shell.SIDEBAR_MAX_WIDTH
import com.mobixournal.desktop.shell.SIDEBAR_MIN_WIDTH
import com.mobixournal.desktop.shell.SidebarLayersPane
import com.mobixournal.desktop.shell.SidebarSizing
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.render.SearchHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopSidebarSizingAndActionsTest {

    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun sidebarSizingClampsResetsAndCapsToAvailableSpace() {
        val sizing = SidebarSizing()
        assertEquals(SIDEBAR_DEFAULT_WIDTH, sizing.width)
        sizing.resize(1000.dp)
        assertEquals(SIDEBAR_MAX_WIDTH, sizing.width)
        sizing.resize((-1000).dp)
        assertEquals(SIDEBAR_MIN_WIDTH, sizing.width)
        sizing.resize(40.dp)
        assertEquals(SIDEBAR_MIN_WIDTH + 40.dp, sizing.width)
        assertTrue(sizing.effective(300.dp) <= 135.dp)
        sizing.reset()
        assertEquals(SIDEBAR_DEFAULT_WIDTH, sizing.width)
    }

    @Test
    fun searchResultsStayVisibleOnLayersAndBookmarksTabs() {
        val file = temp.newFile("search.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(3)) }
        val tab = DesktopTabs().also { it.open(DocumentLoader.load(file)) }.active!!
        tab.searchQuery = "alpha"
        tab.search = DesktopSearch(
            query = "alpha",
            hits = listOf(SearchHit(pageIndex = 1, boxes = emptyList(), snippet = "alpha match here")),
            current = 0,
        )
        tab.contentsView = DesktopSidebarView.LAYERS
        compose.setContent {
            DesktopTheme.Apply {
                PageSidebar(
                    tab = tab,
                    cache = mutableMapOf<Int, ImageBitmap>(),
                    onSelectPage = {},
                    revision = 0,
                    sizing = SidebarSizing(),
                    modifier = Modifier.size(240.dp, 600.dp),
                )
            }
        }
        compose.onNodeWithText("alpha match here").assertIsDisplayed()
        compose.runOnIdle { tab.contentsView = DesktopSidebarView.CONTENTS }
        compose.onNodeWithText("alpha match here").assertIsDisplayed()
        tab.document.close()
    }

    @Test
    fun sidebarLayersPaneWiresAddRenameDeleteAndVisibility() {
        val file = temp.newFile("layers-pane.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val tab = DesktopTabs().also { it.open(DocumentLoader.load(file)) }.active!!
        var adds = 0
        var renames = -1
        var deletes = 0
        var toggled = -1
        val actions = LayerMenuActions(
            layers = listOf(
                LayerRowInfo(index = 0, label = "Background", visible = true, active = false),
                LayerRowInfo(index = 1, label = "Ink", visible = true, active = true),
            ),
            activeIndex = 1,
            addLayer = { adds++ },
            rename = { renames = it },
            delete = { deletes++ },
            toggleHidden = { index, _ -> toggled = index },
            canManage = true,
            canMergeDown = true,
            canDelete = true,
        )
        compose.setContent {
            DesktopTheme.Apply {
                MaterialTheme {
                    SidebarLayersPane(tab = tab, actions = actions, modifier = Modifier.size(240.dp, 400.dp))
                }
            }
        }
        compose.onNodeWithContentDescription("Add layer").performClick()
        compose.onNodeWithContentDescription("Rename layer").performClick()
        compose.onNodeWithContentDescription("Delete layer").performClick()
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Hide layer"))[0].performClick()
        compose.runOnIdle {
            assertEquals(1, adds)
            assertEquals(1, renames)
            assertEquals(1, deletes)
            assertEquals(1, toggled)
        }
        tab.document.close()
    }
}
