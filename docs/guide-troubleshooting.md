# When something goes wrong: opens, saves and recovery

> Read when a file fails to open or save, or when the app recovers unsaved tabs after a crash.

_A guide page for Android and Windows: what to do when an open or a save is refused. The internal map is [architecture.md](architecture.md)._

Both shells detect file formats by reading the first bytes, not the extension. The quoted headings below are from Windows; Android shows shorter messages for the same causes, plus the tablet-specific cases at the end.

## A file will not open

- **"This file is not on this PC":** The file moved, was split at a space in a shortcut, or lives in a cloud folder not synced locally. Open the folder in Explorer (OneDrive/Google Drive) to download it, then reopen.
- **"Unsupported format":** The file is not a valid `.mobix` or `.xopp` (for example a PDF, image, or plain text). Open it in its own app or use **Import PDF** instead.
- **"Not enough memory":** The page is too large for available RAM (the file is not corrupt). Close other open tabs and reopen.
- **"The preview has fallen behind":** Only occurs in local dev builds when code was rebuilt while the window was open. Close and relaunch.
- **"Could not open the document":** The generic catch-all failure. Quote the second line (with the technical reason) when reporting an issue.
- **Damaged `.mobix` archive:** Shown under *"Could not open the document"* when the ZIP is truncated, encrypted, fails CRC/SHA-256 checks, has duplicate/unsafe entry names, or nests > 64 levels. **The file on disk is never modified.** Back it up and restore from an earlier `.xopp`/PDF export.

## A save does not happen

Saves write to a temporary file beside the target first and move into place atomically, so a failed save **never corrupts the existing file**.

- **"This document cannot be saved there":** Desktop refuses to rewrite a packaged `.xopp` whose background lives inside the archive to a linked `.xopp`. Save as `.mobix`, or keep the background as an external file.
- **"Could not write the file":** The target is locked by another program, read-only, or on an unreachable network share. Your pages remain open and unsaved — retry **Save** or pick another folder with **Save As**.

## Crash recovery

Unsaved Windows edits are snapshotted periodically to `%APPDATA%\MobiXournal\recovery\` and offered on the entry screen (**Restore last session**). **Save** writes back to the original file and clears the snapshot; use **Save As** to keep a separate copy.

## Android-specific issues

- **Cannot reopen from Recents:** Android grants `content://` access per URI. If a file moved or cloud access expired, use **Open** in the system picker to refresh permission.
- **Handwriting search asks for a model:** The first search in a language downloads an on-device ML Kit model. Offline, search falls back to the built-in pure-Kotlin matcher.

## Reporting an issue

Note four details before filing a report: platform (Android or Windows), app version, steps to reproduce, and the exact error message.

## How it works

- [desktop-documents.md](desktop-documents.md) — Windows open path and failure messages.
- [data-path.md](data-path.md) — atomic reads, writes, and format sniffing.
- [xopp-bridge.md](xopp-bridge.md) — `.xopp` round-trip and revival rules.
