package com.mobixournal.design

import kotlin.math.pow

/**
 * Unified motion tokens for chrome slides, focus bar physics, micro-interactions, canvas zoom,
 * pen-tip radial HUD, and predictive back gestures.
 *
 * Complement to [DesignTokens.GlassMotion] (floating surfaces), [DesignTokens.SectionMotion]
 * (inline expands & section swaps), and [ReorderTokens] (drag-to-reorder). Kept in its own file so
 * `DesignTokens.kt` stays under the 700-line source ceiling.
 */
object MotionTokens {

    /** Critically-damped springs for sliding chrome bands and split-view choreography. */
    object Chrome {
        const val SLIDE_DAMPING: Float = 1.0f
        const val SLIDE_STIFFNESS: Float = 560f
        const val SPLIT_DAMPING: Float = 1.0f
        const val SPLIT_STIFFNESS: Float = 460f
        const val VISIBILITY_THRESHOLD: Float = 0.001f
    }

    /** Springs and timings for the draggable Focus mode floating bar and exit pill. */
    object FocusBar {
        const val DOCK_JUMP_DAMPING: Float = 1.0f
        const val DOCK_JUMP_STIFFNESS: Float = 520f
        const val SNAP_DAMPING: Float = 1.0f
        const val SNAP_STIFFNESS: Float = 420f
        const val JELLY_DAMPING: Float = 0.90f
        const val JELLY_STIFFNESS: Float = 420f
        const val EDGE_ENTER_MS: Int = 180
        // Strictly shorter than DesignTokens.GlassMotion.EXIT_HOLD_MS (130 ms) so DialogPresence never clips it.
        const val EDGE_EXIT_MS: Int = 110
    }

    /** Micro-interaction durations and springs for buttons, chips, swatches, switches, and scroll thumbs. */
    object Micro {
        const val STATE_COLOR_MS: Int = 150
        const val STATE_SIZE_MS: Int = 160
        const val SWITCH_DAMPING: Float = 1.0f
        const val SWITCH_STIFFNESS: Float = 900f
        const val PRESS_SCALE: Float = 0.95f
        const val PRESS_DAMPING: Float = 1.0f
        const val PRESS_STIFFNESS: Float = 1200f
        const val SCROLL_THUMB_FADE_MS: Int = 180
        const val EXPAND_HORIZONTAL_IN_MS: Int = 150
        const val EXPAND_HORIZONTAL_OUT_MS: Int = 110
        const val SPLIT_GRIP_MS: Int = 150
        const val PAGE_PREVIEW_MS: Int = 200
    }

    /** Settings destination swap timings and vertical micro-shifts. */
    object Settings {
        const val EXIT_MS: Int = 110
        const val ENTER_MS: Int = DesignTokens.SectionMotion.FADE_IN_MS
        const val OUT_SHIFT_DP: Float = 4f
        const val IN_SHIFT_DP: Float = 6f
    }

    /** Canvas discrete zoom and pen-tip radial HUD animation timings. */
    object Canvas {
        const val ZOOM_STEP_MS: Int = 180
        const val ZOOM_RESET_MS: Int = 220
        const val RADIAL_HUD_OPEN_MS: Int = 90
        const val RADIAL_HUD_CLOSE_MS: Int = 70
        const val RADIAL_HUD_START_SCALE: Float = 0.88f
    }

    /** Visual transform bounds for progressive Android 14+ Predictive Back gestures. */
    object PredictiveBack {
        const val MAX_SCALE_REDUCTION: Float = 0.08f
        const val MAX_SHIFT_DP: Float = 24f
        const val MAX_ALPHA_REDUCTION: Float = 0.18f
    }

    /** Cubic ease-out curve (`0 -> 1`), clamped to `[0, 1]`. */
    fun easeOutCubic(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        val inv = 1f - u
        return 1f - inv * inv * inv
    }

    /**
     * Geometrically interpolates zoom from [start] to [target] at linear [fraction] using
     * [easeOutCubic] so perceived magnification changes at a steady visual rate.
     */
    fun interpolateZoom(start: Float, target: Float, fraction: Float): Float {
        val eased = easeOutCubic(fraction)
        if (start <= 0f || target <= 0f) {
            return start + (target - start) * eased
        }
        return start * (target / start).toDouble().pow(eased.toDouble()).toFloat()
    }
}
