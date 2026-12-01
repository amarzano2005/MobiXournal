package com.mobixournal.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
    val updated = PdfAnnotationEdit.recolor(match.stroke, argb)
    return updateActiveAnnotation(match, updated, match.kind)
}

fun DrawingSurfaceView.convertActivePdfAnnotation(targetKind: PdfAnnotationKind, argb: Int): Boolean {
    val match = pdfTextState.activeAnnotation ?: return false
    if (isReadOnly) return false
    val updated = PdfAnnotationEdit.convertKind(match, targetKind, argb)
    return updateActiveAnnotation(match, updated, targetKind)
}

fun DrawingSurfaceView.deleteActivePdfAnnotation(): Boolean {
    val match = pdfTextState.activeAnnotation ?: return false
    val pageIndex = pdfTextState.activeAnnotationPage
    if (isReadOnly || pageIndex < 0) return false
    val before = doc
    windowEditPage(pageIndex) { page ->
        val layer = page.layers.getOrNull(match.layerIndex) ?: return@windowEditPage page
        if (match.elementIndex !in layer.elements.indices) return@windowEditPage page
        val elements = layer.elements.toMutableList().apply { removeAt(match.elementIndex) }
        val layers = page.layers.toMutableList().apply { this[match.layerIndex] = Layer(elements, layer.name) }
        page.copy(layers = layers)
    } ?: return false
    history.record(before)
    clearActivePdfAnnotation()
    relayout()
    notifyHistory()
    return true
}

private fun DrawingSurfaceView.updateActiveAnnotation(
    match: PdfAnnotationMatch,
    updated: Stroke,
    newKind: PdfAnnotationKind,
): Boolean {
    val pageIndex = pdfTextState.activeAnnotationPage
    if (pageIndex < 0) return false
    val before = doc
    val result = windowEditPage(pageIndex) { page ->
        val layer = page.layers.getOrNull(match.layerIndex) ?: return@windowEditPage page
        if (match.elementIndex !in layer.elements.indices) return@windowEditPage page
        val elements = layer.elements.toMutableList().apply { this[match.elementIndex] = updated }
        val layers = page.layers.toMutableList().apply { this[match.layerIndex] = Layer(elements, layer.name) }
        page.copy(layers = layers)
    } ?: return false
    history.record(before)
    val page = result
    val sheet = (page.background as? Background.Pdf)?.pageNo
    val words = if (sheet != null) pdfTextIndex?.words(sheet).orEmpty() else emptyList()
    val midX = (match.bounds.left + match.bounds.right) * 0.5
    val midY = updated.points.firstOrNull()?.y ?: ((match.lineTop + match.lineBottom) * 0.5)
    pdfTextState.activeAnnotation = PdfAnnotationEdit.findAt(page, words, midX, midY, tolerancePt = 6.0)
        ?: match.copy(stroke = updated, kind = newKind)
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
