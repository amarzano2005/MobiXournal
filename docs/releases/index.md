# The releases, newest first

> Read when you want to know which version is current, what a version changed, or which note belongs to
> the shell you installed.
> For the task of explaining why the two shells number separately, guide-faq.md is the page that
> answers it for a reader.

## What is current

- **Android:** MobiXournal **2.7.3**, released 2026-12-28.
- **Windows:** MobiXournal Desktop **1.7.2**, released 2026-12-22.

The two shells are built and released separately and therefore number separately. A note names the shell
it belongs to, and a release note for one shell does not describe the other.

| Version | Shell | Released | What it was | The note |
|---|---|---|---|---|
| **2.7.3** | Android | 2026-12-28 | Upgraded shape recognition with 2-step undo, proactive Free up space, SAF backups/ZIP64, faster I/O & scrolling, and Issues #25–#27 stabilization | [v2.7.3.md](v2.7.3.md) |
| **2.7.2** | Android | 2026-12-22 | Compact 2-step onboarding with GitHub Star CTA, smooth Settings transitions, split-view/tab refinements, colour & page setup redesign | [v2.7.2.md](v2.7.2.md) |
| **1.7.2** | Windows | 2026-12-22 | Desktop release synced with v2.7.2: circuit pin drag fix, LaTeX auto-select, colour picker & page setup alignment | [v2.7.2.md](v2.7.2.md) |
| **2.7.1** | Android | 2026-12-18 | Executable Windows setup, 1:1 PDF text export, independent highlighter palette, image placement fixes, PDF flicker and zoom stability | [v2.7.1.md](v2.7.1.md) |
| **1.7.1** | Windows | 2026-12-18 | Executable setup with legacy MSI detection and portable zip, 1:1 PDF text export, highlighter palette, desktop text handles and pen isolation | [v2.7.1.md](v2.7.1.md) |
| **2.7.0** | Android | 2026-12-13 | Inline rich-text editor, multi-stroke polygons, consistent pen width, Manage pages/Import PDF redesign, and rebrand | [v2.7.0.md](v2.7.0.md) |
| **1.7.0** | Windows | 2026-12-13 | Word-style text ribbon, multi-stroke polygons, flat Settings/Inspector parity, Page setup, and rebrand | [v2.7.0.md](v2.7.0.md) |
| **2.6.0** | Android | 2026-12-02 | PDF text selection & Tap-to-Edit unified capsule, Open Sheet Studio, unified glass notices, and toolbar parity | [v2.6.0.md](v2.6.0.md) |
| **1.6.0** | Windows | 2026-12-02 | PDF text selection & Tap-to-Edit unified capsule, Line+Spline slot, toolbar family dividers, and layer drag | [v2.6.0.md](v2.6.0.md) |
| **2.5.0** | Android | 2026-11-27 | Hybrid Splines, Focus mode floating bar, anchored inspectors, handwriting search cache, and 144 Hz chrome | [v2.5.0.md](v2.5.0.md) |
| **1.5.0** | Windows | 2026-11-27 | Hybrid Splines, Plot shade integral, Line width popup, synchronized element ink, and toolbar dividers | [v2.5.0.md](v2.5.0.md) |
| **2.4.0** | Android | 2026-11-22 | Command Sheet, Share Sheet, redesigned Settings & About, crisp role-based glass motion | [v2.4.0.md](v2.4.0.md) |
| **1.4.1** | Windows | 2026-11-22 | Aligned Settings & About, crisp role-based glass motion, audio seek & UI polish | [v2.4.0.md](v2.4.0.md) |
| **2.3.1** | Android | 2026-11-19 | A split run comes back whole, the selection holds inside its outline | [v2.3.1.md](v2.3.1.md) |
| **1.4.0** | Windows | 2026-11-19 | The flat workstation: one material, one command hierarchy, one dialog frame | [v2.3.1.md](v2.3.1.md) |
| **2.3.0** | Android | 2026-11-18 | An index you own, PDF text under the tool in hand, slots that pick what they drew | [v2.3.0.md](v2.3.0.md) |
| **1.3.0** | Windows | 2026-11-18 | Editable Contents in the sidebar, text selected by double click, ink feedback everywhere | [v2.3.0.md](v2.3.0.md) |
| **2.2.0** | Android | 2026-11-13 | Saves itself, selection by its grips, pins and the magnet, Export As, portable copies | [v2.2.0.md](v2.2.0.md) |
| **1.2.0** | Windows | 2026-11-13 | The pins, saves that never stall the canvas, portable copies, the Export As card | [v2.2.0.md](v2.2.0.md) |
| **2.1.0** | Android | 2026-11-09 | The update check, document work off the frame, interruption-safe saves | [v2.1.0.md](v2.1.0.md) |
| **1.1.0** | Windows | 2026-11-09 | The window's update check, settings by workspace, saves staged off the UI | [v2.1.0.md](v2.1.0.md) |
| **1.0.1** | Windows | 2026-11-07 | The window's first follow-up | [desktop-v1.0.1.md](desktop-v1.0.1.md) |
| **2.0.0** | Android | 2026-11-06 | The 2.0 line, with the first Windows window released beside it | [v2.0.0.md](v2.0.0.md) |
| **1.0.0** | Windows | 2026-11-06 | The window's first release, shipped with Android 2.0.0 | [v2.0.0.md](v2.0.0.md) |
| **1.3.0** | Android | 2026-10-12 | STEM and drafting tools, guides, PDF outline navigation, hold-to-snap | [v1.3.0.md](v1.3.0.md) |
| **1.2.0** | Android | 2026-10-09 | Eighteen enhancements across UI, stylus, selection and settings | [v1.2.0.md](v1.2.0.md) |
| **1.1.0** | Android | 2026-10-07 | New tools, a new interface, on-device handwriting search | [v1.1.0.md](v1.1.0.md) |

A notebook is not tied to a version: `.mobix` and `.xopp` are the same formats in both shells, so a
document written by one opens in the other. Whether a particular feature works in the build you installed
is [the status page](../guide-limitations.md)'s question.

## What the older notes do and do not say

The first three notes were written before this index existed, so they carry only what their authors wrote
down: no `Released` line, no per-category counts, and no promise that the list of changes is exhaustive.
Their dates here are the days their files entered the repository. The 2.0.0 note and everything after it
follow the shape below.

## A note's shape

A new note is a new file in this folder, linked by a row in the table above:

```markdown
# MobiXournal vX.Y.Z (Android) & Desktop vX.Y.Z (Windows 11)

Released YYYY-MM-DD · one line saying what the release is for.

## Added / Changed / Fixed / Removed

- What changed, for a reader, not for the history.
```

The file name is the version for the tablet (`vX.Y.Z.md`) and `desktop-vX.Y.Z.md` for a window-only
release. The file is written by the release command, not by hand — [tools.md](../tools.md) owns that
procedure — and the GitHub Release reads its body from this file, so the note is the announcement rather
than a summary of one.
