package com.mobixournal.desktop

import com.mobixournal.desktop.settings.DesktopHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The data home of the window: `%APPDATA%\MobiXournal` for the installed build and
 * `MobiXournal-data` beside the launcher when `portable.marker` sits next to it (`DesktopHome.kt`).
 */
class DesktopHomeTest {

    @get:Rule val temp = TemporaryFolder()

    private fun withLauncher(block: (File) -> Unit) {
        val folder = temp.newFolder("app")
        val exe = File(folder, "MobiXournal.exe").apply { writeText("") }
        val oldPath = System.getProperty("jpackage.app-path")
        val oldHome = System.getProperty(DesktopHome.HOME_PROPERTY)
        System.clearProperty(DesktopHome.HOME_PROPERTY)
        System.setProperty("jpackage.app-path", exe.absolutePath)
        try {
            block(folder)
        } finally {
            if (oldPath == null) System.clearProperty("jpackage.app-path") else System.setProperty("jpackage.app-path", oldPath)
            if (oldHome == null) System.clearProperty(DesktopHome.HOME_PROPERTY) else System.setProperty(DesktopHome.HOME_PROPERTY, oldHome)
        }
    }

    @Test
    fun `a launcher without the marker keeps the ordinary data home`() {
        withLauncher { folder ->
            assertFalse(DesktopHome.isPortable())
            assertFalse(DesktopHome.dir().absolutePath.startsWith(folder.absolutePath))
        }
    }

    @Test
    fun `the marker beside the launcher points the data home beside it`() {
        withLauncher { folder ->
            File(folder, DesktopHome.PORTABLE_MARKER).writeText("")
            assertTrue(DesktopHome.isPortable())
            assertEquals(File(folder, DesktopHome.PORTABLE_FOLDER).absolutePath, DesktopHome.dir().absolutePath)
        }
    }

    @Test
    fun `the explicit home property wins over the portable marker`() {
        withLauncher { folder ->
            File(folder, DesktopHome.PORTABLE_MARKER).writeText("")
            val chosen = temp.newFolder("chosen")
            System.setProperty(DesktopHome.HOME_PROPERTY, chosen.absolutePath)
            assertEquals(chosen.absolutePath, DesktopHome.dir().absolutePath)
            assertFalse(DesktopHome.isPortable())
        }
    }
}
