package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ColorPickerRules
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.LineStyle
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.glassControlBorder
import com.mobixournal.ui.theme.rememberPopupPanelColor
import kotlin.math.roundToInt

/** Trigger appearance variants for [InspectorColorSlot]. */
enum class ColorSlotVariant {
    Well,
    CompactChip,
    EquationDot,
}

/**
 * Canonical Android unified colour popover content (`MobixColorPopover`):
 * header (`Your palette` + `#RRGGBB`), optional `None`, live user palette swatches (long-press
 * edits/removes), **Eyedropper**, **`+` Custom** (via [LocalColorPickerHost]), optional inline
 * **Opacity** slider, and optional 4-way [LineStyleGlyphRow].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MobixColorPopoverContent(
    current: Int?,
    spec: ColorSlotSpec = ColorSlotSpec.PEN_INK,
    onPick: (Int) -> Unit,
    onClear: (() -> Unit)? = null,
    lineStyle: LineStyle? = null,
    onPickLineStyle: ((LineStyle) -> Unit)? = null,
    onDismiss: () -> Unit = {},
    showHeader: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val host = LocalColorPickerHost.current
    val eyedropper = LocalEyedropperLauncher.current
    val palette = host?.paletteFor(spec.paletteSource).orEmpty()
    val activeAlpha = current?.let { (it ushr 24) and 0xFF }?.takeIf { it in 1..255 } ?: spec.defaultAlpha
    val dark = chromeIsDark()
    val scheme = MaterialTheme.colorScheme
    val hexReadout = if (current == null) "None" else argbToHex(current)

    Column(
        modifier = modifier.width(248.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showHeader) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Your palette", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                Text(hexReadout, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
        PopoverSwatchGrid(
            palette = palette,
            current = current,
            spec = spec,
            activeAlpha = activeAlpha,
            host = host,
            eyedropper = eyedropper,
            onPick = onPick,
            onClear = onClear,
            onDismiss = onDismiss,
        )
        if (spec.allowOpacity) {
            PopoverOpacitySlider(
                argb = current ?: PenPalette.BLACK,
                alphaByte = activeAlpha,
                enabled = current != null,
                dark = dark,
            ) { nextAlpha ->
                val base = current ?: return@PopoverOpacitySlider
                onPick(ColorPickerRules.withAlphaByte(base, nextAlpha))
            }
        }
        if (spec.allowLineStyle && onPickLineStyle != null) {
            LineStyleGlyphRow(
                lineStyle = lineStyle,
                onLineStyle = { style ->
                    onPickLineStyle(style)
                    if (!spec.allowOpacity) onDismiss()
                },
                equalWidth = true,
            )
        }
        val showDone = spec.allowOpacity || (spec.allowLineStyle && onPickLineStyle != null)
        if (host != null || showDone) {
            PopoverFooter(showHint = host != null, showDone = showDone, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun PopoverFooter(showHint: Boolean, showDone: Boolean, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showHint) {
            Text(
                "Long-press swatch to edit",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (showDone) {
            Spacer(Modifier.width(8.dp))
            val doneShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(doneShape)
                    .background(scheme.primaryContainer)
                    .glassControlBorder(doneShape, selected = true)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Done",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = scheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PopoverSwatchGrid(
    palette: List<Int>,
    current: Int?,
    spec: ColorSlotSpec,
    activeAlpha: Int,
    host: AndroidColorPickerState?,
    eyedropper: ((onPicked: (Int) -> Unit, onCancel: () -> Unit) -> Unit)?,
    onPick: (Int) -> Unit,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (spec.allowNone && onClear != null) {
            ClearSwatchCircle(selected = current == null) { onClear(); onDismiss() }
        }
        palette.forEachIndexed { index, swatch ->
            val selected = current != null && (swatch and 0xFFFFFF) == (current and 0xFFFFFF)
            ColorSwatch(
                color = swatch,
                selected = selected,
                onClick = {
                    val out = if (spec.allowOpacity) ColorPickerRules.withAlphaByte(swatch, activeAlpha) else swatch
                    onPick(out)
                    if (!spec.allowOpacity && !spec.allowLineStyle) onDismiss()
                },
                onLongClick = host?.let { h ->
                    {
                        onDismiss()
                        h.openEditSwatch(index, spec.paletteSource)
                    }
                },
                compact = true,
            )
        }
        if (eyedropper != null) {
            ColorSwatch(
                color = null,
                selected = false,
                eyedropper = true,
                compact = true,
                onClick = {
                    onDismiss()
                    eyedropper(
                        { sampled ->
                            val out = if (spec.allowOpacity) ColorPickerRules.withAlphaByte(sampled, activeAlpha) else sampled
                            onPick(out)
                        },
                        {},
                    )
                },
            )
        }
        if (host != null) {
            ColorSwatch(
                color = null,
                selected = false,
                add = true,
                compact = true,
                onClick = {
                    onDismiss()
                    host.open(
                        AndroidColorPickerRequest(
                            title = "Pick colour",
                            initialArgb = current ?: PenPalette.BLACK,
                            spec = spec,
                            onApply = { picked, _ -> onPick(picked) },
                        ),
                    )
                },
            )
        }
    }
}

/** Unified trigger + anchored frosted-glass [MobixColorPopoverContent] for living inspectors. */
@Composable
fun InspectorColorSlot(
    current: Int?,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    variant: ColorSlotVariant = ColorSlotVariant.Well,
    spec: ColorSlotSpec = ColorSlotSpec.PEN_INK,
    onClear: (() -> Unit)? = null,
    lineStyle: LineStyle? = null,
    onPickLineStyle: ((LineStyle) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val fill = rememberPopupPanelColor()
    Box(modifier = modifier) {
        when (variant) {
            ColorSlotVariant.Well -> ColorSlotWellTrigger(label, current, spec, open) { open = true }
            ColorSlotVariant.CompactChip -> ColorSlotCompactTrigger(current, open) { open = true }
            ColorSlotVariant.EquationDot -> ColorSlotDotTrigger(current ?: PenPalette.BLACK, open) { open = true }
        }
        ToolbarMenu(expanded = open, onDismissRequest = { open = false }, tight = true, fill = fill) {
            MobixColorPopoverContent(
                current = current,
                spec = spec,
                onPick = onPick,
                onClear = onClear,
                lineStyle = lineStyle,
                onPickLineStyle = onPickLineStyle,
                onDismiss = { open = false },
            )
        }
    }
}

@Composable
private fun ColorSlotWellTrigger(
    label: String?,
    current: Int?,
    spec: ColorSlotSpec,
    active: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val valueText = if (spec.allowOpacity && current != null) {
        val pct = ((((current ushr 24) and 0xFF) / 255f) * 100f).roundToInt()
        "${ColorPickerRules.colorDisplayLabel(current)} · $pct%"
    } else ColorPickerRules.colorDisplayLabel(current)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(shape)
            .background(scheme.surfaceVariant.copy(alpha = 0.28f))
            .glassControlBorder(shape, selected = active)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ColorChipMark(current, sizeDp = 14)
        if (!label.isNullOrEmpty()) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = if (current == null) scheme.onSurfaceVariant else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ColorSlotCompactTrigger(current: Int?, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .glassControlBorder(shape, selected = active)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Colour: ${ColorPickerRules.colorDisplayLabel(current)}" },
        contentAlignment = Alignment.Center,
    ) {
        ColorChipMark(current, sizeDp = 16)
    }
}

@Composable
private fun ColorSlotDotTrigger(colorArgb: Int, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Curve colour" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color(colorArgb))
                .border(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(chromeIsDark()),
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun ColorChipMark(current: Int?, sizeDp: Int) {
    val danger = ModernTheme.danger(chromeIsDark())
    val shape = RoundedCornerShape(4.dp)
    if (current == null) {
        Box(
            Modifier.size(sizeDp.dp).clip(shape).border(1.dp, ModernTheme.hairlineBorder(chromeIsDark()), shape),
        ) {
            Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                drawLine(danger, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.5.dp.toPx())
            }
        }
    } else {
        Box(
            Modifier
                .size(sizeDp.dp)
                .clip(shape)
                .background(Color(current))
                .border(1.dp, ModernTheme.hairlineBorder(chromeIsDark()), shape),
        )
    }
}

@Composable
private fun ClearSwatchCircle(selected: Boolean, onClick: () -> Unit) {
    val danger = ModernTheme.danger(chromeIsDark())
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .glassControlBorder(CircleShape, selected = selected)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "No fill" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawLine(danger, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.8.dp.toPx())
        }
    }
}

@Composable
private fun PopoverOpacitySlider(argb: Int, alphaByte: Int, enabled: Boolean, dark: Boolean, onChange: (Int) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    val base = Color(argb or 0xFF000000.toInt())
    val pct = if (enabled) ((alphaByte / 255f) * 100f).roundToInt().coerceIn(5, 100) else 0
    val ring = ModernTheme.hairlineBorder(dark)
    val trackAlpha = if (enabled) 1f else 0.35f
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Opacity",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.55f),
        )
        Canvas(
            Modifier
                .weight(1f)
                .height(24.dp)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    fun emitAt(x: Float) {
                        val w = size.width.coerceAtLeast(1)
                        latest(((x / w).coerceIn(0.05f, 1f) * 255f).roundToInt())
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        emitAt(down.position.x)
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change != null && change.pressed) {
                                change.consume()
                                emitAt(change.position.x)
                            }
                        } while (event.changes.any { it.id == down.id && it.pressed })
                    }
                },
        ) {
            val barHeight = 10.dp.toPx()
            val barTop = (size.height - barHeight) / 2f
            val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
            drawRoundRect(
                color = ring.copy(alpha = 0.25f * trackAlpha),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(base.copy(alpha = 0f), base.copy(alpha = trackAlpha))),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = ring.copy(alpha = trackAlpha),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = corner,
                style = Stroke(1.dp.toPx()),
            )
            if (enabled) {
                val r = 7.dp.toPx()
                val usable = (size.width - r * 2f).coerceAtLeast(1f)
                val x = r + (alphaByte / 255f).coerceIn(0.05f, 1f) * usable
                val cy = size.height / 2f
                drawCircle(Color.White, radius = r, center = Offset(x, cy))
                drawCircle(Color.Black.copy(alpha = 0.5f), radius = r, center = Offset(x, cy), style = Stroke(1.2.dp.toPx()))
            }
        }
        Text(
            if (enabled) "$pct%" else "—",
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.width(34.dp),
        )
    }
}
