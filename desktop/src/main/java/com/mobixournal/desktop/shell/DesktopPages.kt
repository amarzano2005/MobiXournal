package com.mobixournal.desktop.shell
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopPdfExport
import com.mobixournal.desktop.io.PdfPageReferences
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.sheet.PageSelection
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.FloatingSurface
import com.mobixournal.desktop.tools.StripPill
import com.mobixournal.desktop.tools.StripSide
import com.mobixournal.desktop.tools.ToolStripMetrics

import com.mobixournal.design.ReorderMath
import com.mobixournal.render.PageManageOutcome
import com.mobixournal.render.PageManagePlans
import com.mobixournal.render.PageManageRequest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.ElementId
import com.mobixournal.format.model.OutlineTree
import com.mobixournal.format.model.Page
import com.mobixournal.render.OutlinePageOps
import com.mobixournal.render.OutlineEdits
import com.mobixournal.render.PageOps
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What the **Pages** section can do, in one value the strip hands its slot.
 *
 * The tablet's page section is a button with a menu of what a page *is* (its paper, its format) and
 * what the document's page **list** can become (add, remove, previous, next); the window had two
 * separate strip slots — background and format — and no way at all to add or remove a page. This is the
 * one menu both shells now present, through the shared rules in `PageOps`.
 */
data class PageMenuActions(
    val addPage: () -> Unit = {},
    val removePage: () -> Unit = {},
    val movePageUp: () -> Unit = {},
    val movePageDown: () -> Unit = {},
    /** The advanced half: a whole range of pages moved or removed at once (`PageRangePanel`). */
    val managePages: () -> Unit = {},
    val previousPage: () -> Unit = {},
    val nextPage: () -> Unit = {},
    val format: () -> Unit = {},
    val background: () -> Unit = {},
    /** A one-page document has nothing to step to, and the last page cannot be removed. */
    val canStep: Boolean = false,
    val canRemove: Boolean = false,
    /** The first page cannot go up, the last cannot go down, and one page can go nowhere. */
    val canMoveUp: Boolean = false,
    val canMoveDown: Boolean = false,
    /** With no document open there is no page list to manage. */
    val canManage: Boolean = false,
    /** The page in view and how many the document has — the navigator's own two numbers. */
    val page: Int = 0,
    val pageCount: Int = 0,
    /** The sheet's measure in points, or null when there is no page — the **Quick size** rows. */
    val pageSize: Pair<Double, Double>? = null,
    /** The unit the page format was set to — what the quick size prints its measure and step in. */
    val sizeUnit: PageSizeUnit = PageSizeUnit.MM,
    /** The configured quick-size step in millimetres (`DesktopPageDefaultsState.stepMm`). */
    val sizeStepMm: Double = com.mobixournal.render.PageSizeStep.DEFAULT_MM,
    /**
     * The document's edit counter, read while this value was built.
     *
     * It is what makes the caller's composition depend on the page's **content**: `DesktopDocument.page`
     * reads the model, which is not snapshot state, so a menu built without this kept printing the size the
     * sheet had when it opened — the quick size's `+`/`−` resized the page while its numbers stood still.
     */
    val pageEdits: Int = 0,
    /** Resize the page in view to an absolute pair — the page format dialog's own answer. */
    val onSize: (Double, Double) -> Unit = { _, _ -> },
    /**
     * Step the page in view by whole quick-size steps, width then height — what the panel's four arrows hand
     * back.
     *
     * A **count**, not a size: the panel prints the measure it composed with, so an absolute pair built
     * there stepped the size the menu opened on whenever a second tap arrived before the next recomposition.
     */
    val onNudge: (Int, Int) -> Unit = { _, _ -> },
    /** The paper's two live answers, printed at the end of the page's own two rows. */
    val formatLabel: String? = null,
    val backgroundLabel: String? = null,
)

/**
 * The window's **page section**: the shell's commands over the tab's page list.
 *
 * Kept out of `DesktopShell.kt` for the module's structural ratchet, and out of `DesktopPageSetupState`
 * because these are not edits to one page — adding or removing a page replaces the **list**, which is a
 * different operation with a different cost (`DesktopDocument.replacePages`).
 *
 * Every command records **one** undo step before it changes anything, so `Ctrl+Z` takes a page back the
 * same way it takes a stroke back, and the added page is a page the file will carry.
 */
internal class DesktopPages(
    private val tabsProvider: () -> DesktopTabs,
    private val edited: (DesktopTab, Int) -> Unit,
    private val defaultSize: () -> Pair<Double, Double>,
    private val sizeUnit: () -> PageSizeUnit = { PageSizeUnit.MM },
    private val sizeStepMm: () -> Double = { com.mobixournal.render.PageSizeStep.DEFAULT_MM },
    private val onStructure: (DesktopTab) -> Unit = {},
    private val onReorder: (DesktopTab, List<Int>) -> Unit = { tab, _ -> onStructure(tab) },
) {
    constructor(tabs: DesktopTabs, edited: (DesktopTab, Int) -> Unit, defaultSize: () -> Pair<Double, Double>, sizeUnit: () -> PageSizeUnit = { PageSizeUnit.MM }, sizeStepMm: () -> Double = { com.mobixournal.render.PageSizeStep.DEFAULT_MM }, onStructure: (DesktopTab) -> Unit = {}, onReorder: (DesktopTab, List<Int>) -> Unit = { tab, _ -> onStructure(tab) }) : this({ tabs }, edited, defaultSize, sizeUnit, sizeStepMm, onStructure, onReorder)
    private val tabs: DesktopTabs get() = tabsProvider()

    /** The tab the command acts on, or null when the window is empty. */
    private fun active(): DesktopTab? = tabs.active

    /** Insert a blank sheet after the page in view and step onto it — the tablet's **Add page**. */
    fun addPage(): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 0) return false
        val at = tab.page.coerceIn(0, count - 1)
        val (width, height) = defaultSize()
        val before = tab.document.snapshot()
        val pages = PageOps.addAfter(tab.document.model.pages, at, width, height)
        if (pages === tab.document.model.pages) return false
        tab.document.replacePages(pages)
        tab.record(before)
        onStructure(tab)
        selectPage(tab, at + 1)
        return true
    }

    /** Drop the page in view, keeping the one in view sensible — the tablet's **Remove page**. */
    fun removePage(): Boolean {            val tab = active() ?: return false
        return removePageAt(tab.page)
    }

    /**
     * Drop the page at [index] — the sidebar row's own delete, and the page menu's.
     *
     * A document's PDF lives in one page's background (`docs/pdf.md`), so removing **that** page must not
     * take the PDF out of the document: the reference moves to the first pdf page that survives
     * ([PdfPageReferences.keep]), and every remaining page still draws the sheet it names.
     */
    // --- Contents -------------------------------------------------------------------------------

    /**
     * Add a bookmark on the page in view, as one undo step. The destination is the page's own answer
     * ([OutlineEdits.targetOf]): the PDF sheet it shows, or the page's id when it is paper.
     */
    fun addBookmark(title: String, seed: OutlineTree? = null, page: Int? = null): OutlineEdits.Result {
        val tab = active() ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        // [page] is the page the reader was on when the command was pressed: a page turned while the bookmark
        // is being named must not silently retarget it.
        val at = page ?: tab.page
        val page = tab.document.model.pages.getOrNull(at)
            ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        val (identified, target) = OutlineEdits.identifiable(page)
        target ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NO_TARGET)
        // A document still showing the PDF's own index is seeded with it, so the new row joins the tree the
        // reader sees instead of replacing it.
        val start = if (tab.document.model.outline.isEmpty) seed ?: tab.document.model.outline else tab.document.model.outline
        val result = OutlineEdits.add(start, title, target)
        if (result !is OutlineEdits.Result.Ok || result.tree == tab.document.model.outline) return result
        // The page's new id and the row that names it are one step: a refusal above wrote neither.
        val before = tab.document.snapshot()
        if (identified !== page) {
            tab.document.replacePages(tab.document.model.pages.toMutableList().also { it[at] = identified })
        }
        tab.document.replaceOutline(result.tree)
        tab.record(before)
        return result
    }

    /** Retitle the row [id], keeping its node, destination and children ([OutlineEdits.rename]). */
    fun renameBookmark(id: String, title: String): OutlineEdits.Result {
        val tab = active() ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        return editOutline(tab) { tree -> OutlineEdits.rename(tree, id, title) }
    }

    /** Remove the row [id]; its children take its place and its page stays ([OutlineEdits.delete]). */
    fun deleteBookmark(id: String): OutlineEdits.Result {
        val tab = active() ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        return editOutline(tab) { tree -> OutlineEdits.delete(tree, id) }
    }

    /** Carry a bookmark subtree to a new sibling position in one undo step. */
    fun moveBookmark(id: String, delta: Int): OutlineEdits.Result {
        val tab = active() ?: return OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        return editOutline(tab) { OutlineEdits.moveSibling(it, id, delta) }
    }

    /**
     * One undoable Contents edit: the row set is replaced and the tab records the step before it, so
     * `Ctrl+Z` takes a bookmark back exactly as it takes a page back. A refusal writes nothing.
     */
    private fun editOutline(tab: DesktopTab, edit: (OutlineTree) -> OutlineEdits.Result): OutlineEdits.Result {
        val result = edit(tab.document.model.outline)
        if (result is OutlineEdits.Result.Ok && result.tree != tab.document.model.outline) {
            val before = tab.document.snapshot()
            tab.document.replaceOutline(result.tree)
            tab.record(before)
        }
        return result
    }

    /**
     * The Contents tree a delete leaves behind: every row that opened one of the deleted pages keeps its
     * place and loses its destination ([OutlinePageOps]), and a rows-only tree is handed back untouched.
     */
    private fun removedTargets(tab: DesktopTab, kept: List<Page>): OutlineTree {
        val surviving = kept.mapTo(HashSet()) { it.id }
        val removed = tab.document.model.pages.mapNotNullTo(HashSet()) { it.id.takeUnless { id -> id in surviving } }
        return OutlinePageOps.afterRemoval(tab.document.model.outline, removed)
    }

    fun removePageAt(index: Int): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 1) return false
        val at = index.coerceIn(0, count - 1)
        val before = tab.document.snapshot()
        val kept = PageOps.removeAt(tab.document.model.pages, at)
        if (kept === tab.document.model.pages) return false
        val pages = PdfPageReferences.keep(tab.document.model.pages, kept)
        tab.document.replacePages(pages, removedTargets(tab, kept))
        tab.record(before)
        onStructure(tab)
        selectPage(tab, at.coerceAtMost(tab.document.pageCount - 1))
        return true
    }

    /**
     * Drop every page in [indices] — the sidebar's multi-page delete, one undo step.
     *
     * It follows [removePageAt]'s rule for the PDF reference: a document's PDF lives in one page's
     * background, so a selection that contains that page must not take the file with it — the reference
     * moves to a surviving pdf page ([PdfPageReferences.keep]) and the rest keeps drawing their sheets.
     * The document is never emptied ([PageOps.removeAll] refuses a selection covering every page).
     */
    fun removePages(indices: Set<Int>): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 1 || indices.isEmpty()) return false
        val before = tab.document.snapshot()
        val kept = PageOps.removeAll(tab.document.model.pages, indices)
        if (kept === tab.document.model.pages) return false
        val pages = PdfPageReferences.keep(tab.document.model.pages, kept)
        tab.document.replacePages(pages, removedTargets(tab, kept))
        tab.record(before)
        tab.pickedPages = PageSelection()
        onStructure(tab)
        val first = indices.filter { it in 0 until count }.minOrNull() ?: 0
        selectPage(tab, first.coerceAtMost(tab.document.pageCount - 1))
        return true
    }

    /**
     * `Delete` on the sidebar's page selection: every picked page goes, as one undo step, and the pick is
     * cleared so a second press does not delete whatever slid into those indices.
     */
    fun removePickedPages(): Boolean {
        val tab = active() ?: return false
        val picked = tab.pickedPages.sanitized(tab.document.pageCount)
        if (picked.isEmpty) return false
        return removePages(picked.pages)
    }

    /**
     * The window's **page clipboard** — whole pages, one per window so a copy in one tab can be pasted
     * into another ([DesktopPageClipboard]). Beside, not instead of: the elements' own clipboard stays in
     * `DesktopSelectionCommands.kt`, and the two are told apart by what is selected.
     */
    val pageClipboard = DesktopPageClipboard()

    /**
     * Why the last paste was refused, or null — the status bar's sentence.
     *
     * A copied page's `Background.Pdf` names one document's file, so it cannot travel into a document
     * backed by another (`docs/pdf.md`); the paste answers false and says so here rather than leaving a
     * page that would draw nothing and save a reference the file does not carry.
     */
    var lastPageRefusal by mutableStateOf<String?>(null)
        private set

    /**
     * Insert a blank sheet **at** [index] — before it, or after it — and step onto it: one undo step.
     *
     * Where [addPage] means "after the page in view", this is the page list's own insert: the row the
     * reader right-clicked decides, not where the view happened to be. The sheet keeps the page's paper
     * ruling and drops a PDF or pixmap background to plain paper ([PageOps], so it is not a duplicate).
     */
    fun insertPageAt(index: Int, before: Boolean): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 0 || index !in 0 until count) return false
        val (width, height) = defaultSize()
        val pages = tab.document.model.pages
        val inserted = if (before) {
            PageOps.addBefore(pages, index, width, height)
        } else {
            PageOps.addAfter(pages, index, width, height)
        }
        if (inserted === pages) return false
        val step = tab.document.snapshot()
        tab.document.replacePages(inserted)
        tab.record(step)
        tab.pickedPages = PageSelection()
        onStructure(tab)
        selectPage(tab, (if (before) index else index + 1).coerceIn(0, tab.document.pageCount - 1))
        return true
    }

    /**
     * Duplicate the page at [index] straight after itself — content and all — as one undo step.
     *
     * The copy is **its own page**: [ElementId.freshCopy] mints a page id and an element id for every
     * element, because a `.mobix` matches two copies of a page by that id (`docs/mobix-format.md`) and a
     * duplicate that kept it would be folded into the page it came from on the next merge. A `.xopp`
     * carries no page ids, so there it is simply a second page.
     */
    fun duplicatePage(index: Int): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 0 || index !in 0 until count) return false
        val pages = tab.document.model.pages
        val copy = ElementId.freshCopy(pages[index])
        val insertion = PageOps.insertAfter(pages, index, listOf(copy))
        if (insertion.pages === pages) return false
        val step = tab.document.snapshot()
        tab.document.replacePages(insertion.pages)
        tab.record(step)
        tab.pickedPages = PageSelection()
        onStructure(tab)
        selectPage(tab, insertion.index.coerceIn(0, tab.document.pageCount - 1))
        return true
    }

    /**
     * Copy what the page list has picked into [pageClipboard], or the page in view when nothing is picked.
     *
     * Reading only: no edit, no undo step, nothing written — the pages enter the clipboard under ids of
     * their own, so a paste is a page of this document and not a second claim on the original's identity.
     */
    fun copyPickedPages(): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 0) return false
        val picked = tab.pickedPages.sanitized(count).pages
        val taken = if (picked.isEmpty()) setOf(tab.page.coerceIn(0, count - 1)) else picked
        val pages = PageOps.copyOf(tab.document.model.pages, taken).map(ElementId::freshCopy)
        if (pages.isEmpty()) return false
        pageClipboard.fill(pages, tab.document.pdfSource())
        return true
    }

    /**
     * Move the picked pages into the clipboard and take them out of the document — one undo step.
     *
     * Only a real pick is cut: the sidebar's bar is the only caller, and a cut that fell back to "the page
     * in view" would remove a sheet the reader never pointed at. A pick covering every page is refused
     * ([removePages] never empties a document) and the clipboard is cleared with it, so a failed cut leaves
     * nothing behind to paste.
     */
    fun cutPickedPages(): Boolean {
        val tab = active() ?: return false
        val picked = tab.pickedPages.sanitized(tab.document.pageCount).pages
        if (picked.isEmpty()) return false
        if (!copyPickedPages()) return false
        if (!removePages(picked)) {
            pageClipboard.clear()
            return false
        }
        return true
    }

    /**
     * Paste the clipboard's pages after [index] (or after the page in view when it is negative) — one undo
     * step, the first pasted page stepped onto, the pick cleared.
     *
     * Each paste mints fresh ids again, so pasting the same copy twice yields two pages rather than two
     * claims on one identity. A page that sits on a PDF is refused when the target document is backed by a
     * different file: the reference would name bytes this document does not carry, and a refusal with a
     * sentence ([lastPageRefusal]) is the only honest answer.
     */
    fun pastePages(index: Int = -1): Boolean {
        val tab = active() ?: return false
        lastPageRefusal = null
        if (pageClipboard.isEmpty) return false
        val count = tab.document.pageCount
        if (count <= 0) return false
        val after = when {
            index >= 0 -> index
            tab.pickedPages.isEmpty -> tab.page
            else -> tab.pickedPages.pages.max()
        }.coerceIn(-1, count - 1)
        if (pageClipboard.pages.any { it.background is Background.Pdf } &&
            pageClipboard.pdfSource != tab.document.pdfSource()
        ) {
            lastPageRefusal = "That page belongs to another PDF — open that PDF here first."
            return false
        }
        val added = pageClipboard.pages.map(ElementId::freshCopy)
        val insertion = PageOps.insertAfter(tab.document.model.pages, after, added)
        if (insertion.pages === tab.document.model.pages) return false
        val step = tab.document.snapshot()
        tab.document.replacePages(insertion.pages)
        tab.record(step)
        tab.pickedPages = PageSelection()
        onStructure(tab)
        selectPage(tab, insertion.index.coerceIn(0, tab.document.pageCount - 1))
        return true
    }

    /**
     * Move the pages in [indices], in document order, so the first of them lands at [target] — the
     * sidebar's multi-page drag, one undo step through [PageOps.moveAll].
     *
     * A scattered selection travels as one block, which is what dragging two rows means: the pages you
     * picked keep their relative order and the rest of the document closes up behind them.
     */
    fun movePages(indices: Set<Int>, target: Int): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        val picked = indices.filter { it in 0 until count }.toSet()
        if (count <= 1 || picked.size >= count) return false
        val before = tab.document.snapshot()
        val pages = PageOps.moveAll(tab.document.model.pages, picked, target)
        if (pages === tab.document.model.pages) return false
        val order = ReorderMath.moveGroup(count, picked, target)
        tab.document.replacePages(pages)
        tab.record(before)
        onReorder(tab, order)
        selectPage(tab, target.coerceIn(0, tab.document.pageCount - 1))
        return true
    }

    /**
     * Move the page at [from] to [to] — the page list's one reordering command, through
     * [PageOps.move] and one undo step.
     *
     * The reference stays where it is: a reference is a fact about the **file**, and with the page order
     * changed it is still the file every page names ([PdfPageReferences] answers from anywhere in the
     * list). Only a delete can take it away, which is why that one [PdfPageReferences.keep]s it.
     */
    fun movePage(from: Int, to: Int): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 1) return false
        if (from !in 0 until count) return false
        val target = to.coerceIn(0, count - 1)
        if (target == from) return false
        val before = tab.document.snapshot()
        val pages = PageOps.move(tab.document.model.pages, from, target)
        if (pages === tab.document.model.pages) return false
        val order = ReorderMath.moveItem((0 until count).toList(), from, target)
        tab.document.replacePages(pages)
        tab.record(before)
        onReorder(tab, order)
        selectPage(tab, target)
        return true
    }

    /**
     * The advanced page-management question, or null while it is closed.
     *
     * It lives with the page commands rather than in the shell because it is one more way to change the
     * **list**, and every one of those goes through this class.
     */
    var range by mutableStateOf<PageManageRequest?>(null)
        private set

    /** Open the panel on the page in view, proposing a move that stays valid out of the box. */
    fun openRange(): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        if (count <= 0) return false
        range = PageManagePlans.opening(count, tab.page)
        return true
    }

    fun closeRange() {
        range = null
    }

    /** Retype or toggle one part of the open Manage pages question. */
    fun editRange(transform: (PageManageRequest) -> PageManageRequest) {
        range = range?.let(transform)
    }

    /**
     * **Move** the selected pages to the chosen destination as one undo step.
     *
     * The list is the document's order, so a PDF-backed document reorders which source page is drawn where
     * without touching the PDF, and the reference stays wherever it was.
     */
    fun moveRange(): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        val typed = range ?: return false
        val outcome = PageManagePlans.evaluate(typed, count) as? PageManageOutcome.ReadyMove ?: return false
        val selected = outcome.selected.toSet()
        val before = tab.document.snapshot()
        val moved = PageOps.moveAll(tab.document.model.pages, selected, outcome.targetIndex)
        if (moved === tab.document.model.pages) return false
        val order = ReorderMath.moveGroup(count, selected, outcome.targetIndex)
        tab.document.replacePages(moved)
        tab.record(before)
        onReorder(tab, order)
        selectPage(tab, outcome.targetIndex.coerceIn(0, tab.document.pageCount - 1))
        range = null
        return true
    }

    /**
     * **Delete** the selected pages as one undo step, keeping the document's PDF reference when the selection
     * happens to hold the page that carries it ([PdfPageReferences.keep]).
     */
    fun deleteRange(): Boolean {
        val tab = active() ?: return false
        val count = tab.document.pageCount
        val typed = range ?: return false
        val outcome = PageManagePlans.evaluate(typed, count) as? PageManageOutcome.ReadyDelete ?: return false
        val selected = outcome.selected.toSet()
        val before = tab.document.snapshot()
        val kept = PageOps.removeAll(tab.document.model.pages, selected)
        if (kept === tab.document.model.pages) return false
        val remaining = PdfPageReferences.keep(tab.document.model.pages, kept)
        tab.document.replacePages(remaining, removedTargets(tab, kept))
        tab.record(before)
        onStructure(tab)
        selectPage(tab, outcome.selected.first().coerceIn(0, tab.document.pageCount - 1))
        range = null
        return true
    }

    /** One page forward or back — the menu's two arrows, and what the page keys already do. */
    fun step(delta: Int): Boolean {
        val tab = active() ?: return false
        val target = tab.page + delta
        if (target !in 0 until tab.document.pageCount) return false
        selectPage(tab, target)
        edited(tab, target)
        return true
    }

    /** The strip's slot, reading the state it acts on. */
    fun actions(
        background: () -> Unit,
        format: () -> Unit,
        /** Resize the page in view — the panel's quick-size buttons. */
        onSize: (Double, Double) -> Unit = { _, _ -> },
        /** Step the page in view by quick-size steps — the same rows' `+` and `−` (`nudge`). */
        onNudge: (Int, Int) -> Unit = { _, _ -> },
    ): PageMenuActions {
        val tab = active()
        val count = tab?.document?.pageCount ?: 0
        val at = tab?.page ?: 0
        // Read here, in the value's own construction: `document.page` below reads the model, which is not
        // snapshot state, so this counter is the one thing that subscribes the composing caller to an edit.
        val edits = tab?.document?.edits ?: 0
        val page = tab?.let { runCatching { it.document.page(it.page) }.getOrNull() }
        return PageMenuActions(
            addPage = { addPage() },
            removePage = { removePage() },
            movePageUp = { tab?.let { movePage(it.page, it.page - 1) } },
            movePageDown = { tab?.let { movePage(it.page, it.page + 1) } },
            managePages = { openRange() },
            previousPage = { step(-1) },
            nextPage = { step(1) },
            format = format,
            background = background,
            page = at,
            pageCount = count,
            pageSize = page?.let { it.width to it.height },
            onSize = onSize,
            onNudge = onNudge,
            sizeUnit = sizeUnit(),
            sizeStepMm = sizeStepMm(),
            pageEdits = edits,
            formatLabel = page?.let { pageFormatLabel(it.width, it.height, sizeUnit()) },
            backgroundLabel = page?.let { pageBackgroundLabel(it.background) },
            canStep = count > 1,
            canRemove = count > 1,
            canMoveUp = count > 1 && at > 0,
            canMoveDown = count > 1 && at < count - 1,
            canManage = count > 0,
        )
    }
}

/**
 * Reorder the page list — the Pages menu's two move rows, one undo step.
 *
 * The page list is the **document's** order: a PDF-backed document reorders the sheets it writes on
 * without touching the PDF, and the export follows the new order (`DesktopPdfExport` writes each page by
 * the `pageno` its background still names).
 */
internal fun DesktopShellState.movePage(from: Int, to: Int): Boolean = pagesSection.movePage(from, to)

/** Drop one page by index — the sidebar row's own delete, refused for the last page. */
internal fun DesktopShellState.removePageAt(index: Int): Boolean = pagesSection.removePageAt(index)

/** Drop every picked page — the sidebar's multi-page delete, one undo step. */
internal fun DesktopShellState.removePages(indices: Set<Int>): Boolean = pagesSection.removePages(indices)

/** Drop the pages picked in the sidebar when `Delete` is pressed and no canvas marquee is active. */
internal fun DesktopShellState.removePickedPages(): Boolean = pagesSection.removePickedPages()

/** Move the picked pages as one block — the sidebar's multi-page drag, one undo step. */
internal fun DesktopShellState.movePages(indices: Set<Int>, target: Int): Boolean =
    pagesSection.movePages(indices, target)

/** Insert a blank sheet at [index] — the page list's `+` row, and the Pages menu's two insert rows. */
internal fun DesktopShellState.insertPageAt(index: Int, before: Boolean): Boolean =
    pagesSection.insertPageAt(index, before)

/** Duplicate page [index] as a page of its own — the Pages menu's row and `Ctrl+D` on the page list. */
internal fun DesktopShellState.duplicatePage(index: Int): Boolean = pagesSection.duplicatePage(index)

/** Copy the picked pages, or the page in view — the selection bar's Copy and `Ctrl+C`. */
internal fun DesktopShellState.copyPickedPages(): Boolean = pagesSection.copyPickedPages()

/** Cut the picked pages as one undo step — the bar's Cut and `Ctrl+X`. */
internal fun DesktopShellState.cutPickedPages(): Boolean = pagesSection.cutPickedPages()

/** Paste the copied pages after [index] (or after the page in view) — the bar's Paste and `Ctrl+V`. */
internal fun DesktopShellState.pastePages(index: Int = -1): Boolean = pagesSection.pastePages(index)

/** The last refused page paste's sentence, or null — what the status band reports. */
internal val DesktopShellState.pageRefusal: String?
    get() = pagesSection.lastPageRefusal

/**
 * A change to the page **list** invalidates every cached thumbnail: the bitmaps are filed by index, and an
 * inserted or removed sheet moves every index after it. The window clears the tab's map and lets the
 * sidebar's debounce repaint what is on screen (`DesktopQuiet`).
 */
internal fun DesktopShellState.pagesChanged(tab: DesktopTab) {
    thumbnails[tab.key]?.clear()
    refreshThumbnails()
}

/** Remap cached thumbnails across a pure page-order permutation so moved thumbnails stay warm. */
internal fun DesktopShellState.pagesReordered(tab: DesktopTab, newToOld: List<Int>) {
    thumbnails[tab.key]?.takeIf { it.isNotEmpty() }?.let { cache ->
        val old = HashMap(cache)
        cache.clear()
        newToOld.forEachIndexed { next, prev -> old[prev]?.let { cache[next] = it } }
    }
    refreshThumbnails()
}
