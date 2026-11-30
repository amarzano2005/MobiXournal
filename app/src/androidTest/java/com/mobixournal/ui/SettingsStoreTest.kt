package com.mobixournal.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device test of SettingsStore persistence: writes AppSettings to SharedPreferences and reads
 * them back, verifying that dynamicColor and other fields survive the round-trip.
 */
@RunWith(AndroidJUnit4::class)
class SettingsStoreTest {

    @Test
    fun dynamicColorPersistsAcrossLoadSave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore(context)

        val original = AppSettings(dynamicColor = true)
        store.save(original)

        val loaded = store.load()
        assertTrue("dynamicColor should be true after load", loaded.dynamicColor)
    }

    @Test
    fun dynamicColorFalsePersistsAcrossLoadSave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore(context)

        val original = AppSettings(dynamicColor = false)
        store.save(original)

        val loaded = store.load()
        assertEquals(false, loaded.dynamicColor)
    }

    @Test
    fun allAppearanceSettingsPersistTogether() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore(context)

        val original = AppSettings(
            themeMode = ThemeMode.DARK,
            dynamicColor = false,
        )
        store.save(original)

        val loaded = store.load()
        assertEquals(ThemeMode.DARK, loaded.themeMode)
        assertEquals(false, loaded.dynamicColor)
    }

    @Test
    fun toolbarOrdersAndAnExplicitlyVisibleMainRailSurviveReload() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore(context)
        val previous = store.load()
        val rail = orderedRailItems(previous.railOrder).map { it.id }.filterNot { it in PINNED_RAIL_IDS }
        val top = orderedTopBarItems(previous.topBarOrder).map { it.id }
        val desired = previous.copy(railOrder = moveId(rail, 0, 2), railHidden = emptySet())
            .withSecondaryToolbarOrder(moveId(top, top.lastIndex, -2))
        try {
            store.save(desired)

            val reloaded = SettingsStore(context).load()
            assertEquals(desired.railOrder, reloaded.railOrder)
            assertEquals(emptySet<String>(), reloaded.railHidden)
            assertEquals(PINNED_RAIL_IDS, visibleRailItems(reloaded.railOrder, reloaded.railHidden).takeLast(2).map { it.id })
            assertEquals(desired.topBarOrder, reloaded.topBarOrder)
            assertEquals(desired.shapeOrder, reloaded.shapeOrder)
        } finally {
            store.save(previous)
        }
    }
}
