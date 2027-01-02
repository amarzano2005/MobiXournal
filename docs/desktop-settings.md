# The desktop window's Settings

> Read when a change touches a Settings row, its stored key, or the window's own choices.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md), and [what works on each shell](guide-limitations.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## What it is

`Ctrl+,` (or `File ▸ Settings`) opens the draggable Classic GTK3 **Preferences window** over a scrim with `4 dp` corners and opaque chrome (`DesktopTheme.settingsPanel`). It opens centred at up to `920 × 640 dp` and drags by its title bar (clamped inside the window; offset is not persisted), swallowing pointer/wheel events so nothing behind it inks or scrolls. `UpdateDialog` and figure angle dialogs mount above Preferences. Nested pickers use the same opaque [desktop popup recipe](interface-contract.md#1-material-three-classes-no-fourth).

The window uses a desktop-native taxonomy independent of Android's mobile settings list. The window's own index is therefore **ten sections**, in the three groups below.

- **Input** contains **Stylus & Tablet**, **Wheel & Dial**, and **Palette & Ring**.
- **Workspace** contains **Page & Paper**, **Shapes & Navigation**, **Appearance & Layout**, and **Shortcuts**.
- **System** contains **Files & Backup**, **Audio**, and **About**.

Preferences closes via the title bar's **×** button or `Esc` (clicking **×** never drags the dialog because drag gestures stay on the title and spacer area). Brief action confirmations appear inline in the title bar and auto-clear after 3.5 s.

Groups use flat neutral headings (`GroupHeading`, `13 sp` Medium, never a fold) with a right-aligned **Reset** link (shown only when modified, alongside any trailing switcher) over a crisp `1 dp` bottom divider. Recessed `SettingsStudioWell` containers (`groupSurface` with `borderSubtle` outline and `4 dp` corners) are reserved strictly for interactive visual studios (pressure curve, active area map, radial ring editor, default sheet preview, dial status banner, and about card).

The sidebar (`216 dp`) carries the **search field** (`Ctrl+F` focuses it while Preferences is open). Typing searches across all ten sections and area names at once, dimming non-matching sidebar rows while rendering matching controls inline with **Open section** links. Pressing `Esc` in search clears the query first, then closes Preferences; clearing with `×` restores the active section you started on.

## Grammar and controls

Every page uses one consistent desktop grammar capped at `660 dp`:

- **Toggles** use left-aligned flat square checkboxes (`SettingsCheckRow`); only the checkbox and its label/note are interactive (empty trailing space does not hover or toggle).
- **Short mutually exclusive choices** (2–3 options) use a recessed segmented control (`SettingsSegmentedRow`).
- **Longer or dynamic lists** use a Classic GTK3 combo box (`SettingsChoiceRow` / `SettingsSelect`).
- **Numeric ranges** use a compact slider paired with a recessed `58 dp` tabular readout box (`SettingsFullSliderRow`).
- **Readouts** end in tabular ink values with no control.
- **Commands** use `DesktopButton` (`Secondary` or `DestructiveOutline`).

Every stored answer lives in `DesktopSettings` (`%APPDATA%\MobiXournal\desktop.properties`), is written immediately on change, and is restored on launch.

## Input

### Stylus & Tablet

- **Pressure**: `Pressure sensitivity` (`tablet.pressureEnabled`), a compact preset selector (`+ New`, `Rename`, `Delete` with inline name editor), a live **Pressure curve** studio (`PressureCurve.penFactor` graph plus tapered stroke preview), and `Minimum pressure` / `Pressure multiplier` sliders. Moving a slider updates the active preset live.
- **Hardware & stream**: `Pen stream` (`Automatic` / `Wintab` / `Windows Ink`), `Stroke precision` (`Economy` / `Balanced` / `High` / `Maximum`), and `Active device` status with **Reconnect**.
- **Active area**: `Mapped surface` (`Full` / `Tablet`); when `Tablet` is selected, a live proportional tablet map previews the centered rectangle beside `Width`, `Height`, and `Aspect lock`.

### Wheel & Dial

- Top status well reporting the active dial/wheel channel and registered tool count.
- **Windows radial menu**: six-tile visual strip (`Zoom`, `Pen size`, `Scroll`, `Undo / Redo`, `Tools`, `Pages`) synchronized with `Default mode (on launch)`. Selecting a tool sets the launch default without overriding the active Windows radial tool mid-session.
- **Behavior**: `Default mode (on launch)`, `Button click`, `Zoom anchor` (`Cursor` / `Center`), `Sensitivity`, `Invert rotation`, and `Haptic detents`.

### Palette & Ring

- **Color palettes**: a single group with a `Pen` / `Highlighter` segmented switcher, left-aligned drag grips, inline hex/color editing (`ColourPickerPanel`), `+ Add color`, and per-palette reset.
- **Pen-tip ring**: a two-column studio with the interactive ring canvas on the left and a docked **Slot editor** on the right (`Tools` / `Colors` / `Widths`, item picker, `+ Add slot`, `Remove slot`) — no detached floating popup.
- **Shortcut**: the summon key bound to `ShellCommand.RADIAL_HUD`.

## Workspace

### Page & Paper

A compact two-column **Default new page** studio inside `SettingsStudioWell`: recessed live paper preview, tabular size readout, and `Portrait | Landscape` segmented toggle on the left; `Format` combo box (`124 dp`), `Unit` segmented control (`mm` / `in` / `pt`), intrinsic-width `Size` (`W ⇄ H`) spin boxes, six tinted paper ruling tiles, `Rule spacing` spin box (`92 dp`, dimmed on `plain`), and `18 dp` square (`4 dp` corner) paper tint swatches with an inline custom color picker on the right. Below it, **Page resizing** carries the `Quick-size step` spin box (`96 dp`, `mm`).

### Shapes & Navigation

- **Shape recognition**: `Snap when` (`Off` / `On lift` / `On hold`) and conditional `Recognition sensitivity`.
- **Geometry defaults**: left-aligned `Snap to grid`, `Default proportion lock` (`Locked` / `Unlocked`), `Default triangle`, and `Default trapezoid` with **Customize angles…** opening the unified Scalene dialog when scalene is selected.
- **Zoom & scrolling**: `Zoom on open` (`Automatic`, `Fit page`, `Fit width`, `Free zoom`), `Wheel & dial zoom step`, `Keyboard zoom step`, `Smooth scrolling`, `Scroll distance`, and conditional `Scroll fluidity`.

### Appearance & Layout

- **Theme**: three clickable preview cards (`System`, `Classic Dark`, `Classic Light`).
- **Toolbar & panels**: two schematic cards for `Toolbar layout` (`2-row Classic` / `1-row Compact`), `Pages sidebar` (`Auto` / `Always` / `Never`), and `Inspector panel` (`Auto` / `Never`, controlling `interface.inspectorPolicy`).
- **Customize bars**: unified `SettingsStudioWell` switching between **Main toolbar** (`interface.toolbarItems`, `interface.toolbarHiddenActions`) and **Focus deck** (`window.focusDeckItems`, `window.focusAutoFullScreen`, `window.focusDeckDock`, `window.focusDeckStyle` including `Balanced` / `Minimal` / `Hidden`, `window.focusShowMoreMenu`, `window.focusShowUndoRedo`, `window.focusShowSave`, `window.focusShowHud`). Reorder active slots via drag-and-drop or `←`/`→`, toggle group menus or direct 1-click tools (`Formula`, `Axes`, `Plot`, `Table`, …), add dividers on the Main toolbar, toggle Row-1 action groups, and right-click either live bar for quick layout/dock/customize access.
- **Display & diagnostics**: `Full-screen target rate` (always editable, reporting the current detected refresh rate) and `Show frame time in status bar` with a live paint-time readout when enabled.

### Shortcuts

Category filter bar (`All`, `Tools`, `View`, `Document`, `Edit`, `Modified`), **Reset all keys**, a single-occurrence conflict notice banner when a key is displaced or refused, inline toggle variant choosers for `Toggle eraser` and `Toggle selection`, and per-row **Reset** / **Clear** actions. Click a binding to arm capture; press `Esc` to cancel.

## System

### Files & Backup

- **New documents**: `.mobix` (recommended) vs `.xopp` schematic cards, `Embed PDF backgrounds`, `Save automatically`, and `Default location`.
- **Settings backup & reset**: aligned rows for **Export settings…**, **Import settings…**, and **Reset all settings…** (destructive outline opening a centered confirmation dialog while leaving notebooks intact). Backup export/import uses `DesktopSettingsBackup` wholesale restore.

### Audio

Dedicated top-level section with `Microphone` and `Output` device selectors (falling back cleanly to **System default** if a saved device disappears), a live **Test mic** monitor (`DesktopMicMonitor`) driving the level meter inside Settings without writing a file, recording format/folder readouts, and conditional external export controls when `Save separate audio` is enabled.

### About

Compact `SettingsStudioWell` build card (brand icon, `MobiXournal Desktop`, `Version` → *1.7.2* badge, **Check for updates**, **Copy diagnostics**), **Feedback & source** cards (`Report a problem`, `Suggest an idea`, `Open on GitHub`), and credits/license (`NeXopp`, `Xournal++ (.xopp)`, `GNU GPL v2 or later`).
