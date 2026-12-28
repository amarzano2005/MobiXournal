package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor

/**
 * Pure-Kotlin, best-effort **LaTeX math** parser compiling into the shared [LatexNode] tree
 * consumed by [LatexLayout], Android's `LatexRenderer`, Desktop's `TexPainter`, [PdfPagePlan],
 * and [PageSvgWriter].
 *
 * Strips outer math delimiters (`$...$`, `$$...$$`, `\(...\)`, `\[...\]`) for parsing only,
 * supports `\left...\right` adaptive delimiters, matrix/`cases`/`aligned` environments, `BigOp`
 * limits for `\sum`/`\int`/`\prod`/`\lim`, font styles (`\mathbb`, `\mathcal`, `\mathfrak`,
 * `\mathbf`, `\mathrm`, `\text` preserving spaces), `\overset`/`\underset`, `\underbrace`/
 * `\overbrace`, `\cancel`, `\boxed`, `\not`, and spacing commands. Unknown `\commands` degrade
 * to their bare name and malformed input never throws.
 */

/** A node in the parsed math tree. A "group" `{...}` is represented as a [Row]. */
sealed interface LatexNode

/** An ordered sequence of nodes laid out left-to-right (also used for `{...}` groups). */
data class Row(val children: List<LatexNode>) : LatexNode

/** A run of literal glyph text (a letter, digit, operator, or a command mapped to Unicode). */
data class SymbolRun(val text: String) : LatexNode

/** An explicit horizontal space in em (negative for `\!`). */
data class Space(val widthEm: Double) : LatexNode

/** Applies a [MathFontStyle] to [body] (e.g. `\mathbb{R}`, `\mathbf{v}`, `\text{if }`). */
data class Styled(val style: MathFontStyle, val body: LatexNode) : LatexNode

/** `base^sup` — [sup] drawn smaller and raised. */
data class Superscript(val base: LatexNode, val sup: LatexNode) : LatexNode

/** `base_sub` — [sub] drawn smaller and lowered. */
data class Subscript(val base: LatexNode, val sub: LatexNode) : LatexNode

/** `base^sup_sub` — both scripts on one base. */
data class SubSup(val base: LatexNode, val sub: LatexNode, val sup: LatexNode) : LatexNode

/** `\frac{num}{den}` — [num] over [den] with a rule line between. */
data class Fraction(val num: LatexNode, val den: LatexNode) : LatexNode

/** `\sqrt{radicand}` — a vector radical sign joined to a vinculum over [radicand]. */
data class Sqrt(val radicand: LatexNode) : LatexNode

/** `\sqrt[degree]{radicand}` or Typst `root(degree, radicand)`. */
data class NthRoot(val degree: LatexNode, val radicand: LatexNode) : LatexNode

/** Accent/decoration placed above or below [base] (e.g. `hat`, `tilde`, `overline`, `underline`). */
data class Accent(val base: LatexNode, val mark: String, val below: Boolean = false) : LatexNode

/** Adaptive delimiters around [body] (e.g. Typst `lr(...)`, `\left...\right`). */
data class Delimited(val left: String, val body: LatexNode, val right: String) : LatexNode

/** Grid layout for matrices, column vectors, aligned blocks, and piecewise `cases`. */
data class Matrix(
    val rows: List<List<LatexNode>>,
    val leftDelim: String = "(",
    val rightDelim: String = ")",
) : LatexNode

/** Large operator (`sum`, `prod`, `int`, `lim`) with limits stacked above/below when present. */
data class BigOp(val op: String, val sub: LatexNode? = null, val sup: LatexNode? = null) : LatexNode

/** Content stacked above and/or below [base] (e.g. `\overset`, `\underset`, `\stackrel`). */
data class OverUnder(val base: LatexNode, val over: LatexNode? = null, val under: LatexNode? = null) : LatexNode

/** Horizontal curly brace above or below [body] with optional [label]. */
data class Brace(val body: LatexNode, val label: LatexNode? = null, val below: Boolean = true) : LatexNode

/** Diagonal strike-through cancellation (`\cancel`, Typst `cancel`). */
data class Cancel(val body: LatexNode) : LatexNode

/** Rectangular frame around [body] (`\boxed`). */
data class Boxed(val body: LatexNode) : LatexNode

/** Pure entry point: parse a LaTeX math string into a [LatexNode] tree. Never throws. */
object LatexParser {
    fun parse(src: String): LatexNode =
        LatexParserState(tokenizeLatex(stripOuterMathDelimiters(src, MathFlavor.LATEX))).parseRow()
}

private sealed interface LatexTok {
    data class CharTok(val c: Char) : LatexTok
    data class CommandTok(val name: String) : LatexTok
    data object LBrace : LatexTok
    data object RBrace : LatexTok
    data object Caret : LatexTok
    data object Underscore : LatexTok
    data object Ampersand : LatexTok
    data object RowBreak : LatexTok
}

private fun tokenizeLatex(src: String): List<LatexTok> {
    val out = ArrayList<LatexTok>()
    var i = 0
    while (i < src.length) {
        when (val c = src[i]) {
            '\\' -> i = readLatexCommand(src, i + 1, out)
            '{' -> { out.add(LatexTok.LBrace); i++ }
            '}' -> { out.add(LatexTok.RBrace); i++ }
            '^' -> { out.add(LatexTok.Caret); i++ }
            '_' -> { out.add(LatexTok.Underscore); i++ }
            '&' -> { out.add(LatexTok.Ampersand); i++ }
            ' ', '\t', '\n', '\r' -> {
                // Preserve spaces only inside raw text-reading commands (`\text{...}`) by keeping
                // Space chars out of normal math mode; readTextArg handles raw slices directly.
                i++
            }
            else -> { out.add(LatexTok.CharTok(c)); i++ }
        }
    }
    return out
}

private fun readLatexCommand(src: String, start: Int, out: MutableList<LatexTok>): Int {
    if (start >= src.length) { out.add(LatexTok.CommandTok("")); return start }
    val first = src[start]
    if (first == '\\') {
        out.add(LatexTok.RowBreak)
        return start + 1
    }
    if (!first.isLetter()) {
        out.add(LatexTok.CommandTok(first.toString()))
        return start + 1
    }
    var j = start
    while (j < src.length && src[j].isLetter()) j++
    val name = src.substring(start, j)
    if (name in TEXT_ARG_COMMANDS) {
        val (text, nextIdx) = readRawBracedText(src, j)
        if (text != null) {
            out.add(LatexTok.CommandTok("$name:$text"))
            return nextIdx
        }
    }
    out.add(LatexTok.CommandTok(name))
    return j
}

private val TEXT_ARG_COMMANDS = setOf("text", "textrm", "textsf", "texttt", "textbf", "textit", "mathrm", "operatorname")

/** Read `{...}` verbatim (keeping internal spaces and simple escapes) for text commands. */
private fun readRawBracedText(src: String, startIdx: Int): Pair<String?, Int> {
    var i = startIdx
    while (i < src.length && src[i].isWhitespace()) i++
    if (i < src.length && src[i] == '*') i++ // e.g. \operatorname*{...}
    while (i < src.length && src[i].isWhitespace()) i++
    if (i >= src.length || src[i] != '{') return null to startIdx
    i++
    val sb = StringBuilder()
    var depth = 1
    while (i < src.length && depth > 0) {
        val c = src[i]
        when {
            c == '\\' && i + 1 < src.length -> {
                val n = src[i + 1]
                if (n in setOf('{', '}', '_', '%', '&', '#', '$', ' ')) sb.append(n)
                else sb.append(n)
                i += 2
            }
            c == '{' -> { depth++; sb.append(c); i++ }
            c == '}' -> { depth--; if (depth > 0) sb.append(c); i++ }
            else -> { sb.append(c); i++ }
        }
    }
    return sb.toString() to i
}

private class LatexParserState(private val tokens: List<LatexTok>) {
    private var i = 0

    private fun peek(): LatexTok? = tokens.getOrNull(i)
    private fun advance(): LatexTok? = tokens.getOrNull(i)?.also { i++ }

    fun parseRow(stopAtRight: Boolean = false, stopAtEndEnv: Boolean = false): LatexNode {
        val items = ArrayList<LatexNode>()
        while (true) {
            when (val t = peek()) {
                null, LatexTok.RBrace -> break
                is LatexTok.CommandTok -> when {
                    stopAtRight && t.name == "right" -> break
                    stopAtEndEnv && t.name == "end" -> break
                    else -> parseRowStep(t, items)
                }
                LatexTok.Ampersand, LatexTok.RowBreak -> if (stopAtEndEnv) break else { i++; items.add(SymbolRun(if (t == LatexTok.Ampersand) "&" else "\\\\")) }
                LatexTok.Caret -> { i++; attachScript(items, sup = parseAtom(), sub = null) }
                LatexTok.Underscore -> { i++; attachScript(items, sup = null, sub = parseAtom()) }
                else -> items.add(parseAtom())
            }
        }
        return Row(items)
    }

    private fun parseRowStep(t: LatexTok.CommandTok, items: MutableList<LatexNode>) {
        if (t.name in LatexSymbols.BIG_OPS) {
            i++
            val opText = LatexSymbols.COMMANDS[t.name] ?: t.name
            items.add(BigOp(opText))
        } else {
            items.add(parseAtom())
        }
    }

    private fun parseAtom(): LatexNode = when (val t = advance()) {
        null -> Row(emptyList())
        LatexTok.LBrace -> parseRow().also { expectRBrace() }
        LatexTok.RBrace, LatexTok.Caret, LatexTok.Underscore -> Row(emptyList())
        LatexTok.Ampersand -> SymbolRun("&")
        LatexTok.RowBreak -> SymbolRun("\\\\")
        is LatexTok.CharTok -> SymbolRun(t.c.toString())
        is LatexTok.CommandTok -> parseCommand(t.name)
    }

    private fun parseCommand(name: String): LatexNode {
        // Inline raw text captured directly by tokenizer (`text:hello world`).
        val colon = name.indexOf(':')
        if (colon > 0) {
            val cmd = name.substring(0, colon)
            val txt = name.substring(colon + 1)
            val style = when (cmd) {
                "textbf" -> MathFontStyle.BOLD
                "textit" -> MathFontStyle.ITALIC
                "textsf" -> MathFontStyle.SANS
                "texttt" -> MathFontStyle.MONO
                else -> MathFontStyle.UPRIGHT
            }
            return Styled(style, SymbolRun(txt))
        }
        LatexSymbols.SPACES[name]?.let { return Space(it) }
        return when (name) {
            "frac", "dfrac", "tfrac", "cfrac" -> Fraction(parseAtom(), parseAtom())
            "binom", "dbinom", "tbinom" -> Matrix(listOf(listOf(parseAtom()), listOf(parseAtom())), "(", ")")
            "sqrt" -> parseSqrt()
            "left" -> parseLeftRight()
            "right" -> { readDelimiter(); Row(emptyList()) }
            "begin" -> parseEnvironment()
            "end" -> { readRawNameGroup(); Row(emptyList()) }
            "hat", "widehat" -> Accent(parseAtom(), "^")
            "tilde", "widetilde" -> Accent(parseAtom(), "~")
            "bar", "overline" -> Accent(parseAtom(), "__overline__")
            "underline" -> Accent(parseAtom(), "__underline__", below = true)
            "vec", "overrightarrow" -> Accent(parseAtom(), "→")
            "dot" -> Accent(parseAtom(), "·")
            "ddot" -> Accent(parseAtom(), "··")
            "dddot" -> Accent(parseAtom(), "···")
            "overset", "stackrel" -> { val over = parseAtom(); OverUnder(parseAtom(), over = over) }
            "underset" -> { val under = parseAtom(); OverUnder(parseAtom(), under = under) }
            "underbrace" -> Brace(parseAtom(), label = readOptionalScript('_'), below = true)
            "overbrace" -> Brace(parseAtom(), label = readOptionalScript('^'), below = false)
            "cancel", "bcancel", "xcancel" -> Cancel(parseAtom())
            "boxed" -> Boxed(parseAtom())
            "mathbb" -> Styled(MathFontStyle.BLACKBOARD, parseAtom())
            "mathcal" -> Styled(MathFontStyle.CALLIGRAPHIC, parseAtom())
            "mathfrak" -> Styled(MathFontStyle.FRAKTUR, parseAtom())
            "mathbf", "textbf" -> Styled(MathFontStyle.BOLD, parseAtom())
            "boldsymbol", "bm" -> Styled(MathFontStyle.BOLD_ITALIC, parseAtom())
            "mathit", "textit" -> Styled(MathFontStyle.ITALIC, parseAtom())
            "mathsf", "textsf" -> Styled(MathFontStyle.SANS, parseAtom())
            "mathtt", "texttt" -> Styled(MathFontStyle.MONO, parseAtom())
            "mathrm", "text", "textrm", "operatorname" -> Styled(MathFontStyle.UPRIGHT, parseAtom())
            "xrightarrow" -> OverUnder(SymbolRun("⟶"), over = parseAtom())
            "xleftarrow" -> OverUnder(SymbolRun("⟵"), over = parseAtom())
            "color", "textcolor" -> { readRawNameGroup(); parseAtom() }
            "not" -> parseNot()
            "limits", "nolimits", "displaystyle", "textstyle", "scriptstyle" -> Row(emptyList())
            else -> when {
                name in LatexSymbols.BIG_OPS -> BigOp(LatexSymbols.COMMANDS[name] ?: name)
                name in MATH_FUNCTIONS -> Styled(MathFontStyle.UPRIGHT, SymbolRun(name))
                else -> SymbolRun(LatexSymbols.COMMANDS[name] ?: name)
            }
        }
    }

    private fun parseSqrt(): LatexNode {
        if (peek() == LatexTok.CharTok('[')) {
            i++
            val idxNodes = ArrayList<LatexNode>()
            while (peek() != null && peek() != LatexTok.CharTok(']')) idxNodes += parseAtom()
            if (peek() == LatexTok.CharTok(']')) i++
            return NthRoot(Row(idxNodes), parseAtom())
        }
        return Sqrt(parseAtom())
    }

    private fun parseLeftRight(): LatexNode {
        val left = readDelimiter()
        val body = parseRow(stopAtRight = true)
        val right = if ((peek() as? LatexTok.CommandTok)?.name == "right") {
            i++
            readDelimiter()
        } else ""
        return Delimited(left, body, right)
    }

    private fun readDelimiter(): String = when (val t = advance()) {
        null -> ""
        is LatexTok.CharTok -> if (t.c == '.') "" else t.c.toString()
        is LatexTok.CommandTok -> LatexSymbols.DELIM_COMMANDS[t.name] ?: LatexSymbols.COMMANDS[t.name] ?: t.name
        else -> ""
    }

    private fun parseEnvironment(): LatexNode {
        val env = readRawNameGroup()
        val (leftDelim, rightDelim) = LatexSymbols.MATRIX_ENVS[env] ?: ("" to "")
        if (env == "array" && peek() == LatexTok.LBrace) readRawNameGroup()
        val rows = ArrayList<List<LatexNode>>()
        var row = ArrayList<LatexNode>()
        var cell = ArrayList<LatexNode>()
        while (true) {
            val t = peek() ?: break
            if (t is LatexTok.CommandTok && t.name == "end") {
                i++
                readRawNameGroup()
                break
            }
            when (t) {
                LatexTok.Ampersand -> { i++; row += Row(cell); cell = ArrayList() }
                LatexTok.RowBreak -> {
                    i++
                    skipOptionalBracket()
                    row += Row(cell); cell = ArrayList()
                    rows += row; row = ArrayList()
                }
                LatexTok.Caret -> { i++; attachScript(cell, sup = parseAtom(), sub = null) }
                LatexTok.Underscore -> { i++; attachScript(cell, sup = null, sub = parseAtom()) }
                else -> parseRowStepOrAtom(t, cell)
            }
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row += Row(cell)
            rows += row
        }
        return if (env in LatexSymbols.MATRIX_ENVS) {
            Matrix(rows, leftDelim, rightDelim)
        } else {
            Matrix(rows, "", "")
        }
    }

    private fun parseRowStepOrAtom(t: LatexTok, target: MutableList<LatexNode>) {
        if (t is LatexTok.CommandTok) parseRowStep(t, target) else target.add(parseAtom())
    }

    private fun readRawNameGroup(): String {
        if (peek() != LatexTok.LBrace) return ""
        i++
        val sb = StringBuilder()
        while (peek() != null && peek() != LatexTok.RBrace) {
            when (val t = advance()) {
                is LatexTok.CharTok -> sb.append(t.c)
                is LatexTok.CommandTok -> sb.append(t.name)
                else -> Unit
            }
        }
        expectRBrace()
        return sb.toString().trim()
    }

    private fun skipOptionalBracket() {
        if (peek() != LatexTok.CharTok('[')) return
        i++
        while (peek() != null && peek() != LatexTok.CharTok(']')) i++
        if (peek() == LatexTok.CharTok(']')) i++
    }

    private fun readOptionalScript(marker: Char): LatexNode? {
        val want = if (marker == '_') LatexTok.Underscore else LatexTok.Caret
        if (peek() != want) return null
        i++
        return parseAtom()
    }

    private fun parseNot(): LatexNode {
        val next = parseAtom()
        if (next is SymbolRun) LatexSymbols.NEGATED[next.text]?.let { return SymbolRun(it) }
        return Row(listOf(SymbolRun("¬"), next))
    }

    private fun expectRBrace() { if (peek() == LatexTok.RBrace) i++ }

    private fun attachScript(items: MutableList<LatexNode>, sup: LatexNode?, sub: LatexNode?) {
        val base = if (items.isEmpty()) Row(emptyList()) else items.removeAt(items.size - 1)
        items.add(mergeScript(base, sup, sub))
    }
}

private fun mergeScript(base: LatexNode, sup: LatexNode?, sub: LatexNode?): LatexNode = when {
    base is BigOp -> base.copy(sub = sub ?: base.sub, sup = sup ?: base.sup)
    base is Superscript && sub != null -> SubSup(base.base, sub, base.sup)
    base is Subscript && sup != null -> SubSup(base.base, base.sub, sup)
    sup != null -> Superscript(base, sup)
    sub != null -> Subscript(base, sub)
    else -> base
}
