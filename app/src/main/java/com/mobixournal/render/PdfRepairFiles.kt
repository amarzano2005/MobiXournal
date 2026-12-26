package com.mobixournal.render

import android.content.res.AssetManager
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.security.MessageDigest

/**
 * **The file the tablet's renderer opens**, repaired when the file lost its font programs.
 *
 * The framework `PdfRenderer` can only be handed a file, and it cannot be told about a font — so the repair
 * of a damaged PDF ([PdfFontRepair]) has to happen before the renderer sees it, and it has to happen on a
 * copy: the document's own PDF bytes are the user's file and stay untouched, exactly as on the desktop, where
 * the repair lives in a rasteriser's private in-memory document. The copy lands in the app's cache, named
 * after the source's path and bytes, and the renderer opens that.
 *
 * A file whose fonts are all there answers itself, and the question is answered by [PdfFontProgramScan] over
 * the bytes — no PDFBox at all; only a file that names a program it does not carry is opened and saved, and
 * the answer is cached for the life of the process by path, size and timestamp. An unreadable or unsaveable
 * file also answers itself: a document that renders with substituted letters is better than one that does not
 * open. [configure] runs at startup, before any renderer exists; it also clears copies left by a previous run.
 */
object PdfRepairFiles {

    private val cache = HashMap<String, File>()
    private val lock = Any()

    @Volatile private var assets: AssetManager? = null
    @Volatile private var directory: File? = null

    /** Point the repair at the app's assets and its cache; called once, from the activity's startup. */
    fun configure(assets: AssetManager, directory: File) {
        this.assets = assets
        this.directory = directory
        synchronized(lock) {
            cache.clear()
            directory.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    /**
     * The file to render [source] from: [source] itself when it names no missing font program, otherwise a
     * repaired copy in the cache.
     */
    fun renderable(source: File): File {
        val assets = assets ?: return source
        val directory = directory ?: return source
        if (!source.isFile) return source
        val key = keyOf(source)
        synchronized(lock) { cache[key]?.let { return it } }
        // The bytes answer the cheap question first: a file whose programs are all there never costs a PDFBox
        // parse, which is what a large healthy PDF would otherwise pay on its first open.
        if (!PdfFontProgramScan.suspectsMissingProgram(source)) {
            synchronized(lock) { cache[key] = source }
            return source
        }
        val renderable = runCatching { repaired(source, key, assets, directory) }.getOrNull() ?: source
        synchronized(lock) { cache[key] = renderable }
        return renderable
    }

    private fun repaired(source: File, key: String, assets: AssetManager, directory: File): File? {
        PDDocument.load(source).use { document ->
            val repaired = document.pages.sumOf { page -> PdfFontRepair.repair(document, page) { assets.program(it) } }
            if (repaired == 0 || document.numberOfPages == 0) return null
            return publishRepairedFile(directory, key) { document.save(it) }
        }
    }

    /** Write a repaired copy through a unique temp file so concurrent callers never collide. */
    internal fun publishRepairedFile(directory: File, key: String, write: (File) -> Unit): File? {
        directory.mkdirs()
        val target = File(directory, "$key.pdf")
        val writing = File.createTempFile("$key-", ".part", directory)
        return try {
            write(writing)
            // A reader must never see a half-written copy: the rename is the publish.
            when {
                writing.renameTo(target) -> target
                target.isFile && target.length() > 0L -> target
                else -> null
            }
        } finally {
            if (writing.exists()) writing.delete()
        }
    }

    private fun AssetManager.program(face: PdfBundledFace): ByteArray =
        open(face.assetPath).use { it.readBytes() }

    /** Path, size and timestamp: the same identity the renderer's own source check uses. */
    private fun keyOf(source: File): String {
        val text = "${source.absolutePath}|${source.length()}|${source.lastModified()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
