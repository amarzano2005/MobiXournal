package com.mobixournal.desktop.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar

/** A section starts at its heading; a visible scrollbar makes longer settings discoverable. */
@Composable internal fun SettingsScrollPane(
    modifier: Modifier,
    resetKey: Any?,
    contentPadding: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = remember(resetKey) { ScrollState(0) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(end = SCROLLBAR_RESERVE).verticalScroll(scroll).then(contentPadding),
            content = content,
        )
        DesktopVerticalScrollbar(
            scroll = scroll,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
        )
    }
}

/** The lane the scrollbar keeps for itself inside a pane. */
private val SCROLLBAR_RESERVE = 10.dp
