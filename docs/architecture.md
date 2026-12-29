# Architecture — the index

> Read when you need to know how the system works internally, or where one of its topics is written down.

Authoritative home for **how the system works internally**: the Android application pipeline, the
shared `mobix-core` module, the `desktop/` window, the repository layout and the data paths. This file
is the **index**, not the content: each topic below is one spoke, and each spoke opens with the question
it answers — so a change loads one topic instead of the whole architecture.

> **What is installed and what is not.** Two shells, one core, one document format. The **Android
> editor** and the **`desktop/` PC window** both consume `mobix-core` and both open, paint, edit, save
> and export the same documents — ink, figures, living elements, text and the selection — so a codec, a
> ruling or an ink rule is never forked for the PC ([`desktop-workstation.md`](desktop-workstation.md),
> [`desktop-documents.md`](desktop-documents.md)). A document lives in the native `.mobix`;
> `.xopp` is the interchange format and the compatibility contract is [`xopp-bridge.md`](xopp-bridge.md)'s.
> There is no sync product: a three-way merge runs when a document opens beside a conflicting copy, and
> its report reaches no screen yet ([`xopp-bridge.md`](xopp-bridge.md) owns the mechanism).

---

## The spokes

| Spoke | What it owns | Read when |
|---|---|---|
| [`agent-workflow.md`](agent-workflow.md) | agent instruction discovery, consistency checks and review scenarios | you change guidance or investigate instruction drift |
| [`host-profiles.md`](host-profiles.md) | machine profiles, hardware constraints and local toolchain paths | you select a build host or diagnose its environment |
| [`repo-layout.md`](repo-layout.md) | the repository map: the three modules and the packages in them | you need to know where code lives |
| [`code-structure.md`](code-structure.md) | where new code belongs: the size rules, the window's package table, the closed root, the caps and buckets | you add a file, a package or a subsystem |
| [`codebase.md`](codebase.md) | what it is built on, the shared-core rule, branding and identity | you ask what the project is or what must not cross into `mobix-core` |
| [`stack.md`](stack.md) | pinned tech stack: Kotlin, Compose M3, SurfaceView, PDFBox, SAF | you wonder why a dependency or framework is chosen |
| [`xopp-format.md`](xopp-format.md) | on-disk `.xopp` schema: containers, gzip XML, elements, round-trip fidelity | you read or write `.xopp` or debug Xournal++ compatibility |
| [`xopp-bridge.md`](xopp-bridge.md) | the `.xopp` compatibility contract, and the bridge that keeps it: synthesis, revival, the metadata block | you change how a document leaves as `.xopp` or comes back with its elements intact |
| [`mobix-format.md`](mobix-format.md) | native `.mobix`: why it exists, what it adds, where it sits in the app, engine work | you work on the native format or the streaming engine |
| [`mobix-schema-spec.md`](mobix-schema-spec.md) | the `.mobix` envelope: mimetype, manifest, `canvas.json`, pages | you read or write the container or the page/background shape |
| [`mobix-assets.md`](mobix-assets.md) | the `assets/` contract: content-addressed names, what may reference a payload, a missing entry | you read or write an `assets/` entry, or must decide what a missing payload means |
| [`mobix-capabilities.md`](mobix-capabilities.md) | the declared-capability contract: the identifier, the superset rule, the four outcomes and their precedence | you read or write `requiredCapabilities`/`optionalCapabilities`, or gate a file on them |
| [`mobix-data-model.md`](mobix-data-model.md) | the field tables of the envelope parts: types, requiredness, defaults, units | you need the exact field of the manifest, canvas, a page or a chunk |
| [`mobix-element-fields.md`](mobix-element-fields.md) | the field tables of the nine v1 element families, and which `bounds` are facts | you need the exact field or default of an element, or must know whether its box is stored or derived |
| [`mobix-streaming-api.md`](mobix-streaming-api.md) | the published `.mobix` contract a second shell opens, reads and writes with | you call `mobix-core` from outside the engine |
| [`mobix-cli.md`](mobix-cli.md) | the independent command-line reader: `inspect`/`list`, the three exit codes, what it refuses | you inspect or script a `.mobix` outside the app, or change `tools/mobix-cli` |
| [`mobix-elements.md`](mobix-elements.md) | the element schema's four rules and the geometry elements: stroke, text, image, LaTeX | you add or change a geometry element |
| [`mobix-living-entities.md`](mobix-living-entities.md) | the living entities: table, plot, parametric shape, circuit, math block | you add or change a re-editable element |
| [`living-editors.md`](living-editors.md) | unified living-element inspectors, colour slots, session undo, and SelectionBar Rule A / Option 1 | you add, change, or review a living-element editor or colour slot on either shell |
| [`data-path.md`](data-path.md) | opening and saving: the container verdict, the encoder, the in-memory model | you change how a document's bytes are read, written or staged |
| [`document-session.md`](document-session.md) | the open document: remote staging, the tab session cache, split view | you change what holds a document while it is open |
| [`rendering.md`](rendering.md) | paint pipeline (vsync pacing), page rasterisation, PNG/SVG export | a change affects repainting, drawing or export |
| [`drawing-tools.md`](drawing-tools.md) | the stroke tools: shapes, styles, partial eraser, layers, hold-to-snap, tapping to delete, the plotter | you work on an active drawing or editing tool |
| [`element-authoring.md`](element-authoring.md) | authoring and placing non-stroke elements (text, LaTeX, image, living), and vertical space | you create, place or resize something that is not a stroke |
| [`shape-perfection-engine.md`](shape-perfection-engine.md) | the shape recogniser: dwell trigger, tremor filter, recognised classes and their thresholds | you change what a freehand stroke snaps to |
| [`pages-and-paper.md`](pages-and-paper.md) | ruling parameters, page templates, background chooser, bookmarks, page list | you change paper, background, or page management |
| [`selection.md`](selection.md) | Select/Lasso tools: marquee/lasso, handles, transforms, align & distribute | you change how elements are picked or transformed |
| [`stylus.md`](stylus.md) | the pointer as input: tool detection, the barrel button, pen diagnostics, graphics tablets, first-launch onboarding | you change what a stylus or pen *is* to the app |
| [`gestures.md`](gestures.md) | pointer motion: wheel, palm rejection, pressure → width, smoothing, hover, momentum, multi-finger taps, telemetry | you change how a pointer's movement is read |
| [`colours.md`](colours.md) | shared colour picker, palette state, desktop colour parity | you change colour selection or palettes |
| [`chrome.md`](chrome.md) | the editor screen, the rail, the toolbars, the frame around the page and the saved toolbar order | you change where the chrome sits or what a band does |
| [`chrome-settings.md`](chrome-settings.md) | the phone's Settings shell: its areas, sidebar and search | you change how Settings is presented on the tablet |
| [`ui-modernization.md`](ui-modernization.md) | the design system: tokens, glass material, true-black depth, type, motion | you change the look of the chrome, on either shell |
| [`desktop-ui-layout.md`](desktop-ui-layout.md) | the PC window's layout: panes, strip placement, universal shortcuts | you change the window's arrangement |
| [`interface-contract.md`](interface-contract.md) | what every **new** UI element must satisfy: material, colour, geometry, glyphs, text, states, motion, keyboard, parity | you add anything to the interface |
| [`chunked-documents.md`](chunked-documents.md) | the file's geometry modes, the spatial chunking that stores them, and how a chunked document exports as pages | you work on chunk geometry, a geometry mode, or export slicing |
| [`math-engine.md`](math-engine.md) | expression evaluation, numerical calculus, parametric curves, plot interaction | you work on mathematical plotting or formula parsing |
| [`audio.md`](audio.md) | recording and the recorders, bundled audio, stamping a stroke, and the window's own engine | you change how a recording is made, kept, or carried into a file |
| [`audio-replay.md`](audio-replay.md) | the playhead, the audio tap, seeking, the karaoke replay and the transport on both shells | you change what a recording does to the page while it sounds |
| [`images.md`](images.md) | image import, pixmap background, path resolution | you change image handling or background pixmaps |
| [`pdf.md`](pdf.md) | PDF backgrounds, font caches, text selection, bookmarks outline | you change PDF rendering, text selection or export |
| [`pdf-backgrounds.md`](pdf-backgrounds.md) | a PDF page shown as a background: the renderer, its caches, and a reference that still resolves | you change how a background is drawn, cached or written |
| [`text-and-markdown.md`](text-and-markdown.md) | text/markdown import, paginator, layout engine | you change text or markdown import |
| [`search.md`](search.md) | document search, handwriting index, recognition engines | you change search or recognition |
| [`testing.md`](testing.md) | what the suites cover, the corpora, and the jobs CI runs | you want to know which test protects a change |
| [`guards.md`](guards.md) | the rules the build enforces: the index of guards and what each one fails on | you add a rule you want the build to check |
| [`desktop-workstation.md`](desktop-workstation.md) | the `desktop/` window: module, shell, page painting and the tool strips | you work on the PC window |
| [`desktop-documents.md`](desktop-documents.md) | what the window does with a file: opening and its refusals, saving and its refusals, the dirty dot, the crash snapshot | you change how a document is opened, saved or recovered on the PC |
| [`desktop-editing.md`](desktop-editing.md) | the window's editing surface: figures, vertical space, placing a living element, the selection | you change what a drag on the page does |
| [`desktop-settings.md`](desktop-settings.md) | the window's Settings surface: the index, the row rule, and what each section answers | you add or change a desktop setting |
| [`desktop-controls.md`](desktop-controls.md) | the window's action controls and row shapes: the filled command, the flow, the type ladder, the lane's distances | you add or change a control, a row or a group in the window |
| [`desktop-tablet.md`](desktop-tablet.md) | the pen's two Windows streams: Wintab packets, Windows Ink, the dial | you change how the window reads the tablet |
| [`desktop-pen-feel.md`](desktop-pen-feel.md) | the pen's active area, the hand's pan, the measurement against Xournal++ | you change how the pen feels in the window |
| [`selection-actions.md`](selection-actions.md) | what a selection can be asked to do: copy and drop, align and distribute, the window's bar and inspector lane | you change a selection command or that bar |
| [`design-workflow.md`](design-workflow.md) | the design declaration a UI change must record | you design, review or close a user-facing change |
| [`function-plots.md`](function-plots.md) | the plot tool — the expression parser, the living plot and its study — and living figures | you work on *Insert graph* or a recognised figure |
| [`developer-guide.md`](developer-guide.md) | the route in for someone changing the code: build, test, the guards, the docs rule and the release | you are new to the repository, or reviewing a change |
| [`releasing.md`](releasing.md) | freezing a version, the tag command, the release workflow and the two version lines | you cut a release or move either version |
| [`doc-governance.md`](doc-governance.md) | who updates which page: the rule, the per-change impact matrix, the review checklist, the periodic sweep and the local doc check | a change may invalidate a page, or a page and the code have started to disagree |
| [`benchmarks.md`](benchmarks.md) | the measurements: what a run records, how a result is aggregated, and when two of them may be compared | you quote a timing or a byte count, or re-run one |
| [`tools-emulator.md`](tools-emulator.md) | the device loop: boot the emulator, install, drive the screen, run `androidTest` | you run or change an instrumented test |
| [`updates.md`](updates.md) | the release both shells check, the popup, and the installer each hands off to | you change how a newer build is found, offered or installed |

Not part of the architecture index: [`tools.md`](tools.md) owns the external build/test/release
pipelines, [`writing-docs.md`](writing-docs.md) how a doc is written and reviewed, and
[`releases/`](releases/) holds the per-version changelogs.

## The guide pages

These are written for the person using the app rather than the person changing it, so they are not
architecture spokes: they quote behaviour and link to the owner of each rule.

- [guide-index.md](guide-index.md) — the entry rows: install on a tablet or a PC, get past a failed open
  or save, or check a capability.
- [guide-formats-and-conversion.md](guide-formats-and-conversion.md) — the two formats, Save As, and the one refusal.
- [guide-xournalpp-migration.md](guide-xournalpp-migration.md) — a Xournal++ user's round trip, and what differs.
- [guide-inking-and-gestures.md](guide-inking-and-gestures.md) — pen width, palm rejection, the barrel, hold-to-snap, undo.
- [guide-stem-tools.md](guide-stem-tools.md) — plots, tables, circuits and formulas, and what stays editable.
- [guide-pdf.md](guide-pdf.md) — PDF import, text selection, magnetic highlighter, bookmarks, and PDF export.
- [guide-audio.md](guide-audio.md) — recording voice notes while writing and playing them back from strokes.
- [guide-search-and-organise.md](guide-search-and-organise.md) — what a query reaches, page ranges, bookmarks, tabs and split view.
- [guide-settings-and-shortcuts.md](guide-settings-and-shortcuts.md) — where a setting lives, the window's keys, the pen presets.
- [guide-faq.md](guide-faq.md) — the twelve questions that are not tasks, and where each answer lives.
- [guide-glossary.md](guide-glossary.md) — the vocabulary, mapped onto Xournal++ words and owner pages.
- [guide-first-notebook.md](guide-first-notebook.md) — an empty tab, paper, ink, a save, and the way back in.
- [guide-install-android.md](guide-install-android.md) — installing on a tablet, where documents live.
- [guide-install-windows.md](guide-install-windows.md) — the setup, the portable folder, uninstalling.
- [guide-troubleshooting.md](guide-troubleshooting.md) — the failure copy, refused saves, recovery.
- [guide-limitations.md](guide-limitations.md) — what works on each shell, in the six status words, with
  the evidence behind every row.

## How this stays honest

A fact has **one home**. Every other document links to it. The split is kept from decaying back into a
few fat documents — and from drifting into statements that are no longer true — by
`app/src/test/java/com/mobixournal/guards/DocsGuardTest.kt`, which fails the build when:

- **a spoke is not in the index above** — a doc nobody links is a doc nobody reads — or a row links to a
  file, or a `#anchor`, that does not exist (renaming a heading is a decision, not an accident);
- **a spoke passes 300 lines** — the point of a spoke is that one topic loads on its own, and 300 leaves
  room for the next sentence instead of forcing a rewrite of the whole file first;
- **a doc does not open like the rest** — an `# H1`, then a `> Read when …` line naming its reader (every
  file under `docs/`, not only a spoke);
- **two spokes claim one title or one section heading** — the same topic described twice is two homes for
  one fact, and one of them will go stale;
- **a sentence is pasted into two spokes** — a moved paragraph leaves a pointer, not a copy;
- **a doc names a code file that does not exist** — a rename, a deletion or a moved file shows up here
  rather than in a reader's wasted afternoon (host-only paths and elided `...` paths are exempt);
- **a doc names another doc that does not exist** — a reference to `docs/…md` anywhere in the docs, the two
  front doors or `TODO.toml` has to land on a spoke, because a scope that tells its reader to open a file
  that was split away sends them nowhere (`FINISHED.toml` is exempt: it records the past);
- **a doc names a task id** that neither `TODO.toml` nor `FINISHED.toml` holds;
- **a front door outgrows its job** — `README.md` and `AGENTS.md` carry a recorded line budget and a cap on
  one paragraph of running prose, while `README.md` also enforces a 1 400-word cap, a 300-character limit
  per bullet item, and bans `.kt` file names, raw `dp` measurements and changelog narration so it stays
  readable for a human;
- **a file at the repository root is an orphan** — the root is the first thing a reader sees, so everything
  there is either infrastructure or named by a doc, a test or a script.

- **a status word leaves its owner** — `writing-docs.md` defines the six words and
  [`guide-limitations.md`](guide-limitations.md) puts them against capabilities; a spoke that reports a
  feature `Experimental` in passing hands the reader a second answer, and none of the guards can say
  which one the release honours;

- **a guide page loses its place** — each one under the guide layer carries a task line naming its audience
  and platform, closes on the spoke that owns the how with a `## How it works` section, and is registered
  above, and each spoke it leans on names it back in a `For the task` line, so a page written for a
  person doing a job stays a pointer rather than a second home;

### Adding a spoke

A new topic is a new file, and this is the whole procedure:

1. Create `docs/<topic>.md` with an `# H1` naming the topic, a `> Read when …` line, and only that topic.
   Move prose here from the doc that used to hold it — do not restate it in both.
2. Leave a pointer where the prose was — one sentence ending in *is that spoke's*, with the file linked.
3. Add one row above: the file, what it owns, and when to read it. Keep the link relative.
4. If the topic is a whole new area (not a split of an existing one), add it to `AGENTS.md`'s map too,
   and say in `docs/testing.md` what now protects it.
5. Run `DocsGuardTest` — it will tell you if the index, an anchor, the budget or a duplicated heading is
   wrong before a reader has to.

And this index only names what exists: a spoke whose subject is not in the tree is deleted, not labelled
as future work.

### The tree stays flat

The spokes and the guide pages all sit directly under `docs/`, with the layer carried by the file name —
`guide-*.md` for the task pages — rather than by a folder. Grouping them into `guide/`, `formats/` and
`desktop/` was considered and **declined**.

A relative link resolves the same either way, so a folder buys browsing order and nothing a reader can
reach from here that the two indexes do not already give them. Against that, a move rewrites every path
outside the corpus at once — issue text, release notes, `FINISHED.toml` descriptions, commit messages,
bookmarks — and none of those can be redirected. It would also change the guards that read `docs/` as one
flat directory in the same commit as the move, which is the mixed change that makes a failure
unattributable.

So a new topic is a file with a name, not a directory (see *Adding a spoke*), and the layer stays visible
in the name.
