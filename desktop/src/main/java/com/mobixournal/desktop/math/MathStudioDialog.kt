package com.mobixournal.desktop.math

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.sheet.attachedLivingEditor
import com.mobixournal.desktop.sheet.livingTarget
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.confirmPlacement
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopTooltipBox
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.LocalInspectorPalette
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.MathDiagnostics
import com.mobixournal.render.MathSnippetCategory
import com.mobixournal.render.convertMathSource
import com.mobixournal.render.fitMathBox
import kotlin.math.roundToInt

/** Root-mounted expanded formula studio (`DialogWidth.Studio`), synced with the lane's live drafts. */
@Composable
internal fun MathExpandedDialogHost(state: DesktopShellState) {
    val expandState = LocalMathDialogExpand.current
    val pending = state.pendingPlacement?.takeIf { it.slot == LivingSlot.MATH }
    val tab = state.tabs.active
    val editing = tab?.let { attachedLivingEditor(it, state.editingLiving) }
    val liveData = if (tab != null && editing != null) {
        livingTarget(tab, editing)?.takeIf { it.family == LivingFamily.MATH }?.element?.asMathEditData()
    } else null
    if (pending == null && liveData == null) {
        if (expandState.expanded) expandState.expanded = false
        return
    }
    CompositionLocalProvider(LocalInspectorPalette provides state.penPalette) {
        if (expandState.expanded) {
            when {
                pending != null -> ExpandedMathDialog(
                    confirmLabel = "Place",
                    isEditMode = false,
                    initialFlavor = pending.mathFlavor,
                    initialSource = pending.mathSource,
                    initialColor = pending.mathColor,
                    initialBg = pending.mathBackgroundColor,
                    initialAlign = pending.mathAlign,
                    initialFontSize = pending.mathFontSizePt,
                    initialBounds = pending.mathBounds,
                    seededLatex = null,
                    seededTypst = null,
                    onDismiss = { expandState.expanded = false },
                    onSave = { s, fl, c, bg, al, fs, b, _, _ ->
                        pending.typst = (fl == MathFlavor.TYPST)
                        pending.mathSource = s
                        pending.setMathColour(c)
                        pending.mathBackgroundColor = bg
                        pending.mathAlign = al
                        pending.mathFontSizePt = fs
                        pending.mathBounds = b
                        expandState.expanded = false
                        state.confirmPlacement()
                    },
                )
                liveData != null -> ExpandedMathDialog(
                    confirmLabel = "Save",
                    isEditMode = true,
                    initialFlavor = expandState.liveFlavor ?: liveData.flavor,
                    initialSource = liveData.source,
                    initialColor = liveData.color,
                    initialBg = liveData.backgroundColor,
                    initialAlign = liveData.align,
                    initialFontSize = liveData.fontSizePt,
                    initialBounds = liveData.bounds,
                    seededLatex = expandState.liveLatexDraft,
                    seededTypst = expandState.liveTypstDraft,
                    onDismiss = { expandState.expanded = false },
                    onSave = { s, fl, c, bg, al, fs, b, lx, ty ->
                        expandState.liveFlavor = fl
                        expandState.liveLatexDraft = lx
                        expandState.liveTypstDraft = ty
                        expandState.liveSyncCounter++
                        state.commitLiving(liveData.apply(s, fl, c, al, fs, bg, b))
                        expandState.expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ExpandedMathDialog(
    confirmLabel: String,
    isEditMode: Boolean,
    initialFlavor: MathFlavor,
    initialSource: String,
    initialColor: Int,
    initialBg: Int?,
    initialAlign: MathAlign,
    initialFontSize: Double?,
    initialBounds: Bounds,
    seededLatex: TextFieldValue?,
    seededTypst: TextFieldValue?,
    onDismiss: () -> Unit,
    onSave: (String, MathFlavor, Int, Int?, MathAlign, Double?, Bounds, TextFieldValue?, TextFieldValue?) -> Unit,
) {
    var flavor by remember { mutableStateOf(initialFlavor) }
    var color by remember { mutableStateOf(initialColor) }
    var bg by remember { mutableStateOf(initialBg) }
    var align by remember { mutableStateOf(initialAlign) }
    var fontSize by remember { mutableStateOf(initialFontSize) }
    var bounds by remember { mutableStateOf(initialBounds) }
    var fitHint by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var latexDraft by remember { mutableStateOf(seededLatex ?: if (initialFlavor == MathFlavor.LATEX) TextFieldValue(initialSource, TextRange(initialSource.length)) else null) }
    var typstDraft by remember { mutableStateOf(seededTypst ?: if (initialFlavor == MathFlavor.TYPST) TextFieldValue(initialSource, TextRange(initialSource.length)) else null) }
    val current = (if (flavor == MathFlavor.LATEX) latexDraft else typstDraft) ?: TextFieldValue(initialSource, TextRange(initialSource.length))
    val diagnostics = remember(current.text, flavor) { MathDiagnostics.analyze(current.text, flavor) }
    val canSave = current.text.isNotBlank()

    fun applyDraft(next: TextFieldValue) {
        if (flavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
    }
    fun switchFlavor(target: MathFlavor) {
        if (target == flavor) return
        val existing = if (target == MathFlavor.LATEX) latexDraft else typstDraft
        val next = existing ?: TextFieldValue(current.text, TextRange(current.text.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        flavor = target
    }
    fun convertFlavor() {
        val target = if (flavor == MathFlavor.LATEX) MathFlavor.TYPST else MathFlavor.LATEX
        val converted = convertMathSource(current.text, flavor, target)
        val next = TextFieldValue(converted, TextRange(converted.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        flavor = target
    }

    DesktopDialogFrame(
        title = "Formula Studio",
        width = DialogWidth.Studio,
        onDismiss = onDismiss,
        footer = {
            DesktopButton("Cancel", variant = DesktopButtonVariant.Secondary, onClick = onDismiss)
            DesktopTooltipBox(confirmLabel, shortcut = "Ctrl+Enter") {
                DesktopButton(
                    confirmLabel, variant = DesktopButtonVariant.Primary, enabled = canSave,
                    onClick = { onSave(current.text, flavor, color, bg, align, fontSize, bounds, latexDraft, typstDraft) },
                )
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    MathFlavorSegment(flavor, ::switchFlavor)
                    MathSourceInlineIconActions(flavor = flavor, source = current.text, onConvert = ::convertFlavor)
                }
                MathSourceEditor(
                    value = current, flavor = flavor, diagnostics = diagnostics, height = 132.dp,
                    onValueChange = ::applyDraft,
                    onSubmit = { if (canSave) onSave(current.text, flavor, color, bg, align, fontSize, bounds, latexDraft, typstDraft) },
                )
                MathSnippetPanel(
                    category = category, flavor = flavor, columns = 6,
                    onSelectCategory = { category = it },
                    onInsert = { snip -> applyDraft(applySnippetToField(current, snip, flavor)) },
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MathPreview(source = current.text, flavour = flavor, inkArgb = color, align = align, fontSizePt = fontSize, backgroundColorArgb = bg, height = 180.dp)
                MathAppearanceSection(
                    color = color, backgroundColor = bg, align = align, fontSizePt = fontSize,
                    bounds = bounds, fitHint = fitHint, showFitBox = isEditMode,
                    onPickColor = { color = it }, onPickBackground = { bg = it }, onPickAlign = { align = it },
                    onPickFontSize = { fontSize = it },
                    onFitBox = {
                        bounds = fitMathBox(bounds, current.text, flavor)
                        fitHint = "${bounds.width.roundToInt()} × ${bounds.height.roundToInt()} pt"
                    },
                )
            }
        }
    }
}
