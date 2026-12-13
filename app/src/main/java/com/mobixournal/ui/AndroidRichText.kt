package com.mobixournal.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import kotlin.math.max
import kotlin.math.min

/**
 * Rich-text helpers for Android inline text editing: run splitting, style inspection,
 * selection-over-highlight compositing, and live list visual transformations.
 */
internal object AndroidRichText {

    /** Map a `.xopp` font family name to an Android Compose [FontFamily]. */
    fun fontFamilyOf(name: String): FontFamily {
        com.mobixournal.render.BundledTextFonts.fontFamilyFor(name)?.let { return it }
        val key = name.trim().lowercase()
        return when {
            key == "inter" -> com.mobixournal.ui.theme.Inter
            key == "serif" || key == "times new roman" || key == "georgia" || key == "cambria" -> FontFamily.Serif
            key == "monospace" || key == "mono" || key == "courier new" ||
                key == "dejavu sans mono" || key == "dejavusansmono" ||
                key == "jetbrains mono" || "mono" in key -> FontFamily.Monospace
            else -> FontFamily.SansSerif
        }
    }

    /** Convert [pt] at canvas [scale] into exact pixel-sized [TextUnit] for Compose `TextStyle`. */
    fun scaledSp(pt: Double, scale: Float, density: Density): TextUnit {
        val px = (pt * scale).toFloat().coerceAtLeast(1f)
        return TextUnit(px / (density.density * density.fontScale), TextUnitType.Sp)
    }

    /** Map model [TextAlign] to Compose [androidx.compose.ui.text.style.TextAlign]. */
    fun composeAlign(align: TextAlign): androidx.compose.ui.text.style.TextAlign = when (align) {
        TextAlign.LEFT -> androidx.compose.ui.text.style.TextAlign.Start
        TextAlign.CENTER -> androidx.compose.ui.text.style.TextAlign.Center
        TextAlign.RIGHT -> androidx.compose.ui.text.style.TextAlign.End
        TextAlign.JUSTIFY -> androidx.compose.ui.text.style.TextAlign.Justify
    }

    /** Resolved effective style of a run (inheriting from base font/size/color when null). */
    data class ResolvedRunStyle(
        val font: String,
        val size: Double,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val strikethrough: Boolean,
        val color: Int,
        val highlightColor: Int?,
    )

    /** Resolve effective style at [selectionStart]..[selectionEnd] for toolbar active indicators. */
    fun activeRunStyle(
        runs: List<TextRun>,
        selectionStart: Int,
        selectionEnd: Int,
        baseFont: String,
        baseSize: Double,
        baseColor: Int,
    ): ResolvedRunStyle {
        val fd = FontDescription.parse(baseFont)
        val fallback = ResolvedRunStyle(
            font = fd.family,
            size = baseSize,
            bold = fd.bold,
            italic = fd.italic,
            underline = false,
            strikethrough = false,
            color = baseColor,
            highlightColor = null,
        )
        if (runs.isEmpty()) return fallback

        val start = min(selectionStart, selectionEnd)
        val end = max(selectionStart, selectionEnd)
        var pos = 0
        val matched = mutableListOf<TextRun>()
        for (run in runs) {
            val len = run.text.length
            val runEnd = pos + len
            val hits = if (start == end) {
                (pos < start && start <= runEnd) || (start == 0 && pos == 0)
            } else {
                runEnd > start && pos < end
            }
            if (hits) matched.add(run)
            pos = runEnd
        }
        val first = matched.firstOrNull() ?: runs.last()
        return ResolvedRunStyle(
            font = first.font ?: fd.family,
            size = first.size ?: baseSize,
            bold = first.bold ?: fd.bold,
            italic = first.italic ?: fd.italic,
            underline = first.underline,
            strikethrough = first.strikethrough,
            color = first.color ?: baseColor,
            highlightColor = first.highlightColor,
        )
    }

    /**
     * Apply a style transform to `[selStart, selEnd)` in [runs], splitting runs at boundaries
     * and normalizing base `bold`/`italic` so toggling them off always works.
     */
    fun applyStyle(
        runs: List<TextRun>,
        plainText: String,
        selStart: Int,
        selEnd: Int,
        baseFont: String,
        transform: (TextRun) -> TextRun,
    ): List<TextRun> {
        val start = min(selStart, selEnd).coerceIn(0, plainText.length)
        val end = max(selStart, selEnd).coerceIn(0, plainText.length)
        if (start >= end) return runs

        val fd = FontDescription.parse(baseFont)
        val normalized = if (runs.isEmpty() && plainText.isNotEmpty()) {
            listOf(TextRun(text = plainText, bold = fd.bold, italic = fd.italic))
        } else runs

        val out = mutableListOf<TextRun>()
        var pos = 0
        for (run in normalized) {
            val runEnd = pos + run.text.length
            if (runEnd <= start || pos >= end) {
                out.add(run)
            } else {
                val localStart = (start - pos).coerceIn(0, run.text.length)
                val localEnd = (end - pos).coerceIn(0, run.text.length)
                if (localStart > 0) {
                    out.add(run.copy(text = run.text.substring(0, localStart)))
                }
                if (localEnd > localStart) {
                    out.add(transform(run.copy(text = run.text.substring(localStart, localEnd))))
                }
                if (localEnd < run.text.length) {
                    out.add(run.copy(text = run.text.substring(localEnd)))
                }
            }
            pos = runEnd
        }
        return mergeAdjacent(out)
    }

    /** Sync [runs] when [oldText] changes to [newText], applying [typingStyle] to inserted characters. */
    fun syncRunsWithTextChange(
        oldRuns: List<TextRun>,
        oldText: String,
        newText: String,
        baseFont: String,
        typingStyle: ResolvedRunStyle,
    ): List<TextRun> {
        if (oldText == newText) return oldRuns
        if (newText.isEmpty()) return emptyList()

        val fd = FontDescription.parse(baseFont)
        val source = if (oldRuns.isEmpty() && oldText.isNotEmpty()) {
            listOf(TextRun(text = oldText, bold = fd.bold, italic = fd.italic))
        } else {
            oldRuns
        }

        var prefix = 0
        val minLen = min(oldText.length, newText.length)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++

        var suffix = 0
        while (suffix < minLen - prefix &&
            oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) {
            suffix++
        }

        val oldMidEnd = oldText.length - suffix
        val inserted = newText.substring(prefix, newText.length - suffix)

        val out = mutableListOf<TextRun>()
        var pos = 0
        var insertedPlaced = false
        for (run in source) {
            val runEnd = pos + run.text.length
            if (runEnd <= prefix) {
                out.add(run)
            } else if (pos >= oldMidEnd) {
                if (!insertedPlaced && inserted.isNotEmpty()) {
                    out.add(typingRun(inserted, typingStyle, baseFont))
                    insertedPlaced = true
                }
                out.add(run)
            } else {
                val keepLeft = (prefix - pos).coerceIn(0, run.text.length)
                if (keepLeft > 0) out.add(run.copy(text = run.text.substring(0, keepLeft)))
                if (!insertedPlaced && inserted.isNotEmpty()) {
                    out.add(typingRun(inserted, typingStyle, baseFont))
                    insertedPlaced = true
                }
                val keepRightStart = (oldMidEnd - pos).coerceIn(0, run.text.length)
                if (keepRightStart < run.text.length) {
                    out.add(run.copy(text = run.text.substring(keepRightStart)))
                }
            }
            pos = runEnd
        }
        if (!insertedPlaced && inserted.isNotEmpty()) {
            out.add(typingRun(inserted, typingStyle, baseFont))
        }
        return mergeAdjacent(out)
    }

    private fun typingRun(text: String, style: ResolvedRunStyle, baseFont: String): TextRun {
        val fd = FontDescription.parse(baseFont)
        return TextRun(
            text = text,
            font = style.font.takeIf { it != fd.family },
            size = style.size,
            bold = style.bold,
            italic = style.italic,
            underline = style.underline,
            strikethrough = style.strikethrough,
            color = style.color,
            highlightColor = style.highlightColor,
        )
    }

    private fun mergeAdjacent(runs: List<TextRun>): List<TextRun> {
        val out = mutableListOf<TextRun>()
        for (run in runs) {
            if (run.text.isEmpty()) continue
            val prev = out.lastOrNull()
            if (prev != null && prev.copy(text = "") == run.copy(text = "")) {
                out[out.lastIndex] = prev.copy(text = prev.text + run.text)
            } else {
                out.add(run)
            }
        }
        return out
    }

    /**
     * Build a Compose [AnnotatedString] for [plainText] and [runs], compositing [selectionOverlay]
     * over any run highlight on `[selStart, selEnd)` so selection remains legible.
     */
    fun toAnnotatedString(
        plainText: String,
        runs: List<TextRun>,
        baseFont: String,
        baseSizePt: Double,
        baseColorArgb: Int,
        scale: Float,
        density: Density,
        selStart: Int = 0,
        selEnd: Int = 0,
        selectionOverlay: Color? = null,
    ): AnnotatedString = buildAnnotatedString {
        val fd = FontDescription.parse(baseFont)
        val effectiveRuns = if (runs.isEmpty() && plainText.isNotEmpty()) {
            listOf(TextRun(text = plainText, bold = fd.bold, italic = fd.italic))
        } else {
            runs
        }
        val sStart = min(selStart, selEnd).coerceIn(0, plainText.length)
        val sEnd = max(selStart, selEnd).coerceIn(0, plainText.length)
        val hasSelection = selectionOverlay != null && sStart < sEnd

        var pos = 0
        for (run in effectiveRuns) {
            val runEnd = pos + run.text.length
            val bold = run.bold ?: fd.bold
            val italic = run.italic ?: fd.italic
            val decoration = when {
                run.underline && run.strikethrough ->
                    TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                run.underline -> TextDecoration.Underline
                run.strikethrough -> TextDecoration.LineThrough
                else -> TextDecoration.None
            }
            val baseBg = run.highlightColor?.let { Color(it) } ?: Color.Transparent
            val styleBase = SpanStyle(
                color = Color(run.color ?: baseColorArgb),
                background = baseBg,
                fontFamily = fontFamilyOf(run.font ?: fd.family),
                fontSize = scaledSp(run.size ?: baseSizePt, scale, density),
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = decoration,
            )

            append(run.text)
            addStyle(styleBase, pos, runEnd)

            if (hasSelection && runEnd > sStart && pos < sEnd) {
                val overlapStart = max(pos, sStart)
                val overlapEnd = min(runEnd, sEnd)
                val compositedBg = if (run.highlightColor != null) {
                    selectionOverlay!!.compositeOver(Color(run.highlightColor!!))
                } else {
                    selectionOverlay!!
                }
                addStyle(SpanStyle(background = compositedBg), overlapStart, overlapEnd)
            }
            pos = runEnd
        }
    }

    /**
     * Rich [VisualTransformation] that styles runs, composites selection over highlight, and
     * prepends list prefixes without mutating [TextFieldValue.text] or resetting IME selection.
     */
    fun richVisualTransformation(
        runs: List<TextRun>,
        baseFont: String,
        baseSizePt: Double,
        baseColorArgb: Int,
        listKind: TextListKind,
        scale: Float,
        density: Density,
        selStart: Int = 0,
        selEnd: Int = 0,
        selectionOverlay: Color? = null,
    ): VisualTransformation = VisualTransformation { text ->
        val styled = toAnnotatedString(
            plainText = text.text,
            runs = runs,
            baseFont = baseFont,
            baseSizePt = baseSizePt,
            baseColorArgb = baseColorArgb,
            scale = scale,
            density = density,
            selStart = selStart,
            selEnd = selEnd,
            selectionOverlay = selectionOverlay,
        )
        if (listKind == TextListKind.NONE) {
            TransformedText(styled, OffsetMapping.Identity)
        } else {
            listVisualTransformation(listKind).filter(styled)
        }
    }

    /** Return the [TextRange] of the word at [offset] in [text] for double-tap word selection. */
    fun wordRangeAt(text: String, offset: Int): TextRange {
        if (text.isEmpty()) return TextRange.Zero
        val clamped = offset.coerceIn(0, text.length)
        fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
        var anchor = when {
            clamped < text.length && isWordChar(text[clamped]) -> clamped
            clamped > 0 && isWordChar(text[clamped - 1]) -> clamped - 1
            clamped < text.length && !text[clamped].isWhitespace() ->
                return TextRange(clamped, clamped + 1)
            else -> -1
        }
        if (anchor < 0) {
            // Double-tapped on whitespace or past trailing whitespace: snap to the nearest
            // non-whitespace token so selection is never collapsed on non-empty text.
            var left = (clamped - 1).coerceAtLeast(-1)
            var right = clamped.coerceAtMost(text.length)
            while (left >= 0 || right < text.length) {
                if (left >= 0 && !text[left].isWhitespace()) {
                    if (!isWordChar(text[left])) return TextRange(left, left + 1)
                    anchor = left
                    break
                }
                if (right < text.length && !text[right].isWhitespace()) {
                    if (!isWordChar(text[right])) return TextRange(right, right + 1)
                    anchor = right
                    break
                }
                left--
                right++
            }
            if (anchor < 0) return TextRange(0, text.length)
        }
        var start = anchor
        while (start > 0 && isWordChar(text[start - 1])) start--
        var end = anchor + 1
        while (end < text.length && isWordChar(text[end])) end++
        return TextRange(start, end)
    }

    /** Map an original [plainText] offset to the transformed [TextLayoutResult] offset. */
    fun originalToTransformedOffset(listKind: TextListKind, plainText: String, originalOffset: Int): Int {
        if (listKind == TextListKind.NONE) return originalOffset.coerceIn(0, plainText.length)
        val info = computeListTransform(listKind, plainText)
        return mapOriginalToTransformed(
            originalOffset.coerceIn(0, plainText.length),
            info.srcStarts,
            info.dstStarts,
            info.prefixLens,
        )
    }

    /** Map a transformed [TextLayoutResult] offset back to the original [plainText] offset. */
    fun transformedToOriginalOffset(listKind: TextListKind, plainText: String, transformedOffset: Int): Int {
        if (listKind == TextListKind.NONE) return transformedOffset.coerceIn(0, plainText.length)
        val info = computeListTransform(listKind, plainText)
        return mapTransformedToOriginal(transformedOffset, info.srcStarts, info.dstStarts, info.prefixLens, plainText.length)
    }

    private class ListTransform(
        val transformedText: String,
        val srcStarts: IntArray,
        val dstStarts: IntArray,
        val prefixLens: IntArray,
    )

    private fun computeListTransform(listKind: TextListKind, src: String): ListTransform {
        val lines = src.split('\n')
        val out = StringBuilder()
        val srcStarts = IntArray(lines.size)
        val dstStarts = IntArray(lines.size)
        val prefixLens = IntArray(lines.size)
        var sOff = 0
        for (i in lines.indices) {
            srcStarts[i] = sOff
            dstStarts[i] = out.length
            val prefix = if (listKind == TextListKind.BULLET) "• " else "${i + 1}. "
            prefixLens[i] = prefix.length
            out.append(prefix).append(lines[i])
            if (i < lines.lastIndex) out.append('\n')
            sOff += lines[i].length + 1
        }
        return ListTransform(out.toString(), srcStarts, dstStarts, prefixLens)
    }

    /** [VisualTransformation] that prefixes each paragraph with `• ` or `1. ` without mutating model text. */
    fun listVisualTransformation(listKind: TextListKind): VisualTransformation {
        if (listKind == TextListKind.NONE) return VisualTransformation.None
        return VisualTransformation { text ->
            val src = text.text
            val info = computeListTransform(listKind, src)

            // Preserve span styles shifted by prefix lengths
            val annotated = buildAnnotatedString {
                append(info.transformedText)
                for (span in text.spanStyles) {
                    val mappedStart = mapOriginalToTransformed(span.start, info.srcStarts, info.dstStarts, info.prefixLens)
                    val mappedEnd = mapOriginalToTransformed(span.end, info.srcStarts, info.dstStarts, info.prefixLens)
                    if (mappedStart < mappedEnd) {
                        addStyle(span.item, mappedStart, mappedEnd)
                    }
                }
            }

            val mapping = object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    mapOriginalToTransformed(offset, info.srcStarts, info.dstStarts, info.prefixLens)

                override fun transformedToOriginal(offset: Int): Int =
                    mapTransformedToOriginal(offset, info.srcStarts, info.dstStarts, info.prefixLens, src.length)
            }
            TransformedText(annotated, mapping)
        }
    }

    private fun mapOriginalToTransformed(
        offset: Int,
        srcStarts: IntArray,
        dstStarts: IntArray,
        prefixLens: IntArray,
    ): Int {
        for (i in srcStarts.indices.reversed()) {
            if (offset >= srcStarts[i]) {
                return dstStarts[i] + prefixLens[i] + (offset - srcStarts[i])
            }
        }
        return offset
    }

    private fun mapTransformedToOriginal(
        offset: Int,
        srcStarts: IntArray,
        dstStarts: IntArray,
        prefixLens: IntArray,
        srcLen: Int,
    ): Int {
        for (i in dstStarts.indices.reversed()) {
            if (offset >= dstStarts[i]) {
                val inLine = (offset - dstStarts[i] - prefixLens[i]).coerceAtLeast(0)
                return (srcStarts[i] + inLine).coerceAtMost(srcLen)
            }
        }
        return offset.coerceIn(0, srcLen)
    }
}
