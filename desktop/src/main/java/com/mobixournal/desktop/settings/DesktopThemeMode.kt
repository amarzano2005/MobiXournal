package com.mobixournal.desktop.settings

import com.mobixournal.design.ThemeMode

/**
 * The window's theme answers — **the tablet's enum, not a second copy of it** (`mobix-core`'s
 * [ThemeMode]).
 *
 * The two shells used to keep an enum each: the same three names, a different member order, and the
 * system answer resolved in a different place. What is genuinely the window's is here as extensions:
 * its search aliases, and the fact that "follow the system" means asking **Windows**.
 */
typealias DesktopThemeMode = ThemeMode

/** Whether this answer paints the light palette right now — `SYSTEM` asks Windows. */
val ThemeMode.light: Boolean
    get() = when (this) {
        ThemeMode.SYSTEM -> DesktopSystemTheme.isLight()
        ThemeMode.DARK -> false
        ThemeMode.LIGHT -> true
    }
