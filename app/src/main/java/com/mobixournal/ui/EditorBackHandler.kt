package com.mobixournal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import com.mobixournal.render.cancelSplineDraft
import com.mobixournal.render.clearBackgroundRegion
import com.mobixournal.render.clearSelection
import com.mobixournal.render.clearTextSelection

/**
 * The single transient surface the Android Back button peels off, ordered most-transient first.
 * Extracted as a pure value so Back priority is JVM-testable without Compose.
 */
internal enum class EditorBackAction {
    DISMISS_PLOT,
    DISMISS_TABLE_CELL,
    DISMISS_CIRCUIT,
    DISMISS_SHAPE,
    DISMISS_MATH_BLOCK,
    DISMISS_SPLINE,
    CANCEL_SPLINE_DRAFT,
    CANCEL_INLINE_TEXT,
    CLEAR_PDF_TEXT_SELECTION,
    CLEAR_ELEMENT_SELECTION,
    CLEAR_BACKGROUND_REGION,
    EXIT_FULL_PAGE,
    HIDE_PEN_DIAGNOSTICS,
    EXIT_APP,
}

internal fun resolveEditorBackAction(
    editingPlot: Boolean = false,
    editingTableCell: Boolean = false,
    editingCircuit: Boolean = false,
    editingShape: Boolean = false,
    editingMathBlock: Boolean = false,
    editingSpline: Boolean = false,
    splineDraftActive: Boolean = false,
    editingInlineText: Boolean = false,
    hasPdfTextSelection: Boolean = false,
    hasElementSelection: Boolean = false,
    hasBackgroundRegion: Boolean = false,
    fullPage: Boolean = false,
    penDiagnostics: Boolean = false,
): EditorBackAction = when {
    editingPlot -> EditorBackAction.DISMISS_PLOT
    editingTableCell -> EditorBackAction.DISMISS_TABLE_CELL
    editingCircuit -> EditorBackAction.DISMISS_CIRCUIT
    editingShape -> EditorBackAction.DISMISS_SHAPE
    editingMathBlock -> EditorBackAction.DISMISS_MATH_BLOCK
    editingSpline -> EditorBackAction.DISMISS_SPLINE
    splineDraftActive -> EditorBackAction.CANCEL_SPLINE_DRAFT
    editingInlineText -> EditorBackAction.CANCEL_INLINE_TEXT
    hasPdfTextSelection -> EditorBackAction.CLEAR_PDF_TEXT_SELECTION
    hasElementSelection -> EditorBackAction.CLEAR_ELEMENT_SELECTION
    hasBackgroundRegion -> EditorBackAction.CLEAR_BACKGROUND_REGION
    fullPage -> EditorBackAction.EXIT_FULL_PAGE
    penDiagnostics -> EditorBackAction.HIDE_PEN_DIAGNOSTICS
    else -> EditorBackAction.EXIT_APP
}

/**
 * The Android back button/gesture as a **navigation** control rather than a quit button.
 *
 * The editor is one screen with a stack of transient states layered on it — a selection, page-overview
 * edit mode, immersive full-page view, the pen-diagnostics panel. Back
 * peels off the topmost of those, one press at a time, and only leaves the app once none is left.
 *
 * Two kinds of layer are **not** handled here because they already handle themselves, and doing it
 * twice would eat two states per press:
 * - Compose dialogs ([androidx.compose.material3.AlertDialog]) and dropdown/popup menus dismiss on
 *   back through their own `onDismissRequest`.
 * - The Settings overlay owns a nested handler ([SettingsScreen]); being composed later, it wins the
 *   dispatcher and pops its section before closing itself.
 */
@Composable
fun EditorBackHandler(
    ui: EditorUiState,
    pane: PaneState,
    /** A document transfer is in flight; back is swallowed rather than acted on. */
    busy: Boolean,
    /** Nothing left to dismiss: leave the app (the activity's default back). */
    onExit: () -> Unit,
) {
    // Always enabled: the surface-owned states (selection) live outside Compose and so can't gate
    // this, and the last branch has to be able to fall through to the real back.
    BackHandler(enabled = true) {
        if (busy) return@BackHandler
        val surface = pane.surface
        when (
            resolveEditorBackAction(
                editingPlot = ui.editingPlot != null,
                editingTableCell = ui.editingTableCell != null,
                editingCircuit = ui.editingCircuit != null,
                editingShape = ui.editingShape != null,
                editingMathBlock = ui.editingMathBlock != null,
                editingSpline = ui.editingSpline != null,
                splineDraftActive = surface?.splineDraft?.active == true,
                editingInlineText = ui.inlineTextSession != null,
                hasPdfTextSelection = pane.hasTextSelection,
                hasElementSelection = pane.hasSelection,
                hasBackgroundRegion = pane.hasBackgroundRegion,
                fullPage = ui.fullPage,
                penDiagnostics = ui.penDiagnostics,
            )
        ) {
            EditorBackAction.DISMISS_PLOT -> ui.editingPlot = null
            EditorBackAction.DISMISS_TABLE_CELL -> ui.editingTableCell = null
            EditorBackAction.DISMISS_CIRCUIT -> ui.editingCircuit = null
            EditorBackAction.DISMISS_SHAPE -> ui.editingShape = null
            EditorBackAction.DISMISS_MATH_BLOCK -> ui.editingMathBlock = null
            EditorBackAction.DISMISS_SPLINE -> ui.editingSpline = null
            EditorBackAction.CANCEL_SPLINE_DRAFT -> surface?.cancelSplineDraft()
            EditorBackAction.CANCEL_INLINE_TEXT -> {
                ui.inlineTextSession = null
                ui.activeInlineTextState = null
                surface?.cancelTextEdit()
            }
            EditorBackAction.CLEAR_PDF_TEXT_SELECTION -> surface?.clearTextSelection()
            EditorBackAction.CLEAR_ELEMENT_SELECTION -> surface?.clearSelection()
            EditorBackAction.CLEAR_BACKGROUND_REGION -> surface?.clearBackgroundRegion()
            EditorBackAction.EXIT_FULL_PAGE -> ui.fullPage = false
            EditorBackAction.HIDE_PEN_DIAGNOSTICS -> ui.penDiagnostics = false
            EditorBackAction.EXIT_APP -> onExit()
        }
    }
}
