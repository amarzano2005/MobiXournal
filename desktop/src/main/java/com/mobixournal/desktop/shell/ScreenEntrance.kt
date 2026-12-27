package com.mobixournal.desktop.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Switches instantaneously (`0 ms`) between the entry screen and an open document workspace so the
 * Classic GTK3 desktop shell never plays a mobile-style whole-window zoom transition.
 */
@Composable
internal fun ScreenEntrance(key: Any, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier) {
        content()
    }
}
