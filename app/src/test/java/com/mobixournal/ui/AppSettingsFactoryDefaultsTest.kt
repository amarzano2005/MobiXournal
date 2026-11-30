package com.mobixournal.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `Settings -> Reset` is a reset of the **preferences**, not a reinstall: the welcome tour was
 * answered, and it must not run again because someone put the pen's pressure curve back.
 *
 * The rule lives in [AppSettings.factoryDefaults] rather than in the settings screen, so this suite is
 * what stops it drifting back to `AppSettings()` at the call site.
 */
class AppSettingsFactoryDefaultsTest {

    @Test
    fun resetKeepsTheWelcomeTourAnsweredAndClearsTheRest() {
        val edited = AppSettings(
            hasSeenOnboarding = true,
            dynamicColor = true,
            pressureEnabled = false,
        )

        val reset = edited.factoryDefaults()

        assertTrue("the tour stays answered across a reset", reset.hasSeenOnboarding)
        assertEquals("a boolean the user changed goes back", AppSettings().dynamicColor, reset.dynamicColor)
        assertEquals("a boolean the user changed goes back", AppSettings().pressureEnabled, reset.pressureEnabled)
        assertNotEquals("the edited settings are not their own reset", edited, reset)
        assertEquals(
            "every other field is the factory value",
            AppSettings(),
            reset.copy(hasSeenOnboarding = false),
        )
    }

    @Test
    fun pressureResetOnlyRewritesTheActivePresetsNumbers() {
        val left = PenPreset("left", "Left", 0.3f, 1.5f)
        val right = PenPreset("right", "Right", 0.2f, 1.2f)
        val edited = AppSettings(
            pressureEnabled = false,
            penPresets = listOf(left, right),
            selectedPenPresetId = right.id,
            minimumPressure = right.minimumPressure,
            pressureMultiplier = right.pressureMultiplier,
        )

        val reset = edited.resetPressureCurve()
        val defaults = AppSettings()

        assertEquals(left, reset.penPresets.first())
        assertEquals(
            right.copy(minimumPressure = defaults.minimumPressure, pressureMultiplier = defaults.pressureMultiplier),
            reset.penPresets.last(),
        )
        assertEquals(reset.penPresets.last().minimumPressure, reset.minimumPressure)
        assertEquals(reset.penPresets.last().pressureMultiplier, reset.pressureMultiplier)
        assertEquals(right.id, reset.selectedPenPresetId)
        assertFalse(reset.pressureEnabled)
        assertEquals(reset, reset.resetPressureCurve())
    }

    @Test
    fun resetOnAnInstallThatNeverSawTheTourStillAsksIt() {
        assertFalse(
            "a reset must not answer the tour on the user's behalf",
            AppSettings().factoryDefaults().hasSeenOnboarding,
        )
    }
}
