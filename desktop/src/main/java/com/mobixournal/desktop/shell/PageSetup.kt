@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mobixournal.desktop.shell

import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.drawPaper
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.PanelButton
import com.mobixournal.desktop.tools.bandDivider
import com.mobixournal.desktop.tools.BandEdge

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Page
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.BackgroundRulings
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.Stationery
import java.util.Locale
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
 * Unified **Page setup** overlay on desktop: live sheet preview, paper tint, format, orientation,
 * unit, custom dimensions, ruling style, spacing, and stationery templates in one modal.
 */
@Composable
internal fun BoxScope.PageSetupHost(state: DesktopShellState) {
    val open = state.pageSetup
    GlassPresence(visible = open != null) {
        val tab = state.active ?: return@GlassPresence
        val page = remember(tab, tab.page, tab.document.edits) { state.activePage() } ?: return@GlassPresence
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            PageSetupPanel(
                page = page,
                state = state,
                onDone = { state.closePageSetup() },
            )
        }
    }
}

@Composable
private fun PageSetupPanel(
    page: Page,
    state: DesktopShellState,
    onDone: () -> Unit,
) {
    val defaults = state.prefs.pageDefaults
    val solid = page.background as? Background.Solid
    val currentMm = solid?.let {
        BackgroundRulings.spacingPt(it.style, BackgroundRuling.parse(it.config)) / PageSetup.MM_PT
    } ?: defaults.rulingMm
    val isDefault = abs(page.width - defaults.widthPt) <= 1.0 &&
        abs(page.height - defaults.heightPt) <= 1.0 &&
        (solid == null || (solid.style == defaults.style &&
            (solid.style == "plain" || abs(currentMm - defaults.rulingMm) < 0.05) &&
            solid.color == defaults.colorArgb))

    DesktopDialogFrame(
        title = "Page setup",
        width = DialogWidth.Studio,
        onDismiss = onDone,
        footer = {
            PanelButton(
                label = "Use defaults",
                primary = false,
                enabled = !isDefault,
                onClick = {
                    state.pageSetupState.applyDefaults(
                        defaults.widthPt,
                        defaults.heightPt,
                        defaults.style,
                        defaults.rulingMm,
                        defaults.colorArgb,
                    )
                },
            )
            PanelButton(
                label = "Save as default",
                primary = false,
                enabled = !isDefault,
                onClick = {
                    defaults.setSize(page.width, page.height)
                    if (solid != null) defaults.setBackground(solid.style, currentMm, solid.color)
                },
            )
            Spacer(Modifier.weight(1f))
            PanelButton(label = "Done", primary = true, enabled = true, onClick = onDone)
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PageSetupPreviewColumn(
                page = page,
                unit = state.prefs.pageSizeUnit,
                onRotate = { state.setPageSize(page.height, page.width) },
                onColor = state.pageSetupState::setColor,
                modifier = Modifier.width(204.dp),
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FormatSection(
                    page = page,
                    onSize = state::setPageSize,
                    defaultSize = defaults.widthPt to defaults.heightPt,
                    unit = state.prefs.pageSizeUnit,
                    onUnit = state.prefs::pickPageSizeUnit,
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
                PaperSection(
                    page = page,
                    onStyle = state::setPageStyle,
                    onSpacing = state::setPageSpacingMm,
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
                TemplatesSection(onStationery = state.pageSetupState::applyStationery)
            }
        }
    }
}

@Composable
private fun PageSetupPreviewColumn(
    page: Page,
    unit: PageSizeUnit,
    onRotate: () -> Unit,
    onColor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val solid = page.background as? Background.Solid
    val preset = PageSetupSpecs.presetFor(page.width, page.height)?.name ?: "Custom"
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .background(DesktopTheme.glass, DesktopTheme.surfaceShape)
                .border(1.dp, DesktopTheme.hairline, DesktopTheme.surfaceShape)
                .clickable(role = Role.Button, onClick = onRotate)
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val ratio = (page.width / page.height).toFloat().coerceIn(0.25f, 4f)
                val maxW = size.width
                val maxH = size.height
                val drawW = if (maxW / maxH > ratio) maxH * ratio else maxW
                val drawH = drawW / ratio
                val scale = (drawW / page.width).toFloat()
                translate(left = (maxW - drawW) / 2f, top = (maxH - drawH) / 2f) {
                    drawPaper(page.background, page.width, page.height, scale, Size(drawW, drawH))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "$preset · ${unit.print(page.width)} × ${unit.print(page.height)} ${unit.label}",
            color = DesktopTheme.inkSecondary,
            style = DesktopTheme.numeric,
            textAlign = TextAlign.Center,
        )
        if (solid != null) {
            Spacer(Modifier.height(10.dp))
            SectionLabel("Paper tint")
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                for (tint in PageSetupSpecs.TINTS) {
                    val active = solid.color == tint.argb
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(tint.argb))
                            .border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) DesktopTheme.accent else DesktopTheme.borderStrong,
                                shape = CircleShape,
                            )
                            .semantics { contentDescription = tint.label }
                            .clickable(role = Role.RadioButton) { onColor(tint.argb) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PaperSection(page: Page, onStyle: (String) -> Unit, onSpacing: (Double) -> Unit) {
    val solid = page.background as? Background.Solid
    if (solid == null) {
        Text(
            "This page's background is a picture or a PDF, so it has no paper to restyle.",
            color = DesktopTheme.inkSecondary,
            style = DesktopTheme.body,
        )
        return
    }
    SectionLabel("Paper")
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((value, label) in PageSetup.STYLES) {
            PaperPatternTile(
                style = value,
                label = label,
                picked = solid.style == value,
                onClick = { onStyle(value) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    val ruling = BackgroundRuling.parse(solid.config)
    val currentMm = BackgroundRulings.spacingPt(solid.style, ruling) / PageSetup.MM_PT
    if (solid.style != "plain") {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Spacing", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            for (mm in PageSetup.SPACING_MM) {
                SetupChip(
                    label = "${mm.toInt()} mm",
                    picked = abs(currentMm - mm) < 0.05,
                    onClick = { onSpacing(mm) },
                )
            }
            if (PageSetup.SPACING_MM.none { abs(currentMm - it) < 0.05 }) {
                Text(
                    String.format(Locale.US, "%.1f mm", currentMm),
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.numeric,
                )
            }
        }
    }
}

@Composable
private fun TemplatesSection(onStationery: (Stationery) -> Unit) {
    SectionLabel("Templates")
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (kind in Stationery.entries) {
            TemplateMiniTile(
                kind = kind,
                picked = false,
                onClick = { onStationery(kind) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** One group's heading, in the muted chrome ink the rest of the window uses. */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        color = DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

/** A wrapping row of chips: the six paper styles fit two rows cleanly. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

/** One choice of a segmented/chip group using the shared `chip` recipe (no underline). */
@Composable
internal fun SetupChip(label: String, picked: Boolean, onClick: () -> Unit) {
    DesktopTextAction(
        label,
        onClick,
        picked = picked,
        chip = true,
        showUnderline = false,
        minHeight = 28.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    )
}
