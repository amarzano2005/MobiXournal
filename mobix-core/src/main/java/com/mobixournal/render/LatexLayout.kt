package com.mobixournal.render

import kotlin.math.max
import kotlin.math.min

/**
 * Lays a parsed formula out as **positioned glyphs and rules**, so a PDF export can typeset a living
 * math block instead of printing its raw source.
 *
 * The canvas draws formulas through the LaTeX renderer, which is Android-bound; the PDF plan has to
 * stay platform-free. This is that shared arithmetic, in the smallest form that keeps a formula
 * legible: a glyph's own advance, scripts at a smaller size on a raised or lowered baseline, a
 * fraction stacked over a rule, a radical with its overline. No font file is involved — the advance
 * comes from [TextAdvance], the table measured from the faces the shells draw with — which is why it
 * can compile in `mobix-core` and run on either shell. A fixed advance used to stand in for it, and it
 * made `i` as wide as `M`: a narrow formula was laid out wider than it is drawn, and a wide one was
 * squeezed.
 *
 * Coordinates are a **top-left page frame in points** (y down, like the model), with [MathGlyph.y]
 * the baseline. The page plan flips them into PDF space through [PdfPageTransform]. The layout is
 * scaled once to fit the element's box, so a long formula shrinks rather than spilling out of the
 * box the user drew.
 */
data class MathGlyph(val text: String, val x: Double, val y: Double, val size: Double)

/** A rule of a formula (a fraction bar, a radical's overline), in the same top-left frame. */
data class MathRule(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val widthPt: Double,
)

/** The whole formula's drawing: glyphs in reading order, its rules, and the measured box. */
data class MathLayout(
    val glyphs: List<MathGlyph>,
    val rules: List<MathRule>,
    val widthPt: Double,
    val heightPt: Double,
    /** The first baseline, from the box's top. */
    val baselinePt: Double,
)

object LatexLayout {

    /** A script's size, relative to its base. */
    const val SCRIPT_RATIO = 0.72

    /** How far a superscript's baseline is raised, relative to the base size. */
    const val SUP_RAISE_RATIO = 0.45

    /** How far a subscript's baseline is lowered, relative to the base size. */
    const val SUB_DROP_RATIO = 0.22

    /** A fraction's numerator and denominator size, relative to the fraction. */
    const val FRACTION_RATIO = 0.82

    /** The share of the box's height the formula may fill. */
    const val HEIGHT_FILL = 0.9

    /** The layout of [node] fitted into a [boxHeightPt] × [maxWidthPt] box. */
    fun layout(node: LatexNode, boxHeightPt: Double, maxWidthPt: Double): MathLayout {
        var size = (boxHeightPt * 0.6).coerceIn(2.0, 48.0)
        var box = Engine(size).layout(node)
        // Two passes are enough: one to measure at the natural size, one after shrinking to fit.
        repeat(2) {
            val fitWidth = if (maxWidthPt > 0 && box.width > 0) maxWidthPt / box.width else 1.0
            val fitHeight = if (boxHeightPt > 0 && box.height > 0) (boxHeightPt * HEIGHT_FILL) / box.height else 1.0
            val scale = min(1.0, min(fitWidth, fitHeight))
            if (scale >= 0.999) return@repeat
            size = (size * scale).coerceAtLeast(1.0)
            box = Engine(size).layout(node)
        }
        val top = ((boxHeightPt - box.height) / 2.0).coerceAtLeast(0.0)
        return MathLayout(
            glyphs = box.glyphs.map { it.copy(y = it.y + top) },
            rules = box.rules.map { it.copy(y1 = it.y1 + top, y2 = it.y2 + top) },
            widthPt = box.width,
            heightPt = box.height,
            baselinePt = box.ascent + top,
        )
    }

    /**
     * A laid-out subtree. [ascent] is the distance from the box's top to its baseline and [descent]
     * from the baseline to its bottom, which is what lets two boxes sit on one baseline.
     */
    private data class Box(
        val width: Double,
        val ascent: Double,
        val descent: Double,
        val glyphs: List<MathGlyph>,
        val rules: List<MathRule>,
    ) {
        val height: Double get() = ascent + descent
    }

    private class Engine(private val size: Double) {

        fun layout(node: LatexNode): Box = when (node) {
            is Row -> row(node.children.map(::layout))
            is SymbolRun -> symbols(node.text)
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
        }

        private fun layoutAt(node: LatexNode, ratio: Double): Box = Engine(size * ratio).layout(node)

        /** Children left to right, all sitting on the tallest child's baseline. */
        private fun row(children: List<Box>): Box {
            if (children.isEmpty()) return empty()
            val ascent = children.maxOf { it.ascent }
            val descent = children.maxOf { it.descent }
            var x = 0.0
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            for (child in children) {
                val dy = ascent - child.ascent
                child.glyphs.forEach { glyphs += it.copy(x = it.x + x, y = it.y + dy) }
                child.rules.forEach { rules += it.copy(x1 = it.x1 + x, x2 = it.x2 + x, y1 = it.y1 + dy, y2 = it.y2 + dy) }
                x += child.width
            }
            return Box(x, ascent, descent, glyphs, rules)
        }

        /**
         * One glyph per character, each on its **own** advance and its **own** box: the glyphs are drawn
         * by a real font, so the layout's width has to be the drawn one — a run of `i`s is a quarter the
         * width of the same number of `M`s — and its height the drawn one as well, the baseline at the
         * tallest glyph's rise and the box reaching as deep as the deepest descender. A row of `x`s no
         * longer reserves a line's worth of room above it, and a row with a `g` in it no longer pretends
         * to sit flat on the baseline.
         */
        private fun symbols(text: String): Box {
            if (text.isEmpty()) return empty()
            val ascent = TextAdvance.ascentEm(text) * size
            val descent = TextAdvance.descentEm(text) * size
            val glyphs = ArrayList<MathGlyph>(text.length)
            var x = 0.0
            for (ch in text) {
                glyphs += MathGlyph(ch.toString(), x, ascent, size)
                x += TextAdvance.emOf(ch) * size
            }
            return Box(x, ascent, descent, glyphs, emptyList())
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
            base.glyphs.forEach { glyphs += it.copy(y = it.y + ascent - base.ascent) }
            base.rules.forEach { rules += it.copy(y1 = it.y1 + ascent - base.ascent, y2 = it.y2 + ascent - base.ascent) }
            sup?.let {
                val dy = ascent - raise - it.ascent
                it.glyphs.forEach { glyph -> glyphs += glyph.copy(x = glyph.x + x, y = glyph.y + dy) }
                it.rules.forEach { rule -> rules += rule.copy(x1 = rule.x1 + x, x2 = rule.x2 + x, y1 = rule.y1 + dy, y2 = rule.y2 + dy) }
                x += it.width + (if (sub != null) gap else 0.0)
            }
            sub?.let {
                val dy = ascent + drop - it.ascent
                it.glyphs.forEach { glyph -> glyphs += glyph.copy(x = glyph.x + x, y = glyph.y + dy) }
                it.rules.forEach { rule -> rules += rule.copy(x1 = rule.x1 + x, x2 = rule.x2 + x, y1 = rule.y1 + dy, y2 = rule.y2 + dy) }
                x += it.width
            }
            return Box(x, ascent, descent, glyphs, rules)
        }

        /** Numerator over the bar, denominator under it; the bar is the fraction's own baseline. */
        private fun fraction(num: Box, den: Box): Box {
            val pad = size * 0.1
            val gap = size * 0.12
            val width = max(num.width, den.width) + pad * 2
            val barY = num.height + gap
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            num.glyphs.forEach { glyphs += it.copy(x = it.x + (width - num.width) / 2.0) }
            num.rules.forEach { rules += it.copy(x1 = it.x1 + (width - num.width) / 2.0, x2 = it.x2 + (width - num.width) / 2.0) }
            den.glyphs.forEach { glyphs += it.copy(x = it.x + (width - den.width) / 2.0, y = it.y + barY + gap) }
            den.rules.forEach {
                rules += it.copy(
                    x1 = it.x1 + (width - den.width) / 2.0,
                    x2 = it.x2 + (width - den.width) / 2.0,
                    y1 = it.y1 + barY + gap,
                    y2 = it.y2 + barY + gap,
                )
            }
            rules += MathRule(pad, barY, width - pad, barY, max(0.4, size * 0.05))
            return Box(width, barY, den.height + gap, glyphs, rules)
        }

        /** A radical glyph before the radicand, with a rule over the radicand's own box. */
        private fun sqrt(radicand: Box): Box {
            val radicalWidth = size * 0.8
            val width = radicalWidth + radicand.width + size * 0.1
            val ascent = max(size * 0.85, radicand.ascent)
            val glyphs = ArrayList<MathGlyph>(radicand.glyphs.size + 1)
            glyphs += MathGlyph("√", 0.0, ascent, size)
            val dy = ascent - radicand.ascent
            radicand.glyphs.forEach { glyphs += it.copy(x = it.x + radicalWidth, y = it.y + dy) }
            val rules = ArrayList<MathRule>(radicand.rules.size + 1)
            radicand.rules.forEach {
                rules += it.copy(x1 = it.x1 + radicalWidth, x2 = it.x2 + radicalWidth, y1 = it.y1 + dy, y2 = it.y2 + dy)
            }
            val overlineY = ascent - radicand.ascent - size * 0.06
            rules += MathRule(radicalWidth, overlineY, width, overlineY, max(0.4, size * 0.05))
            val bottom = max(ascent, dy + radicand.height)
            return Box(width, ascent, (bottom - ascent).coerceAtLeast(0.0), glyphs, rules)
        }

        private fun empty() = Box(0.0, 0.0, 0.0, emptyList(), emptyList())

        private fun nthRoot(degree: Box, radicand: Box): Box {
            val base = sqrt(radicand)
            val offsetX = max(0.0, degree.width - size * 0.35)
            val glyphs = ArrayList<MathGlyph>(degree.glyphs.size + base.glyphs.size)
            val rules = ArrayList<MathRule>(degree.rules.size + base.rules.size)
            val degY = (base.ascent - size * 0.45 - degree.descent).coerceAtLeast(0.0)
            degree.glyphs.forEach { glyphs += it.copy(y = it.y + degY) }
            degree.rules.forEach { rules += it.copy(y1 = it.y1 + degY, y2 = it.y2 + degY) }
            val extraTop = if (base.ascent - size * 0.45 < degree.height) degree.height - (base.ascent - size * 0.45) else 0.0
            base.glyphs.forEach { glyphs += it.copy(x = it.x + offsetX, y = it.y + extraTop) }
            base.rules.forEach { rules += it.copy(x1 = it.x1 + offsetX, x2 = it.x2 + offsetX, y1 = it.y1 + extraTop, y2 = it.y2 + extraTop) }
            return Box(offsetX + base.width, base.ascent + extraTop, base.descent, glyphs, rules)
        }

        private fun accent(base: Box, mark: String, below: Boolean): Box {
            val ruleW = max(0.4, size * 0.05)
            val gap = size * 0.08
            if (mark == "__overline__" || mark == "__underline__") {
                val rules = ArrayList<MathRule>(base.rules.size + 1)
                if (below) {
                    rules.addAll(base.rules)
                    val y = base.height + gap
                    rules += MathRule(0.0, y, base.width, y, ruleW)
                    return Box(base.width, base.ascent, base.descent + gap + ruleW, base.glyphs, rules)
                }
                val shift = gap + ruleW
                val glyphs = base.glyphs.map { it.copy(y = it.y + shift) }
                base.rules.forEach { rules += it.copy(y1 = it.y1 + shift, y2 = it.y2 + shift) }
                rules += MathRule(0.0, ruleW * 0.5, base.width, ruleW * 0.5, ruleW)
                return Box(base.width, base.ascent + shift, base.descent, glyphs, rules)
            }
            val markSize = size * if (mark == "→") 0.65 else 0.72
            val markW = mark.sumOf { TextAdvance.emOf(it) } * markSize
            val markH = markSize * 0.42
            val shift = markH + gap
            val width = max(base.width, markW)
            val baseX = (width - base.width) / 2.0
            val glyphs = ArrayList<MathGlyph>(base.glyphs.size + mark.length)
            var mx = (width - markW) / 2.0
            for (ch in mark) {
                glyphs += MathGlyph(ch.toString(), mx, markH, markSize)
                mx += TextAdvance.emOf(ch) * markSize
            }
            base.glyphs.forEach { glyphs += it.copy(x = it.x + baseX, y = it.y + shift) }
            val rules = base.rules.map { it.copy(x1 = it.x1 + baseX, x2 = it.x2 + baseX, y1 = it.y1 + shift, y2 = it.y2 + shift) }
            return Box(width, base.ascent + shift, base.descent, glyphs, rules)
        }

        private fun delimited(left: String, body: Box, right: String): Box {
            val rules = ArrayList<MathRule>(body.rules.size + 8)
            val glyphs = ArrayList<MathGlyph>(body.glyphs.size + 2)
            val ruleW = max(0.45, size * 0.055)
            val pad = size * 0.1
            val h = max(body.height, size)
            val leftW = delimiterWidth(left, h)
            val rightW = delimiterWidth(right, h)
            emitDelimiter(left, 0.0, 0.0, h, leftW, ruleW, glyphs, rules)
            val bodyX = leftW + if (leftW > 0.0) pad else 0.0
            body.glyphs.forEach { glyphs += it.copy(x = it.x + bodyX) }
            body.rules.forEach { rules += it.copy(x1 = it.x1 + bodyX, x2 = it.x2 + bodyX) }
            val rightX = bodyX + body.width + if (rightW > 0.0) pad else 0.0
            emitDelimiter(right, rightX, 0.0, h, rightW, ruleW, glyphs, rules)
            return Box(rightX + rightW, body.ascent, body.descent, glyphs, rules)
        }

        private fun delimiterWidth(delim: String, height: Double): Double = when {
            delim.isEmpty() -> 0.0
            height <= size * 1.35 -> delim.sumOf { TextAdvance.emOf(it) } * size
            delim == "|" -> size * 0.18
            else -> size * 0.34
        }

        private fun emitDelimiter(
            delim: String,
            x: Double,
            top: Double,
            height: Double,
            width: Double,
            ruleW: Double,
            glyphs: MutableList<MathGlyph>,
            rules: MutableList<MathRule>,
        ) {
            if (delim.isEmpty()) return
            if (height <= size * 1.35) {
                var cx = x
                val baseline = top + height * 0.78
                for (ch in delim) {
                    glyphs += MathGlyph(ch.toString(), cx, baseline, size)
                    cx += TextAdvance.emOf(ch) * size
                }
                return
            }
            val bot = top + height
            val mid = (top + bot) / 2.0
            when (delim) {
                "|" -> rules += MathRule(x + width * 0.5, top, x + width * 0.5, bot, ruleW)
                "[" -> {
                    rules += MathRule(x + width * 0.25, top, x + width * 0.25, bot, ruleW)
                    rules += MathRule(x + width * 0.25, top, x + width, top, ruleW)
                    rules += MathRule(x + width * 0.25, bot, x + width, bot, ruleW)
                }
                "]" -> {
                    rules += MathRule(x + width * 0.75, top, x + width * 0.75, bot, ruleW)
                    rules += MathRule(x, top, x + width * 0.75, top, ruleW)
                    rules += MathRule(x, bot, x + width * 0.75, bot, ruleW)
                }
                "(" -> {
                    rules += MathRule(x + width * 0.85, top, x + width * 0.25, top + height * 0.22, ruleW)
                    rules += MathRule(x + width * 0.25, top + height * 0.22, x + width * 0.25, bot - height * 0.22, ruleW)
                    rules += MathRule(x + width * 0.25, bot - height * 0.22, x + width * 0.85, bot, ruleW)
                }
                ")" -> {
                    rules += MathRule(x + width * 0.15, top, x + width * 0.75, top + height * 0.22, ruleW)
                    rules += MathRule(x + width * 0.75, top + height * 0.22, x + width * 0.75, bot - height * 0.22, ruleW)
                    rules += MathRule(x + width * 0.75, bot - height * 0.22, x + width * 0.15, bot, ruleW)
                }
                "{" -> {
                    val spine = x + width * 0.52
                    rules += MathRule(x + width, top, spine, top + height * 0.14, ruleW)
                    rules += MathRule(spine, top + height * 0.14, spine, mid - size * 0.12, ruleW)
                    rules += MathRule(spine, mid - size * 0.12, x + width * 0.08, mid, ruleW)
                    rules += MathRule(x + width * 0.08, mid, spine, mid + size * 0.12, ruleW)
                    rules += MathRule(spine, mid + size * 0.12, spine, bot - height * 0.14, ruleW)
                    rules += MathRule(spine, bot - height * 0.14, x + width, bot, ruleW)
                }
                "}" -> {
                    val spine = x + width * 0.48
                    rules += MathRule(x, top, spine, top + height * 0.14, ruleW)
                    rules += MathRule(spine, top + height * 0.14, spine, mid - size * 0.12, ruleW)
                    rules += MathRule(spine, mid - size * 0.12, x + width * 0.92, mid, ruleW)
                    rules += MathRule(x + width * 0.92, mid, spine, mid + size * 0.12, ruleW)
                    rules += MathRule(spine, mid + size * 0.12, spine, bot - height * 0.14, ruleW)
                    rules += MathRule(spine, bot - height * 0.14, x, bot, ruleW)
                }
                else -> glyphs += MathGlyph(delim, x, top + height * 0.78, size)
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
            var y = 0.0
            for (r in grid.indices) {
                var x = 0.0
                for (c in 0 until cols) {
                    val cell = grid[r].getOrNull(c)
                    if (cell != null) {
                        val cx = x + (colW[c] - cell.width) / 2.0
                        val cy = y + (rowAsc[r] - cell.ascent)
                        cell.glyphs.forEach { glyphs += it.copy(x = it.x + cx, y = it.y + cy) }
                        cell.rules.forEach { rules += it.copy(x1 = it.x1 + cx, x2 = it.x2 + cx, y1 = it.y1 + cy, y2 = it.y2 + cy) }
                    }
                    x += colW[c] + colGap
                }
                y += rowH[r] + rowGap
            }
            val body = Box(totalW, totalH * 0.55, totalH * 0.45, glyphs, rules)
            return delimited(node.leftDelim, body, node.rightDelim)
        }

        private fun bigOp(node: BigOp): Box {
            val opScale = if (node.op in setOf("∑", "∏", "∫", "∮")) 1.35 else 1.0
            val opBox = Engine(size * opScale).symbols(node.op)
            val supBox = node.sup?.let { layoutAt(it, SCRIPT_RATIO * 0.9) }
            val subBox = node.sub?.let { layoutAt(it, SCRIPT_RATIO * 0.9) }
            val gap = size * 0.08
            val width = max(opBox.width, max(supBox?.width ?: 0.0, subBox?.width ?: 0.0))
            val glyphs = ArrayList<MathGlyph>()
            val rules = ArrayList<MathRule>()
            var y = 0.0
            supBox?.let {
                val sx = (width - it.width) / 2.0
                it.glyphs.forEach { g -> glyphs += g.copy(x = g.x + sx, y = g.y + y) }
                it.rules.forEach { r -> rules += r.copy(x1 = r.x1 + sx, x2 = r.x2 + sx, y1 = r.y1 + y, y2 = r.y2 + y) }
                y += it.height + gap
            }
            val opX = (width - opBox.width) / 2.0
            opBox.glyphs.forEach { g -> glyphs += g.copy(x = g.x + opX, y = g.y + y) }
            val ascent = y + opBox.ascent
            y += opBox.height + gap
            subBox?.let {
                val bx = (width - it.width) / 2.0
                it.glyphs.forEach { g -> glyphs += g.copy(x = g.x + bx, y = g.y + y) }
                it.rules.forEach { r -> rules += r.copy(x1 = r.x1 + bx, x2 = r.x2 + bx, y1 = r.y1 + y, y2 = r.y2 + y) }
                y += it.height
            }
            return Box(width, ascent, (y - ascent).coerceAtLeast(opBox.descent), glyphs, rules)
        }
    }
}
