package com.mobixournal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens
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

        SettingsActionBar(top = 8.dp, bottom = 4.dp) {
            OutlinedButton(
                onClick = { editing = settings.penColors.size },
                enabled = settings.penColors.size < AppSettings.MAX_PEN_COLORS,
                shape = SettingsActionShape,
                contentPadding = SettingsCommandPadding,
            ) {
                Text("Add colour")
            }
        }
        SettingsResetFooter(
            enabled = settings.penColors != PEN_COLORS,
            onReset = {
                editing = -1
                onChange(settings.copy(penColors = PEN_COLORS))
            },
        )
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
    FavoriteRow("Pen", settings.penFavorites) { index -> onEdit(EditorTool.PEN, index) }
    FavoriteRow("Highlighter", settings.highlighterFavorites) { index ->
        onEdit(EditorTool.HIGHLIGHTER, index)
    }
}

@Composable
private fun FavoriteRow(label: String, colors: List<Int>, onEdit: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(96.dp),
        )
        colors.forEachIndexed { index, color ->
            ColorSwatch(color = color, selected = false, onClick = { onEdit(index) })
            Spacer(Modifier.width(8.dp))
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
            val shift = if (drag.from >= 0) {
                ReorderMath.neighborShift(index, drag.from, landing, drag.rowHeightPx)
            } else 0f
            PaletteRow(
                color = color,
                canDelete = colors.size > 1,
                activeDrag = drag.from >= 0,
                dragging = index == drag.from,
                landing = drag.from >= 0 && landing == index && landing != drag.from,
                landingAfter = landing > drag.from,
                dragOffset = if (index == drag.from) drag.visualOffset(scrollPx) else 0f,
                neighborShift = shift,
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
    activeDrag: Boolean,
    dragging: Boolean,
    landing: Boolean,
    landingAfter: Boolean,
    dragOffset: Float,
    neighborShift: Float,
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
    val glide = rememberReorderGlide(activeDrag, dragging, neighborShift)
    val animScale by animateFloatAsState(
        targetValue = if (dragging) ReorderTokens.VERTICAL_LIFT_SCALE else 1f,
        animationSpec = reorderSpringSpec(),
        label = "paletteRowScale",
    )
    val animElevation by animateFloatAsState(
        targetValue = if (dragging) ReorderTokens.LIFT_ELEVATION_DP else 0f,
        animationSpec = reorderSpringSpec(),
        label = "paletteRowElevation",
    )
    val scale = if (activeDrag) animScale else 1f
    val elevation = if (activeDrag) animElevation else 0f
    val rowShape = RoundedCornerShape(10.dp)
    val rim = if (dragging) {
        Modifier.border(1.dp, accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA), rowShape)
    } else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = if (dragging) dragOffset else glide
                scaleY = scale
                shadowElevation = elevation.dp.toPx()
                shape = rowShape
                clip = false
            }
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                rowShape,
            )
            .then(rim)
            .drawBehind {
                if (!landing) return@drawBehind
                val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
                val y = if (landingAfter) size.height - linePx else 0f
                drawRect(accent, Offset(0f, y), Size(size.width, linePx))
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

@Composable
private fun PaletteDragHandle(
    color: Int,
    label: String,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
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
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        start.value()
                    },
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
            ChromeGlyph.DRAG_HANDLE.imageVector(),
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
