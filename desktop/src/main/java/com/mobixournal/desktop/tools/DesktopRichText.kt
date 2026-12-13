package com.mobixournal.desktop.tools

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextRun
import kotlin.math.max
import kotlin.math.min

/**
 * Pure run-level rich-text operations and Compose [AnnotatedString] builder for [TextBoxDraft]
 * and [PageView]. Keeps formatting spans synchronized across typing, deletion, and selection edits.
 */
internal object DesktopRichText {

    /**
     * Build an [AnnotatedString] from [runs] (or plain [fallbackText]), scaling font sizes with
     * [scaleForToSp] (either `zoom` when using `.sp` in [TextBoxHost], or `zoom * density` when
     * using `.toSp()` in [PageView]).
     */
    fun toAnnotatedString(
        runs: List<TextRun>?,
        fallbackText: String,
        defaultFont: String,
        defaultSize: Double,
        defaultColor: Int,
        scaleForToSp: Float,
        useToSp: Boolean = false,
        density: Float = 1f,
    ): AnnotatedString {
        if (runs == null) return AnnotatedString(fallbackText)
        val baseDesc = FontDescription.parse(defaultFont)
        return buildAnnotatedString {
            for (run in runs) {
                val start = length
                append(run.text)
                val end = length
                if (end > start) {
                    val runFont = run.font ?: defaultFont
                    val desc = FontDescription.parse(runFont)
                    val isBold = run.bold || (run.font == null && baseDesc.bold) || desc.bold
                    val isItalic = run.italic || (run.font == null && baseDesc.italic) || desc.italic
                    val pxSize = ((run.size ?: defaultSize) * scaleForToSp).toFloat()
                    val fontSize = if (useToSp) (pxSize / density).sp else pxSize.sp
                    val decoration = when {
                        run.underline && run.strikethrough ->
                            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                        run.underline -> TextDecoration.Underline
                        run.strikethrough -> TextDecoration.LineThrough
                        else -> TextDecoration.None
                    }
                    addStyle(
                        SpanStyle(
                            color = Color(run.color ?: defaultColor),
                            background = run.highlightColor?.let { Color(it) } ?: Color.Unspecified,
                            fontSize = fontSize,
                            fontFamily = textFontFamily(desc.family),
                            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                            textDecoration = decoration,
                        ),
                        start,
                        end,
                    )
                }
            }
        }
    }

    /** Apply [transform] to the character slice `[range.min, range.max)`, splitting and merging runs. */
    fun applyStyle(
        runs: List<TextRun>?,
        fallbackText: String,
        range: TextRange,
        transform: (TextRun) -> TextRun,
    ): List<TextRun> {
        val source = runs ?: listOf(TextRun(text = fallbackText))
        if (source.isEmpty()) return source
        val selStart = min(range.start, range.end).coerceIn(0, fallbackText.length)
        val selEnd = max(range.start, range.end).coerceIn(0, fallbackText.length)
        if (selStart == selEnd) return mergeAdjacent(source.map(transform))

        val out = mutableListOf<TextRun>()
        var offset = 0
        for (run in source) {
            val runStart = offset
            val runEnd = offset + run.text.length
            offset = runEnd
            if (runEnd <= selStart || runStart >= selEnd) {
                out += run
                continue
            }
            val cutA = max(0, selStart - runStart)
            val cutB = min(run.text.length, selEnd - runStart)
            if (cutA > 0) {
                out += run.copy(text = run.text.substring(0, cutA))
            }
            if (cutB > cutA) {
                out += transform(run.copy(text = run.text.substring(cutA, cutB)))
            }
            if (cutB < run.text.length) {
                out += run.copy(text = run.text.substring(cutB))
            }
        }
        return mergeAdjacent(out)
    }

    /**
     * Update [runs] when [oldText] changes to [newText] via typing, backspace, or paste, preserving
     * surrounding formatting and applying [typingStyle] to newly inserted characters.
     */
    fun syncRunsWithTextChange(
        runs: List<TextRun>,
        oldText: String,
        newText: String,
        typingStyle: TextRun? = null,
    ): List<TextRun> {
        if (oldText == newText) return runs
        if (newText.isEmpty()) return listOf((typingStyle ?: TextRun(text = "")).copy(text = ""))
        if (runs.isEmpty()) return listOf((typingStyle ?: TextRun(text = "")).copy(text = newText))

        var prefix = 0
        val minLen = min(oldText.length, newText.length)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++

        var oldSuffix = oldText.length
        var newSuffix = newText.length
        while (oldSuffix > prefix && newSuffix > prefix && oldText[oldSuffix - 1] == newText[newSuffix - 1]) {
            oldSuffix--
            newSuffix--
        }

        val inserted = newText.substring(prefix, newSuffix)
        val out = mutableListOf<TextRun>()
        var offset = 0
        var insertedDone = false

        for (run in runs) {
            val rStart = offset
            val rEnd = offset + run.text.length
            offset = rEnd

            if (rEnd <= prefix) {
                out += run
                if (!insertedDone && rEnd == prefix && inserted.isNotEmpty() && prefix == oldText.length) {
                    out += (typingStyle ?: run).copy(text = inserted)
                    insertedDone = true
                }
                continue
            }
            if (rStart >= oldSuffix) {
                if (!insertedDone && inserted.isNotEmpty()) {
                    val prev = typingStyle ?: out.lastOrNull() ?: run
                    out += prev.copy(text = inserted)
                    insertedDone = true
                }
                out += run
                continue
            }

            val keepLeft = if (prefix > rStart) run.text.substring(0, prefix - rStart) else ""
            val keepRight = if (oldSuffix < rEnd) run.text.substring(oldSuffix - rStart) else ""
            if (keepLeft.isNotEmpty()) out += run.copy(text = keepLeft)
            if (!insertedDone && inserted.isNotEmpty()) {
                out += (typingStyle ?: run).copy(text = inserted)
                insertedDone = true
            }
            if (keepRight.isNotEmpty()) out += run.copy(text = keepRight)
        }
        if (!insertedDone && inserted.isNotEmpty()) {
            val styleTemplate = typingStyle ?: out.lastOrNull() ?: runs.lastOrNull() ?: TextRun(text = "")
            out += styleTemplate.copy(text = inserted)
        }
        return mergeAdjacent(out.ifEmpty { listOf((typingStyle ?: TextRun(text = "")).copy(text = newText)) })
    }

    /** Inspect the style at [selection] (or [TextBoxDraft.typingStyle] / box defaults). */
    fun activeRunStyle(draft: TextBoxDraft): TextRun {
        if (draft.typing.selection.collapsed && draft.typingStyle != null) {
            return draft.typingStyle
        }
        val runs = draft.runs
        val baseDesc = FontDescription.parse(draft.font)
        if (runs.isNullOrEmpty()) {
            return TextRun(
                text = "",
                bold = baseDesc.bold,
                italic = baseDesc.italic,
                color = draft.colour,
                font = baseDesc.family,
                size = draft.size,
            )
        }
        val pos = min(draft.typing.selection.start, draft.typing.selection.end).coerceIn(0, draft.text.length)
        var offset = 0
        for (run in runs) {
            val end = offset + run.text.length
            if (pos <= end) {
                return run.copy(
                    color = run.color ?: draft.colour,
                    font = run.font ?: baseDesc.family,
                    size = run.size ?: draft.size,
                )
            }
            offset = end
        }
        return runs.last()
    }

    private fun mergeAdjacent(runs: List<TextRun>): List<TextRun> {
        val out = mutableListOf<TextRun>()
        for (run in runs) {
            if (run.text.isEmpty() && runs.size > 1) continue
            val prev = out.lastOrNull()
            if (prev != null &&
                prev.bold == run.bold &&
                prev.italic == run.italic &&
                prev.underline == run.underline &&
                prev.strikethrough == run.strikethrough &&
                prev.color == run.color &&
                prev.highlightColor == run.highlightColor &&
                prev.font == run.font &&
                prev.size == run.size
            ) {
                out[out.lastIndex] = prev.copy(text = prev.text + run.text)
            } else {
                out += run
            }
        }
        return out
    }
}
