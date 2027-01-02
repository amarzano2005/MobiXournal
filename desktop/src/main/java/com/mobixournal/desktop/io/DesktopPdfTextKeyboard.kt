package com.mobixournal.desktop.io

import androidx.compose.ui.input.key.Key
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.render.PdfTextIndex

/**
 * Keyboard PDF text selection shortcuts for Desktop:
 * - `Ctrl+A` in Hand mode (or when PDF text is already selected) selects all words on the active PDF page.
 * - `Shift+Left/Right` extends by character, `Ctrl+Shift+Left/Right` by word, `Shift+Up/Down` by visual line.
 */
internal fun handlePdfTextKey(
    tab: DesktopTab,
    tool: DesktopTool,
    key: Key,
    ctrl: Boolean,
    shift: Boolean,
    alt: Boolean,
): Boolean {
    if (alt) return false
    if (ctrl && !shift && key == Key.A && (tool == DesktopTool.HAND || tab.pdfTextSelection != null)) {
        val words = DesktopPdfTextSelect.wordsOf(tab)
        if (words.isEmpty()) return false
        tab.pdfTextSelection = DesktopPdfTextSelection(tab.page, anchor = 0, focus = words.lastIndex)
        tab.pdfTextTouchHandles = false
        tab.activePdfAnnotation = null
        return true
    }
    val sel = tab.pdfTextSelection?.takeIf { it.page == tab.page } ?: return false
    if (!shift) return false
    val index = tab.pdfIndex ?: return false
    val pdfPage = DesktopPdfTextSelect.pdfPageOf(tab) ?: return false
    val next = when (key) {
        Key.DirectionLeft -> if (ctrl) stepWord(index.text, pdfPage, sel, -1) else stepChar(index.text, pdfPage, sel, -1)
        Key.DirectionRight -> if (ctrl) stepWord(index.text, pdfPage, sel, 1) else stepChar(index.text, pdfPage, sel, 1)
        Key.DirectionUp -> stepVerticalLine(index.text, pdfPage, sel, -1)
        Key.DirectionDown -> stepVerticalLine(index.text, pdfPage, sel, 1)
        else -> return false
    } ?: return true
    tab.pdfTextSelection = next
    tab.pdfTextTouchHandles = false
    return true
}

private fun stepWord(text: PdfTextIndex, pdfPage: Int, sel: DesktopPdfTextSelection, delta: Int): DesktopPdfTextSelection? {
    val words = text.words(pdfPage)
    if (words.isEmpty()) return null
    val target = (sel.focus + delta).coerceIn(0, words.lastIndex)
    return if (target == sel.focus && sel.focusChar < 0) null
    else sel.copy(focus = target, focusChar = -1)
}

private fun stepChar(text: PdfTextIndex, pdfPage: Int, sel: DesktopPdfTextSelection, delta: Int): DesktopPdfTextSelection? {
    val words = text.words(pdfPage)
    if (words.isEmpty()) return null
    var w = sel.focus.coerceIn(0, words.lastIndex)
    val len = words[w].text.length.coerceAtLeast(1)
    var c = when {
        sel.focusChar >= 0 -> sel.focusChar.coerceIn(0, len - 1)
        delta > 0 -> len - 1
        else -> 0
    }
    c += delta
    if (c < 0) {
        if (w <= 0) return null
        w--
        c = (words[w].text.length - 1).coerceAtLeast(0)
    } else if (c >= len) {
        if (w >= words.lastIndex) return null
        w++
        c = 0
    }
    return sel.copy(focus = w, focusChar = c)
}

private fun stepVerticalLine(
    text: PdfTextIndex,
    pdfPage: Int,
    sel: DesktopPdfTextSelection,
    deltaLines: Int,
): DesktopPdfTextSelection? {
    val moved = text.stepLine(pdfPage, sel.focus, sel.focusChar, deltaLines) ?: return null
    return sel.copy(focus = moved.first, focusChar = moved.second)
}
