# Guards: the rules the build enforces

> Read when you add a rule you want the build to check, or want to know which guard will fail a change.

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## Rules the build enforces

Some rules cannot be asserted against a running value; they are properties of the tree. Those are
checked by tests that read the repo, in `app/src/test/java/com/mobixournal/guards/` and next to the
code they protect. Each test carries the reasoning for its rule; this is the index of them, so a
change can see what will fail it:

- **`DocsGuardTest`** (`guards/`) — the shape of the doc set: every spoke doc is reachable from the
  index, every relative link and `#anchor` resolves, every doc fits its **300-line** budget, every doc
  under `docs/` opens with `# Title` + a `> Read when …` line naming its reader, no two spokes claim one
  title or section heading, no sentence is pasted into two docs, and every code file, doc and task id a
  doc names exists, every image a page shows resolves to an asset that exists and every asset is shown, and the README's install artefact names match the scripts that produce them. So the architecture docs cannot decay back into one unaddressable document, or into prose that
  describes a file that has since been renamed. The two front doors are held to their own rules, since
  they sit outside `docs/`: a recorded line budget, no paragraph of running prose past 1 200 characters,
  `README.md` further capped at 1 400 words total and 300 visible characters per bullet item (with `.kt`
  names, `dp` measurements and changelog narration forbidden), their links resolving like a spoke's, and every file at the repository root named by something (a doc,
  a test or a script) rather than left there as an orphan. The guide layer adds four rules of its own: every guide page
  carries a task line naming its audience and platform, links at least one owner spoke, closes on that
  link with `## How it works`, and is registered in the index; the spokes those pages lean on name the
  page back in a `For the task` line at the end of their reader block. The status vocabulary is the
  standard's to define and [guide-limitations.md](guide-limitations.md)'s to spend, so any other page
  carrying one of the six words fails — the rule that caught a spoke heading reading like a verdict.
  The governance set is checked with it: the pages the process promises exist, every release note has a
  row in its index, every Gradle module the build includes is a directory [repo-layout.md](repo-layout.md)
  names, and every row of the capability matrix spends one of the six words with an evidence link.
- **`AgentInstructionsTest`** (`guards/`) — byte budgets, local skill discovery and links, plus CI
  execution of task regressions; [agent-workflow.md](agent-workflow.md) owns scope and review scenarios.
- **`DocClaimsTest`** (`guards/`) — the drift no file can witness: sentences that were false once
  (`read-only` about the desktop window) are forbidden, the window's Settings list is derived from
  `DesktopSettingSection` so a new section fails until the doc names it, and every test class a doc
  names exists. A new lie gets a line here — that is the rule, not a rewrite of the guard. It also holds
  a compatibility claim to evidence rather than adjectives, and holds
  [writing-docs.md](writing-docs.md) to its own parts: the six status words, the seven phases, the
  Definition of Done, and the two front doors' pointer to it. It also holds the status owner to spending
  all six words, so a vocabulary that quietly loses one fails here.
- **`SourceStructureTest`** (`guards/`) — a ratchet on file and function size, measured over every
  main source set rather than only the app: `app/src/main`, `mobix-core/src/main` and
  `desktop/src/main` (keys are relative to `com/mobixournal/`, so the desktop shell's files read
  `desktop/shell/DesktopShell.kt` — the window's topic packages are stated in
  [code-structure.md](code-structure.md)). The entries listed in it may not grow, and no new file may appear past
  the budget. Splitting a listed file is what the test rewards; the remedy for a failure is a split,
  or a deliberate bump of a recorded number. App-test inputs include docs, desktop sources, root and
  nested guidance, skills, task tools and the CI workflow, so edits rerun disk-reading guards.
- **`XoppExportCoverageTest`** (`guards/`) — the `.mobix` → `.xopp` export as a coverage ratchet. An
  exhaustive `when` over the sealed `Element` interface stops the build compiling when a new element
  family lands without a branch; a recorded family count makes that branch come with a sample; and the
  walk over those samples asserts each family compiles to ink, reaches a `.xopp` a reader reopens, keeps
  its point geometry where the XML has no telemetry to keep, and is **reported** rather than dropped
  when it cannot be drawn. It is the mechanism behind the compatibility contract of
  [xopp-bridge.md](xopp-bridge.md).
- **`SettingsCopyParityTest`** (`guards/`) — the sections the tablet's Settings list and the window's index share are spelled the same, read out of both declarations rather than from a shared constant a shell's own list cannot be; and the Appearance row draws its entry's own title and summary instead of carrying a second copy of them.
- **`AnimationPerfGuardTest`** (`guards/`) — locks the Android animation and startup-perf invariants:
  deferred reads in `EditorPaneView`, `DocumentNavigationPanel`, `FocusFloatingBar`, `ReorderKit`,
  `SplitLayout`, and `InWindowFloatingDialog`; `drawWithCache` on `Modifier.floatingRim`; `@Stable`
  and primitive Compose states in `PaneState`, `EditorUiState`, and `TabsUiState`; and the bundled
  `baseline-prof.txt` + `androidx.profileinstaller` configuration.
- **`CiCoverageTest`** (`guards/`) — the suites CI actually runs. It reads `settings.gradle.kts` and the
  workflow's Gradle lines and fails when a module that carries a test source set is not named there,
  and it fails in the other direction too (no Gradle line found, or `:desktop:test` gone) so a rewritten
  workflow cannot blind it. The rule exists because the modules do not share a task name — the Android
  app has `testDebugUnitTest`, the plain JVM modules have `test` — so a workflow naming one of them runs
  one module and reports success for the rest. The **instrumented** half is the same rule from the other
  side: `src/androidTest` is not a suite any CI task can run (no runner here has a device), so it is
  *compiled* by a named task instead, and the guard fails when that line goes missing or when a module
  grows an `androidTest` source set nobody compiles.
- **`ToolbarMenuGuardTest`** (`ui/`) — only the file that defines `ToolbarMenu` may call Material3's
  `DropdownMenu`, so a pop-up cannot quietly fall back to the paler default panel.
- **`ShapeFeedbackTest`** and **`SettingsPresenceTest`** (`ui/`) — the two halves of the motion and state
  contract that a compiling change can silently drop. The first reads each rounded control for a clip
  *before* its click, so a press lights the capsule or squircle the reader sees and not the rectangle it
  is measured in (the entry screen's doors are among them); the second reads `EditorScreen` for
  `DialogPresence(ui.showSettings)` around the settings overlay and the glass spring inside it, so
  leaving Settings is drawn instead of the screen vanishing mid-departure.
- **`ToolGlyphWeightTest`** (`ui/`) — both toolbars draw the same `Icons.Outlined` tool set, so both
  must draw it at the one glyph size (`ToolIconSize`, half a rail slot): these vectors scale their
  stroke with the icon, and a smaller glyph in the Secondary Toolbar read as *thinner ink* than the rail
  beside it. The compact top-bar buttons, the guides button and the dock's indicator face are read out
  of the source tree, since a `Modifier.size(...)` argument is invisible to any behavioural assertion.
- **`ColorContractGuardTest`** (`guards/`) — the palette's own contract, asserted by **sweep** rather
  than by spot-check: every container and outline role of both schemes is measured for a violet wash
  ("green deficit"), the light ramp is pinned role by role, the floating material must read
  `rememberFloatingSurfaceColor` rather than a container role of its own, its ink must clear 4.5:1 over
  both extremes of backdrop, the metric itself is pinned against Material 3's baseline neutrals so it
  cannot be loosened into passing on lavender, and two further checks keep the family whole: every file
  that carries a floating surface must read that one material — directly, or through the one shared
  wrapper for its kind (`FloatingSurface` for a bar, `FloatingDialog` for a dialog), whose own fill and
  edge the guard reads out of the tree — with the container role it used to paint banned by name in the
  same file, so a second surface cannot slip in with an ad-hoc fill; and `AppShapes.extraLarge` — the
  role Material's `AlertDialog` reads — must be the menus' own corner.
- **`TypeContractGuardTest`** (`guards/`) — the tablet asks only for weights the family ships. `Type.kt`
  builds Inter from three faces (400, 500, 700), so a `SemiBold` (600) request is answered by the nearest
  neighbour the renderer has: a label meant to sit one step quieter than a title came out at 700, and the
  window — whose rule this already was (`DesktopTheme.tab`, `DesktopThemeTest`) — drew the same label in
  another weight than the tablet did. The sweep reads every `.kt` under the tablet's `ui` package for a
  weight outside those three (a numeric `FontWeight(600)` included), and a second check proves the sweep
  read the chrome instead of an empty path.
- **`SystemBarsGuardTest`** (`guards/`) — mechanical guard asserting that all Kotlin assignments and
  XML theme declarations for `statusBarColor` and `navigationBarColor` use transparent values, ensuring
  the full-bleed canvas reaches the device edges without opaque system bar bands.
- **`ChromeGeometryGuardTest`** (`guards/`) — validates that the chrome bands and canvas partition the window
  across all layout combinations (rail docked Left and Right, and Full-page) without overlapping, that
  the header is a single continuous full-width Surface whose column contains both the tools and tabs, and
  that a tablet band shades its own closing edge inside itself with no elevation, so no band's shadow can
  land on the band beside it — the header's edge inset where the rail's lane begins and the lane shading
  the edge facing the canvas, so the frame's two arms close on one shadow.
- **`PaletteContractGuardTest`** (`guards/`) — enforces the unified user-palette contract across both
  shells: inspectors, dialogs, selection bars, and text formatting flyouts must read the user's live
  palette instead of hardcoded arrays or unapproved `PenPalette.COLORS` reads.
- **`LivingEditorParityGuardTest`** (`guards/`) — asserts all six `Element.isLivingEntity` subtypes are
  registered in `LivingElementRegistry`, all five anchored Android inspectors use
  `LivingInspectorHeader` and `rememberLivingEditSession`, and both shells wire every family.
- **`FormatDriftTest`** (`format/`) — the `.xopp` mapping the docs describe against what the writers
  emit, so the format documentation cannot drift from the code.
- **`DesktopColorParityTest`**, **`RealFileRoundTripTest`**, **`SelectionHandleRadiusTest`** and
  friends — the pinned desktop-parity values; see the spoke that owns the behaviour.

