package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.LatexRenderer
import com.mobixournal.render.MATH_SNIPPETS
import com.mobixournal.render.MathSnippet
import com.mobixournal.render.MathSnippetCategory
import com.mobixournal.render.MathSourceParser
import com.mobixournal.render.insertMathSnippet
import com.mobixournal.render.insertMathTemplate
import com.mobixournal.render.mathDelimiterWarning
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.GlassFilterChip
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

/**
 * Compact dual-syntax (LaTeX + Typst) snippet palette using five fixed single-row tabs so every
 * category stays visible without horizontal scrolling on phones or tablets.
 */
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (cat in MathSnippetCategory.entries) {
                val active = cat == selectedCategory
                val bg = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                val ink = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                val tabBorder = if (active) {
                    androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .then(if (tabBorder != null) Modifier.border(tabBorder, RoundedCornerShape(8.dp)) else Modifier)
                        .clickable { onSelectCategory(cat) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cat.tab,
                        style = MaterialTheme.typography.labelMedium,
                        color = ink,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        val symbols = MATH_SNIPPETS[selectedCategory].orEmpty()
        val keyBg = if (dark) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        }
        for (row in symbols.chunked(SNIPPET_COLUMNS)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (sym in row) {
                    Surface(
                        onClick = { onInsertSnippet(sym) },
                        shape = RoundedCornerShape(8.dp),
                        color = keyBg,
                        border = border,
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(
                                text = sym.label,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Serif,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                            )
                        }
                    }
                }
                repeat(SNIPPET_COLUMNS - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        // Keep flavor referenced for semantic clarity across tooltip/accessibility wiring if needed.
        if (flavor == MathFlavor.TYPST && symbols.isEmpty()) Spacer(Modifier.height(0.dp))
    }
}

/**
 * Clean formula dialog for LaTeX and Typst: fixed paper preview above a monospace input,
 * per-flavor drafts, ink colour swatch picker, 1-line delimiter warning, and a single-row
 * dual-syntax snippet bar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LatexDialog(
    initial: String = "",
    initialFlavor: MathFlavor = MathFlavor.LATEX,
    initialColor: Int? = null,
    palette: List<Int> = PenPalette.COLORS,
    onAddPaletteColor: ((Int) -> Unit)? = null,
    title: String = "Formula",
    confirmLabel: String = "Place",
    onConfirm: (String) -> Unit,
    onConfirmWithFlavor: ((String, MathFlavor) -> Unit)? = null,
    onConfirmFull: ((String, MathFlavor, Int) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val defaultInk = initialColor ?: MaterialTheme.colorScheme.onSurface.toArgb()
    var flavor by remember { mutableStateOf(initialFlavor) }
    var colorArgb by remember { mutableIntStateOf(defaultInk) }
    var showColorRow by remember { mutableStateOf(false) }
    var showCustomPicker by remember { mutableStateOf(false) }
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
    val warning = mathDelimiterWarning(currentValue.text, flavor)
    FloatingDialog(
        onDismissRequest = onDismiss,
        title = { FormulaDialogHeader(title, flavor, colorArgb, ::switchFlavor) { showColorRow = !showColorRow } },
        text = {
            FormulaDialogBody(
                currentValue = currentValue, flavor = flavor, colorArgb = colorArgb, palette = palette,
                showColorRow = showColorRow, activeCategory = activeCategory, warning = warning,
                onSelectColor = { colorArgb = it; showColorRow = false },
                onOpenCustomColor = { showColorRow = false; showCustomPicker = true },
                onUpdateDraft = ::updateDraft, onSelectCategory = { activeCategory = it },
                onInsertSnippet = { updateDraft(insertMathSnippetInto(currentValue, it, flavor)) },
            )
        },
        confirmButton = {
            TextButton(
                enabled = currentValue.text.isNotBlank(),
                onClick = { dispatchFormulaConfirm(currentValue.text, flavor, colorArgb, onConfirm, onConfirmWithFlavor, onConfirmFull) },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (showCustomPicker) {
        FormulaCustomColorDialog(colorArgb, palette, onAddPaletteColor, { colorArgb = it; showCustomPicker = false }) { showCustomPicker = false }
    }
}

private fun initialDraft(initial: String, initialFlavor: MathFlavor, target: MathFlavor): TextFieldValue? =
    if (initialFlavor == target) TextFieldValue(initial, TextRange(initial.length)) else null

@Composable
private fun FormulaCustomColorDialog(
    initial: Int,
    palette: List<Int>,
    onAddPaletteColor: ((Int) -> Unit)?,
    onPicked: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    CustomColorPickerDialog(
        initial = initial,
        palette = palette,
        showSaveToPalette = onAddPaletteColor != null,
        onConfirm = onPicked,
        onConfirmWithSave = { picked, save ->
            if (save) onAddPaletteColor?.invoke(picked)
            onPicked(picked)
        },
        onDismiss = onDismiss,
    )
}

private fun dispatchFormulaConfirm(
    source: String,
    flavor: MathFlavor,
    colorArgb: Int,
    onConfirm: (String) -> Unit,
    onConfirmWithFlavor: ((String, MathFlavor) -> Unit)?,
    onConfirmFull: ((String, MathFlavor, Int) -> Unit)?,
) {
    when {
        onConfirmFull != null -> onConfirmFull(source, flavor, colorArgb)
        onConfirmWithFlavor != null -> onConfirmWithFlavor(source, flavor)
        else -> onConfirm(source)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormulaDialogBody(
    currentValue: TextFieldValue,
    flavor: MathFlavor,
    colorArgb: Int,
    palette: List<Int>,
    showColorRow: Boolean,
    activeCategory: MathSnippetCategory,
    warning: String?,
    onSelectColor: (Int) -> Unit,
    onOpenCustomColor: () -> Unit,
    onUpdateDraft: (TextFieldValue) -> Unit,
    onSelectCategory: (MathSnippetCategory) -> Unit,
    onInsertSnippet: (MathSnippet) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showColorRow) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (swatch in palette) {
                    ColorSwatchDot(
                        colorArgb = swatch,
                        selected = swatch == colorArgb,
                        onClick = { onSelectColor(swatch) },
                    )
                }
                AddCustomColorDot(onClick = onOpenCustomColor)
            }
        }
        FormulaPreviewBox(
            source = currentValue.text,
            flavor = flavor,
            colorArgb = colorArgb,
        )
        OutlinedTextField(
            value = currentValue,
            onValueChange = onUpdateDraft,
            placeholder = {
                Text(
                    text = if (flavor == MathFlavor.TYPST) "frac(a, b)" else "\\frac{a}{b}",
                    fontFamily = FontFamily.Monospace,
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            isError = warning != null,
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        if (warning != null) {
            Text(
                text = warning,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        LatexPalette(
            selectedCategory = activeCategory,
            flavor = flavor,
            onSelectCategory = onSelectCategory,
            onInsertSnippet = onInsertSnippet,
        )
    }
}

@Composable
private fun FormulaDialogHeader(
    title: String,
    flavor: MathFlavor,
    colorArgb: Int,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onToggleColor: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MathFlavor.entries.forEach { option ->
            val label = if (option == MathFlavor.TYPST) "Typst" else "LaTeX"
            GlassFilterChip(
                selected = flavor == option,
                onClick = { onSwitchFlavor(option) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
            )
        }
        ColorSwatchDot(
            colorArgb = colorArgb,
            selected = false,
            onClick = onToggleColor,
        )
    }
}

@Composable
private fun ColorSwatchDot(
    colorArgb: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val ring = if (selected) {
        androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        rememberGlassControlBorder()
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color(colorArgb),
        border = ring,
        modifier = Modifier.size(24.dp),
    ) {}
}

@Composable
private fun AddCustomColorDot(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Transparent,
        border = rememberGlassControlBorder(),
        modifier = Modifier.size(24.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text("+", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun FormulaPreviewBox(
    source: String,
    flavor: MathFlavor,
    colorArgb: Int,
) {
    val border = rememberGlassControlBorder()
    val paperBg = LightColors.surfaceContainerLowest
    val renderer = remember { LatexRenderer() }
    val node = remember(source, flavor) {
        MathSourceParser.parse(source, flavor)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(PREVIEW_HEIGHT_DP)
            .clip(RoundedCornerShape(12.dp))
            .background(paperBg)
            .border(border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (source.isBlank()) {
            Text(
                text = "x^2",
                fontFamily = FontFamily.Serif,
                color = LightColors.onSurfaceVariant.copy(alpha = 0.45f),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val native = drawContext.canvas.nativeCanvas
                val rect = android.graphics.RectF(0f, 0f, size.width, size.height)
                renderer.draw(native, node, rect, colorArgb, size.height)
            }
        }
    }
}

private const val SNIPPET_COLUMNS = 6
private val PREVIEW_HEIGHT_DP = 84.dp
