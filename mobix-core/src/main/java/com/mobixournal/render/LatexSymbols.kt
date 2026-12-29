package com.mobixournal.render

/**
 * Symbol, operator, delimiter, and spacing tables for [LatexParser].
 *
 * Kept separate from the recursive-descent parser so both stay compact and easy to extend.
 */
internal object LatexSymbols {

    /** LaTeX control sequence → Unicode glyph. */
    val COMMANDS: Map<String, String> = buildMap {
        // Lowercase Greek
        put("alpha", "α"); put("beta", "β"); put("gamma", "γ"); put("delta", "δ")
        put("epsilon", "ε"); put("varepsilon", "ε"); put("zeta", "ζ"); put("eta", "η")
        put("theta", "θ"); put("vartheta", "ϑ"); put("iota", "ι"); put("kappa", "κ")
        put("lambda", "λ"); put("mu", "μ"); put("nu", "ν"); put("xi", "ξ")
        put("pi", "π"); put("varpi", "ϖ"); put("rho", "ρ"); put("varrho", "ϱ")
        put("sigma", "σ"); put("varsigma", "ς"); put("tau", "τ"); put("upsilon", "υ")
        put("phi", "φ"); put("varphi", "φ"); put("chi", "χ"); put("psi", "ψ"); put("omega", "ω")
        put("hbar", "ℏ"); put("ell", "ℓ"); put("emptyset", "∅"); put("varnothing", "∅")
        put("aleph", "ℵ"); put("wp", "℘"); put("Re", "ℜ"); put("Im", "ℑ")
        // Uppercase Greek
        put("Gamma", "Γ"); put("Delta", "Δ"); put("Theta", "Θ"); put("Lambda", "Λ")
        put("Xi", "Ξ"); put("Pi", "Π"); put("Sigma", "Σ"); put("Upsilon", "Υ")
        put("Phi", "Φ"); put("Psi", "Ψ"); put("Omega", "Ω")
        // Binary operators
        put("times", "×"); put("cdot", "·"); put("div", "÷"); put("pm", "±"); put("mp", "∓")
        put("bullet", "•"); put("star", "⋆"); put("ast", "∗"); put("circ", "∘")
        put("oplus", "⊕"); put("ominus", "⊖"); put("otimes", "⊗"); put("oslash", "⊘")
        put("cup", "∪"); put("cap", "∩"); put("setminus", "∖"); put("smallsetminus", "∖")
        put("wedge", "∧"); put("land", "∧"); put("vee", "∨"); put("lor", "∨")
        put("neg", "¬"); put("lnot", "¬"); put("dagger", "†"); put("ddagger", "‡")
        // Relations
        put("leq", "≤"); put("le", "≤"); put("geq", "≥"); put("ge", "≥")
        put("neq", "≠"); put("ne", "≠"); put("approx", "≈"); put("simeq", "≃")
        put("equiv", "≡"); put("sim", "∼"); put("cong", "≅"); put("propto", "∝")
        put("doteq", "≐"); put("asymp", "≍"); put("ll", "≪"); put("gg", "≫")
        put("in", "∈"); put("notin", "∉"); put("ni", "∋")
        put("subset", "⊂"); put("supset", "⊃"); put("subseteq", "⊆"); put("supseteq", "⊇")
        put("subsetneq", "⊊"); put("supsetneq", "⊋"); put("nsubseteq", "⊈")
        put("perp", "⊥"); put("parallel", "∥"); put("nparallel", "∦")
        put("mid", "∣"); put("nmid", "∤"); put("vdash", "⊢"); put("models", "⊨")
        // Arrows
        put("rightarrow", "→"); put("to", "→"); put("leftarrow", "←"); put("gets", "←")
        put("longrightarrow", "⟶"); put("longleftarrow", "⟵")
        put("Rightarrow", "⇒"); put("implies", "⇒"); put("Leftarrow", "⇐")
        put("Longrightarrow", "⟹"); put("Longleftarrow", "⟸")
        put("leftrightarrow", "↔"); put("Leftrightarrow", "⇔"); put("iff", "⇔")
        put("longleftrightarrow", "⟷"); put("Longleftrightarrow", "⟺")
        put("mapsto", "↦"); put("longmapsto", "⟼"); put("hookrightarrow", "↪"); put("rightleftharpoons", "⇌")
        put("uparrow", "↑"); put("downarrow", "↓"); put("updownarrow", "↕")
        put("Uparrow", "⇑"); put("Downarrow", "⇓"); put("rightharpoonup", "⇀")
        // Quantifiers, logic, calculus & big operators
        put("forall", "∀"); put("exists", "∃"); put("nexists", "∄"); put("therefore", "∴"); put("because", "∵")
        put("top", "⊤"); put("bot", "⊥"); put("infty", "∞"); put("partial", "∂"); put("nabla", "∇")
        put("sum", "∑"); put("prod", "∏"); put("coprod", "∐")
        put("int", "∫"); put("iint", "∬"); put("iiint", "∭"); put("oint", "∮")
        put("bigcup", "⋃"); put("bigcap", "⋂"); put("bigoplus", "⨁"); put("bigotimes", "⨂")
        put("bigvee", "⋁"); put("bigwedge", "⋀")
        // Geometry & misc
        put("angle", "∠"); put("measuredangle", "∡"); put("triangle", "△"); put("square", "□")
        put("cdots", "⋯"); put("ldots", "…"); put("dots", "…"); put("vdots", "⋮"); put("ddots", "⋱")
        put("prime", "′"); put("degree", "°"); put("backslash", "\\")
        // Delimiters as standalone symbols
        put("langle", "⟨"); put("rangle", "⟩")
        put("lfloor", "⌊"); put("rfloor", "⌋"); put("lceil", "⌈"); put("rceil", "⌉")
        put("vert", "|"); put("Vert", "‖"); put("|", "‖")
        // Escaped literals
        put("{", "{"); put("}", "}"); put("%", "%"); put("&", "&"); put("#", "#"); put("$", "$")
        put("_", "_")
        // Keep legacy `\,`, `\;`, `\ ` fallback entries for direct symbol callers
        put(",", " "); put(";", " "); put(" ", " ")
    }

    /** Spacing commands in em (negative for `\!`). */
    val SPACES: Map<String, Double> = mapOf(
        "," to 0.17,
        ":" to 0.22,
        ">" to 0.22,
        ";" to 0.28,
        " " to 0.28,
        "!" to -0.17,
        "enspace" to 0.5,
        "quad" to 1.0,
        "qquad" to 2.0,
    )

    /** Operators that stack limits above/below (or alongside) via [BigOp]. */
    val BIG_OPS: Set<String> = setOf(
        "sum", "prod", "coprod",
        "int", "iint", "iiint", "oint",
        "bigcup", "bigcap", "bigoplus", "bigotimes", "bigvee", "bigwedge",
        "lim", "limsup", "liminf", "max", "min", "sup", "inf",
    )

    /** Matrix/grid environment names mapped to `(leftDelim, rightDelim)`. */
    val MATRIX_ENVS: Map<String, Pair<String, String>> = mapOf(
        "matrix" to ("" to ""),
        "pmatrix" to ("(" to ")"),
        "bmatrix" to ("[" to "]"),
        "Bmatrix" to ("{" to "}"),
        "vmatrix" to ("|" to "|"),
        "Vmatrix" to ("‖" to "‖"),
        "smallmatrix" to ("(" to ")"),
        "cases" to ("{" to ""),
        "dcases" to ("{" to ""),
        "rcases" to ("" to "}"),
        "aligned" to ("" to ""),
        "align" to ("" to ""),
        "align*" to ("" to ""),
        "gathered" to ("" to ""),
        "gather" to ("" to ""),
        "gather*" to ("" to ""),
        "split" to ("" to ""),
        "array" to ("" to ""),
    )

    /** `\not` followed by a symbol/command mapped to its combined Unicode negation. */
    val NEGATED: Map<String, String> = mapOf(
        "=" to "≠",
        "≡" to "≢",
        "<" to "≮",
        ">" to "≯",
        "≤" to "≰",
        "≥" to "≱",
        "∈" to "∉",
        "⊂" to "⊄",
        "⊃" to "⊅",
        "⊆" to "⊈",
        "⊇" to "⊉",
        "≈" to "≉",
        "∼" to "≁",
        "≅" to "≇",
        "∥" to "∦",
        "∣" to "∤",
    )

    /** `\left`/`\right` command names mapped to canonical delimiter strings. */
    val DELIM_COMMANDS: Map<String, String> = mapOf(
        "{" to "{",
        "}" to "}",
        "lbrace" to "{",
        "rbrace" to "}",
        "lbrack" to "[",
        "rbrack" to "]",
        "|" to "‖",
        "Vert" to "‖",
        "vert" to "|",
        "langle" to "⟨",
        "rangle" to "⟩",
        "lfloor" to "⌊",
        "rfloor" to "⌋",
        "lceil" to "⌈",
        "rceil" to "⌉",
        "backslash" to "\\",
    )
}
