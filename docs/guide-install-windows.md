# Installing MobiXournal on Windows 11

> Read when you are installing MobiXournal Desktop from the MSI, or checking what it adds to your PC.

_A guide page for Windows 11: installing the desktop window, and knowing what it changed. The internal map is [architecture.md](architecture.md)._

![MobiXournal on Windows 11 Desktop](assets/preview-desktop.png)

## Requirements

- **Windows 11 (64-bit).**
- **No separate Java required** — the installer bundles its own runtime.
- A graphics tablet is optional (supports Wintab and Windows Ink; works with mouse/trackpad too).

## Install from the MSI

1. Download `MobiXournal-<version>.msi` from [GitHub Releases](https://github.com/amarzano2005/MobiXournal/releases). The current desktop build is **1.5.0**.
2. Run the installer (per-user install under `%LOCALAPPDATA%` — no administrator prompt needed).
3. During setup, choose whether to:
   - associate `.mobix`, `.pmobix` (legacy portable copy), and `.xopp` files with MobiXournal;
   - add a desktop shortcut.

> **Unsigned installer notice:** the MSI is unsigned, so Windows SmartScreen may show *"unknown publisher"*. Verify the file against the GitHub Release page before confirming.

## Portable folder build (from source)

Developers who prefer not to install the MSI can package a standalone folder with `.\gradlew.bat :desktop:createDistributable` and run `desktop/build/compose/binaries/main/app/MobiXournal/MobiXournal.exe` (see [tools.md](tools.md)).

## Where things are kept

- **Notebooks:** ordinary files wherever you save them (local disk or synced folders).
- **Crash recovery:** temporary unsaved snapshots live in `%APPDATA%\MobiXournal\recovery\` and are deleted on save or close.

## Uninstall

Uninstall from *Settings → Apps → Installed apps*. Your saved notebooks remain untouched; check `%APPDATA%\MobiXournal\recovery\` first if you had unsaved tabs.

## How it works

- [desktop-workstation.md](desktop-workstation.md) — the Windows desktop shell.
- [desktop-documents.md](desktop-documents.md) — document lifecycle and atomic saves.
- [tools.md](tools.md) — MSI and folder packaging for developers.
