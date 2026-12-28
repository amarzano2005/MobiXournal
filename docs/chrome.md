# The chrome: editor screen, rail and dock

> Read when you change the editor's layout, the rail or the toolbars, or a pop-up's material.
> For the task: [The words this guide uses](guide-glossary.md), and [what works on each shell](guide-limitations.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## Chrome (`ui/`): the editor screen

**Chrome (`ui/`).** `EditorScreen` is the one editor screen: a top bar (`EditorTopBar`) with undo/redo
icon buttons, a quick **Export PDF** button on wide windows (compact windows keep it in the overflow menu) and a one-tap **Save** button after it (Save
outermost, i.e. under the thumb), and a
- **☰ overflow menu** (`ToolbarMenu` Command Sheet, bottom-anchored on compact phones `< 600 dp` via `WindowChromePolicy` / `LocalChromeLayoutPolicy` and popover on tablets; compact phones also move Page list, Bookmarks, and Search into `Document`) holds a live document hero card (`documentFormatBadge`) with **Share**, **Document** (New, Open, **Save As**, Import PDF, **Export**, plus proactive **Free up space** when a `.mobix` has removable unused files), **Pen & View** (**Pen presets** with inline **Tune**, Finger drawing, Focus mode, Hide navigation bar, Keep screen on; presets, Hide navigation bar, and Keep screen on toggle in place), and a footer for **Split view** (highlighted in soft accent tint when active) and **Settings**.
- **Focus mode (`FocusMode.kt` / `DesktopFocusModePill.kt`):** Android keeps `DrawingSurfaceView` at a fixed `Surface` size while `AnimatedEditorTopBarHost` (`stableStatusBarsPadding()`) and `RailLane` slide via `chromeSlideSpring()` (`ChromeInsetsState.kt`, `ChromeInsetController`, Choreographer-coalesced `setChromeInsets` → `render()`) with deferred layout/draw reads (`FocusFloatingBar.kt`, `ReorderKit.kt`, `FloatingGlass.kt`) and cached GPU stand-ins (`inkCache`, `PdfPageCache.requestCachedOnly`, `ImageBackgroundCache.requestCachedOnly`). System bars hide via `WindowInsetsControllerCompat` (`systemBars()` in Focus mode, or `navigationBars()` alone when `AppSettings.hideNavigationBar` is enabled); `FocusModeEffect` watches inset visibility and hides revealed edge bars at once (bounded retries), and shows an **Exit focus** pill (`displayCutoutPadding`) and draggable `FocusFloatingBar.kt` (`3–10` slots, `FocusModeSection.kt` / `FocusBarCustomizeDialog.kt`, `FocusModeGuideDialog.kt`).
  On Windows, `Ctrl+Shift+F` (View menu or Settings ▸ Display & diagnostics) hides menu bar, toolbar, tabs, sidebar, and status bar behind `DesktopFocusModePill`, with `Esc` exiting.
  **Keep screen on**, the switch beside it, sets `View.keepScreenOn` for the session so the display does not sleep mid-sentence — the only always-on an app can ask for, because the display's own Always-on Display is a system setting. It spends battery, so it is not persisted and starts off on every launch, and the window has no equivalent because it never sleeps by itself.
- **Home ↔ Editor (`DocumentArea.kt`):** symmetric two-phase crossfade on `chromeSlideSpring()` separated by a theme-background veil (`entryReveal`), with `withFrameNanos` mount yield and deferred Home disk persistence.
- **Sidebar, Split View & Settings:** `DocumentNavigationPanel.kt` and `SplitLayout.kt` animate on one shared critically-damped `splitTransitionSpring()` (`ChromeInsetsState.kt`, `splitProgress`) purely in layout/draw phases (`Modifier.layout`, `graphicsLayer`, draw-phase `bandClosingEdge`/`frameClosingEdge`, zero per-frame recomposition or synchronous `SurfaceView.paint()` calls), and `SettingsScreen.kt` uses single-tree deferred `SettingsTransitionHost` (`SettingsScrollViewport.kt`, `0 ms` instant swap). Both panes use GPU stand-ins during the spring (`Pane0StandInSnapshot` + cached `SplitPaneStandIn` bitmap) while a single background Choreographer `render()` refits Pane 0 on frame 1; `SplitTabRow` (`38 dp`, `TAB_STRIP_HEIGHT`) reuses the full-view `TabChip` + circular `AddTabButton` style across the usable workspace width.
- **Toolbars:** `SideToolbar` provides core drawing slots; `TopBarToolsRow` holds geometric figures and STEM tools.

There is **one layout**, and each bar has one job. The Main Toolbar is the vertical docked capsule
(Left or Right, per `ToolbarPosition`) of **writing tools only**: pen, highlighter, eraser, pan, select,
text/pictures, vertical space, and the colour & size, layers and pages panels — **pages** (`ToolbarPagesPopup.kt`) leading with a unified **Page setup** hero row onto the divider-free `PageSetupDialog` (open left preview stage with `ChromeGlyph.LOOP`, `mm | in | pt` toggle, 5 preset paper tints plus `+` custom tint, format and `W ⇄ H`, tinted paper tiles, `1..10 mm` + `Custom…` rule spacing chips dimmed on `plain`, **Templates** with Cornell `+ Layer` buffered until **Apply**, and footer **Use defaults** / **Save as default** beside **Cancel** / **Apply**), followed by compact navigation, add/remove, and quick-size controls. The Secondary Toolbar is the one home of the **STEM tools** (figures,
function graph, table, circuits, logic, guides), because a rail slot for them was the same
button twice on one screen; audio and playback live on the audio capsule, shape recognition is a toggle.

The rail's edge is not a placement menu but the **handedness** answer: a right hand writes from the left,
so `ToolbarPosition.LEFT` is the default and `RIGHT` is its mirror — and those are the two values it has,
because the `TOP`/`BOTTOM` centre dockings were retired (2026-10-13: the header owns the top band, so a
centre docking could only be drawn as a second bar over the page).
First launch asks it as **which hand writes**, each answer carrying a miniature of the editor with the rail
on the edge that hand implies, and the settings picker later offers the two edges under **Settings →
Interface → Toolbar**. A stored or imported `TOP`/`BOTTOM` ages into `LEFT` in the readers
(`AppSettings.load`, `AppSettingsBackup.fromNode`), so an install from that era still opens with a rail it
can place. The tour that asks it is owned by [`stylus.md`](stylus.md#first-launch-onboarding).

The chrome never sits **on** the page: the header (top bar plus its tabs row) and the rail's lane each
take a band of their own and the canvas takes what is left, so the whole visible page stays writable —
see [the frame around the page](#the-frame-around-the-page-the-chromes-bands-and-the-canvass-rest). The **desktop window** is the one shell whose tool strips float
instead (2026-10-26): a cursor says what is about to be touched — `docs/interface-contract.md` owns it.

`orderedTopBarItems` places a slot the saved order doesn't name (one added since that order was written) at its **factory
position** — just ahead of the next factory item the order does name — rather than appending it past
everything the user arranged, which is what would otherwise park a new button at the wrong end of an
existing install's row.
The element selection's action bar floats beside the selection itself (see [`selection.md`](selection.md#selecting-objects-render)).

## The rail's Colour & size slot

The rail also carries the **Colour & size slot** (`ColorSizeRailSlot`, `ui/ColorSizeRailSlot.kt`) — the
one rail slot that is not a button opening a menu: its main surface *is* the control. It is a vertical
stack of `AppSettings.FAVORITE_COUNT` (3) favourite-colour dots, one tap away, with a **chevron** beside
them onto the full **Colour & size** pop-up (`ColorSizePopup`: palette, tip sizes, line style). That
chevron is where the *separate* Colour & size rail position went — the two slots were one errand, and
retiring `color` (`PANEL_RAIL_ITEMS` no longer names it, and a saved order naming it is dropped) gave
the rail a position back while the richer pop-up stayed one tap away. `favoriteToolFor` decides whose
terna the dots draw — the highlighter's while the highlighter
is live, the pen's otherwise (a non-inking tool such as the eraser offers the pen's rather than an empty
strip) — so the pen and the highlighter keep **separate** favourite colours, exactly as they already keep
separate colour fields, while the slot never holds two ternas. The slot measures exactly **one slot**
(`LocalRailSlotSize`), so it cannot cost the rail the tools it shows at a glance: the dots take 52% of
its width as a column of three cells, each `slot / 3` tall with the dot inset 2dp inside it — the cell
is the *touch target* while the feedback drawn on it is clipped to `DotCellShape`, a **true circle
centred in the cell** (not `CircleShape`, which would inscribe an oval in a cell wider than it is tall),
so a tap's ripple and a hovering stylus' state layer light up the dot rather than a grey box around it —
and a
centred **square** chevron button of 40% of the slot sits beside them across a 4dp gap — a square
button rather than a full-height strip, because a strip as tall as the slot and only as wide as a
glyph reads as empty space with an arrow in it and puts a target where the hand expects none. A tap goes through `pickFavoriteColor`, which writes the colour into
the **owning tool's** slot (`AppSettings.lastColor` for the pen, `highlighterColor` for the highlighter —
the same write the Colour & size pop-up makes) and applies it to the active canvas stroke directly without switching
the active tool away (so drawing tools like line, rectangle, or eraser keep their tool without reverting to the pen). A long-press opens the palette over that dot and rewrites it
(`assignFavorite`). `sanitizeFavorites` pads a short, long or corrupt pref to exactly three opaque,
distinct colours — the row is a fixed three, so "three" is a shape the slot depends on, not a
preference — and `AppSettingsBackup` carries both lists verbatim. The factory sets are
`DEFAULT_PEN_FAVORITES` = **black, red, green** and `DEFAULT_HIGHLIGHTER_FAVORITES` = **yellow, green,
blue**. Both ternas are edited side by side under **Settings → Drawing → Colors**
(`ColorsSection.FavoritesEditor`), where seeing them together *is* the point; the rail draws one at a
time.

## The secondary toolbar's rule

The top bar's dock carries the **tool preview** at the end nearest the rail and the figures after it, and a
**hairline** divides the two (`TopBarToolDivider`, `ui/TopBarRule.kt`): the preview says what the pen *is*,
the figures say what it can be asked to draw, and at the dock's plain slot gap the preview stopped reading
as a read-out among choices. It is the rail's separator turned upright — `ModernTheme.hairlineBorder`, one
dp, half a slot tall, with the dock's 6 dp of air on each side — so both toolbars divide an errand with the
same line, and it stands at whichever end the preview takes (leading on a left-docked rail, trailing on a
right-docked one).

On compact Android windows the page-list entry stays accessible alongside bookmarks and Search inside the Command Sheet. **Page list** and the **bookmark ribbon** share `NavigationCapsule` (`ui/PageListPanel.kt`) as naked `36 dp` header icon buttons directly on the band — each half keeps its own accessible name (`Page list`, `Bookmarks`) and **wears the accent and `primaryContainer` plate while its lane is open**, with no press ripple beside that accent.

The two halves open an inline **Pages / Bookmarks** lane with matching tab marks and a **Manage pages** gear (`ChromeGlyph.PAGE_RANGE`) between the tabs and close. Back cancels an edit before closing; tablets keep the list beside the canvas while compact windows return to the page after a jump ([pdf.md](pdf.md#pdf-contents-the-outline)).

## Rail sizing: fit on screen, never enlarge

**The rail never enlarges its slots.** `ToolbarShell` (`ui/SideToolbar.kt`) measures its settled height via
`onSizeChanged` (ignoring transient animation frames so neither Focus mode nor split view triggers per-frame
subcomposition) and hands the visible slot count to `railContentScale` (`ui/RailSizing.kt`): when all slots
fit at their design size it returns `1.0f`, and when vertical height tightens (such as when the split-view
tab row opens) it shrinks slots proportionally down to `RAIL_MIN_SCALE` (`0.80f`) so every visible slot stays
on screen at first glance instead of growing or pushing the pinned navigation slots behind a scroll. Any
remaining overflow on very short screens stays cleanly scrollable. The shell publishes the scale as
`LocalRailSlotSize` and applies it to the slot gaps while keeping the column's outer padding constant.

The rail carries no **zoom** slot: a page is zoomed by pinching it, the canvas's zoom badge prints the
factor (`zoomLabel`, `ui/PageCounter.kt`) and taps back to 100%, and a permanent button that only
reopened a percentage read-out cost a slot every other tool needed more. A saved rail order naming
`zoom` is dropped like any other retired id (`RailItemsTest`).

## Chrome styling: the Material 3 floating dock

Chrome styling is one design, with no switch: the Material 3 floating dock.
- The Main Toolbar fill is translucent (`rememberToolbarColor()` at 88% alpha) with a 1dp hairline at 25% alpha, and it carries **no STEM section**: the f(x)/Geometry/Table/Circuit shortcuts and the figures live in the Secondary Toolbar, their one home (see the layout note at the top of this page). The slot list is pinned by `RailItemsTest`.
- The Main Toolbar (`SideToolbarModernWidth` = 52dp, `railCapsuleWidthDp`) stands inside its `64dp` `railLaneWidthDp` lane as a docked column (`10.dp` squircle slots, no nested glass capsule), compositing `glassColor` over `rememberChromeColor()` and meeting the header cleanly at a square inner junction (no corner fillet, with `frameClosingEdge` aligned via `roundToPx()` and a radial corner join into `bandSideEdge`). Both `SideToolbar` (`railOrder`) and `TopBarToolsRow` (`topBarOrder`) support user-editable dividers (`div_1`, `div_2`, … in **Settings → Appearance & Toolbars**; factory Row 2 seeds 4 family dividers).
- The header (`EditorTopBar` + `EditorHeaderRows.kt`) spans two borderless rows inside one `Surface`: in single-pane mode **Row 1** (`HEADER_DOC_ROW_HEIGHT` = 44dp) hosts `TabStrip` and naked right glyphs (`Sidebar`, `Search` via `EditorSearchControls.kt` | `Undo`, `Redo` | `Quick Export PDF`, `Save`, `☰`) separated by `TopBarToolDivider` dots and **Row 2** (`HEADER_TOOLS_ROW_HEIGHT` = 46dp) places `StandaloneToolIndicator` (`INDICATOR_AS_DOCK_CAP = false`) beside `TopBarToolsRow` (`40.dp`, collapsing into 7 families via `CompactTopBarGrouping`) and `AudioMiniCapsule`. Entering split view glides those rows into one unified 46dp bar above the `38.dp` workspace-aligned `SplitTabRow` (`84.dp` total). Liquid Glass capsules remain reserved for floating overlays (`FocusFloatingBar`, `CompactViewportPill`, selection/inspector bars, and `ToolbarMenu`).
Each rail button owns its own `DropdownMenu`, so the pop-up
is anchored to that button (opening to the right of the rail) rather than filling the screen. Every
one of those menus — the rail's, the dock's, the views'/pages'/layers' panels and the ☰ overflow —
is built by `ToolbarMenu` (`ToolbarPopup.kt`), the app's **one menu
material**: the frosted glass the bars paint with its see-through turned down
(`rememberFloatingSurfaceColor()`, the `floatingPanelAlpha` token at 0.88 for action bars `FloatingSurface`, badges, hand-rolled dialogs and transfer overlays; `rememberPopupPanelColor()` at 0.93 for editor `ToolbarMenu` popups and the Command Sheet, with `ToolbarPopupPositionProvider` clearing `retainedPlacement` after modal resume; and 0.90 for `FloatingDialog` over its modal scrim, with `RenameDialog` clearing focus and hiding the IME on `ImeAction.Done` or cancel), the same inline content transitions (`SmoothExpandVisibility`, `smoothSectionTransform`, and leaf-only `smoothContainerSize()` in `FloatingGlass.kt`, shared across the Command Sheet, `PlotGraphDialog`, `DocumentNavigationPanel`, and `SettingsScreen`, including compact-start expandable options such as Shade integral and Insert analysis in `PlotGraphDialog`), the same lit
hairline (`floatingRim`, one implementation for all of them), and the same corner (`panelCornerRadiusDp`, which `AppShapes.extraLarge` hands Material's
own `AlertDialog`s too, so a dialog and a menu cannot turn at two radii)
and `surfaceTint` pinned to it (M3 paints the
menu's 3dp `ContainerElevation` as a tint wash, which otherwise lands it a step off the bar) and the
dock's 20dp corner in place of M3's 4dp `Shapes.extraSmall`, since neither the fill nor the corner is
a parameter `DropdownMenu` exposes in 1.2.1 — the ambient theme is the only lever, and the override
stays inside the menu's own scope. On top of that material the menu wears a **lit rim**: a 1dp
hairline drawn after the panel in a vertical gradient of the surface's own ink (bright along the top
edge, faint along the bottom), so a pop-up reads as a panel lying above the bar it hangs from rather
than dissolving into the same grey. A raised shadow is deliberately not the cue — the pop-up's window
is no larger than the panel, so an elevated menu paints its blur *inside* its own top edge and clips
away at the sides (both measured on the emulator). The panel therefore carries **no** cast elevation at all — the rim is its entire edge, which is the window's own recipe. A **settings card** is the same material one step less see-through (`ModernTheme.settingsPanel`, 0.97): a settings surface is read rather than glanced at, so the sheet's ink must not come up through its rows, and there too the rim is the edge. `ToolbarMenuGuardTest` fails the build if any other
source file calls `DropdownMenu(`, which is what keeps a new pop-up from quietly bringing the paler,
squarer panel back. The
rail's head is **one slot per tool group** (`ToolGroups.kt`): `TOOL_GROUPS` partitions every
`EditorTool` into named groups (pen · highlighter · eraser · line · rectangle · shape · pan · select ·
insert · vspace · play). **Line** and **Rectangle** are one-tool groups of their own; every other
figure shares the **shape** group, faced by default with the ellipse (the circle). `ToolGroupButton`
renders each as a single button faced with that group's current tool — a tap activates that tool, and
tapping the slot **again** once it is the live tool opens a `DropdownMenu` over the group's members (a
long-press opens it too, but is no longer required). `ToolGroupPicker` (`ToolbarPopup.kt`, shared with
the modern top bar's compact slots) lays those members out as **rows of compact icon-and-label
buttons** rather than one full-width row each, with related tools sharing a row: a group declares its
grouping in `ToolGroup.pickerLayout` and `pickerRows()` resolves it against the members actually shown
(so the diode family, the two transistors and the two sources sit together, each inverted logic gate
beside its twin, and any member a layout doesn't name still wraps three to a row rather than going
missing; a family that declares no grouping at all, like the top bar's Shapes, keeps its own order). The two
figures that ship in several geometric **kinds** rather than a group — the triangle and the trapezoid,
whose secondary-toolbar buttons carry a variant submenu — get the same row treatment from
`ToolVariantPicker` (`ToolbarPopup.kt`), which lays the kinds out through the pure `variantRows()`
two to a row: the live kind is tinted, and the kind that has a dialog behind it (the scalene, whose
angles are configurable) keeps its pencil so picking it and opening that dialog stays one gesture.
Every button is a radio item and the slot's live member is tinted in the primary container colour — the same
"this one is on" language as the rail — so the picker reads as one setting with several choices. A tool slot with a menu wears a small **chevron in its bottom-right corner**
(`BoxScope.MenuChevron`, `ToolbarPopup.kt`, drawn by `ToolGroupButton`), so a slot can be re-faced at a glance; the panel
pop-ups (`ToolbarPopupButton`) do **not** wear it — they each open a panel, not a menu of
alternatives. The **Image** slot is one of those panel-style buttons: a tap opens its menu at once and
selects no tool. Its menu is a two-cell icon grid in the same `ToolbarMenu` popup as the Select and
Text pickers (opening below the slot): **Gallery** first and **Camera** second, built from the shared
`PickerGridCell` with the shared `ChromeGlyph.GALLERY` and `ChromeGlyph.CAMERA` glyphs. Tapping
either cell opens that source at once (camera permission only when Camera is tapped). The returned
image is normalised off the UI thread, inserted centred on the page and preselected with the Select
tool for immediate resizing or moving. The **insert** group keeps its id for the rail order, though
the slot only disambiguates the photo source; a page tap with the Image placement tool active still
opens the gallery there. Text authoring lives in its own sibling **text** group. A pick writes `AppSettings.toolGroupSelections` (a `groupId → EditorTool` map, encoded as `group:TOOL` pairs in
one pref, so slots survive a restart) and activates the tool in the same gesture. `selected()` and
`decodeToolGroupSelections()` both drop non-member entries, so a stale pref degrades to the group's
first tool rather than facing a slot at a tool that has since moved. `startingTool()` resolves the
opening tool as `defaultTool`'s **group selection**, so the rail's face and the live tool agree on
launch. The figure set includes all geometric figures (`FIGURE_TOOLS` in `ToolGroups.kt`, including simple line and rectangle), with **no square of its own** — the rectangle draws one, so the square button was one shape offered twice and is a stored name this build no longer offers (`EditorTool.SQUARE` stays for old prefs). The two **regular polygons** are one slot, **Polygons**: the slot wears the family's irregular polygon and its own menu is the side count (three to twelve, each answer drawn as the polygon of its count), so a shape that only differs by its side count does not take a second rail column; the chemistry palette is gone from the shell entirely, and its bond tools with it: `EditorTool` and `ShapeKind` no longer carry a bond order or a benzene ring, `ChemShapes` is deleted, and a stored name for one decodes to nothing — the answer a face this build has no tool for already gets. `orderedShapeTools()` reads
`AppSettings.shapeOrder` (tool names, encoded like the rail ids). Its order and `shapeHidden` are edited **once**, in the Secondary Toolbar list in **Appearance & Toolbars** (`ReorderableRowList`), which writes both lists so visibility stays in sync with the secondary top bar and the Shapes submenu (`visibleTopBarItems` filters items hidden in either `topBarHidden` or `shapeHidden`) — the **Figures** section no longer repeats that list. The Figures section owns only the **default figure size**
(`AppSettings.defaultShapeSlot`, an index into `penWidths`). That default exists because a figure is
drawn at its set width with no pressure while the pen thins with pressure, so with pressure on a
figure reads thicker than a light pen stroke — the slot is the knob that closes the gap without
leaving the desktop's width semantics. The line **style** (Solid/Dashed/Dash-dot/Dotted) lives
only in the Colour & size pop-up — the separate **Style** rail slot was
removed — so a dashed pen is one tap away as in the desktop's pen options. The
pop-up itself is deliberately compact: one **horizontally scrolling** row of swatches
(`ColorPaletteRows(compact = true)`, ending in `[Eyedropper]` and `[+]` after a breathing gap — no dividers; long-press any swatch to edit or remove — opening the unified **Pick colour** dialog with rainbow hue bar, Old/New preview, `"Pick from page"`, and `"Save to palette"`; the row measures to its swatches and scrolls only past the cap so height stays constant),
the three tip sizes as one bar of small boxes (`WidthSlotBar`) and line style as one row of chips
(`LineStyleChips`). **Which positions the rail shows, and in what order**, is data too
(`RailItems.kt`):
`RAIL_ITEMS` names every position — every writing tool group plus the Colour/Layers/Zoom/Pages
panels — in an explicit factory order
(`FACTORY_RAIL_ORDER`): the drawing tools reached for most first (pen, highlighter, colour & size,
eraser), then the rest of the tools and panels, with the page-level panels trailing the rail
(audio, play object, shape recognition, guides and STEM slots live elsewhere). `SideToolbar` renders
`visibleRailItems(railOrder, railHidden)`. The Toolbar settings section edits those two prefs
(`AppSettings.railOrder`, a comma-separated id list, and `railHidden`, the same encoding for the
switched-off ids); a row is reordered by **long-press drag** (`detectDragGesturesAfterLongPress`),
which steps `moveRailItem()` one place each time the finger crosses a row height, so the list
reshuffles live. The in-flight order is held in the section's own `draggedOrder` state because
several steps can land inside one frame, before `onChange` has recomposed `settings`. **Pages** and **layers** are **pinned**: they are the rail's navigation rather than a tool, so they always stand at its foot, under one hairline rule, and neither the saved order nor `railHidden` can move, hide or list them — the **Toolbar** settings section no longer offers a handle or a switch for them (`PINNED_RAIL_IDS`, `railSections`). `orderedRailItems()` **appends** any id the saved order omits in factory order, so
a position added in a later release still appears for an existing install, and `decodeRailIds()`
drops ids that no longer exist. The tools are UI-level
`EditorTool`s (Hand is view-only pan and Text/Image/LaTeX are placement modes, none a document tool,
so `EditorScreen.applyTool` maps them to the surface's `handMode` / `placeKind` and maps the three
drawing tools to the document `Tool`). The **Pages** pop-up is a page navigator: `Page N / M` with
◀ / ▶ to jump to the previous/next page (`goToPage` scrolls the stack; the surface reports the page
under the viewport centre via `onCurrentPageChanged`), plus Add / Remove page and the sheet's own two
questions. Bookmarks open directly from the top bar; [pdf.md](pdf.md) owns their navigation and storage.
A **right-edge scroll
thumb** (`ScrollThumb.kt`, overlaid on the canvas in a `Box` sibling of the `AndroidView`) gives
PDF-style fast paging: the surface reports its vertical scroll geometry via
`onScrollChanged(scrollY, totalHeightPx, viewportPx)` (all content px, already zoom-scaled), the thumb
sizes/positions itself from that ratio and **dragging it** drives `DrawingSurfaceView.scrollToY`. The
touch target is only the thumb *band* (a small region tracking the scroll position), not the full
right edge, so a stylus can still draw over the page's right margin everywhere but the thumb; the
thumb is a **2dp neutral-grey capsule** (`rememberScrollThumbColor`, the theme's secondary ink
rather than the accent blue) sitting **flush against the pane's edge**, faint when idle, brightening
after a scroll and brightest while dragged, with a page-number bubble beside it. Nothing is drawn
*in* the bar — no grip bulge, no inset — so it reads as a hairline at the sheet's edge rather than a
control lying on the page, and it never covers a line of the ruling; it is pure navigation, with no
`.xopp` state, so nothing round-trips.

The Settings shell, its search and the prefs behind them are [chrome-settings.md](chrome-settings.md)'s.

## The frame around the page: the chrome's bands, and the canvas's rest

**The chrome is laid out beside the page, never on it**: the header band and the rail's lane are rows of
the layout, and the canvas (`DrawingSurfaceView`) is handed what is left. `EditorScreen` is a `Column`
(header first, `EditorBody` in the weight that remains); `EditorBody` is a `Row` of the rail's lane
(exactly `SideToolbarModernTotalWidth`, the edge `AppSettings.toolbarPosition` names) and the canvas. The
**document tabs** sit in Row 1 (`TabStrip`) in single-pane mode, and transition to a `38dp` workspace-aligned strip (`SplitTabRow`, `TAB_STRIP_HEIGHT`) directly above both canvases when **split view** is active (`TAB_STRIP_LEAD_IN` = 8dp, reusing the full-view `TabChip` + circular `AddTabButton` without `1`/`2` badges: focused pane keeps the `primary` accent border and `+` tint, unfocused uses the hairline border and muted tint). Both `SplitTabRow` and `SplitLayout` partition the usable workspace width excluding rail and sidebar via `splitPaneSpans` and a clean `6dp` open gap (`SPLIT_HANDLE_WIDTH`, [data-path.md](data-path.md)).

**The split's divider is a clean `6dp` open gap, not a bar.** No full-height rule sits between the sheets; a delicate **floating pill grip** (`5×38dp` idle, `7×50dp` active with a `2×18dp` accent core, `28×84dp` invisible touch target) floats inside the desk gap. Dragging shows a live `SplitRatioHud` and snaps magnetically at thirds and `50/50`; tapping opens `SplitGripPopover` (`33 / 67`, `50 / 50`, `67 / 33`, `Swap panes`, `Exit split view`). Each pane displays one compact horizontal **`CompactViewportPill`** (`1 / 1 · 100%`) at the corner opposite the rail.

**The sheet starts on the frame's edge.** `PageStacker` begins the first row at zero and the gap separates
pages — it is not a margin around the document — so no strip of desk runs between the header's closing edge
and the paper. The lane's edge and the header's are one corner: the header's segment is inset by the lane's
width and the lane fades that edge down its canvas side ([interface-contract.md](interface-contract.md),
the Band row).

**The desk, and why no band floats.** `EditorScreen`'s `Scaffold` takes `rememberChromeColor()` (the scheme's
`background`, the colour the canvas paints around a page), so the header, the lane and the bottom band read as
one surface with the page lying on it. Whatever the chrome occupies the canvas does not: a bar floating *on*
the page hides the ink under it and swallows the stylus, on the strip a hand reaches first. The rule and its
carve-out are [ui-modernization.md](ui-modernization.md#core-design-principles)'s: *bands never lie on the
page; transient surfaces may*.

**The canvas is the screen.** The document runs edge to edge under both system bars: `MainActivity` takes the
window out of the system's insets (`setDecorFitsSystemWindows(false)` + `enableEdgeToEdge`) and every
system-bar colour it sets — and that `XoppTheme` sets — is **transparent**, so only the bars' own contents
draw over the page's edges. `XoppTheme`'s `SideEffect` now only *chooses the icon contrast*
(`isAppearanceLightStatusBars` / `…NavigationBars`): the app has no colour of its own in the system bars,
only icons. The split is not theoretical — a while ago `XoppTheme` painted both bars while `MainActivity` set
them transparent, and an opaque `navigationBarColor` is drawn by the framework *above* the window (measured
as a hard-edged `#FAF8FF` band), so the page stopped 64px short of the bottom edge.

**One header, one slab — and no line through it.** The bar and the tabs row are the two rows of *one*
surface, and nothing is drawn along the header's edges or between its rows: the slab's own colour and the
`4dp` shade it draws *inside* its bottom edge are the whole of its edge. It used to wear a `BorderStroke` rim
**and** a hairline inside itself (`Modifier.topHairline`), which on the true-black dark scheme read as three
grey rules across the window; both went on request (2026-10-13). The rows are `HEADER_DOC_ROW_HEIGHT` (44dp, `ui/EditorHeaderRows.kt`), padded by `statusBarsPadding()`, and `HEADER_TOOLS_ROW_HEIGHT` (46dp), so the rail lane starts cleanly at the inner corner fillet.

## A saved toolbar order is not a stale one

`AppSettings.topBarOrder`'s *default* is `DEFAULT_TOP_BAR_ORDER`, and `orderedTopBarItems()` puts any slot
the saved order doesn't name at its **factory position** (above). The other half is a slot that *moved*: the
whole settings object is written on any save, so an install whose row was never touched carries a full copy of the factory list **as it was then**, and a saved order deliberately wins. `migrateTopBarOrder()` is the
one-shot repair: an order still equal to an old factory list (`LEGACY_TOP_BAR_ORDERS`) is refreshed once behind
the `top_bar_order_migrated_v2` flag, while a hand-arranged row is never rewritten.

## Starting with nothing open

The window **is** the entry screen whenever **no pane on screen** has a tab — no header, no tab strip and
so the block centres in the whole window instead of in what a bar left over. A **half** of a split with no
document is not that state: the other half is open, so the workspace stays, and the empty half draws the
entry screen itself (`PaneEntry`) — its lane keeps its badge and its `+`, so a notebook closed out of the
split comes back in from there. The recents grid sizes its cards to the width it is given: the doors are
*New sheet*, *Open…* and the notebooks opened lately as cards whose face is their first page — and a run
closed **in split view** is one card naming both halves — its top-left corner wearing one capsule: restore
mark, hairline, split glyph — because what it reopens is a workspace, while any **other** tab of either half keeps its own card instead of vanishing behind it. Three cards to a line when the width is there and one when it is not. It is the PC window's
screen, whose design [`desktop-ui-layout.md`](desktop-ui-layout.md) owns: same tokens, no rim, no fill.

Closing the last tab leaves the pane **empty** rather than opening a blank document — that is what makes
"nothing open" a state at all — except in split view, where the half closes into a clean sheet instead. Each
card carries a red `×` on its corner that takes it out of the recents, and the session the last run left open is
offered here rather than reopened at launch ([`document-session.md`](document-session.md) owns that offer). Faces are written at open, so the screen reads a PNG (`EntryPreviews`), and the list holds six, de-duplicated by URI.

The two states **hand the window over** rather than swap in place: whichever surface arrives grows in from
94 % on the app's spring and fades over 160 ms, so opening a notebook reads as a page landing on the desk
and closing the last tab lands back on the entry screen instead of cutting to it (`DocumentArea`). Only the
arriving surface is animated — the one leaving is drawn from live state, and a closed document has nothing
left to paint.

**A live slot wears its plate.** The tool in play is marked twice: its slot fills with `primaryContainer`
and its glyph turns `primary` — in the Secondary Toolbar's compact slots and on the rail alike. The rail's
panel slots (Pages, Layers) take the rail's slot shape rather than a circle, so a pressed panel has the
shape a pressed pen does.

## Inline text editing and the floating formatting bar
On Android, tapping with the Text tool, double-tapping a text box in Select mode, or tapping **Edit** on a
selected text box opens an on-canvas `InlineTextBoxOverlay` (`ui/InlineTextEditor.kt`) with double-tap and long-press word selection, two non-overlapping selection handles (`ui/InlineTextSelectionHandles.kt`), `StaticLayout`-matched placement, and `InlineTextHandles` (`ui/InlineTextHandles.kt`) — corner/edge resize handles plus a top **Move** pill (`ChromeGlyph.MOVE`) with edge drag-to-scroll. A frosted-glass `TextFloatingBar` (`ui/TextFloatingBar.kt`) rides above `WindowInsets.ime` with animated popups for font, ink/highlight colour (selecting the active or fallback swatch), `B`/`I`/`U`/`S`, list, align, and **Done**.
