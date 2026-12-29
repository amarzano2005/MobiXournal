package com.mobixournal.render

import com.mobixournal.format.model.MathAlign
import kotlin.math.max
import kotlin.math.min

/**
 * Lays a parsed formula out as **positioned glyphs, rules, and vector paths**, shared identically
 * by Android (`LatexRenderer`), Desktop (`TexPainter`), PDF (`PdfPagePlan`), and SVG (`PageSvgWriter`).
 *
 * Uses measured `STIX Two Math` horizontal advances and optical italic corrections from
 * [MathFontMetrics] for math runs, and [TextAdvance] for prose `\text{...}` runs.
 */
data class MathGlyph(
    val text: String,
    val x: Double,
    val y: Double,
    val size: Double,
    val italic: Boolean = false,
    val bold: Boolean = false,
    val mono: Boolean = false,
    val sans: Boolean = false,
    val mathFont: Boolean = true,
    val colorArgb: Int? = null,
)

/** A straight rule of a formula (a fraction bar, vinculum, bracket bar, matrix rule). */
data class MathRule(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val widthPt: Double,
    val colorArgb: Int? = null,
)

/** A 2D point in the formula's top-left layout frame (points, y down). */
data class MathPt(val x: Double, val y: Double)

/** A stroked open polyline (Bézier-sampled curves, radical hook, horizontal brace). */
data class MathPath(val points: List<MathPt>, val widthPt: Double, val colorArgb: Int? = null)

/** The whole formula's drawing: glyphs, rules, vector paths, and measured box. */
data class MathLayout(
    val glyphs: List<MathGlyph>,
    val rules: List<MathRule>,
    val widthPt: Double,
    val heightPt: Double,
    /** The first baseline, from the box's top. */
    val baselinePt: Double,
    val paths: List<MathPath> = emptyList(),
)

object LatexLayout {

    const val SCRIPT_RATIO = 0.72
    const val SUP_RAISE_RATIO = 0.45
    const val SUB_DROP_RATIO = 0.22
    const val FRACTION_RATIO = 0.82
    const val HEIGHT_FILL = 0.9

    /** Horizontal offset inside a box of [boxWidthPt] for [align]. */
    fun alignedOffsetX(boxWidthPt: Double, layoutWidthPt: Double, align: MathAlign): Double = when (align) {
        MathAlign.LEFT -> 0.0
        MathAlign.CENTER -> ((boxWidthPt - layoutWidthPt) / 2.0).coerceAtLeast(0.0)
        MathAlign.RIGHT -> (boxWidthPt - layoutWidthPt).coerceAtLeast(0.0)
    }

    /**
     * The layout of [node] fitted into a [boxHeightPt] × [maxWidthPt] box.
     * When [fixedFontSizePt] is non-null, layout starts at that explicit base size instead of
     * scaling to [boxHeightPt], shrinking only if the formula exceeds the box.
     */
    fun layout(
        node: LatexNode,
        boxHeightPt: Double,
        maxWidthPt: Double,
        fixedFontSizePt: Double? = null,
    ): MathLayout {
        var size = fixedFontSizePt?.coerceIn(2.0, 200.0) ?: (boxHeightPt * 0.6).coerceIn(2.0, 48.0)
        var box = Engine(size, MathFontStyle.AUTO, isTextRun = false, colorArgb = null).layout(node)
        repeat(2) {
            val fitWidth = if (maxWidthPt > 0 && box.width > 0) maxWidthPt / box.width else 1.0
            val fitHeight = if (boxHeightPt > 0 && box.height > 0) (boxHeightPt * HEIGHT_FILL) / box.height else 1.0
            val scale = min(1.0, min(fitWidth, fitHeight))
            if (scale >= 0.999) return@repeat
            size = (size * scale).coerceAtLeast(1.0)
            box = Engine(size, MathFontStyle.AUTO, isTextRun = false, colorArgb = null).layout(node)
        }
        val top = ((boxHeightPt - box.height) / 2.0).coerceAtLeast(0.0)
        return MathLayout(
            glyphs = box.glyphs.map { it.copy(y = it.y + top) },
            rules = box.rules.map { it.copy(y1 = it.y1 + top, y2 = it.y2 + top) },
            widthPt = box.width,
            heightPt = box.height,
            baselinePt = box.ascent + top,
            paths = box.paths.map { p -> p.copy(points = p.points.map { pt -> pt.copy(y = pt.y + top) }) },
        )
    }

    private data class Box(
        val width: Double,
        val ascent: Double,
        val descent: Double,
        val glyphs: List<MathGlyph>,
        val rules: List<MathRule>,
        val paths: List<MathPath> = emptyList(),
        val italicCorr: Double = 0.0,
    ) {
        val height: Double get() = ascent + descent
    }

    private fun shiftBox(
        src: Box,
        dx: Double,
        dy: Double,
        glyphs: MutableList<MathGlyph>,
        rules: MutableList<MathRule>,
        paths: MutableList<MathPath>,
    ) {
        src.glyphs.forEach { glyphs += it.copy(x = it.x + dx, y = it.y + dy) }
        src.rules.forEach { rules += it.copy(x1 = it.x1 + dx, x2 = it.x2 + dx, y1 = it.y1 + dy, y2 = it.y2 + dy) }
        src.paths.forEach { p -> p.points.map { MathPt(it.x + dx, it.y + dy) }.let { pts -> paths += p.copy(points = pts) } }
    }

    private class Engine(
        private val size: Double,
        private val style: MathFontStyle,
        private val isTextRun: Boolean,
        private val colorArgb: Int?,
    ) {
        fun layout(node: LatexNode): Box = when (node) {
            is Row -> row(node.children)
            is SymbolRun -> symbols(node.text)
            is Space -> Box(node.widthEm * size, 0.0, 0.0, emptyList(), emptyList())
            is Styled -> Engine(size, node.style, node.isTextRun, colorArgb).layout(node.body)
            is Colored -> Engine(size, style, isTextRun, node.colorArgb).layout(node.body)
            is Superscript -> scripted(layout(node.base), sup = layoutAt(node.sup, SCRIPT_RATIO), sub = null)
            is Subscript -> scripted(layout(node.base), sup = null, sub = layoutAt(node.sub, SCRIPT_RATIO))
            is SubSup -> scripted(layout(node.base), sup = layoutAt(node.sup, SCRIPT_RATIO), sub = layoutAt(node.sub, SCRIPT_RATIO))
            is Fraction -> fraction(layoutAt(node.num, FRACTION_RATIO), layoutAt(node.den, FRACTION_RATIO))
            is Sqrt -> sqrt(layout(node.radicand))
            is NthRoot -> nthRoot(layoutAt(node.degree, SCRIPT_RATIO * 0.85), layout(node.radicand))
            is Accent -> accent(layout(node.base), node.mark, node.below)
            is Delimited -> delimited(node.left, layout(node.body), node.right)
            is ScaledDelim -> scaledDelim(node.delim, node.scale)
            is Matrix -> matrix(node)
            is BigOp -> bigOp(node)
            is OverUnder -> overUnder(node)
            is Brace -> brace(node)
            is Cancel -> cancel(layout(node.body), node.style)
            is Boxed -> boxed(layout(node.body))
            is Phantom -> phantom(layout(node.body), node.keepWidth, node.keepHeight)
        }

        private fun layoutAt(node: LatexNode, ratio: Double): Box =
            Engine(size * ratio, style, isTextRun, colorArgb).layout(node)

        private fun row(nodes: List<LatexNode>): Box {
            if (nodes.isEmpty()) return empty()
            val children = nodes.map(::layout)
            val ascent = children.maxOf { it.ascent }
            val descent = children.maxOf { it.descent }
            var x = 0.0
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            var prevLast: Char? = null
            var prevPrevLast: Char? = null
            for (idx in children.indices) {
                val child = children[idx]
                val nextFirst = child.glyphs.firstOrNull()?.text?.firstOrNull()
                if (idx > 0 && style == MathFontStyle.AUTO && !isTextRun && nodes[idx] !is Space && nodes[idx - 1] !is Space) {
                    x += MathGeometry.gapAfterEm(prevLast, prevPrevLast, nextFirst) * size
                }
                shiftBox(child, x, ascent - child.ascent, glyphs, rules, paths)
                x += child.width
                val lastCh = child.glyphs.lastOrNull()?.text?.lastOrNull()
                if (lastCh != null) { prevPrevLast = prevLast; prevLast = lastCh }
            }
            return Box(x.coerceAtLeast(0.0), ascent, descent, glyphs, rules, paths, children.lastOrNull()?.italicCorr ?: 0.0)
        }

        private fun symbols(rawText: String): Box {
            if (rawText.isEmpty()) return empty()
            val useMathFont = !isTextRun
            val text = if (useMathFont) MathUnicodeStyles.map(rawText, style) else rawText
            val ascent = TextAdvance.ascentEm(rawText) * size
            val descent = TextAdvance.descentEm(rawText) * size
            val glyphs = ArrayList<MathGlyph>(text.length)
            var x = 0.0
            var lastIc = 0.0
            var idx = 0
            while (idx < text.length) {
                val cp = text.codePointAt(idx)
                val count = Character.charCount(cp)
                val token = text.substring(idx, idx + count)
                val flags = styleFlagsFor(useMathFont)
                glyphs += MathGlyph(
                    text = token, x = x, y = ascent, size = size,
                    italic = flags.italic, bold = flags.bold, mono = flags.mono, sans = flags.sans,
                    mathFont = useMathFont, colorArgb = colorArgb,
                )
                x += (if (useMathFont) MathFontMetrics.emOf(cp) else if (count == 1) TextAdvance.emOf(text[idx]) else 0.72) * size
                lastIc = if (useMathFont && MathUnicodeStyles.isItalicMathCodepoint(cp)) MathFontMetrics.italicCorrectionEm(cp) * size else 0.0
                idx += count
            }
            return Box(x, ascent, descent, glyphs, emptyList(), italicCorr = lastIc)
        }

        private fun styleFlagsFor(useMathFont: Boolean): StyleFlags {
            // STIX Two Math carries italic/bold/sans/mono inside Unicode codepoints; prose uses Liberation faces.
            if (useMathFont) return StyleFlags(italic = false, bold = false, mono = false, sans = false)
            return when (style) {
                MathFontStyle.ITALIC -> StyleFlags(italic = true, bold = false, mono = false, sans = false)
                MathFontStyle.BOLD -> StyleFlags(italic = false, bold = true, mono = false, sans = false)
                MathFontStyle.BOLD_ITALIC -> StyleFlags(italic = true, bold = true, mono = false, sans = false)
                MathFontStyle.SANS -> StyleFlags(italic = false, bold = false, mono = false, sans = true)
                MathFontStyle.MONO -> StyleFlags(italic = false, bold = false, mono = true, sans = false)
                else -> StyleFlags(italic = false, bold = false, mono = false, sans = false)
            }
        }

        /** Vertically stacks [sup] and [sub] at the same x (with italic correction on [sup]). */
        private fun scripted(base: Box, sup: Box?, sub: Box?): Box {
            val gap = size * 0.05
            val raise = size * SUP_RAISE_RATIO
            val drop = size * SUB_DROP_RATIO
            val ascent = max(base.ascent, sup?.let { raise + it.ascent } ?: 0.0)
            val descent = max(base.descent, sub?.let { drop + it.descent } ?: 0.0)
            val scriptX = base.width + gap
            val ic = base.italicCorr
            var maxScriptEnd = scriptX
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            shiftBox(base, 0.0, ascent - base.ascent, glyphs, rules, paths)
            sup?.let {
                val supX = scriptX + ic
                shiftBox(it, supX, ascent - raise - it.ascent, glyphs, rules, paths)
                maxScriptEnd = max(maxScriptEnd, supX + it.width)
            }
            sub?.let {
                shiftBox(it, scriptX, ascent + drop - it.ascent, glyphs, rules, paths)
                maxScriptEnd = max(maxScriptEnd, scriptX + it.width)
            }
            return Box(maxScriptEnd, ascent, descent, glyphs, rules, paths)
        }

        private fun fraction(num: Box, den: Box): Box {
            val pad = size * 0.12
            val gap = size * 0.14
            val width = max(num.width, den.width) + pad * 2
            val barY = num.height + gap
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            shiftBox(num, (width - num.width) / 2.0, 0.0, glyphs, rules, paths)
            shiftBox(den, (width - den.width) / 2.0, barY + gap, glyphs, rules, paths)
            rules += MathRule(pad * 0.5, barY, width - pad * 0.5, barY, max(0.5, size * 0.052), colorArgb)
            return Box(width, barY, den.height + gap, glyphs, rules, paths)
        }

        private fun sqrt(radicand: Box): Box {
            val ruleW = max(0.5, size * 0.052)
            val topPad = size * 0.14
            val radicalWidth = max(size * 0.62, min(size * 0.85, radicand.height * 0.42 + size * 0.35))
            val width = radicalWidth + radicand.width + size * 0.10
            val overlineY = ruleW * 0.5
            val ascent = topPad + max(size * 0.75, radicand.ascent)
            val dy = ascent - radicand.ascent
            val bottom = max(ascent, dy + radicand.height)
            val glyphs = ArrayList<MathGlyph>(radicand.glyphs.size)
            val rules = ArrayList<MathRule>(radicand.rules.size + 1)
            val paths = ArrayList<MathPath>(radicand.paths.size + 1)
            shiftBox(radicand, radicalWidth, dy, glyphs, rules, paths)
            rules += MathRule(radicalWidth, overlineY, width, overlineY, ruleW, colorArgb)
            paths += MathGeometry.radicalPath(radicalWidth, overlineY, bottom, ruleW).copy(colorArgb = colorArgb)
            return Box(width, ascent, (bottom - ascent).coerceAtLeast(0.0), glyphs, rules, paths)
        }

        private fun nthRoot(degree: Box, radicand: Box): Box {
            val base = sqrt(radicand)
            val offsetX = max(0.0, degree.width - size * 0.28)
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            val rawDegY = base.ascent - size * 0.42 - degree.height
            val extraTop = if (rawDegY < 0.0) -rawDegY else 0.0
            shiftBox(degree, 0.0, rawDegY + extraTop, glyphs, rules, paths)
            shiftBox(base, offsetX, extraTop, glyphs, rules, paths)
            return Box(offsetX + base.width, base.ascent + extraTop, base.descent, glyphs, rules, paths)
        }

        private fun accent(base: Box, mark: String, below: Boolean): Box {
            val ruleW = max(0.5, size * 0.05)
            val gap = size * 0.08
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            if (mark == "__overline__" || mark == "__underline__") {
                if (below) {
                    shiftBox(base, 0.0, 0.0, glyphs, rules, paths)
                    val y = base.height + gap
                    rules += MathRule(0.0, y, base.width, y, ruleW, colorArgb)
                    return Box(base.width, base.ascent, base.descent + gap + ruleW, glyphs, rules, paths)
                }
                val shift = gap + ruleW
                shiftBox(base, 0.0, shift, glyphs, rules, paths)
                rules += MathRule(0.0, ruleW * 0.5, base.width, ruleW * 0.5, ruleW, colorArgb)
                return Box(base.width, base.ascent + shift, base.descent, glyphs, rules, paths)
            }
            val markSize = size * if (mark == "→") 0.65 else 0.72
            val markW = mark.sumOf { TextAdvance.emOf(it) } * markSize
            val markH = markSize * 0.42
            val shift = markH + gap
            val width = max(base.width, markW)
            var mx = (width - markW) / 2.0
            for (ch in mark) {
                glyphs += MathGlyph(ch.toString(), mx, markH, markSize, mathFont = true, colorArgb = colorArgb)
                mx += TextAdvance.emOf(ch) * markSize
            }
            shiftBox(base, (width - base.width) / 2.0, shift, glyphs, rules, paths)
            return Box(width, base.ascent + shift, base.descent, glyphs, rules, paths)
        }

        private fun scaledDelim(delim: String, scale: Double): Box {
            if (delim.isEmpty()) return empty()
            val h = size * scale
            val w = delimiterWidth(delim, tall = true)
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            emitDelimiter(delim, 0.0, 0.0, h, w, max(0.5, size * 0.055), tall = true, glyphs, rules, paths)
            return Box(w, h * 0.68, h * 0.32, glyphs, rules, paths)
        }

        private fun delimited(left: String, body: Box, right: String): Box {
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            val ruleW = max(0.5, size * 0.055)
            val pad = size * 0.1
            val h = max(body.height, size)
            val tall = h > size * 1.32
            val leftW = delimiterWidth(left, tall)
            val rightW = delimiterWidth(right, tall)
            emitDelimiter(left, 0.0, 0.0, h, leftW, ruleW, tall, glyphs, rules, paths)
            val bodyX = leftW + if (leftW > 0.0) pad else 0.0
            shiftBox(body, bodyX, 0.0, glyphs, rules, paths)
            val rightX = bodyX + body.width + if (rightW > 0.0) pad else 0.0
            emitDelimiter(right, rightX, 0.0, h, rightW, ruleW, tall, glyphs, rules, paths)
            return Box(rightX + rightW, body.ascent, body.descent, glyphs, rules, paths)
        }

        private fun delimiterWidth(delim: String, tall: Boolean): Double = when {
            delim.isEmpty() -> 0.0
            !tall -> delim.sumOf { MathFontMetrics.emOf(it.code) } * size
            delim == "|" -> size * 0.18
            delim == "‖" -> size * 0.28
            else -> size * 0.36
        }

        private fun emitDelimiter(
            delim: String, x: Double, top: Double, height: Double, width: Double,
            ruleW: Double, tall: Boolean,
            glyphs: MutableList<MathGlyph>, rules: MutableList<MathRule>, paths: MutableList<MathPath>,
        ) {
            if (delim.isEmpty()) return
            if (!tall) {
                var cx = x
                val baseline = top + height * 0.78
                for (ch in delim) {
                    glyphs += MathGlyph(ch.toString(), cx, baseline, size, mathFont = true, colorArgb = colorArgb)
                    cx += MathFontMetrics.emOf(ch.code) * size
                }
                return
            }
            if (delim in TALL_DELIMS) {
                val rStart = rules.size; val pStart = paths.size
                MathGeometry.emitTallDelimiter(delim, x, top, height, width, ruleW, size, rules, paths)
                for (k in rStart until rules.size) rules[k] = rules[k].copy(colorArgb = colorArgb)
                for (k in pStart until paths.size) paths[k] = paths[k].copy(colorArgb = colorArgb)
            } else {
                glyphs += MathGlyph(delim, x, top + height * 0.78, size, mathFont = true, colorArgb = colorArgb)
            }
        }

        private fun matrix(node: Matrix): Box {
            if (node.rows.isEmpty()) return delimited(node.leftDelim, empty(), node.rightDelim)
            val cols = node.rows.maxOf { it.size }.coerceAtLeast(1)
            val cellRatio = if (node.rows.size > 1) 0.88 else 1.0
            val grid = node.rows.map { r -> r.map { layoutAt(it, cellRatio) } }
            val colW = DoubleArray(cols) { c -> grid.maxOf { r -> r.getOrNull(c)?.width ?: 0.0 } }
            val rowH = DoubleArray(grid.size) { r -> grid[r].maxOfOrNull { it.height } ?: size * 0.7 }
            val rowAsc = DoubleArray(grid.size) { r -> grid[r].maxOfOrNull { it.ascent } ?: size * 0.5 }
            val colGap = size * 0.55
            val rowGap = size * 0.25
            val totalW = colW.sum() + colGap * (cols - 1)
            val totalH = rowH.sum() + rowGap * (grid.size - 1)
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            val ruleW = max(0.5, size * 0.045)
            var y = 0.0
            for (r in grid.indices) {
                if (r in node.hRules) rules += MathRule(0.0, y - rowGap * 0.5, totalW, y - rowGap * 0.5, ruleW, colorArgb)
                var x = 0.0
                for (c in 0 until cols) {
                    val cell = grid[r].getOrNull(c)
                    if (cell != null) {
                        val align = node.colAligns.getOrNull(c)
                            ?: if (node.leftDelim == "{") MathAlign.LEFT else MathAlign.CENTER
                        val cx = x + alignedOffsetX(colW[c], cell.width, align)
                        shiftBox(cell, cx, y + (rowAsc[r] - cell.ascent), glyphs, rules, paths)
                    }
                    x += colW[c] + colGap
                }
                y += rowH[r] + rowGap
            }
            if (grid.size in node.hRules) rules += MathRule(0.0, totalH + rowGap * 0.25, totalW, totalH + rowGap * 0.25, ruleW, colorArgb)
            var vx = 0.0
            for (c in 0..cols) {
                if (c in node.vRules) {
                    val rx = if (c == 0) -colGap * 0.2 else if (c == cols) totalW + colGap * 0.2 else vx - colGap * 0.5
                    rules += MathRule(rx, 0.0, rx, totalH, ruleW, colorArgb)
                }
                if (c < cols) vx += colW[c] + colGap
            }
            return delimited(node.leftDelim, Box(totalW, totalH * 0.55, totalH * 0.45, glyphs, rules, paths), node.rightDelim)
        }

        private fun bigOp(node: BigOp): Box {
            val isIntegral = node.op in INTEGRAL_OPS
            val opScale = if (isIntegral) 1.45 else if (node.op in LARGE_OPS) 1.35 else 1.0
            val opBox = Engine(size * opScale, MathFontStyle.UPRIGHT, isTextRun = false, colorArgb = colorArgb).symbols(node.op)
            val supBox = node.sup?.let { layoutAt(it, SCRIPT_RATIO * 0.88) }
            val subBox = node.sub?.let { layoutAt(it, SCRIPT_RATIO * 0.88) }
            val stacked = when (node.limitsMode) {
                LimitsMode.STACKED -> true
                LimitsMode.SIDE -> false
                LimitsMode.AUTO -> !isIntegral
            }
            if (!stacked) return scripted(opBox, sup = supBox, sub = subBox)
            val gap = size * 0.08
            val width = max(opBox.width, max(supBox?.width ?: 0.0, subBox?.width ?: 0.0))
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            var y = 0.0
            supBox?.let { shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths); y += it.height + gap }
            shiftBox(opBox, (width - opBox.width) / 2.0, y, glyphs, rules, paths)
            val ascent = y + opBox.ascent
            y += opBox.height + gap
            subBox?.let { shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths); y += it.height }
            return Box(width, ascent, (y - ascent).coerceAtLeast(opBox.descent), glyphs, rules, paths)
        }

        private fun overUnder(node: OverUnder): Box {
            val base = layout(node.base)
            val overBox = node.over?.let { layoutAt(it, SCRIPT_RATIO * 0.9) }
            val underBox = node.under?.let { layoutAt(it, SCRIPT_RATIO * 0.9) }
            val gap = size * 0.08
            val width = max(base.width, max(overBox?.width ?: 0.0, underBox?.width ?: 0.0))
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            var y = 0.0
            overBox?.let { shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths); y += it.height + gap }
            shiftBox(base, (width - base.width) / 2.0, y, glyphs, rules, paths)
            val ascent = y + base.ascent
            y += base.height + gap
            underBox?.let { shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths); y += it.height }
            return Box(width, ascent, (y - ascent).coerceAtLeast(base.descent), glyphs, rules, paths)
        }

        private fun brace(node: Brace): Box {
            val body = layout(node.body)
            val label = node.label?.let { layoutAt(it, SCRIPT_RATIO * 0.9) }
            val braceH = size * 0.24
            val gap = size * 0.08
            val ruleW = max(0.5, size * 0.048)
            val width = max(body.width, label?.width ?: 0.0)
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            if (node.below) {
                shiftBox(body, (width - body.width) / 2.0, 0.0, glyphs, rules, paths)
                val braceY = body.height + gap
                paths += MathGeometry.horizontalBrace(width, braceY, braceH, pointDown = true, ruleW = ruleW).copy(colorArgb = colorArgb)
                var desc = body.descent + gap + braceH
                label?.let { shiftBox(it, (width - it.width) / 2.0, braceY + braceH + gap, glyphs, rules, paths); desc += gap + it.height }
                return Box(width, body.ascent, desc, glyphs, rules, paths)
            }
            var y = 0.0
            label?.let { shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths); y += it.height + gap }
            val braceY = y + braceH
            paths += MathGeometry.horizontalBrace(width, braceY, braceH, pointDown = false, ruleW = ruleW).copy(colorArgb = colorArgb)
            y = braceY + gap
            shiftBox(body, (width - body.width) / 2.0, y, glyphs, rules, paths)
            return Box(width, y + body.ascent, body.descent, glyphs, rules, paths)
        }

        private fun cancel(body: Box, style: CancelStyle): Box {
            val rules = ArrayList(body.rules)
            val pad = size * 0.06
            val w = max(0.5, size * 0.05)
            if (style == CancelStyle.UP || style == CancelStyle.CROSS) {
                rules += MathRule(-pad, body.height + pad, body.width + pad, -pad, w, colorArgb)
            }
            if (style == CancelStyle.DOWN || style == CancelStyle.CROSS) {
                rules += MathRule(-pad, -pad, body.width + pad, body.height + pad, w, colorArgb)
            }
            return Box(body.width, body.ascent, body.descent, body.glyphs, rules, body.paths)
        }

        private fun boxed(body: Box): Box {
            val pad = size * 0.16
            val ruleW = max(0.5, size * 0.05)
            val w = body.width + pad * 2
            val h = body.height + pad * 2
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            shiftBox(body, pad, pad, glyphs, rules, paths)
            rules += MathRule(0.0, 0.0, w, 0.0, ruleW, colorArgb)
            rules += MathRule(w, 0.0, w, h, ruleW, colorArgb)
            rules += MathRule(w, h, 0.0, h, ruleW, colorArgb)
            rules += MathRule(0.0, h, 0.0, 0.0, ruleW, colorArgb)
            return Box(w, body.ascent + pad, body.descent + pad, glyphs, rules, paths)
        }

        private fun phantom(body: Box, keepWidth: Boolean, keepHeight: Boolean): Box = Box(
            width = if (keepWidth) body.width else 0.0,
            ascent = if (keepHeight) body.ascent else 0.0,
            descent = if (keepHeight) body.descent else 0.0,
            glyphs = emptyList(), rules = emptyList(), paths = emptyList(),
        )

        private fun empty() = Box(0.0, 0.0, 0.0, emptyList(), emptyList())
    }

    private data class StyleFlags(val italic: Boolean, val bold: Boolean, val mono: Boolean, val sans: Boolean)

    private val INTEGRAL_OPS = setOf("∫", "∬", "∭", "∮")
    private val LARGE_OPS = setOf("∑", "∏", "∐", "⋃", "⋂", "⨁", "⨂", "⋁", "⋀")
    private val TALL_DELIMS = setOf("|", "‖", "[", "]", "(", ")", "{", "}", "⟨", "⟩", "⌊", "⌋", "⌈", "⌉")
}
