package com.mobixournal.desktop.tools
import com.mobixournal.desktop.shell.cancelPlacement
import com.mobixournal.desktop.shell.confirmPlacement
import com.mobixournal.desktop.sheet.label
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.glyph
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.sheet.LivingTarget
import com.mobixournal.desktop.sheet.attachedLivingEditor
import com.mobixournal.desktop.sheet.livingSummary
import com.mobixournal.desktop.sheet.livingTarget
import com.mobixournal.desktop.sheet.plotWithEquation
import com.mobixournal.desktop.sheet.plotWithoutEquation
import com.mobixournal.desktop.sheet.textSummary
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.Header

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.CircuitLabelSide
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.PlotInfoSide
import com.mobixournal.format.model.PlotShading
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.PlotCurve
import com.mobixournal.render.PlotElementFactory
import com.mobixournal.render.SelectionOps
import com.mobixournal.render.TableElementFactory

/**
 * The **inspector lane**: the right-hand column that edits the living element a selection names, asks a
 * placement's questions, and says what is selected when nothing is being edited.
 *
 * It is a lane, not a dialog (`docs/interface-contract.md`): a resizable column beside the page, so
 * nothing is ever laid over the sheet and the page keeps the rectangle that is left. [DesktopWorkspace]
 * puts it in the row, which is what makes that true mechanically — the lane takes width, the canvas takes
 * the remainder, and no glass floats on the ink.
 *
 * It appears **only while there is something to edit** — a placement asking its values, or an element opened
 * with the pencil — and never for a selection alone: the page is what a selection is about, and an empty
 * column of labels about it is width the sheet could have had. One frame serves both moments, in three
 * parts — the header that says which element this is, the cards that hold its fields, and the footer that
 * holds the action: Cancel and Place for a placement, Done for a text box being typed, Close for an element
 * that is already written as it is edited.
 *
 * The sections only offer **fields the model carries**: a value the file would drop is a lie about the
 * document (`docs/mobix-elements.md`). Every commit is one [DesktopShellState.commitLiving] — one edit, one
 * `Ctrl+Z` — and an unchanged value writes nothing at all.
 */
@Composable
internal fun InspectorLane(
    state: DesktopShellState,
    tab: DesktopTab,
    modifier: Modifier = Modifier,
) {
    val pending = state.pendingPlacement
    // An editor belongs to **the element it was opened on**: the moment the selection names something else
    // (or nothing at all) there is no element being edited, so the lane goes. Without this rule the column
    // stayed up after the user had moved on to another element or to empty paper, reading as a permanent
    // panel rather than as the open editor it is.
    val editing = attachedLivingEditor(tab, state.editingLiving)
    val live = editing?.let { livingTarget(tab, it) }
    LaunchedEffect(editing, tab.key, tab.page) {
        if (state.editingLiving != null && editing == null) state.closeLivingEditor()
    }
    // A text box **being typed** owns the lane too, and for the same reason: it has a face, a size and an
    // ink, and the moment to set them is while the words are being written. It comes first, so opening the
    // field opens the panel and committing it closes both — one gesture, no hunting for the box afterwards.
    val drafting = state.textBox.box?.takeIf { it.tabKey == tab.key && it.page == tab.page }
    // Nothing to edit, nothing to draw: a selection alone is the bar's business, not this column's.
    val open = pending != null || drafting != null || live != null
    val lastTarget = rememberClosingValue(if (open) Triple(pending, drafting, live) else null)
    val commitBox = { state.textBox.commit(tab, state::edited) }

    AnimatedVisibility(
        visible = open,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(110)),
    ) {
        val (shownPending, shownDrafting, shownLive) = lastTarget ?: return@AnimatedVisibility
        InspectorFrame(state.prefs.inspectorSizing, modifier) {
            LaneHeader(
                title = shownPending?.let { "New ${it.slot.label().lowercase()}" }
                    ?: shownDrafting?.let { "Text" }
                    ?: shownLive?.family?.title.orEmpty(),
                summary = shownPending?.summary()
                    ?: shownDrafting?.let { textSummary(it.element()) }
                    ?: shownLive?.let { livingSummary(it) },
                onClose = when {
                    shownPending != null -> ({ state.cancelPlacement() })
                    shownDrafting != null -> commitBox
                    else -> ({ state.closeLivingEditor() })
                },
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
            ) {
                when {
                    shownPending != null -> PlacementBody(shownPending, state.shapeInk)
                    // The draft's own element is what the controls read and write: a restyle here changes
                    // what the commit will write, and the field above follows it as it is typed.
                    shownDrafting != null -> TextBody(shownDrafting.element()) { edited ->
                        if (edited is TextElement) state.textBox.restyle(edited)
                    }
                    shownLive != null -> EditorBody(shownLive, tab) { element -> state.commitLiving(element) }
                    else -> Unit
                }
            }
            LaneFooter {
                when {
                    shownPending != null -> {
                        // The lane's answers close on the right, in the order every dialog in the window uses:
                        // the ordinary answer first, the commit last.
                        InspectorButton("Cancel", primary = false, enabled = true, onClick = { state.cancelPlacement() })
                        InspectorButton("Place", primary = true, enabled = shownPending.ready, onClick = { state.confirmPlacement() })
                    }
                    // A box being typed is finished by the same answer the field's `Esc` gives: it is written.
                    shownDrafting != null -> InspectorButton("Done", primary = true, enabled = true, onClick = commitBox)
                    // Written as it is edited: the answer is Close, never a primary Done that promises a save.
                    else -> InspectorButton("Close", primary = false, enabled = true, onClick = { state.closeLivingEditor() })
                }
            }
        }
    }
}

// --- the placement question --------------------------------------------------------------------

/** The question a living slot asks before its element exists, in the lane's own cards. */
@Composable
private fun PlacementBody(pending: PendingPlacement, shapeInk: DesktopInk) {
    when (pending.slot) {
        LivingSlot.PLOT -> PlotQuestion(pending, shapeInk)
        LivingSlot.TABLE -> TableQuestion(pending)
        // A component's part was the palette's question, so a circuit never reaches this card.
        LivingSlot.CIRCUIT -> SectionCard("Component", divider = false) { Readout("part", pending.slot.label()) }
        LivingSlot.MATH -> MathQuestion(pending)
    }
}

/**
 * A formula's question: its source, its flavour, and the formula itself, typeset while it is typed.
 *
 * The source field writes on every keystroke (nothing of a pending question is on the page yet), which is
 * what lets the preview follow the typing; **Place** is the only edit. Typst is a switch rather than a
 * second field, because the block carries one source and one flavour — the same model the tablet writes.
 */
@Composable
private fun MathQuestion(pending: PendingPlacement) {
    SectionCard("Preview", divider = false) {
        MathQuestionPreview(pending)
    }
    SectionCard("Formula") {
        ValueField(
            initial = pending.mathSource,
            multiline = true,
            onDraft = { text -> pending.mathSource = text },
            onCommit = { text -> pending.mathSource = text },
        )
        SwitchRow("Typst", pending.typst) { typst -> pending.typst = typst }
    }
}

/**
 * The graph dialog's questions: one row per equation, the domain, the flags — and the graph itself, drawn
 * while the answers are typed.
 *
 * The equations are a **list**, as on the tablet: a graph may carry several curves, and a card with a single
 * `f(x)` was why a second equation could not be inserted at all. Every field writes as it is typed (nothing
 * of a pending question is on the page yet), which is what lets the preview follow the keystrokes.
 */
@Composable
private fun PlotQuestion(pending: PendingPlacement, shapeInk: DesktopInk) {
    LaunchedEffect(shapeInk.colour) { pending.syncDefaultColour(shapeInk.colour) }
    SectionCard("Preview", divider = false) { PlotQuestionPreview(pending, shapeInk) }
    SectionCard("Equations") {
        for (index in pending.formulas.indices) {
            EquationRow(
                label = if (index == 0) "f(x)" else "f${index + 1}(x)",
                source = pending.formulas[index],
                colour = pending.formulaColours.getOrNull(index) ?: 0,
                removable = pending.formulas.size > 1,
                onDraft = { text -> pending.formulas[index] = text },
                onColour = { picked -> pending.setFormulaColour(index, picked) },
                onRemove = { pending.removeFormula(index) },
            )
        }
        Spacer(Modifier.height(LANE_ROW_GAP))
        InspectorButton(
            label = "+ Add equation",
            primary = false,
            enabled = pending.formulas.size < MAX_EQUATIONS,
            onClick = { pending.addFormula() },
        )
    }
    SectionCard("Domain") {
        LanePair(
            left = {
                Field("x from") {
                    ValueField(pending.xMin, numeric = true, onDraft = { pending.xMin = it }, onCommit = {})
                }
            },
            right = {
                Field("x to") {
                    ValueField(pending.xMax, numeric = true, onDraft = { pending.xMax = it }, onCommit = {})
                }
            },
        )
        if (pending.domain == null) {
            Text("x to must be greater than x from", color = DesktopTheme.danger, style = DesktopTheme.label)
        }
    }
    SectionCard("Display") {
        SwitchRow("Critical points", pending.showCriticalPoints) { pending.showCriticalPoints = it }
        SwitchRow("Derivative", pending.includeDerivative) { pending.includeDerivative = it }
        SwitchRow("Summary", pending.includeSummary) { pending.includeSummary = it }
        // Which side the report goes on — the tablet's four answers, in the same words. It only means
        // something while there is a report, so the row appears with the switch that makes one.
        if (pending.includeSummary) {
            ReportSideChoice(pending.infoSide) { pending.infoSide = it }
        }
        SwitchRow("Shade integral", pending.shade) { pending.shade = it }
        if (pending.shade) {
            LanePair(
                left = {
                    Field("shade from") {
                        ValueField(
                            pending.shadeFrom,
                            numeric = true,
                            onDraft = { pending.shadeFrom = it },
                            onCommit = {},
                        )
                    }
                },
                right = {
                    Field("shade to") {
                        ValueField(
                            pending.shadeTo,
                            numeric = true,
                            onDraft = { pending.shadeTo = it },
                            onCommit = {},
                        )
                    }
                },
            )
        }
    }
}

/**
 * The four sides a report may be written on, as the window's [ChoiceField] select.
 *
 * The words come from [PlotInfoSide.label] — the same ones the tablet prints — so the two shells cannot end
 * up calling one side two things.
 */
@Composable
private fun ReportSideChoice(picked: PlotInfoSide, onPick: (PlotInfoSide) -> Unit) {
    ChoiceField(
        label = "Report side",
        options = PlotInfoSide.entries,
        picked = picked,
        optionLabel = { it.label },
        onPick = onPick,
    )
}

/** How many equations the card offers before its Add button greys out — `PendingPlacement`'s own cap. */
private const val MAX_EQUATIONS = 6

/** The table's questions: how many columns and rows, and whether the first row is a header. */
@Composable
private fun TableQuestion(pending: PendingPlacement) {
    SectionCard("Grid", divider = false) {
        LanePair(
            left = {
                NumberField("columns", pending.columns.toDouble()) { value ->
                    pending.columns = value.toInt().coerceIn(1, 30)
                }
            },
            right = {
                NumberField("rows", pending.rows.toDouble()) { value ->
                    pending.rows = value.toInt().coerceIn(1, 200)
                }
            },
        )
        SwitchRow("Header row", pending.header) { pending.header = it }
    }
}

// --- the five editors --------------------------------------------------------------------------

/** The editor of one element, dispatched by family — the lane's body once the element exists. */
@Composable
private fun EditorBody(
    live: LivingTarget,
    tab: com.mobixournal.desktop.shell.DesktopTab? = null,
    commit: (Element) -> Unit,
) {
    when (live.family) {
        LivingFamily.PLOT -> PlotBody(live.element as PlotElement, commit)
        LivingFamily.TABLE -> TableBody(live.element as TableElement, commit)
        LivingFamily.SHAPE -> ShapeBody(live.element as ParametricShapeElement, commit)
        LivingFamily.CIRCUIT -> CircuitBody(live.element as CircuitElement, commit)
        LivingFamily.MATH -> MathBody(live.element as MathBlockElement, commit)
        LivingFamily.TEXT -> TextBody(live.element as TextElement, commit)
        LivingFamily.SPLINE -> SplineBody(live.element as com.mobixournal.format.model.SplineElement, tab, commit)
    }
}

@Composable
private fun PlotBody(plot: PlotElement, commit: (Element) -> Unit) {
    val curve = plot.curves.firstOrNull()
    // The graph the equations draw, in the lane, while they are edited: the placement card's own preview,
    // for the element that already exists. Without it an equation was committed blind and the only way to
    // see what it drew was to close the lane and look at the sheet.
    SectionCard("Preview", divider = false) {
        PlotInkPreview(plot, "Type an equation to draw it here")
    }
    SectionCard("Function") {
        PlotEquations(plot, commit)
        LanePair(
            left = {
                NumberField("x from", plot.xMin) { value ->
                    if (value < plot.xMax) commit(plot.copy(xMin = value))
                }
            },
            right = {
                NumberField("x to", plot.xMax) { value ->
                    if (value > plot.xMin) commit(plot.copy(xMax = value))
                }
            },
        )
        NumberField("samples", plot.samples.toDouble()) { value ->
            val rounded = value.toInt()
            if (rounded in 8..4000 && rounded != plot.samples) commit(plot.copy(samples = rounded))
        }
    }
    // The graph dialog's own switches, so the window's plot offers what the tablet's does. The summary is
    // a cache of the engine's analysis, so it is recomputed through PlotElementFactory (the same path the
    // tablet's edit takes) rather than left stale or dropped.
    SectionCard("Display") {
        SwitchRow("Critical points", plot.showCriticalPoints) { on -> commit(withFlags(plot, critical = on)) }
        SwitchRow("Derivative", plot.includeDerivative) { on -> commit(withFlags(plot, derivative = on)) }
        SwitchRow("Summary", plot.summaryText != null) { on -> commit(withFlags(plot, summary = on)) }
        if (plot.summaryText != null) {
            ReportSideChoice(plot.infoSide) { side -> commit(plot.copy(infoSide = side)) }
        }
        SwitchRow("Shade integral", plot.shadeIntegral != null) { on ->
            commit(withFlags(plot, shade = if (on) PlotShading(plot.xMin, plot.xMax) else null))
        }
        plot.shadeIntegral?.let { shade ->
            LanePair(
                left = {
                    NumberField("shade from", shade.from) { value ->
                        if (value < shade.to) commit(withFlags(plot, shade = shade.copy(from = value)))
                    }
                },
                right = {
                    NumberField("shade to", shade.to) { value ->
                        if (value > shade.from) commit(withFlags(plot, shade = shade.copy(to = value)))
                    }
                },
            )
        }
    }
    SectionCard("Look") {
        NumberField("width pt", curve?.strokeWidth ?: 1.0) { value ->
            if (curve != null && value > 0 && value != curve.strokeWidth) commit(plot.copy(curves = plot.curves.map { it.copy(strokeWidth = value) }))
        }
        PlotLineStyleField(curve?.lineStyle ?: com.mobixournal.format.model.LineStyle.PLAIN) { style ->
            if (curve != null && style != curve.lineStyle) commit(plot.copy(curves = plot.curves.map { it.copy(lineStyle = style) }))
        }
        // Named like every other row: this swatch row stood bare at the group's left edge, the one control
        // in the panel with no name of its own.
        Field("colour") {
            ColourRow(current = curve?.color) { colour ->
                if (curve != null) {
                    commit(plot.copy(curves = listOf(curve.copy(color = colour)) + plot.curves.drop(1)))
                } else {
                    commit(plot.copy(axisColor = colour))
                }
            }
        }
    }
}

/**
 * The graph's **equations**, one field per curve plus the row that adds another.
 *
 * A graph may carry several curves, and the lane that could only edit the first one was where a second
 * equation went to die; the row set is the placement card's own, so the two moments offer one editor.
 */
@Composable
private fun PlotEquations(plot: PlotElement, commit: (Element) -> Unit) {
    for (index in plot.curves.indices) {
        val edited = plot.curves[index]
        var formula by remember(plot, index) { mutableStateOf(edited.source) }
        EquationRow(
            label = if (index == 0) "f(x)" else "f${index + 1}(x)",
            source = formula,
            colour = edited.color,
            removable = plot.curves.size > 1,
            onDraft = { text -> formula = text },
            onCommit = { entered ->
                formula = entered
                if (entered.isNotBlank() && entered != edited.source) {
                    commit(
                        plot.copy(
                            curves = plot.curves.toMutableList().also { it[index] = edited.copy(source = entered) },
                            summaryText = null,
                        ),
                    )
                }
            },
            onColour = { picked ->
                commit(
                    plot.copy(
                        curves = plot.curves.toMutableList().also { it[index] = edited.copy(color = picked) },
                    ),
                )
            },
            onRemove = { commit(plotWithoutEquation(plot, index)) },
        )
    }
    Spacer(Modifier.height(LANE_ROW_GAP))
    InspectorButton(
        label = "Add equation",
        primary = false,
        enabled = plot.curves.size < MAX_EQUATIONS,
        onClick = {
            commit(plotWithEquation(plot, PenPalette.COLORS[plot.curves.size % PenPalette.COLORS.size]))
        },
    )
}

/**
 * [plot] with its display flags changed through the shared edit path, so the analysis cache is
 * recomputed exactly as a tablet edit would recompute it (an unedited field is preserved).
 */
private fun withFlags(
    plot: PlotElement,
    critical: Boolean = plot.showCriticalPoints,
    derivative: Boolean = plot.includeDerivative,
    summary: Boolean = plot.summaryText != null,
    shade: PlotShading? = plot.shadeIntegral,
): PlotElement = PlotElementFactory.applyPlotEdit(
    original = plot.copy(summaryText = plot.summaryText.takeIf { !summary }),
    editedCurves = plot.curves.map { curve ->
        PlotCurve(
            source = curve.source,
            color = curve.color,
            lineStyle = curve.lineStyle,
            kind = curve.kind,
            sourceY = curve.sourceY,
        )
    },
    xMin = plot.xMin,
    xMax = plot.xMax,
    showCriticalPoints = critical,
    includeDerivative = derivative,
    includeSummary = summary,
    shadeIntegral = shade,
)

@Composable
private fun TableBody(table: TableElement, commit: (Element) -> Unit) {
    SectionCard("Grid", divider = false) {
        LanePair(
            left = {
                NumberField("columns", table.colWidths.size.toDouble()) { value ->
                    val columns = value.toInt().coerceIn(1, 30)
                    if (columns != table.colWidths.size) commit(table.resized(columns, table.rowHeights.size))
                }
            },
            right = {
                NumberField("rows", table.rowHeights.size.toDouble()) { value ->
                    val rows = value.toInt().coerceIn(1, 200)
                    if (rows != table.rowHeights.size) commit(table.resized(table.colWidths.size, rows))
                }
            },
        )
        SwitchRow("Header row", table.headerRow) { on -> commit(table.copy(headerRow = on)) }
    }
    SectionCard("Rules") {
        NumberField("border pt", table.borderWidth) { value ->
            if (value > 0 && value != table.borderWidth) commit(table.copy(borderWidth = value))
        }
        Field("colour") {
            ColourRow(current = table.borderColor) { colour -> commit(table.copy(borderColor = colour)) }
        }
    }
    // The tablet writes a cell's content by tapping it; the lane writes it by naming it, with the same
    // cell in the same grid, so the two shells keep one table and one meaning per cell.
    SectionCard("Cells") {
        for (row in table.rowHeights.indices) {
            for (column in table.colWidths.indices) {
                val cell = table.cell(row, column)
                Field("${row + 1},${column + 1}") {
                    ValueField(cell.text, onCommit = { entered ->
                        if (entered != cell.text) {
                            commit(TableElementFactory.updateCell(table, row, column, cell.copy(text = entered)))
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun CircuitBody(circuit: CircuitElement, commit: (Element) -> Unit) {
    SectionCard("Component", divider = false) {
        Readout("symbol", circuit.symbol.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() })
        var value by remember(circuit) { mutableStateOf(circuit.value.orEmpty()) }
        Field("value") {
            ValueField(value, onCommit = { entered ->
                value = entered
                commit(circuit.copy(value = entered.ifBlank { null }))
            })
        }
        Field("colour") {
            ColourRow(current = circuit.strokeColor) { colour -> commit(circuit.copy(strokeColor = colour)) }
        }
    }
    // The tablet's own two placement controls, as words, and the side a label is written on as a choice of
    // four — the same chips the Face row uses. They were three filled boxes in one group, which is why the
    // group read as a dialog rather than as four properties. The two words are the **rotation row's own
    // commands** now: they act on that value, so they stand at the row's far edge instead of on a line of
    // their own, and the group is three rows rather than four.
    SectionCard("Placement") {
        // The part's angle, as the window's select: the value it has and the four quarter turns it can
        // take. The two commands that used to stand beside the readout (a quarter turn and a straighten)
        // are this select's presets, so the group holds one value and one choice instead of a value and two
        // boxes — and a value four characters long no longer wraps around them.
        val quarters = listOf(0.0, 90.0, 180.0, 270.0)
        ChoiceField(
            label = "rotation",
            options = (quarters + circuit.rotation).distinctBy { formatNumber(it) }.sorted(),
            picked = circuit.rotation,
            optionLabel = { "${formatNumber(it)}°" },
        ) { angle ->
            if (angle != circuit.rotation) commit(circuit.copy(rotation = angle))
        }
        ChoiceField(
            label = "label",
            options = CircuitLabelSide.entries,
            picked = circuit.labelSide,
            optionLabel = ::labelSideName,
        ) { side ->
            if (side != circuit.labelSide) commit(circuit.copy(labelSide = side))
        }
    }
    SectionCard("Stroke") {
        NumberField("width pt", circuit.strokeWidth) { width ->
            if (width > 0 && width != circuit.strokeWidth) commit(circuit.copy(strokeWidth = width))
        }
    }
}

/** A label side as the lane prints it: `ABOVE` reads as `Above`. */
private fun labelSideName(side: CircuitLabelSide): String =
    side.name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun MathBody(block: MathBlockElement, commit: (Element) -> Unit) {
    SectionCard("Source", divider = false) {
        var source by remember(block) { mutableStateOf(block.source) }
        ValueField(source, onCommit = { entered ->
            source = entered
            if (entered.isNotBlank() && entered != block.source) commit(block.copy(source = entered))
        }, multiline = true)
        SwitchRow("Typst", block.flavor == MathFlavor.TYPST) { typst ->
            commit(block.copy(flavor = if (typst) MathFlavor.TYPST else MathFlavor.LATEX))
        }
    }
    SectionCard("Look") {
        Field("colour") {
            ColourRow(current = block.color) { colour -> commit(block.copy(color = colour)) }
        }
    }
}

@Composable
private fun SplineBody(
    spline: com.mobixournal.format.model.SplineElement,
    tab: com.mobixournal.desktop.shell.DesktopTab?,
    commit: (Element) -> Unit,
) {
    val nodeCount = spline.nodes.size
    val selectedIdx = (tab?.selectedSplineNodeIndex ?: 0).coerceIn(0, (nodeCount - 1).coerceAtLeast(0))
    val selectedNode = spline.nodes.getOrNull(selectedIdx)
    SectionCard("Curve", divider = false) {
        Readout("knots", "$nodeCount (selected #${selectedIdx + 1})")
        SwitchRow("Closed loop", spline.closed) { closed ->
            if (spline.nodes.size >= 3 || !closed) commit(spline.copy(closed = closed))
        }
        NumberField("width pt", spline.width) { width ->
            if (width > 0 && width != spline.width) commit(spline.copy(width = width))
        }
    }
    SectionCard("Nodes") {
        InspectorButton(
            label = "Add midpoint node",
            primary = false,
            enabled = nodeCount >= 2,
            onClick = {
                val n = spline.nodes.size
                val nextIdx = if (selectedIdx < n - 1) selectedIdx + 1 else if (spline.closed) 0 else (selectedIdx - 1).coerceAtLeast(0)
                val a = spline.nodes[selectedIdx]
                val b = spline.nodes[nextIdx]
                val insertAt = if (selectedIdx < n - 1) selectedIdx + 1 else if (spline.closed) n else selectedIdx
                val mid = com.mobixournal.format.model.SplineNode(x = (a.x + b.x) / 2.0, y = (a.y + b.y) / 2.0)
                tab?.selectedSplineNodeIndex = insertAt
                commit(spline.copy(nodes = spline.nodes.toMutableList().apply { add(insertAt, mid) }))
            },
        )
        Spacer(Modifier.height(LANE_ROW_GAP))
        InspectorButton(
            label = if (selectedNode?.smooth != false) "Make corner knot" else "Make smooth knot",
            primary = false,
            enabled = selectedNode != null,
            onClick = { commit(com.mobixournal.render.SplineInk.toggleNodeSmooth(spline, selectedIdx)) },
        )
        Spacer(Modifier.height(LANE_ROW_GAP))
        InspectorButton(
            label = "Remove selected node",
            primary = false,
            enabled = nodeCount > 2,
            onClick = {
                com.mobixournal.render.SplineInk.removeNode(spline, selectedIdx)?.let { updated ->
                    tab?.selectedSplineNodeIndex = (selectedIdx - 1).coerceAtLeast(0)
                    commit(updated)
                }
            },
        )
    }
    SectionCard("Look") {
        Field("colour") {
            ColourRow(current = spline.color) { colour -> commit(spline.copy(color = colour)) }
        }
    }
}

// --- the bridge to the header ------------------------------------------------------------------

/** The strip slot whose glyph stands for [this] family in the lane's header. */
private fun LivingFamily.tool(): DesktopTool = when (this) {
    LivingFamily.PLOT -> DesktopTool.PLOT
    LivingFamily.TABLE -> DesktopTool.TABLE
    LivingFamily.SHAPE -> DesktopTool.RECTANGLE
    LivingFamily.CIRCUIT -> DesktopTool.CIRCUIT
    LivingFamily.MATH -> DesktopTool.MATH
    LivingFamily.TEXT -> DesktopTool.TEXT
    LivingFamily.SPLINE -> DesktopTool.SPLINE
}

/** The slot whose glyph stands for a pending placement's family. */
private fun LivingSlot.tool(): DesktopTool = when (this) {
    LivingSlot.PLOT -> DesktopTool.PLOT
    LivingSlot.TABLE -> DesktopTool.TABLE
    LivingSlot.CIRCUIT -> DesktopTool.CIRCUIT
    LivingSlot.MATH -> DesktopTool.MATH
}

/**
 * [table] with a new grid: the columns and rows that survive keep their widths, heights and cells, and the
 * grid still covers the box it had — the table's own rule (`colWidths`/`rowHeights` are its geometry, so a
 * new column divides the width rather than growing the table).
 */
internal fun TableElement.resized(columns: Int, rows: Int): TableElement {
    val width = colWidths.sum().takeIf { it > 0 } ?: 200.0
    val height = rowHeights.sum().takeIf { it > 0 } ?: 80.0
    val newCols = List(columns.coerceAtLeast(1)) { index ->
        colWidths.getOrNull(index) ?: (width / columns.coerceAtLeast(1))
    }
    val newRows = List(rows.coerceAtLeast(1)) { index ->
        rowHeights.getOrNull(index) ?: (height / rows.coerceAtLeast(1))
    }
    val cells = List(newRows.size) { row ->
        List(newCols.size) { column -> cell(row, column) }
    }
    return copy(
        colWidths = newCols,
        rowHeights = newRows,
        cells = cells,
    )
}
