# Settings and keyboard shortcuts

> Read when looking for a setting, a Windows keyboard shortcut, or how to reset your pen's pressure curve.

_A guide page for Android and Windows: the settings areas on each shell, the window's keys, and the pen presets. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.7.3** and desktop **1.7.2**.

## Finding any setting

Open **Settings** (`Ctrl+,` on Windows) and use the search bar at the top to filter by keyword.

- Windows groups **ten sections** into **Input** (*Stylus & Tablet*, *Wheel & Dial*, *Palette & Ring*), **Workspace** (*Page & Paper*, *Shapes & Navigation*, *Appearance & Layout*, *Shortcuts*), and **System** (*Files & Backup*, *Audio*, *About*). Open it with `Ctrl+,` or `File ▸ Settings`.
- On Android, open **Input** for pressure and gestures and **Appearance & Toolbars** for the theme, display options, and toolbars. **Files** contains file defaults, storage limits, audio export, backup, and reset.
- To reorder on Android, drag the handles under **Appearance & Toolbars** or drag color swatches in **Palette & Ring**.
- **About & bug reports:** use *Check for updates* or *Copy diagnostics* (Windows) / *Copy app details* (Android) before opening a GitHub issue.

## Windows keyboard shortcuts

| Command | Key | | Command | Key |
|---|---|---|---|---|
| Eraser / last tool | `Alt+E` | | Undo / Redo | `Ctrl+Z` / `Ctrl+Shift+Z` |
| Hand / last tool | `Alt+H` | | Cut / Copy / Paste | `Ctrl+X` / `Ctrl+C` / `Ctrl+V` |
| Selection / last tool | `Alt+S` | | Duplicate / Delete | `Ctrl+D` / `Delete` |
| New / Open | `Ctrl+N` / `Ctrl+O` | | Show pages | `F12` |
| Search | `Ctrl+F` | | Settings / Full screen | `Ctrl+,` / `F11` |
| Save / Save As | `Ctrl+S` / `Ctrl+Shift+S` | | Pan with pointer | `Space` |
| Export PDF / Close tab | `Ctrl+E` / `Ctrl+W` | | Next / Prev page | `PageDown`/`Right` / `PageUp`/`Left` |
| Next / Prev tab | `Ctrl+Tab` / `Ctrl+Shift+Tab` | | Fit page / Fit width | `Ctrl+0` / `Ctrl+1` |
| Ring at pen | `Alt+B` | | Zoom in / out | `Ctrl+=` / `Ctrl+-` |
| Dismiss | `Esc` | | | |

## Pen and touch on Android

Under **Input**, the **Pen side button** drawing points to the button used by **While held**
and **Double-click**. In **Touch & gestures**, use the **Canvas double-tap** switch to turn
edge page-turning and Focus mode double-taps on or off. The illustrated tiles show each gesture.

## Pen pressure and backups

- **Reset pressure:** choose **Restore to defaults** (Android) or **Reset** beside the **Pressure** heading (Windows) to restore the minimum pressure and multiplier. [How the pen behaves](guide-inking-and-gestures.md)
- **Restore a group:** **Restore to defaults** (Android) and **Reset** (Windows) apply immediately to the controls in that group.
- Use **Files & Backup** on Windows or **Backup & reset** inside **Files** on Android to export or import settings. **Reset all settings…** opens a confirmation dialog and restores app settings on this device when confirmed. Your notebooks stay intact.

## How it works

- [chrome-settings.md](chrome-settings.md) — Android Settings UI and search.
- [desktop-settings.md](desktop-settings.md) — Windows settings store keys.
- [desktop-ui-layout.md](desktop-ui-layout.md) — Windows toolbars and slots.
- [ui-modernization.md](ui-modernization.md) — UI copy conventions.
