package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.hoverFill

/**
 * Shared Classic GTK3 menu row, divider, and metrics used by the menu bar, tab context menu, and
 * page menu. The legacy hamburger `HeaderMenu` / `MenuPanel` were purged.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun MenuRow(
    label: String,
    glyph: ChromeGlyph? = null,
    enabled: Boolean = true,
    shortcut: String? = null,
    iconTone: Color? = null,
    highlighted: Boolean = false,
    onHover: (() -> Unit)? = null,
    onClick: () -> Unit,
    icon: (@Composable () -> Unit)? = null,
) {
    val ink = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted
    val hoverMod = if (onHover != null) {
        Modifier.onPointerEvent(PointerEventType.Enter) {
            if (enabled) onHover()
        }
    } else {
        Modifier.hoverFill(RectangleShape)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(MenuMetrics.rowHeight)
            .then(
                if (highlighted && enabled) Modifier.background(DesktopTheme.hoverSlot, RectangleShape)
                else Modifier,
            )
            .then(hoverMod)
            .pointerInput(label, enabled) { if (enabled) detectTapGestures { onClick() } }
            .padding(horizontal = MenuMetrics.rowInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            glyph != null -> Canvas(Modifier.size(MenuMetrics.glyph)) {
                drawChromeGlyph(glyph, if (enabled) iconTone ?: DesktopTheme.ink else DesktopTheme.inkMuted)
            }
            icon != null -> icon()
            else -> Spacer(Modifier.size(MenuMetrics.glyph))
        }
        Spacer(Modifier.width(MenuMetrics.glyphGap))
        Text(
            label,
            color = ink,
            style = DesktopTheme.body,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (shortcut != null) {
            Text(shortcut, color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
        }
    }
}

/** Crisp 1 dp menu separator flush with adjacent rows. */
@Composable
internal fun MenuDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
}

/** Shared geometry constants for desktop popup menus. */
internal object MenuMetrics {
    val width = 272.dp
    val inset = 0.dp
    val rowInset = 12.dp
    val rowHeight = 28.dp
    val glyph = 16.dp
    val glyphGap = 8.dp
    val dividerAir = 0.dp
    val dividerHeight = 1.dp
}
