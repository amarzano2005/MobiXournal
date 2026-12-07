@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mobixournal.desktop.shell
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.PanelButton
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Page
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.BackgroundRulings
import kotlin.math.abs

/** Which question the page-setup surface is answering. */
enum class PageSetupSection {
    /** What the sheet is: its paper style and ruling spacing. */
    PAPER,

    /**
     * How big **this** sheet is: a preset, any size, in either orientation — and, under it, the **defaults**
     * every new sheet is born on, as the tablet keeps them in the same page-format dialog.
     */
    FORMAT,
}

/** Points per millimetre — the unit the tablet's ruling chips use, written here because the app's own. */
internal object PageSetup {
    const val MM_PT: Double = 72.0 / 25.4

    /** The paper styles the window's painter draws, named as the `.xopp` values desktop understands. */
    val STYLES: List<Pair<String, String>> = listOf(
        "plain" to "Plain",
        "lined" to "Lined",
        "ruled" to "Ruled",
        "graph" to "Graph",
        "dotted" to "Dotted",
        "isograph" to "Isometric",
    )

    /** The ruling spacings the tablet offers, in millimetres. */
    val SPACING_MM: List<Double> = listOf(2.0, 3.0, 5.0, 7.0, 10.0)

    /** A common page size in points, portrait. */
    data class Preset(val label: String, val widthPt: Double, val heightPt: Double)

    /** The tablet's page-size presets (`PAGE_PRESETS`). */
    val PRESETS: List<Preset> = listOf(
        Preset("A4", 595.276, 841.89),
        Preset("A5", 419.528, 595.276),
        Preset("Letter", 612.0, 792.0),
        Preset("Legal", 612.0, 1008.0),
    )
}

/**
 * The shell's overlay for **page setup**, in the window's own glass: paper style, ruling spacing and
 * page format, applied to the page in view as one undo step each.
 *
 * It is the desktop half of the tablet's Pages ▸ Page background and Page format dialogs. The two
 * sections share one surface because they are the same question — *what is this sheet?* — and it floats
 * over the page (a transient surface, not a band) while the sheet behind it repaints with every tap.
 */
@Composable
internal fun BoxScope.PageSetupHost(state: DesktopShellState) {
    var lastSection by remember { mutableStateOf(PageSetupSection.PAPER) }
    val open = state.pageSetup
    SideEffect { if (open != null) lastSection = open }
    GlassPresence(visible = open != null) {
        val section = open ?: lastSection
        val tab = state.active ?: return@GlassPresence
        val page = remember(tab, tab.page, tab.document.edits) { state.activePage() } ?: return@GlassPresence
        Box(
            Modifier
                .fillMaxSize()
                // A question takes no stroke on the page behind it.
                .pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            PageSetupPanel(
                section = section,
                page = page,
                onStyle = state::setPageStyle,
                onSpacing = state::setPageSpacingMm,
                onSize = state::setPageSize,
                defaultSize = state.defaultPageSize,
                // The settings **state**, not the file: this is the value the menu and this section both
                // compose from, so picking a unit re-reads every measure at once (`DesktopSettingsState`).
                unit = state.prefs.pageSizeUnit,
                onUnit = state.prefs::pickPageSizeUnit,
                onSetDefault = state::setDefaultPageSize,
                onDone = { state.closePageSetup() },
            )
        }
    }
}

/** The panel itself: its title, the section's chips and the one button that closes it. */
@Composable
private fun PageSetupPanel(
    section: PageSetupSection,
    page: Page,
    onStyle: (String) -> Unit,
    onSpacing: (Double) -> Unit,
    onSize: (Double, Double) -> Unit,
    /** The size new sheets are born with — the format section's **Default** entry. */
    defaultSize: Pair<Double, Double>,
    /** The unit the format is read in, and stored in when a chip picks another (`DesktopSettings`). */
    unit: PageSizeUnit,
    onUnit: (PageSizeUnit) -> Unit,
    onSetDefault: (Double, Double) -> Unit,
    onDone: () -> Unit,
) {
    DesktopDialogFrame(
        title = if (section == PageSetupSection.PAPER) "Page background" else "Page format",
        width = DialogWidth.Standard,
        onDismiss = onDone,
        footer = {
            if (section == PageSetupSection.FORMAT) {
                // The tablet's own two answers, in the same order: store this sheet as the default, or
                // close the surface. Storing is a *setting*, not a page edit, so the page keeps its size
                // and the next new sheet is born with this one; the defaults themselves are the block at
                // the last line of the format section (`DefaultLine`).
                PanelButton(
                    label = "Set as default",
                    primary = false,
                    enabled = true,
                    onClick = { onSetDefault(page.width, page.height) },
                )
            }
            PanelButton(label = "Done", primary = true, enabled = true, onClick = onDone)
        },
    ) {
        AnimatedContent(
            targetState = section,
            transitionSpec = {
                fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(180, easing = FastOutSlowInEasing)) using null
            },
        ) { active ->
            if (active == PageSetupSection.PAPER) {
                PaperSection(page, onStyle, onSpacing)
            } else {
                FormatSection(page, onSize, defaultSize, unit, onUnit, onDefault = onSetDefault)
            }
        }
    }
}

/** Paper style and the ruling's spacing, both read from the live page so the chips say what is on it. */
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
    ChipRow {
        for ((value, label) in PageSetup.STYLES) {
            SetupChip(label = label, picked = solid.style == value, onClick = { onStyle(value) })
        }
    }
    SectionLabel("Rule spacing")
    val ruling = BackgroundRuling.parse(solid.config)
    val currentMm = BackgroundRulings.spacingPt(solid.style, ruling) / PageSetup.MM_PT
    ChipRow {
        for (mm in PageSetup.SPACING_MM) {
            SetupChip(
                label = "${mm.toInt()} mm",
                picked = abs(currentMm - mm) < 0.05,
                onClick = { onSpacing(mm) },
            )
        }
        Text(
            String.format(java.util.Locale.US, "%.1f mm", currentMm),
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.numeric,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
    if (solid.style == "plain") {
        Text(
            "Plain paper has no ruling to space.",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** One group's heading, in the muted chrome ink the rest of the window uses. */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        color = DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/** A wrapping row of chips: the six paper styles fit two rows in a 430 dp panel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

/**
 * One choice of a segmented group: a 4 dp control that wears the steel when it is the live one.
 *
 * It is a label that acts ([DesktopTextAction]) with its Ghost fill, so a chip and the row beside it share
 * the control corner of `docs/interface-contract.md` §3 instead of drawing a capsule no other control has.
 */
@Composable
internal fun SetupChip(label: String, picked: Boolean, onClick: () -> Unit) {
    DesktopTextAction(
        label,
        onClick,
        picked = picked,
        role = androidx.compose.ui.semantics.Role.Tab,
        ghostFill = true,
        minHeight = 28.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    )
}
