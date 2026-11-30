package com.mobixournal.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.render.LayerInfo
import com.mobixournal.ui.theme.DialogPresence
import kotlinx.coroutines.flow.first

private val LayerMenuInset = 12.dp
private val LayerLeadingIconSize = 16.dp

/**
 * The layer manager: a top-down list of the visible page's layers, each row toggling visibility,
 * selecting the active layer (where new ink lands), drag reordering, merging into the
 * layer below, renaming, and deleting; plus "Add layer" and — when something is selected — "Move selection here".
 */
@Composable
internal fun LayersPopupButton(callbacks: ToolbarLayerCallbacks) {
    var renaming by remember { mutableStateOf(-1) }
    var renameLabel by remember { mutableStateOf("") }
    var renameDialogMounted by remember { mutableStateOf(false) }
    var menuSuspended by remember { mutableStateOf(false) }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(renaming, renameDialogMounted) {
        if (menuSuspended && renaming < 0 && !renameDialogMounted) {
            // Return to the toolbar anchor only after the dialog window and keyboard have left.
            withFrameNanos { }
            snapshotFlow { ime.getBottom(density) }.first { it == 0 }
            menuSuspended = false
        }
    }
    ToolbarPopupButton(
        icon = Icons.Outlined.Layers,
        contentDescription = "Layers",
        dismissOnBackPress = false,
        animateSize = true,
        flushBottom = true,
        menuSuspended = menuSuspended,
    ) { _ ->
        MenuHeading("Layers", horizontalInset = LayerMenuInset)
        LayerDragList(callbacks.layers, callbacks.onMoveLayer) { info, grip ->
            LayerRow(
                info = info,
                grip = grip,
                canDelete = callbacks.layers.size > 1,
                canMergeDown = info.index > 0,
                hasSelection = callbacks.hasSelection,
                onActivate = { callbacks.onActivateLayer(info.index) },
                onToggleHidden = { callbacks.onToggleLayerHidden(info.index, info.visible) },
                onRename = {
                    menuSuspended = true
                    renaming = info.index
                    renameLabel = info.label
                },
                onDelete = { callbacks.onDeleteLayer(info.index) },
                onMergeDown = { callbacks.onMergeLayerDown(info.index) },
                onMoveSelectionHere = { callbacks.onMoveSelectionToLayer(info.index) },
            )
        }
        DropdownMenuItem(
            modifier = Modifier.fillMaxWidth(),
            text = { Text("Add layer") },
            leadingIcon = {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(LayerLeadingIconSize))
            },
            onClick = callbacks.onAddLayer,
            contentPadding = PaddingValues(horizontal = LayerMenuInset),
        )
    }
    DialogPresence(renaming >= 0) {
        DisposableEffect(Unit) {
            renameDialogMounted = true
            onDispose { renameDialogMounted = false }
        }
        RenameDialog(
            title = "Rename layer",
            label = "Layer name",
            initialValue = renameLabel,
            onConfirm = { name -> callbacks.onRenameLayer(renaming, name); renaming = -1 },
            onDismiss = { renaming = -1 },
        )
    }
}

/** Activation, layer actions and the reorder grip are independent targets. */
@Composable
private fun LayerRow(
    info: LayerInfo,
    grip: @Composable () -> Unit,
    canDelete: Boolean,
    canMergeDown: Boolean,
    hasSelection: Boolean,
    onActivate: () -> Unit,
    onToggleHidden: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMergeDown: () -> Unit,
    onMoveSelectionHere: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = LayerMenuInset, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onActivate),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (info.active) Icons.Outlined.Circle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (info.active) "Active layer" else "Make active",
                tint = if (info.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(LayerLeadingIconSize),
            )
            Spacer(Modifier.width(6.dp))
            Text(info.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onToggleHidden, modifier = Modifier.size(32.dp)) {
            Icon(
                if (info.visible) ChromeGlyph.VISIBILITY.imageVector() else ChromeGlyph.VISIBILITY_OFF.imageVector(),
                contentDescription = if (info.visible) "Hide layer" else "Show layer",
            )
        }
        IconButton(onClick = onMergeDown, enabled = canMergeDown, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Outlined.Merge, contentDescription = "Merge layer down")
        }
        if (hasSelection) {
            IconButton(onClick = onMoveSelectionHere, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.HighlightAlt, contentDescription = "Move selection here")
            }
        }
        IconButton(onClick = onRename, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Outlined.Edit, contentDescription = "Rename layer")
        }
        IconButton(onClick = onDelete, enabled = canDelete, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Outlined.Delete, contentDescription = "Delete layer")
        }
        grip()
    }
}
