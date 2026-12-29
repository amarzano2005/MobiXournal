package com.mobixournal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ReorderMath
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberClosingArgument

/**
 * A compact, scrollable row of pen parameter presets with inline edit/delete/add controls
 * and horizontal long-press drag-to-reorder.
 */
@Composable
fun PenPresetsRow(
    presets: List<PenPreset>,
    selectedPresetId: String?,
    currentMinPressure: Float,
    currentMultiplier: Float,
    onSelectPreset: (PenPreset) -> Unit,
    onUpdatePresets: (presets: List<PenPreset>, newSelectedId: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renameTarget by remember { mutableStateOf<PenPreset?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Presets", style = MaterialTheme.typography.labelMedium)
        PenPresetsChipsTrack(
            presets = presets,
            selectedPresetId = selectedPresetId,
            onSelectPreset = onSelectPreset,
            onEditPreset = { renameTarget = it },
            onDeletePreset = { preset ->
                val updated = removePenPreset(presets, preset.id)
                val fallbackId = if (selectedPresetId == preset.id) updated.firstOrNull()?.id else selectedPresetId
                onUpdatePresets(updated, fallbackId)
            },
            onReorder = { from, to ->
                val reordered = ReorderMath.moveItem(presets, from, to)
                if (reordered !== presets) onUpdatePresets(reordered, selectedPresetId)
            },
            onAddPreset = { showAddDialog = true },
        )
    }

    DialogPresence(renameTarget != null) {
        val target = rememberClosingArgument(renameTarget) ?: return@DialogPresence
        RenamePenPresetDialog(
            preset = target,
            onConfirm = { newName ->
                onUpdatePresets(renamePenPreset(presets, target.id, newName), null)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    DialogPresence(showAddDialog) {
        NewPenPresetDialog(
            initialMinPressure = currentMinPressure,
            initialMultiplier = currentMultiplier,
            onConfirm = { name ->
                val newPreset = PenPreset(
                    id = PenPreset.slugId(name) + "-" + System.currentTimeMillis().toString().takeLast(4),
                    name = name,
                    minimumPressure = currentMinPressure,
                    pressureMultiplier = currentMultiplier,
                )
                onUpdatePresets(addOrUpdatePenPreset(presets, newPreset), newPreset.id)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun PenPresetsChipsTrack(
    presets: List<PenPreset>,
    selectedPresetId: String?,
    onSelectPreset: (PenPreset) -> Unit,
    onEditPreset: (PenPreset) -> Unit,
    onDeletePreset: (PenPreset) -> Unit,
    onReorder: (from: Int, to: Int) -> Unit,
    onAddPreset: () -> Unit,
) {
    val reorder = remember { ReorderListState() }
    LaunchedEffect(presets.size) { reorder.cancel() }
    val view = LocalView.current
    val landing = if (reorder.from >= 0) reorder.landing(presets.size) else -1
    LaunchedEffect(landing) {
        if (reorder.from >= 0 && landing >= 0) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }
    val scroll = rememberScrollState()
    val dark = chromeIsDark()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll, enabled = reorder.from < 0),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        presets.forEachIndexed { index, preset ->
            key(preset.id) {
                ReorderableItemContainer(
                    state = reorder,
                    index = index,
                    count = presets.size,
                    axis = ReorderAxis.Horizontal,
                    shape = SettingsActionShape,
                    liftedColor = Color.Transparent,
                    restingColor = Color.Transparent,
                    showLandingLine = false,
                    showLiftRim = false,
                ) {
                    PenPresetChip(
                        preset = preset,
                        selected = preset.id == selectedPresetId,
                        canDelete = presets.size > 1,
                        canReorder = presets.size > 1,
                        index = index,
                        count = presets.size,
                        reorder = reorder,
                        onSelect = { onSelectPreset(preset) },
                        onEdit = { onEditPreset(preset) },
                        onDelete = { onDeletePreset(preset) },
                        onReorder = onReorder,
                    )
                }
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
            modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onAddPreset),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = "Add new preset",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun PenPresetChip(
    preset: PenPreset,
    selected: Boolean,
    canDelete: Boolean,
    canReorder: Boolean,
    index: Int,
    count: Int,
    reorder: ReorderListState,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReorder: (from: Int, to: Int) -> Unit,
) {
    val dark = chromeIsDark()
    val haptics = LocalHapticFeedback.current
    val latestIndex by rememberUpdatedState(index)
    val latestCount by rememberUpdatedState(count)
    val latestCanReorder by rememberUpdatedState(canReorder)
    val latestOnReorder by rememberUpdatedState(onReorder)
    val border = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val fill = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Surface(
        shape = SettingsActionShape,
        color = fill,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(SettingsActionShape)
            .clickable(onClick = onSelect)
            .pointerInput(preset.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        if (!latestCanReorder) return@detectDragGesturesAfterLongPress
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        reorder.start(latestIndex)
                    },
                    onDrag = { change, amount ->
                        if (!latestCanReorder) return@detectDragGesturesAfterLongPress
                        change.consume()
                        reorder.by(amount.x)
                    },
                    onDragEnd = {
                        if (!latestCanReorder) return@detectDragGesturesAfterLongPress
                        val from = latestIndex
                        reorder.drop(latestCount)?.let { to -> latestOnReorder(from, to) }
                    },
                    onDragCancel = { if (latestCanReorder) reorder.cancel() },
                )
            },
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 2.dp, end = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                preset.name,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onEdit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Edit ${preset.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (canDelete) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Delete ${preset.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

/** Dialog to rename a preset; prefilled with the current name and a quick-clear icon. */
@Composable
fun RenamePenPresetDialog(
    preset: PenPreset,
    onConfirm: (newName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(preset.id) { mutableStateOf(preset.name) }
    FloatingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit preset", style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Preset name") },
                singleLine = true,
                trailingIcon = if (name.isNotEmpty()) {
                    {
                        IconButton(onClick = { name = "" }, modifier = Modifier.size(24.dp)) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Clear preset name",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

/** Dialog to save a new preset from the current pressure parameters. */
@Composable
fun NewPenPresetDialog(
    initialMinPressure: Float = PenPreset.FACTORY_DEFAULT_MIN_PRESSURE,
    initialMultiplier: Float = PenPreset.FACTORY_DEFAULT_MULTIPLIER,
    onConfirm: (name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val minLabel = String.format(java.util.Locale.ROOT, "%.2f×", initialMinPressure)
    val multLabel = String.format(java.util.Locale.ROOT, "%.2f×", initialMultiplier)
    FloatingDialog(
        onDismissRequest = onDismiss,
        title = { Text("New pen preset", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Saves the current pressure settings ($minLabel / $multLabel) as a reusable preset.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Preset name") },
                    placeholder = { Text("e.g. Soft pencil") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
