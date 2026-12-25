package com.mobixournal.desktop.tools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.plotWithEquation
import com.mobixournal.desktop.sheet.plotWithoutEquation
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.PlotInfoSide
import com.mobixournal.format.model.PlotShading
import com.mobixournal.render.PlotCurve
import com.mobixournal.render.PlotElementFactory

private const val MAX_EQUATIONS = 6

/** Placement question for a new function plot: live preview, equations, 2-col domain, 2×2 display flags. */
@Composable
internal fun PlotQuestion(pending: PendingPlacement, shapeInk: DesktopInk) {
    LaunchedEffect(shapeInk.colour) { pending.syncDefaultColour(shapeInk.colour) }
    SectionCard(
        title = "Preview",
        first = true,
        trailing = {
            Text(
                "[${pending.xMin}, ${pending.xMax}]",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
            )
        },
    ) { PlotQuestionPreview(pending, shapeInk) }
    SectionCard(
        title = "Equations",
        trailing = {
            AddEquationAction(enabled = pending.formulas.size < MAX_EQUATIONS) { pending.addFormula() }
        },
    ) {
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
    }
    SectionCard("Domain") {
        InspectorPair(
            left = { CompactDraftField("From", pending.xMin) { pending.xMin = it } },
            right = { CompactDraftField("To", pending.xMax) { pending.xMax = it } },
        )
        if (pending.domain == null) {
            Text("To must be greater than From", color = DesktopTheme.danger, style = DesktopTheme.label)
        }
    }
    SectionCard("Display") {
        InspectorPair(
            left = { SwitchRow("Critical points", pending.showCriticalPoints) { pending.showCriticalPoints = it } },
            right = { SwitchRow("Derivative", pending.includeDerivative) { pending.includeDerivative = it } },
        )
        InspectorPair(
            left = { SwitchRow("Summary", pending.includeSummary) { pending.includeSummary = it } },
            right = { SwitchRow("Shade integral", pending.shade) { pending.shade = it } },
        )
        if (pending.includeSummary) {
            ReportSideChoice(pending.infoSide) { pending.infoSide = it }
        }
        if (pending.shade) {
            InspectorPair(
                left = { CompactDraftField("From", pending.shadeFrom) { pending.shadeFrom = it } },
                right = { CompactDraftField("To", pending.shadeTo) { pending.shadeTo = it } },
            )
        }
    }
}

/** Recolour only [curveIndex] (or `axisColor` when the plot has no curves), preserving `summaryText`. */
internal fun recolourPlotCurve(plot: PlotElement, curveIndex: Int, colour: Int): PlotElement {
    if (plot.curves.isEmpty()) return plot.copy(axisColor = colour)
    val idx = curveIndex.coerceIn(plot.curves.indices)
    val next = plot.curves.toMutableList().also { it[idx] = it[idx].copy(color = colour) }
    return plot.copy(curves = next)
}

/** Update stroke width and/or line style for only [curveIndex], preserving `summaryText` and siblings. */
internal fun restylePlotCurve(
    plot: PlotElement,
    curveIndex: Int,
    strokeWidth: Double? = null,
    lineStyle: LineStyle? = null,
): PlotElement {
    if (plot.curves.isEmpty()) return plot
    val idx = curveIndex.coerceIn(plot.curves.indices)
    val cur = plot.curves[idx]
    val updated = cur.copy(
        strokeWidth = strokeWidth ?: cur.strokeWidth,
        lineStyle = lineStyle ?: cur.lineStyle,
    )
    if (updated == cur) return plot
    val next = plot.curves.toMutableList().also { it[idx] = updated }
    return plot.copy(curves = next)
}

/** Update a curve's formula and refresh `summaryText` when summary display is enabled. */
internal fun updatePlotFormula(plot: PlotElement, curveIndex: Int, source: String): PlotElement {
    if (source.isBlank() || curveIndex !in plot.curves.indices) return plot
    val cur = plot.curves[curveIndex]
    if (source == cur.source) return plot
    val editedCurves = plot.curves.mapIndexed { idx, curve ->
        PlotCurve(
            source = if (idx == curveIndex) source else curve.source,
            color = curve.color,
            lineStyle = curve.lineStyle,
            kind = curve.kind,
            sourceY = curve.sourceY,
        )
    }
    return PlotElementFactory.applyPlotEdit(
        original = plot,
        editedCurves = editedCurves,
        xMin = plot.xMin,
        xMax = plot.xMax,
        showCriticalPoints = plot.showCriticalPoints,
        includeDerivative = plot.includeDerivative,
        includeSummary = plot.summaryText != null,
        shadeIntegral = plot.shadeIntegral,
        infoSide = plot.infoSide,
    )
}

/** Update domain bounds and refresh `summaryText` when summary display is enabled. */
internal fun updatePlotDomain(
    plot: PlotElement,
    xMin: Double = plot.xMin,
    xMax: Double = plot.xMax,
): PlotElement {
    if (xMin >= xMax || (xMin == plot.xMin && xMax == plot.xMax)) return plot
    val editedCurves = plot.curves.map { curve ->
        PlotCurve(
            source = curve.source,
            color = curve.color,
            lineStyle = curve.lineStyle,
            kind = curve.kind,
            sourceY = curve.sourceY,
        )
    }
    return PlotElementFactory.applyPlotEdit(
        original = plot,
        editedCurves = editedCurves,
        xMin = xMin,
        xMax = xMax,
        showCriticalPoints = plot.showCriticalPoints,
        includeDerivative = plot.includeDerivative,
        includeSummary = plot.summaryText != null,
        shadeIntegral = plot.shadeIntegral,
        infoSide = plot.infoSide,
    )
}

/** Live editor body for an existing [PlotElement]. */
@Composable
internal fun PlotBody(plot: PlotElement, commit: (Element) -> Unit) {
    var selectedCurveIndex by remember(plot.id) { mutableIntStateOf(0) }
    val selectedCurve = if (plot.curves.isEmpty()) 0 else selectedCurveIndex.coerceIn(plot.curves.indices)
    SectionCard(
        title = "Preview",
        first = true,
        trailing = {
            Text(
                "[${formatNumber(plot.xMin)}, ${formatNumber(plot.xMax)}]",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
            )
        },
    ) { PlotInkPreview(plot, "Type an equation to draw it here") }
    SectionCard(
        title = "Equations",
        trailing = {
            AddEquationAction(enabled = plot.curves.size < MAX_EQUATIONS) {
                selectedCurveIndex = plot.curves.size
                commit(plotWithEquation(plot, PenPalette.COLORS[plot.curves.size % PenPalette.COLORS.size]))
            }
        },
    ) {
        PlotEquations(
            plot = plot,
            selectedCurve = selectedCurve,
            onSelectCurve = { selectedCurveIndex = it },
            commit = commit,
        )
    }
    PlotDomainSection(plot, commit)
    PlotDisplaySection(plot, commit)
    PlotLookSection(
        plot = plot,
        selectedCurve = selectedCurve,
        onSelectCurve = { selectedCurveIndex = it },
        commit = commit,
    )
}

@Composable
private fun PlotDomainSection(plot: PlotElement, commit: (Element) -> Unit) {
    SectionCard("Domain") {
        InspectorPair(
            left = {
                CompactNumberField("From", plot.xMin) { value ->
                    if (value < plot.xMax) commit(updatePlotDomain(plot, xMin = value))
                }
            },
            right = {
                CompactNumberField("To", plot.xMax) { value ->
                    if (value > plot.xMin) commit(updatePlotDomain(plot, xMax = value))
                }
            },
        )
        CompactNumberField("Samples", plot.samples.toDouble()) { value ->
            val rounded = value.toInt()
            if (rounded in 8..4000 && rounded != plot.samples) commit(plot.copy(samples = rounded))
        }
    }
}

@Composable
private fun PlotDisplaySection(plot: PlotElement, commit: (Element) -> Unit) {
    SectionCard("Display") {
        InspectorPair(
            left = { SwitchRow("Critical points", plot.showCriticalPoints) { on -> commit(withFlags(plot, critical = on)) } },
            right = { SwitchRow("Derivative", plot.includeDerivative) { on -> commit(withFlags(plot, derivative = on)) } },
        )
        InspectorPair(
            left = { SwitchRow("Summary", plot.summaryText != null) { on -> commit(withFlags(plot, summary = on)) } },
            right = {
                SwitchRow("Shade integral", plot.shadeIntegral != null) { on ->
                    commit(withFlags(plot, shade = if (on) PlotShading(plot.xMin, plot.xMax) else null))
                }
            },
        )
        if (plot.summaryText != null) {
            ReportSideChoice(plot.infoSide) { side -> commit(plot.copy(infoSide = side)) }
        }
        plot.shadeIntegral?.let { shade ->
            InspectorPair(
                left = {
                    CompactNumberField("From", shade.from) { value ->
                        if (value < shade.to) commit(withFlags(plot, shade = shade.copy(from = value)))
                    }
                },
                right = {
                    CompactNumberField("To", shade.to) { value ->
                        if (value > shade.from) commit(withFlags(plot, shade = shade.copy(to = value)))
                    }
                },
            )
        }
    }
}

@Composable
private fun PlotLookSection(
    plot: PlotElement,
    selectedCurve: Int,
    onSelectCurve: (Int) -> Unit,
    commit: (Element) -> Unit,
) {
    val curve = plot.curves.getOrNull(selectedCurve)
    SectionCard(
        title = "Look",
        trailing = {
            Box(Modifier.width(112.dp)) {
                CompactNumberField("W", curve?.strokeWidth ?: 1.0, suffix = "pt") { value ->
                    if (curve != null && value > 0 && value != curve.strokeWidth) {
                        commit(restylePlotCurve(plot, selectedCurve, strokeWidth = value))
                    }
                }
            }
        },
    ) {
        if (plot.curves.size > 1) {
            ChoiceField(
                label = "Curve",
                options = plot.curves.indices.toList(),
                picked = selectedCurve,
                optionLabel = { idx -> if (idx == 0) "f(x)" else "f${idx + 1}(x)" },
                onPick = onSelectCurve,
            )
        }
        PlotLineStyleField(curve?.lineStyle ?: LineStyle.PLAIN) { style ->
            if (curve != null && style != curve.lineStyle) {
                commit(restylePlotCurve(plot, selectedCurve, lineStyle = style))
            }
        }
        ColourRow(current = curve?.color ?: plot.axisColor) { colour ->
            commit(recolourPlotCurve(plot, selectedCurve, colour))
        }
    }
}

@Composable
private fun AddEquationAction(enabled: Boolean, onClick: () -> Unit) {
    DesktopTextAction(
        label = "+ Add",
        enabled = enabled,
        tone = DesktopTheme.accent,
        minHeight = 24.dp,
        contentPadding = PaddingValues(horizontal = DesktopSpacing.space1, vertical = 2.dp),
        showUnderline = false,
        onClick = onClick,
    )
}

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

@Composable
private fun PlotEquations(
    plot: PlotElement,
    selectedCurve: Int,
    onSelectCurve: (Int) -> Unit,
    commit: (Element) -> Unit,
) {
    for (index in plot.curves.indices) {
        val edited = plot.curves[index]
        var formula by remember(plot.id, index, edited.source) { mutableStateOf(edited.source) }
        EquationRow(
            label = if (index == 0) "f(x)" else "f${index + 1}(x)",
            source = formula,
            colour = edited.color,
            removable = plot.curves.size > 1,
            selected = plot.curves.size > 1 && index == selectedCurve,
            onSelect = { onSelectCurve(index) },
            onDraft = { text -> formula = text },
            onCommit = { entered ->
                formula = entered
                if (entered.isNotBlank() && entered != edited.source) {
                    commit(updatePlotFormula(plot, index, entered))
                }
            },
            onColour = { picked ->
                onSelectCurve(index)
                commit(recolourPlotCurve(plot, index, picked))
            },
            onRemove = {
                if (selectedCurve >= index && selectedCurve > 0) onSelectCurve(selectedCurve - 1)
                commit(plotWithoutEquation(plot, index))
            },
        )
    }
}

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
