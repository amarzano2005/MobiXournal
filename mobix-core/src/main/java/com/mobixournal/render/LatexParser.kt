package com.mobixournal.render

import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathFlavor

/**
 * Pure-Kotlin, best-effort **LaTeX math** parser compiling into the shared [LatexNode] tree
 * consumed by [LatexLayout], Android's `LatexRenderer`, Desktop's `TexPainter`, [PdfPagePlan],
 * and [PageSvgWriter]. Never throws on malformed input.
 */

/** A node in the parsed math tree. A "group" `{...}` is represented as a [Row]. */
sealed interface LatexNode

/** An ordered sequence of nodes laid out left-to-right (also used for `{...}` groups). */
data class Row(val children: List<LatexNode>) : LatexNode

/** A run of literal glyph text (a letter, digit, operator, or a command mapped to Unicode). */
data class SymbolRun(val text: String) : LatexNode

/** An explicit horizontal space in em (negative for `\!`). */
data class Space(val widthEm: Double) : LatexNode

/** Applies a [MathFontStyle] to [body]. [isTextRun] true uses Liberation prose fonts instead of STIX. */
data class Styled(val style: MathFontStyle, val body: LatexNode, val isTextRun: Boolean = false) : LatexNode

/** Overrides the ink colour for [body] (`\color`, `\textcolor`, Typst `text(fill:)`). */
data class Colored(val colorArgb: Int, val body: LatexNode) : LatexNode

/** `base^sup` — [sup] drawn smaller and raised. */
data class Superscript(val base: LatexNode, val sup: LatexNode) : LatexNode

/** `base_sub` — [sub] drawn smaller and lowered. */
data class Subscript(val base: LatexNode, val sub: LatexNode) : LatexNode

/** `base^sup_sub` — both scripts vertically stacked at the same x on one base. */
data class SubSup(val base: LatexNode, val sub: LatexNode, val sup: LatexNode) : LatexNode

/** `\frac{num}{den}` — [num] over [den] with a rule line between. */
data class Fraction(val num: LatexNode, val den: LatexNode) : LatexNode

/** `\sqrt{radicand}` — a vector radical sign joined to a vinculum over [radicand]. */
data class Sqrt(val radicand: LatexNode) : LatexNode

/** `\sqrt[degree]{radicand}` or Typst `root(degree, radicand)`. */
data class NthRoot(val degree: LatexNode, val radicand: LatexNode) : LatexNode

/** Accent/decoration placed above or below [base]. */
data class Accent(val base: LatexNode, val mark: String, val below: Boolean = false) : LatexNode

/** Adaptive delimiters around [body] (e.g. Typst `lr(...)`, `\left...\right`). */
data class Delimited(val left: String, val body: LatexNode, val right: String) : LatexNode

/** Explicitly sized delimiter (`\big`, `\Big`, `\bigg`, `\Bigg`, `\middle`). */
data class ScaledDelim(val delim: String, val scale: Double) : LatexNode

/** Grid layout for matrices, column vectors, aligned blocks, arrays, and piecewise `cases`. */
data class Matrix(
    val rows: List<List<LatexNode>>,
    val leftDelim: String = "(",
    val rightDelim: String = ")",
    val colAligns: List<MathAlign> = emptyList(),
    val vRules: Set<Int> = emptySet(),
    val hRules: Set<Int> = emptySet(),
) : LatexNode

/** Limit placement policy for [BigOp]. */
enum class LimitsMode { AUTO, STACKED, SIDE }

/** Large operator (`sum`, `prod`, `int`, `lim`) with limits stacked or placed alongside. */
data class BigOp(
    val op: String,
    val sub: LatexNode? = null,
    val sup: LatexNode? = null,
    val limitsMode: LimitsMode = LimitsMode.AUTO,
) : LatexNode

/** Content stacked above and/or below [base] (e.g. `\overset`, `\underset`, `\stackrel`). */
data class OverUnder(val base: LatexNode, val over: LatexNode? = null, val under: LatexNode? = null) : LatexNode

/** Horizontal curly brace above or below [body] with optional [label]. */
data class Brace(val body: LatexNode, val label: LatexNode? = null, val below: Boolean = true) : LatexNode

/** Diagonal strike-through style (`\cancel`, `\bcancel`, `\xcancel`). */
enum class CancelStyle { UP, DOWN, CROSS }

/** Strike-through cancellation (`\cancel`, `\bcancel`, `\xcancel`, Typst `cancel`). */
data class Cancel(val body: LatexNode, val style: CancelStyle = CancelStyle.UP) : LatexNode

/** Rectangular frame around [body] (`\boxed`, Typst `box`/`boxed`). */
data class Boxed(val body: LatexNode) : LatexNode

/** Invisible layout spacer reserving [body]'s width and/or height (`\phantom`, `\hphantom`, `\vphantom`). */
data class Phantom(val body: LatexNode, val keepWidth: Boolean = true, val keepHeight: Boolean = true) : LatexNode

/** Pure entry point: parse a LaTeX math string into a [LatexNode] tree. Never throws. */
object LatexParser {
    fun parse(src: String): LatexNode =
        LatexParserState(tokenizeLatex(stripOuterMathDelimiters(src, MathFlavor.LATEX))).parseTopLevel()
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
            ' ', '\t', '\n', '\r' -> i++
            else -> { out.add(LatexTok.CharTok(c)); i++ }
        }
    }
    return out
}

private fun readLatexCommand(src: String, start: Int, out: MutableList<LatexTok>): Int {
    if (start >= src.length) { out.add(LatexTok.CommandTok("")); return start }
    val first = src[start]
    if (first == '\\') { out.add(LatexTok.RowBreak); return start + 1 }
    if (!first.isLetter()) { out.add(LatexTok.CommandTok(first.toString())); return start + 1 }
    var j = start
    while (j < src.length && src[j].isLetter()) j++
    var name = src.substring(start, j)
    if (j < src.length && src[j] == '*' && (name == "dv" || name == "pdv" || name == "align" || name == "gather")) {
        name += "*"
        j++
    }
    if (name in RAW_ARG_COMMANDS) {
        val (text, nextIdx) = readRawBracedText(src, j)
        if (text != null) {
            out.add(LatexTok.CommandTok("$name:$text"))
            return nextIdx
        }
    }
    out.add(LatexTok.CommandTok(name))
    return j
}

private val RAW_ARG_COMMANDS = setOf("text", "textrm", "textsf", "texttt", "textbf", "textit", "mathrm", "operatorname", "ce")

private fun readRawBracedText(src: String, startIdx: Int): Pair<String?, Int> {
    var i = startIdx
    while (i < src.length && src[i].isWhitespace()) i++
    if (i < src.length && src[i] == '*') i++
    while (i < src.length && src[i].isWhitespace()) i++
    if (i >= src.length || src[i] != '{') return null to startIdx
    i++
    val sb = StringBuilder()
    var depth = 1
    while (i < src.length && depth > 0) {
        val c = src[i]
        when {
            c == '\\' && i + 1 < src.length -> { sb.append(src[i + 1]); i += 2 }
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

    fun parseTopLevel(): LatexNode {
        val rows = ArrayList<List<LatexNode>>()
        var row = ArrayList<LatexNode>()
        var cell = ArrayList<LatexNode>()
        while (peek() != null) {
            when (val t = peek()!!) {
                LatexTok.RowBreak -> {
                    i++; skipOptionalBracket()
                    row += Row(cell); cell = ArrayList()
                    rows += row; row = ArrayList()
                }
                LatexTok.Ampersand -> {
                    i++; row += Row(cell); cell = ArrayList()
                }
                LatexTok.Caret -> { i++; attachScript(cell, sup = parseAtom(), sub = null) }
                LatexTok.Underscore -> { i++; attachScript(cell, sup = null, sub = parseAtom()) }
                else -> parseRowStepOrAtom(t, cell)
            }
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += Row(cell); rows += row }
        return if (rows.isEmpty()) Row(emptyList()) else LatexMacros.wrapMultilineRows(rows)
    }

    fun parseRow(stopAtRight: Boolean = false, stopAtEndEnv: Boolean = false): LatexNode {
        val items = ArrayList<LatexNode>()
        while (true) {
            when (val t = peek()) {
                null, LatexTok.RBrace -> break
                is LatexTok.CommandTok -> when {
                    stopAtRight && t.name == "right" -> break
                    stopAtEndEnv && t.name == "end" -> break
                    t.name == "limits" -> { i++; setLastLimitsMode(items, LimitsMode.STACKED) }
                    t.name == "nolimits" -> { i++; setLastLimitsMode(items, LimitsMode.SIDE) }
                    else -> parseRowStep(t, items)
                }
                LatexTok.Ampersand, LatexTok.RowBreak -> {
                    if (stopAtEndEnv) break
                    i++; items.add(SymbolRun(if (t == LatexTok.Ampersand) "&" else "\\\\"))
                }
                LatexTok.Caret -> { i++; attachScript(items, sup = parseAtom(), sub = null) }
                LatexTok.Underscore -> { i++; attachScript(items, sup = null, sub = parseAtom()) }
                else -> items.add(parseAtom())
            }
        }
        return Row(items)
    }

    private fun setLastLimitsMode(items: MutableList<LatexNode>, mode: LimitsMode) {
        val last = items.lastOrNull()
        if (last is BigOp) items[items.size - 1] = last.copy(limitsMode = mode)
    }

    private fun parseRowStep(t: LatexTok.CommandTok, items: MutableList<LatexNode>) {
        if (t.name in LatexSymbols.BIG_OPS) {
            i++
            items.add(BigOp(LatexSymbols.COMMANDS[t.name] ?: t.name))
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
        val colon = name.indexOf(':')
        if (colon > 0) return parseRawCommand(name.substring(0, colon), name.substring(colon + 1))
        LatexSymbols.SPACES[name]?.let { return Space(it) }
        return when (name) {
            "frac", "dfrac", "tfrac", "cfrac" -> Fraction(parseAtom(), parseAtom())
            "binom", "dbinom", "tbinom" -> Matrix(listOf(listOf(parseAtom()), listOf(parseAtom())), "(", ")")
            "sqrt" -> parseSqrt()
            "left" -> parseLeftRight()
            "right" -> { readDelimiter(); Row(emptyList()) }
            "middle" -> ScaledDelim(readDelimiter(), 1.55)
            "big", "bigl", "bigr", "bigm" -> ScaledDelim(readDelimiter(), 1.25)
            "Big", "Bigl", "Bigr", "Bigm" -> ScaledDelim(readDelimiter(), 1.55)
            "bigg", "biggl", "biggr", "biggm" -> ScaledDelim(readDelimiter(), 1.85)
            "Bigg", "Biggl", "Biggr", "Biggm" -> ScaledDelim(readDelimiter(), 2.15)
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
            "substack" -> parseSubstack()
            "cancel" -> Cancel(parseAtom(), CancelStyle.UP)
            "bcancel" -> Cancel(parseAtom(), CancelStyle.DOWN)
            "xcancel" -> Cancel(parseAtom(), CancelStyle.CROSS)
            "boxed" -> Boxed(parseAtom())
            "phantom" -> Phantom(parseAtom(), keepWidth = true, keepHeight = true)
            "hphantom" -> Phantom(parseAtom(), keepWidth = true, keepHeight = false)
            "vphantom" -> Phantom(parseAtom(), keepWidth = false, keepHeight = true)
            "bra" -> Delimited("⟨", parseAtom(), "|")
            "ket" -> Delimited("|", parseAtom(), "⟩")
            "braket" -> parseBraket()
            "dv", "dv*" -> parseDerivative(partial = false)
            "pdv", "pdv*" -> parseDerivative(partial = true)
            "color" -> parseColorCommand(scopeRest = true)
            "textcolor" -> parseColorCommand(scopeRest = false)
            "mathbb" -> Styled(MathFontStyle.BLACKBOARD, parseAtom())
            "mathcal" -> Styled(MathFontStyle.CALLIGRAPHIC, parseAtom())
            "mathfrak" -> Styled(MathFontStyle.FRAKTUR, parseAtom())
            "mathbf", "textbf" -> Styled(MathFontStyle.BOLD, parseAtom(), isTextRun = name == "textbf")
            "boldsymbol", "bm" -> Styled(MathFontStyle.BOLD_ITALIC, parseAtom())
            "mathit", "textit" -> Styled(MathFontStyle.ITALIC, parseAtom(), isTextRun = name == "textit")
            "mathsf", "textsf" -> Styled(MathFontStyle.SANS, parseAtom(), isTextRun = name == "textsf")
            "mathtt", "texttt" -> Styled(MathFontStyle.MONO, parseAtom(), isTextRun = name == "texttt")
            "mathrm", "text", "textrm", "operatorname" -> Styled(MathFontStyle.UPRIGHT, parseAtom(), isTextRun = name != "mathrm")
            "xrightarrow" -> OverUnder(SymbolRun("⟶"), over = parseAtom())
            "xleftarrow" -> OverUnder(SymbolRun("⟵"), over = parseAtom())
            "not" -> parseNot()
            "limits", "nolimits", "displaystyle", "textstyle", "scriptstyle" -> Row(emptyList())
            else -> when {
                name in LatexSymbols.BIG_OPS -> BigOp(LatexSymbols.COMMANDS[name] ?: name)
                name in MATH_FUNCTIONS -> Styled(MathFontStyle.UPRIGHT, SymbolRun(name))
                else -> SymbolRun(LatexSymbols.COMMANDS[name] ?: name)
            }
        }
    }

    private fun parseRawCommand(cmd: String, txt: String): LatexNode {
        if (cmd == "ce") return LatexMacros.parseChemistry(txt)
        val style = when (cmd) {
            "textbf" -> MathFontStyle.BOLD
            "textit" -> MathFontStyle.ITALIC
            "textsf" -> MathFontStyle.SANS
            "texttt" -> MathFontStyle.MONO
            else -> MathFontStyle.UPRIGHT
        }
        return Styled(style, SymbolRun(txt), isTextRun = cmd != "mathrm")
    }

    private fun parseColorCommand(scopeRest: Boolean): LatexNode {
        val raw = readRawNameGroup()
        val argb = LatexMacros.parseColor(raw)
        val body = if (scopeRest) parseRow(stopAtRight = true, stopAtEndEnv = true) else parseAtom()
        return if (argb != null) Colored(argb, body) else body
    }

    private fun parseSubstack(): LatexNode {
        if (peek() != LatexTok.LBrace) return parseAtom()
        i++
        val rows = ArrayList<List<LatexNode>>()
        var cell = ArrayList<LatexNode>()
        while (peek() != null && peek() != LatexTok.RBrace) {
            val t = peek()!!
            if (t == LatexTok.RowBreak) { i++; rows += listOf(Row(cell)); cell = ArrayList() }
            else if (t == LatexTok.Caret) { i++; attachScript(cell, sup = parseAtom(), sub = null) }
            else if (t == LatexTok.Underscore) { i++; attachScript(cell, sup = null, sub = parseAtom()) }
            else parseRowStepOrAtom(t, cell)
        }
        expectRBrace()
        if (cell.isNotEmpty()) rows += listOf(Row(cell))
        return Matrix(rows, "", "", List(1) { MathAlign.CENTER })
    }

    private fun parseBraket(): LatexNode {
        val inner = parseAtom()
        val parts = if (inner is Row) inner.children else listOf(inner)
        val barIdx = parts.indexOfFirst { it is SymbolRun && it.text == "|" }
        if (barIdx < 0) return Delimited("⟨", inner, "⟩")
        val left = Row(parts.subList(0, barIdx))
        val right = Row(parts.subList(barIdx + 1, parts.size))
        return Delimited("⟨", Row(listOf(left, Space(0.1), ScaledDelim("|", 1.15), Space(0.1), right)), "⟩")
    }

    private fun parseDerivative(partial: Boolean): LatexNode {
        val order = readOptionalBracketNode()
        val first = parseAtom()
        val second = if (peek() == LatexTok.LBrace || peek() is LatexTok.CharTok || peek() is LatexTok.CommandTok) {
            parseAtom()
        } else null
        return if (second != null) LatexMacros.derivative(partial, first, second, order)
        else LatexMacros.derivative(partial, Row(emptyList()), first, order)
    }

    private fun readOptionalBracketNode(): LatexNode? {
        if (peek() != LatexTok.CharTok('[')) return null
        i++
        val items = ArrayList<LatexNode>()
        while (peek() != null && peek() != LatexTok.CharTok(']')) items += parseAtom()
        if (peek() == LatexTok.CharTok(']')) i++
        return Row(items)
    }

    private fun parseSqrt(): LatexNode {
        val deg = readOptionalBracketNode()
        return if (deg != null) NthRoot(deg, parseAtom()) else Sqrt(parseAtom())
    }

    private fun parseLeftRight(): LatexNode {
        val left = readDelimiter()
        val body = parseRow(stopAtRight = true)
        val right = if ((peek() as? LatexTok.CommandTok)?.name == "right") { i++; readDelimiter() } else ""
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
        var aligns = emptyList<MathAlign>()
        var vRules = emptySet<Int>()
        if (env == "array" && peek() == LatexTok.LBrace) {
            val parsed = LatexMacros.parseArraySpec(readRawNameGroup())
            aligns = parsed.first; vRules = parsed.second
        }
        val rows = ArrayList<List<LatexNode>>()
        val hRules = LinkedHashSet<Int>()
        var row = ArrayList<LatexNode>()
        var cell = ArrayList<LatexNode>()
        while (true) {
            val t = peek() ?: break
            if (t is LatexTok.CommandTok && t.name == "end") { i++; readRawNameGroup(); break }
            if (t is LatexTok.CommandTok && t.name == "hline") { i++; hRules += rows.size; continue }
            when (t) {
                LatexTok.Ampersand -> { i++; row += Row(cell); cell = ArrayList() }
                LatexTok.RowBreak -> {
                    i++; skipOptionalBracket()
                    row += Row(cell); cell = ArrayList()
                    rows += row; row = ArrayList()
                }
                LatexTok.Caret -> { i++; attachScript(cell, sup = parseAtom(), sub = null) }
                LatexTok.Underscore -> { i++; attachScript(cell, sup = null, sub = parseAtom()) }
                else -> parseRowStepOrAtom(t, cell)
            }
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += Row(cell); rows += row }
        val cols = rows.maxOfOrNull { it.size } ?: 1
        val finalAligns = aligns.ifEmpty { LatexMacros.defaultEnvAligns(env, cols) }
        return if (env in LatexSymbols.MATRIX_ENVS) Matrix(rows, leftDelim, rightDelim, finalAligns, vRules, hRules)
        else Matrix(rows, "", "", finalAligns, vRules, hRules)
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
        i++; return parseAtom()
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
