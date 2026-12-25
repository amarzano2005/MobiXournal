package com.mobixournal.desktop.tools

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme

/** Classic GTK3 scrollbar styling shared by desktop sidebars and the inspector. */
internal fun desktopScrollbarStyle(): ScrollbarStyle =
    defaultScrollbarStyle().copy(
        thickness = 6.dp,
        unhoverColor = DesktopTheme.inkMuted.copy(alpha = 0.45f),
        hoverColor = DesktopTheme.inkSecondary,
        shape = DesktopTheme.controlShape,
    )

/** Vertical Classic GTK3 scrollbar bound to a [ScrollState]. */
@Composable
internal fun DesktopVerticalScrollbar(
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scroll),
        modifier = modifier.padding(vertical = 4.dp, horizontal = 2.dp),
        style = desktopScrollbarStyle(),
    )
}

/** Vertical Classic GTK3 scrollbar bound to a [LazyListState]. */
@Composable
internal fun DesktopVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(listState),
        modifier = modifier.padding(vertical = 4.dp, horizontal = 2.dp),
        style = desktopScrollbarStyle(),
    )
}
