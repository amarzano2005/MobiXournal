# The Settings shell: its two shapes, its search, and the prefs behind them

> Read when you add, move or remove a section of the tablet's Settings, or change how it is searched.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md), [The words this guide uses](guide-glossary.md).

How the phone's Settings screen is laid out and searched — the areas, the sidebar, and the settings
objects the sections read and write. What the window's own Settings surface looks like is
[desktop-settings.md](desktop-settings.md)'s, and the chrome the screen is reached from is
[chrome.md](chrome.md)'s.

## Settings: two shapes, seven dynamic destinations

Choosing Settings from the ☰ menu swaps in `SettingsScreen`, which consolidates the 14 `SettingsSection`
search topics into **seven dynamic `SettingsDestination`s** (`SettingsDestinations.kt`) grouped under
three `SettingsGroupCategory` headings (**Drafting** includes *Input*, *Canvas*, and
*Palette & Ring*. **Interface** includes *Appearance & Toolbars*, *Focus mode*, and *Shortcuts*. **System** includes *Files* and *About*). `SettingsChrome` paints
the screen container with `MaterialTheme.colorScheme.surface` (`#161618` slate charcoal in dark mode, `White`
in light mode — always theme tokens, never `DeskDark` OLED black or absolute literals). Open `SettingsGroup` lists sit
directly on the backdrop with full-width rows, uppercase muted headers, and inset hairlines (no floating
card boxes or capsule pills), while tappable door cards and rich visual studios (`SettingsAccentBlock` for
the live pressure curve + tapered stroke preview, `RailSideDiagram`, and `.mobix` / `.xopp` format cards)
use a subtle `12.dp` tonal `MaterialTheme.colorScheme.surfaceContainerLow` panel with a `1.dp` hairline border.
Binary and ternary selectors (`SettingsSegmentedControl`) use underline tabs. Each tab's underline
spans its own touch feedback (clipped to an `8.dp` rounded top above the indicator), including when
a long label makes the tab wider. Action buttons use `SettingsActionShape` (`8.dp`).

Each destination adapts its controls to the active subsection: `PenInputSection` orders its groups as
**Pressure** (collapsible live `PressureCurvePreview` + sliders when `pressureEnabled` is active),
**Ink** (4-column/2-column schematic `Stroke precision` tiles with curve sampling previews and animated inline detail/size bars on the selected tile for `Economy`,
`Balanced`, `High`, and `Maximum`), **Hover** (stylus hover preview), **Pen side button** (2-column held and double-click tiles with
an independent `Partial` / `Whole stroke` eraser mode when held is `Erase`), and **Touch & gestures**
(segmented `Pan only` / `Draw` control and 3-column finger-count tiles), and **Diagnostics** (the **Pen diagnostics** switch that floats the raw stylus log over the canvas); `CanvasToolsSection` groups
settings into **Page** (`PaperSection` with `A4`, `A5`, `Letter`, `Legal`, and `Custom` tabs — locking standard
dimension fields while `Custom` unlocks editing — plus compact `Width`, `Height`, and `Step (mm)` inputs),
**Snapping & recognition** (`Snap to grid` / `Snap rotation`, plus an inline row pairing `Snap when` underline tabs with the `Recognition sensitivity` slider), **Figures** (a `Default proportion lock` underline-tab selector with a live `Locked` / `Unlocked` vertex-editing schematic plus side-by-side
compact `Triangle` and `Trapezoid` variant rows. A scalene
figure reads its angles as one chip per angle — `A 40°`, `Left 24°` — beside a compact `Customize` action,
never as a wrapped sentence), **Table**
(live `TablePreviewDiagram`, compact `Rows`/`Cols` steppers, and `Header row` toggle), and **Navigation &
momentum** (`Panning sensitivity`, `Momentum`, and 4 visual deceleration curves);
`PaletteRingSection` combines the interactive **Ring** wheel (`RingSection.kt`) with palette swatches;
`WorkspaceSection` renders a 3-card visual theme picker, segmented rail-side toggle, and collapsible
toolbar-button accordion; `FilesDataSection` places icon-prefixed **Audio** and **New documents** switches
beneath visual .mobix / .xopp cards and finishes with **Backup & reset**. **Export**, **Import** and
**Reset all settings…** use equal-sized tiles that stack when the detail pane is narrow.

Android's first launch, **New documents**, and **Save As** use the same format descriptions and marks.
The native choice wears MobiXournal's mark and the compatible choice wears the credited Xournal++ mark.
The discreet info button at the upper right of the native tile opens **About .mobix** from first launch
and **New documents**. Both format tiles use `Theme`-style compact cards (`188.dp` max width, no
checkmark badge) with uniform un-stretched marks. The info dialog fits its benefit list, uses accent
headings and scrolls the list when needed. Both screens present **Embed PDF backgrounds** directly
beneath the format tiles as an indented sub-option with a vertical guide line (with no divider rule
between the tiles and the sub-option). Save As offers its background option when the notebook contains
an imported PDF.

On screens at least `SETTINGS_TWO_PANE_MIN_WIDTH` (600dp) wide (`TwoPaneSettings`), `SettingsSidebar`
(`SettingsSidebar.kt`) stays visible on the left with `SettingsSearchField` and the seven destinations
without trailing preview clutter, while `TwoPaneDetailPane` left-aligns its content within an `840.dp` max
readable width so cards, schematic grids, and buttons stay anchored to the sidebar without stretching across wide tablet displays. Action
buttons use `SettingsActionBar` with a common left edge and `SettingsActionShape`.
Narrower screens (`StackedSettings`) show a flat 1-tap grouped index (`GroupedSettingsIndex`) with live
trailing state (`destinationLiveValue`) and route `SearchResultRows` hits directly to their hosting
`SettingsDestination` (`toDestination`). System back mirrors the title-bar arrow (destination → search → exit on phones; clear search → exit on tablets).

## Schematic blocks on tablet

Sections that benefit from visual scanning use the shared primitives in `SettingsSchematic.kt` instead of
long vertical stacks of plain text rows:
- `SettingsAdaptiveGrid`: arranges tiles in 2–4 columns when the detail pane reaches tablet width
  (capping each tile at `maxTileWidth`, `260.dp` by default, so cards never stretch excessively) and
  collapses automatically to 1 column on narrow screens.
- `SettingsSchematicTile`: tonal `surfaceContainerLow` card (`12.dp` corner, `1.dp` hairline or `1.5.dp`
  accent border when selected) with shape-clipped click feedback.
- `SettingsCompactSelect`: compact dropdown trigger inside a tile backed by `ToolbarMenu` and the opaque
  settings-panel fill.

Applied to **Page** (`EditorSection.kt`, `PageSettingsWidgets.kt`, `PageRulingPattern.kt`: open `PageSheetStudio` with a floating live sheet preview, corner orientation rotate, clickable unit badge, floating tint dots, format pills with an inline `Reset` action on the right and an italic dashed `Custom…` underline drawer, borderless pattern thumbnails with a stepped spacing slider, and quick resize pills), **Pen side button** (stylus diagram + 2-column *While held* / *Double-click*), **Touch &
gestures** (3-column *Double-tap* / *2-finger* / *3-finger*), **Drawing aids**, **Figures** (side-by-side
triangle/trapezoid variants), **Momentum curve** (deceleration curves), **Shortcuts** (`Tool toggles`,
`View & Ring`, tool families, and pen palette grids), and **Backup & reset** (three backup and reset actions).

In **Input**, the **Pen side button** diagram highlights the control on the barrel near the tip.
The **Touch & gestures** tiles show one finger making two separate contacts in **Double-tap**, and
simultaneous touches in **2-finger tap** and **3-finger tap**. The diagrams take their colours from
the active theme and play when visible. The double-tap tile labels its three canvas zones in one
segmented strip below the illustration, aligned with the tile content.

The **Page** pattern picker uses one selectable tile per pattern. Its selected outline and press feedback
follow the same rounded outer edge around the preview and its label.

Settings reset controls follow the [shared placement and confirmation rule](interface-contract.md#settings-reset-actions).
The pressure reset restores the active preset's floor and multiplier, and the navigation reset
restores panning and momentum. The toolbar reset sits below both button lists within the expanded customizer. Hold the drag handle and move the row through tools or dividers. The visibility switch has its own touch target. The settings page scrolls near its edges while you drag. Releasing saves the order. Cancelling keeps the previous order. On narrow screens each compact
Secondary Toolbar group takes the position of its earliest visible member, and its menu follows the
saved order of the tools it contains. Pages and Layers stay pinned in the Main Toolbar.

## Rows light the card's width

A row's press, selection or drag highlight is **the card's width** — the same rule the window's rows keep
(`desktop-settings.md`). A card pads its content by `SettingsRowInset` (16 dp) and a Compose ripple can
only paint inside its own node, so a row laid out in that padded content lit a smaller copy of the card's
shape: a box inside a box. `SettingsCard` (`SettingsLayout.kt`) pads by that inset *and* publishes it as
`LocalSettingsCardInset`; a row (`SwitchRow`, `<T> OptionGroup`, `SectionRow`, `RailItemRow`, `LinkRow`)
opens with `fullBleedRow(reach)`, which lays it out into the padding while keeping its content inset, and
carries no `clip` of its own. The card's rounded clip supplies the outer corners. Disclosure rows read
the inset inside their settings group so their press feedback reaches both edges. The card pads **horizontally
only**: a vertical inset left the first and last rows' highlight a rectangle that stopped short of the
card's rounded ends, so every row now reaches the top and bottom edges and the clip supplies the corners.
The air **between two cells** is the rows' own (`SettingsCellAir`): a divider carries no margin, because a
ripple paints inside its own node, and a divider that kept its spacing left an unlit strip between the
light and the hairline. Outside a card the local is zero, so the same rows inside dialogs (the shape
editor's switches) do not move. `SettingsRowFullBleedTest` pins the arithmetic and the wiring, so a row
added later cannot go back to a half-lit box.

## A choice is a select

A **choice** — one answer out of a short list — is drawn as a **select** (`<T> OptionGroup`): the answer in
hand at the row's end in the accent, a chevron after it, and the rest of the list in a `ToolbarMenu` under
the row with the answer in hand checked. The whole row is the hit area, subtitle included, as a switch
row's is. It used to be one radio row per answer, and that column was the wrong instrument on a card: the
answers nobody is using took a dot and a line each, the reader scanned four of them to find the one already
set, and the answer in hand had no line of its own to be read on. One line per choice is also the grammar
the window's Settings keeps (`desktop-settings.md`), so a subject both shells carry is asked the same way on
both. The list opens **under the chevron** at the end of its row (`OptionTriggerRow`) — directly under the
answer and its chevron, the thing it belongs to, as the window's select opens — and kept inside the window: it sits above the
row only when the row is too near the bottom for the list to fit under it, and its height is capped so a long
list scrolls rather than running off the screen — never a panel parked somewhere else (`SettingsSelectPositionTest`).
The list is **as wide as its longest answer** — never wider than the row — and wears the settings panel's fill
made opaque: over a card the floating glass let the rows behind it read through, which is a stain rather than a
menu, and a list stretched to the card's width was a sheet across four words. `SettingsChoiceTest` holds
the component to it — the row opens a menu, the list takes the row's width, and no radio row is left in the
file.

## Settings search

**Search** runs over the sections from both shapes (`SettingsSearch.kt`, pure): a query matches a
section's title, its summary, or its `keywords` aliases — the everyday words for the controls a user
might type instead of the app's label ("momentum", "theme", "cache", "left-handed"). The aliases
are what makes search *find* rather than filter titles, so `SettingsSearchTest` pins a handful of those
queries to their sections and requires every section to carry aliases and answer to its own title. A
result names the area it lives in (`areaOf`), so a hit found by an alias still says where the setting
belongs; opening one goes straight to the section. `SettingsAreaTest` pins the structure the whole
screen rests on: the areas cover every section exactly once (an unlisted section would be unreachable)
and no area owns a single child (a one-child area is a tap that explains nothing). Section bodies live in `*Section.kt` files (`PenInputSection.kt`, `EditorSection.kt`, `FocusModeSection.kt`, …, `ShortcutsSection.kt`):

- **Focus mode (`FocusModeSection.kt`):** live floating-bar preview with hold-and-drag slot reordering, inline `+` / remove badge, and categorized chip catalog (`3–10 slots`).
- **Ring (`RingSection.kt`):** interactive pen-tip ring preview stored under `ring.slots` (`RadialHud.encodeSlots`; absent = factory defaults).
- **Shortcuts (`ShortcutsSection.kt`, `ShortcutCatalog.kt`):** searchable view with `SettingsSearchField`, `ShortcutFilterTab` pills, duplicate-key banner (`duplicateShortcutKeys`), toggles (`penEraserToggleKey`, `handToggleKey`, `selectToggleKey`, `fullPageToggleKey`, `ringShortcutKey`), `ShortcutToolFamily` cards (including collapsible `Circuits & logic` and `boundRetiredTools`), `colourShortcutRows`, `ShortcutKeyRow`/`ShortcutKeyCap` + `KeyDetectionDialog`, and two-step reset (`resetShortcutsToDefaults`). Persistence uses `encodeToolShortcuts`/`decodeToolShortcuts` and `encodeColorShortcuts`/`decodeColorShortcuts` (migrating `black_pen_key` once); `EditorKeyShortcuts.routeShortcutKey` resolves toggles → colour → tool.
- **Key capture:** The Android shortcut row opens a compact floating dialog. It names the shortcut,
  prompts for a key or ExpressKey, and closes on assignment, Cancel, Back, or Escape.
- **Colors:** factory pen palette (`PEN_COLORS`, see `PaletteColorsTest`) and `PEN_WIDTH_LABELS`
now read `mobix-core`'s `design/PenPalette.kt`, the one home of the values and rules (`ToolbarColorPopup.kt` / `ToolbarSizePopup.kt` keep only the UI); the **live** palette is `AppSettings.penColors`, seeded with `PEN_COLORS` and edited under **Settings → Drawing → Colors**
(`ColorsSection.kt`: add / redefine / delete, capped at `MAX_PEN_COLORS`, opaque and
de-duplicated by `sanitized()`, round-tripped by `encodePenColors` / `decodePenColors` which falls
back to the factory list rather than blanking the pickers). The user's own colours are part of the
palette, not guests of it: neither `sanitized()` nor `decodePenColors` prunes a colour for being
absent from `PREDEFINED_COLOR_NAMES` (that map is display names only), so a swatch added here comes
back on the next launch and travels in — and returns from — the JSON backup. Deleting a colour drops its
`colorShortcutKeys` entry with it, and the last swatch can't be deleted. The user-configurable pen widths and the editable custom colour are
persisted in `AppSettings`/`SettingsStore`, and the arbitrary-colour HSV/hex picker is in
`ColorPicker.kt`. Every place a colour is chosen — the pen's rail button, the text-box dialog, the
selection recolour menu — renders the **one** `ColorPaletteRows` component (`ColorPalette.kt`):
the user's swatches, the editable custom slot (long-press → `CustomColorEditor`),
reading and writing one `ColorPaletteState` over `AppSettings` (its `colors` is `penColors`, so an
edit under Settings shows up everywhere at once). The swatches wrap (`FlowRow`) so the
custom slot survives a narrow dialog, and the HSV editor is hoisted *outside* the menu that opened it
so dismissing that menu doesn't take the dialog with it. `AppSettings` also remembers the pen you
left off with — `lastColor`/`lastWidth`, re-pushed onto a freshly created surface by `EditorScreen`;
`withColorUsed(color)` is now just that write, since the recently-used list was removed along with
its pref key. The **Select** tool adds a rail entry and a floating action bar; its
mechanics are in [`selection.md`](selection.md#selecting-objects-render).

**The theme is a select in its own card (`AppearanceSection`).** Opening *Appearance* from the grouped index or tablet sidebar displays its `OptionGroup` inside `SettingsGroup("Theme")` (*System*, *Light*, *Dark*) while binding `SettingsSection.APPEARANCE.title` and `SettingsSection.APPEARANCE.summary` so the two shells stay paired (`SettingsCopyParityTest`).

**A change takes effect immediately** without prompting for a restart: picking a mode repaints the live window and updates the app's `-night` qualifier (`MobiXournalApp.applyNightMode`), using `mobix-core`'s shared `ThemeMode` enum.

**A backup carries the audio choices too.** `AppSettingsBackup` writes `audioFolderUri` and `saveStandaloneAudio` beside the rest, so another device keeps where recordings are copied (`audio.md`).

**About is an area of its own, and one page.** `SettingsSection.ABOUT` (`inline = true` in `SettingsArea.ABOUT`, `SettingsAreaTest`) renders a **hero card** (version, build, device, **Check for updates**, and `ChromeGlyph.GITHUB` repo button), **door cards** (*Report a problem* / *Suggest an idea* via `ProjectLinks` templates in `.github/ISSUE_TEMPLATE`, plus **Copy app details**), and **Credits & License** last (matching `desktop-settings.md`).

## The rail's two fixed slots

**Pages** and **Layers** are not in the Toolbar section's list at all: they are the rail's navigation, so
they always stand at its foot under a hairline rule and the list offers neither a drag handle nor a
switch for them (`PINNED_RAIL_IDS`, `railSections`). A position that could be hidden or shuffled into
the pens lost the two doors a reader reaches for most, and the line is what tells the tools above from
the panels below — the section says so in one note instead of listing two dead rows. `RailItemsTest`
pins the cut, and the rail's adaptive pitch is told the rule's height, so the last slot still ends on
the rail's bottom edge.

## The vertical rhythm

Four numbers carry the screen's spacing, and their order is the rule:

- a **cell** pads above and below its text by `SettingsCellPad` plus `SettingsCellAir` — the air exists
  because a row's press has to reach the divider, and it is invisible until you count it twice;
- two **cards** stand `SettingsGroupGap` apart, which must stay *larger* than two cells together, or the
  groups run into each other while their own rows drift apart (the rhythm guard fails the build if it does);
- a **group header** sits `SettingsHeaderGap` above its card: it names the card, so it belongs to it;
- a block that is not a row — a slider's header, a note — takes `settingsBlockInset()` instead of its own
  guess, so its text lands on the rows' column.

- a **card** keeps `SettingsCellAir` off its own rounded edges, and a full-width **pill** keeps
  `SettingsActionPillAir` on each side — a border drawn on the text column reads as clipped by the card.
The side menu has its own step: pills are `SettingsSidebarRowHeight` tall, `SettingsSidebarRowGap` apart,
with `SettingsSidebarGapAfterField` between the search field and the first of them — a field is not a pill,
and the list must not read as a continuation of it.

