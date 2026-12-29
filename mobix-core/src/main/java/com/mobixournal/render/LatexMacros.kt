package com.mobixournal.render

import com.mobixournal.format.model.MathAlign

/**
 * Macro helpers for [LatexParser] and [TypstMathParser]: named/hex colour parsing,
 * `\begin{array}{c|c}` column specifications, Dirac bra-ket notation, derivatives (`\dv`/`\pdv`),
 * and basic `\ce{...}` chemistry formulas.
 */
internal object LatexMacros {

    /** Named LaTeX / Typst colours mapped to opaque ARGB ints. */
    private val NAMED_COLORS: Map<String, Int> = mapOf(
        "black" to 0xFF000000.toInt(),
        "white" to 0xFFFFFFFF.toInt(),
        "red" to 0xFFDC2626.toInt(),
        "green" to 0xFF16A34A.toInt(),
        "blue" to 0xFF2563EB.toInt(),
        "cyan" to 0xFF0891B2.toInt(),
        "magenta" to 0xFFC026D3.toInt(),
        "yellow" to 0xFFCA8A04.toInt(),
        "orange" to 0xFFEA580C.toInt(),
        "purple" to 0xFF7C3AED.toInt(),
        "violet" to 0xFF7C3AED.toInt(),
        "teal" to 0xFF0D9488.toInt(),
        "gray" to 0xFF6B7280.toInt(),
        "grey" to 0xFF6B7280.toInt(),
        "darkgray" to 0xFF374151.toInt(),
        "lightgray" to 0xFFD1D5DB.toInt(),
        "brown" to 0xFF92400E.toInt(),
        "pink" to 0xFFDB2777.toInt(),
        "navy" to 0xFF1E3A8A.toInt(),
        "maroon" to 0xFF7F1D1D.toInt(),
        "olive" to 0xFF4D7C0F.toInt(),
    )

    /** Parse a LaTeX or Typst colour literal (`red`, `#FF5733`, `#aabbccdd`, `rgb("#ff0000")`). */
    fun parseColor(raw: String): Int? {
        val clean = raw.trim()
            .removePrefix("rgb(").removeSuffix(")")
            .trim().trim('"', '\'')
        NAMED_COLORS[clean.lowercase()]?.let { return it }
        val hex = clean.removePrefix("#").removePrefix("0x").removePrefix("0X")
        return when (hex.length) {
            3 -> {
                val expanded = buildString { for (c in hex) { append(c); append(c) } }
                expanded.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            }
            6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            8 -> hex.toLongOrNull(16)?.toInt()
            else -> null
        }
    }

    /** Parse an `\begin{array}{c|lr}` specification into column alignments and vertical rule indices. */
    fun parseArraySpec(spec: String): Pair<List<MathAlign>, Set<Int>> {
        val aligns = ArrayList<MathAlign>()
        val vRules = LinkedHashSet<Int>()
        for (ch in spec) {
            when (ch) {
                '|' -> vRules += aligns.size
                'l', 'L' -> aligns += MathAlign.LEFT
                'c', 'C' -> aligns += MathAlign.CENTER
                'r', 'R' -> aligns += MathAlign.RIGHT
            }
        }
        return aligns to vRules
    }

    /** Default column alignments for known environments (`cases` = left, `align*` = alternating R/L). */
    fun defaultEnvAligns(env: String, cols: Int): List<MathAlign> = when (env) {
        "cases", "dcases", "rcases" -> List(cols) { MathAlign.LEFT }
        "align", "aligned", "align*", "split" -> List(cols) { c -> if (c % 2 == 0) MathAlign.RIGHT else MathAlign.LEFT }
        else -> emptyList()
    }

    /** Parse `\ce{H2O -> H+ + OH-}` into upright chemistry runs with automatic sub/superscripts. */
    fun parseChemistry(raw: String): LatexNode {
        val items = ArrayList<LatexNode>()
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                ch.isWhitespace() -> { items += Space(0.18); i++ }
                raw.startsWith("<=>", i) || raw.startsWith("<->", i) -> { items += SymbolRun("⇌"); i += 3 }
                raw.startsWith("->", i) -> { items += SymbolRun("→"); i += 2 }
                raw.startsWith("<-", i) -> { items += SymbolRun("←"); i += 2 }
                ch.isLetter() -> {
                    var j = i
                    while (j < raw.length && raw[j].isLetter()) j++
                    val sym = Styled(MathFontStyle.UPRIGHT, SymbolRun(raw.substring(i, j)))
                    i = j
                    val digitsStart = i
                    while (i < raw.length && raw[i].isDigit()) i++
                    val sub = if (i > digitsStart) Styled(MathFontStyle.UPRIGHT, SymbolRun(raw.substring(digitsStart, i))) else null
                    val charge = readChemCharge(raw, i)
                    if (charge != null) {
                        i = charge.second
                        val sup = Styled(MathFontStyle.UPRIGHT, SymbolRun(charge.first))
                        items += if (sub != null) SubSup(sym, sub, sup) else Superscript(sym, sup)
                    } else if (sub != null) {
                        items += Subscript(sym, sub)
                    } else {
                        items += sym
                    }
                }
                ch == '^' && i + 1 < raw.length -> {
                    val end = (i + 2).coerceAtMost(raw.length)
                    val prev = if (items.isNotEmpty()) items.removeAt(items.size - 1) else Row(emptyList())
                    items += Superscript(prev, Styled(MathFontStyle.UPRIGHT, SymbolRun(raw.substring(i + 1, end))))
                    i = end
                }
                ch == '_' && i + 1 < raw.length -> {
                    val end = (i + 2).coerceAtMost(raw.length)
                    val prev = if (items.isNotEmpty()) items.removeAt(items.size - 1) else Row(emptyList())
                    items += Subscript(prev, Styled(MathFontStyle.UPRIGHT, SymbolRun(raw.substring(i + 1, end))))
                    i = end
                }
                else -> { items += Styled(MathFontStyle.UPRIGHT, SymbolRun(ch.toString())); i++ }
            }
        }
        return if (items.size == 1) items[0] else Row(items)
    }

    private fun readChemCharge(raw: String, start: Int): Pair<String, Int>? {
        if (start >= raw.length) return null
        val ch = raw[start]
        if (ch == '+' || ch == '-') {
            // Treat `+` / `-` followed by space or end of string as an ion charge, not binary operator
            val next = raw.getOrNull(start + 1)
            if (next == null || next.isWhitespace() || next == ')' || next == ']') {
                return ch.toString() to (start + 1)
            }
        }
        return null
    }

    /** Build `\dv{f}{x}` or `\pdv{f}{x}` derivative fraction. */
    fun derivative(partial: Boolean, num: LatexNode, den: LatexNode, order: LatexNode? = null): LatexNode {
        val d = if (partial) SymbolRun("∂") else Styled(MathFontStyle.UPRIGHT, SymbolRun("d"))
        val top = if (order != null) Row(listOf(Superscript(d, order), num)) else Row(listOf(d, num))
        val bot = if (order != null) Row(listOf(d, Superscript(den, order))) else Row(listOf(d, den))
        return Fraction(top, bot)
    }

    /** Wrap top-level `\\` rows into a borderless [Matrix] when more than one row exists. */
    fun wrapMultilineRows(rows: List<List<LatexNode>>, defaultAlign: List<MathAlign> = emptyList()): LatexNode {
        if (rows.size == 1 && rows[0].size == 1) return rows[0][0]
        val cols = rows.maxOfOrNull { it.size } ?: 1
        val aligns = if (defaultAlign.isNotEmpty()) defaultAlign else if (cols > 1) {
            List(cols) { c -> if (c % 2 == 0) MathAlign.RIGHT else MathAlign.LEFT }
        } else {
            emptyList()
        }
        return Matrix(rows = rows, leftDelim = "", rightDelim = "", colAligns = aligns)
    }
}
