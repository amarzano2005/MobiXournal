package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.UnderlineSpan
import android.util.Log
import android.util.LruCache
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import java.util.IdentityHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Draws the non-stroke [Element]s — text boxes, images, and LaTeX images — onto the page canvas.
 * All element geometry is page-local pt; the caller passes the page [scale] (px per pt) and the
 * page's top-left offset (`offsetX`, `offsetY`, px) so elements land in the same space as the strokes.
 *
 * Decoded image bitmaps are cached by byte-array reference and a 128 px draw-size bucket, so a large
 * PNG isn't re-decoded every frame and a copy moved or resized by a drag reuses the same decode.
 * Those bitmaps are charged to the shared [BitmapBudget] and handed back least-recently-used first
 * ([trim]), so a document with many embedded pictures can't grow the heap without bound — the same
 * arrangement [InkCache] and [ImageBackgroundCache] live under. Call [close] when the renderer is
 * done (surface teardown, one-shot thumbnail) to recycle what it holds and leave the budget.
 *
 * A `<teximage>` carries only its LaTeX source in our model (no rendered glyphs), so the source is
 * parsed once (cached by element identity, like the bitmap cache) into a [LatexNode] tree and drawn
 * as real math by [LatexRenderer]. Any parse/draw failure falls back to the raw source text so a
 * malformed formula can never crash a frame.
 */
class ElementRenderer(
    private val budget: BitmapBudget = BitmapBudget.shared,
    private val onImageReady: (() -> Unit)? = null,
) : BitmapBudget.Client, TextWidth {

    /** Guards [bitmapCache]: [trim] can arrive from another cache's worker thread. */
    private val lock = Any()
    private val textPaint = Paint(TEXT_PAINT_FLAGS).apply { hinting = Paint.HINTING_OFF }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** Text element currently open in the inline Compose editor; skipped here to avoid ghosting. */
    @Volatile
    var hiddenTextElement: TextElement? = null
    /** Access order, so the iterator hands [trim] the least recently drawn image first. */
    private val bitmapCache = LinkedHashMap<ImageElementCacheKey, Bitmap>(16, 0.75f, true)
    private val pendingImages = HashSet<ImageElementCacheKey>()
    /** Failed decodes wait before retrying; a transient OOM must not blank the picture forever. */
    private val failedImages = HashMap<ImageElementCacheKey, Long>()
    @Volatile
    private var closed = false
    private var imageWorker: ExecutorService? = null
    private data class MathCacheKey(val source: String, val flavor: MathFlavor)

    private val latexRenderer = LatexRenderer()
    private val texCache = LruCache<MathCacheKey, LatexNode>(256)
    private val richLayoutCache = IdentityHashMap<TextElement, StaticLayout>()

    init {
        budget.register(this)
    }

    /** Recycle every decoded bitmap and leave the shared budget. The renderer is unusable after. */
    fun close() {
        var freed = 0L
        var workerToStop: ExecutorService? = null
        synchronized(lock) {
            closed = true
            for (bmp in bitmapCache.values) { freed += bmp.byteCount.toLong(); bmp.recycle() }
            bitmapCache.clear()
            pendingImages.clear()
            failedImages.clear()
            workerToStop = imageWorker
            imageWorker = null
        }
        workerToStop?.shutdownNow()
        texCache.evictAll()
        richLayoutCache.clear()
        budget.unregister(this)
        if (freed > 0) budget.credit(freed)
    }

    /**
     * Give [bytes] back, least-recently-drawn image first. As in [InkCache.trim], bitmaps dropped
     * here are **not** recycled: this can run on another cache's worker thread while the drawing
     * thread still holds one for the current frame.
     */
    override fun trim(bytes: Long): Long {
        var freed = 0L
        synchronized(lock) {
            val it = bitmapCache.entries.iterator()
            while (freed < bytes && it.hasNext()) {
                freed += it.next().value.byteCount.toLong()
                it.remove()
            }
        }
        return freed
    }

    fun draw(canvas: Canvas, element: Element, scale: Float, offsetX: Float, offsetY: Float) {
        when (element) {
            is TextElement -> {
                val hidden = hiddenTextElement
                val isHidden = hidden != null && (
                    element === hidden ||
                        (element.id != null && element.id == hidden.id) ||
                        element == hidden
                    )
                if (!isHidden) drawText(canvas, element, scale, offsetX, offsetY)
            }
            is ImageElement -> drawImage(canvas, element, scale, offsetX, offsetY)
            is TexImageElement -> drawTex(canvas, element, scale, offsetX, offsetY)
            is MathBlockElement -> drawMath(canvas, element, scale, offsetX, offsetY)
            else -> Unit // strokes are drawn by DrawingSurfaceView
        }
    }

    private fun drawText(canvas: Canvas, t: TextElement, scale: Float, offsetX: Float, offsetY: Float) {
        if (scale <= 0f) return
        if (t.isRichOrWrapped) {
            drawRichText(canvas, t, scale, offsetX, offsetY)
            return
        }
        textPaint.isUnderlineText = false
        textPaint.isStrikeThruText = false
        textPaint.color = t.color
        textPaint.textSize = (t.size * TEXT_LAYOUT_SCALE).toFloat().coerceAtLeast(1f)
        textPaint.typeface = typefaceFor(t.font)
        val fm = textPaint.fontMetrics
        val lineHeight = fm.descent - fm.ascent
        val lines = TextBlock.lines(t.content)
        val baselines = TextBlock.baselines(lines.size, 0f, fm.ascent, lineHeight)
        val originX = offsetX + (t.x * scale).toFloat()
        val originY = offsetY + (t.y * scale).toFloat()
        val drawScale = scale / TEXT_LAYOUT_SCALE
        canvas.save()
        canvas.translate(originX, originY)
        canvas.scale(drawScale, drawScale)
        for (i in lines.indices) canvas.drawText(lines[i], 0f, baselines[i], textPaint)
        canvas.restore()
    }

    private fun drawRichText(canvas: Canvas, t: TextElement, scale: Float, offsetX: Float, offsetY: Float) {
        if (scale <= 0f) return
        val staticLayout = richLayoutFor(t)
        val originX = offsetX + (t.x * scale).toFloat()
        val originY = offsetY + (t.y * scale).toFloat()
        val drawScale = scale / TEXT_LAYOUT_SCALE
        canvas.save()
        canvas.translate(originX, originY)
        canvas.scale(drawScale, drawScale)
        staticLayout.draw(canvas)
        canvas.restore()
    }

    private fun richLayoutFor(t: TextElement): StaticLayout {
        richLayoutCache[t]?.let { return it }
        val spannable = buildRichSpannable(t)
        val paint = TextPaint(TEXT_PAINT_FLAGS).apply {
            hinting = Paint.HINTING_OFF
            typeface = typefaceFor(t.font)
            textSize = (t.size * TEXT_LAYOUT_SCALE).toFloat().coerceAtLeast(1f)
            color = t.color
        }
        val widthPx = if (t.widthPt != null) {
            (t.widthPt!! * TEXT_LAYOUT_SCALE).roundToInt().coerceAtLeast(1)
        } else {
            val str = spannable.toString()
            var maxLine = 0f
            var lineStart = 0
            while (lineStart <= str.length) {
                val nl = str.indexOf('\n', lineStart)
                val lineEnd = if (nl >= 0) nl else str.length
                val w = StaticLayout.getDesiredWidth(spannable, lineStart, lineEnd, paint)
                if (w > maxLine) maxLine = w
                if (nl < 0) break
                lineStart = nl + 1
            }
            ceil(maxLine).toInt().coerceAtLeast(1)
        }
        val layoutAlign = when (t.align) {
            TextAlign.LEFT, TextAlign.JUSTIFY -> Layout.Alignment.ALIGN_NORMAL
            TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val spacingMult = t.lineSpacing.toFloat().coerceAtLeast(0.5f)
        val layout = StaticLayout.Builder
            .obtain(spannable, 0, spannable.length, paint, widthPx)
            .setAlignment(layoutAlign)
            .setIncludePad(false)
            .setLineSpacing(0f, spacingMult)
            .apply {
                if (t.align == TextAlign.JUSTIFY && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                }
            }
            .build()
        if (richLayoutCache.size >= MAX_RICH_LAYOUT_CACHE) richLayoutCache.clear()
        richLayoutCache[t] = layout
        return layout
    }

    private fun buildRichSpannable(t: TextElement): SpannableStringBuilder {
        val fd = FontDescription.parse(t.font)
        val runs = t.runs ?: listOf(TextRun(text = t.content, bold = fd.bold, italic = fd.italic))
        val sb = SpannableStringBuilder()
        var lineIndex = 0
        var atLineStart = true

        fun appendListPrefixIfNeeded() {
            if (!atLineStart || t.listKind == TextListKind.NONE) return
            val prefix = if (t.listKind == TextListKind.BULLET) "• " else "${lineIndex + 1}. "
            val pStart = sb.length
            sb.append(prefix)
            sb.setSpan(ForegroundColorSpan(t.color), pStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(TypefaceSpanCompat(typefaceFor(t.font)), pStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            atLineStart = false
        }

        for (run in runs) {
            val parts = run.text.split('\n')
            parts.forEachIndexed { idx, part ->
                if (idx > 0) {
                    sb.append('\n')
                    lineIndex += 1
                    atLineStart = true
                }
                appendListPrefixIfNeeded()
                if (part.isNotEmpty()) {
                    val start = sb.length
                    sb.append(part)
                    val end = sb.length
                    val rFont = FontDescription(run.font ?: fd.family, run.bold, run.italic).compose()
                    sb.setSpan(TypefaceSpanCompat(typefaceFor(rFont)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (run.size != null && run.size != t.size && t.size > 0.0) {
                        sb.setSpan(RelativeSizeSpan((run.size!! / t.size).toFloat()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    sb.setSpan(ForegroundColorSpan(run.color ?: t.color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (run.highlightColor != null) {
                        sb.setSpan(BackgroundColorSpan(run.highlightColor!!), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    if (run.underline) sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (run.strikethrough) sb.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        return sb
    }

    private class TypefaceSpanCompat(private val typeface: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) { tp.typeface = typeface }
        override fun updateMeasureState(tp: TextPaint) { tp.typeface = typeface }
    }

    /**
     * The advance of [text] at [sizePt], in points — measured with the same [Paint] and typeface
     * [drawText] uses, so a table cell's text can be centred on what is drawn rather than on the
     * per-character estimate in `ElementBounds` ([TextWidth]). A multi-line cell measures its widest
     * line, which is the box the renderer draws.
     */
    override fun of(text: String, sizePt: Double, bold: Boolean): Double {
        textPaint.typeface = typefaceFor(
            FontDescription(InkTokens.FIGURE_LABEL_FONT, bold = bold, italic = false).compose(),
        )
        textPaint.textSize = (sizePt * TEXT_LAYOUT_SCALE).toFloat().coerceAtLeast(1f)
        return (text.split('\n').maxOfOrNull { textPaint.measureText(it).toDouble() } ?: 0.0) / TEXT_LAYOUT_SCALE
    }

    /**
     * The distance [drawText] puts between two lines at [sizePt], in points — the real font metrics,
     * not the estimate — so a cell split into its lines keeps the leading it is drawn with.
     */
    override fun lineHeightOf(sizePt: Double, bold: Boolean): Double {
        textPaint.typeface = typefaceFor(
            FontDescription(InkTokens.FIGURE_LABEL_FONT, bold = bold, italic = false).compose(),
        )
        textPaint.textSize = (sizePt * TEXT_LAYOUT_SCALE).toFloat().coerceAtLeast(1f)
        val metrics = textPaint.fontMetrics
        return (metrics.descent - metrics.ascent).toDouble() / TEXT_LAYOUT_SCALE
    }

    /**
     * Resolve a `.xopp` font description into an Android [Typeface]. The Pango-style bold/italic
     * tokens become a [Typeface] style, and the desktop family names Xournal++ uses map onto the
     * generic Android families (unknown families fall back to Android's own resolution).
     */
    private fun typefaceFor(font: String): Typeface {
        val fd = FontDescription.parse(font)
        BundledTextFonts.typefaceFor(fd.family, fd.bold, fd.italic)?.let { return it }
        val style = when {
            fd.bold && fd.italic -> Typeface.BOLD_ITALIC
            fd.bold -> Typeface.BOLD
            fd.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val key = fd.family.trim().lowercase()
        val androidFamily = when {
            key == "sans" || key == "sans-serif" || key == "dejavu sans" || key == "dejavusans" -> "sans-serif"
            key == "serif" || key == "times new roman" || key == "georgia" || key == "cambria" -> "serif"
            key == "monospace" || key == "mono" || key == "courier new" ||
                key == "dejavu sans mono" || key == "dejavusansmono" ||
                key == "jetbrains mono" || "mono" in key -> "monospace"
            else -> fd.family
        }
        return Typeface.create(androidFamily, style)
    }

    private fun drawImage(canvas: Canvas, img: ImageElement, scale: Float, offsetX: Float, offsetY: Float) {
        val dst = rect(img.left, img.top, img.right, img.bottom, scale, offsetX, offsetY)
        val reqW = dst.width().toInt().coerceAtLeast(1)
        val reqH = dst.height().toInt().coerceAtLeast(1)
        val key = ImageElementCacheKey.of(img.data, reqW, reqH)
        val cached = synchronized(lock) { bitmapCache[key] }
        val bmp: Bitmap? = if (cached != null) {
            cached
        } else if (onImageReady != null) {
            val (standIn, shouldRetry) = synchronized(lock) {
                nearestCachedLocked(key) to shouldRetryLocked(key)
            }
            if (shouldRetry) enqueueImageDecode(key, img.data, reqW, reqH)
            standIn
        } else {
            val (standIn, shouldRetry) = synchronized(lock) {
                nearestCachedLocked(key) to shouldRetryLocked(key)
            }
            if (!shouldRetry) return standIn?.let { canvas.drawBitmap(it, null, dst, bitmapPaint) } ?: Unit
            val fresh = decodeSampledBitmap(img.data, reqW, reqH)
            if (fresh == null) {
                synchronized(lock) { recordFailureLocked(key) }
                standIn
            } else {
                val bytes = fresh.byteCount.toLong()
                val charged = budget.chargeIfRegistered(this, bytes)
                var discarded = false
                var replaced = 0L
                synchronized(lock) {
                    if (!charged || closed) {
                        discarded = true
                    } else {
                        replaced = bitmapCache.put(key, fresh)?.byteCount?.toLong() ?: 0L
                        failedImages.remove(key)
                    }
                }
                if (discarded) {
                    if (charged) budget.credit(bytes)
                    fresh.recycle()
                    standIn
                } else {
                    if (replaced > 0L) budget.credit(replaced)
                    fresh
                }
            }
        }
        if (bmp != null) canvas.drawBitmap(bmp, null, dst, bitmapPaint)
    }

    /** Caller holds [lock]. Closest already-decoded bucket for [key]'s bytes, if any. */
    private fun nearestCachedLocked(key: ImageElementCacheKey): Bitmap? {
        val nearest = ImageElementCacheKey.nearest(key, bitmapCache.keys) ?: return null
        return bitmapCache[nearest]
    }

    /** Caller holds [lock]. A failed decode is retried after a short back-off, never banned forever. */
    private fun shouldRetryLocked(key: ImageElementCacheKey): Boolean {
        val failedAt = failedImages[key] ?: return true
        if (System.nanoTime() - failedAt >= FAILED_IMAGE_RETRY_NANOS) {
            failedImages.remove(key)
            return true
        }
        return false
    }

    /** Caller holds [lock]. Keep the failure table bounded so it cannot grow with the document. */
    private fun recordFailureLocked(key: ImageElementCacheKey) {
        if (failedImages.size >= MAX_FAILED_IMAGES) failedImages.clear()
        failedImages[key] = System.nanoTime()
    }

    private fun enqueueImageDecode(key: ImageElementCacheKey, data: ByteArray, reqW: Int, reqH: Int) {
        val worker = synchronized(lock) {
            if (closed || bitmapCache.containsKey(key) || !pendingImages.add(key)) return
            imageWorker ?: Executors.newSingleThreadExecutor { r ->
                Thread(r, "image-element-decode").apply { isDaemon = true }
            }.also { imageWorker = it }
        }
        try {
            worker.execute {
                val fresh = decodeSampledBitmap(data, reqW, reqH)
                if (fresh == null) {
                    synchronized(lock) {
                        pendingImages.remove(key)
                        recordFailureLocked(key)
                    }
                    return@execute
                }
                val bytes = fresh.byteCount.toLong()
                val charged = budget.chargeIfRegistered(this, bytes)
                var discarded = false
                var replaced = 0L
                var notify = false
                synchronized(lock) {
                    pendingImages.remove(key)
                    if (!charged || closed || bitmapCache.containsKey(key)) {
                        discarded = true
                    } else {
                        replaced = bitmapCache.put(key, fresh)?.byteCount?.toLong() ?: 0L
                        failedImages.remove(key)
                        notify = !closed
                    }
                }
                if (discarded) {
                    if (charged) budget.credit(bytes)
                    fresh.recycle()
                    return@execute
                }
                if (replaced > 0L) budget.credit(replaced)
                if (notify) onImageReady?.invoke()
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            synchronized(lock) { pendingImages.remove(key) }
        }
    }

    private fun decodeSampledBitmap(data: ByteArray, reqW: Int, reqH: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= reqH &&
            bounds.outWidth / (sample * 2) >= reqW &&
            sample < MAX_IMAGE_SAMPLE_SIZE
        ) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "out of memory decoding a ${data.size}-byte embedded image", e)
        null
    }

    private fun drawTex(canvas: Canvas, tex: TexImageElement, scale: Float, offsetX: Float, offsetY: Float) {
        if (tex.latex.isBlank()) return
        val flavor = MathSourceParser.flavorOf(tex.extraAttrs[MathBlockInk.FLAVOR_ATTR])
        val align = MathBlockInk.alignOf(tex.extraAttrs[MathBlockInk.ALIGN_ATTR])
        val fontSizePt = MathBlockInk.fontSizeOf(tex.extraAttrs[MathBlockInk.FONT_SIZE_ATTR])
        val bg = MathBlockInk.bgColorOf(tex.extraAttrs[MathBlockInk.BG_COLOR_ATTR])
        drawFormula(
            canvas, tex.latex, flavor, tex.color,
            rect(tex.left, tex.top, tex.right, tex.bottom, scale, offsetX, offsetY),
            scale, (tex.right - tex.left).coerceAtLeast(1.0), (tex.bottom - tex.top).coerceAtLeast(1.0),
            align, fontSizePt, bg,
        )
    }

    /** A living math block is drawn exactly as its `<teximage>` sibling: same parser, same fit. */
    private fun drawMath(canvas: Canvas, block: MathBlockElement, scale: Float, offsetX: Float, offsetY: Float) {
        if (block.source.isBlank()) return
        drawFormula(
            canvas, block.source, block.flavor, block.color,
            rect(block.left, block.top, block.right, block.bottom, scale, offsetX, offsetY),
            scale, (block.right - block.left).coerceAtLeast(1.0), (block.bottom - block.top).coerceAtLeast(1.0),
            block.align, block.fontSizePt, block.backgroundColor,
        )
    }

    /**
     * Typeset [source] into [dst] at [color], laying out in page points ([boxWidthPt] × [boxHeightPt])
     * so zoomed/high-DPI canvases never hit the 48 pt clamp.
     */
    private fun drawFormula(
        canvas: Canvas,
        source: String,
        flavor: MathFlavor,
        color: Int,
        dst: RectF,
        scale: Float,
        boxWidthPt: Double,
        boxHeightPt: Double,
        align: MathAlign,
        fontSizePt: Double?,
        backgroundColor: Int?,
    ) {
        val key = MathCacheKey(source, flavor)
        val node = texCache.get(key) ?: try {
            MathSourceParser.parse(source, flavor).also { texCache.put(key, it) }
        } catch (e: Throwable) {
            Log.w(TAG, "cannot parse formula \"$source\" — falling back to raw source", e)
            null
        }
        if (node != null) {
            try {
                latexRenderer.draw(
                    canvas = canvas,
                    node = node,
                    bounds = dst,
                    color = color,
                    maxFontSize = dst.height(),
                    renderScale = scale,
                    boxWidthPt = boxWidthPt,
                    boxHeightPt = boxHeightPt,
                    align = align,
                    fontSizePt = fontSizePt,
                    backgroundColor = backgroundColor,
                )
                return
            } catch (e: Throwable) {
                Log.w(TAG, "cannot draw formula \"$source\" — falling back to raw source", e)
            }
        }
        drawFormulaFallback(canvas, source, color, dst, scale)
    }

    /** Last-resort rendering: draw the raw source as monospace text, clipped to the box. */
    private fun drawFormulaFallback(canvas: Canvas, source: String, color: Int, dst: RectF, scale: Float) {
        textPaint.color = color
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = formulaFallbackTextSize(dst.height(), scale)
        val fm = textPaint.fontMetrics
        canvas.save()
        canvas.clipRect(dst)
        canvas.drawText(source, dst.left + 2f, dst.top - fm.ascent + 2f, textPaint)
        canvas.restore()
    }

    private fun rect(left: Double, top: Double, right: Double, bottom: Double, scale: Float, offsetX: Float, offsetY: Float) =
        RectF(
            offsetX + (left * scale).toFloat(),
            offsetY + (top * scale).toFloat(),
            offsetX + (right * scale).toFloat(),
            offsetY + (bottom * scale).toFloat(),
        )

    private companion object {
        const val TAG = "ElementRenderer"
        const val MAX_IMAGE_SAMPLE_SIZE = 16
        const val TEXT_PAINT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        const val MAX_RICH_LAYOUT_CACHE = 256
        const val TEXT_LAYOUT_SCALE = 4f
        const val MAX_FAILED_IMAGES = 64
        const val FAILED_IMAGE_RETRY_NANOS = 1_500_000_000L
    }
}

/** Clamped monospace text size for malformed/unrenderable formulas; never throws when `scale < 0.5714`. */
internal fun formulaFallbackTextSize(boxHeightPx: Float, scale: Float): Float {
    val maxSize = (14f * scale).coerceAtLeast(1f)
    val minSize = minOf(8f, maxSize)
    return (boxHeightPx * 0.5f).coerceIn(minSize, maxSize)
}
