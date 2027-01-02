package com.mobixournal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.rememberClosingArgument

/**
 * The factory palette's own colours, named after desktop Xournal++'s swatches.
 *
 * They are **aliases** of [PenPalette]'s values, not a second copy of the hexes: the shared object in
 * `mobix-core` is the one home, because the desktop window needs the same eight (a colour picked on
 * either shell has to write the same ARGB). The names stay here because the editor and its tests
 * spell them (`XOPP_RED` is what the red-pen shortcut switches to).
 */
internal val XOPP_BLACK: Int get() = PenPalette.BLACK

internal val XOPP_RED: Int get() = PenPalette.RED

internal val XOPP_GREEN: Int get() = PenPalette.GREEN

internal val XOPP_BLUE: Int get() = PenPalette.BLUE

internal val XOPP_ORANGE: Int get() = PenPalette.ORANGE

internal val XOPP_YELLOW: Int get() = PenPalette.YELLOW

internal val XOPP_MAGENTA: Int get() = PenPalette.MAGENTA

internal val XOPP_WHITE: Int get() = PenPalette.WHITE

/**
 * The factory pen palette: eight swatches in the order the app ships with — **Black, Red, Green,
 * Blue, Orange, Yellow, Magenta, White** — each hex taken from desktop Xournal++'s palette so a colour
 * picked here writes the same ARGB the desktop app writes for that swatch.
 *
 * It seeds [AppSettings.penColors], and stays this list — including on **Restore default** — so an
 * untouched install and a reset one both start from the same eight. The user edits the *live*
 * palette under Settings → Colors, not this one; [PaletteColorsTest] pins the order and the hexes.
 *
 * Colours are opaque ARGB; the highlighter renders them translucent.
 */
val PEN_COLORS: List<Int> get() = PenPalette.COLORS

/**
 * Human-readable English names for the standard desktop Xournal++ palette colours, in palette
 * order.
 *
 * Display only: the palette accepts any opaque colour (see [decodePenColors]), so this map names a
 * swatch in the pickers and the Settings list — it does not gate what a palette may hold.
 */
val PREDEFINED_COLOR_NAMES: Map<Int, String> = mapOf(
    XOPP_BLACK to "Black",
    XOPP_RED to "Red",
    XOPP_GREEN to "Green",
    XOPP_BLUE to "Blue",
    XOPP_ORANGE to "Orange",
    XOPP_YELLOW to "Yellow",
    XOPP_MAGENTA to "Magenta",
    XOPP_WHITE to "White",
)

/**
 * Returns a human-friendly display label for a color:
 * "Name (#RRGGBB)" for predefined colors, or "#RRGGBB" for custom ones.
 */
fun colorDisplayName(argb: Int): String {
    val opaque = argb or 0xFF000000.toInt()
    val hex = "#%06X".format(argb and 0xFFFFFF)
    val name = PREDEFINED_COLOR_NAMES[opaque]
    return if (name != null) "$name ($hex)" else hex
}

/**
 * Returns the color name if predefined (e.g. "Black", "Red"), or null for custom colors.
 */
fun predefinedColorName(argb: Int): String? =
    PREDEFINED_COLOR_NAMES[argb or 0xFF000000.toInt()]

/**
 * The full stroke-settings pop-up: colour, tip size and line style in one drop-down, anchored to
 * whatever [face] draws.
 *
 * The rail hangs it off the chevron of its **Colour & size** slot ([ColorSizeRailSlot]), which is why
 * the face is a parameter: the slot's own surface belongs to the favourite dots, so the pop-up gets
 * the one affordance beside them rather than a button face of its own.
 *
 * The menu is deliberately **compact** — one horizontally scrolling row of colour swatches, the three
 * tip sizes as one bar of dots ([WidthSlotBar]) and line style as one row of glyphs ([LineStyleGlyphRow])
 * — because colour, size and style are the three things you change together, and a menu you have to
 * scroll to reach the bottom of is one you stop opening. Fill no longer has a control anywhere: it is
 * off for every stroke drawn from here on.
 *
 * The colour row ends with an **add colour** swatch: the palette can grow from the canvas itself (the
 * new colour is appended to [AppSettings.penColors] and selected), and because the row scrolls
 * rather than wraps, however many colours are added the pop-up keeps the same height.
 */
@Composable
internal fun ColorSizePopup(
    callbacks: ToolbarStyleCallbacks,
    /** The anchor the pop-up hangs off; it must call the `open` lambda it is handed on a tap. */
    face: @Composable (open: () -> Unit) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var editingSwatchIndex by remember { mutableStateOf(-1) }
    var editingSlot by remember { mutableStateOf(-1) }
    val eyedropper = LocalEyedropperLauncher.current
    ToolbarPopupButton(face = face) { dismiss ->
        ColorPaletteRows(
            selected = callbacks.color,
            palette = callbacks.palette,
            onPick = { c -> callbacks.onColor(c) },
            onLongClickSwatch = { idx -> editingSwatchIndex = idx; dismiss() },
            onEyedropper = eyedropper?.let { launch ->
                {
                    dismiss()
                    launch({ sampled -> callbacks.onColor(sampled) }, {})
                }
            },
            onAdd = { adding = true; dismiss() },
            compact = true,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            "Long-press swatch to edit or remove",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidthSlotBar(
                width = callbacks.width,
                widthSlots = callbacks.widthSlots,
                onWidth = { pt -> callbacks.onWidth(pt) },
                onEditSlot = { i -> editingSlot = i; dismiss() },
                showValues = false,
            )
            LineStyleGlyphRow(
                lineStyle = callbacks.lineStyle,
                onLineStyle = { callbacks.onLineStyle(it) },
            )
        }
    }
    DialogPresence(editingSwatchIndex in callbacks.palette.colors.indices) {
        val idx = rememberClosingArgument(editingSwatchIndex.takeIf { it in callbacks.palette.colors.indices }) ?: return@DialogPresence
        CustomColorPickerDialog(
            initial = callbacks.palette.colors.getOrElse(idx) { callbacks.color },
            palette = callbacks.palette.colors,
            title = "Edit colour",
            onConfirm = { newColor ->
                callbacks.onEditSwatch(idx, newColor)
                editingSwatchIndex = -1
            },
            onDelete = {
                callbacks.onRemoveSwatch(idx)
                editingSwatchIndex = -1
            },
            canDelete = callbacks.palette.colors.size > 1,
            onDismiss = { editingSwatchIndex = -1 },
        )
    }
    DialogPresence(adding) {
        CustomColorPickerDialog(
            initial = callbacks.color,
            palette = callbacks.palette.colors,
            title = "Pick colour",
            showSaveToPalette = true,
            onConfirm = { newColor ->
                callbacks.onAddAndSelectColor(newColor, true)
                adding = false
            },
            onConfirmWithSave = { newColor, saveToPalette ->
                callbacks.onAddAndSelectColor(newColor, saveToPalette)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
    DialogPresence(editingSlot in callbacks.widthSlots.indices) {
        val slot = rememberClosingArgument(editingSlot.takeIf { it in callbacks.widthSlots.indices }) ?: return@DialogPresence
        WidthSlotSliderDialog(
            label = PEN_WIDTH_LABELS[slot],
            initial = callbacks.widthSlots[slot],
            onConfirm = { newPt -> callbacks.onRedefineSlot(slot, newPt); editingSlot = -1 },
            onDismiss = { editingSlot = -1 },
            widthRange = callbacks.widthRange,
        )
    }
}

/**
 * Compact size-only pop-up used by both erasers (`ERASER` and `ERASER_WHOLE`), backed by the
 * dedicated eraser diameter slots (`PenPalette.DEFAULT_ERASER_WIDTHS`).
 */
@Composable
internal fun SizeOnlyPopup(
    callbacks: ToolbarStyleCallbacks,
    face: @Composable (open: () -> Unit) -> Unit,
) {
    var editingSlot by remember { mutableStateOf(-1) }
    ToolbarPopupButton(face = face) { dismiss ->
        WidthSlotBar(
            width = callbacks.width,
            widthSlots = callbacks.widthSlots,
            onWidth = { pt -> callbacks.onWidth(pt) },
            onEditSlot = { i -> editingSlot = i; dismiss() },
            showValues = false,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            "Long-press size to adjust",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
    DialogPresence(editingSlot in callbacks.widthSlots.indices) {
        val slot = rememberClosingArgument(editingSlot.takeIf { it in callbacks.widthSlots.indices }) ?: return@DialogPresence
        WidthSlotSliderDialog(
            label = PEN_WIDTH_LABELS[slot],
            initial = callbacks.widthSlots[slot],
            onConfirm = { newPt -> callbacks.onRedefineSlot(slot, newPt); editingSlot = -1 },
            onDismiss = { editingSlot = -1 },
            widthRange = callbacks.widthRange,
        )
    }
}
