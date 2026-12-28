# Authoring non-stroke elements: text, LaTeX, images, plots, tables, circuits

> Read when you work on the Text, Image, LaTeX, Plot, Table or Circuit tool, or on vertical space: what a
> press places, what the window asks first, and what one undo step is.
> For the task: [What works, and what is not there](guide-limitations.md), [Placing a plot, table or circuit](guide-stem-tools.md), [The words this guide uses](guide-glossary.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md). The stroke tools are
[drawing-tools.md](drawing-tools.md)'s; what an element *is* on disk is
[mobix-elements.md](mobix-elements.md)'s, and the living entities are
[mobix-living-entities.md](mobix-living-entities.md)'s._

## Authoring non-stroke elements

**Authoring non-stroke elements.** With the **Text**, **Image**, or **LaTeX** tool active, the
surface is in a *placement* mode (`placeKind`): a one-finger tap (not a drag) raises `onPlace` with
the page-local point, which `EditorOverlays` turns into inline on-canvas rich-text editing for Text
(`InlineTextEditor` / `AndroidRichText` with the floating `TextFloatingBar` for font, size, colour,
highlight, styles, alignment, lists, and line spacing, plus drag handles for width and box resizing),
a keyboard dialog for LaTeX, or, for images,
an `onPickImage` callback up to `MainActivity`'s image insert path. On Android the **Image** slot is a
pop-up button like Layers and Pages: a tap opens its two-cell icon grid at once and selects no tool,
choosing **Gallery** (first) or **Camera** (second); tapping a choice opens that source immediately.
The returned picture is normalised off the UI thread, inserted centred in the visible viewport (or at the
tapped/dropped page point, clamped inside the sheet) as one undoable edit, then selected after switching
the canvas to **Select** so it can be moved and resized at once; the viewport reveals it through the shared
`ViewportReveal` arithmetic when an explicit point would leave it off-screen. A page tap with the Image
placement tool active opens the gallery and preserves the tapped point on that page. Camera
permission is requested only when **Camera** is tapped; the capture writes a temporary JPEG under
`cache/camera/`, reads and normalises it off the UI thread, and deletes it.
The chosen content is inserted via
`insertText` / `insertTex` / `insertImage` / `insertImageCentered` — each a single undoable edit appended to the page's top
layer. Tapping an existing text box reopens it for editing (clearing the content deletes it);
matched by element identity. The view keeps the loaded document intact and only appends/edits, so
every page, layer, and element round-trips through save.

**On the window** the Text slot (`X`) is the same tool, typed in place rather than in a dialog: a press
opens a field **over the sheet** (`TextBoxHost`), positioned by the same page-points-to-pixels mapping the
ink is drawn with, in the ink's colour and at a size the pen's width sets (8–48 pt, `TextAuthoring`).
The slot's pointer is the **text cursor**, not the pen's ring: a circle the size of the nib promised a
band of ink no character has, so the ring is not drawn for Text at all (`toolPointerIcon`), and the field
under it shows the caret instead.
The field wears **no surface**: what is being typed is page content, like the strokes a draft draws, so the
words appear in the document's own ink and face at the document's own place — and, with its padding gone,
exactly where the commit will write them. Only the accent caret marks it (`DesktopTextPaintTest` reads the
paper through a point inside the box). It also breaks lines **where the page does**: a legacy plain `.xopp` `<text>`
carries no `widthPt`, so it wraps on explicit newlines only and auto-sizes horizontally, while a
wrapped or rich `TextElement` stores an optional `widthPt` and wraps via `RichTextLayout` across
the canvas, PDF (`PdfRichTextOps`), SVG (`PageSvgWriter`), and `.xopp` synthesis (`RichTextInk`
with `mobix:meta` revival) — keeping cursor placement and line breaks aligned on commit.

Nothing is written while typing — the shell holds a `TextBoxDraft` (`DesktopTextBox`), so the page and its
history are untouched — and the commit (`Esc`, `Done`, a click elsewhere, or leaving the tool) appends **one**
`TextElement` to the page's top layer as one undo step (without leaving a selection box in Text mode; editing from Select via double-click or Edit keeps the selection on `Done`/`Esc`, while clicking outside the box commits and deselects). Live text boxes expose top move, left/right wrap-width, bottom height, and bottom-right corner resize handles. A blank box writes nothing: a press
you change your mind about leaves no element and no step to undo. While the field is up it owns the
keyboard — only `Esc` is the shell's — so `Space`, `B`, `H`, `V` and `Delete` are characters, not commands
(`DesktopTextAuthoringTest`, `DesktopTextSceneTest`).

**A press on words already on the page re-opens them**, which is what makes text written on the tablet, or
in desktop Xournal++, editable in the window at all: `textBoxHit` picks the **top-most** box under the
point with the same padded bounds the tablet's `ElementEdits.pickText` uses, and the field comes up with
that box's own words, its own font description (family, bold, italic), its own size and colour — and the
caret **at the point pressed**, measured with the field's own layout (`TextBoxHost` reads it from the
draft's press point, `caretAnchorPx`), so correcting a word in the middle of a line is one click and not
a run of arrow keys. The retype is **one** edit that replaces the element where it sits — same layer, same
index, same id, same unmodelled attributes — so a corrected box keeps its z-order and the `.mobix`
incremental save keeps keying the same element; emptying the box deletes it, and closing it without
typing records nothing. The caret travels with the text (`TextBoxDraft.typing` is a `TextFieldValue`, not a
string), so a word can be fixed in the middle. While the field is up the sheet stops painting the box it
has taken over (`PagePicture`'s `skip`), or the old words would show through the new ones.

**Its face, size, colour and rich formatting are the contextual ribbon's** (`DesktopToolbarText.kt`): when the Text tool or an inline box is active, the 44 dp ribbon band opens above the canvas with **family**, **size** in pt, **Bold / Italic / Underline / Strikethrough**, ink and highlight colours, alignment, lists and line spacing — replacing the legacy text inspector lane. Its group's second member is the tablet's **LaTeX**
tool, and it asks before it writes, as Plot and Table do: a press with Formula (`Shift+T`) reserves the box
and the lane asks for the source (**LaTeX** or **Typst**) with a paper-backed live typeset preview,
compact ink colour swatch trigger (reading the user's saved pen palette with `+` opening the custom
colour picker), per-flavor drafts, single-line delimiter warnings, and a shared five-tab
snippet bar (`mobix-core`'s `MathSnippets.kt`) that wraps the active selection inside its `|` slot;
**Place** (`Ctrl+Enter` or footer button) appends one `MathBlockElement` as one undo step, left
selected — a blank source disables Place rather than drawing nothing (`DesktopLivingSlotsTest`). In
live Edit mode, Desktop updates the block with a short debounce, offers **Fit box** (`fitMathBox`),
and provides an **Expand** button opening a `DialogWidth.Studio` `DesktopDialogFrame` for multi-line
equations. On Android, the **Formula** tool (`EditorTool.TEXIMAGE`) opens `LatexDialog` with the
same shared dual-syntax snippet bar, paper preview above a monospace input, per-flavor drafts, user
pen palette + `+` custom colour picker, and delimiter warning. Both shells
compile through `MathSourceParser` (`TypstMathParser` for Typst, `LatexParser` for LaTeX) into
`LatexLayout`. Outer math delimiters (`$…$`, `$$…$$`, `\(…\)`, `\[…\]`)
are stripped for parsing only (stored source stays verbatim), radicals and tall delimiters draw as
vector curves (`MathPath`) joined to their rules, variables render in bundled **Liberation Serif**
italic with TeX-style operator/relation spacing, and all four targets (Android, Windows, PDF, SVG)
centre formulas identically inside their box. LaTeX covers `\left…\right`, `BigOp` limits, matrix/
`cases`/`aligned` environments, font styles (`\mathbb`, `\mathcal`, `\mathfrak`, `\mathbf`,
`\text` preserving spaces), `\overset`/`\underset`, `\underbrace`/`\overbrace`, `\cancel`,
`\boxed`, and `\not`. Typst covers `cases`/`mat` with `&` and named options (`delim:`), `lr(…)`
with adaptive delimiters (`|`, `||`, `⌊⌋`, `⌈⌉`, `⟨⟩`), dotted symbols, style functions, unary
script signs (`x^-1`), braces, `cancel`, and `boxed`. Full external TeX / native Typst compilers are
not yet integrated.

## Placing a living element (both shells)

**A slot that places, not draws.** Plot, Table and Circuit are *placement* tools in both shells: the
press does not ink, it reserves a box and writes a living element there. The box is
`mobix-core`'s `LivingPlacement`: a drag's two corners are the element's bounds, a click (or a drag
shorter than `LIVING_PLACEMENT_SLOP_PT` on either axis — 4 pt) is the family's `defaultSize`, and
either answer is pushed back inside the sheet, so an element placed while zoomed out is never half off
the page. The defaults are the tablet's own: a plot takes 45 % of the page's width (240–320 pt) and
starts at `sin(x)` over −10…10; a table is a 3 × 3 grid with a header whose columns and rows divide
the box exactly; a component is the armed `ShapeKind` along the box's horizontal axis with
`CircuitElementFactory`'s canonical pins. Identity is the codec's (`ElementId`), never the placement's.

**A placement press first asks what is already there.** With a placement tool in hand — the Table
slot, every circuit part (`LIVING_ELEMENT_TOOLS`) and every figure tool — a press on an object that tool
itself made **selects** it instead of placing another, and the same press goes on to drag it, so a fresh part
or figure is sized from its own handles without picking Select first; only paper holding none of them takes
a new object (`render/PlacementPick.kt`). "Its own" is the model's own vocabulary and not a second list: a
**living** object is matched by family — the double-tap's `LivingEditFamily`, so any part tool picks any part
— and a **figure** stroke by the kind its tool minted into it (`FigurePins.figureAttrs`, so the triangle tool
picks triangles and leaves rectangles alone). A stroke written before the kind was recorded answers by its
geometry, the only thing it can say, and a figure written as **several strokes** — the dimension arrow — is
not claimed at all: half of one is not the object (`ShapeBuilder.isMultiStroke`). Every one of these tools
**stays in hand** across the insertion, which is what makes a row of parts or a row of rectangles one
continuous gesture. **The window asks the same question** (`desktop/sheet/PlacementPick.kt`, answered by
`placementPress` before the slot's own drag): a press with the slot in hand selects the object that slot made
and the same press carries it or takes its grips, and paper that holds none lets go of the selection
(`letGoForSlot`) before the slot draws the next one. Its figures now name their **kind** on commit too
(`shapeStroke` mints `FigurePins.figureAttrs(kind)`), which is what lets the pick tell a triangle from a
rectangle; a stroke written by an older build falls back to its geometry, as on the tablet. A press on the
**selection's own** object hands the press to the selection's own gesture (`pressSelection` on the tablet,
`selectionDrag` here), so a handle pressed with the slot still in hand resizes rather than moves.

A **plot** and a **formula** are picked by the slot that made them in **both** shells, so neither re-places one
on the press that means to pick it. Each shell keeps a Plot and a Formula slot in hand: the window's are
`LivingSlot.PLOT` and `LivingSlot.MATH`, the tablet's are the *Function graph* button (`EditorTool.PLOT`, a
placement mode — `PlaceKind.PLOT`) and the **LaTeX** slot (`PlaceKind.TEX`). The plot slot asks the page on the
way **down**, through the same entry the table and the parts use (`beginPlacementPress` → `pickPlotRef`): a
press on a plot it made **selects** it and the same press carries or sizes it, and paper takes a new one. The
tablet's **LaTeX** slot is a placement mode too, so it asks in `commitPlace` (`pickMathBlock`): a tap on a
formula it made hands that formula to the editor — the double-tap's `LivingEditFamily.MATH` command — instead
of asking for the source a second time and laying the new formula on the first. A new plot's box is the
press's own: a drag is the box, a tap the family's default (`LivingPlacement.bounds`), and the graph dialog's
answer lands in it (`Placement.bounds` → `insertPlotElement`) rather than in a second, invented one.
**Both shells keep the slot in hand across the insertion** (`placeOrAsk`, `placeCircuit`, `commitPlace` and a
figure's own commit): the window used to pick Marquee and no longer does, and the tablet used to hand a fresh
graph to Select and no longer does, so a row of rectangles, tables, parts or graphs is one gesture and the press
on the object just placed is the one that selects and sizes it. `PlacementPickTest` pins the rule on the JVM and
`DesktopPlacementPressTest` drives it through the window's own pointer path, including the slot still in hand
after a figure lands.

On the window the press is taken **before** the ink router and `DesktopTool.inksByPackets()` stays
false for these slots (the pen's packets stand aside, as for a figure) and the drag previews the box in
the selection's own dashed outline.

**The window asks before it inserts**, as the tablet does. Lifting the drag does not write anything: the
right-hand lane becomes the family's question — the graph dialog's own fields for a plot (`f(x)`, the
domain's two numbers, critical points, derivative, summary and the shaded integral with its bounds), the
table's grid and header for a table — and **Place** is the edit: one `addToTopLayerOn` append through
`editPage`, one element, **one undo step**, left selected so the pencil on the bar acts on it. Any other
answer — Cancel, `Esc`, a domain that does not open to the right — leaves the page exactly as it was,
because no element ever existed to leave behind. The questions are the model's fields, so what the card
answers is exactly what the inspector can change afterwards (`docs/mobix-elements.md`).

**The circuit parts are three palettes**, the tablet's own (`CircuitFamily`): passive parts (`K`), active
parts (`Shift + K`) and logic gates (`Alt + K`), each slot wearing its family's first part and opening
that family's rows — `CircuitFactory`'s own list and the tablet's picker layout, every cell drawn by
`CircuitInk`. The part **is** the question, so a component is placed by the press that follows the pick
(no card), with rotation 0 and the factory's canonical pins; its value, rotation and label side are the
inspector's. There is no separate Axes slot on the window: the tablet's Axes tool is the coordinate-axis
*figure* (`ShapeKind.COORDINATE_AXIS`), which the window already ships, and a plot draws its own frame
through `PlotInk`.

## Vertical space (`mobix-core`'s `render/VerticalSpaceOps.kt`)

**Vertical space (`render/VerticalSpaceOps.kt`, `mobix-core`).** The **Vertical space** tool
(`EditorTool.VERTICAL_SPACE` → the surface's `verticalSpaceMode`, classified as
`GestureIntent.VERTICAL_SPACE`) reflows a page — and the `desktop/` window has it too
(`DesktopTool.VERTICAL_SPACE`, `Shift+V`), on this same arithmetic, with snapping off because the window
has no Snap-to-grid setting yet (`docs/desktop-workstation.md`): pointer-down latches the grabbed page and the
page-local Y of the grab line, and the drag publishes the pointer's travel for the sheet to **replay** — on
this window the ink is recorded in two halves and only the block is translated, and on the tablet the page
is re-applied live (`docs/desktop-editing.md`). Which elements that block holds is read once, at grab time
(`VerticalSpaceOps.blockBelow`) — the answer cannot change during the gesture, and re-deriving it per
frame meant a bounding box per element per sample. The window then writes the page once, on the lift
(`shiftBlock` over the gesture-start snapshot, the same recompute-from-the-start discipline as a selection
move); a one-shot edit is `shiftBelow`, the same two steps. An element moves when its `ElementBounds.of(...).top` is at or
below the line — desktop's *"items which lie entirely between the cursor position and the end of the
page"*, so the line never tears an element in half — and that decision is taken **once, at grab time**:
a block that slides past the elements above it does not recruit them on the way. **Nothing stops the
block at the line.** The shift is the pointer's travel in either direction, so pulling up carries the
block above the line it was grabbed at (and, pulled far enough, off the top of the sheet — where it
stays, as on the desktop, recoverable by dragging back down). A drag that can't move anything returns
the same page list, which keeps `finishGesture` from recording an empty undo step. With
**Snap to grid** on, `dragShift` snaps the *amount* inserted to the page's ruling (`Snapping.spacingY`
→ `Snapping.snap`, i.e. a whole number of ruled lines), which is desktop 1.1.2's *"Added snapping for
vertical space"*; a plain sheet (spacing 0) leaves the drag continuous. **Every layer of the page
moves together — a deliberate difference from the desktop**, which reflows only the current layer: a
note written on one layer must not be left behind by space opened on another. The whole drag is one
undo step, and because it only rewrites coordinates the result round-trips through save unchanged.
