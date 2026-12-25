package com.mobixournal.render

import com.mobixournal.format.PdfReference
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.OutlineTree
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool
import com.mobixournal.format.model.withPage

/**
 * The document-editing command surface: every page-level and layer-level edit the chrome can ask
 * for, expressed as one undoable change to the [Document].
 *
 * It is the single home of the two commit pipelines — [editPages] for a change to the page *list*
 * (add/remove/reorder/paste, which invalidates anything keyed by page index) and [editVisiblePage]
 * for a change *within* the page in view (paper style, size, layers). [DrawingSurfaceView] keeps
 * only the view state those pipelines have to poke (selection, hidden layers, the active layer) and
 * hands it in as callbacks, so the view is left routing events and drawing while the "what does this
 * command do to the document" half lives here, testable without a canvas.
 *
 * Nothing here touches [PageOps]/[LayerOps]' internals: those stay the pure list/page transforms and
 * this class is the facade that turns one into an undo step plus the view refresh it implies.
 */
internal class PageCommands(
    /** The working document, read fresh on every command (the view owns it). */
    private val document: () -> Document,
    /** The editable page window: where a per-page command materialises, keeps and marks its page. */
    private val window: PageWindow,
    /** Adopt [Document] as an edit: assign it, snapshot the previous one, notify the history. */
    private val commit: (Document) -> Unit,
    /** Index of the page under the viewport centre — what the per-page commands act on. */
    private val visiblePage: () -> Int,
    /** Index of the page nearest the viewport centre — where add/remove land. */
    private val currentPage: () -> Int,
    /** Drop the per-(page,layer) visibility overrides — page indices or layer indices just moved. */
    private val resetLayerVisibility: () -> Unit,
    /** Reset the active layer to "the top one" — same reason. */
    private val clearActiveLayer: () -> Unit,
    private val onLayerStackChanged: (Int, LayerStackChange, Int, Int) -> Unit,
    /**
     * Drop view state keyed by a page's identity — the PDF text range, whose words belong to one sheet. A page
     * list that added, removed, duplicated or reordered pages has no reason to keep it, and keeping it would
     * wash and copy whatever text the new page at that index happens to draw.
     */
    private val onPagesChanged: () -> Unit,
    /** Re-fit the layout, re-clamp the viewport and repaint after a committed edit. */
    private val refresh: () -> Unit,
    /** Notified with the new page count whenever the page list changes. */
    private val onPageCountChanged: (Int) -> Unit,
    /** Notified after every command, so the layer panel re-reads its rows. */
    private val onLayersChanged: () -> Unit,
) {
    /** Outline-only edits and history moves invalidate the open bookmark projection. */
    var onOutlineChanged: (() -> Unit)? = null


    // --- pages ---------------------------------------------------------------------------------

    /**
     * Insert a blank page after the page in view, at the **default page size** (see
     * [PageOps.addAfter]: the new sheet keeps the page's solid ruling but drops a PDF/pixmap
     * background to a plain sheet, so it isn't a duplicate).
     */
    fun addPage() = editPages(
        PageOps.addAfter(
            document().pages,
            currentPage(),
            DrawingSurfaceDefaults.defaultPageWidth,
            DrawingSurfaceDefaults.defaultPageHeight,
        ),
    )

    /**
     * Insert a blank page before the page in view (see [PageOps.addBefore]).
     */
    fun addPageBefore() = editPages(
        PageOps.addBefore(
            document().pages,
            currentPage(),
            DrawingSurfaceDefaults.defaultPageWidth,
            DrawingSurfaceDefaults.defaultPageHeight,
        ),
    )

    /**
     * Copy the page in view, content and all, in straight after itself (see [PageOps.duplicateAt]).
     */
    fun duplicatePage() = editPages(PageOps.duplicateAt(document().pages, currentPage()))

    /**
     * Append [pages] after the document's existing pages as one undoable edit — the "Append" half of
     * PDF import (see [PageOps.appendPages]). Unlike a load this keeps the current annotations and
     * undo history, so an accidental import is one undo away.
     */
    fun appendPages(pages: List<Page>, outline: OutlineTree? = null, importedTitle: String = "") =
        editPages(PageOps.appendPages(document().pages, pages), seeded(pages, outline, importedTitle))

    /**
     * Append [pages] *and* re-point the document's PDF background reference at [reference] in one
     * undoable edit — appending a second PDF, which merges into a single joined background PDF (see
     * [PdfMerger]). Both halves have to move together: the appended pages' `pageno` values index the
     * joined PDF, so a document holding the old reference with the new pages wouldn't round-trip.
     */
    fun appendPdfPages(
        pages: List<Page>,
        reference: String,
        outline: OutlineTree? = null,
        importedTitle: String = "",
    ) {
        val retargeted = documentWithPdfReference(document(), reference, ABSOLUTE_DOMAIN)
        editPages(PageOps.appendPages(retargeted.pages, pages), seeded(pages, outline, importedTitle))
    }

    /**
     * Re-point an open document's missing PDF background reference at [reference] in one undoable
     * edit, keeping every existing page, layer, and annotation intact.
     */
    fun relinkPdfReference(reference: String) {
        val retargeted = documentWithPdfReference(document(), reference, ABSOLUTE_DOMAIN)
        editPages(retargeted.pages)
    }

    /**
     * The Contents tree an appended import leaves behind: one row named after the file, pointing at the first
     * PDF sheet that arrived, with the PDF's own rows under it ([PdfOutlineSeeding.imported]).
     */
    private fun seeded(pages: List<Page>, outline: OutlineTree?, importedTitle: String): OutlineTree? {
        if (outline == null && importedTitle.isBlank()) return null
        val doc = document()
        val firstSheet = (pages.firstOrNull()?.background as? com.mobixournal.format.model.Background.Pdf)?.pageNo ?: 0
        return PdfOutlineSeeding.imported(doc.outline, outline, importedTitle, firstPage = firstSheet)
    }

    /**
     * Delete the page currently in view. No-op when only one page remains.
     * Invariant: document always has at least one page.
     */
    fun removePage() {
        val doc = document()
        val at = currentPage()
        val removed = doc.pages.getOrNull(at)?.id?.let { setOf(it) }.orEmpty()
        editPages(PageOps.removeAt(doc.pages, at), OutlinePageOps.afterRemoval(doc.outline, removed))
    }

    /**
     * Move the pages in [indices] so the first of them lands at [target], as one undoable edit — the
     * page list's multi-select move and the Manage pages card's range move, through the same rule
     * ([PageOps.moveAll]): one step, one undo.
     */
    fun movePages(indices: Set<Int>, target: Int) =
        editPages(PageOps.moveAll(document().pages, indices, target))

    /**
     * Delete every page in [indices] as one undoable edit ([PageOps.removeAll]: a pick covering the whole
     * document is refused rather than emptied, so the page list's delete can share the rule).
     */
    fun removePages(indices: Set<Int>) {
        val doc = document()
        val removed = indices.mapNotNull { doc.pages.getOrNull(it)?.id }.toSet()
        editPages(PageOps.removeAll(doc.pages, indices), OutlinePageOps.afterRemoval(doc.outline, removed))
    }

    // --- Contents -------------------------------------------------------------------------------

    /**
     * Add a bookmark on the page in view as one undoable edit. What it opens is the page's own answer
     * ([OutlineEdits.targetOf]): the PDF sheet it shows, or the page's id when it is paper.
     */
    fun addBookmark(title: String, seed: OutlineTree? = null, page: Int? = null): OutlineEdits.Result {
        val doc = document()
        // [page] is the page the reader was on when the command was pressed: a page turned while the bookmark
        // is being named must not silently retarget it.
        val at = page ?: currentPage()
        val page = doc.pages.getOrNull(at)
            ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        val (identified, target) = OutlineEdits.identifiable(page)
        target ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NO_TARGET)
        val pages = if (identified === page) doc.pages else doc.pages.toMutableList().also { it[at] = identified }
        // A document whose index is still the PDF's own (no tree yet) is seeded with it first, so the new row
        // joins the index the reader is looking at instead of replacing it.
        val start = if (doc.outline.isEmpty) seed ?: doc.outline else doc.outline
        return editOutline(doc.copy(pages = pages, outline = start)) { tree -> OutlineEdits.add(tree, title, target) }
    }

    /** Retitle the row [id], keeping its node, destination and children ([OutlineEdits.rename]). */
    fun renameBookmark(id: String, title: String): OutlineEdits.Result =
        editOutline(document()) { tree -> OutlineEdits.rename(tree, id, title) }

    /** Remove the row [id]; its children take its place ([OutlineEdits.delete]). The page stays. */
    fun deleteBookmark(id: String): OutlineEdits.Result =
        editOutline(document()) { tree -> OutlineEdits.delete(tree, id) }

    /** Reordering carries the entire subtree as one undoable edit. */
    fun moveBookmark(id: String, delta: Int): OutlineEdits.Result =
        editOutline(document()) { tree -> OutlineEdits.moveSibling(tree, id, delta) }

    /**
     * One undoable Contents edit: a refusal writes nothing, and an edit that changed nothing records no
     * step. The page list is untouched, so nothing keyed by page index has to be reset.
     */
    private fun editOutline(doc: Document, edit: (OutlineTree) -> OutlineEdits.Result): OutlineEdits.Result {
        val result = edit(doc.outline)
        if (result is OutlineEdits.Result.Ok && result.tree != doc.outline) commit(doc.copy(outline = result.tree))
        return result
    }

    /**
     * Set the visible page's paper [style] (plain/lined/ruled/graph/dotted/isograph) as one undoable
     * edit. No-op on PDF/pixmap pages, whose background isn't a solid sheet.
     */
    fun setPageBackgroundStyle(style: String) = editVisiblePage(resetViewState = false, op = { page ->
        val bg = page.background
        if (bg is Background.Solid && bg.style != style) page.copy(background = bg.copy(style = style)) else page
    })

    /**
     * Set the visible page's ruling parameters — desktop's `<background config=…>` string, which is
     * where custom spacing, margins and line widths live ([BackgroundRuling]) — as one undoable edit.
     * Null (or an empty ruling) drops the attribute, returning the page to the style's defaults.
     * No-op on PDF/pixmap pages, whose background isn't a solid sheet.
     */
    fun setPageBackgroundConfig(config: String?) = editVisiblePage(resetViewState = false, op = { page ->
        val bg = page.background
        val text = config?.takeIf { it.isNotBlank() }
        if (bg is Background.Solid && bg.config != text) page.copy(background = bg.copy(config = text)) else page
    })

    /** Set the visible page's solid sheet colour ([color] ARGB); no-op on PDF/pixmap pages. */
    fun setPageBackgroundColor(color: Int) = editVisiblePage(resetViewState = false, op = { page ->
        val bg = page.background
        if (bg is Background.Solid && bg.color != color) page.copy(background = bg.copy(color = color)) else page
    })

    /**
     * Apply a **stationery** preset to the visible page as one undoable edit.
     *
     * A paper preset (millimetre, 5 mm graph, 7 mm ruled, isometric) swaps the page's ruling for the
     * preset's own style and spacing, so it reopens as that same paper on the desktop. A drawn preset
     * (Cornell) appends its rules as a **new layer** named after the template, so the template is
     * ordinary ink the user can hide, restyle or delete — see [PageTemplates].
     *
     * No-op on PDF/pixmap pages for the paper presets (there is no solid sheet to re-rule); the drawn
     * one works anywhere, because it only adds strokes.
     */
    fun applyStationery(kind: Stationery) = editVisiblePage(resetViewState = true, op = { page ->
        val style = PageTemplates.styleOf(kind)
        val bg = page.background
        if (style != null) {
            if (bg is Background.Solid) {
                page.copy(background = bg.copy(style = style, config = PageTemplates.configOf(kind)))
            } else {
                page
            }
        } else {
            val rules = PageTemplates.strokesOf(kind, page.width, page.height)
            if (rules.isEmpty()) {
                page
            } else {
                val elements = rules.map { points ->
                    Stroke(
                        Tool.PEN, TEMPLATE_INK, "round", points, true,
                        lineStyle = LineStyle.PLAIN,
                    )
                }
                page.copy(layers = page.layers + Layer(elements, PageTemplates.layerName(kind)))
            }
        }
    })

    /**
     * Set the visible page's size to [widthPt] × [heightPt] points as one undoable edit; both are
     * clamped to a sane range. The stacked layout re-fits every page to the view width, so this
     * changes the page's on-screen aspect ratio (and the dimensions written to the `.xopp`).
     * @param widthPt Width in points (clamped to [DrawingSurfaceDefaults.PAGE_SIZE_MIN_PT]..[DrawingSurfaceDefaults.PAGE_SIZE_MAX_PT]).
     * @param heightPt Height in points (clamped to same range).
     */
    fun setPageSize(widthPt: Double, heightPt: Double) = editVisiblePage(resetViewState = false, op = { page ->
        val w = widthPt.coerceIn(DrawingSurfaceDefaults.PAGE_SIZE_MIN_PT, DrawingSurfaceDefaults.PAGE_SIZE_MAX_PT)
        val h = heightPt.coerceIn(DrawingSurfaceDefaults.PAGE_SIZE_MIN_PT, DrawingSurfaceDefaults.PAGE_SIZE_MAX_PT)
        if (page.width == w && page.height == h) page else page.copy(width = w, height = h)
    })

    // --- layers --------------------------------------------------------------------------------

    /**
     * Add a fresh empty layer above the top and make it active.
     * Invariant: after this call, the new layer is the active layer.
     */
    fun addLayer() = editLayerStack(LayerStackChange.Added) { LayerOps.add(it).first }

    /**
     * Delete layer [index] (never the last remaining layer).
     * @param index Layer index to delete (0-based).
     * Invariant: page always has at least one layer after this call.
     */
    fun deleteLayer(index: Int) = editLayerStack(LayerStackChange.Removed(index)) { LayerOps.remove(it, index) }

    /**
     * Merge layer [index] into the layer below it (never the bottom layer).
     * @param index Layer index to merge down (0-based, cannot be 0).
     */
    fun mergeLayerDown(index: Int) =
        editLayerStack(LayerStackChange.Removed(index, mergedDown = true)) { LayerOps.mergeDown(it, index) }

    /**
     * Rename layer [index] ([name] blank clears the custom name).
     * @param index Layer index to rename (0-based).
     * @param name New name, or blank to clear the custom name.
     */
    fun renameLayer(index: Int, name: String) =
        editVisiblePage(resetViewState = false, op = { LayerOps.rename(it, index, name) })

    /**
     * Reorder layer [from] to position [to] (changes z-order).
     * @param from Source layer index (0-based).
     * @param to Destination layer index (0-based, after reordering).
     */
    fun moveLayer(from: Int, to: Int) =
        editLayerStack(LayerStackChange.Moved(from, to)) { LayerOps.move(it, from, to) }

    private fun editLayerStack(change: LayerStackChange, op: (Page) -> Page) {
        editVisiblePage(resetViewState = false, op = op, stackChange = change)
    }

    /**
     * The pages as they are right now — a **read**, for the chrome's page list, whose previews are drawn
     * from the live document rather than from a copy the list would have to keep in step with every edit.
     */
    fun pages(): List<Page> = document().pages

    // --- the two commit pipelines ----------------------------------------------------------------

    /**
     * Apply a new page list as one undoable edit, if it actually differs.
     * Side effects: resets layer visibility and active layer, refreshes layout.
     * @param pages New page list; no-op if identical to current.
     */
    fun editPages(pages: List<Page>, outline: OutlineTree? = null) {
        val doc = document()
        if (pages === doc.pages && (outline == null || outline == doc.outline)) return
        // Page indices shifted, so a window keyed by index no longer describes this document.
        window.reset()
        // Pages and the seeded Contents are one edit: an import is one undo step, not a page edit plus a tree.
        commit(if (outline == null) doc.copy(pages = pages) else doc.copy(pages = pages, outline = outline))
        onPageCountChanged(pages.size)
        // Page indices shifted: view state keyed by page index is no longer valid.
        resetLayerVisibility()
        clearActiveLayer()
        onPagesChanged()
        refresh()
        onLayersChanged()
    }

    /**
     * Apply [op] to the visible page as one undoable edit; [after] runs post-commit, pre-refresh.
     * @param resetViewState Whether to reset layer visibility (needed when layer list changes).
     * @param op Transform function for the visible page; return same instance for no-op.
     * @param after Optional callback after commit, before refresh (e.g. to reset active layer).
     */
    fun editVisiblePage(
        resetViewState: Boolean,
        op: (Page) -> Page,
        after: () -> Unit = {},
        stackChange: LayerStackChange? = null,
    ) {
        val doc = document()
        val pi = visiblePage()
        // Through the window: the page is materialised first, so a command may act on a page the
        // window had evicted, and the result it keeps is the one the save writes back.
        var oldLayerCount = 0
        val newPage = window.edit(pi) { previous ->
            oldLayerCount = previous.layers.size
            op(previous)
        } ?: run { after(); onLayersChanged(); return }
        if (resetViewState) resetLayerVisibility()
        commit(doc.withPage(pi, newPage))
        if (stackChange != null) onLayerStackChanged(pi, stackChange, oldLayerCount, newPage.layers.size)
        after()
        refresh()
        onLayersChanged()
    }
}

/**
 * The ink a **drawn** stationery template's rules are laid down in: the ruling's own blue, opaque,
 * so a Cornell page's lines read as paper rather than as something the user drew.
 */
private val TEMPLATE_INK: Int = 0xFF000000.toInt() or BackgroundGrid.LINED_RGB
