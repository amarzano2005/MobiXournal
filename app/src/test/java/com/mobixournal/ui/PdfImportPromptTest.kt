package com.mobixournal.ui

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ABSOLUTE_DOMAIN
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.PageRangePlan
import com.mobixournal.render.documentWithPdfReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **The tablet's import question** — what it opens on, what the field means, and what the *Add* / *Replace*
 * answers keep while the field is being edited.
 *
 * The card is a value, not a composable: the answer and the selection live in [PdfImportPrompt], so a
 * re-layout (a rotation, the keyboard, a narrower pane) cannot forget which answer was picked, and the same
 * field is what [MainActivityDocuments.confirmPdfImport] reads.
 */
class PdfImportPromptTest {

    private fun prompt(pages: String = "1-5", count: Int = 5) = PdfImportPrompt(
        file = File("handout.pdf"),
        reference = "content://handout.pdf",
        name = "handout.pdf",
        pageCount = count,
        pages = pages,
    )

    @Test
    fun `a card opens on the whole file and names how many pages that is`() {
        val fresh = PdfImportPrompt(File("a.pdf"), "content://a", "a.pdf", 108)
        assertEquals("1-108", fresh.pages)
        assertEquals(108, fresh.count)
        assertEquals((0 until 108).toList(), fresh.chosen)
        assertEquals(ImportPdfMode.APPEND, fresh.mode)
        assertEquals("filename markers require explicit opt-in", false, fresh.bookmark)
    }

    @Test
    fun `a selection of several runs is what the command imports`() {
        val chosen = prompt(pages = "2,4-5").chosen
        assertEquals(listOf(1, 3, 4), chosen)
        assertEquals(3, prompt(pages = "2,4-5").count)
    }

    @Test
    fun `the answer survives a page number being edited`() {
        val picked = prompt().let { it.copy(mode = ImportPdfMode.REPLACE) }
        val edited = picked.copy(pages = "3")
        assertEquals("the picked answer is still the picked answer", ImportPdfMode.REPLACE, edited.mode)
        assertEquals(listOf(2), edited.chosen)
    }

    @Test
    fun `a page outside the file is refused and the card cannot import`() {
        val wrong = prompt(pages = "2,9")
        assertTrue(wrong.range is PageRangePlan.Invalid)
        assertNull("no pages to bring", wrong.chosen)
        assertEquals(0, wrong.count)
        assertEquals("Pages are numbered 1 to 5.", (wrong.range as PageRangePlan.Invalid).message)
    }

    @Test
    fun `an empty field is refused rather than read as the whole file`() {
        val blank = prompt(pages = "")
        assertTrue(blank.range is PageRangePlan.Invalid)
        assertNull(blank.chosen)
    }

    @Test
    fun `missing PDF background defaults prompt to relink and keeps page count and ink`() {
        val relink = PdfImportPrompt(
            file = File("relinked.pdf"),
            reference = "content://relinked.pdf",
            name = "relinked.pdf",
            pageCount = 3,
            missingPdfBackground = true,
        )
        assertTrue(relink.relinkMissingPdf)
        val note = Stroke(Tool.PEN, 0xFF000000.toInt(), "round", listOf(StrokePoint(1.0, 2.0, 1.0), StrokePoint(5.0, 6.0, 1.0)), true)
        val doc = Document(
            pages = (1..3).map { p ->
                val bg = if (p == 1) Background.Pdf(domain = "attach", filename = "missing.pdf", pageNo = p)
                else Background.Pdf(domain = null, filename = null, pageNo = p)
                Page(595.0, 842.0, bg, listOf(Layer(elements = if (p == 1) listOf(note) else emptyList())))
            },
        )
        val retargeted = documentWithPdfReference(doc, relink.reference, ABSOLUTE_DOMAIN)
        assertEquals(3, retargeted.pages.size)
        assertEquals(1, retargeted.pages[0].layers[0].elements.size)
        val firstBg = retargeted.pages[0].background as Background.Pdf
        assertEquals("content://relinked.pdf", firstBg.filename)
        assertEquals(ABSOLUTE_DOMAIN, firstBg.domain)
        assertEquals(1, firstBg.pageNo)
        assertNull((retargeted.pages[1].background as Background.Pdf).filename)
        assertEquals(2, (retargeted.pages[1].background as Background.Pdf).pageNo)
        assertEquals(3, (retargeted.pages[2].background as Background.Pdf).pageNo)
    }

    @Test
    fun `resolvePdfImportTargetFormat uses target tab format and embedPdf flag`() {
        assertEquals(
            com.mobixournal.format.SaveFormat.ZIPPED,
            com.mobixournal.resolvePdfImportTargetFormat(com.mobixournal.format.SaveFormat.ORIGINAL, embedPdf = true),
        )
        assertEquals(
            com.mobixournal.format.SaveFormat.ORIGINAL,
            com.mobixournal.resolvePdfImportTargetFormat(com.mobixournal.format.SaveFormat.ZIPPED, embedPdf = false),
        )
        assertEquals(
            com.mobixournal.format.SaveFormat.MOBIX,
            com.mobixournal.resolvePdfImportTargetFormat(com.mobixournal.format.SaveFormat.MOBIX, embedPdf = false),
        )
        assertEquals(
            com.mobixournal.format.SaveFormat.MOBIX,
            com.mobixournal.resolvePdfImportTargetFormat(com.mobixournal.format.SaveFormat.MOBIX, embedPdf = true),
        )
    }
}
