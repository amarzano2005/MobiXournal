package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.hypot
import kotlin.math.PI

/** Append/revise a numeric tail, then assemble ONE closed contour with the existing winding and caps. */
class IncrementalTaper {
    private var xs = FloatArray(0); private var ys = FloatArray(0); private var half = FloatArray(0)
    private var tx = FloatArray(0); private var ty = FloatArray(0)
    val retainedPoints: Int get() = xs.size
    private var count = 0
    private var projection: List<Float> = emptyList()
    var processedPoints: Long = 0
        private set

    fun outline(points: List<StrokePoint>, scale: Float, offsetX: Float, offsetY: Float,
        stablePrefix: Int): FloatArray {
        val n = points.size
        var from = stablePrefix.coerceIn(0, minOf(count, n))
        val nextProjection = listOf(scale, offsetX, offsetY)
        if (projection != nextProjection || n < count) from = 0
        projection = nextProjection
        if (n > xs.size) {
            val capacity = maxOf(n, maxOf(32, xs.size * 2))
            xs = xs.copyOf(capacity); ys = ys.copyOf(capacity); half = half.copyOf(capacity)
            tx = tx.copyOf(capacity); ty = ty.copyOf(capacity)
        }
        for (i in from until n) {
            xs[i] = offsetX + (points[i].x * scale).toFloat()
            ys[i] = offsetY + (points[i].y * scale).toFloat()
            half[i] = ((points[i].width * scale) / 2.0).toFloat().coerceAtLeast(0.25f)
        }
        for (i in maxOf(0, from - 1) until n) {
            val a = maxOf(0, i - 1); val b = minOf(n - 1, i + 1)
            var dx = xs[b] - xs[a]; var dy = ys[b] - ys[a]
            if (dx == 0f && dy == 0f && i > 0) { dx = xs[i] - xs[i - 1]; dy = ys[i] - ys[i - 1] }
            val length = hypot(dx, dy)
            when {
                length > 0f -> { tx[i] = dx / length; ty[i] = dy / length }
                i > 0 -> { tx[i] = tx[i - 1]; ty[i] = ty[i - 1] }
                else -> { tx[i] = 1f; ty[i] = 0f }
            }
            processedPoints++
        }
        count = n
        if (n < 2) return FloatArray(0)
        val out = FloatArray(4 * n + 32)
        var k = 0
        for (i in 0 until n) { out[k++] = xs[i] - ty[i] * half[i]; out[k++] = ys[i] + tx[i] * half[i] }
        val piHalf = PI.toFloat() / 2f
        k = InkGeometry.addCap(out, k, xs[n - 1], ys[n - 1], tx[n - 1], ty[n - 1], half[n - 1], piHalf, -piHalf)
        for (i in n - 1 downTo 0) { out[k++] = xs[i] + ty[i] * half[i]; out[k++] = ys[i] - tx[i] * half[i] }
        InkGeometry.addCap(out, k, xs[0], ys[0], tx[0], ty[0], half[0], -piHalf, -3f * piHalf)
        return out
    }

    private var quadValid = BooleanArray(0)
    private var quadBuf = FloatArray(0)
    private var shapesCount = 0
    private var shapesProjection: List<Float> = emptyList()

    /**
     * Incrementally compute [InkGeometry.TaperShapes] for [points], reusing previously projected
     * vertex discs and segment bitangent quads for `0 until stablePrefix`.
     */
    fun shapes(
        points: List<StrokePoint>, scale: Float, offsetX: Float, offsetY: Float,
        stablePrefix: Int,
    ): InkGeometry.TaperShapes {
        val n = points.size
        var from = stablePrefix.coerceIn(0, minOf(shapesCount, n))
        val nextProjection = listOf(scale, offsetX, offsetY)
        if (shapesProjection != nextProjection || n < shapesCount) from = 0
        shapesProjection = nextProjection
        if (n > xs.size) {
            val capacity = maxOf(n, maxOf(32, xs.size * 2))
            xs = xs.copyOf(capacity); ys = ys.copyOf(capacity); half = half.copyOf(capacity)
            tx = tx.copyOf(capacity); ty = ty.copyOf(capacity)
        }
        if (n > quadValid.size) {
            val qCap = maxOf(n, maxOf(32, quadValid.size * 2))
            quadValid = quadValid.copyOf(qCap)
            quadBuf = quadBuf.copyOf(qCap * 8)
        }
        for (i in from until n) {
            xs[i] = offsetX + (points[i].x * scale).toFloat()
            ys[i] = offsetY + (points[i].y * scale).toFloat()
            half[i] = ((points[i].width * scale) / 2.0).toFloat().coerceAtLeast(0.25f)
            processedPoints++
        }
        val segFrom = maxOf(0, from - 1)
        for (i in segFrom until maxOf(0, n - 1)) {
            val nextK = InkGeometry.writeBitangentQuad(
                quadBuf, i * 8,
                xs[i], ys[i], half[i],
                xs[i + 1], ys[i + 1], half[i + 1],
            )
            quadValid[i] = nextK > i * 8
        }
        shapesCount = n
        if (n < 2) return InkGeometry.TaperShapes.EMPTY
        val discs = FloatArray(n * 3)
        for (i in 0 until n) {
            val k = i * 3
            discs[k] = xs[i]
            discs[k + 1] = ys[i]
            discs[k + 2] = half[i]
        }
        var validCount = 0
        for (i in 0 until n - 1) if (quadValid[i]) validCount++
        val quads = FloatArray(validCount * 8)
        var qk = 0
        for (i in 0 until n - 1) {
            if (quadValid[i]) {
                System.arraycopy(quadBuf, i * 8, quads, qk, 8)
                qk += 8
            }
        }
        return InkGeometry.TaperShapes(discs, quads)
    }
}
