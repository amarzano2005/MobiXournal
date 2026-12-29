package com.mobixournal.ui

import android.graphics.RectF
import androidx.compose.animation.AnimatedContent
import com.mobixournal.ui.theme.smoothSectionTransform
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.PlotInfoSide
import com.mobixournal.format.model.PlotKind
import com.mobixournal.render.PlotCurve
import com.mobixournal.render.PlotElementFactory
import com.mobixournal.render.replacePlotElement
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.rememberClosingArgument
import com.mobixournal.ui.theme.FloatingSurface

/**
 * Pure positioning helper for the anchored function plot inspector (delegates to
 * [anchoredInspectorOffset]).
 */
internal fun plotInspectorOffset(
    selectionLeft: Float?,
    selectionTop: Float?,
    selectionRight: Float?,
    selectionBottom: Float?,
    inspectorSize: IntSize,
    canvasSize: IntSize,
    gapPx: Int,
    marginPx: Int,
): IntOffset = anchoredInspectorOffset(
    selectionLeft = selectionLeft,
    selectionTop = selectionTop,
    selectionRight = selectionRight,
    selectionBottom = selectionBottom,
    inspectorSize = inspectorSize,
    canvasSize = canvasSize,
    gapPx = gapPx,
    marginPx = marginPx,
)

/**
 * Mutable editing state backing the anchored plot inspector.
 */
internal class PlotInspectorState(
    initialModeTab: Int,
    val curves: MutableList<CurveEditorState>,
    initialParamX: String,
    initialParamY: String,
    initialXMinText: String,
    initialXMaxText: String,
    initialShowCriticalPoints: Boolean,
    initialIncludeDerivative: Boolean,
    initialIncludeSummary: Boolean,
    initialInfoSide: PlotInfoSide = PlotInfoSide.BELOW,
    val shade: PlotShadeState,
) {
    var modeTab by mutableStateOf(initialModeTab)
    var paramX by mutableStateOf(initialParamX)
    var paramY by mutableStateOf(initialParamY)
    var xMinText by mutableStateOf(initialXMinText)
    var xMaxText by mutableStateOf(initialXMaxText)
    var showCriticalPoints by mutableStateOf(initialShowCriticalPoints)
    var includeDerivative by mutableStateOf(initialIncludeDerivative)
    var includeSummary by mutableStateOf(initialIncludeSummary)
    var infoSide by mutableStateOf(initialInfoSide)

    val xMin: Double? get() = xMinText.toDoubleOrNull()
    val xMax: Double? get() = xMaxText.toDoubleOrNull()
    val rangeOk: Boolean get() = xMin != null && xMax != null && xMax!! > xMin!!

    val activeCurves: List<PlotCurve>
        get() = resolveActiveCurves(modeTab, curves, paramX, paramY)

    val canApply: Boolean
        get() = rangeOk && shade.ok && activeCurves.any { it.isDrawable() }

    fun resetFrom(plot: PlotElement) {
        val isParametric = plot.curves.any { it.kind == PlotKind.PARAMETRIC }
        val initialParam = plot.curves.firstOrNull { it.kind == PlotKind.PARAMETRIC }
        modeTab = if (isParametric) 1 else 0
        curves.clear()
        curves.addAll(createInitialCurveList(isParametric, plot.curves.map { c ->
            PlotCurve(c.source, c.color, c.lineStyle, "f", c.kind, c.sourceY)
        }))
        paramX = initialParam?.source ?: "cos(x)"
        paramY = initialParam?.sourceY ?: "sin(x)"
        xMinText = formatRangeNumber(plot.xMin)
        xMaxText = formatRangeNumber(plot.xMax)
        showCriticalPoints = plot.showCriticalPoints
        includeDerivative = plot.includeDerivative
        includeSummary = plot.summaryText != null
        infoSide = plot.infoSide
        shade.reset(plot.shadeIntegral, plot.xMin, plot.xMax)
    }
}

@Composable
internal fun rememberPlotInspectorState(plot: PlotElement, session: Int = 0): PlotInspectorState {
    val isParametric = plot.curves.any { it.kind == PlotKind.PARAMETRIC }
    val initialParam = plot.curves.firstOrNull { it.kind == PlotKind.PARAMETRIC }
    val shade = remember(session) {
        PlotShadeState(plot.shadeIntegral, plot.xMin, plot.xMax)
    }

    return remember(session) {
        val curves = mutableStateListOf<CurveEditorState>().apply {
            addAll(createInitialCurveList(isParametric, plot.curves.map { c ->
                PlotCurve(c.source, c.color, c.lineStyle, "f", c.kind, c.sourceY)
            }))
        }
        PlotInspectorState(
            initialModeTab = if (isParametric) 1 else 0,
            curves = curves,
            initialParamX = initialParam?.source ?: "cos(x)",
            initialParamY = initialParam?.sourceY ?: "sin(x)",
            initialXMinText = formatRangeNumber(plot.xMin),
            initialXMaxText = formatRangeNumber(plot.xMax),
            initialShowCriticalPoints = plot.showCriticalPoints,
            initialIncludeDerivative = plot.includeDerivative,
            initialIncludeSummary = plot.summaryText != null,
            initialInfoSide = plot.infoSide,
            shade = shade,
        )
    }
}

private enum class PlotInspectorTab(val label: String) {
    CURVES("Curves"),
    OPTIONS("Options"),
}

@Composable
fun PlotInspectorAnchor(
    pane: PaneState,
    ui: EditorUiState,
    canvasSizePx: IntSize,
    modifier: Modifier = Modifier,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    onDismiss: () -> Unit = { ui.editingPlot = null },
) {
    val plot = rememberClosingArgument(ui.editingPlot) ?: return
    val surface = pane.surface
    val editSession = rememberLivingEditSession(ui.plotInspectorSession, plot)
    val state = rememberPlotInspectorState(plot, ui.plotInspectorSession)
    val keyboard = remember(ui.plotInspectorSession) { LivingKeyboardController() }
    var keyboardHeight by remember { mutableIntStateOf(0) }

    fun applyCurrent() {
        val current = ui.editingPlot ?: return
        val xMin = state.xMin ?: return
        val xMax = state.xMax ?: return
        if (!state.canApply) return
        val updated = PlotElementFactory.applyPlotEdit(
            original = current,
            editedCurves = state.activeCurves,
            xMin = xMin,
            xMax = xMax,
            showCriticalPoints = state.showCriticalPoints,
            includeDerivative = state.includeDerivative,
            includeSummary = state.includeSummary,
            infoSide = state.infoSide,
            shadeIntegral = state.shade.value,
        )
        editSession.apply(updated) { next, recordUndo ->
            surface?.replacePlotElement(current, next, recordUndo = recordUndo)
            ui.editingPlot = next
        }
    }

    fun revertPlot() {
        val current = ui.editingPlot ?: plot
        editSession.revert { base ->
            surface?.replacePlotElement(current, base, recordUndo = false)
            ui.editingPlot = base
            state.resetFrom(base)
            keyboard.close()
        }
    }

    fun expandPlot() {
        val current = ui.editingPlot ?: plot
        keyboard.close()
        ui.plotPlacement = com.mobixournal.render.Placement(
            pageIndex = surface?.currentPageIndex() ?: 0,
            xPt = current.left,
            yPt = current.top,
            bounds = com.mobixournal.render.Bounds(current.left, current.top, current.right, current.bottom),
        )
    }

    // Live-update the plot on the sheet whenever any curve, range, shade or option changes.
    LaunchedEffect(ui.plotInspectorSession) {
        snapshotFlow {
            Triple(
                state.activeCurves,
                state.xMinText to state.xMaxText,
                listOf(state.modeTab, state.showCriticalPoints, state.includeDerivative, state.includeSummary, state.infoSide, state.shade.on, state.shade.fromText, state.shade.toText),
            )
        }.collect { applyCurrent() }
    }

    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalLivingKeyboard provides keyboard) {
            LivingInspectorAnchor(
                sessionKey = ui.plotInspectorSession, anchorRect = pane.selectionRect, canvasSizePx = canvasSizePx,
                safeInsets = safeInsets, minWidth = 272.dp, maxWidth = 288.dp,
                keyboardHeightPx = if (keyboard.isOpen) keyboardHeight else 0,
            ) { dragModifier ->
                PlotInspectorPanel(
                    state = state, session = ui.plotInspectorSession, canRevert = editSession.dirty,
                    dragModifier = dragModifier, onRevert = ::revertPlot, onExpand = ::expandPlot,
                    onDone = { applyCurrent(); onDismiss() },
                )
            }
        }
        LivingInspectorKeyboardBar(controller = keyboard, modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { keyboardHeight = it.height })
    }
}

/**
 * The panel's own content: header-only chrome (`Revert`, `Expand`, `Done`) and Curves/Options tabs.
 */
@Composable
private fun PlotInspectorPanel(
    state: PlotInspectorState,
    session: Int,
    canRevert: Boolean,
    dragModifier: Modifier,
    onRevert: () -> Unit,
    onExpand: () -> Unit,
    onDone: () -> Unit,
) {
    val keyboard = LocalLivingKeyboard.current
    var tab by remember(session) { mutableStateOf(PlotInspectorTab.CURVES) }

    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LivingInspectorHeader(
            title = "Plot",
            icon = Icons.AutoMirrored.Outlined.ShowChart,
            dragModifier = dragModifier,
            canRevert = canRevert,
            onRevert = onRevert,
            onExpand = onExpand,
            canConfirm = state.canApply,
            onDone = onDone,
        )

        InspectorTabBar(
            labels = PlotInspectorTab.entries.map { it.label },
            selectedIndex = tab.ordinal,
            onSelect = { idx ->
                tab = PlotInspectorTab.entries[idx]
                keyboard?.close()
            },
        )
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f))

        PlotInspectorBody(
            state = state,
            tab = tab,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun PlotInspectorBody(
    state: PlotInspectorState,
    tab: PlotInspectorTab,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = tab,
        transitionSpec = { smoothSectionTransform(animateSize = true) },
        label = "plotInspectorTab",
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 330.dp),
    ) { activeTab ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (activeTab) {
                PlotInspectorTab.CURVES -> {
                    DialogInputsColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        modeTab = state.modeTab,
                        onModeTabChange = { state.modeTab = it },
                        curves = state.curves,
                        paramX = state.paramX,
                        paramY = state.paramY,
                        onParamXChange = { state.paramX = it },
                        onParamYChange = { state.paramY = it },
                        xMinText = state.xMinText,
                        onXMinChange = { state.xMinText = it },
                        xMaxText = state.xMaxText,
                        onXMaxChange = { state.xMaxText = it },
                        rangeOk = state.rangeOk,
                        shade = state.shade,
                    )
                }
                PlotInspectorTab.OPTIONS -> {
                    OptionsRow(
                        showCriticalPoints = state.showCriticalPoints,
                        onShowCriticalPointsChange = { state.showCriticalPoints = it },
                        includeDerivative = state.includeDerivative,
                        onIncludeDerivativeChange = { state.includeDerivative = it },
                        includeSummary = state.includeSummary,
                        onIncludeSummaryChange = { state.includeSummary = it },
                        infoSide = state.infoSide,
                        onInfoSideChange = { state.infoSide = it },
                    )
                }
            }
        }
    }
}
