package com.mobixournal.render

/**
 * Visual font style applied to a formula subtree during layout and rendering.
 *
 * [AUTO] lets [LatexLayout] choose italic for single Latin variables and upright for digits,
 * operators, and punctuation, preserving backwards compatibility with untagged [SymbolRun]s.
 */
enum class MathFontStyle {
    AUTO,
    ITALIC,
    UPRIGHT,
    BOLD,
    BOLD_ITALIC,
    SANS,
    MONO,
    BLACKBOARD,
    CALLIGRAPHIC,
    FRAKTUR,
}

/** Standard upright mathematical function names shared by both LaTeX and Typst parsers. */
internal val MATH_FUNCTIONS: Set<String> = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc",
    "arcsin", "arccos", "arctan", "arccot",
    "sinh", "cosh", "tanh", "coth",
    "ln", "log", "lg", "exp",
    "lim", "limsup", "liminf",
    "max", "min", "sup", "inf",
    "det", "dim", "ker", "deg", "gcd", "lcm",
    "mod", "bmod", "pmod", "arg", "Pr", "Re", "Im", "Tr", "tr", "sgn", "rank", "hom", "dom", "cod", "span",
)

/**
 * Maps ASCII letters/digits to Unicode Mathematical Alphanumeric Symbols for blackboard-bold
 * (`\mathbb` / `bb`), calligraphic (`\mathcal` / `cal`), and fraktur (`\mathfrak` / `frak`) runs.
 * Characters with no Unicode equivalent pass through unchanged.
 */
internal object MathUnicodeStyles {

    private val BLACKBOARD: Map<Char, String> = mapOf(
        'A' to "𝔸", 'B' to "𝔹", 'C' to "ℂ", 'D' to "𝔻", 'E' to "𝔼", 'F' to "𝔽", 'G' to "𝔾",
        'H' to "ℍ", 'I' to "𝕀", 'J' to "𝕁", 'K' to "𝕂", 'L' to "𝕃", 'M' to "𝕄", 'N' to "ℕ",
        'O' to "𝕆", 'P' to "ℙ", 'Q' to "ℚ", 'R' to "ℝ", 'S' to "𝕊", 'T' to "𝕋", 'U' to "𝕌",
        'V' to "𝕍", 'W' to "𝕎", 'X' to "𝕏", 'Y' to "𝕐", 'Z' to "ℤ",
        '0' to "𝟘", '1' to "𝟙", '2' to "𝟚", '3' to "𝟛", '4' to "𝟜",
        '5' to "𝟝", '6' to "𝟞", '7' to "𝟟", '8' to "𝟠", '9' to "𝟡",
    )

    private val CALLIGRAPHIC: Map<Char, String> = mapOf(
        'A' to "𝒜", 'B' to "ℬ", 'C' to "𝒞", 'D' to "𝒟", 'E' to "ℰ", 'F' to "ℱ", 'G' to "𝒢",
        'H' to "ℋ", 'I' to "ℐ", 'J' to "𝒥", 'K' to "𝒦", 'L' to "ℒ", 'M' to "ℳ", 'N' to "𝒩",
        'O' to "𝒪", 'P' to "𝒫", 'Q' to "𝒬", 'R' to "ℛ", 'S' to "𝒮", 'T' to "𝒯", 'U' to "𝒰",
        'V' to "𝒱", 'W' to "𝒲", 'X' to "𝒳", 'Y' to "𝒴", 'Z' to "𝒵",
    )

    private val FRAKTUR: Map<Char, String> = mapOf(
        'A' to "𝔄", 'B' to "𝔅", 'C' to "ℭ", 'D' to "𝔇", 'E' to "𝔈", 'F' to "𝔉", 'G' to "𝔊",
        'H' to "ℌ", 'I' to "ℑ", 'J' to "𝔍", 'K' to "𝔎", 'L' to "𝔏", 'M' to "𝔐", 'N' to "𝔑",
        'O' to "𝔒", 'P' to "𝔓", 'Q' to "𝔔", 'R' to "ℜ", 'S' to "𝔖", 'T' to "𝔗", 'U' to "𝔘",
        'V' to "𝔙", 'W' to "𝔚", 'X' to "𝔛", 'Y' to "𝔜", 'Z' to "ℨ",
        'a' to "𝔞", 'b' to "𝔟", 'c' to "𝔠", 'd' to "𝔡", 'e' to "𝔢", 'f' to "𝔣", 'g' to "𝔤",
        'h' to "𝔥", 'i' to "𝔦", 'j' to "𝔧", 'k' to "𝔨", 'l' to "𝔩", 'm' to "𝔪", 'n' to "𝔫",
        'o' to "𝔬", 'p' to "𝔭", 'q' to "𝔮", 'r' to "𝔯", 's' to "𝔰", 't' to "𝔱", 'u' to "𝔲",
        'v' to "𝔳", 'w' to "𝔴", 'x' to "𝔵", 'y' to "𝔶", 'z' to "𝔷",
    )

    fun map(text: String, style: MathFontStyle): String {
        val table = when (style) {
            MathFontStyle.BLACKBOARD -> BLACKBOARD
            MathFontStyle.CALLIGRAPHIC -> CALLIGRAPHIC
            MathFontStyle.FRAKTUR -> FRAKTUR
            else -> return text
        }
        val sb = StringBuilder(text.length * 2)
        for (ch in text) sb.append(table[ch] ?: ch)
        return sb.toString()
    }
}
