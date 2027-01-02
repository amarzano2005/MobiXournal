package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.format.SaveFormat
import com.mobixournal.render.PlotCurve
import com.mobixournal.render.PlotElementFactory
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind
import com.mobixournal.render.Uncompilable
import com.mobixournal.render.captureBackgroundRegion
import com.mobixournal.render.clearBackgroundRegion
import com.mobixournal.render.clearSelection
import com.mobixournal.render.clearTextSelection
import com.mobixournal.render.copySelection
import com.mobixournal.render.copyTextSelection
import com.mobixournal.render.cutBackgroundRegion
import com.mobixournal.render.cutSelection
import com.mobixournal.render.deleteSelection
import com.mobixournal.render.duplicateSelection
import com.mobixournal.render.insertPlot
import com.mobixournal.render.insertPlotElement
import com.mobixournal.render.insertTable
import com.mobixournal.render.replaceMathBlock
import com.mobixournal.render.replacePlotElement
import com.mobixournal.render.replaceTexImage
import com.mobixournal.render.restyleSelection
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.ModalScrim
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberClosingArgument
import com.mobixournal.ui.theme.rememberFloatingSurfaceColor

/**
 * Everything layered over the canvas: the contextual *mode* bars along the bottom edge (the element
 * selection's own action bar is not among them — it floats beside the selection, see
 * [SelectionActionAnchor]), and the authoring/chooser dialogs. Each one is driven by a single flag on
 * [ui] or [pane], so this is where the screen's "what is open right now" logic lives instead of being
 * strewn through the layout.
 */
@Composable
fun BoxScope.EditorOverlays(
    ui: EditorUiState,
    pane: PaneState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    currentSaveFormat: () -> SaveFormat,
    currentSaveName: () -> String,
    onSaveAs: (filename: String, format: SaveFormat) -> Unit,
    /**
     * The **Export PDF** card's answer: the notebook indices to write, then the system's destination picker.
     * The list is the card's — the picker that follows knows only a file name.
     */
    onExportPdf: (List<Int>) -> Unit = {},
    /** The **Export As** card's answers: the page as a raster, as a vector, or the notebook as `.pmobix`. */
    onExportPagePng: () -> Unit = {},
    onExportPageSvg: () -> Unit = {},
    onSavePortableCopy: () -> Unit = {},
    /** What the last `.xopp` export could not draw; empty is the normal case (see [ExportGapsDialog]). */
    exportGaps: List<Uncompilable> = emptyList(),
    onDismissExportGaps: () -> Unit = {},
    /** The open gate's notice waiting on an answer, or null when there is nothing to ask. */
    pendingOpenNotice: OpenVerdictNotice? = null,
    onConfirmNewerAppConsent: () -> Unit = {},
    onDismissNewerAppConsent: () -> Unit = {},
) {
    val surface = pane.surface
    val palette = rememberColorPaletteState(settings, onSettingsChange)
    val barModifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .imePadding()
        .padding(bottom = 16.dp)

    SelectionOverlays(ui, pane, barModifier, settings, onSettingsChange)

    val activeTextSession = ui.inlineTextSession
    val activeTextState = ui.activeInlineTextState
    val activeTextPair = if (activeTextSession != null && activeTextState != null) {
        activeTextSession to activeTextState
    } else {
        null
    }
    DialogPresence(activeTextPair != null) {
        val (shownSession, shownState) = rememberClosingArgument(activeTextPair) ?: return@DialogPresence
        val targetPane = ui.pane(shownSession.paneIndex)
        val highlighterPalette = rememberColorPaletteState(settings, onSettingsChange, isHighlighter = true)
        TextFloatingBar(
            state = shownState,
            palette = palette,
            highlighterPalette = highlighterPalette,
            onDone = { commitAndCloseInlineText(ui, targetPane, shownSession, shownState) },
            modifier = barModifier
                .padding(horizontal = 8.dp)
                .liquidGlassSpringAnimation(
                    origin = TransformOrigin(0.5f, 1f),
                    role = DesignTokens.GlassMotion.SurfaceRole.POPOVER,
                ),
        )
    }
    DialogPresence(ui.texPlacement != null) {
        val placement = rememberClosingArgument(ui.texPlacement) ?: return@DialogPresence
        LatexDialog(
            initial = "",
            initialColor = ui.color,
            onConfirm = { latex -> surface?.insertTex(placement, latex, ui.color); ui.texPlacement = null },
            onConfirmWithFlavor = { source, flavor ->
                surface?.insertTex(placement, source, ui.color, flavor)
                ui.texPlacement = null
            },
            onConfirmFull = { source, flavor, color ->
                surface?.insertTex(placement, source, color, flavor)
                ui.texPlacement = null
            },
            onConfirmStudio = { source, flavor, color, align, fontSizePt, bgColor ->
                surface?.insertTex(placement, source, color, flavor, fontSizePt, align, bgColor)
                ui.texPlacement = null
            },
            onDismiss = { ui.texPlacement = null },
        )
    }
    DialogPresence(ui.expandedMathStudio && (ui.editingMathBlock != null || ui.editingTexImage != null)) {
        val target = rememberClosingArgument(ui.editingMathBlock ?: ui.editingTexImage) ?: return@DialogPresence
        val data = target.toAndroidMathData() ?: return@DialogPresence
        var fittedBounds by remember(target) { mutableStateOf(data.bounds) }
        LatexDialog(
            initial = data.source,
            initialFlavor = data.flavor,
            initialColor = data.color,
            initialAlign = data.align,
            initialFontSizePt = data.fontSizePt,
            initialBackgroundColor = data.backgroundColor,
            initialBounds = fittedBounds,
            title = if (data.isLegacyTex) "Formula Studio (.xopp)" else "Formula Studio",
            confirmLabel = "Save",
            onBoundsChanged = { fittedBounds = it },
            onConfirm = {},
            onConfirmStudio = { source, flavor, color, align, fontSizePt, bgColor ->
                val updated = applyAndroidMathData(
                    target,
                    data.copy(
                        source = source, flavor = flavor, color = color, align = align,
                        fontSizePt = fontSizePt, backgroundColor = bgColor, bounds = fittedBounds,
                    ),
                )
                val targetSurface = ui.pane(ui.livingEditorPaneIndex).surface
                if (target is com.mobixournal.format.model.MathBlockElement && updated is com.mobixournal.format.model.MathBlockElement) {
                    targetSurface?.replaceMathBlock(target, updated)
                    ui.editingMathBlock = updated
                } else if (target is com.mobixournal.format.model.TexImageElement && updated is com.mobixournal.format.model.TexImageElement) {
                    targetSurface?.replaceTexImage(target, updated)
                    ui.editingTexImage = updated
                }
                ui.expandedMathStudio = false
            },
            onDismiss = { ui.expandedMathStudio = false },
        )
    }
    DialogPresence(ui.showSaveAs) {
        SaveAsDialog(
            initialName = currentSaveName(),
            initialFormat = currentSaveFormat(),
            onConfirm = { filename, format -> ui.showSaveAs = false; onSaveAs(filename, format) },
            onDismiss = { ui.showSaveAs = false },
        )
    }
    ExportAsHost(
        open = ui.exportAsOpen,
        onPng = onExportPagePng,
        onSvg = onExportPageSvg,
        onPortable = onSavePortableCopy,
        onDismiss = { ui.exportAsOpen = false },
    )
    ExportPdfHost(
        open = ui.exportPdfOpen,
        pageCount = surface?.pageCount() ?: 0,
        currentPage = surface?.currentPageIndex() ?: 0,
        onExport = { pages ->
            ui.exportPdfOpen = false
            onExportPdf(pages)
        },
        onDismiss = { ui.exportPdfOpen = false },
    )
    DialogPresence(exportGaps.isNotEmpty()) {
        // Held so the gaps the dialog lists stay put for the closing animation: the caller clears the
        // list the moment the user acknowledges it.
        val gaps = rememberClosingArgument(exportGaps.takeIf { it.isNotEmpty() }) ?: return@DialogPresence
        ExportGapsDialog(gaps = gaps, onDismiss = onDismissExportGaps)
    }
    DialogPresence(pendingOpenNotice != null) {
        // Held so the dialog keeps its subject while it closes: the flag clears on the answer, and the
        // window is still playing its way out.
        val notice = rememberClosingArgument(pendingOpenNotice)
        if (notice != null) {
            NewerAppConsentDialog(
                name = notice.name,
                title = notice.title,
                body = notice.body,
                confirmLabel = notice.confirmLabel,
                onConfirm = onConfirmNewerAppConsent,
                onDismiss = onDismissNewerAppConsent,
            )
        }
    }
    DialogPresence(ui.showScaleneAnglesDialog) {
        ScaleneAnglesDialog(
            angleA = settings.scaleneAngleA,
            angleB = settings.scaleneAngleB,
            angleC = settings.scaleneAngleC,
            onConfirm = { a, b, c ->
                ui.showScaleneAnglesDialog = false
                val updated = settings.copy(
                    triangleKind = TriangleKind.SCALENE,
                    scaleneAngleA = a,
                    scaleneAngleB = b,
                    scaleneAngleC = c,
                )
                onSettingsChange(updated)
                surface?.activateTool(EditorTool.TRIANGLE, ui, updated, onSettingsChange)
            },
            onDismiss = { ui.showScaleneAnglesDialog = false },
        )
    }
    DialogPresence(ui.showTrapezoidAnglesDialog) {
        TrapezoidAnglesDialog(
            angleA = settings.trapezoidAngleA,
            angleB = settings.trapezoidAngleB,
            onConfirm = { a, b ->
                ui.showTrapezoidAnglesDialog = false
                val updated = settings.copy(
                    trapezoidKind = TrapezoidKind.SCALENE,
                    trapezoidAngleA = a,
                    trapezoidAngleB = b,
                )
                onSettingsChange(updated)
                surface?.activateTool(EditorTool.TRAPEZOID, ui, updated, onSettingsChange)
            },
            onDismiss = { ui.showTrapezoidAnglesDialog = false },
        )
    }
    DialogPresence(ui.plotPlacement != null) {
        // Held so the box the press reserved is still the box the answer lands in while the card fades.
        val placed = rememberClosingArgument(ui.plotPlacement)
        // Held so an editor opened on a plot still edits *that* plot while it closes, rather than
        // slipping back to the "new plot" face mid-fade.
        val targetPlot = rememberClosingArgument(ui.editingPlot)
        AdvancedFunctionGraphDialog(
            initialCurves = targetPlot?.let { p ->
                p.curves.map { c ->
                    PlotCurve(
                        source = c.source,
                        color = c.color,
                        lineStyle = c.lineStyle,
                        label = "f",
                        kind = c.kind,
                        sourceY = c.sourceY,
                    )
                }
            },
            initialXMin = targetPlot?.xMin,
            initialXMax = targetPlot?.xMax,
            initialShowCriticalPoints = targetPlot?.showCriticalPoints,
            initialIncludeDerivative = targetPlot?.includeDerivative,
            initialIncludeSummary = targetPlot?.summaryText != null,
            initialInfoSide = targetPlot?.infoSide,
            initialShade = targetPlot?.shadeIntegral,
            // The preview draws at the width the insertion will use: the tool's width, unchanged, which is
            // the number `nominalShapeWidthPt()` hands `insertPlotElement` (docs/stack.md, one width source).
            strokeWidthPt = ui.width.toDouble(),
            onConfirm = { curves, xMin, xMax, showCriticalPoints, includeDerivative, includeSummary, infoSide, shadeIntegral ->
                val box = placed?.bounds
                ui.plotPlacement = null
                val editing = ui.editingPlot
                ui.editingPlot = null
                if (editing != null) {
                    val updated = PlotElementFactory.applyPlotEdit(
                        original = editing,
                        editedCurves = curves,
                        xMin = xMin,
                        xMax = xMax,
                        showCriticalPoints = showCriticalPoints,
                        includeDerivative = includeDerivative,
                        includeSummary = includeSummary,
                        shadeIntegral = shadeIntegral,
                        infoSide = infoSide,
                    )
                    surface?.replacePlotElement(editing, updated)
                } else {
                    ui.tool = EditorTool.SELECT
                    surface?.selectMode = true
                    surface?.placeKind = null
                    surface?.insertPlotElement(
                        curves = curves,
                        xMin = xMin,
                        xMax = xMax,
                        showCriticalPoints = showCriticalPoints,
                        includeDerivative = includeDerivative,
                        includeSummary = includeSummary,
                        shadeIntegral = shadeIntegral,
                        infoSide = infoSide,
                        bounds = box,
                        pageIndex = placed?.pageIndex,
                    )
                    // The slot **stays in hand**, as on the window: the graph lands selected, and the press
                    // that means "this graph" is the pick (`beginPlacementPress`), not another placement — so
                    // there is nothing to hand to Select.
                }
            },
            onDismiss = {
                ui.plotPlacement = null
                ui.editingPlot = null
            },
        )
    }
    DialogPresence(ui.bookmarkPage != null) {
        // Bookmarks are app-side navigation state (see PageBookmarks): the dialog only says what the
        // list became, and the pane persists it against the document it is showing. The page being
        // bookmarked is held past the flag so the dialog keeps it while it closes.
        val page = rememberClosingArgument(ui.bookmarkPage) ?: return@DialogPresence
        val existing = pane.bookmarks.firstOrNull { it.page == page }
        PageBookmarkDialog(
            page = page,
            existing = existing,
            initialColor = PageBookmarks.nextColor(pane.bookmarks),
            onSave = { label, color ->
                ui.bookmarkPage = null
                pane.onBookmarksChange?.invoke(PageBookmarks.with(pane.bookmarks, page, label, color))
            },
            onDelete = {
                ui.bookmarkPage = null
                pane.onBookmarksChange?.invoke(PageBookmarks.without(pane.bookmarks, page))
            },
            onDismiss = { ui.bookmarkPage = null },
        )
    }
    DialogPresence(ui.showPenParametersDialog) {
        PenParametersDialog(
            minimumPressure = settings.minimumPressure,
            pressureMultiplier = settings.pressureMultiplier,
            pressureEnabled = settings.pressureEnabled,
            presets = settings.penPresets,
            selectedPresetId = settings.selectedPenPresetId,
            onConfirm = { minP, mult, presets, selectedId ->
                ui.showPenParametersDialog = false
                val updated = settings.copy(
                    minimumPressure = minP,
                    pressureMultiplier = mult,
                    penPresets = presets,
                    selectedPenPresetId = selectedId,
                )
                onSettingsChange(updated)
                surface?.applySettings(updated)
            },
            onDismiss = { ui.showPenParametersDialog = false },
        )
    }
    PageRangeHost(ui, surface, pane.pageCount, pane.currentPage)
    PageSetupDialog(
        open = ui.showPageSetupDialog,
        initialWidthPt = pane.pageSize?.first ?: settings.defaultPageWidthPt,
        initialHeightPt = pane.pageSize?.second ?: settings.defaultPageHeightPt,
        defaultWidthPt = settings.defaultPageWidthPt,
        defaultHeightPt = settings.defaultPageHeightPt,
        defaultStyle = settings.defaultPageStyle,
        defaultRulingMm = settings.defaultPageRulingMm,
        defaultColor = settings.defaultPageColor,
        unit = settings.pageSizeUnit,
        backgroundStyle = pane.backgroundStyle,
        backgroundConfig = pane.backgroundConfig,
        backgroundColor = pane.backgroundColor,
        onUnit = { unit -> onSettingsChange(settings.copy(pageSizeUnit = unit)) },
        onApply = { w, h, style, config, color ->
            ui.showPageSetupDialog = false
            if (pane.pageSize != null) surface?.setPageSize(w, h)
            if (style != null) {
                surface?.setPageBackgroundStyle(style)
                surface?.setPageBackgroundConfig(config)
                surface?.setPageBackgroundColor(color)
            }
        },
        onSaveAsDefault = { w, h, style, rulingMm, color ->
            onSettingsChange(
                settings.copy(
                    defaultPageWidthPt = w,
                    defaultPageHeightPt = h,
                    defaultPageStyle = style ?: settings.defaultPageStyle,
                    defaultPageRulingMm = if (style != null) rulingMm else settings.defaultPageRulingMm,
                    defaultPageColor = if (style != null) color else settings.defaultPageColor,
                ),
            )
        },
        onStationery = { kind -> surface?.applyStationery(kind) },
        onDismiss = { ui.showPageSetupDialog = false },
    )
    EyedropperOverlay(ui = ui, surface = surface)
}

/**
 * The selection and placement bars: the contextual action bars for select tools and text selections.
 * Extracted from [EditorOverlays] to keep the dispatcher small.
 */
@Composable
private fun BoxScope.SelectionOverlays(
    ui: EditorUiState,
    pane: PaneState,
    barModifier: Modifier,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    val surface = pane.surface
    // What Select text (PDF) can do on this page: a pill over the sheet, only while that tool is in hand.
    PdfTextReadinessNotice(ui, pane)
    // The element selection's own bar is no longer here: it floats beside the selection itself
    // (see [SelectionActionAnchor], rendered by each pane). What stays at the bottom edge are the
    // mode bars — the marquee's paste/region actions, table insert and PDF-text selection —
    // none of which belong to a selected element.
    // Paste is deliberately not in this bar: it acts on the document rather than on a region, so it
    // rides with Copy and Cut in the selection action bar ([SelectionActionAnchor]) — where it also
    // stays reachable while something is selected. What is left here is the region bar itself.
    DialogPresence(!pane.hasSelection && ui.tool in MARQUEE_TOOLS && pane.hasBackgroundRegion) {
        SelectModeBar(
            modifier = barModifier.liquidGlassSpringAnimation(
                origin = TransformOrigin(0.5f, 1f),
                role = DesignTokens.GlassMotion.SurfaceRole.POPOVER,
            ),
            hasRegion = true,
            onCopyRegion = { surface?.captureBackgroundRegion() },
            onCutRegion = { surface?.cutBackgroundRegion() },
            onClearRegion = { surface?.clearBackgroundRegion() },
        )
    }
    DialogPresence(ui.tool == EditorTool.TABLE && !pane.hasSelection) {
        TableModeBar(
            rows = settings.tableRows,
            cols = settings.tableCols,
            hasHeader = settings.tableHeader,
            onRowsChange = { onSettingsChange(settings.copy(tableRows = it)) },
            onColsChange = { onSettingsChange(settings.copy(tableCols = it)) },
            onHasHeaderChange = { onSettingsChange(settings.copy(tableHeader = it)) },
            onDone = { surface?.activateTool(EditorTool.PEN, ui, settings, onSettingsChange) },
            modifier = barModifier.liquidGlassSpringAnimation(
                origin = TransformOrigin(0.5f, 1f),
                role = DesignTokens.GlassMotion.SurfaceRole.POPOVER,
            ),
        )
    }
}

/**
 * Splits a transfer status label such as `"Opening Notes.mobix…"` into a concise verb (`"Opening"`)
 * and an optional extension-free document name (`"Notes"`). Labels without a clear target fall back
 * to a single trimmed line with no secondary detail.
 */
internal fun splitTransferLabel(label: String): Pair<String, String?> {
    val cleaned = label.trim().trimEnd('…').trimEnd('.').trim()
    val spaceIndex = cleaned.indexOf(' ')
    if (spaceIndex <= 0 || spaceIndex == cleaned.lastIndex) return cleaned to null
    val verb = cleaned.substring(0, spaceIndex)
    val rest = cleaned.substring(spaceIndex + 1).trim()
    if (rest.isEmpty()) return verb to null
    return verb to displayDocumentTitle(rest)
}

/**
 * A modal "please wait" card for a document transfer. Reading or writing a file on a mounted remote
 * share (SSHFS, FTP, cloud) can take seconds, so the wait is shown with the app's floating glass
 * material rather than looking like a hang.
 */
@Composable
fun TransferOverlay(label: String) {
    val (verb, detail) = splitTransferLabel(label)
    val ink = rememberChromeInk()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalScrim.copy(alpha = ModalScrim.alpha * 0.55f))
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        FloatingSurface(
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .liquidGlassSpringAnimation(
                    origin = TransformOrigin(0.5f, 0.5f),
                    role = DesignTokens.GlassMotion.SurfaceRole.DIALOG,
                ),
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                )
                androidx.compose.foundation.layout.Column(
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = verb,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (detail != null) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = ink.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
