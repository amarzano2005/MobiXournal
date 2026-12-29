# What works, and what is not there

> Read when you are deciding whether MobiXournal does a thing you need, after a page told you a feature is
> partial, or before you trust a notebook to it.

_A guide page for Android and Windows: the status of each capability that is not simply there. The internal map is [architecture.md](architecture.md)._

Describes the Android build **2.7.3** and the desktop build **1.7.2**. The matrix is reviewed when a release
is cut, so a row that is wrong for the version you installed is worth reporting.

## How to read the words

The six words are defined in [writing-docs.md](writing-docs.md). What each one costs you here:

- **Supported** — works on that shell today, with a test or a device run behind it.
- **Partially supported** — works along some path, shell or format, and the row names what is missing.
- **Experimental** — present but not trusted: behind a switch, or never reproduced on real hardware.
- **Planned** — absent, and the work that adds it is queued.
- **Not supported** — absent on purpose, for the reason the row gives.
- **Not verified** — believed to work and unconfirmed; the row says what would confirm it.

A capability that works everywhere is not listed: this page is the exceptions, not the feature list.

## The matrix

| Capability | Android | Windows | The limit, and why | Evidence |
|---|---|---|---|---|
| Inline bookmark navigation | **Supported** | **Supported** | Android's panel is verified on the emulator in tablet/phone sizes and both themes, including naming, default folds, sibling moves and scrolling. Windows' sidebar offers the same moves beside Rename and Delete in its row menu, disabled at the ends of a run, alongside Alt+Up/Down on a focused row; `DesktopBookmarkNavigationTest` covers the menu path. | [pdf.md](pdf.md#pdf-contents-the-outline) |
| Handwriting search with no network | **Partially supported** | **Supported** | On a tablet, the first search in a language downloads ML Kit's model; the pure-Kotlin engine still reads when no model is present. The window uses the recognizer Windows already installs. | [search.md](search.md) |
| Parametric and polar plots | **Partially supported** | **Partially supported** | Android places a parametric pair from the plot dialog's *Parametric {x, y}* tab; the window's card places `y = f(x)` only, and neither shell creates a polar curve. All three kinds are stored, drawn, exported and re-opened wherever a document carries them. | [math-engine.md](math-engine.md) |
| Unicode text in an exported PDF | **Supported** | **Supported** | A text run the base-14 fonts cannot carry is typeset in a bundled DejaVu face both shells subset into the file, so Greek, Cyrillic, subscripts, combining marks, emoji and the CP1252 punctuation set are drawn and extractable. A codepoint even DejaVu lacks is a visible U+FFFD, not a `?`. | [pdf.md](pdf.md) |
| A PDF that lost the font programs it names | **Supported** | **Supported** | An export can name an embedded font and not carry it, so the layout is right and the letters are another font's. Both shells rebuild that one font dictionary from the file's own `ToUnicode` and keep its `/Widths`, with the bundled DejaVu face where the family matches and a base-14 face of the same style otherwise; the page's own content is never touched. The typeface can change, and a character the `ToUnicode` does not name stays blank — the file cannot give it back. | [pdf.md](pdf.md) |
| Typst as a formula source | **Partially supported** | **Partially supported** | Both shells compile Typst math (fractions, roots, `mat(delim:, align:, augment:)`/`cases`, top-level `\`/`&` alignment, `lr(…)`, dotted symbols, `diff`, standalone `dot`, big operators, `limits`/`scripts`, `text(fill:)`, `cancel`, `box`/`boxed`) in bundled **STIX Two Math** through the shared `TypstMathParser` → `LatexLayout` pipeline for canvas, preview, PDF (including legacy `<teximage>`), and SVG, with AST-based LaTeX↔Typst conversion and verbatim source persistence in `.mobix`/`.xopp` (`mobixMath*` attrs). Document scripting and external packages (`#let`, Typst Universe) are not supported. | [element-authoring.md](element-authoring.md) |
| Saving an opened portable copy in place | **Not supported** | **Not supported** | A `.pmobix` is a legacy portable copy: it opens and edits like a notebook, but Save is Save As, which writes a working `.mobix`; neither shell exports `.pmobix` anymore. | [mobix-assets.md](mobix-assets.md) |
| Removing unused bundled assets | **Supported** | **Supported** | Proactive **Free up space** action appears on editable `.mobix` tabs only when removable orphan assets exist (`File` menu on Windows, overflow **Document** tab on Android), previews freed bytes, supports **Save & free up space** when dirty, and keeps any orphan referenced in opaque/unknown fields or entries. | [mobix-assets.md](mobix-assets.md#conservative-compaction) |
| Chunked, infinite-canvas documents | **Partially supported** | **Partially supported** | One opens, is edited and saves as chunks; the app no longer offers a board canvas, so it cannot create one. | [chunked-documents.md](chunked-documents.md) |
| Sync between devices or machines | **Not supported** | **Not supported** | There is no sync product. A three-way merge reconciles a document that opens beside a conflicting copy, with no interface of its own. | [architecture.md](architecture.md) |
| Stylus tilt and azimuth recorded | **Supported** | **Supported** | Every sample keeps both. The window's Compose pointer has no such axis, so the pen's own tablet stream supplies them. | [stylus.md](stylus.md) |
| Gaomon wheel in Windows Radial mode | **Not supported** | **Experimental** | Zoom and fit are wired to Windows controller events; the window clears Windows' built-in tools (**Volume**, **Scroll**, **Zoom**, **Undo**) via `SetDefaultMenuItems` and selects **MobiXournal**, with native ABI and window configuration tests in `TabletDialAbiTest`. | [desktop-tablet.md](desktop-tablet.md) |
| Tilt changing stroke width | **Not supported** | **Not supported** | Width follows the Xournal++ pressure filter, so tilting the pen changes nothing on the page. | [stylus.md](stylus.md) |
| Focus mode and its floating bar | **Supported** | **Supported** | On a phone or tablet, Focus mode hides system bars and shows a customisable floating bar. On Windows, Focus mode (`Ctrl+Shift+F`, View menu, or Settings ▸ Appearance & Layout ▸ Customize bars) hides the menu bar, toolbar, tab strip, sidebar, and status bar behind a compact floating pill (`Pen`, `Highlighter`, `Eraser`, `Select`, `Undo`, `Exit focus`); `Esc` exits. | [chrome.md](chrome.md) |
| Picking the microphone and output device in Settings | **Not supported** | **Supported** | The window's **Audio** section lists this machine's devices by the platform's own names. The tablet records through the device's default input and keeps recordings in a chosen SAF folder, so it has no **Audio** section; its audio row sits under **Files**. | [desktop-settings.md](desktop-settings.md) |
| Dimension arrows | **Supported** | **Supported** | Both shells place dimension arrows from the arrow group on shared `ShapeBuilder.buildMulti` geometry, committing two arrow halves plus a centred measurement `<text>` label in one undo step (`DesktopDimensionLabel` / `DimensionLabel`). | [desktop-editing.md](desktop-editing.md) |
| Flattening a PDF or image background into ink | **Supported** | **Supported** | Both shells offer **Select background (flatten)** in the Select group: a rectangle drag captures the cropped background and visible ink into a PNG `ImageElement` (`DesktopBackgroundSelection` / `BackgroundSelection`) for Copy or Cut in one undo step. | [pdf-backgrounds.md](pdf-backgrounds.md) |
| Setup signed by a known publisher | — | **Not supported** | No certificate is configured for the build, so the setup and portable executable are left unsigned rather than given a false identity — verified on the published desktop installer asset. | [tools.md](tools.md) |

## The check the matrix cannot run

The signing row is about a file you download rather than about code, and it has been checked: the
`.exe` setup published with the desktop release carries **no signature at all**, so Windows reports
an unknown publisher and SmartScreen may ask before it runs.

To confirm it on any copy, right-click the `.exe`, choose *Properties* and open *Digital Signatures*,
or run `Get-AuthenticodeSignature` in PowerShell. A signed installer is a build with a certificate
configured rather than a different product — [tools.md](tools.md) says which variables produce one.

The Android bookmark panel was exercised on the Pixel_Tablet emulator at tablet and phone sizes;
[the PDF owner](pdf.md#pdf-contents-the-outline) records the fixture and checks. This does not establish
scroll performance on every physical Android device.

## Adding a row

A capability earns a row here when it differs by shell, stops part-way, sits behind a switch, or is absent.
The word is one of the six above, the evidence cell links the doc that owns the mechanism, and the limit is
written as a reader meets it rather than as a prognosis. [architecture.md](architecture.md) holds the
procedure for the page itself.

## How it works

Every row links the doc that owns its mechanism, and the reason behind a row lives there too. Two pages
carry the words and the procedure:

- [writing-docs.md](writing-docs.md) — the six words, defined once.
- [architecture.md](architecture.md) — how a page in this layer is added and registered.

The other task pages are in [the user guide](guide-index.md).
