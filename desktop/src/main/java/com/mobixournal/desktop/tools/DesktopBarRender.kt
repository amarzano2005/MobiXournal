package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.settings.BarToolItem
import com.mobixournal.desktop.settings.DesktopFocusState
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.FocusDeckDock
import com.mobixournal.desktop.settings.FocusDeckStyle
import com.mobixournal.desktop.settings.ToolbarLayout

/** Shared symbolic glyph renderer for [BarToolItem] across Settings customizer, Main toolbar, and Focus deck. */
internal fun DrawScope.drawBarToolItemGlyph(item: BarToolItem, color: Color) {
    when (item) {
        BarToolItem.PEN -> drawToolGlyph(DesktopTool.PEN.glyph, color)
        BarToolItem.HIGHLIGHTER -> drawToolGlyph(DesktopTool.HIGHLIGHTER.glyph, color)
        BarToolItem.ERASER_GROUP -> drawToolGlyph(DesktopTool.ERASER.glyph, color)
        BarToolItem.TEXT_GROUP -> drawToolGlyph(DesktopTool.TEXT.glyph, color)
        BarToolItem.TEXT_ONLY -> drawToolGlyph(DesktopTool.TEXT.glyph, color)
        BarToolItem.FORMULA -> drawToolGlyph(DesktopTool.MATH.glyph, color)
        BarToolItem.LINES_GROUP -> drawToolGlyph(DesktopTool.LINE.glyph, color)
        BarToolItem.SHAPES_GROUP -> drawToolGlyph(DesktopTool.RECTANGLE.glyph, color)
        BarToolItem.IMAGE -> drawDesktopChromeGlyph(DesktopChromeGlyph.PICTURE, color)
        BarToolItem.STEM_GROUP -> drawToolGlyph(DesktopTool.PLOT.glyph, color)
        BarToolItem.AXES -> drawToolGlyph(DesktopTool.AXES.glyph, color)
        BarToolItem.PLOT -> drawToolGlyph(DesktopTool.PLOT.glyph, color)
        BarToolItem.TABLE -> drawToolGlyph(DesktopTool.TABLE.glyph, color)
        BarToolItem.CIRCUITS_GROUP -> drawToolGlyph(DesktopTool.CIRCUIT.glyph, color)
        BarToolItem.SELECT_GROUP -> drawToolGlyph(DesktopTool.MARQUEE.glyph, color)
        BarToolItem.HAND -> drawToolGlyph(DesktopTool.HAND.glyph, color)
        BarToolItem.VERTICAL_SPACE -> drawToolGlyph(DesktopTool.VERTICAL_SPACE.glyph, color)
        BarToolItem.GUIDES_GROUP -> drawToolGlyph(DesktopTool.SETSQUARE.glyph, color)
        BarToolItem.DIVIDER -> Unit
    }
}

/** Triggers [onTrigger] on unconsumed right-click press so child swatches keep their own context menu. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.onSecondaryClick(onTrigger: () -> Unit): Modifier =
    onPointerEvent(PointerEventType.Press) { event ->
        val change = event.changes.firstOrNull() ?: return@onPointerEvent
        if (event.buttons.isSecondaryPressed && !change.isConsumed) {
            change.consume()
            onTrigger()
        }
    }

/** Right-click A1 context menu for the desktop Main toolbar. */
@Composable
internal fun ToolbarContextMenu(
    layout: ToolbarLayout,
    onChooseLayout: (ToolbarLayout) -> Unit,
    onCustomize: () -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = rememberToolbarPopupProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier.width(196.dp).glassSurface().padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            BarContextRow("2-row Classic", layout == ToolbarLayout.TWO_ROW) {
                onChooseLayout(ToolbarLayout.TWO_ROW); onDismiss()
            }
            BarContextRow("1-row Compact", layout == ToolbarLayout.ONE_ROW) {
                onChooseLayout(ToolbarLayout.ONE_ROW); onDismiss()
            }
            BarContextDivider()
            BarContextRow("Customize toolbar\u2026", active = false) {
                onDismiss(); onCustomize()
            }
        }
    }
}

/** Right-click A1 context menu for the floating desktop Focus deck. */
@Composable
internal fun FocusDeckContextMenu(
    focus: DesktopFocusState,
    dock: FocusDeckDock,
    onCollapse: () -> Unit,
    onCustomize: () -> Unit,
    onExit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val provider = remember(density, dock) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { 6.dp.roundToPx() },
            marginPx = with(density) { 8.dp.roundToPx() },
            preferRight = dock.isVertical,
        )
    }
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = FloatingSurface) {
        Column(
            Modifier.width(196.dp).glassSurface().padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                "Dock",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
            FocusDeckDock.entries.forEach { edge ->
                BarContextRow(edge.label, focus.dock == edge) {
                    focus.chooseDock(edge); onDismiss()
                }
            }
            BarContextDivider()
            Text(
                "Ink controls",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
            FocusDeckStyle.entries.forEach { style ->
                BarContextRow(style.label, focus.style == style) {
                    focus.chooseStyle(style); onDismiss()
                }
            }
            BarContextDivider()
            BarContextRow("Collapse deck", active = false) { onDismiss(); onCollapse() }
            BarContextRow("Customize Focus deck\u2026", active = false) { onDismiss(); onCustomize() }
            BarContextRow("Exit focus mode", active = false) { onDismiss(); onExit() }
        }
    }
}

@Composable
private fun BarContextRow(label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(DesktopTheme.popupRowHeight)
            .clip(DesktopTheme.popupRowShape)
            .hoverFill(DesktopTheme.popupRowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(14.dp), contentAlignment = Alignment.CenterStart) {
            if (active) {
                Canvas(Modifier.size(10.dp)) {
                    drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent)
                }
            }
        }
        Text(
            text = label,
            color = if (active) DesktopTheme.accent else DesktopTheme.ink,
            style = DesktopTheme.label,
            maxLines = 1,
        )
    }
}

@Composable
private fun BarContextDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .height(1.dp)
            .background(DesktopTheme.toolbarSep),
    )
}
