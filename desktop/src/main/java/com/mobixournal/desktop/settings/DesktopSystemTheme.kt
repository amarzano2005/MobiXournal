package com.mobixournal.desktop.settings

import java.util.Locale

/**
 * Live Windows app theme detector backing [DesktopThemeMode.SYSTEM].
 *
 * Reads `AppsUseLightTheme` under Windows personalisation settings and caches the last answer so
 * composition reads remain allocation-free; call [refresh] when the window regains focus or when the
 * user switches to [DesktopThemeMode.SYSTEM].
 */
internal object DesktopSystemTheme {

    @Volatile
    private var cached: Boolean? = null

    /** Last known answer whether Windows is using the light app theme (defaults to dark). */
    fun isLight(): Boolean = cached ?: read().also { cached = it }

    /** Re-queries Windows personalisation state and updates the cached answer. */
    fun refresh(): Boolean = read().also { cached = it }

    private fun read(): Boolean = runCatching {
        val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        if (!os.contains("windows")) return@runCatching false
        val process = ProcessBuilder(
            "reg",
            "query",
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
            "/v",
            "AppsUseLightTheme",
        ).redirectErrorStream(true).start()
        val answer = process.inputStream.bufferedReader().readText()
        process.waitFor()
        answer.contains("0x1")
    }.getOrDefault(false)
}
