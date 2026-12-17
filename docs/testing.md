# Tests: what the suites cover, and where they run

> Read before you change anything you want a test to protect; the rules the build enforces are [guards.md](guards.md)'s.

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## What the unit tests cover

This file is the authoritative inventory; `README.md` and [`tools.md`](tools.md) link here rather
than restating it. The `format/` tests exercise the `.xopp` round-trip: the colour codec, every
element type, XML escaping, model reserialization, a gzip round-trip, the PDF-background on-disk
shape, the fixture-driven `FormatDriftTest` asserting schema coverage, and
`XmlEqualityRoundTripTest`, which checks that the XML we emit still matches the desktop-written
source byte-for-byte once normalized. `format/mobix/` covers the native container
([mobix-format.md](mobix-format.md)): `MobixContainerTest` pins the stored typed mimetype,
byte-exact round trips, the survival of an entry this build does not model across an open-and-save
rewrite, a real ZIP-package `.xopp` being rejected as the wrong type, and the writer's refusals —
the container rules of [mobix-schema-spec.md](mobix-schema-spec.md), asserted before there is a
schema layer on top of them. `MobixManifestTest` pins the envelope codecs (the page order coming from
the manifest, unknown fields surviving, the three required fields, the `minAppVersion` floor),
`MobixElementCodecTest` pins the element and page codecs (a pressure stroke's per-point widths and
telemetry, an element type with no model surviving verbatim, an image stored once and addressed by
content, `bounds` written but never trusted), and `format/json/JsonWriterTest` pins the shared JSON
writer (escaping, integer spelling, parse round trips). `MobixLivingCodecTest` pins the four living
entities field for field (a plot keeps every expression, range and parameter the math engine needs to
redraw itself; a table's grid and not its cached box is the authority; a circuit's pins stay relative
to the component and before its rotation) and, hardest of all, the rule that a *known* family this
build cannot read whole comes back verbatim rather than half-modelled — an unreadable cell alignment
or a curve kind from a newer build must never be written back as a different document. It also holds
the `.xopp` writer's side of that boundary: a living entity, and the JSON body of any element
preserved from a `.mobix`, are never written into `.xopp` markup. `MobixDocumentTest` is the bridge's
own end-to-end claim, over the same desktop-validated fixtures: **the `.xopp` written back out of the
converted document is the same XML that went in** — creator, title, preview, pages, layers, elements,
audio links, backgrounds and rule parameters — so a conversion cannot quietly rewrite a file. It also
pins the document layer's bookkeeping (a page keeps the identity it was given across saves, a page
whose bytes did not change keeps its `modified` stamp, the same picture on two pages is one asset) and
its refusals (a page the manifest names but the archive lacks, a newer `formatVersion`, a
`canvas.json` disagreeing with the manifest, a chunked document). The `render/` tests cover the pure geometry — page layout,
gridlines, page ops, eraser hit-testing, text layout, LaTeX geometry and undo/redo history — and
the `audio/` tests cover fn/ts mapping and WAV framing. `ImageNormalizationTest` pins the shared
2048 px insertion ceiling and magic-byte format table; `ExifOrientationTest` pins EXIF parsing for
JPEG APP1, WebP EXIF and PNG eXIf, every orientation's corner map and portrait upright sizing;
`ImageInsertSourceTest` pins the gallery default, the Gallery-then-Camera order with their shared glyphs, and that only Camera needs camera permission; `ElementEditsTest` pins the page-centred image origin; `ViewportRevealTest` pins the shared reveal arithmetic, and `DesktopImagePlacementTest` covers revealing an inserted image. The app
suite's `ImageElementCacheKeyTest` and `EditAdmissionTest` pin the Android cache key, read-only gate
and background image-drop completion (tab change cancellation and the read-only re-check), while the
desktop suite's `DesktopDragAndDropIngestTest`, `DesktopImagePlacementTest`, `DesktopImageRenderTest`
and `DesktopPdfPainterTest` cover drop-coordinate mapping, large-photo downscaling, EXIF upright
re-encoding, cache byte eviction and WebP/GIF PDF images. All of it runs on the JVM with no device
attached. `ReadBackRetryTest` pins the bounded short retry both shells use for a save's read-back: a good answer is returned without a wait, a transient failure is recovered, and a failure that never clears stops after four attempts.

**The v1 compatibility corpus.** `MobixV1FixturesTest` drives the nineteen committed files under
`mobix-core/src/test/resources/fixtures/mobix-v1/` through the container, the paged reader, the document
layer, a save to a new file and an incremental save, and it fails when a fixture sits in the directory
that no test names; [`spec/CONFORMANCE.md`](../spec/CONFORMANCE.md) is the row-by-row procedure a third
party runs against them. Every construct in it is a **preservation claim**: an unknown archive entry, unknown
envelope fields, an unknown element type, an unknown field on a known type (top level and nested), an
unknown vocabulary value, an unknown background type, content-addressed payloads, manifest page order, a
chunked document, and the declared-capability files 13-17, which `MobixCapabilityFixturesTest` drives
through the gate. `MobixCapabilityGateTest` covers the space between those files — every combination of
required known, required unknown and required-at-a-higher-version against known and unknown optional
features and a floor below, at and above this build — and `DocumentIoNewerAppTest` pins that the app's
open path carries the gate's verdict rather than asking the manifest again. The cross-cutting half is
pinned twice — `MobixMergeManifestPartsTest` for the merged manifest's union, `MobixCapabilityCopyTest` for
a paste raising the destination, refusing one it cannot keep, and reaching the archive — and
`OpenVerdictNoticeTest` for what the tablet tells the reader, read off one verdict. What each one keeps is the table in [mobix-format.md](mobix-format.md); the per-family
rule behind it is [mobix-elements.md](mobix-elements.md)'s.

**The hostile corpus.** `MobixHostileCorpusTest` drives the nine committed files under
`mobix-core/src/test/resources/fixtures/mobix-hostile/`, one per threat in the limits table of
[mobix-format.md](mobix-format.md) — too many entries, a deflate bomb, a deeply nested page, duplicate
and traversing names, a wrong digest, an encrypted entry, a truncated directory — plus the smallest
legal document. Each file must be refused **for its own reason**: the test asserts the error type, the
rule the message names, a refusal under five seconds and a bounded allocation, and that the legal
neighbour still opens (a reader that refused everything would pass every hostile case). It found a real
amplification on its first run: a fresh 64 KiB read buffer per entry made the many-entry file allocate
1.25 GiB, which is now one buffer for the whole archive. The corpus is regenerated by
`scripts/make-mobix-hostile-corpus.py` ([tools.md](tools.md#mobix-corpora)).

**The two root fixtures.** `RealFileRoundTripTest` round-trips a real desktop-generated `udiff.xopp`
end to end, read from the **repo root** (the builder mounts the project's parent dir, so the file
resolves inside the container); `bhm_prior.pdf`, beside it, is what the PDF-background and desktop-save
suites open. Both are committed at the root — the README hands `udiff.xopp` to a new user as a first
document — and the round-trip test still **skips itself when the sample is absent**, so a checkout
that drops it stays green and putting a fresh `udiff.xopp` back is all it takes to turn the extra
coverage on.

What the device-only paths (stylus events, hover, the emulator harness) are covered by lives in
[`stylus.md`](stylus.md) and [`tools.md`](tools.md) — this file owns the JVM suite.

`AuditFormatIntegrityTest`, `ManifestSaveIntegrityTest` and `ClassicZipLimitsTest` exercise malformed
XML, whitespace fidelity, both manifest-save paths and safe refusal at incremental ZIP limits.
`DesktopAudioIsolationTest` covers colliding recording names; `DesktopLifecycleTest` rejects obsolete
recovery commits. Release signing has an SDK-free harness, `scripts/test-release-signing.py`.

The **rules the build enforces** — the index of guards, one line each on what a change will fail — are
[guards.md](guards.md)'s.

## The desktop suite (`:desktop:test`)

The desktop shell ([desktop-workstation.md](desktop-workstation.md)) is a Windows 11-only Compose
Multiplatform app whose suite runs on the JVM with no emulator and no device, because the window's
decisions are the core's: the geometry, the codecs and the codecs' arithmetic are `mobix-core`'s and are
tested there. The module itself depends only on `mobix-core` and Compose Desktop; the Android SDK is
still what the multi-module build needs in order to configure the app module, so the CI runner carries
both.

### How it is run

`./gradlew :desktop:test` — the whole suite, a few minutes. Renders land under
`desktop/build/desktop-render/` and are the artefact a pixel assertion reads; they are build output, not
committed.

### What it covers

The suite loads `udiff.xopp` (6 pages, ~4 000 strokes) through `DocumentLoader`, opens a ZIP
`.xopp` and a 40-page `.mobix` (including both **misnamed**, in either direction), refuses a text file and a
ZIP with no document inside by name, renders page 1 of each headlessly via `ImageComposeScene`, and renders a
table, a parametric shape, a bundled pixmap and a PDF background — asserting the pixels, not that the call
returned (`LivingAndBackgroundTest`). `DesktopShellTest` renders the tab strip **before and after** a document
is opened and asserts the frames differ, renders the sidebar, and checks the keyboard's zoom arithmetic. `ToolStripsTest` renders the rail and the
ribbon on their own (every slot draws its glyph, the picked one wearing the active slot), then the whole window
with the strip at the left, the right and the top, reading the pixels: the sheet keeps its place and reaches
under the capsules, and a tap and two drags at the glass leave the page's elements untouched. `OpenFailureTest` pins what a failed open says
(`DesktopLaunchPathTest`: a command line put back together). `DesktopSaveTest` is the write's
round trip: an edit saved over a gzip `.xopp` and over a 40-page `.mobix`, each re-opened through
`DocumentLoader` with the container and the untouched pages asserted, a Save As that turns a `.mobix` into a
`.xopp` and re-homes the tab, a packaged `.xopp` refused with its file byte-identical, and the version the
window stamps into a `.mobix` checked against `app/build.gradle.kts`'s `versionName`. `DesktopEditingTest` is
the editing path headless: a 40-page `.mobix` opens through a `CountingEntrySource` with **zero** page
entries read, an edit on page 3 opens that page alone, the model the save writes carries it and a 40-page
repack round-trips it while the untouched pages keep their own ink; the eraser splits a bar where it crosses
it; a pressure sample becomes its filtered width, a highlighter stays one width, and the page-point mapping
undoes density and zoom. Its undo half drives the **shell's own commands**: a stroke, `Ctrl+Z` (model and
painted ink both return), a second undo that reports nothing left, a redo that repaints it, and a save that
starts a new history. `DesktopLifecycleTest` is the lifecycle headless: an edit makes a tab dirty, a save and
an undo back to the save point make it clean, closing a dirty tab asks first, a snapshot written by one shell
is adopted by the next and deleted once saved, and the strip's dot is drawn only while there are unsaved
edits. `DesktopShiftPreviewTest` covers the vertical-space drag as **pixels and as a document**: mid-drag the
page still holds the very element objects it held at the press while the block is painted 40 pt lower, and
the lift is the one edit that moves it — the split that keeps a drag as cheap as a scroll (`ShiftPictures`). Every render lands under `desktop/build/desktop-render/`: `glass-parity.png` (the same panel in the
tablet's material and in this window's, by `GlassParityRenderTest`), and
`glass-edge.png` / `glass-over-page.png` / `glass-show-through.png`, which `GlassEdgeTest` samples — the rim
brighter at the top than at the bottom, or it is a border and not the family's edge, and a band of ink under
the panel still reading through it, or the fill is a slab. `GlassMotionTest` drives the arrival through a
scene's frame clock (`render(nanoTime)`): nothing at t=0, faint at 40 ms inside its 82 % box, the glass at
full size by 700 ms, with `GlassPresence` holding it composed through the exit.
`PageLayersAndPaperTest` reads pixels too: `isometric-paper.png`'s line midpoints must fall on
`BackgroundGrid.isometric`'s segments, and `hidden-layer.png` is a two-layer page with one off — the band
that is gone is the check. `DesktopSelectionCostTest` is the selection drag's **price**, not its behaviour: one record per frame and
never one per sample, a replay an order of magnitude cheaper than a record, and a sample whose cost is the
selection and not the page — the numbers that decided against a second preview machine for that gesture
(measured: ~0.2 ms per sample, ~1 ms per drag frame on the written sheet). `PenPresetTest` is the pen's **presets**, as state and as a file: saving the live
numbers under a name, the next launch opening on that preset, applying one feeding the shared pressure
filter, a slider rewriting the live entry, and the list keeping one preset and repairing a broken line. `DesktopPagePaintCostTest` and `DesktopTabSwitchCostTest` are the sheet's **price** rather than its behaviour: a page must cost what it holds (a blank page 0.4 ms, a written one 0.8, a dense one 3 — printed, and held under a budget), and the frame after a tab switch must stay under 200 ms, with the canvas part of it under 50. That is the budget the halo broke: eight filled translucent rectangles over the whole page cost their *area* per paint, so a blank page cost 195 ms and a switch a third of a second.


That suite is part of CI, in its own job: `.github/workflows/build.yml` runs `:desktop:test` on
`windows-latest` with JDK 21 (Temurin) because the shell is Windows-only, and uploads
`desktop/build/desktop-render/` as the `desktop-render` artifact on every run — including a failed
one, where the render is often what explains the failure. It is a separate job rather than a step in
the Android job so Skiko's rasterising never gates or slows the APK build.

### Where the rest lives

The window itself is [desktop-workstation.md](desktop-workstation.md), editing is
[desktop-editing.md](desktop-editing.md), and the pen is [desktop-tablet.md](desktop-tablet.md).


## What CI runs

`.github/workflows/build.yml` is the only place a suite is guaranteed to run, and it names its tasks
project by project: the Android job runs `:app:testDebugUnitTest :mobix-core:test`, compiles the
instrumented tests with `:app:compileDebugAndroidTestKotlin` — compiled, not run, because no runner here
has a device, and an `androidTest` that stops compiling is a broken claim all the same — and then builds
the APK, the Windows job runs `:desktop:test` (above). That explicitness is load-bearing rather than
verbose — `testDebugUnitTest` exists only in the Android module, so a workflow naming it alone ran that
suite and left `mobix-core` unexecuted, which is exactly where the `.xopp`/`.mobix` codecs, the document
model and `FormatDriftTest` live: every step passed, and a whole module's tests were never called.
`CiCoverageTest` closes that from both sides, failing the build when a module with tests is missing from
the workflow or when the workflow stops being readable as Gradle invocations. The local front doors
(`scripts/build.sh`, `scripts/host-build.sh`) default to the same two suites **and** the instrumented
compile, so the missing run — or the `androidTest` that stopped compiling — shows up before the push
instead of after it.

Performance guards use work counts rather than wall-clock thresholds: `IdentityLruCacheTest` and
`StrokePathCacheTest` bound retention; `LatestWriteQueueTest` gates a running writer to prove pending
coalescence; `TabCheckpointTest` counts encodes; `PageStackerTest` checks 10000-page candidate counts
and overlap equivalence; `CanvasSearchTest` rejects stale queries; `DesktopSearchTest` keeps 140 OCR
page readings warm. `BackgroundPainterConcurrencyTest` exercises independent Android painter output
on two threads and requires a device; compiling it alone does not verify runtime pixels.

`PersistentVectorTest` and `PersistentIntMapTest` exercise immutable branches and tree boundaries.
`StreamingXoppTest` splits XML at every character and checks raw markup, bridge and stream ownership.
`PageTextIndexTest` counts source reads across queries and edits. `IncrementalTaperTest` and
`IncrementalSmoothingTest` compare every prefix with full geometry. `DesktopSaveWorkerTest` gates a
reader during save, and `DesktopRecoveryJournalTest` checks delta publication, undo and compaction.

`PlotPreviewPaletteTest` checks contrast adaptation and unchanged document ink. `DesktopInspectorSizingTest` checks resize bounds, retained canvas space and group folding. The settings
and inspector scene fixtures render the desktop property layout; pointer tests preserve composed text
style edits after the geometry change. Desktop settings deliberately use flat groups rather than the
tablet card clipping checked by Android's own tests.

`SettingsOrganizationTest` checks navigation coverage and multiword search. `SettingsScrollPaneTest` verifies that changing section resets a genuinely scrolled page to its heading.

`AudioReferenceIndexTest` counts page reads across ticks, edits and undo. `AudioChromePerformanceTest` guards referential keys and chrome cadence; `AudioWaveformCacheTest` checks bounded reuse, replacement and cancellation; `WaveformScanTest` keeps a long take's blocks and windows inside their own spans, and `WaveformSidecarTest` proves a stored envelope is reused only for the file it was computed from. `DeferredRecordingsTest` and `BundledAudioAdoptionTest` cover lazy registration, independent readers and retry-safe extraction.
`AudioPlayerAsyncTest` is a device test for asynchronous preparation, cancellation and prepared-player reuse; the normal non-device loop compiles it without executing codecs.
