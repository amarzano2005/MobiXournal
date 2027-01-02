package com.mobixournal.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.applyOrRecolorTextSelectionStyle
import com.mobixournal.render.clearTextSelection
import com.mobixournal.render.copyTextSelection
import com.mobixournal.render.seedAppliedSelectionStyles
import com.mobixournal.render.selectedPdfText
import com.mobixournal.render.textSelectionIdentity
import com.mobixournal.render.toggleTextSelectionStyle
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
    safeInsets: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val paneIndex = ui.panes.indexOf(pane).coerceAtLeast(0)
    val editingLiving = ui.isEditingLivingInPane(paneIndex)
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
            safeInsets = safeInsets,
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
            safeInsets = safeInsets,
            modifier = modifier,
        )
    }
    // The PDF text bar (v2): Copy | Highlight/Underline/Strike | Find + 5 centered swatches.
    DialogPresence(pane.textSelectionPhase.showsBar && pane.textSelectionRect != null) {
        val selectedQuery = pane.surface?.selectedPdfText()?.trim().orEmpty()
        val canFind = selectedQuery.length in 1..60 && !selectedQuery.contains('\n')
        TextSelectionAnchor(
            pane = pane,
            canvasSizePx = canvasSizePx,
            palette = pane.pdfAnnotationPalette,
            penColors = settings.penColors,
            highlighterColors = settings.highlighterColors,
            safeInsets = safeInsets,
            initialStyles = pane.surface?.seedAppliedSelectionStyles().orEmpty(),
            selectionKey = pane.surface?.textSelectionIdentity(),
            onCopy = { pane.surface?.copyTextSelection() },
            onSelectStyle = { kind ->
                pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withActive(kind)
            },
            onToggleStyle = { kind, color ->
                pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withActive(kind).withColor(kind, color)
                pane.surface?.toggleTextSelectionStyle(kind, color) == true
            },
            onApplyStyleColor = { kind, color ->
                pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withActive(kind).withColor(kind, color)
                pane.surface?.applyOrRecolorTextSelectionStyle(kind, color)
            },
            onPickColor = { kind, color ->
                pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withColor(kind, color)
            },
            onFind = if (!canFind) null else ({
                pane.searchQuery = selectedQuery
                pane.searchOpen = true
                pane.surface?.clearTextSelection()
            }),
            onDeselect = { pane.surface?.clearTextSelection() },
            canEdit = !pane.isReadOnly,
            modifier = modifier,
        )
    }
    // Tap-to-Edit pill for existing highlights, underlines, and strikethroughs on PDF pages.
    DialogPresence(pane.activePdfAnnotation != null && !editingLiving) {
        PdfAnnotationEditAnchor(
            pane = pane,
            canvasSizePx = canvasSizePx,
            penColors = settings.penColors,
            highlighterColors = settings.highlighterColors,
            safeInsets = safeInsets,
            modifier = modifier,
        )
    }
}
