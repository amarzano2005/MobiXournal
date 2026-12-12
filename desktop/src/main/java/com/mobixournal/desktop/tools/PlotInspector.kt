package com.mobixournal.desktop.tools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

/** Live editor body for an existing [PlotElement]. */
@Composable
internal fun PlotBody(plot: PlotElement, commit: (Element) -> Unit) {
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
                commit(plotWithEquation(plot, PenPalette.COLORS[plot.curves.size % PenPalette.COLORS.size]))
            }
        },
    ) { PlotEquations(plot, commit) }
    PlotDomainSection(plot, commit)
    PlotDisplaySection(plot, commit)
    PlotLookSection(plot, commit)
}

@Composable
private fun PlotDomainSection(plot: PlotElement, commit: (Element) -> Unit) {
    SectionCard("Domain") {
        InspectorPair(
            left = {
                CompactNumberField("From", plot.xMin) { value ->
                    if (value < plot.xMax) commit(plot.copy(xMin = value))
                }
            },
            right = {
                CompactNumberField("To", plot.xMax) { value ->
                    if (value > plot.xMin) commit(plot.copy(xMax = value))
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
private fun PlotLookSection(plot: PlotElement, commit: (Element) -> Unit) {
    val curve = plot.curves.firstOrNull()
    SectionCard(
        title = "Look",
        trailing = {
            Box(Modifier.width(112.dp)) {
                CompactNumberField("W", curve?.strokeWidth ?: 1.0, suffix = "pt") { value ->
                    if (curve != null && value > 0 && value != curve.strokeWidth) {
                        commit(plot.copy(curves = plot.curves.map { it.copy(strokeWidth = value) }))
                    }
                }
            }
        },
    ) {
        PlotLineStyleField(curve?.lineStyle ?: LineStyle.PLAIN) { style ->
            if (curve != null && style != curve.lineStyle) {
                commit(plot.copy(curves = plot.curves.map { it.copy(lineStyle = style) }))
            }
        }
        ColourRow(current = curve?.color) { colour ->
            if (curve != null) {
                commit(plot.copy(curves = listOf(curve.copy(color = colour)) + plot.curves.drop(1)))
            } else {
                commit(plot.copy(axisColor = colour))
            }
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
