package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.mobixournal.desktop.settings.DesktopTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dedicated eraser-size controls shown on the desktop toolbar (and Focus Deck) whenever either
 * eraser tool is active: three icon-only `26 × 26 dp` hollow-circle buttons matching
 * `ThicknessBarButton` — solid rings for partial erasing, dashed rings for whole-stroke erasing.
 * Exact point diameters live in tooltips; right-clicking a slot opens an inline popover to adjust it.
 */
@Composable
internal fun DesktopToolbarEraser(
    eraserWidth: Float,
    eraserWidths: List<Float>,
    onWidth: (Float) -> Unit,
    onRedefineSlot: (Int, Float) -> Unit,
    modifier: Modifier = Modifier,
    isWhole: Boolean = false,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        eraserWidths.forEachIndexed { idx, diameterPt ->
            EraserSizeDotButton(
                index = idx,
                label = PenPalette.WIDTH_LABELS.getOrElse(idx) { "${idx + 1}" },
                tierName = WIDTH_TIER_LABELS.getOrElse(idx) { "Size" },
                diameterPt = diameterPt,
                active = abs(eraserWidth - diameterPt) < 0.05f,
                isWhole = isWhole,
                onClick = { onWidth(diameterPt) },
                onRedefine = { newPt -> onRedefineSlot(idx, newPt) },
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun EraserSizeDotButton(
    index: Int,
    label: String,
    tierName: String,
    diameterPt: Float,
    active: Boolean,
    isWhole: Boolean = false,
    onClick: () -> Unit,
    onRedefine: (Float) -> Unit,
) {
    var editOpen by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val fill = when {
        active || editOpen -> DesktopTheme.recessed
        hovered -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val borderColor = when {
        active || editOpen -> DesktopTheme.border
        hovered -> DesktopTheme.borderSubtle
        else -> Color.Transparent
    }
    val strokeColor = if (active || editOpen) DesktopTheme.accent else DesktopTheme.chromeInk
    val formatted = formatEraserPt(diameterPt)

    Box {
        Box(
            Modifier
                .size(TOOLBAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(1.dp, borderColor, DesktopTheme.controlShape)
                    } else Modifier,
                )
                .onPointerEvent(PointerEventType.Press) { event ->
                    val change = event.changes.firstOrNull() ?: return@onPointerEvent
                    if (event.buttons.isSecondaryPressed) {
                        change.consume()
                        if (editOpen) editOpen = false else if (guard.mayOpen(Unit)) editOpen = true
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = "Eraser size $label, $formatted pt" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                val radiusPx = when (index) {
                    0 -> 2.8.dp
                    1 -> 4.8.dp
                    else -> 6.8.dp
                }.toPx()
                val dash = if (isWhole) {
                    PathEffect.dashPathEffect(
                        if (index == 0) floatArrayOf(2.2.dp.toPx(), 1.8.dp.toPx())
                        else floatArrayOf(3.0.dp.toPx(), 2.0.dp.toPx()),
                    )
                } else null
                drawCircle(
                    color = strokeColor,
                    radius = radiusPx,
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash),
                )
            }
        }
        DesktopTooltip(
            label = "$tierName \u2014 $formatted pt \u00b7 Right-click to adjust",
            visible = hovered && !editOpen,
        )
        if (editOpen) {
            EraserSlotPopover(
                label = label,
                initial = diameterPt,
                onConfirm = { newPt ->
                    onRedefine(newPt)
                    guard.closed(Unit)
                    editOpen = false
                },
                onDismiss = {
                    guard.closed(Unit)
                    editOpen = false
                },
            )
        }
    }
}

@Composable
private fun EraserSlotPopover(
    label: String,
    initial: Float,
    onConfirm: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val minPt = PenPalette.ERASER_WIDTH_MIN
    val maxPt = PenPalette.ERASER_WIDTH_MAX
    var value by remember(initial) { mutableStateOf(initial.coerceIn(minPt, maxPt)) }
    var text by remember(initial) { mutableStateOf(formatEraserPt(value)) }
    fun setValue(pt: Float) {
        value = pt.coerceIn(minPt, maxPt)
        text = formatEraserPt(value)
    }
    val provider = rememberToolbarPopupProvider()
    GlassPopup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = FloatingSurface,
    ) {
        Column(
            Modifier.width(216.dp).glassSurface().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Eraser slot $label diameter", color = DesktopTheme.ink, style = DesktopTheme.label)
            EraserSlotInputRow(
                text = text,
                onTextChange = { entered ->
                    text = entered
                    entered.toFloatOrNull()?.let { value = it.coerceIn(minPt, maxPt) }
                },
                onNudge = { delta -> setValue((value + delta).roundToInt().toFloat()) },
            )
            Slider(
                value = value,
                onValueChange = { setValue(it) },
                valueRange = minPt..maxPt,
                colors = SliderDefaults.colors(
                    thumbColor = DesktopTheme.accent,
                    activeTrackColor = DesktopTheme.accent,
                    inactiveTrackColor = DesktopTheme.borderStrong,
                ),
            )
            EraserSlotActions(onCancel = onDismiss, onConfirm = { onConfirm(value) })
        }
    }
}

@Composable
private fun EraserSlotInputRow(
    text: String,
    onTextChange: (String) -> Unit,
    onNudge: (Float) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DesktopIconButton("Smaller", { onNudge(-1f) }, size = 24.dp) {
            Text("\u2212", color = DesktopTheme.chromeInk, style = DesktopTheme.label)
        }
        Row(
            Modifier
                .weight(1f)
                .height(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.recessed, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = DesktopTheme.numeric.copy(color = DesktopTheme.ink),
                cursorBrush = SolidColor(DesktopTheme.accent),
                modifier = Modifier.weight(1f),
            )
            Text("pt", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
        }
        DesktopIconButton("Larger", { onNudge(1f) }, size = 24.dp) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.ADD, DesktopTheme.chromeInk)
            }
        }
    }
}

@Composable
private fun EraserSlotActions(onCancel: () -> Unit, onConfirm: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopTextAction(
            label = "Cancel",
            onClick = onCancel,
            minHeight = 28.dp,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        )
        Spacer(Modifier.width(4.dp))
        DesktopTextAction(
            label = "Set",
            onClick = onConfirm,
            tone = DesktopTheme.accent,
            minHeight = 28.dp,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun formatEraserPt(pt: Float): String =
    String.format(Locale.US, "%.1f", pt).trimEnd('0').trimEnd('.')

@Composable
internal fun FocusEraserChipButton(
    state: com.mobixournal.desktop.shell.DesktopShellState,
    dock: com.mobixournal.desktop.settings.FocusDeckDock,
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val provider = com.mobixournal.desktop.shell.rememberFocusPopupProvider(dock)
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val isWhole = state.tools.current == DesktopTool.ERASER_WHOLE
    val strokeColor = if (open) DesktopTheme.accent else DesktopTheme.chromeInk
    val formatted = formatEraserPt(state.eraserWidth)
    Box {
        Box(
            Modifier
                .size(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(
                    when { open -> DesktopTheme.recessed; hovered -> DesktopTheme.hoverSlot; else -> Color.Transparent },
                    DesktopTheme.controlShape,
                )
                .border(1.dp, if (open) DesktopTheme.border else Color.Transparent, DesktopTheme.controlShape)
                .clickable(interactionSource = interactions, indication = null, role = Role.Button) {
                    if (open) open = false else if (guard.mayOpen(Unit)) open = true
                }
                .semantics { contentDescription = "Eraser size" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                val dash = if (isWhole) PathEffect.dashPathEffect(floatArrayOf(3.0.dp.toPx(), 2.0.dp.toPx())) else null
                drawCircle(
                    color = strokeColor,
                    radius = 5.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash),
                )
            }
        }
        DesktopTooltip(label = "Eraser size \u2014 $formatted pt", visible = hovered && !open)
        if (open) {
            com.mobixournal.desktop.shell.FocusPopupList(provider, { guard.closed(Unit); open = false }, minWidth = 112.dp) {
                Text("Eraser size", color = DesktopTheme.inkMuted, style = DesktopTheme.label, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                DesktopToolbarEraser(
                    eraserWidth = state.eraserWidth,
                    eraserWidths = state.eraserWidths,
                    onWidth = { state.pickWidth(it); open = false },
                    onRedefineSlot = state::redefineEraserSlot,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    isWhole = isWhole,
                )
            }
        }
    }
}
