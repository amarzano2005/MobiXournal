package com.mobixournal.settings

import com.mobixournal.render.StrokePrecision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The registry is a **statement about two shells**, so it is checked like one: every shared setting names
 * both keys, every exception names exactly one and says why, no id or key is declared twice, and a default
 * parses as the type it claims.
 *
 * A registry nobody checks is a comment. These assertions are what make it a contract: the stores read
 * their defaults from here, and a declaration that cannot be read is a store that cannot start.
 */
class SharedSettingsTest {

    @Test
    fun `a shared setting names both keys and an exception names exactly one`() {
        for (entry in SharedSettings.entries) {
            when (entry.scope) {
                SettingScope.BOTH -> {
                    assertNotNull("${entry.id} is shared, so it needs the tablet's key", entry.androidKey)
                    assertNotNull("${entry.id} is shared, so it needs the window's key", entry.desktopKey)
                }
                SettingScope.ANDROID_ONLY -> {
                    assertNotNull("${entry.id} is the tablet's, so it needs its key", entry.androidKey)
                    assertNull("${entry.id} is the tablet's, so it must not name a window key", entry.desktopKey)
                }
                SettingScope.DESKTOP_ONLY -> {
                    assertNotNull("${entry.id} is the window's, so it needs its key", entry.desktopKey)
                    assertNull("${entry.id} is the window's, so it must not name a tablet key", entry.androidKey)
                }
            }
        }
    }

    @Test
    fun `every exception says why it is one`() {
        for (entry in SharedSettings.platformOnly) {
            assertTrue(
                "${entry.id} is a platform exception, so its note must say why the other shell has no such row",
                !entry.note.isNullOrBlank(),
            )
        }
    }

    @Test
    fun `ids are unique and kebab-cased`() {
        val ids = SharedSettings.entries.map { it.id }
        assertEquals("an id names one setting", ids.size, ids.toSet().size)
        for (id in ids) {
            assertTrue("$id is a dotted lower-case id, not a sentence", id.matches(Regex("[a-z][a-zA-Z0-9]*(\\.[a-z][a-zA-Z0-9]*)+")))
        }
    }

    @Test
    fun `no shell stores two settings under one key`() {
        val android = SharedSettings.entries.mapNotNull { it.androidKey }
        val desktop = SharedSettings.entries.mapNotNull { it.desktopKey }
        assertEquals("two settings cannot share the tablet's key", android.size, android.toSet().size)
        assertEquals("two settings cannot share the window's key", desktop.size, desktop.toSet().size)
    }

    @Test
    fun `a declared default parses as the type it claims`() {
        for (entry in SharedSettings.entries) {
            val text = entry.defaultText ?: continue
            when (entry.type) {
                SettingType.BOOLEAN -> assertNotNull("${entry.id}'s default is a boolean", text.toBooleanStrictOrNull())
                SettingType.NUMBER -> assertNotNull("${entry.id}'s default is a number", text.toDoubleOrNull())
                SettingType.TEXT -> assertTrue("${entry.id}'s default is text", text.isNotEmpty())
            }
        }
    }

    @Test
    fun `the typed readers return the declared default`() {
        assertEquals(true, SharedSettings.bool("pressure.enabled"))
        assertEquals(1.0, SharedSettings.number("pressure.multiplier"), 0.0)
        assertEquals(StrokePrecision.DEFAULT.name, SharedSettings.text("stroke.precision"))
        assertEquals("MOBIX", SharedSettings.text("document.newFormat"))
        assertEquals("SYSTEM", SharedSettings.text("interface.theme"))
    }

    @Test
    fun `a setting with no single textual default says so instead of inventing one`() {
        for (entry in SharedSettings.entries.filter { it.defaultText == null }) {
            assertTrue(
                "${entry.id} has no default, so its note must say where the default comes from",
                !entry.note.isNullOrBlank(),
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an unknown id fails loudly`() {
        SharedSettings.bool("pressure.enable")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `asking a text setting for a boolean fails loudly`() {
        SharedSettings.bool("stroke.precision")
    }

    @Test(expected = IllegalStateException::class)
    fun `asking a list setting for a scalar default fails loudly`() {
        SharedSettings.text("palette.colours")
    }

    @Test
    fun `the shared list and the exception list partition the registry`() {
        assertEquals(SharedSettings.entries.size, SharedSettings.shared.size + SharedSettings.platformOnly.size)
        assertTrue("the registry declares the settings the two shells actually share", SharedSettings.shared.size >= 10)
    }
}
