package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor
import kotlin.math.max

/** A quick-insert math snippet supporting both LaTeX and Typst syntax. `|` or `$1`/`$2` mark cursor/wrap slots. */
data class MathSnippet(
    val label: String,
    val latex: String,
    val typst: String,
    val description: String = "",
) {
    fun template(flavor: MathFlavor): String = when (flavor) {
        MathFlavor.LATEX -> latex
        MathFlavor.TYPST -> typst
    }
}

/** Five compact snippet categories that fit on a single non-scrolling row on both shells. */
enum class MathSnippetCategory(val tab: String, val title: String) {
    CALC("∫", "Calculus"),
    MAT("[ ]", "Matrices & layout"),
    GREEK("αβ", "Greek letters"),
    OPS("±", "Operators & relations"),
    VEC("v⃗", "Vectors & accents"),
}

/** Result of inserting a snippet into a text buffer with updated cursor bounds. */
data class SnippetInsertion(
    val text: String,
    val cursorStart: Int,
    val cursorEnd: Int,
)

/** Shared dual-syntax snippet catalog consumed by both Android and Windows desktop shells. */
val MATH_SNIPPETS: Map<MathSnippetCategory, List<MathSnippet>> = mapOf(
    MathSnippetCategory.CALC to listOf(
        MathSnippet("a/b", "\\frac{|}{}", "frac(|, )", "Fraction"),
        MathSnippet("√", "\\sqrt{|}", "sqrt(|)", "Square root"),
        MathSnippet("x²", "^{|}", "^(|)", "Superscript"),
        MathSnippet("xₙ", "_{|}", "_(|)", "Subscript"),
        MathSnippet("∫", "\\int_{a}^{b} | \\, dx", "integral_a^b | dif x", "Definite integral"),
        MathSnippet("∑", "\\sum_{i=1}^{n} |", "sum_(i=1)^n |", "Summation"),
        MathSnippet("lim", "\\lim_{x \\to 0} |", "lim_(x -> 0) |", "Limit"),
        MathSnippet("∂", "\\frac{\\partial |}{\\partial x}", "(diff |)/(diff x)", "Partial derivative"),
        MathSnippet("∞", "\\infty", "oo", "Infinity"),
        MathSnippet("()", "\\left( | \\right)", "lr(( | ))", "Scaled parentheses"),
        MathSnippet("[]", "\\left[ | \\right]", "lr([ | ])", "Scaled brackets"),
        MathSnippet("|x|", "\\left| | \\right|", "abs(|)", "Absolute value"),
    ),
    MathSnippetCategory.MAT to listOf(
        MathSnippet("[M]", "\\begin{bmatrix} | & b \\\\ c & d \\end{bmatrix}", "mat(delim: \"[\", |, b; c, d)", "Bracket matrix"),
        MathSnippet("(M)", "\\begin{pmatrix} | & b \\\\ c & d \\end{pmatrix}", "mat(|, b; c, d)", "Paren matrix"),
        MathSnippet("|M|", "\\begin{vmatrix} | & b \\\\ c & d \\end{vmatrix}", "mat(delim: \"|\", |, b; c, d)", "Determinant"),
        MathSnippet("vec", "\\begin{pmatrix} | \\\\ y \\end{pmatrix}", "vec(|, y)", "Column vector"),
        MathSnippet("cases", "\\begin{cases} |, & x \\ge 0 \\\\ -x, & x < 0 \\end{cases}", "cases(| & x >= 0, -x & x < 0)", "Piecewise cases"),
        MathSnippet("align", "\\begin{aligned} | &= b \\\\ &= c \\end{aligned}", "| &= b \\\n  &= c", "Aligned equations"),
        MathSnippet("box", "\\boxed{|}", "box(|)", "Boxed expression"),
        MathSnippet("cancel", "\\cancel{|}", "cancel(|)", "Strike-through cancel"),
    ),
    MathSnippetCategory.GREEK to listOf(
        MathSnippet("α", "\\alpha", "alpha", "Alpha"),
        MathSnippet("β", "\\beta", "beta", "Beta"),
        MathSnippet("γ", "\\gamma", "gamma", "Gamma"),
        MathSnippet("δ", "\\delta", "delta", "Delta"),
        MathSnippet("θ", "\\theta", "theta", "Theta"),
        MathSnippet("λ", "\\lambda", "lambda", "Lambda"),
        MathSnippet("μ", "\\mu", "mu", "Mu"),
        MathSnippet("π", "\\pi", "pi", "Pi"),
        MathSnippet("ρ", "\\rho", "rho", "Rho"),
        MathSnippet("σ", "\\sigma", "sigma", "Sigma"),
        MathSnippet("ω", "\\omega", "omega", "Omega"),
        MathSnippet("Δ", "\\Delta", "Delta", "Capital Delta"),
    ),
    MathSnippetCategory.OPS to listOf(
        MathSnippet("±", "\\pm", "plus.minus", "Plus-minus"),
        MathSnippet("×", "\\times", "times", "Multiply"),
        MathSnippet("·", "\\cdot", "dot", "Center dot"),
        MathSnippet("÷", "\\div", "div", "Divide"),
        MathSnippet("≤", "\\le", "<=", "Less or equal"),
        MathSnippet("≥", "\\ge", ">=", "Greater or equal"),
        MathSnippet("≠", "\\neq", "!=", "Not equal"),
        MathSnippet("≈", "\\approx", "approx", "Approximately"),
        MathSnippet("→", "\\to", "->", "Right arrow"),
        MathSnippet("⇒", "\\Rightarrow", "=>", "Implies"),
        MathSnippet("∈", "\\in", "in", "Element of"),
        MathSnippet("∀", "\\forall", "forall", "For all"),
    ),
    MathSnippetCategory.VEC to listOf(
        MathSnippet("v⃗", "\\vec{|}", "arrow(|)", "Vector arrow"),
        MathSnippet("û", "\\hat{|}", "hat(|)", "Hat accent"),
        MathSnippet("x̄", "\\bar{|}", "overline(|)", "Overline bar"),
        MathSnippet("ẋ", "\\dot{|}", "dot(|)", "Time derivative dot"),
        MathSnippet("∇", "\\nabla", "nabla", "Nabla / gradient"),
        MathSnippet("ℏ", "\\hbar", "planck.reduce", "Reduced Planck"),
        MathSnippet("‖x‖", "\\left\\| | \\right\\|", "norm(|)", "Norm"),
        MathSnippet("°C", "^{\\circ}\\text{C}", "degree \"C\"", "Degrees Celsius"),
    ),
)

/** Insert [snippet] into [text], wrapping the active selection when the template has a `|` slot. */
fun insertMathSnippet(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    snippet: MathSnippet,
    flavor: MathFlavor,
): SnippetInsertion = insertMathTemplate(text, selectionStart, selectionEnd, snippet.template(flavor))

/** Insert a raw template string with optional `|` cursor/selection placeholder. */
fun insertMathTemplate(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    template: String,
): SnippetInsertion {
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    val selected = text.substring(start, end)
    val slot = template.indexOf('|')
    val inserted = if (slot >= 0) {
        template.substring(0, slot) + selected + template.substring(slot + 1)
    } else {
        template
    }
    val nextCursor = if (slot >= 0) start + slot + selected.length else start + template.length
    return SnippetInsertion(
        text = text.substring(0, start) + inserted + text.substring(end),
        cursorStart = nextCursor,
        cursorEnd = nextCursor,
    )
}

/**
 * Lightweight delimiter balance check returning a single concise line when unbalanced, or null
 * when valid. Ignores escaped braces in LaTeX and quoted strings in Typst to avoid false positives.
 */
fun mathDelimiterWarning(source: String, flavor: MathFlavor): String? {
    val trimmed = source.trim()
    if (trimmed.isEmpty()) return null
    return when (flavor) {
        MathFlavor.LATEX -> checkLatexDelimiters(trimmed)
        MathFlavor.TYPST -> checkTypstDelimiters(trimmed)
    }
}

private fun checkLatexDelimiters(source: String): String? {
    var braces = 0
    var i = 0
    while (i < source.length) {
        val ch = source[i]
        if (ch == '\\') {
            i += 2
            continue
        }
        when (ch) {
            '{' -> braces++
            '}' -> braces--
        }
        i++
    }
    return when {
        braces > 0 -> "Unclosed '{' ($braces)"
        braces < 0 -> "Extra '}' (${-braces})"
        else -> null
    }
}

private fun checkTypstDelimiters(source: String): String? {
    var parens = 0
    var brackets = 0
    var inQuotes = false
    var i = 0
    while (i < source.length) {
        val ch = source[i]
        if (ch == '\\' && inQuotes) {
            i += 2
            continue
        }
        if (ch == '"') {
            inQuotes = !inQuotes
            i++
            continue
        }
        if (!inQuotes) {
            when (ch) {
                '(' -> parens++
                ')' -> parens--
                '[' -> brackets++
                ']' -> brackets--
            }
        }
        i++
    }
    return when {
        inQuotes -> "Unclosed '\"'"
        parens > 0 -> "Unclosed '(' ($parens)"
        parens < 0 -> "Extra ')' (${-parens})"
        brackets > 0 -> "Unclosed '[' ($brackets)"
        brackets < 0 -> "Extra ']' (${-brackets})"
        else -> null
    }
}

/**
 * Resize [bounds] to fit the natural typeset proportions of [source] while keeping its center.
 * Returns [bounds] unchanged when [source] is blank.
 */
fun fitMathBox(bounds: Bounds, source: String, flavor: MathFlavor): Bounds {
    if (source.isBlank()) return bounds
    val node = MathSourceParser.parse(source, flavor)
    val measuredHeight = max(bounds.height, MIN_FIT_HEIGHT_PT)
    val layout = LatexLayout.layout(node, measuredHeight, UNCONSTRAINED_WIDTH_PT)
    if (layout.widthPt <= 0.0 || layout.heightPt <= 0.0) return bounds
    val targetW = max(layout.widthPt + FIT_PAD_X_PT, MIN_FIT_WIDTH_PT)
    val targetH = max(layout.heightPt + FIT_PAD_Y_PT, MIN_FIT_HEIGHT_PT)
    val cx = (bounds.left + bounds.right) / 2.0
    val cy = (bounds.top + bounds.bottom) / 2.0
    return Bounds(
        left = cx - targetW / 2.0,
        top = cy - targetH / 2.0,
        right = cx + targetW / 2.0,
        bottom = cy + targetH / 2.0,
    )
}

private const val UNCONSTRAINED_WIDTH_PT = 10_000.0
private const val FIT_PAD_X_PT = 12.0
private const val FIT_PAD_Y_PT = 8.0
private const val MIN_FIT_WIDTH_PT = 24.0
private const val MIN_FIT_HEIGHT_PT = 18.0
