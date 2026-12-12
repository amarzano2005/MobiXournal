# The desktop window's Settings

> Read when a change touches a Settings row, its stored key, or the window's own choices.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md), and [what works on each shell](guide-limitations.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## What it is

`Ctrl+,` (or the header menu's Settings row) opens a **floating surface over the page** — under a scrim, an opaque body with a desktop popup border and compact corner — so a setting is changed while looking at the thing it changes, and nothing behind the panel reads as a control while the settings own the pointer. The pointer is the panel's while it is up: a press or a wheel notch on a row never reaches the page behind it, because a sheet that read the click would ink what nothing on screen was marking. It is **draggable by its title bar**: it opens centred, which is over the sheet the reader came to compare against, and dragging it is how the thing being changed is kept in view. The offset is clamped so the panel cannot be lost off an edge, and it is not stored — a window that opened with its panel half off the screen would hide the controls the user needs. The body and nested lists follow the opaque [desktop popup recipe](interface-contract.md#1-material-three-classes-no-fourth).

The index lists the tablet's **eight pages in three groups**, minus **Focus mode**, which the window has no bar for.
The window's own index is therefore **seven sections**, in the three groups below.

- **Drafting** contains **Input**, **Canvas**, and **Palette & Ring**.
- **Interface** contains **Appearance & Toolbars** and **Shortcuts**.
- **System** contains **Files** and **About**.

A page the tablet splits in two is one page here: **Palette & Ring** is its Colors and Ring, **Appearance & Toolbars** is its Appearance and Toolbars, and **Files** is its Documents and Storage plus the window's own **Audio** and **Backup** sections.
Each page below is named as the index names it.

**About** (`AboutSettings.kt`) groups the **build** (version, *Check for updates*, *Copy app details*), **project** links (`ProjectLinks` issue forms + GitHub repo), and credits/licence. Desktop omits mobile-only Editor, Gestures, and Storage pages; each page uses aligned rows (`SettingsRows.kt`) with headings starting on the labels' column (12 dp inset).

The air over a group's name equals the air under it: 18 dp from the group's own rule to the name — the title's line box adds about 4 dp above its capitals — and the same distance to the first row's words, made by the row's own 10 dp inset plus the centring it does inside its height, with no padding under the name (`SettingsMetrics.GROUP_NAME_ABOVE`, `GROUP_NAME_BELOW`), so a heading names the group below it instead of hanging from the line above.
Desktop groups follow the flat workstation grammar ([interface-contract.md](interface-contract.md#air-at-a-rounded-edge)): one accent-marked heading (`tools/GroupHeading.kt`, `14 sp` Medium behind a 3 dp accent bar, never a fold) with one hairline above the group and nothing inside it, with no 12 dp card around them. The outer floating window keeps its panel border and scrim. This desktop-specific composition shares the tablet's palette, glyphs, live index readouts and control states while using the wider pointer/keyboard workspace. The panel adapts up to 980 by 760 dp, with a 248 dp navigation column (showing section glyphs, names and live values) and a separator before the content.

The index row shows the section's glyph, name and concise live readout (`sectionLiveValue`), so current values are readable without opening every page.
The selected section is marked **once**: a 2 dp accent stripe down the row's left edge over a quiet steel
fill, never the stripe and an underline as well, which drew an L around the name.

The header carries a unified **search field** beside the close glyph — the window's own field, on its
`panelField` fill with the strong hairline and the accent border while it is typed in, so it is visible on
the dark desk — and a section stays in the list
when its title, its summary, aliases or commands match, and the filter stays active while browsing
results until cleared with `×` or `Esc`. Queries match all words, including area names; results and fallback pages follow the visible index order. It is deliberately not focused on opening: the list is what
a reader returns for, and a focused bar eats a shortcut's first letter.

The panel remembers its last visited section for the current window. A caller can still explicitly
request a section, such as **Stylus** from the pen menu. Switching sections starts the content at its heading; both navigation and content have themed scrollbars for longer lists.

### Labels and explanations

Rows keep a 48 dp hit area, the name and its note on the left and the control at the right edge hugging its
own words — not a fixed share of the row, which wrapped a note beside a small checkbox. Explanations are
visible beneath their labels, up to two lines; the hover footer remains available for the complete sentence. Each page starts
with its title, and its one-line summary is shown beneath the title and in the help footer while the pointer is on the index row. A **group** may carry one sentence about all of its rows (`Pen palette`), said once and
never copied under every row. Groups use flat property sections: a hairline above the group, then its heading and its rows with no rule between them, and no card, fill or rim of their own. The rule is the lane's own (`SectionCard`), so a boundary between two groups reads the same in the Settings page and in the properties lane.

### The page's grammar

One rule per kind of thing, so a reader can tell an answer from an action at a glance:

- a **value** uses a full-width slider with its label and numeric readout above (`Minimum pressure`, `Multiplier`, `SettingsFullSliderRow`);
- a **choice** ends in the window's **select** at the row's right edge (`SettingsChoiceRow` over `SettingsChoiceChip`: `Stream`, `Theme`, `Zoom`, `Microphone`, `Output`), with the answer in hand on the capsule and the rest of the list in its menu — a bar of segmented pills was the phone's shape, and it stood at the row's left edge in no row at all; a choice of **pictures** is the one exception, a tile grid at the 8 dp surface corner (`SettingsAdaptiveGrid` + `SettingsSchematicTile`: `.mobix`, `.xopp (Gzip)`, and `.xopp (Package)` format tiles under `Documents`);
- **Presets** (`StylusPresetCarousel`) group the preset chips with integrated delete marks (`×`), `+` for creating a new preset, and `Rename` for editing the active preset's name in place (shared with the header menu's `Pen` card);
- a **toggle** ends in a pill switch (`36 × 20 dp`), and the whole row is the hit area (`Pressure sensitivity`);
- a **readout** ends in a word or a number with no control at all, at the row's own inset so its small type sits
  on the labels' column (`Version` → *1.6.0*);
- a **command** is the window's **secondary button**, its own inset landing the label on the rows' column
  (`Export settings…`, `SettingsCommand`). The reset footer follows the
  [shared reset rule](interface-contract.md#settings-reset-actions).

A **destructive** mark is never a command row: it is a red glyph on the thing it destroys — the × on a pen
preset — because "delete which one?" is a question a row at the bottom of a list cannot answer.

A row that has a mechanism behind it is a real control and changes the open window the moment it is
clicked. A row the window cannot answer is **drawn and disabled with one sentence saying what is
missing** — never invented and never silently dropped, because a list that pretends a setting does not
exist is how the two shells drifted apart in the first place. The rule for a live row is the one the
section lives by: **a hook, a key, and a test** (`DesktopSettingsTest`, `DesktopSettingsStyleTest`).

Every stored answer lives in `DesktopSettings` (`%APPDATA%\MobiXournal\desktop.properties`), is written
the moment the row is clicked, and is read back by the next window — a setting that only reached Compose
state would look right until the next launch.

## Appearance & Toolbars, the appearance — the tone and the status bar

**Theme** (`interface.theme`) is the window's tone — **System**, **Dark** or **Light**, System when the file says nothing: the window asks Windows' own *Choose your mode* once, and a host that cannot be asked is dark.
One flag decides every colour in `DesktopTheme`, so desk, bands, ink and rims turn over together.
Under **Appearance & Toolbars**, display controls and status readouts have separate groups:

- **Full screen** (`F11`, or the row's checkbox). The window takes the whole screen through its own
  placement (`FullScreenMode`), and gives it back to the placement it had. Deliberately **not stored**: a
  window opens as a window, and a file that remembered "full screen" would take the desk from a
  double-click.
- **Target rate** — 60, 90, 120 or 144 Hz (`display.targetHz`, default 120), and the row **exists only
  while the window is full screen**. A refresh rate is the panel's mode, not something a window can apply
  to itself, so offering it windowed would be exactly the dead setting this section exists to avoid. While
  full screen, choosing a rate asks the display again without leaving and re-entering the mode.
- **Display** reports the actual refresh rate in its group. **Frame time** (`display.frameTime`) and the painting readout live under **Status bar**.

`DesktopDisplay.kt` is that conversation with the platform, and its rule is the refusal: a laptop panel
has no 144 Hz mode and a remote session refuses every mode change, so `requestRefresh` answers `false`,
changes nothing, and the status bar keeps reporting the true rate — a target that read back as applied
would make the readout the one line in the window that lies. The mode is matched on the display's **own
resolution and bit depth** and on the **exact** rate: a 90 Hz target answered with 60 Hz is a setting that
did nothing while looking applied — one row that did not happen, not an error dialog.

Nothing in the window writes the display's mode except a full-screen request, and leaving full screen (or
closing the window) puts the panel's previous mode back.

## Shortcuts — the key table, as a page

Every command the window has is a row: the tools (their slot's key), and the shell's own commands (open, save,
save as, export, the clipboard, pages, zoom, full screen, Settings) — **sorted into families** in the strips' own
order (`ShortcutFamilies`: the switches first, then ink, selection and text, shapes, STEM, guides, document, editing, view, the pen) and
**searchable** by name, by the chord the window holds or by the tool a key picks. Each group is a **heading over
its rows** and nothing else: no separate *Detect* row, and no group that repeats its own name as a row.

**Specific parts have rows.** The three circuit slots pick their part from a palette; every part of the three
families has a row under its own slot (*Resistor*, *LED*, *XOR gate*), **unbound** until a key is pressed into
it, as the tablet's per-tool fields start — and such a key picks the family's slot **and** arms the part.

Renaming is **click the row, then press the key**: the row lights with *Press a key…*, and the next press this
table has a name for is bound to it. The press is the **window's** — the arm is `DesktopSettingsState.armedShortcut`,
read by `DesktopShellState.onKey` before any focusable row sees it, which is what used to fail. `Esc` puts the
waiting row away, clicking into the search field does too, and neither touches the table.

The rule is **one key, one command** and it is `ShortcutKeys.bind`'s (in `mobix-core`): the key's previous
holder loses it, and the conflict line names the command that did — a key is never silently stolen. A stored
row whose value is `ShortcutKeys.UNBOUND` (`-`) is a command that deliberately has no key, so a displaced row
cannot find its factory key again at the next start. **Restore to defaults** writes nothing at all, which is the
same statement: the factory table is every row that is not in the file. A conflict is reported in a **Binding**
card above the groups, and only while it is the last thing that happened — it is an answer, not a section.

`interface.shortcuts` holds only the rows that **differ** from the factory ones, as `id:key` pairs, so a build
that adds a command ships it with its own key instead of with none. The key a press makes is `ShortcutTable.name`'s
(`Ctrl+Shift+S`, `PageDown`, `Space`) — the same string the pill prints, the file stores and the row shows — and
`ShortcutTable.entries` is the one list the page draws and the keyboard resolves through. The codec, the conflict
rule and the reset are the tablet's too; the defaults are not, because a phone's commands are not a window's.

### Toggle — the switch keys

The page **leads with a Tool toggles group**, before the two tables: three commands (`Toggle eraser`,
`Toggle hand`, `Toggle selection`) that behave like a stylus button rather than like a tool's slot. A
press picks the tool, and the next press puts back the tool that was in hand — `Alt+E` the eraser,
`Alt+H` the hand, `Alt+S` the selection. The rule is `ToolToggle`'s, as a pure function: the eraser
and the selection are **families of two** on the page (partial and whole-stroke, rectangle and loop),
so a press while *either* member is in hand already counts as "there" and goes back rather than jumping
to the sibling. A last tool that is itself in the family cannot be the answer, so the pen is.

Which member a press **picks** is a choice, answered **in the toggle's own row** — *Partial / Whole stroke*
beside `Toggle eraser`, *Lasso / Marquee* beside `Toggle selection` — and stored as `interface.toggleEraser`
and `interface.toggleSelection`. The hand has no siblings, so its row is alone. Under **Canvas**,
**Sensitivity** (`figure.recognizeSensitivity`, `0.6×–1.4×`, default `1.0×`) scales `ShapeRecognizer`
tolerances when `Snap when` is active.

The bindings the table does **not** own stay in `DesktopKeys.unlistedCommand`: `=` arriving as `Shift+0` on an
Italian keyboard, the keypad's `+`/`-`, `Backspace` beside `Delete`, and the arrows beside the page keys. They
are not rows, so they are not remappable.

## Input — the tablet's own page

Under **Input**, in two groups — the pen's **Pressure** (whether a press changes the
width, and the preset that names its two numbers followed by those numbers) and the **Active area** the device
reads — because the hand decides how hard it presses while the device decides how far that hand travels:

- **Pressure → Stream** (`tablet.penStream`): *Automatic* tries Wintab — the driver's `Wintab32.dll`, whose
  packets carry the pressure at the tablet's own rate — and falls back to Windows Ink, which walks the
  digitizer list with `GetPointerPenInfo`; *Windows Ink* skips the driver library, for a pen whose Wintab
  reports a contact the pointer stream reports better. The choice **reopens the readers** with the next
  frame (`DesktopTablet.open` is keyed on it), so a switch is never a stroke that jumps half way through
  one, and the status bar keeps naming the stream actually open — a preference this host cannot honour
  says so instead of looking applied.
- **Pressure → Pressure sensitivity** (`tablet.pressureEnabled`, on by default), then **Minimum pressure**
  (`tablet.minimumPressure`) and **Pressure multiplier** (`tablet.pressureMultiplier`): the tablet's Stylus rows, and
  the two numbers of desktop Xournal++'s own filter (`docs/stylus.md`). The floor is the thinnest line a
  light press can draw, the multiplier how far above 1.00 a light writer reaches the full width; both belong
  to the **preset in use** and are read by the same shared filter the phone and the desktop vector painter
  use, so a stroke is the same width on either shell. A `tablet.pressureExponent` written by an earlier
  build is **ignored**: the row is gone and so is the shaping, because a knob no surface shows is a
  difference nobody can see between the phone's widths and the window's. With sensitivity **off** every
  stroke is drawn at its
  set width and the sliders show their stored values. The surface's hamburger menu carries the drawing
  rows in the same order (`MenuPenBlock`), at the
  menu's smaller line, because they are reached mid-drawing — the stream itself is the page's row only,
  since which driver is open is not a fact about the stroke being made.
- **Pressure → Presets** — the tablet's named pairs, as the window's one **chip**: 28 dp, the 4 dp corner, a
  hairline at rest and the accent's rim with its 12 % wash on the preset in hand ([§6](interface-contract.md#6-states-five-all-of-them-drawn)).
  One click applies it (`tablet.penPresets`, `tablet.selectedPenPreset`); a **red ×** removes a pair, a **`+`**
  opens the name field (the window's own `DesktopTextField`, so it has an edge on the dark theme), and the
  chip, its marks and the field are one 28 dp row. Moving a slider edits the active preset's values.
- **Stroke precision** uses the [same four levels as Android](gestures.md#stroke-smoothing). **Restore to defaults** in **Pressure curve** restores the floor and multiplier (0.05 and 1.00×).
- **Active area → Mapped surface** (`tablet.activeArea`): *Full* is the driver's own **system context**, the
  surface every other program on the machine sees, and it is what the window has always read. *Tablet* maps
  a **centred rectangle** of that surface onto the window's client area instead, so a small movement of the
  hand covers the page.
- **Width** and **Height** (`tablet.areaWidthPct`, `tablet.areaHeightPct`, 10…100 %) and **Aspect lock**
  (`tablet.aspectLock`, on by default). The percentages are of the **surface**, not millimetres, because the
  driver declares its axes in counts and no physical size this shell can trust — and both spans being
  percentages is what makes the lock one line of arithmetic: an equal pair *is* the tablet's own shape, so
  the lock moves the height with the width. A *Tablet* area grown to 100 % on both axes is the whole
  surface, and the reader takes the system context rather than opening a second one for the same rectangle.

The mechanism is a real context of the window's own: `TabletAreaMap` turns the rectangle into the driver's
`lcInOrg`/`lcInExt` (the device axes, `DVC_X`/`DVC_Y`) and the client area into `lcOut`, with
`CXO_SYSTEM` cleared — a screen-mapped context would ignore every field. A driver that declares no usable
axis, or a context it refuses to open, **keeps the system context** rather than leaving a dead pen.

## Palette & Ring, the ring — what each face holds

Under **Palette & Ring**, beside the palette's own rows ([colours.md](colours.md)): **the ring as it is drawn at the pen** — one glass disc, the same faces in
the same order — not a list of rows, so the page answers *what does my ring look like*. **Clicking a face**
opens its chooser, the three families the ring can hold, each with every answer it has: **Colours** (the
palette's swatches, the custom HEX one included), **Tools** (every tool the window puts in hand, from the pen
to a logic gate) and **Widths** (the pen's three slots, each marked by a dot as thick as its stroke). *Remove this position* leaves the ring. The first pick
**pins** it — an untouched ring is *automatic*: the palette's first five colours, the widths and the six tools
(Line, Lasso, Marquee, Highlighter, Eraser, Pen), following the palette — and **Restore to defaults** brings that back. Sixteen faces at most, stored as one line
(`ring.slots`: `c:` a colour, `w:` a width, `t:` a tool); a ring with no faces does not open. **Key** is the
Shortcuts table's *Ring at the pen* row, under the group **Shortcut**, armed from here — the waiting row
wears the key chip's own box rimmed in the accent, and the chooser opens beside the disc, moved back until it
fits the panel rather than off its edge. There is no *side button* row: on a PC a pen's buttons arrive as
keyboard keys, so the key is the whole door.

## Appearance & Toolbars, the strips — their place and their order

Under **Appearance & Toolbars**, in two groups, because *where* the strip stands and *what order* it lists the tools in are
two different questions:

- **Tool strips → Placement** (`stripPlacement`): **Left**, **Right** or **Top**, and nothing else. Left and
  Right are the tablet's **rail**, on the edge opposite the writing hand; Top is the **ribbon** under the
  header. The side is part of the placement rather than a second row, so there is no "a ribbon on the left".
  Both strips are re-laid live, and each **takes a lane** (decision 2026-10-28, `docs/interface-contract.md`):
  the canvas is handed what is left.
- **Buttons**: one row per **slot**, its members listed underneath (the eraser holds partial and
  whole-stroke, the Text slot prose and formula), with a **drag handle** that carries it anywhere in the
  list — the rows between glide open on a short tween, so the gap is where the slot will land, and the
  focused handle steps it one place with an arrow key, which is the list's keyboard path now that a slot
  row draws no chevrons — and, in the
  same list and at its own place in it, the row for **Insert image** (`interface.imageAfter`), the strip's only
  non-ink command: the rows are the strip's contents (`stripItems`), so that row sits where the rail draws it. The arrangement is `DesktopSettingsState.toolGroups` and both strips read it,
  so a button moved here moves in the rail and in the ribbon. **Restore to defaults** restores slot order, dividers and the Insert image position;
  the factory order is every slot not in `toolbar.order`, so it writes nothing. A fresh install opens on
  that order: the ink tools, the selection and text commands, the figures, the STEM slots, then the guides. Users can also **Add divider**, drag-reorder, or **Remove** dividers (`DIV_*` / `NO_DIVIDERS` in `toolOrder`), overriding automatic family rules until **Restore to defaults**.

## Canvas, the figures — a width of their own

Under **Canvas**: the **preset** (the tablet's three S/M/L slots, `PenPalette.DEFAULT_WIDTHS`) and a
**slider** for anything between them (`figures.width`). A figure has no **taper** — it is one width — and
the pen's pressure filters that width ([stack.md](stack.md), one width source), so this value is the base a
rectangle, an arrow or a circuit is stroked with, and it is why a figure can match a light pen stroke
instead of the pen's widest slot. A table's card carries the weight its box was dragged at, and prints it
before Place; a **plot** comes from its card, which reads no pressure, so it keeps this value verbatim. The pen's own widths stay in
the strip's colour capsule, per tool. **Snap to grid** aligns the endpoints of new figures and circuit parts to the page ruling. Pins take priority.

The page also carries the two figures whose shape a drag does not fully say: a **triangle**'s kind
(equilateral, right-angled, isosceles, scalene) and a **trapezoid**'s (isosceles, right-angled, scalene),
with the angles a scalene one is built from (`figure.*`, read and written by `FigureSettings`). They are the
tablet's own four and three, so a figure is the same on both shells; the rows only appear where they apply
(the scalene's angles are not shown for an equilateral triangle).

## Files, documents — the container a new file is born as

Under **Files**: **New document** (`documents.format`) is the tablet's three-way choice: **`.mobix`**
keeps figures and tables as recipes, **`.xopp`** is a plain gzip document for desktop Xournal++, and
**zipped `.xopp`** carries its attachments inside one file. The tab a new document opens in is written as
that container, and its proposed name carries the same suffix (`Untitled 1.mobix`), so the first save writes
what the setting promised. **Save As** still switches either way, and an opened document keeps its own
format whatever this row says (`docs/mobix-format.md`).

## Files, audio — the microphone and the output

Under **Audio**, **Microphone** (`audio.inputDevice`) and **Output** (`audio.outputDevice`) are the devices
this machine has, by the platform's own names, with **System default** as the first answer — the answer a
fresh install has, stored as the *absence* of the key rather than as an empty name. The list is read again
every time the page opens, because a headset can be plugged in while the window runs.

A name that is **no longer on the machine** drops to the system default, in the store as well; the recorder and
player fall back to default if a device disappears mid-session (`DesktopAudioDevices.kt`, `chooseDevice`).

**Outside the app**: **Save separate audio** (`audio.saveExternally`) and its **folder** (`audio.exportFolder`,
changed with the row's secondary **Choose…**/**Change…** button rather than by clicking the row)
copy takes externally on completion while keeping them in the document. **Input level** monitors the microphone.

## Canvas, navigation — zoom stepping and smooth scrolling

Under **Canvas**: document opening (`interface.fitOnOpen`, **Fit width** by default — a document opens at
100 %, its width filling the window), the sidebar policy (`interface.sidebarPolicy`), and canvas navigation feel:

- **Zoom step**: **Wheel & dial rate** (`navigation.zoomStepWheel`, 2…30%, default 12%) sets the exponential zoom
  factor per mouse wheel notch (`Ctrl + wheel`) or dial click; **Keyboard shortcut step**
  (`navigation.zoomStepKeyboard`, 5…75%, default 25%) sets the scaling factor for `Ctrl +` and `Ctrl -`. Both
  rates are bounded by the window's limits — **25 % … 3 200 % of the 100 % scale** (`Viewport.MIN_ZOOM`/
  `MAX_ZOOM`), so the readout reaches those two numbers on any page.
- **Scrolling**: **Smooth scrolling** (`navigation.smoothScroll`, on by default) glides between wheel notches with
  an immediate lead response followed by exponential decay; **Scroll distance** (`navigation.scrollStepDp`,
  16…160 dp, default 64 dp) sets travel per notch, and **Scroll fluidity** (`navigation.scrollFluidity`, 10…90%,
  default 60%) balances responsiveness and glide. **Restore to defaults** at the end of **Zoom steps & scrolling** restores the values in that group.

## Files, backup — the settings, in a file

Under **Files**: **Export settings…** writes every choice in `desktop.properties` to a file with a stamp
(`backup.format` / `backup.version`), and **Import settings…** reads one back (`DesktopSettingsBackup`). The
import is **wholesale**: a backup is a configuration, so a key it does not carry is a key that was not set
when it was written. A file that is not a backup, or one written by a newer build, is **refused with its
reason** and nothing changes — the sentence appears under the rows, not in a dialog. A successful import
re-reads the inks and the palette, so the change is visible on the page behind the panel rather than only on
the rows. **Export**, **Import** and **Reset all settings…** have equal height and stack when the panel is narrow. The global reset opens a centred confirmation over Settings. Confirm to restore app settings on this device. Notebook files stay intact.
