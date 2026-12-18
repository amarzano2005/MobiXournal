# Installing MobiXournal on Windows 11

> Read when you are installing MobiXournal Desktop from the setup, using the portable folder, or checking what it adds to your PC.

_A guide page for Windows 11: installing the desktop window, and knowing what it changed. The internal map is [architecture.md](architecture.md)._

![MobiXournal on Windows 11 Desktop](assets/preview-desktop.png)

## Requirements

- **Windows 11 (64-bit).**
- **No separate Java required** — the installer bundles its own runtime.
- A graphics tablet is optional (supports Wintab and Windows Ink; works with mouse/trackpad too).

## Install from the setup

1. Download `MobiXournal-<version>-setup.exe` from [GitHub Releases](https://github.com/amarzano2005/MobiXournal/releases). The current desktop build is **1.7.0**.
2. Run the setup (per-user install under `%LOCALAPPDATA%` — no administrator prompt needed).
3. During setup, choose whether to:
   - associate `.mobix`, `.pmobix` (legacy portable copy), and `.xopp` files with MobiXournal;
   - add a desktop shortcut.
4. When setup finishes, you can start MobiXournal from the last screen.

**If MobiXournal is already installed**, the setup updates it in place and keeps your settings, recovery snapshots and notebooks. It does not ask you to uninstall first. When the setup shows the same version already installed, it offers **Repair** or **Uninstall** instead. An older setup refuses to install over a newer version. **Uninstall** is also always available from *Settings → Apps → Installed apps*, and from the setup's own maintenance page.

**If MobiXournal is open**, the setup asks before it closes the window. Choose **Retry** after you close it yourself, or **Ignore** to let the setup close it (the window may still ask about unsaved tabs first). **Abort** cancels and changes nothing.

> **Unsigned installer notice:** the setup is unsigned, so Windows SmartScreen may show *"unknown publisher"*. Verify the file against the GitHub Release page before confirming.

## Portable folder

Prefer not to install? Download `MobiXournal-<version>-portable.zip`, extract it, and run `MobiXournal.exe`.
It installs nothing and writes nothing to the registry, so it adds no file associations or shortcuts.
Settings and recovery data stay in `MobiXournal-data` beside the executable, so the folder moves as one
piece. Developers can also build the folder from source with `.\gradlew.bat :desktop:createDistributable`
(see [tools.md](tools.md)).

## Where things are kept

- **Notebooks:** ordinary files wherever you save them (local disk or synced folders).
- **Installed app data:** settings and temporary unsaved snapshots live in `%APPDATA%\MobiXournal\` (`desktop.properties` and `recovery\`). Recovery snapshots are deleted on save or close.
- **Portable app data:** the same files live in `MobiXournal-data\` beside `MobiXournal.exe`.

## Uninstall

Uninstall from the setup (run it again) or from *Settings → Apps → Installed apps*. Your saved notebooks remain untouched; check `%APPDATA%\MobiXournal\recovery\` first if you had unsaved tabs. The portable folder is removed by deleting it.

## How it works

- [desktop-workstation.md](desktop-workstation.md) — the Windows desktop shell.
- [desktop-documents.md](desktop-documents.md) — document lifecycle and atomic saves.
- [tools.md](tools.md) — setup, inner MSI and portable packaging for developers.
