package com.mobixournal.render

import com.mobixournal.format.FontDescription

/**
 * Shared catalog mapping `.xopp` / `.mobix` font families onto bundled TrueType font assets
 * (`DejaVu Sans`, `DejaVu Sans Mono`, and `Liberation Sans / Serif / Mono`) carried identically
 * by both Android (`app/src/main/assets/fonts/`) and Desktop (`desktop/src/main/resources/fonts/`).
 *
 * Keeps both shells rendering the same glyphs and wrapping at identical boundaries on screen
 * and in exported PDFs, instead of falling back to OEM Android system fonts or PDF Base-14 Helvetica.
 */
enum class BundledFontGroup {
    DEJAVU_SANS,
    DEJAVU_MONO,
    LIBERATION_SANS,
    LIBERATION_SERIF,
    LIBERATION_MONO,
    STIX_TWO_MATH,
}

object BundledFontCatalog {

    /**
     * Resolve the bundled group for [family]. When [allowFallback] is true, unbundled family names
     * (excluding `"Inter"`, which uses dedicated bundled files, and `"Helvetica"`, which keeps
     * explicit Base-14 semantics) resolve to the closest Liberation Sans / Serif / Mono family.
     */
    fun groupFor(family: String, allowFallback: Boolean = false): BundledFontGroup? {
        val key = FontDescription.parse(family).family.trim().lowercase()
        return when {
            key == "inter" || key == "helvetica" -> null
            key == "stix two math" || key == "stixtwomath" || key == "math" ->
                BundledFontGroup.STIX_TWO_MATH
            key == "sans" || key == "sans-serif" || key == "dejavu sans" || key == "dejavusans" ->
                BundledFontGroup.DEJAVU_SANS
            key == "monospace" || key == "mono" || key == "dejavu sans mono" || key == "dejavusansmono" ->
                BundledFontGroup.DEJAVU_MONO
            key == "arial" || key == "liberation sans" || key == "liberationsans" ||
                key == "segoe ui" || key == "calibri" ->
                BundledFontGroup.LIBERATION_SANS
            key == "serif" || key == "times" || key == "times new roman" ||
                key == "georgia" || key == "cambria" ||
                key == "liberation serif" || key == "liberationserif" ->
                BundledFontGroup.LIBERATION_SERIF
            key == "courier new" || key == "courier" || key == "jetbrains mono" ||
                key == "consolas" || key == "liberation mono" || key == "liberationmono" ->
                BundledFontGroup.LIBERATION_MONO
            !allowFallback -> null
            "mono" in key -> BundledFontGroup.LIBERATION_MONO
            "serif" in key && "sans" !in key -> BundledFontGroup.LIBERATION_SERIF
            else -> BundledFontGroup.LIBERATION_SANS
        }
    }

    /** Relative font asset path inside `fonts/` for [group], [bold], and [italic]. */
    fun assetPath(group: BundledFontGroup, bold: Boolean, italic: Boolean): String = when (group) {
        BundledFontGroup.DEJAVU_SANS ->
            PdfBundledFace.of(PdfFontFace(PdfFamily.SANS, bold, italic)).assetPath
        BundledFontGroup.DEJAVU_MONO -> PdfBundledFace.MONOSPACE.assetPath
        BundledFontGroup.LIBERATION_SANS -> "fonts/LiberationSans-${styleSuffix(bold, italic)}.ttf"
        BundledFontGroup.LIBERATION_SERIF -> "fonts/LiberationSerif-${styleSuffix(bold, italic)}.ttf"
        BundledFontGroup.LIBERATION_MONO -> "fonts/LiberationMono-${styleSuffix(bold, italic)}.ttf"
        BundledFontGroup.STIX_TWO_MATH -> "fonts/STIXTwoMath-Regular.ttf"
    }

    /** Convenience overload resolving [family] directly to a bundled font asset path, or null. */
    fun assetPath(
        family: String,
        bold: Boolean,
        italic: Boolean,
        allowFallback: Boolean = false,
    ): String? = groupFor(family, allowFallback)?.let { assetPath(it, bold, italic) }

    private fun styleSuffix(bold: Boolean, italic: Boolean): String = when {
        bold && italic -> "BoldItalic"
        bold -> "Bold"
        italic -> "Italic"
        else -> "Regular"
    }
}
