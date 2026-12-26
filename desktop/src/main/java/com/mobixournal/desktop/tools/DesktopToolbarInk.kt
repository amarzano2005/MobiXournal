package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
 * three horizontal stroke-width icons (pt values in tooltips), a flat iconographic
 * line-style dropdown popover, colour swatches (active = square), eyedropper, and custom colour.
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
    val barStrokes = if (isHighlighter) HIGHLIGHTER_BAR_STROKES else PEN_BAR_STROKES
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        widths.forEachIndexed { idx, w ->
            val active = abs(ink.width - w) < 0.05f
            val label = WIDTH_TIER_LABELS.getOrElse(idx) { "Width" }
            val barStroke = barStrokes.getOrElse(idx) { barStrokes.last() }
            ThicknessBarButton(
                label = label,
                widthPt = w,
                barStrokeDp = barStroke,
                active = active,
                onClick = { actions.onWidth(w) },
            )
        }
        if (!isHighlighter) {
            Spacer(Modifier.width(5.dp))
            LineStyleToolbarButton(
                selected = ink.lineStyle,
                onSelect = actions.onLineStyle,
            )
        }
        Spacer(Modifier.width(7.dp))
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
private fun ThicknessBarButton(
    label: String,
    widthPt: Float,
    barStrokeDp: Dp,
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
    val strokeColor = if (active) DesktopTheme.accent else DesktopTheme.chromeInk
    val formatted = String.format(Locale.ROOT, "%.1f pt", widthPt)
    Box {
        Box(
            Modifier
                .size(TOOLBAR_BUTTON_SIZE)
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
                .semantics { contentDescription = "Stroke width $formatted" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(width = 16.dp, height = 14.dp)) {
                val inset = 2.dp.toPx()
                drawLine(
                    color = strokeColor,
                    start = Offset(inset, size.height / 2f),
                    end = Offset(size.width - inset, size.height / 2f),
                    strokeWidth = barStrokeDp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        DesktopTooltip(label = "$label \u2014 $formatted", visible = hovered)
    }
}

@Composable
internal fun LineStyleToolbarButton(
    selected: LineStyle,
    onSelect: (LineStyle) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val fill = when {
        open -> DesktopTheme.recessed
        hovered -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val borderColor = when {
        open -> DesktopTheme.border
        hovered -> DesktopTheme.borderSubtle
        else -> Color.Transparent
    }
    val currentLabel = lineStyleLabel(selected)
    Box {
        Row(
            Modifier
                .height(TOOLBAR_BUTTON_SIZE)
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
                ) {
                    if (open) open = false else if (guard.mayOpen(Unit)) open = true
                }
                .semantics { contentDescription = "Line style: $currentLabel" }
                .padding(start = 7.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(width = 22.dp, height = 12.dp)) {
                drawLineStylePreview(selected, if (open) DesktopTheme.accent else DesktopTheme.chromeInk)
            }
            Spacer(Modifier.width(4.dp))
            ToolbarSlotChevron(active = open)
        }
        DesktopTooltip(label = "Line style: $currentLabel", visible = hovered && !open)
        if (open) {
            LineStylePopover(
                selected = selected,
                onSelect = {
                    onSelect(it)
                    open = false
                },
                onDismiss = {
                    guard.closed(Unit)
                    open = false
                },
            )
        }
    }
}

@Composable
private fun LineStylePopover(
    selected: LineStyle,
    onSelect: (LineStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = rememberToolbarPopupProvider()
    GlassPopup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = FloatingSurface,
    ) {
        Column(
            Modifier
                .width(142.dp)
                .glassSurface()
                .padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            LineStyle.entries.forEach { style ->
                val picked = style == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(DesktopTheme.popupRowShape)
                        .background(
                            if (picked) DesktopTheme.activeSlot else Color.Transparent,
                            DesktopTheme.popupRowShape,
                        )
                        .border(
                            1.dp,
                            if (picked) DesktopTheme.accent else Color.Transparent,
                            DesktopTheme.popupRowShape,
                        )
                        .hoverFill(DesktopTheme.popupRowShape, active = picked)
                        .clickable { onSelect(style) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(width = 26.dp, height = 12.dp)) {
                        drawLineStylePreview(style, if (picked) DesktopTheme.accent else DesktopTheme.chromeInk)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = lineStyleLabel(style),
                        color = DesktopTheme.ink,
                        style = DesktopTheme.label,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawLineStylePreview(style: LineStyle, color: Color) {
    val pathEffect = when (style) {
        LineStyle.PLAIN -> null
        LineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()), 0f)
        LineStyle.DASH_DOT -> PathEffect.dashPathEffect(
            floatArrayOf(5.dp.toPx(), 2.5.dp.toPx(), 1.2.dp.toPx(), 2.5.dp.toPx()),
            0f,
        )
        LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1.2.dp.toPx(), 3.dp.toPx()), 0f)
    }
    val inset = 1.5.dp.toPx()
    drawLine(
        color = color,
        start = Offset(inset, size.height / 2f),
        end = Offset(size.width - inset, size.height / 2f),
        strokeWidth = 1.8.dp.toPx(),
        cap = StrokeCap.Round,
        pathEffect = pathEffect,
    )
}

private val WIDTH_TIER_LABELS = listOf("Fine", "Medium", "Thick")
private val PEN_BAR_STROKES = listOf(1.4.dp, 2.6.dp, 4.1.dp)
private val HIGHLIGHTER_BAR_STROKES = listOf(1.8.dp, 3.1.dp, 4.6.dp)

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
