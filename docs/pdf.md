# PDF: backgrounds, export, text and the outline

> Read when you change what the app writes into a PDF or reads out of one: base-14 fonts in generated PDFs, text selection, the magnetic highlighter, or the Contents outline.
> For the task: [Annotating a PDF](guide-pdf.md), [Which format your notebook is in](guide-formats-and-conversion.md), [What works, and what is not there](guide-limitations.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

A page's PDF **background** — the renderer, its caches, and the portable reference that keeps it resolvable — is [pdf-backgrounds.md](pdf-backgrounds.md)'s.

## Fonts in generated PDFs

**Fonts in generated PDFs.** A PDF's built-in **base-14** fonts (`PDType1Font.HELVETICA` and friends) only encode WinAnsi, so any codepoint outside it is lost wherever text is typeset **into** a PDF. Two paths do that: the **text import**'s generated background, where the source is arbitrary UTF-8 and the glyphs only exist in the generated PDF, and the **page export itself**, which replays `PdfPagePlan`'s `PdfText` ops as text rather than painting glyphs into an image — so a `<text>` element is typeset by the same faces (see *Unicode in exported text* below). The text-import path draws with fonts **bundled as app assets** and embedded per document by `PdfFonts` (`PDType0Font.load(doc, stream, subset = true)`): PDFBox subsets them into the output, so a CJK or Cyrillic import renders identically everywhere without bloating the file with a whole face.

The bundled families are **DejaVu Sans** (regular, **bold**, oblique, bold-oblique) and **DejaVu Sans Mono** (broad Unicode coverage, Bitstream Vera / Arev / public-domain `LICENSE.txt`), **Inter** (`inter_regular.ttf`, `inter_bold.ttf`), and **Liberation Sans / Liberation Serif / Liberation Mono** (metrically compatible with Arial, Times New Roman/Georgia/Cambria, and Courier New under SIL OFL 1.1, `LICENSE-LIBERATION.txt`).

- **Packaging:** Android bundles them under `app/src/main/assets/fonts/` (with `Inter` in `app/src/main/res/font/`); Desktop carries them under `desktop/src/main/resources/fonts/` (`DesktopPdfFonts`). Both shells resolve UI families through `BundledFontCatalog` (`mobix-core`) and `BundledTextFonts` / `textFontFamily` so on-screen canvas rendering and PDF export use the exact same TrueType files.
- **Fallback:** Codepoints even DejaVu lacks are never fatal. `GlyphSanitizer` (pure, unit-tested in `mobix-core`) maps unencodable codepoints to U+FFFD (or `?` / space), iterating by codepoint so astral characters become one substitute rather than two surrogate halves.
- **Measurement:** `PdfFonts.Embedded.measurer` feeds `TextPaginator`, while `MarkdownPdfWriter` resolves every `RunStyle` to an `Embedded` face up front so layout wrapping and draw-time glyphs share one width table.

### Unicode and rich formatting in exported text

All `<text>` elements leave through `PdfPagePlan`: rich/wrapped boxes (`widthPt`, `runs`, `align`, `lineSpacing`, `listKind`) compile via `RichTextLayout` (emitting `PdfFill` highlights, continuous merged `PdfText` runs on non-justified lines, and `PdfPath` underline/strikethrough rules), and both plain and rich `<text>` elements emit `PdfFontRef.Named`. Both shells (`PdfVectorPainter` and `DesktopPdfPainter`) pass a `PDFont`-backed `RichTextMeasurer` so wrap boundaries, glyph advances, baselines (`ascent`), and line spacing match screen rendering 1:1, and resolve `PdfFontRef.Named` via `BundledFontCatalog` (embedding subsetted `DejaVu Sans`, `DejaVu Sans Mono`, `Liberation Sans / Serif / Mono`, `Inter`, and installed Windows TTF/TTC fonts on Desktop) before falling back:

- **WinAnsi fallback** (Latin-1 printable range plus the 27 CP1252 characters above U+00FF, such as `…`, `–`, `€`, `™`, `Š`, `ž`, `ƒ`, `‹`, `›`, `†`, `‡`, `•`, `‰`) keeps `PdfFontRef.Base14` at zero file-size cost when an unbundled face (like explicit `"Helvetica"`) has no TrueType font file on that shell (or when no named-font loader is registered).
- **Bundled Unicode fallback** (`α`, `Ж`, `H₂`, `e` + U+0301, emoji, C1 controls) falls back to `PdfFontRef.Bundled` when the named face is absent or cannot encode a glyph. Each shell embeds and subsets the matching DejaVu face (`PDType0Font.load(doc, stream, subset = true)`), writing a `ToUnicode` map so text is drawn, selectable, and extractable.
- **Asset paths:** `PdfBundledFace` and `BundledFontCatalog` in `mobix-core` name the shared `fonts/*.ttf` paths, keeping the plan platform-free while `PdfFonts` (initialized eagerly in `MainActivity.onCreate`) and `DesktopPdfFonts` embed and subset the streams (`LICENSE.txt`, `LICENSE-LIBERATION.txt`).

Nothing is sanitised at plan time any more. The emitter, the only layer that knows which face it can draw, keeps `GlyphSanitizer` as the **last resort**: a codepoint even DejaVu lacks becomes the visible U+FFFD, never `?`.

The guard this replaced was a code **range** (`0x20..0xFF`) applied to the text, and a range is wrong in both directions — it threw away all 27 of those CP1252 characters, and it let DEL and the C1 controls through, where WinAnsi decodes `0x80` as `€`. Both halves are measured: `PdfTextEncodingAuditTest` pins the decision (which named face and fallback each fixture run asks for), and `PdfUnicodeExportTest` / `DesktopPdfUnicodeTest` pin the round trip — paint, **save**, reload, extract with PDFBox's stripper — while `DesktopPdfTextParityTest` measures screen-vs-PDF ink bounds within 3 pt across DejaVu, Inter, Arial, Georgia, Cambria, Times New Roman, and Courier New.

| Input | Face | What the produced PDF does |
|---|---|---|
| `café ñ ½ ²`, and the 18 CP1252 punctuation characters (unbundled family fallback) | base-14 | unchanged text, and no font file added |
| `Arial`, `Sans`, `DejaVu Sans`, `Georgia`, `Times New Roman`, `Cambria`, `Courier New`, `Inter` (plain or rich) | subsetted TrueType (`PDType0Font`) | 1:1 metrics, glyphs, and layout match screen rendering |
| `α`, `Ж`, `H₂`, `e` + U+0301, `😀` | bundled DejaVu Sans | drawn, and extracted back character for character |
| `\u0080` (a C1 control) | bundled DejaVu Sans | a substitute glyph, not `€` |

**Both shells, one fixture.** `DesktopPdfPainter` resolves `PdfFontRef.Bundled` through `DesktopPdfFonts` (`PDType0Font.load(doc, stream, true)`, cached per document), embedding, subsetting, and writing `ToUnicode` with the same shared `GlyphSanitizer`.

The shared `PdfUnicodeFixture` (`mobix-core` test fixtures) is verified by both `PdfUnicodeExportTest` (Android `pdfbox-android`) and `DesktopPdfUnicodeTest` (Desktop `org.apache.pdfbox`). Both tests check the four edge cases one at a time (WinAnsi above U+00FF, C1 control `\u0085`, surrogate pair, combining mark) and assert that the embedded face is subsetted as well as `ToUnicode`-mapped.

## Exporting chosen pages

An export used to be the document, always. `ExportPages` (`mobix-core`) is the rule for *which* pages a shell writes:
**all** (the answer both cards open on), **the page in view**, or a set typed in the import card's own grammar
(`PageRanges.selection`). The answer is a list of **notebook** indices, walked in the notebook's order rather than the
order the pages were named in; the per-page work is untouched by the subset — an imported page keeps its source PDF's
vectors and text — and a page whose PDF this export cannot read still refuses the whole file in words, with the bytes
that were there left alone. A page the document no longer has is skipped, and an answer that names nothing is refused
before anything is staged.

**The index goes with them.** `PdfOutlineExport` (`mobix-core`) turns the notebook's tree into the rows both exporters
write as the file's bookmark pane: a destination is the notebook page's **position among the pages written**, so a
reorder reorders the outline with it. A row whose page was not exported keeps its place as a heading while exported
rows still hang under it, and is dropped when nothing does — a bookmark never becomes a link to a sheet the reader did not choose. Titles are the reader's, duplicates included.

## PDF text selection

**PDF text selection.** An imported PDF's **text layer** is extracted off the UI thread with one `PDDocument.load` per document, using true font ascent/descent metrics, effective `CropBox`, and `/Rotate` (`PdfGlyphBoxMath`), then assembled in reading order by XY-cut column/gutter segmentation (`PdfPageLayout`) into a lazy `PdfTextIndex`. Both shells publish the visible page first (`DesktopPdfIndex` / `PdfAnalysisJobs`), so page 0 or the active `.mobix` bundled sheet becomes selectable immediately while remaining pages and the outline finish in the background; real parse errors propagate to `PdfTextAvailability` instead of masquerading as scans. Selecting text is **gesture-driven with no visible toolbar mode button**:

- **Android (`PdfLongPress.kt`, `DrawingSurfaceInput.kt`):** a finger long-press on a PDF word (or Hand-tool double-tap) anchors a range and drags smoothly across characters/lines while pan, pinch, and pen keep their priority; long-pressing a scan or still-indexing sheet triggers the availability notice instead of failing silently.
- **Windows (`PageCanvasPress.kt`, `DesktopCursor.kt`, `DesktopPdfTextKeyboard.kt`):** hovering over PDF text shows an I-beam cursor only in **Hand** (`G`) and `PDF_TEXT_SELECT` (`Shift+S`) — never in Marquee or Lasso. Mouse hits use a tight `MOUSE_SLOP_DP = 2.5` slack so dense pages still leave room to pan; single-click drags select symmetrically by caret boundary (`charBoundaryAt` / `caretSelection`, deferred past `touchSlop` so clicks never flash or flicker over annotations), double-click drags extend word-by-word, triple-click drags extend visual line-by-line, `Shift+Click` extends the range, and dragging near a pane edge auto-scrolls via `DragView`. Standard keyboard shortcuts cover `Ctrl+A` (select all on the current PDF page) and `Shift+Arrows` / `Ctrl+Shift+Left/Right`. `rangeText()` rejoins hyphenated end-of-line wraps. In ink tools double-clicking a word selects without leaving a dot.
- **Lazy indexing priority (`DesktopPdfIndex.kt`):** switching to an unloaded PDF page prioritizes that page immediately in the background loop and exposes a reactive `revision`; `pdfTextAvailabilityOf` reports `INDEXING` until the current sheet finishes instead of showing a false *No text on this page*.
- **Rendering, handles, 2× Loupe & floating action bar:** `PdfGlyphBoxMath` uses transformed
  `textMatrix` (`vLen`) and clamped font descriptors so glyph bounds match visual text scale accurately;
  `PdfTextIndex.hitWord` prioritizes containment and box-edge distance with `MIN_WORD_SLACK_PT` so small
  footnotes stay easy to select. `PdfSelectionSpans` renders continuous rounded line bands.
  `PdfTextHandles` draws vertical stems with teardrop knobs (`DesignTokens.TEXT_SELECTION_HANDLE_DP` /
  `TEXT_SELECTION_HANDLE_TOUCH_DP = 40.0`) on Android (with a 2× **Loupe** magnifier above the dragged
  handle in `PdfTextSelectionHandles.drawTextSelectionLoupe`); on Windows desktop those teardrop handles
  are **touch-only** (`tab.pdfTextTouchHandles`) and stay hidden for mouse and keyboard selections.
  Both `TextSelectionBar` (`PdfTextBars.kt`) and `PdfTextCopyBar` render a unified single-row capsule
  clamped inside safe canvas insets (`safeLeftPx`/`safeTopPx`/`safeRightPx`/`safeBottomPx`):
  **Copy** (with `Ctrl+C` tooltip and brief *Copied* confirmation on desktop), **Highlight**,
  **Underline**, **Strike** (active states derived directly from the document so Undo/Redo updates the
  bar immediately), and an active colour dot exposing the **first 5 colours of the active palette**
  (`PdfAnnotationPalette.quickColorsFor`: active highlighter palette for Highlight, active pen palette
  for Underline/Strike). Picking a swatch recolours the active style in place when one is applied to
  the selection (or when editing an existing annotation), and otherwise only updates the pending palette
  colour without creating a stroke. On desktop the 5 swatches open in an anchored `QuickColourPopover`
  (`GlassPopup` + `DismissGuard`) so the capsule never jumps horizontally and re-clicking the colour
  dot closes the popover; `focusSpanOf` matches X and Y so multi-column PDFs anchor to the active column.
- **Proportionate geometry & multi-line Tap-to-Edit:** Highlights use tight proportional padding
  (`BAND_PAD_PT = 0.5`) and `capStyle = "butt"`, while Underline and Strikethrough (`strokesAdaptive`)
  scale thickness to the selected line height (`proportionalWidthPt`) with flush `"butt"` caps rendered
  across screen painters and PDF exporters (`PdfPagePlan` / `PdfVectorPainter` / `DesktopPdfPainter`).
  Tapping an existing highlight, underline, or strikethrough in Hand mode (`PdfAnnotationEdit`) groups
  adjacent matching strokes on the same layer and opens `PdfAnnotationEditBar` (styles, active-palette
  5-colour swatch picker, and delete), recolouring, converting, or deleting the whole multi-line group in
  one atomic edit and Undo step via `PdfAnnotationEdit.withUpdatedGroup`. Everything saves as ordinary
  `Stroke` elements in `.mobix` and `.xopp`.
- **Empty/unavailable feedback:** `PdfTextAvailability` shows reading status, *No text on this page* for scans, or a retryable error line per pane. The selection is view-only and never written into `.xopp` or `.mobix`.

**The hold's precedence is the canvas's own** (`CanvasGestureRouter`'s order): a grip, an object
selection's lift, a placement, a guide, the marquee and the grab line keep their press, and a pen, a
second finger or a wordless spot never arm; because it writes nothing it runs ahead of the read-only guard.

The geometry is **shared, not forked**: `CharBox`, `PdfWord`, `PdfWordGrouper`, `PdfGlyphBoxMath`, `PdfPageLayout`, `PdfTextIndex`, `PdfTextStrikethrough`, and the outline tree live in `mobix-core/src/main/java/com/mobixournal/render/`, each shell keeping only its PDFBox glue (`PdfTextExtractor`/`PdfOutlineExtractor` over `pdfbox-android`; `DesktopPdfText`/`DesktopPdfOutline` over `org.apache.pdfbox`). In `.mobix` notebooks, `CanvasPdfText` resolves bundled PDFs asynchronously on a worker thread so text selection and outline attach automatically without blocking the frame. `Esc`, tapping empty paper, or changing pages clears the range, and neither bar carries a **Deselect** button — both expose it as an accessibility action.

**A press must hit a word; a drag may approach one.** `PdfTextSelection` (`mobix-core`) answers
`begin`/`beginChar` only when the point lands on a word (`hitWord`/`hitChar`), while `extend`/`extendChar` keeps nearest-word anchoring across gaps and tracks character endpoints (`anchorChar`/`focusChar`) inside `PdfTextRange`. A range names the `PdfSheetRef` a page draws (`Background.Pdf.pageNo`, never notebook index) and refuses cross-sheet extensions (`PdfSheetRefTest`).
**The passage's ends are handles.** `PdfTextHandles` places stem-and-teardrop handles at the start and end edges (`DesignTokens.TEXT_SELECTION_HANDLE_DP` visual, `TEXT_SELECTION_HANDLE_TOUCH_DP` target), carries the vertical grab offset (`offsetY`) so dragging a teardrop horizontally never jumps onto the line below, reverses cleanly on crossing, and supports keyboard/a11y stepping ahead of pan and tools.

**Selection ownership.** A PDF word range (sheet, endpoints, plain-text projection) is neither a model-element
selection (stable element refs) nor a focused editor range: one canvas owner per pane, Copy goes to the focused
editor then the active owner and never a stale range; words never become elements or clipboard objects, and
Copy/Highlight/Underline/Strikethrough are the base commands of an extensible bar ([selection-actions.md](selection-actions.md)).

## The magnetic highlighter

A highlighter drag over a born-digital page is tested against the same `PdfWord` boxes text selection
uses (`PdfTextIndex` keyed by `Background.Pdf.pageNo`, page-local pt) by `render/MagneticHighlighter.kt` — pure geometry, JVM-tested. Only
a drag that is clearly horizontal qualifies: less than 8 pt, steeper than `0.6 ×` its own width, or over
no text stays exactly as drawn. When it does qualify, the words the pen line crosses are clustered into
lines (never bridging column gutters) and each line becomes one constant-width band as tall as its glyph boxes plus 1.5 pt of air. The
canvas previews those bands during the drag (`DrawingSurfacePaint.drawCurrent`) and commits them at
lift-off as ordinary highlighter strokes, so one gesture is still one undo step and the band round-trips
through `.mobix` and `.xopp` as ink. The window commits and previews the same bands from `DesktopPdfIndex`.

**Highlight, Underline, and Strikethrough commit ordinary ink strokes.** Selected words become strokes on
the **active layer** in **one** undo step: Highlight writes `MagneticHighlighter.selectionStrokes` bands; Underline (`PdfTextUnderline.strokes`) and Strikethrough (`PdfTextStrikethrough.strokes`) write level `Tool.PEN` rules in the **pen's** saved ink colour/width (or picked quick-colour swatch). Everything saves in `.mobix`/`.xopp` and exports to PDF with no proprietary annotation element.

## PDF Contents (the outline)

**PDF Contents (the outline).** The same worker reads `/Outlines` (`PdfOutlineExtractor`) into `PdfOutlineCache`. Entries without a destination inherit the nearest descendant's page; `setPdfOutline` publishes it (`onPdfOutlineChanged`).

- **Android (`PdfContentsPanel`):** `DocumentNavigationLayout` owns the 600 dp breakpoint (tablet jumps keep the inline lane; compact jumps close it while keeping the canvas composed and preserving viewport/undo).
- **Desktop & shared resolution:** Desktop keeps its sidebar ([the PDF guide](guide-pdf.md)). `OutlineResolution` resolves targets once for both shells; missing targets dim their row ([mobix-data-model.md](mobix-data-model.md#the-outline-tree)).

**Reading a PDF's index still writes nothing:** filter, folded branches, and scroll position belong to the open document (`ContentsNavigation`, `ContentsNavigationTest`), keyed by row id so inserts above a closed chapter do not collapse another. The active-page mark tracks the canvas page without re-reading the outline.

- **Lifecycle & performance:** `DocumentNavigationTest` and `DocumentNavigationLayoutTest` cover access, Back, and geometry. `BookmarkRowsHost` opens immediately with a worker-backed `BookmarkRowsCache` (weak keys, reading feedback, retryable error) and indexes pages by manifest id without decoding (`data-path.md#opening-the-mobile-navigator`). `NavigationPanelTest` covers raw PDF names, 800 outline rows, sibling moves, undo/redo, and `.xopp` reopening across both themes and layouts.

**The tree is the notebook's, seeded once at import.** `PdfOutlineSeeding` converts extracted rows into `OutlineTree` nodes (`bkm_` ids, `OutlineTarget.Sheet` destinations shifted on joined imports). Both shells append real chapter roots by default; a filename marker is explicit opt-in (`imported` only, never raw Open), and existing saved trees are never re-seeded on open. Deleting an unwanted marker promotes its children in one undo step.

**A merge keeps every chapter; a page edit never removes a row.** Branches merge by node id (`MobixOutlineMerge`), page ops keep targets stable (`OutlinePageOps`), and `OutlineEdits` validates non-empty titles and child promotion on delete.

- **Layout & search:** Both shells start PDF outlines collapsed (`closeNewBranches = true`), preserve the reader's scroll position when toggling branches (`skipNextAnchorRestore`), and share a single-row toolbar (`Filter bookmarks` with search icon and clear button, **Collapse all / Expand all**, and `+` **Add bookmark**). Rows use a single-line layout (`280 dp` Desktop sidebar): `[chevron] [title]` on the left, muted page number on the right, and clear chapter vs. indented sub-item typography (`13 sp` medium vs `12.5 sp` regular on Desktop; `46 dp` vs `40 dp` on Android) with a soft accent pill on the current page (`ContentsRowLayout`, `PdfContentsRow.kt`, `PdfContentsDialog.kt`; tested by `ContentsRowLayoutTest`, `DesktopContentsMeasurementTest`, `DesktopPdfContentsRowTest`, `DesktopBookmarkEditorTest`). Android's **Filter bookmarks** field and inline Add/Rename fields manage focus and IME automatically (`NavigationPanelTest`).

- **Row actions & sorting:** `OutlineResolution.rows` sorts siblings automatically by resolved page order (no manual drag handles or **Move up**/**Move down**). Notebook-owned rows expose **Rename** and **Delete** in place of the right-hand page number on hover/focus on Desktop (plus double-clicking to rename, with zero title reflow) and via a single `⋯` overflow menu on Android, while **Add bookmark** / **Rename** open a dedicated modal dialog (`BookmarkEditDialog`) on Android (`Enter`/check saves, cross/`Esc`/Back abandons mid-word edits first). Tested by `DesktopBookmarkNavigationTest` and `NavigationPanelTest`.

- **Import PDF (`ImportPdfDialog`, `ImportPagesGrid`):** Opening a PDF via **Open** opens the whole file directly in a new tab on both Desktop (`DesktopShell.open`) and Android (`openDocument`), while **Import PDF** opens the studio (`820 dp` two-column layout on tablets with the thumbnail grid sized to match the controls column; single-column scrollable layout on phones), with `ChromeGlyph` cards for **Destination**, **Page range**, **Options** (**Embed PDF in document**, **Create bookmark**), and dynamic page-count confirmation.

## Joined PDFs: lifetime, publishing and refusing a blank sheet

A document holds **one** PDF reference, so a second import is *joined* into the first
(`DesktopPdfMerge` on the PC, `PdfMerger` on the tablet) and every arriving page keeps the page number it
has inside the joined file. What that file's lifetime is, and what a save does with it, follows the
container:

- **`.mobix` and a zipped `.xopp` carry the bytes**, so the joined file is scratch and may go.
- **A gzip `.xopp` names the PDF by path**, so the file it names has to outlive the session. The tablet
  pins it in its joined-PDF store (`PdfStore.pin`) once a save in that format succeeded, and the sweep
  that runs when a tab closes keeps pinned files whatever its byte budget says. The window publishes it
  instead: a save to a gzip `.xopp` copies a merge output out of the temp folder into
  `%APPDATA%/MobiXournal/pdf` (`DesktopPdfSources`) and re-points the reference at the copy. A PDF the
  reader picked is never moved, and saving the same document twice reuses the published copy.
- **Every join is a new file.** The window's join used to be named after the base PDF, so two tabs built
  on one source overwrote each other's background; each join now allocates a fresh name.

**Appending to a document that carries its background.** A `.mobix` bundles its PDF and keeps no
external file for it, so "the reference has no file" is not "this notebook has no PDF": the window
reads the bundled bytes and joins them like any other source. A notebook whose pages are only paper
still simply names the picked file. A reference that resolves to **nothing** — the original was moved
or deleted — is refused with the pages left exactly as they were, because appending would re-point the
document at the new PDF and leave every existing page naming a file that cannot be opened. The re-point
lands on the page that *carries* the reference (a notebook with a cover has one) and clears a bundled
copy, so the joined file wins over it.

**A sheet with no background is refused, not printed blank.** Both exporters name the sheet when a
PDF-backed page has no source, no such page number, or no readable bytes: the tablet's `PdfExporter`
throws before writing a byte, and the window's `DesktopPdfExport` refuses before replacing the target,
so the PDF that was there keeps its contents and relinking the PDF is the whole retry.

**The sheet is the crop.** An import sizes a page by the PDF page's **effective rotated CropBox**, which
is the box the export imports that page by, so a mark drawn on screen lands over the ink it was drawn
over. Reading the media box instead made every cropped PDF's sheet larger than its picture.

**One rasterisation at a time, in the whole window.** PDFBox is explicit that it is not thread-safe, and the
drawing machinery behind a `PDFRenderer` — the font mapper, the glyph cache — is shared state: two renders at
once answer one document's fonts or widths to the other, and the page arrives with the right layout and the
wrong glyphs. The window has three surfaces that rasterise the same file (the canvas, the page list, the
import card's previews), and they overlapped the moment a PDF-backed document was scrolled with the card
open. Every PDFBox raster in the window therefore goes through `PdfRenderGate`, a lock and nothing else: the
rasters are cached, so serialising them costs no visible latency. The tablet serialises the import card the
same way (`PdfThumbnailCache` renders one page at a time) and needs no wider gate — its `PdfRenderer` draws
pages through the platform, not through PDFBox's shared caches.

**A font the file names and does not carry is rebuilt from its own ToUnicode.** An export can write a
TrueType subset and then not write the program it points at (a truncated download, a half-finished
LibreOffice export), and the file still carries the text operators, the `/Widths` and the `/ToUnicode`: the
layout comes out exactly right and the letters come out as whatever a substitute font has at those codes —
a slide of `#` and `&` over a table that reads perfectly, which a reader reports as *the PDF opens broken*.
`PdfFontRepair` replaces exactly that font dictionary — the page's content stream, vectors, images and
colours are never rebuilt — and gives it a program we do have: the bundled DejaVu face the name asks for when
the family is one the window carries (`PdfDejaVuFaces`: DejaVu Sans in its four styles and DejaVu Sans Mono),
otherwise a base-14 face of the same style (Helvetica, Times, Courier). Its `/Differences` names come from the
font's own ToUnicode and its `/Widths` stay, so the letters are the document's and no advance moves. Style is
not decoration to drop: rebuilding a slide's bold heading, italic note and monospaced listing as one plain
Helvetica is what made a repaired page look bold and stretched in the wrong places. A code the ToUnicode does
not name stays blank, and a family we do not carry changes family — those characters are not recoverable from
the file. `PdfFontRepairTest` holds the three halves: a font without its program draws its letters after the
repair, the rebuilt face keeps the weight, slant and spacing of the one it replaces, and a font with no
ToUnicode is left untouched. Both shells repair (`render/PdfFontRepair.kt` on the tablet): the window does it
on the rasteriser's private document, and the tablet, whose `PdfRenderer` can only be given a file, does it on a copy in the app cache (`render/PdfRepairFiles.kt`) — the document's own bytes are never rewritten on either.
The tablet asks a cheaper question first: `PdfFontProgramScan` reads the bytes and compares every
`/FontFile2` reference with the object headers in the file, so a PDF that carries its programs is opened
without PDFBox at all (measured on this repository's JVM: 4–17 ms of scanning against 41–119 ms of parsing for
files up to 2 MB, and 76 ms against 300 ms for a 19 MB one). The copy is written only when a reference
dangles, which is what a truncated export looks like.

Evidence: these rules are covered by JVM and renderer tests — `DesktopPdfDurabilityTest`,
`DesktopPdfMergeTest`, `DesktopPdfImportTest`, `DesktopPdfExportTest`, `PdfStoreTest` and
`PdfExportTest`. The tablet's side of the pin is tested on the store only; driving a joined notebook
through close, prune and reopen on an emulator is still owed.

## Importing a PDF: the slow half, and the tab it lands on

Reading a PDF is the import that can take seconds — a 456 kB file became 1500 sheets in the emulator run
below — so the work is split from what it produces. `preparePdfImport` copies the bytes into the store,
builds the pages and, when the document already sits on a PDF, merges the two files into the joined one;
it asks nothing of the canvas and runs on a worker. What it returns is a `PdfImportPlan`, and
`applyPdfImport` puts it on the canvas on the UI thread — as **one** undoable edit, because the pages are
already built. That second half is the only one that touches a `DrawingSurfaceView`.

Each entry point reaches the split from where it already has the bytes: the **import card** (Menu → Import
PDF, which asks which pages and where they go) builds its plan inside `inBackground`, behind the card's
progress note; a PDF **handed over by another app or dropped on the page** (`importPdf`, `onExternalPdf`) is
fetched and prepared on the staging worker, where the whole adoption once ran; and a PDF **opened as a new
document** (`loadDocument`) has its plan built by the staging worker that has just read the file, so the
open's callback only applies it.

**The pages land on the tab that asked.** An append continues *that* document, so `applyPdfImport` looks the
tab up by id and, if the reader is on another one, brings it back onto the canvas before applying; a tab
closed while its pages were being read has nowhere to put them and the import is dropped. The progress note
is modal, so this rule makes the window's own decision explicit instead of a side effect of the note.

**A failed import changes nothing.** The plan is built before anything is applied, so a corrupt file, a
merge that cannot read its base, or a copy that cannot be written leaves the open document exactly as it
was: the copy made on the way is deleted, and the note says the import failed rather than letting it half
land.

Verified on the `Pixel_Tablet` emulator: a 120-page and a 1500-page PDF opened from Open…, a 3-page PDF
appended by the card onto the 120-page document and again onto the 1500-page one (1503 pages); the merge ran
behind the `Importing huge.pdf…` note with no ANR or exception in `logcat`; and a corrupt `.pdf` reported
`PDF import failed: file not in PDF format or corrupted`, the document still at its 1623 pages.
