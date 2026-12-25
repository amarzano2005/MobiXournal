@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mobixournal.desktop.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.sheet.drawPaper
import com.mobixournal.desktop.shell.PaperPatternTile
import com.mobixournal.desktop.shell.PaperTintDots
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.Field
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.ValueField
import com.mobixournal.format.model.Background
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.decimalText
import kotlin.math.abs

/**
 * Open, borderless **Default sheet** studio inside Settings ▸ Page, aligned with Android's
 * `PageSheetStudio`: floating preview stage, tinted paper tiles, discrete rule spacing chips,
 * quick-size step chips, and an outlined danger `Restore to defaults` footer.
 */
@Composable
internal fun DefaultSheetSettingsStudio(policy: DesktopSettingsState) {
    val d = policy.pageDefaults
    val unit = policy.pageSizeUnit
    var pickingTint by remember { mutableStateOf(false) }
    var resetCounter by remember { mutableStateOf(0) }
    val first = PageSetupSpecs.PRESETS.first()
    val atDefaults = abs(d.widthPt - first.widthPt) <= 1.0 &&
        abs(d.heightPt - first.heightPt) <= 1.0 &&
        d.style == PageSetupSpecs.DEFAULT_STYLE &&
        abs(d.rulingMm - PageSetupSpecs.DEFAULT_RULING_MM) < 0.05 &&
        d.colorArgb == PageSetupSpecs.DEFAULT_COLOR &&
        abs(d.stepMm - PageSizeStep.DEFAULT_MM) < 0.05 &&
        unit == PageSizeUnit.MM

    SettingsGroup("Default sheet") {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                StudioPreviewColumn(
                    d = d,
                    unit = unit,
                    onUnit = policy::pickPageSizeUnit,
                    onRotate = { d.setSize(d.heightPt, d.widthPt) },
                    onPickCustomTint = { pickingTint = true },
                    modifier = Modifier.width(204.dp),
                )
                StudioControlsColumn(d = d, unit = unit, resetKey = resetCounter, modifier = Modifier.weight(1f))
            }
            SettingsResetFooter(enabled = !atDefaults) {
                d.reset()
                policy.pickPageSizeUnit(PageSizeUnit.MM)
                resetCounter++
            }
        }
    }
    if (pickingTint) {
        GlassPopup(
            popupPositionProvider = CenteredPopupProvider,
            onDismissRequest = { pickingTint = false },
            properties = PopupProperties(focusable = true),
        ) {
            ColourPickerPanel(
                title = "Paper tint",
                initial = d.colorArgb,
                onSet = { picked -> pickingTint = false; d.setBackground(d.style, d.rulingMm, picked) },
                onCancel = { pickingTint = false },
            )
        }
    }
}

private object CenteredPopupProvider : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        IntOffset(
            x = ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0),
            y = ((windowSize.height - popupContentSize.height) / 2).coerceAtLeast(0),
        )
}

@Composable
private fun StudioPreviewColumn(
    d: DesktopPageDefaultsState,
    unit: PageSizeUnit,
    onUnit: (PageSizeUnit) -> Unit,
    onRotate: () -> Unit,
    onPickCustomTint: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val orientation = if (d.widthPt > d.heightPt) "Landscape" else "Portrait"
    val preset = PageSetupSpecs.presetFor(d.widthPt, d.heightPt)?.name ?: "Custom"
    val bg = Background.Solid(color = d.colorArgb, style = d.style, config = PageSetupSpecs.rulingConfig(d.style, d.rulingMm))
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(176.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                val ratio = (d.widthPt / d.heightPt).toFloat().coerceIn(0.25f, 4f)
                val drawW = if (size.width / size.height > ratio) size.height * ratio else size.width
                val drawH = drawW / ratio
                val scale = (drawW / d.widthPt).toFloat()
                translate(left = (size.width - drawW) / 2f, top = (size.height - drawH) / 2f) {
                    drawPaper(bg, d.widthPt, d.heightPt, scale, Size(drawW, drawH))
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(2.dp)) {
                DesktopIconButton(description = "Rotate orientation", onClick = onRotate, size = 30.dp) {
                    Canvas(Modifier.size(15.dp)) { drawChromeGlyph(ChromeGlyph.LOOP, DesktopTheme.ink) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("${unit.print(d.widthPt)} × ${unit.print(d.heightPt)} ${unit.label}", color = DesktopTheme.ink, style = DesktopTheme.numeric, textAlign = TextAlign.Center)
        Text("$preset · $orientation", color = DesktopTheme.inkMuted, style = DesktopTheme.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (u in PageSizeUnit.entries) StudioChip(u.label, unit == u) { onUnit(u) }
        }
        Spacer(Modifier.height(10.dp))
        PaperTintDots(colorArgb = d.colorArgb, onSelect = { d.setBackground(d.style, d.rulingMm, it) }, onPickCustom = onPickCustomTint)
    }
}

@Composable
private fun StudioControlsColumn(
    d: DesktopPageDefaultsState,
    unit: PageSizeUnit,
    resetKey: Int,
    modifier: Modifier = Modifier,
) {
    val landscape = d.widthPt > d.heightPt
    val isPreset = PageSetupSpecs.presetFor(d.widthPt, d.heightPt) != null
    var customMode by remember(resetKey) { mutableStateOf(!isPreset) }
    val isSpacingPreset = PageSetupSpecs.RULING_SPACINGS_MM.any { abs(d.rulingMm - it) < 0.05 }
    var customSpacing by remember(resetKey) { mutableStateOf(!isSpacingPreset) }
    val isStepPreset = PageSetupSpecs.QUICK_RESIZE_STEPS_MM.any { abs(d.stepMm - it) < 0.1 }
    var customStep by remember(resetKey) { mutableStateOf(!isStepPreset) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StudioLabel("Format")
        StudioChips {
            for (preset in PageSetupSpecs.PRESETS) {
                StudioChip(preset.name, !customMode && PageSetupSpecs.matchesSize(d.widthPt, d.heightPt, preset.widthPt, preset.heightPt)) {
                    customMode = false
                    if (landscape) d.setSize(preset.heightPt, preset.widthPt) else d.setSize(preset.widthPt, preset.heightPt)
                }
            }
            StudioChip("Custom…", customMode) { customMode = true }
        }
        if (customMode) StudioCustomSizeFields(d, unit)

        StudioLabel("Paper")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((value, label) in PageSetupSpecs.STYLES) {
                PaperPatternTile(style = value, label = label, picked = d.style == value, onClick = { d.setBackground(value, d.rulingMm, d.colorArgb) }, modifier = Modifier.weight(1f), tintArgb = d.colorArgb)
            }
        }
        val spacingEnabled = d.style != "plain"
        Column(Modifier.fillMaxWidth().alpha(if (spacingEnabled) 1f else 0.42f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            StudioLabel("Rule spacing")
            StudioChips {
                for (mm in PageSetupSpecs.RULING_SPACINGS_MM) {
                    StudioChip("${mm.toInt()} mm", !customSpacing && abs(d.rulingMm - mm) < 0.05) {
                        if (spacingEnabled) { customSpacing = false; d.setBackground(d.style, mm, d.colorArgb) }
                    }
                }
                StudioChip("Custom…", customSpacing) { if (spacingEnabled) customSpacing = true }
            }
            if (spacingEnabled && customSpacing) {
                Box(Modifier.width(100.dp)) {
                    ValueField(decimalText(d.rulingMm), numeric = true) { raw ->
                        raw.replace(',', '.').trim().toDoubleOrNull()?.let { d.setBackground(d.style, PageSetupSpecs.sanitizeRulingMm(it), d.colorArgb) }
                    }
                }
            }
        }

        StudioLabel("Quick-size step")
        StudioChips {
            for (step in PageSetupSpecs.QUICK_RESIZE_STEPS_MM) {
                StudioChip("${step.toInt()} mm", !customStep && abs(d.stepMm - step) < 0.1) { customStep = false; d.pickStepMm(step) }
            }
            StudioChip("Custom…", customStep) { customStep = true }
        }
        if (customStep) {
            Box(Modifier.width(100.dp)) {
                ValueField(decimalText(d.stepMm), numeric = true) { raw ->
                    raw.replace(',', '.').trim().toDoubleOrNull()?.let { d.pickStepMm(PageSizeStep.clampMm(it)) }
                }
            }
        }
    }
}

@Composable
private fun StudioCustomSizeFields(d: DesktopPageDefaultsState, unit: PageSizeUnit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) {
            Field("Width (${unit.label})") {
                ValueField(decimalText(unit.fromPt(d.widthPt)), numeric = true) { raw ->
                    raw.replace(',', '.').trim().toDoubleOrNull()?.let(unit::toPt)?.takeIf { it in 72.0..14_400.0 }?.let { d.setSize(it, d.heightPt) }
                }
            }
        }
        DesktopIconButton(description = "Swap width and height", onClick = { d.setSize(d.heightPt, d.widthPt) }, size = 28.dp) {
            Canvas(Modifier.size(16.dp)) { drawChromeGlyph(ChromeGlyph.SWAP_HORIZ, DesktopTheme.inkSecondary) }
        }
        Box(Modifier.weight(1f)) {
            Field("Height (${unit.label})") {
                ValueField(decimalText(unit.fromPt(d.heightPt)), numeric = true) { raw ->
                    raw.replace(',', '.').trim().toDoubleOrNull()?.let(unit::toPt)?.takeIf { it in 72.0..14_400.0 }?.let { d.setSize(d.widthPt, it) }
                }
            }
        }
    }
}

@Composable
private fun StudioLabel(text: String) {
    Text(text, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
}

@Composable
private fun StudioChips(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

@Composable
private fun StudioChip(label: String, picked: Boolean, onClick: () -> Unit) {
    DesktopTextAction(
        label, onClick, picked = picked, chip = true, showUnderline = false,
        minHeight = 26.dp, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    )
}
