package com.mobixournal.format

import com.mobixournal.format.mobix.MobixPayload
import com.mobixournal.format.mobix.MobixZip
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The ZIP-package `.xopp`: a single self-contained file holding the document plus its attachments as
 * archive entries, versus the legacy gzip `.xopp` which links attachments as sibling files. Desktop
 * Xournal++'s `LoadHandler` opens such an archive by looking up entries by name — `mimetype`,
 * `META-INF/version`, `content.xml` (plain XML, *not* gzipped), and each attachment named by its
 * background `filename`. Only the JDK's `java.util.zip` is used (see `docs/xopp-format.md`).
 *
 * ## Intentional mimetype deviation — targeting release Xournal++ on Arch Linux
 * The spec-correct mimetype is the literal `application/xournal++`, but the currently *released*
 * Xournal++ (1.3.5, the build shipped by Arch Linux and the one the owner runs) has an **inverted**
 * mimetype check in `LoadHandler`: `if (!strcmp(mimetype, "application/xournal++")) → "Mimetype
 * wrong"`. A correctly-labelled archive is therefore *rejected*. To open on that release we
 * deliberately write a mimetype that is NOT the canonical string ([MIMETYPE]); Xournal++ only ever
 * compares against the one value, so any other string passes. This is a known, temporary hack: when
 * upstream fixes the check we switch [MIMETYPE] back to `application/xournal++`.
 */
object XoppZip {

    /**
     * The mimetype entry's content. Deliberately NOT `application/xournal++` — see the class note:
     * the released Xournal++ 1.3.5 rejects the canonical string, so we write a distinct one that its
     * inverted check accepts. Kept short (well under the reader's 25-byte cap) so its buffer stays
     * NUL-terminated. Flip this back to the canonical value once upstream fixes the check.
     *
     * **Last checked:** Xournal++ 1.3.7 (Aug 2026) — bug still present. The inverted check remains
     * in `LoadHandler.cpp:if (!strcmp(mimetype, "application/xournal++")) → "Mimetype wrong"`.
     * Next check: inspect `src/core/control/xojfile/LoadHandler.cpp` in the v1.3.8 release or later.
     */
    const val MIMETYPE = "application/x-xopp-zip"

    /** The in-archive entry name for the embedded PDF background (matches `domain="attach"`'s filename). */
    const val PDF_ENTRY = "bg.pdf"

    /**
     * The result of opening a ZIP-package `.xopp`: the parsed [Document] plus any extracted
     * attachments. The [pdf] file is the embedded PDF background (if present), written to a
     * caller-allocated temporary file for rendering. [images] maps archive entry names to
     * extracted image files for pixmap backgrounds.
     *
     * @param doc The parsed document from content.xml.
     * @param pdf The extracted PDF background file, or null if the archive had none.
     * @param images A map from archive entry name to extracted image file, for pixmap backgrounds.
     */
    data class Loaded(val doc: Document, val pdf: File?, val images: Map<String, File> = emptyMap())

    /**
     * Write [doc] as a ZIP-package `.xopp` on [output] (not closed). When [pdf] is non-null it is
     * embedded as the [PDF_ENTRY] archive entry; the caller is responsible for having pointed the
     * document's PDF background at that entry (`domain="attach"`, `filename="bg.pdf"` — see
     * `documentWithPdfDomain`). [attachments] embeds further files under their own entry names —
     * the pictures behind `pixmap` backgrounds, likewise already re-pointed at those names by the
     * caller (see `documentWithPixmapAttachments`). Xournal++ enforces neither entry order nor
     * per-entry compression, so everything is DEFLATED for size.
     */
    fun save(
        doc: Document,
        pdf: File?,
        output: OutputStream,
        attachments: Map<String, File> = emptyMap(),
    ) {
        ZipOutputStream(BufferedOutputStream(output, 64 * 1024)).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            putText(zip, "mimetype", MIMETYPE)
            putText(zip, "META-INF/version", "current=${doc.fileVersion}\nmin=1")
            zip.putNextEntry(ZipEntry("content.xml"))
            val writer = BufferedWriter(OutputStreamWriter(zip, Charsets.UTF_8), Xopp.IO_BUFFER_BYTES)
            XoppWriter(writer).write(doc)
            writer.flush()
            zip.closeEntry()
            if (pdf != null) putFile(zip, PDF_ENTRY, pdf)
            attachments.forEach { (name, file) -> if (name != PDF_ENTRY) putFile(zip, name, file) }
        }
    }

    /**
     * Read a ZIP-package `.xopp` from [input] (not closed). Parses `content.xml` into a [Document] and
     * extracts an embedded [PDF_ENTRY], if present, into a file [pdfFile] allocates so the background
     * rasterises on reopen — the whole point of the single-file package. The allocator is only called
     * when there is a PDF to extract, and must return a file of this document's own (see
     * `com.mobixournal.io.PdfStore`): writing every package's background to one shared name blanks
     * the pages of any document still rendering from it. Throws if `content.xml` is missing.
     */
    fun open(input: InputStream, pdfFile: () -> File, imageFile: (() -> File)? = null): Loaded {
        var document: Document? = null
        val pdfCandidates = LinkedHashMap<String, File>()
        val images = LinkedHashMap<String, File>()
        ZipInputStream(input).let { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name == "content.xml" -> document = Xopp.parseXml(zip.reader(Charsets.UTF_8))
                    entry.name == "mimetype" || entry.name == "META-INF/version" || entry.isDirectory -> Unit
                    entry.name == PDF_ENTRY || entry.name.endsWith(".pdf", ignoreCase = true) ->
                        pdfCandidates[entry.name] = pdfFile().also { out ->
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    // Any other entry is an attachment — in practice the picture behind a `pixmap`
                    // background, which names it by this very entry name. Extracted only when the
                    // caller offered somewhere to put it; the package's own bookkeeping is skipped.
                    imageFile != null -> images[entry.name] = imageFile().also { out ->
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
                zip.closeEntry()
            }
        }
        val doc = requireNotNull(document) { "content.xml missing from ZIP .xopp" }
        val declared = doc.pages
            .firstNotNullOfOrNull { (it.background as? Background.Pdf)?.filename }
            ?.takeIf { it.isNotEmpty() }
        val pdf = resolveEmbeddedPdf(declared, pdfCandidates, images)
        pdfCandidates.values.forEach { candidate -> if (candidate !== pdf) candidate.delete() }
        return Loaded(doc, pdf, images)
    }

    /**
     * Read a ZIP-package `.xopp` directly from [file] via [ZipFile] central directory lookup.
     *
     * Parses `content.xml` first without scanning attachments, then extracts only the chosen PDF
     * entry (avoiding wasted writes/deletes for unrelated PDF entries) and any image attachments.
     */
    fun openFile(file: File, pdfFile: () -> File, imageFile: (() -> File)? = null): Loaded =
        ZipFile(file).use { zip ->
            val contentEntry = zip.getEntry("content.xml")
                ?: throw IllegalArgumentException("content.xml missing from ZIP .xopp")
            val doc = zip.getInputStream(contentEntry).use { raw ->
                BufferedReader(InputStreamReader(raw, Charsets.UTF_8), Xopp.IO_BUFFER_BYTES).use { reader ->
                    Xopp.parseXml(reader)
                }
            }
            val declared = doc.pages
                .firstNotNullOfOrNull { (it.background as? Background.Pdf)?.filename }
                ?.takeIf { it.isNotEmpty() }
            val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
            val pdfEntry = selectPdfEntry(declared, entries)
            val pdf = pdfEntry?.let { entry ->
                pdfFile().also { out ->
                    zip.getInputStream(entry).use { src ->
                        out.outputStream().use { dst -> src.copyTo(dst, Xopp.IO_BUFFER_BYTES) }
                    }
                }
            }
            val images = LinkedHashMap<String, File>()
            if (imageFile != null) {
                for (entry in entries) {
                    val name = entry.name
                    if (name == "content.xml" || name == "mimetype" || name == "META-INF/version") continue
                    if (pdfEntry != null && name == pdfEntry.name) continue
                    images[name] = imageFile().also { out ->
                        zip.getInputStream(entry).use { src ->
                            out.outputStream().use { dst -> src.copyTo(dst, Xopp.IO_BUFFER_BYTES) }
                        }
                    }
                }
            }
            Loaded(doc, pdf, images)
        }

    /**
     * Save [doc] as a ZIP-package `.xopp` over [source] without re-reading unchanged attachments.
     *
     * Entries listed in [unchangedEntries] that exist in [source] are copied verbatim in a single
     * pass via [MobixZip.Index] / [MobixZip.Writer]; `content.xml` is written fresh at `BEST_SPEED`.
     */
    fun saveOver(
        source: File,
        doc: Document,
        pdf: File?,
        output: OutputStream,
        attachments: Map<String, File> = emptyMap(),
        unchangedEntries: Set<String> = emptySet(),
    ) {
        val buffered = if (output is BufferedOutputStream) output else BufferedOutputStream(output, Xopp.IO_BUFFER_BYTES)
        MobixZip.Index(source).use { index ->
            val writer = MobixZip.Writer(buffered, deflateLevel = Deflater.BEST_SPEED)
            writer.putStored("mimetype", MIMETYPE.toByteArray(Charsets.UTF_8))
            writer.putDeflated("META-INF/version", "current=${doc.fileVersion}\nmin=1".toByteArray(Charsets.UTF_8))
            val xmlBytes = java.io.ByteArrayOutputStream(64 * 1024).also { baos ->
                BufferedWriter(OutputStreamWriter(baos, Charsets.UTF_8), Xopp.IO_BUFFER_BYTES).use { w ->
                    XoppWriter(w).write(doc)
                }
            }.toByteArray()
            writer.putDeflated("content.xml", xmlBytes)
            if (pdf != null) {
                val raw = if (PDF_ENTRY in unchangedEntries) index.rawEntry(PDF_ENTRY) else null
                if (raw != null) writer.putRaw(PDF_ENTRY, raw) else writer.putStored(PDF_ENTRY, MobixPayload.of(pdf))
            }
            attachments.forEach { (name, file) ->
                if (name != PDF_ENTRY) {
                    val raw = if (name in unchangedEntries) index.rawEntry(name) else null
                    if (raw != null) writer.putRaw(name, raw) else writer.putStored(name, MobixPayload.of(file))
                }
            }
            writer.finish()
        }
        buffered.flush()
    }

    private fun selectPdfEntry(declared: String?, entries: List<ZipEntry>): ZipEntry? {
        if (declared != null) {
            val base = declared.substringAfterLast('/')
            entries.firstOrNull { it.name == declared }?.let { return it }
            entries.firstOrNull { it.name.substringAfterLast('/') == base }?.let { return it }
        }
        entries.firstOrNull { it.name == PDF_ENTRY }?.let { return it }
        return entries.filter { it.name.endsWith(".pdf", ignoreCase = true) }.singleOrNull()
    }

    private fun resolveEmbeddedPdf(
        declared: String?,
        pdfCandidates: Map<String, File>,
        images: MutableMap<String, File>,
    ): File? {
        if (declared != null) {
            val base = declared.substringAfterLast('/')
            pdfCandidates[declared]?.let { return it }
            pdfCandidates.entries.firstOrNull { it.key.substringAfterLast('/') == base }?.value?.let { return it }
            val imageKey = images.keys.firstOrNull { it == declared || it.substringAfterLast('/') == base }
            if (imageKey != null) return images.remove(imageKey)
        }
        pdfCandidates[PDF_ENTRY]?.let { return it }
        return pdfCandidates.values.singleOrNull()
    }

    /** True if [magic] (the file's first two bytes) is the local-file-header signature of a ZIP archive. */
    fun isZip(b0: Int, b1: Int): Boolean = b0 == 'P'.code && b1 == 'K'.code

    private fun putFile(zip: ZipOutputStream, name: String, file: File) {
        val crc = CRC32()
        val buf = ByteArray(64 * 1024)
        var size = 0L
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                crc.update(buf, 0, read)
                size += read
            }
        }
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            this.size = size
            compressedSize = size
            this.crc = crc.value
        }
        zip.putNextEntry(entry)
        file.inputStream().use { it.copyTo(zip, bufferSize = 64 * 1024) }
        zip.closeEntry()
    }

    private fun putText(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}
