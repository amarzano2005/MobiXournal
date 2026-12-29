package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.isLivingEntity

/** How the eraser removes ink: rub out touched segments, or delete whole strokes. */
enum class EraserMode { STANDARD, WHOLE_STROKE }

/**
 * How much bigger the eraser tip is than the pen tip it follows. The eraser has no size scheme of
 * its own — it rides the same three configurable pen-width slots as the pen ([AppSettings.penWidths]),
 * so picking a tip size in the rail's Size popup sizes both. A pen width is a **diameter** and this
 * yields a **radius**, so a factor of 1 makes the eraser's radius the pen's full width — a rubber
 * twice as wide as the ink it rubs out, which is enough to aim without swallowing the page.
 */
const val ERASER_RADIUS_FACTOR: Double = 1.0

/** Smallest eraser tip, in pt — a hair-thin pen still needs a tip you can aim. */
const val ERASER_RADIUS_MIN_PT: Double = 1.0

/** Minimum hit radius in document pt for whole-stroke erasing so thin shape edges stay easy to catch. */
const val WHOLE_STROKE_MIN_HIT_PT: Double = 4.0

/** Minimum hit radius in screen dp for whole-stroke erasing at low zoom levels. */
const val WHOLE_STROKE_MIN_HIT_DP: Double = 6.0

/**
 * The eraser tip radius for a pen width of [widthPt], in document **pt**, so the tip covers the same
 * ink at every zoom level — the same as on the desktop.
 */
fun eraserRadiusPt(widthPt: Float): Double =
    (widthPt * ERASER_RADIUS_FACTOR).coerceAtLeast(ERASER_RADIUS_MIN_PT)

/**
 * Effective eraser hit radius in document **pt**.
 *
 * `STANDARD` keeps [eraserRadiusPt] for exact partial cuts. `WHOLE_STROKE` adds a forgiving minimum
 * floor (both document and screen-space) so deleting thin geometric outlines matches the visible tool
 * tip without requiring pixel-exact aiming.
 */
fun effectiveEraserRadiusPt(widthPt: Float, mode: EraserMode, zoom: Double = 1.0): Double {
    val base = eraserRadiusPt(widthPt)
    if (mode != EraserMode.WHOLE_STROKE) return base
    val screenFloor = if (zoom > 0.0) WHOLE_STROKE_MIN_HIT_DP / zoom else WHOLE_STROKE_MIN_HIT_PT
    return maxOf(base, WHOLE_STROKE_MIN_HIT_PT, screenFloor)
}

/**
 * The eraser applied to a whole page: pure, Android-free, and unit-testable ([PageEraserTest]).
 *
 * Hidden layers are left untouched — you can only rub out ink you can actually see, matching the
 * desktop. [Stroke]s and living entities ([Element.isLivingEntity]) erase; standalone text and images
 * are deleted through selection instead.
 */
object PageEraser {

    /**
     * Erase at ([px], [py]) with tip [radius] on [page], skipping any layer index in [hiddenLayers].
     * When [onlyLayer] is non-null the rubber bites on that layer alone — ink on the other layers is
     * left alone, matching the desktop, where the eraser works on the selected layer. Returns the
     * rewritten page, or `null` when nothing was touched (so the caller can skip the document
     * rebuild and the undo snapshot).
     */
    fun erase(
        page: Page,
        px: Double,
        py: Double,
        radius: Double,
        mode: EraserMode,
        hiddenLayers: Set<Int> = emptySet(),
        onlyLayer: Int? = null,
    ): Page? = eraseSegment(page, px, py, px, py, radius, mode, hiddenLayers, onlyLayer)

    /**
     * Erase along the capsule swept from ([x0], [y0]) to ([x1], [y1]) with tip [radius] on [page],
     * skipping any layer index in [hiddenLayers]. When [onlyLayer] is non-null only that layer is
     * edited. Returns the rewritten page, or `null` when nothing was touched.
     */
    fun eraseSegment(
        page: Page,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        radius: Double,
        mode: EraserMode,
        hiddenLayers: Set<Int> = emptySet(),
        onlyLayer: Int? = null,
    ): Page? {
        var changed = false
        val layers = page.layers.mapIndexed { li, layer ->
            if (li in hiddenLayers) return@mapIndexed layer
            if (onlyLayer != null && li != onlyLayer) return@mapIndexed layer
            val rebuilt = eraseLayerSegment(layer, x0, y0, x1, y1, radius, mode) ?: return@mapIndexed layer
            changed = true
            rebuilt
        }
        return if (changed) page.copy(layers = layers) else null
    }

    /** One layer's rewrite for a swept segment, or `null` when the tip missed everything in it. */
    private fun eraseLayerSegment(
        layer: Layer,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        radius: Double,
        mode: EraserMode,
    ): Layer? {
        val elements = layer.elements
        var rebuilt: ArrayList<Element>? = null
        fun ensureRebuilt(idx: Int): ArrayList<Element> =
            rebuilt ?: ArrayList<Element>(elements.size).apply {
                for (i in 0 until idx) add(elements[i])
                rebuilt = this
            }

        for (idx in elements.indices) {
            val el = elements[idx]
            if (el.isLivingEntity) {
                if (mode == EraserMode.WHOLE_STROKE && hitsLivingSegment(el, x0, y0, x1, y1, radius)) {
                    ensureRebuilt(idx)
                } else {
                    rebuilt?.add(el)
                }
                continue
            }
            if (el !is Stroke) { rebuilt?.add(el); continue }
            when (mode) {
                EraserMode.WHOLE_STROKE ->
                    if (StrokeHitTester.hitsSegment(el, x0, y0, x1, y1, radius)) {
                        ensureRebuilt(idx)
                    } else {
                        rebuilt?.add(el)
                    }
                EraserMode.STANDARD -> {
                    val pieces = eraseStrokeStandardSegment(el, x0, y0, x1, y1, radius)
                    if (pieces == null) rebuilt?.add(el) else ensureRebuilt(idx).addAll(pieces)
                }
            }
        }
        return rebuilt?.let { Layer(it, layer.name) }
    }

    /** Steps partial erasing along a drag segment so fast rubs leave no gaps. */
    private fun eraseStrokeStandardSegment(
        stroke: Stroke,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        radius: Double,
    ): List<Stroke>? {
        if (x0 == x1 && y0 == y1) return StrokeEraser.erase(stroke, x1, y1, radius)
        val dist = kotlin.math.hypot(x1 - x0, y1 - y0)
        val stride = maxOf(radius * 0.75, 0.5)
        val steps = (kotlin.math.ceil(dist / stride).toInt()).coerceIn(1, MAX_STANDARD_SWEEP_STEPS)
        var current = listOf(stroke)
        var changed = false
        for (i in 0..steps) {
            val t = i.toDouble() / steps.toDouble()
            val px = x0 + (x1 - x0) * t
            val py = y0 + (y1 - y0) * t
            var next: ArrayList<Stroke>? = null
            for (idx in current.indices) {
                val s = current[idx]
                val pieces = StrokeEraser.erase(s, px, py, radius)
                if (pieces == null) {
                    next?.add(s)
                } else {
                    changed = true
                    if (next == null) {
                        next = ArrayList(current.size + pieces.size)
                        for (k in 0 until idx) next.add(current[k])
                    }
                    next.addAll(pieces)
                }
            }
            if (next != null) {
                current = next
                if (current.isEmpty()) return emptyList()
            }
        }
        return if (changed) current else null
    }

    /** True if a capsule from ([x0], [y0]) to ([x1], [y1]) of [radius] touches any drawn part of [element]. */
    private fun hitsLivingSegment(
        element: Element,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        radius: Double,
    ): Boolean {
        val outer = ElementBounds.of(element)
        val pad = radius + 8.0
        if (maxOf(x0, x1) < outer.left - pad || minOf(x0, x1) > outer.right + pad ||
            maxOf(y0, y1) < outer.top - pad || minOf(y0, y1) > outer.bottom + pad) {
            return false
        }
        val ink = LivingInk.of(element)
        val ignoreLabels = element is ParametricShapeElement
        for (el in ink.elements) {
            when (el) {
                is Stroke -> if (StrokeHitTester.hitsSegment(el, x0, y0, x1, y1, radius)) return true
                is TextElement -> if (!ignoreLabels) {
                    val b = ElementBounds.of(el)
                    if (segmentHitsRect(x0, y0, x1, y1, b.left, b.top, b.right, b.bottom, radius)) return true
                }
                else -> Unit
            }
        }
        if (ink.elements.isEmpty()) {
            val b = ElementBounds.of(element)
            if (b.width > 0 && b.height > 0 &&
                segmentHitsRect(x0, y0, x1, y1, b.left, b.top, b.right, b.bottom, radius)) {
                return true
            }
        }
        return false
    }

    private fun segmentHitsRect(
        x0: Double, y0: Double, x1: Double, y1: Double,
        left: Double, top: Double, right: Double, bottom: Double,
        radius: Double,
    ): Boolean {
        if ((x0 in left..right && y0 in top..bottom) || (x1 in left..right && y1 in top..bottom)) return true
        return StrokeHitTester.segmentSegmentDistance(x0, y0, x1, y1, left, top, right, top) <= radius ||
            StrokeHitTester.segmentSegmentDistance(x0, y0, x1, y1, right, top, right, bottom) <= radius ||
            StrokeHitTester.segmentSegmentDistance(x0, y0, x1, y1, right, bottom, left, bottom) <= radius ||
            StrokeHitTester.segmentSegmentDistance(x0, y0, x1, y1, left, bottom, left, top) <= radius
    }

    private const val MAX_STANDARD_SWEEP_STEPS = 64
}
