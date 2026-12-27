package com.mobixournal.desktop.sheet

import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.strokeOf
import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.audio.withAudio
import com.mobixournal.format.model.Tool
import com.mobixournal.render.StrokePrecision
import com.mobixournal.render.StrokeSimplifier

/**
 * Builds a transient intermediate [DesktopDocument.Snapshot] containing the simplified raw
 * freehand stroke on top of [before], so the first Undo after a shape snap restores the user's
 * original ink while the second Undo removes it.
 */
internal fun recordMaybeSnapped(
    tab: DesktopTab,
    before: DesktopDocument.Snapshot,
    pageIndex: Int,
    snapped: Boolean,
    rawSamples: List<InkSample>,
    drawnTool: Tool,
    ink: DesktopInk,
    zoom: Float,
    density: Float,
    precision: StrokePrecision,
) {
    val intermediate = if (snapped) {
        rawSnapIntermediate(tab, before, pageIndex, rawSamples, drawnTool, ink, zoom, density, precision)
    } else {
        null
    }
    if (intermediate != null) tab.recordWithIntermediate(before, intermediate) else tab.record(before)
}

internal fun rawSnapIntermediate(
    tab: DesktopTab,
    before: DesktopDocument.Snapshot,
    pageIndex: Int,
    rawSamples: List<InkSample>,
    drawnTool: Tool,
    ink: DesktopInk,
    zoom: Float,
    density: Float,
    precision: StrokePrecision,
): DesktopDocument.Snapshot? {
    if (rawSamples.isEmpty()) return null
    val basePage = before.overlay[pageIndex] ?: before.model.pages.getOrNull(pageIndex) ?: return null
    val rawStroke = strokeOf(drawnTool, ink.colour, ink.width, rawSamples, ink.lineStyle) ?: return null
    val simplified = rawStroke.copy(
        points = StrokeSimplifier.simplify(
            rawStroke.points,
            StrokeSimplifier.toleranceFor(zoom * density, precision),
        ),
    )
    val stamped = DesktopAudioSession.stamp(tab)?.let { simplified.withAudio(it) } ?: simplified
    val nextPage = basePage.withElement(stamped, tab.inkLayer(basePage))
    return DesktopDocument.snapshotWithPage(before, pageIndex, nextPage)
}
