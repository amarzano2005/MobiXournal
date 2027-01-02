package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.ink.eraserMode
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.EraseBatch
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.PenContactStream
import com.mobixournal.desktop.ink.PenPacketStroke
import com.mobixournal.desktop.ink.PressureFeel
import com.mobixournal.desktop.ink.activeTool
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.pagePointOf
import com.mobixournal.desktop.ink.shapeStroke
import com.mobixournal.desktop.ink.strokeOf
import com.mobixournal.desktop.ink.warmInk
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.io.DesktopPdfTextSelect
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.input.pointer.PointerInputChange
import com.mobixournal.audio.withAudio
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ContextShapeSnap
import com.mobixournal.render.FigureKind
import com.mobixournal.render.FigurePins
import com.mobixournal.render.InkEvent
import com.mobixournal.render.MagneticHighlighter
import com.mobixournal.render.MultiStrokeRecognizer
import com.mobixournal.render.InkPointer
import com.mobixournal.render.InkPointerPhase
import com.mobixournal.render.RecognitionContext
import com.mobixournal.render.ShapeCandidate
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.InkPointerRouter
import com.mobixournal.render.ElementBounds
import com.mobixournal.render.PageEraser
import com.mobixournal.render.PageSelection
import com.mobixournal.render.ParametricShapes
import com.mobixournal.render.PointerKind
import com.mobixournal.render.SelectionOps
import com.mobixournal.render.ShapeAdjuster
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.rectRegion
import com.mobixournal.render.RecognisedFigure
import com.mobixournal.render.ShapeDwell
import com.mobixournal.render.ShapeRecognizer
import com.mobixournal.render.ShapeSnapGuide
import com.mobixournal.render.StrokeSmoother
import com.mobixournal.render.StrokeSimplifier
import kotlin.math.hypot
import com.mobixournal.render.effectiveEraserRadiusPt

/**
 * One drag, as the shared router sees it: the samples collected so far and the page they are being
 * drawn on.
 *
 * [drawing] is the router's own "a stroke really started" state *and* the sheet check — a press that
 * lands on the desk starts nothing, because the desk is not paper. The samples are page points already,
 * so the canvas can paint them every frame and the lift can hand them straight to [strokeOf].
 */
internal class PageInkGesture(
    private val tab: DesktopTab,
    private val tool: DesktopTool,
    private val ink: DesktopInk, private val eraserWidth: Float = com.mobixournal.design.PenPalette.DEFAULT_ERASER_WIDTH,
    /**
     * The viewport in force **now**, not the one at press time: a tablet packet can arrive after a
     * zoom, and the page point it maps to must be the one the reader is looking at.
     */
    private val view: () -> Viewport,
    private val pageW: Float,
    private val pageH: Float,
    private val density: Float,
    private val draft: SnapshotStateList<InkSample>,
    private val onEdited: (Int) -> Unit,
    /** The pen's own reading, when the window has a stream — see [inkPointer]. */
    private val pen: PenContactStream? = null,
    /**
     * Whether the press itself opens the stroke.
     *
     * False for the window's mouse: a click selects, so a drag has to cross the tap slop before it is
     * ink. **True for the tablet's packets**, because there a press is a pen on paper — a touch that
     * never travels is a dot, exactly as it is on the tablet, and a very light stroke is no longer
     * discarded for having moved less than a mouse's slop.
     */
    private val startOnDown: Boolean = false,
    /**
     * The magnetic highlighter's preview, in page points — the bands this drag would commit.
     *
     * Shared with the sheet (`PenPointer.pdfBands`) so the preview is painted **in place of** the freehand
     * path: what a snapped highlight shows is what its lift writes. Null on a canvas that has no such
     * preview to publish.
     */
    private val bands: MutableState<List<MagneticHighlighter.Band>>? = null,
    /** When this stroke is recognised — the lift and the resting tip never both, see [ShapeRecognition]. */
    private val recognition: ShapeRecognition = ShapeRecognition.OFF,
    private val recognitionSensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY,
    private val defaultFigureAspectLock: Boolean = true,
    private val snapToGrid: Boolean = false,
    private val shapeSnapGuide: MutableState<ShapeSnapGuide?>? = null,
) {
    private val pageWidth = pageW.toDouble()
    private val pageHeight = pageH.toDouble()
    private val smoother = StrokeSmoother()
    private var precision = PressureFeel.strokePrecision
    // Both input adapters pass raw readings. Filtering happens once after smoothing.
    private val router = InkPointerRouter(
        activeTool = { tool.activeTool() },
        startOnDown = startOnDown,
        pressureEnabled = true,
        pressureMultiplier = 1f,
        minimumPressure = 0f,
    )

    /** True while a stroke this gesture started is on the sheet and will be committed. */
    var drawing: Boolean = false
        private set

    /** True once this gesture has taken its one undo step: an eraser drag is one step, not one per bite. */
    private var recorded = false

    /**
     * The figure a **dwell** put on the sheet, and the hand's own samples it replaced.
     *
     * Null whenever the preview is the ink as drawn. The pair is what makes the snap a preview and not a
     * rewrite: a stroke that grows after it gets [drawnSamples] back, and the lift commits the figure
     * that was found rather than re-recognising its clean geometry (four corners plus a closing repeat is
     * a round set for the circle fit, which is how a held square used to come back a circle).
     */
    private var dwellFigure: RecognisedFigure? = null
    private var dwellBaseFigure: RecognisedFigure? = null
    private var dwellAnchorX = 0.0
    private var dwellAnchorY = 0.0
    private var drawnSamples: List<InkSample> = emptyList()
    private var dwellCandidates: List<ShapeCandidate> = emptyList()
    private var dwellSelectedIndex: Int = 0
    private var dwellConsumedPrevious: Int = 0
    private var dwellKeepInk: Boolean = false
    private val guideStabilizer = com.mobixournal.render.ShapeGuideStabilizer()

    /**
     * When the tip last **moved** ([ShapeDwell.SLOP_PT] away from the anchor), on the monotonic clock
     * the dwell is measured with — and where that anchor is.
     *
     * Not the newest sample's age: a Wintab driver keeps sending packets while the pen rests on the
     * glass, at its own rate and with the same position, so stamping the clock on every sample made the
     * dwell impossible to reach — the tip was reported "resting" only because no packet arrived, which
     * on a real tablet is the one thing it does send. A repeat sample inside the slop leaves the clock
     * alone, exactly as it leaves the slate's timer armed (`docs/shape-perfection-engine.md`).
     */
    private var lastSampleNanos = 0L
    private var anchorX = 0.0
    private var anchorY = 0.0
    private var lastTip: Pair<Double, Double>? = null

    /** The bites gathered for this frame: one page edit per frame, not one per pointer move. */
    private val eraser = EraseBatch()

    fun down(change: PointerInputChange, buttons: Int) {
        // A read-only document takes no press: nothing is drawn, so nothing has to be thrown away on the
        // lift, and the page stays exactly what the file says it is.
        if (tab.document.readOnly) return
        recorded = false
        feed(change, InkPointerPhase.DOWN, buttons)
    }

    fun move(change: PointerInputChange, buttons: Int) = feed(change, InkPointerPhase.MOVE, buttons)

    fun up(change: PointerInputChange, buttons: Int) {
        dwellCheck()
        feed(change, InkPointerPhase.UP, buttons)
        // The last few bites of a drag are always applied: a lift never leaves ink half rubbed out.
        flushErase()
    }

    /**
     * A sample that is already in the router's vocabulary — the tablet's own packet, in view pixels.
     *
     * This is the entry point a stroke is drawn from when the pen's stream exists: the packet carries
     * its own position and pressure, so nothing here depends on the mouse message Windows may or may not
     * have sent for the same contact.
     */
    fun down(pointer: InkPointer) {
        if (tab.document.readOnly) return
        recorded = false
        handle(router.onPointer(pointer.copy(phase = InkPointerPhase.DOWN)))
    }

    fun move(pointer: InkPointer, force: Boolean = true) =
        handle(router.onPointer(pointer.copy(phase = InkPointerPhase.MOVE)), force)

    fun up(pointer: InkPointer) {
        // A hand that rested and then lifted may send no further sample, so the dwell is offered here
        // too — before the lift, so the figure is what the commit sees.
        dwellCheck()
        handle(router.onPointer(pointer.copy(phase = InkPointerPhase.UP)))
        flushErase()
    }

    /**
     * Offer a resting stroke to the recogniser and put the figure on the sheet as a **preview**.
     *
     * Rest is the one event with no sample to wait for, so this is called from the canvas's silent
     * timer (`PageCanvas`), from the packet path's flush, and once before a lift. A no-op while the
     * stroke is still growing, while a preview is already on the sheet, and for a tool that lays no ink.
     *
     * The preview is the **same draft list** the sheet paints, so what is previewed is what the lift
     * writes: the figure's own points, all at the width the stroke was drawn at.
     */
    fun dwellCheck(nowNanos: Long = System.nanoTime()) {
        if (recognition != ShapeRecognition.ON_HOLD) return
        if (!drawing || dwellFigure != null || dwellKeepInk) return
        if (nowNanos - lastSampleNanos < ShapeDwell.MS_NANOS) return
        if (tool.inkTool() == null) return
        val samples = draft.toList()
        if (samples.size < 3) return
        val width = ink.width.toDouble()
        val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
        val average = points.map { it.width }.average()
        val page = runCatching { tab.document.page(tab.page) }.getOrNull()
        val layerElements = page?.let { p ->
            p.layers.getOrNull(tab.inkLayer(p).coerceIn(0, (p.layers.size - 1).coerceAtLeast(0)))?.elements
        }.orEmpty()
        val match = ShapeDwell.figureFor(
            previousElements = layerElements,
            samples = points,
            widthPt = average,
            color = ink.colour,
            lineStyle = ink.lineStyle,
            sensitivity = recognitionSensitivity,
            zoom = view().zoom,
            calibration = tab.shapeCalibration,
        ) ?: return
        val ctx = collectDesktopContextSnap(tab, tab.page, snapToGrid, view().zoom, isHold = true, viewport = view(), activeSnapKey = guideStabilizer.activeKey)
        val snapped = if (ctx != null) ContextShapeSnap.snap(match.figure, ctx) else com.mobixournal.render.AdjustResult(match.figure, null)
        drawnSamples = samples
        dwellBaseFigure = snapped.figure
        dwellAnchorX = anchorX
        dwellAnchorY = anchorY
        dwellFigure = snapped.figure
        dwellCandidates = match.candidates
        dwellSelectedIndex = 0
        dwellConsumedPrevious = match.consumedPreviousCount
        dwellKeepInk = false
        updateHeldConsumedRefs(tab, tab.page, match.consumedPreviousCount)
        shapeSnapGuide?.value = guideStabilizer.update(snapped.guide, nowNanos)
        replaceDraftWithFigure(snapped.figure, average, samples.last().pointer)
        tab.shapeCandidates.beginHold(match.candidates, 0) { picked -> applyHoldCandidate(picked) }
    }

    private fun applyHoldCandidate(index: Int) {
        val chosen = dwellCandidates.getOrNull(index) ?: return
        dwellSelectedIndex = index
        if (chosen.isKeepInk) {
            dwellFigure?.kind?.let { tab.recordShapeRejection(it) }
            dwellKeepInk = true
            dwellFigure = null
            dwellBaseFigure = null
            dwellConsumedPrevious = 0
            updateHeldConsumedRefs(tab, tab.page, 0)
            shapeSnapGuide?.value = null; guideStabilizer.reset()
            draft.clear()
            draft.addAll(drawnSamples)
            return
        }
        val fig = chosen.figure ?: return
        val ctx = collectDesktopContextSnap(tab, tab.page, snapToGrid, view().zoom, isHold = true, viewport = view(), activeSnapKey = guideStabilizer.activeKey)
        val snapped = if (ctx != null) ContextShapeSnap.snap(fig, ctx) else com.mobixournal.render.AdjustResult(fig, null)
        dwellKeepInk = false
        dwellBaseFigure = snapped.figure
        dwellFigure = snapped.figure
        dwellConsumedPrevious = chosen.consumedPreviousCount
        updateHeldConsumedRefs(tab, tab.page, chosen.consumedPreviousCount)
        shapeSnapGuide?.value = guideStabilizer.update(snapped.guide, System.nanoTime())
        val avg = if (drawnSamples.isEmpty()) ink.width.toDouble() else drawnSamples.map { ink.width.toDouble() * it.factor }.average()
        val pointer = drawnSamples.lastOrNull()?.pointer ?: return
        replaceDraftWithFigure(snapped.figure, avg, pointer)
    }

    private fun replaceDraftWithFigure(figure: RecognisedFigure, averageWidth: Double, pointer: InkPointer) {
        val width = ink.width.toDouble()
        val factor = if (width > 0.0) (averageWidth / width).toFloat() else 1f
        draft.clear()
        draft.addAll(figure.points.map { point -> InkSample(point.x, point.y, factor, pointer) })
    }

    /**
     * A gesture that ended without the router saying so leaves no ink behind — **its own** ink.
     *
     * [draft] is this gesture's list and no other path writes to it (`PageCanvas` gives the tablet's
     * packets a draft of their own), so a Compose gesture that stands aside for the pen cannot take a
     * sample away from the stroke the pen is still drawing.
     */
    fun cancel() {
        router.reset()
        drawing = false; dwellFigure = null; dwellBaseFigure = null; shapeSnapGuide?.value = null; guideStabilizer.reset(); drawnSamples = emptyList()
        dwellCandidates = emptyList(); dwellSelectedIndex = 0; dwellConsumedPrevious = 0; dwellKeepInk = false
        draft.clear()
        if (bands?.value?.isNotEmpty() == true) bands.value = emptyList()
        eraser.clear()
    }

    /**
     * End the stroke where it is, as the lift would — for a stroke whose lift never arrived.
     *
     * The packets' path ends a stroke on the driver's own lift; when that packet does not come, the ink
     * the hand already drew is still the user's, so it is committed at its last sample rather than thrown
     * away. Called from `PenPacketStroke` when the packet stream goes quiet.
     */
    fun finish() {
        if (drawing) {
            dwellCheck()
            commit()
        }
        flushErase()
        cancel()
    }

    private fun feed(change: PointerInputChange, phase: InkPointerPhase, buttons: Int) =
        handle(router.onPointer(inkPointer(change, phase, buttons)))

    /**
     * One Compose pointer, with the pen's own readings folded in where Windows Ink has them.
     *
     * The order matters and is the reason this is one adapter and not two: Windows sends `WM_POINTER`
     * **before** the mouse message it promotes the same contact to, so the newest pen contact belongs to
     * the pointer change being translated. A device that declares no pressure keeps `change.pressure`
     * (which is `1.0`, the tool's width) rather than a zero that would draw nothing, and the eraser end of
     * a pen reclassifies the pointer as [PointerKind.ERASER_TIP] — the router then rubs out, which it
     * would not do for the mouse this driver otherwise looks like.
     */
    /**
     * The pressure a press carries: the pen contact's own when the tablet reported one, otherwise what
     * Compose read (which is 1.0 for a pen Windows only presents as a mouse).
     *
     * Shared with the figure drag, so a shape's width comes from the same number a stroke's first
     * sample would have used (`FigureWidth`, `shapeDrag`).
     */
    fun pressureAt(change: PointerInputChange): Float = pen?.contact()?.pressure ?: change.pressure

    private fun inkPointer(change: PointerInputChange, phase: InkPointerPhase, buttons: Int): InkPointer {
        val contact = pen?.contact()
        return InkPointer(
            id = change.id.value.toInt(),
            x = change.position.x,
            y = change.position.y,
            pressure = pressureAt(change),
            timeMs = change.uptimeMillis,
            tool = if (contact?.eraser == true) PointerKind.ERASER_TIP else change.pointerKind(),
            phase = phase,
            tiltRad = contact?.tiltRad,
            azimuthRad = contact?.azimuthRad,
            buttons = buttons,
        )
    }

    private fun handle(events: List<InkEvent>, force: Boolean = true) {
        for (event in events) {
            when (event) {
                is InkEvent.StrokeStart -> start(event)
                is InkEvent.StrokeSample -> if (drawing) addSample(event.sample, force)
                is InkEvent.StrokeEnd -> {
                    if (drawing) commit()
                    cancel()
                }
                is InkEvent.Erase -> {
                    val (x, y) = pagePointOf(event.x, event.y, density, view())
                    // Several moves arrive per frame; they are queued and swept as one page edit (`EraseBatch`).
                    if (eraser.add(x, y, System.nanoTime())) flushErase()
                }
                is InkEvent.Tap, InkEvent.PanBegin, InkEvent.GestureEnd -> {
                    // The gesture is over: whatever this frame's eraser gathered is still the user's work,
                    // so it is swept before the gesture lets go of it.
                    flushErase()
                    cancel()
                }
                is InkEvent.Pan, is InkEvent.Zoom -> Unit
            }
        }
    }

    /** The press that crossed the tap slop: ink from here on, unless it began on the desk. */
    private fun start(event: InkEvent.StrokeStart) {
        val start = event.start
        val (x, y) = pagePointOf(start.x, start.y, density, view())
        drawing = x in 0.0..pageWidth && y in 0.0..pageHeight
        draft.clear(); dwellFigure = null; dwellBaseFigure = null; shapeSnapGuide?.value = null; drawnSamples = emptyList()
        dwellCandidates = emptyList(); dwellSelectedIndex = 0; dwellConsumedPrevious = 0; dwellKeepInk = false
        updateHeldConsumedRefs(tab, tab.page, 0)
        tab.shapeCandidates.dismiss()
        anchorX = 0.0
        anchorY = 0.0
        lastTip = null
        precision = PressureFeel.strokePrecision
        smoother.reset(precision.stepPxFor(view().zoom * density))
        if (drawing) addSample(start, force = true)
    }

    /**
     * One sample into the draft, and the clock the dwell is measured from.
     *
     * A sample arriving while a figure is previewed means the stroke **grew**: the figure was a preview
     * of a stroke that no longer exists, so the hand's own ink comes back and the dwell starts over.
     */
    private fun addSample(pointer: InkPointer, force: Boolean) {
        val viewport = view()
        val (rawX, rawY) = pagePointOf(pointer.x, pointer.y, density, viewport)
        val (tipX, tipY) = tab.guide.project(tab.page, rawX, rawY)
        val moved = lastTip == null || hypot(tipX - anchorX, tipY - anchorY) >= ShapeDwell.slopPt(viewport.zoom)
        lastTip = tipX to tipY
        val sample = smoother.accept(pointer.x, pointer.y, pointer.pressure, force) ?: return
        val (x0, y0) = pagePointOf(sample.x, sample.y, density, viewport)
        val (x, y) = tab.guide.project(tab.page, x0, y0)
        if (dwellFigure != null) {
            if (!moved) return
            val base = dwellBaseFigure
            if (base != null) {
                val ctx = collectDesktopContextSnap(tab, tab.page, snapToGrid, viewport.zoom, isHold = true, viewport = viewport, activeSnapKey = guideStabilizer.activeKey)
                val adjusted = ShapeAdjuster.adjustWithGuide(base, dwellAnchorX, dwellAnchorY, tipX, tipY, ctx)
                dwellFigure = adjusted.figure; shapeSnapGuide?.value = guideStabilizer.update(adjusted.guide, System.nanoTime())
                val width = ink.width.toDouble()
                val avg = adjusted.figure.points.firstOrNull()?.width ?: width
                replaceDraftWithFigure(adjusted.figure, avg, pointer)
                return
            }
            dwellFigure = null; shapeSnapGuide?.value = null
            draft.clear()
            draft.addAll(drawnSamples)
            drawnSamples = emptyList()
        }
        if (moved) {
            anchorX = tipX
            anchorY = tipY
            lastSampleNanos = System.nanoTime()
        }
        draft.add(InkSample(x, y, PressureFeel.factor(sample.pressure), pointer.copy(pressure = sample.pressure)))
        updateBands()
    }

    /**
     * Keep the magnetic preview in step with the drag.
     *
     * A highlighter over a PDF page's **text layer** previews the bands it would commit, not the wavy hand
     * path (`MagneticHighlighter.bands`); every other tool, every page without text and every drag that
     * crosses none of it answers an empty list, and the freehand preview comes back rather than freezing on
     * a band the lift would not write.
     */
    private fun updateBands() {
        val target = bands ?: return
        val next = if (tool.inkTool() == Tool.HIGHLIGHTER && ink.lineStyle == LineStyle.PLAIN) {
            val words = DesktopPdfTextSelect.wordsOf(tab)
            if (words.isEmpty()) {
                emptyList()
            } else {
                val points = draft.map { StrokePoint(it.x, it.y, ink.width.toDouble()) }
                MagneticHighlighter.bands(points, words)
            }
        } else {
            emptyList()
        }
        if (next != target.value) target.value = next
    }

    /**
     * The lift: the drawn samples become one `Stroke` on the page's top layer, as one edit — and one
     * undo step, recorded with the page as it was before the stroke.
     */
    private fun commit() {
        val drawnTool = tool.inkTool() ?: return
        // A sparse Windows pointer stream can leave the position filter behind the last contact.
        // Keep the actual endpoint on lift only when it continues forward, avoiding jitter hooks.
        if (dwellFigure == null && draft.isNotEmpty()) {
            lastTip?.let { (x, y) ->
                if (shouldSnapEndpointToLastTip(draft, x, y)) {
                    draft[draft.lastIndex] = draft.last().copy(x = x, y = y)
                }
            }
        }
        val samples = draft.toList()
        val keepInk = dwellKeepInk
        val heldConsumed = dwellConsumedPrevious
        val heldCandidates = dwellCandidates
        val heldSelectedIdx = dwellSelectedIndex
        val rawSamples = drawnSamples.ifEmpty { samples }
        tab.flushPendingCalibration()
        val liftCandidates = if (!keepInk && dwellFigure == null && recognition == ShapeRecognition.ON_LIFT) {
            classifyOnLiftOnTab(tab, drawnTool, samples, ink, recognitionSensitivity, view().zoom)
        } else emptyList()
        val onLiftFigure = liftCandidates.firstOrNull()?.figure?.let { f ->
            collectDesktopContextSnap(tab, tab.page, snapToGrid, view().zoom, isHold = false, viewport = view())?.let { ContextShapeSnap.snap(f, it).figure } ?: f
        }
        val activeFigure = if (keepInk) null else (dwellFigure ?: onLiftFigure)
        val activeCandidates = if (heldCandidates.isNotEmpty()) heldCandidates else liftCandidates
        val figure = activeFigure?.takeIf { drawnTool == Tool.PEN }
        dwellFigure = null; dwellBaseFigure = null; shapeSnapGuide?.value = null; guideStabilizer.reset(); drawnSamples = emptyList()
        dwellCandidates = emptyList(); dwellSelectedIndex = 0; dwellConsumedPrevious = 0; dwellKeepInk = false
        updateHeldConsumedRefs(tab, tab.page, 0)
        draft.clear()
        if (drawnTool == Tool.HIGHLIGHTER && ink.lineStyle == LineStyle.PLAIN) {
            val points = samples.map { StrokePoint(it.x, it.y, ink.width.toDouble()) }
            val magnetic = MagneticHighlighter.strokes(points, DesktopPdfTextSelect.wordsOf(tab), ink.colour)
            if (magnetic.isNotEmpty() && commitElements(magnetic)) return
        }
        val index = tab.page
        val before = tab.document.snapshot()
        val z = view().zoom
        if (!keepInk && drawnTool == Tool.PEN && heldConsumed > 0 && activeFigure != null &&
            commitHeldMultiStrokeOnTab(
                tab, ink, index, before, activeFigure, heldConsumed, rawSamples, z, density, precision, defaultFigureAspectLock, onEdited,
            )
        ) {
            publishPostSnapCandidates(index, before, activeCandidates, heldSelectedIdx, rawSamples, drawnTool, z)
            return
        }
        val shape = figure?.let {
            ParametricShapes.elementFor(
                it,
                ink.colour,
                sampleWidth(samples),
                ink.lineStyle,
                aspectLocked = defaultFigureAspectLock,
            )
        }
        if (!keepInk && drawnTool == Tool.PEN && recognition == ShapeRecognition.ON_LIFT) {
            if ((activeFigure == null || activeFigure.kind == FigureKind.LINE) &&
                tryCommitMultiStrokePolygon(index, before, rawSamples)
            ) {
                return
            }
            if (activeFigure == null && (
                    tryCommitTwoSemicircleCircleOnTab(
                        tab, ink, index, before, rawSamples, z, density, precision, recognitionSensitivity, defaultFigureAspectLock, onEdited,
                    ) || tryCommitMultiStrokeArrow(index, before, rawSamples)
                )
            ) {
                return
            }
        }
        val wrote = writeCommittedElement(index, drawnTool, samples, shape, onLiftFigure, activeFigure, z)
        if (!wrote) return
        recordMaybeSnapped(tab, before, index, activeFigure != null, rawSamples, drawnTool, ink, z, density, precision)
        if (activeFigure != null) tab.recordShapeSnap(activeFigure.kind)
        if (activeFigure != null && activeCandidates.size >= 2) {
            publishPostSnapCandidates(index, before, activeCandidates, heldSelectedIdx, rawSamples, drawnTool, z)
        } else {
            tab.shapeCandidates.dismiss()
        }
        onEdited(index)
        tab.warmInk()
    }

    private fun writeCommittedElement(
        index: Int,
        drawnTool: Tool,
        samples: List<InkSample>,
        shape: com.mobixournal.format.model.ParametricShapeElement?,
        onLiftFigure: RecognisedFigure?,
        activeFigure: RecognisedFigure?,
        zoom: Float,
    ): Boolean {
        if (shape != null) {
            return tab.document.editPage(index) { page -> page.withElement(shape, tab.inkLayer(page)) } != null
        }
        val committedSamples = if (onLiftFigure != null && samples.isNotEmpty()) {
            val width = ink.width.toDouble()
            val average = samples.map { width * it.factor }.average()
            val factor = if (width > 0.0) (average / width).toFloat() else 1f
            val pointer = samples.last().pointer
            onLiftFigure.points.map { point -> InkSample(point.x, point.y, factor, pointer) }
        } else {
            samples
        }
        val stroke = strokeOf(drawnTool, ink.colour, ink.width, committedSamples, ink.lineStyle) ?: return false
        val finished = if (activeFigure == null) {
            val tolerance = StrokeSimplifier.toleranceFor(zoom * density, precision)
            stroke.copy(points = StrokeSimplifier.simplify(stroke.points, tolerance))
        } else if (drawnTool == Tool.PEN) {
            stroke.copy(extraAttrs = FigurePins.FIGURE_ATTRS)
        } else stroke
        val stamped = DesktopAudioSession.stamp(tab)?.let { finished.withAudio(it) } ?: finished
        return tab.document.editPage(index) { page -> page.withElement(stamped, tab.inkLayer(page)) } != null
    }

    private fun publishPostSnapCandidates(
        index: Int,
        before: com.mobixournal.desktop.io.DesktopDocument.Snapshot,
        candidates: List<ShapeCandidate>,
        selectedIndex: Int,
        rawSamples: List<InkSample>,
        drawnTool: Tool,
        zoom: Float,
    ) {
        tab.shapeCandidates.recordPostSnap(candidates, selectedIndex) { picked ->
            val cand = candidates.getOrNull(picked) ?: return@recordPostSnap
            if (cand.isKeepInk) candidates.firstOrNull { !it.isKeepInk }?.figure?.kind?.let { tab.recordShapeRejection(it) }
            replacePostSnapCandidateOnTab(
                tab, index, before, cand, rawSamples, drawnTool, ink, zoom, density, precision, defaultFigureAspectLock, onEdited,
            )
        }
    }

    private fun tryCommitMultiStrokePolygon(
        index: Int,
        before: com.mobixournal.desktop.io.DesktopDocument.Snapshot,
        samples: List<InkSample>,
    ): Boolean = commitMultiStrokePolygonOnTab(
        tab, ink, index, before, samples, view().zoom, density, precision, recognitionSensitivity, defaultFigureAspectLock, onEdited,
    )

    private fun tryCommitMultiStrokeArrow(
        index: Int,
        before: com.mobixournal.desktop.io.DesktopDocument.Snapshot,
        samples: List<InkSample>,
    ): Boolean = commitMultiStrokeArrowOnTab(
        tab, ink, index, before, samples, view().zoom, density, precision, recognitionSensitivity, onEdited,
    )

    /** Write [elements] on the page's top layer as one edit and one undo step; false when nothing landed. */
    private fun commitElements(elements: List<com.mobixournal.format.model.Element>): Boolean {
        val index = tab.page
        val before = tab.document.snapshot()
        // A take that is running stamps the same `fn`/`ts` every committed stroke carries, through the one
        // funnel (`DesktopAudioSession.stamp`), so a magnetic band replays like any other ink.
        val stamp = DesktopAudioSession.stamp(tab)
        val written = elements.map { element ->
            if (stamp != null && element is com.mobixournal.format.model.Stroke) element.withAudio(stamp) else element
        }
        val edited = tab.document.editPage(index) { page ->
            written.fold(page) { grown, element -> grown.withElement(element, tab.inkLayer(grown)) }
        }
        if (edited == null) return false
        tab.record(before)
        onEdited(index)
        tab.warmInk()
        return true
    }

    /** The width the drawn samples were laid at — the average the recogniser was handed. */
    private fun sampleWidth(samples: List<InkSample>): Double {
        if (samples.isEmpty()) return ink.width.toDouble()
        return ink.width.toDouble() * samples.map { it.factor.toDouble() }.average()
    }

    /** Apply everything the eraser queued, as **one** page edit and one repaint. */
    private fun flushErase() {
        if (eraser.isEmpty()) return
        eraseSegments(eraser.drainSegments())
    }

    /**
     * Rub out along the swept page segments a frame's hand produced, sized by [effectiveEraserRadiusPt].
     *
     * One copy of the page, one sweep per segment, one picture re-record: sweeping `(prev, curr)` keeps
     * thin shape outlines from slipping between sampled points without paying extra edits per frame.
     */
    private fun eraseSegments(segments: List<Pair<Pair<Double, Double>, Pair<Double, Double>>>) {
        if (segments.isEmpty()) return
        val index = tab.page
        val mode = tool.eraserMode()
        val radius = effectiveEraserRadiusPt(eraserWidth, mode, view().zoom.toDouble())
        val hidden = tab.hiddenOn(index)
        val before = if (recorded) null else tab.document.snapshot()
        val edited = tab.document.editPage(index) { page ->
            var swept = page
            for ((a, b) in segments) {
                swept = PageEraser.eraseSegment(
                    page = swept,
                    x0 = a.first, y0 = a.second, x1 = b.first, y1 = b.second,
                    radius = radius, mode = mode,
                    hiddenLayers = hidden, onlyLayer = tab.inkLayer(swept),
                ) ?: swept
            }
            swept
        }
        if (edited == null) return
        if (before != null) {
            tab.record(before)
            recorded = true
        } else tab.noteSelectionFrame()
        onEdited(index)
    }
}

private fun shouldSnapEndpointToLastTip(draft: List<InkSample>, x: Double, y: Double): Boolean {
    if (draft.size <= 2) return true
    val prev = draft[draft.lastIndex - 1]
    val curr = draft[draft.lastIndex]
    val dx = curr.x - prev.x
    val dy = curr.y - prev.y
    return dx * (x - curr.x) + dy * (y - curr.y) >= 0.0
}
