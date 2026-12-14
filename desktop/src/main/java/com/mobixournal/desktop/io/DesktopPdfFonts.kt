package com.mobixournal.desktop.io

import com.mobixournal.desktop.tools.DesktopFontFiles
import com.mobixournal.render.GlyphSanitizer
import com.mobixournal.render.PdfBundledFace
import com.mobixournal.render.PdfFamily
import com.mobixournal.render.PdfFontFace
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType0Font

/**
 * Loads the window's bundled Unicode faces and embeds them into a [PDDocument] — the PC's half of the
 * rule `PdfFonts` states for the tablet, so both shells typeset the same run in the same face.
 *
 * The same five DejaVu files the app carries live under `desktop/src/main/resources/fonts` (copied from
 * `app/src/main/assets/fonts`, with `LICENSE.txt` beside them: Bitstream Vera + Arev, the DejaVu changes
 * in the public domain). A [PdfBundledFace] names its file ([PdfBundledFace.assetPath]), so the plan stays
 * platform-free and this is where that path becomes a stream on the classpath.
 *
 * `PDType0Font.load(doc, stream, subset = true)` subsets the face into the export and writes the
 * `ToUnicode` map with it, so a Greek or Cyrillic run is **drawn and copyable**, not just readable on
 * screen. Fonts are embedded per document, so instances are cached by the document they were loaded into.
 */
internal class DesktopPdfFonts {

    /**
     * A face embedded in one document, paired with the [GlyphSanitizer] that keeps a codepoint this face
     * cannot draw from throwing mid-export — the same last resort the tablet uses (a visible U+FFFD,
     * never a `?`).
     */
    class Embedded(val font: PDFont, private val sanitizer: GlyphSanitizer) {

        /** [text] with every codepoint this face cannot draw replaced by the visible substitute. */
        fun sanitize(text: String): String = sanitizer.sanitize(text)

        /** True when every glyph in [text] can be drawn by [font] without fallback. */
        fun canEncode(text: String): Boolean =
            text.isEmpty() || runCatching { font.getStringWidth(text) }.isSuccess
    }

    private val cache = HashMap<Key, Embedded>()
    private val namedCache = HashMap<NamedKey, Embedded?>()

    /**
     * Embed [face] into [doc], reusing the instance if it is already there. Throws [IllegalStateException]
     * when the resource is missing — a packaging error rather than something an export can recover from.
     */
    fun load(doc: PDDocument, face: PdfBundledFace): Embedded =
        cache.getOrPut(Key(System.identityHashCode(doc), face)) {
            val stream = javaClass.getResourceAsStream("/" + face.assetPath)
                ?: throw IllegalStateException("bundled PDF font missing: ${face.assetPath}")
            val font = stream.use { PDType0Font.load(doc, it, true) }
            Embedded(font, GlyphSanitizer { s -> runCatching { font.getStringWidth(s) }.isSuccess })
        }

    /**
     * Try to embed the actual TrueType face matching [family], [bold], [italic] (`Sans`/`DejaVu Sans`,
     * `Monospace`/`DejaVu Sans Mono`, `Inter`, or installed Windows TTFs), or null if unavailable.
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
        val loaded: Embedded? = when (key) {
            "inter" -> {
                val path = if (bold) "fonts/inter_bold.ttf" else "fonts/inter_regular.ttf"
                javaClass.getResourceAsStream("/$path")?.use { stream ->
                    runCatching { PDType0Font.load(doc, stream, true) }.getOrNull()?.let { f ->
                        Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                    }
                }
            }
            "arial" -> {
                DesktopFontFiles.resolveSystemFontFile(family, bold, italic, ttfOnly = true)?.let { file ->
                    runCatching {
                        file.inputStream().use { stream -> PDType0Font.load(doc, stream, true) }
                    }.getOrNull()?.let { f ->
                        Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                    }
                } ?: load(doc, PdfBundledFace.of(PdfFontFace(PdfFamily.SANS, bold, italic)))
            }
            else -> DesktopFontFiles.resolveSystemFontFile(family, bold, italic, ttfOnly = true)?.let { file ->
                runCatching {
                    file.inputStream().use { stream -> PDType0Font.load(doc, stream, true) }
                }.getOrNull()?.let { f ->
                    Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                }
            }
        }
        namedCache[cacheKey] = loaded
        return loaded
    }

    private data class Key(val docId: Int, val face: PdfBundledFace)
    private data class NamedKey(val docId: Int, val family: String, val bold: Boolean, val italic: Boolean)
}
