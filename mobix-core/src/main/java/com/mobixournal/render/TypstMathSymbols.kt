package com.mobixournal.render

/**
 * Symbol, dotted-identifier, and big-operator tables for [TypstMathParser].
 */
internal object TypstMathSymbols {

    /** Typst math identifier / dotted name → Unicode glyph. */
    val SYMBOLS: Map<String, String> = mapOf(
        // Lowercase Greek
        "alpha" to "α", "alpha.alt" to "α", "beta" to "β", "beta.alt" to "β",
        "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "epsilon.alt" to "ϵ",
        "zeta" to "ζ", "eta" to "η", "theta" to "θ", "theta.alt" to "ϑ",
        "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ",
        "nu" to "ν", "xi" to "ξ", "pi" to "π", "pi.alt" to "ϖ",
        "rho" to "ρ", "rho.alt" to "ϱ", "sigma" to "σ", "sigma.alt" to "ς",
        "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "phi.alt" to "ϕ",
        "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        // Uppercase Greek
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        // Constants & letters
        "oo" to "∞", "infinity" to "∞", "hbar" to "ℏ", "planck.reduce" to "ℏ",
        "ell" to "ℓ", "emptyset" to "∅", "nothing" to "∅", "dif" to "d",
        "RR" to "ℝ", "NN" to "ℕ", "ZZ" to "ℤ", "QQ" to "ℚ", "CC" to "ℂ",
        "PP" to "ℙ", "HH" to "ℍ", "EE" to "𝔼", "FF" to "𝔽",
        // Operators & binary symbols
        "times" to "×", "dot" to "·", "dot.op" to "·", "dot.c" to "·", "cdot" to "·", "div" to "÷",
        "pm" to "±", "plus.minus" to "±", "mp" to "∓", "minus.plus" to "∓",
        "plus.o" to "⊕", "minus.o" to "⊖", "times.o" to "⊗", "div.o" to "⊘",
        "circle.tiny" to "∘", "circle.stroked.tiny" to "∘", "star" to "⋆", "star.op" to "⋆",
        "ast" to "∗", "bullet" to "•", "setminus" to "∖", "without" to "∖",
        // Relations
        "approx" to "≈", "equiv" to "≡", "eq.equiv" to "≡", "eq.not" to "≠", "eq.def" to "≔",
        "eq.colon" to "≕", "eq.triple" to "≡", "lt.eq" to "≤", "gt.eq" to "≥",
        "lt.double" to "≪", "gt.double" to "≫", "prop" to "∝", "tilde.op" to "∼",
        "tilde.equiv" to "≃", "tilde.eq" to "≃", "cong" to "≅",
        "in" to "∈", "in.not" to "∉", "notin" to "∉", "in.rev" to "∋",
        "subset" to "⊂", "subset.eq" to "⊆", "subset.neq" to "⊊",
        "supset" to "⊃", "supset.eq" to "⊇", "supset.neq" to "⊋",
        "union" to "∪", "cup" to "∪", "sect" to "∩", "cap" to "∩",
        "union.big" to "⋃", "sect.big" to "⋂",
        "and" to "∧", "or" to "∨", "not" to "¬", "xor" to "⊕",
        "perp" to "⊥", "bot" to "⊥", "top" to "⊤", "parallel" to "∥",
        "vdash" to "⊢", "models" to "⊨", "therefore" to "∴", "because" to "∵",
        // Arrows
        "arrow.r" to "→", "arrow.r.long" to "⟶", "arrow.l" to "←", "arrow.l.long" to "⟵",
        "arrow.l.r" to "↔", "arrow.l.r.long" to "⟷",
        "arrow.r.double" to "⇒", "arrow.r.double.long" to "⟹",
        "arrow.l.double" to "⇐", "arrow.l.double.long" to "⟸",
        "arrow.l.r.double" to "⇔", "arrow.l.r.double.long" to "⟺",
        "arrow.r.bar" to "↦", "arrow.r.long.bar" to "⟼",
        "arrow.t" to "↑", "arrow.b" to "↓", "arrow.t.b" to "↕",
        "arrow.r.hook" to "↪", "arrow.r.harpoon" to "⇀",
        "implies" to "⇒", "iff" to "⇔",
        // Big operators & calculus
        "sum" to "∑", "prod" to "∏", "product" to "∏", "product.co" to "∐",
        "int" to "∫", "integral" to "∫", "integral.double" to "∬",
        "integral.triple" to "∭", "integral.cont" to "∮", "oint" to "∮",
        "partial" to "∂", "diff" to "∂", "nabla" to "∇", "grad" to "∇",
        // Quantifiers, geometry & dots
        "forall" to "∀", "exists" to "∃", "exists.not" to "∄",
        "angle" to "∠", "angle.l" to "⟨", "angle.r" to "⟩",
        "chevron.l" to "⟨", "chevron.r" to "⟩",
        "floor.l" to "⌊", "floor.r" to "⌋", "ceil.l" to "⌈", "ceil.r" to "⌉",
        "bar.v" to "|", "bar.v.double" to "‖",
        "dots" to "…", "dots.c" to "⋯", "dots.h" to "…", "dots.v" to "⋮", "dots.down" to "⋱",
        "prime" to "′", "degree" to "°",
        // Spacing keywords handled in parser; keep safe fallbacks
        "quad" to " ", "wide" to "  ",
    )

    /** Typst spacing keywords in em. */
    val SPACES: Map<String, Double> = mapOf(
        "thin" to 0.17,
        "med" to 0.22,
        "thick" to 0.28,
        "quad" to 1.0,
        "wide" to 2.0,
        "space" to 0.28,
    )

    /** Operators that build [BigOp] nodes when given `_` / `^` limits. */
    val BIG_OPS: Set<String> = setOf(
        "∑", "∏", "∐", "∫", "∬", "∭", "∮", "⋃", "⋂",
        "lim", "limsup", "liminf", "max", "min", "sup", "inf",
    )

    /** Recognized named option keys inside `mat(...)` / `cases(...)`. */
    val MATRIX_OPTIONS: Set<String> = setOf("delim", "align", "gap", "row-gap", "column-gap", "augment")

    /** Delimiter character pairs accepted by `lr(...)` and `delim:`. */
    val LR_DELIM_OPEN: Set<String> = setOf("(", "[", "{", "|", "‖", "⟨", "⌊", "⌈")
    val LR_DELIM_CLOSE: Set<String> = setOf(")", "]", "}", "|", "‖", "⟩", "⌋", "⌉")

    /** Recognized named option keys inside `cancel(...)` and `text(...)`. */
    val CANCEL_OPTIONS: Set<String> = setOf("inverted", "cross", "angle", "stroke", "length")
}
