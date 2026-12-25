package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.Field
import com.mobixournal.desktop.tools.ValueField
import com.mobixournal.format.model.Page
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.decimalText
import java.util.Locale
import kotlin.math.abs

/** A dimension in the dialog's notation — [decimalText]'s one-decimal rule. */
internal fun formatDimension(value: Double): String = decimalText(value)

/** The smallest and largest sheet the fields accept, in points — 1 in to 200 in. */
private const val MIN_PAGE_PT = 72.0
private const val MAX_PAGE_PT = 14_400.0

/** Buffered format selector: presets, `Custom…`, and `W ⇄ H` numeric inputs in the active unit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FormatSection(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    customMode: Boolean,
    showHeading: Boolean = true,
    onSize: (Double, Double, Boolean) -> Unit,
) {
    val landscape = widthPt > heightPt
    if (showHeading) SectionLabel("Format")
    FlowRowChips {
        for (preset in PageSetup.PRESETS) {
            SetupChip(
                label = preset.label,
                picked = !customMode && matchesSize(widthPt, heightPt, preset.widthPt, preset.heightPt),
                onClick = {
                    if (landscape) onSize(preset.heightPt, preset.widthPt, false)
                    else onSize(preset.widthPt, preset.heightPt, false)
                },
            )
        }
        SetupChip(
            label = "Custom…",
            picked = customMode,
            onClick = { onSize(widthPt, heightPt, true) },
        )
    }

    if (customMode) {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(Modifier.weight(1f)) {
                DimensionField(
                    label = "Width (${unit.label})",
                    initial = formatDimension(unit.fromPt(widthPt)),
                    unit = unit,
                    onCommit = { pt -> pt.takeIf { it in MIN_PAGE_PT..MAX_PAGE_PT }?.let { onSize(it, heightPt, true) } },
                )
            }
            DesktopIconButton(
                description = "Swap width and height",
                onClick = { onSize(heightPt, widthPt, true) },
                size = 28.dp,
            ) {
                Canvas(Modifier.size(16.dp)) { drawChromeGlyph(ChromeGlyph.SWAP_HORIZ, DesktopTheme.inkSecondary) }
            }
            Box(Modifier.weight(1f)) {
                DimensionField(
                    label = "Height (${unit.label})",
                    initial = formatDimension(unit.fromPt(heightPt)),
                    unit = unit,
                    onCommit = { pt -> pt.takeIf { it in MIN_PAGE_PT..MAX_PAGE_PT }?.let { onSize(widthPt, it, true) } },
                )
            }
        }
    }
}

/** Legacy default-page summary row preserved for reference tests. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DefaultLine(
    page: Page,
    defaultSize: Pair<Double, Double>,
    onDefault: (Double, Double) -> Unit,
) {
    val width = defaultSize.first
    val height = defaultSize.second
    val landscape = width > height
    SectionLabel("Default for new pages")
    FlowRowChips {
        for (preset in PageSetup.PRESETS) {
            SetupChip(
                label = preset.label,
                picked = matchesSize(width, height, preset.widthPt, preset.heightPt),
                onClick = {
                    if (landscape) onDefault(preset.heightPt, preset.widthPt)
                    else onDefault(preset.widthPt, preset.heightPt)
                },
            )
        }
        SetupChip(
            label = "Use this size",
            picked = matchesSize(page.width, page.height, width, height),
            onClick = { onDefault(page.width, page.height) },
        )
    }
    Text(
        String.format(
            Locale.US,
            "New pages open at %.0f × %.0f pt (%.1f × %.1f mm); the page in view keeps its own size.",
            width, height, width / PageSetup.MM_PT, height / PageSetup.MM_PT,
        ),
        color = DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun DimensionField(
    label: String,
    initial: String,
    unit: PageSizeUnit,
    onCommit: (Double) -> Unit,
) {
    Field(label) {
        ValueField(
            initial = initial,
            numeric = true,
            onCommit = { entered ->
                entered.replace(',', '.').trim().toDoubleOrNull()
                    ?.takeIf { it > 0.0 && it.isFinite() }
                    ?.let(unit::toPt)
                    ?.let(onCommit)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowChips(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

/** A page size against a preset, in either orientation, with one point of slack. */
internal fun matchesSize(width: Double, height: Double, presetW: Double, presetH: Double): Boolean {
    fun near(a: Double, b: Double) = abs(a - b) <= 1.0
    return (near(width, presetW) && near(height, presetH)) ||
        (near(width, presetH) && near(height, presetW))
}
