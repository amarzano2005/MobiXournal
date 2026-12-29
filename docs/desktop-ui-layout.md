# The desktop window's layout: panes, strips and shortcuts

> Read when laying out the `desktop/` window — its bands, its sidebar, where the tool strips sit, and
> which key does what. The module's own inventory is [desktop-workstation.md](desktop-workstation.md)'s;
> the window's Settings surface is [desktop-settings.md](desktop-settings.md)'s.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md), [Which format your notebook is in](guide-formats-and-conversion.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## Desktop workstation UI architecture (Windows 11)

On desktop workstations paired with keyboards and graphics tablets (see [desktop-workstation.md](desktop-workstation.md)),
the window uses a **Classic GTK3 / Xournal++ workstation layout** (dark-first with Classic Light parity, unified `4 dp`
corners, raised bevel controls, and dedicated desktop symbolic vectors in `desktop/glyphs/`):

```text
┌───────────────────────────────────────────────────────────────────────────────────────┐
│ [i] File Edit View Page Tools Help    Notebook — MobiXournal   [Find… Ctrl+F]   │─ □ ×│  unified bar (32 dp)
├───────────────────────────────────────────────────────────────────────────────────────┤
│ [▤] New Open Save PDF │ ↶ ↷ │ ✂ ⎘ ⎗ │ ‹ 1 › + ☰ 🗑 │ 🎙                               │  toolbar row 1 (32 dp)
│ Tools (with submenu chevrons) │ Swatches · Custom · S/M/L · Solid  (or Text controls) │  toolbar row 2 (32 dp)
├───────────┬───────────────────────────────────────────────────┬───────────────────────┤
│ Pages +⊞▫ │ [Notebook 1 ● ×] [Notebook 2 ×] [+]               │ Inspector           × │  aligned 28 dp headers
│           ├───────────────────────────────────────────────────┤                       │
│  [1] [2]  │                      CANVAS                       │   STEM Inspector      │
│  (216 dp) │                                                   │      (276 dp)         │
├───────────┴───────────────────────────────────────────────────┴───────────────────────┤
│ Page 1 / 6 │ ⧉ Layer 1 ▾ 👁                            Fit width │ − ━━▮━━ + 100%  │  status bar (26 dp)
└───────────────────────────────────────────────────────────────────────────────────────┘
```

### 1. Window layout & workspace panes
- **Unified title + menu bar, 32 dp** (`DesktopMenuBar.kt`, `DesktopMenuBarModel.kt`, `DesktopCustomTitleBar.kt`): sits on
  `DesktopTheme.headerBand` (`#222222` dark / `#E4E4E4` light) via JetBrains Runtime `CustomTitleBar` (preserving native Windows 11
  Snap Layouts and Aero Snap, with automatic DWM fallback on non-JBR JVMs). The left cluster holds the app icon and
  **File / Edit / View / Page / Tools / Help** dropdowns via non-modal clamped `GlassPopup` (`NonModalMenuSurface`:
  `focusable = false`, `dismissOnClickOutside = false`), so hovering across open menus switches dropdowns immediately like a
  classic desktop menu bar; outside shell presses and OS window focus loss dismiss cleanly while `WindowKeys.onMenuBarKey`
  drives keyboard navigation. The center serves as a draggable caption region (`TitleBarHitRegion`), and
  the right cluster holds the inline **Find…** search field (`TitleBarSearchField`, document open; `headerBand` fill with a
  medium `titleSearchBorder` outline, expanding from `168 dp` to `260 dp` with `×` when empty-focused, or match count, `↑`/`↓`,
  and `×` with a query) beside the reserved native caption inset (no gear button or caption divider; Preferences live in
  `File ▸ Settings` / `Ctrl+,`). Dropdowns open on pointer **press**,
  hover-switching avoids closing on immediate click, and mouse hover syncs with keyboard `highlightedItem`. `F10` / isolated
  `Alt` tap arms the bar; `Ctrl+N`, `Ctrl+O`, and `F12` Preferences work everywhere.
- **Tab strip** (`Header.kt`, `TabStrip.kt`, `TabContextMenu.kt`): flush `28 dp` editor tab bar mounted in
  the center column above the canvas (between the left sidebar and right inspector) on
  `DesktopTheme.sidebarBand` (`#2E2E2E` dark / `#F0F0F0` light, matching the toolbar), always visible even with one tab.
  The active tab fuses into `DesktopTheme.desk` (`#222222` / `#C8CCD2`) with no bottom seam and a
  **2 dp top accent bar** (`DesktopTheme.accent`). Tabs use adaptive width (`96..196 dp`), a shared
  right `●`/`×` hover slot, `DesktopChromeGlyph` close/add marks, right-click context menu, `+`, and
  a save spinner when writing.
- **2-row horizontal toolbar, 64 dp total (optional 1-row compact via `interface.toolbarLayout`)**
  (`DesktopToolbar.kt`, `DesktopToolbarInk.kt`, `DesktopToolbarText.kt`, `DesktopToolbarSlots.kt`,
  `DesktopToolbarPickers.kt`): **no vertical left tool rail**. Row 1 (`32 dp`) holds sidebar toggle
  (`Ctrl+B`), File (New/Open/Save/Export PDF), Undo/Redo, Cut/Copy/Paste, Page
  navigation/add/menu/delete, and Audio transport (Find and Preferences live in the unified title
  bar). Row 2 (`32 dp`) keeps three structural dividers separating **Writing** (`Pen`,
  `Highlighter`, `Eraser ▾`, `Text ▾`), **Drawing & Insert** (`Lines ▾`, `Shapes ▾`, `Image`,
  `STEM ▾`, `Circuits ▾`), **Select, Pan & Page Tools** (`Select ▾`, `Hand`, `Vertical space`,
  `Guides ▾`), and the seamless right half swapping between ink controls and compact text formatting
  (`DesktopToolbarText.kt`, `TextFormattingFlyouts.kt`) with zero canvas jump. The ink zone uses
  three horizontal stroke-width icons (`Fine`/`Medium`/`Thick` with pt values in tooltips, no
  static pt readout), a flat iconographic line-style popover (`─── ▾`), square active swatch,
  eyedropper, and custom colour with zero internal separators. `LinesToolbarPicker` lists `Line`,
  `Spline`, `Arrow`, and `Double arrow` with shortcuts; `ShapesToolbarPicker` shows only closed
  figures (`Rectangle`, `Ellipse`, `Triangle`, `Trapezoid`, `Polygon`) with contextual options;
  `CircuitToolbarPicker` uses a bounded `296 dp` 3-column grid across `Passive`, `Active`, and
  `Logic` tabs with compact non-truncated labels.
- **Inline title-bar search** (`HeaderSearch.kt` — `TitleBarSearchField`): a real `BasicTextField` inside the `32 dp` unified title bar (`PointerIcon.Text`, no redundant tooltip). Clicking directly or pressing `Ctrl+F` focuses in-place without opening a second bar above the canvas, expanding from `168 dp` to `260 dp`: an empty focused field shows `×` to exit immediately, and a non-empty query adds match count (`1/3`, `0/0`, `…`) and `↑`/`↓` step buttons. Pressing anywhere outside `TitleBarChromeTracker.searchRect` calls `clearFocus()` and collapses an empty search field immediately.
- **Resizable left navigation sidebar, 216 dp default (`Ctrl+B`)** (`PageSidebar.kt`, `PageSidebarRows.kt`,
  `PageSidebarSizing.kt`, `PdfContentsSidebar.kt`, `PdfContentsRow.kt`): drag-resizable (`180..320 dp`) pane holding
  **Pages** and **Bookmarks** only (**Layers** lives in the bottom status-bar popover). Its borderless `28 dp`
  **Option B** header aligns with `TabStrip` and `LaneHeader` (`Title` left, `+`, grid/list toggle on `Pages`, and
  `Pages`/`Bookmarks` icon switch right). **Pages** defaults to a 2-column grid (toggleable to 1-column list) with
  clean HiDPI aspect-capped white paper thumbnails (`maxAspect = 1.45f`, top-cropped with subtle bottom fade and
  dashed continuation line on tall sheets), zero overlays on paper, `2 dp` accent ring + compact `16 dp` page number
  pill, auto-scroll to active page, drag-to-reorder in both grid and list modes, A1 right-click
  `PageContextMenuPopup`, and **no permanent bottom footer rail** (a `26 dp` `PageSelectionBar` appears only
  when 2+ pages are selected). **Bookmarks** shows a quiet `InspectorTextWell` filter, expandable branch chevrons at
  all depths with faint `treeGuide` indent lines, and inline editing.
- **Calm STEM Inspector, 276 dp default** (`InspectorPanel.kt`, `InspectorSizing.kt`, `InspectorControls.kt`,
  `InspectorWells.kt`, `PlotInspector.kt`, `ShapeInspector.kt`, `MathPreview.kt`, `PlotPreview.kt`): resizable
  (`240..420 dp`) gridless pane aligned with `TabStrip` (`28 dp` `LaneHeader`), **no footer in live Edit mode**
  (`38 dp` `Cancel`/`Place` only in Create mode), flat `SectionCard` headings (`GroupHeading`, zero
  `DesktopGroupBox` cards), borderless `26 dp` tonal wells (`InspectorWell`, scrubbable `InspectorNumericWell`,
  `InspectorTextWell`, `InspectorSelectWell`, `InspectorTonalSegment`, `InspectorTonalButton`), single compact
  `InspectorColorWell` (`[ chip Name ]`) and circular `InspectorEquationDot` with A1 colour+line-style popover
  (removing Plot's duplicate `Look` section), strict 2-column `50%/50%` symmetry, tight-bounds `SwitchRow` wired to
  `WindowKeys.focusControl`, theme-adapted live `MathPreview` and `PlotPreview` wells, mini-grid cell editing on
  `Table`, and `ASPECT_LOCK` between `Rx`/`Ry` on Conics.
- **Flat productivity status bar, 26 dp** (`DesktopStatus.kt`, `DesktopStatusControls.kt`, `PageSidebarActions.kt`):
  zero resting borders or bevel boxes. The left holds inline editable `Page 1 / N` (arrows live in the top toolbar)
  plus a flat layer selector (`Layer 1` opening the `248 dp` `StatusLayerPopoverContent` manager with `+ New layer`,
  per-layer visibility eye, tabular element count, double-click inline rename, hover reorder/`MERGE_DOWN`/`Delete`
  mini-icons, `Move selection to active layer`, and `Background · <summary> Setup…` linking to
  `PageSetupSection.PAPER`) and flat visibility eye toggle. The center stays empty at rest, displaying only transient
  notices (export, PDF text, portability, read-only, refusals) and optional diagnostics when `display.frameTime` is
  switched on (`false` by default). The right holds a 1-click flat `Fit width`/`Fit page` toggle, subtle hairline
  divider, flat `−`, slim `DesktopSlider(slim = true)`, flat `+`, and the `100%` zoom reset link.
- **The sheet alone on the desk**: one page at a time, opened at **100 % — the page's width filling the
  window**, the scale the tablet opens a page at (`FitOnOpen.DEFAULT` is fit width), with the fit mode named
  in the status bar.
- **Status bar**: page counter, effective zoom, fit mode and the container behind the document. The zoom
  reads 100 % **when the page's width fills the window** (`zoomPercentOfWidthFit`, against the fit-width
  reference the canvas measures), so the number means the same thing as the sheet in front of the reader
  rather than a page point per dp; the window's limits are percentages of that same 100 %, so the range is
  always **25 % … 3 200 %** whatever the page. It is also the band's one **door**: a click on the percentage
  runs `Ctrl + 1`, putting the page back at 100 % mid-zoom, and it lifts to the accent under the pointer. Every
  other reading answers the pointer the same way, with one sentence in the window's hover pill: the band keeps the
  short words (`fit width`, `mouse`, `120 Hz · 3.2 ms`) and the jargon — the pen's stream, the display's rate, what
  a frame costs — in the tip. While a
  document is being read it says `opening <name>…` instead of `no document`, because the read runs off the
  frame thread: the window keeps painting through an open instead of freezing until it lands. A refused command
  is a `danger` badge on the same line — the other readings stay — and the file name elides with its whole path in the tip.

**Starting with nothing open.** The window opens on a centered `800 dp` Classic GTK3 workstation card (`EntryScreen.kt`):
**Start** actions (**New sheet**, **Open…**, and **Restore last session** when a crash snapshot exists) with shortcut
hints sit beside the recent notebooks thumbnail grid. A notebook whose file has gone leaves no card, opening the same one
twice leaves one entry, and `recent.files` persists the list across restarts. Each card's **×** forgets it; an unsaved
recovery card comes first wearing its restore badge, while *New sheet* or the card's **×** discards the offer. Below
narrow widths the layout scrolls cleanly. The swap between entry card and open notebook animates through `ScreenEntrance`.

**The first run asks one question.** With no document open yet, a card asks what new documents are born
in — *MobiXournal (.mobix)* pre-picked, or *Xournal++ (.xopp)* — and **Start writing** settles it: the
answer lands where Settings → App & data edits it, and the card never returns (`FirstRunFormatDialog.kt`).
A stored format is not an answer, so an install older than the card is asked once too; opened notebooks
keep theirs, and Save As still switches.

**Desktop decisions (updated 2026-12-25):**
- **Classic GTK3 opaque palette, dark-first with light parity — not Mica.** Windows 11 Mica stays excluded so wallpaper tint never drifts; desktop uses `DESKTOP_*` tokens (`#222222` header/desk/active tab, `#2E2E2E` unified toolbar/tab strip/sidebar/inspector/status bar/dialogs, `#3A3A3A` bevel controls, `#212121` recessed inputs, `#525252` title-bar Find border, `#4A86D4` accent) with unified `4 dp` corners (`DesktopThemeTest`).
- **Horizontal toolbar layout (`ToolbarLayout`)**: `2-row` classic (`64 dp`: two `32 dp` rows, default) or `1-row` compact (`32 dp`) persisted as `interface.toolbarLayout`, with no vertical left tool rail.
- **Integrated text formatting (`DesktopToolbarText.kt`)**: when the Text tool or an inline `TextBoxHost` is active, the right half of toolbar Row 2 swaps smoothly to compact Font, Size, `B/I/U/S`, Ink/Highlight colour pickers (`TextFormattingFlyouts.kt`), alignment, lists, and spacing with zero vertical canvas jump; text-box handles and drag cursors lock cleanly across the whole gesture.
- **Dedicated desktop glyph sets**: `desktop/src/main/java/com/mobixournal/desktop/glyphs/` owns `DesktopToolGlyph`, `DesktopChromeGlyph`, and `DesktopSettingsGlyph`, decoupled from `mobix-core` catalogues (`ChromeGlyphsTest`).

**The shell as built.** `desktop/` has the non-modal menu bar (with inline search field), tab strip, unified 2-row/1-row horizontal toolbar deck (no seam between title bar and toolbar in dark mode or between Row 1 and Row 2), resizable `216 dp` `Pages | Bookmarks` sidebar (Option B header, zero resting bottom footer), `276 dp` calm gridless STEM inspector, `26 dp` flat status bar with `248 dp` Layers manager popover, and Classic GTK3 dialogs ([desktop-workstation.md](desktop-workstation.md), [desktop-controls.md](desktop-controls.md)). Native Windows captions use DWM matching the chrome tone. Every interactive surface answers pointer hover, press, focus, and picked state with `4 dp` corners. Native popups (`GlassPopup`) open immediately without spring/fade (`GlassPopupGuardTest`, [interface-contract.md](interface-contract.md)).

Picking a colour writes it straight to the settings file (`ink.colour`, `ink.width`), and the palette is `palette.colours` through `PenPalette.sanitised`, so a hand-edited file cannot put a transparent colour, a duplicate or an empty palette in front of the picker. The row ends in the **editable custom slot** and the **add-colour** swatch, both opening the window's own colour panel (saturation/value square, hue slider, two-way `#RRGGBB` with a live preview, Set/Cancel) in the opaque popup surface rather than a Material dialog; an invalid hex keeps the last valid colour and leaves Set out of reach. The placement choice is persisted (`interface.toolPlacement`, Rail by default) and the strips appear once a document is open.

Everything the chrome does can also be done from the keyboard:

| Key | Action |
|---|---|
| `Ctrl + N` | create a new blank notebook |
| `Ctrl + O`, `Ctrl + T`, `+` | open a document; a file already open activates its tab instead of opening twice |
| `Ctrl + W`, `×` | close the tab, activating its neighbour — asking first while it has unsaved edits |
| `Ctrl + F` | focus the inline title-bar search field (`TitleBarSearchField`), its results listed under the sidebar |
| `Ctrl + S` | save the active document back into the container it was opened as; unavailable while the file already holds it |
| `Ctrl + Shift + S` | Save As — one save window, whose **type box** chooses the container |
| `Ctrl + E` | export the active document as a PDF, asking where to put it |
| `Ctrl + Z` / `Ctrl + Shift + Z` | undo / redo the active tab's last command |
| `Ctrl + Tab` / `Ctrl + Shift + Tab` | next / previous document |
| `Ctrl + B`, `≡` | show or hide the sidebar |
| `Ctrl + ,`, `F12` | open the draggable Classic GTK3 Preferences window |
| `Ctrl + =`, `Ctrl + NumPad +` | zoom in — see the layout note below |
| `Ctrl + -`, `Ctrl + NumPad -` | zoom out |
| `Ctrl + Shift + F` | toggle Focus mode (session-only; auto full screen by default, `Esc` exits) |
| `Ctrl + \` / `Ctrl + Shift + \` | toggle Left \| Right split view / mirror the active tab in the other pane |
| `F6` | switch focus between split panes |
| `Ctrl + 0` / `Ctrl + 1` | fit the page / fit the width — the readout's 100 %, also reached by clicking the zoom percentage |
| `Page Up` / `Left`, `Page Down` / `Right` | previous / next page (also `Up` / `Down`) |
| `Space` (held) | pan with the primary button; the middle button always pans |
| `B` `H` `E` `V` `S` `X` `L` `A` `R` `C` `P` `M` `T` `K` | pick that tool — §3's shortcut table is the list |
| `Shift + X` | the axes tool; a bare `X` is the text box |
| `Shift + T` | the formula tool; a bare `T` is the table |
| `1` `2` `3` | pick favourite colour 1 / 2 / 3 |
| `Alt + 1`…`Alt + 3` | make the colour in use that favourite |
| `]` / `[` | wider / thinner — one step through `S`, `M`, `L`, stopping at the ends |

**The shortcuts are the window's, not the focus's** (`WindowKeys`): they are dispatched from the window's own
key hook, before the composition is asked, so no gesture — a drag on the page, a box whose field closed — can
silence them. The table stands down only for a real owner: an open Text box, an armed Shortcuts row, the
settings surface, the open menu, or a focused control that owns the key (a slider, dialog row or handle for
the arrows; an ordinary button only keeps `Enter`/`Space`, so `Left`/`Right` page keys keep working after a
click on a page button).

Closing a dirty tab, or the window itself, raises the **Save / Discard / Cancel** question in the shared modal (`DesktopDialogFrame`) over the page rather than closing silently; `Esc` is Cancel and the window's X takes the same path. A tab with unsaved edits wears a dot in the accent after its label (`docs/desktop-documents.md`).

**The two history commands have defined states, not just a binding.** `Ctrl + Z` and `Ctrl + Shift + Z`
act on the **active tab's own** `EditHistory` — undoing in one document never reaches into another — and
both are **unavailable while their stack is empty**: the command is not handled at all, and `canUndo` /
`canRedo` are the state a header control greys the action out on (there is no such control yet, so
`apply` answering false is the whole visible effect). One gesture is one step: a stroke records on its
lift and an eraser drag on its first bite, so a single undo never takes back half a line; an eraser
stroke that touches no ink records nothing. A save starts a new history, because the pages of the
archive it just closed are not steps a tab may restore.

Two decisions taken while building it:
- **The tab and view model is Compose snapshot state, not plain fields.** A `mutableListOf` and ordinary
  `var`s are invisible to Compose: the first run opened a document while the strip stayed empty (`≡`
  and `+`, no tab) and a zoom changed a number nothing redrew. One state, read by the chrome, is the
  only version that cannot disagree with itself — and it still runs in a plain JVM test, because
  snapshot state works outside a composition.
- **Zoom-in is bound to a physical key, not to the `=` character.** On an Italian keyboard `=` *is*
  `Shift + 0`, and AWT delivers no key event for it at all — `Ctrl + =` simply never arrives. The
  keypad's `+` is the layout-independent binding, `Ctrl + shift + 0` is accepted for the layouts where
  `=` shares the `0` key, and `Ctrl` + wheel (zoom at the cursor) is the one that always works.

### 2. Tool layout on Desktop
The drawing, file, and STEM tools live in the horizontal Classic GTK3 toolbar (`DesktopToolbar.kt`), configured by `interface.toolbarLayout` (**Settings → Appearance & Toolbars**):

- **2-row classic (default, `64 dp`)**: Row 1 (`32 dp`) holds file, edit, page, and audio controls (Find and Preferences live in the unified title bar); Row 2 (`32 dp`) holds tool slots on the left and context-swapping ink/text formatting controls on the right.
- **1-row compact (`32 dp`)**: merges essential actions into a single horizontal band for shorter screens.
- **1-click STEM & contextual shapes**: `LinesToolbarPicker` holds `Line`, `Spline`, `Arrow`, and `Double arrow` (remembering the last picked stroke tool); `ShapesToolbarPicker` holds the closed figures (`Rectangle`, `Ellipse`, `Triangle`, `Trapezoid`, `Polygon`) with contextual options for the active family; `f(x)`, tables, bounded 3-column circuits (`Passive / Active / Logic`), and guides sit directly beside them.
- **Hover tooltips**: `DesktopTooltip` shows the command name and shortcut (`Function plot [M]`).

### 3. Universal shortcuts across all tools (Mobile & Desktop)
Every single tool and editing action in MobiXournal carries an assigned shortcut accelerator, providing
seamless parity whether driven by an external tablet keyboard on Android or a workstation on PC:

| Tool / Action Category | Tool Name | Default Keyboard Shortcut | Mobile / Stylus Gesture Equivalent |
|---|---|---|---|
| **Core Inking** | Pen / Brush | `B` | Single tap on pen / Primary tool slot |
| | Highlighter | `H` | Secondary tool slot |
| | Eraser | `E` | Stylus rear eraser tip or barrel button 1 |
| | Eraser (whole stroke) | `Shift + E` | The eraser slot's second member |
| | Lasso Select | `V` | Barrel button hold + drag |
| | Marquee Rect Select | `S` | Selection mode toggle |
| | Select text (PDF) | `Shift + S` | The named entry for reading a PDF's text layer; a double click does it with any tool, so no slot is drawn |
| | Text Box | `X` | Screen double-tap with finger |
| | Formula (LaTeX / Typst) | `Shift + T` | The Text slot's second member (the tablet's LaTeX tool); asks its source first |
| | Hand Tool | `G` | A slot of the rail: a primary drag moves the page |
| | Pan | `Space` (held) | Two-finger scroll / drag |
| **Geometry & Figures** | Straight Line / Ruler | `L` | Hold-to-straighten dwell (300 ms) |
| | Arrow | `A` | Arrow shape toggle |
| | Double arrow | `Shift + A` | Arrow slot's second member |
| | Rectangle | `R` | Shape dwell |
| | Circle / Ellipse | `C` | Shape dwell |
| | Triangle | `Alt + R` | The Triangle slot's menu: four kinds, plus a scalene one's angles |
| | Trapezoid | `Alt + Z` | The Trapezoid slot's menu: three kinds, plus a scalene one's base angles |
| | Polygon | `P` | The Polygon slot's menu: three to twelve sides, the live count on the slot |
| | Setsquare guide | `Q` | One slot with the compass: picking it lays the instrument on the page |
| | Compass guide | `Shift + Q` | The guides slot's second member |
| **STEM & Advanced** | Vertical space | `Shift + V` | Reflow tool in the rail's Tool pop-up |
| | Cartesian Coordinate Axes | `Shift + X` | 1-tap STEM dock button |
| | Function Plot $f(x)$ | `M` | 1-tap STEM dock button; asks formula, range and flags first |
| | Dynamic Table | `T` | 1-tap STEM dock button; asks its grid first |
| | Circuit parts: passive · active · logic | `K` / `Shift + K` / `Alt + K` | Three STEM dock buttons, each with its palette |
| | Audio Tap / Replay | `Y` | The header audio pill's Play — no tool slot |
| **Styling & Navigation** | Favorite Colors 1 / 2 / 3 | `1`, `2`, `3` | Tap on color swatch / Rail slot |
| | Pick colour from page (eyedropper) | `I` | Eyedropper button in colour popover / Pick colour dialog |
| | Tool Group Picker | `Alt + Down` | Chevron, right-click or hold on a grouped slot |
| | Pen-tip ring | `Alt + B` | Its own row in **Settings → Ring** — a pen button mapped to a key too |
| | Stroke Width Up / Down | `]`, `[` | Rail's stroke slot |
| | Zoom In / Out | `Ctrl + =`, `Ctrl + -` | Pinch gesture |
| | Undo / Redo | `Ctrl + Z`, `Ctrl + Shift + Z` | Two-finger tap |
| | Full screen (window) | `F11` | — desktop only: the tablet is already the whole screen |

- **Universal Shortcut & Individual Color Remapping**: All keybindings, tools, and **individual color palette slots**
  are remappable via **Settings → Input & Shortcuts**: a shortcut or a stylus gesture can select a specific
  user-defined HEX color (e.g. `Alt+1` for Pure Black `#000000`), not just the 3 factory favourites.

### 4. The pen-tip ring (`Alt + B`)

The tablet's **pen-tip ring** ([`ui-modernization.md`](ui-modernization.md), *The pen-tip ring*) on the PC: `Alt + B`
opens a ring centred on the nib — the last place the pointer was over the page, and the canvas's centre until a
pointer has been there at all — and nothing is on screen until it is summoned. What it carries is the reader's
([`desktop-settings.md`](desktop-settings.md)): an untouched ring is the tablet's own contents in the tablet's own
order — the palette's first five colours (the editable custom HEX slot last among them), the three pen widths, then
Line, Lasso, Marquee, Highlighter, Eraser and Pen — and any face can be given **any tool the window acts on**, so the
ring is not held to those six: a logic gate or a flowchart arrow can sit at the pen as easily as the eraser.
- **How it closes.** A key-opened ring is a **picker** — there is no held button to release — so a **click on a
  slot** commits it and closes the ring, a click inside the ring but off a slot does nothing (it was aimed at
  the ring, not through it), and a click well outside it, `Esc`, or a second `Alt + B` puts it away without
  changing anything. Every press while the ring is up is the ring's: nothing is inked, panned or selected under it.
- **The pointer stays on it, and so does the pen.** The pointer over the ring is the *tool's* ring, not the arrow: `DesktopHudLayer` paints it **above** the ring, so the mark the reader aims with is never hidden by the surface it aims at. The pen's own packets answer the ring as well — a tip that lands on a face commits it and lays no ink under it, because on this machine the packets are the stream and Windows' copy of the contact is not. That contact stays the ring's after the surface has gone: the packets close it on the frame thread, so the copy of the same press arrives a frame later with nothing on screen and is **swallowed** there rather than becoming a stroke underneath — one contact, one answer — and the next press belongs to the page again.
- **What a commit is.** The entries the rail and the flyouts already use (`pickColour`, `pickWidth`,
  `selectTool`), so a ring choice cannot mean something you could not have set by hand; the picked tool's own
  ink is what changes, exactly as the colour capsule changes it.
- **Material.** A floating surface that happens to be round: the floating fill at its panel alpha, the hairline
  rim, the steel plate under the picked slot and the accent ring around it, a swatch in its own colour inside a
  chrome-ink rim, a width as a dot of that width, a tool as its catalogue glyph. Tokens only — `DesktopThemeTest`
  sweeps the chrome sources.
- **What it carries** is the reader's, face by face, and **Settings → Ring** *shows* it: that page draws the
  circle, and a click on a face chooses a **colour** (the palette's, custom included), a **tool** (every one the
  window acts on) or a **width** (S / M / L) — or takes the face off — with the ring redrawn as the choice
  lands, so the ring is arranged by looking at it. The key that opens it is that page's own row.
- **There is no pen-button row.** On a PC a pen's buttons arrive as **keyboard keys**, mapped by its driver,
  so a button reaches the ring by pressing its key; a pen that sends a real barrel bit has that bit read and
  reported by the tablet probe, and the window gives it no job.
- **The dial is not part of it** (decision 2026-11-01). A turn still zooms at the cursor, its documented job in
  [`desktop-tablet.md`](desktop-tablet.md): the ring is a pick the pen is already making, and a second device for
  the same choice would be a second rule about what a notch means.

### 5. What the window says back

- **A side that refuses travel flashes.** A pan or a notch that runs into the page's edge is answered with a band of
  accent along that side, fading over about a quarter of a second; a shove flashes harder than a graze. The rule is
  the travel a clamp kept back (`sheet/EdgeBump.kt`), reported by every writer that can hit an edge — the hand's
  drag, the pen's own packets, and the wheel both while it steps and while it glides — and painted over the canvas
  by `EdgeBumpLayer`, so it never reaches the document. Mid-page nothing is drawn: rounding is not an edge.
- **Outside the page the pointer is the arrow.** A ring, a hand and a caret all promise something the paper can take;
  over the desk around it (`PageCanvasSheetInput.kt`) the pointer is the desktop's own arrow instead, so the cursor
  says what the next press will do before it is made.
- **Split view (`Ctrl+\`, `Ctrl+Shift+\`, `F6`, title bar left of `Find…`, `View ▸ Split view`).** Left | Right dual-pane workspace with independent per-pane `TabStrip`s, shared sidebar/inspector/status bar tracking the focused pane, clickable status-bar pane indicator, magnetic divider (`33/50/67%`, double-click reset, A1 menu), live mirroring sharing one `DesktopDocumentSession`, and automatic collapse to single view when closing a pane's last tab; see [document-session.md](document-session.md).
- **Focus mode (`Ctrl+Shift+F`, title bar left of `Find…`, `View ▸ Focus mode`).** Session-only and disabled on the entry screen: hides menu bar, toolbar, tabs, sidebar, and status bar (keeping both panes visible when split), entering full screen automatically by default. Windowed Focus mode keeps a slim `28 dp` `headerBand` caption strip so native `— □ ×` controls never collide. Both the **Main toolbar** and the draggable, collapsible `4 dp` **Focus deck** (`DesktopBarConfig.kt`, `DesktopBarCustomizer.kt`) are customizable in **Settings → Appearance & Layout → Customize bars** and offer right-click context menus (`DesktopBarRender.kt`), beside an optional bottom-right `28 dp` page/zoom micro-HUD (`DesktopFocusHud.kt`) and on-demand right-hand Inspector.
