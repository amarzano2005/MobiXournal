package com.mobixournal.ui

import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ColorPickerRules
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.glassControlBorder
import kotlin.math.roundToInt

/** Format an opaque ARGB int as a `#RRGGBB` hex string (upper-case; alpha dropped). */
fun argbToHex(argb: Int): String =
    String.format(java.util.Locale.US, "#%06X", argb and 0xFFFFFF)

/** Parse a `#RRGGBB` (leading `#` optional) hex string to an opaque ARGB int, or null if malformed. */
fun hexToArgb(hex: String): Int? {
    val s = hex.trim().removePrefix("#")
    if (s.length != 6) return null
    val rgb = s.toLongOrNull(16)?.toInt() ?: return null
    return rgb or 0xFF000000.toInt()
}

/**
 * Unified **Pick colour** dialog: optional `"Pick from page"` eyedropper trigger, existing palette
 * row, dynamic `"On this page"` row, HSV square, full-spectrum rainbow hue bar, optional opacity
 * slider, split Old | New preview, validated `#RRGGBB` field, optional `"Save to palette"` toggle
 * (`Add & apply` vs `Apply once`), and optional `Remove`.
 */
@Composable
fun CustomColorPickerDialog(
    initial: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    palette: List<Int> = emptyList(),
    pageColors: List<Int> = emptyList(),
    allowOpacity: Boolean = false,
    initialAlpha: Int = 0xFF,
    title: String = "Pick colour",
    showSaveToPalette: Boolean = false,
    initialSaveToPalette: Boolean = true,
    onConfirmWithSave: ((color: Int, saveToPalette: Boolean) -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    canDelete: Boolean = false,
    onPickFromPage: ((onSampled: (Int) -> Unit) -> Unit)? = null,
) {
    val hsv0 = remember(initial) { FloatArray(3).also { AndroidColor.colorToHSV(initial, it) } }
    var hue by remember(initial) { mutableFloatStateOf(hsv0[0]) }
    var sat by remember(initial) { mutableFloatStateOf(hsv0[1]) }
    var value by remember(initial) { mutableFloatStateOf(hsv0[2]) }
    var alphaByte by remember(initial, initialAlpha) { mutableIntStateOf(initialAlpha.coerceIn(13, 255)) }
    var hexText by remember(initial) { mutableStateOf(argbToHex(initial)) }
    var saveToPalette by remember(initial, initialSaveToPalette) { mutableStateOf(initialSaveToPalette) }
    var samplingFromPage by remember { mutableStateOf(false) }
    val localEyedropper = LocalEyedropperLauncher.current
    val dark = chromeIsDark()

    fun applyHsv(h: Float, s: Float, v: Float) {
        hue = h; sat = s; value = v
        hexText = argbToHex(Color.hsv(h, s, v).toArgb())
    }

    fun applyArgb(argb: Int) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(argb or 0xFF000000.toInt(), hsv)
        applyHsv(hsv[0], hsv[1], hsv[2])
    }

    if (samplingFromPage) return

    val hexValid = hexToArgb(hexText) != null
    val rgbArgb = Color.hsv(hue, sat, value).toArgb()
    val outputArgb = if (allowOpacity) ColorPickerRules.withAlphaByte(rgbArgb, alphaByte) else rgbArgb
    val confirmLabel = when {
        onDelete != null && canDelete -> "Save swatch"
        showSaveToPalette && saveToPalette -> "Add & apply"
        showSaveToPalette -> "Apply once"
        else -> "Set"
    }
    val launchEyedropper = resolvePickerEyedropper(
        onPickFromPage = onPickFromPage,
        localLauncher = localEyedropper,
        onStart = { samplingFromPage = true },
        onFinish = { sampled -> sampled?.let(::applyArgb); samplingFromPage = false },
    )
    FloatingDialog(
        onDismissRequest = onDismiss,
        title = { PickerHeaderRow(title = title, onEyedropper = launchEyedropper) },
        text = {
            PickerBodyContent(
                initial, hue, sat, value, alphaByte, allowOpacity, hexText, hexValid, outputArgb,
                palette, pageColors, showSaveToPalette, saveToPalette, dark,
                onApplyArgb = ::applyArgb, onApplyHsv = ::applyHsv,
                onAlphaChange = { alphaByte = it },
                onHexChange = { txt ->
                    hexText = txt
                    hexToArgb(txt)?.let { c -> val out = FloatArray(3); AndroidColor.colorToHSV(c, out); hue = out[0]; sat = out[1]; value = out[2] }
                },
                onSaveToggle = { saveToPalette = it },
            )
        },
        confirmButton = {
            TextButton(enabled = hexValid, onClick = {
                if (onConfirmWithSave != null && showSaveToPalette) onConfirmWithSave(outputArgb, saveToPalette)
                else onConfirm(outputArgb)
            }) { Text(confirmLabel) }
        },
        dismissButton = { PickerDismissRow(onDelete, canDelete, dark, onDismiss) },
    )
}

private fun resolvePickerEyedropper(
    onPickFromPage: ((onSampled: (Int) -> Unit) -> Unit)?,
    localLauncher: ((onPicked: (Int) -> Unit, onCancelled: () -> Unit) -> Unit)?,
    onStart: () -> Unit,
    onFinish: (Int?) -> Unit,
): (() -> Unit)? = when {
    onPickFromPage != null -> { { onStart(); onPickFromPage { onFinish(it) } } }
    localLauncher != null -> { { onStart(); localLauncher({ onFinish(it) }, { onFinish(null) }) } }
    else -> null
}

@Composable
private fun PickerBodyContent(
    initial: Int,
    hue: Float,
    sat: Float,
    value: Float,
    alphaByte: Int,
    allowOpacity: Boolean,
    hexText: String,
    hexValid: Boolean,
    currentArgb: Int,
    palette: List<Int>,
    pageColors: List<Int>,
    showSaveToPalette: Boolean,
    saveToPalette: Boolean,
    dark: Boolean,
    onApplyArgb: (Int) -> Unit,
    onApplyHsv: (Float, Float, Float) -> Unit,
    onAlphaChange: (Int) -> Unit,
    onHexChange: (String) -> Unit,
    onSaveToggle: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (palette.isNotEmpty()) ExistingColorsRow("Existing colours", palette, onApplyArgb)
        if (pageColors.isNotEmpty()) ExistingColorsRow("On this page", pageColors, onApplyArgb)
        SatValSquare(hue, sat, value) { s, v -> onApplyHsv(hue, s, v) }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Hue", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            RainbowHueBar(hue = hue) { nextHue -> onApplyHsv(nextHue, sat, value) }
        }
        if (allowOpacity) {
            AlphaBarRow(currentArgb, alphaByte, onAlphaChange)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SplitColorPreview(oldArgb = initial, newArgb = currentArgb, dark = dark)
            OutlinedTextField(
                value = hexText,
                onValueChange = onHexChange,
                label = { Text("Hex") },
                isError = !hexValid,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        if (showSaveToPalette) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Checkbox) { onSaveToggle(!saveToPalette) }
                    .padding(vertical = 2.dp),
            ) {
                Checkbox(checked = saveToPalette, onCheckedChange = onSaveToggle)
                Text("Save to palette", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun AlphaBarRow(rgbArgb: Int, alphaByte: Int, onChange: (Int) -> Unit) {
    val latestOnChange by rememberUpdatedState(onChange)
    val base = Color(rgbArgb or 0xFF000000.toInt())
    val pct = ((alphaByte / 255f) * 100f).roundToInt().coerceIn(5, 100)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Opacity", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(18.dp)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures { pos -> latestOnChange(((pos.x / size.width).coerceIn(0.05f, 1f) * 255f).roundToInt()) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        latestOnChange(((change.position.x / size.width).coerceIn(0.05f, 1f) * 255f).roundToInt())
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(listOf(base.copy(alpha = 0f), base)))
            val x = (alphaByte / 255f) * size.width
            drawCircle(Color.White, radius = size.height / 2f - 2.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(2.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.55f), radius = size.height / 2f - 0.8.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(1.dp.toPx()))
        }
        Text("$pct%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PickerDismissRow(onDelete: (() -> Unit)?, canDelete: Boolean, dark: Boolean, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null && canDelete) {
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = ModernTheme.danger(dark)),
            ) { Text("Remove") }
            Spacer(Modifier.width(4.dp))
        }
        TextButton(onClick = onDismiss) { Text("Cancel") }
    }
}

@Composable
private fun PickerHeaderRow(title: String, onEyedropper: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        if (onEyedropper != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.75f))
                    .glassControlBorder(CircleShape)
                    .clickable(role = Role.Button, onClick = onEyedropper)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(
                    ChromeGlyph.EYEDROPPER.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text("Pick from page", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SplitColorPreview(oldArgb: Int, newArgb: Int, dark: Boolean) {
    val ring = ModernTheme.hairlineBorder(dark)
    Canvas(modifier = Modifier.size(40.dp).clip(CircleShape)) {
        drawArc(Color(oldArgb or 0xFF000000.toInt()), startAngle = 90f, sweepAngle = 180f, useCenter = true, size = Size(size.width, size.height))
        drawArc(Color(newArgb), startAngle = 270f, sweepAngle = 180f, useCenter = true, size = Size(size.width, size.height))
        drawCircle(ring, radius = size.minDimension / 2f - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun ExistingColorsRow(label: String, palette: List<Int>, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (c in palette) {
                ColorSwatch(color = c, selected = false, onClick = { onPick(c) })
            }
        }
    }
}

@Composable
private fun RainbowHueBar(hue: Float, onChange: (Float) -> Unit) {
    val latestOnChange by rememberUpdatedState(onChange)
    val spectrum = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures { pos -> latestOnChange((pos.x / size.width).coerceIn(0f, 1f) * 360f) }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    latestOnChange((change.position.x / size.width).coerceIn(0f, 1f) * 360f)
                }
            },
    ) {
        drawRect(Brush.horizontalGradient(spectrum))
        val x = (hue.coerceIn(0f, 360f) / 360f) * size.width
        drawCircle(Color.White, radius = size.height / 2f - 2.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(2.5.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.55f), radius = size.height / 2f - 0.8.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun SatValSquare(hue: Float, sat: Float, value: Float, onChange: (Float, Float) -> Unit) {
    val latestOnChange by rememberUpdatedState(onChange)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    latestOnChange((pos.x / size.width).coerceIn(0f, 1f), (1f - pos.y / size.height).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    latestOnChange((change.position.x / size.width).coerceIn(0f, 1f), (1f - change.position.y / size.height).coerceIn(0f, 1f))
                }
            },
    ) {
        drawRect(Color.hsv(hue, 1f, 1f))
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val cx = sat.coerceIn(0f, 1f) * size.width
        val cy = (1f - value.coerceIn(0f, 1f)) * size.height
        drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.dp.toPx()))
        drawCircle(Color.Black, radius = 6.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
    }
}
