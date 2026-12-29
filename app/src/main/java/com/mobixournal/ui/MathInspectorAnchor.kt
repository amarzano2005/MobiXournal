package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.render.Bounds
import com.mobixournal.render.MathAuthoring
import com.mobixournal.render.MathBlockInk
import com.mobixournal.render.MathDiagnostic
import com.mobixournal.render.MathDiagnosticSeverity
import com.mobixournal.render.MathDiagnostics
import com.mobixournal.render.MathSnippetCategory
import com.mobixournal.render.MathSourceParser
import com.mobixournal.render.MathTokenKind
import com.mobixournal.render.applyMathQuickFix
import com.mobixournal.render.convertMathSource
import com.mobixournal.render.fitMathBox
import com.mobixournal.render.replaceMathBlock
import com.mobixournal.render.replaceTexImage
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberClosingArgument
import com.mobixournal.ui.theme.rememberGlassControlBorder
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal data class AndroidMathEditData(
    val source: String,
    val flavor: MathFlavor,
    val color: Int,
    val align: MathAlign,
    val fontSizePt: Double?,
    val backgroundColor: Int?,
    val bounds: Bounds,
    val isLegacyTex: Boolean,
)

internal fun Element.toAndroidMathData(): AndroidMathEditData? = when (this) {
    is MathBlockElement -> AndroidMathEditData(source, flavor, color, align, fontSizePt, backgroundColor, Bounds(left, top, right, bottom), false)
    is TexImageElement -> AndroidMathEditData(
        latex,
        MathSourceParser.flavorOf(extraAttrs[MathBlockInk.FLAVOR_ATTR]),
        color,
        MathBlockInk.alignOf(extraAttrs[MathBlockInk.ALIGN_ATTR]),
        MathBlockInk.fontSizeOf(extraAttrs[MathBlockInk.FONT_SIZE_ATTR]),
        MathBlockInk.bgColorOf(extraAttrs[MathBlockInk.BG_COLOR_ATTR]),
        Bounds(left, top, right, bottom),
        true,
    )
    else -> null
}

internal fun applyAndroidMathData(target: Element, data: AndroidMathEditData): Element = when (target) {
    is MathBlockElement -> target.copy(
        left = data.bounds.left, top = data.bounds.top, right = data.bounds.right, bottom = data.bounds.bottom,
        source = data.source, flavor = data.flavor, color = data.color, align = data.align,
        fontSizePt = data.fontSizePt, backgroundColor = data.backgroundColor,
    )
    is TexImageElement -> {
        val attrs = buildMap {
            putAll(target.extraAttrs)
            if (data.flavor != MathFlavor.LATEX) put(MathBlockInk.FLAVOR_ATTR, data.flavor.name) else remove(MathBlockInk.FLAVOR_ATTR)
            if (data.align != MathAlign.CENTER) put(MathBlockInk.ALIGN_ATTR, data.align.name) else remove(MathBlockInk.ALIGN_ATTR)
            val fs = data.fontSizePt?.takeIf { it.isFinite() && it > 0.0 }
            if (fs != null) put(MathBlockInk.FONT_SIZE_ATTR, fs.toString()) else remove(MathBlockInk.FONT_SIZE_ATTR)
            if (data.backgroundColor != null) put(MathBlockInk.BG_COLOR_ATTR, MathBlockInk.encodeBgColor(data.backgroundColor))
            else remove(MathBlockInk.BG_COLOR_ATTR)
        }
        target.copy(
            left = data.bounds.left, top = data.bounds.top, right = data.bounds.right, bottom = data.bounds.bottom,
            latex = data.source, color = data.color, latexInAttribute = true, extraAttrs = attrs,
        )
    }
    else -> target
}

/**
 * Tier 2 anchored frosted-glass formula inspector matching the other five living families:
 * header-only chrome (`Revert`, `Expand`, `Done`), zero footer, single-session undo coalescing,
 * docked [MathDeckBar] with autocomplete strip, and zero silent conversion for legacy `<teximage>`.
 */
@Composable
fun MathInspectorAnchor(
    pane: PaneState,
    ui: EditorUiState,
    canvasSizePx: IntSize,
    modifier: Modifier = Modifier,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    onDismiss: () -> Unit = { ui.editingMathBlock = null; ui.editingTexImage = null; ui.expandedMathStudio = false },
) {
    val activeElement: Element? = ui.editingMathBlock ?: ui.editingTexImage
    val target = rememberClosingArgument(activeElement) ?: return
    val initialData = remember(ui.mathInspectorSession) { target.toAndroidMathData() } ?: return
    val surface = pane.surface
    val editSession = rememberLivingEditSession(ui.mathInspectorSession, target)
    var resetKey by remember(ui.mathInspectorSession) { mutableIntStateOf(0) }
    var tabIdx by remember(ui.mathInspectorSession) { mutableIntStateOf(0) }
    var flavor by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(initialData.flavor) }
    var color by remember(ui.mathInspectorSession, resetKey) { mutableIntStateOf(initialData.color) }
    var bg by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(initialData.backgroundColor) }
    var align by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(initialData.align) }
    var fontSize by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(initialData.fontSizePt) }
    var bounds by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(initialData.bounds) }
    var latexDraft by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(if (initialData.flavor == MathFlavor.LATEX) TextFieldValue(initialData.source, TextRange(initialData.source.length)) else null) }
    var typstDraft by remember(ui.mathInspectorSession, resetKey) { mutableStateOf(if (initialData.flavor == MathFlavor.TYPST) TextFieldValue(initialData.source, TextRange(initialData.source.length)) else null) }
    var deckOpen by remember(ui.mathInspectorSession) { mutableStateOf(true) }
    var useSystemIme by remember(ui.mathInspectorSession) { mutableStateOf(false) }
    var deckHeightPx by remember { mutableIntStateOf(0) }
    val current = (if (flavor == MathFlavor.LATEX) latexDraft else typstDraft) ?: TextFieldValue(initialData.source, TextRange(initialData.source.length))

    fun applyElement(next: Element, recordUndo: Boolean) {
        val prev = ui.editingMathBlock ?: ui.editingTexImage ?: target
        if (prev is MathBlockElement && next is MathBlockElement) {
            surface?.replaceMathBlock(prev, next, recordUndo = recordUndo)
            ui.editingMathBlock = next
        } else if (prev is TexImageElement && next is TexImageElement) {
            surface?.replaceTexImage(prev, next, recordUndo = recordUndo)
            ui.editingTexImage = next
        }
    }

    fun commitLive() {
        if (current.text.isBlank()) return
        val prev = ui.editingMathBlock ?: ui.editingTexImage ?: return
        val next = applyAndroidMathData(prev, AndroidMathEditData(current.text, flavor, color, align, fontSize, bg, bounds, initialData.isLegacyTex))
        if (next != prev) editSession.apply(next, ::applyElement)
    }

    LaunchedEffect(current.text, flavor, color, bg, align, fontSize, bounds) {
        delay(120L)
        commitLive()
    }

    Box(modifier.fillMaxSize()) {
        MathInspectorPanelBox(
            sessionKey = ui.mathInspectorSession, anchorRect = pane.selectionRect, canvasSizePx = canvasSizePx,
            safeInsets = safeInsets, isLegacyTex = initialData.isLegacyTex, tabIdx = tabIdx,
            deckHeightPx = if (deckOpen && !useSystemIme && tabIdx == 0) deckHeightPx else 0,
            current = current, flavor = flavor, color = color, bg = bg, align = align, fontSize = fontSize,
            bounds = bounds, useSystemIme = useSystemIme, canRevert = editSession.dirty,
            onTabChange = { tabIdx = it },
            onRevert = { editSession.revert { base -> applyElement(base, recordUndo = false); resetKey++ } },
            onExpand = { commitLive(); ui.expandedMathStudio = true },
            onDone = { commitLive(); onDismiss() },
            onSwitchFlavor = { targetFlavor ->
                if (targetFlavor != flavor) {
                    val next = (if (targetFlavor == MathFlavor.LATEX) latexDraft else typstDraft)
                        ?: TextFieldValue(current.text, TextRange(current.text.length))
                    if (targetFlavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
                    flavor = targetFlavor
                }
            },
            onConvert = {
                val nextFlavor = if (flavor == MathFlavor.LATEX) MathFlavor.TYPST else MathFlavor.LATEX
                val converted = convertMathSource(current.text, flavor, nextFlavor)
                val next = TextFieldValue(converted, TextRange(converted.length))
                if (nextFlavor == MathFlavor.LATEX) latexDraft = next else typstDraft = next
                flavor = nextFlavor
            },
            onValueChange = { if (flavor == MathFlavor.LATEX) latexDraft = it else typstDraft = it },
            onTapField = { deckOpen = true },
            onPickColor = { color = it }, onPickBackground = { bg = it },
            onPickAlign = { align = it }, onPickFontSize = { fontSize = it },
            onFitBox = { bounds = fitMathBox(bounds, current.text, flavor) },
        )
        DialogPresence(deckOpen && !useSystemIme && tabIdx == 0) {
            MathDeckBar(
                value = current, flavor = flavor, useSystemIme = useSystemIme,
                onToggleIme = { useSystemIme = it },
                onValueChange = { if (flavor == MathFlavor.LATEX) latexDraft = it else typstDraft = it },
                onDone = { deckOpen = false },
                modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { deckHeightPx = it.height },
            )
        }
    }
}

@Composable
private fun MathInspectorPanelBox(
    sessionKey: Int,
    anchorRect: android.graphics.RectF?,
    canvasSizePx: IntSize,
    safeInsets: PaddingValues,
    isLegacyTex: Boolean,
    tabIdx: Int,
    deckHeightPx: Int,
    current: TextFieldValue,
    flavor: MathFlavor,
    color: Int,
    bg: Int?,
    align: MathAlign,
    fontSize: Double?,
    bounds: Bounds,
    useSystemIme: Boolean,
    canRevert: Boolean,
    onTabChange: (Int) -> Unit,
    onRevert: () -> Unit,
    onExpand: () -> Unit,
    onDone: () -> Unit,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onConvert: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onTapField: () -> Unit,
    onPickColor: (Int) -> Unit,
    onPickBackground: (Int?) -> Unit,
    onPickAlign: (MathAlign) -> Unit,
    onPickFontSize: (Double?) -> Unit,
    onFitBox: () -> Unit,
) {
    LivingInspectorAnchor(
        sessionKey = sessionKey, anchorRect = anchorRect, canvasSizePx = canvasSizePx,
        safeInsets = safeInsets, minWidth = 280.dp, maxWidth = 310.dp, keyboardHeightPx = deckHeightPx,
    ) { dragModifier ->
        Column(Modifier.fillMaxWidth()) {
            LivingInspectorHeader(
                title = if (isLegacyTex) "Formula (.xopp)" else "Formula",
                icon = Icons.Outlined.Functions,
                meta = if (flavor == MathFlavor.TYPST) "Typst" else "LaTeX",
                dragModifier = dragModifier, canRevert = canRevert,
                onRevert = onRevert, onExpand = onExpand, onDone = onDone,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            InspectorTabBar(listOf("Source", "Appearance"), tabIdx, onTabChange, Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            if (tabIdx == 0) {
                MathAnchorSourceTab(current, flavor, useSystemIme, onSwitchFlavor, onConvert, onValueChange, onTapField)
            } else {
                MathAppearanceTab(
                    color, bg, align, fontSize, current.text, flavor, bounds, showFitBox = true,
                    onPickColor = onPickColor, onPickBackground = onPickBackground,
                    onPickAlign = onPickAlign, onPickFontSize = onPickFontSize, onFitBox = onFitBox,
                )
            }
        }
    }
}

@Composable
private fun MathAnchorSourceTab(
    value: TextFieldValue,
    flavor: MathFlavor,
    useSystemIme: Boolean,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onConvert: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onTapField: () -> Unit,
) {
    var cat by remember { mutableStateOf(MathSnippetCategory.CALC) }
    val diagnostics = remember(value.text, flavor) { MathDiagnostics.analyze(value.text, flavor) }
    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MathSourceHeaderRow(flavor = flavor, source = value.text, onSwitchFlavor = onSwitchFlavor, onConvert = onConvert)
        MathHighlightedSourceField(value, flavor, diagnostics, useSystemIme, onValueChange, onTapField)
        diagnostics.firstOrNull()?.let { MathDiagnosticRow(it) { fix ->
            val (fixed, cursor) = applyMathQuickFix(value.text, fix)
            onValueChange(TextFieldValue(fixed, TextRange(cursor)))
        } }
        LatexPalette(cat, flavor, { cat = it }, { snip -> onValueChange(insertMathSnippetInto(value, snip, flavor)) })
    }
}

@Composable
internal fun MathSourceHeaderRow(
    flavor: MathFlavor,
    source: String,
    onSwitchFlavor: (MathFlavor) -> Unit,
    onConvert: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MathFlavorSegmentedRow(flavor = flavor, onSwitchFlavor = onSwitchFlavor)
        MathSourceIconActions(flavor = flavor, source = source, onConvert = onConvert)
    }
}

@Composable
private fun MathFlavorSegmentedRow(flavor: MathFlavor, onSwitchFlavor: (MathFlavor) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val trackShape = RoundedCornerShape(8.dp)
    val itemShape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(trackShape)
            .background(scheme.surfaceVariant.copy(alpha = 0.28f))
            .border(rememberGlassControlBorder(selected = false), trackShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (opt in listOf(MathFlavor.LATEX, MathFlavor.TYPST)) {
            val active = flavor == opt
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(28.dp)
                    .clip(itemShape)
                    .background(if (active) scheme.primaryContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { onSwitchFlavor(opt) }
                    .padding(horizontal = 10.dp),
            ) {
                Text(
                    text = if (opt == MathFlavor.TYPST) "Typst" else "LaTeX",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun MathSourceIconActions(flavor: MathFlavor, source: String, onConvert: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1200); copied = false } }
    val targetName = if (flavor == MathFlavor.LATEX) "Typst" else "LaTeX"
    val shape = RoundedCornerShape(8.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(shape)
                .background(scheme.surfaceVariant.copy(alpha = 0.28f))
                .border(rememberGlassControlBorder(selected = false), shape)
                .clickable(role = Role.Button, onClick = onConvert)
                .semantics { contentDescription = "Convert to $targetName" },
        ) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
        val canCopy = source.isNotBlank()
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(shape)
                .background(if (copied) scheme.primaryContainer else scheme.surfaceVariant.copy(alpha = 0.28f))
                .border(rememberGlassControlBorder(selected = copied), shape)
                .clickable(enabled = canCopy, role = Role.Button) {
                    clipboard.setText(AnnotatedString(source))
                    copied = true
                }
                .semantics { contentDescription = if (copied) "Copied" else "Copy source" },
        ) {
            Icon(
                imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                contentDescription = null,
                tint = when {
                    copied -> scheme.primary
                    !canCopy -> scheme.onSurfaceVariant.copy(alpha = 0.35f)
                    else -> scheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
internal fun MathHighlightedSourceField(
    value: TextFieldValue,
    flavor: MathFlavor,
    diagnostics: List<MathDiagnostic>,
    useSystemIme: Boolean,
    onValueChange: (TextFieldValue) -> Unit,
    onTapField: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = chromeIsDark()
    var focused by remember { mutableStateOf(false) }
    val hasError = diagnostics.any { it.severity == MathDiagnosticSeverity.ERROR }
    val fieldShape = RoundedCornerShape(8.dp)
    val fill = if (dark) scheme.surfaceVariant.copy(alpha = 0.55f) else scheme.surfaceContainerLowest
    val borderColor = when {
        hasError -> scheme.error
        focused -> scheme.primary
        else -> ModernTheme.hairlineBorder(dark)
    }
    val visual = remember(flavor, value.selection.end, diagnostics, scheme.primary, scheme.error) {
        AndroidMathHighlightVisual(flavor, value.selection.end, diagnostics, scheme.primary, scheme.onSurfaceVariant, scheme.error)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp, max = 96.dp)
            .clip(fieldShape)
            .background(fill)
            .border(if (hasError || focused) 1.5.dp else 1.dp, borderColor, fieldShape)
            .clickable(enabled = !useSystemIme, onClick = onTapField)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        val placeholder = if (flavor == MathFlavor.TYPST) "frac(a, b)" else "\\frac{a}{b}"
        if (useSystemIme) {
            BasicTextField(
                value = value, onValueChange = onValueChange, visualTransformation = visual,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                decorationBox = { innerTextField ->
                    if (value.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                },
            )
        } else {
            val shown = visual.filter(AnnotatedString(value.text.ifEmpty { placeholder })).text
            Text(
                text = shown,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = if (value.text.isEmpty()) scheme.onSurfaceVariant.copy(alpha = 0.68f) else scheme.onSurface,
                maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun MathDiagnosticRow(diag: MathDiagnostic, onFix: (com.mobixournal.render.MathQuickFix) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            diag.message,
            style = MaterialTheme.typography.labelSmall,
            color = if (diag.severity == MathDiagnosticSeverity.ERROR) scheme.error else Color(0xFFD97706),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        diag.quickFix?.let { fix ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = scheme.primaryContainer,
                border = rememberGlassControlBorder(selected = true),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onFix(fix) },
            ) {
                Text(fix.label, style = MaterialTheme.typography.labelSmall, color = scheme.primary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
internal fun MathAppearanceTab(
    color: Int,
    backgroundColor: Int?,
    align: MathAlign,
    fontSizePt: Double?,
    source: String,
    flavor: MathFlavor,
    bounds: Bounds,
    showFitBox: Boolean = false,
    onPickColor: (Int) -> Unit,
    onPickBackground: (Int?) -> Unit,
    onPickAlign: (MathAlign) -> Unit,
    onPickFontSize: (Double?) -> Unit,
    onFitBox: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var fitHint by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Ink", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                InspectorColorSlot(
                    current = color,
                    variant = ColorSlotVariant.Well,
                    spec = ColorSlotSpec.PEN_INK,
                    onPick = onPickColor,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Box fill", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                InspectorColorSlot(
                    current = backgroundColor,
                    variant = ColorSlotVariant.Well,
                    spec = ColorSlotSpec.SHAPE_FILL,
                    onClear = { onPickBackground(null) },
                    onPick = { onPickBackground(it) },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Align", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                MathAlignIconRow(align = align, onPickAlign = onPickAlign)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Size", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                if (fontSizePt == null) {
                    InspectorChip("Auto", false, { onPickFontSize(16.0) }, modifier = Modifier.height(34.dp))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        InspectorChip("−", false, { onPickFontSize((fontSizePt - 2.0).coerceAtLeast(6.0)) }, modifier = Modifier.height(34.dp))
                        Text("${fontSizePt.roundToInt()} pt", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface, maxLines = 1)
                        InspectorChip("+", false, { onPickFontSize((fontSizePt + 2.0).coerceAtMost(96.0)) }, modifier = Modifier.height(34.dp))
                        InspectorChip("Auto", false, { onPickFontSize(null) }, modifier = Modifier.height(34.dp))
                    }
                }
            }
        }
        if (showFitBox) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Box", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Text(
                        fitHint ?: "${bounds.width.roundToInt()} × ${bounds.height.roundToInt()} pt",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurface,
                    )
                }
                InspectorChip("Fit to formula", false, onClick = {
                    val fitted = fitMathBox(bounds, source, flavor)
                    fitHint = "${fitted.width.roundToInt()} × ${fitted.height.roundToInt()} pt"
                    onFitBox()
                })
            }
        }
    }
}

@Composable
private fun MathAlignIconRow(align: MathAlign, onPickAlign: (MathAlign) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(scheme.surfaceVariant.copy(alpha = 0.28f))
            .border(rememberGlassControlBorder(selected = false), shape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (opt in MathAlign.entries) {
            val active = align == opt
            val (icon, tip) = when (opt) {
                MathAlign.LEFT -> Icons.AutoMirrored.Outlined.FormatAlignLeft to "Align left"
                MathAlign.CENTER -> Icons.Outlined.FormatAlignCenter to "Align center"
                MathAlign.RIGHT -> Icons.AutoMirrored.Outlined.FormatAlignRight to "Align right"
            }
            val itemShape = RoundedCornerShape(6.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(itemShape)
                    .background(if (active) scheme.primaryContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { onPickAlign(opt) }
                    .semantics { contentDescription = tip },
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private class AndroidMathHighlightVisual(
    private val flavor: MathFlavor,
    private val cursor: Int,
    private val diagnostics: List<MathDiagnostic>,
    private val cmdColor: Color,
    private val delimColor: Color,
    private val errColor: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val built = buildAnnotatedString {
            append(src)
            for (span in MathAuthoring.tokenizeHighlight(src, flavor)) {
                val c = when (span.kind) {
                    MathTokenKind.COMMAND -> cmdColor
                    MathTokenKind.DELIMITER -> delimColor
                    MathTokenKind.SCRIPT -> Color(0xFFD97706)
                    MathTokenKind.NUMBER -> Color(0xFF0D9488)
                    MathTokenKind.TEXT -> Color(0xFF16A34A)
                }
                addStyle(SpanStyle(color = c), span.start, span.end.coerceAtMost(src.length))
            }
            MathAuthoring.matchingDelimiterPair(src, cursor, flavor)?.let { (a, b) ->
                if (a in src.indices) addStyle(SpanStyle(background = cmdColor.copy(alpha = 0.22f), fontWeight = FontWeight.Bold), a, a + 1)
                if (b in src.indices) addStyle(SpanStyle(background = cmdColor.copy(alpha = 0.22f), fontWeight = FontWeight.Bold), b, b + 1)
            }
            for (d in diagnostics) {
                val s = d.start.coerceIn(0, src.length)
                val e = d.end.coerceIn(s, src.length)
                if (e > s) addStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = errColor), s, e)
            }
        }
        return TransformedText(built, OffsetMapping.Identity)
    }
}
