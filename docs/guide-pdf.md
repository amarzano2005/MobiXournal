# Annotating a PDF

> Read when you want to import a PDF, highlight or copy text from it, follow its bookmarks, or export your annotated pages back to PDF.

_A guide page for Android and Windows: importing, highlighting, bookmarking, and exporting PDFs. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.6.0** and desktop **1.6.0**.

![PDF annotation with stylus ink and bookmarks](assets/preview-pdf.jpg)

## Import a PDF

1. Open **Import PDF** from the menu.
2. Pick the pages you want:
   - Type a range such as `2,4-6,9`, or tap the page thumbnails to select/deselect pages.
   - Use **Select all** or **Clear** for quick changes.
3. Choose where the pages go:
   - **Add to this document** (default) appends them to your open notebook as one undoable step.
   - **Replace this document's pages** (Android) replaces the open notebook; **Open in a new tab** (Windows) opens the PDF in its own tab.
4. Choose whether to **Embed PDF backgrounds** (copies the PDF inside `.mobix` so the file is self-contained) or keep it linked.

> **Note:** A notebook holds one PDF source at a time. Importing a second PDF merges both together automatically. Plain text, Markdown (`.md`), and image files can be imported as page backgrounds the same way.

## Copy, highlight, underline, and strike through PDF text

Born-digital PDFs keep their text layer; scanned pages are images and have no selectable text.

1. **Select text:**
   - **Android:** touch and hold a word (or double-tap in Hand mode), then drag to extend across characters or lines.
   - **Windows:** in Hand mode click and drag directly over text (double-click a word, triple-click a line, or `Shift+Click` to extend); with a drawing tool, double-click any word.
2. Drag the teardrop start or end handle to fine-tune the passage.
3. From the floating bar, pick:
   - **Copy** (`Ctrl+C`) to copy text to the clipboard (preserving line breaks).
   - **Highlight** to add highlighter bands behind the selected lines (one undo step).
   - **Underline** or **Strikethrough** to draw crisp pen rules under or across each selected line (one undo step).
   - Tap any quick colour swatch on the bar to mark with that colour immediately instead of switching tools first.

> **Tip:** Dragging the **Highlighter** tool horizontally across PDF text automatically snaps the highlight to each line of text.

## Follow and edit bookmarks

- **Android:** tap the **bookmark ribbon** in the top bar's **Page list** capsule, then switch to **Bookmarks**.
- **Windows:** switch the left sidebar from **Pages** to **Bookmarks**.

Use the **Filter** box to find a heading by name. Tap **+** (**Add bookmark**) to bookmark the current page, or use the inline **Rename** and **Delete** controls on any custom bookmark (bookmarks sort automatically by page order). Every change is undoable.

## Export to PDF

1. Click **Export PDF** (`Ctrl+E` on Windows, or **Export → PDF** on Android).
2. For multi-page notebooks, choose **All pages**, **This page**, or a custom **Pages…** range (e.g. `2,4-6,9`).
3. Pick the destination file.

Exported PDFs preserve vector ink, source PDF text, and your edited bookmarks.

## How it works

- [pdf.md](pdf.md) — PDF backgrounds, text extraction, magnetic highlighter, and outline resolution.
- [images.md](images.md) — image backgrounds and asset references.
- [text-and-markdown.md](text-and-markdown.md) — plain text and Markdown pagination.
