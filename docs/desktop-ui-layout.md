# The desktop window's layout: panes, strips and shortcuts

> Read when laying out the `desktop/` window — its bands, its sidebar, where the tool strips sit, and
> which key does what. The module's own inventory is [desktop-workstation.md](desktop-workstation.md)'s;
> the window's Settings surface is [desktop-settings.md](desktop-settings.md)'s.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md), [Which format your notebook is in](guide-formats-and-conversion.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## Desktop workstation UI architecture (Windows 11)

On desktop workstations paired with keyboards and graphics tablets (see [desktop-workstation.md](desktop-workstation.md)),
scaling a mobile touch interface up produces clumsy, oversized controls. The window is therefore a
**workstation layout** (inspired by Figma, VS Code and Blender) built from the same material as the tablet's:

```text
┌───────────────────────────────────────────────────────────────────────────────────────┐
│ File  Edit  View  Page  Help                                      [↶][↷] [Find Ctrl+F]│  menu bar (24 dp)
├───────────────────────────────────────────────────────────────────────────────────────┤
│ [▤] [Notebook 1 ● ×] [Notebook 2 ×] [+]                                               │  tab bar (40 dp)
├───────────────────────────────────────────────────────────────────────────────────────┤
│ Pen | ● ● ● ● ●  • S  • M  • L  | — Solid                                        [🎙] │  contextual bar (36 dp)
├──┬─────────┬──────────────────────────────────────────────────────────────────────────┤
│  │ Sidebar │                                CANVAS                                    │
│  │ P│L│O   │                          (floating Find Ctrl+F)                          │
├──┴─────────┴──────────────────────────────────────────────────────────────────────────┤
│ Page 1 / 6    100%    fit width                            Saved   notebook.mobix     │  status bar (24 dp)
└───────────────────────────────────────────────────────────────────────────────────────┘
```

### 1. Window layout & workspace panes
- **Classic menu bar, 24 dp** (`DesktopMenuBar.kt`, `DesktopMenuBarModel.kt`): sits directly above the tab bar on the outer frame tone (`DesktopTheme.glass`, no bottom divider), offering **File / Edit / View / Page / Help** dropdowns via clamped `GlassPopup` (`MenuSurface`) reusing `MenuRow` / `MenuDivider` / `MenuMetrics`. Dropdowns open on pointer **press**, hover-switching avoids closing on immediate click, mouse hover syncs with keyboard `highlightedItem`, and outside canvas presses disarm an armed bar. Right-aligned compact **Undo / Redo** and **Find Ctrl+F** trigger the floating in-canvas find bar. `F10` / isolated `Alt` tap arms the bar; `Alt+F / Alt+V / Alt+P` remain conflict-free fallbacks after `ShortcutTable`.
- **Tab bar / header band, 40 dp** (`Header.kt`, `TabStrip.kt`): lifted tonal surface (`DesktopTheme.headerBand`) carrying only the **Sidebar toggle** (`Ctrl+B`), pure document tabs (active tab elevated on `DesktopTheme.tabActive` with a **2 dp bottom accent bar**, resting tabs borderless until hover, single-edge right-click opening `TabContextMenu.kt`), `+`, and a save spinner when actively writing.
- **Contextual property bar, 36 dp** (`ContextualPropertyBar.kt`): lifted surface (`DesktopTheme.propBar`) showing only the controls for the active tool (ink swatches/widths/line style for Pen/Highlighter, modes for Eraser/Select/Text, all 9 Shapes, all 6 STEM/Living tools, Guides, Hand zoom presets) plus conditional audio recording/playback controls on the right.
- **Slim primary tool rail, 40 dp** (`ToolRail` with `primaryOnly = true` in `PageWorkspace`): collapses Shapes and STEM into 10 calm primary slots + Insert Image so every slot fits cleanly without vertical clipping on laptop heights, with a 2 dp outer accent marker on the active tool. (`ToolRibbon` and `StripPlacement.TOP` retain full customizable order.)
- **Collapsible unified sidebar (`Ctrl+B`)** (`PageSidebar.kt`, `PdfContentsSidebar.kt`): recessed tonal surface (`DesktopTheme.sidebarBand`, no wireframe edge divider) with a segmented **Pages / Layers / Outline** switch per tab, plus **Manage pages** (`ChromeGlyph.SWAP_VERT`) while **Pages** is active on multi-page documents. **Pages** holds thumbnails and search hits; **Layers** gives the full layer stack its own tab; **Outline** holds PDF bookmarks at full height with Add/Filter/Rename/Delete.
- **Quiet status bar, 24 dp** (`DesktopStatus.kt`): outer frame tone (`DesktopTheme.glass`, no top divider) showing page counter, clickable zoom (`Ctrl+1`), fit mode, `Saved / Unsaved changes`, and container/filename. Pen source, refresh rate, and frame time are hidden by default (`display.frameTime = false`).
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

**Starting with nothing open.** The window opens on an entry screen, not on a blank page and not on a notice:
**New sheet** drawn as the page it will be (the reader's own size and ruling, through the same painter the
page list uses), the **Open** command beside it, and the six notebooks opened lately as cards whose face is
their document's first page — one click reopens one (`EntryScreen.kt`). A notebook whose file has gone leaves
no card, opening the same one twice leaves one entry, and the list is `recent.files` in the settings file, so
a restart keeps it. Each card's **×**, on the paper's corner, forgets it. A document the last run left
**unsaved** is offered here too: its card comes first wearing the restore badge — which stays put when the
pointer arrives, because it marks where the card came from and not a control — and showing the page those
edits left, and **Restore last session** stands under *New sheet* — while *New sheet*, like the card's ×,
drops that offer instead of opening it. The cards are **surfaces of the window** — the 8 dp `surfaceShape`, the panel's own fill and one
hairline — not a picture floating in a halo: twenty-six concentric white rings around a thumbnail read as a
sticker rather than a lift, and they took 12 dp of the paper's own preview on every side. Hovering lifts the rim to `borderStrong` over one `hoverSlot` step. Each card's **×** appears only then, on the paper's
corner: a red badge on every card made the grid read as a row of errors. The commands are the window's one
`DesktopButton`, full width, so the stack has a single edge, and the heading and the empty sentence start
on the paper's edge with the grid. Below 976 dp the three columns become one and the block scrolls, so a
small window reaches its cards instead of clipping them. The block is **three columns** (the commands, the sheet to start, the recent grid) so
that a 3440 px desk is not three small objects in the middle of a hole. The same screen is what closing the last
tab returns to, and the swap is an **arrival** rather than a cut: whichever of the two owns the window
springs in from 94 % and fades over 160 ms (`ScreenEntrance`), so opening a notebook and closing the last
one both land instead of blink.

**The first run asks one question.** With no document open yet, a card asks what new documents are born
in — *MobiXournal (.mobix)* pre-picked, or *Xournal++ (.xopp)* — and **Start writing** settles it: the
answer lands where Settings → App & data edits it, and the card never returns (`FirstRunFormatDialog.kt`).
A stored format is not an answer, so an install older than the card is asked once too; opened notebooks
keep theirs, and Save As still switches.

**Desktop decisions (2026-10-21, updated 2026-11-19):**
- **The chrome uses the app's own flat opaque tones on a `#000000` true-black desk — not Mica.** Windows 11 Mica is excluded so wallpaper tint never drifts from the tablet; since 2026-11-19 (superseding 2026-10-25), desktop chrome uses opaque tones (`DESKTOP_BAND_DARK_RGB` `#141417` bands, `DESKTOP_SURFACE_DARK_RGB` panels/popups, `DESKTOP_CONTROL_DARK_RGB` controls) with no shadow and one hairline while Android retains frosted glass.
- **Tool placements ship as docked bands**: the 40 dp vertical rail (default, Left/Right) or 40 dp horizontal ribbon under the header are drawn beside the sheet, never overlapping it and never as a capsule in a lane; `stripPlacement` in settings holds the choice.
- **Contextual Word-style text ribbon (`TextFormattingRibbon`)**: when the Text tool or an inline `TextBoxHost` is active, a 40 dp docked formatting band opens above the canvas with searchable Font, Size, `B/I/U/S`, split Ink Color (8×5 matrix + Recent + `ColourPickerPanel`), split Highlight, alignment, lists, line spacing, Clear Formatting, and `Done` via `GlassPopup` flyouts (supporting pre-box defaults and cursor `typingStyle`), paired with a selection mini-toolbar, text-box handles on the outer edge of an 8 dp-padded frame (four corner squares, left/right/bottom `4 dp`-corner edge bars, and a centered top **Move** grip shown on hover or drag with `4 dp` corners, flush 20 dp above the frame, `ChromeGlyph.MOVE` and `DesktopTheme.handleLabel`), click-outside-to-finish, and `Ctrl+B/I/U/L/E/R/J` shortcuts.
- **Text-box drag cursors stay locked for the whole gesture**: from the press on a resize handle or the Move pill until release, the page root overrides descendant hover icons so that drag's cursor remains across the page even when the pointer leaves the handle.

**The shell as built (2026-10-22).** `desktop/` has the header, tab strip, sidebar, workspace, status bar
and both tool strips ([`desktop-workstation.md`](desktop-workstation.md) owns its inventory); from **this**
spoke it takes four rules, and the parity work of 2026-10-22 put them all in the window:

- **A band is chrome, a capsule is an object.** The header, status bar, sidebar, the inspector lane that
mirrors it across the canvas, and both strips take the opaque band tone and **no shadow**; the rail is 40 dp wide and the ribbon 40 dp tall, with 30 dp slots
standing straight in that fill (5 dp of air, 4 between them) — one material, one hairline
  — and a header command is a 28 dp icon in that band's row, the box the sidebar's page `×` and the lane's close also wear, so the two lanes' icon commands are that one measure. Separation is tone plus
  `Modifier.bandDivider`'s 1 dp hairline — a flat workstation has no lift to lose to eight-bit rounding. The
  ink is the shared tokens' (`interface-contract.md` §2 owns the colours). The native Windows caption is the
  system's again: `Window(title = …)` names the document in front and DWM paints that caption in the band's
  tone and the chrome ink, so Snap Layouts, the window menu and the taskbar preview keep their caption.
- **One icon set.** The tool glyphs come from `ToolGlyphCatalogue` (`mobix-core`), plain geometry on the
24-unit grid that the tablet turns into an `ImageVector` and the window draws into a `DrawScope`. Neither
shell keeps a set of its own — the tablet's deep circuit, gate, bond and variant vectors were transcribed
and deleted — so a picker row and a slot face cannot disagree; the picked slot is a 4 dp steel square.
The **chrome's** own pictures live in `ChromeGlyphCatalogue` — Material's path data, the selection bar's
marks and the add/close/eye included — and **both** shells read it, so two screens show one set.
- **Every surface answers the pointer**: a tab, a sidebar page, a layer row, a menu option and every tool
  slot light one step short of the picked fill on the 4 dp `controlShape` — one square, never a glyph capsule.
- **Motion matches the surface kind**: in-shell surfaces use `DesignTokens.GlassMotion` from shared tokens, whereas native popup windows open through `GlassPopup` immediately at full scale and opacity with no spring or fade (`GlassPopupGuardTest`, `interface-contract.md` §7); hover tooltips (`StripPill`) also land directly with the pointer.
- **The colours and corners are the tokens**: flat 28 dp tabs, the 8 dp popup corner, a 40 dp header, a 24 dp status bar, Inter with tabular figures, dark-first. `DesktopThemeTest` re-reads the JSON block above and `ChromeMaterialRenderTest` proves the fill and the rim as pixels.

Picking a colour writes it straight to the settings file (`ink.colour`, `ink.width`), and the palette is `palette.colours` through `PenPalette.sanitised`, so a hand-edited file cannot put a transparent colour, a duplicate or an empty palette in front of the picker. The row ends in the **editable custom slot** and the **add-colour** swatch, both opening the window's own colour panel (saturation/value square, hue slider, two-way `#RRGGBB` with a live preview, Set/Cancel) in the opaque popup surface rather than a Material dialog; an invalid hex keeps the last valid colour and leaves Set out of reach. The placement choice is persisted (`interface.toolPlacement`, Rail by default) and the strips appear once a document is open.

Everything the chrome does can also be done from the keyboard:

| Key | Action |
|---|---|
| `Ctrl + T`, `+` | open a document; a file already open activates its tab instead of opening twice |
| `Ctrl + W`, `×` | close the tab, activating its neighbour — asking first while it has unsaved edits |
| `Ctrl + F` | hand the band's always-on search field the keyboard, its results listed under the sidebar's layers — the menu's **Search** row runs the same command |
| `Ctrl + S` | save the active document back into the container it was opened as; unavailable while the file already holds it |
| `Ctrl + Shift + S` | Save As — one save window, whose **type box** chooses the container |
| `Ctrl + E` | export the active document as a PDF, asking where to put it |
| `Ctrl + Z` / `Ctrl + Shift + Z` | undo / redo the active tab's last command |
| `Ctrl + Tab` / `Ctrl + Shift + Tab` | next / previous document |
| `Ctrl + B`, `≡` | show or hide the sidebar |
| `Ctrl + ,` | open the window's Settings — a page of the window, not a card over the page |
| `Ctrl + =`, `Ctrl + NumPad +` | zoom in — see the layout note below |
| `Ctrl + -`, `Ctrl + NumPad -` | zoom out |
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

### 2. Tool placement on Desktop
The drawing and STEM tools are always on screen, in whichever strip the window's saved placement selects
(`toolPlacement` in its settings file; the Interface section will own the control):

- **Rail (default)**: one 40 dp band down an edge (`DESKTOP_RAIL_WIDTH_DP`), its hairline on the canvas
  side, which leaves the sheet its full height on 16:9 and 21:9 monitors.
- **Ribbon**: one 40 dp band under the header (`DESKTOP_RIBBON_HEIGHT_DP`), its hairline beneath it, for a
  window that is short or narrow.
- **Both**: the ribbon above the rail, each with its own slots.
- **Five families, four rules**: 30 dp slots on a 4 dp corner stand straight in that band, grouped as the
  ink (Pen, Highlighter, the erasers, the stroke settings), the page commands (Hand, Marquee/Lasso,
  Text/Formula, Vertical space, Insert image), the figures, the STEM elements and the guides, with a 24 dp
  hairline between the runs and a 3 dp thumb on the canvas edge when the strip overflows.
- **1-click STEM access**: `f(x)`, shapes, tables and circuits sit in the same strip as the inking tools,
  and so do the **plain figures** — Line, Arrow, Double arrow, Rectangle, Ellipse and Axes, one click
  each. Triangle, trapezoid and polygon open their **own menu** (four kinds, three kinds, 3–12 sides) and
  wear the answer they will draw, so a variant is never a second button.
- **Hover names the slot**: a pill shows the name and key (`Function plot [M]`) after 350 ms of rest.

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
