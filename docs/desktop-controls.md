# The window's action controls and row shapes

> Read when you add or change a control, a row, a dialog, or a group in the desktop window.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## Classic GTK3 primitive kit

All desktop controls, inputs, popovers, dialogs, and group boxes share the unified **4 dp corner radius** (`DesktopTheme.controlShape`, `DesktopTheme.surfaceShape`, `PropertyControlShape`), raised bevel edges (`DesktopTheme.control`, `bevelHighlight`, `border`), and recessed input grooves (`DesktopTheme.panelField`). No literal corner radii (`8 dp`, `10 dp`, `16 dp`), raw `Color(0x…)` literals, raw `*.sp` literals, or Unicode chevron characters (`▾`, `▴`, `▼`, `▲`) are permitted outside `DesktopTheme.kt` (`DesktopThemeTest`, `DesktopShapeContractTest`, `DesktopSettingsStyleTest`).

| Primitive | File | Behaviour |
|---|---|---|
| `DesktopGroupBox` | `tools/DesktopGroupBox.kt` | Titled inset container (`4 dp` corner, `borderSubtle` outline, trailing gap so borders never touch the title label); never folds. |
| `DesktopComboBox` | `tools/DesktopComboBox.kt` | Raised select trigger with vector `DesktopChromeGlyph` chevron; `linked = true` joins adjacent segments cleanly inside `GtkLinkedGroup`. |
| `DesktopSpinBox` | `tools/DesktopSpinBox.kt` | Recessed numeric field with up/down steppers, suffix spacing, clamping, and mount-guarded focus commit (ignoring initial unfocused focus events). |
| `DesktopSlider` | `tools/DesktopSlider.kt` | Classic GTK3 horizontal track slider with recessed groove, accent fill, and compact bevel thumb (no mobile halo wash). |
| `DesktopTooltip` | `tools/DesktopTooltip.kt` | Immediate hover pill naming commands and accelerators without stealing keyboard focus. |
| `DesktopScrollbars` | `tools/DesktopScrollbars.kt` | Slim themed vertical/horizontal scrollbars shared by Settings, sidebars, and inspector lists. |
| `GtkLinkedGroup` | `shell/DesktopStatusControls.kt` | Joined `22 dp` horizontal segment container used in the `26 dp` status bar for page, layer, fit, and zoom controls. |

## Buttons, checkboxes, and radio controls

- **Six button variants (`tools/DesktopButtons.kt`):** `DesktopButtonVariant` defines `Primary`, `Secondary`, `Ghost`, `Destructive`, `DestructiveOutline`, and `DestructiveFilled`. Controls rest on the raised GTK3 bevel (`DesktopTheme.control`, top `bevelHighlight`, outer `border`); `Destructive` and `DestructiveOutline` keep the neutral bevel at rest and tint red on hover/press so dialog footers stay calm. `DesktopButton` accepts an optional `trailing` slot (for accelerators or chevrons).
- **Flat square checkboxes and radio rows:** no mobile pill switches or full-row highlight washes on check.
  - **Deferred-commit forms & modals (`DesktopDialogFrame`):** `DesktopCheckboxRow` (square `4 dp` checkbox) and `DesktopRadioRow`.
  - **Immediate-effect preferences & inspectors:** `SettingsCheckRow` and flat `PropertyControls` square checkboxes (`PropertyCheckmark`).
- **One group heading, and no group folds.** Neutral headings live in `tools/GroupHeading.kt` (`13 sp` Medium, `DesktopTheme.heading`) with optional summary and trailing action slot across Settings, sidebars, dialogs, and inspectors (`DesktopTextFeedbackContractTest`).

## Contextual pickers and dialogs

- **`ShapesToolbarPicker` (`tools/DesktopToolbarPickers.kt`):** flat 3-column shape grid with contextual disclosure — Triangle, Trapezoid, and Polygon options appear only when their corresponding family is active.
- **`CloseDialog` (`tools/CloseDialog.kt`):** GNOME HIG confirmation hierarchy with `DesktopChromeGlyph.WARNING`, calm copy naming the unsaved notebook, and `Discard` / `Cancel` / `Save` actions.
- **`ScaleneDialogs` (`tools/ScaleneDialogs.kt`):** live baseline geometry preview with clamped bottom arcs and auto-computed third angle (`γ`) for triangles, plus preset chips and `DesktopSlider` + `DesktopSpinBox` angle controls.
- **Consistent dialog action model:** every `DesktopDialogFrame` with selectable options pairs selection with an explicit footer commit button rather than click-to-execute rows beside a `Cancel`-only footer.

## Inspector layout and spacing scale

- **Calm gridless `276 dp` inspector lane (`tools/InspectorSizing.kt`, `tools/InspectorPanel.kt`, `tools/InspectorControls.kt`, `tools/InspectorWells.kt`):** `INSPECTOR_WIDTH` defaults to `276.dp` (clamped `240..420 dp`), with a borderless `28 dp` `LaneHeader` aligned to `TabStrip`, a borderless `38 dp` `LaneFooter` in both Create (`Cancel`/`Place`) and Edit (`Revert`/`Done`) modes, flat gridless `SectionCard` groups (`GroupHeading`, zero `DesktopGroupBox` cards), and `LocalInspectorPalette` (`tools/InspectorColours.kt`).
- **Spacing scale (`DesktopSpacing`) and type ladder:** strict `4 dp` spacing steps; four clean Inter sizes — panel title (`18 sp` Medium, `16 sp` compact inspector title), section/body (`13 sp`), field/label/tabular numeric (`12 sp`, `tnum`), and eyebrow (`11 sp`).
- **Borderless tonal wells & colour pickers (`tools/InspectorWells.kt`, `tools/InspectorColours.kt`):** `InspectorPair` aligns fields in equal 50/50 columns (`6 dp` gap). `InspectorWell` uses `DesktopTheme.inspectorWell` (`26 dp`, transparent border at rest, subtle hover ring, accent on focus). `InspectorNumericWell` and `InspectorDraftNumericWell` support horizontal drag-scrubbing on their muted prefix (`ew-resize`). `InspectorTextWell` handles single-line and `76 dp` multiline fields; `InspectorSelectWell` opens an A1 `GlassPopup` menu; `InspectorTonalSegment` switches compact options (`LaTeX | Typst`, `0° | 90° | 180° | 270°`); `InspectorTonalButton` provides quiet inline actions. `InspectorColorWell` (`[ chip Name ]`, forwarding optional `LineStyle` and opacity) and `InspectorEquationDot` (adaptive rim so dark inks read on dark wells) open the unified `InspectorPalettePopover` backed by `DesktopColorPickerHost`; see [living-editors.md](living-editors.md).
- **Motion:** docked bands snap without layout animations, native popups open immediately without `GlassPresence`, and in-shell transitions use `GlassMotion.kt` backed by `DesignTokens` (`DesktopMotionContractGuardTest`).
