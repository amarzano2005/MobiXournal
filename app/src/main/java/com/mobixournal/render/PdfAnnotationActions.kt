package com.mobixournal.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.mobixournal.collections.persistentAppend
import com.mobixournal.format.XoppColor
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke

/**
 * Tap-to-edit actions on existing PDF highlights, underlines, and strikethroughs on [DrawingSurfaceView].
 */
internal fun DrawingSurfaceView.tryTapPdfAnnotation(xPx: Float, yPx: Float): Boolean {
    val index = pdfTextIndex ?: return false
    val box = layout.pageAt(xPx + scrollX, yPx + scrollY) ?: return false
    val page = pageAt(box.index) ?: return false
    val sheet = (page.background as? Background.Pdf)?.pageNo ?: return false
    val tolPt = (10f * resources.displayMetrics.density / box.scale.coerceAtLeast(0.1f)).toDouble().coerceIn(2.0, 14.0)
    val match = PdfAnnotationEdit.findAt(
        page = page,
        words = index.words(sheet),
        xPt = box.toPtX(xPx, scrollX),
        yPt = box.toPtY(yPx, scrollY),
        tolerancePt = tolPt,
        hiddenLayers = hiddenLayersFor(box),
    ) ?: return false
    pdfTextState.activeAnnotation = match
    pdfTextState.activeAnnotationPage = box.index
    reportActivePdfAnnotation()
    render()
    return true
}

internal fun DrawingSurfaceView.reportActivePdfAnnotation() {
    val match = pdfTextState.activeAnnotation
    val pageIndex = pdfTextState.activeAnnotationPage
    val box = if (match != null && pageIndex >= 0) layout.boxes.getOrNull(pageIndex) else null
    if (match == null || box == null) {
        pdfTextState.onAnnotationEditChanged?.invoke(null)
        return
    }
    val rect = RectF(
        box.toViewX(match.bounds.left, scrollX),
        box.toViewY(match.bounds.top, scrollY),
        box.toViewX(match.bounds.right, scrollX),
        box.toViewY(match.bounds.bottom, scrollY),
    )
    pdfTextState.onAnnotationEditChanged?.invoke(
        PdfAnnotationOverlay(
            pageIndex = pageIndex,
            layerIndex = match.layerIndex,
            elementIndex = match.elementIndex,
            kind = match.kind,
            colorArgb = match.stroke.color,
            screenRect = rect,
        ),
    )
}

fun DrawingSurfaceView.clearActivePdfAnnotation() {
    if (pdfTextState.activeAnnotation == null) return
    pdfTextState.activeAnnotation = null
    pdfTextState.activeAnnotationPage = -1
    pdfTextState.onAnnotationEditChanged?.invoke(null)
    render()
}

fun DrawingSurfaceView.recolorActivePdfAnnotation(argb: Int): Boolean {
    val match = pdfTextState.activeAnnotation ?: return false
    if (isReadOnly) return false
    val updates = PdfAnnotationEdit.recolorGroup(match, argb)
    return updateActiveAnnotationGroup(match, updates, match.kind)
}

fun DrawingSurfaceView.convertActivePdfAnnotation(targetKind: PdfAnnotationKind, argb: Int): Boolean {
    val match = pdfTextState.activeAnnotation ?: return false
    if (isReadOnly) return false
    if (match.kind == targetKind) return true
    val updates = PdfAnnotationEdit.convertGroupKind(match, targetKind, argb)
    return updateActiveAnnotationGroup(match, updates, targetKind)
}

fun DrawingSurfaceView.deleteActivePdfAnnotation(): Boolean {
    val match = pdfTextState.activeAnnotation ?: return false
    val pageIndex = pdfTextState.activeAnnotationPage
    if (isReadOnly || pageIndex < 0) return false
    val before = doc
    val byLayer = match.allMembers().groupBy { it.layerIndex }
    windowEditPage(pageIndex) { page ->
        val layers = page.layers.toMutableList()
        for ((layerIdx, members) in byLayer) {
            val layer = layers.getOrNull(layerIdx) ?: continue
            val elements = layer.elements.toMutableList()
            for (elIdx in members.map { it.elementIndex }.distinct().sortedDescending()) {
                if (elIdx in elements.indices) elements.removeAt(elIdx)
            }
            layers[layerIdx] = Layer(elements, layer.name)
        }
        page.copy(layers = layers)
    } ?: return false
    history.record(before)
    clearActivePdfAnnotation()
    relayout()
    notifyHistory()
    return true
}

private fun DrawingSurfaceView.updateActiveAnnotationGroup(
    match: PdfAnnotationMatch,
    updates: List<Pair<PdfAnnotationMember, Stroke>>,
    newKind: PdfAnnotationKind,
): Boolean {
    val pageIndex = pdfTextState.activeAnnotationPage
    if (pageIndex < 0 || updates.isEmpty()) return false
    val before = doc
    val byLayer = updates.groupBy { it.first.layerIndex }
    windowEditPage(pageIndex) { page ->
        val layers = page.layers.toMutableList()
        for ((layerIdx, layerUpdates) in byLayer) {
            val layer = layers.getOrNull(layerIdx) ?: continue
            val elements = layer.elements.toMutableList()
            for ((member, stroke) in layerUpdates) {
                if (member.elementIndex in elements.indices) elements[member.elementIndex] = stroke
            }
            layers[layerIdx] = Layer(elements, layer.name)
        }
        page.copy(layers = layers)
    } ?: return false
    history.record(before)
    pdfTextState.activeAnnotation = PdfAnnotationEdit.withUpdatedGroup(match, updates, newKind)
    relayout()
    notifyHistory()
    reportActivePdfAnnotation()
    render()
    return true
}

internal fun DrawingSurfaceView.drawActivePdfAnnotationOutline(canvas: Canvas) {
    val match = pdfTextState.activeAnnotation ?: return
    val box = layout.boxes.getOrNull(pdfTextState.activeAnnotationPage) ?: return
    val pad = 3f * resources.displayMetrics.density
    val l = box.toViewX(match.bounds.left, scrollX) - pad
    val t = box.toViewY(match.bounds.top, scrollY) - pad
    val r = box.toViewX(match.bounds.right, scrollX) + pad
    val b = box.toViewY(match.bounds.bottom, scrollY) + pad
    val rCorner = 4f * resources.displayMetrics.density
    val strokePaint = Paint(chrome.textSelectHandle).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
    }
    canvas.drawRoundRect(l, t, r, b, rCorner, rCorner, strokePaint)
}

/** Stable identity of the active PDF text selection range, or null when nothing is selected. */
internal fun DrawingSurfaceView.textSelectionIdentity(): PdfSelectionKey? =
    if (!hasTextSelection()) null
    else PdfSelectionKey(textSelPage, textSelAnchor, textSelFocus, pdfTextState.anchorChar, pdfTextState.focusChar)

/**
 * Detect existing PDF annotations overlapping the current selection, seed [CanvasPdfText.appliedSelectionStrokes]
 * so re-selecting annotated text lights up and toggles existing marks, and return each active kind's colour.
 */
internal fun DrawingSurfaceView.seedAppliedSelectionStyles(): Map<PdfAnnotationKind, Int> {
    val index = pdfTextIndex ?: return emptyMap()
    if (!hasTextSelection()) return emptyMap()
    syncAppliedSelectionKey()
    val page = pageAt(textSelPage) ?: return emptyMap()
    val box = layout.boxes.getOrNull(textSelPage) ?: return emptyMap()
    val sheet = textSelectionSheet() ?: return emptyMap()
    val allWords = index.words(sheet.pageNo)
    val selectedWords = PdfTextSelection.boxes(index, currentTextRange(sheet))
    if (selectedWords.isEmpty()) return emptyMap()
    val existing = PdfAnnotationEdit.matchingSelection(page, allWords, selectedWords, hiddenLayersFor(box))
    for ((kind, strokes) in existing) {
        if (pdfTextState.appliedSelectionStrokes[kind].isNullOrEmpty()) {
            pdfTextState.appliedSelectionStrokes[kind] = strokes
        }
    }
    val colors = LinkedHashMap<PdfAnnotationKind, Int>()
    for ((kind, strokes) in pdfTextState.appliedSelectionStrokes) {
        val last = strokes.lastOrNull() ?: continue
        colors[kind] = last.color or (0xFF shl 24)
    }
    return colors
}

/**
 * Combinable toggle for a PDF text selection style ([kind]): applies strokes on first tap (returns
 * `true`) and removes them on re-tap (returns `false`) without stacking duplicate strokes.
 */
fun DrawingSurfaceView.toggleTextSelectionStyle(kind: PdfAnnotationKind, color: Int): Boolean {
    if (isReadOnly || !hasTextSelection()) return false
    syncAppliedSelectionKey()
    val existing = pdfTextState.appliedSelectionStrokes[kind]
    val page = pageAt(textSelPage) ?: return false
    if (!existing.isNullOrEmpty() && pageContainsAny(page, existing)) {
        if (replaceSelectionStrokes(textSelPage, remove = existing, add = emptyList()) != null) {
            pdfTextState.appliedSelectionStrokes.remove(kind)
            return false
        }
    } else {
        pdfTextState.appliedSelectionStrokes.remove(kind)
    }
    return applyOrRecolorTextSelectionStyle(kind, color)
}

/** Applies [kind] in [color] to the current selection, replacing any previous stroke of the same style. */
fun DrawingSurfaceView.applyOrRecolorTextSelectionStyle(kind: PdfAnnotationKind, color: Int): Boolean {
    val index = pdfTextIndex ?: return false
    if (isReadOnly || !hasTextSelection()) return false
    syncAppliedSelectionKey()
    val sheet = textSelectionSheet() ?: return false
    val words = PdfTextSelection.boxes(index, currentTextRange(sheet))
    if (words.isEmpty()) return false
    val strokes = buildSelectionStrokes(kind, color, words)
    if (strokes.isEmpty()) return false
    val existing = pdfTextState.appliedSelectionStrokes[kind].orEmpty()
    val inserted = replaceSelectionStrokes(textSelPage, remove = existing, add = strokes) ?: return false
    pdfTextState.appliedSelectionStrokes[kind] = inserted
    return true
}

private fun DrawingSurfaceView.syncAppliedSelectionKey() {
    val key = textSelectionIdentity()
    if (pdfTextState.appliedSelectionKey != key) {
        pdfTextState.appliedSelectionKey = key
        pdfTextState.appliedSelectionStrokes.clear()
    }
}

private fun buildSelectionStrokes(kind: PdfAnnotationKind, color: Int, words: List<PdfWord>): List<Stroke> = when (kind) {
    PdfAnnotationKind.HIGHLIGHT -> {
        val ink = if ((color ushr 24) == 0xFF) color.withAlpha(XoppColor.HIGHLIGHTER_ALPHA) else color
        MagneticHighlighter.selectionStrokes(words, ink)
    }
    PdfAnnotationKind.UNDERLINE -> PdfTextUnderline.strokesAdaptive(words, color)
    PdfAnnotationKind.STRIKETHROUGH -> PdfTextStrikethrough.strokesAdaptive(words, color)
}

private fun pageContainsAny(page: Page, targets: List<Stroke>): Boolean =
    page.layers.any { layer -> layer.elements.any { el -> targets.any { it === el } } }

private fun DrawingSurfaceView.replaceSelectionStrokes(
    pageIndex: Int,
    remove: List<Stroke>,
    add: List<Stroke>,
): List<Stroke>? {
    val before = doc
    val stamped = add.map(::withAudioStamp)
    var changed = false
    windowEditPage(pageIndex) { page ->
        val stripped = page.layers.map { layer ->
            if (remove.isEmpty()) layer
            else {
                val kept = layer.elements.filterNot { el -> remove.any { it === el } }
                if (kept.size == layer.elements.size) layer
                else {
                    changed = true
                    Layer(kept, layer.name)
                }
            }
        }
        if (stamped.isNotEmpty()) {
            changed = true
            val mutable = stripped.ifEmpty { listOf(Layer(emptyList())) }.toMutableList()
            val target = resolvedActiveLayer(page).coerceIn(0, mutable.lastIndex)
            var elements = mutable[target].elements
            for (s in stamped) elements = elements.persistentAppend(s)
            mutable[target] = mutable[target].copy(elements = elements)
            page.copy(layers = mutable)
        } else if (changed) {
            page.copy(layers = stripped)
        } else {
            page
        }
    } ?: return null
    if (!changed) return null
    history.record(before)
    relayout()
    notifyHistory()
    render()
    return stamped
}
