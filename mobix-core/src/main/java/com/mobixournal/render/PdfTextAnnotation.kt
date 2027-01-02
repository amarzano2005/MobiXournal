package com.mobixournal.render

import com.mobixournal.design.PenPalette
import com.mobixournal.format.XoppColor
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import kotlin.math.abs

/** The three text-markup styles the PDF popup produces and edits. */
enum class PdfAnnotationKind(val label: String) {
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strike"),
}

/**
 * Remembers an independent colour per [PdfAnnotationKind] and which style the popup's 1-tap swatch
 * row applies right now (Proposta A).
 */
data class PdfAnnotationPalette(
    val active: PdfAnnotationKind = PdfAnnotationKind.HIGHLIGHT,
    val highlightColor: Int = PenPalette.YELLOW,
    val underlineColor: Int = PenPalette.RED,
    val strikethroughColor: Int = PenPalette.RED,
) {
    fun colorFor(kind: PdfAnnotationKind): Int = when (kind) {
        PdfAnnotationKind.HIGHLIGHT -> highlightColor
        PdfAnnotationKind.UNDERLINE -> underlineColor
        PdfAnnotationKind.STRIKETHROUGH -> strikethroughColor
    }

    fun withActive(kind: PdfAnnotationKind): PdfAnnotationPalette = copy(active = kind)

    fun withColor(kind: PdfAnnotationKind, argb: Int): PdfAnnotationPalette = when (kind) {
        PdfAnnotationKind.HIGHLIGHT -> copy(highlightColor = argb)
        PdfAnnotationKind.UNDERLINE -> copy(underlineColor = argb)
        PdfAnnotationKind.STRIKETHROUGH -> copy(strikethroughColor = argb)
    }

    companion object {
        const val QUICK_COLOR_COUNT = 5

        /** First 5 opaque colours of the active highlighter palette (for HIGHLIGHT) or pen palette (for UNDERLINE/STRIKETHROUGH). */
        fun quickColorsFor(
            kind: PdfAnnotationKind,
            penColors: List<Int>,
            highlighterColors: List<Int>,
        ): List<Int> {
            val source = if (kind == PdfAnnotationKind.HIGHLIGHT) highlighterColors else penColors
            val fallback = if (kind == PdfAnnotationKind.HIGHLIGHT) PenPalette.HIGHLIGHTER_COLORS else PenPalette.COLORS
            return source.ifEmpty { fallback }
                .map(PenPalette::opaque)
                .distinct()
                .take(QUICK_COLOR_COUNT)
        }
    }
}

/** One line stroke belonging to a tapped PDF text annotation group. */
data class PdfAnnotationMember(
    val layerIndex: Int,
    val elementIndex: Int,
    val stroke: Stroke,
    val lineTop: Double,
    val lineBottom: Double,
    val bounds: Bounds,
)

/** A tapped PDF text annotation resolved back to its page layer/element(s) and underlying text line(s). */
data class PdfAnnotationMatch(
    val layerIndex: Int,
    val elementIndex: Int,
    val stroke: Stroke,
    val kind: PdfAnnotationKind,
    val bounds: Bounds,
    val lineTop: Double,
    val lineBottom: Double,
    val members: List<PdfAnnotationMember> = emptyList(),
) {
    /** All strokes in this annotation group (single-element fallback when [members] is empty). */
    fun allMembers(): List<PdfAnnotationMember> =
        members.ifEmpty {
            listOf(PdfAnnotationMember(layerIndex, elementIndex, stroke, lineTop, lineBottom, bounds))
        }
}

/**
 * Pure geometry and stroke transforms for **Tap-to-Edit** on existing PDF highlights, underlines, and
 * strikethroughs (keeping everything ordinary lossless `Stroke` ink in `.mobix` / `.xopp`).
 */
object PdfAnnotationEdit {

    fun findAt(
        page: Page,
        words: List<PdfWord>,
        xPt: Double,
        yPt: Double,
        tolerancePt: Double = 6.0,
        hiddenLayers: Set<Int> = emptySet(),
    ): PdfAnnotationMatch? {
        for (layerIdx in page.layers.indices.reversed()) {
            if (layerIdx in hiddenLayers) continue
            val elements = page.layers[layerIdx].elements
            for (elIdx in elements.indices.reversed()) {
                val stroke = elements[elIdx] as? Stroke ?: continue
                val match = matchStroke(layerIdx, elIdx, stroke, words, xPt, yPt, tolerancePt)
                if (match != null) return expandGroup(page.layers[layerIdx].elements, layerIdx, match, words)
            }
        }
        return null
    }

    private fun expandGroup(
        elements: List<com.mobixournal.format.model.Element>,
        layerIdx: Int,
        seed: PdfAnnotationMatch,
        words: List<PdfWord>,
    ): PdfAnnotationMatch {
        val candidates = ArrayList<PdfAnnotationMember>()
        for (i in elements.indices) {
            val s = elements[i] as? Stroke ?: continue
            if (s.color != seed.stroke.color) continue
            val m = classifyStroke(layerIdx, i, s, words) ?: continue
            if (m.kind != seed.kind) continue
            candidates += PdfAnnotationMember(m.layerIndex, m.elementIndex, m.stroke, m.lineTop, m.lineBottom, m.bounds)
        }
        val seedMember = PdfAnnotationMember(seed.layerIndex, seed.elementIndex, seed.stroke, seed.lineTop, seed.lineBottom, seed.bounds)
        if (candidates.size <= 1) return seed.copy(members = listOf(seedMember))
        val connected = ArrayList<PdfAnnotationMember>()
        val remaining = candidates.toMutableList()
        remaining.removeAll { it.elementIndex == seed.elementIndex }
        connected += seedMember
        val queue = ArrayDeque<PdfAnnotationMember>().apply { add(seedMember) }
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val it = remaining.iterator()
            while (it.hasNext()) {
                val other = it.next()
                if (areAdjacentMembers(cur, other)) {
                    it.remove()
                    connected += other
                    queue.add(other)
                }
            }
        }
        if (connected.size <= 1) return seed.copy(members = listOf(seedMember))
        val ordered = connected.sortedWith(compareBy<PdfAnnotationMember>({ it.lineTop }, { it.bounds.left }))
        val union = Bounds(
            left = ordered.minOf { it.bounds.left },
            top = ordered.minOf { it.bounds.top },
            right = ordered.maxOf { it.bounds.right },
            bottom = ordered.maxOf { it.bounds.bottom },
        )
        return seed.copy(bounds = union, members = ordered)
    }

    private fun areAdjacentMembers(a: PdfAnnotationMember, b: PdfAnnotationMember): Boolean {
        val hA = (a.lineBottom - a.lineTop).coerceAtLeast(4.0)
        val hB = (b.lineBottom - b.lineTop).coerceAtLeast(4.0)
        val maxH = maxOf(hA, hB)
        val vGap = maxOf(b.lineTop - a.lineBottom, a.lineTop - b.lineBottom)
        if (vGap > maxH * 1.35 || vGap < -maxH * 0.5) return false
        val hOverlap = minOf(a.bounds.right, b.bounds.right) - maxOf(a.bounds.left, b.bounds.left)
        if (hOverlap > 4.0) return true
        return false
    }

    private fun classifyStroke(
        layerIdx: Int,
        elIdx: Int,
        stroke: Stroke,
        words: List<PdfWord>,
    ): PdfAnnotationMatch? {
        if (stroke.points.size != 2 || !stroke.uniformWidth || stroke.lineStyle != LineStyle.PLAIN) return null
        val p0 = stroke.points[0]
        val p1 = stroke.points[1]
        if (abs(p0.y - p1.y) > 1.0) return null
        val left = minOf(p0.x, p1.x)
        val right = maxOf(p0.x, p1.x)
        if (right - left < 3.0) return null
        val midY = (p0.y + p1.y) * 0.5
        val w = p0.width.coerceAtLeast(0.5)
        if (stroke.tool != Tool.HIGHLIGHTER && stroke.tool != Tool.PEN) return null
        val overlapped = resolveLineWords(words, stroke.tool, left, right, midY, w)
        if (stroke.tool == Tool.PEN && overlapped.isEmpty()) return null
        val lineTop = overlapped.minOfOrNull { it.top } ?: (midY - w * 0.5)
        val lineBottom = overlapped.maxOfOrNull { it.bottom } ?: (midY + w * 0.5)
        val lineH = (lineBottom - lineTop).coerceAtLeast(4.0)
        val kind = when {
            stroke.tool == Tool.HIGHLIGHTER -> PdfAnnotationKind.HIGHLIGHT
            midY >= lineTop + lineH * 0.78 -> PdfAnnotationKind.UNDERLINE
            else -> PdfAnnotationKind.STRIKETHROUGH
        }
        val boxTop = minOf(lineTop, midY - w * 0.5)
        val boxBottom = maxOf(lineBottom, midY + w * 0.5)
        return PdfAnnotationMatch(layerIdx, elIdx, stroke, kind, Bounds(left, boxTop, right, boxBottom), lineTop, lineBottom)
    }

    private fun matchStroke(
        layerIdx: Int,
        elIdx: Int,
        stroke: Stroke,
        words: List<PdfWord>,
        xPt: Double,
        yPt: Double,
        tolerancePt: Double,
    ): PdfAnnotationMatch? {
        if (stroke.points.size != 2 || !stroke.uniformWidth || stroke.lineStyle != LineStyle.PLAIN) return null
        val p0 = stroke.points[0]
        val p1 = stroke.points[1]
        if (abs(p0.y - p1.y) > 1.0) return null
        val left = minOf(p0.x, p1.x)
        val right = maxOf(p0.x, p1.x)
        if (right - left < 3.0) return null
        val midY = (p0.y + p1.y) * 0.5
        val w = p0.width.coerceAtLeast(0.5)
        val hitHalfY = maxOf(w * 0.5 + 2.0, tolerancePt)
        if (xPt < left - tolerancePt || xPt > right + tolerancePt) return null
        if (yPt < midY - hitHalfY || yPt > midY + hitHalfY) return null

        if (stroke.tool != Tool.HIGHLIGHTER && stroke.tool != Tool.PEN) return null
        val overlapped = resolveLineWords(words, stroke.tool, left, right, midY, w)
        if (stroke.tool == Tool.PEN && overlapped.isEmpty()) return null

        val lineTop = overlapped.minOfOrNull { it.top } ?: (midY - w * 0.5)
        val lineBottom = overlapped.maxOfOrNull { it.bottom } ?: (midY + w * 0.5)
        val lineH = (lineBottom - lineTop).coerceAtLeast(4.0)
        val kind = when {
            stroke.tool == Tool.HIGHLIGHTER -> PdfAnnotationKind.HIGHLIGHT
            midY >= lineTop + lineH * 0.78 -> PdfAnnotationKind.UNDERLINE
            else -> PdfAnnotationKind.STRIKETHROUGH
        }
        val boxTop = minOf(lineTop, midY - w * 0.5)
        val boxBottom = maxOf(lineBottom, midY + w * 0.5)
        return PdfAnnotationMatch(
            layerIndex = layerIdx,
            elementIndex = elIdx,
            stroke = stroke,
            kind = kind,
            bounds = Bounds(left, boxTop, right, boxBottom),
            lineTop = lineTop,
            lineBottom = lineBottom,
        )
    }

    /** Recolour [stroke] keeping its geometry and tool, preserving highlighter alpha. */
    fun recolor(stroke: Stroke, argb: Int): Stroke {
        val ink = if (stroke.tool == Tool.HIGHLIGHTER && (argb ushr 24) == 0xFF) {
            argb.withAlpha(XoppColor.HIGHLIGHTER_ALPHA)
        } else {
            argb or (0xFF shl 24)
        }
        return stroke.copy(color = ink)
    }

    /** Convert [match] to [targetKind] at the same line span, with crisp butt caps. */
    fun convertKind(match: PdfAnnotationMatch, targetKind: PdfAnnotationKind, argb: Int): Stroke {
        val left = match.bounds.left
        val right = match.bounds.right
        val lineH = (match.lineBottom - match.lineTop).coerceAtLeast(4.0)
        val stroke = when (targetKind) {
            PdfAnnotationKind.HIGHLIGHT -> {
                val padY = minOf(MagneticHighlighter.BAND_PAD_PT, lineH * 0.08)
                val bandH = lineH + 2.0 * padY
                val midY = (match.lineTop + match.lineBottom) * 0.5
                val ink = if ((argb ushr 24) == 0xFF) argb.withAlpha(XoppColor.HIGHLIGHTER_ALPHA) else argb
                Stroke(
                    tool = Tool.HIGHLIGHTER,
                    color = ink,
                    capStyle = "butt",
                    points = listOf(StrokePoint(left, midY, bandH), StrokePoint(right, midY, bandH)),
                    uniformWidth = true,
                    lineStyle = LineStyle.PLAIN,
                )
            }
            PdfAnnotationKind.UNDERLINE -> {
                val w = PdfTextUnderline.proportionalWidthPt(lineH)
                val y = match.lineBottom + PdfTextUnderline.proportionalGapPt(lineH)
                Stroke(
                    tool = Tool.PEN,
                    color = argb or (0xFF shl 24),
                    capStyle = "butt",
                    points = listOf(StrokePoint(left, y, w), StrokePoint(right, y, w)),
                    uniformWidth = true,
                    lineStyle = LineStyle.PLAIN,
                )
            }
            PdfAnnotationKind.STRIKETHROUGH -> {
                val w = PdfTextUnderline.proportionalWidthPt(lineH)
                val y = match.lineTop + lineH * PdfTextStrikethrough.MID_FRACTION
                Stroke(
                    tool = Tool.PEN,
                    color = argb or (0xFF shl 24),
                    capStyle = "butt",
                    points = listOf(StrokePoint(left, y, w), StrokePoint(right, y, w)),
                    uniformWidth = true,
                    lineStyle = LineStyle.PLAIN,
                )
            }
        }
        return stroke.copy(id = match.stroke.id)
    }

    /**
     * Build an updated [PdfAnnotationMatch] in-place after recolouring or converting [match], preserving
     * [PdfAnnotationMatch.layerIndex], [PdfAnnotationMatch.elementIndex], and line metrics instead of
     * re-running hit-testing at the new stroke position (which could jump onto adjacent annotations).
     */
    fun withUpdatedStroke(
        match: PdfAnnotationMatch,
        updated: Stroke,
        newKind: PdfAnnotationKind,
    ): PdfAnnotationMatch {
        val p0 = updated.points.firstOrNull()
        val halfW = (p0?.width ?: 1.0).coerceAtLeast(0.5) * 0.5
        val midY = p0?.y ?: ((match.lineTop + match.lineBottom) * 0.5)
        val boxTop = minOf(match.lineTop, midY - halfW)
        val boxBottom = maxOf(match.lineBottom, midY + halfW)
        return match.copy(
            stroke = updated,
            kind = newKind,
            bounds = Bounds(match.bounds.left, boxTop, match.bounds.right, boxBottom),
        )
    }

    /** Recolour every member stroke in [match]. */
    fun recolorGroup(match: PdfAnnotationMatch, argb: Int): List<Pair<PdfAnnotationMember, Stroke>> =
        match.allMembers().map { member -> member to recolor(member.stroke, argb) }

    /** Convert every member stroke in [match] to [targetKind] with [argb]. */
    fun convertGroupKind(
        match: PdfAnnotationMatch,
        targetKind: PdfAnnotationKind,
        argb: Int,
    ): List<Pair<PdfAnnotationMember, Stroke>> =
        match.allMembers().map { member ->
            val single = PdfAnnotationMatch(
                member.layerIndex, member.elementIndex, member.stroke,
                match.kind, member.bounds, member.lineTop, member.lineBottom,
            )
            member to convertKind(single, targetKind, argb)
        }

    /** Build an updated group [PdfAnnotationMatch] in place after recolouring or converting. */
    fun withUpdatedGroup(
        match: PdfAnnotationMatch,
        updates: List<Pair<PdfAnnotationMember, Stroke>>,
        newKind: PdfAnnotationKind,
    ): PdfAnnotationMatch {
        if (updates.isEmpty()) return match
        val updatedMembers = updates.map { (member, stroke) ->
            val single = PdfAnnotationMatch(
                member.layerIndex, member.elementIndex, member.stroke,
                match.kind, member.bounds, member.lineTop, member.lineBottom,
            )
            val updated = withUpdatedStroke(single, stroke, newKind)
            member.copy(stroke = stroke, bounds = updated.bounds)
        }
        val lead = updatedMembers.firstOrNull { it.elementIndex == match.elementIndex } ?: updatedMembers.first()
        val union = Bounds(
            left = updatedMembers.minOf { it.bounds.left },
            top = updatedMembers.minOf { it.bounds.top },
            right = updatedMembers.maxOf { it.bounds.right },
            bottom = updatedMembers.maxOf { it.bounds.bottom },
        )
        return match.copy(
            layerIndex = lead.layerIndex,
            elementIndex = lead.elementIndex,
            stroke = lead.stroke,
            kind = newKind,
            bounds = union,
            lineTop = lead.lineTop,
            lineBottom = lead.lineBottom,
            members = updatedMembers,
        )
    }

    /**
     * Find all PDF text annotation strokes on [page] overlapping [selectedWords], grouped by
     * [PdfAnnotationKind] so re-selecting annotated text lights up and toggles existing marks.
     */
    fun matchingSelection(
        page: Page,
        allWords: List<PdfWord>,
        selectedWords: List<PdfWord>,
        hiddenLayers: Set<Int> = emptySet(),
    ): Map<PdfAnnotationKind, List<Stroke>> {
        val spans = PdfSelectionSpans.of(selectedWords)
        if (spans.isEmpty()) return emptyMap()
        val found = LinkedHashMap<PdfAnnotationKind, MutableList<Stroke>>()
        for (layerIdx in page.layers.indices) {
            if (layerIdx in hiddenLayers) continue
            for (el in page.layers[layerIdx].elements) {
                val stroke = el as? Stroke ?: continue
                if (stroke.points.size != 2 || !stroke.uniformWidth || stroke.lineStyle != LineStyle.PLAIN) continue
                if (stroke.tool != Tool.HIGHLIGHTER && stroke.tool != Tool.PEN) continue
                val p0 = stroke.points[0]
                val p1 = stroke.points[1]
                if (abs(p0.y - p1.y) > 1.0) continue
                val left = minOf(p0.x, p1.x)
                val right = maxOf(p0.x, p1.x)
                if (right - left < 3.0) continue
                val midY = (p0.y + p1.y) * 0.5
                val w = p0.width.coerceAtLeast(0.5)
                val overlapped = resolveLineWords(allWords, stroke.tool, left, right, midY, w)
                if (stroke.tool == Tool.PEN && overlapped.isEmpty()) continue
                val lineTop = overlapped.minOfOrNull { it.top } ?: (midY - w * 0.5)
                val lineBottom = overlapped.maxOfOrNull { it.bottom } ?: (midY + w * 0.5)
                val strokeWidth = right - left
                val matchesSpan = spans.any { span ->
                    val overlapX = minOf(right, span.right) - maxOf(left, span.left)
                    if (overlapX <= 2.0 || overlapX < minOf(strokeWidth, span.width) * 0.45) return@any false
                    val bandTop = minOf(lineTop, midY - w * 0.5)
                    val bandBottom = maxOf(lineBottom, midY + w * 0.5)
                    minOf(bandBottom, span.bottom) - maxOf(bandTop, span.top) > 1.0
                }
                if (!matchesSpan) continue
                val lineH = (lineBottom - lineTop).coerceAtLeast(4.0)
                val kind = when {
                    stroke.tool == Tool.HIGHLIGHTER -> PdfAnnotationKind.HIGHLIGHT
                    midY >= lineTop + lineH * 0.78 -> PdfAnnotationKind.UNDERLINE
                    else -> PdfAnnotationKind.STRIKETHROUGH
                }
                found.getOrPut(kind) { ArrayList() }.add(stroke)
            }
        }
        return found
    }

    private fun resolveLineWords(
        words: List<PdfWord>,
        tool: Tool,
        left: Double,
        right: Double,
        midY: Double,
        strokeWidth: Double,
    ): List<PdfWord> {
        val horiz = words.filter { it.right > left && it.left < right }
        if (horiz.isEmpty()) return emptyList()
        if (tool == Tool.HIGHLIGHTER) {
            val bandTop = midY - strokeWidth * 0.5
            val bandBottom = midY + strokeWidth * 0.5
            val inBand = horiz.filter { it.centerY in bandTop..bandBottom }.ifEmpty {
                horiz.filter { word ->
                    val wordH = (word.bottom - word.top).coerceAtLeast(1.0)
                    val overlap = minOf(word.bottom, bandBottom) - maxOf(word.top, bandTop)
                    overlap >= PdfSelectionSpans.LINE_OVERLAP_RATIO * wordH
                }
            }
            val anchor = inBand.minByOrNull { abs(it.centerY - midY) } ?: return emptyList()
            return wordsOnLine(inBand, anchor)
        }
        val strikeCandidates = horiz.filter { midY in it.top..it.bottom }
        if (strikeCandidates.isNotEmpty()) {
            val anchor = strikeCandidates.minByOrNull { abs(it.centerY - midY) }!!
            return wordsOnLine(strikeCandidates, anchor)
        }
        val underCandidates = horiz.filter { word ->
            val wordH = (word.bottom - word.top).coerceAtLeast(1.0)
            val distBelow = midY - word.bottom
            word.centerY < midY && distBelow in -1.5..maxOf(4.0, wordH * 0.45)
        }
        val anchor = underCandidates.maxByOrNull { it.bottom } ?: return emptyList()
        return wordsOnLine(underCandidates, anchor)
    }

    private fun wordsOnLine(candidates: List<PdfWord>, anchor: PdfWord): List<PdfWord> {
        val anchorH = (anchor.bottom - anchor.top).coerceAtLeast(1.0)
        return candidates.filter { word ->
            val wordH = (word.bottom - word.top).coerceAtLeast(1.0)
            abs(word.centerY - anchor.centerY) <= 0.4 * minOf(anchorH, wordH)
        }
    }
}
