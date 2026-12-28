package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor

/**
 * Strips matching outer math-mode delimiters for parsing only — the stored formula source stays
 * untouched. Prevents pasted snippets like `$$x = 1$$`, `$x = 1$`, `\[x = 1\]`, or `\(x = 1\)`
 * from rendering literal delimiter glyphs around the typeset expression.
 */
internal fun stripOuterMathDelimiters(raw: String, flavor: MathFlavor): String {
    var s = raw.trim()
    while (s.isNotEmpty()) {
        val next = when {
            s.length >= 4 && s.startsWith("$$") && s.endsWith("$$") ->
                s.substring(2, s.length - 2).trim()
            s.length >= 2 && s.startsWith("$") && s.endsWith("$") && !s.endsWith("\\$") ->
                s.substring(1, s.length - 1).trim()
            flavor == MathFlavor.LATEX && s.length >= 4 && s.startsWith("\\[") && s.endsWith("\\]") ->
                s.substring(2, s.length - 2).trim()
            flavor == MathFlavor.LATEX && s.length >= 4 && s.startsWith("\\(") && s.endsWith("\\)") ->
                s.substring(2, s.length - 2).trim()
            else -> return s
        }
        s = next
    }
    return s
}
