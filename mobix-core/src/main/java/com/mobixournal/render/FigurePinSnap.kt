package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.hypot

/** Result of snapping a drafted closed figure's real border pins onto a target pin. */
data class FigureSnapResult(
    val points: List<StrokePoint>,
    val caught: CircuitSnapping.PinTarget?,
)

/**
 * Translates a drafted closed figure ([PinFamily.FIGURE]) so whichever of its real outline pins
 * ([FigurePins.pinsOf]) comes nearest a compatible target lands directly on that pin.
 */
object FigurePinSnap {

    /**
     * True when [kind] snaps its drafted outline by its real border pins ([FigurePins.pinsOf])
     * rather than raw drag-box corners.
     *
     * Every closed figure ([PinFamily.FIGURE]) — including any future figure added to `FigurePins` —
     * uses real-pin outline snapping by default, except axis-aligned box figures (`RECTANGLE`,
     * `SQUARE`) whose drag corners `(start, end)` are literally two of their own vertices.
     */
    fun usesOutlineSnap(kind: ShapeKind): Boolean =
        FigurePins.familyOf(kind) == PinFamily.FIGURE &&
            kind != ShapeKind.RECTANGLE && kind != ShapeKind.SQUARE

    fun snapOutline(
        points: List<StrokePoint>,
        kind: ShapeKind,
        targets: List<CircuitSnapping.PinTarget>,
        thresholdPt: Double,
    ): FigureSnapResult {
        if (points.size < 2 || targets.isEmpty() || thresholdPt <= 0.0) {
            return FigureSnapResult(points, null)
        }
        val ownPins = FigurePins.pinsOf(kind, points)
        if (ownPins.isEmpty()) return FigureSnapResult(points, null)

        var bestPin: Pair<Double, Double>? = null
        var bestTarget: CircuitSnapping.PinTarget? = null
        var bestDist = thresholdPt
        for (pin in ownPins) {
            for (target in targets) {
                val d = hypot(pin.first - target.absX, pin.second - target.absY)
                if (d <= bestDist) {
                    bestDist = d
                    bestPin = pin
                    bestTarget = target
                }
            }
        }
        val pin = bestPin ?: return FigureSnapResult(points, null)
        val target = bestTarget ?: return FigureSnapResult(points, null)
        val dx = target.absX - pin.first
        val dy = target.absY - pin.second
        val translated = if (dx == 0.0 && dy == 0.0) {
            points
        } else {
            points.map { it.copy(x = it.x + dx, y = it.y + dy) }
        }
        return FigureSnapResult(translated, target)
    }
}
