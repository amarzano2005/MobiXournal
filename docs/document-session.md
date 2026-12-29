# The document session: remote staging, tabs and split view

> Read when you change where an open document is staged, how the tab session cache is written, or how split view holds two panes.
> For the task: [Finding a word, and rearranging pages](guide-search-and-organise.md), [The words this guide uses](guide-glossary.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

This spoke owns how an open document is **held**: the local file a remote transfer is staged through,
the snapshot cache that survives a restart, and the two panes that can hold the same document at once.
The bytes themselves — the sniff, the read, the encode, the incremental repack — are
[data-path.md](data-path.md)'s.

## Staging: remote (SSHFS/FTP/cloud) documents

The picker lists files on mounted network shares, and they arrive as ordinary `content://` URIs
from a remote `DocumentsProvider` — the only difference is **latency**. So every document transfer
is staged through a local file by `io/UriStaging.kt` — driven by `io/DocumentIo.kt`, which owns the
whole document-I/O policy (staging, both background-PDF stores, and the sniff/read, encode and merge
steps) so the activity is left with intent plumbing — and run off the UI thread by
`MainActivity.inBackground`, which runs behind the editor's overlay — the blocking one for a read or a
move, and nothing at all for a save, which the Save control's turning arc already announces:

- **Read** — the bytes come down once into a staging file; sniff/parse/rasterise then work against
  a local file that can be re-read at will. A failed fetch closes the half-built tab and reports it.
- **Write** — the document is serialised locally *first*, the existing SAF target is captured by `SafBackupStore` (`filesDir/saf-backups`, max 32) when readable, and only then pushed out in one pass so a link drop cannot leave a truncated file without a validated **Restore backup** option.

Every staging file is allocated by `io/ScratchDir.kt` under a name **no other transfer reuses**, and
deleted by its caller once read. Since transfers run on worker threads, two of them overlap easily;
the fixed `open.tmp` this replaced meant a second, slower download overwrote the first document's
bytes before they were parsed, and both tabs came up holding the same document.

A document's **background PDF** gets its own file, allocated by `io/PdfStore.kt`. Whether it came
out of a ZIP package (`XoppZip.open`), was resolved from a `pdf` background reference
(`DocumentIo.resolvePdfBackground`) or was imported (`DocumentIo.adoptPdf`), the bytes land under a name no
other document uses, and that name is what `OpenTab.pdfPath` records. This is a correctness
requirement, not housekeeping: `PdfPageCache` rasterises through a file descriptor it holds open for
as long as the document is on a canvas, so a shared fixed name (the old `background.pdf`) let the
next document opened — in the other split pane, or another tab — overwrite the bytes underneath a
live renderer, and every page not yet rasterised came back blank. Since the files are never
rewritten, two views of one document (a mirrored tab) can share a path safely. As defence in depth
`PdfPageCache.checkSource` stamps the file's size and mtime when it opens the renderer and re-checks
on every request, re-opening (and dropping the whole cache) if the bytes were replaced anyway, and
closing itself — so the page draws with no background rather than white — if the replacement can't
be opened as a PDF. Unique names would
otherwise accumulate, so `MainActivity.prunePdfCache` sweeps the store against the paths the open
tabs *and* the live surfaces still reference, on every session persist and tab close.

The open picker asks for a **persistable read+write** grant (`OpenDocumentForEditing`), so plain
Save writes back to the tab's own `OpenTab.uri` (`MainActivity.saveActiveTab`) instead of asking for
a location, and a restored tab can still reach its file after a restart. The `CreateDocument` path
takes the same grant after a successful Save As.

Reading and writing are **streaming and symmetric**: the parser builds the model element by
element; the serializer walks the model in document order and re-emits it, carrying through any
preserved-but-unrendered attributes so the file round-trips.

**A `.mobix` save repacks over the file it was opened from.** `DocumentIo` remembers each open
`.mobix`'s staged copy by document id, and a save that lands back on that same URI goes through
`MobixIncrementalSave.saveOver`: an entry whose bytes did not change is **copied verbatim** — the
compressed bytes the archive already holds, not a second deflation of the same content — and only the
manifest, the source record and the pages that moved are written again. `MobixZip` is what makes that
possible: it reads an entry's offset out of the central directory (the only record that states it, and
the one that still has the sizes when a local header left them zero) and writes the local headers, the
central directory and the end record itself, because `java.util.zip` will neither hand out a compressed
entry nor accept one it did not produce. It reads that directory **once per file** (`MobixZip.Index`):
one directory read per copied entry made a save quadratic, which the benchmark below caught at half a second on 200 pages.

**A page the save is not going to write is a page it never opens.** That is the second half, and it is
where the cost actually comes from: rebuilding a page's JSON to *hash* it costs the page its JSON, its
hash and its decode. `format/mobix/MobixPageReuse.kt` answers first, from the shape of the document's
page list — a `.mobix` held page by page keeps the reader's own list with the edited pages overlaid, so
a page an edit did not replace **is** the source's page at that index: it has an entry the manifest
names and a `sha256` the manifest recorded, and the save copies the one and writes the other without
building anything. Identity follows the same rule, one step earlier, and through **one** function
(`MobixPageReuse.identified`): a save adopts ids over the pages it will *write* and over nothing else,
because a copied page's ids came with the file and asking it for one would open it. The write takes that
answer on the copy it encodes (`MobixDocument.of`) and the editor takes the same answer on the model it
is about to snapshot (`DocumentIo.identifyForSave`, from `MainActivityDocuments`), which is what keeps
the open document and the file from disagreeing about which page needed an id. The plan is
`MobixSavePlan` — the entries to write, plus the order the whole file goes in, reused pages included.

Nothing that decides what to write is a flag. A part is compared by the `sha256` its own manifest
records, an asset by the hash in its name, the envelope byte for byte, and a copied page by the shape of
the list it is in; a recording is bundled the way a picture is (the bytes the stroke's sidecar name
resolves to in the audio store, so one entry covers every stroke that replays from it). Anywhere else —
a new document, a first save, a Save As to another target — there is no source to repack over and the
whole archive is built from the model. The payloads such a document still **references** travel with it
anyway: the model keeps the names it was read with (`Background.Pdf.bundledAsset`,
`Background.Pixmap.bundledAsset`, `Stroke.bundledAudio`), and `carriedPayloads` (in `mobix-core`) reads those
`assets/` entries back out of the staged copy the session still holds and hands them to the writer as
payloads — so a picture or a recording that no page has ever adopted (a page that was never read) is
not lost to a Save As. A staged `.mobix` is reopened before it replaces the document — container,
manifest, capability verdict and every asset digest — so a write this build could not read back never
becomes the file on disk. An opened portable copy is never written in place: Save is Save As with a
working `.mobix` name ([data-path.md](data-path.md)). A document whose staged copy the session no longer holds has nothing left to
read, which is the one case a payload can still be missing — the session keeps that staged copy while
any tab or canvas holds the document and deletes it when none does (`MobixOpenSessions.prune`); the page that needs it is what
`report-a-mobix-page-whose-background-is-missing` exists to report.

**Measured** (`MobixIncrementalSaveBenchmarkTest`, report in
`app/build/reports/mobix-incremental-save.txt`, and the conditions it ran under are in the report;
[benchmarks.md](benchmarks.md) states what a report has to carry): on a two-hundred-page notebook with one edited page, the
save takes **2 ms and opens one page** — the first, which states the document's own paper and page size —
against **13 ms and 399 page openings** for the build-everything path it replaced, and the file it leaves
is the source's own bytes for every page nothing touched. On ten pages with one edited (`MobixIncrementalSaveTest`,
`MobixIncrementalSavePlanTest`): 12 of the 14 entries are copied, 2363 B of content is re-encoded instead
of 4928 B, and the finished file is 4862 B against a full write's 4926 B — smaller, since a copied entry
needs no data descriptor. A background PDF is never inflated or deflated at all.

## Tabs and the session cache

Several documents can be open at once, but there is only **one** `DrawingSurfaceView`. A tab switch
is therefore a swap, driven by `MainActivity`:


```
snapshot the surface into the outgoing OpenTab (document, save format, canvas geometry, PDF path, page, scrollX/scrollY/zoom)
  → TabSessions.select(index)
  → load the incoming OpenTab into the surface (setPdfSource → load → restoreViewport)
```

Each tab returns to its own viewport: `OpenTab` stores `scrollX`, `scrollY` and `zoom` beside `page`,
`snapshotActiveTab` reads them from the surface and `showTab` calls `restoreViewport` (zoom, relayout,
scroll; older records without offsets fall back to their saved page). The window keeps `page`, `viewport`
and `fit` on `DesktopTab`, so both shells restore the same view state when a tab returns.

The open-session registry serializes its worker/UI access. Cache pruning waits until background I/O
callbacks finish attaching their results; a pending open or export keeps its readers and assets alive.

Pixmap sources belong to `OpenTab.images`, alongside the background resolver. A tab switch restores
that map before the resolver; pruning protects the copies of inactive tabs too. The session index
persists image references and local paths in an optional tagged field, so older records still decode.
Snapshot writers receive each inactive tab's own background sources. A resolver whose cached copy was
deleted adopts the asset again from its archive (`PagedMobixOpenTest`).

Consequences worth knowing:

- **Undo history is the document's, not the surface's.** A canvas loading a tab is handed the stack of
  the document it shows (`DocumentSessions`, keyed by `docKey`), so switching tabs — and a mirrored view,
  and the split's other pane — keeps every step; a *new* document (an open, an import) starts clean. The
  stack is dropped when the last tab showing that document closes.
- **Only the active tab's document is live**; every other tab holds the snapshot taken when it was
  last showing. That is also what gets written to disk.
- **The session is cached, not saved.** `TabStore` writes `filesDir/tabs/`: a `session.index` line
  file (`TabIndex`) plus one snapshot per tab, checked on tab changes and in `onPause`. It is a
  restart cache keyed by tab id — the user's own file (the tab's `uri`) is still the only thing the
  desktop ever sees, and a snapshot never stands in for saving.
- **A launch offers the session, it does not reopen it.** Only the index is read at start
  (`EntryRecents.readPreviousSession`), and the empty pane then shows the last run's tabs as cards
  plus *Restore last session*; taking either loads those tabs, with their unsaved edits, from the
  snapshots. A run closed **in split view** comes back whole from either door — both ask
  `restoredWorkspace` which tab each pane shows, so the second half is never left on disk alone. Until the reader answers, `EditorPane.holdsPreviousSession` makes `persist` write
  nothing — an empty session written by the pane that is offering it would sweep the snapshots it is
  offering away. *New sheet* is the answer that drops the offer, and a card's `×` drops one tab with
  `TabStore.dropTab`, which rewrites the index and deletes that tab's snapshot. Only a cold start
  offers anything: a config change keeps its tabs in memory, and a process-death restore is a resume.
- **A snapshot is written in the tab's own container.** `<id>.mobix` for a document whose format is
  the native one, `<id>.xopp` (gzip XML) for every other tab, which is what `TabSnapshots` decides and
  `TabStore` names files by. It has to be that way round: a `.xopp` has nowhere to put a bundled
  asset, so writing one for a `.mobix` document drops a page's `Background.bundledAsset` and a
  stroke's `bundledAudio` at the snapshot — `hydrate` then rebuilds the model without those
  references, and a save from the restored tab writes the user's own file with no `assets/` entry. The
  reference dies at the snapshot, so nothing downstream can recover the bytes; the emulator pass that
  found it saw a bare page 2 and `ImageBackgroundCache: cannot decode pixmap background` in logcat.
  The native write is the save's own, minus the target (`MobixTabSnapshots` → `DocumentIo.encode`), so
  a snapshot carries what a Save As would and a restored document even remembers its snapshot as the
  archive to carry payloads *out of* on the next save. An install that upgraded still reads the
  `.xopp` its `.mobix` tab was left with, and the next write gives it the native shape — the sweep
  keys on the tab id, not the suffix, precisely so the two can never both be left behind.
- **Nothing is parsed or written on the main thread.** Gzip XML over a whole document takes long
  enough to trip Android's ANR watchdog, so the session is restored **lazily and off-thread**:
  `TabStore.load` reads only the small index and returns every tab as a placeholder
  (`OpenTab.hydrated = false`); `TabStore.hydrate` parses one tab's snapshot, and `MainActivity.show`
  runs it on a worker and paints the canvas when it lands, so a cold start with many tabs never waits
  on more than the index. Writing is the mirror image: `EditorPane.persist` reads the session on the
  caller's thread and sends it to a serial latest-only writer: one running request and one replaceable
  pending request. `awaitPersist` waits for the latest requested generation, including coalesced requests.
  Unchanged document identities, format and source-file stamps (including the native audio store) reuse
  their durable snapshot; the small session index still changes. Failed writes are retried, and active native audio disables reuse until
  a post-recording checkpoint succeeds. Native staging attempts a rename before copying. Four rules keep a
  placeholder from destroying
  content: `TabStore.save` skips unhydrated tabs (their file on disk is the truth); it also skips a
  tab that is still **`OpenTab.opening`** — a slow remote/cloud fetch whose placeholder document is
  on the strip while the canvas still shows the *previous* tab; `snapshotActiveTab` skips a tab whose
  parse is still in flight, for the same reason; and `TabStore.hydrate` leaves a tab **unhydrated**
  when its snapshot exists but cannot be parsed, so the unreadable bytes are never overwritten by the
  blank stand-in. Writing is atomic for the same end — a `.tmp` sibling and a rename, so a kill mid-write
  can't leave a truncated file; the other pane gets a snapshot *file* (`TabStore.adopt`), not a parse.
- Tabs opened from a file keep its `content://` URI, so **Save** after a restart still writes back there.
- **The desktop window keeps its own crash snapshots.** While a tab is dirty, `desktop/` writes a
  self-contained `.mobix` into `%APPDATA%\MobiXournal\recovery\` beside an `.origin` sidecar naming the
  file; a start **offers** it on the entry screen and *Restore last session* adopts it as a `… (recovered)`
  tab, while a save, a discard, the card's × or *New sheet* deletes the snapshot.
- **The tab overview draws previews from the same snapshots.** The top bar's grid button
  (`ui/TabOverviewPopup.kt`) shows one card per tab, each the page that tab was left on, rasterised by
  `render/PageThumbnail.kt` — `BackgroundRenderer` + `PageRenderer` into a small bitmap, so a preview
  is drawn by the same code as the canvas. `pdf`/`pixmap` backgrounds are drawn as their plain sheet
  only: those images come from asynchronous caches owned by a live surface. Opening the grid
  snapshots the active tab first (`TabsUiState.onOverview`), then requests each preview through
  `MainActivity.previewTabPage`, which hydrates (without writing back into the session) and
  rasterises on **one** shared worker — a thread per tab put every open document in memory at once and
  was an out-of-memory kill on a session of large files.

## Split view: the same thing, twice

Split view is modelled as **panes**, not as a second mode. An `EditorPane` (`panes/EditorPane.kt`)
bundles everything that used to be a per-activity singleton — the canvas, a `TabSessions`, the sticky
`SaveFormat`, the pending save name and its own `TabStore` directory. `MainActivity` holds a fixed
list of two of them plus an `activePane` index; `surface`, `tabs`, `saveFormat` and `pendingSaveName`
are now *accessors* onto the pane in focus, which is why the open/save/import/audio code is still
written against "the" document and needed no changes.

The design decisions worth keeping:

- **One pane has focus; the chrome drives that pane.** A touch anywhere in a pane (observed on the
  pointer-input *initial* pass, so the canvas still receives the event) makes it active. There is no
  second toolbar and no per-pane menu — the single top bar and rail always act on the focused pane.
  In split view each pane's strip sits directly over its canvas (`SplitTabRow`, `38dp`) using the
  same `TabChip` and circular `AddTabButton` style as full view (focused pane keeps the `primary`
  accent border and `+` tint; unfocused stays hairline-bordered and muted; no `1`/`2` badges), and a touch
  anywhere in a lane focuses that pane. Selecting a
  tab, adding one or closing one also focuses the pane it happened in, and a *move* to the other pane
  hands focus to the destination; a mirror leaves it where it was. An **empty lane keeps drawing**: its
  badge and its "+" stay, and the half itself becomes the entry screen (`PaneEntry`) rather than a
  surface still painting the tab that was just closed, so the document that left the split is one tap
  from being reopened into it. Closing a half's **last** tab therefore opens a clean sheet in that half
  (`closeTab`): in split view the reader is working on two documents, and the entry screen would take the
  workspace away from a tap that only meant "done with this one". Only a window whose **visible** panes are
  all empty — single-pane, after its last tab closes — is the entry screen: the pane that is not drawn keeps
  its tabs for the next split, and they do not count (`EditorScreen`'s `nothingOpen`).
- **The split itself is remembered.** Turning split view on gives the right pane **a sheet of its own** if it
  holds nothing — a half with no document is a placeholder — and records the **left half's tab id** as what
  the next launch would offer (`split_left` beside the recents, not in `AppSettings`; `onPause` refreshes it
  once the offer has been answered). A run closed that way is
  offered on the next launch as **one** card naming both halves, with one capsule on its top-left corner
  holding the restore mark and the split glyph: taking it opens the right pane's tabs and
  the left pane's session and switches the split on, each document on the page it was left on, so the
  workspace comes back whole rather than as two documents to assemble (`EntryCards`, `adoptSplitSession`,
  and *Restore last session*, which takes the same `restoredWorkspace` / `adoptOfferedRight` route instead of
  adopting the focused pane alone).
  Only the two documents **on screen** are folded into that card: either half's other tabs keep their own
  session cards, because a workspace drawn as one card must not hide the notebooks behind it. The right pane
  keeps its cache after the split closes, so its session alone is no evidence of one: the card is offered only
  while the left pane still shows the half that close named — a document opened since ends the run single, and
  pairing it with a leftover half would offer a workspace nobody ever left.
- **Each pane persists separately while split.** `TABS_DIRS` gives pane 0 `filesDir/tabs` and pane
  1 `filesDir/tabs-right`. Leaving split view merges pane 1's tabs into pane 0 (keeping the focused
  pane's active tab) and clears pane 1 so no tab is hidden in single view. `onPause` writes *both*.
- **A pane's Compose mirror is per pane too.** `ui/PaneState.kt` holds the zoom/page/layer/undo state
  a canvas pushes up through its callbacks; `EditorUiState` keeps one per pane and `EditorScreen`
  hands the active one to each region. Each surface's callbacks write into *its own* `PaneState`, so
  a background pane stays current instead of scribbling over the focused one.
- **The left pane is movable, not rebuilt.** Toggling split view (or full-page mode, or the dock
  layout) changes only *where* the panes sit, so both are held in `movableContentOf` while the split
  is on. Without it Compose disposed the left pane's `AndroidView` and rebuilt it from its tab
  record — written on tab change and pause, not on every stroke — which repainted a stale document
  over the live edits and dropped the undo history. The right pane only exists while split view is
  on, so it is disposed when the split closes; `restoreTabs` re-loads its showing tab onto the
  replacement surface when it comes back, with the document's own undo stack (verbatim).
- **Touching a pane adopts the live pen.** Tool, colour, width and line style live in
  `EditorUiState`, but each change only reached the surface of the pane that was active at the time.
  A touch now pushes that state onto its canvas on the pointer-input *initial* pass, before the
  canvas sees the down, so switching panes with the highlighter selected cannot draw pen ink.
- **A document can be open in both panes as two live views.** Tabs carry an `OpenTab.docKey`; the
  mirror action copies a tab keeping that key, so "same key" means "same document". Every edit
  reaches the other views through `panes/MirrorSync.kt`: `DrawingSurfaceView.doc` is a property whose
  *setter* fires `onDocumentEdited`, so the one place every edit lands is also the one place the
  mirror is notified — no per-operation hooks to keep in sync. `MirrorSync` writes the new document
  into every tab record holding the key (background tabs included, so selecting one is already
  current — all of them take the *same* immutable instance, so this shares one graph rather than
  copying it per tab) and calls `applyMirroredDocument` on any pane showing one. That entry point deliberately
  touches *nothing* but the document — scroll, zoom and columns are left alone, which is what makes
  the two views independent — and hands both views the document's one undo stack
  (`panes/DocumentSessions.kt`), so an undo in either pane is an undo of the same document. `load`/`applyMirroredDocument`
  write the backing field directly rather than the property, which is what stops an echo loop.
- **The mirror push is coalesced.** Adopting a document costs the receiving pane a full relayout and
  render over every page, and edits arrive as fast as the pen moves, so `MirrorSync.propagate` only
  records the latest document and posts one `flush()` onto the main thread; a burst of edits fans out
  once, with the last one winning. Everything that *reads* the tab records — `snapshotActiveTab`,
  `persistTabs` — calls `mirrors.flush()` first, so the deferral is never observable and no session is
  written that predates a pending edit. `MirrorSyncTest` covers coalescing (inline scheduler) and
  identity-only adoption (`MirrorSync.adoptIdentity`). `afterSaved` flushes first, checks document identity
  and live-gesture state (`resolveAfterSave`), and adopts `.mobix` ids without firing `onDocumentEdited`,
  bumping `edits`, or overwriting newer edits on active or background tabs; `DrawingSurfaceView.doc`'s
  setter advances `edits` on live mutations (including erasing), `AutoSaveWatch` pauses while a
  gesture/session is live, and interrupted gestures settle already-applied mutations before clearing state.
- **Which tabs are the same document is shown, not inferred.** `tabs/DocColors.kt` assigns a palette
  colour to every `docKey` open more than once across *both* panes, and `TabStrip` draws it as a dot;
  titles are file names, so they cannot distinguish "open twice" from "two files, one name".
- The split position (`SplitLayout` in `ui/`) is a UI-only fraction clamped to keep each half at least 15% of the **usable workspace width** (excluding rail and open sidebar), deliberately **not** persisted. Both panes and `SplitTabRow` share `splitPaneSpans` around the `6dp` open gap. Dragging accumulates from gesture start with magnetic detents at `33%`, `50%`, and `67%`, a double-tap or accessibility action resets to 50/50, and `swapSplitPanes()` (`SplitGripPopover`) exchanges both tab sessions cleanly. `toggleSplitView` and `sendTabToOtherPane` seed `SplitStandInBus` (`Pane0StandInSnapshot` + cached Pane 1 bitmap) so Full View ↔ Split View glides at 120–144 Hz with zero per-frame recomposition or synchronous `SurfaceView.paint()` calls. Each half re-fits on resize and repaints after buffer allocation ([rendering.md](rendering.md)). Split state and focus survive process death; fraction restarts at 50/50.
- **Shared delta WAL for `.mobix` session snapshots.** Both shells share `MobixSessionJournal` and `ZipCommentWatermark` in `mobix-core`: edited `.mobix` snapshots append immutable `.delta-<seq>.zip` records (Base64-isolated `entries/` + `order`) without rewriting multi-MB bundled assets, compacting atomically via `AtomicPublish.commitStaged` at 16 deltas or `max(1 MiB, baseline / 2)` and discarding stale deltas on full overwrites or restore.

### Desktop Left | Right split view

The Windows workstation uses the same dual-pane model (`DesktopPaneManager`, `DesktopDocumentSession`, `DesktopSplitWorkspace.kt`) with shared `SplitLayoutMath` and `MirrorDocColors` from `mobix-core`: **Split view** (`Ctrl+\`) and **Focus mode** (`Ctrl+Shift+F`) sit beside `Find…` in the unified title bar; `Ctrl+Shift+\` mirrors the active tab live with shared undo/dirty state and reference-counted closing; `F6` or any pointer/stylus input switches the active pane; and closing the last tab in either pane collapses back to single view.
