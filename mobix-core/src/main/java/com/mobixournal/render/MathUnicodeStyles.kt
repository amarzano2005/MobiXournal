package com.mobixournal.render

/**
 * Visual font style applied to a formula subtree during layout and rendering.
 *
 * [AUTO] maps single Latin variables and lowercase Greek to Unicode Mathematical Italic glyphs so
 * the bundled single-face `STIX Two Math` font renders authentic academic math typography.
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
 * Maps ASCII letters, digits, and Greek letters to Unicode Mathematical Alphanumeric Symbols
 * supported directly by `STIXTwoMath-Regular.ttf` (a single-face OpenType MATH font with no
 * separate bold/italic font files).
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

    private val GREEK_LOWER: CharArray = "αβγδεζηθικλμνξοπρςστυφχψω".toCharArray()
    private val GREEK_VARIANTS: Map<Char, Int> = mapOf(
        '∂' to 0x1D715, 'ϵ' to 0x1D716, 'ϑ' to 0x1D717, 'ϰ' to 0x1D718, 'ϕ' to 0x1D719, 'ϱ' to 0x1D71A, 'ϖ' to 0x1D71B,
    )

    /** True when [style] maps ASCII/Greek chars into codepoints natively carried by `STIX Two Math`. */
    fun usesMathUnicode(style: MathFontStyle): Boolean = style != MathFontStyle.UPRIGHT

    /** Map [text] into Mathematical Alphanumeric codepoints for [style]. */
    fun map(text: String, style: MathFontStyle): String = when (style) {
        MathFontStyle.BLACKBOARD -> mapTable(text, BLACKBOARD)
        MathFontStyle.CALLIGRAPHIC -> mapTable(text, CALLIGRAPHIC)
        MathFontStyle.FRAKTUR -> mapTable(text, FRAKTUR)
        MathFontStyle.UPRIGHT -> text
        MathFontStyle.AUTO, MathFontStyle.ITALIC -> mapRange(text) { ch -> mathItalic(ch, includeGreek = style == MathFontStyle.AUTO || style == MathFontStyle.ITALIC) }
        MathFontStyle.BOLD -> mapRange(text, ::mathBold)
        MathFontStyle.BOLD_ITALIC -> mapRange(text, ::mathBoldItalic)
        MathFontStyle.SANS -> mapRange(text, ::mathSans)
        MathFontStyle.MONO -> mapRange(text, ::mathMono)
    }

    /** True when [cp] is an italic math letter or Greek symbol needing optical italic correction. */
    fun isItalicMathCodepoint(cp: Int): Boolean =
        cp == 0x210E || cp in 0x1D434..0x1D467 || cp in 0x1D468..0x1D49B ||
            cp in 0x1D6E2..0x1D71B || cp in 0x1D71C..0x1D755

    private fun mapTable(text: String, table: Map<Char, String>): String {
        val sb = StringBuilder(text.length * 2)
        for (ch in text) sb.append(table[ch] ?: ch)
        return sb.toString()
    }

    private inline fun mapRange(text: String, mapper: (Char) -> Int?): String {
        val sb = StringBuilder(text.length * 2)
        for (ch in text) {
            val cp = mapper(ch)
            if (cp != null) sb.appendCodePoint(cp) else sb.append(ch)
        }
        return sb.toString()
    }

    private fun mathItalic(ch: Char, includeGreek: Boolean): Int? = when (ch) {
        in 'A'..'Z' -> 0x1D434 + (ch - 'A')
        'h' -> 0x210E // Planck constant / italic h hole in U+1D44E..1D467
        in 'a'..'z' -> 0x1D44E + (ch - 'a')
        else -> if (includeGreek) {
            val gi = GREEK_LOWER.indexOf(ch)
            if (gi >= 0) 0x1D6FC + gi else GREEK_VARIANTS[ch]
        } else null
    }

    private fun mathBold(ch: Char): Int? = when (ch) {
        in 'A'..'Z' -> 0x1D400 + (ch - 'A')
        in 'a'..'z' -> 0x1D41A + (ch - 'a')
        in '0'..'9' -> 0x1D7CE + (ch - '0')
        else -> {
            val gi = GREEK_LOWER.indexOf(ch)
            if (gi >= 0) 0x1D6C2 + gi else null
        }
    }

    private fun mathBoldItalic(ch: Char): Int? = when (ch) {
        in 'A'..'Z' -> 0x1D468 + (ch - 'A')
        in 'a'..'z' -> 0x1D482 + (ch - 'a')
        else -> {
            val gi = GREEK_LOWER.indexOf(ch)
            if (gi >= 0) 0x1D736 + gi else null
        }
    }

    private fun mathSans(ch: Char): Int? = when (ch) {
        in 'A'..'Z' -> 0x1D5A0 + (ch - 'A')
        in 'a'..'z' -> 0x1D5BA + (ch - 'a')
        in '0'..'9' -> 0x1D7E2 + (ch - '0')
        else -> null
    }

    private fun mathMono(ch: Char): Int? = when (ch) {
        in 'A'..'Z' -> 0x1D670 + (ch - 'A')
        in 'a'..'z' -> 0x1D68A + (ch - 'a')
        in '0'..'9' -> 0x1D7F6 + (ch - '0')
        else -> null
    }
}
