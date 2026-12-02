# Which format your notebook is in, and what Save As does

> Read when saving a notebook, converting between `.mobix` and `.xopp`, or sharing with Xournal++ users.

_A guide page for Android and Windows: the two formats, the one conversion that is refused, and what a conversion costs. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.6.0** and desktop **1.6.0**.

## The golden rule

Opening a file **never** converts it: a `.xopp` stays `.xopp` and a `.mobix` stays `.mobix` until you explicitly use **Save As**. New notebooks use the default in **Settings → New documents**.

## `.xopp` vs `.mobix`

| Format | Best for | What it stores |
|---|---|---|
| **`.mobix`** *(native)* | Full MobiXournal notebooks | Living STEM objects (plots, tables, circuits, formulas), stylus telemetry, embedded PDFs/images/audio, fast per-page loading |
| **`.xopp`** *(Xournal++)* | Working with desktop Xournal++ | Standard `.xopp` (linked PDFs) or packaged `.xopp` (embedded PDFs); lossless round-trip for untouched files |

- **External assets:** linked PDF/image backgrounds and external audio sidecars stay outside `.mobix`; if missing on another device, affected pages show a plain sheet and one summary notice on open. Fonts are never embedded and fall back to the app's typeface.

## What Save As does

1. **`.mobix` → `.xopp`:** living STEM objects are flattened into Xournal++ strokes/text alongside metadata so MobiXournal can revive them if the ink wasn't edited in Xournal++.
2. **`.xopp` → `.mobix`:** preserves everything and unlocks living objects and embedded assets.
3. **Refused case on Windows:** Desktop refuses to overwrite/export a **packaged `.xopp` with an internal background** back to a linked `.xopp` (save as `.mobix` or keep the background beside the file instead).

## Export elsewhere

Use **Export PDF** (`Ctrl+E` on Windows) for vector PDFs, or **Export As** for **PNG** / **SVG** pages. Audio recordings are never included in exported PDFs.

## How it works

- [mobix-format.md](mobix-format.md) — container structure and format policy.
- [xopp-bridge.md](xopp-bridge.md) — synthesis out, revival in, and metadata blocks.
- [data-path.md](data-path.md) — file sniffing, reading, and atomic writes.
- [desktop-ui-layout.md](desktop-ui-layout.md) — Desktop menu and export commands.
