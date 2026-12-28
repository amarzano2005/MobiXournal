package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.sheet.attachedLivingEditor
import com.mobixournal.desktop.sheet.livingTarget
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.shell.confirmPlacement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.MATH_SNIPPETS
import com.mobixournal.render.MathSnippet
import com.mobixournal.render.MathSnippetCategory
import com.mobixournal.render.fitMathBox
import com.mobixournal.render.insertMathSnippet
import com.mobixournal.render.mathDelimiterWarning
import kotlinx.coroutines.delay

/** Per-shell state for the expanded formula dialog and its custom ink picker (keeps `DesktopShell.kt` untouched). */
internal class MathDialogExpandState {
    var expanded by mutableStateOf(false)
    var customColorInitial by mutableStateOf(0xFF000000.toInt())
    var customColorCallback by mutableStateOf<((Int) -> Unit)?>(null)

    fun openCustomColor(initial: Int, onPicked: (Int) -> Unit) {
        customColorInitial = initial
        customColorCallback = onPicked
    }

    fun dismissCustomColor() {
        customColorCallback = null
    }
}

internal val LocalMathDialogExpand = compositionLocalOf { MathDialogExpandState() }

/** Small expand icon button rendered inside `LaneHeader` for formula Create/Edit modes. */
@Composable
internal fun MathExpandButton(onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    DesktopTooltipBox("Expand") {
        Box(
            Modifier
                .size(22.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered) DesktopTheme.hoverSlot else Color.Transparent)
                .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "Expand formula editor" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(13.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.EXPAND, if (hovered) DesktopTheme.ink else DesktopTheme.inkMuted)
            }
        }
    }
}

/** Create-mode formula inspector with paper preview, per-flavor drafts, snippets, and ink colour well. */
@Composable
internal fun MathQuestion(pending: PendingPlacement, onConfirm: () -> Unit) {
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var latexDraft by remember(pending) {
        mutableStateOf(if (!pending.typst) TextFieldValue(pending.mathSource, TextRange(pending.mathSource.length)) else null)
    }
    var typstDraft by remember(pending) {
        mutableStateOf(if (pending.typst) TextFieldValue(pending.mathSource, TextRange(pending.mathSource.length)) else null)
    }
    val flavor = pending.mathFlavor
    val current = (if (flavor == MathFlavor.LATEX) latexDraft else typstDraft)
        ?: TextFieldValue(pending.mathSource, TextRange(pending.mathSource.length))

    fun applyDraft(next: TextFieldValue) {
        if (flavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        pending.mathSource = next.text
    }

    fun switchFlavor(target: MathFlavor) {
        if (target == flavor) return
        val existing = if (target == MathFlavor.LATEX) latexDraft else typstDraft
        val next = existing ?: TextFieldValue(current.text, TextRange(current.text.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        pending.typst = (target == MathFlavor.TYPST)
        pending.mathSource = next.text
    }

    val warning = mathDelimiterWarning(current.text, flavor)
    SectionCard(first = true) {
        MathPreview(source = current.text, flavour = flavor, inkArgb = pending.mathColor)
    }
    SectionCard(
        title = "Source",
        trailing = { MathFlavorSegment(flavor, ::switchFlavor) },
    ) {
        MathSourceField(
            value = current,
            flavor = flavor,
            hasError = warning != null,
            height = MATH_SOURCE_HEIGHT,
            onValueChange = ::applyDraft,
            onSubmit = { if (pending.ready) onConfirm() },
        )
        if (warning != null) {
            Text(warning, color = DesktopTheme.danger, style = DesktopTheme.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MathSnippetPanel(
            category = category,
            columns = 4,
            onSelectCategory = { category = it },
            onInsert = { snip -> applyDraft(applySnippetToField(current, snip, flavor)) },
        )
    }
    val expandState = LocalMathDialogExpand.current
    SectionCard("Appearance") {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ink", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            InspectorCompactColorTrigger(
                current = pending.mathColor,
                onCustom = {
                    expandState.openCustomColor(pending.mathColor) { picked -> pending.setMathColour(picked) }
                },
                onPick = { colour -> pending.setMathColour(colour) },
            )
        }
    }
}

/** Live Edit-mode formula inspector: zero footer, per-flavor drafts, debounced live commit, and Fit box. */
@Composable
internal fun MathBody(block: MathBlockElement, commit: (Element) -> Unit) {
    val blockKey = remember(block.id, block.left, block.top) { block.id ?: "${block.left}:${block.top}" }
    var flavor by remember(blockKey) { mutableStateOf(block.flavor) }
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var latexDraft by remember(blockKey) {
        mutableStateOf(if (block.flavor == MathFlavor.LATEX) TextFieldValue(block.source, TextRange(block.source.length)) else null)
    }
    var typstDraft by remember(blockKey) {
        mutableStateOf(if (block.flavor == MathFlavor.TYPST) TextFieldValue(block.source, TextRange(block.source.length)) else null)
    }
    val current = (if (flavor == MathFlavor.LATEX) latexDraft else typstDraft)
        ?: TextFieldValue(block.source, TextRange(block.source.length))

    fun applyDraft(next: TextFieldValue) {
        if (flavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
    }

    fun commitNow(targetSource: String = current.text, targetFlavor: MathFlavor = flavor) {
        if (targetSource.isBlank()) return
        if (targetSource != block.source || targetFlavor != block.flavor) {
            commit(block.copy(source = targetSource, flavor = targetFlavor))
        }
    }

    fun switchFlavor(target: MathFlavor) {
        if (target == flavor) return
        val existing = if (target == MathFlavor.LATEX) latexDraft else typstDraft
        val next = existing ?: TextFieldValue(current.text, TextRange(current.text.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        flavor = target
        commitNow(next.text, target)
    }

    LaunchedEffect(current.text, flavor) {
        if (current.text.isBlank()) return@LaunchedEffect
        if (current.text == block.source && flavor == block.flavor) return@LaunchedEffect
        delay(LIVE_COMMIT_DEBOUNCE_MS)
        commitNow()
    }

    val warning = mathDelimiterWarning(current.text, flavor)
    SectionCard(first = true) {
        MathPreview(source = current.text, flavour = flavor, inkArgb = block.color)
    }
    SectionCard(
        title = "Source",
        trailing = { MathFlavorSegment(flavor, ::switchFlavor) },
    ) {
        MathSourceField(
            value = current,
            flavor = flavor,
            hasError = warning != null,
            height = MATH_SOURCE_HEIGHT,
            onValueChange = ::applyDraft,
            onBlur = { commitNow() },
            onSubmit = { commitNow() },
        )
        if (warning != null) {
            Text(warning, color = DesktopTheme.danger, style = DesktopTheme.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MathSnippetPanel(
            category = category,
            columns = 4,
            onSelectCategory = { category = it },
            onInsert = { snip ->
                val next = applySnippetToField(current, snip, flavor)
                applyDraft(next)
                commitNow(next.text, flavor)
            },
        )
    }
    MathAppearanceRow(
        color = block.color,
        onPickColor = { colour -> commit(block.copy(color = colour)) },
        onFitBox = {
            val fitted = fitMathBox(Bounds(block.left, block.top, block.right, block.bottom), current.text, flavor)
            commit(
                block.copy(
                    left = fitted.left,
                    top = fitted.top,
                    right = fitted.right,
                    bottom = fitted.bottom,
                    source = current.text.ifBlank { block.source },
                    flavor = flavor,
                ),
            )
        },
    )
}

@Composable
private fun MathAppearanceRow(
    color: Int,
    onPickColor: (Int) -> Unit,
    onFitBox: () -> Unit,
) {
    val expandState = LocalMathDialogExpand.current
    SectionCard("Appearance") {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ink", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            InspectorCompactColorTrigger(
                current = color,
                onCustom = { expandState.openCustomColor(color, onPickColor) },
                onPick = onPickColor,
            )
            Spacer(Modifier.weight(1f))
            InspectorTonalButton("Fit box", onClick = onFitBox)
        }
    }
}

@Composable
internal fun MathFlavorSegment(selected: MathFlavor, onSelect: (MathFlavor) -> Unit) {
    Box(Modifier.width(108.dp)) {
        InspectorTonalSegment(
            options = listOf(MathFlavor.LATEX, MathFlavor.TYPST),
            selected = selected,
            optionLabel = { if (it == MathFlavor.TYPST) "Typst" else "LaTeX" },
            compact = true,
            onSelect = onSelect,
        )
    }
}

@Composable
internal fun MathSourceField(
    value: TextFieldValue,
    flavor: MathFlavor,
    hasError: Boolean,
    height: Dp,
    onValueChange: (TextFieldValue) -> Unit,
    onBlur: () -> Unit = {},
    onSubmit: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }
    val borderColor = when {
        hasError -> DesktopTheme.danger
        focused -> DesktopTheme.accent
        hovered -> DesktopTheme.inspectorWellHoverBorder
        else -> Color.Transparent
    }
    val placeholder = if (flavor == MathFlavor.TYPST) "frac(a, b)" else "\\frac{a}{b}"
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .border(1.dp, borderColor, DesktopTheme.controlShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (value.text.isEmpty()) {
            Text(
                text = placeholder,
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.field.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = false,
            interactionSource = interactions,
            textStyle = DesktopTheme.field.copy(color = DesktopTheme.ink, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(DesktopTheme.accent),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focus ->
                    val had = focused
                    focused = focus.isFocused
                    WindowKeys.focusField(owner, focus.isFocused)
                    if (had && !focus.isFocused) onBlur()
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.Enter) {
                        onSubmit()
                        true
                    } else false
                },
        )
    }
}

@Composable
internal fun MathSnippetPanel(
    category: MathSnippetCategory,
    columns: Int,
    onSelectCategory: (MathSnippetCategory) -> Unit,
    onInsert: (MathSnippet) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (cat in MathSnippetCategory.entries) {
                val active = cat == category
                Box(
                    Modifier
                        .weight(1f)
                        .height(24.dp)
                        .clip(DesktopTheme.controlShape)
                        .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
                        .border(1.dp, if (active) DesktopTheme.accent else Color.Transparent, DesktopTheme.controlShape)
                        .clickable(role = Role.Button) { onSelectCategory(cat) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cat.tab,
                        color = if (active) DesktopTheme.accent else DesktopTheme.inkMuted,
                        style = DesktopTheme.label,
                        maxLines = 1,
                    )
                }
            }
        }
        val items = MATH_SNIPPETS[category].orEmpty()
        for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (snip in row) {
                    SnippetKey(snip = snip, modifier = Modifier.weight(1f), onClick = { onInsert(snip) })
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SnippetKey(
    snip: MathSnippet,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box(
        modifier
            .height(26.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (hovered) DesktopTheme.hoverSlot else DesktopTheme.control)
            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = snip.label,
            color = DesktopTheme.ink,
            style = DesktopTheme.label.copy(fontFamily = FontFamily.Serif),
            maxLines = 1,
        )
    }
}

/** Root-mounted expanded formula dialog (`DialogWidth.Studio`) for complex multi-line equations. */
@Composable
internal fun MathExpandedDialogHost(state: DesktopShellState) {
    val expandState = LocalMathDialogExpand.current
    val pending = state.pendingPlacement?.takeIf { it.slot == LivingSlot.MATH }
    val tab = state.tabs.active
    val editing = tab?.let { attachedLivingEditor(it, state.editingLiving) }
    val liveBlock = if (tab != null && editing != null) {
        livingTarget(tab, editing)?.takeIf { it.family == LivingFamily.MATH }?.element as? MathBlockElement
    } else null
    if (pending == null && liveBlock == null) {
        if (expandState.expanded) expandState.expanded = false
        if (expandState.customColorCallback != null) expandState.dismissCustomColor()
        return
    }

    CompositionLocalProvider(LocalInspectorPalette provides state.penPalette) {
        if (expandState.expanded) {
            when {
                pending != null -> ExpandedPendingMathDialog(
                    pending = pending,
                    onDismiss = { expandState.expanded = false },
                    onPlace = {
                        expandState.expanded = false
                        state.confirmPlacement()
                    },
                )
                liveBlock != null -> ExpandedLiveMathDialog(
                    block = liveBlock,
                    onDismiss = { expandState.expanded = false },
                    onSave = { updated ->
                        state.commitLiving(updated)
                        expandState.expanded = false
                    },
                )
            }
        }
        val onPicked = expandState.customColorCallback
        if (onPicked != null) {
            MathCustomColorOverlay(
                initial = expandState.customColorInitial,
                palette = state.penPalette,
                onDismiss = { expandState.dismissCustomColor() },
                onConfirm = { picked, saveToPalette ->
                    if (saveToPalette) state.inkState.addPaletteColour(picked, isHighlighter = false)
                    onPicked(picked)
                    expandState.dismissCustomColor()
                },
            )
        }
    }
}

@Composable
private fun MathCustomColorOverlay(
    initial: Int,
    palette: List<Int>,
    onDismiss: () -> Unit,
    onConfirm: (Int, Boolean) -> Unit,
) {
    var saveToPalette by remember { mutableStateOf(true) }
    Box(
        Modifier
            .fillMaxSize()
            .background(DesktopTheme.scrim)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        ColourPickerPanel(
            title = "Pick colour",
            initial = initial,
            palette = palette,
            showSaveToPalette = true,
            initialSaveToPalette = saveToPalette,
            onSaveToPaletteChange = { saveToPalette = it },
            onSet = { picked -> onConfirm(picked, saveToPalette) },
            onSetWithSave = { picked, save -> onConfirm(picked, save) },
            onCancel = onDismiss,
        )
    }
}

@Composable
private fun ExpandedPendingMathDialog(
    pending: PendingPlacement,
    onDismiss: () -> Unit,
    onPlace: () -> Unit,
) {
    var flavor by remember(pending) { mutableStateOf(pending.mathFlavor) }
    var color by remember(pending) { mutableStateOf(pending.mathColor) }
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var value by remember(pending) { mutableStateOf(TextFieldValue(pending.mathSource, TextRange(pending.mathSource.length))) }
    val warning = mathDelimiterWarning(value.text, flavor)
    val canSave = value.text.isNotBlank()
    ExpandedMathFrame(
        confirmLabel = "Place",
        canConfirm = canSave,
        flavor = flavor,
        color = color,
        category = category,
        value = value,
        warning = warning,
        onFlavorChange = { flavor = it },
        onColorChange = { color = it },
        onCategoryChange = { category = it },
        onValueChange = { value = it },
        onFitBox = null,
        onDismiss = onDismiss,
        onConfirm = {
            if (!canSave) return@ExpandedMathFrame
            pending.typst = (flavor == MathFlavor.TYPST)
            pending.mathSource = value.text
            pending.setMathColour(color)
            onPlace()
        },
    )
}

@Composable
private fun ExpandedLiveMathDialog(
    block: MathBlockElement,
    onDismiss: () -> Unit,
    onSave: (MathBlockElement) -> Unit,
) {
    var flavor by remember(block) { mutableStateOf(block.flavor) }
    var color by remember(block) { mutableStateOf(block.color) }
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var value by remember(block) { mutableStateOf(TextFieldValue(block.source, TextRange(block.source.length))) }
    var bounds by remember(block) { mutableStateOf(Bounds(block.left, block.top, block.right, block.bottom)) }
    val warning = mathDelimiterWarning(value.text, flavor)
    val canSave = value.text.isNotBlank()
    ExpandedMathFrame(
        confirmLabel = "Save",
        canConfirm = canSave,
        flavor = flavor,
        color = color,
        category = category,
        value = value,
        warning = warning,
        onFlavorChange = { flavor = it },
        onColorChange = { color = it },
        onCategoryChange = { category = it },
        onValueChange = { value = it },
        onFitBox = { bounds = fitMathBox(bounds, value.text, flavor) },
        onDismiss = onDismiss,
        onConfirm = {
            if (!canSave) return@ExpandedMathFrame
            onSave(
                block.copy(
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom,
                    source = value.text,
                    flavor = flavor,
                    color = color,
                ),
            )
        },
    )
}

@Composable
private fun ExpandedMathFrame(
    confirmLabel: String,
    canConfirm: Boolean,
    flavor: MathFlavor,
    color: Int,
    category: MathSnippetCategory,
    value: TextFieldValue,
    warning: String?,
    onFlavorChange: (MathFlavor) -> Unit,
    onColorChange: (Int) -> Unit,
    onCategoryChange: (MathSnippetCategory) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onFitBox: (() -> Unit)?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    DesktopDialogFrame(
        title = "Formula",
        width = DialogWidth.Studio,
        onDismiss = onDismiss,
        footer = {
            DesktopButton("Cancel", variant = DesktopButtonVariant.Secondary, onClick = onDismiss)
            DesktopTooltipBox(confirmLabel, shortcut = "Ctrl+Enter") {
                DesktopButton(confirmLabel, variant = DesktopButtonVariant.Primary, enabled = canConfirm, onClick = onConfirm)
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MathFlavorSegment(flavor, onFlavorChange)
                MathSourceField(
                    value = value,
                    flavor = flavor,
                    hasError = warning != null,
                    height = 112.dp,
                    onValueChange = onValueChange,
                    onSubmit = onConfirm,
                )
                if (warning != null) {
                    Text(warning, color = DesktopTheme.danger, style = DesktopTheme.label, maxLines = 1)
                }
                MathSnippetPanel(
                    category = category,
                    columns = 6,
                    onSelectCategory = onCategoryChange,
                    onInsert = { snip -> onValueChange(applySnippetToField(value, snip, flavor)) },
                )
            }
            val expandState = LocalMathDialogExpand.current
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MathPreview(source = value.text, flavour = flavor, inkArgb = color, height = 180.dp)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Ink", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    InspectorCompactColorTrigger(
                        current = color,
                        onCustom = { expandState.openCustomColor(color, onColorChange) },
                        onPick = onColorChange,
                    )
                    Spacer(Modifier.weight(1f))
                    if (onFitBox != null) InspectorTonalButton("Fit box", onClick = onFitBox)
                }
            }
        }
    }
}

private fun applySnippetToField(current: TextFieldValue, snippet: MathSnippet, flavor: MathFlavor): TextFieldValue {
    val result = insertMathSnippet(current.text, current.selection.min, current.selection.max, snippet, flavor)
    return TextFieldValue(text = result.text, selection = TextRange(result.cursorStart, result.cursorEnd))
}

private val MATH_SOURCE_HEIGHT = 76.dp
private const val LIVE_COMMIT_DEBOUNCE_MS = 120L
