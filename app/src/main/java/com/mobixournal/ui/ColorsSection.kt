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

private enum class PaletteTarget { PEN, HIGHLIGHTER }

/**
 * The pen and highlighter palettes and favourite colours:
 * - **Favourite colours**: the three quick-pick colours shown in the rail's Colour & size slot for pen
 *   and highlighter.
 * - **Pen palette**: the swatches offered for pen, text, shapes and mixed selections.
 * - **Highlighter palette**: the swatches offered for the highlighter tool and highlighter-only selections.
 */
@Composable
fun ColorsSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    var editing by remember { mutableStateOf<Pair<PaletteTarget, Int>?>(null) }
    var favoriteEditing by remember { mutableStateOf<Pair<EditorTool, Int>?>(null) }

    SettingsGroup("Favorite colors") {
        SettingsNote("Quick-pick colors shown in the toolbar color capsule. Tap any swatch to customize.")
        FavoritesEditor(settings, onEdit = { tool, index -> favoriteEditing = tool to index })
        val favDefaults = settings.copy(
            penFavorites = AppSettings().penFavorites,
            highlighterFavorites = AppSettings().highlighterFavorites,
        )
        SettingsResetFooter(enabled = favDefaults != settings, onReset = { onChange(favDefaults) })
    }

    PaletteSectionGroup(
        title = "Pen palette",
        note = "Color swatches for pen, text, shapes and shortcuts. Drag the handle to reorder, or use the edit and delete buttons.",
        colors = settings.penColors,
        factoryDefault = PEN_COLORS,
        onUpdate = { updated -> onChange(settings.copy(penColors = updated)) },
        onEdit = { editing = PaletteTarget.PEN to it },
        onDelete = { color -> deletePaletteColor(settings, PaletteTarget.PEN, color, onChange) },
        onReset = {
            editing = null
            onChange(settings.copy(penColors = PEN_COLORS))
        },
    )

    PaletteSectionGroup(
        title = "Highlighter palette",
        note = "Color swatches for the highlighter tool. Drag the handle to reorder, or use the edit and delete buttons.",
        colors = settings.highlighterColors,
        factoryDefault = AppSettings.HIGHLIGHTER_COLORS,
        onUpdate = { updated -> onChange(settings.copy(highlighterColors = updated)) },
        onEdit = { editing = PaletteTarget.HIGHLIGHTER to it },
        onDelete = { color -> deletePaletteColor(settings, PaletteTarget.HIGHLIGHTER, color, onChange) },
        onReset = {
            editing = null
            onChange(settings.copy(highlighterColors = AppSettings.HIGHLIGHTER_COLORS))
        },
    )

    DialogPresence(favoriteEditing != null) {
        // Held past the flag so the picker still knows which dot it is editing while it closes.
        val (tool, index) = rememberClosingArgument(favoriteEditing) ?: return@DialogPresence
        val terna = if (tool == EditorTool.HIGHLIGHTER) settings.highlighterFavorites else settings.penFavorites
        val palette = if (tool == EditorTool.HIGHLIGHTER) settings.highlighterColors else settings.penColors
        CustomColorPickerDialog(
            initial = terna.getOrElse(index) { settings.customColor ?: AppSettings.DEFAULT_CUSTOM_COLOR },
            palette = palette,
            onConfirm = { newColor ->
                onChange(assignFavorite(settings, tool, index, newColor))
                favoriteEditing = null
            },
            onDismiss = { favoriteEditing = null },
        )
    }

    DialogPresence(editing != null) {
        val (target, index) = rememberClosingArgument(editing) ?: return@DialogPresence
        val palette = if (target == PaletteTarget.HIGHLIGHTER) settings.highlighterColors else settings.penColors
        val safeIndex = index.coerceIn(0, palette.size)
        val isNew = safeIndex == palette.size
        val initial = if (isNew) settings.customColor ?: AppSettings.DEFAULT_CUSTOM_COLOR else palette[safeIndex]
        CustomColorPickerDialog(
            initial = initial,
            palette = palette,
            onConfirm = { newColor ->
                onChange(commitPaletteEdit(settings, target, palette, safeIndex, isNew, newColor))
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun PaletteSectionGroup(
    title: String,
    note: String,
    colors: List<Int>,
    factoryDefault: List<Int>,
    onUpdate: (List<Int>) -> Unit,
    onEdit: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onReset: () -> Unit,
) {
    SettingsGroup(title) {
        SettingsNote(note)
        PaletteRows(colors = colors, onUpdate = onUpdate, onEdit = onEdit, onDelete = onDelete)
        SettingsActionBar(top = 8.dp, bottom = 4.dp) {
            OutlinedButton(
                onClick = { onEdit(colors.size) },
                enabled = colors.size < AppSettings.MAX_PEN_COLORS,
                shape = SettingsActionShape,
                contentPadding = SettingsCommandPadding,
            ) {
                Text("Add color")
            }
        }
        SettingsResetFooter(enabled = colors != factoryDefault, onReset = onReset)
    }
}

private fun commitPaletteEdit(
    settings: AppSettings,
    target: PaletteTarget,
    palette: List<Int>,
    index: Int,
    isNew: Boolean,
    newColor: Int,
): AppSettings {
    val updated = if (isNew) {
        (palette + newColor).distinct()
    } else {
        palette.toMutableList().also { it[index] = newColor }.distinct()
    }
    return if (target == PaletteTarget.HIGHLIGHTER) {
        settings.copy(highlighterColors = updated)
    } else {
        val keys = if (isNew) settings.colorShortcutKeys
        else rekeyColorShortcut(settings.colorShortcutKeys, palette[index], newColor)
        settings.copy(penColors = updated, colorShortcutKeys = keys)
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
private fun PaletteRows(
    colors: List<Int>,
    onUpdate: (List<Int>) -> Unit,
    onEdit: (Int) -> Unit,
    onDelete: (Int) -> Unit,
) {
    val viewport = LocalSettingsScrollViewport.current
    val drag = remember { PaletteDragState() }
    val scrollPx = (viewport?.state?.value ?: 0).toFloat()
    val landing = drag.landing(scrollPx, colors.size)
    PaletteAutoScroll(drag = drag, viewport = viewport)

    fun dropDrag() {
        val to = drag.landing((viewport?.state?.value ?: 0).toFloat(), colors.size)
        if (drag.from in colors.indices && to != drag.from) {
            onUpdate(movePaletteColor(colors, drag.from, to))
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
                onDelete = { onDelete(color) },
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

private fun deletePaletteColor(
    settings: AppSettings,
    target: PaletteTarget,
    color: Int,
    onChange: (AppSettings) -> Unit,
) {
    if (target == PaletteTarget.HIGHLIGHTER) {
        if (settings.highlighterColors.size <= 1) return
        onChange(settings.copy(highlighterColors = settings.highlighterColors - color))
        return
    }
    if (settings.penColors.size <= 1) return
    onChange(
        settings.copy(
            penColors = settings.penColors - color,
            colorShortcutKeys = settings.colorShortcutKeys - color,
        ),
    )
}
