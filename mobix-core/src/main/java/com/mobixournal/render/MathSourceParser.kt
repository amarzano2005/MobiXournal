package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor

/**
 * Single dispatch point turning formula source text into a [LatexNode] tree according to its
 * [MathFlavor], keeping canvas renderers, live previews, PDF export, and SVG export in lockstep.
 */
object MathSourceParser {

    fun parse(source: String, flavor: MathFlavor = MathFlavor.LATEX): LatexNode = when (flavor) {
        MathFlavor.LATEX -> LatexParser.parse(source)
        MathFlavor.TYPST -> TypstMathParser.parse(source)
    }

    fun flavorOf(attr: String?): MathFlavor =
        if (attr.equals(MathFlavor.TYPST.name, ignoreCase = true)) MathFlavor.TYPST else MathFlavor.LATEX

    fun parse(source: String, flavorAttr: String?): LatexNode = parse(source, flavorOf(flavorAttr))
}
