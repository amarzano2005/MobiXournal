package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Unbiased algebraic conic fits used by [ArcRecognizer] and [EllipseRecognizer].
 *
 * - [fitCircleTaubin] implements Taubin's Newton-based circle fit, avoiding Kåsa's inward radius
 *   bias on short or noisy circular arcs (100°–150°).
 * - [fitEllipseDirect] implements the Halíř–Flusser numerically stable direct least-squares
 *   ellipse fit, returning exact semi-axes and tilt even with closure gaps or uneven sampling.
 */
internal object ConicFit {

    data class CircleFit(val cx: Double, val cy: Double, val radius: Double)

    data class EllipseFit(
        val cx: Double,
        val cy: Double,
        val a: Double,
        val b: Double,
        val theta: Double,
    )

    private const val TAUBIN_MAX_ITERS = 20
    private const val EPS = 1e-12

    fun fitCircleTaubin(points: List<StrokePoint>): CircleFit? {
        if (points.size < 3) return null
        val n = points.size.toDouble()
        val mx = points.sumOf { it.x } / n
        val my = points.sumOf { it.y } / n

        var mxx = 0.0
        var myy = 0.0
        var mxy = 0.0
        var mxz = 0.0
        var myz = 0.0
        var mzz = 0.0
        for (p in points) {
            val u = p.x - mx
            val v = p.y - my
            val z = u * u + v * v
            mxx += u * u
            myy += v * v
            mxy += u * v
            mxz += u * z
            myz += v * z
            mzz += z * z
        }
        mxx /= n
        myy /= n
        mxy /= n
        mxz /= n
        myz /= n
        mzz /= n

        val mz = mxx + myy
        val covXY = mxx * myy - mxy * mxy
        val varZ = mzz - mz * mz
        val a3 = 4.0 * mz
        val a2 = -3.0 * mz * mz - mzz
        val a1 = varZ * mz + 4.0 * covXY * mz - mxz * mxz - myz * myz
        val a0 = mxz * (mxz * myy - myz * mxy) + myz * (myz * mxx - mxz * mxy) - varZ * covXY
        val a22 = a2 + a2
        val a33 = a3 + a3 + a3

        var x = 0.0
        var y = a0
        for (iter in 0 until TAUBIN_MAX_ITERS) {
            val dy = a1 + x * (a22 + a33 * x)
            if (abs(dy) < EPS) break
            val xNew = x - y / dy
            if (xNew == x || !xNew.isFinite()) break
            val yNew = a0 + xNew * (a1 + xNew * (a2 + xNew * a3))
            if (abs(yNew) >= abs(y)) break
            x = xNew
            y = yNew
        }

        val det = x * x - x * mz + covXY
        if (abs(det) < EPS) return null
        val uc = (mxz * (myy - x) - myz * mxy) / det / 2.0
        val vc = (myz * (mxx - x) - mxz * mxy) / det / 2.0
        val radiusSq = uc * uc + vc * vc + mz
        if (radiusSq <= 0.0 || !radiusSq.isFinite()) return null
        val cx = mx + uc
        val cy = my + vc
        val radius = sqrt(radiusSq)
        if (!cx.isFinite() || !cy.isFinite() || !radius.isFinite() || radius <= 0.0) return null
        return CircleFit(cx, cy, radius)
    }

    fun fitEllipseDirect(points: List<StrokePoint>): EllipseFit? {
        if (points.size < 6) return null
        val n = points.size.toDouble()
        val mx = points.sumOf { it.x } / n
        val my = points.sumOf { it.y } / n
        var varX = 0.0
        var varY = 0.0
        for (p in points) {
            val dx = p.x - mx
            val dy = p.y - my
            varX += dx * dx
            varY += dy * dy
        }
        val scale = max(sqrt(varX / n), sqrt(varY / n))
        if (scale < 1e-9 || !scale.isFinite()) return null

        val s1 = Array(3) { DoubleArray(3) }
        val s2 = Array(3) { DoubleArray(3) }
        val s3 = Array(3) { DoubleArray(3) }
        for (p in points) {
            val x = (p.x - mx) / scale
            val y = (p.y - my) / scale
            val d1 = doubleArrayOf(x * x, x * y, y * y)
            val d2 = doubleArrayOf(x, y, 1.0)
            for (r in 0..2) {
                for (c in 0..2) {
                    s1[r][c] += d1[r] * d1[c]
                    s2[r][c] += d1[r] * d2[c]
                    s3[r][c] += d2[r] * d2[c]
                }
            }
        }

        val s3Inv = invert3x3(s3) ?: return null
        val s2T = transpose3x3(s2)
        val t = mul3x3(s3Inv, s2T)
        for (r in 0..2) for (c in 0..2) t[r][c] = -t[r][c]
        val m0 = add3x3(s1, mul3x3(s2, t))
        // C1^-1 = [[0, 0, 0.5], [0, -1, 0], [0.5, 0, 0]]
        val m = arrayOf(
            doubleArrayOf(0.5 * m0[2][0], 0.5 * m0[2][1], 0.5 * m0[2][2]),
            doubleArrayOf(-m0[1][0], -m0[1][1], -m0[1][2]),
            doubleArrayOf(0.5 * m0[0][0], 0.5 * m0[0][1], 0.5 * m0[0][2]),
        )

        val eigenValues = realEigenvalues3x3(m)
        var chosen: DoubleArray? = null
        var bestCond = 0.0
        for (lambda in eigenValues) {
            val v = nullspaceVector(m, lambda) ?: continue
            val cond = 4.0 * v[0] * v[2] - v[1] * v[1]
            if (cond > EPS && cond > bestCond) {
                bestCond = cond
                chosen = v
            }
        }
        val a1 = chosen ?: return null
        val a2 = DoubleArray(3) { r -> t[r][0] * a1[0] + t[r][1] * a1[1] + t[r][2] * a1[2] }
        return conicToEllipse(a1[0], a1[1], a1[2], a2[0], a2[1], a2[2], mx, my, scale)
    }

    private fun conicToEllipse(
        a: Double,
        b: Double,
        c: Double,
        d: Double,
        e: Double,
        f: Double,
        mx: Double,
        my: Double,
        scale: Double,
    ): EllipseFit? {
        val disc = b * b - 4.0 * a * c
        if (disc >= -EPS || !disc.isFinite()) return null
        val ux = (2.0 * c * d - b * e) / disc
        val uy = (2.0 * a * e - b * d) / disc
        val fCentered = a * ux * ux + b * ux * uy + c * uy * uy + d * ux + e * uy + f
        if (abs(fCentered) < EPS || !fCentered.isFinite()) return null

        val term = hypot(a - c, b)
        val lambda1 = 0.5 * (a + c + term)
        val lambda2 = 0.5 * (a + c - term)
        val r1Sq = -fCentered / lambda1
        val r2Sq = -fCentered / lambda2
        if (r1Sq <= 0.0 || r2Sq <= 0.0 || !r1Sq.isFinite() || !r2Sq.isFinite()) return null

        var semiA = sqrt(r1Sq) * scale
        var semiB = sqrt(r2Sq) * scale
        var theta = if (abs(b) <= EPS && abs(a - c) <= EPS) 0.0 else 0.5 * atan2(b, a - c)
        if (semiB > semiA) {
            val tmp = semiA
            semiA = semiB
            semiB = tmp
            theta += PI / 2.0
        }
        val cx = mx + ux * scale
        val cy = my + uy * scale
        if (!cx.isFinite() || !cy.isFinite() || !semiA.isFinite() || !semiB.isFinite() || !theta.isFinite()) {
            return null
        }
        if (semiB <= 0.0 || semiA <= 0.0) return null
        return EllipseFit(cx, cy, semiA, semiB, theta)
    }

    private fun realEigenvalues3x3(m: Array<DoubleArray>): List<Double> {
        val tr = m[0][0] + m[1][1] + m[2][2]
        val c1 = (m[0][0] * m[1][1] - m[0][1] * m[1][0]) +
            (m[0][0] * m[2][2] - m[0][2] * m[2][0]) +
            (m[1][1] * m[2][2] - m[1][2] * m[2][1])
        val det = det3x3(m)

        // Depress cubic: t^3 + p*t + q = 0 where lambda = t + tr/3.
        val p = c1 - tr * tr / 3.0
        val q = -2.0 * tr * tr * tr / 27.0 + tr * c1 / 3.0 - det
        val halfQ = q / 2.0
        val thirdP = p / 3.0
        val delta = halfQ * halfQ + thirdP * thirdP * thirdP
        val shift = tr / 3.0

        return if (delta > 1e-18) {
            val sqrtD = sqrt(delta)
            listOf(cbrt(-halfQ + sqrtD) + cbrt(-halfQ - sqrtD) + shift)
        } else if (abs(thirdP) < 1e-18) {
            listOf(shift)
        } else {
            val r = 2.0 * sqrt(-thirdP)
            val cosArg = (-halfQ / sqrt(-thirdP * thirdP * thirdP)).coerceIn(-1.0, 1.0)
            val phi = acos(cosArg) / 3.0
            listOf(
                r * cos(phi) + shift,
                r * cos(phi + 2.0 * PI / 3.0) + shift,
                r * cos(phi + 4.0 * PI / 3.0) + shift,
            )
        }
    }

    private fun nullspaceVector(m: Array<DoubleArray>, lambda: Double): DoubleArray? {
        val r0 = doubleArrayOf(m[0][0] - lambda, m[0][1], m[0][2])
        val r1 = doubleArrayOf(m[1][0], m[1][1] - lambda, m[1][2])
        val r2 = doubleArrayOf(m[2][0], m[2][1], m[2][2] - lambda)
        val candidates = arrayOf(cross(r0, r1), cross(r0, r2), cross(r1, r2))
        var best = candidates[0]
        var bestNorm = normSq(best)
        for (i in 1..2) {
            val nSq = normSq(candidates[i])
            if (nSq > bestNorm) {
                bestNorm = nSq
                best = candidates[i]
            }
        }
        if (bestNorm < 1e-24 || !bestNorm.isFinite()) return null
        val norm = sqrt(bestNorm)
        return doubleArrayOf(best[0] / norm, best[1] / norm, best[2] / norm)
    }

    private fun cross(a: DoubleArray, b: DoubleArray): DoubleArray = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )

    private fun normSq(v: DoubleArray): Double = v[0] * v[0] + v[1] * v[1] + v[2] * v[2]

    private fun det3x3(m: Array<DoubleArray>): Double =
        m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) -
            m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
            m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])

    private fun invert3x3(m: Array<DoubleArray>): Array<DoubleArray>? {
        val det = det3x3(m)
        if (abs(det) < EPS || !det.isFinite()) return null
        val inv = Array(3) { DoubleArray(3) }
        inv[0][0] = (m[1][1] * m[2][2] - m[1][2] * m[2][1]) / det
        inv[0][1] = (m[0][2] * m[2][1] - m[0][1] * m[2][2]) / det
        inv[0][2] = (m[0][1] * m[1][2] - m[0][2] * m[1][1]) / det
        inv[1][0] = (m[1][2] * m[2][0] - m[1][0] * m[2][2]) / det
        inv[1][1] = (m[0][0] * m[2][2] - m[0][2] * m[2][0]) / det
        inv[1][2] = (m[0][2] * m[1][0] - m[0][0] * m[1][2]) / det
        inv[2][0] = (m[1][0] * m[2][1] - m[1][1] * m[2][0]) / det
        inv[2][1] = (m[0][1] * m[2][0] - m[0][0] * m[2][1]) / det
        inv[2][2] = (m[0][0] * m[1][1] - m[0][1] * m[1][0]) / det
        return inv
    }

    private fun transpose3x3(m: Array<DoubleArray>): Array<DoubleArray> =
        Array(3) { r -> DoubleArray(3) { c -> m[c][r] } }

    private fun add3x3(a: Array<DoubleArray>, b: Array<DoubleArray>): Array<DoubleArray> =
        Array(3) { r -> DoubleArray(3) { c -> a[r][c] + b[r][c] } }

    private fun mul3x3(a: Array<DoubleArray>, b: Array<DoubleArray>): Array<DoubleArray> =
        Array(3) { r ->
            DoubleArray(3) { c -> a[r][0] * b[0][c] + a[r][1] * b[1][c] + a[r][2] * b[2][c] }
        }
}
