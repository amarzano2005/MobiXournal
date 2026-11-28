# Frequently asked questions

> Read when you want a quick answer about licences, accounts, formats, or platform support before opening a full guide.

_A guide page for Android and Windows: twelve answers and a pointer each. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.5.0** and desktop **1.5.0**.

- **Can I open my notebook in Xournal++?** Yes, if saved as `.xopp`. Saving as `.mobix` preserves living STEM objects, which Xournal++ cannot read ([Migration guide](guide-xournalpp-migration.md)).
- **Can I sync between devices?** No built-in sync exists. If a cloud folder creates a conflict copy, MobiXournal runs a silent three-way merge when opening ([Capabilities & Limitations](guide-limitations.md)).
- **Does it need an account or internet?** No account is needed and your notebooks are not uploaded. Both apps check GitHub for updates at launch, and Android downloads an ML Kit model on the first handwriting search in a new language ([Search & Organise](guide-search-and-organise.md)).
- **Does it work with a mouse or finger?** Yes: mouse works on Windows and finger draws without pressure on Android ([How the pen behaves](guide-inking-and-gestures.md)).
- **How do I report a problem?** Check [When something goes wrong](guide-troubleshooting.md) first, then quote the exact error message, app version, and platform.
- **Is it affiliated with Xournal++?** No. MobiXournal is independent and continues Brian Monroe's NeXopp ([codebase.md](codebase.md)).
- **Is it free and open source?** Yes, under **GPL-2.0-or-later** (`LICENSE` and `NOTICE`; [codebase.md](codebase.md)).
- **Is there an iOS or macOS version?** No. Only Android 8.0+ and Windows 11 are supported ([User Guide](guide-index.md)).
- **What is a "living" element?** A plot, table, shape, circuit, or formula stored as editable data rather than flattened ink ([STEM tools](guide-stem-tools.md)).
- **What is the difference between `.xopp` and `.mobix`?** `.xopp` is Xournal++'s format; `.mobix` adds living objects, telemetry, and bundled assets. Files keep their format until **Save As** ([Formats & Conversion](guide-formats-and-conversion.md)).
- **Where are my files?** Wherever you saved them with **Save As**. Open-tab snapshots are only a local restart cache ([Your first notebook](guide-first-notebook.md)).
- **Why are Android and Windows versions numbered differently?** Both shells release independently (e.g. Android **2.5.0** and Windows **1.5.0**; [Release history](releases/index.md)).

## How it works

Licence and lineage are owned by [codebase.md](codebase.md); capability support across platforms is owned by [guide-limitations.md](guide-limitations.md).
