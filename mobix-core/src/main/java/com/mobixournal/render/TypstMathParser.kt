package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor

/**
 * Pure-Kotlin **Typst math** parser compiling directly into the shared [LatexNode] tree consumed by
 * [LatexLayout], Android's `LatexRenderer`, Desktop's `TexPainter`, [PdfPagePlan], and [PageSvgWriter].
 *
 * Strips outer `$...$` / `$$...$$` delimiters for parsing only, covers fractions (`(a+b)/c`,
 * `frac(a, b)`), roots (`sqrt(x)`, `root(n, x)`), sub/superscripts (including parenthesised groups
 * and unary signs `x^-1`), Greek/dotted symbols, blackboard/calligraphic/fraktur/style functions,
 * big operators with limits (`sum`, `prod`, `int`, `lim`), `mat`/`cases` with `&` column separators
 * and `delim:` named options, `lr(...)` with adaptive delimiters (`|`, `||`, `⌊⌋`, `⌈⌉`, `⟨⟩`, etc.),
 * accents, `underbrace`/`overbrace`, `cancel`, `boxed`, spacing keywords, and upright quoted strings.
 * Never throws on malformed input.
 */
object TypstMathParser {
    fun parse(src: String): LatexNode =
        TypstParser(tokenizeTypst(stripOuterMathDelimiters(src, MathFlavor.TYPST))).parseSequence(stop = null)
}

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
                while (j < src.length && (src[j].isLetterOrDigit() || src[j] == '.' || src[j] == '-')) {
                    // Only allow '-' inside known option names like `row-gap:` when followed by letter.
                    if (src[j] == '-' && (j + 1 >= src.length || !src[j + 1].isLetter() || !src.substring(start).contains(':'))) break
                    j++
                }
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
            src.startsWith("<=>", i) -> { out += TypstTok.Op("⇔"); i += 3 }
            src.startsWith("<->", i) -> { out += TypstTok.Op("↔"); i += 3 }
            src.startsWith("-->", i) -> { out += TypstTok.Op("⟶"); i += 3 }
            src.startsWith("<--", i) -> { out += TypstTok.Op("⟵"); i += 3 }
            src.startsWith("==>", i) -> { out += TypstTok.Op("⟹"); i += 3 }
            src.startsWith("...", i) -> { out += TypstTok.Op("…"); i += 3 }
            src.startsWith("|->", i) -> { out += TypstTok.Op("↦"); i += 3 }
            src.startsWith("||", i) -> { out += TypstTok.Op("‖"); i += 2 }
            src.startsWith("->", i) -> { out += TypstTok.Op("→"); i += 2 }
            src.startsWith("<-", i) -> { out += TypstTok.Op("←"); i += 2 }
            src.startsWith("=>", i) -> { out += TypstTok.Op("⇒"); i += 2 }
            src.startsWith("<=", i) -> { out += TypstTok.Op("≤"); i += 2 }
            src.startsWith(">=", i) -> { out += TypstTok.Op("≥"); i += 2 }
            src.startsWith("!=", i) -> { out += TypstTok.Op("≠"); i += 2 }
            src.startsWith(":=", i) -> { out += TypstTok.Op("≔"); i += 2 }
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
    private fun peek(offset: Int = 0): TypstTok? = tokens.getOrNull(i + offset)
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
                TypstTok.Sym('^') -> { i++; attach(items, sup = parseScriptArg(), sub = null) }
                TypstTok.Sym('_') -> { i++; attach(items, sup = null, sub = parseScriptArg()) }
                else -> items += parseAtom()
            }
        }
        return if (items.size == 1) items[0] else Row(items)
    }

    /** Parse a script argument, allowing unary sign (`x^-1`, `a_+2`) without requiring parens. */
    private fun parseScriptArg(): LatexNode {
        val p = peek()
        if (p == TypstTok.Sym('-') || p == TypstTok.Sym('+')) {
            val sign = SymbolRun((next() as TypstTok.Sym).c.toString())
            val rest = peek()
            if (rest != null && rest !is TypstTok.Sym) {
                return Row(listOf(sign, unwrapParens(parseAtom())))
            }
            return sign
        }
        return unwrapParens(parseAtom())
    }

    private fun parseScriptedAtom(): LatexNode {
        val items = mutableListOf(parseAtom())
        while (true) {
            when (peek()) {
                TypstTok.Sym('^') -> { i++; attach(items, sup = parseScriptArg(), sub = null) }
                TypstTok.Sym('_') -> { i++; attach(items, sup = null, sub = parseScriptArg()) }
                else -> break
            }
        }
        return items[0]
    }

    private fun parseAtom(): LatexNode = when (val t = next()) {
        null -> Row(emptyList())
        is TypstTok.Number -> SymbolRun(t.text)
        is TypstTok.Str -> Styled(MathFontStyle.UPRIGHT, SymbolRun(t.text))
        is TypstTok.Op -> SymbolRun(t.text)
        is TypstTok.Ident -> parseIdent(t.text)
        is TypstTok.Sym -> when (t.c) {
            '(' -> parseDelimited(')', "(", ")")
            '[' -> parseDelimited(']', "[", "]")
            '{' -> {
                val inner = parseSequence(setOf('}'))
                if (peek() == TypstTok.Sym('}')) i++
                inner
            }
            else -> SymbolRun(t.c.toString())
        }
    }

    private fun parseIdent(name: String): LatexNode {
        if (peek() == TypstTok.Sym('(')) return parseCall(name)
        TypstMathSymbols.SPACES[name]?.let { return Space(it) }
        val mapped = TypstMathSymbols.SYMBOLS[name]
        return when {
            mapped != null -> SymbolRun(mapped)
            name in MATH_FUNCTIONS -> Styled(MathFontStyle.UPRIGHT, SymbolRun(name))
            else -> SymbolRun(name)
        }
    }

    private fun parseDelimited(close: Char, left: String, right: String): LatexNode {
        val inner = parseSequence(setOf(close))
        if (peek() == TypstTok.Sym(close)) i++
        return Delimited(left, inner, right)
    }

    private fun parseCall(name: String): LatexNode {
        if (peek() == TypstTok.Sym('(')) i++
        return when (name) {
            "mat" -> parseGridCall(defaultLeft = "(", defaultRight = ")")
            "cases" -> parseGridCall(defaultLeft = "{", defaultRight = "")
            "vec" -> {
                val args = parseArgs()
                if (args.size == 1) Accent(args[0], "→") else Matrix(args.map { listOf(it) }, "(", ")")
            }
            "frac" -> parseArgs().let { Fraction(it.getOrElse(0) { Row(emptyList()) }, it.getOrElse(1) { Row(emptyList()) }) }
            "binom" -> parseArgs().let {
                Matrix(listOf(listOf(it.getOrElse(0) { Row(emptyList()) }), listOf(it.getOrElse(1) { Row(emptyList()) })), "(", ")")
            }
            "sqrt" -> Sqrt(firstArg())
            "root" -> parseArgs().let { NthRoot(it.getOrElse(0) { Row(emptyList()) }, it.getOrElse(1) { Row(emptyList()) }) }
            "hat" -> Accent(firstArg(), "^")
            "tilde" -> Accent(firstArg(), "~")
            "bar", "macron", "overline" -> Accent(firstArg(), "__overline__")
            "underline" -> Accent(firstArg(), "__underline__", below = true)
            "arrow" -> Accent(firstArg(), "→")
            "dot" -> Accent(firstArg(), "·")
            "ddot" -> Accent(firstArg(), "··")
            "underbrace" -> parseArgs().let { Brace(it.getOrElse(0) { Row(emptyList()) }, label = it.getOrNull(1), below = true) }
            "overbrace" -> parseArgs().let { Brace(it.getOrElse(0) { Row(emptyList()) }, label = it.getOrNull(1), below = false) }
            "cancel" -> Cancel(firstArg())
            "boxed" -> Boxed(firstArg())
            "abs" -> Delimited("|", firstArg(), "|")
            "norm" -> Delimited("‖", firstArg(), "‖")
            "floor" -> Delimited("⌊", firstArg(), "⌋")
            "ceil" -> Delimited("⌈", firstArg(), "⌉")
            "round" -> Delimited("⌊", firstArg(), "⌉")
            "lr" -> parseLrCall()
            "bold" -> Styled(MathFontStyle.BOLD, firstArg())
            "italic" -> Styled(MathFontStyle.ITALIC, firstArg())
            "upright", "serif" -> Styled(MathFontStyle.UPRIGHT, firstArg())
            "sans" -> Styled(MathFontStyle.SANS, firstArg())
            "mono" -> Styled(MathFontStyle.MONO, firstArg())
            "bb" -> Styled(MathFontStyle.BLACKBOARD, firstArg())
            "cal" -> Styled(MathFontStyle.CALLIGRAPHIC, firstArg())
            "frak" -> Styled(MathFontStyle.FRAKTUR, firstArg())
            "text" -> Styled(MathFontStyle.UPRIGHT, SymbolRun(plainTextOf(firstArg())))
            "display", "inline", "limits", "scripts" -> firstArg()
            "op" -> Styled(MathFontStyle.UPRIGHT, SymbolRun(plainTextOf(firstArg())))
            else -> parseFunctionCall(name)
        }
    }

    private fun parseFunctionCall(name: String): LatexNode {
        val args = parseArgs()
        val sym = TypstMathSymbols.SYMBOLS[name]
        val head = when {
            sym != null -> SymbolRun(sym)
            name in MATH_FUNCTIONS -> Styled(MathFontStyle.UPRIGHT, SymbolRun(name))
            else -> SymbolRun(name)
        }
        val body = if (args.size == 1) args[0] else Row(
            args.flatMapIndexed { idx, node -> if (idx == 0) listOf(node) else listOf(SymbolRun(","), node) },
        )
        return Row(listOf(head, Delimited("(", body, ")")))
    }

    private fun firstArg(): LatexNode = parseArgs().firstOrNull() ?: Row(emptyList())

    /**
     * Parses `mat(...)` and `cases(...)`, supporting `&` column separators, `,`/`;` row separators,
     * and named options like `delim: "["`, `align: right`, `gap: 1em`.
     */
    private fun parseGridCall(defaultLeft: String, defaultRight: String): LatexNode {
        var left = defaultLeft
        var right = defaultRight
        val rows = ArrayList<List<LatexNode>>()
        var row = ArrayList<LatexNode>()
        while (peek() != null && peek() != TypstTok.Sym(')')) {
            val optKey = (peek(0) as? TypstTok.Ident)?.text
            if (optKey != null && optKey in TypstMathSymbols.MATRIX_OPTIONS && peek(1) == TypstTok.Sym(':')) {
                i += 2
                val value = parseSequence(setOf(',', ';', ')'))
                if (optKey == "delim") {
                    val (l, r) = parseDelimOption(plainTextOf(value))
                    left = l; right = r
                }
                if (peek() == TypstTok.Sym(',') || peek() == TypstTok.Sym(';')) i++
                continue
            }
            val cell = parseSequence(setOf('&', ',', ';', ')'))
            row += cell
            when (peek()) {
                TypstTok.Sym('&') -> i++
                TypstTok.Sym(',') -> {
                    i++
                    if (defaultLeft == "{") { // in `cases(...)`, comma terminates a row
                        rows += row; row = ArrayList()
                    }
                }
                TypstTok.Sym(';') -> { i++; rows += row; row = ArrayList() }
                else -> break
            }
        }
        if (row.isNotEmpty()) rows += row
        if (peek() == TypstTok.Sym(')')) i++
        return Matrix(rows, left, right)
    }

    private fun parseDelimOption(raw: String): Pair<String, String> = when (raw.trim()) {
        "none", "#none" -> "" to ""
        "(" -> "(" to ")"
        "[" -> "[" to "]"
        "{" -> "{" to "}"
        "|" -> "|" to "|"
        "||", "‖" -> "‖" to "‖"
        else -> if (raw.length >= 2) raw.first().toString() to raw.last().toString() else raw to raw
    }

    private fun parseLrCall(): LatexNode {
        val innerNodes = ArrayList<LatexNode>()
        while (peek() != null && peek() != TypstTok.Sym(')')) {
            innerNodes += parseSequence(setOf(')'))
        }
        if (peek() == TypstTok.Sym(')')) i++
        val flat = if (innerNodes.size == 1 && innerNodes[0] is Row) (innerNodes[0] as Row).children else innerNodes
        if (flat.size >= 2) {
            val firstTxt = (flat.first() as? SymbolRun)?.text
            val lastTxt = (flat.last() as? SymbolRun)?.text
            if (firstTxt in TypstMathSymbols.LR_DELIM_OPEN && lastTxt in TypstMathSymbols.LR_DELIM_CLOSE) {
                val middle = flat.subList(1, flat.size - 1)
                return Delimited(firstTxt!!, if (middle.size == 1) middle[0] else Row(middle), lastTxt!!)
            }
        }
        return if (innerNodes.size == 1) innerNodes[0] else Row(innerNodes)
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
            base is SymbolRun && base.text in TypstMathSymbols.BIG_OPS -> BigOp(base.text, sub = sub, sup = sup)
            base is Styled && base.body is SymbolRun && base.body.text in TypstMathSymbols.BIG_OPS ->
                BigOp(base.body.text, sub = sub, sup = sup)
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
        is Styled -> plainTextOf(node.body)
        is Row -> node.children.joinToString("") { plainTextOf(it) }
        else -> ""
    }
}
