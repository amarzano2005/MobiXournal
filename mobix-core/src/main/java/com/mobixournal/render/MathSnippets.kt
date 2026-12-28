package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor
import kotlin.math.max

/** A quick-insert math snippet supporting both LaTeX and Typst syntax. `|` marks the cursor/wrap slot. */
data class MathSnippet(
    val label: String,
    val latex: String,
    val typst: String,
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
        MathSnippet("a/b", "\\frac{|}{}", "frac(|, )"),
        MathSnippet("√", "\\sqrt{|}", "sqrt(|)"),
        MathSnippet("x²", "^{|}", "^(|)"),
        MathSnippet("xₙ", "_{|}", "_(|)"),
        MathSnippet("∫", "\\int_{a}^{b} | \\, dx", "integral_a^b | dif x"),
        MathSnippet("∑", "\\sum_{i=1}^{n} |", "sum_(i=1)^n |"),
        MathSnippet("lim", "\\lim_{x \\to 0} |", "lim_(x -> 0) |"),
        MathSnippet("∂", "\\frac{\\partial |}{\\partial x}", "(diff |)/(diff x)"),
        MathSnippet("∞", "\\infty", "oo"),
        MathSnippet("()", "\\left( | \\right)", "lr(( | ))"),
        MathSnippet("[]", "\\left[ | \\right]", "lr([ | ])"),
        MathSnippet("|x|", "\\left| | \\right|", "abs(|)"),
    ),
    MathSnippetCategory.MAT to listOf(
        MathSnippet("[M]", "\\begin{bmatrix} | & b \\\\ c & d \\end{bmatrix}", "mat(delim: \"[\", |, b; c, d)"),
        MathSnippet("(M)", "\\begin{pmatrix} | & b \\\\ c & d \\end{pmatrix}", "mat(|, b; c, d)"),
        MathSnippet("|M|", "\\begin{vmatrix} | & b \\\\ c & d \\end{vmatrix}", "mat(delim: \"|\", |, b; c, d)"),
        MathSnippet("vec", "\\begin{pmatrix} | \\\\ y \\end{pmatrix}", "vec(|, y)"),
        MathSnippet("cases", "\\begin{cases} |, & x \\ge 0 \\\\ -x, & x < 0 \\end{cases}", "cases(| & x >= 0, -x & x < 0)"),
        MathSnippet("align", "\\begin{aligned} | &= b \\\\ &= c \\end{aligned}", "| &= b \\\\\n  &= c"),
        MathSnippet("box", "\\boxed{|}", "box(|)"),
        MathSnippet("cancel", "\\cancel{|}", "cancel(|)"),
    ),
    MathSnippetCategory.GREEK to listOf(
        MathSnippet("α", "\\alpha", "alpha"),
        MathSnippet("β", "\\beta", "beta"),
        MathSnippet("γ", "\\gamma", "gamma"),
        MathSnippet("δ", "\\delta", "delta"),
        MathSnippet("θ", "\\theta", "theta"),
        MathSnippet("λ", "\\lambda", "lambda"),
        MathSnippet("μ", "\\mu", "mu"),
        MathSnippet("π", "\\pi", "pi"),
        MathSnippet("ρ", "\\rho", "rho"),
        MathSnippet("σ", "\\sigma", "sigma"),
        MathSnippet("ω", "\\omega", "omega"),
        MathSnippet("Δ", "\\Delta", "Delta"),
    ),
    MathSnippetCategory.OPS to listOf(
        MathSnippet("±", "\\pm", "plus.minus"),
        MathSnippet("×", "\\times", "times"),
        MathSnippet("·", "\\cdot", "dot"),
        MathSnippet("÷", "\\div", "div"),
        MathSnippet("≤", "\\le", "<="),
        MathSnippet("≥", "\\ge", ">="),
        MathSnippet("≠", "\\neq", "!="),
        MathSnippet("≈", "\\approx", "approx"),
        MathSnippet("→", "\\to", "->"),
        MathSnippet("⇒", "\\Rightarrow", "=>"),
        MathSnippet("∈", "\\in", "in"),
        MathSnippet("∀", "\\forall", "forall"),
    ),
    MathSnippetCategory.VEC to listOf(
        MathSnippet("v⃗", "\\vec{|}", "arrow(|)"),
        MathSnippet("û", "\\hat{|}", "hat(|)"),
        MathSnippet("x̄", "\\bar{|}", "overline(|)"),
        MathSnippet("ẋ", "\\dot{|}", "dot(|)"),
        MathSnippet("∇", "\\nabla", "nabla"),
        MathSnippet("ℏ", "\\hbar", "planck.reduce"),
        MathSnippet("‖x‖", "\\left\\| | \\right\\|", "norm(|)"),
        MathSnippet("°C", "^{\\circ}\\text{C}", "degree \"C\""),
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
