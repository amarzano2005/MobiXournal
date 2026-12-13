@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mobixournal.desktop.settings

import com.mobixournal.desktop.sheet.drawPaper
import com.mobixournal.desktop.shell.PaperPatternTile
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.Field
import com.mobixournal.desktop.tools.ValueField
import com.mobixournal.format.model.Background
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.decimalText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Live **Default sheet** studio inside Settings ▸ Canvas, aligned with mobile's `PageSheetStudio`:
 * shows a live sheet preview alongside preset size, orientation, unit, paper style, spacing,
 * paper tint, and quick-size step controls.
 */
@Composable
internal fun DefaultSheetSettingsStudio(policy: DesktopSettingsState) {
    val d = policy.pageDefaults
    val unit = policy.pageSizeUnit
    SettingsGroup("Default sheet") {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            StudioPreviewColumn(d = d, unit = unit, modifier = Modifier.width(156.dp))
            StudioControlsColumn(policy = policy, d = d, unit = unit, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun StudioPreviewColumn(
    d: DesktopPageDefaultsState,
    unit: PageSizeUnit,
    modifier: Modifier = Modifier,
) {
    val landscape = d.widthPt > d.heightPt
    val preset = PageSetupSpecs.presetFor(d.widthPt, d.heightPt)?.name ?: "Custom"
    val bg = Background.Solid(
        style = d.style,
        color = d.colorArgb,
        config = PageSetupSpecs.rulingConfig(d.style, d.rulingMm),
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(172.dp)
                .background(DesktopTheme.glass, DesktopTheme.surfaceShape)
                .border(1.dp, DesktopTheme.hairline, DesktopTheme.surfaceShape)
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val ratio = (d.widthPt / d.heightPt).toFloat().coerceIn(0.25f, 4f)
                val maxW = size.width
                val maxH = size.height
                val drawW = if (maxW / maxH > ratio) maxH * ratio else maxW
                val drawH = drawW / ratio
                val scale = (drawW / d.widthPt).toFloat()
                translate(left = (maxW - drawW) / 2f, top = (maxH - drawH) / 2f) {
                    drawPaper(bg, d.widthPt, d.heightPt, scale, Size(drawW, drawH))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "$preset · ${unit.print(d.widthPt)} × ${unit.print(d.heightPt)} ${unit.label} · " +
                if (landscape) "Landscape" else "Portrait",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.numeric,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StudioControlsColumn(
    policy: DesktopSettingsState,
    d: DesktopPageDefaultsState,
    unit: PageSizeUnit,
    modifier: Modifier = Modifier,
) {
    val landscape = d.widthPt > d.heightPt
    val isPreset = PageSetupSpecs.presetFor(d.widthPt, d.heightPt) != null
    var customMode by remember(d.widthPt, d.heightPt) { mutableStateOf(!isPreset) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioLabel("Format")
        StudioChips {
            for (preset in PageSetupSpecs.PRESETS) {
                StudioChip(
                    label = preset.name,
                    picked = !customMode && PageSetupSpecs.matchesSize(d.widthPt, d.heightPt, preset.widthPt, preset.heightPt),
                    onClick = {
                        customMode = false
                        if (landscape) d.setSize(preset.heightPt, preset.widthPt)
                        else d.setSize(preset.widthPt, preset.heightPt)
                    },
                )
            }
            StudioChip("Custom…", customMode) { customMode = true }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioChip("Portrait", !landscape) { if (landscape) d.setSize(d.heightPt, d.widthPt) }
                StudioChip("Landscape", landscape) { if (!landscape) d.setSize(d.heightPt, d.widthPt) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (u in PageSizeUnit.entries) {
                    StudioChip(u.label, unit == u) { policy.pickPageSizeUnit(u) }
                }
            }
        }
        if (customMode) {
            StudioCustomSizeFields(d = d, unit = unit)
        }

        StudioLabel("Paper")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((value, label) in PageSetupSpecs.STYLES) {
                PaperPatternTile(
                    style = value,
                    label = label,
                    picked = d.style == value,
                    onClick = { d.setBackground(value, d.rulingMm, d.colorArgb) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (d.style != "plain") {
            StudioChips {
                for (mm in PageSetupSpecs.RULING_SPACINGS_MM) {
                    StudioChip("${mm.toInt()} mm", abs(d.rulingMm - mm) < 0.05) {
                        d.setBackground(d.style, mm, d.colorArgb)
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioLabel("Paper tint")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (tint in PageSetupSpecs.TINTS) {
                        val active = d.colorArgb == tint.argb
                        Box(
                            Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(tint.argb))
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) DesktopTheme.accent else DesktopTheme.borderStrong,
                                    shape = CircleShape,
                                )
                                .semantics { contentDescription = tint.label }
                                .clickable(role = Role.RadioButton) { d.setBackground(d.style, d.rulingMm, tint.argb) },
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioLabel("Quick-size step")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (step in PageSetupSpecs.QUICK_RESIZE_STEPS_MM) {
                        StudioChip("${step.toInt()} mm", abs(d.stepMm - step) < 0.1) { d.pickStepMm(step) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioCustomSizeFields(d: DesktopPageDefaultsState, unit: PageSizeUnit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            Field("Width (${unit.label})") {
                ValueField(
                    initial = decimalText(unit.fromPt(d.widthPt)),
                    numeric = true,
                    onCommit = { raw ->
                        raw.replace(',', '.').trim().toDoubleOrNull()
                            ?.let(unit::toPt)?.takeIf { it in 72.0..14_400.0 }?.let { d.setSize(it, d.heightPt) }
                    },
                )
            }
        }
        Box(Modifier.weight(1f)) {
            Field("Height (${unit.label})") {
                ValueField(
                    initial = decimalText(unit.fromPt(d.heightPt)),
                    numeric = true,
                    onCommit = { raw ->
                        raw.replace(',', '.').trim().toDoubleOrNull()
                            ?.let(unit::toPt)?.takeIf { it in 72.0..14_400.0 }?.let { d.setSize(d.widthPt, it) }
                    },
                )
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
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

@Composable
private fun StudioChip(label: String, picked: Boolean, onClick: () -> Unit) {
    DesktopTextAction(
        label,
        onClick,
        picked = picked,
        chip = true,
        showUnderline = false,
        minHeight = 26.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    )
}
