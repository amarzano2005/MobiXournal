package com.mobixournal.render

/**
 * Pure-Kotlin **Typst math** parser compiling directly into the shared [LatexNode] tree consumed by
 * [LatexLayout], Android's `LatexRenderer`, Desktop's `TexPainter`, [PdfPagePlan], and [PageSvgWriter].
 *
 * Covers fractions (`(a+b)/c`, `frac(a, b)`), roots (`sqrt(x)`, `root(n, x)`), sub/superscripts
 * (including parenthesised groups `a_(i+1)`, `x^(n-1)`), Greek and math symbols without backslashes,
 * blackboard-bold sets (`RR`, `NN`, `ZZ`, `QQ`, `CC`), big operators with limits (`sum`, `prod`,
 * `int`, `lim`), matrices/vectors/cases (`mat`, `vec`, `cases`, `binom`), accents (`hat`, `tilde`,
 * `bar`, `arrow`, `dot`, `ddot`, `overline`, `underline`), adaptive delimiters (`lr(...)`, `abs`,
 * `norm`), and upright quoted strings (`"text"`). Never throws on malformed input.
 */
object TypstMathParser {
    fun parse(src: String): LatexNode = TypstParser(tokenizeTypst(src)).parseSequence(stop = null)
}

private val TYPST_SYMBOLS: Map<String, String> = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
    "epsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ",
    "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ",
    "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ",
    "sigma" to "σ", "tau" to "τ", "upsilon" to "υ", "phi" to "φ",
    "chi" to "χ", "psi" to "ψ", "omega" to "ω",
    "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
    "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ",
    "Psi" to "Ψ", "Omega" to "Ω",
    "oo" to "∞", "infinity" to "∞", "hbar" to "ℏ", "ell" to "ℓ",
    "emptyset" to "∅", "nothing" to "∅", "dif" to "d",
    "times" to "×", "dot.op" to "·", "cdot" to "·", "div" to "÷",
    "pm" to "±", "plus.minus" to "±", "mp" to "∓", "minus.plus" to "∓",
    "approx" to "≈", "equiv" to "≡", "prop" to "∝", "tilde.op" to "∼",
    "sum" to "∑", "prod" to "∏", "product" to "∏", "int" to "∫", "integral" to "∫", "oint" to "∮",
    "partial" to "∂", "nabla" to "∇", "grad" to "∇",
    "in" to "∈", "in.not" to "∉", "notin" to "∉",
    "forall" to "∀", "exists" to "∃",
    "subset" to "⊂", "supset" to "⊃", "union" to "∪", "cup" to "∪", "sect" to "∩", "cap" to "∩",
    "perp" to "⊥", "angle" to "∠", "dots" to "…", "dots.c" to "⋯", "dots.h" to "…",
    "prime" to "′", "circle.tiny" to "∘", "star" to "⋆", "ast" to "∗",
    "RR" to "ℝ", "NN" to "ℕ", "ZZ" to "ℤ", "QQ" to "ℚ", "CC" to "ℂ",
)

private val BIG_OPS = setOf("∑", "∏", "∫", "∮", "lim")

private sealed interface TypstTok {
    data class Ident(val text: String) : TypstTok
    data class Number(val text: String) : TypstTok
    data class Str(val text: String) : TypstTok
    data class Op(val text: String) : TypstTok
    data class Sym(val c: Char) : TypstTok
}

private fun tokenizeTypst(src: String): List<TypstTok> {
    val out = ArrayList<TypstTok>()
    var i = 0
    while (i < src.length) {
        val c = src[i]
        when {
            c.isWhitespace() -> i++
            c == '"' -> {
                val start = i + 1
                var j = start
                while (j < src.length && src[j] != '"') j++
                out += TypstTok.Str(src.substring(start, j))
                i = (j + 1).coerceAtMost(src.length)
            }
            c.isLetter() -> {
                val start = i
                var j = i
                while (j < src.length && (src[j].isLetterOrDigit() || src[j] == '.')) j++
                out += TypstTok.Ident(src.substring(start, j))
                i = j
            }
            c.isDigit() -> {
                val start = i
                var j = i
                while (j < src.length && (src[j].isDigit() || (src[j] == '.' && j + 1 < src.length && src[j + 1].isDigit()))) j++
                out += TypstTok.Number(src.substring(start, j))
                i = j
            }
            src.startsWith("<->", i) -> { out += TypstTok.Op("↔"); i += 3 }
            src.startsWith("...", i) -> { out += TypstTok.Op("…"); i += 3 }
            src.startsWith("->", i) -> { out += TypstTok.Op("→"); i += 2 }
            src.startsWith("<-", i) -> { out += TypstTok.Op("←"); i += 2 }
            src.startsWith("=>", i) -> { out += TypstTok.Op("⇒"); i += 2 }
            src.startsWith("<=", i) -> { out += TypstTok.Op("≤"); i += 2 }
            src.startsWith(">=", i) -> { out += TypstTok.Op("≥"); i += 2 }
            src.startsWith("!=", i) -> { out += TypstTok.Op("≠"); i += 2 }
            src.startsWith("+-", i) -> { out += TypstTok.Op("±"); i += 2 }
            src.startsWith("-+", i) -> { out += TypstTok.Op("∓"); i += 2 }
            src.startsWith("==", i) -> { out += TypstTok.Op("≡"); i += 2 }
            else -> { out += TypstTok.Sym(c); i++ }
        }
    }
    return out
}

private class TypstParser(private val tokens: List<TypstTok>) {
    private var i = 0
    private fun peek(): TypstTok? = tokens.getOrNull(i)
    private fun next(): TypstTok? = tokens.getOrNull(i)?.also { i++ }

    fun parseSequence(stop: Set<Char>?): LatexNode {
        val items = ArrayList<LatexNode>()
        while (true) {
            val t = peek() ?: break
            if (stop != null && t is TypstTok.Sym && t.c in stop) break
            when (t) {
                TypstTok.Sym('/') -> {
                    i++
                    val num = if (items.isEmpty()) Row(emptyList()) else unwrapParens(items.removeAt(items.size - 1))
                    val den = unwrapParens(parseScriptedAtom())
                    items += Fraction(num, den)
                }
                TypstTok.Sym('^') -> {
                    i++
                    attach(items, sup = unwrapParens(parseAtom()), sub = null)
                }
                TypstTok.Sym('_') -> {
                    i++
                    attach(items, sup = null, sub = unwrapParens(parseAtom()))
                }
                else -> items += parseAtom()
            }
        }
        return if (items.size == 1) items[0] else Row(items)
    }

    private fun parseScriptedAtom(): LatexNode {
        val items = mutableListOf(parseAtom())
        while (true) {
            when (peek()) {
                TypstTok.Sym('^') -> { i++; attach(items, sup = unwrapParens(parseAtom()), sub = null) }
                TypstTok.Sym('_') -> { i++; attach(items, sup = null, sub = unwrapParens(parseAtom())) }
                else -> break
            }
        }
        return items[0]
    }

    private fun parseAtom(): LatexNode = when (val t = next()) {
        null -> Row(emptyList())
        is TypstTok.Number -> SymbolRun(t.text)
        is TypstTok.Str -> SymbolRun(t.text)
        is TypstTok.Op -> SymbolRun(t.text)
        is TypstTok.Ident -> if (peek() == TypstTok.Sym('(')) parseCall(t.text) else SymbolRun(TYPST_SYMBOLS[t.text] ?: t.text)
        is TypstTok.Sym -> when (t.c) {
            '(' -> {
                val inner = parseSequence(setOf(')'))
                if (peek() == TypstTok.Sym(')')) i++
                Delimited("(", inner, ")")
            }
            '[' -> {
                val inner = parseSequence(setOf(']'))
                if (peek() == TypstTok.Sym(']')) i++
                Delimited("[", inner, "]")
            }
            '{' -> {
                val inner = parseSequence(setOf('}'))
                if (peek() == TypstTok.Sym('}')) i++
                inner
            }
            else -> SymbolRun(t.c.toString())
        }
    }

    private fun parseCall(name: String): LatexNode {
        if (peek() == TypstTok.Sym('(')) i++
        return when (name) {
            "mat" -> parseMatrixCall("(", ")")
            "vec" -> {
                val args = parseArgs()
                if (args.size == 1) Accent(args[0], "→") else Matrix(args.map { listOf(it) }, "(", ")")
            }
            "cases" -> Matrix(parseArgs().map { listOf(it) }, "{", "")
            "frac" -> parseArgs().let { Fraction(it.getOrElse(0) { Row(emptyList()) }, it.getOrElse(1) { Row(emptyList()) }) }
            "binom" -> parseArgs().let { Matrix(listOf(listOf(it.getOrElse(0) { Row(emptyList()) }), listOf(it.getOrElse(1) { Row(emptyList()) })), "(", ")") }
            "sqrt" -> Sqrt(parseArgs().firstOrNull() ?: Row(emptyList()))
            "root" -> parseArgs().let { NthRoot(it.getOrElse(0) { Row(emptyList()) }, it.getOrElse(1) { Row(emptyList()) }) }
            "hat" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "^")
            "tilde" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "~")
            "bar", "macron", "overline" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "__overline__")
            "underline" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "__underline__", below = true)
            "arrow" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "→")
            "dot" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "·")
            "ddot" -> Accent(parseArgs().firstOrNull() ?: Row(emptyList()), "··")
            "abs" -> Delimited("|", parseArgs().firstOrNull() ?: Row(emptyList()), "|")
            "norm" -> Delimited("‖", parseArgs().firstOrNull() ?: Row(emptyList()), "‖")
            "lr" -> parseLrCall()
            "op" -> SymbolRun(parseArgs().firstOrNull()?.let(::plainTextOf).orEmpty())
            else -> {
                val args = parseArgs()
                val head = SymbolRun(TYPST_SYMBOLS[name] ?: name)
                val body = if (args.size == 1) args[0] else Row(args.flatMapIndexed { idx, node -> if (idx == 0) listOf(node) else listOf(SymbolRun(", "), node) })
                Row(listOf(head, Delimited("(", body, ")")))
            }
        }
    }

    private fun parseMatrixCall(left: String, right: String): LatexNode {
        val rows = ArrayList<List<LatexNode>>()
        var row = ArrayList<LatexNode>()
        while (peek() != null && peek() != TypstTok.Sym(')')) {
            row += parseSequence(setOf(',', ';', ')'))
            when (peek()) {
                TypstTok.Sym(',') -> i++
                TypstTok.Sym(';') -> { i++; rows += row; row = ArrayList() }
                else -> break
            }
        }
        if (row.isNotEmpty()) rows += row
        if (peek() == TypstTok.Sym(')')) i++
        return Matrix(rows, left, right)
    }

    private fun parseLrCall(): LatexNode {
        val inner = parseSequence(setOf(')'))
        if (peek() == TypstTok.Sym(')')) i++
        return inner
    }

    private fun parseArgs(): List<LatexNode> {
        val args = ArrayList<LatexNode>()
        while (peek() != null && peek() != TypstTok.Sym(')')) {
            args += parseSequence(setOf(',', ')'))
            if (peek() == TypstTok.Sym(',')) i++ else break
        }
        if (peek() == TypstTok.Sym(')')) i++
        return args
    }

    private fun attach(items: MutableList<LatexNode>, sup: LatexNode?, sub: LatexNode?) {
        val base = if (items.isEmpty()) Row(emptyList()) else items.removeAt(items.size - 1)
        items += when {
            base is BigOp -> base.copy(sub = sub ?: base.sub, sup = sup ?: base.sup)
            base is SymbolRun && base.text in BIG_OPS -> BigOp(base.text, sub = sub, sup = sup)
            base is Superscript && sub != null -> SubSup(base.base, sub, base.sup)
            base is Subscript && sup != null -> SubSup(base.base, base.sub, sup)
            sup != null -> Superscript(base, sup)
            sub != null -> Subscript(base, sub)
            else -> base
        }
    }

    private fun unwrapParens(node: LatexNode): LatexNode =
        if (node is Delimited && node.left == "(" && node.right == ")") node.body else node

    private fun plainTextOf(node: LatexNode): String = when (node) {
        is SymbolRun -> node.text
        is Row -> node.children.joinToString("") { plainTextOf(it) }
        else -> ""
    }
}
