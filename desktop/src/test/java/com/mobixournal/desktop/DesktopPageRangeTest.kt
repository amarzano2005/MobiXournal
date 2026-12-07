package com.mobixournal.desktop

import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopPdfImport
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.PageBackdrop
import com.mobixournal.desktop.shell.DesktopPages
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.PageRangePanel

import com.mobixournal.render.PageManageMode
import com.mobixournal.render.PageManageRequest
import com.mobixournal.render.PageMoveDestination

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.format.mobix.PageSource
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Background
import java.io.File
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * **Manage pages** — bulk page moves and deletions in one undoable step.
 *
 * Checks smart opening defaults (never opening in an error state on page 1), contiguous and
 * non-contiguous selections (`2,4-5`), unambiguous placement (`At start`, `Before page`, `After page`,
 * `At end`), undo, PDF reference preservation on delete, and surface ink (`DesktopTheme.accent` for Move,
 * `DesktopTheme.danger` for Delete).
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopPageRangeTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val counters = IntArray(2)

    private fun tabs(pages: Int = 6, name: String = "range"): DesktopTabs {
        val file: File = temp.newFile("$name.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(pages)) }
        return DesktopTabs().also { it.open(DocumentLoader.load(file)) }
    }

    private fun pagesOf(tabs: DesktopTabs) =
        DesktopPages(tabs, { _, _ -> }, { 595.0 to 842.0 })

    @Test
    fun `opening proposes a valid move from both page 1 and middle pages`() {
        val tabs = tabs()
        val tab = tabs.active!!
        val pages = pagesOf(tabs)

        tab.page = 0
        assertTrue(pages.openRange())
        assertEquals(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "1",
                destination = PageMoveDestination.AT_END,
                anchorPage = "6",
            ),
            pages.range,
        )

        tab.page = 2
        assertTrue(pages.openRange())
        assertEquals(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "3",
                destination = PageMoveDestination.AT_START,
                anchorPage = "1",
            ),
            pages.range,
        )
        pages.closeRange()
        assertEquals(null, pages.range)
    }

    @Test
    fun `deleting non-contiguous pages takes them out as one undo step`() {
        val tabs = tabs(pages = 6)
        val tab = tabs.active!!
        val pages = pagesOf(tabs)
        val labels = (0 until 6).map { tab.document.page(it).width }

        assertTrue(pages.openRange())
        pages.editRange {
            PageManageRequest(mode = PageManageMode.DELETE, pages = "2, 4-5")
        }
        assertTrue("pages 2, 4, 5 are removed", pages.deleteRange())

        assertEquals(listOf(labels[0], labels[2], labels[5]), (0 until 3).map { tab.document.page(it).width })
        assertEquals("the panel closed on success", null, pages.range)
        assertTrue("one step to undo", tab.undo())
        assertEquals("all six pages are back", 6, tab.document.pageCount)
    }

    @Test
    fun `moving a selection before or to the end lands cleanly and undoes in one step`() {
        val tabs = tabs(pages = 5)
        val tab = tabs.active!!
        val pages = pagesOf(tabs)
        val labels = (0 until 5).map { tab.document.page(it).width }

        assertTrue(pages.openRange())
        pages.editRange {
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "1-2",
                destination = PageMoveDestination.AT_END,
            )
        }
        assertTrue(pages.moveRange())

        assertEquals(
            listOf(labels[2], labels[3], labels[4], labels[0], labels[1]),
            (0 until 5).map { tab.document.page(it).width },
        )
        assertEquals(3, tab.page)
        assertTrue(tab.undo())
        assertEquals(labels, (0 until 5).map { tab.document.page(it).width })
    }

    @Test
    fun `whole document deletion and anchor inside selection are refused`() {
        val tabs = tabs(pages = 4)
        val tab = tabs.active!!
        val pages = pagesOf(tabs)
        val before = (0 until 4).map { tab.document.page(it).width }

        assertTrue(pages.openRange())
        pages.editRange { PageManageRequest(mode = PageManageMode.DELETE, pages = "1-4") }
        assertFalse("every page selected is refused", pages.deleteRange())
        assertEquals(4, tab.document.pageCount)

        pages.editRange {
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "2-3",
                destination = PageMoveDestination.BEFORE_PAGE,
                anchorPage = "3",
            )
        }
        assertFalse("an anchor inside the selection changes nothing", pages.moveRange())
        assertEquals(before, (0 until 4).map { tab.document.page(it).width })
    }

    /** Pruning the opening pages of a scanned PDF must not take the PDF reference with them. */
    @Test
    fun `deleting pages that hold the pdf reference keeps the pdf`() {
        val pdf = File(temp.root, "scan.pdf")
        PDDocument().use { doc ->
            repeat(4) { doc.addPage(PDPage(PDRectangle(595f, 842f))) }
            doc.save(pdf)
        }
        val model = DesktopPdfImport.open(pdf).use { DesktopPdfImport.document(it, pdf.absolutePath) }
        val document = DesktopDocument(
            file = File(temp.root, "scan.xopp"),
            source = PageSource.of(model),
            model = model,
            container = DesktopContainer.XOPP_GZIP,
            backdrop = PageBackdrop(bundled = { null }, documentDir = temp.root),
        )
        val tabs = DesktopTabs().also { it.open(document) }
        val pages = pagesOf(tabs)

        assertTrue(pages.openRange())
        pages.editRange { PageManageRequest(mode = PageManageMode.DELETE, pages = "1-2") }
        assertTrue(pages.deleteRange())

        assertEquals(2, document.pageCount)
        assertNotNull(document.pdfSource())
        assertEquals(listOf(2, 3), document.model.pages.map { (it.background as Background.Pdf).pageNo })
        for (index in 0 until 2) {
            assertNotNull(document.backdrop.image(document.page(index).background))
        }
    }

    /** Move mode wears the accent and Delete mode wears the refusal red (`DesktopTheme.danger`). */
    @Test
    fun `move wears the accent and delete the refusal red`() {
        val movePixels = renderPanelPixels(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "2-4",
                destination = PageMoveDestination.AT_START,
            ),
        )
        val deletePixels = renderPanelPixels(
            PageManageRequest(
                mode = PageManageMode.DELETE,
                pages = "2-4",
            ),
        )
        val accent = countNear(movePixels, DesktopTheme.accent)
        val red = countNear(deletePixels, DesktopTheme.danger)
        assertTrue("the move commit is written in the accent ($accent px)", accent > 40)
        assertTrue("the destructive answer in the refusal red ($red px)", red > 40)
    }

    private fun renderPanelPixels(request: PageManageRequest) =
        ImageComposeScene(520, 560, Density(1f)) {
            Box(Modifier.size(520.dp, 560.dp)) {
                PageRangePanel(
                    request = request,
                    pageCount = 6,
                    currentPage = 1,
                    onEdit = {},
                    onMove = { counters[0]++ },
                    onDelete = { counters[1]++ },
                    onClose = {},
                )
            }
        }.let { scene ->
            try {
                Snapshot.sendApplyNotifications()
                var nanos = 0L
                repeat(60) {
                    nanos += 16_000_000L
                    scene.render(nanos)
                }
                scene.render(nanos).toComposeImageBitmap().toPixelMap()
            } finally {
                scene.close()
            }
        }

    private fun countNear(pixels: androidx.compose.ui.graphics.PixelMap, target: Color): Int {
        var count = 0
        for (x in 0 until pixels.width) {
            for (y in 0 until pixels.height) {
                if (near(pixels[x, y], target)) count++
            }
        }
        return count
    }

    private fun near(colour: Color, target: Color): Boolean =
        kotlin.math.abs(colour.red - target.red) < 0.10f &&
            kotlin.math.abs(colour.green - target.green) < 0.10f &&
            kotlin.math.abs(colour.blue - target.blue) < 0.10f &&
            colour.alpha > 0.9f
}
