package com.mobixournal.render

import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.util.concurrent.Executors

/**
 * **PDF text and outline extraction, one load per source revision.**
 *
 * Opens the PDF once, extracts the visible [priorityPage] immediately via a lazy [PdfTextIndex] so
 * selection works without waiting for a 200-page rest-of-file walk, and finishes outline + all
 * remaining pages on the same worker thread. Parse/load failures propagate as [Result.failure].
 */
internal class PdfAnalysisJobs(
    /** Injected text reader (tests); when null, uses a single shared [PDDocument.load] session. */
    private val readText: ((File) -> PdfTextIndex)? = null,
    /** Injected outline reader (tests); when null, uses the single shared [PDDocument.load] session. */
    private val readOutline: ((File) -> PdfOutline)? = null,
    workers: Int = DEFAULT_WORKERS,
) {

    class Result(
        val key: String,
        val text: PdfTextIndex,
        val outline: PdfOutline,
        val failure: String? = null,
    )

    private class Job {
        val listeners = ArrayList<(Result) -> Unit>()
        val partialListeners = ArrayList<(PdfTextIndex) -> Unit>()
    }

    private val running = HashMap<String, Job>()

    private val pool = Executors.newFixedThreadPool(workers) { task ->
        Thread(task, "pdf-analysis").apply { isDaemon = true }
    }

    fun request(
        file: File,
        text: PdfTextIndex? = null,
        outline: PdfOutline? = null,
        priorityPage: Int = 0,
        onPartialText: ((PdfTextIndex) -> Unit)? = null,
        onDone: (Result) -> Unit,
    ) {
        val key = keyOf(file)
        synchronized(running) {
            val existing = running[key]
            if (existing != null) {
                existing.listeners += onDone
                if (onPartialText != null) existing.partialListeners += onPartialText
                return
            }
            running[key] = Job().also {
                it.listeners += onDone
                if (onPartialText != null) it.partialListeners += onPartialText
            }
        }
        pool.execute {
            val result = runCatching {
                extractSingleSession(file, key, text, outline, priorityPage) { partial ->
                    val partials = synchronized(running) { running[key]?.partialListeners?.toList().orEmpty() }
                    partials.forEach { listener -> listener(partial) }
                }
            }.getOrElse { error ->
                Result(
                    key = key,
                    text = PdfTextIndex(emptyList()),
                    outline = PdfOutline.EMPTY,
                    failure = error.message ?: error.javaClass.simpleName,
                )
            }
            val listeners = synchronized(running) { running.remove(key)?.listeners.orEmpty() }
            listeners.forEach { listener -> listener(result) }
        }
    }

    private fun extractSingleSession(
        file: File,
        key: String,
        cachedText: PdfTextIndex?,
        cachedOutline: PdfOutline?,
        priorityPage: Int,
        emitPartial: (PdfTextIndex) -> Unit,
    ): Result {
        if (readText != null || readOutline != null) {
            val t = cachedText ?: (readText?.invoke(file) ?: PdfTextExtractor().extractOrThrow(file))
            val o = cachedOutline ?: (readOutline?.invoke(file) ?: PdfOutlineExtractor().extract(file))
            return Result(key, t, o)
        }
        return PDDocument.load(file).use { doc ->
            val extractor = PdfTextExtractor()
            val outliner = PdfOutlineExtractor()
            val pageCount = doc.numberOfPages.coerceAtLeast(0)
            val resolvedText = if (cachedText != null) {
                cachedText
            } else if (pageCount == 0) {
                PdfTextIndex(emptyList())
            } else {
                val lazy = PdfTextIndex.lazy(pageCount)
                val firstPage = priorityPage.coerceIn(0, pageCount - 1)
                lazy.setPageWords(firstPage, extractor.extractPage(doc, firstPage))
                emitPartial(lazy)
                val full = extractor.extract(doc)
                for (p in 0 until pageCount) {
                    if (p != firstPage) lazy.setPageWords(p, full.words(p))
                }
                lazy
            }
            val resolvedOutline = cachedOutline ?: outliner.extract(doc)
            Result(key, resolvedText, resolvedOutline)
        }
    }

    private fun keyOf(file: File): String =
        "${file.absolutePath}|${file.length()}|${file.lastModified()}"

    private companion object {
        const val DEFAULT_WORKERS = 2
    }
}
