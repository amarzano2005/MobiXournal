package com.mobixournal.format

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.RawElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.xml.XmlWriter

/** Serialises a [Document] back to `.xopp` XML, mirroring desktop Xournal++'s element order. */
class XoppWriter(out: Appendable) {

    private val w = XmlWriter(out)

    fun write(doc: Document) {
        w.prolog()
        w.start("xournal").attr("creator", doc.creator).attr("fileversion", doc.fileVersion)
        w.newline()
        w.start("title").text(doc.title ?: DEFAULT_TITLE).end().newline()
        doc.preview?.let { w.start("preview").rawText(it).end().newline() }
        for (page in doc.pages) writePage(page)
        // The `.mobix` bridge block, last and as a comment: it cannot disturb the element order the
        // desktop expects inside a page or a layer, and a reader that drops comments (Xournal++ on its
        // own save) simply loses the block, which is the case the import rule is written for.
        doc.bridge?.let { w.comment(Xopp.BRIDGE_COMMENT, it).newline() }
        w.end() // xournal
        w.newline()
    }

    private fun writePage(page: Page) {
        w.start("page")
        writeExtras(page.extraAttrs)
        w.attr("width", num(page.width)).attr("height", num(page.height)).newline()
        writeBackground(page.background)
        w.newline()
        for (layer in page.layers) writeLayer(layer)
        w.end() // page
        w.newline()
    }

    private fun writeBackground(bg: Background) {
        w.start("background")
        writeExtras(bg.extraAttrs)
        when (bg) {
            is Background.Solid -> {
                w.attr("type", "solid").attr("color", XoppColor.format(bg.color))
                    .attr("style", bg.style)
                bg.config?.let { w.attr("config", it) }
            }
            is Background.Pixmap ->
                w.attr("type", "pixmap").attr("domain", bg.domain).attr("filename", bg.filename)
            is Background.Pdf -> {
                w.attr("type", "pdf")
                bg.domain?.let { w.attr("domain", it) }
                bg.filename?.let { w.attr("filename", it) }
                // On-disk `pageno` is 1-based (desktop Xournal++ convention); we keep it 0-based
                // internally to index Android's PdfRenderer directly. See XoppReader for the inverse.
                w.attr("pageno", (bg.pageNo + 1).toString())
            }
        }
        w.end()
    }

    private fun writeLayer(layer: Layer) {
        w.start("layer")
        writeExtras(layer.extraAttrs)
        layer.name?.let { w.attr("name", it) }
        w.newline()
        for (el in layer.elements) when (el) {
            is Stroke -> writeStroke(el)
            is TextElement -> writeText(el)
            is ImageElement -> writeImage(el)
            is TexImageElement -> writeTexImage(el)
            // Only markup that *came from* `.xopp` goes back into XML. An element preserved from a
            // `.mobix` carries JSON in its body, and writing that as an XML element would put JSON
            // inside a `.xopp` — a file desktop Xournal++ cannot read at all.
            is RawElement -> if (el.syntax == RawElement.Syntax.XML) writeRaw(el)
            // A living entity (table, plot, parametric shape, circuit) has no `.xopp` spelling: it is
            // compiled into real strokes and text by the synthesis export (`docs/mobix-format.md`).
            // Until that exists it is skipped rather than written as a tag that means nothing here —
            // losing it from the export is visible, silently exporting nonsense is not.
            is TableElement, is PlotElement, is ParametricShapeElement, is CircuitElement,
            is MathBlockElement, is SplineElement -> Unit
        }
        w.end() // layer
        w.newline()
    }

    private fun writeStroke(s: Stroke) {
        w.start("stroke").attr("tool", s.tool.xml)
        for ((k, v) in s.extraAttrs) w.attr(k, v)
        w.attr("color", XoppColor.format(s.color))
        if (s.uniformWidth || s.points.isEmpty()) {
            w.attrRaw("width") { out -> XoppNumbers.appendFixed8(out, s.points.firstOrNull()?.width ?: 1.0) }
        } else {
            w.attrRaw("width") { out ->
                val pts = s.points
                for (i in pts.indices) {
                    if (i > 0) out.append(' ')
                    XoppNumbers.appendFixed8(out, pts[i].width)
                }
            }
        }
        s.fill?.let { w.attr("fill", it.toString()) }
        if (s.lineStyle != LineStyle.PLAIN) w.attr("style", s.lineStyle.xml)
        s.capStyle?.let { w.attr("capStyle", it) }
        w.rawText { out ->
            val pts = s.points
            for (i in pts.indices) {
                if (i > 0) out.append(' ')
                val p = pts[i]
                XoppNumbers.appendFixed8(out, p.x)
                out.append(' ')
                XoppNumbers.appendFixed8(out, p.y)
            }
        }.end().newline()
    }

    private fun writeText(t: TextElement) {
        w.start("text")
        writeExtras(t.extraAttrs)
        w.attr("font", t.font).attr("size", num(t.size))
            .attr("x", num(t.x)).attr("y", num(t.y)).attr("color", XoppColor.format(t.color))
            .text(t.content).end().newline()
    }

    private fun writeImage(img: ImageElement) {
        w.start("image")
        writeExtras(img.extraAttrs)
        w.attr("left", num(img.left)).attr("top", num(img.top))
            .attr("right", num(img.right)).attr("bottom", num(img.bottom))
            .rawText { XoppNumbers.writeBase64(it, img.data) }.end().newline()
    }

    private fun writeTexImage(t: TexImageElement) {
        w.start("teximage")
        writeExtras(t.extraAttrs)
        // Older files carry the LaTeX source in the body instead of a `text` attribute; re-emit
        // whichever shape the file was authored in rather than converting it (see TexImageElement).
        if (t.latexInAttribute) w.attr("text", t.latex)
        w.attr("color", XoppColor.format(t.color))
            .attr("left", num(t.left)).attr("top", num(t.top))
            .attr("right", num(t.right)).attr("bottom", num(t.bottom))
        // The body carries the rendered PNG when we have one. Otherwise it carries the LaTeX source
        // only in the old body-form: writing the source into the body of an attribute-form element
        // would make the next read decode it as base64 and hand back garbage.
        val png = t.data
        when {
            png != null -> w.rawText { XoppNumbers.writeBase64(it, png) }
            !t.latexInAttribute -> w.text(t.latex)
        }
        w.end().newline()
    }

    /**
     * Re-emit an element we don't model exactly as it was read (see [RawElement]).
     *
     * An element whose body is **JSON** came from a `.mobix` document and has no `.xopp` spelling: it
     * is a living entity (a table, a plot) that exists only in the native format. Writing it here
     * would emit `<table>{…}</table>`, which is not a Xournal++ element at all, so it is skipped — the
     * export bridge is what turns one into ink (`docs/mobix-format.md`), and until it can, a `.xopp`
     * export of a document holding living entities is explicitly incomplete rather than corrupt.
     */
    private fun writeRaw(el: RawElement) {
        if (el.syntax == RawElement.Syntax.JSON) return
        w.start(el.name)
        writeExtras(el.attrs)
        if (el.body.isNotEmpty()) w.rawText(el.body)
        w.end().newline()
    }

    /** Attributes we don't interpret, written first so they keep their place in the element. */
    private fun writeExtras(extras: Map<String, String>) {
        for ((k, v) in extras) w.attr(k, v)
    }

    companion object {
        /** The banner desktop Xournal++ writes; used when the document carries no title of its own. */
        const val DEFAULT_TITLE = "Xournal++ document - see https://xournalpp.github.io/"

        /** Fixed 8-decimal form, matching desktop Xournal++'s writer; locale-independent. */
        private fun num(v: Double): String = StringBuilder(24).also { XoppNumbers.appendFixed8(it, v) }.toString()
    }
}
