package com.mobixournal.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

private val APP_SLIDER_THUMB_SIZE = 18.dp
private val APP_SLIDER_TRACK_INSET = APP_SLIDER_THUMB_SIZE / 2

/**
 * Shared compact Material 3 slider matching the app's pre-expressive proportions (`4.dp` track,
 * `18.dp` circular thumb, no stop-indicator dot or track gap) while aligning the visible track's
 * start and end flush with its layout bounds (so it lines up cleanly under titles and subtitles).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.layout { measurable, constraints ->
            val insetPx = APP_SLIDER_TRACK_INSET.roundToPx()
            val extra = insetPx * 2
            val expanded = constraints.copy(
                minWidth = (constraints.minWidth + extra).coerceAtLeast(0),
                maxWidth = if (constraints.hasBoundedWidth) {
                    (constraints.maxWidth + extra).coerceAtLeast(0)
                } else {
                    Constraints.Infinity
                },
            )
            val placeable = measurable.measure(expanded)
            val reportedWidth = (placeable.width - extra).coerceAtLeast(0)
            layout(reportedWidth, placeable.height) {
                placeable.placeRelative(-insetPx, 0)
            }
        },
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        interactionSource = interactionSource,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                colors = colors,
                enabled = enabled,
                thumbSize = DpSize(APP_SLIDER_THUMB_SIZE, APP_SLIDER_THUMB_SIZE),
            )
        },
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                modifier = Modifier.height(4.dp),
                colors = colors,
                enabled = enabled,
                thumbTrackGapSize = 0.dp,
                trackInsideCornerSize = 2.dp,
                drawStopIndicator = null,
            )
        },
    )
}
