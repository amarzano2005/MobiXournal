# Google Play Store Listing — MobiXournal (v2.7.0)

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

### Release Notes — What's new in 2.7.0 (311 / 500 chars)
```text
• Google Play release build targeting Android 15 (API 35) with 16 KB memory page support
• R8 code optimization and smaller app download size
• Interactive STEM plots, tables, circuits, and LaTeX formulas on .mobix pages
• Lossless bidirectional Xournal++ (.xopp) open and save
• In-app Privacy Policy link in Settings → About
```

---

## Italiano (`it-IT` — opzionale)

### Descrizione breve (75 / 80 chars)
```text
Appunti STEM a mano libera, annotazione PDF e compatibilità con Xournal++
```

### Descrizione completa
```text
MobiXournal è un'app open-source e offline-first per prendere appunti a mano libera, annotare PDF e redigere bozze scientifiche su tablet Android con stilo — con compatibilità bidirezionale lossless con Xournal++ (.xopp).

A differenza delle normali app di note che appiattiscono i diagrammi in immagini statiche, MobiXournal mantiene modificabili tratti, PDF, grafici di funzioni, tabelle, circuiti, forme geometriche e formule LaTeX.

FUNZIONALITÀ PRINCIPALI

• Inchiostro reale e curva di pressione
  Penna sensibile alla pressione, evidenziatore, gomma, righello e riconoscimento forme con zoom fluido, palm rejection, anteprima hover dello stilo, menu radiale rapido e curva di pressione personalizzabile.

• Elementi STEM interattivi
  - Grafici di funzioni (y = f(x) e curve parametriche) modificabili sulla pagina
  - Tabelle modificabili e griglie strutturate
  - Schemi circuitali e porte logiche
  - Forme geometriche, poligoni e spline di Bézier
  - Formule LaTeX renderizzate dal vivo

• Annotazione PDF, segnalibri e note vocali
  - Importa PDF multipagina (incorporati nel file .mobix o collegati)
  - Navigatore pagine con miniature e segnalibri
  - Note vocali sincronizzate con gli appunti
  - Esporta in PDF, PNG o SVG

• Due formati aperti — Zero lock-in
  - .mobix (nativo): contenitore aperto ZIP + JSON con elementi STEM, PDF e audio
  - .xopp (Xournal++): compatibilità bidirezionale lossless con Xournal++ desktop

• Offline-first e privato
  - Nessun account, nessuna pubblicità, nessuna telemetria
  - Ricerca full-text offline su testo, LaTeX e scrittura a mano
```

---

## Graphic Assets Checklist (`store-assets/play/`)

| Asset | File | Dimensions | Requirement |
|---|---|---|---|
| App icon | `icon-512x512.png` | `512 × 512` px PNG | 512×512 PNG, max 1 MB |
| Feature graphic | `feature-graphic-1024x500.png` | `1024 × 500` px PNG | 1024×500 PNG/JPG, max 15 MB |
| Tablet screenshot 1 | `screenshots/tablet/01-xopp-notes.png` | `2560 × 1600` px PNG | Handwritten math & `.xopp` compatibility |
| Tablet screenshot 2 | `screenshots/tablet/02-pdf-annotation.png` | `2560 × 1600` px PNG | PDF import & annotation |
| Tablet screenshot 3 | `screenshots/tablet/03-stylus-settings.png` | `2560 × 1600` px PNG | Stylus pressure curve & input tuning |
| Tablet screenshot 4 | `screenshots/tablet/04-pdf-navigator.png` | `2560 × 1600` px PNG | Multi-page PDF navigator & bookmarks |
| Tablet screenshot 5 | `screenshots/tablet/05-stem-plots.jpg` | `1024 × 618` px JPG | Interactive STEM function plots |

---

## Play Console Declarations Summary

- **Data Safety:** App does not collect or share user data; all notebooks, PDFs, audio recordings, and handwriting recognition run locally on-device.
- **Foreground Service (`microphone`):** Used exclusively for user-initiated audio note recording while drafting (`AudioRecordingService`), with a persistent notification and explicit stop action.
- **Permissions:** `RECORD_AUDIO` (optional, only when recording voice notes), `POST_NOTIFICATIONS` (optional, for active recording notification), `INTERNET` (only when user taps external links or downloads on-device ML Kit handwriting model). `REQUEST_INSTALL_PACKAGES` is excluded from the `play` flavor.
