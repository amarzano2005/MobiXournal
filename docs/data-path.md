# The data path: opening, reading and saving

> Read when you change how a document's bytes are sniffed, read, encoded or written.
> For the task: [When something goes wrong](guide-troubleshooting.md), [Your first notebook](guide-first-notebook.md), [Which format your notebook is in](guide-formats-and-conversion.md), [The words this guide uses](guide-glossary.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

Remote staging, the tab session cache and split view are [document-session.md](document-session.md)'s;
this spoke owns the bytes — what the file is, how it is read into the model, and how the model is
written back.

## Data path

The core loop:

```
open (SAF Uri) → UriStaging.stageIn (worker thread) → local staging file
   → FileKind.sniff (gzip / ZIP / PDF / XML / text) → GZIP|ZIP|plain InputStream
       → a ZIP is dispatched on its `mimetype` entry: `.mobix` opens as one, anything else is a
         ZIP-package `.xopp` (see "Which container" below) → XmlPullParser → Document model
     (a raw PDF instead becomes a fresh document via PdfImport.adoptPdf/documentFor)
   → render on SurfaceView (Material 3 chrome around it)
   → stylus edits mutate the model → XmlSerializer (or the .mobix encoder) → GZIP|ZIP OutputStream
     (sticky SaveFormat) → local staging file → UriStaging.stageOut (worker thread) → save (SAF Uri)
```

### Which container: `.mobix` or `.xopp`

The byte sniff reaches "this is a ZIP" and stops there, because a `.mobix` and a ZIP-package `.xopp`
are both ZIPs — so `DocumentIo.read` asks the archive what it *is*
(`MobixContainer.isMobix`, i.e. the `mimetype` entry's content, container rule 2) and opens it the way
that answer says. The verdict also fixes the **sticky SaveFormat**: a document opened as a `.mobix`
saves as one, and one opened as a `.xopp` (gzip or ZIP package) saves as the `.xopp` it was, so
travelling through this app never changes a file's format behind the user's back. An opened `.pmobix` is
the portable alias of that same container: it is read and edited like a notebook, but Save is Save As,
which proposes `<name>.mobix`, so the hand-off file is never written in place
([mobix-assets.md](mobix-assets.md)). Save As is the one place the format changes, and then the name it proposes carries the new suffix (the picker's declared
type changes with it, since a `.mobix` offered to the system as `application/x-xopp` would invite
desktop Xournal++ to open something it cannot). The `desktop/` window follows the same rule through the same encoder, and its Save As switches it through the **type chosen in its save window** — offering `.mobix` and plain `.xopp` (an opened zipped `.xopp` defaults to plain `.xopp`), which names the file in the same dialog; how it stages and moves the write is [desktop-documents.md](desktop-documents.md)'s. The tablet's dialog lists each format **once** — `.xopp`, `.mobix`, then the zipped package — and opens on the one the document already carries (`SaveAsDialog`).

On Android, the picker holds a pending request for its original tab and pane. Cancelling it leaves
that tab's name, URI and format unchanged; only a successful write commits the chosen format.
Opening stages and parses the document on a worker; the UI callback only applies the loaded result.
Exports use independent snapshot resources on a worker (see [rendering.md](rendering.md)).
PDF text/outline callbacks check that the canvas still shows their source before applying results.

**The write itself is platform-free** (`io/DocumentEncoder.kt` in `mobix-core`): one `write` holds the three format arms, and what is Android-shaped arrives through two seams — a `SaveTarget` (the name and the reference arithmetic: `UriSaveTarget` on a SAF id, `FileSaveTarget` on a path)
and a `SaveShape` (the container, the canvas geometry, the archive to carry `assets/` from and the archive to repack over) — while `DocumentIo.encode` keeps its staging file and delegates the bytes.

**On file destinations, `AtomicPublish` backs up before replacing.** `backupFileFor` names the shared sibling `<name>.bak` helper, while Desktop routes overwrites into the app-private `DesktopBackupStore` (`DesktopHome.dir()/backups/<sha256>.bak`, at most 32 entries pruned oldest-first, matching Android's `SafBackupStore` so user folders stay clean, with read-only fallback for legacy sibling `.bak` files on restore). `commitStaged` copies any existing non-empty target through a `.bak.publishing` sibling before moving the validated staged file over the target (so a failed backup leaves both untouched), and `restore` validates the backup before copying it over the target while keeping the backup intact.

**On Android the write is checked by reading it back**, because a SAF stream cannot be replaced atomically: `SafBackupStore` first captures any non-empty existing bytes to `filesDir/saf-backups/<sha256>.bak` (at most 32 entries, pruned oldest-first), and `UriStaging.stageOut` then answers `VERIFIED`, `MISMATCH` or `UNREADABLE` (`io/ReadBack`).
A cloud provider that will not open the file straight after the write — or answers from its sync state rather than the bytes — is `UNREADABLE`, which says nothing about the write: the copy threw nothing, so nothing is claimed and nothing is said, on any save. `MISMATCH` — the file reads back holding different bytes — is a write that may be incomplete, and the one answer worth a notice. Because a synchronised provider (Google Drive, OneDrive) can answer either way for a moment while it settles, the read is retried briefly (`io/ReadBackRetry`: four reads, 80/160/240 ms waits) before the answer is final; only a still-different read after those retries raises the notice or offers **Restore backup**.

A `.mobix` is read as its own document, not through the `.xopp` model:

- **Its identity comes with it.** The manifest's `documentId` travels into the model
  (`Document.documentId`) and is written back on the next save, so saving an open document is an edit
  of that document rather than a new one — the difference a sync client or a later merge sees. The ids
  of the pages and elements come with it the same way, and a document that arrives *without* them (a
  `.xopp` has none) **adopts** them before the first `.mobix` write (`format/model/DocumentIdentity.kt`):
  minted into the model rather than into the file, so the file's ids are the model's own and every later
  save writes the same ones. A writer that minted them on a copy would leave the open document
  unidentified, and the next save would hand out a fresh set — which a merge reads as the whole page
  replaced rather than edited. *Which* pages get that treatment is the save's own plan: the ones it will
  write, through one function both sides call (`MobixPageReuse.identified` — in
  [document-session.md](document-session.md), and [mobix-format.md](mobix-format.md)). A page that was
  *read* carries element ids either way, because the
  `.mobix` decoder mints one for an element that has none (`MobixElementCodec`'s `mint`), so what a save
  has to identify is narrower than it looks: the document's own id, and the page ids the manifest records
  for the pages it rebuilds.
- **Bundled backgrounds are adopted a page at a time**, when their page is read.
  `io/BundledPageAssets.kt` layers `PageSource` and `BackgroundResolver` over the reader.
  Recordings are registered separately; deferred audio resolution is owned by [audio.md](audio.md).
  The copies are keyed by the reference the document keeps, which is what the renderer looks a picture
  up by, and a background the document only *references* is resolved exactly as a gzip `.xopp`'s is.
  The archive's own PDF is adopted up front, since the model holds **one** background PDF per document;
  a page whose bytes can be reached neither way draws its bare sheet, silently — the report the eager
  walk used to give ("Background PDF not found") would cost that walk back, and is owed its own lazy
  version.
- **A chunked document travels the same road.** A `.mobix` whose content is `chunks/` opens
  as a document whose pages *are* those chunks, in manifest order — one page per chunk — and a save
  keeps it chunked **at its own coordinates** (`MobixOpenSessions` remembers the canvas mode and the
  grid the open read out of the manifest's entry names, and hands both to the write): a chunk is named
  after where it sits, so a write deriving coordinates from the page index would move every chunk of a
  2D board to the first column. An untouched chunk is copied out of the source archive rather than
  rebuilt, the chunk half of the reuse plan ([mobix-format.md](mobix-format.md),
  [chunked-documents.md](chunked-documents.md)). The app creates **paged** documents only, so its own
  files are born on `pages/`; a chunked file it opens is read and kept rather than converted. A `.xopp`
  has no chunk container and is always paged. The session's own record of the mode wins, so a stale
  tab cannot turn a chunked document into a paginated rewrite. The same answer goes to the **write**, as
  a `CanvasGeometry` (`io/CanvasGeometry.kt`, resolved by `DocumentIo.canvasGeometryOf` and carried in the
  encoder's `SaveShape`): a page does not know which cell it sits in, so the layer that read the file is
  the only one that can say ([chunked-documents.md](chunked-documents.md)).
- **What it refuses, it refuses loudly.** A `.mobix` whose `formatVersion` is newer, whose
  `canvas.json` disagrees with the manifest, or that carries `pages/` and `chunks/` both fails the open
  with the reason, rather than being opened as something it is not.
- **It streams, one page at a time.** The open reads the envelope and the manifest and hands the editor
  a document whose pages *are* the reader's own view (`io/DocumentIo.kt` → `MobixDocument.openPaged`), so
  `pages.size` answers the manifest's count, `pages[150]` inflates page 150, and every `assets/` payload
  stays in the archive until a page names one or the document is written
  (`format/mobix/MobixPagedReader.kt`); before this the whole archive was read into memory and every page
  decoded (the numbers are in [mobix-format.md](mobix-format.md), *Engine optimizations*, item 1). What
  the editor carries is a **page window**: the surface is `format/mobix/PageSource.kt`
  (`pageCount`, `pageId(i)`, `pageSize(i)`, `page(i)`, `idIndex()`), backed by `MobixPagedReader` for a
  `.mobix`, where counting, id'ing and the **page size** inflate no page (each `manifest.json` `pages[]`
  part may declare its own `widthPt`/`heightPt`, falling back to `canvas.json`), and by the in-memory page list for a `.xopp` or a new document. Its callers are
  the merge engine — which plans each page from the manifest's `sha256` and adopts a page only one side
  changed **by part**, decoding only the pages both sides changed — the `.xopp` export and find, which
  walk the document a page at a time, and **the canvas**
  (`materialise-only-the-visible-pages-in-the-canvas`): a
  `StackedLayout` places every page from `pageSize(i)` and its `PageBox` resolves its page through the
  source only when the box is drawn, so a 200-page `.mobix` is laid out without opening a page and
  materialises exactly the pages in the viewport. `MobixPagedReader` keeps a 12-page LRU budget and
  exposes asynchronous lookahead prefetching (`PagePrefetcher` on `PageSource.prefetch`), so both shells
  warm adjacent pages off the UI thread without blocking scroll frames.

  **A background a page names and does not have is reported when that page is read.** Adoption is lazy,
  so a `.mobix` whose `assets/` entry for a page's picture or PDF is absent cannot be reported at the
  open without walking every page — the walk the paged open exists to avoid. `BundledPageAssets` records
  the reference at the ask that came back empty (`BackgroundResolver.drainMissing`), the surface drains it
  right after the frame that needed the bytes (`reportMissingBackgrounds`, `onMissingBackground`) and the
  host says so **once per reference**, so a page draws its bare sheet with an explanation instead of
  looking like a bug. A document whose backgrounds resolve up front keeps reporting them at the open, in
  the same words (`LoadedFile.Doc.missingPdf`/`missingImage`).

  **Editing** goes through the window too — `mobix-core`'s `render/PageWindow.kt`, shared by both shells
  (`edit-a-page-the-lru-window-has-evicted`): a bounded read cache over the same source plus an overlay
  of edited pages that eviction never touches. A single-page command runs through the shell's
  `windowEditPage` (`DrawingSurfaceView` on the tablet, `DesktopDocument.editPage` on the PC), which
  **materialises the page it touches first** — so a command may act on a page the window has evicted,
  without its caller knowing which pages are resident — and keeps the result in the overlay (so the edit
  is still there when the page leaves the cache, which is what lets undo and redo find it).
  `PageWindow.pin` holds a page for as long as a live gesture keeps re-reading it. A **wholesale replacement** of the document — a load, undo/redo, a mirrored pane, a
  page-list edit — calls `resetPageWindow()`, because the overlay then describes pages the document no
  longer has. Between those two, the document is the truth and the window **follows** it:
  `PageWindow.followDocument` runs from the `DrawingSurfaceView.doc` setter — the one place every edit
  lands — so a page written straight into the model (an element placement, a slider drag, an element
  swap on the selected page) cannot leave the overlay describing the page it replaced, which would let
  the *next* gesture rebuild the page from that stale copy and silently drop the write. The element ops expose a **one-page core** beside their document-wide form —
  `ElementEdits.replaceElementOn` against `replaceElement`, and
  `SelectionOps.deleteOn`/`addToTopLayerOn`/`moveOnto` — so a caller that knows the page (the text
  editor remembers its target's page, a plot's slider edits the selected page) never searches the
  document for the element.

  The reader-backed open has had its on-device pass: the page counter, the page list and the first frame of
  a 200-page notebook were seen on the emulator, and the identity adoption a save needs ran with them. What
  that pass did **not** cover is the `content://` shape — it reached the fixture as a `file://` path in the
  app's own sandbox, and a SAF URI with a persisted read grant is a different source for the adoption's
  source-matching branch to compare, and one no JVM test can build (`open-and-save-a-mobix-through-a-content-uri`).
  The save writes the pages that moved, and **the editor's identity adoption is the save's own answer**:
  `MainActivitySaves` asks what this write will build (`DocumentIo.identifyForSave`) and
  `DrawingSurfaceView.adoptIdentity` applies it, so a two-hundred-page notebook is no longer opened to be
  told its pages already have ids.

### In-memory document model

The native-Android analogue of the reference's `Xpp*` types — one small Kotlin data
class/module per format element, mirroring the tree in [`xopp-format.md`](xopp-format.md):

Every container and element below also carries an `extraAttrs` map of the attributes we don't
interpret, in source order, so unknown markup round-trips (see the fidelity notes above).

- `Document` — `creator`, `fileversion`, optional title/preview, `List<Page>`.
- `Page` — `width`, `height` (pt), `Background`, `List<Layer>`.
- `Background` — sealed type: `Solid(color, style)`, `Pixmap(domain, filename)`,
  `Pdf(filename, pageNo, domain?)`.
- `Layer` — ordered `List<Element>` (z-order) plus optional `name`.
- `Element` — sealed type: `Stroke`, `Text`, `Image`, `TexImage`, `RawElement`.
  - `Stroke` — `tool`, `color`, `capStyle`, `lineStyle` (plain/dash/dashdot/dot), `fill` (0..255 or
    null), `List<Point>` (each `x, y, width`), plus preserved raw attrs (`ts`, `fn`, unknowns).
  - `Text` — `font`, `size`, `x`, `y`, `color`, `content`.
  - `Image` — bbox `left/top/right/bottom`, decoded bytes.
  - `TexImage` — bbox, `latex`, `color`, the rendered PNG bytes (`data`, nullable), and
    `latexInAttribute` (which of the two on-disk shapes the source used).
  - `RawElement` — an unmodelled layer child kept verbatim: tag name, attributes, raw inner markup.

Colors are stored as Android `0xAARRGGBB` ints; the I/O layer converts to/from the on-disk
`#RRGGBBAA`. Coordinates are stored in pt (document space); the view applies a pan/zoom
transform to screen space.

This list mirrors the Kotlin types in `format/model/` — keep the two in sync when the model changes.

## When a page names bytes the file does not carry

A `.mobix` may reference a PDF or a picture by file name instead of bundling it, and a stroke may name an
audio sidecar beside the document ([mobix-format.md](mobix-format.md) → *What a file may leave outside
itself*). Opening reads the manifest and then a page, so a reference with no bytes resolves to
**nothing** rather than to an error: the page draws its bare sheet and the shell says which background it
was, once. Nothing is fetched, and nothing is written back differently — a save keeps the reference as it
was read.

The document-wide answer to "which of these are inside the file?" is `PortabilityAudit` in the
platform-free core: one entry per reference with its status and the page it was found on, classified
from the archive's directory without inflating a payload ([mobix-assets.md](mobix-assets.md) → *Is it
inside the file?*). It is **live** from this build, and it is asked for **after** the open, on the same
worker that fetched the bytes (`LoadedFile.withPortability`) — never inside it: answering means reading
every page, and a page-by-page `.mobix` opens without reading one. Each shell then says one sentence —
how many parts are missing and which page each comes from — once per open rather than once per page. The
portable-copy action that would embed what it can is not built.

## Auto save

Off by default (Settings → App & data → **Saving** on the tablet; **Documents** on the window). With it on, a
document is written **by itself** once the strokes have been quiet for four seconds (`AutoSavePolicy.QUIET_MS`).

It is the plain Save path, so it can never choose where a notebook lives: a document with no file of its own
waits for Save, a read-only tab is never written, and a transfer already in flight keeps the file. The rule is
one function both shells call (`io/AutoSavePolicy.kt` in `mobix-core`, pinned by `AutoSavePolicyTest`); what each
shell adds is only the quiet period — the window on `editRevision` (`DesktopQuiet.kt`), the tablet on the
canvas's own edit count (`MainActivityAutoSave.kt`).

The window's quiet job **asks again** rather than firing once per burst: a tick that lands while another write
owns the file waits for it, and a write that was refused leaves the tab dirty, so the next tick is the one that
publishes. One shot either way is how auto save came to stop for the rest of a session, and turning the switch
**on** over an already-dirty document now starts the same wait instead of waiting for the next stroke. The
asking is bounded — a full disk must not become a save every four seconds.
On Android and Windows, drawing a selection outline or transforming selected elements can continue during
an in-place save. The write uses the document snapshot taken when it starts. Later edits remain pending.

The window's rule is the one a document editor needs, and it has no lock in it: **capture an immutable
snapshot on the thread that owns the document, hand it to one writer, let the writer own the file.** The
snapshot is cheap (the page model the tab already holds); encoding and the write happen on the save lane, one
thread at the JVM's lowest priority, so the encode takes what the window is not using instead of competing
with it for cores. The **crash snapshot** writes on that same lane, so the two never stream the same notebook
at once — and neither takes the document's lease: the lease is for **closing** a document and for **rehoming**
a tab onto another file, the two writers that must not be starved. A save over a tab's own file excludes
nothing, because the bytes come from the snapshot and the tab reads its own copy.

Nothing on the window's input is gated while a save runs: the canvas takes strokes throughout, including the
commit's rename, and the commands stay live — Settings, the tools, the sidebar. A guard at the top of the
command table used to answer **nothing** for the length of a write, which reads as a hung window. A **close**
asked for during the write (a tab's ×, `Ctrl+W`, the window's X) is kept rather than refused and answered the
moment the save clears (`flushPendingClose`); only Save As waits, because its answer encodes inline on the
thread that paints. The write is a **staged sibling encoded first**, then one replace — and that replace is
retried a bounded number of times (40–200 ms) when Windows answers "access denied" or "in use", which is
what a synchronised folder, its antivirus scan and the search indexer do for tens of milliseconds around
every write. A refusal that does not clear is reported, the pages stay in memory, and the next quiet moment
tries again.

While a write is in flight the **Save control itself says so**: both shells replace the glyph with a quarter
arc turning once per `SavingSpin.TURN_MS` — one specification in `mobix-core`, one drawing adapter per shell —
inside the same box and in the colour the glyph wore, so the band's right-hand group does not move. It is the
control's own state and the only thing a save draws — nothing is laid beside the page for it, while the
overlay stays for the transfer that interrupts a hand.

## Shared immutable edit roots

Layer appends promote ordinary imported lists once to `PersistentVector`; subsequent appends copy a
32-way tree path and a bounded tail. `EditedPages` and `PageWindow` use `PersistentIntMap`, a path-copied
AVL map with insertion-order tracking. History snapshots retain immutable roots instead of copying
all accumulated page edits. Codecs still consume ordinary List/Map interfaces. Removal occasionally
compacts insertion-order tombstones; imported-list promotion still traverses the existing list once.

## Opening the mobile navigator

The Android canvas forwards `pageId` and `pageSize` to the backing `PageSource`, including untouched
pages behind edits and insertions. `NavigationPageReadsTest` asks the metadata of 2,000 pages through
those views without decoding one. Duplicate geometry callbacks are ignored and unchanged chrome colours do
not request another native repaint (`CanvasChromeRefreshTest`). Resizing the canvas must not inflate the document: opening the
navigation band commits its final width once, without a width animation or repeated page-stack rebuilds.

`OutlineResolution` builds one destination lookup for the requested targets. Page-id-only bookmarks
use manifest ids; PDF-sheet targets require at most one read per page, stopping once all targets are
found. First duplicate destinations still win. `OutlineResolutionTest` counts a long sheet lookup;
empty outlines perform no reads. On Android the lookup runs in a cancellable worker, with a successful
projection cached by page-list/tree/PDF identity, not by list equality or the general edit counter.
`BookmarkRowsCacheTest` checks metadata-only lookup, reuse, cancellation and retry after an I/O failure.

`NavigationPanelTest` opens a native 1,200-page document with 800 bookmarks, repeats first-tap opening
six times, counts page-model requests and captures frame timings. It also injects an unreadable
offscreen page: the panel reports the failure, stays closable, and succeeds after **Try again** once
the source is readable. Screenshots and the Android log are generated by the test. This fixture covers
the lazy archive path as well as the smaller raw-PDF layout run; it does not reproduce every user's file.

The supplied regression PDF (449 pages, 477 source bookmarks) also passed six first-tap openings on
both debug and locally signed release APKs, followed by direct simulated taps without instrumentation.
Emulator frame measurements still include slow frames; these checks establish repeated successful
opening and reduced redundant work, not a 60 fps guarantee on physical hardware. Use the release APK
from [tools.md](tools.md#the-apk-you-install-and-why-it-should-be-the-release-one) to assess speed.
