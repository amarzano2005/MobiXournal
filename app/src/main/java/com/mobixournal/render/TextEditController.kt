package com.mobixournal.render

import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement

/**
 * Owns placing and editing the non-stroke elements — text boxes, images and LaTeX images — that a
 * placement tap creates. This is the whole authoring round trip: a tap either hits an existing text
 * box (remembered as the edit target, so the editor opens prefilled) or lands on empty page, and the
 * editor's answer comes back through [insertText] / [insertTex] / [insertImage] / [insertImageCentered]
 * as one undoable edit.
 *
 * The controller holds only the pending edit target; the document edits themselves are the pure
 * functions in [ElementEdits]. [commit] hands the new document back to the view, which is what
 * records history and repaints.
 */
internal class TextEditController(
    private val document: () -> Document,
    private val activeLayerOf: (Page) -> Int,
    private val commit: (Document) -> Unit,
) {

    /** The text box a placement tap hit, awaiting an edit-or-delete from the editor. */
    private var editingTarget: TextElement? = null

    /**
     * The page [editingTarget] is on, so finishing an edit replaces it **on that page** rather than
     * searching every page of the document for it.
     */
    private var editingTargetPage = -1

    /** Invoked when a double-tap in selection mode lands on a [TextElement]. */
    var onTextDoubleTap: ((pageIndex: Int, element: TextElement) -> Unit)? = null

    /** Invoked after a centred image insertion commits, before the new image is selected. */
    var onImageInserted: ((pageIndex: Int) -> Unit)? = null

    /**
     * The text box at ([xPt], [yPt]) on [pageIndex], remembered as the pending edit target so the
     * next [insertText] edits it instead of creating a new box. Null when the tap hit empty page.
     * @param pageIndex Page index to search (0-based).
     * @param xPt X coordinate in page points.
     * @param yPt Y coordinate in page points.
     * @return TextElement if found, null otherwise.
     */
    fun pickForEditing(pageIndex: Int, xPt: Double, yPt: Double): TextElement? =
        ElementEdits.pickText(document(), pageIndex, xPt, yPt)?.also {
            editingTarget = it
            editingTargetPage = pageIndex
        }

    /**
     * Create a text box (or edit the one a tap hit) at the placement; blank content deletes it.
     * @param p Placement info (page, position).
     * @param content Text content.
     * @param font Font family name.
     * @param sizePt Font size in points.
     * @param colorArgb ARGB color.
     */
    fun insertText(p: Placement, content: String, font: String, sizePt: Double, colorArgb: Int) {
        val target = editingTarget
        val targetPage = editingTargetPage
        editingTarget = null
        editingTargetPage = -1
        if (content.isBlank()) {
            if (target != null) replace(targetPage, target, null)
            return
        }
        val text = if (target != null) {
            target.copy(
                font = font,
                size = sizePt,
                color = colorArgb,
                content = content,
                runs = null,
            )
        } else {
            TextElement(font, sizePt, p.xPt, p.yPt, colorArgb, content)
        }
        if (target != null) replace(targetPage, target, text) else add(p.pageIndex, text)
    }

    /**
     * Commit an inline rich-text edit on [pageIndex]: blank content deletes [existing], otherwise
     * replaces [existing] (preserving its `id`, `extraAttrs`, and `unknown`) or adds [edited].
     */
    fun commitInlineText(pageIndex: Int, existing: TextElement?, edited: TextElement?) {
        editingTarget = null
        editingTargetPage = -1
        if (edited == null || edited.content.isBlank()) {
            if (existing != null) replace(pageIndex, existing, null)
            return
        }
        if (existing != null) {
            val preserved = edited.copy(
                id = existing.id,
                extraAttrs = existing.extraAttrs,
                unknown = existing.unknown,
            )
            replace(pageIndex, existing, preserved)
        } else {
            add(pageIndex, edited)
        }
    }

    /**
     * Place a living **math block** at the placement, sized to a default box (resizable later).
     *
     * The block keeps its source (not a rendered bitmap), so it can be re-edited by double-tapping it
     * and compiles to a standard `<teximage>` only when the document is exported to `.xopp`
     * ([com.mobixournal.render.MathBlockInk]).
     *
     * @param p Placement info (page, position).
     * @param latex LaTeX source string.
     * @param colorArgb ARGB color.
     */
    fun insertTex(
        p: Placement,
        latex: String,
        colorArgb: Int,
        flavor: com.mobixournal.format.model.MathFlavor = com.mobixournal.format.model.MathFlavor.LATEX,
        fontSizePt: Double? = null,
        align: com.mobixournal.format.model.MathAlign = com.mobixournal.format.model.MathAlign.CENTER,
        backgroundColor: Int? = null,
    ) {
        if (latex.isBlank()) return
        val baseBounds = p.bounds ?: fitMathBox(
            Bounds(p.xPt, p.yPt, p.xPt + ElementEdits.TEX_W_PT, p.yPt + ElementEdits.TEX_H_PT),
            latex,
            flavor,
        )
        add(
            p.pageIndex,
            MathBlockElement(
                left = baseBounds.left,
                top = baseBounds.top,
                right = baseBounds.right,
                bottom = baseBounds.bottom,
                source = latex,
                color = colorArgb,
                flavor = flavor,
                fontSizePt = fontSizePt,
                align = align,
                backgroundColor = backgroundColor,
            ),
        )
    }

    /**
     * Place an encoded image (PNG/JPEG bytes) centred around [p], clamped within the page bounds.
     * @param p Placement info (page, centre position).
     * @param data Image bytes (PNG or JPEG).
     */
    fun insertImage(p: Placement, data: ByteArray) {
        val page = document().pages.getOrNull(p.pageIndex) ?: return
        val (wPt, hPt) = ElementEdits.imageBoxPt(data)
        val (xPt, yPt) = ElementEdits.imageOriginAround(page.width, page.height, wPt, hPt, p.xPt, p.yPt)
        add(p.pageIndex, ImageElement(xPt, yPt, xPt + wPt, yPt + hPt, data))
    }

    /** Place an encoded image centred around [centerPt] (or the page centre when null), clamped to [pageIndex]. */
    fun insertImageCentered(pageIndex: Int, data: ByteArray, centerPt: Pair<Double, Double>? = null) {
        val page = document().pages.getOrNull(pageIndex) ?: return
        val (wPt, hPt) = ElementEdits.imageBoxPt(data)
        val (xPt, yPt) = ElementEdits.imageOriginAround(
            page.width,
            page.height,
            wPt,
            hPt,
            centerPt?.first ?: (page.width / 2.0),
            centerPt?.second ?: (page.height / 2.0),
        )
        add(pageIndex, ImageElement(xPt, yPt, xPt + wPt, yPt + hPt, data))
    }

    /** Discard a pending text-edit target (the editor's dialog was dismissed without saving). */
    fun cancel() {
        editingTarget = null
        editingTargetPage = -1
    }

    private fun add(pageIndex: Int, element: Element) {
        ElementEdits.addElement(document(), pageIndex, element, activeLayerOf)?.let(commit)
    }

    /** Replace [old] on the page the edit target lives on — the element is looked for there, only. */
    private fun replace(pageIndex: Int, old: Element, new: Element?) {
        val doc = document()
        val page = doc.pages.getOrNull(pageIndex) ?: return
        val edited = ElementEdits.replaceElementOn(page, old, new) ?: return
        commit(doc.copy(pages = doc.pages.toMutableList().also { it[pageIndex] = edited }))
    }
}
