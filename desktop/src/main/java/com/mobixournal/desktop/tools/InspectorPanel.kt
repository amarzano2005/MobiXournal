package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.math.LocalMathDialogExpand
import com.mobixournal.desktop.math.MathBody
import com.mobixournal.desktop.math.MathExpandButton
import com.mobixournal.desktop.math.MathQuestion
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.sheet.LivingTarget
import com.mobixournal.desktop.sheet.attachedLivingEditor
import com.mobixournal.desktop.sheet.label
import com.mobixournal.desktop.sheet.livingTarget
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.shell.cancelPlacement
import com.mobixournal.desktop.shell.confirmPlacement
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.CircuitLabelSide
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.SplineNode
import com.mobixournal.format.model.TableAlign
import com.mobixournal.format.model.TableElement
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.SplineInk
import com.mobixournal.render.TableElementFactory

/**
 * Calm gridless right-hand inspector lane for living elements and pending placements.
 *
 * Opens only while placing or editing an element (`TextElement` edits inline via toolbar).
 * Both Create (`Cancel`/`Place`) and Edit (`Revert`/`Done`) modes carry a fixed `38 dp` footer.
 */
@Composable
internal fun InspectorLane(
    state: DesktopShellState,
    tab: DesktopTab,
    modifier: Modifier = Modifier,
) {
    val pending = state.pendingPlacement
    val editing = attachedLivingEditor(tab, state.editingLiving)
    val live = editing?.let { livingTarget(tab, it) }?.takeIf { it.family != LivingFamily.TEXT }
    LaunchedEffect(editing, tab.key, tab.page) {
        if (state.editingLiving != null && editing == null) state.closeLivingEditor()
    }
    if (pending == null && live == null) return
    val shownPending = pending
    val shownLive = live
    val headerTitle = shownPending?.let { "New ${it.slot.label().lowercase()}" }
        ?: shownLive?.let { inspectorHeaderTitle(it) }.orEmpty()
    val headerMeta = shownLive?.takeIf { shownPending == null }?.let { inspectorHeaderMeta(it, tab) }
    val isMathMode = shownPending?.slot == LivingSlot.MATH || (shownPending == null && shownLive?.family == LivingFamily.MATH)
    val mathExpand = LocalMathDialogExpand.current

    InspectorFrame(state.prefs.inspectorSizing, modifier) {
        LaneHeader(
            title = headerTitle,
            summary = headerMeta,
            trailing = if (isMathMode) {
                { MathExpandButton { mathExpand.expanded = true } }
            } else null,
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
                            .padding(end = 6.dp)
                            .verticalScroll(scroll)
                            .padding(top = 4.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(LANE_SECTION_GAP),
                    ) {
                        when {
                            shownPending != null -> PlacementBody(shownPending, state.shapeInk) { state.confirmPlacement() }
                            shownLive != null -> EditorBody(shownLive, tab, state.editingLivingRevision) { element -> state.commitLiving(element) }
                        }
                    }
                    DesktopVerticalScrollbar(
                        scroll = scroll,
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
        if (shownPending != null) {
            LaneFooter {
                InspectorTonalButton("Cancel", onClick = { state.cancelPlacement() })
                DesktopButton(
                    "Place",
                    variant = DesktopButtonVariant.Primary,
                    enabled = shownPending.ready,
                    onClick = { state.confirmPlacement() },
                )
            }
        } else {
            LaneFooter {
                InspectorTonalButton(
                    "Revert",
                    enabled = state.editingLivingDirty,
                    onClick = { state.revertLivingEditor() },
                )
                DesktopButton(
                    "Done",
                    variant = DesktopButtonVariant.Primary,
                    onClick = { state.closeLivingEditor() },
                )
            }
        }
    }
}

private fun inspectorHeaderTitle(live: LivingTarget): String = when (val e = live.element) {
    is ParametricShapeElement -> e.shape.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    else -> live.family.title
}

private fun inspectorHeaderMeta(live: LivingTarget, tab: DesktopTab): String? = when (val e = live.element) {
    is TableElement -> "${e.rowHeights.size} × ${e.colWidths.size}"
    is CircuitElement -> e.symbol.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    is SplineElement -> "${e.nodes.size} knots · #${(tab.selectedSplineNodeIndex).coerceIn(0, (e.nodes.size - 1).coerceAtLeast(0)) + 1}"
    else -> null
}

@Composable
private fun PlacementBody(pending: PendingPlacement, shapeInk: DesktopInk, onConfirmMath: () -> Unit) {
    when (pending.slot) {
        LivingSlot.PLOT -> PlotQuestion(pending, shapeInk)
        LivingSlot.TABLE -> TableQuestion(pending, shapeInk)
        LivingSlot.CIRCUIT -> SectionCard("Component", first = true) { Readout("Part", pending.slot.label()) }
        LivingSlot.MATH -> MathQuestion(pending, onConfirmMath)
    }
}

@Composable
private fun TableQuestion(pending: PendingPlacement, shapeInk: DesktopInk) {
    SectionCard("Layout", first = true) {
        InspectorPair(
            left = {
                InspectorNumericWell("Cols", pending.columns.toDouble(), min = 1.0, max = 30.0) { value ->
                    pending.columns = value.toInt().coerceIn(1, 30)
                }
            },
            right = {
                InspectorNumericWell("Rows", pending.rows.toDouble(), min = 1.0, max = 200.0) { value ->
                    pending.rows = value.toInt().coerceIn(1, 200)
                }
            },
        )
        SwitchRow("Header row", pending.header) { pending.header = it }
    }
    SectionCard("Border") {
        Readout("Width", "${pending.tableBorderWidthPt(shapeInk).roundToTenth()} pt")
    }
}

@Composable
private fun EditorBody(
    live: LivingTarget,
    tab: DesktopTab? = null,
    revertRevision: Int = 0,
    commit: (Element) -> Unit,
) {
    when (live.family) {
        LivingFamily.PLOT -> PlotBody(live.element as PlotElement, commit)
        LivingFamily.TABLE -> Unit
        LivingFamily.SHAPE -> ShapeBody(live.element as ParametricShapeElement, commit)
        LivingFamily.CIRCUIT -> CircuitBody(live.element as CircuitElement, commit)
        LivingFamily.MATH -> MathBody(live.element, revertRevision, commit)
        LivingFamily.TEXT -> Unit
        LivingFamily.SPLINE -> SplineBody(live.element as SplineElement, tab, commit)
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
    val listState = rememberLazyListState()
    val useMiniGrid = cols in 1..4
    var activeCell by remember(table.id) { mutableStateOf(0 to 0) }
    val selR = activeCell.first.coerceIn(0, (rows - 1).coerceAtLeast(0))
    val selC = activeCell.second.coerceIn(0, (cols - 1).coerceAtLeast(0))
    val selCell = table.cell(selR, selC)
    Box(modifier) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, end = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (useMiniGrid) 4.dp else 6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "layout") {
                TableInspectorHeaderSections(table, rows, cols, selR, selC, selCell, commit)
            }
            if (useMiniGrid) {
                items(count = rows, key = { r -> "grid_row_$r" }) { row ->
                    TableMiniGridRow(table, row, cols, onFocus = { c -> activeCell = row to c }, commit = commit)
                }
            } else if (cols > 0) {
                items(count = rows * cols, key = { idx -> "cell_${idx / cols}_${idx % cols}" }) { idx ->
                    val row = idx / cols
                    val col = idx % cols
                    val cell = table.cell(row, col)
                    Box(Modifier.fillMaxWidth().padding(horizontal = LANE_BODY_INSET)) {
                        InspectorTextWell(
                            value = cell.text,
                            prefix = "${row + 1},${col + 1}",
                            onCommit = { entered ->
                                activeCell = row to col
                                if (entered != cell.text) {
                                    commit(TableElementFactory.updateCell(table, row, col, cell.copy(text = entered)))
                                }
                            },
                        )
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
private fun TableInspectorHeaderSections(
    table: TableElement,
    rows: Int,
    cols: Int,
    selR: Int,
    selC: Int,
    selCell: com.mobixournal.format.model.TableCell,
    commit: (Element) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(LANE_SECTION_GAP)) {
        SectionCard("Layout", first = true) {
            InspectorPair(
                left = {
                    InspectorNumericWell("Cols", cols.toDouble(), min = 1.0, max = 30.0) { value ->
                        val columns = value.toInt().coerceIn(1, 30)
                        if (columns != cols) commit(table.resized(columns, rows))
                    }
                },
                right = {
                    InspectorNumericWell("Rows", rows.toDouble(), min = 1.0, max = 200.0) { value ->
                        val nextRows = value.toInt().coerceIn(1, 200)
                        if (nextRows != rows) commit(table.resized(cols, nextRows))
                    }
                },
            )
            InspectorPair(
                left = { SwitchRow("Header row", table.headerRow) { on -> commit(table.copy(headerRow = on)) } },
                right = {
                    InspectorTonalButton("Distribute", Modifier.fillMaxWidth()) {
                        commit(table.distributedEvenly())
                    }
                },
            )
        }
        SectionCard("Border") {
            InspectorPair(
                left = {
                    InspectorNumericWell("Width", table.borderWidth, suffix = "pt", step = 0.5, min = 0.2) { value ->
                        if (value > 0 && value != table.borderWidth) commit(table.copy(borderWidth = value))
                    }
                },
                right = {
                    InspectorColorWell(current = table.borderColor) { colour ->
                        commit(table.copy(borderColor = colour))
                    }
                },
            )
        }
        SectionCard("Cell ${selR + 1},${selC + 1}") {
            InspectorPair(
                left = {
                    InspectorTonalSegment(
                        options = TableAlign.entries,
                        selected = selCell.align,
                        optionLabel = { a -> when (a) { TableAlign.LEFT -> "L"; TableAlign.CENTER -> "C"; TableAlign.RIGHT -> "R" } },
                    ) { align -> commit(TableElementFactory.updateCell(table, selR, selC, selCell.copy(align = align))) }
                },
                right = {
                    SwitchRow("Bold", selCell.bold) { on ->
                        commit(TableElementFactory.updateCell(table, selR, selC, selCell.copy(bold = on)))
                    }
                },
            )
        }
        GroupHeading(
            title = "Cells",
            ink = DesktopTheme.inkSecondary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = LANE_BODY_INSET),
        )
    }
}

@Composable
private fun TableMiniGridRow(
    table: TableElement,
    row: Int,
    cols: Int,
    onFocus: (Int) -> Unit,
    commit: (Element) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = LANE_BODY_INSET),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (col in 0 until cols) {
            val cell = table.cell(row, col)
            MiniTableCell(
                value = cell.text,
                isHeader = table.headerRow && row == 0,
                modifier = Modifier.weight(1f),
                onFocus = { onFocus(col) },
                onCommit = { entered ->
                    if (entered != cell.text) {
                        commit(TableElementFactory.updateCell(table, row, col, cell.copy(text = entered)))
                    }
                },
            )
        }
    }
}

@Composable
private fun MiniTableCell(
    value: String,
    isHeader: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onCommit: (String) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }
    Box(
        modifier
            .height(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (isHeader) DesktopTheme.control else DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .border(1.dp, if (focused) DesktopTheme.accent else Color.Transparent, DesktopTheme.controlShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = DesktopTheme.field.copy(
                color = DesktopTheme.ink,
                fontWeight = if (isHeader) FontWeight.Medium else FontWeight.Normal,
            ),
            cursorBrush = SolidColor(DesktopTheme.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onCommit(text) }),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focus ->
                val had = focused
                focused = focus.isFocused
                if (focus.isFocused) onFocus()
                WindowKeys.focusField(owner, focus.isFocused)
                if (had && !focus.isFocused) onCommit(text)
            },
        )
    }
}

@Composable
private fun CircuitBody(circuit: CircuitElement, commit: (Element) -> Unit) {
    SectionCard("Component", first = true) {
        var value by remember(circuit) { mutableStateOf(circuit.value.orEmpty()) }
        InspectorTextWell(
            value = value,
            prefix = "Value",
            onCommit = { entered ->
                value = entered
                commit(circuit.copy(value = entered.ifBlank { null }))
            },
        )
    }
    SectionCard("Placement") {
        val quarters = listOf(0.0, 90.0, 180.0, 270.0)
        InspectorTonalSegment(
            options = quarters,
            selected = quarters.minByOrNull { kotlin.math.abs(it - ((circuit.rotation % 360 + 360) % 360)) } ?: 0.0,
            optionLabel = { "${formatNumber(it)}°" },
        ) { angle ->
            if (angle != circuit.rotation) commit(circuit.copy(rotation = angle))
        }
        InspectorSelectWell("Label", CircuitLabelSide.entries, circuit.labelSide, ::labelSideName) { side ->
            if (side != circuit.labelSide) commit(circuit.copy(labelSide = side))
        }
    }
    SectionCard("Stroke") {
        InspectorPair(
            left = {
                InspectorNumericWell("Width", circuit.strokeWidth, suffix = "pt", step = 0.5, min = 0.2) { width ->
                    if (width > 0 && width != circuit.strokeWidth) commit(circuit.copy(strokeWidth = width))
                }
            },
            right = {
                InspectorColorWell(current = circuit.strokeColor) { colour ->
                    commit(circuit.copy(strokeColor = colour))
                }
            },
        )
    }
}

private fun labelSideName(side: CircuitLabelSide): String =
    side.name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun SplineBody(
    spline: SplineElement,
    tab: DesktopTab?,
    commit: (Element) -> Unit,
) {
    val nodeCount = spline.nodes.size
    val selectedIdx = (tab?.selectedSplineNodeIndex ?: 0).coerceIn(0, (nodeCount - 1).coerceAtLeast(0))
    val selectedNode = spline.nodes.getOrNull(selectedIdx)
    SectionCard("Stroke", first = true) {
        InspectorPair(
            left = {
                InspectorNumericWell("Width", spline.width, suffix = "pt", step = 0.5, min = 0.2) { width ->
                    if (width > 0 && width != spline.width) commit(spline.copy(width = width))
                }
            },
            right = {
                InspectorColorWell(
                    current = spline.color,
                    spec = ColorSlotSpec.STROKE_WITH_STYLE,
                    lineStyle = spline.lineStyle,
                    onPickLineStyle = { style -> if (style != spline.lineStyle) commit(spline.copy(lineStyle = style)) },
                ) { colour -> commit(spline.copy(color = colour)) }
            },
        )
        SwitchRow("Closed loop", spline.closed) { closed ->
            if (spline.nodes.size >= 3 || !closed) commit(spline.copy(closed = closed))
        }
    }
    SectionCard("Selected knot") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LANE_ROW_GAP)) {
            InspectorTonalButton("Midpoint", Modifier.weight(1f), enabled = nodeCount >= 2) {
                val nextIdx = if (selectedIdx < nodeCount - 1) selectedIdx + 1 else if (spline.closed) 0 else (selectedIdx - 1).coerceAtLeast(0)
                val a = spline.nodes[selectedIdx]
                val b = spline.nodes[nextIdx]
                val insertAt = if (selectedIdx < nodeCount - 1) selectedIdx + 1 else if (spline.closed) nodeCount else selectedIdx
                val mid = SplineNode(x = (a.x + b.x) / 2.0, y = (a.y + b.y) / 2.0)
                tab?.selectedSplineNodeIndex = insertAt
                commit(spline.copy(nodes = spline.nodes.toMutableList().apply { add(insertAt, mid) }))
            }
            InspectorTonalButton(
                if (selectedNode?.smooth != false) "Corner" else "Smooth",
                Modifier.weight(1f),
                enabled = selectedNode != null,
            ) { commit(SplineInk.toggleNodeSmooth(spline, selectedIdx)) }
            InspectorTonalButton("Remove", Modifier.weight(1f), enabled = nodeCount > 2, destructive = true) {
                SplineInk.removeNode(spline, selectedIdx)?.let { updated ->
                    tab?.selectedSplineNodeIndex = (selectedIdx - 1).coerceAtLeast(0)
                    commit(updated)
                }
            }
        }
    }
}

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
    return copy(colWidths = newCols, rowHeights = newRows, cells = cells)
}

internal fun TableElement.distributedEvenly(): TableElement {
    val evenCols = if (colWidths.isEmpty()) colWidths else {
        val w = (colWidths.sum() / colWidths.size).coerceAtLeast(TableElementFactory.MIN_COL_WIDTH_PT)
        List(colWidths.size) { w }
    }
    val evenRows = if (rowHeights.isEmpty()) rowHeights else {
        val h = (rowHeights.sum() / rowHeights.size).coerceAtLeast(TableElementFactory.MIN_ROW_HEIGHT_PT)
        List(rowHeights.size) { h }
    }
    return copy(colWidths = evenCols, rowHeights = evenRows)
}
