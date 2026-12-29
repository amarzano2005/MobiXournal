package com.mobixournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.mobixournal.render.LivingEditTarget
import com.mobixournal.render.Placement
import com.mobixournal.render.setHiddenTextElement

/**
 * Open the editor a **living element** stands behind: the cell editor for a table, the anchored
 * inspector for a plot or a component, the readout panel for a parametric figure.
 *
 * One function rather than the same `when` at every entry point (the canvas double-tap and the
 * selection bar's **Edit** button), so a family cannot gain an editor in one place and miss it in the
 * other — the failure the user reports as "this thing can be edited, but not from here".
 */
fun EditorUiState.openLivingEditor(target: LivingEditTarget, paneIndex: Int = 0) {
    when (target) {
        is LivingEditTarget.TableCell ->
            openTableInspector(target.table, target.row, target.col, paneIndex)
        is LivingEditTarget.Plot -> openPlotInspector(target.plot, paneIndex)
        is LivingEditTarget.Circuit -> openCircuitInspector(target.circuit, paneIndex)
        is LivingEditTarget.Shape -> openShapeInspector(target.shape, paneIndex)
        is LivingEditTarget.MathBlock -> openMathBlockEditor(target.block, paneIndex)
        is LivingEditTarget.TexImage -> openTexImageEditor(target.tex, paneIndex)
        is LivingEditTarget.Spline -> openSplineInspector(target.spline, paneIndex)
    }
}

/**
 * A **LaTeX tap** that landed on a formula: open *that* formula's editor, the same command the double-tap
 * gives it, and answer true. Paper answers false, and the slot asks for the source as it always did.
 */
fun EditorUiState.openPlacedTex(placement: Placement, paneIndex: Int = 0): Boolean {
    val block = placement.math ?: return false
    openLivingEditor(LivingEditTarget.MathBlock(block), paneIndex)
    return true
}

/** Close pane-scoped living editors and stale inline text sessions on Split exit or tab changes. */
@Composable
internal fun EditorPaneEditorsLifecycleEffect(
    ui: EditorUiState,
    splitView: Boolean,
    tabs: List<TabsUiState>,
) {
    LaunchedEffect(splitView) {
        if (!splitView) {
            ui.dismissLivingEditors(paneIndex = 1)
            if (ui.inlineTextSession?.paneIndex == 1) {
                commitActiveInlineText(ui, paneIndex = 1)
            }
        }
    }
    val activeTabIds = tabs.map { it.activeTabId }
    val previousTabIds = remember { mutableListOf<String?>() }
    LaunchedEffect(activeTabIds) {
        activeTabIds.forEachIndexed { index, currentId ->
            val previousId = previousTabIds.getOrNull(index)
            if (previousId != null && previousId != currentId) {
                ui.dismissLivingEditors(paneIndex = index)
                val session = ui.inlineTextSession
                if (session != null && session.paneIndex == index) {
                    ui.pane(index).surface?.setHiddenTextElement(null)
                    ui.inlineTextSession = null
                    ui.activeInlineTextState = null
                }
            }
        }
        previousTabIds.clear()
        previousTabIds.addAll(activeTabIds)
    }
}

/** Wrap tab actions so an active inline text session on pane [paneIndex] commits before switching away. */
internal fun wrapTabsWithInlineCommit(ui: EditorUiState, tabs: List<TabsUiState>): List<TabsUiState> =
    tabs.mapIndexed { idx, tabState ->
        tabState.copy(
            onSelect = { target -> commitActiveInlineText(ui, paneIndex = idx); tabState.onSelect(target) },
            onClose = { target -> commitActiveInlineText(ui, paneIndex = idx); tabState.onClose(target) },
            onNew = { commitActiveInlineText(ui, paneIndex = idx); tabState.onNew() },
            onMove = { target -> commitActiveInlineText(ui, paneIndex = idx); tabState.onMove(target) },
        )
    }
