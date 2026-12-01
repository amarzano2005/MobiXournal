package com.mobixournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.mobixournal.render.clearTextSelection
import com.mobixournal.render.copyTextSelection
import com.mobixournal.render.highlightTextSelection
import com.mobixournal.render.strikethroughTextSelection
import com.mobixournal.render.underlineTextSelection
import com.mobixournal.ui.theme.DialogPresence

/**
 * **Both of a pane's selection bars**, in one place: the element selection's action bar and the PDF text
 * selection's Copy/Highlight bar.
 *
 * Neither belongs on the bottom edge of the screen — each rides with what it acts on, so the tint that
 * says what is selected is never covered by the controls for it, and a hand holding the stylus does not
 * reach across the page to use them. They are hosted together because they are one decision ("what does
 * this pane float over its own page") and because the canvas passes five numbers and adds one call instead
 * of carrying two branches of its own (`SourceStructureTest` caps a file's length).
 */
@Composable
internal fun PaneSelectionBars(
    pane: PaneState,
    ui: EditorUiState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    canvasSizePx: IntSize,
    modifier: Modifier = Modifier,
) {
    val editingLiving = ui.editingTableCell != null || ui.editingPlot != null ||
        ui.editingCircuit != null || ui.editingShape != null
    // Selection bar and paste-only stand-in are separate floating surfaces in different places
    // (selection rect vs bottom-centre), so each owns its own DialogPresence and never jumps or
    // snaps width across the canvas when transitioning between the two states.
    val showSelectionBar = pane.selectionRect != null && !editingLiving
    DialogPresence(showSelectionBar) {
        SelectionActionAnchor(
            pane = pane,
            ui = ui,
            settings = settings,
            onSettingsChange = onSettingsChange,
            canvasSizePx = canvasSizePx,
            modifier = modifier,
        )
    }
    val showPastePill = pane.selectionRect == null && canPasteOnCanvas(pane, ui) && !editingLiving
    DialogPresence(showPastePill) {
        PasteActionAnchor(
            pane = pane,
            ui = ui,
            settings = settings,
            onSettingsChange = onSettingsChange,
            canvasSizePx = canvasSizePx,
            modifier = modifier,
        )
    }
    // The PDF text bar: Copy, Highlight, Underline, Strikethrough + quick-pick colour swatches.
    DialogPresence(pane.textSelectionPhase.showsBar && pane.textSelectionRect != null) {
        val highlightColor = pane.pdfQuickColor ?: settings.highlighterColor
        val penColor = pane.pdfQuickColor ?: settings.lastColor
        val penWidth = settings.lastWidth.toDouble()
        TextSelectionAnchor(
            pane = pane,
            canvasSizePx = canvasSizePx,
            onCopy = { pane.surface?.copyTextSelection() },
            onHighlight = { pane.surface?.highlightTextSelection(highlightColor) },
            // Underline and Strikethrough always use the pen's ink/width (or quick-colour override), never the highlighter's.
            onUnderline = { pane.surface?.underlineTextSelection(penColor, penWidth) },
            onStrikethrough = { pane.surface?.strikethroughTextSelection(penColor, penWidth) },
            quickColor = pane.pdfQuickColor,
            onPickQuickColor = { chosen ->
                pane.pdfQuickColor = if (pane.pdfQuickColor == chosen) null else chosen
            },
            onDeselect = { pane.surface?.clearTextSelection() },
            canEdit = !pane.isReadOnly,
            modifier = modifier,
        )
    }
}
