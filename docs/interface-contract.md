# Interface contract — what a new UI element must satisfy

> Read before adding **anything** to the interface: a tool slot, a header control, a band, a flyout, a
> dialog, a badge, a status readout. It holds for both shells — the Android editor and the `desktop/`
> window — because they draw one product with one material. A new element that breaks a rule here is a
> defect even if it looks fine on the machine it was written on.

This is a **prescriptive** document, not a description of what exists: the design system's numbers live in
[`ui-modernization.md`](ui-modernization.md) and `DesignTokens`, the layout in [`chrome.md`](chrome.md) — and, for the window, [`desktop-ui-layout.md`](desktop-ui-layout.md).
Where a rule below names a test, that test is the enforcement — a rule with no enforcement is either given
one in the same change or removed from this contract.

## 1. Material: three classes, no fourth

Every surface is one of three objects. Pick the class from what the element *does*, never from taste.

| Class | What it is | Recipe | Never |
|---|---|---|---|
| **Band** | chrome that borders the canvas — header, status bar, sidebar, a lane's dividing rule | the glass fill + **one 4 dp edge**, no rim; on the tablet the edge is drawn *inside* the band, on the window the band is an **opaque tone** and casts nothing | never lies over the page, never a shadow on the band beside it |
| **Capsule** | a truly floating bar or pill lying *over* the sheet — focus bar, selection bar, inspector, page/zoom badges (docked L-frame bars and header actions stay frameless inside their band) | the glass fill + its own 6 dp lift + the family's rim, inside a lane of **air** | never a second sheet of glass behind it |
| **Floating surface** | something shown over the page for a moment — menus, dialogs, toasts, badges | Android: glass at `floatingPanelAlpha` + rim at 20 dp corner; desktop: opaque `popupSurface` + 1 dp border at 4 dp corner (no cast elevation) | never an opaque Material card or a system `Toast` |
| **None** | the page's own content being authored — a stroke being drawn, a text box being typed | the document's own ink and face, in the document's own place | no fill, no rim, no padding |

- **One style, two shells.** A look is decided **once**, in `DesignTokens` (`mobix-core`), and lands on the tablet and the window in the same change: the glass, its alphas, each theme's rim pair, the desk, the ink trio, the steel and the corners are **read**, never re-declared. A shell that needs a different number says why in the token's own KDoc and here — the window's flat tones (`DESKTOP_BAND_*_RGB`, `DESKTOP_SURFACE_*_RGB`, `DESKTOP_CONTROL_*_RGB`) and its own corners. `ColorContractGuardTest` (`oneStyleTwoShellsTheLightMaterialIsReadFromTheTokens`) fails on a light-theme literal that should have been a token; `LightMaterialTest` and `DesktopThemeTest` hold the window's side.
- **Classic GTK3 desktop palette (updated 2026-12-27).** A desktop surface is an **opaque neutral tone**, never glass over the desk — 2-tier main window dark default:
  `headerBand`/`desk`/active tab `#222222`, unified `sidebarBand` & primary chrome for toolbars/tab strip/left sidebar/right inspector/status bar/dialogs/popups `#2E2E2E`, `bandAlt` dialog chrome `#252525`, raised `control` `#3A3A3A` with `#1B1B1B` outer border + `#4D4D4D` top bevel, recessed `panelField` `#212121`, `titleSearchBorder` `#525252`, steel-blue `accent` `#4A86D4`, `activeSlot` `#2F4666`, `#E6E6E6`/`#B5B5B5`/`#969696` inks, `#E2E2E2` glyph ink, `#FFFFFF` `onAccent`.
  Full Classic Light parity (`#C8CCD2` desk, `#E4E4E4` header/alt, `#F0F0F0` unified chrome/sidebar/tab strip/inspector/status, `#F8F8F8` raised controls, `#FFFFFF` fields/popups, `#A8AEB6` `titleSearchBorder`, `#2563EB` accent, `#D4E3F8` activeSlot, `#222222`/`#52565E`/`#666B73` inks, `#262626` glyph ink) and unified `4 dp` corners (`DESKTOP_CONTROL_CORNER_DP = 4`, `DESKTOP_POPUP_CORNER_RADIUS_DP = 4`). Android keeps its frosted glass. `DesktopThemeTest`, `DesktopPopupMaterialTest`, `ChromeMaterialRenderTest`.
- **A lane is air, not a band.** Painting a lane and its capsule both gives 0.85 over 0.85 (0.98) and the strip composites to `#161618` where the tablet measures `#131314`. This is the mistake the contract exists to prevent; it was made once and is now caught in pixels by `ToolStripsTest`. **The tablet's bands are that lane's other side**: the header and the rail lane wear the same glass (`RailLane` composites it over the chrome colour, so both render the band's exact tone) and make one frame around the canvas. The lane **never takes the canvas's background** — the floor around the page — because that turns the frame's leg deep black on the dark scheme and grey on the light one, breaking it at the corner.
- **A band is not a panel.** No rim above and below a slit of chrome: on the true-black scheme that reads as two grey rules across the window. The edge is a band's whole boundary.
- **On paper a band is the sheet's white, edged by one shade on the side that looks at the canvas.** A band takes the glass at **full** opacity there (`panel`), so the header matches the page; a gradient drawn **on the paper** along the canvas edges (`BAND_EDGE_ALPHA_LIGHT`, `BAND_EDGE_SHADOW_DP`) separates them cleanly. Capsules use that white with the family's ink rim (`RIM_ALPHA_TOP_LIGHT`, 0.20) and steel hover/picked states (`HOVER_SLOT_ALPHA_LIGHT`), while unavailable commands dim their glyph. Android floating menus keep `floatingPanelAlpha` (`LightMaterialTest`).
- **A band casts nothing onto the band beside it.** The tablet's bands are rows of the *window*, so a shadow cast outside one can only land on the surface composed after it: the header's fell on the rail's lane and on the canvas (both painted it over, so it was never seen) while the lane's own fell back **up** onto the header in the lane's column alone — the header closing on a soft edge over the rail and on a hard step over the page. The band therefore draws its edge **inside itself** (`BandBottomShadow`, `ui/EditorRegions.kt`; strength `bandShadowAlpha`): a `4 dp` fade at its closing edge, one direction, landing on no other surface. The window casts **no** shadow at all: a flat band and its lane are separated from the canvas by tone and one 1 dp divider (`Modifier.bandDivider`), never by a lift.
- **The frame's two arms share one edge.** The header's edge is a *segment*, not a full-width line: it runs only over the width the canvas has (`bandClosingEdge(startInset, endInset)`, inset by the rail's lane width on the side the lane is docked) and the lane draws the same fade, `4 dp` tall and the same scrim, down its edge facing the page (`bandSideEdge`). Together they are one corner: a full-width header edge crossing the lane's column put a soft line across the joint and made one frame read as two surfaces. `ChromeGeometryGuardTest.bandsShadeTheirOwnClosingEdgeAndCastNothing` fails the build if a tablet band gains an elevation again, or loses its own edge.
- A picker, menu or dialog that comes and goes **may** lie over the page; a band **may not**.
- **The window asks every question one way**: `DesktopDialogFrame` — a scrim that dims and blocks, the opaque popup surface at the 4 dp corner, the commit at the end of the footer; `DesktopDialogContractTest` holds it.
- **Living-element editors follow one rule per shell.** On **desktop**, every living element (`Plot`, `Table`, `ParametricShape`, `Circuit`, `MathBlock` and any future family) opens in `InspectorLane` beside the sheet. On **Android**, pick the container by interaction rather than taste:
  - **Anchored floating inspector (`LivingInspectorAnchor`)** for contextual visual editing (`Plot`, `Circuit`, `ParametricShape` with docked in-app keyboards; `Table` in `TableEditorHost` with `Cells` / `Layout & Style` tabs and IME-adaptive formula bar). Aspect-lock toggles show only when `SelectionResizeMath.supportsAspectLockToggle` holds (dragging anywhere inside the selection box/polygon interior pans near chrome edges). `LivingInspectorAnchor` picks the minimum-overlap side clamped inside `safeInsets` above `WindowInsets.ime` / docked `SHEET`, animates via `DialogPresence` + `liquidGlassSpringAnimation`, supports manual header dragging, and shares `InspectorTabBar`, `AnimatedContent` + `smoothSectionTransform(animateSize = true)`, and `InspectorChip`.
  - **Fixed centred dialog (`DialogPresence` + `FloatingDialog` / `FloatingSurface`)** when editing is **text-heavy multiline source** with the system IME (`MathBlock`) so edge-to-edge IME resizing never covers or shifts fields under the stylus. Dialog bodies must scroll vertically (`verticalScroll`).
- **The pen-tip ring is a floating surface that happens to be round** ([`ui-modernization.md`](ui-modernization.md)): the floating fill and the rim at its own radius instead of the 20 dp panel corner, the picked slot on the steel with the accent ring around it — a menu's tokens, arranged round because the choice is made with a flick.
- **A list inside Settings is a floating surface on the settings panel's fill**: on Android, the select's list takes the near-solid panel fill and keeps the rim, corner and spring. On desktop, `SettingsSelect` opens instantaneously via opaque `GlassPopup` (`4 dp` corner, `1 dp` border, zero spring or fade; [`desktop-settings.md`](desktop-settings.md)).
- **Root-mounted desktop modals**: every desktop modal dialog (`DesktopDialogFrame`), `SettingsSurface`, and `DragHoverOverlay` mounts at the root of `DesktopShell` so its scrim dims and blocks the entire window (menu bar, toolbars, tabs, workspace, and status bar).
- **The window's toolbars are docked horizontal bands** (updated 2026-12-25). Desktop renders Classic GTK3 horizontal toolbars (`DesktopToolbar`: 2-row `32 dp` default or 1-row compact via `interface.toolbarLayout`) with no vertical left tool rail; `ToolStrips` remains only for legacy/test parity. Bands are opaque to the pointer (`DesktopTheme.glass`), separated by tone and `1 dp` `borderSubtle` dividers with no cast shadow; the canvas starts below the bands.
- **Page content being authored is not a surface.** A stroke being drawn is a draft on the sheet, and the desktop's in-place text field is the same thing for words: it takes the document's own ink, face and place, and **no fill and no rim** — it wore the floating glass once and read as a charcoal slab across a third of a white page. Only the accent caret marks it. `DesktopTextPaintTest` reads the paper through a point inside the box, so glass cannot come back.
- **A control inside glass wears its own hairline (`glassControlBorder` / `GlassFilterChip`).** An interactive pill, chip, key or tonal button sitting inside an Android glass surface (`FloatingSurface`, `ToolbarPopup`, `FloatingDialog` or inspector) must carry a `1 dp` hairline border (`ModernTheme.hairlineBorder(chromeIsDark())`, or `primary` when selected) around its clipped shape — never a bare `surfaceVariant` / `surfaceContainerLow` fill, a raw Material `FilterChip` / `FilledTonalButton`, or `outlineVariant` (which resolves to near-black `#262626` in dark mode instead of neutral grey), all of which sink into dark glass instead of separating from it. `GlassControlBorderGuardTest` enforces this across the Android `ui/` tree.
- **Hierarchy before dividers.** Inside floating bars, compact pop-ups, and titled dialog sections, separate groups with differentiated spacing (`2–4 dp` intra-group, `8–12 dp` inter-group) and tonal/hairline choice framing rather than `1 dp` divider rules. Reserve `1 dp` rules for structural boundaries (such as sticky headers or footers over scrollable content) and long repetitive lists. Action icon buttons inside bars stay borderless at rest; interactive choice controls inside pop-ups keep their `1 dp` hairline border for click affordance and selected state. Omit redundant headings when swatches, size dots, or line glyphs already identify the control.

## 2. Colour: tokens or nothing

- Only values from `com.mobixournal.design.DesignTokens` (wrapped by `ModernTheme` / `DesktopTheme`).
  **A hex literal may only be spelled in `ui/theme/`** — the palette's one home — and every other file
  reads a token or a theme function. `ColorContractGuardTest` sweeps the whole `ui` tree for `Color(0x)`
  outside that directory and fails by file and line.
- `Color.White` / `Color.Black` are allowed only as an **on-colour** (text or glyph on a filled accent,
  signal or steel surface) and in a renderer's own contrast pair (the colour picker's black-and-white
  cursor, a swatch's tint chosen by luminance) — never as a surface fill the chrome returns to.
- The **Android** chrome ink is **`#FFFFFF`** (`CHROME_INK_DARK_RGB`), while the **desktop** uses `DESKTOP_CHROME_INK_DARK_RGB` (`#E2E2E2`) / `DESKTOP_CHROME_INK_LIGHT_RGB` (`#262626`). Secondary and muted inks are for figures and explanatory labels only.
- **Two commands have a colour of their own, on both shells**: a PDF command is `DocumentRed`
  (`DOCUMENT_RED_RGB`, `#E53935`) and Save is the accent — the tablet's convention, which the window now
  follows (`DesktopTheme.documentRed`, `DesktopTheme.accent`). A third named colour is a decision for this
  file, not a call site's taste.
- **A destructive command is the refusal red** (`danger`), never the document red: `danger` is what takes
  something away or refuses a value (`DANGER_*_RGB`), `documentRed` is the PDF convention above. The window's
  button variants (`DesktopButtonVariant`) and their one state recipe are [§6](#6-states-five-all-of-them-drawn);
  a filled Material button is not a variant, and a dialog's answer is not a capsule.
- **The window's tones are its own**: Classic GTK3 bands, surfaces and controls take opaque `DESKTOP_*_RGB` tokens (never the tablet's glass), hover lift is `DESKTOP_HOVER_DARK_ALPHA` (0.10f) / `DESKTOP_HOVER_LIGHT_ALPHA` (0.07f), accent is `DESKTOP_ACCENT_DARK_RGB` (`#4A86D4`) / `DESKTOP_ACCENT_LIGHT_RGB` (`#2563EB`), and picked slots use `DESKTOP_ACTIVE_SLOT_DARK_RGB` (`#2F4666`) / `DESKTOP_ACTIVE_SLOT_LIGHT_RGB` (`#D4E3F8`).
- The picked state of an icon/tool slot is the **steel `#38383E`** (`ACTIVE_SLOT_DARK_RGB`) with the glyph in the accent
  (`#60A5FA`). A new "selected" look is not a design decision; it is a second state the user has to learn.
- **Desktop text feedback:** the global text-control rule is [below](#6-states-five-all-of-them-drawn). Sidebar fields keep a hairline at rest and an accent/error underline for focus/refusal, without capsule lift or glow.
- Enforced by `ColorContractGuardTest` (Android chrome) and `DesktopThemeTest` (desktop chrome literal
  sweep), and mirrored in the token block of [`ui-modernization.md`](ui-modernization.md).

## 3. Geometry: the token numbers, not close ones

| Measure | Value | Token |
|---|---|---|
| Header / status / menu bar | Android: 40 dp / 24 dp; Desktop: 32 dp toolbar rows / 26 dp status / 32 dp unified title/menu | `HEADER_HEIGHT_DP`, `STATUS_HEIGHT_DP`, `DESKTOP_STATUS_HEIGHT_DP` |
| Rail / ribbon band | 40 dp wide / 40 dp tall, 30 dp slots, 5 dp of air | `DESKTOP_RAIL_WIDTH_DP`, `DESKTOP_RIBBON_HEIGHT_DP` |
| Tool slot | window 30 dp on a 4 dp corner; tablet 40 dp squircle | `COMPACT_BUTTON_SIZE_DP`, `RAIL_SLOT_CORNER_RADIUS_DP` |
| Header control | 28 dp icon command | `DESKTOP_HEADER_BUTTON_DP` |
| Capsule / panel corner | 16 dp / 20 dp | `CAPSULE_CORNER_RADIUS_DP`, `PANEL_CORNER_RADIUS_DP` |
| Rim stroke | 1 dp | `RIM_WIDTH_DP` |
| Desktop control / surface corners | 4 dp / 4 dp | `DESKTOP_CONTROL_CORNER_DP`, `DESKTOP_POPUP_CORNER_RADIUS_DP` |
| Desktop dropdown row / inset | 28 dp / 4 dp | `DESKTOP_POPUP_ROW_HEIGHT_DP`, `DESKTOP_POPUP_INSET_DP` |

- Nothing interactive is smaller than a tool slot. A control that needs to be smaller is a control that
  belongs in a menu.
- No band overlaps the page: the canvas starts where the last band ends, on both shells.

## 4. Icons: separated desktop vectors, shared Android catalogues

- **Android** reads `ToolGlyphCatalogue`, `ChromeGlyphCatalogue`, and `SettingsGlyphCatalogue` (`mobix-core`) on the **24-unit grid** with a **1.5-unit stroke** (`TOOL_GLYPH_GRID`, `TOOL_GLYPH_STROKE_UNITS`). The `when` in `ToolGlyphCatalogue.parts` is exhaustive, and `ToolGlyphCoverageTest`, `SettingsGlyphParityTest`, and `SettingsGlyphRenderTest` verify coverage and rendering.
- **Desktop owns dedicated Classic GTK3 symbolic vector sets** under `desktop/src/main/java/com/mobixournal/desktop/glyphs/` (`DesktopToolGlyph`, `DesktopChromeGlyph`, `DesktopSettingsGlyph`), decoupled from the `mobix-core` catalogues (`ChromeGlyphsTest` forbids importing `ChromeGlyphCatalogue`, `ToolGlyphCatalogue`, or `SettingsGlyphCatalogue` in `desktop/src/main`; `DesktopThemeTest` forbids `androidx.compose.material.icons`).
- **Unified vector chevrons**: every dropdown, split-button, and disclosure chevron uses `ChromeGlyph.CHEVRON_DOWN` / `CHEVRON_UP` / `CHEVRON_RIGHT` on Android and `DesktopChromeGlyph` vector chevrons on desktop — never Unicode triangle literals (`▾`, `▴`, `▼`, `▲`) or ad-hoc paths. `DesktopShapeContractTest` enforces this across `desktop/src/main`.
- **Art rules**: glyphs must read clearly at **16–20 dp** using the grid's area; tools that differ only subtly (partial vs whole-stroke eraser) must differ by a clear stroke rather than a shade.

## 5. Text

- **English**, sentence case, on both shells. No abbreviations invented by the UI.
- An error says **what happened and what to do**, in the user's terms. Never a class name, a stack frame,
  or an internal identifier where a person is looking ([`ui-modernization.md`](ui-modernization.md) owns
  the wording rule).
- A number the user reads (page, zoom, count) is set with tabular figures so it does not shuffle.

## 6. States: five, all of them drawn

Every interactive element defines **default, hover, picked, disabled, focus**. For icon/tool slots, picked is
the steel slot; hover is the same steel at `hoverSlotAlpha` (**0.45**), never a colour change of the glyph and
never the picked fill; disabled keeps its ink but loses its hit area; focus is visible without relying on
the pointer. **On the window** hover is neutral lift at 10 % (`DESKTOP_HOVER_DARK_ALPHA`), picked is its active slot,
and a focused control wears an accent ring — 1 dp on a glyph control, 2 dp on a button. A new element with only a default state is unfinished.

The state layer **follows the shape**: an indication is drawn by the node that owns it, and a rounded control clips to its own shape **before** the click (`FavoriteSwatch`'s `DotCellShape`, `ZoomBadge`, the menu's panes whose click `GlassPane` takes inside its clip), so a tap or hover lights the capsule, circle or squircle the reader sees and not the rectangle around it. `ShapeFeedbackTest` holds the shared controls to that order, because a clip one modifier too late still compiles and reads correctly.

**Desktop commands (owner rule, 2026-12-25):** `DesktopButton` uses **six variants** (`Primary`, `Secondary`, `Ghost`, `Destructive`, `DestructiveOutline`, `DestructiveFilled`) at the 4 dp corner with Classic GTK3 bevel rest (`Destructive` and `DestructiveOutline` rest on `DesktopTheme.control` and tint red on hover/press; optional `trailing` slot; 45 % disabled ink; 2 dp focus ring). Status bar groups join adjacent controls with `GtkLinkedGroup`. `DesktopIconButton` uses 4 dp, `hoverSlot`/`activeSlot`, 1 dp focus hairline, and 350 ms `DesktopTooltip`; navigation labels use `DesktopTextAction`/`desktopTextFeedback`; presets use the `chip` recipe; fields use `DesktopTextField` (`panelField`, `borderStrong`, accent/error states, 12 sp tabular face).
`DesktopTextFeedbackContractTest` pins the factories, forbids a Material button and forbids a capsule state layer on a command; `DesktopGlobalTextFeedbackTest` reads command, field and label states out of real pixels.

Document tabs are sharp flush `RectangleShape` surfaces fused with the desk (`TabStrip.kt`), and entry-screen commands use `DesktopButton`. Distinct non-command cases: icon tools and switches retain shaped slot feedback; popup menu choices retain full-width row feedback checked by `SidebarTextFeedbackTest`; selection in document text, thumbnails, layers and search results remains content selection. Editable fields retain their caret, native text-selection highlight and bounded focus marker.

**Desktop focus & keyboard routing (`DesktopFocus.kt`, `WindowKeys.kt`):** focus rings are strictly keyboard-only (`Modifier.desktopFocusRing` gated on `LocalKeyboardFocusVisible`, enabled on Tab/arrow navigation and cleared on any pointer press). Root-mounted modals register with `DesktopModalGuard` to trap `Tab`/`Shift+Tab` inside the topmost modal and silence background shortcuts. Focusable `MenuSurface` popups suspend `WindowKeys` dispatch automatically via `GlassPopup`; arrow-consuming controls (`DesktopSlider`, `DesktopComboBox`, `SettingsSelect`) register `WindowKeys.focusNavigation`; and Preferences passes navigation keys (`Tab`, `Enter`, `Space`, arrows, `Ctrl+F`) through to Compose while capturing stray shortcuts (`DesktopFocusContractTest`).

On Android, the state layer is clipped to the visible control shape (`ShapeFeedbackTest`). A document tab there keeps its chip glass and accent edge. Desktop icon controls use shaped `hoverFill` / `hoverCapsule`; `DesktopShapeFeedbackTest` and `ToolStripsTest` keep those controls responsive without applying the icon rule to text commands.

A control that opens a surface is **also a control that closes it**: the second click is the surface's own
dismissal, so the trigger may not reopen what its own click has just put away (`DismissGuard` — a Compose
popup dismisses on the press the trigger is about to take, and a plain `open = !open` flips the flag back
up). Every trigger of every popup and flyout goes through it; `DismissGuardTest` holds the rule.

A **status readout** is the one thing that is not interactive, and it is not exempt from colour: the
desktop's dirty dot is a token mark that is either there or absent, with no hover, focus or picked state —
those five belong to the control beside it (the close glyph). `DesktopLifecycleTest` reads the dot out of
the strip's pixels, so a readout that stops being drawn fails the build.

## Settings reset actions

**Android** places **Restore to defaults** at the foot of the block whose values it restores. It takes
effect immediately, stays visible and disabled at defaults, and uses the outlined danger style aligned
at the content start with matching button padding. **Desktop** renders a right-aligned **Reset** link in
the flat `GroupHeading` header beside any trailing control, shown only when that group is modified.
About keeps its adaptive action rows.

In **Backup & reset**, **Export**, **Import** and **Reset all settings…** share one group (a single row
where it fits on Android, stacked at narrow widths; aligned rows on Desktop). Use danger styling for the
reset and confirm it in the shell's centred dialog, using the floating surface and standard dialog
footer. The prompt names the app settings on the device and says notebook files stay intact. Label the
actions **Cancel** and **Reset all settings**, with the reset in filled danger red (`DestructiveFilled` on Desktop).

## 7. Motion

Motion is separated per shell to match each platform's visual grammar:

- **Desktop (`DesignTokens.DesktopMotion` — Option A):**
  - **Instant (`0 ms`)**: inline controls (no `animateColorAsState`), native popups (`GlassPopup`), tooltips (after 350 ms dwell), section/tab switches, conditional disclosures, docked bands, and `EntryScreen ↔ Document` (`ScreenEntrance`).
  - **Pure-alpha micro-fade (`FADE_IN_MS = 80`, `FADE_OUT_MS = 60`, `EXIT_HOLD_MS = 70`, zero scale, zero slide)**: root-mounted modals (`DesktopDialogFrame`, `SettingsSurface`, with scrim alpha starting at `0f`) and floating canvas overlays (`SelectionBar`, `PdfTextCopyBar`, `DialHudOverlay`, `OpenFailureCard`, `DragHoverOverlay`) via `GlassPresence` + `desktopSurfaceFade()` / `rememberDesktopScrimAlpha()`.
  - `DesktopMotionContractGuardTest` forbids raw `tween`/`spring`/`expand*`/`shrink*`/`animateContentSize`/`animateColorAsState` outside `GlassMotion.kt` and the physics allowlist (`ReorderRows`, `TabStrip`, `SavingArc`, `UpdateDialog`, `EdgeBump`), and forbids scale/slide in `GlassMotion.kt` and `ScreenEntrance.kt`.
- **Android (`DesignTokens.GlassMotion`, `DesignTokens.SectionMotion`, `MotionTokens`):**
  - Floating surfaces, contextual mode bars (`TextFloatingBar`, `SelectModeBar`, `TableModeBar`, `SplineDraftBarHost`, `AudioMiniPlayer`), `EyedropperOverlay` hint pill, `ScrollThumb` page bubble, and activity-level dialogs (`ImportPdfCard`, `SafRestoreCard`, `MainActivityCompaction`) arrive *and* leave on `DesignTokens.GlassMotion` via `DialogPresence(visible)` (`liquidGlassSpringAnimation`, near-critically damped with no overshoot; Android Layers popup uses `smoothContainerSize`).
  - The spring goes outside the fill; only the panel surface animates, never child rows separately.
  - Inline section switches, tab swaps (including `MathInspectorAnchor` and `OnboardingDialog`), and expanding blocks share `DesignTokens.SectionMotion` (`SIZE_MS = 260`, `COLLAPSE_MS = 220`, `FADE_IN_MS = 220`, `FADE_OUT_MS = 180`, `CubicBezierEasing(0.2f, 0f, 0f, 1f)`) via `SmoothExpandVisibility`, `SmoothHorizontalVisibility`, `smoothSectionTransform(animateSize)`, and leaf-only `smoothContainerSize()`.
  - Chrome slides, focus bar springs, micro-states (`animateColorAsState` / `animateDpAsState` / `CompactAppSwitch` / Option A `0.95f` draw-phase `pressScaleFeedback` on tool rail and swatches), smooth `Choreographer` discrete zoom (`CanvasZoomAnimator`), and pen-tip radial HUD open/close (`RadialHudAnimator`) all read `MotionTokens` through `ui/theme/AppMotion.kt`. `MotionContractGuardTest` forbids raw `tween`/`spring`/`AnimatedVisibility`/`expand*`/`shrink*`/`animateContentSize` outside `FloatingGlass.kt`, `AppMotion.kt`, and the minimal infinite-transition allowlist (`PenInputIllustrations.kt`, `SaveControl.kt`).
  - **Reduced Motion & Predictive Back**: when `ANIMATOR_DURATION_SCALE <= 0`, `DialogPresence` skips the `130 ms` exit hold, `liquidGlassSpringAnimation` snaps immediately, `pressScaleFeedback` disables scaling, and `CanvasZoomAnimator`/`RadialHudAnimator` apply instantaneously. `AndroidManifest.xml` enables `enableOnBackInvokedCallback`, `EditorBackHandler` disables itself when idle for native Predictive Back-to-Home, and `SettingsScreen`/`OnboardingDialog` use progressive `PredictiveBackHandler`. Dynamically resizing Android modals use `InWindowFloatingDialog`.
- **Shared exceptions:** hover tooltips (`DesktopTooltip`) appear instantly after 350 ms dwell; drag-to-reorder uses `ReorderTokens` spring physics (`SPRING_STIFFNESS = 380f`, `SPRING_DAMPING_RATIO = 1.0f`) and `ChromeGlyph.DRAG_HANDLE` on both shells (`TabStrip` omits `showLiftShadow` on desktop and Android).

## 8. Keyboard (desktop)

- Every chrome action is reachable from the keyboard, and every shortcut appears in the table of
  [`ui-modernization.md`](ui-modernization.md) §3. A shortcut that exists only in code is undocumented
  behaviour; one that exists only in the doc is a lie.
- A physical-key binding is chosen where the layout would otherwise swallow it (an Italian keyboard has no
  `Ctrl + =`): bind the key, not the character.

## 9. Parity: one product, two shells

- The same element wears the same fill, ink, corner and glyph on both shells. If the desktop cannot draw
  something yet (a submenu, a ring), it is **absent**, not approximated in a second visual language.
- The parity is measured, not asserted: a pixel test compares the fill and the ink against the shared
  tokens (`ChromeMaterialRenderTest`, `ToolStripsTest`), and a colour test compares the two themes.
- **Settings and capability parity (`CrossShellParityGuardTest`):** every new `SettingsSection`, shared setting, or editor tool (`EditorTool` / `DesktopTool`) must be declared for both shells in `mobix-core` or explicitly recorded as platform-only in `CrossShellParityGuardTest` and [`guide-limitations.md`](guide-limitations.md). Neither shell may silently add settings or tools that drift from the other.

## 10. Documentation and tests in the same change

- The owning spoke is updated in the **same commit** ([`architecture.md`](architecture.md) says which spoke
  owns what); a new spoke is registered in `architecture.md` **and** in the `AGENTS.md` map, or
  `DocsGuardTest` fails.
- The change ships with the check that would have caught its absence: a render/pixel assertion for
  material or ink, a catalogue test for a glyph, a token re-read for a new number, a keyboard test for a
  shortcut.
- A behaviour that cannot survive a save → reopen in `.mobix` or `.xopp` is out of scope until the format
  carries it ([`mobix-format.md`](mobix-format.md)).

## Checklist

Before a UI change is called done, every line is true — and `todo.py done` will not close the task until the answers are declared ([`design-workflow.md`](design-workflow.md#closing-a-ui-change), *Closing a UI change*):

- [ ] the surface is a band, a capsule or a floating surface — and it takes that class's full recipe
- [ ] every colour, radius and size is a token; no literals were added
- [ ] the glyph (if any) is in the catalogue and reads at 20 dp
- [ ] all five states exist
- [ ] text is English and an error names the next step
- [ ] every desktop action has a documented shortcut
- [ ] both shells agree, or the element is deliberately absent from one
- [ ] buttons are balanced (50/50 peer pairs, content-sized single actions, no stretched buttons or label-less squares; colour popovers with opacity stay open until `Done`) per [living-editors.md](living-editors.md#control-sizing-and-proportions-contract)
- [ ] the owning doc is updated and the guard suite is green
- [ ] motion matches its shell: Android uses `GlassMotion` / `SectionMotion`; desktop uses `DesktopMotion` pure-alpha fade (`80 / 60 ms`) on modals/overlays and `0 ms` on controls, popups, section switches, and disclosures
- [ ] the test that would catch its removal exists

## Air at a rounded edge

A rounded container owns the gap between its own edge and anything inside it, and that gap is
`PanelEdgeAir` (6 dp) — one token for settings cards, floating bars and pop-ups, so no surface guesses
its own number. A corner cuts the outermost dp off a straight edge, so text or a border drawn at the
container's own padding lands on the curve and reads as clipped; the container pads instead, which also
means a caller's few dp cannot defeat it. A **pill** is a different case: its label sits *inside* the
shape, so it keeps `PillTextInset` (12 dp), because a curve eats into a label's own line.
Both numbers are declared in `mobix-core`'s `PanelAir`; each shell only converts them to `dp`, so the
tablet and the window cannot disagree about how tight an edge is.

A **list menu on desktop** follows the universal **A1** rule across the menu bar (`File`–`Help`), tab context menu, toolbar pickers (`ToolGroupPicker`, `ToolbarToolListPicker`, `LineStylePopover`), font/size/line-spacing flyouts, `LayersPanel`, and combo boxes: the popup container carries `DesktopTheme.popupInset` (`4 dp`) padding on all four sides, every row uses `DesktopTheme.popupRowShape` (`4 dp` corner radius) with neutral `DesktopTheme.hoverSlot` hover highlight, the currently active choice uses a clean `DesktopTheme.accent` indicator (`✓` or icon + label, without a colliding steel fill box), and keyboard shortcuts render right-aligned in `DesktopTheme.inkMuted` (never accent blue).
On Android, a **list** keeps no horizontal air of its own so a row's highlight runs edge-to-edge under the panel's rounded clip, padding vertically only with `OptionMenuItem`'s 16 dp inset.

A **tablet settings card** keeps its horizontal air and rounded clipping. Desktop Preferences uses flat neutral
group headings (`GroupHeading` with optional right-aligned `Reset` link over a `1 dp` bottom divider), reserving
recessed `SettingsStudioWell` containers (`4 dp` corners, `groupSurface` fill, `borderSubtle` outline) strictly
for interactive visual studios. Live desktop inspectors sit in the calm `276 dp` resizable lane (`INSPECTOR_WIDTH`,
clamped `240..420 dp`) with flat gridless `SectionCard` headings (`GroupHeading`, zero `DesktopGroupBox` cards),
borderless `26 dp` tonal wells (`InspectorWell`, scrubbable `InspectorNumericWell`, `InspectorTextWell`,
`InspectorSelectWell`, `InspectorColorWell`, `InspectorTonalSegment`, `InspectorTonalButton`), a fixed
`38 dp` footer in both Create (`Cancel`/`Place`) and Edit (`Revert`/`Done`) modes, and theme-adapted plot/math preview wells. Living inspector shells, unified colour slots, and SelectionBar Rule A / Option 1 are [living-editors.md](living-editors.md)'s. Desktop panels and
unified chrome use gridless tonal seams (`DesktopTheme.seam`, `toolbarSep`, `inspectorWell`,
`inspectorWellHoverBorder`, `treeGuide`): no dividing rule between the dark title bar and toolbar or between
Toolbar Row 1 and Row 2, whisper-quiet seams only under Row 2 and above the status bar, and resize-handle lines
visible only while focused or dragged. The left navigation sidebar (`216 dp`, clamped `180..320 dp`) holds
**Pages** and **Bookmarks** only behind a borderless `28 dp` Option B header (title left, action/view icons right)
with zero resting bottom footer rail; **Layers** management lives in the status bar's `248 dp` popover
(`StatusLayerPopoverContent`). Palette tokens and minimum hit targets stay consistent within each shell. A desktop
Settings row does not light under the pointer at all: the control at its end answers the pointer, so the list stays
a list instead of a stack of mobile list items, and `DesktopSettingsStyleTest` checks the pixels.
Its focus ring belongs to the keyboard: desktop chrome disables Material ripples via `NoDesktopIndication` (`LocalIndication` in `DesktopTheme.Apply`) and tracks keyboard-only focus visibility (`LocalKeyboardFocusVisible`, enabled on `Tab` / keyboard navigation and cleared on any pointer press), so clicking with the mouse never leaves a stuck accent ring or mobile flash while typing inputs keep their active border. Desktop checkbox and radio hit/hover targets (`DesktopCheckboxRow`, `DesktopRadioRow`, `SettingsCheckRow`, `PropertyCheckboxRow`, `SwitchRow`) wrap tightly around the indicator and label (never empty trailing row space) and highlight only their indicator mark on hover. In `CloseConfirmDialog`, **Cancel** sits on the left and crimson **Discard** (`DestructiveFilled`, `DesktopTheme.dangerFill` / `onAccent`) sits beside **Save** on the right.
A slider in a row paints no wash around its track either: the knob that follows the pointer is its answer, and a steel halo across the control read as a white selection band. The desktop inspector divider uses a full-height 6 dp resize target with keyboard alternatives, as a boundary handle rather than a button slot. Desktop property controls use the 4 dp `PROPERTY_CONTROL_CORNER_DP` token, square checkbox indicators and unfilled secondary actions; other chrome retains its shapes. Plot previews in both shells inherit the panel background and adapt ink for contrast without recoloring documents.

A select whose answers belong to **several families** prints a **head** over each one — the ring's
*Colours*, *Tools* and *Widths*, with *Remove* under *Leave it out*. A head names a family, never a choice,
and both shells name the same families in the same order.

The window's action controls and row shapes — the filled command, the flow, the type ladder and the
lane's distances — are [desktop-controls.md](desktop-controls.md)'s.
