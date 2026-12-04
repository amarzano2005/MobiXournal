package com.mobixournal.desktop.ink
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.StrokePrecision

/** Freehand sampling and pressure preferences read by the canvas and written by [DesktopSettingsState]. */
internal object PressureFeel {
    @Volatile
    var strokePrecision: StrokePrecision = StrokePrecision.DEFAULT

    /** Desktop Xournal++'s *Pressure sensitivity*: off draws every sample at the tool's width. */
    @Volatile
    var enabled: Boolean = true

    /** The `pressureMultiplier` of the same filter. */
    @Volatile
    var multiplier: Float = 1f

    /** The floor under a filtered pressure (`minimumPressure`). */
    @Volatile
    var minimum: Float = PressureCurve.MINIMUM_PRESSURE_DEFAULT

    /** [pressure], already 0..1, through every setting in force — the one call both adapters make. */
    fun factor(pressure: Float): Float = PressureCurve.penFactor(
        pressure = PressureCurve.reading(pressure, 1f),
        enabled = enabled,
        multiplier = multiplier,
        minimum = minimum,
    )
}
