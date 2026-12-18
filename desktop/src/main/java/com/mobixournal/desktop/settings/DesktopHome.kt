package com.mobixournal.desktop.settings

import java.io.File

/**
 * Where this window keeps its own data: settings, recovery snapshots, published PDFs and audio copies.
 *
 * The installed window uses `%APPDATA%\MobiXournal` (or `~/MobiXournal` when there is no `APPDATA`).
 * The **portable** build carries an empty `portable.marker` file beside `MobiXournal.exe`, and then the
 * same data lives in `MobiXournal-data` beside the executable so the folder can be moved or removed as
 * one piece. jpackage names the launcher in `jpackage.app-path`; `:desktop:run` and the tests have no
 * such property and keep the ordinary home. [HOME_PROPERTY] overrides everything, as the test property
 * moves the settings file.
 */
object DesktopHome {

    /** The system property that moves the whole data folder (tests, probes). */
    const val HOME_PROPERTY = "mobixournal.desktop.home"

    /** Presence of this file beside the launcher turns the portable data layout on. */
    const val PORTABLE_MARKER = "portable.marker"

    /** The folder the portable build creates beside its executable. */
    const val PORTABLE_FOLDER = "MobiXournal-data"

    /** The folder that holds `desktop.properties` and its sibling stores. */
    fun dir(): File {
        System.getProperty(HOME_PROPERTY)?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val launcher = launcherFile()
        if (launcher != null && File(launcher.parentFile, PORTABLE_MARKER).isFile) {
            return File(launcher.parentFile, PORTABLE_FOLDER)
        }
        val appData = System.getenv("APPDATA")
        val base = if (!appData.isNullOrBlank()) File(appData) else File(System.getProperty("user.home"))
        return File(base, "MobiXournal")
    }

    /** Whether the running build is the portable one (`docs/guide-install-windows.md`). */
    fun isPortable(): Boolean {
        if (!System.getProperty(HOME_PROPERTY).isNullOrBlank()) return false
        val launcher = launcherFile() ?: return false
        return File(launcher.parentFile, PORTABLE_MARKER).isFile
    }

    /** The packaged executable, from jpackage's own property; null for `:desktop:run` and tests. */
    private fun launcherFile(): File? = System.getProperty("jpackage.app-path")
        ?.takeIf { it.isNotBlank() }
        ?.let { File(it).absoluteFile }
}
