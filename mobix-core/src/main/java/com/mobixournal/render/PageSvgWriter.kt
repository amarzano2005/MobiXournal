package com.mobixournal.render

import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import java.util.Base64

/**
 * Serialises a single [Page] to an **SVG** document — real vector output for the "Export page as SVG"
 * action, and the vector counterpart of the app's raster page thumbnail.
 *
 * Everything the page holds is re-emitted as vector geometry: the sheet fill and its ruling —
 * including an isometric page's triangular mesh ([BackgroundGrid.isometric]) — as
 * `<rect>`/`<line>`/`<circle>`, strokes as `<polyline>` (round caps and joins, the stroke's own colour and
 * average width, its alpha as `stroke-opacity`) — a stroke carrying a `fill` alpha also gets the `<polygon>`
 * that fill floods under the outline, so a shaded area or a filled figure is not lost on the way out —
 * text as `<text>`, and images/LaTeX as `<image>` with
 * the element's own encoded bytes inline as a `data:` URL. Elements we don't model ([Element.RawElement])
 * are skipped — SVG has no faithful translation for a shape we never interpreted.
 *
 * The one thing the model cannot draw here is the **picture a page sits on**: a page written over an
 * annotated PDF, or one backed by a photograph, is pixels, and SVG has no way to name them. So the caller
 * that *has* those pixels passes them in ([write] with a backdrop) and they are emitted as the page's
 * picture under the ink, the way the canvas paints the picture between the paper and the strokes. The
 * tablet, which writes one page from a live render, passes `null` — and with nothing passed the output
 * is byte for byte what it always was, which is the check that keeps the two shells from drifting.
 *
 * Kept Android-free so it is unit-testable on the JVM: it reads only the document model and the pure
 * [BackgroundGrid] geometry.
 */
object PageSvgWriter {

    /** The page on its own: its sheet, ruling and ink. What the tablet's export and both shells' callers ask for. */
    fun write(page: Page): String = write(page, null)

    /**
     * The same document, with the pixels of the picture the page sits on (an annotated PDF page, a
     * bitmap background) when [backdrop] carries them.
     *
     * [backdrop] is already encoded — PNG, or JPEG, both self-describing through [mimeOf] — because
     * deciding *how* to rasterise a PDF page is the shell's business, not this writer's. `null` means
     * "there is nothing behind the ink", and the emitted document is the one [write] has always made.
     */
    fun write(page: Page, backdrop: ByteArray?): String {
        val w = page.width
        val h = page.height
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" ")
            .append("width=\"").append(num(w)).append("\" height=\"").append(num(h))
            .append("\" viewBox=\"0 0 ").append(num(w)).append(' ').append(num(h)).append("\">\n")

        val solid = page.background as? Background.Solid
        val bg = solid?.color ?: WHITE
        sb.append("  <rect x=\"0\" y=\"0\" width=\"").append(num(w)).append("\" height=\"").append(num(h))
            .append("\" fill=\"").append(hex(bg)).append("\"/>\n")

        // The picture comes after the sheet and before everything else: on screen it lies between the
        // paper and the ink, so a highlighter multiplies into it and no stroke is painted over.
        if (backdrop != null && backdrop.isNotEmpty()) emitImage(sb, 0.0, 0.0, w, h, backdrop)

        ruling(sb, page, solid)

        for (layer in page.layers) {
            for (element in layer.elements) emit(sb, element)
        }

        sb.append("</svg>\n")
        return sb.toString()
    }

    /**
     * The background ruling (lined / ruled / graph / dotted) as SVG geometry, matching the canvas's
     * own renderer — the page's own `<background config=…>` spacing, margin and line widths
     * included, so an exported sheet rules exactly like the one on screen.
     */
    private fun ruling(sb: StringBuilder, page: Page, solid: Background.Solid?) {
        val style = solid?.style ?: return
        val ruling = BackgroundRuling.parse(solid?.config)
        val widthPt = BackgroundRulings.lineWidthPt(ruling)
        val boldInterval = BackgroundRulings.boldInterval(ruling)
        val boldWidthPt = BackgroundRulings.boldWidthPt(ruling, widthPt)
        fun widthOf(offsetPt: Double, spacing: Double): Double {
            val index = if (spacing > 0.0) Math.round(offsetPt / spacing).toInt() else 0
            return if (BackgroundRulings.isBold(index, boldInterval)) boldWidthPt else widthPt
        }
        when (style) {
            "lined", "ruled" -> {
                val colour = opaque(BackgroundGrid.LINED_RGB)
                val spacing = BackgroundRulings.spacingPt(style, ruling)
                for (y in BackgroundGrid.lines(page.height, spacing)) {
                    line(sb, 0.0, y, page.width, y, colour, widthOf(y, spacing))
                }
                if (style == "ruled") {
                    val marginPt = BackgroundRulings.marginPt(ruling) ?: BackgroundGrid.MARGIN_PT
                    line(
                        sb, marginPt, 0.0, marginPt, page.height, opaque(BackgroundGrid.MARGIN_RGB),
                        BackgroundRulings.lineWidthPt(ruling, 1.5),
                    )
                }
            }
            "graph" -> {
                val colour = opaque(BackgroundGrid.GRAPH_RGB)
                val spacing = BackgroundRulings.spacingPt("graph", ruling)
                val m = BackgroundRulings.marginPt(ruling) ?: 0.0
                val x1 = (page.width - m).coerceAtLeast(m)
                val y1 = (page.height - m).coerceAtLeast(m)
                for (y in BackgroundGrid.lines(y1 - m, spacing)) {
                    val abs = m + y
                    line(sb, m, abs, x1, abs, colour, widthOf(abs, spacing))
                }
                for (x in BackgroundGrid.lines(x1 - m, spacing)) {
                    val abs = m + x
                    line(sb, abs, m, abs, y1, colour, widthOf(abs, spacing))
                }
            }
            "isograph", "isodotted" -> {
                val colour = opaque(BackgroundGrid.GRAPH_RGB)
                val size = BackgroundRulings.spacingPt(style, ruling)
                val width = BackgroundRulings.lineWidthPt(ruling)
                for (seg in BackgroundGrid.isometric(page.width, page.height, size)) {
                    line(sb, seg[0], seg[1], seg[2], seg[3], colour, width)
                }
            }
            "dotted" -> {
                val colour = opaque(BackgroundGrid.DOT_RGB)
                val spacing = BackgroundRulings.spacingPt("dotted", ruling)
                val m = BackgroundRulings.marginPt(ruling) ?: 0.0
                val x1 = (page.width - m).coerceAtLeast(m)
                val y1 = (page.height - m).coerceAtLeast(m)
                val r = 1.0
                for (y in BackgroundGrid.lines(y1 - m, spacing)) {
                    for (x in BackgroundGrid.lines(x1 - m, spacing)) {
                        dot(sb, m + x, m + y, r, colour)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun dot(sb: StringBuilder, cx: Double, cy: Double, r: Double, colour: Int) {
        sb.append("  <circle cx=\"").append(num(cx)).append("\" cy=\"").append(num(cy))
            .append("\" r=\"").append(num(r)).append("\" fill=\"").append(hex(colour)).append("\"/>\n")
    }

    private fun line(sb: StringBuilder, x1: Double, y1: Double, x2: Double, y2: Double, colour: Int, width: Double) {
        sb.append("  <line x1=\"").append(num(x1)).append("\" y1=\"").append(num(y1))
            .append("\" x2=\"").append(num(x2)).append("\" y2=\"").append(num(y2))
            .append("\" stroke=\"").append(hex(colour)).append("\" stroke-width=\"").append(num(width))
            .append("\" opacity=\"").append(num(alphaOf(colour) / 255.0)).append("\"/>\n")
    }

    private fun emit(sb: StringBuilder, element: Element) {
        when (element) {
            is Stroke -> emitStroke(sb, element)
            is TextElement -> emitText(sb, element)
            is ImageElement -> emitImage(sb, element.left, element.top, element.right - element.left, element.bottom - element.top, element.data)
            is TexImageElement -> {
                val bytes = element.data
                if (bytes != null) {
                    emitImage(sb, element.left, element.top, element.right - element.left, element.bottom - element.top, bytes)
                } else {
                    emitFormula(
                        sb, element.latex,
                        MathSourceParser.flavorOf(element.extraAttrs[MathBlockInk.FLAVOR_ATTR]),
                        element.left, element.top, element.right - element.left, element.bottom - element.top,
                        element.color,
                        MathBlockInk.alignOf(element.extraAttrs[MathBlockInk.ALIGN_ATTR]),
                        MathBlockInk.fontSizeOf(element.extraAttrs[MathBlockInk.FONT_SIZE_ATTR]),
                        MathBlockInk.bgColorOf(element.extraAttrs[MathBlockInk.BG_COLOR_ATTR]),
                    )
                }
            }
            is MathBlockElement -> emitFormula(
                sb, element.source, element.flavor,
                element.left, element.top, element.right - element.left, element.bottom - element.top,
                element.color, element.align, element.fontSizePt, element.backgroundColor,
            )
            // A living entity is a recipe: it is drawn as its compiled ink (LivingInk), the same ink the
            // canvas paints and the .xopp and PDF exports write, so an SVG of a page with a table in it
            // has the table in it.
            is TableElement, is PlotElement, is ParametricShapeElement, is CircuitElement,
            is SplineElement -> LivingInk.of(element).elements.forEach { emit(sb, it) }
            else -> Unit
        }
    }

    private fun emitFormula(
        sb: StringBuilder,
        source: String,
        flavor: com.mobixournal.format.model.MathFlavor,
        left: Double,
        top: Double,
        width: Double,
        height: Double,
        colour: Int,
        align: com.mobixournal.format.model.MathAlign = com.mobixournal.format.model.MathAlign.CENTER,
        fontSizePt: Double? = null,
        backgroundColor: Int? = null,
    ) {
        if (source.isBlank() || width <= 0.0 || height <= 0.0) return
        backgroundColor?.let { bg ->
            val alpha = alphaOf(bg)
            if (alpha > 0) {
                sb.append("  <rect x=\"").append(num(left)).append("\" y=\"").append(num(top))
                    .append("\" width=\"").append(num(width)).append("\" height=\"").append(num(height))
                    .append("\" rx=\"4\" fill=\"").append(hex(bg)).append("\"")
                if (alpha < 255) sb.append(" fill-opacity=\"").append(num(alpha / 255.0)).append("\"")
                sb.append("/>\n")
            }
        }
        val layout = LatexLayout.layout(MathSourceParser.parse(source, flavor), height, width, fontSizePt)
        val originX = left + LatexLayout.alignedOffsetX(width, layout.widthPt, align)
        for (glyph in layout.glyphs) {
            if (glyph.text.isBlank()) continue
            val family = when {
                glyph.mathFont -> "STIX Two Math, Cambria Math, Liberation Serif, serif"
                glyph.mono -> "monospace"
                glyph.sans -> "sans-serif"
                else -> "Liberation Serif, serif"
            }
            sb.append("  <text x=\"").append(num(originX + glyph.x))
                .append("\" y=\"").append(num(top + glyph.y))
                .append("\" font-family=\"").append(family)
                .append("\" font-size=\"").append(num(glyph.size)).append('"')
            if (glyph.italic) sb.append(" font-style=\"italic\"")
            if (glyph.bold) sb.append(" font-weight=\"bold\"")
            sb.append(" fill=\"").append(hex(glyph.colorArgb ?: colour)).append("\">")
                .append(escapeText(glyph.text)).append("</text>\n")
        }
        for (rule in layout.rules) {
            sb.append("  <line x1=\"").append(num(originX + rule.x1)).append("\" y1=\"").append(num(top + rule.y1))
                .append("\" x2=\"").append(num(originX + rule.x2)).append("\" y2=\"").append(num(top + rule.y2))
                .append("\" stroke=\"").append(hex(rule.colorArgb ?: colour)).append("\" stroke-width=\"").append(num(rule.widthPt))
                .append("\" stroke-linecap=\"round\"/>\n")
        }
        for (pathSpec in layout.paths) {
            if (pathSpec.points.size < 2) continue
            val pts = pathSpec.points.joinToString(" ") { "${num(originX + it.x)},${num(top + it.y)}" }
            sb.append("  <polyline fill=\"none\" stroke=\"").append(hex(pathSpec.colorArgb ?: colour))
                .append("\" stroke-width=\"").append(num(pathSpec.widthPt))
                .append("\" stroke-linecap=\"round\" stroke-linejoin=\"round\" points=\"")
                .append(pts).append("\"/>\n")
        }
    }

    private fun emitStroke(sb: StringBuilder, stroke: Stroke) {
        if (stroke.points.size < 2) return
        val width = stroke.points.sumOf { it.width } / stroke.points.size
        // The desktop's `fill` alpha floods the inside of a closed stroke. SVG has no fill on a polyline,
        // so a filled stroke is two shapes: the polygon the fill floods (under), and the outline (over) —
        // the same order the canvas and the PDF export paint them in.
        stroke.fill?.takeIf { it > 0 }?.let { fill ->
            sb.append("  <polygon fill=\"").append(hex(stroke.color))
                .append("\" fill-opacity=\"").append(num(fill / 255.0))
                .append("\" stroke=\"none\" points=\"").append(pointsOf(stroke)).append("\"/>\n")
        }
        sb.append("  <polyline fill=\"none\" stroke=\"").append(hex(stroke.color))
            .append("\" stroke-width=\"").append(num(width))
            .append("\" stroke-linecap=\"round\" stroke-linejoin=\"round\"")
        val alpha = alphaOf(stroke.color)
        if (alpha < 255) sb.append(" stroke-opacity=\"").append(num(alpha / 255.0)).append("\"")
        sb.append(" points=\"").append(pointsOf(stroke)).append("\"/>\n")
    }

    /** The stroke's vertices as an SVG `points` list. */
    private fun pointsOf(stroke: Stroke): String = buildString {
        stroke.points.forEachIndexed { i, pt ->
            if (i > 0) append(' ')
            append(num(pt.x)).append(',').append(num(pt.y))
        }
    }

    private fun emitText(sb: StringBuilder, text: TextElement) {
        if (!text.isRichOrWrapped) {
            // SVG's y is the text baseline; the model's is the box top, so add one ascent (~size).
            val baseline = text.y + text.size
            sb.append("  <text x=\"").append(num(text.x)).append("\" y=\"").append(num(baseline))
                .append("\" font-family=\"").append(escapeAttr(text.font))
                .append("\" font-size=\"").append(num(text.size))
                .append("\" fill=\"").append(hex(text.color)).append("\">")
                .append(escapeText(text.content)).append("</text>\n")
            return
        }
        emitRichText(sb, text)
    }

    /**
     * Renders a wrapped or rich [TextElement] through [RichTextLayout] in painter's order matching
     * `PdfRichTextOps`: highlight `<rect>`s underneath, list marker and styled `<text>` runs on top,
     * then underline/strikethrough `<line>`s.
     */
    private fun emitRichText(sb: StringBuilder, text: TextElement) {
        val measurer = RichTextLayout.DEFAULT_MEASURER
        val layout = RichTextLayout.layout(text, measurer)
        val baseFd = FontDescription.parse(text.font)
        for (line in layout.lines) {
            val baselineY = text.y + line.baselineYOffsetPt
            emitRichHighlights(sb, text, line, baselineY, measurer)
            emitRichRuns(sb, text, line, baselineY, baseFd)
            emitRichDecorations(sb, text, line, baselineY)
        }
    }

    private fun emitRichHighlights(
        sb: StringBuilder,
        text: TextElement,
        line: RichTextVisualLine,
        baselineY: Double,
        measurer: RichTextMeasurer,
    ) {
        for (seg in line.segments) {
            val hlColor = seg.highlightColor ?: continue
            if (seg.widthPt <= 0.0 || seg.text.isEmpty()) continue
            val segX = text.x + line.lineXOffsetPt + seg.xOffsetPt
            val hlTop = baselineY - measurer.ascentPt(seg.font, seg.bold, seg.italic, seg.size)
            val hlH = measurer.naturalLineHeightPt(seg.font, seg.bold, seg.italic, seg.size)
            sb.append("  <rect x=\"").append(num(segX)).append("\" y=\"").append(num(hlTop))
                .append("\" width=\"").append(num(seg.widthPt)).append("\" height=\"").append(num(hlH))
                .append("\" fill=\"").append(hex(hlColor)).append("\"")
            val alpha = alphaOf(hlColor)
            if (alpha < 255) sb.append(" fill-opacity=\"").append(num(alpha / 255.0)).append("\"")
            sb.append("/>\n")
        }
    }

    private fun emitRichRuns(
        sb: StringBuilder,
        text: TextElement,
        line: RichTextVisualLine,
        baselineY: Double,
        baseFd: FontDescription,
    ) {
        line.prefix?.let { prefix ->
            val prefixX = text.x + line.lineXOffsetPt - line.prefixWidthPt
            svgTextRun(sb, prefixX, baselineY, baseFd.family, text.size, baseFd.bold, baseFd.italic, text.color, prefix)
        }
        for (seg in line.segments) {
            if (seg.text.isBlank()) continue
            val segX = text.x + line.lineXOffsetPt + seg.xOffsetPt
            val segFd = FontDescription.parse(seg.font)
            svgTextRun(sb, segX, baselineY, segFd.family, seg.size, seg.bold, seg.italic, seg.color, seg.text)
        }
    }

    private fun svgTextRun(
        sb: StringBuilder,
        x: Double,
        baselineY: Double,
        family: String,
        size: Double,
        bold: Boolean,
        italic: Boolean,
        color: Int,
        content: String,
    ) {
        sb.append("  <text x=\"").append(num(x)).append("\" y=\"").append(num(baselineY))
            .append("\" font-family=\"").append(escapeAttr(family))
            .append("\" font-size=\"").append(num(size)).append("\"")
        if (bold) sb.append(" font-weight=\"bold\"")
        if (italic) sb.append(" font-style=\"italic\"")
        sb.append(" fill=\"").append(hex(color)).append("\"")
        val alpha = alphaOf(color)
        if (alpha < 255) sb.append(" fill-opacity=\"").append(num(alpha / 255.0)).append("\"")
        if (content.isNotEmpty() && (content.first().isWhitespace() || content.last().isWhitespace())) {
            sb.append(" xml:space=\"preserve\"")
        }
        sb.append(">").append(escapeText(content)).append("</text>\n")
    }

    private fun emitRichDecorations(
        sb: StringBuilder,
        text: TextElement,
        line: RichTextVisualLine,
        baselineY: Double,
    ) {
        for (seg in line.segments) {
            if (seg.widthPt <= 0.0 || seg.text.isEmpty()) continue
            val segX = text.x + line.lineXOffsetPt + seg.xOffsetPt
            val ruleW = maxOf(0.5, seg.size * 0.06)
            if (seg.underline) {
                richRule(sb, segX, segX + seg.widthPt, baselineY + seg.size * 0.12, seg.color, ruleW)
            }
            if (seg.strikethrough) {
                richRule(sb, segX, segX + seg.widthPt, baselineY - seg.size * 0.28, seg.color, ruleW)
            }
        }
    }

    private fun richRule(sb: StringBuilder, x1: Double, x2: Double, y: Double, colour: Int, width: Double) {
        sb.append("  <line x1=\"").append(num(x1)).append("\" y1=\"").append(num(y))
            .append("\" x2=\"").append(num(x2)).append("\" y2=\"").append(num(y))
            .append("\" stroke=\"").append(hex(colour)).append("\" stroke-width=\"").append(num(width))
            .append("\"")
        val alpha = alphaOf(colour)
        if (alpha < 255) sb.append(" stroke-opacity=\"").append(num(alpha / 255.0)).append("\"")
        sb.append("/>\n")
    }

    private fun emitImage(sb: StringBuilder, x: Double, y: Double, w: Double, h: Double, data: ByteArray) {
        if (data.isEmpty()) return
        val mime = mimeOf(data)
        val b64 = Base64.getEncoder().encodeToString(data)
        sb.append("  <image x=\"").append(num(x)).append("\" y=\"").append(num(y))
            .append("\" width=\"").append(num(w)).append("\" height=\"").append(num(h))
            .append("\" xlink:href=\"data:").append(mime).append(";base64,").append(b64).append("\"/>\n")
    }

    /** PNG, JPEG, GIF or WebP from the byte signature; unknown bytes default to PNG. */
    private fun mimeOf(data: ByteArray): String = ImageNormalization.mimeOf(data)

    private fun opaque(rgb: Int): Int = 0xFF000000.toInt() or rgb

    private fun alphaOf(argb: Int): Int = (argb ushr 24) and 0xFF

    private fun hex(argb: Int): String = String.format("#%06X", argb and 0xFFFFFF)

    private fun num(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "0"
        val r = Math.round(v * 100.0) / 100.0
        return if (r == Math.floor(r) && Math.abs(r) < 1e15) r.toLong().toString() else r.toString()
    }

    private fun escapeText(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun escapeAttr(s: String): String =
        escapeText(s).replace("\"", "&quot;")

    private const val WHITE = 0xFFFFFFFF.toInt()
}
