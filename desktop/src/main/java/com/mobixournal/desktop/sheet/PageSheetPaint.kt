package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.pagePointOf
import com.mobixournal.desktop.ink.StrokePathCache
import com.mobixournal.desktop.audio.DesktopKaraoke
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import com.mobixournal.desktop.shell.DesktopDiagnostics
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.Vec2

/**
 * This canvas's sheet, painted: the values `SheetCanvas` already holds, gathered into [paintSheet]'s call.
 *
 * Its own file because the surface that owns a page must stay layout and wiring (`SourceStructureTest` caps a
 * function's length), and because the readings gathered here are the ones that only exist **while a gesture
 * runs**: the grab line, the live vertical-space shift, the region being traced, the guide and its aim, the
 * magnetic bands, the living preview. Taking them at paint time is what lets a drag recompose the surface
 * without the composable carrying a gesture's state.
 *
 * `drafts` is handed the two lists **themselves**, not copies: their identity is what the painted geometry is
 * cached by (`StrokePathCache`), so a fresh list per frame would miss on every paint.
 */
internal fun DrawScope.paintSheetOf(
    sheetPicture: PagePicture,
    page: Page,
    sheet: SheetLayout,
    tab: DesktopTab,
    tool: DesktopTool,
    ink: DesktopInk,
    shapeInk: DesktopInk,
    circuitKind: ShapeKind,
    measurer: TextMeasurer,
    density: Float,
    draft: SnapshotStateList<InkSample>,
    penDraft: SnapshotStateList<InkSample>,
    pointer: PenPointer,
    editingText: Element?,
    karaoke: DesktopKaraoke?,
    paintProbe: ((List<List<InkSample>>, Long) -> Unit)?,
) {
    val connectorKind = markKindFor(tool, circuitKind)
    // Diagnose-only: **two drafts alive at once** while the pen owns the contact. The mouse's copy of a
    // stroke and the driver's own samples are two different tracks — one unfiltered, one low-passed — and a
    // frame that paints both shows the line doubled and offset, which reads as the stroke warping and then
    // snapping back. Nothing else in the window can see that collision, because both lists are valid.
    if (DesktopDiagnostics.enabled && pointer.owns.value && draft.isNotEmpty() && penDraft.isNotEmpty()) {
        DesktopDiagnostics.draftMismatch("two drafts painted: mouse=${draft.size} pen=${penDraft.size}")
    }
    paintSheet(
        sheetPicture = sheetPicture,
        page = page,
        viewport = sheet.viewport,
        zoom = sheet.zoom,
        density = density,
        // Every slot that places something with pins marks what it can join — a connector's targets while the
        // gesture runs, and an **armed** slot's marks before the hand goes down; a **selected** element's marks
        // are the selection's own (`FigurePins.selectionMarks`), drawn beside them.
        connectorKind = connectorKind,
        measurer = measurer,
        backdrop = tab.document.backdrop,
        hiddenLayers = tab.hiddenOn(tab.page),
        tool = tool,
        ink = ink,
        shapeInk = shapeInk,
        drafts = listOf(draft, penDraft),
        grabLineY = pointer.grabLine.value,
        liveShift = pointer.liveShift.value,
        liveSelection = pointer.liveSelection.value,
        guide = tab.guide?.takeIf { it.page == tab.page },
        guideAim = pointer.guideAim.value?.takeIf { it.pose.page == tab.page },
        selection = tab.selection,
        magnetTargets = tab.magnetTargets,
        hoverPinPoint = connectorKind?.let { pointer.hover.value }?.let { at ->
            val (x, y) = pagePointOf(at.x, at.y, density, sheet.viewport)
            Vec2(x, y).takeIf { x in 0.0..page.width && y in 0.0..page.height }
        },
        selectionPinPointer = tab.selectionPinPointer,
        draftPinSpan = tab.draftPinSpan,
        previewRegion = pointer.previewRegion.value,
        backgroundRegion = tab.backgroundRegion,
        previewLiving = pointer.previewLiving.value,
        pdfBands = pointer.pdfBands.value,
        paintProbe = paintProbe,
        skip = editingText,
        karaoke = karaoke,
        selectedSplineNodeIndex = tab.selectedSplineNodeIndex,
        heldConsumedRefs = tab.heldConsumedRefs,
    )
    paintShapeSnapGuide(pointer.shapeSnapGuide.value, sheet.viewport, density, measurer)
}
