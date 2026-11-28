# Finding a word, and rearranging pages

> Read when you want to search across a notebook, reorder or delete pages, or use tabs and split view.

_A guide page for Android and Windows: what a query reaches, and the page furniture that keeps a long document navigable. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.5.0** and desktop **1.5.0**.

## Search across your notebook

A search scans four sources page by page (off the drawing thread so ink never stalls):

1. Typed text boxes.
2. Embedded/linked PDF text layers.
3. Formula source (e.g. `\frac{1}{2}`).
4. Handwriting (ML Kit on Android, Windows Recognizer on Desktop, both with a built-in pure-Kotlin fallback).

**Handwriting match rules:** 1–2 chars match exact words; 3+ chars match word prefixes; 4+ chars match substrings (up to 3 chars longer); 5+ chars allow 1 typo. Multi-word phrases work too.

## Add, move, and delete pages

- **Quick actions:** open the **Pages** menu for *Add page*, *Remove page*, page size, and background.
- **Range operations:** use **Manage pages** (at the bottom of the Pages menu on Windows, or via the gear icon in Android's page panel) to move or delete a typed range (e.g. `2,4-6`) in one undo step.
- **Drag to reorder:** on Windows, drag thumbnails directly in the page sidebar.

## Bookmarks and layers

- **Bookmarks:** open the **Bookmarks** tab in Android's Page list capsule or Windows' left sidebar (see [the bookmark guide](guide-pdf.md#follow-and-edit-bookmarks)). Colour-coded local page flags are device-only ([pages-and-paper.md](pages-and-paper.md#page-bookmarks-uipagebookmarkskt)).
- **Layers:** open the **Layers** list in the sidebar to hide or isolate ink; new living elements land on the active layer.

## Tabs and split view

- Only the active tab is live; background tabs keep their unsaved edits in a restart cache (restored on next launch, not saved to disk until you **Save**).
- **Split view:** shows two panes side by side; tap either pane's tab strip to focus it. Opening the same notebook in both panes mirrors edits live.

## How it works

- [search.md](search.md) — the four search sources, matching rules, and recognisers.
- [pages-and-paper.md](pages-and-paper.md) — page ranges, bookmarks, paper, and page list.
- [document-session.md](document-session.md) — tabs, session cache, and split view.
