package com.mobixournal.desktop.math

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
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
import com.mobixournal.desktop.tools.InspectorColorWell
import com.mobixournal.desktop.tools.InspectorNumericWell
import com.mobixournal.desktop.tools.InspectorPair
import com.mobixournal.desktop.tools.InspectorTonalButton
import com.mobixournal.desktop.tools.InspectorTonalSegment
import com.mobixournal.desktop.tools.LocalInspectorPalette
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.desktop.tools.SectionCard
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.MATH_SNIPPETS
import com.mobixournal.render.MathBlockInk
import com.mobixournal.render.MathDiagnostics
import com.mobixournal.render.MathSnippet
import com.mobixournal.render.MathSnippetCategory
import com.mobixournal.render.MathSourceParser
import com.mobixournal.render.convertMathSource
import com.mobixournal.render.fitMathBox
import com.mobixournal.render.insertMathSnippet
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Per-shell state for the expanded formula dialog and live draft sync with the lane. */
internal class MathDialogExpandState {
    var expanded by mutableStateOf(false)
    var liveLatexDraft by mutableStateOf<TextFieldValue?>(null)
    var liveTypstDraft by mutableStateOf<TextFieldValue?>(null)
    var liveFlavor by mutableStateOf<MathFlavor?>(null)
    var liveSyncCounter by mutableStateOf(0)
}

internal val LocalMathDialogExpand = compositionLocalOf { MathDialogExpandState() }

/** Unified snapshot for editing either a native [MathBlockElement] or legacy `.xopp` [TexImageElement]. */
internal data class MathEditData(
    val key: String,
    val source: String,
    val flavor: MathFlavor,
    val color: Int,
    val align: MathAlign,
    val fontSizePt: Double?,
    val backgroundColor: Int?,
    val bounds: Bounds,
    val apply: (source: String, flavor: MathFlavor, color: Int, align: MathAlign, fontSizePt: Double?, bg: Int?, bounds: Bounds) -> Element,
)

internal fun Element.asMathEditData(): MathEditData? = when (this) {
    is MathBlockElement -> MathEditData(
        key = id ?: "math:$left:$top",
        source = source,
        flavor = flavor,
        color = color,
        align = align,
        fontSizePt = fontSizePt,
        backgroundColor = backgroundColor,
        bounds = Bounds(left, top, right, bottom),
        apply = { s, fl, c, al, fs, bg, b ->
            copy(left = b.left, top = b.top, right = b.right, bottom = b.bottom, source = s, flavor = fl, color = c, align = al, fontSizePt = fs, backgroundColor = bg)
        },
    )
    is TexImageElement -> MathEditData(
        key = id ?: "tex:$left:$top",
        source = latex,
        flavor = MathSourceParser.flavorOf(extraAttrs[MathBlockInk.FLAVOR_ATTR]),
        color = color,
        align = MathBlockInk.alignOf(extraAttrs[MathBlockInk.ALIGN_ATTR]),
        fontSizePt = MathBlockInk.fontSizeOf(extraAttrs[MathBlockInk.FONT_SIZE_ATTR]),
        backgroundColor = MathBlockInk.bgColorOf(extraAttrs[MathBlockInk.BG_COLOR_ATTR]),
        bounds = Bounds(left, top, right, bottom),
        apply = { s, fl, c, al, fs, bg, b ->
            val attrs = buildMap {
                putAll(extraAttrs)
                if (fl != MathFlavor.LATEX) put(MathBlockInk.FLAVOR_ATTR, fl.name) else remove(MathBlockInk.FLAVOR_ATTR)
                if (al != MathAlign.CENTER) put(MathBlockInk.ALIGN_ATTR, al.name) else remove(MathBlockInk.ALIGN_ATTR)
                if (fs != null && fs.isFinite() && fs > 0.0) put(MathBlockInk.FONT_SIZE_ATTR, fs.toString()) else remove(MathBlockInk.FONT_SIZE_ATTR)
                if (bg != null) put(MathBlockInk.BG_COLOR_ATTR, MathBlockInk.encodeBgColor(bg)) else remove(MathBlockInk.BG_COLOR_ATTR)
            }
            copy(left = b.left, top = b.top, right = b.right, bottom = b.bottom, latex = s, color = c, latexInAttribute = true, extraAttrs = attrs)
        },
    )
    else -> null
}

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

/** Create-mode formula inspector with live paper preview, authoring editor, Convert/Copy, and Appearance. */
@Composable
internal fun MathQuestion(pending: PendingPlacement, onConfirm: () -> Unit) {
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var fitHint by remember { mutableStateOf<String?>(null) }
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

    fun convertFlavor() {
        val target = if (flavor == MathFlavor.LATEX) MathFlavor.TYPST else MathFlavor.LATEX
        val converted = convertMathSource(current.text, flavor, target)
        val next = TextFieldValue(converted, TextRange(converted.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        pending.typst = (target == MathFlavor.TYPST)
        pending.mathSource = converted
    }

    val diagnostics = remember(current.text, flavor) { MathDiagnostics.analyze(current.text, flavor) }
    SectionCard(first = true) {
        MathPreview(
            source = current.text,
            flavour = flavor,
            inkArgb = pending.mathColor,
            align = pending.mathAlign,
            fontSizePt = pending.mathFontSizePt,
            backgroundColorArgb = pending.mathBackgroundColor,
        )
    }
    SectionCard(
        title = "Source",
        trailing = { MathSourceHeaderTrailing(flavor, current.text, ::switchFlavor, ::convertFlavor) },
    ) {
        MathSourceEditor(
            value = current,
            flavor = flavor,
            diagnostics = diagnostics,
            height = MATH_SOURCE_HEIGHT,
            onValueChange = ::applyDraft,
            onSubmit = { if (pending.ready) onConfirm() },
        )
        MathSnippetPanel(
            category = category,
            flavor = flavor,
            columns = 4,
            onSelectCategory = { category = it },
            onInsert = { snip -> applyDraft(applySnippetToField(current, snip, flavor)) },
        )
    }
    MathAppearanceSection(
        color = pending.mathColor,
        backgroundColor = pending.mathBackgroundColor,
        align = pending.mathAlign,
        fontSizePt = pending.mathFontSizePt,
        bounds = pending.mathBounds,
        fitHint = fitHint,
        showFitBox = false,
        onPickColor = { pending.setMathColour(it) },
        onPickBackground = { pending.mathBackgroundColor = it },
        onPickAlign = { pending.mathAlign = it },
        onPickFontSize = { pending.mathFontSizePt = it },
        onFitBox = {
            val fitted = fitMathBox(pending.mathBounds, current.text, flavor)
            pending.mathBounds = fitted
            fitHint = "${fitted.width.roundToInt()} × ${fitted.height.roundToInt()} pt"
        },
    )
}

/** Live Edit-mode formula inspector for both [MathBlockElement] and legacy [TexImageElement]. */
@Composable
internal fun MathBody(element: Element, revertRevision: Int, commit: (Element) -> Unit) {
    val data = element.asMathEditData() ?: return
    val expandState = LocalMathDialogExpand.current
    val draftKey = remember(data.key, revertRevision) { "${data.key}:$revertRevision" }
    var flavor by remember(draftKey) { mutableStateOf(data.flavor) }
    var category by remember { mutableStateOf(MathSnippetCategory.CALC) }
    var fitHint by remember(draftKey) { mutableStateOf<String?>(null) }
    var latexDraft by remember(draftKey) {
        mutableStateOf(if (data.flavor == MathFlavor.LATEX) TextFieldValue(data.source, TextRange(data.source.length)) else null)
    }
    var typstDraft by remember(draftKey) {
        mutableStateOf(if (data.flavor == MathFlavor.TYPST) TextFieldValue(data.source, TextRange(data.source.length)) else null)
    }

    LaunchedEffect(expandState.liveSyncCounter) {
        if (expandState.liveSyncCounter > 0) {
            expandState.liveFlavor?.let { flavor = it }
            expandState.liveLatexDraft?.let { latexDraft = it }
            expandState.liveTypstDraft?.let { typstDraft = it }
        }
    }

    val current = (if (flavor == MathFlavor.LATEX) latexDraft else typstDraft)
        ?: TextFieldValue(data.source, TextRange(data.source.length))

    fun syncExpandState() {
        expandState.liveFlavor = flavor
        expandState.liveLatexDraft = latexDraft
        expandState.liveTypstDraft = typstDraft
    }

    fun applyDraft(next: TextFieldValue) {
        if (flavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        syncExpandState()
    }

    fun commitNow(targetSource: String = current.text, targetFlavor: MathFlavor = flavor) {
        if (targetSource.isBlank()) return
        if (targetSource != data.source || targetFlavor != data.flavor) {
            commit(data.apply(targetSource, targetFlavor, data.color, data.align, data.fontSizePt, data.backgroundColor, data.bounds))
        }
    }

    fun switchFlavor(target: MathFlavor) {
        if (target == flavor) return
        val existing = if (target == MathFlavor.LATEX) latexDraft else typstDraft
        val next = existing ?: TextFieldValue(current.text, TextRange(current.text.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        flavor = target
        syncExpandState()
        commitNow(next.text, target)
    }

    fun convertFlavor() {
        val target = if (flavor == MathFlavor.LATEX) MathFlavor.TYPST else MathFlavor.LATEX
        val converted = convertMathSource(current.text, flavor, target)
        val next = TextFieldValue(converted, TextRange(converted.length))
        if (target == MathFlavor.LATEX) latexDraft = next else typstDraft = next
        flavor = target
        syncExpandState()
        commitNow(converted, target)
    }

    LaunchedEffect(current.text, flavor, draftKey) {
        syncExpandState()
        if (current.text.isBlank()) return@LaunchedEffect
        if (current.text == data.source && flavor == data.flavor) return@LaunchedEffect
        delay(LIVE_COMMIT_DEBOUNCE_MS)
        commitNow()
    }

    val diagnostics = remember(current.text, flavor) { MathDiagnostics.analyze(current.text, flavor) }
    MathBodySections(
        data = data, current = current, flavor = flavor, category = category, fitHint = fitHint,
        diagnostics = diagnostics,
        onSwitchFlavor = ::switchFlavor, onConvert = ::convertFlavor,
        onValueChange = ::applyDraft, onCommitNow = { commitNow() },
        onSelectCategory = { category = it },
        onInsertSnippet = { snip ->
            val next = applySnippetToField(current, snip, flavor)
            applyDraft(next); commitNow(next.text, flavor)
        },
        onSetFitHint = { fitHint = it },
        commit = commit,
    )
}

@Composable
private fun MathBodySections(
    data: MathEditData,
    current: TextFieldValue,
    flavor: MathFlavor,
    category: MathSnippetCategory,
    fitHint: String?,
    diagnostics: List<com.mobixournal.render.MathDiagnostic>,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onConvert: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onCommitNow: () -> Unit,
    onSelectCategory: (MathSnippetCategory) -> Unit,
    onInsertSnippet: (MathSnippet) -> Unit,
    onSetFitHint: (String) -> Unit,
    commit: (Element) -> Unit,
) {
    SectionCard(first = true) {
        MathPreview(
            source = current.text, flavour = flavor, inkArgb = data.color,
            align = data.align, fontSizePt = data.fontSizePt, backgroundColorArgb = data.backgroundColor,
        )
    }
    SectionCard(
        title = "Source",
        trailing = { MathSourceHeaderTrailing(flavor, current.text, onSwitchFlavor, onConvert) },
    ) {
        MathSourceEditor(
            value = current, flavor = flavor, diagnostics = diagnostics, height = MATH_SOURCE_HEIGHT,
            onValueChange = onValueChange, onBlur = onCommitNow, onSubmit = onCommitNow,
        )
        MathSnippetPanel(
            category = category, flavor = flavor, columns = 4,
            onSelectCategory = onSelectCategory, onInsert = onInsertSnippet,
        )
    }
    MathAppearanceSection(
        color = data.color, backgroundColor = data.backgroundColor, align = data.align,
        fontSizePt = data.fontSizePt, bounds = data.bounds, fitHint = fitHint, showFitBox = true,
        onPickColor = { commit(data.apply(current.text.ifBlank { data.source }, flavor, it, data.align, data.fontSizePt, data.backgroundColor, data.bounds)) },
        onPickBackground = { commit(data.apply(current.text.ifBlank { data.source }, flavor, data.color, data.align, data.fontSizePt, it, data.bounds)) },
        onPickAlign = { commit(data.apply(current.text.ifBlank { data.source }, flavor, data.color, it, data.fontSizePt, data.backgroundColor, data.bounds)) },
        onPickFontSize = { commit(data.apply(current.text.ifBlank { data.source }, flavor, data.color, data.align, it, data.backgroundColor, data.bounds)) },
        onFitBox = {
            val fitted = fitMathBox(data.bounds, current.text, flavor)
            onSetFitHint("${fitted.width.roundToInt()} × ${fitted.height.roundToInt()} pt")
            commit(data.apply(current.text.ifBlank { data.source }, flavor, data.color, data.align, data.fontSizePt, data.backgroundColor, fitted))
        },
    )
}

@Composable
internal fun MathSourceHeaderTrailing(
    flavor: MathFlavor,
    source: String,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onConvert: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        MathFlavorSegment(flavor, onSwitchFlavor)
        MathSourceInlineIconActions(flavor = flavor, source = source, onConvert = onConvert)
    }
}

@Composable
internal fun MathSourceInlineIconActions(flavor: MathFlavor, source: String, onConvert: () -> Unit) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1200); copied = false } }
    val targetName = if (flavor == MathFlavor.LATEX) "Typst" else "LaTeX"
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        MathHeaderGlyphButton(
            glyph = DesktopChromeGlyph.SWAP_HORIZ,
            tooltip = "Convert to $targetName",
            onClick = onConvert,
        )
        MathHeaderGlyphButton(
            glyph = if (copied) DesktopChromeGlyph.CHECK else DesktopChromeGlyph.COPY,
            tooltip = if (copied) "Copied" else "Copy source",
            enabled = source.isNotBlank(),
            tint = if (copied) DesktopTheme.accent else null,
            onClick = { copyToClipboard(source); copied = true },
        )
    }
}

@Composable
private fun MathHeaderGlyphButton(
    glyph: DesktopChromeGlyph,
    tooltip: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val iconColor = when {
        tint != null -> tint
        !enabled -> DesktopTheme.inkMuted.copy(alpha = 0.4f)
        hovered -> DesktopTheme.ink
        else -> DesktopTheme.inkMuted
    }
    DesktopTooltipBox(tooltip) {
        Box(
            Modifier
                .size(22.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered && enabled) DesktopTheme.hoverSlot else DesktopTheme.inspectorWell)
                .border(1.dp, if (hovered && enabled) DesktopTheme.inspectorWellHoverBorder else Color.Transparent, DesktopTheme.controlShape)
                .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = tooltip },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(glyph, iconColor) }
        }
    }
}

@Composable
internal fun MathAppearanceSection(
    color: Int,
    backgroundColor: Int?,
    align: MathAlign,
    fontSizePt: Double?,
    bounds: Bounds,
    fitHint: String?,
    showFitBox: Boolean,
    onPickColor: (Int) -> Unit,
    onPickBackground: (Int?) -> Unit,
    onPickAlign: (MathAlign) -> Unit,
    onPickFontSize: (Double?) -> Unit,
    onFitBox: () -> Unit,
) {
    SectionCard("Appearance") {
        InspectorPair(
            left = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Ink", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    InspectorColorWell(current = color, spec = ColorSlotSpec.PEN_INK, onPick = onPickColor)
                }
            },
            right = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Box fill", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    InspectorColorWell(
                        current = backgroundColor,
                        showNone = true,
                        spec = ColorSlotSpec.SHAPE_FILL,
                        onClear = { onPickBackground(null) },
                        onPick = { picked -> onPickBackground(picked) },
                    )
                }
            },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Align", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                MathAlignSegment(selected = align, onSelect = onPickAlign)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Size", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                if (fontSizePt == null) {
                    InspectorTonalButton("Auto") { onPickFontSize(16.0) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(72.dp)) {
                            InspectorNumericWell("pt", fontSizePt, step = 1.0, min = 6.0, max = 96.0) { onPickFontSize(it) }
                        }
                        InspectorTonalButton("Auto") { onPickFontSize(null) }
                    }
                }
            }
        }
        if (showFitBox) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.seam))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Box", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    Text(
                        fitHint ?: "${bounds.width.roundToInt()} × ${bounds.height.roundToInt()} pt",
                        color = DesktopTheme.inkSecondary,
                        style = DesktopTheme.numeric,
                    )
                }
                InspectorTonalButton("Fit to formula", onClick = onFitBox)
            }
        }
    }
}

@Composable
private fun MathAlignSegment(selected: MathAlign, onSelect: (MathAlign) -> Unit) {
    Row(
        Modifier
            .height(26.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (option in MathAlign.entries) {
            val active = option == selected
            val interactions = remember(option) { MutableInteractionSource() }
            val hovered by interactions.collectIsHoveredAsState()
            val (glyph, tip) = when (option) {
                MathAlign.LEFT -> DesktopChromeGlyph.ALIGN_LEFT to "Align left"
                MathAlign.CENTER -> DesktopChromeGlyph.ALIGN_H_CENTRE to "Align center"
                MathAlign.RIGHT -> DesktopChromeGlyph.ALIGN_RIGHT to "Align right"
            }
            DesktopTooltipBox(tip) {
                Box(
                    Modifier
                        .width(28.dp)
                        .height(22.dp)
                        .clip(DesktopTheme.controlShape)
                        .background(if (active) DesktopTheme.controlHover else Color.Transparent, DesktopTheme.controlShape)
                        .clickable(interactionSource = interactions, indication = null, role = Role.Tab) { onSelect(option) }
                        .semantics { contentDescription = tip },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(13.dp)) {
                        drawDesktopChromeGlyph(glyph, if (active || hovered) DesktopTheme.ink else DesktopTheme.inkMuted)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MathFlavorSegment(selected: MathFlavor, onSelect: (MathFlavor) -> Unit) {
    Box(Modifier.width(96.dp)) {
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
internal fun MathSnippetPanel(
    category: MathSnippetCategory,
    flavor: MathFlavor,
    columns: Int,
    onSelectCategory: (MathSnippetCategory) -> Unit,
    onInsert: (MathSnippet) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (cat in MathSnippetCategory.entries) {
                val active = cat == category
                Box(
                    Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(DesktopTheme.controlShape)
                        .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
                        .border(1.dp, if (active) DesktopTheme.accent.copy(alpha = 0.6f) else Color.Transparent, DesktopTheme.controlShape)
                        .clickable(role = Role.Button) { onSelectCategory(cat) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(cat.tab, color = if (active) DesktopTheme.accent else DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
                }
            }
        }
        val items = MATH_SNIPPETS[category].orEmpty()
        for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (snip in row) {
                    SnippetKey(snip = snip, flavor = flavor, modifier = Modifier.weight(1f), onClick = { onInsert(snip) })
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SnippetKey(snip: MathSnippet, flavor: MathFlavor, modifier: Modifier, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val tip = if (snip.description.isNotBlank()) "${snip.description} — ${snip.template(flavor)}" else snip.template(flavor)
    DesktopTooltipBox(tip, modifier = modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered) DesktopTheme.hoverSlot else DesktopTheme.control)
                .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(snip.label, color = DesktopTheme.ink, style = DesktopTheme.label.copy(fontFamily = FontFamily.Serif), maxLines = 1)
        }
    }
}

internal fun applySnippetToField(current: TextFieldValue, snippet: MathSnippet, flavor: MathFlavor): TextFieldValue {
    val result = insertMathSnippet(current.text, current.selection.min, current.selection.max, snippet, flavor)
    return TextFieldValue(text = result.text, selection = TextRange(result.cursorStart, result.cursorEnd))
}

private fun copyToClipboard(text: String) {
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
}

private val MATH_SOURCE_HEIGHT = 82.dp
private const val LIVE_COMMIT_DEBOUNCE_MS = 120L
