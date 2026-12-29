package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.ColourPicker
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant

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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette

private enum class PaletteTab { PEN, HIGHLIGHTER }

/** **Color Palettes** inside Palette & Ring: switched Pen/Highlighter list with left drag handles. */
@Composable
internal fun ColorsSettings(
    palette: PaletteActions,
    highlighterPalette: PaletteActions = PaletteActions(palette = { PenPalette.HIGHLIGHTER_COLORS }),
) {
    var tab by remember { mutableStateOf(PaletteTab.PEN) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val activePalette = if (tab == PaletteTab.PEN) palette else highlighterPalette
    val factoryDefault = if (tab == PaletteTab.PEN) PenPalette.COLORS else PenPalette.HIGHLIGHTER_COLORS
    val colours = activePalette.palette()
    val drag = remember(tab) { ReorderState() }

    SettingsGroup(
        title = "Color palettes",
        onReset = { activePalette.restore(); editing = null },
        resetEnabled = colours != factoryDefault,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSegmentedControl(
                    options = PaletteTab.entries,
                    selected = tab,
                    optionLabel = {
                        if (it == PaletteTab.PEN) "Pen (${palette.palette().size})"
                        else "Highlighter (${highlighterPalette.palette().size})"
                    },
                    onSelect = { tab = it; editing = null },
                )
            }
        },
    ) {
        colours.forEachIndexed { index, colour ->
            ReorderRow(drag, index, colours.size) {
                PaletteSwatchRow(
                    colour = colour,
                    canDelete = colours.size > 1,
                    drag = drag,
                    index = index,
                    count = colours.size,
                    onMove = activePalette.move,
                    onPick = { activePalette.pick(colour) },
                    onEdit = { editing = if (editing == index) null else index },
                    onDelete = { activePalette.remove(index); editing = null },
                )
            }
            if (editing == index) {
                InlinePicker(activePalette, colours, index) { editing = null }
            }
        }
        val canAdd = colours.size < PenPalette.MAX_COLORS
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DesktopButton(
                label = "+ Add color",
                variant = DesktopButtonVariant.Secondary,
                enabled = canAdd,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = { editing = colours.size },
            )
            Spacer(Modifier.weight(1f))
            if (tab == PaletteTab.PEN) {
                Text("First 3 colors map to keys 1–3.", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            }
        }
        if (editing == colours.size) {
            InlinePicker(activePalette, colours, colours.size) { editing = null }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InlinePicker(palette: PaletteActions, colours: List<Int>, target: Int, onClose: () -> Unit) {
    val isNew = target == colours.size
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(target) { requester.bringIntoView() }
    ColourPickerPanel(
        title = if (isNew) "New color" else "Edit ${paletteColourName(colours[target])}",
        initial = if (isNew) colours.lastOrNull() ?: PenPalette.BLACK else colours[target],
        onSet = { colour ->
            if (isNew) palette.add(colour) else palette.define(target, colour)
            onClose()
        },
        onCancel = onClose,
        modifier = Modifier
            .bringIntoViewRequester(requester)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun PaletteSwatchRow(
    colour: Int,
    canDelete: Boolean,
    drag: ReorderState,
    index: Int,
    count: Int,
    onMove: (from: Int, to: Int) -> Unit,
    onPick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (hovered) DesktopTheme.hoverSlot else Color.Transparent, DesktopTheme.controlShape)
            .border(
                1.dp,
                if (focused && keyboard) DesktopTheme.accent else Color.Transparent,
                DesktopTheme.controlShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interactions,
                indication = null,
                onClick = onPick,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DragGrip(
            label = paletteColourName(colour),
            onDragStart = { drag.start(index) },
            onDrag = drag::by,
            onDragEnd = { drag.drop(count)?.let { to -> onMove(index, to) } },
            onDragCancel = drag::clear,
            onStep = { direction -> onMove(index, index + direction) },
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(18.dp)
                .background(Color(colour), DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape),
        )
        Spacer(Modifier.width(10.dp))
        Text(paletteColourName(colour), color = DesktopTheme.ink, style = DesktopTheme.body, modifier = Modifier.weight(1f))
        Text(ColourPicker.hex(colour), color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
        Spacer(Modifier.width(10.dp))
        DesktopButton(
            label = "Edit",
            onClick = onEdit,
            variant = DesktopButtonVariant.Ghost,
            minHeight = 24.dp,
            style = DesktopTheme.label,
        )
        Spacer(Modifier.width(4.dp))
        DesktopButton(
            label = "Delete",
            onClick = onDelete,
            variant = DesktopButtonVariant.Destructive,
            enabled = canDelete,
            minHeight = 24.dp,
            style = DesktopTheme.label,
        )
    }
}

internal fun paletteColourName(colour: Int): String = when (PenPalette.opaque(colour)) {
    PenPalette.BLACK -> "Black"
    PenPalette.RED -> "Red"
    PenPalette.GREEN -> "Green"
    PenPalette.BLUE -> "Blue"
    PenPalette.ORANGE -> "Orange"
    PenPalette.YELLOW -> "Yellow"
    PenPalette.MAGENTA -> "Magenta"
    PenPalette.WHITE -> "White"
    else -> ColourPicker.hex(colour)
}
