package com.mobixournal.render

import com.mobixournal.format.mobix.PageSource
import com.mobixournal.format.model.*
import org.junit.Assert.*
import org.junit.Test

class PageTextIndexTest {
    @Test fun repeatedQueriesReadNoPagesAndAnEditReadsOnlyItsPage() {
        var reads = 0
        val pages = List(20) { Page(100.0, 100.0, Background.Solid(-1, "plain"),
            listOf(Layer(listOf(TextElement("Sans", 10.0, 1.0, 2.0, 0, "alpha beta"))))) }
        val source = object : PageSource {
            override val pageCount = pages.size
            override fun pageId(index: Int): String? = null
            override fun page(index: Int): Page { reads++; return pages[index] }
        }
        val versions = LongArray(20)
        val index = PageTextIndex()
        fun find(query: String) = index.find(source, { versions[it] }, null, { emptyList() }, query, null)
        assertEquals(DocumentSearch.find(source, null as PdfTextIndex?, "alpha"), find("alpha"))
        val initial = reads
        assertEquals(20, find("beta").size)
        assertEquals(initial, reads)
        versions[7]++
        find("alpha")
        assertEquals(initial + 1, reads)
        index.clear()
        find("alpha")
        assertEquals(initial + 21, reads)
    }

    @Test fun incrementalLazyPdfTextIndexInvalidatesCachedEmptyPagesWhenPopulated() {
        val lazy = PdfTextIndex.lazy(3)
        lazy.setPageWords(0, listOf(PdfWord("zero", 0.0, 0.0, 20.0, 10.0)))
        val pages = (0..2).map { p ->
            Page(100.0, 100.0, Background.Pdf(domain = "absolute", filename = "doc.pdf", pageNo = p), emptyList())
        }
        val doc = Document(pages = pages)
        val index = PageTextIndex()

        assertEquals(listOf(0), index.find(doc, lazy, "zero", null).map { it.pageIndex })
        assertTrue(index.find(doc, lazy, "two", null).isEmpty())

        // Populate remaining pages in-place on the SAME PdfTextIndex instance.
        lazy.setPageWords(1, listOf(PdfWord("one", 0.0, 0.0, 20.0, 10.0)))
        lazy.setPageWords(2, listOf(PdfWord("two", 0.0, 0.0, 20.0, 10.0)))

        assertEquals(listOf(1), index.find(doc, lazy, "one", null).map { it.pageIndex })
        assertEquals(listOf(2), index.find(doc, lazy, "two", null).map { it.pageIndex })
    }

    @Test fun findMapsPdfWordsByBackgroundPdfPageNoAndSkipsSolidPages() {
        val pdf = PdfTextIndex(
            listOf(
                listOf(PdfWord("target", 0.0, 0.0, 20.0, 10.0)),
                listOf(PdfWord("other", 0.0, 0.0, 20.0, 10.0)),
                listOf(PdfWord("target", 0.0, 0.0, 20.0, 10.0)),
            ),
        )
        val doc = Document(
            pages = listOf(
                Page(100.0, 100.0, Background.Solid(-1, "plain"), emptyList()),
                Page(100.0, 100.0, Background.Pdf(domain = "absolute", filename = "doc.pdf", pageNo = 2), emptyList()),
                Page(100.0, 100.0, Background.Pdf(domain = "absolute", filename = "doc.pdf", pageNo = 1), emptyList()),
                Page(100.0, 100.0, Background.Pdf(domain = "absolute", filename = "doc.pdf", pageNo = 0), emptyList()),
            ),
        )
        val index = PageTextIndex()

        assertEquals(listOf(1, 3), index.find(doc, pdf, "target", null).map { it.pageIndex })
        assertEquals(listOf(2), index.find(doc, pdf, "other", null).map { it.pageIndex })
    }
}
