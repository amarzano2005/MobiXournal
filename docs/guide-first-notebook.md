# Your first notebook

> Read when you have just installed MobiXournal and want to create a notebook, write on it, save it, and reopen it later.

_A guide page for Android and Windows: start a notebook, ink it, save it, reopen it. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.5.0** and desktop **1.5.0**.

![MobiXournal ink canvas with pressure-sensitive pen and STEM tools](assets/preview.jpg)

## 1. Start a notebook and pick paper

1. Open a new tab (**Untitled** until you save it).
2. Choose your default format in **Settings → New documents** (`.mobix` or `.xopp` — you can always switch later with **Save As**).
3. Set the sheet style (**Plain**, **Ruled**, **Dotted**, etc.) and page size (such as A4) from the page-background and page-size dialogs.

## 2. Write, erase, and undo

- **Write** with the **Pen** tool (stylus adds pressure sensitivity; finger draws with uniform width).
- **Erase** with the **Eraser**, which removes strokes rather than painting white over them.
- **Undo / Redo** from the toolbar (`Ctrl+Z` / `Ctrl+Shift+Z` on Windows) — each stroke is one undo step.

## 3. Save your notebook

1. Tap **Save As** and pick `.mobix` (native, supports living STEM elements and embedded PDFs) or `.xopp` (Xournal++ compatible).
2. Choose any folder in the system file picker (local storage, SD card, or a cloud-synced folder).
3. Afterwards, **Save** writes back to the same file in its current format — a `.xopp` stays `.xopp` until you explicitly use **Save As**.

> **Safe writes:** saves are written to a temporary file beside the target first and moved into place atomically, so sync clients never upload half a file.

## 4. Reopen and recover

- **Recent notebooks:** listed on the entry screen; tap **×** on a card to remove it from the list (does not delete the file).
- **Open:** opens `.mobix`, `.xopp`, or legacy `.pmobix` files from any folder.
- **Crash recovery:** if the app closed with unsaved tabs, the entry screen offers **Restore last session** to bring them back with your edits, or **New sheet** to discard them.

## Where to go next

- [What works, and what is not there](guide-limitations.md) — platform parity and known limits.
- [When something goes wrong](guide-troubleshooting.md) — refused opens, failed saves, and recovery.
- [The user guide](guide-index.md) — all task pages.

## How it works

- [pages-and-paper.md](pages-and-paper.md) — paper, templates, page size, and the page list.
- [drawing-tools.md](drawing-tools.md) — tools, eraser, and layers.
- [data-path.md](data-path.md) — reading, writing, and format detection.
- [mobix-format.md](mobix-format.md) — `.mobix` vs `.xopp` format policy.
