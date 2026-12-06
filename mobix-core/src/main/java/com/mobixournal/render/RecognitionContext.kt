package com.mobixournal.render

/**
 * Per-gesture context handed into the shape perfection pipeline.
 *
 * Centralises tolerance scaling ([sensitivity]) and viewport magnification ([zoom]) so every
 * recognizer uses zoom-consistent page-space thresholds rather than hardcoded `pt` minimums.
 */
data class RecognitionContext(
    val sensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY,
    val zoom: Float = 1.0f,
) {
    /** Clamped geometric tolerance multiplier around `1.0`. */
    val scale: Double get() = ShapeRecognizer.clampSensitivity(sensitivity).toDouble()

    /** Page-space scale factor: zoomed-in views shrink absolute `pt` minimums proportionally. */
    val sizeScale: Double get() = 1.0 / zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

    /** Converts a `1.0×` zoom minimum size in page `pt` into the current zoom's page `pt`. */
    fun minSize(basePt: Double): Double = basePt * sizeScale

    /** Dwell slop radius in page `pt` adjusted for the current [zoom]. */
    fun dwellSlopPt(): Double = ShapeDwell.SLOP_PT * sizeScale

    companion object {
        const val MIN_ZOOM = 0.25f
        const val MAX_ZOOM = 4.0f
    }
}
