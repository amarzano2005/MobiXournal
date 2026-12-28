package com.mobixournal.render

import kotlin.math.max
import kotlin.math.min

/**
 * Lays a parsed formula out as **positioned glyphs, rules, and vector paths**, shared identically
 * by Android (`LatexRenderer`), Desktop (`TexPainter`), PDF (`PdfPagePlan`), and SVG (`PageSvgWriter`).
 *
 * Coordinates are a **top-left page frame in points** (y down), with [MathGlyph.y] the baseline.
 * Widths, ascents, and descents come from [TextAdvance], so narrow runs and descenders align across
 * every shell. Smooth curves (radical hooks, tall parentheses, curly braces) are emitted as
 * [MathPath] polylines so every target renders identical geometry with rounded caps and joins.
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
)

/** A straight rule of a formula (a fraction bar, vinculum, bracket bar), in the top-left frame. */
data class MathRule(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val widthPt: Double,
)

/** A 2D point in the formula's top-left layout frame (points, y down). */
data class MathPt(val x: Double, val y: Double)

/** A stroked open polyline (Bézier-sampled curves, radical hook, horizontal brace). */
data class MathPath(val points: List<MathPt>, val widthPt: Double)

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

    /** The layout of [node] fitted into a [boxHeightPt] × [maxWidthPt] box. */
    fun layout(node: LatexNode, boxHeightPt: Double, maxWidthPt: Double): MathLayout {
        var size = (boxHeightPt * 0.6).coerceIn(2.0, 48.0)
        var box = Engine(size, MathFontStyle.AUTO).layout(node)
        repeat(2) {
            val fitWidth = if (maxWidthPt > 0 && box.width > 0) maxWidthPt / box.width else 1.0
            val fitHeight = if (boxHeightPt > 0 && box.height > 0) (boxHeightPt * HEIGHT_FILL) / box.height else 1.0
            val scale = min(1.0, min(fitWidth, fitHeight))
            if (scale >= 0.999) return@repeat
            size = (size * scale).coerceAtLeast(1.0)
            box = Engine(size, MathFontStyle.AUTO).layout(node)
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

    private class Engine(private val size: Double, private val style: MathFontStyle) {

        fun layout(node: LatexNode): Box = when (node) {
            is Row -> row(node.children)
            is SymbolRun -> symbols(node.text)
            is Space -> Box(node.widthEm * size, 0.0, 0.0, emptyList(), emptyList())
            is Styled -> Engine(size, node.style).layout(node.body)
            is Superscript -> scripted(layout(node.base), sup = layoutAt(node.sup, SCRIPT_RATIO), sub = null)
            is Subscript -> scripted(layout(node.base), sup = null, sub = layoutAt(node.sub, SCRIPT_RATIO))
            is SubSup -> scripted(
                layout(node.base),
                sup = layoutAt(node.sup, SCRIPT_RATIO),
                sub = layoutAt(node.sub, SCRIPT_RATIO),
            )
            is Fraction -> fraction(layoutAt(node.num, FRACTION_RATIO), layoutAt(node.den, FRACTION_RATIO))
            is Sqrt -> sqrt(layout(node.radicand))
            is NthRoot -> nthRoot(layoutAt(node.degree, SCRIPT_RATIO * 0.85), layout(node.radicand))
            is Accent -> accent(layout(node.base), node.mark, node.below)
            is Delimited -> delimited(node.left, layout(node.body), node.right)
            is Matrix -> matrix(node)
            is BigOp -> bigOp(node)
            is OverUnder -> overUnder(node)
            is Brace -> brace(node)
            is Cancel -> cancel(layout(node.body))
            is Boxed -> boxed(layout(node.body))
        }

        private fun layoutAt(node: LatexNode, ratio: Double): Box = Engine(size * ratio, style).layout(node)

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
                if (idx > 0 && style == MathFontStyle.AUTO && nodes[idx] !is Space && nodes[idx - 1] !is Space) {
                    x += MathGeometry.gapAfterEm(prevLast, prevPrevLast, nextFirst) * size
                }
                val dy = ascent - child.ascent
                shiftBox(child, x, dy, glyphs, rules, paths)
                x += child.width
                val lastCh = child.glyphs.lastOrNull()?.text?.lastOrNull()
                if (lastCh != null) {
                    prevPrevLast = prevLast
                    prevLast = lastCh
                }
            }
            return Box(x.coerceAtLeast(0.0), ascent, descent, glyphs, rules, paths)
        }

        private fun symbols(rawText: String): Box {
            if (rawText.isEmpty()) return empty()
            val text = MathUnicodeStyles.map(rawText, style)
            val ascent = TextAdvance.ascentEm(text) * size
            val descent = TextAdvance.descentEm(text) * size
            val glyphs = ArrayList<MathGlyph>(text.length)
            var x = 0.0
            var idx = 0
            while (idx < text.length) {
                val cp = text.codePointAt(idx)
                val count = Character.charCount(cp)
                val token = text.substring(idx, idx + count)
                val ch = text[idx]
                val (italic, bold, mono, sans) = styleFlagsFor(ch, count == 1)
                glyphs += MathGlyph(token, x, ascent, size, italic = italic, bold = bold, mono = mono, sans = sans)
                x += (if (count == 1) TextAdvance.emOf(ch) else 0.72) * size
                idx += count
            }
            return Box(x, ascent, descent, glyphs, emptyList())
        }

        private fun styleFlagsFor(ch: Char, isBmp: Boolean): StyleFlags = when (style) {
            MathFontStyle.AUTO -> StyleFlags(italic = isBmp && ((ch in 'a'..'z') || (ch in 'A'..'Z')), bold = false, mono = false, sans = false)
            MathFontStyle.ITALIC -> StyleFlags(italic = true, bold = false, mono = false, sans = false)
            MathFontStyle.UPRIGHT -> StyleFlags(italic = false, bold = false, mono = false, sans = false)
            MathFontStyle.BOLD -> StyleFlags(italic = false, bold = true, mono = false, sans = false)
            MathFontStyle.BOLD_ITALIC -> StyleFlags(italic = true, bold = true, mono = false, sans = false)
            MathFontStyle.SANS -> StyleFlags(italic = false, bold = false, mono = false, sans = true)
            MathFontStyle.MONO -> StyleFlags(italic = false, bold = false, mono = true, sans = false)
            MathFontStyle.BLACKBOARD, MathFontStyle.CALLIGRAPHIC, MathFontStyle.FRAKTUR ->
                StyleFlags(italic = false, bold = false, mono = false, sans = false)
        }

        private fun scripted(base: Box, sup: Box?, sub: Box?): Box {
            val gap = size * 0.06
            val raise = size * SUP_RAISE_RATIO
            val drop = size * SUB_DROP_RATIO
            val ascent = max(base.ascent, sup?.let { raise + it.ascent } ?: 0.0)
            val descent = max(base.descent, sub?.let { drop + it.descent } ?: 0.0)
            var x = base.width + gap
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            shiftBox(base, 0.0, ascent - base.ascent, glyphs, rules, paths)
            sup?.let {
                shiftBox(it, x, ascent - raise - it.ascent, glyphs, rules, paths)
                x += it.width + (if (sub != null) gap else 0.0)
            }
            sub?.let {
                shiftBox(it, x, ascent + drop - it.ascent, glyphs, rules, paths)
                x += it.width
            }
            return Box(x, ascent, descent, glyphs, rules, paths)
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
            rules += MathRule(pad * 0.5, barY, width - pad * 0.5, barY, max(0.5, size * 0.052))
            return Box(width, barY, den.height + gap, glyphs, rules, paths)
        }

        private fun sqrt(radicand: Box): Box {
            val ruleW = max(0.5, size * 0.052)
            val topPad = size * 0.14
            val radicalWidth = max(size * 0.62, min(size * 0.85, radicand.height * 0.42 + size * 0.35))
            val rightPad = size * 0.10
            val width = radicalWidth + radicand.width + rightPad
            val overlineY = ruleW * 0.5
            val ascent = topPad + max(size * 0.75, radicand.ascent)
            val dy = ascent - radicand.ascent
            val bottom = max(ascent, dy + radicand.height)
            val glyphs = ArrayList<MathGlyph>(radicand.glyphs.size)
            val rules = ArrayList<MathRule>(radicand.rules.size + 1)
            val paths = ArrayList<MathPath>(radicand.paths.size + 1)
            shiftBox(radicand, radicalWidth, dy, glyphs, rules, paths)
            rules += MathRule(radicalWidth, overlineY, width, overlineY, ruleW)
            paths += MathGeometry.radicalPath(radicalWidth, overlineY, bottom, ruleW)
            return Box(width, ascent, (bottom - ascent).coerceAtLeast(0.0), glyphs, rules, paths)
        }

        private fun nthRoot(degree: Box, radicand: Box): Box {
            val base = sqrt(radicand)
            val offsetX = max(0.0, degree.width - size * 0.28)
            val glyphs = ArrayList<MathGlyph>(degree.glyphs.size + base.glyphs.size)
            val rules = ArrayList<MathRule>(degree.rules.size + base.rules.size)
            val paths = ArrayList<MathPath>(degree.paths.size + base.paths.size)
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
                    rules += MathRule(0.0, y, base.width, y, ruleW)
                    return Box(base.width, base.ascent, base.descent + gap + ruleW, glyphs, rules, paths)
                }
                val shift = gap + ruleW
                shiftBox(base, 0.0, shift, glyphs, rules, paths)
                rules += MathRule(0.0, ruleW * 0.5, base.width, ruleW * 0.5, ruleW)
                return Box(base.width, base.ascent + shift, base.descent, glyphs, rules, paths)
            }
            val markSize = size * if (mark == "→") 0.65 else 0.72
            val markW = mark.sumOf { TextAdvance.emOf(it) } * markSize
            val markH = markSize * 0.42
            val shift = markH + gap
            val width = max(base.width, markW)
            var mx = (width - markW) / 2.0
            for (ch in mark) {
                glyphs += MathGlyph(ch.toString(), mx, markH, markSize)
                mx += TextAdvance.emOf(ch) * markSize
            }
            shiftBox(base, (width - base.width) / 2.0, shift, glyphs, rules, paths)
            return Box(width, base.ascent + shift, base.descent, glyphs, rules, paths)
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
            !tall -> delim.sumOf { TextAdvance.emOf(it) } * size
            delim == "|" -> size * 0.18
            delim == "‖" -> size * 0.28
            else -> size * 0.36
        }

        private fun emitDelimiter(
            delim: String,
            x: Double,
            top: Double,
            height: Double,
            width: Double,
            ruleW: Double,
            tall: Boolean,
            glyphs: MutableList<MathGlyph>,
            rules: MutableList<MathRule>,
            paths: MutableList<MathPath>,
        ) {
            if (delim.isEmpty()) return
            if (!tall) {
                var cx = x
                val baseline = top + height * 0.78
                for (ch in delim) {
                    glyphs += MathGlyph(ch.toString(), cx, baseline, size)
                    cx += TextAdvance.emOf(ch) * size
                }
                return
            }
            if (delim in TALL_DELIMS) {
                MathGeometry.emitTallDelimiter(delim, x, top, height, width, ruleW, size, rules, paths)
            } else {
                glyphs += MathGlyph(delim, x, top + height * 0.78, size)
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
            var y = 0.0
            for (r in grid.indices) {
                var x = 0.0
                for (c in 0 until cols) {
                    val cell = grid[r].getOrNull(c)
                    if (cell != null) {
                        val cx = if (node.leftDelim == "{") x else x + (colW[c] - cell.width) / 2.0
                        shiftBox(cell, cx, y + (rowAsc[r] - cell.ascent), glyphs, rules, paths)
                    }
                    x += colW[c] + colGap
                }
                y += rowH[r] + rowGap
            }
            val body = Box(totalW, totalH * 0.55, totalH * 0.45, glyphs, rules, paths)
            return delimited(node.leftDelim, body, node.rightDelim)
        }

        private fun bigOp(node: BigOp): Box {
            val opScale = when (node.op) {
                "∫", "∬", "∭", "∮" -> 1.45
                "∑", "∏", "∐", "⋃", "⋂", "⨁", "⨂", "⋁", "⋀" -> 1.35
                else -> 1.0
            }
            val opBox = Engine(size * opScale, MathFontStyle.UPRIGHT).symbols(node.op)
            val supBox = node.sup?.let { layoutAt(it, SCRIPT_RATIO * 0.88) }
            val subBox = node.sub?.let { layoutAt(it, SCRIPT_RATIO * 0.88) }
            val gap = size * 0.08
            val width = max(opBox.width, max(supBox?.width ?: 0.0, subBox?.width ?: 0.0))
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            val paths = ArrayList<MathPath>()
            var y = 0.0
            supBox?.let {
                shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths)
                y += it.height + gap
            }
            shiftBox(opBox, (width - opBox.width) / 2.0, y, glyphs, rules, paths)
            val ascent = y + opBox.ascent
            y += opBox.height + gap
            subBox?.let {
                shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths)
                y += it.height
            }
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
            overBox?.let {
                shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths)
                y += it.height + gap
            }
            shiftBox(base, (width - base.width) / 2.0, y, glyphs, rules, paths)
            val ascent = y + base.ascent
            y += base.height + gap
            underBox?.let {
                shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths)
                y += it.height
            }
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
                paths += MathGeometry.horizontalBrace(width, braceY, braceH, pointDown = true, ruleW = ruleW)
                var desc = body.descent + gap + braceH
                label?.let {
                    shiftBox(it, (width - it.width) / 2.0, braceY + braceH + gap, glyphs, rules, paths)
                    desc += gap + it.height
                }
                return Box(width, body.ascent, desc, glyphs, rules, paths)
            }
            var y = 0.0
            label?.let {
                shiftBox(it, (width - it.width) / 2.0, y, glyphs, rules, paths)
                y += it.height + gap
            }
            val braceY = y + braceH
            paths += MathGeometry.horizontalBrace(width, braceY, braceH, pointDown = false, ruleW = ruleW)
            y = braceY + gap
            shiftBox(body, (width - body.width) / 2.0, y, glyphs, rules, paths)
            return Box(width, y + body.ascent, body.descent, glyphs, rules, paths)
        }

        private fun cancel(body: Box): Box {
            val glyphs = ArrayList(body.glyphs)
            val rules = ArrayList(body.rules)
            val pad = size * 0.06
            rules += MathRule(-pad, body.height + pad, body.width + pad, -pad, max(0.5, size * 0.05))
            return Box(body.width, body.ascent, body.descent, glyphs, rules, body.paths)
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
            rules += MathRule(0.0, 0.0, w, 0.0, ruleW)
            rules += MathRule(w, 0.0, w, h, ruleW)
            rules += MathRule(w, h, 0.0, h, ruleW)
            rules += MathRule(0.0, h, 0.0, 0.0, ruleW)
            return Box(w, body.ascent + pad, body.descent + pad, glyphs, rules, paths)
        }

        private fun empty() = Box(0.0, 0.0, 0.0, emptyList(), emptyList())
    }

    private data class StyleFlags(val italic: Boolean, val bold: Boolean, val mono: Boolean, val sans: Boolean)

    private val TALL_DELIMS = setOf("|", "‖", "[", "]", "(", ")", "{", "}", "⟨", "⟩", "⌊", "⌋", "⌈", "⌉")
}
