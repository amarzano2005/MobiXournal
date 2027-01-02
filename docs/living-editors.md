# Living editors and unified colour slots

> Read when you add, change, or review a living-element inspector, colour slot, or SelectionBar style rule across Android and Desktop.
> For the task: [STEM tools](guide-stem-tools.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## Unified colour slot contract

Every colour trigger across toolbars, text formatting popovers, SelectionBar recolour, and living
inspectors reads the user's active palette rather than hardcoded preset arrays. Shared rules live in
`mobix-core/src/main/java/com/mobixournal/design/ColorPickerContract.kt`:

- **`ColorPaletteSource`** (`PEN` or `HIGHLIGHTER`) selects which persisted user palette backs a slot.
- **`ColorSlotSpec`** defines per-role capabilities (`PEN_INK`, `HIGHLIGHTER_INK`, `STROKE_WITH_STYLE`,
  `SHAPE_FILL`, `TABLE_CELL_FILL`, `TEXT_HIGHLIGHT`): optional `None`, opacity slider, line-style row,
  and default alpha byte.
- **`ColorPickerRules`** centralises `nextSeriesColor`, `extractPageColors`, `colorDisplayLabel`, and
  `withAlphaByte`.

Both shells mount one root-level Level-2 colour studio:

- **Android (`ColorPickerHost.kt`, `MobixColorSlot.kt`, `ColorPicker.kt`):** `ProvideColorPickerHost`
  exposes `LocalColorPickerHost` and `LocalPageColors`; `InspectorColorSlot` (`Well`, `CompactChip`,
  `EquationDot`) and `MobixColorPopoverContent` render `Your palette`, eyedropper, `+` custom studio,
  dynamic `On this page` row, optional opacity bar, and long-press swatch edit/remove.
- **Desktop (`DesktopColorPickerHost.kt`, `InspectorColours.kt`, `ColourPickerPanel.kt`):**
  `DesktopShellView.kt` provides `LocalDesktopColorPicker`; `InspectorColorWell`,
  `InspectorEquationDot`, and `InspectorPalettePopover` render the same contract with right-click
  swatch edit/remove and optional `LineStyle` switcher.

## Inspector shell anatomy

The two shells deliberately match each platform's ergonomics while sharing the same session rules:

- **Android (`LivingInspectorAnchor.kt`, `LivingInspectorChrome.kt`):** header-only panels with zero
  bottom footer in both modes:
  - Edit: drag grip, icon/title/meta, `Revert` (enabled only while dirty), optional `Expand` (Plot
    opens `AdvancedFunctionGraphDialog`), and primary `Done`.
  - Create: `Cancel` and primary `Place`.
- **Desktop (`InspectorPanel.kt`, `InspectorControls.kt`):** `276 dp` right-hand lane (`INSPECTOR_WIDTH`)
  with a borderless `28 dp` `LaneHeader` and a fixed `38 dp` `LaneFooter` in **both** modes:
  - Edit: `Revert` (enabled only while dirty) and primary `Done`.
  - Create: `Cancel` and primary `Place`.
- **Unified Android input deck (`LivingInspectorKeyboard.kt`, `MathDeckBar.kt`, `MathSourceCaret.kt`):**
  `LivingInspectorKeyboardBar` provides `123` (`NUMERIC`), `f(x)` (`FORMULA`), and `Ω` (`UNITS`) modes
  for Shape, Plot, and Circuit inspectors, while `MathDeckBar` adds a docked formula deck with a
  horizontal autocomplete strip, `[Math Deck | ABC]` toggle, flavor-aware keys, and `⇥ Next` Tab-stop
  jumping. `MathHighlightedSourceField` renders a live blinking vertical caret, selection highlight,
  and tap-to-place cursor in Math Deck mode, auto-focuses `BasicTextField` when switching to `ABC`,
  and keeps an inline `[Math Deck | ABC]` switcher to return to the deck.

## SelectionBar mutual exclusion and Option 1

To avoid offering duplicate colour/width controls in two places at once:

- **Rule A (mutual exclusion):** the floating selection bar (`SelectionBar.kt`,
  `SelectionActionAnchor.kt`) hides while a living element's inspector or pending placement is open.
- **Option 1 (unambiguous single living selection):** `SelectionStyleSummary.kt` sets
  `isSingleLivingElement`, disabling `Recolour`, `Width`, and `LineStyle` on the floating selection
  bar when a single living element is selected. Object actions (`Edit`, aspect lock, cut, copy,
  duplicate, delete, and spline quick-knot controls) remain; strokes, text, and multi-selections
  (2+) retain quick style menus.
- **Whole-box text recolour:** `SelectionOps.kt` clears per-run `runs[].color` overrides when a
  `TextElement` is recoloured as a whole so the chosen ink applies consistently.

## Single-session undo coalescing

`LivingEditSession<T>` (`mobix-core/src/main/java/com/mobixournal/render/LivingEditSession.kt`) tracks
`baseline`, `current`, `hasRecordedUndo`, and `dirty`:

- Only the first distinct edit inside an open inspector session requests an undo snapshot; later edits
  — including edits made after `Revert` — coalesce into that single snapshot.
- `syncExternal` absorbs on-canvas drag or resize updates without altering `baseline`.
- `Revert` restores `baseline` immediately without pushing an extra undo entry.
- Android binds this through `rememberLivingEditSession` (`LivingInspectorChrome.kt`) and `recordUndo`
  flags on `DrawingSurfaceSelection.kt` / `DrawingSurfaceSpline.kt`; Desktop binds it through
  `DesktopShellState.livingSession` (`DesktopShell.kt`) and `replaceLiving` (`LivingTarget.kt`).

## Six-family parity matrix

All six `Element.isLivingEntity` subtypes are registered in `LivingElementRegistry`
(`LivingElementSpec.kt`) and have editors on both shells:

| Family | Model | Android editor | Desktop inspector |
|---|---|---|---|
| `TABLE` | `TableElement` | `TableCellEditorDialog.kt` (`TableEditorHost`) | `InspectorPanel.kt` (`LazyTableBody`, `Distribute`, `Align`/`Bold`) |
| `PLOT` | `PlotElement` | `PlotInspectorAnchor.kt` + `AdvancedFunctionGraphDialog.kt` | `PlotInspector.kt` (`Cartesian`/`Polar`, `Axes` colour, `Samples`) |
| `SHAPE` | `ParametricShapeElement` | `ShapeEditorDialog.kt` (`ShapeEditorHost`) | `ShapeInspector.kt` (Stroke, Fill+Opacity, persisted `aspectLocked`) |
| `CIRCUIT` | `CircuitElement` | `CircuitEditorDialog.kt` (`UNITS` deck, Stroke controls) | `InspectorPanel.kt` (`CircuitBody`) |
| `MATH` | `MathBlockElement` / `<teximage>` | `MathInspectorAnchor.kt` + `MathDeckBar.kt` + pinned Tier 3 `LatexPalette.kt` (`LatexDialog`) | `desktop.math` (`MathInspector.kt`, `MathSourceEditor.kt`, `MathStudioDialog.kt`, `MathGhostOverlay.kt`) |
| `SPLINE` | `SplineElement` | `SplineInspectorAnchor.kt` (Stroke+`LineStyle`, knots, closed) | `InspectorPanel.kt` (`SplineBody`, Stroke+`LineStyle`, knots, closed) |

## Guards protecting living editors

- `PaletteContractGuardTest` — forbids ad-hoc palette arrays and unapproved `PenPalette.COLORS` reads
  outside the allowlist (note `LatexPalette.kt` is guarded directly).
- `LivingEditorParityGuardTest` — verifies `LivingElementRegistry` covers every `LivingElementFamily`
  and `isLivingEntity`, all six anchored Android inspectors use `LivingInspectorHeader` and
  `rememberLivingEditSession`, both shells wire all six families, and the control sizing / stay-open
  popover contract holds across the math editors and colour popovers.
- `LivingUndoSessionTest` — pins `LivingEditSession` coalescing, `Revert`, and `syncExternal`.
- `ColorPickerContractTest` — pins `ColorPickerRules` helpers and slot specs.
- `DesktopSelectionBarTest` & `DesktopInspectorLaneTest` — verify Rule A, Option 1, and Desktop
  single-undo coalescing plus `Revert`.

## Control sizing and proportions contract

Every inspector, dialog, and popover across both shells follows these layout proportions so controls
are neither stretched full-width nor squashed into tiny squares:

- **Balanced pairs vs content-sized actions:** put two peer inputs side-by-side in equal halves
  (`InspectorPair` on Desktop; `Modifier.weight(1f)` columns on Android). Keep single action buttons
  (such as `Fit to formula`, `Auto`, or `Done`) **content-sized** — never `fillMaxWidth()`.
- **Bounded modal width & left-aligned row labels:** dialogs that reuse compact inspector bodies
  (such as Android's `LatexDialog`) must cap their width on tablets (`usePlatformDefaultWidth = false`
  plus `Modifier.widthIn(max = ...).fillMaxWidth()` — always `widthIn` **before** `fillMaxWidth`,
  never `fillMaxWidth(...).widthIn(...)`, which ignores the max cap in Compose). Side-by-side labelled
  controls (such as `Align` and `Size`) keep **both** labels left-aligned on the same top baseline
  with equal outer control heights (`34 dp` Android, `26 dp` Desktop) and a compact fixed gap.
- **Shared segmented tracks:** mode switchers (`LaTeX` / `Typst`) and compact symbol/icon tab strips
  (such as snippet categories) sit inside one shared rounded track container so inactive items read
  as part of the strip rather than floating loose.
- **Source placeholders & primary dialog footer:** editable `BasicTextField` inputs always provide
  a muted `decorationBox` placeholder when empty. Modal confirm actions (`Place`, `Save`) use a
  primary filled button paired with a quiet `Cancel` text button.
- **Header icon actions:** secondary transforms and clipboard actions (`⇄` Convert, Copy with brief
  checkmark feedback) sit inline on the mode-switcher header row as compact square icon buttons
  (`22 dp` Desktop, `32 dp` Android) instead of claiming a separate full-width button row.
- **Labeled matching colour wells:** whenever two or more colour slots share a section (such as
  `Ink` and `Box fill`), pair matching `Well` triggers under explicit field labels. Never mix
  `CompactChip` with `Well` or pass `0x00000000` for an unset nullable colour — always pass `null` so
  `None` renders its red-slash indicator.
- **Tooltip weight placement (Desktop):** any `Modifier.weight(...)` applied to a cell wrapped in
  `DesktopTooltipBox` must be passed to `DesktopTooltipBox(..., modifier = modifier)` itself, never
  only to the inner child inside its lambda.
- **Typographic alignment icons:** alignment pickers use standard catalogue glyphs (`ALIGN_LEFT`,
  `ALIGN_H_CENTRE`, `ALIGN_RIGHT` on Desktop; `FormatAlignLeft`, `FormatAlignCenter`,
  `FormatAlignRight` on Android), never single-letter `"L"` / `"C"` / `"R"` text buttons.
- **Mode-appropriate box actions:** omit box-refit actions in Create mode (Create auto-fits on
  placement). In Edit mode, place `Fit to formula` opposite live dimensions on a dedicated `Box` row.
- **Stay-open colour popovers:** when `spec.allowOpacity` or a `LineStyle` switcher is active,
  picking a swatch keeps the popover open with an inline opacity slider (`18 dp` Desktop / `24 dp`
  Android touch target, driven by a single `awaitEachGesture` tracker and always rendered dimmed when
  `None` to avoid height jumps) and an explicit `Done` button; picking `None` or a single-purpose
  swatch dismisses immediately.
