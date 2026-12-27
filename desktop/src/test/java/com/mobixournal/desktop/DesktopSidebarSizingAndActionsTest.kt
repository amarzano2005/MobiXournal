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
import com.mobixournal.desktop.shell.SidebarSizing
import com.mobixournal.desktop.shell.StatusLayerPopoverContent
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
    fun searchResultsStayVisibleOnPagesAndBookmarksTabs() {
        val file = temp.newFile("search.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(3)) }
        val tab = DesktopTabs().also { it.open(DocumentLoader.load(file)) }.active!!
        tab.searchQuery = "alpha"
        tab.search = DesktopSearch(
            query = "alpha",
            hits = listOf(SearchHit(pageIndex = 1, boxes = emptyList(), snippet = "alpha match here")),
            current = 0,
        )
        tab.contentsView = DesktopSidebarView.PAGES
        compose.setContent {
            DesktopTheme.Apply {
                PageSidebar(
                    tab = tab,
                    cache = mutableMapOf<Int, ImageBitmap>(),
                    onSelectPage = {},
                    revision = 0,
                    sizing = SidebarSizing(),
                    modifier = Modifier.size(216.dp, 600.dp),
                )
            }
        }
        compose.onNodeWithText("alpha match here").assertIsDisplayed()
        compose.runOnIdle { tab.contentsView = DesktopSidebarView.CONTENTS }
        compose.onNodeWithText("alpha match here").assertIsDisplayed()
        tab.document.close()
    }

    @Test
    fun statusLayerPopoverWiresAddVisibilityAndBackgroundSetup() {
        var adds = 0
        var toggled = -1
        var openedSetup = 0
        val actions = LayerMenuActions(
            layers = listOf(
                LayerRowInfo(index = 0, label = "Background", visible = true, active = false, elementCount = 2),
                LayerRowInfo(index = 1, label = "Ink", visible = true, active = true, elementCount = 5),
            ),
            activeIndex = 1,
            addLayer = { adds++ },
            toggleHidden = { index, _ -> toggled = index },
            canManage = true,
            canMergeDown = true,
            canDelete = true,
        )
        compose.setContent {
            DesktopTheme.Apply {
                MaterialTheme {
                    StatusLayerPopoverContent(
                        layers = actions,
                        readOnly = false,
                        backgroundSummary = "Graph 5 mm",
                        onOpenPageSetup = { openedSetup++ },
                        onDismiss = {},
                    )
                }
            }
        }
        compose.onNodeWithText("+ New layer").performClick()
        compose.onNodeWithContentDescription("Hide Ink").performClick()
        compose.onNodeWithText("Setup…").performClick()
        compose.runOnIdle {
            assertEquals(1, adds)
            assertEquals(1, toggled)
            assertEquals(1, openedSetup)
        }
    }
}
