package com.mobixournal.render

import android.content.res.AssetManager
import android.content.res.Resources
import com.mobixournal.R
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font

/**
 * Loads the app's bundled Unicode fonts and embeds them into a [PDDocument].
 *
 * A PDF's built-in base-14 fonts only encode WinAnsi, so
 * anything outside Latin-1 — CJK, Cyrillic, Greek, box drawing, emoji — is lost. An imported plain
 * text file is arbitrary UTF-8, so the text-import path (see [TextPaginator] and the generated PDF
 * background) draws with these embedded `PDType0Font`s instead: PDFBox subsets them into the output,
 * so the file stays small and renders identically everywhere without the font installed.
 *
 * The bundled faces are **DejaVu Sans** (proportional, with its bold, oblique and bold-oblique
 * companions for markdown emphasis), **DejaVu Sans Mono** (monospace) from `app/src/main/assets/fonts/`,
 * and **Inter** from `res/font/`. See `docs/pdf.md` for details.
 *
 * Fonts must be embedded per-document, so instances are cached by the [PDDocument] they were loaded
 * into; hold one [PdfFonts] for the app and call [load] as often as you like.
 */
class PdfFonts(
    private val assets: AssetManager,
    private val resources: Resources? = null,
) {

    /**
     * A font embedded in one document, paired with the [GlyphSanitizer] that keeps unsupported
     * codepoints from throwing, plus the metrics [TextPaginator] needs to wrap against it.
     */
    class Embedded(val font: PDFont, private val sanitizer: GlyphSanitizer) {

        /** [text] with every codepoint this font can't encode replaced by a substitution glyph. */
        fun sanitize(text: String): String = sanitizer.sanitize(text)

        /** True when every glyph in [text] can be drawn by [font] without fallback. */
        fun canEncode(text: String): Boolean =
            text.isEmpty() || runCatching { font.getStringWidth(text) }.isSuccess

        /** Width of [text] at [sizePt], in points. Sanitises first, so it never throws on odd input. */
        fun widthPt(text: String, sizePt: Double): Float =
            runCatching { font.getStringWidth(sanitize(text)) / 1000f * sizePt.toFloat() }.getOrDefault(0f)

        /** A measurer for [TextPaginator.layout]/[TextPaginator.wrap] at a fixed size. */
        fun measurer(sizePt: Double): (String) -> Float = { widthPt(it, sizePt) }
    }

    private val cache = HashMap<Key, Embedded>()
    private val namedCache = HashMap<NamedKey, Embedded?>()

    /**
     * Embed [face] into [doc], reusing the instance if it is already embedded there. Throws
     * [java.io.IOException] if the asset is missing or unreadable — a packaging error, not something
     * a caller can recover from.
     */
    fun load(doc: PDDocument, face: PdfBundledFace): Embedded = cache.getOrPut(Key(System.identityHashCode(doc), face)) {
        val font = assets.open(face.assetPath).use { PDType0Font.load(doc, it, true) }
        Embedded(font, GlyphSanitizer { s -> runCatching { font.getStringWidth(s) }.isSuccess })
    }

    /**
     * Try to embed the bundled TrueType face matching [family], [bold], [italic] (`Sans`/`DejaVu Sans`,
     * `Monospace`/`DejaVu Sans Mono`, or `Inter`), or null if unavailable.
     */
    fun loadNamed(doc: PDDocument, family: String, bold: Boolean, italic: Boolean): Embedded? {
        val key = family.trim().lowercase()
        when (key) {
            "sans", "sans-serif", "dejavu sans", "dejavusans" ->
                return load(doc, PdfBundledFace.of(PdfFontFace(PdfFamily.SANS, bold, italic)))
            "monospace", "mono", "dejavu sans mono", "dejavusansmono" ->
                return load(doc, PdfBundledFace.MONOSPACE)
        }
        val cacheKey = NamedKey(System.identityHashCode(doc), key, bold, italic)
        if (namedCache.containsKey(cacheKey)) return namedCache[cacheKey]
        val loaded = when (key) {
            "inter" -> {
                val res = resources
                if (res != null) {
                    val resId = if (bold) R.font.inter_bold else R.font.inter_regular
                    runCatching {
                        res.openRawResource(resId).use { PDType0Font.load(doc, it, true) }
                    }.getOrNull()?.let { f ->
                        Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                    }
                } else {
                    null
                }
            }
            else -> null
        }
        namedCache[cacheKey] = loaded
        return loaded
    }

    /** Drop cached fonts for [doc]. Call once the document is saved and closed. */
    fun release(doc: PDDocument) {
        val id = System.identityHashCode(doc)
        cache.keys.removeAll { it.docId == id }
        namedCache.keys.removeAll { it.docId == id }
    }

    private data class Key(val docId: Int, val face: PdfBundledFace)
    private data class NamedKey(val docId: Int, val family: String, val bold: Boolean, val italic: Boolean)
}

/**
 * Where the **page export** finds the bundled Unicode faces.
 *
 * A [com.mobixournal.render.PdfPagePlan] op names a [PdfBundledFace], but the paths that replay one —
 * saving from the canvas, and the snapshot exporter a share runs — have no `Context` to open an asset
 * with. The activity registers its [PdfFonts] once at start-up ([useExportFonts]), the JVM tests register
 * the same faces read off disk, and this is the seam they meet at. **Null** means no bundled face is
 * available at all, and a run that needs one is left undrawn rather than printed in the wrong glyphs.
 */
internal var exportFonts: ((PDDocument, PdfBundledFace) -> PdfFonts.Embedded)? = null

/** Optional loader for named TrueType families (`Inter`, `DejaVu Sans`, etc.) during PDF export. */
internal var exportNamedFonts: ((PDDocument, String, Boolean, Boolean) -> PdfFonts.Embedded?)? = null

/** Register the fonts [PdfVectorPainter] embeds for a run that WinAnsi cannot carry or for named faces. */
internal fun useExportFonts(fonts: PdfFonts) {
    exportFonts = { doc, face -> fonts.load(doc, face) }
    exportNamedFonts = { doc, family, bold, italic -> fonts.loadNamed(doc, family, bold, italic) }
}
