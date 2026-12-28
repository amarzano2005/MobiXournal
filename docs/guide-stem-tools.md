# Placing plots, tables, circuits, and formulas

> Read when adding live mathematical or engineering objects to a page and editing them later.

_A guide page for Android and Windows: the living objects, in the order people reach for them. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.7.3** and desktop **1.7.2**.

![Interactive STEM function plot on canvas](assets/preview-plot.jpg)

## How placement works

Plot, Table, and Circuit are **placement** tools: drag two corners to size the box (or tap for the default size). Every placed object stays live and editable via its inspector in one undoable step.

## 1. Function plots

- **Cartesian `y = f(x)`:** configure the formula (default `sin(x)`), domain, derivative, critical points, summary, and shaded integral bounds.
- **Live sliders:** select a plot to adjust named parameters with sliders and watch the curve and derivative update live.
- **Parametric & polar:** Android's plot dialog includes a **Parametric {x, y}** tab (`x(t)`, `y(t)`, `t min`/`t max`); Desktop renders and exports parametric/polar curves opened from a file. Neither platform can create polar curves yet ([guide-limitations.md](guide-limitations.md)).

## 2. Tables

Place a grid with an optional header row; tap cells to edit text, rows, columns, and alignments later from the inspector.

## 3. Circuits and logic gates

- Pick a part from **Passive**, **Active**, or **Logic gates**; visible connection pins appear on nearby components before you place.
- Tap a pin to start a wire or snap a selected part directly onto that terminal.
- Tapping an existing part/table with its tool active selects it; tapping empty paper places a new one.

## 4. Figures and splines

- **Shapes:** Line, Arrow, Coordinate Axis, Ellipse, Rectangle, Triangle, Trapezoid, Polygon, and Dimension Arrow (each tool selects matching shapes on tap and stays active for fast drawing).
- **Spline:** long-press the **Line** slot for **Spline** — tap to place smooth knots, drag to pull Bézier handles, or toggle closed loops from the floating bar.

## 5. Formulas and drafting guides

- **LaTeX & Typst:** Both syntaxes render live typeset previews and share a single-row five-tab snippet palette (`∫`, `[ ]`, `αβ`, `±`, `v⃗`) with selection wrapping, ink colour selection, and single-line delimiter warnings. On desktop, the Formula inspector also supports live updates, `Fit box`, `Ctrl+Enter`, and an expanded dialog for complex equations ([guide-limitations.md](guide-limitations.md)).
- **Snapping guides:** 15° protractor steps, page ruling, and shape grid snapping.

## How it works

- [element-authoring.md](element-authoring.md) — placement cards, inspectors, and vertical space.
- [math-engine.md](math-engine.md) — expression engine, curves, and parameter sliders.
- [drawing-tools.md](drawing-tools.md) — figures, guides, snapping, and layers.
- [mobix-elements.md](mobix-elements.md) — element model and stored fields.
