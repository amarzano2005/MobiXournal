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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.drawPaper
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopCheckboxRow
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopGroupBox
import com.mobixournal.desktop.tools.DesktopSpinBox
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Page
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.BackgroundRulings
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeUnit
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
 * Compact Classic GTK3 **Page setup** modal dialog: recessed live preview beside intrinsic-width
 * Dimensions, Paper ruling tiles, Rule spacing spin box, square `4 dp` background swatches, and a
 * single-line Cornell notes overlay checkbox, committed as one undo step on **Apply**.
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
    var addCornellLayer by remember(page) { mutableStateOf(false) }
    var customMode by remember(page) {
        mutableStateOf(PageSetup.PRESETS.none { matchesSize(page.width, page.height, it.widthPt, it.heightPt) })
    }
    val isDefault = abs(widthPt - defaults.widthPt) <= 1.0 &&
        abs(heightPt - defaults.heightPt) <= 1.0 &&
        (solid == null || (style == defaults.style && (style == "plain" || abs(rulingMm - defaults.rulingMm) < 0.05) && colorArgb == defaults.colorArgb)) &&
        !addCornellLayer

    DesktopDialogFrame(
        title = "Page setup",
        width = DialogWidth.Studio,
        onDismiss = onDone,
        footer = {
            DesktopButton(label = "Use defaults", variant = DesktopButtonVariant.Secondary, enabled = !isDefault, onClick = {
                widthPt = defaults.widthPt
                heightPt = defaults.heightPt
                customMode = PageSetup.PRESETS.none { matchesSize(defaults.widthPt, defaults.heightPt, it.widthPt, it.heightPt) }
                addCornellLayer = false
                if (solid != null) {
                    style = defaults.style
                    rulingMm = defaults.rulingMm
                    colorArgb = defaults.colorArgb
                }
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
        PageSetupBody(
            widthPt = widthPt,
            heightPt = heightPt,
            draftBg = draftBg,
            solid = solid != null,
            style = style,
            rulingMm = rulingMm,
            colorArgb = colorArgb,
            unit = state.prefs.pageSizeUnit,
            customMode = customMode,
            addCornellLayer = addCornellLayer,
            onUnit = state.prefs::pickPageSizeUnit,
            onSize = { w, h, custom -> widthPt = w; heightPt = h; customMode = custom },
            onOrientation = { landscape ->
                val minDim = minOf(widthPt, heightPt)
                val maxDim = maxOf(widthPt, heightPt)
                widthPt = if (landscape) maxDim else minDim
                heightPt = if (landscape) minDim else maxDim
            },
            onStyle = { style = it },
            onSpacing = { rulingMm = it },
            onColor = { colorArgb = it },
            onPickCustomTint = { onPickCustomTint(colorArgb) { picked -> colorArgb = picked } },
            onCornell = { addCornellLayer = it },
        )
    }
}

@Composable
private fun PageSetupBody(
    widthPt: Double,
    heightPt: Double,
    draftBg: Background,
    solid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    unit: PageSizeUnit,
    customMode: Boolean,
    addCornellLayer: Boolean,
    onUnit: (PageSizeUnit) -> Unit,
    onSize: (Double, Double, Boolean) -> Unit,
    onOrientation: (Boolean) -> Unit,
    onStyle: (String) -> Unit,
    onSpacing: (Double) -> Unit,
    onColor: (Int) -> Unit,
    onPickCustomTint: () -> Unit,
    onCornell: (Boolean) -> Unit,
) {
    val scroll = rememberScrollState()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PagePreviewWell(
            widthPt = widthPt,
            heightPt = heightPt,
            background = draftBg,
            showCornellOverlay = addCornellLayer,
            unit = unit,
            wellHeight = 180.dp,
            onOrientation = onOrientation,
            modifier = Modifier.width(176.dp),
        )
        Column(
            Modifier.weight(1f).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DesktopGroupBox("Dimensions", itemSpacing = 8.dp) {
                FormatSection(
                    widthPt = widthPt,
                    heightPt = heightPt,
                    unit = unit,
                    customMode = customMode,
                    showUnitCombo = true,
                    spinWidth = 98.dp,
                    onUnit = onUnit,
                    onSize = onSize,
                )
            }
            DesktopGroupBox("Paper", itemSpacing = 8.dp) {
                PaperSection(
                    isSolid = solid,
                    style = style,
                    rulingMm = rulingMm,
                    colorArgb = colorArgb,
                    onStyle = onStyle,
                    onSpacing = onSpacing,
                    onColor = onColor,
                    onPickCustomTint = onPickCustomTint,
                )
            }
            DesktopCheckboxRow(
                label = "Add Cornell notes overlay layer",
                checked = addCornellLayer,
                onChange = onCornell,
            )
        }
    }
}

/** Shared recessed paper preview well with tabular dimensions and explicit Portrait/Landscape toggle. */
@Composable
internal fun PagePreviewWell(
    widthPt: Double,
    heightPt: Double,
    background: Background,
    showCornellOverlay: Boolean,
    unit: PageSizeUnit,
    wellHeight: Dp,
    onOrientation: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val landscape = widthPt > heightPt
    val preset = PageSetupSpecs.presetFor(widthPt, heightPt)?.name ?: "Custom"
    val orientation = if (landscape) "Landscape" else "Portrait"
    val colorArgb = (background as? Background.Solid)?.color ?: PageSetupSpecs.DEFAULT_COLOR
    val tint = PageSetupSpecs.tintForColor(colorArgb)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(wellHeight)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.panelField, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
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
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "${unit.print(widthPt)} × ${unit.print(heightPt)} ${unit.label}",
                color = DesktopTheme.ink,
                style = DesktopTheme.numeric,
                textAlign = TextAlign.Center,
            )
            Text(
                "$preset · $orientation",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                textAlign = TextAlign.Center,
            )
        }
        PageOrientationToggle(landscape = landscape, onSelect = onOrientation)
    }
}

/** Crisp `18 dp` square (`4 dp` corner) paper tint swatches with `+` custom swatch and active tint name. */
@Composable
internal fun PaperTintDots(colorArgb: Int, onSelect: (Int) -> Unit, onPickCustom: () -> Unit) {
    val opaque = colorArgb or 0xFF000000.toInt()
    val isCustom = PageSetupSpecs.TINTS.none { it.argb == opaque }
    val activeTint = PageSetupSpecs.tintForColor(opaque)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (tint in PageSetupSpecs.TINTS) {
            val active = opaque == tint.argb
            Box(
                Modifier
                    .size(18.dp)
                    .clip(DesktopTheme.controlShape)
                    .background(Color(tint.argb), DesktopTheme.controlShape)
                    .border(
                        if (active) 2.dp else 1.dp,
                        if (active) DesktopTheme.accent else DesktopTheme.borderStrong,
                        DesktopTheme.controlShape,
                    )
                    .semantics { contentDescription = "Paper tint ${tint.label}" }
                    .clickable(role = Role.RadioButton) { onSelect(tint.argb) },
            )
        }
        Box(
            Modifier
                .size(18.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (isCustom) Color(opaque) else DesktopTheme.control, DesktopTheme.controlShape)
                .border(
                    if (isCustom) 2.dp else 1.dp,
                    if (isCustom) DesktopTheme.accent else DesktopTheme.borderStrong,
                    DesktopTheme.controlShape,
                )
                .semantics { contentDescription = "Custom paper tint" }
                .clickable(role = Role.Button, onClick = onPickCustom),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(10.dp)) {
                drawChromeGlyph(
                    ChromeGlyph.ADD,
                    if (isCustom) Color(PageSetupSpecs.contrastingLineArgb(opaque)) else DesktopTheme.inkSecondary,
                )
            }
        }
        Spacer(Modifier.width(2.dp))
        Text(activeTint.label, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
    }
}

@Composable
private fun PaperSection(
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    onStyle: (String) -> Unit,
    onSpacing: (Double) -> Unit,
    onColor: (Int) -> Unit,
    onPickCustomTint: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!isSolid) {
            Text(
                "Paper ruling is unavailable on PDF or image backgrounds.",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.body,
            )
            return
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((value, label) in PageSetup.STYLES) {
                PaperPatternTile(
                    style = value,
                    label = label,
                    picked = style == value,
                    onClick = { onStyle(value) },
                    modifier = Modifier.weight(1f),
                    tintArgb = colorArgb,
                )
            }
        }
        val spacingEnabled = style != "plain"
        Row(
            Modifier.fillMaxWidth().alpha(if (spacingEnabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Rule spacing",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                modifier = Modifier.width(80.dp),
            )
            DesktopSpinBox(
                value = rulingMm,
                onValueChange = { onSpacing(PageSetupSpecs.sanitizeRulingMm(it)) },
                range = 1.0..25.0,
                step = 0.5,
                decimals = 1,
                suffix = "mm",
                enabled = spacingEnabled,
                modifier = Modifier.width(92.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Background",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                modifier = Modifier.width(80.dp),
            )
            PaperTintDots(colorArgb = colorArgb, onSelect = onColor, onPickCustom = onPickCustomTint)
        }
    }
}
