# Shape perfection engine — when a stroke snaps, and to what

> Read when you change the dwell trigger, the tremor filter, a recognised class or one of its thresholds.
> For the task: [Inking and gestures](guide-inking-and-gestures.md).

**The question this answers:** a freehand stroke has just been drawn (or the stylus is resting on the
glass) — is it a primitive, which one, and by what test? This spoke owns the shape recogniser: the
trigger, the sample filter, the classes and the thresholds. The *tools* — which tool recognises, the
Settings switch, the hold-to-snap gesture and its timer — are owned by
[`drawing-tools.md`](drawing-tools.md).

Everything here is live: the recogniser runs on lift-off in the Android editor and on the 300 ms
dwell, on the pen and the highlighter alike.

## The trigger

| | |
|---|---|
| Hold before snapping | `SHAPE_DWELL_MS` = **300 ms** of stillness |
| "Still" means | the tip travels **under `3 pt / zoom`** (`ShapeDwell.slopPt(zoom)`) between samples |
| Minimum stroke size | **12 pt / zoom** for a straight line (`On hold`), **24 pt / zoom** in `Automatic`, and **40 pt / zoom** for other figures (`RecognitionContext`) |
| Post-snap adjustment | keeping the tip down and dragging past the dwell slop adjusts endpoints or scales/rotates closed shapes live with 15°/45°/90° angular detents, live dashed guide line + degree badge, and Android `CLOCK_TICK` haptic ticks (`ShapeAdjuster`) |
| Undo safety | **2-step undo with auto-compaction** (`EditHistory.recordWithIntermediate`): immediately after any snap (single- or multi-stroke), the first Undo restores the simplified raw freehand ink and the second removes it; any subsequent edit compacts the transient raw snapshot away so older snaps undo in 1 step |
| Row | Settings → Figures → **Shape recognition**: **Off**, **Automatic** (`recognizeShapes`, at the lift) or **On hold** (`recognizeOnHold`) |

The timer is re-armed by every movement past the slop, so a hand that keeps writing never snaps
mid-letter; 300 ms is above the stalls inside a word and below the pause a person makes when they
mean "make this a shape". A hold is a **preview**: nothing is committed until lift-off, and dragging after
a snap adjusts the preview live via `ShapeAdjuster`.

## General rules for recognisers

Every geometric recogniser in `mobix-core` follows six shared invariants so existing and future
shape classes stay consistent across Android and Desktop:

1. **Uniform arc-length resampling (`StrokeResampler`)**: curve and conic fits (`EllipseRecognizer`,
   `ArcRecognizer`) resample input to 64 uniform arc-length points so slowing down or dwelling never
   biases centres or axes.
2. **Zoom-aware context (`RecognitionContext`)**: minimum sizes (`20 / 40 / 60 pt`) and dwell slop
   (`3 pt`) scale inversely with clamped viewport zoom (`0.25×..4.0×`).
3. **Continuous conic coverage**: `CircleRecognizer` takes strict circles (`det > 0.95`), while
   `EllipseRecognizer` covers `aspect >= 1.0`, snapping `aspect < 1.12` cleanly to `CIRCLE` so there is
   no dead zone.
4. **General N-gon agreement (`3..6` sides)**: `PolygonCorners` + `ShapeRecognizer.generalPolygon`
   recognise triangles, rectangles, and general 4..6-gons (rhombuses, trapezoids, pentagons, hexagons)
   under the same `agreement` gate, emitting living `ParametricShapeElement`s.
5. **Interactive post-snap adjustment (`ShapeAdjuster`)**: dragging after hold-to-snap scales/rotates
   closed shapes around their centroid or moves line/arrow endpoints with 15°/45°/90° detents, a live
   `ShapeSnapGuide` overlay (`AndroidShapeGuides` / `DesktopShapeGuides`), and Android `CLOCK_TICK`
   haptic ticks on snap and detent transitions.
6. **Multi-stroke composition (`MultiStrokeRecognizer`)**: when single-stroke recognition declines, a
   straight shaft followed by a chevron arrowhead composes atomically into a single `ARROW` stroke
   carrying `FigurePins.FIGURE_ATTRS` on both Android and Desktop.
7. **Over-drawing tail trim (`LoopTrim`)**: closed-shape candidates (`PolygonCorners`, `CircleRecognizer`,
   `EllipseRecognizer`) trim naturally over-drawn tails (380°–440°) when a head-to-tail intersection
   or close pass encloses at least 60% of total arc length.
8. **Unbiased conic fitting (`ConicFit`)**: `ArcRecognizer` uses Taubin's circle fit (with Kåsa fallback)
   to avoid inward radius bias on short arcs; `EllipseRecognizer` tries Halíř–Flusser direct least-squares
   fitting first (with covariance-projection fallback).
9. **Conservative regularity snapping (`ShapeRegularity`)**: post-fit refinement snaps diagonal lines
   within 4° of ±45°, rectangles within 7% aspect of square, equilateral triangles within 6% side spread,
   and single near-right angles (within 4° of 90°) onto the hypotenuse Thales circle.

## The tremor filter

`StrokeSmoothing` runs before the fit on a copy of the samples: an exponential moving average
(α = 0.5) whose displacement is clamped to 1.5 pt.

- The **average** is what makes the thresholds meaningful on real input: a stylus reports every few
  milliseconds and a resting hand trembles, and the straightness measure below reads that tremor as
  curvature — a drawn line can otherwise sit just above the line threshold and be left as drawn.
- The **clamp** is what keeps corners. An unclamped average lags every turn, so a triangle's vertex
  drifts back along the incoming edge and the corner detector stops seeing a corner.
- The **first and last** samples are never filtered: the stroke must start and end where the tip did,
  and the line test measures the tip's stray from the fitted line.

Only the recogniser sees the filtered copy. What commits is either the geometry a fit *emits* or the
raw samples untouched.

## The pipeline

Each stage rejects rather than guesses. A stroke that matches nothing commits as drawn. **Recognition
sensitivity** scales the fit tolerances for lines, polygons, arrows, circles, ellipses and arcs in
both **Automatic** and **On hold**. At the default 1.0× the tolerances in the table apply. Shape size,
sample counts and basic proportions still determine which kind of figure a stroke can represent.

| Order | Class | File | Accepts when |
|---|---|---|---|
| 1 | **line** | `ShapeRecognizer` | one straight segment, `Inertia.det` < 0.015 (a piece of a polygon is allowed 0.045), or a short monotonic line (`span < 80 pt / zoom`) passing `ShapePolygonFit.isStraightShortLine` (low path/chord ratio and perpendicular stray under `max(2.0 pt / zoom, 5.5% chord)`); near-horizontal/vertical fits snap flat |
| 2 | **triangle**, **rectangle / square** and **polygon (4..6)** | `ShapeRecognizer` | a ring of three to six fitted sides **that also agrees with the ink** (see below); rectangles snap corners within 15° of square (tilt under 5° dropped to page axes), while non-square 4..6-gons emit `FigureKind.POLYGON` |
| 3 | **triangle** / **rectangle** / **polygon** from corner fallback | `PolygonCorners` | the piecewise fit did not produce a ring that agrees: Ramer–Douglas–Peucker finds 3..6 corners and the same rebuild and agreement test run on them |
| 4 | **arrow** | `ArrowRecognizer` | a straight shaft ≥ 60 pt / zoom with ≤ 10% bow, two barbs 10–55% of its length (within 2.5× of each other) not past the point, and the stroke returning to the point between them |
| 5 | **circle** | `CircleRecognizer` | roundness `det` > 0.95 and a length-weighted radial residual < 0.10 × the radius |
| 6 | **ellipse / near-circle** | `EllipseRecognizer` | **closed** (ends within 30% of the bounding diagonal), resampled uniformly along arc length, axes 1.0–6× apart (snapping `< 1.12` to `CIRCLE`), mean rim residual ≤ 0.10 and no single sample above 0.45 |
| 7 | **arc** | `ArcRecognizer` | **open**, chord ≥ 60 pt / zoom, resampled uniformly, sweep 100–300°, monotonic (backward reversal ≤ 15°), mean distance from fitted circle ≤ 6% of radius, radial spread ≤ 35% |
| 8 | **double / curved arrows** | `CurvedArrowRecognizer` | raw samples: straight bidirectional (matching barb pairs on both ends, shaft ≥ 60 pt / zoom), curved single/bidirectional (Taubin arc, sweep 45–300°, bow > 10% of chord, barbs aligned to end tangent) |
| 9 | **L-polyline / elbow** | `OpenPolylineRecognizer` | open two-segment stroke: each leg ≥ 40 pt / zoom, interior angle 90° ± 12°, straight legs (`det < 0.025`), at least one leg within 15° of page axes (rejects diagonal check marks and handwritten `L`) |
| 10 | **multi-stroke composition** | `MultiStrokeRecognizer` | straight/curved shaft + chevron → `ARROW`/`CURVED_ARROW`, straight arrow + tail chevron → `DOUBLE_ARROW`, two semicircles (120–230° each) → living `CIRCLE`, or 2..8 strokes closing a 3..8-gon |

The polygon fit is desktop Xournal++'s own (`findPolygonal` recursion on `Inertia.det`, then
`optimizePolygonal` nudging each break to its local optimum), and the emitted geometry comes from the
fitted lines' **intersections**, so it is cleaner than anything read off the samples. Every tolerance
is relative to the stroke's own size (`RecoSegment.radius`), never an absolute pt budget, so the same
wobble passes on a small circle and a page-sized one.

## The agreement test, and why a rectangle used to become a triangle

Upstream reads the **topology** of the fit as proof: three segments that close are a triangle. That is
the single worst thing the port did on a tablet. The splitter guesses an even split first and grows one
straight piece out of it, so a squat rectangle drawn in one stroke — the wide, shallow box most people
make — can run out of search budget one corner short. Its three fitted sides still close, through the
fourth side's chord, and the recogniser emitted a **triangle**: it snapped, and it was wrong.

So a rebuilt polygon is now measured against the ink that produced it before it is emitted
(`ShapeRecognizer.agreement`), against three tests:

| Test | Threshold | Why |
|---|---|---|
| mean distance from the samples to the polygon | ≤ 3% of the diagonal | the polygon is where the ink is |
| 90th-percentile distance | ≤ 6% of the diagonal | a hand-drawn corner usually overshoots, and a few samples must not veto the fit — a *missing side* moves far more than a tenth of them |
| every corner ≥ 12°, every side ≥ 5% of the diagonal | — | a sliver is not a figure |

Both classes are asked, and the **closer** one wins rather than the first one in a cascade. When the
fit agrees with neither, `PolygonCorners` steps in: closure accepts gaps up to **22%** of the diagonal
(`CLOSE_FRACTION = 0.22`), RDP tries `2%` (`EPSILON_FRACTION`) and retries once at `3.2%` (`WOBBLE_EPSILON_FRACTION`)
when hand wobble splits a side past 6 chords, merges the seam and micro-bevels (`< 5%` of diagonal),
and runs the same line fit, intersection, rebuild and agreement test on that 3..6-gon ring. RDP assumes
nothing about where the sides are, so the four corners of a squat rectangle, rhombus or trapezoid, the
three of a wide triangle, and 5..6-gons come out at any sample density — a fast square drawn with three
samples a side is recognised now, where before it was left as ink.

What the fallback cannot do is invent a figure: a circle has no corners to cut, and a polygon that
hugs a scribble fails the agreement test. It only offers a corner set the first detector missed.

`Inertia.det` — a normalised second-moment ratio that falls to 0 for a perfect line — is deliberately
kept instead of a regression R²: it is the number the desktop thresholds, so the same stroke is judged
the same way in both apps. The curve classes add their own measures (radial residual for the circle
and ellipse, least squares for the arc) because a moment ratio alone cannot separate an oval from a
circle.

The **arrow** is the one class measured on the raw samples: its point is a corner where three legs
meet, the filter's clamp rounds it slightly, and a rounded point is no longer the sample furthest from
the tail — the whole reading would come off the wrong vertex.

## Deliberate rejections

- Marks below the minimum size stay as ink at every sensitivity.
- A closed loop is never an arc and an open sweep is never an ellipse — closure is a class boundary,
  not a hint.
- An **oval is not a circle**: `CircleRecognizer` refuses non-round strokes on purpose rather than
  fitting the closest circle.
- A letter-sized `C` (chord under 60 pt) stays ink. A *deliberately* large `C` will snap to an arc:
  geometrically it is one, and the class is worth more than that edge case.
- A check mark is not an arrow — it has one barb, not two.
- Handwriting, squiggles and blobs match nothing and are kept exactly as drawn.

## Provider / format boundary

A recognised shape is an ordinary constant-width `Stroke` — no new element, nothing to preserve, and
it round-trips through `.xopp` and `.mobix` like any ink. One code divergence from upstream exists:
`RecoSegment.calcEdgeIsect` returns `null` for parallel pieces where the C++ divides by zero and would
write an infinite point into the `.xopp`.

## Status

The recogniser itself lives in **`mobix-core`** (`render/ShapeRecognizer.kt` and its companions), not in the
app module: it was always pure, and both shells run the same dwell. The rule they share is
`ShapeDwell` (the 300 ms, the 3 pt slop, and the figure a stroke is offered to); what differs is the
clock. The tablet posts a `postDelayed` from `HoldSnap` (`CanvasHoldSnap.kt`); the window has no such thing, so
`PageInkGesture.dwellCheck` times the rest itself — from the last **move**, with the slop deciding
(`System.nanoTime`), because a Wintab driver keeps reporting the same position while the pen rests on
the glass and a clock stamped on every sample never aged at all. It is called from the tablet packet
path's silent timer and flush, from the Compose `withFrameNanos` loop in `PageCanvasInput.kt` (so
mouse/trackpad and non-packet pens preview hold-to-snap live too), and once before a lift.

- **Live**: factory default **`On hold`** (`figure.recognizeOnHold = true`, `figure.recognizeShapes = false`);
  dwell (300 ms) and lift-off recognition across lines, triangles, rectangles/squares, general 4..6-gons,
  arrows, straight/curved bidirectional arrows, curved single arrows (`CurvedArrowRecognizer`, tip-return
  tolerance `0.24`), conservative 90°±12° L-polylines (`OpenPolylineRecognizer`), circles, ellipses, and
  monotonic arcs (`ArcRecognizer` rejects reversals > 15°); over-drawing tail trimming (`LoopTrim`, rejecting
  head/tail excursions > 25% outside the loop box so tailed `6`/`9`/`d`/`p`/`q`/`b` stay ink);
  Taubin circle/arc and Halíř–Flusser direct ellipse fits (`ConicFit`); conservative regularity snapping
  (`ShapeRegularity`); zoom-aware thresholds (`RecognitionContext`); **handwriting protection**
  (`HandwritingGuard` with a zoom-safe floor capped at `1.25×`, standalone glyph/digit envelope for isolated
  characters `0`–`9`/letters/`-`/`/`, horizontal and vertical column clustering across the last 40 strokes,
  underline exception allowing clean horizontal strokes ≥ `24 pt / zoom` directly beneath word strokes while
  keeping fraction bars with denominators below protected, multi-stroke composition gating for polygons/
  two-semicircle circles/arrows on both shells, and `24 pt` minimum line threshold in `Automatic` mode only,
  never blocking `On hold`);
  **unified error-scored classification** (`ShapeRecognizer.classify` delegates directly to the top of
  `ShapeCandidates.classifyAll`, scoring candidates with normalized outline error plus light Occam
  penalties and filtering secondaries by competitive margin); **context-aware page snapping**
  (`ContextShapeSnap` / `PageContextSnap`: bounded `O(K)` active-layer neighbour snaps for `Pin`,
  `Parallel`, `Normal` within 5°, `Concentric`, `Tangent`, `Aligned`, and `Grid`, covering lines, arrows,
  double arrows, curved arrows via similarity transform, L-polylines preserving 90° elbows, circles, and
  rectangles; real viewport `visibleBounds` on both shells; `Automatic` gated to ≥ 60 pt / zoom with 8 pt
  pin radius, proportional pin pull ≤ 25%, and anti-collapse guards); interactive post-snap drag adjustment
  with 15°/45°/90° detents and stabilized guides (`ShapeAdjuster`, `ShapeGuideStabilizer` 120 ms hold,
  angular hysteresis 4.5° enter / 7.5° exit, pin hysteresis 1.43× exit, badge anchored to the active
  drawn endpoint via `badgeX`/`badgeY`, cached Android `Paint`/`RectF`, Android `CLOCK_TICK` haptics); **ranked
  multi-hypothesis candidates** (max 4 geometric + `Keep ink`) and live **multi-stroke hold previews**
  with preceding consumed strokes dimmed to ~18% alpha on both shells; compact floating candidate pill
  (`ShapeCandidatesBar` / `DesktopShapeCandidatesBar`, shown only when ≥ 2 competitive geometric
  hypotheses or a live multi-stroke hold match exist, scoped under Settings/dialogs with 4 s auto-dismiss,
  plus Desktop Surface Dial 15° step cycling); 2-step undo with auto-compaction
  (`EditHistory.recordWithIntermediate`); retroactive lasso **Beautify shapes** (`SelectionBeautifier`,
  single undo step, handwriting preserved, reciprocal alignment pass, English status notice when nothing
  matches); **local per-class calibration** (`ShapeCalibration`, integer accepted/rejected counters,
  smooth damping clamped to `0.75..1.25`, **Reset calibration** row in Settings → Figures on both shells);
  and living `ParametricShapeElement` commits for closed polygons and conics (`[N, E, S, W]` handles).
  Verified by the deterministic tremor corpus in `ShapeCorpusTest`, `SelectionBeautifierTest`, and
  `ShapeCalibrationTest`.
- **Not built**: angle-set authoring for shapes whose angles are authored rather than recognised.
