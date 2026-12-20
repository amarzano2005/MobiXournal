package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * A stable address for one element on a page: its layer index and its index within that layer.
 * The selection tool addresses elements by position (not identity) because a move rewrites the
 * element objects but never reorders them, so these indices stay valid across a drag.
 */
data class ElementRef(val layerIndex: Int, val elementIndex: Int)

/** A point in page-local pt space — the vertices of a lasso polygon. */
data class Vec2(val x: Double, val y: Double)

/**
 * How far a **lasso** was traced, in view px: the diagonal of the path's own bounds, not the distance
 * from its first point to its last.
 *
 * The two differ exactly where it matters. A lasso is normally closed back onto — or right beside —
 * its own start, which leaves the start-to-end gap at zero; read that as the drag distance and a real
 * lasso looks like a tap, so it selects the topmost element under the pen (or nothing at all) instead
 * of what it enclosed. The extent of the traced path is what says "this was a drag".
 */
fun lassoExtentPx(poly: List<Vec2>, scale: Float): Float {
    if (poly.isEmpty()) return 0f
    var minX = poly[0].x
    var maxX = minX
    var minY = poly[0].y
    var maxY = minY
    for (p in poly) {
        if (p.x < minX) minX = p.x
        if (p.x > maxX) maxX = p.x
        if (p.y < minY) minY = p.y
        if (p.y > maxY) maxY = p.y
    }
    return hypot(((maxX - minX) * scale).toFloat(), ((maxY - minY) * scale).toFloat())
}

/**
 * Pure queries that turn a page + a gesture into a set of [ElementRef]s: rectangle-select
 * containment and single-tap topmost pick, plus the combined bounds of a selection. Free of
 * Android types so it's unit-testable on the JVM; [DrawingSurfaceView] converts touches to
 * page-local pt and calls in here.
 */
object SelectionTester {

    /** Extra pt margin around an element's bounds when tap-testing — owned by [ElementBounds]. */
    private const val TAP_PAD = ElementBounds.TAP_PAD

    /**
     * Every element on [page] whose bounds lie wholly inside [rect] (desktop rectangle-select).
     *
     * The region is grown by [TAP_PAD] first, for the same reason [pickTopmost] pads: a hairline
     * stroke or an empty text box has a box of (near) zero extent, and a user who drags the
     * rectangle right along it has clearly enclosed it even if it lands a fraction outside.
     *
     * [onlyLayer] restricts the sweep to one layer — see [layerRange].
     */
    fun inRect(page: Page, rect: Bounds, onlyLayer: Int? = null): Set<ElementRef> {
        val padded = rect.expand(TAP_PAD)
        val hits = LinkedHashSet<ElementRef>()
        for (li in layerRange(page, onlyLayer)) {
            page.layers[li].elements.forEachIndexed { ei, el ->
                if (ElementBounds.isHitTestable(el) && laidInside(el, padded)) {
                    hits += ElementRef(li, ei)
                }
            }
        }
        return hits
    }

    /**
     * True when everything [el] draws lies inside [box] — the containment rule a marquee and a lasso share.
     *
     * A **stroke** is judged by its own vertices, not by its bounding box, for the reason the lasso's rule
     * gives: a box is the smallest rectangle that *could* hold the ink, so a curved or thick stroke's box is
     * bigger than the stroke — a line drawn through a 30 pt marker's box has 15 pt of empty margin round it
     * that the caller never drew. Judging by the box therefore missed ink the user had traced around.
     */
    private fun laidInside(el: Element, box: Bounds): Boolean = when (el) {
        is Stroke -> el.points.all { box.contains(it.x, it.y) }
        else -> ElementBounds.of(el).containedBy(box)
    }

    /**
     * The layer indices a containment query sweeps: just [onlyLayer] when it names a real layer,
     * every layer otherwise.
     *
     * Desktop Xournal++ selects within the current layer only, so the marquee never grabs ink the
     * user cannot currently edit; this app matches that. A null or out-of-range [onlyLayer] (no layer
     * chosen yet) falls back to the whole page rather than selecting nothing.
     */
    private fun layerRange(page: Page, onlyLayer: Int?): IntRange =
        if (onlyLayer != null && onlyLayer in page.layers.indices) onlyLayer..onlyLayer
        else page.layers.indices

    /**
     * Every element on [page] that lies wholly inside the lasso [polygon] (page-local pt) — the
     * free-form analogue of [inRect]. A stroke is tested against its own points rather than its
     * bounding box: a diagonal or curved stroke drawn inside the lasso has box corners *outside*
     * it, so the box rule would silently drop exactly the strokes the user traced around. Parametric
     * figures and splines follow their outlines. Elements
     * that really are rectangles (images, TeX, text) still use their four box corners. A degenerate
     * polygon (< 3 points) selects nothing.
     *
     * Containment is tolerant by [TAP_PAD]: a point counts as inside when it is strictly inside the
     * polygon *or* within [TAP_PAD] pt of one of its edges. This matches the padding [pickTopmost]
     * and [inRect] apply, so a thin stroke traced closely by the lasso isn't dropped for landing a
     * hair outside the traced line.
     *
     * [onlyLayer] restricts the sweep to one layer — see [layerRange].
     */
    fun inPolygon(page: Page, polygon: List<Vec2>, onlyLayer: Int? = null): Set<ElementRef> {
        if (polygon.size < 3) return emptySet()
        val polyBounds = polygonBounds(polygon).expand(TAP_PAD)
        val hits = LinkedHashSet<ElementRef>()
        for (li in layerRange(page, onlyLayer)) {
            page.layers[li].elements.forEachIndexed { ei, el ->
                if (enclosedBy(polygon, polyBounds, el)) hits += ElementRef(li, ei)
            }
        }
        return hits
    }

    private fun polygonBounds(poly: List<Vec2>): Bounds {
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (p in poly) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return Bounds(minX, minY, maxX, maxY)
    }

    /** True when every part of [el] we can test lies inside [poly]. */
    private fun enclosedBy(poly: List<Vec2>, polyBounds: Bounds, el: Element): Boolean = when {
        // No trustworthy geometry (unmodelled element, empty stroke) — never enclosed.
        !ElementBounds.isHitTestable(el) -> false
        el is ParametricShapeElement -> {
            val outline = if (ParametricShapes.isConic(el)) ParametricShapes.conicOutlinePoints(el) else el.vertices
            enclosesOutline(poly, polyBounds, outline.map { Vec2(it.x, it.y) }, closed = true)
        }
        el is SplineElement -> {
            SplineInk.samplePoints(el.nodes, el.closed)?.let { outline ->
                enclosesOutline(poly, polyBounds, outline.map { Vec2(it.x, it.y) }, closed = el.closed)
            } == true
        }
        el is Stroke -> el.points.all { contains(poly, polyBounds, it.x, it.y) }
        else -> {
            val b = ElementBounds.of(el)
            contains(poly, polyBounds, b.left, b.top) && contains(poly, polyBounds, b.right, b.top) &&
                contains(poly, polyBounds, b.right, b.bottom) && contains(poly, polyBounds, b.left, b.bottom)
        }
    }

    /** Sample the edges as well as the vertices so a concave loop cannot cut across a long side. */
    private fun enclosesOutline(poly: List<Vec2>, polyBounds: Bounds, outline: List<Vec2>, closed: Boolean): Boolean {
        if (outline.size < 2) return false
        if (!outline.all { contains(poly, polyBounds, it.x, it.y) }) return false
        val edgeCount = if (closed) outline.size else outline.lastIndex
        return (0 until edgeCount).all { i ->
            val start = outline[i]
            val end = outline[(i + 1) % outline.size]
            val dx = end.x - start.x
            val dy = end.y - start.y
            val steps = ceil(hypot(dx, dy) / TAP_PAD).toInt().coerceIn(1, 4096)
            (1 until steps).all { step ->
                val t = step.toDouble() / steps
                contains(poly, polyBounds, start.x + t * dx, start.y + t * dy)
            }
        }
    }

    /**
     * True when (x, y) is inside [poly] or within [TAP_PAD] of its boundary — the tolerant
     * containment rule shared by every lasso test.
     */
    private fun contains(poly: List<Vec2>, polyBounds: Bounds, x: Double, y: Double): Boolean =
        polyBounds.contains(x, y) && ElementHitTester.containsInPolygon(poly, x, y, TAP_PAD)

    /**
     * The topmost (last-drawn) element the point ([x], [y]) lands **on**, or null.
     *
     * Delegates geometry hit-testing to [ElementHitTester]: closed figures hit from their boundary
     * through their true interior area, while open strokes hit along their stroke segments.
     */
    fun pickTopmost(page: Page, x: Double, y: Double, padPt: Double = TAP_PAD, onlyLayer: Int? = null): ElementRef? =
        pickTopmost(page, x, y, padPt, onlyLayer) { true }

    /**
     * [pickTopmost] restricted to the elements [matches] accepts — what a top-bar element tool asks
     * before it places anything: the object of its own family under the point is selected, and only
     * paper that holds none of them takes a new one (`render/PlacementPick.kt` on the tablet).
     *
     * Prefers the closest hit to ([x], [y]) and breaks ties by **topmost** (last-drawn) element, so a
     * direct click on a stroke beats a nearby stroke drawn later, while overlapping ink still picks the
     * topmost one. [onlyLayer] restricts the sweep to one layer, matching the marquee rule.
     */
    fun pickTopmost(
        page: Page,
        x: Double,
        y: Double,
        padPt: Double = TAP_PAD,
        onlyLayer: Int? = null,
        matches: (Element) -> Boolean,
    ): ElementRef? {
        var bestRef: ElementRef? = null
        var bestDist = Double.POSITIVE_INFINITY
        for (li in layerRange(page, onlyLayer).reversed()) {
            val elements = page.layers[li].elements
            for (ei in elements.indices.reversed()) {
                val el = elements[ei]
                if (!matches(el)) continue
                val d = ElementHitTester.hitDistance(el, x, y, padPt) ?: continue
                if (!ElementHitTester.isLinearElement(el)) {
                    // A filled box (photo, table, text, ...) always reports 0.0 inside its bounds; never let
                    // it steal the tap from linear ink already hit within padPt above it.
                    return bestRef ?: ElementRef(li, ei)
                }
                if (d < bestDist) {
                    bestDist = d
                    bestRef = ElementRef(li, ei)
                    if (d == 0.0) return bestRef
                }
            }
        }
        return bestRef
    }

    /** The union of the bounds of every element in [refs] on [page], or null if the set is empty. */
    fun boundsOf(page: Page, refs: Set<ElementRef>): Bounds? {
        var acc: Bounds? = null
        for (ref in refs) {
            val el = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) ?: continue
            val b = ElementBounds.of(el)
            acc = acc?.union(b) ?: b
        }
        return acc
    }
}
