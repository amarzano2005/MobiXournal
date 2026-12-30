package com.mobixournal.desktop.sheet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.mobixournal.desktop.io.PdfPageReferences
import com.mobixournal.desktop.previews.PdfFontRepair
import com.mobixournal.desktop.previews.PdfRenderGate
import com.mobixournal.desktop.previews.PdfiumDocument
import com.mobixournal.desktop.previews.PdfiumRasterizer
import com.mobixournal.format.model.Background
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.PDFRenderer
import org.jetbrains.skia.Image as SkiaImage

/** One rasterised 512 px tile of a PDF page positioned in normalised `0..1` page fractions. */
data class PdfBackdropTile(
    val bitmap: ImageBitmap,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** Whole-page coarse/sharp raster plus any high-zoom visible tiles for a PDF sheet. */
data class PdfBackdropFrame(
    val base: ImageBitmap?,
    val tiles: List<PdfBackdropTile>,
    val unavailable: Boolean,
)

/**
 * The picture a page sits on — a pixmap or an annotated PDF page — resolved to something Skia can draw.
 *
 * Interactive PDF pages are rendered zoom-aware off the UI thread: a fast base preview (`1.5x`) avoids
 * blank flashes, sharper buckets match `zoom * density` up to [MAX_WHOLE_PAGE_DIM_PX], and deep zoom
 * switches to 512 px viewport-clipped tiles so vector text and diagrams stay crisp at any zoom.
 */
class PageBackdrop(
    /** The bytes of a bundled asset (`background/background.pdf`, `assets/img_….png`), or null. */
    private val bundled: (name: String) -> ByteArray?,
    /** Where the document's own folder is, for an external reference. */
    private val documentDir: File?,
    /** A file a ZIP `.xopp` package already extracted under this name, or null. */
    private val extracted: (name: String) -> File? = { null },
) {

    private class CachedBitmap(val bitmap: ImageBitmap?, val bytes: Long)

    private val cache = LinkedHashMap<String, CachedBitmap>(64, 0.75f, true)
    private var cacheBytes = 0L
    private val pdfDocs = LinkedHashMap<String, CachedPdfDoc>(4, 0.75f, true)
    private val failedDocs = HashSet<String>()
    private val inFlight = HashSet<String>()
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "mobix-desktop-backdrop").apply { isDaemon = true }
    }
    private val zoomSettle = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "mobix-backdrop-settle").apply { isDaemon = true }
    }
    @Volatile
    private var lastZoomBurstNanos = 0L
    private var pendingSettle: ScheduledFuture<*>? = null

    /** Record active wheel/dial zoom activity so new PDF rasters defer until 120 ms idle. */
    fun markZoomBurst(nowNanos: Long = System.nanoTime()) {
        lastZoomBurstNanos = nowNanos
        synchronized(zoomSettle) {
            pendingSettle?.cancel(false)
            pendingSettle = zoomSettle.schedule({ bumpVersion() }, PageBackdropTilePlan.ZOOM_SETTLE_MS + 5L, TimeUnit.MILLISECONDS)
        }
    }

    /** True while wheel/dial zoom is still inside the 120 ms settle window. */
    fun isZoomBurstActive(nowNanos: Long = System.nanoTime()): Boolean =
        PageBackdropTilePlan.isZoomBurstActive(lastZoomBurstNanos, nowNanos)

    /** Incremented when a background backdrop render completes so interactive sheets re-record cleanly. */
    var version by mutableIntStateOf(0)
        private set

    private class CachedPdfDoc(
        val pdfium: PdfiumDocument?,
        initialPdfBox: PDDocument?,
        private val openFallback: () -> PDDocument?,
    ) {
        private var pdfboxDoc: PDDocument? = initialPdfBox
        private var pdfboxRenderer: PDFRenderer? = initialPdfBox?.let(::PDFRenderer)
        val renderLock = Any()
        val repairedPages = HashSet<Int>()
        var refs = 0
        var evicted = false

        fun pdfBox(): Pair<PDDocument, PDFRenderer>? {
            synchronized(this) {
                val doc = pdfboxDoc
                val renderer = pdfboxRenderer
                if (doc != null && renderer != null) return Pair(doc, renderer)
            }
            val loaded = runCatching { openFallback() }.getOrNull() ?: return null
            val renderer = PDFRenderer(loaded)
            synchronized(this) {
                val existingDoc = pdfboxDoc
                val existingRenderer = pdfboxRenderer
                if (existingDoc != null && existingRenderer != null) {
                    runCatching { loaded.close() }
                    return Pair(existingDoc, existingRenderer)
                }
                pdfboxDoc = loaded
                pdfboxRenderer = renderer
                return Pair(loaded, renderer)
            }
        }

        fun closeNow() {
            val (p, b) = synchronized(this) {
                val pair = Pair(pdfium, pdfboxDoc)
                pdfboxDoc = null
                pdfboxRenderer = null
                pair
            }
            p?.let { runCatching { it.close() } }
            b?.let { runCatching { it.close() } }
        }

        fun markEvictedIfUnused(): Boolean {
            synchronized(this) {
                evicted = true
                return refs <= 0
            }
        }

        fun release() {
            val shouldClose = synchronized(this) {
                refs -= 1
                evicted && refs <= 0
            }
            if (shouldClose) closeNow()
        }
    }

    /**
     * Where a page that names the PDF **only by `pageno`** finds the document's one reference.
     */
    var pdfReference: () -> Background.Pdf? = { null }

    /**
     * Synchronous backdrop image (used by exports, static `PageView`, and tests).
     */
    fun image(background: Background): ImageBitmap? {
        val painted = when (background) {
            is Background.Pdf -> PdfPageReferences.resolve(background, pdfReference()) ?: return null
            else -> background
        }
        val key = keyOf(painted, DEFAULT_EXPORT_SCALE) ?: return null
        synchronized(this) { cache[key]?.let { return it.bitmap } }
        val bitmap = runCatching { render(painted, DEFAULT_EXPORT_SCALE) }.getOrNull()
        synchronized(this) { putLru(key, bitmap) }
        return bitmap
    }

    /**
     * Non-blocking lookup for simple callers (`PageView` with `asyncBackdrop = true`).
     */
    fun imageOrPrefetch(background: Background): ImageBitmap? {
        val painted = when (background) {
            is Background.Pdf -> PdfPageReferences.resolve(background, pdfReference()) ?: return null
            else -> background
        }
        val key = keyOf(painted, DEFAULT_EXPORT_SCALE) ?: return null
        synchronized(this) { cache[key]?.let { return it.bitmap } }
        enqueueWhole(key, painted, DEFAULT_EXPORT_SCALE)
        return null
    }

    /**
     * Zoom-aware, tiled PDF frame for the interactive canvas. Never blocks the UI thread: returns the
     * sharpest cached whole-page layer immediately plus any cached high-zoom tiles covering the visible
     * region, and schedules missing rasters + adjacent-page prefetch on the background worker.
     */
    fun pdfFrame(
        background: Background.Pdf,
        pageWidthPt: Double,
        pageHeightPt: Double,
        pxPerPt: Float,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        deferNewWork: Boolean = false,
    ): PdfBackdropFrame {
        val resolved = PdfPageReferences.resolve(background, pdfReference())
            ?: return PdfBackdropFrame(base = null, tiles = emptyList(), unavailable = true)
        val docKey = docKeyOf(resolved)
        synchronized(this) {
            if (docKey in failedDocs) {
                return PdfBackdropFrame(base = null, tiles = emptyList(), unavailable = true)
            }
        }
        val targetScale = wholeScaleBucket(pageWidthPt, pageHeightPt, pxPerPt)
        val exactKey = keyOf(resolved, targetScale)!!
        var base: ImageBitmap? = synchronized(this) { cache[exactKey]?.bitmap }
        if (base == null) {
            base = synchronized(this) { nearestWholeCached(resolved) }
            if (!deferNewWork) {
                if (base == null && targetScale > BASE_SCALE) {
                    val baseKey = keyOf(resolved, BASE_SCALE)!!
                    enqueueWhole(baseKey, resolved, BASE_SCALE)
                }
                enqueueWhole(exactKey, resolved, targetScale)
            }
        }
        if (!deferNewWork) {
            prefetchNeighbor(resolved, resolved.pageNo - 1)
            prefetchNeighbor(resolved, resolved.pageNo + 1)
        }

        val tiles = collectTiles(resolved, pageWidthPt, pageHeightPt, pxPerPt, visLeft, visTop, visRight, visBottom, deferNewWork)
        val unavailable = synchronized(this) { docKey in failedDocs }
        return PdfBackdropFrame(base = base, tiles = tiles, unavailable = unavailable)
    }

    private fun collectTiles(
        resolved: Background.Pdf,
        pageWidthPt: Double,
        pageHeightPt: Double,
        pxPerPt: Float,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        deferNewWork: Boolean,
    ): List<PdfBackdropTile> {
        val longPt = max(pageWidthPt, pageHeightPt)
        if (longPt <= 0.0 || longPt * pxPerPt <= MAX_WHOLE_PAGE_DIM_PX) return emptyList()
        val tileScale = tileScaleBucket(pxPerPt)
        val fullW = (pageWidthPt * tileScale).roundToInt().coerceAtLeast(1)
        val fullH = (pageHeightPt * tileScale).roundToInt().coerceAtLeast(1)
        val cols = (fullW + TILE_PX - 1) / TILE_PX
        val rows = (fullH + TILE_PX - 1) / TILE_PX
        val c0 = floor(visLeft.coerceIn(0f, 1f) * fullW / TILE_PX).toInt().coerceIn(0, cols - 1)
        val c1 = floor((visRight.coerceIn(0f, 1f) * fullW - 1f).coerceAtLeast(0f) / TILE_PX).toInt().coerceIn(0, cols - 1)
        val r0 = floor(visTop.coerceIn(0f, 1f) * fullH / TILE_PX).toInt().coerceIn(0, rows - 1)
        val r1 = floor((visBottom.coerceIn(0f, 1f) * fullH - 1f).coerceAtLeast(0f) / TILE_PX).toInt().coerceIn(0, rows - 1)
        if (c1 < c0 || r1 < r0) return emptyList()

        val exact = ArrayList<PdfBackdropTile>((c1 - c0 + 1) * (r1 - r0 + 1))
        var missingAny = false
        var queued = 0
        for (r in r0..r1) {
            for (c in c0..c1) {
                val tKey = tileKeyOf(resolved, tileScale, c, r)
                val bmp = synchronized(this) { cache[tKey]?.bitmap }
                if (bmp != null) {
                    exact += tileOf(bmp, c, r, fullW, fullH)
                } else {
                    missingAny = true
                    if (!deferNewWork && queued < MAX_TILES_PER_FRAME) {
                        queued++
                        enqueueTile(tKey, resolved, tileScale, c, r, fullW, fullH)
                    }
                }
            }
        }
        val standIns = if (missingAny) {
            collectStandInTiles(resolved, tileScale, pageWidthPt, pageHeightPt, visLeft, visTop, visRight, visBottom)
        } else {
            emptyList()
        }
        val allowPrefetch = synchronized(this) { PageBackdropTilePlan.canPrefetch(cacheBytes, MAX_CACHE_BYTES, deferNewWork) }
        if (allowPrefetch) {
            val ring = PageBackdropTilePlan.prefetchRing(c0, c1, r0, r1, cols, rows)
            for (cell in ring) {
                val rKey = tileKeyOf(resolved, tileScale, cell.col, cell.row)
                val already = synchronized(this) { cache.containsKey(rKey) }
                if (!already) enqueueTile(rKey, resolved, tileScale, cell.col, cell.row, fullW, fullH)
            }
        }
        return if (standIns.isEmpty()) exact else standIns + exact
    }

    private fun collectStandInTiles(
        resolved: Background.Pdf,
        wantedScale: Float,
        pageWidthPt: Double,
        pageHeightPt: Double,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
    ): List<PdfBackdropTile> {
        val prefix = tilePrefixOf(resolved)
        val cachedScales = synchronized(this) {
            cache.keys.asSequence()
                .filter { it.startsWith(prefix) }
                .mapNotNull { it.substringAfter("|s=", "").substringBefore("|c=", "").toFloatOrNull() }
                .toSet()
        }
        val standInScale = PageBackdropTilePlan.nearestStandInScale(cachedScales, wantedScale) ?: return emptyList()
        val sFullW = (pageWidthPt * standInScale).roundToInt().coerceAtLeast(1)
        val sFullH = (pageHeightPt * standInScale).roundToInt().coerceAtLeast(1)
        val cells = PageBackdropTilePlan.overlappingCells(sFullW, sFullH, TILE_PX, visLeft, visTop, visRight, visBottom)
        val out = ArrayList<PdfBackdropTile>(cells.size)
        for (cell in cells) {
            val key = tileKeyOf(resolved, standInScale, cell.col, cell.row)
            val bmp = synchronized(this) { cache[key]?.bitmap } ?: continue
            out += tileOf(bmp, cell.col, cell.row, sFullW, sFullH)
        }
        return out
    }

    private fun tileOf(bmp: ImageBitmap, c: Int, r: Int, fullW: Int, fullH: Int): PdfBackdropTile = PdfBackdropTile(
        bitmap = bmp,
        left = (c * TILE_PX).toFloat() / fullW,
        top = (r * TILE_PX).toFloat() / fullH,
        right = min((c + 1) * TILE_PX, fullW).toFloat() / fullW,
        bottom = min((r + 1) * TILE_PX, fullH).toFloat() / fullH,
    )

    private fun prefetchNeighbor(baseRef: Background.Pdf, pageNo: Int) {
        if (pageNo < 0) return
        val neighbor = baseRef.copy(pageNo = pageNo)
        val key = keyOf(neighbor, BASE_SCALE) ?: return
        synchronized(this) {
            if (cache.containsKey(key) || inFlight.size >= 4) return
        }
        enqueueWhole(key, neighbor, BASE_SCALE)
    }

    private fun enqueueWhole(key: String, painted: Background, scale: Float) {
        val enqueue = synchronized(inFlight) { inFlight.add(key) }
        if (!enqueue) return
        executor.execute {
            try {
                val bitmap = runCatching { render(painted, scale) }.getOrNull()
                synchronized(this) { putLru(key, bitmap) }
                bumpVersion()
            } finally {
                synchronized(inFlight) { inFlight.remove(key) }
            }
        }
    }

    private fun enqueueTile(
        key: String,
        resolved: Background.Pdf,
        scale: Float,
        col: Int,
        row: Int,
        fullW: Int,
        fullH: Int,
    ) {
        val enqueue = synchronized(inFlight) { inFlight.add(key) }
        if (!enqueue) return
        executor.execute {
            try {
                val bitmap = runCatching { renderPdfTile(resolved, scale, col, row, fullW, fullH) }.getOrNull()
                synchronized(this) { putLru(key, bitmap) }
                bumpVersion()
            } finally {
                synchronized(inFlight) { inFlight.remove(key) }
            }
        }
    }

    private fun bumpVersion() {
        try {
            Snapshot.withMutableSnapshot { version += 1 }
        } catch (_: Throwable) {
            version += 1
        }
    }

    private fun nearestWholeCached(resolved: Background.Pdf): ImageBitmap? {
        for (scale in WHOLE_SCALE_DESCENDING) {
            val key = keyOf(resolved, scale) ?: continue
            cache[key]?.bitmap?.let { return it }
        }
        return null
    }

    private fun wholeScaleBucket(pageWidthPt: Double, pageHeightPt: Double, pxPerPt: Float): Float {
        val longPt = max(pageWidthPt, pageHeightPt).coerceAtLeast(1.0)
        val maxAllowed = (MAX_WHOLE_PAGE_DIM_PX / longPt).toFloat().coerceAtLeast(BASE_SCALE)
        val desired = pxPerPt.coerceIn(BASE_SCALE, min(MAX_WHOLE_SCALE, maxAllowed))
        return WHOLE_SCALE_BUCKETS.firstOrNull { it >= desired - 0.05f }
            ?: WHOLE_SCALE_BUCKETS.lastOrNull { it <= maxAllowed }
            ?: BASE_SCALE
    }

    private fun tileScaleBucket(pxPerPt: Float): Float {
        val clamped = pxPerPt.coerceIn(BASE_SCALE, MAX_TILE_SCALE)
        return (ceil(clamped * 2f) / 2f).coerceAtMost(MAX_TILE_SCALE)
    }

    private fun putLru(key: String, bitmap: ImageBitmap?) {
        val bytes = bitmap?.let { it.width.toLong() * it.height.toLong() * 4L } ?: 0L
        cache.remove(key)?.let { cacheBytes -= it.bytes }
        while (cacheBytes + bytes > MAX_CACHE_BYTES && cache.isNotEmpty()) {
            val eldestKey = cache.keys.first()
            val removed = cache.remove(eldestKey)
            if (removed != null) cacheBytes -= removed.bytes
        }
        cache[key] = CachedBitmap(bitmap, bytes)
        cacheBytes += bytes
    }

    /**
     * The reference [background] resolves to — its own, or the document's one ([pdfReference]) — or null
     * when the page names no PDF and the document has none to lend it.
     */
    fun reference(background: Background.Pdf): Background.Pdf? =
        PdfPageReferences.resolve(background, pdfReference())

    /**
     * The **source document** behind a `pdf` background, open and ready to import a page from — the caller
     * must close it.
     */
    fun sourcePdf(background: Background.Pdf): PDDocument? {
        val source = reference(background) ?: return null
        val bytes = bytesOf(source.bundledAsset, source.domain, source.filename)
        if (bytes != null) return runCatching { PDDocument.load(ByteArrayInputStream(bytes)) }.getOrNull()
        val file = fileOf(source.domain, source.filename) ?: return null
        return runCatching { PDDocument.load(file) }.getOrNull()
    }

    /**
     * The PDF's **bytes** for [background], resolved the same bundle-first way [image] draws it.
     */
    fun pdfBytes(background: Background.Pdf): ByteArray? {
        val source = reference(background) ?: return null
        return bytesOf(source.bundledAsset, source.domain, source.filename)
    }

    private fun docKeyOf(source: Background.Pdf): String =
        "pdfdoc|${source.bundledAsset}|${source.domain}|${source.filename}"

    private fun keyOf(background: Background, scale: Float): String? = when (background) {
        is Background.Pixmap -> "pixmap|${background.bundledAsset}|${background.domain}|${background.filename}"
        is Background.Pdf -> "pdf|${background.bundledAsset}|${background.domain}|${background.filename}|${background.pageNo}|s=$scale"
        is Background.Solid -> null
    }

    private fun tilePrefixOf(background: Background.Pdf): String =
        "pdftile|${background.bundledAsset}|${background.domain}|${background.filename}|${background.pageNo}|s="

    private fun tileKeyOf(background: Background.Pdf, scale: Float, col: Int, row: Int): String =
        "${tilePrefixOf(background)}$scale|c=$col|r=$row"

    private fun render(background: Background, scale: Float): ImageBitmap? = when (background) {
        is Background.Pixmap -> bytesOf(background.bundledAsset, background.domain, background.filename)
            ?.let(::decode)

        is Background.Pdf -> renderPdf(background, scale)

        is Background.Solid -> null
    }

    private fun renderPdf(background: Background.Pdf, scale: Float): ImageBitmap? {
        val entry = acquirePdfDoc(background) ?: return null
        try {
            return synchronized(entry.renderLock) {
                renderPdfPage(entry, background.pageNo, scale)
            }
        } finally {
            entry.release()
        }
    }

    private fun renderPdfTile(
        background: Background.Pdf,
        scale: Float,
        col: Int,
        row: Int,
        fullW: Int,
        fullH: Int,
    ): ImageBitmap? {
        val x = col * TILE_PX
        val y = row * TILE_PX
        val w = min(TILE_PX, fullW - x)
        val h = min(TILE_PX, fullH - y)
        if (w <= 0 || h <= 0) return null
        val entry = acquirePdfDoc(background) ?: return null
        try {
            entry.pdfium?.let { doc ->
                if (doc.pageCount == 0) return null
                doc.renderTile(background.pageNo, x, y, w, h, fullW, fullH)?.let { return it }
            }
            return synchronized(entry.renderLock) {
                val (pdf, renderer) = entry.pdfBox() ?: return@synchronized null
                if (pdf.numberOfPages == 0) return@synchronized null
                val index = background.pageNo.coerceIn(0, pdf.numberOfPages - 1)
                ensureRepaired(entry, pdf, index)
                PdfRenderGate.page {
                    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                    val g: Graphics2D = img.createGraphics()
                    try {
                        g.color = java.awt.Color.WHITE
                        g.fillRect(0, 0, w, h)
                        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
                        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                        g.translate(-x.toDouble(), -y.toDouble())
                        renderer.renderPageToGraphics(index, g, scale, scale)
                    } finally {
                        g.dispose()
                    }
                    img.toComposeImageBitmap()
                }
            }
        } finally {
            entry.release()
        }
    }

    private fun acquirePdfDoc(source: Background.Pdf): CachedPdfDoc? {
        val docKey = docKeyOf(source)
        synchronized(pdfDocs) {
            pdfDocs[docKey]?.let {
                it.refs += 1
                return it
            }
        }
        val bundledBytes = source.bundledAsset?.let { bundled(it) }
        val sourceFile = if (bundledBytes == null) fileOf(source.domain, source.filename) else null
        if (bundledBytes == null && sourceFile == null) {
            synchronized(this) { failedDocs += docKey }
            return null
        }
        val openFallback: () -> PDDocument? = {
            val raw = source.bundledAsset?.let { bundled(it) }
            when {
                raw != null -> PDDocument.load(ByteArrayInputStream(raw))
                else -> sourceFile?.let { PDDocument.load(it) }
            }
        }
        val pdfium = when {
            bundledBytes != null -> PdfiumRasterizer.open(bundledBytes)
            else -> sourceFile?.let { PdfiumRasterizer.open(it) }
        }
        val pdfbox = if (pdfium == null) {
            when {
                bundledBytes != null -> runCatching { PDDocument.load(ByteArrayInputStream(bundledBytes)) }.getOrNull()
                else -> sourceFile?.let { runCatching { PDDocument.load(it) }.getOrNull() }
            }
        } else {
            null
        }
        if (pdfium == null && pdfbox == null) {
            synchronized(this) { failedDocs += docKey }
            return null
        }
        var evictedToClose: CachedPdfDoc? = null
        var duplicate = false
        val chosen = synchronized(pdfDocs) {
            val existing = pdfDocs[docKey]
            if (existing != null) {
                existing.refs += 1
                duplicate = true
                existing
            } else {
                if (pdfDocs.size >= PDF_DOC_CACHE_MAX) {
                    val eldest = pdfDocs.remove(pdfDocs.keys.first())
                    if (eldest != null && eldest.markEvictedIfUnused()) {
                        evictedToClose = eldest
                    }
                }
                CachedPdfDoc(pdfium, pdfbox, openFallback).also {
                    it.refs = 1
                    pdfDocs[docKey] = it
                }
            }
        }
        if (duplicate) {
            pdfium?.let { runCatching { it.close() } }
            pdfbox?.let { runCatching { it.close() } }
        }
        evictedToClose?.closeNow()
        return chosen
    }

    /** The bundle first, then the file the reference names. */
    private fun bytesOf(bundledAsset: String?, domain: String?, filename: String?): ByteArray? {
        if (bundledAsset != null) bundled(bundledAsset)?.let { return it }
        val file = fileOf(domain, filename) ?: return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    private fun fileOf(domain: String?, filename: String?): File? {
        if (filename.isNullOrBlank()) return null
        extracted(filename)?.takeIf { it.isFile }?.let { return it }
        File(filename).takeIf { it.isAbsolute && it.isFile }?.let { return it }
        val relative = documentDir?.let { File(it, filename) }
        return relative?.takeIf { it.isFile }
    }

    private fun ensureRepaired(entry: CachedPdfDoc, pdf: PDDocument, index: Int) {
        if (entry.repairedPages.add(index)) {
            val page = pdf.getPage(index)
            runCatching { PdfFontRepair.repair(pdf, page) }
        }
    }

    private fun renderPdfPage(entry: CachedPdfDoc, pageNo: Int, scale: Float): ImageBitmap? {
        entry.pdfium?.let { doc ->
            if (doc.pageCount == 0) return null
            doc.renderPage(pageNo, scale)?.let { return it }
        }
        val (pdf, renderer) = entry.pdfBox() ?: return null
        if (pdf.numberOfPages == 0) return null
        val index = pageNo.coerceIn(0, pdf.numberOfPages - 1)
        ensureRepaired(entry, pdf, index)
        return PdfRenderGate.page {
            renderer.renderImage(index, scale).toComposeImageBitmap()
        }
    }

    private fun decode(bytes: ByteArray): ImageBitmap? =
        SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()

    private companion object {
        const val BASE_SCALE = 1.5f
        const val DEFAULT_EXPORT_SCALE = 2f
        const val MAX_WHOLE_SCALE = 4f
        const val MAX_TILE_SCALE = 8f
        const val MAX_WHOLE_PAGE_DIM_PX = 2400f
        const val TILE_PX = 512
        const val MAX_TILES_PER_FRAME = 16
        const val MAX_CACHE_BYTES = 128L * 1024L * 1024L
        const val PDF_DOC_CACHE_MAX = 3
        val WHOLE_SCALE_BUCKETS = floatArrayOf(1.5f, 2.0f, 3.0f, 4.0f)
        val WHOLE_SCALE_DESCENDING = floatArrayOf(4.0f, 3.0f, 2.0f, 1.5f)
    }
}
