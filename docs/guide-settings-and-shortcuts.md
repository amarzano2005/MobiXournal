# Settings and keyboard shortcuts

> Read when looking for a setting, a Windows keyboard shortcut, or how to reset your pen's pressure curve.

_A guide page for Android and Windows: the settings areas on each shell, the window's keys, and the pen presets. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.7.2** and desktop **1.7.2**.

## Finding any setting

Open **Settings** (`Ctrl+,` on Windows) and use the search bar at the top to filter by keyword.

- Windows groups settings into **Input**, **Canvas**, **Palette & Ring**, **Appearance & Toolbars**, **Shortcuts**, **Files**, and **About** (press `Ctrl+,` or `F12`).
- On Android, open **Input** for pressure and gestures and **Appearance & Toolbars** for the theme and toolbars. **Files** contains file defaults, storage, backup, and reset.
- To reorder on Android, drag the handles under **Appearance & Toolbars** or drag color swatches in **Palette & Ring**.
- **About & bug reports:** use *Check for updates* or *Copy app details* (version, OS, device) before opening a GitHub issue.

## Windows keyboard shortcuts

| Command | Key | | Command | Key |
|---|---|---|---|---|
| Eraser / last tool | `Alt+E` | | Undo / Redo | `Ctrl+Z` / `Ctrl+Shift+Z` |
| Hand / last tool | `Alt+H` | | Cut / Copy / Paste | `Ctrl+X` / `Ctrl+C` / `Ctrl+V` |
| Selection / last tool | `Alt+S` | | Duplicate / Delete | `Ctrl+D` / `Delete` |
| New / Open | `Ctrl+N` / `Ctrl+O` | | Show pages | `Ctrl+B` |
| Search | `Ctrl+F` | | Settings / Full screen | `Ctrl+,`, `F12` / `F11` |
| Save / Save As | `Ctrl+S` / `Ctrl+Shift+S` | | Pan with pointer | `Space` |
| Export PDF / Close tab | `Ctrl+E` / `Ctrl+W` | | Next / Prev page | `PageDown`/`Right` / `PageUp`/`Left` |
| Next / Prev tab | `Ctrl+Tab` / `Ctrl+Shift+Tab` | | Fit page / Fit width | `Ctrl+0` / `Ctrl+1` |
| Ring at pen | `Alt+B` | | Zoom in / out | `Ctrl+=` / `Ctrl+-` |
| Dismiss | `Esc` | | | |

## Pen and touch on Android

Under **Input**, the **Pen side button** drawing points to the button used by **While held**
and **Double-click**. In **Touch & gestures**, the illustrated tiles show how to make each tap.
The **Double-tap** tile also shows where to tap for page navigation or Focus mode.

## Pen pressure and backups

- **Reset pressure:** choose **Restore to defaults** at the bottom of the pressure controls to restore the minimum pressure and multiplier for the active preset. [How the pen behaves](guide-inking-and-gestures.md)
- **Restore a subsection:** **Restore to defaults** applies immediately to the controls in its block. A disabled button means those settings are already at their defaults.
- Use **Backup** on Windows or **Backup & reset** inside **Files** on Android to export or import settings. **Reset all settings…** opens a confirmation dialog and restores app settings on this device when confirmed. Your notebooks stay intact.

## How it works

- [chrome-settings.md](chrome-settings.md) — Android Settings UI and search.
- [desktop-settings.md](desktop-settings.md) — Windows settings store keys.
- [desktop-ui-layout.md](desktop-ui-layout.md) — Windows toolbars and slots.
- [ui-modernization.md](ui-modernization.md) — UI copy conventions.
