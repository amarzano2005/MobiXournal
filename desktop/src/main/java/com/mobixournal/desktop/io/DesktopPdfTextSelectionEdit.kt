package com.mobixournal.desktop.io

import com.mobixournal.audio.withAudio
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.ink.warmInk
import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Stroke
import com.mobixournal.render.MagneticHighlighter
import com.mobixournal.render.PdfAnnotationEdit
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationMatch
import com.mobixournal.render.PdfAnnotationMember
import com.mobixournal.render.PdfTextStrikethrough
import com.mobixournal.render.PdfTextUnderline
import com.mobixournal.render.PdfWord

/** Tracks strokes applied per style during a desktop PDF text selection for combinable toggle/recolour. */
internal class DesktopPdfAppliedSelection {
    var key: DesktopPdfTextSelection? = null
    val strokesByKind = LinkedHashMap<PdfAnnotationKind, List<Stroke>>()

    fun sync(selection: DesktopPdfTextSelection?) {
        if (key != selection) {
            key = selection
            strokesByKind.clear()
        }
    }

    fun clear() {
        key = null
        strokesByKind.clear()
    }
}

/** Combinable style toggles and in-place recolouring for desktop PDF text selections. */
internal object DesktopPdfTextSelectionEdit {

    /**
     * Pure, side-effect-free lookup of styles currently present on [selectedWords] in the document.
     * Reading `tab.document.edits` ensures Compose recomposes immediately after Undo/Redo.
     */
    fun appliedStylesFor(
        tab: DesktopTab,
        allWords: List<PdfWord>,
        selectedWords: List<PdfWord>,
    ): Map<PdfAnnotationKind, Int> {
        @Suppress("UNUSED_VARIABLE")
        val rev = tab.document.edits
        if (selectedWords.isEmpty()) return emptyMap()
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return emptyMap()
        val existing = PdfAnnotationEdit.matchingSelection(page, allWords, selectedWords, tab.hiddenOn(tab.page))
        val colors = LinkedHashMap<PdfAnnotationKind, Int>()
        for ((kind, strokes) in existing) {
            val last = strokes.lastOrNull() ?: continue
            colors[kind] = last.color or (0xFF shl 24)
        }
        return colors
    }

    fun seedAppliedStyles(tab: DesktopTab, allWords: List<PdfWord>, selectedWords: List<PdfWord>): Map<PdfAnnotationKind, Int> =
        appliedStylesFor(tab, allWords, selectedWords)

    fun buildStrokes(kind: PdfAnnotationKind, colour: Int, words: List<PdfWord>): List<Stroke> {
        if (words.isEmpty()) return emptyList()
        return when (kind) {
            PdfAnnotationKind.HIGHLIGHT -> {
                val ink = if ((colour ushr 24) == 0xFF) colour.withAlpha(com.mobixournal.format.XoppColor.HIGHLIGHTER_ALPHA) else colour
                MagneticHighlighter.selectionStrokes(words, ink)
            }
            PdfAnnotationKind.UNDERLINE -> PdfTextUnderline.strokesAdaptive(words, colour)
            PdfAnnotationKind.STRIKETHROUGH -> PdfTextStrikethrough.strokesAdaptive(words, colour)
        }
    }

    private fun currentStrokesFor(tab: DesktopTab, kind: PdfAnnotationKind): List<Stroke> {
        val selection = tab.pdfTextSelection ?: return emptyList()
        val currentPage = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return emptyList()
        val allWords = DesktopPdfTextSelect.wordsOf(tab)
        val selectedWords = DesktopPdfTextSelect.boxes(tab, selection)
        val matched = PdfAnnotationEdit.matchingSelection(currentPage, allWords, selectedWords, tab.hiddenOn(tab.page))[kind].orEmpty()
        val tracked = tab.pdfAppliedSelection.strokesByKind[kind].orEmpty()
            .filter { s -> currentPage.layers.any { l -> l.elements.any { it === s } } }
        return (matched + tracked).distinctBy { System.identityHashCode(it) }
    }

    fun toggleStyle(tab: DesktopTab, kind: PdfAnnotationKind, colour: Int, onEdited: (Int) -> Unit = {}): Boolean {
        if (tab.document.readOnly) return false
        val selection = tab.pdfTextSelection ?: return false
        tab.pdfAppliedSelection.sync(selection)
        val existing = currentStrokesFor(tab, kind)
        if (existing.isNotEmpty()) {
            if (replaceStrokes(tab, existing, emptyList(), onEdited) != null) {
                tab.pdfAppliedSelection.strokesByKind.remove(kind)
                return false
            }
        } else {
            tab.pdfAppliedSelection.strokesByKind.remove(kind)
        }
        return applyOrRecolorStyle(tab, kind, colour, onEdited)
    }

    fun applyOrRecolorStyle(tab: DesktopTab, kind: PdfAnnotationKind, colour: Int, onEdited: (Int) -> Unit = {}): Boolean {
        if (tab.document.readOnly) return false
        val selection = tab.pdfTextSelection ?: return false
        tab.pdfAppliedSelection.sync(selection)
        val words = DesktopPdfTextSelect.boxes(tab, selection)
        val strokes = buildStrokes(kind, colour, words)
        if (strokes.isEmpty()) return false
        val existing = currentStrokesFor(tab, kind)
        val inserted = replaceStrokes(tab, existing, strokes, onEdited) ?: return false
        tab.pdfAppliedSelection.strokesByKind[kind] = inserted
        when (kind) {
            PdfAnnotationKind.HIGHLIGHT -> DesktopPdfTextNotice.highlighted(words.size)
            PdfAnnotationKind.UNDERLINE -> DesktopPdfTextNotice.underlined(words.size)
            PdfAnnotationKind.STRIKETHROUGH -> DesktopPdfTextNotice.struckThrough(words.size)
        }
        return true
    }

    fun replaceStrokes(tab: DesktopTab, remove: List<Stroke>, add: List<Stroke>, onEdited: (Int) -> Unit): List<Stroke>? {
        if (tab.document.readOnly) return null
        val pageIdx = tab.page
        val before = tab.document.snapshot()
        val stamp = DesktopAudioSession.stamp(tab)
        val stamped = add.map { if (stamp != null) it.withAudio(stamp) else it }
        var changed = false
        val edited = tab.document.editPage(pageIdx) { page ->
            val stripped = page.layers.map { layer ->
                if (remove.isEmpty()) layer
                else {
                    val kept = layer.elements.filterNot { el -> remove.any { it === el } }
                    if (kept.size == layer.elements.size) layer else {
                        changed = true
                        layer.copy(elements = kept)
                    }
                }
            }
            var base = if (changed) page.copy(layers = stripped) else page
            if (stamped.isNotEmpty()) {
                changed = true
                stamped.forEach { base = base.withElement(it, tab.inkLayer(base)) }
            }
            if (changed) base else page
        }
        if (edited == null || !changed) return null
        tab.record(before)
        tab.warmInk()
        onEdited(pageIdx)
        return stamped
    }
}

/** Atomic multi-line Tap-to-Edit updates for desktop PDF annotation groups (one edit, one undo step). */
internal object DesktopPdfAnnotationGroupOps {

    fun replaceGroup(
        tab: DesktopTab,
        match: PdfAnnotationMatch,
        updates: List<Pair<PdfAnnotationMember, Stroke>>,
        newKind: PdfAnnotationKind,
        onEdited: (Int) -> Unit,
    ) {
        if (tab.document.readOnly || updates.isEmpty()) return
        val pageIdx = tab.page
        val before = tab.document.snapshot()
        val byLayer = updates.groupBy { it.first.layerIndex }
        tab.document.editPage(pageIdx) { page ->
            val layers = page.layers.toMutableList()
            for ((layerIdx, layerUpdates) in byLayer) {
                val layer = layers.getOrNull(layerIdx) ?: continue
                val elements = layer.elements.toMutableList()
                for ((member, stroke) in layerUpdates) {
                    if (member.elementIndex in elements.indices) {
                        elements[member.elementIndex] = stroke
                    }
                }
                layers[layerIdx] = layer.copy(elements = elements)
            }
            page.copy(layers = layers)
        } ?: return
        tab.record(before)
        tab.warmInk()
        tab.activePdfAnnotation = PdfAnnotationEdit.withUpdatedGroup(match, updates, newKind)
        onEdited(pageIdx)
    }

    fun deleteGroup(tab: DesktopTab, match: PdfAnnotationMatch, onEdited: (Int) -> Unit) {
        if (tab.document.readOnly) return
        val pageIdx = tab.page
        val before = tab.document.snapshot()
        val byLayer = match.allMembers().groupBy { it.layerIndex }
        tab.document.editPage(pageIdx) { page ->
            val layers = page.layers.toMutableList()
            for ((layerIdx, members) in byLayer) {
                val layer = layers.getOrNull(layerIdx) ?: continue
                val elements = layer.elements.toMutableList()
                val indicesDesc = members.map { it.elementIndex }.distinct().sortedDescending()
                for (elIdx in indicesDesc) {
                    if (elIdx in elements.indices) elements.removeAt(elIdx)
                }
                layers[layerIdx] = layer.copy(elements = elements)
            }
            page.copy(layers = layers)
        } ?: return
        tab.record(before)
        tab.warmInk()
        tab.activePdfAnnotation = null
        onEdited(pageIdx)
    }
}
