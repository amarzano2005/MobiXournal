package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.ink.LocalDesktopEyedropper
import com.mobixournal.desktop.settings.DesktopTheme

/**
 * Unified desktop **Pick colour** panel (also embeddable inline inside Settings and text ribbons):
 * optional `"Pick from page"` eyedropper trigger, existing colours strip, SV square, rainbow hue
 * bar, split Old | New circular preview, validated `#RRGGBB` input, optional `"Save to palette"`
 * checkbox (`Add & select` vs `Use once`), and optional destructive `Remove`.
 */
@Composable
internal fun ColourPickerPanel(
    title: String,
    initial: Int,
    onSet: (Int) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    palette: List<Int> = emptyList(),
    showSaveToPalette: Boolean = false,
    initialSaveToPalette: Boolean = true,
    onSetWithSave: ((colour: Int, saveToPalette: Boolean) -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onPickFromPage: ((onSampled: (Int) -> Unit) -> Unit)? = null,
    showPickFromPage: Boolean = false,
    externalSample: Pair<Int, Int>? = null,
    onSaveToPaletteChange: ((Boolean) -> Unit)? = null,
    embedded: Boolean = false,
) {
    var draft by remember(initial) { mutableStateOf(ColourDraft.fromColour(externalSample?.second ?: initial)) }
    var saveToPalette by remember(initial) { mutableStateOf(initialSaveToPalette) }
    androidx.compose.runtime.LaunchedEffect(externalSample) {
        externalSample?.let { draft = ColourDraft.fromColour(it.second) }
    }
    val localEyedropper = LocalDesktopEyedropper.current
    val barrier = pointerBarrier()

    val pickAction: (() -> Unit)? = when {
        onPickFromPage != null -> { { onPickFromPage { sampled -> draft = ColourDraft.fromColour(sampled) } } }
        showPickFromPage && localEyedropper != null -> {
            { localEyedropper.start(onPicked = { sampled -> draft = ColourDraft.fromColour(sampled) }) }
        }
        else -> null
    }
    val confirmLabel = when {
        showSaveToPalette && saveToPalette -> "Add & select"
        showSaveToPalette -> "Use once"
        else -> "Set"
    }

    Column(
        if (embedded) {
            modifier.fillMaxWidth()
        } else {
            modifier
                .then(barrier)
                .width(328.dp)
                .glassSurface()
                .padding(16.dp)
        },
    ) {
        PickerHeader(title = title, pickAction = pickAction)
        if (palette.isNotEmpty()) {
            ExistingPaletteRow(palette) { c -> draft = ColourDraft.fromColour(c) }
        }
        Spacer(Modifier.height(12.dp))
        SaturationValueField(draft, Modifier.fillMaxWidth().height(112.dp)) { s, v -> draft = draft.withSaturation(s).withValue(v) }
        Spacer(Modifier.height(12.dp))
        HueSlider(draft.hue, Modifier.fillMaxWidth().height(14.dp)) { draft = draft.withHue(it) }
        Spacer(Modifier.height(14.dp))
        ColourHexRow(initial = initial, draft = draft) { draft = draft.withText(it) }
        if (showSaveToPalette) {
            Spacer(Modifier.height(10.dp))
            DesktopCheckboxRow("Save to palette", saveToPalette, { saveToPalette = it; onSaveToPaletteChange?.invoke(it) })
        }
        Spacer(Modifier.height(16.dp))
        PickerFooter(confirmLabel, !draft.invalid, onRemove, onCancel) {
            if (onSetWithSave != null && showSaveToPalette) onSetWithSave(draft.colour, saveToPalette)
            else onSet(draft.colour)
        }
    }
}

@Composable
private fun ColourHexRow(initial: Int, draft: ColourDraft, onText: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SplitColourPreview(oldArgb = initial, newArgb = draft.colour)
        Spacer(Modifier.width(10.dp))
        DesktopTextField(value = draft.text, onValueChange = onText, error = draft.invalid, modifier = Modifier.weight(1f))
    }
    if (draft.invalid) {
        Spacer(Modifier.height(6.dp))
        Text("Not a #RRGGBB colour. Showing ${ColourPicker.hex(draft.colour)}.", color = DesktopTheme.danger, style = DesktopTheme.label)
    }
}

@Composable
private fun PickerHeader(title: String, pickAction: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = DesktopTheme.ink, style = DesktopTheme.title)
        if (pickAction != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(DesktopTheme.controlShape)
                    .background(DesktopTheme.control, DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
                    .clickable(role = Role.Button, onClick = pickAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Canvas(Modifier.size(12.dp)) { drawChromeGlyph(ChromeGlyph.EYEDROPPER, DesktopTheme.accent) }
                Text("Pick from page", color = DesktopTheme.accent, style = DesktopTheme.label)
            }
        }
    }
}

@Composable
private fun ExistingPaletteRow(palette: List<Int>, onPick: (Int) -> Unit) {
    Spacer(Modifier.height(10.dp))
    Text("Existing colours", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (c in palette) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(c or 0xFF000000.toInt()))
                    .border(1.dp, DesktopTheme.borderStrong, CircleShape)
                    .clickable(role = Role.Button) { onPick(c) },
            )
        }
    }
}

@Composable
private fun PickerFooter(
    confirmLabel: String,
    confirmEnabled: Boolean,
    onRemove: (() -> Unit)?,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onRemove != null) {
            DesktopButton(label = "Remove", variant = DesktopButtonVariant.DestructiveOutline, onClick = onRemove)
        }
        Spacer(Modifier.weight(1f))
        DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onCancel)
        Spacer(Modifier.width(8.dp))
        DesktopButton(label = confirmLabel, variant = DesktopButtonVariant.Primary, enabled = confirmEnabled, onClick = onConfirm)
    }
}

@Composable
private fun SplitColourPreview(oldArgb: Int, newArgb: Int) {
    Canvas(Modifier.size(32.dp).clip(CircleShape)) {
        drawArc(Color(oldArgb or 0xFF000000.toInt()), startAngle = 90f, sweepAngle = 180f, useCenter = true, size = Size(size.width, size.height))
        drawArc(Color(newArgb or 0xFF000000.toInt()), startAngle = 270f, sweepAngle = 180f, useCenter = true, size = Size(size.width, size.height))
        drawCircle(DesktopTheme.inkMuted, radius = size.minDimension / 2f - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun SaturationValueField(draft: ColourDraft, modifier: Modifier, onChange: (Float, Float) -> Unit) {
    val hueColour = Color(ColourPicker.hsv(draft.hue, 1f, 1f))
    Canvas(
        modifier
            .clip(DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .pointerInput(Unit) { detectTapGestures { at -> onChange(fractionX(at.x), 1f - fractionY(at.y)) } }
            .pointerInput(Unit) { detectDragGestures { change, _ -> onChange(fractionX(change.position.x), 1f - fractionY(change.position.y)) } },
    ) {
        drawRect(hueColour)
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val centre = Offset(draft.saturation * size.width, (1f - draft.value) * size.height)
        drawCircle(Color.White, radius = 6f, center = centre, style = Stroke(2f))
        drawCircle(Color.Black.copy(alpha = 0.5f), radius = 8f, center = centre, style = Stroke(1f))
    }
}

@Composable
private fun HueSlider(hue: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    Canvas(
        modifier
            .clip(DesktopTheme.controlShape)
            .pointerInput(Unit) { detectTapGestures { at -> onChange(fractionX(at.x) * 360f) } }
            .pointerInput(Unit) { detectDragGestures { change, _ -> onChange(fractionX(change.position.x) * 360f) } },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
        val x = (hue / 360f) * size.width
        drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
        drawLine(Color.Black.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    }
}

private fun androidx.compose.ui.input.pointer.PointerInputScope.fractionX(x: Float): Float =
    (x / size.width.toFloat()).coerceIn(0f, 1f)

private fun androidx.compose.ui.input.pointer.PointerInputScope.fractionY(y: Float): Float =
    (y / size.height.toFloat()).coerceIn(0f, 1f)
