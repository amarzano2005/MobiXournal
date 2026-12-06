package com.mobixournal.design

/**
 * Shared drag-to-reorder motion and visual tokens for Android and Desktop.
 *
 * Spring parameters match `DesignTokens.GlassMotion` (`stiffness = 380f`, damping ratio `0.72f`,
 * corresponding to `k=380, c=28` in `docs/ui-modernization.md`). Both shells read these constants so
 * lifted elevation, scale, landing line thickness, and edge auto-scroll behave identically.
 */
object ReorderTokens {
    /** Spring stiffness for neighbor glide and drop settle. */
    const val SPRING_STIFFNESS: Float = 380f

    /** Spring damping ratio (`1.0f` critically damped, matching `DesignTokens.GlassMotion`). */
    const val SPRING_DAMPING_RATIO: Float = 1.0f

    /** Shadow elevation of the carried item in dp. */
    const val LIFT_ELEVATION_DP: Float = 12f

    /** Subtle scale factor for a carried vertical list row. */
    const val VERTICAL_LIFT_SCALE: Float = 1.018f

    /** Subtle scale factor for a carried horizontal strip item (tab or slot). */
    const val HORIZONTAL_LIFT_SCALE: Float = 1.045f

    /** Accent landing-line thickness in dp. */
    const val LANDING_LINE_DP: Float = 2f

    /** Alpha for the 1 dp accent rim around the carried item. */
    const val LIFT_RIM_ALPHA: Float = 0.75f

    /** Edge band width (in dp) where a held drag starts auto-scrolling the container. */
    const val AUTO_SCROLL_EDGE_DP: Float = 56f

    /** Peak auto-scroll speed in dp/s for virtualized lists. */
    const val AUTO_SCROLL_SPEED_DP: Float = 600f
}
