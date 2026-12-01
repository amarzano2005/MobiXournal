package com.mobixournal.render

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlin.math.hypot

/**
 * Extracts positioned words from an imported PDF into a [PdfTextIndex] using PDFBox
 * ([PDFTextStripper]).
 *
 * Uses raw glyph text matrices paired with real font ascent/descent metrics ([PdfGlyphBoxMath])
 * transformed through each page's effective `CropBox` and `/Rotate`, and groups glyphs with
 * XY-cut column/gutter segmentation ([PdfPageLayout]) so multi-column papers never interleave
 * columns or bridge column gutters.
 */
class PdfTextExtractor {

    /**
     * How many times the last full-document [extract] asked PDFBox to walk a document — `1` for any
     * document with at least one page, `0` for one that could not be opened or has none.
     */
    internal var traversals: Int = 0
        private set

    fun extract(file: File): PdfTextIndex = runCatching { extractOrThrow(file) }.getOrElse { PdfTextIndex(emptyList()) }

    /** Extract the entire [file], propagating any load or parse error instead of masquerading as a scan. */
    fun extractOrThrow(file: File): PdfTextIndex {
        return PDDocument.load(file).use { doc -> extract(doc) }
    }

    /** Extract all pages from an already-opened [doc] in a single PDFBox traversal. */
    fun extract(doc: PDDocument): PdfTextIndex {
        val pageCount = doc.numberOfPages.coerceAtLeast(0)
        if (pageCount == 0) {
            traversals = 0
            return PdfTextIndex(emptyList())
        }
        val stripper = PageCharStripper(start = 1, end = pageCount, total = pageCount)
        stripper.getText(doc)
        traversals = 1
        return PdfTextIndex(stripper.buildPages())
    }

    /** Extract a single 0-based [pageIndex] from an already-opened [doc] for instant page-first readiness. */
    fun extractPage(doc: PDDocument, pageIndex: Int): List<PdfWord> {
        val pageCount = doc.numberOfPages.coerceAtLeast(0)
        if (pageIndex !in 0 until pageCount) return emptyList()
        val p = pageIndex + 1
        val stripper = PageCharStripper(start = p, end = p, total = pageCount)
        stripper.getText(doc)
        return stripper.buildPage(pageIndex)
    }

    private class PageCharStripper(
        start: Int,
        end: Int,
        total: Int,
    ) : PDFTextStripper() {
        private val pageChars = Array(total) { ArrayList<CharBox>() }

        init {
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
                if (m != null) {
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
                } else {
                    val fallbackH = tp.heightDir.toDouble().let { if (it > 0.0) it else tp.fontSizeInPt.toDouble() }
                    bucket += glyphBoxes(
                        text = unicode,
                        left = tp.xDirAdj.toDouble(),
                        bottom = tp.yDirAdj.toDouble(),
                        width = tp.widthDirAdj.toDouble(),
                        height = fallbackH,
                    )
                }
            }
        }

        fun buildPage(pageIdx: Int): List<PdfWord> =
            PdfPageLayout.buildWords(pageChars.getOrNull(pageIdx).orEmpty())

        fun buildPages(): List<List<PdfWord>> =
            pageChars.map { PdfPageLayout.buildWords(it) }
    }
}
