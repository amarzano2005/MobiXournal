package com.mobixournal.ui

import com.mobixournal.render.StrokePrecision
import com.mobixournal.settings.SharedSettings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The tablet's store reads its **shared** defaults from `mobix-core`'s registry, not from a literal of its
 * own.
 *
 * The two shells grew in different weeks and wrote the same preference twice, so "pressure on" could be
 * true on the tablet and false in the window without anyone choosing it. This test is the tablet's half of
 * the registry: the data class's own defaults must be the registry's values, and a literal that drifts back
 * fails here.
 */
class AppSettingsDefaultsTest {

    @Test
    fun `the pressure filter's defaults are the registry's`() {
        val settings = AppSettings()
        assertEquals("pressure sensitivity", SharedSettings.bool("pressure.enabled"), settings.pressureEnabled)
        assertEquals(
            "pressure multiplier",
            SharedSettings.number("pressure.multiplier").toFloat(),
            settings.pressureMultiplier,
            0f,
        )
        assertEquals(
            "minimum pressure",
            SharedSettings.number("pressure.minimum").toFloat(),
            settings.minimumPressure,
            0f,
        )
        assertEquals(
            "stroke precision",
            StrokePrecision.valueOf(SharedSettings.text("stroke.precision")),
            settings.strokePrecision,
        )
    }

    @Test
    fun `the shape recogniser's defaults are the registry's`() {
        val settings = AppSettings()
        assertEquals(SharedSettings.bool("figure.recognizeShapes"), settings.recognizeShapes)
        assertEquals(SharedSettings.bool("figure.recognizeOnHold"), settings.recognizeOnHold)
        assertEquals(SharedSettings.bool("figure.defaultAspectLock"), settings.defaultFigureAspectLock)
    }

    @Test
    fun `the document defaults are the registry's`() {
        val settings = AppSettings()
        assertEquals(SharedSettings.bool("documents.embedPdf"), settings.embedPdfBackgrounds)
        assertEquals(SharedSettings.bool("documents.autoSave"), settings.autoSave)
    }
}
