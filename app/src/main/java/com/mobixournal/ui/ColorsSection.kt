package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.rememberClosingArgument

/**
 * The pen palette and favourite colours:
 * - **Pen palette**: the swatches offered by every colour picker (Colour & size on the toolbar, text,
 *   recolour selection).
 * - **Favourite colours**: the three quick-pick colours shown in the rail's Colour & size slot for pen
 *   and highlighter.
 */
@Composable
fun ColorsSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    var editing by remember { mutableStateOf(-1) }
    var favoriteEditing by remember { mutableStateOf<Pair<EditorTool, Int>?>(null) }

    SettingsGroup("Favourite colours") {
        SettingsNote("Quick-pick colors displayed in the toolbar color capsule. Tap any swatch to customize.")
        FavoritesEditor(settings, onEdit = { tool, index -> favoriteEditing = tool to index })
    }

    SettingsGroup("Pen palette") {
        SettingsNote(
            "Color swatches available across all color pickers. Drag the handle to reorder them; " +
                "tap a swatch to edit or delete.",
        )
        PenPaletteRows(settings, onChange, onEdit = { editing = it })

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = { editing = settings.penColors.size },
                enabled = settings.penColors.size < AppSettings.MAX_PEN_COLORS,
                shape = SettingsActionShape,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add colour")
            }
            if (settings.penColors != PEN_COLORS) {
                TextButton(onClick = { onChange(settings.copy(penColors = PEN_COLORS)) }) {
                    Text("Restore default palette")
                }
            }
        }
    }

    DialogPresence(favoriteEditing != null) {
        // Held past the flag so the picker still knows which dot it is editing while it closes.
        val (tool, index) = rememberClosingArgument(favoriteEditing) ?: return@DialogPresence
        val terna = if (tool == EditorTool.HIGHLIGHTER) settings.highlighterFavorites else settings.penFavorites
        CustomColorPickerDialog(
            initial = terna.getOrElse(index) { settings.customColor ?: AppSettings.DEFAULT_CUSTOM_COLOR },
            palette = settings.penColors,
            onConfirm = { newColor ->
                onChange(assignFavorite(settings, tool, index, newColor))
                favoriteEditing = null
            },
            onDismiss = { favoriteEditing = null },
        )
    }

    DialogPresence(editing in 0..settings.penColors.size) {
        // Held past the flag, like the favourites' subject: the picker is still composed for its
        // exit after `editing` has gone back to -1, and reading that live indexed the palette at -1.
        val index = rememberClosingArgument(editing.takeIf { it in 0..settings.penColors.size })
            ?: return@DialogPresence
        val isNew = index == settings.penColors.size
        val initial = if (isNew) settings.customColor ?: AppSettings.DEFAULT_CUSTOM_COLOR
        else settings.penColors[index]
        CustomColorPickerDialog(
            initial = initial,
            palette = settings.penColors,
            onConfirm = { newColor ->
                onChange(
                    if (isNew) {
                        settings.copy(penColors = (settings.penColors + newColor).distinct())
                    } else {
                        val replaced = settings.penColors.toMutableList()
                        val previous = replaced[index]
                        replaced[index] = newColor
                        settings.copy(
                            penColors = replaced.distinct(),
                            // The row's shortcut belongs to the slot, not to the old colour: redefine
                            // the swatch and its key follows, instead of pointing at a colour that is
                            // no longer in the palette.
                            colorShortcutKeys = rekeyColorShortcut(settings.colorShortcutKeys, previous, newColor),
                        )
                    },
                )
                editing = -1
            },
            onDismiss = { editing = -1 },
        )
    }
}

@Composable
private fun FavoritesEditor(
    settings: AppSettings,
    onEdit: (EditorTool, Int) -> Unit,
) {
    SettingsAdaptiveGrid(
        itemCount = 2,
        tabletColumns = 2,
        minTabletWidth = 380.dp,
        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
    ) { idx ->
        val isHighlighter = idx == 1
        val label = if (isHighlighter) "Highlighter favourites" else "Pen favourites"
        val colors = if (isHighlighter) settings.highlighterFavorites else settings.penFavorites
        val tool = if (isHighlighter) EditorTool.HIGHLIGHTER else EditorTool.PEN
        SettingsSchematicTile {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                colors.forEachIndexed { index, color ->
                    ColorSwatch(color = color, selected = false, onClick = { onEdit(tool, index) })
                }
            }
        }
    }
}

/**
 * The pen palette's rows, with the drag that arranges them.
 *
 * It is the page list's drag in miniature ([PageListDrag]): a row is carried by its **handle**, the
 * carried row is lifted over the list on its shadow and follows the finger, and the row it would land
 * on wears the accent along its top edge. One measured row is the pitch, so a drop lands on the row the
 * eye saw the swatch over. Releasing writes the whole palette through [movePaletteColor], and every
 * picker, the pen-tip ring and the colour-shortcut list read the user's new order at once — the
 * palette *is* that list.
 *
 * A palette longer than the screen is still one gesture: the settings page walks under the swatch while it
 * sits in either end strip ([PaletteAutoScroll]), and the drop counts that travel as well as the finger's.
 *
 * A cancel clears the drag without writing anything: a gesture taken away from us (a system swipe, the
 * page leaving composition) must never leave a colour somewhere the finger never put it.
 */
@Composable
private fun PenPaletteRows(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onEdit: (Int) -> Unit,
) {
    val colors = settings.penColors
    val viewport = LocalSettingsScrollViewport.current
    val drag = remember { PaletteDragState() }
    val scrollPx = (viewport?.state?.value ?: 0).toFloat()
    val landing = drag.landing(scrollPx, colors.size)
    PaletteAutoScroll(drag = drag, viewport = viewport)

    fun dropDrag() {
        val to = drag.landing((viewport?.state?.value ?: 0).toFloat(), colors.size)
        if (drag.from in colors.indices && to != drag.from) {
            onChange(settings.copy(penColors = movePaletteColor(colors, drag.from, to)))
        }
        drag.clear()
    }

    Column(
        modifier = Modifier.onGloballyPositioned { coordinates ->
            // Content px, so the row's place on screen keeps answering the page's own scroll.
            drag.paletteTopPx = coordinates.positionInWindow().y + (viewport?.state?.value ?: 0)
        },
    ) {
        colors.forEachIndexed { index, color ->
            PaletteRow(
                color = color,
                canDelete = colors.size > 1,
                dragging = index == drag.from,
                landing = drag.from >= 0 && landing == index && landing != drag.from,
                dragOffset = if (index == drag.from) drag.offset else 0f,
                onHeight = { height -> drag.rowHeightPx = height.toFloat() },
                onDragStart = { drag.start(index, (viewport?.state?.value ?: 0).toFloat()) },
                onDrag = { drag.by(it) },
                onDragEnd = { dropDrag() },
                onDragCancel = { drag.clear() },
                onEdit = { onEdit(index) },
                onDelete = { deletePenColor(settings, color, onChange) },
            )
        }
    }
}

@Composable
private fun PaletteRow(
    color: Int,
    canDelete: Boolean,
    dragging: Boolean,
    landing: Boolean,
    dragOffset: Float,
    onHeight: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val label = colorDisplayName(color)
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = dragOffset
                shadowElevation = if (dragging) PALETTE_DRAG_LIFT.toPx() else 0f
            }
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
            )
            // The row the swatch would land on wears the accent along its **top edge**, as in the page
            // list: one line in the chrome's accent, so where the colour will go is readable in flight.
            .drawBehind {
                if (landing) drawRect(accent, size = Size(size.width, PALETTE_LANDING_LINE.toPx()))
            }
            .onSizeChanged { onHeight(it.height) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaletteDragHandle(
            color = color,
            label = label,
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel,
        )
        ColorSwatch(color = color, selected = false, onClick = onEdit)
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit $label")
        }
        IconButton(onClick = onDelete, enabled = canDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete $label")
        }
    }
}

/** How far a carried swatch sits off the rows, matching the page list's ghost. */
private val PALETTE_DRAG_LIFT = 12.dp

/** The landing line's thickness: the accent that says where a dragged swatch will go. */
private val PALETTE_LANDING_LINE = 2.dp

/**
 * The grabbable glyph at a palette row's start, and the only place a reorder starts.
 *
 * A dedicated target rather than a drag on the row itself: the swatch is a tap (it opens the editor), and
 * a row that also started a drag on any press could not be tapped without guessing. The gesture is read
 * here, on the row that owns it; the list's arithmetic does not depend on where the finger is.
 */
@Composable
private fun PaletteDragHandle(
    color: Int,
    label: String,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val start = rememberUpdatedState(onDragStart)
    val move = rememberUpdatedState(onDrag)
    val end = rememberUpdatedState(onDragEnd)
    val cancel = rememberUpdatedState(onDragCancel)
    Box(
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = "Drag to reorder $label" }
            .pointerInput(color) {
                detectDragGestures(
                    onDragStart = { start.value() },
                    onDrag = { change, amount ->
                        change.consume()
                        move.value(amount.y)
                    },
                    onDragEnd = { end.value() },
                    onDragCancel = { cancel.value() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.DragHandle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun deletePenColor(
    settings: AppSettings,
    color: Int,
    onChange: (AppSettings) -> Unit,
) {
    if (settings.penColors.size <= 1) return
    onChange(
        settings.copy(
            penColors = settings.penColors - color,
            colorShortcutKeys = settings.colorShortcutKeys - color,
        ),
    )
}
