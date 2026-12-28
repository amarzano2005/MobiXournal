package com.mobixournal.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.selectTool

/**
 * Compact floating capsule mounted over the canvas while Focus mode hides the menu bar, toolbar,
 * tab strip, sidebar, and status bar. Keeps quick ink switching, Undo, and Exit focus one click away.
 */
@Composable
internal fun DesktopFocusModePill(
    state: DesktopShellState,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val current = state.tools.current
    val canUndo = state.active?.canUndo == true
    Row(
        modifier = modifier
            .padding(top = 12.dp)
            .clip(shape)
            .background(DesktopTheme.glass)
            .border(1.dp, DesktopTheme.hairline, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopTextAction("Pen", { state.selectTool(DesktopTool.PEN) }, picked = current == DesktopTool.PEN, minHeight = 30.dp)
        DesktopTextAction("Highlighter", { state.selectTool(DesktopTool.HIGHLIGHTER) }, picked = current == DesktopTool.HIGHLIGHTER, minHeight = 30.dp)
        DesktopTextAction("Eraser", { state.selectTool(DesktopTool.ERASER) }, picked = current == DesktopTool.ERASER, minHeight = 30.dp)
        DesktopTextAction("Select", { state.selectTool(DesktopTool.MARQUEE) }, picked = current == DesktopTool.MARQUEE, minHeight = 30.dp)
        DesktopTextAction("Undo", { state.apply(ShellCommand.UNDO) }, enabled = canUndo, minHeight = 30.dp)
        DesktopTextAction("Exit focus", { state.prefs.chooseFocusMode(false) }, minHeight = 30.dp)
    }
}
