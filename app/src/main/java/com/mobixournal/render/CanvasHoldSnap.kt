/**
 * **Hold-to-snap**: rest the stylus tip on the canvas for a moment after drawing, and the in-progress
 * freehand stroke is replaced by recognised geometry — a straight segment, an arc, a triangle, a
 * rectangle — *before* lift-off, so the user watches the snap happen and can keep drawing if it guessed
 * wrong.
 *
 * It is the same recogniser the on-lift path uses ([ShapeRecognizer], through [ShapeDwell.figureFor]),
 * just triggered by stillness rather than by release, and it has its **own** switch ([enabled], the
 * `recognizeOnHold` setting) because recognising both ways would re-read a clean figure as ink:
 * each time the stroke advances the tip by a slop, a short timer is armed; if the tip rests for
 * [ShapeDwell.MS] the timer fires and the recognised figure is **painted in place of the stroke**.
 *
 * A hold is a preview, not a rewrite. The samples stay exactly as drawn — [figure] is drawn *over* them
 * for as long as the stroke has not grown ([preview]) — so a hand that keeps going gets its own ink back
 * rather than a stroke made of clean geometry with raw samples stitched onto its end. Rewriting the
 * stroke instead, which is what this used to do, also made the commit re-read the recogniser's own
 * output: a held square is four corners plus the closing repeat, too few points for the polygon fit but a
 * perfectly round set for the circle fit — so a square came back a *circle*. The figure the hold found is
 * therefore carried to the commit ([take]).
 *
 * This is the state the canvas used to spread over six members that every `DrawingSurface*.kt` file could
 * reach: the timer, the anchor it re-arms from, the figure, the sample count it was found at, and the
 * "already snapped" flag. They belong to one subject, so they live in one object, which the canvas
 * constructs and hands its four inputs — where to schedule, what the stroke is, whether snapping applies,
 * and how to repaint. Everything except those inputs is testable on the JVM with a fake clock
 * (`HoldSnapTest`).
 */
package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.StrokePoint
import kotlin.math.hypot

internal class HoldSnap(
    /** Arm a timer for [delayMs] — the view's `postDelayed`. */
    private val schedule: (Runnable, Long) -> Unit,
    /** Drop an armed timer — the view's `removeCallbacks`. */
    private val unschedule: (Runnable) -> Unit,
    /** Whether the freehand path may snap at all: no shape gesture is in flight. */
    private val freehand: () -> Boolean,
    /** Whether the tool in force lays ink a figure may replace (pen or highlighter). */
    private val inking: () -> Boolean,
    /** The stroke in progress, read when the timer fires. */
    private val stroke: () -> List<StrokePoint>?,
    /** Current viewport zoom, used for zoom-consistent dwell slop and recognition thresholds. */
    private val zoom: () -> Float = { 1.0f },
    /** Active-layer neighbour snapshot for context-aware snapping (parallel, normal, tangent, pins). */
    private val contextSnap: () -> PageContextSnap? = { null },
    /** Preceding active-layer elements for live multi-stroke hold previews. */
    private val previousElements: () -> List<Element> = { emptyList() },
    /** Current stroke colour ARGB for matching multi-stroke composition candidates. */
    private val strokeColor: () -> Int = { 0xFF000000.toInt() },
    /** Current stroke line style for matching multi-stroke polygon composition candidates. */
    private val lineStyle: () -> LineStyle = { LineStyle.PLAIN },
    /** Tactile tick fired when dwell snaps and when post-snap drag hits a new snap guide/detent. */
    private val onHapticTick: () -> Unit = {},
    /** Notify the UI candidate pill whenever the hold candidate list or selection changes. */
    private val onCandidatesChanged: () -> Unit = {},
    /** Monotonic clock source for temporal guide stabilization (injectable for tests). */
    private val clockNanos: () -> Long = { System.nanoTime() },
    /** Repaint: what is painted changed. */
    private val onSnapped: () -> Unit,
) {

    /**
     * The user's `recognizeOnHold` switch: a hold is armed only while this is on, and switching it off
     * drops whatever the hold was carrying. The lift recogniser (`recognizeShapes`) is its exclusive
     * twin — the settings turn one off when the other goes on — so a stroke is never recognised twice.
     */
    var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) reset()
        }

    var sensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY
    var calibration: ShapeCalibration = ShapeCalibration.EMPTY

    /** Where the tip stood when the timer was last armed, in page pt: a move out of its slop re-arms. */
    var anchorX = 0.0
        private set
    var anchorY = 0.0
        private set

    /** True once the stroke in progress was snapped by a hold, so the commit keeps the clean shape. */
    var snapped = false
        private set

    /** The hold's figure: painted instead of the ink, and adjusted if the tip drags while held. */
    var figure: RecognisedFigure? = null
        private set

    /** The initial recognised figure at the moment dwell snapped, used as the baseline for [ShapeAdjuster]. */
    private var baseFigure: RecognisedFigure? = null

    /** Active angular detent / context snap guide while adjusting post-snap, or null. */
    var snapGuide: ShapeSnapGuide? = null
        private set

    private val guideStabilizer = ShapeGuideStabilizer()

    /** Currently stabilized snap key so [ContextShapeSnap] applies angular/pin hysteresis. */
    val activeSnapKey: String? get() = guideStabilizer.activeKey

    /** Last guide snap key for which [onHapticTick] fired, preventing repeated ticks inside the same detent. */
    private var lastGuideKey: String? = null

    /** Ranked candidate hypotheses exposed while holding, including multi-stroke compositions. */
    var candidates: List<ShapeCandidate> = emptyList()
        private set

    var selectedCandidateIndex: Int = 0
        private set

    var consumedPreviousCount: Int = 0
        private set

    /** True when the user explicitly chose "Keep ink" during hold so lift-off will not re-recognise. */
    var keepInkChosen: Boolean = false
        private set

    /** The stroke's sample count when [figure] fired. */
    private var samples = 0

    /**
     * The timer waiting to fire, or null when the tip is not being watched. Exposed because a test that
     * drives hybrid input by hand runs this callback itself: an unattached view only queues its post.
     */
    var pending: Runnable? = null
        private set

    /**
     * A stroke has started at [points]: anchor the hold at its last sample and arm the timer, so a press
     * that never moves still snaps.
     */
    fun start(points: List<StrokePoint>?) {
        anchorX = points?.lastOrNull()?.x ?: 0.0
        anchorY = points?.lastOrNull()?.y ?: 0.0
        if (mayHold()) arm()
    }

    /**
     * Called as the stroke advances: re-arm the timer whenever the tip has moved a slop since the last
     * sample. Idempotent, so it is safe on every MOVE.
     */
    fun advance(points: List<StrokePoint>) {
        if (!mayHold()) return
        val last = points.lastOrNull() ?: return
        val base = baseFigure
        if (figure != null && base != null) {
            if (hypot(last.x - anchorX, last.y - anchorY) >= ShapeDwell.slopPt(zoom())) {
                val adjusted = ShapeAdjuster.adjustWithGuide(base, anchorX, anchorY, last.x, last.y, contextSnap())
                figure = adjusted.figure
                snapGuide = guideStabilizer.update(adjusted.guide, clockNanos())
                val key = snapGuide?.snapKey
                if (key != null && key != lastGuideKey) onHapticTick()
                lastGuideKey = key
                samples = points.size
                onSnapped()
            } else {
                // Keep samples in sync on sub-slop micro-jitter so preview()/take() do not drop the snap.
                samples = points.size
            }
            return
        }
        if (keepInkChosen) return
        if (hypot(last.x - anchorX, last.y - anchorY) >= ShapeDwell.slopPt(zoom())) {
            anchorX = last.x
            anchorY = last.y
            arm()
        }
    }

    /** Switches the active held preview candidate (including `"Keep ink"`). */
    fun selectCandidate(index: Int): Boolean {
        if (index !in candidates.indices) return false
        selectedCandidateIndex = index
        val chosen = candidates[index]
        if (chosen.isKeepInk) {
            keepInkChosen = true
            figure = null
            baseFigure = null
            snapGuide = null
            lastGuideKey = null
            consumedPreviousCount = 0
            snapped = false
        } else {
            val raw = chosen.figure ?: return false
            val ctx = contextSnap()
            val snappedRes = if (ctx != null) ContextShapeSnap.snap(raw, ctx) else AdjustResult(raw, null)
            keepInkChosen = false
            baseFigure = snappedRes.figure
            figure = snappedRes.figure
            snapGuide = guideStabilizer.update(snappedRes.guide, clockNanos())
            lastGuideKey = snapGuide?.snapKey
            consumedPreviousCount = chosen.consumedPreviousCount
            snapped = true
        }
        onHapticTick()
        onCandidatesChanged()
        onSnapped()
        return true
    }

    /**
     * Drop everything the hold was carrying: the timer, the figure and the snapped flag. A cancelled
     * gesture, an abandoned stroke and a commit all end the same way.
     */
    fun reset() {
        val hadCandidates = candidates.isNotEmpty()
        cancel()
        snapped = false
        figure = null
        baseFigure = null
        snapGuide = null
        guideStabilizer.reset()
        lastGuideKey = null
        candidates = emptyList()
        selectedCandidateIndex = 0
        consumedPreviousCount = 0
        keepInkChosen = false
        if (hadCandidates) onCandidatesChanged()
    }

    /** True when the user picked `"Keep ink"` during this hold gesture. */
    fun wasKeepInkChosen(rawSize: Int): Boolean = keepInkChosen && samples == rawSize

    /**
     * End the hold at lift-off, returning the figure the commit keeps (including any drag adjustment).
     */
    fun take(rawSize: Int): RecognisedFigure? = takeMatch(rawSize)?.figure

    /** Ends the hold at lift-off, returning the full candidate match and consumed stroke count. */
    fun takeMatch(rawSize: Int): ShapeDwell.DwellMatch? {
        cancel()
        val matched = figure?.takeIf { samples == rawSize && !keepInkChosen }?.let { fig ->
            ShapeDwell.DwellMatch(fig, candidates, consumedPreviousCount)
        }
        reset()
        return matched
    }

    /** The figure to paint over a stroke of [count] samples, or null when the stroke has grown past it. */
    fun preview(count: Int): RecognisedFigure? = figure?.takeIf { samples == count && !keepInkChosen }

    /** Number of preceding layer strokes replaced by the active held multi-stroke preview. */
    fun hiddenPreviousCount(count: Int): Int =
        if (samples == count && !keepInkChosen && figure != null) consumedPreviousCount else 0

    /** The active detent guide to draw over a stroke of [count] samples, or null when none applies. */
    fun guide(count: Int): ShapeSnapGuide? = snapGuide?.takeIf { samples == count && !keepInkChosen }

    /** Whether this gesture may snap by holding: the user's switch, and no shape gesture in flight. */
    private fun mayHold(): Boolean = enabled && freehand()

    /** (Re)start the hold timer; the caller has confirmed the tip is still. */
    private fun arm() {
        cancel()
        val runnable = Runnable { fire() }
        pending = runnable
        schedule(runnable, ShapeDwell.MS)
    }

    /** Drop any pending hold timer (a move, a commit, or a cancelled gesture). */
    private fun cancel() {
        pending?.let(unschedule)
        pending = null
    }

    /**
     * The tip has rested long enough: find the figure in the in-progress stroke, if the recogniser finds
     * one. A stroke that was already committed, or a shape/table gesture, is left alone.
     */
    private fun fire() {
        pending = null
        if (!mayHold() || !inking() || keepInkChosen) return
        val points = stroke() ?: return
        if (points.size < 3) return
        val avg = points.map { it.width }.average()
        val match = ShapeDwell.figureFor(
            previousElements = previousElements(),
            samples = points,
            widthPt = avg,
            color = strokeColor(),
            lineStyle = lineStyle(),
            sensitivity = sensitivity,
            zoom = zoom(),
            calibration = calibration,
        ) ?: return
        val ctx = contextSnap()
        val snappedRes = if (ctx != null) ContextShapeSnap.snap(match.figure, ctx) else AdjustResult(match.figure, null)
        // The raw samples stay exactly as drawn; only what is *painted* changes.
        baseFigure = snappedRes.figure
        figure = snappedRes.figure
        snapGuide = guideStabilizer.update(snappedRes.guide, clockNanos())
        lastGuideKey = snapGuide?.snapKey
        candidates = match.candidates
        selectedCandidateIndex = 0
        consumedPreviousCount = match.consumedPreviousCount
        samples = points.size
        snapped = true
        onHapticTick()
        onCandidatesChanged()
        onSnapped()
    }
}
