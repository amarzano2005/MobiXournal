package com.mobixournal.ui

import com.mobixournal.render.BarrelAction
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.EraserMode
import com.mobixournal.render.QuickAction

private val selectionGestureTools = setOf(EditorTool.SELECT, EditorTool.LASSO_SELECT)

internal fun heldGestureTool(action: BarrelAction, eraser: EraserMode): EditorTool? = when (action) {
    BarrelAction.SELECT -> EditorTool.SELECT
    BarrelAction.SELECT_LASSO -> EditorTool.LASSO_SELECT
    BarrelAction.ERASE -> eraser.editorTool()
    BarrelAction.HAND -> EditorTool.HAND
    else -> null
}

private fun EraserMode.editorTool() =
    if (this == EraserMode.WHOLE_STROKE) EditorTool.ERASER_WHOLE else EditorTool.ERASER

internal fun DrawingSurfaceView.toggleGestureTool(
    action: QuickAction,
    ui: EditorUiState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    val target = when (action) {
        QuickAction.TOGGLE_ERASER -> settings.toggleEraserMode.editorTool()
        QuickAction.TOGGLE_ERASER_PARTIAL -> EditorTool.ERASER
        QuickAction.TOGGLE_ERASER_WHOLE -> EditorTool.ERASER_WHOLE
        QuickAction.TOGGLE_SELECT -> settings.toggleSelectionTool
        QuickAction.TOGGLE_SELECT_MARQUEE -> EditorTool.SELECT
        QuickAction.TOGGLE_SELECT_LASSO -> EditorTool.LASSO_SELECT
        else -> return
    }
    val previous = ui.tool
    val family = if (target in ERASER_TOOLS) ERASER_TOOLS else selectionGestureTools
    val exactVariant = action != QuickAction.TOGGLE_ERASER && action != QuickAction.TOGGLE_SELECT
    ui.toggleFamilyTool(target, family, exactVariant)
    val group = TOOL_GROUPS.firstOrNull { ui.tool in family && ui.tool in it.tools }
    val faced = if (group == null) settings else settings.copy(
        toolGroupSelections = group.withSelection(settings.toolGroupSelections, ui.tool),
    )
    activateTool(ui.tool, ui, faced, onSettingsChange, previous)
}
