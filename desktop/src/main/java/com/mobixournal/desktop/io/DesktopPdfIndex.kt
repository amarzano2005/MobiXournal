package com.mobixournal.desktop.io

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.format.model.Background
import com.mobixournal.render.PdfOutline
import com.mobixournal.render.PdfTextIndex
import com.mobixournal.render.PdfWord
import java.lang.ref.SoftReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.apache.pdfbox.pdmodel.PDDocument

/**
 * A PDF's **two reading layers** — its positioned text and its Contents outline — as one value.
 */
internal class DesktopPdfIndex(
    val text: PdfTextIndex,
    val outline: PdfOutline,
) {
    /** The words of **PDF page** [pdfPage] (a page's `Background.Pdf.pageNo`), never by document index. */
    fun words(pdfPage: Int): List<PdfWord> = text.words(pdfPage)

    companion object {
        val EMPTY = DesktopPdfIndex(PdfTextIndex(emptyList()), PdfOutline.EMPTY)
    }
}

/**
 * The window's parser of that pair: a single `PDDocument.load`, propagating parse failures rather than
 * masquerading a broken file as a scan.
 */
internal object DesktopPdfIndexer {

    fun read(bytes: ByteArray): DesktopPdfIndex = runCatching {
        PDDocument.load(bytes).use { doc -> DesktopPdfIndex(DesktopPdfText.of(doc), DesktopPdfOutline.of(doc)) }
    }.getOrDefault(DesktopPdfIndex.EMPTY)
}

/**
 * The extracted text layers and outlines of the PDFs currently open, keyed by **the resolved reference
 * plus the file's length**.
 */
internal object DesktopPdfIndexCache {

    private val entries = HashMap<String, SoftReference<DesktopPdfIndex>>()

    fun key(reference: Background.Pdf, length: Int): String =
        "${reference.bundledAsset}|${reference.domain}|${reference.filename}|$length"

    fun get(key: String): DesktopPdfIndex? = synchronized(entries) {
        val hit = entries[key]?.get()
        if (hit == null) entries.remove(key)
        hit
    }

    fun put(key: String, index: DesktopPdfIndex) {
        synchronized(entries) { entries[key] = SoftReference(index) }
    }

    fun load(key: String, bytes: () -> ByteArray?): DesktopPdfIndex {
        get(key)?.let { return it }
        val read = bytes()?.let(DesktopPdfIndexer::read) ?: DesktopPdfIndex.EMPTY
        put(key, read)
        return read
    }

    fun forget(key: String) {
        synchronized(entries) { entries.remove(key) }
    }

    fun forgetAll() {
        synchronized(entries) { entries.clear() }
    }
}

/**
 * Loads the open PDF's text layer and outline completely off the UI thread.
 *
 * Uses **page-first extraction**: the currently visible PDF page is extracted and published immediately
 * (~10-20 ms), while the remaining pages and outline finish in the background from the same single
 * `PDDocument.load`.
 */
@Composable
internal fun PdfIndexLoader(tab: DesktopTab) {
    val page = remember(tab, tab.page, tab.document.edits) {
        runCatching { tab.document.page(tab.page) }.getOrNull()
    }
    val background = remember(tab, page, tab.document.edits) {
        val own = page?.background as? Background.Pdf
        when {
            own == null -> null
            own.bundledAsset != null || !own.filename.isNullOrBlank() -> own
            else -> tab.document.pdfBackground()
        }
    }
    val sourceRef = remember(background) {
        background?.let { tab.document.backdrop.reference(it) }
    }
    val initialPdfPage = (page?.background as? Background.Pdf)?.pageNo ?: 0
    val retry = DesktopPdfTextStatus.retryToken

    LaunchedEffect(tab, sourceRef, retry) {
        if (sourceRef == null) {
            tab.pdfIndex = null
            tab.pdfIndexKey = null
            tab.pdfTextSelection = null
            tab.activePdfAnnotation = null
            return@LaunchedEffect
        }
        val bytes = withContext(Dispatchers.IO) {
            runCatching { tab.document.backdrop.pdfBytes(sourceRef) }.getOrNull()
        }
        if (bytes == null) {
            val failKey = DesktopPdfIndexCache.key(sourceRef, 0)
            tab.pdfIndexKey = failKey
            DesktopPdfTextStatus.failed(failKey, "the file could not be read")
            return@LaunchedEffect
        }
        val key = DesktopPdfIndexCache.key(sourceRef, bytes.size)
        if (tab.pdfIndexKey == key && tab.pdfIndex != null) return@LaunchedEffect

        DesktopPdfIndexCache.get(key)?.let { cached ->
            tab.pdfIndex = cached
            tab.pdfIndexKey = key
            tab.pdfTextSelection = null
            tab.activePdfAnnotation = null
            DesktopPdfTextStatus.ready(key)
            return@LaunchedEffect
        }

        DesktopPdfTextStatus.indexing(key)
        val doc = withContext(Dispatchers.Default) {
            runCatching { PDDocument.load(bytes) }.getOrNull()
        }
        if (doc == null) {
            DesktopPdfTextStatus.failed(key, "the PDF could not be parsed")
            return@LaunchedEffect
        }

        try {
            val pageCount = doc.numberOfPages.coerceAtLeast(0)
            val lazyText = PdfTextIndex.lazy(pageCount)
            if (initialPdfPage in 0 until pageCount) {
                val firstWords = withContext(Dispatchers.Default) {
                    runCatching { DesktopPdfText.extractPage(doc, initialPdfPage) }.getOrDefault(emptyList())
                }
                lazyText.setPageWords(initialPdfPage, firstWords)
            }
            if (!isActive) return@LaunchedEffect

            tab.pdfIndex = DesktopPdfIndex(lazyText, PdfOutline.EMPTY)
            tab.pdfIndexKey = key
            tab.pdfTextSelection = null
            tab.activePdfAnnotation = null
            DesktopPdfTextStatus.ready(key)

            val full = withContext(Dispatchers.Default) {
                val outline = runCatching { DesktopPdfOutline.of(doc) }.getOrDefault(PdfOutline.EMPTY)
                for (i in 0 until pageCount) {
                    if (!isActive) break
                    if (!lazyText.isPageLoaded(i)) {
                        val words = runCatching { DesktopPdfText.extractPage(doc, i) }.getOrDefault(emptyList())
                        lazyText.setPageWords(i, words)
                    }
                }
                DesktopPdfIndex(lazyText, outline)
            }
            if (isActive) {
                DesktopPdfIndexCache.put(key, full)
                tab.pdfIndex = full
            }
        } finally {
            runCatching { doc.close() }
        }
    }
}
