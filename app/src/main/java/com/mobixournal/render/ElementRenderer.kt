package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Log
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import java.util.IdentityHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Draws the non-stroke [Element]s — text boxes, images, and LaTeX images — onto the page canvas.
 * All element geometry is page-local pt; the caller passes the page [scale] (px per pt) and the
 * page's top-left offset (`offsetX`, `offsetY`, px) so elements land in the same space as the strokes.
 *
 * Decoded image bitmaps are cached by element identity so a large PNG isn't re-decoded every frame.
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
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** Text element currently open in the inline Compose editor; skipped here to avoid ghosting. */
    @Volatile
    var hiddenTextElement: TextElement? = null
    /** Access order, so the iterator hands [trim] the least recently drawn image first. */
    private val bitmapCache = LinkedHashMap<IdentityKey, Bitmap?>(16, 0.75f, true)
    private val pendingImages = HashSet<IdentityKey>()
    private var imageWorker: ExecutorService? = null
    private val latexRenderer = LatexRenderer()
    private val texCache = IdentityHashMap<Any, LatexNode?>()

    init {
        budget.register(this)
    }

    /**
     * A cache key that is the *element itself* by reference: [ImageElement.equals] compares whole
     * byte arrays, so hashing by content would cost megabytes of work per image per frame.
     */
    private class IdentityKey(val element: ImageElement) {
        override fun hashCode(): Int = System.identityHashCode(element)
        override fun equals(other: Any?): Boolean =
            other is IdentityKey && other.element === element
    }

    /** Recycle every decoded bitmap and leave the shared budget. The renderer is unusable after. */
    fun close() {
        var freed = 0L
        var workerToStop: ExecutorService? = null
        synchronized(lock) {
            for (bmp in bitmapCache.values) bmp?.let { freed += it.byteCount.toLong(); it.recycle() }
            bitmapCache.clear()
            pendingImages.clear()
            workerToStop = imageWorker
            imageWorker = null
        }
        workerToStop?.shutdownNow()
        texCache.clear()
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
                freed += it.next().value?.byteCount?.toLong() ?: 0L
                it.remove()
            }
        }
        return freed
    }

    fun draw(canvas: Canvas, element: Element, scale: Float, offsetX: Float, offsetY: Float) {
        when (element) {
            is TextElement -> {
                val hidden = hiddenTextElement
                if (hidden == null || (element !== hidden && element != hidden)) {
                    drawText(canvas, element, scale, offsetX, offsetY)
                }
            }
            is ImageElement -> drawImage(canvas, element, scale, offsetX, offsetY)
            is TexImageElement -> drawTex(canvas, element, scale, offsetX, offsetY)
            is MathBlockElement -> drawMath(canvas, element, scale, offsetX, offsetY)
            else -> Unit // strokes are drawn by DrawingSurfaceView
        }
    }

    private fun drawText(canvas: Canvas, t: TextElement, scale: Float, offsetX: Float, offsetY: Float) {
        if (t.isRichOrWrapped) {
            drawRichText(canvas, t, scale, offsetX, offsetY)
            return
        }
        textPaint.isUnderlineText = false
        textPaint.isStrikeThruText = false
        textPaint.color = t.color
        textPaint.textSize = (t.size * scale).toFloat()
        textPaint.typeface = typefaceFor(t.font)
        val fm = textPaint.fontMetrics
        val topPx = offsetY + (t.y * scale).toFloat()
        val xPx = offsetX + (t.x * scale).toFloat()
        val lineHeight = fm.descent - fm.ascent
        val lines = TextBlock.lines(t.content)
        val baselines = TextBlock.baselines(lines.size, topPx, fm.ascent, lineHeight)
        for (i in lines.indices) canvas.drawText(lines[i], xPx, baselines[i], textPaint)
    }

    private fun drawRichText(canvas: Canvas, t: TextElement, scale: Float, offsetX: Float, offsetY: Float) {
        val result = RichTextLayout.layout(t)
        val originX = offsetX + (t.x * scale).toFloat()
        val originY = offsetY + (t.y * scale).toFloat()
        for (line in result.lines) {
            val baselineY = originY + (line.baselineYOffsetPt * scale).toFloat()
            val topY = originY + (line.topOffsetPt * scale).toFloat()
            val bottomY = topY + (line.lineHeightPt * scale).toFloat()
            val lineStartX = originX + (line.lineXOffsetPt * scale).toFloat()
            if (line.prefix != null) {
                textPaint.isUnderlineText = false
                textPaint.isStrikeThruText = false
                textPaint.color = t.color
                textPaint.textSize = (t.size * scale).toFloat()
                textPaint.typeface = typefaceFor(t.font)
                val prefixX = originX + ((line.lineXOffsetPt - line.prefixWidthPt).coerceAtLeast(0.0) * scale).toFloat()
                canvas.drawText(line.prefix!!, prefixX, baselineY, textPaint)
            }
            for (seg in line.segments) {
                val segX = lineStartX + (seg.xOffsetPt * scale).toFloat()
                val segW = (seg.widthPt * scale).toFloat()
                if (seg.highlightColor != null && segW > 0f) {
                    highlightPaint.color = seg.highlightColor!!
                    canvas.drawRect(segX, topY, segX + segW, bottomY, highlightPaint)
                }
                textPaint.color = seg.color
                textPaint.textSize = (seg.size * scale).toFloat()
                textPaint.typeface = typefaceFor(FontDescription(seg.font, seg.bold, seg.italic).compose())
                textPaint.isUnderlineText = seg.underline
                textPaint.isStrikeThruText = seg.strikethrough
                canvas.drawText(seg.text, segX, baselineY, textPaint)
            }
        }
        textPaint.isUnderlineText = false
        textPaint.isStrikeThruText = false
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
        textPaint.textSize = sizePt.toFloat()
        return text.split('\n').maxOfOrNull { textPaint.measureText(it).toDouble() } ?: 0.0
    }

    /**
     * The distance [drawText] puts between two lines at [sizePt], in points — the real font metrics,
     * not the estimate — so a cell split into its lines keeps the leading it is drawn with.
     */
    override fun lineHeightOf(sizePt: Double, bold: Boolean): Double {
        textPaint.typeface = typefaceFor(
            FontDescription(InkTokens.FIGURE_LABEL_FONT, bold = bold, italic = false).compose(),
        )
        textPaint.textSize = sizePt.toFloat()
        val metrics = textPaint.fontMetrics
        return (metrics.descent - metrics.ascent).toDouble()
    }

    /**
     * Resolve a `.xopp` font description into an Android [Typeface]. The Pango-style bold/italic
     * tokens become a [Typeface] style, and the desktop family names Xournal++ uses map onto the
     * generic Android families (unknown families fall back to Android's own resolution).
     */
    private fun typefaceFor(font: String): Typeface {
        val fd = FontDescription.parse(font)
        val style = when {
            fd.bold && fd.italic -> Typeface.BOLD_ITALIC
            fd.bold -> Typeface.BOLD
            fd.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val androidFamily = when (fd.family.lowercase()) {
            "sans", "sans-serif" -> "sans-serif"
            "serif" -> "serif"
            "monospace", "mono" -> "monospace"
            else -> fd.family
        }
        return Typeface.create(androidFamily, style)
    }

    private fun drawImage(canvas: Canvas, img: ImageElement, scale: Float, offsetX: Float, offsetY: Float) {
        val dst = rect(img.left, img.top, img.right, img.bottom, scale, offsetX, offsetY)
        val reqW = dst.width().toInt().coerceAtLeast(1)
        val reqH = dst.height().toInt().coerceAtLeast(1)
        val key = IdentityKey(img)
        val cached = synchronized(lock) { if (bitmapCache.containsKey(key)) bitmapCache[key] else MISS }
        val bmp: Bitmap = if (cached !== MISS) {
            (cached as Bitmap?) ?: return
        } else if (onImageReady != null) {
            enqueueImageDecode(key, img, reqW, reqH)
            return
        } else {
            val fresh = decodeSampledBitmap(img.data, reqW, reqH)
            synchronized(lock) { bitmapCache[key] = fresh }
            fresh?.let { budget.charge(this, it.byteCount.toLong()) }
            fresh ?: return
        }
        canvas.drawBitmap(bmp, null, dst, bitmapPaint)
    }

    private fun enqueueImageDecode(key: IdentityKey, img: ImageElement, reqW: Int, reqH: Int) {
        val worker = synchronized(lock) {
            if (bitmapCache.containsKey(key) || !pendingImages.add(key)) return
            imageWorker ?: Executors.newSingleThreadExecutor { r ->
                Thread(r, "image-element-decode").apply { isDaemon = true }
            }.also { imageWorker = it }
        }
        worker.execute {
            val fresh = decodeSampledBitmap(img.data, reqW, reqH)
            synchronized(lock) {
                pendingImages.remove(key)
                if (!bitmapCache.containsKey(key)) bitmapCache[key] = fresh
            }
            fresh?.let { budget.charge(this, it.byteCount.toLong()) }
            onImageReady?.invoke()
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
        drawFormula(canvas, tex.latex, tex.color, rect(tex.left, tex.top, tex.right, tex.bottom, scale, offsetX, offsetY), tex, scale)
    }

    /** A living math block is drawn exactly as its `<teximage>` sibling: same parser, same fit. */
    private fun drawMath(canvas: Canvas, block: MathBlockElement, scale: Float, offsetX: Float, offsetY: Float) {
        if (block.source.isBlank()) return
        drawFormula(
            canvas, block.source, block.color,
            rect(block.left, block.top, block.right, block.bottom, scale, offsetX, offsetY), block, scale,
        )
    }

    /**
     * Typeset [source] into [dst] at [color]. [cacheKey] is the element's identity, so a parsed tree is
     * kept for as long as the immutable element it belongs to — a text image and a math block each
     * cache their own parse without one evicting the other.
     */
    private fun drawFormula(canvas: Canvas, source: String, color: Int, dst: RectF, cacheKey: Any, scale: Float) {
        val node = try {
            texCache.getOrPut(cacheKey) { LatexParser.parse(source) }
        } catch (e: Throwable) {
            Log.w(TAG, "cannot parse formula \"$source\" — falling back to raw source", e)
            null
        }
        if (node != null) {
            try {
                // Cap the font so a single glyph never balloons past the box; fit does the rest.
                latexRenderer.draw(canvas, node, dst, color, dst.height())
                return
            } catch (e: Throwable) {
                Log.w(TAG, "cannot draw formula \"$source\" — falling back to raw source", e)
                // fall through to the raw-source fallback below
            }
        }
        drawFormulaFallback(canvas, source, color, dst, scale)
    }

    /** Last-resort rendering: draw the raw source as monospace text, clipped to the box. */
    private fun drawFormulaFallback(canvas: Canvas, source: String, color: Int, dst: RectF, scale: Float) {
        textPaint.color = color
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = (dst.height() * 0.5f).coerceIn(8f, 14f * scale)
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

        /** Distinguishes "not cached" from a cached null (an image whose bytes won't decode). */
        val MISS = Any()
    }
}
