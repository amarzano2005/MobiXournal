/**
 * [DrawingSurfaceView]'s ink capture: the freehand stroke, the dragged figure, the eraser drag,
 * and the tap that places text/images — plus the sampling, pressure-to-width and commit helpers they
 * share. Extensions on the view, so they read its state directly.
 */
package com.mobixournal.render

import com.mobixournal.collections.persistentAppend
import android.view.MotionEvent
import com.mobixournal.audio.withAudio
import com.mobixournal.format.XoppColor
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import kotlin.math.hypot

/**
 * The press that the shared router ([DrawingSurfaceRouter]) turned into a stroke: everything the
 * document needs — the page the gesture works on, its undo baseline, the smoother's scale — is set up
 * here, and the sample itself becomes the stroke's first point.
 */
internal fun DrawingSurfaceView.startStrokeFrom(start: InkPointer) {
    ink.strokeStartEventTimeMs = start.timeMs
    scroll.active = false
    shapeDraft.begin(shape = shapeKind != null)
    holdSnap.reset()
    session.open(doc)
    session.pointerId = start.id
    val box = gestureBoxAt(start.x, start.y)
        ?: run { ink.current = null; return }
    ink.currentPage = box.index
    if (shapeDraft.active) {
        // Grid snap first, then the guide — a placed guide is the stronger constraint and must
        // not be undone by pulling the point back onto the ruling. The grid snap is the *joint* one
        // so an isometric sheet's node (which rules no axis) can still capture the endpoint.
        val (gx, gy) = snappedShapePoint(
            box,
            box.toPtX(start.x, scrollX),
            box.toPtY(start.y, scrollY),
            start = true,
        )
        val (sx, sy) = guided(box, gx, gy)
        shapeDraft.place(sx, sy, figureWidthPt(start.pressure))
        ink.currentStrokes = null
        ink.current = ArrayList(
            listOf(StrokePoint(shapeDraft.startX, shapeDraft.startY, shapeDraft.widthPt, dtMs = 0)),
        )
    } else {
        // Decimate against this page's real px/pt, so a stroke drawn zoomed out or in a
        // multi-column view keeps the same document-space detail as one drawn at 100%.
        ink.smoother.reset(strokePrecision.stepPxFor(box.scale))
        // The press is the stroke's first sample, through the same filter as every other one: the
        // smoother still low-passes position and pressure, and `point` still turns that pressure into
        // a width with [PressureCurve].
        ink.current = ArrayList<StrokePoint>().also { points ->
            ink.smoother.accept(start.x, start.y, start.pressure, force = true)?.let {
                points += point(box, it.x, it.y, it.pressure, start.timeMs, start.tiltRad, start.azimuthRad)
            }
        }
        // Hold-to-snap starts counting from where the tip first landed.
        holdSnap.start(ink.current)
    }
}

/**
 * One sample the router passed on: a point of the stroke in progress. [force] is the smoother's
 * "this is the newest sample of the batch", so the drawn line always reaches the pen — and it is
 * also what limits the repaint to one per batch rather than one per coalesced historical sample.
 */
internal fun DrawingSurfaceView.extendStrokeFrom(sample: InkPointer, force: Boolean) {
    val box = gestureBox() ?: return
    if (shapeDraft.active) {
        val (gx, gy) = snappedShapePoint(
            box,
            box.toPtX(sample.x, scrollX),
            box.toPtY(sample.y, scrollY),
            start = false,
        )
        val (ex, ey) = guided(box, gx, gy)
        shapeDraft.extend(ex, ey)
        // One more pressure reading for the figure's mean: the press alone is the lightest of the drag.
        shapeDraft.sampleWidth(figureWidthPt(sample.pressure))
        val multi = ShapeBuilder.buildMulti(
            shapeKind ?: return,
            shapeDraft.startX, shapeDraft.startY, shapeDraft.endX, shapeDraft.endY, shapeDraft.widthPt,
            tableRows, tableCols, tableHeader,
        )
        if (multi != null) {
            ink.currentStrokes = multi
            ink.current = null
        } else {
            ink.currentStrokes = null
            val kind = shapeKind ?: return
            val built = ShapeBuilder.build(
                kind,
                shapeDraft.startX, shapeDraft.startY, shapeDraft.endX, shapeDraft.endY, shapeDraft.widthPt,
                tableRows, tableCols, tableHeader,
                triangleKind, scaleneAngleA, scaleneAngleB, scaleneAngleC,
                trapezoidKind, trapezoidAngleA, trapezoidAngleB,
                polygonSides,
            )
            val pts = if (FigurePinSnap.usesOutlineSnap(kind)) {
                FigurePinSnap.snapOutline(
                    built,
                    kind,
                    CircuitSnapping.draftTargets(kind, box.page),
                    CircuitSnapping.thresholdFor(box.scale),
                ).points
            } else built
            ink.current = ArrayList(pts)
        }
        render()
    } else {
        ink.current?.let { points ->
            ink.smoother.accept(sample.x, sample.y, sample.pressure, force)?.let {
                points += point(box, it.x, it.y, it.pressure, sample.timeMs, sample.tiltRad, sample.azimuthRad)
            }
            // Rest the tip and the stroke snaps to geometry before lift-off.
            holdSnap.advance(points)
            if (force) render()
        }
    }
}

/**
 * Insert a grid table with [rows] and [cols] centered in the currently visible page viewport.
 * Uses the nominal figure stroke width ([nominalShapeWidthPt]), stroke colour and current line style.
 */
fun DrawingSurfaceView.insertTable(
    rows: Int = tableRows,
    cols: Int = tableCols,
    widthPt: Double = 240.0,
    heightPt: Double = 160.0,
    hasHeader: Boolean = tableHeader,
) {
    val target = visiblePageIndex()
    val box = layout.boxes.getOrNull(target)
    val (cx, cy) = if (box != null && width > 0 && height > 0) {
        box.toPtX(width / 2f, scrollX) to box.toPtY(height / 2f, scrollY)
    } else {
        val page = pageAt(target)
        ((page?.width ?: 612.0) / 2.0) to ((page?.height ?: 792.0) / 2.0)
    }
    val halfW = widthPt / 2.0
    val halfH = heightPt / 2.0
    val table = TableElementFactory.tableElementFor(
        startX = cx - halfW,
        startY = cy - halfH,
        endX = cx + halfW,
        endY = cy + halfH,
        rows = rows,
        cols = cols,
        hasHeader = hasHeader,
        borderColor = strokeColor(),
        borderWidth = nominalShapeWidthPt(),
    )
    ElementEdits.addElement(doc, target, table) { resolvedActiveLayer(it) }
        ?.let { commitElementEdit(it) }
}

/**
 * The eraser: a contact the router reports as a hit deletes whatever is under it.
 *
 * The **first** hit of a gesture is what sets the gesture up — the pointer that owns it, its undo
 * baseline and the page it rubs (`gestureBoxAt`) — and every later hit rubs on that same page, so
 * dragging off the sheet does not erase a neighbour.
 */
internal fun DrawingSurfaceView.eraseAtPointer(pointer: InkPointer) {
    if (!erasing) {
        val box = gestureBoxAt(pointer.x, pointer.y) ?: return
        scroll.active = false
        erasing = true
        session.open(doc)
        session.pointerId = pointer.id
        ink.currentPage = box.index
    }
    val box = gestureBox() ?: return
    val mode = when {
        pointer.tool == PointerKind.ERASER_TIP -> EraserMode.WHOLE_STROKE
        pointer.hasSecondaryButton -> inputSettings.barrelEraserMode
        else -> eraserMode
    }
    eraseAt(box, pointer.x, pointer.y, mode)
}

/**
 * Pressing the barrel button **mid-stroke** turns the rest of that gesture into an erase: the ink
 * drawn so far is committed and the same gesture continues as the eraser, so holding the button
 * erases whether it was pressed before the tip landed or while writing. A release does not resurrect
 * the stroke — the gesture erases until the tip lifts. No-op unless the button really is held and the
 * settings map it to [BarrelAction.ERASE].
 */
internal fun DrawingSurfaceView.switchStrokeToErase(event: MotionEvent) {
    if (!barrelButton.held || inputSettings.barrelAction != BarrelAction.ERASE) return
    val pointerIndex = event.findPointerIndex(session.pointerId)
    if (pointerIndex < 0) return
    commitCurrent()
    // The ink drawn and the erase it turned into stay one undo step: the session is already open, so
    // the erase below does not reopen it on the half-edited document.
    eraseAtPointer(event.inkPointer(pointerIndex, InkPointerPhase.DOWN, barrelHeld = true))
    // A barrel pressed mid-gesture is the **barrel key** half of the input layer, which the router
    // does not route (it decided this gesture was a stroke when the tip landed). The rest of the
    // gesture is the view's own eraser then, and the router is told so it keeps no stale contact.
    session.routed = false
    ink.pointerRouter.reset()
}

/** A hit from an eraser drag the router does not own (the barrel switched mid-stroke). */
internal fun DrawingSurfaceView.eraseMove(event: MotionEvent) {
    val pointerIndex = event.findPointerIndex(session.pointerId)
    if (pointerIndex < 0) return
    eraseAtPointer(event.inkPointer(pointerIndex, InkPointerPhase.MOVE, barrelButton.held))
}

internal fun DrawingSurfaceView.eraseAt(box: PageBox, vx: Float, vy: Float, mode: EraserMode = eraserMode) {
    val px = box.toPtX(vx, scrollX)
    val py = box.toPtY(vy, scrollY)
    eraseX = vx; eraseY = vy
    eraseOnPage(ink.currentPage, px, py, eraserRadiusPt, mode)
    render()
}

/** A tap in a placement tool: remember where it went down; a small drag cancels it. */
internal fun DrawingSurfaceView.beginPlace(event: MotionEvent, pointerIndex: Int) {
    scroll.active = false
    erasing = false
    ink.current = null
    placing = true
    session.pointerId = event.getPointerId(pointerIndex)
    placeDownX = event.getX(pointerIndex)
    placeDownY = event.getY(pointerIndex)
}

/**
 * Moving past the tap slop turns a placement into a no-op (the user is scrubbing, not tapping) — except for the
 * **Plot** slot, whose drag is the box its graph is placed in (the same drag the window's plot slot takes).
 */
internal fun DrawingSurfaceView.placeMove(event: MotionEvent) {
    if (placeKind == PlaceKind.PLOT) return
    val idx = event.trackedPointerIndex(session.pointerId); if (idx < 0) return
    if (hypot(event.getX(idx) - placeDownX, event.getY(idx) - placeDownY) > DrawingSurfaceDefaults.TAP_SLOP_PX) placing = false
}

/**
 * Fire [onPlace] for the page/point the tap landed on, hitting an existing text box or formula if any.
 *
 * A **formula** under a LaTeX tap is handed over like a text box under a Text tap is: the slot stays in hand
 * after it places, so the tap that means "this one" used to ask for the dialog again and lay a second formula
 * on the first (`pickMathBlock`, `render/PlacementPick.kt`).
 *
 * The **Plot** slot's press here is always paper: a press on a plot it made is the pick, taken on the way down
 * (`beginPlacementPress`). So what it carries is the **box** — the drag's corners (the press and the lift,
 * [upX]/[upY]), or the family's default size centred on a tap (`LivingPlacement.bounds`) — and the graph
 * dialog's answer lands in it.
 */
internal fun DrawingSurfaceView.commitPlace(
    upX: Float = placeDownX,
    upY: Float = placeDownY,
    downX: Float = placeDownX,
    downY: Float = placeDownY,
) {
    val kind = placeKind ?: return
    val box = layout.pageAt(downX + scrollX, downY + scrollY) ?: return
    val page = pageAt(box.index)
    val xPt = box.toPtX(downX, scrollX)
    val yPt = box.toPtY(downY, scrollY)
    val existing = if (kind == PlaceKind.TEXT) textEdits.pickForEditing(box.index, xPt, yPt) else null
    val math = if (kind == PlaceKind.TEX) page?.let { pickMathBlock(it, xPt, yPt) } else null
    val bounds = if (kind == PlaceKind.PLOT && page != null) {
        LivingPlacement.bounds(
            pageW = page.width,
            pageH = page.height,
            startX = xPt,
            startY = yPt,
            endX = box.toPtX(upX, scrollX),
            endY = box.toPtY(upY, scrollY),
            default = LivingPlacement.defaultSize(LivingSlot.PLOT, page.width),
        )
    } else null
    onPlace?.invoke(kind, Placement(box.index, xPt, yPt, existing, math, bounds))
}
/**
 * The stroke width one sample of the current tool draws at, in pt. A highlighter lays down a
 * broad, constant-width band and ignores pressure; every other tool tapers with pressure. Shapes
 * and figures call this once per gesture so they match a pen stroke drawn at the same size.
 *
 * The pressure arithmetic itself lives in [PressureCurve.widthPt], so what a setting change does to a
 * stroke is pinned by unit tests rather than by reading this call site.
 */
internal fun DrawingSurfaceView.widthForPressure(pressure: Float): Double = if (tool == Tool.HIGHLIGHTER) {
    baseWidthPt.toDouble()
} else {
    // Desktop Xournal++'s model, exactly: a point's width is the raw pressure — scaled by the
    // multiplier and floored at the minimum — times the tool's width. A zero reading is not treated
    // specially; it simply takes the floor, where the desktop's own filter puts it.
    penPressure.widthPt(baseWidthPt, pressure)
}

/**
 * The width a shape **stroke** draws at, in pt: the tool's width setting, verbatim.
 *
 * This is the width of every shape whose gesture carried no usable pressure, and the number the pen's
 * filter returns when **Pressure sensitivity** is off. Sharing the setting unchanged, rather than an
 * app-invented scale, is what keeps a shape drawn here and one drawn on the desktop the same thickness.
 * A shape takes the pen's filtered width instead (`figureWidthPt`). See "one width source" in
 * docs/stack.md.
 */
internal fun DrawingSurfaceView.nominalShapeWidthPt(): Double = baseWidthPt.toDouble()

/**
 * The width this shape gesture draws at: the pen's filtered width, in pt.
 *
 * Every shape kind takes it — a rectangle and a resistor were drawn by the same hand, so they weigh the
 * same. A gesture with no shape in hand keeps the tool's setting. Read at the press and then sampled
 * over the drag ([FigureWidthSamples]), so the preview and the committed shape are one thickness.
 */
internal fun DrawingSurfaceView.figureWidthPt(pressure: Float): Double =
    if (shapeKind == null) nominalShapeWidthPt() else widthForPressure(pressure)

internal fun DrawingSurfaceView.point(
    box: PageBox,
    vx: Float,
    vy: Float,
    pressure: Float,
    eventTime: Long = ink.strokeStartEventTimeMs,
    tilt: Float? = null,
    azimuth: Float? = null,
): StrokePoint {
    val width = widthForPressure(pressure)
    val (gx, gy) = guided(box, box.toPtX(vx, scrollX), box.toPtY(vy, scrollY))
    val startMs = ink.strokeStartEventTimeMs
    val dt = if (startMs > 0L) (eventTime - startMs).coerceAtLeast(0).toInt() else 0
    return StrokePoint(
        x = gx,
        y = gy,
        width = width,
        pressure = pressure,
        tilt = tilt,
        azimuth = azimuth,
        dtMs = dt,
    )
}

internal fun DrawingSurfaceView.commitCurrent() {
    // A press that only **let go** of the selection writes nothing when it stayed a tap (`ShapeDraft.onlyLetGo`):
    // the tool left in hand opens a placement on every press, and the tap that dropped the selection is not one
    // of them — a figure tool's tap would write a degenerate figure and select it back. A drag still commits.
    if (shapeDraft.onlyLetGo && shapeDraft.isTap()) return discardShaping()
    if (commitInsertionShapes()) return

    val multi = ink.currentStrokes
    if (multi != null) {
        val wasShaping = shapeDraft.active
        val sx = shapeDraft.startX; val sy = shapeDraft.startY
        val ex = shapeDraft.endX; val ey = shapeDraft.endY
        ink.currentStrokes = null
        ink.current = null
        shapeDraft.finish()
        appendFigures(
            ink.currentPage,
            multi.filter { it.size >= 2 }.map { mPts ->
                // A figure tool minted these points, so the stroke says so: the magnet and the pin
                // marks read that claim rather than the geometry, because a short pen stroke is two
                // vertices on one straight line exactly as a wire is (`FigurePins.isFigureStroke`).
                Stroke(
                    tool, strokeColor(), "round", mPts, true,
                    lineStyle = currentLineStyle,
                    extraAttrs = shapeKind?.let(FigurePins::figureAttrs) ?: FigurePins.FIGURE_ATTRS,
                )
            },
        )
        if (wasShaping && shapeKind == ShapeKind.DIMENSION) appendDimensionLabel(sx, sy, ex, ey, strokeColor())
        render()
        return
    }
    // Lift-off ends any pending hold, and a stroke the hold already snapped stays snapped.
    val raw = ink.current ?: run { holdSnap.reset(); return }
    ink.current = null
    val wasShaping = shapeDraft.active
    shapeDraft.finish()
    // What the hold found is the figure to keep, but only while the stroke has not grown since it
    // fired: a stroke the user carried on drawing is theirs again and gets re-read below.
    val heldFigure = holdSnap.take(raw.size)
    var figure: RecognisedFigure? = null

    // Shape tools emit exact geometry — only freehand samples get thinned.
    // Thin against the page's real px/pt (fit-to-width × zoom), not the zoom alone — on a large
    // screen those differ by 2–4×, and using the zoom leaves visible facets at 100% and below.
    val pxPerPt = gestureBox()?.scale ?: zoom
    var snapped = false
    val pts = if (wasShaping) {
        raw
    } else {
        // With the recogniser on, a freehand stroke that clearly means a primitive is replaced by
        // clean geometry; anything it doesn't recognise is thinned and kept as drawn.
        //
        // The recogniser gets the *raw* samples, not the thinned ones: thinning is done lazily, only
        // on the strokes that weren't recognised (see [recogniseStroke]).
        val recognised = heldFigure ?: recogniseStroke(raw)
        figure = recognised
        snapped = recognised != null
        recognised?.points
            ?: StrokeSimplifier.simplify(raw, StrokeSimplifier.toleranceFor(pxPerPt, strokePrecision))
    }
    if (!wasShaping && snapped) recordRawSnapIntermediate(ink.currentPage, raw, pxPerPt)
    val kept = if (wasShaping) commitShapeToolFigure(shapeKind, raw) else figure != null && commitRecognisedFigure(figure, raw)
    if (kept) { render(); return }
    val finalPts = if (wasShaping) magnetised(pts, true) else InkGeometry.ensureDotPoints(magnetised(pts, false), tool)
    if (!wasShaping && tool == Tool.HIGHLIGHTER && commitMagneticHighlighter(finalPts)) return
    if (finalPts.size >= 2) {
        if (!wasShaping && raw.size >= 2 && tool == Tool.PEN && (recognizeShapes || holdSnap.enabled)) {
            if ((figure == null || figure.kind == FigureKind.LINE) &&
                tryCommitMultiStrokePolygon(ink.currentPage, raw)
            ) {
                render()
                return
            }
            if (!snapped && tryCommitMultiStrokeArrow(ink.currentPage, raw)) {
                render()
                return
            }
        }
        // Highlighter and geometric shapes are constant-width → store a single width; the freehand
        // pen keeps its per-vertex pressure. The live line-style is baked in so it round-trips.
        val uniform = tool == Tool.HIGHLIGHTER || wasShaping || snapped
        // A shape tool's figure, and a freehand stroke the recogniser or the hold replaced with exact
        // geometry, are **figures**: marked as such so their pins are the terminals a connector may join.
        // Ink written by the pen is never marked, however straight it came out (`FigurePins.pinFamilyOf`).
        val stroke = Stroke(
            tool, strokeColor(), "round", finalPts, uniform,
            lineStyle = currentLineStyle,
            extraAttrs = figureClaim(wasShaping, snapped),
        )
        if (wasShaping) appendFigures(ink.currentPage, listOf(stroke)) else appendStroke(ink.currentPage, stroke)
    }
    render()
}

private fun DrawingSurfaceView.commitMagneticHighlighter(finalPts: List<StrokePoint>): Boolean {
    val pdfPageNo = (doc.pages.getOrNull(ink.currentPage)?.background as? Background.Pdf)?.pageNo
    val words = if (pdfPageNo != null) pdfTextIndex?.words(pdfPageNo).orEmpty() else emptyList()
    val bands = MagneticHighlighter.strokes(finalPts, words, strokeColor())
    if (bands.isEmpty()) return false
    bands.forEach { appendStroke(ink.currentPage, it) }
    render()
    return true
}

/**
 * The claim a stroke is committed with: a figure the tool **shaped** names its kind, so the next press with
 * that tool picks the figure up instead of drawing a second one (`PlacementPick.kt`); geometry the
 * recogniser wrote has no tool behind it and keeps the bare claim; freehand ink claims nothing.
 */
private fun DrawingSurfaceView.figureClaim(wasShaping: Boolean, snapped: Boolean): Map<String, String> = when {
    wasShaping -> shapeKind?.let(FigurePins::figureAttrs) ?: FigurePins.FIGURE_ATTRS
    snapped -> FigurePins.FIGURE_ATTRS
    else -> emptyMap()
}

/** Drop the shape gesture's live state without writing it: a press that only let go of the selection. */
private fun DrawingSurfaceView.discardShaping() {
    ink.current = null
    ink.currentStrokes = null
    shapeDraft.finish()
    holdSnap.reset()
    render()
}

/**
 * The table and circuit tools author living elements on tap or drag rather than baking strokes:
 * returns true when this gesture was one of them and has been committed.
 */
private fun DrawingSurfaceView.commitInsertionShapes(): Boolean {
    if (shapeDraft.active && shapeKind == ShapeKind.TABLE) {
        ink.current = null
        ink.currentStrokes = null
        shapeDraft.finish()
        holdSnap.reset()
        commitTableInsertion()
        return true
    }
    if (shapeDraft.active && shapeKind?.let { CircuitElementFactory.isCircuitKind(it) } == true) {
        val kind = shapeKind!!
        ink.current = null
        ink.currentStrokes = null
        shapeDraft.finish()
        holdSnap.reset()
        commitCircuitInsertion(kind)
        return true
    }
    return false
}

/**
 * [pts] with their ends pulled onto a nearby component pin, when this gesture is a **connector**
 * ([ShapeDraft.active] with the line tool or a circuit symbol — components and tables commit before
 * this runs).
 *
 * A recognised freehand figure, or any other shape tool, is the user's own geometry and is never
 * pulled onto a pin. The commit uses the same reach as the live drag did (`snappedPoint`), or a wire
 * would settle somewhere other than where it was previewed on a zoomed-out page.
 */
/**
 * The page point a shape gesture's end is at: the pin magnet first and the paper ruling after it — the
 * order [snappedPoint] applies, with the hold this drag needs.
 *
 * A smart pen's hand jitters by a point or two around the edge of the magnet's reach, and a stateless snap
 * answered each sample on its own: the end flickered between a pin and the pointer, and the previewed wire
 * trembled along with it. The draft's [com.mobixournal.render.EndsMagnet] gives the start and the end one
 * hold each, so what was caught stays caught until the hand really leaves.
 */
private fun DrawingSurfaceView.snappedShapePoint(
    box: PageBox,
    x: Double,
    y: Double,
    start: Boolean,
): Pair<Double, Double> {
    val kind = shapeKind ?: return snappedPoint(box, x, y)
    // A connector aims with its own family; a **figure** aims at the ends of the lines it is paired with, so
    // its corner lands on the pin while it is still being inserted (`draftTargets`).
    val targets = if (FigurePinSnap.usesOutlineSnap(kind)) {
        emptyList()
    } else CircuitSnapping.draftTargets(kind, box.page)
    if (targets.isEmpty()) return snappedPoint(box, x, y)
    val grid: (Double, Double) -> Pair<Double, Double> = { gx, gy ->
        if (snapToGrid) Snapping.lattice(box.page.background, box.page.width).snap(gx, gy) else gx to gy
    }
    return shapeDraft.magnet.draftPoint(x, y, start, targets, box.scale, grid)
}

private fun DrawingSurfaceView.magnetised(pts: List<StrokePoint>, shaping: Boolean): List<StrokePoint> {
    val kind = shapeKind ?: return pts
    if (!shaping || !CircuitElementFactory.isConnectorKind(kind)) return pts
    val page = pageAt(ink.currentPage) ?: return pts
    val scale = layout.boxes.getOrNull(ink.currentPage)?.scale ?: 1f
    // The figure's own pins — a wire's ends, an arrow's tail and tip — onto the pins the kind's marks
    // show, so what the preview promised is what the lift writes (`FigurePins`).
    return FigurePins.snapEnds(
        pts, kind, CircuitSnapping.gestureTargets(kind, page).orEmpty(),
        CircuitSnapping.thresholdFor(scale),
    )
}

/** Highlighter is stored semi-transparent so it round-trips (and renders) translucent. */
internal fun DrawingSurfaceView.strokeColor(): Int =
    if (tool == Tool.HIGHLIGHTER && (colorArgb ushr 24) == 0xFF) {
        colorArgb.withAlpha(XoppColor.HIGHLIGHTER_ALPHA)
    } else {
        colorArgb
    }

// --- audio: stamp strokes while recording, replay them on a play-object tap ------------------

/**
 * Report the recording behind the topmost stroke under a play-object tap. Reports null (rather
 * than staying silent) when the tap misses or lands on a stroke that was drawn without audio, so
 * the editor can say so instead of leaving the tap looking broken.
 */
internal fun DrawingSurfaceView.audioTap(event: MotionEvent, pointerIndex: Int) {
    val x = event.getX(pointerIndex)
    val y = event.getY(pointerIndex)
    val box = layout.pageAt(x + scrollX, y + scrollY) ?: return
    val xPt = box.toPtX(x, scrollX)
    val yPt = box.toPtY(y, scrollY)
    val page = pageAt(box.index) ?: return
    // The same pick and the same start as the window's `DesktopAudioSession.tapAt`: the point under the
    // tap names the time, and a stroke with no deltas to be precise with answers its own stamp
    // (`docs/audio-replay.md`, mode 2).
    val stroke = AudioTap.pickStroke(page, xPt, yPt)
    onAudioTap?.invoke(stroke?.let { AudioTap.seekRef(it, xPt, yPt) })
}

/** [stroke] with the live recording position stamped on, or unchanged when nothing is recording. */
internal fun DrawingSurfaceView.withAudioStamp(stroke: Stroke): Stroke =
    audioStamp?.invoke()?.let(stroke::withAudio) ?: stroke

/** Append [stroke] to the active (or top) layer of page [pageIndex], rebuilding the model. */
internal fun DrawingSurfaceView.appendStroke(pageIndex: Int, stroke: Stroke) {
    val edited = windowEditPage(pageIndex) { page -> withStroke(page, stroke) } ?: return
    relayout() // rebuild boxes so they reference the updated pages, not stale ones
}

private fun DrawingSurfaceView.tryCommitMultiStrokeArrow(pageIndex: Int, raw: List<StrokePoint>): Boolean {
    if (raw.size < 5) return false
    val page = pageAt(pageIndex) ?: return false
    val target = resolvedActiveLayer(page)
    val layer = page.layers.getOrNull(target) ?: return false
    val previous = layer.elements.lastOrNull() as? Stroke ?: return false
    val colour = strokeColor()
    if (previous.tool != Tool.PEN || previous.color != colour) return false
    val average = raw.map { it.width }.average()
    val context = RecognitionContext(shapeRecognitionSensitivity, zoom)
    val arrow = MultiStrokeRecognizer.tryArrow(previous, raw, average, context) ?: return false
    recordRawSnapIntermediate(pageIndex, raw, gestureBox()?.scale ?: zoom)
    val arrowStroke = withAudioStamp(
        Stroke(
            tool = Tool.PEN,
            color = colour,
            capStyle = "round",
            points = arrow.points,
            uniformWidth = true,
            lineStyle = currentLineStyle,
            extraAttrs = FigurePins.FIGURE_ATTRS,
        ),
    )
    windowEditPage(pageIndex) { p ->
        val idx = resolvedActiveLayer(p)
        val l = p.layers.getOrNull(idx) ?: return@windowEditPage p
        val updated = p.layers.toMutableList().also {
            it[idx] = l.copy(elements = l.elements.dropLast(1) + arrowStroke)
        }
        p.copy(layers = updated)
    } ?: return false
    relayout()
    return true
}

/**
 * Append the strokes of one **figure** and leave them selected.
 *
 * The slot that drew a figure is gone the moment the pen lifts, and with it the marks that showed where the
 * figure can join (`FigurePins.selectionMarks`): the figure kept its pins, but nothing on screen said so —
 * which reads as a figure with no pins at all. Selecting what the insert wrote is what keeps them there, the
 * same way an inserted plot lands already selected (`DrawingSurfacePlots`).
 */
internal fun DrawingSurfaceView.appendFigures(pageIndex: Int, strokes: List<Stroke>) {
    if (strokes.isEmpty()) return
    val page = pageAt(pageIndex) ?: return
    val layers = page.layers.ifEmpty { listOf(Layer(emptyList())) }
    val target = resolvedActiveLayer(page).coerceIn(0, layers.lastIndex)
    val base = layers[target].elements.size
    strokes.forEach { appendStroke(pageIndex, it) }
    selection = ActiveSelection(pageIndex, strokes.indices.map { ElementRef(target, base + it) }.toSet())
    onSelectionChanged?.invoke(true)
}

/**
 * Select the element an insertion has just appended to page [pageIndex]'s active layer.
 *
 * Every top-bar element lands **selected**, the way a figure's stroke already did and the window's own
 * placements do (`placeLivingElement`): the toolbar's element actions can act on what was just placed, and
 * the tool that placed it goes on working on it — a press with that tool in hand selects what it made
 * (`render/PlacementPick.kt`), so the next drag sizes the fresh object instead of drawing a second one.
 */
internal fun DrawingSurfaceView.selectInsertedElement(pageIndex: Int) {
    val page = pageAt(pageIndex) ?: return
    val layer = resolvedActiveLayer(page)
    val count = page.layers.getOrNull(layer)?.elements?.size ?: return
    if (count == 0) return
    selection = ActiveSelection(pageIndex, setOf(ElementRef(layer, count - 1)))
    onSelectionChanged?.invoke(true)
}

/** [page] with [stroke] appended to its active (or top) layer — the one commit shape ink has. */
internal fun DrawingSurfaceView.withStroke(page: Page, stroke: Stroke): Page {
    val layers = page.layers.ifEmpty { listOf(Layer(emptyList())) }.toMutableList()
    val target = resolvedActiveLayer(page).coerceIn(0, layers.lastIndex)
    // Stamping here rather than at each commit site covers freehand and shapes alike.
    layers[target] = layers[target].copy(elements = layers[target].elements.persistentAppend(withAudioStamp(stroke)))
    return page.copy(layers = layers)
}

/**
 * The font a **figure's own labels** are drawn in (a plot's tick numbers, a dimension's measurement),
 * and its size in pt — the text tool's own default, at 8 pt.
 *
 * Shared beyond this file on purpose: the synthesis export labels a figure it compiles into ink
 * (`XoppSynthesis`), and a table's cells and a plot's ticks must come out in the same hand the app
 * would have drawn them in on screen.
 */

/** The layer new ink lands on for [page]: [activeLayerIndex] when in range, else the top layer. */
internal fun DrawingSurfaceView.resolvedActiveLayer(page: Page): Int =
    if (activeLayerIndex in page.layers.indices) activeLayerIndex else page.layers.lastIndex

/**
 * Apply the eraser disc to page [pageIndex] in the current [eraserMode], on the selected layer
 * only and skipping hidden layers ([PageEraser]). Returns true if anything on the page changed.
 */
internal fun DrawingSurfaceView.eraseOnPage(pageIndex: Int, px: Double, py: Double, radius: Double, mode: EraserMode = eraserMode): Boolean {
    val page = pageAt(pageIndex) ?: return false
    val hidden = page.layers.indices.filter { isLayerHidden(pageIndex, it) }.toSet()
    val target = resolvedActiveLayer(page)
    // `erase` answers null when the disc touched nothing; handing the page straight back keeps this a
    // no-op for the window, so a wipe that erased nothing records no undo step.
    val erased = windowEditPage(pageIndex) { PageEraser.erase(it, px, py, radius, mode, hidden, target) ?: it }
    if (erased == null) return false
    relayout()
    return true
}
