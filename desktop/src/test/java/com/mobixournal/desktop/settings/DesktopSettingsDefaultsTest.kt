package com.mobixournal.desktop.settings

import com.mobixournal.render.StrokePrecision
import com.mobixournal.settings.SharedSettings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The window's store reads its **shared** defaults from `mobix-core`'s registry, not from a literal of its
 * own.
 *
 * The two shells grew in different weeks and wrote the same preference twice, so "pressure on" could be
 * true on the tablet and false in the window without anyone choosing it. This test is the half of the
 * registry that lives in this module: a fresh properties file must answer with the registry's value, and a
 * literal that drifts back fails here.
 */
class DesktopSettingsDefaultsTest {

    @get:Rule
    val temp = TemporaryFolder()

    /** A store with no file behind it: every answer is a default. */
    private fun fresh(): DesktopSettings = DesktopSettings(File(temp.root, "fresh.properties"))

    @Test
    fun `the pressure filter's defaults are the registry's`() {
        val settings = fresh()
        assertEquals(
            "pressure sensitivity",
            SharedSettings.bool("pressure.enabled"),
            settings.pressureEnabled,
        )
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
        val settings = fresh()
        assertEquals(SharedSettings.bool("figure.recognizeShapes"), settings.recognizeShapes)
        assertEquals(SharedSettings.bool("figure.recognizeOnHold"), settings.recognizeOnHold)
        assertEquals(SharedSettings.bool("figure.defaultAspectLock"), settings.defaultFigureAspectLock)
    }

    @Test
    fun `the document defaults are the registry's`() {
        val settings = fresh()
        assertEquals(SharedSettings.bool("documents.embedPdf"), settings.embedPdfBackgrounds)
        assertEquals(SharedSettings.bool("documents.autoSave"), settings.autoSave)
    }

    @Test
    fun `a stored value still wins over the registry`() {
        val file = File(temp.root, "stored.properties")
        file.writeText("tablet.pressureEnabled=false\ndocuments.autoSave=true\n")
        val settings = DesktopSettings(file)
        assertEquals("a stored answer is not overwritten by a default", false, settings.pressureEnabled)
        assertEquals("and the same for the other shared key", true, settings.autoSave)
    }
}
