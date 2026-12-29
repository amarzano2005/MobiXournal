package com.mobixournal.desktop.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.tools.DesktopTextField

/**
 * **The Settings search field**: filters sections, controls, and shortcuts across Preferences.
 *
 * Uses [DesktopTextField] so focus/border/clear styling match every other window input, registers
 * itself as a typing control so letters are never read as tool accelerators, and handles `Esc`
 * locally (clearing non-empty queries before invoking [onEscape]).
 */
@Composable
internal fun SettingsSearchField(
    query: String,
    onQuery: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onEscape: (() -> Unit)? = null,
) {
    val clear: (() -> Unit)? = if (query.isEmpty()) null else { { onQuery("") } }
    DesktopTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = "Search settings…",
        modifier = modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                if (query.isNotEmpty()) {
                    onQuery("")
                } else {
                    onEscape?.invoke()
                }
                true
            } else {
                false
            }
        },
        height = SettingsMetrics.CONTROL_HEIGHT,
        typing = true,
        focusRequester = focusRequester,
        description = "Search settings",
        onFocusChange = onFocus,
        onClear = clear,
        clearDescription = "Clear search",
        leadingIcon = {
            Canvas(Modifier.size(14.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.SEARCH,
                    if (query.isNotBlank()) DesktopTheme.accent else DesktopTheme.inkMuted,
                )
            }
        },
    )
}
