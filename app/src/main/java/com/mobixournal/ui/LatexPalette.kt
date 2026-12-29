package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.Bounds
import com.mobixournal.render.LatexRenderer
import com.mobixournal.render.MATH_SNIPPETS
import com.mobixournal.render.MathAuthoring
import com.mobixournal.render.MathDiagnostics
import com.mobixournal.render.MathSnippet
import com.mobixournal.render.MathSnippetCategory
import com.mobixournal.render.MathSourceParser
import com.mobixournal.render.applyMathQuickFix
import com.mobixournal.render.convertMathSource
import com.mobixournal.render.fitMathBox
import com.mobixournal.render.insertMathSnippet
import com.mobixournal.render.insertMathTemplate
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.LightColors
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberGlassControlBorder

/** Pure helper: inserts [snippet] into [current] at the active selection or cursor position. */
fun insertSnippetAtCursor(current: TextFieldValue, snippet: String): TextFieldValue {
    val result = insertMathTemplate(current.text, current.selection.min, current.selection.max, snippet)
    return TextFieldValue(text = result.text, selection = TextRange(result.cursorStart, result.cursorEnd))
}

/** Inserts a dual-syntax [MathSnippet], wrapping any active selection inside its `|` slot. */
fun insertMathSnippetInto(
    current: TextFieldValue,
    snippet: MathSnippet,
    flavor: MathFlavor,
): TextFieldValue {
    val result = insertMathSnippet(current.text, current.selection.min, current.selection.max, snippet, flavor)
    return TextFieldValue(text = result.text, selection = TextRange(result.cursorStart, result.cursorEnd))
}

/** Compact dual-syntax (LaTeX + Typst) snippet palette using five fixed single-row tabs. */
@Composable
fun LatexPalette(
    selectedCategory: MathSnippetCategory,
    flavor: MathFlavor,
    onSelectCategory: (MathSnippetCategory) -> Unit,
    onInsertSnippet: (MathSnippet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val border = rememberGlassControlBorder()
    val dark = chromeIsDark()
    val scheme = MaterialTheme.colorScheme
    val trackShape = RoundedCornerShape(8.dp)
    val tabShape = RoundedCornerShape(6.dp)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(trackShape)
                .background(scheme.surfaceVariant.copy(alpha = 0.28f))
                .border(border, trackShape)
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (cat in MathSnippetCategory.entries) {
                val active = cat == selectedCategory
                val bg = if (active) scheme.primaryContainer else Color.Transparent
                val ink = if (active) scheme.primary else scheme.onSurfaceVariant
                Box(
                    modifier = Modifier
                        .weight(1f).height(28.dp)
                        .clip(tabShape)
                        .background(bg)
                        .then(if (active) Modifier.border(1.dp, scheme.primary.copy(alpha = 0.45f), tabShape) else Modifier)
                        .clickable { onSelectCategory(cat) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(cat.tab, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
        val symbols = MATH_SNIPPETS[selectedCategory].orEmpty()
        val keyBg = if (dark) scheme.surfaceVariant.copy(alpha = 0.55f) else scheme.surfaceContainerLowest
        for (row in symbols.chunked(SNIPPET_COLUMNS)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (sym in row) {
                    Surface(
                        onClick = { onInsertSnippet(sym) },
                        shape = RoundedCornerShape(8.dp),
                        color = keyBg, border = border,
                        modifier = Modifier.weight(1f).height(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(sym.label, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Serif, maxLines = 1, overflow = TextOverflow.Clip)
                        }
                    }
                }
                repeat(SNIPPET_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (flavor == MathFlavor.TYPST && symbols.isEmpty()) Spacer(Modifier.height(0.dp))
    }
}

/**
 * Tier 3 Expanded Formula Studio dialog (used for both Create and `⤢ Expand`):
 * **pinned paper preview** kept outside `verticalScroll`, syntax highlighting, autocomplete strip,
 * diagnostic quick-fix pill, Convert/Copy, snippets, and full Appearance controls.
 */
@Composable
fun LatexDialog(
    initial: String = "",
    initialFlavor: MathFlavor = MathFlavor.LATEX,
    initialColor: Int? = null,
    initialAlign: MathAlign = MathAlign.CENTER,
    initialFontSizePt: Double? = null,
    initialBackgroundColor: Int? = null,
    initialBounds: Bounds? = null,
    title: String = "Formula",
    confirmLabel: String = "Place",
    onConfirm: (String) -> Unit,
    onConfirmWithFlavor: ((String, MathFlavor) -> Unit)? = null,
    onConfirmFull: ((String, MathFlavor, Int) -> Unit)? = null,
    onConfirmStudio: ((String, MathFlavor, Int, MathAlign, Double?, Int?) -> Unit)? = null,
    onBoundsChanged: ((Bounds) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val defaultInk = initialColor ?: MaterialTheme.colorScheme.onSurface.toArgb()
    var flavor by remember { mutableStateOf(initialFlavor) }
    var colorArgb by remember { mutableIntStateOf(defaultInk) }
    var align by remember { mutableStateOf(initialAlign) }
    var fontSizePt by remember { mutableStateOf(initialFontSizePt) }
    var bgColor by remember { mutableStateOf(initialBackgroundColor) }
    var bounds by remember { mutableStateOf(initialBounds ?: Bounds(0.0, 0.0, 140.0, 44.0)) }
    val showFitBox = initialBounds != null
    var activeCategory by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var latexDraft by remember { mutableStateOf(initialDraft(initial, initialFlavor, MathFlavor.LATEX)) }
    var typstDraft by remember { mutableStateOf(initialDraft(initial, initialFlavor, MathFlavor.TYPST)) }
    val currentValue = (if (flavor == MathFlavor.LATEX) latexDraft else typstDraft) ?: TextFieldValue("", TextRange.Zero)
    fun updateDraft(next: TextFieldValue) {
        if (flavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
    }
    fun switchFlavor(target: MathFlavor) {
        if (target == flavor) return
        val carry = TextFieldValue(currentValue.text, TextRange(currentValue.text.length))
        if (target == MathFlavor.LATEX && latexDraft == null) latexDraft = carry
        if (target == MathFlavor.TYPST && typstDraft == null) typstDraft = carry
        flavor = target
    }
    fun convertFlavor() {
        val target = if (flavor == MathFlavor.LATEX) MathFlavor.TYPST else MathFlavor.LATEX
        val converted = convertMathSource(currentValue.text, flavor, target)
        val next = TextFieldValue(converted, TextRange(converted.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        flavor = target
    }
    FloatingDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = STUDIO_DIALOG_MAX_WIDTH_DP).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { FormulaDialogHeader(title, flavor, currentValue.text, ::switchFlavor, ::convertFlavor) },
        text = {
            FormulaStudioBody(
                currentValue = currentValue, flavor = flavor, colorArgb = colorArgb,
                align = align, fontSizePt = fontSizePt, bgColor = bgColor,
                bounds = bounds, showFitBox = showFitBox,
                activeCategory = activeCategory,
                onUpdateDraft = ::updateDraft,
                onSelectCategory = { activeCategory = it },
                onPickColor = { colorArgb = it }, onPickBg = { bgColor = it },
                onPickAlign = { align = it }, onPickFontSize = { fontSizePt = it },
                onFitBox = {
                    val fitted = fitMathBox(bounds, currentValue.text, flavor)
                    bounds = fitted
                    onBoundsChanged?.invoke(fitted)
                },
            )
        },
        confirmButton = {
            Button(
                enabled = currentValue.text.isNotBlank(),
                shape = RoundedCornerShape(8.dp),
                onClick = {
                    if (onConfirmStudio != null) onConfirmStudio(currentValue.text, flavor, colorArgb, align, fontSizePt, bgColor)
                    else if (onConfirmFull != null) onConfirmFull(currentValue.text, flavor, colorArgb)
                    else if (onConfirmWithFlavor != null) onConfirmWithFlavor(currentValue.text, flavor)
                    else onConfirm(currentValue.text)
                },
            ) { Text(confirmLabel, maxLines = 1) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        },
    )
}

private fun initialDraft(initial: String, initialFlavor: MathFlavor, target: MathFlavor): TextFieldValue? =
    if (initialFlavor == target) TextFieldValue(initial, TextRange(initial.length)) else null

@Composable
private fun FormulaStudioBody(
    currentValue: TextFieldValue,
    flavor: MathFlavor,
    colorArgb: Int,
    align: MathAlign,
    fontSizePt: Double?,
    bgColor: Int?,
    bounds: Bounds,
    showFitBox: Boolean,
    activeCategory: MathSnippetCategory,
    onUpdateDraft: (TextFieldValue) -> Unit,
    onSelectCategory: (MathSnippetCategory) -> Unit,
    onPickColor: (Int) -> Unit,
    onPickBg: (Int?) -> Unit,
    onPickAlign: (MathAlign) -> Unit,
    onPickFontSize: (Double?) -> Unit,
    onFitBox: () -> Unit,
) {
    val diagnostics = remember(currentValue.text, flavor) { MathDiagnostics.analyze(currentValue.text, flavor) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Pinned outside verticalScroll so preview stays visible while editing or scrolling snippets.
        FormulaPreviewBox(currentValue.text, flavor, colorArgb, align, fontSizePt, bgColor)
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MathHighlightedSourceField(currentValue, flavor, diagnostics, useSystemIme = true, onValueChange = onUpdateDraft, onTapField = {})
            MathAutocompleteStrip(currentValue.text, currentValue.selection.end, flavor, { c ->
                val res = MathAuthoring.applyCompletion(currentValue.text, currentValue.selection.end, c, flavor)
                onUpdateDraft(TextFieldValue(res.text, TextRange(res.cursorStart, res.cursorEnd)))
            })
            diagnostics.firstOrNull()?.let { MathDiagnosticRow(it) { fix ->
                val (fixed, cursor) = applyMathQuickFix(currentValue.text, fix)
                onUpdateDraft(TextFieldValue(fixed, TextRange(cursor)))
            } }
            LatexPalette(activeCategory, flavor, onSelectCategory, { onUpdateDraft(insertMathSnippetInto(currentValue, it, flavor)) })
            MathAppearanceTab(
                color = colorArgb, backgroundColor = bgColor, align = align, fontSizePt = fontSizePt,
                source = currentValue.text, flavor = flavor, bounds = bounds, showFitBox = showFitBox,
                onPickColor = onPickColor, onPickBackground = onPickBg,
                onPickAlign = onPickAlign, onPickFontSize = onPickFontSize, onFitBox = onFitBox,
            )
        }
    }
}

@Composable
private fun FormulaDialogHeader(
    title: String,
    flavor: MathFlavor,
    source: String,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onConvert: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MathSourceHeaderRow(flavor = flavor, source = source, onSwitchFlavor = onSwitchFlavor, onConvert = onConvert)
    }
}

@Composable
private fun FormulaPreviewBox(
    source: String,
    flavor: MathFlavor,
    colorArgb: Int,
    align: MathAlign,
    fontSizePt: Double?,
    backgroundColor: Int?,
) {
    val border = rememberGlassControlBorder()
    val paperBg = LightColors.surfaceContainerLowest
    val renderer = remember { LatexRenderer() }
    val node = remember(source, flavor) { MathSourceParser.parse(source, flavor) }
    Box(
        modifier = Modifier
            .fillMaxWidth().height(PREVIEW_HEIGHT_DP)
            .clip(RoundedCornerShape(12.dp))
            .background(paperBg)
            .border(border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (source.isBlank()) {
            Text("x^2", fontFamily = FontFamily.Serif, color = LightColors.onSurfaceVariant.copy(alpha = 0.45f))
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val native = drawContext.canvas.nativeCanvas
                val rect = android.graphics.RectF(0f, 0f, size.width, size.height)
                renderer.draw(
                    canvas = native, node = node, bounds = rect, color = colorArgb,
                    maxFontSize = size.height, renderScale = density,
                    boxWidthPt = (size.width / density).toDouble(),
                    boxHeightPt = (size.height / density).toDouble(),
                    align = align, fontSizePt = fontSizePt, backgroundColor = backgroundColor,
                )
            }
        }
    }
}

private const val SNIPPET_COLUMNS = 6
private val PREVIEW_HEIGHT_DP = 88.dp
private val STUDIO_DIALOG_MAX_WIDTH_DP = 396.dp
