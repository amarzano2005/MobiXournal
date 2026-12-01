package com.mobixournal.desktop.io
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.warmInk
import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.sheet.dismissSelection
import com.mobixournal.desktop.sheet.number
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.audio.withAudio
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Stroke

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.format.model.Background
import com.mobixournal.render.PdfAnnotationEdit
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationMatch
import com.mobixournal.render.PdfSelectionSpan
import com.mobixournal.render.PdfSelectionSpans
import com.mobixournal.render.PdfSheetRef
import com.mobixournal.render.PdfTextAvailability
import com.mobixournal.render.PdfTextHandle
import com.mobixournal.render.PdfTextHandleGrab
import com.mobixournal.render.PdfTextHandlePoint
import com.mobixournal.render.PdfTextHandles
import com.mobixournal.render.PdfTextRange
import com.mobixournal.render.PdfTextPhase
import com.mobixournal.render.PdfWord
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.StringSelection

/**
 * A **view-only** text selection on a PDF page: two word indices into the page's own reading order.
 *
 * It lives on the tab ([DesktopTab.pdfTextSelection]) and never in the document, for the reason the
 * app states in `docs/pdf.md`: selecting text is reading, so there is no page edit and no undo step,
 * and selecting-copying-saving leaves the file byte-identical. [anchor] is where the press landed and
 * [focus] is where the drag is now, so a selection can be grown and shrunk in either direction.
 */
internal data class DesktopPdfTextSelection(
    /** The **document** page it is on — a page change clears it, because it names words of one sheet. */
    val page: Int,
    val anchor: Int,
    val focus: Int,
    val anchorChar: Int = -1,
    val focusChar: Int = -1,
) {
    val first: Int get() = minOf(anchor, focus)
    val last: Int get() = maxOf(anchor, focus)

    /** Inclusive start character index within [first] (`0` when whole-word). */
    val startChar: Int get() = when {
        anchor < focus -> anchorChar.coerceAtLeast(0)
        focus < anchor -> focusChar.coerceAtLeast(0)
        anchorChar >= 0 && focusChar >= 0 -> minOf(anchorChar, focusChar)
        anchorChar >= 0 -> anchorChar
        else -> 0
    }

    /** Inclusive end character index within [last] (`-1` when through end of word). */
    val endChar: Int get() = when {
        anchor < focus -> focusChar
        focus < anchor -> anchorChar
        anchorChar >= 0 && focusChar >= 0 -> maxOf(anchorChar, focusChar)
        focusChar >= 0 -> focusChar
        else -> -1
    }
}

/**
 * The rules behind the PDF text-select slot: which word a press anchors, how far a drag reaches, and
 * what the system clipboard receives. Pure where it can be (the indices), thin where it cannot (PDFBox
 * has already answered the words).
 *
 * A page that is not a PDF page, or whose PDF carries no text layer, answers null — and the shell says
 * so in one English sentence rather than leaving the gesture silent ([DesktopPdfTextNotice]).
 */
internal object DesktopPdfTextSelect {

    /** The **PDF** page number this document page shows, or null when it sits on no PDF. */
    fun pdfPageOf(tab: DesktopTab): Int? {
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return null
        return (page.background as? Background.Pdf)?.pageNo
    }

    /** The words the current page's text layer holds — empty for a scan, a photograph or a `.mobix`. */
    fun wordsOf(tab: DesktopTab): List<PdfWord> {
        val index = tab.pdfIndex ?: return emptyList()
        val pdfPage = pdfPageOf(tab) ?: return emptyList()
        return index.words(pdfPage)
    }

    /** Whole-word selection entry at page point ([x], [y]), or null on whitespace. */
    fun begin(tab: DesktopTab, x: Double, y: Double, tolerancePt: Double = 0.0): DesktopPdfTextSelection? {
        val index = tab.pdfIndex ?: return null
        val pdfPage = pdfPageOf(tab) ?: return null
        val word = index.text.hitWord(pdfPage, x, y, tolerancePt) ?: return null
        return DesktopPdfTextSelection(tab.page, anchor = word, focus = word)
    }

    /** Character-accurate selection entry at page point ([x], [y]), or null on whitespace. */
    fun beginChar(tab: DesktopTab, x: Double, y: Double, tolerancePt: Double = 0.0): DesktopPdfTextSelection? {
        val index = tab.pdfIndex ?: return null
        val pdfPage = pdfPageOf(tab) ?: return null
        val (word, ch) = index.text.hitChar(pdfPage, x, y, tolerancePt) ?: return null
        return DesktopPdfTextSelection(tab.page, anchor = word, focus = word, anchorChar = ch, focusChar = ch)
    }

    /** Whole-visual-line selection entry at page point ([x], [y]), or null on whitespace. */
    fun selectLine(tab: DesktopTab, x: Double, y: Double, tolerancePt: Double = 0.0): DesktopPdfTextSelection? {
        val index = tab.pdfIndex ?: return null
        val pdfPage = pdfPageOf(tab) ?: return null
        val (lo, hi) = index.text.lineRangeAt(pdfPage, x, y, tolerancePt) ?: return null
        return DesktopPdfTextSelection(tab.page, anchor = lo, focus = hi)
    }

    /** Extend [selection] to the character or word under ([x], [y]), keeping its anchor. */
    fun extend(tab: DesktopTab, selection: DesktopPdfTextSelection, x: Double, y: Double): DesktopPdfTextSelection {
        if (selection.page != tab.page) return selection
        val index = tab.pdfIndex ?: return selection
        val pdfPage = pdfPageOf(tab) ?: return selection
        if (selection.anchorChar >= 0) {
            val (word, ch) = index.text.anchorChar(pdfPage, x, y) ?: return selection
            return selection.copy(focus = word, focusChar = ch)
        }
        val word = index.text.anchorWord(pdfPage, x, y) ?: return selection
        return selection.copy(focus = word)
    }

    /** The sliced word boxes a selection covers, in reading order — what the overlay washes. */
    fun boxes(tab: DesktopTab, selection: DesktopPdfTextSelection): List<PdfWord> {
        val index = tab.pdfIndex ?: return emptyList()
        val pdfPage = pdfPageOf(tab) ?: return emptyList()
        return index.text.rangeBoxes(pdfPage, selection.first, selection.last, selection.startChar, selection.endChar)
    }

    /** The selected text, respecting character endpoints and column/line breaks. */
    fun text(tab: DesktopTab, selection: DesktopPdfTextSelection): String {
        val index = tab.pdfIndex ?: return ""
        val pdfPage = pdfPageOf(tab) ?: return ""
        return index.text.rangeText(pdfPage, selection.first, selection.last, selection.startChar, selection.endChar)
    }
}

/**
 * [tab]'s text selection as the bar's own value; a null bounds is "no bar".
 *
 * When a quick colour swatch is picked ([DesktopTab.pdfQuickColour]), all three annotation actions
 * (Highlight, Underline, Strikethrough) use that colour until toggled off or a different selection begins.
 */
internal fun pdfTextCopyUi(
    tab: DesktopTab,
    highlightColour: Int,
    pen: com.mobixournal.desktop.ink.DesktopInk,
    onEdited: (Int) -> Unit = {},
): PdfTextCopyUi {
    val selection = tab.pdfTextSelection
    val allWords = if (selection == null) emptyList() else DesktopPdfTextSelect.wordsOf(tab)
    val words = if (selection == null) emptyList() else DesktopPdfTextSelect.boxes(tab, selection)
    val bands = PdfSelectionSpans.of(words)
    val handles = if (selection == null) emptyList() else DesktopPdfTextHandles.points(tab)
    val palette = tab.pdfAnnotationPalette
    val selectedQuery = if (selection == null) "" else DesktopPdfTextSelect.text(tab, selection).trim()
    val canFind = selectedQuery.length in 1..60 && !selectedQuery.contains('\n')
    val ro = tab.document.readOnly
    return PdfTextCopyUi(
        bounds = pdfTextSelectionBounds(tab),
        onCopy = { copyPdfTextOf(tab) },
        onHighlight = if (ro) null else ({ DesktopPdfTextHighlight.highlight(tab, palette.highlightColor, onEdited) }),
        onUnderline = if (ro) null else ({ DesktopPdfTextUnderline.underline(tab, palette.underlineColor, onEdited = onEdited) }),
        onStrikethrough = if (ro) null else ({ DesktopPdfTextStrikethrough.strikethrough(tab, palette.strikethroughColor, onEdited = onEdited) }),
        palette = palette,
        onSelectStyle = { kind -> tab.pdfAnnotationPalette = tab.pdfAnnotationPalette.withActive(kind) },
        onApplyStyleColor = if (ro) null else { kind, argb ->
            tab.pdfAnnotationPalette = tab.pdfAnnotationPalette.withActive(kind).withColor(kind, argb)
            when (kind) {
                PdfAnnotationKind.HIGHLIGHT -> DesktopPdfTextHighlight.highlight(tab, argb, onEdited)
                PdfAnnotationKind.UNDERLINE -> DesktopPdfTextUnderline.underline(tab, argb, onEdited = onEdited)
                PdfAnnotationKind.STRIKETHROUGH -> DesktopPdfTextStrikethrough.strikethrough(tab, argb, onEdited = onEdited)
            }
        },
        onFind = if (!canFind) null else ({
            tab.searchQuery = selectedQuery
            tab.searchOpen = true
            dismissSelection(tab)
        }),
        editBlockedReason = if (ro) "Read-only document" else null,
        onDeselect = { dismissSelection(tab) },
        spans = bands,
        active = selection?.let { focusSpanOf(it, allWords, bands) },
        settled = !tab.pdfTextSelecting,
        handles = handles,
        focusHandle = selection?.let { picked -> handles.lastOrNull { it.word == picked.focus } },
        onHandleNudge = { handle, delta -> DesktopPdfTextHandles.nudge(tab, handle, delta) },
    )
}

/**
 * The washed band the selection's **focus** end is on — looking up [selection.focus] against the sheet's
 * full [allWords] reading order (never the sliced range).
 */
private fun focusSpanOf(
    selection: DesktopPdfTextSelection,
    allWords: List<PdfWord>,
    bands: List<PdfSelectionSpan>,
): PdfSelectionSpan? {
    val focus = allWords.getOrNull(selection.focus) ?: return null
    val middle = (focus.top + focus.bottom) / 2.0
    return bands.firstOrNull { middle >= it.top && middle <= it.bottom }
}

internal object DesktopPdfTextHighlight {

    /** Write the selection's bands; false when there is nothing to write or the page took no edit. */
    fun highlight(tab: DesktopTab, colour: Int, onEdited: (Int) -> Unit = {}): Boolean {
        val selection = tab.pdfTextSelection ?: return false
        val words = DesktopPdfTextSelect.boxes(tab, selection)
        if (words.isEmpty()) return false
        val ink = if ((colour ushr 24) == 0xFF) colour.withAlpha(com.mobixournal.format.XoppColor.HIGHLIGHTER_ALPHA) else colour
        val strokes = com.mobixournal.render.MagneticHighlighter.selectionStrokes(words, ink)
        if (strokes.isEmpty()) return false
        val index = tab.page
        val before = tab.document.snapshot()
        val stamp = DesktopAudioSession.stamp(tab)
        val edited = tab.document.editPage(index) { page ->
            strokes.fold(page) { grown, stroke ->
                val band = if (stamp != null) stroke.withAudio(stamp) else stroke
                grown.withElement(band, tab.inkLayer(grown))
            }
        }
        if (edited == null) return false
        tab.record(before)
        tab.warmInk()
        tab.pdfTextSelection = null
        onEdited(index)
        DesktopPdfTextNotice.highlighted(words.size)
        return true
    }
}

internal object DesktopPdfTextUnderline {

    /** Write the selection's underline rules; false when there is nothing to write or the page took no edit. */
    fun underline(tab: DesktopTab, colour: Int, widthPt: Double? = null, onEdited: (Int) -> Unit = {}): Boolean {
        if (tab.document.readOnly) return false
        val selection = tab.pdfTextSelection ?: return false
        val words = DesktopPdfTextSelect.boxes(tab, selection)
        val strokes = if (widthPt != null) {
            com.mobixournal.render.PdfTextUnderline.strokes(words, colour, widthPt)
        } else {
            com.mobixournal.render.PdfTextUnderline.strokesAdaptive(words, colour)
        }
        if (strokes.isEmpty()) return false
        val page = tab.page
        val before = tab.document.snapshot()
        val stamp = DesktopAudioSession.stamp(tab)
        val edited = tab.document.editPage(page) { editedPage ->
            strokes.fold(editedPage) { grown, stroke ->
                val rule = if (stamp != null) stroke.withAudio(stamp) else stroke
                grown.withElement(rule, tab.inkLayer(grown))
            }
        }
        if (edited == null) return false
        tab.record(before)
        tab.warmInk()
        tab.pdfTextSelection = null
        onEdited(page)
        DesktopPdfTextNotice.underlined(words.size)
        return true
    }
}

internal object DesktopPdfTextStrikethrough {

    /** Write the selection's strikethrough rules; false when there is nothing to write or the page took no edit. */
    fun strikethrough(tab: DesktopTab, colour: Int, widthPt: Double? = null, onEdited: (Int) -> Unit = {}): Boolean {
        if (tab.document.readOnly) return false
        val selection = tab.pdfTextSelection ?: return false
        val words = DesktopPdfTextSelect.boxes(tab, selection)
        val strokes = if (widthPt != null) {
            com.mobixournal.render.PdfTextStrikethrough.strokes(words, colour, widthPt)
        } else {
            com.mobixournal.render.PdfTextStrikethrough.strokesAdaptive(words, colour)
        }
        if (strokes.isEmpty()) return false
        val page = tab.page
        val before = tab.document.snapshot()
        val stamp = DesktopAudioSession.stamp(tab)
        val edited = tab.document.editPage(page) { editedPage ->
            strokes.fold(editedPage) { grown, stroke ->
                val rule = if (stamp != null) stroke.withAudio(stamp) else stroke
                grown.withElement(rule, tab.inkLayer(grown))
            }
        }
        if (edited == null) return false
        tab.record(before)
        tab.warmInk()
        tab.pdfTextSelection = null
        onEdited(page)
        DesktopPdfTextNotice.struckThrough(words.size)
        return true
    }
}

/** Tap-to-Edit controller for existing PDF highlights, underlines, and strikethroughs. */
internal object DesktopPdfAnnotationEdit {

    fun tapAt(tab: DesktopTab, xPt: Double, yPt: Double, tolerancePt: Double = 6.0): Boolean {
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
        val words = DesktopPdfTextSelect.wordsOf(tab)
        val match = PdfAnnotationEdit.findAt(page, words, xPt, yPt, tolerancePt, tab.hiddenOn(tab.page))
            ?: return false
        tab.activePdfAnnotation = match
        return true
    }

    fun editUi(tab: DesktopTab, onEdited: (Int) -> Unit = {}): PdfAnnotationEditUi? {
        val match = tab.activePdfAnnotation ?: return null
        val ro = tab.document.readOnly
        return PdfAnnotationEditUi(
            match = match,
            canEdit = !ro,
            onRecolor = { argb ->
                tab.pdfAnnotationPalette = tab.pdfAnnotationPalette.withColor(match.kind, argb)
                replace(tab, match, PdfAnnotationEdit.recolor(match.stroke, argb), match.kind, onEdited)
            },
            onConvertKind = { kind ->
                val col = tab.pdfAnnotationPalette.colorFor(kind)
                tab.pdfAnnotationPalette = tab.pdfAnnotationPalette.withActive(kind)
                replace(tab, match, PdfAnnotationEdit.convertKind(match, kind, col), kind, onEdited)
            },
            onDelete = { delete(tab, match, onEdited) },
        )
    }

    private fun replace(
        tab: DesktopTab,
        match: PdfAnnotationMatch,
        updated: Stroke,
        newKind: PdfAnnotationKind,
        onEdited: (Int) -> Unit,
    ) {
        if (tab.document.readOnly) return
        val pageIdx = tab.page
        val before = tab.document.snapshot()
        val edited = tab.document.editPage(pageIdx) { page ->
            val layer = page.layers.getOrNull(match.layerIndex) ?: return@editPage page
            if (match.elementIndex !in layer.elements.indices) return@editPage page
            val elements = layer.elements.toMutableList().apply { this[match.elementIndex] = updated }
            val layers = page.layers.toMutableList().apply { this[match.layerIndex] = layer.copy(elements = elements) }
            page.copy(layers = layers)
        } ?: return
        tab.record(before)
        tab.warmInk()
        val words = DesktopPdfTextSelect.wordsOf(tab)
        val midX = (match.bounds.left + match.bounds.right) * 0.5
        val midY = updated.points.firstOrNull()?.y ?: ((match.lineTop + match.lineBottom) * 0.5)
        tab.activePdfAnnotation = PdfAnnotationEdit.findAt(edited, words, midX, midY, tolerancePt = 6.0)
            ?: match.copy(stroke = updated, kind = newKind)
        onEdited(pageIdx)
    }

    private fun delete(tab: DesktopTab, match: PdfAnnotationMatch, onEdited: (Int) -> Unit) {
        if (tab.document.readOnly) return
        val pageIdx = tab.page
        val before = tab.document.snapshot()
        tab.document.editPage(pageIdx) { page ->
            val layer = page.layers.getOrNull(match.layerIndex) ?: return@editPage page
            if (match.elementIndex !in layer.elements.indices) return@editPage page
            val elements = layer.elements.toMutableList().apply { removeAt(match.elementIndex) }
            val layers = page.layers.toMutableList().apply { this[match.layerIndex] = layer.copy(elements = elements) }
            page.copy(layers = layers)
        } ?: return
        tab.record(before)
        tab.warmInk()
        tab.activePdfAnnotation = null
        onEdited(pageIdx)
    }
}

/**
 * The union box of [tab]'s text selection, in page points — where its Copy bar is placed — or null when
 * nothing is selected.
 */
internal fun pdfTextSelectionBounds(tab: DesktopTab): com.mobixournal.render.Bounds? {
    val selection = tab.pdfTextSelection ?: return null
    val words = DesktopPdfTextSelect.boxes(tab, selection)
    if (words.isEmpty()) return null
    return com.mobixournal.render.Bounds(
        left = words.minOf { it.left },
        top = words.minOf { it.top },
        right = words.maxOf { it.right },
        bottom = words.maxOf { it.bottom },
    )
}

/**
 * Copy [tab]'s PDF text selection to the system clipboard, and say so in the status bar.
 *
 * One rule for the two doors onto the same act — `Ctrl+C` and the selection's Copy bar — so a keyboard
 * copy and a clicked one cannot disagree about what they put on the clipboard.
 */
internal fun copyPdfTextOf(tab: DesktopTab): Boolean {
    val selection = tab.pdfTextSelection ?: return false
    val text = DesktopPdfTextSelect.text(tab, selection)
    if (text.isBlank() || !DesktopPdfTextClipboard.copy(text)) return false
    DesktopPdfTextNotice.copied(DesktopPdfTextSelect.boxes(tab, selection).size)
    return true
}

/**
 * The system clipboard, the route `DesktopSelectionCommands` already uses for an element copy.
 *
 * Guarded because a headless toolkit has no clipboard: a copy that cannot happen answers false, and the
 * caller leaves the selection alone rather than claiming it copied.
 */
internal object DesktopPdfTextClipboard {

    fun copy(
        text: String,
        clipboard: Clipboard? = runCatching { Toolkit.getDefaultToolkit().systemClipboard }.getOrNull(),
    ): Boolean {
        if (text.isBlank() || clipboard == null) return false
        return runCatching {
            clipboard.setContents(StringSelection(text), null)
            true
        }.getOrDefault(false)
    }
}

/**
 * The one sentence the status bar owes a reader whose page had no text to select — the page is a scan,
 * a photograph, or a `.mobix` page, and an empty gesture with no explanation reads as a broken tool.
 *
 * An object with snapshot state, exactly like `DesktopExportNotice`: the bar re-reads it, and a new
 * gesture replaces the sentence rather than stacking messages.
 */
internal object DesktopPdfTextNotice {

    var text: String? by mutableStateOf(null)
        private set

    /**
     * The action the sentence offers, if any: a **Try again** after a failed read, nothing when the sentence
     * is just news. The band draws it beside the words (`DesktopStatus`).
     */
    var retry: (() -> Unit)? by mutableStateOf(null)
        private set

    /** Say [sentence], with [retry] when the reader can do something about it. */
    fun show(sentence: String, retry: (() -> Unit)? = null) {
        text = sentence
        this.retry = retry
    }

    /** `No text on this page` — a scan, which is not a failure and offers nothing. */
    fun noText() = show(PdfTextAvailability.NO_TEXT_SENTENCE)

    /** `Reading this PDF's text…` — the walk is running, so there is nothing to retry. */
    fun reading() = show(PdfTextAvailability.INDEXING_SENTENCE)

    /** What the slot says when the press landed between the words of a page that has them. */
    fun missedWord() = show("Press on a word to select it.")

    /**
     * The page's own state, from the shared `PdfTextAvailability`: a failed read comes with the one action
     * that helps.
     */
    fun unavailable(availability: PdfTextAvailability, onRetry: () -> Unit = {}) {
        show(
            sentence = availability.notice(pageShowsPdf = true) ?: PdfTextAvailability.NO_TEXT_SENTENCE,
            retry = if (availability.canRetry) onRetry else null,
        )
    }

    /** `Copied 4 words` — the confirmation a silent clipboard never gives. */
    fun copied(words: Int) = show(if (words == 1) "Copied 1 word" else "Copied $words words")

    /** `Highlighted 4 words` — the page changed, and the bar says which words it marked. */
    fun highlighted(words: Int) = show(if (words == 1) "Highlighted 1 word" else "Highlighted $words words")

    /** `Underlined 4 words` — the same confirmation for the ink's other verb. */
    fun underlined(words: Int) = show(if (words == 1) "Underlined 1 word" else "Underlined $words words")

    /** `Struck through 4 words` — confirmation for strikethrough annotations. */
    fun struckThrough(words: Int) = show(if (words == 1) "Struck through 1 word" else "Struck through $words words")

    fun clear() {
        text = null
        retry = null
    }
}

/**
 * **Where the window's PDF text layer stands**, per cache key — the process half the tab cannot hold.
 *
 * `DesktopTab.pdfIndex` is the result, and null means both "still being read" and "no text to be had"; this
 * keeps the difference, plus the reason a broken read broke. It is the window's reflection of the tablet's
 * `PdfTextStatus`, and both feed the same `PdfTextAvailability` copy so the two shells cannot tell a reader
 * two different things about one file.
 *
 * [retryToken] is how a **Try again** reaches the loader: the effect that reads the index keys on it, so
 * bumping it re-runs the read after the cache has been told to forget the failed entry.
 */
internal object DesktopPdfTextStatus {

    private val entries = mutableStateMapOf<String, PdfTextAvailability>()

    /** Bumped by a retry; the loader's effect keys on it. */
    var retryToken by mutableStateOf(0)
        private set

    fun of(key: String?): PdfTextAvailability = key?.let { entries[it] } ?: PdfTextAvailability()

    fun indexing(key: String) {
        entries[key] = PdfTextAvailability(PdfTextPhase.INDEXING)
    }

    fun ready(key: String) {
        entries[key] = PdfTextAvailability(PdfTextPhase.READY)
    }

    fun failed(key: String, reason: String?) {
        entries[key] = PdfTextAvailability(PdfTextPhase.FAILED, failure = reason)
    }

    /** Ask for the read again: the loader is woken, and the failed entry stops answering. */
    fun retry() {
        retryToken++
    }
}

/**
 * The slot's answer for [tab]: the phase of the index it is waiting on, and — once the index is there — how
 * many words **this sheet** holds, which is what separates a digital page from a scan in one document.
 *
 * A tab whose page is not a PDF page answers its phase with no words, and the caller says nothing at all: the
 * slot is about a PDF sheet, not about a notebook.
 */
internal fun pdfTextAvailabilityOf(tab: DesktopTab): PdfTextAvailability {
    val stored = DesktopPdfTextStatus.of(tab.pdfIndexKey)
    if (stored.phase != PdfTextPhase.READY) return stored
    val index = tab.pdfIndex ?: return stored
    val sheet = DesktopPdfTextSelect.pdfPageOf(tab) ?: return stored.copy(wordsOnPage = 0)
    return stored.copy(wordsOnPage = index.text.words(sheet).size)
}

/** Forget the cached index and read this tab's PDF again — what the slot's **Try again** does. */
internal fun DesktopTab.retryPdfIndex() {
    pdfIndexKey?.let { key -> DesktopPdfIndexCache.forget(key) }
    pdfIndex = null
    DesktopPdfTextStatus.retry()
}

/**
 * The window's half of the PDF text selection's **endpoint handles**: the tab's range as the shared
 * [PdfTextHandles] rules take it, and the writes a grab, a drag or a key makes back onto the tab.
 *
 * The geometry is not forked here. `PdfTextHandles` decides where the two dots sit, which one a press grabs,
 * how a crossing keeps the grabbed end, and how far a key's step may go — all of it in page points, tested on
 * the JVM; this object only supplies the sheet of the page in view and stores the answer on
 * [DesktopTab.pdfTextSelection], which stays view state (no page edit, no undo step).
 *
 * The pen is deliberately not a handle device: a stylus press keeps the tool in hand, exactly as it does for
 * the reading double click, so a stroke drawn across a dot is still a stroke (`docs/pdf.md`). A mouse or a
 * touch drag adjusts the passage; the keyboard reaches the same move through the handles' own arrow keys.
 */
internal object DesktopPdfTextHandles {

    /**
     * The tab's selection as a shared [PdfTextRange] with the **sheet** its page draws, or null when there is
     * no selection, it was made on another page, or that page shows no PDF.
     */
    fun rangeOf(tab: DesktopTab): PdfTextRange? {
        val selection = tab.pdfTextSelection ?: return null
        if (selection.page != tab.page) return null
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return null
        // `PdfSheetRef.of` answers null for a page with no PDF background, and names the sheet by the page's own
        // `Background.Pdf.pageNo` rather than by its position in the notebook.
        val sheet = PdfSheetRef.of(page) ?: return null
        return PdfTextRange(sheet, selection.anchor, selection.focus, selection.anchorChar, selection.focusChar)
    }

    /** The two dots of [tab]'s selection, in page points — empty when nothing is selected. */
    fun points(tab: DesktopTab): List<PdfTextHandlePoint> {
        val index = tab.pdfIndex ?: return emptyList()
        val range = rangeOf(tab) ?: return emptyList()
        return PdfTextHandles.points(index.text, range)
    }

    /**
     * The handle a press at page point ([x], [y]) grabs, with this window's screen-sized target converted at
     * [zoom] and [density] (`PdfTextHandles.touchRadiusPt`).
     */
    fun grab(tab: DesktopTab, x: Double, y: Double, density: Float, zoom: Float): PdfTextHandleGrab? {
        val index = tab.pdfIndex ?: return null
        val range = rangeOf(tab) ?: return null
        val radius = PdfTextHandles.touchRadiusPt(
            PdfTextHandles.touchRadiusPx(density).toDouble(),
            (zoom * density).toDouble(),
        )
        return PdfTextHandles.grab(index.text, range, x, y, radius)
    }

    /**
     * Drag [grab] to page point ([x], [y]); true when the range actually moved.
     *
     * The tab keeps its page, anchor and focus; only the grabbed end's word changes, so crossing the other end
     * reverses the passage without the grabbed dot leaving the hand.
     */
    fun dragTo(tab: DesktopTab, grab: PdfTextHandleGrab, x: Double, y: Double): Boolean {
        val index = tab.pdfIndex ?: return false
        val selection = tab.pdfTextSelection ?: return false
        val range = rangeOf(tab) ?: return false
        val moved = PdfTextHandles.drag(index.text, range, grab, x, y)
        return adopt(tab, selection.anchor, selection.focus, moved)
    }

    /**
     * Move one end of the selection by [delta] words — the accessible and keyboard path to the same adjustment a
     * drag makes. True when the range changed; a step past the sheet's first or last word changes nothing.
     */
    fun nudge(tab: DesktopTab, handle: PdfTextHandle, delta: Int): Boolean {
        val index = tab.pdfIndex ?: return false
        val selection = tab.pdfTextSelection ?: return false
        val range = rangeOf(tab) ?: return false
        val moved = PdfTextHandles.nudge(index.text, range, handle, delta)
        return adopt(tab, selection.anchor, selection.focus, moved)
    }

    /** Store [moved]'s word and character indices on the tab, keeping its page and reporting change. */
    private fun adopt(tab: DesktopTab, anchor: Int, focus: Int, moved: PdfTextRange): Boolean {
        val selection = tab.pdfTextSelection ?: return false
        if (moved.anchor == anchor &&
            moved.focus == focus &&
            moved.anchorChar == selection.anchorChar &&
            moved.focusChar == selection.focusChar
        ) return false
        tab.pdfTextSelection = selection.copy(
            anchor = moved.anchor,
            focus = moved.focus,
            anchorChar = moved.anchorChar,
            focusChar = moved.focusChar,
        )
        return true
    }
}
