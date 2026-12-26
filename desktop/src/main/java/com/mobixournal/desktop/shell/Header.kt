package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.bandSurface

/** Flush editor document tab bar height (Hierarchy B, below the 2-row toolbar). */
internal val TAB_BAR_HEIGHT = 28.dp

/** Horizontal padding at the outer edges of the header / tab bar. */
internal val HEADER_EDGE = 8.dp

/** Spacing between adjacent commands within a group. */
internal val HEADER_ITEM_GAP = 4.dp

/** Spacing either side of a group dividing hairline. */
internal val HEADER_GROUP_GAP = 8.dp

/** Shared compact command box size retained for shell/inspector controls. */
internal val HEADER_CONTROL = DesignTokens.DESKTOP_HEADER_BUTTON_DP.dp

/** Glyph size inside a compact header control. */
internal val HEADER_GLYPH = 16.dp

/**
 * Classic GTK3 document tab strip band, positioned beneath the 2-row toolbar and shown only when a
 * document is open.
 */
@Composable
internal fun Header(
    tabs: DesktopTabs,
    onActivate: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onNew: () -> Unit,
    saving: Boolean = false,
    onCloseOthers: (Int) -> Unit = {},
    onSaveTab: (Int) -> Unit = {},
    onSaveAsTab: (Int) -> Unit = {},
    onExportPdfTab: (Int) -> Unit = {},
) {
    val bottomBorder = DesktopTheme.border
    Row(
        Modifier
            .fillMaxWidth()
            .height(TAB_BAR_HEIGHT)
            .bandSurface(DesktopTheme.sidebarBand)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRect(bottomBorder, Offset(0f, size.height - stroke), Size(size.width, stroke))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabStrip(
            tabs = tabs,
            onActivate = onActivate,
            onClose = onClose,
            onMove = onMove,
            onNew = onNew,
            modifier = Modifier.weight(1f),
            onCloseOthers = onCloseOthers,
            onSaveTab = onSaveTab,
            onSaveAsTab = onSaveAsTab,
            onExportPdfTab = onExportPdfTab,
        )
        if (saving) {
            val turn = rememberSavingTurn(true)
            Spacer(Modifier.width(HEADER_ITEM_GAP))
            Canvas(Modifier.size(HEADER_GLYPH)) {
                drawSavingArc(DesktopTheme.accent, turn.value)
            }
            Spacer(Modifier.width(HEADER_EDGE))
        }
    }
}
