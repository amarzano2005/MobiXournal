package com.mobixournal.render

import com.mobixournal.format.XoppColor
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * What a stroke **is** — its colour, its band, its dash pattern and the shape of its variable-width
 * outline — with no canvas attached.
 *
 * One home for both shells: the Android painter (`render/StrokePainter.kt`) and the desktop painter
 * (`desktop/.../PageInk.kt`) call these rules, so a stroke cannot look like a pen on the tablet and a
 * different pen on the PC. Only the raster backend differs (`android.graphics.Canvas` there, Skia
 * through Compose here). Moving this out of the Android class is also what lets the geometry be
 * unit-tested on the JVM without Robolectric.
 *
 * The values are desktop Xournal++'s, not preferences: the highlighter is painted at a fixed
 * [HIGHLIGHTER_RENDER_ALPHA] with multiply (see `docs/rendering.md`), and a pen stroke keeps its
 * per-point width as one filled outline.
 */
object InkGeometry {

    /**
     * The highlighter's on-screen opacity, `/255` of desktop Xournal++'s `OPACITY_HIGHLIGHTER`
     * (`0.47`, `src/core/view/StrokeView.h`) — rounded to `0x78`. The stored colour alpha
     * ([XoppColor.HIGHLIGHTER_ALPHA], `0x7f`) is what the file carries; this is what it looks like,
     * and the highlighter is painted at this fixed value whatever the file says.
     */
    const val HIGHLIGHTER_RENDER_ALPHA: Int = 0x78

    /**
     * Highlighter width as a multiple of the pen's base width — desktop Xournal++'s highlighter is
     * about six times the pen at the same size slot (its pen medium is 1.41 pt, its highlighter
     * medium 8.50 pt). This is only an intermediate: the product is then snapped to one of
     * [HIGHLIGHTER_SIZES_PT], so a highlighter stroke is always one of the tablet's own tip sizes.
     */
    const val HIGHLIGHTER_WIDTH_FACTOR: Float = 6f

    /**
     * Desktop Xournal++'s highlighter tip sizes in points — its **fine / medium / thick** slots, the
     * 1 mm / 3 mm / 7 mm tips (`ToolHandler::initTools` upstream: `highlighter thicknesses =
     * {1, 2.83, 8.50, 19.84, 30}` and these three are the canonical set). A highlighter's width is
     * snapped onto this list rather than left as `penWidth × HIGHLIGHTER_WIDTH_FACTOR`, which keeps a
     * band the thickness the desktop app would draw, whatever the pen slots are set to.
     *
     * It lives here, beside the band's alpha and dash rules, so **both shells** take the same answer:
     * a marker that is a fat band on the tablet and a thin pen on the PC is one rule in two places.
     */
    val HIGHLIGHTER_SIZES_PT: List<Double> = listOf(2.83, 8.50, 19.84)

    /**
     * The highlighter tip size (pt) nearest the pen's [baseWidthPt] scaled by
     * [HIGHLIGHTER_WIDTH_FACTOR] — the pen's S/M/L slot read as a marker's tip.
     */
    fun highlighterWidthFor(baseWidthPt: Float): Double {
        val wanted = baseWidthPt * HIGHLIGHTER_WIDTH_FACTOR
        return HIGHLIGHTER_SIZES_PT.minByOrNull { kotlin.math.abs(it - wanted) } ?: HIGHLIGHTER_SIZES_PT[0]
    }

    /** Migrate a legacy pen-slot highlighter width (< 2 pt) to its canonical marker tip. */
    fun migrateLegacyHighlighterWidth(raw: Float): Float =
        if (raw < com.mobixournal.design.PenPalette.HIGHLIGHTER_WIDTH_MIN) {
            highlighterWidthFor(raw).toFloat()
        } else {
            com.mobixournal.design.PenPalette.clampHighlighterWidth(raw)
        }

    /** True when every point carries the same width, i.e. the stroke has no pressure taper. */
    fun uniformWidth(pts: List<StrokePoint>): Boolean {
        if (pts.isEmpty()) return true
        val w = pts[0].width
        return pts.all { it.width == w }
    }

    /** True when [pts] has at least one point and every vertex lies at the first coordinate. */
    fun isZeroLength(pts: List<StrokePoint>): Boolean {
        if (pts.isEmpty()) return false
        val x0 = pts[0].x
        val y0 = pts[0].y
        return pts.all { it.x == x0 && it.y == y0 }
    }

    /**
     * Expand a stationary 1-point pen/highlighter tap into a 2-point coincident stroke matching
     * desktop Xournal++ round-cap dot storage; all other point lists are returned unchanged.
     */
    fun <T> ensureDotPoints(pts: List<T>, tool: Tool): List<T> =
        if (pts.size == 1 && (tool == Tool.PEN || tool == Tool.HIGHLIGHTER)) listOf(pts[0], pts[0]) else pts

    /** A highlighter is uniform-width; use the mean vertex width so odd inputs still render sanely. */
    fun bandWidth(pts: List<StrokePoint>): Double =
        if (pts.isEmpty()) 0.0 else pts.sumOf { it.width } / pts.size

    /**
     * Highlighter always paints at [HIGHLIGHTER_RENDER_ALPHA], keeping its RGB — as desktop does,
     * which ignores the stored alpha when rendering the highlighter.
     */
    fun renderColor(tool: Tool, color: Int): Int =
        if (tool == Tool.HIGHLIGHTER) color.withAlpha(HIGHLIGHTER_RENDER_ALPHA) else color

    /**
     * The on/off dash pattern for [style] in pt, scaled by the stroke [widthPt] so a thick dashed
     * line has proportionally longer dashes. Dots are a near-zero “on” run rendered as a blob by the
     * round cap. Null for [LineStyle.PLAIN].
     */
    fun dashIntervalsPt(style: LineStyle, widthPt: Double): FloatArray? {
        val u = maxOf(widthPt, 0.5).toFloat()
        return when (style) {
            LineStyle.PLAIN -> null
            LineStyle.DASHED -> floatArrayOf(4f * u, 3f * u)
            LineStyle.DASH_DOT -> floatArrayOf(4f * u, 3f * u, 0.01f * u, 3f * u)
            LineStyle.DOTTED -> floatArrayOf(0.01f * u, 2.5f * u)
        }
    }

    /** The render mode a stroke uses — the same decision tree in screen, PDF and desktop painters. */
    fun renderMode(tool: Tool, lineStyle: LineStyle): RenderMode = when {
        lineStyle != LineStyle.PLAIN -> RenderMode.Styled
        tool == Tool.HIGHLIGHTER -> RenderMode.Band
        else -> RenderMode.Pressure
    }

    /** How a stroke is painted, once its tool and line style are known. */
    enum class RenderMode { Styled, Band, Pressure }

    /**
     * The outline of a stroke whose width varies per point, in **screen px**, as a flat
     * `[x0, y0, x1, y1, …]` closed polygon: the offset boundary on each side of the points, joined by
     * a round cap at each end. A single fill of this paints a round-capped, round-joined
     * variable-width line — the same shape desktop Xournal++ fills for a pressure stroke (a
     * `StrokeContour`) — and, unlike a per-segment stroke, it costs one path per stroke however many
     * points the stroke has.
     *
     * Each point's direction is the central difference through its neighbours, so the two boundaries
     * don't pinch at a vertex; a degenerate segment (a repeated point) reuses the previous direction
     * rather than dividing by zero. Half-widths are floored to a hairline so a zero-width sample
     * cannot collapse the outline. Returns an empty array for fewer than two points.
     */
    fun taperOutline(
        pts: List<StrokePoint>, scale: Float, offsetX: Float, offsetY: Float,
    ): FloatArray {
        val n = pts.size
        if (n < 2) return FloatArray(0)
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        val half = FloatArray(n)
        for (i in 0 until n) {
            xs[i] = offsetX + (pts[i].x * scale).toFloat()
            ys[i] = offsetY + (pts[i].y * scale).toFloat()
            half[i] = ((pts[i].width * scale) / 2.0).toFloat().coerceAtLeast(0.25f)
        }
        val tx = FloatArray(n)
        val ty = FloatArray(n)
        for (i in 0 until n) {
            val a = if (i == 0) 0 else i - 1
            val b = if (i == n - 1) n - 1 else i + 1
            var dx = xs[b] - xs[a]
            var dy = ys[b] - ys[a]
            if (dx == 0f && dy == 0f && i > 0) {
                dx = xs[i] - xs[i - 1]
                dy = ys[i] - ys[i - 1]
            }
            val len = hypot(dx, dy)
            when {
                len > 0f -> { tx[i] = dx / len; ty[i] = dy / len }
                i > 0 -> { tx[i] = tx[i - 1]; ty[i] = ty[i - 1] }
                else -> { tx[i] = 1f; ty[i] = 0f }
            }
        }
        // Exactly 2·n boundary points plus 8 per round cap, two floats each — no boxing, no resize.
        val out = FloatArray(4 * n + 32)
        var k = 0
        // Left boundary (normal = (-ty, tx)), start → end.
        for (i in 0 until n) {
            out[k++] = xs[i] - ty[i] * half[i]
            out[k++] = ys[i] + tx[i] * half[i]
        }
        // Leading round cap: left → forward tip → right.
        val piHalf = PI.toFloat() / 2f
        k = addCap(out, k, xs[n - 1], ys[n - 1], tx[n - 1], ty[n - 1], half[n - 1], piHalf, -piHalf)
        // Right boundary, end → start.
        for (i in n - 1 downTo 0) {
            out[k++] = xs[i] + ty[i] * half[i]
            out[k++] = ys[i] - tx[i] * half[i]
        }
        // Trailing round cap: right → backward tip → left.
        addCap(out, k, xs[0], ys[0], tx[0], ty[0], half[0], -piHalf, -3f * piHalf)
        return out
    }

    /**
     * Write a round cap around (cx, cy) into [out] at offset [k0]: points at
     * `p + r·(cos φ·tangent + sin φ·normal)` for φ from [startAngle] to [endAngle], skipping the
     * first angle so it continues the boundary already written. The tangent and normal are unit
     * vectors, so this traces a semicircle whose ends meet the two offset boundaries. Returns the
     * next write offset.
     */
    internal fun addCap(
        out: FloatArray, k0: Int, cx: Float, cy: Float, dx: Float, dy: Float, r: Float,
        startAngle: Float, endAngle: Float,
    ): Int {
        val nx = -dy
        val ny = dx
        val steps = 8
        var k = k0
        for (s in 1..steps) {
            val phi = startAngle + (endAngle - startAngle) * s / steps
            val c = cos(phi)
            val sn = sin(phi)
            out[k++] = cx + r * (c * dx + sn * nx)
            out[k++] = cy + r * (c * dy + sn * ny)
        }
        return k
    }

    /**
     * Variable-width stroke geometry in **screen px**, decomposed into non-self-intersecting
     * convex primitives with identical winding (CCW in `+y`-down screen space):
     *  - [discs]: flat `[cx, cy, r, ...]` for every vertex circle (3 floats per disc).
     *  - [quads]: flat `[x0, y0, x1, y1, x2, y2, x3, y3, ...]` for every bitangent trapezoid
     *    connecting consecutive vertex circles where `d > |r1 - r0|` (8 floats per quad).
     *
     * Because every disc and every quad is convex and wound in the same direction, `FillType.WINDING`
     * sums overlapping regions (`>= 1`) instead of cancelling self-intersections to `0` — tight
     * curves, sharp turns, and high `pressureMultiplier` values can never open hollow gaps.
     */
    class TaperShapes(val discs: FloatArray, val quads: FloatArray) {
        companion object {
            val EMPTY = TaperShapes(FloatArray(0), FloatArray(0))
        }
    }

    /**
     * Build convex discs and bitangent quads for a variable-width stroke in **screen px**.
     * Returns [TaperShapes.EMPTY] for fewer than two points.
     */
    fun taperShapes(
        pts: List<StrokePoint>, scale: Float, offsetX: Float, offsetY: Float,
    ): TaperShapes {
        val n = pts.size
        if (n < 2) return TaperShapes.EMPTY
        val discs = FloatArray(n * 3)
        for (i in 0 until n) {
            val k = i * 3
            discs[k] = offsetX + (pts[i].x * scale).toFloat()
            discs[k + 1] = offsetY + (pts[i].y * scale).toFloat()
            discs[k + 2] = ((pts[i].width * scale) / 2.0).toFloat().coerceAtLeast(0.25f)
        }
        val quads = FloatArray((n - 1) * 8)
        var qk = 0
        for (i in 0 until n - 1) {
            val k0 = i * 3
            val k1 = (i + 1) * 3
            qk = writeBitangentQuad(
                quads, qk,
                discs[k0], discs[k0 + 1], discs[k0 + 2],
                discs[k1], discs[k1 + 1], discs[k1 + 2],
            )
        }
        return TaperShapes(discs, if (qk == quads.size) quads else quads.copyOf(qk))
    }

    /**
     * Write the 4-vertex external bitangent trapezoid between `(x0, y0, r0)` and `(x1, y1, r1)`
     * into [out] at [k0] in CCW screen-space order (`+y` down), returning the next write offset.
     * Writes nothing when one circle is contained inside the other (`d <= |r1 - r0|`).
     */
    internal fun writeBitangentQuad(
        out: FloatArray, k0: Int,
        x0: Float, y0: Float, r0: Float,
        x1: Float, y1: Float, r1: Float,
    ): Int {
        val dx = x1 - x0
        val dy = y1 - y0
        val d = hypot(dx, dy)
        if (d <= kotlin.math.abs(r1 - r0)) return k0
        val ux = dx / d
        val uy = dy / d
        val nx = -uy
        val ny = ux
        val sinA = (r0 - r1) / d
        val cosA = kotlin.math.sqrt((1f - sinA * sinA).coerceAtLeast(0f))
        val lx = ux * sinA + nx * cosA
        val ly = uy * sinA + ny * cosA
        val rx = ux * sinA - nx * cosA
        val ry = uy * sinA - ny * cosA
        var k = k0
        out[k++] = x0 + r0 * lx
        out[k++] = y0 + r0 * ly
        out[k++] = x1 + r1 * lx
        out[k++] = y1 + r1 * ly
        out[k++] = x1 + r1 * rx
        out[k++] = y1 + r1 * ry
        out[k++] = x0 + r0 * rx
        out[k++] = y0 + r0 * ry
        return k
    }

    /**
     * Build non-self-intersecting CCW convex primitives (join/cap discs and segment quads) for a
     * uniform-width highlighter band in **screen px**, matching `writeBitangentQuad` winding so
     * `FillType.WINDING` fills the whole band once with zero double-multiply seams.
     *
     * Supports `"round"` (discs at all vertices), `"butt"` (interior join discs only, flush ends),
     * and `"square"` (endpoints extended by half-width along end tangents, interior join discs only).
     */
    fun bandShapes(
        pts: List<StrokePoint>,
        widthPt: Double,
        scale: Float,
        capStyle: String = "round",
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ): TaperShapes {
        if (pts.size < 2) return TaperShapes.EMPTY
        val r = ((widthPt * scale) / 2.0).toFloat().coerceAtLeast(0.25f)
        val vx = FloatArray(pts.size)
        val vy = FloatArray(pts.size)
        var m = 0
        for (p in pts) {
            val px = offsetX + (p.x * scale).toFloat()
            val py = offsetY + (p.y * scale).toFloat()
            if (m == 0 || hypot(px - vx[m - 1], py - vy[m - 1]) > 1e-4f) {
                vx[m] = px
                vy[m] = py
                m++
            }
        }
        if (m < 2) {
            return when (capStyle) {
                "butt" -> TaperShapes.EMPTY
                "square" -> {
                    val x = vx[0]
                    val y = vy[0]
                    TaperShapes(
                        FloatArray(0),
                        floatArrayOf(x - r, y + r, x + r, y + r, x + r, y - r, x - r, y - r),
                    )
                }
                else -> TaperShapes(floatArrayOf(vx[0], vy[0], r), FloatArray(0))
            }
        }
        if (capStyle == "square") {
            val sdx = vx[1] - vx[0]
            val sdy = vy[1] - vy[0]
            val sd = hypot(sdx, sdy)
            if (sd > 0f) {
                vx[0] -= (sdx / sd) * r
                vy[0] -= (sdy / sd) * r
            }
            val edx = vx[m - 1] - vx[m - 2]
            val edy = vy[m - 1] - vy[m - 2]
            val ed = hypot(edx, edy)
            if (ed > 0f) {
                vx[m - 1] += (edx / ed) * r
                vy[m - 1] += (edy / ed) * r
            }
        }
        val flushEnds = capStyle == "butt" || capStyle == "square"
        val discStart = if (flushEnds) 1 else 0
        val discEnd = if (flushEnds) m - 1 else m
        val discCount = (discEnd - discStart).coerceAtLeast(0)
        val discs = FloatArray(discCount * 3)
        var dk = 0
        for (i in discStart until discEnd) {
            discs[dk++] = vx[i]
            discs[dk++] = vy[i]
            discs[dk++] = r
        }
        val quads = FloatArray((m - 1) * 8)
        var qk = 0
        for (i in 0 until m - 1) {
            val dx = vx[i + 1] - vx[i]
            val dy = vy[i + 1] - vy[i]
            val d = hypot(dx, dy)
            if (d <= 0f) continue
            val nx = (-dy / d) * r
            val ny = (dx / d) * r
            quads[qk++] = vx[i] + nx
            quads[qk++] = vy[i] + ny
            quads[qk++] = vx[i + 1] + nx
            quads[qk++] = vy[i + 1] + ny
            quads[qk++] = vx[i + 1] - nx
            quads[qk++] = vy[i + 1] - ny
            quads[qk++] = vx[i] - nx
            quads[qk++] = vy[i] - ny
        }
        return TaperShapes(discs, if (qk == quads.size) quads else quads.copyOf(qk))
    }
}
