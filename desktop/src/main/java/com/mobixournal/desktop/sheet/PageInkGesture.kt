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
import com.mobixournal.render.FigureKind
import com.mobixournal.render.FigurePins
import com.mobixournal.render.InkEvent
import com.mobixournal.render.MagneticHighlighter
import com.mobixournal.render.MultiStrokeRecognizer
import com.mobixournal.render.InkPointer
import com.mobixournal.render.InkPointerPhase
import com.mobixournal.render.RecognitionContext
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
import com.mobixournal.render.eraserRadiusPt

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
    private val ink: DesktopInk,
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
        if (!drawing || dwellFigure != null) return
        if (nowNanos - lastSampleNanos < ShapeDwell.MS_NANOS) return
        if (tool.inkTool() == null) return
        val samples = draft.toList()
        if (samples.size < 3) return
        val width = ink.width.toDouble()
        val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
        val average = points.map { it.width }.average()
        val figure = ShapeDwell.figureFor(points, average, recognitionSensitivity, view().zoom) ?: return
        drawnSamples = samples
        dwellBaseFigure = figure
        dwellAnchorX = anchorX
        dwellAnchorY = anchorY
        dwellFigure = figure
        shapeSnapGuide?.value = null
        // `strokeOf` sizes a point from the tool's width times the sample's factor, so the factor is
        // the average the recogniser was given back over that width.
        val factor = if (width > 0.0) (average / width).toFloat() else 1f
        val pointer = samples.last().pointer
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
        drawing = false; dwellFigure = null; dwellBaseFigure = null; shapeSnapGuide?.value = null; drawnSamples = emptyList()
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
        draft.clear(); dwellFigure = null; shapeSnapGuide?.value = null; drawnSamples = emptyList()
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
                val adjusted = ShapeAdjuster.adjustWithGuide(base, dwellAnchorX, dwellAnchorY, tipX, tipY)
                dwellFigure = adjusted.figure; shapeSnapGuide?.value = adjusted.guide
                val width = ink.width.toDouble()
                val avg = adjusted.figure.points.firstOrNull()?.width ?: width
                val factor = if (width > 0.0) (avg / width).toFloat() else 1f
                draft.clear()
                draft.addAll(adjusted.figure.points.map { InkSample(it.x, it.y, factor, pointer) })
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
        // Keep the actual endpoint on lift, without using the zero-pressure release reading.
        if (dwellFigure == null && draft.isNotEmpty()) {
            lastTip?.let { (x, y) -> draft[draft.lastIndex] = draft.last().copy(x = x, y = y) }
        }
        val samples = draft.toList()
        val onLiftFigure = if (dwellFigure == null && recognition == ShapeRecognition.ON_LIFT && samples.size >= 3 &&
            (drawnTool == Tool.PEN || drawnTool == Tool.HIGHLIGHTER)
        ) {
            val width = ink.width.toDouble()
            val points = samples.map { StrokePoint(it.x, it.y, if (drawnTool == Tool.PEN) width * it.factor else width) }
            val average = points.map { it.width }.average()
            ShapeRecognizer.classify(points, average, recognitionSensitivity, view().zoom)
        } else {
            null
        }
        val rawSamples = drawnSamples.ifEmpty { samples }
        val activeFigure = dwellFigure ?: onLiftFigure
        val figure = activeFigure?.takeIf { drawnTool == Tool.PEN }
        dwellFigure = null; dwellBaseFigure = null; shapeSnapGuide?.value = null; drawnSamples = emptyList()
        draft.clear()
        // A **magnetic** highlighter commits the bands the drag crossed — ordinary two-point,
        // constant-width strokes in the picked ink, so a snapped highlight round-trips through `.mobix`
        // and `.xopp` exactly like a band drawn by hand. One page edit, one undo step, and the freehand
        // path is untouched for a drag that is too short, too steep, over no text, or across too many
        // lines (the rules are `MagneticHighlighter`'s own).
        if (drawnTool == Tool.HIGHLIGHTER && ink.lineStyle == LineStyle.PLAIN) {
            val points = samples.map { StrokePoint(it.x, it.y, ink.width.toDouble()) }
            val magnetic = MagneticHighlighter.strokes(points, DesktopPdfTextSelect.wordsOf(tab), ink.colour)
            if (magnetic.isNotEmpty() && commitElements(magnetic)) return
        }
        val index = tab.page
        val before = tab.document.snapshot()
        val shape = figure?.let {
            ParametricShapes.elementFor(
                it,
                ink.colour,
                sampleWidth(samples),
                ink.lineStyle,
                aspectLocked = defaultFigureAspectLock,
            )
        }
        if (drawnTool == Tool.PEN && recognition != ShapeRecognition.OFF) {
            if ((activeFigure == null || activeFigure.kind == FigureKind.LINE) &&
                tryCommitMultiStrokePolygon(index, before, rawSamples)
            ) {
                return
            }
            if (activeFigure == null && tryCommitMultiStrokeArrow(index, before, rawSamples)) {
                return
            }
        }
        val wrote = if (shape != null) {
            // New ink lands on the tab's **active layer**, the tablet's rule: a layer picked in the Layers
            // menu is the one being written on, not always the stack's last sheet.
            tab.document.editPage(index) { page -> page.withElement(shape, tab.inkLayer(page)) } != null
        } else {
            val committedSamples = if (onLiftFigure != null && samples.isNotEmpty()) {
                val width = ink.width.toDouble()
                val average = samples.map { width * it.factor }.average()
                val factor = if (width > 0.0) (average / width).toFloat() else 1f
                val pointer = samples.last().pointer
                onLiftFigure.points.map { point -> InkSample(point.x, point.y, factor, pointer) }
            } else {
                samples
            }
            val stroke = strokeOf(drawnTool, ink.colour, ink.width, committedSamples, ink.lineStyle)
                ?: return
            val finished = if (activeFigure == null) {
                val tolerance = StrokeSimplifier.toleranceFor(view().zoom * density, precision)
                stroke.copy(points = StrokeSimplifier.simplify(stroke.points, tolerance))
            } else if (drawnTool == Tool.PEN) {
                stroke.copy(extraAttrs = FigurePins.FIGURE_ATTRS)
            } else stroke
            // A stroke drawn while a take runs carries its `fn`/`ts` from the **one funnel** every
            // committed stroke passes through — not per tool, so a highlighter and a pen cannot stamp
            // differently. A paused take stamps nothing, and neither does a take running in **another
            // tab** (`DesktopAudioSession.stamp`, which asks the shared `ownsRecording` rule).
            val stamped = DesktopAudioSession.stamp(tab)?.let { finished.withAudio(it) } ?: finished
            tab.document.editPage(index) { page -> page.withElement(stamped, tab.inkLayer(page)) } != null
        }
        if (!wrote) return
        recordMaybeSnapped(tab, before, index, activeFigure != null, rawSamples, drawnTool, ink, view().zoom, density, precision)
        onEdited(index)
        // The line just written is read while the hand moves on, not when a query asks for it (`InkReading`).
        tab.warmInk()
    }

    private fun tryCommitMultiStrokePolygon(
        index: Int,
        before: com.mobixournal.desktop.io.DesktopDocument.Snapshot,
        samples: List<InkSample>,
    ): Boolean {
        if (samples.size < 2) return false
        val width = ink.width.toDouble()
        val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
        val average = points.map { it.width }.average()
        val context = RecognitionContext(recognitionSensitivity, view().zoom)
        var replaced = false
        val edited = tab.document.editPage(index) { page ->
            val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
            val layer = page.layers.getOrNull(layerIdx) ?: return@editPage page
            val match = MultiStrokeRecognizer.tryPolygon(layer.elements, points, average, ink.colour, ink.lineStyle, context)
                ?: return@editPage page
            val shape = ParametricShapes.elementFor(
                match.figure, ink.colour, average, ink.lineStyle, aspectLocked = defaultFigureAspectLock,
            ) ?: return@editPage page
            val updatedLayers = page.layers.toMutableList().also {
                it[layerIdx] = layer.copy(elements = layer.elements.dropLast(match.consumedPreviousCount) + shape)
            }
            replaced = true
            page.copy(layers = updatedLayers)
        }
        if (!replaced || edited == null) return false
        recordMaybeSnapped(tab, before, index, true, samples, Tool.PEN, ink, view().zoom, density, precision)
        onEdited(index)
        tab.warmInk()
        return true
    }

    private fun tryCommitMultiStrokeArrow(
        index: Int,
        before: com.mobixournal.desktop.io.DesktopDocument.Snapshot,
        samples: List<InkSample>,
    ): Boolean {
        val width = ink.width.toDouble()
        val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
        val average = points.map { it.width }.average()
        val context = RecognitionContext(recognitionSensitivity, view().zoom)
        var replaced = false
        val edited = tab.document.editPage(index) { page ->
            val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
            val layer = page.layers.getOrNull(layerIdx) ?: return@editPage page
            val previous = layer.elements.lastOrNull() as? Stroke ?: return@editPage page
            if (previous.tool != Tool.PEN || previous.color != ink.colour) return@editPage page
            val arrow = MultiStrokeRecognizer.tryArrow(previous, points, average, context)
                ?: return@editPage page
            val arrowStroke = Stroke(
                tool = Tool.PEN,
                color = ink.colour,
                capStyle = "round",
                points = arrow.points,
                uniformWidth = true,
                lineStyle = ink.lineStyle,
                extraAttrs = FigurePins.FIGURE_ATTRS,
            )
            val stamped = DesktopAudioSession.stamp(tab)?.let { arrowStroke.withAudio(it) } ?: arrowStroke
            val updatedLayers = page.layers.toMutableList().also {
                it[layerIdx] = layer.copy(elements = layer.elements.dropLast(1) + stamped)
            }
            replaced = true
            page.copy(layers = updatedLayers)
        }
        if (!replaced || edited == null) return false
        recordMaybeSnapped(tab, before, index, true, samples, Tool.PEN, ink, view().zoom, density, precision)
        onEdited(index)
        tab.warmInk()
        return true
    }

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
        eraseAt(eraser.drain())
    }

    /**
     * Rub out at the page points a frame's hand produced, at the tip the ink width sizes
     * (`eraserRadiusPt`).
     *
     * One copy of the page, one sweep per point, one picture re-record: the bites of a single frame used
     * to be separate edits, so a dense sheet paid for two or three pages per frame — the eraser fell
     * behind the hand.
     *
     * The drag's undo step is taken **before its first bite** — a snapshot of a page nobody has touched
     * is cheap, and taking it only once an edit really happened keeps a stroke past the ink from
     * leaving an empty step behind.
     */
    private fun eraseAt(points: List<Pair<Double, Double>>) {
        if (points.isEmpty()) return
        val index = tab.page
        val radius = eraserRadiusPt(ink.width)
        val mode = tool.eraserMode()
        val hidden = tab.hiddenOn(index)
        val before = if (recorded) null else tab.document.snapshot()
        val edited = tab.document.editPage(index) { page ->
            var swept = page
            for ((x, y) in points) {
                swept = PageEraser.erase(
                    page = swept,
                    px = x,
                    py = y,
                    radius = radius,
                    mode = mode,
                    hiddenLayers = hidden,
                    onlyLayer = tab.inkLayer(swept),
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

/**
 * One shape's commit: an ordinary stroke on the page's active layer, one undo step — and the figure is left
 * **selected**.
 *
 * The slot that drew it is gone on the lift, and the marks that show where the figure can join go with it
 * (`FigurePins.selectionMarks`): the figure kept its pins, the sheet just stopped saying so, which reads as a
 * figure with no pins. The selection is what keeps them on screen — and it is also what lets the figure be
 * dragged onto the pin it marks, since a selection is what the magnet moves. Inserted living elements already
 * land selected (`LivingSlots`).
 *
 * Here rather than beside the drag that calls it: `PageCanvasInput` is at its line budget, and committing a
 * stroke belongs with the other writes of this file.
 */
internal fun commitShape(
    points: List<StrokePoint>,
    kind: ShapeKind,
    tab: DesktopTab,
    ink: DesktopInk,
    onEdited: (Int) -> Unit,
    aspectLocked: Boolean = true,
    /** The width the drag settled on (`FigureWidth`): the pen's filtered width for a figure. */
    widthPt: Double = ink.width.toDouble(),
) {
    val element: com.mobixournal.format.model.Element =
        ParametricShapes.elementForShapeTool(
            kind,
            points,
            ink.colour,
            widthPt,
            ink.lineStyle,
            aspectLocked = aspectLocked,
        )
            ?: shapeStroke(points, ink.colour, widthPt.toFloat(), ink.lineStyle, kind)
            ?: return
    val index = tab.page
    val page = runCatching { tab.document.page(index) }.getOrNull() ?: return
    val (grown, refs) = SelectionOps.addToLayerOn(page, listOf(element), tab.inkLayer(page))
    if (refs.isEmpty()) return
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { grown } == null) return
    tab.record(before)
    val bounds = ElementBounds.of(element)
    tab.selection = PageSelection(rectRegion(bounds.left, bounds.top, bounds.right, bounds.bottom), refs)
    onEdited(index)
}
