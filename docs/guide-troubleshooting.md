# When something goes wrong: opens, saves and recovery

> Read when an open or a save did not go the way you expected, the window came back after a crash, or a
> message named something you did not recognise.

_A guide page for Android and Windows: what to do when an open or a save is refused. The internal map is [architecture.md](architecture.md)._

Both shells decide what a file is by reading its first bytes, not by its name. The Windows messages
below are quoted verbatim; Android uses shorter status lines for the same causes, plus the tablet-specific
cases at the end.

## A file that will not open

### "This file is not on this PC"

Nothing is at that path. The usual causes are a notebook that was moved or renamed after a shortcut was
made, a cloud-storage folder that is not available offline yet, and a launch that named the file with a
path Windows split at a space. Check the file in Explorer first; if it lives in Google Drive or OneDrive,
open the folder once so the file is really on disk, then open the notebook again.

### "Unsupported format"

The file opened, but its bytes are not a document this build reads. The second line says which family it
recognised — a PDF, a ZIP with nothing document-shaped inside, plain text, or an image. Open it with the
application that owns it, or import it into a notebook rather than opening it as one.

### "Not enough memory"

The page is larger than the memory the window could give it. It is a size problem, not a corrupt file: the
notebook is untouched. Close other notebooks (each tab holds pages), then reopen this one.

### "The preview has fallen behind"

This one is not about your file at all. It appears when the window was already running while the program
was rebuilt: the code underneath it changed, and a class it had not loaded yet disappeared. Close the
window, relaunch it, and open the same file — it opens normally in a fresh process. A release build never
does this.

### "Could not open the document"

The catch-all. The second line carries the technical reason; if it names a class and a detail you do not
recognise, that is the sentence to quote when you report the problem.

#### A damaged notebook

A `.mobix` whose archive no longer matches its own promises is refused rather than opened halfway: a
truncated download, an entry marked encrypted, a part whose bytes fail the checksum the archive recorded,
a part whose SHA-256 is not the one the manifest listed, an entry name that appears twice or tries to leave
the archive, a page nested deeper than the reader will follow. The detail under the heading names the part
and the rule in plain words — *this archive is not a readable ZIP: invalid entry CRC*, *archive entry
"pages/page-0001.json" appears twice*, *manifest.json nests deeper than 64 levels*.

**Nothing is written over.** A refused document is never saved, never rewritten in a reduced form, and the
file on disk stays byte-for-byte as it was, so the failure cannot turn into data loss. Copy it somewhere
safe first, then recover the notebook from a backup or from the `.xopp` or PDF export you made earlier;
reopening the same file fails the same way.

## A save that does not happen

The window writes the whole document beside the target first and only then moves it into place. That is
why a failed save is safe to retry: **the file on disk is either the old bytes or the new ones, never
half of each.**

### "This document cannot be saved there"

One case is refused on purpose: a packaged `.xopp` whose page background lives **inside** the package.
The window has no image or PDF store to bundle that background back out of, so it refuses rather than
writing a reference it cannot honour — and the file stays exactly as it was. Two ways through: save the
notebook as a `.mobix`, or save it as a `.xopp` whose background is a file beside it rather than inside
the package.

### "Could not write the file"

The document was written but could not be moved into place: the file is open in another program, the
folder is read-only, or the network share went away. Nothing is lost. The window keeps your pages and
stays marked as unsaved, so **Save** retries the same destination and **Save As** writes them somewhere
that works. The second line says which of those it was — "access denied" and "used by another process"
are different problems with different fixes.

## A notebook that came back after a crash

While a tab has unsaved edits, the window writes a copy of the notebook to a recovery folder, once per
quiet burst of edits rather than once per stroke:

```
%APPDATA%\MobiXournal\recovery\
```

A start that finds one offers it on the entry screen: its card wears the restore badge, and **Restore last
session** opens it as a tab named `… (recovered)`, marked as unsaved — opening that file from the recents
does the same. It stands for the
original file: **Save** writes to the original path, rebuilding its pages from the recovered copy rather
than from the older bytes on disk. Saving, discarding or closing the tab deletes the snapshot; nothing in
that folder is ever a save of its own. If you want to keep a recovered version without touching the
original, use **Save As**.

## Android-specific issues

### A notebook or linked PDF will not reopen from Recents

Android grants file access per document URI (`content://`). If a file was moved, renamed in another app,
or its cloud provider (Google Drive, OneDrive) revoked temporary access, reopening it from **Recents** fails.
Use **Open** and pick the file again from the system file picker to refresh permission.

### Handwriting search asks to download a language model

On Android, the first handwriting search in a new language downloads the on-device ML Kit recognition model.
If you are offline, search falls back to the built-in pure-Kotlin stroke matcher; connect briefly once per
language to cache the full model locally.

## When the message is not on this page

Note four things before you report it: the platform (Android or Windows), the version shown in the
window title or the app's About page, what you did just before, and the message word for word. The
mechanism behind each failure is in [desktop-documents.md](desktop-documents.md); the shared rules for
reading and writing a document are in [data-path.md](data-path.md).

## How it works

Each message above comes from a path the architecture docs own:

- [desktop-documents.md](desktop-documents.md) — the open path, and the failures it can report.
- [data-path.md](data-path.md) — how bytes are read, written and moved into place.
- [xopp-bridge.md](xopp-bridge.md) — what a file keeps when it comes back with its elements.

The other task pages are in [the user guide](guide-index.md).
