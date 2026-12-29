package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor

/** Severity of a [MathDiagnostic] reported beneath the formula editor. */
enum class MathDiagnosticSeverity { ERROR, WARNING }

/** One-click repair suggested by [MathDiagnostics]. */
data class MathQuickFix(
    val label: String,
    val start: Int,
    val end: Int,
    val replacement: String,
)

/** Structured formula diagnostic with character offsets and optional one-click [quickFix]. */
data class MathDiagnostic(
    val start: Int,
    val end: Int,
    val message: String,
    val severity: MathDiagnosticSeverity = MathDiagnosticSeverity.ERROR,
    val quickFix: MathQuickFix? = null,
)

/** Apply [fix] to [source], returning the repaired string and new cursor offset. */
fun applyMathQuickFix(source: String, fix: MathQuickFix): Pair<String, Int> {
    val s = fix.start.coerceIn(0, source.length)
    val e = fix.end.coerceIn(s, source.length)
    val next = source.substring(0, s) + fix.replacement + source.substring(e)
    return next to (s + fix.replacement.length)
}

/**
 * Pure-Kotlin formula linter reporting unbalanced delimiters, mismatched `\begin`/`\end` or
 * `\left`/`\right` pairs, and unknown LaTeX `\commands` with Levenshtein-based quick-fixes
 * (e.g. `\alpah` → `\alpha`).
 */
object MathDiagnostics {

    private val KNOWN_LATEX_COMMANDS: Set<String> by lazy {
        buildSet {
            addAll(LatexSymbols.COMMANDS.keys.filter { it.all(Char::isLetter) })
            addAll(LatexSymbols.SPACES.keys.filter { it.all(Char::isLetter) })
            addAll(LatexSymbols.BIG_OPS)
            addAll(LatexSymbols.DELIM_COMMANDS.keys.filter { it.all(Char::isLetter) })
            addAll(MATH_FUNCTIONS)
            addAll(
                listOf(
                    "frac", "dfrac", "tfrac", "cfrac", "binom", "dbinom", "tbinom", "sqrt",
                    "left", "right", "middle", "big", "bigl", "bigr", "bigm",
                    "Big", "Bigl", "Bigr", "Bigm", "bigg", "biggl", "biggr", "biggm",
                    "Bigg", "Biggl", "Biggr", "Biggm", "begin", "end", "hline",
                    "hat", "widehat", "tilde", "widetilde", "bar", "overline", "underline",
                    "vec", "overrightarrow", "dot", "ddot", "dddot",
                    "overset", "stackrel", "underset", "underbrace", "overbrace", "substack",
                    "cancel", "bcancel", "xcancel", "boxed", "phantom", "hphantom", "vphantom",
                    "bra", "ket", "braket", "dv", "pdv", "ce", "color", "textcolor",
                    "mathbb", "mathcal", "mathfrak", "mathbf", "textbf", "boldsymbol", "bm",
                    "mathit", "textit", "mathsf", "textsf", "mathtt", "texttt",
                    "mathrm", "text", "textrm", "operatorname", "xrightarrow", "xleftarrow",
                    "not", "limits", "nolimits", "displaystyle", "textstyle", "scriptstyle",
                ),
            )
        }
    }

    /** Analyze [source] in [flavor], returning ordered diagnostics (errors before warnings). */
    fun analyze(source: String, flavor: MathFlavor): List<MathDiagnostic> {
        if (source.isBlank()) return emptyList()
        return when (flavor) {
            MathFlavor.LATEX -> analyzeLatex(source)
            MathFlavor.TYPST -> analyzeTypst(source)
        }
    }

    private fun analyzeLatex(src: String): List<MathDiagnostic> {
        val out = ArrayList<MathDiagnostic>()
        checkLatexBraces(src, out)
        checkLatexEnvsAndCommands(src, out)
        return out.sortedBy { it.severity.ordinal }
    }

    private fun checkLatexBraces(src: String, out: MutableList<MathDiagnostic>) {
        val stack = ArrayDeque<Int>()
        var i = 0
        while (i < src.length) {
            val ch = src[i]
            if (ch == '\\') { i += 2; continue }
            when (ch) {
                '{' -> stack.addLast(i)
                '}' -> if (stack.isEmpty()) {
                    out += MathDiagnostic(i, i + 1, "Extra '}'", MathDiagnosticSeverity.ERROR)
                } else stack.removeLast()
            }
            i++
        }
        if (stack.isNotEmpty()) {
            val pos = stack.last()
            out += MathDiagnostic(pos, pos + 1, "Unclosed '{' (${stack.size})", MathDiagnosticSeverity.ERROR)
        }
    }

    private fun checkLatexEnvsAndCommands(src: String, out: MutableList<MathDiagnostic>) {
        val envs = ArrayDeque<Pair<String, Int>>()
        var leftCount = 0
        var lastLeft = -1
        var i = 0
        while (i < src.length) {
            if (src[i] != '\\') { i++; continue }
            val start = i
            i++
            if (i >= src.length) break
            if (!src[i].isLetter()) { i++; continue }
            val nameStart = i
            while (i < src.length && src[i].isLetter()) i++
            val name = src.substring(nameStart, i)
            when (name) {
                "left" -> { leftCount++; lastLeft = start }
                "right" -> if (leftCount > 0) leftCount-- else {
                    out += MathDiagnostic(start, i, "Unmatched '\\right'", MathDiagnosticSeverity.ERROR)
                }
                "begin" -> readBracedName(src, i)?.let { (env, end) -> envs.addLast(env to start); i = end }
                "end" -> readBracedName(src, i)?.let { (env, end) ->
                    val open = envs.removeLastOrNull()
                    if (open == null) out += MathDiagnostic(start, end, "Unmatched '\\end{$env}'", MathDiagnosticSeverity.ERROR)
                    else if (open.first != env) out += MathDiagnostic(start, end, "Expected '\\end{${open.first}}'", MathDiagnosticSeverity.ERROR)
                    i = end
                }
                else -> if (name !in KNOWN_LATEX_COMMANDS) {
                    val best = closestCommand(name)
                    val fix = best?.let { MathQuickFix("Fix: \\$it", start, i, "\\$it") }
                    val msg = if (best != null) "Unknown '\\$name' — did you mean '\\$best'?" else "Unknown command '\\$name'"
                    out += MathDiagnostic(start, i, msg, MathDiagnosticSeverity.WARNING, fix)
                }
            }
        }
        if (leftCount > 0) out += MathDiagnostic(lastLeft, (lastLeft + 5).coerceAtMost(src.length), "Unclosed '\\left'", MathDiagnosticSeverity.ERROR)
        envs.lastOrNull()?.let { (env, pos) ->
            out += MathDiagnostic(pos, (pos + 6).coerceAtMost(src.length), "Unclosed '\\begin{$env}'", MathDiagnosticSeverity.ERROR)
        }
    }

    private fun analyzeTypst(src: String): List<MathDiagnostic> {
        val out = ArrayList<MathDiagnostic>()
        val parens = ArrayDeque<Int>()
        val brackets = ArrayDeque<Int>()
        var inQuotes = false
        var quoteStart = -1
        var i = 0
        while (i < src.length) {
            val ch = src[i]
            if (ch == '\\' && inQuotes) { i += 2; continue }
            if (ch == '"') {
                if (!inQuotes) { inQuotes = true; quoteStart = i } else inQuotes = false
                i++; continue
            }
            if (!inQuotes) {
                when (ch) {
                    '(' -> parens.addLast(i)
                    ')' -> if (parens.isEmpty()) out += MathDiagnostic(i, i + 1, "Extra ')'") else parens.removeLast()
                    '[' -> brackets.addLast(i)
                    ']' -> if (brackets.isEmpty()) out += MathDiagnostic(i, i + 1, "Extra ']'") else brackets.removeLast()
                }
            }
            i++
        }
        if (inQuotes) out += MathDiagnostic(quoteStart, quoteStart + 1, "Unclosed '\"'")
        if (parens.isNotEmpty()) out += MathDiagnostic(parens.last(), parens.last() + 1, "Unclosed '(' (${parens.size})")
        if (brackets.isNotEmpty()) out += MathDiagnostic(brackets.last(), brackets.last() + 1, "Unclosed '[' (${brackets.size})")
        return out
    }

    private fun readBracedName(src: String, start: Int): Pair<String, Int>? {
        var i = start
        while (i < src.length && src[i].isWhitespace()) i++
        if (i >= src.length || src[i] != '{') return null
        val close = src.indexOf('}', i + 1)
        if (close < 0) return null
        return src.substring(i + 1, close).trim() to (close + 1)
    }

    private fun closestCommand(target: String): String? {
        if (target.length < 2) return null
        var best: String? = null
        var bestDist = 3
        for (cmd in KNOWN_LATEX_COMMANDS) {
            if (kotlin.math.abs(cmd.length - target.length) > 2) continue
            val d = levenshtein(target.lowercase(), cmd.lowercase())
            if (d in 1 until bestDist) { bestDist = d; best = cmd }
        }
        return best
    }

    private fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }
}
