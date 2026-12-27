package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys
import kotlin.math.roundToInt

/**
 * Classic GTK3 horizontal scale slider: recessed 4 dp groove, restrained accent fill, and a
 * rectangular `12 × 16 dp` bevelled handle (never a floating circular Material dot).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 0f,
    snapToStep: Boolean = false,
    enabled: Boolean = true,
    slim: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    var hovered by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusNavigation(owner, false) } }

    fun normalize(raw: Float): Float {
        val clamped = raw.coerceIn(range.start, range.endInclusive)
        if (!snapToStep || step <= 0f) return clamped
        val index = ((clamped - range.start) / step).roundToInt()
        return (range.start + index * step).coerceIn(range.start, range.endInclusive)
    }

    val thumbDp = if (slim) 8f else 12f
    fun pickAt(x: Float, width: Float) {
        val usable = (width - thumbDp).coerceAtLeast(1f)
        val fraction = ((x - thumbDp / 2f) / usable).coerceIn(0f, 1f)
        onValueChange(normalize(range.start + fraction * (range.endInclusive - range.start)))
    }

    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)

    Box(
        modifier
            .fillMaxWidth()
            .height(if (slim) 20.dp else 24.dp)
            .focusable(enabled)
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusNavigation(owner, it.isFocused)
            }
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val delta = if (step > 0f) step else span / 20f
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionDown -> { onValueChange(normalize(value - delta)); true }
                    Key.DirectionRight, Key.DirectionUp -> { onValueChange(normalize(value + delta)); true }
                    Key.MoveHome -> { onValueChange(range.start); true }
                    Key.MoveEnd -> { onValueChange(range.endInclusive); true }
                    else -> false
                }
            }
            .pointerInput(range, step, snapToStep, enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { pressed = true; pickAt(it.x, size.width.toFloat()) },
                    onDragEnd = { pressed = false },
                    onDragCancel = { pressed = false },
                ) { change, _ -> pickAt(change.position.x, size.width.toFloat()) }
            }
            .pointerInput(range, step, snapToStep, enabled) {
                if (enabled) detectTapGestures { pickAt(it.x, size.width.toFloat()) }
            }
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        DesktopSliderCanvas(
            fraction = fraction,
            slim = slim,
            hovered = hovered,
            pressed = pressed,
            focused = focused && keyboard && enabled,
        )
    }
}

@Composable
private fun DesktopSliderCanvas(
    fraction: Float,
    slim: Boolean,
    hovered: Boolean,
    pressed: Boolean,
    focused: Boolean,
) {
    val groove = if (slim) DesktopTheme.borderSubtle else DesktopTheme.panelField
    val accent = DesktopTheme.accent
    val border = DesktopTheme.border
    val bevel = DesktopTheme.bevelHighlight
    val inkSecondary = DesktopTheme.inkSecondary
    val thumbFill = when {
        slim && (hovered || pressed) -> accent
        slim -> inkSecondary
        pressed -> DesktopTheme.controlPressed
        hovered -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    Canvas(Modifier.fillMaxSize()) {
        if (slim) {
            drawSlimSlider(fraction, groove, accent, thumbFill, focused)
        } else {
            drawGtkSlider(fraction, groove, accent, border, thumbFill, bevel, focused, pressed)
        }
    }
}

private fun DrawScope.drawSlimSlider(
    fraction: Float,
    groove: Color,
    accent: Color,
    thumbFill: Color,
    focused: Boolean,
) {
    val cy = size.height / 2f
    val grooveH = 2.dp.toPx()
    val grooveR = CornerRadius(1.dp.toPx())
    val thumbW = 8.dp.toPx()
    val thumbH = 11.dp.toPx()
    val thumbR = CornerRadius(2.dp.toPx())
    val trackLeft = thumbW / 2f
    val trackRight = (size.width - thumbW / 2f).coerceAtLeast(trackLeft)
    val trackW = (trackRight - trackLeft).coerceAtLeast(1f)
    val thumbCenterX = trackLeft + trackW * fraction.coerceIn(0f, 1f)
    val thumbX = thumbCenterX - thumbW / 2f
    val thumbY = cy - thumbH / 2f

    drawRoundRect(
        color = groove,
        topLeft = Offset(0f, cy - grooveH / 2f),
        size = Size(size.width, grooveH),
        cornerRadius = grooveR,
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(0f, cy - grooveH / 2f),
        size = Size(thumbCenterX.coerceIn(0f, size.width), grooveH),
        cornerRadius = grooveR,
    )
    drawRoundRect(
        color = thumbFill,
        topLeft = Offset(thumbX, thumbY),
        size = Size(thumbW, thumbH),
        cornerRadius = thumbR,
    )
    if (focused) {
        val stroke = 1.5.dp.toPx()
        drawRoundRect(
            color = accent,
            topLeft = Offset(thumbX - 1.dp.toPx(), thumbY - 1.dp.toPx()),
            size = Size(thumbW + 2.dp.toPx(), thumbH + 2.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(width = stroke),
        )
    }
}

/** Shared GTK3 recessed groove + rectangular bevel thumb painter (reused by `SettingsSliderTrack`). */
internal fun DrawScope.drawGtkSlider(
    fraction: Float,
    groove: Color,
    accent: Color,
    border: Color,
    thumbFill: Color,
    bevel: Color,
    focused: Boolean,
    pressed: Boolean,
) {
    val cy = size.height / 2f
    val grooveH = 4.dp.toPx()
    val grooveR = CornerRadius(2.dp.toPx())
    val stroke = 1.dp.toPx()
    val thumbW = 12.dp.toPx()
    val thumbH = 16.dp.toPx()
    val thumbR = CornerRadius(2.dp.toPx())
    val trackLeft = thumbW / 2f
    val trackRight = (size.width - thumbW / 2f).coerceAtLeast(trackLeft)
    val trackW = (trackRight - trackLeft).coerceAtLeast(1f)
    val thumbX = trackLeft + trackW * fraction.coerceIn(0f, 1f) - thumbW / 2f
    val thumbY = cy - thumbH / 2f

    drawRoundRect(
        color = groove,
        topLeft = Offset(0f, cy - grooveH / 2f),
        size = Size(size.width, grooveH),
        cornerRadius = grooveR,
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(0f, cy - grooveH / 2f),
        size = Size((thumbX + thumbW / 2f).coerceIn(0f, size.width), grooveH),
        cornerRadius = grooveR,
    )
    drawRoundRect(
        color = border,
        topLeft = Offset(stroke / 2f, cy - grooveH / 2f + stroke / 2f),
        size = Size((size.width - stroke).coerceAtLeast(0f), (grooveH - stroke).coerceAtLeast(0f)),
        cornerRadius = grooveR,
        style = Stroke(width = stroke),
    )

    drawRoundRect(
        color = thumbFill,
        topLeft = Offset(thumbX, thumbY),
        size = Size(thumbW, thumbH),
        cornerRadius = thumbR,
    )
    if (!pressed) {
        drawLine(
            color = bevel,
            start = Offset(thumbX + 2.dp.toPx(), thumbY + 1.5.dp.toPx()),
            end = Offset(thumbX + thumbW - 2.dp.toPx(), thumbY + 1.5.dp.toPx()),
            strokeWidth = stroke,
        )
    }
    drawRoundRect(
        color = if (focused || pressed) accent else border,
        topLeft = Offset(thumbX + stroke / 2f, thumbY + stroke / 2f),
        size = Size(thumbW - stroke, thumbH - stroke),
        cornerRadius = thumbR,
        style = Stroke(width = if (focused) 1.5.dp.toPx() else stroke),
    )
}
