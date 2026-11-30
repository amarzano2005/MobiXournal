# The selection tool: marquee, lasso, handles and transforms

> Read when you change how elements are picked, moved, resized, rotated, aligned or restyled, or the region (background-copy) variant.
> For the task: [How the pen behaves](guide-inking-and-gestures.md), [The words this guide uses](guide-glossary.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

What a selection can then be asked to **do** — copy and drop, align and distribute, and the window's own bar — is [selection-actions.md](selection-actions.md)'s.

## Selecting objects (`render/`)

**Both shells select through the same geometry.** `PageSelection` (the traced region, the `ElementRef`s it
caught, and `translate`/`scale`/`rotate`, which answer with the region moved the same way) and
`SelectionEdit` (the page rewrite: move, scale, rotate, delete — one call per committed gesture) live in
`mobix-core`, beside `SelectionOps` and `ElementShift`. The window's pointer half is its own — which handle
a press grabbed, and how far it was dragged — and is described in
[desktop-workstation.md](desktop-workstation.md); the tablet's is `SelectionGestureController`.

**Selecting objects (`render/`).** The **Select** tools (`EditorTool.SELECT`,
`EditorTool.LASSO_SELECT`, `EditorTool.TEXT_SELECT`, and `EditorTool.BG_SELECT`) share the rail's
Select group, but their gestures stay separate. Object selection (`selectMode`) mirrors desktop
Xournal++: a one-finger **drag** draws a rubber-band marquee and selects every element **wholly
enclosed** by it (desktop's rectangle-select semantics); a one-finger **tap** picks the single topmost
element under the point. Selection is **per page** —
anchored to the page the gesture started on — and elements are addressed by position, not identity, via
`ElementRef(layerIndex, elementIndex)`: a move rewrites the element objects but never reorders them, so
the refs stay valid across a live drag. The picking is pure and JVM-tested — **`ElementBounds` is the
single owner of "what rectangle does this element occupy"**: `ElementBounds.of` gives each element's pt
bounding box (strokes grown by half-width, images/teximages are their box, text a rough content-extent
metric, a plot its frame plus the analysis report when that report is written beside or above the frame) and `ElementBounds.TAP_PAD` is the one hit-test margin. Every consumer routes through it —
`SelectionTester` (picking), `PageRenderer` (viewport cull), `VerticalSpaceOps` (the grab line) and
`ElementEdits.hitsText` (tap-to-edit) — so selection handles, culling and vertical-space insertion agree
by construction rather than by coincidence; nothing re-derives a box locally. The box is a **frame, not
the answer**: a tap on a **stroke** is tested against the stroke's own segments (`StrokeHitTester.hits`,
the eraser's reach, within `TAP_PAD`), because a diagonal line's box is a square of empty paper around
it — reading the box as the element let the selection tool pick ink the pointer was nowhere near.
Rectangles (image, TeX, text, a table, a plot's frame, a symbol) still test their box, because for those
the box *is* what is drawn. A **double-tap while a
Select tool is active** opens the editor of the living element under the point — a table cell, a plot,
a component, a figure — through one dispatch (`render/LivingEditTargets.kt`) and one UI seam
(`ui/LivingEditors.kt`), the same target the action bar's **Edit** button opens; ink is not a living
entity, so a double-tap over a plain page stays the marquee (see [mobix-elements.md](mobix-elements.md)
and `LivingEditCoverageTest`). The five **living
entities** (`.mobix`'s table, plot, shape, circuit and math block) answer through the same seam with a box of
their own — a table's grid, a plot's frame, a circuit's compiled ink and a shape's **vertices**, which
are recomputed on every read so a picked figure is always where its corners are — and each carries
its own handles on top (dividers, sliders, vertex dots): see [mobix-elements.md](mobix-elements.md). `SelectionTester` does
rect-containment / topmost
tap / union-bounds, and `SelectionOps` translates or deletes the addressed elements on a page list
(returning a new list; immutable pages/layers share structure so a snapshot stays cheap). What moving a
single element *means* per kind — a stroke's vertices, a table's origin without its column widths, a
shape's corners, a raw element left alone — is `ElementShift` in `mobix-core`, which `SelectionOps.translate`
calls and the vertical-space tool (in both shells) uses too, so a reflow cannot disagree with a drag. Dragging inside
the selection outline translates the elements live (recomputing from the gesture-start document each
frame so there's no drift) and commits as **one undoable edit**. Dragging into the top or bottom
edge band starts a **drag auto-scroll** (`updateDragAutoScroll` + the `autoScrollCallback` frame
loop): the page scrolls one step per frame and the move is re-applied at the finger's last
position (`SelectionGestureController.moveSelectTo`), so the element rides the scrolling sheet even
under a held finger; a floating **Cut / Copy / Duplicate / Recolour / Width / Delete** bar
(`SelectionActionBar` in `ui/EditorActionBars.kt`, placed by `ui/SelectionActionAnchor.kt`) acts on the
selection (all undoable). **Recolour** opens the shared palette as the *compact* form — one horizontally
scrolling row of smaller swatches, no hint line, **no heading**, width-capped at about seven swatches — not
the wrapping grid the dialogs use: this menu hangs off a 32 dp bar on the selection, so it has to read as
that bar again, one line of colour at the bar's own height, instead of a titled sheet over the ink. The
title was the tallest part of a menu whose whole job is the row under it. The same compact row is what the
toolbar's **Colour & size** pop-up shows, so a colour is picked in one shape everywhere on the canvas. That bar **rides with the
selection** rather than sitting at the bottom edge: the view publishes the selection's box in its own
view px (`DrawingSurfaceView.selectionScreenRect` / `onSelectionRectChanged`, reported from the render
pass next to `reportScroll`) through `PaneState.selectionRect`, and `EditorPaneView` — whose canvas
`Box` *is* the surface's coordinate space — hangs the bar just **below** the box (above it only when
the canvas ends below the selection, clamped inside the canvas either way). It carries **no Done
button**: tapping off the selection clears it, and that same tap starts the next stroke. A press on **empty
paper inside** the outline does **not** let go: the box encloses air, and that air is part of the area the
reader picked, so the press holds what is selected (`SelectionGestureController.beginMove`) whether or not it
landed on the ink. **Only a press outside the outline** clears it — the marquee clears before it starts
tracing (`beginBand`) — which is the same rule the window follows, where the selection is the region it draws
and a click inside it keeps what is picked. Every **placement slot** — a figure, a table, a circuit
part — lets go on paper that holds nothing of its kind (`PlacementPick.letGoOfSelection`), so the tool left
in hand no longer keeps an object selected by drawing another one. A press that stays a **tap** there is *only*
the letting go: the gesture began because the slot is armed, and the release drops it (`ShapeDraft.onlyLetGo`,
read by `DrawingSurfaceStrokes.commitCurrent`) — a figure tool's tap would otherwise write a degenerate figure and
select it straight back, and a part slot would place a default-sized part on the press that meant to get out. A
**drag** is still the drawing it was, so a second object can be laid down without picking the slot again. The
window's slot does the same (`placementPress` → `letGoForSlot`, then its own drag), so a click there is the way
out of a selection on both shells.

What makes that reachable is that a selection survives the **next press**: the pane pushes the live tool onto
its canvas on every touch (`applyLiveStyle`) and `selectMode` used to clear the selection on being set to
`false`, not on *leaving* the select tool — so the clear ran between every pair of presses and the press that
followed always found nothing to act on. `DrawingSurfaceView.selectMode` now drops the selection only on the
transition out of the select tool. Its controls
are 32dp squares rather than Material's 48dp (`SelectionBarButton`), which halves the bar's footprint,
and it arrives **in place** on the shared glass spring (`liquidGlassSpringAnimation`, scale + fade —
the motion every floating surface plays), its offset animated only once it has been measured, so it
never travels in from the canvas edge. Pure placement geometry lives in
`ui/SelectionActionAnchor.kt`'s `selectionBarOffset`, pinned by `SelectionActionAnchorTest`. The other mode bars (paste/region, table) stay on the bottom edge; the PDF-text selection's Copy/Highlight bar is the second bar to float, anchored to the words through `PaneState.textSelectionRect` (`ui/TextSelectionAnchor.kt`, pinned by `TextSelectionBarAnchorTest`). The dashed outline and marquee are drawn by the view over the page stack. Two-finger pan still
works in Select mode (it abandons the in-progress selection gesture).

The outline itself is drawn **exactly on the elements' ink box** (`SELECT_PAD_PX` = 0): a padded box
claims more than the user picked, and the handles' hit radii are what make it grabbable, not an
inflated rectangle. Beyond move/delete, the outline carries **eight resize handles** — for every selection but a line or an
arrow, which wear their two ends alone (below) — the four
**corners** resize about the opposite corner, and the four **edge midpoints** stretch **one axis
only** (`ResizeAxis.X` / `ResizeAxis.Y`, the pure `axisScaleFactor` measuring travel from the opposite
edge's midpoint, applied by `SelectionOps.scaleXY`) — the out-of-proportion resize, so a drawing can be
widened without being made taller. The window carries the same eight: `SelectionOverlay` draws them,
`selectionHandleAt` answers them and `scaleFactors` computes the two factors, so a side stretches one axis
on both shells. A corner of a **single figure** scales each axis by its own ratio (`ResizeAxis.FREE`) by default —
its proportions are the figure's to change — while a **picture**'s and a **mixed** selection's keep them
(`ResizeAxis.BOTH`, one ratio for both axes); the one handle an image gives up is the turn,
because its model carries no rotation. Both shells share this rule and the corner/edge scale math through
`render/SelectionResizeMath.kt`: holding `Shift` on Desktop or toggling **Lock proportions**
(`ChromeGlyph.ASPECT_LOCK` / `ChromeGlyph.ASPECT_UNLOCK`) on Android's `SelectionActionBar` forces
`ResizeAxis.BOTH` (`sx == sy`) on any corner drag, including a single `ParametricShapeElement` (switching
its vertex grips to the eight box handles while locked, so corners scale proportionally and edge-midpoint
handles continue to stretch X and Y separately). Both shells cap a handle's reach **per axis**, at a third of that axis's own
extent, so a small element keeps a middle to be moved by.

A **line** and an **arrow** are not figures with a box to stretch: they are a **shaft**, with the two freedoms
one grip can read — its length and its inclination (`SelectionShaft`, answered by `shaftOf`). Neither shell
draws a box round one — a rectangle would promise eight handles the ink does not have — and both wear their
two grips on the shaft's own ends: the line's two ends, the arrow's tail and the tip of its head. Dragging one
takes that end where the hand travels and leaves the far one still, which is a **free** resize with the width locked:
one similarity transform (`SelectionEdit.similarity`, a uniform scale and a turn about the same anchor), so the
drawing keeps its shape and the width of its pen while it gets longer, shorter or re-aimed. The turn ring is
attached to the ink rather than floating: it hangs a gap's length off the shaft's middle, on the side that is
upward on the page (`shaftTurn`). A **flat** box keeps the same two grips, which is why a horizontal line
behaves as it always did. A drag on the
band above or below such a box carries it, which is where the dead edge handle used to be. A resize stretches **geometry, not ink**: stroke widths are
carried through untouched (a longer arrow is not a fatter one) and a recognised arrowhead stays at
the size it was drawn, so only the shaft lengthens (`StrokeStretch`), while text sizes follow the
scale because letters are the figure there. Their grab radius is capped at a **third** of the
selection's on-screen size **on each axis** (`DrawingSurfaceDefaults.handleReach`; the axis
`DrawingSurfaceDefaults.isFlat` calls a line's own thickness keeps the whole radius), because a fixed 30 px
radius swallows a small selection whole, turning an intended *move* into a resize: a third is the
largest cap that leaves the middle a move, since the edge handles sit half a side out from it. On the
tablet that reach is **outward** only: a press deeper inside the box than a `HANDLE_INSIDE_PX` band
(a third of a small axis at most) is the **body** and moves the selection — `beginHandleResize` asks
`insideSelectionBody` first, so only the border band the drawn dots straddle resizes, and a line keeps
its end handles, having no interior to protect. `SelectionHandleRadiusTest` pins both. A **pin** is never drawn on a handle either, and the two wear different shapes, so a mark is read before it
is aimed at: a **filled dot** is a pin the gesture can join (in the pin red), a **square** is an existing
wire's end, a **hollow ring** is the selected element's **own** pin — the point that will land on one of
them — and a filled **accent** dot with its arms is a handle. The marks stand at **rest**, not only under a
gesture: an armed placement tool already shows what its object could join (a connector's `gestureTargets`, a
figure's `FigurePins.joinedBy`), so the sheet answers before the hand goes down. They used to arrive with the
gesture, which made an armed tool look like a sheet with no pins until the press had already been made. The
window paints them from the same rule: `markKindFor` answers which slot's marks the sheet wears and its overlay
draws a connector's targets or a figure's `joinedBy` ends (`drawArmedMarks`), so an armed slot answers before
the hand goes down on both shells. A figure's border pins *are* its box's corners
and side midpoints, exactly where the eight handles are, so drawing both stacked two dots on one point and
left the reader unable to say which was which; the overlay therefore drops the pins a handle already sits on
(`FigurePins.withoutHandles`), and a line's own pins are its two end handles, so it wears no ring of its
own. The handle keeps that point because it is the one a **press** acts on: on the tablet a pin is a mark
and a magnet, never a grip — a press on one **joins** it (below).

Which pin a drag **joins** is settled by the hand, not by distance. A moved part carries several pins, and
the nearest pair could join one the reader never aimed at — drag so that the second pin passes 4 pt from a
terminal while the one under the finger is 12 pt from its own, and the part "attaches to the wrong point".
`snapTranslationTo` therefore takes the point the drag went down on (`grab`, the press the controller
latched in `beginMove`) and asks the **pin nearest that press** first, falling back to the nearest pair
only when that pin has nothing in reach; the window passes the same point from its own gesture.
`PinMagnetTest` pins both halves, and `FigurePinsTest` the marks a handle owns.

A **press** on a marked pin is that join taken literally, under the **select** tool. With one element selected, a
press on a compatible mark — the filled dot or the square, within the magnet's own reach
(`CircuitSnapping.thresholdFor`) — moves the element onto that pin in **one undoable edit** and leaves it
selected: the press was aimed at the mark, not at an object, so the part the pin belongs to is never picked,
which is exactly what a press there used to do. With a **drawing** tool in hand the same press is the drawing's,
and it starts the stroke **on** the pin (`PlacementPick.pinUnderPress`: the pins the draft's magnet would catch,
within the stroke's own reach), so a wire leaves the terminal and a part is never picked out from under a mark —
the pin used to be the most specific *pick*, now it is the most specific *anchor*.
The own pin **nearest the target** travels, so the element takes the shorter way, and a mark that is already a
joint (a compatible pin sitting on one of the element's own pins) is not a target at all:
`FigurePins.SelectionMarks.joinable` is the one list the overlay paints and the press joins, so nothing on screen is unpressable and nothing pressable is invisible. The press is asked **before** the select tool's own
press, because a mark is the more specific target than the ink under it. This is the tablet's rule (`render/SelectionPinConnect.kt`, the pure half `FigurePins.pressJoin`, pinned by
`FigurePinsTest`) — and the window now answers the same press (`joinSelectionToPin` in
`DesktopSelectionCommands.kt`, before its grips and its pick): a press on a compatible mark moves the
selected element onto it there too, one undo step, outline carried along. A press on one of the element's
**own** pins is still the window's grab, which is what moves a part by its terminal. The end a shaft drag moves is
the **ink's own end**, never the point the press landed on: a hand goes down within a fingertip of it, so a
ratio read from the press scaled the shaft by `length / pressDistance` and the tip came out short of the pin
the sheet had lit (`shaftResizeToPin`, `ShaftResizeTest`). A joint is one joint whichever
end is drawn second, so a **line reaches an arrow's tip**: refusing it kept the hand's few points of slop and
left the tip's handle and the wire's end pin a tenth of an inch apart, which read as a pin that had missed its
point. An arrow offers its tip and nothing else, so nothing else can be caught by mistake. A **part resizes in
two dimensions, on its own axes** (`SelectionOps.affineXY`): a component is a symbol generated from the axis
its pins sit on (`CircuitInk`), so the pins state its **length** and `CircuitElement.height` the extent
**across** it — the same two sizes a drag gives it when it is placed. A page stretch is read on those two
axes (`hypot(sx·cos, sy·sin)` along the part, `hypot(sx·sin, sy·cos)` across it), so a side handle makes the
symbol taller or shorter without lengthening it, a corner gives the two sizes a ratio each, and a part lying
on the page's axes puts its ink exactly where the dragged corner went. The axis is the line the part was
**drawn from**, never the longer side of its pins' box (`CircuitInk.axisRunsAlongX`): a gate states its
inputs on both axes, so reading the box turned the whole symbol a quarter turn the moment a handle made it
taller than it is long — a size deciding what the symbol is. The pins are then put back onto the symbol that
will be drawn, on **both** axes: along the part at the page's ratio, and across it at the change of the height
**actually drawn**, because the library sizes a gate's input leads from its length (`CircuitShapes`).
Lengthen a gate and the leads spread apart, so pins that only followed the page were left hanging inside a
body they no longer met, and gates alone showed it — a two-terminal part has nothing across its axis to move.
There is no shear in the model, so a
stretch running diagonally to the part becomes the two lengths those projections give — exact on the page's
own axes, the closest a symbol can come at an angle, and never the sideways slide that used to leave the pins
short of the box the handles were pulling (`CircuitResizeTest`). A part no handle has stretched stores no
height at all, and the symbol library's size for its length is the authority. A box with **no extent on an axis** wears no handles across it: a
selection around a part drawn as a line carries no height worth stretching, its top and bottom handles would
land on the mid-line where the hand presses to carry it, and a handle that could only multiply by one hands
the press back to the body (`SelectionMovePaintTest`). The same rule makes a **corner** drag on a line its end
handle — the aspect lock has no ratio to keep on a flat axis, so it is skipped rather than copying a factor
read off a couple of points of ink — and a scale is bounded (0.05–20) so a short span cannot turn a hand's
travel into an explosion (`DesktopSelectionTest`). The outline also carries — for selections of strokes, circuit components, or parametric shapes — a **rotate knob** (`SelectionOps.rotate`), whose stem anchors to the single element's real outline (`ElementHitTester.rotateStemRight` on mobile, `rotateStemTop` on desktop) so it never floats off triangles or rotated figures. A single selected `ParametricShapeElement` draws a polygon-hugging outline with vertex handles and the rotate knob (no rectangular box), while multi-selections keep the shared rectangular group box. Picking an unselected hollow figure uses its outline. An existing highlight also accepts presses in its interior. A **lasso** marquee
(`lassoMode`) selects everything wholly inside a traced polygon (`SelectionTester.inPolygon`). Parametric figures use
their vertices or sampled conic outline. Splines use their sampled curve. The test also samples between
vertices, so a concave loop that crosses a figure's side does not count as enclosing it.
Both the lasso and rectangle judge a **stroke's own points**, never its bounding
box — a diagonal or curved stroke's box reaches past the trace, so a box test dropped exactly the stroke
the user had drawn a loop or a box around, and a thick marker band's box spills half its width past the
line it was drawn on; rectangular elements (image, TeX, text) still test their four corners. Both containment tests are **tolerant by `ElementBounds.TAP_PAD`** — the same
margin a tap pick uses: a rect-select box is grown by the pad, and a lasso point counts as inside
when it is within the pad of a polygon edge, so a hairline stroke or an empty text box traced
closely isn't dropped for landing a hair outside. Both containment tests also sweep **only the
active layer** (`onlyLayer`, resolved from `resolvedActiveLayer` by `SelectionGestureController`),
matching desktop Xournal++'s current-layer selection so a marquee never grabs ink the user isn't
editing; with no layer chosen yet the sweep falls back to the whole page. (A single **tap** pick is
still page-wide — `pickTopmost` sweeps every layer, prefers the closest hit within its tolerance, and
breaks ties by topmost — and it judges a stroke by its ink, which is how a tap evades the empty half
of a diagonal's box; on desktop, `PICK_PX` scales the click radius with zoom and `finishedSelection`
tightens a completed marquee or lasso to `SelectionTester.boundsOf`.) **How far a lasso was traced** is measured by the
**extent of the traced path**, not by the gap from its first point to its last (`lassoExtentPx`): a
lasso closing back onto — or beside — its own start leaves that gap at zero, and reading it as the
drag distance made a real lasso look like a tap, so it picked the topmost element under the pen (or
nothing) instead of what it enclosed. The rectangle marquee, whose corners *are* its ends, keeps the
start-to-end measure. The traced path is stored in **page-local pt**
(`SelectionGestureController.lassoPoly`), converted as each sample arrives rather than on release,
and the overlay converts it back to view px with the *current* scroll each frame — so scrolling or
zooming mid-trace can't drift the shaded region away from the polygon that is tested, and the
overlay's closing segment is the same last→first wrap `inPolygon` assumes. **Cut / copy / paste / duplicate** run through a view-held element clipboard
(`SelectionOps.elementsAt` + `addToTopLayer`, which reports the pasted refs so the copies are
selected); paste lands on the visible page, **centred on the current viewport** (`SelectionOps.boundsOf`
+ the target box's `toPt`) rather than back at the copied-from spot. **Paste lives in this floating bar**
(`SelectionActionBar`, via `pasteFromActionBar`) rather than in a bar of its own: it sits beside Copy,
and since it needs no selection the same bar stands in at the bottom centre — the page-level spot —
carrying Paste alone when nothing is selected. That is what keeps it reachable *while* something is
selected (so a second copy can be pasted without deselecting first) and keeps the button with the
actions it belongs to, instead of a lone pill that vanished the moment anything was picked. `Paste`
first switches the tool to
`EditorTool.SELECT` unless a select tool is already active: only `SELECT`/`LASSO_SELECT` route
touches to `SelectionGestureController`, so pasting under `BG_SELECT` would otherwise draw the copies
as selected while they stayed undraggable — and the next touch would start a new marquee and clear
them. Dropping a move over a **different page** re-homes the
elements onto that page (`SelectionOps.moveToPage`, mapping through both pages' pt frames). The
floating action bar also **recolours / re-widths** the selection (`SelectionOps.restyle`).

## Background-copy (region) select

The background-copy variant (`backgroundSelectMode`) is intentionally not a selection transform. A
drag records only a rectangular marquee, clips it to the page, synchronously resolves the page's
background bitmap (`PdfPageCache.render` or `ImageBackgroundCache.render`), then
`PageRegionRenderer.render` composites the page background and all layers into a capped PNG. That PNG
is wrapped as one `ImageElement` in the same view-held clipboard the normal Select tool uses, so
Paste can drop the flattened region like any other copied image. There is no lasso path for this
tool; the copied result is one flat bitmap rather than editable elements.

The marquee **survives the release**: `commitBackgroundSelect` keeps it as `backgroundRegion` (page
index + `Bounds` in page-local pt, so it stays put under scroll and zoom — `drawBackgroundRegion`
maps it back through the `PageBox`) and reports it through `onBackgroundRegionChanged`, which drives
the **Copy** and **Cut** buttons in `SelectModeBar` — now purely the *region* bar, since Paste moved
to the selection action bar above. The release itself **never writes the clipboard**
— only an explicit Copy/Cut does — so marking out a region can't silently discard what the user had
copied. Copy runs `captureBackgroundRegion`, and can be pressed again after the clipboard has moved
on; **Cut** captures and then deletes, as **one undoable edit**, the elements `SelectionTester.inRect` finds
wholly inside the region on the page's **active layer** (the same containment and active-layer rule
the rectangle marquee selects by, so a cut never takes ink the user can't currently edit). The page
background is a page attribute rather than part of the region, so it is copied but never erased. The
region is view state only — never recorded in history — and clears on a new marquee drag, on a tool
change (the `backgroundSelectMode` setter), on Back, and on `load`.

## Unified interaction contract (`ElementInteraction`)

`mobix-core`'s `ElementInteraction` defines one exhaustive `ElementInteractionProfile` per `Element` subtype (`HitMode`, `ChromeMode`, `supportsAspectLock`, `PinRole`, `rotatable`), shared by both Android and Desktop:

- **Picking and moving a figure:** a hollow figure is first picked from its outline or with the lasso. Once selected, the painted highlight is draggable from its interior, including when aspect-lock shows the bounding box on Android. Handles still take precedence. With no active highlight, nested objects remain individually pickable.
- **Pure creation tools (Model 1):** while a creation/placement tool is active and a selection exists, presses interact with that selection's grips/handles/body; tapping outside **deselects without immediately creating a new object**. When no selection is active, creation tools always draw/place rather than picking existing objects underneath — selecting existing elements is the Select/Lasso tool's job.
- **Handle visual vocabulary:** corner handles draw as rounded squares, X/Y edge-midpoint handles draw as oriented pills and hide automatically on axes shorter than `MIN_EDGE_HANDLE_SPAN_PX` (48 px), vertex/spline nodes draw as circles, and magnetic pins draw as diamonds.
- **Proximity-only pins (no tap-to-teleport):** magnetic pins (including circuit terminals) stay hidden at rest and reveal only within `PIN_REVEAL_RADIUS_PX` (84 px) of the live pointer during drawing, selection drags, or stylus hover. Snapping occurs exclusively via dragging/drawing; tapping another element or its pin never teleports the current selection.

