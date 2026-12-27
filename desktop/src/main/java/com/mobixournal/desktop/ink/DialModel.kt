package com.mobixournal.desktop.ink

/**
 * Modes supported across both the Windows `RadialController` menu and Raw Input tablet wheels.
 *
 * [knownIcon] matches `Windows.UI.Input.RadialControllerMenuKnownIcon` values verified from
 * `Windows.UI.winmd` (`Scroll = 0`, `Zoom = 1`, `UndoRedo = 2`, `NextPreviousTrack = 4`,
 * `InkThickness = 7`, `PenType = 8`).
 * [continuous] controls whether the radial controller reports smooth 1° deltas without haptic clicks
 * or discrete [resolutionDeg] detents with automatic haptic feedback.
 */
enum class DialMode(
    val label: String,
    val knownIcon: Int,
    val continuous: Boolean,
    val resolutionDeg: Double,
) {
    ZOOM("Zoom", knownIcon = 1, continuous = true, resolutionDeg = 1.0),
    PEN_SIZE("Pen size", knownIcon = 7, continuous = false, resolutionDeg = 15.0),
    SCROLL("Scroll", knownIcon = 0, continuous = true, resolutionDeg = 1.0),
    UNDO_REDO("Undo / Redo", knownIcon = 2, continuous = false, resolutionDeg = 15.0),
    TOOL_CYCLE("Tools", knownIcon = 8, continuous = false, resolutionDeg = 20.0),
    PAGE_NAV("Pages", knownIcon = 4, continuous = false, resolutionDeg = 20.0),
    ;

    companion object {
        /** The six tools populated into Windows' native radial controller menu. */
        val RADIAL_MENU_MODES: List<DialMode> = listOf(
            ZOOM,
            PEN_SIZE,
            SCROLL,
            UNDO_REDO,
            TOOL_CYCLE,
            PAGE_NAV,
        )

        fun byName(raw: String?): DialMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ZOOM
    }
}

/** Action triggered by pressing the dial's centre button. */
enum class DialClickAction(val label: String) {
    FIT_PAGE("Fit page"),
    CYCLE_MODE("Cycle dial mode"),
    TOGGLE_ERASER("Toggle eraser"),
    UNDO("Undo"),
    ;

    companion object {
        fun byName(raw: String?): DialClickAction =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: FIT_PAGE
    }
}

/** Anchor used when zooming via the dial. */
enum class DialZoomAnchor(val label: String) {
    CURSOR("Cursor"),
    PAGE_CENTER("Page center"),
    ;

    companion object {
        fun byName(raw: String?): DialZoomAnchor =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CURSOR
    }
}
