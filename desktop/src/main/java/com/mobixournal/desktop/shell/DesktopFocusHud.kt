package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.zoomPercentOfWidthFit
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.pointerBarrier

/** Hide the redundant `1 / 1` counter and navigation chevrons on single-page documents. */
internal fun focusHudShowsPages(pageCount: Int): Boolean = pageCount > 1

/**
 * Compact bottom-right micro-HUD shown during Focus mode (when `window.focusShowHud` is enabled).
 * Shows page navigation on multi-page notebooks, quick add-page, and a clickable zoom reset readout.
 */
@Composable
internal fun DesktopFocusHud(
    state: DesktopShellState,
    tab: DesktopTab,
    modifier: Modifier = Modifier,
) {
    val canManage = !tab.document.readOnly
    val zoomPct = zoomPercentOfWidthFit(tab.viewport.zoom, tab.widthFitZoom)
    Row(
        modifier = modifier
            .height(28.dp)
            .then(pointerBarrier())
            .clip(DesktopTheme.surfaceShape)
            .background(DesktopTheme.popupSurface, DesktopTheme.surfaceShape)
            .border(1.dp, DesktopTheme.border, DesktopTheme.surfaceShape)
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        if (focusHudShowsPages(tab.pageCount)) {
            DesktopIconButton(
                description = "Previous page",
                onClick = { selectPage(tab, tab.page - 1) },
                size = 22.dp,
                enabled = tab.page > 0,
                shortcut = "PageUp",
            ) {
                Canvas(Modifier.size(11.dp)) {
                    drawDesktopChromeGlyph(
                        DesktopChromeGlyph.CHEVRON_LEFT,
                        if (tab.page > 0) DesktopTheme.chromeInk else DesktopTheme.inkMuted,
                    )
                }
            }
            Text(
                text = "${tab.page + 1} / ${tab.pageCount}",
                color = DesktopTheme.ink,
                style = DesktopTheme.numeric,
                modifier = Modifier.padding(horizontal = 5.dp),
            )
            DesktopIconButton(
                description = "Next page",
                onClick = { selectPage(tab, tab.page + 1) },
                size = 22.dp,
                enabled = tab.page < tab.pageCount - 1,
                shortcut = "PageDown",
            ) {
                Canvas(Modifier.size(11.dp)) {
                    drawDesktopChromeGlyph(
                        DesktopChromeGlyph.CHEVRON_RIGHT,
                        if (tab.page < tab.pageCount - 1) DesktopTheme.chromeInk else DesktopTheme.inkMuted,
                    )
                }
            }
        }
        DesktopIconButton(
            description = "Add page",
            onClick = { state.insertPageAt(tab.page, before = false) },
            size = 22.dp,
            enabled = canManage,
        ) {
            Canvas(Modifier.size(11.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.ADD,
                    if (canManage) DesktopTheme.chromeInk else DesktopTheme.inkMuted,
                )
            }
        }
        Box(
            Modifier
                .padding(horizontal = 3.dp)
                .width(1.dp)
                .height(14.dp)
                .background(DesktopTheme.toolbarSep),
        )
        FocusHudZoomButton(zoomPct) { state.apply(ShellCommand.FIT_WIDTH) }
    }
}

@Composable
private fun FocusHudZoomButton(zoomPct: Int, onResetZoom: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box {
        Box(
            Modifier
                .height(22.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered) DesktopTheme.hoverSlot else DesktopTheme.popupSurface.copy(alpha = 0f))
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onResetZoom,
                )
                .padding(horizontal = 6.dp)
                .semantics { contentDescription = "Reset zoom to fit width ($zoomPct%)" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${zoomPct.coerceAtLeast(1)}%",
                color = if (hovered) DesktopTheme.accent else DesktopTheme.ink,
                style = DesktopTheme.numeric,
            )
        }
        DesktopTooltip(label = "Reset zoom (Fit width)", shortcut = "Ctrl+1", visible = hovered)
    }
}
