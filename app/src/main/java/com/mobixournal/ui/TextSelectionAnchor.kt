package com.mobixournal.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.PdfBarBox
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberClosingArgument

/**
 * The **PDF text selection's** bar: present only once the range has **settled**, positioned synchronously in
 * the layout pass via [placeOverPdfSpans] so frame 0 opens smoothly from the touched line without flicker or
 * mid-spring jumps.
 */
@Composable
internal fun TextSelectionAnchor(
    pane: PaneState,
    canvasSizePx: IntSize,
    palette: PdfAnnotationPalette,
    onCopy: () -> Unit,
    onSelectStyle: (PdfAnnotationKind) -> Unit,
    onApplyStyleColor: (PdfAnnotationKind, Int) -> Unit,
    onPickColor: ((PdfAnnotationKind, Int) -> Unit)? = null,
    onToggleStyle: ((PdfAnnotationKind, Int) -> Boolean)? = null,
    initialStyles: Map<PdfAnnotationKind, Int> = emptyMap(),
    selectionKey: Any? = Unit,
    onFind: (() -> Unit)? = null,
    onDeselect: () -> Unit,
    canEdit: Boolean = true,
    penColors: List<Int> = PenPalette.COLORS,
    highlighterColors: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val closing = LocalFloatingSurfaceClosing.current
    val activeNow = !closing && pane.textSelectionPhase.showsBar && pane.textSelectionRect != null
    val liveSpans = if (activeNow) pane.textSelectionSpans else null
    val spans = rememberClosingArgument(liveSpans) ?: return
    val active = rememberClosingArgument(
        if (activeNow) pane.textSelectionActiveSpan else null,
    )
    val avoid = rememberClosingArgument(
        if (activeNow) pane.textSelectionFocusHandle else null,
    )
    // Keep the Find slot and active-style state intact throughout the spring closing animation.
    val heldOnFind = remember { arrayOfNulls<(() -> Unit)?>(1) }
    if (activeNow) heldOnFind[0] = onFind
    val effectiveOnFind = heldOnFind[0]
    val effectiveSelectionKey = rememberClosingArgument(if (activeNow) selectionKey else null) ?: Unit
    val effectiveInitialStyles = rememberClosingArgument(if (activeNow) initialStyles else null).orEmpty()
    var preferAbove by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.placeOverPdfSpans(
            spans = spans.map { it.toBarBox() },
            active = active?.toBarBox(),
            avoid = avoid,
            canvasSizePx = canvasSizePx,
            safeInsets = safeInsets,
            onDirection = { above -> if (preferAbove != above) preferAbove = above },
        ),
    ) {
        TextSelectionBar(
            palette = palette,
            penColors = penColors,
            highlighterColors = highlighterColors,
            onCopy = onCopy,
            onSelectStyle = onSelectStyle,
            onApplyStyleColor = onApplyStyleColor,
            onPickColor = onPickColor,
            onToggleStyle = onToggleStyle,
            initialStyles = effectiveInitialStyles,
            selectionKey = effectiveSelectionKey,
            onFind = effectiveOnFind,
            onDeselect = onDeselect,
            canEdit = canEdit,
            modifier = Modifier.liquidGlassSpringAnimation(
                origin = TransformOrigin(0.5f, if (preferAbove) 1f else 0f),
            ),
        )
    }
}

/** A reported view-pixel band, in the placement's own currency. */
private fun android.graphics.RectF.toBarBox(): PdfBarBox = PdfBarBox(left, top, right, bottom)
