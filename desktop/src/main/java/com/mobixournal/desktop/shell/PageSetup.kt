@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.drawPaper
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopGroupBox
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.ValueField
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Page
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.BackgroundRulings
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.PageTemplates
import com.mobixournal.render.Stationery
import kotlin.math.abs

/** Which focus the unified page-setup surface was opened from. */
enum class PageSetupSection {
    PAPER,
    FORMAT,
}

/** Shared page-setup constants backed by [PageSetupSpecs] in `mobix-core`. */
internal object PageSetup {
    const val MM_PT: Double = PageSetupSpecs.MM_PT
    val STYLES: List<Pair<String, String>> = PageSetupSpecs.STYLES
    val SPACING_MM: List<Double> = PageSetupSpecs.RULING_SPACINGS_MM

    data class Preset(val label: String, val widthPt: Double, val heightPt: Double)

    val PRESETS: List<Preset> = PageSetupSpecs.PRESETS.map { Preset(it.name, it.widthPt, it.heightPt) }
}

/**
 * Unified **Page setup** modal on desktop: open borderless left preview stage beside format,
 * tinted paper tiles, discrete rule spacing chips, and buffered stationery templates committed
 * as one undo step on **Apply**.
 */
@Composable
internal fun BoxScope.PageSetupHost(state: DesktopShellState) {
    val open = state.pageSetup
    GlassPresence(visible = open != null) {
        val tab = state.active ?: return@GlassPresence
        val page = remember(tab, tab.page, tab.document.edits) { state.activePage() } ?: return@GlassPresence
        var pickingTintFor by remember(tab, tab.page) { mutableStateOf<Pair<Int, (Int) -> Unit>?>(null) }
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            PageSetupPanel(
                page = page,
                state = state,
                onPickCustomTint = { current, onPicked -> pickingTintFor = current to onPicked },
                onDone = { pickingTintFor = null; state.closePageSetup() },
            )
            pickingTintFor?.let { (initial, onPicked) ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { pickingTintFor = null } },
                    contentAlignment = Alignment.Center,
                ) {
                    ColourPickerPanel(
                        title = "Paper tint",
                        initial = initial,
                        onSet = { picked -> pickingTintFor = null; onPicked(picked) },
                        onCancel = { pickingTintFor = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun PageSetupPanel(
    page: Page,
    state: DesktopShellState,
    onPickCustomTint: (Int, (Int) -> Unit) -> Unit,
    onDone: () -> Unit,
) {
    val defaults = state.prefs.pageDefaults
    val solid = page.background as? Background.Solid
    val initialMm = solid?.let {
        BackgroundRulings.spacingPt(it.style, BackgroundRuling.parse(it.config)) / PageSetup.MM_PT
    } ?: defaults.rulingMm
    var widthPt by remember(page) { mutableDoubleStateOf(page.width) }
    var heightPt by remember(page) { mutableDoubleStateOf(page.height) }
    var style by remember(page) { mutableStateOf(solid?.style ?: defaults.style) }
    var rulingMm by remember(page) { mutableDoubleStateOf(initialMm) }
    var colorArgb by remember(page) { mutableIntStateOf(solid?.color ?: defaults.colorArgb) }
    var selectedTemplate by remember(page) { mutableStateOf<Stationery?>(null) }
    var addCornellLayer by remember(page) { mutableStateOf(false) }
    var customMode by remember(page) {
        mutableStateOf(PageSetup.PRESETS.none { matchesSize(page.width, page.height, it.widthPt, it.heightPt) })
    }
    var resetCounter by remember(page) { mutableIntStateOf(0) }
    val isDefault = abs(widthPt - defaults.widthPt) <= 1.0 &&
        abs(heightPt - defaults.heightPt) <= 1.0 &&
        (solid == null || (style == defaults.style && (style == "plain" || abs(rulingMm - defaults.rulingMm) < 0.05) && colorArgb == defaults.colorArgb)) &&
        !addCornellLayer

    DesktopDialogFrame(
        title = "Page setup",
        subtitle = "Current page",
        width = DialogWidth.Studio,
        onDismiss = onDone,
        footer = {
            DesktopButton(label = "Use defaults", variant = DesktopButtonVariant.Secondary, enabled = !isDefault, onClick = {
                widthPt = defaults.widthPt; heightPt = defaults.heightPt
                customMode = PageSetup.PRESETS.none { matchesSize(defaults.widthPt, defaults.heightPt, it.widthPt, it.heightPt) }
                selectedTemplate = null; addCornellLayer = false; resetCounter++
                if (solid != null) { style = defaults.style; rulingMm = defaults.rulingMm; colorArgb = defaults.colorArgb }
            })
            DesktopButton(label = "Save as default", variant = DesktopButtonVariant.Secondary, enabled = !isDefault, onClick = {
                defaults.setSize(widthPt, heightPt)
                if (solid != null) defaults.setBackground(style, rulingMm, colorArgb)
            })
            Spacer(Modifier.weight(1f))
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onDone)
            DesktopButton(label = "Apply", variant = DesktopButtonVariant.Primary, onClick = {
                state.pageSetupState.applySetup(widthPt, heightPt, style, rulingMm, colorArgb, addCornellLayer)
                onDone()
            })
        },
    ) {
        val draftBg = if (solid != null) {
            solid.copy(style = style, color = colorArgb, config = PageSetupSpecs.rulingConfig(style, rulingMm, solid.config))
        } else {
            page.background
        }
        val scroll = rememberScrollState()
        Row(
            Modifier.fillMaxWidth().weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PageSetupPreviewColumn(
                widthPt = widthPt, heightPt = heightPt, background = draftBg, isSolid = solid != null,
                showCornellOverlay = addCornellLayer, unit = state.prefs.pageSizeUnit,
                onRotate = { val w = widthPt; widthPt = heightPt; heightPt = w },
                onUnit = state.prefs::pickPageSizeUnit, onColor = { colorArgb = it },
                onPickCustomTint = { onPickCustomTint(colorArgb) { picked -> colorArgb = picked } },
                modifier = Modifier.width(216.dp),
            )
            PageSetupControlsPane(
                scroll = scroll, solid = solid != null, widthPt = widthPt, heightPt = heightPt,
                style = style, rulingMm = rulingMm, colorArgb = colorArgb, unit = state.prefs.pageSizeUnit,
                customMode = customMode, selectedTemplate = selectedTemplate, addCornellLayer = addCornellLayer,
                resetKey = resetCounter, modifier = Modifier.weight(1f),
                onSize = { w, h, custom -> widthPt = w; heightPt = h; customMode = custom },
                onStyle = { style = it; selectedTemplate = null },
                onSpacing = { rulingMm = it; selectedTemplate = null },
                onStationery = { kind ->
                    if (kind == Stationery.CORNELL) addCornellLayer = !addCornellLayer
                    else {
                        selectedTemplate = kind
                        resolveTemplateRuling(kind)?.let { (tplStyle, mm) ->
                            style = tplStyle
                            if (mm != null) { rulingMm = mm; resetCounter++ }
                        }
                    }
                },
            )
        }
    }
}

private fun resolveTemplateRuling(kind: Stationery): Pair<String, Double?>? =
    PageTemplates.styleOf(kind)?.let { tplStyle ->
        val pt = BackgroundRuling.parse(PageTemplates.configOf(kind)).number(BackgroundRuling.KEY_SPACING)
        tplStyle to pt?.let(PageSetupSpecs::rulingMmFromPt)
    }

@Composable
private fun PageSetupControlsPane(
    scroll: androidx.compose.foundation.ScrollState,
    solid: Boolean,
    widthPt: Double,
    heightPt: Double,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    unit: PageSizeUnit,
    customMode: Boolean,
    selectedTemplate: Stationery?,
    addCornellLayer: Boolean,
    resetKey: Int,
    onSize: (Double, Double, Boolean) -> Unit,
    onStyle: (String) -> Unit,
    onSpacing: (Double) -> Unit,
    onStationery: (Stationery) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(end = 10.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DesktopGroupBox("Format") {
                FormatSection(
                    widthPt = widthPt,
                    heightPt = heightPt,
                    unit = unit,
                    customMode = customMode,
                    showHeading = false,
                    onSize = onSize,
                )
            }
            DesktopGroupBox("Paper") {
                PaperSection(
                    isSolid = solid,
                    style = style,
                    rulingMm = rulingMm,
                    colorArgb = colorArgb,
                    resetKey = resetKey,
                    onStyle = onStyle,
                    onSpacing = onSpacing,
                )
            }
            DesktopGroupBox("Templates") {
                TemplatesSection(
                    isSolid = solid,
                    selected = selectedTemplate,
                    addCornellLayer = addCornellLayer,
                    onStationery = onStationery,
                )
            }
        }
        DesktopVerticalScrollbar(
            scroll = scroll,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun PageSetupPreviewColumn(
    widthPt: Double,
    heightPt: Double,
    background: Background,
    isSolid: Boolean,
    showCornellOverlay: Boolean,
    unit: PageSizeUnit,
    onRotate: () -> Unit,
    onUnit: (PageSizeUnit) -> Unit,
    onColor: (Int) -> Unit,
    onPickCustomTint: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preset = PageSetupSpecs.presetFor(widthPt, heightPt)?.name ?: "Custom"
    val orientation = if (widthPt <= heightPt) "Portrait" else "Landscape"
    val colorArgb = (background as? Background.Solid)?.color ?: PageSetupSpecs.DEFAULT_COLOR
    val tint = PageSetupSpecs.tintForColor(colorArgb)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(196.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                val ratio = (widthPt / heightPt).toFloat().coerceIn(0.25f, 4f)
                val drawW = if (size.width / size.height > ratio) size.height * ratio else size.width
                val drawH = drawW / ratio
                val scale = (drawW / widthPt).toFloat()
                translate(left = (size.width - drawW) / 2f, top = (size.height - drawH) / 2f) {
                    drawPaper(background, widthPt, heightPt, scale, Size(drawW, drawH))
                    if (showCornellOverlay) {
                        val line = Color(tint.lineArgb).copy(alpha = 0.9f)
                        val sw = 1.dp.toPx()
                        drawLine(line, Offset(0f, drawH * 0.14f), Offset(drawW, drawH * 0.14f), sw)
                        drawLine(line, Offset(drawW * 0.28f, drawH * 0.14f), Offset(drawW * 0.28f, drawH * 0.80f), sw)
                        drawLine(line, Offset(0f, drawH * 0.80f), Offset(drawW, drawH * 0.80f), sw)
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                DesktopIconButton(description = "Rotate orientation", onClick = onRotate, size = 32.dp) {
                    Canvas(Modifier.size(16.dp)) { drawChromeGlyph(ChromeGlyph.LOOP, DesktopTheme.ink) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("${unit.print(widthPt)} × ${unit.print(heightPt)} ${unit.label}", color = DesktopTheme.ink, style = DesktopTheme.numeric, textAlign = TextAlign.Center)
        Text("$preset · $orientation", color = DesktopTheme.inkMuted, style = DesktopTheme.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (candidate in PageSizeUnit.entries) {
                SetupChip(label = candidate.label, picked = candidate == unit, onClick = { onUnit(candidate) })
            }
        }
        if (isSolid) {
            Spacer(Modifier.height(12.dp))
            PaperTintDots(colorArgb = colorArgb, onSelect = onColor, onPickCustom = onPickCustomTint)
        }
    }
}

@Composable
internal fun PaperTintDots(colorArgb: Int, onSelect: (Int) -> Unit, onPickCustom: () -> Unit) {
    val opaque = colorArgb or 0xFF000000.toInt()
    val isCustom = PageSetupSpecs.TINTS.none { it.argb == opaque }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (tint in PageSetupSpecs.TINTS) {
            val active = opaque == tint.argb
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(tint.argb))
                    .border(if (active) 2.dp else 1.dp, if (active) DesktopTheme.accent else DesktopTheme.borderStrong, CircleShape)
                    .semantics { contentDescription = "Paper tint ${tint.label}" }
                    .clickable(role = Role.RadioButton) { onSelect(tint.argb) },
            )
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (isCustom) Color(opaque) else DesktopTheme.control)
                .border(if (isCustom) 2.dp else 1.dp, if (isCustom) DesktopTheme.accent else DesktopTheme.borderStrong, CircleShape)
                .semantics { contentDescription = "Custom paper tint" }
                .clickable(role = Role.Button, onClick = onPickCustom),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(11.dp)) {
                drawChromeGlyph(ChromeGlyph.ADD, if (isCustom) Color(PageSetupSpecs.contrastingLineArgb(opaque)) else DesktopTheme.inkSecondary)
            }
        }
    }
}

@Composable
private fun PaperSection(
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    resetKey: Int,
    onStyle: (String) -> Unit,
    onSpacing: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!isSolid) {
            Text("Paper ruling is unavailable on PDF or image backgrounds.", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
            return
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((value, label) in PageSetup.STYLES) {
                PaperPatternTile(style = value, label = label, picked = style == value, onClick = { onStyle(value) }, modifier = Modifier.weight(1f), tintArgb = colorArgb)
            }
        }
        val enabled = style != "plain"
        val isPreset = PageSetup.SPACING_MM.any { abs(rulingMm - it) < 0.05 }
        var customSpacing by remember(resetKey) { mutableStateOf(!isPreset) }
        Column(Modifier.fillMaxWidth().padding(top = 6.dp).alpha(if (enabled) 1f else 0.42f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("Rule spacing")
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (mm in PageSetup.SPACING_MM) {
                    SetupChip(label = "${mm.toInt()} mm", picked = !customSpacing && abs(rulingMm - mm) < 0.05) {
                        if (enabled) { customSpacing = false; onSpacing(mm) }
                    }
                }
                SetupChip(label = "Custom…", picked = customSpacing) { if (enabled) customSpacing = true }
            }
            if (enabled && customSpacing) {
                Box(Modifier.width(100.dp)) {
                    ValueField(initial = formatDimension(rulingMm), numeric = true) { raw ->
                        raw.replace(',', '.').trim().toDoubleOrNull()?.let { onSpacing(PageSetupSpecs.sanitizeRulingMm(it)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatesSection(isSolid: Boolean, selected: Stationery?, addCornellLayer: Boolean, onStationery: (Stationery) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isSolid) {
            for (kind in Stationery.entries.filter { it != Stationery.CORNELL }) {
                TemplateMiniTile(kind = kind, picked = kind == selected, onClick = { onStationery(kind) })
            }
            Spacer(Modifier.width(8.dp))
        }
        TemplateMiniTile(kind = Stationery.CORNELL, picked = addCornellLayer, onClick = { onStationery(Stationery.CORNELL) }, badge = "+ Layer")
    }
}

/** One group's heading, in the muted chrome ink the rest of the window uses. */
@Composable
internal fun SectionLabel(text: String) {
    Text(text, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
}

/** A wrapping row of chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

/** One choice of a segmented/chip group using the shared `chip` recipe (no underline). */
@Composable
internal fun SetupChip(label: String, picked: Boolean, onClick: () -> Unit) {
    DesktopTextAction(
        label, onClick, picked = picked, chip = true, showUnderline = false,
        minHeight = 28.dp, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    )
}
