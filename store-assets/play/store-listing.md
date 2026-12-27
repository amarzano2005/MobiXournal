# Google Play Store Listing — MobiXournal (v2.7.3)

## App Details

- **App name (max 30 chars):** `MobiXournal`
- **Default language:** `English (United States)` (`en-US`)
- **App or game:** `App`
- **Free or paid:** `Free`
- **Category:** `Productivity` (alternative: `Education`)
- **Privacy Policy URL:** `https://amarzano2005.github.io/MobiXournal/privacy.html`
- **Website:** `https://amarzano2005.github.io/MobiXournal/`
- **Source repository:** `https://github.com/amarzano2005/MobiXournal`

---

## English (`en-US`)

### Short description (75 / 80 chars)
```text
Handwritten STEM notes, PDF annotation & lossless Xournal++ compatibility
```

### Full description
```text
MobiXournal is an open-source, offline-first handwritten note-taking, PDF annotation, and scientific drafting app built for Android tablets and styluses — with lossless Xournal++ (.xopp) compatibility.

Most note-taking apps flatten diagrams into static pixels. MobiXournal keeps your strokes, PDFs, function plots, tables, circuits, geometric shapes, and LaTeX formulas editable on a living scientific page.

KEY FEATURES

• Real Stylus Ink & Pressure Tuning
  Pressure-sensitive pen, highlighter, eraser, ruler, and shape snap with smooth zoom, palm rejection, stylus hover preview, radial quick-action ring, and customizable pressure curves.

• Living STEM Elements
  - Interactive function plots (y = f(x) and parametric curves) with editable expressions and axes
  - Editable tables and structured grids
  - Circuit schematics and logic gates
  - Geometric shapes, polygons, and Bézier splines
  - Live LaTeX formulas rendered directly on the page

• PDF Annotation, Bookmarks & Voice Notes
  - Import multi-page PDFs (embedded inside .mobix or linked externally)
  - Visual page navigator with thumbnails and table-of-contents bookmarks
  - Time-synced voice notes recorded alongside your handwriting
  - Export notebooks and annotated PDFs to PDF, PNG, or SVG

• Two Open Formats — Zero Lock-In
  - .mobix (native): Open ZIP + JSON container preserving living STEM elements, embedded PDFs, and audio
  - .xopp (Xournal++): Lossless bidirectional compatibility with desktop Xournal++ — files keep their format until you choose Save As

• Offline-First & Private
  - No account required, no cloud lock-in, no ads, and no telemetry
  - Offline full-text search across typed notes, LaTeX, and handwriting (with optional on-device ML Kit handwriting model)
```

### Release Notes — What's new in 2.7.3 (472 / 500 chars)
```text
• Upgraded shape recognition: loop trimming, conic fits, regularity snapping, 15°/45°/90° angle guides with haptics, and 2-step undo
• Proactive "Free up space" cleanup for unused .mobix files with savings preview and backup safety
• Pre-write SAF recovery backups, conflict-merge notices, and ZIP64 support
• Faster .xopp/.mobix I/O, paging prefetch, and zoom-aware stroke rendering
• Fixes for PDF linking, color picker, stylus taps, tabs/Split View, and audio stability
```

---

## Graphic Assets Checklist (`store-assets/play/`)

| Asset | File | Dimensions | Requirement |
|---|---|---|---|
| App icon | `icon-512x512.png` | `512 × 512` px PNG | 512×512 PNG, max 1 MB |
| Feature graphic | `feature-graphic-1024x500.png` | `1024 × 500` px PNG | 1024×500 PNG/JPG, max 15 MB |
| Tablet 10" screenshots | `screenshots/tablet/01-canvas.jpg` … `04-circuit-inspector.jpg` | `2000 × ~1200` px JPG | High-res native landscape (4 files) |
| Tablet 7" screenshots | `screenshots/tablet-7/01-canvas.jpg` … `04-circuit-inspector.jpg` | `1920 × 1080` px JPG | Exact 16:9, zero crop (4 files) |
| Phone screenshots | `screenshots/phone/01-canvas.jpg` … `04-circuit-inspector.jpg` | `1920 × 1080` px JPG | Exact 16:9, zero crop (4 files) |

---

## Play Console Declarations Summary

- **Data Safety:** App does not collect or share user data; all notebooks, PDFs, audio recordings, and handwriting recognition run locally on-device.
- **Foreground Service (`microphone`):** Used exclusively for user-initiated audio note recording while drafting (`AudioRecordingService`), with a persistent notification and explicit stop action.
- **Permissions:** `RECORD_AUDIO` (optional, only when recording voice notes), `POST_NOTIFICATIONS` (optional, for active recording notification), `INTERNET` (only when user taps external links or downloads on-device ML Kit handwriting model). `REQUEST_INSTALL_PACKAGES` is excluded from the `play` flavor.
