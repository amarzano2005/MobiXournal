package com.mobixournal.desktop.tools

import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.PropertyControlShape
import com.mobixournal.design.PenPalette

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * The palette, as a row of swatches: a colour field is a colour, not a hex box.
 *
 * The current colour wears the accent ring and a hovered swatch a muted one, so a row of eight tints still
 * answers "which one is set" and "which one is under the pointer" — the row used to answer neither. Each
 * swatch is a **square of its own** ([COLOUR_SWATCH_SIZE]): they shared the lane's width evenly, so at
 * 380 dp one tint was a 40 dp bar and at 520 dp a 55 dp one, and eight of them read as a colour ramp rather
 * than as eight answers. [FlowRow] wraps them, so the row cannot clip in the lane's own range.
 *
 * It lives beside [Field] rather than in it because the palette is a control of its own, and the lane's
 * measures file is already the length of its own job.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ColourRow(current: Int? = null, onPick: (Int) -> Unit) {
    // A swatch tapped after another field changed must write into the element as it is now.
    val answer = rememberUpdatedState(onPick)
    // The row carries no air of its own: the [Field] around it owns the gap to its label and the gap to the
    // next row, and the two 4 dp spacers that used to sit here made a swatch row 8 dp looser than a field.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (colour in PenPalette.COLORS.take(COLOUR_SWATCHES)) {
            var hovered by remember(colour) { mutableStateOf(false) }
            val picked = current != null && (colour or 0xFF000000.toInt()) == current
            Box(
                Modifier
                    .size(COLOUR_SWATCH_SIZE)
                    .background(Color(colour), PropertyControlShape)
                    .border(
                        width = if (picked) 2.dp else 1.dp,
                        color = when {
                            picked -> DesktopTheme.accent
                            hovered -> DesktopTheme.inkMuted
                            else -> DesktopTheme.hairline
                        },
                        shape = PropertyControlShape,
                    )
                    .onPointerEvent(PointerEventType.Enter) { hovered = true }
                    .onPointerEvent(PointerEventType.Exit) { hovered = false }
                    .pointerInput(colour) { detectTapGestures { answer.value(colour) } },
            )
        }
    }
}

/** How many of the palette's swatches a colour row offers: the eight the factory palette starts with. */
private const val COLOUR_SWATCHES = 8

/**
 * One swatch's square. Eight of them and their gaps are 204 dp — inside the 230 dp a row's control column
 * has at the lane's default width, so the palette is one line where the lane opens.
 */
private val COLOUR_SWATCH_SIZE = 22.dp
