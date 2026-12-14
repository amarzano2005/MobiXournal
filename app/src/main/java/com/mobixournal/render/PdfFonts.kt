package com.mobixournal.render

import android.content.res.AssetManager
import android.content.res.Resources
import com.mobixournal.R
import java.util.WeakHashMap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font

/**
 * Loads the app's bundled Unicode fonts and embeds them into a [PDDocument].
 *
 * A PDF's built-in base-14 fonts only encode WinAnsi, so anything outside Latin-1 — CJK, Cyrillic,
 * Greek, box drawing, emoji — is lost, and unbundled UI families would fall back to Base-14 Helvetica
 * with different widths. [loadNamed] resolves every curated UI family through [BundledFontCatalog]
 * (`DejaVu Sans`, `DejaVu Sans Mono`, `Liberation Sans / Serif / Mono` from `app/src/main/assets/fonts/`,
 * and `Inter` from `res/font/`) so screen and PDF share the same glyphs and metrics.
 *
 * Fonts must be embedded per-document, so instances are weakly keyed per [PDDocument] instance.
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

    private val lock = Any()
    private val cache = WeakHashMap<PDDocument, HashMap<PdfBundledFace, Embedded>>()
    private val namedCache = WeakHashMap<PDDocument, HashMap<String, Embedded?>>()

    /**
     * Embed [face] into [doc], reusing the instance if it is already embedded there. Throws
     * [java.io.IOException] if the asset is missing or unreadable — a packaging error, not something
     * a caller can recover from.
     */
    fun load(doc: PDDocument, face: PdfBundledFace): Embedded = synchronized(lock) {
        val docMap = cache.getOrPut(doc) { HashMap() }
        docMap.getOrPut(face) {
            val font = assets.open(face.assetPath).use { PDType0Font.load(doc, it, true) }
            Embedded(font, GlyphSanitizer { s -> runCatching { font.getStringWidth(s) }.isSuccess })
        }
    }

    /**
     * Embed the bundled TrueType face matching [family], [bold], [italic] (`DejaVu Sans/Mono`, `Inter`,
     * or `Liberation Sans/Serif/Mono` via [BundledFontCatalog]), or null (`"Helvetica"` preserves Base-14).
     */
    fun loadNamed(doc: PDDocument, family: String, bold: Boolean, italic: Boolean): Embedded? {
        val key = family.trim().lowercase()
        val group = BundledFontCatalog.groupFor(family, allowFallback = true)
        when (group) {
            BundledFontGroup.DEJAVU_SANS ->
                return load(doc, PdfBundledFace.of(PdfFontFace(PdfFamily.SANS, bold, italic)))
            BundledFontGroup.DEJAVU_MONO ->
                return load(doc, PdfBundledFace.MONOSPACE)
            else -> Unit
        }
        val assetKey = if (key == "inter") "inter:$bold" else BundledFontCatalog.assetPath(family, bold, italic, allowFallback = true)
            ?: return null
        return synchronized(lock) {
            val docMap = namedCache.getOrPut(doc) { HashMap() }
            if (docMap.containsKey(assetKey)) return@synchronized docMap[assetKey]
            val loaded = if (key == "inter") {
                resources?.let { res ->
                    val resId = if (bold) R.font.inter_bold else R.font.inter_regular
                    runCatching { res.openRawResource(resId).use { PDType0Font.load(doc, it, true) } }
                        .getOrNull()?.let { f ->
                            Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                        }
                }
            } else {
                runCatching { assets.open(assetKey).use { PDType0Font.load(doc, it, true) } }
                    .getOrNull()?.let { f ->
                        Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                    }
            }
            docMap[assetKey] = loaded
            loaded
        }
    }

    /** Drop cached fonts for [doc]. Call once the document is saved and closed. */
    fun release(doc: PDDocument) = synchronized(lock) {
        cache.remove(doc)
        namedCache.remove(doc)
        Unit
    }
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
