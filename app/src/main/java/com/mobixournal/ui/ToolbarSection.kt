package com.mobixournal.ui

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** The Main Toolbar's reorderable button list, with user-editable dividers. */
@Composable
internal fun MainToolbarButtons(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsNote("Toggle switch to show or hide; drag the handle to reorder tools or dividers. Pages and Layers remain pinned at bottom.")
    val items = orderedRailItems(settings.railOrder).filterNot { it.id in PINNED_RAIL_IDS }
    val currentIds = items.map { it.id }
    ReorderableRowList(
        items = items,
        hidden = settings.railHidden,
        onOrder = { onChange(settings.copy(railOrder = it)) },
        onHidden = { onChange(settings.copy(railHidden = it)) },
        onDelete = { id -> onChange(settings.copy(railOrder = currentIds - id)) },
    )
    AddDividerRow {
        onChange(settings.copy(railOrder = currentIds + nextDividerId(currentIds)))
    }
}

/**
 * The Secondary Toolbar's reorderable button list (tools and movable dividers). Its figure buttons
 * mirror the Shapes submenu, so a reorder or hide here is written through to
 * [AppSettings.shapeOrder] / [AppSettings.shapeHidden].
 */
@Composable
internal fun SecondaryToolbarButtons(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsNote("Figures, tools, and dividers in the top bar. Switch a tool off to hide it; drag the handle to reorder.")
    val items = orderedTopBarItems(settings.topBarOrder)
    val currentIds = items.map { it.id }
    ReorderableRowList(
        items = items,
        hidden = settings.secondaryToolbarHidden(),
        onOrder = { onChange(settings.withSecondaryToolbarOrder(it)) },
        onHidden = { newTopBarHidden ->
            val hiddenShapeNames = newTopBarHidden.mapNotNull { id ->
                TOP_BAR_ID_TO_FIGURE_TOOL[id]?.name
            }.toSet()
            val figureNames = FIGURE_TOOL_TO_TOP_BAR_ID.keys.map { it.name }.toSet()
            val newShapeHidden = (settings.shapeHidden - figureNames) + hiddenShapeNames
            onChange(settings.copy(topBarHidden = newTopBarHidden, shapeHidden = newShapeHidden))
        },
        onDelete = { id -> onChange(settings.copy(topBarOrder = currentIds - id)) },
    )
    AddDividerRow {
        onChange(settings.copy(topBarOrder = currentIds + nextDividerId(currentIds)))
    }
}

@Composable
private fun AddDividerRow(onAdd: () -> Unit) {
    SettingsActionBar(top = 6.dp, bottom = 4.dp) {
        OutlinedButton(onClick = onAdd, shape = SettingsActionShape, contentPadding = SettingsCommandPadding) {
            Text("Add divider")
        }
    }
}
