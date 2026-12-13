package com.mobixournal.desktop

import com.mobixournal.desktop.io.askImportPdf
import com.mobixournal.desktop.io.confirmImportPdf
import com.mobixournal.desktop.io.editImportPdf
import com.mobixournal.desktop.io.importPdf
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.io.saveAs
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.shell.DesktopShellState

import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Background
import com.mobixournal.render.ImportPdfMode
import java.io.File
import java.util.zip.ZipFile
import com.mobixournal.format.model.OutlineTarget
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * **Import PDF as the window commands it** — the two answers and what a save does with the bytes.
 *
 * The card is a card; the rules that can be wrong live here, on the state, so they are ordinary JVM tests:
 * that *replace* opens the PDF in a tab of its own and never throws the open document away (the PC's
 * version of the tablet's "discard", written for a window with tabs), that *add* lands after the page in
 * view as **one** undo step and drops a single untouched blank sheet, that a second PDF is joined into the
 * first rather than referenced twice, and that a save carries the PDF into the file when the container can
 * hold it.
 */
class DesktopPdfImportCommandsTest {

    @get:Rule
    val temp = TemporaryFolder()

    /** A PDF of [pages] A4 pages in [folder], under a name no other case uses. */
    private fun pdf(pages: Int, folder: File = temp.root, name: String = "pdf"): File =
        File(folder, "$name-${pages}-${System.nanoTime()}.pdf").also { file ->
            PDDocument().use { document ->
                repeat(pages) { document.addPage(PDPage(PDRectangle.A4)) }
                document.save(file)
            }
        }

    @Test
    fun `replace opens the PDF in a new tab and leaves the open document alone`() {
        // The opened PDF is a new document, so it is named for the format the settings ask for; this
        // store is the test's own, with `.mobix` — the default — explicitly chosen.
        val settings = DesktopSettings(File(temp.root, "pdf-import.properties")).also { store ->
            store.newDocumentFormat = DesktopNewDocumentFormat.MOBIX
            store.documentFormatChosen = true
        }
        val state = DesktopShellState(settings)
        try {
            state.newDocument()
            val open = state.tabs.active!!
            val file = pdf(3)

            assertTrue(state.importPdf(file, ImportPdfMode.REPLACE))

            assertEquals("the document that was open is still open", 2, state.tabs.size)
            assertSame(open, state.tabs.all[0])
            val imported = state.tabs.active!!
            assertEquals("the PDF's pages are its pages", 3, imported.document.pageCount)
            assertTrue("nothing holds them yet, so it starts dirty", imported.isDirty)
            assertEquals("and it is proposed beside the PDF", temp.root, imported.file.parentFile)
            assertTrue(
                "named for the format the settings ask for: ${imported.file}",
                imported.file.name.endsWith(".mobix"),
            )
            assertNull(state.failure)
        } finally {
            state.tabs.closeAll()
        }
    }

    /**
     * A PDF of [pages] pages whose bookmarks are a chapter on page 1 and — with more than one page — a section
     * on the last one, so a seed has a nested row to write and a real destination to shift.
     */
    private fun pdfWithOutline(pages: Int, folder: File = temp.root, name: String = "outlined"): File =
        File(folder, "$name-${System.nanoTime()}.pdf").also { file ->
            PDDocument().use { document ->
                repeat(pages) { document.addPage(PDPage(PDRectangle.A4)) }
                val chapter = PDOutlineItem().apply {
                    title = "Chapter one"
                    destination = PDPageFitDestination().apply { page = document.getPage(0) }
                }
                if (pages > 1) {
                    chapter.addLast(
                        PDOutlineItem().apply {
                            title = "Section"
                            destination = PDPageFitDestination().apply { page = document.getPage(pages - 1) }
                        },
                    )
                }
                document.documentCatalog.documentOutline = PDDocumentOutline().apply { addLast(chapter) }
                document.save(file)
            }
        }

    @Test
    fun `a replacing import seeds the Contents from the PDF's own bookmarks`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            assertTrue(state.importPdf(pdfWithOutline(2, name = "outlined"), ImportPdfMode.REPLACE))
            val outline = state.tabs.active!!.document.model.outline

            val chapter = outline.nodes.single()
            assertEquals("chapter roots are not wrapped in a filename bookmark", "Chapter one", chapter.title)
            assertEquals("its destination is written down", OutlineTarget.Sheet(0), chapter.target)
            assertEquals(
                "and so is the section's, nested under it",
                OutlineTarget.Sheet(1),
                chapter.children.single().target,
            )
            assertTrue("every seeded row has a bookmark id", chapter.id.startsWith("bkm_"))
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a second import appends original chapters without a filename wrapper and undoes with its pages`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            assertTrue(state.importPdf(pdfWithOutline(2, name = "first"), ImportPdfMode.APPEND))
            val tab = state.tabs.active!!
            assertEquals("the first import is the tree itself", 1, tab.document.model.outline.nodes.size)

            assertTrue(state.importPdf(pdfWithOutline(1, name = "second"), ImportPdfMode.APPEND))

            val outline = tab.document.model.outline
            assertEquals("both PDFs keep their chapter roots", 2, outline.nodes.size)
            val chapter = outline.nodes.last()
            assertEquals("Chapter one", chapter.title)
            assertEquals("the arriving chapter uses the joined PDF numbering", OutlineTarget.Sheet(2), chapter.target)

            assertTrue("pages and tree are one step", tab.undo())
            assertEquals("the tree goes back with the pages", 1, tab.document.model.outline.nodes.size)
            assertEquals(2, tab.document.pageCount)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test fun `a filename marker is explicit and later imports preserve existing bookmark trees`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            assertTrue(state.importPdf(pdfWithOutline(2), ImportPdfMode.REPLACE, bookmark = "Chosen marker"))
            val marker = state.tabs.active!!.document.model.outline.nodes.single()
            assertEquals("Chosen marker", marker.title)
            assertEquals("Chapter one", marker.children.single().title)
            assertTrue(state.importPdf(pdfWithOutline(1), ImportPdfMode.APPEND))
            val nodes = state.tabs.active!!.document.model.outline.nodes
            assertEquals("existing markers are authored data", marker, nodes.first())
            assertEquals("new imports keep chapter roots", "Chapter one", nodes.last().title)
        } finally { state.tabs.closeAll() }
    }

    @Test
    fun `appending a PDF with a file bookmark onto paper pages targets the first PDF sheet, not document count`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val tab = state.tabs.active!!
            val blank = tab.document.page(0)
            tab.document.replacePages(listOf(blank, blank.copy(), blank.copy()))
            assertEquals(3, tab.document.pageCount)

            assertTrue(state.importPdf(pdfWithOutline(2, name = "notes"), ImportPdfMode.APPEND, bookmark = "Lecture"))
            val marker = tab.document.model.outline.nodes.single()
            assertEquals("marker targets PDF sheet 0, not page count 3", OutlineTarget.Sheet(0), marker.target)
            assertEquals(
                "resolves to the first appended PDF page at index 3",
                3,
                com.mobixournal.render.OutlineResolution.pageOf(tab.document.model.pages, marker.target!!),
            )
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `replacing with a subset of pages targets the first imported PDF sheet`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            assertTrue(
                state.importPdf(
                    pdfWithOutline(3, name = "subset"),
                    ImportPdfMode.REPLACE,
                    indices = listOf(1, 2),
                    bookmark = "Part 2",
                ),
            )
            val tab = state.tabs.active!!
            val marker = tab.document.model.outline.nodes.single()
            assertEquals("marker targets PDF sheet 1, not 0", OutlineTarget.Sheet(1), marker.target)
            assertEquals(
                "resolves to the first imported page at index 0",
                0,
                com.mobixournal.render.OutlineResolution.pageOf(tab.document.model.pages, marker.target!!),
            )
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a save and reopen keeps the seeded ids and destinations`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            assertTrue(state.importPdf(pdfWithOutline(2, name = "kept"), ImportPdfMode.REPLACE))
            val seeded = state.tabs.active!!.document.model.outline
            val target = File(temp.root, "seeded.mobix")

            state.saveAs(target, SaveFormat.MOBIX)
            assertNull(state.failure)

            DocumentLoader.load(target).use { reopened ->
                val kept = reopened.model.outline
                assertEquals("the ids are the file's, not the import's", seeded.nodes.map { it.id }, kept.nodes.map { it.id })
                assertEquals(
                    "and the destinations read back as written",
                    OutlineTarget.Sheet(1),
                    kept.nodes.single().children.single().target,
                )
            }
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `add lands after a lone blank sheet by replacing it, as one undo step`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val tab = state.tabs.active!!
            assertEquals("a new document is one empty sheet", 1, tab.document.pageCount)

            assertTrue(state.importPdf(pdf(3), ImportPdfMode.APPEND))

            assertEquals("the blank sheet is not stranded in front of the PDF", 3, tab.document.pageCount)
            assertEquals("and the reader lands on the PDF", 0, tab.page)
            assertTrue("the tab holds work the file does not", tab.isDirty)

            assertTrue("one step, not three", tab.undo())
            assertEquals("undo takes the whole import back", 1, tab.document.pageCount)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `add onto a document continues after its last page`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val tab = state.tabs.active!!
            state.importPdf(pdf(2, name = "first"), ImportPdfMode.APPEND)
            assertEquals(2, tab.document.pageCount)

            assertTrue(state.importPdf(pdf(3, name = "second"), ImportPdfMode.APPEND))

            assertEquals("the open pages stay, the new ones follow", 5, tab.document.pageCount)
            assertEquals("and the reader lands on the first arriving page", 2, tab.page)
            assertEquals(
                "the numbers continue across the joined file",
                listOf(0, 1, 2, 3, 4),
                tab.document.model.pages.map { (it.background as Background.Pdf).pageNo },
            )
            val references = tab.document.model.pages.mapNotNull { (it.background as? Background.Pdf)?.filename }.distinct()
            assertEquals("one PDF reference, never two", 1, references.size)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a mobix save bundles the PDF the import brought`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val file = pdf(2)
            assertTrue(state.importPdf(file, ImportPdfMode.APPEND))
            val target = File(temp.root, "carried.mobix")

            state.saveAs(target, SaveFormat.MOBIX)
            assertNull(state.failure)

            ZipFile(target).use { zip ->
                assertTrue(
                    "the archive carries the PDF's bytes: ${zip.entries().toList().map { it.name }}",
                    zip.entries().toList().any { it.name.endsWith(".pdf") },
                )
            }
            DocumentLoader.load(target).use { reopened ->
                val background = reopened.model.pages.first().background
                assertTrue("and the page is still a PDF page: $background", background is Background.Pdf)
                // The strongest reading of "it travelled": the reopened document paints its own page from
                // bytes it carries, with no folder to help it.
                val source = reopened.backdrop.sourcePdf(background as Background.Pdf)
                assertNotNull("the PDF is reachable from the file itself", source)
                source!!.use { assertEquals("and it is the picked PDF", 2, it.numberOfPages) }
            }
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a zipped xopp attaches the PDF the import brought`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            assertTrue(state.importPdf(pdf(2), ImportPdfMode.APPEND))
            val zipped = File(temp.root, "attached.xopp")

            state.saveAs(zipped, SaveFormat.ZIPPED)

            assertNull(state.failure)
            ZipFile(zipped).use { zip -> assertNotNull("the package carries its PDF", zip.getEntry("bg.pdf")) }
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a plain xopp names the PDF beside it`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val file = pdf(2)
            assertTrue(state.importPdf(file, ImportPdfMode.APPEND))
            val plain = File(temp.root, "linked.xopp")

            state.saveAs(plain, SaveFormat.ORIGINAL)

            assertNull(state.failure)
            val reference = state.tabs.active!!.document.model.pages.first().background as Background.Pdf
            assertEquals("a gzip .xopp names the file and nothing more", file.name, reference.filename)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a PDF that cannot be read changes nothing and says why`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val tab = state.tabs.active!!
            val broken = File(temp.root, "broken.pdf").apply { writeText("not a PDF") }

            assertTrue("nothing lands", !state.importPdf(broken, ImportPdfMode.APPEND))
            assertEquals("the document is as it was", 1, tab.document.pageCount)
            assertEquals("and the window says why", "This PDF could not be imported", state.failure?.title)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `opening a PDF asks for the page range and imports it into a new tab`() {
        val state = DesktopShellState()
        try {
            state.newDocument()
            val firstTab = state.tabs.active!!
            val file = pdf(4)

            state.open(file)
            assertNull("Open on a PDF imports directly without a page-range prompt", state.importRequest)
            assertEquals("opened in a second tab", 2, state.tabs.size)
            assertSame(firstTab, state.tabs.all[0])
            assertEquals("all pages were imported", 4, state.tabs.active!!.document.pageCount)

            state.askImportPdf(file, chooseMode = false)
            val request = state.importRequest
            assertNotNull("askImportPdf raises the page-range question", request)
            assertEquals("mode is fixed to a new tab", ImportPdfMode.REPLACE, request!!.mode)
            assertTrue("no append/replace choice is needed", !request.chooseMode)

            state.editImportPdf { it.copy(pages = "2-3") }
            state.confirmImportPdf()

            assertEquals("opened in a third tab", 3, state.tabs.size)
            assertEquals("only the requested pages were imported", 2, state.tabs.active!!.document.pageCount)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `importing a PDF with no open tab behaves like opening a PDF`() {
        val state = DesktopShellState()
        try {
            assertTrue("no tab is open", state.tabs.isEmpty)
            val file = pdf(3)

            state.askImportPdf(file)
            val request = state.importRequest
            assertNotNull("the question is raised", request)
            assertEquals(ImportPdfMode.REPLACE, request!!.mode)
            assertTrue("with no open tab, it goes straight to a new tab", !request.chooseMode)

            state.confirmImportPdf()
            assertEquals(1, state.tabs.size)
            assertEquals(3, state.tabs.active!!.document.pageCount)
        } finally {
            state.tabs.closeAll()
        }
    }
}
