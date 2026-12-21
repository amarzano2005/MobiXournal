package com.mobixournal.render

import com.mobixournal.collections.persistentAppend
import android.graphics.BitmapFactory
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.withPage
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ElementId
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TextElement

/**
 * Pure document edits behind placing and editing non-stroke elements (text boxes, images, LaTeX).
 * Every function takes a [Document] and returns a new one, or null when nothing changed — the
 * caller owns history, layout and repaint. Keeping them free of view state is what makes them
 * unit-testable; [TextEditController] is the stateful half that drives them.
 */
internal object ElementEdits {

    /** Append [element] to page [pageIndex]'s active layer (resolved by [activeLayerOf]), or null. */
    fun addElement(
        doc: Document,
        pageIndex: Int,
        element: Element,
        activeLayerOf: (Page) -> Int,
    ): Document? {
        val page = doc.pages.getOrNull(pageIndex) ?: return null
        val edited = addElementOn(page, element, activeLayerOf)
        return doc.withPage(pageIndex, edited)
    }

    /**
     * [addElement] for **one page**: append [element] to its active layer. No page list is built, so a
     * caller holding a single page — a page window editing a page it just materialised — can add to it
     * without dragging the rest of the document into memory.
     */
    fun addElementOn(page: Page, element: Element, activeLayerOf: (Page) -> Int): Page {
        val layers = page.layers.ifEmpty { listOf(Layer(emptyList())) }.toMutableList()
        val target = activeLayerOf(page).coerceIn(0, layers.lastIndex)
        layers[target] = layers[target].copy(elements = layers[target].elements.persistentAppend(element))
        return page.copy(layers = layers)
    }

    /**
     * Replace [old] (matched by identity, so two equal text boxes never swap) with [new], or remove
     * it when [new] is null. Null when [old] isn't in the document.
     *
     * This looks through **every** page, because the caller does not say where [old] is; a caller that
     * knows uses [replaceElementOn], which touches one page and never walks the document.
     */
    fun replaceElement(doc: Document, old: Element, new: Element?): Document? {
        var changed = false
        val pages = doc.pages.map { page ->
            val edited = replaceElementOn(page, old, new) ?: return@map page
            changed = true
            edited
        }
        return if (changed) doc.copy(pages = pages) else null
    }

    /**
     * [replaceElement] for **one page**: replace [old] on [page], or null when it is not on it. This
     * is the one a page window calls, so finding an element to edit never walks the document.
     *
     * Only the first layer that holds it is rewritten: an element is in one layer, and matching by
     * geometry means a *second* element could look like it, so a page-wide sweep would swap both.
     */
    fun replaceElementOn(page: Page, old: Element, new: Element?): Page? {
        val ref = findOn(page, old) ?: return null
        val layer = page.layers[ref.layerIndex]
        val elements = layer.elements.toMutableList()
        if (new == null) elements.removeAt(ref.elementIndex) else elements[ref.elementIndex] = new
        val layers = page.layers.toMutableList()
        layers[ref.layerIndex] = Layer(elements, layer.name)
        return page.copy(layers = layers)
    }

    /**
     * Where [element] sits on [page] — its layer and its index there — or null when this page does not
     * hold it. This is the lookup a command uses to find the page an element is on before swapping it
     * ([DrawingSurfaceView.replacePlotElement] and its siblings): a selection can move to another page
     * while an editor for the element is open, and an edit must land where its element is.
     */
    fun findOn(page: Page, element: Element): ElementRef? {
        for ((layerIndex, layer) in page.layers.withIndex()) {
            val byIdentity = layer.elements.indexOfFirst { it === element }
            if (byIdentity >= 0) return ElementRef(layerIndex, byIdentity)
        }
        for ((layerIndex, layer) in page.layers.withIndex()) {
            val elementIndex = layer.elements.indexOfFirst { sameElement(it, element) }
            if (elementIndex >= 0) return ElementRef(layerIndex, elementIndex)
        }
        return null
    }

    /**
     * Whether [candidate] **is** [old]: the same instance, the same id, or — for the families whose
     * placement can hand back a rebuilt copy — the same place on the page.
     *
     * Identity and id are the honest answers (an element's id is minted once and never re-minted, the
     * model's own rule), and they cover every element this build authored. The geometry comparison is
     * what still finds an element whose id never arrived (an older document), and it is deliberately
     * last and per-family: two different elements cannot occupy the very same box or the very same
     * component position.
     */
    fun sameElement(candidate: Element, old: Element): Boolean {
        if (candidate === old) return true
        val oldId = ElementId.idOf(old)
        if (oldId != null && ElementId.idOf(candidate) == oldId) return true
        return when {
            candidate is PlotElement && old is PlotElement ->
                candidate == old || (candidate.left == old.left && candidate.top == old.top &&
                    candidate.right == old.right && candidate.bottom == old.bottom)
            candidate is TableElement && old is TableElement ->
                candidate == old || (candidate.left == old.left && candidate.top == old.top &&
                    candidate.width == old.width && candidate.height == old.height)
            candidate is CircuitElement && old is CircuitElement ->
                candidate == old || (candidate.positionX == old.positionX &&
                    candidate.positionY == old.positionY && candidate.symbol == old.symbol)
            candidate is TextElement && old is TextElement ->
                candidate == old || (candidate.x == old.x && candidate.y == old.y && candidate.content == old.content)
            else -> false
        }
    }

    /** The top-most text box on [pageIndex] whose (approximate) bounds contain the point, or null. */
    fun pickText(doc: Document, pageIndex: Int, xPt: Double, yPt: Double): TextElement? {
        val page = doc.pages.getOrNull(pageIndex) ?: return null
        for (layer in page.layers.asReversed()) {
            for (el in layer.elements.asReversed()) {
                if (el is TextElement && hitsText(el, xPt, yPt)) return el
            }
        }
        return null
    }

    /** Hit test for a text box from its content extent ([ElementBounds], on the measured advances). */
    fun hitsText(t: TextElement, xPt: Double, yPt: Double): Boolean =
        ElementBounds.of(t).expand(ElementBounds.TAP_PAD).contains(xPt, yPt)

    /** The natural pt size for an encoded image, scaled so its longest side is [IMG_MAX_PT]. */
    fun imageBoxPt(data: ByteArray): Pair<Double, Double> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, opts)
        val w = opts.outWidth.coerceAtLeast(1)
        val h = opts.outHeight.coerceAtLeast(1)
        val s = IMG_MAX_PT / maxOf(w, h)
        return w * s to h * s
    }

    /** Top-left point (pt) that centres a [boxWidth] × [boxHeight] image around ([centerX], [centerY]), clamped to the page. */
    fun imageOriginAround(
        pageWidth: Double,
        pageHeight: Double,
        boxWidth: Double,
        boxHeight: Double,
        centerX: Double = pageWidth / 2.0,
        centerY: Double = pageHeight / 2.0,
    ): Pair<Double, Double> =
        (centerX - boxWidth / 2.0).coerceIn(0.0, (pageWidth - boxWidth).coerceAtLeast(0.0)) to
            (centerY - boxHeight / 2.0).coerceIn(0.0, (pageHeight - boxHeight).coerceAtLeast(0.0))

    /** Top-left point (pt) that centres a [boxWidth] × [boxHeight] image on a [pageWidth] × [pageHeight] page. */
    fun centeredImageOrigin(
        pageWidth: Double,
        pageHeight: Double,
        boxWidth: Double,
        boxHeight: Double,
    ): Pair<Double, Double> =
        imageOriginAround(pageWidth, pageHeight, boxWidth, boxHeight)

    /** Default extent (pt) of a placed LaTeX image; it is resizable once on the page. */
    const val TEX_W_PT = 120.0
    const val TEX_H_PT = 40.0
    /** Longest side (pt) a placed image is scaled to fit. */
    const val IMG_MAX_PT = 240.0
}
