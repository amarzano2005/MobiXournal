package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.glyphs.glyph

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect

/**
 * The page, **recorded once** as a Skia picture and replayed while a stroke is drawn.
 *
 * The cost that this removes is Kotlin's, not Skia's. `drawPageContent` recompiles every living entity
 * through `LivingInk`, measures every text box, and builds a `Path` (or a whole taper outline) for each
 * of `udiff.xopp`'s four thousand strokes — four thousand allocations *per frame*, repeated at 60 or
 * 120 frames a second for ink that did not change. Recording the same calls into a picture runs all of
 * that once; a frame then replays the picture, which Skia renders on the GPU.
 *
 * This is deliberately **not** a bitmap. The first attempt rasterised the page into an offscreen image
 * and blitted it, which put every path through Skia's **software** rasteriser instead of the window's
 * GPU surface: the watchdog measured ~780 ms per rebuild on a dense sheet. A picture keeps the drawing
 * instructions, so the replay happens where the window's canvas is — on the GPU.
 *
 * Invalidated by exactly what changes the pixels: the page (an edit), the window's density, a layer
 * switched off, the paper, or another backdrop. **The viewport does not invalidate it**: the page is
 * recorded at document scale (1 pt = `density` px) and replayed under the canvas's own matrix, so a
 * scroll is a translate and a zoom is a scale — both replays, with no re-record at all
 * (`desktop-dirty-rect-pacing-for-scrolling-and-zooming`). Recording per viewport made every frame of a
 * wheel or pinch pay the full Kotlin paint again, which on `udiff.xopp` was the 3.8 ms a dense page
 * costs.
 *
 * Scaling a *picture* is not resampling: the commands are vectors, so Skia replays them under the total
 * matrix and a glyph or a path is rasterised at the device scale the window actually has. Nothing is
 * softened by the transform — the pixels are the ones the direct paint produces, and `PagePictureTest`
 * measures the difference rather than assuming it.
 *
 * ## Two pictures, because a stroke is drawn one at a time
 *
 * A re-record on every edit is the wrong price for writing: the pen lifts once per letter, and each lift
 * used to throw the sheet away and build it again (3–7 ms on a dense page — a dropped frame every
 * stroke, `desktop-stroke-latency`). So the page is kept as a **base** picture plus **tails**: the base
 * holds everything as of the last full record, and each tail holds the elements **one lift appended on
 * the top of the page's top layer** — one picture per append, in the page's own order.
 *
 * One picture per lift, not one picture re-recorded from the whole run: replaying a run from the base at
 * every lift made the cost of a lift grow with the length of the writing burst (48 strokes of freehand is
 * thousands of segments to re-record), which is exactly the stutter a writer feels between two letters of
 * the same word. A lift now records the one element it added, and painting replays base plus one picture
 * per stroke — the GPU's own work, with no Kotlin paint at all.
 *
 * A run that grows past [MAX_TAIL_ELEMENTS] folds back into a base, so a long writing run re-records once
 * every few pages of handwriting instead of recording an ever longer tail on every lift.
 *
 * A stroke being drawn does **not** invalidate either picture: that stroke is painted over them
 * (`PageCanvas`'s drafts).
 */
internal class PagePicture {

    /** Paper and backdrop as of the last full record. */
    private var underlay: Picture? = null

    /** Per-visible-layer element chunks, each holding up to [CHUNK_SIZE] elements. */
    private var layerChunks: MutableList<List<ChunkRecord>> = mutableListOf()

    /** One picture per lift since [basePage], with the elements it holds. */
    private var tails: MutableList<ChunkRecord> = mutableListOf()

    /** How many elements the [tails] hold together — the run appended since [basePage]. */
    private var tailCount: Int = 0

    /**
     * The very element objects the [tails] drew, in the page's own order — the run's identity.
     */
    private var tailElements: List<Element> = emptyList()

    /** A contiguous slice of elements (`sliceSize` slots in the layer) and its recorded Skia picture. */
    private class ChunkRecord(val elements: List<Element>, val picture: Picture, val sliceSize: Int = elements.size)

    /** The element refs currently excluded from [layerChunks] (e.g. during a live selection drag). */
    private var activeSkipRefs: Set<com.mobixournal.render.ElementRef> = emptySet()

    /** The page [layerChunks] is the record of — the line the tail's elements are measured from. */
    private var basePage: Page? = null

    /** The page [layerChunks] plus [tails] reflect: the newest page this picture has drawn. */
    private var shown: Page? = null

    /** What [underlay] and [layerChunks] depend on besides the page's elements. */
    private var key: Key? = null

    /** The two halves a live vertical-space drag replays, or null when no such drag has been previewed. */
    private var shift: ShiftPictures? = null

    /** The page and line [shift] was recorded for; anything else is a different split. */
    private var shiftPage: Page? = null
    private var shiftLine = Double.NaN
    private var shiftKey: Key? = null

    /** Viewport-sized offscreen surface cache so steady-state frames blit once instead of replaying vectors. */
    private val surfaceCache = PageSurfaceCache()
    private var hasMultiplyInk: Boolean = false

    /** How many times the **whole** page was recorded — the number a test and the watchdog assert on. */
    var records: Int = 0
        private set

    /** How many times only the appended strokes were recorded — what a lift costs during writing. */
    var tailRecords: Int = 0
        private set

    /** How many times a partial chunk update re-recorded only the edited slice of a dense page. */
    var chunkRecords: Int = 0
        private set

    /** How many frames were served by replaying it. */
    var replays: Int = 0
        private set

    /** How many frames blitted directly from [surfaceCache]. */
    val surfaceBlits: Int get() = surfaceCache.blits

    /** How many times [surfaceCache] rendered a full viewport image. */
    val surfaceBuilds: Int get() = surfaceCache.builds

    /**
     * Everything that changes the recorded commands — the viewport is deliberately absent, and so is the
     * ink: the page's elements are compared on their own, because an appended stroke does not need a new
     * base.
     */
    private data class Key(
        val density: Float,
        val backdrop: PageBackdrop?,
        val hiddenLayers: Set<Int>,
        val width: Double,
        val height: Double,
        val background: Background,
        val backdropVersion: Int = 0,
        /**
         * The element the in-place Text field has taken over, if any.
         */
        val skip: Element? = null,
        val skipPdfUnderlay: Boolean = false,
    )

    /**
     * Paint the sheet for this frame: the recorded page, placed by the viewport's own matrix.
     */
    fun draw(
        target: DrawScope,
        page: Page,
        viewport: Viewport,
        zoom: Float,
        density: Float,
        backdrop: PageBackdrop?,
        hiddenLayers: Set<Int>,
        measurer: TextMeasurer,
        /** The element the in-place field is retyping: painted by the field, not by the sheet. */
        skip: Element? = null,
        skipPdfUnderlay: Boolean = false,
        skipRefs: Set<com.mobixournal.render.ElementRef> = emptySet(),
    ) {
        val externalPdf = skipPdfUnderlay && page.background is Background.Pdf
        val wanted = Key(
            density = density,
            backdrop = if (externalPdf) null else backdrop,
            hiddenLayers = hiddenLayers,
            width = page.width,
            height = page.height,
            background = page.background,
            backdropVersion = if (externalPdf) 0 else (backdrop?.version ?: 0),
            skip = skip,
            skipPdfUnderlay = externalPdf,
        )
        val current = shown
        if (wanted != key || current == null || (underlay == null && layerChunks.isEmpty())) {
            recordAll(wanted, page, measurer, skipRefs)
        } else if (page !== current) {
            if (skipRefs != activeSkipRefs) updateSkipRefs(wanted, current, measurer, skipRefs)
            adopt(page, wanted, measurer, skipRefs)
        } else if (skipRefs != activeSkipRefs) {
            updateSkipRefs(wanted, page, measurer, skipRefs)
        }
        target.drawIntoCanvas { canvas ->
            val ox = viewport.offsetX * density
            val oy = viewport.offsetY * density
            val viewW = kotlin.math.ceil(target.size.width).toInt()
            val viewH = kotlin.math.ceil(target.size.height).toInt()
            val allowOffscreen = !(externalPdf && hasMultiplyInk)
            val tailPics = if (tails.isEmpty()) emptyList() else tails.map { it.picture }
            surfaceCache.drawOrReplay(
                native = canvas.nativeCanvas, viewW = viewW, viewH = viewH,
                offsetX = ox, offsetY = oy, zoom = zoom,
                records = records, chunkRecords = chunkRecords,
                tails = tailPics, allowOffscreen = allowOffscreen,
            ) { dest -> replayInto(dest, ox, oy, zoom) }
        }
        replays++
    }

    /** Replay the recorded underlay, chunks, and tails into an arbitrary Skia [native] canvas. */
    internal fun replayInto(native: org.jetbrains.skia.Canvas, offsetX: Float, offsetY: Float, zoom: Float) {
        native.save()
        native.translate(offsetX, offsetY)
        native.scale(zoom, zoom)
        underlay?.let { native.drawPicture(it) }
        for (chunks in layerChunks) {
            for (chunk in chunks) native.drawPicture(chunk.picture)
        }
        for (tail in tails) native.drawPicture(tail.picture)
        native.restore()
    }

    /**
     * Paint the sheet while a **vertical-space drag** holds it, the block below the line at an offset.
     *
     * The pair is recorded once per (page, line, density, backdrop, hidden layers, skip) — the drag itself
     * only ever moves a number, so a frame here is two picture replays and nothing else ([ShiftPictures]).
     * That is the whole point: rewriting the page per sample measured 5.2 ms of reflow plus a full re-record,
     * 48 times a second on a dense sheet.
     */
    fun drawShifted(
        target: DrawScope,
        page: Page,
        viewport: Viewport,
        zoom: Float,
        density: Float,
        backdrop: PageBackdrop?,
        hiddenLayers: Set<Int>,
        measurer: TextMeasurer,
        skip: Element?,
        shift: LiveShift,
    ) {
        val wanted = Key(
            density = density,
            backdrop = backdrop,
            hiddenLayers = hiddenLayers,
            width = page.width,
            height = page.height,
            background = page.background,
            skip = skip,
        )
        var pictures = this.shift
        if (pictures == null || page !== shiftPage || shift.linePt != shiftLine || wanted != shiftKey) {
            this.shift?.close()
            pictures = ShiftPictures.record(page, shift.linePt, density, backdrop, hiddenLayers, measurer, skip)
            this.shift = pictures
            shiftPage = page
            shiftLine = shift.linePt
            shiftKey = wanted
        }
        pictures.draw(target, viewport, zoom, density, shift.dyPt)
        replays++
    }

    /** Release the native pictures — a canvased page holds a few megabytes of drawing instructions. */
    fun close() {
        surfaceCache.close()
        underlay?.close()
        underlay = null
        for (chunks in layerChunks) {
            for (chunk in chunks) chunk.picture.close()
        }
        layerChunks.clear()
        for (tail in tails) tail.picture.close()
        tails.clear()
        tailCount = 0
        basePage = null
        shown = null
        key = null
        activeSkipRefs = emptySet()
        tailElements = emptyList()
        shift?.close()
        shift = null
        shiftPage = null
        shiftLine = Double.NaN
        shiftKey = null
    }

    /**
     * A new page arrived: record only what was appended on top of it, or patch only the changed
     * chunk(s) of a dense page when elements were erased or modified.
     */
    private fun adopt(
        page: Page,
        wanted: Key,
        measurer: TextMeasurer,
        skipRefs: Set<com.mobixournal.render.ElementRef> = activeSkipRefs,
    ) {
        if (wanted.skip != null || skipRefs.isNotEmpty() || activeSkipRefs.isNotEmpty()) {
            return patchChunksOrRecordAll(wanted, page, measurer, skipRefs)
        }
        val base = basePage ?: return recordAll(wanted, page, measurer, skipRefs)
        val added = appendedElements(base, page)
            ?: return patchChunksOrRecordAll(wanted, page, measurer, skipRefs)
        if (added.size > MAX_TAIL_ELEMENTS || page.layers.lastIndex in wanted.hiddenLayers) {
            return patchChunksOrRecordAll(wanted, page, measurer, skipRefs)
        }
        if (added.size < tailCount) {
            if (!stillTheSameRun(added)) return recordAll(wanted, page, measurer, skipRefs)
            if (!dropTailsDown(added.size)) return patchChunksOrRecordAll(wanted, page, measurer, skipRefs)
        }
        if (!stillTheSameRun(added)) {
            return patchChunksOrRecordAll(wanted, page, measurer, skipRefs)
        }
        val fresh = added.subList(tailCount, added.size)
        if (fresh.isNotEmpty()) {
            val freshCopy = fresh.toList()
            tails += ChunkRecord(
                elements = freshCopy,
                picture = record(wanted, page) {
                    drawElements(freshCopy, wanted.density, measurer, wanted.skip)
                },
            )
            tailRecords++
        }
        tailCount = added.size
        tailElements = added.toList()
        shown = page
        if (fresh.any { it is com.mobixournal.format.model.Stroke && it.tool == com.mobixournal.format.model.Tool.HIGHLIGHTER }) {
            hasMultiplyInk = true
        }
    }

    private fun stillTheSameRun(added: List<Element>): Boolean {
        val shared = minOf(tailCount, added.size)
        for (position in 0 until shared) if (tailElements[position] !== added[position]) return false
        return true
    }

    /**
     * True when the page's top layer still **ends** with exactly the run the tails drew, in order.
     *
     * That is the condition for folding the tails into the chunks: a tail holds a picture of the elements
     * it was recorded from, so the page must still carry those very elements at its end. An erase inside
     * the run breaks it — the page lost one of the middle strokes, and the run's pictures belong to a page
     * that no longer exists ([PagePictureTest]).
     */
    private fun tailsDescribeRun(page: Page): Boolean {
        if (tailCount == 0) return true
        val top = page.layers.lastIndex
        if (top < 0) return false
        val elements = page.layers[top].elements
        if (elements.size < tailCount) return false
        val from = elements.size - tailCount
        for (position in 0 until tailCount) {
            if (elements[from + position] !== tailElements[position]) return false
        }
        return true
    }

    private fun dropTailsDown(target: Int): Boolean {
        var total = tailCount
        while (total > target) {
            val last = tails.lastOrNull() ?: return false
            if (total - last.elements.size < target) return false
            tails.removeAt(tails.lastIndex).picture.close()
            total -= last.elements.size
        }
        tailCount = total
        tailElements = tailElements.take(total)
        return true
    }

    /**
     * Patch only the chunks whose elements changed (e.g. during an eraser drag on a dense page),
     * leaving untouched chunks and the underlay picture intact.
     */
    private fun patchChunksOrRecordAll(
        wanted: Key,
        page: Page,
        measurer: TextMeasurer,
        skipRefs: Set<com.mobixournal.render.ElementRef> = activeSkipRefs,
    ) {
        val prevShown = shown ?: return recordAll(wanted, page, measurer, skipRefs)
        if (wanted.skip != null || skipRefs.isNotEmpty() || activeSkipRefs.isNotEmpty()) {
            return recordAll(wanted, page, measurer, skipRefs)
        }
        if (page.layers.size != prevShown.layers.size || layerChunks.size != page.layers.size) {
            return recordAll(wanted, page, measurer, skipRefs)
        }
        var totalPrev = 0
        for ((li, layer) in prevShown.layers.withIndex()) {
            if (li !in wanted.hiddenLayers) totalPrev += layer.elements.size
        }
        if (totalPrev <= CHUNK_SIZE) return recordAll(wanted, page, measurer, skipRefs)

        if (tails.isNotEmpty()) {
            val top = page.layers.lastIndex
            // Folding is only honest while the run still describes the page's last ink. An erase that
            // touched the run leaves pictures of strokes the page no longer has, so the page is recorded
            // once rather than patched — a stale picture is a sheet that lies about its own document.
            if (top < 0 || top in wanted.hiddenLayers || !tailsDescribeRun(page)) {
                return recordAll(wanted, page, measurer, skipRefs)
            }
            layerChunks[top] = layerChunks[top] + tails
            tails.clear()
            tailCount = 0
            tailElements = emptyList()
        }

        for (li in page.layers.indices) {
            if (li in wanted.hiddenLayers) continue
            val oldEls = prevShown.layers[li].elements
            val newEls = page.layers[li].elements
            if (oldEls === newEls) continue
            layerChunks[li] = patchLayerChunks(wanted, page, layerChunks[li], oldEls, newEls, measurer)
        }
        basePage = page
        shown = page
        key = wanted
        activeSkipRefs = skipRefs
        hasMultiplyInk = pageHasMultiplyInk(page, wanted.hiddenLayers, wanted.skip, skipRefs)
        chunkRecords++
    }

    /**
     * Re-record only the chunks affected by a change in [skipRefs] (when starting or ending a live
     * selection drag), leaving [underlay] and all other chunks untouched.
     */
    private fun updateSkipRefs(
        wanted: Key,
        page: Page,
        measurer: TextMeasurer,
        skipRefs: Set<com.mobixournal.render.ElementRef>,
    ) {
        if (layerChunks.size != page.layers.size || tails.isNotEmpty()) {
            return recordAll(wanted, page, measurer, skipRefs)
        }
        var total = 0
        for ((li, layer) in page.layers.withIndex()) {
            if (li !in wanted.hiddenLayers) total += layer.elements.size
        }
        if (total <= CHUNK_SIZE) return recordAll(wanted, page, measurer, skipRefs)

        for ((li, layer) in page.layers.withIndex()) {
            if (li in wanted.hiddenLayers) continue
            val oldSkip = activeSkipRefs.mapNotNullTo(HashSet()) { if (it.layerIndex == li) it.elementIndex else null }
            val newSkip = skipRefs.mapNotNullTo(HashSet()) { if (it.layerIndex == li) it.elementIndex else null }
            if (oldSkip == newSkip) continue
            val chunks = layerChunks[li]
            val updated = ArrayList<ChunkRecord>(chunks.size)
            var pos = 0
            for (chunk in chunks) {
                val end = pos + chunk.sliceSize
                val touched = oldSkip.any { it in pos until end } || newSkip.any { it in pos until end }
                if (!touched) {
                    updated.add(chunk)
                } else {
                    chunk.picture.close()
                    val slice = if (newSkip.isEmpty()) {
                        layer.elements.subList(pos, end).toList()
                    } else {
                        val filtered = ArrayList<Element>(end - pos)
                        for (i in pos until end) if (i !in newSkip) filtered.add(layer.elements[i])
                        filtered
                    }
                    val pic = record(wanted, page) { drawElements(slice, wanted.density, measurer, wanted.skip) }
                    updated.add(ChunkRecord(slice, pic, sliceSize = end - pos))
                }
                pos = end
            }
            layerChunks[li] = updated
        }
        activeSkipRefs = skipRefs
        hasMultiplyInk = pageHasMultiplyInk(page, wanted.hiddenLayers, wanted.skip, skipRefs)
        chunkRecords++
    }

    private fun patchLayerChunks(
        wanted: Key,
        page: Page,
        oldChunks: List<ChunkRecord>,
        oldEls: List<Element>,
        newEls: List<Element>,
        measurer: TextMeasurer,
    ): List<ChunkRecord> {
        val minLen = minOf(oldEls.size, newEls.size)
        var firstDiff = 0
        while (firstDiff < minLen && oldEls[firstDiff] === newEls[firstDiff]) firstDiff++
        var suffix = 0
        val maxSuffix = minOf(oldEls.size - firstDiff, newEls.size - firstDiff)
        while (suffix < maxSuffix &&
            oldEls[oldEls.size - 1 - suffix] === newEls[newEls.size - 1 - suffix]
        ) {
            suffix++
        }
        val oldEnd = oldEls.size - suffix
        val newEnd = newEls.size - suffix
        if (firstDiff == oldEnd && firstDiff == newEnd) return oldChunks

        val result = ArrayList<ChunkRecord>(oldChunks.size + 2)
        var offset = 0
        var replaceStart = -1
        var lastOverlapEnd = -1
        var emitted = false

        fun emitReplacement(from: Int, to: Int) {
            var pos = from
            while (pos < to) {
                val end = minOf(pos + CHUNK_SIZE, to)
                val slice = newEls.subList(pos, end).toList()
                val pic = record(wanted, page) { drawElements(slice, wanted.density, measurer, wanted.skip) }
                result += ChunkRecord(slice, pic)
                pos = end
            }
        }

        for (chunk in oldChunks) {
            val chunkEnd = offset + chunk.elements.size
            if (chunkEnd <= firstDiff) {
                result += chunk
            } else if (offset >= oldEnd) {
                if (!emitted && replaceStart >= 0) {
                    emitReplacement(replaceStart, lastOverlapEnd + (newEls.size - oldEls.size))
                    emitted = true
                }
                result += chunk
            } else {
                if (replaceStart < 0) replaceStart = offset
                lastOverlapEnd = chunkEnd
                chunk.picture.close()
            }
            offset = chunkEnd
        }
        if (!emitted) {
            if (replaceStart >= 0) {
                emitReplacement(replaceStart, lastOverlapEnd + (newEls.size - oldEls.size))
            } else if (newEnd > firstDiff) {
                emitReplacement(firstDiff, newEnd)
            }
        }
        if (result.size > MAX_CHUNKS_PER_LAYER) {
            for (chunk in result) chunk.picture.close()
            return recordLayerChunks(wanted, page, newEls, emptySet(), measurer)
        }
        return result
    }

    private fun recordLayerChunks(
        wanted: Key,
        page: Page,
        elements: List<Element>,
        skipInLayer: Set<Int>,
        measurer: TextMeasurer,
    ): List<ChunkRecord> {
        if (elements.isEmpty()) return emptyList()
        val chunks = ArrayList<ChunkRecord>((elements.size + CHUNK_SIZE - 1) / CHUNK_SIZE)
        var pos = 0
        while (pos < elements.size) {
            val end = minOf(pos + CHUNK_SIZE, elements.size)
            val slice = if (skipInLayer.isEmpty()) {
                elements.subList(pos, end).toList()
            } else {
                val filtered = ArrayList<Element>(end - pos)
                for (i in pos until end) {
                    if (i !in skipInLayer) filtered.add(elements[i])
                }
                filtered
            }
            if (slice.isNotEmpty() || skipInLayer.isNotEmpty()) {
                val pic = record(wanted, page) {
                    drawElements(slice, wanted.density, measurer, wanted.skip)
                }
                chunks += ChunkRecord(slice, pic, sliceSize = end - pos)
            }
            pos = end
        }
        return chunks
    }

    /** The one place the whole page becomes drawing instructions — a full record, and a new base. */
    private fun recordAll(
        wanted: Key,
        page: Page,
        measurer: TextMeasurer,
        skipRefs: Set<com.mobixournal.render.ElementRef> = activeSkipRefs,
    ) {
        underlay?.close()
        underlay = null
        for (chunks in layerChunks) {
            for (chunk in chunks) chunk.picture.close()
        }
        layerChunks.clear()
        for (tail in tails) tail.picture.close()
        tails.clear()
        tailCount = 0
        tailElements = emptyList()

        val skipUnderlay = wanted.skipPdfUnderlay && page.background is Background.Pdf
        if (!skipUnderlay) {
            val sheet = Size((page.width * wanted.density).toFloat(), (page.height * wanted.density).toFloat())
            underlay = record(wanted, page) {
                drawSheetUnderlay(page, wanted.density, sheet, wanted.backdrop, asyncBackdrop = true)
            }
        }
        for ((index, layer) in page.layers.withIndex()) {
            if (index in wanted.hiddenLayers) {
                layerChunks.add(emptyList())
                continue
            }
            val skipInLayer = if (skipRefs.isEmpty()) emptySet()
            else skipRefs.mapNotNullTo(HashSet()) { if (it.layerIndex == index) it.elementIndex else null }
            layerChunks.add(recordLayerChunks(wanted, page, layer.elements, skipInLayer, measurer))
        }
        basePage = page
        shown = page
        key = wanted
        activeSkipRefs = skipRefs
        hasMultiplyInk = pageHasMultiplyInk(page, wanted.hiddenLayers, wanted.skip, skipRefs)
        records++
    }

    /**
     * The page's commands, recorded at **document scale** (one point is `density` pixels) and anchored at
     * its own origin, so the same picture serves every scroll position and every zoom.
     */
    private fun record(wanted: Key, page: Page, body: DrawScope.() -> Unit): Picture =
        recordPicture(page, wanted.density, body)

    private companion object {
        const val MAX_TAIL_ELEMENTS = 160
        const val CHUNK_SIZE = 256
        const val MAX_CHUNKS_PER_LAYER = 64
    }
}

/** How far past the sheet a recording still accepts commands — a fifth of its long side. */
private const val CULL_MARGIN = 0.2f

/** And never less than this, so a small page's stray ink is still recorded. */
private const val MIN_CULL_MARGIN_PX = 128f

/**
 * [page]'s drawing instructions, recorded at **document scale** (one point is [density] pixels) and anchored
 * at its own origin, so one picture serves every scroll position and every zoom.
 *
 * The cull rect is the page plus a margin: ink can be drawn past the sheet's edge, and a recorder's bounds
 * are what playback is allowed to skip. Shared rather than private to [PagePicture] because the two halves a
 * vertical-space drag replays are recorded by the same rule ([ShiftPictures]) — a split sheet whose halves
 * were bounded differently would lose ink at its own seam.
 */
internal fun recordPicture(page: Page, density: Float, body: DrawScope.() -> Unit): Picture {
    val width = (page.width * density).toFloat()
    val height = (page.height * density).toFloat()
    val margin = (maxOf(width, height) * CULL_MARGIN).coerceAtLeast(MIN_CULL_MARGIN_PX)
    val recorder = PictureRecorder()
    val canvas = recorder.beginRecording(Rect.makeLTRB(-margin, -margin, width + margin, height + margin))
    CanvasDrawScope().draw(
        density = Density(density),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas.asComposeCanvas(),
        size = Size(width, height),
        block = body,
    )
    return recorder.finishRecordingAsPicture()
}

/**
 * The elements [next] appended on top of [previous], or null when the change was not a pure append.
 *
 * Only the **last** layer may grow: the tail is painted after everything the base holds, which is the
 * page's own order only when the new ink sits on top of every other layer. Every other layer must hold
 * the very same element objects, in the same order — a removal there is ink the base still shows, and no
 * picture can take that back.
 *
 * Pure and identity-based, so a test can state exactly which edits are incremental and which are not
 * (`PagePictureTest`).
 */
internal fun appendedElements(previous: Page, next: Page): List<Element>? {
    if (previous.layers.isEmpty() || previous.layers.size != next.layers.size) return null
    val top = previous.layers.lastIndex
    for (index in previous.layers.indices) {
        val old = previous.layers[index].elements
        val fresh = next.layers[index].elements
        if (index == top) {
            if (fresh.size < old.size) return null
        } else if (fresh.size != old.size) {
            return null
        }
        for (position in old.indices) if (old[position] !== fresh[position]) return null
    }
    val old = previous.layers[top].elements
    return next.layers[top].elements.subList(old.size, next.layers[top].elements.size)
}
