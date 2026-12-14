package com.mobixournal.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.ui.theme.DialogPresence

/**
 * The colour state every picker in the app shares — the editable custom slot, both persisted in
 * [AppSettings]. Holding it in one object is what makes a colour picked for a text box, a selection,
 * or the pen read the *same* custom slot.
 */
@Stable
class ColorPaletteState(
    private val settings: AppSettings,
    private val onSettingsChange: (AppSettings) -> Unit,
    private val isHighlighter: Boolean = false,
) {
    /** The user-defined colour behind the palette's editable slot, or null while it is still empty. */
    val custom: Int? get() = settings.customColor

    /** The active tool's palette — [AppSettings.highlighterColors] or [AppSettings.penColors]. */
    val colors: List<Int>
        get() = if (isHighlighter) settings.highlighterColors else settings.penColors

    /** Persist a new colour for the editable custom slot (null clears the slot back to empty). */
    fun redefineCustom(color: Int?) = onSettingsChange(settings.copy(customColor = color))

    /**
     * Append [color] to the active palette — what the toolbar pop-up's **add colour** swatch does.
     * The rules are [PenPalette]'s, shared with the desktop window: opaque, de-duplicated and capped
     * at [PenPalette.MAX_COLORS].
     */
    fun addColor(color: Int) = onSettingsChange(
        if (isHighlighter) {
            settings.copy(highlighterColors = PenPalette.add(settings.highlighterColors, color))
        } else {
            settings.copy(penColors = PenPalette.add(settings.penColors, color))
        },
    )
}

@Composable
fun rememberColorPaletteState(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    isHighlighter: Boolean = false,
): ColorPaletteState = remember(settings, onSettingsChange, isHighlighter) {
    ColorPaletteState(settings, onSettingsChange, isHighlighter)
}

/**
 * The one colour picker: the user's palette ([ColorPaletteState.colors], editable under
 * **Settings → Colors**) followed by the editable **custom** slot (marked with a pencil, long-press
 * to redefine via [CustomColorPickerDialog]). Used by the toolbar's pen palette, the text-box dialog
 * and the selection recolour menu, so all three offer the same affordances and share one custom
 * slot. There is no recents row: the palette *is* the list.
 *
 * A tap reports the colour through [onPick]; the host decides what it means (set the pen, restyle
 * the selection, colour the text). A long-press on the custom slot reports [onEditCustom] — the host
 * closes whatever menu it is in and shows the [CustomColorEditor], which must sit *outside* that menu
 * so dismissing the menu doesn't take the dialog with it.
 *
 * [compact] switches the swatches to a **slim scrolling strip** (smaller dots, no hint line, tighter
 * spacing) — the shape the toolbar's Colour & size pop-up and the selection's recolour menu use. One
 * line is the whole point: those two hang off a 32 dp bar on the canvas, so a palette that wrapped onto
 * a second line would make the strip taller than the control it belongs to. The dialogs keep the
 * wrapping grid and the hint.
 *
 * [onAdd] appends a trailing **add colour** swatch, so a new palette colour can be made from the
 * picker itself rather than only from Settings → Colors.
 */
@Composable
fun ColorPaletteRows(
    selected: Int?,
    palette: ColorPaletteState,
    onPick: (Int) -> Unit,
    onEditCustom: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onAdd: (() -> Unit)? = null,
) {
    // Measured from the swatches it holds, so the pop-up opens wide enough to show the whole palette
    // instead of clipping its last colour behind a strip with no scrollbar to say it scrolls.
    val swatches = palette.colors.size + 1 + if (onAdd != null) 1 else 0
    Column(modifier = modifier) {
        if (!compact) PaletteHint("Tap to pick · long-press ✎ to edit")
        SwatchRow(compact, swatches) {
            for (c in palette.colors) {
                ColorSwatch(color = c, selected = c == selected, onClick = { onPick(c) }, compact = compact)
            }
            ColorSwatch(
                color = palette.custom,
                selected = palette.custom != null && palette.custom == selected,
                // An empty slot has no colour to pick, so a tap sets one instead of selecting nothing.
                onClick = { palette.custom?.let(onPick) ?: onEditCustom() },
                onLongClick = onEditCustom,
                editable = true,
                compact = compact,
            )
            if (onAdd != null) {
                ColorSwatch(
                    color = null,
                    selected = false,
                    onClick = onAdd,
                    editable = false,
                    add = true,
                    compact = compact,
                )
            }
        }
    }
}

/**
 * The HSV dialog behind the palette's custom slot, shown while [visible]. Confirming reports the new
 * colour through [onRedefine] — by default persisting it as *the* custom slot for every picker.
 */
@Composable
fun CustomColorEditor(
    visible: Boolean,
    palette: ColorPaletteState,
    onDismiss: () -> Unit,
    onRedefine: (Int) -> Unit = { palette.redefineCustom(it) },
) {
    DialogPresence(visible) {
        CustomColorPickerDialog(
            initial = palette.custom ?: AppSettings.DEFAULT_CUSTOM_COLOR,
            palette = palette.colors,
            onConfirm = { newColor -> onRedefine(newColor); onDismiss() },
            onDismiss = onDismiss,
        )
    }
}

/**
 * The swatches, wrapping onto further lines when the host is narrow. A dialog is much tighter than
 * the toolbar's drop-down, and a single fixed row silently clipped the custom slot off its end.
 * [compact] pulls the padding and gaps in for the toolbar's drop-down, and keeps the row to **one
 * line** (it scrolls sideways instead) so the strip's height is the swatch's own.
 */
/** A compact swatch's tap square, the gap between two of them, and the strip's own side air. */
private val COMPACT_SWATCH = 28.dp
private val COMPACT_SWATCH_GAP = 4.dp
private val COMPACT_STRIP_AIR = 4.dp

/**
 * The longest a compact strip stands before it scrolls: a palette the user has grown very long scrolls
 * again there, because a pop-up wider than the bar it hangs from stops reading as a pop-up.
 */
private val COMPACT_STRIP_MAX = 340.dp

/**
 * The width a compact strip stands: **the swatches it holds**, so the pop-up opens wide enough to show
 * every colour in the palette.
 *
 * A fixed width was the strip's own clipping bug — one swatch past the cap and the last colour sat
 * half-cut behind the panel's edge, with nothing on screen saying the row could be scrolled. The strip
 * is read at a glance, so it is measured to its content instead (the pop-up's own width follows it), and
 * only a palette past [COMPACT_STRIP_MAX] scrolls.
 */
private fun compactStripWidth(swatches: Int): Dp =
    (COMPACT_STRIP_AIR * 2 + COMPACT_SWATCH * swatches + COMPACT_SWATCH_GAP * (swatches - 1))
        .coerceIn(COMPACT_SWATCH, COMPACT_STRIP_MAX)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchRow(compact: Boolean = false, swatches: Int = 0, content: @Composable () -> Unit) {
    if (compact) {
        // One slim line, measured from its swatches; past the cap it scrolls. A second line would make
        // the strip taller than the 32 dp bar it hangs from — the strip is the bar's height.
        Row(
            modifier = Modifier
                .width(compactStripWidth(swatches))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = COMPACT_STRIP_AIR, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(COMPACT_SWATCH_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
        return
    }
    FlowRow(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun PaletteHint(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * [keys] with [from]'s shortcut moved onto [to] — a palette row's key follows the swatch when the
 * user redefines its colour, rather than staying behind on a colour the palette no longer offers.
 *
 * Lives beside the palette because it is a palette edit, not a shortcut-codec concern: the shortcut
 * list is derived from the palette, so the two move together. A slot with no key, or a redefine to
 * the same colour, comes back unchanged.
 */
fun rekeyColorShortcut(keys: Map<Int, String>, from: Int, to: Int): Map<Int, String> {
    if (from == to) return keys
    val key = keys[from] ?: return keys
    return (keys - from) + ((to or 0xFF000000.toInt()) to key)
}


