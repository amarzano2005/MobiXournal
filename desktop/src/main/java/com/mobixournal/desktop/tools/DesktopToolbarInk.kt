package com.mobixournal.desktop.tools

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.PaletteCodec
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.model.LineStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Classic GTK3 / Xournal++ right half of Toolbar Row 2 for drawing tools:
 * thickness dot presets, tabular pt readout, line style combo, circular color dots
 * (active = square), eyedropper, and custom color trigger.
 */
@Composable
internal fun DesktopToolbarInk(
    tool: DesktopTool,
    ink: DesktopInk,
    palette: List<Int>,
    actions: InkActions,
    modifier: Modifier = Modifier,
) {
    val isHighlighter = tool == DesktopTool.HIGHLIGHTER
    val widths = if (isHighlighter) PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS else PenPalette.DEFAULT_WIDTHS
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        widths.forEachIndexed { idx, w ->
            val active = abs(ink.width - w) < 0.05f
            val dotDp = (5 + idx * 3).coerceAtMost(14).dp
            ThicknessDotButton(
                widthPt = w,
                dotSize = dotDp,
                active = active,
                onClick = { actions.onWidth(w) },
            )
        }
        Text(
            text = String.format(Locale.ROOT, "%.1f pt", ink.width),
            color = DesktopTheme.inkSecondary,
            style = DesktopTheme.numeric,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 3.dp),
        )
        if (!isHighlighter) {
            DesktopComboBox(
                options = LineStyle.entries,
                selected = ink.lineStyle,
                optionLabel = ::lineStyleLabel,
                onSelect = actions.onLineStyle,
                height = 24.dp,
                minMenuWidth = 108.dp,
                maxMenuWidth = 140.dp,
            )
        }
        ToolbarSep()
        palette.forEachIndexed { index, argb ->
            ToolbarColorDot(
                argb = argb,
                active = argb == ink.colour,
                onPick = { actions.onColour(argb) },
                onEdit = { actions.onEditSwatch(index) },
            )
        }
        DesktopIconButton(
            description = "Pick colour from page",
            onClick = actions.onEyedropper,
            size = 24.dp,
            shortcut = "I",
        ) {
            Canvas(Modifier.size(14.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.EYEDROPPER, DesktopTheme.chromeInk)
            }
        }
        DesktopIconButton(
            description = "Custom colour",
            onClick = actions.onAddColour,
            size = 24.dp,
        ) {
            Canvas(Modifier.size(13.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.ADD, DesktopTheme.chromeInk)
            }
        }
    }
}

@Composable
private fun ThicknessDotButton(
    widthPt: Float,
    dotSize: androidx.compose.ui.unit.Dp,
    active: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val fill = when {
        active -> DesktopTheme.recessed
        hovered -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val borderColor = when {
        active -> DesktopTheme.border
        hovered -> DesktopTheme.borderSubtle
        else -> Color.Transparent
    }
    val label = String.format(Locale.ROOT, "%.1f pt", widthPt)
    Box {
        Box(
            Modifier
                .size(24.dp)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(1.dp, borderColor, DesktopTheme.controlShape)
                    } else {
                        Modifier
                    },
                )
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = "Stroke width $label" },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(if (active) DesktopTheme.accent else DesktopTheme.ink),
            )
        }
        DesktopTooltip(label = "Width $label", visible = hovered)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ToolbarColorDot(
    argb: Int,
    active: Boolean,
    onPick: () -> Unit,
    onEdit: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val hex = remember(argb) { PaletteCodec.hex(argb) }
    val shape = if (active) DesktopTheme.controlShape else CircleShape
    val boxSize = if (active) 17.dp else 14.dp
    val borderColor = if (active) DesktopTheme.ink else DesktopTheme.borderStrong
    val borderWidth = if (active) 1.5.dp else 1.dp

    Box(Modifier.size(21.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(boxSize)
                .clip(shape)
                .background(Color(argb), shape)
                .border(borderWidth, borderColor, shape)
                .onPointerEvent(PointerEventType.Press) { event ->
                    val change = event.changes.firstOrNull() ?: return@onPointerEvent
                    if (event.buttons.isSecondaryPressed) {
                        change.consume()
                        onEdit()
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onPick,
                )
                .semantics { contentDescription = "Colour $hex" },
        )
        DesktopTooltip(label = "$hex · Right-click to edit", visible = hovered)
    }
}

private fun lineStyleLabel(style: LineStyle): String = when (style) {
    LineStyle.PLAIN -> "Solid"
    LineStyle.DASHED -> "Dashed"
    LineStyle.DASH_DOT -> "Dash-dot"
    LineStyle.DOTTED -> "Dotted"
}
