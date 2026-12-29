package com.mobixournal.render

import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.TexImageElement

/**
 * How a living math block becomes `.xopp`'s only math element: a `<teximage>`.
 *
 * Desktop Xournal++ stores a formula as the pixels it rendered plus, in newer files, the LaTeX source
 * in the element's `text` attribute. A math block has no pixels of its own — its source is the
 * authority — so the export writes the source (the desktop application typesets it on open) and marks
 * a non-LaTeX source and optional MobiXournal appearance attributes cleanly on `<teximage>`.
 *
 * One definition, three callers: the `.xopp` synthesis bridge, the direct writer, and the PDF plan's
 * fallback for a source this build cannot lay out. Screen and export therefore cannot disagree about
 * which box a formula occupies or which colour it is.
 */
object MathBlockInk {

    /** The attribute carrying a Typst marker, so a re-import does not read Typst as LaTeX. */
    const val FLAVOR_ATTR: String = "mobixMathFlavor"

    /** Optional horizontal alignment attribute (`LEFT`, `CENTER`, `RIGHT`). */
    const val ALIGN_ATTR: String = "mobixMathAlign"

    /** Optional explicit base font size in points. */
    const val FONT_SIZE_ATTR: String = "mobixMathFontSize"

    /** Optional callout box background fill colour encoded as `#RRGGBBAA` or `#AARRGGBB` hex (`0xAARRGGBB`). */
    const val BG_COLOR_ATTR: String = "mobixMathBgColor"

    /** Parse [ALIGN_ATTR] safely, defaulting to [MathAlign.CENTER]. */
    fun alignOf(raw: String?): MathAlign =
        raw?.trim()?.let { v -> MathAlign.entries.firstOrNull { it.name.equals(v, ignoreCase = true) } }
            ?: MathAlign.CENTER

    /** Parse [FONT_SIZE_ATTR] safely, returning null when absent or non-positive. */
    fun fontSizeOf(raw: String?): Double? =
        raw?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /** Parse [BG_COLOR_ATTR] safely (accepts `#AARRGGBB` or `0xAARRGGBB` or signed/unsigned int hex). */
    fun bgColorOf(raw: String?): Int? {
        val clean = raw?.trim()?.removePrefix("#")?.removePrefix("0x")?.removePrefix("0X") ?: return null
        if (clean.length != 8 && clean.length != 6) return null
        val value = clean.toLongOrNull(16) ?: return null
        return if (clean.length == 6) (0xFF000000L or value).toInt() else value.toInt()
    }

    /** Encode an ARGB int for [BG_COLOR_ATTR] as `#AARRGGBB`. */
    fun encodeBgColor(argb: Int): String = "#%08X".format(argb)

    /** [block] as the `<teximage>` a `.xopp` carries. */
    fun texImage(block: MathBlockElement): TexImageElement = TexImageElement(
        left = block.left,
        top = block.top,
        right = block.right,
        bottom = block.bottom,
        latex = block.source,
        color = block.color,
        data = null,
        latexInAttribute = true,
        extraAttrs = buildMap {
            putAll(block.extraAttrs)
            if (block.flavor != MathFlavor.LATEX) put(FLAVOR_ATTR, block.flavor.name) else remove(FLAVOR_ATTR)
            if (block.align != MathAlign.CENTER) put(ALIGN_ATTR, block.align.name) else remove(ALIGN_ATTR)
            val fs = block.fontSizePt?.takeIf { it.isFinite() && it > 0.0 }
            if (fs != null) put(FONT_SIZE_ATTR, fs.toString()) else remove(FONT_SIZE_ATTR)
            val bg = block.backgroundColor
            if (bg != null) put(BG_COLOR_ATTR, encodeBgColor(bg)) else remove(BG_COLOR_ATTR)
        },
        // A TexImage is a `.xopp` element whose identity is minted on import; the block's id stays on
        // the `.mobix` side, and the synthesis bridge's metadata claim is what restores it.
        id = block.id,
    )
}
