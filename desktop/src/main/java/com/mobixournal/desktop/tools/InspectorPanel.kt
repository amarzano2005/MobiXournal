package com.mobixournal.desktop.tools
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.shell.cancelPlacement
import com.mobixournal.desktop.shell.confirmPlacement
import com.mobixournal.desktop.sheet.label
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.sheet.LivingTarget
import com.mobixournal.desktop.sheet.attachedLivingEditor
import com.mobixournal.desktop.sheet.livingSummary
import com.mobixournal.desktop.sheet.livingTarget
import com.mobixournal.desktop.sheet.textSummary
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.Header

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.CircuitLabelSide
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.LivingSlot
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
    val live = editing?.let { livingTarget(tab, it) }?.takeIf { it.family != LivingFamily.TEXT }
    LaunchedEffect(editing, tab.key, tab.page) {
        if (state.editingLiving != null && editing == null) state.closeLivingEditor()
    }
    // Text boxes are formatted inline via DesktopToolbarText, never in the inspector lane.
    // The inspector is a docked lane beside the canvas, so it opens and closes cleanly without fading
    // content while snapping the column width (`docs/interface-contract.md` §7).
    if (pending == null && live == null) return
    val shownPending = pending
    val shownLive = live
    run {
        InspectorFrame(state.prefs.inspectorSizing, modifier) {
            LaneHeader(
                title = shownPending?.let { "New ${it.slot.label().lowercase()}" }
                    ?: shownLive?.family?.title.orEmpty(),
                summary = shownPending?.summary()
                    ?: shownLive?.let { livingSummary(it) },
                onClose = if (shownPending != null) ({ state.cancelPlacement() }) else ({ state.closeLivingEditor() }),
            )
            CompositionLocalProvider(LocalInspectorPalette provides state.penPalette) {
                if (shownPending == null && shownLive?.family == LivingFamily.TABLE) {
                    LazyTableBody(
                        table = shownLive.element as TableElement,
                        commit = { element -> state.commitLiving(element) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                } else {
                    val scroll = rememberScrollState()
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(end = 10.dp)
                                .verticalScroll(scroll),
                        ) {
                            when {
                                shownPending != null -> PlacementBody(shownPending, state.shapeInk)
                                shownLive != null -> EditorBody(shownLive, tab) { element -> state.commitLiving(element) }
                                else -> Unit
                            }
                        }
                        DesktopVerticalScrollbar(
                            scroll = scroll,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                        )
                    }
                }
            }
            LaneFooter {
                when {
                    shownPending != null -> {
                        DesktopButton("Cancel", variant = DesktopButtonVariant.Secondary, onClick = { state.cancelPlacement() })
                        DesktopButton("Place", variant = DesktopButtonVariant.Primary, enabled = shownPending.ready, onClick = { state.confirmPlacement() })
                    }
                    else -> DesktopButton("Close", variant = DesktopButtonVariant.Secondary, onClick = { state.closeLivingEditor() })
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
        LivingSlot.TABLE -> TableQuestion(pending, shapeInk)
        // A component's part was the palette's question, so a circuit never reaches this card.
        LivingSlot.CIRCUIT -> SectionCard("Component", first = true) { Readout("part", pending.slot.label()) }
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
    SectionCard("Preview", first = true) {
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

@Composable
private fun TableQuestion(pending: PendingPlacement, shapeInk: DesktopInk) {
    SectionCard("Grid", first = true) {
        InspectorPair(
            left = {
                CompactNumberField("Cols", pending.columns.toDouble()) { value ->
                    pending.columns = value.toInt().coerceIn(1, 30)
                }
            },
            right = {
                CompactNumberField("Rows", pending.rows.toDouble()) { value ->
                    pending.rows = value.toInt().coerceIn(1, 200)
                }
            },
        )
        SwitchRow("Header row", pending.header) { pending.header = it }
    }
    SectionCard("Rules") {
        Readout("Border", "${pending.tableBorderWidthPt(shapeInk).roundToTenth()} pt")
    }
}

/** The editor of one element, dispatched by family — the lane's body once the element exists. */
@Composable
private fun EditorBody(
    live: LivingTarget,
    tab: com.mobixournal.desktop.shell.DesktopTab? = null,
    commit: (Element) -> Unit,
) {
    when (live.family) {
        LivingFamily.PLOT -> PlotBody(live.element as PlotElement, commit)
        LivingFamily.TABLE -> Unit
        LivingFamily.SHAPE -> ShapeBody(live.element as ParametricShapeElement, commit)
        LivingFamily.CIRCUIT -> CircuitBody(live.element as CircuitElement, commit)
        LivingFamily.MATH -> MathBody(live.element as MathBlockElement, commit)
        LivingFamily.TEXT -> Unit
        LivingFamily.SPLINE -> SplineBody(live.element as com.mobixournal.format.model.SplineElement, tab, commit)
    }
}

@Composable
private fun LazyTableBody(
    table: TableElement,
    commit: (Element) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = table.rowHeights.size
    val cols = table.colWidths.size
    val totalCells = rows * cols
    val listState = rememberLazyListState()
    Box(modifier) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(end = 10.dp, bottom = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "grid") {
                SectionCard("Grid", first = true) {
                    InspectorPair(
                        left = {
                            CompactNumberField("Cols", cols.toDouble()) { value ->
                                val columns = value.toInt().coerceIn(1, 30)
                                if (columns != cols) commit(table.resized(columns, rows))
                            }
                        },
                        right = {
                            CompactNumberField("Rows", rows.toDouble()) { value ->
                                val nextRows = value.toInt().coerceIn(1, 200)
                                if (nextRows != rows) commit(table.resized(cols, nextRows))
                            }
                        },
                    )
                    SwitchRow("Header row", table.headerRow) { on -> commit(table.copy(headerRow = on)) }
                }
            }
            item(key = "rules") {
                SectionCard(
                    title = "Rules",
                    trailing = {
                        Box(Modifier.width(112.dp)) {
                            CompactNumberField("W", table.borderWidth, suffix = "pt") { value ->
                                if (value > 0 && value != table.borderWidth) commit(table.copy(borderWidth = value))
                            }
                        }
                    },
                ) {
                    ColourRow(current = table.borderColor) { colour -> commit(table.copy(borderColor = colour)) }
                }
            }
            item(key = "cells_header") {
                GroupHeading(
                    title = "Cells",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    trailing = {
                        Text(
                            text = "$rows × $cols",
                            color = DesktopTheme.inkMuted,
                            style = DesktopTheme.numeric,
                        )
                    },
                )
            }
            if (cols > 0) {
                items(
                    count = totalCells,
                    key = { idx -> "cell_${idx / cols}_${idx % cols}" },
                ) { idx ->
                    val row = idx / cols
                    val column = idx % cols
                    val cell = table.cell(row, column)
                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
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
        DesktopVerticalScrollbar(
            listState = listState,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun CircuitBody(circuit: CircuitElement, commit: (Element) -> Unit) {
    SectionCard("Component", first = true) {
        Readout("Symbol", circuit.symbol.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() })
        var value by remember(circuit) { mutableStateOf(circuit.value.orEmpty()) }
        Field("Value") {
            ValueField(value, onCommit = { entered ->
                value = entered
                commit(circuit.copy(value = entered.ifBlank { null }))
            })
        }
        ColourRow(current = circuit.strokeColor) { colour -> commit(circuit.copy(strokeColor = colour)) }
    }
    SectionCard("Placement") {
        val quarters = listOf(0.0, 90.0, 180.0, 270.0)
        ChoiceField(
            label = "Rotation",
            options = (quarters + circuit.rotation).distinctBy { formatNumber(it) }.sorted(),
            picked = circuit.rotation,
            optionLabel = { "${formatNumber(it)}°" },
        ) { angle ->
            if (angle != circuit.rotation) commit(circuit.copy(rotation = angle))
        }
        ChoiceField(
            label = "Label",
            options = CircuitLabelSide.entries,
            picked = circuit.labelSide,
            optionLabel = ::labelSideName,
        ) { side ->
            if (side != circuit.labelSide) commit(circuit.copy(labelSide = side))
        }
    }
    SectionCard("Stroke") {
        CompactNumberField("W", circuit.strokeWidth, suffix = "pt") { width ->
            if (width > 0 && width != circuit.strokeWidth) commit(circuit.copy(strokeWidth = width))
        }
    }
}

/** A label side as the lane prints it: `ABOVE` reads as `Above`. */
private fun labelSideName(side: CircuitLabelSide): String =
    side.name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun MathBody(block: MathBlockElement, commit: (Element) -> Unit) {
    SectionCard("Source", first = true) {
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
        ColourRow(current = block.color) { colour -> commit(block.copy(color = colour)) }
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
    SectionCard("Curve", first = true) {
        Readout("Knots", "$nodeCount (selected #${selectedIdx + 1})")
        SwitchRow("Closed loop", spline.closed) { closed ->
            if (spline.nodes.size >= 3 || !closed) commit(spline.copy(closed = closed))
        }
        CompactNumberField("W", spline.width, suffix = "pt") { width ->
            if (width > 0 && width != spline.width) commit(spline.copy(width = width))
        }
    }
    SectionCard("Nodes") {
        DesktopButton(
            label = "Add midpoint node",
            variant = DesktopButtonVariant.Secondary,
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
        DesktopButton(
            label = if (selectedNode?.smooth != false) "Make corner knot" else "Make smooth knot",
            variant = DesktopButtonVariant.Secondary,
            enabled = selectedNode != null,
            onClick = { commit(com.mobixournal.render.SplineInk.toggleNodeSmooth(spline, selectedIdx)) },
        )
        DesktopButton(
            label = "Remove selected node",
            variant = DesktopButtonVariant.Secondary,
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
        ColourRow(current = spline.color) { colour -> commit(spline.copy(color = colour)) }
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
