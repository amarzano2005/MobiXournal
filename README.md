<div align="center">

<img src="docs/assets/banner-lockup.png" alt="MobiXournal — Think in ink. Work on a living scientific page." width="760" />

**Open-source, offline-first handwritten note-taking, PDF annotation, and STEM drafting app for Android tablets &amp; Windows 11 — with lossless Xournal++ (`.xopp`) compatibility.**

---

[![Latest Release](https://img.shields.io/github/v/release/amarzano2005/MobiXournal?display_name=tag&style=flat-square&color=1f6feb)](https://github.com/amarzano2005/MobiXournal/releases)
[![Platforms](https://img.shields.io/badge/Platforms-Android%208%2B%20%7C%20Windows%2011-0f766e?style=flat-square)](#get-started-in-30-seconds)
[![Android and desktop CI](https://github.com/amarzano2005/MobiXournal/actions/workflows/build.yml/badge.svg)](https://github.com/amarzano2005/MobiXournal/actions/workflows/build.yml)
[![Licence: GPL-2.0-or-later](https://img.shields.io/badge/Licence-GPL--2.0--or--later-374151?style=flat-square)](LICENSE)

<a href="https://github.com/amarzano2005/MobiXournal/releases/latest">
  <img src="docs/assets/get-it-on-github.png" alt="Get it on GitHub Releases" height="80" />
</a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/amarzano2005/MobiXournal">
  <img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="80" />
</a>
<br/>
<a href="#google-play-closed-beta">
  <img src="https://img.shields.io/badge/Google%20Play-Join%20Closed%20Beta%20(3%20easy%20steps)-01875F?style=for-the-badge&logo=google-play&logoColor=white" alt="Join MobiXournal Closed Beta on Google Play" />
</a>

[Android Setup](docs/guide-install-android.md) · [Windows 11 Setup](docs/guide-install-windows.md) · [User Guide](docs/guide-index.md) · [Changelog](docs/releases/index.md)

<img src="docs/assets/preview.jpg" alt="MobiXournal graph paper workspace and dark floating toolbar" width="820" />

</div>

## Why MobiXournal?

> Most note-taking apps flatten diagrams into dead pixels. **MobiXournal** keeps your strokes, PDFs, function plots, tables, circuits, geometric shapes, and LaTeX formulas editable — on **Android** and **Windows 11**.

- **Real Stylus Ink** — Pressure-sensitive pen, highlighter, ruler, and shape snap with smooth zoom, palm rejection, stylus hover, and split view out of the box.
- **Living STEM Elements** — Interactive function plots (`y = f(x)` and parametric curves), editable tables, circuit schematics & logic gates, geometric shapes & Bézier splines, and live LaTeX formulas.
- **PDFs, Bookmarks & Audio** — Annotate multi-page PDFs with embedded or linked backgrounds, keep table-of-contents bookmarks, record time-synced voice notes, and export to PDF, PNG, or SVG.
- **Offline Search & Two Native Shells** — No account or cloud lock-in. Full-text search across typed notes, LaTeX, and handwriting (offline pure-Kotlin engine, plus a downloadable ML Kit model on Android) on Jetpack Compose (Android) and Compose Desktop (Windows 11).

## See it in action

<table>
  <tr>
    <td colspan="2" align="center">
      <img src="docs/assets/demo.gif" alt="Live STEM editing and ink canvas demo on Android" width="760" /><br/>
      <sub><b>Live Canvas Demo</b> — interactive STEM elements and ink on Android</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/preview-plot.jpg" alt="Interactive STEM function plot with live Plot inspector" width="100%" /><br/>
      <sub><b>Interactive Plots &amp; Geometry</b> — edit equations and axes directly on the page</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/preview-pdf.jpg" alt="PDF annotation with nested outline bookmarks and highlight bar" width="100%" /><br/>
      <sub><b>PDF Annotation &amp; Bookmarks</b> — highlight text, ink over pages, and jump by outline</sub>
    </td>
  </tr>
  <tr>
    <td colspan="2" align="center">
      <img src="docs/assets/preview-circuit.jpg" alt="Circuit schematic editor with floating Current source inspector" width="720" /><br/>
      <sub><b>Circuit Schematics</b> — edit values, labels, and rotation in a floating inspector</sub>
    </td>
  </tr>
  <tr>
    <td colspan="2" align="center">
      <img src="docs/assets/preview-desktop.png" alt="MobiXournal on Windows 11 Desktop" width="720" /><br/>
      <sub><b>Windows 11 Desktop</b> — native window with the same <code>.mobix</code> and <code>.xopp</code> documents</sub>
    </td>
  </tr>
</table>

## Two open formats — zero lock-in

| Format | Best for | Compatibility |
|---|---|---|
| **`.mobix`** *(native)* | Full MobiXournal notebooks, living STEM elements, and optional embedded PDFs & audio | Native ZIP container with readable JSON + assets |
| **`.xopp`** *(Xournal++)* | Sharing notebooks with desktop Xournal++ users | Lossless bidirectional `.xopp` open and save |

- **Embed PDF backgrounds**: toggle in Settings, Import PDF, or Save As to pack PDFs inside `.mobix` for self-contained sharing, or keep them linked (on Windows, the window refuses to rewrite a packaged `.xopp` whose background lives only inside that archive).
- **Never converts silently**: opening a `.xopp` file keeps it in `.xopp` until you explicitly use **Save As**. See [Formats & Conversion](docs/guide-formats-and-conversion.md), [Xournal++ Migration](docs/guide-xournalpp-migration.md), and [Capabilities & Limitations](docs/guide-limitations.md).

## Get started in 30 seconds

| Platform | How to install |
|---|---|
| **Android 8.0+** | Download the signed `MobiXournal-<version>.apk` from [GitHub Releases](https://github.com/amarzano2005/MobiXournal/releases/latest) (or track updates via [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/amarzano2005/MobiXournal)). See [Android Setup](docs/guide-install-android.md). |
| **Windows 11 (64-bit)** | Download `MobiXournal-<version>-setup.exe` from [GitHub Releases](https://github.com/amarzano2005/MobiXournal/releases/latest) and run it — no separate JDK required. Or take `MobiXournal-<version>-portable.zip` and run it without installing. See [Windows 11 Setup](docs/guide-install-windows.md). |

### Google Play (Closed Beta)

Use the **same Google account** for all 3 steps:

1. [**Join the testers group**](https://groups.google.com/g/mobixournal-testers) and click **Join group**.
2. [**Opt in on the web**](https://play.google.com/apps/testing/com.mobixournal) and click **Become a tester**.
3. [**Install from Google Play**](https://play.google.com/store/apps/details?id=com.mobixournal).

> **Updating from v2.7.1 or earlier on GitHub?** Because `v2.7.2` switched to a release signing key for Google Play compatibility, uninstall the old app **once** before installing `v2.7.2` (your `.mobix` and `.xopp` files saved outside the app stay safe). From `v2.7.2` onward, updates work normally across both GitHub and Google Play.

## Documentation

| Guide | What you'll find |
|---|---|
| [**User Guide**](docs/guide-index.md) | Pens, layers, living STEM elements, PDFs, audio notes, and search |
| [**Capabilities & Limitations**](docs/guide-limitations.md) | Honest parity matrix between Android and Windows 11 |
| [**Troubleshooting**](docs/guide-troubleshooting.md) | Refused opens, failed saves, and crash recovery |
| [**Release History**](docs/releases/index.md) | Versioned release notes and upgrade highlights |

<details>
<summary><b>Developers &amp; Contributors</b> — quick start, build &amp; architecture</summary>

1. **Prerequisites:** JDK 21 and Android SDK (see [Host Profiles](docs/host-profiles.md) for Windows/Linux paths).
2. **Run tests &amp; doc guards:**
   ```bash
   sh scripts/host-build.sh :app:testDebugUnitTest
   ```
3. **Build deliverables:**
   ```bash
   sh scripts/release-apk.sh                          # Signed Android release APK
   sh scripts/host-build.sh :desktop:createDistributable  # Windows 11 Desktop app
   ```
4. **Read next:** [Developer Guide](docs/developer-guide.md) → [Architecture Index](docs/architecture.md) → [Contributing Guide](CONTRIBUTING.md).
5. **Rules &amp; docs:** [AGENTS.md](AGENTS.md), [Design Workflow](docs/design-workflow.md), [Writing Docs](docs/writing-docs.md), and [Doc Governance](docs/doc-governance.md).
6. **Licence &amp; Lineage:** MobiXournal is an independent, unofficial app distributed under [GPL-2.0-or-later](LICENSE) (project documentation under CC0-1.0); it is not affiliated with or endorsed by Xournal++.

</details>
