package com.mobixournal.desktop.io

import com.mobixournal.desktop.tools.DesktopFontFiles
import com.mobixournal.render.BundledFontCatalog
import com.mobixournal.render.BundledFontGroup
import com.mobixournal.render.GlyphSanitizer
import com.mobixournal.render.PdfBundledFace
import com.mobixournal.render.PdfFamily
import com.mobixournal.render.PdfFontFace
import java.io.Closeable
import java.io.File
import java.util.WeakHashMap
import org.apache.fontbox.ttf.TrueTypeCollection
import org.apache.fontbox.ttf.TrueTypeFont
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType0Font

/**
 * Loads the window's bundled Unicode faces and embeds them into a [PDDocument] — the PC's half of the
 * rule `PdfFonts` states for the tablet, so both shells typeset the same run in the same face.
 *
 * The DejaVu and Liberation font families live under `desktop/src/main/resources/fonts` (matching
 * `app/src/main/assets/fonts`, with `LICENSE.txt` and `LICENSE-LIBERATION.txt` beside them).
 * `PDType0Font.load(doc, stream, subset = true)` subsets each face into the export and writes its
 * `ToUnicode` map, so fonts render and copy back identically on any reader. Fonts are cached weakly per
 * document; [close] releases any open Windows `.ttc` handles after `doc.save()` completes.
 */
internal class DesktopPdfFonts : Closeable {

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

    private val lock = Any()
    private val cache = WeakHashMap<PDDocument, HashMap<PdfBundledFace, Embedded>>()
    private val namedCache = WeakHashMap<PDDocument, HashMap<String, Embedded?>>()
    private val openCollections = ArrayList<TrueTypeCollection>()

    /**
     * Embed [face] into [doc], reusing the instance if it is already there. Throws [IllegalStateException]
     * when the resource is missing — a packaging error rather than something an export can recover from.
     */
    fun load(doc: PDDocument, face: PdfBundledFace): Embedded = synchronized(lock) {
        val docMap = cache.getOrPut(doc) { HashMap() }
        docMap.getOrPut(face) {
            val stream = javaClass.getResourceAsStream("/" + face.assetPath)
                ?: throw IllegalStateException("bundled PDF font missing: ${face.assetPath}")
            val font = stream.use { PDType0Font.load(doc, it, true) }
            Embedded(font, GlyphSanitizer { s -> runCatching { font.getStringWidth(s) }.isSuccess })
        }
    }

    /**
     * Try to embed the actual TrueType face matching [family], [bold], [italic]: bundled DejaVu/Inter,
     * installed Windows TTF/TTC system fonts, or bundled Liberation Sans/Serif/Mono via [BundledFontCatalog].
     * Returns `null` for `"Helvetica"` so plain unbundled Base-14 exports keep zero extra bytes.
     */
    fun loadNamed(doc: PDDocument, family: String, bold: Boolean, italic: Boolean): Embedded? {
        val key = family.trim().lowercase()
        val group = BundledFontCatalog.groupFor(family, allowFallback = false)
        when {
            group == BundledFontGroup.DEJAVU_SANS ->
                return load(doc, PdfBundledFace.of(PdfFontFace(PdfFamily.SANS, bold, italic)))
            group == BundledFontGroup.DEJAVU_MONO ->
                return load(doc, PdfBundledFace.MONOSPACE)
            key == "helvetica" -> return null
            key == "inter" -> return loadCachedResource(doc, if (bold) "fonts/inter_bold.ttf" else "fonts/inter_regular.ttf")
        }

        val sysFile = DesktopFontFiles.resolveSystemFontFile(family, bold, italic, ttfOnly = false)
        if (sysFile != null) {
            val sysKey = "sys:${sysFile.absolutePath}:$bold:$italic"
            return synchronized(lock) {
                val docMap = namedCache.getOrPut(doc) { HashMap() }
                if (docMap.containsKey(sysKey)) return@synchronized docMap[sysKey]
                val loaded = loadSystemFont(doc, sysFile)
                docMap[sysKey] = loaded
                loaded
            }
        }

        val bundledPath = BundledFontCatalog.assetPath(family, bold, italic, allowFallback = true) ?: return null
        return loadCachedResource(doc, bundledPath)
    }

    private fun loadCachedResource(doc: PDDocument, resourcePath: String): Embedded? = synchronized(lock) {
        val docMap = namedCache.getOrPut(doc) { HashMap() }
        if (docMap.containsKey(resourcePath)) return@synchronized docMap[resourcePath]
        val loaded = javaClass.getResourceAsStream("/$resourcePath")?.use { stream ->
            runCatching { PDType0Font.load(doc, stream, true) }.getOrNull()?.let { f ->
                Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
            }
        }
        docMap[resourcePath] = loaded
        loaded
    }

    private fun loadSystemFont(doc: PDDocument, file: File): Embedded? {
        if (file.extension.equals("ttc", true)) {
            return runCatching {
                val ttc = TrueTypeCollection(file)
                var chosen: TrueTypeFont? = null
                ttc.processAllFonts { ttf ->
                    if (chosen == null && !ttf.name.contains("math", ignoreCase = true)) chosen = ttf
                }
                if (chosen == null) ttc.processAllFonts { if (chosen == null) chosen = it }
                val target = chosen
                if (target == null) {
                    ttc.close()
                    null
                } else {
                    openCollections += ttc
                    val f = PDType0Font.load(doc, target, true)
                    Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                }
            }.getOrNull()
        }
        return runCatching {
            file.inputStream().use { stream -> PDType0Font.load(doc, stream, true) }
        }.getOrNull()?.let { f ->
            Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
        }
    }

    override fun close() = synchronized(lock) {
        openCollections.forEach { runCatching { it.close() } }
        openCollections.clear()
        cache.clear()
        namedCache.clear()
    }
}
