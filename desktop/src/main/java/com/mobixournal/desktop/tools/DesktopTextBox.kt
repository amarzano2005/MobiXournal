package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.sheet.placeLivingElement
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.thumbnail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.input.TextFieldValue
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import com.mobixournal.render.ElementBounds
import com.mobixournal.render.PageSelection
import com.mobixournal.render.rectRegion

/**
 * The window's **Text tool**, as a piece of the shell: the box being typed, and the one moment it becomes
 * an element.
 *
 * It is separate from [DesktopShellState] because it is a lifetime of its own — a draft that opens on a
 * press, follows the keys, and ends on `Esc`, a click elsewhere, or a tool change — and because the shell
 * file is at its size budget (`SourceStructureTest`). The shell holds one of these and passes its
 * [box] to the canvas, which draws it; the document is untouched until [commit].
 *
 * The rules that matter, and why:
 *  - **nothing is written while typing.** A box that is abandoned leaves no element and no undo step,
 *    which is what the tablet's text commit does too.
 *  - **a blank box commits nothing.** Pressing with the Text slot and changing your mind must not add an
 *    empty `<text>` to the file or a step to the history.
 *  - **one commit is one element and one undo step**, appended to the page's top layer through
 *    [placeLivingElement] and left selected, like every other placement.
 *  - **a box opened on existing words replaces them where they are.** The element keeps its layer, its
 *    index in it, its id, its font, its size and its colour; the retype is one edit and one undo step.
 *    Emptying it deletes the box (the tablet's rule), and closing it untouched records nothing.
 */
class DesktopTextBox {

    /** The box being typed, or null while the Text tool has no field up. */
    var box: TextBoxDraft? by mutableStateOf(null)
        private set

    var defaultFont: String by mutableStateOf(TEXT_FONT)
        private set
    var defaultSizePt: Double? by mutableStateOf(null)
        private set
    var defaultColour: Int? by mutableStateOf(null)
        private set
    var defaultBold: Boolean by mutableStateOf(false)
        private set
    var defaultItalic: Boolean by mutableStateOf(false)
        private set
    var defaultUnderline: Boolean by mutableStateOf(false)
        private set
    var defaultStrikethrough: Boolean by mutableStateOf(false)
        private set
    var defaultHighlight: Int? by mutableStateOf(null)
        private set
    var defaultAlign: TextAlign by mutableStateOf(TextAlign.LEFT)
        private set
    var defaultLineSpacing: Double by mutableStateOf(1.0)
        private set
    var defaultListKind: TextListKind by mutableStateOf(TextListKind.NONE)
        private set

    /** Whether the current box was opened from Select mode (so commit keeps selection in Select mode). */
    private var openedFromSelect: Boolean = false

    /** Incremented when a toolbar input finishes an edit and keyboard focus should return to the text box. */
    var focusRequestTick: Int by mutableStateOf(0)
        private set

    /** Ask the active text editor to reclaim keyboard focus (preserving its current selection). */
    fun requestFocus() {
        if (box != null) focusRequestTick++
    }

    /**
     * Open a box at ([x], [y]) on [tab]'s page, or commit and close the open box when clicking empty
     * paper outside it (avoiding a phantom cursor on deselect).
     */
    fun begin(
        tab: DesktopTab,
        x: Double,
        y: Double,
        pageW: Double,
        pageH: Double,
        ink: DesktopInk,
        paneIndex: Int = 0,
        onEdited: (DesktopTab, Int) -> Unit,
    ) {
        val wasOpen = box != null
        val prevEditing = box?.editing
        commit(tab, onEdited)
        val page = runCatching { tab.document.page(tab.page) }.getOrNull()
        val hit = page?.let { textBoxHit(it, x, y) }
        if (wasOpen && (hit == null || hit === prevEditing)) return

        openedFromSelect = false
        tab.selection = null
        val opened = textBoxAt(tab, x, y, pageW, pageH, ink)
        box = if (hit != null) {
            opened.copy(paneIndex = paneIndex)
        } else {
            val chosenFont = FontDescription.parse(defaultFont).copy(bold = defaultBold, italic = defaultItalic).compose()
            val chosenSize = defaultSizePt ?: opened.size
            val chosenColour = defaultColour ?: opened.colour
            val initialTypingStyle = if (defaultUnderline || defaultStrikethrough || defaultHighlight != null) {
                TextRun(
                    text = "",
                    bold = defaultBold,
                    italic = defaultItalic,
                    underline = defaultUnderline,
                    strikethrough = defaultStrikethrough,
                    color = chosenColour,
                    highlightColor = defaultHighlight,
                    font = defaultFont,
                    size = chosenSize,
                )
            } else {
                null
            }
            opened.copy(
                font = chosenFont,
                size = chosenSize,
                colour = chosenColour,
                align = defaultAlign,
                lineSpacing = defaultLineSpacing,
                listKind = defaultListKind,
                typingStyle = initialTypingStyle,
                paneIndex = paneIndex,
            )
        }
    }

    /** Open an existing [element] for inline editing from Select mode. */
    fun openExisting(
        tab: DesktopTab,
        element: TextElement,
        pageW: Double,
        pageH: Double,
        paneIndex: Int = 0,
    ) {
        if (box?.editing === element && box?.paneIndex == paneIndex) return
        openedFromSelect = true
        tab.selection = null
        box = editingBox(tab, pageW, pageH, element, element.x, element.y).copy(paneIndex = paneIndex)
    }

    /**
     * Take the field's answer — its text **and** its caret — into the draft. The page is still untouched.
     * The caret has to travel with the text: a field rebuilt from the string alone would put it back at
     * the end on every keystroke, which is what made correcting a word in the middle impossible.
     */
    fun change(value: TextFieldValue) {
        box = box?.withField(value)
    }

    /**
     * Take the lane's answer for the box's **face, size or ink**. The page is still untouched: a restyle
     * while typing changes what the commit will write, not what the document holds.
     */
    fun restyle(edited: TextElement) {
        box = box?.withStyle(edited)
    }

    /** Move the active draft by ([dxPt], [dyPt]). */
    fun moveBy(dxPt: Double, dyPt: Double) {
        box = box?.movedBy(dxPt, dyPt)
    }

    /** Resize the active draft's wrap width in page points. */
    fun resizeWidth(widthPt: Double) {
        box = box?.resizedTo(widthPt)
    }

    /** Resize the active draft from its left edge by [dxPt]. */
    fun resizeFromLeft(dxPt: Double) {
        box = box?.resizedFromLeft(dxPt)
    }

    /** Resize the active draft from its top edge by [dyPt]. */
    fun resizeFromTop(dyPt: Double) {
        box = box?.resizedFromTop(dyPt)
    }

    /** Resize the active draft's minimum visual height in page points. */
    fun resizeHeight(heightPt: Double) {
        box = box?.resizedHeight(heightPt)
    }

    /** Toggle bold on the selection, typing cursor, or pending default. */
    fun toggleBold() {
        val current = box
        if (current == null) {
            defaultBold = !defaultBold
            return
        }
        val next = !DesktopRichText.activeRunStyle(current).bold
        defaultBold = next
        box = if (current.typing.selection.collapsed && current.text.isEmpty()) {
            current.withStyle(current.element().withBold(next))
        } else {
            current.withRunStyle { it.copy(bold = next) }
        }
    }

    /** Toggle italic on the selection, typing cursor, or pending default. */
    fun toggleItalic() {
        val current = box
        if (current == null) {
            defaultItalic = !defaultItalic
            return
        }
        val next = !DesktopRichText.activeRunStyle(current).italic
        defaultItalic = next
        box = if (current.typing.selection.collapsed && current.text.isEmpty()) {
            current.withStyle(current.element().withItalic(next))
        } else {
            current.withRunStyle { it.copy(italic = next) }
        }
    }

    /** Toggle underline on the selection, typing cursor, or pending default. */
    fun toggleUnderline() {
        val current = box
        if (current == null) {
            defaultUnderline = !defaultUnderline
            return
        }
        val next = !DesktopRichText.activeRunStyle(current).underline
        defaultUnderline = next
        box = current.withRunStyle { it.copy(underline = next) }
    }

    /** Toggle strikethrough on the selection, typing cursor, or pending default. */
    fun toggleStrikethrough() {
        val current = box
        if (current == null) {
            defaultStrikethrough = !defaultStrikethrough
            return
        }
        val next = !DesktopRichText.activeRunStyle(current).strikethrough
        defaultStrikethrough = next
        box = current.withRunStyle { it.copy(strikethrough = next) }
    }

    /** Set font family on the selection, typing cursor, or pending default. */
    fun setFontFamily(family: String) {
        defaultFont = family
        val current = box ?: return
        box = if (current.typing.selection.collapsed && current.text.isEmpty()) {
            current.withStyle(current.element().withFamily(family))
        } else {
            current.withRunStyle { it.copy(font = family) }
        }
    }

    /** Set font size (pt) on the selection, typing cursor, or pending default. */
    fun setFontSize(sizePt: Double) {
        val clamped = sizePt.coerceIn(TEXT_MIN_SIZE_PT, 72.0)
        defaultSizePt = clamped
        val current = box ?: return
        box = if (current.typing.selection.collapsed && current.text.isEmpty()) {
            current.copy(size = clamped)
        } else {
            current.withRunStyle { it.copy(size = clamped) }
        }
    }

    /** Set ink color on the selection, typing cursor, or pending default. */
    fun setInkColor(argb: Int) {
        defaultColour = argb
        val current = box ?: return
        box = if (current.typing.selection.collapsed && current.text.isEmpty()) {
            current.copy(colour = argb)
        } else {
            current.withRunStyle { it.copy(color = argb) }
        }
    }

    /** Set or clear highlight color (`null` removes highlight) on the selection, typing cursor, or pending default. */
    fun setHighlightColor(argb: Int?) {
        defaultHighlight = argb
        val current = box ?: return
        box = current.withRunStyle { it.copy(highlightColor = argb) }
    }

    /** Set paragraph alignment on the active box or pending default. */
    fun setAlign(align: TextAlign) {
        defaultAlign = align
        val current = box ?: return
        box = current.copy(
            align = align,
            widthPt = current.widthPt ?: current.width,
        )
    }

    /** Set line spacing multiplier on the active box or pending default. */
    fun setLineSpacing(spacing: Double) {
        defaultLineSpacing = spacing
        box = box?.copy(lineSpacing = spacing)
    }

    /** Toggle list kind ([TextListKind.BULLET] or [TextListKind.NUMBERED]). */
    fun toggleList(kind: TextListKind) {
        val current = box
        if (current == null) {
            defaultListKind = if (defaultListKind == kind) TextListKind.NONE else kind
            return
        }
        val next = if (current.listKind == kind) TextListKind.NONE else kind
        defaultListKind = next
        box = current.copy(listKind = next)
    }

    /** Clear inline formatting on the selection or pending defaults. */
    fun clearFormatting() {
        val current = box
        if (current == null) {
            defaultBold = false
            defaultItalic = false
            defaultUnderline = false
            defaultStrikethrough = false
            defaultHighlight = null
            defaultListKind = TextListKind.NONE
            return
        }
        if (current.typing.selection.collapsed) {
            defaultBold = false
            defaultItalic = false
            defaultUnderline = false
            defaultStrikethrough = false
            defaultHighlight = null
            defaultListKind = TextListKind.NONE
        }
        box = current.withoutFormatting()
    }

    /**
     * Write the box as **one** element and one undo step, then close it — or drop it when it is blank and
     * new, or when the page it was opened on is no longer the page being shown.
     *
     * [onEdited] is the shell's own after-edit hook (the thumbnail goes stale, the quiet period starts), so
     * a committed box is indistinguishable from a stroke in everything that follows one.
     */
    fun commit(tab: DesktopTab?, onEdited: (DesktopTab, Int) -> Unit) {
        val draft = box ?: return
        val selectAfter = openedFromSelect
        openedFromSelect = false
        box = null
        if (tab == null || draft.tabKey != tab.key || draft.page != tab.page) return
        val existing = draft.editing
        if (existing == null) {
            if (draft.blank) return
            placeLivingElement(tab, draft.element()) { index -> onEdited(tab, index) }
            if (!selectAfter) tab.selection = null
            return
        }
        val fresh = if (draft.blank) null else draft.element()
        // A box closed exactly as it was opened is not an edit: no element, no undo step.
        if (fresh == existing) return
        rewrite(tab, existing, fresh, selectAfter, onEdited)
    }

    /**
     * Replace (or, with [fresh] null, remove) one text box in the place it held, as one edit and one undo
     * step, and leave the box selected only when [selectAfter] is true (opened from Select mode).
     */
    private fun rewrite(
        tab: DesktopTab,
        existing: TextElement,
        fresh: TextElement?,
        selectAfter: Boolean,
        onEdited: (DesktopTab, Int) -> Unit,
    ) {
        val index = tab.page
        val page = runCatching { tab.document.page(index) }.getOrNull() ?: return
        val rewritten = page.replaceTextBox(existing, fresh) ?: return
        val before = tab.document.snapshot()
        if (tab.document.editPage(index) { rewritten.page } == null) return
        tab.record(before)
        tab.selection = if (selectAfter) {
            rewritten.ref?.let { ref ->
                val element = fresh ?: return@let null
                val bounds = ElementBounds.of(element)
                PageSelection(rectRegion(bounds.left, bounds.top, bounds.right, bounds.bottom), setOf(ref))
            }
        } else {
            null
        }
        onEdited(tab, index)
    }

    /** Commit and close the open box from an outside click, leaving no selection behind. */
    fun dismissOutside(tab: DesktopTab?, onEdited: (DesktopTab, Int) -> Unit) {
        openedFromSelect = false
        commit(tab, onEdited)
    }

    /** Close the box without writing it — the page is exactly what it was. */
    fun drop() {
        box = null
    }

    /**
     * The key a live box hands the shell: `Esc` is the commit, and every other key belongs to the field
     * (a letter is a letter, `Space` is a space, `Delete` deletes a character). Null when no box is up, so
     * the rest of the keyboard is the shell's again.
     */
    fun command(key: Key): TextBoxKey? = if (box == null) null else textBoxCommand(key)
}
