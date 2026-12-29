package com.mobixournal.render

import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathFlavor

/**
 * Bidirectional AST-based converter between LaTeX and Typst math syntax.
 *
 * Parses the input using [MathSourceParser] into the shared [LatexNode] tree and emits clean,
 * idiomatic target syntax so switching languages preserves structure without fragile regexes.
 */
object MathAstSerializer {

    private val LATEX_BY_UNICODE: Map<String, String> by lazy {
        buildMap {
            for ((cmd, uni) in LatexSymbols.COMMANDS) {
                if (uni.isNotEmpty() && !containsKey(uni) && cmd.all { it.isLetter() }) put(uni, "\\$cmd")
            }
            // Prefer canonical short spellings
            put("α", "\\alpha"); put("β", "\\beta"); put("γ", "\\gamma"); put("δ", "\\delta")
            put("ε", "\\epsilon"); put("θ", "\\theta"); put("λ", "\\lambda"); put("μ", "\\mu")
            put("π", "\\pi"); put("ρ", "\\rho"); put("σ", "\\sigma"); put("φ", "\\phi")
            put("ω", "\\omega"); put("Δ", "\\Delta"); put("Σ", "\\Sigma"); put("Ω", "\\Omega")
            put("∫", "\\int"); put("∬", "\\iint"); put("∭", "\\iiint"); put("∮", "\\oint")
            put("∑", "\\sum"); put("∏", "\\prod"); put("∞", "\\infty"); put("∂", "\\partial")
            put("∇", "\\nabla"); put("ℏ", "\\hbar"); put("·", "\\cdot"); put("×", "\\times")
            put("÷", "\\div"); put("±", "\\pm"); put("≤", "\\le"); put("≥", "\\ge")
            put("≠", "\\neq"); put("≈", "\\approx"); put("→", "\\to"); put("←", "\\leftarrow")
            put("⇒", "\\Rightarrow"); put("⇔", "\\Leftrightarrow"); put("∈", "\\in")
            put("∀", "\\forall"); put("∃", "\\exists"); put("∅", "\\emptyset")
            put("ℝ", "\\mathbb{R}"); put("ℕ", "\\mathbb{N}"); put("ℤ", "\\mathbb{Z}")
            put("ℚ", "\\mathbb{Q}"); put("ℂ", "\\mathbb{C}")
        }
    }

    private val TYPST_BY_UNICODE: Map<String, String> by lazy {
        buildMap {
            for ((name, uni) in TypstMathSymbols.SYMBOLS) {
                if (uni.isNotEmpty() && !containsKey(uni)) put(uni, name)
            }
            put("α", "alpha"); put("β", "beta"); put("γ", "gamma"); put("δ", "delta")
            put("ε", "epsilon"); put("θ", "theta"); put("λ", "lambda"); put("μ", "mu")
            put("π", "pi"); put("ρ", "rho"); put("σ", "sigma"); put("φ", "phi")
            put("ω", "omega"); put("Δ", "Delta"); put("Σ", "Sigma"); put("Ω", "Omega")
            put("∫", "integral"); put("∬", "integral.double"); put("∭", "integral.triple")
            put("∮", "integral.cont"); put("∑", "sum"); put("∏", "prod"); put("∞", "oo")
            put("∂", "diff"); put("∇", "nabla"); put("ℏ", "planck.reduce"); put("·", "dot")
            put("×", "times"); put("÷", "div"); put("±", "plus.minus"); put("≤", "<=")
            put("≥", ">="); put("≠", "!="); put("≈", "approx"); put("→", "->"); put("←", "<-")
            put("⇒", "=>"); put("⇔", "<=>"); put("∈", "in"); put("∀", "forall")
            put("∃", "exists"); put("∅", "emptyset")
            put("ℝ", "RR"); put("ℕ", "NN"); put("ℤ", "ZZ"); put("ℚ", "QQ"); put("ℂ", "CC")
        }
    }

    /** Convert [source] from [from] flavour to [to] flavour via the shared [LatexNode] AST. */
    fun convert(source: String, from: MathFlavor, to: MathFlavor): String {
        if (from == to || source.isBlank()) return source
        val ast = MathSourceParser.parse(source, from)
        return when (to) {
            MathFlavor.LATEX -> toLatex(ast).trim()
            MathFlavor.TYPST -> toTypst(ast).trim()
        }
    }

    /** Serialize [node] to LaTeX math syntax. */
    fun toLatex(node: LatexNode): String = when (node) {
        is Row -> node.children.joinToString("") { toLatex(it) }
        is SymbolRun -> latexSymbols(node.text)
        is Space -> when {
            node.widthEm >= 1.8 -> "\\qquad "
            node.widthEm >= 0.9 -> "\\quad "
            node.widthEm >= 0.25 -> "\\; "
            node.widthEm >= 0.1 -> "\\, "
            node.widthEm < 0.0 -> "\\!"
            else -> " "
        }
        is Styled -> latexStyled(node)
        is Colored -> "\\textcolor{${hexColor(node.colorArgb)}}{${toLatex(node.body)}}"
        is Superscript -> "${toLatex(node.base)}^{${toLatex(node.sup)}}"
        is Subscript -> "${toLatex(node.base)}_{${toLatex(node.sub)}}"
        is SubSup -> "${toLatex(node.base)}_{${toLatex(node.sub)}}^{${toLatex(node.sup)}}"
        is Fraction -> "\\frac{${toLatex(node.num)}}{${toLatex(node.den)}}"
        is Sqrt -> "\\sqrt{${toLatex(node.radicand)}}"
        is NthRoot -> "\\sqrt[${toLatex(node.degree)}]{${toLatex(node.radicand)}}"
        is Accent -> latexAccent(node)
        is Delimited -> "\\left${latexDelim(node.left)} ${toLatex(node.body)} \\right${latexDelim(node.right)}"
        is ScaledDelim -> "\\Big${latexDelim(node.delim)}"
        is Matrix -> latexMatrix(node)
        is BigOp -> latexBigOp(node)
        is OverUnder -> when {
            node.over != null -> "\\overset{${toLatex(node.over)}}{${toLatex(node.base)}}"
            node.under != null -> "\\underset{${toLatex(node.under)}}{${toLatex(node.base)}}"
            else -> toLatex(node.base)
        }
        is Brace -> {
            val cmd = if (node.below) "\\underbrace" else "\\overbrace"
            val script = node.label?.let { (if (node.below) "_" else "^") + "{${toLatex(it)}}" }.orEmpty()
            "$cmd{${toLatex(node.body)}}$script"
        }
        is Cancel -> when (node.style) {
            CancelStyle.UP -> "\\cancel{${toLatex(node.body)}}"
            CancelStyle.DOWN -> "\\bcancel{${toLatex(node.body)}}"
            CancelStyle.CROSS -> "\\xcancel{${toLatex(node.body)}}"
        }
        is Boxed -> "\\boxed{${toLatex(node.body)}}"
        is Phantom -> when {
            node.keepWidth && node.keepHeight -> "\\phantom{${toLatex(node.body)}}"
            node.keepWidth -> "\\hphantom{${toLatex(node.body)}}"
            else -> "\\vphantom{${toLatex(node.body)}}"
        }
    }

    /** Serialize [node] to Typst math syntax. */
    fun toTypst(node: LatexNode): String = when (node) {
        is Row -> typstRow(node.children)
        is SymbolRun -> typstSymbols(node.text)
        is Space -> when {
            node.widthEm >= 1.8 -> " wide "
            node.widthEm >= 0.9 -> " quad "
            node.widthEm >= 0.2 -> " thick "
            node.widthEm >= 0.1 -> " thin "
            else -> " "
        }
        is Styled -> typstStyled(node)
        is Colored -> "text(fill: rgb(\"${hexColor(node.colorArgb)}\"))[${toTypst(node.body)}]"
        is Superscript -> "${toTypst(node.base)}^${typstScript(node.sup)}"
        is Subscript -> "${toTypst(node.base)}_${typstScript(node.sub)}"
        is SubSup -> "${toTypst(node.base)}_${typstScript(node.sub)}^${typstScript(node.sup)}"
        is Fraction -> "frac(${toTypst(node.num)}, ${toTypst(node.den)})"
        is Sqrt -> "sqrt(${toTypst(node.radicand)})"
        is NthRoot -> "root(${toTypst(node.degree)}, ${toTypst(node.radicand)})"
        is Accent -> typstAccent(node)
        is Delimited -> typstDelimited(node)
        is ScaledDelim -> node.delim
        is Matrix -> typstMatrix(node)
        is BigOp -> typstBigOp(node)
        is OverUnder -> toTypst(node.base)
        is Brace -> {
            val fn = if (node.below) "underbrace" else "overbrace"
            val label = node.label?.let { ", ${toTypst(it)}" }.orEmpty()
            "$fn(${toTypst(node.body)}$label)"
        }
        is Cancel -> when (node.style) {
            CancelStyle.UP -> "cancel(${toTypst(node.body)})"
            CancelStyle.DOWN -> "cancel(inverted: true, ${toTypst(node.body)})"
            CancelStyle.CROSS -> "cancel(cross: true, ${toTypst(node.body)})"
        }
        is Boxed -> "box(${toTypst(node.body)})"
        is Phantom -> "h(0pt)"
    }

    private fun latexSymbols(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val ch = text[i].toString()
            val mapped = LATEX_BY_UNICODE[ch]
            if (mapped != null) {
                append(mapped)
                if (mapped.startsWith("\\") && mapped.last().isLetter()) {
                    val next = text.getOrNull(i + 1)
                    if (next != null && next.isLetter()) append(' ')
                }
            } else {
                append(ch)
            }
            i++
        }
    }

    private fun typstSymbols(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val s = text[i].toString()
            val mapped = TYPST_BY_UNICODE[s]
            if (mapped != null) {
                if (isNotEmpty() && last().isLetterOrDigit() && mapped.first().isLetter()) append(' ')
                append(mapped)
                if (mapped.last().isLetter() && i + 1 < text.length && text[i + 1].isLetterOrDigit()) append(' ')
            } else {
                append(s)
            }
            i++
        }
    }

    private fun latexStyled(node: Styled): String {
        val inner = toLatex(node.body)
        return when (node.style) {
            MathFontStyle.AUTO -> inner
            MathFontStyle.UPRIGHT -> if (node.isTextRun) "\\text{$inner}" else "\\mathrm{$inner}"
            MathFontStyle.BOLD -> if (node.isTextRun) "\\textbf{$inner}" else "\\mathbf{$inner}"
            MathFontStyle.ITALIC -> if (node.isTextRun) "\\textit{$inner}" else "\\mathit{$inner}"
            MathFontStyle.BOLD_ITALIC -> "\\boldsymbol{$inner}"
            MathFontStyle.SANS -> if (node.isTextRun) "\\textsf{$inner}" else "\\mathsf{$inner}"
            MathFontStyle.MONO -> if (node.isTextRun) "\\texttt{$inner}" else "\\mathtt{$inner}"
            MathFontStyle.BLACKBOARD -> "\\mathbb{$inner}"
            MathFontStyle.CALLIGRAPHIC -> "\\mathcal{$inner}"
            MathFontStyle.FRAKTUR -> "\\mathfrak{$inner}"
        }
    }

    private fun typstStyled(node: Styled): String {
        if (node.isTextRun && node.style == MathFontStyle.UPRIGHT) return "\"${toTypst(node.body)}\""
        val inner = toTypst(node.body)
        return when (node.style) {
            MathFontStyle.AUTO -> inner
            MathFontStyle.UPRIGHT -> "upright($inner)"
            MathFontStyle.BOLD -> "bold($inner)"
            MathFontStyle.ITALIC -> "italic($inner)"
            MathFontStyle.BOLD_ITALIC -> "bold(italic($inner))"
            MathFontStyle.SANS -> "sans($inner)"
            MathFontStyle.MONO -> "mono($inner)"
            MathFontStyle.BLACKBOARD -> "bb($inner)"
            MathFontStyle.CALLIGRAPHIC -> "cal($inner)"
            MathFontStyle.FRAKTUR -> "frak($inner)"
        }
    }

    private fun latexAccent(node: Accent): String = when (node.mark) {
        "^" -> "\\hat{${toLatex(node.base)}}"
        "~" -> "\\tilde{${toLatex(node.base)}}"
        "__overline__" -> "\\overline{${toLatex(node.base)}}"
        "__underline__" -> "\\underline{${toLatex(node.base)}}"
        "→" -> "\\vec{${toLatex(node.base)}}"
        "·" -> "\\dot{${toLatex(node.base)}}"
        "··" -> "\\ddot{${toLatex(node.base)}}"
        else -> toLatex(node.base)
    }

    private fun typstAccent(node: Accent): String = when (node.mark) {
        "^" -> "hat(${toTypst(node.base)})"
        "~" -> "tilde(${toTypst(node.base)})"
        "__overline__" -> "overline(${toTypst(node.base)})"
        "__underline__" -> "underline(${toTypst(node.base)})"
        "→" -> "arrow(${toTypst(node.base)})"
        "·" -> "dot(${toTypst(node.base)})"
        "··" -> "ddot(${toTypst(node.base)})"
        else -> toTypst(node.base)
    }

    private fun latexMatrix(node: Matrix): String {
        val env = when {
            node.vRules.isNotEmpty() || node.hRules.isNotEmpty() -> "array"
            node.leftDelim == "[" && node.rightDelim == "]" -> "bmatrix"
            node.leftDelim == "(" && node.rightDelim == ")" -> "pmatrix"
            node.leftDelim == "|" && node.rightDelim == "|" -> "vmatrix"
            node.leftDelim == "‖" && node.rightDelim == "‖" -> "Vmatrix"
            node.leftDelim == "{" && node.rightDelim == "" -> "cases"
            node.leftDelim == "" && node.rightDelim == "" -> "aligned"
            else -> "matrix"
        }
        val spec = if (env == "array") {
            val cols = node.rows.maxOfOrNull { it.size } ?: 1
            buildString {
                append('{')
                for (c in 0 until cols) {
                    if (c in node.vRules) append('|')
                    append(when (node.colAligns.getOrNull(c)) {
                        MathAlign.LEFT -> 'l'; MathAlign.RIGHT -> 'r'; else -> 'c'
                    })
                }
                if (cols in node.vRules) append('|')
                append('}')
            }
        } else ""
        val body = node.rows.mapIndexed { r, row ->
            val prefix = if (r in node.hRules) "\\hline " else ""
            prefix + row.joinToString(" & ") { toLatex(it) }
        }.joinToString(" \\\\ ")
        return "\\begin{$env}$spec $body \\end{$env}"
    }

    private fun typstMatrix(node: Matrix): String {
        if (node.leftDelim == "{" && node.rightDelim == "") {
            val rows = node.rows.joinToString(", ") { r -> r.joinToString(" & ") { toTypst(it) } }
            return "cases($rows)"
        }
        if (node.leftDelim == "" && node.rightDelim == "") {
            return node.rows.joinToString(" \\\n  ") { r -> r.joinToString(" & ") { toTypst(it) } }
        }
        val opts = buildList {
            if (node.leftDelim != "(" || node.rightDelim != ")") {
                val d = if (node.leftDelim.isEmpty()) "#none" else "\"${node.leftDelim}\""
                add("delim: $d")
            }
            node.vRules.firstOrNull()?.let { add("augment: $it") }
        }
        val rows = node.rows.joinToString("; ") { r -> r.joinToString(", ") { toTypst(it) } }
        val head = if (opts.isEmpty()) "" else opts.joinToString(", ") + ", "
        return "mat($head$rows)"
    }

    private fun latexBigOp(node: BigOp): String {
        val cmd = LATEX_BY_UNICODE[node.op] ?: node.op
        val lim = when (node.limitsMode) {
            LimitsMode.STACKED -> "\\limits"
            LimitsMode.SIDE -> "\\nolimits"
            LimitsMode.AUTO -> ""
        }
        val sub = node.sub?.let { "_{${toLatex(it)}}" }.orEmpty()
        val sup = node.sup?.let { "^{${toLatex(it)}}" }.orEmpty()
        return "$cmd$lim$sub$sup"
    }

    private fun typstBigOp(node: BigOp): String {
        val head = TYPST_BY_UNICODE[node.op] ?: node.op
        val sub = node.sub?.let { "_${typstScript(it)}" }.orEmpty()
        val sup = node.sup?.let { "^${typstScript(it)}" }.orEmpty()
        val core = "$head$sub$sup"
        return when (node.limitsMode) {
            LimitsMode.STACKED -> "limits($core)"
            LimitsMode.SIDE -> "scripts($core)"
            LimitsMode.AUTO -> core
        }
    }

    private fun typstDelimited(node: Delimited): String = when {
        node.left == "|" && node.right == "|" -> "abs(${toTypst(node.body)})"
        node.left == "‖" && node.right == "‖" -> "norm(${toTypst(node.body)})"
        node.left == "⌊" && node.right == "⌋" -> "floor(${toTypst(node.body)})"
        node.left == "⌈" && node.right == "⌉" -> "ceil(${toTypst(node.body)})"
        else -> "${node.left}${toTypst(node.body)}${node.right}"
    }

    private fun typstRow(children: List<LatexNode>): String = buildString {
        for (i in children.indices) {
            val part = toTypst(children[i])
            if (isNotEmpty() && part.isNotEmpty() && last().isLetterOrDigit() && part.first().isLetter()) append(' ')
            append(part)
        }
    }

    private fun typstScript(node: LatexNode): String {
        val s = toTypst(node)
        return if (s.length <= 1) s else "($s)"
    }

    private fun latexDelim(d: String): String = when (d) {
        "" -> "."; "{" -> "\\{"; "}" -> "\\}"; "‖" -> "\\|"
        "⟨" -> "\\langle"; "⟩" -> "\\rangle"
        "⌊" -> "\\lfloor"; "⌋" -> "\\rfloor"
        "⌈" -> "\\lceil"; "⌉" -> "\\rceil"
        else -> d
    }

    private fun hexColor(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)
}

/** Public convenience entry point for LaTeX ↔ Typst conversion. */
fun convertMathSource(source: String, from: MathFlavor, to: MathFlavor): String =
    MathAstSerializer.convert(source, from, to)
