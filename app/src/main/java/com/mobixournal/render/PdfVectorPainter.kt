package com.mobixournal.render

import android.graphics.BitmapFactory
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.Page
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState

/**
 * Draws a [Page]'s annotation layers onto a PDFBox [PDPageContentStream] as **vector** content, so
 * they overlay the preserved PDF page (or a fresh sheet) without rasterising.
 *
 * The geometry is not here: [PdfPagePlan] compiles the page into ops in `mobix-core`, and this class
 * only **replays** them through the Android port of PDFBox — one arm per op, no page walking, no
 * arithmetic. That split is what lets the desktop emit the very same page through `org.apache.pdfbox`,
 * instead of keeping a second painter with its own opinion of a pressure taper or a highlighter band.
 *
 * What stays shell-side is what only this platform can do: mapping a [PdfFontFace] to a base-14
 * `PDType1Font`, resolving bundled/named TTFs, decoding an image's bytes with `BitmapFactory`, and the
 * graphics-state calls. An op that throws is skipped rather than aborting the export, as before.
 */
class PdfVectorPainter {

    fun paint(doc: PDDocument, cs: PDPageContentStream, page: Page, t: PdfPageTransform) =
        paint(doc, cs, PdfPagePlan.of(page, t, textMeasurer(doc)))

    /**
     * Replay [ops] — a page's ink, the paper under it, or a paper-then-ink pair, in the order given.
     *
     * The op list is public so a caller can write the sheet ([PdfPagePlan.paper]) with this same replay
     * instead of owning a second painter: the window does exactly that with the ops and the desktop's own
     * emitter, so a ruling line is one rule on both shells.
     */
    fun paint(doc: PDDocument, cs: PDPageContentStream, ops: List<PdfOp>) {
        for (op in ops) {
            runCatching {
                when (op) {
                    is PdfFill -> fill(cs, op)
                    is PdfPath -> path(cs, op)
                    is PdfText -> text(doc, cs, op)
                    is PdfImage -> image(doc, cs, op)
                }
            }
        }
    }

    /** Flood a closed outline: non-stroking colour at the fill's alpha, under the stroke that follows. */
    private fun fill(cs: PDPageContentStream, op: PdfFill) {
        if (op.points.isEmpty()) return
        cs.saveGraphicsState()
        try {
            cs.setGraphicsStateParameters(alphaState(op.alpha, op.multiply))
            cs.setNonStrokingArgb(op.colour)
            polyline(cs, op.points, close = true)
            cs.fill()
        } finally {
            cs.restoreGraphicsState()
        }
    }

    private fun path(cs: PDPageContentStream, op: PdfPath) {
        if (op.points.isEmpty()) return
        cs.saveGraphicsState()
        try {
            cs.setGraphicsStateParameters(alphaState(op.alpha, op.multiply))
            cs.setStrokingArgb(op.colour)
            cs.setLineCapStyle(when (op.capStyle) { "butt" -> 0; "square" -> 2; else -> 1 })
            cs.setLineJoinStyle(1) // round
            op.dash?.let { cs.setLineDashPattern(it.toFloatArray(), 0f) }
            if (op.widths.isEmpty()) {
                // One path, one stroke: a translucent band must not bead where it crosses itself.
                cs.setLineWidth(op.width.toFloat())
                polyline(cs, op.points, op.close)
                cs.stroke()
            } else {
                // The pen: one stroke per segment, so the width can follow the pressure between vertices.
                val segments = minOf(op.widths.size, op.points.size - 1)
                for (i in 0 until segments) {
                    cs.setLineWidth(op.widths[i].toFloat())
                    cs.moveTo(op.points[i].x, op.points[i].y)
                    cs.lineTo(op.points[i + 1].x, op.points[i + 1].y)
                    cs.stroke()
                }
            }
        } finally {
            cs.restoreGraphicsState()
        }
    }

    /**
     * Typeset [op] in the face its plan chose: a base-14 family as-is, a **named** TrueType face, or a
     * **bundled** face embedded for this document and subsetted into it.
     */
    private fun text(doc: PDDocument, cs: PDPageContentStream, op: PdfText) {
        if (op.lines.isEmpty()) return
        val (face, sanitize) = resolveFont(doc, op.font, op.lines) ?: return
        cs.beginText()
        try {
            cs.setNonStrokingArgb(op.colour)
            cs.setFont(face, op.size.toFloat())
            cs.newLineAtOffset(op.x, op.y)
            for (i in op.lines.indices) {
                cs.showText(sanitize?.invoke(op.lines[i]) ?: op.lines[i])
                if (i < op.lines.lastIndex) cs.newLineAtOffset(0f, -op.lineHeight.toFloat())
            }
        } finally {
            cs.endText()
        }
    }

    private fun resolveFont(
        doc: PDDocument,
        ref: PdfFontRef,
        lines: List<String>,
    ): Pair<PDFont, ((String) -> String)?>? = when (ref) {
        is PdfFontRef.Base14 -> fontFor(ref.face) to null
        is PdfFontRef.Bundled -> {
            val embedded = exportFonts?.invoke(doc, ref.face) ?: return null
            embedded.font to embedded::sanitize
        }
        is PdfFontRef.Named -> {
            val named = exportNamedFonts?.invoke(doc, ref.family, ref.bold, ref.italic)
            if (named != null && lines.all { named.canEncode(it) }) {
                named.font to named::sanitize
            } else {
                resolveFont(doc, ref.fallback, lines)
            }
        }
    }

    private fun textMeasurer(doc: PDDocument): RichTextMeasurer = object : RichTextMeasurer {
        private fun fontForMetrics(
            fontName: String,
            bold: Boolean,
            italic: Boolean,
            sample: String,
        ): Pair<PDFont, ((String) -> String)?> {
            val fd = FontDescription.parse(fontName)
            val fallbackFace = PdfFontFace.of(fd.copy(bold = bold, italic = italic).compose())
            val ref = PdfFontRef.Named(
                family = fd.family,
                bold = bold,
                italic = italic,
                fallback = PdfFontRef.forRun(listOf(sample), fallbackFace),
            )
            return resolveFont(doc, ref, listOf(sample)) ?: (fontFor(fallbackFace) to null)
        }

        override fun widthPt(text: String, font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double {
            if (text.isEmpty()) return 0.0
            val (pdFont, sanitize) = fontForMetrics(font, bold, italic, text)
            val safe = sanitize?.invoke(text) ?: text
            return runCatching { pdFont.getStringWidth(safe) / 1000.0 * sizePt }
                .getOrElse { RichTextLayout.DEFAULT_MEASURER.widthPt(text, font, bold, italic, sizePt) }
        }

        override fun ascentPt(font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double {
            val (pdFont, _) = fontForMetrics(font, bold, italic, "Ag")
            val desc = pdFont.fontDescriptor
            if (pdFont is PDType0Font && desc != null) {
                return (desc.ascent / 1000.0).coerceIn(0.75, 1.15) * sizePt
            }
            return sizePt * PdfPagePlan.ASCENT_RATIO
        }

        override fun naturalLineHeightPt(font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double {
            val (pdFont, _) = fontForMetrics(font, bold, italic, "Ag")
            val desc = pdFont.fontDescriptor
            if (pdFont is PDType0Font && desc != null) {
                val metricsRatio = (desc.ascent - desc.descent + maxOf(0f, desc.leading)) / 1000.0
                val ratio = maxOf(metricsRatio, RichTextLayout.naturalLineHeightRatio(font))
                    .coerceIn(1.0, 1.5)
                return ratio * sizePt
            }
            return sizePt * RichTextLayout.naturalLineHeightRatio(font)
        }
    }

    private fun image(doc: PDDocument, cs: PDPageContentStream, op: PdfImage) {
        val bmp = BitmapFactory.decodeByteArray(op.data, 0, op.data.size) ?: return
        val xobj = try {
            LosslessFactory.createFromImage(doc, bmp)
        } finally {
            bmp.recycle()
        }
        cs.drawImage(xobj, op.left, op.bottom, op.width, op.height)
    }

    /** Build a polyline on [cs] from already-transformed points. Closes if [close] is true. */
    private fun polyline(cs: PDPageContentStream, points: List<PdfPoint>, close: Boolean) {
        cs.moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) cs.lineTo(points[i].x, points[i].y)
        if (close) cs.closePath()
    }

    private fun fontFor(face: PdfFontFace): PDFont = when (face.family) {
        PdfFamily.SERIF -> when {
            face.bold && face.italic -> PDType1Font.TIMES_BOLD_ITALIC
            face.bold -> PDType1Font.TIMES_BOLD
            face.italic -> PDType1Font.TIMES_ITALIC
            else -> PDType1Font.TIMES_ROMAN
        }
        PdfFamily.MONO -> when {
            face.bold && face.italic -> PDType1Font.COURIER_BOLD_OBLIQUE
            face.bold -> PDType1Font.COURIER_BOLD
            face.italic -> PDType1Font.COURIER_OBLIQUE
            else -> PDType1Font.COURIER
        }
        PdfFamily.SANS -> when {
            face.bold && face.italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            face.bold -> PDType1Font.HELVETICA_BOLD
            face.italic -> PDType1Font.HELVETICA_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
    }

    private companion object {
        fun alphaState(a: Float, multiply: Boolean = false) = PDExtendedGraphicsState().apply {
            strokingAlphaConstant = a
            nonStrokingAlphaConstant = a
            if (multiply) setBlendMode(BlendMode.MULTIPLY)
        }
    }
}
