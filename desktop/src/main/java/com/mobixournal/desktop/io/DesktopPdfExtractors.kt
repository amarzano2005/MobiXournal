package com.mobixournal.desktop.io

import com.mobixournal.render.CharBox
import com.mobixournal.render.PdfGlyphBoxMath
import com.mobixournal.render.PdfOutline
import com.mobixournal.render.PdfOutlineEntry
import com.mobixournal.render.PdfOutlineNode
import com.mobixournal.render.PdfOutlineTree
import com.mobixournal.render.PdfPageLayout
import com.mobixournal.render.PdfTextIndex
import com.mobixournal.render.PdfWord
import java.util.IdentityHashMap
import kotlin.math.hypot
import org.apache.pdfbox.cos.COSDictionary
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition

/**
 * The window's PDF text and outline extractors over `org.apache.pdfbox`.
 *
 * Uses true font ascent/descent metrics, effective `CropBox`, and page `/Rotate` via
 * [PdfGlyphBoxMath], then runs column-aware reading-order layout via [PdfPageLayout] so visual
 * selection boxes match the rendered sheet pixel-for-pixel.
 */
internal object DesktopPdfText {

    /** How many times the last [of] walked a document — `1` for any document with a page. */
    internal var traversals: Int = 0
        private set

    /** Full-document extraction in a single traversal. */
    fun of(doc: PDDocument): PdfTextIndex {
        val count = doc.numberOfPages.coerceAtLeast(0)
        if (count == 0) {
            traversals = 0
            return PdfTextIndex(emptyList())
        }
        val stripper = PageCharStripper(start = 1, end = count, total = count)
        stripper.getText(doc)
        traversals = 1
        return PdfTextIndex(stripper.buildPages())
    }

    /** Extract a single 0-based [pageIndex] immediately (used for page-first interactive readiness). */
    fun extractPage(doc: PDDocument, pageIndex: Int): List<PdfWord> {
        val count = doc.numberOfPages
        if (pageIndex !in 0 until count) return emptyList()
        val p = pageIndex + 1
        val stripper = PageCharStripper(start = p, end = p, total = count)
        stripper.getText(doc)
        return stripper.buildPage(pageIndex)
    }

    /** Collects positioned [CharBox]es per page using raw `textMatrix` + font descriptor metrics. */
    private class PageCharStripper(
        start: Int,
        end: Int,
        total: Int,
    ) : PDFTextStripper() {
        private val pageChars = Array(total) { ArrayList<CharBox>() }

        init {
            // Layout and column order are computed cleanly by PdfPageLayout after collecting all glyphs.
            sortByPosition = false
            startPage = start
            endPage = end
        }

        override fun writeString(text: String, textPositions: List<TextPosition>) {
            val pageIdx = currentPageNo - 1
            if (pageIdx !in pageChars.indices) return
            val page: PDPage = currentPage ?: return
            val crop = page.cropBox ?: page.mediaBox ?: return
            val cropLlx = crop.lowerLeftX.toDouble()
            val cropLly = crop.lowerLeftY.toDouble()
            val cropW = crop.width.toDouble()
            val cropH = crop.height.toDouble()
            val rot = page.rotation

            val bucket = pageChars[pageIdx]
            for (tp in textPositions) {
                val unicode = tp.unicode ?: continue
                if (unicode.isEmpty()) continue
                val m = tp.textMatrix
                val ux = m.scaleX.toDouble()
                val uy = m.shearY.toDouble()
                val uLen = hypot(ux, uy)
                val vx = m.shearX.toDouble()
                val vy = m.scaleY.toDouble()
                val vLen = hypot(vx, vy)
                val dirX = if (uLen > 1e-6) ux / uLen else 1.0
                val dirY = if (uLen > 1e-6) uy / uLen else 0.0
                val upX = if (vLen > 1e-6) vx / vLen else 0.0
                val upY = if (vLen > 1e-6) vy / vLen else 1.0

                val fontSizePt = tp.fontSizeInPt.toDouble().let { if (it > 0.5) it else vLen }
                val desc = tp.font?.fontDescriptor
                val (ascentPt, descentPt) = PdfGlyphBoxMath.fontMetricsPt(
                    ascentThousandths = desc?.ascent,
                    descentThousandths = desc?.descent,
                    capHeightThousandths = desc?.capHeight,
                    fontSizePt = fontSizePt,
                )
                val advanceLen = tp.widthDirAdj.toDouble().coerceAtLeast(0.0)
                bucket += PdfGlyphBoxMath.fromPdfUserSpace(
                    text = unicode,
                    pdfX = m.translateX.toDouble(),
                    pdfY = m.translateY.toDouble(),
                    advanceX = dirX * advanceLen,
                    advanceY = dirY * advanceLen,
                    upX = upX,
                    upY = upY,
                    ascentPt = ascentPt,
                    descentPt = descentPt,
                    cropLlx = cropLlx,
                    cropLly = cropLly,
                    cropWidth = cropW,
                    cropHeight = cropH,
                    rotationDeg = rot,
                )
            }
        }

        fun buildPage(pageIdx: Int): List<PdfWord> =
            PdfPageLayout.buildWords(pageChars.getOrNull(pageIdx).orEmpty())

        fun buildPages(): List<List<PdfWord>> =
            pageChars.map { PdfPageLayout.buildWords(it) }
    }
}

/**
 * The window's reader of a PDF's **outline** (its `/Outlines` bookmark tree).
 */
internal object DesktopPdfOutline {

    fun of(doc: PDDocument): PdfOutline {
        val first = doc.documentCatalog?.documentOutline?.firstChild
        return PdfOutlineTree.flatten(Reader(doc).siblings(first))
    }

    private class Reader(private val doc: PDDocument) {
        private val visited = IdentityHashMap<COSDictionary, Boolean>()
        private var remaining = MAX_NODES

        fun siblings(first: PDOutlineItem?): List<PdfOutlineNode> {
            var item = first
            val nodes = ArrayList<PdfOutlineNode>()
            while (item != null && remaining > 0 && !visited.containsKey(item.cosObject)) {
                visited[item.cosObject] = true
                remaining--
                nodes += PdfOutlineNode(
                    title = item.title.orEmpty(),
                    pageIndex = pageIndex(item),
                    children = siblings(item.firstChild),
                )
                item = item.nextSibling
            }
            return nodes
        }

        /** The 0-based page [item] points to, or [PdfOutlineEntry.NO_DESTINATION] if it points nowhere. */
        private fun pageIndex(item: PDOutlineItem): Int {
            val page = runCatching { item.findDestinationPage(doc) }.getOrNull()
                ?: return PdfOutlineEntry.NO_DESTINATION
            val index = runCatching { doc.pages.indexOf(page) }.getOrDefault(-1)
            return if (index >= 0) index else PdfOutlineEntry.NO_DESTINATION
        }

        private companion object {
            const val MAX_NODES = 20_000
        }
    }
}
