package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor

/** Syntax token categories shared by Desktop and Android formula editors. */
enum class MathTokenKind { COMMAND, DELIMITER, SCRIPT, NUMBER, TEXT }

/** One highlighted range inside a formula source buffer (`start` inclusive, `end` exclusive). */
data class MathHighlightSpan(val start: Int, val end: Int, val kind: MathTokenKind)

/** One contextual autocomplete entry for LaTeX or Typst. */
data class MathCompletion(
    val insertText: String,
    val label: String,
    val glyph: String,
    val description: String,
)

/** Result of applying an autocomplete suggestion or Tab-stop template. */
data class MathEditResult(val text: String, val cursorStart: Int, val cursorEnd: Int)

/**
 * Pure-Kotlin authoring helpers shared by Android and Desktop formula editors:
 * syntax highlighting, matching bracket detection, bracket auto-pairing, multi-slot Tab-stops,
 * and contextual autocomplete.
 */
object MathAuthoring {

    private val OPEN_TO_CLOSE = mapOf('{' to '}', '(' to ')', '[' to ']')
    private val CLOSE_TO_OPEN = mapOf('}' to '{', ')' to '(', ']' to '[')

    /** Tokenize [source] into non-overlapping [MathHighlightSpan]s for editor coloring. */
    fun tokenizeHighlight(source: String, flavor: MathFlavor): List<MathHighlightSpan> {
        val spans = ArrayList<MathHighlightSpan>()
        var i = 0
        while (i < source.length) {
            val ch = source[i]
            when {
                flavor == MathFlavor.LATEX && ch == '\\' -> {
                    var j = i + 1
                    if (j < source.length && source[j].isLetter()) {
                        while (j < source.length && source[j].isLetter()) j++
                    } else if (j < source.length) j++
                    spans += MathHighlightSpan(i, j, MathTokenKind.COMMAND)
                    i = j
                }
                flavor == MathFlavor.TYPST && ch == '"' -> {
                    var j = i + 1
                    while (j < source.length && source[j] != '"') j++
                    if (j < source.length) j++
                    spans += MathHighlightSpan(i, j, MathTokenKind.TEXT)
                    i = j
                }
                flavor == MathFlavor.TYPST && ch.isLetter() -> {
                    var j = i
                    while (j < source.length && (source[j].isLetterOrDigit() || source[j] == '.')) j++
                    val word = source.substring(i, j)
                    if (word in TypstMathSymbols.SYMBOLS || word in MATH_FUNCTIONS || word in TYPST_KEYWORDS) {
                        spans += MathHighlightSpan(i, j, MathTokenKind.COMMAND)
                    }
                    i = j
                }
                ch in "{}()[]" -> { spans += MathHighlightSpan(i, i + 1, MathTokenKind.DELIMITER); i++ }
                ch in "^_&" -> { spans += MathHighlightSpan(i, i + 1, MathTokenKind.SCRIPT); i++ }
                ch.isDigit() -> {
                    var j = i
                    while (j < source.length && (source[j].isDigit() || source[j] == '.')) j++
                    spans += MathHighlightSpan(i, j, MathTokenKind.NUMBER)
                    i = j
                }
                else -> i++
            }
        }
        return spans
    }

    /** Find the matching bracket indices around [cursor], or null when not adjacent to a bracket. */
    fun matchingDelimiterPair(source: String, cursor: Int, flavor: MathFlavor): Pair<Int, Int>? {
        val candidates = listOf(cursor - 1, cursor).filter { it in source.indices }
        for (idx in candidates) {
            val ch = source[idx]
            if (flavor == MathFlavor.LATEX && idx > 0 && source[idx - 1] == '\\') continue
            OPEN_TO_CLOSE[ch]?.let { close ->
                findForward(source, idx, ch, close, flavor)?.let { return idx to it }
            }
            CLOSE_TO_OPEN[ch]?.let { open ->
                findBackward(source, idx, open, ch, flavor)?.let { return it to idx }
            }
        }
        return null
    }

    /** Auto-close typed delimiters, skip closing delimiters on overtype, or erase empty pairs. */
    fun applyAutoPair(prev: String, next: String, nextCursor: Int, flavor: MathFlavor): MathEditResult? {
        if (next.length == prev.length + 1 && nextCursor in 1..next.length) {
            val inserted = next[nextCursor - 1]
            if (flavor == MathFlavor.LATEX && nextCursor >= 2 && next[nextCursor - 2] == '\\') return null
            // Skip over an already-present closing delimiter
            if (inserted in CLOSE_TO_OPEN && nextCursor < next.length && next[nextCursor] == inserted) {
                val collapsed = next.removeRange(nextCursor - 1, nextCursor)
                return MathEditResult(collapsed, nextCursor, nextCursor)
            }
            OPEN_TO_CLOSE[inserted]?.let { close ->
                val paired = next.substring(0, nextCursor) + close + next.substring(nextCursor)
                return MathEditResult(paired, nextCursor, nextCursor)
            }
        }
        return null
    }

    /** Return contextual completions matching the token immediately before [cursor]. */
    fun completions(source: String, cursor: Int, flavor: MathFlavor, limit: Int = 8): List<MathCompletion> {
        val prefixInfo = tokenBeforeCursor(source, cursor, flavor) ?: return emptyList()
        val query = prefixInfo.query.lowercase()
        val catalog = if (flavor == MathFlavor.LATEX) LATEX_COMPLETIONS else TYPST_COMPLETIONS
        val starts = catalog.filter { it.label.lowercase().startsWith(query) }
        val contains = if (starts.size >= limit) emptyList() else catalog.filter {
            !it.label.lowercase().startsWith(query) && it.label.lowercase().contains(query)
        }
        return (starts + contains).take(limit)
    }

    /** Apply [completion] replacing the active prefix token before [cursor]. */
    fun applyCompletion(source: String, cursor: Int, completion: MathCompletion, flavor: MathFlavor): MathEditResult {
        val info = tokenBeforeCursor(source, cursor, flavor)
        val start = info?.start ?: cursor.coerceIn(0, source.length)
        val end = cursor.coerceIn(start, source.length)
        val res = insertMathTemplate(source.removeRange(start, end), start, start, completion.insertText)
        return MathEditResult(res.text, res.cursorStart, res.cursorEnd)
    }

    /**
     * Find the next editable placeholder slot inside [source] (`{}` / `()` / `[]` empty pairs,
     * `|` markers, or `&` cells) starting from [cursor]. Used by `Tab`/`Shift+Tab` and `⇥ Next`.
     */
    fun jumpToNextSlot(source: String, cursor: Int, reverse: Boolean = false): Int? {
        val slots = ArrayList<Int>()
        var i = 0
        while (i < source.length) {
            if (i + 1 < source.length && ((source[i] == '{' && source[i + 1] == '}') ||
                    (source[i] == '(' && source[i + 1] == ')') ||
                    (source[i] == '[' && source[i + 1] == ']'))) {
                slots += i + 1; i += 2; continue
            }
            if (source[i] == '|' && (i == 0 || source[i - 1] != '\\')) {
                slots += i; i++; continue
            }
            i++
        }
        if (slots.isEmpty()) return null
        return if (reverse) {
            slots.lastOrNull { it < cursor } ?: slots.last()
        } else {
            slots.firstOrNull { it > cursor } ?: slots.first()
        }
    }

    private data class PrefixToken(val start: Int, val query: String)

    private fun tokenBeforeCursor(source: String, cursor: Int, flavor: MathFlavor): PrefixToken? {
        val end = cursor.coerceIn(0, source.length)
        if (end == 0) return null
        var start = end
        while (start > 0 && (source[start - 1].isLetter() || (flavor == MathFlavor.TYPST && source[start - 1] == '.'))) {
            start--
        }
        if (flavor == MathFlavor.LATEX) {
            if (start == 0 || source[start - 1] != '\\') return null
            return PrefixToken(start - 1, source.substring(start, end))
        }
        val query = source.substring(start, end)
        return if (query.isEmpty()) null else PrefixToken(start, query)
    }

    private fun findForward(src: String, start: Int, open: Char, close: Char, flavor: MathFlavor): Int? {
        var depth = 0
        var i = start
        while (i < src.length) {
            if (flavor == MathFlavor.LATEX && src[i] == '\\') { i += 2; continue }
            when (src[i]) {
                open -> depth++
                close -> { depth--; if (depth == 0) return i }
            }
            i++
        }
        return null
    }

    private fun findBackward(src: String, start: Int, open: Char, close: Char, flavor: MathFlavor): Int? {
        var depth = 0
        var i = start
        while (i >= 0) {
            if (flavor == MathFlavor.LATEX && i > 0 && src[i - 1] == '\\') { i -= 2; continue }
            when (src[i]) {
                close -> depth++
                open -> { depth--; if (depth == 0) return i }
            }
            i--
        }
        return null
    }

    private val TYPST_KEYWORDS = setOf(
        "frac", "binom", "sqrt", "root", "mat", "vec", "cases", "lr", "abs", "norm", "floor", "ceil",
        "hat", "tilde", "bar", "overline", "underline", "arrow", "dot", "ddot", "box", "boxed",
        "cancel", "underbrace", "overbrace", "bold", "italic", "upright", "sans", "mono", "bb", "cal",
        "frak", "text", "limits", "scripts", "display", "inline", "op",
    )

    private val LATEX_COMPLETIONS: List<MathCompletion> by lazy {
        buildList {
            add(MathCompletion("\\frac{|}{}", "\\frac", "a/b", "Fraction"))
            add(MathCompletion("\\sqrt{|}", "\\sqrt", "√", "Square root"))
            add(MathCompletion("\\int_{a}^{b} | \\, dx", "\\int", "∫", "Integral"))
            add(MathCompletion("\\sum_{i=1}^{n} |", "\\sum", "∑", "Summation"))
            add(MathCompletion("\\prod_{i=1}^{n} |", "\\prod", "∏", "Product"))
            add(MathCompletion("\\lim_{x \\to 0} |", "\\lim", "lim", "Limit"))
            add(MathCompletion("\\begin{bmatrix} | & b \\\\ c & d \\end{bmatrix}", "\\begin{bmatrix}", "[M]", "Bracket matrix"))
            add(MathCompletion("\\begin{pmatrix} | & b \\\\ c & d \\end{pmatrix}", "\\begin{pmatrix}", "(M)", "Paren matrix"))
            add(MathCompletion("\\begin{cases} |, & x \\ge 0 \\\\ -x, & x < 0 \\end{cases}", "\\begin{cases}", "{", "Piecewise cases"))
            add(MathCompletion("\\begin{aligned} | &= b \\\\ &= c \\end{aligned}", "\\begin{aligned}", "≡", "Aligned lines"))
            add(MathCompletion("\\boxed{|}", "\\boxed", "□", "Boxed formula"))
            add(MathCompletion("\\cancel{|}", "\\cancel", "╱", "Cancel slash"))
            add(MathCompletion("\\bcancel{|}", "\\bcancel", "╲", "Back cancel"))
            add(MathCompletion("\\xcancel{|}", "\\xcancel", "╳", "Cross cancel"))
            add(MathCompletion("\\textcolor{red}{|}", "\\textcolor", "A", "Coloured math"))
            add(MathCompletion("\\ce{|}", "\\ce", "H₂O", "Chemistry"))
            add(MathCompletion("\\bra{|}", "\\bra", "⟨|", "Dirac bra"))
            add(MathCompletion("\\ket{|}", "\\ket", "|⟩", "Dirac ket"))
            add(MathCompletion("\\vec{|}", "\\vec", "v⃗", "Vector arrow"))
            add(MathCompletion("\\hat{|}", "\\hat", "x̂", "Hat accent"))
            add(MathCompletion("\\mathbb{|}", "\\mathbb", "ℝ", "Blackboard bold"))
            add(MathCompletion("\\mathcal{|}", "\\mathcal", "𝒞", "Calligraphic"))
            for ((cmd, glyph) in LatexSymbols.COMMANDS) {
                if (cmd.all(Char::isLetter) && cmd.length >= 2) {
                    add(MathCompletion("\\$cmd", "\\$cmd", glyph, "Symbol"))
                }
            }
        }
    }

    private val TYPST_COMPLETIONS: List<MathCompletion> by lazy {
        buildList {
            add(MathCompletion("frac(|, )", "frac", "a/b", "Fraction"))
            add(MathCompletion("sqrt(|)", "sqrt", "√", "Square root"))
            add(MathCompletion("root(|, )", "root", "ⁿ√", "Nth root"))
            add(MathCompletion("mat(|, b; c, d)", "mat", "(M)", "Matrix"))
            add(MathCompletion("cases(| & x >= 0, -x & x < 0)", "cases", "{", "Piecewise cases"))
            add(MathCompletion("vec(|, y)", "vec", "v", "Column vector"))
            add(MathCompletion("box(|)", "box", "□", "Boxed formula"))
            add(MathCompletion("cancel(|)", "cancel", "╱", "Cancel slash"))
            add(MathCompletion("abs(|)", "abs", "|x|", "Absolute value"))
            add(MathCompletion("norm(|)", "norm", "‖x‖", "Norm"))
            add(MathCompletion("lr(( | ))", "lr", "()", "Scaled delimiters"))
            add(MathCompletion("text(fill: red)[|]", "text", "A", "Coloured text"))
            for ((name, glyph) in TypstMathSymbols.SYMBOLS) {
                if (name.length >= 2) add(MathCompletion(name, name, glyph, "Symbol"))
            }
        }
    }
}
