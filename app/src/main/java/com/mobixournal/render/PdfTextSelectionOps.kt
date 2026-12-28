/**
 * [DrawingSurfaceView]'s PDF text selection surface: anchoring a word/line/char range on the
 * extracted PDF text layer, extending the range, reporting screen bands to the chrome, copying to
 * the system clipboard, and stamping highlight/underline/strikethrough strokes.
 *
 * Extracted from `DrawingSurfaceSelection.kt` to keep each selection owner well under the
 * 700-line file budget.
 */
package com.mobixournal.render

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import com.mobixournal.format.XoppColor
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Stroke

// --- PDF text selection -------------------------------------------------------------------------

/** Down with the text-select tool: anchor the selection at the word the touch actually hits. */
internal fun DrawingSurfaceView.beginTextSelect(event: MotionEvent, pointerIndex: Int = 0) {
    if (beginTextSelectAt(event.getX(pointerIndex), event.getY(pointerIndex))) session.pointerId = event.getPointerId(pointerIndex)
}

/**
 * Anchor a PDF text selection at the word under ([x], [y]) in this view's px, answering whether the press
 * actually landed on one. The text-select tool and the **finger's long press** (`PdfLongPress.kt`) both enter
 * here, so a gesture that never had to pick a tool selects exactly what the tool would have.
 *
 * Entering is strict: a press in whitespace starts nothing, instead of grabbing the nearest word from across
 * the page. The slack is a press radius of screen dp, converted at this page's zoom and bounded in page points
 * by `PdfHitTolerance`. Nothing is written, so this is also the route a read-only document keeps.
 */
internal fun DrawingSurfaceView.beginTextSelectAt(
    x: Float,
    y: Float,
    lineSelect: Boolean = false,
    charSelect: Boolean = false,
): Boolean {
    scroll.active = false; erasing = false; placing = false; ink.current = null
    val index = pdfTextIndex ?: return false
    val pageIndex = layout.pageAt(x + scrollX, y + scrollY)?.index ?: return false
    val box = layout.boxes.getOrNull(pageIndex) ?: return false
    val sheet = PdfSheetRef.of(pageAt(pageIndex) ?: return false) ?: return false
    val tol = PdfHitTolerance.ofScreenPx(
        PdfHitTolerance.PRESS_SLOP_DP * resources.displayMetrics.density.toDouble(),
        box.scale.toDouble(),
    )
    val ptX = box.toPtX(x, scrollX)
    val ptY = box.toPtY(y, scrollY)
    val range = when {
        lineSelect -> PdfTextSelection.selectLine(index, sheet, ptX, ptY, tol)
        charSelect -> PdfTextSelection.beginChar(index, sheet, ptX, ptY, tol)
        else -> PdfTextSelection.begin(index, sheet, ptX, ptY, tol)
    } ?: return false
    claimSelectionOwner(PaneSelectionOwner.PDF_TEXT)
    textSelecting = true
    textSelPage = pageIndex
    textSelAnchor = range.anchor
    textSelFocus = range.focus
    textHandleDrag.anchorChar = range.anchorChar
    textHandleDrag.focusChar = range.focusChar
    pdfTextState.quickColor = null
    onTextSelectionChanged?.invoke(true)
    render()
    return true
}

/** Drag: extend the selection to the character or word nearest the touch on the anchored sheet. */
internal fun DrawingSurfaceView.textSelectMove(event: MotionEvent) {
    val idx = event.trackedPointerIndex(session.pointerId); if (idx < 0) return
    val index = pdfTextIndex ?: return
    val box = layout.boxes.getOrNull(textSelPage) ?: return
    val sheet = PdfSheetRef.of(pageAt(textSelPage) ?: return) ?: return
    val current = currentTextRange(sheet)
    val ptX = box.toPtX(event.getX(idx), scrollX)
    val ptY = box.toPtY(event.getY(idx), scrollY)
    val extended = if (current.anchorChar >= 0) {
        PdfTextSelection.extendChar(index, current, sheet, ptX, ptY)
    } else {
        PdfTextSelection.extend(index, current, sheet, ptX, ptY)
    }
    if (extended.focus != textSelFocus || extended.focusChar != textHandleDrag.focusChar) {
        textSelFocus = extended.focus
        textHandleDrag.focusChar = extended.focusChar
        render()
    }
}

/**
 * The washed **bands** of the current selection, in this view's own px, in reading order.
 *
 * They come from [PdfSelectionSpans] — the very bands [drawTextSelection] paints — through the page's own
 * box, so the chrome hangs the action bar off the shape the reader sees highlighted instead of off an
 * approximation of it. One rect per line, columns never merged: the bar can be attached to *a line*.
 */
internal fun DrawingSurfaceView.textSelectionScreenSpans(): List<android.graphics.RectF> {
    val index = pdfTextIndex ?: return emptyList()
    if (textSelPage < 0 || textSelAnchor < 0) return emptyList()
    val box = layout.boxes.getOrNull(textSelPage) ?: return emptyList()
    val sheet = textSelectionSheet() ?: return emptyList()
    val words = PdfTextSelection.boxes(index, currentTextRange(sheet))
    return PdfSelectionSpans.of(words).map { span ->
        android.graphics.RectF(
            (span.left * box.scale + box.leftPx - scrollX).toFloat(),
            (span.top * box.scale + box.topPx - scrollY).toFloat(),
            (span.right * box.scale + box.leftPx - scrollX).toFloat(),
            (span.bottom * box.scale + box.topPx - scrollY).toFloat(),
        )
    }
}

/**
 * The union of the selected passages' bands — the whole passage's box, or null when nothing is selected.
 * The bar no longer hangs from it (it follows the endpoint's line), but the chrome still needs the box for
 * `PaneState` and for a reader that has to know *whether* something is selected.
 */
internal fun DrawingSurfaceView.textSelectionScreenRect(): android.graphics.RectF? {
    val spans = textSelectionScreenSpans()
    if (spans.isEmpty()) return null
    val union = android.graphics.RectF(spans.first())
    for (i in 1 until spans.size) union.union(spans[i])
    return union
}

/**
 * The band the **focus** end of the range is on — the line under the reader's finger — or null when that
 * word's box cannot be mapped. This is what the bar is anchored to: a passage of six lines puts its actions
 * beside the line being extended, not under the middle of the block.
 */
internal fun DrawingSurfaceView.textSelectionActiveScreenSpan(): android.graphics.RectF? {
    val index = pdfTextIndex ?: return null
    if (textSelPage < 0 || textSelFocus < 0) return null
    val box = layout.boxes.getOrNull(textSelPage) ?: return null
    val sheet = textSelectionSheet() ?: return null
    val word = index.words(sheet.pageNo).getOrNull(textSelFocus) ?: return null
    val middle = ((word.top + word.bottom) / 2.0 * box.scale + box.topPx - scrollY).toFloat()
    return textSelectionScreenSpans().firstOrNull { middle >= it.top && middle <= it.bottom }
}

/**
 * The phase the bar reads: absent with no range, **being made** while a pointer holds it, settled once the
 * pointer is let go. The transitions themselves are the shared [PdfTextActionLifecycle]; the surface only
 * reports which state it is in.
 */
internal fun DrawingSurfaceView.textSelectionActionPhase(): PdfTextActionPhase = when {
    !hasTextSelection() -> PdfTextActionPhase.ABSENT
    textSelecting -> PdfTextActionPhase.EXTENDING
    else -> PdfTextActionPhase.SETTLED
}

/** Everything the chrome needs about the PDF text selection, or null when there is none. */
internal fun DrawingSurfaceView.textSelectionReport(): TextSelectionReport? {
    val spans = textSelectionScreenSpans()
    val union = textSelectionScreenRect() ?: return null
    return TextSelectionReport(
        union = union,
        spans = spans,
        active = textSelectionActiveScreenSpan(),
        phase = textSelectionActionPhase(),
    )
}

/**
 * The PDF **sheet** this view's text selection reads its words from: the selected page's own
 * `Background.Pdf.pageNo`, never its position in the notebook — a reordered or repeated sheet would answer
 * another page's words (`PdfSheetRef`).
 */
internal fun DrawingSurfaceView.textSelectionSheet(): PdfSheetRef? =
    if (textSelPage < 0) null else pageAt(textSelPage)?.let { PdfSheetRef.of(it) }

/** True while a PDF-text selection is active (drives the Copy affordance). */
fun DrawingSurfaceView.hasTextSelection(): Boolean = textSelPage >= 0 && textSelAnchor >= 0

/** Copy the selected PDF text to the Android system clipboard. */
fun DrawingSurfaceView.copyTextSelection() {
    val index = pdfTextIndex ?: return
    if (!hasTextSelection()) return
    val sheet = textSelectionSheet() ?: return
    val text = PdfTextSelection.text(index, currentTextRange(sheet))
    if (text.isEmpty()) return
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText("PDF text", text))
    // Android 13+ (API 33+) shows its own system clipboard confirmation banner automatically.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        pdfTextState.onToast?.invoke("Copied to clipboard")
    }
}

private fun DrawingSurfaceView.commitTextSelectionStrokes(build: (List<PdfWord>) -> List<Stroke>): Boolean {
    val index = pdfTextIndex ?: return false
    if (isReadOnly || !hasTextSelection()) return false
    val sheet = textSelectionSheet() ?: return false
    val words = PdfTextSelection.boxes(index, currentTextRange(sheet))
    if (words.isEmpty()) return false
    val strokes = build(words)
    if (strokes.isEmpty()) return false
    val before = doc
    strokes.forEach { appendStroke(textSelPage, it) }
    history.record(before)
    relayout()
    notifyHistory()
    render()
    return true
}

/** Return the current PDF selection as plain text (or empty when none). */
fun DrawingSurfaceView.selectedPdfText(): String {
    val index = pdfTextIndex ?: return ""
    if (!hasTextSelection()) return ""
    val sheet = textSelectionSheet() ?: return ""
    return PdfTextSelection.text(index, currentTextRange(sheet))
}

/** Highlight selected PDF words in [color] as one undo step and clear the selection. */
fun DrawingSurfaceView.highlightTextSelection(color: Int): Boolean =
    commitTextSelectionStrokes { words ->
        val ink = if ((color ushr 24) == 0xFF) color.withAlpha(XoppColor.HIGHLIGHTER_ALPHA) else color
        MagneticHighlighter.selectionStrokes(words, ink)
    }

/** Underline selected PDF words with pen rules in [color] (adaptive width unless [widthPt] is fixed) and clear selection. */
fun DrawingSurfaceView.underlineTextSelection(color: Int, widthPt: Double? = null): Boolean =
    commitTextSelectionStrokes { words ->
        if (widthPt != null) PdfTextUnderline.strokes(words, color, widthPt)
        else PdfTextUnderline.strokesAdaptive(words, color)
    }

/** Strike through selected PDF words with pen rules in [color] (adaptive width unless [widthPt] is fixed) and clear selection. */
fun DrawingSurfaceView.strikethroughTextSelection(color: Int, widthPt: Double? = null): Boolean =
    commitTextSelectionStrokes { words ->
        if (widthPt != null) PdfTextStrikethrough.strokes(words, color, widthPt)
        else PdfTextStrikethrough.strokesAdaptive(words, color)
    }

/** Drop the current PDF-text selection (view-only). */
fun DrawingSurfaceView.clearTextSelection() {
    val had = textSelPage >= 0
    pdfTextState.clearSelection()
    textHandleDrag.grab = null
    textHandleDrag.anchorChar = -1
    textHandleDrag.focusChar = -1
    if (had) {
        onTextSelectionChanged?.invoke(false)
        render()
    }
}
