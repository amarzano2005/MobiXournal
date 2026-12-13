package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import com.mobixournal.ui.theme.GlassFilterChip
import com.mobixournal.ui.theme.rememberGlassControlBorder
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.PlotInfoSide
import com.mobixournal.format.model.Stroke as InkStroke
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.LivingInk
import com.mobixournal.render.PlotBox
import com.mobixournal.render.PlotCurve
import com.mobixournal.render.PlotElementFactory
import com.mobixournal.render.PlotPreviewPalette
import com.mobixournal.ui.theme.liquidGlassContentSize

/** The box the preview draws a plot in, in its own canvas's points. */
private val PREVIEW_BOX = PlotBox(left = 10.0, top = 10.0, width = 360.0, height = 160.0)

/** The point size the preview canvas is laid out for, margins included. */
private const val PREVIEW_WIDTH_PT = 380.0

/** Tall enough for the frame plus the marker key under it. */
private const val PREVIEW_HEIGHT_PT = 200.0

/** How far below the frame's bottom text may start and still belong to the graph: ticks, then the key. */
private const val LABEL_SLACK_PT = 40.0

/**
 * The graph dialog's right-hand column: the **live preview** of the plot being asked for, and the three
 * switches that decide what is drawn beside the curves.
 *
 * It is a file of its own because the preview is its own subject — how a plot is shown *before* it is
 * placed — and because it is the one place in the dialog that talks to the drawing code rather than to
 * the inputs.
 *
 * [strokeWidthPt] is the width the placement will use, so the thickness shown is the thickness placed
 * (`docs/function-plots.md`, the live preview). It is required: an earlier fixed 1 pt here promised a
 * thinner graph than Insert drew.
 */
@Composable
internal fun DialogPreviewColumn(
    modifier: Modifier = Modifier,
    strokeWidthPt: Double,
    rangeOk: Boolean,
    xMin: Double?,
    xMax: Double?,
    activeCurves: List<PlotCurve>,
    showCriticalPoints: Boolean,
    onShowCriticalPointsChange: (Boolean) -> Unit,
    includeDerivative: Boolean,
    onIncludeDerivativeChange: (Boolean) -> Unit,
    includeSummary: Boolean,
    onIncludeSummaryChange: (Boolean) -> Unit,
    infoSide: PlotInfoSide,
    onInfoSideChange: (PlotInfoSide) -> Unit,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).liquidGlassContentSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (rangeOk && xMin != null && xMax != null) {
            FunctionPlotPreviewBox(
                curves = activeCurves,
                xMin = xMin,
                xMax = xMax,
                showCriticalPoints = showCriticalPoints,
                includeDerivative = includeDerivative,
                strokeWidthPt = strokeWidthPt,
            )
        }

        OptionsRow(
            showCriticalPoints = showCriticalPoints,
            onShowCriticalPointsChange = onShowCriticalPointsChange,
            includeDerivative = includeDerivative,
            onIncludeDerivativeChange = onIncludeDerivativeChange,
            includeSummary = includeSummary,
            onIncludeSummaryChange = onIncludeSummaryChange,
            infoSide = infoSide,
            onInfoSideChange = onInfoSideChange,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OptionsRow(
    showCriticalPoints: Boolean,
    onShowCriticalPointsChange: (Boolean) -> Unit,
    includeDerivative: Boolean,
    onIncludeDerivativeChange: (Boolean) -> Unit,
    includeSummary: Boolean,
    onIncludeSummaryChange: (Boolean) -> Unit,
    infoSide: PlotInfoSide,
    onInfoSideChange: (PlotInfoSide) -> Unit,
) {
    Column(
        modifier = Modifier.liquidGlassContentSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = showCriticalPoints, onCheckedChange = onShowCriticalPointsChange)
            Text("Detect critical points (roots, extrema, poles)", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeDerivative, onCheckedChange = onIncludeDerivativeChange)
            Text("Show derivative curve f'(x)", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeSummary, onCheckedChange = onIncludeSummaryChange)
            Text("Insert analysis report table next to plot", style = MaterialTheme.typography.bodySmall)
        }
        // Which side the report is written on. It only means something while the report is on, so the
        // chips appear with it rather than sitting there as a choice about nothing.
        AnimatedVisibility(
            visible = includeSummary,
            enter = fadeIn(tween(180)) + expandVertically(),
            exit = fadeOut(tween(140)) + shrinkVertically(),
        ) {
            // The four sides wrap (`FlowRow`), and the label sits above them: on a phone the four chips
            // and their label together are wider than the inspector's column, and a `Row` silently cut
            // the last chip ("Left") off at the edge. A flow line wraps, so the choice is whole at any
            // width, and the label reads as the heading of the choices under it.
            Column(
                modifier = Modifier.padding(start = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    "Report on",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (side in PlotInfoSide.entries) {
                        GlassFilterChip(
                            selected = side == infoSide,
                            onClick = { onInfoSideChange(side) },
                            label = { Text(side.label, style = MaterialTheme.typography.bodySmall) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The plot as it will be placed, drawn from the drawing itself.
 *
 * The preview **is** the plot: the very element Insert would place, compiled by the very compiler the
 * page uses (`LivingInk`), so the graph promised here is the graph drawn on the sheet. That is also the
 * only way the parametric tab can preview anything at all: the multi-function plotter places `y = f(x)`
 * curves and refuses the rest, while the compiler samples a parametric pair as the loop it is.
 *
 * Its strokes take [strokeWidthPt], the width the insertion will use, so the card cannot show a graph
 * thinner than the one that lands on the sheet.
 */
@Composable
internal fun FunctionPlotPreviewBox(
    curves: List<PlotCurve>,
    xMin: Double,
    xMax: Double,
    showCriticalPoints: Boolean,
    includeDerivative: Boolean,
    strokeWidthPt: Double,
    previewHeight: Dp = 190.dp,
) {
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val background = MaterialTheme.colorScheme.surface.toArgb()
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val previewInk = remember(
        curves, xMin, xMax, showCriticalPoints, includeDerivative, strokeWidthPt, axisColor, background, accent,
    ) {
        val element = PlotElementFactory.plotElementIn(
            box = PREVIEW_BOX,
            curves = curves,
            xMin = xMin,
            xMax = xMax,
            showCriticalPoints = showCriticalPoints,
            includeDerivative = includeDerivative,
            strokeWidthPt = strokeWidthPt,
            axisColor = axisColor,
        )
        LivingInk.of(PlotPreviewPalette.adapt(element, background, axisColor, accent)).elements
    }
    val strokes = previewInk.filterIsInstance<InkStroke>()
    val numbers = previewInk.filterIsInstance<TextElement>()
    val textMeasurer = rememberTextMeasurer()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(previewHeight),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = rememberGlassControlBorder(),
    ) {
        Box(modifier = Modifier.padding(8.dp)) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val scaleX = size.width / PREVIEW_WIDTH_PT.toFloat()
                val scaleY = size.height / PREVIEW_HEIGHT_PT.toFloat()
                val left = PREVIEW_BOX.left.toFloat() * scaleX
                val top = PREVIEW_BOX.top.toFloat() * scaleY
                val width = PREVIEW_BOX.width.toFloat() * scaleX
                val height = PREVIEW_BOX.height.toFloat() * scaleY
                for (step in 1 until 8) {
                    val x = left + width * step / 8f
                    drawLine(grid, Offset(x, top), Offset(x, top + height), 1f)
                }
                for (step in 1 until 4) {
                    val y = top + height * step / 4f
                    drawLine(grid, Offset(left, y), Offset(left + width, y), 1f)
                }
                for (ink in strokes) {
                    val points = ink.points
                    if (points.size < 2) continue
                    val pathEffect = when (ink.lineStyle) {
                        LineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                        LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(2f, 6f), 0f)
                        LineStyle.DASH_DOT -> PathEffect.dashPathEffect(floatArrayOf(12f, 6f, 2f, 6f), 0f)
                        LineStyle.PLAIN -> null
                    }
                    val path = Path()
                    path.moveTo(points.first().x.toFloat() * scaleX, points.first().y.toFloat() * scaleY)
                    for (i in 1 until points.size) {
                        path.lineTo(points[i].x.toFloat() * scaleX, points[i].y.toFloat() * scaleY)
                    }
                    val width = points.first().width.toFloat().coerceAtLeast(0.5f)
                    drawPath(
                        path = path,
                        color = Color(ink.color),
                        style = Stroke(width = width * scaleX, pathEffect = pathEffect),
                    )
                }
                // The numbers the plot writes are the ink's own text elements, at the coordinates the
                // compiler gave them — its measured advances, the same ones the page and every export
                // place them on, so a tick or a key in this card is the same on the sheet. The analysis
                // summary is prose below the frame and is left out of this preview entirely (the element
                // is built without one), while the marker key underneath is part of the graph.
                for (number in numbers) {
                    if (number.y > PREVIEW_BOX.bottom + LABEL_SLACK_PT) continue
                    val layout = textMeasurer.measure(
                        text = number.content,
                        style = TextStyle(
                            color = Color(number.color),
                            fontSize = (number.size * scaleX).toFloat().toSp(),
                        ),
                    )
                    drawText(layout, topLeft = Offset(number.x.toFloat() * scaleX, number.y.toFloat() * scaleY))
                }
            }
        }
    }
}
